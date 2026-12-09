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

/** Historial: resumen del día, gráficas por hora, por letra y nivel de los últimos días. */
class HistoryActivity : Activity() {

    private var days: List<DayData> = emptyList()
    private var selected: String = ""

    private lateinit var chips: LinearLayout
    private lateinit var title: TextView
    private lateinit var summary: LinearLayout
    private lateinit var hourChart: HourChart
    private lateinit var trend: DayTrendChart
    private lateinit var byLetter: LinearLayout
    private lateinit var loading: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TurnStore.init(this)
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

        body.addView(label("Día", 14f, Col.MUTE))
        val hs = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        chips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        hs.addView(chips)
        body.addView(hs, lp(MATCH, WRAP).apply { topMargin = dp(4) })

        title = label("", 20f, Col.INK, true).apply { setPadding(0, dp(14), 0, dp(6)) }
        body.addView(title)
        body.addView(btn("Enviar resumen de este día", Col.RED, Color.WHITE) {
            val dd = days.find { it.date == selected } ?: return@btn
            Summary.share(this, Summary.build(dd, Goal.get(this), isToday = dd.date == TurnStore.day))
        }, lp(MATCH, WRAP).apply { bottomMargin = dp(8) })
        summary = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(summary)

        body.addView(card("Llegadas por hora y espera promedio",
            "Barras: clientes que sacaron turno en esa hora. Línea: espera promedio (min). Raya roja: límite de 15 min.",
            HourChart(this).also { hourChart = it }))

        byLetter = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(card("Por letra", null, byLetter))

        body.addView(card("Nivel de servicio por día",
            "Últimos 14 días. Verde desde 90 %, amarillo desde 75 %. Toca un día para verlo.",
            DayTrendChart(this).also {
                trend = it
                it.onPick = { d -> selected = d; render() }
            }))
        return scroll
    }

    private fun card(t: String, help: String?, content: View): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Col.CARD, dp(12).toFloat(), dp(1), Col.LINE)
            setPadding(dp(12), dp(10), dp(12), dp(12))
        }
        box.addView(label(t, 16f, Col.INK, true))
        if (help != null) box.addView(label(help, 12f, Col.MUTE).apply { setPadding(0, dp(2), 0, dp(8)) })
        box.addView(content, lp(MATCH, WRAP))
        box.layoutParams = lp(MATCH, WRAP).apply { topMargin = dp(14) }
        return box
    }

    private fun render() {
        // Fichas de días
        chips.removeAllViews()
        for (d in days.reversed()) {
            val on = d.date == selected
            chips.addView(btn(dayLabel(d.date), if (on) Col.INK else Col.CARD, if (on) Color.WHITE else Col.INK) {
                selected = d.date; render()
            }.apply { textSize = 13f }, lp(WRAP, WRAP).apply { marginEnd = dp(6) })
        }

        val dd = days.find { it.date == selected } ?: DayData(selected, emptyList(), 0, 0)
        title.text = longDay(dd.date)

        // Resumen
        summary.removeAllViews()
        val lv = TurnStore.levelOf(dd.turns, dd.baseTotal, dd.baseOk, dd.baseAt)
        val called = dd.turns.filter { it.called != null }
        val avg = TurnStore.avgWait(dd.turns)
        val maxW = called.maxOfOrNull { it.called!! - it.created }
        val cal = Calendar.getInstance()
        val peak = dd.turns.groupBy { cal.timeInMillis = it.created; cal.get(Calendar.HOUR_OF_DAY) }
            .maxByOrNull { it.value.size }
        val grid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val r1 = row(); val r2 = row()
        r1.addView(stat("Nivel de servicio", pctText(lv.pct), levelColor(lv.pct)), lp(0, WRAP, 1f))
        r1.addView(stat("Clientes", "${dd.baseTotal + dd.turns.count { val c = it.called; c == null || c > dd.baseAt }}", Col.INK), lp(0, WRAP, 1f))
        r2.addView(stat("Espera promedio", avg?.let { dur(it) } ?: "–", Col.INK), lp(0, WRAP, 1f))
        r2.addView(stat("Hora pico", peak?.let { "${hourText(it.key)} (${it.value.size})" } ?: "–", Col.INK), lp(0, WRAP, 1f))
        grid.addView(r1); grid.addView(r2)
        summary.addView(grid)
        val extra = buildString {
            append("${lv.ok} de ${lv.total} con 15 min o menos · ${levelDetail(lv)}")
            maxW?.let { append("\nEspera más larga: ${dur(it)}") }
            if (dd.baseTotal > 0) {
                val desde = if (dd.baseAt > 0) " (puesta a las ${hm(dd.baseAt)})" else ""
                append("\nIncluye una base de ${dd.baseTotal} turnos con ${dd.baseOk} a tiempo$desde.")
            }
            val pend = dd.turns.count { it.called == null }
            if (pend > 0) append("\n$pend sin llamar.")
        }
        summary.addView(label(extra, 13f, Col.MUTE).apply { setPadding(dp(2), dp(6), 0, 0) })

        hourChart.setData(dd.turns)

        // Por letra
        byLetter.removeAllViews()
        val groups = dd.turns.groupBy { it.letter }.toSortedMap()
        if (groups.isEmpty()) byLetter.addView(label("Sin turnos este día.", 14f, Col.MUTE))
        for ((l, list) in groups) {
            val llv = TurnStore.levelOf(list, 0, 0)
            val a = TurnStore.avgWait(list)
            val r = row().apply { setPadding(0, dp(6), 0, dp(6)) }
            r.addView(label(l, 22f, Col.RED, true), lp(dp(44), WRAP))
            r.addView(label("${list.size} clientes · espera ${a?.let { dur(it) } ?: "–"}", 14f, Col.INK), lp(0, WRAP, 1f))
            r.addView(label(pctText(llv.pct), 15f, levelColor(llv.pct), true))
            byLetter.addView(r)
            val share = list.size.toFloat() / dd.turns.size
            byLetter.addView(LinearLayout(this).apply {
                weightSum = 1f
                background = rounded(Col.LINE, dp(3).toFloat())
                addView(View(context).apply { background = rounded(Col.RED, dp(3).toFloat()) },
                    LinearLayout.LayoutParams(0, MATCH, share.coerceIn(0.02f, 1f)))
            }, lp(MATCH, dp(5)))
        }

        trend.selected = selected
        trend.setData(days.map { it.date to TurnStore.levelOf(it.turns, it.baseTotal, it.baseOk, it.baseAt).pct })
    }

    private fun stat(name: String, value: String, color: Int): View = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(Col.CARD, dp(12).toFloat(), dp(1), Col.LINE)
        setPadding(dp(12), dp(8), dp(12), dp(10))
        addView(label(name, 12f, Col.MUTE))
        addView(label(value, 22f, color, true))
        layoutParams = lp(0, WRAP, 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }
    }

    private fun row() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    private val iso = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private fun dayLabel(d: String): String {
        if (d == TurnStore.day) return "Hoy"
        return try { SimpleDateFormat("EEE d MMM", Locale("es", "CO")).format(iso.parse(d)!!) } catch (e: Exception) { d }
    }
    private fun longDay(d: String): String =
        try { SimpleDateFormat("EEEE d 'de' MMMM", Locale("es", "CO")).format(iso.parse(d)!!)
            .replaceFirstChar { it.uppercase() } } catch (e: Exception) { d }
    private fun hourText(h: Int) = when {
        h == 0 -> "12 a. m."
        h < 12 -> "$h a. m."
        h == 12 -> "12 m."
        else -> "${h - 12} p. m."
    }
}
