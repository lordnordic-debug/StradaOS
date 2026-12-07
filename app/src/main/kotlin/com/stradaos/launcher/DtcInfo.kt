package com.stradaos.launcher

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.util.Locale

/**
 * Qué significa un código de falla (P0711, P0300…), en tres capas:
 * 1. Sin internet: la tabla en español de los códigos más comunes (assets/obd/dtc_es.tsv, con gravedad y qué hacer)
 *    y la lista genérica SAE en inglés (assets/obd/dtc_en.tsv, ~2100 códigos P0/P2/P3).
 * 2. Con internet y una API key (Ajustes del vehículo): una IA lo explica para ese auto en el idioma de StradaOS.
 * 3. La respuesta de la IA se guarda en el equipo: la próxima vez sale aunque no haya señal (en la montaña).
 *
 * La IA solo recibe el código, su descripción genérica, el auto que el usuario escribió y los datos del motor en
 * ese momento. Nunca la ubicación.
 */
class DtcInfo {

    class Entry {
        @JvmField var code: String? = null
        @JvmField var es: String? = null
        @JvmField var advice: String? = null
        @JvmField var en: String? = null
        /** 1 = se puede seguir, 2 = revisar pronto, 3 = detenerse o taller ya; 0 = no se sabe */
        @JvmField var severity = 0
        /** explicación guardada de la IA (o null) */
        @JvmField var ai: String? = null
    }

    fun interface AiCb {
        fun on(text: String?, error: String?)
    }

