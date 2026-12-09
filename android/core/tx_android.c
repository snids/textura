/* SPDX-License-Identifier: GPL-3.0-only */
/* Textura on Android: the layer over the plugin's bridge (tx_android.h). Float and threads are fine here: this is
 * the host side, the app itself stays integer. */
#include <pthread.h>
#include <stdatomic.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include "tx_android.h"

/* ---- the queue: many writers (a mutex among them), one reader (whoever owns the instance) */
#define QN 8192u
typedef struct { int32_t kind; uint32_t a; int32_t v; int64_t t; } cmd_t;
enum { K_MIDI = -1, K_PARAM = -2 };     /* else a TXP_EV_* */
static cmd_t q[QN];
static _Atomic uint32_t qw, qr, q_drop;
static pthread_mutex_t q_lock = PTHREAD_MUTEX_INITIALIZER;

/* ---- the instance and who owns it */
static txp_inst_t *inst;
static pthread_mutex_t own = PTHREAD_MUTEX_INITIALIZER;   /* the audio thread only tries it (never waits) */
static pthread_mutex_t life = PTHREAD_MUTEX_INITIALIZER;  /* init / start / stop / state among control calls */
static atomic_int active;               /* the instance is activated (the audio thread owns it) */
static atomic_int running;              /* audio is wanted (txa_audio_start .. txa_audio_stop) */
static double rate_now = 48000.0;
static _Atomic int64_t last_render_ns, prev_cb_ns;
static atomic_int load_avg, load_peak;
static float load_smooth;                /* (the audio thread's) */
static int peak_cur, peak_prev;
static int64_t peak_win;

static int64_t now_ns(void)
{
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (int64_t)ts.tv_sec * 1000000000LL + ts.tv_nsec;
}
static int64_t thread_ns(void)
{
    struct timespec ts;
    clock_gettime(CLOCK_THREAD_CPUTIME_ID, &ts);
    return (int64_t)ts.tv_sec * 1000000000LL + ts.tv_nsec;
}

static void q_put(int32_t kind, uint32_t a, int32_t v, int64_t t)
{
    uint32_t w;
    pthread_mutex_lock(&q_lock);
    w = atomic_load_explicit(&qw, memory_order_relaxed);
    if (w - atomic_load_explicit(&qr, memory_order_acquire) >= QN) atomic_fetch_add(&q_drop, 1u);
    else {
        q[w % QN] = (cmd_t){ kind, a, v, t };
        atomic_store_explicit(&qw, w + 1u, memory_order_release);
    }
    pthread_mutex_unlock(&q_lock);
}

/* the queue into the instance. Audio running: each at its frame in this buffer (cb0: the buffer's time, the arrival
 * window is the previous buffer's span: a constant one-buffer delay); stopped (frames 0): at once */
static void q_apply(uint32_t frames, int64_t win0, int64_t win1)
{
    uint32_t r = atomic_load_explicit(&qr, memory_order_relaxed), w = atomic_load_explicit(&qw, memory_order_acquire);
    for (; r != w; r++) {
        const cmd_t *c = &q[r % QN];
        uint32_t at = 0;
        if (frames && c->t > 0 && win1 > win0) {
            int64_t d = c->t - win0;
            if (d > 0) {
                double f = (double)d * (double)frames / (double)(win1 - win0);
                at = f >= frames ? frames - 1u : (uint32_t)f;
            }
        }
        if (frames) {
            if (c->kind == K_MIDI) txp_inst_midi(inst, at, (uint8_t)c->a, (uint8_t)(c->a >> 8), (uint8_t)(c->a >> 16));
            else if (c->kind == K_PARAM) txp_inst_param(inst, at, c->a, c->v);
            else txp_inst_event(inst, at, c->kind, c->a, c->v);
        } else {
            if (c->kind == K_MIDI) {
                uint8_t st = (uint8_t)c->a;
                if ((st & 0xF0u) == 0x90u || (st & 0xF0u) == 0x80u || st >= 0xF8u) continue;   /* (no audio: notes and
                                                    * the clock mean nothing) */
                txp_inst_event_now(inst, TXP_EV_MIDI, c->a, 0);
            } else if (c->kind == K_PARAM) txp_inst_param_now(inst, c->a, c->v);
            else txp_inst_event_now(inst, c->kind, c->a, c->v);
        }
    }
    atomic_store_explicit(&qr, r, memory_order_release);
}

