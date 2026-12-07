package com.stradaos.launcher

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.location.Location
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.text.format.DateFormat
import android.view.View

import org.json.JSONArray
import org.json.JSONObject

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Socket
import java.net.URL
import java.net.URLEncoder
import java.security.KeyStore
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Arrays
import java.util.Collections
import java.util.Date
import java.util.Locale

import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Navegación paso a paso en vivo sobre el mapa de StradaOS (sin Play Services ni SDKs pesados).
 * Búsqueda con Photon/Nominatim + mapa .map local, rutas con OSRM + A* sin conexión + caché de rutas,
 * y guía por voz con TextToSpeech del sistema.
 */
class Nav {

    class Place {
        @JvmField var name: String? = null
        @JvmField var sub: String? = null
        @JvmField var lat = 0.0
        @JvmField var lon = 0.0
        @JvmField var offline = false
    }

    class Incident {
        @JvmField var lat = 0.0
        @JvmField var lon = 0.0
        @JvmField var category = 0
        @JvmField var delayS = 0
        @JvmField var desc: String? = null
    }

    class Camera {
        @JvmField var lat = 0.0
        @JvmField var lon = 0.0
        @JvmField var alongM = 0.0
        @JvmField var maxSpeedKmh = 0
    }

    class Step {
        @JvmField var lat = 0.0
        @JvmField var lon = 0.0
        @JvmField var distM = 0.0
        @JvmField var durS = 0.0
        /** 0 recto, 1 derecha suave, 2 derecha, 3 derecha cerrada, 4 retorno, 5 izquierda cerrada, 6 izquierda, 7 izquierda suave, 8 rotonda, 9 llegada. */
        @JvmField var icon = 0
        @JvmField var street: String? = null
        @JvmField var instruction: String? = null
        @JvmField var lanes: IntArray? = null
    }

    class Route {
        @JvmField var pts: DoubleArray? = null        // lat0, lon0, lat1, lon1, ...
        @JvmField var stepPtIdx: IntArray? = null     // índice de vértice (0..pts.length/2 - 1) para cada paso
        @JvmField var cumDistM: DoubleArray? = null   // distancia acumulada en metros desde el inicio hasta cada vértice
        @JvmField var segMaxSpeedKmh: ShortArray? = null // límite km/h por segmento (pts.length/2 - 1), 0 = desconocido
        @JvmField val steps: MutableList<Step> = ArrayList()
        @JvmField val waypoints: MutableList<Place> = ArrayList()
        @JvmField val incidents: MutableList<Incident> = ArrayList()
        @JvmField val cameras: MutableList<Camera> = ArrayList()
        @JvmField var totalDistM = 0.0
        @JvmField var totalDurS = 0.0
        @JvmField var trafficDelayS = 0   // retraso por tráfico (segundos, 0 si no hay o no aplica)
        @JvmField var destName: String? = null
        @JvmField var destLat = 0.0
        @JvmField var destLon = 0.0
        @JvmField var offline = false
        @JvmField var source: String? = null       // "tomtom", "osrm", "map", "cache"
    }

    fun interface SearchCb {
        fun onResult(places: List<Place>?, error: String?)
    }

    fun interface RouteCb {
        fun onRoute(r: Route?, error: String?)
    }

    fun interface RoutesCb {
        fun onRoutes(routes: List<Route>?, error: String?)
    }

    companion object {

        const val LANE_STRAIGHT = 1
        const val LANE_SLIGHT_LEFT = 2
        const val LANE_LEFT = 4
        const val LANE_SHARP_LEFT = 8
        const val LANE_SLIGHT_RIGHT = 16
        const val LANE_RIGHT = 32
        const val LANE_SHARP_RIGHT = 64
        const val LANE_UTURN = 128
        const val LANE_VALID = 256

        @JvmField @Volatile var active: Route? = null
        @JvmField @Volatile var altRoutes: List<Route>? = null
        @JvmField @Volatile var curPtIdx = 0
        @JvmField @Volatile var curStepIdx = 0
        @JvmField @Volatile var distToStepM = 0.0
        @JvmField @Volatile var remDistM = 0.0
        @JvmField @Volatile var remDurS = 0.0
        @JvmField @Volatile var trafficDelayS = 0
        @JvmField @Volatile var rerouting = false
        @JvmField @Volatile var offlineOffRoute = false
        @JvmField @Volatile var offRouteM = 0.0
        @JvmField @Volatile var curSpeedLimitKmh = 0
        @JvmField @Volatile var speedingAlert = false
        @JvmField @Volatile var nearbyCamera: Camera? = null
        @JvmField @Volatile var nearbyCameraDistM = 0.0
        @JvmField var savedHeadingUp = false

        @Volatile private var routeGen = 0
        private var offRouteCount = 0
        private var lastRerouteAt = 0L
        private var spokenMask: IntArray? = null
        private var smoothSpeedMs = 0.0
        private var smoothSpeedSamples = 0
        private var lastSpeedAt = 0L
        private var lastSpeedChimeAt = 0L
        private var lastCamChimeAt = 0L
        private var lastCamIdx = -1
        @Volatile private var osrmNoMaxspeed = false
        @Volatile private var osrmNoExclude = false
        private val UI = Handler(Looper.getMainLooper())

        private var tts: TextToSpeech? = null
        private var ttsReady = false
        private var ttsLang: String? = null
        private var duckAm: AudioManager? = null
        private var hasAudioFocus = false
        private var speakSeq = 0
        @Volatile private var curUttId: String? = null
        private val FOCUS_LS = object : AudioManager.OnAudioFocusChangeListener {
            override fun onAudioFocusChange(focusChange: Int) {
                if (focusChange == AudioManager.AUDIOFOCUS_LOSS || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                    hasAudioFocus = false
                }
            }
        }
        private val ABANDON_FOCUS = Runnable { abandonNavFocus() }

        // ───────────────────────── conectividad y búsqueda de destinos ─────────────────────────

        @JvmStatic
        @Suppress("DEPRECATION")
        fun hasNetwork(c: Context?): Boolean {
            if (c == null) return true
            try {
                val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager ?: return true
                val ni = cm.activeNetworkInfo
                return ni != null && ni.isConnected
            } catch (e: Throwable) {
                return true
            }
        }

        @JvmStatic
        fun search(query: String?, biasLat: Double, biasLon: Double, cb: SearchCb) {
            search(null, query, biasLat, biasLon, false, cb)
        }

        @JvmStatic
        fun search(c: Context?, query: String?, biasLat: Double, biasLon: Double, mph: Boolean, cb: SearchCb) {
            val q = query?.trim() ?: ""
            if (q.isEmpty()) {
                cb.onResult(ArrayList<Place>(), null)
                return
            }
            val direct = parseCoords(q)
            if (direct != null) {
                val one = ArrayList<Place>()
                one.add(direct)
                cb.onResult(one, null)
                return
            }
            val app = c?.applicationContext
            Thread {
                if (app != null) Net.init(app)
                var out: List<Place>? = null
                var err: String? = null
                val tryOfflineFirst = !hasNetwork(app) || LiveMapView.isOffline()
                if (tryOfflineFirst) {
                    out = searchOfflineMap(q, null, biasLat, biasLon, mph, 10)
                }
                if (out == null || out.isEmpty()) {
                    try {
                        out = searchPhoton(app, q, biasLat, biasLon)
                    } catch (e: Throwable) {
                        err = shortErr(e)
                    }
                    if (out == null || out.isEmpty()) {
                        try {
                            val nom = searchNominatim(app, q)
                            if (nom != null && nom.isNotEmpty()) {
                                out = nom
                                err = null
                            } else if (out == null) out = nom
                        } catch (e: Throwable) {
                            if (err == null) err = shortErr(e)
                        }
                    }
                }
                if ((out == null || out.isEmpty()) && !tryOfflineFirst) {
                    val off = searchOfflineMap(q, null, biasLat, biasLon, mph, 10)
                    if (off != null && off.isNotEmpty()) {
                        out = off
                        err = null
                    }
                }
                val fout = out
                val ferr = if (fout == null) err else null
                UI.post { cb.onResult(fout, ferr) }
            }.start()
        }

        @JvmStatic
        fun searchCategory(cat: String?, biasLat: Double, biasLon: Double, mph: Boolean, cb: SearchCb) {
            Thread {
                val out = searchOfflineMap(null, cat, biasLat, biasLon, mph, 12)
                UI.post { cb.onResult(out, null) }
            }.start()
        }

        private fun searchOfflineMap(q: String?, cat: String?, lat: Double, lon: Double, mph: Boolean, limit: Int): List<Place>? {
            val fm = LiveMapView.fileMap ?: return null
            val hits = fm.searchOffline(q, cat, lat, lon, limit)
            if (hits == null || hits.isEmpty()) return ArrayList<Place>()
            val out = ArrayList<Place>(hits.size)
            for (h in hits) {
                val p = Place()
                p.name = h.name
                p.lat = h.lat
                p.lon = h.lon
                p.offline = true
                val kind = translateTag(h.tag)
                val d = if (lat.isNaN() || lon.isNaN()) "" else fmtStepDist(h.distM, mph)
                p.sub = kind + (if (d.isNotEmpty()) " · " + d else "") + " · " + I18n.t("Mapa local")
                out.add(p)
            }
            return out
        }

        private fun translateTag(tag: String?): String {
            if (tag == "city") return I18n.t("Ciudad")
            if (tag == "town" || tag == "village" || tag == "hamlet") return I18n.t("Pueblo")
            if (tag == "suburb" || tag == "neighbourhood" || tag == "quarter") return I18n.t("Barrio")
            if (tag == "street") return I18n.t("Calle")
            if (tag == "fuel") return I18n.t("Estación de servicio")
            if (tag == "hospital") return I18n.t("Hospital")
            if (tag == "clinic" || tag == "doctors") return I18n.t("Clínica")
            if (tag == "pharmacy") return I18n.t("Farmacia")
            if (tag == "parking") return I18n.t("Parqueadero")
            if (tag == "restaurant" || tag == "fast_food") return I18n.t("Restaurante")
            if (tag == "cafe") return I18n.t("Cafetería")
            if (tag == "supermarket" || tag == "convenience") return I18n.t("Supermercado")
            if (tag == "hotel") return I18n.t("Hotel")
            if (tag == "aerodrome" || tag == "airport") return I18n.t("Aeropuerto")
            if (tag == "station") return I18n.t("Estación")
            return I18n.t("Lugar")
        }

        private fun parseCoords(q: String): Place? {
            val s = q.replace(';', ',')
            val parts = if (s.contains(",")) s.split(",") else s.split(Regex("\\s+"))
            if (parts.size != 2) return null
            try {
                val la = java.lang.Double.parseDouble(parts[0].trim())
                val lo = java.lang.Double.parseDouble(parts[1].trim())
                if (la < -90 || la > 90 || lo < -180 || lo > 180) return null
                val p = Place()
                p.lat = la
                p.lon = lo
                p.name = String.format(Locale.US, "%.5f, %.5f", la, lo)
                p.sub = I18n.t("Coordenadas")
                return p
            } catch (e: Throwable) {
                return null
            }
        }

        /** Punto tocado en el mapa como destino: con sus coordenadas de nombre hasta saber la dirección (reverse). */
        @JvmStatic
        fun pointPlace(lat: Double, lon: Double): Place {
            val p = Place()
            p.lat = lat
            p.lon = lon
            p.name = String.format(Locale.US, "%.5f, %.5f", lat, lon)
            p.sub = I18n.t("Coordenadas")
            return p
        }

        /**
         * Dirección del punto (lat, lon) con Photon, lo más cercano a 200 m; sin internet o sin nada cerca, la lista
         * vuelve vacía (el punto se queda con sus coordenadas). El nombre se usa, las coordenadas siguen siendo las tocadas.
         */
        @JvmStatic
        fun reverse(c: Context, lat: Double, lon: Double, cb: SearchCb) {
            val app = c.applicationContext
            Thread {
                Net.init(app)
                var out: List<Place> = ArrayList()
                if (hasNetwork(app) && !LiveMapView.isOffline()) {
                    try {
                        val url = String.format(Locale.US, "https://photon.komoot.io/reverse?lat=%.6f&lon=%.6f&limit=1&radius=0.2", lat, lon) + photonLang()
                        out = photonPlaces(String(navGet(app, url, 8000), Charsets.UTF_8))
                    } catch (e: Throwable) {
                        android.util.Log.w("StradaNav", "dirección del punto: " + shortErr(e))
                    }
                }
                val fout = out
                UI.post { cb.onResult(fout, null) }
            }.start()
        }

        /** Idioma de los nombres de Photon (solo tiene estos; los demás reciben el nombre local). */
        private fun photonLang(): String {
            if (I18n.lang == "en" || I18n.lang == "de" || I18n.lang == "fr" || I18n.lang == "it") {
                return "&lang=" + I18n.lang
            }
            return ""
        }

        private fun searchPhoton(c: Context?, q: String, biasLat: Double, biasLon: Double): List<Place> {
            val url = StringBuilder("https://photon.komoot.io/api/?limit=6&q=")
            url.append(URLEncoder.encode(q, "UTF-8"))
            url.append(photonLang())
            if (!biasLat.isNaN() && !biasLon.isNaN()) {
                url.append(String.format(Locale.US, "&lat=%.4f&lon=%.4f", biasLat, biasLon))
            }
            return photonPlaces(String(navGet(c, url.toString(), 10000), Charsets.UTF_8))
        }

        /** Lugares de una respuesta de Photon (búsqueda o dirección de un punto). */
        private fun photonPlaces(raw: String): List<Place> {
            val root = JSONObject(raw)
            val feats = root.optJSONArray("features")
            val out = ArrayList<Place>()
            if (feats == null) return out
            for (i in 0 until feats.length()) {
                val f = feats.optJSONObject(i) ?: continue
                val geom = f.optJSONObject("geometry")
                val coords = geom?.optJSONArray("coordinates")
                if (coords == null || coords.length() < 2) continue
                val lon = coords.optDouble(0, Double.NaN)
                val lat = coords.optDouble(1, Double.NaN)
                if (lat.isNaN() || lon.isNaN()) continue
                val pr = f.optJSONObject("properties")
                var name = pr?.optString("name", "")?.trim() ?: ""
                var street = pr?.optString("street", "")?.trim() ?: ""
                val num = pr?.optString("housenumber", "")?.trim() ?: ""
                if (name.isEmpty() && street.isNotEmpty()) {
                    name = if (num.isNotEmpty()) "$street $num" else street
                    street = ""
                }
                if (name.isEmpty()) name = String.format(Locale.US, "%.5f, %.5f", lat, lon)
                val sub = StringBuilder()
                if (street.isNotEmpty() && street != name) sub.append(if (num.isNotEmpty()) "$street $num" else street)
                appendPart(sub, if (pr != null) firstNonEmpty(pr.optString("city", ""), pr.optString("town", ""), pr.optString("village", ""), pr.optString("county", "")) else "")
                appendPart(sub, pr?.optString("state", "") ?: "")
                appendPart(sub, pr?.optString("country", "") ?: "")
                val p = Place()
                p.name = name
                p.sub = sub.toString()
                p.lat = lat
                p.lon = lon
                if (!dupPlace(out, p)) out.add(p)
            }
            return out
        }

        private fun searchNominatim(c: Context?, q: String): List<Place> {
            val url = "https://nominatim.openstreetmap.org/search?format=json&limit=6&addressdetails=1&q=" +
                URLEncoder.encode(q, "UTF-8") + "&accept-language=" + URLEncoder.encode(I18n.lang, "UTF-8")
            val raw = String(navGet(c, url, 10000), Charsets.UTF_8)
            val arr = JSONArray(raw)
            val out = ArrayList<Place>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val lat = java.lang.Double.parseDouble(o.getString("lat"))
                val lon = java.lang.Double.parseDouble(o.getString("lon"))
                val disp = o.optString("display_name", "")
                var name = o.optString("name", "").trim()
                var sub = ""
                val comma = disp.indexOf(',')
                if (name.isEmpty()) {
                    name = if (comma > 0) disp.substring(0, comma).trim() else disp
                    sub = if (comma > 0) disp.substring(comma + 1).trim() else ""
                } else {
                    sub = if (disp.startsWith(name) && comma > 0) disp.substring(comma + 1).trim() else disp
                }
                if (name.isEmpty()) name = String.format(Locale.US, "%.5f, %.5f", lat, lon)
                val p = Place()
                p.name = name
                p.sub = sub
                p.lat = lat
                p.lon = lon
                if (!dupPlace(out, p)) out.add(p)
            }
            return out
        }

