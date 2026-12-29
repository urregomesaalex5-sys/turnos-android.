package com.hieloeterno.turnos

import android.graphics.Color
import android.text.InputType
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView

/** Encabezado de las pestañas que no son Turnos y su contenido en una o dos columnas. */
class Page(private val a: MainActivity, title: String, tab: Int, ic: Int, private val twoCols: Boolean = true) {
    private val bar = a.row()
    val pct = a.label("", 18f, Color.WHITE, SEMI)
    val extra = a.row()
    val top = a.column()
    private val left = a.column()
    private val right = a.column()
    val scroll = ScrollView(a).apply { isVerticalScrollBarEnabled = false }
    val view: View
    private val split = a.wide && twoCols

    init {
        val col = a.column()
        val night = !a.wide
        val head = FrameLayout(a)
        if (night) {
            head.background = gradient(Paleta.header(tab)).apply { val r = a.dp(24).toFloat(); cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r) }
            head.clipToOutline = true
            head.addView(Bolitas(a), flp(MATCH, MATCH))
        }
        head.addView(bar, flp(MATCH, WRAP))
        bar.addView(if (night) a.icon(ic, Color.WHITE, 28) else a.badge(ic, Paleta.tabs[tab], 44))
        bar.addView(a.label(title, if (a.wide) 30f else 24f, if (night) Color.WHITE else Col.INK, BOLD), lp(0, WRAP, 1f).apply { marginStart = a.dp(12) })
        if (night) bar.addView(pct)
        bar.addView(extra)
        col.addView(head, lp(MATCH, WRAP))
        val body = a.column()
        val side = a.dp(if (a.wide) 20 else 14)
        body.setPadding(side, a.dp(if (a.wide) 4 else 14), side, a.dp(28))
        body.addView(top)
        if (split) {
            val r = LinearLayout(a)
            r.addView(left, lp(0, WRAP, 1f).apply { marginEnd = a.dp(8) })
            r.addView(right, lp(0, WRAP, 1f).apply { marginStart = a.dp(8) })
            body.addView(r)
        } else body.addView(left, lp(if (a.wide) a.dp(640) else MATCH, WRAP))
        scroll.addView(body)
        col.addView(scroll, lp(MATCH, 0, 1f))
        view = col
    }
    fun card(v: View, second: Boolean = false) {
        (if (split && second) right else left).addView(v, lp(MATCH, WRAP).apply { bottomMargin = a.dp(14) })
    }
    fun insets(t: Int) {
        val s = a.dp(20)
        bar.setPadding(s, t + a.dp(if (a.wide) 14 else 12), s, a.dp(14))
    }
}

/** Nivel de servicio: cómo vamos, metas y el % que manda la jefe. */
class LevelPane(a: MainActivity) : Pane(a) {
    private val page = Page(a, "Nivel de servicio", 1, R.drawable.ic_gauge)
    override val view = page.view
    private val dp = { v: Int -> a.dp(v) }

