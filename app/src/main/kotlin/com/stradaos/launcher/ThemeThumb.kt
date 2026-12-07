package com.stradaos.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/**
 * Miniatura de un tema de Personalización (2.24): dibuja con los colores del tema actual cómo queda la pantalla
 * de inicio, en horizontal o en vertical, siguiendo la misma distribución que layoutColumns() en Main:
 * horizontal = columnas (vehículo 300, reproductor 248/300); vertical = mapa arriba y debajo vehículo + música
 * (o la música sola a lo ancho). El velocímetro va en la esquina que fija el tema y el botón del mapa en su lado.
 * Se dibuja en código: no suma imágenes al APK y sigue el modo claro u oscuro. El alto sale del ancho (no se corta).
 */
class ThemeThumb(c: Context, scale: Float, portraitIn: Boolean, carIn: Boolean, playerLeftIn: Boolean, gaugeIn: Boolean,
                 gaugeLeftIn: Boolean, compactIn: Boolean, navLeftIn: Boolean, navShownIn: Boolean, labelsIn: Boolean,
                 panelIn: Boolean) : View(c) {
    @JvmField val car: Boolean = carIn
    @JvmField val playerLeft: Boolean = playerLeftIn
    @JvmField val gauge: Boolean = gaugeIn
    @JvmField val compact: Boolean = compactIn
    @JvmField val portrait: Boolean = portraitIn
    @JvmField val gaugeLeft: Boolean = gaugeLeftIn
    @JvmField val navLeft: Boolean = navLeftIn
    @JvmField val navShown: Boolean = navShownIn
    @JvmField val labels: Boolean = labelsIn
    @JvmField val panel: Boolean = panelIn
    @JvmField var selected = false
    private val s: Float = scale
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val path = Path()

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val w = MeasureSpec.getSize(wSpec)
        setMeasuredDimension(w, (w * (if (portrait) 1.42f else 0.586f)).toInt())
    }

    private fun a(color: Int, alpha: Float): Int = (color and 0x00FFFFFF) or ((alpha * 255).toInt() shl 24)

    private fun rr(c: Canvas, l: Float, t: Float, rt: Float, b: Float, rad: Float, color: Int) {
        p.style = Paint.Style.FILL
        p.color = color
        r.set(l, t, rt, b)
        c.drawRoundRect(r, rad, rad, p)
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        val u = if (portrait) w else h          // unidad: el lado corto
        val rad = u * 0.06f
        rr(c, 0f, 0f, w, h, rad, Theme.BG)
        val pad = w * (if (portrait) 0.035f else 0.022f)
        val gap = u * 0.02f

        // cabecera: hora, fecha y ajustes
        val hy = if (portrait) h * 0.025f else h * 0.035f
        val hh = u * 0.05f
        rr(c, pad, hy, pad + w * (if (portrait) 0.22f else 0.13f), hy + hh, hh / 2, a(Theme.TEXT, 0.85f))
        rr(c, pad + w * (if (portrait) 0.25f else 0.15f), hy + hh * 0.3f, pad + w * (if (portrait) 0.42f else 0.25f), hy + hh * 0.8f, hh / 4, a(Theme.MUTED, 0.8f))
        p.color = a(Theme.MUTED, 0.6f)
        c.drawCircle(w - pad - hh / 2, hy + hh / 2, hh / 2, p)

        // barra: 144 / 88 del lienzo (600 de alto en horizontal, 720 de ancho en vertical)
        val dockH = if (portrait) (if (compact) w * 0.10f else w * 0.16f) else (if (compact) h * 0.15f else h * 0.24f)
        val top = hy + hh + gap * 1.6f
        val bottom = h - dockH - gap
        val cw = w - 2 * pad
        val crad = u * 0.045f

        val mapX: Float
        val mapY: Float
        val mapW: Float
        val mapH: Float
        if (!portrait) {
            val carW = if (car) cw * 0.30f else 0f
            val audW = cw * (if (car) 0.25f else 0.30f)
            val leftW = if (playerLeft) audW else carW
            val rightW = if (playerLeft) carW else audW
            mapX = pad + (if (leftW > 0) leftW + gap else 0f)
            mapW = cw - leftW - rightW - (if (leftW > 0) gap else 0f) - (if (rightW > 0) gap else 0f)
            mapY = top
            mapH = bottom - top
            val rightX = mapX + mapW + gap
            val carX = if (playerLeft) rightX else pad
            val audX = if (playerLeft) pad else rightX
            if (car) carCard(c, carX, top, carW, bottom - top, crad)
            playerTall(c, audX, top, audW, bottom - top, crad)
        } else {
            val rowH = if (car) (bottom - top) * 0.36f else (bottom - top) * 0.15f
            mapX = pad
            mapW = cw
            mapY = top
            mapH = bottom - top - rowH - gap
            val rowY = mapY + mapH + gap
            if (car) {
                val carW = cw * 0.44f
                val audW = cw - carW - gap
                val carX = if (playerLeft) pad + audW + gap else pad
                val audX = if (playerLeft) pad else pad + carW + gap
                carCard(c, carX, rowY, carW, rowH, crad)
                playerTall(c, audX, rowY, audW, rowH, crad)
            } else playerWide(c, pad, rowY, cw, rowH, crad)
        }
        map(c, mapX, mapY, mapW, mapH, crad, u)
        dock(c, pad, cw, h, dockH, u)

        if (selected) {
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2.5f * s
            p.color = Theme.RED
            r.set(1.25f * s, 1.25f * s, w - 1.25f * s, h - 1.25f * s)
            c.drawRoundRect(r, rad, rad, p)
        }
    }

    private fun map(c: Canvas, mx: Float, my: Float, mw: Float, mh: Float, crad: Float, u: Float) {
        val mapBg = if (Theme.LIGHT) 0xFFE4E8ED.toInt() else 0xFF262C37.toInt()
        val road = if (Theme.LIGHT) 0xFFFFFFFF.toInt() else 0xFF3B4454.toInt()
        rr(c, mx, my, mx + mw, my + mh, crad, mapBg)
        c.save()
        c.clipRect(mx, my, mx + mw, my + mh)
        p.style = Paint.Style.STROKE
        p.strokeWidth = Math.max(1.5f, u * 0.018f)
        p.color = road
        for (i in 1..3) c.drawLine(mx, my + mh * i / 4f, mx + mw, my + mh * i / 4f - mh * 0.15f, p)
        for (i in 1..3) c.drawLine(mx + mw * i / 4f, my, mx + mw * i / 4f + mw * 0.08f, my + mh, p)
        p.color = if (Theme.LIGHT) 0xFF9ED29B.toInt() else 0xFF4E7A3F.toInt()
        p.strokeWidth = Math.max(2f, u * 0.03f)
        c.drawLine(mx + mw * 0.2f, my + mh, mx + mw * 0.75f, my, p)
        c.restore()
        val ax = mx + mw * 0.5f
        val ay = my + mh * 0.5f
        val as_ = u * 0.045f
        path.reset()
        path.moveTo(ax, ay - as_)
        path.lineTo(ax + as_ * 0.75f, ay + as_)
        path.lineTo(ax, ay + as_ * 0.45f)
        path.lineTo(ax - as_ * 0.75f, ay + as_)
        path.close()
        p.style = Paint.Style.FILL
        p.color = Theme.RED
        c.drawPath(path, p)
        val m = u * 0.03f
        // panel de conexión (Android Auto / CarPlay / clima) abajo del mapa; plegado solo queda la pestaña
        val ph = Math.min(mh * 0.22f, u * 0.14f)
        val base: Float
        if (panel) {
            val py = my + mh - m - ph
            rr(c, mx + m, py, mx + mw - m, my + mh - m, crad * 0.8f, a(Theme.CARD, 0.92f))
            val bw = (mw - 2 * m) * 0.3f
            val bh = ph * 0.56f
            val by = py + (ph - bh) / 2
            rr(c, mx + m * 2, by, mx + m * 2 + bw, by + bh, bh / 2, a(Theme.BTN, 1f))
            rr(c, mx + m * 3 + bw, by, mx + m * 3 + bw * 2, by + bh, bh / 2, a(Theme.BTN, 1f))
            rr(c, mx + mw - m * 2 - bw * 0.6f, by + bh * 0.25f, mx + mw - m * 2, by + bh * 0.75f, bh / 4, a(Theme.MUTED, 0.7f))
            base = py - m
        } else {
            val tw = mw * 0.1f
            val th = ph * 0.22f
            rr(c, mx + (mw - tw) / 2, my + mh - m - th, mx + (mw + tw) / 2, my + mh - m, th / 2, a(Theme.CARD, 0.92f))
            base = my + mh - m * 1.6f - th
        }
        // botón del mapa (navegador) encima del panel, en su lado
        val nb = u * 0.085f
        if (navShown) {
            val nx = if (navLeft) mx + m + nb / 2 else mx + mw - m - nb / 2
            val ny = base - nb / 2
            p.style = Paint.Style.FILL
            p.color = a(Theme.CARD, 0.92f)
            c.drawCircle(nx, ny, nb / 2, p)
            rr(c, nx - nb * 0.18f, ny - nb * 0.2f, nx + nb * 0.18f, ny + nb * 0.2f, nb * 0.05f, a(Theme.TEXT, 0.8f))
        }
        if (gauge) {
            // velocímetro abajo en la esquina del tema; si cae del lado del botón, se corre hacia adentro (como Main)
            val gr = Math.min(mh * 0.45f, Math.min(mw * 0.42f, u * 0.22f)) / 2
            val shift = if (navShown && gaugeLeft == navLeft) nb + m else 0f
            val gx = if (gaugeLeft) mx + m + shift + gr else mx + mw - m - shift - gr
            val gy = base - gr
            p.style = Paint.Style.FILL
            p.color = a(Theme.CARD, 0.92f)
            c.drawCircle(gx, gy, gr, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = Math.max(1.2f, gr * 0.13f)
            p.color = a(Theme.TEXT, 0.5f)
            r.set(gx - gr * 0.72f, gy - gr * 0.72f, gx + gr * 0.72f, gy + gr * 0.72f)
            c.drawArc(r, 135f, 270f, false, p)
            p.color = Theme.RED
            c.drawArc(r, 135f, 70f, false, p)
            p.style = Paint.Style.FILL
        }
    }

    private fun carCard(c: Canvas, x: Float, y: Float, w: Float, h: Float, crad: Float) {
        rr(c, x, y, x + w, y + h, crad, Theme.CARD)
        val cx = x + w / 2
        rr(c, x + w * 0.1f, y + h * 0.1f, x + w * 0.9f, y + h * 0.55f, crad * 0.7f, a(Theme.BTN, 0.9f))
        rr(c, cx - w * 0.16f, y + h * 0.25f, cx + w * 0.16f, y + h * 0.4f, crad * 0.5f, a(Theme.SOFT, 0.55f))
        rr(c, x + w * 0.1f, y + h * 0.68f, x + w * 0.28f, y + h * 0.88f, crad * 0.3f, a(Theme.TEXT, 0.85f))
        rr(c, x + w * 0.32f, y + h * 0.8f, x + w * 0.48f, y + h * 0.87f, crad * 0.25f, a(Theme.MUTED, 0.8f))
    }

    /** Reproductor en columna: carátula arriba, título y botones abajo. */
    private fun playerTall(c: Canvas, x: Float, y: Float, w: Float, h: Float, crad: Float) {
        rr(c, x, y, x + w, y + h, crad, Theme.CARD)
        val pcx = x + w / 2
        p.style = Paint.Style.STROKE
        p.strokeWidth = Math.max(1f, h * 0.008f)
        p.color = a(Theme.SOFT, 0.5f)
        c.drawCircle(pcx, y + h * 0.3f, Math.min(w * 0.28f, h * 0.22f), p)
        rr(c, pcx - w * 0.25f, y + h * 0.58f, pcx + w * 0.25f, y + h * 0.63f, crad * 0.3f, a(Theme.TEXT, 0.8f))
        rr(c, pcx - w * 0.18f, y + h * 0.67f, pcx + w * 0.18f, y + h * 0.70f, crad * 0.25f, a(Theme.MUTED, 0.7f))
        buttons(c, pcx, y + h * 0.84f, Math.min(w * 0.09f, h * 0.075f))
    }

    /** Reproductor a lo ancho (vertical sin vehículo): carátula a la izquierda y botones a la derecha. */
    private fun playerWide(c: Canvas, x: Float, y: Float, w: Float, h: Float, crad: Float) {
        rr(c, x, y, x + w, y + h, crad, Theme.CARD)
        val cy = y + h / 2
        p.style = Paint.Style.STROKE
        p.strokeWidth = Math.max(1f, h * 0.02f)
        p.color = a(Theme.SOFT, 0.5f)
        c.drawCircle(x + h * 0.55f, cy, h * 0.34f, p)
        rr(c, x + h * 1.05f, cy - h * 0.14f, x + w * 0.52f, cy - h * 0.04f, crad * 0.3f, a(Theme.TEXT, 0.8f))
        rr(c, x + h * 1.05f, cy + h * 0.06f, x + w * 0.44f, cy + h * 0.13f, crad * 0.25f, a(Theme.MUTED, 0.7f))
        buttons(c, x + w - h * 0.95f, cy, h * 0.17f)
    }

    private fun buttons(c: Canvas, cx: Float, cy: Float, br: Float) {
        p.style = Paint.Style.FILL
        p.color = a(Theme.BTN, 1f)
        c.drawCircle(cx - br * 2.4f, cy, br * 0.75f, p)
        c.drawCircle(cx + br * 2.4f, cy, br * 0.75f, p)
        p.color = Theme.RED
        c.drawCircle(cx, cy, br, p)
    }

    /** Barra de botones: normal (círculos, con nombre si el usuario los tiene) o compacta (píldora con puntos). */
    private fun dock(c: Canvas, pad: Float, cw: Float, h: Float, dockH: Float, u: Float) {
        val dTop = h - dockH
        val n = 7f
        val step = cw / n
        if (compact) rr(c, pad, dTop + dockH * 0.12f, pad + cw, h - dockH * 0.18f, dockH * 0.35f, a(Theme.CARD, 0.9f))
        val dr = if (compact) dockH * 0.2f else dockH * (if (labels) 0.22f else 0.27f)
        val dy = if (compact) dTop + dockH * 0.47f else dTop + dockH * (if (labels) 0.4f else 0.48f)
        p.style = Paint.Style.FILL
        var i = 0
        while (i < n) {
            val dx = pad + step * (i + 0.5f)
            p.color = a(Theme.BTN, 1f)
            c.drawCircle(dx, dy, dr, p)
            if (!compact && labels) rr(c, dx - step * 0.18f, dTop + dockH * 0.72f, dx + step * 0.18f, dTop + dockH * 0.8f, u * 0.008f, a(Theme.MUTED, 0.7f))
            i++
        }
    }
}
