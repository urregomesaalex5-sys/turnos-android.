package com.hieloeterno.turnos

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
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
    private const val KEY_DARK = "oscuro" // "auto" (según el celular), "on", "off"
    var xmas = false
        private set
    var dark = false
        private set

    val GOLD = Color.parseColor("#E8B94A")
    /** La burbuja se entera aquí cuando cambia la apariencia. */
    var onChange: (() -> Unit)? = null

    fun load(ctx: Context) {
        val sp = ctx.getSharedPreferences("turnos", Context.MODE_PRIVATE)
        xmas = when (sp.getString(KEY, "auto")) {
            "on" -> true
            "off" -> false
            else -> season()
        }
        dark = when (sp.getString(KEY_DARK, "auto")) {
            "on" -> true
            "off" -> false
            else -> (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }
    }

    /** "auto", "on" u "off". */
    fun darkMode(ctx: Context): String =
        ctx.getSharedPreferences("turnos", Context.MODE_PRIVATE).getString(KEY_DARK, "auto") ?: "auto"

    fun setDarkMode(ctx: Context, mode: String) {
        ctx.getSharedPreferences("turnos", Context.MODE_PRIVATE).edit().putString(KEY_DARK, mode).apply()
        load(ctx)
        onChange?.invoke()
    }

    /** Botón rápido de la luna: pasa de claro a oscuro y viceversa. */
    fun flipDark(ctx: Context) = setDarkMode(ctx, if (dark) "off" else "on")

    fun toggle(ctx: Context) {
        val next = if (xmas) "off" else "on"
        ctx.getSharedPreferences("turnos", Context.MODE_PRIVATE).edit().putString(KEY, next).apply()
        load(ctx)
        onChange?.invoke()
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
}

/** Nieve que cae despacio (va encima del encabezado rojo; no recibe toques). */
class SnowView(ctx: Context) : View(ctx) {
    private val n = 32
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
            p.alpha = (70 + 110 * (r[i] / (3.8f * d))).toInt().coerceAtMost(190)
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
        color = Color.parseColor("#1F5C38"); style = Paint.Style.STROKE; strokeWidth = 2f * d
    }
    private val bulb = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cap = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#6B6B6B") }
    private val colors = intArrayOf(
        Color.parseColor("#FFF6E0"), Color.parseColor("#FFE03A"),
        Color.parseColor("#5CE07A"), Color.parseColor("#5CC8FF"), Color.parseColor("#FFA63D")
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
                glow.color = col; glow.alpha = 110
                c.drawCircle(cx, cy, 8 * d, glow)
            }
            bulb.color = col; bulb.alpha = if (on) 255 else 170
            c.drawRoundRect(cx - 3.5f * d, cy - 4 * d, cx + 3.5f * d, cy + 6 * d, 4 * d, 4 * d, bulb)
            c.drawRect(cx - 2.5f * d, cy - 7 * d, cx + 2.5f * d, cy - 3.5f * d, cap)
        }
        if (animate && isShown) {
            phase = (phase + 1) % 3
            postInvalidateDelayed(800)
        }
    }
}

/**
 * La burbuja flotante: bola roja con el número de turnos en espera. El anillo de afuera
 * se va llenando con lo que lleva esperando el más antiguo (verde, amarillo, rojo).
 * state: 0 = normal, 1 = a alguien le faltan 5 min, 2 = hay vencidos (bola blanca, número rojo).
 */
class BubbleView(ctx: Context) : View(ctx) {
    var text = ""
        set(v) { if (field != v) { field = v; invalidate(); contentDescription = "Turnos: $v en espera" } }
    var state = 0
        set(v) { if (field != v) { field = v; invalidate() } }
    /** Espera del más antiguo contra los 15 min (0 a 1). */
    var progress = 0f
        set(v) { if (field != v) { field = v; invalidate() } }