/* ---- life */
int txa_init(void)
{
    int rc = 0;
    pthread_mutex_lock(&life);
    if (!inst) {
        inst = txp_inst_new();
        if (!inst || txp_inst_slot(inst) < 0) rc = -1;
        else {
            pthread_mutex_lock(&own);
            txp_inst_drain(inst);       /* (settled: the app's start done) */
            pthread_mutex_unlock(&own);
        }
    }
    pthread_mutex_unlock(&life);
    return rc;
}
static int activate_locked(double rate)  /* own held */
{
    if (txp_inst_activate(inst, rate)) return -1;
    rate_now = rate;
    atomic_store(&last_render_ns, now_ns());
    atomic_store(&prev_cb_ns, 0);
    atomic_store(&active, 1);
    return 0;
}
int txa_audio_start(double rate)
{
    int rc;
    if (!inst && txa_init()) return -1;
    pthread_mutex_lock(&life);
    pthread_mutex_lock(&own);
    if (atomic_load(&active)) { txp_inst_deactivate(inst); atomic_store(&active, 0); }
    q_apply(0, 0, 0);                   /* (what came while stopped) */
    rc = activate_locked(rate);
    atomic_store(&running, rc == 0);
    pthread_mutex_unlock(&own);
    pthread_mutex_unlock(&life);
    return rc;
}
void txa_audio_stop(void)
{
    if (!inst) return;
    pthread_mutex_lock(&life);
    atomic_store(&running, 0);
    pthread_mutex_lock(&own);
    if (atomic_load(&active)) { txp_inst_deactivate(inst); atomic_store(&active, 0); }
    q_apply(0, 0, 0);
    txp_inst_drain(inst);
    pthread_mutex_unlock(&own);
    pthread_mutex_unlock(&life);
    atomic_store(&load_avg, 0);
}
uint32_t txa_latency(void) { return inst ? txp_inst_latency(inst) : 0u; }
int txa_audio_running(void) { return atomic_load(&active); }
double txa_audio_rate(void) { return rate_now; }

void txa_pump(void)
{
    if (!inst) return;
    pthread_mutex_lock(&life);
    if (atomic_load(&active) && now_ns() - atomic_load(&last_render_ns) > 250000000LL) {
        /* the stream went quiet without a word: the control thread takes the app (the next txa_render, if one
         * comes, activates it again) */
        pthread_mutex_lock(&own);
        if (atomic_load(&active)) { txp_inst_deactivate(inst); atomic_store(&active, 0); }
        pthread_mutex_unlock(&own);
        atomic_store(&load_avg, 0);
    }
    if (!atomic_load(&active)) {
        pthread_mutex_lock(&own);
        if (!atomic_load(&active)) {
            q_apply(0, 0, 0);
            txp_inst_drain(inst);
        }
        pthread_mutex_unlock(&own);
    }
    pthread_mutex_unlock(&life);
}

/* ---- the audio thread */
#define CH 512u
void txa_render(float *lr, uint32_t frames)
{
    static float l[CH], r[CH];
    int64_t t0 = now_ns(), c0 = thread_ns(), prev;
    uint32_t done = 0, i;
    if (!inst || pthread_mutex_trylock(&own)) { memset(lr, 0, 2u * frames * sizeof *lr); return; }
    if (!atomic_load(&active) && atomic_load(&running)) {   /* (back after a stall) */
        txp_inst_drain(inst);
        (void)activate_locked(rate_now);
    }
    if (!atomic_load(&active)) {
        pthread_mutex_unlock(&own);
        memset(lr, 0, 2u * frames * sizeof *lr);
        return;
    }
    prev = atomic_exchange(&prev_cb_ns, t0);
    if (!prev || t0 - prev > 200000000LL) prev = t0 - (int64_t)(frames * 1e9 / rate_now);
    q_apply(frames, prev, t0);
    while (done < frames) {
        uint32_t n = frames - done < CH ? frames - done : CH;
        txp_inst_render(inst, l, r, n, 0u);     /* (no host tempo: the app's own, or the MIDI clock it follows) */
        for (i = 0; i < n; i++) { lr[2u * (done + i)] = l[i]; lr[2u * (done + i) + 1u] = r[i]; }
        done += n;
    }
    pthread_mutex_unlock(&own);
    atomic_store(&last_render_ns, t0);
    {                                   /* the load: CPU time against the frames' own time */
        double span = frames / rate_now * 1e9, pc = (double)(thread_ns() - c0) * 100.0 / (span > 0 ? span : 1);
        int p = (int)(pc + 0.5);
        load_smooth += (float)(pc - load_smooth) * (1.0f / 32.0f);
        atomic_store(&load_avg, (int)(load_smooth + 0.5f));
        if (t0 - peak_win > 2000000000LL) { peak_prev = peak_cur; peak_cur = 0; peak_win = t0; }   /* (the highest
                                                    * of this window and the last: 2 to 4 s) */
        if (p > peak_cur) peak_cur = p;
        atomic_store(&load_peak, peak_cur > peak_prev ? peak_cur : peak_prev);
    }
}

