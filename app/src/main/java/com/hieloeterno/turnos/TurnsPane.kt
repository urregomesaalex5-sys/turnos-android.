package com.hieloeterno.turnos

import android.graphics.Color
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Lo de todo el día: sacar turnos, ver quién espera y llamar. */
class TurnsPane(a: MainActivity) : Pane(a) {
    companion object {
        /** Qué cara pone Turnito según cómo va el día. */
        fun caraDe(lv: Level, goal: Int): Turnito.Cara = when {
            TurnStore.lateCount() > 0 -> Turnito.Cara.NERVIOS
            TurnStore.waiting.isEmpty() -> Turnito.Cara.DORMIDO
            lv.pct != null && lv.pct + 1e-9 >= goal -> Turnito.Cara.FELIZ
            else -> Turnito.Cara.TRANQUI
        }
    }

    private val dp = { v: Int -> a.dp(v) }
    private val xmas = Theme.xmas

    // Encabezado
    private val hero = FrameLayout(a)
    private val heroIn = a.column()
    private val pct = a.label("– %", if (a.wide) 52f else if (a.tight) 36f else 46f, Color.WHITE, BOLD).apply { maxLines = 1 }
    private val soft = Color.argb(225, 255, 255, 255)
    private val goalLine = a.label("", 15f, Color.WHITE, MED)
    private val bar = LevelBar(a, Color.argb(80, 0, 0, 0), Color.WHITE)
    private val mascot = Turnito(a)
    private var fraseHasta = 0L
    private val pills = a.row()
    private val pWait = pill(); private val pLate = pill(); private val pStreak = pill()
    private val sync = a.label("", 14f, soft, SEMI)
    // Barra delgada que queda al bajar (celular)
    private val slim = a.row()
    private val slimPct = a.label("– %", 22f, Color.WHITE, BOLD)
    private val slimInfo = a.label("", 15f, soft, MED)

    private val keys = KeyGrid(a, 3, false, { a.generate(it) }, { lettersDialog() })
    private val callBar = CallBar(a, false) { a.callNext() }

    // Calculadora
    private var estLetter: String? = null
    private var estOpen = a.wide
    private val estHead = a.label("", 16f, Col.INK, SEMI)
    private val estBody = a.column()
    private val estChips = ChipRow(a)
    private val estTell = a.label("", 34f, Col.ACC_TEXT, BOLD)
    private val estExact = a.label("", 16f, Col.INK, SEMI)
    private val estDetail = a.label("", 14f, Col.MUTE)
    private val estArrow = a.icon(R.drawable.ic_plus, Col.MUTE, 22)

    private val waitTitle = a.label("En espera", 22f, Col.INK, BOLD)
    private val waitBox = a.column()
    private val waitEmpty = a.emptyBox("Nadie en espera. Toca una letra para sacar un turno.")
    private val calledTitle = a.label("Llamados", 22f, Col.INK, BOLD)
    private val calledBox = a.column()
    private val calledEmpty = a.emptyBox("Aquí quedan los turnos que vas llamando.")
    private var calledMax = 6
    private val moreBtn = a.softBtn("Ver más") { calledMax = if (calledMax > 6) 6 else 60; render() }

    private val waits = SyncList<Turn, WaitRow>(waitBox, 8, { it.id },
        { t -> WaitRow(a, false, { a.call(t.id) }, { TurnStore.remove(t.id) }, snug = a.widthDp < 375 || a.wide && a.widthDp < 1000) },
        { v, t -> v.bind(t, TurnStore.now()) },
        { id -> if (TurnStore.turns.any { it.id == id }) 1 else -1 })
    private val called = SyncList<Turn, CalledRow>(calledBox, 0, { it.id },
        { t -> CalledRow(t.id) }, { v, t -> v.bind(t) },
        { id -> if (TurnStore.turns.none { it.id == id && it.called != null }) -1 else 0 })

    private lateinit var scroll: ScrollView
    override val view: View = if (a.wide) buildWide() else buildPhone()

    private fun pill() = a.label("", 15f, Color.WHITE, SEMI).apply {
        setPadding(a.dp(11), a.dp(6), a.dp(11), a.dp(7)); maxLines = 1
        background = rounded(Color.argb(55, 0, 0, 0), a.dp(14).toFloat())
    }
    fun keyOf(l: String): View? = keys.cell(l)
    val queueAnchor: View get() = waitTitle
    val bigCall: View get() = callBar
    fun cheer() = mascot.brinca()

