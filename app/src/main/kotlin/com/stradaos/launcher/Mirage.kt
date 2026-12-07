package com.stradaos.launcher

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import android.widget.FrameLayout
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.util.ArrayList

/**
 * Tema premium «Mirage Glass» (Bloque 32, 2.46): tarjetas de vidrio (liquid glass) flotando sobre un fondo de pantalla
 * que el usuario elige (9 incluidos, hechos para StradaOS, o una imagen suya de la memoria o una USB). A la izquierda (o
 * a la derecha) va la ventana del celular de StradaOS Link; sin celular conectado muestra el mapa en vivo.
 *
 * Android 4.1 no tiene desenfoque en vivo, así que el vidrio se arma así: el fondo se desenfoca UNA vez al elegirlo
 * (en una copia chica, con un desenfoque de caja propio) y cada tarjeta pinta su pedazo de esa copia (se ubica con la
 * posición de la tarjeta en la ventana), encima un velo con degradado y un borde de luz. No cuesta nada por cuadro. Las
 * sombras también se calculan una vez (una imagen chica desenfocada debajo de todas las tarjetas). clipPath no funciona
 * con la GPU antes de 4.3: las esquinas redondas del mapa y del video se tapan con el mismo vidrio ({@link Corners}).
 *
 * El reproductor lleva la carátula entera detrás y un vidrio que se funde con ella hacia abajo (la carátula también se
 * desenfoca una vez por canción, en {@link Cover}).
 */
