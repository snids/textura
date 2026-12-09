// SPDX-License-Identifier: GPL-3.0-only
// Widgets.kt (after Tonitor's)
// The small parts the pages are built from: a choice button with a menu, a labelled fader, a row of steps, a toggle.
package com.example.textura

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import kotlin.math.roundToInt

// The palette: nature's colours only (forest greens, lake blues, bark browns, stone greys), deep rather than bright.
const val BACKGROUND = 0xFF12160F.toInt()  // night forest floor
const val PANEL = 0xFF1B2018.toInt()
const val CONTROL = 0xFF2B3226.toInt()
const val EDGE = 0xFF343B2E.toInt()
const val TRACK = 0xFF252B21.toInt()
const val TEXT = 0xFFE9ECDD.toInt()        // pale lichen
const val TEXT_SOFT = 0xFFC8CCBC.toInt()
const val TEXT_DIM = 0xFF9EA393.toInt()
const val SELECTED = 0xFF3F6B3A.toInt()    // a chosen page, bank or preset: fir
const val ACCENT = 0xFF5E8C4A.toInt()      // what is on, what plays, the selected lane's mark: fern
const val ACCENT_HELD = 0xFFB89A62.toInt() // dry grass
const val MUTED = 0xFFA0603A.toInt()       // rust
const val LEAF = 0xFF8DAA62.toInt()        // oak leaf (headings)
const val FOREST = 0xFF6E9B4F.toInt()
const val SEA = 0xFF4E8A80.toInt()         // deep pool
const val SKY = 0xFF7FA6C4.toInt()
const val SAND = 0xFFA07C52.toInt()   // tanned leather (was B89A6A: too pale)
const val STONE = 0xFF8E9286.toInt()

// One colour per lane: forest green, lake blue, bark brown and stone grey in turn, so neighbours differ.
val LANE_COLOURS = intArrayOf(
    0xFF6E9B4F.toInt(), 0xFF6A9CC0.toInt(), 0xFFB08A5E.toInt(), 0xFFA3A79A.toInt(),
    0xFF8AA05A.toInt(), 0xFF4F8AA0.toInt(), 0xFF9C7452.toInt(), 0xFF8C948A.toInt(),
    0xFF5F8F6A.toInt(), 0xFF7F9DBA.toInt(), 0xFFC2A273.toInt(), 0xFFB5AE94.toInt(),
    0xFF9AAE6B.toInt(), 0xFF5C7FA8.toInt(), 0xFF8E7A5C.toInt(), 0xFF7E8C78.toInt()
)

// The text on a coloured fill: dark on a light colour, light on a deep one.
fun onFill(c: Int): Int {
    val l = 0.299 * ((c shr 16) and 255) + 0.587 * ((c shr 8) and 255) + 0.114 * (c and 255)
    return if (l > 150) BACKGROUND else TEXT
}

fun laneColour(k: Int): Int = LANE_COLOURS[k.mod(LANE_COLOURS.size)]

// Condensed type everywhere: more of each name fits.
val FONT: Typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
val FONT_BOLD: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

fun Context.text(s: String, sizeSp: Float = 13f, colour: Int = TEXT_SOFT, bold: Boolean = false): TextView =
    TextView(this).apply {
        text = s
        textSize = sizeSp
        setTextColor(colour)
        typeface = if (bold) FONT_BOLD else FONT
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }

fun rounded(colour: Int, radiusPx: Float, stroke: Int = 0, strokePx: Int = 0): GradientDrawable =
    GradientDrawable().apply {
        setColor(colour)
        cornerRadius = radiusPx
        if (strokePx > 0) setStroke(strokePx, stroke)
    }

// A button that shows its value; a tap opens the list to choose from.
class ChoiceButton(context: Context, sizeSp: Float = 14f) : TextView(context) {
    var choices: List<String> = emptyList()
    var index: Int = -1
        private set
    var onChoose: ((Int) -> Unit)? = null
    var arrow = true

