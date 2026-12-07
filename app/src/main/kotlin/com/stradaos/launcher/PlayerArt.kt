package com.stradaos.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Shader
import android.view.View

/** Carátula circular con anillo de progreso (estilo de la referencia). */
open class PlayerArt(c: Context, scale: Float, placeholderIcon: Bitmap?) : View(c) {
    private val s: Float
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG)
    private val prog = Paint(Paint.ANTI_ALIAS_FLAG)
    private val knob = Paint(Paint.ANTI_ALIAS_FLAG)
    private val art = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()
    private var bitmap: Bitmap? = null
    private var placeholder: Bitmap? = null
    private var progress = -1f // -1 = sin duración
    /** Tema Aurora: carátula cuadrada con esquinas redondas y el avance alrededor, con la misma forma. */
    private var square = false
    private val sqPath = Path()
    private val sqSeg = Path()
    private val sqPos = FloatArray(2)
    private var sqW = 0f
    private var sqH = 0f

    init {
        s = scale
        placeholder = placeholderIcon
        ring.style = Paint.Style.STROKE
        ring.color = Theme.BTN
        ring.strokeWidth = 4 * s
        prog.style = Paint.Style.STROKE
        prog.color = Theme.RED
        prog.strokeWidth = 4 * s
        prog.strokeCap = Paint.Cap.ROUND
        knob.color = Theme.RED
        bg.color = Theme.INNER
    }

    /** Tema Faro: carátula cuadrada con esquinas redondas que llena la vista, sin anillo (el avance va aparte). */
    private var tile = false
    fun setTile(fill: Int) {
        tile = true
        bg.color = fill
        invalidate()
    }

    private fun drawTile(c: Canvas, w: Float, h: Float) {
        val side = Math.min(w, h)
        val k = side * 0.18f
        box.set((w - side) / 2, (h - side) / 2, (w + side) / 2, (h + side) / 2)
        val bmp = bitmap
        if (bmp != null && !bmp.isRecycled) {
            val sh = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val scale = Math.max(box.width() / bmp.width, box.height() / bmp.height)
            val m = Matrix()
            m.setScale(scale, scale)
            m.postTranslate(box.centerX() - bmp.width * scale / 2f, box.centerY() - bmp.height * scale / 2f)
            sh.setLocalMatrix(m)
            art.shader = sh
            c.drawRoundRect(box, k, k, art)
        } else {
            c.drawRoundRect(box, k, k, bg)
            val ph = placeholder
            if (ph != null) {
                val sz = box.width() * 0.46f
                val d = RectF(box.centerX() - sz / 2, box.centerY() - sz / 2, box.centerX() + sz / 2, box.centerY() + sz / 2)
                val p = Paint(Paint.FILTER_BITMAP_FLAG)
                p.alpha = 150
                if (Theme.LIGHT) p.colorFilter = PorterDuffColorFilter(Theme.MUTED, PorterDuff.Mode.SRC_IN)
                c.drawBitmap(ph, null, d, p)
            }
        }
    }

    /** Sport Cockpit: carátula redonda que llena la vista, con un resplandor del acento alrededor (sin anillo). */
    private var disc = false
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private var glowColor = 0
    private var glowR = -1f
    fun setDisc(fill: Int, glowCol: Int) {
        disc = true
        bg.color = fill
        glowColor = glowCol
        glowR = -1f
        invalidate()
    }

    private fun drawDisc(c: Canvas, w: Float, h: Float) {
        val cx = w / 2f
        val cy = h / 2f
        val R = Math.min(w, h) / 2f
        val ra = R * 0.80f
        // resplandor con trazos cada vez más anchos y tenues (sin degradado: el emulador de Android 14 dibuja rayas
        // con los radiales que no empiezan en el centro y se ha llegado a caer)
        glow.shader = null
        glow.style = Paint.Style.STROKE
        val band = R - ra
        for (i in 0..3) {
            val wdt = band * (0.35f + 0.22f * i)
            glow.strokeWidth = wdt
            glow.color = Aurora.a(glowColor, 0.30f - 0.065f * i)
            c.drawCircle(cx, cy, ra + wdt / 2, glow)
        }
        glow.style = Paint.Style.FILL
        val bmp = bitmap
        if (bmp != null && !bmp.isRecycled) {
            val sh = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val scale = Math.max(2 * ra / bmp.width, 2 * ra / bmp.height)
            val m = Matrix()
            m.setScale(scale, scale)
            m.postTranslate(cx - bmp.width * scale / 2f, cy - bmp.height * scale / 2f)
            sh.setLocalMatrix(m)
            art.shader = sh
            c.drawCircle(cx, cy, ra, art)
        } else {
            c.drawCircle(cx, cy, ra, bg)
            val ph = placeholder
            if (ph != null) {
                val sz = ra * 0.8f
                val d = RectF(cx - sz / 2, cy - sz / 2, cx + sz / 2, cy + sz / 2)
                val p = Paint(Paint.FILTER_BITMAP_FLAG)
                p.alpha = 170
                if (Theme.LIGHT) p.colorFilter = PorterDuffColorFilter(Theme.MUTED, PorterDuff.Mode.SRC_IN)
                c.drawBitmap(ph, null, d, p)
            }
        }
    }

    fun setSquare(track: Int, fill: Int) {
        square = true
        ring.color = track
        bg.color = fill
        invalidate()
    }

    open fun setArt(b: Bitmap?) {
        bitmap = b
        invalidate()
    }

    open fun setProgress(p: Float) {
        progress = p
        invalidate()
    }

    /** Contorno redondeado que empieza arriba al centro y va en el sentido del reloj (para medir el avance). */
    private fun buildSquarePath(l: Float, t: Float, r: Float, b: Float, k: Float) {
        val p = sqPath
        p.reset()
        val cx = (l + r) / 2
        p.moveTo(cx, t)
        p.lineTo(r - k, t)
        p.arcTo(RectF(r - 2 * k, t, r, t + 2 * k), -90f, 90f)
        p.lineTo(r, b - k)
        p.arcTo(RectF(r - 2 * k, b - 2 * k, r, b), 0f, 90f)
        p.lineTo(l + k, b)
        p.arcTo(RectF(l, b - 2 * k, l + 2 * k, b), 90f, 90f)
        p.lineTo(l, t + k)
        p.arcTo(RectF(l, t, l + 2 * k, t + 2 * k), 180f, 90f)
        p.lineTo(cx, t)
    }

    private fun drawSquare(c: Canvas, w: Float, h: Float) {
        // margen = radio del puntito + un poco: así el puntito del avance nunca se corta en el borde de la vista
        val in_ = 5.5f * s
        val side = Math.min(w, h)
        val l = (w - side) / 2 + in_
        val t = (h - side) / 2 + in_
        val r = l + side - 2 * in_
        val b = t + side - 2 * in_
        val k = side * 0.22f
        if (w != sqW || h != sqH) { buildSquarePath(l, t, r, b, k); sqW = w; sqH = h }
        ring.strokeWidth = 3 * s
        prog.strokeWidth = 3 * s
        c.drawPath(sqPath, ring)
        if (progress >= 0) {
            val pm = PathMeasure(sqPath, false)
            val len = pm.length * Math.max(0f, Math.min(1f, progress))
            sqSeg.reset()
            pm.getSegment(0f, len, sqSeg, true)
            sqSeg.rLineTo(0f, 0f)   // Android 4.4 y antes: sin esto el tramo no se dibuja
            c.drawPath(sqSeg, prog)
            if (pm.getPosTan(len, sqPos, null)) c.drawCircle(sqPos[0], sqPos[1], 4f * s, knob)
        }
        val g = 6 * s
        val ik = Math.max(2 * s, k - g)
        box.set(l + g, t + g, r - g, b - g)
        val bmp = bitmap
        if (bmp != null && !bmp.isRecycled) {
            val sh = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val scale = Math.max(box.width() / bmp.width, box.height() / bmp.height)
            val m = Matrix()
            m.setScale(scale, scale)
            m.postTranslate(box.centerX() - bmp.width * scale / 2f, box.centerY() - bmp.height * scale / 2f)
            sh.setLocalMatrix(m)
            art.shader = sh
            c.drawRoundRect(box, ik, ik, art)
        } else {
            c.drawRoundRect(box, ik, ik, bg)
            val ph = placeholder
            if (ph != null) {
                val sz = box.width() * 0.4f
                val d = RectF(box.centerX() - sz / 2, box.centerY() - sz / 2, box.centerX() + sz / 2, box.centerY() + sz / 2)
                val p = Paint(Paint.FILTER_BITMAP_FLAG)
                p.alpha = 150
                if (Theme.LIGHT) p.colorFilter = PorterDuffColorFilter(Theme.MUTED, PorterDuff.Mode.SRC_IN)
                c.drawBitmap(ph, null, d, p)
            }
        }
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (disc) { drawDisc(c, w, h); return }
        if (tile) { drawTile(c, w, h); return }
        if (square) { drawSquare(c, w, h); return }
        val cx = w / 2f
        val cy = h / 2f
        val rr = Math.min(w, h) / 2f - 8 * s      // radio del anillo
        val ra = rr - 12 * s                       // radio de la carátula

        box.set(cx - rr, cy - rr, cx + rr, cy + rr)
        c.drawCircle(cx, cy, rr, ring)
        if (progress >= 0) {
            val sweep = Math.max(0f, Math.min(1f, progress)) * 360f
            c.drawArc(box, -90f, sweep, false, prog)
            val a = Math.toRadians((-90f + sweep).toDouble())
            c.drawCircle(cx + (rr * Math.cos(a)).toFloat(), cy + (rr * Math.sin(a)).toFloat(), 6 * s, knob)
        }

        val bmp = bitmap
        if (bmp != null && !bmp.isRecycled) {
            val sh = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            val scale = Math.max(2 * ra / bmp.width, 2 * ra / bmp.height)
            val m = Matrix()
            m.setScale(scale, scale)
            m.postTranslate(cx - bmp.width * scale / 2f, cy - bmp.height * scale / 2f)
            sh.setLocalMatrix(m)
            art.shader = sh
            c.drawCircle(cx, cy, ra, art)
        } else {
            c.drawCircle(cx, cy, ra, bg)
            val ph = placeholder
            if (ph != null) {
                val sz = ra * 0.8f
                val d = RectF(cx - sz / 2, cy - sz / 2, cx + sz / 2, cy + sz / 2)
                val p = Paint(Paint.FILTER_BITMAP_FLAG)
                p.alpha = 150
                if (Theme.LIGHT) p.colorFilter = PorterDuffColorFilter(Theme.MUTED, PorterDuff.Mode.SRC_IN)
                c.drawBitmap(ph, null, d, p)
            }
        }
    }
}