    // ---------------- Armado ----------------

    private fun buildHero(): View {
        hero.background = gradient(Paleta.header(0)).apply {
            val r = dp(26).toFloat()
            cornerRadii = if (a.wide) FloatArray(8) { r } else floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
        }
        hero.clipToOutline = true
        hero.addView(Bolitas(a), flp(MATCH, MATCH))
        if (xmas) hero.addView(SnowView(a), flp(MATCH, MATCH))

        // Arriba: el %, Turnito y los botones redondos
        val top = a.row()
        val left = a.column()
        left.addView(sync)
        left.addView(pct, lp(WRAP, WRAP).top(dp(4)))
        top.addView(left, lp(0, WRAP, 1f))
        val m = dp(if (a.wide) 112 else if (a.tight) 72 else 92)
        top.addView(mascot, lp(m, m))
        mascot.setOnClickListener {
            it.tap(); mascot.brinca()
            fraseHasta = System.currentTimeMillis() + 5_000
            goalLine.text = Frases.otra()
            a.fiesta.burst(mascot, Color.parseColor("#FFC93C"), 14)
        }
        if (!a.wide) {
            val bs = a.column()
            val glass = Color.argb(50, 255, 255, 255)
            bs.addView(a.iconBtn(R.drawable.ic_bubble, "Burbuja flotante", Color.WHITE, glass) { a.toggleBubble() })
            bs.addView(a.iconBtn(if (Theme.dark) R.drawable.ic_sun else R.drawable.ic_moon, "Cambiar claro u oscuro", Color.WHITE, glass) { a.flipDark() }
                .apply { (layoutParams as LinearLayout.LayoutParams).topMargin = dp(6) })
            top.addView(bs, lp(WRAP, WRAP).apply { marginStart = dp(8) })
        }
        heroIn.addView(top)
        heroIn.addView(bar, lp(MATCH, WRAP).top(dp(6)))
        heroIn.addView(goalLine, lp(MATCH, WRAP).top(dp(7)))
        for (v in listOf(pWait, pLate, pStreak)) pills.addView(v, lp(WRAP, WRAP).apply { marginEnd = dp(7) })
        heroIn.addView(pills, lp(MATCH, WRAP).top(dp(10)))
        heroIn.setPadding(dp(20), dp(16), dp(20), dp(if (xmas) 34 else 20))
        heroIn.setOnClickListener { a.select(1) }
        hero.addView(heroIn, flp(MATCH, WRAP))
        if (xmas) hero.addView(Garland(a), flp(MATCH, WRAP, Gravity.BOTTOM))
        return hero
    }

    private fun section(title: TextView, action: View? = null) = a.row().apply {
        minimumHeight = dp(48)
        addView(title, lp(0, WRAP, 1f))
        if (action != null) addView(action)
    }

    private fun keysSection(): View = a.column().apply {
        addView(section(a.label("Sacar turno", 22f, Col.INK, BOLD),
            a.btn("Ajustar", Col.FIELD, Col.ACC_TEXT, 15f) { lettersDialog() }.apply { setPadding(dp(16), 0, dp(16), 0); minHeight = dp(40); minimumHeight = dp(40) }))
        addView(keys, lp(MATCH, WRAP).top(dp(4)))
    }

    private fun estSection(): View = a.column().apply {
        soft()
        val h = a.row().apply {
            setPadding(dp(18), dp(14), dp(16), dp(14))
            addView(estHead, lp(0, WRAP, 1f))
            if (!a.wide) {
                addView(estArrow)
                background = a.touch(Color.TRANSPARENT, 20)
                setOnClickListener { it.tap(); estOpen = !estOpen; render() }
            }
        }
        addView(h)
        estBody.setPadding(dp(18), 0, dp(18), dp(18))
        estBody.addView(estChips)
        estBody.addView(a.label("Dígale al cliente", 14f, Col.MUTE), lp(WRAP, WRAP).top(dp(14)))
        estBody.addView(estTell, lp(WRAP, WRAP).top(dp(2)))
        estBody.addView(estExact, lp(WRAP, WRAP).top(dp(10)))
        estBody.addView(estDetail, lp(WRAP, WRAP).top(dp(3)))
        addView(estBody)
    }

