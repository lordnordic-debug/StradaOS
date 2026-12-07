package com.stradaos.launcher

import java.util.Locale

/**
 * «Escanear todo lo que entrega el auto»: arma un informe de texto con todo lo que el auto responde por el escáner.
 *
 * - Escáner, protocolo, voltaje, VIN y número de calibración.
 * - Cada PID estándar del modo 01 que el auto dice tener, con su nombre, los bytes crudos y el valor si se conoce.
 * - PIDs de información del modo 09.
 * - Lecturas propias de la marca (Hyundai/Kia y otras): servicio 21 (01–0F) y algunos 22 a los computadores
 *   7E0 (motor) y 7E1 (caja), que es donde suelen estar datos como la temperatura del aceite de la caja. Se guardan
 *   los bytes crudos para compararlos con lo que muestra Torque.
 *
 * Solo usa servicios de lectura (01, 09, 21, 22): nunca escribe, borra ni abre sesiones de diagnóstico.
 */
object Scan {

    fun interface Progress {
        fun on(step: String)
    }

    /** Nombres de los PIDs del modo 01 (SAE J1979). */
    private val NAMES: Array<Array<String>> = arrayOf(
        arrayOf("01", "Estado de la luz del motor y monitores"), arrayOf("03", "Estado del sistema de combustible"),
        arrayOf("04", "Carga del motor (%)"), arrayOf("05", "Temperatura del refrigerante (°C)"),
        arrayOf("06", "Corrección corta de mezcla, banco 1 (%)"), arrayOf("07", "Corrección larga de mezcla, banco 1 (%)"),
        arrayOf("08", "Corrección corta de mezcla, banco 2 (%)"), arrayOf("09", "Corrección larga de mezcla, banco 2 (%)"),
        arrayOf("0A", "Presión de combustible (kPa)"), arrayOf("0B", "Presión del múltiple de admisión MAP (kPa)"),
        arrayOf("0C", "RPM"), arrayOf("0D", "Velocidad (km/h)"), arrayOf("0E", "Avance del encendido (°)"),
        arrayOf("0F", "Temperatura del aire de admisión (°C)"), arrayOf("10", "Flujo de aire MAF (g/s)"),
        arrayOf("11", "Posición del acelerador (%)"), arrayOf("12", "Aire secundario"), arrayOf("13", "Sensores de oxígeno presentes"),
        arrayOf("14", "Sensor de oxígeno 1 (banco 1)"), arrayOf("15", "Sensor de oxígeno 2 (banco 1)"),
        arrayOf("16", "Sensor de oxígeno 3"), arrayOf("17", "Sensor de oxígeno 4"), arrayOf("1C", "Norma OBD del vehículo"),
        arrayOf("1F", "Tiempo desde el arranque (s)"), arrayOf("21", "Distancia con la luz del motor encendida (km)"),
        arrayOf("23", "Presión del riel de combustible (kPa)"), arrayOf("24", "Sensor de oxígeno de banda ancha 1"),
        arrayOf("2C", "EGR comandada (%)"), arrayOf("2E", "Purga EVAP comandada (%)"), arrayOf("2F", "Nivel de combustible (%)"),
        arrayOf("30", "Arranques desde que se borraron los códigos"), arrayOf("31", "Distancia desde que se borraron los códigos (km)"),
        arrayOf("32", "Presión de vapor EVAP (Pa)"), arrayOf("33", "Presión barométrica (kPa)"),
        arrayOf("34", "Sensor de oxígeno de banda ancha 1 (corriente)"), arrayOf("3C", "Temperatura del catalizador, banco 1 (°C)"),
        arrayOf("3E", "Temperatura del catalizador, banco 1 sensor 2 (°C)"), arrayOf("41", "Estado de los monitores en este ciclo"),
        arrayOf("42", "Voltaje del computador (V)"), arrayOf("43", "Carga absoluta (%)"), arrayOf("44", "Relación aire/combustible comandada"),
        arrayOf("45", "Posición relativa del acelerador (%)"), arrayOf("46", "Temperatura exterior (°C)"),
        arrayOf("47", "Posición absoluta del acelerador B (%)"), arrayOf("49", "Posición del pedal D (%)"),
        arrayOf("4A", "Posición del pedal E (%)"), arrayOf("4C", "Acelerador comandado (%)"),
        arrayOf("4D", "Tiempo con la luz del motor encendida (min)"), arrayOf("4E", "Tiempo desde que se borraron los códigos (min)"),
        arrayOf("51", "Tipo de combustible"), arrayOf("52", "Porcentaje de etanol (%)"),
        arrayOf("55", "Corrección corta de la sonda O2 secundaria, banco 1 (%)"),
        arrayOf("56", "Corrección larga de la sonda O2 secundaria, banco 1 (%)"),
        arrayOf("5A", "Posición relativa del pedal (%)"),
        arrayOf("5B", "Batería híbrida (%)"), arrayOf("5C", "Temperatura del aceite del motor (°C)"),
        arrayOf("5D", "Avance de inyección (°)"), arrayOf("5E", "Consumo de combustible (L/h)"),
        arrayOf("61", "Torque pedido (%)"), arrayOf("62", "Torque real (%)"), arrayOf("63", "Torque de referencia (Nm)"),
        arrayOf("A6", "Odómetro (km)")
    )

