/* PipeWire-Pulse control protocol, using libpulse without shell commands.
 * Run exclusively on the non-audio control worker. All waits are bounded.
 * Never change physical sink volume; default restoration is owned by Rust. */
#include <pulse/pulseaudio.h>
#include <stdint.h>
#include <stdbool.h>
#include <stdio.h>
#include <string.h>
#include <time.h>
#include <errno.h>

#define WL_NAME_MAX 256
#define WL_SINK "wavelink.speaker"
struct wl_audio_info {
    char current[WL_NAME_MAX];
    int present;
    int volume;
    int muted;
};
struct control {
    pa_mainloop *loop;
    pa_context *ctx;
    int done, ok;
    struct wl_audio_info *info;
    pa_cvolume volume;
    int found;
};

static uint64_t ms(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (uint64_t)ts.tv_sec * 1000 + ts.tv_nsec / 1000000;
}
static int iterate(struct control *c) {
    int ret = 0;
    if (pa_mainloop_iterate(c->loop, 0, &ret) < 0) return -1;
    struct timespec pause = { .tv_nsec = 1000000 };
    nanosleep(&pause, NULL);
    return 0;
}
static void close_control(struct control *c) {
    if (c->ctx) {
        pa_context_disconnect(c->ctx);
        pa_context_unref(c->ctx);
    }
    if (c->loop) pa_mainloop_free(c->loop);
}
static int open_control(struct control *c) {
    memset(c, 0, sizeof(*c));
    c->loop = pa_mainloop_new();
    if (!c->loop) return -1;
    c->ctx = pa_context_new(pa_mainloop_get_api(c->loop), "WaveLink control");
    if (!c->ctx || pa_context_connect(c->ctx, NULL, PA_CONTEXT_NOAUTOSPAWN, NULL) < 0)
        return -1;
    uint64_t deadline = ms() + 600;
    while (ms() < deadline) {
        pa_context_state_t state = pa_context_get_state(c->ctx);
        if (state == PA_CONTEXT_READY) return 0;
        if (!PA_CONTEXT_IS_GOOD(state) || iterate(c) < 0) break;
    }
    return -1;
}
static int wait_op(struct control *c, pa_operation *op) {
    if (!op) return -1;
    uint64_t deadline = ms() + 600;
    while (!c->done && ms() < deadline &&
           PA_CONTEXT_IS_GOOD(pa_context_get_state(c->ctx)) &&
           pa_operation_get_state(op) == PA_OPERATION_RUNNING) {
        if (iterate(c) < 0) break;
    }
    int success = c->done && c->ok;
    if (pa_operation_get_state(op) == PA_OPERATION_RUNNING) pa_operation_cancel(op);
    pa_operation_unref(op);
    c->done = c->ok = 0;
    return success ? 0 : -1;
}
static void server_cb(pa_context *ctx, const pa_server_info *i, void *user) {
    (void)ctx;
    struct control *c = user;
    if (i && i->default_sink_name && strlen(i->default_sink_name) < WL_NAME_MAX) {
        strcpy(c->info->current, i->default_sink_name);
        c->ok = 1;
    }
    c->done = 1;
}
static void sink_cb(pa_context *ctx, const pa_sink_info *i, int eol, void *user) {
    struct control *c = user;
    if (eol) {
        c->ok = eol > 0 || pa_context_errno(ctx) == PA_ERR_NOENTITY;
        c->done = 1;
        return;
    }
    if (!i) return;
    c->found = 1;
    c->volume = i->volume;
    if (c->info) {
        c->info->present = 1;
        c->info->volume = (int)((uint64_t)pa_cvolume_avg(&i->volume) * 100 / PA_VOLUME_NORM);
        c->info->muted = i->mute != 0;
    }
}
static void success_cb(pa_context *ctx, int success, void *user) {
    (void)ctx;
    struct control *c = user;
    c->ok = success;
    c->done = 1;
}
static int get_sink(struct control *c, const char *name) {
    c->found = 0;
    return wait_op(c, pa_context_get_sink_info_by_name(c->ctx, name, sink_cb, c));
}
int wl_audio_info(struct wl_audio_info *out) {
    if (!out) return -1;
    memset(out, 0, sizeof(*out));
    struct control c;
    int rc = open_control(&c);
    if (!rc) {
        c.info = out;
        rc = wait_op(&c, pa_context_get_server_info(c.ctx, server_cb, &c));
        if (!rc) rc = get_sink(&c, WL_SINK);
    }
    close_control(&c);
    return rc;
}
/* Compare current default just before setting; no atomic CAS in Pulse API.
 * Refuse if target disappeared or current changed. Never guess a sink. */
