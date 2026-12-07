package com.stradaos.launcher

import android.content.Context
import org.json.JSONObject
import java.util.LinkedHashMap
import java.util.Locale
import java.util.regex.Pattern

/**
 * Busca versiones nuevas en GitHub Releases.
 * Orden: API de GitHub → update.json del repositorio (raw) → update.json por jsDelivr (también http,
 * para pantallas con Android 4.x que no logran el cifrado de GitHub; solo si ninguna fuente cifrada respondió).
 * Seguridad: de las fuentes solo se toma el número de versión. El APK se descarga siempre de los Releases del
 * repositorio y, antes de instalarlo, se comprueba que sea StradaOS firmado con la misma llave (Main.verifyApk).
 */
class Updates private constructor() {

    class Release {
        @JvmField var source: String? = null
        @JvmField var version: String? = null   // "2.8.0"
        @JvmField var notes: String = ""
        @JvmField var pageUrl: String = RELEASES_URL
        @JvmField var apkUrl: String? = null
    }

    interface Listener {
        fun onResult(newer: Release?, error: String?)
    }

    companion object {
        const val OWNER = "lordnordic-debug"
        const val REPO = "StradaOS"
        const val REPO_URL = "https://github.com/" + OWNER + "/" + REPO
        const val RELEASES_URL = REPO_URL + "/releases/latest"

        /** Página oficial (GitHub Pages). Con el repositorio, las únicas fuentes oficiales de StradaOS. */
        const val SITE_URL = "https://" + OWNER + ".github.io/" + REPO + "/"

        /** Ficha de StradaOS en Google Play (mismo paquete que la de GitHub). */
        const val PLAY_URL = "https://play.google.com/store/apps/details?id=com.stradaos.launcher"

        /** Ficha de StradaOS Link en Google Play (P5): la versión de Play manda ahí el código QR del panel del celular. */
        const val LINK_PLAY_URL = "https://play.google.com/store/apps/details?id=com.stradaos.link"

        /**
         * 2.41: aviso contra estafas en la ventana de «Nueva versión» (stradaos.com se hizo pasar por el sitio oficial y
         * cobraba por un «StradaOS Pro»). Sale siempre, salvo que las notas de la versión nueva traigan una línea
         * «[](#sin-aviso)». Para retirarlo cuando todo vuelva a la normalidad basta con poner esa línea en
         * changelogs/X.md de la próxima versión: así también lo dejan de mostrar las 2.41 ya instaladas, sin tocar el
         * código. (Las versiones anteriores convierten esa línea en una línea en blanco.)
         */
        @JvmStatic
        fun scamNotice(notes: String?): Boolean {
            return notes == null || !notes.contains("[](#sin-aviso)")
        }

        const val ISSUES_URL = REPO_URL + "/issues"
        const val DONATE_DEFAULT = REPO_URL + "#-apoya-el-proyecto"

        /** Único lugar del que se descarga el APK (los Releases del repositorio). */
        const val APK_PREFIX = REPO_URL + "/releases/download/v"

        private val JSON_URLS = arrayOf(
            "https://raw.githubusercontent.com/" + OWNER + "/" + REPO + "/main/update.json",
            "https://cdn.jsdelivr.net/gh/" + OWNER + "/" + REPO + "@main/update.json",
            "http://cdn.jsdelivr.net/gh/" + OWNER + "/" + REPO + "@main/update.json"
        )

        private var lastError = ""

        /** Resultado de cada fuente en la última búsqueda (para mostrarlo en Acerca de). */
        @JvmField var lastReport = ""

        private fun shortErr(e: Throwable): String {
            val m = e.toString()
            if (m.contains("SSL") || m.contains("andshake")) return "cifrado no compatible"
            if (m.contains("UnknownHost")) return "sin internet"
            if (m.contains("imeout")) return "tiempo agotado"
            if (m.contains("HTTP ")) return m.substring(m.indexOf("HTTP "))
            return "error de red"
        }

        @JvmStatic
        fun donateUrl(c: Context): String {
            val u = c.getSharedPreferences("launcher", 0).getString("donate_url", "")
            return if (trustedDonate(u)) u!! else DONATE_DEFAULT
        }

        @JvmStatic
        fun currentVersion(c: Context): String {
            return try {
                c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "0"
            } catch (e: Throwable) {
                "0"
            }
        }

        /**
         * true si la app se instaló desde una tienda tipo F-Droid (F-Droid, IzzyOnDroid con Droid-ify, Neo Store…).
         * En ese caso las actualizaciones las entrega esa tienda, y bajarlas de GitHub es opcional (opt-in),
         * como piden las reglas de IzzyOnDroid y F-Droid.
         */
        @JvmStatic
        fun fromFdroid(c: Context): Boolean {
            var i = installer(c) ?: return false
            i = i.lowercase(Locale.US)
            return i.contains("fdroid") || i.contains("droidify") || i.contains("neostore") || i.contains("foxydroid") || i.contains("izzy")
        }

        private fun installer(c: Context): String? {
            return try {
                c.packageManager.getInstallerPackageName(c.packageName)
            } catch (e: Throwable) {
                null
            }
        }

        /** Nombre de la tienda para mostrarlo (por ejemplo «F-Droid / IzzyOnDroid»). */
        @JvmStatic
        fun storeName(c: Context): String {
            val i = installer(c) ?: return "tu tienda de apps"
            if (i.contains("droidify")) return "Droid-ify"
            if (i.contains("neostore") || i.contains("machiav3lli")) return "Neo Store"
            return "F-Droid / IzzyOnDroid"
        }

        /** Busca en segundo plano. newer = null si ya está al día. */
        @JvmStatic
        fun check(ctx: Context, l: Listener) {
            Thread {
                // Se consultan todas las fuentes y gana la versión más alta: una copia en caché (jsDelivr)
                // puede estar atrasada horas, y en Android 4.x algunas fuentes fallan por el cifrado.
                var r: Release? = null
                val rep = StringBuilder()
                val names = arrayOf("GitHub", "GitHub (raw)", "jsDelivr", "jsDelivr (http)")
                var secureOk = false
                var i = 0
                while (i <= JSON_URLS.size) {
                    val plain = i > 0 && JSON_URLS[i - 1].startsWith("http:")
                    // la fuente sin cifrar (para Android 4.x) solo se consulta si ninguna fuente segura respondió
                    if (plain && secureOk) {
                        i++
                        continue
                    }
                    var c: Release? = null
                    try {
                        c = if (i == 0) fromApi() else fromJson(ctx, JSON_URLS[i - 1])
                    } catch (e: Throwable) {
                        lastError = names[i] + ": " + e
                        rep.append(names[i]).append(": ").append(shortErr(e)).append('\n')
                    }
                    val found = c
                    if (found != null) {
                        if (!plain) secureOk = true
                        rep.append(names[i]).append(": ").append(found.version).append('\n')
                        val cur = r
                        if (cur == null || compare(found.version!!, cur.version!!) > 0) {
                            r = found
                            found.source = names[i]
                        }
                        if (i == 0) break // la API de GitHub siempre está al día
                    }
                    i++
                }
                lastReport = rep.toString().trim()
                val p = ctx.getSharedPreferences("launcher", 0)
                val res = r
                if (res == null) {
                    l.onResult(null, lastError)
                    return@Thread
                }
                p.edit().putLong("upd_last", System.currentTimeMillis()).putString("upd_latest", res.version).apply()
                l.onResult(if (compare(res.version!!, currentVersion(ctx)) > 0) res else null, null)
            }.start()
        }

        private fun fromApi(): Release {
            val o = JSONObject(String(Net.get("https://api.github.com/repos/" + OWNER + "/" + REPO + "/releases/latest", 10000), Charsets.UTF_8))
            val r = Release()
            r.version = safeVersion(o.getString("tag_name"))
            r.notes = o.optString("body", "")
            links(r)
            return r
        }

        private fun fromJson(c: Context, url: String): Release {
            val o = JSONObject(String(Net.get(url, 10000), Charsets.UTF_8))
            val r = Release()
            r.version = safeVersion(o.getString("version"))
            r.notes = o.optString("notes", "")
            // los enlaces no se toman del archivo: se arman siempre hacia los Releases del repositorio
            links(r)
            // el enlace de donación solo se acepta por una fuente cifrada y hacia sitios conocidos
            val d = o.optString("donate_url", "")
            if (url.startsWith("https://") && trustedDonate(d)) c.getSharedPreferences("launcher", 0).edit().putString("donate_url", d).apply()
            return r
        }

        /** Solo números y puntos (p. ej. «2.11.1»); cualquier otra cosa se rechaza. */
        @JvmStatic
        fun safeVersion(tag: String): String {
            val v = clean(tag)
            if (!v.matches(Regex("\\d{1,4}(\\.\\d{1,4}){0,3}"))) throw Exception("versión no válida")
            return v
        }

        /** Página y APK de la versión, siempre en github.com/lordnordic-debug/StradaOS. */
        private fun links(r: Release) {
            r.pageUrl = REPO_URL + "/releases/tag/v" + r.version
            r.apkUrl = APK_PREFIX + r.version + "/StradaOS-" + r.version + ".apk"
        }

        @JvmStatic
        fun trustedDonate(u: String?): Boolean {
            return u != null && (u.startsWith("https://ko-fi.com/") || u.startsWith("https://github.com/sponsors/")
                || u.startsWith("https://www.paypal.com/") || u.startsWith(REPO_URL))
        }

        @JvmStatic
        fun clean(tag: String): String {
            var t = tag.trim()
            while (t.isNotEmpty() && !Character.isDigit(t[0])) t = t.substring(1)
            return t
        }

        /** Compara "2.10.1" con "2.9": >0 si a es más nueva. */
        @JvmStatic
        fun compare(a: String, b: String): Int {
            val x = clean(a).split(Regex("[^0-9]+"))
            val y = clean(b).split(Regex("[^0-9]+"))
            for (i in 0 until Math.max(x.size, y.size)) {
                val p = if (i < x.size && x[i].isNotEmpty()) Integer.parseInt(x[i]) else 0
                val q = if (i < y.size && y[i].isNotEmpty()) Integer.parseInt(y[i]) else 0
                if (p != q) return if (p > q) 1 else -1
            }
            return 0
        }

        /**
         * Notas en el idioma de la pantalla. changelogs/X.md trae primero el español y después secciones que empiezan con
         * una línea «[](#lang-en)», «[](#lang-pt)»…: un enlace vacío que GitHub no muestra y que {@link #plain} de las
         * versiones anteriores convierte en una línea en blanco (así a ellas les salen las dos, sin marcas raras). Sin
         * sección para el idioma elegido, en inglés; en español, la primera. Se quita lo que va después de una línea «---»
         * (las instrucciones de instalación del Release: el aviso ya descarga e instala).
         */
        @JvmStatic
        fun localNotes(md: String?): String {
            if (md == null) return ""
            val secs = LinkedHashMap<String, StringBuilder>()
            var cur = "es"
            secs[cur] = StringBuilder()
            var cut = false
            for (line in md.replace("\r", "").split("\n")) {
                val m = LANG_MARK.matcher(line)
                if (m.matches()) {
                    cur = m.group(1)!!.lowercase(Locale.US)
                    if (!secs.containsKey(cur)) secs[cur] = StringBuilder()
                    cut = false
                    continue
                }
                if (line.trim() == "---") cut = true
                if (!cut) secs[cur]?.append(line)?.append('\n')
            }
            val lang = I18n.lang ?: "es"
            var pick = secs[lang]
            if ((pick == null || pick.toString().trim().isEmpty()) && lang != "es") pick = secs["en"]
            if (pick == null || pick.toString().trim().isEmpty()) pick = secs["es"]
            return pick?.toString()?.trim() ?: ""
        }

        private val LANG_MARK: Pattern = Pattern.compile("^\\s*\\[\\]\\(#lang-([a-zA-Z]{2})\\)\\s*$")

        /** Notas de la versión sin marcas de Markdown, para mostrarlas en pantalla. */
        @JvmStatic
        fun plain(md: String?): String {
            if (md == null) return ""
            val b = StringBuilder()
            for (line in md.replace("\r", "").split("\n")) {
                var t = line.replace(Regex("^#+\\s*"), "").replace(Regex("\\*\\*|__|`"), "")
                    .replace(Regex("!\\[[^\\]]*\\]\\([^)]*\\)"), "").replace(Regex("\\[([^\\]]*)\\]\\([^)]*\\)"), "\$1")
                val tt = t.trim()
                if (tt.startsWith("- ") || tt.startsWith("* ")) t = "• " + tt.substring(2)
                b.append(t).append('\n')
            }
            return b.toString().trim()
        }
    }
}
