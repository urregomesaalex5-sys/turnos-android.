package com.hieloeterno.turnos

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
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
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.ceil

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

/** Resumen de un día: total de turnos y cuántos con 15 min o menos. src = "app" o "reporte" (oficial). */
/** Total de un mes corregido a mano: vale hasta [hasta] (yyyy-MM-dd); los días siguientes se siguen sumando. */
data class MonthFix(val total: Int, val ok: Int, val hasta: String)

data class DaySum(val total: Int, val ok: Int, val src: String) {
    val pct: Double? get() = if (total == 0) null else ok * 100.0 / total
    val official: Boolean get() = src == "reporte"
}

/** Los turnos de un día (para el historial). */
data class DayData(val date: String, val turns: List<Turn>, val baseTotal: Int, val baseOk: Int, val baseAt: Long = 0L)

/**
 * Cálculo de espera para un cliente que llega ahora.
 * [exactMin] sale de los turnos delante y de lo que está tomando cada puesto ([intervalMin]);
 * [tellLow]..[tellHigh] es el rango redondeado hacia arriba para decírselo al cliente.
 */
data class Estimate(
    val ahead: Int,
    val intervalMin: Double?,
    val exactMin: Int?,
    val recentAvgMin: Int?,
    val tellLow: Int,
    val tellHigh: Int,
    val enoughData: Boolean
)

/**
 * Todos los datos de turnos. Se guardan por día: cada día empieza limpio
 * (numeración y nivel de servicio) y los días anteriores quedan en el historial.
 * Cada tablet guarda su copia; si está unida a una oficina (Firebase) los cambios
 * se comparten con las demás tablets. Sin internet sigue funcionando.
 */
object TurnStore {
    const val LIMIT_MS = 15 * 60_000L
    private val DEFAULT = listOf("T", "F", "C", "G", "Q")
    private const val KEEP_LOCAL_DAYS = 60

    private lateinit var prefs: SharedPreferences
    private var loaded = false
    private val main = Handler(Looper.getMainLooper())

    val letters = mutableListOf<String>()
    var day: String = ""
        private set
    val seq = mutableMapOf<String, Int>()
    val turns = mutableListOf<Turn>()
    var baseTotal = 0
        private set
    var baseOk = 0
        private set
    /** Hora en que se puso el % base: los turnos llamados antes ya van incluidos en él. */
    var baseAt = 0L
        private set
    /** true si el total de turnos de la base lo estimó la app (la jefe solo mandó el %). */
    var baseEst = false
        private set

    /** Letras que están sacando turno ahora (para mostrar "cargando"). */
    val pending = mutableSetOf<String>()

    // ---------- Sincronización ----------
    var cloudAvailable = false
        private set
    var office: String? = null
        private set
    var online = false
        private set
    private var db: FirebaseDatabase? = null
    private var officeRef: DatabaseReference? = null
    private var dayRef: DatabaseReference? = null
    private var dayListener: ValueEventListener? = null
    private var lettersListener: ValueEventListener? = null
    private var serverOffset = 0L

