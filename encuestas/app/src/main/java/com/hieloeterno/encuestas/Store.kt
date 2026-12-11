package com.hieloeterno.encuestas

import android.content.Context
import android.content.SharedPreferences
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ValueEventListener
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

const val FELIZ = "feliz"
const val MEDIO = "medio"
const val BRAVO = "bravo"
const val NIEGA = "niega"
const val FUE = "fue"

/** Feliz, medio y bravo cuentan como encuesta hecha. */
val DONE = setOf(FELIZ, MEDIO, BRAVO)

/** Un turno que ya se llamó en la app de turnos. */
data class CalledTurn(val id: String, val code: String, val calledAt: Long)

/** Lo que marqué de ese turno. */
data class Mark(
    val id: String,
    val code: String,
    val result: String,
    val module: Int,
    val at: Long,
    val calledAt: Long
)

data class DaySummary(val date: String, val total: Int, val done: Int)

/**
 * Datos de la app de encuestas. Se conecta a la misma base (Firebase) y a la misma
 * oficina que la app de Turnos: lee los turnos llamados del día y guarda aquí
 * lo que marco de cada uno, en oficinas/<código>/encuestas/<día>/<turno>.
 */
object Store {
    const val BELL_FIRST = 10 * 60_000L   // la campanita empieza a los 10 min
    const val BELL_EVERY = 5 * 60_000L    // y se repite cada 5 min
    const val GLOW_AT = 30 * 60_000L      // a los 30 min el turno brilla y pregunta si sigue activo

    private lateinit var prefs: SharedPreferences
    private var db: FirebaseDatabase? = null
    private var offset = 0L

    var office: String? = null
        private set
    var online = false
        private set
    var day = ""
        private set

    val called = LinkedHashMap<String, CalledTurn>()
    val marks = LinkedHashMap<String, Mark>()
    private val snooze = HashMap<String, Long>()
    var baseTotal = 0
        private set
    var baseDone = 0
        private set
    var lastMarkId: String? = null
        private set
    private var turnsLoaded = false

    /** Hora en que di "Iniciar" hoy: los turnos llamados antes no cuentan. 0 = aún no he iniciado. */
    val startAt: Long
        get() = if (prefs.getString("startDay", "") == day) prefs.getLong("startAt", 0L) else 0L
    val started: Boolean get() = startAt > 0L

    /** Empieza a contar desde este momento (lo anterior del día se ignora). */
    fun start() {
        prefs.edit().putString("startDay", day).putLong("startAt", now()).apply()
        emit()
    }

    /** Lo usa el servicio para sonar cuando se llama un turno nuevo. */
    var onNewCalled: ((String) -> Unit)? = null

    private val listeners = mutableSetOf<() -> Unit>()
    private var turnsRef: DatabaseReference? = null
    private var marksRef: DatabaseReference? = null
    private var baseRef: DatabaseReference? = null
    private var turnsL: ValueEventListener? = null
    private var marksL: ValueEventListener? = null
    private var baseL: ValueEventListener? = null

    private val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val hourFmt = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun now(): Long = System.currentTimeMillis() + offset
    fun dateOf(t: Long): String = dayFmt.format(Date(t))

    fun init(ctx: Context) {
        if (::prefs.isInitialized) return
        val app = ctx.applicationContext
        prefs = app.getSharedPreferences("encuestas", Context.MODE_PRIVATE)
        try {
            if (FirebaseApp.getApps(app).isEmpty()) {
                val opts = FirebaseOptions.Builder()
                    .setApiKey("AIzaSyCbrhmeiQP_Yp-gtF9OK7U-wAuaOcjwYXc")
                    .setApplicationId("1:763437315098:android:311c1fa10c0fa5f84a0da3")
                    .setProjectId("turnos-cav")
                    .setDatabaseUrl("https://turnos-cav-default-rtdb.firebaseio.com")
                    .build()
                FirebaseApp.initializeApp(app, opts)
            }
            val d = FirebaseDatabase.getInstance()
            try { d.setPersistenceEnabled(true) } catch (e: Exception) { }
            db = d
            d.getReference(".info/connected").addValueEventListener(object : ValueEventListener {
                override fun onDataChange(s: DataSnapshot) {
                    online = s.getValue(Boolean::class.java) == true
                    emit()
                }
                override fun onCancelled(e: DatabaseError) {}
            })
            d.getReference(".info/serverTimeOffset").addValueEventListener(object : ValueEventListener {
                override fun onDataChange(s: DataSnapshot) { offset = s.getValue(Long::class.java) ?: 0L }
                override fun onCancelled(e: DatabaseError) {}
            })
        } catch (e: Exception) {
            db = null
        }
        day = dateOf(now())
        office = prefs.getString("office", null)
        if (office != null) attach()
    }

