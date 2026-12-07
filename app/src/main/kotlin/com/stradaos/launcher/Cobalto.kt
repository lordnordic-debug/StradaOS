package com.stradaos.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.view.View

/**
 * Tema premium «Cobalto» (2.24, Bloque 14). Diseño propio de StradaOS en azul noche: tres columnas en horizontal
 * (mapa que se difumina hasta la tarjeta del reproductor, reproductor con la carátula redonda y tarjeta del vehículo
 * con el velocímetro arriba, el auto en el medio y el mantenimiento abajo) y la barra de apps abajo. En vertical: el
 * mapa arriba (se difumina hacia las tarjetas), reproductor y vehículo lado a lado y la barra.
 *
 * Igual que Aurora: el fondo se pinta una sola vez a media resolución (Aurora.background lo guarda), sin desenfoques
 * en tiempo real. Usa el resto de la maquinaria de Aurora (barra de arriba, «Solo mapa», transiciones).
 */
class Cobalto private constructor() {
    companion object {
        const val ID = "cobalto"

        @JvmField
        val BLUE = 0xFF3D7BFF.toInt()

        @JvmField
        val ICE = 0xFF8FD3FF.toInt()

        @JvmStatic
        fun base(light: Boolean): Int = if (light) 0xFFE6ECF6.toInt() else 0xFF060B18.toInt()

        // tarjetas: vidrio azul con el borde de arriba un poco más claro (degradado vertical)
        @JvmStatic
        fun glassTop(light: Boolean): Int = if (light) 0xD9FFFFFF.toInt() else 0x6E2D4C88

        @JvmStatic
        fun glassBottom(light: Boolean): Int = if (light) 0x99E4ECFA.toInt() else 0x4A0F1E44

        @JvmStatic
        fun glassEdge(light: Boolean): Int = if (light) 0xE6FFFFFF.toInt() else 0x4D6E9BFF

        @JvmStatic
        fun pill(light: Boolean): Int = if (light) 0x4D8FA3C7 else 0xE60A1328.toInt()

        @JvmStatic
        fun pillEdge(light: Boolean): Int = if (light) 0xB3FFFFFF.toInt() else 0x4D6E9BFF

        @JvmStatic
        fun pillIcon(light: Boolean): Int = if (light) 0xFF1C2740.toInt() else 0xFFE4ECFF.toInt()

        @JvmStatic
        fun soft(light: Boolean): Int = if (light) 0x14000000 else 0x1F8FB4FF

        // el mapa casi transparente: domina el color del tema y se leen las calles (como la referencia)
        @JvmStatic
        fun mapAlpha(light: Boolean): Float = if (light) 0.50f else 0.45f

        /** Fondo: azul noche con un resplandor detrás de las tarjetas y un reflejo suave abajo, como un piso brillante. */
        @JvmStatic
        fun paint(c: Canvas, w: Float, h: Float, light: Boolean, accent: Int) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
            val tall = h > w * 1.05f
            val big = Math.max(w, h)
            p.shader = LinearGradient(0f, 0f, 0f, h,
                if (light) intArrayOf(0xFFF1F5FC.toInt(), 0xFFE2E9F5.toInt(), 0xFFD5DFEF.toInt())
                else intArrayOf(0xFF0C1834.toInt(), 0xFF070D1F.toInt(), 0xFF04070F.toInt()),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            glow(c, p, w * (if (tall) 0.5f else 0.68f), h * (if (tall) 0.62f else 0.28f), big * 0.55f, BLUE, if (light) 0.20f else 0.34f)
            glow(c, p, w * (if (tall) 0.15f else 0.12f), h * (if (tall) 0.18f else 0.30f), big * 0.40f, ICE, if (light) 0.16f else 0.14f)
            // reflejo: una franja clara muy suave cerca de la barra de apps
            val ry = h * (if (tall) 0.90f else 0.86f)
            p.shader = LinearGradient(0f, ry - h * 0.08f, 0f, ry + h * 0.08f,
                intArrayOf(0, Aurora.a(if (light) 0xFFFFFFFF.toInt() else ICE, if (light) 0.55f else 0.10f), 0), null, Shader.TileMode.CLAMP)
            c.drawRect(0f, ry - h * 0.08f, w, ry + h * 0.08f, p)
            p.shader = null
        }

        private fun glow(c: Canvas, p: Paint, x: Float, y: Float, r: Float, color: Int, alpha: Float) {
            p.shader = RadialGradient(x, y, r, intArrayOf(Aurora.a(color, alpha), Aurora.a(color, alpha * 0.4f), 0),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, c.width.toFloat(), c.height.toFloat(), p)
        }

        /**
         * Forma de las tarjetas (como la referencia): el borde izquierdo inclinado (baja hacia la derecha, sk) con las
         * esquinas de ese lado bien redondeadas; el lado derecho recto, casi sin redondear (se difumina y no lleva línea).
         */
        @JvmStatic
        fun shape(l: Float, t: Float, r: Float, b: Float, sk: Float, rad: Float): Path {
            val xs = floatArrayOf(l, r, r, l + sk)
            val ys = floatArrayOf(t, t, b, b)
            val rr = floatArrayOf(rad, rad * 0.3f, rad * 0.3f, rad)
            val p = Path()
            for (i in 0 until 4) {
                val px = xs[(i + 3) % 4]
                val py = ys[(i + 3) % 4]
                val cx = xs[i]
                val cy = ys[i]
                val nx = xs[(i + 1) % 4]
                val ny = ys[(i + 1) % 4]
                val d1 = Math.hypot((cx - px).toDouble(), (cy - py).toDouble()).toFloat()
                val d2 = Math.hypot((nx - cx).toDouble(), (ny - cy).toDouble()).toFloat()
                val k1 = Math.min(rr[i], d1 / 2) / d1
                val k2 = Math.min(rr[i], d2 / 2) / d2
                val ax = cx + (px - cx) * k1
                val ay = cy + (py - cy) * k1
                val bx = cx + (nx - cx) * k2
                val by = cy + (ny - cy) * k2
                if (i == 0) p.moveTo(ax, ay) else p.lineTo(ax, ay)
                p.quadTo(cx, cy, bx, by)
            }
            p.close()
            return p
        }

        /** Solo el lado inclinado (con sus dos esquinas y un tramo de arriba y de abajo): ahí va la línea de la tarjeta. */
        @JvmStatic
        fun edge(l: Float, t: Float, r: Float, b: Float, sk: Float, rad: Float): Path {
            val w = r - l
            val len = Math.hypot(sk.toDouble(), (b - t).toDouble()).toFloat()
            val k = Math.min(rad, len / 2) / len
            val p = Path()
            p.moveTo(l + w * 0.6f, t)
            p.lineTo(l + rad, t)
            p.quadTo(l, t, l + sk * k, t + (b - t) * k)
            p.lineTo(l + sk - sk * k, b - (b - t) * k)
            p.quadTo(l + sk, b, l + sk + rad, b)
            p.lineTo(l + sk + w * 0.6f, b)
            return p
        }

        /** Fondo de la tarjeta: vidrio azul que se difumina hacia la derecha, línea solo en el lado inclinado y, en oscuro,
         *  el brillo de luz en las dos esquinas redondeadas. */
        /** Recuadro donde está el dibujo en una foto con fondo transparente (para que el auto llegue de verdad al borde). */
        @JvmStatic
        fun trim(b: Bitmap): Rect {
            val w = b.width
            val h = b.height
            var minX = w
            var minY = h
            var maxX = -1
            var maxY = -1
            val row = IntArray(w)
            for (y in 0 until h step 2) {
                b.getPixels(row, 0, w, 0, y, w, 1)
                for (x in 0 until w step 2) {
                    if ((row[x] ushr 24) > 24) {
                        if (x < minX) minX = x
                        if (x > maxX) maxX = x
                        if (y < minY) minY = y
                        if (y > maxY) maxY = y
                    }
                }
            }
            if (maxX < minX || maxY < minY) return Rect(0, 0, w, h)
            return Rect(minX, minY, Math.min(w, maxX + 2), Math.min(h, maxY + 2))
        }
    }

