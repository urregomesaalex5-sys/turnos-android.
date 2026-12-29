package com.hieloeterno.turnos

import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Colores. Verde, amarillo y rojo hablan del tiempo de espera; las letras y pestañas tienen
 * los suyos en [Paleta], y lo que se puede tocar va en morado ([Col.ACC]).
 */
object Col {
    private fun c(s: String) = Color.parseColor(s)
    private fun pick(light: Int, dark: Int) = if (Theme.dark) dark else light

    /** Rojo de la marca: ícono y burbuja. */
    val RED = c("#D6281B")
    val DARK_INK = c("#15171C")
    /** Fondo nocturno del encabezado, igual en los dos modos. */
    val NIGHT = c("#15181F")
    val NIGHT_SOFT = c("#262B36")
    val NIGHT_MUTE = c("#A9B0BE")

    private val bgL = c("#F4EEFF"); private val bgD = c("#130C20")
    private val cardD = c("#211833")
    private val fieldL = c("#ECE4FB"); private val fieldD = c("#33284E")
    private val lineL = c("#E0D6F2"); private val lineD = c("#3E325C")
    private val inkL = c("#21163A"); private val inkD = c("#F6F1FF")
    private val muteL = c("#665C80"); private val muteD = c("#B3A8CC")

    /** Morado de los botones y de lo que está escogido. */
    val ACC = c("#7A3FF2")
    val ACC_TEXT get() = pick(ACC, c("#C4A6FF"))
    val ACC_SOFT get() = pick(c("#C9B4FA"), c("#54417F"))
    val BG get() = pick(bgL, bgD)
    val CARD get() = pick(Color.WHITE, cardD)
    val FIELD get() = pick(fieldL, fieldD)
    val LINE get() = pick(lineL, lineD)
    val INK get() = pick(inkL, inkD)
    val MUTE get() = pick(muteL, muteD)
    /** Lo que va escrito encima de un fondo INK. */
    val ON_INK get() = pick(Color.WHITE, inkL)

    // Estados: versión para texto (contraste alto) y versión para rellenos.
    private val okL = c("#17723F"); private val okD = c("#58D394")
    private val warnL = c("#9A5F00"); private val warnD = c("#FFC74A")
    private val badL = c("#BE1D12"); private val badD = c("#FF8A7E")
    val OK get() = pick(okL, okD)
    val WARN get() = pick(warnL, warnD)
    val BAD get() = pick(badL, badD)
    val OK_FILL get() = pick(c("#23A05F"), c("#3DBE7D"))
    val OK2_FILL get() = pick(c("#8ACBA5"), c("#2A7D54"))
    val WARN_FILL get() = c("#F5B324")
    val BAD_FILL get() = pick(RED, c("#E5483B"))
    val BAD_SOFT get() = pick(c("#FCE9E7"), c("#3A1F1E"))
    val WARN_SOFT get() = pick(c("#FFF4D9"), c("#362B14"))
    val OK_SOFT get() = pick(c("#E3F4EA"), c("#173226"))
}

/** Tipografía Barlow (inspirada en letreros y placas): se lee bien de lejos y de pie. */
object Type {
    private val cache = arrayOfNulls<Typeface>(4)
    private val res = intArrayOf(R.font.barlow_regular, R.font.barlow_medium, R.font.barlow_semibold, R.font.barlow_bold)
    fun get(ctx: Context, w: Int): Typeface = cache[w] ?: (try { ctx.resources.getFont(res[w]) } catch (e: Exception) {
        if (w >= 2) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }).also { cache[w] = it }
}
const val REG = 0
const val MED = 1
const val SEMI = 2
const val BOLD = 3

private val esCO = Locale("es", "CO")
private val fmt = SimpleDateFormat("h:mm", esCO)
private val fmtA = SimpleDateFormat("a", Locale.US)
fun hm(t: Long): String = fmt.format(Date(t)) + if (fmtA.format(Date(t)).startsWith("A", true)) "\u00A0a.\u00A0m." else "\u00A0p.\u00A0m."

private val clockFmt = SimpleDateFormat("h:mm:ss", esCO)
fun clock(t: Long): String = clockFmt.format(Date(t))

fun hourText(h: Int) = when {
    h == 0 -> "12 a. m."
    h < 12 -> "$h a. m."
    h == 12 -> "12 m."
    else -> "${h - 12} p. m."
}

