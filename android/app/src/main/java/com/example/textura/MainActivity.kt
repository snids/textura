// SPDX-License-Identifier: GPL-3.0-only
// MainActivity.kt
// The screen: a top bar (the pages, the preset loaded with ◀ ▶, PLAY ALL / STOP ALL, MUTE ALL, RANDOM, UNDO, the output
// level) over page 1 (LANES), 2 (EFFECTS), 3 (MOVEMENT), 4 (PRESETS) or 5 (SETUP · MONITOR). It follows the synth:
// whatever changes a setting (the screen, MIDI, a preset, the dice) shows within a tenth of a second.
package com.example.textura

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

class MainActivity : AppCompatActivity() {

    private lateinit var midiInput: MidiInputManager
    private lateinit var lanes: LanesPage
    private lateinit var effects: EffectsPage
    private lateinit var movement: MovementPage
    private lateinit var presets: PresetsPage
    private lateinit var setup: SetupPage
    private lateinit var pages: List<View>
    private lateinit var tabs: List<TextView>
    private lateinit var presetName: TextView
    private lateinit var readout: TextView
    private lateinit var playAll: ToggleButton
    private lateinit var muteAll: ToggleButton
    private lateinit var undo: TextView
    private lateinit var outMeter: Meter
    private val handler = Handler(Looper.getMainLooper())
    private var page = 0
    private var ticks = 0
    private var selShown = -1
    private val events = IntArray(TexturaBridge.LANES)
    private val peaks = IntArray(TexturaBridge.LANES)

    private val refresh = object : Runnable {
        override fun run() {
            TexturaBridge.activity(events, peaks)
            if (page == 0) lanes.showActivity(peaks)
            if (page == 4) setup.showLights()
            if (ticks++ % 2 == 0 && Synth.refresh()) showAll()
            handler.postDelayed(this, 50)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        midiInput = MidiInputManager(this)
        val screen = buildScreen()
        // The status and navigation bars are hidden (hideSystemBars): the controls take the whole screen. A swipe in
        // from the edge shows the bars for a moment, over the controls. Only a camera cutout is kept clear of.
        ViewCompat.setOnApplyWindowInsetsListener(screen) { v, insets ->
            val cut = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            v.setPadding(cut.left + dp(8), cut.top + dp(6), cut.right + dp(8), cut.bottom + dp(6))
            insets
        }
        setContentView(screen)
        hideSystemBars()
        Readout.show = { s ->
            readout.text = s ?: ""
            readout.visibility = if (s == null) View.GONE else View.VISIBLE
            presetName.visibility = if (s == null) View.VISIBLE else View.GONE
        }
        showPage(0)
    }

    override fun onStart() {
        super.onStart()
        Engine.acquire(this)
        midiInput.start()
        setup.portsText = { midiInput.connected.joinToString("\n").ifEmpty { "no controller (MidiSeq connects as an app)" } }
        handler.post(refresh)
    }

    override fun onStop() {
        handler.removeCallbacks(refresh)
        midiInput.stop()
        Engine.release(this)
        super.onStop()
    }

    // Full screen: no status bar, no navigation bar. Swipe in from an edge to show them briefly.
    private fun hideSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()      // hidden again after a menu, a dialog or another app
    }

    // ---- building ----

