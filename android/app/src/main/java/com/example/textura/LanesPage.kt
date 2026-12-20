// SPDX-License-Identifier: GPL-3.0-only
// LanesPage.kt
// Page 1: the lanes, six at a time (1-6, 7-12, 13-16), each a card: its sound, HOW MANY, HOW ACTIVE, how it plays
// (▶ FREE: while ▶ is on; MIDI NOTES: while a note on its channel is held), its sound's cards, LEVEL and PAN, its
// activity. LANES - / + sets how many are in use.
package com.example.textura

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView

// HOW MANY and HOW ACTIVE: settings, never a start or a stop (only ▶, or a MIDI note on a MIDI NOTES lane, plays a lane). Step i is the core's i + 1.
val HOW_MANY = listOf("1", "2", "4", "10", "19", "32")
val HOW_ACTIVE = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9")

@SuppressLint("ViewConstructor")
class LaneCard(context: Context, val lane: Int, private val onSelect: (Int) -> Unit) : LinearLayout(context) {
    private val colour = laneColour(lane)
    private val number = context.text("${lane + 1}", 20f, colour, bold = true)
    private val channel = context.text("", 11f, TEXT_DIM)
    private val sound = ChoiceButton(context, 14f)
    private val mute = ToggleButton(context, "M", MUTED)
    private val solo = ToggleButton(context, "S", ACCENT_HELD)
    private val run = ToggleButton(context, "▶", colour)
    private val many = StepRow(context, HOW_MANY, colour).apply { title = "L${lane + 1} HOW MANY" }
    private val active = StepRow(context, HOW_ACTIVE, colour).apply { title = "L${lane + 1} HOW ACTIVE" }
    private val free = ToggleButton(context, "▶ FREE", colour)
    private val midi = ToggleButton(context, "MIDI NOTES", colour)
    private var trigSet = -1                 // (just chosen: shown until the snapshot has it)
    private var trigAt = 0L
    private val cards = Array(8) { ParamFader(context, true, colour) }
    private val level = ParamFader(context, true, TEXT)
    private val pan = ParamFader(context, true, TEXT)
    private val meter = Meter(context, colour)
    private val body = LinearLayout(context)
    private val empty = context.text("no sound: tap  SOUND ▾", 13f, TEXT_DIM).apply { gravity = Gravity.CENTER }
    private var shownLabels = ""
    var selectedLane = false
        set(v) {
            if (field == v && background != null) return
            field = v
            background = rounded(PANEL, context.dp(6).toFloat(), if (v) colour else EDGE, context.dp(if (v) 2 else 1))
        }

    init {
        orientation = VERTICAL
        setPadding(context.dp(8), context.dp(6), context.dp(8), context.dp(6))
        selectedLane = false

        val head = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val numberBox = LinearLayout(context).apply {
            orientation = VERTICAL
            addView(number)
            addView(channel)
            setOnClickListener { onSelect(lane) }
        }
        head.addView(numberBox, LayoutParams(context.dp(34), LayoutParams.WRAP_CONTENT))
        sound.arrow = true
        sound.setOnClickListener { chooseSound() }
        head.addView(sound, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = context.dp(4) })
        val dice = context.button("⚄", 15f) { TexturaBridge.event(TexturaBridge.EV_DICE, lane, (System.nanoTime() and 0x7FFFFFFF).toInt()) }
        for (b in listOf(dice, run, mute, solo)) {
            // (no padding: the glyph centred in its square)
            b.setPadding(0, 0, 0, 0)
            b.gravity = Gravity.CENTER
            b.includeFontPadding = false
            head.addView(b, LayoutParams(context.dp(40), context.dp(36)).apply { marginStart = context.dp(4) })
        }
        // (a MIDI NOTES lane: its notes play it, ▶ only shows it)
        run.setOnClickListener { if (!midiTrig()) TexturaBridge.event(TexturaBridge.EV_LANERUN, lane, if (run.on) 0 else 1) }
        mute.setOnClickListener { TexturaBridge.event(TexturaBridge.EV_MUTE, lane, if (mute.on) 0 else 1) }
        solo.setOnClickListener {
            val mask = Synth.g[TexturaBridge.G_SOLO] xor (1 shl lane)
            TexturaBridge.event(TexturaBridge.EV_SOLO, 0, mask)
        }
        addView(head)

