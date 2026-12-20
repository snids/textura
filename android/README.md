# Textura for Android (tablet)

Textura as an Android synth: the FM-1 firmware's own code (`firmware/src`, unchanged) running through the desktop
plugin's bridge (`plugin/src/bridge.c`, one slot, the HQ build with 16 lanes), with a touch screen of its own and MIDI
from MidiSeq, USB or Bluetooth. Landscape tablets (made for a Galaxy Tab, 1920 x 1200), arm64, Android 9 or newer.

## How it is built

| Part | Where |
| --- | --- |
| The app (unchanged) | `firmware/src/textura.c` over `web/web_hal.c`, through `plugin/src/engine_unit.c` |
| The bridge: the instance, time, resampler, state, parameters | `plugin/src/bridge.c`, `slot_bridge.h` (built with `TXP_SLOTS=1`) |
| Threads, MIDI timing, choice names, load | `android/core/tx_android.{h,c}` |
| Oboe audio and JNI | `android/app/src/main/cpp/native-lib.cpp` |
| Kotlin: the bridge, the control thread, MIDI, the pages | `android/app/src/main/java/com/example/textura/` |

The sound is computed at 44.1 kHz in 256-frame blocks as on the FM-1; the stream runs at the tablet's own rate (usually
48 kHz) and the plugin's resampler converts. Nothing is thinned (the HQ build: no CPU governor).

Threads: the audio callback owns the app while audio runs; the screen and MIDI write through a queue it takes at each
callback (MIDI at its arrival time, one buffer later, so the MIDI clock stays even). With audio stopped, the control
thread applies the queue (every 10 ms). A stream that goes quiet for 250 ms without a word is treated as stopped.

## Open and run (first time)

1. Android Studio: **File → New → Project from Version Control** (or the Welcome screen's **Clone Repository**), URL
   `https://github.com/snids/textura`. Let it open the top folder once.
2. Check out this branch: the branch widget at the top → **Remote Branches** → the branch → **Checkout**.
3. **File → Close Project**, then **Open** the `android` folder inside the clone. Trust it.
4. Let Gradle sync. Accept the SDK, NDK and CMake installs it asks for.
   - There is no `gradlew` / `gradle-wrapper.jar` in git (no binaries in this repository). Android Studio reads
     `gradle/wrapper/gradle-wrapper.properties` and downloads Gradle 9.6.0 itself. If it complains about the wrapper,
     use **Settings → Build, Execution, Deployment → Build Tools → Gradle → Distribution: Wrapper**, or let it
     generate the wrapper when it offers.
5. Choose the tablet, press **▶ Run**.

Later: **Git → Pull**, then **▶ Run**. Errors: the Build panel's red text; paste it back.

## The pages

- **LANES**: lanes 1-6 / 7-12 / 13-16, six cards at a time (two rows of three); LANES IN USE − / +. A card: its number and MIDI channel (tap the
  number: the selected lane), its sound (tap: families, then sounds), ⚄ a random sound, ▶ stop / play it again, M
  mute, S solo; HOW MANY (1 2 4 10 19 32) and HOW ACTIVE (1-9): settings, tap or slide (never a start or a stop);
  PLAYS: **▶ FREE** (the default: the lane plays while ▶ is on, notes only shape its events) or **MIDI NOTES** (the
  lane plays while a note on its channel is held; ▶ is dimmed and only lights while it plays); the sound's own cards (red
  name: the modulation moves it; each named in full under its fader), LEVEL, PAN; its activity. Double-tap a fader: its default.