    class SkewCard(private val light: Boolean, private val rad: Float, private val sk: Float, stroke: Float) :
        android.graphics.drawable.Drawable() {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val line = Paint(Paint.ANTI_ALIAS_FLAG)
        private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
        private val halo = Paint(Paint.ANTI_ALIAS_FLAG)
        private val stroke: Float = Math.max(1f, stroke)
        private var path: Path? = null
        private var side: Path? = null
        private var g1x = 0f
        private var g1y = 0f
        private var g2x = 0f
        private var g2y = 0f
        private var gr = 0f
        private var g1: Shader? = null
        private var g2: Shader? = null
        private var h1: Shader? = null
        private var h2: Shader? = null

        init {
            for (p in arrayOf(line, glow, halo)) {
                p.style = Paint.Style.STROKE
                p.strokeCap = Paint.Cap.ROUND
            }
            line.strokeWidth = this.stroke
            glow.strokeWidth = this.stroke * 2f
            halo.strokeWidth = this.stroke * 8f
        }

        override fun onBoundsChange(b: Rect) {
            val e = stroke * 4
            val l = b.left.toFloat() + e
            val t = b.top.toFloat() + e
            val r = b.right.toFloat()
            val bt = b.bottom.toFloat() - e
            val w = r - l
            path = shape(l, t, r, bt, sk, rad)
            side = edge(l, t, r, bt, sk, rad)
            val top = glassTop(light)
            val bot = glassBottom(light)
            fill.shader = LinearGradient(l, t, r, bt * 0.4f + t * 0.6f,
                intArrayOf(top, bot, (bot and 0x00FFFFFF) or (((((bot ushr 24) * 30) / 100)) shl 24), bot and 0x00FFFFFF),
                floatArrayOf(0f, 0.55f, 0.85f, 1f), Shader.TileMode.CLAMP)
            val ec = glassEdge(light)
            line.shader = LinearGradient(l + sk, 0f, l + w * 0.62f, 0f, ec, ec and 0x00FFFFFF, Shader.TileMode.CLAMP)
            // brillo en las esquinas redondeadas (arriba a la izquierda y abajo, donde termina el lado inclinado)
            g1x = l + rad * 0.3f; g1y = t + rad * 0.3f
            g2x = l + sk + rad * 0.3f; g2y = bt - rad * 0.3f
            gr = rad * 2.6f
            val hot = if (light) 0xCCFFFFFF.toInt() else 0xF2D6ECFF.toInt()
            val mid = if (light) 0x40FFFFFF else 0x807FB6FF.toInt()
            val soft = if (light) 0x30FFFFFF else 0x557FB6FF
            g1 = RadialGradient(g1x, g1y, gr, intArrayOf(hot, mid, 0), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            g2 = RadialGradient(g2x, g2y, gr, intArrayOf(hot, mid, 0), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            h1 = RadialGradient(g1x, g1y, gr * 0.8f, intArrayOf(soft, 0), null, Shader.TileMode.CLAMP)
            h2 = RadialGradient(g2x, g2y, gr * 0.8f, intArrayOf(soft, 0), null, Shader.TileMode.CLAMP)
        }

        override fun draw(c: Canvas) {
            val pth = path ?: return
            val sd = side ?: return
            c.drawPath(pth, fill)
            c.drawPath(sd, line)
            if (!light) {   // en oscuro: la luz que se ve en las puntas redondeadas
                halo.shader = h1; c.drawPath(sd, halo)
                halo.shader = h2; c.drawPath(sd, halo)
                glow.shader = g1; c.drawPath(sd, glow)
                glow.shader = g2; c.drawPath(sd, glow)
            }
        }

        override fun setAlpha(a: Int) { }
        override fun setColorFilter(f: android.graphics.ColorFilter?) { }
        override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
    }

    /**
     * La foto recortada (fondo transparente) de Tu vehículo, completa y centrada en su recuadro, como en el inicio de
     * siempre, con una sombra suave en el piso. Se quita el margen transparente de la foto para que el auto llene el
     * recuadro sin cortarse. Se compone una vez en un Bitmap.
     */
    class CarFit(c: Context, private val car: Bitmap?) : View(c) {
        private var out: Bitmap? = null

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            out?.recycle()
            out = null
            val src0 = car
            if (w <= 0 || h <= 0 || src0 == null) return
            val bmp: Bitmap
            try {
                bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            } catch (e: Throwable) { return }
            out = bmp
            val c = Canvas(bmp)
            val src = trim(src0)
            val wf = w.toFloat()
            val hf = h.toFloat()
            val k = Math.min(wf * 0.96f / Math.max(1, src.width()).toFloat(), hf * 0.90f / Math.max(1, src.height()).toFloat())
            val cw = src.width().toFloat() * k
            val ch = src.height().toFloat() * k
            val left = (wf - cw) / 2
            val top = (hf - ch) / 2 - hf * 0.02f
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
            val sy = top + ch * 0.97f
            p.shader = RadialGradient(wf / 2f, sy, cw * 0.5f, intArrayOf(0x80000000.toInt(), 0x26000000, 0), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            c.save()
            c.scale(1f, 0.10f, wf / 2f, sy)
            c.drawCircle(wf / 2f, sy, cw * 0.5f, p)
            c.restore()
            p.shader = null
            c.drawBitmap(src0, src, RectF(left, top, left + cw, top + ch), p)
        }

        override fun onDraw(c: Canvas) {
            val bmp = out
            if (bmp != null) c.drawBitmap(bmp, 0f, 0f, null)
        }
    }

    /** Miniatura para la galería (mismas proporciones que buildCobalto en Main). */
    class Thumb(c: Context, private val s: Float, @JvmField val portrait: Boolean, @JvmField val light: Boolean) : View(c) {
        @JvmField
        var selected = false

        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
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

        private fun card(c: Canvas, l: Float, t: Float, rt: Float, b: Float, rad: Float) {
            val sk = if (portrait) 0f else Math.min((rt - l) * 0.22f, (b - t) * 0.15f)   // en vertical, rectas
            val path = shape(l, t, rt, b, sk, rad * 1.3f)
            p.style = Paint.Style.FILL
            p.shader = LinearGradient(l, t, rt, t, glassTop(light), glassBottom(light) and 0x30FFFFFF, Shader.TileMode.CLAMP)
            c.drawPath(path, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = Math.max(1f, s * 0.8f)
            p.shader = LinearGradient(l + sk, 0f, l + (rt - l) * 0.6f, 0f, glassEdge(light), 0, Shader.TileMode.CLAMP)
            c.drawPath(edge(l, t, rt, b, sk, rad * 1.3f), p)
            p.shader = null
        }

        override fun onDraw(c: Canvas) {
            val wi = width
            val hi = height
            if (wi <= 0 || hi <= 0) return
            val w = wi.toFloat()
            val h = hi.toFloat()
            val u = if (portrait) w else h
            val rad = u * 0.06f
            val crad = u * 0.04f
            val cur = bg
            if (cur == null || cur.width != wi || cur.height != hi) {
                try {
                    bg = Bitmap.createBitmap(wi, hi, Bitmap.Config.ARGB_8888)
                    val nb = bg
                    if (nb != null) {
                        paint(Canvas(nb), w, h, light, Theme.RED)
                        Aurora.grain(nb, light)
                    }
                } catch (e: Throwable) { bg = null }
            }
            r.set(0f, 0f, w, h)
            val bmp = bg
            if (bmp != null) {
                p.style = Paint.Style.FILL
                p.shader = android.graphics.BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                c.drawRoundRect(r, rad, rad, p)
                p.shader = null
            } else rr(c, 0f, 0f, w, h, rad, base(light))
            val text = if (light) 0xFF16203A.toInt() else 0xFFEAF0FF.toInt()
            val muted = if (light) 0xFF6E7A93.toInt() else 0xFF8494B5.toInt()
            val pad = w * (if (portrait) 0.035f else 0.022f)
            val gap = u * 0.02f
            val cw = w - 2 * pad
            val hy = h * (if (portrait) 0.022f else 0.035f)
            val hh = u * 0.035f
            rr(c, pad, hy, pad + w * (if (portrait) 0.24f else 0.14f), hy + hh, hh / 2, Aurora.a(muted, 0.85f))
            p.color = Aurora.a(text, 0.35f)
            c.drawCircle(w - pad - hh * 0.6f, hy + hh / 2, hh * 0.75f, p)
            c.drawCircle(w - pad - hh * 2.4f, hy + hh / 2, hh * 0.75f, p)
            val top = hy + hh + gap * 1.6f
            val pillH = if (portrait) w * 0.09f else h * 0.11f
            val pillY = h - pad - pillH
            val bottom = pillY - gap
            val tempH = u * 0.07f
            if (!portrait) {
                val vw = cw * 0.26f
                val pw = cw * 0.26f
                val vx = pad + cw - vw
                val px = vx - pw
                temp(c, pad, top, px - pad, tempH, text, muted)
                map(c, pad, top + tempH + gap, px - gap * 0.3f, bottom, crad, u, true)
                player(c, px, top, pw, bottom - top, crad, text, muted)
                vehicle(c, vx, top, vw, bottom - top, crad, text, muted)
            } else {
                val cardsH = h * 0.32f
                val cy = bottom - cardsH
                val cwh = cw / 2
                temp(c, pad, top, cw, tempH, text, muted)
                map(c, pad, top + tempH + gap, pad + cw, cy - gap * 0.3f, crad, u, false)
                player(c, pad, cy, cwh, cardsH, crad, text, muted)
                vehicle(c, pad + cwh, cy, cwh, cardsH, crad, text, muted)
            }
            val pw2 = cw * (if (portrait) 0.78f else 0.52f)
            val px2 = (w - pw2) / 2
            rr(c, px2, pillY, px2 + pw2, pillY + pillH, pillH / 2, pill(light))
            p.color = Aurora.a(pillIcon(light), 0.9f)
            for (i in 0 until 7) c.drawCircle(px2 + pw2 * (i.toFloat() + 0.5f) / 7f, pillY + pillH / 2, pillH * 0.16f, p)
            if (selected) {
                p.shader = null
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2.5f * s
                p.color = Theme.RED
                r.set(1.25f * s, 1.25f * s, w - 1.25f * s, h - 1.25f * s)
                c.drawRoundRect(r, rad, rad, p)
            }
        }

        private fun temp(c: Canvas, x: Float, y: Float, w: Float, hh: Float, text: Int, muted: Int) {
            p.style = Paint.Style.FILL
            p.color = Aurora.a(text, 0.75f)
            c.drawCircle(x + hh * 0.45f, y + hh / 2, hh * 0.28f, p)
            rr(c, x + hh, y + hh * 0.22f, x + hh + w * 0.12f, y + hh * 0.78f, hh * 0.12f, Aurora.a(text, 0.9f))
            rr(c, x + hh + w * 0.15f, y + hh * 0.38f, x + hh + w * 0.38f, y + hh * 0.62f, hh * 0.1f, Aurora.a(muted, 0.8f))
        }

        private fun map(c: Canvas, l: Float, t: Float, rt: Float, b: Float, crad: Float, u: Float, fadeRight: Boolean) {
            val road = if (light) 0xCCFFFFFF.toInt() else 0x804E6A9E.toInt()
            val mw = rt - l
            val mh = b - t
            c.save()
            c.clipRect(l, t, rt, b)
            p.style = Paint.Style.STROKE
            p.strokeWidth = Math.max(1.5f, u * 0.016f)
            p.color = road
            for (i in 1 until 4) c.drawLine(l, t + mh * i / 4f, rt, t + mh * i / 4f - mh * 0.15f, p)
            for (i in 1 until 6) c.drawLine(l + mw * i / 6f, t, l + mw * i / 6f + mw * 0.05f, b, p)
            p.color = Aurora.a(ICE, 0.9f)
            p.strokeWidth = Math.max(2f, u * 0.026f)
            c.drawLine(l + mw * 0.2f, b, l + mw * 0.55f, t + mh * 0.3f, p)
            c.restore()
            // difuminado hacia la tarjeta del reproductor (o hacia las tarjetas de abajo en vertical)
            p.style = Paint.Style.FILL
            val bc = base(light)
            if (fadeRight) {
                val fx = rt - mw * 0.5f
                p.shader = LinearGradient(fx, 0f, rt, 0f, bc and 0x00FFFFFF, bc, Shader.TileMode.CLAMP)
                c.drawRect(fx, t, rt + 1, b, p)
            } else {
                val fy = b - mh * 0.4f
                p.shader = LinearGradient(0f, fy, 0f, b, bc and 0x00FFFFFF, bc, Shader.TileMode.CLAMP)
                c.drawRect(l, fy, rt, b + 1, p)
            }
            p.shader = null
        }

        private fun player(c: Canvas, x: Float, y: Float, w: Float, hh: Float, rad: Float, text: Int, muted: Int) {
            card(c, x, y, x + w, y + hh, rad)
            val d = Math.min(w * 0.55f, hh * 0.42f)
            val cx = x + w / 2
            val cy = y + hh * (if (portrait) 0.34f else 0.30f)
            p.style = Paint.Style.FILL
            p.color = Aurora.a(Theme.RED, 0.85f)
            c.drawCircle(cx, cy, d / 2, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = Math.max(1.5f, d * 0.05f)
            p.color = Aurora.a(ICE, 0.7f)
            c.drawCircle(cx, cy, d / 2 + d * 0.09f, p)
            rr(c, cx - w * 0.28f, y + hh * 0.60f, cx + w * 0.28f, y + hh * 0.60f + hh * 0.045f, hh * 0.02f, Aurora.a(text, 0.9f))
            rr(c, cx - w * 0.18f, y + hh * 0.68f, cx + w * 0.18f, y + hh * 0.68f + hh * 0.03f, hh * 0.015f, Aurora.a(muted, 0.8f))
            p.style = Paint.Style.FILL
            val by = y + hh * 0.84f
            p.color = Aurora.a(text, 0.7f)
            c.drawCircle(cx - w * 0.25f, by, hh * 0.03f, p)
            c.drawCircle(cx + w * 0.25f, by, hh * 0.03f, p)
            p.color = Theme.RED
            c.drawCircle(cx, by, hh * 0.055f, p)
        }

        private fun vehicle(c: Canvas, x: Float, y: Float, w: Float, hh: Float, rad: Float, text: Int, muted: Int) {
            card(c, x, y, x + w, y + hh, rad)
            val cx = x + w / 2
            val gr = Math.min(w * 0.33f, hh * 0.2f)
            val gy = y + hh * 0.08f + gr
            p.style = Paint.Style.STROKE
            p.strokeWidth = Math.max(1.5f, gr * 0.12f)
            p.color = Aurora.a(text, 0.35f)
            r.set(cx - gr, gy - gr, cx + gr, gy + gr)
            c.drawArc(r, 140f, 260f, false, p)
            p.color = Theme.RED
            c.drawArc(r, 140f, 90f, false, p)
            // auto
            p.style = Paint.Style.FILL
            val cy0 = y + hh * 0.56f
            val cw0 = w * 0.78f
            p.color = Aurora.a(if (light) 0xFF7C88A0.toInt() else 0xFFAAB6CC.toInt(), 0.9f)
            r.set(cx - cw0 / 2, cy0, cx + cw0 / 2, cy0 + hh * 0.07f)
            c.drawRoundRect(r, hh * 0.035f, hh * 0.035f, p)
            r.set(cx - cw0 * 0.15f, cy0 - hh * 0.05f, cx + cw0 * 0.22f, cy0 + hh * 0.01f)
            c.drawRoundRect(r, hh * 0.03f, hh * 0.03f, p)
            p.color = 0xFF0B0F18.toInt()
            c.drawCircle(cx - cw0 * 0.3f, cy0 + hh * 0.075f, hh * 0.03f, p)
            c.drawCircle(cx + cw0 * 0.3f, cy0 + hh * 0.075f, hh * 0.03f, p)
            rr(c, x + w * 0.08f, y + hh * 0.80f, x + w * 0.92f, y + hh * 0.92f, hh * 0.05f, soft(light))
            rr(c, x + w * 0.12f, y + hh * 0.885f, x + w * 0.6f, y + hh * 0.9f, hh * 0.01f, 0xFF2DBE6C.toInt())
        }
    }
}
