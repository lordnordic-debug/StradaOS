package com.stradaos.launcher

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.os.Environment
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.ArrayList
import java.util.Comparator
import java.util.HashSet
import java.util.LinkedHashMap
import java.util.Locale

/**
 * Copia de seguridad de la configuración (2.21, idea de ashoksoft en Reddit): todo lo que el usuario configuró
 * (ajustes, mantenimientos, kilometraje, aceite y la foto del vehículo) en UN archivo que se guarda en la memoria de
 * la pantalla o en una USB. Nada sale a internet: es un archivo de texto (JSON) que el usuario puede copiar.
 *
 * Sirve para las pantallas que hay que restablecer de fábrica cada tanto (se pierde todo) y para pasar la
 * configuración a otra pantalla.
 */
object Backup {
    const val PREFIX = "StradaOS-backup"
    const val EXT = ".json"
    const val AUTO = "StradaOS-backup-auto.json"
    const val FORMAT = 1

    /** Datos que no se copian ni se restauran: son de este equipo o de este momento (descargas, cachés, pruebas). */
    @JvmField
    val SKIP = arrayOf("map_dl_", "map_file", "map_provider", "upd_last", "sim_screen", "city_key", "city_name",
        "opens", "donate_url", "backup_", "first_use", "enjoy_", "theme_last_dark", "ai_key", "lic_seed", "lic_test", "obd_speed_demo")

    @JvmStatic
    fun skip(k: String): Boolean {
        for (p in SKIP) if (k.startsWith(p)) return true
        return false
    }

    /** Lo que se sabe de una copia sin restaurarla. */
    class Info {
        @JvmField
        var file: File? = null
        @JvmField
        var created = 0L
        @JvmField
        var version: String? = null
        @JvmField
        var device: String? = null
        @JvmField
        var settings = 0
        @JvmField
        var photo = false
    }

    // ───────────────────────── crear ─────────────────────────

    private var photoCache: String? = null
    private var photoStamp = -1L

    /** El texto de la copia (JSON). */
    @JvmStatic
    @Throws(Exception::class)
    fun build(c: Context): String {
        val p = c.getSharedPreferences("launcher", 0)
        val root = JSONObject()
        root.put("app", "StradaOS")
        root.put("format", FORMAT)
        root.put("version", Updates.currentVersion(c))
        root.put("created", System.currentTimeMillis())
        root.put("device", (Build.MANUFACTURER + " " + Build.MODEL).trim())
        root.put("api", Build.VERSION.SDK_INT)
        val pr = JSONObject()
        for ((k, v) in p.all) {
            if (v == null || skip(k)) continue
            val o = JSONObject()
            when (v) {
                is String -> o.put("t", "s").put("v", v)
                is Boolean -> o.put("t", "b").put("v", v)
                is Int -> o.put("t", "i").put("v", v)
                is Long -> o.put("t", "l").put("v", v)
                is Float -> {
                    if (v.isNaN() || v.isInfinite()) continue
                    o.put("t", "f").put("v", v.toString())   // como texto: vuelve exactamente el mismo número
                }
                is Set<*> -> {
                    val a = JSONArray()
                    for (x in v) a.put(x.toString())
                    o.put("t", "ss").put("v", a)
                }
                else -> continue
            }
            pr.put(k, o)
        }
        root.put("prefs", pr)
        // la foto del vehículo (un PNG pequeño) va dentro del mismo archivo
        val photo = File(c.filesDir, CarPhoto.FILE)
        if (photo.isFile && photo.length() > 0 && photo.length() < 6L * 1024 * 1024) {
            synchronized(Backup::class.java) {
                var pc = photoCache
                if (pc == null || photoStamp != photo.lastModified()) {
                    pc = Base64.encodeToString(readAll(FileInputStream(photo)), Base64.NO_WRAP)
                    photoCache = pc
                    photoStamp = photo.lastModified()
                }
                root.put("photo", pc)
            }
        }
        // íconos propios de las apps (PNG pequeños); siempre va, aunque esté vacío: al restaurar se reemplazan
        val ic = JSONObject()
        for ((k, v) in AppIcons.all(c)) ic.put(k, Base64.encodeToString(v, Base64.NO_WRAP))
        root.put("icons", ic)
        return root.toString()
    }

    @JvmStatic
    @Throws(Exception::class)
    fun readAll(input: InputStream): ByteArray {
        try {
            val bo = ByteArrayOutputStream()
            val buf = ByteArray(16384)
            var n = input.read(buf)
            while (n > 0) {
                bo.write(buf, 0, n)
                if (bo.size() > 24 * 1024 * 1024) throw Exception("archivo demasiado grande")
                n = input.read(buf)
            }
            return bo.toByteArray()
        } finally {
            try {
                input.close()
            } catch (ignored: Throwable) {
            }
        }
    }

