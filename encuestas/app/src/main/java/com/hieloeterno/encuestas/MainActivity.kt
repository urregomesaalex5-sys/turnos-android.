package com.hieloeterno.encuestas

import android.Manifest
import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
private const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

class MainActivity : Activity() {

    private lateinit var face: SentinelFace
    private lateinit var chips: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var undoBtn: TextView
    private lateinit var dot: TextView
    private val tabViews = ArrayList<TextView>()
    private var tab = 0

    private val handler = Handler(Looper.getMainLooper())
    private val ageViews = HashMap<String, TextView>()
    private val glowDrawables = ArrayList<GradientDrawable>()
    private var glow: ValueAnimator? = null
    private var builtGlow: Set<String> = emptySet()
    private var lastPending = -1
    private var daysCache: List<DaySummary>? = null

    private val clockFmt = SimpleDateFormat("h:mm a", Locale("es", "CO"))

    private val changed: () -> Unit = { refresh(tab != 2) }
    private val tick = object : Runnable {
        override fun run() {
            updateLive()
            handler.postDelayed(this, 1000)
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    // ------------------------------------------------------------ ciclo de vida

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(this)
        window.statusBarColor = C.BG
        window.navigationBarColor = C.BG
        buildScreen()
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    override fun onStart() {
        super.onStart()
        Store.addListener(changed)
        Store.checkDay()
        WatchService.start(this)
        refresh()
        handler.post(tick)
    }

    override fun onStop() {
        Store.removeListener(changed)
        handler.removeCallbacks(tick)
        glow?.cancel()
        super.onStop()
    }

    // ------------------------------------------------------------ pantalla

    private fun buildScreen() {
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(C.BG)
            fitsSystemWindows = true
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(6), dp(14), dp(6))
        }
        outer.addView(root, LinearLayout.LayoutParams(MATCH, MATCH))

        // Barra de arriba
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        top.addView(mono("SENTINEL // ENCUESTAS", 12f, C.CYAN, true), LinearLayout.LayoutParams(0, WRAP, 1f))
        undoBtn = mono("↩ DESHACER", 12f, C.AMBER, true).apply {
            setPadding(dp(10), dp(6), dp(10), dp(6))
            visibility = View.GONE
            setOnClickListener { Store.undoLast() }
        }
        top.addView(undoBtn)
        dot = mono("●", 14f, C.MUTE, true).apply { setPadding(dp(8), 0, 0, 0) }
        top.addView(dot)
        root.addView(top, LinearLayout.LayoutParams(MATCH, WRAP))

        face = SentinelFace(this)
        root.addView(face, LinearLayout.LayoutParams(MATCH, dp(220)))

        chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        root.addView(chips, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(4) })

