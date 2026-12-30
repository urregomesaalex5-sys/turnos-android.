package com.hieloeterno.turnos

import android.app.DatePickerDialog
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Historial en tres vistas: Día, Mes (como el reporte oficial) y Año.
 * Cada gráfica responde una pregunta y trae al lado una frase con lo importante.
 */
class HistoryPane(a: MainActivity) : Pane(a) {
    companion object { private var mode = 0 }

    private val page = Page(a, "Historial", 2, R.drawable.ic_chart)
    override val view = page.view
    private val dp = { v: Int -> a.dp(v) }

    private var nCard = 0
    private val icons = listOf(R.drawable.ic_clock to "#7A3FF2", R.drawable.ic_gauge to "#E0307F", R.drawable.ic_chart to "#008C99", R.drawable.ic_star to "#D9560B",
        R.drawable.ic_ticket to "#1673F0", R.drawable.ic_flame to "#E0263A", R.drawable.ic_calendar to "#7A3FF2", R.drawable.ic_edit to "#008C99",
        R.drawable.ic_flag to "#E0307F", R.drawable.ic_check to "#12905A").map { it.first to Color.parseColor(it.second) }
    private var days: List<DayData> = emptyList()
    private var selected = TurnStore.day
    private var monthSel = TurnStore.day.substring(0, 7)
    private var yearSel = TurnStore.day.substring(0, 4)
    private var loaded = 0L
    private var drawn: Any? = null

    private val seg = Segment(a, Col.CARD) { mode = it; force(); page.scroll.scrollTo(0, 0) }
    private val loading = a.row().apply { addView(a.spinner()); addView(a.label("Cargando historial…", 15f, Col.MUTE), lp(WRAP, WRAP).apply { marginStart = dp(10) }) }
    private val picks = ChipRow(a, Col.CARD)
    private val title = a.label("", 24f, Col.INK, BOLD)

    // Tarjetas de cada vista: se muestran o esconden según la pestaña
    private val groups = Array(3) { mutableListOf<View>() }

    // Día
    private val sLevel = Stat(a, "nivel de servicio", 30f, Col.MUTE)
    private val sCount = Stat(a, "clientes", 30f, Col.MUTE)
    private val sAvg = Stat(a, "espera promedio", 24f, Col.MUTE)
    private val sLate = Stat(a, "vencidos", 24f, Col.MUTE)
    private val dayNote = a.label("", 15f, Col.MUTE)
    private val arrivals = BarChart(a); private val arrivalsNote = note()
    private val waits = BarChart(a); private val waitsNote = note()
    private val dist = WaitSplit(a); private val distNote = note()
    private val lineChart = LevelLine(a); private val lineNote = note()
    private val letters = BarChart(a).apply { heightDp = 180 }; private val lettersNote = note()
    // Mes
    private val trend = BarChart(a).apply { heightDp = 200 }; private val trendNote = note()
    private var trendDates: List<String> = emptyList()
    private val monthPct = a.label("", 36f, Col.INK, BOLD)
    private val monthBar = LevelBar(a, Col.FIELD, Col.INK)
    private val monthHead = a.label("", 15f, Col.MUTE)
    private val monthTail = note()
    private val monthTable = a.column()
    private val monthFoot = a.label("", 14f, Col.MUTE)
    // Año
    private val yearChart = BarChart(a).apply { heightDp = 220 }; private val yearNote = note()
    private val yearTable = a.column()

