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
    val BG = Color.parseColor("#15131E")
    val CARD = Color.parseColor("#221F31")
    val LINE = Color.parseColor("#38334F")
    val TEXT = Color.parseColor("#F5F3FA")
    val MUTED = Color.parseColor("#A7A1BC")
    val SOFT = Color.parseColor("#D2CDE3")
    val LIME = Color.parseColor("#C6F24E")
    val LIME_DARK = Color.parseColor("#262D14")
    val PINK = Color.parseColor("#FF8FC7")
    val PINK_DARK = Color.parseColor("#3A1F31")
    val LILAC = Color.parseColor("#A99BFF")
    val BLUE = Color.parseColor("#7AA7FF")
    val BLUE_DARK = Color.parseColor("#1B2140")
    val ORANGE = Color.parseColor("#FFB899")
    val ORANGE_DARK = Color.parseColor("#3A2418")
    val TRACK = Color.parseColor("#2C283D")

    /** Kişi rengi: Abdullah yeşil, Cemre pembe. */
    fun of(id: String): Int = if (id == "cemre") PINK else LIME
    fun darkOf(id: String): Int = if (id == "cemre") PINK_DARK else LIME_DARK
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
        bouncy(b)
        return b
    }

    /** Dokununca hafifçe küçülüp geri esneyen his. */
    fun bouncy(v: View) {
        v.setOnTouchListener { view, ev ->
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> view.animate().scaleX(0.95f).scaleY(0.95f).setDuration(90).start()
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL ->
                    view.animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(android.view.animation.OvershootInterpolator(3f)).start()
            }
            false
        }
    }

    /** Aşağıdan yukarı yumuşak giriş. */
    fun popIn(v: View, delay: Long) {
        v.alpha = 0f
        v.translationY = dp(18).toFloat()
        v.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(380)
            .setInterpolator(android.view.animation.DecelerateInterpolator(2f)).start()
    }

    /** Küçükten büyüyerek, zıplayarak giriş. */
    fun bounceIn(v: View, delay: Long = 0) {
        v.alpha = 0f
        v.scaleX = 0.6f
        v.scaleY = 0.6f
        v.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(delay).setDuration(420)
            .setInterpolator(android.view.animation.OvershootInterpolator(2.2f)).start()
    }

    /** Sürekli hafif nefes alma (büyüyüp küçülme). */
    fun breathe(v: View, amount: Float = 1.04f, ms: Long = 1600) {
        val a = android.animation.ObjectAnimator.ofPropertyValuesHolder(
            v,
            android.animation.PropertyValuesHolder.ofFloat(View.SCALE_X, 1f, amount),
            android.animation.PropertyValuesHolder.ofFloat(View.SCALE_Y, 1f, amount)
        )
        a.duration = ms
        a.repeatCount = android.animation.ValueAnimator.INFINITE
        a.repeatMode = android.animation.ValueAnimator.REVERSE
        a.interpolator = android.view.animation.AccelerateDecelerateInterpolator()
        a.start()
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
    /** İki kişiyi temsil eden, halka üzerinde dönen noktalar. */
    var orbit: Boolean = false
    var colorA: Int = C.LIME
    var colorB: Int = C.PINK
    private var angle = 0f
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private var spin: android.animation.ValueAnimator? = null
    private val track = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val a = android.animation.ValueAnimator.ofFloat(0f, 360f)
        a.duration = 9000
        a.repeatCount = android.animation.ValueAnimator.INFINITE
        a.interpolator = android.view.animation.LinearInterpolator()
        a.addUpdateListener {
            angle = it.animatedValue as Float
            invalidate()
        }
        a.start()
        spin = a
    }

    override fun onDetachedFromWindow() {
        spin?.cancel()
        spin = null
        super.onDetachedFromWindow()
    }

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
        val cx = width / 2f
        val cy = height / 2f
        val r = (width - pad * 2) / 2f
        val d = resources.displayMetrics.density
        if (orbit) {
            drawDot(canvas, cx, cy, r, angle, colorA, d)
            drawDot(canvas, cx, cy, r, angle + 180f, colorB, d)
        } else {
            drawDot(canvas, cx, cy, r, -90f + 360f * progress.coerceIn(0f, 1f), colorA, d)
        }
    }

    private fun drawDot(canvas: Canvas, cx: Float, cy: Float, r: Float, deg: Float, color: Int, d: Float) {
        val rad = Math.toRadians(deg.toDouble())
        val x = cx + (r * Math.cos(rad)).toFloat()
        val y = cy + (r * Math.sin(rad)).toFloat()
        glow.color = color
        glow.alpha = 70
        canvas.drawCircle(x, y, 16f * d, glow)
        dot.color = color
        canvas.drawCircle(x, y, 9f * d, dot)
    }
}


/** Baş harfli yuvarlak avatar; çevrimiçiyse hafif nabız atar. */
class AvatarView(ctx: Context, private val letter: String, private val color: Int, private val online: Boolean) : View(ctx) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG)
    private var pulse = 0f
    private var anim: android.animation.ValueAnimator? = null

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (!online) return
        val a = android.animation.ValueAnimator.ofFloat(0f, 1f)
        a.duration = 1800
        a.repeatCount = android.animation.ValueAnimator.INFINITE
        a.addUpdateListener {
            pulse = it.animatedValue as Float
            invalidate()
        }
        a.start()
        anim = a
    }

    override fun onDetachedFromWindow() {
        anim?.cancel()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(width, height) / 2f * 0.72f
        if (online) {
            ring.color = color
            ring.alpha = ((1f - pulse) * 120).toInt()
            canvas.drawCircle(cx, cy, r + (minOf(width, height) / 2f - r) * pulse, ring)
        }
        fill.color = color
        canvas.drawCircle(cx, cy, r, fill)
        txt.color = C.BG
        txt.textSize = r * 0.95f
        txt.typeface = Typeface.create("sans-serif", Typeface.BOLD)
        txt.textAlign = Paint.Align.CENTER
        canvas.drawText(letter, cx, cy - (txt.descent() + txt.ascent()) / 2f, txt)
    }
}