    @JvmStatic
    fun name(pid: Int): String {
        val k = String.format(Locale.US, "%02X", pid)
        for (n in NAMES) if (n[0] == k) return n[1]
        return "PID $k"
    }

    /** Valor legible de los PIDs más comunes (null = solo bytes crudos). */
    @JvmStatic
    fun value(pid: Int, b: ByteArray?): String? {
        if (b == null || b.isEmpty()) return null
        val a = b[0].toInt() and 0xFF
        val c = if (b.size > 1) b[1].toInt() and 0xFF else 0
        return when (pid) {
            0x01 -> I18n.t(if ((a and 0x80) != 0) "luz encendida" else "luz apagada") + ", " +
                (if ((a and 0x7F) == 1) I18n.t("1 código") else I18n.f("%d códigos", a and 0x7F))
            0x04, 0x11, 0x2C, 0x2E, 0x2F, 0x45, 0x47, 0x49, 0x4A, 0x4C, 0x52, 0x5A, 0x5B ->
                fmt(a * 100f / 255f) + " %"
            0x05, 0x0F, 0x46, 0x5C -> (a - 40).toString() + " °C"
            0x06, 0x07, 0x08, 0x09 -> fmt((a - 128) * 100f / 128f) + " %"
            0x0A -> (a * 3).toString() + " kPa"
            0x0B, 0x33 -> "$a kPa"
            0x0C -> fmt((a * 256 + c) / 4f) + " rpm"
            0x0D -> "$a km/h"
            0x0E -> fmt(a / 2f - 64) + " °"
            0x10 -> fmt((a * 256 + c) / 100f) + " g/s"
            0x1F -> (a * 256 + c).toString() + " s"
            0x21, 0x31 -> (a * 256 + c).toString() + " km"
            0x23 -> ((a * 256 + c) * 10).toString() + " kPa"
            0x30 -> "" + a
            0x3C, 0x3E -> fmt((a * 256 + c) / 10f - 40) + " °C"
            0x41 -> String.format(Locale.US, "%02X %02X %02X %02X", a, c, if (b.size > 2) b[2].toInt() and 0xFF else 0, if (b.size > 3) b[3].toInt() and 0xFF else 0)
            0x42 -> fmt((a * 256 + c) / 1000f) + " V"
            0x43 -> fmt((a * 256 + c) * 100f / 255f) + " %"
            0x4D, 0x4E -> (a * 256 + c).toString() + " min"
            0x55, 0x56 -> fmt((a - 128) * 100f / 128f) + " %"
            0x5E -> fmt((a * 256 + c) / 20f) + " L/h"
            0x03 -> if (a == 1) I18n.t("lazo abierto (motor frío)") else if (a == 2) I18n.t("lazo cerrado (normal)") else if (a == 4) I18n.t("lazo abierto (carga o freno motor)")
                else if (a == 8) I18n.t("lazo abierto por falla") else if (a == 16) I18n.t("lazo cerrado con falla de sensor") else I18n.t("código") + " " + a
            0x14, 0x15, 0x16, 0x17 -> fmt(a / 200f) + " V"
            0x1C -> if (a == 1) "OBD-II (California)" else if (a == 2) "OBD (EPA)" else if (a == 3) I18n.t("OBD y OBD-II") else if (a == 6) I18n.t("EOBD (Europa)")
                else if (a == 7) I18n.t("EOBD y OBD-II") else if (a == 9) I18n.t("EOBD, OBD y OBD-II") else if (a == 13) I18n.t("JOBD (Japón)") else I18n.t("tipo") + " " + a
            0x44 -> fmt((a * 256 + c) / 32768f) + " λ"
            else -> null
        }
    }