    private fun queue(c: LinearLayout, withCall: Boolean) {
        c.addView(section(waitTitle))
        if (withCall) c.addView(callBar, lp(MATCH, WRAP).apply { topMargin = dp(4); bottomMargin = dp(12) })
        else c.gap(4)
        c.addView(waitEmpty, lp(MATCH, WRAP))
        c.addView(waitBox, lp(MATCH, WRAP))
        c.gap(10)
        c.addView(section(calledTitle))
        c.gap(4)
        c.addView(calledEmpty, lp(MATCH, WRAP))
        calledBox.soft(18)
        c.addView(calledBox, lp(MATCH, WRAP))
        c.addView(moreBtn, lp(MATCH, WRAP).top(dp(8)))
        c.gap(24)
    }

    private fun buildPhone(): View {
        val root = FrameLayout(a)
        val col = a.column()
        scroll = ScrollView(a).apply { isVerticalScrollBarEnabled = false; addView(col) }
        col.addView(buildHero(), lp(MATCH, WRAP))
        val body = a.column().apply { setPadding(dp(14), dp(10), dp(14), 0) }
        body.addView(keysSection())
        body.addView(estSection(), lp(MATCH, WRAP).top(dp(12)))
        body.gap(8)
        queue(body, false)
        col.addView(body)
        root.addView(scroll, flp(MATCH, MATCH))

        // El encabezado grande se va encogiendo hasta esta barra delgada
        slim.background = gradient(Paleta.header(0))
        slim.addView(slimPct)
        slim.addView(slimInfo, lp(0, WRAP, 1f).apply { marginStart = dp(14) })
        slim.visibility = View.INVISIBLE
        slim.setOnClickListener { scroll.smoothScrollTo(0, 0) }
        root.addView(slim, flp(MATCH, WRAP))
        scroll.setOnScrollChangeListener { _, _, y, _, _ -> shrink(y) }
        return root
    }

    private fun shrink(y: Int) {
        val end = (hero.height - slim.height).coerceAtLeast(1)
        // El contenido del encabezado se desvanece y se queda un poco atrás (paralaje)
        val p = (y.toFloat() / end).coerceIn(0f, 1f)
        heroIn.alpha = (1f - p * 1.25f).coerceIn(0f, 1f)
        heroIn.translationY = y.coerceIn(0, end) * 0.35f
        val q = ((y - end * 0.72f) / (end * 0.28f)).coerceIn(0f, 1f)
        slim.visibility = if (q <= 0f) View.INVISIBLE else View.VISIBLE
        slim.alpha = q
        slim.elevation = if (y > end) dp(4).toFloat() else 0f
    }

    private fun buildWide(): View {
        val r = LinearLayout(a)
        val left = a.column().apply { setPadding(dp(20), 0, dp(12), dp(20)) }
        left.addView(buildHero(), lp(MATCH, WRAP))
        left.gap(6)
        left.addView(keysSection())
        left.addView(estSection(), lp(MATCH, WRAP).top(dp(14)))
        val right = a.column().apply { setPadding(dp(12), 0, dp(20), 0) }
        queue(right, true)
        scroll = ScrollView(a).apply { isVerticalScrollBarEnabled = false; addView(left) }
        val s2 = ScrollView(a).apply { isVerticalScrollBarEnabled = false; addView(right); id = View.generateViewId() }
        r.addView(scroll, lp(0, MATCH, 1.08f))
        r.addView(s2, lp(0, MATCH, 1f))
        return r
    }

    override fun insets(top: Int) {
        if (a.wide) view.setPadding(0, top + dp(10), 0, 0)
        else {
            heroIn.setPadding(dp(20), dp(12) + top, dp(20), dp(if (xmas) 32 else 18))
            slim.setPadding(dp(20), dp(12) + top, dp(20), dp(12))
        }
    }

    // ---------------- Pintar ----------------

