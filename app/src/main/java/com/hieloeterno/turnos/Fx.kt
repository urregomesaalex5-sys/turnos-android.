package com.hieloeterno.turnos

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.random.Random

// ======================= Animaciones sencillas =======================

/** El turno nuevo entra deslizándose y apareciendo. */
fun View.enter(fromX: Float = 0f, fromY: Float = 0f, delay: Long = 0L) {
    if (!Theme.animationsOn(context)) return
    alpha = 0f
    translationX = fromX
    translationY = fromY
    animate().alpha(1f).translationX(0f).translationY(0f)
        .setStartDelay(delay).setDuration(300)
        .setInterpolator(DecelerateInterpolator(1.8f)).start()
}

/** Duración de la salida de un turno (el cambio real se hace justo después). */
const val EXIT_MS = 190L

/** El turno sale deslizándose hacia un lado y se desvanece. */
fun View.exit(toRight: Boolean) {
    if (!Theme.animationsOn(context)) return
    val dist = width.toFloat().coerceAtLeast(1f)
    animate().translationX(if (toRight) dist else -dist).alpha(0f)
        .setStartDelay(0).setDuration(EXIT_MS)
        .setInterpolator(AccelerateInterpolator()).start()
}

private val counters = WeakHashMap<TextView, ValueAnimator>()

/** Muestra un porcentaje y, si cambia, el número "cuenta" hasta el nuevo valor. */
fun TextView.countPct(target: Double?) {
    counters.remove(this)?.cancel()
    val from = tag as? Double
    tag = target
    if (target == null || from == null || !Theme.animationsOn(context) || abs(from - target) < 0.005) {
        text = pctText(target)
        return
    }
    val a = ValueAnimator.ofFloat(from.toFloat(), target.toFloat()).apply {
        duration = 550
        interpolator = DecelerateInterpolator()
        addUpdateListener { text = pctText((it.animatedValue as Float).toDouble()) }
        addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) { text = pctText(target) }
        })
    }
    counters[this] = a
    a.start()
}

// ======================= Confeti =======================

/** Lluvia de confeti sobre toda la pantalla; se quita sola y no recibe toques. */
class ConfettiView(ctx: Context) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val n = 90
    private val x = FloatArray(n); private val y = FloatArray(n)
    private val vx = FloatArray(n); private val vy = FloatArray(n)
    private val rot = FloatArray(n); private val vr = FloatArray(n)
    private val sz = FloatArray(n); private val col = IntArray(n)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val colors = intArrayOf(
        Color.parseColor("#D62A1E"), Color.parseColor("#F2B632"), Color.parseColor("#3DC27F"),
        Color.parseColor("#3D8BFD"), Color.parseColor("#FF8FB1"), Color.WHITE
    )
    private var ready = false
    private var start = 0L
    private var last = 0L

    private fun setup(w: Int) {
        for (i in 0 until n) {
            x[i] = Random.nextFloat() * w
            y[i] = -Random.nextFloat() * 420f * d
            vx[i] = (Random.nextFloat() - 0.5f) * 140f * d
            vy[i] = (170f + Random.nextFloat() * 230f) * d
            rot[i] = Random.nextFloat() * 360f
            vr[i] = (Random.nextFloat() - 0.5f) * 600f
            sz[i] = (5f + Random.nextFloat() * 6f) * d
            col[i] = colors[Random.nextInt(colors.size)]
        }
        ready = true
    }

    override fun onDraw(c: Canvas) {
        if (!ready) setup(width)
        val now = SystemClock.uptimeMillis()
        if (start == 0L) { start = now; last = now }
        val dt = ((now - last) / 1000f).coerceAtMost(0.05f)
        last = now
        val age = now - start
        val fade = if (age > 2800) (255 * (1f - (age - 2800) / 800f)).toInt().coerceIn(0, 255) else 255
        for (i in 0 until n) {
            x[i] += vx[i] * dt
            y[i] += vy[i] * dt
            rot[i] += vr[i] * dt
            paint.color = col[i]
            paint.alpha = fade
            c.save()
            c.rotate(rot[i], x[i], y[i])
            c.drawRect(x[i] - sz[i] / 2, y[i] - sz[i] / 3, x[i] + sz[i] / 2, y[i] + sz[i] / 3, paint)
            c.restore()
        }
        if (age < 3600) postInvalidateOnAnimation()
        else post { (parent as? ViewGroup)?.removeView(this) }
    }
}

// ======================= Sonido suave (opcional) =======================

object Sound {
    private const val KEY = "sonido"
    private var tone: ToneGenerator? = null

    fun on(ctx: Context): Boolean =
        ctx.getSharedPreferences("turnos", Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun set(ctx: Context, v: Boolean) {
        ctx.getSharedPreferences("turnos", Context.MODE_PRIVATE).edit().putBoolean(KEY, v).apply()
    }

    /** Un pitido corto y bajito: uno al sacar turno y otro (doble) al llamarlo. */
    fun play(ctx: Context, call: Boolean, force: Boolean = false) {
        if (!force && !on(ctx)) return
        try {
            val t = tone ?: ToneGenerator(AudioManager.STREAM_NOTIFICATION, 35).also { tone = it }
            t.startTone(if (call) ToneGenerator.TONE_PROP_ACK else ToneGenerator.TONE_PROP_BEEP, 110)
        } catch (_: Throwable) {
            tone = null
        }
    }
}
