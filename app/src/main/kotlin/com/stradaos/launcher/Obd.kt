package com.stradaos.launcher

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * Monitor OBD-II en vivo: lee los sensores del auto a través de [Elm], decide cuándo algo está fuera de lo
 * normal y avisa con un tono y por voz, en el idioma de StradaOS. Corre en su propio hilo dentro de
 * [ObdService], así que sigue avisando aunque esté abierta otra app (Waze, música…).
 *
 * Una alerta solo salta si el valor se mantiene fuera de rango un rato (hold), para no gritar por un pico de un
 * segundo. Los umbrales sirven para la mayoría de los motores bencineros; los que dependen del motor caliente
 * o en marcha (mezcla, voltaje de carga) solo se miran en esas condiciones.
 */
class Obd {

    interface Listener {
        fun onObd()
    }

    /** Un dato del auto: cómo se pide, cómo se lee y cuándo avisar. */
    class Sensor(
        @JvmField val key: String,
        @JvmField val label: String,
        @JvmField val unit: String,
        /** PID del modo 01; -1 = voltaje leído por el propio escáner (ATRV) */
        @JvmField val pid: Int,
        /** se lee en cada vuelta (si no, cada 4) */
        @JvmField val fast: Boolean,
        /** escala de la barra y el gráfico */
        @JvmField val min: Float,
        @JvmField val max: Float
    ) {
        @JvmField var hi1 = Float.NaN
        @JvmField var hi2 = Float.NaN
        @JvmField var lo1 = Float.NaN
        @JvmField var lo2 = Float.NaN
        @JvmField var abs1 = Float.NaN
        @JvmField var abs2 = Float.NaN
        @JvmField var holdS = 3

        /** El usuario puede apagar la alerta de este dato o cambiar sus umbrales (Ajustes → Alertas a vigilar). */
        @JvmField var enabled = true

        /** Muestra un decimal aunque la unidad no sea «V» (avance, lambda, correcciones de mezcla). */
        @JvmField var oneDecimal = false

        @JvmField var def: FloatArray? = null
        @JvmField var value = Float.NaN
        @JvmField var level = Obd.OK
        @JvmField var badSince = 0L

        /** Cuántas lecturas van: la pantalla redibuja la tarjeta solo cuando cambia. */
        @JvmField @Volatile var pushes = 0L

        /** Hora (SystemClock.elapsedRealtime) de la última lectura: para no mostrar un dato viejo si el escáner se calla. */
        @JvmField @Volatile var at = 0L

        private val lv = FloatArray(LONG)
        private val lt = LongArray(LONG)
        private var lHead = 0
        private var lN = 0
        private var lLast = 0L

        /** Historial corto con todas las lecturas (~4 min con la lectura agrupada), para los gráficos de 15 s y 1 min. */
        private val sv = FloatArray(SHORT)
        private val st = LongArray(SHORT)
        private var sHead = 0
        private var sN = 0

        fun high(warn: Float, crit: Float): Sensor {
            hi1 = warn
            hi2 = crit
            return this
        }

        fun low(warn: Float, crit: Float): Sensor {
            lo1 = warn
            lo2 = crit
            return this
        }

        fun abs(warn: Float, crit: Float): Sensor {
            abs1 = warn
            abs2 = crit
            return this
        }

        fun hold(s: Int): Sensor {
            holdS = s
            return this
        }

        fun dec(): Sensor {
            oneDecimal = true
            return this
        }

        fun has(): Boolean = !value.isNaN()

        /** true si este dato puede dar alertas. */
        fun alerts(): Boolean = !hi1.isNaN() || !lo1.isNaN() || !abs1.isNaN()

        /** Umbrales guardados por el usuario (o los de fábrica). */
        fun load(p: SharedPreferences) {
            if (def == null) def = floatArrayOf(hi1, hi2, lo1, lo2, abs1, abs2)
            val d = def ?: return
            enabled = p.getBoolean("obd_alert_$key", true)
            hi1 = p.getFloat("obd_thr_${key}_hi1", d[0])
            hi2 = p.getFloat("obd_thr_${key}_hi2", d[1])
            lo1 = p.getFloat("obd_thr_${key}_lo1", d[2])
            lo2 = p.getFloat("obd_thr_${key}_lo2", d[3])
            abs1 = p.getFloat("obd_thr_${key}_abs1", d[4])
            abs2 = p.getFloat("obd_thr_${key}_abs2", d[5])
        }

        fun push(v: Float) {
            value = v
            at = android.os.SystemClock.elapsedRealtime()
            pushes++
            val now = System.currentTimeMillis()
            synchronized(this) {
                sv[sHead] = v
                st[sHead] = now
                sHead = (sHead + 1) % SHORT
                if (sN < SHORT) sN++
                if (now - lLast < 600) return
                lLast = now
                lv[lHead] = v
                lt[lHead] = now
                lHead = (lHead + 1) % LONG
                if (lN < LONG) lN++
            }
        }

        /**
         * Copia las lecturas desde «since» (de la más antigua a la más nueva). Devuelve cuántas copió. Si el historial
         * corto alcanza a cubrir todo el período usa ese (todas las lecturas); si no, el largo.
         */
        @Synchronized
        fun since(from: Long, vo: FloatArray, to: LongArray): Int {
            // el corto sirve si todavía no se llenó (tiene todo desde la conexión) o si su lectura más vieja ya alcanza
            val shortOk = sN > 0 && (sN < SHORT || st[sHead] <= from)
            val v = if (shortOk) sv else lv
            val t = if (shortOk) st else lt
            val size = if (shortOk) SHORT else LONG
            val head = if (shortOk) sHead else lHead
            val count = if (shortOk) sN else lN
            var n = 0
            for (i in 0 until count) {
                val at = (head - count + i + size) % size
                if (t[at] < from) continue
                vo[n] = v[at]
                to[n] = t[at]
                n++
            }
            return n
        }

        /** Valor de hace unos «ms» (la primera lectura del historial largo desde ese momento); NaN si no hay. */
        @Synchronized
        fun ago(ms: Long, whenOut: LongArray): Float {
            val from = System.currentTimeMillis() - ms
            for (i in 0 until lN) {
                val at = (lHead - lN + i + LONG) % LONG
                if (lt[at] < from) continue
                whenOut[0] = lt[at]
                return lv[at]
            }
            return Float.NaN
        }

        @Synchronized
        fun clearHistory() {
            lN = 0
            lHead = 0
            lLast = 0
            sN = 0
            sHead = 0
        }

        /** Nivel del valor actual según los umbrales, sin esperar el hold. */
        fun rawLevel(): Int {
            val v = value
            if (v.isNaN()) return Obd.OK
            if (!abs2.isNaN() && Math.abs(v) >= abs2) return Obd.CRIT
            if (!hi2.isNaN() && v >= hi2) return Obd.CRIT
            if (!lo2.isNaN() && v <= lo2) return Obd.CRIT
            if (!abs1.isNaN() && Math.abs(v) >= abs1) return Obd.WARN
            if (!hi1.isNaN() && v >= hi1) return Obd.WARN
            if (!lo1.isNaN() && v <= lo1) return Obd.WARN
            return Obd.OK
        }

        fun text(): String {
            if (!has()) return "—"
            if (oneDecimal || "V" == unit || pid == -2 || pid == -3) return String.format(I18n.num, "%.1f", value)
            if (!abs1.isNaN()) return String.format(I18n.num, "%+.0f", value)
            return I18n.integer(Math.round(value).toLong())
        }

        companion object {
            /**
             * Historial largo con la hora de cada lectura, para los gráficos grandes: guarda como mucho una cada 0,6 s
             * (~30 min) aunque el escáner lea más rápido.
             */
            const val LONG = 3000
            const val SHORT = 1200
        }
    }