    private fun buildScreen(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xFF0E0E0E.toInt())
        }
        root.addView(buildTopBar())
        val frame = FrameLayout(this)
        lanes = LanesPage(this) { k -> select(k) }
        effects = EffectsPage(this)
        movement = MovementPage(this)
        presets = PresetsPage(this)
        setup = SetupPage(this)
        pages = listOf(lanes, effects, movement, presets, setup)
        pages.forEach { frame.addView(it) }
        root.addView(frame, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(4) })
        return root
    }

    private fun buildTopBar(): View {
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(text("TEXTURA", 20f, Color.WHITE, bold = true).apply { setPadding(dp(2), 0, dp(14), 0) })
        tabs = listOf("LANES", "EFFECTS", "MOVEMENT", "PRESETS", "SETUP").mapIndexed { i, name -> button(name, 14f) { showPage(i) } }
        tabs.forEach { t ->
            top.addView(t, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(5) })
        }

        // The preset loaded (◀ ▶: the factory presets in order); while a finger is on a control: its name and value.
        val mid = FrameLayout(this)
        val presetRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        presetRow.addView(button("◀", 14f) { step(-1) })
        presetName = text("", 15f, Color.WHITE, bold = true).apply { gravity = Gravity.CENTER; setPadding(dp(8), 0, dp(8), 0) }
        presetName.setOnClickListener { showPage(3) }
        presetRow.addView(presetName, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        presetRow.addView(button("▶", 14f) { step(1) })
        readout = text("", 15f, ACCENT_HELD, bold = true).apply { gravity = Gravity.CENTER; visibility = View.GONE }
        mid.addView(presetRow)
        mid.addView(readout, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        top.addView(mid, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(dp(8), 0, dp(8), 0) })

        playAll = ToggleButton(this, "PLAY ALL", 0xFF60D060.toInt()).apply { setOnClickListener { TexturaBridge.event(TexturaBridge.EV_REC, 0, 0) } }
        muteAll = ToggleButton(this, "MUTE ALL", 0xFFFF6060.toInt()).apply { setOnClickListener { TexturaBridge.event(TexturaBridge.EV_MUTEALL, 0, 0) } }
        val random = button("RANDOM", 13f) {
            TexturaBridge.event(TexturaBridge.EV_DICE, TexturaBridge.DICE_ALL or 15, (System.nanoTime() and 0x7FFFFFFF).toInt())
        }
        undo = button("UNDO", 13f) { TexturaBridge.event(TexturaBridge.EV_UNDO, 0, 0) }
        for (b in listOf<View>(playAll, muteAll, random, undo)) {
            top.addView(b, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(5) })
        }
        outMeter = Meter(this, Color.WHITE)
        top.addView(outMeter, LinearLayout.LayoutParams(dp(70), dp(8)).apply { marginStart = dp(4) })
        top.addView(button("ALL OFF", 13f) { TexturaBridge.allOff() }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { marginStart = dp(8) })
        return top
    }

    // ---- what is shown ----

    private fun showPage(n: Int) {
        page = n
        pages.forEachIndexed { i, v -> v.visibility = if (i == n) View.VISIBLE else View.GONE }
        tabs.forEachIndexed { i, t ->
            t.background = rounded(if (n == i) Color.WHITE else CONTROL, dp(4).toFloat())
            t.setTextColor(if (n == i) Color.BLACK else Color.WHITE)
        }
        if (Synth.rev >= -1) showAll()
    }

    private fun select(k: Int) {
        TexturaBridge.event(TexturaBridge.EV_SEL, k, 0)
    }

    // The factory presets in order: the next or previous one from the one loaded.
    private fun step(d: Int) {
        val cur = Synth.g[TexturaBridge.G_SCENE]
        val next = if (cur in 0 until TexturaBridge.FACTORY) (cur + d).mod(TexturaBridge.FACTORY) else if (d > 0) 0 else TexturaBridge.FACTORY - 1
        TexturaBridge.event(TexturaBridge.EV_LOAD, 0, next)
    }

    private fun showAll() {
        val g = Synth.g
        val edited = if (g[TexturaBridge.G_EDITED] != 0) "  *" else ""
        presetName.text = (Synth.preset.ifEmpty { "TEXTURA" }) + edited
        playAll.on = g[TexturaBridge.G_ANYRUN] != 0
        playAll.text = if (g[TexturaBridge.G_ANYRUN] != 0) "STOP ALL" else "PLAY ALL"
        muteAll.on = g[TexturaBridge.G_MUTEALL] != 0
        undo.alpha = if (g[TexturaBridge.G_UNDO] != 0) 1f else 0.4f
        val db = g[TexturaBridge.G_OUTDB10] / 10f
        outMeter.level = ((db + 60f) / 60f)
        val sel = g[TexturaBridge.G_SEL]
        lanes.cards.forEachIndexed { k, c -> c.selectedLane = k == sel }
        if (sel != selShown) {
            selShown = sel
            if (sel in 0 until TexturaBridge.LANES) lanes.reveal(sel)
        }
        when (page) {
            0 -> lanes.show()
            1 -> effects.show()
            2 -> movement.show()
            3 -> presets.show()
            4 -> setup.show()
        }
    }
}