/** Minutos cumplidos (no se redondea hacia arriba: 14:50 son 14 min, todavía a tiempo). */
fun dur(ms: Long): String {
    val m = (ms.coerceAtLeast(0) / 60_000L).toInt()
    return when {
        m < 1 -> "<1 min"
        m < 60 -> "$m min"
        else -> "${m / 60} h ${m % 60} min"
    }
}

private fun byWait(ms: Long, ok: Int, warn: Int, bad: Int) = when {
    ms > TurnStore.LIMIT_MS -> bad
    ms >= Alerts.WARN_MS -> warn
    else -> ok
}
/** Verde hasta 10 min, amarillo de 10 a 15, rojo desde que se vence. */
fun waitColor(ms: Long): Int = byWait(ms, Col.OK, Col.WARN, Col.BAD)
fun waitFill(ms: Long): Int = byWait(ms, Col.OK_FILL, Col.WARN_FILL, Col.BAD_FILL)

/** Colores como en el reporte: verde desde 90 %, amarillo desde 60 %, rojo abajo. */
fun levelColor(pct: Double?): Int = when {
    pct == null -> Col.MUTE
    pct >= 90 -> Col.OK
    pct >= 60 -> Col.WARN
    else -> Col.BAD
}
fun levelFill(pct: Double?): Int = when {
    pct == null -> Col.LINE
    pct >= 90 -> Col.OK_FILL
    pct >= 60 -> Col.WARN_FILL
    else -> Col.BAD_FILL
}

fun pctText(pct: Double?): String = if (pct == null) "– %" else String.format(esCO, "%.2f\u00A0%%", pct)

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
/** Ancho de la pantalla en dp. */
val Context.widthDp: Int get() = resources.configuration.screenWidthDp
/** Pantalla angosta o letra del sistema muy grande: los textos van en su versión corta. */
val Context.tight: Boolean get() = widthDp / resources.configuration.fontScale < 345

fun rounded(color: Int, radius: Float, stroke: Int = 0, strokeColor: Int = 0): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
        if (stroke > 0) setStroke(stroke, strokeColor)
    }

/** Fondo con onda al tocar. */
fun Context.touch(color: Int, radiusDp: Int, stroke: Int = 0, strokeColor: Int = 0): Drawable {
    val r = dp(radiusDp).toFloat()
    val wave = if (Color.luminance(color) > 0.4f || Color.alpha(color) < 40 && !Theme.dark) Color.argb(36, 0, 0, 0) else Color.argb(50, 255, 255, 255)
    return RippleDrawable(ColorStateList.valueOf(wave), rounded(color, r, stroke, strokeColor), rounded(Color.WHITE, r))
}

/** Tarjeta: plana, sin sombra; se separa del fondo por color. */
fun View.soft(radiusDp: Int = 20, fill: Int = Col.CARD) {
    background = rounded(fill, context.dp(radiusDp).toFloat())
}

fun Context.column(pad: Int = 0): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    if (pad > 0) setPadding(dp(pad), dp(pad), dp(pad), dp(pad))
}
fun Context.row(): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL
    gravity = Gravity.CENTER_VERTICAL
}

/** Tarjeta con título. */
fun Context.cardBox(title: String, help: String? = null, ic: Int = 0, color: Int = Col.ACC): LinearLayout = column(18).apply {
    soft(24)
    val t = label(title, 19f, Col.INK, BOLD)
    if (ic == 0) addView(t) else addView(row().apply {
        addView(badge(ic, color))
        addView(t, lp(0, WRAP, 1f).apply { marginStart = dp(12) })
    })
    if (help != null) addView(label(help, 14f, Col.MUTE).apply { setPadding(0, dp(3), 0, 0) })
}

/** Ícono blanco sobre un cuadrito de color. */
fun Context.badge(ic: Int, color: Int, size: Int = 38): View = FrameLayout(this).apply {
    background = gradient(intArrayOf(mix(color, Color.WHITE, 0.22f), color)).apply { cornerRadius = dp(size * 3 / 10).toFloat() }
    addView(icon(ic, Color.WHITE, size * 6 / 10), flp(dp(size * 6 / 10), dp(size * 6 / 10), Gravity.CENTER))
    layoutParams = LinearLayout.LayoutParams(dp(size), dp(size))
}