        val tabs = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("PENDIENTES", "HISTORIAL", "AJUSTES").forEachIndexed { i, name ->
            val t = mono(name, 12f, C.MUTE, true).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, dp(12))
                setOnClickListener { tab = i; daysCache = null; refresh(true) }
            }
            tabViews.add(t)
            tabs.addView(t, LinearLayout.LayoutParams(0, WRAP, 1f))
        }
        root.addView(tabs, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(6) })

        val scroll = ScrollView(this).apply { isFillViewport = false }
        content = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(content, ViewGroup.LayoutParams(MATCH, WRAP))
        root.addView(scroll, LinearLayout.LayoutParams(MATCH, 0, 1f))

        setContentView(outer)
    }

    private fun mono(text: String, size: Float, color: Int, bold: Boolean = false): TextView =
        TextView(this).apply {
            this.text = text
            textSize = size
            setTextColor(color)
            typeface = if (bold) Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) else Typeface.MONOSPACE
            letterSpacing = 0.06f
        }

    private fun box(color: Int, stroke: Int, radius: Int, strokeW: Int = 1): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            setStroke(dp(strokeW), stroke)
        }

    private fun resultName(r: String): String = when (r) {
        FELIZ -> "Feliz"
        MEDIO -> "Medio"
        BRAVO -> "Bravo"
        NIEGA -> "Se niega"
        else -> "Se fue"
    }

    private fun resultColor(r: String): Int = when (r) {
        FELIZ -> C.GREEN
        MEDIO -> C.AMBER
        BRAVO -> C.RED
        NIEGA -> C.VIOLET
        else -> C.MUTE
    }

    private fun resultIcon(r: String): String = when (r) {
        FELIZ -> "😀"
        MEDIO -> "😐"
        BRAVO -> "😡"
        NIEGA -> "🚫"
        else -> "🚶"
    }

    private fun waitText(ms: Long): String {
        val s = ms / 1000
        val m = s / 60
        return if (m >= 60) String.format(Locale.US, "%d h %02d", m / 60, m % 60)
        else String.format(Locale.US, "%d:%02d", m, s % 60)
    }

    private fun ageColor(ms: Long): Int = when {
        ms >= Store.GLOW_AT -> C.RED
        ms >= Store.BELL_FIRST -> C.AMBER
        else -> C.CYAN
    }

    // ------------------------------------------------------------ refrescar

    private fun refresh(rebuild: Boolean = true) {
        val pend = Store.pending()
        if (lastPending >= 0 && pend.size > lastPending) face.pulse()
        lastPending = pend.size

        updateFace(pend)
        dot.setTextColor(if (Store.online) C.GREEN else C.RED)
        val last = Store.lastMarkId
        undoBtn.visibility = if (last != null && Store.marks.containsKey(last)) View.VISIBLE else View.GONE

        // chips de resultados
        chips.removeAllViews()
        listOf(FELIZ, MEDIO, BRAVO, NIEGA, FUE).forEach { r ->
            val c = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                background = box(C.CARD, C.LINE, 10)
                setPadding(0, dp(6), 0, dp(6))
            }
            c.addView(mono(Store.count(r).toString(), 16f, resultColor(r), true).apply { gravity = Gravity.CENTER })
            c.addView(mono(resultName(r).uppercase(Locale.ROOT), 8f, C.MUTE).apply { gravity = Gravity.CENTER })
            chips.addView(c, LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginEnd = dp(4); marginStart = dp(0) })
        }

        tabViews.forEachIndexed { i, t ->
            t.setTextColor(if (i == tab) C.CYAN else C.MUTE)
            t.paintFlags = if (i == tab) t.paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
            else t.paintFlags and android.graphics.Paint.UNDERLINE_TEXT_FLAG.inv()
        }

        if (rebuild) buildContent(pend)
    }

    private fun updateFace(pend: List<CalledTurn>) {
        var maxAge = 0L
        for (t in pend) maxAge = maxOf(maxAge, Store.ageOf(t))
        face.mode = when {
            pend.isEmpty() -> SentinelFace.Mode.IDLE
            maxAge >= Store.GLOW_AT -> SentinelFace.Mode.ALERT
            maxAge >= Store.BELL_FIRST -> SentinelFace.Mode.WARN
            else -> SentinelFace.Mode.ACTIVE
        }
        val p = Store.pct()
        face.big = if (p == null) "–" else String.format(Locale.US, "%.1f%%", p)
        face.small = "ENCUESTAS"
        face.sub = when {
            Store.office != null && !Store.started -> "SIN INICIAR"
            pend.isEmpty() -> "AL DIA"
            else -> "${pend.size} SIN MARCAR"
        }
        face.invalidate()
    }

    /** Cada segundo: edades, colores y cuando un turno pasa a brillar. */
    private fun updateLive() {
        Store.checkDay()
        val pend = Store.pending()
        updateFace(pend)
        for (t in pend) {
            val age = Store.ageOf(t)
            ageViews[t.id]?.apply {
                text = waitText(age)
                setTextColor(ageColor(age))
            }
        }
        if (tab == 0) {
            val g = pend.filter { Store.ageOf(it) >= Store.GLOW_AT }.map { it.id }.toSet()
            if (g != builtGlow) buildContent(pend)
        }
    }

    // ------------------------------------------------------------ contenido

    private fun buildContent(pend: List<CalledTurn>) {
        glow?.cancel()
        glowDrawables.clear()
        ageViews.clear()
        content.removeAllViews()
        builtGlow = pend.filter { Store.ageOf(it) >= Store.GLOW_AT }.map { it.id }.toSet()
        when (tab) {
            0 -> buildPending(pend)
            1 -> buildHistory()
            else -> buildSettings()
        }
        if (glowDrawables.isNotEmpty()) {
            glow = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 650
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                addUpdateListener { a ->
                    val f = a.animatedValue as Float
                    val col = blend(C.DARKRED, C.RED, f)
                    for (d in glowDrawables) d.setStroke(dp(2), col)
                }
                start()
            }
        }
    }

    private fun blend(a: Int, b: Int, f: Float): Int {
        val r = (Color.red(a) + (Color.red(b) - Color.red(a)) * f).toInt()
        val g = (Color.green(a) + (Color.green(b) - Color.green(a)) * f).toInt()
        val bl = (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f).toInt()
        return Color.rgb(r, g, bl)
    }

    private fun note(text: String): TextView =
        mono(text, 12f, C.MUTE).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(28), dp(8), dp(8))
        }

    private fun buildPending(pend: List<CalledTurn>) {
        if (Store.office == null) {
            content.addView(note("SIN CONEXION\nPon el código de oficina en AJUSTES"))
            return
        }
        if (!Store.started) {
            content.addView(note("Los turnos que ya estaban hoy no cuentan.\nDale iniciar y empieza a contar desde este momento."))
            content.addView(softButton("INICIAR", C.CYAN) {
                Store.start()
                face.pulse()
            }, LinearLayout.LayoutParams(MATCH, dp(56)).apply { topMargin = dp(8) })
            return
        }
        if (pend.isEmpty()) {
            content.addView(note("SIN PENDIENTES\nCuando se llame un turno aparece aquí"))
            return
        }
        // Primero los que brillan, luego el más nuevo arriba.
        val sorted = pend.sortedWith(
            compareByDescending<CalledTurn> { Store.ageOf(it) >= Store.GLOW_AT }
                .thenByDescending { it.calledAt }
        )
        for (t in sorted) content.addView(pendingCard(t), LinearLayout.LayoutParams(MATCH, WRAP).apply {
            topMargin = dp(8)
        })
    }

    private fun pendingCard(t: CalledTurn): View {
        val age = Store.ageOf(t)
        val glowing = age >= Store.GLOW_AT
        val bg = box(C.CARD, if (glowing) C.RED else C.LINE, 14, if (glowing) 2 else 1)
        if (glowing) glowDrawables.add(bg)

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = bg
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setOnClickListener { openSheet(t) }
        }
        val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val left = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        left.addView(mono(t.code, 26f, C.TEXT, true))
        left.addView(mono("llamado " + clockFmt.format(Date(t.calledAt)), 11f, C.MUTE))
        row.addView(left, LinearLayout.LayoutParams(0, WRAP, 1f))
        val ageTv = mono(waitText(age), 22f, ageColor(age), true)
        ageViews[t.id] = ageTv
        row.addView(ageTv)
        card.addView(row)

        if (glowing) {
            card.addView(mono("¿SIGUE ACTIVO?", 12f, C.RED, true).apply { setPadding(0, dp(10), 0, dp(6)) })
            val btns = LinearLayout(this)
            btns.addView(
                softButton("Sigue atendiendo", C.CYAN) { Store.stillActive(t) },
                LinearLayout.LayoutParams(0, dp(44), 1f).apply { marginEnd = dp(6) }
            )
            btns.addView(
                softButton("Ya se fue", C.RED) { openSheet(t) },
                LinearLayout.LayoutParams(0, dp(44), 1f)
            )
            card.addView(btns)
        }
        return card
    }

    private fun softButton(label: String, color: Int, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            textSize = 13f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            setTextColor(color)
            background = box(Color.TRANSPARENT, color, 10)
            stateListAnimator = null
            minHeight = 0; minimumHeight = 0
            setOnClickListener { onClick() }
        }

    // ------------------------------------------------------------ marcar un turno

    private fun openSheet(t: CalledTurn) {
        var selResult: String? = null
        var selModule: Int? = null

        val dialog = Dialog(this)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)

        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(C.CARD)
                setStroke(dp(1), C.CYAN)
                cornerRadii = floatArrayOf(dp(20).toFloat(), dp(20).toFloat(), dp(20).toFloat(), dp(20).toFloat(), 0f, 0f, 0f, 0f)
            }
            setPadding(dp(16), dp(16), dp(16), dp(20))
        }
        sheet.addView(mono("${t.code}  ·  ${waitText(Store.ageOf(t))}", 18f, C.TEXT, true))
        sheet.addView(mono("RESULTADO", 11f, C.MUTE).apply { setPadding(0, dp(12), 0, dp(6)) })

        val resultButtons = HashMap<String, TextView>()
        val moduleButtons = HashMap<Int, TextView>()

        fun styleResult() {
            for ((r, b) in resultButtons) {
                val on = r == selResult
                b.setTextColor(if (on) Color.BLACK else resultColor(r))
                b.background = box(if (on) resultColor(r) else Color.TRANSPARENT, resultColor(r), 12)
            }
        }
        fun styleModule() {
            for ((m, b) in moduleButtons) {
                val on = m == selModule
                b.setTextColor(if (on) Color.BLACK else C.CYAN)
                b.background = box(if (on) C.CYAN else Color.TRANSPARENT, C.CYAN, 10)
            }
        }
        fun save() {
            val r = selResult ?: return
            val m = selModule ?: 0
            if (r != FUE && m == 0) return
            Store.mark(t, r, m)
            face.pulse()
            dialog.dismiss()
        }

        fun resultButton(r: String): TextView = TextView(this).apply {
            text = resultIcon(r) + " " + (if (r == NIEGA) "Cliente se niega" else resultName(r))
            textSize = 14f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(4), dp(14), dp(4), dp(14))
            resultButtons[r] = this
            setOnClickListener {
                selResult = r
                styleResult()
                save()
            }
        }

        val row1 = LinearLayout(this)
        listOf(FELIZ, MEDIO, BRAVO).forEach { r ->
            row1.addView(resultButton(r), LinearLayout.LayoutParams(0, WRAP, 1f).apply { marginEnd = dp(6) })
        }
        sheet.addView(row1)
        val row2 = LinearLayout(this)
        row2.addView(resultButton(NIEGA), LinearLayout.LayoutParams(0, WRAP, 2f).apply { topMargin = dp(6); marginEnd = dp(6) })
        row2.addView(resultButton(FUE), LinearLayout.LayoutParams(0, WRAP, 1f).apply { topMargin = dp(6); marginEnd = dp(6) })
        sheet.addView(row2)

        sheet.addView(mono("MÓDULO", 11f, C.MUTE).apply { setPadding(0, dp(14), 0, dp(6)) })
        val from = Store.moduleFrom
        val to = Store.moduleTo
        val mods = (from..to).toList()
        mods.chunked(6).forEach { chunk ->
            val r = LinearLayout(this)
            for (m in chunk) {
                val b = TextView(this).apply {
                    text = m.toString()
                    textSize = 16f
                    typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
                    gravity = Gravity.CENTER
                    moduleButtons[m] = this
                    setOnClickListener {
                        selModule = m
                        styleModule()
                        save()
                    }
                }
                r.addView(b, LinearLayout.LayoutParams(0, dp(48), 1f).apply {
                    topMargin = dp(6); marginEnd = dp(6)
                })
            }
            // rellena la última fila para que los botones queden del mismo ancho
            repeat(6 - chunk.size) {
                r.addView(View(this), LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginEnd = dp(6) })
            }
            sheet.addView(r)
        }
        sheet.addView(mono("Se guarda al tocar resultado y módulo.", 10f, C.MUTE).apply { setPadding(0, dp(12), 0, 0) })

        styleResult()
        styleModule()

        dialog.setContentView(sheet)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(MATCH, WRAP)
            setGravity(Gravity.BOTTOM)
            setDimAmount(0.7f)
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        }
        dialog.show()
    }

    // ------------------------------------------------------------ historial

    private fun section(title: String): TextView =
        mono(title, 11f, C.MUTE).apply { setPadding(0, dp(16), 0, dp(6)) }

    private fun buildHistory() {
        content.addView(section("HOY · ${Store.day}"))
        val total = Store.marks.size
        val summary = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = box(C.CARD, C.LINE, 14)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        summary.addView(mono("Atenciones marcadas: $total", 13f, C.TEXT))
        summary.addView(mono("Encuestas hechas: ${Store.doneCount()}", 13f, C.GREEN))
        if (Store.baseTotal > 0 || Store.baseDone > 0) {
            summary.addView(mono("Base de la oficina: ${Store.baseDone} de ${Store.baseTotal}", 12f, C.MUTE))
        }
        val p = Store.pct()
        summary.addView(mono(if (p == null) "Sin datos" else String.format(Locale.US, "Nivel: %.1f %%", p), 15f, C.CYAN, true)
            .apply { setPadding(0, dp(6), 0, 0) })
        content.addView(summary)

        content.addView(section("POR MÓDULO"))
        val perMod = Store.marks.values.filter { it.module > 0 }.groupBy { it.module }
        if (perMod.isEmpty()) {
            content.addView(mono("Aún no hay marcas hoy.", 12f, C.MUTE))
        } else {
            val maxN = perMod.values.maxOf { it.size }
            for (m in perMod.keys.sorted()) {
                val list = perMod[m] ?: continue
                val done = list.count { it.result in DONE }
                val rest = list.size - done
                val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
                row.addView(mono(String.format(Locale.US, "%2d", m), 13f, C.TEXT, true),
                    LinearLayout.LayoutParams(dp(30), WRAP))
                val bar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                if (done > 0) bar.addView(View(this).apply { setBackgroundColor(C.CYAN) },
                    LinearLayout.LayoutParams(0, dp(10), done.toFloat()))
                if (rest > 0) bar.addView(View(this).apply { setBackgroundColor(C.VIOLET) },
                    LinearLayout.LayoutParams(0, dp(10), rest.toFloat()))
                val holder = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                holder.addView(bar, LinearLayout.LayoutParams(0, WRAP, list.size.toFloat()))
                if (maxN > list.size) holder.addView(View(this), LinearLayout.LayoutParams(0, dp(10), (maxN - list.size).toFloat()))
                row.addView(holder, LinearLayout.LayoutParams(0, WRAP, 1f))
                row.addView(mono("  ${list.size}", 12f, C.MUTE))
                content.addView(row, LinearLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dp(4) })
            }
            content.addView(mono("cian = encuesta hecha · violeta = se niega / se fue", 10f, C.MUTE)
                .apply { setPadding(0, dp(6), 0, 0) })
        }

        content.addView(softButton("Copiar CSV de hoy", C.CYAN) {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("encuestas", Store.csvToday()))
            Toast.makeText(this, "CSV copiado", Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(MATCH, dp(46)).apply { topMargin = dp(16) })

        content.addView(section("DÍAS ANTERIORES"))
        val daysBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content.addView(daysBox)
        fun fill(list: List<DaySummary>) {
            daysBox.removeAllViews()
            val past = list.filter { it.date != Store.day }
            if (past.isEmpty()) {
                daysBox.addView(mono("Sin días anteriores.", 12f, C.MUTE))
                return
            }
            for (d in past) {
                val pct = if (d.total == 0) 0.0 else d.done * 100.0 / d.total
                val row = LinearLayout(this).apply { setPadding(0, dp(5), 0, dp(5)) }
                row.addView(mono(d.date, 13f, C.TEXT), LinearLayout.LayoutParams(0, WRAP, 1f))
                row.addView(mono("${d.done}/${d.total}", 12f, C.MUTE))
                row.addView(mono(String.format(Locale.US, "  %.1f%%", pct), 13f, C.CYAN, true))
                daysBox.addView(row)
            }
        }
        val cached = daysCache
        if (cached != null) {
            fill(cached)
        } else {
            daysBox.addView(mono("cargando…", 12f, C.MUTE))
            Store.summarizeDays { list ->
                daysCache = list
                if (tab == 1) fill(list)
            }
        }
    }

    // ------------------------------------------------------------ ajustes

    private fun input(hint: String, value: String, numeric: Boolean): EditText =
        EditText(this).apply {
            setText(value)
            this.hint = hint
            textSize = 15f
            setTextColor(C.TEXT)
            setHintTextColor(C.MUTE)
            typeface = Typeface.MONOSPACE
            if (numeric) inputType = InputType.TYPE_CLASS_NUMBER
            background = box(C.CARD, C.LINE, 10)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }

    private fun buildSettings() {
        content.addView(section("OFICINA"))
        val code = input("código de la oficina", Store.office ?: "", false)
        content.addView(code, LinearLayout.LayoutParams(MATCH, WRAP))
        content.addView(mono("El mismo código que usan las tablets en la app de Turnos.", 10f, C.MUTE)
            .apply { setPadding(0, dp(4), 0, dp(6)) })
        content.addView(softButton("Conectar", C.CYAN) {
            if (Store.connect(code.text.toString())) {
                daysCache = null
                Toast.makeText(this, "Conectado", Toast.LENGTH_SHORT).show()
                tab = 0
                refresh()
            } else {
                Toast.makeText(this, "Código no válido (mínimo 8 caracteres)", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(MATCH, dp(46)))

        content.addView(section("CONTEO DE HOY"))
        content.addView(mono(
            if (Store.started) "Contando desde las " + clockFmt.format(Date(Store.startAt)) else "Aún no has dado iniciar hoy.",
            12f, C.MUTE
        ))
        content.addView(softButton(if (Store.started) "Reiniciar desde ahora" else "INICIAR", C.AMBER) {
            Store.start()
            Toast.makeText(this, "Contando desde ahora", Toast.LENGTH_SHORT).show()
        }, LinearLayout.LayoutParams(MATCH, dp(46)).apply { topMargin = dp(8) })

        content.addView(section("MÓDULOS QUE SE USAN"))
        val mrow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val from = input("desde", Store.moduleFrom.toString(), true)
        val to = input("hasta", Store.moduleTo.toString(), true)
        mrow.addView(from, LinearLayout.LayoutParams(0, WRAP, 1f))
        mrow.addView(mono("  a  ", 14f, C.MUTE))
        mrow.addView(to, LinearLayout.LayoutParams(0, WRAP, 1f))
        content.addView(mrow)
        content.addView(softButton("Guardar rango", C.CYAN) {
            val f = from.text.toString().toIntOrNull()
            val t = to.text.toString().toIntOrNull()
            if (f == null || t == null || f < 1 || t > 99 || f > t) {
                Toast.makeText(this, "Rango no válido", Toast.LENGTH_SHORT).show()
            } else {
                Store.moduleFrom = f
                Store.moduleTo = t
                Toast.makeText(this, "Módulos $f a $t", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(MATCH, dp(46)).apply { topMargin = dp(8) })

        content.addView(section("LO QUE LLEVA LA OFICINA HOY"))
        val brow = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        val bt = input("atenciones", Store.baseTotal.toString(), true)
        val bd = input("encuestas", Store.baseDone.toString(), true)
        brow.addView(bt, LinearLayout.LayoutParams(0, WRAP, 1f))
        brow.addView(mono("  /  ", 14f, C.MUTE))
        brow.addView(bd, LinearLayout.LayoutParams(0, WRAP, 1f))
        content.addView(brow)
        content.addView(mono("Atenciones y encuestas hechas que ya llevaba la oficina cuando llegaste; la app sigue sumando desde ahí.", 10f, C.MUTE)
            .apply { setPadding(0, dp(4), 0, dp(6)) })
        content.addView(softButton("Guardar base", C.CYAN) {
            val a = bt.text.toString().toIntOrNull() ?: 0
            val e = bd.text.toString().toIntOrNull() ?: 0
            if (e > a) {
                Toast.makeText(this, "Las encuestas no pueden ser más que las atenciones", Toast.LENGTH_SHORT).show()
            } else {
                Store.setBase(a, e)
                Toast.makeText(this, "Base guardada", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(MATCH, dp(46)))

        content.addView(section("AVISOS"))
        val alerts = CheckBox(this).apply {
            text = "Sonido al llamar un turno y campanita"
            setTextColor(C.TEXT)
            isChecked = Store.alertsOn
            setOnCheckedChangeListener { _, on -> Store.alertsOn = on }
        }
        content.addView(alerts)
        content.addView(mono(
            "Campanita: a los 10 min sin marcar y luego cada 5 min.\nBrillo y pregunta ¿sigue activo?: a los 30 min.",
            10f, C.MUTE
        ).apply { setPadding(0, dp(4), 0, dp(24)) })
    }
}