    init {
        page.extra.addView(a.iconBtn(R.drawable.ic_refresh, "Actualizar", if (a.wide) Col.INK else Color.WHITE, if (a.wide) Col.FIELD else Color.argb(50, 255, 255, 255)) { load() }
            .apply { (layoutParams as LinearLayout.LayoutParams).marginStart = dp(10) })
        page.top.addView(seg, lp(if (a.wide) dp(420) else MATCH, WRAP))
        page.top.addView(picks, lp(MATCH, WRAP).top(dp(12)))
        page.top.addView(loading, lp(WRAP, WRAP).top(dp(12)))
        page.top.addView(title, lp(WRAP, WRAP).apply { topMargin = dp(18); bottomMargin = dp(12) })

        // ---- Día ----
        val s = a.column(18).apply { soft() }
        val r1 = LinearLayout(a); r1.addView(sLevel, lp(0, WRAP, 1f)); r1.addView(sCount, lp(0, WRAP, 1f))
        val r2 = LinearLayout(a); r2.addView(sAvg, lp(0, WRAP, 1f)); r2.addView(sLate, lp(0, WRAP, 1f))
        s.addView(r1); s.addView(r2, lp(MATCH, WRAP).top(dp(16)))
        s.addView(dayNote, lp(MATCH, WRAP).top(dp(14)))
        s.addView(a.mainBtn("Enviar resumen a la jefe", Color.parseColor("#12905A")) {
            days.find { it.date == selected }?.let { dd ->
                Summary.share(a, Summary.build(if (dd.date == TurnStore.day) todayData() else dd, Goal.get(a), isToday = dd.date == TurnStore.day,
                    official = TurnStore.resumen[dd.date]?.takeIf { it.official && dd.date != TurnStore.day }))
            }
        }, lp(MATCH, WRAP).top(dp(14)))
        put(0, s)
        put(0, card("¿A qué hora llegaron?", "Clientes que sacaron turno en cada hora", arrivals, arrivalsNote), true)
        put(0, card("¿Cuánto esperaron?", "Promedio en minutos, hora por hora", waits, waitsNote))
        put(0, card("¿Cómo se repartió la espera?", "Todos los turnos llamados", dist, distNote), true)
        put(0, card("¿Cómo cambió el nivel de servicio?", "Acumulado al final de cada hora", lineChart, lineNote))
        put(0, card("¿Qué letras se usaron más?", "Clientes por letra; arriba, su nivel de servicio", letters, lettersNote), true)

        // ---- Mes ----
        val m = a.column(18).apply { soft() }
        m.addView(monthPct); m.addView(monthBar, lp(MATCH, WRAP).top(dp(8)))
        m.addView(monthHead, lp(MATCH, WRAP).top(dp(8))); m.addView(monthTail)
        put(1, m)
        trend.onPick = { i -> trendDates.getOrNull(i)?.let { selected = it; mode = 0; force(); page.scroll.scrollTo(0, 0) } }
        put(1, card("¿Cómo nos fue los últimos días?", "Nivel de servicio. Toca un día para verlo", trend, trendNote))
        put(1, card("Día por día", "Toca un día o el total para corregirlo", monthTable, monthFoot), true)
        val f = a.column()
        f.addView(a.mainBtn("Corregir el total del mes") { editMonth(monthSel) }, lp(MATCH, WRAP))
        f.addView(a.softBtn("Cargar o corregir un día") { pickDate { editDay(it) } }, lp(MATCH, WRAP).top(dp(8)))
        put(1, card("Corregir con el reporte oficial", "También puedes tocar cualquier día o el total en la tabla", f, null))

        // ---- Año ----
        yearChart.onPick = { i -> monthSel = "$yearSel-%02d".format(i + 1); mode = 1; force(); page.scroll.scrollTo(0, 0) }
        put(2, card("¿Cómo nos va en el año?", "Nivel de servicio de cada mes. Toca un mes para verlo", yearChart, yearNote))
        put(2, card("Mes por mes", "Se guarda solo. Toca un mes para corregirlo", yearTable, null), true)
    }

    private fun put(g: Int, v: View, second: Boolean = false) { groups[g].add(v); page.card(v, second) }
    private fun note() = a.label("", 16f, Col.INK, SEMI).apply { setPadding(0, a.dp(12), 0, 0) }
    private fun card(t: String, help: String, content: View, note: TextView?): View = a.cardBox(t, help, icons[nCard % icons.size].first, icons[nCard++ % icons.size].second).apply {
        addView(content, lp(MATCH, WRAP).top(dp(14)))
        if (note != null) addView(note)
    }

    override fun insets(top: Int) = page.insets(top)
    override fun shown() { if (System.currentTimeMillis() - loaded > 60_000) load() }

