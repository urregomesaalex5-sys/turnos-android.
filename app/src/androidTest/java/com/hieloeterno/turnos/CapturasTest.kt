package com.hieloeterno.turnos

import android.content.Intent
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Recorre la app como un usuario (con toques de verdad) y guarda capturas. */
@RunWith(AndroidJUnit4::class)
class CapturasTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx = ins.targetContext
    private val dev = UiDevice.getInstance(ins)
    private val args = InstrumentationRegistry.getArguments()
    private val pre = args.getString("pre") ?: "x"

    private fun sh(c: String) {
        ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(c)).use { it.readBytes() }
    }
    private fun shot(n: String, wait: Long = 1300) { Thread.sleep(wait); sh("screencap -p /sdcard/caps/$pre-$n.png") }
    private fun tap(desc: String) {
        val o = dev.wait(Until.findObject(By.desc(desc)), 4000)
        assertNotNull("No encontré «$desc»", o); o.click()
    }
    private fun tapText(t: String) {
        val o = dev.wait(Until.findObject(By.text(t)), 4000)
        assertNotNull("No encontré «$t»", o); o.click()
    }
    private fun <T> ui(f: () -> T): T { var r: T? = null; ins.runOnMainSync { r = f() }; @Suppress("UNCHECKED_CAST") return r as T }
    private fun up(n: Int = 1) { repeat(n) { dev.swipe(dev.displayWidth / 4, dev.displayHeight * 7 / 10, dev.displayWidth / 4, dev.displayHeight * 3 / 10, 24) } }

    /** Una captura por decoración. */
    @Test fun decoraciones() {
        Demo.seed(ctx, listOf(11.5, 8.0, 3.4), deco = "off")
        for (k in Decos.todas) {
            ctx.getSharedPreferences("turnos", 0).edit().putString("deco", k.id).commit()
            val a = ins.startActivitySync(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            shot("d-" + k.id, 1300)
            ins.runOnMainSync { a.finish() }
        }
    }

    @Test fun recorrido() {
        Demo.seed(ctx, listOf(17.2, 11.5, 8.0, 6.1, 3.4, 1.0, 0.2), dark = args.getString("dark") ?: "off", deco = args.getString("deco") ?: "navidad", muchas = args.getString("muchas") == "si")
        val a = ins.startActivitySync(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        shot("01-turnos", 3000)
        // Sacar un turno tocando la tecla T
        val n = ui { TurnStore.next("T") }
        val cell = dev.wait(Until.findObject(By.descStartsWith("Sacar turno T")), 15000)
        assertNotNull(cell); cell.click()
        shot("02-sacado", 700)
        assertEquals(n, ui { TurnStore.turns.filter { it.letter == "T" }.maxByOrNull { it.created }!!.num })
        // Llamar al que sigue
        val first = ui { TurnStore.waiting.first() }
        tapText("Llamar ${first.code}")
        Thread.sleep(900)
        assertTrue(ui { TurnStore.turns.first { it.id == first.id }.called != null })
        shot("03-llamado", 500)
        up(); shot("04-bajar")
        up(2); shot("05-abajo")
        tap("Nivel"); shot("06-nivel"); up(2); shot("07-nivel2")
        tap("Historial"); shot("08-dia", 2500); up(); shot("09-dia2"); up(2); shot("10-dia3", 1800)
        repeat(4) { dev.swipe(dev.displayWidth / 4, dev.displayHeight * 3 / 10, dev.displayWidth / 4, dev.displayHeight * 8 / 10, 12) }; Thread.sleep(900)
        tapText("Mes"); shot("11-mes", 1800); tapText("Corregir el total del mes"); shot("12b-editar"); dev.pressBack(); Thread.sleep(600)
        // Si estaba abierto el teclado, el primer "atrás" solo lo cierra
        if (dev.findObject(By.text("Total de turnos")) != null) { dev.pressBack(); Thread.sleep(600) }
        up(2); shot("12-mes2")
        repeat(4) { dev.swipe(dev.displayWidth / 4, dev.displayHeight * 3 / 10, dev.displayWidth / 4, dev.displayHeight * 8 / 10, 12) }; Thread.sleep(900)
        tapText("Año"); shot("13-anio", 1800)
        tap("Ajustes"); shot("14-ajustes"); if (dev.findObject(By.text("Escoger decoración")) == null) { up(); Thread.sleep(900) }; tapText("Escoger decoración"); shot("14b-deco"); dev.pressBack()
        tap("Turnos"); Thread.sleep(400)
        if (dev.findObject(By.text("Ajustar")) == null) repeat(4) { dev.swipe(dev.displayWidth / 4, dev.displayHeight * 3 / 10, dev.displayWidth / 4, dev.displayHeight * 8 / 10, 12) }; Thread.sleep(900)
        tapText("Ajustar"); shot("15-letras"); dev.pressBack(); dev.pressBack()
        // La burbuja, encima de otra app
        ui { a.startForegroundService(Intent(a, BubbleService::class.java)) }
        Thread.sleep(800); dev.pressHome()
        shot("16-burbuja", 2500)
        val b = dev.wait(Until.findObject(By.descStartsWith("Turnos: ")), 4000)
        assertNotNull("No está la burbuja", b); b.click(); shot("17-panel")
        dev.wait(Until.findObject(By.descStartsWith("Sacar turno F")), 5000).click(); shot("18-panel-saco")
        dev.wait(Until.findObject(By.textStartsWith("Espera ")), 5000).click(); shot("19-panel-espera")
        tapText("Calcular"); shot("20-panel-calc")
        ui { a.stopService(Intent(a, BubbleService::class.java)) }
    }
}
