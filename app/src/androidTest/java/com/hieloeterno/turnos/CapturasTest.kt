package com.hieloeterno.turnos

import android.content.Intent
import android.os.ParcelFileDescriptor
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CapturasTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx = ins.targetContext
    private val args = InstrumentationRegistry.getArguments()
    private val pre = args.getString("pre") ?: "x"

    private fun sh(c: String) {
        ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(c)).use { it.readBytes() }
    }
    private fun shot(n: String, wait: Long = 1500) { Thread.sleep(wait); sh("screencap -p /sdcard/caps/$pre-$n.png") }

    @Test fun capturas() {
        Demo.seed(ctx, listOf(17.2, 11.5, 8.0, 6.1, 3.4, 1.0, 0.2), dark = args.getString("dark") ?: "off")
        val a = ins.startActivitySync(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        shot("1", 4000)
        for (i in 2..4) { sh("input swipe 500 1000 500 300 600"); shot("$i") }
        ctx.startActivity(Intent(ctx, HistoryActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        shot("h1", 3000)
        ins.runOnMainSync { a.startForegroundService(Intent(a, BubbleService::class.java)) }
        shot("b1", 2500)
    }
}