int wl_audio_default(const char *expected, const char *target) {
    if (!expected || !target || !*target || strlen(target) >= WL_NAME_MAX) return -1;
    struct control c;
    struct wl_audio_info info = {0};
    int rc = open_control(&c);
    if (!rc) {
        rc = get_sink(&c, target);
        if (!rc && !c.found) rc = -1;
        c.info = &info;
        if (!rc) rc = wait_op(&c, pa_context_get_server_info(c.ctx, server_cb, &c));
        if (!rc && strcmp(info.current, expected) != 0) rc = -1;
        if (!rc) rc = wait_op(&c, pa_context_set_default_sink(c.ctx, target, success_cb, &c));
    }
    close_control(&c);
    return rc;
}
int wl_audio_volume(unsigned percent) {
    if (percent > 100) return -1;
    struct control c;
    int rc = open_control(&c);
    if (!rc) {
        rc = get_sink(&c, WL_SINK);
        if (!rc && !c.found) rc = -1;
        if (!rc) {
            pa_cvolume_set(&c.volume, c.volume.channels, percent * PA_VOLUME_NORM / 100);
            rc = wait_op(&c, pa_context_set_sink_volume_by_name(c.ctx, WL_SINK, &c.volume, success_cb, &c));
        }
    }
    close_control(&c);
    return rc;
}
int wl_audio_mute(int muted) {
    struct control c;
    int rc = open_control(&c);
    if (!rc) {
        rc = get_sink(&c, WL_SINK);
        if (!rc && !c.found) rc = -1;
        if (!rc) rc = wait_op(&c, pa_context_set_sink_mute_by_name(c.ctx, WL_SINK, muted != 0, success_cb, &c));
    }
    close_control(&c);
    return rc;
}

/* Fixed 250 ms quiet stereo test signal. Explicit sink, DONT_MOVE, verify
 * actual target before writing any PCM; never fall back to physical output. */
typedef int (*wl_cancel_cb)(const void *);
int wl_audio_tone(wl_cancel_cb cancelled, const void *user) {
    struct control c;
    int rc = open_control(&c);
    pa_stream *stream = NULL;
    if (!rc) {
        rc = get_sink(&c, WL_SINK);
        if (!rc && !c.found) rc = -1;
    }
    if (!rc) {
        pa_sample_spec spec = { .format = PA_SAMPLE_S16LE, .rate = 48000, .channels = 2 };
        stream = pa_stream_new(c.ctx, "WaveLink test sound", &spec, NULL);
        if (!stream || pa_stream_connect_playback(stream, WL_SINK, NULL, PA_STREAM_DONT_MOVE, NULL, NULL) < 0)
            rc = -1;
    }
    uint64_t deadline = ms() + 1200;
    while (!rc && pa_stream_get_state(stream) != PA_STREAM_READY && ms() < deadline) {
        if (cancelled(user)) { rc = -1; break; }
        if (!PA_STREAM_IS_GOOD(pa_stream_get_state(stream)) || iterate(&c) < 0) rc = -1;
    }
    if (!rc && (pa_stream_get_state(stream) != PA_STREAM_READY ||
        !pa_stream_get_device_name(stream) || strcmp(pa_stream_get_device_name(stream), WL_SINK))) rc = -1;
    unsigned frame = 0;
    while (!rc && frame < 12000 && ms() < deadline) {
        if (cancelled(user)) { rc = -1; break; }
        if (pa_stream_get_state(stream) != PA_STREAM_READY ||
            !pa_stream_get_device_name(stream) || strcmp(pa_stream_get_device_name(stream), WL_SINK)) {
            rc = -1; break;
        }
        size_t writable = pa_stream_writable_size(stream);
        if (writable == (size_t)-1) { rc = -1; break; }
        unsigned n = (unsigned)(writable / 4 > 480 ? 480 : writable / 4);
        if (n > 12000 - frame) n = 12000 - frame;
        if (n) {
            int16_t pcm[960];
            for (unsigned j = 0; j < n; ++j) {
                unsigned f = frame + j;
                int x = (int)(f % 48);
                int triangle = x < 24 ? x * 2 - 24 : 72 - x * 2;
                unsigned fade = f < 240 ? f : 12000 - f < 240 ? 12000 - f : 240;
                int16_t sample = (int16_t)(triangle * 80 * (int)fade / 240);
                pcm[2*j] = pcm[2*j+1] = sample;
            }
            if (pa_stream_write(stream, pcm, n * 4, NULL, 0, PA_SEEK_RELATIVE) < 0) rc = -1;
            frame += n;
        }
        if (iterate(&c) < 0) rc = -1;
    }
    if (frame != 12000) rc = -1;
    if (!rc) {
        pa_operation *op = pa_stream_drain(stream, (pa_stream_success_cb_t)NULL, NULL);
        if (!op) rc = -1;
        else {
            while (pa_operation_get_state(op) == PA_OPERATION_RUNNING && ms() < deadline) {
                if (cancelled(user) || iterate(&c) < 0) { rc = -1; break; }
            }
            if (pa_operation_get_state(op) != PA_OPERATION_DONE) {
                pa_operation_cancel(op); rc = -1;
            }
            pa_operation_unref(op);
        }
    }
    if (stream) { pa_stream_disconnect(stream); pa_stream_unref(stream); }
    close_control(&c);
    return rc;
}