    /**
     * Una alerta. Se guarda en español y se traduce al mostrarla: si el usuario cambia de idioma, las alertas que
     * ya estaban salen en el idioma nuevo (antes quedaban en el idioma en que se crearon).
     */
    class Alert {
        @JvmField var key = ""
        @JvmField var titleEs = ""
        @JvmField var adviceEs = ""

        /** nombre del sensor cuando el título es «nombre: valor» (límites a medida) */
        @JvmField var label: String? = null

        /** códigos de falla: el texto sale de la tabla, en el idioma de ahora */
        @JvmField var code: String? = null
        @JvmField var pending = false
        @JvmField var level = 0
        @JvmField var at = 0L

        fun title(): String {
            val c = code
            if (c != null) return I18n.t((if (pending) "Código pendiente " else "Código de falla ") + c)
            val l = label
            val t = titleEs
            if (l != null && t.startsWith(l + ": ")) return I18n.t(l) + t.substring(l.length)
            return I18n.t(t)
        }

        fun advice(): String {
            val c = code
            val a = Obd.app
            if (c != null && a != null) {
                val e = DtcInfo.get(a, c)
                val es = e.es
                if (es != null) return es + " " + e.advice
                val en = e.en
                if (en != null) return en
                return ""
            }
            return I18n.t(adviceEs)
        }
    }

