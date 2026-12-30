package com.hieloeterno.turnos

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/** Una pestaña de la app. */
abstract class Pane(val a: MainActivity) {
    abstract val view: View
    abstract fun render()
    /** Espacio que ocupa arriba la barra de estado del celular. */
    open fun insets(top: Int) {}
    open fun shown() {}
}

/**
 * La app: cuatro pestañas (Turnos, Nivel, Historial, Ajustes).
 * En celular van abajo; en tablet, en una barra a la izquierda.
 */
class MainActivity : Activity() {

    companion object {
        /** Se conserva al girar la pantalla o cambiar la apariencia. */
        private var tab = 0
    }

    private val handler = Handler(Looper.getMainLooper())
    private val listener: () -> Unit = { render() }
    /** Cada 5 s se actualizan los tiempos y se revisa si hay que avisar. */
    private val tick = object : Runnable {
        override fun run() {
            TurnStore.checkDay()
            // A medianoche puede empezar otra fecha especial
            Theme.refresh(this@MainActivity)
            if (Theme.deco !== shownDeco) { recreate(); return }
            if (!BubbleService.running) Alerts.check(this@MainActivity)
            render()
            handler.postDelayed(this, 5_000)
        }
    }

    /** true en tablet: barra lateral y dos columnas. */
    var wide = false
        private set
    private lateinit var root: FrameLayout
    private lateinit var host: FrameLayout
    private lateinit var nav: LinearLayout
    private lateinit var callBar: CallBar
    lateinit var fiesta: Fiesta
        private set
    private var callWrap: View? = null
    private lateinit var snack: LinearLayout
    private lateinit var snackText: TextView
    private val panes = arrayOfNulls<Pane>(4)
    private val navItems = mutableListOf<NavItem>()
    private var topInset = 0
    private var keyboard = false
    private var pendingBubble = false
    private var shownDeco: Deco? = null
    private var shownUndo = 0
    private var hitDay: Boolean? = null
    private var hitMonth: Boolean? = null
    private val hideSnack = Runnable { showSnack(false) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // En celular siempre derecha: acostado no caben las teclas. Las tablets giran libremente.
        if (resources.configuration.smallestScreenWidthDp < 600) requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        TurnStore.init(this)
        Theme.load(this)
        shownDeco = Theme.deco
        shownUndo = TurnStore.undoVersion
        wide = widthDp >= 720 && resources.configuration.screenHeightDp >= 480
        pendingBubble = savedInstanceState?.getBoolean("burbuja") ?: false
        window.setBackgroundDrawable(ColorDrawable(Col.BG))
        setContentView(build())
        edgeToEdge()
        select(intent?.getIntExtra("tab", tab)?.coerceIn(0, 3) ?: tab, animate = false)
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putBoolean("burbuja", pendingBubble)
    }

    override fun onResume() {
        super.onResume()
        if (pendingBubble && Settings.canDrawOverlays(this)) {
            pendingBubble = false
            startBubble()
        }
        TurnStore.addListener(listener)
        handler.post(tick)
    }

    override fun onPause() {
        super.onPause()
        TurnStore.removeListener(listener)
        handler.removeCallbacks(tick)
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (tab != 0) select(0) else @Suppress("DEPRECATION") super.onBackPressed()
    }

    // ---------------- Armazón ----------------