    private fun load() {
        loaded = System.currentTimeMillis()
        loading.visibility = View.VISIBLE
        TurnStore.loadHistory(45) { list ->
            // Se agregan los días que solo están en el reporte oficial (sin turnos en la app)
            val have = list.map { it.date }.toSet()
            val from = list.firstOrNull()?.date ?: ""
            val extra = TurnStore.resumen.keys.filter { it !in have }.map { DayData(it, emptyList(), 0, 0) }
            days = (list + extra).sortedBy { it.date }.takeLast(60)
            if (from.isEmpty() || days.none { it.date == selected }) selected = days.lastOrNull()?.date ?: TurnStore.day
            loading.visibility = View.GONE
            force()
        }
    }

    private fun force() { drawn = null; render() }

    private var today = TurnStore.day
    override fun render() {
        if (TurnStore.day != today) {
            // Pasó la medianoche con el historial abierto: "Hoy" ahora es otro día
            if (selected == today) selected = TurnStore.day
            if (monthSel == today.substring(0, 7)) monthSel = TurnStore.day.substring(0, 7)
            today = TurnStore.day
            load()
            return
        }
        // Los datos viejos no cambian: solo se redibuja si llegó o salió algo de hoy.
        val lv = TurnStore.level()
        val key = listOf(mode, selected, monthSel, yearSel, TurnStore.meses.hashCode(), days.size, lv.total, lv.ok, TurnStore.turns.size, TurnStore.day,
            TurnStore.resumen.hashCode(), Goal.get(a), MonthGoal.get(a))
        if (key == drawn) return
        drawn = key
        seg.set(listOf("Día", "Mes", "Año"), mode)
        groups.forEachIndexed { i, g -> g.forEach { it.visibility = if (i == mode) View.VISIBLE else View.GONE } }
        page.pct.text = ""
        when (mode) { 0 -> renderDay(); 1 -> renderMonth(); else -> renderYear() }
    }

    // ---------------- Día ----------------

    private fun renderDay() {
        val list = days.reversed()
        picks.visibility = View.VISIBLE
        picks.set(list.map { dayLabel(it.date) to (it.date == selected) }) { i -> selected = list[i].date; force() }
        val dd = if (selected == TurnStore.day) todayData() else days.find { it.date == selected } ?: DayData(selected, emptyList(), 0, 0)
        val goal = Goal.get(a)
        title.text = longDay(dd.date)

        val off = TurnStore.resumen[dd.date]?.takeIf { it.official && dd.date != TurnStore.day }
        val lv = TurnStore.levelOf(dd.turns, dd.baseTotal, dd.baseOk, dd.baseAt)
        val avg = TurnStore.avgWait(dd.turns)
        val lines = mutableListOf<String>()
        if (off != null) {
            sLevel.set(pctText(off.pct), levelColor(off.pct))
            sCount.set(MonthGoal.fmtN(off.total), Col.INK)
            sLate.set(MonthGoal.fmtN(off.total - off.ok), if (off.total > off.ok) Col.BAD else Col.OK)
            lines.add("Datos oficiales del reporte." + if (dd.turns.isEmpty()) " Ese día no se usó la app, por eso no hay gráficas por hora." else "")
        } else {
            sLevel.set(pctText(lv.pct), levelColor(lv.pct))
            sCount.set("${dd.baseTotal + dd.turns.count { val c = it.called; c == null || c > dd.baseAt }}", Col.INK)
            sLate.set("${lv.over15}", if (lv.over15 > 0) Col.BAD else Col.OK)
            if (dd.date == TurnStore.day) lines.add(Goal.text(lv, goal))
            if (dd.baseTotal > 0) lines.add("Incluye una base de ${dd.baseTotal} turnos" + (if (dd.baseAt > 0) " puesta a las ${hm(dd.baseAt)}" else "") + ".")
            val pend = dd.turns.count { it.called == null }
            if (pend > 0) lines.add(if (pend == 1) "1 turno sin llamar." else "$pend turnos sin llamar.")
        }
        sAvg.set(avg?.let { dur(it) } ?: "–", avg?.let { waitColor(it) } ?: Col.MUTE)
        dayNote.text = lines.joinToString("\n")
        dayNote.visibility = if (lines.isEmpty()) View.GONE else View.VISIBLE

        // Sin turnos en la app no hay nada que graficar por hora
        groups[0].drop(1).forEach { it.visibility = if (dd.turns.isEmpty()) View.GONE else View.VISIBLE }
        if (dd.turns.isEmpty()) return
        renderArrivals(dd); renderWaits(dd); renderDist(dd); renderLine(dd, goal); renderLetters(dd)
    }

