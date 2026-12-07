package com.stradaos.launcher

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.HashMap

/**
 * Ícono propio de una app: en el cajón se deja presionada la app y se elige «Editar ícono». Puede ser el mismo para
 * los dos temas o uno para el tema claro y otro para el oscuro. Se guarda como PNG cuadrado en files/iconos/ y vale
 * en todo StradaOS (el cajón y los botones que abren esa app). Sin ícono propio, el del pack o el de siempre.
 *
 * Archivos de una app (paquete@Actividad): «.png» = los dos temas; «.claro.png» y «.oscuro.png» = uno para cada tema
 * (puede haber solo uno: el otro tema queda con el ícono de siempre).
 */
object AppIcons {
    const val DIR = "iconos"

    /** Lado del PNG guardado: alcanza para el ícono más grande de la barra y no ocupa memoria de más. */
    const val SIZE = 192
    /** Cuál: 0 = los dos temas, 1 = claro, 2 = oscuro. */
    const val BOTH = 0
    const val LIGHT = 1
    const val DARK = 2

    private var namesCache: MutableSet<String>? = null   // archivos que hay en la carpeta (null = sin leer)
    private val cache = HashMap<String, Bitmap?>()
    private var cacheLight = false

    @JvmStatic
    fun dir(c: Context): File = File(c.filesDir, DIR)

    /** «paquete/Actividad» con el nombre completo: la misma clave venga del cajón o de un botón guardado. */
    @JvmStatic
    fun key(pkg: String?, cls: String?): String? {
        if (pkg == null || cls == null) return null
        return pkg + "/" + (if (cls.startsWith(".")) pkg + cls else cls)
    }

    @JvmStatic
    fun key(component: String?): String? {
        val cn = if (component != null) ComponentName.unflattenFromString(component) else null
        return if (cn != null) key(cn.packageName, cn.className) else null
    }

    @JvmStatic
    fun file(key: String, which: Int): String {
        return key.replace('/', '@') + (if (which == LIGHT) ".claro" else if (which == DARK) ".oscuro" else "") + ".png"
    }

    private fun names(c: Context): MutableSet<String> {
        var n = namesCache
        if (n == null) {
            n = HashSet()
            val l = dir(c).list()
            if (l != null) for (x in l) n.add(x)
            namesCache = n
        }
        return n
    }

    /** Después de guardar o de restaurar una copia: se vuelve a leer la carpeta. */
    @JvmStatic
    @Synchronized
    fun reload() {
        namesCache = null
        cache.clear()
    }

    /** ¿La app tiene algún ícono propio? */
    @JvmStatic
    @Synchronized
    fun has(c: Context, key: String?): Boolean {
        if (key == null) return false
        val n = names(c)
        return n.contains(file(key, BOTH)) || n.contains(file(key, LIGHT)) || n.contains(file(key, DARK))
    }

    /** ¿Tiene un ícono para cada tema (y no uno para los dos)? */
    @JvmStatic
    @Synchronized
    fun separate(c: Context, key: String?): Boolean {
        if (key == null) return false
        val n = names(c)
        return !n.contains(file(key, BOTH)) && (n.contains(file(key, LIGHT)) || n.contains(file(key, DARK)))
    }

    /** El ícono propio para ese tema (el suyo o, si no hay, el de los dos temas); null = se usa el de siempre. */
    @JvmStatic
    @Synchronized
    fun get(c: Context, key: String?, light: Boolean): Bitmap? {
        if (key == null) return null
        val n = names(c)
        if (n.isEmpty()) return null
        var f = file(key, if (light) LIGHT else DARK)
        if (!n.contains(f)) {
            f = file(key, BOTH)
            if (!n.contains(f)) return null
        }
        if (cacheLight != light) {
            cache.clear()
            cacheLight = light
        }   // al cambiar de tema no se guardan los del otro
        if (cache.containsKey(f)) return cache[f]
        var b: Bitmap? = null
        try {
            b = BitmapFactory.decodeFile(File(dir(c), f).absolutePath)
        } catch (e: Throwable) {
            Guard.log("Ícono propio " + f + ": " + e)
        }
        cache[f] = b
        return b
    }