    override fun render() {
        val now = TurnStore.now()
        val waiting = TurnStore.waiting
        val cl = TurnStore.calledList
        val late = TurnStore.lateCount(now)
        val lv = TurnStore.level()
        val goal = Goal.get(a)

        pct.countPct(lv.pct)
        slimPct.countPct(lv.pct)
        val fill = when { lv.pct == null -> soft; lv.pct >= 90 -> Color.parseColor("#6BF0A8"); lv.pct >= 60 -> Color.parseColor("#FFDD55"); else -> Color.WHITE }
        bar.set(lv.pct, goal, fill)
        if (System.currentTimeMillis() > fraseHasta) goalLine.text = Goal.text(lv, goal)
        mascot.cara = caraDe(lv, goal)
        pWait.text = "${waiting.size} en espera"
        pLate.visibility = if (late > 0) View.VISIBLE else View.GONE
        if (late > 0) {
            pLate.text = "$late ${if (late == 1) "vencido" else "vencidos"}"
            pLate.setTextColor(Color.parseColor("#C4122F"))
            pLate.background = rounded(Color.WHITE, dp(14).toFloat())
        }
        val racha = Racha.hoy()
        pStreak.visibility = if (racha >= 3) View.VISIBLE else View.GONE
        if (racha != lastStreak) { if (racha > lastStreak && lastStreak >= 0) pStreak.pop(1.3f); lastStreak = racha }
        pStreak.text = if (a.tight) "x$racha" else "Racha de $racha"
        pStreak.setTextColor(Col.DARK_INK)
        pStreak.background = rounded(Color.parseColor("#FFD23F"), dp(14).toFloat())
        slimInfo.text = "${waiting.size} en espera" + if (late > 0) " · $late ${if (late == 1) "vencido" else "vencidos"}" else ""
        when {
            TurnStore.office == null -> sync.text = greeting()
            TurnStore.online -> sync.text = greeting() + " · sincronizado"
            else -> sync.text = "Sin internet: guardando aquí"
        }
        sync.setTextColor(when {
            TurnStore.office == null || TurnStore.online -> Color.WHITE
            else -> Color.parseColor("#FFE066")
        })

        keys.render()
        if (a.wide) callBar.render(now)
        renderEstimate()

        waitTitle.text = if (waiting.isEmpty()) "En espera" else "En espera: ${waiting.size}"
        waitEmpty.visibility = if (waiting.isEmpty()) View.VISIBLE else View.GONE
        waits.set(waiting)

        calledTitle.text = if (cl.isEmpty()) "Llamados" else "Llamados: ${cl.size}"
        calledEmpty.visibility = if (cl.isEmpty()) View.VISIBLE else View.GONE
        called.set(cl.take(calledMax))
        moreBtn.visibility = if (cl.size > 6) View.VISIBLE else View.GONE
        moreBtn.text = if (calledMax > 6) "Ver menos" else "Ver más"
    }

    private var lastStreak = -1
    private fun greeting(): String {
        val c = java.util.Calendar.getInstance()
        val m = c.get(java.util.Calendar.MONTH); val d = c.get(java.util.Calendar.DAY_OF_MONTH)
        return when {
            m == 11 && d == 31 || m == 0 && d <= 2 -> "¡Feliz año nuevo!"
            xmas -> "¡Felices fiestas!"
            c.get(java.util.Calendar.HOUR_OF_DAY) < 12 -> "¡Buenos días!"
            c.get(java.util.Calendar.HOUR_OF_DAY) < 18 -> "¡Buenas tardes!"
            else -> "¡Buenas noches!"
        }
    }

    private fun renderEstimate() {
        if (estLetter != null && estLetter !in TurnStore.letters) estLetter = null
        val e = TurnStore.estimate(estLetter)
        estBody.visibility = if (estOpen) View.VISIBLE else View.GONE
        estHead.text = if (estOpen) "¿Cuánto va a esperar?" else (if (a.tight) "Espera: " else "¿Cuánto va a esperar?  ") + "${e.tellLow} a ${e.tellHigh} min"
        estArrow.setImageResource(if (estOpen) R.drawable.ic_minus else R.drawable.ic_plus)
        if (!estOpen) return
        val opts = listOf<String?>(null) + TurnStore.letters
        estChips.set(opts.map { (it ?: "Todas") to (it == estLetter) }) { i -> estLetter = opts[i]; renderEstimate() }
        estTell.text = "${e.tellLow} a ${e.tellHigh} minutos"
        val (ex, det) = estimateLines(e)
        estExact.text = ex
        estDetail.text = det
    }