        many.onChoose = { v -> TexturaBridge.param(TexturaBridge.laneId(lane, TexturaBridge.PL_COUNT), v + 1) }
        active.onChoose = { v -> TexturaBridge.param(TexturaBridge.laneId(lane, TexturaBridge.PL_ACTIVE), v + 1) }
        addView(context.text("HOW MANY", 10f, TEXT_DIM).apply { setPadding(0, context.dp(4), 0, context.dp(1)) })
        addView(many)
        addView(context.text("HOW ACTIVE", 10f, TEXT_DIM).apply { setPadding(0, context.dp(3), 0, context.dp(1)) })
        addView(active)
        addView(context.text("PLAYS", 10f, TEXT_DIM).apply { setPadding(0, context.dp(3), 0, context.dp(1)) })
        val trig = LinearLayout(context).apply { orientation = HORIZONTAL }
        for ((i, b) in listOf(free, midi).withIndex()) {
            b.textSize = 11f
            b.setPadding(0, 0, 0, 0)
            b.setOnClickListener { setTrig(i) }
            trig.addView(b, LayoutParams(0, context.dp(24), 1f).apply { if (i == 0) marginEnd = context.dp(2) })
        }
        addView(trig)

        body.orientation = HORIZONTAL
        body.setPadding(0, context.dp(6), 0, 0)
        for (j in 0 until 8) {
            Params.of(TexturaBridge.laneId(lane, TexturaBridge.PL_CARD0 + j))?.let { cards[j].bind(it, "") }
            cards[j].fitLabel()
            body.addView(cards[j], LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        }
        level.fitLabel()
        pan.fitLabel()
        body.addView(View(context), LayoutParams(context.dp(6), 1))
        Params.of(TexturaBridge.laneId(lane, TexturaBridge.PL_LEVEL))?.let { level.bind(it, "LEVEL") }
        Params.of(TexturaBridge.laneId(lane, TexturaBridge.PL_PAN))?.let { pan.bind(it, "PAN") }
        body.addView(level, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        body.addView(pan, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        addView(body, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(empty, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(meter, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(4)).apply { topMargin = context.dp(4) })
    }

    private fun setTrig(v: Int) {
        TexturaBridge.param(TexturaBridge.laneId(lane, TexturaBridge.PL_TRIG), v)
        trigSet = v
        trigAt = android.os.SystemClock.uptimeMillis()
        showTrig()
    }

    private fun midiTrig(): Boolean {
        if (trigSet >= 0 && android.os.SystemClock.uptimeMillis() - trigAt < 400) return trigSet == 1
        trigSet = -1
        return Synth.value(TexturaBridge.laneId(lane, TexturaBridge.PL_TRIG)) != 0
    }

    private fun showTrig() {
        val m = midiTrig()
        free.on = !m
        midi.on = m
        run.alpha = if (m) 0.45f else 1f
    }

    // The sound browser: a family, then its sound.
    private fun chooseSound() {
        val menu = PopupMenu(context, sound)
        for (f in 0 until TexturaBridge.familyCount()) {
            val sub = menu.menu.addSubMenu(TexturaBridge.familyName(f))
            for (s in 0 until TexturaBridge.familySize(f)) {
                sub.add(0, f * 16 + s, s, TexturaBridge.soundName(f, s))
            }
        }
        menu.setOnMenuItemClickListener { item ->
            if (!item.hasSubMenu()) {
                TexturaBridge.event(TexturaBridge.EV_SOUND, lane, item.itemId or TexturaBridge.SOUND_KEEP)
                onSelect(lane)
            }
            true
        }
        menu.show()
    }

    // From the synth.
    fun show() {
        val l = Synth.lanes[lane]
        val used = l[TexturaBridge.L_USED] != 0
        val ch = l[TexturaBridge.L_CH]
        channel.text = if (ch == 0) "OFF" else "CH $ch"
        val name = if (used) "${Synth.laneSound[lane]}" else "SOUND"
        sound.show(0, name)
        mute.on = l[TexturaBridge.L_MUTE] != 0
        solo.on = Synth.g[TexturaBridge.G_SOLO] and (1 shl lane) != 0
        run.on = l[TexturaBridge.L_RUN] != 0
        many.value = (Synth.value(TexturaBridge.laneId(lane, TexturaBridge.PL_COUNT)) - 1).coerceIn(0, HOW_MANY.size - 1)
        active.value = (Synth.value(TexturaBridge.laneId(lane, TexturaBridge.PL_ACTIVE)) - 1).coerceIn(0, HOW_ACTIVE.size - 1)
        showTrig()
        body.visibility = if (used) View.VISIBLE else View.GONE
        empty.visibility = if (used) View.GONE else View.VISIBLE
        many.alpha = if (used) 1f else 0.4f
        active.alpha = if (used) 1f else 0.4f
        if (!used) return
        val n = l[TexturaBridge.L_NCARD].coerceIn(0, 8)
        val labels = (0 until n).joinToString("|") { Synth.cardLabels[lane][it] }
        if (labels != shownLabels) {
            shownLabels = labels
            for (j in 0 until 8) {
                val lab = Synth.cardLabels[lane][j]
                cards[j].visibility = if (j < n) View.VISIBLE else View.GONE   // (the sound's cards share the width)
                cards[j].label.text = lab
                cards[j].name = "L${lane + 1} $lab"
            }
        }
        val modMask = l[TexturaBridge.L_CARDMOD]
        for (j in 0 until n) {
            // A card the modulation moves shows where it is now.
            val id = TexturaBridge.laneId(lane, TexturaBridge.PL_CARD0 + j)
            cards[j].show(if (modMask and (1 shl j) != 0) l[TexturaBridge.L_LIVE0 + j] else Synth.value(id))
            cards[j].label.setTextColor(if (modMask and (1 shl j) != 0) ACCENT else TEXT_DIM)
        }
        level.show(Synth.value(TexturaBridge.laneId(lane, TexturaBridge.PL_LEVEL)))
        pan.show(Synth.value(TexturaBridge.laneId(lane, TexturaBridge.PL_PAN)))
    }

    // The activity: its peak (0 .. 255 = -72 .. 0 dBFS).
    fun showActivity(peak: Int) {
        meter.level = peak / 255f
    }
}

@SuppressLint("ViewConstructor")
class LanesPage(context: Context, private val onSelect: (Int) -> Unit) : LinearLayout(context) {
    val cards = Array(TexturaBridge.LANES) { k -> LaneCard(context, k, onSelect) }
    private val rows = Array(2) { LinearLayout(context) }
    private var bank = 0
    private val bankButtons = (0 until BANKS).map { b ->
        val first = b * PER_BANK + 1
        val last = minOf((b + 1) * PER_BANK, TexturaBridge.LANES)
        context.button("LANES $first-$last", 13f) { showBank(b) }
    }
    private val count = context.text("", 14f, TEXT, bold = true)

    init {
        orientation = VERTICAL
        val bar = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        bankButtons.forEach { bar.addView(it, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginEnd = context.dp(6) }) }
        bar.addView(TextView(context), LayoutParams(0, 1, 1f))
        bar.addView(context.text("LANES IN USE", 12f, TEXT_DIM).apply { setPadding(0, 0, context.dp(8), 0) })
        bar.addView(context.button("−", 16f) { setLanes(Synth.nlane - 1) })
        bar.addView(count.apply { gravity = Gravity.CENTER }, LayoutParams(context.dp(40), LayoutParams.WRAP_CONTENT))
        bar.addView(context.button("+", 16f) { setLanes(Synth.nlane + 1) })
        addView(bar, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { bottomMargin = context.dp(4) })
        for (r in rows) {
            r.orientation = HORIZONTAL
            addView(r, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        }
        showBank(0)
    }

    private fun setLanes(n: Int) {
        TexturaBridge.param(TexturaBridge.ID_LANES, n.coerceIn(1, TexturaBridge.LANES) - 1)
    }

    private fun lanesOf(b: Int) = (b * PER_BANK until minOf((b + 1) * PER_BANK, TexturaBridge.LANES))

    fun showBank(b: Int) {
        bank = b
        for (r in rows) r.removeAllViews()
        for (i in 0 until PER_BANK) {
            val k = b * PER_BANK + i
            // (the last bank has four lanes: the empty places keep the cards' width)
            val v: View = if (k < TexturaBridge.LANES) cards[k] else View(context)
            rows[i / PER_ROW].addView(v, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f).apply {
                setMargins(context.dp(4), context.dp(4), context.dp(4), context.dp(4))
            })
        }
        bankButtons.forEachIndexed { i, t ->
            t.background = rounded(if (i == b) SELECTED else CONTROL, context.dp(4).toFloat())
            t.setTextColor(TEXT)
        }
        show()
    }

    // The bank that holds lane k (a lane chosen elsewhere: by the keys, SELECTED CH).
    fun reveal(k: Int) {
        if (k / PER_BANK != bank) showBank(k / PER_BANK)
    }

    fun show() {
        val n = Synth.nlane
        count.text = "$n"
        for (k in lanesOf(bank)) {
            cards[k].alpha = if (k < n) 1f else 0.35f
            cards[k].show()
        }
        bankButtons.forEachIndexed { b, t -> t.alpha = if (b * PER_BANK < n) 1f else 0.5f }
    }

    fun showActivity(peaks: IntArray) {
        for (k in lanesOf(bank)) cards[k].showActivity(peaks[k])
    }

    companion object {
        const val PER_ROW = 3
        const val PER_BANK = 6       // two rows of three
        const val BANKS = (TexturaBridge.LANES + PER_BANK - 1) / PER_BANK
    }
}
