package com.hieloeterno.turnos

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

// Lo que le da vida a la app: colores vivos, botones que se hunden, la mascota y las fiestas de papelitos.

fun mix(a: Int, b: Int, t: Float): Int = Color.rgb(
    (Color.red(a) + (Color.red(b) - Color.red(a)) * t).toInt(),
    (Color.green(a) + (Color.green(b) - Color.green(a)) * t).toInt(),
    (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t).toInt()
)

/** Cada letra tiene su color, siempre el mismo en teclas, lista y burbuja. */
object Paleta {
    private val colors = listOf("#7A3FF2", "#1673F0", "#E0307F", "#008C99", "#D9560B", "#A32CC4", "#4453E0", "#C2255C", "#0B7FAB")
        .map { Color.parseColor(it) }
    fun of(letter: String): Int {
        val i = TurnStore.letters.indexOf(letter)
        return colors[(if (i >= 0) i else abs(letter.hashCode())) % colors.size]
    }
    /** El mismo color, legible como texto sobre la tarjeta. */
    fun text(letter: String): Int = of(letter).let { if (Theme.dark) mix(it, Color.WHITE, 0.5f) else it }

    /** Color de cada pestaña. */
    val tabs = listOf("#E0263A", "#7A3FF2", "#1673F0", "#E0307F").map { Color.parseColor(it) }
    private val tabs2 = listOf("#FF6A3D", "#C04BE8", "#12A5D8", "#FF7A59").map { Color.parseColor(it) }
    fun header(i: Int): IntArray = when {
        Theme.dark -> intArrayOf(mix(tabs[i], Color.BLACK, 0.35f), mix(tabs2[i], Color.BLACK, 0.45f))
        i == 0 && Theme.xmas -> intArrayOf(Color.parseColor("#C4122F"), Color.parseColor("#E8443A"))
        else -> intArrayOf(tabs[i], tabs2[i])
    }
}

fun gradient(c: IntArray): GradientDrawable = GradientDrawable(GradientDrawable.Orientation.TL_BR, c)

/** Botón gordito con borde abajo: al tocarlo se hunde de verdad. */
class Chunky(private val color: Int, private val r: Float, private val depth: Float, private val edge: Int = 0, private val edgeW: Float = 0f) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val face = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shine = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; alpha = 38 }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = edgeW; this.color = edge }
    private var down = false
    override fun isStateful() = true
    override fun onStateChange(s: IntArray): Boolean {
        val d = android.R.attr.state_pressed in s
        if (d == down) return false
        down = d; invalidateSelf(); return true
    }
    override fun onBoundsChange(b: android.graphics.Rect) {
        face.shader = LinearGradient(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat(),
            mix(color, Color.WHITE, 0.16f), color, Shader.TileMode.CLAMP)
    }
    override fun draw(c: Canvas) {
        val b = RectF(bounds)
        p.color = mix(color, Color.BLACK, 0.32f)
        c.drawRoundRect(RectF(b.left, b.top + depth, b.right, b.bottom), r, r, p)
        val off = if (down) depth * 0.75f else 0f
        val f = RectF(b.left, b.top + off, b.right, b.bottom - depth + off)
        c.drawRoundRect(f, r, r, face)
        // Brillo arriba, como de caramelo
        c.drawRoundRect(RectF(f.left + r * 0.45f, f.top + depth * 0.7f, f.right - r * 0.45f, f.top + depth * 1.35f), depth, depth, shine)
        if (edgeW > 0) { f.inset(edgeW / 2, edgeW / 2); c.drawRoundRect(f, r, r, line) }
    }
    override fun getOutline(o: android.graphics.Outline) { o.setRoundRect(bounds, r); o.alpha = 0f }
    override fun setAlpha(a: Int) {}
    override fun setColorFilter(f: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
}
fun Context.chunky(color: Int, radiusDp: Int, depthDp: Int = 4) = Chunky(color, dp(radiusDp).toFloat(), dp(depthDp).toFloat())

