package com.stradaos.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View

/**
 * Tema premium «Premium Cards» (Bloque 25, 2.39). Tarjetas sobrias en tres columnas sobre un fondo casi negro (o gris
 * claro con tarjetas blancas y sombra suave en el modo claro), con el color de acento de cada usuario.
 *
 * Horizontal: el reproductor alto a la izquierda (se esconde deslizándolo hacia la izquierda y el mapa se agranda),
 * el mapa en el centro con la ciudad arriba, y a la derecha la hora en grande con la fecha, el clima con los próximos
 * días y el próximo mantenimiento con tres accesos a apps. La barra de apps va abajo, a la izquierda o a la derecha
 * (a los costados, las tarjetas llegan hasta abajo). Vertical: el mapa con el reproductor arriba y debajo las tarjetas.
 *
 * Reusa las piezas de Faro (tarjeta con sombra, íconos de trazo, línea de tiempo, buscador del mapa): Faro pregunta a
 * {@link Prem#cards()} para devolver los colores de este tema. El fondo se pinta una vez (Picanto: Android 4.2).
 */
class Cards private constructor() {
    companion object {
        const val ID = "cards"

        // ── colores (oscuro / claro) ──
        @JvmStatic
        fun base(l: Boolean): Int = if (l) 0xFFE8EAED.toInt() else 0xFF0D0E10.toInt()

        @JvmStatic
        fun glass(l: Boolean): Int = if (l) 0xFFFFFFFF.toInt() else 0xFF1A1B1E.toInt()

        @JvmStatic
        fun glassEdge(l: Boolean): Int = if (l) 0xFFFFFFFF.toInt() else 0x12FFFFFF

        @JvmStatic
        fun pill(l: Boolean): Int = if (l) 0xF7FFFFFF.toInt() else 0xF01A1B1E.toInt()

        @JvmStatic
        fun pillEdge(l: Boolean): Int = if (l) 0xFFFFFFFF.toInt() else 0x14FFFFFF

        @JvmStatic
        fun pillIcon(l: Boolean): Int = if (l) 0xFF1E2024.toInt() else 0xFFE9EAEC.toInt()

        @JvmStatic
        fun soft(l: Boolean): Int = if (l) 0x0D000000 else 0x12FFFFFF

        @JvmStatic
        fun tile(l: Boolean): Int = if (l) 0xFFF1F2F4.toInt() else 0xFF25262A.toInt()

        @JvmStatic
        fun track(l: Boolean): Int = if (l) 0xFFDCDFE3.toInt() else 0xFF33353A.toInt()

        /** Franja de la barra de apps cuando va a un costado (como la barra lateral de la referencia). */
        @JvmStatic
        fun rail(l: Boolean): Int = if (l) 0xFFF8F9FA.toInt() else 0xFF141518.toInt()

        @JvmStatic
        fun railEdge(l: Boolean): Int = if (l) 0x14000000 else 0x0FFFFFFF

        // ── fondo ──

        /** Casi plano: la base con una luz muy suave arriba al centro y las esquinas un poco más oscuras. */
        @JvmStatic
        fun paint(c: Canvas, w: Float, h: Float, light: Boolean, accent: Int) {
            c.drawColor(base(light))
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
            val u = Math.max(w, h)
            val glow = if (light) 0xFFFFFFFF.toInt() else 0xFF2A2C31.toInt()
            p.shader = RadialGradient(w * 0.5f, -h * 0.15f, u * 0.75f,
                intArrayOf(Aurora.a(glow, if (light) 0.55f else 0.55f), Aurora.a(glow, if (light) 0.18f else 0.16f), Aurora.a(glow, 0f)),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            // una pizca del acento abajo a la izquierda (casi no se nota: da profundidad sin competir con las tarjetas)
            p.shader = RadialGradient(0f, h, u * 0.55f,
                intArrayOf(Aurora.a(accent, if (light) 0.06f else 0.07f), Aurora.a(accent, 0f)), null, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            val dark = if (light) 0xFF8C93A0.toInt() else 0xFF000000.toInt()
            p.shader = RadialGradient(w * 0.5f, h * 0.45f, u * 0.72f,
                intArrayOf(Aurora.a(dark, 0f), Aurora.a(dark, 0f), Aurora.a(dark, if (light) 0.10f else 0.35f)),
                floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
        }

        @JvmStatic
        fun grain(light: Boolean): Int = if (light) 4 else 6
    }

    /**
     * Sombra y fondo de la tarjeta del mapa (modo claro) que siguen el borde izquierdo del mapa mientras el reproductor
     * entra o sale: el borde se mueve con {@link #setInset} sin rearmar nada.
     */
    class MapShadow(c: Context, light: Boolean, radiusPx: Float, marginPx: Float, scale: Float) : View(c) {
        private val card = Faro.Card(light, radiusPx, marginPx, scale)
        private var inset = 0f
        private var right = false

        /** right: el reproductor está a la derecha (2.42) y la sombra se recorta por ese lado. */
        fun setInset(px: Float, right: Boolean) {
            if (px == inset && right == this.right) return
            inset = px
            this.right = right
            invalidate()
        }

        override fun onDraw(c: Canvas) {
            if (right) card.setBounds(0, 0, width - Math.round(inset), height)
            else card.setBounds(Math.round(inset), 0, width, height)
            card.draw(c)
        }
    }

    /** Parlante de trazo fino para el volumen (sin PNG nuevos). */
    class Speaker(c: Context, color: Int) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        private val o = RectF()

        init {
            p.color = color
            p.strokeCap = Paint.Cap.ROUND
            p.strokeJoin = Paint.Join.ROUND
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val k = Math.min(w, h) / 24f
            c.save()
            c.translate((w - 24 * k) / 2, (h - 24 * k) / 2)
            path.reset()
            path.moveTo(4 * k, 9.5f * k)
            path.lineTo(7.5f * k, 9.5f * k)
            path.lineTo(12 * k, 5.5f * k)
            path.lineTo(12 * k, 18.5f * k)
            path.lineTo(7.5f * k, 14.5f * k)
            path.lineTo(4 * k, 14.5f * k)
            path.close()
            p.style = Paint.Style.FILL
            c.drawPath(path, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1.6f * k
            o.set(10.5f * k, 8.5f * k, 17.5f * k, 15.5f * k)
            c.drawArc(o, -50f, 100f, false, p)
            o.set(9 * k, 5 * k, 21 * k, 19 * k)
            c.drawArc(o, -50f, 100f, false, p)
            c.restore()
        }
    }

    // ── miniatura para la galería ──

    /** Miniatura de la galería con la misma distribución que buildCards en Main. */
    class Thumb(c: Context, private val s: Float, @JvmField val portrait: Boolean, @JvmField val light: Boolean) : View(c) {
        @JvmField
        var selected = false

        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()

        override fun onMeasure(wSpec: Int, hSpec: Int) {
            val w = MeasureSpec.getSize(wSpec)
            setMeasuredDimension(w, (w * (if (portrait) 1.42f else 0.586f)).toInt())
        }

        private fun rr(c: Canvas, l: Float, t: Float, rt: Float, b: Float, rad: Float, color: Int) {
            p.style = Paint.Style.FILL
            p.shader = null
            p.color = color
            r.set(l, t, rt, b)
            c.drawRoundRect(r, rad, rad, p)
        }

        private fun card(c: Canvas, l: Float, t: Float, rt: Float, b: Float, rad: Float) {
            if (light) rr(c, l, t + rad * 0.2f, rt, b + rad * 0.3f, rad, 0x121C2230)
            rr(c, l, t, rt, b, rad, glass(light))
            if (!light) {
                p.style = Paint.Style.STROKE
                p.strokeWidth = Math.max(1f, s * 0.6f)
                p.color = glassEdge(false)
                r.set(l, t, rt, b)
                c.drawRoundRect(r, rad, rad, p)
            }
        }

        override fun onDraw(c: Canvas) {
            val wi = width
            val hi = height
            if (wi <= 0 || hi <= 0) return
            val w = wi.toFloat()
            val h = hi.toFloat()
            val u = if (portrait) w else h
            val rad = u * 0.06f
            val crad = u * 0.035f
            rr(c, 0f, 0f, w, h, rad, base(light))
            val text = if (light) 0xFF15171B.toInt() else 0xFFF2F3F5.toInt()
            val muted = if (light) 0xFF7A7F88.toInt() else 0xFF7E838C.toInt()
            val acc = Theme.RED
            val pad = u * 0.035f
            val gap = u * 0.026f
            val topH = u * 0.075f
            // barra de arriba: el logo al centro, los íconos a la derecha
            rr(c, w / 2f - u * 0.06f, pad + topH * 0.2f, w / 2f + u * 0.06f, pad + topH * 0.55f, u * 0.01f, Aurora.a(text, 0.8f))
            for (i in 0 until 3) {
                p.color = Aurora.a(muted, 0.9f)
                c.drawCircle(w - pad - u * 0.02f - i.toFloat() * u * 0.045f, pad + topH * 0.38f, u * 0.011f, p)
            }
            val top = pad + topH
            if (!portrait) {
                val dockH = u * 0.13f
                val dockY = h - pad - dockH
                val bottom = dockY - gap
                val cw = (w - 2 * pad - 2 * gap) / 3f
                val px = pad
                val mx = pad + cw + gap
                val rx = mx + cw + gap
                player(c, px, top, cw, bottom - top, crad, text, muted, acc)
                map(c, mx, top, cw, bottom - top, crad, muted, acc)
                val ch = (bottom - top - 2 * gap)
                clock(c, rx, top, cw, ch * 0.3f, crad, text, muted)
                weather(c, rx, top + ch * 0.3f + gap, cw, ch * 0.37f, crad, text, muted)
                maint(c, rx, top + ch * 0.67f + 2 * gap, cw, ch * 0.33f, crad, text, muted, acc)
                dock(c, pad, dockY, w - 2 * pad, dockH, text)
            } else {
                val dockH = u * 0.13f
                val dockY = h - pad - dockH
                val mh = h * 0.40f
                val mapTop = top
                val rowY = mapTop + mh + gap
                val pw = (w - 2 * pad) * 0.45f
                map(c, pad, mapTop, w - 2 * pad, mh, crad, muted, acc)
                player(c, pad, mapTop, pw, mh, crad, text, muted, acc)
                val rowH = (dockY - gap - rowY - gap) * 0.55f
                val cw = (w - 2 * pad - gap) / 2f
                clock(c, pad, rowY, cw, rowH, crad, text, muted)
                weather(c, pad + cw + gap, rowY, cw, rowH, crad, text, muted)
                maint(c, pad, rowY + rowH + gap, w - 2 * pad, dockY - gap - rowY - rowH - gap, crad, text, muted, acc)
                dock(c, pad, dockY, w - 2 * pad, dockH, text)
            }
            if (selected) {
                p.shader = null
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2.5f * s
                p.color = Theme.RED
                r.set(1.25f * s, 1.25f * s, w - 1.25f * s, h - 1.25f * s)
                c.drawRoundRect(r, rad, rad, p)
            }
        }

        private fun player(c: Canvas, x: Float, y: Float, w: Float, hh: Float, rad: Float, text: Int, muted: Int, acc: Int) {
            card(c, x, y, x + w, y + hh, rad)
            val a = Math.min(w * 0.62f, hh * 0.42f)
            val ax = x + (w - a) / 2
            val ay = y + hh * 0.08f
            rr(c, ax, ay, ax + a, ay + a, a * 0.1f, if (light) 0xFFD9DCE1.toInt() else 0xFF34363C.toInt())
            var ly = ay + a + hh * 0.08f
            val lw = w * 0.5f
            rr(c, x + (w - lw) / 2, ly, x + (w + lw) / 2, ly + hh * 0.025f, hh * 0.012f, Aurora.a(muted, 0.6f))
            ly += hh * 0.08f
            p.color = text
            for (i in -1..1) c.drawCircle(x + w / 2 + i.toFloat() * w * 0.22f, ly, (if (i == 0) 0.045f else 0.03f) * w, p)
            ly += hh * 0.09f
            val bx0 = x + w * 0.14f
            val bx1 = x + w * 0.86f
            rr(c, bx0, ly, bx1, ly + hh * 0.012f, hh * 0.006f, Aurora.a(muted, 0.4f))
            rr(c, bx0, ly, bx0 + (bx1 - bx0) * 0.55f, ly + hh * 0.012f, hh * 0.006f, acc)
            ly += hh * 0.07f
            val tw = w * 0.4f
            rr(c, x + (w - tw) / 2, ly, x + (w + tw) / 2, ly + hh * 0.035f, hh * 0.015f, Aurora.a(text, 0.85f))
        }

        private fun map(c: Canvas, x: Float, y: Float, w: Float, hh: Float, rad: Float, muted: Int, acc: Int) {
            card(c, x, y, x + w, y + hh, rad)
            p.shader = null
            p.style = Paint.Style.STROKE
            p.strokeWidth = Math.max(1f, s * 0.7f)
            p.color = Aurora.a(muted, 0.35f)
            c.save()
            c.clipRect(x, y, x + w, y + hh)
            for (i in 1 until 6) {
                c.drawLine(x, y + hh * (i.toFloat() / 6f), x + w, y + hh * (i.toFloat() / 6f + 0.08f), p)
                c.drawLine(x + w * (i.toFloat() / 5f), y, x + w * (i.toFloat() / 5f - 0.1f), y + hh, p)
            }
            val route = Path()
            route.moveTo(x + w * 0.45f, y + hh * 0.86f)
            route.lineTo(x + w * 0.42f, y + hh * 0.6f)
            route.lineTo(x + w * 0.5f, y + hh * 0.42f)
            route.lineTo(x + w * 0.46f, y + hh * 0.3f)
            route.lineTo(x + w * 0.7f, y + hh * 0.22f)
            p.strokeWidth = Math.max(1.5f, u() * 0.012f)
            p.color = acc
            c.drawPath(route, p)
            c.restore()
            p.style = Paint.Style.FILL
            rr(c, x + w * 0.08f, y + hh * 0.06f, x + w * 0.55f, y + hh * 0.06f + u() * 0.03f, u() * 0.01f, Aurora.a(if (light) 0xFF15171B.toInt() else 0xFFF2F3F5.toInt(), 0.8f))
        }

        private fun u(): Float = if (portrait) width.toFloat() else height.toFloat()

        private fun clock(c: Canvas, x: Float, y: Float, w: Float, hh: Float, rad: Float, text: Int, muted: Int) {
            card(c, x, y, x + w, y + hh, rad)
            val th = hh * 0.38f
            val tw = w * 0.62f
            rr(c, x + w * 0.09f, y + hh * 0.2f, x + w * 0.09f + tw, y + hh * 0.2f + th, th * 0.18f, Aurora.a(text, 0.9f))
            rr(c, x + w * 0.09f, y + hh * 0.68f, x + w * 0.5f, y + hh * 0.68f + hh * 0.1f, hh * 0.05f, Aurora.a(muted, 0.7f))
        }

        private fun weather(c: Canvas, x: Float, y: Float, w: Float, hh: Float, rad: Float, text: Int, muted: Int) {
            card(c, x, y, x + w, y + hh, rad)
            rr(c, x + w * 0.09f, y + hh * 0.4f, x + w * 0.38f, y + hh * 0.62f, hh * 0.05f, Aurora.a(text, 0.9f))
            p.color = Aurora.a(text, 0.85f)
            p.style = Paint.Style.STROKE
            p.strokeWidth = Math.max(1f, s * 0.8f)
            c.drawCircle(x + w * 0.72f, y + hh * 0.28f, hh * 0.12f, p)
            p.style = Paint.Style.FILL
            for (i in 0 until 3)
                rr(c, x + w * 0.58f, y + hh * (0.52f + i.toFloat() * 0.13f), x + w * 0.88f, y + hh * (0.52f + i.toFloat() * 0.13f) + hh * 0.05f, hh * 0.025f, Aurora.a(muted, 0.6f))
        }

        private fun maint(c: Canvas, x: Float, y: Float, w: Float, hh: Float, rad: Float, text: Int, muted: Int, acc: Int) {
            card(c, x, y, x + w, y + hh, rad)
            val b = hh * 0.34f
            val bx = x + w * 0.07f
            val by = y + hh * 0.12f
            rr(c, bx, by, bx + b, by + b, b * 0.3f, tile(light))
            rr(c, bx + b * 1.3f, by + b * 0.15f, x + w * 0.7f, by + b * 0.4f, b * 0.12f, Aurora.a(text, 0.8f))
            rr(c, bx + b * 1.3f, by + b * 0.6f, x + w * 0.55f, by + b * 0.8f, b * 0.1f, acc)
            val sz = Math.min(hh * 0.36f, (w - w * 0.14f) / 3.6f)
            val sy = y + hh - hh * 0.1f - sz
            for (i in 0 until 3) {
                val sx = x + w * 0.07f + i.toFloat() * (sz + (w * 0.86f - 3 * sz) / 2f)
                rr(c, sx, sy, sx + sz, sy + sz, sz * 0.25f, tile(light))
                p.color = Aurora.a(muted, 0.9f)
                p.strokeWidth = Math.max(1f, s * 0.8f)
                p.style = Paint.Style.STROKE
                c.drawLine(sx + sz * 0.35f, sy + sz / 2, sx + sz * 0.65f, sy + sz / 2, p)
                c.drawLine(sx + sz / 2, sy + sz * 0.35f, sx + sz / 2, sy + sz * 0.65f, p)
                p.style = Paint.Style.FILL
            }
        }

        private fun dock(c: Canvas, x: Float, y: Float, w: Float, hh: Float, text: Int) {
            val n = 6
            val d = hh * 0.42f
            val nf = n.toFloat()
            for (i in 0 until n) {
                val cx = x + w * (i.toFloat() + 0.5f) / nf
                val cy = y + hh * 0.42f
                p.style = Paint.Style.STROKE
                p.strokeWidth = Math.max(1f, d * 0.12f)
                p.color = Aurora.a(text, 0.85f)
                c.drawCircle(cx, cy, d * 0.4f, p)
                p.style = Paint.Style.FILL
                rr(c, cx - d * 0.5f, cy + d * 0.7f, cx + d * 0.5f, cy + d * 0.85f, d * 0.08f, Aurora.a(text, 0.4f))
            }
        }
    }
}
