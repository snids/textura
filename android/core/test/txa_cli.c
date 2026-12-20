/* SPDX-License-Identifier: GPL-3.0-only */
/* The Android core's desktop test (android/core/tx_android.h), through the public interface only, as the app uses it.
 *   txa_cli check      every sound of the catalogue on a lane, MIDI routing by channel, parameters and their names,
 *                      the state round trip, a broken state refused, MIDI clock followed, stopped audio (the control
 *                      thread applies the writes), the load with sixteen lanes
 *   txa_cli threads S  a real-time audio thread (192-frame bursts at 48 kHz), a MIDI thread (notes, CCs, clock), a
 *                      control thread (parameters, sounds, presets, the state, the dice) for S seconds; then the audio
 *                      thread stalls and the control calls must still return; then it comes back
 * Exit code: the number of failures. */
#include <math.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <time.h>
#include "tx_android.h"
#include "txp_ui.h"

#define RATE 48000.0
static int fails;
#define CHECK(c, ...) do { if (!(c)) { fails++; printf("FAIL %s:%d: ", __FILE__, __LINE__); printf(__VA_ARGS__); puts(""); } } while (0)

static float buf[2 * 48000];
/* n frames rendered, in bursts of 192; the RMS (dBFS) and the peak; non-finite or over full scale fails */
static double render(uint32_t n, double *peak)
{
    double e = 0, pk = 0;
    uint32_t i, done = 0;
    while (done < n) {
        uint32_t b = n - done < 192u ? n - done : 192u;
        txa_render(buf, b);
        for (i = 0; i < 2u * b; i++) {
            double v = buf[i];
            if (!isfinite(v) || fabs(v) > 1.0) { fails++; printf("FAIL: sample %g\n", v); return -999; }
            e += v * v;
            if (fabs(v) > pk) pk = fabs(v);
        }
        done += b;
    }
    if (peak) *peak = pk;
    return 10.0 * log10(e / (2.0 * n) + 1e-20);
}
static void sleep_ms(int ms)
{
    struct timespec ts = { ms / 1000, (long)(ms % 1000) * 1000000L };
    nanosleep(&ts, 0);
}
static txp_snap_t sn;
static void snap(void) { CHECK(!txa_snap(&sn), "snap"); }
static int pv(uint32_t id)
{
    int i = txa_param_index(id);
    return i < 0 ? -1 : sn.pv[i];
}
static void settle(int blocks) { double pk; (void)render(256u * (uint32_t)blocks, &pk); }

/* each lane's effects (TX_LANE_FX): lane 1 alone, a closed low-pass and a hall with nothing dry; the lane switched out
 * of the FILTER sounds as with the FILTER open (near: the rain's level swings by some dB); switched out of the REVERB,
 * it leaves no tail. (The mix itself, exact: a switched-out lane sounds as with that effect off) */
