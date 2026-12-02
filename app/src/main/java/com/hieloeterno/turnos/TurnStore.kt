package com.hieloeterno.turnos

import android.content.Context
import android.content.SharedPreferences
import com.google.firebase.FirebaseApp
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.DatabaseReference
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.MutableData
import com.google.firebase.database.Transaction
import com.google.firebase.database.ValueEventListener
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
 * Todos los datos de turnos. Cada tablet guarda su propia copia en el equipo, y si
 * está conectada a una oficina (Firebase) los cambios se comparten con las demás
 * tablets de esa oficina. Sin internet sigue funcionando y se pone al día al volver.
 * La app y la burbuja usan este mismo objeto.
 */
object TurnStore {
    const val LIMIT_MS = 15 * 60_000L
    private val DEFAULT = listOf("T", "F", "C", "G", "Q")

    private lateinit var prefs: SharedPreferences
    private var loaded = false

    val letters = mutableListOf<String>()
    val seq = mutableMapOf<String, Int>()
    val turns = mutableListOf<Turn>()
    var baseTotal = 0
        private set
    var baseOk = 0
        private set

    // ---------- Sincronización ----------
    /** true si la app trae Firebase configurado (google-services.json). */
    var cloudAvailable = false
        private set
    var office: String? = null
        private set
    var online = false
        private set
    private var db: FirebaseDatabase? = null
    private var ref: DatabaseReference? = null
    private var refListener: ValueEventListener? = null
    private var serverOffset = 0L

