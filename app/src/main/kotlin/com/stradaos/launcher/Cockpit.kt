package com.stradaos.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import android.widget.FrameLayout

/**
 * Tema premium «Sport Cockpit» (Bloque 26, 2.40). Un tablero en píldora con el velocímetro y el mapa redondos y el logo
 * al medio; abajo, el reproductor con la carátula redonda y los próximos mantenimientos (se pueden cambiar de lado).
 * Arriba, Android Auto y CarPlay a la izquierda y Wi-Fi, Bluetooth y Ajustes a la derecha; la hora, el clima y la fecha
 * van en la pestaña de abajo de la píldora. La barra de apps va a la izquierda, a la derecha o abajo.
 *
 * La píldora es un carrusel: Cabina (velocímetro, logo y mapa redondo) → Mapa (el mapa llena la píldora y la velocidad
 * queda chica en una esquina) → Video. Entre Cabina y Mapa no se cambia de página: el mapa es el mismo y su ventana
 * (un hueco en una máscara) se agranda del círculo a la píldora cuadro a cuadro, sin rearmar nada.
 *
 * Android 4.1: clipPath no funciona con la GPU antes de 4.3, así que las formas curvas se tapan con una máscara que
 * pinta el fondo de la píldora ({@link Mask}); los brillos son degradados (sin desenfoque ni capas por software).
 * Faro y Main le preguntan a {@link Prem#cockpit()} para usar estos colores.
 */