    /** Solo las horas con movimiento (y las de en medio), para que las barras no queden finitas. */
    private fun hoursOf(dd: DayData): IntRange {
        val hs = dd.turns.map { hourOf(it.created) }
        val lo = hs.minOrNull() ?: 8
        val hi = hs.maxOrNull() ?: 17
        return if (hi - lo >= 5) lo..hi else lo..(lo + 5).coerceAtMost(23)
    }
    private fun hourOf(t: Long): Int { val c = Calendar.getInstance(); c.timeInMillis = t; return c.get(Calendar.HOUR_OF_DAY) }

    private fun renderArrivals(dd: DayData) {
        val hours = hoursOf(dd).toList()
        val counts = hours.map { h -> dd.turns.count { hourOf(it.created) == h } }
        val peak = counts.maxOrNull() ?: 0
        arrivals.setData(hours.map { hourShort(it) }, counts.map { it.toFloat() },
            counts.mapIndexed { i, n -> if (peak > 0 && n == peak && i == counts.indexOf(peak)) Col.ACC else Col.ACC_SOFT },
            counts.map { if (it > 0) "$it" else "" })
        if (peak == 0) { arrivalsNote.text = "Sin turnos este día."; return }
        val busy = hours[counts.indexOf(peak)]
        val calm = hours.zip(counts).filter { it.second > 0 }.minByOrNull { it.second }
        arrivalsNote.text = "Hora más llena: ${hourText(busy)}, con $peak clientes." +
            (calm?.takeIf { it.first != busy }?.let { "\nMás tranquila: ${hourText(it.first)}, con ${it.second}." } ?: "")
    }

    private fun renderWaits(dd: DayData) {
        val hours = hoursOf(dd).toList()
        val avgs = hours.map { h ->
            val list = dd.turns.filter { it.called != null && hourOf(it.created) == h }
            if (list.isEmpty()) -1f else (list.sumOf { it.called!! - it.created } / list.size / 60_000.0).toFloat()
        }
        waits.setData(hours.map { hourShort(it) }, avgs.map { maxOf(it, 0f) },
            avgs.map { waitFill((maxOf(it, 0f) * 60_000).toLong()) }, avgs.map { if (it < 0) "" else "${it.toInt()}" },
            ref = 15f, refLabel = "Límite 15", refColor = Col.BAD, minMax = 18f)
        val over = hours.zip(avgs).filter { it.second > 15f }
        val known = hours.zip(avgs).filter { it.second >= 0 }
        waitsNote.text = when {
            known.isEmpty() -> "Todavía no hay turnos llamados."
            over.isEmpty() -> known.maxByOrNull { it.second }!!.let { "Ninguna hora pasó de 15 min. La más lenta fue a las ${hourText(it.first)}, con ${it.second.toInt()} min." }
            else -> "Pasó de 15 min: " + over.joinToString(", ") { "${hourText(it.first)} (${it.second.toInt()} min)" } + "."
        }
        waitsNote.setTextColor(if (over.isEmpty()) Col.INK else Col.BAD)
    }

    private fun renderDist(dd: DayData) {
        val lv = TurnStore.levelOf(dd.turns, 0, 0)
        dist.set(lv)
        distNote.text = when {
            lv.total == 0 -> "Todavía no hay turnos llamados."
            else -> "${Math.round((lv.upTo5 + lv.upTo10) * 10.0 / lv.total)} de cada 10 clientes esperaron 10 min o menos."
        }
    }