    init {
        textSize = sizeSp
        typeface = FONT
        setTextColor(TEXT)
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
        gravity = Gravity.CENTER_VERTICAL
        val p = context.dp(8)
        setPadding(p, context.dp(4), p, context.dp(4))
        background = rounded(CONTROL, context.dp(4).toFloat())
        setOnClickListener {
            if (choices.isEmpty()) return@setOnClickListener
            val menu = PopupMenu(context, this)
            choices.forEachIndexed { i, c -> menu.menu.add(0, i, i, c) }
            menu.setOnMenuItemClickListener { item ->
                onChoose?.invoke(item.itemId)
                true
            }
            menu.show()
        }
    }

    fun show(i: Int, label: String? = null) {
        index = i
        val t = label ?: choices.getOrNull(i) ?: "—"
        val s = if (arrow) "$t  ▾" else t
        if (text.toString() != s) text = s
    }
}

// A button that is on or off.
class ToggleButton(context: Context, label: String, private val onColour: Int = ACCENT) : TextView(context) {
    var on = false
        set(v) {
            if (field == v && background != null) return
            field = v
            background = rounded(if (v) onColour else CONTROL, context.dp(4).toFloat())
            setTextColor(if (v) onFill(onColour) else TEXT)
        }

    init {
        text = label
        textSize = 13f
        gravity = Gravity.CENTER
        typeface = FONT_BOLD
        maxLines = 1
        setPadding(context.dp(8), context.dp(5), context.dp(8), context.dp(5))
        on = false
    }
}

fun Context.button(label: String, sizeSp: Float = 14f, onClick: () -> Unit): TextView =
    TextView(this).apply {
        text = label
        textSize = sizeSp
        gravity = Gravity.CENTER
        typeface = FONT_BOLD
        maxLines = 1
        setTextColor(TEXT)
        setPadding(dp(10), dp(6), dp(10), dp(6))
        background = rounded(CONTROL, dp(4).toFloat())
        setOnClickListener { onClick() }
    }

// A fader with its label, for one integer parameter 0 .. hi. vertical: label below; horizontal: label at the left.
// show() moves it from the synth unless a finger is on it.
class ParamFader(context: Context, vertical: Boolean, colour: Int, labelDp: Int = 92) : LinearLayout(context) {
    val fader = Fader(context)
    val label = TextView(context)
    var hi = 127
    var def = 0
    var name = ""
    var current = 0
        private set
    var onChange: ((Int) -> Unit)? = null
    var formatter: (Int) -> String = { "$it" }
    private var param: ParamDef? = null

