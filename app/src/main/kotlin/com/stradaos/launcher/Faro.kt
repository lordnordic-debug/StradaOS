package com.stradaos.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.View

/**
 * Tema premium «Faro» (Bloque 16, 2.25). Diseño propio de StradaOS: fondo carbón (o perla en claro) con un haz de luz
 * diagonal que cruza de abajo a la izquierda hasta arriba a la derecha; columna izquierda con el velocímetro arriba y
 * un carro en vista cenital abajo (con los faros encendidos en el modo oscuro); el mapa en trazo fino en el centro;
 * clima y mantenimientos a la derecha; reproductor horizontal debajo y una barra de apps compacta.
 *
 * Rendimiento (Picanto: Android 4.2, GPU modesta): el fondo, el carro con su sombra y la capa de los faros se pintan
 * UNA vez en imágenes del tamaño exacto de la pantalla y quedan guardadas. Encender o apagar los faros solo cambia la
 * opacidad de su capa. Los íconos se dibujan con trazos (nítidos a cualquier tamaño, sin PNG nuevos).
 */
class Faro private constructor() {
    companion object {
        const val ID = "faro"

        // ── colores (oscuro / claro) ──
        @JvmStatic
        fun base(l: Boolean): Int = if (Prem.carb()) Carbono.base(l) else if (Prem.cards()) Cards.base(l) else if (Prem.cockpit()) Cockpit.base(l) else if (l) 0xFFECEEF1.toInt() else 0xFF0B0C0F.toInt()

        private fun base0(l: Boolean): Int = if (l) 0xFFECEEF1.toInt() else 0xFF0B0C0F.toInt()

        @JvmStatic
        fun glass(l: Boolean): Int = if (Prem.carb()) Carbono.glass(l) else if (Prem.cards()) Cards.glass(l) else if (Prem.cockpit()) Cockpit.glass(l) else if (l) 0xCCFFFFFF.toInt() else 0x9E1A1C21.toInt()

        private fun glass0(l: Boolean): Int = if (l) 0xCCFFFFFF.toInt() else 0x9E1A1C21.toInt()

        @JvmStatic
        fun glassEdge(l: Boolean): Int = if (Prem.carb()) Carbono.glassEdge(l) else if (Prem.cards()) Cards.glassEdge(l) else if (Prem.cockpit()) Cockpit.glassEdge(l) else if (l) 0xE6FFFFFF.toInt() else 0x17FFFFFF

        private fun glassEdge0(l: Boolean): Int = if (l) 0xE6FFFFFF.toInt() else 0x17FFFFFF

        @JvmStatic
        fun pill(l: Boolean): Int = if (Prem.carb()) Carbono.pill(l) else if (Prem.cards()) Cards.pill(l) else if (Prem.cockpit()) Cockpit.pill(l) else if (l) 0xD9FFFFFF.toInt() else 0xE6141519.toInt()

        private fun pill0(l: Boolean): Int = if (l) 0xD9FFFFFF.toInt() else 0xE6141519.toInt()

        @JvmStatic
        fun pillEdge(l: Boolean): Int = if (Prem.carb()) Carbono.pillEdge(l) else if (Prem.cards()) Cards.pillEdge(l) else if (Prem.cockpit()) Cockpit.pillEdge(l) else if (l) 0xF2FFFFFF.toInt() else 0x1AFFFFFF

        @JvmStatic
        fun pillIcon(l: Boolean): Int = if (Prem.carb()) Carbono.pillIcon(l) else if (Prem.cards()) Cards.pillIcon(l) else if (Prem.cockpit()) Cockpit.pillIcon(l) else if (l) 0xFF1C1E23.toInt() else 0xFFEDEEF1.toInt()

        @JvmStatic
        fun soft(l: Boolean): Int = if (Prem.carb()) Carbono.soft(l) else if (Prem.cards()) Cards.soft(l) else if (Prem.cockpit()) Cockpit.soft(l) else if (l) 0x0F000000 else 0x14FFFFFF

        /** Recuadro de los botones de la barra y de los controles del mapa. */
        @JvmStatic
        fun tile(l: Boolean): Int = if (Prem.carb()) Carbono.tile(l) else if (Prem.cards()) Cards.tile(l) else if (Prem.cockpit()) Cockpit.tile(l) else if (l) 0xFFFFFFFF.toInt() else 0xFF202328.toInt()

        private fun tile0(l: Boolean): Int = if (l) 0xFFFFFFFF.toInt() else 0xFF202328.toInt()

        @JvmStatic
        fun track(l: Boolean): Int = if (Prem.carb()) Carbono.track(l) else if (Prem.cards()) Cards.track(l) else if (Prem.cockpit()) Cockpit.track(l) else if (l) 0xFFD8DBE0.toInt() else 0xFF2A2D33.toInt()

        private fun track0(l: Boolean): Int = if (l) 0xFFD8DBE0.toInt() else 0xFF2A2D33.toInt()

        /**
         * Mapa como en Cobalto: las teselas de siempre, translúcidas sobre el fondo y en el tono del tema. Nivel ya resuelto
         * (0 baja, 1 media, 2 alta; «Auto» se resuelve en Main según la pantalla). Baja es el aspecto suave que se ve bien
         * en pantallas buenas (S23). En las pantallas sencillas de los radios los grises oscuros se aplastan hacia el negro
         * y los claros se lavan: media y alta suben la opacidad, el contraste y devuelven parte del color.
         */
        @JvmField
        var mapLevel = 0

        @JvmStatic
        fun mapAlpha(l: Boolean): Float {
            if (mapLevel <= 0) return 0.50f
            if (mapLevel == 1) return if (l) 0.72f else 0.80f
            return if (l) 0.92f else 1f
        }

        /** Filtro de color del mapa: saturación, contraste (alrededor del tono del terreno) y un toque azul en oscuro. */
        @JvmStatic
        fun mapTone(l: Boolean): ColorMatrixColorFilter {
            val sat: Float
            val con: Float
            val pivot = if (l) 240f else 50f
            val tint: FloatArray
            if (mapLevel <= 0) {
                sat = if (l) 0.22f else 0.18f
                con = 1f
                tint = if (l) floatArrayOf(0.98f, 0.99f, 1.03f) else floatArrayOf(0.92f, 0.98f, 1.12f)
            } else if (mapLevel == 1) {
                sat = if (l) 0.45f else 0.40f
                con = if (l) 1.20f else 1.32f
                tint = if (l) floatArrayOf(0.98f, 0.995f, 1.025f) else floatArrayOf(0.93f, 0.98f, 1.10f)
            } else {
                sat = if (l) 0.80f else 0.85f
                con = if (l) 1.12f else 1.25f
                tint = floatArrayOf(1f, 1f, if (l) 1.01f else 1.03f)
            }
            val m = ColorMatrix()
            m.setSaturation(sat)
            val off = pivot * (1f - con)
            m.postConcat(ColorMatrix(floatArrayOf(con, 0f, 0f, 0f, off, 0f, con, 0f, 0f, off, 0f, 0f, con, 0f, off, 0f, 0f, 0f, 1f, 0f)))
            val t = ColorMatrix()
            t.setScale(tint[0], tint[1], tint[2], 1f)
            m.postConcat(t)
            return ColorMatrixColorFilter(m)
        }

        @JvmField
        val COPPER = 0xFFE7B08A.toInt()

        @JvmField
        val COPPER_LIGHT = 0xFFF6E7DA.toInt()

        @JvmField
        val COPPER_DEEP = 0xFFC98B5E.toInt()

        @JvmField
        val WARM = 0xFFFFF4E0.toInt()

        @JvmField
        val LAVENDER = 0xFFC9C4FF.toInt()

        /** Barra de color de un mantenimiento según lo que falta (fracción del intervalo). */
        @JvmStatic
        fun urgency(f: Double, l: Boolean): Int {
            if (f <= 0.0) return if (l) 0xFFE5372C.toInt() else 0xFFFF453A.toInt()      // vencido
            if (f < 0.15) return if (l) 0xFFF08A00.toInt() else 0xFFFF9F0A.toInt()    // ya casi
            if (f < 0.40) return if (l) 0xFFD9A400.toInt() else 0xFFFFD60A.toInt()    // se acerca
            if (f < 0.70) return if (l) 0xFF0A6CE0.toInt() else 0xFF0A84FF.toInt()    // programado
            return if (l) 0xFF22A447.toInt() else 0xFF30D158.toInt()                  // lejos
        }

        @JvmField
        val CAR_COLORS = arrayOf("silver", "white", "black", "red", "blue")

        @JvmField
        val CAR_NAMES = arrayOf("Plata", "Blanco", "Negro", "Rojo", "Azul")

        @JvmStatic
        fun car(pref: String): String {
            for (c in CAR_COLORS) if (c == pref) return c
            return "silver"
        }

        // ── fondo ──

        /**
         * Base carbón o perla con un haz de luz diagonal (de abajo a la izquierda hasta arriba a la derecha) que se apaga
         * hacia abajo a la izquierda, un reflejo de borde nítido (como un vidrio) y un brillo suave detrás del velocímetro.
         */
        @JvmStatic
        fun paint(c: Canvas, w: Float, h: Float, light: Boolean, accent: Int) {
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
            val tall = h > w * 1.05f
            val base = base0(light)
            p.shader = LinearGradient(0f, 0f, w, h,
                if (light) intArrayOf(0xFFF4F5F7.toInt(), 0xFFECEEF1.toInt(), 0xFFE1E4E8.toInt())
                else intArrayOf(0xFF121317.toInt(), 0xFF0B0C0F.toInt(), 0xFF060709.toInt()),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            // brillo detrás del velocímetro (arriba a la izquierda; en vertical, a la izquierda del medio)
            val gx = if (tall) w * 0.22f else w * 0.155f
            val gy = if (tall) h * 0.56f else h * 0.20f
            val gr = Math.min(w, h) * (if (tall) 0.36f else 0.36f)
            p.shader = RadialGradient(gx, gy, gr, intArrayOf(Aurora.a(if (light) 0xFFFFFFFF.toInt() else LAVENDER, if (light) 0.85f else 0.05f),
                Aurora.a(if (light) 0xFFFFFFFF.toInt() else LAVENDER, if (light) 0.30f else 0.015f), 0), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            // haz diagonal: banda suave perpendicular a la diagonal (0,h)→(w,0)
            val diag = Math.hypot(w.toDouble(), h.toDouble()).toFloat()
            val nx = h / diag
            val ny = w / diag
            val cx = w * 0.56f
            val cy = h * 0.54f
            val bw = diag * (if (light) 0.24f else 0.20f)
            val core = if (light) 0xFFFFFFFF.toInt() else 0xFFC9D3E6.toInt()
            val a = if (light) 0.80f else 0.17f
            p.shader = LinearGradient(cx - nx * bw, cy - ny * bw, cx + nx * bw, cy + ny * bw,
                intArrayOf(0, Aurora.a(core, a * 0.30f), Aurora.a(core, a), Aurora.a(core, a * 0.30f), 0),
                floatArrayOf(0f, 0.28f, 0.5f, 0.72f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            // reflejo de borde nítido, paralelo al haz y un poco más abajo
            val ox = cx + nx * bw * 0.55f
            val oy = cy + ny * bw * 0.55f
            val sw = diag * 0.10f
            val a2 = if (light) 0.45f else 0.06f
            p.shader = LinearGradient(ox - nx * sw, oy - ny * sw, ox + nx * sw, oy + ny * sw,
                intArrayOf(0, Aurora.a(core, a2 * 0.5f), Aurora.a(core, a2), 0, 0),
                floatArrayOf(0f, 0.40f, 0.5f, 0.506f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            // el haz se apaga hacia abajo a la izquierda (encima, el color de la base cada vez más opaco)
            p.shader = LinearGradient(0f, h, w * 0.5f, h * 0.5f, intArrayOf(Aurora.a(base, if (light) 0.55f else 0.70f), Aurora.a(base, 0f)),
                null, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w, h, p)
            p.shader = null
        }

        /** Grano muy fino (menos que Aurora): evita las bandas del degradado sin ensuciar el carbón. */
        @JvmStatic
        fun grain(light: Boolean): Int = if (light) 5 else 7

        // ── tarjetas ──

        // ── íconos de trazo fino ──

        const val I_SUN = 1
        const val I_MOON = 2
        const val I_CLOUD = 3
        const val I_SUN_CLOUD = 4
        const val I_MOON_CLOUD = 5
        const val I_RAIN = 6
        const val I_DRIZZLE = 7
        const val I_STORM = 8
        const val I_SNOW = 9
        const val I_FOG = 10
        const val I_DROP = 11
        const val I_UMBRELLA = 12
        const val I_SEARCH = 13
        const val I_PLUS = 14
        const val I_MINUS = 15
        const val I_LOCATE = 16
        const val I_PREV = 17
        const val I_NEXT = 18
        const val I_PLAY = 19
        const val I_PAUSE = 20
        const val I_APPS = 21

        /** Código del clima (WMO) → ícono de trazo. */
        @JvmStatic
        fun weatherIcon(code: Int, day: Boolean): Int {
            if (code == 0) return if (day) I_SUN else I_MOON
            if (code <= 2) return if (day) I_SUN_CLOUD else I_MOON_CLOUD
            if (code == 3) return I_CLOUD
            if (code == 45 || code == 48) return I_FOG
            if (code >= 51 && code <= 57) return I_DRIZZLE
            if ((code >= 61 && code <= 67) || (code >= 80 && code <= 82)) return I_RAIN
            if ((code >= 71 && code <= 77) || code == 85 || code == 86) return I_SNOW
            if (code >= 95) return I_STORM
            return I_CLOUD
        }

        // ── carro en vista cenital ──

        const val CAR_ASPECT = 279f / 640f          // ancho / alto de las imágenes

        const val LAMP_X = 0.21f
        const val LAMP_Y = 0.066f   // faros (fracción del recuadro del carro)

        const val TAIL_X = 0.24f
        const val TAIL_Y = 0.955f   // luces traseras

        /**
         * Recuadro del carro dentro de una vista de vw×vh px. La sombra (difuminada, corrida a la derecha y abajo) queda
         * entera DENTRO de la vista: así nunca se ve cortada en la base ni a los lados.
         */
        @JvmStatic
        fun carRect(vw: Float, vh: Float): RectF {
            val ch = Math.min(vh / 1.16f, vw / 1.62f / CAR_ASPECT)
            val cw = ch * CAR_ASPECT
            val slack = Math.max(0f, vh - ch * 1.16f)
            val l = (vw - cw) / 2
            val t = ch * 0.045f + slack * 0.3f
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

        /** Achica de a mitades hasta quedar a menos del doble y luego al tamaño exacto (sin dientes al reducir mucho). */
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

        /** El carro del color elegido, recortado (JPG + máscara de transparencia), al tamaño exacto. */
        @JvmStatic
        fun carBitmap(ctx: Context, color: String, w: Int, h: Int, dark: Boolean): Bitmap? {
            val key = "$color:${w}x$h:$dark"
            val hit = carCache[key]
            if (hit != null && !hit.isRecycled) return hit
            val jpg = asset(ctx, "faro/car_$color.jpg")
            val mask = asset(ctx, "faro/car_${color}_a.png")
            if (jpg == null || mask == null || w <= 0 || h <= 0) return null
            val b: Bitmap
            try {
                val sj = scaled(jpg, w, h)
                val sm = scaled(mask, w, h)
                if (sj !== jpg) jpg.recycle()
                if (sm !== mask) mask.recycle()
                b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                val cv = Canvas(b)
                val pp = Paint(Paint.FILTER_BITMAP_FLAG)
                if (dark) {
                    val k = 0.86f
                    pp.colorFilter = ColorMatrixColorFilter(floatArrayOf(k, 0f, 0f, 0f, 0f, 0f, k, 0f, 0f, 0f, 0f, 0f, k, 0f, 0f, 0f, 0f, 0f, 1f, 0f))
                }
                cv.drawBitmap(sj, 0f, 0f, pp)
                // máscara: el canal rojo de la imagen en grises pasa a ser la transparencia (DST_IN)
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

    /**
     * Tarjeta translúcida con borde de luz. En claro lleva una sombra suave (capas de rectángulos redondeados muy
     * tenues, sin desenfoque: barato en Android 4.1). La tarjeta se dibuja «m» px adentro de la vista: ese margen es
     * para la sombra.
     */
    class Card(private val light: Boolean, radiusPx: Float, marginPx: Float, scale: Float) : Drawable() {
        private val r = radiusPx
        private val m = marginPx
        private val k = scale
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val b = RectF()

        override fun draw(c: Canvas) {
            val bd = bounds
            val l = bd.left.toFloat()
            val t = bd.top.toFloat()
            val rt = bd.right.toFloat()
            val bt = bd.bottom.toFloat()
            b.set(l + m, t + m, rt - m, bt - m)
            p.style = Paint.Style.FILL
            if (light) {
                // sombra: 6 capas que crecen y bajan un poco, cada vez más tenues
                for (i in 5 downTo 0) {
                    val g = (i + 1).toFloat() * 1.1f * k
                    p.color = Aurora.a(0xFF1C2230.toInt(), 0.018f + (5 - i).toFloat() * 0.004f)
                    b.set(l + m - g, t + m - g * 0.5f + 2.5f * k, rt - m + g, bt - m + g + 2.5f * k)
                    c.drawRoundRect(b, r + g, r + g, p)
                }
                b.set(l + m, t + m, rt - m, bt - m)
            }
            p.color = glass(light)
            c.drawRoundRect(b, r, r, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = Math.max(1f, k)
            p.color = glassEdge(light)
            c.drawRoundRect(b, r, r, p)
        }

        override fun setAlpha(a: Int) { }
        override fun setColorFilter(cf: ColorFilter?) { }
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /** Vista con un ícono de trazo (caja de 24 unidades escalada a la vista). */
    class Icon(c: Context, private var type: Int, private var color: Int) : View(c) {
        private var stroke = 1.6f
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        private val o = RectF()
        private val cl = Path()
        private val mx = android.graphics.Matrix()

        init {
            p.strokeCap = Paint.Cap.ROUND
            p.strokeJoin = Paint.Join.ROUND
            // por software: el recorte de la nube (clipPath) no funciona con la GPU en Android 4.1–4.2. Son vistas chicas.
            if (type == I_SUN_CLOUD || type == I_MOON_CLOUD) setLayerType(LAYER_TYPE_SOFTWARE, null)
        }

        fun set(t: Int) {
            if (t == type) return
            type = t
            if ((t == I_SUN_CLOUD || t == I_MOON_CLOUD) && layerType != LAYER_TYPE_SOFTWARE) setLayerType(LAYER_TYPE_SOFTWARE, null)
            invalidate()
        }

        fun setColor(c: Int) { if (c != color) { color = c; invalidate() } }

        /** Grosor del trazo en unidades de la caja de 24 (1,6 por defecto). */
        fun setStroke(st: Float) { stroke = st; invalidate() }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val sz = Math.min(w, h)
            if (sz <= 0) return
            c.save()
            c.translate((w - sz) / 2, (h - sz) / 2)
            c.scale(sz / 24f, sz / 24f)
            p.color = color
            p.style = Paint.Style.STROKE
            p.strokeWidth = stroke
            draw(c, type)
            c.restore()
        }

        private fun line(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float) { c.drawLine(x1, y1, x2, y2, p) }

        /** Nube: círculo grande (centro 9,12 r 8) y uno chico a la derecha (centro 18,15 r 5), base recta. */
        private fun cloudPath(dx: Float, dy: Float, k: Float): Path {
            cl.reset()
            cl.moveTo(18f, 10f)
            cl.lineTo(16.74f, 10f)
            o.set(1f, 4f, 17f, 20f)
            cl.arcTo(o, -14.5f, -255.5f)
            cl.lineTo(18f, 20f)
            o.set(13f, 10f, 23f, 20f)
            cl.arcTo(o, 90f, -180f)
            cl.close()
            mx.setScale(k, k, 12f, 12f)
            mx.postTranslate(dx, dy)
            cl.transform(mx)
            return cl
        }

        private fun cloud(c: Canvas, dx: Float, dy: Float, k: Float) { c.drawPath(cloudPath(dx, dy, k), p) }

        /** Sol o luna detrás de la nube: lo que queda adentro de la nube no se dibuja (recorte; la vista va por software). */
        private fun behindCloud(c: Canvas, sun: Boolean, dx: Float, dy: Float, k: Float) {
            val cp = cloudPath(dx, dy, k)
            c.save()
            try { c.clipPath(cp, android.graphics.Region.Op.DIFFERENCE) } catch (ignored: Throwable) { }
            if (sun) sun(c, 8.4f, 8.4f, 3.4f) else moon(c, 8.8f, 8.8f, 5.6f)
            c.restore()
            c.drawPath(cloudPath(dx, dy, k), p)
        }

        private fun sun(c: Canvas, cx: Float, cy: Float, r: Float) {
            c.drawCircle(cx, cy, r, p)
            for (i in 0 until 8) {
                val a = Math.toRadians((i * 45).toDouble())
                val cs = Math.cos(a).toFloat()
                val sn = Math.sin(a).toFloat()
                line(c, cx + cs * (r + 2.2f), cy + sn * (r + 2.2f), cx + cs * (r + 4f), cy + sn * (r + 4f))
            }
        }

        private fun norm(a0: Float): Float {
            val a = a0 % 360
            return if (a < 0) a + 360 else a
        }

        /**
         * Media luna: el círculo grande menos otro que lo «muerde» arriba a la derecha. Contorno = arco largo del
         * grande (afuera del mordisco) y, de vuelta, el arco del chico que queda adentro del grande.
         */
        private fun moon(c: Canvas, cx: Float, cy: Float, r: Float) {
            val ox = cx + r * 0.55f
            val oy = cy - r * 0.45f
            val orr = r * 0.85f
            val cxd = cx.toDouble()
            val cyd = cy.toDouble()
            val oxd = ox.toDouble()
            val oyd = oy.toDouble()
            val rd = r.toDouble()
            val orrd = orr.toDouble()
            val d = Math.hypot(oxd - cxd, oyd - cyd)
            val a = (rd * rd - orrd * orrd + d * d) / (2 * d)
            val hh = Math.sqrt(Math.max(0.0, rd * rd - a * a))
            val ux = (oxd - cxd) / d
            val uy = (oyd - cyd) / d
            val px = cxd + a * ux
            val py = cyd + a * uy
            val x1 = px - hh * uy
            val y1 = py + hh * ux
            val x2 = px + hh * uy
            val y2 = py - hh * ux
            val bite = Math.toDegrees(Math.atan2(uy, ux)).toFloat()
            val a1 = Math.toDegrees(Math.atan2(y1 - cyd, x1 - cxd)).toFloat()
            val a2 = Math.toDegrees(Math.atan2(y2 - cyd, x2 - cxd)).toFloat()
            // del punto 1 al 2 por el lado que NO pasa por el mordisco
            var s1 = norm(a2 - a1)
            if (norm(bite - a1) < s1) s1 -= 360
            path.reset()
            o.set(cx - r, cy - r, cx + r, cy + r)
            path.arcTo(o, a1, s1, true)
            // del punto 2 al 1 por el arco del círculo chico que pasa hacia el centro del grande
            val b1 = Math.toDegrees(Math.atan2(y2 - oyd, x2 - oxd)).toFloat()
            val b2 = Math.toDegrees(Math.atan2(y1 - oyd, x1 - oxd)).toFloat()
            var s2 = norm(b2 - b1)
            if (norm(bite + 180 - b1) >= s2) s2 -= 360
            o.set(ox - orr, oy - orr, ox + orr, oy + orr)
            path.arcTo(o, b1, s2)
            path.close()
            c.drawPath(path, p)
        }

        private fun draw(c: Canvas, t: Int) {
            when (t) {
                I_SUN -> sun(c, 12f, 12f, 4.6f)
                I_MOON -> moon(c, 12f, 12.5f, 8f)
                I_CLOUD -> cloud(c, 0f, 0f, 0.95f)
                I_SUN_CLOUD -> behindCloud(c, true, 1.8f, 2.6f, 0.74f)
                I_MOON_CLOUD -> behindCloud(c, false, 1.8f, 2.6f, 0.74f)
                I_RAIN -> {
                    cloud(c, 0f, -3f, 0.82f)
                    line(c, 8f, 18.5f, 6.8f, 21.5f); line(c, 12.5f, 18.5f, 11.3f, 21.5f); line(c, 17f, 18.5f, 15.8f, 21.5f)
                }
                I_DRIZZLE -> {
                    cloud(c, 0f, -3f, 0.82f)
                    line(c, 8f, 19f, 7.6f, 20.2f); line(c, 12.5f, 19.5f, 12.1f, 20.7f); line(c, 17f, 19f, 16.6f, 20.2f)
                }
                I_STORM -> {
                    cloud(c, 0f, -3f, 0.82f)
                    path.reset(); path.moveTo(13f, 16.5f); path.lineTo(10.5f, 20f); path.lineTo(13.5f, 20f); path.lineTo(11f, 23.2f)
                    c.drawPath(path, p)
                }
                I_SNOW -> {
                    cloud(c, 0f, -3f, 0.82f)
                    for (x in floatArrayOf(8f, 12.5f, 17f)) {
                        val y = if (x == 12.5f) 21f else 19.6f
                        line(c, x - 1.1f, y, x + 1.1f, y); line(c, x, y - 1.1f, x, y + 1.1f)
                    }
                }
                I_FOG -> {
                    line(c, 4f, 8f, 20f, 8f); line(c, 6f, 12f, 18f, 12f); line(c, 4f, 16f, 16f, 16f); line(c, 8f, 20f, 20f, 20f)
                }
                I_DROP -> {
                    path.reset(); path.moveTo(12f, 3.5f)
                    path.cubicTo(12f, 3.5f, 5.5f, 10.5f, 5.5f, 14.5f)
                    o.set(5.5f, 8f, 18.5f, 21f)
                    path.arcTo(o, 180f, -180f)
                    path.cubicTo(18.5f, 10.5f, 12f, 3.5f, 12f, 3.5f)
                    path.close()
                    c.drawPath(path, p)
                }
                I_UMBRELLA -> {
                    o.set(3.5f, 4f, 20.5f, 21f)
                    path.reset(); path.arcTo(o, 180f, 180f, true); path.close()
                    c.drawPath(path, p)
                    line(c, 12f, 4f, 12f, 3f); line(c, 12f, 12.5f, 12f, 19f)
                    o.set(9f, 17f, 12f, 20.5f); c.drawArc(o, 0f, 180f, false, p)
                }
                I_SEARCH -> { c.drawCircle(10.5f, 10.5f, 6f, p); line(c, 15f, 15f, 20f, 20f) }
                I_PLUS -> { line(c, 12f, 5f, 12f, 19f); line(c, 5f, 12f, 19f, 12f) }
                I_MINUS -> line(c, 5f, 12f, 19f, 12f)
                I_LOCATE -> {
                    path.reset(); path.moveTo(20.5f, 3.5f); path.lineTo(3.5f, 10.8f); path.lineTo(11f, 13f); path.lineTo(13.2f, 20.5f); path.close()
                    c.drawPath(path, p)
                }
                I_PREV -> {
                    line(c, 6f, 6f, 6f, 18f)
                    path.reset(); path.moveTo(18f, 6f); path.lineTo(9.5f, 12f); path.lineTo(18f, 18f); path.close()
                    c.drawPath(path, p)
                }
                I_NEXT -> {
                    line(c, 18f, 6f, 18f, 18f)
                    path.reset(); path.moveTo(6f, 6f); path.lineTo(14.5f, 12f); path.lineTo(6f, 18f); path.close()
                    c.drawPath(path, p)
                }
                I_PLAY -> {
                    p.style = Paint.Style.FILL_AND_STROKE
                    path.reset(); path.moveTo(8f, 5.5f); path.lineTo(19f, 12f); path.lineTo(8f, 18.5f); path.close()
                    c.drawPath(path, p)
                }
                I_PAUSE -> {
                    p.style = Paint.Style.FILL
                    o.set(6.5f, 5f, 10f, 19f); c.drawRoundRect(o, 1f, 1f, p)
                    o.set(14f, 5f, 17.5f, 19f); c.drawRoundRect(o, 1f, 1f, p)
                }
                I_APPS -> {
                    p.style = Paint.Style.FILL
                    for (i in 0 until 3) for (j in 0 until 3) c.drawCircle(6f + 6f * i.toFloat(), 6f + 6f * j.toFloat(), 1.9f, p)
                }
                else -> { }
            }
        }
    }

    /**
     * El carro con su sombra (y, en oscuro, las luces traseras encendidas), pintado una vez al tamaño de la vista. La
     * sombra es la silueta difuminada (assets/faro/shadow.png), corrida a la derecha y abajo en el modo claro.
     */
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
                val sh = asset(context, "faro/shadow.png")
                if (sh != null) {
                    val px = r.width() * 0.174f
                    val py = r.height() * 0.076f
                    val sr = RectF(r.left - px, r.top - py, r.right + px, r.bottom + py)
                    sr.offset(if (light) r.width() * 0.13f else 0f, if (light) r.height() * 0.035f else r.height() * 0.015f)
                    val op = if (light) 0.34f else 0.62f
                    val ps = Paint(Paint.FILTER_BITMAP_FLAG)
                    ps.colorFilter = ColorMatrixColorFilter(floatArrayOf(
                        0f, 0f, 0f, 0f, 0f,
                        0f, 0f, 0f, 0f, 0f,
                        0f, 0f, 0f, 0f, 0f,
                        op, 0f, 0f, 0f, 0f))
                    cv.drawBitmap(sh, null, sr, ps)
                    sh.recycle()
                }
                val car = carBitmap(context, color, Math.round(r.width()), Math.round(r.height()), !light)
                if (car != null) cv.drawBitmap(car, Math.round(r.left).toFloat(), Math.round(r.top).toFloat(), Paint(Paint.FILTER_BITMAP_FLAG))
                if (!light) {
                    // luces traseras rojas encendidas
                    val pt = Paint(Paint.ANTI_ALIAS_FLAG)
                    val tr = r.width() * 0.17f
                    for (i in 0 until 2) {
                        val tx = r.left + r.width() * (if (i == 0) TAIL_X else 1f - TAIL_X)
                        val ty = r.top + r.height() * TAIL_Y
                        pt.shader = RadialGradient(tx, ty, tr, intArrayOf(0x99FF2A2A.toInt(), 0x33FF2A2A, 0), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
                        cv.drawCircle(tx, ty, tr, pt)
                    }
                }
            } catch (e: Throwable) {
                frame = null
            }
        }

        override fun onDraw(c: Canvas) {
            val f = frame
            if (f != null && !f.isRecycled) c.drawBitmap(f, 0f, 0f, null)
        }
    }

    /**
     * Capa de los faros: dos conos de luz cálida que suben desde los faros hacia el velocímetro, un pozo de luz suave
     * en la base del aro y el destello de cada faro. Se pinta una vez (con desenfoque por software sobre una imagen)
     * y luego solo cambia la opacidad de la vista para encender o apagar.
     */
    class Beams(c: Context, scale: Float, private val lamps: FloatArray, private val topY: Float,
               private val poolX: Float, private val poolY: Float, private val poolR: Float) : View(c) {
        private val k = scale
        private var frame: Bitmap? = null

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, h, ow, oh)
            frame = null
            if (w <= 0 || h <= 0) return
            val wf = w.toFloat()
            val hf = h.toFloat()
            try {
                val f = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                frame = f
                val c = Canvas(f)
                val p = Paint(Paint.ANTI_ALIAS_FLAG)
                // pozo de luz en la base del velocímetro (lavanda muy suave, como la referencia)
                // el degradado termina antes de los bordes de la capa (si no, se ve el rectángulo de la vista)
                val ry = Math.max(8f, Math.min(poolR, Math.min(poolY, hf - poolY) - 6f * k))
                val rx = Math.max(8f, Math.min(poolR * 1.35f, Math.min(poolX, wf - poolX) - 6f * k))
                c.save()
                c.scale(rx / ry, 1f, poolX, poolY)
                p.shader = RadialGradient(poolX, poolY, ry, intArrayOf(Aurora.a(LAVENDER, 0.24f), Aurora.a(LAVENDER, 0.08f), 0),
                    floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
                c.drawCircle(poolX, poolY, ry, p)
                c.restore()
                for (i in 0 until 2) {
                    val lx = lamps[i * 2]
                    val ly = lamps[i * 2 + 1]
                    val left = i == 0
                    val blur = Math.max(2f, 11f * k)
                    val half = 3f * k
                    val out = Math.max(wf * 0.05f, Math.min(wf * 0.30f, (if (left) lx else wf - lx) - blur * 1.6f))
                    val inW = wf * 0.10f
                    val cone = Path()
                    cone.moveTo(lx - half, ly)
                    cone.lineTo(if (left) lx - out else lx - inW, topY)
                    cone.lineTo(if (left) lx + inW else lx + out, topY)
                    cone.lineTo(lx + half, ly)
                    cone.close()
                    p.shader = LinearGradient(0f, ly, 0f, topY, intArrayOf(Aurora.a(WARM, 0.55f), Aurora.a(WARM, 0.17f), 0),
                        floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP)
                    p.maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
                    c.drawPath(cone, p)
                    // destello del faro
                    p.shader = null
                    p.maskFilter = BlurMaskFilter(Math.max(1f, 6f * k), BlurMaskFilter.Blur.NORMAL)
                    p.color = Aurora.a(WARM, 0.85f)
                    c.drawOval(RectF(lx - 8f * k, ly - 3.5f * k, lx + 8f * k, ly + 3.5f * k), p)
                    p.maskFilter = null
                    p.color = 0xFFFFFFFF.toInt()
                    c.drawOval(RectF(lx - 3.2f * k, ly - 1.3f * k, lx + 3.2f * k, ly + 1.3f * k), p)
                }
            } catch (e: Throwable) {
                frame = null
            }
        }

        override fun onDraw(c: Canvas) {
            val f = frame
            if (f != null && !f.isRecycled) c.drawBitmap(f, 0f, 0f, null)
        }
    }

    // ── línea de tiempo del reproductor ──

    /** Barra fina con el avance y un puntito; sin tiempo (radio) no se ve. Solo muestra: no adelanta la canción. */
    class Timeline(c: Context, scale: Float, private val track: Int, private val fill: Int) : View(c) {
        private var progress = -1f
        private val k = scale
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)

        init {
            p.strokeCap = Paint.Cap.ROUND
        }

        fun set(f: Float) {
            if (Math.abs(f - progress) < 0.0005f) return
            progress = f
            invalidate()
        }

        override fun onDraw(c: Canvas) {
            if (progress < 0) return
            val w = width.toFloat()
            val h = height.toFloat()
            val r = 5f * k
            val y = h / 2
            val x0 = r + 1
            val x1 = w - r - 1
            val x = x0 + (x1 - x0) * Math.max(0f, Math.min(1f, progress))
            p.style = Paint.Style.STROKE
            p.strokeWidth = Math.max(1.5f, 2.5f * k)
            p.color = track
            c.drawLine(x0, y, x1, y, p)
            p.color = fill
            if (x > x0 + 0.5f) c.drawLine(x0, y, x, y, p)
            p.style = Paint.Style.FILL
            c.drawCircle(x, y, r, p)
        }
    }

    // ── miniatura para la galería ──

    /** Miniatura de la galería con la misma distribución que buildFaro en Main (y el carro de verdad). */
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
            if (light) rr(c, l, t + rad * 0.15f, rt, b + rad * 0.25f, rad, 0x0D1C2230)
            rr(c, l, t, rt, b, rad, glass0(light))
            p.style = Paint.Style.STROKE
            p.strokeWidth = Math.max(1f, s * 0.6f)
            p.color = glassEdge0(light)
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
            val crad = u * 0.035f
            val cur = bg
            if (cur == null || cur.width != wi || cur.height != hi) {
                try {
                    bg = Bitmap.createBitmap(wi, hi, Bitmap.Config.ARGB_8888)
                    val nb = bg
                    if (nb != null) {
                        paint(Canvas(nb), w, h, light, Theme.RED)
                        Aurora.grain(nb, grain(light))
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
            } else rr(c, 0f, 0f, w, h, rad, base0(light))
            val text = if (light) 0xFF15171B.toInt() else 0xFFF2F3F5.toInt()
            val muted = if (light) 0xFF6C717A.toInt() else 0xFF8C919A.toInt()
            val pad = u * 0.035f
            val gap = u * 0.025f
            val pillH = u * (if (portrait) 0.075f else 0.10f)
            val pillY = h - pad * 0.8f - pillH
            val playH = u * (if (portrait) 0.085f else 0.12f)
            val playY = pillY - gap - playH
            var dockX = pad
            var dockW = w - 2 * pad
            if (!portrait) {
                val colW = w * 0.29f
                val rx = pad + colW + gap
                val rw = w - pad - rx
                val mw = (rw - gap) * 0.52f
                val top = pad + u * 0.06f
                column(c, pad, pad, colW, h - pad, text, muted)
                dockX = rx; dockW = w - pad - rx
                map(c, rx, top, rx + mw, playY - gap, crad, u)
                val wx = rx + mw + gap
                val wh = (playY - gap - top) * 0.55f
                weather(c, wx, top, w - pad - wx, wh, crad, text, muted)
                maint(c, wx, top + wh + gap, w - pad - wx, playY - gap - (top + wh + gap), crad, text)
                player(c, rx, playY, w - pad - rx, playH, crad, text, muted)
            } else {
                val top = pad + u * 0.06f
                val mapB = h * 0.42f
                map(c, pad, top, w - pad, mapB, crad, u)
                val rowY = mapB + gap
                val rowH = playY - gap - rowY
                val colW = w * 0.40f
                column(c, pad, rowY, colW, rowH, text, muted)
                val wx = pad + colW + gap
                val wh = rowH * 0.55f
                weather(c, wx, rowY, w - pad - wx, wh, crad, text, muted)
                maint(c, wx, rowY + wh + gap, w - pad - wx, rowH - wh - gap, crad, text)
                player(c, pad, playY, w - 2 * pad, playH, crad, text, muted)
            }
            val pw2 = Math.min(dockW, w * (if (portrait) 0.72f else 0.46f))
            val px2 = dockX + (dockW - pw2) / 2
            rr(c, px2, pillY, px2 + pw2, pillY + pillH, pillH * 0.32f, pill0(light))
            val tsz = pillH * 0.62f
            for (i in 0 until 6) {
                val cx = px2 + pw2 * (i.toFloat() + 0.5f) / 6f
                rr(c, cx - tsz / 2, pillY + (pillH - tsz) / 2, cx + tsz / 2, pillY + (pillH + tsz) / 2, tsz * 0.25f,
                    if (i == 5) tile0(light) else Aurora.a(if (i % 2 == 0) 0xFF3D8BFF.toInt() else 0xFF34C759.toInt(), 0.9f))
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

        private fun column(c: Canvas, x: Float, y: Float, w: Float, hh: Float, text: Int, muted: Int) {
            val gr = Math.min(w * 0.30f, hh * 0.17f)
            val cx = x + w / 2
            val gy = y + hh * 0.06f + gr
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeWidth = Math.max(1f, gr * 0.06f)
            p.color = track0(light)
            r.set(cx - gr, gy - gr, cx + gr, gy + gr)
            c.drawArc(r, 135f, 270f, false, p)
            p.strokeWidth = Math.max(1.5f, gr * 0.13f)
            p.color = if (light) text else COPPER
            c.drawArc(r, 135f, 70f, false, p)
            p.strokeCap = Paint.Cap.BUTT
            rr(c, cx - gr * 0.35f, gy - gr * 0.22f, cx + gr * 0.35f, gy + gr * 0.18f, gr * 0.08f, Aurora.a(text, 0.9f))
            val ct = gy + gr * 1.25f
            val ch = y + hh - ct
            if (!light) {
                p.style = Paint.Style.FILL
                p.shader = LinearGradient(0f, ct + ch * 0.1f, 0f, gy, Aurora.a(WARM, 0.35f), 0, Shader.TileMode.CLAMP)
                val cone = Path()
                cone.moveTo(cx - w * 0.10f, ct + ch * 0.1f)
                cone.lineTo(cx - w * 0.38f, gy)
                cone.lineTo(cx + w * 0.38f, gy)
                cone.lineTo(cx + w * 0.10f, ct + ch * 0.1f)
                cone.close()
                c.drawPath(cone, p)
                p.shader = null
            }
            val cr = carRect(w, ch)
            val cw = Math.max(1, Math.round(cr.width()))
            val chh = Math.max(1, Math.round(cr.height()))
            val cur = car
            if (cur == null || cur.width != cw || cur.height != chh)
                car = carBitmap(context, "silver", cw, chh, !light)
            val carBmp = car
            if (carBmp != null) c.drawBitmap(carBmp, x + cr.left, ct + cr.top, null)
        }

        private fun map(c: Canvas, l: Float, t: Float, rt: Float, b: Float, crad: Float, u: Float) {
            val mw = rt - l
            val mh = b - t
            // como un mapa de verdad, translúcido sobre el fondo (igual que Cobalto)
            rr(c, l, t, rt, b, crad, if (light) 0x80F1F1EE.toInt() else 0x8026292F.toInt())
            c.save()
            c.clipRect(l, t, rt, b)
            p.style = Paint.Style.STROKE
            p.strokeWidth = Math.max(1.5f, u * 0.014f)
            p.color = if (light) 0xB3FFFFFF.toInt() else 0x8C3C414B.toInt()
            for (i in 1 until 6) c.drawLine(l, t + mh * (i.toFloat() / 6f), rt, t + mh * (i.toFloat() / 6f) - mh * 0.18f, p)
            for (i in 1 until 6) c.drawLine(l + mw * (i.toFloat() / 6f), t, l + mw * (i.toFloat() / 6f) + mw * 0.08f, b, p)
            p.strokeWidth = Math.max(2f, u * 0.022f)
            p.color = if (light) 0x99F3D9A6.toInt() else 0x8C5A5240.toInt()
            c.drawLine(l, t + mh * 0.62f, rt, t + mh * 0.40f, p)
            c.restore()
            rr(c, l + mw * 0.05f, t + mh * 0.04f, l + mw * 0.55f, t + mh * 0.04f + u * 0.045f, u * 0.012f, tile0(light))
            p.style = Paint.Style.FILL
            p.color = 0xFF2F8CFF.toInt()
            val a = Path()
            val ax = l + mw * 0.5f
            val ay = t + mh * 0.55f
            val asz = u * 0.03f
            a.moveTo(ax, ay - asz); a.lineTo(ax + asz * 0.7f, ay + asz * 0.7f); a.lineTo(ax, ay + asz * 0.35f); a.lineTo(ax - asz * 0.7f, ay + asz * 0.7f); a.close()
            c.drawPath(a, p)
        }

        private fun weather(c: Canvas, x: Float, y: Float, w: Float, hh: Float, rad: Float, text: Int, muted: Int) {
            card(c, x, y, x + w, y + hh, rad)
            rr(c, x + w * 0.08f, y + hh * 0.12f, x + w * 0.3f, y + hh * 0.17f, hh * 0.02f, Aurora.a(muted, 0.8f))
            rr(c, x + w * 0.08f, y + hh * 0.24f, x + w * 0.32f, y + hh * 0.42f, hh * 0.04f, Aurora.a(text, 0.9f))
            p.style = Paint.Style.STROKE
            p.strokeWidth = Math.max(1f, hh * 0.02f)
            p.color = Aurora.a(text, 0.85f)
            c.drawCircle(x + w * 0.82f, y + hh * 0.22f, hh * 0.08f, p)
            for (i in 0 until 6) {
                val cx = x + w * (0.12f + i.toFloat() * 0.152f)
                c.drawCircle(cx, y + hh * 0.72f, hh * 0.045f, p)
            }
        }

        private fun maint(c: Canvas, x: Float, y: Float, w: Float, hh: Float, rad: Float, text: Int) {
            card(c, x, y, x + w, y + hh, rad)
            val cols = intArrayOf(urgency(-1.0, light), urgency(0.3, light), urgency(0.6, light), urgency(0.9, light))
            for (i in 0 until 4) {
                val ry = y + hh * (0.22f + i.toFloat() * 0.19f)
                rr(c, x + w * 0.07f, ry, x + w * 0.085f, ry + hh * 0.12f, w * 0.01f, cols[i])
                rr(c, x + w * 0.13f, ry + hh * 0.035f, x + w * (0.55f + (i % 2).toFloat() * 0.15f), ry + hh * 0.085f, hh * 0.02f, Aurora.a(text, 0.8f))
            }
        }

        private fun player(c: Canvas, x: Float, y: Float, w: Float, hh: Float, rad: Float, text: Int, muted: Int) {
            card(c, x, y, x + w, y + hh, rad)
            p.style = Paint.Style.FILL
            p.color = Aurora.a(text, 0.85f)
            for (i in 0 until 3) c.drawCircle(x + w * (0.06f + i.toFloat() * 0.055f), y + hh / 2, hh * (if (i == 1) 0.13f else 0.09f), p)
            rr(c, x + w * 0.24f, y + hh * 0.18f, x + w * 0.24f + hh * 0.64f, y + hh * 0.82f, hh * 0.12f, Aurora.a(Theme.RED, 0.85f))
            rr(c, x + w * 0.24f + hh * 0.8f, y + hh * 0.32f, x + w * 0.52f, y + hh * 0.44f, hh * 0.05f, Aurora.a(text, 0.9f))
            rr(c, x + w * 0.24f + hh * 0.8f, y + hh * 0.56f, x + w * 0.46f, y + hh * 0.66f, hh * 0.05f, Aurora.a(muted, 0.8f))
            rr(c, x + w * 0.6f, y + hh * 0.6f, x + w * 0.94f, y + hh * 0.64f, hh * 0.02f, track0(light))
            rr(c, x + w * 0.6f, y + hh * 0.6f, x + w * 0.76f, y + hh * 0.64f, hh * 0.02f, Aurora.a(text, 0.85f))
        }
    }
}