/* ---- writes */
void txa_midi(uint8_t st, uint8_t d1, uint8_t d2, int64_t t_ns)
{
    int64_t n = now_ns();
    if (st < 0x80u || st == 0xF0u || st == 0xF7u) return;
    if (t_ns <= 0 || t_ns > n || n - t_ns > 50000000LL) t_ns = n;   /* (a stamp from elsewhere: arrival) */
    q_put(K_MIDI, (uint32_t)st | (uint32_t)(d1 & 127u) << 8 | (uint32_t)(d2 & 127u) << 16, 0, t_ns);
}
void txa_param(uint32_t id, int32_t v) { q_put(K_PARAM, id, v, 0); }
void txa_event(int kind, uint32_t a, int32_t v) { q_put(kind, a, v, 0); }
void txa_save_user(int slot, const char *name)
{
    char nm[12] = {0};
    uint32_t i;
    if (slot < 0 || slot >= (int)TXP_USER_N) return;
    snprintf(nm, sizeof nm, "%s", name ? name : "");
    for (i = 0; i < 11u; i += 4u)
        q_put(TXP_EV_NAME, i, (int32_t)((uint32_t)(uint8_t)nm[i] | (uint32_t)(uint8_t)nm[i + 1u] << 8 |
                                       (uint32_t)(uint8_t)nm[i + 2u] << 16 |
                                       (i + 3u < 11u ? (uint32_t)(uint8_t)nm[i + 3u] << 24 : 0u)), 0);
    q_put(TXP_EV_SAVE, (uint32_t)slot, 0, 0);
}
void txa_all_off(void) { q_put(TXP_EV_RELEASE, 0, 0, 0); }

/* ---- the tables */
uint32_t txa_nparams(void) { uint32_t n; txp_params(&n); return n; }
const txp_param_t *txa_param_at(uint32_t idx)
{
    uint32_t n;
    const txp_param_t *t = txp_params(&n);
    return idx < n ? &t[idx] : 0;
}
int txa_param_index(uint32_t id) { return txp_param_index(id); }
const txp_catalog_t *txa_catalog(void) { return txp_catalog(); }

/* the movement's choices (copied from firmware/src/mod.c and engines/ tx_env_params order, as plugin/gui_core.c does) */
static const char *const N_LSHAPE[] = {"SINE", "TRI", "SAW UP", "SAW DN", "SQUARE", "PULSE", "S&H", "SMOOTH", "DRIFT",
                                       "GUSTS", "CHAOS", "STEPS"};
static const char *const N_LMODE[] = {"FREE", "KEY", "LANE 1", "LANE 2", "LANE 3", "LANE 4", "ONE-SHOT"};
static const char *const N_LSYNC[] = {"FREE", "1/32T", "1/32", "1/16T", "1/16", "1/16D", "1/8T", "1/8", "1/8D", "1/4T",
                                      "1/4", "1/4D", "1/2T", "1/2", "1/2D", "1/1T", "1 BAR", "1D", "2 BAR", "4 BAR",
                                      "8 BAR", "16 BAR", "32 BAR", "64 BAR"};
static const char *const N_MSRC[] = {"NONE", "LFO 1", "LFO 2", "LFO 3", "LFO 4", "LFO 5", "LFO 6", "LFO 7", "LFO 8",
                                     "VELOCITY", "MOD WHEEL", "AFTERTOUCH", "CC", "ACTIVE", "RANDOM", "CONSTANT",
                                     "ENV 1", "ENV 2", "FOLLOW 1", "FOLLOW 2"};
static const char *const N_ETRIG[] = {"KEY", "LANE 1", "LANE 2", "LANE 3", "LANE 4", "EVENTS 1", "EVENTS 2", "EVENTS 3",
                                      "EVENTS 4", "RANDOM", "LFO 1", "LFO 2", "LFO 3", "LFO 4", "LFO 5", "LFO 6",
                                      "LFO 7", "LFO 8", "START"};
static const char *const N_FIN[] = {"LEVEL 1", "LEVEL 2", "LEVEL 3", "LEVEL 4", "RATE 1", "RATE 2", "RATE 3", "RATE 4",
                                    "MIX", "GRAIN"};