    @JvmStatic
    fun name(): String {
        return PREFIX + "-" + java.text.SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(java.util.Date()) + EXT
    }

    // ───────────────────────── dónde guardar ─────────────────────────

    /** Memoria de la pantalla (la «tarjeta SD» interna). */
    @JvmStatic
    fun primary(): File = if (Canal.PLAY) Store.root() else Environment.getExternalStorageDirectory()

    /** Carpetas propias de StradaOS en cada memoria (Android 4.4+): se puede escribir en ellas sin permisos. */
    @JvmStatic
    fun appDirs(c: Context): Array<File> {
        try {
            if (Build.VERSION.SDK_INT >= 19) {
                val d = c.getExternalFilesDirs(null)
                if (d != null) return d.filterNotNull().toTypedArray()
            }
            val one = c.getExternalFilesDir(null)
            return if (one != null) arrayOf(one) else emptyArray()
        } catch (e: Throwable) {
            return emptyArray()
        }
    }

    private fun canon(f: File): String {
        try {
            return f.canonicalPath
        } catch (e: Throwable) {
            return f.absolutePath
        }
    }

    /** Memorias USB y tarjetas SD conectadas (la raíz de cada una). */
    @JvmStatic
    fun removable(c: Context): MutableList<File> {
        val out = LinkedHashMap<String, File>()
        // versión Play en Android 11+: a una USB solo se llega con el selector de Android («Elegir otra carpeta…»)
        if (Canal.PLAY && Store.saf()) return ArrayList()
        val prim = canon(primary())
        // 1) Lo que Android reconoce como memoria (4.4+): …/Android/data/<paquete>/files → la raíz está 4 carpetas arriba
        for (d in appDirs(c)) {
            var r: File? = d
            var i = 0
            while (i < 4 && r != null) {
                r = r.parentFile
                i++
            }
            if (r != null && r.isDirectory && canon(r) != prim) out[canon(r)] = r
        }
        // 2) Las carpetas donde las pantallas de carro montan las USB (muchas no avisan a Android)
        val cand = ArrayList<File>()
        val sec = System.getenv("SECONDARY_STORAGE")
        if (sec != null) for (r in sec.split(":")) if (r.isNotEmpty()) cand.add(File(r))
        for (parent in arrayOf("/storage", "/mnt", "/mnt/media_rw", "/mnt/usb_storage")) {
            var fs: Array<File>? = null
            try {
                fs = File(parent).listFiles()
            } catch (ignored: Throwable) {
            }
            if (fs == null) continue
            for (f in fs) {
                val n = f.name.lowercase(Locale.US)
                val vol = VOL.matches(n) || n.startsWith("usb") || n.startsWith("udisk") || n.startsWith("uhost")
                    || n.startsWith("extsd") || n.startsWith("external_sd") || n.startsWith("sdcard1") || n.startsWith("ext_sd")
                    || n == "card" || n.startsWith("tf") || n.startsWith("usbdisk") || n.startsWith("usb_storage")
                if (vol || parent == "/mnt/usb_storage") cand.add(f)
            }
        }
        cand.add(File("/udisk"))
        var idx = 0
        while (idx < cand.size && idx < 60) {
            val f = cand[idx]
            try {
                if (!f.isDirectory || !f.canRead()) {
                    idx++
                    continue
                }
                val cp = canon(f)
                if (cp == prim || out.containsKey(cp)) {
                    idx++
                    continue
                }
                val ls = f.listFiles()
                if (ls == null) {
                    idx++
                    continue
                }
                if (!f.canWrite()) {
                    // punto de montaje vacío (sin memoria puesta) o carpeta que solo agrupa memorias
                    // (p. ej. /mnt/usb_storage/USB_DISK0/udisk0): se miran las de adentro
                    var onlyDirs = ls.size > 0 && ls.size <= 4
                    for (ch in ls) if (!ch.isDirectory) onlyDirs = false
                    if (ls.isEmpty()) {
                        idx++
                        continue
                    }
                    if (onlyDirs) {
                        for (ch in ls) cand.add(ch)
                        idx++
                        continue
                    }
                }
                out[cp] = f
            } catch (ignored: Throwable) {
            }
            idx++
        }
        return ArrayList(out.values)
    }

