package com.hieloeterno.turnos

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() {
            TurnStore.checkDay()
            render()
            handler.postDelayed(this, 15_000)
        }
    }
    private val listener: () -> Unit = { render() }

    private lateinit var root: FrameLayout
    private lateinit var scroll: ScrollView
    private lateinit var headBlock: View
    private lateinit var miniBar: LinearLayout
    private lateinit var miniPct: TextView
    private lateinit var miniInfo: TextView
    private lateinit var headPct: TextView
    private lateinit var soundBtn: Button
    /** Turnos que ya se veían: solo los nuevos entran con animación. */
    private var knownWait: Set<String>? = null
    private var knownCalled: Set<String>? = null
    private val busyIds = mutableSetOf<String>()
    private var hitDay: Boolean? = null
    private var hitMonth: Boolean? = null
    private lateinit var stats: TextView
    private lateinit var bubbleBtn: Button
    private lateinit var keys: GridLayout
    private lateinit var editRow: LinearLayout
    private lateinit var newLetter: EditText
    private lateinit var seqSpinner: Spinner
    private lateinit var seqNum: EditText
    private lateinit var estChips: LinearLayout
    private lateinit var estTell: TextView
    private lateinit var estExact: TextView
    private lateinit var estDetail: TextView
    private var estLetter: String? = null
    private lateinit var goalChips: LinearLayout
    private lateinit var goalText: TextView
    private lateinit var monthChips: LinearLayout
    private lateinit var monthHead: TextView
    private lateinit var monthTail: TextView
    private lateinit var riskBanner: TextView
    private var riskText = ""
    /** Cada 5 s revisa si un turno llegó a 12 min (si la burbuja está activa, avisa ella). */
    private val alertTick = object : Runnable {
        override fun run() {
            if (!BubbleService.running && Alerts.check(this@MainActivity)) render()
            else if (riskText != (Alerts.banner()?.first ?: "")) render()
            handler.postDelayed(this, 5_000)
        }
    }
    private lateinit var syncStatus: TextView
    private lateinit var syncHelp: TextView
    private lateinit var syncRow: LinearLayout
    private lateinit var syncBtns: LinearLayout
    private lateinit var officeIn: EditText
    private lateinit var disconnectBtn: Button
    private lateinit var levelPct: TextView
    private lateinit var levelInfo: TextView
    private lateinit var baseTotalIn: EditText
    private lateinit var basePctIn: EditText
    private lateinit var clearBaseBtn: Button
    private lateinit var waitTitle: TextView
    private lateinit var waitList: LinearLayout
    private lateinit var calledTitle: TextView
    private lateinit var calledList: LinearLayout
    private lateinit var undoBar: LinearLayout
    private lateinit var undoText: TextView

    private var editing = false
    private var pendingBubble = false
    private var shownUndo = 0
    private var spinnerLetters: List<String> = emptyList()
    private val hideUndo = Runnable { undoBar.visibility = View.GONE }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TurnStore.init(this)
        Theme.load(this)
        shownUndo = TurnStore.undoVersion
        window.statusBarColor = Col.HEAD
        window.setBackgroundDrawable(ColorDrawable(Col.BG))
        setContentView(build())
        render()
    }

    override fun onResume() {
        super.onResume()
        if (pendingBubble && Settings.canDrawOverlays(this)) {
            pendingBubble = false
            startBubble()
        }
        // Solo se redibuja mientras la pantalla está a la vista.
        TurnStore.addListener(listener)
        handler.post(tick)
        handler.postDelayed(alertTick, 5_000)
    }

    override fun onPause() {
        super.onPause()
        TurnStore.removeListener(listener)
        handler.removeCallbacks(tick)
        handler.removeCallbacks(alertTick)
    }

    override fun onDestroy() {
        TurnStore.removeListener(listener)
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // ---------------- Construcción de la pantalla ----------------

    private fun build(): View {
        root = FrameLayout(this).apply { setBackgroundColor(Col.BG) }
        scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false }
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(90))
        }
        scroll.addView(col)
        root.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))

        // Encabezado grande (al bajar se encoge: queda la barra fija de arriba)
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = if (Theme.xmas) ColorDrawable(Col.HEAD) else GradientDrawable().apply {
                setColor(Col.HEAD)
                val r = dp(26).toFloat()
                cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
            }
            setPadding(dp(18), dp(20), dp(18), dp(20))
        }
        val titleRow = row()
        titleRow.addView(label("Control de turnos", 28f, Color.WHITE, true), lp(0, WRAP, 1f))
        titleRow.addView(btn(if (Theme.dark) "☀" else "🌙", Color.argb(45, 255, 255, 255), Color.WHITE) {
            Theme.flipDark(this)
            recreate()
        }.apply { textSize = 18f; minWidth = dp(46); minimumWidth = dp(46) })
        head.addView(titleRow)
        if (Theme.xmas) head.addView(label("❄ Felices fiestas ❄", 14f, Color.parseColor("#FFE7A3"), true))
        val pctRow = row().apply { setPadding(0, dp(8), 0, 0) }
        headPct = label("– %", 40f, Color.WHITE, true)
        pctRow.addView(headPct)
        pctRow.addView(label("   nivel de servicio", 14f, Color.argb(225, 255, 255, 255)))
        head.addView(pctRow)
        stats = label("", 15f, Color.WHITE).apply { setPadding(0, dp(4), 0, dp(12)) }
        head.addView(stats)
        bubbleBtn = btn("Activar burbuja flotante", Color.WHITE, Col.RED) { toggleBubble() }
        head.addView(bubbleBtn, lp(MATCH, WRAP))
        head.addView(btn("Historial y gráficas", Col.RED, Color.WHITE) {
            startActivity(Intent(this, HistoryActivity::class.java))
        }.apply {
            background = if (Theme.xmas) rounded(Theme.GREEN, dp(10).toFloat(), dp(2), Theme.GOLD)
                         else rounded(Col.RED, dp(10).toFloat(), dp(2), Color.WHITE)
        }, lp(MATCH, WRAP).apply { topMargin = dp(8) })
        if (Theme.xmas) {
            // Nieve cayendo sobre el encabezado y una guirnalda de luces debajo
            val headWrap = FrameLayout(this)
            headWrap.addView(head, FrameLayout.LayoutParams(MATCH, WRAP))
            headWrap.addView(SnowView(this), FrameLayout.LayoutParams(MATCH, MATCH))
            col.addView(headWrap)
            col.addView(Garland(this).apply { setBackgroundColor(Col.HEAD) })
            headBlock = headWrap
        } else {
            col.addView(head)
            headBlock = head
        }

        // Barra fija de arriba: aparece al bajar, con el % y un botón para llamar
        miniBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(Col.HEAD)
            setPadding(dp(16), dp(8), dp(10), dp(8))
            elevation = dp(8).toFloat()
            visibility = View.INVISIBLE
        }
        miniPct = label("– %", 22f, Color.WHITE, true)
        miniInfo = label("", 13f, Color.argb(230, 255, 255, 255))
        miniBar.addView(miniPct)
        miniBar.addView(miniInfo, lp(0, WRAP, 1f).apply { marginStart = dp(12) })
        miniBar.addView(btn("Llamar", Color.WHITE, Col.RED) { callNextAnimated() }
            .apply { textSize = 14f; minHeight = dp(40); minimumHeight = dp(40) })
        scroll.setOnScrollChangeListener { _, _, y, _, _ -> updateMini(y) }
        root.setOnApplyWindowInsetsListener { _, ins ->
            @Suppress("DEPRECATION")
            val top = ins.systemWindowInsetTop
            miniBar.setPadding(dp(16), dp(8) + top, dp(10), dp(8))
            head.setPadding(dp(18), dp(20) + top, dp(18), dp(20))
            ins
        }

        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(16), dp(14), 0)
        }
        col.addView(body)

        // Generar turno
        val genHead = row()
        genHead.addView(label("Generar turno", 20f, Col.INK, true), lp(0, WRAP, 1f))
        genHead.addView(btn("Editar letras", Col.CARD, Col.INK) {
            editing = !editing
            render()
        }.also { it.tag = "editBtn" })
        body.addView(genHead)

        keys = GridLayout(this).apply { columnCount = 4 }
        body.addView(keys, lp(MATCH, WRAP).apply { topMargin = dp(10) })

        editRow = row().apply { setPadding(0, dp(10), 0, 0) }
        newLetter = EditText(this).apply {
            hint = "Letra nueva"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            imeOptions = EditorInfo.IME_ACTION_DONE
            setOnEditorActionListener { _, _, _ -> addLetter(); true }
        }.styled()
        editRow.addView(newLetter, lp(0, WRAP, 1f))
        editRow.addView(btn("Añadir", Col.INK, Color.WHITE) { addLetter() })
        body.addView(editRow)
        body.addView(label("Mantén presionada una letra para quitarla.", 13f, Col.MUTE).also { it.tag = "editHint" })

        // Calculadora de espera
        val estBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            soft()
            setPadding(dp(14), dp(12), dp(14), dp(14))
        }
        estBox.addView(label("Calcular espera para un cliente", 16f, Col.INK, true))
        estBox.addView(label("Elige la letra que le vas a dar.", 13f, Col.MUTE))
        val estScroll = android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        estChips = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(6), 0, dp(6)) }
        estScroll.addView(estChips)
        estBox.addView(estScroll)
        estTell = label("", 30f, Col.INK, true)
        estBox.addView(label("Dígale al cliente:", 13f, Col.MUTE))
        estBox.addView(estTell)
        estExact = label("", 15f, Col.INK, true).apply { setPadding(0, dp(6), 0, 0) }
        estBox.addView(estExact)
        estDetail = label("", 13f, Col.MUTE)
        estBox.addView(estDetail)
        body.addView(estBox, lp(MATCH, WRAP).apply { topMargin = dp(16) })

        // ¿En qué turno vamos?
        val seqBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            soft()
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        seqBox.addView(label("¿En qué turno vamos?", 16f, Col.INK, true))
        seqBox.addView(label("Pon el último que ya salió: si vamos en T11, el próximo será T12.", 13f, Col.MUTE))
        val seqRow = row().apply { setPadding(0, dp(6), 0, 0) }
        seqSpinner = Spinner(this).apply {
            setPopupBackgroundDrawable(ColorDrawable(Col.CARD))
            if (Theme.dark) backgroundTintList = ColorStateList.valueOf(Col.MUTE)
        }
        seqNum = EditText(this).apply {
            hint = "Ej. 11"
            inputType = InputType.TYPE_CLASS_NUMBER
        }.styled()
        seqRow.addView(seqSpinner, lp(dp(90), WRAP))
        seqRow.addView(seqNum, lp(0, WRAP, 1f))
        seqRow.addView(btn("Ajustar", Col.INK, Color.WHITE) { adjustSeq() })
        seqBox.addView(seqRow)
        body.addView(seqBox, lp(MATCH, WRAP).apply { topMargin = dp(16) })

        // Nivel de servicio
        val lvBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            soft()
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        lvBox.addView(label("Nivel de servicio", 16f, Col.INK, true))
        levelPct = label("– %", 34f, Col.MUTE, true)
        lvBox.addView(levelPct)
        levelInfo = label("", 13f, Col.INK)
        lvBox.addView(levelInfo)
        lvBox.addView(label("¿La jefe mandó el % actual, o llegaste tarde? Pon el % y la app sigue calculando desde ahí. El número de turnos es opcional: si no lo sabes, la app lo estima.", 13f, Col.MUTE)
            .apply { setPadding(0, dp(10), 0, 0) })
        val baseRow = row().apply { setPadding(0, dp(4), 0, 0) }
        basePctIn = EditText(this).apply {
            hint = "% actual (ej. 85,5)"
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
        }.styled()
        baseTotalIn = EditText(this).apply { hint = "Turnos (opcional)"; inputType = InputType.TYPE_CLASS_NUMBER }.styled()
        baseRow.addView(basePctIn, lp(0, WRAP, 1.2f))
        baseRow.addView(baseTotalIn, lp(0, WRAP, 1.2f))
        baseRow.addView(btn("Poner", Col.INK, Color.WHITE) { setBase() })
        lvBox.addView(baseRow)
        clearBaseBtn = btn("Quitar la base", Col.BG, Col.INK) { TurnStore.clearBase() }
        lvBox.addView(clearBaseBtn, lp(WRAP, WRAP).apply { topMargin = dp(6) })

        // Meta del día
        lvBox.addView(label("Meta del día", 15f, Col.INK, true).apply { setPadding(0, dp(14), 0, 0) })
        goalChips = row().apply { setPadding(0, dp(4), 0, dp(4)) }
        lvBox.addView(goalChips)
        goalText = label("", 14f, Col.INK, true)
        lvBox.addView(goalText)

        // Meta del mes
        lvBox.addView(label("Meta del mes", 15f, Col.INK, true).apply { setPadding(0, dp(16), 0, 0) })
        monthChips = row().apply { setPadding(0, dp(4), 0, dp(4)) }
        lvBox.addView(monthChips)
        monthHead = label("", 14f, Col.INK)
        lvBox.addView(monthHead)
        monthTail = label("", 14f, Col.INK, true)
        lvBox.addView(monthTail)
        body.addView(lvBox, lp(MATCH, WRAP).apply { topMargin = dp(16) })

        // Sincronizar tablets
        val syBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            soft()
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        syBox.addView(label("Sincronizar tablets", 16f, Col.INK, true))
        syncStatus = label("", 14f, Col.MUTE)
        syBox.addView(syncStatus)
        syncHelp = label("Pon el mismo código de oficina en todas las tablets. Si la oficina ya tiene datos, esta tablet los toma; si es nueva, sube los suyos.", 13f, Col.MUTE)
            .apply { setPadding(0, dp(6), 0, 0) }
        syBox.addView(syncHelp)
        syncRow = row().apply { setPadding(0, dp(4), 0, 0) }
        officeIn = EditText(this).apply {
            hint = "Código de oficina"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }.styled()
        syncRow.addView(officeIn, lp(0, WRAP, 1f))
        syncRow.addView(btn("Conectar", Col.INK, Color.WHITE) { connectOffice() })
        syBox.addView(syncRow)
        syncBtns = row().apply { setPadding(0, dp(6), 0, 0) }
        syncBtns.addView(btn("Crear código nuevo", Col.BG, Col.INK) {
            officeIn.setText(TurnStore.newOfficeCode())
        })
        syBox.addView(syncBtns)
        disconnectBtn = btn("Desconectar esta tablet", Col.BG, Col.INK) {
            dialog()
                .setTitle("¿Desconectar esta tablet?")
                .setMessage("Deja de compartir turnos con las otras tablets. Los datos quedan guardados aquí.")
                .setPositiveButton("Desconectar") { _, _ -> TurnStore.disconnect() }
                .setNegativeButton("Cancelar", null)
                .show()
        }
        syBox.addView(disconnectBtn, lp(WRAP, WRAP).apply { topMargin = dp(6) })
        body.addView(syBox, lp(MATCH, WRAP).apply { topMargin = dp(16) })

        // En espera
        val wHead = row().apply { setPadding(0, dp(22), 0, dp(8)) }
        waitTitle = label("En espera", 20f, Col.INK, true)
        wHead.addView(waitTitle, lp(0, WRAP, 1f))
        wHead.addView(btn("Llamar siguiente", Col.RED, Color.WHITE) { callNextAnimated() })
        body.addView(wHead)
        riskBanner = label("", 15f, Color.WHITE, true).apply {
            background = rounded(Col.RED, dp(14).toFloat())
            setPadding(dp(14), dp(10), dp(14), dp(10))
            visibility = View.GONE
        }
        body.addView(riskBanner, lp(MATCH, WRAP).apply { bottomMargin = dp(8) })
        waitList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(waitList)

        // Llamados
        val cHead = row().apply { setPadding(0, dp(22), 0, dp(8)) }
        calledTitle = label("Llamados", 20f, Col.INK, true)
        cHead.addView(calledTitle, lp(0, WRAP, 1f))
        cHead.addView(btn("Limpiar", Col.CARD, Col.INK) { TurnStore.clearCalled() })
        body.addView(cHead)
        calledList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(calledList)

        // Nuevo día
        body.addView(label("Cada día empieza solo desde cero a medianoche; los días anteriores quedan en el historial.", 13f, Col.MUTE)
            .apply { setPadding(0, dp(26), 0, 0) })
        body.addView(btn(if (Theme.xmas) "Quitar la decoración navideña" else "Poner la decoración navideña", Col.CARD, Col.INK) {
            Theme.toggle(this)
            recreate()
        }.apply { soft(14) }, lp(MATCH, WRAP).apply { topMargin = dp(10) })
        body.addView(btn("Apariencia: ${darkLabel()}", Col.CARD, Col.INK) {
            Theme.cycleDark(this)
            recreate()
        }.apply { soft(14) }, lp(MATCH, WRAP).apply { topMargin = dp(6) })
        soundBtn = btn(soundLabel(), Col.CARD, Col.INK) {
            val on = !Sound.on(this)
            Sound.set(this, on)
            soundBtn.text = soundLabel()
            if (on) Sound.play(this, false, force = true)
        }.apply { soft(14) }
        body.addView(soundBtn, lp(MATCH, WRAP).apply { topMargin = dp(6) })
        body.addView(btn("Borrar los turnos de hoy", Col.CARD, Col.INK) {
            dialog()
                .setTitle("¿Borrar los turnos de hoy?")
                .setMessage("Se borran los turnos de hoy y la numeración vuelve a empezar en 1. Los días anteriores no se tocan.")
                .setPositiveButton("Sí, reiniciar") { _, _ -> TurnStore.resetDay() }
                .setNegativeButton("Cancelar", null)
                .show()
        }, lp(MATCH, WRAP).apply { topMargin = dp(6) })

        // Barra de deshacer
        undoBar = row().apply {
            background = rounded(Col.BTN_STRONG, dp(14).toFloat())
            setPadding(dp(16), dp(4), dp(4), dp(4))
            visibility = View.GONE
            elevation = dp(8).toFloat()
        }
        undoText = label("", 15f, Color.WHITE)
        undoBar.addView(undoText, lp(0, WRAP, 1f))
        undoBar.addView(btn("Deshacer", Col.INK, Color.WHITE) {
            TurnStore.undo()
            undoBar.visibility = View.GONE
        })
        root.addView(miniBar, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))
        root.addView(undoBar, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM).apply {
            setMargins(dp(12), 0, dp(12), dp(14))
        })
        return root
    }

    private fun row() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    // ---------------- Pintar el estado ----------------

    private fun render() {
        val now = TurnStore.now()
        val waiting = TurnStore.waiting
        val called = TurnStore.calledList
        val avg = TurnStore.avgWaitMs()
        val late = TurnStore.lateCount(now)
        stats.text = "${waiting.size} en espera · ${called.size} llamados · promedio " +
            (avg?.let { dur(it) } ?: "–") + if (late > 0) " · $late pasan de 15 min" else ""

        miniInfo.text = "${waiting.size} en espera" + if (late > 0) " · $late vencidos" else " · ${called.size} llamados"

        bubbleBtn.text = if (BubbleService.running) "Quitar burbuja flotante" else "Activar burbuja flotante"

        // Teclas de letras
        keys.removeAllViews()
        for (l in TurnStore.letters) {
            val busy = l in TurnStore.pending
            val small = when {
                editing -> "mantén para quitar"
                busy -> "sacando turno…"
                else -> "${TurnStore.waitingCount(l)} esp · sigue $l${TurnStore.next(l)}"
            }
            val idx = TurnStore.letters.indexOf(l)
            val keyColor = if (Theme.xmas && idx % 2 == 1) Theme.GREEN else Col.BAD
            val b = btn(keyText(l, small), Col.CARD, keyColor) {
                if (!editing && l !in TurnStore.pending) {
                    Sound.play(this, false)
                    TurnStore.generate(l)
                }
            }.apply {
                if (busy) alpha = 0.55f
                when {
                    editing -> { background = rounded(Col.CARD, dp(16).toFloat(), dp(2), Col.RED); elevation = 0f }
                    Theme.xmas -> { background = rounded(Col.CARD, dp(16).toFloat(), dp(2), Theme.GOLD); elevation = dp(2).toFloat() }
                    else -> soft(16)
                }
                textSize = 12f
                setPadding(dp(4), dp(8), dp(4), dp(8))
                setOnLongClickListener {
                    this@MainActivity.dialog()
                        .setTitle("¿Quitar la letra $l?")
                        .setMessage("Los turnos que ya existen con esta letra no se borran.")
                        .setPositiveButton("Quitar") { _, _ -> TurnStore.removeLetter(l) }
                        .setNegativeButton("Cancelar", null)
                        .show()
                    true
                }
            }
            keys.addView(b, GridLayout.LayoutParams(
                GridLayout.spec(GridLayout.UNDEFINED, 1f),
                GridLayout.spec(GridLayout.UNDEFINED, 1f)
            ).apply {
                width = 0
                setMargins(dp(4), dp(4), dp(4), dp(4))
            })
        }
        if (TurnStore.letters.isEmpty()) {
            keys.addView(label("No hay letras. Toca “Editar letras” para añadir.", 14f, Col.MUTE))
        }
        editRow.visibility = if (editing) View.VISIBLE else View.GONE
        (window.decorView.findViewWithTag<View>("editHint"))?.visibility = if (editing) View.VISIBLE else View.GONE
        (window.decorView.findViewWithTag<Button>("editBtn"))?.text = if (editing) "Listo" else "Editar letras"

        // Calculadora de espera
        estChips.removeAllViews()
        if (estLetter != null && estLetter !in TurnStore.letters) estLetter = null
        for (opt in listOf<String?>(null) + TurnStore.letters) {
            val on = opt == estLetter
            estChips.addView(btn(opt ?: "Todas", if (on) Col.INK else Col.BG, if (on) Color.WHITE else Col.INK) {
                estLetter = opt; render()
            }.apply { textSize = 14f }, lp(WRAP, WRAP).apply { marginEnd = dp(6) })
        }
        val est = TurnStore.estimate(estLetter)
        estTell.text = "${est.tellLow} a ${est.tellHigh} minutos"
        val (ex, det) = estimateLines(est)
        estExact.text = ex
        estDetail.text = det + if (!est.enoughData) "\nCon pocos datos se usa 10 min de base." else ""

        // Selector de letra para "¿En qué turno vamos?"
        if (spinnerLetters != TurnStore.letters) {
            val cur = seqSpinner.selectedItem as? String
            spinnerLetters = TurnStore.letters.toList()
            seqSpinner.adapter = SpinAdapter(this, spinnerLetters)
            val i = spinnerLetters.indexOf(cur)
            if (i >= 0) seqSpinner.setSelection(i)
        }

        // Estado de sincronización
        val off = TurnStore.office
        when {
            !TurnStore.cloudAvailable -> {
                syncStatus.text = "Solo esta tablet: esta versión no trae la sincronización activada."
                syncStatus.setTextColor(Col.MUTE)
            }
            off == null -> {
                syncStatus.text = "Solo esta tablet (no está unida a una oficina)."
                syncStatus.setTextColor(Col.MUTE)
            }
            TurnStore.online -> {
                syncStatus.text = "● Sincronizada · oficina $off"
                syncStatus.setTextColor(Col.OK)
            }
            else -> {
                syncStatus.text = "● Sin internet · oficina $off\nSigue funcionando y se pone al día cuando vuelva la conexión."
                syncStatus.setTextColor(Col.WARN)
            }
        }
        val canJoin = TurnStore.cloudAvailable && off == null
        syncHelp.visibility = if (canJoin) View.VISIBLE else View.GONE
        syncRow.visibility = if (canJoin) View.VISIBLE else View.GONE
        syncBtns.visibility = if (canJoin) View.VISIBLE else View.GONE
        disconnectBtn.visibility = if (off != null) View.VISIBLE else View.GONE

        // Nivel de servicio
        val lv = TurnStore.level()
        levelPct.countPct(lv.pct)
        headPct.countPct(lv.pct)
        miniPct.countPct(lv.pct)
        levelPct.setTextColor(levelColor(lv.pct))
        val base = if (TurnStore.baseTotal > 0) {
            val bp = TurnStore.baseOk * 100.0 / TurnStore.baseTotal
            val desde = if (TurnStore.baseAt > 0) " desde las ${hm(TurnStore.baseAt)}" else ""
            val cuantos = if (TurnStore.baseEst) "~${TurnStore.baseTotal} turnos (estimado)" else "${TurnStore.baseTotal} turnos"
            "\nBase: ${pctText(bp)} sobre $cuantos$desde"
        } else ""
        levelInfo.text = "${lv.ok} de ${lv.total} turnos con 15 min o menos\n${levelDetail(lv)}$base"
        val goal = Goal.get(this)
        goalChips.removeAllViews()
        for (g in Goal.options) {
            val on = g == goal
            goalChips.addView(btn("$g %", if (on) Col.INK else Col.BG, if (on) Color.WHITE else Col.INK) {
                Goal.set(this, g); render()
            }.apply { textSize = 14f }, lp(WRAP, WRAP).apply { marginEnd = dp(6) })
        }
        goalText.text = Goal.text(lv, goal)
        val mGoal = MonthGoal.get(this)
        monthChips.removeAllViews()
        for (g in MonthGoal.options) {
            val on = g == mGoal
            monthChips.addView(btn("$g %", if (on) Col.INK else Col.BG, if (on) Color.WHITE else Col.INK) {
                MonthGoal.set(this, g); render()
            }.apply { textSize = 14f }, lp(WRAP, WRAP).apply { marginEnd = dp(6) })
        }
        val (mh, mt) = MonthGoal.text(TurnStore.day.substring(0, 7), mGoal)
        monthHead.text = mh
        monthTail.text = mt
        val mp = TurnStore.monthSum(TurnStore.day.substring(0, 7)).pct
        monthTail.setTextColor(if (mp != null && mp + 1e-9 >= mGoal) Col.OK else Col.BAD)
        goalText.setTextColor(if (lv.pct != null && lv.pct + 1e-9 >= goal) Col.OK else Col.BAD)

        // Confeti al cruzar la meta (una vez por día / por mes; no al abrir la app)
        val dayHit = lv.pct != null && lv.total >= 20 && lv.pct + 1e-9 >= goal
        if (hitDay == false && dayHit && once("confeti_dia", TurnStore.day)) celebrate("🎉 ¡Meta del día cumplida! ${pctText(lv.pct)}")
        hitDay = dayHit
        val ym = TurnStore.day.substring(0, 7)
        val monthHit = mp != null && TurnStore.monthSum(ym).total >= 200 && mp + 1e-9 >= mGoal
        if (hitMonth == false && monthHit && once("confeti_mes", ym)) celebrate("🏆 ¡Meta del mes cumplida! ${pctText(mp)}")
        hitMonth = monthHit

        // Aviso de turnos por pasar de 15 min
        val bn = Alerts.banner(now)
        riskText = bn?.first ?: ""
        riskBanner.visibility = if (bn == null) View.GONE else View.VISIBLE
        if (bn != null) {
            riskBanner.text = bn.first
            riskBanner.setTextColor(if (bn.second) Color.WHITE else Col.DARK_INK)
            riskBanner.background = rounded(if (bn.second) Col.RED else Col.WARN, dp(14).toFloat())
        }
        clearBaseBtn.visibility = if (TurnStore.baseTotal > 0) View.VISIBLE else View.GONE

        // Lista de espera
        waitTitle.text = "En espera (${waiting.size})"
        waitList.removeAllViews()
        if (waiting.isEmpty()) waitList.addView(empty("Sin turnos en espera. Toca una letra para generar uno."))
        val seenW = knownWait
        for (t in waiting) {
            val w = now - t.created
            val meta = "Generado ${hm(t.created)}\n" + (if (w > TurnStore.LIMIT_MS) "excedido · " else "esperando ") + dur(w)
            val c = card(t.code, meta, waitColor(w), w, true, t.id)
            waitList.addView(c)
            if (seenW != null && t.id !in seenW) c.enter(fromX = -dp(60).toFloat())
        }
        knownWait = waiting.map { it.id }.toSet()

        // Llamados
        calledTitle.text = if (called.size > 20) "Llamados (${called.size}, últimos 20)" else "Llamados (${called.size})"
        calledList.removeAllViews()
        if (called.isEmpty()) calledList.addView(empty("Aquí aparecen los turnos llamados con su hora."))
        val seenC = knownCalled
        for (t in called.take(20)) {
            val c = t.called ?: continue
            val meta = "Generado ${hm(t.created)} · Llamado ${hm(c)}\nesperó ${dur(c - t.created)}"
            val v = card(t.code, meta, Col.OK, null, false, t.id)
            calledList.addView(v)
            if (seenC != null && t.id !in seenC) v.enter(fromY = -dp(36).toFloat())
        }
        knownCalled = called.take(20).map { it.id }.toSet()

        // Aviso de deshacer
        if (TurnStore.undoVersion != shownUndo) {
            shownUndo = TurnStore.undoVersion
            TurnStore.undoLabel?.let {
                undoText.text = it
                undoBar.visibility = View.VISIBLE
                handler.removeCallbacks(hideUndo)
                handler.postDelayed(hideUndo, 6000)
            }
        }
    }

    private fun card(code: String, meta: String, accent: Int, waitMs: Long?, canCall: Boolean, id: String): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            soft()
            setPadding(dp(14), dp(10), dp(8), dp(12))
        }
        val r = row()
        r.addView(label(code, 24f, Col.INK, true), lp(dp(76), WRAP))
        r.addView(label(meta, 13f, accent), lp(0, WRAP, 1f))
        if (canCall) r.addView(btn("Llamar", Col.RED, Color.WHITE) {
            Sound.play(this, true)
            slideAndRun(box, id, true) { TurnStore.call(id) }
        })
        r.addView(btn("×", Col.CARD, Col.MUTE) { slideAndRun(box, id, false) { TurnStore.remove(id) } }.apply { textSize = 20f })
        box.addView(r)
        if (waitMs != null) box.addView(waitBar(waitMs), lp(MATCH, dp(6)).apply { topMargin = dp(8) })
        return box.also {
            it.layoutParams = lp(MATCH, WRAP).apply { bottomMargin = dp(8) }
        }
    }

    private fun empty(text: String) = label(text, 14f, Col.MUTE).apply {
        background = rounded(Col.BG, dp(16).toFloat(), dp(2), Col.LINE)
        setPadding(dp(16), dp(18), dp(16), dp(18))
        gravity = Gravity.CENTER
    }

    // ---------------- Animaciones y extras ----------------

    /** La barra fija de arriba va apareciendo mientras el encabezado grande se va del todo. */
    private fun updateMini(y: Int) {
        val h = if (miniBar.height > 0) miniBar.height else dp(56)
        val start = (headBlock.height - h * 1.5f).coerceAtLeast(dp(60).toFloat())
        val p = ((y - start) / dp(70)).coerceIn(0f, 1f)
        miniBar.translationY = -h * (1f - p)
        miniBar.visibility = if (p <= 0f) View.INVISIBLE else View.VISIBLE
    }

    /** El turno sale deslizándose y justo después se hace el cambio de verdad. */
    private fun slideAndRun(v: View, id: String, toRight: Boolean, action: () -> Unit) {
        if (!busyIds.add(id)) return
        if (!Theme.animationsOn(this)) {
            busyIds.remove(id)
            action()
            return
        }
        v.exit(toRight)
        handler.postDelayed({
            busyIds.remove(id)
            action()
        }, EXIT_MS)
    }

    /** "Llamar siguiente": la primera tarjeta sale hacia llamados y luego se llama. */
    private fun callNextAnimated() {
        val first = TurnStore.waiting.firstOrNull()
        if (first == null) {
            toast("No hay turnos en espera")
            return
        }
        Sound.play(this, true)
        val card = waitList.getChildAt(0)
        if (card != null) slideAndRun(card, first.id, true) { TurnStore.callNext() }
        else TurnStore.callNext()
    }

    private fun once(key: String, value: String): Boolean {
        val sp = getSharedPreferences("turnos", MODE_PRIVATE)
        if (sp.getString(key, "") == value) return false
        sp.edit().putString(key, value).apply()
        return true
    }

    private fun celebrate(msg: String) {
        toast(msg)
        if (Theme.animationsOn(this)) root.addView(ConfettiView(this), FrameLayout.LayoutParams(MATCH, MATCH))
    }

    private fun darkLabel() = when (Theme.darkMode(this)) {
        "on" -> "oscura"
        "off" -> "clara"
        else -> "automática (como el celular)"
    }

    private fun soundLabel() = "Sonido suave al sacar y llamar: " + if (Sound.on(this)) "sí" else "no"

    // ---------------- Acciones ----------------

    private fun addLetter() {
        TurnStore.addLetter(newLetter.text.toString())
        newLetter.setText("")
    }

    private fun adjustSeq() {
        val l = seqSpinner.selectedItem as? String
        val n = seqNum.text.toString().toIntOrNull()
        if (l == null || n == null || n < 0) {
            toast("Elige la letra y escribe el número del último turno")
            return
        }
        TurnStore.setSeq(l, n)
        seqNum.setText("")
        toast("Listo: vamos en $l$n. El próximo será $l${n + 1}")
    }

    private fun connectOffice() {
        val code = officeIn.text.toString()
        if (!TurnStore.connect(code)) {
            toast("El código debe tener al menos 8 letras o números")
            return
        }
        officeIn.setText("")
        toast("Tablet unida a la oficina ${TurnStore.office}")
    }

    private fun setBase() {
        val total = baseTotalIn.text.toString().trim().toIntOrNull()
        val pct = basePctIn.text.toString().trim().replace("%", "").replace(",", ".").toDoubleOrNull()
        val rawTotal = baseTotalIn.text.toString().trim()
        if (pct == null || pct < 0 || pct > 100) {
            toast("Escribe el % actual (entre 0 y 100)")
            return
        }
        if (rawTotal.isNotEmpty() && (total == null || total <= 0)) {
            toast("El número de turnos debe ser mayor que 0, o déjalo vacío")
            return
        }
        TurnStore.setBase(total, pct) { n, est ->
            toast(if (est) "Listo: ${pctText(pct)} sobre unos $n turnos (estimado)" else "Listo: ${pctText(pct)} sobre $n turnos")
        }
        baseTotalIn.setText("")
        basePctIn.setText("")
    }

    private fun toggleBubble() {
        if (BubbleService.running) {
            stopService(Intent(this, BubbleService::class.java))
            handler.postDelayed({ render() }, 300)
            return
        }
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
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

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
}
