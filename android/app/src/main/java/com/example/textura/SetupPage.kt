// SPDX-License-Identifier: GPL-3.0-only
// SetupPage.kt
// Page 5: MIDI IN (one channel for every lane, or a channel per lane; the effects' CCs come on any channel), the keys'
// scale, the tempo (the app's own, or the MIDI clock it follows), and the monitor: audio, load, MIDI arriving. MIDI
// GUIDE opens the guide page (GuidePage.kt).
package com.example.textura

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout

@SuppressLint("ViewConstructor")
class SetupPage(context: Context, private val onGuide: () -> Unit) : ColumnsPage(context) {
    private val tempo = context.text("", 22f, TEXT, bold = true)
    private val clock = context.text("", 12f, TEXT_DIM)
    private val audio = context.text("", 13f, TEXT_SOFT)
    private val load = context.text("", 13f, TEXT_SOFT)
    private val ports = context.text("", 13f, TEXT_SOFT).apply { maxLines = 4 }
    private val last = context.text("", 13f, TEXT_SOFT)
    private val lights = (1..16).map { ch ->
        context.text("$ch", 12f, BACKGROUND, bold = true).apply {
            gravity = Gravity.CENTER
            background = rounded(CONTROL, context.dp(3).toFloat())
        }
    }
    private val lit = BooleanArray(16)
    var portsText: () -> String = { "" }

    // MIDI IN: ONE CHANNEL (every lane on one channel) or PER LANE (each lane's own). Not a setting of its own: every
    // lane on the same channel is ONE CHANNEL.
    private val chIds = (0 until TexturaBridge.LANES).map { TexturaBridge.laneChId(it) }
    private val one = ToggleButton(context, "ONE CHANNEL", SKY)
    private val perLane = ToggleButton(context, "A CHANNEL PER LANE", SKY)
    private val oneCh = ChoiceButton(context, 14f).apply { choices = (1..16).map { "CH $it" } }
    private val oneRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    private val laneRows = chIds.mapNotNull { Params.of(it) }.map { ParamRow(context, it, SKY, labelDp = 140) }
    private val laneBox = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private var modeSet = -1                 // (just chosen: shown until the snapshot has it)
    private var modeAt = 0L

    init {
        val guide = context.button("MIDI GUIDE: CHANNELS, NOTES, CCs  ▸", 14f) { onGuide() }
        column(1f, guide, midiPanel())
        column(1f, panel("Keys", "KEYS (PLAY MODE AND SCALE)", LEAF), tempoPanel())
        column(1f, monitorPanel())
    }