fun Context.label(text: CharSequence, size: Float, color: Int = Col.INK, weight: Int = REG): TextView =
    TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        typeface = Type.get(context, weight)
        // Números del mismo ancho: los tiempos no "bailan" al cambiar.
        fontFeatureSettings = "tnum"
        includeFontPadding = false
        if (size <= 16f) setLineSpacing(0f, 1.18f)
    }

fun Context.icon(res: Int, color: Int, sizeDp: Int = 22): ImageView = ImageView(this).apply {
    setImageResource(res)
    imageTintList = ColorStateList.valueOf(color)
    layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
}

/** Botón redondo de solo ícono, con zona de toque de 48 dp. */
fun Context.iconBtn(res: Int, desc: String, color: Int = Col.MUTE, bg: Int = Color.TRANSPARENT, onClick: () -> Unit): ImageView =
    ImageView(this).apply {
        setImageResource(res)
        imageTintList = ColorStateList.valueOf(color)
        scaleType = ImageView.ScaleType.CENTER
        contentDescription = desc
        background = context.touch(bg, 24)
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        pressFeedback(this)
        setOnClickListener { it.tap(); onClick() }
    }

fun View.tap() { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }

fun Context.btn(text: CharSequence, bg: Int, fg: Int, size: Float = 16f, onClick: () -> Unit): Button =
    Button(this).apply {
        this.text = text
        isAllCaps = false
        setTextColor(fg)
        textSize = size
        typeface = Type.get(context, SEMI)
        letterSpacing = 0f
        fontFeatureSettings = "tnum"
        includeFontPadding = false
        background = context.touch(bg, 14)
        minWidth = 0; minimumWidth = 0
        minHeight = dp(48); minimumHeight = dp(48)
        setPadding(dp(18), 0, dp(18), 0)
        stateListAnimator = null
        pressFeedback(this)
        setOnClickListener { it.tap(); onClick() }
    }

/** Botón principal, secundario y opción que se prende o apaga. */
fun Context.mainBtn(text: CharSequence, color: Int = Col.ACC, onClick: () -> Unit) = btn(text, color, Color.WHITE, 17f, onClick).apply {
    background = chunky(color, 16)
    minHeight = dp(54); minimumHeight = dp(54)
    setPadding(dp(18), 0, dp(18), dp(4))
}
fun Context.softBtn(text: CharSequence, onClick: () -> Unit) = btn(text, Col.FIELD, Col.INK, onClick = onClick)
fun Context.chip(text: CharSequence, on: Boolean, base: Int = Col.FIELD, onClick: () -> Unit) =
    btn(text, if (on) Col.ACC else base, if (on) Color.WHITE else Col.INK, 15f, onClick).apply {
        setPadding(dp(16), 0, dp(16), 0)
        isSelected = on
    }

/** Al tocar, el botón se hunde un poco; al soltar vuelve. */
@SuppressLint("ClickableViewAccessibility")
fun pressFeedback(v: View, depth: Float = 0.96f) {
    v.setOnTouchListener { view, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> view.animate().scaleX(depth).scaleY(depth).setDuration(60).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.animate().scaleX(1f).scaleY(1f)
                .setInterpolator(OvershootInterpolator(2f)).setDuration(200).start()
        }
        false
    }
}