/** Círculos suaves de fondo para los encabezados. */
class Bolitas(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    /** Solo es fondo: toma el tamaño del encabezado, nunca lo agranda. */
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(
        if (MeasureSpec.getMode(w) == MeasureSpec.EXACTLY) MeasureSpec.getSize(w) else 0,
        if (MeasureSpec.getMode(h) == MeasureSpec.EXACTLY) MeasureSpec.getSize(h) else 0)
    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val m = maxOf(h, 1f)
        fun o(x: Float, y: Float, r: Float, a: Int) { p.alpha = a; c.drawCircle(w * x, h * y, m * r, p) }
        o(0.95f, 0.02f, 0.62f, 26); o(0.80f, 1.05f, 0.42f, 22); o(0.02f, 1.0f, 0.5f, 20); o(0.45f, -0.1f, 0.24f, 18)
    }
}

/** Montoncito de nieve sobre el borde de arriba de una tecla. */
object Nieve {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    fun cap(c: Canvas, w: Float, d: Float, r: Float, seed: Int) {
        val rnd = Random(seed)
        val path = Path().apply {
            moveTo(r * 0.25f, 5 * d)
            quadTo(r * 0.4f, 0f, r, 0f)
            lineTo(w - r, 0f)
            quadTo(w - r * 0.4f, 0f, w - r * 0.25f, 5 * d)
            var x = w - r * 0.25f
            val n = 6
            val step = (w - r * 0.5f) / n
            for (i in 0 until n) {
                val deep = (3.5f + rnd.nextFloat() * 6f) * d
                val x2 = x - step
                cubicTo(x, 5 * d + deep, x2, 5 * d + deep, x2, 5 * d)
                x = x2
            }
            close()
        }
        p.color = Color.parseColor("#C9DCF2")
        c.save(); c.translate(0f, 1.3f * d); c.drawPath(path, p); c.restore()
        p.color = Color.WHITE
        c.drawPath(path, p)
    }
}

/**
 * Turnito, la mascota: un tiquete con cara. Se ríe si vamos sobre la meta, se preocupa si hay
 * vencidos y se duerme cuando no hay nadie. Salta cuando sacan o llaman un turno.
 */
class Turnito(ctx: Context) : View(ctx) {
    enum class Cara { FELIZ, TRANQUI, NERVIOS, DORMIDO }
    var cara = Cara.TRANQUI
        set(v) { if (field != v) { field = v; brinca() } }
    private val d = resources.displayMetrics.density
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#2A1B3D"); style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val z = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Type.get(ctx, BOLD); color = Color.WHITE }
    private val anim = Theme.animationsOn(ctx)
    private var jump = 0L

    init { contentDescription = "Turnito" }

    fun brinca() { jump = SystemClock.uptimeMillis(); invalidate() }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        val t = if (anim) now / 1000f else 0.6f
        val s = minOf(width, height).toFloat()
        val cx = width / 2f
        val j = ((now - jump) / 520f).coerceIn(0f, 1f)
        val up = if (anim && j < 1f) sin(j * PI).toFloat() * s * 0.13f else 0f
        val bob = if (cara == Cara.DORMIDO) sin(t * 1.4f) * s * 0.012f else sin(t * 2.4f) * s * 0.02f
        val shake = if (cara == Cara.NERVIOS && anim) sin(t * 22f) * s * 0.008f else 0f
        val squash = if (anim && j < 1f) 1f + 0.10f * sin(j * 2 * PI).toFloat() else 1f

        // Resplandor suave detrás, para que resalte sobre cualquier color
        dot.color = Color.WHITE
        dot.alpha = 34; c.drawCircle(cx, height * 0.53f, s * 0.47f, dot)
        dot.alpha = 40; c.drawCircle(cx, height * 0.53f, s * 0.38f, dot)
        // Sombra
        dot.color = Color.argb(50, 0, 0, 0)
        val sw = s * 0.30f * (1f - up / s * 1.6f)
        c.drawOval(cx - sw, height - s * 0.075f, cx + sw, height - s * 0.02f, dot)

