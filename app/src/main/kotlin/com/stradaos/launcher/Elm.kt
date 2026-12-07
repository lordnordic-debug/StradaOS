package com.stradaos.launcher

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothSocket
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.InterfaceAddress
import java.net.NetworkInterface
import java.net.Socket
import java.util.ArrayList
import java.util.Collections
import java.util.Comparator
import java.util.Locale
import java.util.UUID

/**
 * Conversación con un adaptador ELM327 (el escáner OBD-II barato de Bluetooth o Wi-Fi). Solo usa los modos genéricos
 * de OBD-II, que entienden todos los autos bencineros desde ~2001 en EE. UU. / ~2008 en Latinoamérica:
 * 01 (datos en vivo), 03 y 07 (códigos de falla guardados y pendientes), 04 (borrar códigos) y 09 (VIN).
 *
 * Dirección: "bt:AA:BB:CC:DD:EE:FF" (Bluetooth clásico SPP, emparejado antes en los ajustes del equipo),
 * "tcp:192.168.0.10:35000" (adaptadores Wi-Fi, o el emulador ELM327 del PC: 10.0.2.2 desde el emulador de Android)
 * "usb:VVVV:PPPP" (cable ELM327 USB, 2.31: ver [UsbSerial]) o "demo" (un auto simulado, para probar sin el auto).
 *
 * Todo es bloqueante: se usa desde el hilo de [Obd].
 */
class Elm {

    private var bt: BluetoothSocket? = null
    private var tcp: Socket? = null
    private var usb: UsbSerial? = null
    private var input: InputStream? = null
    private var output: OutputStream? = null
    private var demo: Demo? = null

    /** Protocolo CAN (ISO 15765): cambia cómo vienen los códigos de falla. */
    @JvmField var can = false
    @JvmField var protocol = ""
    @JvmField var version = ""

    /** Protocolo forzado desde Ajustes: «auto» o el número de ATSP (6 = CAN 11 bits/500 kbps). */
    private var protocolPref = "auto"

    /** PIDs del modo 01 que el auto dice tener (bit i = PID i). */
    private val supported = BooleanArray(0xE1)

    /** Cuántos computadores dicen tener cada PID (en el Sorento, el 01, 30 y 31 los tienen el motor y la caja). */
    private val responders = IntArray(0xE1)

    /** Se pueden pedir varios PIDs en una consulta (solo CAN); se apaga si el escáner o el auto no lo entienden. */
    @JvmField var multi = false

    /** Terminar la consulta con el número de tramas de la respuesta; se apaga si el escáner corta antes de tiempo. */
    @JvmField var counted = true

    fun open(addr: String) {
        close()
        if (addr == "demo") {
            demo = Demo()
        } else if (addr.startsWith("tcp:")) {
            val hp = addr.substring(4)
            val c = hp.lastIndexOf(':')
            openTcp(hp.substring(0, c), Integer.parseInt(hp.substring(c + 1)))
        } else if (addr.startsWith("bt:")) {
            val a = BluetoothAdapter.getDefaultAdapter() ?: throw IOException("Este equipo no tiene Bluetooth")
            if (!a.isEnabled) throw IOException("El Bluetooth está apagado")
            val d = a.getRemoteDevice(addr.substring(3))
            try {
                a.cancelDiscovery()
            } catch (_: Throwable) {
            }
            var last: IOException? = null
            // los clones del ELM327 a veces solo aceptan la conexión insegura, otros solo el canal 1 por reflexión
            for (i in 0 until 3) {
                if (bt != null) break
                var s: BluetoothSocket? = null
                try {
                    s = when (i) {
                        0 -> d.createInsecureRfcommSocketToServiceRecord(SPP)
                        1 -> d.createRfcommSocketToServiceRecord(SPP)
                        else -> d.javaClass.getMethod("createRfcommSocket", Integer.TYPE).invoke(d, 1) as BluetoothSocket
                    }
                    s.connect()
                    bt = s
                } catch (t: Throwable) {
                    try {
                        s?.close()
                    } catch (_: Throwable) {
                    }
                    last = t as? IOException ?: IOException(t.toString())
                }
            }
            val socket = bt ?: throw last ?: IOException("No se pudo conectar")
            input = socket.getInputStream()
            output = socket.getOutputStream()
        } else if (addr.startsWith("usb:")) {
            openUsb(addr)
        } else {
            throw IOException("Dirección no válida: $addr")
        }
        init()
    }