class Mirage private constructor() {
    companion object {
        const val ID = "mirage"

        /** Fondos incluidos (assets/mirage/&lt;id&gt;.jpg). «own» = la imagen del usuario (files/mirage_fondo.jpg). */
        @JvmField
        val WALLS = arrayOf("atardecer", "liquido", "ciudad", "boreal", "oceano", "dunas", "neon", "grafito", "bosque")

        @JvmField
        val WALL_NAMES = arrayOf("Atardecer", "Líquido", "Ciudad", "Boreal", "Océano", "Dunas", "Neón", "Grafito", "Bosque")

        const val OWN = "own"

        /** Contexto de la app para leer los fondos (lo pone Main antes de armar el tema). */
        @JvmField
        var app: Context? = null

        @JvmField
        var prefs: SharedPreferences? = null

        @JvmStatic
        fun init(c: Context, p: SharedPreferences) { app = c.applicationContext; prefs = p }

        // ── preferencias ──
        @JvmStatic
        fun wall(): String {
            val pr = prefs
            val w = (if (pr != null) pr.getString("mg_wall", WALLS[0]) else WALLS[0]) ?: WALLS[0]
            if (OWN == w) return if (ownFile().exists()) OWN else WALLS[0]
            for (k in WALLS) if (k == w) return w
            return WALLS[0]
        }

        /** 0 suave, 1 medio, 2 fuerte. */
        @JvmStatic
        fun glassLevel(): Int {
            val pr = prefs ?: return 1
            return Math.max(0, Math.min(2, pr.getInt("mg_glass", 1)))
        }

        /** Oscurecer el fondo: 0 no, 1 un poco, 2 más. */
        @JvmStatic
        fun dimLevel(): Int {
            val pr = prefs ?: return 1
            return Math.max(0, Math.min(2, pr.getInt("mg_dim", 1)))
        }

        /** La ventana del celular a la izquierda (de fábrica) o a la derecha. */
        @JvmStatic
        fun windowLeft(): Boolean {
            val pr = prefs ?: return true
            return "right" != pr.getString("mg_win", "left")
        }

        @JvmStatic
        fun ownFile(): File = File(app!!.filesDir, "mirage_fondo.jpg")

        @JvmStatic
        fun wallName(id: String): String {
            if (OWN == id) return "Tu imagen"
            for (i in WALLS.indices) if (WALLS[i] == id) return WALL_NAMES[i]
            return WALL_NAMES[0]
        }

        /** Para la caché del fondo: cambia si cambia el fondo, el vidrio o el oscurecido. */
        @JvmStatic
        fun key(): String {
            val w = wall()
            val m = if (OWN == w) ownFile().lastModified() else 0L
            return w + m + ":" + glassLevel() + ":" + dimLevel()
        }

        // ── colores ──
        @JvmStatic
        fun base(l: Boolean): Int = if (l) 0xFFE6E7EE.toInt() else 0xFF15131F.toInt()

        @JvmStatic
        fun text(l: Boolean): Int = if (l) 0xFF15171C.toInt() else 0xFFFFFFFF.toInt()

        @JvmStatic
        fun muted(l: Boolean): Int = if (l) 0xFF4A4E58.toInt() else 0xDBFFFFFF.toInt()

        /** Sombra del texto sobre el vidrio (en claro no hace falta). */
        @JvmStatic
        fun textShadow(l: Boolean): Int = if (l) 0 else 0x80000000.toInt()

        // ── fondo ──

        /** El fondo desenfocado (chico) para el vidrio; lo arma {@link #background}. */
        @JvmField
        var blur: Bitmap? = null

        /** Lee el fondo elegido, del tamaño justo para w×h (sin pasarse de unos 1280 px de ancho). null si no se pudo. */
        @JvmStatic
        fun decode(id: String, maxW: Int, maxH: Int): Bitmap? {
            var input: InputStream? = null
            try {
                val o = BitmapFactory.Options()
                o.inJustDecodeBounds = true
                input = open(id)
                BitmapFactory.decodeStream(input, null, o)
                input.close()
                var ss = 1
                while (o.outWidth / (ss * 2) >= maxW && o.outHeight / (ss * 2) >= maxH) ss *= 2
                val o2 = BitmapFactory.Options()
                o2.inSampleSize = ss
                input = open(id)
                return BitmapFactory.decodeStream(input, null, o2)
            } catch (e: Throwable) {
                Guard.log("Mirage: fondo " + id + ": " + e)
                return null
            } finally {
                try { input?.close() } catch (ignored: Throwable) { }
            }
        }

        private fun open(id: String): InputStream {
            if (OWN == id) return FileInputStream(ownFile())
            return app!!.assets.open("mirage/$id.jpg")
        }

        /**
         * Fondo de la pantalla del tema: la imagen recortada al centro para llenar w×h, oscurecida según el ajuste. Deja en
         * {@link #blur} la copia chica desenfocada para el vidrio.
         */
        @JvmStatic
        fun background(w: Int, h: Int, light: Boolean): Bitmap {
            val k = Math.min(1f, 1280f / Math.max(w, h).toFloat())
            val bw = Math.max(64, Math.round(w.toFloat() * k))
            val bh = Math.max(64, Math.round(h.toFloat() * k))
            var src = decode(wall(), bw, bh)
            if (src == null && WALLS[0] != wall()) src = decode(WALLS[0], bw, bh)
            val out: Bitmap
            try {
                out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            } catch (e: Throwable) {
                val one = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                one.eraseColor(base(light))
                blur = one
                return one
            }
            val c = Canvas(out)
            c.drawColor(base(light))
            val img = src
            if (img != null) {
                val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
                val sc = Math.max(bw / img.width.toFloat(), bh / img.height.toFloat())
                val m = Matrix()
                m.setScale(sc, sc)
                m.postTranslate((bw.toFloat() - img.width.toFloat() * sc) / 2f, (bh.toFloat() - img.height.toFloat() * sc) / 2f)
                c.drawBitmap(img, m, p)
                img.recycle()
            }
            val dim = dimLevel()
            if (dim > 0) c.drawColor(if (light) (if (dim == 1) 0x1AFFFFFF else 0x40FFFFFF) else (if (dim == 1) 0x2E000000 else 0x5C000000))
            blur = blurred(out, glassLevel())
            return out
        }

        /** Copia chica (1/8) del fondo, desenfocada con tres pasadas de un desenfoque de caja. */
        @JvmStatic
        fun blurred(src: Bitmap, level: Int): Bitmap {
            val sw = Math.max(16, src.width / 8)
            val sh = Math.max(16, src.height / 8)
            val small: Bitmap
            try {
                // a mano (y no createScaledBitmap, que puede devolverla sin permiso de escritura)
                small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
                Canvas(small).drawBitmap(src, null, RectF(0f, 0f, sw.toFloat(), sh.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
            } catch (e: Throwable) {
                return src
            }
            val r = if (level == 0) 2 else if (level == 2) 5 else 3
            boxBlur(small, r, 3)
            return small
        }

        /** Desenfoque de caja separable (horizontal y vertical) con sumas corridas; los bordes se repiten. */
        @JvmStatic
        fun boxBlur(b: Bitmap, r: Int, passes: Int) {
            val w = b.width
            val h = b.height
            if (r < 1 || w < 2 || h < 2) return
            val px = IntArray(w * h)
            val tmp = IntArray(w * h)
            b.getPixels(px, 0, w, 0, 0, w, h)
            for (p in 0 until passes) {
                blurLine(px, tmp, w, h, r, true)
                blurLine(tmp, px, w, h, r, false)
            }
            if (!b.isMutable) return
            b.setPixels(px, 0, w, 0, 0, w, h)
        }

        private fun blurLine(input: IntArray, out: IntArray, w: Int, h: Int, r: Int, horizontal: Boolean) {
            val n = if (horizontal) w else h
            val lines = if (horizontal) h else w
            val div = 2 * r + 1
            for (l in 0 until lines) {
                var sa = 0
                var sr = 0
                var sg = 0
                var sb = 0
                for (i in -r..r) {
                    val c = input[idx(l, Math.max(0, Math.min(n - 1, i)), w, horizontal)]
                    sa += c ushr 24; sr += (c shr 16) and 255; sg += (c shr 8) and 255; sb += c and 255
                }
                for (i in 0 until n) {
                    out[idx(l, i, w, horizontal)] = ((sa / div) shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                    val ci = input[idx(l, Math.min(n - 1, i + r + 1), w, horizontal)]
                    val co = input[idx(l, Math.max(0, i - r), w, horizontal)]
                    sa += (ci ushr 24) - (co ushr 24)
                    sr += ((ci shr 16) and 255) - ((co shr 16) and 255)
                    sg += ((ci shr 8) and 255) - ((co shr 8) and 255)
                    sb += (ci and 255) - (co and 255)
                }
            }
        }

        private fun idx(line: Int, i: Int, w: Int, horizontal: Boolean): Int = if (horizontal) line * w + i else i * w + line

        /** Miniatura de un fondo (para la ventana «Fondo» y la galería de temas), guardada mientras la app vive. */
        private val THUMBS = HashMap<String, Bitmap>()

        @JvmStatic
        fun thumb(id: String): Bitmap? {
            val k = if (OWN == id) OWN + ownFile().lastModified() else id
            val hit = THUMBS[k]
            if (hit != null && !hit.isRecycled) return hit
            val b = decode(id, 240, 140)
            if (b != null) THUMBS[k] = b
            return b
        }
    }

    // ── vidrio ──

    /**
     * Tarjeta de vidrio: su pedazo del fondo desenfocado, un velo con degradado diagonal, el borde de luz y un brillo
     * arriba. holder = la vista que tiene el fondo estirado a su tamaño (el mismo que usa el mapa de Aurora).
     */
    class Card(c: Context, scale: Float, radiusDp: Float, @JvmField val light: Boolean, private val holder: View?) : FrameLayout(c) {
        @JvmField
        val s: Float = scale

        @JvmField
        val radius: Float = radiusDp * scale

        private val pBlur = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val pFilm = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pTint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pEdge = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pHi = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        private val m = Matrix()
        private val la = IntArray(2)
        private val lb = IntArray(2)
        private val path = Path()
        private var shaderOf: Bitmap? = null
        private var tintW = -1f
        private var tintH = -1f

        init {
            setWillNotDraw(false)
            val lv = glassLevel()
            pFilm.color = if (light) 0 else if (lv == 0) 0x14000000 else if (lv == 2) 0x24000000 else 0x1C000000
            pEdge.style = Paint.Style.STROKE
            pEdge.strokeWidth = Math.max(1f, scale)
            pEdge.color = if (light) 0xB3FFFFFF.toInt() else 0x4DFFFFFF
            pHi.style = Paint.Style.STROKE
            pHi.strokeWidth = Math.max(1f, scale)
        }

        private fun ensureShaders(w: Float, h: Float) {
            val b = blur
            if (b != null && b !== shaderOf && !b.isRecycled) {
                pBlur.shader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                shaderOf = b
            }
            if (w != tintW || h != tintH) {
                tintW = w; tintH = h
                // degradado a 140° (de arriba a la izquierda hacia abajo a la derecha), como el diseño
                val vx = 0.643f
                val vy = 0.766f
                val len = Math.abs(w * vx) + Math.abs(h * vy)
                val cx = w / 2
                val cy = h / 2
                val x0 = cx - vx * len / 2
                val y0 = cy - vy * len / 2
                val x1 = cx + vx * len / 2
                val y1 = cy + vy * len / 2
                val k = if (glassLevel() == 0) 0.8f else if (glassLevel() == 2) 1.25f else 1f
                val cols = if (light)
                    intArrayOf(Aurora.a(0xFFFFFFFF.toInt(), Math.min(1f, 0.62f * k)), Aurora.a(0xFFFFFFFF.toInt(), Math.min(1f, 0.44f * k)), Aurora.a(0xFFFFFFFF.toInt(), Math.min(1f, 0.52f * k)))
                else
                    intArrayOf(Aurora.a(0xFFFFFFFF.toInt(), 0.24f * k), Aurora.a(0xFFFFFFFF.toInt(), 0.07f * k), Aurora.a(0xFFFFFFFF.toInt(), 0.12f * k))
                pTint.shader = LinearGradient(x0, y0, x1, y1, cols, floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
                pHi.shader = LinearGradient(0f, 0f, 0f, Math.min(h, 16f * s),
                    if (light) 0xFFFFFFFF.toInt() else 0x8CFFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP)
            }
        }

        /** Pinta el vidrio de esta tarjeta en el lienzo de «target» (esta misma o una que está encima), dentro de shape
         *  (en coordenadas de target). */
        fun paintGlass(c: Canvas, target: View, shape: Path?, round: RectF?) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0 || h <= 0) return
            ensureShaders(w, h)
            target.getLocationInWindow(la)
            getLocationInWindow(lb)
            val dx = (lb[0] - la[0]).toFloat()
            val dy = (lb[1] - la[1]).toFloat()   // de la tarjeta a target
            val shaderBmp = shaderOf
            val hold = holder
            if (shaderBmp != null && hold != null && hold.width > 0) {
                val lh = IntArray(2)
                hold.getLocationInWindow(lh)
                m.setScale(hold.width / shaderBmp.width.toFloat(), hold.height / shaderBmp.height.toFloat())
                m.postTranslate((lh[0] - la[0]).toFloat(), (lh[1] - la[1]).toFloat())
                pBlur.shader?.setLocalMatrix(m)
                draw(c, shape, round, pBlur)
            }
            if (pFilm.color != 0) draw(c, shape, round, pFilm)
            m.setTranslate(dx, dy)
            pTint.shader?.setLocalMatrix(m)
            draw(c, shape, round, pTint)
        }

        private fun draw(c: Canvas, shape: Path?, round: RectF?, p: Paint) {
            val sh = shape
            if (sh != null) {
                c.drawPath(sh, p)
                return
            }
            val ro = round ?: return
            c.drawRoundRect(ro, radius, radius, p)
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            r.set(0f, 0f, w, h)
            paintGlass(c, this, null, r)
            val e = pEdge.strokeWidth / 2
            r.set(e, e, w - e, h - e)
            c.drawRoundRect(r, radius - e, radius - e, pEdge)
            r.set(e * 3, e * 3, w - e * 3, h - e * 3)
            c.drawRoundRect(r, radius - e * 3, radius - e * 3, pHi)
        }
    }

    /**
     * Esquinas redondas para lo que va dentro de una tarjeta de vidrio (el mapa o el video del celular): pinta el vidrio
     * de esa tarjeta solo en las cuatro esquinas, por fuera de un rectángulo redondeado. No recibe toques.
     */
    class Corners(c: Context, private val card: Card, radiusPx: Float) : View(c) {
        private val rad = radiusPx
        private val path = Path()
        private val r = RectF()
        private var pw = -1f
        private var ph = -1f

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0 || h <= 0) return
            if (w != pw || h != ph) {
                pw = w; ph = h
                path.reset()
                path.fillType = Path.FillType.EVEN_ODD
                path.addRect(0f, 0f, w, h, Path.Direction.CW)
                r.set(0f, 0f, w, h)
                path.addRoundRect(r, rad, rad, Path.Direction.CW)
            }
            card.paintGlass(c, this, path, null)
        }
    }

