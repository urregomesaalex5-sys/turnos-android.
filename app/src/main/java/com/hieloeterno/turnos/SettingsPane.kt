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
        b.addView(bubble.box); b.addView(sound.box)
        page.card(b)

        val l = a.cardBox("Apariencia", "Automática sigue lo que tenga puesto el equipo.", R.drawable.ic_moon, Paleta.tabs[1])
        l.addView(look, lp(MATCH, WRAP).top(dp(12)))
        page.card(l)

        val k = a.cardBox("Decoración", "La app se viste sola en las fechas de Colombia. También puedes escoger una a mano.", R.drawable.ic_star, android.graphics.Color.parseColor("#D9560B"))
        val kr = a.row()
        kr.addView(Muestra(a, Theme.deco), lp(dp(52), dp(52)))
        val kc = a.column()
        val hoy = java.time.LocalDate.now()
        val modo = Theme.decoMode(a)
        kc.addView(a.label(Theme.deco?.nombre ?: if (modo == "off") "Sin decoración" else "Hoy no hay fecha especial", 18f, Col.INK, SEMI))
        kc.addView(a.label(if (modo == "auto") Decos.siguiente(hoy)?.let { "Sigue: ${it.first.nombre}, el ${it.second.dayOfMonth} de ${Decos.mes(it.second)}" } ?: "" else if (modo == "off") "Apagada" else "Puesta a mano: se queda hasta que la cambies", 14f, Col.MUTE), lp(WRAP, WRAP).top(dp(3)))
        kr.addView(kc, lp(0, WRAP, 1f).apply { marginStart = dp(14) })
        k.addView(kr, lp(MATCH, WRAP).top(dp(14)))
        k.addView(a.mainBtn("Escoger decoración") { chooseDeco() }, lp(MATCH, WRAP).top(dp(14)))
        page.card(k)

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

    private fun chooseDeco() {
        val box = a.column().apply { setPadding(dp(16), dp(4), dp(16), dp(8)) }
        lateinit var dlg: android.app.AlertDialog
        val modo = Theme.decoMode(a)
        val hoy = java.time.LocalDate.now()
        fun add(id: String, name: String, sub: String, k: Deco?) {
            val r = a.row().apply { setPadding(dp(10), dp(8), dp(10), dp(8)); background = a.touch(if (id == modo) Col.FIELD else android.graphics.Color.TRANSPARENT, 16) }
            r.addView(Muestra(a, k), lp(dp(46), dp(46)))
            val c = a.column()
            c.addView(a.label(name, 17f, Col.INK, SEMI)); c.addView(a.label(sub, 14f, Col.MUTE), lp(WRAP, WRAP).top(dp(2)))
            r.addView(c, lp(0, WRAP, 1f).apply { marginStart = dp(14) })
            if (id == modo) r.addView(a.icon(R.drawable.ic_check, Col.ACC_TEXT, 26))
            r.setOnClickListener { it.tap(); dlg.dismiss(); Theme.setDeco(a, id); a.recreate() }
            box.addView(r, lp(MATCH, WRAP).apply { bottomMargin = dp(4) })
        }
        add("auto", "Automática", "Cambia sola según la fecha", Decos.para(hoy))
        add("off", "Sin decoración", "Solo los colores de siempre", null)
        // Primero las que vienen más pronto
        Decos.todas.sortedBy { k ->
            (0..1).flatMap { k.cuando(hoy.year + it) }.filter { it.second >= hoy }.minOfOrNull { it.first.toEpochDay() } ?: Long.MAX_VALUE
        }.forEach { k -> add(k.id, k.nombre, Decos.fechas(k, if (k.cuando(hoy.year).any { it.second >= hoy }) hoy.year else hoy.year + 1), k) }
        dlg = a.dialog().setTitle("Decoración").setView(android.widget.ScrollView(a).apply { addView(box) }).setNegativeButton("Cancelar", null).create()
        dlg.show()
    }

    override fun insets(top: Int) = page.insets(top)

    override fun render() {
        bubble.s.isChecked = BubbleService.running
        sound.s.isChecked = Sound.on(a)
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