    private fun renderLine(dd: DayData, goal: Int) {
        val cal = Calendar.getInstance()
        val isToday = dd.date == TurnStore.day
        val nowH = hourOf(TurnStore.now())
        val labels = mutableListOf<String>()
        val hs = mutableListOf<Int>()
        val vals = mutableListOf<Float>()
        val ref = dd.turns.first().created
        for (h in hoursOf(dd)) {
            if (isToday && h > nowH) break
            cal.timeInMillis = ref
            cal.set(Calendar.HOUR_OF_DAY, h); cal.set(Calendar.MINUTE, 59); cal.set(Calendar.SECOND, 59)
            val end = cal.timeInMillis
            val upTo = dd.turns.filter { val c = it.called; c != null && c <= end }
            val withBase = dd.baseAt == 0L || dd.baseAt <= end
            TurnStore.levelOf(upTo, if (withBase) dd.baseTotal else 0, if (withBase) dd.baseOk else 0, dd.baseAt).pct
                ?.let { labels.add(hourShort(h)); hs.add(h); vals.add(it.toFloat()) }
        }
        lineChart.setData(labels, vals, goal)
        lineChart.visibility = if (vals.isEmpty()) View.GONE else View.VISIBLE
        lineNote.text = when {
            vals.isEmpty() -> "Todavía no hay turnos llamados."
            vals.size == 1 -> "Va en ${Math.round(vals[0])}\u00A0%."
            else -> {
                val low = vals.indices.minByOrNull { vals[it] }!!
                "Empezó en ${Math.round(vals.first())}\u00A0% y ${if (isToday) "va" else "terminó"} en ${Math.round(vals.last())}\u00A0%." +
                    "\nLo más bajo: ${Math.round(vals[low])}\u00A0% a las ${hourText(hs[low])}."
            }
        }
    }

    private fun renderLetters(dd: DayData) {
        val g = dd.turns.groupBy { it.letter }.entries.sortedByDescending { it.value.size }
        letters.setData(g.map { "${it.key}\n${it.value.size}" }, g.map { it.value.size.toFloat() },
            g.map { levelFill(TurnStore.levelOf(it.value, 0, 0).pct) },
            g.map { e -> TurnStore.levelOf(e.value, 0, 0).pct?.let { "${Math.round(it)}\u00A0%" } ?: "" })
        lettersNote.text = "La más usada: ${g.first().key}, con ${g.first().value.size} clientes."
    }

    // ---------------- Mes ----------------