        private fun firstNonEmpty(vararg vals: String?): String {
            for (v in vals) if (v != null && v.trim().isNotEmpty()) return v.trim()
            return ""
        }

        private fun appendPart(sb: StringBuilder, part: String?) {
            if (part == null) return
            val p = part.trim()
            if (p.isEmpty()) return
            if (sb.length > 0) sb.append(", ")
            sb.append(p)
        }

        private fun dupPlace(list: List<Place>, p: Place): Boolean {
            for (e in list) {
                if ((e.name ?: "").equals(p.name ?: "", ignoreCase = true) && Math.abs(e.lat - p.lat) < 0.0008 && Math.abs(e.lon - p.lon) < 0.0008) return true
            }
            return false
        }

        // ───────────────────────── destinos recientes, casa/trabajo y favoritos ─────────────────────────

        @JvmStatic
        fun recents(c: Context?): MutableList<Place> {
            return readPlaces(c, "nav_recents")
        }

        @JvmStatic
        fun saveRecent(c: Context?, p: Place?) {
            addPlaceToList(c, "nav_recents", p, 8)
        }

        @JvmStatic
        fun savedPlace(c: Context?, key: String?): Place? {
            if (c == null || key == null) return null
            try {
                val raw = c.getSharedPreferences("launcher", 0).getString(key, "") ?: ""
                if (raw.isEmpty()) return null
                return placeFromJson(JSONObject(raw))
            } catch (e: Throwable) {
                return null
            }
        }

        @JvmStatic
        fun setSavedPlace(c: Context?, key: String?, p: Place?) {
            if (c == null || key == null) return
            val ed = c.getSharedPreferences("launcher", 0).edit()
            if (p == null || p.name.isNullOrEmpty()) {
                ed.remove(key).apply()
                return
            }
            try {
                ed.putString(key, placeToJson(p).toString()).apply()
            } catch (ignored: Throwable) {
            }
        }

        @JvmStatic
        fun favorites(c: Context?): MutableList<Place> {
            return readPlaces(c, "nav_favs")
        }

        @JvmStatic
        fun isFavorite(c: Context?, p: Place?): Boolean {
            if (c == null || p == null) return false
            for (e in favorites(c)) {
                if (samePlace(e, p)) return true
            }
            return false
        }

        @JvmStatic
        fun toggleFavorite(c: Context?, p: Place?): Boolean {
            if (c == null || p == null || p.name.isNullOrEmpty()) return false
            val list = favorites(c)
            for (i in list.indices.reversed()) {
                if (samePlace(list[i], p)) {
                    list.removeAt(i)
                    writePlaces(c, "nav_favs", list)
                    return false
                }
            }
            list.add(0, p)
            while (list.size > 16) list.removeAt(list.size - 1)
            writePlaces(c, "nav_favs", list)
            return true
        }

        private fun readPlaces(c: Context?, key: String): MutableList<Place> {
            val out = ArrayList<Place>()
            if (c == null) return out
            try {
                val sp = c.getSharedPreferences("launcher", 0)
                val a = JSONArray(sp.getString(key, "[]"))
                for (i in 0 until a.length()) {
                    val p = placeFromJson(a.optJSONObject(i))
                    if (p != null) out.add(p)
                }
            } catch (ignored: Throwable) {
            }
            return out
        }

        private fun addPlaceToList(c: Context?, key: String, p: Place?, max: Int) {
            if (c == null || p == null || p.name.isNullOrEmpty()) return
            val list = readPlaces(c, key)
            for (i in list.indices.reversed()) {
                if (samePlace(list[i], p)) list.removeAt(i)
            }
            list.add(0, p)
            while (list.size > max) list.removeAt(list.size - 1)
            writePlaces(c, key, list)
        }

        private fun writePlaces(c: Context, key: String, list: List<Place>) {
            val a = JSONArray()
            try {
                for (e in list) a.put(placeToJson(e))
                c.getSharedPreferences("launcher", 0).edit().putString(key, a.toString()).apply()
            } catch (ignored: Throwable) {
            }
        }

        private fun placeFromJson(o: JSONObject?): Place? {
            if (o == null) return null
            val p = Place()
            p.name = o.optString("n", "")
            p.sub = o.optString("s", "")
            p.lat = o.optDouble("la", Double.NaN)
            p.lon = o.optDouble("lo", Double.NaN)
            return if (!p.name.isNullOrEmpty() && !p.lat.isNaN() && !p.lon.isNaN()) p else null
        }

        private fun placeToJson(e: Place): JSONObject {
            return JSONObject().put("n", e.name).put("s", e.sub ?: "").put("la", e.lat).put("lo", e.lon)
        }

        private fun samePlace(a: Place, b: Place): Boolean {
            return (a.name ?: "").equals(b.name ?: "", ignoreCase = true) || (Math.abs(a.lat - b.lat) < 0.0005 && Math.abs(a.lon - b.lon) < 0.0005)
        }

        // ───────────────────────── carro estacionado ─────────────────────────

        // ───────────────────────── cálculo y activación de ruta ─────────────────────────

        @JvmStatic
        fun startRoute(c: Context, fromLat: Double, fromLon: Double, dest: Place, cb: RouteCb?) {
            val stops = ArrayList<Place>(1)
            stops.add(dest)
            startRoute(c, fromLat, fromLon, stops, cb)
        }

        @JvmStatic
        fun startRoute(c: Context, fromLat: Double, fromLon: Double, stops: List<Place>, cb: RouteCb?) {
            val gen = ++routeGen
            fetchRoutes(c, fromLat, fromLon, stops, false, RoutesCb { routes, error ->
                if (gen != routeGen) return@RoutesCb
                val r = if (routes != null && routes.isNotEmpty()) routes[0] else null
                if (r != null) {
                    activate(c, r)
                    if (r.steps.isNotEmpty()) speakStep(c, r.steps[0], -1, false)
                }
                cb?.onRoute(r, error)
            })
        }

        @JvmStatic
        fun activate(r: Route?) {
            activate(null, r)
        }

        @JvmStatic
        fun activate(c: Context?, r: Route?) {
            active = r
            altRoutes = null
            curPtIdx = 0
            curStepIdx = if (r != null && r.steps.size > 1) 1 else 0
            remDistM = r?.totalDistM ?: 0.0
            remDurS = r?.totalDurS ?: 0.0
            trafficDelayS = r?.trafficDelayS ?: 0
            distToStepM = if (r != null && r.steps.isNotEmpty()) r.steps[0].distM else 0.0
            val spi = r?.stepPtIdx
            val cum = r?.cumDistM
            if (r != null && r.steps.size > 1 && spi != null && cum != null && spi[1] < cum.size) {
                distToStepM = cum[spi[1]]
            }
            offRouteCount = 0
            offRouteM = 0.0
            offlineOffRoute = false
            rerouting = false
            smoothSpeedMs = 0.0
            smoothSpeedSamples = 0
            lastSpeedAt = 0
            val seg = r?.segMaxSpeedKmh
            curSpeedLimitKmh = if (seg != null && seg.isNotEmpty()) seg[0].toInt() else 0
            speedingAlert = false
            nearbyCamera = null
            nearbyCameraDistM = 0.0
            lastCamIdx = -1
            spokenMask = if (r != null) IntArray(r.steps.size) else null
            if (c != null && r != null) {
                val app = c.applicationContext
                Thread {
                    saveActiveFile(app, r)
                    if (r.source != "cache") cacheDestRoute(app, r)
                }.start()
            }
        }

        @JvmStatic
        fun announceStart(c: Context?, r: Route?) {
            if (c != null && r != null && r.steps.isNotEmpty()) speakStep(c, r.steps[0], -1, false)
        }

        @JvmStatic
        fun stop() {
            stop(null)
        }

        @JvmStatic
        fun stop(c: Context?) {
            routeGen++
            active = null
            altRoutes = null
            curPtIdx = 0
            curStepIdx = 0
            distToStepM = 0.0
            remDistM = 0.0
            remDurS = 0.0
            trafficDelayS = 0
            rerouting = false
            offlineOffRoute = false
            offRouteM = 0.0
            offRouteCount = 0
            smoothSpeedMs = 0.0
            smoothSpeedSamples = 0
            lastSpeedAt = 0
            curSpeedLimitKmh = 0
            speedingAlert = false
            nearbyCamera = null
            nearbyCameraDistM = 0.0
            lastCamIdx = -1
            spokenMask = null
            abandonNavFocus()
            if (c != null) {
                try {
                    File(c.filesDir, "nav_active.json").delete()
                } catch (ignored: Throwable) {
                }
            }
        }

        @JvmStatic
        fun restore(c: Context?): Boolean {
            if (c == null || active != null) return active != null
            try {
                val f = File(c.filesDir, "nav_active.json")
                if (!f.isFile || f.length() == 0L) return false
                val root = JSONObject(readUtf8(f))
                val savedAt = root.optLong("savedAt", 0)
                if (savedAt <= 0 || Math.abs(System.currentTimeMillis() - savedAt) > 6L * 3600 * 1000) {
                    f.delete()
                    return false
                }
                val r = routeFromJson(root)
                if (r == null) {
                    f.delete()
                    return false
                }
                active = r
                val pts = r.pts ?: DoubleArray(0)
                val cum = r.cumDistM ?: DoubleArray(0)
                val nPts = pts.size / 2
                curPtIdx = Math.max(0, Math.min(nPts - 1, root.optInt("ptIdx", 0)))
                curStepIdx = Math.max(0, Math.min(r.steps.size - 1, root.optInt("stepIdx", if (r.steps.size > 1) 1 else 0)))
                val along = if (curPtIdx < cum.size) cum[curPtIdx] else 0.0
                val totalM = cum[nPts - 1]
                remDistM = Math.max(0.0, totalM - along)
                remDurS = if (totalM > 1) r.totalDurS * (remDistM / totalM) else 0.0
                trafficDelayS = if (totalM > 1 && r.trafficDelayS > 0) Math.round(r.trafficDelayS * (remDistM / totalM)).toInt() else 0
                val spiArr = r.stepPtIdx
                val spi = if (spiArr != null && curStepIdx < spiArr.size) spiArr[curStepIdx] else nPts - 1
                distToStepM = Math.max(0.0, cum[spi] - along)
                val seg = r.segMaxSpeedKmh
                curSpeedLimitKmh = if (seg != null && curPtIdx < seg.size) seg[curPtIdx].toInt() else 0
                spokenMask = IntArray(r.steps.size)
                offRouteCount = 0
                offlineOffRoute = false
                offRouteM = 0.0
                rerouting = false
                smoothSpeedMs = 0.0
                smoothSpeedSamples = 0
                lastSpeedAt = 0
                speedingAlert = false
                nearbyCamera = null
                nearbyCameraDistM = 0.0
                lastCamIdx = -1
                return true
            } catch (e: Throwable) {
                return false
            }
        }

        @JvmStatic
        fun fetchRoute(lat1: Double, lon1: Double, lat2: Double, lon2: Double, destName: String?, cb: RouteCb) {
            fetchRoute(null, lat1, lon1, lat2, lon2, destName, cb)
        }

        @JvmStatic
        fun fetchRoute(c: Context?, lat1: Double, lon1: Double, lat2: Double, lon2: Double, destName: String?, cb: RouteCb) {
            val d = Place()
            d.lat = lat2
            d.lon = lon2
            d.name = destName
            val stops = ArrayList<Place>(1)
            stops.add(d)
            fetchRoutes(c, lat1, lon1, stops, false, RoutesCb { routes, error ->
                val first = if (routes != null && routes.isNotEmpty()) routes[0] else null
                cb.onRoute(first, error)
            })
        }