    // ---------- Resumen por día (para meta del mes y vista del año) ----------
    /** fecha (yyyy-MM-dd) → resumen. Lo oficial del reporte manda sobre lo de la app. */
    val resumen = mutableMapOf<String, DaySum>()
    private var resumenListener: ValueEventListener? = null
    /** mes (yyyy-MM) → total corregido a mano. */
    val meses = mutableMapOf<String, MonthFix>()
    private var mesesListener: ValueEventListener? = null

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
        day = dateOf(System.currentTimeMillis())
        val s = prefs.getString("state", null)
        if (s != null) {
            try { loadLocal(s) } catch (e: Exception) { letters.addAll(DEFAULT) }
        } else {
            letters.addAll(DEFAULT)
        }
        loaded = true
        setupCloud(ctx.applicationContext)
        loadResumenLocal()
        loadMeses()
        prefs.getString("office", null)?.let { if (cloudAvailable) connect(it) }
        seedReport()
        checkDay()
    }

    // ---------- Fechas ----------
    private val dayFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    fun dateOf(t: Long): String = dayFmt.format(Date(t))

    /** Si cambió el día, guarda el anterior en el historial y empieza limpio. */
    fun checkDay() {
        val today = dateOf(now())
        if (today == day) return
        updateTodaySummary()
        archiveLocal(day, turns.toList(), baseTotal, baseOk, baseAt)
        day = today
        turns.clear(); seq.clear(); baseTotal = 0; baseOk = 0; baseAt = 0L; baseEst = false
        undoAction = null; undoLabel = null
        pendingSeq.clear(); manualAt.clear(); savePending()
        if (officeRef != null) attachDay()
        saveNow()
        emit()
    }

    // ---------- Nube ----------
    private fun setupCloud(ctx: Context) {
        try {
            val app = if (FirebaseApp.getApps(ctx).isNotEmpty()) FirebaseApp.getInstance()
                      else FirebaseApp.initializeApp(ctx)
            if (app == null) return
            val d = FirebaseDatabase.getInstance()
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
        val o = d.getReference("oficinas").child(c)
        officeRef = o
        migrateOld(o)

        // Letras: si la oficina no tiene, se suben las de esta tablet.
        val lr = o.child("letters")
        lr.keepSynced(true)
        val myLetters = letters.toList()
        lr.runTransaction(object : Transaction.Handler {
            override fun doTransaction(cur: MutableData): Transaction.Result {
                if (cur.value != null) return Transaction.abort()
                cur.value = myLetters
                return Transaction.success(cur)
            }
            override fun onComplete(e: DatabaseError?, committed: Boolean, s: DataSnapshot?) {}
        })
        val ll = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                if (!s.exists()) return
                letters.clear()
                for (ch in s.children) ch.getValue(String::class.java)?.let { letters.add(it) }
                scheduleSave(); emit()
            }
            override fun onCancelled(e: DatabaseError) {}
        }
        lr.addValueEventListener(ll)
        lettersListener = ll

        attachDay(uploadIfEmpty = true)
        attachResumen(o)
        emit()
        return true
    }

    /** Escucha solo el día de hoy: así la app no se pone lenta con el tiempo. */
    private fun attachDay(uploadIfEmpty: Boolean = false) {
        val o = officeRef ?: return
        val old = dayRef
        val oldL = dayListener
        if (old != null && oldL != null) { old.removeEventListener(oldL); old.keepSynced(false) }
        val r = o.child("dias").child(day)
        r.keepSynced(true)
        if (uploadIfEmpty) {
            val mine = dayMap()
            r.runTransaction(object : Transaction.Handler {
                override fun doTransaction(cur: MutableData): Transaction.Result {
                    if (cur.value != null) return Transaction.abort()
                    if (mine.isEmpty()) return Transaction.abort()
                    cur.value = mine
                    return Transaction.success(cur)
                }
                override fun onComplete(e: DatabaseError?, committed: Boolean, s: DataSnapshot?) {}
            })
        }
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                readDay(s)
                scheduleSave()
                emit()
            }
            override fun onCancelled(e: DatabaseError) {}
        }
        r.addValueEventListener(l)
        dayRef = r
        dayListener = l
        resumePending()
    }

    /** Pasa los datos de la versión anterior (todo junto) al formato por días. */
    private fun migrateOld(o: DatabaseReference) {
        o.child("turns").get().addOnSuccessListener { s ->
            if (!s.exists()) return@addOnSuccessListener
            val up = mutableMapOf<String, Any?>()
            for (c in s.children) {
                val id = c.key ?: continue
                val created = c.child("created").getValue(Long::class.java) ?: continue
                up["dias/${dateOf(created)}/turns/$id"] = c.value
            }
            o.child("seq").get().addOnSuccessListener { sq ->
                for (c in sq.children) c.key?.let { k -> up["dias/$day/seq/$k"] = c.value }
                o.child("baseTotal").get().addOnSuccessListener { bt ->
                    o.child("baseOk").get().addOnSuccessListener { bo ->
                        up["dias/$day/baseTotal"] = bt.value
                        up["dias/$day/baseOk"] = bo.value
                        up["turns"] = null; up["seq"] = null
                        up["baseTotal"] = null; up["baseOk"] = null
                        o.updateChildren(up)
                    }
                }
            }
        }
    }

    fun disconnect(keepCode: Boolean = false) {
        val o = officeRef
        val ll = lettersListener
        if (o != null && ll != null) { o.child("letters").removeEventListener(ll); o.child("letters").keepSynced(false) }
        val r = dayRef
        val l = dayListener
        if (r != null && l != null) { r.removeEventListener(l); r.keepSynced(false) }
        val rl = resumenListener
        if (o != null && rl != null) { o.child("resumen").removeEventListener(rl); o.child("resumen").keepSynced(false) }
        resumenListener = null
        val ml = mesesListener
        if (o != null && ml != null) { o.child("meses").removeEventListener(ml); o.child("meses").keepSynced(false) }
        mesesListener = null
        officeRef = null; dayRef = null; dayListener = null; lettersListener = null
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

    // ---------- Avisos a la pantalla (agrupados) ----------
    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }
    private var emitQueued = false
    /** Agrupa varios cambios seguidos en un solo redibujo. */
    private fun emit() {
        if (emitQueued) return
        emitQueued = true
        main.postDelayed({
            emitQueued = false
            listeners.toList().forEach { it() }
        }, 60)
    }

    /** Hora común para todas las tablets (la del servidor cuando hay conexión). */
    fun now(): Long = System.currentTimeMillis() + serverOffset

    // ---------- Consultas ----------
    val waiting: List<Turn> get() = turns.filter { it.called == null }.sortedBy { it.created }
    val calledList: List<Turn> get() = turns.filter { it.called != null }.sortedByDescending { it.called }
    /** Número que sigue. Se salta los que ya se entregaron en la última hora (dos clientes nunca quedan con el mismo). */
    fun next(letter: String): Int = freeFrom((seq[letter] ?: 0) + 1, recentNums(letter))
    private fun recentNums(letter: String): Set<Int> {
        // Si alguien puso "vamos en…" a mano, solo se saltan los que siguen esperando o salieron después
        val since = maxOf(now() - 60 * 60_000L, manualAt[letter] ?: 0L)
        return turns.filter { it.letter == letter && (it.created > since || it.called == null) }.map { it.num }.toSet()
    }
    private fun freeFrom(n: Int, used: Set<Int>): Int { var k = n; while (k in used) k++; return k }
    fun waitingCount(letter: String): Int = turns.count { it.letter == letter && it.called == null }
    fun lateCount(now: Long = now()): Int = turns.count { it.called == null && now - it.created > LIMIT_MS }
    fun avgWaitMs(): Long? = avgWait(turns)

    fun level(): Level = levelOf(turns, baseTotal, baseOk, baseAt)

    /** Los turnos llamados antes de [bAt] ya están dentro de la base, así que no se cuentan dos veces. */
    fun levelOf(list: List<Turn>, bT: Int, bO: Int, bAt: Long = 0L): Level {
        val waits = list.mapNotNull { t -> t.called?.takeIf { it > bAt }?.let { it - t.created } }
        val m = 60_000L
        val b5 = waits.count { it <= 5 * m }
        val b10 = waits.count { it > 5 * m && it <= 10 * m }
        val b15 = waits.count { it > 10 * m && it <= LIMIT_MS }
        val over = waits.count { it > LIMIT_MS }
        val total = waits.size + bT
        val ok = b5 + b10 + b15 + bO
        return Level(total, ok, if (total == 0) null else ok * 100.0 / total, b5, b10, b15, over)
    }

    fun avgWait(list: List<Turn>): Long? {
        val c = list.filter { it.called != null }
        if (c.isEmpty()) return null
        return c.sumOf { it.called!! - it.created } / c.size
    }

    /**
     * Cuánto esperaría un cliente que saca turno ahora (de una letra, o de todas si es null).
     * Mira los llamados de los últimos 90 min: cuánto esperó cada uno y cuántos tenía adelante
     * cuando llegó. De ahí sale cuánto toma "cada puesto en la fila", y se multiplica por los
     * puestos de hoy. (Contar solo cada cuánto se llama daba de más cuando había poca gente.)
     * Para el cliente se redondea hacia arriba a 5 min y nunca menos que lo que lleva el primero.
     */
    fun estimate(letter: String?): Estimate {
        val n = now()
        val mine = if (letter == null) turns.toList() else turns.filter { it.letter == letter }
        val ahead = mine.count { it.called == null }
        val done = mine.filter { it.called != null }
        val recent = done.filter { n - it.called!! <= 90 * 60_000L }
        // Con muy pocos de esa letra, sirve mejor lo que pasó con todas
        val sample = if (recent.size >= 3 || letter == null) recent
            else turns.filter { val c = it.called; c != null && n - c <= 90 * 60_000L }
        var places = 0
        var waitSum = 0L
        for (t in sample) {
            places += 1 + turns.count {
                it.id != t.id && it.letter.let { l -> letter == null || l == t.letter } && it.created < t.created && (it.called ?: Long.MAX_VALUE) > t.created
            }
            waitSum += t.called!! - t.created
        }
        val perPlace = if (sample.size >= 3 && places > 0) waitSum / 60_000.0 / places else null
        val exact = perPlace?.let { ceil((ahead + 1) * it).toInt().coerceAtLeast(1) }
        val recentAvg = (avgWait(recent) ?: avgWait(done))?.let { (it / 60_000).toInt() }
        val oldest = mine.filter { it.called == null }.minOfOrNull { it.created }?.let { ((n - it) / 60_000L).toInt() } ?: 0
        val base = listOfNotNull(exact ?: recentAvg, if (ahead > 0) oldest else null).maxOrNull()
        val enough = exact != null || recentAvg != null
        val b = if (enough) base ?: 10 else maxOf(10, base ?: 0)
        val low = (ceil(b.coerceAtLeast(1) / 5.0).toInt() * 5).coerceAtLeast(5)
        val high = low + if (low >= 20) 10 else 5
        return Estimate(ahead, perPlace, exact, recentAvg, low, high, enough)
    }

    // ---------- Acciones ----------

    /**
     * Saca el siguiente turno de esa letra. Con internet, el número lo reparte el
     * servidor para que dos tablets nunca saquen el mismo (no hay dos T12).
     */
    fun generate(letter: String, onDone: (Turn) -> Unit = {}) {
        checkDay()
        val r = dayRef
        if (r != null && online) {
            if (!pending.add(letter)) return // ya se está sacando uno de esta letra
            val used = recentNums(letter)
            emit()
            // Si la red se queda pegada, a los 6 s se saca con el número de esta tablet
            // y se ignora la respuesta que llegue tarde (antes salían turnos de más).
            var finished = false
            val safety = Runnable {
                if (!finished) {
                    finished = true
                    pending.remove(letter)
                    addTurn(letter, next(letter), alsoSeq = true, onDone = onDone)
                }
            }
            main.postDelayed(safety, 6_000)
            r.child("seq").child(letter).runTransaction(object : Transaction.Handler {
                override fun doTransaction(cur: MutableData): Transaction.Result {
                    cur.value = freeFrom((cur.getValue(Long::class.java) ?: 0L).toInt() + 1, used)
                    return Transaction.success(cur)
                }
                override fun onComplete(e: DatabaseError?, committed: Boolean, s: DataSnapshot?) {
                    if (finished) return
                    finished = true
                    main.removeCallbacks(safety)
                    pending.remove(letter)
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
        val est = estimate(letter) // antes de sumarlo a la fila
        val t = Turn(UUID.randomUUID().toString(), letter, n, now(), null)
        if ((seq[letter] ?: 0) < n) seq[letter] = n
        turns.add(t)
        val up = mutableMapOf<String, Any?>("turns/${t.id}" to turnMap(t))
        commit(up)
        // Sin internet el contador se sube después sin bajar el de la otra tablet.
        if (alsoSeq) raiseSeq(letter, n)
        setUndo("${t.code} · dígale ${est.tellLow} a ${est.tellHigh} min") {
            turns.removeAll { it.id == t.id }
            commit(mapOf("turns/${t.id}" to null))
            if (seq[letter] == n) lowerSeq(letter, n)
        }
        onDone(t)
    }

    // Contadores que se subieron sin internet y el servidor todavía no confirma. Se guardan en la
    // tablet: si la app se cierra antes de volver la conexión, no se pierde la numeración.
    private val manualAt = mutableMapOf<String, Long>()
    private val pendingSeq = mutableMapOf<String, Int>()
    private fun savePending() {
        prefs.edit().putString("seqPend", JSONObject().put("day", day).put("seq", JSONObject(pendingSeq as Map<*, *>)).toString()).apply()
    }
    private fun dropPending(letter: String) { if (pendingSeq.remove(letter) != null) savePending() }
    private fun resumePending() {
        try {
            val o = JSONObject(prefs.getString("seqPend", null) ?: return)
            if (o.optString("day") != day) return
            val q = o.getJSONObject("seq")
            for (k in q.keys().asSequence().toList()) raiseSeq(k, q.getInt(k))
        } catch (_: Exception) {}
    }

    private fun raiseSeq(letter: String, n: Int) {
        val r = dayRef ?: return
        pendingSeq[letter] = maxOf(n, pendingSeq[letter] ?: 0)
        savePending()
        r.child("seq").child(letter).runTransaction(object : Transaction.Handler {
            override fun doTransaction(cur: MutableData): Transaction.Result {
                if ((cur.getValue(Long::class.java) ?: 0L) < n) cur.value = n
                return Transaction.success(cur)
            }
            override fun onComplete(e: DatabaseError?, committed: Boolean, s: DataSnapshot?) {
                if (committed && (pendingSeq[letter] ?: 0) <= n) dropPending(letter)
            }
        })
    }

    /** Al deshacer un turno: el contador baja solo si nadie más ha sacado otro después. */
    private fun lowerSeq(letter: String, n: Int) {
        seq[letter] = n - 1
        dropPending(letter)
        scheduleSave(); emit()
        dayRef?.child("seq")?.child(letter)?.runTransaction(object : Transaction.Handler {
            override fun doTransaction(cur: MutableData): Transaction.Result {
                if (cur.getValue(Long::class.java) == n.toLong()) cur.value = n - 1
                return Transaction.success(cur)
            }
            override fun onComplete(e: DatabaseError?, committed: Boolean, s: DataSnapshot?) {}
        })
    }

    /** Se llamó por error: vuelve a la lista de espera con su hora original. */
    fun uncall(id: String) {
        val t = turns.find { it.id == id } ?: return
        val at = t.called ?: return
        val oT = baseTotal; val oO = baseOk
        t.called = null
        val up = mutableMapOf<String, Any?>("turns/$id/called" to null)
        if (baseTotal > 0 && at <= baseAt) {
            // Ya estaba contado dentro de la base: sale de ahí para no contarlo dos veces
            baseTotal--
            if (at - t.created <= LIMIT_MS) baseOk = (baseOk - 1).coerceAtLeast(0)
            baseOk = baseOk.coerceAtMost(baseTotal)
            up["baseTotal"] = baseTotal; up["baseOk"] = baseOk
        }
        commit(up)
        setUndo("${t.code} volvió a la espera") {
            turns.find { it.id == id }?.called = at
            baseTotal = oT; baseOk = oO
            commit(mapOf("turns/$id/called" to at, "baseTotal" to oT, "baseOk" to oO))
        }
    }

    fun call(id: String) {
        val t = turns.find { it.id == id && it.called == null } ?: return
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
        manualAt[letter] = now()
        dropPending(letter)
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
        commitLetters()
    }

    fun removeLetter(letter: String) {
        val i = letters.indexOf(letter)
        if (i < 0) return
        letters.removeAt(i)
        commitLetters()
        setUndo("Letra $letter quitada") {
            if (letter !in letters) letters.add(i.coerceAtMost(letters.size), letter)
            commitLetters()
        }
    }

    /** Borra los datos de HOY (los días anteriores quedan en el historial). */
    fun resetDay() {
        val oldTurns = turns.toList()
        val oldSeq = seq.toMap()
        val oT = baseTotal; val oO = baseOk; val oA = baseAt; val oE = baseEst
        turns.clear(); seq.clear(); baseTotal = 0; baseOk = 0; baseAt = 0L; baseEst = false
        pendingSeq.clear(); manualAt.clear(); savePending()
        // El total del mes tampoco debe seguir contando lo borrado
        if (resumen[day]?.official == false) {
            resumen.remove(day)
            saveResumenLocal()
            officeRef?.child("resumen")?.child(day)?.removeValue()
        }
        commit(mapOf("turns" to null, "seq" to null, "baseTotal" to 0, "baseOk" to 0, "baseAt" to 0L, "baseEst" to false))
        setUndo("Día reiniciado") {
            turns.clear(); turns.addAll(oldTurns)
            seq.clear(); seq.putAll(oldSeq)
            baseTotal = oT; baseOk = oO; baseAt = oA; baseEst = oE
            commit(mapOf(
                "turns" to oldTurns.associate { it.id to turnMap(it) },
                "seq" to oldSeq, "baseTotal" to oT, "baseOk" to oO, "baseAt" to oA, "baseEst" to oE
            ))
        }
    }

    /**
     * Pone el nivel de servicio actual (el que manda la jefe) y desde ahí sigue calculando.
     * Si no se sabe [total], se usan los turnos que la app ya contó hoy, o una estimación
     * por la hora y los días anteriores. Los turnos llamados antes de este momento quedan
     * dentro de la base y no se cuentan dos veces.
     */
    fun setBase(total: Int?, pct: Double, onDone: (Int, Boolean) -> Unit = { _, _ -> }) {
        val at = now()
        if (total != null) { applyBase(total, pct, at, false); onDone(total, false); return }
        val counted = turns.count { val c = it.called; c != null && c <= at }
        if (counted >= 15) { applyBase(counted, pct, at, true); onDone(counted, true); return }
        loadHistory(31) { days -> 
            val n = maxOf(counted, estimateTurnsSoFar(days, at))
            applyBase(n, pct, at, true)
            onDone(n, true)
        }
    }

    private fun applyBase(total: Int, pct: Double, at: Long, est: Boolean) {
        val oT = baseTotal; val oO = baseOk; val oA = baseAt; val oE = baseEst
        baseTotal = total
        baseOk = Math.round(total * pct / 100).toInt().coerceIn(0, total)
        baseAt = at
        baseEst = est
        commit(mapOf("baseTotal" to baseTotal, "baseOk" to baseOk, "baseAt" to at, "baseEst" to est))
        setUndo("Base: ${"%.2f".format(pct)} %") {
            baseTotal = oT; baseOk = oO; baseAt = oA; baseEst = oE
            commit(mapOf("baseTotal" to oT, "baseOk" to oO, "baseAt" to oA, "baseEst" to oE))
        }
    }

    /**
     * Cuántos turnos suele llevar la oficina a esta hora: promedio de los días anteriores
     * que tengan datos; si no hay, unos 25 por hora desde las 7 a. m.
     */
    private fun estimateTurnsSoFar(days: List<DayData>, at: Long): Int {
        val cal = Calendar.getInstance().apply { timeInMillis = at }
        val minuteOfDay = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val counts = days.filter { it.date != day && it.turns.size >= 30 }.map { d ->
            d.turns.count {
                cal.timeInMillis = it.created
                cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE) <= minuteOfDay
            }
        }.filter { it > 0 }
        if (counts.isNotEmpty()) return counts.average().toInt().coerceAtLeast(10)
        val hours = (minuteOfDay - 7 * 60) / 60.0
        return (hours * 25).toInt().coerceAtLeast(10)
    }

    fun clearBase() {
        val oT = baseTotal; val oO = baseOk; val oA = baseAt; val oE = baseEst
        baseTotal = 0; baseOk = 0; baseAt = 0L; baseEst = false
        commit(mapOf("baseTotal" to 0, "baseOk" to 0, "baseAt" to 0L, "baseEst" to false))
        setUndo("Base quitada") {
            baseTotal = oT; baseOk = oO; baseAt = oA; baseEst = oE
            commit(mapOf("baseTotal" to oT, "baseOk" to oO, "baseAt" to oA, "baseEst" to oE))
        }
    }

    fun undo() {
        val a = undoAction ?: return
        undoAction = null
        undoLabel = null
        a()
    }

    // ---------- Historial ----------

    /** Días anteriores + hoy, del más viejo al más nuevo. Desde la nube si hay oficina. */
    fun loadHistory(maxDays: Int = 31, cb: (List<DayData>) -> Unit) {
        val o = officeRef
        val local = localHistory(maxDays)
        if (o == null) { cb(local); return }
        o.child("dias").orderByKey().limitToLast(maxDays).get()
            .addOnSuccessListener { s ->
                val out = mutableListOf<DayData>()
                for (d in s.children) {
                    val date = d.key ?: continue
                    out.add(if (date == day) DayData(day, turns.toList(), baseTotal, baseOk, baseAt) else parseDay(date, d))
                }
                if (out.none { it.date == day }) out.add(DayData(day, turns.toList(), baseTotal, baseOk, baseAt))
                cb(out.sortedBy { it.date })
            }
            .addOnFailureListener { cb(local) }
    }

    private fun localHistory(maxDays: Int): List<DayData> {
        val out = mutableListOf<DayData>()
        for ((k, v) in prefs.all) {
            if (!k.startsWith("day_") || v !is String) continue
            try {
                val o = JSONObject(v)
                out.add(DayData(k.removePrefix("day_"), turnsFromJson(o.optJSONArray("turns")),
                    o.optInt("baseTotal", 0), o.optInt("baseOk", 0), o.optLong("baseAt", 0L)))
            } catch (_: Exception) {}
        }
        out.removeAll { it.date == day }
        out.add(DayData(day, turns.toList(), baseTotal, baseOk, baseAt))
        return out.sortedBy { it.date }.takeLast(maxDays)
    }

    private fun archiveLocal(date: String, list: List<Turn>, bT: Int, bO: Int, bAt: Long = 0L) {
        if (!::prefs.isInitialized || date.isEmpty() || (list.isEmpty() && bT == 0)) return
        val o = JSONObject()
        o.put("turns", turnsToJson(list))
        o.put("baseTotal", bT)
        o.put("baseOk", bO)
        o.put("baseAt", bAt)
        val e = prefs.edit().putString("day_$date", o.toString())
        // Se guardan solo los últimos 60 días en la tablet.
        val cal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -KEEP_LOCAL_DAYS) }
        val limit = dateOf(cal.timeInMillis)
        for (k in prefs.all.keys) if (k.startsWith("day_") && k.removePrefix("day_") < limit) e.remove(k)
        e.apply()
    }

    private fun parseDay(date: String, s: DataSnapshot): DayData {
        val list = mutableListOf<Turn>()
        for (c in s.child("turns").children) turnFrom(c)?.let { list.add(it) }
        return DayData(
            date, list,
            (s.child("baseTotal").getValue(Long::class.java) ?: 0L).toInt(),
            (s.child("baseOk").getValue(Long::class.java) ?: 0L).toInt(),
            s.child("baseAt").getValue(Long::class.java) ?: 0L
        )
    }

    // ---------- Resumen diario y reporte oficial ----------

    private fun attachResumen(o: DatabaseReference) {
        val r = o.child("resumen")
        r.keepSynced(true)
        var first = true
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                val cloud = mutableMapOf<String, DaySum>()
                for (c in s.children) {
                    val k = c.key ?: continue
                    cloud[k] = DaySum(
                        (c.child("t").getValue(Long::class.java) ?: 0L).toInt(),
                        (c.child("ok").getValue(Long::class.java) ?: 0L).toInt(),
                        c.child("src").getValue(String::class.java) ?: "app"
                    )
                }
                if (first) {
                    // Sube lo que esta tablet tenga y la oficina no (o lo oficial que falte).
                    first = false
                    val up = mutableMapOf<String, Any?>()
                    for ((k, v) in resumen) {
                        val c = cloud[k]
                        if (c == null || (v.official && !c.official)) { up[k] = sumMap(v); cloud[k] = v }
                    }
                    if (up.isNotEmpty()) r.updateChildren(up)
                }
                resumen.clear(); resumen.putAll(cloud)
                saveResumenLocal()
                emit()
            }
            override fun onCancelled(e: DatabaseError) {}
        }
        r.addValueEventListener(l)
        resumenListener = l
        attachMeses(o)
    }

    private fun attachMeses(o: DatabaseReference) {
        val r = o.child("meses")
        r.keepSynced(true)
        var first = true
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {
                val cloud = mutableMapOf<String, MonthFix>()
                for (c in s.children) {
                    val k = c.key ?: continue
                    val t = (c.child("t").getValue(Long::class.java) ?: 0L).toInt()
                    if (t <= 0) continue
                    cloud[k] = MonthFix(t, (c.child("ok").getValue(Long::class.java) ?: 0L).toInt(), c.child("hasta").getValue(String::class.java) ?: "$k-31")
                }
                if (first) {
                    first = false
                    val up = meses.filter { it.key !in cloud }
                    if (up.isNotEmpty()) { r.updateChildren(up.mapValues { fixMap(it.value) }); cloud.putAll(up) }
                }
                meses.clear(); meses.putAll(cloud)
                saveMeses(); emit()
            }
            override fun onCancelled(e: DatabaseError) {}
        }
        r.addValueEventListener(l)
        mesesListener = l
    }

    private fun fixMap(m: MonthFix) = mapOf("t" to m.total, "ok" to m.ok, "hasta" to m.hasta)
    private fun saveMeses() {
        if (!::prefs.isInitialized) return
        val o = JSONObject()
        for ((k, v) in meses) o.put(k, JSONObject(fixMap(v)))
        prefs.edit().putString("meses", o.toString()).apply()
    }
    private fun loadMeses() {
        try {
            val o = JSONObject(prefs.getString("meses", null) ?: return)
            for (k in o.keys()) { val v = o.getJSONObject(k); meses[k] = MonthFix(v.getInt("t"), v.getInt("ok"), v.getString("hasta")) }
        } catch (_: Exception) {}
    }

    /** Corrige el total de un mes; con null vuelve a sumar sus días. */
    fun setMonth(ym: String, m: MonthFix?) {
        if (m == null) meses.remove(ym) else meses[ym] = m.copy(ok = m.ok.coerceIn(0, m.total))
        saveMeses()
        officeRef?.child("meses")?.child(ym)?.setValue(meses[ym]?.let { fixMap(it) })
        emit()
    }

    /** Guarda el resumen de hoy calculado por la app (si no hay dato oficial de hoy). */
    private fun updateTodaySummary() {
        if (day.isEmpty()) return
        val lv = level()
        if (lv.total == 0) return
        val cur = resumen[day]
        if (cur != null && cur.official) return
        val ds = DaySum(lv.total, lv.ok, "app")
        if (cur == ds) return
        resumen[day] = ds
        saveResumenLocal()
        officeRef?.child("resumen")?.child(day)?.setValue(sumMap(ds))
    }

    /** Pone (o cambia) los números oficiales de un día, como salen en el reporte. */
    fun setOfficial(date: String, total: Int, ok: Int) {
        val ds = DaySum(total, ok.coerceIn(0, total), "reporte")
        resumen[date] = ds
        saveResumenLocal()
        officeRef?.child("resumen")?.child(date)?.setValue(sumMap(ds))
        emit()
    }

    /** Quita el dato oficial de un día (vuelve a usar lo que calculó la app, si hay). */
    fun clearOfficial(date: String) {
        resumen.remove(date)
        saveResumenLocal()
        officeRef?.child("resumen")?.child(date)?.removeValue()
        if (date == day) { updateTodaySummary(); emit(); return }
        // Recupera lo que la app había contado ese día (si se usó).
        loadHistory(KEEP_LOCAL_DAYS) { days ->
            val d = days.find { it.date == date }
            val lv = d?.let { levelOf(it.turns, it.baseTotal, it.baseOk, it.baseAt) }
            if (lv != null && lv.total > 0 && resumen[date] == null) {
                val ds = DaySum(lv.total, lv.ok, "app")
                resumen[date] = ds
                saveResumenLocal()
                officeRef?.child("resumen")?.child(date)?.setValue(sumMap(ds))
            }
            emit()
        }
    }

    /** Resumen de un día: hoy usa lo más completo entre lo de la app y el reporte. */
    fun daySum(date: String): DaySum? {
        val r = resumen[date]
        if (date != day) return r
        val lv = level()
        val live = if (lv.total > 0) DaySum(lv.total, lv.ok, "app") else null
        return when {
            r == null -> live
            live == null -> r
            r.official && r.total >= live.total -> r
            else -> live
        }
    }

    /** Total del mes (yyyy-MM): suma de todos sus días. */
    fun monthSum(ym: String): DaySum {
        val fix = meses[ym]
        val dates = (resumen.keys + day).filter { it.startsWith(ym) && (fix == null || it > fix.hasta) }.toSet()
        var t = fix?.total ?: 0; var ok = fix?.ok ?: 0
        for (dt in dates) daySum(dt)?.let { t += it.total; ok += it.ok }
        return DaySum(t, ok, "app")
    }

    fun monthsWithData(): List<String> =
        ((resumen.keys + day).map { it.substring(0, 7) } + meses.keys).toSortedSet().toList()

    private fun sumMap(d: DaySum) = mapOf("t" to d.total, "ok" to d.ok, "src" to d.src)

    private fun saveResumenLocal() {
        if (!::prefs.isInitialized) return
        val o = JSONObject()
        for ((k, v) in resumen) o.put(k, JSONObject().put("t", v.total).put("ok", v.ok).put("src", v.src))
        prefs.edit().putString("resumen", o.toString()).apply()
    }

    private fun loadResumenLocal() {
        val s = prefs.getString("resumen", null) ?: return
        try {
            val o = JSONObject(s)
            for (k in o.keys()) {
                val v = o.getJSONObject(k)
                resumen[k] = DaySum(v.optInt("t"), v.optInt("ok"), v.optString("src", "app"))
            }
        } catch (_: Exception) {}
    }

    /** Días 1 a 11 de diciembre de 2026 del reporte oficial (CAV Bogotá Calle 94). Se cargan una sola vez. */
    private fun seedReport() {
        if (prefs.getBoolean("seed_2026_12", false)) return
        val rows = listOf(
            "2026-12-01" to (265 to 214), "2026-12-02" to (230 to 155), "2026-12-03" to (239 to 141),
            "2026-12-04" to (267 to 218), "2026-12-05" to (172 to 161), "2026-12-07" to (224 to 156),
            "2026-12-09" to (291 to 214), "2026-12-10" to (255 to 192), "2026-12-11" to (254 to 236)
        )
        for ((date, v) in rows) if (resumen[date]?.official != true) setOfficial(date, v.first, v.second)
        prefs.edit().putBoolean("seed_2026_12", true).apply()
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
        scheduleSave()
        emit()
        dayRef?.updateChildren(updates)
    }

    private fun commitLetters() {
        scheduleSave()
        emit()
        officeRef?.child("letters")?.setValue(letters.toList())
    }

    private val saveTask = Runnable { saveNow() }
    /** El guardado en la tablet se agrupa para no trabar la app con cada toque. */
    private fun scheduleSave() {
        main.removeCallbacks(saveTask)
        main.postDelayed(saveTask, 500)
    }

    private fun saveNow() {
        if (!::prefs.isInitialized) return
        val o = JSONObject()
        o.put("letters", JSONArray(letters))
        o.put("day", day)
        val sq = JSONObject()
        for ((k, v) in seq) sq.put(k, v)
        o.put("seq", sq)
        o.put("turns", turnsToJson(turns))
        o.put("baseTotal", baseTotal)
        o.put("baseOk", baseOk)
        o.put("baseAt", baseAt)
        o.put("baseEst", baseEst)
        prefs.edit().putString("state", o.toString()).apply()
        updateTodaySummary()
    }

    private fun loadLocal(s: String) {
        val o = JSONObject(s)
        letters.clear(); seq.clear(); turns.clear()
        val la = o.optJSONArray("letters") ?: JSONArray()
        for (i in 0 until la.length()) letters.add(la.getString(i))
        val savedDay = o.optString("day", "")
        val list = turnsFromJson(o.optJSONArray("turns"))
        val bT = o.optInt("baseTotal", 0)
        val bO = o.optInt("baseOk", 0)
        val bA = o.optLong("baseAt", 0L)
        if (savedDay.isNotEmpty() && savedDay != day) {
            // Lo guardado es de otro día: pasa al historial.
            archiveLocal(savedDay, list, bT, bO, bA)
            return
        }
        if (savedDay.isEmpty()) {
            // Versión anterior: separa por día lo que haya.
            val byDay = list.groupBy { dateOf(it.created) }
            for ((d, l) in byDay) if (d != day) archiveLocal(d, l, 0, 0)
            turns.addAll(byDay[day] ?: emptyList())
        } else {
            turns.addAll(list)
        }
        val sq = o.optJSONObject("seq")
        if (sq != null) {
            val keys = sq.keys()
            while (keys.hasNext()) { val k = keys.next(); seq[k] = sq.getInt(k) }
        }
        baseTotal = bT
        baseOk = bO
        baseAt = bA
        baseEst = o.optBoolean("baseEst", false)
    }

    private fun readDay(s: DataSnapshot) {
        seq.clear(); turns.clear()
        for (c in s.child("seq").children) {
            val k = c.key ?: continue
            seq[k] = (c.getValue(Long::class.java) ?: 0L).toInt()
        }
        for ((l, n) in pendingSeq) if ((seq[l] ?: 0) < n) seq[l] = n
        for (c in s.child("turns").children) turnFrom(c)?.let { turns.add(it) }
        baseTotal = (s.child("baseTotal").getValue(Long::class.java) ?: 0L).toInt()
        baseOk = (s.child("baseOk").getValue(Long::class.java) ?: 0L).toInt()
        baseAt = s.child("baseAt").getValue(Long::class.java) ?: 0L
        baseEst = s.child("baseEst").getValue(Boolean::class.java) ?: false
    }

    private fun turnFrom(c: DataSnapshot): Turn? {
        val id = c.key ?: return null
        val l = c.child("letter").getValue(String::class.java) ?: return null
        return Turn(
            id, l,
            (c.child("num").getValue(Long::class.java) ?: 0L).toInt(),
            c.child("created").getValue(Long::class.java) ?: 0L,
            c.child("called").getValue(Long::class.java)
        )
    }

    private fun turnMap(t: Turn): Map<String, Any?> = mapOf(
        "letter" to t.letter, "num" to t.num, "created" to t.created, "called" to t.called
    )

    private fun dayMap(): Map<String, Any?> {
        val m = mutableMapOf<String, Any?>()
        if (turns.isNotEmpty()) m["turns"] = turns.associate { it.id to turnMap(it) }
        if (seq.isNotEmpty()) m["seq"] = seq.toMap()
        if (baseTotal > 0) { m["baseTotal"] = baseTotal; m["baseOk"] = baseOk; m["baseAt"] = baseAt; m["baseEst"] = baseEst }
        return m
    }

    private fun turnsToJson(list: List<Turn>): JSONArray {
        val ta = JSONArray()
        for (t in list) {
            ta.put(JSONObject().apply {
                put("id", t.id); put("letter", t.letter); put("num", t.num)
                put("created", t.created); put("called", t.called ?: JSONObject.NULL)
            })
        }
        return ta
    }

    private fun turnsFromJson(ta: JSONArray?): List<Turn> {
        val out = mutableListOf<Turn>()
        if (ta == null) return out
        for (i in 0 until ta.length()) {
            val t = ta.getJSONObject(i)
            out.add(Turn(
                t.getString("id"), t.getString("letter"), t.getInt("num"), t.getLong("created"),
                if (t.isNull("called")) null else t.getLong("called")
            ))
        }
        return out
    }
}