    /**
     * Sombras suaves de todas las tarjetas, calculadas una vez: rectángulos oscuros en una imagen chica (1/4) que se
     * desenfoca y se dibuja estirada debajo de las tarjetas (en Android 4.1 no hay sombras de verdad sin capas).
     */
    class Shadows(c: Context, scale: Float, private val light: Boolean) : View(c) {
        private val rects = ArrayList<RectF>()
        private val radii = ArrayList<Float>()
        private val s: Float = scale
        private var bmp: Bitmap? = null
        private val p = Paint(Paint.FILTER_BITMAP_FLAG)
        private val dst = RectF()

        /** Una tarjeta en coordenadas del lienzo (dp del tablero). */
        fun add(x: Float, y: Float, w: Float, h: Float, radius: Float) {
            rects.add(RectF(x, y, x + w, y + h))
            radii.add(radius)
            bmp = null
            invalidate()
        }

        override fun onDraw(c: Canvas) {
            val w = width
            val h = height
            if (w <= 0 || h <= 0 || rects.isEmpty()) return
            var cur = bmp
            if (cur == null) {
                val q = 0.25f
                val bw = Math.max(8, Math.round(w.toFloat() * q))
                val bh = Math.max(8, Math.round(h.toFloat() * q))
                val made: Bitmap
                try {
                    made = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
                } catch (e: Throwable) {
                    return
                }
                bmp = made
                cur = made
                val bc = Canvas(made)
                val sp = Paint(Paint.ANTI_ALIAS_FLAG)
                sp.color = if (light) 0x2A1C2030 else 0x66000000
                val k = s * q
                val off = 10f * k
                val rr = RectF()
                for (i in rects.indices) {
                    val a = rects[i]
                    val rad = radii[i] * k
                    rr.set(a.left * k + 2 * k, a.top * k + off, a.right * k - 2 * k, a.bottom * k + off)
                    bc.drawRoundRect(rr, rad, rad, sp)
                }
                boxBlur(made, Math.max(2, Math.round(7f * k)), 3)
            }
            dst.set(0f, 0f, w.toFloat(), h.toFloat())
            c.drawBitmap(cur, null, dst, p)
        }
    }

