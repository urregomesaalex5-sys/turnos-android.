package com.hieloeterno.turnos

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.cos
import kotlin.math.sin

// Piezas que comparten la app y la burbuja. Todas se actualizan sin volverse a crear:
// así un toque nunca se pierde porque la pantalla se redibujó en ese instante.

private fun TextView.put(s: CharSequence) { if (text.toString() != s.toString()) text = s }

// ======================= Teclas para sacar turno =======================

/** Una tecla: letra grande, el turno que sigue y cuánto decirle al cliente. */
class KeyCell(ctx: Context, private val compact: Boolean, l: String, private val slim: Boolean = false) : LinearLayout(ctx) {
    private val color = Paleta.of(l)
    private val letter = ctx.label("", if (slim) 28f else if (compact) 30f else 38f, Color.WHITE, BOLD)
    private val badge = ctx.label("", 15f, color, BOLD)
    private val next = ctx.label("", if (slim) 17f else if (compact) 14f else 16f, Color.WHITE, SEMI)
    private val tell = ctx.label("", if (slim) 13f else 14f, Color.argb(235, 255, 255, 255), MED)
    private val load = ctx.spinner(20, Color.WHITE)
    private val radius = ctx.dp(if (compact) 16 else 20).toFloat()
    private val seed = l.hashCode()
    private var count = -1
    private val tight = slim || ctx.tight || compact && ctx.resources.configuration.fontScale > 1.15f

    init {
        orientation = VERTICAL
        val p = ctx.dp(if (slim) 8 else if (compact) 10 else 14)
        setPadding(p, ctx.dp((if (compact) 8 else 12) + if (Theme.nieve) 4 else 0), p, ctx.dp(if (compact) 13 else 17))
        background = ctx.chunky(color, if (compact) 16 else 20, if (compact) 4 else 5)
        isClickable = true
        val top = ctx.row()
        top.addView(letter, lp(0, WRAP, 1f))
        val bp = ctx.dp(if (slim) 7 else 9)
        badge.setPadding(bp, ctx.dp(if (slim) 2 else 4), bp, ctx.dp(if (slim) 3 else 4))
        badge.background = rounded(Color.WHITE, ctx.dp(12).toFloat())
        top.addView(badge)
        top.addView(load)
        addView(top)
        addView(next, lp(WRAP, WRAP).top(ctx.dp(if (compact) 2 else 6)))
        if (!compact) addView(tell, lp(WRAP, WRAP).top(ctx.dp(2)))
        for (t in listOf(next, tell)) { t.maxLines = 1; t.ellipsize = TextUtils.TruncateAt.END }
        pressFeedback(this, 0.95f)
    }

    /** En Navidad, nieve encima de cada tecla; en las demás fechas, un adornito. */
    override fun dispatchDraw(c: Canvas) {
        // Adornito de la fecha en la esquina, como marca de agua
        val k = Theme.deco
        if (k != null && !k.nieve) {
            val s = height * 0.21f
            c.save(); c.clipRect(0f, 0f, width.toFloat(), height - context.dp(5).toFloat())
            c.translate(width - s * 0.95f, height - s * 1.25f); c.rotate(-12f)
            Dibujo.fig(c, k.tira, s, Color.WHITE, if (slim) 42 else 55); c.restore()
        }
        super.dispatchDraw(c)
        if (Theme.nieve) Nieve.cap(c, width.toFloat(), resources.displayMetrics.density, radius, seed)
    }

    fun bind(l: String) {
        val busy = l in TurnStore.pending
        val n = TurnStore.waitingCount(l)
        if (count in 0 until n) badge.pop(1.5f)
        count = n
        letter.put(l)
        badge.put("$n")
        badge.visibility = if (n > 0 && !busy) VISIBLE else GONE
        load.visibility = if (busy) VISIBLE else GONE
        next.put(if (busy) "Sacando…" else if (tight) "$l${TurnStore.next(l)}" else "Sigue $l${TurnStore.next(l)}")
        val e = TurnStore.estimate(l)
        tell.put(if (tight) "${e.tellLow}–${e.tellHigh} min" else "${e.tellLow} a ${e.tellHigh} min")
        contentDescription = "Sacar turno $l${TurnStore.next(l)}, $n en espera, ${e.tellLow} a ${e.tellHigh} minutos"
    }
}

