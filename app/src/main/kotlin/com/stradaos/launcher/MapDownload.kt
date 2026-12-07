package com.stradaos.launcher

import android.content.Context
import android.content.SharedPreferences
import android.os.Environment
import android.os.Handler
import android.os.Looper

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.util.Locale
import java.util.regex.Pattern

/**
 * Descarga de mapas sin conexión (archivos .map de mapsforge, gratis, de download.mapsforge.org).
 *
 * - Lista continentes y países leyendo el índice del servidor (siempre al día, con tamaño y fecha).
 * - Descarga en segundo plano a Download/StradaOS/, en un archivo .part que se reanuda si se corta la señal
 *   (el servidor acepta «Range»), incluso después de reiniciar la pantalla.
 * - Al terminar comprueba el archivo y lo deja como mapa sin conexión.
 * Usa la conexión segura de Net (TLS 1.2 y raíces actuales en Android 4.x); si el cifrado falla, usa http.
 */
class MapDownload {
    /** Elemento del índice: carpeta (continente, país con regiones) o archivo .map. */
    class Entry {
        @JvmField var path: String? = null
        @JvmField var name: String? = null   // path relativo a BASE («south-america/colombia.map»), name a mostrar
        @JvmField var dir = false
        @JvmField var size = 0L              // aproximado (del índice), en bytes
        @JvmField var date: String? = null   // «2026-10-25»
    }

