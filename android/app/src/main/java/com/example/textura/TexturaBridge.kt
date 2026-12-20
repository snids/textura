// SPDX-License-Identifier: GPL-3.0-only
// TexturaBridge.kt
// The native core (src/main/cpp/native-lib.cpp over android/core/tx_android.h). Writes are queued and may come from
// any thread; start/stop/state belong on the control thread (Engine); the snapshot reads belong on the UI thread.
package com.example.textura

object TexturaBridge {
    init {
        System.loadLibrary("textura")
    }

    const val LANES = 16
    const val USER_SCENES = 16
    const val FACTORY = 110          // F001 .. F110; scenes 110 .. 125 are U01 .. U16
    const val LOAD_LANDSCAPE = 0x100 // EV_LOAD: + a landscape (family)
    const val SOUND_KEEP = 0x1000    // EV_SOUND: the choice kept (not an audition)
    const val DICE_ALL = 0x100       // EV_DICE: RANDOM's roll of the groups ticked (| the groups)

    // The app's own events (plugin/src/bridge.h TXP_EV_*).
    const val EV_MIDI = 1
    const val EV_PARAM = 2
    const val EV_RESET = 3
    const val EV_RELEASE = 4
    const val EV_MUTE = 5
    const val EV_SOLO = 6
    const val EV_SOUND = 7
    const val EV_LOAD = 8
    const val EV_SEL = 9
    const val EV_REC = 10
    const val EV_UNDO = 11
    const val EV_NAME = 12
    const val EV_SAVE = 13
    const val EV_TEMPO = 14
    const val EV_LANERUN = 15
    const val EV_PREVIEW = 16
    const val EV_DICE = 17
    const val EV_SDICE = 18
    const val EV_MUTEALL = 19

    // Parameter ids (plugin/src/txp_ui.h): a lane's, a global's.
    const val PL_COUNT = 1
    const val PL_ACTIVE = 2
    const val PL_LEVEL = 3
    const val PL_PAN = 4
    const val PL_CARD0 = 8
    const val PL_FXOFF = 50   // the lane's effects off: bits DRIVE 1, FILTER 2, DELAY 4, REVERB 8
    const val FXOFF_DRIVE = 1
    const val FXOFF_FILTER = 2
    const val FXOFF_DELAY = 4
    const val FXOFF_REVERB = 8
    const val PL_TRIG = 51    // the lane's TRIGGER: 0 FREE (plays while ▶ is on), 1 MIDI (plays while a note holds it)
    fun laneId(lane: Int, i: Int): Int = ((if (lane < 4) lane else 12 + lane) shl 8) or i
    fun globalId(i: Int): Int = (4 shl 8) or i
    fun laneChId(lane: Int): Int = globalId(if (lane < 4) 62 + lane else 68 + lane - 4)   // LANE n CHANNEL: 0 OFF, 1 .. 16
    val ID_LANES = globalId(81)      // lanes in use - 1
    const val ID_KEYS = 0x10001      // MIDI KEYS: PLAY / FM-1 KEYS
    const val ID_PRESET = 0x10000

    // lane(): the indices into its array
    const val L_USED = 0
    const val L_MUTE = 1
    const val L_CH = 2
    const val L_FAM = 3
    const val L_SND = 4
    const val L_ENG = 5
    const val L_RUN = 6
    const val L_CNT = 7
    const val L_MODM = 8
    const val L_PAN = 9
    const val L_DIST = 10
    const val L_NCARD = 13
    const val L_CARDMOD = 14
    const val L_LIVE0 = 15
    const val L_DEF0 = 23
    const val L_SIZE = 31

    // global(): the indices into its array
    const val G_NLANE = 0
    const val G_EDITED = 1
    const val G_SOLO = 2
    const val G_SCENE = 3
    const val G_LAND = 4
    const val G_USER = 5
    const val G_SEL = 6
    const val G_ANYRUN = 7
    const val G_MUTEALL = 8
    const val G_SAVING = 9
    const val G_UNDO = 10
    const val G_TEMPO10 = 11
    const val G_OUTDB10 = 12
    const val G_COMPGR10 = 13
    const val G_LFOON = 14
    const val G_FXYOURS = 15
    const val G_SIZE = 16

    // life (control thread)
    external fun start(): Boolean
    external fun stop()
    external fun isRunning(): Boolean
    external fun deviceRate(): Int
    external fun burst(): Int
    external fun latency(): Int
    external fun pump()
    external fun load(): Int
    external fun loadPeak(): Int
    external fun dropped(): Int

    // writes (any thread)
    external fun midi(status: Int, data1: Int, data2: Int, timeNs: Long)
    external fun param(id: Int, value: Int)
    external fun event(kind: Int, a: Int, v: Int)
    external fun saveUser(slot: Int, name: String)
    external fun allOff()

    // the tables
    external fun paramCount(): Int
    external fun paramInfo(i: Int): IntArray       // id, hi, flags (1 a card, 2 a choice)
    external fun paramName(i: Int): String
    external fun paramModule(i: Int): String
    external fun valueText(i: Int, v: Int): String
    external fun familyCount(): Int
    external fun familyName(f: Int): String
    external fun familySize(f: Int): Int
    external fun soundName(f: Int, s: Int): String
    external fun presetCount(): Int
    external fun presetName(i: Int): String
    external fun categoryCount(): Int
    external fun categoryName(i: Int): String
    external fun categoryStart(i: Int): Int

    // what the app shows (UI thread): snap() first, then the reads
    external fun snap(): Int
    external fun values(out: IntArray)
    external fun shownText(i: Int): String
    external fun lane(k: Int, out: IntArray)
    external fun laneSound(k: Int): String
    external fun laneFamily(k: Int): String
    external fun cardLabel(k: Int, j: Int): String
    external fun global(out: IntArray)
    external fun presetLoaded(): String
    external fun userName(n: Int): String
    external fun activity(events: IntArray, peaks: IntArray)

    // the state (control thread)
    external fun stateGet(): String?
    external fun stateSet(json: String): Boolean
}