    /** Un turno ya llamado. Al tocarlo se puede devolver o quitar. */
    private inner class CalledRow(private val id: String) : LinearLayout(a) {
        private val code = a.label("", 19f, Col.INK, BOLD)
        private val info = a.label("", 15f, Col.MUTE)
        private val w = a.label("", 16f, Col.OK, SEMI)
        init {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52)
            setPadding(dp(16), dp(6), dp(16), dp(6))
            code.minWidth = dp(66)
            info.maxLines = 1; w.maxLines = 1
            addView(code, lp(WRAP, WRAP).apply { marginEnd = dp(8) })
            addView(info, lp(0, WRAP, 1f))
            addView(w)
            background = a.touch(Color.TRANSPARENT, 18)
            setOnClickListener { it.tap(); details() }
        }
        fun bind(t: Turn) {
            val c = t.called ?: return
            val ms = c - t.created
            code.text = t.code; code.setTextColor(Paleta.text(t.letter))
            info.text = hm(c)
            w.text = "esperó ${dur(ms)}"
            w.setTextColor(waitColor(ms))
        }
        private fun details() {
            val t = TurnStore.turns.find { it.id == id } ?: return
            val c = t.called ?: return
            a.dialog().setTitle("Turno ${t.code}")
                .setMessage("Sacado a las ${hm(t.created)}\nLlamado a las ${hm(c)}\nEsperó ${dur(c - t.created)}")
                .setPositiveButton("Devolver a espera") { _, _ -> TurnStore.uncall(id) }
                .setNegativeButton("Quitar") { _, _ -> TurnStore.remove(id) }
                .setNeutralButton("Cerrar", null).show()
        }
    }

    // ---------------- Letras y numeración ----------------

    /** Un solo lugar para decir en qué número vamos, añadir letras y quitarlas. */
    private fun lettersDialog() {
        val box = a.column().apply { setPadding(dp(24), dp(8), dp(24), 0) }
        box.addView(a.label("Escribe el último número que ya salió de cada letra. El siguiente sigue desde ahí.", 15f, Col.MUTE))
        val rows = a.column()
        box.addView(rows, lp(MATCH, WRAP).top(dp(12)))
        val inputs = linkedMapOf<String, EditText>()
        val before = mutableMapOf<String, Int>()
        val gone = mutableSetOf<String>()
        fun add(l: String) {
            val last = TurnStore.seq[l] ?: 0
            before[l] = last
            val r = a.row()
            r.addView(a.label(l, 26f, Paleta.text(l), BOLD), lp(dp(52), WRAP))
            val f = a.field("0").apply { setText("$last"); gravity = Gravity.CENTER; setSelectAllOnFocus(true) }
            val step = { d: Int -> f.setText("${((f.text.toString().toIntOrNull() ?: 0) + d).coerceAtLeast(0)}") }
            r.addView(a.iconBtn(R.drawable.ic_minus, "Uno menos", Col.INK, Col.FIELD) { step(-1) })
            r.addView(f, lp(0, WRAP, 1f).apply { marginStart = dp(8); marginEnd = dp(8) })
            r.addView(a.iconBtn(R.drawable.ic_plus, "Uno más", Col.INK, Col.FIELD) { step(1) })
            r.addView(a.iconBtn(R.drawable.ic_trash, "Quitar la letra $l", Col.MUTE) { rows.removeView(r); inputs.remove(l); gone.add(l) })
            inputs[l] = f
            gone.remove(l)
            rows.addView(r, lp(MATCH, WRAP).apply { bottomMargin = dp(8) })
        }
        TurnStore.letters.forEach { add(it) }
        val r = a.row()
        val nl = a.field("Letra nueva", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS)
        r.addView(nl, lp(0, WRAP, 1f))
        r.addView(a.softBtn("Añadir") {
            val v = nl.text.toString().trim().uppercase().filter { it.isLetterOrDigit() }.take(3)
            if (v.isNotEmpty() && v !in inputs) add(v)
            nl.setText("")
        }, lp(WRAP, WRAP).apply { marginStart = dp(8) })
        box.addView(r, lp(MATCH, WRAP).top(dp(4)))
        val sc = ScrollView(a).apply { addView(box) }
        a.dialog().setTitle("Letras y numeración").setView(sc)
            .setPositiveButton("Guardar") { _, _ ->
                gone.filter { it in TurnStore.letters }.forEach { TurnStore.removeLetter(it) }
                inputs.keys.filter { it !in TurnStore.letters }.forEach { TurnStore.addLetter(it) }
                for ((l, f) in inputs) {
                    val n = f.text.toString().trim().toIntOrNull() ?: continue
                    if (n != before[l]) TurnStore.setSeq(l, n)
                }
            }
            .setNegativeButton("Cancelar", null).show()
    }
}