    companion object {
        const val BASE = "download.mapsforge.org/maps/v5/"

        // estado de la descarga en curso (una a la vez)
        @JvmField @Volatile var running = false
        @JvmField @Volatile var done = 0L
        @JvmField @Volatile var total = 0L
        @JvmField @Volatile var speed = 0L           // bytes, bytes, bytes/s
        @JvmField @Volatile var name: String? = null
        @JvmField @Volatile var error: String? = null // archivo que se descarga; último error
        @Volatile private var stop = false
        @Volatile private var discard = false
        private var useHttp = false                  // el cifrado no funcionó en esta pantalla
        private val ui = Handler(Looper.getMainLooper())
        @JvmField var onFinish: Runnable? = null     // lo pone Main para avisar y refrescar
        @JvmField @Volatile var finishedOk = false   // la última descarga terminó bien

        // ── índice del servidor ──

        private fun fetch(rel: String): ByteArray {
            if (!useHttp) {
                try {
                    return Net.get("https://$BASE$rel", 15000)
                } catch (e: javax.net.ssl.SSLException) {
                    useHttp = true
                }
            }
            return Net.get("http://$BASE$rel", 15000)
        }

        private val ROW = Pattern.compile(
            "<a href=\"([^\"?/][^\"]*)\">[^<]*</a>\\s*</td>\\s*<td[^>]*>\\s*(\\d{4}-\\d\\d-\\d\\d)[^<]*</td>\\s*<td[^>]*>\\s*([0-9.]+[KMG]?|-)\\s*</td>"
        )

        /** Lee una carpeta del servidor («» = continentes, «south-america/» = países…). */
        @JvmStatic
        fun list(folder: String): ArrayList<Entry> {
            val html = String(fetch(folder), Charsets.UTF_8)
            val out = ArrayList<Entry>()
            val m = ROW.matcher(html)
            while (m.find()) {
                val href = m.group(1)
                val e = Entry()
                e.dir = href.endsWith("/")
                if (!e.dir && !href.endsWith(".map")) continue
                val slug = if (e.dir) href.substring(0, href.length - 1) else href.substring(0, href.length - 4)
                if (folder.isEmpty() && slug == "world") continue   // mapa mundial de bajo detalle: no sirve en el carro
                e.path = folder + href
                e.name = if (folder.isEmpty()) continent(slug) else place(slug)
                e.date = m.group(2)
                e.size = parseSize(m.group(3))
                out.add(e)
            }
            if (out.isEmpty()) throw Exception("índice vacío")
            java.util.Collections.sort(out, java.util.Comparator<Entry> { a, b ->
                val c = java.text.Collator.getInstance(I18n.loc).compare(a.name ?: "", b.name ?: "")
                if (c != 0) c else (if (a.dir) 1 else 0) - (if (b.dir) 1 else 0)   // el país completo antes que sus regiones
            })
            return out
        }

        private fun parseSize(s: String): Long {
            if (s == "-") return 0
            var mul = 1.0
            val u = s[s.length - 1]
            if (u == 'K') mul = 1024.0 else if (u == 'M') mul = 1024.0 * 1024 else if (u == 'G') mul = 1024.0 * 1024 * 1024
            return try {
                (java.lang.Double.parseDouble(if (Character.isDigit(u)) s else s.substring(0, s.length - 1)) * mul).toLong()
            } catch (e: NumberFormatException) {
                0
            }
        }

        private fun continent(slug: String): String {
            if (slug == "africa") return I18n.t("África")
            if (slug == "asia") return "Asia"
            if (slug == "australia-oceania") return I18n.t("Australia y Oceanía")
            if (slug == "central-america") return I18n.t("Centroamérica y el Caribe")
            if (slug == "europe") return I18n.t("Europa")
            if (slug == "north-america") return I18n.t("Norteamérica")
            if (slug == "russia") return I18n.t("Rusia")
            if (slug == "south-america") return I18n.t("Sudamérica")
            return pretty(slug)
        }

        private var countries: HashMap<String, String>? = null
        private var countriesLoc: Locale? = null   // idioma con que se armó la tabla (al cambiar el idioma se rehace)

        /** Nombre del país en el idioma de la app (germany → Alemania), o el del archivo bien escrito. */
        private fun place(slug: String): String {
            if (countries == null || I18n.loc != countriesLoc) {
                countriesLoc = I18n.loc
                val m = HashMap<String, String>()
                for (cc in Locale.getISOCountries()) {
                    val l = Locale("", cc)
                    val en = l.getDisplayCountry(Locale.ENGLISH).lowercase(Locale.US).replace("&", "and").replace(' ', '-').replace(".", "").replace(",", "")
                    val name = l.getDisplayCountry(I18n.loc)
                    m[en] = name
                    // «Myanmar (Burma)» → myanmar
                    val par = en.indexOf("-(")
                    if (par > 0 && !m.containsKey(en.substring(0, par))) m[en.substring(0, par)] = name
                }
                m["great-britain"] = cn("GB")
                m["czech-republic"] = cn("CZ")
                m["us"] = cn("US")
                // nombres del servidor de mapas que no coinciden con el nombre en inglés de Android
                val alias = arrayOf(
                    arrayOf("ivory-coast", "CI"), arrayOf("east-timor", "TL"), arrayOf("congo-brazzaville", "CG"),
                    arrayOf("congo-democratic-republic", "CD"), arrayOf("macedonia", "MK"), arrayOf("cape-verde", "CV"), arrayOf("swaziland", "SZ"),
                    arrayOf("myanmar", "MM"), arrayOf("burma", "MM"), arrayOf("south-korea", "KR"), arrayOf("north-korea", "KP"), arrayOf("laos", "LA"),
                    arrayOf("syria", "SY"), arrayOf("iran", "IR"), arrayOf("russia", "RU"), arrayOf("vietnam", "VN"), arrayOf("palestine", "PS"),
                    arrayOf("bosnia-herzegovina", "BA"), arrayOf("taiwan", "TW"), arrayOf("brunei", "BN"), arrayOf("micronesia", "FM"),
                    arrayOf("polynesie-francaise", "PF"), arrayOf("wallis-et-futuna", "WF"), arrayOf("pitcairn-islands", "PN"),
                    arrayOf("saint-helena-ascension-and-tristan-da-cunha", "SH"), arrayOf("moldova", "MD"), arrayOf("bolivia", "BO"),
                    arrayOf("venezuela", "VE"), arrayOf("tanzania", "TZ"), arrayOf("turkey", "TR"), arrayOf("netherlands", "NL"),
                    arrayOf("sao-tome-and-principe", "ST"), arrayOf("comores", "KM")
                )
                for (a in alias) m[a[0]] = cn(a[1])
                countries = m
            }
            // #34: regiones que el servidor trae juntas
            if (slug == "gcc-states") return I18n.t("Países del Golfo") + " (" + cns("SA", "AE", "KW", "QA", "BH", "OM") + ")"
            if (slug == "malaysia-singapore-brunei") return cns("MY", "SG", "BN")
            if (slug == "haiti-and-domrep") return cns("HT", "DO")
            if (slug == "guernsey-jersey") return cns("GG", "JE")
            if (slug == "ireland-and-northern-ireland") return cn("IE") + sep() + I18n.t("Irlanda del Norte")
            if (slug == "canary-islands") return I18n.t("Islas Canarias")
            val n = countries?.get(slug)
            if (n != null && n.length > 0) return n
            // países partidos en varios archivos: «new-zealand-1» → Nueva Zelanda 1
            val part = Pattern.compile("(.+)-(\\d+)").matcher(slug)
            if (part.matches()) return place(part.group(1)) + " " + part.group(2)
            // «us-midwest» → Estados Unidos (Midwest)
            if (slug.startsWith("us-")) return cn("US") + " (" + pretty(slug.substring(3)) + ")"
            // «israel-and-palestine», «senegal-and-gambia»…
            val and = slug.indexOf("-and-")
            if (and > 0) {
                val a = countries?.get(slug.substring(0, and))
                val b = countries?.get(slug.substring(and + 5))
                if (a != null && b != null && a.length > 0 && b.length > 0) return a + sep() + b
            }
            return pretty(slug)
        }

        /** Nombre de un país por su código ISO en el idioma de la app. */
        private fun cn(cc: String): String {
            val n = Locale("", cc).getDisplayCountry(I18n.loc)
            return if (n != null && n.length > 0) n else cc
        }

        private fun cns(vararg ccs: String): String {
            val b = StringBuilder()
            for (cc in ccs) {
                if (b.length > 0) b.append(sep())
                b.append(cn(cc))
            }
            return b.toString()
        }

        /** Separador de listas: «، » en árabe, «、» en chino, «, » en los demás. */
        private fun sep(): String {
            val l = I18n.loc.getLanguage()
            return if (l == "ar") "، " else if (l == "zh") "、" else ", "
        }

        private fun pretty(slug: String): String {
            val b = StringBuilder()
            for (w in slug.split("-", "_")) {
                if (w.isEmpty()) continue
                if (b.length > 0) b.append(' ')
                b.append(Character.toUpperCase(w[0])).append(w.substring(1))
            }
            return b.toString()
        }

        @JvmStatic
        fun mb(bytes: Long): String {
            if (bytes >= 1024L * 1024 * 1024) return String.format(Locale.US, "%.1f GB", bytes / (1024.0 * 1024 * 1024))
            return Math.max(1L, Math.round(bytes / (1024.0 * 1024))).toString() + " MB"
        }

        // ── archivos ──

        /** Carpeta de los mapas: Download/StradaOS (se conserva al reinstalar y sirve para la versión de prueba). */
        @JvmStatic
        fun folder(c: Context): File {
            // versión Play en Android 11+: la carpeta propia (se lee sin permisos; Download/ solo se puede leer mientras el
            // archivo sea de esta instalación)
            if (Canal.PLAY && Store.saf()) {
                val app = c.getExternalFilesDir(null)
                return if (app != null) File(app, "mapas") else File(c.getFilesDir(), "mapas")
            }
            val d = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "StradaOS")
            if ((d.isDirectory || d.mkdirs()) && d.canWrite()) return d
            val app = c.getExternalFilesDir(null)
            return if (app != null) File(app, "mapas") else File(c.getFilesDir(), "mapas")
        }

