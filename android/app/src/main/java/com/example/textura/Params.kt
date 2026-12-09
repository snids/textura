// SPDX-License-Identifier: GPL-3.0-only
// Params.kt
// The app's parameters (read once from the core: ids, names, ranges, the names of their choices) and what the synth
// plays now (Synth: refreshed from the core's snapshot on the UI thread, ten times a second).
package com.example.textura

class ParamDef(
    val index: Int,
    val id: Int,
    val hi: Int,
    val card: Boolean,
    val choice: Boolean,
    val name: String,
    val module: String
) {
    // The names of its values (choices only), read once.
    val names: List<String> by lazy { (0..hi).map { TexturaBridge.valueText(index, it) } }

    // Centred: filled from the middle (pan, depth, pitch, transpose).
    val bipolar: Boolean =
        !choice && (name.endsWith(" PAN") || name.endsWith(" DEPTH") || name.endsWith(" PITCH") || name.endsWith(" TRANSP"))

    // The name without its group's prefix ("REVERB DECAY" in Reverb: "DECAY"; "L3 LEVEL": "LEVEL").
    val short: String
        get() {
            val words = name.split(' ')
            if (words.size > 1 && (words[0].matches(Regex("L\\d+")) || module.uppercase().startsWith(words[0]) ||
                        words[0].matches(Regex("(LFO|ENV|FOLLOW|MOD)\\d+")))) {
                return words.drop(1).joinToString(" ")
            }
            return name
        }

    fun text(v: Int): String = if (choice) names.getOrElse(v) { "$v" } else TexturaBridge.valueText(index, v)
}

object Params {
    val all: List<ParamDef> by lazy {
        (0 until TexturaBridge.paramCount()).map { i ->
            val info = TexturaBridge.paramInfo(i)
            ParamDef(i, info[0], info[1], info[2] and 1 != 0, info[2] and 2 != 0, TexturaBridge.paramName(i),
                TexturaBridge.paramModule(i))
        }
    }
    private val byId: Map<Int, ParamDef> by lazy { all.associateBy { it.id } }

    // A fresh app's values, for a double-tap (taken before the saved state is loaded).
    @Volatile
    private var defaults: IntArray? = null

    fun of(id: Int): ParamDef? = byId[id]

    fun module(name: String): List<ParamDef> = all.filter { it.module == name }

    fun defaultOf(p: ParamDef): Int = defaults?.getOrNull(p.index) ?: 0

    // Control thread, once, right after the start.
    fun captureDefaults() {
        TexturaBridge.snap()
        val v = IntArray(all.size)
        TexturaBridge.values(v)
        defaults = v
    }
}

// What the synth plays now. UI thread only.
object Synth {
    var values = IntArray(0)
        private set
    val lanes = Array(TexturaBridge.LANES) { IntArray(TexturaBridge.L_SIZE) }
    val laneSound = Array(TexturaBridge.LANES) { "" }
    val laneFamily = Array(TexturaBridge.LANES) { "" }
    val cardLabels = Array(TexturaBridge.LANES) { Array(8) { "" } }
    val g = IntArray(TexturaBridge.G_SIZE)
    var preset = ""
        private set
    val userNames = Array(TexturaBridge.USER_SCENES) { "" }
    var rev = -2
        private set

    // A new snapshot: true when there is one.
    fun refresh(): Boolean {
        val r = TexturaBridge.snap()
        if (r < 0) return false
        if (values.size != Params.all.size) values = IntArray(Params.all.size)
        TexturaBridge.values(values)
        for (k in 0 until TexturaBridge.LANES) {
            TexturaBridge.lane(k, lanes[k])
            if (r != rev) {
                laneSound[k] = TexturaBridge.laneSound(k)
                laneFamily[k] = TexturaBridge.laneFamily(k)
                for (j in 0 until 8) cardLabels[k][j] = TexturaBridge.cardLabel(k, j)
            }
        }
        TexturaBridge.global(g)
        if (r != rev) {
            preset = TexturaBridge.presetLoaded()
            for (n in 0 until TexturaBridge.USER_SCENES) userNames[n] = TexturaBridge.userName(n)
        }
        rev = r
        return true
    }

    fun value(id: Int): Int {
        val p = Params.of(id) ?: return 0
        return values.getOrElse(p.index) { 0 }
    }

    // A value's text as the app shows it now (its own unit: a card's), else from the tables.
    fun shown(p: ParamDef, v: Int): String {
        if (values.getOrNull(p.index) == v) {
            val t = TexturaBridge.shownText(p.index)
            if (t.isNotEmpty()) return t
        }
        return p.text(v)
    }

    val nlane: Int get() = g[TexturaBridge.G_NLANE].coerceIn(1, TexturaBridge.LANES)
}