    /**
     * 2.31 (#51): cable USB. Busca el cable, espera el permiso de Android (una ventana en la pantalla) y prueba las
     * velocidades hasta que el ELM327 conteste. Sin el cable conectado falla como un escáner Bluetooth apagado.
     */
    private fun openUsb(addr: String) {
        val c = Obd.ctx() ?: throw IOException("Sin conexión")
        val d = UsbSerial.byAddr(c, addr) ?: throw IOException("No veo el cable USB del escáner: revisa que esté conectado")
        if (!UsbSerial.waitPermission(c, d)) throw IOException("Falta el permiso para usar el cable USB: acéptalo en la pantalla")
        val s = UsbSerial.open(c, d)
        usb = s
        val p = Obd.prefs(c)
        val saved = p.getInt("obd_usb_baud", 0)
        val order = ArrayList<Int>()
        if (saved > 0) order.add(saved)
        for (b in BAUDS) if (b != saved) order.add(b)
        for (b in order) {
            try {
                s.setBaud(b)
                s.drain()
                s.out.write("\rATI\r".toByteArray(Charsets.US_ASCII))
                val r = s.readFor(1500).uppercase(Locale.US)
                if (r.contains("ELM") || r.contains("OBD") || r.contains(">")) {
                    if (b != saved) p.edit().putInt("obd_usb_baud", b).apply()
                    input = s.`in`
                    output = s.out
                    return
                }
            } catch (e: IOException) {
                s.close()
                usb = null
                throw e
            }
        }
        s.close()
        usb = null
        throw IOException("El cable USB no responde como un escáner ELM327")
    }

    /**
     * Conexión TCP al ELM327. Primero prueba lo normal; si falla (por ejemplo, porque el equipo tiene internet por
     * otra Wi-Fi y la del escáner no es la red por defecto), vuelve a probar atando el socket a cada dirección local,
     * empezando por la de la misma subred que el escáner. Así funciona con dos tarjetas Wi-Fi a la vez.
     */
    private fun openTcp(host: String, port: Int) {
        var last: IOException? = null
        var s = Socket()
        try {
            s.connect(InetSocketAddress(host, port), 6000)
            use(s)
            return
        } catch (e: IOException) {
            last = e
            try {
                s.close()
            } catch (_: Throwable) {
            }
        }
        var target: InetAddress? = null
        try {
            target = InetAddress.getByName(host)
        } catch (_: Throwable) {
        }
        for (local in localAddresses(target)) {
            s = Socket()
            try {
                s.bind(InetSocketAddress(local, 0))
                s.connect(InetSocketAddress(host, port), 4000)
                use(s)
                return
            } catch (e: IOException) {
                last = e
                try {
                    s.close()
                } catch (_: Throwable) {
                }
            } catch (_: Throwable) {
                try {
                    s.close()
                } catch (_: Throwable) {
                }
            }
        }
        throw last ?: IOException("No se pudo conectar")
    }

    private fun use(s: Socket) {
        tcp = s
        s.soTimeout = 8000
        input = s.getInputStream()
        output = s.getOutputStream()
    }

    /** Direcciones IPv4 locales, primero las que comparten los tres primeros números con el escáner. */
    private fun localAddresses(target: InetAddress?): List<InetAddress> {
        val out = ArrayList<InetAddress>()
        try {
            val nis = NetworkInterface.getNetworkInterfaces() ?: Collections.emptyEnumeration()
            for (ni in Collections.list(nis)) {
                if (!ni.isUp || ni.isLoopback) continue
                for (ia in ni.interfaceAddresses) {
                    val a = ia.address
                    if (a is Inet4Address && !a.isLoopbackAddress) out.add(a)
                }
            }
        } catch (_: Throwable) {
        }
        val t = target?.address
        out.sortWith(Comparator { a, b -> same24(b, t) - same24(a, t) })
        return out
    }

    private fun same24(a: InetAddress, t: ByteArray?): Int {
        if (t == null || t.size != 4) return 0
        val x = a.address
        return if (x.size == 4 && x[0] == t[0] && x[1] == t[1] && x[2] == t[2]) 1 else 0
    }

    fun protocol(p: String?) {
        protocolPref = p ?: "auto"
    }