    private val gauge = Gauge(a)
    private val mascot = Turnito(a).apply { setOnClickListener { it.tap(); brinca(); mood.text = Frases.otra() } }
    private val mood: android.widget.TextView by lazy { a.label("", 17f, Col.INK, SEMI) }
    private val splitTitle = a.label("", 14f, Col.MUTE)
    private val split = WaitSplit(a)
    private val goalSeg = Segment(a) { Goal.set(a, Goal.options[it]); render() }
    private val goalText = a.label("", 17f, Col.INK, SEMI)
    private val monthTitle = a.label("", 19f, Col.INK, BOLD)
    private val monthPct = a.label("", 30f, Col.INK, BOLD)
    private val monthBar = LevelBar(a, Col.FIELD, Col.INK)
    private val monthSub = a.label("", 15f, Col.MUTE)
    private val monthSeg = Segment(a) { MonthGoal.set(a, MonthGoal.options[it]); render() }
    private val monthTail = a.label("", 16f, Col.INK, SEMI)
    private val pctIn = a.field("% actual, ej. 85,5", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        .apply { keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789.,") }
    private val totalIn = a.field("Turnos (opcional)")
    private val baseInfo = a.label("", 15f, Col.INK, MED)
    private val clearBtn = a.softBtn("Quitar base") { TurnStore.clearBase() }

    init {
        val g = a.column(18).apply { soft() }
        g.addView(gauge, lp(MATCH, dp(250)))
        g.addView(a.row().apply { gravity = android.view.Gravity.CENTER; addView(mascot, lp(dp(72), dp(72))); addView(mood, lp(WRAP, WRAP).apply { marginStart = dp(8) }) }, lp(MATCH, WRAP))
        page.card(g)

        val s = a.cardBox("Cuánto han esperado", null, R.drawable.ic_clock, Paleta.tabs[2])
        s.addView(splitTitle, lp(WRAP, WRAP).top(dp(3)))
        s.addView(split, lp(MATCH, WRAP).top(dp(14)))
        page.card(s, second = true)

        val d = a.cardBox("Meta del día", null, R.drawable.ic_flag, Paleta.tabs[3])
        d.addView(goalSeg, lp(MATCH, WRAP).top(dp(12)))
        d.addView(goalText, lp(MATCH, WRAP).top(dp(14)))
        page.card(d)

        val m = a.column(18).apply { soft(24) }
        m.addView(a.row().apply { addView(a.badge(R.drawable.ic_calendar, Color.parseColor("#D9560B"))); addView(monthTitle, lp(0, WRAP, 1f).apply { marginStart = dp(12) }) })
        m.addView(monthPct, lp(WRAP, WRAP).top(dp(10)))
        m.addView(monthBar, lp(MATCH, WRAP).top(dp(8)))
        m.addView(monthSub, lp(WRAP, WRAP).top(dp(6)))
        m.addView(monthSeg, lp(MATCH, WRAP).top(dp(14)))
        m.addView(monthTail, lp(MATCH, WRAP).top(dp(14)))
        page.card(m, second = true)

        val b = a.cardBox("Poner el % que mandó la jefe", "La app sigue calculando desde ahí. Si no sabes cuántos turnos van, deja ese campo vacío y ella los estima.", R.drawable.ic_percent, Color.parseColor("#008C99"))
        b.addView(pctIn, lp(MATCH, WRAP).top(dp(14)))
        b.addView(totalIn, lp(MATCH, WRAP).top(dp(8)))
        b.addView(a.mainBtn("Poner") { setBase() }, lp(MATCH, WRAP).top(dp(10)))
        b.addView(baseInfo, lp(MATCH, WRAP).top(dp(14)))
        b.addView(clearBtn, lp(MATCH, WRAP).top(dp(8)))
        page.card(b)
    }

    override fun insets(top: Int) = page.insets(top)

    override fun render() {
        val lv = TurnStore.level()
        val goal = Goal.get(a)
        gauge.set(lv.pct, goal, if (lv.total == 0) "sin turnos llamados" else "${MonthGoal.fmtN(lv.ok)} de ${MonthGoal.fmtN(lv.total)} a tiempo")
        val n = lv.upTo5 + lv.upTo10 + lv.upTo15 + lv.over15
        splitTitle.text = if (TurnStore.baseTotal > 0) "$n turnos llamados después de poner la base" else if (n == 0) "Todavía no hay turnos llamados" else "$n turnos llamados hoy"
        split.set(lv)
        val cara = TurnsPane.caraDe(lv, goal)
        if (cara != mascot.cara || mood.text.isEmpty()) {
            mascot.cara = cara
            mood.text = when (cara) {
                Turnito.Cara.FELIZ -> "¡Vamos ganando!"
                Turnito.Cara.NERVIOS -> "Hay que apurarle"
                Turnito.Cara.DORMIDO -> "Todo tranquilo"
                else -> "Vamos que se puede"
            }
        }
        goalSeg.set(Goal.options.map { "$it %" }, Goal.options.indexOf(goal))
        goalText.text = Goal.text(lv, goal)
        goalText.setTextColor(if (lv.pct == null) Col.MUTE else if (lv.pct + 1e-9 >= goal) Col.OK else Col.INK)

        val ym = TurnStore.day.substring(0, 7)
        val mg = MonthGoal.get(a)
        val m = TurnStore.monthSum(ym)
        monthTitle.text = "Meta de ${MonthGoal.monthName(ym).lowercase()}"
        monthPct.countPct(m.pct); monthPct.setTextColor(levelColor(m.pct))
        monthBar.set(m.pct, mg, levelFill(m.pct))
        monthSub.text = if (m.total == 0) "Sin datos este mes" else "${MonthGoal.fmtN(m.ok)} de ${MonthGoal.fmtN(m.total)} a tiempo"
        monthSeg.set(MonthGoal.options.map { "$it %" }, MonthGoal.options.indexOf(mg))
        monthTail.text = MonthGoal.text(ym, mg).second
        monthTail.setTextColor(if (m.pct != null && m.pct!! + 1e-9 >= mg) Col.OK else Col.INK)

        val on = TurnStore.baseTotal > 0
        baseInfo.visibility = if (on) View.VISIBLE else View.GONE
        clearBtn.visibility = baseInfo.visibility
        if (on) {
            val bp = TurnStore.baseOk * 100.0 / TurnStore.baseTotal
            baseInfo.text = "Base puesta" + (if (TurnStore.baseAt > 0) " a las ${hm(TurnStore.baseAt)}" else "") + ": ${pctText(bp)} sobre ${TurnStore.baseTotal} turnos" + if (TurnStore.baseEst) " (estimados)" else ""
        }
    }

    private fun setBase() {
        val rawTotal = totalIn.text.toString().trim()
        val total = rawTotal.toIntOrNull()
        val pct = pctIn.text.toString().trim().replace(",", ".").toDoubleOrNull()
        if (pct == null || pct < 0 || pct > 100) { a.toast("Escribe el % actual, entre 0 y 100"); return }
        if (rawTotal.isNotEmpty() && (total == null || total <= 0)) { a.toast("El número de turnos debe ser mayor que 0, o déjalo vacío"); return }
        TurnStore.setBase(total, pct) { n, est ->
            a.toast(if (est) "Listo: ${pctText(pct)} sobre unos $n turnos" else "Listo: ${pctText(pct)} sobre $n turnos")
        }
        totalIn.setText(""); pctIn.setText("")
    }
}
