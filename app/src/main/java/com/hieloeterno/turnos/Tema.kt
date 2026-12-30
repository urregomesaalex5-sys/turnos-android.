package com.hieloeterno.turnos

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.provider.Settings
import android.view.View
import kotlin.math.sin

/** Apariencia: claro u oscuro, y la decoración del día (ver [Decos]). */
object Theme {
    private const val KEY = "deco"
    private const val KEY_DARK = "oscuro" // "auto" (según el celular), "on", "off"
    /** La decoración puesta, o null si va sin adornos. */
    var deco: Deco? = null
        private set
    val nieve get() = deco?.nieve == true
    val gorro get() = deco?.gorro ?: Gorro.NINGUNO
    var dark = false
        private set

    val GOLD = Color.parseColor("#E8B94A")
    /** La burbuja se entera aquí cuando cambia la apariencia. */
    var onChange: (() -> Unit)? = null

    fun load(ctx: Context) {
        val sp = ctx.getSharedPreferences("turnos", Context.MODE_PRIVATE)
        deco = when (val m = decoMode(ctx)) {
            "off" -> null
            "auto" -> Decos.para(java.time.LocalDate.now())
            else -> Decos.byId(m) ?: Decos.para(java.time.LocalDate.now())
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

    /** "auto", "off" o el id de una decoración escogida a mano. */
    fun decoMode(ctx: Context): String {
        val sp = ctx.getSharedPreferences("turnos", Context.MODE_PRIVATE)
        // Antes solo había Navidad: quien la tenía apagada sigue sin decoración
        return sp.getString(KEY, null) ?: if (sp.getString("navidad", "auto") == "off") "off" else "auto"
    }

    fun setDeco(ctx: Context, mode: String) {
        ctx.getSharedPreferences("turnos", Context.MODE_PRIVATE).edit().putString(KEY, mode).apply()
        load(ctx)
        onChange?.invoke()
    }

    /** Al cambiar de día puede tocar otra decoración. Devuelve true si cambió. */
    fun refresh(ctx: Context): Boolean {
        val old = deco
        load(ctx)
        if (old === deco) return false
        onChange?.invoke()
        return true
    }

    /** Respeta "quitar animaciones" de Android. */
    fun animationsOn(ctx: Context): Boolean = try {
        Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    } catch (e: Exception) { true }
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
        val hat = Theme.gorro
        val low = hat != Gorro.NINGUNO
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
        ring.color = if (Theme.deco != null && text.isEmpty()) Theme.GOLD else Color.argb(60, 255, 255, 255)
        c.drawCircle(cx, cy, rr, ring)
        if (text.isNotEmpty()) {
            ring.color = when (state) { 2 -> Color.parseColor("#FF5B4C"); 1 -> Color.parseColor("#FFC74A"); else -> Color.parseColor("#58D394") }
            c.drawArc(RectF(cx - rr, cy - rr, cx + rr, cy + rr), -90f, 360f * progress.coerceIn(0.02f, 1f), false, ring)
        }

        // Número (o un + cuando no hay nadie)
        if (text.isEmpty()) {
            val a = 8 * d
            val y = cy + if (low) 4 * d else 0f
            c.drawLine(cx - a, y, cx + a, y, plus); c.drawLine(cx, y - a, cx, y + a, plus)
        } else {
            txt.color = if (state == 2) Col.RED else Color.WHITE
            c.drawText(text, cx, cy + (if (low) 4 * d else 0f) - (txt.descent() + txt.ascent()) / 2, txt)
        }

        c.save(); c.rotate(-10f, cx, cy); Dibujo.gorro(c, hat, cx, cy - outer * 0.8f, outer * 3.1f); c.restore()
    }
}
