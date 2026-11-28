/* Isolated test-only sink. Never run in a user's regular audio graph. */
#include <pipewire/pipewire.h>
#include <spa/param/audio/format-utils.h>
#include <stdatomic.h>
#include <stdint.h>
#include <stdbool.h>
#include <stdio.h>
#include <string.h>
#include <time.h>

#define TARGET_FRAMES 9600
#define FRAME_BYTES 4

struct probe {
    struct pw_main_loop *loop;
    struct pw_stream *stream;
    struct spa_source *timer;
    uint8_t pcm[TARGET_FRAMES * FRAME_BYTES];
    atomic_uint frames;
    atomic_bool failed;
    unsigned ticks;
};

static void process(void *userdata) {
    struct probe *p = userdata;
    struct pw_buffer *buffer = pw_stream_dequeue_buffer(p->stream);
    if (!buffer) return;
    struct spa_buffer *b = buffer->buffer;
    if (b->n_datas != 1 || !b->datas[0].data || !b->datas[0].chunk) {
        atomic_store(&p->failed, true);
        pw_stream_queue_buffer(p->stream, buffer);
        return;
    }
    struct spa_data *d = &b->datas[0];
    const struct spa_chunk *chunk = d->chunk;
    const uint32_t size = chunk->size;
    if (chunk->offset > d->maxsize || size > d->maxsize - chunk->offset ||
        size % FRAME_BYTES != 0) {
        atomic_store(&p->failed, true);
        pw_stream_queue_buffer(p->stream, buffer);
        return;
    }
    const uint8_t *src = (const uint8_t *)d->data + chunk->offset;
    unsigned used = atomic_load_explicit(&p->frames, memory_order_relaxed);
    unsigned incoming = size / FRAME_BYTES;
    /* Ignore leading graph silence before synthetic signal begins. */
    if (used == 0) {
        while (incoming && src[0] == 0 && src[1] == 0 &&
               src[2] == 0 && src[3] == 0) {
            src += FRAME_BYTES;
            --incoming;
        }
    }
    unsigned count = SPA_MIN(incoming, TARGET_FRAMES - used);
    if (count) {
        memcpy(p->pcm + used * FRAME_BYTES, src, count * FRAME_BYTES);
        atomic_store_explicit(&p->frames, used + count, memory_order_release);
    }
    pw_stream_queue_buffer(p->stream, buffer);
}

static void state_changed(void *userdata, enum pw_stream_state old,
                          enum pw_stream_state state, const char *error) {
    struct probe *p = userdata;
    (void)old;
    if (state == PW_STREAM_STATE_ERROR) {
        fprintf(stderr, "PipeWire stream error: %s\n", error ? error : "unknown");
        atomic_store(&p->failed, true);
        pw_main_loop_quit(p->loop);
    }
}

static void tick(void *userdata, uint64_t expirations) {
    struct probe *p = userdata;
    p->ticks += (unsigned)expirations;
    if (atomic_load_explicit(&p->frames, memory_order_acquire) == TARGET_FRAMES ||
        atomic_load(&p->failed) || p->ticks >= 150)
        pw_main_loop_quit(p->loop);
}

static const struct pw_stream_events events = {
    PW_VERSION_STREAM_EVENTS,
    .process = process,
    .state_changed = state_changed,
};

int main(int argc, char **argv) {
    if (argc != 3 || strcmp(argv[1], "--isolated-test-capture") != 0 ||
        !getenv("WAVELINK_ISOLATED_TEST")) {
        fputs("Test-only sink; requires isolated graph and explicit test capture.\n", stderr);
        return 2;
    }
    struct probe p = {0};
    atomic_init(&p.frames, 0);
    atomic_init(&p.failed, false);
    if (!atomic_is_lock_free(&p.frames) || !atomic_is_lock_free(&p.failed))
        return 3;
    pw_init(NULL, NULL);
    p.loop = pw_main_loop_new(NULL);
    if (!p.loop) return 3;
    p.stream = pw_stream_new_simple(pw_main_loop_get_loop(p.loop), "WaveLink test sink",
        pw_properties_new(
            PW_KEY_NODE_NAME, "wavelink.speaker.spike",
            PW_KEY_NODE_DESCRIPTION, "WaveLink Speaker",
            PW_KEY_MEDIA_TYPE, "Audio",
            PW_KEY_MEDIA_CATEGORY, "Playback",
            PW_KEY_MEDIA_CLASS, "Audio/Sink",
            "node.virtual", "true",
            "audio.position", "[ FL FR ]",
            NULL),
        &events, &p);
    if (!p.stream) {
        pw_main_loop_destroy(p.loop);
        pw_deinit();
        return 3;
    }
    uint8_t pod[1024];
    struct spa_pod_builder builder = SPA_POD_BUILDER_INIT(pod, sizeof(pod));
    struct spa_audio_info_raw info = SPA_AUDIO_INFO_RAW_INIT(
        .format = SPA_AUDIO_FORMAT_S16_LE, .rate = 48000, .channels = 2,
        .position = { SPA_AUDIO_CHANNEL_FL, SPA_AUDIO_CHANNEL_FR });
    const struct spa_pod *params[] = {
        spa_format_audio_raw_build(&builder, SPA_PARAM_EnumFormat, &info)
    };
    int rc = pw_stream_connect(p.stream, PW_DIRECTION_INPUT, PW_ID_ANY,
        PW_STREAM_FLAG_MAP_BUFFERS | PW_STREAM_FLAG_RT_PROCESS, params, 1);
    if (rc < 0) {
        atomic_store(&p.failed, true);
    } else {
        struct pw_loop *loop = pw_main_loop_get_loop(p.loop);
        p.timer = pw_loop_add_timer(loop, tick, &p);
        struct timespec period = { .tv_sec = 0, .tv_nsec = 100000000 };
        if (!p.timer || pw_loop_update_timer(loop, p.timer, &period, &period, false) < 0) {
            atomic_store(&p.failed, true);
        } else {
            pw_main_loop_run(p.loop);
        }
        if (p.timer) pw_loop_destroy_source(loop, p.timer);
    }
    pw_stream_destroy(p.stream);
    pw_main_loop_destroy(p.loop);
    pw_deinit();
    unsigned frames = atomic_load(&p.frames);
    if (atomic_load(&p.failed) || frames != TARGET_FRAMES) {
        fprintf(stderr, "Capture failed: %u/%u frames\n", frames, TARGET_FRAMES);
        return 4;
    }
    /* Test PCM export happens only after destroying the RT stream. */
    FILE *out = fopen(argv[2], "wb");
    if (!out) return 5;
    size_t written = fwrite(p.pcm, FRAME_BYTES, frames, out);
    int closed = fclose(out);
    if (written != frames || closed != 0) return 5;
    printf("Captured %u synthetic stereo frames\n", frames);
    return 0;
}
