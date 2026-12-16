package com.hieloeterno.turnos

import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Colores de la app. Cambian solos entre modo claro y oscuro (Theme.dark). */
object Col {
    /** El rojo de la marca: botones y burbuja (igual en claro y oscuro). */
    val RED = Color.parseColor("#D62A1E")
    /** Texto muy oscuro fijo (para sobre fondos amarillos o pasteles). */
    val DARK_INK = Color.parseColor("#18191B")

    private val INK_L = Color.parseColor("#18191B");  private val INK_D = Color.parseColor("#ECECEF")
    private val MUTE_L = Color.parseColor("#686B70"); private val MUTE_D = Color.parseColor("#A3A7AF")
    private val BG_L = Color.parseColor("#F4F4F2");   private val BG_D = Color.parseColor("#121316")
    private val CARD_D = Color.parseColor("#1E2025")
    private val LINE_L = Color.parseColor("#E2E2DE"); private val LINE_D = Color.parseColor("#30343B")
    private val EDGE_L = Color.parseColor("#ECECE8")
    private val OK_L = Color.parseColor("#1F7A4A");   private val OK_D = Color.parseColor("#3DC27F")
    private val WARN_L = Color.parseColor("#E09A00"); private val WARN_D = Color.parseColor("#F2B632")
    private val BAD_D = Color.parseColor("#FF6A5E")
    private val HEAD_D = Color.parseColor("#A8231A")
    private val REDSOFT_L = Color.parseColor("#FDE9E7"); private val REDSOFT_D = Color.parseColor("#3A2321")
    private val GREENSOFT_L = Color.parseColor("#E4F2E9"); private val GREENSOFT_D = Color.parseColor("#1F3A2B")
    private val STRONG_D = Color.parseColor("#454952")

    val INK get() = if (Theme.dark) INK_D else INK_L
    val MUTE get() = if (Theme.dark) MUTE_D else MUTE_L
    val BG get() = when { Theme.dark -> BG_D; Theme.xmas -> Theme.SNOW_BG; else -> BG_L }
    val CARD get() = if (Theme.dark) CARD_D else Color.WHITE
    val LINE get() = if (Theme.dark) LINE_D else LINE_L
    /** Borde casi invisible de las tarjetas en modo claro (la sombra hace el resto). */
    val EDGE get() = EDGE_L
    val OK get() = if (Theme.dark) OK_D else OK_L
    val WARN get() = if (Theme.dark) WARN_D else WARN_L
    /** Rojo para texto y barras: más claro en oscuro para que se lea. */
    val BAD get() = if (Theme.dark) BAD_D else RED
    /** Fondo del encabezado y de la barra fija de arriba. */
    val HEAD get() = if (Theme.dark) HEAD_D else RED
    val RED_SOFT get() = if (Theme.dark) REDSOFT_D else REDSOFT_L
    val GREEN_SOFT get() = if (Theme.dark) GREENSOFT_D else GREENSOFT_L
    /** Fondo de los botones "fuertes" (antes negros): gris en oscuro. */
    val BTN_STRONG get() = if (Theme.dark) STRONG_D else INK_L
    /** Fondo del panel de la burbuja. */
    val PANEL get() = if (Theme.dark) CARD_D else if (Theme.xmas) Theme.SNOW_BG else Color.WHITE
}

private val fmt = SimpleDateFormat("h:mm a", Locale("es", "CO"))
fun hm(t: Long): String = fmt.format(Date(t))

fun dur(ms: Long): String {
    val m = Math.round(ms / 60000.0).toInt()
    return when {
        m < 1 -> "<1 min"
        m < 60 -> "$m min"
        else -> "${m / 60} h ${m % 60} min"
    }
}

/** Verde < 10 min, amarillo 10–15, rojo desde 15. */
fun waitColor(ms: Long): Int = when {
    ms > TurnStore.LIMIT_MS -> Col.BAD
    ms > TurnStore.LIMIT_MS * 2 / 3 -> Col.WARN
    else -> Col.OK
}

/** Colores como en el reporte: verde desde 90 %, amarillo desde 60 %, rojo abajo. */
fun levelColor(pct: Double?): Int = when {
    pct == null -> Col.MUTE
    pct >= 90 -> Col.OK
    pct >= 60 -> Col.WARN
    else -> Col.BAD
}

fun pctText(pct: Double?): String = if (pct == null) "– %" else String.format(Locale("es", "CO"), "%.2f %%", pct)

fun levelDetail(l: Level): String =
    "≤5 min: ${l.upTo5} · 5–10: ${l.upTo10} · 10–15: ${l.upTo15} · +15: ${l.over15}"

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

fun rounded(color: Int, radius: Float, stroke: Int = 0, strokeColor: Int = 0): GradientDrawable =
    GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius
        if (stroke > 0) setStroke(stroke, strokeColor)
    }

