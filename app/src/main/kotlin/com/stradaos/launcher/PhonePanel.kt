package com.stradaos.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Panel «Celular» (2.44): la pantalla del celular que manda StradaOS Link, encima de cualquier tema. Sale del lado
 * contrario al panel del vehículo (OBD) y toma la forma del celular: angosto y alto con el celular en vertical,
 * ancho con el celular en horizontal. «Ampliar» lo lleva a toda la pantalla. Sin celular conectado explica cómo
 * conectarlo (código QR de StradaOS Link y la dirección de esta pantalla).
 *
 * El video se dibuja en un TextureView, como el video del carrusel (VideoCard): así se ve igual en Android 4.1/4.2 (el
 * Picanto) que en los nuevos y se mueve con el panel. Las esquinas redondeadas se tapan con el color del panel.
 */
class PhonePanel(
    c: Context,
    private val k: Float,
    private val boardW: Float,
    private val boardH: Float,
    private val left: Boolean,
    private val host: Host
) : FrameLayout(c), TextureView.SurfaceTextureListener {

    interface Host {
        fun backdrop(): View?

        fun openSettings()

        fun qr(text: String, size: Int): Bitmap?

        fun onClosed()

        /** r4: el difuminado tapa toda la pantalla (true) o se va a destapar (false): el inicio deja de dibujarse detrás. */
        fun cover(covered: Boolean)

        /** 2.44 r2: tarjetas junto al video (clima, velocidad y accesos directos). */
        fun cardsOn(): Boolean

        fun weather(): Weather.Now?

        fun mph(): Boolean

        fun openWeather()

        /** Ícono de la app del acceso n (null = vacío o la app ya no está instalada). */
        fun slotIcon(slot: Int): android.graphics.drawable.Drawable?

        fun openSlot(slot: Int)

        fun pickSlot(slot: Int)

        fun slotMenu(slot: Int)

        /** StradaOS Prueba: muestra la demora del decodificador en el estado. */
        fun testBuild(): Boolean
    }

    companion object {
        const val SLOTS = 6

        /** Dónde se baja StradaOS Link: en la versión de Play, su ficha de Play (la página tiene Ko-fi); si no, la página. */
        @JvmField
        val DOWNLOAD_URL: String = if (Canal.PLAY) Updates.LINK_PLAY_URL else Updates.SITE_URL + "#link"

        private const val NAV_H = 34f
        private const val NAV_GAP = 8f

        private fun sheetColor(): Int = Theme.CARD or 0xFF000000.toInt()
    }

    private val narrow = boardW < boardH
    private val blur: ImageView
    private val dim: View
    private val sheet: FrameLayout
    private val col: LinearLayout
    private val title: TextView
    private val status: TextView
    private val expandBtn: Glyph
    private val body: FrameLayout
    private var videoBox: FrameLayout? = null
    private var surface: TextureView? = null
    private var out: Surface? = null
    private var waitTv: TextView? = null
    private var idleView: View? = null
    private var opened = false
    private var expanded = false
    private var animating = false
    private var shape = ""
    private var shot: Bitmap? = null
    private var fixedW = 0
    private var fixedH = 0
    // tarjetas (2.44 r2)
    private var gauge: Gauge? = null
    private var speedV = 0f
    private var speedOk = false
    private var wxCard: FrameLayout? = null
    private var appsCard: FrameLayout? = null
    private var wxW = 0f
    private var wxH = 0f
    private var appsW = 0f
    private var appsH = 0f
    // control táctil (2.45)
    private var navRow: LinearLayout? = null
    private var rotBtn: Glyph? = null
    private var rotLand = false
    private var hintTv: TextView? = null
    private var touchId = -1
    private var lastX = 0f
    private var lastY = 0f
    private var touchSent = false

    /**
     * 2.46: un toque no manda movimientos hasta que el dedo se aleja más que el margen de Android (touch slop) del
     * punto donde bajó. Las pantallas táctiles finas (la tablet Huawei: ~24 mensajes por toque) reportan temblores
     * del dedo; cada tanda de movimientos es un tramo más del gesto en el celular y el «arriba» llegaba tarde: Android
     * lo tomaba como pulsación larga. Así un toque llega como «abajo» + «arriba» en el mismo punto, como en el Picanto.
     */
    private var downX = 0f
    private var downY = 0f
    private var dragging = false
    private var slopPx = -1f

    /**
     * Con el dedo quieto se repite la posición cada 150 ms: el celular sabe que el dedo sigue abajo (pulsación larga)
     * y los tiempos del gesto siguen a los reales.
     */
    private val hold: Runnable = object : Runnable {
        override fun run() {
            val srv = LinkServer.get()
            if (touchId < 0 || srv == null) return
            srv.touch(Link.T_MOVE, lastX, lastY, fixedW, fixedH)
            postDelayed(this, 150L)
        }
    }

    private val hideHint: Runnable = Runnable {
        val t = hintTv
        if (t != null) t.animate().alpha(0f).setDuration(250).withEndAction(Runnable { t.visibility = View.GONE }).start()
    }

    init {
        visibility = View.GONE
        isClickable = true

        blur = ImageView(c)
        blur.scaleType = ImageView.ScaleType.FIT_XY
        addView(blur, LayoutParams(-1, -1))
        dim = View(c)
        dim.setBackgroundColor(if (Theme.LIGHT) 0x66FFFFFF else 0x77000000)
        addView(dim, LayoutParams(-1, -1))
        dim.setOnClickListener { close() }

        sheet = FrameLayout(c)
        sheet.isClickable = true
        addView(sheet, LayoutParams(px(300f), -1))
        sheet.setOnTouchListener(object : View.OnTouchListener {
            private var x0 = 0f
            private var drag = false

            override fun onTouch(v: View, e: MotionEvent): Boolean {
                if (expanded) return false
                if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                    // 2.45: deslizar para cerrar solo desde la barra de arriba (el video ahora recibe toques)
                    if (e.rawY > px(60f)) return false
                    x0 = e.rawX
                    drag = false
                } else if (e.actionMasked == MotionEvent.ACTION_MOVE) {
                    val dx = e.rawX - x0
                    if (Math.abs(dx) > px(24f)) drag = true
                    if (drag) sheet.translationX = if (this@PhonePanel.left) Math.min(0f, dx) else Math.max(0f, dx)
                } else if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
                    if (drag && Math.abs(sheet.translationX) > px(90f)) close()
                    else sheet.animate().translationX(0f).setDuration(160).start()
                }
                return drag
            }
        })

        col = LinearLayout(c)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(px(12f), px(12f), px(12f), px(12f))
        sheet.addView(col, LayoutParams(-1, -1))

        // ── encabezado: ícono, título y estado, ampliar y cerrar ──
        val head = LinearLayout(c)
        head.gravity = Gravity.CENTER_VERTICAL
        val icon = Glyph(c, Glyph.PHONE, Theme.RED)
        icon.background = round(if (Theme.LIGHT) 0x14000000 else (Theme.RED and 0x00FFFFFF) or 0x26000000, 12f)
        head.addView(icon, LinearLayout.LayoutParams(px(36f), px(36f)))
        val titles = LinearLayout(c)
        titles.orientation = LinearLayout.VERTICAL
        titles.setPadding(px(10f), 0, px(6f), 0)
        title = tv(I18n.t("Celular"), 16f, Theme.TEXT, true)
        title.setSingleLine(true)
        title.ellipsize = TextUtils.TruncateAt.END
        titles.addView(title)
        status = tv("", 12f, Theme.MUTED, false)
        status.setSingleLine(true)
        status.ellipsize = TextUtils.TruncateAt.END
        status.setPadding(0, px(3f), 0, 0)
        titles.addView(status)
        head.addView(titles, LinearLayout.LayoutParams(0, -2, 1f))
        expandBtn = Glyph(c, Glyph.EXPAND, Theme.TEXT)
        expandBtn.background = round(Theme.BTN, 12f)
        expandBtn.contentDescription = I18n.t("Ampliar")
        expandBtn.setOnClickListener { setExpanded(!expanded) }
        head.addView(expandBtn, lp(px(36f), px(36f), px(6f), 0))
        val x = Glyph(c, Glyph.CLOSE, Theme.TEXT)
        x.background = round(Theme.BTN, 12f)
        x.contentDescription = I18n.t("Cerrar")
        x.setOnClickListener { close() }
        head.addView(x, lp(px(36f), px(36f), px(6f), 0))
        col.addView(head, LinearLayout.LayoutParams(-1, px(40f)))

        body = FrameLayout(c)
        val bl = LinearLayout.LayoutParams(-1, 0, 1f)
        bl.topMargin = px(10f)
        col.addView(body, bl)
    }

    fun isOpen(): Boolean = opened

    /** Diagnóstico (StradaOS Prueba): esconde el difuminado y el oscurecido detrás del panel. */
    fun debugBackdrop(show: Boolean) {
        blur.visibility = if (show) View.VISIBLE else View.INVISIBLE
        dim.visibility = if (show) View.VISIBLE else View.INVISIBLE
    }

    fun isExpanded(): Boolean = expanded

    fun open() {
        if (opened) {
            refresh()
            return
        }
        opened = true
        animating = true
        blur.setImageDrawable(null)
        blur.alpha = 0f
        dim.alpha = 0f
        visibility = View.VISIBLE
        shape = ""
        refresh()
        val from = (if (left) -1 else 1) * (sheetWidth() + px(30f))
        sheet.translationX = from
        sheet.animate().translationX(0f).setDuration(240).setInterpolator(DecelerateInterpolator(1.6f)).withLayer()
            .withEndAction(Runnable {
                post(Runnable {
                    animating = false
                    if (!opened) return@Runnable
                    takeShot()                                   // como el panel del vehículo: el difuminado entra después
                    // r4: con el difuminado puesto, el inicio no se dibuja detrás (Picanto, Android 4.2: los bordes de las
                    // tarjetas del tema Cards se colaban encima del panel, como pasaba con los Ajustes)
                    blur.animate().alpha(1f).setDuration(200).withEndAction(Runnable {
                        if (opened && shot != null) host.cover(true)
                    }).start()
                    refresh()                                    // ahora sí se pone el video (la animación queda liviana)
                })
            }).start()
        dim.animate().alpha(1f).setDuration(240).start()
    }

    fun close() {
        if (!opened) return
        opened = false
        cancelTouch()
        host.cover(false)
        removeSurface()
        val to = (if (left) -1 else 1) * (sheetWidth() + px(30f))
        sheet.animate().translationX(to).setDuration(200).setInterpolator(DecelerateInterpolator()).withLayer().start()
        dim.animate().alpha(0f).setDuration(200).start()
        blur.animate().alpha(0f).setDuration(200).withEndAction(Runnable { finishClose() }).start()
    }

    fun closeNow() {
        if (!opened) return
        opened = false
        cancelTouch()
        host.cover(false)
        removeSurface()
        finishClose()
    }

    private fun finishClose() {
        visibility = View.GONE
        expanded = false
        blur.setImageDrawable(null)
        val s = shot
        if (s != null) {
            s.recycle()
            shot = null
        }
        host.onClosed()
    }

    fun setExpanded(e: Boolean) {
        if (expanded == e) return
        expanded = e
        refresh()
    }

    private fun sheetWidth(): Float {
        val lp = sheet.layoutParams as LayoutParams
        return if (lp.width > 0) lp.width.toFloat() else boardW * k
    }

    // ───────────────────────── estado ─────────────────────────

    /** Lee el estado del receptor y acomoda el panel (forma, textos, video). */
    fun refresh() {
        if (!opened) return
        // r4: se repite en cada actualización (cada ~2 s con el celular conectado) por si el inicio se volvió a mostrar
        // (al cerrar los Ajustes o al reconstruirse el tema mientras el panel estaba abierto)
        if (!animating && shot != null && blur.alpha >= 1f) host.cover(true)
        val srv = LinkServer.get()
        val conn = srv != null && srv.state == LinkServer.CONNECTED
        val vw = if (conn && srv != null) srv.videoW else 0
        val vh = if (conn && srv != null) srv.videoH else 0
        val nav = conn && srv != null && (srv.touchCapable || srv.rotateCapable)
        val sh = (if (conn && srv != null) "c" + srv.videoW + "x" + srv.videoH else "i") + expanded + Theme.LIGHT + host.cardsOn() + nav
        if (sh != shape) {
            shape = sh
            layoutFor(conn, vw, vh)
        }
        if (conn && srv != null) {
            title.setText(I18n.t("Celular"))
            var st = I18n.t("Conectado") + " · " + srv.device
            if (srv.rttMs >= 0) st += " · " + srv.rttMs + " ms"
            if (host.testBuild()) {
                val dm = srv.decoderDelayMs()
                val fp = srv.decoderFps()
                val cu = srv.catchUps()
                val q = srv.decoderPending()
                // r8: «llegan/pedidos fps» y «cola» (cuadros dentro del decodificador; lo normal es 1-3)
                st += " · dec " + (if (dm >= 0) "$dm ms" else "…") + (if (srv.decoderFixed()) "" else " (SPS orig.)") +
                        (if (fp >= 0) " · " + fp + "/" + srv.fpsTarget() + " fps" else "") + (if (q >= 0) " · cola " + q else "") +
                        (if (cu > 0) " · vac " + cu else "")
                // 2.45: control táctil (-1 = Link sin control, 0 sin activar, 1 listo, 2 no puede) y mensajes mandados
                if (srv.touchCapable) st += " · toque " + srv.control + "/" + srv.touchesSent
            }
            status.setText(st)
            status.setTextColor(ObdDialogs.GOOD)
            val pic = srv.hasPicture()
            waitTv?.visibility = if (pic) View.GONE else View.VISIBLE
            if (surface == null && !animating && vw > 0) addSurface(vw, vh)
            val nr = navRow
            if (nr != null) {
                val a = if (srv.canTouch()) 1f else 0.4f
                for (i in 0 until nr.childCount) {
                    val b = nr.getChildAt(i)
                    b.alpha = if (b === rotBtn) (if (srv.canRotate()) 1f else 0.4f) else a
                }
                val land = srv.landscape()
                val rb = rotBtn
                if (rb != null && land != rotLand) {
                    rotLand = land
                    rb.background = round(if (land) Theme.RED else (if (expanded) 0xFF2A2E37.toInt() else Theme.BTN), 12f)
                    rb.setColor(if (land) 0xFFFFFFFF.toInt() else (if (expanded) 0xFFF2F3F5.toInt() else Theme.TEXT))
                }
            }
        } else {
            removeSurface()
            title.setText(I18n.t("Pantalla del celular"))
            val err = srv?.error
            status.setText(if (err != null) I18n.t(err) else if (srv == null) I18n.t("Apagada en Ajustes → Conexión") else I18n.t("Buscando celulares en la red…"))
            status.setTextColor(if (err != null) ObdDialogs.DANGER else Theme.MUTED)
        }
        expandBtn.visibility = if (conn) View.VISIBLE else View.GONE
        expandBtn.setType(if (expanded) Glyph.SHRINK else Glyph.EXPAND)
    }

    private fun layoutFor(conn: Boolean, vw: Int, vh: Int) {
        val W = boardW
        val H = boardH
        val m = if (expanded) 0f else 14f
        val pad = 12f
        val head = 40f
        val gap = 10f
        var sw: Float
        var fitH = -1f
        body.removeAllViews()
        removeSurface()
        videoBox = null
        waitTv = null
        idleView = null
        gauge = null
        wxCard = null
        appsCard = null
        navRow = null
        hintTv = null
        rotBtn = null
        rotLand = false
        cancelTouch()
        if (!conn) {
            sw = if (narrow) W * 0.92f else Math.min(620f, W * 0.64f)
            val idle = buildIdle(sw - pad * 2)
            idleView = idle
            body.addView(idle, LayoutParams(-1, -1))
        } else {
            val bodyH = H - m * 2 - pad * 2 - head - gap
            // 2.45: con StradaOS Link 1.1+ va debajo del video la fila Atrás · Inicio · Recientes
            val srv0 = LinkServer.get()
            val nav = srv0 != null && (srv0.touchCapable || srv0.rotateCapable)
            val navH = if (nav) NAV_H + NAV_GAP else 0f
            val availH = bodyH - navH
            val a = if (vw > 0 && vh > 0) vw / vh.toFloat() else 9 / 19.5f
            // 2.44 r2: tarjetas al lado del video (celular en vertical) o debajo (en horizontal)
            val cards = !expanded && host.cardsOn()
            val colW = 196f
            val rowMin = 112f
            var side = false
            var bottom = false
            var bw: Float
            var bh: Float
            if (expanded) {
                sw = W
                bw = W - pad * 2
                bh = bw / a
                if (bh > availH) {
                    bh = availH
                    bw = bh * a
                }
            } else if (a < 1) {                                // celular en vertical: angosto y alto
                bh = availH
                bw = bh * a
                val maxW = W * (if (narrow) 0.92f else 0.6f) - pad * 2
                if (bw > maxW) {
                    bw = maxW
                    bh = bw / a
                }
                if (cards && !narrow) {
                    side = true
                    sw = bw + colW + gap + pad * 2
                } else {
                    if (cards && availH - rowMin - gap > 200) {
                        bottom = true
                        val maxH = availH - Math.max(rowMin, Math.min(150f, availH * 0.24f)) - gap
                        if (bh > maxH) {
                            bh = maxH
                            bw = bh * a
                        }
                    }
                    sw = Math.max(300f, bw + pad * 2)
                    if (bottom) sw = Math.max(sw, W * 0.92f)
                }
            } else {                                           // en horizontal: ancho
                sw = W * (if (narrow) 0.94f else 0.78f)
                bw = sw - pad * 2
                bh = bw / a
                val maxH = if (cards) availH - rowMin - gap else availH
                if (bh > maxH) {
                    bh = maxH
                    bw = bh * a
                }
                bottom = cards && availH - bh - gap >= rowMin
                // r3: sin tarjetas debajo, el panel toma solo el alto del video (antes quedaba un hueco vacío abajo)
                if (!bottom && !expanded) fitH = pad * 2 + head + gap + bh + navH
            }
            val vb = FrameLayout(context)
            vb.setBackgroundColor(0xFF000000.toInt())
            videoBox = vb
            val wt = tv(I18n.t("Conectando…"), 14f, 0xFFC5C8CE.toInt(), false)
            wt.gravity = Gravity.CENTER
            vb.addView(wt, LayoutParams(-1, -1))
            waitTv = wt
            // esquinas redondeadas: se tapan con el color del panel (encima del video)
            vb.addView(Corners(context, if (expanded) 0xFF000000.toInt() else sheetColor(), px(16f).toFloat()), LayoutParams(-1, -1))
            val ht = tv("", 12f, 0xFFFFFFFF.toInt(), false)
            ht.setSingleLine(false)
            ht.gravity = Gravity.CENTER
            ht.setPadding(px(12f), px(8f), px(12f), px(8f))
            ht.background = round(0xD9000000.toInt(), 12f)
            ht.visibility = View.GONE
            hintTv = ht
            val hl = LayoutParams(-2, -2)
            hl.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            hl.leftMargin = px(10f)
            hl.rightMargin = px(10f)
            hl.bottomMargin = px(10f)
            vb.addView(ht, hl)
            vb.setOnTouchListener { v, e -> videoTouch(v, e) }
            // con el panel ampliado, el video y la fila de botones quedan centrados juntos
            val top = if (expanded) Math.max(0f, (bodyH - bh - navH) / 2) else 0f
            val vl = LayoutParams(px(bw), px(bh))
            if (side) vl.gravity = Gravity.TOP or (if (left) Gravity.LEFT else Gravity.RIGHT)   // las tarjetas hacia el centro
            else vl.gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
            vl.topMargin = px(top)
            body.addView(vb, vl)
            if (nav && srv0 != null) {
                val nw = Math.max(bw, 180f)
                val nr = buildNav(nw, srv0.touchCapable, srv0.rotateCapable)
                navRow = nr
                val nl = LayoutParams(px(nw), px(NAV_H))
                nl.gravity = Gravity.TOP or (if (side) (if (left) Gravity.LEFT else Gravity.RIGHT) else Gravity.CENTER_HORIZONTAL)
                nl.topMargin = px(top + bh + NAV_GAP)
                body.addView(nr, nl)
            }
            if (side) {
                val cview = buildCards(true, colW, bh + navH)
                val cl = LayoutParams(px(colW), px(bh + navH))
                cl.gravity = Gravity.TOP or (if (left) Gravity.RIGHT else Gravity.LEFT)
                body.addView(cview, cl)
            } else if (bottom) {
                val rw = sw - pad * 2
                val rh = availH - bh - gap
                val row = buildCards(false, rw, rh)
                val rl = LayoutParams(px(rw), px(rh))
                rl.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                body.addView(row, rl)
            }
        }
        val sl = sheet.layoutParams as LayoutParams
        sl.width = if (expanded) -1 else px(sw)
        sl.height = if (fitH > 0) px(fitH) else -1
        sl.gravity = (if (left) Gravity.LEFT else Gravity.RIGHT) or (if (fitH > 0) Gravity.CENTER_VERTICAL else 0)
        sl.topMargin = px(m)
        sl.bottomMargin = px(m)
        sl.leftMargin = if (left) px(m) else 0
        sl.rightMargin = if (left) 0 else px(m)
        sheet.layoutParams = sl
        val bg = GradientDrawable()
        bg.setColor(if (expanded) 0xFF000000.toInt() else sheetColor())
        bg.cornerRadius = if (expanded) 0f else px(24f).toFloat()
        if (!expanded) bg.setStroke(Math.max(1, px(1f)), if (Theme.LIGHT) 0x14000000 else 0x1FFFFFFF)
        sheet.background = bg
        title.setTextColor(if (expanded) 0xFFF2F3F5.toInt() else Theme.TEXT)
    }

    private fun addSurface(vw: Int, vh: Int) {
        val vb = videoBox ?: return
        val t = TextureView(context)
        fixedW = vw
        fixedH = vh
        surface = t
        t.surfaceTextureListener = this
        vb.addView(t, 0, LayoutParams(-1, -1))
    }

    private fun removeSurface() {
        cancelTouch()
        val t = surface ?: return
        surface = null
        val srv = LinkServer.get()
        if (srv != null) srv.setSurface(null, 0, 0)
        t.surfaceTextureListener = null
        val par = t.parent
        if (par != null) (par as FrameLayout).removeView(t)
        val o = out
        if (o != null) {
            o.release()
            out = null
        }
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
        val s = surface
        if (s == null || st !== s.surfaceTexture) return
        st.setDefaultBufferSize(fixedW, fixedH)          // el decodificador escribe del tamaño del video; el TextureView escala
        val o = out
        if (o != null) o.release()
        out = Surface(st)
        val srv = LinkServer.get()
        if (srv != null) srv.setSurface(out, fixedW, fixedH)
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {}

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        val srv = LinkServer.get()
        if (srv != null) srv.setSurface(null, 0, 0)
        val o = out
        if (o != null) {
            o.release()
            out = null
        }
        return true
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {}

    // ───────────────────────── control táctil (2.45) ─────────────────────────

    /**
     * Toques sobre el video: se mandan al celular como fracción del cuadro de video (el video llena el recuadro, así
     * que no hay barras negras que quitar). Un solo dedo: el primero que toca. Si el celular aún no permite tocar,
     * se explica por qué en un aviso sobre el video.
     */
    private fun videoTouch(v: View, e: MotionEvent): Boolean {
        val srv = LinkServer.get()
        val act = e.actionMasked
        if (act == MotionEvent.ACTION_DOWN) {
            if (srv == null || srv.state != LinkServer.CONNECTED) return false
            if (!srv.canTouch()) {
                showHint(touchHint(srv))
                return true
            }
            // girando el celular: el video viejo y el recuadro nuevo no coinciden todavía
            if (!srv.hasPicture() || fixedW != srv.videoW || fixedH != srv.videoH || v.width <= 0) return true
            touchId = e.getPointerId(0)
            downX = e.getX(0)
            downY = e.getY(0)
            dragging = false
            send(srv, v, Link.T_DOWN, downX, downY)
            touchSent = true
            removeCallbacks(hold)
            postDelayed(hold, 150)
            return true
        }
        if (touchId < 0 || srv == null) return true
        val i = e.findPointerIndex(touchId)
        when (act) {
            MotionEvent.ACTION_MOVE -> {
                if (i < 0) return true
                if (!dragging) {
                    val dx = e.getX(i) - downX
                    val dy = e.getY(i) - downY
                    if (dx * dx + dy * dy < slop() * slop()) return true   // temblor del dedo: sigue siendo un toque
                    dragging = true
                }
                send(srv, v, Link.T_MOVE, e.getX(i), e.getY(i))
            }

            MotionEvent.ACTION_POINTER_UP -> {
                if (e.getPointerId(e.actionIndex) != touchId) return true
                // se levantó el dedo que se seguía
                endTouchUp(srv, v, e, i)
            }

            MotionEvent.ACTION_UP -> endTouchUp(srv, v, e, i)

            MotionEvent.ACTION_CANCEL -> cancelTouch()
        }
        return true
    }

    private fun endTouchUp(srv: LinkServer, v: View, e: MotionEvent, i: Int) {
        if (!dragging) send(srv, v, Link.T_UP, downX, downY)   // un toque: se suelta donde bajó
        else send(srv, v, Link.T_UP, if (i >= 0) e.getX(i) else lastX * v.width, if (i >= 0) e.getY(i) else lastY * v.height)
        endTouch()
    }

    private fun slop(): Float {
        if (slopPx < 0) slopPx = android.view.ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        return slopPx
    }

    private fun send(srv: LinkServer, v: View, action: Int, x: Float, y: Float) {
        lastX = Math.max(0f, Math.min(1f, x / v.width))
        lastY = Math.max(0f, Math.min(1f, y / v.height))
        srv.touch(action, lastX, lastY, fixedW, fixedH)
        if (action == Link.T_MOVE) {
            removeCallbacks(hold)
            postDelayed(hold, 150)
        }
    }

    private fun endTouch() {
        touchId = -1
        touchSent = false
        removeCallbacks(hold)
    }

    /** El panel se cerró o cambió de forma con el dedo abajo: el gesto se termina en el celular. */
    private fun cancelTouch() {
        if (touchId >= 0 && touchSent) {
            val srv = LinkServer.get()
            if (srv != null) srv.touch(Link.T_CANCEL, lastX, lastY, fixedW, fixedH)
        }
        endTouch()
    }

    private fun touchHint(srv: LinkServer): String {
        if (!srv.touchCapable) return I18n.t("Actualiza StradaOS Link para tocar el celular desde aquí")
        if (srv.control == Link.CTRL_NO) return I18n.t("Tu celular necesita Android 7 o más nuevo para tocarlo desde aquí")
        return I18n.t("Para tocar el celular desde aquí, activa el control táctil en StradaOS Link")
    }

    private fun showHint(text: String) {
        val t = hintTv ?: return
        t.setText(text)
        t.visibility = View.VISIBLE
        t.alpha = 1f
        t.animate().cancel()
        removeCallbacks(hideHint)
        postDelayed(hideHint, 3500)
    }

    /** Fila de botones del celular: Atrás · Inicio · Recientes (con el control táctil) y Girar (r2). */
    private fun buildNav(w: Float, keysOn: Boolean, rotOn: Boolean): LinearLayout {
        val c = context
        val row = LinearLayout(c)
        row.gravity = Gravity.CENTER
        val n = (if (keysOn) 3 else 0) + (if (rotOn) 1 else 0)
        var gap = 10f
        val bw = Math.max(38f, Math.min(56f, (w - gap * (n - 1)) / n))
        if (bw * n + gap * (n - 1) > w) gap = 6f
        val col = if (expanded) 0xFFF2F3F5.toInt() else Theme.TEXT
        val types = intArrayOf(Glyph.BACK, Glyph.HOME, Glyph.RECENTS)
        val keys = intArrayOf(Link.K_BACK, Link.K_HOME, Link.K_RECENTS)
        val names = arrayOf("Atrás", "Inicio", "Recientes")
        var i = 0
        while (keysOn && i < 3) {
            val key = keys[i]
            val g = Glyph(c, types[i], col)
            g.background = round(if (expanded) 0xFF2A2E37.toInt() else Theme.BTN, 12f)
            g.contentDescription = I18n.t(names[i])
            g.setOnClickListener { navKey(key) }
            val l = LinearLayout.LayoutParams(px(bw), px(NAV_H))
            if (row.childCount > 0) l.leftMargin = px(gap)
            row.addView(g, l)
            i++
        }
        if (rotOn) {
            val rb = Glyph(c, Glyph.ROTATE, col)
            rb.background = round(if (expanded) 0xFF2A2E37.toInt() else Theme.BTN, 12f)
            rb.contentDescription = I18n.t("Girar el celular")
            rb.setOnClickListener { rotateTap() }
            rotBtn = rb
            val l = LinearLayout.LayoutParams(px(bw), px(NAV_H))
            if (row.childCount > 0) l.leftMargin = px(gap)
            row.addView(rb, l)
        }
        return row
    }

    /** r2: pone el celular en horizontal (se ve más grande) o lo deja como estaba. */
    private fun rotateTap() {
        val srv = LinkServer.get()
        if (srv == null || srv.state != LinkServer.CONNECTED) return
        if (!srv.canRotate()) {
            showHint(I18n.t("Para girar el celular desde aquí, permite «Mostrar sobre otras apps» en StradaOS Link"))
            return
        }
        val land = !srv.landscape()
        srv.rotate(land)
        showHint(I18n.t(if (land) "Celular en horizontal: las apps que solo funcionan en vertical pueden verse raras" else "Celular como estaba"))
    }

    private fun navKey(key: Int) {
        val srv = LinkServer.get()
        if (srv == null || srv.state != LinkServer.CONNECTED) return
        if (!srv.canTouch()) {
            showHint(touchHint(srv))
            return
        }
        srv.key(key)
    }

    /** Pruebas: un toque (o arrastre) de verdad sobre el video, en fracciones del recuadro (pasa por videoTouch). */
    fun debugTouch(x1: Float, y1: Float, x2: Float, y2: Float) {
        val v = videoBox ?: return
        if (v.width <= 0) return
        val w = v.width.toFloat()
        val h = v.height.toFloat()
        val t0 = SystemClock.uptimeMillis()
        val ax = x1 * w
        val ay = y1 * h
        val bx = x2 * w
        val by = y2 * h
        val d = MotionEvent.obtain(t0, t0, MotionEvent.ACTION_DOWN, ax, ay, 0)
        v.dispatchTouchEvent(d)
        d.recycle()
        val steps = if (ax == bx && ay == by) 0 else 8
        for (i in 1..steps + 1) {
            val step = i
            postDelayed(Runnable {
                val t = SystemClock.uptimeMillis()
                val f = if (steps == 0) 1f else Math.min(1f, step / steps.toFloat())
                val up = step == steps + 1
                val m = MotionEvent.obtain(
                    t0, t, if (up) MotionEvent.ACTION_UP else MotionEvent.ACTION_MOVE,
                    ax + (bx - ax) * f, ay + (by - ay) * f, 0
                )
                v.dispatchTouchEvent(m)
                m.recycle()
            }, if (steps == 0) 80L else 30L * step)
        }
    }

    /** Pruebas: toca el botón n de la fila (0 Atrás, 1 Inicio, 2 Recientes, 3 Girar). */
    fun debugNav(n: Int) {
        val nr = navRow
        if (nr != null && n >= 0 && n < nr.childCount) nr.getChildAt(n).performClick()
    }

    // ───────────────────────── tarjetas: clima, velocidad y accesos (2.44 r2) ─────────────────────────

    /** column = al lado del video (de arriba abajo: clima, velocidad, accesos); si no, en fila debajo del video. */
    private fun buildCards(column: Boolean, w: Float, h: Float): View {
        val c = context
        val box = FrameLayout(c)
        val g = 10f
        val wxx: Float
        val wxy: Float
        val spx: Float
        val spy: Float
        var spw: Float
        var sph: Float
        val apx: Float
        val apy: Float
        if (column) {
            appsW = w
            val tile = (w - 20 - 12) / 3f
            appsH = tile * 2 + 6 + 20
            wxW = w
            wxH = if (h >= 420) Math.min(168f, Math.max(128f, h * 0.31f)) else 0f
            spw = w
            sph = h - appsH - wxH - g * (if (wxH > 0) 2 else 1)
            if (sph < 110) {
                wxH = 0f
                sph = h - appsH - g
            }
            wxx = 0f
            wxy = 0f
            spx = 0f
            spy = if (wxH > 0) wxH + g else 0f
            apx = 0f
            apy = h - appsH
        } else {
            appsH = h
            val tile = Math.min(64f, (h - 20 - 6) / 2f)
            appsW = tile * 3 + 12 + 20
            sph = h
            spw = Math.min(h * 1.25f, w * 0.28f)
            wxW = w - appsW - spw - g * 2
            wxH = h
            if (wxW < 150) {
                wxW = 0f
                spw = w - appsW - g
            }
            wxx = 0f
            wxy = 0f
            spx = if (wxW > 0) wxW + g else 0f
            spy = 0f
            apx = w - appsW
            apy = 0f
        }
        if (wxW > 0 && wxH > 0) {
            val wc = card(c)
            wc.setOnClickListener { host.openWeather() }
            wxCard = wc
            box.addView(wc, at(wxx, wxy, wxW, wxH))
            fillWeather()
        }
        val sp = card(c)
        val gaugeView = Gauge(c, k)
        gaugeView.setColors(Theme.RED, Theme.TEXT, Theme.SOFT)
        gaugeView.setUnit(host.mph())
        gaugeView.setNumber(true)                           // «Mixto»: aguja y el número en el centro
        gauge = gaugeView
        val gs = Math.min(spw, sph) - 12
        val gl = LayoutParams(px(gs), px(gs))
        gl.gravity = Gravity.CENTER
        sp.addView(gaugeView, gl)
        gaugeView.setSpeed(speedV, speedOk)
        box.addView(sp, at(spx, spy, spw, sph))
        val ac = card(c)
        appsCard = ac
        box.addView(ac, at(apx, apy, appsW, appsH))
        fillApps()
        return box
    }

    private fun card(c: Context): FrameLayout {
        val f = FrameLayout(c)
        f.background = round(if (Theme.LIGHT) 0x10000000 else 0x0FFFFFFF, 16f)     // r3: más visible en el tema claro
        return f
    }

    private fun at(x: Float, y: Float, w: Float, h: Float): LayoutParams {
        val l = LayoutParams(px(w), px(h))
        l.gravity = Gravity.LEFT or Gravity.TOP
        l.leftMargin = px(x)
        l.topMargin = px(y)
        return l
    }

    /** Velocidad para el velocímetro de la tarjeta (ya convertida a km/h o mph). */
    fun setSpeed(v: Float, ok: Boolean) {
        speedV = v
        speedOk = ok
        gauge?.setSpeed(v, ok)
    }

    /** El clima o los accesos cambiaron. */
    fun refreshCards() {
        gauge?.setUnit(host.mph())
        fillWeather()
        fillApps()
    }

    private fun fillWeather() {
        val wx = wxCard ?: return
        wx.removeAllViews()
        val c = context
        val n = host.weather()
        val w = wxW
        val h = wxH
        val p = 12f
        val wide = w >= h * 2.1f
        val lw = if (wide) w * 0.5f else w
        val isz = Math.min(40f, h * 0.27f)
        val ts = Math.min(36f, Math.max(24f, h * 0.24f))
        val ic = Faro.Icon(c, if (n != null) Faro.weatherIcon(n.code, n.day) else Faro.I_CLOUD, Theme.TEXT)
        ic.setStroke(1.4f)
        wx.addView(ic, at(p, p, isz, isz))
        val t = tv(if (n != null) I18n.integer(Math.round(n.temp)) + "°" + (n.unit ?: "") else "--°", ts, Theme.TEXT, false)
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, ts * k)
        t.typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        t.gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
        t.setSingleLine(true)
        wx.addView(t, at(p + isz + 4, p - 2, lw - p * 2 - isz - 4, Math.max(isz, ts * 1.15f)))
        var y = p + Math.max(isz, ts * 1.15f) + 4
        val d = tv(if (n != null) I18n.t(Weather.describe(n.code)) else I18n.t("Cargando…"), 12f, Theme.MUTED, false)
        d.setSingleLine(true)
        d.ellipsize = TextUtils.TruncateAt.END
        wx.addView(d, at(p, y, lw - p * 2, 16f))
        y += 20
        if (n == null) return
        var extra = ""
        if (!n.wind.isNaN()) extra = I18n.t("Viento " + I18n.integer(Math.round(n.wind)) + " " + n.windUnit)
        if (n.humidity >= 0) extra += (if (extra.length > 0) " · " else "") + I18n.t("Humedad " + I18n.integer(n.humidity.toLong()) + "%")
        if (extra.length > 0 && y + 16 <= h - p + 2) {
            val e = tv(extra, 11f, Theme.SOFT, false)
            e.setSingleLine(true)
            e.ellipsize = TextUtils.TruncateAt.END
            wx.addView(e, at(p, if (wide) h - p - 14 else y, lw - p * 2, 15f))
            if (!wide) y += 19
        }
        // próximos días: a la derecha si la tarjeta es ancha; si no, debajo mientras quepan
        val dx = if (wide) lw + 4 else p
        val dw = if (wide) w - lw - 4 - p else w - p * 2
        val dy = if (wide) p else y + 2
        var rows = ((h - p - dy) / 19).toInt()
        rows = Math.max(0, Math.min(if (wide) 4 else 3, rows))
        val inFormat = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
        val todayIso = inFormat.format(java.util.Date())
        var i = 0
        var shown = 0
        while (i < n.days.size && shown < rows) {
            val dd = n.days[i]
            i++
            val date = dd.date
            if (date == null || date.compareTo(todayIso) <= 0) continue
            var name: String
            try {
                name = I18n.sdf("EEE").format(inFormat.parse(date))
                name = name.substring(0, 1).uppercase(I18n.loc) + name.substring(1)
            } catch (e: Throwable) {
                name = date
            }
            val r = LinearLayout(c)
            r.gravity = Gravity.CENTER_VERTICAL
            r.addView(tv(name, 12f, Theme.MUTED, false), LinearLayout.LayoutParams(0, -2, 1f))
            r.addView(tv(I18n.integer(Math.round(dd.hi)) + "°", 12f, Theme.TEXT, true))
            val lo = tv(I18n.integer(Math.round(dd.lo)) + "°", 12f, Theme.MUTED, false)
            lo.gravity = Gravity.RIGHT
            lo.minWidth = px(32f)
            r.addView(lo)
            wx.addView(r, at(dx, dy + shown * 19, dw, 18f))
            shown++
        }
    }

    private fun fillApps() {
        val ac = appsCard ?: return
        ac.removeAllViews()
        val c = context
        val p = 10f
        val g = 6f
        val w = appsW
        val h = appsH
        val cols = 3
        val rows = 2
        val tw = (w - p * 2 - g * (cols - 1)) / cols
        val th = (h - p * 2 - g * (rows - 1)) / rows
        val t = Math.min(tw, th)
        val ox = (w - (t * cols + g * (cols - 1))) / 2
        val oy = (h - (t * rows + g * (rows - 1))) / 2
        for (i in 0 until SLOTS) {
            val slot = i
            val d = host.slotIcon(i)
            val tile = FrameLayout(c)
            tile.background = round(if (Theme.LIGHT) 0x14000000 else 0x14FFFFFF.toInt(), 12f)
            val isz = t * (if (d != null) 0.66f else 0.4f)
            val iv: View
            if (d != null) {
                val im = ImageView(c)
                im.setImageDrawable(d)
                im.scaleType = ImageView.ScaleType.FIT_CENTER
                iv = im
                tile.setOnClickListener { host.openSlot(slot) }
                tile.setOnLongClickListener {
                    host.slotMenu(slot)
                    true
                }
            } else {
                iv = Faro.Icon(c, Faro.I_PLUS, Theme.MUTED)
                tile.contentDescription = I18n.t("Acceso directo")
                tile.setOnClickListener { host.pickSlot(slot) }
            }
            val il = LayoutParams(px(isz), px(isz))
            il.gravity = Gravity.CENTER
            tile.addView(iv, il)
            ac.addView(tile, at(ox + (i % cols) * (t + g), oy + (i / cols) * (t + g), t, t))
        }
    }

    // ───────────────────────── sin celular: cómo conectar ─────────────────────────

    private fun buildIdle(w: Float): View {
        val c = context
        val box = LinearLayout(c)
        box.orientation = LinearLayout.VERTICAL
        val sub = tv(I18n.t("Mira y usa tu celular aquí: mapas, música o la app que quieras"), 13f, Theme.MUTED, false)
        sub.setSingleLine(false)
        box.addView(sub)
        val row = LinearLayout(c)
        row.orientation = if (narrow) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        val steps = LinearLayout(c)
        steps.orientation = LinearLayout.VERTICAL
        val st = arrayOf(
            arrayOf(
                "Instala StradaOS Link",
                if (Canal.PLAY) "En tu celular Android (5 o más nuevo): escanea el código o búscala en Google Play."
                else "En tu celular Android (5 o más nuevo): escanea el código o entra a la página de StradaOS."
            ),
            arrayOf("Conecta los dos a la misma red", "Lo más fácil: la pantalla se conecta al punto de acceso (hotspot) del celular."),
            arrayOf("Toca «Transmitir» en el celular", "Android te pide permiso cada vez. El sonido sigue por el Bluetooth del carro.")
        )
        for (i in st.indices) {
            val cardView = LinearLayout(c)
            cardView.setPadding(px(12f), px(10f), px(12f), px(10f))
            cardView.background = round(if (Theme.LIGHT) 0x0A000000 else 0x0FFFFFFF, 14f)
            val num = tv((i + 1).toString(), 14f, 0xFFFFFFFF.toInt(), true)
            num.gravity = Gravity.CENTER
            num.background = round(Theme.RED, 14f)
            cardView.addView(num, LinearLayout.LayoutParams(px(28f), px(28f)))
            val t = LinearLayout(c)
            t.orientation = LinearLayout.VERTICAL
            t.setPadding(px(12f), 0, 0, 0)
            val hh = tv(I18n.t(st[i][0]), 15f, Theme.TEXT, true)
            hh.setSingleLine(false)
            t.addView(hh)
            val d = tv(I18n.t(st[i][1]), 13f, Theme.SOFT, false)
            d.setSingleLine(false)
            d.setPadding(0, px(3f), 0, 0)
            t.addView(d)
            cardView.addView(t, LinearLayout.LayoutParams(0, -2, 1f))
            val cl = LinearLayout.LayoutParams(-1, -2)
            cl.topMargin = px(if (i == 0) 0f else 8f)
            steps.addView(cardView, cl)
        }
        val stl = if (narrow) LinearLayout.LayoutParams(-1, -2) else LinearLayout.LayoutParams(0, -2, 1f)
        row.addView(steps, stl)

        val qrCol = LinearLayout(c)
        qrCol.orientation = LinearLayout.VERTICAL
        qrCol.gravity = Gravity.CENTER_HORIZONTAL
        val qr = ImageView(c)
        val q = px(if (narrow) 170f else 150f)
        try {
            qr.setImageBitmap(host.qr(DOWNLOAD_URL, q))
        } catch (ignored: Throwable) {
        }
        qr.background = round(0xFFFFFFFF.toInt(), 14f)
        qr.setPadding(px(6f), px(6f), px(6f), px(6f))
        qrCol.addView(qr, LinearLayout.LayoutParams(q + px(12f), q + px(12f)))
        val ips = Link.localIps()
        val ip = tv(if (ips.isEmpty()) I18n.t("Sin red: conecta la pantalla al Wi-Fi") else I18n.f("Esta pantalla: %s", TextUtils.join(", ", ips)), 12f, Theme.MUTED, false)
        ip.setSingleLine(false)
        ip.gravity = Gravity.CENTER
        ip.setPadding(0, px(8f), 0, 0)
        qrCol.addView(ip, LinearLayout.LayoutParams(-1, -2))
        val ql = if (narrow) LinearLayout.LayoutParams(-1, -2) else LinearLayout.LayoutParams(px(178f), -2)
        if (narrow) ql.topMargin = px(14f) else ql.leftMargin = px(16f)
        row.addView(qrCol, ql)
        val rl = LinearLayout.LayoutParams(-1, -2)
        rl.topMargin = px(12f)
        box.addView(row, rl)

        val note = tv(I18n.t("iPhone: por ahora no. Con iPhone usa CarPlay (adaptador); con Android también puedes usar Android Auto."), 12f, Theme.MUTED, false)
        note.setSingleLine(false)
        val nl = LinearLayout.LayoutParams(-1, -2)
        nl.topMargin = px(12f)
        box.addView(note, nl)
        val ls = LinkServer.get()
        if (host.testBuild() && ls != null && ls.decError != null) {      // StradaOS Prueba: por qué no se vio el video
            val de = tv("Decodificador: " + ls.decError + " · Android " + android.os.Build.VERSION.SDK_INT + " · "
                    + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL, 11f, ObdDialogs.DANGER, false)
            de.setSingleLine(false)
            val dl = LinearLayout.LayoutParams(-1, -2)
            dl.topMargin = px(10f)
            box.addView(de, dl)
        }
        val set = tv(I18n.t("Ajustes de la pantalla del celular") + "  ›", 13f, Theme.RED, true)
        set.setPadding(0, px(10f), 0, px(4f))
        set.setOnClickListener {
            closeNow()
            host.openSettings()
        }
        box.addView(set)
        val sv = android.widget.ScrollView(c)
        sv.setVerticalScrollBarEnabled(false)
        sv.addView(box)
        return sv
    }

    // ───────────────────────── fondo difuminado ─────────────────────────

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
            val vis = visibility
            if (b !== this) visibility = View.INVISIBLE
            try {
                b.draw(cv)
            } finally {
                visibility = vis
            }
            VehiclePanel.boxBlur(bm, 3)
            VehiclePanel.boxBlur(bm, 3)
            VehiclePanel.boxBlur(bm, 3)
            shot = bm
            blur.setImageBitmap(bm)
        } catch (t: Throwable) {
            blur.setImageDrawable(null)
            blur.setBackgroundColor(Theme.BG)
        }
    }

    // ───────────────────────── piezas ─────────────────────────

    private fun px(v: Float): Int = Math.round(v * k)

    private fun tv(s: String, size: Float, color: Int, bold: Boolean): TextView {
        val t = TextView(context)
        t.setText(s)
        t.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * k * Theme.FONT)
        t.setTextColor(color)
        t.setIncludeFontPadding(false)
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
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

    /** Tapa las cuatro esquinas de un rectángulo con un color, para que se vea redondeado. */
    private class Corners(c: Context, color: Int, private val r: Float) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()

        init {
            p.setColor(color)
        }

        override fun onDraw(c: Canvas) {
            if (r <= 0) return
            val w = width.toFloat()
            val h = height.toFloat()
            path.reset()
            path.fillType = Path.FillType.EVEN_ODD
            path.addRect(0f, 0f, w, h, Path.Direction.CW)
            path.addRoundRect(RectF(0f, 0f, w, h), r, r, Path.Direction.CW)
            c.drawPath(path, p)
        }
    }

    /** Íconos dibujados (celular, ampliar, achicar, cerrar): nítidos en cualquier tamaño, sin imágenes. */
    class Glyph(c: Context, private var type: Int, color: Int) : View(c) {
        companion object {
            const val PHONE = 0
            const val EXPAND = 1
            const val SHRINK = 2
            const val CLOSE = 3
            const val BACK = 4
            const val HOME = 5
            const val RECENTS = 6
            const val ROTATE = 7
        }

        private val p = Paint(Paint.ANTI_ALIAS_FLAG)

        init {
            p.setColor(color)
            p.setStyle(Paint.Style.STROKE)
            p.setStrokeCap(Paint.Cap.ROUND)
            p.setStrokeJoin(Paint.Join.ROUND)
        }

        fun setType(t: Int) {
            if (t != type) {
                type = t
                invalidate()
            }
        }

        fun setColor(c: Int) {
            p.setColor(c)
            invalidate()
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val s = Math.min(w, h)
            val cx = w / 2
            val cy = h / 2
            val u = s / 24f
            p.setStrokeWidth(2 * u)
            if (type == PHONE) {
                c.drawRoundRect(RectF(cx - 5.5f * u, cy - 9 * u, cx + 5.5f * u, cy + 9 * u), 2.5f * u, 2.5f * u, p)
                c.drawLine(cx - 1.2f * u, cy + 5.5f * u, cx + 1.2f * u, cy + 5.5f * u, p)
            } else if (type == BACK) {                  // 2.45: botones del celular, como los de Android
                val t = Path()
                t.moveTo(cx + 4.5f * u, cy - 6 * u)
                t.lineTo(cx - 5 * u, cy)
                t.lineTo(cx + 4.5f * u, cy + 6 * u)
                t.close()
                c.drawPath(t, p)
            } else if (type == ROTATE) {                // celular inclinado con dos flechas que giran (como el ícono de Android)
                c.save()
                c.rotate(-45f, cx, cy)
                c.drawRoundRect(RectF(cx - 3.6f * u, cy - 6.5f * u, cx + 3.6f * u, cy + 6.5f * u), 1.4f * u, 1.4f * u, p)
                c.restore()
                arrowArc(c, cx, cy, 9.6f * u, 280f, 55f, u)
                arrowArc(c, cx, cy, 9.6f * u, 100f, 55f, u)
            } else if (type == HOME) {
                c.drawCircle(cx, cy, 6 * u, p)
            } else if (type == RECENTS) {
                c.drawRoundRect(RectF(cx - 5.5f * u, cy - 5.5f * u, cx + 5.5f * u, cy + 5.5f * u), 1.5f * u, 1.5f * u, p)
            } else if (type == CLOSE) {
                c.drawLine(cx - 5 * u, cy - 5 * u, cx + 5 * u, cy + 5 * u, p)
                c.drawLine(cx + 5 * u, cy - 5 * u, cx - 5 * u, cy + 5 * u, p)
            } else {
                val a = 7 * u
                val b = 3.5f * u
                val out = type == EXPAND
                for (i in 0 until 4) {
                    val sx = if (i % 2 == 0) -1f else 1f
                    val sy = if (i < 2) -1f else 1f
                    var x = cx + sx * a
                    var y = cy + sy * a
                    // EXPAND: esquinas hacia afuera; SHRINK: hacia adentro
                    val dx = if (out) -sx * b else sx * b
                    val dy = if (out) -sy * b else sy * b
                    if (!out) {
                        x = cx + sx * (a - b)
                        y = cy + sy * (a - b)
                    }
                    c.drawLine(x, y, x + dx, y, p)
                    c.drawLine(x, y, x, y + dy, p)
                }
            }
        }

        /** Arco de start a start+sweep grados (sentido del reloj) con la punta de flecha al final. */
        private fun arrowArc(c: Canvas, cx: Float, cy: Float, r: Float, start: Float, sweep: Float, u: Float) {
            c.drawArc(RectF(cx - r, cy - r, cx + r, cy + r), start, sweep, false, p)
            val a = Math.toRadians((start + sweep).toDouble())
            val ex = cx + (r * Math.cos(a)).toFloat()
            val ey = cy + (r * Math.sin(a)).toFloat()
            val back = a - Math.PI / 2                      // hacia atrás por la tangente
            var sgn = -1
            while (sgn <= 1) {
                val d = back + sgn * Math.toRadians(40.0)
                c.drawLine(ex, ey, ex + (2.6f * u * Math.cos(d)).toFloat(), ey + (2.6f * u * Math.sin(d)).toFloat(), p)
                sgn += 2
            }
        }
    }

    /** Pestaña del borde: abre el panel con un toque o deslizando; un punto verde cuando hay un celular conectado. */
    class Handle(c: Context, private val k: Float, private val left: Boolean, open: Runnable) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val line = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()

        @JvmField
        var connected = false

        init {
            line.setStyle(Paint.Style.STROKE)
            line.setStrokeWidth(1.6f * k)
            contentDescription = I18n.t("Pantalla del celular")
            setOnTouchListener(object : View.OnTouchListener {
                private var x0 = 0f
                private var fired = false

                override fun onTouch(v: View, e: MotionEvent): Boolean {
                    if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                        x0 = e.rawX
                        fired = false
                        return true
                    }
                    if (e.actionMasked == MotionEvent.ACTION_MOVE && !fired) {
                        val dx = e.rawX - x0
                        if ((if (this@Handle.left) dx else -dx) > 20 * k) {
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

        fun setConnected(c: Boolean) {
            if (c != connected) {
                connected = c
                invalidate()
            }
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val bw = 7 * k
            val x = if (left) 3 * k else w - bw - 3 * k
            val col = if (Theme.LIGHT) 0x55000000 else 0x66FFFFFF.toInt()
            r.set(x, h * 0.34f, x + bw, h * 0.82f)
            p.setColor(col)
            c.drawRoundRect(r, bw / 2, bw / 2, p)
            // un celular chico encima de la barra: la distingue de la del vehículo
            val pw = 9 * k
            val ph = 14 * k
            val px0 = x + bw / 2 - pw / 2
            val py0 = h * 0.34f - ph - 6 * k
            line.setColor(if (connected) ObdDialogs.GOOD else col)
            c.drawRoundRect(RectF(px0, py0, px0 + pw, py0 + ph), 2 * k, 2 * k, line)
        }
    }
}