        c.save()
        c.translate(shake, bob - up)
        c.scale(1f / squash, squash, cx, height * 0.95f)
        c.rotate(if (cara == Cara.DORMIDO) 5f else sin(t * 1.2f) * 3f, cx, height * 0.9f)
        val w = s * 0.76f; val h = s * 0.56f
        val l = cx - w / 2; val top = height - s * 0.07f - h - s * 0.05f
        val r = s * 0.10f; val n = s * 0.065f

        // Paticas
        ink.strokeWidth = s * 0.04f
        for (k in listOf(-1, 1)) c.drawLine(cx + k * s * 0.13f, top + h - s * 0.01f, cx + k * s * 0.13f, top + h + s * 0.055f, ink)

        // Cuerpo de tiquete con sus muescas
        val body1 = Path().apply {
            moveTo(l + r, top); lineTo(l + w - r, top); quadTo(l + w, top, l + w, top + r)
            lineTo(l + w, top + h / 2 - n); arcTo(RectF(l + w - n, top + h / 2 - n, l + w + n, top + h / 2 + n), 270f, -180f)
            lineTo(l + w, top + h - r); quadTo(l + w, top + h, l + w - r, top + h)
            lineTo(l + r, top + h); quadTo(l, top + h, l, top + h - r)
            lineTo(l, top + h / 2 + n); arcTo(RectF(l - n, top + h / 2 - n, l + n, top + h / 2 + n), 90f, -180f)
            lineTo(l, top + r); quadTo(l, top, l + r, top); close()
        }
        body.shader = LinearGradient(l, top, l, top + h, Color.parseColor("#FFF3C4"), Color.parseColor("#FFCB45"), Shader.TileMode.CLAMP)
        c.drawPath(body1, body)

        // Cachetes
        dot.color = Color.argb(150, 255, 110, 120)
        val ey = top + h * 0.42f; val ex = s * 0.145f
        c.drawCircle(cx - s * 0.235f, ey + s * 0.10f, s * 0.045f, dot); c.drawCircle(cx + s * 0.235f, ey + s * 0.10f, s * 0.045f, dot)

        // Ojos (parpadea cada tanto)
        val blink = anim && (now % 3400) < 130
        ink.strokeWidth = s * 0.032f
        for (k in listOf(-1, 1)) {
            val x = cx + k * ex
            when {
                cara == Cara.DORMIDO || blink -> c.drawArc(RectF(x - s * 0.05f, ey - s * 0.03f, x + s * 0.05f, ey + s * 0.03f), 10f, 160f, false, ink)
                cara == Cara.FELIZ -> c.drawArc(RectF(x - s * 0.055f, ey - s * 0.05f, x + s * 0.055f, ey + s * 0.06f), 190f, 160f, false, ink)
                else -> {
                    dot.color = ink.color; c.drawCircle(x, ey, s * 0.045f, dot)
                    dot.color = Color.WHITE; c.drawCircle(x + s * 0.015f, ey - s * 0.016f, s * 0.016f, dot)
                }
            }
            if (cara == Cara.NERVIOS) c.drawLine(x - s * 0.05f, ey - s * (if (k < 0) 0.075f else 0.10f), x + s * 0.05f, ey - s * (if (k < 0) 0.10f else 0.075f), ink)
        }
        // Boca
        val my = ey + s * 0.12f
        when (cara) {
            Cara.FELIZ -> {
                dot.color = Color.parseColor("#8E1B3A")
                c.drawArc(RectF(cx - s * 0.085f, my - s * 0.075f, cx + s * 0.085f, my + s * 0.075f), 0f, 180f, true, dot)
                dot.color = Color.parseColor("#FF7C93"); c.drawOval(cx - s * 0.04f, my + s * 0.03f, cx + s * 0.04f, my + s * 0.07f, dot)
            }
            Cara.TRANQUI -> c.drawArc(RectF(cx - s * 0.06f, my - s * 0.05f, cx + s * 0.06f, my + s * 0.04f), 15f, 150f, false, ink)
            Cara.NERVIOS -> c.drawPath(Path().apply {
                moveTo(cx - s * 0.075f, my + s * 0.02f)
                quadTo(cx - s * 0.04f, my - s * 0.03f, cx, my + s * 0.015f); quadTo(cx + s * 0.04f, my + s * 0.055f, cx + s * 0.075f, my + s * 0.005f)
            }, ink)
            Cara.DORMIDO -> { dot.color = ink.color; c.drawCircle(cx, my + s * 0.01f, s * (0.022f + 0.008f * sin(t * 1.4f)), dot) }
        }
        // Gota de sudor
        if (cara == Cara.NERVIOS) {
            dot.color = Color.parseColor("#4FC3F7")
            val g = (t % 1.6f) / 1.6f
            c.drawOval(cx + s * 0.27f, top + s * 0.03f + g * s * 0.12f, cx + s * 0.315f, top + s * 0.10f + g * s * 0.12f, dot)
        }
        if (Theme.xmas) gorro(c, cx - s * 0.05f, top + s * 0.015f, s)
        c.restore()

