package com.hieloeterno.turnos

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.view.ViewTreeObserver
import android.view.animation.DecelerateInterpolator

/**
 * Hace crecer una gráfica la primera vez que se ve en pantalla (y cada vez que cambian sus datos).
 * La gráfica llama a [onProgress] mientras crece; [progress] va de 0 a 1.
 */
class Grow(private val v: View) {
    var progress = 1f
        private set
    private var pending = false
    private var anim: ValueAnimator? = null
    private val scrollL = ViewTreeObserver.OnScrollChangedListener { check() }

    /** Pide que la gráfica vuelva a crecer cuando se vea. */
    fun restart() {
        anim?.cancel()
        if (!Theme.animationsOn(v.context)) { progress = 1f; pending = false; v.invalidate(); return }
        progress = 0f
        pending = true
        v.invalidate()
        check()
    }

    /** Revisa si la gráfica ya se ve en pantalla para arrancar. */
    fun check() {
        if (!pending || v.width == 0) return
        val r = Rect()
        if (v.getGlobalVisibleRect(r) && r.height() > v.height * 0.3f) {
            pending = false
            anim = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 750
                interpolator = DecelerateInterpolator(1.6f)
                addUpdateListener { progress = it.animatedValue as Float; v.invalidate() }
                start()
            }
        }
    }

    fun attach() { v.viewTreeObserver.addOnScrollChangedListener(scrollL) }
    fun detach() {
        try { v.viewTreeObserver.removeOnScrollChangedListener(scrollL) } catch (_: Exception) {}
        anim?.cancel()
        if (pending) { pending = false; progress = 1f }
    }
}

/**
 * Gráfica de barras sencilla: cada barra con su número encima y su etiqueta debajo.
 * Puede tener una raya de referencia (por ejemplo "Límite 15 min" o "Meta 90 %").
 */
class BarChart(ctx: Context) : View(ctx) {
    private var labels: List<String> = emptyList()
    private var values: List<Float> = emptyList()
    private var colors: List<Int> = emptyList()
    private var texts: List<String> = emptyList()
    private var ref: Float? = null
    private var refLabel = ""
    private var maxV = 1f
    var heightDp = 200
    /** El número va dentro de la barra (gráficas de %), para no chocar con la raya de la meta. */
    private var inside = false
    var onPick: ((Int) -> Unit)? = null
    var selected = -1

