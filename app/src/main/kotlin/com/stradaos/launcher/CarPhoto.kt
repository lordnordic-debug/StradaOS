package com.stradaos.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream

/** Foto del vehículo: carga, quita el fondo (relleno desde los bordes), recorta y guarda como PNG. */
object CarPhoto {
    const val FILE = "car_custom.png"
    const val MAX = 900 // lado máximo al procesar (memoria/CPU de pantallas antiguas)

    fun interface Opener {
        @Throws(Exception::class)
        fun open(): InputStream
    }

    /** Decodifica reduciendo tamaño y respetando la rotación básica. */
    @JvmStatic
    @Throws(Exception::class)
    fun decode(o: Opener): Bitmap {
        val b = BitmapFactory.Options()
        b.inJustDecodeBounds = true
        var input = o.open()
        BitmapFactory.decodeStream(input, null, b)
        input.close()
        var sample = 1
        while (b.outWidth / sample > MAX * 2 || b.outHeight / sample > MAX * 2) sample *= 2
        val d = BitmapFactory.Options()
        d.inSampleSize = sample
        d.inPreferredConfig = Bitmap.Config.ARGB_8888
        input = o.open()
        var bmp = BitmapFactory.decodeStream(input, null, d)
        input.close()
        if (bmp == null) throw Exception("No es una imagen válida")
        // fotos del celular: vienen acostadas y la orientación va en el EXIF (2.18: antes salían volteadas)
        var deg = 0
        try {
            input = o.open()
            deg = exifRotation(input)
            input.close()
        } catch (_: Throwable) {
        }
        if (deg != 0) {
            val m = Matrix()
            m.postRotate(deg.toFloat())
            val r = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            if (r !== bmp) bmp.recycle()
            bmp = r
        }
        val k = Math.min(1f, MAX / Math.max(bmp.width, bmp.height).toFloat())
        if (k < 1f) {
            val sc = Bitmap.createScaledBitmap(
                bmp,
                Math.round(bmp.width * k),
                Math.round(bmp.height * k),
                true
            )
            if (sc !== bmp) bmp.recycle()
            bmp = sc
        }
        return if (bmp.isMutable && bmp.config == Bitmap.Config.ARGB_8888) bmp
        else bmp.copy(Bitmap.Config.ARGB_8888, true)
    }

    /**
     * Rotación del EXIF de un JPEG (0, 90, 180 o 270), leída a mano: ExifInterface con InputStream es de Android 7+
     * y StradaOS funciona desde Android 4.1. Si no es JPEG o no trae el dato, 0.
     */
    @JvmStatic
    @Throws(Exception::class)
    fun exifRotation(input: InputStream): Int {
        val d = DataInputStream(BufferedInputStream(input, 65536))
        if (d.readUnsignedShort() != 0xFFD8) return 0
        for (seg in 0 until 64) {
            val marker = d.readUnsignedShort()
            if ((marker and 0xFF00) != 0xFF00 || marker == 0xFFDA || marker == 0xFFD9) return 0
            val len = d.readUnsignedShort() - 2
            if (len < 0) return 0
            if (marker != 0xFFE1) {
                skip(d, len)
                continue
            }
            val b = ByteArray(len)
            d.readFully(b)
            if (len < 14 || b[0] != 'E'.code.toByte() || b[1] != 'x'.code.toByte() ||
                b[2] != 'i'.code.toByte() || b[3] != 'f'.code.toByte()
            ) continue
            val t = 6 // empieza la cabecera TIFF
            val le = b[t] == 'I'.code.toByte()
            val ifd = u32(b, t + 4, le)
            val p = t + ifd
            if (p + 2 > len) return 0
            val n = u16(b, p, le)
            for (i in 0 until n) {
                val e = p + 2 + i * 12
                if (e + 12 > len) return 0
                if (u16(b, e, le) == 0x0112) {
                    val v = u16(b, e + 8, le)
                    return if (v == 6) 90 else if (v == 3) 180 else if (v == 8) 270 else 0
                }
            }
            return 0
        }
        return 0
    }