    private fun renderMonth() {
        val months = (TurnStore.monthsWithData() + monthSel).toSortedSet().toList().reversed()
        picks.visibility = View.VISIBLE
        picks.set(months.map { "${MonthGoal.monthName(it)}${if (it.startsWith(TurnStore.day.substring(0, 4))) "" else " " + it.substring(0, 4)}" to (it == monthSel) }) { i -> monthSel = months[i]; force() }
        title.text = "${MonthGoal.monthName(monthSel)} de ${monthSel.substring(0, 4)}"
        val mg = MonthGoal.get(a)
        val sum = TurnStore.monthSum(monthSel)
        monthPct.text = pctText(sum.pct); monthPct.setTextColor(levelColor(sum.pct))
        monthBar.set(sum.pct, mg, levelFill(sum.pct))
        monthHead.text = if (sum.total == 0) "Sin datos en este mes" else "${MonthGoal.fmtN(sum.ok)} de ${MonthGoal.fmtN(sum.total)} a tiempo · meta $mg %"
        val current = monthSel == TurnStore.day.substring(0, 7)
        monthTail.text = when {
            sum.total == 0 -> ""
            current -> MonthGoal.text(monthSel, mg).second
            sum.pct!! + 1e-9 >= mg -> "Cerró cumpliendo la meta."
            else -> "Cerró por debajo de la meta."
        }
        monthTail.visibility = if (monthTail.text.isEmpty()) View.GONE else View.VISIBLE

        val dates = (TurnStore.resumen.keys + TurnStore.day).filter { it.startsWith(monthSel) }.toSortedSet()
        monthTable.removeAllViews()
        monthTable.addView(tableRow(listOf("Día", "Turnos", "A tiempo", "Nivel"), 1))
        var app = false
        for (dt in dates.sortedDescending()) {
            val ds = TurnStore.daySum(dt) ?: continue
            if (!ds.official) app = true
            monthTable.addView(tableRow(listOf(dayShort(dt) + if (ds.official) "" else " *", MonthGoal.fmtN(ds.total), MonthGoal.fmtN(ds.ok), pctText(ds.pct)), 0, ds.pct) { editDay(dt) })
        }
        monthTable.addView(tableRow(listOf(if (TurnStore.meses[monthSel] != null) "Total **" else "Total", MonthGoal.fmtN(sum.total), MonthGoal.fmtN(sum.ok), pctText(sum.pct)), 2, sum.pct) { editMonth(monthSel) })
        val fix = TurnStore.meses[monthSel]
        monthFoot.text = listOfNotNull(if (app) "* Calculado por la app, sin dato oficial" else null,
            fix?.let { "** Total corregido a mano hasta el ${longDay(it.hasta).lowercase()}. Por eso puede no coincidir con la suma de los días." }).joinToString("\n")
        monthFoot.visibility = if (monthFoot.text.isEmpty()) View.GONE else View.VISIBLE

        // Últimos 14 días con datos de ese mes hacia atrás
        val goal = Goal.get(a)
        val last = days.map { it.date }.filter { it.substring(0, 7) <= monthSel }.takeLast(14)
        trendDates = last
        val pcts = last.map { TurnStore.daySum(it)?.pct }
        trend.setData(last.map { shortDay(it) }, pcts.map { (it ?: 0.0).toFloat() }, pcts.map { levelFill(it) },
            pcts.map { p -> p?.let { "${Math.round(it)}" } ?: "" }, ref = goal.toFloat(), refLabel = "Meta $goal", refColor = Col.INK, minMax = 100f, inside = true)
        val known = last.zip(pcts).mapNotNull { (d, p) -> p?.let { d to it } }
        trendNote.text = if (known.size < 2) "Aparecerán más días a medida que uses la app." else {
            val best = known.maxByOrNull { it.second }!!
            "Se cumplió la meta del día ${known.count { it.second + 1e-9 >= goal }} de ${known.size} días.\nEl mejor: ${dayLabel(best.first).lowercase()}, con ${Math.round(best.second)}\u00A0%."
        }
    }

    private fun tableRow(cells: List<String>, kind: Int, pct: Double? = null, onTap: (() -> Unit)? = null): View {
        // kind: 0 = fila, 1 = encabezado, 2 = total
        val w = listOf(1.2f, 0.85f, 1.05f, 1.35f)
        val r = a.row().apply { minimumHeight = dp(if (kind == 1) 32 else 44) }
        cells.forEachIndexed { i, t ->
            val level = i == 3 && kind != 1
            val tv = a.label(t, if (kind == 1) (if (a.wide) 13f else 14f) else if (a.widthDp in 720..999) 15f else 16f, if (kind == 1) Col.MUTE else if (level) levelColor(pct) else Col.INK, if (kind == 2 || level) SEMI else REG)
            tv.gravity = if (i == 0) Gravity.START else Gravity.END
            tv.maxLines = 1
            r.addView(tv, lp(0, WRAP, w[i]))
        }
        if (onTap != null) { r.background = a.touch(Color.TRANSPARENT, 12); r.setOnClickListener { it.tap(); onTap() } }
        if (kind == 0) return r
        // Raya debajo del encabezado y encima del total
        return a.column().apply {
            val line = View(a).apply { setBackgroundColor(Col.LINE) }
            if (kind == 1) { addView(r); addView(line, lp(MATCH, dp(1))) } else { addView(line, lp(MATCH, dp(1))); addView(r) }
        }
    }

    // ---------------- Año ----------------