        @JvmStatic
        fun free(dir: File): Long {
            try {
                val st = android.os.StatFs(dir.absolutePath)
                if (android.os.Build.VERSION.SDK_INT >= 18) return st.availableBytes
                return st.availableBlocks.toLong() * st.blockSize
            } catch (e: Throwable) {
                return -1
            }
        }

        /** ¿Hay una descarga a medias guardada? */
        @JvmStatic
        fun paused(c: Context): Boolean {
            val p = c.getSharedPreferences("launcher", 0).getString("map_dl_path", "") ?: ""
            return !running && p.length > 0
        }

        @JvmStatic
        fun percent(): Int = if (total > 0) (done * 100 / total).toInt() else 0

        /** Texto del estado para los ajustes. */
        @JvmStatic
        fun status(c: Context): String? {
            val p = c.getSharedPreferences("launcher", 0)
            if (running) return I18n.t("Descargando") + " " + name + " · " + percent() + " % (" + mb(done) + " / " + mb(total) + ")" +
                (if (speed > 0) " · " + Math.round(speed / 1024.0) + " KB/s" else "")
            val path = p.getString("map_dl_path", "") ?: ""
            if (path.length == 0) return null
            val t = p.getLong("map_dl_total", 0)
            val part = File((p.getString("map_dl_dest", "") ?: "") + ".part")
            val d = part.length()
            return I18n.t("Descarga en pausa") + ": " + p.getString("map_dl_name", "") + (if (t > 0) " · " + (d * 100 / t) + " %" else "") +
                (if (error != null) " · " + error else "")
        }