    private val d = resources.displayMetrics.density
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grid = Paint().apply { color = Col.LINE; strokeWidth = 1f * d }
    private val refP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2f * d
        pathEffect = DashPathEffect(floatArrayOf(8 * d, 6 * d), 0f)
    }
    private val lab = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Col.MUTE; typeface = Type.get(ctx, MED); textSize = 13 * d; textAlign = Paint.Align.CENTER }
    private val num = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Col.INK; textSize = 13 * d; typeface = Type.get(ctx, SEMI); textAlign = Paint.Align.CENTER }
    private val refT = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13 * d; typeface = Type.get(ctx, SEMI) }
    private val grow = Grow(this)

    override fun onAttachedToWindow() { super.onAttachedToWindow(); grow.attach(); grow.check() }
    override fun onDetachedFromWindow() { grow.detach(); super.onDetachedFromWindow() }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); grow.check() }

    fun setData(
        labels: List<String>, values: List<Float>, colors: List<Int>, texts: List<String>,
        ref: Float? = null, refLabel: String = "", refColor: Int = Col.BAD, minMax: Float = 1f, inside: Boolean = false
    ) {
        this.inside = inside
        // Solo vuelve a crecer si cambiaron los datos (no al tocar una barra).
        val changed = this.labels != labels || this.values != values
        this.labels = labels; this.values = values; this.colors = colors; this.texts = texts
        this.ref = ref; this.refLabel = refLabel
        refP.color = refColor; refT.color = refColor
        maxV = maxOf(minMax, values.maxOrNull() ?: 0f, ref ?: 0f) * (if (inside) 1f else 1.06f)
        requestLayout(); invalidate()
        if (changed) grow.restart()
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (heightDp * d).toInt())

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (onPick == null || labels.isEmpty()) return false
        if (e.action == MotionEvent.ACTION_UP) {
            val i = ((e.x - 6 * d) / ((width - 12 * d) / labels.size)).toInt().coerceIn(0, labels.size - 1)
            onPick?.invoke(i); performClick()
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick(); return true }

    override fun onDraw(c: Canvas) {
        if (labels.isEmpty()) return
        val left = 6 * d; val right = width - 6 * d
        val top = (if (refLabel.isNotEmpty()) 30 else 22) * d
        val twoLine = labels.any { it.contains('\n') }
        val bottom = height - (if (twoLine) 34 else 20) * d
        val slot = (right - left) / labels.size
        val g = grow.progress
        val y = { v: Float -> bottom - (bottom - top) * (v / maxV) * g }
        for (i in 1..2) c.drawLine(left, bottom - (bottom - top) * i / 3, right, bottom - (bottom - top) * i / 3, grid)
        c.drawLine(left, bottom, right, bottom, grid)
        val every = if (slot < 21 * d) 2 else 1
        num.textSize = (if (slot < 30 * d) 12 else 14) * d
        for (i in labels.indices) {
            val x0 = left + slot * i + slot * 0.13f
            val x1 = left + slot * (i + 1) - slot * 0.13f
            val v = values.getOrElse(i) { 0f }
            bar.color = colors.getOrElse(i) { Col.BAD }
            bar.alpha = if (selected < 0 || selected == i) 255 else 90
            if (v > 0f) c.drawRoundRect(RectF(x0, y(v), x1, bottom), 6 * d, 6 * d, bar)
            if (i % every == 0) labels[i].split('\n').forEachIndexed { k, s -> c.drawText(s, (x0 + x1) / 2, bottom + (16 + 14 * k) * d, lab) }
        }
        // La raya de referencia, con su nombre arriba para que no tape ningún número
        ref?.let { r ->
            val yr = bottom - (bottom - top) * (r / maxV)
            c.drawPath(Path().apply { moveTo(left, yr); lineTo(right, yr) }, refP)
            refT.textAlign = Paint.Align.RIGHT
            c.drawText(refLabel, right, 13 * d, refT)
            val w = refT.measureText(refLabel)
            c.drawPath(Path().apply { moveTo(right - w - 30 * d, 8.5f * d); lineTo(right - w - 6 * d, 8.5f * d) }, refP)
        }
        for (i in labels.indices) {
            val v = values.getOrElse(i) { 0f }
            val t = texts.getOrElse(i) { "" }
            if (v <= 0f || t.isEmpty()) continue
            num.alpha = 255
            num.color = if (inside) (if (colors.getOrElse(i) { 0 } == Col.WARN_FILL || Theme.dark && colors.getOrElse(i) { 0 } == Col.OK_FILL) Col.DARK_INK else android.graphics.Color.WHITE) else Col.INK
            num.alpha = (255 * g * g).toInt()
            // Si no cabe a lo ancho ("100"), se achica
            val base = num.textSize; val tw = num.measureText(t)
            if (inside && tw > slot * 0.70f) num.textSize = base * slot * 0.70f / tw
            // Dentro va cerca de la base: así la raya de la meta nunca lo cruza
            c.drawText(t, left + slot * (i + 0.5f), if (inside) bottom - 9 * d else y(v) - 6 * d, num)
            num.textSize = base
        }
    }
}