    private fun renderYear() {
        val years = (TurnStore.monthsWithData().map { it.substring(0, 4) } + yearSel).toSortedSet().toList().reversed()
        picks.visibility = if (years.size > 1) View.VISIBLE else View.GONE
        picks.set(years.map { it to (it == yearSel) }) { i -> yearSel = years[i]; force() }
        val names = listOf("Ene", "Feb", "Mar", "Abr", "May", "Jun", "Jul", "Ago", "Sep", "Oct", "Nov", "Dic")
        val sums = (1..12).map { TurnStore.monthSum("$yearSel-%02d".format(it)) }
        val mg = MonthGoal.get(a)
        yearChart.setData(names, sums.map { (it.pct ?: 0.0).toFloat() }, sums.map { levelFill(it.pct) },
            sums.map { s -> s.pct?.let { "${Math.round(it)}" } ?: "" }, ref = mg.toFloat(), refLabel = "Meta $mg", refColor = Col.INK, minMax = 100f, inside = true)
        yearTable.removeAllViews()
        yearTable.addView(tableRow(listOf("Mes", "Turnos", "A tiempo", "Nivel"), 1))
        sums.forEachIndexed { k, s ->
            if (s.total > 0) yearTable.addView(tableRow(listOf(MonthGoal.monthName("$yearSel-%02d".format(k + 1)), MonthGoal.fmtN(s.total), MonthGoal.fmtN(s.ok), pctText(s.pct)), 0, s.pct) { editMonth("$yearSel-%02d".format(k + 1)) })
        }
        val t = sums.sumOf { it.total }; val ok = sums.sumOf { it.ok }
        val tp = if (t == 0) null else ok * 100.0 / t
        title.text = if (tp == null) yearSel else "$yearSel va en ${pctText(tp)}"
        yearTable.addView(tableRow(listOf("Total", MonthGoal.fmtN(t), MonthGoal.fmtN(ok), pctText(tp)), 2, tp))
        val data = sums.withIndex().filter { it.value.total > 0 }
        yearNote.text = if (data.size < 2) "Cada mes nuevo se agrega solo." else {
            val best = data.maxByOrNull { it.value.pct!! }!!; val worst = data.minByOrNull { it.value.pct!! }!!
            fun full(i: Int) = MonthGoal.monthName("$yearSel-%02d".format(i + 1)).lowercase()
            "Mejor mes: ${full(best.index)}, con ${pctText(best.value.pct)}.\nEl más bajo: ${full(worst.index)}, con ${pctText(worst.value.pct)}."
        }
    }

    // ---------------- Reporte oficial ----------------

    private fun pickDate(from: String = TurnStore.day, done: (String) -> Unit) {
        val c = Calendar.getInstance()
        try { c.time = iso.parse(from)!! } catch (_: Exception) {}
        DatePickerDialog(a,
            if (Theme.dark) android.R.style.Theme_DeviceDefault_Dialog_Alert else android.R.style.Theme_DeviceDefault_Light_Dialog_Alert,
            { _, y, m, d -> done("%04d-%02d-%02d".format(y, m + 1, d)) },
            c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
    }

    /** Ventana para escribir turnos y cuántos fueron a tiempo (o el %). */
    private fun editReport(title: String, help: String, now: DaySum?, extra: View?, clear: Pair<String, () -> Unit>?, save: (Int, Int) -> Unit) {
        val box = a.column().apply { setPadding(dp(24), dp(8), dp(24), dp(4)) }
        box.addView(a.label(help, 15f, Col.MUTE))
        fun input(name: String, f: android.widget.EditText) {
            box.addView(a.label(name, 14f, Col.INK, SEMI), lp(MATCH, WRAP).apply { topMargin = dp(14); bottomMargin = dp(5) })
            box.addView(f, lp(MATCH, WRAP))
        }
        val total = a.field("Ej. 254").apply { if (now != null && now.total > 0) setText("${now.total}") }
        val ok = a.field("Ej. 236").apply { if (now != null && now.total > 0) setText("${now.ok}") }
        val pct = a.field("Ej. 92,91", android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL)
            .apply { keyListener = android.text.method.DigitsKeyListener.getInstance("0123456789.,") }
        input("Total de turnos", total)
        input("De 15 minutos o menos", ok)
        input("O, si solo tienes el %, escríbelo aquí", pct)
        if (extra != null) box.addView(extra, lp(MATCH, WRAP).top(dp(14)))
        val dlg = a.dialog().setTitle(title).setView(android.widget.ScrollView(a).apply { addView(box) })
            .setPositiveButton("Guardar", null).setNegativeButton("Cancelar", null)
            .apply { if (clear != null) setNeutralButton(clear.first) { _, _ -> clear.second(); force() } }
            .create()
        dlg.setOnShowListener {
            // Si algo está mal escrito, la ventana no se cierra y no se pierde lo digitado
            dlg.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val t = total.text.toString().trim().toIntOrNull()
                val p = pct.text.toString().trim().replace(",", ".")
                val n = if (p.isEmpty()) ok.text.toString().trim().toIntOrNull() else p.toDoubleOrNull()?.takeIf { v -> v in 0.0..100.0 }?.let { v -> Math.round((t ?: 0) * v / 100).toInt() }
                when {
                    t == null || t <= 0 -> a.toast("Escribe el total de turnos")
                    n == null || n < 0 || n > t -> a.toast("Los de 15 min o menos no pueden ser más que el total, y el % va de 0 a 100")
                    else -> { save(t, n); dlg.dismiss(); a.toast("Guardado: ${pctText(n * 100.0 / t)}"); load() }
                }
            }
        }
        dlg.show()
    }

