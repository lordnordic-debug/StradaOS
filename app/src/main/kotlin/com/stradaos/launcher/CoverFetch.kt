package com.stradaos.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.ArrayList
import java.util.Arrays
import java.util.Collections
import java.util.Comparator
import java.util.Date
import java.util.HashMap
import java.util.HashSet
import java.util.Locale

/**
 * Carátula desde internet (opcional, Ajustes → Música) para las canciones que llegan sin ella, sobre todo por
 * Bluetooth. Busca la canción en MusicBrainz y baja la portada del álbum de Cover Art Archive (bases abiertas, sin
 * clave); si ahí no está, o no responden, la busca en iTunes (también sin clave). Solo se envían el título y el artista. Lo encontrado se guarda en el equipo: la misma canción no se vuelve
 * a pedir y se ve aunque no haya señal.
 */
class CoverFetch private constructor() {

    interface Listener {
        fun onCover(key: String, art: Bitmap?)
    }

    companion object {
        private const val UA = "StradaOS ( https://github.com/lordnordic-debug/StradaOS )"
        private const val MAX_FILES = 400

        /** MusicBrainz pide como mucho una consulta por segundo. */
        private var lastQueryAt: Long = 0

        @JvmField var lastInfo: String = "—"

        /** Clave de la canción (también nombre del archivo guardado). */
        @JvmStatic
        fun key(artist: String?, title: String?): String {
            return md5((clean(artist) + "|" + clean(title)).lowercase(Locale.US))
        }

        /** En otro hilo; el listener recibe null si no hay carátula (en ese mismo hilo). */
        @JvmStatic
        fun fetch(c: Context, artist: String?, title: String?, l: Listener) {
            val k = key(artist, title)
            Thread {
                var b: Bitmap? = null
                try {
                    b = load(c, artist, title, k)
                } catch (e: Throwable) {
                    lastInfo = title + ": " + brief(e)
                }
                l.onCover(k, b)
            }.start()
        }

        private fun load(c: Context, artist: String?, title: String?, key: String): Bitmap? {
            val dir = File(c.cacheDir, "covers")
            val f = File(dir, "$key.jpg")
            val none = File(dir, "$key.none")
            if (f.exists()) {
                lastInfo = title + ": guardada en el equipo"
                return decode(f)
            }
            // «no hay» se recuerda una semana (MusicBrainz crece; después se vuelve a probar)
            if (none.exists() && System.currentTimeMillis() - none.lastModified() < 7L * 24 * 3600 * 1000) {
                lastInfo = title + ": sin carátula (ya se buscó)"
                return null
            }
            val a = clean(artist)
            val t = clean(title)
            if (a.isEmpty() || t.isEmpty()) return null
            Net.init(c)   // TLS 1.2 y certificados actuales en Android 4.x
            var b: Bitmap? = null
            var err: Throwable? = null
            var mbAnswered = false
            var itAnswered = false
            // 2.36: el diagnóstico dice qué pasó en cada paso (el 11 nov. un «no encontrada» escondía el error real)
            var mb = ""
            var it = "no se probó"
            var dzEarlyErr: String? = null
            var dzEarly = false
            if (android.os.Build.VERSION.SDK_INT < 21) {
                // 2.36 r2: en Android 4.x (Picanto y emuladores 4.1/4.2) MusicBrainz, Cover Art Archive (archive.org) e iTunes
                // rechazan su cifrado y exigen https; Deezer sí lo acepta. Se prueba primero para no esperar tres fallos.
                plainUsed = false
                try {
                    b = deezer(t, a, dir, f)
                    dzEarly = true
                    if (b != null) {
                        lastInfo = title + ": descargada de Deezer" + (if (plainUsed) " (sin cifrar)" else "")
                        return b
                    }
                } catch (e: Throwable) {
                    dzEarlyErr = brief(e)
                }
            }
            plainUsed = false
            try {
                b = musicBrainz(t, a, dir, f)
                mbAnswered = true
                mb = if (b != null) "sí" else "sin portada"
            } catch (e: Throwable) {
                err = e
                mb = brief(e)
            }
            if (plainUsed) mb += " (sin cifrar)"
            if (b != null) {
                lastInfo = title + ": descargada de Cover Art Archive" + (if (plainUsed) " (sin cifrar)" else "")
                return b
            }
            plainUsed = false
            try {
                b = itunes(t, a, dir, f)
                itAnswered = true
                it = if (b != null) "sí" else "sin portada"
            } catch (e: Throwable) {
                if (err == null) err = e
                it = brief(e)
            }
            if (plainUsed) it += " (sin cifrar)"
            if (b != null) {
                lastInfo = title + ": descargada de iTunes" + (if (plainUsed) " (sin cifrar)" else "")
                return b
            }
            // 2.36 r2: Deezer, tercera fuente (su API y sus imágenes responden también sin cifrar)
            var dzAnswered = false
            var dz = ""
            plainUsed = false
            if (dzEarly) {
                dzAnswered = true
                dz = "sin portada"          // ya se probó primero (Android 4.x)
            } else if (dzEarlyErr != null) {
                dz = dzEarlyErr
            } else try {
                b = deezer(t, a, dir, f)
                dzAnswered = true
                dz = if (b != null) "sí" else "sin portada"
            } catch (e: Throwable) {
                if (err == null) err = e
                dz = brief(e)
            }
            if (plainUsed) dz += " (sin cifrar)"
            if (b != null) {
                lastInfo = title + ": descargada de Deezer" + (if (plainUsed) " (sin cifrar)" else "")
                return b
            }
            if (mbAnswered && itAnswered && dzAnswered) {
                // las tres respondieron y no hay portada: se anota (sin internet no se llega aquí)
                save(dir, none, ByteArray(0))
                lastInfo = title + ": no está en MusicBrainz, iTunes ni Deezer"
                return null
            }
            lastInfo = title + ": falló · MusicBrainz: " + mb + " · iTunes: " + it + " · Deezer: " + dz
            return null
        }

        /** MusicBrainz + Cover Art Archive. null si respondieron y no hay portada. */
        private fun musicBrainz(t: String, a: String, dir: File, f: File): Bitmap? {
            val base = "recording:\"" + lucene(t) + "\" AND artist:\"" + lucene(a) + "\""
            // Primero solo álbumes, sencillos y EP oficiales: las canciones famosas tienen cientos de grabaciones y las
            // primeras suelen ser directos o recopilatorios (Bohemian Rhapsody daba un disco en vivo). Si no, sin filtro.
            val queries = arrayOf(
                base + " AND status:official AND (primarytype:album OR primarytype:single OR primarytype:ep)" +
                    " AND NOT secondarytype:live AND NOT secondarytype:compilation",
                base
            )
            val tried = ArrayList<String>()
            for (q in queries) {
                for (id in groups(q)) {
                    if (tried.contains(id)) continue
                    if (tried.size >= 6) break   // como mucho 6 portadas probadas por canción
                    tried.add(id)
                    val img: ByteArray
                    try {
                        img = get("https://coverartarchive.org/release-group/$id/front-500", 12000)
                    } catch (e: NotFound) {
                        continue
                    }
                    val b = BitmapFactory.decodeByteArray(img, 0, img.size)
                    if (b == null) continue
                    save(dir, f, img)
                    return b
                }
            }
            return null
        }

        /** Discos que no son el original: si hay otro, mejor ese (Bohemian Rhapsody daba la banda sonora de la película). */
        private val NOT_ORIGINAL = arrayOf("live", "directo", "vivo", "concierto", "unplugged", "acoustic", "acustico",
            "soundtrack", "banda sonora", "greatest", "hits", "best of", "essential", "esencial", "lo mejor", "grandes exitos",
            "collection", "coleccion", "remix", "karaoke", "tribute", "tributo")

        /**
         * iTunes Search (sin clave). Solo vale un resultado del mismo artista con el mismo título: la búsqueda es por
         * palabras y también devuelve otras canciones. Entre los que valen, primero los discos originales.
         */
        private fun itunes(t: String, a: String, dir: File, f: File): Bitmap? {
            var country = Locale.getDefault().country
            if (country == null || country.length != 2) country = "US"
            val root = JSONObject(
                String(
                    get(
                        "https://itunes.apple.com/search?media=music&entity=song&limit=25&country=" +
                            country + "&term=" + URLEncoder.encode(a + " " + t, "UTF-8"), 10000
                    ), Charsets.UTF_8
                )
            )
            val res = root.optJSONArray("results")
            val nt = norm(t)
            val na = artistKey(a)
            var best: String? = null
            var bestPenalty = Int.MAX_VALUE
            if (res != null) for (i in 0 until res.length()) {
                val r = res.getJSONObject(i)
                val art = r.optString("artworkUrl100", "")
                if (art.isEmpty() || nt != norm(clean(r.optString("trackName")))) continue
                val ra = artistKey(r.optString("artistName"))
                if (ra.isEmpty() || !(ra.contains(na) || na.contains(ra))) continue
                val va = norm(r.optString("collectionArtistName"))
                if (va.startsWith("various") || va.startsWith("varios")) continue   // recopilatorio de varios artistas
                val col = " " + norm(r.optString("collectionName")) + " "
                var penalty = 0
                for (w in NOT_ORIGINAL) if (col.contains(" $w ")) penalty++
                if (penalty < bestPenalty) {
                    bestPenalty = penalty
                    best = art
                }
            }
            if (best == null) return null
            val img = get(best.replace("100x100bb", "600x600bb"), 12000)
            val b = BitmapFactory.decodeByteArray(img, 0, img.size)
            if (b != null) save(dir, f, img)
            return b
        }

        /** 2.36 r2: Deezer (api.deezer.com, sin clave). Mismo criterio que iTunes: título igual y artista que coincide. */
        private fun deezer(t: String, a: String, dir: File, f: File): Bitmap? {
            val best = deezerFind(t, a, 10000, null) ?: return null
            val img = get(best, 12000)
            val b = BitmapFactory.decodeByteArray(img, 0, img.size)
            if (b != null) save(dir, f, img)
            return b
        }

        private fun deezerFind(t: String, a: String, timeoutMs: Int, trace: StringBuilder?): String? {
            val root = JSONObject(
                String(
                    get(
                        "https://api.deezer.com/search?limit=25&q=" +
                            URLEncoder.encode("artist:\"" + a + "\" track:\"" + t + "\"", "UTF-8"), timeoutMs, trace
                    ), Charsets.UTF_8
                )
            )
            val res = root.optJSONArray("data")
            val nt = norm(t)
            val na = artistKey(a)
            var best: String? = null
            var bestPenalty = Int.MAX_VALUE
            if (res != null) for (i in 0 until res.length()) {
                val r = res.getJSONObject(i)
                val al = r.optJSONObject("album")
                val ar = r.optJSONObject("artist")
                val cover = if (al != null) al.optString("cover_big", al.optString("cover_medium", "")) else ""
                if (cover.isEmpty() || nt != norm(clean(r.optString("title")))) continue
                val ra = artistKey(if (ar != null) ar.optString("name") else "")
                if (ra.isEmpty() || !(ra.contains(na) || na.contains(ra))) continue
                val col = " " + norm(if (al != null) al.optString("title") else "") + " "
                var penalty = 0
                for (w in NOT_ORIGINAL) if (col.contains(" $w ")) penalty++
                if (penalty < bestPenalty) {
                    bestPenalty = penalty
                    best = cover
                }
            }
            return best
        }

        /** Artista para comparar: «Fito & Fitipaldis» = «Fito y Fitipaldis». */
        private fun artistKey(s: String): String {
            return (" " + norm(s) + " ").replace(Regex(" (y|and|e|et|und|the) "), " ").replace(Regex("\\s+"), " ").trim()
        }

        /** Para comparar nombres: minúsculas, sin tildes ni signos («ROSALÍA» = «Rosalía»). */
        private fun norm(s: String?): String {
            if (s == null) return ""
            val x = java.text.Normalizer.normalize(s.lowercase(Locale.US), java.text.Normalizer.Form.NFD)
            return x.replace(Regex("\\p{M}+"), "").replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
        }

        /** «Various Artists» en MusicBrainz: sus recopilatorios traen otra portada, mejor ninguna. */
        private const val VARIOUS = "89ad4ac3-39f7-470e-963a-56509c546377"

        /**
         * Grupos de álbum (release groups) de las grabaciones que coinciden bien, en orden: primero álbumes, sencillos y
         * EP oficiales del más antiguo al más nuevo (el original antes que reediciones y remixes), después bandas
         * sonoras, directos y el resto. Los recopilatorios de varios artistas no entran.
         */
        private fun groups(q: String): List<String> {
            synchronized(CoverFetch::class.java) {
                val wait = lastQueryAt + 1100 - SystemClock.elapsedRealtime()
                if (wait > 0) Thread.sleep(wait)
                lastQueryAt = SystemClock.elapsedRealtime()
            }
            val root = JSONObject(
                String(
                    get(
                        "https://musicbrainz.org/ws/2/recording/?fmt=json&limit=10&query=" +
                            URLEncoder.encode(q, "UTF-8"), 10000
                    ), Charsets.UTF_8
                )
            )
            val recs = root.optJSONArray("recordings")
            val date = HashMap<String, String>()   // grupo bueno → fecha más antigua
            val good = ArrayList<String>()
            val other = ArrayList<String>()
            if (recs != null) for (i in 0 until recs.length()) {
                val r = recs.getJSONObject(i)
                if (r.optInt("score", 0) < 90) continue
                val rels = r.optJSONArray("releases")
                if (rels != null) for (j in 0 until rels.length()) {
                    val rel = rels.getJSONObject(j)
                    val rg = rel.optJSONObject("release-group")
                    if (rg == null || rg.optString("id", "").isEmpty()) continue
                    val ac: JSONArray? = rel.optJSONArray("artist-credit")
                    val first = if (ac != null && ac.length() > 0) ac.optJSONObject(0) else null
                    val firstArtist = if (first != null) first.optJSONObject("artist") else null
                    if (firstArtist != null && VARIOUS == firstArtist.optString("id")) continue
                    val id = rg.getString("id")
                    val type = rg.optString("primary-type", "")
                    val sec = rg.optJSONArray("secondary-types")
                    val official = "Official" == rel.optString("status", "Official")
                    if (official && (sec == null || sec.length() == 0) &&
                        ("Album" == type || "Single" == type || "EP" == type)
                    ) {
                        var d = rel.optString("date", "")
                        if (d.isEmpty()) d = "9999"
                        if (!good.contains(id)) {
                            good.add(id)
                            date[id] = d
                        } else if (date[id] != null && d < date[id]!!) date[id] = d
                    } else if (!good.contains(id) && !other.contains(id)) {
                        other.add(id)
                    }
                }
            }
            Collections.sort(good, Comparator<String> { x, y -> date[x]!!.compareTo(date[y]!!) })
            good.addAll(other)
            return good
        }

        private class NotFound : Exception()

        /** Se usó el respaldo sin cifrar en la última consulta (Android 4.x). */
        @Volatile private var plainUsed = false

        private fun get(url: String, timeoutMs: Int): ByteArray = get(url, timeoutMs, null)

        /**
         * GET siguiendo redirecciones a mano (Cover Art Archive manda a archive.org, en otro servidor). 2.36: en Android 4.x
         * (API < 21), si el saludo seguro falla (cifrados o certificados que la pantalla no maneja), se reintenta esa misma
         * dirección por http: solo viajan el título y el artista, o la imagen. {@code trace} anota cada salto (diagnóstico).
         */
        private fun get(url0: String, timeoutMs: Int, trace: StringBuilder?): ByteArray {
            var url = url0
            var busy = 0
            val seen = HashSet<String>()
            var hop = -1
            while (hop < 7) {
                hop++
                // 2.36 r2: en el Picanto, sin cifrar, el servidor mandaba otra vez a https y se daba vueltas hasta «demasiadas
                // redirecciones». Si una dirección se repite, ese servidor exige https y la pantalla no puede con su cifrado.
                if (!seen.add(url)) throw Exception("el servidor exige https y esta pantalla no puede con su cifrado (" + host(url) + ")")
                val h = Net.open(url, timeoutMs)
                h.instanceFollowRedirects = false
                h.setRequestProperty("User-Agent", UA)
                val t0 = SystemClock.elapsedRealtime()
                try {
                    var code: Int
                    try {
                        code = h.responseCode
                    } catch (e: javax.net.ssl.SSLException) {
                        trace?.append("  ")?.append(host(url))?.append(": ")?.append(brief(e))?.append('\n')
                        if (android.os.Build.VERSION.SDK_INT >= 21 || !url.startsWith("https://")) throw e
                        url = "http://" + url.substring(8)
                        plainUsed = true
                        trace?.append("  → sin cifrar\n")
                        continue
                    }
                    if (trace != null) {
                        trace.append("  ").append(if (url.startsWith("https")) "https " else "http ").append(host(url))
                            .append(": HTTP ").append(code).append(" (").append(SystemClock.elapsedRealtime() - t0).append(" ms)\n")
                    }
                    if (code >= 300 && code < 400) {
                        val loc = h.getHeaderField("Location") ?: throw Exception("HTTP $code")
                        var next = URL(URL(url), loc).toString()
                        // ya sin cifrar: si el servidor manda de vuelta a https, se sigue sin cifrar (http → https → http…)
                        if (plainUsed && next.startsWith("https://") && android.os.Build.VERSION.SDK_INT < 21 && url.startsWith("http://"))
                            next = "http://" + next.substring(8)
                        url = next
                        continue
                    }
                    if (code == 404) throw NotFound()
                    // MusicBrainz responde 503 cuando está saturado (o si se pregunta muy seguido): se reintenta
                    if (code == 503 && busy++ < 2) {   // ocupado: reintento, no bucle
                        hop--
                        Thread.sleep(2000)
                        seen.remove(url)
                        continue
                    }
                    if (code != 200) throw Exception("HTTP $code")
                    val input = h.inputStream
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(16384)
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        out.write(buf, 0, n)
                    }
                    input.close()
                    return out.toByteArray()
                } finally {
                    h.disconnect()
                }
            }
            throw Exception("demasiadas redirecciones")
        }