    private fun midiPanel(): View {
        val p = context.panel("MIDI IN", SKY)
        val modes = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        for ((i, b) in listOf(one, perLane).withIndex()) {
            b.setOnClickListener { setMode(i) }
            modes.addView(b, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { if (i == 0) marginEnd = context.dp(4) })
        }
        p.addView(modes)
        oneRow.addView(context.text("EVERY LANE ON", 13f, TEXT_SOFT), LinearLayout.LayoutParams(context.dp(140), LinearLayout.LayoutParams.WRAP_CONTENT))
        oneRow.addView(oneCh, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        oneCh.onChoose = { c -> chIds.forEach { TexturaBridge.param(it, c + 1) }; oneCh.show(c, "CH ${c + 1}") }
        p.addView(oneRow.apply { setPadding(0, context.dp(8), 0, 0) })
        laneRows.forEach { laneBox.addView(it) }
        p.addView(laneBox.apply { setPadding(0, context.dp(6), 0, 0) })
        p.addView(context.text("A lane hears notes and its CCs on its channel. The effects', tempo's, groove's and scale's " +
            "CCs are heard on any channel. How a note plays a lane: the lane's PLAYS (LANES).", 12f, TEXT_DIM).apply {
            setPadding(0, context.dp(8), 0, 0)
        })
        return p
    }

    // ONE CHANNEL: every lane onto lane 1's channel (channel 1 if it is OFF); PER LANE: lane n on channel n.
    private fun setMode(m: Int) {
        if (m == 0) {
            val c = Synth.value(chIds[0]).takeIf { it in 1..16 } ?: 1
            chIds.forEach { TexturaBridge.param(it, c) }
        } else {
            chIds.forEachIndexed { k, id -> TexturaBridge.param(id, k + 1) }
        }
        modeSet = m
        modeAt = android.os.SystemClock.uptimeMillis()
        showMidi()
    }

    private fun showMidi() {
        val chs = chIds.map { Synth.value(it) }
        val shared = chs.all { it == chs[0] } && chs[0] in 1..16
        val m = if (modeSet >= 0 && android.os.SystemClock.uptimeMillis() - modeAt < 400) modeSet else { modeSet = -1; if (shared) 0 else 1 }
        one.on = m == 0
        perLane.on = m == 1
        oneRow.visibility = if (m == 0) View.VISIBLE else View.GONE
        laneBox.visibility = if (m == 1) View.VISIBLE else View.GONE
        if (m == 0 && modeSet < 0) oneCh.show(chs[0] - 1, "CH ${chs[0]}")
        laneRows.forEach { it.show() }
    }

    private fun tempoPanel(): View {
        val p = context.panel("TEMPO", SAND)
        val row = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(context.button("−", 16f) { nudge(-10) })
        row.addView(tempo.apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(context.button("+", 16f) { nudge(10) })
        p.addView(row)
        p.addView(clock)
        return p
    }

    private fun nudge(d: Int) {
        val t = (Synth.g[TexturaBridge.G_TEMPO10] + d).coerceIn(400, 2400)
        TexturaBridge.event(TexturaBridge.EV_TEMPO, 0, t)
    }

    private fun monitorPanel(): View {
        val p = context.panel("MONITOR", TEXT)
        p.addView(audio)
        p.addView(load)
        p.addView(context.text("MIDI IN", 12f, TEXT_DIM, bold = true).apply { setPadding(0, context.dp(8), 0, context.dp(2)) })
        val grid = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        for (r in 0 until 2) {
            val line = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
            for (i in 0 until 8) {
                line.addView(lights[r * 8 + i], LinearLayout.LayoutParams(0, context.dp(26), 1f).apply { setMargins(0, 0, context.dp(3), context.dp(3)) })
            }
            grid.addView(line)
        }
        p.addView(grid)
        p.addView(last)
        p.addView(context.text("CONNECTED", 12f, TEXT_DIM, bold = true).apply { setPadding(0, context.dp(8), 0, context.dp(2)) })
        p.addView(ports)
        return p
    }

    override fun show() {
        super.show()
        showMidi()
        val t = Synth.g[TexturaBridge.G_TEMPO10]
        tempo.text = "%.1f BPM".format(t / 10.0)
        clock.text = if (MidiMonitor.clockLive()) "following the MIDI clock ${MidiMonitor.transport}" else "the app's own tempo (no MIDI clock)"
        val rate = TexturaBridge.deviceRate()
        audio.text = if (TexturaBridge.isRunning())
            "audio: $rate Hz, buffer ${TexturaBridge.burst()} frames, latency ${TexturaBridge.latency() * 1000 / maxOf(rate, 1)} ms " +
                "(computed at 44.1 kHz)"
        else "audio: off"
        load.text = "load ${TexturaBridge.load()} %   peak ${TexturaBridge.loadPeak()} %" +
            (TexturaBridge.dropped().let { if (it > 0) "   dropped $it" else "" })
        last.text = "last: ${MidiMonitor.last}"
        ports.text = portsText()
    }

    // The channel lights (often: every 50 ms).
    fun showLights() {
        for (ch in 1..16) {
            val on = MidiMonitor.recent(ch)
            if (on != lit[ch - 1]) {
                lit[ch - 1] = on
                lights[ch - 1].background = rounded(if (on) laneColour(ch - 1) else CONTROL, context.dp(3).toFloat())
                lights[ch - 1].setTextColor(if (on) onFill(laneColour(ch - 1)) else TEXT_DIM)
            }
        }
    }
}