    companion object {
        const val OFF = 0
        const val CONNECTING = 1
        const val LIVE = 2
        const val WAITING = 3
        const val ERROR = 4
        const val OK = 0
        const val WARN = 1
        const val CRIT = 2

        @JvmField val COOLANT = Sensor("coolant", "Refrigerante", "°C", 0x05, true, 0f, 130f).high(100f, 106f).hold(3)
        @JvmField val VOLT = Sensor("volt", "Batería", "V", -1, true, 10f, 16f).low(12.6f, 11.8f).high(15.2f, 15.8f).hold(15)
        @JvmField val RPM = Sensor("rpm", "RPM", "rpm", 0x0C, true, 0f, 7000f).high(5200f, 6000f).hold(2)
        @JvmField val SPEED = Sensor("speed", "Velocidad", "km/h", 0x0D, true, 0f, 200f)
        @JvmField val LOAD = Sensor("load", "Carga del motor", "%", 0x04, true, 0f, 100f).high(92f, 101f).hold(20)
        @JvmField val THROTTLE = Sensor("throttle", "Acelerador", "%", 0x11, true, 0f, 100f)
        @JvmField val INTAKE = Sensor("intake", "Aire de admisión", "°C", 0x0F, false, -20f, 90f).high(60f, 75f).hold(20)
        @JvmField val FUEL = Sensor("fuel", "Combustible", "%", 0x2F, false, 0f, 100f).low(15f, 8f).hold(30)
        @JvmField val STFT = Sensor("stft", "Mezcla corta", "%", 0x06, false, -30f, 30f).abs(15f, 25f).hold(30)
        @JvmField val LTFT = Sensor("ltft", "Mezcla larga", "%", 0x07, false, -30f, 30f).abs(10f, 20f).hold(60)
        @JvmField val MAF = Sensor("maf", "Flujo de aire", "g/s", 0x10, false, 0f, 150f)

        /** Presión absoluta del múltiple: la usan los motores sin MAF, como muchos Kia/Hyundai 2.4. */
        @JvmField val MAP = Sensor("map", "Presión del múltiple", "kPa", 0x0B, true, 0f, 255f)

        /** Consumo que entrega el propio auto (PID 5E), si lo tiene. */
        @JvmField val FUEL_RATE = Sensor("fuel_rate", "Consumo del motor", "L/h", 0x5E, false, 0f, 40f)
        @JvmField val OILT = Sensor("oilt", "Aceite del motor", "°C", 0x5C, false, 0f, 150f).high(125f, 135f).hold(10)
        @JvmField val AMBIENT = Sensor("ambient", "Temperatura exterior", "°C", 0x46, false, -20f, 50f)

        // Los demás datos estándar que entrega el Sorento 2010 (y muchos otros autos). No son tan urgentes como los de
        // arriba, así que se leen cada 4 vueltas: sirven para «Todos los datos», el panel y los gráficos.
        @JvmField val TIMING = Sensor("timing", "Avance del encendido", "°", 0x0E, false, -20f, 60f).dec()
        @JvmField val O2_1 = Sensor("o2_1", "Sonda O2 banco 1", "V", 0x14, false, 0f, 1.2f)
        @JvmField val O2_2 = Sensor("o2_2", "Sonda O2 banco 1 sensor 2", "V", 0x15, false, 0f, 1.2f)
        @JvmField val RUN_TIME = Sensor("run_time", "Tiempo de marcha", "s", 0x1F, false, 0f, 86400f)
        @JvmField val MIL_DIST = Sensor("mil_dist", "Distancia con la luz del motor", "km", 0x21, false, 0f, 100000f)
        @JvmField val EGR = Sensor("egr", "EGR comandada", "%", 0x2E, false, 0f, 100f)
        @JvmField val WARMUPS = Sensor("warmups", "Arranques desde borrar códigos", "", 0x30, false, 0f, 255f)
        @JvmField val CLEAR_DIST = Sensor("clear_dist", "Distancia desde borrar códigos", "km", 0x31, false, 0f, 100000f)
        @JvmField val BARO = Sensor("baro", "Presión barométrica", "kPa", 0x33, false, 0f, 120f)
        @JvmField val CAT1 = Sensor("cat1", "Catalizador banco 1", "°C", 0x3C, false, -40f, 1000f)
        @JvmField val CAT2 = Sensor("cat2", "Catalizador banco 1 sensor 2", "°C", 0x3E, false, -40f, 1000f)
        @JvmField val ABS_LOAD = Sensor("abs_load", "Carga absoluta", "%", 0x43, false, 0f, 100f)
        @JvmField val LAMBDA = Sensor("lambda", "Mezcla comandada", "λ", 0x44, false, 0.5f, 1.5f).dec()
        @JvmField val THROTTLE_REL = Sensor("throttle_rel", "Acelerador relativo", "%", 0x45, false, 0f, 100f)
        @JvmField val THROTTLE_B = Sensor("throttle_b", "Acelerador B", "%", 0x47, false, 0f, 100f)
        @JvmField val PEDAL_D = Sensor("pedal_d", "Pedal D", "%", 0x49, false, 0f, 100f)
        @JvmField val PEDAL_E = Sensor("pedal_e", "Pedal E", "%", 0x4A, false, 0f, 100f)
        @JvmField val THROTTLE_CMD = Sensor("throttle_cmd", "Acelerador comandado", "%", 0x4C, false, 0f, 100f)
        @JvmField val MIL_TIME = Sensor("mil_time", "Tiempo con la luz del motor", "min", 0x4D, false, 0f, 100000f)
        @JvmField val CLEAR_TIME = Sensor("clear_time", "Tiempo desde borrar códigos", "min", 0x4E, false, 0f, 100000f)
        @JvmField val O2_TRIM_1 = Sensor("o2_trim_1", "Mezcla O2 banco 1", "%", 0x55, false, -100f, 100f).dec()
        @JvmField val O2_TRIM_2 = Sensor("o2_trim_2", "Mezcla O2 banco 1 sensor 2", "%", 0x56, false, -100f, 100f).dec()

        /** Calculado con el MAF, el PID 5E o el MAP y la velocidad (bencina, mezcla 14,7:1): no lo entrega el auto. */
        @JvmField val CONSUMPTION = Sensor("consumption", "Consumo", "L/100 km", -2, true, 0f, 30f)

        /** Calculado en litros por hora; también se usa para el combustible del viaje. */
        @JvmField val FUEL_H = Sensor("fuel_h", "Consumo por hora", "L/h", -3, true, 0f, 40f)

        /**
         * Odómetro del auto (PID A6, #52). Pocos autos lo entregan (sobre todo desde 2019); si lo hace, StradaOS usa ese
         * kilometraje exacto para los mantenimientos. Cambia despacio: se lee cada ~15 s.
         */
        @JvmField val ODO = Sensor("odo", "Odómetro", "km", 0xA6, false, 0f, 2000000f)

        @JvmField
        val ALL: Array<Sensor> = arrayOf(
            COOLANT, VOLT, RPM, SPEED, LOAD, THROTTLE, INTAKE, FUEL, STFT, LTFT, MAF, MAP, CONSUMPTION, FUEL_H, OILT,
            AMBIENT, FUEL_RATE, TIMING, O2_1, O2_2, RUN_TIME, MIL_DIST, EGR, WARMUPS, CLEAR_DIST, BARO, CAT1, CAT2,
            ABS_LOAD, LAMBDA, THROTTLE_REL, THROTTLE_B, PEDAL_D, PEDAL_E, THROTTLE_CMD, MIL_TIME, CLEAR_TIME,
            O2_TRIM_1, O2_TRIM_2, ODO
        )

        /** Todos los demás datos estándar que el auto entrega (PID → bytes), leídos de a poco para no frenar las alertas. */
        @JvmField val extra = java.util.TreeMap<Int, ByteArray>()

        /** Respuesta del PID 01 (luz del motor y monitores de emisiones). */
        @JvmField @Volatile var status01: ByteArray? = null

        /** Datos guardados por el computador en el momento en que se registró el código (modo 02, «freeze frame»). */
        @JvmField @Volatile var freeze: java.util.LinkedHashMap<Int, ByteArray>? = null
        @JvmField @Volatile var freezeCode: String? = null
        @JvmField @Volatile var freezeDone = false
        @Volatile private var freezeRequested = false

        /** Lee los umbrales y alertas que eligió el usuario. */
        @JvmStatic
        fun reloadPrefs(c: Context) {
            val p = prefs(c)
            for (s in ALL) s.load(p)
        }

        // ── estado (lo lee la pantalla) ──
        @JvmField @Volatile var status = OFF
        @JvmField @Volatile var statusMsg = ""
        @JvmField @Volatile var adapterInfo = ""
        @JvmField @Volatile var vin: String? = null
        @JvmField @Volatile var mil = false
        @JvmField @Volatile var dtcs: MutableList<String> = ArrayList()
        @JvmField @Volatile var pending: MutableList<String> = ArrayList()
        @JvmField val alerts: MutableList<Alert> = ArrayList()
        @JvmField @Volatile var lastDtcCheck = 0L
        @JvmField val LOG: MutableList<String> = ArrayList()

        private val listeners: MutableList<Listener> = ArrayList()
        private val ui = Handler(Looper.getMainLooper())
        private var thread: Thread? = null
        @Volatile private var running = false
        @Volatile private var clearRequested = false
        @Volatile private var scanRequested = false

        /** Último informe de «Escanear todo» y dónde se guardó. */
        @JvmField @Volatile var report: String? = null
        @JvmField @Volatile var reportPath: String? = null
        @JvmField @Volatile var scanning = false
        private var elm: Elm? = null
        private var tts: TextToSpeech? = null
        private var ttsReady = false
        private var ttsLoc: Locale? = null
        private var tone: ToneGenerator? = null
        private val lastSaid = HashMap<String, Long>()
        @JvmField var app: Context? = null

        /** Contexto de la app para Elm (cable USB, 2.31). */
        @JvmStatic
        fun ctx(): Context? = app

        /** Conexión abierta: solo se usa dentro del hilo, cuando ya está creada. */
        private val connection: Elm get() = elm ?: throw IllegalStateException("sin conexión")

        @JvmStatic
        fun addListener(l: Listener) {
            synchronized(listeners) { if (!listeners.contains(l)) listeners.add(l) }
        }

        @JvmStatic
        fun removeListener(l: Listener) {
            synchronized(listeners) { listeners.remove(l) }
        }

        /** Hay un aviso a la pantalla esperando: con la lectura agrupada (~5 vueltas por segundo) no se encolan de más. */
        private val posted = java.util.concurrent.atomic.AtomicBoolean()

        private fun changed() {
            if (!posted.compareAndSet(false, true)) return     // ya va uno en camino: leerá los valores más nuevos
            ui.post {
                posted.set(false)
                val copy: List<Listener> = synchronized(listeners) { ArrayList(listeners) }
                for (l in copy) try {
                    l.onObd()
                } catch (_: Throwable) {
                }
            }
        }

        @JvmStatic
        fun log(m: String) {
            synchronized(LOG) {
                LOG.add(java.text.SimpleDateFormat("HH:mm:ss", Locale.US).format(java.util.Date()) + " " + m)
                while (LOG.size > 40) LOG.removeAt(0)
            }
        }

        @JvmStatic
        fun prefs(c: Context): SharedPreferences = c.getSharedPreferences("launcher", Context.MODE_PRIVATE)

        @JvmStatic
        fun running(): Boolean = running

        @JvmStatic
        @Synchronized
        fun start(c: Context) {
            if (running) return
            val ctx = c.applicationContext
            app = ctx
            running = true
            for (s in ALL) {
                s.value = Float.NaN
                s.level = OK
                s.clearHistory()
                s.badSince = 0
            }
            synchronized(alerts) { alerts.clear() }
            dtcs = ArrayList()
            pending = ArrayList()
            mil = false
            vin = null
            synchronized(extra) { extra.clear() }
            status01 = null
            freeze = null
            freezeCode = null
            freezeDone = false
            reloadPrefs(ctx)
            initVoice()
            // 2.41: pila propia de 512 KB. En Android 4.x los hilos nacen con una pila muy chica y la regresión en 4.2 vio
            // una vez «double-overflow of stack» en este hilo al volver a la demo (cierre de la app); no cambia nada más.
            thread = Thread(null, Runnable { loop() }, "StradaOBD", 512L * 1024)
            thread?.start()
        }

        @JvmStatic
        @Synchronized
        fun stop() {
            running = false
            thread?.interrupt()
            thread = null
            val e = elm
            if (e != null) e.close()
            status = OFF
            statusMsg = ""
            changed()
        }

        /** Pide el «freeze frame» (datos al momento del código); llega en la siguiente vuelta. */
        @JvmStatic
        fun requestFreeze() {
            freezeDone = false
            freezeRequested = true
        }

        private fun readFreeze() {
            val f = java.util.LinkedHashMap<Int, ByteArray>()
            var code: String? = null
            val d = connection.freeze(0x02)
            if (d != null && d.size >= 2 && (d[0].toInt() != 0 || d[1].toInt() != 0)) {
                val v = ((d[0].toInt() and 0xFF) shl 8) or (d[1].toInt() and 0xFF)
                code = "PCBU"[v shr 14] + String.format(Locale.US, "%04X", v and 0x3FFF)
                for (pid in intArrayOf(0x03, 0x04, 0x05, 0x06, 0x07, 0x0B, 0x0C, 0x0D, 0x0E, 0x0F, 0x10, 0x11, 0x1F, 0x2F, 0x42, 0x46)) {
                    val b = connection.freeze(pid)
                    if (b != null && b.isNotEmpty()) f[pid] = b
                }
            }
            freezeCode = code
            freeze = f
            freezeDone = true
            log(if (code != null) "freeze frame de $code: ${f.size} datos" else "el auto no guardó freeze frame")
        }

        /** Escanear todo lo que entrega el auto: lo hace el hilo en la siguiente vuelta (pausa las alertas mientras tanto). */
        @JvmStatic
        fun requestScan() {
            scanRequested = true
        }

        private fun doScan() {
            scanning = true
            val before = statusMsg
            try {
                val rep = Scan.run(connection, Scan.Progress { step ->
                    statusMsg = "Escaneando: $step"          // se traduce al mostrarlo (patrón «Escaneando: {}»)
                    changed()
                })
                report = rep
                reportPath = saveReport(rep)
                log("escaneo terminado" + (reportPath?.let { ": $it" } ?: ""))
                say("scan", OK, I18n.t("Escaneo terminado.") ?: "")
            } catch (t: Throwable) {
                report = (I18n.t("El escaneo se cortó") ?: "") + ": " + t.message
                reportPath = null
                log("escaneo cortado: $t")
            } finally {
                scanning = false
                statusMsg = before
                changed()
            }
        }

        /** Guarda el informe en Android/data/…/files/obd (se puede sacar por USB o adb). */
        private fun saveReport(text: String): String? {
            return try {
                val a = app ?: return null
                val dir = a.getExternalFilesDir("obd") ?: java.io.File(a.filesDir, "obd")
                if (!dir.exists()) dir.mkdirs()
                val f = java.io.File(dir, "informe-" + java.text.SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(java.util.Date()) + ".txt")
                val o = java.io.FileOutputStream(f)
                o.write(text.toByteArray(Charsets.UTF_8))
                o.close()
                f.absolutePath
            } catch (_: Throwable) {
                null
            }
        }

        /** Borrar los códigos guardados: lo hace el hilo en la siguiente vuelta. */
        @JvmStatic
        fun requestClear() {
            clearRequested = true
        }

        private fun loop() {
            val a = app ?: return
            val addr = prefs(a).getString("obd_addr", "demo") ?: "demo"
            var fails = 0
            var wasLive = false
            while (running) {
                status = CONNECTING
                statusMsg = "Conectando con el escáner…"
                changed()
                val e = Elm()
                elm = e
                e.protocol(prefs(a).getString("obd_protocol", "auto"))
                try {
                    e.open(addr)
                    adapterInfo = e.version + " · " + e.protocol
                    log("conectado: $adapterInfo")
                    addrNow = addr
                    groupFails = 0
                    groupTimeouts = 0
                    // lectura agrupada: apagada a mano (Avanzado) o recordada como no entendida por este escáner (#77)
                    if (e.multi && !prefs(a).getBoolean("obd_multi", true)) {
                        e.multi = false
                        log("lectura de a un dato (elegida en Avanzado)")
                    } else if (e.multi && addr == prefs(a).getString("obd_multi_bad", "")) {
                        e.multi = false
                        log("lectura de a un dato: este escáner no entiende varios datos por consulta")
                    }
                    status = LIVE
                    statusMsg = "Conectado"
                    fails = 0
                    if (!wasLive) say("obd", OK, I18n.t("Escáner conectado. Vigilando el motor.") ?: "")
                    wasLive = true
                    changed()
                    try {
                        vin = e.vin()
                    } catch (_: Throwable) {
                    }
                    poll()
                } catch (t: Throwable) {
                    if (!running) break
                    log("error: " + t.message)
                    fails++
                    status = if (wasLive) ERROR else if (fails > 1) ERROR else CONNECTING
                    statusMsg = t.message ?: t.toString()
                    if (wasLive) {
                        say("lost", WARN, I18n.t("Se perdió la conexión con el escáner.") ?: "")
                        wasLive = false
                    }
                    changed()
                } finally {
                    e.close()
                }
                sleep(if (fails > 6) 15000 else 5000)
            }
        }

        private fun poll() {
            var round = 0
            var empty = 0
            lastDtcCheck = 0
            while (running) {
                val t0 = System.currentTimeMillis()
                if (scanRequested) {
                    scanRequested = false
                    doScan()
                }
                if (freezeRequested) {
                    freezeRequested = false
                    readFreeze()
                }
                var got = 0
                val grouped = connection.multi
                if (grouped) got = readGrouped(round)
                else for (s in ALL) {
                    if (!s.fast && round % 4 != 0) continue
                    if (s === ODO && round % 20 != 0) continue
                    val v = read(s)
                    if (v != null) {
                        s.push(v)
                        got++
                    }
                }
                // consumo: el dato del auto (PID 5E), el MAF o, en los Kia/Hyundai sin MAF, la presión del múltiple
                val lph = fuelRateLph()
                if (!lph.isNaN()) {
                    FUEL_H.push(lph)
                    if (SPEED.has() && SPEED.value > 3)
                        CONSUMPTION.push(Math.min(99f, lph / SPEED.value * 100f))
                }
                // de a dos por vuelta, el resto de los datos que el auto entrega (para «Todos los datos»); con la lectura
                // agrupada, de a seis una de cada cuatro vueltas
                if (!grouped) readExtra(round)
                else if (round % 4 == 0) readExtraGrouped()
                trackDistance()
                round++
                if (got <= 1) {                       // solo responde el voltaje: contacto apagado
                    if (++empty == 3) {
                        status = WAITING
                        statusMsg = "Esperando al auto (¿contacto apagado?)"
                        changed()
                    }
                    sleep(2000)
                    continue
                }
                if (empty >= 3) {
                    status = LIVE
                    statusMsg = "Conectado"
                }
                empty = 0
                evaluate()
                if (clearRequested) {
                    clearRequested = false
                    val ok = connection.clear()
                    log(if (ok) "códigos borrados" else "no se pudieron borrar los códigos")
                    say("clear", OK, I18n.t(if (ok) "Códigos borrados." else "El auto no aceptó borrar los códigos.") ?: "")
                    lastDtcCheck = 0
                }
                if (System.currentTimeMillis() - lastDtcCheck > 30000) checkDtcs()
                changed()
                sleep(Math.max(if (grouped) 20 else 50, (if (grouped) GROUPED_ROUND_MS else 700) - (System.currentTimeMillis() - t0)))
            }
        }

        // ── distancia recorrida con la velocidad del escáner (#52) ──
        private var distAt = 0L
        private var distV = 0f
        private var distPending = 0.0
        private val DIST = Any()

        /**
         * Suma lo recorrido entre dos lecturas de velocidad (promedio de las dos por el tiempo). Si pasaron más de 3 s
         * (escáner callado, reconexión) ese tramo no se cuenta. La pantalla se lo lleva con [takeDistance].
         */
        private fun trackDistance() {
            val at = SPEED.at
            if (at == 0L || at == distAt) return
            val v = SPEED.value
            if (distAt != 0L) {
                val dt = (at - distAt) / 1000f
                if (dt > 0 && dt <= 3 && v >= 0 && v < 300) synchronized(DIST) { distPending += (distV + v) / 2f * dt / 3.6f }
            }
            distAt = at
            distV = v
        }

        /** Metros recorridos según el escáner desde la última vez que se pidieron. */
        @JvmStatic
        fun takeDistance(): Double {
            synchronized(DIST) {
                val d = distPending
                distPending = 0.0
                return d
            }
        }

        /** Vuelta mínima con la lectura agrupada: el escáner da ~5 vueltas por segundo; esto solo evita saturar uno muy rápido. */
        const val GROUPED_ROUND_MS = 100

        /**
         * Con la lectura agrupada también van en cada vuelta: la mezcla corta, la sonda O2 delantera y el pedal. Son los que
         * cambian en menos de un segundo y los que distinguen una falta de combustible de una desaceleración.
         */
        private val QUICK = arrayOf(STFT, O2_1, PEDAL_D)
        private var slowAt = 0
        private var groupFails = 0
        private var groupTimeouts = 0

        /** Dirección del escáner de la conexión actual (para recordar si no entiende la lectura agrupada). */
        private var addrNow = ""

        private fun quick(s: Sensor): Boolean {
            if (s.fast) return true
            for (q in QUICK) if (q === s) return true
            return false
        }

        /** PID que se le pide al auto para este dato (el voltaje, el del computador si lo entrega); -1 si no se pide agrupado. */
        private fun groupPid(s: Sensor): Int {
            val e = connection
            val pid = if (s.pid == -1 && e.supports(0x42)) 0x42 else s.pid
            return if (pid > 0 && e.supports(pid) && Elm.groupable(pid)) pid else -1
        }

        /**
         * Una vuelta con la lectura agrupada: los datos rápidos (y los de [QUICK]) en consultas de 6 PIDs y, de los
         * lentos, el siguiente grupo de 6 (cada uno se lee cada ~4 vueltas, casi 1 s). Si una consulta no trae nada, ese
         * grupo se lee de a un PID; si fallan 5 seguidas, el escáner no entiende la consulta agrupada y se vuelve a la de
         * siempre.
         */
        private fun readGrouped(round: Int): Int {
            val fast = ArrayList<Sensor>()
            val slow = ArrayList<Sensor>()
            var got = 0
            for (s in ALL) {
                if (s.pid == -2 || s.pid == -3) continue
                if (s === ODO) {                       // no se agrupa (PID A6) y cambia despacio: cada ~40 vueltas
                    if (round % 40 == 0) {
                        val v = read(s)
                        if (v != null) {
                            s.push(v)
                            got++
                        }
                    }
                    continue
                }
                if (groupPid(s) < 0) {
                    // los que no se pueden agrupar (el voltaje del escáner, PIDs sin largo conocido) van sueltos
                    if (quick(s) || round % 4 == 0) {
                        val v = read(s)
                        if (v != null) {
                            s.push(v)
                            got++
                        }
                    }
                } else (if (quick(s)) fast else slow).add(s)
            }
            var i = 0
            while (i < fast.size) {
                got += readGroup(fast.subList(i, Math.min(fast.size, i + 6)))
                i += 6
            }
            if (slow.isNotEmpty()) {
                val next = ArrayList<Sensor>()
                for (k in 0 until Math.min(6, slow.size)) next.add(slow[(slowAt + k) % slow.size])
                slowAt = (slowAt + next.size) % slow.size
                got += readGroup(next)
            }
            return got
        }

        private fun readGroup(group: List<Sensor>): Int {
            val e = connection
            val pids = IntArray(group.size)
            for (i in pids.indices) pids[i] = groupPid(group[i])
            val r = e.pids(pids)
            if (r.isEmpty() && e.lastSilent) return 0      // contacto apagado: no es culpa de la consulta agrupada
            if (r.isEmpty()) {
                val timeout = e.lastTimeout
                var got = 0
                for (s in group) {
                    val v = read(s)
                    if (v != null) {
                        s.push(v)
                        got++
                    }
                }
                // #77: la consulta agrupada se quedó sin respuesta, pero los mismos datos de a uno sí llegan → es el escáner
                // el que no la entiende. A la segunda vez se deja (y se recuerda para este escáner). Si de a uno tampoco
                // llega nada, el auto está callado (contacto apagado) y no se cuenta
                if (timeout && got > 0 && ++groupTimeouts >= 2 && e.multi) {
                    e.multi = false
                    app?.let { prefs(it).edit().putString("obd_multi_bad", addrNow).apply() }
                    log("el escáner se queda callado con varios datos por consulta: se leen de a uno (queda recordado)")
                } else if (!timeout && ++groupFails >= 5 && e.multi) {
                    e.multi = false
                    log("el escáner no entiende varios datos por consulta: se leen de a uno")
                }
                return got
            }
            groupFails = 0
            groupTimeouts = 0
            // si el escáner cortó la respuesta (el número de tramas no le calzó), se deja de indicar
            if (r.size < pids.size && e.counted) {
                e.counted = false
                log("respuesta incompleta: se deja de indicar el número de tramas")
            }
            var got = 0
            for (i in pids.indices) {
                val b = r[pids[i]]
                val v = if (b != null) decode(pids[i], b) else null
                if (v != null) {
                    group[i].push(v)
                    got++
                }
            }
            return got
        }

        /** Los demás datos estándar que el auto entrega (para «Todos los datos»), de a seis. */
        private fun readExtraGrouped() {
            val e = connection
            val todo = ArrayList<Int>()
            for (pid in 2..0xE0) {
                if (pid % 0x20 == 0 || !e.supports(pid)) continue
                var known = false
                for (s in ALL) if (s.pid == pid) known = true
                if (!known) todo.add(pid)
            }
            if (todo.isEmpty()) return
            val group = ArrayList<Int>()
            var i = 0
            while (i < todo.size && group.size < 6) {
                val pid = todo[extraAt++ % todo.size]
                if (group.contains(pid)) break
                if (Elm.groupable(pid)) group.add(pid)
                else {
                    val b = e.pid(pid)
                    if (b != null) synchronized(extra) { extra[pid] = b }
                }
                i++
            }
            if (group.isEmpty()) return
            val pids = IntArray(group.size)
            for (k in pids.indices) pids[k] = group[k]
            val r = e.pids(pids)
            if (r.isEmpty()) for (pid in pids) {
                val b = e.pid(pid)
                if (b != null) r[pid] = b
            }
            synchronized(extra) { extra.putAll(r) }
        }

        private var extraAt = 0

        private fun readExtra(round: Int) {
            val e = connection
            val todo = ArrayList<Int>()
            for (pid in 2..0xE0) {
                if (pid % 0x20 == 0 || !e.supports(pid)) continue
                var known = false
                for (s in ALL) if (s.pid == pid) known = true
                if (!known) todo.add(pid)
            }
            if (todo.isEmpty()) return
            for (i in 0 until 2) {
                val pid = todo[extraAt++ % todo.size]
                val b = e.pid(pid)
                if (b != null) synchronized(extra) { extra[pid] = b }
            }
        }

        /**
         * Litros por hora. Primero el dato del auto (PID 5E); si no, el flujo de aire (MAF); si no, la presión del
         * múltiple (MAP) con la cilindrada. Los Kia/Hyundai 2.4 no siempre traen MAF: sin el MAP el consumo quedaría «—».
         */
        @JvmStatic
        fun fuelRateLph(): Float {
            if (FUEL_RATE.has() && FUEL_RATE.value > 0) return FUEL_RATE.value
            if (MAF.has() && MAF.value > 0) return MAF.value * 3600f / (14.7f * 745f)
            if (MAP.has() && RPM.has() && RPM.value > 200 && MAP.value > 5) {
                var t = if (INTAKE.has()) INTAKE.value else 25f
                if (t < -30 || t > 120) t = 25f
                val p = app?.let { prefs(it) }
                var disp = if (p != null) p.getFloat("obd_displacement", 2.4f) else 2.4f
                if (disp < 0.5f) disp = 2.4f
                // caudal másico (g/s) por la densidad del aire: MAP·RPM·cilindrada·rendimiento volumétrico / (34,446·T)
                val gps = MAP.value * RPM.value * disp * 0.85f / (34.446f * (t + 273.15f))
                if (gps > 0) return gps * 3600f / (14.7f * 745f)
            }
            return Float.NaN
        }

        private fun read(s: Sensor): Float? {
            val e = connection
            if (s.pid == -2 || s.pid == -3) return null          // calculados, no se le piden al auto
            if (s.pid < 0) {
                // voltaje: el que mide el computador del motor (PID 42) si lo entrega; el del escáner (ATRV) solo si no.
                // Los ELM327 clon suelen medir casi 1 V de menos (Kia Sorento: ATRV 11,3 V con el computador en 12,2 V).
                if (e.supports(0x42)) {
                    val b = e.pid(0x42)
                    if (b != null && b.size >= 2) return ((b[0].toInt() and 0xFF) * 256 + (b[1].toInt() and 0xFF)) / 1000f
                }
                val r = e.cmd("ATRV", 1500).replace("V", "")
                return try {
                    java.lang.Float.parseFloat(r)
                } catch (_: Throwable) {
                    null
                }
            }
            if (!e.supports(s.pid)) return null
            return decode(s.pid, e.pid(s.pid))
        }

        /** Valor de un PID del modo 01 a partir de sus bytes de datos (ver [Elm.value]). */
        @JvmStatic
        fun decode(pid: Int, b: ByteArray?): Float? = Elm.value(pid, b)

        /** Decide las alertas con los valores actuales. */
        private fun evaluate() {
            val now = System.currentTimeMillis()
            val engineOn = RPM.has() && RPM.value > 400
            val warm = COOLANT.has() && COOLANT.value > 70
            for (s in ALL) {
                var raw = s.rawLevel()
                // el voltaje bajo con el motor apagado es normal; la mezcla solo cuenta con el motor caliente
                if (s === VOLT && !engineOn && s.value > 11.8f) raw = OK
                if ((s === STFT || s === LTFT) && !(engineOn && warm)) raw = OK
                if (s === LOAD && !engineOn) raw = OK
                if (!s.enabled) raw = OK
                if (raw == OK) {
                    s.badSince = 0
                    s.level = OK
                    continue
                }
                if (s.badSince == 0L) s.badSince = now
                if (now - s.badSince < s.holdS * 1000L) continue
                s.level = raw
                val a = raise(s.key, raw, title(s, raw), advice(s, raw))
                synchronized(alerts) { a.label = s.label }
            }
            // subida rápida del refrigerante: avisa antes de llegar al límite (cuestas largas, ventilador que no prende)
            val whenOut = LongArray(1)
            val before = COOLANT.ago(60000, whenOut)                  // ~1 minuto atrás, con su hora real
            if (!before.isNaN() && now - whenOut[0] > 45000) {
                val perMin = (COOLANT.value - before) * 60000f / (now - whenOut[0])
                // desde 99 °C: el Sorento sano, detenido, sube de 90 a 96 °C a ~5 °C/min hasta que entra el ventilador
                if (perMin >= 4 && COOLANT.value >= 99 && COOLANT.level == OK &&
                    app?.let { prefs(it).getBoolean("obd_alert_coolant_rise", true) } == true
                )
                    raise(
                        "coolant_rise", WARN, "El refrigerante sube rápido: " + I18n.integer(Math.round(COOLANT.value).toLong()) + " °C",
                        "Baja la exigencia: usa una marcha más baja, apaga el aire acondicionado y vigila que el electroventilador encienda."
                    )
            }
        }

        /** Título de la alerta, en español (se traduce al mostrarlo). */
        private fun title(s: Sensor, lvl: Int): String {
            val v = s.text() + " " + s.unit
            if (s === COOLANT) return (if (lvl == CRIT) "Motor sobrecalentado: " else "Refrigerante alto: ") + v
            if (s === VOLT) return (if (s.value >= s.hi1) "Voltaje alto: " else "Voltaje bajo: ") + v
            if (s === RPM) return "RPM muy altas: " + I18n.integer(Math.round(s.value).toLong())
            if (s === LOAD) return "Motor muy exigido: " + v
            if (s === INTAKE) return "Aire de admisión muy caliente: " + v
            if (s === FUEL) return "Poco combustible: " + v
            if (s === STFT || s === LTFT) return (if (s.value > 0) "Mezcla pobre" else "Mezcla rica") + " (" + s.label + "): " + v
            if (s === OILT) return "Aceite del motor muy caliente: " + v
            return s.label + ": " + v
        }

        /** Qué hacer, en español (se traduce al mostrarlo). */
        private fun advice(s: Sensor, lvl: Int): String {
            if (s === COOLANT) return if (lvl == CRIT)
                "Detente en un lugar seguro y apaga el motor. No abras la tapa del radiador en caliente. Espera que enfríe y revisa el nivel de refrigerante, el electroventilador y la correa."
            else
                "Baja la exigencia: usa una marcha más baja, apaga el aire acondicionado y, si sigue subiendo, pon la calefacción al máximo y busca dónde parar."
            if (s === VOLT) return if (s.value > 14.9f)
                "El alternador está cargando de más y puede dañar la batería. Revísalo pronto."
            else
                "El alternador no está cargando bien: apaga lo que no necesites (aire, luces extra) y ve a un taller antes de que se descargue la batería. Revisa la correa."
            if (s === RPM) return "Baja la velocidad o usa una marcha más alta. En bajadas, frena con motor sin pasar la zona roja."
            if (s === LOAD) return "El motor va al máximo hace rato. En cuestas largas usa una marcha más baja y deja descansar el motor y la caja."
            if (s === INTAKE) return "El aire que entra al motor está muy caliente: pierde potencia. Si estás detenido, avanza para que circule aire."
            if (s === FUEL) return "Carga combustible en la próxima estación. En la montaña puede no haber más adelante."
            if (s === STFT || s === LTFT) return if (s.value > 0)
                "El motor recibe menos combustible del que necesita: puede ser una fuga de vacío, el filtro de combustible o el sensor MAF. Puede perder fuerza en subidas."
            else
                "El motor recibe más combustible del necesario: revisa el filtro de aire, el sensor MAF o un inyector que gotee."
            if (s === OILT) return "Baja la exigencia y revisa el nivel de aceite cuando puedas parar."
            return ""
        }

        /** Anota o actualiza una alerta (textos en español) y la dice en voz alta en el idioma de ahora. */
        private fun raise(key: String, level: Int, titleEs: String, adviceEs: String): Alert {
            val a = alertFor(key)
            synchronized(alerts) {
                a.level = level                       // la gravedad de ahora (el título también es el de ahora)
                a.titleEs = titleEs
                a.adviceEs = adviceEs
                a.at = System.currentTimeMillis()
            }
            say(key, level, a.title() + ". " + firstSentence(a.advice()))
            return a
        }

        /** La alerta de esa clave, o una nueva al principio de la lista (como mucho 30). */
        private fun alertFor(key: String): Alert {
            synchronized(alerts) {
                for (x in alerts) if (x.key == key) return x
                val a = Alert()
                a.key = key
                alerts.add(0, a)
                while (alerts.size > 30) alerts.removeAt(alerts.size - 1)
                return a
            }
        }

        private fun checkDtcs() {
            val e = connection
            lastDtcCheck = System.currentTimeMillis()
            // luz del motor: encendida si la pide cualquiera de los computadores (motor o caja)
            var st: ByteArray? = null
            var anyMil = false
            if (e.supports(0x01)) {
                for (b in e.pidAll(0x01)) if (b.isNotEmpty() && (b[0].toInt() and 0x80) != 0) anyMil = true
                st = e.pid(0x01)
            }
            mil = anyMil
            if (st != null) status01 = st
            val now = e.dtcs(false)
            val pen = e.dtcs(true)
            for (c in now) if (!dtcs.contains(c)) newCode(c, false)
            for (c in pen) if (!pending.contains(c) && !now.contains(c)) newCode(c, true)
            dtcs = now
            pending = pen
        }

        private fun newCode(code: String, isPending: Boolean) {
            val a = app ?: return
            val e = DtcInfo.get(a, code)
            val lvl = if (isPending) WARN else if (e.severity >= 3) CRIT else WARN
            if (!prefs(a).getBoolean("obd_alert_dtc", true)) {
                log("código $code (aviso apagado)")
                DtcInfo.autoExplain(a, code)
                return
            }
            val al = alertFor("dtc_$code")
            synchronized(alerts) {
                al.code = code
                al.pending = isPending
                al.level = lvl
                al.at = System.currentTimeMillis()
            }
            say(al.key, lvl, al.title() + ". " + firstSentence(e.es ?: I18n.t("revisa el detalle en la pantalla")))
            log((if (isPending) "pendiente " else "código ") + code)
            if (!isPending) requestFreeze()      // la «foto» del motor de cuando se guardó el código
            DtcInfo.autoExplain(a, code)
        }

        private fun firstSentence(s: String?): String {
            if (s == null) return ""
            val i = s.indexOf(". ")
            return if (i > 0) s.substring(0, i + 1) else s
        }

        // ── voz y tono ──

        private fun initVoice() {
            if (tts != null) return
            try {
                tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 90)
            } catch (_: Throwable) {
            }
            try {
                tts = TextToSpeech(app, TextToSpeech.OnInitListener { st ->
                    ttsReady = st == TextToSpeech.SUCCESS
                    if (ttsReady) try {
                        tts?.setLanguage(I18n.loc)
                        ttsLoc = I18n.loc
                    } catch (_: Throwable) {
                    }
                })
            } catch (t: Throwable) {
                log("sin voz: $t")
            }
        }

