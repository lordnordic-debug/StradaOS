package com.stradaos.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View

/**
 * Tema premium «Carbono» (Bloque 20, 2.33). Tarjetas limpias que flotan sobre un fondo carbón con micro-grano y una
 * luz suave que sube desde abajo a la izquierda (o gris perla con tarjetas blancas en el modo claro).
 *
 * Horizontal: barra de apps vertical tipo píldora a la izquierda; la tarjeta del vehículo con el velocímetro grande,
 * el carro visto desde arriba y los dos mantenimientos más cercanos; el mapa en su tarjeta con el reproductor y el
 * clima flotando abajo. Vertical: el vehículo arriba, el mapa, reproductor + clima y la barra abajo.
 *
 * Reusa las piezas de Faro (tarjeta, íconos de trazo, línea de tiempo, velocímetro, clima y mantenimientos): Faro
 * pregunta a {@link Prem#carb()} para devolver los colores de Carbono. Como Faro, el fondo y el carro con su sombra se
 * pintan UNA vez y quedan guardados (Picanto: Android 4.2).
 */
class Carbono private constructor() {
    companion object {
        const val ID = "carbono"

        // ── colores (oscuro / claro) ──
        @JvmStatic
        fun base(l: Boolean): Int = if (l) 0xFFE6E7EA.toInt() else 0xFF121316.toInt()

        @JvmStatic
        fun glass(l: Boolean): Int = if (l) 0xF7FFFFFF.toInt() else 0xEB1C1D21.toInt()

        @JvmStatic
        fun glassEdge(l: Boolean): Int = if (l) 0xFFFFFFFF.toInt() else 0x21FFFFFF

        @JvmStatic
        fun pill(l: Boolean): Int = if (l) 0xF2FFFFFF.toInt() else 0xEB1A1B1F.toInt()

        @JvmStatic
        fun pillEdge(l: Boolean): Int = if (l) 0xFFFFFFFF.toInt() else 0x1FFFFFFF

        @JvmStatic
        fun pillIcon(l: Boolean): Int = if (l) 0xFF1C1E23.toInt() else 0xFFECEDEF.toInt()

        @JvmStatic
        fun soft(l: Boolean): Int = if (l) 0x0F000000 else 0x14FFFFFF

        @JvmStatic
        fun tile(l: Boolean): Int = if (l) 0xFFF1F2F4.toInt() else 0xFF26282D.toInt()

        @JvmStatic
        fun track(l: Boolean): Int = if (l) 0xFFDCDFE3.toInt() else 0xFF2E3137.toInt()

        /** Recuadro interior (mantenimientos, botón de reproducir en claro). */
        @JvmStatic
        fun inset(l: Boolean): Int = if (l) 0xFFF4F5F7.toInt() else 0x0FFFFFFF

        @JvmStatic
        fun insetEdge(l: Boolean): Int = if (l) 0x12000000 else 0x1AFFFFFF

        /** Avance del velocímetro en oscuro: plata (del gris al blanco). */
        @JvmField
        val SILVER_DEEP = 0xFF6E747C.toInt()

        @JvmField
        val SILVER = 0xFFB9BEC6.toInt()

        @JvmField
        val SILVER_LIGHT = 0xFFF2F3F5.toInt()

        @JvmField
        val CAR_COLORS = arrayOf("silver", "white", "black", "platinum", "graphite", "red", "blue", "beige")

        @JvmField
        val CAR_NAMES = arrayOf("Gris magnético", "Blanco perla", "Negro profundo", "Gris platino", "Grafito",
            "Rojo carrera", "Azul ártico", "Beige moderno")

        @JvmStatic
        fun car(pref: String): String {
            for (c in CAR_COLORS) if (c == pref) return c
            return "silver"
        }

        // ── fondo ──

        // Fondos hechos a mano con manchas difusas (sin imágenes, a la resolución exacta de la pantalla):
        // {x, y (fracción del ancho/alto), radio x, radio y (fracción del lado mayor), ángulo, color RGB, alfa}
        private val DARK_BLOBS = arrayOf(
            floatArrayOf(0.55f, 0.06f, 0.70f, 0.16f, -8f, 0x1E4D6B.toFloat(), 0.85f),
            floatArrayOf(0.15f, 0.04f, 0.38f, 0.09f, -4f, 0x3C8C9C.toFloat(), 0.55f),
            floatArrayOf(0.98f, 0.56f, 0.55f, 0.13f, -12f, 0x2B6A85.toFloat(), 0.75f),
            floatArrayOf(0.62f, 0.34f, 0.55f, 0.11f, -10f, 0x02050B.toFloat(), 0.85f),
            floatArrayOf(0.72f, 0.92f, 0.60f, 0.22f, 0f, 0x14344D.toFloat(), 0.65f),
            floatArrayOf(0.06f, 0.56f, 0.46f, 0.40f, 0f, 0x2F7F8F.toFloat(), 0.75f),
            floatArrayOf(0.01f, 0.56f, 0.27f, 0.26f, 0f, 0x9FD3D8.toFloat(), 0.95f),
            floatArrayOf(-0.02f, 0.55f, 0.14f, 0.15f, 0f, 0xDDE8E6.toFloat(), 0.85f),
            floatArrayOf(0.30f, 0.80f, 0.40f, 0.10f, 8f, 0x03070E.toFloat(), 0.6f)
        )

        /** Bandas curvas: {x0, y0, x1, y1 (control), x2, y2, ancho, color, alfa}. */
        private val DARK_BANDS = arrayOf(
            floatArrayOf(0.25f, 0.0f, 0.6f, 0.22f, 1.02f, 0.12f, 0.07f, 0x2A6F86.toFloat(), 0.3f)
        )

        private val LIGHT_BLOBS = arrayOf(
            floatArrayOf(0.22f, 0.12f, 0.5f, 0.3f, 0f, 0x3E6E9C.toFloat(), 0.55f),
            floatArrayOf(0.92f, 0.20f, 0.30f, 0.22f, 0f, 0xA9CFE3.toFloat(), 0.6f)
        )

        private val LIGHT_BANDS = arrayOf(
            floatArrayOf(0.36f, 1.02f, 0.72f, 0.52f, 1.02f, 0.78f, 0.12f, 0xBFE0EE.toFloat(), 0.35f),
            floatArrayOf(0.64f, -0.02f, 0.42f, 0.58f, -0.02f, 0.45f, 0.16f, 0xF2F8FC.toFloat(), 0.42f),
            floatArrayOf(-0.02f, 0.12f, 0.28f, 0.30f, 0.12f, 0.80f, 0.12f, 0xFFFFFF.toFloat(), 0.36f),
            floatArrayOf(0.97f, 0.04f, 0.58f, 0.30f, 0.46f, 0.72f, 0.045f, 0x2E5C8A.toFloat(), 0.3f)
        )

        private val LIGHT_BLOBS_TOP = arrayOf(
            floatArrayOf(0.80f, 0.72f, 0.05f, 0.16f, 15f, 0x2E5A85.toFloat(), 0.6f),
            floatArrayOf(0.04f, 0.96f, 0.30f, 0.14f, 0f, 0xD9ECF6.toFloat(), 0.7f)
        )

        /** Mancha difusa: elipse con un degradado radial suave (el mismo perfil en el prototipo). */
        private fun blob(c: Canvas, p: Paint, cx: Float, cy: Float, rx: Float, ry: Float, deg: Float, rgb: Int, al: Float) {
            if (rx < 1 || ry < 1) return
            val col = 0xFF000000.toInt() or rgb
            p.shader = RadialGradient(0f, 0f, ry,
                intArrayOf(Aurora.a(col, al), Aurora.a(col, al * 0.62f), Aurora.a(col, al * 0.22f), Aurora.a(col, 0f)),
                floatArrayOf(0f, 0.35f, 0.65f, 1f), Shader.TileMode.CLAMP)
            c.save()
            c.translate(cx, cy)
            c.rotate(deg)
            c.scale(rx / ry, 1f)
            c.drawCircle(0f, 0f, ry, p)
            c.restore()
        }

        private fun blobs(c: Canvas, p: Paint, list: Array<FloatArray>, w: Float, h: Float) {
            val u = Math.max(w, h)
            for (b in list) blob(c, p, b[0] * w, b[1] * h, b[2] * u, b[3] * u, b[4], b[5].toInt(), b[6])
        }

        /** Banda curva: manchas alargadas a lo largo de una curva cuadrática, orientadas con ella. */
        private fun bands(c: Canvas, p: Paint, list: Array<FloatArray>, w: Float, h: Float) {
            val u = Math.max(w, h)
            val n = 14
            for (b in list) {
                val x0 = b[0] * w
                val y0 = b[1] * h
                val x1 = b[2] * w
                val y1 = b[3] * h
                val x2 = b[4] * w
                val y2 = b[5] * h
                val wd = b[6] * u
                for (i in 0..n) {
                    val t = i / n.toFloat()
                    val mt = 1 - t
                    val px = mt * mt * x0 + 2 * mt * t * x1 + t * t * x2
                    val py = mt * mt * y0 + 2 * mt * t * y1 + t * t * y2
                    val tx = 2 * mt * (x1 - x0) + 2 * t * (x2 - x1)
                    val ty = 2 * mt * (y1 - y0) + 2 * t * (y2 - y1)
                    val step = Math.hypot(tx.toDouble(), ty.toDouble()).toFloat() / n
                    blob(c, p, px, py, Math.max(step * 1.6f, wd), wd, Math.toDegrees(Math.atan2(ty.toDouble(), tx.toDouble())).toFloat(), b[7].toInt(), b[8])
                }
            }
        }

        /**
         * Oscuro: azul noche casi negro con un resplandor turquesa a la izquierda y bandas azules difusas. Claro: azul
         * acero con remolinos blancos y celestes, como seda. Se pinta una vez al tamaño exacto de la pantalla.
         */
        @JvmStatic
        fun paint(c: Canvas, w: Float, h: Float, light: Boolean, accent: Int) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
            c.drawColor(if (light) 0xFF5F8DB8.toInt() else 0xFF050A14.toInt())
            if (light) {
                blobs(c, p, LIGHT_BLOBS, w, h)
                bands(c, p, LIGHT_BANDS, w, h)
                blobs(c, p, LIGHT_BLOBS_TOP, w, h)
            } else {
                val first = arrayOf(DARK_BLOBS[0], DARK_BLOBS[1], DARK_BLOBS[2])
                blobs(c, p, first, w, h)
                bands(c, p, DARK_BANDS, w, h)
                val rest = DARK_BLOBS.copyOfRange(3, DARK_BLOBS.size)
                blobs(c, p, rest, w, h)
            }
            p.shader = null
        }