    init {
        orientation = if (vertical) VERTICAL else HORIZONTAL
        gravity = Gravity.CENTER_HORIZONTAL
        fader.vertical = vertical
        fader.stripDp = if (vertical) 16 else 14
        fader.accentColor = colour
        label.textSize = if (vertical) 11f else 12f
        label.typeface = FONT
        label.setTextColor(TEXT_DIM)
        label.maxLines = 1
        label.ellipsize = TextUtils.TruncateAt.END
        if (vertical) {
            label.gravity = Gravity.CENTER
            addView(fader, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
            addView(label, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        } else {
            gravity = Gravity.CENTER_VERTICAL
            addView(label, LayoutParams(context.dp(labelDp), LayoutParams.WRAP_CONTENT))
            addView(fader, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        }
        fader.onValueChanged = { f ->
            val v = (f * hi).roundToInt().coerceIn(0, hi)
            if (v != current) {
                current = v
                onChange?.invoke(v)
            }
        }
    }

    // A label under a narrow vertical fader: the whole name on one line, its type shrunk to fit (8 .. 12 sp).
    fun fitLabel() {
        label.ellipsize = null
        label.setAutoSizeTextTypeUniformWithConfiguration(8, 12, 1, TypedValue.COMPLEX_UNIT_SP)
        label.setPadding(0, context.dp(2), 0, 0)
        label.layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, context.dp(18))   // (autosize needs a fixed size)
    }

    fun setup(name: String, short: String, hi: Int, def: Int, bipolar: Boolean) {
        this.name = name
        this.hi = hi
        this.def = def
        label.text = short
        fader.bipolar = bipolar
        fader.defaultValue = fraction(def)
    }

    // A parameter of the core: its range, its name, its default; changes go to the core.
    fun bind(p: ParamDef, short: String = p.short) {
        param = p
        setup(p.name, short, p.hi, Params.defaultOf(p), p.bipolar)
        formatter = { v -> Synth.shown(p, v) }
        onChange = { v -> TexturaBridge.param(p.id, v) }
    }

    fun show(v: Int) {
        param?.let { fader.defaultValue = fraction(Params.defaultOf(it)) }   // (the defaults come after the start)
        if (fader.touching) return
        if (v == current && fader.value == fraction(v)) return
        current = v
        fader.value = fraction(v)
    }

    private fun fraction(v: Int) = if (hi == 0) 0f else v.toFloat() / hi
}

// A row of steps (HOW MANY: 1 2 4 10 19 32; HOW ACTIVE: 1 .. 9): tap or slide a finger along it; lit up to the value.
class StepRow(context: Context, private val labels: List<String>, private var colour: Int) : View(context) {
    var value = 0
        set(v) {
            if (field != v) {
                field = v
                invalidate()
            }
        }
    var onChoose: ((Int) -> Unit)? = null
    var title = ""
    private val density = resources.displayMetrics.density
    private val box = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = FONT_BOLD
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, resources.displayMetrics)
    }

    fun setColour(c: Int) {
        colour = c
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), resolveSize((24 * density).toInt(), heightMeasureSpec))
    }

    override fun onDraw(canvas: Canvas) {
        val n = labels.size
        val gap = 2 * density
        val w = (width - gap * (n - 1)) / n
        for (i in 0 until n) {
            val x = i * (w + gap)
            box.color = when {
                i <= value -> colour
                else -> CONTROL
            }
            canvas.drawRoundRect(x, 0f, x + w, height.toFloat(), 3 * density, 3 * density, box)
            txt.color = if (i <= value) onFill(colour) else TEXT_DIM
            canvas.drawText(labels[i], x + w / 2, height / 2 - (txt.descent() + txt.ascent()) / 2, txt)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        val n = labels.size
        val i = (e.x / width * n).toInt().coerceIn(0, n - 1)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                if (i != value) {
                    value = i
                    onChoose?.invoke(i)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
                if (e.actionMasked == MotionEvent.ACTION_UP) performClick()
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}

// A thin level bar (0 .. 1).
class Meter(context: Context, private var colour: Int) : View(context) {
    var level = 0f
        set(v) {
            val c = v.coerceIn(0f, 1f)
            if (c != field) {
                field = c
                invalidate()
            }
        }
    private val paint = Paint()

    override fun onDraw(canvas: Canvas) {
        paint.color = CONTROL
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.color = colour
        canvas.drawRect(0f, 0f, width * level, height.toFloat(), paint)
    }
}

// A titled panel.
fun Context.panel(title: String, colour: Int = TEXT): LinearLayout =
    LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(PANEL, dp(6).toFloat())
        setPadding(dp(12), dp(8), dp(12), dp(10))
        addView(text(title, 13f, colour, bold = true).apply { setPadding(0, 0, 0, dp(6)) })
    }

// A labelled choice for one parameter of the core (horizontal: the label at the left).
class ParamChoice(context: Context, val p: ParamDef, short: String = p.short, labelDp: Int = 92) : LinearLayout(context) {
    val button = ChoiceButton(context, 13f)

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        addView(context.text(short, 12f, TEXT_DIM), LayoutParams(context.dp(labelDp), LayoutParams.WRAP_CONTENT))
        addView(button, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        button.choices = p.names
        button.onChoose = { v -> TexturaBridge.param(p.id, v) }
    }

    fun show(v: Int) {
        if (v != button.index) button.show(v)
    }
}

// One row for any parameter: a choice or a fader. show() follows the synth.
class ParamRow(context: Context, val p: ParamDef, colour: Int, short: String = p.short, labelDp: Int = 92) :
    LinearLayout(context) {
    private val choice: ParamChoice? = if (p.choice) ParamChoice(context, p, short, labelDp) else null
    private val fader: ParamFader? = if (p.choice) null else ParamFader(context, false, colour, labelDp)

    init {
        orientation = VERTICAL
        choice?.let { addView(it) }
        fader?.let {
            it.bind(p, short)
            addView(it)
        }
        setPadding(0, context.dp(2), 0, context.dp(2))
    }

    fun show() {
        val v = Synth.values.getOrElse(p.index) { 0 }
        choice?.show(v)
        fader?.show(v)
    }
}

fun View.weight(w: Float, vertical: Boolean = false, marginDp: Int = 0): View {
    val m = context.dp(marginDp)
    layoutParams = if (vertical) {
        LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, w).apply { setMargins(m, m, m, m) }
    } else {
        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, w).apply { setMargins(m, m, m, m) }
    }
    return this
}

