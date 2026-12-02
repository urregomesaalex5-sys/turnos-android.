package com.hieloeterno.turnos

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.SpannableString
import android.text.Spanned
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Colores de la app. */
object Col {
    val RED = Color.parseColor("#D62A1E")
    val RED_SOFT = Color.parseColor("#FDE9E7")
    val INK = Color.parseColor("#18191B")
    val MUTE = Color.parseColor("#686B70")
    val BG = Color.parseColor("#F4F4F2")
    val CARD = Color.WHITE
    val LINE = Color.parseColor("#E2E2DE")
    val OK = Color.parseColor("#1F7A4A")
    val WARN = Color.parseColor("#E09A00")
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
    ms > TurnStore.LIMIT_MS -> Col.RED
    ms > TurnStore.LIMIT_MS * 2 / 3 -> Col.WARN
    else -> Col.OK
}

/** Colores como en el reporte: verde desde 90 %, amarillo desde 75 %, rojo abajo. */
fun levelColor(pct: Double?): Int = when {
    pct == null -> Col.MUTE
    pct >= 90 -> Col.OK
    pct >= 75 -> Col.WARN
    else -> Col.RED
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

fun Context.btn(text: CharSequence, bg: Int, fg: Int, onClick: () -> Unit): Button =
    Button(this).apply {
        this.text = text
        isAllCaps = false
        setTextColor(fg)
        textSize = 15f
        typeface = Typeface.DEFAULT_BOLD
        background = rounded(bg, dp(10).toFloat())
        minWidth = 0; minimumWidth = 0
        minHeight = dp(44); minimumHeight = dp(44)
        setPadding(dp(14), 0, dp(14), 0)
        stateListAnimator = null
        setOnClickListener { onClick() }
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
