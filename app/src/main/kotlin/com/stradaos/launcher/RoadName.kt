package com.stradaos.launcher

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.util.LinkedHashMap
import java.util.Locale

/**
 * 2.43 (#85, RGalindo2004): nombre de la vía por la que va el carro, para la etiqueta debajo de la flecha del mapa
 * (como en Waze), también sin ruta.
 *
 * Con el mapa sin conexión (.map) y el carro dentro de él, se lee del archivo (OfflineMap.roadNameAt): no gasta
 * internet y responde al momento. Si no, se le pregunta a Photon (el mismo servicio de la búsqueda), con calma para no
 * abusar del servicio gratuito: como mucho una consulta cada 12 s y solo tras moverse 60 m; lo ya preguntado se
 * recuerda por zonas de ~50 m y, si una consulta falla, se espera un minuto. Todo en un hilo aparte; el mapa lee
 * [current] al dibujar.
 */
object RoadName {
    @Volatile
    private var name: String? = null

    @Volatile
    private var nameLat = Double.NaN

    @Volatile
    private var nameLon = 0.0

    @Volatile
    private var busy = false

    @Volatile
    private var fromFile = false
    private var qLat = Double.NaN
    private var qLon = 0.0   // dónde fue la última consulta
    private var qBr = Float.NaN
    private var qAt = 0L
    private var failAt = 0L
    private var lastLat = Double.NaN
    private var lastLon = 0.0
    private val UI = Handler(Looper.getMainLooper())

    /** El mapa: para redibujar cuando llega un nombre nuevo. */
    @JvmField
    var onChange: Runnable? = null

    private val cache = object : LinkedHashMap<Long, String>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, String>?): Boolean = size > 300
    }

    /** Nombre para mostrar ahora (null = nada): se olvida si el carro ya se alejó mucho de donde se supo. */
    @JvmStatic
    fun current(): String? {
        val d = demoName
        if (d != null) return d
        val n = name
        if (n == null || lastLat.isNaN() || nameLat.isNaN()) return null
        val far = if (fromFile) 80.0 else 350.0
        return if (OfflineMap.distM(nameLat, nameLon, lastLat, lastLon) > far) null else n
    }

    @Volatile
    private var demoName: String? = null

    /** Pruebas (calle-demo): un nombre fijo; null vuelve a lo normal. */
    @JvmStatic
    fun demo(n: String?, lat: Double, lon: Double) {
        demoName = n
        if (n == null) clear()
    }

    @JvmStatic
    fun clear() {
        name = null
        nameLat = Double.NaN
        qLat = Double.NaN
        qAt = 0
    }

    /** Cada lectura del GPS (Main.feedMap). br = rumbo en grados o NaN si va despacio. */
    @JvmStatic
    fun update(c: Context, lat: Double, lon: Double, br: Float) {
        lastLat = lat
        lastLon = lon
        if (busy) return
        val now = SystemClock.uptimeMillis()
        val fm = LiveMapView.fileMap
        val file = fm != null && fm.contains(lat, lon)
        val moved = if (qLat.isNaN()) Double.MAX_VALUE else OfflineMap.distM(qLat, qLon, lat, lon)
        if (file) {
            val turned = !br.isNaN() && !qBr.isNaN() && Math.abs(((br - qBr) % 360 + 540) % 360 - 180) > 35
            if (now - qAt < 1500 || (moved < 12 && !turned && fromFile)) return
        } else {
            if (now - failAt < 60000) return
            val key = cell(lat, lon)
            var hit: String? = null
            var has = false
            synchronized(cache) {
                has = cache.containsKey(key)
                hit = if (has) cache[key] else null
            }
            if (has) {
                if (moved >= 25 || fromFile) {
                    qLat = lat
                    qLon = lon
                    qBr = br
                    set(hit, lat, lon, false)
                }
                return
            }
            if (now - qAt < 12000 || moved < 60) return
            if (!Nav.hasNetwork(c) || LiveMapView.isOffline()) return
        }
        qLat = lat
        qLon = lon
        qBr = br
        qAt = now
        busy = true
        val app = c.applicationContext
        Thread(Runnable {
            var n: String? = null
            var ok = true
            try {
                if (file) n = fm?.roadNameAt(lat, lon, br)
                else {
                    n = photon(app, lat, lon)
                    synchronized(cache) { cache[cell(lat, lon)] = n ?: "" }
                }
            } catch (e: Throwable) {
                ok = false
                if (!file) failAt = SystemClock.uptimeMillis()
                android.util.Log.w("StradaMapa", "nombre de la calle: " + e)
            }
            if (ok) android.util.Log.i("StradaMapa", "calle " + (if (file) "(archivo)" else "(Photon)") + ": " + n)
            val fn = n
            val fok = ok
            UI.post {
                busy = false
                if (fok) set(if (fn == null || fn.isEmpty()) null else fn, lat, lon, file)
            }
        }, "StradaCalle").start()
    }

    private fun set(n: String?, lat: Double, lon: Double, file: Boolean) {
        var nm = n
        if (nm != null && nm.isEmpty()) nm = null
        val changed = nm != null && nm != name
        // sin nombre aquí: se deja el anterior hasta que current() lo olvide por distancia (evita parpadeos en los cruces)
        if (nm != null) {
            name = nm
            nameLat = lat
            nameLon = lon
            fromFile = file
        }
        if (changed) onChange?.run()
    }

    /** Zona de ~55 m (1/2000 de grado) para recordar lo ya preguntado. */
    private fun cell(lat: Double, lon: Double): Long {
        return Math.round(lat * 2000) * 1000003L + Math.round(lon * 2000)
    }

    /** Photon: la calle más cercana (capa «street», hasta 60 m); si no hay, la calle de la dirección más cercana. */
    @Volatile
    private var noLayer = false   // el servidor no entendió «layer=street»: se pregunta sin él

    @Throws(Exception::class)
    private fun photon(c: Context, lat: Double, lon: Double): String? {
        val base = String.format(Locale.US, "https://photon.komoot.io/reverse?lat=%.5f&lon=%.5f&limit=1", lat, lon)
        var n: String? = null
        if (!noLayer) {
            try {
                n = pick(String(Nav.navGet(c, base + "&radius=0.06&layer=street", 8000), Charsets.UTF_8))
            } catch (e: Exception) {
                noLayer = true
                android.util.Log.w("StradaMapa", "Photon sin «layer»: " + e)
            }
        }
        if (n == null) n = pick(String(Nav.navGet(c, base + "&radius=0.06", 8000), Charsets.UTF_8))
        return n
    }

    @Throws(Exception::class)
    private fun pick(raw: String): String? {
        val fs: JSONArray = JSONObject(raw).optJSONArray("features") ?: return null
        if (fs.length() == 0) return null
        val p: JSONObject = fs.getJSONObject(0).optJSONObject("properties") ?: return null
        var n = if ("highway" == p.optString("osm_key") || "street" == p.optString("type")) p.optString("name", "") else ""
        if (n.trim().isEmpty()) n = p.optString("street", "")
        n = n.trim()
        return if (n.isEmpty()) null else n
    }
}