        if (cara == Cara.DORMIDO) for (i in 0..2) {
            val g = ((t * 0.35f + i / 3f) % 1f)
            z.textSize = s * (0.09f + 0.07f * g); z.alpha = (230 * (1 - g)).toInt()
            c.drawText("z", cx + s * (0.24f + 0.14f * g), s * (0.36f - 0.26f * g), z)
        }
        if (anim && isShown) postInvalidateDelayed(if (j < 1f) 16 else 45)
    }

    private fun gorro(c: Canvas, x: Float, y: Float, s: Float) {
        dot.color = Color.parseColor("#E53935")
        c.drawPath(Path().apply {
            moveTo(x - s * 0.17f, y); cubicTo(x - s * 0.12f, y - s * 0.24f, x + s * 0.10f, y - s * 0.30f, x + s * 0.25f, y - s * 0.13f)
            cubicTo(x + s * 0.14f, y - s * 0.17f, x + s * 0.17f, y - s * 0.06f, x + s * 0.17f, y); close()
        }, dot)
        dot.color = Color.WHITE
        c.drawRoundRect(x - s * 0.20f, y - s * 0.035f, x + s * 0.20f, y + s * 0.04f, s * 0.04f, s * 0.04f, dot)
        c.drawCircle(x + s * 0.255f, y - s * 0.12f, s * 0.045f, dot)
    }

    override fun onVisibilityChanged(v: View, vis: Int) { super.onVisibilityChanged(v, vis); if (vis == VISIBLE) invalidate() }
}

/** Frases de Turnito cuando lo tocan. */
object Frases {
    private val todas = listOf(
        "¡Vamos con toda!", "Respira, vas súper bien.", "¿Y si te tomas un tintico?", "Uno a la vez y salimos.",
        "¡Qué crack eres!", "Sonríe, que se contagia.", "Hoy huele a meta cumplida.", "Yo te cuido los tiempos.",
        "¡Esa fila no puede contigo!", "Me haces cosquillas.", "Tomar agua también cuenta."
    )
    private var i = Random.nextInt(todas.size)
    fun otra(): String { i = (i + 1 + Random.nextInt(todas.size - 1)) % todas.size; return todas[i] }
}

/** Cuántos turnos seguidos van llamados a tiempo. */
object Racha {
    fun hoy(): Int = TurnStore.calledList.takeWhile { it.called!! - it.created <= TurnStore.LIMIT_MS }.size
}