/** Ekranın üstünde patlayan konfeti. */
class ConfettiView(ctx: Context) : View(ctx) {
    private class P(var x: Float, var y: Float, val vx: Float, var vy: Float, val color: Int, val size: Float, var rot: Float, val vr: Float)

    private val parts = mutableListOf<P>()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var t = 0f

    fun burst(onEnd: () -> Unit) {
        val d = resources.displayMetrics.density
        val colors = intArrayOf(C.LIME, C.PINK, C.LILAC, C.BLUE, C.ORANGE)
        val rnd = java.util.Random()
        post {
            val w = width.toFloat()
            val h = height.toFloat()
            parts.clear()
            for (i in 0 until 90) {
                val ang = Math.toRadians(-90.0 + (rnd.nextFloat() - 0.5) * 120.0)
                val sp = (9f + rnd.nextFloat() * 13f) * d
                parts.add(
                    P(
                        w / 2f + (rnd.nextFloat() - 0.5f) * w * 0.3f, h * 0.62f,
                        (Math.cos(ang) * sp).toFloat(), (Math.sin(ang) * sp).toFloat(),
                        colors[rnd.nextInt(colors.size)], (4f + rnd.nextFloat() * 5f) * d,
                        rnd.nextFloat() * 360f, (rnd.nextFloat() - 0.5f) * 20f
                    )
                )
            }
            val a = android.animation.ValueAnimator.ofFloat(0f, 1f)
            a.duration = 1900
            a.addUpdateListener {
                t = it.animatedValue as Float
                for (p in parts) {
                    p.x += p.vx
                    p.y += p.vy
                    p.vy += 0.55f * d
                    p.rot += p.vr
                }
                invalidate()
            }
            a.addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    onEnd()
                }
            })
            a.start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        paint.alpha = ((1f - t) * 255).toInt().coerceIn(0, 255)
        for (p in parts) {
            paint.color = p.color
            paint.alpha = ((1f - t * t) * 255).toInt().coerceIn(0, 255)
            canvas.save()
            canvas.rotate(p.rot, p.x, p.y)
            canvas.drawRoundRect(p.x - p.size, p.y - p.size / 2f, p.x + p.size, p.y + p.size / 2f, p.size / 3f, p.size / 3f, paint)
            canvas.restore()
        }
    }
}


/** Göz kırpan, anteni sallanan küçük robot yüzü. */
class RobotFace(ctx: Context) : View(ctx) {
    private val head = Paint(Paint.ANTI_ALIAS_FLAG)
    private val eye = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private var blink = 1f
    private var bob = 0f
    var talking = false
    private val anims = mutableListOf<android.animation.Animator>()

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val b = android.animation.ValueAnimator.ofFloat(1f, 1f, 1f, 1f, 1f, 1f, 0.1f, 1f)
        b.duration = 3200
        b.repeatCount = android.animation.ValueAnimator.INFINITE
        b.addUpdateListener { blink = it.animatedValue as Float; invalidate() }
        b.start()
        val o = android.animation.ValueAnimator.ofFloat(-1f, 1f)
        o.duration = 900
        o.repeatCount = android.animation.ValueAnimator.INFINITE
        o.repeatMode = android.animation.ValueAnimator.REVERSE
        o.addUpdateListener { bob = it.animatedValue as Float; invalidate() }
        o.start()
        anims.add(b)
        anims.add(o)
    }

    override fun onDetachedFromWindow() {
        anims.forEach { it.cancel() }
        anims.clear()
        super.onDetachedFromWindow()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        val d = resources.displayMetrics.density
        line.color = C.LILAC
        line.strokeWidth = 3f * d
        line.strokeCap = Paint.Cap.ROUND
        val ax = w / 2f + bob * 3f * d
        canvas.drawLine(w / 2f, h * 0.28f, ax, h * 0.1f, line)
        head.color = C.LILAC
        canvas.drawCircle(ax, h * 0.1f, 4.5f * d, head)
        val box = RectF(w * 0.12f, h * 0.26f, w * 0.88f, h * 0.92f)
        canvas.drawRoundRect(box, 14f * d, 14f * d, head)
        eye.color = C.BG
        val ey = h * 0.55f
        val er = w * 0.085f
        for (ex in floatArrayOf(w * 0.36f, w * 0.64f)) {
            canvas.save()
            canvas.scale(1f, blink.coerceIn(0.1f, 1f), ex, ey)
            canvas.drawCircle(ex, ey, er, eye)
            canvas.restore()
        }
        line.color = C.BG
        line.strokeWidth = 2.5f * d
        val mw = if (talking) w * 0.16f + bob * w * 0.04f else w * 0.14f
        canvas.drawLine(w / 2f - mw, h * 0.77f, w / 2f + mw, h * 0.77f, line)
    }
}