    // ---------- Ajustes ----------
    var moduleFrom: Int
        get() = prefs.getInt("modFrom", 7)
        set(v) { prefs.edit().putInt("modFrom", v).apply(); emit() }
    var moduleTo: Int
        get() = prefs.getInt("modTo", 23)
        set(v) { prefs.edit().putInt("modTo", v).apply(); emit() }
    var alertsOn: Boolean
        get() = prefs.getBoolean("alerts", true)
        set(v) { prefs.edit().putBoolean("alerts", v).apply() }

    fun connect(code: String): Boolean {
        val c = code.trim().lowercase().filter { it.isLetterOrDigit() || it == '-' }
        if (db == null || c.length < 8) return false
        office = c
        prefs.edit().putString("office", c).apply()
        attach()
        emit()
        return true
    }

    // ---------- Escucha de la base ----------
    private fun detach() {
        turnsL?.let { turnsRef?.removeEventListener(it) }
        marksL?.let { marksRef?.removeEventListener(it) }
        baseL?.let { baseRef?.removeEventListener(it) }
        turnsL = null; marksL = null; baseL = null
    }

    private fun attach() {
        detach()
        val d = db ?: return
        val c = office ?: return
        turnsLoaded = false
        called.clear(); marks.clear()
        val o = d.getReference("oficinas").child(c)
        val tr = o.child("dias").child(day).child("turns")
        val mr = o.child("encuestas").child(day)
        val br = o.child("encuestasBase").child(day)

        val tl = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) { readTurns(s) }
            override fun onCancelled(e: DatabaseError) {}
        }
        val ml = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) { readMarks(s) }
            override fun onCancelled(e: DatabaseError) {}
        }
        val bl = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                baseTotal = (s.child("total").getValue(Long::class.java) ?: 0L).toInt()
                baseDone = (s.child("done").getValue(Long::class.java) ?: 0L).toInt()
                emit()
            }
            override fun onCancelled(e: DatabaseError) {}
        }
        turnsRef = tr; marksRef = mr; baseRef = br
        turnsL = tl; marksL = ml; baseL = bl
        mr.addValueEventListener(ml)
        br.addValueEventListener(bl)
        tr.addValueEventListener(tl)
    }

    private fun readTurns(s: DataSnapshot) {
        val fresh = LinkedHashMap<String, CalledTurn>()
        for (c in s.children) {
            val id = c.key ?: continue
            val at = c.child("called").getValue(Long::class.java) ?: continue
            val letter = c.child("letter").getValue(String::class.java) ?: continue
            val num = c.child("num").getValue(Long::class.java) ?: 0L
            fresh[id] = CalledTurn(id, letter + num, at)
        }
        val news = if (turnsLoaded) fresh.values.filter { started && it.calledAt >= startAt && it.id !in called && it.id !in marks } else emptyList()
        called.clear()
        called.putAll(fresh)
        turnsLoaded = true
        news.forEach { onNewCalled?.invoke(it.code) }
        emit()
    }

    private fun readMarks(s: DataSnapshot) {
        marks.clear()
        for (c in s.children) {
            val id = c.key ?: continue
            val result = c.child("result").getValue(String::class.java) ?: continue
            marks[id] = Mark(
                id,
                c.child("code").getValue(String::class.java) ?: "?",
                result,
                (c.child("module").getValue(Long::class.java) ?: 0L).toInt(),
                c.child("at").getValue(Long::class.java) ?: 0L,
                c.child("calledAt").getValue(Long::class.java) ?: 0L
            )
        }
        if (lastMarkId != null && lastMarkId !in marks) lastMarkId = null
        emit()
    }

    /** Si cambió el día (pasó la medianoche) empieza limpio. */
    fun checkDay() {
        val d = dateOf(now())
        if (d != day) {
            day = d
            snooze.clear()
            lastMarkId = null
            if (office != null) attach()
            emit()
        }
    }

    // ---------- Pendientes ----------
    fun pending(): List<CalledTurn> {
        val from = startAt
        if (from == 0L) return emptyList()
        return called.values.filter { it.id !in marks && it.calledAt >= from }
    }

    /** Desde cuándo se cuenta la espera: la hora de llamado o la última vez que dije "sigue atendiendo". */
    fun baseOf(t: CalledTurn): Long = maxOf(t.calledAt, snooze[t.id] ?: 0L)

    fun ageOf(t: CalledTurn): Long = (now() - baseOf(t)).coerceAtLeast(0L)

    fun stillActive(t: CalledTurn) {
        snooze[t.id] = now()
        emit()
    }

    // ---------- Marcar ----------
    fun mark(t: CalledTurn, result: String, module: Int) {
        val c = office ?: return
        val d = db ?: return
        val m = mapOf(
            "code" to t.code,
            "result" to result,
            "module" to module,
            "at" to now(),
            "calledAt" to t.calledAt
        )
        d.getReference("oficinas").child(c).child("encuestas").child(day).child(t.id).setValue(m)
        lastMarkId = t.id
    }

    fun undoLast() {
        val id = lastMarkId ?: return
        val c = office ?: return
        val d = db ?: return
        d.getReference("oficinas").child(c).child("encuestas").child(day).child(id).removeValue()
        lastMarkId = null
        emit()
    }

    fun setBase(total: Int, done: Int) {
        val c = office ?: return
        val d = db ?: return
        d.getReference("oficinas").child(c).child("encuestasBase").child(day)
            .setValue(mapOf("total" to total, "done" to done))
    }

    // ---------- Cuentas ----------
    fun count(result: String): Int = marks.values.count { it.result == result }
    fun doneCount(): Int = marks.values.count { it.result in DONE }

    /** % de encuestas hechas sobre las atenciones marcadas (más lo que ya llevaba la oficina). */
    fun pct(): Double? {
        val total = marks.size + baseTotal
        if (total == 0) return null
        return (doneCount() + baseDone) * 100.0 / total
    }

    fun summarizeDays(cb: (List<DaySummary>) -> Unit) {
        val c = office
        val d = db
        if (c == null || d == null) { cb(emptyList()); return }
        d.getReference("oficinas").child(c).child("encuestas").orderByKey().limitToLast(14).get()
            .addOnSuccessListener { s ->
                val out = ArrayList<DaySummary>()
                for (dayNode in s.children) {
                    var total = 0
                    var done = 0
                    for (m in dayNode.children) {
                        total++
                        if (m.child("result").getValue(String::class.java) in DONE) done++
                    }
                    out.add(DaySummary(dayNode.key ?: "", total, done))
                }
                out.reverse()
                cb(out)
            }
            .addOnFailureListener { cb(emptyList()) }
    }

    fun csvToday(): String {
        val sb = StringBuilder("dia,turno,resultado,modulo,hora_llamado,hora_marcado\n")
        for (m in marks.values.sortedBy { it.at }) {
            sb.append(day).append(',').append(m.code).append(',').append(m.result).append(',')
                .append(if (m.module > 0) m.module.toString() else "").append(',')
                .append(hourFmt.format(Date(m.calledAt))).append(',')
                .append(hourFmt.format(Date(m.at))).append('\n')
        }
        return sb.toString()
    }

    // ---------- Avisos a las pantallas ----------
    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }
    private fun emit() { for (l in listeners.toList()) l() }
}