        @JvmStatic
        fun fetchRoutes(c: Context?, lat1: Double, lon1: Double, stops: List<Place>?, wantAlternatives: Boolean, cb: RoutesCb) {
            val app = c?.applicationContext
            if (stops == null || stops.isEmpty()) {
                UI.post { cb.onRoutes(null, I18n.t("No se encontró ruta")) }
                return
            }
            val stopsCopy = ArrayList(stops)
            val dest = stopsCopy[stopsCopy.size - 1]
            Thread {
                if (app != null) Net.init(app)
                val sp = app?.getSharedPreferences("launcher", 0)
                val avoidTolls = sp?.getBoolean("nav_avoid_tolls", false) ?: false
                val avoidHighways = sp?.getBoolean("nav_avoid_motorways", false) ?: false
                val useTraffic = sp?.getBoolean("map_traffic", false) ?: false
                val checkIncidents = sp?.getBoolean("nav_incidents", false) ?: false
                val checkCameras = sp?.getBoolean("nav_speed_cams", false) ?: false
                val ttKey = sp?.getString("tomtom_key", "")?.trim() ?: ""
                val customOsrm = if (sp != null) normalizeOsrmBase(sp.getString("nav_route_url", "")) else null

                var routes: MutableList<Route>? = null
                var err: String? = null
                val offlineMode = !hasNetwork(app) || LiveMapView.isOffline()

                if (offlineMode) {
                    routes = routeFromOfflineList(lat1, lon1, stopsCopy, avoidTolls, avoidHighways)
                    if ((routes == null || routes.isEmpty()) && app != null && stopsCopy.size == 1) {
                        val cached = loadCachedRoute(app, lat1, lon1, dest.lat, dest.lon)
                        if (cached != null) {
                            val one = ArrayList<Route>(1)
                            one.add(cached)
                            routes = one
                        }
                    }
                }
                if ((routes == null || routes.isEmpty()) && hasNetwork(app)) {
                    val errOut = arrayOfNulls<String>(1)
                    if (useTraffic && ttKey.isNotEmpty() && customOsrm == null) {
                        routes = fetchTomTomList(app, ttKey, lat1, lon1, stopsCopy, wantAlternatives, avoidTolls, avoidHighways, errOut)
                    }
                    if (routes == null || routes.isEmpty()) {
                        routes = fetchOsrmList(app, customOsrm, lat1, lon1, stopsCopy, wantAlternatives, avoidTolls, avoidHighways, errOut)
                    }
                    if (routes == null || routes.isEmpty()) err = errOut[0]
                }
                if ((routes == null || routes.isEmpty()) && !offlineMode) {
                    routes = routeFromOfflineList(lat1, lon1, stopsCopy, avoidTolls, avoidHighways)
                    if ((routes == null || routes.isEmpty()) && app != null && stopsCopy.size == 1) {
                        val cached = loadCachedRoute(app, lat1, lon1, dest.lat, dest.lon)
                        if (cached != null) {
                            val one = ArrayList<Route>(1)
                            one.add(cached)
                            routes = one
                        }
                    }
                }
                if (routes != null && routes.isNotEmpty()) {
                    for (rt in routes) {
                        rt.waypoints.clear()
                        for (i in 0 until stopsCopy.size - 1) rt.waypoints.add(stopsCopy[i])
                    }
                    if (ttKey.isNotEmpty() && checkIncidents && hasNetwork(app)) {
                        checkRouteIncidents(app, ttKey, routes)
                    }
                    if (checkCameras) {
                        scanRouteCameras(routes)
                    }
                }
                val fr = if (routes != null && routes.isNotEmpty()) routes else null
                var fallbackErr = err ?: I18n.t("No se encontró ruta")
                if (fr == null && offlineMode && LiveMapView.fileMap == null) {
                    fallbackErr = I18n.t("Para rutas largas o sin mapa local hace falta internet")
                }
                val fe = if (fr == null) fallbackErr else null
                UI.post { cb.onRoutes(fr, fe) }
            }.start()
        }

        /** Normaliza una URL base de servidor de rutas OSRM (vacía = servidores públicos por defecto). */
        @JvmStatic
        fun normalizeOsrmBase(raw: String?): String? {
            if (raw == null) return null
            var u = raw.trim()
            if (u.isEmpty()) return null
            if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://" + u
            if (u.indexOf("/route/v1/") >= 0) return if (u.endsWith("/")) u else u + "/"
            while (u.endsWith("/")) u = u.substring(0, u.length - 1)
            return u + "/route/v1/driving/"
        }

        private fun fetchTomTomList(c: Context?, key: String, lat1: Double, lon1: Double, stops: List<Place>,
                                    wantAlternatives: Boolean, avoidTolls: Boolean, avoidHighways: Boolean, errOut: Array<String?>?): MutableList<Route>? {
            try {
                val coords = StringBuilder()
                coords.append(String.format(Locale.US, "%.6f,%.6f", lat1, lon1))
                for (st in stops) coords.append(String.format(Locale.US, ":%.6f,%.6f", st.lat, st.lon))
                val base = StringBuilder()
                base.append("https://api.tomtom.com/routing/1/calculateRoute/").append(coords)
                    .append("/json?key=").append(URLEncoder.encode(key, "UTF-8"))
                    .append("&traffic=true&instructionsType=text&language=").append(URLEncoder.encode(tomtomLang(), "UTF-8"))
                    .append("&routeType=fastest&sectionType=speedLimit")
                if (avoidTolls) base.append("&avoid=tollRoads")
                if (avoidHighways) base.append("&avoid=motorways")
                var url = base.toString()
                if (wantAlternatives && stops.size == 1) url += "&maxAlternatives=2"
                val raw = try {
                    String(navGet(c, url, 12000), Charsets.UTF_8)
                } catch (firstErr: Throwable) {
                    if (wantAlternatives && stops.size == 1) {
                        String(navGet(c, base.toString(), 12000), Charsets.UTF_8)
                    } else {
                        throw firstErr
                    }
                }
                return parseTomTomList(raw, stops)
            } catch (e: Throwable) {
                errOut?.set(0, shortErr(e))
                return null
            }
        }

        private fun tomtomLang(): String {
            val lang = I18n.lang ?: "es"
            val country = I18n.loc?.country ?: ""
            if (lang == "es") return if ("ES".equals(country, ignoreCase = true)) "es-ES" else "es-419"
            if (lang == "en") return if ("GB".equals(country, ignoreCase = true)) "en-GB" else "en-US"
            if (lang == "pt") return if ("PT".equals(country, ignoreCase = true)) "pt-PT" else "pt-BR"
            if (lang == "fr") return "fr-FR"
            if (lang == "de") return "de-DE"
            if (lang == "it") return "it-IT"
            if (lang == "hu") return "hu-HU"
            if (lang == "pl") return "pl-PL"
            if (lang == "ru") return "ru-RU"
            return "en-US"
        }

        private fun fetchOsrmList(c: Context?, customOsrm: String?, lat1: Double, lon1: Double, stops: List<Place>,
                                  wantAlternatives: Boolean, avoidTolls: Boolean, avoidHighways: Boolean, errOut: Array<String?>?): MutableList<Route>? {
            val coords = StringBuilder()
            coords.append(String.format(Locale.US, "%.6f,%.6f", lon1, lat1))
            for (st in stops) coords.append(String.format(Locale.US, ";%.6f,%.6f", st.lon, st.lat))
            var tryMaxspeed = !osrmNoMaxspeed
            var tryExclude = (avoidTolls || avoidHighways) && !osrmNoExclude

            for (attempt in 0 until 3) {
                val tail = StringBuilder(coords)
                tail.append("?overview=full&geometries=polyline&steps=true")
                if (wantAlternatives && stops.size == 1) tail.append("&alternatives=true")
                if (tryMaxspeed) tail.append("&annotations=maxspeed")
                if (tryExclude) {
                    tail.append("&exclude=")
                    if (avoidTolls && avoidHighways) tail.append("toll,motorway")
                    else if (avoidTolls) tail.append("toll")
                    else tail.append("motorway")
                }
                val tailStr = tail.toString()
                val sslOut = booleanArrayOf(false)
                val http400Out = booleanArrayOf(false)
                var res: MutableList<Route>?
                if (customOsrm != null) {
                    res = fetchOsrm(c, arrayOf(customOsrm), tailStr, stops, errOut, sslOut, http400Out)
                } else {
                    res = fetchOsrm(c, arrayOf(
                        "https://router.project-osrm.org/route/v1/driving/",
                        "https://routing.openstreetmap.de/routed-car/route/v1/driving/"
                    ), tailStr, stops, errOut, sslOut, http400Out)
                    if ((res == null || res.isEmpty()) && sslOut[0] && !Canal.PLAY) {   // Play (Android 6+): nunca sin cifrar
                        res = fetchOsrm(c, arrayOf(
                            "http://router.project-osrm.org/route/v1/driving/",
                            "http://routing.openstreetmap.de/routed-car/route/v1/driving/"
                        ), tailStr, stops, errOut, null, http400Out)
                    }
                }
                if (res != null && res.isNotEmpty()) return res
                if (!http400Out[0]) break
                if (tryMaxspeed) {
                    osrmNoMaxspeed = true
                    tryMaxspeed = false
                } else if (tryExclude) {
                    osrmNoExclude = true
                    tryExclude = false
                } else break
            }
            return null
        }

        private fun fetchOsrm(c: Context?, hosts: Array<String>, tail: String, stops: List<Place>,
                              errOut: Array<String?>?, sslOut: BooleanArray?, http400Out: BooleanArray?): MutableList<Route>? {
            for (host in hosts) {
                try {
                    val raw = String(navGet(c, host + tail, 12000), Charsets.UTF_8)
                    val rs = parseOsrmList(raw, stops)
                    if (rs != null && rs.isNotEmpty()) return rs
                } catch (e: Throwable) {
                    android.util.Log.w("StradaNav", "ruta " + host + " → " + e + (if (e.cause != null) " ← " + e.cause else ""))
                    if (sslOut != null && isSsl(e)) sslOut[0] = true
                    val em = e.message.toString()
                    if (http400Out != null && (em.indexOf("400") >= 0 || em.indexOf("InvalidValue") >= 0)) http400Out[0] = true
                    if (errOut != null) errOut[0] = shortErr(e)
                }
            }
            return null
        }

        private fun isSsl(e0: Throwable?): Boolean {
            var e = e0
            var i = 0
            while (i < 5 && e != null) {
                if (e is SSLException) return true
                e = e.cause
                i++
            }
            return false
        }

        @Volatile private var navTlsFactory: SSLSocketFactory? = null
        @Volatile private var navTlsInitDone = false

        /** Descarga HTTPS/HTTP solo para rutas y búsqueda de navegación; TLS ampliado es opcional (apagado por defecto). */
        @JvmStatic
        @Throws(Exception::class)
        fun navGet(c: Context?, url: String?, timeoutMs: Int): ByteArray {
            if (c != null && url != null && url.startsWith("https://") &&
                c.getSharedPreferences("launcher", 0).getBoolean("nav_tls_compat", false)
            ) {
                val sf = navSocketFactory(c)
                if (sf != null) {
                    try {
                        return httpGetWithFactory(url, timeoutMs, sf)
                    } catch (ignored: SSLException) {
                        // continúa con el comportamiento estándar de Net.get()
                    }
                }
            }
            return Net.get(url!!, timeoutMs)
        }

        @Synchronized
        private fun navSocketFactory(c: Context): SSLSocketFactory? {
            if (navTlsInitDone) return navTlsFactory
            navTlsInitDone = true
            try {
                val sysTmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
                sysTmf.init(null as KeyStore?)
                var sysTmp: X509TrustManager? = null
                for (t in sysTmf.trustManagers) {
                    if (t is X509TrustManager) {
                        sysTmp = t
                        break
                    }
                }
                if (sysTmp == null) return null
                val system = sysTmp

                val ks = KeyStore.getInstance(KeyStore.getDefaultType())
                ks.load(null, null)
                val ins = c.assets.open("roots.pem")
                val raw = ByteArrayOutputStream()
                val rb = ByteArray(16384)
                while (true) {
                    val rn = ins.read(rb)
                    if (rn <= 0) break
                    raw.write(rb, 0, rn)
                }
                ins.close()
                val pem = String(raw.toByteArray(), Charsets.US_ASCII)
                val cf = CertificateFactory.getInstance("X.509")
                var i = 0
                var at = 0
                while (true) {
                    val s0 = pem.indexOf("-----BEGIN CERTIFICATE-----", at)
                    if (s0 < 0) break
                    val e0 = pem.indexOf("-----END CERTIFICATE-----", s0)
                    if (e0 < 0) break
                    at = e0 + 25
                    try {
                        val cert: Certificate = cf.generateCertificate(java.io.ByteArrayInputStream(pem.substring(s0, at).toByteArray(Charsets.US_ASCII)))
                        ks.setCertificateEntry("root" + (i++), cert)
                    } catch (ignored: Throwable) {
                    }
                }
                val bunTmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
                bunTmf.init(ks)
                var bunTmp: X509TrustManager? = null
                for (t in bunTmf.trustManagers) {
                    if (t is X509TrustManager) {
                        bunTmp = t
                        break
                    }
                }
                if (bunTmp == null) return null
                val bundled = bunTmp
                val both = object : X509TrustManager {
                    @Throws(java.security.cert.CertificateException::class)
                    override fun checkClientTrusted(chain: Array<X509Certificate>, auth: String) {
                        system.checkClientTrusted(chain, auth)
                    }

                    @Throws(java.security.cert.CertificateException::class)
                    override fun checkServerTrusted(chain: Array<X509Certificate>, auth: String) {
                        try {
                            system.checkServerTrusted(chain, auth)
                        } catch (e: java.security.cert.CertificateException) {
                            bundled.checkServerTrusted(chain, auth)
                        }
                    }

                    override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers
                }
                val ctx = SSLContext.getInstance("TLS")
                ctx.init(null, arrayOf<TrustManager>(both), null)
                navTlsFactory = if (Build.VERSION.SDK_INT >= 21) ctx.socketFactory else NavTlsFactory(ctx.socketFactory)
            } catch (ignored: Throwable) {
                navTlsFactory = null
            }
            return navTlsFactory
        }

        private fun httpGetWithFactory(url: String, timeoutMs: Int, f: SSLSocketFactory?): ByteArray {
            val conn = URL(url).openConnection() as HttpURLConnection
            if (conn is HttpsURLConnection && f != null) conn.sslSocketFactory = f
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.setRequestProperty("User-Agent", "StradaOS/2.1 (Android head unit launcher)")
            try {
                val code = conn.responseCode
                if (code != 200) throw Exception("HTTP " + code)
                val ins = conn.inputStream
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16384)
                while (true) {
                    val n = ins.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                }
                ins.close()
                return out.toByteArray()
            } finally {
                conn.disconnect()
            }
        }

        /** Fábrica TLS opcional para navegación (solo si el usuario activa Compatibilidad TLS en rutas). */
        private class NavTlsFactory(private val d: SSLSocketFactory) : SSLSocketFactory() {
            private fun on(s: Socket): Socket = on(s, null)
            private fun on(s: Socket, host: String?): Socket {
                if (s is SSLSocket) {
                    try {
                        val ok = ArrayList<String>()
                        for (c in s.supportedCipherSuites) {
                            if (c.contains("SCSV") || c.contains("_anon_") || c.contains("NULL") || c.contains("EXPORT") ||
                                c.contains("_RC4_") || c.contains("_DES_") || c.contains("_MD5")
                            ) continue
                            ok.add(c)
                        }
                        if (ok.isNotEmpty()) s.enabledCipherSuites = ok.toTypedArray()
                    } catch (ignored: Throwable) {
                    }
                    if (host != null) {
                        try {
                            s.javaClass.getMethod("setHostname", String::class.java).invoke(s, host)
                        } catch (ignored: Throwable) {
                        }
                        try {
                            s.javaClass.getMethod("setUseSessionTickets", java.lang.Boolean.TYPE).invoke(s, true)
                        } catch (ignored: Throwable) {
                        }
                    }
                    try {
                        val sup = s.supportedProtocols
                        val want = ArrayList<String>()
                        for (p in sup) if (p == "TLSv1.2" || p == "TLSv1.3" || p == "TLSv1.1") want.add(p)
                        if (want.isNotEmpty()) s.enabledProtocols = want.toTypedArray()
                    } catch (ignored: Throwable) {
                    }
                }
                return s
            }

            override fun getDefaultCipherSuites(): Array<String> = d.defaultCipherSuites
            override fun getSupportedCipherSuites(): Array<String> = d.supportedCipherSuites
            override fun createSocket(): Socket = on(d.createSocket())
            override fun createSocket(s: Socket, h: String, p: Int, a: Boolean): Socket = on(d.createSocket(s, h, p, a), h)
            override fun createSocket(h: String, p: Int): Socket = on(d.createSocket(h, p), h)
            override fun createSocket(h: String, p: Int, l: InetAddress, lp: Int): Socket = on(d.createSocket(h, p, l, lp), h)
            override fun createSocket(h: InetAddress, p: Int): Socket = on(d.createSocket(h, p))
            override fun createSocket(h: InetAddress, p: Int, l: InetAddress, lp: Int): Socket = on(d.createSocket(h, p, l, lp))
        }

        private fun routeFromOfflineList(lat1: Double, lon1: Double, stops: List<Place>,
                                         avoidTolls: Boolean, avoidHighways: Boolean): MutableList<Route>? {
            val fm = LiveMapView.fileMap ?: return null
            if (!fm.contains(lat1, lon1)) return null
            for (p in stops) if (!fm.contains(p.lat, p.lon)) return null
            val combined = OfflineMap.RawRoute()
            var curLa = lat1
            var curLo = lon1
            for (i in stops.indices) {
                val st = stops[i]
                val leg = fm.routeOffline(curLa, curLo, st.lat, st.lon, avoidTolls, avoidHighways) ?: return null
                if (leg.hops.isEmpty()) return null
                if (i == 0) {
                    combined.startLat = leg.startLat
                    combined.startLon = leg.startLon
                }
                combined.hops.addAll(leg.hops)
                combined.totalDistM += leg.totalDistM
                combined.totalDurS += leg.totalDurS
                curLa = st.lat
                curLo = st.lon
            }
            val last = stops[stops.size - 1]
            val r = fromOffline(combined, last.lat, last.lon, last.name) ?: return null
            val out = ArrayList<Route>(1)
            out.add(r)
            return out
        }

        /** Convierte una ruta A* sin conexión en pasos de navegación compatibles con HUD y voz TTS. */
        @JvmStatic
        fun fromOffline(rr: OfflineMap.RawRoute?, destLat: Double, destLon: Double, destName: String?): Route? {
            if (rr == null || rr.hops.isEmpty()) return null
            val nHops = rr.hops.size
            val nPts = nHops + 1
            val r = Route()
            val pts = DoubleArray(nPts * 2)
            val cum = DoubleArray(nPts)
            r.pts = pts
            r.cumDistM = cum
            val segSp = ShortArray(nHops)
            var hasAnySp = false
            pts[0] = rr.startLat
            pts[1] = rr.startLon
            cum[0] = 0.0
            for (i in 0 until nHops) {
                val h = rr.hops[i]
                pts[(i + 1) * 2] = h.lat
                pts[(i + 1) * 2 + 1] = h.lon
                cum[i + 1] = cum[i] + approxDist(pts[i * 2], pts[i * 2 + 1], h.lat, h.lon)
                segSp[i] = h.maxSpeedKmh
                if (h.maxSpeedKmh > 0) hasAnySp = true
            }
            if (hasAnySp) r.segMaxSpeedKmh = segSp
            r.totalDistM = cum[nPts - 1]
            r.totalDurS = Math.max(10.0, rr.totalDurS)
            r.destLat = destLat
            r.destLon = destLon
            r.destName = destName
            r.offline = true
            r.source = "map"

            val ptIndices = ArrayList<Int>()
            val firstSt = rr.hops[0].name?.trim() ?: ""
            val depart = Step()
            depart.lat = rr.startLat
            depart.lon = rr.startLon
            depart.street = firstSt
            depart.icon = 0
            depart.instruction = if (firstSt.isNotEmpty()) "Sal por $firstSt" else "Inicia el recorrido"
            r.steps.add(depart)
            ptIndices.add(0)

            var curStreet = firstSt
            var lastStepPt = 0
            var i = 0
            while (i < nHops) {
                val h = rr.hops[i]
                val vIdx = i + 1 // vértice destino de hop i
                if (h.roundabout && i > 0) {
                    var j = i
                    while (j < nHops && rr.hops[j].roundabout) j++
                    val exitSt = if (j < nHops && rr.hops[j].name != null) rr.hops[j].name!!.trim() else ""
                    val st = Step()
                    st.lat = pts[vIdx * 2]
                    st.lon = pts[vIdx * 2 + 1]
                    st.icon = 8
                    st.street = exitSt
                    st.instruction = if (exitSt.isNotEmpty()) "En la rotonda, sigue hacia $exitSt" else "En la rotonda, toma la salida"
                    r.steps.add(st)
                    ptIndices.add(vIdx)
                    curStreet = exitSt
                    lastStepPt = Math.min(nPts - 1, j + 1)
                    i = j + 1
                    continue
                }
                if (vIdx < nPts - 1) {
                    val legSince = cum[vIdx] - cum[lastStepPt]
                    val nextHop = rr.hops[i + 1]
                    val nextSt = nextHop.name?.trim() ?: ""
                    val nameChanged = nextSt.isNotEmpty() && !sameRoadName(curStreet, nextSt)
                    val br1 = windowBearing(pts, cum, vIdx, -1)
                    val br2 = windowBearing(pts, cum, vIdx, 1)
                    val turn = ((br2 - br1 + 540.0) % 360.0) - 180.0
                    val absT = Math.abs(turn)
                    val realJunction = h.deg >= 3 || nameChanged
                    val emit = (absT >= 36 && realJunction && legSince >= 25) ||
                        (nameChanged && legSince >= 180 && (absT >= 18 || h.deg >= 3))
                    if (emit) {
                        val st = Step()
                        st.lat = pts[vIdx * 2]
                        st.lon = pts[vIdx * 2 + 1]
                        st.street = if (nextSt.isNotEmpty()) nextSt else curStreet
                        st.icon = turnToIcon(turn)
                        st.instruction = offlineTurnText(st.icon, st.street)
                        r.steps.add(st)
                        ptIndices.add(vIdx)
                        if (nextSt.isNotEmpty()) curStreet = nextSt
                        lastStepPt = vIdx
                    } else if (nextSt.isNotEmpty()) {
                        curStreet = nextSt
                    }
                }
                i++
            }

            val arr = Step()
            arr.lat = pts[(nPts - 1) * 2]
            arr.lon = pts[(nPts - 1) * 2 + 1]
            arr.icon = 9
            arr.street = destName ?: ""
            arr.instruction = "Llegaste a tu destino"
            r.steps.add(arr)
            ptIndices.add(nPts - 1)

            r.stepPtIdx = IntArray(r.steps.size)
            for (s in r.steps.indices) {
                val p0 = ptIndices[s]
                r.stepPtIdx!![s] = p0
                val st = r.steps[s]
                if (s + 1 < r.steps.size) {
                    val p1 = ptIndices[s + 1]
                    st.distM = Math.max(0.0, cum[p1] - cum[p0])
                    st.durS = if (r.totalDistM > 1) r.totalDurS * (st.distM / r.totalDistM) else 0.0
                } else {
                    st.distM = 0.0
                    st.durS = 0.0
                }
            }
            return r
        }

        private fun sameRoadName(a: String?, b: String?): Boolean {
            if (a == null || b == null) return false
            return a.equals(b, ignoreCase = true)
        }

        private fun windowBearing(pts: DoubleArray, cum: DoubleArray, idx: Int, dir: Int): Double {
            val nPts = pts.size / 2
            var other = idx
            while ((if (dir < 0) other > 0 else other < nPts - 1)) {
                other += dir
                if (Math.abs(cum[other] - cum[idx]) >= 18.0) break
            }
            if (other == idx) return 0.0
            val la1 = if (dir < 0) pts[other * 2] else pts[idx * 2]
            val lo1 = if (dir < 0) pts[other * 2 + 1] else pts[idx * 2 + 1]
            val la2 = if (dir < 0) pts[idx * 2] else pts[other * 2]
            val lo2 = if (dir < 0) pts[idx * 2 + 1] else pts[other * 2 + 1]
            val kx = Math.cos(Math.toRadians((la1 + la2) * 0.5))
            val dx = (lo2 - lo1) * kx
            val dy = la2 - la1
            return (Math.toDegrees(Math.atan2(dx, dy)) + 360.0) % 360.0
        }

        private fun turnToIcon(turnDeg: Double): Int {
            val abs = Math.abs(turnDeg)
            if (abs >= 155) return 4
            if (turnDeg >= 120) return 3
            if (turnDeg >= 45) return 2
            if (turnDeg >= 20) return 1
            if (turnDeg <= -120) return 5
            if (turnDeg <= -45) return 6
            if (turnDeg <= -20) return 7
            return 0
        }

        private fun offlineTurnText(icon: Int, street: String?): String {
            val hasSt = street != null && street.isNotEmpty()
            if (icon == 9) return "Llegaste a tu destino"
            if (icon == 8) return if (hasSt) "En la rotonda, sigue hacia $street" else "En la rotonda, toma la salida"
            if (icon == 4) return if (hasSt) "Haz un giro en U en $street" else "Haz un giro en U"
            if (icon == 1) return if (hasSt) "Gira levemente a la derecha en $street" else "Gira levemente a la derecha"
            if (icon == 2) return if (hasSt) "Gira a la derecha en $street" else "Gira a la derecha"
            if (icon == 3) return if (hasSt) "Gira fuerte a la derecha en $street" else "Gira fuerte a la derecha"
            if (icon == 7) return if (hasSt) "Gira levemente a la izquierda en $street" else "Gira levemente a la izquierda"
            if (icon == 6) return if (hasSt) "Gira a la izquierda en $street" else "Gira a la izquierda"
            if (icon == 5) return if (hasSt) "Gira fuerte a la izquierda en $street" else "Gira fuerte a la izquierda"
            return if (hasSt) "Continúa por $street" else "Sigue recto"
        }

        private fun saveActiveFile(c: Context, r: Route) {
            try {
                val dst = File(c.filesDir, "nav_active.json")
                val tmp = File(c.filesDir, "nav_active.tmp")
                val obj = routeToJson(r)
                obj.put("savedAt", System.currentTimeMillis())
                obj.put("ptIdx", curPtIdx)
                obj.put("stepIdx", curStepIdx)
                val os = FileOutputStream(tmp)
                os.write(obj.toString().toByteArray(Charsets.UTF_8))
                os.close()
                if (!tmp.renameTo(dst)) {
                    dst.delete()
                    tmp.renameTo(dst)
                }
            } catch (ignored: Throwable) {
            }
        }

        private fun cacheDestRoute(c: Context, r: Route) {
            try {
                val dir = File(c.cacheDir, "nav_routes")
                dir.mkdirs()
                val name = Math.round(r.destLat * 10000.0).toString() + "_" + Math.round(r.destLon * 10000.0) + ".json"
                val dst = File(dir, name)
                val os = FileOutputStream(dst)
                os.write(routeToJson(r).toString().toByteArray(Charsets.UTF_8))
                os.close()
                val fs = dir.listFiles()
                if (fs != null && fs.size > 12) {
                    Arrays.sort(fs, Comparator<File> { a, b ->
                        val d = a.lastModified() - b.lastModified()
                        if (d > 0) 1 else if (d < 0) -1 else 0
                    })
                    for (i in 0 until fs.size - 12) fs[i].delete()
                }
            } catch (ignored: Throwable) {
            }
        }

        private fun loadCachedRoute(c: Context, lat1: Double, lon1: Double, lat2: Double, lon2: Double): Route? {
            try {
                val f = File(File(c.cacheDir, "nav_routes"),
                    Math.round(lat2 * 10000.0).toString() + "_" + Math.round(lon2 * 10000.0) + ".json")
                if (!f.isFile || f.length() == 0L) return null
                val r = routeFromJson(JSONObject(readUtf8(f))) ?: return null
                val pts = r.pts ?: return null
                val nPts = pts.size / 2
                val near = closestOnRange(pts, lat1, lon1, 0, nPts - 2)
                if (near[0] > 3000) return null // solo útil si estás a <= 3 km del trazo guardado
                r.offline = true
                r.source = "cache"
                r.trafficDelayS = 0
                return r
            } catch (e: Throwable) {
                return null
            }
        }

        private fun routeToJson(r: Route): JSONObject {
            val obj = JSONObject()
            obj.put("poly", encodePolyline(r.pts ?: DoubleArray(0)))
            obj.put("dist", r.totalDistM)
            obj.put("dur", r.totalDurS)
            obj.put("tdel", r.trafficDelayS)
            obj.put("dn", r.destName ?: "")
            obj.put("dla", r.destLat)
            obj.put("dlo", r.destLon)
            obj.put("off", r.offline)
            obj.put("src", r.source ?: "osrm")
            val seg = r.segMaxSpeedKmh
            if (seg != null && seg.isNotEmpty()) {
                val rle = JSONArray()
                var cur = seg[0]
                var run = 1
                for (i in 1 until seg.size) {
                    if (seg[i] == cur) run++
                    else {
                        rle.put(run).put(cur.toInt())
                        cur = seg[i]
                        run = 1
                    }
                }
                rle.put(run).put(cur.toInt())
                obj.put("sprle", rle)
            }
            if (r.waypoints.isNotEmpty()) {
                val wa = JSONArray()
                for (p in r.waypoints) wa.put(placeToJson(p))
                obj.put("wps", wa)
            }
            if (r.cameras.isNotEmpty()) {
                val ca = JSONArray()
                for (cam in r.cameras) {
                    ca.put(JSONObject().put("la", cam.lat).put("lo", cam.lon)
                        .put("al", cam.alongM).put("sp", cam.maxSpeedKmh))
                }
                obj.put("cams", ca)
            }
            if (r.incidents.isNotEmpty()) {
                val ia = JSONArray()
                for (inc in r.incidents) {
                    ia.put(JSONObject().put("la", inc.lat).put("lo", inc.lon)
                        .put("c", inc.category).put("d", inc.delayS)
                        .put("ds", inc.desc ?: ""))
                }
                obj.put("inc", ia)
            }
            val stArr = JSONArray()
            for (i in r.steps.indices) {
                val st = r.steps[i]
                val so = JSONObject()
                so.put("la", st.lat).put("lo", st.lon).put("d", st.distM).put("t", st.durS)
                    .put("ic", st.icon).put("st", st.street ?: "")
                    .put("in", st.instruction ?: "")
                    .put("pi", if (r.stepPtIdx != null && i < r.stepPtIdx!!.size) r.stepPtIdx!![i] else 0)
                val lanes = st.lanes
                if (lanes != null && lanes.isNotEmpty()) {
                    val la = JSONArray()
                    for (lm in lanes) la.put(lm)
                    so.put("ln", la)
                }
                stArr.put(so)
            }
            obj.put("steps", stArr)
            return obj
        }

        private fun routeFromJson(obj: JSONObject): Route? {
            val poly = obj.optString("poly", "")
            val pts = decodePolyline(poly)
            if (pts.size < 4) return null
            val r = Route()
            r.pts = pts
            r.totalDistM = obj.optDouble("dist", 0.0)
            r.totalDurS = obj.optDouble("dur", 0.0)
            r.trafficDelayS = Math.max(0, obj.optInt("tdel", 0))
            r.destName = obj.optString("dn", "")
            r.destLat = obj.optDouble("dla", Double.NaN)
            r.destLon = obj.optDouble("dlo", Double.NaN)
            r.offline = obj.optBoolean("off", false)
            r.source = obj.optString("src", "osrm")
            if (r.destLat.isNaN() || r.destLon.isNaN()) return null

            val nPts = pts.size / 2
            val cum = DoubleArray(nPts)
            for (i in 1 until nPts) {
                cum[i] = cum[i - 1] + approxDist(pts[(i - 1) * 2], pts[(i - 1) * 2 + 1], pts[i * 2], pts[i * 2 + 1])
            }
            r.cumDistM = cum
            val rle = obj.optJSONArray("sprle")
            if (rle != null && rle.length() >= 2) {
                val sp = ShortArray(Math.max(0, nPts - 1))
                var idx = 0
                var i = 0
                while (i + 1 < rle.length() && idx < sp.size) {
                    val run = Math.max(0, rle.optInt(i, 0))
                    val value = rle.optInt(i + 1, 0).toShort()
                    var k = 0
                    while (k < run && idx < sp.size) {
                        sp[idx++] = value
                        k++
                    }
                    i += 2
                }
                r.segMaxSpeedKmh = sp
            }
            val wa = obj.optJSONArray("wps")
            if (wa != null) {
                for (i in 0 until wa.length()) {
                    val wp = placeFromJson(wa.optJSONObject(i))
                    if (wp != null) r.waypoints.add(wp)
                }
            }
            val ca = obj.optJSONArray("cams")
            if (ca != null) {
                for (i in 0 until ca.length()) {
                    val co = ca.optJSONObject(i) ?: continue
                    val cam = Camera()
                    cam.lat = co.optDouble("la", Double.NaN)
                    cam.lon = co.optDouble("lo", Double.NaN)
                    cam.alongM = co.optDouble("al", 0.0)
                    cam.maxSpeedKmh = co.optInt("sp", 0)
                    if (!cam.lat.isNaN() && !cam.lon.isNaN()) r.cameras.add(cam)
                }
            }
            val ia = obj.optJSONArray("inc")
            if (ia != null) {
                for (i in 0 until ia.length()) {
                    val io = ia.optJSONObject(i) ?: continue
                    val inc = Incident()
                    inc.lat = io.optDouble("la", Double.NaN)
                    inc.lon = io.optDouble("lo", Double.NaN)
                    inc.category = io.optInt("c", 0)
                    inc.delayS = io.optInt("d", 0)
                    inc.desc = io.optString("ds", "")
                    if (!inc.lat.isNaN() && !inc.lon.isNaN()) r.incidents.add(inc)
                }
            }
            val stArr = obj.optJSONArray("steps")
            if (stArr != null) {
                r.stepPtIdx = IntArray(stArr.length())
                for (i in 0 until stArr.length()) {
                    val so = stArr.optJSONObject(i) ?: continue
                    val st = Step()
                    st.lat = so.optDouble("la", r.destLat)
                    st.lon = so.optDouble("lo", r.destLon)
                    st.distM = so.optDouble("d", 0.0)
                    st.durS = so.optDouble("t", 0.0)
                    st.icon = so.optInt("ic", 0)
                    st.street = so.optString("st", "")
                    st.instruction = so.optString("in", "")
                    val la = so.optJSONArray("ln")
                    if (la != null && la.length() > 0) {
                        st.lanes = IntArray(la.length())
                        for (k in 0 until la.length()) st.lanes!![k] = la.optInt(k, 0)
                    }
                    r.steps.add(st)
                    r.stepPtIdx!![r.steps.size - 1] = Math.max(0, Math.min(nPts - 1, so.optInt("pi", 0)))
                }
            }
            if (r.steps.isEmpty()) return null
            return r
        }

        private fun encodePolyline(pts: DoubleArray): String {
            val sb = StringBuilder(pts.size * 2)
            var pLat = 0
            var pLng = 0
            var i = 0
            while (i < pts.size) {
                val lat = Math.round(pts[i] * 1e5).toInt()
                val lng = Math.round(pts[i + 1] * 1e5).toInt()
                encodeSigned(lat - pLat, sb)
                encodeSigned(lng - pLng, sb)
                pLat = lat
                pLng = lng
                i += 2
            }
            return sb.toString()
        }

        private fun encodeSigned(v: Int, sb: StringBuilder) {
            var s = if (v < 0) (v shl 1).inv() else (v shl 1)
            while (s >= 0x20) {
                sb.append(((0x20 or (s and 0x1f)) + 63).toChar())
                s = s ushr 5
            }
            sb.append((s + 63).toChar())
        }

        private fun readUtf8(f: File): String {
            val ins = FileInputStream(f)
            val bo = ByteArrayOutputStream()
            val buf = ByteArray(4096)
            while (true) {
                val n = ins.read(buf)
                if (n < 0) break
                bo.write(buf, 0, n)
            }
            ins.close()
            return String(bo.toByteArray(), Charsets.UTF_8)
        }

        private fun parseOsrm(json: String, destLat: Double, destLon: Double, destName: String?): Route? {
            val p = Place()
            p.lat = destLat
            p.lon = destLon
            p.name = destName
            val stops = ArrayList<Place>(1)
            stops.add(p)
            val rs = parseOsrmList(json, stops)
            return if (rs != null && rs.isNotEmpty()) rs[0] else null
        }

        @JvmStatic
        fun parseOsrmList(json: String, stops: List<Place>): MutableList<Route>? {
            val root = JSONObject(json)
            if (!root.optString("code", "").equals("Ok", ignoreCase = true)) {
                throw Exception(root.optString("message", "No route"))
            }
            val routes = root.optJSONArray("routes")
            if (routes == null || routes.length() == 0) return null
            val last = stops[stops.size - 1]
            val lim = Math.min(3, routes.length())
            val out = ArrayList<Route>(lim)
            for (ri in 0 until lim) {
                val r0 = routes.getJSONObject(ri)
                val poly = r0.optString("geometry", "")
                val pts = decodePolyline(poly)
                if (pts.size < 4) continue

                val r = Route()
                r.pts = pts
                r.totalDistM = r0.optDouble("distance", 0.0)
                r.totalDurS = r0.optDouble("duration", 0.0)
                r.destLat = last.lat
                r.destLon = last.lon
                r.destName = last.name
                for (wi in 0 until stops.size - 1) r.waypoints.add(stops[wi])
                r.source = "osrm"
                r.offline = false

                val nPts = pts.size / 2
                val cum = DoubleArray(nPts)
                cum[0] = 0.0
                for (i in 1 until nPts) {
                    cum[i] = cum[i - 1] + approxDist(pts[(i - 1) * 2], pts[(i - 1) * 2 + 1], pts[i * 2], pts[i * 2 + 1])
                }
                r.cumDistM = cum

                val rawMaxSpeeds = ArrayList<Short>()
                var hasAnySpeed = false
                val legs = r0.optJSONArray("legs")
                if (legs != null) {
                    for (li in 0 until legs.length()) {
                        val leg = legs.getJSONObject(li)
                        val ann = leg.optJSONObject("annotation")
                        if (ann != null) {
                            val msArr = ann.optJSONArray("maxspeed")
                            if (msArr != null) {
                                for (mi in 0 until msArr.length()) {
                                    val kmh = parseOsrmMaxSpeedItem(msArr.opt(mi))
                                    if (kmh > 0) hasAnySpeed = true
                                    rawMaxSpeeds.add(kmh)
                                }
                            }
                        }
                        val stArr = leg.optJSONArray("steps")
                        if (stArr != null) {
                            val midLeg = li < legs.length() - 1
                            for (i in 0 until stArr.length()) {
                                val sObj = stArr.getJSONObject(i)
                                val st = Step()
                                st.distM = sObj.optDouble("distance", 0.0)
                                st.durS = sObj.optDouble("duration", 0.0)
                                val name = sObj.optString("name", "").trim()
                                val ref = sObj.optString("ref", "").trim()
                                st.street = if (name.isNotEmpty()) name else ref
                                val man = sObj.optJSONObject("maneuver")
                                val type = man?.optString("type", "") ?: ""
                                val mod = man?.optString("modifier", "") ?: ""
                                val exit = man?.optInt("exit", 0) ?: 0
                                val loc = man?.optJSONArray("location")
                                if (loc != null && loc.length() >= 2) {
                                    st.lon = loc.optDouble(0, last.lon)
                                    st.lat = loc.optDouble(1, last.lat)
                                } else {
                                    st.lat = last.lat
                                    st.lon = last.lon
                                }
                                if (type == "arrive" && midLeg) {
                                    val wp = if (li < stops.size) stops[li] else null
                                    st.icon = 9
                                    st.street = wp?.name ?: ""
                                    st.instruction = if (!st.street.isNullOrEmpty()) "Parada: " + st.street else "Parada intermedia"
                                } else {
                                    st.icon = maneuverIcon(type, mod)
                                    st.instruction = maneuverText(type, mod, exit, st.street)
                                }
                                val ints = sObj.optJSONArray("intersections")
                                if (ints != null && ints.length() > 0) {
                                    val i0 = ints.optJSONObject(0)
                                    if (i0 != null) st.lanes = parseOsrmLanes(i0.optJSONArray("lanes"))
                                }
                                r.steps.add(st)
                            }
                        }
                    }
                }
                if (hasAnySpeed && nPts >= 2) {
                    val nSeg = nPts - 1
                    val sp = ShortArray(nSeg)
                    val limS = Math.min(nSeg, rawMaxSpeeds.size)
                    for (i in 0 until limS) sp[i] = rawMaxSpeeds[i]
                    r.segMaxSpeedKmh = sp
                }
                if (r.steps.isEmpty()) {
                    val arr = Step()
                    arr.lat = last.lat
                    arr.lon = last.lon
                    arr.distM = r.totalDistM
                    arr.durS = r.totalDurS
                    arr.icon = 9
                    arr.street = last.name ?: ""
                    arr.instruction = "Llegaste a tu destino"
                    r.steps.add(arr)
                }

                // asociar cada paso al vértice más cercano avanzando en orden
                r.stepPtIdx = IntArray(r.steps.size)
                var searchFrom = 0
                for (i in r.steps.indices) {
                    val st = r.steps[i]
                    if (st.icon == 9 && i == r.steps.size - 1) {
                        r.stepPtIdx!![i] = nPts - 1
                        continue
                    }
                    var best = searchFrom
                    var bestD = Double.MAX_VALUE
                    for (k in searchFrom until nPts) {
                        val d = approxDist(st.lat, st.lon, pts[k * 2], pts[k * 2 + 1])
                        if (d < bestD) {
                            bestD = d
                            best = k
                        }
                        if (bestD < 15 && d > 120) break
                    }
                    r.stepPtIdx!![i] = best
                    searchFrom = best
                }
                out.add(r)
            }
            return if (out.isEmpty()) null else out
        }

        private fun parseOsrmMaxSpeedItem(obj: Any?): Short {
            if (obj == null) return 0
            if (obj is Number) {
                val v = obj.toInt()
                return if (v in 5..220) v.toShort() else 0
            }
            if (obj is JSONObject) {
                if (obj.optBoolean("unknown", false) || obj.optBoolean("none", false)) return 0
                var sp = obj.optInt("speed", 0)
                if (sp <= 0) return 0
                if (obj.optString("unit", "").equals("mph", ignoreCase = true)) sp = Math.round(sp * 1.60934).toInt()
                return if (sp in 5..220) sp.toShort() else 0
            }
            return 0
        }

        fun parseOsrmLanes(la: JSONArray?): IntArray? {
            if (la == null || la.length() == 0) return null
            val n = Math.min(8, la.length())
            val out = IntArray(n)
            for (i in 0 until n) {
                val lo = la.optJSONObject(i) ?: continue
                var mask = if (lo.optBoolean("valid", false)) LANE_VALID else 0
                val ind = lo.optJSONArray("indications")
                if (ind != null) {
                    for (j in 0 until ind.length()) {
                        val s = ind.optString(j, "")
                        if (s == "straight") mask = mask or LANE_STRAIGHT
                        else if (s == "slight left") mask = mask or LANE_SLIGHT_LEFT
                        else if (s == "left") mask = mask or LANE_LEFT
                        else if (s == "sharp left") mask = mask or LANE_SHARP_LEFT
                        else if (s == "slight right") mask = mask or LANE_SLIGHT_RIGHT
                        else if (s == "right") mask = mask or LANE_RIGHT
                        else if (s == "sharp right") mask = mask or LANE_SHARP_RIGHT
                        else if (s == "uturn") mask = mask or LANE_UTURN
                    }
                }
                if ((mask and 255) == 0) mask = mask or LANE_STRAIGHT
                out[i] = mask
            }
            return out
        }

        private fun maneuverIcon(type: String, mod: String): Int {
            if (type == "arrive") return 9
            if (type == "roundabout" || type == "rotary" || type == "exit roundabout" || type == "exit rotary") return 8
            if (mod == "uturn") return 4
            if (mod == "slight right") return 1
            if (mod == "right") return 2
            if (mod == "sharp right") return 3
            if (mod == "sharp left") return 5
            if (mod == "left") return 6
            if (mod == "slight left") return 7
            return 0
        }

        /** Convierte una respuesta de TomTom Routing v1 (con traffic=true) a Nav.Route. */
        @JvmStatic
        fun parseTomTom(json: String, destLat: Double, destLon: Double, destName: String?): Route? {
            val p = Place()
            p.lat = destLat
            p.lon = destLon
            p.name = destName
            val stops = ArrayList<Place>(1)
            stops.add(p)
            val rs = parseTomTomList(json, stops)
            return if (rs != null && rs.isNotEmpty()) rs[0] else null
        }

        @JvmStatic
        fun parseTomTomList(json: String, stops: List<Place>): MutableList<Route>? {
            val root = JSONObject(json)
            val de = root.optJSONObject("detailedError")
            val errTxt = root.optString("errorText", "")
            if (de != null || errTxt.isNotEmpty()) {
                var msg = de?.optString("message", "") ?: ""
                if (msg.isEmpty()) msg = if (errTxt.isNotEmpty()) errTxt else "TomTom error"
                throw Exception(msg)
            }
            val routes = root.optJSONArray("routes")
            if (routes == null || routes.length() == 0) return null
            val last = stops[stops.size - 1]
            val lim = Math.min(3, routes.length())
            val out = ArrayList<Route>(lim)
            for (ri in 0 until lim) {
                val r = parseTomTomSingle(routes.getJSONObject(ri), last.lat, last.lon, last.name)
                if (r != null) {
                    for (wi in 0 until stops.size - 1) r.waypoints.add(stops[wi])
                    out.add(r)
                }
            }
            return if (out.isEmpty()) null else out
        }

        private fun parseTomTomSingle(r0: JSONObject, destLat: Double, destLon: Double, destName: String?): Route? {
            val sum = r0.optJSONObject("summary")
            val legs = r0.optJSONArray("legs")
            if (legs == null || legs.length() == 0) return null

            var nPts = 0
            for (li in 0 until legs.length()) {
                val pa = legs.getJSONObject(li).optJSONArray("points")
                if (pa != null) nPts += pa.length()
            }
            if (nPts < 2) return null

            val pts = DoubleArray(nPts * 2)
            var pIdx = 0
            for (li in 0 until legs.length()) {
                val pa = legs.getJSONObject(li).optJSONArray("points") ?: continue
                for (pi in 0 until pa.length()) {
                    val pt = pa.getJSONObject(pi)
                    val la = pt.optDouble("latitude", Double.NaN)
                    val lo = pt.optDouble("longitude", Double.NaN)
                    if (la.isNaN() || lo.isNaN()) return null
                    pts[pIdx * 2] = la
                    pts[pIdx * 2 + 1] = lo
                    pIdx++
                }
            }

            val r = Route()
            r.pts = pts
            val cum = DoubleArray(nPts)
            for (i in 1 until nPts) {
                cum[i] = cum[i - 1] + approxDist(pts[(i - 1) * 2], pts[(i - 1) * 2 + 1], pts[i * 2], pts[i * 2 + 1])
            }
            r.cumDistM = cum
            r.totalDistM = sum?.optDouble("lengthInMeters", 0.0) ?: 0.0
            if (r.totalDistM <= 0) r.totalDistM = cum[nPts - 1]
            r.totalDurS = sum?.optDouble("travelTimeInSeconds", 0.0) ?: 0.0
            r.trafficDelayS = sum?.optInt("trafficDelayInSeconds", 0)?.let { Math.max(0, it) } ?: 0
            r.destLat = destLat
            r.destLon = destLon
            r.destName = destName
            r.source = "tomtom"
            r.offline = false

            val secs = r0.optJSONArray("sections")
            if (secs != null && nPts >= 2) {
                val sp = ShortArray(nPts - 1)
                var hasSp = false
                for (si in 0 until secs.length()) {
                    val sc = secs.optJSONObject(si) ?: continue
                    if (sc.optString("sectionType", "") != "SPEED_LIMIT") continue
                    val kmh = sc.optInt("maxSpeedLimitInKmh", 0)
                    if (kmh <= 0 || kmh > 220) continue
                    val a = Math.max(0, sc.optInt("startPointIndex", 0))
                    val b = Math.min(nPts - 2, sc.optInt("endPointIndex", a))
                    for (k in a..b) sp[k] = kmh.toShort()
                    hasSp = true
                }
                if (hasSp) r.segMaxSpeedKmh = sp
            }

            val stepPts = ArrayList<Int>()
            val guid = r0.optJSONObject("guidance")
            val insts = guid?.optJSONArray("instructions")
            if (insts != null) {
                var lastPt = 0
                for (i in 0 until insts.length()) {
                    val ins = insts.getJSONObject(i)
                    val man = ins.optString("maneuver", "")
                    if (man == "WAYPOINT_REACHED" && i < insts.length() - 1) continue
                    val offM = ins.optDouble("routeOffsetInMeters", 0.0)
                    val tS = ins.optDouble("travelTimeInSeconds", 0.0)
                    var nextOffM = r.totalDistM
                    var nextTS = r.totalDurS
                    for (j in i + 1 until insts.length()) {
                        val nxt = insts.getJSONObject(j)
                        if (nxt.optString("maneuver", "") == "WAYPOINT_REACHED" && j < insts.length() - 1) continue
                        nextOffM = nxt.optDouble("routeOffsetInMeters", r.totalDistM)
                        nextTS = nxt.optDouble("travelTimeInSeconds", r.totalDurS)
                        break
                    }
                    val st = Step()
                    st.distM = Math.max(0.0, nextOffM - offM)
                    st.durS = Math.max(0.0, nextTS - tS)
                    st.street = ins.optString("street", "").trim()
                    val pt = ins.optJSONObject("point")
                    if (pt != null) {
                        st.lat = pt.optDouble("latitude", destLat)
                        st.lon = pt.optDouble("longitude", destLon)
                    } else {
                        st.lat = destLat
                        st.lon = destLon
                    }
                    st.icon = tomtomIcon(man)
                    val msg = ins.optString("message", "").trim()
                    st.instruction = if (msg.isNotEmpty()) msg else offlineTurnText(st.icon, st.street)
                    r.steps.add(st)

                    var idx = ins.optInt("pointIndex", -1)
                    if (idx >= 0 && idx < nPts) {
                        if (idx < lastPt) idx = lastPt
                    } else if (st.icon == 9) {
                        idx = nPts - 1
                    } else {
                        var best = lastPt
                        var bestD = Double.MAX_VALUE
                        for (k in lastPt until nPts) {
                            val d = approxDist(st.lat, st.lon, pts[k * 2], pts[k * 2 + 1])
                            if (d < bestD) {
                                bestD = d
                                best = k
                            }
                            if (bestD < 15 && d > 120) break
                        }
                        idx = best
                    }
                    stepPts.add(idx)
                    lastPt = idx
                }
            }
            if (r.steps.isEmpty()) {
                val arr = Step()
                arr.lat = destLat
                arr.lon = destLon
                arr.distM = r.totalDistM
                arr.durS = r.totalDurS
                arr.icon = 9
                arr.street = destName ?: ""
                arr.instruction = "Llegaste a tu destino"
                r.steps.add(arr)
                stepPts.add(nPts - 1)
            }
            r.stepPtIdx = IntArray(r.steps.size)
            for (i in r.steps.indices) r.stepPtIdx!![i] = stepPts[i]
            return r
        }

        /** Consulta única de incidentes (cierres/accidentes) de TomTom v5 dentro de la caja de la ruta. */
        private fun checkRouteIncidents(c: Context?, ttKey: String, routes: List<Route>) {
            if (routes.isEmpty()) return
            val r0 = routes[0]
            val pts = r0.pts
            if (pts == null || pts.size < 4) return
            var minLa = 90.0
            var maxLa = -90.0
            var minLo = 180.0
            var maxLo = -180.0
            val nPts = pts.size / 2
            for (i in 0 until nPts) {
                val la = pts[i * 2]
                val lo = pts[i * 2 + 1]
                if (la < minLa) minLa = la
                if (la > maxLa) maxLa = la
                if (lo < minLo) minLo = lo
                if (lo > maxLo) maxLo = lo
            }
            minLa -= 0.008
            maxLa += 0.008
            minLo -= 0.008
            maxLo += 0.008
            if (maxLa - minLa > 0.85) {
                val cLat = pts[0]
                minLa = cLat - 0.42
                maxLa = cLat + 0.42
            }
            if (maxLo - minLo > 0.85) {
                val cLon = pts[1]
                minLo = cLon - 0.42
                maxLo = cLon + 0.42
            }
            try {
                val fields = "{incidents{type,geometry{type,coordinates},properties{iconCategory,magnitudeOfDelay,events{description},delay,roadNumbers}}}"
                val url = String.format(Locale.US,
                    "https://api.tomtom.com/traffic/services/5/incidentDetails?key=%s&bbox=%.5f,%.5f,%.5f,%.5f&fields=%s&language=%s&timeValidityFilter=present",
                    URLEncoder.encode(ttKey, "UTF-8"),
                    minLo, minLa, maxLo, maxLa,
                    URLEncoder.encode(fields, "UTF-8"),
                    URLEncoder.encode(tomtomLang(), "UTF-8"))
                val raw = String(navGet(c, url, 5500), Charsets.UTF_8)
                val all = parseTomTomIncidents(raw)
                if (all.isEmpty()) return
                for (r in routes) {
                    val rp = r.pts ?: continue
                    val np = rp.size / 2
                    if (np < 2) continue
                    for (inc in all) {
                        if (r.incidents.size >= 8) break
                        val cl = closestOnRange(rp, inc.lat, inc.lon, 0, np - 2)
                        if (cl[0] <= 150.0) r.incidents.add(inc)
                    }
                }
            } catch (ignored: Throwable) {
            }
        }

        @JvmStatic
        fun parseTomTomIncidents(json: String): MutableList<Incident> {
            val out = ArrayList<Incident>()
            try {
                val root = JSONObject(json)
                val arr = root.optJSONArray("incidents")
                if (arr == null) return out
                for (i in 0 until arr.length()) {
                    val it = arr.optJSONObject(i) ?: continue
                    val prop = it.optJSONObject("properties") ?: continue
                    val cat = prop.optInt("iconCategory", 0)
                    val del = prop.optInt("delay", 0)
                    // priorizar cierres (7,8), accidentes (1), obras (9) y atascos fuertes (6)
                    if (cat != 1 && cat != 6 && cat != 7 && cat != 8 && cat != 9 && del < 180) continue
                    val geom = it.optJSONObject("geometry")
                    val coords = geom?.optJSONArray("coordinates")
                    if (coords == null || coords.length() == 0) continue
                    var lo = Double.NaN
                    var la = Double.NaN
                    val first = coords.opt(0)
                    if (first is Number) {
                        lo = coords.optDouble(0, Double.NaN)
                        la = coords.optDouble(1, Double.NaN)
                    } else if (first is JSONArray) {
                        lo = first.optDouble(0, Double.NaN)
                        la = first.optDouble(1, Double.NaN)
                    }
                    if (la.isNaN() || lo.isNaN()) continue
                    val inc = Incident()
                    inc.lat = la
                    inc.lon = lo
                    inc.category = cat
                    inc.delayS = Math.max(0, del)
                    var desc = ""
                    val evs = prop.optJSONArray("events")
                    if (evs != null && evs.length() > 0) {
                        val e0 = evs.optJSONObject(0)
                        if (e0 != null) desc = e0.optString("description", "").trim()
                    }
                    if (desc.isEmpty()) desc = incidentLabel(cat)
                    val roads = prop.optJSONArray("roadNumbers")
                    val rd = if (roads != null && roads.length() > 0) roads.optString(0, "").trim() else ""
                    if (rd.isNotEmpty() && !desc.contains(rd)) desc = rd + " · " + desc
                    inc.desc = desc
                    out.add(inc)
                }
            } catch (ignored: Throwable) {
            }
            return out
        }

        @JvmStatic
        fun incidentLabel(category: Int): String {
            if (category == 8) return I18n.t("Vía cerrada")
            if (category == 7) return I18n.t("Carril cerrado")
            if (category == 1) return I18n.t("Accidente")
            if (category == 9) return I18n.t("Obras en la vía")
            if (category == 6) return I18n.t("Tráfico detenido")
            return I18n.t("Incidente en la vía")
        }

        /** Escanea radares fijos de velocidad en el mapa .map cerca de las rutas calculadas. */
        private fun scanRouteCameras(routes: List<Route>) {
            val fm = LiveMapView.fileMap ?: return
            if (routes.isEmpty()) return
            var minLa = 90.0
            var maxLa = -90.0
            var minLo = 180.0
            var maxLo = -180.0
            for (r in routes) {
                val pts = r.pts ?: continue
                var i = 0
                while (i < pts.size) {
                    val la = pts[i]
                    val lo = pts[i + 1]
                    if (la < minLa) minLa = la
                    if (la > maxLa) maxLa = la
                    if (lo < minLo) minLo = lo
                    if (lo > maxLo) maxLo = lo
                    i += 2
                }
            }
            val rawCams = fm.findSpeedCameras(minLa - 0.004, minLo - 0.004, maxLa + 0.004, maxLo + 0.004)
            if (rawCams == null || rawCams.isEmpty()) return
            attachCameras(routes, rawCams)
        }

        fun attachCameras(routes: List<Route>, rawCams: List<DoubleArray>) {
            for (r in routes) {
                val pts = r.pts ?: continue
                val nPts = pts.size / 2
                if (nPts < 2) continue
                val cum = r.cumDistM ?: continue
                for (rc in rawCams) {
                    val la = rc[0]
                    val lo = rc[1]
                    val sp = if (rc.size >= 3) Math.round(rc[2]).toInt() else 0
                    val cl = closestOnRange(pts, la, lo, 0, nPts - 2)
                    if (cl[0] <= 45.0) {
                        val seg = cl[1].toInt()
                        val segLen = cum[seg + 1] - cum[seg]
                        val cam = Camera()
                        cam.lat = la
                        cam.lon = lo
                        cam.alongM = cum[seg] + segLen * cl[2]
                        cam.maxSpeedKmh = sp
                        r.cameras.add(cam)
                    }
                }
                Collections.sort(r.cameras, Comparator<Camera> { a, b ->
                    if (a.alongM < b.alongM) -1 else if (a.alongM > b.alongM) 1 else 0
                })
            }
        }

        private fun tomtomIcon(man: String?): Int {
            if (man == null) return 0
            if (man.startsWith("ARRIVE") || man == "WAYPOINT_REACHED") return 9
            if (man.indexOf("ROUNDABOUT") >= 0 || man.indexOf("ROTARY") >= 0) return 8
            if (man.indexOf("UTURN") >= 0) return 4
            if (man == "SHARP_RIGHT") return 3
            if (man == "SHARP_LEFT") return 5
            if (man.indexOf("SLIGHT_RIGHT") >= 0 || man.indexOf("BEAR_RIGHT") >= 0 ||
                man.indexOf("KEEP_RIGHT") >= 0 || man.indexOf("FORK_RIGHT") >= 0 ||
                man.indexOf("EXIT_RIGHT") >= 0
            ) return 1
            if (man.indexOf("SLIGHT_LEFT") >= 0 || man.indexOf("BEAR_LEFT") >= 0 ||
                man.indexOf("KEEP_LEFT") >= 0 || man.indexOf("FORK_LEFT") >= 0 ||
                man.indexOf("EXIT_LEFT") >= 0
            ) return 7
            if (man.indexOf("RIGHT") >= 0) return 2
            if (man.indexOf("LEFT") >= 0) return 6
            return 0
        }

        private fun maneuverText(type: String, mod: String, exit: Int, street: String?): String {
            val hasSt = street != null && street.isNotEmpty()
            if (type == "arrive") return "Llegaste a tu destino"
            if (type == "depart") return if (hasSt) "Sal por $street" else "Inicia el recorrido"
            if (type == "roundabout" || type == "rotary") {
                if (exit > 0) return if (hasSt) "En la rotonda, salida $exit hacia $street" else "En la rotonda, toma la salida $exit"
                return if (hasSt) "En la rotonda, sigue hacia $street" else "En la rotonda, toma la salida"
            }
            if (mod == "uturn") return if (hasSt) "Haz un giro en U en $street" else "Haz un giro en U"
            if (mod == "slight right") return if (hasSt) "Gira levemente a la derecha en $street" else "Gira levemente a la derecha"
            if (mod == "right") return if (hasSt) "Gira a la derecha en $street" else "Gira a la derecha"
            if (mod == "sharp right") return if (hasSt) "Gira fuerte a la derecha en $street" else "Gira fuerte a la derecha"
            if (mod == "slight left") return if (hasSt) "Gira levemente a la izquierda en $street" else "Gira levemente a la izquierda"
            if (mod == "left") return if (hasSt) "Gira a la izquierda en $street" else "Gira a la izquierda"
            if (mod == "sharp left") return if (hasSt) "Gira fuerte a la izquierda en $street" else "Gira fuerte a la izquierda"
            if (type == "merge" || type == "on ramp" || type == "off ramp") {
                return if (hasSt) "Incorpórate a $street" else "Toma el desvío"
            }
            return if (hasSt) "Continúa por $street" else "Sigue recto"
        }

        private fun decodePolyline(encoded: String): DoubleArray {
            val coords = ArrayList<Double>(256)
            var index = 0
            val len = encoded.length
            var lat = 0
            var lng = 0
            while (index < len) {
                var b: Int
                var shift = 0
                var result = 0
                do {
                    b = encoded[index++].code - 63
                    result = result or ((b and 0x1f) shl shift)
                    shift += 5
                } while (b >= 0x20 && index < len)
                val dlat = if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)
                lat += dlat

                shift = 0
                result = 0
                while (index < len) {
                    b = encoded[index++].code - 63
                    result = result or ((b and 0x1f) shl shift)
                    shift += 5
                    if (b < 0x20) break
                }
                val dlng = if ((result and 1) != 0) (result shr 1).inv() else (result shr 1)
                lng += dlng

                coords.add(lat / 1e5)
                coords.add(lng / 1e5)
            }
            val out = DoubleArray(coords.size)
            for (i in out.indices) out[i] = coords[i]
            return out
        }

        // ───────────────────────── seguimiento GPS en vivo ─────────────────────────

        @JvmStatic
        fun onLocation(c: Context?, l: Location?, mph: Boolean, onUpdate: Runnable?) {
            val r = active ?: return
            if (l == null) return
            val pts = r.pts ?: return
            if (pts.size < 4) return
            val lat = l.latitude
            val lon = l.longitude
            val nPts = pts.size / 2

            // buscar segmento más cercano primero en una ventana local alrededor de curPtIdx
            val lo = Math.max(0, curPtIdx - 8)
            val hi = Math.min(nPts - 2, curPtIdx + 60)
            var res = closestOnRange(pts, lat, lon, lo, hi)
            if (res[0] > 55 && (lo > 0 || hi < nPts - 2)) {
                val full = closestOnRange(pts, lat, lon, 0, nPts - 2)
                if (full[0] < res[0]) res = full
            }
            val crossM = res[0]
            val segIdx = res[1].toInt()
            val segT = res[2]

            val cum = r.cumDistM ?: return
            curPtIdx = segIdx
            val segLen = cum[segIdx + 1] - cum[segIdx]
            val alongM = cum[segIdx] + segLen * segT
            val totalM = cum[nPts - 1]
            remDistM = Math.max(0.0, totalM - alongM)
            trafficDelayS = if (totalM > 1 && r.trafficDelayS > 0) Math.round(r.trafficDelayS * (remDistM / totalM)).toInt() else 0
            var baseRemS = if (totalM > 1) r.totalDurS * (remDistM / totalM) else 0.0
            val nowSp = SystemClock.elapsedRealtime()
            if (l.hasSpeed()) {
                val sp = l.speed
                if (sp >= 0.8f && sp <= 55.0f) {
                    if (lastSpeedAt == 0L || nowSp - lastSpeedAt > 30000L) {
                        smoothSpeedMs = sp.toDouble()
                        smoothSpeedSamples = 1
                    } else {
                        smoothSpeedMs = smoothSpeedMs * 0.82 + sp * 0.18
                        smoothSpeedSamples++
                    }
                    lastSpeedAt = nowSp
                } else if (lastSpeedAt > 0 && nowSp - lastSpeedAt > 30000L) {
                    smoothSpeedSamples = 0
                }
            }
            if (smoothSpeedSamples >= 8 && baseRemS > 1 && remDistM > 50) {
                val planSpeed = if (r.totalDistM > 1 && r.totalDurS > 1) r.totalDistM / r.totalDurS else 0.0
                if (planSpeed > 1.0 && smoothSpeedMs > 0.8 && smoothSpeedMs < planSpeed * 0.78) {
                    val nearM = Math.min(remDistM, 3000.0)
                    val nearPlanS = baseRemS * (nearM / remDistM)
                    val nearLiveS = nearM / smoothSpeedMs
                    val maxAdded = Math.min(2400.0, nearPlanS * 1.5)
                    baseRemS += Math.min(maxAdded, Math.max(0.0, nearLiveS - nearPlanS))
                }
            }
            remDurS = baseRemS

            // llegada al destino
            val distDestM = approxDist(lat, lon, r.destLat, r.destLon)
            if (distDestM < 35 && (remDistM < 60 || segIdx >= nPts - 4)) {
                if (r.steps.isNotEmpty()) speakStep(c, r.steps[r.steps.size - 1], r.steps.size - 1, false)
                stop(c)
                onUpdate?.run()
                return
            }

            // próximo paso por delante de alongM
            val prevStep = curStepIdx
            var nextStep = r.steps.size - 1
            val spiArr = r.stepPtIdx
            if (spiArr != null) {
                for (i in 1 until r.steps.size) {
                    val spi = spiArr[i]
                    if (cum[spi] > alongM + 8) {
                        nextStep = i
                        break
                    }
                }
            }
            curStepIdx = nextStep
            val targetVert = spiArr?.getOrNull(nextStep) ?: (nPts - 1)
            distToStepM = Math.max(0.0, cum[targetVert] - alongM)
            if (nextStep != prevStep && c != null) {
                val app = c.applicationContext
                Thread { saveActiveFile(app, r) }.start()
            }

            // voz guía según distancia restante al giro
            val maskArr = spokenMask
            if (nextStep >= 0 && nextStep < r.steps.size && maskArr != null && nextStep < maskArr.size) {
                val st = r.steps[nextStep]
                val prevDist = if (nextStep > 0) r.steps[nextStep - 1].distM else r.totalDistM
                val m = maskArr[nextStep]
                if (distToStepM <= 45 && (m and 4) == 0) {
                    maskArr[nextStep] = m or 4
                    speakStep(c, st, nextStep, false)
                } else if (distToStepM <= 160 && prevDist > 240 && (m and 2) == 0) {
                    maskArr[nextStep] = m or 2
                    speakStep(c, st, nextStep, true, if (mph) "500 pies" else "150 metros")
                } else if (distToStepM <= 520 && prevDist > 750 && (m and 1) == 0) {
                    maskArr[nextStep] = m or 1
                    speakStep(c, st, nextStep, true, if (mph) "un cuarto de milla" else "500 metros")
                }
            }

            // límite de velocidad y radar de velocidad cercano
            val sp = c?.getSharedPreferences("launcher", 0)
            val seg = r.segMaxSpeedKmh
            curSpeedLimitKmh = if (seg != null && segIdx < seg.size) seg[segIdx].toInt() else 0
            val spAlertOn = sp?.getBoolean("nav_speed_alert", false) ?: false
            if (spAlertOn && curSpeedLimitKmh > 0 && l.hasSpeed()) {
                val tolKmh = sp?.getInt("nav_speed_tol", 8) ?: 8
                val curKmh = l.speed * 3.6
                val over = curKmh >= curSpeedLimitKmh + tolKmh
                if (over && (!speedingAlert || nowSp - lastSpeedChimeAt > 18000L)) {
                    lastSpeedChimeAt = nowSp
                    if (sp != null && sp.getBoolean("nav_speed_sound", false)) {
                        playAlertTone(ToneGenerator.TONE_PROP_BEEP2, 240)
                    }
                }
                speedingAlert = over
            } else {
                speedingAlert = false
            }

            var foundCam: Camera? = null
            var foundCamIdx = -1
            var foundCamDist = 0.0
            val camOn = sp?.getBoolean("nav_speed_cams", false) ?: false
            if (camOn && r.cameras.isNotEmpty()) {
                for (ci in r.cameras.indices) {
                    val cam = r.cameras[ci]
                    if (cam.alongM >= alongM - 25 && cam.alongM - alongM <= 350) {
                        foundCam = cam
                        foundCamIdx = ci
                        foundCamDist = Math.max(0.0, cam.alongM - alongM)
                        break
                    }
                }
            }
            nearbyCamera = foundCam
            nearbyCameraDistM = foundCamDist
            if (foundCam != null && (foundCamIdx != lastCamIdx || nowSp - lastCamChimeAt > 35000L)) {
                lastCamIdx = foundCamIdx
                lastCamChimeAt = nowSp
                playAlertTone(ToneGenerator.TONE_PROP_ACK, 260)
                if (c != null) speakRaw(c, I18n.t("Radar de velocidad adelante"))
            }

            // desvío de ruta -> recalcular (conservando paradas aún pendientes)
            val goodFix = !l.hasAccuracy() || l.accuracy <= 55
            if (crossM <= 45) {
                offRouteCount = 0
                offlineOffRoute = false
                offRouteM = 0.0
            } else if (crossM > 65 && goodFix) {
                offRouteCount++
                if (offlineOffRoute) offRouteM = crossM
                val now = SystemClock.elapsedRealtime()
                val waitMs = if (offlineOffRoute) 25000L else 12000L
                if (offRouteCount >= 3 && !rerouting && now - lastRerouteAt > waitMs) {
                    rerouting = true
                    lastRerouteAt = now
                    val gen = routeGen
                    val remStops = ArrayList<Place>()
                    for (wp in r.waypoints) {
                        val cl = closestOnRange(pts, wp.lat, wp.lon, 0, nPts - 2)
                        if (cl[1].toInt() > segIdx + 2 && approxDist(lat, lon, wp.lat, wp.lon) > 65) {
                            remStops.add(wp)
                        }
                    }
                    val dest = Place()
                    dest.name = r.destName
                    dest.lat = r.destLat
                    dest.lon = r.destLon
                    remStops.add(dest)
                    val curCross = crossM
                    fetchRoutes(c, lat, lon, remStops, false, RoutesCb { routes, error ->
                        if (gen == routeGen && active != null) {
                            rerouting = false
                            val nr = if (routes != null && routes.isNotEmpty()) routes[0] else null
                            if (nr != null) {
                                activate(c, nr)
                                speakRaw(c, I18n.t("Ruta recalculada"))
                            } else {
                                offlineOffRoute = true
                                offRouteM = curCross
                            }
                            onUpdate?.run()
                        }
                    })
                }
            } else if (offlineOffRoute) {
                offRouteM = crossM
            }
        }

        private fun playAlertTone(tone: Int, ms: Int) {
            try {
                val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75)
                tg.startTone(tone, ms)
                UI.postDelayed({
                    try {
                        tg.release()
                    } catch (ignored: Throwable) {
                    }
                }, (ms + 120).toLong())
            } catch (ignored: Throwable) {
            }
        }

        private fun closestOnRange(pts: DoubleArray, lat: Double, lon: Double, lo: Int, hi: Int): DoubleArray {
            val cos = Math.max(0.1, Math.cos(Math.toRadians(lat)))
            val kx = 111320.0 * cos
            val ky = 111320.0
            var bestD = Double.MAX_VALUE
            var bestI = lo
            var bestT = 0.0
            for (i in lo..hi) {
                val ax = (pts[i * 2 + 1] - lon) * kx
                val ay = (pts[i * 2] - lat) * ky
                val bx = (pts[(i + 1) * 2 + 1] - lon) * kx
                val by = (pts[(i + 1) * 2] - lat) * ky
                val dx = bx - ax
                val dy = by - ay
                val len2 = dx * dx + dy * dy
                val t = if (len2 > 1e-6) Math.max(0.0, Math.min(1.0, -(ax * dx + ay * dy) / len2)) else 0.0
                val px = ax + dx * t
                val py = ay + dy * t
                val d = Math.sqrt(px * px + py * py)
                if (d < bestD) {
                    bestD = d
                    bestI = i
                    bestT = t
                }
            }
            return doubleArrayOf(bestD, bestI.toDouble(), bestT)
        }

        private fun approxDist(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
            val ky = 111320.0
            val kx = ky * Math.cos(Math.toRadians((lat1 + lat2) * 0.5))
            val dy = (lat2 - lat1) * ky
            val dx = (lon2 - lon1) * kx
            return Math.sqrt(dx * dx + dy * dy)
        }

        // ───────────────────────── formato de texto ─────────────────────────

        @JvmStatic
        fun fmtStepDist(meters: Double, mph: Boolean): String {
            if (mph) {
                val ft = meters * 3.28084
                if (ft < 800) return I18n.integer(Math.max(50L, Math.round(ft / 50.0) * 50)) + " ft"
                val mi = meters / 1609.344
                return if (mi < 10) String.format(I18n.num, "%.1f mi", mi) else I18n.integer(Math.round(mi)) + " mi"
            }
            if (meters < 950) return I18n.integer(Math.max(10L, Math.round(meters / 10.0) * 10)) + " m"
            val km = meters / 1000.0
            return if (km < 10) String.format(I18n.num, "%.1f km", km) else I18n.integer(Math.round(km)) + " km"
        }

        @JvmStatic
        fun fmtEta(durSec: Double, distM: Double, mph: Boolean): String {
            val min = Math.max(1L, Math.round(durSec / 60.0))
            val tStr = if (min >= 60) (min / 60).toString() + " h " + (min % 60) + " min" else min.toString() + " min"
            return tStr + " · " + fmtStepDist(distM, mph)
        }

        @JvmStatic
        fun fmtEta(c: Context?, durSec: Double, distM: Double, mph: Boolean): String {
            if (c != null && c.getSharedPreferences("launcher", 0).getBoolean("nav_eta_clock", false)) {
                return fmtClockEta(c, durSec) + " · " + fmtStepDist(distM, mph)
            }
            return fmtEta(durSec, distM, mph)
        }

        @JvmStatic
        fun fmtClockEta(c: Context?, durSec: Double): String {
            val arrivalMs = System.currentTimeMillis() + Math.max(60L, Math.round(durSec)) * 1000L
            val df = if (c != null) DateFormat.getTimeFormat(c) else SimpleDateFormat("HH:mm", Locale.getDefault())
            return df.format(Date(arrivalMs))
        }

        @JvmStatic
        fun currentStep(): Step? {
            val r = active
            if (r == null || r.steps.isEmpty()) return null
            val idx = Math.max(0, Math.min(r.steps.size - 1, curStepIdx))
            return r.steps[idx]
        }

        // ───────────────────────── guía por voz (TTS) con atenuación de música ─────────────────────────

        private fun speakStep(c: Context?, st: Step?, idx: Int, prefix: Boolean) {
            speakStep(c, st, idx, prefix, null)
        }

        private fun speakStep(c: Context?, st: Step?, idx: Int, prefix: Boolean, distWord: String?) {
            if (st == null || st.instruction == null) return
            val inst = I18n.t(st.instruction)
            val msg = if (prefix && distWord != null) I18n.t("En $distWord") + ", " + inst else inst
            speakRaw(c, msg)
        }

        @Suppress("DEPRECATION")
        private fun requestNavFocus(c: Context?, approxMs: Int) {
            if (c == null) return
            try {
                if (duckAm == null) duckAm = c.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                val am = duckAm ?: return
                UI.removeCallbacks(ABANDON_FOCUS)
                val res = am.requestAudioFocus(FOCUS_LS, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                if (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) hasAudioFocus = true
                UI.postDelayed(ABANDON_FOCUS, Math.max(2500, Math.min(14000, approxMs)).toLong())
            } catch (ignored: Throwable) {
            }
        }

        @Suppress("DEPRECATION")
        fun abandonNavFocus() {
            UI.removeCallbacks(ABANDON_FOCUS)
            if (hasAudioFocus && duckAm != null) {
                try {
                    duckAm!!.abandonAudioFocus(FOCUS_LS)
                } catch (ignored: Throwable) {
                }
            }
            hasAudioFocus = false
        }

        @JvmStatic
        fun speakRaw(c: Context?, text: String?) {
            if (c == null || text == null || text.isEmpty()) return
            if (!c.getSharedPreferences("launcher", 0).getBoolean("nav_voice", true)) return
            val app = c.applicationContext
            try {
                if (tts == null || I18n.lang != ttsLang) {
                    shutdownTts()
                    ttsLang = I18n.lang
                    tts = TextToSpeech(app, TextToSpeech.OnInitListener { status ->
                        val initTask = Runnable {
                            val t = tts
                            if (status == TextToSpeech.SUCCESS && t != null) {
                                try {
                                    val res = t.setLanguage(I18n.loc)
                                    if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                                        t.setLanguage(Locale(I18n.lang))
                                    }
                                    t.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                                        override fun onStart(utteranceId: String?) {
                                        }

                                        override fun onDone(utteranceId: String?) {
                                            if (utteranceId != null && utteranceId == curUttId) UI.post(ABANDON_FOCUS)
                                        }

                                        override fun onError(utteranceId: String?) {
                                            if (utteranceId != null && utteranceId == curUttId) UI.post(ABANDON_FOCUS)
                                        }
                                    })
                                } catch (ignored: Throwable) {
                                }
                                ttsReady = true
                                doSpeak(app, text)
                            }
                        }
                        if (tts != null) initTask.run() else UI.post(initTask)
                    })
                } else if (ttsReady) {
                    doSpeak(app, text)
                }
            } catch (ignored: Throwable) {
            }
        }

        @Suppress("DEPRECATION")
        private fun doSpeak(c: Context, text: String) {
            if (tts == null || !ttsReady) return
            try {
                val timeoutMs = Math.max(3000, Math.min(14000, text.length * 95 + 1800))
                requestNavFocus(c, timeoutMs)
                val uttId = "stradaos_nav_" + (++speakSeq)
                curUttId = uttId
                val t = tts ?: return
                if (Build.VERSION.SDK_INT >= 21) {
                    t.speak(text, TextToSpeech.QUEUE_FLUSH, null, uttId)
                } else {
                    val params = HashMap<String, String>(1)
                    params[TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID] = uttId
                    t.speak(text, TextToSpeech.QUEUE_FLUSH, params)
                }
            } catch (ignored: Throwable) {
            }
        }

        @JvmStatic
        fun shutdownTts() {
            ttsReady = false
            abandonNavFocus()
            val t = tts
            if (t != null) {
                try {
                    t.stop()
                    t.shutdown()
                } catch (ignored: Throwable) {
                }
                tts = null
            }
        }

        private fun shortErr(e: Throwable): String {
            val m = e.message.toString()
            if (e is java.net.UnknownHostException) return I18n.t("sin internet / DNS")
            if (e is java.net.SocketTimeoutException) return I18n.t("tiempo agotado")
            if (m.startsWith("HTTP")) return m
            return e.javaClass.simpleName
        }
    }

    // ───────────────────────── ícono vectorial de maniobra y carriles ─────────────────────────

    class ManeuverView(c: Context) : View(c) {
        private var icon = 0
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()

        init {
            p.color = Color.WHITE
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeJoin = Paint.Join.ROUND
        }

        fun setIcon(ic: Int) {
            if (icon == ic) return
            icon = ic
            invalidate()
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0 || h <= 0) return
            val u = Math.min(w, h) / 24f
            p.strokeWidth = 2.6f * u
            path.reset()

            if (icon == 9) {
                // destino: pin
                p.style = Paint.Style.STROKE
                c.drawCircle(w / 2f, 9.5f * u, 4.5f * u, p)
                path.moveTo(w / 2f, 14f * u)
                path.lineTo(w / 2f, 20f * u)
                c.drawPath(path, p)
                p.style = Paint.Style.FILL
                c.drawCircle(w / 2f, 9.5f * u, 1.8f * u, p)
                p.style = Paint.Style.STROKE
                return
            }

            if (icon == 8) {
                // rotonda
                c.drawCircle(w / 2f, 13f * u, 4.2f * u, p)
                path.moveTo(w / 2f, 20f * u)
                path.lineTo(w / 2f, 17.2f * u)
                path.moveTo(w / 2f + 3f * u, 10f * u)
                path.lineTo(17.5f * u, 5.5f * u)
                path.moveTo(13.5f * u, 5.5f * u)
                path.lineTo(17.5f * u, 5.5f * u)
                path.lineTo(17.5f * u, 9.5f * u)
                c.drawPath(path, p)
                return
            }

            if (icon == 4) {
                // retorno en U
                path.moveTo(8f * u, 20f * u)
                path.lineTo(8f * u, 9f * u)
                path.cubicTo(8f * u, 4.5f * u, 16f * u, 4.5f * u, 16f * u, 9f * u)
                path.lineTo(16f * u, 17f * u)
                path.moveTo(13f * u, 14f * u)
                path.lineTo(16f * u, 17.5f * u)
                path.lineTo(19f * u, 14f * u)
                c.drawPath(path, p)
                return
            }

            if (icon == 0) {
                // recto
                path.moveTo(12f * u, 20f * u)
                path.lineTo(12f * u, 5f * u)
                path.moveTo(7.5f * u, 9.5f * u)
                path.lineTo(12f * u, 5f * u)
                path.lineTo(16.5f * u, 9.5f * u)
                c.drawPath(path, p)
                return
            }

            val left = icon in 5..7
            val dir = if (left) -1f else 1f
            val mag = if (icon == 1 || icon == 7) 1 else if (icon == 2 || icon == 6) 2 else 3 // 1 suave, 2 90°, 3 cerrada

            if (mag == 1) {
                // giro suave (45°)
                path.moveTo(12f * u, 20f * u)
                path.lineTo(12f * u, 12.5f * u)
                val tx = (12f + dir * 5.5f) * u
                val ty = 6.5f * u
                path.lineTo(tx, ty)
                path.moveTo(tx - dir * 4f * u, ty)
                path.lineTo(tx, ty)
                path.lineTo(tx, ty + 4f * u)
            } else if (mag == 2) {
                // giro 90°
                val sx = (12f - dir * 3f) * u
                val tx = (12f + dir * 6f) * u
                path.moveTo(sx, 20f * u)
                path.lineTo(sx, 9.5f * u)
                path.lineTo(tx, 9.5f * u)
                path.moveTo(tx - dir * 3.8f * u, 5.7f * u)
                path.lineTo(tx, 9.5f * u)
                path.lineTo(tx - dir * 3.8f * u, 13.3f * u)
            } else {
                // giro cerrado (135°)
                val sx = (12f - dir * 3.5f) * u
                val tx = (12f + dir * 5.5f) * u
                path.moveTo(sx, 20f * u)
                path.lineTo(sx, 7.5f * u)
                path.lineTo(tx, 14f * u)
                path.moveTo(tx - dir * 4f * u, 14f * u)
                path.lineTo(tx, 14f * u)
                path.lineTo(tx, 10f * u)
            }
            c.drawPath(path, p)
        }
    }

    /** Tira compacta de carriles recomendados según OSRM intersections[].lanes. */
    class LaneStripView(c: Context) : View(c) {
        private var lanes: IntArray? = null
        private var activeCol = 0xFFFFFFFF.toInt()
        private var dimCol = 0x55FFFFFF
        private var pillBg = 0x28FFFFFF
        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val bgP = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        private val box = RectF()

        init {
            p.style = Paint.Style.STROKE
            p.strokeCap = Paint.Cap.ROUND
            p.strokeJoin = Paint.Join.ROUND
            bgP.style = Paint.Style.FILL
        }

        fun setLanes(l: IntArray?) {
            if (Arrays.equals(lanes, l)) return
            lanes = l
            invalidate()
        }

        fun setColors(active: Int, dim: Int, pill: Int) {
            activeCol = active
            dimCol = dim
            pillBg = pill
            invalidate()
        }

        override fun onDraw(c: Canvas) {
            val l = lanes
            if (l == null || l.isEmpty()) return
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0 || h <= 0) return
            val n = l.size
            val cw = Math.min(h * 1.15f, w / n)
            val totalW = cw * n
            val startX = (w - totalW) * 0.5f
            val u = Math.min(cw, h) / 20f
            p.strokeWidth = Math.max(1.5f, 1.9f * u)

            for (i in 0 until n) {
                val mask = l[i]
                val valid = (mask and LANE_VALID) != 0
                val cx = startX + i * cw + cw * 0.5f
                val cy = h * 0.5f
                if (valid) {
                    box.set(startX + i * cw + 1.5f * u, 1.5f * u, startX + (i + 1) * cw - 1.5f * u, h - 1.5f * u)
                    bgP.color = pillBg
                    c.drawRoundRect(box, 4f * u, 4f * u, bgP)
                }
                p.color = if (valid) activeCol else dimCol
                drawLaneGlyph(c, cx, cy, u, mask)
            }
        }

        private fun drawLaneGlyph(c: Canvas, cx: Float, cy: Float, u: Float, mask: Int) {
            val bot = cy + 6.5f * u
            val top = cy - 6.5f * u
            if ((mask and LANE_STRAIGHT) != 0) {
                path.reset()
                path.moveTo(cx, bot)
                path.lineTo(cx, top)
                path.moveTo(cx - 2.6f * u, top + 2.8f * u)
                path.lineTo(cx, top)
                path.lineTo(cx + 2.6f * u, top + 2.8f * u)
                c.drawPath(path, p)
            }
            if ((mask and (LANE_LEFT or LANE_SLIGHT_LEFT or LANE_SHARP_LEFT)) != 0) {
                val dx = if ((mask and LANE_SLIGHT_LEFT) != 0) -3.8f else -5.2f
                val ty = if ((mask and LANE_SHARP_LEFT) != 0) cy + 0.5f * u else if ((mask and LANE_SLIGHT_LEFT) != 0) top + 1f * u else cy - 1f * u
                path.reset()
                path.moveTo(cx, bot)
                path.lineTo(cx, cy)
                path.lineTo(cx + dx * u, ty)
                path.moveTo(cx + (dx + 2.2f) * u, ty - 1.5f * u)
                path.lineTo(cx + dx * u, ty)
                path.lineTo(cx + (dx + 1.8f) * u, ty + 2.4f * u)
                c.drawPath(path, p)
            }
            if ((mask and (LANE_RIGHT or LANE_SLIGHT_RIGHT or LANE_SHARP_RIGHT)) != 0) {
                val dx = if ((mask and LANE_SLIGHT_RIGHT) != 0) 3.8f else 5.2f
                val ty = if ((mask and LANE_SHARP_RIGHT) != 0) cy + 0.5f * u else if ((mask and LANE_SLIGHT_RIGHT) != 0) top + 1f * u else cy - 1f * u
                path.reset()
                path.moveTo(cx, bot)
                path.lineTo(cx, cy)
                path.lineTo(cx + dx * u, ty)
                path.moveTo(cx + (dx - 2.2f) * u, ty - 1.5f * u)
                path.lineTo(cx + dx * u, ty)
                path.lineTo(cx + (dx - 1.8f) * u, ty + 2.4f * u)
                c.drawPath(path, p)
            }
            if ((mask and LANE_UTURN) != 0) {
                path.reset()
                path.moveTo(cx + 2.2f * u, bot)
                path.lineTo(cx + 2.2f * u, cy - 2.5f * u)
                path.lineTo(cx - 2.8f * u, cy - 2.5f * u)
                path.lineTo(cx - 2.8f * u, bot - 1.5f * u)
                path.moveTo(cx - 4.5f * u, bot - 3.5f * u)
                path.lineTo(cx - 2.8f * u, bot - 1.5f * u)
                path.lineTo(cx - 1.1f * u, bot - 3.5f * u)
                c.drawPath(path, p)
            }
        }
    }
}