        /**
         * Textura grumosa: ruido a media resolución estirado con filtro (grumos de ~2 px) + el grano fino de siempre.
         * Se pinta una sola vez con el fondo.
         */
        @JvmStatic
        fun texture(b: Bitmap, light: Boolean) {
            try {
                val w = b.width
                val h = b.height
                val nw = Math.max(1, w / 2)
                val nh = Math.max(1, h / 2)
                val px = IntArray(nw * nh)
                val r = java.util.Random(7)
                val amp = if (light) 3 else 4
                for (i in px.indices) {
                    var v = (r.nextGaussian() * amp).toInt()
                    v = Math.max(-24, Math.min(24, v))
                    px[i] = if (v >= 0) (v shl 24) or 0xFFFFFF else ((-v) shl 24)
                }
                val n = Bitmap.createBitmap(px, nw, nh, Bitmap.Config.ARGB_8888)
                Canvas(b).drawBitmap(n, null, RectF(0f, 0f, w.toFloat(), h.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
                n.recycle()
            } catch (ignored: Throwable) { }
            Aurora.grain(b, grain(light))
        }

        /** Micro-grano: un poco más marcado que Faro para la textura del carbón. */
        @JvmStatic
        fun grain(light: Boolean): Int = if (light) 5 else 9

        // ── carro en vista cenital ──

        const val CAR_ASPECT = 520f / 1000f         // ancho / alto de las imágenes

        /** Margen de la sombra (assets/carbono/shadow.png) respecto al carro, en fracción del ancho y del alto. */
        const val SH_X = 93f / 520f

        const val SH_Y = 93f / 1000f

        /** Recuadro del carro dentro de una vista de vw×vh px: lo más grande posible con la sombra adentro. */
        @JvmStatic
        fun carRect(vw: Float, vh: Float): RectF {
            val ch = Math.min(vh / (1f + 2f * SH_Y * 0.75f), vw / (1f + 2f * SH_X * 0.75f) / CAR_ASPECT)
            val cw = ch * CAR_ASPECT
            val l = (vw - cw) / 2
            val t = (vh - ch) / 2
            return RectF(l, t, l + cw, t + ch)
        }

        private val carCache = HashMap<String, Bitmap>()

        private fun asset(c: Context, path: String): Bitmap? {
            try {
                val input = c.assets.open(path)
                val o = BitmapFactory.Options()
                o.inPreferredConfig = Bitmap.Config.ARGB_8888
                val b = BitmapFactory.decodeStream(input, null, o)
                input.close()
                return b
            } catch (e: Throwable) {
                return null
            }
        }

        /** Achica de a mitades hasta quedar a menos del doble y luego al tamaño exacto. */
        private fun scaled(src: Bitmap, w: Int, h: Int): Bitmap {
            var cur = src
            while (cur.width > w * 2 && cur.height > h * 2) {
                val nx = Bitmap.createScaledBitmap(cur, cur.width / 2, cur.height / 2, true)
                if (cur !== src) cur.recycle()
                cur = nx
            }
            val out = Bitmap.createScaledBitmap(cur, Math.max(1, w), Math.max(1, h), true)
            if (cur !== src && cur !== out) cur.recycle()
            return out
        }

        /**
         * El carro del color elegido al tamaño exacto: JPG + una sola máscara para todos los colores (los ocho carros
         * están alineados). Android 4.1/4.2 no lee WebP con transparencia, por eso no va un PNG por color.
         */
        @JvmStatic
        fun carBitmap(ctx: Context, color: String, w: Int, h: Int): Bitmap? {
            val key = "$color:${w}x$h"
            val hit = carCache[key]
            if (hit != null && !hit.isRecycled) return hit
            val jpg = asset(ctx, "carbono/car_$color.jpg")
            val mask = asset(ctx, "carbono/car_a.png")
            if (jpg == null || mask == null || w <= 0 || h <= 0) return null
            val b: Bitmap
            try {
                val sj = scaled(jpg, w, h)
                val sm = scaled(mask, w, h)
                if (sj !== jpg) jpg.recycle()
                if (sm !== mask) mask.recycle()
                b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val cv = Canvas(b)
                cv.drawBitmap(sj, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG))
                val pm = Paint(Paint.FILTER_BITMAP_FLAG)
                pm.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                pm.colorFilter = ColorMatrixColorFilter(floatArrayOf(
                    0f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, 0f, 0f,
                    0f, 0f, 0f, 0f, 0f,
                    1f, 0f, 0f, 0f, 0f))
                cv.drawBitmap(sm, 0f, 0f, pm)
                sj.recycle()
                sm.recycle()
            } catch (e: Throwable) {
                return null
            }
            if (carCache.size > 6) carCache.clear()
            carCache[key] = b
            return b
        }
    }

