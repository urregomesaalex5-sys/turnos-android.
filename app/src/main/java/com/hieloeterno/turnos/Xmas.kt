package com.hieloeterno.turnos

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.drawable.GradientDrawable
import android.provider.Settings
import android.view.View
import java.util.Calendar
import kotlin.math.sin
import kotlin.random.Random

/**
 * Tema navideño: se activa solo del 1 de diciembre al 6 de enero,
 * y se puede apagar o prender a mano.
 */
object Theme {
    private const val KEY = "navidad" // "auto", "on", "off"
    var xmas = false
        private set

    val GREEN = Color.parseColor("#1E6B43")
    val GREEN_SOFT = Color.parseColor("#E4F2E9")
    val GOLD = Color.parseColor("#D9A21B")
    val SNOW_BG = Color.parseColor("#FBF8F3")

    fun load(ctx: Context) {
        val mode = ctx.getSharedPreferences("turnos", Context.MODE_PRIVATE).getString(KEY, "auto")
        xmas = when (mode) {
            "on" -> true
            "off" -> false
            else -> season()
        }
    }

    fun toggle(ctx: Context) {
        val next = if (xmas) "off" else "on"
        ctx.getSharedPreferences("turnos", Context.MODE_PRIVATE).edit().putString(KEY, next).apply()
        load(ctx)
    }

    private fun season(): Boolean {
        val c = Calendar.getInstance()
        val m = c.get(Calendar.MONTH)
        val d = c.get(Calendar.DAY_OF_MONTH)
        return m == Calendar.DECEMBER || (m == Calendar.JANUARY && d <= 6)
    }

    /** Respeta "quitar animaciones" de Android. */
    fun animationsOn(ctx: Context): Boolean = try {
        Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    } catch (e: Exception) { true }

    /** Burbuja como bola de árbol: rojo con brillo y borde dorado. */
    fun ornament(ctx: Context, color: Int = Col.RED): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        gradientType = GradientDrawable.RADIAL_GRADIENT
        gradientRadius = ctx.dp(42).toFloat()
        setGradientCenter(0.35f, 0.3f)
        colors = intArrayOf(lighten(color), color, darken(color))
        setStroke(ctx.dp(3), GOLD)
    }

    private fun lighten(c: Int) = Color.rgb(
        (Color.red(c) + (255 - Color.red(c)) * 0.45).toInt(),
        (Color.green(c) + (255 - Color.green(c)) * 0.45).toInt(),
        (Color.blue(c) + (255 - Color.blue(c)) * 0.45).toInt()
    )
    private fun darken(c: Int) = Color.rgb((Color.red(c) * 0.6).toInt(), (Color.green(c) * 0.6).toInt(), (Color.blue(c) * 0.6).toInt())
}

/** Nieve que cae despacio (va encima del encabezado rojo; no recibe toques). */
class SnowView(ctx: Context) : View(ctx) {
    private val n = 34
    private val x = FloatArray(n); private val y = FloatArray(n)
    private val r = FloatArray(n); private val sp = FloatArray(n); private val ph = FloatArray(n)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val d = resources.displayMetrics.density
    private var last = 0L
    private val animate = Theme.animationsOn(ctx)

    init { isClickable = false; isFocusable = false }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        for (i in 0 until n) {
            x[i] = Random.nextFloat() * w; y[i] = Random.nextFloat() * h
            r[i] = (1.2f + Random.nextFloat() * 2.6f) * d
            sp[i] = (10f + Random.nextFloat() * 22f) * d
            ph[i] = Random.nextFloat() * 6.28f
        }
    }

    override fun onDraw(c: Canvas) {
        val now = System.nanoTime()
        val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.1f)
        last = now
        val t = now / 1e9f
        for (i in 0 until n) {
            if (animate) {
                y[i] += sp[i] * dt
                if (y[i] > height + r[i]) { y[i] = -r[i]; x[i] = Random.nextFloat() * width }
            }
            p.alpha = (110 + 100 * (r[i] / (3.8f * d))).toInt().coerceAtMost(230)
            c.drawCircle(x[i] + sin(t * 0.8f + ph[i]) * 6 * d, y[i], r[i], p)
        }
        if (animate && isShown) postInvalidateDelayed(40)
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        last = 0L
        if (visibility == VISIBLE) invalidate()
    }
}

/** Guirnalda de luces de colores que titilan suavemente. */
class Garland(ctx: Context) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val wire = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2F4A36"); style = Paint.Style.STROKE; strokeWidth = 2f * d
    }
    private val bulb = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cap = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#6B6B6B") }
    private val colors = intArrayOf(
        Color.parseColor("#E53935"), Color.parseColor("#FDD835"),
        Color.parseColor("#43A047"), Color.parseColor("#1E88E5"), Color.parseColor("#FB8C00")
    )
    private var phase = 0
    private val animate = Theme.animationsOn(ctx)

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (30 * d).toInt())

    override fun onDraw(c: Canvas) {
        val spacing = 34 * d
        val count = (width / spacing).toInt() + 1
        val top = 6 * d
        val sag = 7 * d
        val path = Path().apply {
            moveTo(0f, top)
            for (i in 0 until count) {
                val x0 = i * spacing
                quadTo(x0 + spacing / 2, top + sag * 2, x0 + spacing, top)
            }
        }
        c.drawPath(path, wire)
        for (i in 0 until count) {
            val cx = i * spacing + spacing / 2
            val cy = top + sag + 6 * d
            val col = colors[i % colors.size]
            val on = !animate || (i + phase) % 3 != 0
            if (on) {
                glow.color = col; glow.alpha = 70
                c.drawCircle(cx, cy, 8 * d, glow)
            }
            bulb.color = col; bulb.alpha = if (on) 255 else 110
            c.drawRoundRect(cx - 3.5f * d, cy - 4 * d, cx + 3.5f * d, cy + 6 * d, 4 * d, 4 * d, bulb)
            c.drawRect(cx - 2.5f * d, cy - 7 * d, cx + 2.5f * d, cy - 3.5f * d, cap)
        }
        if (animate && isShown) {
            phase = (phase + 1) % 3
            postInvalidateDelayed(800)
        }
    }
}