/** Las teclas en filas parejas; la última fila se estira para no dejar huecos. */
class KeyGrid(
    ctx: Context, private val maxCols: Int, private val compact: Boolean,
    private val onTap: (String) -> Unit, private val onLong: (() -> Unit)? = null
) : LinearLayout(ctx) {
    private var shown: List<String> = emptyList()
    private val cells = mutableMapOf<String, KeyCell>()
    init { orientation = VERTICAL }

    fun cell(l: String): View? = cells[l]

    fun render() {
        val ls = TurnStore.letters.toList()
        if (ls != shown || (ls.isEmpty() && childCount == 0)) {
            shown = ls
            removeAllViews(); cells.clear()
            if (ls.isEmpty()) addView(context.label("No hay letras. Añádelas en “Ajustar”.", 15f, Col.MUTE))
            val cols = when {
                ls.size == 4 && maxCols == 3 -> 2
                ls.size > 9 -> maxCols + 1
                else -> maxCols
            }
            val g = context.dp(if (compact) 6 else 10)
            // Con muchas letras las teclas quedan angostas: se quita "Sigue" para que el número se vea completo
            val w = context.widthDp
            val room = if (compact) minOf(292, w - 44) else if (w >= 720) ((w - 96) * 0.519f - 32).toInt() else w - 28
            val slim = room / cols - (if (compact) 6 else 10) < 92
            ls.chunked(cols).forEachIndexed { r, part ->
                val row = LinearLayout(context)
                part.forEachIndexed { i, l ->
                    val c = KeyCell(context, compact, l, slim)
                    c.setOnClickListener { it.tap(); if (l !in TurnStore.pending) onTap(l) }
                    if (onLong != null) c.setOnLongClickListener { onLong.invoke(); true }
                    cells[l] = c
                    row.addView(c, lp(0, WRAP, 1f).apply { if (i > 0) marginStart = g })
                }
                addView(row, lp(MATCH, WRAP).apply { if (r > 0) topMargin = g })
            }
        }
        cells.forEach { (l, c) -> c.bind(l) }
    }
}

// ======================= Listas que cambian con animación =======================

/**
 * Mantiene una lista en pantalla igual a los datos tocando solo lo que cambió:
 * lo nuevo entra deslizándose, lo que se va sale y las demás filas suben suavemente.
 * [exit] dice hacia dónde sale: 1 derecha, -1 izquierda, 0 sin animación.
 */
class SyncList<T, V : View>(
    private val box: LinearLayout, private val gapDp: Int,
    private val id: (T) -> String, private val make: (T) -> V,
    private val bind: (V, T) -> Unit, private val exit: (String) -> Int
) {
    private val live = mutableMapOf<String, V>()
    private val leaving = mutableSetOf<View>()
    private var first = true

    fun set(items: List<T>) {
        val ids = items.map(id).toSet()
        for (k in live.keys.filter { it !in ids }) leave(live.remove(k)!!, exit(k))
        var pos = 0
        for (t in items) {
            val k = id(t)
            while (pos < box.childCount && box.getChildAt(pos) in leaving) pos++
            var v = live[k]
            if (v == null) {
                v = make(t)
                live[k] = v
                box.addView(v, pos, lp(MATCH, WRAP).apply { bottomMargin = box.context.dp(gapDp) })
                if (!first) v.enter(fromY = -box.context.dp(14).toFloat())
            } else if (box.getChildAt(pos) !== v) {
                box.removeView(v)
                box.addView(v, pos)
            }
            bind(v, t)
            pos++
        }
        first = false
    }

    private fun leave(v: View, dir: Int) {
        if (dir == 0 || v.height == 0 || !Theme.animationsOn(v.context)) { box.removeView(v); return }
        leaving.add(v)
        v.animate().cancel()
        v.animate().translationX(v.width * 0.6f * dir).alpha(0f).setStartDelay(0).setDuration(170)
            .setInterpolator(AccelerateInterpolator()).start()
        val h = v.height
        val p = v.layoutParams as LinearLayout.LayoutParams
        val m = p.bottomMargin
        ValueAnimator.ofFloat(1f, 0f).apply {
            startDelay = 130; duration = 200
            interpolator = DecelerateInterpolator()
            addUpdateListener { a ->
                val f = a.animatedValue as Float
                p.height = (h * f).toInt(); p.bottomMargin = (m * f).toInt()
                v.layoutParams = p
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) { leaving.remove(v); box.removeView(v) }
            })
            start()
        }
    }
}