/** Estallido de estrellas y papelitos desde un punto. */
class Estallido(ctx: Context, private val x: Float, private val y: Float, private val color: Int, private val n: Int = 22) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val a = FloatArray(n) { (it + Random.nextFloat()) / n * 2 * PI.toFloat() }
    private val v = FloatArray(n) { (70 + Random.nextFloat() * 90) * d }
    private val z = FloatArray(n) { (3.5f + Random.nextFloat() * 4.5f) * d }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cs = intArrayOf(color, mix(color, Color.WHITE, 0.45f), Color.parseColor("#FFC93C"), Color.WHITE)
    private val t0 = SystemClock.uptimeMillis()
    override fun onDraw(c: Canvas) {
        val t = (SystemClock.uptimeMillis() - t0) / 650f
        if (t >= 1f) { post { (parent as? ViewGroup)?.removeView(this) }; return }
        val e = 1 - (1 - t) * (1 - t)
        for (i in 0 until n) {
            p.color = cs[i % cs.size]; p.alpha = (255 * (1 - t * t)).toInt()
            val px = x + cos(a[i]) * v[i] * e; val py = y + sin(a[i]) * v[i] * e + 50 * d * t * t
            if (i % 3 == 0) star(c, px, py, z[i] * 1.35f, t * 3 + i) else c.drawCircle(px, py, z[i] * (1 - t * 0.5f), p)
        }
        postInvalidateOnAnimation()
    }
    private val path = Path()
    private fun star(c: Canvas, cx: Float, cy: Float, r: Float, rot: Float) {
        path.reset()
        for (k in 0 until 10) {
            val rr = if (k % 2 == 0) r else r * 0.45f
            val an = rot + k * PI.toFloat() / 5
            if (k == 0) path.moveTo(cx + cos(an) * rr, cy + sin(an) * rr) else path.lineTo(cx + cos(an) * rr, cy + sin(an) * rr)
        }
        path.close(); c.drawPath(path, p)
    }
}

/** Efectos que vuelan por encima de toda la pantalla. */
class Fiesta(private val root: FrameLayout) {
    private fun center(v: View): FloatArray {
        val a = IntArray(2); val b = IntArray(2)
        v.getLocationInWindow(a); root.getLocationInWindow(b)
        return floatArrayOf(a[0] - b[0] + v.width / 2f - root.paddingLeft, a[1] - b[1] + v.height / 2f - root.paddingTop)
    }
    private fun ok(v: View?) = v != null && v.isShown && v.width > 0 && Theme.animationsOn(root.context)

    fun burst(v: View?, color: Int, n: Int = 22) {
        if (!ok(v)) return
        val (x, y) = center(v!!)
        root.addView(Estallido(root.context, x, y, color, n), flp(MATCH, MATCH))
    }

    /** El tiquete recién sacado salta de la tecla y vuela hasta la fila. */
    fun fly(from: View?, to: View?, code: String, color: Int) {
        if (!ok(from)) return
        burst(from, color, 16)
        val ctx = root.context
        val t = ctx.label(code, 26f, Color.WHITE, BOLD).apply {
            background = ctx.chunky(color, 14)
            setPadding(ctx.dp(16), ctx.dp(9), ctx.dp(16), ctx.dp(13))
            elevation = ctx.dp(12).toFloat()
        }
        t.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
        val (x0, y0) = center(from!!)
        val end = if (ok(to)) center(to!!) else floatArrayOf(x0, y0 - ctx.dp(160))
        root.addView(t, flp(WRAP, WRAP))
        val hw = t.measuredWidth / 2f; val hh = t.measuredHeight / 2f
        t.translationX = x0 - hw; t.translationY = y0 - hh
        t.scaleX = 0.4f; t.scaleY = 0.4f; t.rotation = -10f
        t.animate().scaleX(1.25f).scaleY(1.25f).rotation(6f).translationYBy(-ctx.dp(46).toFloat())
            .setDuration(260).setInterpolator(OvershootInterpolator(2f)).withEndAction {
                t.animate().translationX(end[0] - hw).translationY(end[1] - hh).scaleX(0.45f).scaleY(0.45f).rotation(-14f).alpha(0.2f)
                    .setStartDelay(130).setDuration(380).setInterpolator(AccelerateDecelerateInterpolator())
                    .withEndAction { root.removeView(t) }.start()
            }.start()
    }
}

/** Saltico corto para llamar la atención sin parpadear. */
fun View.pop(big: Float = 1.18f) {
    if (!Theme.animationsOn(context)) return
    animate().cancel()
    scaleX = big; scaleY = big
    animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(380).setInterpolator(OvershootInterpolator(3.5f)).start()
}