    private fun init() {
        val z = cmd("ATZ", 4000)          // reinicio: responde «ELM327 v1.5»
        version = z.replace("ATZ", "").trim()
        cmd("ATE0", 1500)                    // sin eco
        cmd("ATL0", 1500)                    // sin saltos de línea extra
        cmd("ATS0", 1500)                    // sin espacios
        cmd("ATH0", 1500)                    // sin encabezados
        cmd("ATAT1", 1500)                   // tiempos de espera adaptativos
        // protocolo automático o forzado (Kia Sorento 2010: ATSP6 = CAN 11 bits/500 kbps)
        val sp = when (protocolPref) {
            "6" -> "ATSP6"
            "7" -> "ATSP7"
            "8" -> "ATSP8"
            "9" -> "ATSP9"
            else -> "ATSP0"
        }
        cmd(sp, 1500)
        // la primera consulta busca el protocolo del auto (puede tardar varios segundos)
        val r = cmd("0100", 15000)
        if (r.contains("UNABLETOCONNECT") || r.contains("NODATA") || r.contains("ERROR"))
            throw IOException("El escáner no logra hablar con el auto. ¿Está el contacto puesto?")
        val dp = cmd("ATDPN", 1500).replace("A", "")
        can = dp.isNotEmpty() && dp[0] >= '6' && dp[0] <= '9'
        protocol = cmd("ATDP", 1500)
        java.util.Arrays.fill(supported, false)
        java.util.Arrays.fill(responders, 0)
        readSupported(r, 0x00)
        var base = 0x20
        while (base <= 0xC0) {
            if (!supported[base]) break      // el último PID de cada bloque dice si existe el siguiente bloque
            readSupported(cmd(String.format(Locale.US, "01%02X", base), 3000), base)
            base += 0x20
        }
        multi = can
        counted = true
    }

    /**
     * PIDs disponibles. Pueden responder varios computadores a la vez (motor y caja automática, como en el Kia
     * Sorento): se juntan todos, si no, quedaría solo lo que dice el primero en contestar.
     */
    private fun readSupported(resp: String, base: Int) {
        for (b in allData(resp, 0x41, base)) {
            if (b.size < 4) continue
            for (i in 0 until 32)
                if ((b[i / 8].toInt() and (0x80 shr (i % 8))) != 0) {
                    supported[base + i + 1] = true
                    responders[base + i + 1]++
                }
        }
    }

    fun supports(pid: Int): Boolean = pid > 0 && pid < supported.size && supported[pid]

    /**
     * Consulta un PID del modo 01. Devuelve los bytes de datos (sin «41 PID») o null si el auto no responde. Si
     * contestan varios computadores, se queda con la respuesta más completa (la del motor, en el PID 01).
     */
    fun pid(pid: Int): ByteArray? {
        var best: ByteArray? = null
        var bestScore = -1
        for (b in allData(cmd(String.format(Locale.US, "01%02X", pid), 3000), 0x41, pid)) {
            var score = 0
            for (x in b) if (x.toInt() != 0) score++
            if (score > bestScore) {
                best = b
                bestScore = score
            }
        }
        return best
    }

    /**
     * Hasta 6 PIDs del modo 01 en una sola consulta (ISO 15765-4, solo CAN). Tarda casi lo mismo que un PID suelto:
     * en un Kia Sorento 2010 con un ELM327 Wi-Fi, 6 PIDs en ~60 ms contra ~85 ms por cada PID. Si los PIDs los tiene
     * un solo computador, la consulta termina con el número de tramas de la respuesta y el ELM327 no se queda
     * esperando por si contesta otro. Devuelve PID → bytes de datos; vacío si no llegó nada que corresponda.
     */
    fun pids(list: IntArray): MutableMap<Int, ByteArray> {
        val q = StringBuilder("01")
        var bytes = 1
        var alone = true
        for (p in list) {
            q.append(String.format(Locale.US, "%02X", p))
            bytes += 1 + LEN[p]
            if (responders[p] > 1) alone = false
        }
        // una trama CAN lleva 7 bytes; si no cabe, la primera lleva 6 y las siguientes 7
        val plain = q.toString()
        val withCount = alone && counted
        if (withCount) q.append(Integer.toHexString(if (bytes <= 7) 1 else 1 + bytes / 7).uppercase(Locale.US))
        // el Sorento contesta en ~60 ms (lo más lento medido: ~600 ms). Sin el número de tramas el escáner espera por
        // si contesta otro computador: más margen
        lastTimeout = false
        var r = soft(q.toString(), if (withCount) 1200 else 2000)
        // un clon que no entiende el número de tramas contesta «?»: se deja de indicar y se repite sin él (sin esto,
        // cinco «?» seguidos apagarían la lectura agrupada aunque el escáner sí la entienda)
        if (withCount && r != null && r.contains("?")) {
            counted = false
            Obd.log("el escáner no entiende el número de tramas: se deja de indicar")
            r = soft(plain, 2000)
        }
        if (r == null) {
            // #77 (ELM327 v1.5 clon, Golf VI): hay clones que nunca contestan una consulta de varios PIDs. Antes esto
            // contaba como «respuesta perdida» y a la tercera se reconectaba (cada ~5 s, sin fin). Ahora no: queda
            // marcado y Obd decide si vuelve a la lectura de a uno
            lastTimeout = true
            lastSilent = false
            return HashMap()
        }
        lastSilent = r.isEmpty() || r.contains("NODATA")
        return multiData(r, list)
    }

    /** La última consulta agrupada no trajo nada porque el auto no contestó (contacto apagado), no por no entenderla. */
    @JvmField var lastSilent = false