        // ── descarga ──

        /** Empieza (o continúa) la descarga de path («south-america/colombia.map»). */
        @JvmStatic
        fun start(ctx: Context, path: String, display: String) {
            if (running) return
            val c = ctx.applicationContext
            val p = c.getSharedPreferences("launcher", 0)
            val file = path.substring(path.lastIndexOf('/') + 1)
            val dest = File(folder(c), file)
            if (path != (p.getString("map_dl_path", "") ?: "")) {
                // otro mapa: lo que hubiera a medias se descarta
                val old = p.getString("map_dl_dest", "") ?: ""
                if (old.length > 0) File(old + ".part").delete()
                p.edit().putString("map_dl_path", path).putString("map_dl_name", display).putString("map_dl_dest", dest.absolutePath)
                    .remove("map_dl_etag").remove("map_dl_total").apply()
            }
            resume(c)
        }

        /** Continúa la descarga guardada. */
        @JvmStatic
        fun resume(ctx: Context) {
            if (running) return
            val c = ctx.applicationContext
            val p = c.getSharedPreferences("launcher", 0)
            val path = p.getString("map_dl_path", "") ?: ""
            if (path.length == 0) return
            running = true; stop = false; discard = false; error = null; speed = 0
            name = p.getString("map_dl_name", path)
            total = p.getLong("map_dl_total", 0)
            val dest = File(p.getString("map_dl_dest", "") ?: "")
            val part = File(dest.absolutePath + ".part")
            done = part.length()
            Thread {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
                Net.init(c)
                var err: String? = null
                var ok = false
                var fails = 0
                try {
                    dest.parentFile?.mkdirs()
                    while (!stop) {
                        try {
                            if (download(p, path, part)) {
                                ok = true
                                break
                            }
                            fails = 0
                        } catch (e: IOException) {
                            // se cortó la señal o el servidor: se espera y se continúa donde iba (hasta 8 intentos seguidos)
                            if (++fails > 8 || stop) throw e
                            error = I18n.t("sin conexión, reintentando…")
                            var i = 0
                            while (i < fails * 5 && !stop) {
                                Thread.sleep(1000)
                                i++
                            }
                            error = null
                        }
                    }
                    if (ok) {
                        if (total > 0 && part.length() != total) throw IOException(I18n.t("el archivo quedó incompleto"))
                        val tmp = File(dest.absolutePath + ".old")
                        if (dest.exists() && !dest.renameTo(tmp)) dest.delete()
                        if (!part.renameTo(dest)) throw IOException(I18n.t("no se pudo guardar el archivo"))
                        try {
                            OfflineMap.open(dest).close()   // que sea un mapa válido
                        } catch (e: IOException) {
                            dest.delete()
                            if (tmp.exists()) tmp.renameTo(dest)
                            throw e
                        }
                        tmp.delete()
                        p.edit().remove("map_dl_path").remove("map_dl_name").remove("map_dl_dest").remove("map_dl_etag").remove("map_dl_total")
                            .putString("map_file", dest.absolutePath).apply()
                    }
                } catch (e: Throwable) {
                    err = if (e is IOException && e.message != null) e.message else e.toString()
                    if (e is java.net.UnknownHostException) err = I18n.t("sin internet")
                }
                if (discard) {
                    part.delete()
                    p.edit().remove("map_dl_path").remove("map_dl_name").remove("map_dl_dest").remove("map_dl_etag").remove("map_dl_total").apply()
                    err = null
                }
                val fok = ok && err == null
                val ferr = if (stop) null else err
                ui.post {
                    running = false
                    error = ferr
                    finishedOk = fok
                    if (fok) {
                        // si el mismo archivo ya estaba abierto, cerrarlo para leer el nuevo
                        val open = LiveMapView.fileMap
                        if (open != null && dest == open.file) {
                            open.close()
                            LiveMapView.fileMap = null
                        }
                        LiveMapView.loadFile(c)
                    }
                    onFinish?.run()
                }
            }.start()
        }

