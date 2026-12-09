// SPDX-License-Identifier: GPL-3.0-only
// PresetsPage.kt
// Page 4: the factory presets in their categories, the landscapes, the user scenes U01 .. U16 (SAVE stores the scene
// that plays into one, named), and how a load treats the effects and the tempo.
package com.example.textura

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.text.InputFilter
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

@SuppressLint("ViewConstructor")
class PresetsPage(context: Context) : LinearLayout(context) {
    private val factory = ArrayList<Pair<Int, TextView>>()
    private val lands = ArrayList<TextView>()
    private val users = ArrayList<TextView>()
    private val saveMode = ToggleButton(context, "SAVE…", ACCENT_HELD)
    private val options = Params.module("Scenes").filter { it.id != TexturaBridge.ID_PRESET }.map { ParamRow(context, it, TEXT, labelDp = 170) }

    init {
        orientation = VERTICAL

        // The factory presets: one column a category, all of them sharing the page's width.
        val grid = LinearLayout(context).apply { orientation = HORIZONTAL }
        for (c in 0 until TexturaBridge.categoryCount()) {
            val col = LinearLayout(context).apply { orientation = VERTICAL }
            col.addView(context.text(TexturaBridge.categoryName(c), 12f, SKY, bold = true).apply {
                setPadding(context.dp(2), 0, 0, context.dp(3))
            })
            for (i in TexturaBridge.categoryStart(c) until TexturaBridge.categoryStart(c + 1)) {
                val b = context.button(TexturaBridge.presetName(i), 12f) { load(i) }
                b.setPadding(context.dp(2), 0, context.dp(2), 0)
                b.maxLines = 1
                b.setAutoSizeTextTypeUniformWithConfiguration(9, 12, 1, TypedValue.COMPLEX_UNIT_SP)
                factory.add(i to b)
                col.addView(b, LayoutParams(LayoutParams.MATCH_PARENT, context.dp(30)).apply { bottomMargin = context.dp(3) })
            }
            grid.addView(col, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = context.dp(3) })
        }
        addView(ScrollView(context).apply { addView(grid) }, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))

        // The landscapes (a family's sounds onto the lanes, stopped).
        val ls = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        ls.addView(context.text("LANDSCAPES", 12f, LEAF, bold = true), LayoutParams(context.dp(96), LayoutParams.WRAP_CONTENT))
        for (f in 0 until TexturaBridge.familyCount()) {
            val b = context.button(TexturaBridge.familyName(f), 12f) { load(TexturaBridge.LOAD_LANDSCAPE + f) }
            lands.add(b)
            ls.addView(b, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = context.dp(3) })
        }
        addView(ls, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(6) })

        // The user scenes.
        val us = LinearLayout(context).apply { orientation = VERTICAL }
        for (row in 0 until 2) {
            val line = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            line.addView(if (row == 0) context.text("YOURS", 12f, ACCENT_HELD, bold = true) else saveMode,
                LayoutParams(context.dp(92), LayoutParams.WRAP_CONTENT).apply { marginEnd = context.dp(4) })
            for (i in 0 until 8) {
                val n = row * 8 + i
                val b = context.button("", 12f) { user(n) }
                users.add(b)
                line.addView(b, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { setMargins(0, context.dp(2), context.dp(3), context.dp(2)) })
            }
            us.addView(line)
        }
        saveMode.setOnClickListener { saveMode.on = !saveMode.on }
        addView(us, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(6) })

        val opt = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        options.forEach { opt.addView(it, LayoutParams(context.dp(330), LayoutParams.WRAP_CONTENT).apply { marginEnd = context.dp(16) }) }
        opt.addView(TextView(context), LayoutParams(0, 1, 1f))
        opt.addView(context.button("UNDO LAST LOAD", 13f) { TexturaBridge.event(TexturaBridge.EV_UNDO, 0, 0) })
        addView(opt, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = context.dp(6) })
    }

    private fun load(what: Int) {
        TexturaBridge.event(TexturaBridge.EV_LOAD, 0, what)
    }

    private fun user(n: Int) {
        val used = Synth.g[TexturaBridge.G_USER] and (1 shl n) != 0
        if (!saveMode.on) {
            if (used) load(TexturaBridge.FACTORY + n)
            return
        }
        // SAVE: a name (letters, digits, space - & ' .; 11 at most), and a word before replacing a saved one.
        val field = EditText(context).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            filters = arrayOf(InputFilter.LengthFilter(11), InputFilter.AllCaps())
            setText(if (used) Synth.userNames[n].trim() else "")
            setSelection(text.length)
        }
        AlertDialog.Builder(context)
            .setTitle(if (used) "Replace U%02d %s?".format(n + 1, Synth.userNames[n].trim()) else "Save into U%02d".format(n + 1))
            .setMessage("Name (empty: the landscape's name)")
            .setView(field)
            .setPositiveButton(if (used) "REPLACE" else "SAVE") { _, _ ->
                val name = field.text.toString().uppercase().filter { it in 'A'..'Z' || it in '0'..'9' || it in " -&'." }
                TexturaBridge.saveUser(n, name)
                saveMode.on = false
            }
            .setNegativeButton("CANCEL", null)
            .show()
    }

    fun show() {
        val scene = Synth.g[TexturaBridge.G_SCENE]
        for ((i, b) in factory) mark(b, i == scene)
        val userMask = Synth.g[TexturaBridge.G_USER]
        users.forEachIndexed { n, b ->
            val used = userMask and (1 shl n) != 0
            val t = "U%02d %s".format(n + 1, if (used) Synth.userNames[n].trim() else "—")
            if (b.text.toString() != t) b.text = t
            mark(b, scene == TexturaBridge.FACTORY + n)
            b.alpha = if (used || saveMode.on) 1f else 0.5f
        }
        options.forEach { it.show() }
    }

    private fun mark(b: TextView, on: Boolean) {
        val tag = if (on) 1 else 0
        if (b.tag == tag) return
        b.tag = tag
        b.background = rounded(if (on) SELECTED else CONTROL, context.dp(4).toFloat())
        b.setTextColor(if (on) BACKGROUND else TEXT)
    }
}
