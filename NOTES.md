# Notes: the Android app (android/)

Open work for the tablet app. Sessions: read this first; move fixed items to Done. The design and the testing
checklist are in `android/README.md`.

## Bugs

- (none reported yet: the app has not run on the tablet)

## Ideas

- A MAP view (the plugin's: lanes placed by PAN and DIST, dragged) as a page.
- The sound browser's preview (hear a sound before keeping it: TXP_EV_PREVIEW).
- RANDOM's groups (what a roll may change), as the plugin's dice ticks; now all four are rolled.
- Render at 48 kHz natively instead of resampling (the app is 44.1 kHz throughout; low priority).
- If the tablet's load is high with 16 lanes: a governor build (not LN_HQ) with a pool sized from the tablet.
- Fader values (undecided: try the fills alone first). The faders show only their fill; the top bar's readout of the
  name and value is gone. If numbers are wanted: on the lane cards, the label under a vertical fader becomes its value
  while a finger is on it ("−6 dB", "R 20") and goes back on release; on EFFECTS, MOVEMENT and SETUP, a small value
  always at the right end of each horizontal fader.
- A gain stage (undecided: test the drive on headphones first). The DRIVE stays level-neutral (saturation only). If
  quiet lanes need more push or level: an INPUT GAIN ahead of the drive (0 .. +12 dB, so a quiet lane reaches the
  circuits' clipping, their full scale ~0.3 V as a guitar's), and / or a per-lane GAIN beyond LEVEL's top. App build
  only, as TX_LANE_FX.
- The matrix's SPREAD: dim it on a slot whose target is not ALL LANES or whose source is not an LFO (it does nothing
  there). With 16 lanes, full SPREAD (90 degrees a lane) puts lanes 1, 5, 9, 13 in step; about 25 % spreads all 16
  over one cycle.
- Fader movement with the modulation, as in the Mutables app: a fader whose parameter the matrix (or an LFO)
  modulates moves with the modulated value as it plays, not only its set value, so the movement is seen.

## Testing checklist

See `android/README.md` (Testing checklist). Report load and peak (SETUP) with 16 busy lanes.

## Done

- 2026-12-09: first version. Core over the plugin's bridge (`android/core`, `make android-core-test`), Oboe + JNI,
  MIDI device service, controllers, MIDI clock passed to the app's follower, state file; pages LANES, EFFECTS,
  MOVEMENT, PRESETS, SETUP · MONITOR. Kotlin type-checked and JNI names diffed in the cloud session; Gradle not run.
- 2026-12-09: minSdk 28 (aligned_alloc). LANES six a screen, names in full, header buttons centred.
- 2026-12-09: nature palette (greens, blues, browns, greys; `Widgets.kt` holds it) in the app and the icon; PRESETS'
  eleven categories share the page's width (the last one was half off the screen).
- 2026-12-09: deeper greens (fern, fir; no mint or lime), light text on deep fills; the top bar's ◀ ▶ gone (tap the
  preset's name for PRESETS); the icon redrawn on black.
- 2026-12-09: the top bar's value readout, output meter and preset name removed (the room kept for a later button).
- 2026-12-09: HOW MANY / HOW ACTIVE are settings (no OFF, never a start or stop); ▶ alone plays a lane, and a MIDI
  note gates a stopped lane (plays while held). App build only (`SC_FREE_CNT` in firmware/src/scape.c, params.c,
  scenes.c and the bridge's gate in plugin/src/slot_bridge.h); `make android-core-test` covers it.
- 2026-12-09: MIDI GUIDE page (GuidePage.kt), opened from SETUP: the MIDI IN information and every CC.
- 2026-12-09: per-lane effect switches (EFFECTS: LANES under DRIVE, FILTER, GRAIN DELAY, REVERB; all on at first,
  saved with the scene). App build only (`TX_LANE_FX`): engines/tx_core_mix.c runs each set of switched lanes as its
  own pair (its own DRIVE and FILTER, `tx_fx_t.xc`), the compressor's gain from the whole mix on every pair, the delay
  and the reverb as sends; the lane param `PL_FXOFF` (params.c, scenes.c). `lane_fx_mix` checks it sample for sample.
  Cost: each switched set with DRIVE or FILTER on runs its own; 16 lanes in 15 sets, all effects on: host load 5 % ->
  ~10 %. Check the tablet's load with a few lanes switched.
- 2026-12-20: each lane's PLAYS (LANES): ▶ FREE (plays while ▶ is on; notes never start it) or MIDI NOTES (plays while
  a note on its channel is held; ▶ and PLAY ALL start nothing). The lane param `PL_TRIG` (51), saved with the scene;
  the bridge's gate (plugin/src/slot_bridge.h sb_gate, sb_gate_hold). SETUP's MIDI IN is one panel: ONE CHANNEL or A
  CHANNEL PER LANE; SELECTED CH, FX CHANNEL and MIDI KEYS are gone from the app (SELECTED CH always OFF, the effects'
  CCs on any channel). App build only (`SC_FREE_CNT`); the FM-1 and the plugin unchanged. `make android-core-test`
  covers it; Kotlin compiled against android.jar (androidx left out), Gradle not run.