/** Barra de espera: se llena hasta los 15 min, con una marca donde empieza el amarillo. */
class WaitBar(ctx: Context) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var ms = 0L
    fun set(v: Long) { if (v / 5000 != ms / 5000 || ms == 0L) { ms = v; invalidate() } }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (5 * d).toInt())
    override fun onDraw(c: Canvas) {
        val r = height / 2f
        p.color = Col.LINE
        c.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, p)
        val f = (ms.toFloat() / TurnStore.LIMIT_MS).coerceIn(0.03f, 1f)
        p.color = waitFill(ms)
        c.drawRoundRect(0f, 0f, width * f, height.toFloat(), r, r, p)
        if (f < 0.66f) { p.color = Col.MUTE; c.drawCircle(width * 2f / 3f, r, 1.4f * d, p) }
    }
}

/** Un turno en espera. */
class WaitRow(ctx: Context, compact: Boolean, onCall: () -> Unit, onRemove: (() -> Unit)?, snug: Boolean = false) : LinearLayout(ctx) {
    private val code = ctx.label("", if (compact) 18f else if (snug) 20f else 22f, Color.WHITE, BOLD)
    private var letter = ""
    private val big = ctx.label("", if (compact) 16f else 18f, Col.OK, SEMI)
    private val small = ctx.label("", if (compact || snug) 13f else 14f, Col.MUTE)
    private val bar = WaitBar(ctx)
    private val idle = if (compact) Col.FIELD else Col.CARD
    private val call = ctx.btn("Llamar", Col.ACC, Color.WHITE, if (compact) 15f else 16f) {}
    private var stage = -1
    private val rad = if (compact) 14 else 18

    init {
        orientation = VERTICAL
        val h = ctx.dp(if (compact) 10 else 16)
        setPadding(h, ctx.dp(if (compact) 8 else 10), ctx.dp(if (compact) 8 else 10), ctx.dp(if (compact) 9 else 12))
        val r = ctx.row()
        code.maxLines = 1
        code.minWidth = ctx.dp(if (compact) 52 else 60)
        code.gravity = Gravity.CENTER
        code.setPadding(ctx.dp(7), ctx.dp(8), ctx.dp(7), ctx.dp(8))
        r.addView(code, lp(WRAP, WRAP).apply { marginEnd = ctx.dp(if (snug) 8 else 12) })
        val mid = ctx.column()
        big.maxLines = 1; small.maxLines = 1
        mid.addView(big)
        mid.addView(small, lp(WRAP, WRAP).top(ctx.dp(2)))
        r.addView(mid, lp(0, WRAP, 1f))
        if (onRemove != null) r.addView(ctx.iconBtn(R.drawable.ic_close, "Quitar turno") { onRemove() }.apply { layoutParams = lp(ctx.dp(if (snug) 38 else 44), ctx.dp(48)) })
        r.addView(call.apply {
            setOnClickListener { it.tap(); onCall() }
            (if (compact || snug) 11 else 15).let { setPadding(ctx.dp(it), 0, ctx.dp(it), 0) }
            if (compact) { minHeight = ctx.dp(44); minimumHeight = ctx.dp(44) }
        })
        addView(r)
        addView(bar, lp(MATCH, WRAP).apply { topMargin = ctx.dp(8); marginEnd = ctx.dp(if (compact) 2 else 6) })
    }