/** Selector de una sola opción (Auto · Claro · Oscuro, metas, pestañas). */
class Segment(ctx: Context, base: Int = Col.FIELD, private val onPick: (Int) -> Unit) : LinearLayout(ctx) {
    private var options: List<String> = emptyList()
    private var sel = -1
    var size = 15f
    init {
        orientation = HORIZONTAL
        background = rounded(base, ctx.dp(14).toFloat())
        setPadding(ctx.dp(4), ctx.dp(4), ctx.dp(4), ctx.dp(4))
    }
    fun set(opts: List<String>, selected: Int) {
        if (opts.size != options.size) {
            removeAllViews()
            opts.forEachIndexed { i, _ ->
                addView(TextView(context).apply {
                    gravity = Gravity.CENTER
                    textSize = size
                    fontFeatureSettings = "tnum"
                    includeFontPadding = false
                    maxLines = 1
                    minHeight = context.dp(42)
                    setPadding(context.dp(4), 0, context.dp(4), 0)
                    setOnClickListener { it.tap(); onPick(i) }
                }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            }
            sel = -2
        }
        opts.forEachIndexed { i, s ->
            val tv = getChildAt(i) as TextView
            if (tv.text != s) tv.text = s
            if (sel != selected) {
                val on = i == selected
                tv.isSelected = on
                tv.typeface = Type.get(context, if (on) SEMI else MED)
                tv.setTextColor(if (on) Color.WHITE else Col.INK)
                if (on && sel >= 0) tv.pop(1.08f)
                tv.background = context.touch(if (on) Col.ACC else Color.TRANSPARENT, 11)
            }
        }
        options = opts
        sel = selected
    }
}

/** Fila de opciones que se puede correr de lado. */
class ChipRow(ctx: Context, private val base: Int = Col.FIELD) : HorizontalScrollView(ctx) {
    private val box = ctx.row()
    private var key: Any? = null
    init { isHorizontalScrollBarEnabled = false; addView(box); clipToPadding = false }
    fun set(items: List<Pair<String, Boolean>>, onPick: (Int) -> Unit) {
        if (key == items) return
        key = items
        box.removeAllViews()
        items.forEachIndexed { i, (t, on) ->
            box.addView(context.chip(t, on, base) { onPick(i) }, lp(WRAP, WRAP).apply { marginEnd = context.dp(8) })
        }
    }
}

/** Campo de texto con fondo suave. */
fun Context.field(hint: String, type: Int = InputType.TYPE_CLASS_NUMBER): EditText = EditText(this).apply {
    this.hint = hint
    inputType = type
    textSize = 17f
    typeface = Type.get(context, MED)
    setTextColor(Col.INK)
    setHintTextColor(Col.MUTE)
    background = rounded(Col.FIELD, dp(14).toFloat())
    minHeight = dp(48); minimumHeight = dp(48)
    setPadding(dp(14), 0, dp(14), 0)
    isSingleLine = true
}

/** Ventanas de aviso en claro u oscuro, según el modo de la app. */
fun Context.dialog(): AlertDialog.Builder = AlertDialog.Builder(
    this,
    if (Theme.dark) android.R.style.Theme_DeviceDefault_Dialog_Alert
    else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
)

/** Un circulito que gira, para "cargando". */
fun Context.spinner(sizeDp: Int = 18, color: Int = Col.INK): ProgressBar = ProgressBar(this).apply {
    isIndeterminate = true
    indeterminateTintList = ColorStateList.valueOf(color)
    layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
}

/** Lista que se puede bajar, pero que nunca crece más de [maxH] píxeles. */
class MaxScroll(ctx: Context) : ScrollView(ctx) {
    var maxH = Int.MAX_VALUE
    override fun onMeasure(w: Int, h: Int) {
        val own = if (MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED) Int.MAX_VALUE else MeasureSpec.getSize(h)
        super.onMeasure(w, MeasureSpec.makeMeasureSpec(minOf(own, maxH), MeasureSpec.AT_MOST))
    }
}

/** Texto corto del cálculo de espera. */
fun estimateLines(e: Estimate): Pair<String, String> {
    val exact = when {
        e.exactMin != null -> "Cálculo exacto: ${e.exactMin} min"
        e.recentAvgMin != null -> "Cálculo exacto: ${e.recentAvgMin} min, por la espera reciente"
        else -> "Todavía no hay datos de hoy; se parte de 10 min"
    }
    val detail = buildString {
        append(when (e.ahead) { 0 -> "Nadie adelante"; 1 -> "1 turno adelante"; else -> "${e.ahead} turnos adelante" })
        e.intervalMin?.let { append(" · cada puesto en la fila toma ${String.format(esCO, "%.1f", it)} min") }
        e.recentAvgMin?.let { append(" · espera reciente ${it} min") }
    }
    return Pair(exact, detail)
}

fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)
fun flp(w: Int, h: Int, g: Int = Gravity.TOP or Gravity.START) = FrameLayout.LayoutParams(w, h, g)
fun ViewGroup.MarginLayoutParams.top(px: Int) = apply { topMargin = px }
fun LinearLayout.gap(h: Int) = addView(View(context), lp(1, context.dp(h)))
const val MATCH = LinearLayout.LayoutParams.MATCH_PARENT
const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT
