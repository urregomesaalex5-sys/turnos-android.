package com.hieloeterno.turnos

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor

// ======================= 1. Alerta antes de los 15 minutos =======================

/**
 * Solo dos avisos por turno: amarillo cuando le faltan 5 minutos (10 min de espera)
 * y rojo cuando se vence (más de 15 min). Cada uno vibra una sola vez.
 */
object Alerts {
    const val WARN_MS = TurnStore.LIMIT_MS - 5 * 60_000L
    private val stageOf = mutableMapOf<String, Int>()

    /** 0 = bien, 1 = faltan 5 min o menos, 2 = vencido. */
    fun stage(t: Turn, now: Long): Int {
        val w = now - t.created
        return when {
            w > TurnStore.LIMIT_MS -> 2
            w >= WARN_MS -> 1
            else -> 0
        }
    }

    fun warning(now: Long = TurnStore.now()) = TurnStore.waiting.filter { stage(it, now) == 1 }
    fun overdue(now: Long = TurnStore.now()) = TurnStore.waiting.filter { stage(it, now) == 2 }

    /** Vibra cuando un turno pasa a amarillo o a rojo. Devuelve true si hubo aviso nuevo. */
    fun check(ctx: Context): Boolean {
        val now = TurnStore.now()
        val ids = TurnStore.waiting.map { it.id }.toSet()
        stageOf.keys.retainAll(ids)
        var newStage = 0
        for (t in TurnStore.waiting) {
            val st = stage(t, now)
            if (st > (stageOf[t.id] ?: 0)) {
                stageOf[t.id] = st
                newStage = maxOf(newStage, st)
            }
        }
        if (newStage > 0) buzz(ctx, newStage)
        return newStage > 0
    }

    private fun buzz(ctx: Context, st: Int) {
        try {
            val v: Vibrator? = if (Build.VERSION.SDK_INT >= 31)
                (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            else @Suppress("DEPRECATION") (ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)
            // Amarillo: una vibración corta. Vencido: dos largas.
            val pattern = if (st == 1) longArrayOf(0, 250) else longArrayOf(0, 450, 200, 450)
            v?.vibrate(VibrationEffect.createWaveform(pattern, -1))
        } catch (_: Exception) {}
    }

    /** Texto del aviso y si es rojo (vencido) o amarillo; null si no hay nada que avisar. */
    fun banner(now: Long = TurnStore.now()): Pair<String, Boolean>? {
        val red = overdue(now)
        val yellow = warning(now)
        if (red.isNotEmpty()) {
            val codes = red.take(4).joinToString(", ") { it.code } + if (red.size > 4) "…" else ""
            return Pair(if (red.size == 1) "Vencido: $codes pasó los 15 min" else "Vencidos: $codes pasaron los 15 min", true)
        }
        if (yellow.isNotEmpty()) {
            val first = yellow.first()
            val left = ((TurnStore.LIMIT_MS - (now - first.created)) / 60_000L + 1).coerceIn(1, 5)
            val more = if (yellow.size > 1) " (y ${yellow.size - 1} más)" else ""
            return Pair((if (left == 1L) "A ${first.code} le falta 1 min$more" else "A ${first.code} le faltan $left min$more"), false)
        }
        return null
    }
}

// ======================= 2. Meta del día =======================

object Goal {
    private const val KEY = "meta"
    val options = listOf(80, 85, 90, 95)

    fun get(ctx: Context): Int =
        ctx.getSharedPreferences("turnos", Context.MODE_PRIVATE).getInt(KEY, 90)

    fun set(ctx: Context, v: Int) {
        ctx.getSharedPreferences("turnos", Context.MODE_PRIVATE).edit().putInt(KEY, v).apply()
    }

    /** Frase corta: cuántos a tiempo faltan para la meta, o cuántos tardes se pueden permitir. */
    fun text(level: Level, goal: Int): String {
        val g = goal / 100.0
        val ok = level.ok
        val total = level.total
        if (total == 0) return "Todavía no hay turnos llamados."
        val pct = ok * 100.0 / total
        return if (pct + 1e-9 >= goal) {
            // ok / (total + m) >= g  →  m <= ok/g − total
            val m = floor(ok / g - total + 1e-9).toInt()
            when {
                goal == 100 -> "Vas perfecto: ningún turno puede pasar de 15 min."
                m <= 0 -> "Vas justo: el próximo vencido te baja de $goal\u00A0%."
                m == 1 -> "Cumples el $goal\u00A0% y aguantas 1 vencido más."
                else -> "Cumples el $goal\u00A0% y aguantas $m vencidos más."
            }
        } else {
            if (goal >= 100) return "Hoy ya no se puede llegar a 100 %."
            // (ok + n) / (total + n) >= g  →  n >= (g·total − ok) / (1 − g)
            val n = ceil((g * total - ok) / (1 - g) - 1e-9).toInt().coerceAtLeast(1)
            (if (n == 1) "Falta 1 turno a tiempo para llegar a $goal\u00A0%." else "Faltan $n turnos seguidos a tiempo para llegar a $goal\u00A0%.")
        }
    }
}

// ======================= Meta del mes =======================

object MonthGoal {
    private const val KEY = "metaMes"
    val options = listOf(75, 80, 85, 90)
    private val es = Locale("es", "CO")

    fun get(ctx: Context): Int =
        ctx.getSharedPreferences("turnos", Context.MODE_PRIVATE).getInt(KEY, 80)

    fun set(ctx: Context, v: Int) {
        ctx.getSharedPreferences("turnos", Context.MODE_PRIVATE).edit().putInt(KEY, v).apply()
    }

    fun monthName(ym: String): String = try {
        SimpleDateFormat("MMMM", es).format(SimpleDateFormat("yyyy-MM", Locale.US).parse(ym)!!)
            .replaceFirstChar { it.uppercase() }
    } catch (e: Exception) { ym }

    /** "Diciembre va en 76,99 % (1.706 de 2.216)" y lo que falta para la meta. */
    fun text(ym: String, goal: Int): Pair<String, String> {
        val m = TurnStore.monthSum(ym)
        val name = monthName(ym)
        if (m.total == 0) return Pair("$name: todavía no hay datos.", "")
        val head = "$name va en ${pctText(m.pct)} (${fmtN(m.ok)} de ${fmtN(m.total)} a tiempo)"
        val g = goal / 100.0
        val pct = m.ok * 100.0 / m.total
        val tail = if (pct + 1e-9 >= goal) {
            val k = floor(m.ok / g - m.total + 1e-9).toInt()
            if (k <= 0) "Vas justo en la meta de $goal\u00A0%: el próximo vencido te baja."
            else "Vas por encima de $goal\u00A0%: el mes aguanta hasta ${fmtN(k)} turnos vencidos."
        } else {
            val n = ceil((g * m.total - m.ok) / (1 - g) - 1e-9).toInt().coerceAtLeast(1)
            "Para cerrar el mes en $goal\u00A0% faltan ${fmtN(n)} turnos seguidos a tiempo."
        }
        return Pair(head, tail)
    }

    fun fmtN(n: Int): String = String.format(es, "%,d", n).replace(',', '.')
}

// ======================= 4. Resumen para la jefe =======================

object Summary {
    private val iso = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun build(d: DayData, goal: Int, isToday: Boolean, official: DaySum? = null): String {
        val lv = TurnStore.levelOf(d.turns, d.baseTotal, d.baseOk, d.baseAt)
        val fecha = try {
            SimpleDateFormat("EEEE d 'de' MMMM", Locale("es", "CO")).format(iso.parse(d.date)!!)
        } catch (e: Exception) { d.date }
        if (official != null) return "*Resumen de turnos – $fecha*\n\n" +
            "Nivel de servicio: *${pctText(official.pct)}*\n" +
            "Turnos: ${official.total} (${official.ok} con 15 min o menos, ${official.total - official.ok} vencidos)\n" +
            "Datos del reporte oficial."
        val avg = TurnStore.avgWait(d.turns.filter { val c = it.called; c != null && c > d.baseAt })
        val maxW = d.turns.mapNotNull { t -> t.called?.let { it - t.created } }.maxOrNull()
        val cal = Calendar.getInstance()
        val peak = d.turns.groupBy { cal.timeInMillis = it.created; cal.get(Calendar.HOUR_OF_DAY) }
            .maxByOrNull { it.value.size }
        val sb = StringBuilder()
        sb.append("*Resumen de turnos – $fecha*")
        if (isToday) sb.append(" (hasta las ${hm(TurnStore.now())})")
        sb.append("\n\n")
        sb.append("Nivel de servicio: *${pctText(lv.pct)}*\n")
        sb.append("Turnos: ${lv.total} (${lv.ok} con 15 min o menos)\n")
        sb.append("≤5 min: ${lv.upTo5} · 5–10: ${lv.upTo10} · 10–15: ${lv.upTo15} · +15: ${lv.over15}\n")
        if (avg != null) sb.append("Espera promedio: ${dur(avg)}")
        if (maxW != null) sb.append(" · Más larga: ${dur(maxW)}")
        if (avg != null || maxW != null) sb.append("\n")
        peak?.let { sb.append("Hora pico: ${hourText(it.key)} (${it.value.size} turnos)\n") }
        val byLetter = d.turns.groupBy { it.letter }.toSortedMap()
        if (byLetter.isNotEmpty()) {
            sb.append("Por letra: ")
            sb.append(byLetter.entries.joinToString(" · ") { (l, list) ->
                "$l ${list.size} (${pctShort(TurnStore.levelOf(list, 0, 0).pct)})"
            })
            sb.append("\n")
        }
        if (d.baseTotal > 0) {
            val at = if (d.baseAt > 0) " a las ${hm(d.baseAt)}" else ""
            sb.append("Incluye la base de ${d.baseTotal} turnos puesta$at.\n")
        }
        if (isToday) {
            val wait = d.turns.count { it.called == null }
            if (wait > 0) sb.append("En espera ahora: $wait\n")
            sb.append(Goal.text(lv, goal)).append("\n")
        }
        return sb.toString().trimEnd()
    }

    /** Copia el texto y abre "Compartir" para mandarlo por WhatsApp u otra app. */
    fun share(ctx: Context, text: String) {
        try {
            val cb = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cb.setPrimaryClip(ClipData.newPlainText("Resumen de turnos", text))
        } catch (_: Exception) {}
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        ctx.startActivity(Intent.createChooser(send, "Enviar resumen").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun pctShort(p: Double?) = if (p == null) "–" else "${Math.round(p)}\u00A0%"
}

fun todayData(): DayData =
    DayData(TurnStore.day, TurnStore.turns.toList(), TurnStore.baseTotal, TurnStore.baseOk, TurnStore.baseAt)
