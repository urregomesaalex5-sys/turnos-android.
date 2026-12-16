package com.hieloeterno.turnos

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import kotlin.math.abs

/**
 * La burbuja flotante: un círculo rojo que queda encima de cualquier app.
 * Al tocarlo se abre un panel con las letras (para sacar turnos) y la
 * lista de espera con el límite de 15 minutos.
 */
class BubbleService : Service() {

    companion object {
        @Volatile var running = false
        private const val CHANNEL = "burbuja"
        private const val ACTION_STOP = "com.hieloeterno.turnos.STOP"
    }

    private lateinit var wm: WindowManager
    private lateinit var bubble: BubbleView
    private lateinit var bubbleLp: WindowManager.LayoutParams
    private var panel: LinearLayout? = null
    private var panelLp: WindowManager.LayoutParams? = null
    /** Paneles que se están cerrando con animación (para quitarlos aunque se apague el servicio). */
    private val closing = mutableListOf<View>()
    private var tab = 0 // 0 = generar, 1 = espera
    private var lastMsg = "Toca una letra para sacar el siguiente turno."
    private var estLetter: String? = null
    private var clockView: TextView? = null
    /** Reloj con segundero: solo corre mientras el panel está abierto. */
    private val secTick = object : Runnable {
        override fun run() {
            val c = clockView ?: return
            c.text = clock(TurnStore.now())
            handler.postDelayed(this, 1000 - (TurnStore.now() % 1000))
        }
    }

    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            TurnStore.checkDay()
            render()
            handler.postDelayed(this, 15_000)
        }
    }
    private val listener: () -> Unit = { render() }
    /** Revisa cada 5 s si algún turno llegó a 12 min (vibra y hace latir la burbuja). */
    private val alertTick = object : Runnable {
        override fun run() {
            if (Alerts.check(this@BubbleService) && panel != null) render() else renderBubble()
            handler.postDelayed(this, 5_000)
        }
    }

    private val bubbleSize get() = dp(64)
    /** Más alta en Navidad para que quepa el gorro. */
    private val bubbleH get() = if (Theme.xmas) dp(86) else dp(64)
    private val panelWidth get() = dp(292)
    private val screenW get() = resources.displayMetrics.widthPixels
    private val screenH get() = resources.displayMetrics.heightPixels

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        TurnStore.init(this)
        Theme.load(this)
        startAsForeground()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        createBubble()
        TurnStore.addListener(listener)
        running = true
        handler.post(tick)
        handler.postDelayed(alertTick, 5_000)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacksAndMessages(null)
        TurnStore.removeListener(listener)
        closePanel()
        closing.toList().forEach { removePanelView(it) }
        try { wm.removeView(bubble) } catch (_: Exception) {}
        super.onDestroy()
    }

    // ---------------- Notificación (obligatoria para seguir activa) ----------------

    private fun startAsForeground() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Burbuja de turnos", NotificationManager.IMPORTANCE_LOW)
        )
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, BubbleService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE
        )
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Burbuja de turnos activa")
            .setContentText("Toca para abrir la app")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, R.drawable.ic_stat), "Quitar burbuja", stop
                ).build()
            )
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
    }

    // ---------------- Burbuja ----------------

    private fun overlayParams(w: Int, h: Int) = WindowManager.LayoutParams(
        w, h,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private fun createBubble() {
        bubble = BubbleView(this)
        bubbleLp = overlayParams(bubbleSize, bubbleH).apply {
            x = screenW - bubbleSize - dp(8)
            y = dp(180)
        }
        wm.addView(bubble, bubbleLp)

        val slop = ViewConfiguration.get(this).scaledTouchSlop
        var startX = 0
        var startY = 0
        var touchX = 0f
        var touchY = 0f
        var moved = false
        bubble.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = bubbleLp.x; startY = bubbleLp.y
                    touchX = e.rawX; touchY = e.rawY
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - touchX).toInt()
                    val dy = (e.rawY - touchY).toInt()
                    if (abs(dx) > slop || abs(dy) > slop) moved = true
                    if (moved) {
                        bubbleLp.x = startX + dx
                        bubbleLp.y = startY + dy
                        wm.updateViewLayout(bubble, bubbleLp)
                        positionPanel()
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (moved) snapToEdge() else { v.performClick(); togglePanel() }
                    true
                }
                else -> false
            }
        }
        renderBubble()
    }

    /** Al soltarla, se pega al borde más cercano. */
    private fun snapToEdge() {
        bubbleLp.x = if (bubbleLp.x + bubbleSize / 2 < screenW / 2) dp(8) else screenW - bubbleSize - dp(8)
        bubbleLp.y = bubbleLp.y.coerceIn(dp(24), (screenH - bubbleH - dp(24)).coerceAtLeast(dp(24)))
        wm.updateViewLayout(bubble, bubbleLp)
        positionPanel()
    }

    private fun renderBubble() {
        val now = TurnStore.now()
        val count = TurnStore.waiting.size
        val warn = Alerts.warning(now).isNotEmpty()
        val over = Alerts.overdue(now).isNotEmpty()
        bubble.text = if (count == 0) (if (Theme.xmas) "★" else "+") else count.toString()
        // Amarillo: a alguien le faltan 5 min. Rojo con borde oscuro: hay vencidos.
        bubble.state = when { over -> 2; warn -> 1; else -> 0 }
    }

    private fun togglePanel() {
        if (panel == null) openPanel() else closePanel(true)
    }

    private fun openPanel() {
        val p = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = if (Theme.xmas) rounded(Col.PANEL, dp(20).toFloat(), dp(2), Theme.GOLD)
                         else rounded(Col.PANEL, dp(20).toFloat(), dp(1), Col.LINE)
            setPadding(dp(12), dp(if (Theme.xmas) 0 else 10), dp(12), dp(12))
            clipToOutline = true
        }
        val lp = overlayParams(panelWidth, WindowManager.LayoutParams.WRAP_CONTENT)
        panel = p
        panelLp = lp
        wm.addView(p, lp)
        positionPanel()
        render()
        // El panel se abre creciendo desde la burbuja
        if (Theme.animationsOn(this)) {
            val onLeft = lp.x < bubbleLp.x
            p.pivotX = if (onLeft) panelWidth.toFloat() else 0f
            p.pivotY = (bubbleLp.y + bubbleH / 2 - lp.y).toFloat().coerceAtLeast(0f)
            p.alpha = 0f
            p.scaleX = 0.75f
            p.scaleY = 0.75f
            p.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(230)
                .setInterpolator(OvershootInterpolator(1.1f)).start()
        }
    }

    private fun closePanel(animate: Boolean = false) {
        handler.removeCallbacks(secTick)
        clockView = null
        val p = panel
        panel = null
        panelLp = null
        if (p == null) return
        if (animate && Theme.animationsOn(this)) {
            closing.add(p)
            p.animate().alpha(0f).scaleX(0.85f).scaleY(0.85f).setDuration(140).start()
            handler.postDelayed({ removePanelView(p) }, 150)
        } else {
            removePanelView(p)
        }
    }

    private fun removePanelView(p: View) {
        closing.remove(p)
        try { wm.removeView(p) } catch (_: Exception) {}
    }

    /** Pone el panel al lado de la burbuja, hacia el centro de la pantalla. */
    private fun positionPanel() {
        val p = panel ?: return
        val lp = panelLp ?: return
        lp.x = if (bubbleLp.x + bubbleSize / 2 > screenW / 2)
            (bubbleLp.x - panelWidth - dp(8)).coerceAtLeast(0)
        else
            (bubbleLp.x + bubbleSize + dp(8)).coerceAtMost((screenW - panelWidth).coerceAtLeast(0))
        lp.y = bubbleLp.y.coerceAtMost(screenH - dp(460)).coerceAtLeast(dp(24))
        try { wm.updateViewLayout(p, lp) } catch (_: Exception) {}
    }

    private fun render() {
        if (!::bubble.isInitialized) return
        renderBubble()
        val p = panel ?: return
        p.removeAllViews()
        if (Theme.xmas) p.addView(Garland(this), lp(MATCH, WRAP).apply { bottomMargin = dp(2) })
        val now = TurnStore.now()
        val waiting = TurnStore.waiting
        val late = TurnStore.lateCount(now)

        // Encabezado: reloj con segundero, Abrir app y cerrar
        val head = row()
        val cv = label(clock(TurnStore.now()), 19f, Col.INK, true).apply {
            fontFeatureSettings = "tnum"
        }
        clockView = cv
        head.addView(cv, lp(0, WRAP, 1f))
        handler.removeCallbacks(secTick)
        handler.post(secTick)
        head.addView(btn("Abrir app", Col.BG, Col.INK) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            closePanel(true)
        }.apply { textSize = 13f })
        head.addView(btn("×", Col.PANEL, Col.MUTE) { closePanel(true) }.apply { textSize = 22f })
        p.addView(head)

        // Pestañas
        val tabs = row().apply { setPadding(0, dp(6), 0, dp(8)) }
        val waitLabel = "Espera ${waiting.size}" + if (late > 0) " · $late!" else ""
        tabs.addView(tabBtn("Generar", tab == 0) { tab = 0; render() }, lp(0, WRAP, 1f).apply { marginEnd = dp(4) })
        tabs.addView(tabBtn(waitLabel, tab == 1) { tab = 1; render() }, lp(0, WRAP, 1.1f).apply { marginEnd = dp(4) })
        tabs.addView(tabBtn("Calcular", tab == 2) { tab = 2; render() }, lp(0, WRAP, 1f))
        p.addView(tabs)

        when (tab) {
            0 -> renderGenerate(p)
            1 -> renderWaiting(p, waiting, late, now)
            else -> renderEstimate(p)
        }
        if (Theme.xmas) p.addView(label("❄  Felices fiestas  ❄", 12f, Theme.GREEN, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, 0)
        }, lp(MATCH, WRAP))
    }

    private fun renderGenerate(p: LinearLayout) {
        val grid = GridLayout(this).apply { columnCount = 3 }
        for (l in TurnStore.letters) {
            val busy = l in TurnStore.pending
            val green = Theme.xmas && TurnStore.letters.indexOf(l) % 2 == 1
            val b = btn(keyText(l, if (busy) "sacando…" else "sigue $l${TurnStore.next(l)}"),
                if (green) Col.GREEN_SOFT else Col.RED_SOFT, if (green) Theme.GREEN else Col.BAD) {
                if (l !in TurnStore.pending) {
                    Sound.play(this, false)
                    TurnStore.generate(l) { t ->
                        lastMsg = "Último: ${t.code} · ${hm(t.created)}"
                        render()
                    }
                }
            }.apply {
                if (busy) alpha = 0.55f
                if (Theme.xmas) background = rounded(if (green) Col.GREEN_SOFT else Col.RED_SOFT, dp(14).toFloat(), dp(2), Theme.GOLD)
                textSize = 12f
                setPadding(dp(2), dp(8), dp(2), dp(8))
            }
            grid.addView(b, GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED, 1f),
                GridLayout.spec(GridLayout.UNDEFINED, 1f)
            ).apply {
                width = 0
                setMargins(dp(3), dp(3), dp(3), dp(3))
            })
        }
        if (TurnStore.letters.isEmpty()) grid.addView(label("No hay letras. Añádelas en la app.", 14f, Col.MUTE))
        p.addView(grid)
        if (TurnStore.pending.isNotEmpty()) {
            val r = row().apply { setPadding(dp(2), dp(8), 0, 0) }
            r.addView(spinner())
            r.addView(label("  Sacando turno… (la conexión está lenta)", 13f, Col.MUTE))
            p.addView(r)
        } else {
            p.addView(label(lastMsg, 14f, Col.MUTE).apply { setPadding(dp(2), dp(8), 0, 0) })
        }
        TurnStore.undoLabel?.let { u ->
            p.addView(btn("Deshacer: $u", Col.BG, Col.INK) { TurnStore.undo() }.apply { textSize = 13f },
                lp(MATCH, WRAP).apply { topMargin = dp(8) })
        }
    }

    private fun renderWaiting(p: LinearLayout, waiting: List<Turn>, late: Int, now: Long) {
        // Nivel de servicio
        val lv = TurnStore.level()
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Col.BG, dp(14).toFloat())
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        val top = row()
        top.addView(label(pctText(lv.pct), 26f, levelColor(lv.pct), true), lp(0, WRAP, 1f))
        top.addView(label("nivel de\nservicio", 12f, Col.MUTE))
        box.addView(top)
        val base = if (TurnStore.baseTotal > 0) " (incluye ${TurnStore.baseTotal} de antes)" else ""
        box.addView(label("${lv.ok} de ${lv.total} a tiempo$base", 12f, Col.INK))
        box.addView(label(levelDetail(lv), 12f, Col.MUTE))
        box.addView(label(Goal.text(lv, Goal.get(this)), 12f, Col.INK, true).apply { setPadding(0, dp(4), 0, 0) })
        p.addView(box, lp(MATCH, WRAP).apply { bottomMargin = dp(8) })
        Alerts.banner(now)?.let { (txt, red) ->
            p.addView(label(txt, 14f, if (red) Color.WHITE else Col.DARK_INK, true).apply {
                background = rounded(if (red) Col.RED else Col.WARN, dp(12).toFloat())
                setPadding(dp(10), dp(8), dp(10), dp(8))
            }, lp(MATCH, WRAP).apply { bottomMargin = dp(8) })
        }

        val sum = "${waiting.size} en espera · límite 15 min" + if (late > 0) " · $late pasados" else ""
        p.addView(label(sum, 13f, if (late > 0) Col.BAD else Col.MUTE, late > 0).apply { setPadding(dp(2), 0, 0, dp(6)) })
        if (waiting.isEmpty()) {
            p.addView(label("Nadie esperando.", 14f, Col.MUTE).apply { setPadding(dp(2), dp(8), 0, dp(8)) })
            return
        }
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        for (t in waiting) {
            val w = now - t.created
            val item = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, dp(6), 0, dp(6))
            }
            val r = row()
            r.addView(label(t.code, 20f, Col.INK, true), lp(dp(64), WRAP))
            val txt = hm(t.created) + " · " + (if (w > TurnStore.LIMIT_MS) "excedido " else "") + dur(w)
            r.addView(label(txt, 13f, waitColor(w), w > TurnStore.LIMIT_MS), lp(0, WRAP, 1f))
            r.addView(btn("Llamar", Col.RED, Color.WHITE) { Sound.play(this, true); TurnStore.call(t.id) }.apply {
                textSize = 13f
                minHeight = dp(38); minimumHeight = dp(38)
            })
            item.addView(r)
            item.addView(waitBar(w), lp(MATCH, dp(6)).apply { topMargin = dp(4) })
            list.addView(item)
        }
        val scroll = ScrollView(this)
        scroll.addView(list)
        val h = if (waiting.size > 4) dp(300) else WRAP
        p.addView(scroll, lp(MATCH, h))
    }

    private fun renderEstimate(p: LinearLayout) {
        p.addView(label("¿Qué letra le vas a dar?", 13f, Col.MUTE))
        val hs = android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        val chips = row().apply { setPadding(0, dp(4), 0, dp(6)) }
        if (estLetter != null && estLetter !in TurnStore.letters) estLetter = null
        for (opt in listOf<String?>(null) + TurnStore.letters) {
            val on = opt == estLetter
            chips.addView(btn(opt ?: "Todas", if (on) Col.INK else Col.BG, if (on) Color.WHITE else Col.INK) {
                estLetter = opt; render()
            }.apply { textSize = 13f; minHeight = dp(38); minimumHeight = dp(38) },
                lp(WRAP, WRAP).apply { marginEnd = dp(4) })
        }
        hs.addView(chips)
        p.addView(hs)
        val e = TurnStore.estimate(estLetter)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Col.RED_SOFT, dp(14).toFloat())
            setPadding(dp(12), dp(8), dp(12), dp(10))
        }
        box.addView(label("Dígale al cliente", 12f, Col.BAD))
        box.addView(label("${e.tellLow} a ${e.tellHigh} min", 28f, Col.BAD, true))
        p.addView(box, lp(MATCH, WRAP))
        val (ex, det) = estimateLines(e)
        p.addView(label(ex, 15f, Col.INK, true).apply { setPadding(dp(2), dp(8), 0, 0) })
        p.addView(label(det + if (!e.enoughData) "\nCon pocos datos se usa 10 min de base." else "", 12f, Col.MUTE)
            .apply { setPadding(dp(2), dp(2), 0, 0) })
    }

    private fun tabBtn(text: String, on: Boolean, click: () -> Unit) =
        btn(text, if (on) (if (Theme.xmas) Theme.GREEN else Col.INK) else Col.BG, if (on) Color.WHITE else Col.INK, click).apply { textSize = 13f }

    private fun row() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
}
