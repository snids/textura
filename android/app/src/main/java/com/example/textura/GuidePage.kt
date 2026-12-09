// SPDX-License-Identifier: GPL-3.0-only
// GuidePage.kt
// The MIDI guide (opened from SETUP): how MIDI reaches the app (the channels, the notes' gate, SELECTED CH, FX CHANNEL,
// MIDI KEYS, program change, clock) and every CC: the lanes', the effects' and globals', the matrix's sources, NRPN.
package com.example.textura

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView

@SuppressLint("ViewConstructor")
class GuidePage(context: Context, private val onBack: () -> Unit) : LinearLayout(context) {
    init {
        orientation = VERTICAL
        val head = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(context.button("◀  SETUP", 13f) { onBack() })
        head.addView(context.text("MIDI GUIDE", 16f, TEXT, bold = true).apply { setPadding(context.dp(14), 0, 0, 0) })
        addView(head, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = context.dp(6) })

        val cols = LinearLayout(context).apply { orientation = HORIZONTAL }
        cols.addView(column(
            section("GETTING MIDI IN", SKY,
                para("Pick \"Textura Synth\" as the MIDI output of a MidiSeq track (or any app). USB and Bluetooth " +
                    "controllers are opened by themselves; SETUP's monitor lights each channel as MIDI arrives.")),
            section("CHANNELS", SKY,
                table(listOf(
                    "Lane n's channel" to "Notes, CCs and NRPNs for that lane (lane n on channel n at first). Two " +
                        "lanes on one channel both listen; OFF: the lane listens to nothing.",
                    "SELECTED CH" to "Notes play the selected lane, whichever it is (channel 1 at first).",
                    "FX CHANNEL" to "CCs and NRPNs for the effects, the tempo, the groove and the scale (channel 5 " +
                        "at first).",
                    "Channel 1" to "Program change: a preset."))),
            section("NOTES", SKY,
                para("A note on a lane's channel plays a stopped lane while it is held: its ▶ lights, and the last " +
                    "note let go stops it (the tails ring out). A lane started with ▶ plays on through notes; ▶ " +
                    "pressed while a note holds the lane takes it back. ALL OFF stops what notes started."),
                para("A note's pitch and velocity shape the lane's events: a drop gets bigger as you go down, a bird " +
                    "sings higher as you go up. Notes play as sent (SCALE acts on the FM-1 keys only)."),
                para("HOW MANY and HOW ACTIVE (CC 21, 22) are settings: they never start or stop a lane. With HOW " +
                    "ACTIVE low the notes are most of what you hear; high, the lane's own cloud is.")),
            section("SELECTED CH", SKY,
                para("For playing live from one keyboard: tap a lane's number to select it and the keyboard plays " +
                    "that lane, without changing its channel. It takes its channel's notes from the lanes set to it: " +
                    "with MidiSeq sending each lane its own channel, set it to OFF (or to a channel no lane uses).")),
            section("MIDI KEYS", SKY,
                table(listOf(
                    "PLAY" to "SELECTED CH's notes play the selected lane (the default).",
                    "FM-1 KEYS" to "On SELECTED CH, F3 .. G5 are the FM-1's 27 keys: F3 .. E4 HOW MANY, F4 .. G5 HOW " +
                        "ACTIVE, the black keys select lanes 1-4 (held: mute), F#5 MUTE ALL; the black keys above G5 " +
                        "select lanes 5-16.")))
        ), LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        cols.addView(column(
            section("LANE CCs (ON THE LANE'S CHANNEL)", LEAF,
                table(listOf(
                    "7" to "LEVEL", "10" to "PAN",
                    "20" to "SOUND (any of the lane's family)",
                    "21" to "HOW MANY", "22" to "HOW ACTIVE",
                    "14 15 16 17" to "the sound's cards 1-4",
                    "18 19 23 24" to "the sound's cards 5-8"))),
            section("MOVEMENT SOURCES", LEAF,
                table(listOf(
                    "Velocity" to "a note's: the matrix's VELOCITY",
                    "CC 1" to "MOD WHEEL",
                    "Aftertouch" to "channel and polyphonic: AFTERTOUCH",
                    "MOD CC" to "CC 2 at first: the matrix's CC source (MOD CC, on the MOVEMENT page)"))),
            section("PROGRAM CHANGE (CHANNEL 1)", LEAF,
                table(listOf("0 - 99" to "F001 - F100", "100 - 115" to "U01 - U16", "116 - 125" to "F101 - F110"))),
            section("CLOCK", LEAF,
                para("MIDI clock in (MidiSeq's): it leads the tempo while it runs, and Start, Continue and Stop move " +
                    "the transport; Song Position is followed. Without a clock the app keeps its own tempo (SETUP).")),
            section("NRPN: EVERY PARAMETER", LEAF,
                para("On any channel that listens: CC 99 the scope, CC 98 the index, CC 6 the value (0-127 over the " +
                    "whole range)."),
                table(listOf(
                    "0 - 3" to "lanes 1-4: 0 SOUND, 1 HOW MANY, 2 HOW ACTIVE, 3 LEVEL, 4 PAN, 8-15 the cards",
                    "16 - 27" to "lanes 5-16, the same",
                    "4" to "the globals (68-79 LANE 5-16 CHANNEL, 80 FX CHANNEL, 81 LANES)",
                    "5" to "LFO n × 16 + 0 SHAPE, 1 RATE, 2 SYNC, 3 MODE, 4 PHASE, 5 WIDTH, 6 JITTER, 7 FADE, " +
                        "8 RESTART, 9 LEVEL",
                    "6" to "ENV n × 16 + 0 TRIGGER .. 7 LOOP; FOLLOW n: 32 + n × 16 + 0 INPUT .. 3 GAIN",
                    "7" to "matrix slot × 4 + 0 SOURCE, 1 TARGET, 2 DEPTH, 3 SPREAD; 64 the MOD CC")))
        ), LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        cols.addView(column(
            section("EFFECT AND GLOBAL CCs (ON FX CHANNEL)", SAND,
                para("A CC's 0-127 covers the whole range. Lane 5 shares channel 5 at first: the numbers differ, so " +
                    "both work."),
                table(listOf(
                    "95" to "COMP on (≥ 64) / off",
                    "115 116 117" to "COMP THR / ATTACK / REL",
                    "118 119" to "COMP RATIO / MAKEUP",
                    "76 77 78" to "DRIVE AMOUNT / TONE / MIX",
                    "79" to "DRIVE TYPE",
                    "75 74" to "FILTER HIGH PASS / LOW PASS",
                    "71 70" to "FILTER RESONANCE / SLOPE",
                    "102 103 104" to "DELAY MIX / TIME / FEEDBACK",
                    "114" to "DELAY SYNC",
                    "105 - 108" to "GRAINS / SIZE / SPRAY / PITCH",
                    "109 110 111" to "REVERSE / SPREAD / TONE",
                    "112 113" to "GRAIN / FREEZE (≥ 64)",
                    "81 82 83" to "MOD / MOD RATE / INTERVALS",
                    "85 91" to "REVERB TYPE / MIX",
                    "86 87" to "REVERB DECAY / TONE",
                    "88 89 90 92" to "REVERB PREDELAY / SIZE / MOD / LOWCUT",
                    "93 94" to "SHIMMER / SHIFT",
                    "25 26 27" to "M/S MID / SIDE / WIDTH",
                    "28" to "M/S MONO (≥ 64)",
                    "3" to "BPM",
                    "9" to "TAP (a value over 63 is a tap)",
                    "80" to "TRANSPORT (≥ 64 runs)",
                    "84" to "GROOVE AMOUNT",
                    "68 72" to "SCALE MODE / SCALE",
                    "73 69" to "ROOT / TRANSP")))
        ), LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(cols, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    private fun column(vararg views: View): View {
        val col = LinearLayout(context).apply { orientation = VERTICAL }
        for (v in views) col.addView(v, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = context.dp(6) })
        return ScrollView(context).apply {
            addView(col)
            setPadding(context.dp(3), 0, context.dp(3), 0)
        }
    }

    private fun section(title: String, colour: Int, vararg body: View): View {
        val p = context.panel(title, colour)
        body.forEach { p.addView(it) }
        return p
    }

    private fun para(s: String): View = context.text(s, 13f, TEXT_SOFT).apply {
        maxLines = Int.MAX_VALUE
        ellipsize = null
        setPadding(0, 0, 0, context.dp(6))
    }

    // Rows of a key (a channel, a CC, a scope) and what it does.
    private fun table(rows: List<Pair<String, String>>): View {
        val t = LinearLayout(context).apply { orientation = VERTICAL }
        for ((k, v) in rows) {
            val r = LinearLayout(context).apply { orientation = HORIZONTAL; setPadding(0, context.dp(2), 0, context.dp(2)) }
            r.addView(context.text(k, 13f, TEXT, bold = true), LayoutParams(context.dp(96), LayoutParams.WRAP_CONTENT))
            r.addView(context.text(v, 13f, TEXT_SOFT).apply { maxLines = Int.MAX_VALUE; ellipsize = null },
                LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            t.addView(r)
        }
        return t
    }
}
