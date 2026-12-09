package com.hieloeterno.turnos

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View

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
    var heightDp = 220
    var onPick: ((Int) -> Unit)? = null
    var selected = -1

    private val d = resources.displayMetrics.density
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grid = Paint().apply { color = Col.LINE; strokeWidth = 1f * d }
    private val refP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2f * d
        pathEffect = DashPathEffect(floatArrayOf(8 * d, 6 * d), 0f)
    }
    private val lab = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Col.MUTE; textSize = 12 * d; textAlign = Paint.Align.CENTER }
    private val num = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Col.INK; textSize = 13 * d; isFakeBoldText = true; textAlign = Paint.Align.CENTER }
    private val refT = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12 * d; isFakeBoldText = true }

    fun setData(
        labels: List<String>, values: List<Float>, colors: List<Int>, texts: List<String>,
        ref: Float? = null, refLabel: String = "", refColor: Int = Col.RED, minMax: Float = 1f
    ) {
        this.labels = labels; this.values = values; this.colors = colors; this.texts = texts
        this.ref = ref; this.refLabel = refLabel
        refP.color = refColor; refT.color = refColor
        maxV = maxOf(minMax, values.maxOrNull() ?: 0f, ref ?: 0f) * 1.15f
        requestLayout(); invalidate()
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
        val top = 22 * d
        val twoLine = labels.any { it.contains('\n') }
        val bottom = height - (if (twoLine) 34 else 20) * d
        val slot = (right - left) / labels.size
        val y = { v: Float -> bottom - (bottom - top) * (v / maxV) }
        for (i in 1..3) c.drawLine(left, bottom - (bottom - top) * i / 3, right, bottom - (bottom - top) * i / 3, grid)
        c.drawLine(left, bottom, right, bottom, grid)
        val every = if (slot < 26 * d) 2 else 1
        num.textSize = (if (slot < 30 * d) 11 else 13) * d
        for (i in labels.indices) {
            val x0 = left + slot * i + slot * 0.14f
            val x1 = left + slot * (i + 1) - slot * 0.14f
            val v = values.getOrElse(i) { 0f }
            bar.color = colors.getOrElse(i) { Col.RED }
            bar.alpha = if (selected < 0 || selected == i) 255 else 90
            if (v > 0f) {
                val yt = y(v)
                c.drawRoundRect(RectF(x0, yt, x1, bottom), 5 * d, 5 * d, bar)
                val t = texts.getOrElse(i) { "" }
                if (t.isNotEmpty() && (i % every == 0 || slot >= 22 * d)) c.drawText(t, (x0 + x1) / 2, yt - 6 * d, num)
            }
            if (i % every == 0) {
                val parts = labels[i].split('\n')
                parts.forEachIndexed { k, s -> c.drawText(s, (x0 + x1) / 2, bottom + (15 + 14 * k) * d, lab) }
            }
        }
        ref?.let { r ->
            val yr = y(r)
            c.drawPath(Path().apply { moveTo(left, yr); lineTo(right, yr) }, refP)
            refT.textAlign = Paint.Align.RIGHT
            c.drawText(refLabel, right - 2 * d, yr - 5 * d, refT)
        }
    }
}

/** Línea del nivel de servicio a lo largo del día, con la raya de la meta. */
class LevelLine(ctx: Context) : View(ctx) {
    private var labels: List<String> = emptyList()
    private var values: List<Float> = emptyList()
    private var goal = 90f
    private val d = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Col.INK; style = Paint.Style.STROKE; strokeWidth = 3f * d; strokeJoin = Paint.Join.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grid = Paint().apply { color = Col.LINE; strokeWidth = 1f * d }
    private val goalP = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Col.OK; style = Paint.Style.STROKE; strokeWidth = 2f * d
        pathEffect = DashPathEffect(floatArrayOf(8 * d, 6 * d), 0f)
    }
    private val lab = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Col.MUTE; textSize = 12 * d; textAlign = Paint.Align.CENTER }
    private val axis = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Col.MUTE; textSize = 11 * d; textAlign = Paint.Align.LEFT }
    private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 14 * d; isFakeBoldText = true }
    private var lo = 50f

    fun setData(labels: List<String>, values: List<Float>, goal: Int) {
        this.labels = labels; this.values = values; this.goal = goal.toFloat()
        lo = (minOf(values.minOrNull() ?: 80f, this.goal) - 10f).coerceIn(0f, 80f)
        lo = (lo / 10).toInt() * 10f
        invalidate()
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
        c.drawPath(path, line)
        val every = if (n > 9) 2 else 1
        values.forEachIndexed { i, v ->
            val x = if (n > 1) left + step * i else (left + right) / 2
            dot.color = levelColor(v.toDouble())
            c.drawCircle(x, y(v), 6 * d, dot)
            if (i % every == 0 || i == n - 1) c.drawText(labels[i], x, bottom + 16 * d, lab)
        }
        val last = values.last()
        val xl = if (n > 1) right else (left + right) / 2
        big.textSize = 14 * d; big.color = levelColor(last.toDouble()); big.textAlign = Paint.Align.LEFT
        c.drawText("${Math.round(last)}%", xl + 8 * d, y(last) + 5 * d, big)
    }
}