    // ── reproductor: la carátula detrás y un vidrio que se funde con ella ──

    /**
     * La tarjeta del reproductor entera: la carátula llena la tarjeta y, abajo (vertical) o a la izquierda (horizontal),
     * un vidrio hecho con la misma carátula desenfocada que se funde hacia la carátula nítida, más un velo oscuro para
     * que el texto se lea. Se arma una vez por canción (o al cambiar de tamaño). Sin carátula: un degradado del acento
     * con una nota.
     */
    class Cover(c: Context, scale: Float, private val note: Bitmap?, private val horizontal: Boolean, radiusDp: Float, accent: Int) : PlayerArt(c, scale, note) {
        @JvmField
        val s: Float = scale

        @JvmField
        val radius: Float = radiusDp * scale

        private var art: Bitmap? = null
        private var comp: Bitmap? = null
        private var compOf: Any? = null
        private var compW = 0
        private var compH = 0
        private var accent: Int = accent
        private val pComp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val pEdge = Paint(Paint.ANTI_ALIAS_FLAG)
        private val r = RectF()
        private val m = Matrix()

        init {
            pEdge.style = Paint.Style.STROKE
            pEdge.strokeWidth = Math.max(1f, scale)
            pEdge.color = 0x4DFFFFFF
        }

        override fun setArt(b: Bitmap?) {
            if (b === art) return
            art = b
            invalidate()
        }

        override fun setProgress(p: Float) { }