    @Suppress("DEPRECATION")
    private fun edgeToEdge() {
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = if (wide) Color.TRANSPARENT else Col.CARD
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        var f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
        if (!Theme.dark) {
            f = f or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
            if (wide) f = f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
        window.decorView.systemUiVisibility = f
    }

    private fun build(): View {
        root = FrameLayout(this).apply { setBackgroundColor(Col.BG) }
        fiesta = Fiesta(root)
        host = FrameLayout(this)
        nav = if (wide) buildRail() else buildBottomNav()
        callBar = CallBar(this, false) { callNext() }

        if (wide) {
            val r = LinearLayout(this)
            r.addView(nav, lp(dp(96), MATCH))
            r.addView(host, lp(0, MATCH, 1f))
            root.addView(r, flp(MATCH, MATCH))
        } else {
            val col = column()
            col.addView(host, lp(MATCH, 0, 1f))
            // Llamar al que sigue, siempre al alcance del pulgar
            val wrap = FrameLayout(this).apply { setPadding(dp(14), dp(10), dp(14), dp(10)); setBackgroundColor(Col.CARD) }
            wrap.addView(callBar, flp(MATCH, WRAP))
            callWrap = wrap
            col.addView(wrap, lp(MATCH, WRAP))
            col.addView(nav, lp(MATCH, WRAP))
            root.addView(col, flp(MATCH, MATCH))
        }

        snack = row().apply {
            background = rounded(Color.parseColor("#F4F5F8"), dp(16).toFloat())
            setPadding(dp(18), dp(4), dp(6), dp(4))
            elevation = dp(10).toFloat()
            visibility = View.GONE
        }
        snackText = label("", 18f, Col.DARK_INK, SEMI)
        snack.addView(snackText, lp(0, WRAP, 1f))
        snack.addView(btn("Deshacer", Color.TRANSPARENT, Color.parseColor("#8F5A00")) {
            TurnStore.undo(); showSnack(false)
        })
        // El aviso sale arriba, sobre el encabezado: abajo taparía las teclas y las filas
        root.addView(snack, flp(if (wide) dp(minOf(400, ((widthDp - 96) * 0.519f - 48).toInt())) else MATCH, WRAP, Gravity.TOP or Gravity.START).apply {
            setMargins(dp(if (wide) 96 + 32 else 12), 0, dp(12), 0)
        })

        root.setOnApplyWindowInsetsListener { _, ins ->
            @Suppress("DEPRECATION") val bottom = ins.systemWindowInsetBottom
            @Suppress("DEPRECATION") val left = ins.systemWindowInsetLeft
            @Suppress("DEPRECATION") val right = ins.systemWindowInsetRight
            @Suppress("DEPRECATION") val top = ins.systemWindowInsetTop
            topInset = top
            keyboard = bottom > dp(160)
            if (!wide) nav.visibility = if (keyboard) View.GONE else View.VISIBLE
            updateCallBar()
            if (wide) {
                root.setPadding(left, 0, right, bottom)
                nav.setPadding(0, top + dp(14), 0, dp(14))
            } else {
                root.setPadding(left, 0, right, if (keyboard) bottom else 0)
                nav.setPadding(dp(6), dp(6), dp(6), dp(6) + if (keyboard) 0 else bottom)
            }
            panes.forEach { it?.insets(top) }
            placeSnack()
            ins
        }
        return root
    }

    private class NavItem(val box: LinearLayout, val pill: FrameLayout, val ic: ImageView, val tx: TextView)

    private fun navItem(i: Int): View {
        val names = listOf("Turnos", "Nivel", "Historial", "Ajustes")
        val icons = listOf(R.drawable.ic_ticket, R.drawable.ic_gauge, R.drawable.ic_chart, R.drawable.ic_sliders)
        val b = column().apply { gravity = Gravity.CENTER; contentDescription = names[i] }
        val pill = FrameLayout(this)
        val ic = icon(icons[i], Col.MUTE, 24)
        pill.addView(ic, flp(dp(24), dp(24), Gravity.CENTER))
        val tx = label(names[i], 13f, Col.MUTE, SEMI)
        b.addView(pill, lp(dp(60), dp(32)))
        b.addView(tx, lp(WRAP, WRAP).top(dp(4)))
        b.setPadding(0, dp(4), 0, dp(4))
        b.setOnClickListener { it.tap(); select(i) }
        pressFeedback(b)
        navItems.add(NavItem(b, pill, ic, tx))
        return b
    }

    private fun buildBottomNav() = LinearLayout(this).apply {
        setBackgroundColor(Col.CARD)
        for (i in 0..3) addView(navItem(i), lp(0, WRAP, 1f))
    }

    private fun buildRail() = column().apply {
        setBackgroundColor(Col.CARD)
        gravity = Gravity.CENTER_HORIZONTAL
        val logo = FrameLayout(context).apply { background = rounded(Col.RED, dp(14).toFloat()) }
        logo.addView(icon(R.drawable.ic_ticket, Color.WHITE, 28), flp(dp(28), dp(28), Gravity.CENTER))
        addView(logo, lp(dp(48), dp(48)).apply { bottomMargin = dp(18) })
        for (i in 0..3) addView(navItem(i), lp(MATCH, WRAP).top(dp(12)))
        addView(View(context), lp(1, 0, 1f))
        addView(iconBtn(R.drawable.ic_bubble, "Burbuja flotante", Col.INK, Col.FIELD) { toggleBubble() })
        addView(iconBtn(if (Theme.dark) R.drawable.ic_sun else R.drawable.ic_moon, "Cambiar claro u oscuro", Col.INK, Col.FIELD) { flipDark() }
            .apply { (layoutParams as LinearLayout.LayoutParams).topMargin = dp(12) })
    }

    private fun paneOf(i: Int): Pane = panes[i] ?: when (i) {
        0 -> TurnsPane(this)
        1 -> LevelPane(this)
        2 -> HistoryPane(this)
        else -> SettingsPane(this)
    }.also {
        panes[i] = it
        host.addView(it.view, flp(MATCH, MATCH))
        it.insets(topInset)
    }

    fun select(i: Int, animate: Boolean = true) {
        val changed = i != tab
        tab = i
        val p = paneOf(i)
        panes.forEachIndexed { k, q -> q?.view?.visibility = if (k == i) View.VISIBLE else View.GONE }
        if (changed && animate) p.view.enter(fromY = dp(10).toFloat())
        navItems.forEachIndexed { k, n ->
            val on = k == i
            n.box.isSelected = on
            val c = Paleta.tabs[k]
            n.ic.imageTintList = ColorStateList.valueOf(if (on) Color.WHITE else Col.MUTE)
            n.tx.setTextColor(if (on) (if (Theme.dark) mix(c, Color.WHITE, 0.5f) else c) else Col.MUTE)
            n.pill.background = if (on) gradient(intArrayOf(c, mix(c, Color.WHITE, 0.22f))).apply { cornerRadius = dp(16).toFloat() } else null
            if (on && changed) n.pill.pop(1.25f)
        }
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(root.windowToken, 0)
        updateCallBar()
        p.shown()
        render()
        placeSnack()
    }

    private fun updateCallBar() { callWrap?.visibility = if (tab == 0 && !keyboard) View.VISIBLE else View.GONE }

    // ---------------- Pintar ----------------

    private fun render() {
        val now = TurnStore.now()
        panes[tab]?.render()
        if (!wide) callBar.render(now)
        goals()
        if (TurnStore.undoVersion != shownUndo) {
            shownUndo = TurnStore.undoVersion
            TurnStore.undoLabel?.let { snackText.text = it; showSnack(true) }
        }
    }

    /** Confeti al cruzar la meta (una vez por día o por mes; no al abrir la app). */
    private fun goals() {
        val lv = TurnStore.level()
        val dayHit = lv.pct != null && lv.total >= 20 && lv.pct + 1e-9 >= Goal.get(this)
        if (hitDay == false && dayHit && once("confeti_dia", TurnStore.day)) celebrate("Meta del día cumplida: ${pctText(lv.pct)}")
        hitDay = dayHit
        val ym = TurnStore.day.substring(0, 7)
        val m = TurnStore.monthSum(ym)
        val mp = m.pct
        val monthHit = mp != null && m.total >= 200 && mp + 1e-9 >= MonthGoal.get(this)
        if (hitMonth == false && monthHit && once("confeti_mes", ym)) celebrate("Meta del mes cumplida: ${pctText(mp)}")
        hitMonth = monthHit
    }

    private fun once(key: String, value: String): Boolean {
        val sp = getSharedPreferences("turnos", MODE_PRIVATE)
        if (sp.getString(key, "") == value) return false
        sp.edit().putString(key, value).apply()
        return true
    }

    private fun celebrate(msg: String) {
        toast(msg)
        if (Theme.animationsOn(this)) root.addView(ConfettiView(this), flp(MATCH, MATCH))
    }

    private fun placeSnack() {
        val p = snack.layoutParams as FrameLayout.LayoutParams
        val m = topInset + dp(if (wide) 20 else 6)
        if (p.topMargin != m) { p.topMargin = m; snack.layoutParams = p }
    }

    private fun showSnack(on: Boolean) {
        handler.removeCallbacks(hideSnack)
        snack.animate().cancel()
        if (on) {
            if (snack.visibility != View.VISIBLE) {
                snack.visibility = View.VISIBLE
                snack.alpha = 0f; snack.translationY = -dp(24).toFloat()
            }
            snack.animate().alpha(1f).translationY(0f).setDuration(200).withEndAction(null).start()
            handler.postDelayed(hideSnack, 7_000)
        } else {
            snack.animate().alpha(0f).translationY(-dp(24).toFloat()).setDuration(160)
                .withEndAction { snack.visibility = View.GONE }.start()
        }
    }

    // ---------------- Acciones ----------------

    private val turnsPane get() = panes[0] as? TurnsPane
    fun generate(l: String) {
        Sound.play(this, false)
        TurnStore.generate(l) { t ->
            fiesta.fly(turnsPane?.keyOf(l), if (wide) turnsPane?.queueAnchor else callBar, t.code, Paleta.of(l))
            turnsPane?.cheer()
        }
    }
    fun call(id: String) {
        val t = TurnStore.turns.find { it.id == id } ?: return
        Sound.play(this, true)
        TurnStore.call(id)
        fiesta.burst(if (wide) turnsPane?.bigCall else callBar, Paleta.of(t.letter))
        turnsPane?.cheer()
        // Racha de turnos a tiempo: cada 10 hay fiesta
        val r = Racha.hoy()
        if (r > 0 && r % 10 == 0) celebrate("¡Racha de $r turnos a tiempo!")
    }
    fun callNext() { TurnStore.waiting.firstOrNull()?.let { call(it.id) } }
    fun flipDark() { Theme.flipDark(this); recreate() }

    fun toggleBubble() {
        if (BubbleService.running) {
            stopService(Intent(this, BubbleService::class.java))
            handler.postDelayed({ render() }, 300)
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        if (!Settings.canDrawOverlays(this)) {
            pendingBubble = true
            toast("Activa “Mostrar sobre otras apps” para Turnos y vuelve")
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        startBubble()
    }

    private fun startBubble() {
        startForegroundService(Intent(this, BubbleService::class.java))
        handler.postDelayed({ render() }, 300)
    }

    fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