    /** La última consulta agrupada se quedó sin respuesta (ni el «>»): el escáner no la entiende o se colgó con ella. */
    @JvmField var lastTimeout = false

    /**
     * Como [cmd], pero si no llega el «>» no cuenta como respuesta perdida: devuelve null después de comprobar
     * que el escáner sigue vivo. Solo lanza la excepción si tampoco contesta a eso.
     */
    @Synchronized
    private fun soft(c: String, timeoutMs: Int): String? {
        demo?.let { return it.answer(c) }
        val o = output ?: throw IOException("Sin conexión")
        val i = input ?: throw IOException("Sin conexión")
        while (i.available() > 0) i.read()
        o.write((c + "\r").toByteArray(Charsets.US_ASCII))
        o.flush()
        val r = readPrompt(timeoutMs)
        if (r == null) {
            if (!resync()) throw IOException("El escáner no responde")
            return null
        }
        val s = r.uppercase(Locale.US).replace("SEARCHING...", "").replace(" ", "")
        if (s.contains("STOPPED")) return ""
        return s.trim()
    }

    /** Todas las respuestas a un PID (una por computador que contesta). */
    fun pidAll(pid: Int): List<ByteArray> =
        allData(cmd(String.format(Locale.US, "01%02X", pid), 3000), 0x41, pid)

    /** Códigos de falla: modo 03 (confirmados) o 07 (pendientes). */
    fun dtcs(pending: Boolean): MutableList<String> {
        val r = cmd(if (pending) "07" else "03", 5000)
        val codes = ArrayList<String>()
        val head = if (pending) 0x47 else 0x43
        // respuesta larga en CAN (varios códigos): viene en tramas «0:…», «1:…» que hay que juntar
        val chunks = ArrayList<String>()
        if (r.indexOf(':') > 0) {
            val all = StringBuilder()
            for (line in SPLIT_LINES.split(r)) if (line.indexOf(':') > 0) all.append(line.substring(line.indexOf(':') + 1))
            chunks.add(all.toString())
        } else {
            for (line in SPLIT_LINES.split(r)) chunks.add(line)      // una línea por computador (motor, caja…)
        }
        for (chunk in chunks) {
            var l = NOT_HEX.replace(chunk, "")
            if (!l.startsWith(String.format(Locale.US, "%02X", head))) continue
            l = l.substring(2)
            if (can && l.length >= 2) l = l.substring(2)            // en CAN el primer byte es la cantidad
            var i = 0
            while (i + 4 <= l.length) {
                val v = Integer.parseInt(l.substring(i, i + 4), 16)
                if (v != 0) {
                    val c = "PCBU"[v shr 14] + String.format(Locale.US, "%04X", v and 0x3FFF)
                    if (!codes.contains(c)) codes.add(c)
                }
                i += 4
            }
        }
        return codes
    }

    /** Dato guardado al registrarse el código (modo 02, cuadro 0). Devuelve los bytes del dato o null. */
    fun freeze(pid: Int): ByteArray? {
        val b = data(cmd(String.format(Locale.US, "02%02X00", pid), 3000), 0x42, pid)
        if (b == null || b.size < 2) return null
        val out = ByteArray(b.size - 1)                 // el primer byte es el número de cuadro
        System.arraycopy(b, 1, out, 0, out.size)
        return out
    }

    /** Borra los códigos y apaga la luz del motor (modo 04). */
    fun clear(): Boolean = cmd("04", 5000).contains("44")

    /** VIN (modo 09 PID 02); null si el auto no lo entrega (muchos anteriores a 2008). */
    fun vin(): String? {
        val r = cmd("0902", 5000)
        val hex = StringBuilder()
        val frames = r.indexOf(':') > 0   // CAN: tramas «0:…» que se juntan; sin CAN: una línea por trozo
        for (line in SPLIT_LINES.split(r)) {
            if (frames && line.indexOf(':') < 0) continue      // la primera línea es el largo total
            var l = (if (frames) line.substring(line.indexOf(':') + 1) else line)
            l = NOT_HEX.replace(l, "")
            if (l.startsWith("4902")) l = if (l.length >= 6) l.substring(6) else ""   // «49 02» + nº de mensaje
            hex.append(l)
        }
        val vin = StringBuilder()
        var i = 0
        while (i + 2 <= hex.length) {
            val ch = Integer.parseInt(hex.substring(i, i + 2), 16)
            if ((ch >= '0'.code && ch <= '9'.code) || (ch >= 'A'.code && ch <= 'Z'.code)) vin.append(ch.toChar())
            i += 2
        }
        val v = vin.toString()
        return if (v.length >= 17) v.substring(v.length - 17) else null
    }