    /**
     * Guarda los íconos de una app y borra los que tenía. same = el mismo para los dos temas (se usa light).
     * Un null deja ese tema con el ícono de siempre.
     */
    @JvmStatic
    @Synchronized
    @Throws(Exception::class)
    fun save(c: Context, key: String, same: Boolean, light: Bitmap?, dark: Bitmap?) {
        val d = dir(c)
        for (w in BOTH..DARK) {
            val f = File(d, file(key, w))
            if (f.exists() && !f.delete()) throw Exception("No se pudo borrar " + f.name)
        }
        try {
            if (same) write(d, file(key, BOTH), light)
            else {
                write(d, file(key, LIGHT), light)
                write(d, file(key, DARK), dark)
            }
        } finally {
            reload()
        }
    }

    @Throws(Exception::class)
    private fun write(d: File, name: String, b: Bitmap?) {
        if (b == null) return
        if (!d.isDirectory && !d.mkdirs()) throw Exception("No se pudo crear " + d)
        val tmp = File(d, "$name.tmp")
        val f = File(d, name)
        val os = FileOutputStream(tmp)
        try {
            b.compress(Bitmap.CompressFormat.PNG, 100, os)
        } finally {
            os.close()
        }
        if (!tmp.renameTo(f)) {
            tmp.delete()
            throw Exception("No se pudo guardar " + name)
        }
    }

    /** La imagen elegida, centrada en un cuadrado de SIZE (sin recortar: lo que sobra queda transparente). */
    @JvmStatic
    fun fit(src: Bitmap): Bitmap {
        // de a mitades hasta acercarse: reducir de una vez (900 → 192) deja los bordes serruchados
        var cur = src
        while (Math.max(cur.width, cur.height) >= SIZE * 2) {
            val half = Bitmap.createScaledBitmap(cur, Math.max(1, cur.width / 2), Math.max(1, cur.height / 2), true)
            if (cur !== src) cur.recycle()
            cur = half
        }
        val w = cur.width
        val h = cur.height
        val k = SIZE / Math.max(w, h).toFloat()
        val dw = Math.max(1, Math.round(w * k))
        val dh = Math.max(1, Math.round(h * k))
        val out = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888)
        val cv = Canvas(out)
        val p = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        val x = (SIZE - dw) / 2
        val y = (SIZE - dh) / 2
        cv.drawBitmap(cur, Rect(0, 0, w, h), Rect(x, y, x + dw, y + dh), p)
        if (cur !== src) cur.recycle()
        return out
    }

    /** Miniatura para la lista de imágenes (lado menor de al menos px); null si no se puede leer. */
    @JvmStatic
    fun thumb(f: File, px: Int): Bitmap? {
        try {
            val path = f.absolutePath
            val o = BitmapFactory.Options()
            o.inJustDecodeBounds = true
            BitmapFactory.decodeFile(path, o)
            if (o.outWidth <= 0 || o.outHeight <= 0) return null
            var sample = 1
            while (o.outWidth / (sample * 2) >= px && o.outHeight / (sample * 2) >= px) sample *= 2
            val d = BitmapFactory.Options()
            d.inSampleSize = sample
            return BitmapFactory.decodeFile(path, d)
        } catch (e: Throwable) {
            return null
        }
    }

    // ── copia de seguridad: los PNG van dentro del mismo archivo ──

    /** Archivos de la carpeta (nombre → bytes), para la copia de seguridad. */
    @JvmStatic
    @Synchronized
    @Throws(Exception::class)
    fun all(c: Context): MutableMap<String, ByteArray> {
        val out = HashMap<String, ByteArray>()
        val fs = dir(c).listFiles()
        if (fs == null) return out
        for (f in fs) {
            val n = f.name
            if (!f.isFile || !n.endsWith(".png") || f.length() <= 0 || f.length() > 2L * 1024 * 1024) continue
            out[n] = Backup.readAll(FileInputStream(f))
        }
        return out
    }

    /** Restaurar una copia: se reemplazan todos los íconos propios por los de la copia. */
    @JvmStatic
    @Synchronized
    @Throws(Exception::class)
    fun replaceAll(c: Context, files: Map<String, ByteArray>) {
        val d = dir(c)
        val old = d.listFiles()
        if (old != null) for (f in old) f.delete()
        try {
            for ((n, data) in files) {
                // solo nombres de ícono (nada de rutas): la copia es un archivo que el usuario puede tocar
                if (!n.endsWith(".png") || n.indexOf('/') >= 0 || n.indexOf('\\') >= 0 || n.startsWith(".")) continue
                if (!d.isDirectory && !d.mkdirs()) throw Exception("No se pudo crear " + d)
                val os = FileOutputStream(File(d, n))
                try {
                    os.write(data)
                } finally {
                    os.close()
                }
            }
        } finally {
            reload()
        }
    }
}
