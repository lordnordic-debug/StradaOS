package com.stradaos.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout

/**
 * Carrusel de la tarjeta del centro (2.35, idea de Andrés sobre el PR #64): el mapa y el video en la misma tarjeta.
 * Es sin fin: deslizar a cualquier lado pasa a la otra página. Unos puntitos abajo indican cuál se ve; se desvanecen
 * a los pocos segundos y vuelven al tocar la tarjeta.
 *
 * Solo una página está activa: la que no se ve queda invisible (el mapa deja de dibujar y de pedir teselas) y Main
 * pausa el video y suelta su reproductor ([Listener.onPage]). Mientras se arrastra se ven las dos.
 *
 * El mapa en «Explorar» pide que el carrusel no se lleve sus arrastres (requestDisallowInterceptTouchEvent): ahí
 * deslizar mueve el mapa, no cambia de página.
 */
class CenterPager(c: Context, scale: Float) : FrameLayout(c) {

    interface Listener { fun onPage(page: Int) }

    /**
     * Sport Cockpit (2.40): en la página 0, un deslizamiento puede quedarse adentro de la página (pasar de Cabina a
     * Mapa agrandando el mapa) en vez de cambiar de página. dir: +1 = deslizar a la izquierda (siguiente), -1 = a la
     * derecha. Con una sola página el carrusel también responde, solo para esto.
     */
    interface Gate { fun handles(dir: Int): Boolean; fun go(dir: Int) }