    /**
     * Monitores de emisiones del PID 01 (motor bencinero): cuáles tiene el auto y si ya terminaron su prueba.
     * Sirve para saber si pasará la revisión técnica y si se borraron los códigos hace poco.
     */
    @JvmStatic
    fun readiness(st: ByteArray?): String? {
        if (st == null || st.size < 4) return null
        val b = st[1].toInt() and 0xFF
        val c = st[2].toInt() and 0xFF
        val d = st[3].toInt() and 0xFF
        val r = StringBuilder()
        val cont = arrayOf("Fallas de encendido", "Sistema de combustible", "Componentes")
        for (i in 0 until 3) if ((b and (1 shl i)) != 0)
            r.append(if ((b and (0x10 shl i)) != 0) "✗ " else "✓ ").append(I18n.t(cont[i])).append('\n')
        val spark = arrayOf(
            "Catalizador", "Catalizador calefaccionado", "Vapores de combustible (EVAP)", "Aire secundario",
            "Aire acondicionado", "Sensores de oxígeno", "Calefactor de sensores de oxígeno", "Recirculación de gases (EGR)"
        )
        if ((b and 0x08) == 0) for (i in 0 until 8) if ((c and (1 shl i)) != 0)
            r.append(if ((d and (1 shl i)) != 0) "✗ " else "✓ ").append(I18n.t(spark[i])).append('\n')
        return r.toString().trim()
    }

    private fun fmt(v: Float): String = String.format(Locale.US, "%.1f", v)

    private fun hex(b: ByteArray): String {
        val s = StringBuilder()
        for (x in b) s.append(String.format(Locale.US, "%02X ", x.toInt() and 0xFF))
        return s.toString().trim()
    }

