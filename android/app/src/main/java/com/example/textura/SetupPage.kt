// SPDX-License-Identifier: GPL-3.0-only
// SetupPage.kt
// Page 5: MIDI (each lane's channel, SELECTED CH, FX CHANNEL, what SELECTED CH's keys do), the keys' scale, the tempo
// (the app's own, or the MIDI clock it follows), and the monitor: audio, load, MIDI arriving.
package com.example.textura

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

@SuppressLint("ViewConstructor")
class SetupPage(context: Context) : ColumnsPage(context) {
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

    init {
        val midiParams = Params.module("MIDI")
        val lanesCh = midiParams.filter { it.name.startsWith("MIDI LANE") }
        val others = midiParams.filter { !it.name.startsWith("MIDI LANE") }
        val midi = ModulePanel(context, "MIDI IN", others, SKY, 140)
        val chans = ModulePanel(context, "LANE CHANNELS", lanesCh, SKY, 140)
        column(1f, chans)
        column(1f, midi, panel("Keys", "KEYS (PLAY MODE AND SCALE)", LEAF), tempoPanel())
        column(1f, monitorPanel())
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
        p.addView(TextView(context).apply {
            text = "MidiSeq and other apps play \"Textura Synth\"; USB and Bluetooth controllers are opened by themselves. " +
                "Lane n listens on its channel; notes on SELECTED CH play the selected lane. A note plays a stopped lane while it is " +
                "held (its ▶ lit); a lane started with ▶ plays on. With MIDI KEYS at FM-1 KEYS, " +
                "F3 .. G5 there are the FM-1's keys (lanes, HOW MANY, HOW ACTIVE). CC 7 LEVEL, 10 PAN, 20 ENGINE, " +
                "21 HOW MANY, 22 HOW ACTIVE, 14-19 and 23-24 the cards; the effects on FX CHANNEL. MIDI clock leads " +
                "the tempo while it runs."
            textSize = 12f
            setTextColor(TEXT_DIM)
            setPadding(0, context.dp(10), 0, 0)
        })
        return p
    }

    override fun show() {
        super.show()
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
