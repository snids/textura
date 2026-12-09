// SPDX-License-Identifier: GPL-3.0-only
// ModulePages.kt
// Page 2 (EFFECTS, in the order the sound goes through them, then the groove and the output) and page 3 (MOVEMENT:
// the LFOs, the envelopes, the followers and the 16-slot matrix). Built from the core's parameter table, so every
// parameter of those modules is here with its own name and range.
package com.example.textura

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

// A titled panel with one row per parameter.
class ModulePanel(context: Context, title: String, params: List<ParamDef>, colour: Int, labelDp: Int = 92) :
    LinearLayout(context) {
    val rows = params.map { ParamRow(context, it, colour, labelDp = labelDp) }

    init {
        orientation = VERTICAL
        background = rounded(PANEL, context.dp(6).toFloat())
        setPadding(context.dp(12), context.dp(8), context.dp(12), context.dp(10))
        addView(context.text(title, 13f, colour, bold = true).apply { setPadding(0, 0, 0, context.dp(4)) })
        rows.forEach { addView(it) }
    }

    fun show() = rows.forEach { it.show() }
}

// Columns of panels, each column scrolling on its own.
open class ColumnsPage(context: Context) : LinearLayout(context) {
    protected val panels = ArrayList<ModulePanel>()

    init {
        orientation = HORIZONTAL
    }

    protected fun column(weight: Float, vararg views: View) {
        val col = LinearLayout(context).apply { orientation = VERTICAL }
        for (v in views) {
            col.addView(v, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = context.dp(6) })
            if (v is ModulePanel) panels.add(v)
        }
        val scroll = ScrollView(context).apply { addView(col) }
        addView(scroll, LayoutParams(0, LayoutParams.MATCH_PARENT, weight).apply { setMargins(context.dp(3), 0, context.dp(3), 0) })
    }

    protected fun panel(module: String, title: String = module.uppercase(), colour: Int = TEXT): ModulePanel =
        ModulePanel(context, title, Params.module(module), colour)

    open fun show() = panels.forEach { it.show() }
}

// EFFECTS: under the DRIVE, the FILTER, the GRAIN DELAY and the REVERB, a switch per lane in use (on at first): a lane
// switched off passes that effect by (the delay and the reverb: heard dry; the delay's echoes still go on to the
// reverb). The compressor and the M/S stay on the whole mix.
@SuppressLint("ViewConstructor")
class EffectsPage(context: Context) : ColumnsPage(context) {
    private class Switches(val bit: Int, val view: LaneSwitches)
    private val switches = ArrayList<Switches>()
    private val held = LongArray(TexturaBridge.LANES)   // (a lane just switched: its snapshot may still be the old one)

    init {
        val fx = SAND
        column(1f, panel("Compressor", colour = fx), lanes(panel("Drive", colour = fx), TexturaBridge.FXOFF_DRIVE))
        column(1f, lanes(panel("Filter", colour = fx), TexturaBridge.FXOFF_FILTER), panel("M/S", colour = fx),
            panel("Output", "OUTPUT (BINAURAL)", fx))
        column(1f, lanes(panel("Grain delay", "GRAIN DELAY", fx), TexturaBridge.FXOFF_DELAY))
        column(1f, lanes(panel("Reverb", colour = fx), TexturaBridge.FXOFF_REVERB), panel("Groove", colour = SKY))
    }

    private fun lanes(p: ModulePanel, bit: Int): ModulePanel {
        val v = LaneSwitches(context)
        p.addView(context.text("LANES", 12f, TEXT_DIM).apply { setPadding(0, context.dp(8), 0, context.dp(4)) })
        p.addView(v, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        v.onToggle = { k ->
            val id = TexturaBridge.laneId(k, TexturaBridge.PL_FXOFF)
            var off = 0
            for (s in switches) if (!s.view.on[k]) off = off or s.bit
            TexturaBridge.param(id, off)
            held[k] = android.os.SystemClock.uptimeMillis()
        }
        switches.add(Switches(bit, v))
        return p
    }

    override fun show() {
        super.show()
        val n = Synth.nlane
        val now = android.os.SystemClock.uptimeMillis()
        for (s in switches) {
            s.view.count = n
            for (k in 0 until n) {
                if (now - held[k] < 400) continue
                val off = Synth.value(TexturaBridge.laneId(k, TexturaBridge.PL_FXOFF))
                s.view.set(k, off and s.bit == 0)
            }
        }
    }
}

// MOVEMENT: one LFO at a time (its selector shows which LFOs are routed), the envelopes and followers, the matrix.
@SuppressLint("ViewConstructor")
class MovementPage(context: Context) : ColumnsPage(context) {
    private val mv = SEA
    private val lfoPanels = (1..8).map { ModulePanel(context, "LFO $it", Params.module("LFO $it"), mv) }
    private val lfoBox = LinearLayout(context).apply { orientation = VERTICAL }
    private val lfoButtons = (0 until 8).map { i -> context.button("${i + 1}", 13f) { showLfo(i) } }
    private var lfo = 0
    private val matrixRows = (1..16).map { MatrixRow(context, it, mv) }