        private fun host(url: String): String {
            return try {
                URL(url).host
            } catch (e: Throwable) {
                url
            }
        }

        /** Error en una línea: tipo y mensaje (SSLHandshakeException: …, UnknownHostException: …, HTTP 503…). */
        private fun brief(e: Throwable): String {
            if (e is NotFound) return "no está (404)"
            var c = e
            var cause = c.cause
            while (cause != null && cause !== c) {
                val m = c.message
                if (m != null && m.length >= 4) break
                c = cause
                cause = c.cause
            }
            val m = c.message
            val r = c.javaClass.simpleName + (if (m != null) ": " + m else "")
            return if (r.length > 160) r.substring(0, 160) + "…" else r
        }

        /**
         * 2.36: «Probar la búsqueda de carátulas» (Ajustes → Música): recorre los cuatro pasos con la canción que suena (o
         * una de ejemplo) y anota, servidor por servidor, el código o el error exacto y cuánto tardó. No guarda nada.
         */
        @JvmStatic
        fun test(c: Context, artist: String?, title: String?): String {
            Net.init(c)
            val b = StringBuilder()
            b.append("Android ").append(android.os.Build.VERSION.RELEASE).append(" (API ").append(android.os.Build.VERSION.SDK_INT).append(")\n")
            b.append("Conexión segura: ").append(Net.initInfo).append('\n')
            b.append("Fecha de la pantalla: ").append(SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date()))
                .append(" (si está mal, los certificados fallan)\n")
            var a = clean(artist)
            var t = clean(title)
            if (a.isEmpty() || t.isEmpty()) {
                a = "Juanes"
                t = "La Camisa Negra"
                b.append("Sin canción con artista: se prueba con una de ejemplo\n")
            }
            b.append("Canción: ").append(t).append(" — ").append(a).append("\n\n")
            var group: String? = null
            var art: String? = null
            b.append("1. MusicBrainz (buscar la canción)\n")
            val tr = StringBuilder()
            try {
                val root = JSONObject(
                    String(
                        get(
                            "https://musicbrainz.org/ws/2/recording/?fmt=json&limit=5&query=" +
                                URLEncoder.encode("recording:\"" + lucene(t) + "\" AND artist:\"" + lucene(a) + "\"", "UTF-8"),
                            10000, tr
                        ), Charsets.UTF_8
                    )
                )
                b.append(tr)
                val recs = root.optJSONArray("recordings")
                var i = 0
                while (recs != null && i < recs.length() && group == null) {
                    val rels = recs.getJSONObject(i).optJSONArray("releases")
                    var j = 0
                    while (rels != null && j < rels.length() && group == null) {
                        val rg = rels.getJSONObject(j).optJSONObject("release-group")
                        if (rg != null && rg.optString("id", "").isNotEmpty()) group = rg.getString("id")
                        j++
                    }
                    i++
                }
                b.append("  ").append(if (recs == null) 0 else recs.length()).append(" resultados")
                    .append(if (group != null) "" else ", sin álbum").append('\n')
            } catch (e: Throwable) {
                b.append(tr).append("  ERROR: ").append(brief(e)).append('\n')
            }
            b.append("2. Cover Art Archive (bajar la portada)\n")
            if (group == null) b.append("  no se probó (sin álbum de MusicBrainz)\n")
            else try {
                tr.setLength(0)
                val img = get("https://coverartarchive.org/release-group/" + group + "/front-250", 12000, tr)
                b.append(tr).append("  imagen: ").append(img.size / 1024).append(" KB, ")
                    .append(if (BitmapFactory.decodeByteArray(img, 0, img.size) != null) "se ve bien" else "NO se pudo leer").append('\n')
            } catch (e: Throwable) {
                b.append(tr).append("  ERROR: ").append(brief(e)).append('\n')
            }
            b.append("3. iTunes (buscar la canción)\n")
            try {
                tr.setLength(0)
                val root = JSONObject(
                    String(
                        get(
                            "https://itunes.apple.com/search?media=music&entity=song&limit=5&term=" +
                                URLEncoder.encode(a + " " + t, "UTF-8"), 10000, tr
                        ), Charsets.UTF_8
                    )
                )
                b.append(tr)
                val res = root.optJSONArray("results")
                var i = 0
                while (res != null && i < res.length() && art == null) {
                    val u = res.getJSONObject(i).optString("artworkUrl100", "")
                    if (u.isNotEmpty()) art = u
                    i++
                }
                b.append("  ").append(if (res == null) 0 else res.length()).append(" resultados\n")
            } catch (e: Throwable) {
                b.append(tr).append("  ERROR: ").append(brief(e)).append('\n')
            }
            b.append("4. iTunes (bajar la portada)\n")
            if (art == null) b.append("  no se probó (sin resultado de iTunes)\n")
            else try {
                tr.setLength(0)
                val img = get(art, 12000, tr)
                b.append(tr).append("  imagen: ").append(img.size / 1024).append(" KB, ")
                    .append(if (BitmapFactory.decodeByteArray(img, 0, img.size) != null) "se ve bien" else "NO se pudo leer").append('\n')
            } catch (e: Throwable) {
                b.append(tr).append("  ERROR: ").append(brief(e)).append('\n')
            }
            var dz: String? = null
            b.append("5. Deezer (buscar la canción)\n")
            try {
                tr.setLength(0)
                dz = deezerFind(t, a, 10000, tr)
                b.append(tr).append("  ").append(if (dz != null) "encontrada" else "sin resultado").append('\n')
            } catch (e: Throwable) {
                b.append(tr).append("  ERROR: ").append(brief(e)).append('\n')
            }
            b.append("6. Deezer (bajar la portada)\n")
            if (dz == null) b.append("  no se probó (sin resultado de Deezer)\n")
            else try {
                tr.setLength(0)
                val img = get(dz, 12000, tr)
                b.append(tr).append("  imagen: ").append(img.size / 1024).append(" KB, ")
                    .append(if (BitmapFactory.decodeByteArray(img, 0, img.size) != null) "se ve bien" else "NO se pudo leer").append('\n')
            } catch (e: Throwable) {
                b.append(tr).append("  ERROR: ").append(brief(e)).append('\n')
            }
            return b.toString()
        }

        /** Quita lo que no forma parte del nombre: «(Remastered 2011)», «[Live]», «- Radio Edit», «feat. …». */
        private fun clean(s: String?): String {
            if (s == null) return ""
            var x = s.replace(Regex("[\\(\\[][^\\)\\]]*[\\)\\]]"), " ")
            x = x.replace(Regex("(?i)\\s+(feat\\.?|ft\\.?|featuring)\\s.*$"), "")
            x = x.replace(Regex("(?i)\\s+-\\s+.*(remaster|version|versión|edit|live|mix|mono|stereo).*$"), "")
            return x.replace(Regex("\\s+"), " ").trim()
        }

        private fun lucene(s: String): String {
            return s.replace("\\", " ").replace("\"", " ")
        }

        private fun decode(f: File): Bitmap? {
            val b = BitmapFactory.decodeFile(f.absolutePath)
            if (b == null) f.delete()
            else f.setLastModified(System.currentTimeMillis())   // las más usadas no se borran al limpiar
            return b
        }

        private fun save(dir: File, f: File, data: ByteArray) {
            try {
                dir.mkdirs()
                val o = FileOutputStream(f)
                o.write(data)
                o.close()
                val all = dir.listFiles()
                if (all != null && all.size > MAX_FILES) {
                    Arrays.sort(all, Comparator<File> { x, y ->
                        val a = x.lastModified()   // Long.compare es de Android 4.4
                        val b = y.lastModified()
                        if (a < b) -1 else if (a > b) 1 else 0
                    })
                    for (i in 0 until all.size - MAX_FILES) all[i].delete()
                }
            } catch (ignored: Throwable) { }
        }

        /** Borra todo lo guardado. Devuelve cuántas carátulas había. */
        @JvmStatic
        fun clear(c: Context): Int {
            val all = File(c.cacheDir, "covers").listFiles()
            var n = 0
            if (all != null) for (f in all) {
                if (f.name.endsWith(".jpg")) n++
                f.delete()
            }
            return n
        }

        private fun md5(s: String): String {
            return try {
                val d = MessageDigest.getInstance("MD5").digest(s.toByteArray(Charsets.UTF_8))
                val b = StringBuilder()
                for (x in d) b.append(String.format(Locale.US, "%02x", x.toInt() and 0xff))
                b.toString()
            } catch (e: Throwable) {
                Integer.toHexString(s.hashCode())
            }
        }
    }
}
