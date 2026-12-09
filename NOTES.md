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