    // ---------- Deshacer ----------
    var undoLabel: String? = null
        private set
    var undoVersion = 0
        private set
    private var undoAction: (() -> Unit)? = null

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
        setupCloud(ctx.applicationContext)
        prefs.getString("office", null)?.let { if (cloudAvailable) connect(it) }
    }

    private fun setupCloud(ctx: Context) {
        try {
            val app = if (FirebaseApp.getApps(ctx).isNotEmpty()) FirebaseApp.getInstance()
                      else FirebaseApp.initializeApp(ctx)
            if (app == null) return
            val d = FirebaseDatabase.getInstance()
            // Copia completa en el disco de la tablet: sirve sin internet.
            d.setPersistenceEnabled(true)
            db = d
            cloudAvailable = true
            d.getReference(".info/connected").addValueEventListener(object : ValueEventListener {
                override fun onDataChange(s: DataSnapshot) {
                    online = s.getValue(Boolean::class.java) == true
                    emit()
                }
                override fun onCancelled(e: DatabaseError) {}
            })
            d.getReference(".info/serverTimeOffset").addValueEventListener(object : ValueEventListener {
                override fun onDataChange(s: DataSnapshot) {
                    serverOffset = s.getValue(Long::class.java) ?: 0L
                }
                override fun onCancelled(e: DatabaseError) {}
            })
        } catch (e: Exception) {
            cloudAvailable = false
        }
    }

    /** Une esta tablet a la oficina con ese código (mínimo 8 caracteres). */
    fun connect(code: String): Boolean {
        val c = code.trim().lowercase().filter { it.isLetterOrDigit() || it == '-' }
        val d = db ?: return false
        if (c.length < 8) return false
        disconnect(keepCode = false)
        office = c
        prefs.edit().putString("office", c).apply()
        val r = d.getReference("oficinas").child(c)
        r.keepSynced(true)
        // Oficina nueva: se suben los datos de esta tablet. Se hace con una
        // transacción, que consulta al servidor, para nunca pisar datos que ya existan.
        r.runTransaction(object : Transaction.Handler {
            override fun doTransaction(cur: MutableData): Transaction.Result {
                if (cur.value != null) return Transaction.abort()
                cur.value = toMap()
                return Transaction.success(cur)
            }
            override fun onComplete(e: DatabaseError?, committed: Boolean, s: DataSnapshot?) {}
        })
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                if (!s.exists()) return
                fromSnapshot(s)
                saveLocal()
                emit()
            }
            override fun onCancelled(e: DatabaseError) {}
        }
        r.addValueEventListener(l)
        ref = r
        refListener = l
        emit()
        return true
    }

    fun disconnect(keepCode: Boolean = false) {
        val r = ref
        val l = refListener
        if (r != null && l != null) {
            r.removeEventListener(l)
            r.keepSynced(false)
        }
        ref = null
        refListener = null
        if (!keepCode) {
            office = null
            if (::prefs.isInitialized) prefs.edit().remove("office").apply()
        }
        emit()
    }

    fun newOfficeCode(): String {
        val chars = "abcdefghjkmnpqrstuvwxyz23456789"
        return "cav-" + (1..6).map { chars.random() }.joinToString("")
    }

    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }
    private fun emit() { listeners.toList().forEach { it() } }

    /** Hora común para todas las tablets (la del servidor cuando hay conexión). */
    fun now(): Long = System.currentTimeMillis() + serverOffset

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

    /** Nivel de servicio: turnos con espera de 15 min o menos ÷ total de turnos. */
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

    // ---------- Acciones ----------

    /**
     * Saca el siguiente turno de esa letra. Con internet, el número lo reparte el
     * servidor para que dos tablets nunca saquen el mismo (no hay dos T12).
     */
    fun generate(letter: String, onDone: (Turn) -> Unit = {}) {
        val r = ref
        if (r != null && online) {
            r.child("seq").child(letter).runTransaction(object : Transaction.Handler {
                override fun doTransaction(cur: MutableData): Transaction.Result {
                    val v = (cur.getValue(Long::class.java) ?: 0L) + 1
                    cur.value = v
                    return Transaction.success(cur)
                }
                override fun onComplete(e: DatabaseError?, committed: Boolean, s: DataSnapshot?) {
                    val n = if (committed) (s?.getValue(Long::class.java) ?: 0L).toInt() else 0
                    if (n > 0) addTurn(letter, n, alsoSeq = false, onDone = onDone)
                    else addTurn(letter, next(letter), alsoSeq = true, onDone = onDone)
                }
            })
        } else {
            addTurn(letter, next(letter), alsoSeq = true, onDone = onDone)
        }
    }

    private fun addTurn(letter: String, n: Int, alsoSeq: Boolean, onDone: (Turn) -> Unit) {
        val t = Turn(UUID.randomUUID().toString(), letter, n, now(), null)
        if ((seq[letter] ?: 0) < n) seq[letter] = n
        turns.add(t)
        val up = mutableMapOf<String, Any?>("turns/${t.id}" to turnMap(t))
        if (alsoSeq) up["seq/$letter"] = n
        commit(up)
        setUndo("${t.code} generado") {
            turns.removeAll { it.id == t.id }
            val back = mutableMapOf<String, Any?>("turns/${t.id}" to null)
            if (seq[letter] == n) { seq[letter] = n - 1; back["seq/$letter"] = n - 1 }
            commit(back)
        }
        onDone(t)
    }

    fun call(id: String) {
        val t = turns.find { it.id == id } ?: return
        val at = now()
        t.called = at
        commit(mapOf("turns/$id/called" to at))
        setUndo("${t.code} llamado") {
            turns.find { it.id == id }?.called = null
            commit(mapOf("turns/$id/called" to null))
        }
    }

    fun callNext(): Turn? {
        val t = waiting.firstOrNull() ?: return null
        call(t.id)
        return t
    }

    fun remove(id: String) {
        val t = turns.find { it.id == id } ?: return
        turns.remove(t)
        commit(mapOf("turns/$id" to null))
        setUndo("${t.code} quitado") {
            turns.add(t)
            commit(mapOf("turns/$id" to turnMap(t)))
        }
    }

    /** "Vamos en el T11": el próximo será T12. */
    fun setSeq(letter: String, n: Int) {
        val old = seq[letter]
        seq[letter] = n
        commit(mapOf("seq/$letter" to n))
        setUndo("Vamos en $letter$n") {
            if (old == null) seq.remove(letter) else seq[letter] = old
            commit(mapOf("seq/$letter" to old))
        }
    }

    fun addLetter(raw: String) {
        val v = raw.trim().uppercase().filter { it.isLetterOrDigit() }.take(3)
        if (v.isEmpty() || v in letters) return
        letters.add(v)
        commit(mapOf("letters" to letters.toList()))
    }

    fun removeLetter(letter: String) {
        val i = letters.indexOf(letter)
        if (i < 0) return
        letters.removeAt(i)
        commit(mapOf("letters" to letters.toList()))
        setUndo("Letra $letter quitada") {
            if (letter !in letters) letters.add(i.coerceAtMost(letters.size), letter)
            commit(mapOf("letters" to letters.toList()))
        }
    }

    fun clearCalled() {
        val gone = turns.filter { it.called != null }
        if (gone.isEmpty()) return
        turns.removeAll(gone)
        commit(gone.associate { "turns/${it.id}" to null })
        setUndo("Llamados limpiados") {
            turns.addAll(gone)
            commit(gone.associate { "turns/${it.id}" to turnMap(it) })
        }
    }

    fun resetDay() {
        val snap = toJson()
        val oldMap = toMap()
        turns.clear(); seq.clear(); baseTotal = 0; baseOk = 0
        commit(mapOf("turns" to null, "seq" to null, "baseTotal" to 0, "baseOk" to 0))
        setUndo("Día reiniciado") {
            fromJson(snap)
            commit(mapOf("turns" to oldMap["turns"], "seq" to oldMap["seq"],
                "baseTotal" to oldMap["baseTotal"], "baseOk" to oldMap["baseOk"]))
        }
    }

    /** "Llegué tarde": la oficina lleva [total] turnos con [pct] % de nivel. */
    fun setBase(total: Int, pct: Double) {
        val oT = baseTotal; val oO = baseOk
        baseTotal = total
        baseOk = Math.round(total * pct / 100).toInt().coerceIn(0, total)
        commit(mapOf("baseTotal" to baseTotal, "baseOk" to baseOk))
        setUndo("Base: $total turnos al ${"%.2f".format(pct)} %") {
            baseTotal = oT; baseOk = oO
            commit(mapOf("baseTotal" to oT, "baseOk" to oO))
        }
    }

    fun clearBase() {
        val oT = baseTotal; val oO = baseOk
        baseTotal = 0; baseOk = 0
        commit(mapOf("baseTotal" to 0, "baseOk" to 0))
        setUndo("Base quitada") {
            baseTotal = oT; baseOk = oO
            commit(mapOf("baseTotal" to oT, "baseOk" to oO))
        }
    }

    fun undo() {
        val a = undoAction ?: return
        undoAction = null
        undoLabel = null
        a()
    }

    // ---------- Internos ----------
    private fun setUndo(label: String, action: () -> Unit) {
        undoAction = action
        undoLabel = label
        undoVersion++
        emit()
    }

    /** Guarda en la tablet, avisa a la pantalla y manda el cambio a la oficina. */
    private fun commit(updates: Map<String, Any?>) {
        saveLocal()
        emit()
        ref?.updateChildren(updates)
    }

    private fun saveLocal() {
        if (::prefs.isInitialized) prefs.edit().putString("state", toJson()).apply()
    }

    private fun turnMap(t: Turn): Map<String, Any?> = mapOf(
        "letter" to t.letter, "num" to t.num, "created" to t.created, "called" to t.called
    )

    private fun toMap(): Map<String, Any?> = mapOf(
        "letters" to letters.toList(),
        "seq" to seq.toMap(),
        "turns" to turns.associate { it.id to turnMap(it) },
        "baseTotal" to baseTotal,
        "baseOk" to baseOk
    )

    private fun fromSnapshot(s: DataSnapshot) {
        letters.clear(); seq.clear(); turns.clear()
        for (c in s.child("letters").children) c.getValue(String::class.java)?.let { letters.add(it) }
        for (c in s.child("seq").children) {
            val k = c.key ?: continue
            seq[k] = (c.getValue(Long::class.java) ?: 0L).toInt()
        }
        for (c in s.child("turns").children) {
            val id = c.key ?: continue
            val l = c.child("letter").getValue(String::class.java) ?: continue
            turns.add(
                Turn(
                    id, l,
                    (c.child("num").getValue(Long::class.java) ?: 0L).toInt(),
                    c.child("created").getValue(Long::class.java) ?: 0L,
                    c.child("called").getValue(Long::class.java)
                )
            )
        }
        baseTotal = (s.child("baseTotal").getValue(Long::class.java) ?: 0L).toInt()
        baseOk = (s.child("baseOk").getValue(Long::class.java) ?: 0L).toInt()
    }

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
