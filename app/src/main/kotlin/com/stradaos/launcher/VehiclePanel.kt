package com.stradaos.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Panel del vehículo (OBD-II) que se despliega desde un lado sobre cualquier tema, sin tocar el inicio: ocupa ~75 %
 * del ancho y deja ver el tema difuminado detrás. Muestra solo lo importante: tres medidores (refrigerante, batería,
 * RPM), tres datos chicos, las alertas activas y los códigos de falla. Lo demás está en Ajustes → Tu vehículo.
 *
 * El difuminado funciona desde Android 4.1: al abrir se toma una foto del inicio en baja resolución y se difumina
 * una sola vez (unos milisegundos incluso en procesadores sencillos).
 */
class VehiclePanel(
    c: Context,
    scale: Float,
    boardW: Float,
    boardH: Float,
    private val left: Boolean,
    private val host: Host
) : FrameLayout(c), Obd.Listener {

    interface Host {
        /** Ajustes → Tu vehículo → Escáner OBD-II (sub = página: "obd", "obd_codes"…). */
        fun openSettings(sub: String?)

        /** Gráfico grande de un dato. */
        fun openChart(key: String)

        fun dialogs(): ObdDialogs

        /** Vista que se fotografía para el fondo difuminado (el inicio). */
        fun backdrop(): View?

        fun onClosed()
    }

    private val k = scale
    private val blur = ImageView(c)
    private val dim = View(c)
    private val sheet = LinearLayout(c)
    private val sheetW: Float
    private val status: TextView
    private val rings = ArrayList<Ring>()
    private val minis = LinearLayout(c)
    private val alertsBox = LinearLayout(c)
    private val codesBox = LinearLayout(c)
    private val milPill: TextView
    private var listKey = ""
    private var miniKey = ""
    private var opened = false
    private var shot: Bitmap? = null

    init {
        visibility = View.GONE
        isClickable = true

        blur.scaleType = ImageView.ScaleType.FIT_XY
        addView(blur, FrameLayout.LayoutParams(-1, -1))
        dim.setBackgroundColor(if (Theme.LIGHT) 0x66FFFFFF else 0x77000000)
        addView(dim, FrameLayout.LayoutParams(-1, -1))
        dim.setOnClickListener { close() }

        val narrow = boardW < boardH
        sheetW = (if (narrow) 0.92f else 0.75f) * boardW
        sheet.orientation = LinearLayout.VERTICAL
        sheet.setPadding(px(20f), px(16f), px(20f), px(16f))
        val bg = GradientDrawable()
        bg.setColor((Theme.CARD and 0x00FFFFFF) or (if (Theme.LIGHT) 0xF2000000.toInt() else 0xEB000000.toInt()))
        bg.cornerRadius = px(24f).toFloat()
        bg.setStroke(Math.max(1, px(1f)), if (Theme.LIGHT) 0x14000000 else 0x1FFFFFFF)
        sheet.background = bg
        sheet.isClickable = true   // los toques dentro del panel no lo cierran
        val slp = FrameLayout.LayoutParams(px(sheetW), -1)
        slp.gravity = if (left) Gravity.LEFT else Gravity.RIGHT
        slp.topMargin = px(14f)
        slp.bottomMargin = px(14f)
        if (left) slp.leftMargin = px(14f) else slp.rightMargin = px(14f)
        addView(sheet, slp)
        // deslizar el panel hacia su borde lo cierra
        sheet.setOnTouchListener(object : View.OnTouchListener {
            var x0 = 0f
            var drag = false

            override fun onTouch(v: View, e: MotionEvent): Boolean {
                if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                    x0 = e.rawX
                    drag = false
                } else if (e.actionMasked == MotionEvent.ACTION_MOVE) {
                    val dx = e.rawX - x0
                    if (Math.abs(dx) > px(24f)) drag = true
                    if (drag) sheet.translationX = if (left) Math.min(0f, dx) else Math.max(0f, dx)
                } else if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
                    if (drag && Math.abs(sheet.translationX) > px(90f)) close()
                    else sheet.animate().translationX(0f).setDuration(160).start()
                }
                return drag
            }
        })

        // ── encabezado ──
        val head = LinearLayout(c)
        head.gravity = Gravity.CENTER_VERTICAL
        val titles = LinearLayout(c)
        titles.orientation = LinearLayout.VERTICAL
        titles.addView(tv(I18n.t("Vehículo"), 22f, Theme.TEXT, true))
        status = tv("", 13f, Theme.MUTED, false)
        status.isSingleLine = true
        status.ellipsize = TextUtils.TruncateAt.END
        titles.addView(status)
        head.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        milPill = pill(I18n.t("Luz del motor"), ObdDialogs.DANGER, 0xFFFFFFFF.toInt())
        milPill.visibility = View.GONE
        head.addView(milPill, lp(-2, px(36f), px(8f), 0))
        val set = pill(I18n.t("Ajustes"), Theme.BTN, Theme.TEXT)
        set.setOnClickListener {
            closeNow()
            host.openSettings("obd")
        }
        head.addView(set, lp(-2, px(40f), px(8f), 0))
        val x = pill("✕", Theme.BTN, Theme.TEXT)
        x.setOnClickListener { close() }
        head.addView(x, lp(px(44f), px(40f), px(8f), 0))
        sheet.addView(head)

        // ── tres medidores ──
        val gauges = LinearLayout(c)
        for (i in BIG.indices) {
            val sensor = BIG[i]
            val cell = LinearLayout(c)
            cell.orientation = LinearLayout.VERTICAL
            cell.gravity = Gravity.CENTER_HORIZONTAL
            cell.setPadding(0, px(10f), 0, px(8f))
            cell.background = round(if (Theme.LIGHT) 0x0A000000 else 0x0FFFFFFF, 18f)
            val ring = Ring(c, sensor)
            rings.add(ring)
            cell.addView(ring, LinearLayout.LayoutParams(px(118f), px(118f)))
            val l = tv(I18n.t(sensor.label), 13f, Theme.SOFT, false)
            l.gravity = Gravity.CENTER
            cell.addView(l, LinearLayout.LayoutParams(-1, -2))
            cell.setOnClickListener {
                closeNow()
                host.openChart(sensor.key)
            }
            val cl = LinearLayout.LayoutParams(0, -2, 1f)
            if (i > 0) cl.leftMargin = px(12f)
            gauges.addView(cell, cl)
        }
        val gl = LinearLayout.LayoutParams(-1, -2)
        gl.topMargin = px(14f)
        sheet.addView(gauges, gl)

        // ── datos chicos (los que el auto entrega) ──
        val ml = LinearLayout.LayoutParams(-1, px(58f))
        ml.topMargin = px(10f)
        sheet.addView(minis, ml)

        // ── alertas y códigos ──
        val cols = LinearLayout(c)
        alertsBox.orientation = LinearLayout.VERTICAL
        codesBox.orientation = LinearLayout.VERTICAL
        cols.addView(alertsBox, LinearLayout.LayoutParams(0, -1, 1f))
        val cbl = LinearLayout.LayoutParams(0, -1, 1f)
        cbl.leftMargin = px(12f)
        cols.addView(codesBox, cbl)
        val colsLp = LinearLayout.LayoutParams(-1, 0, 1f)
        colsLp.topMargin = px(12f)
        sheet.addView(cols, colsLp)
    }

    fun isOpen(): Boolean = opened

    fun open() {
        if (opened) return
        opened = true
        val deferred = slowShot()
        blur.setImageDrawable(null)
        blur.alpha = 0f
        dim.alpha = 0f
        if (!deferred) timedShot()
        visibility = View.VISIBLE
        Obd.addListener(this)
        listKey = ""
        miniKey = ""
        onObd()
        val from = ((if (left) -1 else 1) * (px(sheetW) + px(30f))).toFloat()
        sheet.translationX = from
        val an = sheet.animate().translationX(0f).setDuration(240)
            .setInterpolator(DecelerateInterpolator(1.6f)).withLayer()
        if (deferred) an.withEndAction {
            post {
                if (!opened) return@post
                timedShot()
                blur.animate().alpha(1f).setDuration(200).start()
            }
        }
        else blur.animate().alpha(1f).setDuration(240).start()
        an.start()
        dim.animate().alpha(1f).setDuration(240).start()
    }

    private fun timedShot() {
        val t0 = android.os.SystemClock.uptimeMillis()
        takeShot()
        val ms = android.os.SystemClock.uptimeMillis() - t0
        shotMs = if (shotMs < 0) ms else (shotMs + ms) / 2
    }

    fun close() {
        if (!opened) return
        opened = false
        Obd.removeListener(this)
        val to = ((if (left) -1 else 1) * (px(sheetW) + px(30f))).toFloat()
        sheet.animate().translationX(to).setDuration(200).setInterpolator(DecelerateInterpolator()).withLayer().start()
        dim.animate().alpha(0f).setDuration(200).start()
        blur.animate().alpha(0f).setDuration(200).withEndAction { finishClose() }.start()
    }

    /** Sin animación (al ir a Ajustes o a un gráfico). */
    fun closeNow() {
        if (!opened) return
        opened = false
        Obd.removeListener(this)
        finishClose()
    }

    private fun finishClose() {
        visibility = View.GONE
        blur.setImageDrawable(null)
        val s = shot
        if (s != null) {
            s.recycle()
            shot = null
        }
        host.onClosed()
    }

    /** Foto del inicio en 1/6 de resolución y difuminada (tres pasadas de caja ≈ gaussiano). */
    private fun takeShot() {
        val b = host.backdrop() ?: return
        if (b.width <= 0) return
        try {
            val f = 6
            val w = Math.max(1, b.width / f)
            val h = Math.max(1, b.height / f)
            val bm = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val cv = Canvas(bm)
            cv.drawColor(Theme.BG)
            cv.scale(1f / f, 1f / f)
            // el panel ya está a la vista: se oculta solo mientras se dibuja el fondo (en el mismo instante, sin parpadeo)
            val vis = visibility
            if (b !== this) visibility = View.INVISIBLE
            try {
                b.draw(cv)
            } finally {
                visibility = vis
            }
            boxBlur(bm, 3)
            boxBlur(bm, 3)
            boxBlur(bm, 3)
            shot = bm
            blur.setImageBitmap(bm)
        } catch (_: Throwable) {
            blur.setImageDrawable(null)
            blur.setBackgroundColor(Theme.BG)
        }
    }

    // ───────────────────────── actualización ─────────────────────────

    override fun onObd() {
        if (!opened) return
        val on = Obd.running()
        val st = Obd.status
        val dev = ObdDialogs.deviceName(context)
        status.text = if (!on) I18n.t("Monitor apagado") + " · " + dev
        else if (st == Obd.LIVE) I18n.t("En vivo") + " · " + dev
        else if (Obd.statusMsg.isNotEmpty()) I18n.t(Obd.statusMsg) else I18n.t("Conectando…")
        status.setTextColor(if (st == Obd.LIVE && on) ObdDialogs.GOOD else if (st == Obd.ERROR) ObdDialogs.DANGER else Theme.MUTED)
        milPill.visibility = if (Obd.mil) View.VISIBLE else View.GONE
        for (r in rings) if (r.drawn != r.s.pushes || r.drawnLevel != r.s.level) r.invalidate()
        fillMinis()
        fillLists(on)
    }

    private fun fillMinis() {
        val show = ArrayList<Obd.Sensor>()
        val want = arrayOf(Obd.SPEED, Obd.LOAD, Obd.CONSUMPTION, Obd.FUEL, Obd.INTAKE, Obd.OILT)
        for (s in want) if (s.has() && show.size < 3) show.add(s)
        if (show.isEmpty()) {
            show.add(Obd.SPEED)
            show.add(Obd.LOAD)
            show.add(Obd.FUEL)
        }
        val key = StringBuilder()
        for (s in show) key.append(s.key).append(',')
        if (key.toString() != miniKey) {
            miniKey = key.toString()
            minis.removeAllViews()
            for (i in show.indices) {
                val s = show[i]
                val cell = LinearLayout(context)
                cell.orientation = LinearLayout.VERTICAL
                cell.gravity = Gravity.CENTER_VERTICAL
                cell.setPadding(px(14f), 0, px(10f), 0)
                cell.background = round(if (Theme.LIGHT) 0x0A000000 else 0x0FFFFFFF, 14f)
                val lbl = tv(I18n.t(s.label), 12f, Theme.MUTED, false)
                lbl.isSingleLine = true
                lbl.ellipsize = TextUtils.TruncateAt.END
                cell.addView(lbl)
                val v = tv("", 19f, Theme.TEXT, true)
                v.isSingleLine = true
                v.tag = s
                cell.addView(v)
                cell.setOnClickListener {
                    closeNow()
                    host.openChart(s.key)
                }
                val cl = LinearLayout.LayoutParams(0, -1, 1f)
                if (i > 0) cl.leftMargin = px(12f)
                minis.addView(cell, cl)
            }
        }
        for (i in 0 until minis.childCount) {
            val v = (minis.getChildAt(i) as LinearLayout).getChildAt(1) as TextView
            val s = v.tag as Obd.Sensor
            val t = if (s.has()) s.text() + " " + s.unit else "—"
            if (!t.contentEquals(v.text)) v.setText(t)
            v.setTextColor(if (s.level == Obd.CRIT) ObdDialogs.DANGER else if (s.level == Obd.WARN) ObdDialogs.AMBER else Theme.TEXT)
        }
    }

    private fun fillLists(on: Boolean) {
        val al: List<Obd.Alert> = Obd.alerts.toList()
        val codes = ArrayList<String>(Obd.dtcs)
        for (p in Obd.pending) if (!codes.contains(p)) codes.add(p)
        val key = StringBuilder(if (on) "on" else "off")
        for (a in al) key.append(a.key).append(a.level).append(a.title()).append(',')
        key.append('|').append(codes).append(Obd.lastDtcCheck > 0)
        if (key.toString() == listKey) return
        listKey = key.toString()

        alertsBox.removeAllViews()
        alertsBox.addView(section(I18n.t("Alertas"), if (al.size > 3) "obd_alerts" else null))
        if (al.isEmpty()) alertsBox.addView(okLine(I18n.t(if (on) "Todo normal por ahora" else "Sin monitor activo")))
        var i = 0
        while (i < al.size && i < 3) {
            val a = al[i]
            val c = item(if (a.level == Obd.CRIT) ObdDialogs.DANGER else ObdDialogs.AMBER)
            val t = tv(a.title(), 14f, Theme.TEXT, true)
            t.isSingleLine = true
            t.ellipsize = TextUtils.TruncateAt.END
            c.addView(t)
            val d = tv(a.advice(), 12f, Theme.SOFT, false)
            d.maxLines = 2
            d.ellipsize = TextUtils.TruncateAt.END
            c.addView(d)
            c.setOnClickListener { host.dialogs().showAlert(a) }
            alertsBox.addView(c, itemLp())
            i++
        }

        codesBox.removeAllViews()
        codesBox.addView(section(I18n.t("Códigos de falla"), "obd_codes"))
        if (codes.isEmpty()) codesBox.addView(okLine(I18n.t(if (on && Obd.lastDtcCheck > 0) "Sin códigos guardados" else "Se revisan al conectar")))
        i = 0
        while (i < codes.size && i < 3) {
            val code = codes[i]
            val e = DtcInfo.get(context, code)
            val pend = !Obd.dtcs.contains(code)
            val col = if (pend) Theme.MUTED else if (e.severity >= 3) ObdDialogs.DANGER else if (e.severity == 1) Theme.MUTED else ObdDialogs.AMBER
            val c = item(col)
            val top = LinearLayout(context)
            top.gravity = Gravity.CENTER_VERTICAL
            top.addView(tv(code, 15f, Theme.TEXT, true))
            val sev = tv(
                "  ·  " + I18n.t(if (pend) "Pendiente" else if (e.severity >= 3) "Grave" else if (e.severity == 1) "Leve" else "Revisar"),
                12f, col, true
            )
            top.addView(sev)
            c.addView(top)
            val what = e.es ?: e.en ?: DtcInfo.system(code)
            val d = tv(what, 12f, Theme.SOFT, false)
            d.maxLines = 2
            d.ellipsize = TextUtils.TruncateAt.END
            c.addView(d)
            c.setOnClickListener { host.dialogs().showCode(code) }
            codesBox.addView(c, itemLp())
            i++
        }
    }

    // ───────────────────────── piezas ─────────────────────────

    private fun section(title: String, more: String?): View {
        val r = LinearLayout(context)
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(px(2f), 0, 0, px(6f))
        val tt = tv(title.uppercase(I18n.loc), 11f, Theme.MUTED, true)
        tt.gravity = Gravity.LEFT or Gravity.CENTER_VERTICAL   // en árabe quedaba pegado a «Ver todo»
        r.addView(tt, LinearLayout.LayoutParams(0, -2, 1f))
        if (more != null) {
            val m = tv(I18n.t("Ver todo") + " ›", 12f, Theme.RED, true)
            m.setOnClickListener {
                closeNow()
                host.openSettings(more)
            }
            r.addView(m)
        }
        return r
    }

    private fun okLine(s: CharSequence?): View {
        val t = tv("✓  " + s, 13f, Theme.SOFT, false)
        t.setPadding(px(4f), px(4f), 0, 0)
        return t
    }

    private fun item(color: Int): LinearLayout {
        val c = LinearLayout(context)
        c.orientation = LinearLayout.VERTICAL
        c.setPadding(px(12f), px(8f), px(10f), px(8f))
        val g = GradientDrawable()
        g.setColor((color and 0x00FFFFFF) or (if (Theme.LIGHT) 0x14000000 else 0x1F000000))
        g.cornerRadius = px(12f).toFloat()
        g.setStroke(Math.max(1, px(1f)), (color and 0x00FFFFFF) or 0x66000000)
        c.background = g
        return c
    }

    private fun itemLp(): LinearLayout.LayoutParams {
        val l = LinearLayout.LayoutParams(-1, -2)
        l.bottomMargin = px(8f)
        return l
    }

    private fun px(v: Float): Int = Math.round(v * k)

    private fun tv(s: CharSequence?, size: Float, color: Int, bold: Boolean): TextView {
        val t = TextView(context)
        t.setText(s)
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * k * Theme.FONT)
        t.setTextColor(color)
        t.setIncludeFontPadding(false)
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
        return t
    }

    private fun pill(s: String, bg: Int, fg: Int): TextView {
        val t = tv(s, 14f, fg, true)
        t.isSingleLine = true              // en alemán «Motorkontrolle» se partía y quedaba cortado
        t.gravity = Gravity.CENTER
        t.setPadding(px(14f), 0, px(14f), 0)
        // ancho del texto medido más un margen: algunos equipos miden la negrita unos píxeles corta y la cortaban
        t.minWidth = Math.ceil(t.paint.measureText(s).toDouble()).toInt() + px(28f) + px(6f)
        t.background = round(bg, 12f)
        return t
    }

    private fun round(color: Int, r: Float): GradientDrawable {
        val d = GradientDrawable()
        d.setColor(color)
        d.cornerRadius = px(r).toFloat()
        return d
    }

    private fun lp(w: Int, h: Int, l: Int, t: Int): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(w, h)
        p.leftMargin = l
        p.topMargin = t
        return p
    }

    /** Medidor de arco (270°) con el valor al centro; el color sigue el nivel de la alerta. */
    private inner class Ring(c: Context, @JvmField val s: Obd.Sensor) : View(c) {
        @JvmField var drawn = -1L
        @JvmField var drawnLevel = -1
        private val track = Paint(Paint.ANTI_ALIAS_FLAG)
        private val arc = Paint(Paint.ANTI_ALIAS_FLAG)
        private val txt = Paint(Paint.ANTI_ALIAS_FLAG)
        private val box = RectF()

        init {
            track.style = Paint.Style.STROKE
            track.strokeCap = Paint.Cap.ROUND
            arc.style = Paint.Style.STROKE
            arc.strokeCap = Paint.Cap.ROUND
            txt.textAlign = Paint.Align.CENTER
        }

        override fun onDraw(c: Canvas) {
            drawn = s.pushes
            drawnLevel = s.level
            val w = width.toFloat()
            val h = height.toFloat()
            val sw = px(9f).toFloat()
            val d = Math.min(w, h) - sw
            box.set((w - d) / 2, (h - d) / 2, (w + d) / 2, (h + d) / 2)
            track.strokeWidth = sw
            track.color = if (Theme.LIGHT) 0x1A000000 else 0x24FFFFFF
            c.drawArc(box, 135f, 270f, false, track)
            val has = s.has() && Obd.running()
            if (has) {
                val f = Math.max(0f, Math.min(1f, (s.value - s.min) / (s.max - s.min)))
                arc.strokeWidth = sw
                // verde = normal, ámbar = aviso, rojo = alerta (no el color de acento: rojo por defecto, se leería como peligro)
                arc.color = if (s.level == Obd.CRIT) ObdDialogs.DANGER else if (s.level == Obd.WARN) ObdDialogs.AMBER else ObdDialogs.GOOD
                if (f > 0.004f) c.drawArc(box, 135f, 270 * f, false, arc)
            }
            txt.color = if (has) Theme.TEXT else Theme.MUTED
            txt.typeface = Typeface.DEFAULT_BOLD
            val v = if (has) s.text() else "—"
            txt.textSize = px(if (v.length > 4) 24f else 30f).toFloat() * Theme.FONT
            c.drawText(v, w / 2, h / 2 + px(8f), txt)
            txt.typeface = Typeface.DEFAULT
            txt.color = Theme.MUTED
            txt.textSize = px(12f).toFloat() * Theme.FONT
            c.drawText(s.unit, w / 2, h / 2 + px(28f), txt)
        }
    }

    /** Pestaña del borde: abre el panel con un toque o deslizando; un punto avisa si hay alertas. */
    class Handle(c: Context, scale: Float, private val left: Boolean, open: Runnable) : View(c), Obd.Listener {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val k = scale
        private var level = -1
        private val r = RectF()

        init {
            setOnTouchListener(object : View.OnTouchListener {
                var x0 = 0f
                var fired = false

                override fun onTouch(v: View, e: MotionEvent): Boolean {
                    if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                        x0 = e.rawX
                        fired = false
                        return true
                    }
                    if (e.actionMasked == MotionEvent.ACTION_MOVE && !fired) {
                        val dx = e.rawX - x0
                        if ((if (left) dx else -dx) > 20 * k) {
                            fired = true
                            open.run()
                        }
                        return true
                    }
                    if (e.actionMasked == MotionEvent.ACTION_UP && !fired) {
                        open.run()
                        return true
                    }
                    return true
                }
            })
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            Obd.addListener(this)
            onObd()
        }

        override fun onDetachedFromWindow() {
            Obd.removeListener(this)
            super.onDetachedFromWindow()
        }

        override fun onObd() {
            var lv = -1
            synchronized(Obd.alerts) { for (a in Obd.alerts) lv = Math.max(lv, a.level) }
            if (Obd.mil) lv = Math.max(lv, Obd.WARN)
            if (lv != level) {
                level = lv
                invalidate()
            }
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val bw = 7 * k
            val x = if (left) 3 * k else w - bw - 3 * k
            r.set(x, h * 0.18f, x + bw, h * 0.82f)
            p.color = if (Theme.LIGHT) 0x55000000 else 0x66FFFFFF
            c.drawRoundRect(r, bw / 2, bw / 2, p)
            if (level >= 0) {
                p.color = if (level == Obd.CRIT) ObdDialogs.DANGER else ObdDialogs.AMBER
                c.drawCircle(x + bw / 2, h * 0.18f - 7 * k, 5 * k, p)
            }
        }
    }

    companion object {
        @JvmField
        val BIG = arrayOf(Obd.COOLANT, Obd.VOLT, Obd.RPM)

        /**
         * Cuánto tarda en este equipo dibujar el inicio difuminado (ms, -1 = aún no se sabe). En los equipos rápidos
         * (celulares, pantallas nuevas) el difuminado se calcula antes y entra junto con el panel, en un solo movimiento.
         * En los lentos (Android 4, AC8227) el panel entra primero y el difuminado aparece cuando ya llegó, para que la
         * animación no se trabe.
         */
        private var shotMs = -1L

        private fun slowShot(): Boolean {
            if (Build.VERSION.SDK_INT < 21) return true    // Android 4: siempre en dos tiempos (así quedó fluido en el Picanto)
            return shotMs > 28                            // Android 5+: en un solo movimiento, salvo que el equipo resulte lento
        }

        @JvmStatic
        fun boxBlur(bm: Bitmap, r: Int) {
            val w = bm.width
            val h = bm.height
            val p = IntArray(w * h)
            val o = IntArray(w * h)
            bm.getPixels(p, 0, w, 0, 0, w, h)
            pass(p, o, w, h, r, true)
            pass(o, p, w, h, r, false)
            bm.setPixels(p, 0, w, 0, 0, w, h)
        }

        private fun pass(input: IntArray, out: IntArray, w: Int, h: Int, r: Int, horiz: Boolean) {
            val lines = if (horiz) h else w
            val len = if (horiz) w else h
            for (l in 0 until lines) {
                var ra = 0
                var ga = 0
                var ba = 0
                var n = 0
                for (i in -r..r) {
                    val j = Math.max(0, Math.min(len - 1, i))
                    val c = input[if (horiz) l * w + j else j * w + l]
                    ra += (c shr 16) and 255
                    ga += (c shr 8) and 255
                    ba += c and 255
                    n++
                }
                for (i in 0 until len) {
                    out[if (horiz) l * w + i else i * w + l] = -0x1000000 or ((ra / n) shl 16) or ((ga / n) shl 8) or (ba / n)
                    val add = Math.min(len - 1, i + r + 1)
                    val rem = Math.max(0, i - r)
                    val ca = input[if (horiz) l * w + add else add * w + l]
                    val cr = input[if (horiz) l * w + rem else rem * w + l]
                    ra += ((ca shr 16) and 255) - ((cr shr 16) and 255)
                    ga += ((ca shr 8) and 255) - ((cr shr 8) and 255)
                    ba += (ca and 255) - (cr and 255)
                }
            }
        }

        @JvmStatic
        fun match(): ViewGroup.LayoutParams = FrameLayout.LayoutParams(-1, -1)
    }
}
