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

/** Avisa cuando un turno en espera llega a 12 minutos, para alcanzar a llamarlo a tiempo. */
object Alerts {
    const val RISK_MS = 12 * 60_000L
    private val warned = mutableSetOf<String>()
    private var lastBuzz = 0L

    /** Turnos en espera que ya pasaron los 12 minutos (en riesgo o ya tarde). */
    fun atRisk(now: Long = TurnStore.now()): List<Turn> =
        TurnStore.waiting.filter { now - it.created >= RISK_MS }

    /** Vibra una vez por cada turno nuevo que entra en riesgo. Devuelve los nuevos. */
    fun check(ctx: Context): List<Turn> {
        val now = TurnStore.now()
        val waitingIds = TurnStore.waiting.map { it.id }.toSet()
        warned.retainAll(waitingIds)
        val fresh = TurnStore.waiting.filter {
            val w = now - it.created
            w >= RISK_MS && w <= TurnStore.LIMIT_MS && it.id !in warned
        }
        if (fresh.isNotEmpty()) {
            fresh.forEach { warned.add(it.id) }
            if (now - lastBuzz > 3000) { lastBuzz = now; buzz(ctx) }
        }
        return fresh
    }

    private fun buzz(ctx: Context) {
        try {
            val v: Vibrator? = if (Build.VERSION.SDK_INT >= 31)
                (ctx.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            else @Suppress("DEPRECATION") (ctx.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)
            v?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 180, 120, 180, 120, 380), -1))
        } catch (_: Exception) {}
    }

    fun riskText(list: List<Turn>, now: Long = TurnStore.now()): String {
        if (list.isEmpty()) return ""
        val first = list.first()
        val left = (TurnStore.LIMIT_MS - (now - first.created)) / 60_000L
        return if (list.size == 1)
            if (left > 0) "¡${first.code} se pasa de 15 min en ${left + 1} min!" else "¡${first.code} ya pasó los 15 min!"
        else "¡${list.size} turnos están por pasar o ya pasaron los 15 min! (el primero: ${first.code})"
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
        if (total == 0) return "Meta $goal %: todavía no hay turnos llamados."
        val pct = ok * 100.0 / total
        return if (pct + 1e-9 >= goal) {
            // ok / (total + m) >= g  →  m <= ok/g − total
            val m = floor(ok / g - total + 1e-9).toInt()
            when {
                goal == 100 -> "Meta 100 %: vas perfecto, ningún turno puede pasar de 15 min."
                m <= 0 -> "Meta $goal %: vas justo; el próximo turno tarde te baja de la meta."
                m == 1 -> "Meta $goal %: puedes tener 1 turno tarde y seguir en la meta."
                else -> "Meta $goal %: puedes tener hasta $m turnos tarde y seguir en la meta."
            }
        } else {
            if (goal >= 100) return "Meta 100 %: ya no se puede llegar hoy."
            // (ok + n) / (total + n) >= g  →  n >= (g·total − ok) / (1 − g)
            val n = ceil((g * total - ok) / (1 - g) - 1e-9).toInt().coerceAtLeast(1)
            "Meta $goal %: faltan $n turnos seguidos a tiempo para llegar."
        }
    }
}

// ======================= 4. Resumen para la jefe =======================

object Summary {
    private val iso = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun build(d: DayData, goal: Int, isToday: Boolean): String {
        val lv = TurnStore.levelOf(d.turns, d.baseTotal, d.baseOk, d.baseAt)
        val fecha = try {
            SimpleDateFormat("EEEE d 'de' MMMM", Locale("es", "CO")).format(iso.parse(d.date)!!)
        } catch (e: Exception) { d.date }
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

    private fun pctShort(p: Double?) = if (p == null) "–" else "${Math.round(p)} %"
    private fun hourText(h: Int) = when {
        h == 0 -> "12 a. m."
        h < 12 -> "$h a. m."
        h == 12 -> "12 m."
        else -> "${h - 12} p. m."
    }
}

fun todayData(): DayData =
    DayData(TurnStore.day, TurnStore.turns.toList(), TurnStore.baseTotal, TurnStore.baseOk, TurnStore.baseAt)