    /** Recorre todo y devuelve el informe. Tarda entre 20 s y 2 min según el auto. */
    @JvmStatic
    fun run(elm: Elm, p: Progress): String {
        val r = StringBuilder()
        // 2.47 (Reddit): el informe sale en el idioma elegido en StradaOS (antes, siempre en español)
        r.append(I18n.t("Informe OBD-II de StradaOS")).append(" · ")
            .append(java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(java.util.Date())).append('\n')
        r.append(I18n.t("Escáner")).append(": ").append(elm.version).append('\n')
        r.append(I18n.t("Protocolo")).append(": ").append(elm.protocol).append(if (elm.can) " (CAN)" else "").append('\n')
        r.append(I18n.t("Voltaje en el conector")).append(": ").append(elm.cmd("ATRV", 1500)).append('\n')
        var vin: String? = null
        try {
            vin = elm.vin()
        } catch (_: Throwable) {
        }
        r.append("VIN: ").append(vin ?: I18n.t("el auto no lo entrega")).append("\n\n")

        // ── modo 01: datos en vivo estándar ──
        p.on("Datos estándar (modo 01)…")
        r.append("== ").append(I18n.t("Datos estándar que entrega el auto (modo 01)")).append(" ==\n")
        var n = 0
        for (pid in 1..0xE0) {
            if (pid % 0x20 == 0 || !elm.supports(pid)) continue    // 20, 40… solo dicen qué PIDs hay
            p.on("Modo 01 · PID " + String.format(Locale.US, "%02X", pid))
            val b = elm.pid(pid)
            val v = value(pid, b)
            r.append(String.format(Locale.US, "01%02X  ", pid)).append(I18n.t(name(pid))).append(": ")
                .append(if (b == null) I18n.t("sin respuesta") else if (v != null) v + "   [" + hex(b) + "]" else "[" + hex(b) + "]").append('\n')
            n++
        }
        r.append(I18n.f("%d datos estándar.", n)).append("\n\n")
        val rd = readiness(elm.pid(0x01))
        if (rd != null) r.append("== ").append(I18n.t("Monitores de emisiones (✓ listo, ✗ incompleto)")).append(" ==\n").append(rd).append("\n\n")

        // ── modo 09: información del vehículo ──
        p.on("Información del vehículo (modo 09)…")
        r.append("== ").append(I18n.t("Información (modo 09)")).append(" ==\n")
        val m9 = clean(elm.cmd("0900", 3000))
        r.append("0900 ").append(I18n.t("PIDs disponibles")).append(": ").append(if (m9.contains("NODATA")) I18n.t("el auto no lo entrega") else m9).append('\n')
        r.append("0904 ").append(I18n.t("Calibración")).append(": ").append(ascii(elm.cmd("0904", 4000))).append('\n')
        r.append("090A ").append(I18n.t("Nombre del computador")).append(": ").append(ascii(elm.cmd("090A", 4000))).append("\n\n")

        // ── datos propios de la marca ──
        r.append("== ").append(I18n.t("Datos propios de la marca (crudos)")).append(" ==\n")
        r.append(I18n.t("Para encontrar un dato (por ejemplo la temperatura del aceite de la caja), compara estos bytes con lo que muestra Torque.")).append('\n')
        val heads = arrayOf(arrayOf("7E0", "motor"), arrayOf("7E1", "caja automática"))
        if (elm.can) {
            for (h in heads) {
                elm.cmd("ATSH" + h[0], 1500)
                for (lid in 1..0x0F) probe(elm, p, r, h, String.format(Locale.US, "21%02X", lid))
                for (did in arrayOf("220100", "220101", "220102", "221E1C", "22E001", "22E002")) probe(elm, p, r, h, did)
            }
            elm.cmd("ATSH7DF", 1500)             // de vuelta a la consulta general
        } else {
            r.append(I18n.t("(El auto no usa CAN: estas lecturas no se prueban en este protocolo.)")).append('\n')
        }
        return r.toString()
    }

    private fun probe(elm: Elm, p: Progress, r: StringBuilder, h: Array<String>, cmd: String) {
        p.on(h[0] + " · " + cmd)
        val resp = elm.cmd(cmd, 2000)
        val c = clean(resp)
        if (c.isEmpty() || c.contains("NODATA") || c.contains("ERROR") || c.contains("?") || c.startsWith("7F")) return   // 7F = no lo soporta
        r.append(h[0]).append(" (").append(I18n.t(h[1])).append(") ").append(cmd).append(": ").append(c).append('\n')
    }

    private fun clean(s: String): String = s.replace("\r", " | ").replace(TRAILING_PIPE, "").trim()

    /** Respuesta del modo 09 con texto (calibración, nombre): deja solo letras y números. */
    private fun ascii(resp: String): String {
        if (resp.contains("NODATA")) return I18n.t("el auto no lo entrega")
        val out = StringBuilder()
        for (line in LINES.split(resp)) {
            var l = (if (line.indexOf(':') > 0) line.substring(line.indexOf(':') + 1) else line)
            l = NOT_HEX.replace(l, "")
            if (l.startsWith("49")) l = if (l.length >= 6) l.substring(6) else ""
            var i = 0
            while (i + 2 <= l.length) {
                val ch = Integer.parseInt(l.substring(i, i + 2), 16)
                if (ch >= 0x20 && ch < 0x7F) out.append(ch.toChar())
                i += 2
            }
        }
        val s = out.toString().trim()
        return if (s.isNotEmpty()) s else clean(resp)
    }

    private val LINES = Regex("[\\r\\n]+")
    private val NOT_HEX = Regex("[^0-9A-F]")
    private val TRAILING_PIPE = Regex("\\s+\\|\\s*$")
}