        /** Avisa con tono y voz, sin repetir la misma alerta muy seguido (críticas cada 20 s, el resto cada 2 min). */
        @JvmStatic
        fun say(key: String, level: Int, text: String) {
            val now = System.currentTimeMillis()
            val last = lastSaid[key]
            val gap = if (level == CRIT) 20000L else if (level == WARN) 120000L else 5000L
            if (last != null && now - last < gap) return
            lastSaid[key] = now
            log("aviso: $text")
            try {
                val t = tone
                if (t != null && level > OK) t.startTone(
                    if (level == CRIT) ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK else ToneGenerator.TONE_PROP_BEEP2,
                    if (level == CRIT) 900 else 300
                )
            } catch (_: Throwable) {
            }
            val a = app ?: return
            if (!prefs(a).getBoolean("obd_voice", true)) return
            val t = tts ?: return
            if (!ttsReady) return
            try {
                // la voz toma el idioma de StradaOS de ahora: si el usuario cambió de idioma, leía los números en el anterior
                if (I18n.loc != ttsLoc) {
                    ttsLoc = I18n.loc
                    t.setLanguage(I18n.loc)
                }
                val p = HashMap<String, String>()
                p[TextToSpeech.Engine.KEY_PARAM_STREAM] = AudioManager.STREAM_MUSIC.toString()
                sleepQuiet(if (level > OK) 700 else 0)
                //noinspection deprecation (la versión con Bundle es API 21; StradaOS corre desde 4.1)
                t.speak(text, if (level == CRIT) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, p)
            } catch (_: Throwable) {
            }
        }

        private fun sleepQuiet(ms: Long) {
            if (ms > 0 && Looper.myLooper() !== Looper.getMainLooper()) sleep(ms)
        }

        private fun sleep(ms: Long) {
            try {
                Thread.sleep(ms)
            } catch (_: InterruptedException) {
            }
        }

        /** Resumen de una línea para la notificación. */
        @JvmStatic
        fun summary(): String? {
            if (status != LIVE) return I18n.t(statusMsg)
            val b = StringBuilder()
            for (s in arrayOf(COOLANT, VOLT, RPM)) if (s.has()) {
                if (b.isNotEmpty()) b.append(" · ")
                b.append(s.text()).append(' ').append(s.unit)
            }
            if (dtcs.isNotEmpty()) b.append(" · ").append(dtcs.size).append(' ').append(I18n.t(if (dtcs.size == 1) "código" else "códigos"))
            return b.toString()
        }
    }
}