    private val d = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val shine = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; alpha = 80 }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; textSize = 25 * d; typeface = Type.get(ctx, BOLD)
    }
    private val plus = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = 3.2f * d; color = Color.WHITE }
    private val hatRed = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#D32F2F") }
    private val hatShade = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#9A1B1B") }
    private val fur = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val furEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#D5D8DE"); style = Paint.Style.STROKE; strokeWidth = 1f * d }

    private var jump = 0L
    /** Se aplasta y rebota cuando pasa algo. */
    fun salta() { jump = android.os.SystemClock.uptimeMillis(); invalidate() }

    override fun onDraw(c: Canvas) {
        val j = (android.os.SystemClock.uptimeMillis() - jump) / 450f
        if (j < 1f && Theme.animationsOn(context)) {
            val k = 1f - 0.16f * kotlin.math.abs(sin(j * 2 * Math.PI).toFloat()) * (1 - j)
            c.scale(k, k, width / 2f, height * 0.65f)
            postInvalidateOnAnimation()
        }
        val xmas = Theme.xmas
        val outer = 31 * d
        val r = 25 * d
        val cx = width / 2f
        val cy = height - outer - 1 * d

        // Aro oscuro de base: hace que la burbuja se vea sobre cualquier app
        fill.color = Col.NIGHT
        c.drawCircle(cx, cy, outer, fill)
        fill.color = if (state == 2) Color.WHITE else Col.RED
        c.drawCircle(cx, cy, r, fill)
        if (state != 2) c.drawOval(cx - r * 0.6f, cy - r * 0.76f, cx - r * 0.1f, cy - r * 0.44f, shine)

        // Anillo de espera
        ring.strokeWidth = 3.6f * d
        val rr = (outer + r) / 2
        ring.color = if (xmas && text.isEmpty()) Theme.GOLD else Color.argb(60, 255, 255, 255)
        c.drawCircle(cx, cy, rr, ring)
        if (text.isNotEmpty()) {
            ring.color = when (state) { 2 -> Color.parseColor("#FF5B4C"); 1 -> Color.parseColor("#FFC74A"); else -> Color.parseColor("#58D394") }
            c.drawArc(RectF(cx - rr, cy - rr, cx + rr, cy + rr), -90f, 360f * progress.coerceIn(0.02f, 1f), false, ring)
        }

        // Número (o un + cuando no hay nadie)
        if (text.isEmpty()) {
            val a = 8 * d
            val y = cy + if (xmas) 4 * d else 0f
            c.drawLine(cx - a, y, cx + a, y, plus); c.drawLine(cx, y - a, cx, y + a, plus)
        } else {
            txt.color = if (state == 2) Col.RED else Color.WHITE
            c.drawText(text, cx, cy + (if (xmas) 4 * d else 0f) - (txt.descent() + txt.ascent()) / 2, txt)
        }

        if (xmas) drawHat(c, cx, cy, outer)
    }

    /** Gorro de Papá Noel, un poco inclinado. */
    private fun drawHat(c: Canvas, cx: Float, cy: Float, r: Float) {
        c.save()
        c.rotate(-14f, cx, cy - r * 0.55f)
        val bandY = cy - r * 0.76f
        val left = cx - r * 0.66f
        val right = cx + r * 0.62f
        val tipX = cx + r * 0.88f
        val tipY = cy - r * 1.42f
        c.drawPath(Path().apply {
            moveTo(left, bandY)
            cubicTo(left + r * 0.1f, bandY - r * 0.85f, cx + r * 0.2f, bandY - r * 1.05f, tipX, tipY)
            cubicTo(cx + r * 0.62f, bandY - r * 0.5f, right, bandY - r * 0.3f, right, bandY)
            close()
        }, hatRed)
        c.drawPath(Path().apply {
            moveTo(cx + r * 0.2f, bandY)
            cubicTo(cx + r * 0.36f, bandY - r * 0.45f, cx + r * 0.6f, bandY - r * 0.7f, tipX, tipY)
            cubicTo(cx + r * 0.62f, bandY - r * 0.5f, right, bandY - r * 0.3f, right, bandY)
            close()
        }, hatShade)
        val band = RectF(left - r * 0.1f, bandY - r * 0.15f, right + r * 0.1f, bandY + r * 0.15f)
        c.drawRoundRect(band, r * 0.15f, r * 0.15f, fur)
        c.drawRoundRect(band, r * 0.15f, r * 0.15f, furEdge)
        c.drawCircle(tipX, tipY, r * 0.16f, fur)
        c.drawCircle(tipX, tipY, r * 0.16f, furEdge)
        c.restore()
    }
}