    @Throws(Exception::class)
    private fun skip(d: DataInputStream, n0: Int) {
        var n = n0
        while (n > 0) {
            var k = d.skipBytes(n)
            if (k <= 0) {
                d.readByte()
                k = 1
            }
            n -= k
        }
    }

    private fun u16(b: ByteArray, i: Int, le: Boolean): Int {
        val a = b[i].toInt() and 0xFF
        val c = b[i + 1].toInt() and 0xFF
        return if (le) a or (c shl 8) else (a shl 8) or c
    }

    private fun u32(b: ByteArray, i: Int, le: Boolean): Int =
        if (le) u16(b, i, true) or (u16(b, i + 2, true) shl 16)
        else (u16(b, i, false) shl 16) or u16(b, i + 2, false)

    /** Foto con fondo (no recortada) para la tarjeta: recortada al centro a la proporción w:h y con esquinas redondas. */
    @JvmStatic
    fun cardCrop(src: Bitmap, w: Int, h: Int, radius: Float): Bitmap {
        if (w <= 0 || h <= 0) return src
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val k = Math.max(w / src.width.toFloat(), h / src.height.toFloat())
        val m = Matrix()
        m.postScale(k, k)
        m.postTranslate((w - src.width * k) / 2f, (h - src.height * k) / 2f)
        val sh = BitmapShader(src, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        sh.setLocalMatrix(m)
        val pt = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        pt.shader = sh
        c.drawRoundRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), radius, radius, pt)
        return out
    }

    /** true si la imagen ya trae fondo transparente (PNG recortado). */
    @JvmStatic
    fun hasTransparency(b: Bitmap): Boolean {
        if (!b.hasAlpha()) return false
        val w = b.width
        val h = b.height
        var clear = 0
        var total = 0
        var x = 0
        while (x < w) {
            total += 2
            if (alpha(b.getPixel(x, 0)) < 40) clear++
            if (alpha(b.getPixel(x, h - 1)) < 40) clear++
            x += 4
        }
        var y = 0
        while (y < h) {
            total += 2
            if (alpha(b.getPixel(0, y)) < 40) clear++
            if (alpha(b.getPixel(w - 1, y)) < 40) clear++
            y += 4
        }
        return clear > total / 2
    }

    private fun alpha(c: Int): Int = (c ushr 24) and 0xFF

    /**
     * Quita el fondo creciendo desde los bordes por píxeles parecidos al color del borde.
     * strength 0..3: más alto = quita más (útil con sombras o degradados).
     * Devuelve null si no encontró un fondo claro.
     */
    @JvmStatic
    fun removeBackground(src: Bitmap, strength: Int): Bitmap? {
        val w = src.width
        val h = src.height
        val n = w * h
        val p = IntArray(n)
        src.getPixels(p, 0, w, 0, 0, w, h)

        val seedTol = 90 + strength * 45 // distancia máxima al color del borde
        val stepTol = 26 + strength * 10 // diferencia máxima entre vecinos (degradados)

        // color dominante del borde (promedio de los píxeles del borde más comunes)
        var sr = 0L
        var sg = 0L
        var sb = 0L
        var sc = 0
        val border = IntArray(2 * (w + h))
        var bi = 0
        for (x in 0 until w) {
            border[bi++] = p[x]
            border[bi++] = p[(h - 1) * w + x]
        }
        for (y in 0 until h) {
            border[bi++] = p[y * w]
            border[bi++] = p[y * w + w - 1]
        }
        // mediana por canal (robusta a objetos que tocan el borde)
        var seed = medianColor(border, bi)
        for (i in 0 until bi) {
            if (dist(border[i], seed) < seedTol) {
                sr += ((border[i] shr 16) and 255).toLong()
                sg += ((border[i] shr 8) and 255).toLong()
                sb += (border[i] and 255).toLong()
                sc++
            }
        }
        if (sc > 0) {
            seed = 0xFF000000.toInt() or ((sr / sc).toInt() shl 16) or
                ((sg / sc).toInt() shl 8) or (sb / sc).toInt()
        }

        val bg = BooleanArray(n)
        val q = IntArray(n)
        var head = 0
        var tail = 0
        for (x in 0 until w) {
            tail = push(p, bg, q, tail, x, seed, seedTol)
            tail = push(p, bg, q, tail, (h - 1) * w + x, seed, seedTol)
        }
        for (y in 0 until h) {
            tail = push(p, bg, q, tail, y * w, seed, seedTol)
            tail = push(p, bg, q, tail, y * w + w - 1, seed, seedTol)
        }
        while (head < tail) {
            val i = q[head++]
            val x = i % w
            val y = i / w
            val c = p[i]
            if (x > 0) tail = grow(p, bg, q, tail, i - 1, c, seed, stepTol, seedTol)
            if (x < w - 1) tail = grow(p, bg, q, tail, i + 1, c, seed, stepTol, seedTol)
            if (y > 0) tail = grow(p, bg, q, tail, i - w, c, seed, stepTol, seedTol)
            if (y < h - 1) tail = grow(p, bg, q, tail, i + w, c, seed, stepTol, seedTol)
        }
        if (strength >= 2) removeReflection(p, bg, w, h, q)
        var removed = 0
        for (i in 0 until n) if (bg[i]) removed++
        if (removed < n * 0.08 || removed > n * 0.97) return null

        // quitar islas pequeñas de primer plano (ruido) y suavizar borde
        val out = IntArray(n)
        for (i in 0 until n) {
            if (bg[i]) {
                out[i] = 0
                continue
            }
            val x = i % w
            val y = i / w
            var around = 0
            if (x > 0 && bg[i - 1]) around++
            if (x < w - 1 && bg[i + 1]) around++
            if (y > 0 && bg[i - w]) around++
            if (y < h - 1 && bg[i + w]) around++
            val a = if (around == 0) 255 else if (around == 1) 200 else if (around == 2) 130 else 60
            out[i] = (a shl 24) or (p[i] and 0x00FFFFFF)
        }
        val r = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        r.setPixels(out, 0, w, 0, 0, w, h)
        return r
    }

    /** Quita el reflejo/sombra gris del piso: crece desde el fondo por píxeles grises claros en el tercio inferior. */
    private fun removeReflection(p: IntArray, bg: BooleanArray, w: Int, h: Int, q: IntArray) {
        var minY = h
        var maxY = -1
        for (y in 0 until h) for (x in 0 until w) {
            if (!bg[y * w + x]) {
                if (y < minY) minY = y
                maxY = y
            }
        }
        if (maxY < 0) return
        val start = minY + ((maxY - minY) * 0.70f).toInt()
        var head = 0
        var tail = 0
        for (y in start until h) for (x in 0 until w) if (bg[y * w + x]) q[tail++] = y * w + x
        while (head < tail) {
            val i = q[head++]
            val x = i % w
            val y = i / w
            val nb = intArrayOf(
                if (x > 0) i - 1 else -1,
                if (x < w - 1) i + 1 else -1,
                if (y > start) i - w else -1,
                if (y < h - 1) i + w else -1
            )
            for (j in nb) {
                if (j < 0 || bg[j]) continue
                val c = p[j]
                val r = (c shr 16) and 255
                val g = (c shr 8) and 255
                val b = c and 255
                val mx = Math.max(r, Math.max(g, b))
                val mn = Math.min(r, Math.min(g, b))
                if (mx > 90 && mx - mn < 45) {
                    bg[j] = true
                    q[tail++] = j
                }
            }
        }
    }

    private fun push(p: IntArray, bg: BooleanArray, q: IntArray, tail: Int, i: Int, seed: Int, tol: Int): Int {
        var t = tail
        if (!bg[i] && dist(p[i], seed) < tol) {
            bg[i] = true
            q[t++] = i
        }
        return t
    }

    private fun grow(
        p: IntArray,
        bg: BooleanArray,
        q: IntArray,
        tail: Int,
        i: Int,
        from: Int,
        seed: Int,
        step: Int,
        tol: Int
    ): Int {
        var t = tail
        if (!bg[i] && dist(p[i], from) < step && dist(p[i], seed) < tol) {
            bg[i] = true
            q[t++] = i
        }
        return t
    }

    private fun dist(a: Int, b: Int): Int =
        Math.abs(((a shr 16) and 255) - ((b shr 16) and 255)) +
            Math.abs(((a shr 8) and 255) - ((b shr 8) and 255)) +
            Math.abs((a and 255) - (b and 255))

    private fun medianColor(c: IntArray, len: Int): Int {
        val r = IntArray(256)
        val g = IntArray(256)
        val b = IntArray(256)
        for (i in 0 until len) {
            r[(c[i] shr 16) and 255]++
            g[(c[i] shr 8) and 255]++
            b[c[i] and 255]++
        }
        return 0xFF000000.toInt() or (med(r, len) shl 16) or (med(g, len) shl 8) or med(b, len)
    }

    private fun med(hist: IntArray, len: Int): Int {
        var acc = 0
        for (v in 0 until 256) {
            acc += hist[v]
            if (acc >= len / 2) return v
        }
        return 255
    }

    /** La foto tal cual (2.18), solo achicada para no gastar memoria: lado mayor ≤ max. */
    @JvmStatic
    fun scaled(b: Bitmap, max: Int): Bitmap {
        val w = b.width
        val h = b.height
        val k = Math.min(1f, max / Math.max(w, h).toFloat())
        if (k >= 1f) return b
        return Bitmap.createScaledBitmap(
            b,
            Math.max(1, Math.round(w * k)),
            Math.max(1, Math.round(h * k)),
            true
        )
    }

    /** Recorta a lo visible y ajusta al recuadro del launcher (proporción 264x160), sin deformar. */
    @JvmStatic
    fun fitToCard(b: Bitmap): Bitmap {
        val w = b.width
        val h = b.height
        var minX = w
        var minY = h
        var maxX = -1
        var maxY = -1
        val row = IntArray(w)
        for (y in 0 until h) {
            b.getPixels(row, 0, w, 0, y, w, 1)
            for (x in 0 until w) {
                if (alpha(row[x]) > 30) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (maxX < 0) return b
        val cw = maxX - minX + 1
        val ch = maxY - minY + 1
        // lienzo con la proporción del recuadro (264:160) y un pequeño margen
        val ratio = 264f / 160f
        var outW: Int
        var outH: Int
        if (cw / ch.toFloat() > ratio) {
            outW = Math.round(cw * 1.04f)
            outH = Math.round(outW / ratio)
        } else {
            outH = Math.round(ch * 1.04f)
            outW = Math.round(outH * ratio)
        }
        val k = Math.min(1f, 660f / outW) // máx 660x400
        outW = Math.round(outW * k)
        outH = Math.round(outH * k)
        val out = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        val m = Matrix()
        m.postTranslate(-minX.toFloat(), -minY.toFloat())
        m.postScale(k, k)
        m.postTranslate((outW - cw * k) / 2f, outH - ch * k - outH * 0.02f) // apoyado abajo
        c.drawBitmap(b, m, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
        return out
    }

    @JvmStatic
    fun save(ctx: Context, b: Bitmap): Boolean {
        return try {
            val os = FileOutputStream(File(ctx.filesDir, FILE))
            b.compress(Bitmap.CompressFormat.PNG, 100, os)
            os.close()
            true
        } catch (_: Throwable) {
            false
        }
    }

    @JvmStatic
    fun load(ctx: Context): Bitmap? {
        val f = File(ctx.filesDir, FILE)
        if (!f.exists()) return null
        return try {
            BitmapFactory.decodeFile(f.absolutePath)
        } catch (_: Throwable) {
            null
        }
    }

    @JvmStatic
    fun delete(ctx: Context) {
        File(ctx.filesDir, FILE).delete()
    }
}