class Cockpit private constructor() {
    companion object {
        const val ID = "cockpit"

        // ── colores (oscuro / claro) ──
        @JvmStatic
        fun base(l: Boolean): Int = if (l) 0xFFE7E9ED.toInt() else 0xFF101116.toInt()

        @JvmStatic
        fun glass(l: Boolean): Int = if (l) 0xFFF5F6F8.toInt() else 0xFF1B1C22.toInt()

        @JvmStatic
        fun glassEdge(l: Boolean): Int = if (l) 0xFFFFFFFF.toInt() else 0x16FFFFFF

        @JvmStatic
        fun pill(l: Boolean): Int = if (l) 0xFFF5F6F8.toInt() else 0xFF1B1C22.toInt()

        @JvmStatic
        fun pillEdge(l: Boolean): Int = if (l) 0xFFFFFFFF.toInt() else 0x16FFFFFF

        @JvmStatic
        fun pillIcon(l: Boolean): Int = if (l) 0xFF3B3E45.toInt() else 0xFFC3C6CD.toInt()

        @JvmStatic
        fun soft(l: Boolean): Int = if (l) 0x0F000000 else 0x14FFFFFF

        @JvmStatic
        fun tile(l: Boolean): Int = if (l) 0xFFE8EAED.toInt() else 0xFF26272E.toInt()

        @JvmStatic
        fun track(l: Boolean): Int = if (l) 0xFFD2D5DA.toInt() else 0xFF34353C.toInt()

        /** Botón del medio (reproducir) y la pestaña de la píldora. */
        @JvmStatic
        fun chip(l: Boolean): Int = if (l) 0xFFE6E8EB.toInt() else 0xFF24252C.toInt()

        // ── fondo de la pantalla ──

        /** Casi plano: una luz suave arriba al centro, una pizca del acento abajo y las esquinas más oscuras. */
        @JvmStatic
        fun paint(c: Canvas, w: Float, h: Float, light: Boolean, accent: Int) {
            c.drawColor(base(light))
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
            val u = Math.max(w, h)
            val glow = if (light) 0xFFFFFFFF.toInt() else 0xFF262833.toInt()
            p.shader = RadialGradient(w * 0.5f, h * 0.18f, u * 0.7f,
                intArrayOf(Aurora.a(glow, if (light) 0.6f else 0.7f), Aurora.a(glow, if (light) 0.2f else 0.22f), Aurora.a(glow, 0f)),
                floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            p.shader = RadialGradient(w * 0.5f, h * 1.05f, u * 0.6f,
                intArrayOf(Aurora.a(accent, if (light) 0.05f else 0.08f), Aurora.a(accent, 0f)), null, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            val dark = if (light) 0xFF8C93A0.toInt() else 0xFF000000.toInt()
            p.shader = RadialGradient(w * 0.5f, h * 0.45f, u * 0.72f,
                intArrayOf(Aurora.a(dark, 0f), Aurora.a(dark, 0f), Aurora.a(dark, if (light) 0.10f else 0.38f)),
                floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
        }

        @JvmStatic
        fun grain(light: Boolean): Int = if (light) 3 else 5

        // ── la píldora ──

        /**
         * Fondo de la píldora (px): «m» de margen alrededor para el brillo o la sombra; la píldora de afuera y, adentro (a
         * «ins»), la de adentro, más oscura. Se pinta una vez; las máscaras lo usan para tapar las curvas.
         */
        @JvmStatic
        fun pillBitmap(w: Int, h: Int, m: Float, ins: Float, k: Float, light: Boolean, accent: Int): Bitmap? {
            val b: Bitmap
            try {
                b = Bitmap.createBitmap(Math.max(8, w), Math.max(8, h), Bitmap.Config.ARGB_8888)
            } catch (e: Throwable) {
                return null
            }
            val c = Canvas(b)
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
            val o = RectF(m, m, w.toFloat() - m, h.toFloat() - m)
            val ro = o.height() / 2
            if (light) {
                // sombra suave debajo (capas que crecen, sin desenfoque)
                for (i in 5 downTo 0) {
                    val g = (i + 1).toFloat() * 1.3f * k
                    p.color = Aurora.a(0xFF1C2230.toInt(), 0.02f + (5 - i).toFloat() * 0.005f)
                    val r = RectF(o.left - g, o.top - g * 0.4f + 3f * k, o.right + g, o.bottom + g + 3f * k)
                    c.drawRoundRect(r, ro + g, ro + g, p)
                }
            } else {
                // brillo del acento alrededor del borde
                p.style = Paint.Style.STROKE
                for (i in 0 until 4) {
                    p.strokeWidth = (2f + i.toFloat() * 3.2f) * k
                    p.color = Aurora.a(accent, 0.11f - i.toFloat() * 0.025f)
                    c.drawRoundRect(o, ro, ro, p)
                }
                p.style = Paint.Style.FILL
            }
            p.shader = LinearGradient(0f, o.top, 0f, o.bottom,
                if (light) intArrayOf(0xFFF4F5F7.toInt(), 0xFFE3E5E9.toInt()) else intArrayOf(0xFF1E1F26.toInt(), 0xFF121318.toInt()),
                null, Shader.TileMode.CLAMP)
            c.drawRoundRect(o, ro, ro, p)
            p.shader = null
            p.style = Paint.Style.STROKE
            p.strokeWidth = Math.max(1f, 1.3f * k)
            p.color = if (light) 0xFFC9CCD2.toInt() else Aurora.a(accent, 0.55f)
            c.drawRoundRect(o, ro, ro, p)
            // la de adentro
            val ins1 = RectF(o.left + ins, o.top + ins, o.right - ins, o.bottom - ins)
            val ri = ins1.height() / 2
            p.style = Paint.Style.FILL
            p.shader = LinearGradient(0f, ins1.top, 0f, ins1.bottom,
                if (light) intArrayOf(0xFFDCDFE3.toInt(), 0xFFE6E8EB.toInt()) else intArrayOf(0xFF050507.toInt(), 0xFF0B0B0E.toInt()),
                null, Shader.TileMode.CLAMP)
            c.drawRoundRect(ins1, ri, ri, p)
            p.shader = null
            if (light) {
                // sombra interior arriba
                p.shader = LinearGradient(0f, ins1.top, 0f, ins1.top + ins1.height() * 0.25f,
                    intArrayOf(0x1A1C2230, 0x001C2230), null, Shader.TileMode.CLAMP)
                c.drawRoundRect(ins1, ri, ri, p)
                p.shader = null
            }
            p.style = Paint.Style.STROKE
            p.strokeWidth = Math.max(1f, k)
            p.color = if (light) 0xFFCDD0D5.toInt() else 0xFF2A2023.toInt()
            c.drawRoundRect(ins1, ri, ri, p)
            return b
        }
    }

    /**
     * Tapa todo menos un hueco redondeado con el fondo de la píldora (la vista «holder» lo tiene estirado). Así se ven
     * redondos el mapa y el video también en Android 4.1/4.2 (sin clipPath).
     */
    class Mask(c: Context, private val bmp: Bitmap?, private val holder: View?, private val bg: Bitmap?, private val bgHolder: View?) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val pb = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val path = Path()
        private val hole = RectF()
        private val m = Matrix()
        private val mb = Matrix()
        private val la = IntArray(2)
        private val lb = IntArray(2)
        private var rad = 0f
        private var dirty = true

        /**
         * bmp/holder: el fondo de la píldora y la vista que lo tiene estirado. bg/bgHolder: el fondo de la pantalla
         * (en las esquinas, fuera de la píldora, se ve la pantalla; sin él ahí se asomaba el mapa).
         */
        init {
            if (bmp != null) p.shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            if (bg != null) pb.shader = BitmapShader(bg, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            else pb.color = Theme.BG
        }

        /** El hueco, en px de esta vista. */
        fun setHole(l: Float, t: Float, r: Float, b: Float, radius: Float) {
            hole.set(l, t, r, b)
            rad = radius
            dirty = true
            invalidate()
        }

        /**
         * Quieta, la máscara se pinta una vez en una imagen (por software) y después solo se copia: es lo más barato
         * para la GPU de los radios y lo más estable en el emulador de Android 14. Mientras el hueco se anima (live),
         * se dibuja como forma con el fondo de imagen, cuadro a cuadro.
         */
        private var live = false
        private var cache: Bitmap? = null
        private var cacheKey: String? = null
        private val cp = Paint(Paint.FILTER_BITMAP_FLAG)
        private val clear = Paint(Paint.ANTI_ALIAS_FLAG)

        fun setLive(on: Boolean) { if (live != on) { live = on; invalidate() } }

        private fun drawCached(c: Canvas, w: Int, h: Int, dxb: Int, dyb: Int, dxp: Int, dyp: Int): Boolean {
            val key = w.toString() + "x" + h + ":" + dxb + "," + dyb + ":" + dxp + "," + dyp + ":" + hole + ":" + rad
            if (cache == null || key != cacheKey) {
                try {
                    val cur = cache
                    if (cur == null || cur.width != w || cur.height != h) {
                        if (cur != null) cur.recycle()
                        cache = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    } else cur.eraseColor(0)
                } catch (e: Throwable) { cache = null; return false }
                val drawn = cache
                if (drawn == null) return false
                val cv = Canvas(drawn)
                val bgB = bg
                val bgH = bgHolder
                if (bgB != null && bgH != null && bgH.width > 0) {
                    cv.save()
                    cv.concat(mb)
                    cv.drawBitmap(bgB, 0f, 0f, cp)
                    cv.restore()
                } else cv.drawColor(Theme.BG)
                val bmpB = bmp
                val bmpH = holder
                if (bmpB != null && bmpH != null && bmpH.width > 0) {
                    cv.save()
                    cv.concat(m)
                    cv.drawBitmap(bmpB, 0f, 0f, cp)
                    cv.restore()
                }
                if (hole.width() > 0 && hole.height() > 0) {
                    clear.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
                    cv.drawRoundRect(hole, rad, rad, clear)
                }
                cacheKey = key
            }
            val shown = cache
            if (shown != null) c.drawBitmap(shown, 0f, 0f, null)
            return true
        }

        override fun onDetachedFromWindow() {
            super.onDetachedFromWindow()
            val cur = cache
            if (cur != null) { cur.recycle(); cache = null; cacheKey = null }
        }

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { dirty = true }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0 || h <= 0) return
            if (dirty) {
                path.reset()
                path.fillType = Path.FillType.EVEN_ODD
                path.addRect(-2f, -2f, w + 2, h + 2, Path.Direction.CW)
                if (hole.width() > 0 && hole.height() > 0) path.addRoundRect(hole, rad, rad, Path.Direction.CW)
                dirty = false
            }
            getLocationInWindow(la)
            var dxb = 0
            var dyb = 0
            var dxp = 0
            var dyp = 0
            val bgB = bg
            val bgH = bgHolder
            if (bgB != null && bgH != null && bgH.width > 0) {
                bgH.getLocationInWindow(lb)
                dxb = lb[0] - la[0]; dyb = lb[1] - la[1]
                mb.setScale(bgH.width / bgB.width.toFloat(), bgH.height / bgB.height.toFloat())
                mb.postTranslate(dxb.toFloat(), dyb.toFloat())
            }
            val bmpB = bmp
            val bmpH = holder
            if (bmpB != null && bmpH != null && bmpH.width > 0) {
                bmpH.getLocationInWindow(lb)
                dxp = lb[0] - la[0]; dyp = lb[1] - la[1]
                m.setScale(bmpH.width / bmpB.width.toFloat(), bmpH.height / bmpB.height.toFloat())
                m.postTranslate(dxp.toFloat(), dyp.toFloat())
            }
            if (!live && drawCached(c, w.toInt(), h.toInt(), dxb, dyb, dxp, dyp)) return
            // animándose: la forma con la pantalla detrás y encima la píldora con su brillo o su sombra
            if (bgB != null) pb.shader?.setLocalMatrix(mb)
            c.drawPath(path, pb)
            if (bmpB != null && bmpH != null && bmpH.width > 0) {
                p.shader?.setLocalMatrix(m)
                c.drawPath(path, p)
            }
        }
    }

    /** Aro de luz alrededor del hueco del mapa (círculo o píldora) y, en el círculo, una sombra suave hacia el borde. */
    class Ring(c: Context, private val k: Float, private val light: Boolean, private val accent: Int) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val v = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        private var rad = 0f
        private var round = 1f

        init {
            p.style = Paint.Style.STROKE
        }

        /** roundness: 1 = círculo (con sombra hacia el borde), 0 = píldora. */
        fun set(l: Float, t: Float, rt: Float, b: Float, radius: Float, roundness: Float) {
            r.set(l, t, rt, b)
            rad = radius
            round = roundness
            if (roundness > 0.01f && r.width() > 0) {
                val rr = Math.min(r.width(), r.height()) / 2
                v.shader = RadialGradient(r.centerX(), r.centerY(), rr,
                    intArrayOf(0x00000000, 0x00000000, if (light) 0x22000000 else 0x8C000000.toInt()),
                    floatArrayOf(0f, 0.62f, 1f), Shader.TileMode.CLAMP)
            }
            invalidate()
        }

        override fun onDraw(c: Canvas) {
            if (r.width() <= 0) return
            if (round > 0.01f) {
                v.alpha = Math.round(255f * round)
                c.drawRoundRect(r, rad, rad, v)
            }
            // brillo (dos trazos anchos y tenues) y el aro fino
            for (i in 0 until 2) {
                p.strokeWidth = (if (i == 0) 7f else 3.5f) * k
                p.color = Aurora.a(accent, if (light) (if (i == 0) 0.08f else 0.16f) else (if (i == 0) 0.14f else 0.26f))
                c.drawRoundRect(r, rad, rad, p)
            }
            p.strokeWidth = Math.max(1.2f, 1.6f * k)
            p.color = Aurora.a(accent, if (light) 0.75f else 0.85f)
            c.drawRoundRect(r, rad, rad, p)
        }
    }