#define G(i) TXP_ID_GLOB(i)
static void lane_fx(void)
{
    uint32_t k, fo = TXP_ID_LANE(0, TXP_PL_FXOFF);
    double a, b, o, t0, t1;
    for (k = 1; k < 16u; k++) txa_event(TXP_EV_LANERUN, k, 0);
    txa_event(TXP_EV_LANERUN, 0, 1);
    settle(200);
    txa_param(G(52 + 1), 0);                    /* (params.c PG_MF0 + LOW PASS: 20 Hz) */
    settle(100); a = render(48000u * 2u, 0);
    txa_param(fo, TXP_FXOFF_FILTER);
    settle(100); b = render(48000u * 2u, 0);
    txa_param(G(52 + 1), 127);
    txa_param(fo, 0);
    settle(100); o = render(48000u * 2u, 0);
    printf("lane fx: filter closed %.1f dB, the lane out of it %.1f, open %.1f\n", a, b, o);
    CHECK(b > a + 15.0, "the lane out of the FILTER: louder (%.1f vs %.1f)", b, a);
    CHECK(fabs(b - o) < 10.0, "the lane out of the FILTER: near it open (%.1f vs %.1f; the sound's own swings)", b, o);
    txa_param(G(16 + 0), 3);                    /* (PG_REVERB0: TYPE infinite, DECAY ~60 s) */
    txa_param(G(16 + 2), 119);
    txa_param(G(16 + 1), 64);
    txa_param(fo, TXP_FXOFF_REVERB);
    settle(300);
    txa_event(TXP_EV_LANERUN, 0, 0);
    settle(800); t0 = render(48000u, 0);
    txa_param(fo, 0);
    txa_event(TXP_EV_LANERUN, 0, 1);
    settle(300);
    txa_event(TXP_EV_LANERUN, 0, 0);
    settle(800); t1 = render(48000u, 0);
    printf("lane fx: 4 s on, the lane out of the reverb %.1f dB, in it %.1f\n", t0, t1);
    CHECK(t1 > t0 + 20.0, "the lane out of the REVERB: no tail (%.1f vs %.1f)", t0, t1);
    txa_param(fo, TXP_FXOFF_DRIVE | TXP_FXOFF_DELAY);
    settle(4);
    snap();
    CHECK(pv(fo) == (TXP_FXOFF_DRIVE | TXP_FXOFF_DELAY), "FXOFF read back (%d)", pv(fo));
    txa_param(G(16 + 0), 0);
    txa_param(G(16 + 1), 35);
    txa_param(G(16 + 2), 64);
    settle(200);
}
#undef G
static int check(void)
{
    const txp_catalog_t *c;
    uint32_t i, k, n, f, s;
    double pk, db;
    static char st[TXP_STATE_MAX], st2[TXP_STATE_MAX];
    int quiet = 0, total = 0;

    CHECK(!txa_init(), "init");
    CHECK(!txa_audio_start(RATE), "start");
    printf("latency %u frames at 48 kHz\n", txa_latency());

    /* a factory preset by program change: it plays */
    txa_midi(0xC0, 2, 0, 0);
    db = render(48000u * 4u, &pk);
    snap();
    printf("F003: %s, %d lanes, %.1f dBFS rms, peak %.3f\n", sn.ui.preset, sn.ui.nlane, db, pk);
    CHECK(!strncmp(sn.ui.preset, "F003", 4), "preset loaded: %s", sn.ui.preset);
    CHECK(db > -60.0, "F003 sounds (%.1f dB)", db);

    /* the parameters: every one has a name, its choices have texts */
    n = txa_nparams();
    CHECK(n > 400u, "parameters: %u", n);
    for (i = 0; i < n; i++) {
        const txp_param_t *p = txa_param_at(i);
        char t[64];
        CHECK(p && p->name[0], "parameter %u named", i);
        if (p->is_enum)
            for (int32_t v = 0; v <= p->hi; v++)
                CHECK(!txa_value_text(i, v, t, sizeof t) && t[0], "%s %d has a text", p->name, (int)v);
    }
    {
        char t[64];
        int im = txa_param_index(7u << 8 | 1u);   /* MOD1 TARGET */
        CHECK(im >= 0 && !txa_value_text((uint32_t)im, 3, t, sizeof t), "target text");
        printf("MOD1 TARGET 3 = %s\n", t);
    }

    /* every sound of the catalogue on lane 1, started: it sounds */
    c = txa_catalog();
    txa_event(TXP_EV_MUTEALL, 0, 0);    /* (no: F003's other lanes would hide a silent sound) ... */
    txa_event(TXP_EV_MUTEALL, 0, 0);
    for (k = 1; k < 4; k++) txa_event(TXP_EV_LANERUN, k, 0);   /* the other lanes stopped */
    settle(400);
    for (f = 0; f < c->nfam; f++)
        for (s = 0; s < c->fam[f].n; s++) {
            txa_event(TXP_EV_SOUND, 0, (int32_t)(f << 4 | s | TXP_SND_KEEP));
            txa_param(TXP_ID_LANE(0, TXP_PL_COUNT), 4);
            txa_param(TXP_ID_LANE(0, TXP_PL_ACTIVE), 8);
            txa_event(TXP_EV_LANERUN, 0, 1);
            txa_param(TXP_ID_LANE(0, TXP_PL_LEVEL), 127);
            settle(100);
            db = render(48000u * 3u, &pk);
            snap();
            total++;
            CHECK(!strcmp(sn.ui.lane[0].snd, c->fam[f].s[s].name), "sound %s on lane 1 (shows %s)", c->fam[f].s[s].name,
                  sn.ui.lane[0].snd);
            if (db < -75.0) { quiet++; printf("quiet: %s / %s %.1f dB\n", c->fam[f].name, c->fam[f].s[s].name, db); }
        }
    printf("sounds: %d, quiet over 3 s: %d\n", total, quiet);
    CHECK(quiet <= total / 10, "most sounds sound (%d quiet)", quiet);

    /* MIDI: CC 7 on lane 2's channel moves lane 2's LEVEL, not lane 1's */
    txa_event(TXP_EV_SOUND, 1, (int32_t)(0 << 4 | 0 | TXP_SND_KEEP));
    settle(50);
    txa_midi(0xB1, 7, 33, 0);
    settle(20);
    snap();
    CHECK(pv(TXP_ID_LANE(1, TXP_PL_LEVEL)) == 33, "CC 7 on channel 2: lane 2 LEVEL %d", pv(TXP_ID_LANE(1, TXP_PL_LEVEL)));
    CHECK(pv(TXP_ID_LANE(0, TXP_PL_LEVEL)) == 127, "lane 1 LEVEL untouched (%d)", pv(TXP_ID_LANE(0, TXP_PL_LEVEL)));
    /* a parameter written reads back */
    txa_param(TXP_ID_GLOB(0x11) /* REVERB MIX */, 77);
    settle(20);
    snap();
    CHECK(pv(TXP_ID_GLOB(0x11)) == 77, "REVERB MIX 77 (%d)", pv(TXP_ID_GLOB(0x11)));

    /* MIDI clock at 120 BPM (24 a beat: 1000 frames at 48 kHz), the app follows it */
    for (i = 0; i < 24u * 16u; i++) {
        txa_midi(0xF8, 0, 0, 0);
        (void)render(1000u, &pk);
    }
    snap();
    printf("clock 120 BPM: the app shows %.1f BPM\n", sn.tempo10 / 10.0);
    CHECK(sn.tempo10 >= 1190 && sn.tempo10 <= 1210, "clock followed (%u)", sn.tempo10);

    /* HOW MANY and HOW ACTIVE are settings (SC_FREE_CNT): kept whether the lane plays or not, never a start */
    txa_event(TXP_EV_LANERUN, 1, 0);
    settle(20);
    txa_param(TXP_ID_LANE(1, TXP_PL_COUNT), 5);
    txa_param(TXP_ID_LANE(1, TXP_PL_ACTIVE), 3);
    settle(20);
    snap();
    CHECK(!sn.ui.lane[1].run, "a setting starts no lane");
    CHECK(pv(TXP_ID_LANE(1, TXP_PL_COUNT)) == 5 && pv(TXP_ID_LANE(1, TXP_PL_ACTIVE)) == 3, "stopped: HOW MANY %d, HOW ACTIVE %d",
          pv(TXP_ID_LANE(1, TXP_PL_COUNT)), pv(TXP_ID_LANE(1, TXP_PL_ACTIVE)));
    txa_param(TXP_ID_LANE(1, TXP_PL_COUNT), 0);
    settle(20);
    snap();
    CHECK(pv(TXP_ID_LANE(1, TXP_PL_COUNT)) == 1 && !sn.ui.lane[1].run, "no OFF: HOW MANY 0 is 1 (%d)", pv(TXP_ID_LANE(1, TXP_PL_COUNT)));
    txa_param(TXP_ID_LANE(1, TXP_PL_COUNT), 5);
    txa_event(TXP_EV_LANERUN, 1, 1);
    settle(20);
    snap();
    CHECK(sn.ui.lane[1].run && pv(TXP_ID_LANE(1, TXP_PL_COUNT)) == 5 && pv(TXP_ID_LANE(1, TXP_PL_ACTIVE)) == 3, "PLAY at the settings");
    txa_event(TXP_EV_LANERUN, 1, 0);
    settle(20);
    snap();
    CHECK(!sn.ui.lane[1].run && pv(TXP_ID_LANE(1, TXP_PL_COUNT)) == 5, "STOP keeps the settings (%d)", pv(TXP_ID_LANE(1, TXP_PL_COUNT)));

    /* TRIGGER FREE (the default): a note never starts a stopped lane */
    txa_midi(0x91, 60, 100, 0);
    settle(4);
    snap();
    CHECK(!sn.ui.lane[1].run, "FREE: a note starts no lane");
    txa_midi(0x81, 60, 0, 0);
    settle(4);
    /* TRIGGER MIDI: a note on lane 2's channel plays it, its last note off stops it; PLAY does nothing */
    txa_param(TXP_ID_LANE(1, TXP_PL_TRIG), 1);
    settle(4);
    snap();
    CHECK(pv(TXP_ID_LANE(1, TXP_PL_TRIG)) == 1, "lane 2 TRIGGER MIDI (%d)", pv(TXP_ID_LANE(1, TXP_PL_TRIG)));
    txa_event(TXP_EV_LANERUN, 1, 1);
    settle(4);
    snap();
    CHECK(!sn.ui.lane[1].run, "MIDI: PLAY starts nothing");
    txa_midi(0x91, 60, 100, 0);
    settle(4);
    snap();
    CHECK(sn.ui.lane[1].run, "MIDI: note on, lane 2 plays");
    txa_midi(0x91, 64, 100, 0);
    txa_midi(0x81, 60, 0, 0);
    settle(4);
    snap();
    CHECK(sn.ui.lane[1].run, "MIDI: one of two notes off, plays on");
    txa_midi(0x91, 64, 0, 0);
    settle(4);
    snap();
    CHECK(!sn.ui.lane[1].run, "MIDI: last note off, lane 2 stopped");
    txa_event(TXP_EV_LANERUN, 0, 0);
    settle(4);
    txa_event(TXP_EV_REC, 0, 0);   /* (PLAY ALL: a MIDI lane stays stopped) */
    settle(8);
    snap();
    CHECK(!sn.ui.lane[1].run && sn.ui.lane[0].run, "PLAY ALL: the MIDI lane stays stopped (%d), lane 1 plays (%d)",
          sn.ui.lane[1].run, sn.ui.lane[0].run);
    txa_event(TXP_EV_REC, 0, 0);
    txa_event(TXP_EV_LANERUN, 0, 1);
    txa_midi(0x91, 62, 100, 0);
    settle(4);
    txa_all_off();
    settle(4);
    snap();
    CHECK(!sn.ui.lane[1].run, "ALL OFF stops the gate's lane");
    /* one channel for every lane: lanes 1 and 2 on channel 1, a note plays the MIDI lane only */
    txa_param(TXP_ID_LCH(1), 1);
    settle(4);
    txa_midi(0x90, 60, 100, 0);
    settle(4);
    snap();
    CHECK(sn.ui.lane[1].run, "lane 2 on channel 1: a note there plays it");
    txa_midi(0x80, 60, 0, 0);
    settle(4);
    snap();
    CHECK(!sn.ui.lane[1].run, "and its note off stops it");
    /* the effects' CCs on any channel (no FX CHANNEL): CC 91 (REVERB MIX) on channel 9 */
    txa_midi(0xB8, 91, 50, 0);
    settle(20);
    snap();
    CHECK(pv(TXP_ID_GLOB(0x11)) != 77, "an effect CC on channel 9 is heard (REVERB MIX %d)", pv(TXP_ID_GLOB(0x11)));
    txa_param(TXP_ID_GLOB(0x11), 77);
    txa_param(TXP_ID_LCH(1), 2);
    txa_param(TXP_ID_LANE(1, TXP_PL_TRIG), 0);
    settle(20);

    lane_fx();

    /* the state: saved, changed, loaded back: the same values. (Read with audio stopped: while it runs, the audio
     * thread captures the state, and here this thread is the audio thread; threads tests that way) */
    txa_param(TXP_ID_LANE(3, TXP_PL_TRIG), 1);   /* (an empty lane's TRIGGER: kept too) */
    settle(20);
    txa_audio_stop();
    CHECK(txa_state_get(st, sizeof st) > 0, "state get");
    CHECK(!txa_audio_start(RATE), "start again");
    txa_param(TXP_ID_LANE(0, TXP_PL_LEVEL), 5);
    txa_param(TXP_ID_LANE(0, TXP_PL_FXOFF), 0);
    txa_param(TXP_ID_LANE(3, TXP_PL_TRIG), 0);
    txa_midi(0xC0, 7, 0, 0);
    settle(400);
    CHECK(!txa_state_set(st), "state set");
    settle(400);
    snap();
    CHECK(pv(TXP_ID_LANE(1, TXP_PL_LEVEL)) == 33, "state back: lane 2 LEVEL %d", pv(TXP_ID_LANE(1, TXP_PL_LEVEL)));
    CHECK(pv(TXP_ID_LANE(0, TXP_PL_LEVEL)) == 127, "state back: lane 1 LEVEL %d", pv(TXP_ID_LANE(0, TXP_PL_LEVEL)));
    CHECK(pv(TXP_ID_LANE(0, TXP_PL_FXOFF)) == (TXP_FXOFF_DRIVE | TXP_FXOFF_DELAY), "state back: lane 1 effects off %d",
          pv(TXP_ID_LANE(0, TXP_PL_FXOFF)));
    CHECK(pv(TXP_ID_LANE(3, TXP_PL_TRIG)) == 1, "state back: lane 4 TRIGGER MIDI (%d)", pv(TXP_ID_LANE(3, TXP_PL_TRIG)));
    CHECK(txa_state_set("{\"textura\":\"2\",\"scene\":\"00zz\"}") != 0, "a broken state refused");
    CHECK(txa_state_set("not json") != 0, "not json refused");

    /* audio stopped: the control thread applies the writes */
    txa_audio_stop();
    txa_param(TXP_ID_LANE(0, TXP_PL_LEVEL), 99);
    txa_event(TXP_EV_SOUND, 2, (int32_t)(3 << 4 | 0 | TXP_SND_KEEP));
    txa_pump();
    snap();
    CHECK(pv(TXP_ID_LANE(0, TXP_PL_LEVEL)) == 99, "stopped: LEVEL applied (%d)", pv(TXP_ID_LANE(0, TXP_PL_LEVEL)));
    CHECK(!strcmp(sn.ui.lane[2].fam, c->fam[3].name), "stopped: sound applied (%s)", sn.ui.lane[2].fam);
    CHECK(txa_state_get(st2, sizeof st2) > 0, "stopped: state get");
    CHECK(!txa_audio_start(RATE), "start again");

    /* the load: sixteen lanes, heavy sounds, busy */
    txa_param(TXP_ID_LANES, 15);
    for (k = 0; k < 16u; k++) {
        f = k % c->nfam;
        txa_event(TXP_EV_SOUND, k, (int32_t)(f << 4 | (k % c->fam[f].n) | TXP_SND_KEEP));
        txa_param(TXP_ID_LANE(k, TXP_PL_COUNT), 6);
        txa_param(TXP_ID_LANE(k, TXP_PL_ACTIVE), 9);
        txa_param(TXP_ID_LANE(k, TXP_PL_FXOFF), k);   /* (every class of effects off at once: the worst load) */
        txa_event(TXP_EV_LANERUN, k, 1);
    }
    txa_param(TXP_ID_GLOB(48), 100);            /* (the DRIVE, the FILTER, the delay, the reverb all on: params.c PG_*) */
    txa_param(TXP_ID_GLOB(48 + 3), 2);
    txa_param(TXP_ID_GLOB(52), 20);
    txa_param(TXP_ID_GLOB(0), 64);
    txa_param(TXP_ID_GLOB(16), 2);
    settle(400);
    {
        struct timespec a, b;
        clock_gettime(CLOCK_MONOTONIC, &a);
        db = render(48000u * 10u, &pk);
        clock_gettime(CLOCK_MONOTONIC, &b);
        snap();
        printf("16 lanes: %d in use, %.1f dBFS, peak %.3f; 10 s rendered in %.0f ms (load %d %%, peak %d %%)\n",
               sn.ui.nlane, db, pk, (b.tv_sec - a.tv_sec) * 1e3 + (b.tv_nsec - a.tv_nsec) / 1e6, (int)txa_load(),
               (int)txa_load_peak());
        CHECK(sn.ui.nlane == 16, "16 lanes (%d)", sn.ui.nlane);
    }
    {
        uint32_t ev[TXA_LANES], pkk[TXA_LANES], busy = 0;
        txa_activity(ev, pkk);
        (void)render(4800u, &pk);
        txa_activity(ev, pkk);
        for (k = 0; k < TXA_LANES; k++) busy += pkk[k] > 0;
        CHECK(busy >= 12, "activity on most lanes (%u)", busy);
    }
    CHECK(txa_dropped() == 0, "nothing dropped (%u)", txa_dropped());
    txa_audio_stop();
    return fails;
}

