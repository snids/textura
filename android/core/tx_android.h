/* SPDX-License-Identifier: GPL-3.0-only */
/* Textura on Android: the C interface the app calls (android/app/src/main/cpp/native-lib.cpp through JNI).
 *
 * It is a thin layer over the desktop plugin's bridge (plugin/src/bridge.h): one instance, one slot of the app
 * (firmware/src/textura.c unchanged, over web/web_hal.c, the HQ build with 16 lanes), the bridge's resampler to the
 * tablet's own rate. What this layer adds:
 *   - threads: the bridge's instance belongs to one thread at a time. While audio runs, that is the audio thread
 *     (txa_render); every write from another thread (MIDI, the screen) goes through a queue the audio thread takes at
 *     its next call. While audio is stopped, txa_pump (the control thread) applies the queue and runs the app until
 *     what it started is done. Audio that stops without word (no txa_render for 250 ms) is treated as stopped.
 *   - MIDI timing: each message carries its arrival time; it acts at the matching frame of the next buffer (a
 *     constant delay of one buffer), so MIDI clock from a sequencer reaches the app's clock follower evenly spaced.
 *   - the names of every choice (the movement's: LFO shapes, matrix sources and targets ...), which the bridge
 *     leaves as numbers;
 *   - the audio thread's load.
 * Every function is safe from any thread unless it says otherwise. */
#ifndef TX_ANDROID_H
#define TX_ANDROID_H
#include <stdint.h>
#include "bridge.h"

#ifdef __cplusplus
extern "C" {
#endif

#define TXA_LANES 16u

/* ---- life (the control thread) */
int txa_init(void);                     /* the app booted, once (0 ok); later calls do nothing */
int txa_audio_start(double rate);       /* audio is starting at this rate (0 ok; -1 a rate it cannot play) */
void txa_audio_stop(void);              /* audio stopped: the control thread owns the app again */
uint32_t txa_latency(void);             /* frames, at the audio rate */
void txa_pump(void);                    /* every ~10 ms: while audio is stopped, the queue applied and settled; a
                                         * stream that went quiet without word noticed */

/* ---- the audio thread */
void txa_render(float *lr, uint32_t frames);   /* interleaved stereo, any frame count */

/* ---- writes (queued; any thread). t_ns: the message's arrival, CLOCK_MONOTONIC ns (0: now) */
void txa_midi(uint8_t st, uint8_t d1, uint8_t d2, int64_t t_ns);
void txa_param(uint32_t id, int32_t v);         /* a host parameter (bridge.h txp_param_t id), 0 .. hi */
void txa_event(int kind, uint32_t a, int32_t v);   /* bridge.h TXP_EV_* */
void txa_save_user(int slot, const char *name); /* the scene that plays into U01 + slot, named (11 characters) */
void txa_all_off(void);                         /* every note let go */

/* ---- the tables (constant) */
uint32_t txa_nparams(void);
const txp_param_t *txa_param_at(uint32_t idx);
int txa_param_index(uint32_t id);               /* -1 unknown */
int txa_value_text(uint32_t idx, int32_t v, char *out, uint32_t n);   /* v's name or text; 0 ok */
const txp_catalog_t *txa_catalog(void);

/* ---- what the app shows (the latest published) */
int txa_snap(txp_snap_t *out);                  /* 0 ok */
/* each lane's activity since the last call (one reader): its engine events and its peak (0 silent, 1 .. 255 =
 * -72 .. 0 dBFS) */
void txa_activity(uint32_t ev[TXA_LANES], uint32_t pk[TXA_LANES]);

/* ---- the state (the control thread): JSON text */
int txa_state_get(char *buf, int n);            /* its length, -1 failed */
int txa_state_set(const char *json);            /* 0 ok, -1 unreadable (nothing changed) */

/* ---- health */
int32_t txa_load(void);                         /* the audio thread's CPU time against the audio's own, % (smoothed) */
int32_t txa_load_peak(void);                    /* the highest single call lately, % */
uint32_t txa_dropped(void);                     /* writes lost to a full queue */
int txa_audio_running(void);
double txa_audio_rate(void);

#ifdef __cplusplus
}
#endif
#endif
