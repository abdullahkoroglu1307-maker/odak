package com.abdullah.odak

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView

object C {
    val BG = Color.parseColor("#0E1116")
    val CARD = Color.parseColor("#171B23")
    val LINE = Color.parseColor("#2E3543")
    val TEXT = Color.parseColor("#F2F4F7")
    val MUTED = Color.parseColor("#9AA3B2")
    val SOFT = Color.parseColor("#C3C9D4")
    val LIME = Color.parseColor("#C6F24E")
    val LIME_DARK = Color.parseColor("#1E2410")
    val BLUE = Color.parseColor("#7AA7FF")
    val BLUE_DARK = Color.parseColor("#152033")
    val ORANGE = Color.parseColor("#FFB899")
    val ORANGE_DARK = Color.parseColor("#3A2418")
    val TRACK = Color.parseColor("#252B36")
}

class Ui(private val ctx: Context) {
    fun dp(v: Int): Int = (v * ctx.resources.displayMetrics.density + 0.5f).toInt()

    fun shape(color: Int, radius: Int, strokeColor: Int = 0, strokeW: Int = 0): GradientDrawable {
        val g = GradientDrawable()
        g.setColor(color)
        g.cornerRadius = dp(radius).toFloat()
        if (strokeW > 0) g.setStroke(dp(strokeW), strokeColor)
        return g
    }

    fun col(pad: Int = 0): LinearLayout {
        val l = LinearLayout(ctx)
        l.orientation = LinearLayout.VERTICAL
        l.setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
        return l
    }

    fun row(): LinearLayout {
        val l = LinearLayout(ctx)
        l.orientation = LinearLayout.HORIZONTAL
        l.gravity = Gravity.CENTER_VERTICAL
        return l
    }

    fun card(color: Int = C.CARD, strokeColor: Int = 0, pad: Int = 14): LinearLayout {
        val l = col(pad)
        l.background = if (strokeColor != 0) shape(color, 16, strokeColor, 2) else shape(color, 16)
        return l
    }

    fun text(s: String, size: Int = 15, color: Int = C.TEXT, bold: Boolean = false): TextView {
        val t = TextView(ctx)
        t.text = s
        t.setTextColor(color)
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, size.toFloat())
        if (bold) t.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        t.setLineSpacing(0f, 1.15f)
        return t
    }

    fun title(s: String, size: Int = 26): TextView {
        val t = text(s, size, C.TEXT, true)
        t.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        return t
    }

    fun button(s: String, bg: Int = C.TEXT, fg: Int = C.BG, h: Int = 54, onClick: () -> Unit): Button {
        val b = Button(ctx)
        b.text = s
        b.isAllCaps = false
        b.setTextColor(fg)
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        b.typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        b.background = shape(bg, 16)
        b.stateListAnimator = null
        b.minHeight = dp(h)
        b.minimumHeight = dp(h)
        b.setOnClickListener { onClick() }
        return b
    }

    fun ghost(s: String, onClick: () -> Unit): Button {
        val b = button(s, C.CARD, C.TEXT, 48, onClick)
        b.background = shape(C.BG, 14, C.LINE, 1)
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        return b
    }

    fun link(s: String, color: Int = C.MUTED, onClick: () -> Unit): TextView {
        val t = text(s, 14, color)
        t.gravity = Gravity.CENTER
        t.setPadding(0, dp(12), 0, dp(12))
        t.setOnClickListener { onClick() }
        return t
    }

    fun input(hint: String, value: String = "", numeric: Boolean = false): EditText {
        val e = EditText(ctx)
        e.hint = hint
        e.setText(value)
        e.setTextColor(C.TEXT)
        e.setHintTextColor(Color.parseColor("#7D8696"))
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
        e.background = shape(C.BG, 10, C.LINE, 1)
        e.setPadding(dp(12), dp(10), dp(12), dp(10))
        e.minHeight = dp(46)
        e.backgroundTintList = ColorStateList.valueOf(C.LINE)
        if (numeric) e.inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
        return e
    }

    fun chip(s: String, bg: Int = C.TRACK, fg: Int = C.TEXT): TextView {
        val t = text(s, 13, fg)
        t.background = shape(bg, 8)
        t.setPadding(dp(10), dp(6), dp(10), dp(6))
        return t
    }

    fun space(h: Int): View {
        val v = View(ctx)
        v.layoutParams = LinearLayout.LayoutParams(1, dp(h))
        return v
    }

    fun bar(fraction: Float, color: Int = C.LIME): View {
        val outer = LinearLayout(ctx)
        outer.background = shape(C.TRACK, 99)
        val inner = View(ctx)
        inner.background = shape(color, 99)
        val f = fraction.coerceIn(0.02f, 1f)
        outer.weightSum = 1f
        outer.addView(inner, LinearLayout.LayoutParams(0, dp(10), f))
        outer.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(10))
        return outer
    }
}

/** Alt alta ekleme: üst boşluk dp olarak. */
fun LinearLayout.put(v: View, top: Int = 0, ui: Ui? = null, width: Int = ViewGroup.LayoutParams.MATCH_PARENT): View {
    val lp = LinearLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT)
    if (ui != null) lp.topMargin = ui.dp(top)
    addView(v, lp)
    return v
}

/** Yan yana ekleme, ağırlıklı. */
fun LinearLayout.side(v: View, weight: Float = 1f, left: Int = 0, ui: Ui? = null): View {
    val lp = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight)
    if (ui != null) lp.leftMargin = ui.dp(left)
    addView(v, lp)
    return v
}

/** Odak sayacının halkası. */
class RingView(ctx: Context) : View(ctx) {
    var progress: Float = 0f
        set(v) {
            field = v
            invalidate()
        }
    private val track = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()

    init {
        val w = 14f * ctx.resources.displayMetrics.density
        track.style = Paint.Style.STROKE
        track.strokeWidth = w
        track.color = Color.parseColor("#1F2530")
        arc.style = Paint.Style.STROKE
        arc.strokeWidth = w
        arc.strokeCap = Paint.Cap.ROUND
        arc.color = C.LIME
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val pad = track.strokeWidth / 2f + 2f
        box.set(pad, pad, width - pad, height - pad)
        canvas.drawArc(box, 0f, 360f, false, track)
        canvas.drawArc(box, -90f, 360f * progress.coerceIn(0f, 1f), false, arc)
    }
}