#define NN(a) (int32_t)(sizeof a / sizeof a[0])
static int ends(const char *s, const char *e)
{
    size_t a = strlen(s), b = strlen(e);
    return a >= b && !strcmp(s + a - b, e);
}
static int pick(const char *const *tab, int32_t n, int32_t v, char *out, uint32_t len)
{
    if (v < 0 || v >= n) return -1;
    snprintf(out, len, "%s", tab[v]);
    return 0;
}
static int target_text(int32_t t, char *out, uint32_t len)
{
    const txp_catalog_t *c = txp_catalog();
    uint32_t id;
    int i;
    const txp_param_t *p;
    if (t <= 0) { snprintf(out, len, "NONE"); return 0; }
    if ((uint32_t)t >= c->nmt || c->mt_lane[t] == 0xFFu) { snprintf(out, len, "-"); return 0; }
    id = c->mt_id[t][c->mt_lane[t] < 4u ? c->mt_lane[t] : 0u];
    if (id == 0xFFFFu || (i = txp_param_index(id)) < 0 || !(p = txa_param_at((uint32_t)i))) {
        snprintf(out, len, "TARGET %d", (int)t);
        return 0;
    }
    if (c->mt_lane[t] == 4u) {          /* all lanes: the lane's name without its "L1 " */
        const char *s = strchr(p->name, ' ');
        snprintf(out, len, "ALL %s", s ? s + 1 : p->name);
    } else snprintf(out, len, "%s", p->name);
    return 0;
}
int txa_value_text(uint32_t idx, int32_t v, char *out, uint32_t n)
{
    const txp_param_t *p = txa_param_at(idx);
    uint32_t sc;
    if (!p || !n) return -1;
    sc = p->id >> 8;
    if (sc == 5u) {                     /* the LFOs */
        if (ends(p->name, " SHAPE")) return pick(N_LSHAPE, NN(N_LSHAPE), v, out, n);
        if (ends(p->name, " SYNC")) return pick(N_LSYNC, NN(N_LSYNC), v, out, n);
        if (ends(p->name, " MODE")) return pick(N_LMODE, NN(N_LMODE), v, out, n);
        if (ends(p->name, " RESTART")) { snprintf(out, n, "%s", v ? "ON" : "OFF"); return 0; }
    } else if (sc == 6u) {              /* the envelopes, the followers */
        if (ends(p->name, " TRIGGER")) return pick(N_ETRIG, NN(N_ETRIG), v, out, n);
        if (ends(p->name, " INPUT")) return pick(N_FIN, NN(N_FIN), v, out, n);
        if (ends(p->name, " LOOP")) { snprintf(out, n, "%s", v ? "ON" : "OFF"); return 0; }
    } else if (sc == 7u) {              /* the matrix */
        if (ends(p->name, " SOURCE")) return pick(N_MSRC, NN(N_MSRC), v, out, n);
        if (ends(p->name, " TARGET")) return target_text(v, out, n);
        if (ends(p->name, " DEPTH")) { snprintf(out, n, "%+d %%", (int)v - 100); return 0; }
    }
    return txp_param_text(idx, v, out, n);
}

/* ---- reads */
int txa_snap(txp_snap_t *out) { return inst ? txp_inst_snap(inst, out) : -1; }
void txa_activity(uint32_t ev[TXA_LANES], uint32_t pk[TXA_LANES])
{
    static uint8_t e[64][TXP_LANES], p[64][TXP_LANES];
    static uint32_t seen;
    uint32_t total, n, b, k;
    memset(ev, 0, TXA_LANES * sizeof *ev);
    memset(pk, 0, TXA_LANES * sizeof *pk);
    if (!inst) return;
    total = txp_inst_act(inst, e, p, 1);
    n = total - seen;
    if (n > 64u) n = 64u;
    if (!n) return;
    total = txp_inst_act(inst, e, p, n);
    seen = total;
    for (b = 0; b < n; b++)
        for (k = 0; k < TXA_LANES; k++) {
            ev[k] += e[b][k];
            if (p[b][k] > pk[k]) pk[k] = p[b][k];
        }
}

/* ---- the state */
int txa_state_get(char *buf, int n)
{
    int rc;
    if (!inst) return -1;
    pthread_mutex_lock(&life);
    if (atomic_load(&active)) rc = txp_inst_state_get(inst, buf, n);   /* (the audio side captures it) */
    else {
        pthread_mutex_lock(&own);
        q_apply(0, 0, 0);
        rc = txp_inst_state_get(inst, buf, n);
        pthread_mutex_unlock(&own);
    }
    pthread_mutex_unlock(&life);
    return rc < 0 ? -1 : (int)strlen(buf);
}
int txa_state_set(const char *json)
{
    int rc;
    if (!inst) return -1;
    pthread_mutex_lock(&life);
    if (atomic_load(&active)) rc = txp_inst_state_set(inst, json);    /* (into the mailbox: the next step) */
    else {
        pthread_mutex_lock(&own);
        q_apply(0, 0, 0);
        rc = txp_inst_state_set(inst, json);
        pthread_mutex_unlock(&own);
    }
    pthread_mutex_unlock(&life);
    return rc;
}

int32_t txa_load(void) { return atomic_load(&load_avg); }
int32_t txa_load_peak(void) { return atomic_load(&load_peak); }
uint32_t txa_dropped(void) { return atomic_load(&q_drop); }
