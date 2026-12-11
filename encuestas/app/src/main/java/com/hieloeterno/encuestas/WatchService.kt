package com.hieloeterno.encuestas

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.RingtoneManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator

/**
 * Vigila los turnos aunque la app esté cerrada: avisa cuando se llama un turno nuevo y
 * suena la campanita cuando uno lleva 10 minutos sin marcar (y cada 5 minutos después).
 */
class WatchService : Service() {

    companion object {
        private const val CH_WATCH = "vigia"
        private const val CH_ALERT = "alertas"

        fun start(ctx: Context) {
            val i = Intent(ctx, WatchService::class.java)
            try {
                if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i) else ctx.startService(i)
            } catch (e: Exception) { }
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    /** Qué campanada ya sonó de cada turno (se reinicia si digo "sigue atendiendo"). */
    private val rung = HashMap<String, Int>()
    private var lastPending = -1

    private val tick = object : Runnable {
        override fun run() {
            check()
            handler.postDelayed(this, 10_000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        Store.init(this)
        createChannels()
        startWatching(buildWatchNotification(0))
        Store.onNewCalled = { code -> onNewTurn(code) }
        handler.post(tick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        Store.onNewCalled = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startWatching(n: Notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
    }

    private fun createChannels() {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_WATCH, "Vigilando turnos", NotificationManager.IMPORTANCE_LOW)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERT, "Avisos de encuestas", NotificationManager.IMPORTANCE_HIGH)
        )
    }

    private fun openApp(): PendingIntent =
        PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun buildWatchNotification(pending: Int): Notification {
        val text = if (pending == 0) "Sin encuestas pendientes" else "$pending sin marcar"
        return Notification.Builder(this, CH_WATCH)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Sentinel · encuestas")
            .setContentText(text)
            .setContentIntent(openApp())
            .setOngoing(true)
            .build()
    }

    private fun check() {
        Store.checkDay()
        val pend = Store.pending()

        if (pend.size != lastPending) {
            lastPending = pend.size
            getSystemService(NotificationManager::class.java)
                .notify(1, buildWatchNotification(pend.size))
        }

        val ringing = ArrayList<String>()
        val alive = HashSet<String>()
        for (t in pend) {
            val key = t.id + ":" + Store.baseOf(t)
            alive.add(key)
            val age = Store.ageOf(t)
            if (age >= Store.BELL_FIRST) {
                val idx = ((age - Store.BELL_FIRST) / Store.BELL_EVERY).toInt()
                if ((rung[key] ?: -1) < idx) {
                    rung[key] = idx
                    ringing.add(t.code)
                } else if (!rung.containsKey(key)) {
                    rung[key] = idx
                    ringing.add(t.code)
                }
            }
        }
        rung.keys.retainAll(alive)

        if (ringing.isNotEmpty() && Store.alertsOn) {
            bell()
            val n = Notification.Builder(this, CH_ALERT)
                .setSmallIcon(R.drawable.ic_stat)
                .setContentTitle("Encuesta sin marcar")
                .setContentText(ringing.joinToString(", ") + " sin marcar")
                .setContentIntent(openApp())
                .setAutoCancel(true)
                .build()
            getSystemService(NotificationManager::class.java).notify(2, n)
        }
    }

    private fun onNewTurn(code: String) {
        if (!Store.alertsOn) return
        try {
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 200)
            handler.postDelayed({ tg.release() }, 600)
        } catch (e: Exception) { }
        buzz(120)
    }

    private fun bell() {
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            RingtoneManager.getRingtone(this, uri)?.play()
        } catch (e: Exception) { }
        buzz(350)
    }

    private fun buzz(ms: Long) {
        try {
            val v = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        } catch (e: Exception) { }
    }
}
