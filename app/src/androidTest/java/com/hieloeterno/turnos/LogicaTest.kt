package com.hieloeterno.turnos

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Comprueba las cuentas: numeración, nivel de servicio, base, metas y deshacer. */
@RunWith(AndroidJUnit4::class)
class LogicaTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx = ins.targetContext
    private val S = TurnStore
    private val M = 60_000L

    @Before fun limpio() = ui {
        if (S.day.isEmpty()) { Demo.seed(ctx, emptyList(), 0); S.init(ctx) }
        S.resetDay()
        for (l in listOf("T", "F", "C", "G", "Q")) S.addLetter(l)
    }
    private fun ui(f: () -> Unit) { var e: Throwable? = null; ins.runOnMainSync { try { f() } catch (t: Throwable) { e = t } }; e?.let { throw it } }
    private fun turn(l: String, n: Int, waitMin: Double, agoMin: Double = 1.0): Turn {
        val c = S.now() - (agoMin * M).toLong()
        return Turn("x$l$n", l, n, c - (waitMin * M).toLong(), c)
    }

    @Test fun numeracionSigueYNoRepite() = ui {
        S.setSeq("T", 11)
        S.generate("T"); assertEquals(12, S.turns.last().num)
        S.generate("T"); assertEquals(13, S.turns.last().num)
        // Si alguien baja el contador, no se repite un número recién entregado
        S.setSeq("T", 11)
        assertEquals(14, S.next("T"))
        S.generate("T"); assertEquals(14, S.turns.last().num)
        S.setSeq("T", 0); assertEquals(1, S.next("T"))
        // Los llamados antes de corregir a mano no estorban: vuelve a salir T12
        S.turns.toList().forEach { S.call(it.id) }
        Thread.sleep(5); S.setSeq("T", 11); assertEquals(12, S.next("T"))
    }

    @Test fun deshacer() = ui {
        S.generate("F"); val id = S.turns.last().id
        S.call(id); assertTrue(S.waiting.isEmpty())
        S.undo(); assertEquals(1, S.waiting.size)
        S.call(id); S.uncall(id); assertEquals(1, S.waiting.size); assertNull(S.turns.last().called)
        S.remove(id); assertTrue(S.turns.isEmpty())
        S.undo(); assertEquals(1, S.turns.size)
        val n = S.next("F"); S.generate("F"); S.undo(); assertEquals(n, S.next("F"))
    }

    @Test fun llamarDosVecesNoCambiaLaHora() = ui {
        S.generate("C"); val t = S.turns.last()
        S.call(t.id); val at = t.called; Thread.sleep(20); S.call(t.id)
        assertEquals(at, t.called)
    }

    @Test fun nivelComoElReporte() = ui {
        // Exactamente 15:00 cuenta a tiempo; 15:01 no.
        val lv = S.levelOf(listOf(turn("T", 1, 15.0), turn("T", 2, 15.02), turn("T", 3, 5.0), turn("T", 4, 9.0)), 0, 0)
        assertEquals(4, lv.total); assertEquals(3, lv.ok); assertEquals(1, lv.over15); assertEquals(75.0, lv.pct!!, 1e-9)
        // Reporte real del 3 de noviembre: 174 de 293
        assertEquals("59,39\u00A0%", pctText(S.levelOf(emptyList(), 293, 174).pct))
        assertNull(S.levelOf(emptyList(), 0, 0).pct)
    }

    @Test fun baseNoCuentaDosVeces() = ui {
        S.generate("T"); S.call(S.turns.last().id)
        S.setBase(100, 85.5)
        assertEquals(100, S.level().total); assertEquals(86, S.level().ok)
        Thread.sleep(5)
        S.generate("T"); S.call(S.turns.last().id)
        assertEquals(101, S.level().total); assertEquals(87, S.level().ok)
        S.clearBase(); assertEquals(2, S.level().total)
        // Devolver uno que estaba dentro de la base y volverlo a llamar: el total queda igual
        S.resetDay(); S.generate("T"); val id = S.turns.last().id; S.call(id); Thread.sleep(5)
        S.setBase(50, 80.0); Thread.sleep(5)
        S.uncall(id); assertEquals(49, S.level().total); Thread.sleep(5)
        S.call(id); assertEquals(50, S.level().total); assertEquals(40, S.level().ok)
    }

    @Test fun metas() = ui {
        // Con lo que dice la frase se llega justo a la meta, y con uno menos no
        for ((ok, tot, g) in listOf(Triple(174, 293, 90), Triple(60, 100, 80), Triple(89, 100, 90))) {
            val n = Regex("(\\d+) turno").find(Goal.text(Level(tot, ok, null, 0, 0, 0, 0), g))!!.groupValues[1].toInt()
            assertTrue((ok + n) * 100.0 / (tot + n) + 1e-9 >= g)
            assertFalse((ok + n - 1) * 100.0 / (tot + n - 1) + 1e-9 >= g)
        }
        assertEquals("Cumples el 90\u00A0% y aguantas 5 vencidos más.", Goal.text(Level(100, 95, null, 0, 0, 0, 0), 90))
    }

    @Test fun mesConDatosOficiales() = ui {
        for (k in S.resumen.keys.toList()) S.resumen.remove(k)
        listOf(265 to 214, 230 to 155, 239 to 141, 267 to 218, 172 to 161, 224 to 156, 291 to 214, 255 to 192, 254 to 236)
            .forEachIndexed { i, (t, ok) -> S.setOfficial("2025-12-%02d".format(i + 1), t, ok) }
        val m = S.monthSum("2025-12")
        assertEquals(2197, m.total); assertEquals(1687, m.ok)
    }

    @Test fun borrarElDiaTambienLoSacaDelMes() = ui {
        val ym = S.day.substring(0, 7)
        val before = S.monthSum(ym).total
        S.generate("T"); S.call(S.turns.last().id); S.checkDay()
        assertEquals(before + 1, S.monthSum(ym).total)
        S.resetDay(); assertEquals(before, S.monthSum(ym).total)
    }

    @Test fun mesCorregidoAMano() = ui {
        val y = S.day.substring(0, 4).toInt()
        // Mes pasado: manda el total escrito, no la suma de los días
        S.setOfficial("${y - 1}-10-05", 100, 90); S.setOfficial("${y - 1}-10-20", 100, 80)
        assertEquals(200, S.monthSum("${y - 1}-10").total)
        S.setMonth("${y - 1}-10", MonthFix(5000, 4000, "${y - 1}-10-31"))
        assertEquals(5000, S.monthSum("${y - 1}-10").total); assertEquals(80.0, S.monthSum("${y - 1}-10").pct!!, 1e-9)
        // Corte a mitad de mes: lo de después se sigue sumando
        S.setMonth("${y - 1}-10", MonthFix(5000, 4000, "${y - 1}-10-10"))
        assertEquals(5100, S.monthSum("${y - 1}-10").total); assertEquals(4080, S.monthSum("${y - 1}-10").ok)
        S.setMonth("${y - 1}-10", null); assertEquals(200, S.monthSum("${y - 1}-10").total)
    }

    @Test fun fechasDeColombia() = ui {
        fun d(s: String) = Decos.para(java.time.LocalDate.parse(s))?.id
        assertEquals("2027-03-28", Decos.pascua(2027).toString()); assertEquals("2026-04-05", Decos.pascua(2026).toString())
        val esperado = mapOf("2026-12-30" to "navidad", "2026-12-31" to "ano_nuevo", "2027-01-01" to "ano_nuevo", "2027-01-06" to "reyes", "2027-01-20" to null,
            "2027-02-07" to "barranquilla", "2027-02-14" to "san_valentin", "2027-03-08" to "mujer", "2027-03-19" to "hombre", "2027-03-26" to "semana_santa", "2027-04-24" to "nino",
            "2027-05-09" to "madre", "2027-06-20" to "padre", "2027-06-28" to "orgullo", "2027-07-09" to "chiquinquira", "2027-07-20" to "independencia",
            "2026-07-31" to "feria_flores", "2026-08-09" to "feria_flores", "2026-08-10" to "cometas", "2027-08-06" to "bogota", "2027-08-07" to "boyaca",
            "2027-09-18" to "amor", "2026-10-05" to "cliente", "2027-10-12" to "diversidad", "2027-10-15" to "rosa", "2027-10-31" to "halloween", "2027-11-11" to "cartagena", "2027-12-07" to "velitas", "2027-12-24" to "novena", "2027-12-25" to "navidad")
        for ((k, v) in esperado) assertEquals(k, v, d(k))
        assertEquals("¡Feliz día del amor y la amistad!", Decos.byId("amor")!!.saludoHoy(java.time.LocalDate.parse("2027-09-18")))
        assertEquals("Mes del amor y la amistad", Decos.byId("amor")!!.saludoHoy(java.time.LocalDate.parse("2027-09-02")))
    }

    @Test fun avisos() = ui {
        val now = S.now()
        fun st(min: Double) = Alerts.stage(Turn("a", "T", 1, now - (min * M).toLong(), null), now)
        assertEquals(0, st(9.9)); assertEquals(1, st(10.0)); assertEquals(1, st(15.0)); assertEquals(2, st(15.01))
        assertEquals("14 min", dur(14 * M + 59_000)); assertEquals("1 h 5 min", dur(65 * M))
    }

    @Test fun calculadora() = ui {
        val e0 = S.estimate("T"); assertEquals(0, e0.ahead); assertFalse(e0.enoughData)
        // Caja que atiende uno cada 4 min con 3 en fila: el cuarto espera unos 16 min
        val now = S.now()
        for (i in 0 until 12) {
            val call = now - (12 - i) * 4 * M
            S.turns.add(Turn("e$i", "T", i + 1, call - 16 * M, if (i < 12) call else null))
        }
        for (i in 0 until 3) S.turns.add(Turn("p$i", "T", 20 + i, now - (12 - 4 * i) * M, null))
        val e = S.estimate("T")
        assertEquals(3, e.ahead); assertTrue("exacto ${e.exactMin}", e.exactMin!! in 14..19); assertTrue(e.tellLow in 15..20 && e.tellHigh > e.tellLow)
        // Poca gente: nadie en fila y esperas de 2 min → 5 a 10, no 30
        S.resetDay()
        for (i in 0 until 5) S.turns.add(Turn("z$i", "Q", i + 1, now - (80 - i * 15) * M, now - (78 - i * 15) * M))
        assertEquals(5, S.estimate("Q").tellLow)
    }
}
