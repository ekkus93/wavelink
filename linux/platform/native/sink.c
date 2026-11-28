/* Long-lived per-user PipeWire Audio/Sink. No PCM file writes. */
#include <pipewire/pipewire.h>
#include <spa/param/audio/format-utils.h>
#include <stdatomic.h>
#include <stdint.h>
#include <stdbool.h>
#include <stdlib.h>
#include <errno.h>

typedef void (*wl_pcm_cb)(void *, const int16_t *, size_t);

struct wl_sink {
    struct pw_thread_loop *loop;
    struct pw_stream *stream;
    wl_pcm_cb callback;
    void *user;
    atomic_int state;
};

static void process(void *data) {
    struct wl_sink *s = data;
    struct pw_buffer *b = pw_stream_dequeue_buffer(s->stream);
    if (!b) return;
    struct spa_buffer *buf = b->buffer;
    if (buf->n_datas != 1 || !buf->datas[0].data || !buf->datas[0].chunk) {
        atomic_store(&s->state, -EIO);
    } else {
        struct spa_data *d = &buf->datas[0];
        uint32_t offset = d->chunk->offset, size = d->chunk->size;
        if (offset > d->maxsize || size > d->maxsize - offset ||
            size % 4 != 0 ||
            ((uintptr_t)d->data + offset) % _Alignof(int16_t) != 0) {
            atomic_store(&s->state, -EIO);
        } else if (size && atomic_load(&s->state) >= 0) {
            s->callback(s->user, (const int16_t *)((uint8_t *)d->data + offset), size / 2);
        }
    }
    pw_stream_queue_buffer(s->stream, b);
}

static void changed(void *data, enum pw_stream_state old,
                    enum pw_stream_state state, const char *error) {
    struct wl_sink *s = data;
    (void)old; (void)error;
    if (state == PW_STREAM_STATE_ERROR || state == PW_STREAM_STATE_UNCONNECTED)
        atomic_store(&s->state, -EIO);
    else if (atomic_load(&s->state) >= 0)
        atomic_store(&s->state, state == PW_STREAM_STATE_STREAMING ? 2 :
            state == PW_STREAM_STATE_PAUSED ? 1 : 0);
}

static void format_changed(void *data, uint32_t id, const struct spa_pod *param) {
    struct wl_sink *s = data;
    if (id != SPA_PARAM_Format || !param) return;
    struct spa_audio_info_raw info = {0};
    if (spa_format_audio_raw_parse(param, &info) < 0 ||
        info.format != SPA_AUDIO_FORMAT_S16_LE || info.rate != 48000 ||
        info.channels != 2 || info.position[0] != SPA_AUDIO_CHANNEL_FL ||
        info.position[1] != SPA_AUDIO_CHANNEL_FR)
        atomic_store(&s->state, -EINVAL);
}

static const struct pw_stream_events events = {
    PW_VERSION_STREAM_EVENTS,
    .process = process,
    .state_changed = changed,
    .param_changed = format_changed,
};

void *wl_sink_start(wl_pcm_cb callback, void *user) {
    if (!callback || !user) return NULL;
    struct wl_sink *s = calloc(1, sizeof(*s));
    if (!s) return NULL;
    s->callback = callback;
    s->user = user;
    atomic_init(&s->state, 0);
    if (!atomic_is_lock_free(&s->state)) { free(s); return NULL; }
    pw_init(NULL, NULL);
    s->loop = pw_thread_loop_new("wavelink-audio", NULL);
    if (!s->loop) goto fail;
    if (pw_thread_loop_start(s->loop) < 0) goto fail;
    pw_thread_loop_lock(s->loop);
    s->stream = pw_stream_new_simple(pw_thread_loop_get_loop(s->loop), "WaveLink Speaker",
        pw_properties_new(
            PW_KEY_NODE_NAME, "wavelink.speaker",
            PW_KEY_NODE_DESCRIPTION, "WaveLink Speaker",
            PW_KEY_MEDIA_TYPE, "Audio",
            PW_KEY_MEDIA_CATEGORY, "Playback",
            PW_KEY_MEDIA_CLASS, "Audio/Sink",
            "node.virtual", "true",
            "audio.position", "[ FL FR ]",
            NULL),
        &events, s);
    int rc = -EIO;
    if (s->stream) {
        uint8_t pod[1024];
        struct spa_pod_builder builder = SPA_POD_BUILDER_INIT(pod, sizeof(pod));
        struct spa_audio_info_raw info = SPA_AUDIO_INFO_RAW_INIT(
            .format = SPA_AUDIO_FORMAT_S16_LE, .rate = 48000, .channels = 2,
            .position = { SPA_AUDIO_CHANNEL_FL, SPA_AUDIO_CHANNEL_FR });
        const struct spa_pod *params[] = {
            spa_format_audio_raw_build(&builder, SPA_PARAM_EnumFormat, &info)
        };
        rc = pw_stream_connect(s->stream, PW_DIRECTION_INPUT, PW_ID_ANY,
            PW_STREAM_FLAG_MAP_BUFFERS | PW_STREAM_FLAG_RT_PROCESS, params, 1);
    }
    if (rc < 0 && s->stream) { pw_stream_destroy(s->stream); s->stream = NULL; }
    pw_thread_loop_unlock(s->loop);
    if (rc >= 0) return s;
    pw_thread_loop_stop(s->loop);
fail:
    if (s->loop) pw_thread_loop_destroy(s->loop);
    pw_deinit();
    free(s);
    return NULL;
}

int wl_sink_state(void *handle) {
    struct wl_sink *s = handle;
    return s ? atomic_load(&s->state) : -EINVAL;
}

void wl_sink_stop(void *handle) {
    struct wl_sink *s = handle;
    if (!s) return;
    pw_thread_loop_lock(s->loop);
    pw_stream_destroy(s->stream);
    pw_thread_loop_unlock(s->loop);
    pw_thread_loop_stop(s->loop);
    pw_thread_loop_destroy(s->loop);
    pw_deinit();
    free(s);
}