    private fun editDay(d: String) {
        val off = TurnStore.resumen[d]?.official == true
        editReport(longDay(d), "Este dato reemplaza al que calculó la app para ese día.", TurnStore.daySum(d), null,
            if (off) "Quitar" to { TurnStore.clearOfficial(d); a.toast("Vuelve a valer lo que calculó la app") } else null) { t, ok -> TurnStore.setOfficial(d, t, ok) }
    }

    private fun editMonth(ym: String) {
        val current = ym == TurnStore.day.substring(0, 7)
        val last = java.time.YearMonth.parse(ym).atEndOfMonth().toString()
        // En el mes en curso, lo normal es que el reporte llegue hasta ayer
        val ayer = java.time.LocalDate.parse(TurnStore.day).minusDays(1).toString()
        var hasta = TurnStore.meses[ym]?.hasta?.takeIf { !current } ?: if (current && ayer.startsWith(ym)) ayer else if (current) TurnStore.day else last
        lateinit var b: android.widget.Button
        fun txt() = "El total va hasta el ${longDay(hasta).lowercase()}"
        b = a.softBtn(txt()) { pickDate(hasta) { if (it.startsWith(ym)) { hasta = it; b.text = txt() } else a.toast("Escoge un día de ${MonthGoal.monthName(ym).lowercase()}") } }
        b.textSize = 15f
        val shown = if (current) {
            // Lo que va hasta esa fecha, sin contar lo que se sumará después
            val s = TurnStore.monthSum(ym); val h = TurnStore.daySum(TurnStore.day)
            if (hasta < TurnStore.day && h != null) DaySum(s.total - h.total, s.ok - h.ok, "app") else s
        } else TurnStore.monthSum(ym)
        editReport("${MonthGoal.monthName(ym)} de ${ym.substring(0, 4)}",
            if (current) "Pon el total del reporte. Los días que siguen se van sumando solos." else "Pon el total del mes como sale en el reporte.",
            shown, if (current) b else null,
            if (TurnStore.meses[ym] != null) "Quitar" to { TurnStore.setMonth(ym, null); a.toast("El mes vuelve a sumar sus días") } else null
        ) { t, ok -> TurnStore.setMonth(ym, MonthFix(t, ok, hasta)) }
    }

    // ---------------- Fechas ----------------

    private val iso get() = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val es get() = Locale("es", "CO")
    private fun date(d: String, p: String) = try { SimpleDateFormat(p, es).format(iso.parse(d)!!).replace(".", "") } catch (e: Exception) { d }
    private fun dayLabel(d: String) = if (d == TurnStore.day) "Hoy" else date(d, "EEE d MMM").replaceFirstChar { it.uppercase() }
    private fun dayShort(d: String) = date(d, "EEE d").replaceFirstChar { it.uppercase() }
    private fun shortDay(d: String) = date(d, "EEEEE\nd").uppercase()
    private fun longDay(d: String) = date(d, "EEEE d 'de' MMMM").replaceFirstChar { it.uppercase() }
    private fun hourShort(h: Int) = when { h == 0 -> "12a"; h < 12 -> "${h}a"; h == 12 -> "12m"; else -> "${h - 12}p" }
}
