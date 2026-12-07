package com.stradaos.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View

/**
 * Tema premium «Aurora» (2.24, Bloque 14, fase 2). Diseño propio de StradaOS: fondo oscuro o claro con un arco de
 * color difuminado (el acento y un violeta) y grano fino, tarjetas translúcidas y barra tipo píldora.
 *
 * Todo se dibuja en código y una sola vez: el fondo se pinta a media resolución en un Bitmap (con el grano ya puesto)
 * y se estira a la pantalla con filtro, así en el Picanto (API 17) no cuesta nada al dibujar cada cuadro. No hay
 * desenfoques en tiempo real: el «difuminado» sale de degradados radiales.
 */
class Aurora private constructor() {
    companion object {
        const val ID = "aurora"

        @JvmField
        val VIOLET = 0xFF7C5CFF.toInt()

        // Colores propios del tema (el resto de StradaOS sigue con su paleta normal: Ajustes, ventanas, etc.)
        @JvmStatic
        fun base(light: Boolean): Int = if (light) 0xFFE6DFEE.toInt() else 0xFF110E17.toInt()

        @JvmStatic
        fun glass(light: Boolean): Int = if (light) 0x8CFFFFFF.toInt() else 0x1FFFFFFF

        @JvmStatic
        fun glassEdge(light: Boolean): Int = if (light) 0xCCFFFFFF.toInt() else 0x26FFFFFF

        // claro: píldora gris translúcida (deja ver el fondo) con íconos oscuros; oscuro: casi negra con íconos claros
        @JvmStatic
        fun pill(light: Boolean): Int = if (light) 0x529C93AD else 0xE01B1724.toInt()

        @JvmStatic
        fun pillEdge(light: Boolean): Int = if (light) 0xA6FFFFFF.toInt() else 0x24FFFFFF

        @JvmStatic
        fun pillIcon(light: Boolean): Int = if (light) 0xFF2A2533.toInt() else 0xFFEDEAF2.toInt()

        /** Opacidad de las teselas del mapa: se alcanza a ver el fondo sin perder la lectura del mapa. */
        @JvmStatic
        fun mapAlpha(light: Boolean): Float = if (light) 0.70f else 0.72f

        /** Botones dentro de las tarjetas translúcidas (anterior/siguiente, fondo de la barrita del mantenimiento). */
        @JvmStatic
        fun soft(light: Boolean): Int = if (light) 0x14000000 else 0x1AFFFFFF

        private var cache: Bitmap? = null
        private var cacheKey: String? = null

        /** Fondo para una pantalla de w×h px. Se guarda: al volver a armar el inicio no se repinta. */
        @JvmStatic
        fun background(w: Int, h: Int, light: Boolean, accent: Int): Bitmap {
            val bw = Math.max(64, w / 2)
            val bh = Math.max(64, h / 2)
            val key = bw.toString() + "x" + bh + ":" + light + ":" + accent
            val hit = cache
            if (hit != null && !hit.isRecycled && key == cacheKey) return hit
            var b: Bitmap
            try {
                b = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            } catch (e: Throwable) {   // poca memoria: un color liso
                b = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                b.eraseColor(base(light))
                return b
            }
            val c = Canvas(b)
            paint(c, bw.toFloat(), bh.toFloat(), light, accent)
            grain(b, light)
            cache = b
            cacheKey = key
            return b
        }

        @JvmStatic
        fun a(color: Int, alpha: Float): Int {
            return (color and 0x00FFFFFF) or (Math.max(0, Math.min(255, (alpha * 255).toInt())) shl 24)
        }

        /** Fondo: base, resplandor del acento arriba a la derecha y el arco (anillo difuminado) que cruza la pantalla. */
        @JvmStatic
        fun paint(c: Canvas, w: Float, h: Float, light: Boolean, accent: Int) {
            c.drawColor(base(light))
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
            val tall = h > w * 1.05f
            val big = Math.max(w, h)
            glow(c, p, w * 0.86f, -h * 0.08f, big * (if (tall) 0.62f else 0.52f), accent, if (light) 0.36f else 0.26f)
            // claro: un resplandor violeta grande detrás de la cabecera (como la referencia), para que el fondo se note
            if (light) glow(c, p, w * (if (tall) 0.45f else 0.55f), h * (if (tall) 0.12f else 0.18f), big * (if (tall) 0.55f else 0.42f), VIOLET, 0.42f)
            // arco: centro fuera de la pantalla, abajo a la izquierda; el anillo pasa por detrás de las tarjetas y el mapa
            val cx = if (tall) -w * 0.35f else w * 0.18f
            val cy = if (tall) h * 0.92f else h * 1.32f
            val R = if (tall) w * 1.55f else big * 0.95f
            p.shader = RadialGradient(cx, cy, R,
                intArrayOf(0, 0, a(VIOLET, if (light) 0.46f else 0.50f), a(accent, if (light) 0.32f else 0.26f), 0),
                floatArrayOf(0f, 0.58f, 0.74f, 0.86f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            glow(c, p, w * 0.04f, h * 0.98f, big * 0.42f, VIOLET, if (light) 0.32f else 0.30f)
            p.shader = null
        }

        private fun glow(c: Canvas, p: Paint, x: Float, y: Float, r: Float, color: Int, alpha: Float) {
            p.shader = RadialGradient(x, y, r, intArrayOf(a(color, alpha), a(color, alpha * 0.45f), 0),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, c.width.toFloat(), c.height.toFloat(), p)
        }

        /** Grano: ruido monocromo de ±amp/2 por píxel (xorshift: rápido y siempre igual). */
        @JvmStatic
        fun grain(b: Bitmap, light: Boolean) {
            grain(b, if (light) 12 else 16)
        }

        /** Grano con la intensidad dada (Faro usa uno más fino). */
        @JvmStatic
        fun grain(b: Bitmap, amp: Int) {
            val w = b.width
            val h = b.height
            val px = IntArray(w)
            var seed = 0x2545F491
            for (y in 0 until h) {
                b.getPixels(px, 0, w, 0, y, w, 1)
                for (x in 0 until w) {
                    seed = seed xor (seed shl 13); seed = seed xor (seed ushr 17); seed = seed xor (seed shl 5)
                    val n = ((((seed ushr 24) and 255) * amp) shr 8) - amp / 2
                    val cc = px[x]
                    val r = clamp(((cc shr 16) and 255) + n)
                    val g = clamp(((cc shr 8) and 255) + n)
                    val bl = clamp((cc and 255) + n)
                    px[x] = 0xFF000000.toInt() or (r shl 16) or (g shl 8) or bl
                }
                b.setPixels(px, 0, w, 0, y, w, 1)
            }
        }

        private fun clamp(v: Int): Int = if (v < 0) 0 else if (v > 255) 255 else v
    }

    /** Botón «Solo mapa»: cuatro esquinas hacia afuera (agrandar el mapa) o hacia adentro (volver a mostrar todo). */
    class Corners(c: Context, color: Int, stroke: Float) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()

        @JvmField
        var inward = false

        init {
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeJoin = Paint.Join.ROUND
            p.color = color
            p.strokeWidth = stroke
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val m = Math.min(w, h)
            val l = (w - m * 0.5f) / 2
            val t = (h - m * 0.5f) / 2
            val r = l + m * 0.5f
            val b = t + m * 0.5f
            val k = m * 0.17f
            path.reset()
            if (!inward) {
                corner(l, t + k, l, t, l + k, t); corner(r - k, t, r, t, r, t + k)
                corner(r, b - k, r, b, r - k, b); corner(l + k, b, l, b, l, b - k)
            } else {
                val cx = (l + r) / 2
                val cy = (t + b) / 2
                val g = m * 0.06f
                corner(cx - g - k, cy - g, cx - g, cy - g, cx - g, cy - g - k)
                corner(cx + g, cy - g - k, cx + g, cy - g, cx + g + k, cy - g)
                corner(cx + g + k, cy + g, cx + g, cy + g, cx + g, cy + g + k)
                corner(cx - g, cy + g + k, cx - g, cy + g, cx - g - k, cy + g)
            }
            c.drawPath(path, p)
        }

        private fun corner(x0: Float, y0: Float, x1: Float, y1: Float, x2: Float, y2: Float) {
            path.moveTo(x0, y0); path.lineTo(x1, y1); path.lineTo(x2, y2)
        }
    }

    /**
     * Miniatura del tema para la galería, en horizontal o vertical y en su versión clara u oscura (no depende del
     * modo actual: se muestran las dos). Sigue las mismas proporciones que buildPremium() en Main.
     */
    class Thumb(c: Context, private val s: Float, @JvmField val portrait: Boolean, @JvmField val light: Boolean) : View(c) {
        @JvmField
        var selected = false

        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        private val path = Path()
        private var bg: Bitmap? = null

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

        private fun glassCard(c: Canvas, l: Float, t: Float, rt: Float, b: Float, rad: Float) {
            rr(c, l, t, rt, b, rad, glass(light))
            p.style = Paint.Style.STROKE
            p.strokeWidth = Math.max(1f, s * 0.8f)
            p.color = glassEdge(light)
            r.set(l, t, rt, b)
            c.drawRoundRect(r, rad, rad, p)
        }

        override fun onDraw(c: Canvas) {
            val wi = width
            val hi = height
            if (wi <= 0 || hi <= 0) return
            val w = wi.toFloat()
            val h = hi.toFloat()
            val u = if (portrait) w else h
            val rad = u * 0.06f
            val cur = bg
            if (cur == null || cur.width != wi || cur.height != hi) {
                try {
                    bg = Bitmap.createBitmap(wi, hi, Bitmap.Config.ARGB_8888)
                    val nb = bg
                    if (nb != null) {
                        paint(Canvas(nb), w, h, light, Theme.RED)
                        grain(nb, light)
                    }
                } catch (e: Throwable) { bg = null }
            }
            // esquinas redondas sin clipPath (en Android 4.1/4.2 con aceleración por GPU no funciona)
            r.set(0f, 0f, w, h)
            val bmp = bg
            if (bmp != null) {
                p.style = Paint.Style.FILL
                p.shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                c.drawRoundRect(r, rad, rad, p)
                p.shader = null
            } else rr(c, 0f, 0f, w, h, rad, base(light))
            val text = if (light) 0xFF1B1722.toInt() else 0xFFF2F3F5.toInt()
            val muted = if (light) 0xFF7A7389.toInt() else 0xFF9A93A8.toInt()
            val pad = w * (if (portrait) 0.035f else 0.022f)
            val gap = u * 0.02f
            val cw = w - 2 * pad
            val crad = u * 0.04f
            // barra de arriba: saludo, íconos y botones
            val hy = h * (if (portrait) 0.022f else 0.035f)
            val hh = u * 0.035f
            rr(c, pad, hy, pad + w * (if (portrait) 0.24f else 0.14f), hy + hh, hh / 2, a(muted, 0.85f))
            p.color = a(text, 0.35f)
            c.drawCircle(w - pad - hh * 0.6f, hy + hh / 2, hh * 0.75f, p)
            c.drawCircle(w - pad - hh * 2.4f, hy + hh / 2, hh * 0.75f, p)
            val top = hy + hh + gap * 1.6f
            val pillH = if (portrait) w * 0.09f else h * 0.11f
            val pillY = h - pad - pillH
            val mapB = pillY - gap
            val mapY: Float
            if (!portrait) {
                val hhd = h * 0.25f
                val wW = cw * 0.184f
                val wx = pad + cw - 3 * wW - 2 * gap
                clock(c, pad + cw * 0.02f, top, wx - gap - pad, hhd, text)
                for (i in 0 until 3) widget(c, wx + i.toFloat() * (wW + gap), top, wW, hhd, crad, i, text, muted)
                mapY = top + hhd + gap
            } else {
                val clockH = h * 0.075f
                clock(c, pad + cw * 0.03f, top, cw * 0.6f, clockH, text)
                val wy = top + clockH + gap
                val wh = h * 0.135f
                val wW = (cw - 2 * gap) / 3
                for (i in 0 until 3) widget(c, pad + i.toFloat() * (wW + gap), wy, wW, wh, crad, i, text, muted)
                mapY = wy + wh + gap
            }
            map(c, pad, mapY, pad + cw, mapB, crad, u)
            // barra tipo píldora con íconos sin círculos
            val pw = cw * (if (portrait) 0.78f else 0.52f)
            val px = (w - pw) / 2
            rr(c, px, pillY, px + pw, pillY + pillH, pillH / 2, pill(light))
            p.style = Paint.Style.STROKE
            p.strokeWidth = Math.max(1f, s * 0.8f)
            p.color = pillEdge(light)
            r.set(px, pillY, px + pw, pillY + pillH)
            c.drawRoundRect(r, pillH / 2, pillH / 2, p)
            p.style = Paint.Style.FILL
            p.color = a(pillIcon(light), 0.9f)
            for (i in 0 until 7) {
                val ix = px + pw * (i.toFloat() + 0.5f) / 7f
                c.drawCircle(ix, pillY + pillH / 2, pillH * 0.16f, p)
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

        /** Hora grande y la fecha en el color de acento. */
        private fun clock(c: Canvas, x: Float, y: Float, w: Float, hh: Float, text: Int) {
            val th = Math.min(hh * 0.30f, w * 0.16f)
            val ty = y + hh * 0.5f - th * 0.8f
            rr(c, x, ty, x + w * 0.62f, ty + th, th * 0.3f, a(text, 0.92f))
            rr(c, x, ty + th * 1.35f, x + w * 0.45f, ty + th * 1.75f, th * 0.2f, a(Theme.RED, 0.9f))
        }

        /** 0 música (carátula y controles), 1 vehículo (velocidad y mantenimiento), 2 clima. */
        private fun widget(c: Canvas, x: Float, y: Float, w: Float, hh: Float, rad: Float, kind: Int, text: Int, muted: Int) {
            glassCard(c, x, y, x + w, y + hh, rad)
            val m = w * 0.1f
            rr(c, x + m, y + m, x + m + w * 0.32f, y + m + hh * 0.06f, hh * 0.03f, a(muted, 0.8f))
            if (kind == 0) {
                val asz = Math.min(w * 0.36f, hh * 0.38f)
                p.shader = null
                rr(c, x + m, y + hh * 0.25f, x + m + asz, y + hh * 0.25f + asz, asz * 0.18f, a(Theme.RED, 0.85f))
                rr(c, x + m * 1.6f + asz, y + hh * 0.30f, x + w - m, y + hh * 0.30f + hh * 0.07f, hh * 0.035f, a(text, 0.85f))
                rr(c, x + m * 1.6f + asz, y + hh * 0.43f, x + w - m * 2, y + hh * 0.43f + hh * 0.05f, hh * 0.025f, a(muted, 0.8f))
                val cy = y + hh * 0.80f
                p.style = Paint.Style.FILL
                p.color = a(text, 0.7f)
                c.drawCircle(x + w * 0.28f, cy, hh * 0.045f, p)
                c.drawCircle(x + w * 0.72f, cy, hh * 0.045f, p)
                p.color = Theme.RED
                c.drawCircle(x + w * 0.5f, cy, hh * 0.08f, p)
            } else if (kind == 1) {
                rr(c, x + m, y + hh * 0.30f, x + w * 0.55f, y + hh * 0.30f + hh * 0.2f, hh * 0.04f, a(text, 0.9f))
                rr(c, x + m, y + hh * 0.68f, x + w - m, y + hh * 0.86f, hh * 0.06f, soft(light))
                rr(c, x + m * 1.4f, y + hh * 0.80f, x + w * 0.6f, y + hh * 0.83f, hh * 0.015f, 0xFF2DBE6C.toInt())
            } else {
                p.style = Paint.Style.FILL
                p.color = a(text, 0.75f)
                c.drawCircle(x + w * 0.5f, y + hh * 0.42f, Math.min(w, hh) * 0.13f, p)
                rr(c, x + w * 0.3f, y + hh * 0.66f, x + w * 0.7f, y + hh * 0.66f + hh * 0.08f, hh * 0.04f, a(text, 0.9f))
                rr(c, x + w * 0.25f, y + hh * 0.80f, x + w * 0.75f, y + hh * 0.80f + hh * 0.05f, hh * 0.025f, a(muted, 0.8f))
            }
        }

        private fun map(c: Canvas, l: Float, t: Float, rt: Float, b: Float, crad: Float, u: Float) {
            val mapBg = if (light) 0xD6EDE9F1.toInt() else 0xDB1F1B29.toInt()
            val road = if (light) 0xFFFFFFFF.toInt() else 0xFF3A3448.toInt()
            rr(c, l, t, rt, b, crad, mapBg)
            val mw = rt - l
            val mh = b - t
            c.save()
            c.clipRect(l, t, rt, b)
            p.shader = null
            p.style = Paint.Style.STROKE
            p.strokeWidth = Math.max(1.5f, u * 0.016f)
            p.color = road
            for (i in 1 until 4) c.drawLine(l, t + mh * i / 4f, rt, t + mh * i / 4f - mh * 0.15f, p)
            for (i in 1 until 6) c.drawLine(l + mw * i / 6f, t, l + mw * i / 6f + mw * 0.05f, b, p)
            p.color = a(Theme.RED, 0.75f)
            p.strokeWidth = Math.max(2f, u * 0.026f)
            c.drawLine(l + mw * 0.25f, b, l + mw * 0.7f, t, p)
            c.restore()
            val ax = l + mw * 0.47f
            val ay = t + mh * 0.55f
            val asz = u * 0.04f
            path.reset()
            path.moveTo(ax, ay - asz)
            path.lineTo(ax + asz * 0.75f, ay + asz)
            path.lineTo(ax, ay + asz * 0.45f)
            path.lineTo(ax - asz * 0.75f, ay + asz)
            path.close()
            p.style = Paint.Style.FILL
            p.color = Theme.RED
            c.drawPath(path, p)
            // botón de «solo mapa» y del navegador
            p.color = if (light) 0xE6FFFFFF.toInt() else 0xE02A2533.toInt()
            val m = u * 0.03f
            val br = u * 0.035f
            c.drawCircle(rt - m - br, b - m - br, br, p)
        }
    }
}
