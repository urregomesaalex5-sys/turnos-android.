package com.hieloeterno.turnos

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/**
 * Llegadas por hora (barras) y espera promedio de esa hora (línea con puntos),
 * con la raya del límite de 15 minutos.
 */
class HourChart(ctx: Context) : View(ctx) {
    private var counts = IntArray(24)
    private var waits = DoubleArray(24) { -1.0 }
    private var from = 7
    private var to = 19

    private val d = resources.displayMetrics.density
    private val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Col.RED_SOFT }
    private val barEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Col.RED; style = Paint.Style.STROKE; strokeWidth = 1.5f * d }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Col.INK; style = Paint.Style.STROKE; strokeWidth = 2.5f * d }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val limit = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Col.RED; style = Paint.Style.STROKE; strokeWidth = 1.5f * d
        pathEffect = DashPathEffect(floatArrayOf(6 * d, 5 * d), 0f)
    }
    private val grid = Paint().apply { color = Col.LINE; strokeWidth = 1f * d }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Col.MUTE; textSize = 11 * d }
    private val num = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Col.RED; textSize = 11 * d; isFakeBoldText = true; textAlign = Paint.Align.CENTER }

    fun setData(list: List<Turn>) {
        counts = IntArray(24)
        val sum = DoubleArray(24)
        val n = IntArray(24)
        val cal = java.util.Calendar.getInstance()
        for (t in list) {
            cal.timeInMillis = t.created
            val h = cal.get(java.util.Calendar.HOUR_OF_DAY)
            counts[h]++
            t.called?.let { sum[h] += (it - t.created) / 60_000.0; n[h]++ }
        }
        waits = DoubleArray(24) { if (n[it] > 0) sum[it] / n[it] else -1.0 }
        val used = (0 until 24).filter { counts[it] > 0 }
        from = (used.minOrNull() ?: 7).coerceAtMost(7)
        to = (used.maxOrNull() ?: 19).coerceAtLeast(from + 5)
        invalidate()
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), (230 * d).toInt())
    }

    override fun onDraw(c: Canvas) {
        val left = 30 * d; val right = width - 30 * d
        val top = 18 * d; val bottom = height - 22 * d
        val hours = to - from + 1
        val slot = (right - left) / hours
        val maxC = (counts.maxOrNull() ?: 0).coerceAtLeast(1)
        val maxW = maxOf(20.0, waits.maxOrNull() ?: 0.0)

        // Rejilla y ejes
        for (i in 0..4) {
            val y = bottom - (bottom - top) * i / 4
            c.drawLine(left, y, right, y, grid)
        }
        txt.textAlign = Paint.Align.RIGHT
        c.drawText("$maxC", left - 4 * d, top + 4 * d, txt)
        c.drawText("0", left - 4 * d, bottom, txt)
        txt.textAlign = Paint.Align.LEFT
        c.drawText("${maxW.toInt()}m", right + 3 * d, top + 4 * d, txt)

        // Barras de llegadas
        for (i in 0 until hours) {
            val h = from + i
            val x0 = left + slot * i + slot * 0.15f
            val x1 = left + slot * (i + 1) - slot * 0.15f
            if (counts[h] > 0) {
                val y = bottom - (bottom - top) * counts[h] / maxC
                val r = RectF(x0, y, x1, bottom)
                c.drawRoundRect(r, 3 * d, 3 * d, bar)
                c.drawRoundRect(r, 3 * d, 3 * d, barEdge)
                if (slot > 16 * d) c.drawText("${counts[h]}", (x0 + x1) / 2, y - 4 * d, num)
            }
            if (hours <= 14 || i % 2 == 0) {
                txt.textAlign = Paint.Align.CENTER
                c.drawText(hourLabel(h), (x0 + x1) / 2, bottom + 15 * d, txt)
            }
        }

        // Raya del límite de 15 minutos
        val yLim = (bottom - (bottom - top) * (15.0 / maxW)).toFloat()
        val p = Path().apply { moveTo(left, yLim); lineTo(right, yLim) }
        c.drawPath(p, limit)
        txt.textAlign = Paint.Align.LEFT
        txt.color = Col.RED
        c.drawText("15 min", left + 4 * d, yLim - 4 * d, txt)
        txt.color = Col.MUTE

        // Línea de espera promedio
        val path = Path()
        var started = false
        for (i in 0 until hours) {
            val w = waits[from + i]
            if (w < 0) continue
            val x = left + slot * (i + 0.5f)
            val y = (bottom - (bottom - top) * (w / maxW)).toFloat()
            if (!started) { path.moveTo(x, y); started = true } else path.lineTo(x, y)
        }
        c.drawPath(path, line)
        for (i in 0 until hours) {
            val w = waits[from + i]
            if (w < 0) continue
            val x = left + slot * (i + 0.5f)
            val y = (bottom - (bottom - top) * (w / maxW)).toFloat()
            dot.color = waitColor((w * 60_000).toLong())
            c.drawCircle(x, y, 5 * d, dot)
        }
    }

    private fun hourLabel(h: Int) = when {
        h == 0 -> "12a"
        h < 12 -> "${h}a"
        h == 12 -> "12m"
        else -> "${h - 12}p"
    }
}

/** Nivel de servicio por día (barras de colores como en el reporte). */
class DayTrendChart(ctx: Context) : View(ctx) {
    private var days: List<Pair<String, Double?>> = emptyList()
    private val d = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grid = Paint().apply { color = Col.LINE; strokeWidth = 1f * d }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Col.MUTE; textSize = 10 * d; textAlign = Paint.Align.CENTER }
    private val val_ = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Col.INK; textSize = 10 * d; isFakeBoldText = true; textAlign = Paint.Align.CENTER }
    var selected: String? = null
    var onPick: ((String) -> Unit)? = null

    fun setData(list: List<Pair<String, Double?>>) {
        days = list.takeLast(14)
        invalidate()
    }

    override fun onMeasure(w: Int, h: Int) {
        setMeasuredDimension(MeasureSpec.getSize(w), (150 * d).toInt())
    }

    override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
        if (e.action == android.view.MotionEvent.ACTION_UP && days.isNotEmpty()) {
            val slot = (width - 8 * d) / days.size
            val i = ((e.x - 4 * d) / slot).toInt().coerceIn(0, days.size - 1)
            onPick?.invoke(days[i].first)
            performClick()
        }
        return true
    }

    override fun performClick(): Boolean { super.performClick(); return true }

    override fun onDraw(c: Canvas) {
        if (days.isEmpty()) return
        val left = 4 * d; val right = width - 4 * d
        val top = 16 * d; val bottom = height - 20 * d
        val slot = (right - left) / days.size
        for (p in listOf(75.0, 90.0)) {
            val y = (bottom - (bottom - top) * p / 100).toFloat()
            c.drawLine(left, y, right, y, grid)
        }
        days.forEachIndexed { i, (date, pct) ->
            val x0 = left + slot * i + slot * 0.18f
            val x1 = left + slot * (i + 1) - slot * 0.18f
            if (pct != null) {
                fill.color = levelColor(pct)
                fill.alpha = if (selected == null || selected == date) 255 else 110
                val y = (bottom - (bottom - top) * (pct / 100)).toFloat()
                c.drawRoundRect(RectF(x0, y, x1, bottom), 3 * d, 3 * d, fill)
                if (slot > 22 * d) c.drawText("${pct.toInt()}", (x0 + x1) / 2, y - 3 * d, val_)
            }
            c.drawText(date.substring(8), (x0 + x1) / 2, bottom + 14 * d, txt)
        }
    }
}
