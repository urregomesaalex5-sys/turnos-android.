package com.hieloeterno.turnos

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Historial y gráficas. Cada gráfica responde una pregunta y trae debajo una frase
 * que dice lo importante, para no tener que interpretarla.
 */
class HistoryActivity : Activity() {

    private var days: List<DayData> = emptyList()
    private var selected: String = ""

    private lateinit var chips: LinearLayout
    private lateinit var title: TextView
    private lateinit var summary: LinearLayout
    private lateinit var loading: LinearLayout

    private lateinit var arrivals: BarChart
    private lateinit var arrivalsNote: TextView
    private lateinit var waits: BarChart
    private lateinit var waitsNote: TextView
    private lateinit var dist: LinearLayout
    private lateinit var distNote: TextView
    private lateinit var lineChart: LevelLine
    private lateinit var lineNote: TextView
    private lateinit var letters: BarChart
    private lateinit var lettersNote: TextView
    private lateinit var trend: BarChart
    private lateinit var trendNote: TextView
    private var trendDates: List<String> = emptyList()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TurnStore.init(this)
        Theme.load(this)
        window.statusBarColor = Col.RED
        setContentView(build())
        selected = TurnStore.day
        load()
    }

    private fun load() {
        loading.visibility = View.VISIBLE
        TurnStore.loadHistory(31) { list ->
            days = list
            loading.visibility = View.GONE
            if (days.none { it.date == selected }) selected = days.lastOrNull()?.date ?: TurnStore.day
            render()
        }
    }

    // ---------------- Pantalla ----------------

    private fun build(): View {
        val scroll = ScrollView(this).apply { setBackgroundColor(Col.BG) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(40)) }
        scroll.addView(col)

        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Col.RED)
            setPadding(dp(8), dp(14), dp(14), dp(14))
        }
        head.addView(btn("←", Col.RED, Color.WHITE) { finish() }.apply { textSize = 22f })
        head.addView(label("Historial y gráficas", 24f, Color.WHITE, true), lp(0, WRAP, 1f))
        head.addView(btn("Actualizar", Color.WHITE, Col.RED) { load() }.apply { textSize = 13f })
        col.addView(head)
        if (Theme.xmas) col.addView(Garland(this).apply { setBackgroundColor(Col.RED) })

        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(14), dp(12), dp(14), 0) }
        col.addView(body)

        loading = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(4), 0, dp(8))
            addView(spinner())
            addView(label("  Cargando historial…", 14f, Col.MUTE))
        }
        body.addView(loading)

        body.addView(label("Elige el día", 14f, Col.MUTE))
        val hs = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        hs.addView(chips)
        body.addView(hs, lp(MATCH, WRAP).apply { topMargin = dp(4) })

        title = label("", 22f, Col.INK, true).apply { setPadding(0, dp(14), 0, dp(6)) }
        body.addView(title)
        summary = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(summary)

        body.addView(btn("Enviar resumen de este día a la jefe", Col.RED, Color.WHITE) {
            val dd = days.find { it.date == selected } ?: return@btn
            Summary.share(this, Summary.build(dd, Goal.get(this), isToday = dd.date == TurnStore.day))
        }, lp(MATCH, WRAP).apply { topMargin = dp(10) })
        body.addView(label("Copia el texto y abre Compartir para mandarlo por WhatsApp.", 12f, Col.MUTE))

        arrivals = BarChart(this)
        arrivalsNote = note()
        body.addView(card("¿A qué hora llegaron los clientes?", "Clientes que sacaron turno en cada hora.", arrivals, arrivalsNote))

        waits = BarChart(this)
        waitsNote = note()
        body.addView(card("¿Cuánto esperaron en cada hora?",
            "Espera promedio en minutos. Verde: menos de 10 · amarillo: 10 a 15 · rojo: más de 15.", waits, waitsNote))

        dist = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        distNote = note()
        body.addView(card("¿Cuánto esperó cada cliente?", "Todos los turnos llamados, por rango de espera.", dist, distNote))

        lineChart = LevelLine(this)
        lineNote = note()
        body.addView(card("¿Cómo fue cambiando el nivel de servicio?",
            "El % acumulado al final de cada hora, contra la meta.", lineChart, lineNote))

        letters = BarChart(this).apply { heightDp = 190 }
        lettersNote = note()
        body.addView(card("¿Qué letras se usaron más?", "Clientes por letra; el número de arriba es su nivel de servicio.", letters, lettersNote))

        trend = BarChart(this).apply {
            heightDp = 200
            onPick = { i -> trendDates.getOrNull(i)?.let { this@HistoryActivity.selected = it; render() } }
        }
        trendNote = note()
        body.addView(card("¿Cómo nos fue los últimos días?", "Nivel de servicio por día. Toca una barra para ver ese día.", trend, trendNote))
        return scroll
    }

    private fun note() = label("", 15f, Col.INK, true).apply { setPadding(0, dp(8), 0, 0) }

    private fun card(t: String, help: String, content: View, noteView: TextView): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Col.CARD, dp(14).toFloat(), dp(1), Col.LINE)
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }
        box.addView(label(t, 18f, Col.INK, true))
        box.addView(label(help, 13f, Col.MUTE).apply { setPadding(0, dp(2), 0, dp(10)) })
        box.addView(content, lp(MATCH, WRAP))
        box.addView(noteView)
        box.layoutParams = lp(MATCH, WRAP).apply { topMargin = dp(16) }
        return box
    }

    // ---------------- Datos ----------------

    private fun render() {
        chips.removeAllViews()
        for (d in days.reversed()) {
            val on = d.date == selected
            chips.addView(btn(dayLabel(d.date), if (on) Col.INK else Col.CARD, if (on) Color.WHITE else Col.INK) {
                selected = d.date; render()
            }.apply { textSize = 14f }, lp(WRAP, WRAP).apply { marginEnd = dp(6) })
        }

        val dd = days.find { it.date == selected } ?: DayData(selected, emptyList(), 0, 0)
        val goal = Goal.get(this)
        title.text = longDay(dd.date)
        renderSummary(dd, goal)
        renderArrivals(dd)
        renderWaits(dd)
        renderDist(dd)
        renderLine(dd, goal)
        renderLetters(dd)
        renderTrend(goal)
    }

    private fun renderSummary(dd: DayData, goal: Int) {
        summary.removeAllViews()
        val lv = TurnStore.levelOf(dd.turns, dd.baseTotal, dd.baseOk, dd.baseAt)
        val avg = TurnStore.avgWait(dd.turns)
        val clients = dd.baseTotal + dd.turns.count { val c = it.called; c == null || c > dd.baseAt }
        val r1 = row(); val r2 = row()
        r1.addView(stat("Nivel de servicio", pctText(lv.pct), levelColor(lv.pct)), lp(0, WRAP, 1f).apply { marginEnd = dp(6) })
        r1.addView(stat("Clientes", "$clients", Col.INK), lp(0, WRAP, 1f))
        r2.addView(stat("Espera promedio", avg?.let { dur(it) } ?: "–", avg?.let { waitColor(it) } ?: Col.INK), lp(0, WRAP, 1f).apply { marginEnd = dp(6) })
        r2.addView(stat("Vencidos (+15 min)", "${lv.over15}", if (lv.over15 > 0) Col.RED else Col.OK), lp(0, WRAP, 1f))
        summary.addView(r1)
        summary.addView(r2, lp(MATCH, WRAP).apply { topMargin = dp(6) })
        val lines = mutableListOf<String>()
        if (dd.date == TurnStore.day) lines.add(Goal.text(lv, goal))
        if (dd.baseTotal > 0) {
            val desde = if (dd.baseAt > 0) " (puesta a las ${hm(dd.baseAt)})" else ""
            lines.add("Incluye una base de ${dd.baseTotal} turnos con ${dd.baseOk} a tiempo$desde.")
        }
        val pend = dd.turns.count { it.called == null }
        if (pend > 0) lines.add("$pend sin llamar.")
        if (lines.isNotEmpty()) summary.addView(label(lines.joinToString("\n"), 13f, Col.MUTE).apply { setPadding(dp(4), dp(6), 0, 0) })
    }

    /** Horas del día con turnos (mínimo de 7 a. m. a 6 p. m.). */
    private fun hoursOf(dd: DayData): IntRange {
        val hs = dd.turns.map { hourOf(it.created) }
        val from = minOf(hs.minOrNull() ?: 7, 7)
        val to = maxOf(hs.maxOrNull() ?: 18, 18)
        return from..to
    }

    private fun hourOf(t: Long): Int { val c = Calendar.getInstance(); c.timeInMillis = t; return c.get(Calendar.HOUR_OF_DAY) }

    private fun renderArrivals(dd: DayData) {
        val hours = hoursOf(dd).toList()
        val counts = hours.map { h -> dd.turns.count { hourOf(it.created) == h } }
        val peak = counts.maxOrNull() ?: 0
        arrivals.setData(
            hours.map { hourShort(it) },
            counts.map { it.toFloat() },
            counts.map { if (it == peak && peak > 0) Col.RED else Color.parseColor("#F2A39D") },
            counts.map { if (it > 0) "$it" else "" }
        )
        if (peak == 0) { arrivalsNote.text = "Sin turnos este día."; return }
        val busy = hours[counts.indexOf(peak)]
        val active = hours.zip(counts).filter { it.second > 0 }
        val calm = active.minByOrNull { it.second }
        arrivalsNote.text = "Hora más llena: ${hourText(busy)} con $peak clientes." +
            (calm?.takeIf { it.first != busy }?.let { "\nMás tranquila: ${hourText(it.first)} con ${it.second}." } ?: "")
    }

    private fun renderWaits(dd: DayData) {
        val hours = hoursOf(dd).toList()
        val avgs = hours.map { h ->
            val list = dd.turns.filter { it.called != null && hourOf(it.created) == h }
            if (list.isEmpty()) -1f else (list.sumOf { it.called!! - it.created } / list.size / 60_000.0).toFloat()
        }
        waits.setData(
            hours.map { hourShort(it) },
            avgs.map { maxOf(it, 0f) },
            avgs.map { waitColor((maxOf(it, 0f) * 60_000).toLong()) },
            avgs.map { if (it < 0) "" else "${Math.round(it)}" },
            ref = 15f, refLabel = "Límite 15 min", refColor = Col.RED, minMax = 18f
        )
        val over = hours.zip(avgs).filter { it.second > 15f }
        val known = hours.zip(avgs).filter { it.second >= 0 }
        waitsNote.text = when {
            known.isEmpty() -> "Todavía no hay turnos llamados."
            over.isEmpty() -> {
                val hi = known.maxByOrNull { it.second }!!
                "Ninguna hora pasó de 15 min en promedio. La espera más alta fue a las ${hourText(hi.first)} (${Math.round(hi.second)} min)."
            }
            else -> "Se pasó de 15 min en promedio: " + over.joinToString(", ") { "${hourText(it.first)} (${Math.round(it.second)} min)" } + "."
        }
        waitsNote.setTextColor(if (over.isEmpty()) Col.INK else Col.RED)
    }

    private fun renderDist(dd: DayData) {
        dist.removeAllViews()
        val lv = TurnStore.levelOf(dd.turns, 0, 0)
        val segs = listOf(
            Triple("5 min o menos", lv.upTo5, Col.OK),
            Triple("5 a 10 min", lv.upTo10, Color.parseColor("#7BC59A")),
            Triple("10 a 15 min", lv.upTo15, Col.WARN),
            Triple("Más de 15 (vencido)", lv.over15, Col.RED)
        )
        val total = segs.sumOf { it.second }
        if (total == 0) { distNote.text = "Todavía no hay turnos llamados."; return }
        // Barra apilada
        val barRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            weightSum = total.toFloat()
            background = rounded(Col.LINE, dp(8).toFloat())
            clipToOutline = true
        }
        for ((_, n, color) in segs) if (n > 0) {
            barRow.addView(label(if (n * 100 / total >= 8) "${Math.round(n * 100.0 / total)}%" else "", 13f, Color.WHITE, true).apply {
                gravity = Gravity.CENTER
                setBackgroundColor(color)
            }, LinearLayout.LayoutParams(0, MATCH, n.toFloat()))
        }
        dist.addView(barRow, lp(MATCH, dp(38)))
        // Leyenda con números
        for ((name, n, color) in segs) {
            val r = row().apply { setPadding(0, dp(8), 0, 0) }
            r.addView(View(this).apply { background = rounded(color, dp(4).toFloat()) }, lp(dp(16), dp(16)).apply { marginEnd = dp(10) })
            r.addView(label(name, 15f, Col.INK), lp(0, WRAP, 1f))
            r.addView(label("$n", 16f, Col.INK, true))
            r.addView(label("  (${Math.round(n * 100.0 / total)}%)", 14f, Col.MUTE))
            dist.addView(r)
        }
        val upTo10 = lv.upTo5 + lv.upTo10
        val tenths = Math.round(upTo10 * 10.0 / total)
        distNote.text = "$tenths de cada 10 clientes esperaron 10 min o menos." +
            if (lv.over15 > 0) "\n${lv.over15} se vencieron (más de 15 min)." else "\nNingún turno se venció."
    }

    private fun renderLine(dd: DayData, goal: Int) {
        val cal = Calendar.getInstance()
        val hours = hoursOf(dd).toList()
        val isToday = dd.date == TurnStore.day
        val nowH = hourOf(TurnStore.now())
        val labels = mutableListOf<String>()
        val vals = mutableListOf<Float>()
        val ref = dd.turns.firstOrNull()?.created ?: (if (dd.baseAt > 0) dd.baseAt else TurnStore.now())
        for (h in hours) {
            if (isToday && h > nowH) break
            cal.timeInMillis = ref
            cal.set(Calendar.HOUR_OF_DAY, h); cal.set(Calendar.MINUTE, 59); cal.set(Calendar.SECOND, 59)
            val end = cal.timeInMillis
            val upTo = dd.turns.filter { val c = it.called; c != null && c <= end }
            val withBase = dd.baseAt == 0L || dd.baseAt <= end
            val lv = TurnStore.levelOf(upTo, if (withBase) dd.baseTotal else 0, if (withBase) dd.baseOk else 0, dd.baseAt)
            lv.pct?.let { labels.add(hourShort(h)); vals.add(it.toFloat()) }
        }
        lineChart.setData(labels, vals, goal)
        lineChart.visibility = if (vals.isEmpty()) View.GONE else View.VISIBLE
        lineNote.text = when {
            vals.isEmpty() -> "Todavía no hay turnos llamados."
            vals.size == 1 -> "Va en ${Math.round(vals[0])} %."
            else -> {
                val lowI = vals.indices.minByOrNull { vals[it] }!!
                "Empezó en ${Math.round(vals.first())} % y ${if (isToday) "va" else "terminó"} en ${Math.round(vals.last())} %." +
                    "\nEl punto más bajo fue a las ${labels[lowI]} (${Math.round(vals[lowI])} %)."
            }
        }
    }

    private fun renderLetters(dd: DayData) {
        val groups = dd.turns.groupBy { it.letter }.entries.sortedByDescending { it.value.size }
        letters.setData(
            groups.map { it.key },
            groups.map { it.value.size.toFloat() },
            groups.map { levelColor(TurnStore.levelOf(it.value, 0, 0).pct) },
            groups.map { e -> TurnStore.levelOf(e.value, 0, 0).pct?.let { "${Math.round(it)}%" } ?: "${e.value.size}" }
        )
        lettersNote.text = if (groups.isEmpty()) "Sin turnos este día." else
            groups.joinToString(" · ") { "${it.key}: ${it.value.size}" } +
                "\nLa más usada fue ${groups.first().key} con ${groups.first().value.size} clientes."
    }

    private fun renderTrend(goal: Int) {
        val last = days.takeLast(14)
        trendDates = last.map { it.date }
        val pcts = last.map { TurnStore.levelOf(it.turns, it.baseTotal, it.baseOk, it.baseAt).pct }
        trend.selected = trendDates.indexOf(selected)
        trend.setData(
            last.map { shortDay(it.date) },
            pcts.map { (it ?: 0.0).toFloat() },
            pcts.map { levelColor(it) },
            pcts.map { p -> p?.let { "${Math.round(it)}" } ?: "" },
            ref = goal.toFloat(), refLabel = "Meta $goal %", refColor = Col.OK, minMax = 100f
        )
        val known = last.zip(pcts).mapNotNull { (d, p) -> p?.let { d to it } }
        trendNote.text = if (known.size < 2) "Aparecerán más días a medida que uses la app." else {
            val best = known.maxByOrNull { it.second }!!
            val worst = known.minByOrNull { it.second }!!
            val hit = known.count { it.second + 1e-9 >= goal }
            "Mejor día: ${dayLabel(best.first.date)} (${Math.round(best.second)} %). Peor: ${dayLabel(worst.first.date)} (${Math.round(worst.second)} %).\n" +
                "Se cumplió la meta $hit de ${known.size} días."
        }
    }

    // ---------------- Ayudas ----------------

    private fun stat(name: String, value: String, color: Int): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(Col.CARD, dp(12).toFloat(), dp(1), Col.LINE)
        setPadding(dp(12), dp(8), dp(12), dp(10))
        addView(label(name, 12f, Col.MUTE))
        addView(label(value, 24f, color, true))
    }

    private fun row() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private val iso = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val es = Locale("es", "CO")
    private fun dayLabel(d: String): String {
        if (d == TurnStore.day) return "Hoy"
        return try { SimpleDateFormat("EEE d MMM", es).format(iso.parse(d)!!) } catch (e: Exception) { d }
    }
    private fun shortDay(d: String): String =
        try { SimpleDateFormat("EEE\nd", es).format(iso.parse(d)!!).replace(".", "") } catch (e: Exception) { d.takeLast(2) }
    private fun longDay(d: String): String =
        try { SimpleDateFormat("EEEE d 'de' MMMM", es).format(iso.parse(d)!!).replaceFirstChar { it.uppercase() } } catch (e: Exception) { d }
    private fun hourShort(h: Int) = when {
        h == 0 -> "12a"
        h < 12 -> "${h}a"
        h == 12 -> "12m"
        else -> "${h - 12}p"
    }
    private fun hourText(h: Int) = when {
        h == 0 -> "12 a. m."
        h < 12 -> "$h a. m."
        h == 12 -> "12 m."
        else -> "${h - 12} p. m."
    }
}