    companion object {
        private var es: HashMap<String, Array<String>>? = null
        private var en: HashMap<String, String>? = null
        private var cacheObj: JSONObject? = null
        private val asking = HashSet<String>()

        @JvmStatic
        @Synchronized
        private fun load(c: Context) {
            if (es != null) return
            val esMap = HashMap<String, Array<String>>()
            val enMap = HashMap<String, String>()
            for (line in lines(c, "obd/dtc_es.tsv")) {
                val p = line.split('\t')
                if (p.size >= 4) esMap[p[0]] = arrayOf(p[1], p[2], p[3])
            }
            for (line in lines(c, "obd/dtc_en.tsv")) {
                val t = line.indexOf('\t')
                if (t == 5) enMap[line.substring(0, 5)] = line.substring(6)
            }
            es = esMap
            en = enMap
        }

        private fun lines(c: Context, asset: String): List<String> {
            val out = ArrayList<String>()
            try {
                val r = BufferedReader(InputStreamReader(c.assets.open(asset), "UTF-8"))
                while (true) {
                    val l = r.readLine() ?: break
                    if (l.isNotEmpty() && l[0] != '#') out.add(l)
                }
                r.close()
            } catch (_: Throwable) {
            }
            return out
        }

        @JvmStatic
        fun get(c: Context, code: String): Entry {
            load(c)
            val e = Entry()
            e.code = code
            val s = es?.get(code)
            if (s != null) {
                e.severity = Integer.parseInt(s[0])
                // la tabla propia está escrita en español y traducida en assets/i18n; si un idioma no la tiene,
                // se usa la descripción SAE en inglés (y la IA, si hay). «es» = la explicación en el idioma de ahora.
                if (I18n.has(s[1])) {
                    e.es = I18n.t(s[1])
                    e.advice = I18n.t(s[2])
                }
            }
            e.en = en?.get(code)
            e.ai = cached(c, code)
            return e
        }

        /** Sistema del auto según la forma del código (SAE J2012), para cuando no hay más información. */
        @JvmStatic
        fun system(code: String?): String {
            if (code == null || code.length < 5) return ""
            val k = code[0]
            val d1 = code[1]
            val d2 = code[2]
            val maker = d1 == '1' || (k == 'P' && d1 == '3')
            val fam = when (k) {
                'B' -> "Carrocería (airbag, cinturones, luces, cierre…)"
                'C' -> "Chasis (frenos ABS, dirección, suspensión, 4x4)"
                'U' -> "Comunicación entre computadores del auto"
                else -> null
            }
            val family = fam ?: when (d2) {
                '0', '1', '2' -> "Motor: mezcla de aire y combustible"
                '3' -> "Motor: encendido y fallas de encendido"
                '4' -> "Control de emisiones"
                '5' -> "Velocidad, ralentí y entradas auxiliares"
                '6' -> "Computador del motor y sus salidas"
                '7', '8', '9' -> "Caja de cambios"
                else -> "Motor o caja (sistema híbrido u otro)"
            }
            return I18n.t(family) + (if (maker) " · " + I18n.t("código propio de la marca") else "")
        }

        // ── IA ──

        /** Proveedores: id, nombre, dirección de la API, modelo por defecto ("" = el usuario lo elige de la lista). */
        @JvmField
        val PRESETS: Array<Array<String>> = arrayOf(
            arrayOf("anthropic", "Claude (Anthropic)", "https://api.anthropic.com/v1", "claude-opus-5-5"),
            arrayOf("groq", "Groq", "https://api.groq.com/openai/v1", "openai/gpt-oss-120b"),
            arrayOf("openai", "OpenAI", "https://api.openai.com/v1", ""),
            arrayOf("gemini", "Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", ""),
            arrayOf("openrouter", "OpenRouter", "https://openrouter.ai/api/v1", ""),
            arrayOf("custom", "Otra compatible con OpenAI", "", "")
        )

        @JvmStatic
        fun preset(c: Context): Array<String> {
            val id = Obd.prefs(c).getString("ai_preset", "anthropic")
            for (p in PRESETS) if (p[0] == id) return p
            return PRESETS[0]
        }

        @JvmStatic
        fun anthropic(c: Context): Boolean = "anthropic" == preset(c)[0]

        @JvmStatic
        fun baseUrl(c: Context): String {
            val p = preset(c)
            val u = if ("custom" == p[0]) (Obd.prefs(c).getString("ai_url", "") ?: "").trim() else p[2]
            return if (u.endsWith("/")) u.substring(0, u.length - 1) else u
        }

        @JvmStatic
        fun model(c: Context): String {
            val m = (Obd.prefs(c).getString("ai_model", "") ?: "").trim()
            return if (m.isNotEmpty()) m else preset(c)[3]
        }

        @JvmStatic
        fun aiReady(c: Context): Boolean {
            val p = Obd.prefs(c)
            return (p.getString("ai_key", "") ?: "").trim().isNotEmpty()
        }

        private fun cacheFile(c: Context): File = File(c.filesDir, "obd_ai_cache.json")

        @Synchronized
        private fun cache(c: Context): JSONObject {
            val cached = cacheObj
            if (cached != null) return cached
            val obj = try {
                val inp = FileInputStream(cacheFile(c))
                val b = ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var n = inp.read(buf)
                while (n > 0) {
                    b.write(buf, 0, n)
                    n = inp.read(buf)
                }
                inp.close()
                JSONObject(String(b.toByteArray(), Charsets.UTF_8))
            } catch (_: Throwable) {
                JSONObject()
            }
            cacheObj = obj
            return obj
        }

        private fun key(c: Context, code: String): String =
            I18n.lang + "|" + (Obd.prefs(c).getString("obd_vehicle", "") ?: "").trim().lowercase(Locale.US) + "|" + code

        @JvmStatic
        @Synchronized
        fun cached(c: Context, code: String): String? {
            val v = cache(c).optString(key(c, code), "")
            return if (v.isNotEmpty()) v else null
        }

        @Synchronized
        private fun store(c: Context, code: String, text: String) {
            try {
                cache(c).put(key(c, code), text)
                val o = FileOutputStream(cacheFile(c))
                o.write(cache(c).toString().toByteArray(Charsets.UTF_8))
                o.close()
            } catch (_: Throwable) {
            }
        }

        /** Código nuevo con la IA configurada: se pide la explicación en segundo plano para tenerla lista (y guardada). */
        @JvmStatic
        fun autoExplain(c: Context, code: String) {
            if (!aiReady(c) || cached(c, code) != null) return
            explain(c, code) { text, _ ->
                if (text != null) Obd.log("IA explicó $code")
            }
        }

        /** Pide la explicación a la IA. El callback llega en el hilo principal. */
        @JvmStatic
        fun explain(c: Context, code: String, cb: AiCb) {
            synchronized(asking) { if (!asking.add(code)) return }
            val ui = Handler(Looper.getMainLooper())
            Thread(Runnable {
                var text: String? = null
                var err: String? = null
                try {
                    val t = ask(c, prompt(c, code))
                    store(c, code, t)
                    text = t
                } catch (t: Throwable) {
                    err = t.message ?: t.toString()
                } finally {
                    synchronized(asking) { asking.remove(code) }
                }
                val ft = text
                val fe = err
                ui.post { cb.on(ft, fe) }
            }, "StradaIA").start()
        }

        private fun prompt(c: Context, code: String): String {
            val e = get(c, code)
            val vehicle = (Obd.prefs(c).getString("obd_vehicle", "") ?: "").trim()
            // El VIN identifica el auto de forma única: solo se envía si el usuario lo activa en ⚙ → Inteligencia artificial.
            val sendVin = Obd.prefs(c).getBoolean("obd_ai_vin", false)
            val live = StringBuilder()
            for (s in Obd.ALL) if (s.has()) live.append(I18n.t(s.label)).append(' ').append(s.text()).append(' ').append(s.unit).append("; ")
            return "Vehículo: " + (if (vehicle.isNotEmpty()) vehicle else "no indicado") +
                (if (sendVin && Obd.vin != null) " (VIN " + Obd.vin + ")" else "") + "\n" +
                "Código de falla OBD-II: " + code +
                (if (Obd.pending.contains(code) && !Obd.dtcs.contains(code)) " (pendiente, aún no confirmado)" else "") + "\n" +
                "Descripción genérica: " + (e.en ?: e.es ?: "desconocida (" + system(code) + ")") + "\n" +
                "Luz del motor encendida: " + (if (Obd.mil) "sí" else "no") + "\n" +
                (if (live.isNotEmpty()) "Datos del motor ahora: $live\n" else "")
        }

        private fun systemPrompt(): String {
            val lang = I18n.NAMES[Math.max(0, I18n.CODES.indexOf(I18n.lang))]
            return "Eres un mecánico automotriz que ayuda a un conductor por la pantalla de su auto. El conductor puede estar " +
                "en carretera o en la montaña, lejos de un taller. Explica el código de falla para ese vehículo en particular " +
                "(si conoces fallas típicas de ese modelo y motor, menciónalas). Responde en " + lang + ", en texto simple sin " +
                "markdown, en menos de 170 palabras, con este orden:\n" +
                "1. Primera línea: GRAVEDAD: SEGUIR / REVISAR PRONTO / DETENERSE, y en la misma línea una frase de qué hacer ahora.\n" +
                "2. Qué significa, en palabras simples.\n" +
                "3. Causas más probables, de la más común a la menos común.\n" +
                "4. Qué puede revisar el conductor sin herramientas, y qué necesita taller.\n" +
                "Si los datos del motor muestran algo preocupante, dilo. Si no estás seguro de algo propio de la marca, dilo."
        }

        /** Explica una alerta de sensor (temperatura, voltaje, mezcla…) con los datos del motor de ese momento. */
        @JvmStatic
        fun explainAlert(c: Context, title: String, cb: AiCb) {
            background(cb, object : Job {
                override fun run(): String {
                    val vehicle = (Obd.prefs(c).getString("obd_vehicle", "") ?: "").trim()
                    val live = StringBuilder()
                    for (s in Obd.ALL) if (s.has()) live.append(I18n.t(s.label)).append(' ').append(s.text()).append(' ').append(s.unit).append("; ")
                    val user = "Vehículo: " + (if (vehicle.isNotEmpty()) vehicle else "no indicado") + "\n" +
                        "Alerta del monitor: " + title + "\n" +
                        "Datos del motor ahora: " + live + "\n" +
                        "Códigos de falla guardados: " + codesText(c) + "\n"
                    return ask(c, alertPrompt(), user)
                }
            })
        }

        /** Códigos guardados con su descripción, para que la IA no los confunda. */
        private fun codesText(c: Context): String {
            if (Obd.dtcs.isEmpty()) return "ninguno"
            val b = StringBuilder()
            for (code in Obd.dtcs) {
                val e = get(c, code)
                b.append(code).append(" (").append(e.en ?: e.es ?: system(code)).append("); ")
            }
            return b.toString()
        }

        private fun alertPrompt(): String {
            val lang = I18n.NAMES[Math.max(0, I18n.CODES.indexOf(I18n.lang))]
            return "Eres un mecánico automotriz que ayuda a un conductor por la pantalla de su auto, quizás en la montaña y lejos " +
                "de un taller. El monitor OBD del auto mostró una alerta. Con los datos del motor, explica qué puede estar pasando " +
                "en ese vehículo. Responde en " + lang + ", en texto simple sin markdown, en menos de 150 palabras:\n" +
                "1. Primera línea: GRAVEDAD: SEGUIR / REVISAR PRONTO / DETENERSE, y qué hacer ahora mismo.\n" +
                "2. Qué indican los datos (relaciona los valores entre sí: temperatura, carga, RPM, voltaje, mezcla).\n" +
                "3. Causas probables y qué revisar al detenerse.\n" +
                "Si los datos son normales y parece una falsa alarma, dilo.\n" +
                "Ojo con la corrección de mezcla (fuel trim): positiva significa que el computador AGREGA combustible porque " +
                "detecta mezcla pobre (fuga de vacío, poca presión de combustible, MAF sucio); negativa, que lo quita por mezcla rica. " +
                "Usa la descripción de cada código tal como viene; no la cambies."
        }

        /** Prueba la IA con un código de ejemplo (P0711), sin guardar la respuesta. Devuelve el texto y los segundos. */
        @JvmStatic
        fun test(c: Context, cb: AiCb) {
            background(cb, object : Job {
                override fun run(): String {
                    val t0 = System.currentTimeMillis()
                    val text = ask(c, prompt(c, "P0711"))
                    return text + "\n\n(" + String.format(I18n.num, "%.1f", (System.currentTimeMillis() - t0) / 1000f) + " s · " + model(c) + ")"
                }
            })
        }

        /** Modelos de texto que ofrece el proveedor (para elegir sin escribir el nombre). Uno por línea. */
        @JvmStatic
        fun models(c: Context, cb: AiCb) {
            background(cb, object : Job {
                override fun run(): String {
                    val h = Net.open(baseUrl(c) + "/models", 30000)
                    auth(c, h)
                    try {
                        val code = h.responseCode
                        val resp = read(if (code >= 400) h.errorStream else h.inputStream)
                        if (code == 401 || code == 403) throw Exception(I18n.t("La API key no es válida"))
                        if (code >= 400) throw Exception("HTTP $code")
                        val data = JSONObject(resp).getJSONArray("data")
                        val ids = ArrayList<String>()
                        for (i in 0 until data.length()) {
                            val id = data.getJSONObject(i).optString("id")
                            // fuera los que no escriben texto: voz, transcripción, imágenes, embeddings, filtros
                            if (id.isEmpty() || NO_TEXT.matches(id)) continue
                            ids.add(if (id.startsWith("models/")) id.substring(7) else id)
                        }
                        java.util.Collections.sort(ids)
                        val b = StringBuilder()
                        for (id in ids) b.append(id).append('\n')
                        return b.toString().trim()
                    } finally {
                        h.disconnect()
                    }
                }
            })
        }

        private val NO_TEXT = Regex("(?i).*(whisper|tts|orpheus|guard|safeguard|embed|dall-e|image|audio|moderation|realtime|transcribe).*")

        private fun interface Job {
            fun run(): String
        }

        /** Corre una consulta de red en otro hilo y entrega el resultado (o el error) en el hilo principal. */
        private fun background(cb: AiCb, job: Job) {
            val ui = Handler(Looper.getMainLooper())
            Thread(Runnable {
                var text: String? = null
                var err: String? = null
                try {
                    text = job.run()
                } catch (t: Throwable) {
                    err = t.message ?: t.toString()
                }
                val ft = text
                val fe = err
                ui.post { cb.on(ft, fe) }
            }, "StradaIA").start()
        }

        private fun auth(c: Context, h: HttpURLConnection) {
            val apiKey = (Obd.prefs(c).getString("ai_key", "") ?: "").trim()
            if (anthropic(c)) {
                h.setRequestProperty("x-api-key", apiKey)
                h.setRequestProperty("anthropic-version", "2026-10-21")
            } else {
                h.setRequestProperty("Authorization", "Bearer " + apiKey)
            }
        }

        /** Llama al proveedor elegido: la API de mensajes de Claude o cualquier API compatible con OpenAI (Groq, Gemini…). */
        private fun ask(c: Context, user: String): String = ask(c, systemPrompt(), user)

        private fun ask(c: Context, system: String, user: String): String {
            Net.init(c)                                   // TLS 1.2 y certificados actuales en Android 4.x
            val claude = anthropic(c)
            val model = model(c)
            if (model.isEmpty()) throw Exception(I18n.t("Elige el modelo de la IA en los ajustes"))
            if (baseUrl(c).isEmpty()) throw Exception(I18n.t("Escribe la dirección de la API en los ajustes"))
            val body = JSONObject()
            val h: HttpURLConnection
            if (!claude) {
                h = Net.open(baseUrl(c) + "/chat/completions", 60000)
                body.put("model", model)
                val msgs = JSONArray()
                msgs.put(JSONObject().put("role", "system").put("content", system))
                msgs.put(JSONObject().put("role", "user").put("content", user))
                body.put("messages", msgs)
            } else {
                h = Net.open(baseUrl(c) + "/messages", 90000)
                h.setRequestProperty("anthropic-beta", "server-side-fallback-2026-07-01")
                body.put("model", model)
                body.put("max_tokens", 4000)
                body.put("output_config", JSONObject().put("effort", "low"))     // respuesta corta: poco razonamiento
                body.put("fallbacks", "default")
                body.put("system", system)
                body.put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", user)))
            }
            auth(c, h)
            h.requestMethod = "POST"
            h.doOutput = true
            h.setRequestProperty("Content-Type", "application/json")
            try {
                val o = h.outputStream
                o.write(body.toString().toByteArray(Charsets.UTF_8))
                o.close()
                val code = h.responseCode
                val resp = read(if (code >= 400) h.errorStream else h.inputStream)
                if (code == 401 || code == 403) throw Exception(I18n.t("La API key no es válida"))
                if (code == 429) throw Exception(I18n.t("La IA está ocupada o sin saldo. Intenta más tarde."))
                if (code >= 400) {
                    var msg = resp
                    try {
                        msg = JSONObject(resp).getJSONObject("error").optString("message", resp)
                    } catch (_: Throwable) {
                    }
                    throw Exception("HTTP $code: $msg")
                }
                val r = JSONObject(resp)
                if (!claude) return r.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim()
                if ("refusal" == r.optString("stop_reason")) throw Exception(I18n.t("La IA no quiso responder"))
                val out = StringBuilder()
                val content = r.getJSONArray("content")
                for (i in 0 until content.length()) {
                    val b = content.getJSONObject(i)
                    if ("text" == b.optString("type")) out.append(b.optString("text"))
                }
                if (out.isEmpty()) throw Exception(I18n.t("La IA respondió vacío"))
                return out.toString().trim()
            } finally {
                h.disconnect()
            }
        }

        private fun read(inp: InputStream?): String {
            if (inp == null) return ""
            val b = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var n = inp.read(buf)
            while (n > 0) {
                b.write(buf, 0, n)
                n = inp.read(buf)
            }
            inp.close()
            return String(b.toByteArray(), Charsets.UTF_8)
        }
    }
}
