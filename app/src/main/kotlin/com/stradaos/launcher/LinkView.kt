package com.stradaos.launcher

import android.content.Context
import android.graphics.SurfaceTexture
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.TextView

/**
 * La pantalla del celular dentro de la ventana de un tema (Mirage Glass, 2.46): el video de StradaOS Link en un
 * TextureView, del tamaño del video y centrado en el recuadro, y los toques reenviados al celular igual que en el panel
 * del celular ([PhonePanel]): un dedo, en fracciones del cuadro de video, repitiendo la posición con el dedo
 * quieto. El panel no se toca: así lo que ya funciona sigue igual. Solo uno de los dos tiene la superficie del video a
 * la vez (LinkServer tiene una sola): Main suelta esta antes de abrir el panel y la vuelve a pedir al cerrarlo.
 */
class LinkView(c: Context, scale: Float) : FrameLayout(c), TextureView.SurfaceTextureListener {

    private val k: Float = scale
    private val box = FrameLayout(c)
    private val waitTv = TextView(c)
    private val hintTv = TextView(c)
    private var surface: TextureView? = null
    private var out: Surface? = null
    private var fixedW = 0
    private var fixedH = 0
    private var active = true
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

    init {
        box.setBackgroundColor(0xFF000000.toInt())
        waitTv.setText(I18n.t("Conectando…"))
        waitTv.setTextColor(0xFFC5C8CE.toInt())
        waitTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 14 * k)
        waitTv.setGravity(Gravity.CENTER)
        box.addView(waitTv, FrameLayout.LayoutParams(-1, -1))
        hintTv.setTextColor(0xFFFFFFFF.toInt())
        hintTv.setTextSize(TypedValue.COMPLEX_UNIT_PX, 12 * k)
        hintTv.setGravity(Gravity.CENTER)
        hintTv.setPadding(px(12f), px(8f), px(12f), px(8f))
        val hb = GradientDrawable()
        hb.setColor(0xD9000000.toInt())
        hb.setCornerRadius(12 * k)
        hintTv.setBackground(hb)
        hintTv.visibility = View.GONE
        val hl = FrameLayout.LayoutParams(-2, -2)
        hl.gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        hl.leftMargin = px(10f)
        hl.rightMargin = hl.leftMargin
        hl.bottomMargin = hl.leftMargin
        box.addView(hintTv, hl)
        box.setOnTouchListener { v, e -> videoTouch(v, e) }
        addView(box, FrameLayout.LayoutParams(0, 0))
        visibility = View.GONE
    }

    private fun px(dp: Float): Int = Math.round(dp * k)

    /** false mientras el panel del celular tiene el video (Main lo abrió ampliado). */
    fun setActive(a: Boolean) {
        if (active == a) return
        active = a
        refresh()
    }

    fun showing(): Boolean = visibility == View.VISIBLE && surface != null

    /** Lee el estado del receptor: con un celular conectado pone el video; si no, se esconde (se ve el mapa). */
    fun refresh() {
        val srv = LinkServer.get()
        val conn = srv != null && srv.state == LinkServer.CONNECTED
        if (!conn || !active) {
            removeSurface()
            visibility = if (conn) View.INVISIBLE else View.GONE
            return
        }
        visibility = View.VISIBLE
        val server = srv!!
        val vw = server.videoW
        val vh = server.videoH
        layoutBox(vw, vh)
        waitTv.visibility = if (server.hasPicture()) View.GONE else View.VISIBLE
        if (vw > 0 && vh > 0 && (surface == null || vw != fixedW || vh != fixedH)) {
            removeSurface()
            addSurface(vw, vh)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (LinkServer.get() != null) post {
            val s2 = LinkServer.get()
            if (s2 != null) layoutBox(s2.videoW, s2.videoH)
        }
    }

    /** El recuadro del video: con la forma del video, lo más grande posible y centrado. */
    private fun layoutBox(vw: Int, vh: Int) {
        val w = width
        val h = height
        if (w <= 0 || h <= 0) return
        val a = if (vw > 0 && vh > 0) vw / vh.toFloat() else 9 / 19.5f
        var bw = w
        var bh = Math.round(w / a)
        if (bh > h) {
            bh = h
            bw = Math.round(h * a)
        }
        val lp = box.layoutParams as FrameLayout.LayoutParams
        if (lp.width == bw && lp.height == bh) return
        cancelTouch()
        lp.width = bw
        lp.height = bh
        lp.gravity = Gravity.CENTER
        box.layoutParams = lp
    }

    /** Una vista encima del video (Mirage Glass: las esquinas redondas pintadas con el vidrio de la ventana). */
    fun setOverlay(v: View) {
        box.addView(v, FrameLayout.LayoutParams(-1, -1))
    }

    private fun addSurface(vw: Int, vh: Int) {
        val t = TextureView(context)
        surface = t
        fixedW = vw
        fixedH = vh
        t.surfaceTextureListener = this
        box.addView(t, 0, FrameLayout.LayoutParams(-1, -1))
    }

    /** Suelta la superficie (el celular deja de mandar video si nadie más la pide). */
    fun removeSurface() {
        cancelTouch()
        val t = surface ?: return
        surface = null
        val srv = LinkServer.get()
        if (srv != null && out != null) srv.setSurface(null, 0, 0)
        t.surfaceTextureListener = null
        if (t.parent != null) (t.parent as FrameLayout).removeView(t)
        out?.release()
        out = null
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
        val s = surface
        if (s == null || st != s.surfaceTexture) return
        st.setDefaultBufferSize(fixedW, fixedH)
        out?.release()
        val o = Surface(st)
        out = o
        LinkServer.get()?.setSurface(o, fixedW, fixedH)
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
    }

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        val srv = LinkServer.get()
        if (srv != null && out != null) srv.setSurface(null, 0, 0)
        out?.release()
        out = null
        return true
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeSurface()
    }

    // ───────────── toques (los mismos del panel del celular) ─────────────

    private fun videoTouch(v: View, e: MotionEvent): Boolean {
        val srv = LinkServer.get()
        val act = e.actionMasked
        if (act == MotionEvent.ACTION_DOWN) {
            if (srv == null || srv.state != LinkServer.CONNECTED) return false
            if (!srv.canTouch()) {
                showHint(touchHint(srv))
                return true
            }
            if (!srv.hasPicture() || fixedW != srv.videoW || fixedH != srv.videoH || v.width <= 0) return true
            touchId = e.getPointerId(0)
            downX = e.getX(0)
            downY = e.getY(0)
            dragging = false
            send(srv, v, Link.T_DOWN, downX, downY)
            touchSent = true
            removeCallbacks(hold)
            postDelayed(hold, 150L)
            return true
        }
        if (touchId < 0 || srv == null) return true
        val i = e.findPointerIndex(touchId)
        when (act) {
            MotionEvent.ACTION_MOVE ->
                if (i >= 0) {
                    if (!dragging) {
                        val dx = e.getX(i) - downX
                        val dy = e.getY(i) - downY
                        if (dx * dx + dy * dy >= slop() * slop()) dragging = true   // temblor del dedo: sigue siendo un toque
                    }
                    if (dragging) send(srv, v, Link.T_MOVE, e.getX(i), e.getY(i))
                }
            MotionEvent.ACTION_POINTER_UP ->
                if (e.getPointerId(e.actionIndex) == touchId) up(srv, v, e, i)
            MotionEvent.ACTION_UP -> up(srv, v, e, i)
            MotionEvent.ACTION_CANCEL -> cancelTouch()
            else -> {}
        }
        return true
    }

    /** El dedo se levantó: un toque suelta donde bajó; un arrastre, donde está. */
    private fun up(srv: LinkServer, v: View, e: MotionEvent, i: Int) {
        if (!dragging) send(srv, v, Link.T_UP, downX, downY)   // un toque: se suelta donde bajó
        else send(srv, v, Link.T_UP, if (i >= 0) e.getX(i) else lastX * v.width, if (i >= 0) e.getY(i) else lastY * v.height)
        endTouch()
    }

    private fun slop(): Float {
        if (slopPx < 0) slopPx = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
        return slopPx
    }

    private fun send(srv: LinkServer, v: View, action: Int, x: Float, y: Float) {
        lastX = Math.max(0f, Math.min(1f, x / v.width))
        lastY = Math.max(0f, Math.min(1f, y / v.height))
        srv.touch(action, lastX, lastY, fixedW, fixedH)
        if (action == Link.T_MOVE) {
            removeCallbacks(hold)
            postDelayed(hold, 150L)
        }
    }

    private val hold: Runnable = object : Runnable {
        override fun run() {
            val srv = LinkServer.get()
            if (touchId < 0 || srv == null) return
            srv.touch(Link.T_MOVE, lastX, lastY, fixedW, fixedH)
            postDelayed(this, 150L)
        }
    }

    private fun endTouch() {
        touchId = -1
        touchSent = false
        removeCallbacks(hold)
    }

    private fun cancelTouch() {
        if (touchId >= 0 && touchSent) {
            val srv = LinkServer.get()
            if (srv != null) srv.touch(Link.T_CANCEL, lastX, lastY, fixedW, fixedH)
        }
        endTouch()
    }

    fun showHint(text: String) {
        hintTv.setText(text)
        hintTv.visibility = View.VISIBLE
        hintTv.alpha = 1f
        hintTv.animate().cancel()
        removeCallbacks(hideHint)
        postDelayed(hideHint, 3500L)
    }

    private val hideHint: Runnable = Runnable {
        hintTv.animate().alpha(0f).setDuration(250L).withEndAction(Runnable { hintTv.visibility = View.GONE }).start()
    }

    /** Pruebas: un toque (o arrastre) de verdad sobre el video, en fracciones del recuadro (pasa por videoTouch). */
    fun debugTouch(x1: Float, y1: Float, x2: Float, y2: Float) {
        val v: View = box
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
            val n = i
            postDelayed(Runnable {
                val t = SystemClock.uptimeMillis()
                val f = if (steps == 0) 1f else Math.min(1f, n / steps.toFloat())
                val up = n == steps + 1
                val m = MotionEvent.obtain(
                    t0, t, if (up) MotionEvent.ACTION_UP else MotionEvent.ACTION_MOVE,
                    ax + (bx - ax) * f, ay + (by - ay) * f, 0
                )
                v.dispatchTouchEvent(m)
                m.recycle()
            }, if (steps == 0) 80L else 30L * n)
        }
    }

    companion object {
        @JvmStatic
        fun touchHint(srv: LinkServer): String {
            if (!srv.touchCapable) return I18n.t("Actualiza StradaOS Link para tocar el celular desde aquí")
            if (srv.control == Link.CTRL_NO) return I18n.t("Tu celular necesita Android 7 o más nuevo para tocarlo desde aquí")
            return I18n.t("Para tocar el celular desde aquí, activa el control táctil en StradaOS Link")
        }
    }
}