/* ---- threads */
static atomic_int go = 1, stall;
static atomic_uint blocks;
static void *audio_thread(void *x)
{
    static float b[2 * 192];
    struct timespec t;
    (void)x;
    clock_gettime(CLOCK_MONOTONIC, &t);
    while (atomic_load(&go)) {
        if (atomic_load(&stall)) { sleep_ms(5); clock_gettime(CLOCK_MONOTONIC, &t); continue; }
        txa_render(b, 192);
        for (int i = 0; i < 2 * 192; i++) if (!isfinite(b[i]) || fabsf(b[i]) > 1.0f) { fails++; break; }
        atomic_fetch_add(&blocks, 1u);
        t.tv_nsec += 4000000L;
        if (t.tv_nsec >= 1000000000L) { t.tv_nsec -= 1000000000L; t.tv_sec++; }
        clock_nanosleep(CLOCK_MONOTONIC, TIMER_ABSTIME, &t, 0);
    }
    return 0;
}
static void *midi_thread(void *x)
{
    unsigned r = 7;
    (void)x;
    while (atomic_load(&go)) {
        uint8_t ch = (uint8_t)(r % 16u), note = (uint8_t)(40u + r % 40u);
        txa_midi(0xF8, 0, 0, 0);
        txa_midi((uint8_t)(0x90u | ch), note, 100, 0);
        txa_midi((uint8_t)(0xB0u | ch), 7, (uint8_t)(r % 128u), 0);
        sleep_ms(10);
        txa_midi((uint8_t)(0x80u | ch), note, 0, 0);
        sleep_ms(10);
        r = r * 1103515245u + 12345u;
    }
    return 0;
}
static int threads(int secs)
{
    pthread_t a, m;
    static char st[TXP_STATE_MAX];
    const txp_catalog_t *c;
    unsigned r = 1;
    struct timespec t0, t1;
    CHECK(!txa_init(), "init");
    CHECK(!txa_audio_start(RATE), "start");
    c = txa_catalog();
    pthread_create(&a, 0, audio_thread, 0);
    pthread_create(&m, 0, midi_thread, 0);
    for (int i = 0; i < secs * 50; i++) {   /* the control thread: 20 ms a round */
        uint32_t k = r % 16u, f = (r >> 8) % c->nfam;
        switch (i % 7) {
        case 0: txa_event(TXP_EV_SOUND, k, (int32_t)(f << 4 | ((r >> 4) % c->fam[f].n) | TXP_SND_KEEP)); break;
        case 1: txa_param(TXP_ID_LANE(k, TXP_PL_COUNT), (int32_t)(r % 7u)); break;
        case 2: txa_param(TXP_ID_GLOB(0x11), (int32_t)(r % 128u)); break;
        case 3: if (i % 70 == 3) txa_event(TXP_EV_LOAD, 1, (int32_t)(r % 110u)); break;
        case 4: if (i % 140 == 4) CHECK(txa_state_get(st, sizeof st) > 0, "state get under load"); break;
        case 5: if (i % 140 == 5 && st[0]) CHECK(!txa_state_set(st), "state set under load"); break;
        case 6: if (i % 210 == 6) txa_event(TXP_EV_DICE, TXP_DICE_ALL | 15u, (int32_t)r); break;
        }
        txa_pump();
        CHECK(!txa_snap(&sn), "snap");
        sleep_ms(20);
        r = r * 1103515245u + 12345u;
    }
    snap();
    printf("threads: %u buffers, tempo %.1f BPM (clock at 125), load %d %% (peak %d %%), dropped %u\n",
           atomic_load(&blocks), sn.tempo10 / 10.0, (int)txa_load(), (int)txa_load_peak(), txa_dropped());
    CHECK(sn.tempo10 >= 1150 && sn.tempo10 <= 1350, "clock followed under load (%u)", sn.tempo10);
    /* the audio thread stalls: control calls still return, writes still apply */
    atomic_store(&stall, 1);
    sleep_ms(400);
    clock_gettime(CLOCK_MONOTONIC, &t0);
    txa_pump();
    txa_param(TXP_ID_LANE(0, TXP_PL_LEVEL), 42);
    txa_pump();
    CHECK(txa_state_get(st, sizeof st) > 0, "state get, audio stalled");
    clock_gettime(CLOCK_MONOTONIC, &t1);
    snap();
    CHECK(!txa_audio_running(), "a stall noticed");
    CHECK(pv(TXP_ID_LANE(0, TXP_PL_LEVEL)) == 42 || !sn.ui.lane[0].used, "a write applied while stalled (%d)",
          pv(TXP_ID_LANE(0, TXP_PL_LEVEL)));
    printf("stalled: the control calls took %.0f ms\n", (t1.tv_sec - t0.tv_sec) * 1e3 + (t1.tv_nsec - t0.tv_nsec) / 1e6);
    atomic_store(&stall, 0);
    sleep_ms(300);
    CHECK(txa_audio_running(), "audio back after the stall");
    atomic_store(&go, 0);
    pthread_join(a, 0);
    pthread_join(m, 0);
    txa_audio_stop();
    return fails;
}

int main(int argc, char **argv)
{
    int r;
    setvbuf(stdout, 0, _IONBF, 0);
    if (argc >= 2 && !strcmp(argv[1], "check")) r = check();
    else if (argc >= 2 && !strcmp(argv[1], "threads")) r = threads(argc >= 3 ? atoi(argv[2]) : 10);
    else { fprintf(stderr, "usage: txa_cli check | threads [SECS]\n"); return 2; }
    printf("%s: %d failure(s)\n", argv[1], r);
    return r;
}