- **EFFECTS**: compressor, drive, filter, M/S, output (binaural), grain delay, reverb, groove. Every parameter.
  Under DRIVE, FILTER, GRAIN DELAY and REVERB, LANES: a switch per lane in use, numbered and coloured like the lanes,
  all on at first. A lane switched off passes that effect by: drive or filter, its own sound untouched; the delay or
  the reverb, heard dry (the delay's echoes still go on into the reverb). The compressor and the M/S stay on the
  whole mix. Saved with the scene (the app's build only, `TX_LANE_FX`; the FM-1 is unchanged).
- **MOVEMENT**: LFO 1-8 (one at a time; routed LFOs are tinted), ENV 1-2, FOLLOW 1-2, the 16-slot matrix (source,
  target, depth, spread) and MOD CC.
- **PRESETS**: the factory presets by category, the landscapes, your scenes U01-U16 (SAVE… then a slot: a name, a
  word before replacing), EFFECTS ON LOAD, PRESETS CHANGE TEMPO, UNDO.
- **SETUP**: MIDI IN: **ONE CHANNEL** (every lane on one channel) or **A CHANNEL PER LANE** (lane n on channel n at
  first, each changeable or OFF); the keys' scale, the tempo (the app's own, − / +, or the MIDI clock), and the monitor: audio rate and latency, load and peak, MIDI per
  channel, the last message, connected controllers.
- **MIDI GUIDE** (SETUP's button; ◀ SETUP goes back): the channels, how notes play a lane (PLAYS),
  program change, clock, and every CC: the lanes', the effects' and globals', the movement sources, NRPN.
- Top bar: the pages, PLAY ALL / STOP ALL, MUTE ALL, RANDOM, UNDO, ALL OFF.

The state (the scene, the settings, your U01-U16) is saved in the app's storage when the screen closes, when MidiSeq
lets go, and every minute; it comes back at the next start.

## MIDI

As the desktop plugin ([its MIDI section](../docs/PLUGIN-MANUAL.md#6-midi)), with these Android specifics:

- The synth is the MIDI device **Textura Synth**: pick it as a track's output in MidiSeq. USB and Bluetooth
  controllers are opened by themselves.
- Lane n listens on channel n (SETUP: or every lane on one channel). There is no SELECTED CH, FX CHANNEL or MIDI KEYS
  in the app (the plugin and the FM-1 keep theirs): notes go by the lanes' channels only, and the effects' and globals'
  CCs are heard on any channel (their numbers and the lanes' differ).
- Each lane's PLAYS (its TRIGGER, `PL_TRIG`, saved with the scene; ▶ FREE at first): ▶ FREE plays while ▶ is on, and a
  note never starts or stops it; MIDI NOTES plays while a note on its channel is held and stops at the last note off
  (the tails ring out); ▶ and PLAY ALL do not start it. Either way the notes set the size or pitch of its events. HOW
  MANY / HOW ACTIVE (CC 21 / 22) are settings: never a start or a stop.
- The app's own model (`SC_FREE_CNT`, the app's build only; the FM-1 is unchanged): HOW MANY and HOW ACTIVE kept
  whether a lane plays or not, no OFF step; PLAY ALL starts what STOP ALL stopped, or every lane with a sound.
- Lane CCs: 7 LEVEL, 10 PAN, 20 ENGINE, 21 HOW MANY, 22 HOW ACTIVE, 14-17 18 19 23 24 the cards. Effect CCs on any
  channel: the [FM-1 table](../docs/MANUAL.md#effect-and-global-ccs-channel-5). NRPN: every parameter.
- Program change on channel 1: 0-99 F001-F100, 100-115 U01-U16, 116-125 F101-F110.
- **MIDI clock** (MidiSeq: switch on *Send clock* for the track that goes to Textura Synth): the tempo follows it while it
  runs (the delay's SYNC, the LFOs' sync, the groove); Start / Stop are passed on. Without a clock: the app's own tempo.

## Testing on the desktop

`make android-core-test` builds the core as the app does (one slot, 16 lanes) and runs:

- `lane_fx_mix`: the mix with a lane switched out of each effect, sample for sample against that effect off (nothing
  switched: the same samples);
- `check`: every one of the 103 sounds on a lane (none silent), a preset by program change, CC routing by channel,
  PLAYS (FREE: a note starts nothing; MIDI NOTES: a note plays the lane, the last note off stops it, ▶ and PLAY ALL
  start nothing; two lanes on one channel), an effect CC on any channel, parameters read back, every choice named, MIDI clock at 120 BPM followed, a lane switched out of the filter and
  the reverb, the state round trip, a broken state refused, writes applied with audio stopped, 16 busy lanes, each
  switched out of a different set of effects (load, activity);
- `threads 8`: a real-time audio thread (192 frames every 4 ms at 48 kHz), a MIDI thread (notes, CCs, clock), the
  control thread (sounds, presets, the state, the dice); then the audio thread stalls and the control calls must
  still return.

Not checked here: the Gradle build. The Kotlin was compiled against the Android framework classes (Robolectric's
`android-all`, AndroidX stubbed), and `native-lib.cpp` was syntax-checked against Oboe 1.9.0's headers; every
`external fun` has its JNI function.

## Testing checklist (on the tablet)

- [ ] It builds and starts; sound with F003 (PRESETS page).
- [ ] LANES: a sound chosen, HOW MANY / HOW ACTIVE, cards, LVL, PAN, M, S, ▶, ⚄; lanes 7-16 after LANES IN USE +.
- [ ] MidiSeq → Textura Synth: a lane at MIDI NOTES plays while a note on its channel is held (▶ lit), a lane at
  ▶ FREE is not started by notes; CC 21 / 22 change the settings without starting it, the faders follow CCs.
- [ ] SETUP: ONE CHANNEL puts every lane on one channel (the lane cards show it), A CHANNEL PER LANE puts lane n on n.
- [ ] MIDI clock from MidiSeq: SETUP shows its tempo; GRAIN SYNC at 1/4 follows it.
- [ ] Audio keeps playing with MidiSeq in front.
- [ ] PRESETS: a factory preset, a landscape, SAVE into U01 with a name, load it back, UNDO.
- [ ] Close and reopen: the scene comes back.
- [ ] Load and peak (SETUP) with 16 busy lanes: report them.
- [ ] Headphones plugged / unplugged: the sound comes back.