    init {
        val pick = LinearLayout(context).apply { orientation = HORIZONTAL }
        lfoButtons.forEach { pick.addView(it, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = context.dp(3) }) }
        val left = LinearLayout(context).apply {
            orientation = VERTICAL
            addView(context.text("LFO", 13f, mv, bold = true))
            addView(pick)
            addView(lfoBox, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(6) })
        }
        lfoPanels.forEach { panels.add(it) }
        column(1f, left)
        column(1f, panel("ENV 1", colour = mv), panel("ENV 2", colour = mv))
        column(1f, panel("FOLLOW 1", colour = mv), panel("FOLLOW 2", colour = mv))
        val mat = LinearLayout(context).apply {
            orientation = VERTICAL
            background = rounded(PANEL, context.dp(6).toFloat())
            setPadding(context.dp(10), context.dp(8), context.dp(10), context.dp(8))
            addView(context.text("MATRIX   (source → target, depth, spread)", 13f, mv, bold = true))
            matrixRows.forEach { addView(it) }
            Params.of((7 shl 8) or 64)?.let { addView(ModulePanel(context, "", listOf(it), mv).also { p -> panels.add(p) }) }
        }
        column(2f, mat)
        showLfo(0)
    }

    private fun showLfo(i: Int) {
        lfo = i
        lfoBox.removeAllViews()
        lfoBox.addView(lfoPanels[i])
        show()
    }

    override fun show() {
        super.show()
        val routed = Synth.g[TexturaBridge.G_LFOON]
        lfoButtons.forEachIndexed { i, b ->
            b.background = rounded(if (i == lfo) SELECTED else if (routed and (1 shl i) != 0) 0xFF2C443F.toInt() else CONTROL,
                context.dp(4).toFloat())
            b.setTextColor(TEXT)
        }
        matrixRows.forEach { it.show() }
    }
}

// One matrix slot: SOURCE, TARGET, DEPTH (centred: -100 .. +100 %), SPREAD.
@SuppressLint("ViewConstructor")
class MatrixRow(context: Context, slot: Int, colour: Int) : LinearLayout(context) {
    private val pSrc = Params.of((7 shl 8) or ((slot - 1) * 4))
    private val pTgt = Params.of((7 shl 8) or ((slot - 1) * 4 + 1))
    private val pDepth = Params.of((7 shl 8) or ((slot - 1) * 4 + 2))
    private val pSpread = Params.of((7 shl 8) or ((slot - 1) * 4 + 3))
    private val src = ChoiceButton(context, 12f)
    private val tgt = ChoiceButton(context, 12f)
    private val depth = ParamFader(context, false, colour, 0)
    private val spread = ParamFader(context, false, STONE, 0)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, context.dp(2), 0, context.dp(2))
        addView(context.text("$slot", 12f, TEXT_DIM).apply { gravity = Gravity.CENTER }, LayoutParams(context.dp(22), LayoutParams.WRAP_CONTENT))
        pSrc?.let { p -> src.choices = p.names; src.onChoose = { v -> TexturaBridge.param(p.id, v) } }
        pTgt?.let { p -> tgt.choices = p.names; tgt.onChoose = { v -> TexturaBridge.param(p.id, v) } }
        pDepth?.let { depth.bind(it, "") }
        pSpread?.let { spread.bind(it, "") }
        addView(src, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1.1f).apply { marginEnd = context.dp(4) })
        addView(tgt, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1.6f).apply { marginEnd = context.dp(4) })
        addView(depth, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1.4f))
        addView(TextView(context), LayoutParams(context.dp(6), 1))
        addView(spread, LayoutParams(0, LayoutParams.WRAP_CONTENT, 0.8f))
    }

    fun show() {
        pSrc?.let { val v = Synth.values.getOrElse(it.index) { 0 }; if (v != src.index) src.show(v) }
        pTgt?.let { val v = Synth.values.getOrElse(it.index) { 0 }; if (v != tgt.index) tgt.show(v) }
        pDepth?.let { depth.show(Synth.values.getOrElse(it.index) { 100 }) }
        pSpread?.let { spread.show(Synth.values.getOrElse(it.index) { 0 }) }
        val on = (pSrc?.let { Synth.values.getOrElse(it.index) { 0 } } ?: 0) != 0
        alpha = if (on) 1f else 0.6f
    }
}
