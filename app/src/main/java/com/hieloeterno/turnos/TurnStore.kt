package com.hieloeterno.turnos

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Un turno: letra + número, hora en que se generó y hora en que se llamó. */
data class Turn(
    val id: String,
    val letter: String,
    val num: Int,
    val created: Long,
    var called: Long?
) {
    val code: String get() = letter + num
}

/** Nivel de servicio y cuántos turnos cayeron en cada rango de espera. */
data class Level(
    val total: Int,
    val ok: Int,
    val pct: Double?,
    val upTo5: Int,
    val upTo10: Int,
    val upTo15: Int,
    val over15: Int
)

/**
 * Guarda todo el estado (letras, numeración y turnos) en el celular.
 * La app y la burbuja usan este mismo objeto, así siempre están sincronizadas.
 */
object TurnStore {
    const val LIMIT_MS = 15 * 60_000L

    private lateinit var prefs: SharedPreferences
    private var loaded = false

    val letters = mutableListOf<String>()
    val seq = mutableMapOf<String, Int>()
    val turns = mutableListOf<Turn>()

    /** Lo que ya llevaba la oficina cuando llegaste (si llegaste tarde). */
    var baseTotal = 0
        private set
    var baseOk = 0
        private set

    private var undoSnap: String? = null
    var undoLabel: String? = null
        private set
    var undoVersion = 0
        private set

    private val listeners = mutableSetOf<() -> Unit>()

    fun init(ctx: Context) {
        if (loaded) return
        prefs = ctx.applicationContext.getSharedPreferences("turnos", Context.MODE_PRIVATE)
        val s = prefs.getString("state", null)
        if (s != null) {
            try { fromJson(s) } catch (e: Exception) { letters.addAll(DEFAULT) }
        } else {
            letters.addAll(DEFAULT)
        }
        loaded = true
    }

    private val DEFAULT = listOf("T", "F", "C", "G", "Q")

    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }
    private fun emit() { listeners.toList().forEach { it() } }

    // ---------- Consultas ----------
    val waiting: List<Turn> get() = turns.filter { it.called == null }.sortedBy { it.created }
    val calledList: List<Turn> get() = turns.filter { it.called != null }.sortedByDescending { it.called }
    fun next(letter: String): Int = (seq[letter] ?: 0) + 1
    fun waitingCount(letter: String): Int = turns.count { it.letter == letter && it.called == null }
    fun lateCount(now: Long = now()): Int = turns.count { it.called == null && now - it.created > LIMIT_MS }
    fun avgWaitMs(): Long? {
        val c = turns.filter { it.called != null }
        if (c.isEmpty()) return null
        return c.sumOf { it.called!! - it.created } / c.size
    }

    /**
     * Nivel de servicio como en el reporte: turnos con espera de 15 min o menos
     * dividido por el total de turnos. Cuenta los turnos ya llamados más la base.
     */
    fun level(): Level {
        val waits = turns.mapNotNull { t -> t.called?.let { it - t.created } }
        val m = 60_000L
        val b5 = waits.count { it <= 5 * m }
        val b10 = waits.count { it > 5 * m && it <= 10 * m }
        val b15 = waits.count { it > 10 * m && it <= LIMIT_MS }
        val over = waits.count { it > LIMIT_MS }
        val total = waits.size + baseTotal
        val ok = b5 + b10 + b15 + baseOk
        return Level(total, ok, if (total == 0) null else ok * 100.0 / total, b5, b10, b15, over)
    }

    /** "Llegué tarde": la oficina lleva [total] turnos con [pct] % de nivel. */
    fun setBase(total: Int, pct: Double) {
        change("Base: $total turnos al ${"%.2f".format(pct)} %") {
            baseTotal = total
            baseOk = Math.round(total * pct / 100).toInt().coerceIn(0, total)
        }
    }

    fun clearBase() {
        change("Base quitada") { baseTotal = 0; baseOk = 0 }
    }

    // ---------- Acciones ----------
    fun generate(letter: String): Turn {
        val n = next(letter)
        val t = Turn(UUID.randomUUID().toString(), letter, n, now(), null)
        change("${t.code} generado") {
            seq[letter] = n
            turns.add(t)
        }
        return t
    }

    fun call(id: String) {
        val t = turns.find { it.id == id } ?: return
        change("${t.code} llamado") { t.called = now() }
    }

    fun callNext(): Turn? {
        val t = waiting.firstOrNull() ?: return null
        call(t.id)
        return t
    }

    fun remove(id: String) {
        val t = turns.find { it.id == id } ?: return
        change("${t.code} quitado") { turns.remove(t) }
    }

    /** "Vamos en el T11": el próximo será T12. */
    fun setSeq(letter: String, n: Int) {
        change("Vamos en $letter$n") { seq[letter] = n }
    }

    fun addLetter(raw: String) {
        val v = raw.trim().uppercase().filter { it.isLetterOrDigit() }.take(3)
        if (v.isEmpty() || v in letters) return
        change(null) { letters.add(v) }
    }

    fun removeLetter(letter: String) {
        change("Letra $letter quitada") { letters.remove(letter) }
    }

    fun clearCalled() {
        change("Llamados limpiados") { turns.removeAll { it.called != null } }
    }

    fun resetDay() {
        change("Día reiniciado") {
            turns.clear()
            seq.clear()
            baseTotal = 0
            baseOk = 0
        }
    }

    fun undo() {
        val s = undoSnap ?: return
        fromJson(s)
        undoSnap = null
        undoLabel = null
        save()
        emit()
    }

    // ---------- Internos ----------
    private fun change(label: String?, block: () -> Unit) {
        val before = toJson()
        block()
        if (label != null) {
            undoSnap = before
            undoLabel = label
            undoVersion++
        }
        save()
        emit()
    }

    private fun save() {
        if (::prefs.isInitialized) prefs.edit().putString("state", toJson()).apply()
    }

    private fun now() = System.currentTimeMillis()

    private fun toJson(): String {
        val o = JSONObject()
        o.put("letters", JSONArray(letters))
        val sq = JSONObject()
        for ((k, v) in seq) sq.put(k, v)
        o.put("seq", sq)
        val ta = JSONArray()
        for (t in turns) {
            ta.put(JSONObject().apply {
                put("id", t.id)
                put("letter", t.letter)
                put("num", t.num)
                put("created", t.created)
                put("called", t.called ?: JSONObject.NULL)
            })
        }
        o.put("turns", ta)
        o.put("baseTotal", baseTotal)
        o.put("baseOk", baseOk)
        return o.toString()
    }

    private fun fromJson(s: String) {
        val o = JSONObject(s)
        letters.clear(); seq.clear(); turns.clear()
        baseTotal = o.optInt("baseTotal", 0)
        baseOk = o.optInt("baseOk", 0)
        val la = o.optJSONArray("letters") ?: JSONArray()
        for (i in 0 until la.length()) letters.add(la.getString(i))
        val sq = o.optJSONObject("seq")
        if (sq != null) {
            val keys = sq.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                seq[k] = sq.getInt(k)
            }
        }
        val ta = o.optJSONArray("turns") ?: JSONArray()
        for (i in 0 until ta.length()) {
            val t = ta.getJSONObject(i)
            turns.add(
                Turn(
                    t.getString("id"),
                    t.getString("letter"),
                    t.getInt("num"),
                    t.getLong("created"),
                    if (t.isNull("called")) null else t.getLong("called")
                )
            )
        }
    }
}
