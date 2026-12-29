package com.hieloeterno.turnos

import android.content.res.ColorStateList
import android.text.InputType
import android.view.View
import android.widget.LinearLayout
import android.widget.Switch

/** Burbuja, apariencia, tablets y datos. */
class SettingsPane(a: MainActivity) : Pane(a) {
    private val page = Page(a, "Ajustes", 3, R.drawable.ic_sliders)
    override val view = page.view
    private val dp = { v: Int -> a.dp(v) }

    private val bubble = sw("Burbuja flotante", "Queda encima de Chrome y de cualquier app.", R.drawable.ic_bubble, "#E0263A") { a.toggleBubble() }
    private val sound = sw("Sonido suave", "Un pitido corto al sacar y al llamar.", R.drawable.ic_star, "#1673F0") {
        val on = !Sound.on(a); Sound.set(a, on)
        if (on) Sound.play(a, false, force = true)
        render()
    }
    private val xmas = sw("Decoración navideña", "Nieve, luces y gorro. Se pone sola del 1 de diciembre al 6 de enero.", R.drawable.ic_ticket, "#12905A") { Theme.toggle(a); a.recreate() }
    private val modes = listOf("auto", "off", "on")
    private val look = Segment(a) { Theme.setDarkMode(a, modes[it]); a.recreate() }

    private val syncState = a.label("", 16f, Col.INK, SEMI)
    private val syncHelp = a.label("", 14f, Col.MUTE)
    private val office = a.field("Código de oficina", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
    private val join = a.column()
    private val leave = a.softBtn("Desconectar esta tablet") {
        a.dialog().setTitle("¿Desconectar esta tablet?")
            .setMessage("Deja de compartir turnos con las otras. Lo de hoy queda guardado aquí.")
            .setPositiveButton("Desconectar") { _, _ -> TurnStore.disconnect() }
            .setNegativeButton("Cancelar", null).show()
    }

    private class Sw(val box: LinearLayout, val s: Switch)

    private fun sw(t: String, help: String, ic: Int, color: String, tap: () -> Unit): Sw {
        val r = a.row().apply { setPadding(0, a.dp(10), 0, a.dp(10)); minimumHeight = a.dp(56) }
        val c = a.column()
        c.addView(a.label(t, 17f, Col.INK, SEMI))
        c.addView(a.label(help, 14f, Col.MUTE), lp(WRAP, WRAP).top(a.dp(2)))
        r.addView(a.badge(ic, android.graphics.Color.parseColor(color)))
        r.addView(c, lp(0, WRAP, 1f).apply { marginStart = a.dp(12); marginEnd = a.dp(14) })
        val st = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        val s = Switch(a).apply {
            isClickable = false
            trackTintList = ColorStateList(st, intArrayOf(Col.ACC, Col.MUTE))
            thumbTintList = ColorStateList(st, intArrayOf(android.graphics.Color.WHITE, android.graphics.Color.WHITE))
        }
        r.addView(s)
        r.setOnClickListener { it.tap(); tap() }
        return Sw(r, s)
    }

    init {
        val b = a.column(18).apply { soft(); setPadding(dp(18), dp(8), dp(18), dp(8)) }
        b.addView(bubble.box); b.addView(sound.box); b.addView(xmas.box)
        page.card(b)

        val l = a.cardBox("Apariencia", "Automática sigue lo que tenga puesto el equipo.", R.drawable.ic_moon, Paleta.tabs[1])
        l.addView(look, lp(MATCH, WRAP).top(dp(12)))
        page.card(l)

        val s = a.cardBox("Tablets sincronizadas", null, R.drawable.ic_tablet, Paleta.tabs[2])
        s.addView(syncState, lp(MATCH, WRAP).top(dp(10)))
        s.addView(syncHelp, lp(MATCH, WRAP).top(dp(3)))
        join.addView(office, lp(MATCH, WRAP).top(dp(14)))
        join.addView(a.mainBtn("Conectar") { connect() }, lp(MATCH, WRAP).top(dp(8)))
        join.addView(a.softBtn("Crear código nuevo") { office.setText(TurnStore.newOfficeCode()) }, lp(MATCH, WRAP).top(dp(8)))
        s.addView(join)
        s.addView(leave, lp(MATCH, WRAP).top(dp(14)))
        page.card(s, second = true)

        val d = a.cardBox("Datos de hoy", "Cada día empieza solo desde cero a medianoche. Los días anteriores quedan en el historial.", R.drawable.ic_calendar, android.graphics.Color.parseColor("#D9560B"))
        d.addView(a.btn("Borrar los turnos de hoy", Col.BAD_SOFT, Col.BAD) {
            a.dialog().setTitle("¿Borrar los turnos de hoy?")
                .setMessage("Se borran los turnos y el nivel de servicio de hoy" + (if (TurnStore.office != null) " en todas las tablets" else "") + ", y la numeración vuelve a 1. Los días anteriores no se tocan.")
                .setPositiveButton("Borrar") { _, _ -> TurnStore.resetDay() }
                .setNegativeButton("Cancelar", null).show()
        }, lp(MATCH, WRAP).top(dp(14)))
        page.card(d, second = true)

        val v = try { a.packageManager.getPackageInfo(a.packageName, 0).versionName } catch (e: Exception) { "" }
        page.card(a.label("Turnos $v", 14f, Col.MUTE).apply { setPadding(dp(4), 0, 0, 0) }, second = true)
    }

    override fun insets(top: Int) = page.insets(top)

    override fun render() {
        bubble.s.isChecked = BubbleService.running
        sound.s.isChecked = Sound.on(a)
        xmas.s.isChecked = Theme.xmas
        look.set(listOf("Automática", "Clara", "Oscura"), modes.indexOf(Theme.darkMode(a)).coerceAtLeast(0))
        val off = TurnStore.office
        val can = TurnStore.cloudAvailable
        join.visibility = if (can && off == null) View.VISIBLE else View.GONE
        leave.visibility = if (off != null) View.VISIBLE else View.GONE
        when {
            !can -> { syncState.text = "No disponible"; syncHelp.text = "Esta versión no trae la sincronización activada." ; syncState.setTextColor(Col.MUTE) }
            off == null -> {
                syncState.text = "Solo en este equipo"; syncState.setTextColor(Col.INK)
                syncHelp.text = "Pon el mismo código en todas las tablets. Si la oficina ya tiene datos, esta los toma; si es nueva, sube los suyos."
            }
            TurnStore.online -> { syncState.text = "Conectada a $off"; syncState.setTextColor(Col.OK); syncHelp.text = "Los turnos se comparten al instante." }
            else -> { syncState.text = "Sin internet ($off)"; syncState.setTextColor(Col.WARN); syncHelp.text = "Sigue funcionando y se pone al día cuando vuelva la conexión." }
        }
    }

    private fun connect() {
        if (!TurnStore.connect(office.text.toString())) { a.toast("El código debe tener al menos 8 letras o números"); return }
        office.setText("")
        a.toast("Tablet unida a ${TurnStore.office}")
    }
}
