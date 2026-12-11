package com.hieloeterno.encuestas

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** Colores de la app, estilo Sentinel: negro y círculos de luz. */
object C {
    val BG = Color.parseColor("#000000")
    val CARD = Color.parseColor("#0A0F13")
    val LINE = Color.parseColor("#17262F")
    val CYAN = Color.parseColor("#7FE3FF")
    val TEXT = Color.parseColor("#E8F7FF")
    val MUTE = Color.parseColor("#5E7782")
    val AMBER = Color.parseColor("#FFB020")
    val RED = Color.parseColor("#FF3B3B")
    val DARKRED = Color.parseColor("#5A1111")
    val GREEN = Color.parseColor("#4DFFB0")
    val VIOLET = Color.parseColor("#B8A1FF")
}

/**
 * La cara de Sentinel: círculos concéntricos, partidos y punteados, sobre negro.
 * Gira lento en reposo, más rápido con turnos pendientes, ámbar con la campanita
 * y rojo palpitando cuando hay un turno que lleva demasiado.
 */
class SentinelFace(ctx: Context) : View(ctx) {

    enum class Mode { IDLE, ACTIVE, WARN, ALERT }

    var mode: Mode = Mode.IDLE
    var big: String = "–"
    var small: String = "ENCUESTAS"
    var sub: String = ""

    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
        textAlign = Paint.Align.CENTER
    }
    private val t0 = SystemClock.uptimeMillis()
    private val ripples = ArrayList<Long>()

    private var dashSegments: DashPathEffect? = null
    private var dashDots: DashPathEffect? = null
    private var dashLong: DashPathEffect? = null
    private var dashTicks: DashPathEffect? = null

    private val anim = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener { invalidate() }
    }

    /** Una onda que se abre desde el centro (turno nuevo, turno marcado). */
    fun pulse() {
        ripples.add(SystemClock.uptimeMillis())
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (windowVisibility == VISIBLE && !anim.isStarted) anim.start()
    }

    override fun onDetachedFromWindow() {
        anim.cancel()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) { if (isAttachedToWindow && !anim.isStarted) anim.start() } else anim.cancel()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val r = min(w, h) / 2f - 6f * resources.displayMetrics.density
        fun circ(f: Float) = (2.0 * PI * r * f).toFloat()
        dashSegments = DashPathEffect(floatArrayOf(circ(1f) * 0.20f, circ(1f) * 0.05f), 0f)
        dashDots = DashPathEffect(floatArrayOf(1f, circ(0.88f) / 54f), 0f)
        dashLong = DashPathEffect(floatArrayOf(circ(0.74f) * 0.30f, circ(0.74f) * 0.04f, circ(0.74f) * 0.10f, circ(0.74f) * 0.06f), 0f)
        dashTicks = DashPathEffect(floatArrayOf(circ(0.52f) / 48f * 2.2f, circ(0.52f) / 48f * 1.8f), 0f)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val dens = resources.displayMetrics.density
        val r = min(w, h) / 2f - 6f * dens
        val nowMs = SystemClock.uptimeMillis()
        val tm = (nowMs - t0) / 1000f

        val speed = when (mode) { Mode.IDLE -> 1f; Mode.ACTIVE -> 2f; Mode.WARN -> 3f; Mode.ALERT -> 5f }
        val col = when (mode) { Mode.IDLE, Mode.ACTIVE -> C.CYAN; Mode.WARN -> C.AMBER; Mode.ALERT -> C.RED }
        val beat = 0.5f + 0.5f * sin(tm * (if (mode == Mode.ALERT) 7f else 1.8f))

        // Luz de fondo
        fill.color = col
        fill.alpha = when (mode) {
            Mode.ALERT -> (25 + 45 * beat).toInt()
            Mode.WARN -> (14 + 20 * beat).toInt()
            else -> (8 + 10 * beat).toInt()
        }
        canvas.drawCircle(cx, cy, r * 0.95f, fill)

        // 1. Arcos partidos, exterior
        ring.color = col; ring.alpha = 230; ring.strokeWidth = 2f * dens
        ring.strokeCap = Paint.Cap.BUTT; ring.pathEffect = dashSegments
        canvas.save(); canvas.rotate(tm * 14f * speed, cx, cy)
        canvas.drawCircle(cx, cy, r, ring); canvas.restore()

        // 2. Puntos
        ring.alpha = 200; ring.strokeWidth = 3.2f * dens
        ring.strokeCap = Paint.Cap.ROUND; ring.pathEffect = dashDots
        canvas.save(); canvas.rotate(-tm * 9f * speed, cx, cy)
        canvas.drawCircle(cx, cy, r * 0.88f, ring); canvas.restore()

        // 3. Trazos largos y cortos
        ring.alpha = 255; ring.strokeWidth = 2.4f * dens
        ring.strokeCap = Paint.Cap.BUTT; ring.pathEffect = dashLong
        canvas.save(); canvas.rotate(tm * 22f * speed, cx, cy)
        canvas.drawCircle(cx, cy, r * 0.74f, ring); canvas.restore()

        // 4. Círculo fino completo
        ring.alpha = 90; ring.strokeWidth = 1f * dens; ring.pathEffect = null
        canvas.drawCircle(cx, cy, r * 0.62f, ring)

        // 5. Marcas pequeñas
        ring.alpha = 150; ring.strokeWidth = 5f * dens; ring.pathEffect = dashTicks
        canvas.save(); canvas.rotate(-tm * 30f * speed, cx, cy)
        canvas.drawCircle(cx, cy, r * 0.52f, ring); canvas.restore()
        ring.pathEffect = null

        // Ondas
        val it = ripples.iterator()
        while (it.hasNext()) {
            val s = it.next()
            val a = (nowMs - s) / 1300f
            if (a >= 1f) { it.remove(); continue }
            ring.color = col
            ring.alpha = ((1f - a) * 200).toInt()
            ring.strokeWidth = 2f * dens
            canvas.drawCircle(cx, cy, r * (0.40f + 0.62f * a), ring)
        }

        // Centro
        text.color = C.TEXT
        text.alpha = 255
        text.isFakeBoldText = true
        text.textSize = r * 0.34f
        canvas.drawText(big, cx, cy + r * 0.10f, text)
        text.isFakeBoldText = false
        text.color = col
        text.textSize = r * 0.095f
        canvas.drawText(small, cx, cy - r * 0.24f, text)
        text.color = C.MUTE
        text.textSize = r * 0.09f
        canvas.drawText(sub, cx, cy + r * 0.30f, text)
    }
}