    /** El logo oficial recortado en círculo (el disco negro con su aro rojo) con un resplandor del acento detrás. */
    class Logo(c: Context, private val bmp: Bitmap?, private val light: Boolean, private val accent: Int) : View(c) {
        private val g = Paint(Paint.ANTI_ALIAS_FLAG)
        private val a = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val m = Matrix()

        init {
            if (bmp != null) a.shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            val cx = w.toFloat() / 2f
            val cy = h.toFloat() / 2f
            val d = Math.min(w, h).toFloat() / 2f
            g.shader = RadialGradient(cx, cy, d,
                intArrayOf(Aurora.a(accent, if (light) 0.45f else 0.65f), Aurora.a(accent, if (light) 0.18f else 0.28f), Aurora.a(accent, 0f)),
                floatArrayOf(0f, 0.75f, 1f), Shader.TileMode.CLAMP)   // desde el centro (el disco tapa lo de adentro)
            val logo = bmp
            if (logo != null) {
                // el disco del logo ocupa ~80 % del dibujo; con 0,92 queda un aro rojo fino alrededor del negro
                val rr = d * 0.70f
                val crop = logo.width.toFloat() / 2f * 0.92f
                val sc = rr / crop
                m.setScale(sc, sc)
                m.postTranslate(cx - logo.width.toFloat() / 2f * sc, cy - logo.height.toFloat() / 2f * sc)
                a.shader?.setLocalMatrix(m)
            }
        }