    /**
     * Guarda la copia en una memoria. Primero en la carpeta «StradaOS» a la vista del usuario; si Android no deja
     * escribir ahí (memorias extraíbles en Android 4.4 a 10), en la carpeta propia de StradaOS dentro de esa memoria.
     */
    @JvmStatic
    @Throws(Exception::class)
    fun save(c: Context, root: File, name: String, json: String): File {
        var first: Exception? = null
        try {
            return writeFile(File(root, "StradaOS"), name, json)
        } catch (e: Exception) {
            first = e
        }
        val rp = canon(root)
        for (d in appDirs(c)) {
            if (d == null || !canon(d).startsWith(rp)) continue
            try {
                return writeFile(d, name, json)
            } catch (ignored: Exception) {
            }
        }
        throw first ?: java.io.IOException("no se pudo guardar")
    }

    @Throws(Exception::class)
    private fun writeFile(dir: File, name: String, json: String): File {
        if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) throw java.io.IOException("no se pudo crear " + dir)
        val tmp = File(dir, "$name.tmp")
        val f = File(dir, name)
        val data = json.toByteArray(Charsets.UTF_8)
        val os = FileOutputStream(tmp)
        try {
            os.write(data)
            os.flush()
            try {
                os.fd.sync()
            } catch (ignored: Throwable) {
            }   // que quede en la memoria aunque se apague el carro
        } finally {
            os.close()
        }
        if (tmp.length() != data.size.toLong()) {
            tmp.delete()
            throw java.io.IOException("la memoria no guardó el archivo completo")
        }
        if (f.exists()) f.delete()
        if (!tmp.renameTo(f)) {
            tmp.delete()
            throw java.io.IOException("no se pudo guardar " + f)
        }
        return f
    }

    @JvmStatic
    @Throws(Exception::class)
    fun write(os: OutputStream, json: String) {
        try {
            os.write(json.toByteArray(Charsets.UTF_8))
            os.flush()
        } finally {
            os.close()
        }
    }

    /**
     * Copia automática: un solo archivo (siempre el mismo nombre) en la memoria de la pantalla y en cada USB conectada.
     * Devuelve cuántas se guardaron.
     */
    @JvmStatic
    fun auto(c: Context): Int {
        var ok = 0
        try {
            val json = build(c)
            val roots = ArrayList<File>()
            roots.add(primary())
            roots.addAll(removable(c))
            for (r in roots) {
                try {
                    save(c, r, AUTO, json)
                    ok++
                } catch (ignored: Throwable) {
                }
            }
        } catch (e: Throwable) {
            Guard.log("Copia automática: " + e)
        }
        return ok
    }

    // ───────────────────────── buscar y leer ─────────────────────────

    /** Copias que hay en la memoria de la pantalla y en las USB, de la más nueva a la más vieja. */
    @JvmStatic
    fun find(c: Context): MutableList<Info> {
        val dirs = ArrayList<File>()
        val roots = ArrayList<File>()
        roots.add(primary())
        roots.addAll(removable(c))
        for (r in roots) {
            dirs.add(r)
            dirs.add(File(r, "StradaOS"))
            dirs.add(File(r, "Download"))
            dirs.add(File(r, "Download/StradaOS"))
        }
        for (d in appDirs(c)) dirs.add(d)
        // y una búsqueda amplia (3 carpetas de profundidad) por si la pantalla monta las USB en otro lado
        val walked = HashSet<String>()
        val budget = intArrayOf(2500)
        if (!(Canal.PLAY && Store.saf()))
            for (r in arrayOf(canon(primary()), "/storage", "/mnt")) walk(File(r), 0, dirs, walked, budget)
        val out = ArrayList<Info>()
        val seen = HashSet<String>()
        for (d in dirs) {
            var fs: Array<File>? = null
            try {
                fs = d.listFiles()
            } catch (ignored: Throwable) {
            }
            if (fs == null) continue
            for (f in fs) {
                val n = f.name
                if (!f.isFile || !n.startsWith(PREFIX) || !n.endsWith(EXT) || !seen.add(canon(f))) continue
                try {
                    val i = peek(String(readAll(FileInputStream(f)), Charsets.UTF_8)) ?: continue
                    i.file = f
                    if (i.created <= 0) i.created = f.lastModified()
                    out.add(i)
                } catch (ignored: Throwable) {
                }
            }
        }
        out.sortWith(Comparator { a, b -> if (a.created < b.created) 1 else if (a.created > b.created) -1 else 0 })
        return out
    }

    private fun walk(d: File, depth: Int, dirs: MutableList<File>, seen: MutableSet<String>, budget: IntArray) {
        if (depth > 3 || budget[0]-- <= 0) return
        if (!seen.add(canon(d))) return
        var fs: Array<File>? = null
        try {
            fs = d.listFiles()
        } catch (ignored: Throwable) {
        }
        if (fs == null) return
        var has = false
        for (f in fs) {
            val n = f.name
            if (n.startsWith(".")) continue
            if (f.isDirectory) {
                if (n == "Android" || n == "obb" || n == "asec" || n == "secure" || n == "runtime" || n == "DCIM") continue
                walk(f, depth + 1, dirs, seen, budget)
            } else if (n.startsWith(PREFIX) && n.endsWith(EXT)) has = true
        }
        if (has) dirs.add(d)
    }

    /** Datos de una copia, o null si el texto no es una copia de StradaOS. */
    @JvmStatic
    fun peek(json: String): Info? {
        try {
            val root = JSONObject(json)
            val pr = root.optJSONObject("prefs") ?: return null
            if ("StradaOS" != root.optString("app")) return null
            val i = Info()
            i.created = root.optLong("created", 0)
            i.version = root.optString("version", "")
            i.device = root.optString("device", "")
            i.settings = pr.length()
            i.photo = root.optString("photo", "").isNotEmpty()
            return i
        } catch (e: Throwable) {
            return null
        }
    }

    // ───────────────────────── restaurar ─────────────────────────

    /**
     * Reemplaza la configuración por la de la copia. Devuelve null si salió bien, o el motivo (en español, se
     * traduce al mostrarlo). No toca nada si el archivo no sirve.
     */
    @JvmStatic
    fun apply(c: Context, json: String): String? {
        val root: JSONObject
        val pr: JSONObject?
        try {
            root = JSONObject(json)
            pr = root.optJSONObject("prefs")
        } catch (e: Throwable) {
            return "Este archivo no es una copia de seguridad de StradaOS"
        }
        if ("StradaOS" != root.optString("app") || pr == null) return "Este archivo no es una copia de seguridad de StradaOS"
        if (root.optInt("format", 1) > FORMAT) return "Esta copia se hizo con una versión más nueva de StradaOS. Actualiza StradaOS y vuelve a intentarlo"
        try {
            val p = c.getSharedPreferences("launcher", 0)
            val e = p.edit()
            // se quita lo actual (menos lo propio de este equipo) y se pone lo de la copia
            for (k in p.all.keys) if (!skip(k)) e.remove(k)
            val it = pr.keys()
            while (it.hasNext()) {
                val k = it.next()
                if (skip(k)) continue
                val o = pr.optJSONObject(k) ?: continue
                val t = o.optString("t")
                if ("s" == t) e.putString(k, o.getString("v"))
                else if ("b" == t) e.putBoolean(k, o.getBoolean("v"))
                else if ("i" == t) e.putInt(k, o.getInt("v"))
                else if ("l" == t) e.putLong(k, o.getLong("v"))
                else if ("f" == t) e.putFloat(k, o.getString("v").toFloat())
                else if ("ss" == t) {
                    val a = o.getJSONArray("v")
                    val set = HashSet<String>()
                    for (i in 0 until a.length()) set.add(a.getString(i))
                    e.putStringSet(k, set)
                }
            }
            e.putBoolean("setup_done", true)   // quien restaura ya configuró: no se repite el asistente
            val photo = root.optString("photo", "")
            val data = if (photo.isNotEmpty()) Base64.decode(photo, Base64.DEFAULT) else null   // antes de guardar: si está dañada, no se cambia nada
            // íconos propios: las copias anteriores no los traen y entonces se quedan los de ahora
            val ic = root.optJSONObject("icons")
            var icons: MutableMap<String, ByteArray>? = null
            if (ic != null) {
                val map = LinkedHashMap<String, ByteArray>()
                val ik = ic.keys()
                while (ik.hasNext()) {
                    val n = ik.next()
                    map[n] = Base64.decode(ic.getString(n), Base64.DEFAULT)
                }
                icons = map
            }
            if (!e.commit()) return "No se pudo guardar la configuración"
            if (data != null && data.isNotEmpty()) {
                val os = FileOutputStream(File(c.filesDir, CarPhoto.FILE))
                try {
                    os.write(data)
                } finally {
                    os.close()
                }
            }
            if (icons != null) AppIcons.replaceAll(c, icons)
            return null
        } catch (ex: Throwable) {
            Guard.log("Restaurar copia: " + ex)
            return "La copia está dañada o incompleta"
        }
    }

    private val VOL = Regex("[0-9a-f]{4}-[0-9a-f]{4}")
}
