package com.hieloeterno.turnos

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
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
import android.widget.FrameLayout
import android.widget.LinearLayout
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
    private var tab = 0 // 0 = sacar, 1 = espera, 2 = calcular
    private var bubbleRight = true
    private var estLetter: String? = null

    private val handler = Handler(Looper.getMainLooper())
    /** Cada 5 s: tiempos al día y aviso si alguien llegó a 10 min o se venció. */
    private val tick = object : Runnable {
        override fun run() {
            TurnStore.checkDay()
            Theme.refresh(this@BubbleService)
            Alerts.check(this@BubbleService)
            render()
            handler.postDelayed(this, 5_000)
        }
    }
    /** Reloj con segundero: solo corre mientras el panel está abierto. */
    private val secTick = object : Runnable {
        override fun run() {
            val p = parts ?: return
            p.clock.text = clock(TurnStore.now())
            handler.postDelayed(this, 1000 - (TurnStore.now() % 1000))
        }
    }
    private val listener: () -> Unit = { render() }

    private val bubbleSize get() = dp(66)
    /** Más alta en Navidad para que quepa el gorro. */
    private val bubbleH get() = if (Theme.gorro != Gorro.NINGUNO) dp(98) else dp(66)
    private val panelWidth get() = minOf(dp(320), screenW - dp(16))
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
        Theme.onChange = { restyle() }
        running = true
        handler.post(tick)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    /** Al girar la tablet, la burbuja se queda pegada al borde y dentro de la pantalla. */
    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        val right = bubbleRight
        val was = Theme.dark
        Theme.load(this)
        if (was != Theme.dark) restyle()
        handler.post {
            bubbleLp.x = if (right) screenW else 0
            snapToEdge()
        }
    }

    /** Cambió la apariencia (claro, oscuro o Navidad): se vuelve a dibujar todo. */
    private fun restyle() {
        val open = panel != null
        closePanel()
        bubbleLp.height = bubbleH
        try { wm.updateViewLayout(bubble, bubbleLp) } catch (_: Exception) {}
        bubble.invalidate()
        if (open) openPanel()
    }

    override fun onDestroy() {
        running = false
        Theme.onChange = null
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
                    if (moved) snapToEdge() else { v.performClick(); v.tap(); togglePanel() }
                    true
                }
                MotionEvent.ACTION_CANCEL -> { if (moved) snapToEdge(); true }
                else -> false
            }
        }
        renderBubble()
    }

    /** Al soltarla, se pega al borde más cercano. */
    private fun snapToEdge() {
        bubbleRight = bubbleLp.x + bubbleSize / 2 >= screenW / 2
        bubbleLp.x = if (bubbleRight) screenW - bubbleSize - dp(6) else dp(6)
        bubbleLp.y = bubbleLp.y.coerceIn(dp(24), (screenH - bubbleH - dp(24)).coerceAtLeast(dp(24)))
        wm.updateViewLayout(bubble, bubbleLp)
        positionPanel()
    }

    private fun renderBubble() {
        val now = TurnStore.now()
        val w = TurnStore.waiting
        val first = w.firstOrNull()
        bubble.text = if (first == null) "" else w.size.toString()
        bubble.state = if (first == null) 0 else Alerts.stage(first, now)
        bubble.progress = if (first == null) 0f else (now - first.created).toFloat() / TurnStore.LIMIT_MS
    }

    private fun togglePanel() {
        if (panel == null) openPanel() else closePanel(true)
    }

    /** Todo lo que cambia dentro del panel; se crea una sola vez al abrirlo. */
    private inner class Parts {
        val clock = label("", 22f, Color.WHITE, BOLD)
        val mascot = Turnito(this@BubbleService).apply { setOnClickListener { it.tap(); brinca(); clock.pop(1.15f) } }
        val seg = Segment(this@BubbleService) { tab = it; render() }.apply { size = 14f }
        val gen = column()
        val wait = column()
        val est = column()
        val keys = KeyGrid(this@BubbleService, 3, true, { l -> Sound.play(this@BubbleService, false); TurnStore.generate(l) { cheer() } })
        val msg = label("", 15f, Col.INK, SEMI)
        val undo = btn("Deshacer", Color.TRANSPARENT, Col.WARN, 15f) { TurnStore.undo() }.apply { setPadding(dp(10), 0, dp(10), 0) }
        val call = CallBar(this@BubbleService, true) {
            TurnStore.waiting.firstOrNull()?.let { Sound.play(this@BubbleService, true); TurnStore.call(it.id); cheer() }
        }
        val pct = label("", 26f, Col.INK, BOLD)
        val pctInfo = label("", 14f, Col.MUTE)
        val bar = LevelBar(this@BubbleService, Col.LINE, Col.INK)
        val scroll = MaxScroll(this@BubbleService).apply { isVerticalScrollBarEnabled = false }
        val rows = column()
        val empty = label("Nadie en espera.", 15f, Col.MUTE).apply { setPadding(dp(2), dp(10), 0, dp(10)) }
        val list = SyncList<Turn, WaitRow>(rows, 6, { it.id },
            { t -> WaitRow(this@BubbleService, true, { Sound.play(this@BubbleService, true); TurnStore.call(t.id); cheer() }, null) },
            { v, t -> v.bind(t, TurnStore.now()) },
            { id -> if (TurnStore.turns.any { it.id == id }) 1 else -1 })
        val chips = ChipRow(this@BubbleService)
        val tell = label("", 32f, Col.ACC_TEXT, BOLD)
        val exact = label("", 15f, Col.INK, SEMI)
        val detail = label("", 14f, Col.MUTE)
    }
    private var parts: Parts? = null
    /** Turnito y la burbuja celebran cada turno. */
    private fun cheer() { parts?.mascot?.brinca(); parts?.msg?.pop(1.06f); bubble.salta() }

    private fun openPanel() {
        val u = Parts()
        parts = u
        val p = column().apply {
            background = rounded(Col.CARD, dp(26).toFloat())
            clipToOutline = true
        }
        // Cabecera de color con el reloj, Turnito y los botones
        val head = row().apply { setPadding(dp(8), dp(4), dp(8), dp(if (Theme.deco != null) 28 else 4)) }
        val top = FrameLayout(this).apply {
            background = gradient(Paleta.header(0))
            addView(Bolitas(this@BubbleService), flp(MATCH, MATCH))
            addView(head, flp(MATCH, WRAP))
            Theme.deco?.let { addView(Tira(this@BubbleService, it), flp(MATCH, WRAP, Gravity.BOTTOM)) }
        }
        p.addView(top, lp(MATCH, WRAP))
        val body = column().apply { setPadding(dp(14), dp(10), dp(14), dp(14)) }
        // En pantallas bajitas (celular acostado) baja todo el panel; en las demás, solo la lista
        val low = screenH < dp(600)
        p.addView(MaxScroll(this).apply { isVerticalScrollBarEnabled = false; maxH = screenH - dp(if (Theme.deco != null) 114 else 90); addView(body) })
        u.scroll.maxH = if (low) Int.MAX_VALUE else (screenH - dp(480)).coerceIn(dp(110), dp(330))

        head.addView(u.mascot, lp(dp(52), dp(52)))
        head.addView(u.clock, lp(0, WRAP, 1f).apply { marginStart = dp(6) })
        head.addView(iconBtn(R.drawable.ic_open, "Abrir la app", Color.WHITE) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            closePanel(true)
        })
        head.addView(iconBtn(R.drawable.ic_close, "Cerrar", Color.WHITE) { closePanel(true) })
        body.addView(u.seg, lp(MATCH, WRAP))

        // Sacar
        u.gen.addView(u.keys)
        val m = row().apply { minimumHeight = dp(48) }
        m.addView(u.msg, lp(0, WRAP, 1f)); m.addView(u.undo)
        u.gen.addView(m, lp(MATCH, WRAP).top(dp(4)))
        // Espera
        val pr = row()
        pr.addView(u.pct); pr.addView(u.pctInfo, lp(0, WRAP, 1f).apply { marginStart = dp(10) })
        u.wait.addView(pr); u.wait.addView(u.bar, lp(MATCH, WRAP).top(dp(4)))
        u.wait.addView(u.empty)
        u.scroll.addView(u.rows)
        u.wait.addView(u.scroll, lp(MATCH, WRAP).top(dp(8)))
        // Calcular
        u.est.addView(u.chips)
        u.est.addView(label("Dígale al cliente", 14f, Col.MUTE), lp(WRAP, WRAP).top(dp(14)))
        u.est.addView(u.tell, lp(WRAP, WRAP).top(dp(2)))
        u.est.addView(u.exact, lp(WRAP, WRAP).top(dp(8)))
        u.est.addView(u.detail, lp(WRAP, WRAP).apply { topMargin = dp(2); bottomMargin = dp(8) })

        for (v in listOf(u.gen, u.wait, u.est)) body.addView(v, lp(MATCH, WRAP).top(dp(10)))
        body.addView(u.call, lp(MATCH, WRAP).top(dp(6)))

        val lp = overlayParams(panelWidth, WindowManager.LayoutParams.WRAP_CONTENT)
        panel = p
        panelLp = lp
        render()
        p.measure(View.MeasureSpec.makeMeasureSpec(panelWidth, View.MeasureSpec.EXACTLY), View.MeasureSpec.UNSPECIFIED)
        place(p.measuredHeight)
        wm.addView(p, lp)
        // Si el panel crece (llegan turnos), se acomoda para no salirse de la pantalla
        p.addOnLayoutChangeListener { _, _, t, _, b, _, ot, _, ob -> if (b - t != ob - ot) handler.post { positionPanel() } }
        handler.post(secTick)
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
        parts = null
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

    /** Pone el panel al lado de la burbuja, hacia el centro y sin salirse de la pantalla. */
    private fun positionPanel() {
        val p = panel ?: return
        place(p.height)
        try { wm.updateViewLayout(p, panelLp) } catch (_: Exception) {}
    }

    private fun place(h: Int) {
        val lp = panelLp ?: return
        lp.x = if (bubbleLp.x + bubbleSize / 2 > screenW / 2)
            (bubbleLp.x - panelWidth - dp(8)).coerceAtLeast(dp(8))
        else
            (bubbleLp.x + bubbleSize + dp(8)).coerceAtMost((screenW - panelWidth - dp(8)).coerceAtLeast(0))
        lp.y = bubbleLp.y.coerceAtMost(screenH - h - dp(24)).coerceAtLeast(dp(8))
    }

    private fun render() {
        if (!::bubble.isInitialized) return
        renderBubble()
        val u = parts ?: return
        val now = TurnStore.now()
        val waiting = TurnStore.waiting
        u.seg.set(listOf("Sacar", if (waiting.isEmpty()) "Espera" else "Espera ${waiting.size}", "Calcular"), tab)
        u.gen.visibility = if (tab == 0) View.VISIBLE else View.GONE
        u.wait.visibility = if (tab == 1) View.VISIBLE else View.GONE
        u.est.visibility = if (tab == 2) View.VISIBLE else View.GONE
        u.call.visibility = if (tab != 2) View.VISIBLE else View.GONE
        u.call.render(now)
        u.mascot.cara = TurnsPane.caraDe(TurnStore.level(), Goal.get(this))
        when (tab) {
            0 -> {
                u.keys.render()
                u.msg.text = when {
                    TurnStore.pending.isNotEmpty() -> "Sacando turno…"
                    else -> TurnStore.undoLabel ?: "Toca una letra"
                }
                u.msg.setTextColor(if (TurnStore.undoLabel == null) Col.MUTE else Col.INK)
                u.undo.visibility = if (TurnStore.undoLabel == null) View.GONE else View.VISIBLE
            }
            1 -> {
                val lv = TurnStore.level()
                val goal = Goal.get(this)
                u.pct.countPct(lv.pct); u.pct.setTextColor(levelColor(lv.pct))
                u.pctInfo.text = if (lv.total == 0) "nivel de servicio" else "${lv.ok} de ${lv.total} a tiempo"
                u.bar.set(lv.pct, goal, levelFill(lv.pct))
                u.empty.visibility = if (waiting.isEmpty()) View.VISIBLE else View.GONE
                u.list.set(waiting)
            }
            else -> {
                if (estLetter != null && estLetter !in TurnStore.letters) estLetter = null
                val opts = listOf<String?>(null) + TurnStore.letters
                u.chips.set(opts.map { (it ?: "Todas") to (it == estLetter) }) { i -> estLetter = opts[i]; render() }
                val e = TurnStore.estimate(estLetter)
                u.tell.text = "${e.tellLow} a ${e.tellHigh} min"
                val (ex, det) = estimateLines(e)
                u.exact.text = ex; u.detail.text = det
            }
        }
    }
}