        override fun onDraw(c: Canvas) {
            val cx = width.toFloat() / 2f
            val cy = height.toFloat() / 2f
            val d = Math.min(width, height).toFloat() / 2f
            if (d <= 0) return
            c.drawCircle(cx, cy, d, g)
            val logo = bmp
            if (logo != null) c.drawCircle(cx, cy, d * 0.70f, a)
        }
    }

    /**
     * Velocímetro de la referencia: cara redonda con aro de luz, escala arriba (abierta abajo) con la zona roja al
     * final y una aguja corta; el número grande en cursiva con la unidad al lado. Con el escáner OBD y «Revoluciones
     * junto al velocímetro», debajo del número aparecen la barra de las revoluciones y su valor. El límite de la vía
     * (navegación integrada) va abajo, en el hueco de la escala. Se acerca a la velocidad nueva cuadro a cuadro.
     */
    class Gauge(c: Context, private val k: Float) : View(c) {
        private var light = false
        private var mph = false
        private var ok = false
        private var accent = Theme.RED
        private var text = 0xFFF2F3F5.toInt()
        private var muted = 0xFF8C919A.toInt()
        private var max = 200f
        private var target = 0f
        private var value = 0f
        private var last = 0L
        private var limit = 0
        private val tach = Tach()
        private val face = Paint(Paint.ANTI_ALIAS_FLAG)
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG)
        private val tick = Paint(Paint.ANTI_ALIAS_FLAG)
        private val num = Paint(Paint.ANTI_ALIAS_FLAG)
        private val big = Paint(Paint.ANTI_ALIAS_FLAG)
        private val unit = Paint(Paint.ANTI_ALIAS_FLAG)
        private val zone = Paint(Paint.ANTI_ALIAS_FLAG)
        private val needle = Paint(Paint.ANTI_ALIAS_FLAG)
        private val bar = Paint(Paint.ANTI_ALIAS_FLAG)
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rc = RectF()