/** Línea del nivel de servicio a lo largo del día, con la raya de la meta. */
class LevelLine(ctx: Context) : View(ctx) {
    private var labels: List<String> = emptyList()
    private var values: List<Float> = emptyList()
    private var goal = 90f
    private val d = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Col.ACC_TEXT; style = Paint.Style.STROKE; strokeWidth = 3.5f * d; strokeJoin = Paint.Join.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grid = Paint().apply { color = Col.LINE; strokeWidth = 1f * d }
    private val goalP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Col.OK; style = Paint.Style.STROKE; strokeWidth = 2f * d
        pathEffect = DashPathEffect(floatArrayOf(8 * d, 6 * d), 0f)
    }
    private val lab = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Col.MUTE; typeface = Type.get(ctx, MED); textSize = 13 * d; textAlign = Paint.Align.CENTER }
    private val axis = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Col.MUTE; typeface = Type.get(ctx, MED); textSize = 12 * d; textAlign = Paint.Align.LEFT }
    private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14 * d; typeface = Type.get(ctx, SEMI) }
    private var lo = 50f
    private val grow = Grow(this)

    override fun onAttachedToWindow() { super.onAttachedToWindow(); grow.attach(); grow.check() }
    override fun onDetachedFromWindow() { grow.detach(); super.onDetachedFromWindow() }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { super.onSizeChanged(w, h, ow, oh); grow.check() }

    fun setData(labels: List<String>, values: List<Float>, goal: Int) {
        val changed = this.labels != labels || this.values != values
        this.labels = labels; this.values = values; this.goal = goal.toFloat()
        lo = (minOf(values.minOrNull() ?: 80f, this.goal) - 10f).coerceIn(0f, 80f)
        lo = (lo / 10).toInt() * 10f
        invalidate()
        if (changed) grow.restart()
    }

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (200 * d).toInt())

    override fun onDraw(c: Canvas) {
        if (values.isEmpty()) return
        val left = 34 * d; val right = width - 46 * d
        val top = 14 * d; val bottom = height - 22 * d
        val y = { v: Float -> bottom - (bottom - top) * ((v - lo) / (100f - lo)) }
        for (v in listOf(lo, (lo + 100) / 2, 100f)) {
            c.drawLine(left, y(v), right, y(v), grid)
            c.drawText("${v.toInt()}%", 2 * d, y(v) + 4 * d, axis)
        }
        val yg = y(goal)
        c.drawPath(Path().apply { moveTo(left, yg); lineTo(right, yg) }, goalP)
        big.color = Col.OK; big.textAlign = Paint.Align.LEFT
        c.drawText("Meta ${goal.toInt()}%", left + 4 * d, yg - 6 * d, big.apply { textSize = 12 * d })
        val n = values.size
        val step = if (n > 1) (right - left) / (n - 1) else 0f
        val path = Path()
        values.forEachIndexed { i, v ->
            val x = if (n > 1) left + step * i else (left + right) / 2
            if (i == 0) path.moveTo(x, y(v)) else path.lineTo(x, y(v))
        }
        val g = grow.progress
        if (g >= 1f) {
            c.drawPath(path, line)
        } else {
            // La línea se va dibujando de izquierda a derecha.
            val pm = PathMeasure(path, false)
            val part = Path()
            pm.getSegment(0f, pm.length * g, part, true)
            c.drawPath(part, line)
        }
        val every = if (n > 9) 2 else 1
        values.forEachIndexed { i, v ->
            val x = if (n > 1) left + step * i else (left + right) / 2
            val reach = if (n > 1) i.toFloat() / (n - 1) else 0f
            if (reach <= g + 1e-4f) {
                dot.color = levelFill(v.toDouble())
                c.drawCircle(x, y(v), 6 * d, dot)
            }
            if (i % every == 0 || i == n - 1) c.drawText(labels[i], x, bottom + 16 * d, lab)
        }
        val last = values.last()
        val xl = if (n > 1) right else (left + right) / 2
        if (g >= 1f) {
            big.textSize = 14 * d; big.color = levelColor(last.toDouble()); big.textAlign = Paint.Align.LEFT
            c.drawText("${Math.round(last)}%", xl + 8 * d, y(last) + 5 * d, big)
        }
    }
}