    fun bind(t: Turn, now: Long) {
        val w = now - t.created
        code.put(t.code)
        if (letter != t.letter) {
            letter = t.letter
            val col = Paleta.of(letter)
            code.background = gradient(intArrayOf(mix(col, Color.WHITE, 0.18f), col)).apply { cornerRadius = context.dp(12).toFloat() }
            call.background = context.chunky(col, 14, 3)
            call.setPadding(call.paddingLeft, 0, call.paddingRight, context.dp(3))
        }
        big.put(dur(w))
        big.setTextColor(waitColor(w))
        val st = Alerts.stage(t, now)
        small.put(when (st) {
            2 -> "Vencido"
            1 -> "Vence en ${((TurnStore.LIMIT_MS - w) / 60_000L + 1).coerceIn(1, 5)} min"
            else -> "desde ${hm(t.created).take(5).trimEnd('\u00A0')}"
        })
        bar.set(w)
        if (st != stage) {
            stage = st
            background = rounded(when (st) { 2 -> Col.BAD_SOFT; 1 -> Col.WARN_SOFT; else -> idle }, context.dp(rad).toFloat())
        }
        contentDescription = "Turno ${t.code}, espera ${dur(w)}"
    }
}

/**
 * Botón grande para llamar al que sigue. Toma el color de la urgencia:
 * neutro, amarillo cuando faltan 5 min y rojo si ya se venció.
 */
class CallBar(ctx: Context, private val compact: Boolean, onCall: () -> Unit) : LinearLayout(ctx) {
    private val title = ctx.label("", if (compact) 18f else 20f, Col.INK, BOLD)
    private val sub = ctx.label("", 14f, Col.INK, MED)
    private val arrow = ctx.icon(R.drawable.ic_call, Col.INK, 26)
    private var stage = -2

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(ctx.dp(18), ctx.dp(if (compact) 9 else 12), ctx.dp(16), ctx.dp(if (compact) 13 else 16))
        minimumHeight = ctx.dp(if (compact) 58 else 68)
        val c = ctx.column()
        c.addView(title); c.addView(sub, lp(WRAP, WRAP).top(ctx.dp(1)))
        addView(c, lp(0, WRAP, 1f))
        addView(arrow)
        clipToPadding = false
        pressFeedback(this, 0.98f)
        setOnClickListener { it.tap(); onCall() }
    }

    private var nudged = 0L
    /** De vez en cuando la flecha se asoma para invitar a llamar; si hay vencidos, el botón da un saltico. */
    private fun nudge(st: Int) {
        val n = android.os.SystemClock.uptimeMillis()
        if (st < 0 || n - nudged < 4500 || !Theme.animationsOn(context)) return
        nudged = n
        arrow.animate().translationX(context.dp(9).toFloat()).setDuration(180).withEndAction {
            arrow.animate().translationX(0f).setDuration(420).setInterpolator(android.view.animation.BounceInterpolator()).start()
        }.start()
        if (st == 2) pop(1.025f)
    }

    fun render(now: Long) {
        val t = TurnStore.waiting.firstOrNull()
        val st = if (t == null) -1 else Alerts.stage(t, now)
        title.put(if (t == null) "Nadie en espera" else "Llamar ${t.code}")
        if (t != null) {
            val w = now - t.created
            sub.put(when (st) {
                2 -> "Vencido: lleva ${dur(w)}"
                1 -> "Vence en ${((TurnStore.LIMIT_MS - w) / 60_000L + 1).coerceIn(1, 5)} min"
                else -> "Lleva ${dur(w)}"
            })
        }
        sub.visibility = if (t == null) GONE else VISIBLE
        arrow.visibility = sub.visibility
        isEnabled = t != null
        nudge(st)
        if (st != stage) {
            stage = st
            val bg = when (st) { 1 -> Color.parseColor("#FFB81F"); 2 -> Color.parseColor("#E8261C"); else -> Color.parseColor("#12905A") }
            val fg = when (st) { -1 -> Col.MUTE; 1 -> Col.DARK_INK; else -> Color.WHITE }
            background = if (st < 0) context.touch(Col.FIELD, 20) else context.chunky(bg, 20, 5)
            title.setTextColor(fg); sub.setTextColor(fg)
            arrow.imageTintList = android.content.res.ColorStateList.valueOf(fg)
        }
    }
}

// ======================= Nivel de servicio =======================