        init {
            ring.style = Paint.Style.STROKE
            tick.style = Paint.Style.STROKE
            tick.strokeCap = Paint.Cap.ROUND
            zone.style = Paint.Style.STROKE
            needle.style = Paint.Style.STROKE
            needle.strokeCap = Paint.Cap.ROUND
            bar.strokeCap = Paint.Cap.ROUND
            bar.style = Paint.Style.STROKE
            num.textAlign = Paint.Align.CENTER
            big.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD_ITALIC)
            unit.typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
        }

        fun setTheme(isLight: Boolean, accentColor: Int, textColor: Int, mutedColor: Int) {
            light = isLight
            accent = accentColor
            text = textColor
            muted = mutedColor
            requestFaces()
        }

        fun setUnit(isMph: Boolean) {
            mph = isMph
            max = if (isMph) 120f else 200f
            invalidate()
        }

        fun setLimit(l: Int) { if (l != limit) { limit = l; invalidate() } }

        fun setRpm(rpm: Float) { if (tach.set(rpm)) postInvalidateOnAnimation() }

        fun setSpeed(v: Float, hasFix: Boolean) {
            ok = hasFix
            val t = if (hasFix) Math.max(0f, Math.min(max * 1.05f, v)) else 0f
            if (t == target) { invalidate(); return }
            target = t
            if (last == 0L) last = SystemClock.uptimeMillis() - 16
            postInvalidateOnAnimation()
        }

        private fun requestFaces() {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w > 0 && h > 0) faces(w, h)
            invalidate()
        }

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) { faces(w.toFloat(), h.toFloat()) }

        private fun faces(w: Float, h: Float) {
            val cx = w / 2f
            val cy = h / 2f
            val r = Math.min(w, h) / 2f
            face.shader = RadialGradient(cx, cy - r * 0.15f, r,
                if (light) intArrayOf(0xFFF6F7F9.toInt(), 0xFFE6E8EC.toInt(), 0xFFD6D9DE.toInt())
                else intArrayOf(0xFF1E2234.toInt(), 0xFF141724.toInt(), 0xFF0B0D15.toInt()),
                floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        }

        override fun onDraw(c: Canvas) {
            val now = SystemClock.uptimeMillis()
            if (last != 0L) {
                val dt = Math.min(0.1f, Math.max(0f, (now - last).toFloat() / 1000f))
                value += (target - value) * (1f - Math.exp((-dt / TAU).toDouble()).toFloat())
                if (Math.abs(target - value) < 0.04f) { value = target; last = 0 }
                else { last = now; postInvalidateOnAnimation() }
            }
            if (tach.step()) postInvalidateOnAnimation()
            val w = width.toFloat()
            val h = height.toFloat()
            val cx = w / 2f
            val cy = h / 2f
            val R = Math.min(w, h) / 2f
            if (R <= 0) return
            val rf = R * 0.93f   // la cara; afuera queda el aro con su brillo
            // brillo y aro
            ring.strokeWidth = R * 0.08f
            ring.color = Aurora.a(accent, if (light) 0.07f else 0.12f)
            c.drawCircle(cx, cy, rf + R * 0.02f, ring)
            ring.strokeWidth = R * 0.035f
            ring.color = Aurora.a(accent, if (light) 0.14f else 0.24f)
            c.drawCircle(cx, cy, rf, ring)
            c.drawCircle(cx, cy, rf, face)
            ring.strokeWidth = Math.max(1.2f, R * 0.012f)
            ring.color = Aurora.a(accent, if (light) 0.7f else 0.8f)
            c.drawCircle(cx, cy, rf, ring)

            val frac = Math.max(0f, Math.min(1f, value / max))
            // zona roja: el último 20 % de la escala, cada vez más intensa
            val rz = rf * 0.86f
            rc.set(cx - rz, cy - rz, cx + rz, cy + rz)
            zone.strokeWidth = rf * 0.075f
            val seg = 8
            val segf = seg.toFloat()
            for (i in 0 until seg) {
                val a0 = START + SWEEP * (0.8f + 0.2f * i.toFloat() / segf)
                val sw = SWEEP * 0.2f / segf + 0.6f
                zone.color = Aurora.a(accent, 0.35f + 0.6f * (i.toFloat() + 1f) / segf)
                c.drawArc(rc, a0, sw, false, zone)
            }
            // rayitas: cada 10 (5 en mph), las grandes cada 20 (10) y números cada 40 (20)
            val minor = if (mph) 5 else 10
            val major = if (mph) 10 else 20
            val label = if (mph) 20 else 40
            num.textSize = rf * 0.105f
            num.color = Aurora.a(text, 0.72f)
            var v = 0
            while (v <= max) {
                val an = Math.toRadians((START + SWEEP * v.toFloat() / max).toDouble())
                val cs = Math.cos(an).toFloat()
                val sn = Math.sin(an).toFloat()
                val mj = v % major == 0
                val r0 = rf * (if (mj) 0.74f else 0.78f)
                val r1 = rf * 0.82f
                tick.strokeWidth = Math.max(1f, rf * (if (mj) 0.014f else 0.008f))
                tick.color = Aurora.a(text, if (mj) 0.6f else 0.28f)
                c.drawLine(cx + cs * r0, cy + sn * r0, cx + cs * r1, cy + sn * r1, tick)
                if (v % label == 0) {
                    val rl = rf * 0.62f
                    c.drawText(v.toString(), cx + cs * rl, cy + sn * rl - (num.ascent() + num.descent()) / 2f, num)
                }
                v += minor
            }
            // aguja corta junto a la escala, con brillo
            val na = Math.toRadians((START + SWEEP * frac).toDouble())
            val ncs = Math.cos(na).toFloat()
            val nsn = Math.sin(na).toFloat()
            val n0 = rf * 0.60f
            val n1 = rf * 0.92f
            needle.strokeWidth = rf * 0.075f
            needle.color = Aurora.a(accent, 0.22f)
            c.drawLine(cx + ncs * n0, cy + nsn * n0, cx + ncs * n1, cy + nsn * n1, needle)
            needle.strokeWidth = Math.max(2f, rf * 0.028f)
            needle.color = accent
            c.drawLine(cx + ncs * n0, cy + nsn * n0, cx + ncs * n1, cy + nsn * n1, needle)

            // número y unidad, centrados juntos
            val rpm = tach.visible()
            val n = if (ok) Math.round(if (value < 1.5f && target == 0f) 0f else value).toString() else "--"
            val u = if (mph) "mph" else "km/h"
            big.textSize = rf * 0.40f
            big.color = text
            unit.textSize = rf * 0.13f
            unit.color = Aurora.a(text, 0.85f)
            val nw = big.measureText(n)
            val uw = unit.measureText(u)
            val gap = rf * 0.05f
            val x0 = cx - (nw + gap + uw) / 2f
            val base = cy + rf * (if (rpm) 0.08f else 0.14f)
            c.drawText(n, x0, base, big)
            c.drawText(u, x0 + nw + gap, base, unit)

            // más corta que el hueco de la escala: los números 0 y 200 quedan libres a los lados
            val bw = rf * 0.62f
            val bx0 = cx - bw / 2
            val bx1 = cx + bw / 2
            if (rpm) {
                // barra de las revoluciones y su valor (como «Mode · Self» de la referencia)
                val by = cy + rf * 0.25f
                val rv = tach.value()
                bar.strokeWidth = rf * 0.045f
                bar.color = Aurora.a(text, if (light) 0.15f else 0.14f)
                c.drawLine(bx0, by, bx1, by, bar)
                val f = Math.max(0f, Math.min(1f, rv / Tach.MAX))
                if (f > 0.01f) {
                    bar.color = if (rv >= Tach.RED) accent else text
                    c.drawLine(bx0, by, bx0 + bw * f, by, bar)
                }
                unit.textSize = rf * 0.10f
                unit.color = muted
                unit.textAlign = Paint.Align.LEFT
                c.drawText("RPM", bx0, by + rf * 0.17f, unit)
                unit.textAlign = Paint.Align.RIGHT
                unit.color = if (rv >= Tach.RED) accent else text
                unit.textSize = rf * 0.115f
                c.drawText(I18n.integer((Math.round(rv / 50f) * 50).toLong()), bx1, by + rf * 0.17f, unit)
                unit.textAlign = Paint.Align.LEFT
            }
            // límite de la vía, abajo en el hueco de la escala
            if (limit > 0) {
                val lr = rf * (if (rpm) 0.11f else 0.14f)
                val ly = cy + rf * (if (rpm) 0.66f else 0.58f)
                val over = ok && value > limit + 2
                dot.style = Paint.Style.FILL
                dot.color = if (light) 0xFFFFFFFF.toInt() else 0xFF17191D.toInt()
                c.drawCircle(cx, ly, lr, dot)
                dot.style = Paint.Style.STROKE
                dot.strokeWidth = Math.max(1.5f, lr * 0.16f)
                dot.color = if (over) 0xFFFF453A.toInt() else if (light) 0xFFC9CDD3.toInt() else 0xFF3A3E45.toInt()
                c.drawCircle(cx, ly, lr, dot)
                dot.style = Paint.Style.FILL
                num.color = text
                num.textSize = lr * (if (limit >= 100) 0.78f else 0.92f)
                num.typeface = Typeface.DEFAULT_BOLD
                c.drawText(limit.toString(), cx, ly - (num.ascent() + num.descent()) / 2f, num)
                num.typeface = Typeface.DEFAULT
            }
        }

        private companion object {
            const val START = 150f
            const val SWEEP = 240f
            const val TAU = 0.42f
        }
    }

    /** Pestaña de la píldora (abajo al centro): forma de trapecio con las esquinas redondas. */
    class Tab(c: Context, private val k: Float, private val light: Boolean, private val accent: Int) : FrameLayout(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()

        init {
            setWillNotDraw(false)
        }

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            val hf = h.toFloat()
            val wf = w.toFloat()
            val sl = hf * 0.55f
            val r = hf * 0.32f
            path.reset()
            path.moveTo(0f, hf)
            path.cubicTo(sl * 0.45f, hf, sl * 0.5f, 0f, sl + r * 0.2f, 0f)
            path.lineTo(wf - sl - r * 0.2f, 0f)
            path.cubicTo(wf - sl * 0.5f, 0f, wf - sl * 0.45f, hf, wf, hf)
            path.close()
            p.shader = LinearGradient(0f, 0f, 0f, hf,
                if (light) intArrayOf(0xFFF6F7F9.toInt(), 0xFFE9EBEE.toInt()) else intArrayOf(0xFF22232A.toInt(), 0xFF17181D.toInt()),
                null, Shader.TileMode.CLAMP)
        }

        override fun onDraw(c: Canvas) {
            p.style = Paint.Style.FILL
            c.drawPath(path, p)
            val sh = p.shader
            p.shader = null
            p.style = Paint.Style.STROKE
            p.strokeWidth = Math.max(1f, 1.2f * k)
            p.color = if (light) 0xFFC9CCD2.toInt() else Aurora.a(accent, 0.5f)
            c.drawPath(path, p)
            p.shader = sh
        }
    }

    /** Botón de volumen: parlante de trazo con «−» o «+». */
    class Vol(c: Context, color: Int, private val up: Boolean) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()

        init {
            p.color = color
            p.strokeCap = Paint.Cap.ROUND
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val kk = Math.min(w, h) / 24f
            c.save()
            c.translate((w - 24f * kk) / 2, (h - 24f * kk) / 2)
            path.reset()
            path.moveTo(3 * kk, 9.5f * kk)
            path.lineTo(6.5f * kk, 9.5f * kk)
            path.lineTo(11 * kk, 5.5f * kk)
            path.lineTo(11 * kk, 18.5f * kk)
            path.lineTo(6.5f * kk, 14.5f * kk)
            path.lineTo(3 * kk, 14.5f * kk)
            path.close()
            p.style = Paint.Style.FILL
            c.drawPath(path, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 1.8f * kk
            c.drawLine(14.5f * kk, 12 * kk, 21 * kk, 12 * kk, p)
            if (up) c.drawLine(17.75f * kk, 8.75f * kk, 17.75f * kk, 15.25f * kk, p)
            c.restore()
        }
    }

    /** Fondo del botón de reproducir: círculo del color de acento con un resplandor suave alrededor. */
    class PlayBg(private val accent: Int, private val light: Boolean) : android.graphics.drawable.Drawable() {
        private val g = Paint(Paint.ANTI_ALIAS_FLAG)
        private val f = Paint(Paint.ANTI_ALIAS_FLAG)
        private var lastR = -1f

        init {
            f.color = accent
        }

        override fun draw(c: Canvas) {
            val b = bounds
            val cx = b.exactCenterX()
            val cy = b.exactCenterY()
            val R = Math.min(b.width(), b.height()).toFloat() / 2f
            if (R != lastR) {
                g.shader = RadialGradient(cx, cy, R, intArrayOf(Aurora.a(accent, if (light) 0.34f else 0.5f), Aurora.a(accent, if (light) 0.26f else 0.4f), Aurora.a(accent, 0f)),
                    floatArrayOf(0f, 0.76f, 1f), Shader.TileMode.CLAMP)
                lastR = R
            }
            c.drawCircle(cx, cy, R, g)
            c.drawCircle(cx, cy, R * 0.76f, f)
        }

        override fun setAlpha(a: Int) { }
        override fun setColorFilter(cf: android.graphics.ColorFilter?) { }
        override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT
    }

    // ── miniatura para la galería ──

    /** Miniatura con la misma distribución que buildCockpit en Main. */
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

        private fun stroke(c: Canvas, l: Float, t: Float, rt: Float, b: Float, rad: Float, color: Int, sw: Float) {
            p.shader = null
            p.style = Paint.Style.STROKE
            p.strokeWidth = sw
            p.color = color
            r.set(l, t, rt, b)
            c.drawRoundRect(r, rad, rad, p)
            p.style = Paint.Style.FILL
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
            val gap = u * 0.03f
            val topH = u * 0.075f
            val sw = Math.max(1f, s * 0.8f)
            // barra de arriba: Android Auto y CarPlay a la izquierda, íconos a la derecha
            val bx = pad + (if (portrait) 0f else u * 0.17f)
            rr(c, bx, pad + topH * 0.15f, bx + u * 0.13f, pad + topH * 0.75f, topH * 0.3f, glass(light))
            for (i in 0 until 3) {
                p.color = Aurora.a(muted, 0.9f)
                c.drawCircle(w - pad - u * 0.02f - i.toFloat() * u * 0.05f, pad + topH * 0.45f, u * 0.012f, p)
            }
            val top = pad + topH + gap * 0.5f
            var x0 = pad
            val x1 = w - pad
            val bottom = h - pad
            if (!portrait) {
                // barra de apps a la izquierda
                val rw = u * 0.13f
                rr(c, pad, top, pad + rw, bottom, crad, glass(light))
                for (i in 0 until 6) {
                    p.color = Aurora.a(text, 0.6f)
                    c.drawCircle(pad + rw / 2, top + (bottom - top) * (i.toFloat() + 0.5f) / 6f, rw * 0.15f, p)
                }
                x0 = pad + rw + gap
            }
            val cardsH = (bottom - top) * (if (portrait) 0.42f else 0.33f)
            val pillB = bottom - cardsH - gap
            val pillH = if (portrait) Math.min(pillB - top, (x1 - x0) * 0.42f) else pillB - top
            pill(c, x0, top, x1, top + pillH, acc, text, muted, sw)
            val cy = top + pillH + gap
            if (!portrait) {
                val cw = (x1 - x0 - gap) / 2
                player(c, x0, cy, cw, bottom - cy, crad, text, muted, acc)
                maint(c, x0 + cw + gap, cy, cw, bottom - cy, crad, text, muted, acc)
            } else {
                val ch = (bottom - cy - gap) / 2
                player(c, x0, cy, x1 - x0, ch, crad, text, muted, acc)
                maint(c, x0, cy + ch + gap, x1 - x0, ch, crad, text, muted, acc)
            }
            if (selected) stroke(c, 1.25f * s, 1.25f * s, w - 1.25f * s, h - 1.25f * s, rad, Theme.RED, 2.5f * s)
        }

        private fun pill(c: Canvas, l: Float, t: Float, rt: Float, b: Float, acc: Int, text: Int, muted: Int, sw: Float) {
            val hh = b - t
            val ro = hh / 2
            rr(c, l, t, rt, b, ro, if (light) 0xFFEDEEF1.toInt() else 0xFF1C1D23.toInt())
            stroke(c, l, t, rt, b, ro, if (light) 0xFFC9CCD2.toInt() else Aurora.a(acc, 0.6f), sw)
            val ins = hh * 0.06f
            val il = l + ins
            val it = t + ins
            val ir = rt - ins
            val ib = b - ins
            val ih = ib - it
            rr(c, il, it, ir, ib, ih / 2, if (light) 0xFFDDE0E4.toInt() else 0xFF060608.toInt())
            val d = ih * 0.86f
            val cyy = it + ih / 2
            val gx = il + ih / 2
            val mx = ir - ih / 2
            // velocímetro
            p.color = if (light) 0xFFE9EBEE.toInt() else 0xFF161A28.toInt()
            c.drawCircle(gx, cyy, d / 2, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = sw
            p.color = acc
            c.drawCircle(gx, cyy, d / 2, p)
            r.set(gx - d * 0.4f, cyy - d * 0.4f, gx + d * 0.4f, cyy + d * 0.4f)
            p.strokeWidth = d * 0.06f
            c.drawArc(r, -60f, 50f, false, p)
            p.style = Paint.Style.FILL
            rr(c, gx - d * 0.2f, cyy - d * 0.08f, gx + d * 0.16f, cyy + d * 0.06f, d * 0.03f, Aurora.a(text, 0.9f))
            // mapa
            p.color = if (light) 0xFFE4E0D6.toInt() else 0xFF20232A.toInt()
            c.drawCircle(mx, cyy, d / 2, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = sw
            p.color = Aurora.a(muted, 0.4f)
            for (i in -2..2) c.drawLine(mx - d * 0.4f, cyy + i.toFloat() * d * 0.16f, mx + d * 0.4f, cyy + i.toFloat() * d * 0.12f, p)
            p.color = acc
            p.strokeWidth = sw * 1.6f
            c.drawLine(mx - d * 0.12f, cyy + d * 0.25f, mx + d * 0.05f, cyy - d * 0.05f, p)
            c.drawLine(mx + d * 0.05f, cyy - d * 0.05f, mx + d * 0.18f, cyy - d * 0.2f, p)
            p.strokeWidth = sw
            c.drawCircle(mx, cyy, d / 2, p)
            p.style = Paint.Style.FILL
            // logo chico al medio
            val lc = (gx + mx) / 2
            val lr = ih * 0.17f
            p.color = Aurora.a(acc, 0.3f)
            c.drawCircle(lc, cyy, lr * 1.35f, p)
            p.color = acc
            c.drawCircle(lc, cyy, lr, p)
            p.color = 0xFF0A0A0C.toInt()
            c.drawCircle(lc, cyy, lr * 0.8f, p)
            // pestaña
            val tw = (mx - gx) * 0.5f
            rr(c, lc - tw / 2, ib - ih * 0.12f, lc + tw / 2, ib + ins * 0.4f, ih * 0.05f, if (light) 0xFFF3F4F6.toInt() else 0xFF22232A.toInt())
        }

        private fun card(c: Canvas, x: Float, y: Float, w: Float, hh: Float, rad: Float) {
            if (light) rr(c, x, y + rad * 0.2f, x + w, y + hh + rad * 0.3f, rad, 0x121C2230)
            rr(c, x, y, x + w, y + hh, rad, glass(light))
            if (!light) stroke(c, x, y, x + w, y + hh, rad, glassEdge(false), Math.max(1f, s * 0.6f))
        }

        private fun player(c: Canvas, x: Float, y: Float, w: Float, hh: Float, rad: Float, text: Int, muted: Int, acc: Int) {
            card(c, x, y, w, hh, rad)
            val d = hh * 0.62f
            val cx = x + hh * 0.1f + d / 2
            val cyy = y + hh / 2
            p.color = Aurora.a(acc, 0.3f)
            c.drawCircle(cx, cyy, d * 0.6f, p)
            p.color = acc
            c.drawCircle(cx, cyy, d / 2, p)
            val tx = cx + d / 2 + hh * 0.12f
            val tr = x + w - hh * 0.1f
            rr(c, tx, y + hh * 0.18f, tx + (tr - tx) * 0.5f, y + hh * 0.28f, hh * 0.04f, Aurora.a(text, 0.9f))
            rr(c, tx, y + hh * 0.34f, tx + (tr - tx) * 0.32f, y + hh * 0.41f, hh * 0.03f, Aurora.a(muted, 0.8f))
            rr(c, tx, y + hh * 0.52f, tr, y + hh * 0.55f, hh * 0.015f, Aurora.a(muted, 0.4f))
            rr(c, tx, y + hh * 0.52f, tx + (tr - tx) * 0.6f, y + hh * 0.55f, hh * 0.015f, text)
            val by = y + hh * 0.75f
            for (i in 0 until 5) {
                val bx = tx + (tr - tx) * (i.toFloat() + 0.5f) / 5f
                p.color = if (i == 2) acc else Aurora.a(text, 0.7f)
                c.drawCircle(bx, by, hh * (if (i == 2) 0.09f else 0.04f), p)
            }
        }

        private fun maint(c: Canvas, x: Float, y: Float, w: Float, hh: Float, rad: Float, text: Int, muted: Int, acc: Int) {
            card(c, x, y, w, hh, rad)
            val px = x + w * 0.07f
            rr(c, px, y + hh * 0.12f, px + w * 0.5f, y + hh * 0.26f, hh * 0.07f, tile(light))
            p.color = acc
            c.drawCircle(px + hh * 0.07f, y + hh * 0.19f, hh * 0.025f, p)
            for (i in 0 until 3) {
                val ly = y + hh * (0.44f + i.toFloat() * 0.17f)
                p.color = Aurora.a(text, 0.8f)
                c.drawCircle(px + hh * 0.02f, ly, hh * 0.018f, p)
                rr(c, px + hh * 0.07f, ly - hh * 0.035f, px + w * (0.5f - i.toFloat() * 0.06f), ly + hh * 0.035f, hh * 0.03f, Aurora.a(text, 0.8f))
                rr(c, x + w * 0.74f, ly - hh * 0.025f, x + w * 0.9f, ly + hh * 0.025f, hh * 0.02f, Aurora.a(muted, 0.7f))
            }
        }
    }
}
