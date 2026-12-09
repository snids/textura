/* SPDX-License-Identifier: GPL-3.0-only */
/* The mix's per-lane effects (TX_LANE_FX, engines/tx_core_mix.h), exact: one lane of noise, bursts and silences, through
 * two mixes with the app's effects. In b the lane has an effect switched off; a has that effect off for all, or the same
 * settings with nothing switched off. Each case: the two outputs, the error against the signal (power ratio) within its
 * bound, or above it where they must differ. (Not 0: the mix's own DRIVE and FILTER still run on its empty pair, their
 * rounding there under -60 dB; the grain delay's and the reverb's fades) Exit code: the number of failures. */
#include <stdio.h>
#include "tx_core_mix.h"
#include "tx_fx.h"

static tx_mix_t a, b;
static tx_fx_t fa, fb;
static void hook(tx_mix_t *m, tx_fx_t *f)
{
    tx_mix_init(m);
    tx_fx_init(f);
    m->fx = f; m->pre = tx_fx_drive_mix; m->bus = tx_fx_bus_end;
    m->ins_cls = tx_fx_ins_cls; m->delay = tx_fx_delay; m->delay_dry = tx_fx_delay_dry; m->reverb = tx_fx_reverb;
}
/* the effects of a mix: the grain delay's MIX, the reverb's TYPE, the compressor on, the DRIVE's AMOUNT, the FILTER's
 * LOW PASS */
typedef struct { int gmix, rtype, comp, drive, lp; } fxs_t;
static void set(tx_mix_t *m, tx_fx_t *f, const fxs_t *s)
{
    tx_fx_grain_param(&f->gd, TX_GD_MIX, (unsigned)s->gmix);
    tx_fx_reverb_param(&f->rev, TX_RV_TYPE, (unsigned)s->rtype);
    tx_fx_drive_set(f, TX_DR_AMOUNT, (unsigned)s->drive);
    tx_fx_drive_set(f, TX_FX_MF_ID + TX_MF_HIGH, (unsigned)s->lp);
    tx_comp_param(&m->comp, TX_CP_ON, (unsigned)s->comp);
}
static double run(unsigned off, const fxs_t *sa, const fxs_t *sb)
{
    int32_t x[TX_BLOCK];
    unsigned i, j, r = 1;
    double e = 0, d = 0;
    hook(&a, &fa); hook(&b, &fb);
    set(&a, &fa, sa); set(&b, &fb, sb);
    tx_mix_lane_fx(&b, 0, off);
    for (i = 0; i < 1500u; i++) {
        for (j = 0; j < TX_BLOCK; j++) {
            r = r * 1103515245u + 12345u;
            x[j] = (i / 50u) & 1u ? 0 : ((int32_t)(r >> 8) - (1 << 23)) >> 1;
        }
        if (tx_fx_bus_begin(&fa, TX_BLOCK)) tx_fx_grain_voices(&fa.gd, TX_BLOCK);
        if (tx_fx_bus_begin(&fb, TX_BLOCK)) tx_fx_grain_voices(&fb.gd, TX_BLOCK);
        tx_mix_begin(&a, TX_BLOCK); tx_mix_begin(&b, TX_BLOCK);
        tx_mix_add(&a, 0, x, TX_BLOCK); tx_mix_add(&b, 0, x, TX_BLOCK);
        tx_mix_run(&a, TX_BLOCK, 0); tx_mix_run(&b, TX_BLOCK, 0);
        for (j = 0; j < TX_BLOCK && i; j++) {          /* (from the second block: the first crossfades the lane in) */
            double u = a.L[j], v = b.L[j], w = a.R[j] - b.R[j];
            e += u * u; d += (u - v) * (u - v) + w * w;
        }
    }
    return e > 0 ? d / e : 1;
}
int main(void)
{
    static const struct { const char *what; unsigned off; fxs_t a, b; double lo, hi; } T[] = {
        {"nothing off, all on: the same samples", 0, {64, 2, 1, 100, 60}, {64, 2, 1, 100, 60}, 0, 0},
        {"DRIVE off = no DRIVE", 1, {64, 2, 1, 0, 127}, {64, 2, 1, 100, 127}, 0, 1e-6},
        {"DRIVE off, the DRIVE on: differs", 1, {64, 2, 0, 100, 127}, {64, 2, 0, 100, 127}, 1e-2, 1e9},
        {"FILTER off = no FILTER", 2, {64, 2, 1, 0, 127}, {64, 2, 1, 0, 20}, 0, 1e-6},
        {"FILTER off, the FILTER on: differs", 2, {64, 2, 0, 0, 20}, {64, 2, 0, 0, 20}, 1e-2, 1e9},
        {"DRIVE and FILTER off = neither", 3, {64, 2, 1, 0, 127}, {64, 2, 1, 100, 20}, 0, 1e-6},
        {"DELAY off = no DELAY", 4, {0, 2, 0, 0, 127}, {64, 2, 0, 0, 127}, 0, 1e-5},
        {"DELAY off, the DELAY on: differs", 4, {64, 2, 0, 0, 127}, {64, 2, 0, 0, 127}, 1e-2, 1e9},
        {"REVERB off = no REVERB (no DELAY)", 8, {0, 0, 0, 0, 127}, {0, 2, 0, 0, 127}, 0, 1e-5},
        {"REVERB off, the REVERB on: differs", 8, {0, 7, 0, 0, 127}, {0, 7, 0, 0, 127}, 1e-4, 1e9},
        {"DELAY and REVERB off = neither", 12, {0, 0, 1, 0, 127}, {64, 2, 1, 0, 127}, 0, 1e-5},
        {"all off = none", 15, {0, 0, 0, 0, 127}, {64, 2, 0, 100, 20}, 0, 1e-5},
    };
    unsigned i, fails = 0;
    for (i = 0; i < sizeof T / sizeof T[0]; i++) {
        double q = run(T[i].off, &T[i].a, &T[i].b);
        int ok = q >= T[i].lo && q <= T[i].hi;
        printf("%s %-40s error / signal %.2e\n", ok ? "ok  " : "FAIL", T[i].what, q);
        fails += !ok;
    }
    printf("lane fx mix: %u failure(s)\n", fails);
    return (int)fails;
}