        override fun onDraw(c: Canvas) {
            val w = width
            val h = height
            if (w <= 0 || h <= 0) return
            val artB = art
            val key: Any = if (artB != null && !artB.isRecycled) artB else "none"
            if (comp == null || compOf !== key || compW != w || compH != h) build(w, h, key)
            val built = comp
            if (built != null) {
                val sh = BitmapShader(built, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                m.setScale(w.toFloat() / built.width, h.toFloat() / built.height)
                sh.setLocalMatrix(m)
                pComp.shader = sh
                r.set(0f, 0f, w.toFloat(), h.toFloat())
                c.drawRoundRect(r, radius, radius, pComp)
            }
            val e = pEdge.strokeWidth / 2
            r.set(e, e, w - e, h - e)
            c.drawRoundRect(r, radius - e, radius - e, pEdge)
        }

        private fun build(w: Int, h: Int, key: Any) {
            compOf = key; compW = w; compH = h
            val k = Math.min(1f, 640f / Math.max(w, h).toFloat())
            val cw = Math.max(8, Math.round(w.toFloat() * k))
            val ch = Math.max(8, Math.round(h.toFloat() * k))
            val artB = art
            val src = if (artB != null && !artB.isRecycled) artB else placeholder(cw, ch)
            try {
                val cur = comp
                if (cur == null || cur.width != cw || cur.height != ch) {
                    if (cur != null) cur.recycle()
                    comp = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
                }
            } catch (e: Throwable) { comp = null; return }
            val compBmp = comp ?: return
            val c = Canvas(compBmp)
            c.drawColor(0xFF000000.toInt())
            val fp = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
            // la carátula nítida, recortada al centro para llenar la tarjeta
            val sc = Math.max(cw / src.width.toFloat(), ch / src.height.toFloat())
            val mm = Matrix()
            mm.setScale(sc, sc)
            mm.postTranslate((cw.toFloat() - src.width.toFloat() * sc) / 2f, (ch.toFloat() - src.height.toFloat() * sc) / 2f)
            c.drawBitmap(src, mm, fp)
            // el vidrio: la misma imagen desenfocada, con una máscara que la funde hacia la parte nítida
            val sm = blurred(compBmp, 2)
            val glass: Bitmap
            try { glass = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888) } catch (e: Throwable) { return }
            val gc = Canvas(glass)
            gc.drawBitmap(sm, null, RectF(0f, 0f, cw.toFloat(), ch.toFloat()), fp)
            if (sm !== compBmp) sm.recycle()
            gc.drawColor(0x1AFFFFFF)
            val mask = Paint()
            mask.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            if (horizontal) mask.shader = LinearGradient(cw.toFloat() * 0.48f, 0f, cw.toFloat() * 0.82f, 0f, 0xFF000000.toInt(), 0x00000000, Shader.TileMode.CLAMP)
            else mask.shader = LinearGradient(0f, ch.toFloat() * 0.34f, 0f, ch.toFloat() * 0.62f, 0x00000000, 0xFF000000.toInt(), Shader.TileMode.CLAMP)
            gc.drawRect(0f, 0f, cw.toFloat(), ch.toFloat(), mask)
            c.drawBitmap(glass, 0f, 0f, null)
            glass.recycle()
            // velo oscuro para que el texto blanco se lea
            val veil = Paint(Paint.DITHER_FLAG)
            if (horizontal) veil.shader = LinearGradient(0f, 0f, cw.toFloat(), 0f, intArrayOf(0x730A0614, 0x260A0614, 0x000A0614), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
            else veil.shader = LinearGradient(0f, ch.toFloat() * 0.34f, 0f, ch.toFloat(), 0x000A0614, 0x7A0A0614, Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, cw.toFloat(), ch.toFloat(), veil)
            if (src !== art) src.recycle()
        }

        /** Sin carátula: degradado del acento a un vino oscuro, con la nota en la parte de arriba. */
        private fun placeholder(w: Int, h: Int): Bitmap {
            val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(b)
            val p = Paint(Paint.DITHER_FLAG)
            p.shader = LinearGradient(0f, 0f, w.toFloat(), h.toFloat(), accent or 0xFF000000.toInt(), 0xFF5A1020.toInt(), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
            val noteB = note
            if (noteB != null) {
                val sz = Math.min(w, h).toFloat() * (if (horizontal) 0.42f else 0.30f)
                val cx = if (horizontal) w.toFloat() * 0.84f else w.toFloat() / 2f
                val cy = if (horizontal) h.toFloat() / 2f else h.toFloat() * 0.26f
                val np = Paint(Paint.FILTER_BITMAP_FLAG)
                np.alpha = 210
                c.drawBitmap(noteB, null, RectF(cx - sz / 2, cy - sz / 2, cx + sz / 2, cy + sz / 2), np)
            }
            return b
        }
    }

    // ── velocímetro: los tres estilos del ajuste «Velocímetro» ──

    /**
     * El aro de StradaOS (de las 8 a las 4) con el avance del color de acento. 2 mixto: el número grande al medio y una
     * aguja corta en el aro; 1 analógico: aguja entera con su eje; 0 digital: el número grande con la unidad. La aguja
     * y el número se acercan a la velocidad nueva cuadro a cuadro (como Gauge y FaroGauge). Llena la vista que le den.
     */
    class Speed(c: Context, private val k: Float) : View(c) {
        private var mode = 2
        private var accent = 0
        private var text = 0
        private var muted = 0
        private var track = 0
        private var mph = false
        private var ok = false
        private var light = false
        private var max = 200f
        private var target = 0f
        private var value = 0f
        private var last = 0L
        private val pArc = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pDot = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pTxt = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pBig = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()
        private val tach = Tach()

        init {
            pArc.style = Paint.Style.STROKE
            pArc.strokeCap = Paint.Cap.ROUND
            pBig.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        fun setTheme(l: Boolean, accent: Int, text: Int, muted: Int) {
            light = l
            this.accent = accent
            this.text = text
            this.muted = muted
            track = if (l) 0x24000000 else 0x38FFFFFF
            invalidate()
        }

        fun setMode(m: Int) { mode = m; invalidate() }

        fun setUnit(isMph: Boolean) {
            mph = isMph
            max = if (isMph) 120f else 200f
            invalidate()
        }

        fun setRpm(rpm: Float) { if (tach.set(rpm)) postInvalidateOnAnimation() }

        fun setSpeed(v: Float, hasFix: Boolean) {
            ok = hasFix
            val t = if (hasFix) Math.max(0f, Math.min(max * 1.05f, v)) else 0f
            if (t == target) { invalidate(); return }
            target = t
            if (last == 0L) last = SystemClock.uptimeMillis() - 16
            postInvalidateOnAnimation()
        }

        private fun step(): Boolean {
            val now = SystemClock.uptimeMillis()
            val dt = Math.min(0.25f, (now - last).toFloat() / 1000f)
            last = now
            val a = 1f - Math.exp((-dt / TAU).toDouble()).toFloat()
            value += (target - value) * a
            if (Math.abs(target - value) < 0.05f) { value = target; return false }
            return true
        }

        override fun onDraw(c: Canvas) {
            var moving = step()
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0 || h <= 0) return
            val num = if (ok) Math.round(value).toString() else "--"
            val unit = if (mph) "mph" else "km/h"
            if (mode == 0) {
                // digital: el número tan grande como quepa, con la unidad pegada abajo a la derecha
                var fs = Math.min(h * 0.92f, w * 0.52f)
                pBig.textSize = fs
                pBig.color = text
                pBig.textAlign = Paint.Align.LEFT
                var nw = pBig.measureText(num)
                pTxt.textSize = Math.max(12f * k, fs * 0.2f)
                pTxt.color = muted
                pTxt.textAlign = Paint.Align.LEFT
                val uw = pTxt.measureText(" $unit")
                if (nw + uw > w) { fs *= w / (nw + uw); pBig.textSize = fs; nw = pBig.measureText(num) }
                val base = h / 2 + fs * 0.36f
                c.drawText(num, 0f, base, pBig)
                c.drawText(" $unit", nw, base, pTxt)
                if (tach.step()) moving = true
                if (tach.visible()) tach.draw(c, w - h * 0.16f, h * 0.2f, h * 0.14f, 0xFFE5332A.toInt(), text, muted)
            } else {
                // el aro del diseño: caja de 184×150 alrededor de un círculo de radio 82 centrado en (100, 104)
                val u = Math.min(w / 184f, h / 150f)
                val ox = (w - 184f * u) / 2 - 8f * u
                val oy = (h - 150f * u) / 2 - 14f * u
                val cx = ox + 100f * u
                val cy = oy + 104f * u
                val r = 82f * u
                rect.set(cx - r, cy - r, cx + r, cy + r)
                pArc.strokeWidth = 10f * u
                pArc.color = track
                c.drawArc(rect, START, SWEEP, false, pArc)
                val frac = Math.max(0f, Math.min(1f, value / max))
                pArc.color = accent
                if (frac > 0.002f) c.drawArc(rect, START, SWEEP * frac, false, pArc)
                val dotStep = if (mph) 10 else 20
                val lblStep = if (mph) 20 else 40
                pDot.color = if (light) Aurora.a(text, 0.7f) else 0xFFFFFFFF.toInt()
                pTxt.textSize = 12f * u
                pTxt.color = muted
                pTxt.textAlign = Paint.Align.CENTER
                var v = 0
                while (v <= max) {
                    val a = Math.toRadians((START + SWEEP * v.toFloat() / max).toDouble())
                    c.drawCircle(cx + ((r - 16f * u) * Math.cos(a)).toFloat(), cy + ((r - 16f * u) * Math.sin(a)).toFloat(), 2.2f * u, pDot)
                    if (v % lblStep == 0)
                        c.drawText(v.toString(), cx + ((r - 32f * u) * Math.cos(a)).toFloat(), cy + ((r - 32f * u) * Math.sin(a)).toFloat() + 4f * u, pTxt)
                    v += dotStep
                }
                val na = Math.toRadians((START + SWEEP * frac).toDouble())
                val ca = Math.cos(na).toFloat()
                val sa = Math.sin(na).toFloat()
                pArc.color = if (light) text else 0xFFFFFFFF.toInt()
                pArc.strokeWidth = 4f * u
                pBig.color = text
                pBig.textAlign = Paint.Align.CENTER
                pTxt.textSize = 13f * u
                if (mode == 2) {
                    c.drawLine(cx + r * 0.50f * ca, cy + r * 0.50f * sa, cx + r * 0.97f * ca, cy + r * 0.97f * sa, pArc)
                    c.drawText(unit, cx, cy - 18f * u, pTxt)
                    pBig.textSize = 46f * u
                    c.drawText(num, cx, cy + 22f * u, pBig)
                    if (tach.step()) moving = true
                    if (tach.visible()) tach.draw(c, cx, cy + 48f * u, 14f * u, 0xFFE5332A.toInt(), text, muted)
                } else {
                    c.drawLine(cx, cy, cx + r * 0.86f * ca, cy + r * 0.86f * sa, pArc)
                    pDot.color = accent
                    c.drawCircle(cx, cy, 8f * u, pDot)
                    pArc.strokeWidth = 2.5f * u
                    pArc.color = 0xFFFFFFFF.toInt()
                    c.drawCircle(cx, cy, 8f * u, pArc)
                    c.drawText(unit, cx, cy + 50f * u, pTxt)
                    if (tach.step()) moving = true
                    if (tach.visible()) tach.draw(c, cx, cy + 34f * u, 12f * u, 0xFFE5332A.toInt(), text, muted)
                }
            }
            if (moving) postInvalidateOnAnimation()
        }

        private companion object {
            const val START = 150f
            const val SWEEP = 240f
            const val TAU = 0.42f
        }
    }

    /** Ícono de dos flechas opuestas (⇄): pasa la ventana del celular al otro lado. */
    class Swap(c: Context, color: Int) : View(c) {
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()

        init {
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeJoin = Paint.Join.ROUND
            p.color = color
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val u = Math.min(w, h)
            val cx = w / 2
            val cy = h / 2
            val l = cx - u * 0.26f
            val r = cx + u * 0.26f
            val a = u * 0.1f
            val y1 = cy - u * 0.11f
            val y2 = cy + u * 0.11f
            p.strokeWidth = Math.max(1.5f, u * 0.065f)
            path.reset()
            path.moveTo(l, y1); path.lineTo(r, y1)
            path.moveTo(r - a, y1 - a); path.lineTo(r, y1); path.lineTo(r - a, y1 + a)
            path.moveTo(r, y2); path.lineTo(l, y2)
            path.moveTo(l + a, y2 - a); path.lineTo(l, y2); path.lineTo(l + a, y2 + a)
            c.drawPath(path, p)
        }
    }

    // ── miniatura para la galería de temas ──

    /** Miniatura con el fondo de verdad, la ventana del celular (con el mapa) y las tarjetas de vidrio. */
    class Thumb(c: Context, private val s: Float, @JvmField val portrait: Boolean, @JvmField val light: Boolean) : View(c) {
        @JvmField
        var selected = false

        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pb = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val r = RectF()
        private val m = Matrix()

        override fun onMeasure(wSpec: Int, hSpec: Int) {
            val w = MeasureSpec.getSize(wSpec)
            setMeasuredDimension(w, (w * (if (portrait) 1.42f else 0.586f)).toInt())
        }

        private fun glass(c: Canvas, l: Float, t: Float, rt: Float, b: Float, rad: Float) {
            p.shader = null
            p.style = Paint.Style.FILL
            p.color = if (light) 0x8CFFFFFF.toInt() else 0x38FFFFFF
            r.set(l, t, rt, b)
            c.drawRoundRect(r, rad, rad, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = Math.max(1f, s * 0.6f)
            p.color = if (light) 0xCCFFFFFF.toInt() else 0x59FFFFFF
            c.drawRoundRect(r, rad, rad, p)
            p.style = Paint.Style.FILL
        }

        private fun bar(c: Canvas, l: Float, t: Float, w: Float, h: Float, col: Int) {
            p.shader = null
            p.color = col
            r.set(l, t, l + w, t + h)
            c.drawRoundRect(r, h / 2, h / 2, p)
        }

        override fun onDraw(c: Canvas) {
            val wi = width
            val hi = height
            if (wi <= 0 || hi <= 0) return
            val w = wi.toFloat()
            val h = hi.toFloat()
            val u = if (portrait) w else h
            val rad = u * 0.06f
            val crad = u * 0.045f
            val wp = thumb(if (prefs != null) wall() else WALLS[0])
            r.set(0f, 0f, w, h)
            if (wp != null) {
                val sh = BitmapShader(wp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                val sc = Math.max(w / wp.width.toFloat(), h / wp.height.toFloat())
                m.setScale(sc, sc)
                m.postTranslate((w - wp.width.toFloat() * sc) / 2f, (h - wp.height.toFloat() * sc) / 2f)
                sh.setLocalMatrix(m)
                pb.shader = sh
                c.drawRoundRect(r, rad, rad, pb)
                if (light) { p.shader = null; p.color = 0x1FFFFFFF; c.drawRoundRect(r, rad, rad, p) }
            } else {
                p.shader = null
                p.color = base(light)
                c.drawRoundRect(r, rad, rad, p)
            }
            val txt = if (light) 0xE615171C.toInt() else 0xF2FFFFFF.toInt()
            val acc = Theme.RED
            val pad = u * 0.035f
            val gap = u * 0.028f
            if (!portrait) {
                val ww = w * 0.27f
                glass(c, pad, pad, pad + ww, h - pad, crad)
                // el mapa dentro de la ventana
                p.color = 0xFF15181E.toInt()
                r.set(pad + gap * 0.6f, pad + gap * 0.6f, pad + ww - gap * 0.6f, h - pad - u * 0.11f)
                c.drawRoundRect(r, crad * 0.7f, crad * 0.7f, p)
                p.color = 0xFF2A2F38.toInt()
                val mx = (r.left + r.right) / 2
                c.drawRect(r.left, r.top + r.height() * 0.4f, r.right, r.top + r.height() * 0.4f + u * 0.012f, p)
                c.drawRect(mx - u * 0.006f, r.top, mx + u * 0.006f, r.bottom, p)
                p.color = acc
                c.drawCircle(mx, r.top + r.height() * 0.72f, u * 0.018f, p)
                val x0 = pad + ww + gap
                val x1 = w - pad
                val cw = x1 - x0
                val topH = h * 0.22f
                val dockH = h * 0.13f
                val midY = pad + topH + gap
                val midH = h - pad - dockH - gap - midY
                val c1 = cw * 0.57f
                glass(c, x0, pad, x0 + c1 - gap / 2, pad + topH, crad)
                bar(c, x0 + gap, pad + topH * 0.28f, c1 * 0.5f, topH * 0.3f, txt)
                bar(c, x0 + gap, pad + topH * 0.68f, c1 * 0.34f, topH * 0.1f, Aurora.a(txt, 0.6f))
                glass(c, x0 + c1 + gap / 2, pad, x1, pad + topH, crad)
                bar(c, x0 + c1 + gap * 1.5f, pad + topH * 0.35f, (cw - c1) * 0.4f, topH * 0.24f, txt)
                val s1 = cw * 0.44f
                glass(c, x0, midY, x0 + s1 - gap / 2, midY + midH, crad)
                val gr = Math.min(s1 * 0.32f, midH * 0.36f)
                val gcx = x0 + s1 / 2 - gap / 4
                val gcy = midY + midH * 0.52f
                p.style = Paint.Style.STROKE
                p.strokeCap = Paint.Cap.ROUND
                p.strokeWidth = u * 0.018f
                p.color = if (light) 0x24000000 else 0x40FFFFFF
                r.set(gcx - gr, gcy - gr, gcx + gr, gcy + gr)
                c.drawArc(r, 150f, 240f, false, p)
                p.color = acc
                c.drawArc(r, 150f, 70f, false, p)
                p.style = Paint.Style.FILL
                // reproductor: la carátula detrás (degradado del acento) y el vidrio abajo
                val px0 = x0 + s1 + gap / 2
                p.shader = LinearGradient(px0, midY, x1, midY + midH, acc or 0xFF000000.toInt(), 0xFF5A1020.toInt(), Shader.TileMode.CLAMP)
                r.set(px0, midY, x1, midY + midH)
                c.drawRoundRect(r, crad, crad, p)
                p.shader = LinearGradient(0f, midY + midH * 0.35f, 0f, midY + midH, 0x00000000, 0x80000000.toInt(), Shader.TileMode.CLAMP)
                c.drawRoundRect(r, crad, crad, p)
                p.shader = null
                bar(c, px0 + gap, midY + midH * 0.62f, (x1 - px0) * 0.5f, midH * 0.07f, 0xF2FFFFFF.toInt())
                for (i in -1..1) {
                    p.color = 0xF2FFFFFF.toInt()
                    c.drawCircle((px0 + x1) / 2 + i.toFloat() * (x1 - px0) * 0.2f, midY + midH * 0.85f, (if (i == 0) 0.03f else 0.02f) * u, p)
                }
                val dy = h - pad - dockH
                glass(c, x0, dy, x1, h - pad, crad)
                p.color = Aurora.a(txt, 0.85f)
                for (i in 0 until 6) c.drawCircle(x0 + cw * (i.toFloat() + 0.5f) / 6f, dy + dockH * 0.5f, u * 0.022f, p)
            } else {
                val wh = h * 0.40f
                glass(c, pad, pad, w - pad, pad + wh, crad)
                p.color = 0xFF15181E.toInt()
                r.set(pad + gap * 0.6f, pad + gap * 0.6f, w - pad - gap * 0.6f, pad + wh - u * 0.1f)
                c.drawRoundRect(r, crad * 0.7f, crad * 0.7f, p)
                p.color = acc
                c.drawCircle(w / 2f, r.top + r.height() * 0.7f, u * 0.025f, p)
                val y = pad + wh + gap
                val rowH = h * 0.12f
                val cw = (w - 2 * pad - gap) / 2
                glass(c, pad, y, pad + cw, y + rowH, crad)
                bar(c, pad + gap, y + rowH * 0.3f, cw * 0.55f, rowH * 0.3f, txt)
                glass(c, pad + cw + gap, y, w - pad, y + rowH, crad)
                val dockH = h * 0.07f
                val my = y + rowH + gap
                val mh = h - pad - dockH - gap - my
                glass(c, pad, my, pad + cw, my + mh, crad)
                p.shader = LinearGradient(pad + cw + gap, my, w - pad, my + mh, acc or 0xFF000000.toInt(), 0xFF5A1020.toInt(), Shader.TileMode.CLAMP)
                r.set(pad + cw + gap, my, w - pad, my + mh)
                c.drawRoundRect(r, crad, crad, p)
                p.shader = null
                glass(c, pad, h - pad - dockH, w - pad, h - pad, crad)
            }
            if (selected) {
                p.shader = null
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2.5f * s
                p.color = Theme.RED
                r.set(1.25f * s, 1.25f * s, w - 1.25f * s, h - 1.25f * s)
                c.drawRoundRect(r, rad, rad, p)
                p.style = Paint.Style.FILL
            }
        }
    }

    /** Casilla de un fondo en la ventana «Fondo»: la miniatura con un anillo y una palomita si está elegido. */
    class Tile(c: Context, private val s: Float, private val id: String) : View(c) {
        @JvmField
        var selected = false

        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val pb = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val r = RectF()
        private val m = Matrix()
        private val chk = Path()

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val rad = 12f * s
            val ins = 3f * s
            if (w <= 0 || h <= 0) return
            val b = thumb(id)
            r.set(ins, ins, w - ins, h - ins)
            if (b != null) {
                val sh = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                val sc = Math.max(r.width() / b.width.toFloat(), r.height() / b.height.toFloat())
                m.setScale(sc, sc)
                m.postTranslate(r.left + (r.width() - b.width.toFloat() * sc) / 2f, r.top + (r.height() - b.height.toFloat() * sc) / 2f)
                sh.setLocalMatrix(m)
                pb.shader = sh
                c.drawRoundRect(r, rad, rad, pb)
            } else {
                p.style = Paint.Style.FILL
                p.color = 0xFF2A2C33.toInt()
                c.drawRoundRect(r, rad, rad, p)
            }
            p.style = Paint.Style.STROKE
            if (selected) {
                p.strokeWidth = 3f * s
                p.color = Theme.RED
                r.set(1.5f * s, 1.5f * s, w - 1.5f * s, h - 1.5f * s)
                c.drawRoundRect(r, rad + 1.5f * s, rad + 1.5f * s, p)
                val cr = 11f * s
                val cx = w - ins - 6f * s - cr
                val cy = ins + 6f * s + cr
                p.style = Paint.Style.FILL
                c.drawCircle(cx, cy, cr, p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = 2.4f * s
                p.strokeCap = Paint.Cap.ROUND
                p.strokeJoin = Paint.Join.ROUND
                p.color = 0xFFFFFFFF.toInt()
                chk.reset()
                chk.moveTo(cx - cr * 0.42f, cy + cr * 0.02f)
                chk.lineTo(cx - cr * 0.1f, cy + cr * 0.34f)
                chk.lineTo(cx + cr * 0.46f, cy - cr * 0.32f)
                c.drawPath(chk, p)
            } else {
                p.strokeWidth = Math.max(1f, s)
                p.color = 0x59FFFFFF
                c.drawRoundRect(r, rad, rad, p)
            }
        }
    }
}