/** Barra del nivel de servicio con la marca de la meta. El relleno se mueve suave al cambiar. */
class LevelBar(ctx: Context, private val track: Int, private val mark: Int) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private var cur = 0f
    private var target = -1f
    private var goal = 90
    private var color = Col.LINE
    private var anim: ValueAnimator? = null

    fun set(pct: Double?, goal: Int, color: Int) {
        val t = ((pct ?: 0.0) / 100).toFloat()
        if (t == target && goal == this.goal && color == this.color) return
        this.goal = goal; this.color = color
        if (t != target) {
            target = t
            anim?.cancel()
            if (Theme.animationsOn(context)) anim = ValueAnimator.ofFloat(cur, t).apply {
                duration = 600; interpolator = DecelerateInterpolator(1.6f)
                addUpdateListener { cur = it.animatedValue as Float; invalidate() }
                start()
            } else cur = t
        }
        invalidate()
    }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), (20 * d).toInt())
    override fun onDraw(c: Canvas) {
        val cy = height / 2f; val r = 5 * d
        p.color = track
        c.drawRoundRect(0f, cy - r, width.toFloat(), cy + r, r, r, p)
        if (cur > 0.005f) { p.color = color; c.drawRoundRect(0f, cy - r, maxOf(width * cur, 2 * r), cy + r, r, r, p) }
        val x = width * goal / 100f
        p.color = mark
        c.drawRoundRect(x - 1.5f * d, 0f, x + 1.5f * d, height.toFloat(), 1.5f * d, 1.5f * d, p)
    }
}

/** Medidor en arco con el % en el centro y una marca en la meta. */
class Gauge(ctx: Context) : FrameLayout(ctx) {
    private val num = ctx.label("– %", 40f, Col.INK, BOLD)
    private val sub = ctx.label("", 15f, Col.MUTE, MED)
    private val arc = Arc(ctx)
    init {
        addView(arc, flp(MATCH, MATCH))
        val c = ctx.column().apply { gravity = Gravity.CENTER_HORIZONTAL }
        c.addView(num, lp(WRAP, WRAP)); c.addView(sub, lp(WRAP, WRAP).top(ctx.dp(4)))
        addView(c, flp(WRAP, WRAP, Gravity.CENTER).apply { topMargin = ctx.dp(18) })
    }
    fun set(pct: Double?, goal: Int, text: String) {
        num.countPct(pct); num.setTextColor(levelColor(pct))
        sub.put(text)
        arc.set(((pct ?: 0.0) / 100).toFloat(), goal, levelFill(pct))
    }

    private class Arc(ctx: Context) : View(ctx) {
        private val d = resources.displayMetrics.density
        private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        private val t = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 13 * resources.displayMetrics.density; typeface = Type.get(ctx, SEMI); textAlign = Paint.Align.CENTER }
        private var cur = 0f; private var target = -1f; private var goal = 90; private var color = 0
        fun set(v: Float, g: Int, c: Int) {
            goal = g; color = c
            if (v != target) {
                target = v
                if (Theme.animationsOn(context)) ValueAnimator.ofFloat(cur, v).apply {
                    duration = 800; interpolator = DecelerateInterpolator(1.6f)
                    addUpdateListener { cur = it.animatedValue as Float; invalidate() }; start()
                } else cur = v
            }
            invalidate()
        }
        override fun onDraw(c: Canvas) {
            val sw = 16 * d
            // Arco de 220°: calcula el radio que cabe a lo ancho y a lo alto
            val pad = sw / 2 + 22 * d
            val r = minOf(width / 2f - pad, (height - pad - sw / 2) / 1.342f)
            val cx = width / 2f; val cy = pad + r
            val box = RectF(cx - r, cy - r, cx + r, cy + r)
            p.strokeWidth = sw
            p.color = Col.FIELD; c.drawArc(box, 160f, 220f, false, p)
            if (cur > 0.005f) { p.color = color; c.drawArc(box, 160f, 220f * cur.coerceAtMost(1f), false, p) }
            val a = Math.toRadians(160.0 + 220.0 * goal / 100)
            val cs = cos(a).toFloat(); val sn = sin(a).toFloat()
            p.strokeWidth = 3 * d; p.color = Col.INK
            c.drawLine(cx + cs * (r - sw / 2 - d), cy + sn * (r - sw / 2 - d), cx + cs * (r + sw / 2 + d), cy + sn * (r + sw / 2 + d), p)
            t.color = Col.INK
            c.drawText("$goal", cx + cs * (r + sw / 2 + 13 * d), cy + sn * (r + sw / 2 + 13 * d) + 4 * d, t)
        }
    }
}