// One switch per lane in use, numbered and coloured like the lanes: lit, the lane goes through the effect; dark, it
// passes it by. Rows of eight. Tap one to switch it.
class LaneSwitches(context: Context, private val colourOf: (Int) -> Int = ::laneColour) : View(context) {
    var count = 0
        set(v) {
            if (field != v) {
                field = v
                requestLayout()
                invalidate()
            }
        }
    var on = BooleanArray(16) { true }
        private set
    var onToggle: ((Int) -> Unit)? = null
    private val density = resources.displayMetrics.density
    private val box = Paint(Paint.ANTI_ALIAS_FLAG)
    private val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * resources.displayMetrics.density
    }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = FONT_BOLD
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 11f, resources.displayMetrics)
    }
    private val rowH get() = 26 * density
    private val gap get() = 3 * density

    fun set(k: Int, v: Boolean) {
        if (on[k] != v) {
            on[k] = v
            invalidate()
        }
    }

    private fun rows() = if (count <= 8) 1 else 2

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val h = if (count == 0) 0 else (rows() * rowH + (rows() - 1) * gap).toInt()
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), resolveSize(h, heightMeasureSpec))
    }

    private fun cellW() = (width - gap * 7) / 8

    override fun onDraw(canvas: Canvas) {
        val w = cellW()
        for (k in 0 until count) {
            val x = (k % 8) * (w + gap)
            val y = (k / 8) * (rowH + gap)
            val c = colourOf(k)
            val r = 3 * density
            if (on[k]) {
                box.color = c
                canvas.drawRoundRect(x, y, x + w, y + rowH, r, r, box)
            } else {
                box.color = CONTROL
                canvas.drawRoundRect(x, y, x + w, y + rowH, r, r, box)
                edge.color = c
                val h = edge.strokeWidth / 2
                canvas.drawRoundRect(x + h, y + h, x + w - h, y + rowH - h, r, r, edge)
            }
            txt.color = if (on[k]) onFill(c) else TEXT_DIM
            canvas.drawText("${k + 1}", x + w / 2, y + rowH / 2 - (txt.descent() + txt.ascent()) / 2, txt)
        }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.actionMasked == MotionEvent.ACTION_UP) {
            val w = cellW()
            val col = (e.x / (w + gap)).toInt()
            val row = (e.y / (rowH + gap)).toInt()
            val k = row * 8 + col
            if (col in 0..7 && row >= 0 && k < count) {
                set(k, !on[k])
                onToggle?.invoke(k)
            }
            performClick()
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }
}