        /** Pausa (conserva lo descargado) o cancela (lo borra). */
        @JvmStatic
        fun stop(cancel: Boolean) {
            discard = cancel
            stop = true
        }

        /** Descarga desde donde iba. true = terminado; false = el servidor cambió el archivo y hay que volver a empezar. */
        private fun download(p: SharedPreferences, path: String, part: File): Boolean {
            var from = part.length()
            val etag = p.getString("map_dl_etag", null)
            var c: HttpURLConnection? = null
            try {
                c = open(path, from, etag)
                val code = c.responseCode
                if (code == 416 && total > 0 && from >= total) return true   // ya estaba completo
                if (code != 200 && code != 206) throw IOException("HTTP " + code)
                val newTag = c.getHeaderField("ETag")
                if (code == 200 || (etag != null && newTag != null && etag != newTag)) {
                    // sin «Range» o el mapa cambió en el servidor: se empieza de cero
                    if (code == 206) {
                        c.disconnect()
                        RandomAccessFile(part, "rw").setLength(0)
                        p.edit().remove("map_dl_etag").apply()
                        return false
                    }
                    from = 0
                }
                val len = parseLong(c.getHeaderField("Content-Length"))
                total = if (len >= 0) from + len else total
                p.edit().putString("map_dl_etag", newTag).putLong("map_dl_total", total).apply()
                val parent = part.parentFile
                if (parent != null && free(parent) >= 0 && free(parent) < total - from + 20L * 1024 * 1024)
                    throw IOException(I18n.t("no hay espacio suficiente") + " (" + mb(total - from) + ")")
                val out = RandomAccessFile(part, "rw")
                try {
                    out.setLength(from)
                    out.seek(from)
                    val ins = c.inputStream
                    val buf = ByteArray(64 * 1024)
                    var t0 = System.currentTimeMillis()
                    var b0 = from
                    done = from
                    while (!stop) {
                        val n = ins.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                        done += n
                        val now = System.currentTimeMillis()
                        if (now - t0 >= 2000) {
                            speed = (done - b0) * 1000 / (now - t0)
                            t0 = now
                            b0 = done
                        }
                    }
                    ins.close()
                } finally {
                    out.close()
                }
                if (stop) return false
                if (total > 0 && done < total) throw IOException(I18n.t("se cortó la descarga"))
                return true
            } finally {
                c?.disconnect()
            }
        }

        private fun parseLong(s: String?): Long {
            return try {
                if (s == null) -1 else s.trim().toLong()
            } catch (e: NumberFormatException) {
                -1
            }
        }

        private fun open(path: String, from: Long, etag: String?): HttpURLConnection {
            if (!useHttp) {
                try {
                    val c = Net.open("https://$BASE$path", 20000)
                    if (from > 0) {
                        c.setRequestProperty("Range", "bytes=$from-")
                        if (etag != null) c.setRequestProperty("If-Range", etag)
                    }
                    c.responseCode   // aquí se hace el saludo seguro
                    return c
                } catch (e: javax.net.ssl.SSLException) {
                    useHttp = true
                }
            }
            val c = Net.open("http://$BASE$path", 20000)
            if (from > 0) {
                c.setRequestProperty("Range", "bytes=$from-")
                if (etag != null) c.setRequestProperty("If-Range", etag)
            }
            return c
        }
    }
}