/** Tarjeta suave: esquinas redondas y sombra leve (en claro) o borde fino (en oscuro). */
fun View.soft(radiusDp: Int = 16, fill: Int = Col.CARD) {
    val r = context.dp(radiusDp).toFloat()
    background = rounded(fill, r, context.dp(1), if (Theme.dark) Col.LINE else Col.EDGE)
    elevation = if (Theme.dark) 0f else context.dp(3).toFloat()
}

/** En modo oscuro, que los campos de texto se lean (la app usa el tema claro de Android). */
fun EditText.styled(): EditText {
    if (Theme.dark) {
        setTextColor(Col.INK)
        setHintTextColor(Col.MUTE)
        backgroundTintList = ColorStateList.valueOf(Col.MUTE)
    }
    return this
}

/** Ventanas de aviso en claro u oscuro, según el modo de la app. */
fun Context.dialog(): AlertDialog.Builder = AlertDialog.Builder(
    this,
    if (Theme.dark) android.R.style.Theme_DeviceDefault_Dialog_Alert
    else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert
)

/** Lista desplegable con los colores de la app. */
class SpinAdapter(ctx: Context, items: List<String>) :
    ArrayAdapter<String>(ctx, android.R.layout.simple_spinner_item, items) {
    init { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
        (super.getView(position, convertView, parent) as TextView).apply { setTextColor(Col.INK) }
    override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View =
        (super.getDropDownView(position, convertView, parent) as TextView).apply {
            setTextColor(Col.INK)
            setBackgroundColor(Col.CARD)
        }
}

fun Context.btn(text: CharSequence, bg: Int, fg: Int, onClick: () -> Unit): Button =
    Button(this).apply {
        this.text = text
        isAllCaps = false
        setTextColor(fg)
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        background = rounded(if (bg == Col.INK) Col.BTN_STRONG else bg, dp(12).toFloat())
        minWidth = 0; minimumWidth = 0
        minHeight = dp(44); minimumHeight = dp(44)
        setPadding(dp(14), 0, dp(14), 0)
        stateListAnimator = null
        pressFeedback(this)
        setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            onClick()
        }
    }

/** Al tocar: el botón se hunde y se oscurece un poco; al soltar vuelve con rebote. */
@SuppressLint("ClickableViewAccessibility")
fun pressFeedback(v: View) {
    v.setOnTouchListener { view, e ->
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> view.animate().scaleX(0.92f).scaleY(0.92f).alpha(0.75f)
                .setDuration(70).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> view.animate().scaleX(1f).scaleY(1f).alpha(1f)
                .setInterpolator(OvershootInterpolator(3f)).setDuration(220).start()
        }
        false
    }
}

/** Un circulito que gira, para "cargando". */
fun Context.spinner(sizeDp: Int = 18, color: Int = Col.RED): ProgressBar =
    ProgressBar(this).apply {
        isIndeterminate = true
        indeterminateTintList = ColorStateList.valueOf(color)
        layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    }

private val clockFmt = SimpleDateFormat("h:mm:ss a", Locale("es", "CO"))
fun clock(t: Long): String = clockFmt.format(Date(t))

/** Texto corto del cálculo de espera. */
fun estimateLines(e: Estimate): Pair<String, String> {
    val exact = when {
        e.exactMin != null -> "Exacto: ~${e.exactMin} min"
        e.recentAvgMin != null -> "Exacto: ~${e.recentAvgMin} min (por la espera reciente)"
        else -> "Exacto: aún no hay datos de hoy"
    }
    val detail = buildString {
        append(if (e.ahead == 1) "1 turno delante" else "${e.ahead} turnos delante")
        e.intervalMin?.let { append(" · se llama uno cada ${String.format(Locale("es", "CO"), "%.1f", it)} min") }
        e.recentAvgMin?.let { append(" · espera reciente ${it} min") }
    }
    return Pair(exact, detail)
}

fun Context.label(text: CharSequence, size: Float, color: Int = Col.INK, bold: Boolean = false): TextView =
    TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

/** Texto de tecla: letra grande arriba y una línea pequeña abajo. */
fun keyText(letter: String, small: String): CharSequence {
    val s = SpannableString("$letter\n$small")
    s.setSpan(RelativeSizeSpan(2.2f), 0, letter.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    s.setSpan(StyleSpan(Typeface.BOLD), 0, letter.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    s.setSpan(RelativeSizeSpan(0.8f), letter.length + 1, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    return s
}

/** Barra que se llena hasta el límite de 15 minutos. */
fun Context.waitBar(ms: Long): LinearLayout {
    val p = (ms.toFloat() / TurnStore.LIMIT_MS).coerceIn(0.02f, 1f)
    return LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        weightSum = 1f
        background = rounded(Col.LINE, dp(3).toFloat())
        addView(View(context).apply {
            background = rounded(waitColor(ms), dp(3).toFloat())
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, p))
    }
}

fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)
const val MATCH = LinearLayout.LayoutParams.MATCH_PARENT
const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT
