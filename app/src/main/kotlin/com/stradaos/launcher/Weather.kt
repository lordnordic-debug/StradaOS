package com.stradaos.launcher

import android.content.Context
import android.content.SharedPreferences
import android.location.Address
import android.location.Geocoder
import org.json.JSONArray
import org.json.JSONObject
import java.util.ArrayList
import java.util.Locale

/** Clima actual (Open-Meteo, sin clave) y nombre de la ciudad. */
object Weather {

    class Now {
        @JvmField
        var temp = 0.0
        @JvmField
        var code = 0
        @JvmField
        var day = true
        @JvmField
        var city: String? = null
        @JvmField
        var unit = "C"
        // 2.18: detalle (si Open-Meteo no lo manda, quedan vacíos y el inicio muestra solo lo de antes)
        @JvmField
        var feels = Double.NaN
        @JvmField
        var wind = Double.NaN
        @JvmField
        var humidity = -1
        @JvmField
        var windUnit = "km/h"
        @JvmField
        val hours: MutableList<Hour> = ArrayList()   // próximas 12 horas desde la actual
        @JvmField
        val days: MutableList<Day> = ArrayList()      // hoy y los 4 días siguientes
        /** 2.30 (#46): si viene del pronóstico guardado (sin internet), cuándo se descargó (ms); 0 = recién descargado. */
        @JvmField
        var cachedAt = 0L

        fun today(): Day? = if (days.isEmpty()) null else days[0]
    }

    class Hour {
        @JvmField var hour = 0
        @JvmField var temp = 0.0
        @JvmField var code = 0
        @JvmField var rain = -1
        @JvmField var day = true
    }

    class Day {
        @JvmField var date: String? = null
        @JvmField var hi = 0.0
        @JvmField var lo = 0.0
        @JvmField var code = 0
        @JvmField var rain = -1
    }

    interface Listener {
        fun onWeather(n: Now?, error: String?)
    }

    @JvmField
    var lastError = "—"

    /** Se ejecuta en un hilo aparte; el resultado llega por el listener (en ese mismo hilo). */
    @JvmStatic
    fun fetch(c: Context, lat: Double, lon: Double, l: Listener) {
        Thread(Runnable {
            val p = c.getSharedPreferences("launcher", 0)
            val f = "F" == p.getString("temp_unit", "C")
            var n: Now? = null
            for (scheme in if (Canal.PLAY) arrayOf("https://") else arrayOf("https://", "http://")) {   // Play (Android 6+): solo cifrado
                // sin cifrar (solo si falla https, en Android 4.x) se envía la posición redondeada a ~10 km
                val plain = scheme.startsWith("http:")
                val q = String.format(Locale.US,
                    "api.open-meteo.com/v1/forecast?latitude=%s&longitude=%s&current=temperature_2m,weather_code,is_day,apparent_temperature,relative_humidity_2m,wind_speed_10m"
                        + "&hourly=temperature_2m,weather_code,precipitation_probability,is_day"
                        + "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max&forecast_days=5&timezone=auto%s",
                    coord(lat, plain), coord(lon, plain), if (f) "&temperature_unit=fahrenheit&wind_speed_unit=mph" else "")
                try {
                    val body = String(Net.get(scheme + q, 10000), Charsets.UTF_8)
                    val root = JSONObject(body)
                    val cur = root.getJSONObject("current")
                    val now = Now()
                    now.temp = cur.getDouble("temperature_2m")
                    now.code = cur.optInt("weather_code", 0)
                    now.day = cur.optInt("is_day", 1) == 1
                    now.unit = if (f) "F" else "C"
                    now.windUnit = if (f) "mph" else "km/h"
                    try {
                        parseDetail(root, cur, now)
                    } catch (ignored: Throwable) {
                    }
                    save(c, root, lat, lon, f)
                    n = now
                    break
                } catch (e: Throwable) {
                    lastError = e.toString()
                }
            }
            if (n == null) n = fromCache(c, lat, lon, f)   // sin internet: el último pronóstico guardado
            val result = n
            if (result == null) {
                l.onWeather(null, lastError)
            } else {
                result.city = city(c, lat, lon)
                l.onWeather(result, null)
            }
        }).start()
    }

    // ── 2.30 (#46): pronóstico guardado para cuando no hay internet ──
    const val CACHE = "weather_cache.json"
    const val CACHE_MAX_MS = 5L * 24 * 3600 * 1000   // el pronóstico cubre 5 días

    /** Guarda la respuesta completa de Open-Meteo (5 días, hora por hora). Si falla, no pasa nada. */
    @JvmStatic
    fun save(c: Context, root: JSONObject, lat: Double, lon: Double, f: Boolean) {
        try {
            val w = JSONObject()
            w.put("at", System.currentTimeMillis())
            w.put("lat", lat)
            w.put("lon", lon)
            w.put("f", f)
            w.put("data", root)
            val o = c.openFileOutput(CACHE, 0)
            try {
                o.write(w.toString().toByteArray(Charsets.UTF_8))
            } finally {
                o.close()
            }
        } catch (ignored: Throwable) {
        }
    }

    /**
     * Sin internet: arma el clima de esta hora con el pronóstico guardado, si es de los últimos 5 días, de la misma unidad
     * y de menos de ~100 km de aquí. La hora se toma del reloj con el huso del pronóstico. null si no sirve.
     */
    @JvmStatic
    fun fromCache(c: Context, lat: Double, lon: Double, f: Boolean): Now? {
        try {
            val input = c.openFileInput(CACHE)
            val bo = java.io.ByteArrayOutputStream()
            try {
                val b = ByteArray(8192)
                var r = input.read(b)
                while (r > 0) {
                    bo.write(b, 0, r)
                    r = input.read(b)
                }
            } finally {
                input.close()
            }
            val w = JSONObject(String(bo.toByteArray(), Charsets.UTF_8))
            val at = w.getLong("at")
            val now = System.currentTimeMillis()
            if (now < at || now - at > CACHE_MAX_MS) return null
            if (w.optBoolean("f", false) != f) return null
            if (Math.abs(w.getDouble("lat") - lat) > 1 || Math.abs(w.getDouble("lon") - lon) > 1) return null
            val root = w.getJSONObject("data")
            val off = root.optLong("utc_offset_seconds", 0) * 1000L
            val fmt = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH", Locale.US)
            fmt.timeZone = java.util.TimeZone.getTimeZone("UTC")
            val key = fmt.format(java.util.Date(now + off))   // «2026-11-21T14», hora local del pronóstico
            val hr = root.getJSONObject("hourly")
            val t = hr.getJSONArray("time")
            val te = hr.getJSONArray("temperature_2m")
            val wc = hr.optJSONArray("weather_code")
            val dy = hr.optJSONArray("is_day")
            var i = -1
            for (k in 0 until t.length()) if (t.getString(k).startsWith(key)) {
                i = k
                break
            }
            if (i < 0 || te.isNull(i)) return null
            val cur = JSONObject()
            cur.put("time", key + ":00")
            cur.put("temperature_2m", te.getDouble(i))
            val n = Now()
            n.temp = te.getDouble(i)
            n.code = if (wc != null) wc.optInt(i, 0) else 0
            n.day = dy == null || dy.optInt(i, 1) == 1
            n.unit = if (f) "F" else "C"
            n.windUnit = if (f) "mph" else "km/h"
            n.cachedAt = at
            parseDetail(root, cur, n)   // sensación, humedad y viento quedan vacíos: no vienen por hora
            return n
        } catch (e: Throwable) {
            return null
        }
    }

    /** Sensación, humedad, viento, próximas horas y días. Cualquier dato que falte se deja vacío. */
    @JvmStatic
    @Throws(Exception::class)
    fun parseDetail(root: JSONObject, cur: JSONObject, n: Now) {
        n.feels = cur.optDouble("apparent_temperature", Double.NaN)
        n.humidity = if (cur.has("relative_humidity_2m")) Math.round(cur.optDouble("relative_humidity_2m", -1.0)).toInt() else -1
        n.wind = cur.optDouble("wind_speed_10m", Double.NaN)
        val nowStr = cur.optString("time", "")
        val hr = root.optJSONObject("hourly")
        if (hr != null) {
            val t = hr.getJSONArray("time")
            val te = hr.getJSONArray("temperature_2m")
            val wc = hr.optJSONArray("weather_code")
            val pr = hr.optJSONArray("precipitation_probability")
            val dy = hr.optJSONArray("is_day")
            val key = if (nowStr.length >= 13) nowStr.substring(0, 13) else ""   // «2026-11-12T14»
            var start = 0
            for (i in 0 until t.length()) if (t.getString(i).compareTo(key) >= 0) {
                start = i
                break
            }
            var i = start
            while (i < t.length() && n.hours.size < 12) {
                if (!te.isNull(i)) {
                    val h = Hour()
                    val ts = t.getString(i)
                    h.hour = if (ts.length >= 13) ts.substring(11, 13).toInt() else 0
                    h.temp = te.getDouble(i)
                    h.code = if (wc != null) wc.optInt(i, 0) else 0
                    h.rain = if (pr != null && !pr.isNull(i)) pr.optInt(i, -1) else -1
                    h.day = dy == null || dy.optInt(i, 1) == 1
                    n.hours.add(h)
                }
                i++
            }
        }
        val d = root.optJSONObject("daily")
        if (d != null) {
            val t = d.getJSONArray("time")
            val hi = d.getJSONArray("temperature_2m_max")
            val lo = d.getJSONArray("temperature_2m_min")
            val wc = d.optJSONArray("weather_code")
            val pr = d.optJSONArray("precipitation_probability_max")
            var i = 0
            while (i < t.length() && n.days.size < 5) {
                if (!hi.isNull(i) && !lo.isNull(i)) {
                    if (nowStr.length < 10 || t.getString(i).compareTo(nowStr.substring(0, 10)) >= 0) {   // días ya pasados (pronóstico guardado)
                        val x = Day()
                        x.date = t.getString(i)
                        x.hi = hi.getDouble(i)
                        x.lo = lo.getDouble(i)
                        x.code = if (wc != null) wc.optInt(i, 0) else 0
                        x.rain = if (pr != null && !pr.isNull(i)) pr.optInt(i, -1) else -1
                        n.days.add(x)
                    }
                }
                i++
            }
        }
    }

    /** Coordenada para la URL: 4 decimales por https; 1 decimal (~10 km) si la conexión va sin cifrar. */
    @JvmStatic
    fun coord(v: Double, plain: Boolean): String {
        return String.format(Locale.US, if (plain) "%.1f" else "%.4f", v)
    }

    /** Ciudad: la escrita por el usuario, la guardada para esa zona, Geocoder o BigDataCloud. */
    @JvmStatic
    fun city(c: Context, lat: Double, lon: Double): String? {
        val p = c.getSharedPreferences("launcher", 0)
        val manual = (p.getString("city_manual", "") ?: "").trim()
        if (manual.isNotEmpty()) return manual
        val key = String.format(Locale.US, "%.2f,%.2f", lat, lon)
        if (key == p.getString("city_key", "")) return p.getString("city_name", null)
        var name: String? = null
        try {
            if (Geocoder.isPresent()) {
                val a: MutableList<Address>? = Geocoder(c, Locale(I18n.lang)).getFromLocation(lat, lon, 1)
                if (a != null && a.isNotEmpty()) {
                    name = a[0].locality
                    if (name == null) name = a[0].subAdminArea
                }
            }
        } catch (ignored: Throwable) {
        }
        if (name == null) {
            for (scheme in if (Canal.PLAY) arrayOf("https://") else arrayOf("https://", "http://")) {   // Play (Android 6+): solo cifrado
                val plain = scheme.startsWith("http:")
                val q = String.format(Locale.US,
                    "api.bigdatacloud.net/data/reverse-geocode-client?latitude=%s&longitude=%s&localityLanguage=%s",
                    coord(lat, plain), coord(lon, plain), I18n.lang)
                try {
                    val o = JSONObject(String(Net.get(scheme + q, 8000), Charsets.UTF_8))
                    var nm = o.optString("city", "")
                    if (nm.isEmpty()) nm = o.optString("locality", "")
                    name = if (nm.isEmpty()) null else nm
                    if (name != null) break
                } catch (ignored: Throwable) {
                }
            }
        }
        if (name != null) p.edit().putString("city_key", key).putString("city_name", name).apply()
        return name
    }

    /** Código WMO → ícono. */
    @JvmStatic
    fun icon(code: Int, day: Boolean): String {
        if (code == 0) return if (day) "wb_sunny" else "nights_stay"
        if (code <= 2) return if (day) "filter_drama" else "nights_stay"
        if (code == 3) return "cloud"
        if (code == 45 || code == 48) return "dehaze"
        if ((code in 51..67) || (code in 80..82)) return "umbrella"
        if ((code in 71..77) || code == 85 || code == 86) return "ac_unit"
        if (code >= 95) return "thunderstorm"
        return "cloud"
    }

    @JvmStatic
    fun describe(code: Int): String {
        if (code == 0) return "Despejado"
        if (code <= 2) return "Parcialmente nublado"
        if (code == 3) return "Nublado"
        if (code == 45 || code == 48) return "Niebla"
        if (code in 51..57) return "Llovizna"
        if ((code in 61..67) || (code in 80..82)) return "Lluvia"
        if ((code in 71..77) || code == 85 || code == 86) return "Nieve"
        if (code >= 95) return "Tormenta"
        return ""
    }
}