    /** El carro con su sombra, pintado una vez al tamaño de la vista. */
    class Car(c: Context, private val color: String, private val light: Boolean) : View(c) {
        private var frame: Bitmap? = null

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            frame = null
            if (w <= 0 || h <= 0) return
            try {
                val f = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                frame = f
                val cv = Canvas(f)
                val r = carRect(w.toFloat(), h.toFloat())
                val sh = asset(context, "carbono/shadow.png")
                if (sh != null) {
                    val px = r.width() * SH_X
                    val py = r.height() * SH_Y
                    val sr = RectF(r.left - px, r.top - py, r.right + px, r.bottom + py)
                    sr.offset(if (light) r.width() * 0.06f else 0f, if (light) r.height() * 0.025f else r.height() * 0.012f)
                    val op = if (light) 0.38f else 0.75f
                    val ps = Paint(Paint.FILTER_BITMAP_FLAG)
                    ps.colorFilter = ColorMatrixColorFilter(floatArrayOf(
                        0f, 0f, 0f, 0f, 0f,
                        0f, 0f, 0f, 0f, 0f,
                        0f, 0f, 0f, 0f, 0f,
                        op, 0f, 0f, 0f, 0f))
                    cv.drawBitmap(sh, null, sr, ps)
                    sh.recycle()
                }
                val car = carBitmap(context, color, Math.round(r.width()), Math.round(r.height()))
                if (car != null) cv.drawBitmap(car, Math.round(r.left).toFloat(), Math.round(r.top).toFloat(), Paint(Paint.FILTER_BITMAP_FLAG))
            } catch (e: Throwable) {
                frame = null
            }
        }