    /** Bytes de datos de cada línea que trae «modo PID» (una por computador). */
    private fun allData(resp: String, mode: Int, pid: Int): List<ByteArray> {
        val out = ArrayList<ByteArray>()
        val key = String.format(Locale.US, "%02X%02X", mode, pid)
        for (line in SPLIT_LINES.split(resp)) {
            var l = NOT_HEX.replace(line, "")
            val at = l.indexOf(key)
            if (at < 0) continue
            l = l.substring(at + 4)
            val b = ByteArray(l.length / 2)
            for (i in b.indices) b[i] = Integer.parseInt(l.substring(i * 2, i * 2 + 2), 16).toByte()
            out.add(b)
        }
        return out
    }

    /** Bytes de datos de la primera línea que empieza con «modo PID». */
    private fun data(resp: String, mode: Int, pid: Int): ByteArray? {
        val key = String.format(Locale.US, "%02X%02X", mode, pid)
        for (line in SPLIT_LINES.split(resp)) {
            var l = NOT_HEX.replace(line, "")
            val at = l.indexOf(key)
            if (at < 0) continue
            l = l.substring(at + 4)
            val b = ByteArray(l.length / 2)
            for (i in b.indices) b[i] = Integer.parseInt(l.substring(i * 2, i * 2 + 2), 16).toByte()
            return b
        }
        return null
    }

    /** Envía un comando y lee hasta el «>» del ELM327. Devuelve la respuesta en mayúsculas, sin espacios. */
    @Synchronized
    fun cmd(c: String, timeoutMs: Int): String {
        demo?.let { return it.answer(c) }
        val o = output ?: throw IOException("Sin conexión")
        val i = input ?: throw IOException("Sin conexión")
        while (i.available() > 0) i.read()                      // restos de la respuesta anterior
        o.write((c + "\r").toByteArray(Charsets.US_ASCII))
        o.flush()
        val r = readPrompt(timeoutMs)
        if (r == null) {
            // No llegó el «>». El ELM327 clon a veces se traga una respuesta (viaje del 21-nov en el Sorento: 4 veces en
            // 20 min). Antes de darlo por perdido (reconectar tarda ~10 s y avisa por voz) se le pregunta algo
            // inofensivo: si contesta, esta consulta queda vacía y se sigue. A la tercera seguida, sí se reconecta.
            if (++lost >= 3 || !resync()) throw IOException("El escáner no responde")
            return ""
        }
        lost = 0
        val s = r.uppercase(Locale.US).replace("SEARCHING...", "").replace(" ", "")
        if (s.contains("STOPPED")) return ""
        return s.trim()
    }

    /** Respuestas seguidas que no llegaron. */
    private var lost = 0

    /** Lee hasta el «>»; null si no llega a tiempo. */
    private fun readPrompt(timeoutMs: Int): String? {
        val i = input ?: throw IOException("Sin conexión")
        val b = StringBuilder()
        val end = System.currentTimeMillis() + timeoutMs
        tcp?.soTimeout = Math.max(200, timeoutMs)
        while (true) {
            if (i.available() > 0 || tcp != null) {
                val ch: Int
                try {
                    ch = i.read()
                } catch (_: java.net.SocketTimeoutException) {
                    return null
                }
                if (ch < 0) throw IOException("El escáner cerró la conexión")
                if (ch == '>'.code) return b.toString()
                b.append(ch.toChar())
                if (System.currentTimeMillis() > end + 2000) return null     // habla sin terminar nunca
            } else {
                if (System.currentTimeMillis() > end) return null
                try {
                    Thread.sleep(8)
                } catch (_: InterruptedException) {
                    throw IOException("Interrumpido")
                }
            }
        }
    }