/** Reparto de las esperas: una barra partida en cuatro y su leyenda con números. */
class WaitSplit(ctx: Context) : LinearLayout(ctx) {
    private val bar = Bar(ctx)
    private val nums = mutableListOf<TextView>()
    private val fills = listOf(Col.OK_FILL, Col.OK2_FILL, Col.WARN_FILL, Col.BAD_FILL)
    init {
        orientation = VERTICAL
        addView(bar, lp(MATCH, ctx.dp(16)))
        val names = listOf("Hasta 5 min", "De 5 a 10", "De 10 a 15", "Vencidos")
        for (i in 0 until 4) {
            val r = ctx.row().apply { setPadding(0, ctx.dp(11), 0, 0) }
            r.addView(View(ctx).apply { background = rounded(fills[i], ctx.dp(4).toFloat()) }, lp(ctx.dp(12), ctx.dp(12)).apply { marginEnd = ctx.dp(10) })
            r.addView(ctx.label(names[i], 16f, Col.INK), lp(0, WRAP, 1f))
            val n = ctx.label("", 16f, Col.INK, SEMI)
            val pc = ctx.label("", 15f, Col.MUTE).apply { gravity = Gravity.END; minWidth = ctx.dp(52) }
            nums.add(n); nums.add(pc)
            r.addView(n); r.addView(pc)
            addView(r)
        }
    }
    fun set(l: Level) {
        val v = listOf(l.upTo5, l.upTo10, l.upTo15, l.over15)
        val tot = v.sum()
        v.forEachIndexed { i, n ->
            nums[i * 2].put("$n")
            nums[i * 2 + 1].put(if (tot == 0) "–" else "${Math.round(n * 100.0 / tot)} %")
        }
        bar.set(v, fills)
    }
    private class Bar(ctx: Context) : View(ctx) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private var v: List<Int> = emptyList(); private var f: List<Int> = emptyList()
        fun set(v: List<Int>, f: List<Int>) { if (v != this.v) { this.v = v; this.f = f; invalidate() } }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat(); val r = h / 2.6f
            c.save()
            c.clipPath(Path().apply { addRoundRect(0f, 0f, w, h, r, r, Path.Direction.CW) })
            p.color = Col.FIELD; c.drawRect(0f, 0f, w, h, p)
            val tot = v.sum()
            if (tot > 0) {
                val g = 2 * resources.displayMetrics.density
                val parts = v.count { it > 0 }
                var x = 0f
                v.forEachIndexed { i, n -> if (n > 0) {
                    val ww = (w - g * (parts - 1)) * n / tot
                    p.color = f[i]; c.drawRect(x, 0f, x + ww, h, p); x += ww + g
                } }
                // Entre pedazos se ve el fondo de la tarjeta
            }
            c.restore()
        }
    }
}

/** Dato grande con su nombre debajo. */
class Stat(ctx: Context, name: String, size: Float, nameColor: Int) : LinearLayout(ctx) {
    val value = ctx.label("–", size, Col.INK, SEMI)
    private val nm = ctx.label(name, 14f, nameColor)
    init {
        orientation = VERTICAL
        value.maxLines = 1
        addView(value); addView(nm, lp(WRAP, WRAP).top(ctx.dp(3)))
    }
    fun set(v: String, color: Int, name: String? = null) { value.put(v); value.setTextColor(color); if (name != null) nm.put(name) }
}

/** Sección vacía, con una frase que dice qué hacer. */
fun Context.emptyBox(text: String): TextView = label(text, 15f, Col.MUTE).apply {
    background = rounded(Color.TRANSPARENT, dp(18).toFloat(), dp(1), Col.LINE)
    setPadding(dp(18), dp(22), dp(18), dp(22))
    gravity = Gravity.CENTER
    layoutParams = ViewGroup.MarginLayoutParams(MATCH, WRAP)
}