        override fun onDraw(c: Canvas) {
            val f = frame
            if (f != null && !f.isRecycled) c.drawBitmap(f, 0f, 0f, null)
        }
    }

    // ── miniatura para la galería ──

    /** Miniatura con la misma distribución que buildCarbono en Main (y el carro de verdad). */
    class Thumb(c: Context, private val s: Float, @JvmField val portrait: Boolean, @JvmField val light: Boolean) : View(c) {
        @JvmField
        var selected = false

        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        private var bg: Bitmap? = null
        private var car: Bitmap? = null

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
            if (light) rr(c, l, t + rad * 0.15f, rt, b + rad * 0.25f, rad, 0x0F1C2230)
            rr(c, l, t, rt, b, rad, glass(light))
            p.style = Paint.Style.STROKE
            p.strokeWidth = Math.max(1f, s * 0.6f)
            p.color = if (light) 0x0F000000 else glassEdge(false)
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
            val crad = u * 0.04f
            val cur = bg
            if (cur == null || cur.width != wi || cur.height != hi) {
                try {
                    bg = Bitmap.createBitmap(wi, hi, Bitmap.Config.ARGB_8888)
                    val nb = bg
                    if (nb != null) {
                        paint(Canvas(nb), w, h, light, Theme.RED)
                        texture(nb, light)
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
            val text = if (light) 0xFF15171B.toInt() else 0xFFF2F3F5.toInt()
            val muted = if (light) 0xFF6C717A.toInt() else 0xFF8C919A.toInt()
            val pad = u * 0.035f
            val gap = u * 0.028f
            val topH = u * 0.07f
            // barra de arriba: hora a la derecha
            rr(c, w - pad - u * 0.22f, pad + topH * 0.25f, w - pad - u * 0.06f, pad + topH * 0.62f, u * 0.01f, Aurora.a(text, 0.85f))
            val top = pad + topH
            if (!portrait) {
                val dockW = u * 0.11f
                val dh = (h - top - pad) * 0.72f
                val dy = top + (h - top - pad - dh) / 2
                dock(c, pad, dy, dockW, dh, true)
                val vx = pad + dockW + gap
                val vw = w * 0.36f
                vehicle(c, vx, top, vw, h - pad - top, crad, text, muted)
                val mx = vx + vw + gap
                map(c, mx, top, w - pad, h - pad, crad, u)
                val oy = h - pad - gap - u * 0.2f
                val ow = w - pad - gap - mx - gap
                player(c, mx + gap, oy, ow * 0.6f, u * 0.2f, crad * 0.8f, text, muted)
                weather(c, mx + gap + ow * 0.6f + gap * 0.6f, oy, ow * 0.4f - gap * 0.6f, u * 0.2f, crad * 0.8f, text, muted)
            } else {
                val vh = h * 0.27f
                vehicle(c, pad, top, w - 2 * pad, vh, crad, text, muted)
                val dockH = u * 0.10f
                val dockY = h - pad - dockH
                val rowH = u * 0.2f
                val rowY = dockY - gap - gap - rowH
                map(c, pad, top + vh + gap, w - pad, dockY - gap, crad, u)
                val pw = (w - 2 * pad - 3 * gap) * 0.58f
                player(c, pad + gap, rowY, pw, rowH, crad, text, muted)
                weather(c, pad + gap + pw + gap, rowY, w - 2 * pad - pw - 3 * gap, rowH, crad, text, muted)
                dock(c, pad, dockY, w - 2 * pad, dockH, false)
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

        private fun dock(c: Canvas, x: Float, y: Float, w: Float, hh: Float, vert: Boolean) {
            val rad = Math.min(w, hh) / 2
            rr(c, x, y, x + w, y + hh, rad, pill(light))
            val n = 5
            val nf = n.toFloat()
            val tsz = Math.min(w, hh) * 0.5f
            for (i in 0 until n) {
                val cx = if (vert) x + w / 2 else x + w * (i.toFloat() + 0.5f) / nf
                val cy = if (vert) y + hh * (i.toFloat() + 0.5f) / nf else y + hh / 2
                p.style = Paint.Style.STROKE
                p.strokeWidth = Math.max(1f, tsz * 0.09f)
                p.color = Aurora.a(pillIcon(light), 0.9f)
                c.drawCircle(cx, cy, tsz * 0.24f, p)
            }
        }

        private fun vehicle(c: Canvas, x: Float, y: Float, w: Float, hh: Float, rad: Float, text: Int, muted: Int) {
            card(c, x, y, x + w, y + hh, rad)
            val ins = Math.min(w, hh) * 0.06f
            c.save()
            c.clipRect(x, y, x + w, y + hh)
            val mh: Float
            val cw: Float
            val ch: Float
            val cx: Float
            val sx: Float
            val sy: Float
            if (!portrait) {
                mh = hh * 0.2f
                sy = y + hh - ins - mh - ins * 0.6f - hh * 0.14f
                ch = (sy - y) / 0.8f; cw = ch * CAR_ASPECT; cx = x + w / 2; sx = x + ins
            } else {
                ch = hh / 0.8f; cw = ch * CAR_ASPECT; cx = x + w - cw / 2 - ins; sx = x + ins; sy = y + ins
                mh = hh * 0.4f
            }
            val bw = Math.max(1, Math.round(cw))
            val bh = Math.max(1, Math.round(ch))
            val cur = car
            if (cur == null || cur.width != bw || cur.height != bh) car = carBitmap(context, "silver", bw, bh)
            val carBmp = car
            if (carBmp != null) c.drawBitmap(carBmp, cx - cw / 2, y - ch * 0.2f, null)
            c.restore()
            val th = hh * 0.14f
            rr(c, sx, sy, sx + w * 0.16f, sy + th * 0.16f, th * 0.05f, Aurora.a(muted, 0.8f))
            rr(c, sx, sy + th * 0.3f, sx + w * 0.2f, sy + th * 0.95f, th * 0.1f, Aurora.a(text, 0.9f))
            val leftW = if (portrait) w - cw - 3 * ins else w - 2 * ins
            val my = y + hh - ins - mh
            val mw = (leftW - ins * 0.6f) / 2
            val cols = intArrayOf(Faro.urgency(0.1, light), Faro.urgency(0.6, light))
            for (i in 0 until 2) {
                val mx = x + ins + i.toFloat() * (mw + ins * 0.6f)
                rr(c, mx, my, mx + mw, my + mh, rad * 0.6f, inset(light))
                rr(c, mx + mw * 0.12f, my + mh * 0.18f, mx + mw * 0.32f, my + mh * 0.34f, mh * 0.05f, Aurora.a(text, 0.8f))
                rr(c, mx + mw * 0.12f, my + mh * 0.48f, mx + mw * 0.78f, my + mh * 0.58f, mh * 0.04f, Aurora.a(text, 0.85f))
                rr(c, mx + mw * 0.12f, my + mh * 0.76f, mx + mw * 0.88f, my + mh * 0.82f, mh * 0.03f, cols[i])
            }
        }

        private fun map(c: Canvas, l: Float, t: Float, rt: Float, b: Float, crad: Float, u: Float) {
            val mw = rt - l
            val mh = b - t
            rr(c, l, t, rt, b, crad, if (light) 0xFFF1F1EE.toInt() else 0xFF1F2227.toInt())
            c.save()
            c.clipRect(l, t, rt, b)
            p.style = Paint.Style.STROKE
            p.strokeWidth = Math.max(1.5f, u * 0.012f)
            p.color = if (light) 0xFFFFFFFF.toInt() else 0xFF353A42.toInt()
            for (i in 1 until 7) c.drawLine(l, t + mh * (i.toFloat() / 7f), rt, t + mh * (i.toFloat() / 7f) - mh * 0.15f, p)
            for (i in 1 until 7) c.drawLine(l + mw * (i.toFloat() / 7f), t, l + mw * (i.toFloat() / 7f) + mw * 0.06f, b, p)
            c.restore()
            rr(c, l + mw * 0.04f, t + mh * 0.05f, l + mw * 0.42f, t + mh * 0.05f + u * 0.05f, u * 0.014f, tile(light))
            p.style = Paint.Style.FILL
            p.color = 0xFF2F8CFF.toInt()
            val a = android.graphics.Path()
            val ax = l + mw * 0.5f
            val ay = t + mh * 0.38f
            val asz = u * 0.03f
            a.moveTo(ax, ay - asz); a.lineTo(ax + asz * 0.7f, ay + asz * 0.7f); a.lineTo(ax, ay + asz * 0.35f); a.lineTo(ax - asz * 0.7f, ay + asz * 0.7f); a.close()
            c.drawPath(a, p)
        }

        private fun player(c: Canvas, x: Float, y: Float, w: Float, hh: Float, rad: Float, text: Int, muted: Int) {
            card(c, x, y, x + w, y + hh, rad)
            val asz = hh * 0.42f
            rr(c, x + hh * 0.12f, y + hh * 0.1f, x + hh * 0.12f + asz, y + hh * 0.1f + asz, asz * 0.18f, Aurora.a(Theme.RED, 0.85f))
            rr(c, x + hh * 0.2f + asz, y + hh * 0.16f, x + w * 0.8f, y + hh * 0.26f, hh * 0.04f, Aurora.a(text, 0.9f))
            rr(c, x + hh * 0.2f + asz, y + hh * 0.34f, x + w * 0.6f, y + hh * 0.42f, hh * 0.04f, Aurora.a(muted, 0.8f))
            p.style = Paint.Style.FILL
            p.color = Aurora.a(text, 0.85f)
            val cy = y + hh * 0.75f
            for (i in 0 until 3) c.drawCircle(x + hh * (0.2f + i.toFloat() * 0.26f), cy, hh * (if (i == 1) 0.11f else 0.07f), p)
            rr(c, x + hh * 0.9f, cy - hh * 0.02f, x + w - hh * 0.12f, cy + hh * 0.02f, hh * 0.02f, track(light))
            rr(c, x + hh * 0.9f, cy - hh * 0.02f, x + hh * 0.9f + (w - hh * 1.02f) * 0.45f, cy + hh * 0.02f, hh * 0.02f, Aurora.a(text, 0.85f))
        }

        private fun weather(c: Canvas, x: Float, y: Float, w: Float, hh: Float, rad: Float, text: Int, muted: Int) {
            card(c, x, y, x + w, y + hh, rad)
            rr(c, x + w * 0.1f, y + hh * 0.14f, x + w * 0.42f, y + hh * 0.22f, hh * 0.03f, Aurora.a(muted, 0.8f))
            rr(c, x + w * 0.1f, y + hh * 0.32f, x + w * 0.38f, y + hh * 0.58f, hh * 0.05f, Aurora.a(text, 0.9f))
            p.style = Paint.Style.STROKE
            p.strokeWidth = Math.max(1f, hh * 0.03f)
            p.color = Aurora.a(text, 0.85f)
            c.drawCircle(x + w * 0.8f, y + hh * 0.3f, hh * 0.1f, p)
            for (i in 0 until 3) c.drawCircle(x + w * (0.2f + i.toFloat() * 0.3f), y + hh * 0.8f, hh * 0.06f, p)
        }
    }

    /**
     * Revoluciones en digital para la tarjeta del vehículo de Carbono (la versión de {@link Tach} para su velocímetro
     * digital): «rpm», el número (de a 50, para que no tiemble) y una barra que se pone roja desde 6000 rpm. Con NaN
     * se esconde. La barra se acerca suave entre lecturas, con la misma curva que el cuentarrevoluciones redondo.
     */
    class Rpm(c: Context, private val s: Float, private val text: Int, private val muted: Int, private val light: Boolean) : View(c) {
        private var target = Float.NaN
        private var value = 0f
        private var last = 0L
        private val pLab = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pNum = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pBar = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()

        init {
            pLab.textAlign = Paint.Align.RIGHT
            pNum.textAlign = Paint.Align.RIGHT
            pNum.typeface = android.graphics.Typeface.create("sans-serif-light", android.graphics.Typeface.NORMAL)
            visibility = INVISIBLE
        }

        /** RPM del escáner, o NaN para esconderlo. */
        fun set(rpm: Float) {
            if (rpm.isNaN()) {
                if (!target.isNaN()) { target = Float.NaN; visibility = INVISIBLE }
                return
            }
            val t = Math.max(0f, Math.min(Tach.MAX * 1.05f, rpm))
            if (target.isNaN()) { value = t; target = t; last = 0; visibility = VISIBLE; invalidate(); return }
            if (t == target) return
            target = t
            if (last == 0L) last = android.os.SystemClock.uptimeMillis() - 16
            postInvalidateOnAnimation()
        }

        override fun onDraw(c: Canvas) {
            if (target.isNaN()) return
            if (last != 0L) {
                val now = android.os.SystemClock.uptimeMillis()
                val dt = Math.min(0.1f, Math.max(0f, (now - last).toFloat() / 1000f))
                value += (target - value) * (1f - Math.exp((-dt / 0.25f).toDouble()).toFloat())
                if (Math.abs(target - value) < 5) { value = target; last = 0 }
                else { last = now; postInvalidateOnAnimation() }
            }
            val w = width.toFloat()
            val f = Theme.FONT
            pLab.color = muted
            pLab.textSize = 14f * s * f
            c.drawText("rpm", w, 15f * s, pLab)
            pNum.color = text
            pNum.textSize = 38f * s * f
            c.drawText(I18n.integer((Math.round(value / 50f) * 50).toLong()), w, 62f * s, pNum)
            val by = 74f * s
            val bh = 4f * s
            val frac = Math.max(0f, Math.min(1f, value / Tach.MAX))
            pBar.color = if (light) 0x1A000000 else 0x1FFFFFFF
            rect.set(0f, by, w, by + bh)
            c.drawRoundRect(rect, bh / 2, bh / 2, pBar)
            if (frac > 0.005f) {
                pBar.color = if (value >= Tach.RED) 0xFFE5332A.toInt() else if (light) SILVER_DEEP else SILVER_LIGHT
                rect.set(0f, by, Math.max(bh, w * frac), by + bh)
                c.drawRoundRect(rect, bh / 2, bh / 2, pBar)
            }
        }
    }
}