    /** ¿Sigue vivo? Le pide su versión y descarta lo que llegue tarde (la respuesta perdida, si aparece). */
    private fun resync(): Boolean {
        return try {
            val i = input ?: return false
            val o = output ?: return false
            Thread.sleep(150)
            while (i.available() > 0) i.read()
            o.write("ATI\r".toByteArray(Charsets.US_ASCII))
            o.flush()
            if (readPrompt(1500) == null) return false
            Thread.sleep(100)
            while (i.available() > 0) i.read()
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun close() {
        try {
            bt?.close()
        } catch (_: Throwable) {
        }
        try {
            tcp?.close()
        } catch (_: Throwable) {
        }
        try {
            usb?.close()
        } catch (_: Throwable) {
        }
        bt = null
        tcp = null
        usb = null
        input = null
        output = null
        demo = null
    }

    /**
     * Auto simulado: motor que calienta normal, sube una cuesta (más carga y temperatura), deja de cargar el
     * alternador y guarda un código de la caja. Sirve para ver todas las alertas sin salir de la casa.
     */
    class Demo {
        @JvmField val t0 = System.currentTimeMillis()
        @JvmField var cleared = false

        fun t(): Double = (System.currentTimeMillis() - t0) / 1000.0

        fun answer(c: String): String {
            try {
                Thread.sleep(25)
            } catch (_: InterruptedException) {
            }
            val t = t()
            val volt = if (t > 100) Math.max(11.6, 14.2 - (t - 100) * 0.04) else 14.2
            if (c == "ATRV") return String.format(Locale.US, "%.1fV", volt)
            if (c.startsWith("AT")) return if (c == "ATZ") "ELM327v1.5(demo)" else if (c == "ATDPN") "A6" else if (c == "ATDP") "ISO15765-4(CAN11/500)" else "OK"
            val climb = if (t > 40 && t < 140) 1.0 else 0.0
            if (c == "0100") return "4100BE3FA813"
            if (c == "0120") return "41208003A011"
            if (c == "0140") return "4140F4000004"   // incluye 5E (consumo del motor)
            if (c == "03") return if (!cleared && t > 70) "43010711" else "4300"
            if (c == "07") return if (!cleared && t > 55) "47010711" else "4700"
            if (c == "04") {
                cleared = true
                return "44"
            }
            if (c.startsWith("21")) return if (c == "2101") "6101FF00A55A3C7B0000" else "7F2112"   // dato propio de la marca de ejemplo
            if (c.startsWith("22")) return "7F2231"
            if (c == "0902") return "014\r0:49020144454D\r1:4F305354524144\r2:414F5330303031"
            if (c.length == 6 && c.startsWith("02") && c.endsWith("00")) {
                // freeze frame: lo que había cuando se guardó el P0711 (motor caliente subiendo la cuesta)
                if (cleared || t < 70) return "NODATA"
                val fp = Integer.parseInt(c.substring(2, 4), 16)
                return when (fp) {
                    0x02 -> "4202000711"
                    0x04 -> "420400" + hex1(88 * 2.55)
                    0x05 -> "420500" + hex1(98.0 + 40)
                    0x0C -> "420C00" + hex2(3300.0 * 4)
                    0x0D -> "420D00" + hex1(38.0)
                    0x11 -> "421100" + hex1(46 * 2.55)
                    0x42 -> "424200" + hex2(14100.0)
                    else -> "NODATA"
                }
            }
            if (c.startsWith("01") && c.length > 4) {
                // varios PIDs en una consulta (el número final de tramas, si viene, se ignora): una línea «41…»
                val all = StringBuilder("41")
                var i = 2
                while (i + 2 <= c.length) {
                    val one = answer("01" + c.substring(i, i + 2))
                    if (one.startsWith("41")) all.append(one.substring(2))
                    i += 2
                }
                return if (all.length > 2) all.toString() else "NODATA"
            }
            if (c.length != 4 || !c.startsWith("01")) return "NODATA"
            val pid = Integer.parseInt(c.substring(2), 16)
            val rpm = 1900 + climb * 1500 + 120 * Math.sin(t / 3)
            // calienta hasta 90 °C, en la cuesta sube hasta 110 °C y después baja de nuevo a 90 °C
            val cool = if (t < 60) Math.min(25 + t * 3, 90.0) else if (t < 140) 90 + (t - 60) * 0.25 else Math.max(90.0, 110 - (t - 140) * 0.5)
            return when (pid) {
                0x01 -> "4101" + (if (!cleared && t > 70) "81" else "00") + "076500"
                0x04 -> "4104" + hex1((50 + climb * 40 + 5 * Math.sin(t)) * 2.55)
                0x05 -> "4105" + hex1(cool + 40)
                0x06 -> "4106" + hex1(128 + (2 + 3 * Math.sin(t / 2)) * 1.28)
                0x07 -> "4107" + hex1(128 + (if (t > 30) 12 else 4) * 1.28)
                0x0C -> "410C" + hex2(rpm * 4)
                0x0D -> "410D" + hex1(55 - climb * 20 + 5 * Math.sin(t / 5))
                0x0F -> "410F" + hex1(32.0 + 40)
                0x10 -> "4110" + hex2((9 + climb * 12) * 100)
                0x11 -> "4111" + hex1((18 + climb * 30) * 2.55)
                0x2F -> "412F" + hex1(Math.max(5.0, 40 - t * 0.05) * 2.55)
                0x42 -> "4142" + hex2(volt * 1000)
                0x46 -> "4146" + hex1(14.0 + 40)
                0x03 -> "41030200"
                0x0B -> "410B" + hex1(35 + climb * 50)
                0x0E -> "410E" + hex1((12 + 4 * Math.sin(t)) * 2 + 128)
                0x13 -> "411303"
                0x15 -> "4115" + hex1(0.45 / 0.005 + 40 * Math.sin(t * 2)) + "FF"
                0x1C -> "411C06"
                0x1F -> "411F" + hex2(t)
                0x21 -> "4121" + hex2(if (!cleared && t > 70) (t - 70) / 60 else 0.0)
                0x30 -> "41300C"
                0x31 -> "4131" + hex2(1840.0)
                0x33 -> "4133" + hex1(78.0)
                0x3C -> "413C" + hex2((480 + climb * 120 + 40) * 10)
                0x41 -> "414100076504"
                0x43 -> "4143" + hex2((40 + climb * 35) * 2.55)
                0x44 -> "4144" + hex2(32768.0)
                0x5E -> "415E" + hex2((9 + climb * 12) * 3600 / (14.7 * 745) * 20)
                else -> "NODATA"
            }
        }

        companion object {
            @JvmStatic
            fun hex1(v: Double): String =
                String.format(Locale.US, "%02X", Math.max(0, Math.min(255, Math.round(v).toInt())))

            @JvmStatic
            fun hex2(v: Double): String =
                String.format(Locale.US, "%04X", Math.max(0, Math.min(65535, Math.round(v).toInt())))
        }
    }

    companion object {
        private val SPP: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

        /**
         * Bytes de datos de cada PID del modo 01 (SAE J1979), para separar una respuesta con varios PIDs. 0 = desconocido
         * o mapa de PIDs disponibles: esos se piden de a uno.
         */
        @JvmField
        val LEN = IntArray(0x60)

        init {
            val t = arrayOf(
                intArrayOf(0x01, 4), intArrayOf(0x02, 2), intArrayOf(0x03, 2), intArrayOf(0x04, 1), intArrayOf(0x05, 1),
                intArrayOf(0x06, 1), intArrayOf(0x07, 1), intArrayOf(0x08, 1), intArrayOf(0x09, 1),
                intArrayOf(0x0A, 1), intArrayOf(0x0B, 1), intArrayOf(0x0C, 2), intArrayOf(0x0D, 1), intArrayOf(0x0E, 1),
                intArrayOf(0x0F, 1), intArrayOf(0x10, 2), intArrayOf(0x11, 1), intArrayOf(0x12, 1), intArrayOf(0x13, 1),
                intArrayOf(0x1C, 1), intArrayOf(0x1D, 1), intArrayOf(0x1E, 1), intArrayOf(0x1F, 2), intArrayOf(0x21, 2),
                intArrayOf(0x22, 2), intArrayOf(0x23, 2), intArrayOf(0x2C, 1), intArrayOf(0x2D, 1), intArrayOf(0x2E, 1),
                intArrayOf(0x2F, 1), intArrayOf(0x30, 1), intArrayOf(0x31, 2), intArrayOf(0x32, 2), intArrayOf(0x33, 1),
                intArrayOf(0x41, 4), intArrayOf(0x42, 2), intArrayOf(0x43, 2), intArrayOf(0x44, 2), intArrayOf(0x45, 1),
                intArrayOf(0x46, 1), intArrayOf(0x47, 1), intArrayOf(0x48, 1), intArrayOf(0x49, 1), intArrayOf(0x4A, 1),
                intArrayOf(0x4B, 1), intArrayOf(0x4C, 1), intArrayOf(0x4D, 2), intArrayOf(0x4E, 2), intArrayOf(0x4F, 4),
                intArrayOf(0x50, 4), intArrayOf(0x51, 1), intArrayOf(0x52, 1), intArrayOf(0x53, 2), intArrayOf(0x54, 2),
                intArrayOf(0x59, 2), intArrayOf(0x5A, 1), intArrayOf(0x5B, 1), intArrayOf(0x5C, 1), intArrayOf(0x5D, 2),
                intArrayOf(0x5E, 2), intArrayOf(0x5F, 1)
            )
            for (e in t) LEN[e[0]] = e[1]
            for (p in 0x14..0x1B) LEN[p] = 2      // sondas O2 (voltaje y corrección)
            for (p in 0x24..0x2B) LEN[p] = 4      // sondas O2 de banda ancha
            for (p in 0x34..0x3B) LEN[p] = 4
            for (p in 0x3C..0x3F) LEN[p] = 2      // temperaturas del catalizador
            for (p in 0x55..0x58) LEN[p] = 2      // correcciones de la sonda 2
        }

        /** Velocidades que usan los cables ELM327 USB; 38400 es la más común. La que funcionó se recuerda. */
        private val BAUDS = intArrayOf(38400, 115200, 9600, 57600, 230400, 500000)

        private val SPLIT_LINES = Regex("[\\r\\n]+")
        private val NOT_HEX = Regex("[^0-9A-F]")
        private val THREE_HEX = Regex("[0-9A-F]{3}")

        /** true si el PID se puede pedir junto con otros. */
        @JvmStatic
        fun groupable(pid: Int): Boolean = pid > 0 && pid < LEN.size && LEN[pid] > 0

        /**
         * Separa la respuesta a una consulta de varios PIDs. Larga: «00E», «0:41…», «1:…» (tramas ISO-TP que se juntan
         * hasta el largo de la primera línea); corta: una sola línea «41…». Si contestan dos computadores se queda con la
         * respuesta que trae más PIDs de los pedidos; si las tramas vienen mezcladas, con ninguna (se piden de a uno).
         */
        @JvmStatic
        fun multiData(resp: String, asked: IntArray): MutableMap<Int, ByteArray> {
            val candidates = ArrayList<String>()
            val frames = StringBuilder()
            var total = -1
            var next = 0
            var mixed = false
            for (line in SPLIT_LINES.split(resp)) {
                val l = line.trim()
                if (l.length > 2 && l[1] == ':') {
                    if (Character.digit(l[0], 16) != (next and 0xF)) mixed = true
                    next++
                    frames.append(l.substring(2))
                } else if (THREE_HEX.matches(l)) {
                    if (total >= 0) mixed = true
                    total = Integer.parseInt(l, 16)
                } else if (l.startsWith("41")) {
                    candidates.add(l)
                }
            }
            if (frames.isNotEmpty() && !mixed)
                candidates.add(if (total > 0 && frames.length > total * 2) frames.substring(0, total * 2) else frames.toString())
            var best: MutableMap<Int, ByteArray> = HashMap()
            for (c in candidates) {
                val m = split(NOT_HEX.replace(c, ""), asked)
                if (m.size > best.size) best = m
            }
            return best
        }

        /** «41 PID datos PID datos…» → PID → datos, solo con los PIDs pedidos y mientras los largos calcen. */
        private fun split(hex: String, asked: IntArray): MutableMap<Int, ByteArray> {
            val out = HashMap<Int, ByteArray>()
            if (!hex.startsWith("41")) return out
            var i = 2
            while (i + 2 <= hex.length) {
                val p = Integer.parseInt(hex.substring(i, i + 2), 16)
                var wanted = false
                for (a in asked) if (a == p) wanted = true
                if (!wanted || !groupable(p) || i + 2 + LEN[p] * 2 > hex.length) break
                val b = ByteArray(LEN[p])
                for (k in b.indices) b[k] = Integer.parseInt(hex.substring(i + 2 + k * 2, i + 4 + k * 2), 16).toByte()
                out[p] = b
                i += 2 + LEN[p] * 2
            }
            return out
        }


        /**
         * Valor de un PID del modo 01 a partir de sus bytes de datos; null si no es un dato que se muestre. El PID 03
         * (sistema de combustible) da el primer byte: 1 lazo abierto en frío, 2 lazo cerrado, 4 lazo abierto por
         * desaceleración o carga, 8 lazo abierto por falla, 16 lazo cerrado con falla de una sonda.
         */
        @JvmStatic
        fun value(pid: Int, b: ByteArray?): Float? {
            if (b == null || b.isEmpty()) return null
            val a = b[0].toInt() and 0xFF
            val c = if (b.size > 1) b[1].toInt() and 0xFF else 0
            return when (pid) {
                0x04, 0x11, 0x2E, 0x2F, 0x45, 0x47, 0x49, 0x4A, 0x4C -> a * 100f / 255f
                0x43 -> (a * 256 + c) * 100f / 255f
                0x05, 0x0F, 0x46, 0x5C -> a - 40f
                0x06, 0x07, 0x55, 0x56 -> (a - 128) * 100f / 128f
                0x0B, 0x30, 0x33 -> a.toFloat()
                0x0C -> (a * 256 + c) / 4f
                0x0D, 0x03 -> a.toFloat()
                0x0E -> a / 2f - 64f
                0x10 -> (a * 256 + c) / 100f
                0x14, 0x15 -> a / 200f
                0x1F, 0x21, 0x31, 0x4D, 0x4E -> (a * 256 + c).toFloat()
                0x3C, 0x3E -> (a * 256 + c) / 10f - 40f
                0x44 -> (a * 256 + c) / 32768f
                0x42 -> if (b.size >= 2) (a * 256 + c) / 1000f else null
                0x5E -> (a * 256 + c) / 20f
                // odómetro (#52): 4 bytes en décimas de km
                0xA6 -> if (b.size >= 4) {
                    ((a.toLong() shl 24) or (c.toLong() shl 16) or ((b[2].toInt() and 0xFF).toLong() shl 8) or (b[3].toInt() and 0xFF).toLong()) / 10f
                } else null
                else -> null
            }
        }
    }
}