    private val s: Float
    private val slop: Int
    private val minFling: Int
    private var page = 0
    private var listener: Listener? = null
    private var downX = 0f
    private var downY = 0f
    private var dx = 0f
    private var dragging = false
    private var settling = false
    private var vt: VelocityTracker? = null
    private var gate: Gate? = null
    /** Deslizamiento que se queda en la página (lo maneja [Gate]). */
    private var gated = false
    private var gateDir = 0
    private var lastDir = 0
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG)
    private var dotsUntil: Long

    init {
        s = scale
        val vc = ViewConfiguration.get(c)
        slop = vc.scaledTouchSlop
        minFling = vc.scaledMinimumFlingVelocity * 4
        setWillNotDraw(false)
        dotsUntil = SystemClock.uptimeMillis() + DOTS_MS
    }

    fun setListener(l: Listener?) { listener = l }

    fun setGate(g: Gate?) { gate = g }

    /** Sport Cockpit: los puntitos cuentan las vistas (Cabina, Mapa, Video) y no las páginas; y van más arriba. */
    private var vCount = 0
    private var vIndex = 0
    private var dotsUp = -1f
    fun setVirtualDots(count: Int, index: Int) { vCount = count; vIndex = index; showDots() }
    fun setDotsBottom(px: Float) { dotsUp = px; invalidate() }

    /** Hacia dónde fue el último cambio de página: +1 siguiente, -1 anterior (0 sin animación). */
    fun lastDir(): Int = lastDir

    fun page(): Int = page

    /** Agrega una página del tamaño de la tarjeta. */
    fun addPage(v: View) {
        addView(v, FrameLayout.LayoutParams(-1, -1))
        v.visibility = if (childCount - 1 == page) VISIBLE else INVISIBLE
    }

    /** Muestra una página sin animación (al armar la tarjeta o desde las pruebas). */
    fun setPage(p: Int) {
        val n = childCount
        if (n == 0) return
        page = ((p % n) + n) % n
        lastDir = 0
        for (i in 0 until n) {
            val v = getChildAt(i)
            v.animate().cancel()
            v.translationX = 0f
            v.visibility = if (i == page) VISIBLE else INVISIBLE
        }
        showDots()
        listener?.onPage(page)
    }

    /** Pasa a la página siguiente (+1) o a la anterior (-1) con la animación de siempre. */
    fun flip(dir: Int) {
        if (childCount < 2 || settling) return
        dx = if (dir > 0) -1f else 1f
        layoutDrag()
        settle(true)
    }

    private fun showDots() {
        dotsUntil = SystemClock.uptimeMillis() + DOTS_MS
        invalidate()
    }

    private fun other(): Int {
        val n = childCount
        return if (dx < 0) (page + 1) % n else (page - 1 + n) % n
    }

    /** Durante el arrastre: la página actual sigue al dedo y la otra entra por el lado contrario. */
    private fun layoutDrag() {
        val n = childCount
        val w = width
        if (n < 2 || w <= 0) return
        val o = other()
        for (i in 0 until n) {
            val v = getChildAt(i)
            if (i == page) { v.visibility = VISIBLE; v.translationX = dx }
            else if (i == o) { v.visibility = VISIBLE; v.translationX = dx + (if (dx < 0) w else -w) }
            else v.visibility = INVISIBLE
        }
    }

    /** Suelta el dedo: se queda en la página o termina de pasar a la otra. */
    private fun settle(go: Boolean) {
        val n = childCount
        val w = width
        if (n < 2 || w <= 0) { dragging = false; return }
        val o = other()
        val cur = getChildAt(page)
        val nxt = getChildAt(o)
        settling = true
        val dur = 240L
        if (go) {
            cur.animate().translationX(if (dx < 0) -w.toFloat() else w.toFloat()).duration = dur
            nxt.animate().translationX(0f).duration = dur
            nxt.animate().withEndAction {
                settling = false
                cur.visibility = INVISIBLE
                cur.translationX = 0f
                page = o
                lastDir = if (dx < 0) 1 else -1
                showDots()
                listener?.onPage(page)
            }
        } else {
            cur.animate().translationX(0f).duration = dur
            nxt.animate().translationX(if (dx < 0) w.toFloat() else -w.toFloat()).duration = dur
            nxt.animate().withEndAction {
                settling = false
                nxt.visibility = INVISIBLE
                nxt.translationX = 0f
            }
        }
        dragging = false
    }

    private fun active(): Boolean = childCount >= 2 || (gate != null && childCount == 1)

    override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
        if (!active()) return false
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; dragging = false; gated = false
                track(e, true)
                showDots()
                return settling
            }
            MotionEvent.ACTION_MOVE -> {
                track(e, false)
                if (startDrag(e)) return true
            }
            else -> {
            }
        }
        return false
    }

    private fun startDrag(e: MotionEvent): Boolean {
        val ddx = e.x - downX
        val ddy = e.y - downY
        if (settling || Math.abs(ddx) < slop || Math.abs(ddx) < Math.abs(ddy) * 1.3f) return false
        val dir = if (ddx < 0) 1 else -1
        val g = gate
        if (g != null && page == 0 && (childCount < 2 || g.handles(dir))) {
            gated = true
            gateDir = dir
            parent?.requestDisallowInterceptTouchEvent(true)
            return true
        }
        dragging = true
        downX += if (ddx > 0) slop.toFloat() else -slop.toFloat()    // que no salte la distancia de arranque
        parent?.requestDisallowInterceptTouchEvent(true)
        return true
    }

    private fun track(e: MotionEvent, reset: Boolean) {
        if (vt == null || reset) { vt?.recycle(); vt = VelocityTracker.obtain() }
        vt?.addMovement(e)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!active()) return false
        if (gated) {
            val a = e.actionMasked
            if (a == MotionEvent.ACTION_UP) {
                gated = false
                if (Math.abs(e.x - downX) > 36 * s) gate?.go(gateDir)
            } else if (a == MotionEvent.ACTION_CANCEL) gated = false
            return true
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; dragging = false; gated = false
                track(e, true)
                showDots()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                track(e, false)
                if (!dragging && !startDrag(e)) return true
                if (gated) return true
                dx = e.x - downX
                if (dx == 0f) dx = -0.01f
                layoutDrag()
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    var v = 0f
                    val t = vt
                    if (t != null) { t.addMovement(e); t.computeCurrentVelocity(1000); v = t.xVelocity }
                    val go = e.actionMasked == MotionEvent.ACTION_UP &&
                        (Math.abs(dx) > width * 0.22f || (Math.abs(v) > minFling && Math.signum(v) == Math.signum(dx)))
                    settle(go)
                }
                vt?.recycle()
                vt = null
                return true
            }
            else -> return true
        }
    }

    override fun dispatchDraw(c: Canvas) {
        super.dispatchDraw(c)
        val n = if (vCount > 0) vCount else childCount
        val cur = if (vCount > 0) vIndex else page
        if (n < 2) return
        val now = SystemClock.uptimeMillis()
        val a = if (now < dotsUntil) 1f else Math.max(0f, 1f - (now - dotsUntil) / FADE_MS.toFloat())
        if (a <= 0) return
        val r = 3.2f * s
        val gap = 12 * s
        val y = height - (if (dotsUp >= 0) dotsUp else 8 * s)
        val x0 = width / 2f - (n - 1) * gap / 2f
        shade.color = 0x000000
        shade.alpha = Math.round(90 * a)
        dot.color = 0xFFFFFF
        for (i in 0 until n) {
            val x = x0 + i * gap
            c.drawCircle(x, y, r + 1.4f * s, shade)
            dot.alpha = Math.round((if (i == cur) 255 else 110) * a)
            c.drawCircle(x, y, r, dot)
        }
        removeCallbacks(redraw)
        postDelayed(redraw, if (now >= dotsUntil) 32L else dotsUntil - now + 16)
    }

    private val redraw = Runnable { invalidate() }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        removeCallbacks(redraw)
    }

    private companion object {
        private const val DOTS_MS = 3500L
        private const val FADE_MS = 450L
    }
}
