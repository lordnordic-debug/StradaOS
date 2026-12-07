package com.stradaos.launcher

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InterfaceAddress
import java.net.NetworkInterface
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.ArrayList

/**
 * Protocolo de «Pantalla del celular» (2.44, StradaOS Link). Todo va por la red local, sin internet ni servidores:
 *
 * Descubrimiento (UDP 47321, texto UTF-8 con campos separados por «\n»):
 *   celular → difusión: «SOSL\n1\nPROBE»
 *   pantalla → respuesta directa y aviso cada 2 s por difusión: «SOSL\n1\nHERE\n<puerto TCP>\n<nombre>\n<id>»
 *
 * Sesión (TCP 47322, la pantalla es el servidor). Cada mensaje: tipo (1 byte), largo (4 bytes, big endian), datos.
 *   CHALLENGE pantalla→celular: versión (1), número al azar (32), ancho y alto de la pantalla en píxeles (2+2), nombre (UTF),
 *             y desde la 2.45 las capacidades de la pantalla (4; CAP_TOUCH = acepta tocar el celular desde aquí)
 *   AUTH      celular→pantalla: versión (1), versión de la app (UTF), nombre del celular (UTF), firma (2 + bytes),
 *             y desde Link 1.1 las capacidades del celular (4). Los dos lados ignoran lo que sobra al final, así que
 *             StradaOS 2.44 con Link 1.1 y StradaOS 2.45 con Link 1.0.x siguen funcionando (solo ver).
 *             La firma es SHA256withRSA sobre «SOSL1» + número al azar + nombre del celular (UTF-8), con la llave de
 *             StradaOS Link oficial: así StradaOS solo muestra la app oficial (la versión de prueba acepta además la
 *             llave de las pruebas automáticas).
 *   WELCOME / REJECT (motivo, 1)  pantalla→celular
 *   CONFIG    celular→pantalla: ancho y alto del video (2+2) + SPS/PPS de H.264 (Annex B)
 *   FRAME     celular→pantalla: banderas (1; 1 = cuadro clave), tiempo en µs (8), cuadro H.264 (Annex B)
 *   KEYFRAME  pantalla→celular: pide un cuadro clave (al abrir el panel o tras perder cuadros)
 *   VIEW      pantalla→celular: 1 = el panel está a la vista, 0 = escondido (el celular deja de mandar video)
 *   DEC_FAIL  pantalla→celular: ancho y alto (2+2) que el decodificador no aceptó; el celular baja la resolución
 *   FPS       pantalla→celular (2.44 r8): cuadros por segundo (1) que la pantalla alcanza a mostrar; el celular manda
 *             exactamente ese ritmo (30 al conectar). Las versiones que no lo conocen lo ignoran.
 *   CTRL      celular→pantalla (2.45, solo si los dos anunciaron CAP_TOUCH): estado del control táctil (1):
 *             CTRL_OFF = falta activar la accesibilidad de StradaOS Link, CTRL_ON = listo, CTRL_NO = el celular no
 *             puede (Android 5-6). Se manda al conectar y cada vez que cambia.
 *   TOUCH     pantalla→celular (2.45): acción (1: T_DOWN, T_MOVE, T_UP, T_CANCEL), x e y (2+2, de 0 a 65535 dentro del
 *             cuadro de video), ancho y alto del video que se tocó (2+2; si el celular ya giró, el toque se descarta)
 *   KEY       pantalla→celular (2.45): botón del sistema (1: K_BACK, K_HOME, K_RECENTS)
 *   ROTATE    pantalla→celular (2.45 r2, si el celular anunció CAP_ROTATE): 1 = poner el celular en horizontal,
 *             0 = dejarlo como el usuario lo tenga (vertical o girando solo)
 *   ORIENT    celular→pantalla (2.45 r2): bandera (1): ORIENT_CAN = puede girar (tiene el permiso «Mostrar sobre otras
 *             apps»), ORIENT_LAND = está forzado a horizontal. Al conectar y cada vez que cambia.
 *   PING/PONG en los dos sentidos: 8 bytes que se devuelven tal cual (para medir la demora)
 *   BYE       cualquiera de los dos: se termina la sesión
 */
class Link private constructor() {

    class Msg(@JvmField val type: Int, @JvmField val data: ByteArray)

    companion object {
        const val VERSION = 1
        const val UDP_PORT = 47321
        const val TCP_PORT = 47322
        const val MAGIC = "SOSL"

        const val CHALLENGE = 0x01
        const val AUTH = 0x02
        const val WELCOME = 0x03
        const val REJECT = 0x04
        const val CONFIG = 0x10
        const val FRAME = 0x11
        const val KEYFRAME = 0x12
        const val VIEW = 0x13
        const val DEC_FAIL = 0x14
        const val FPS = 0x15
        const val CTRL = 0x16
        const val TOUCH = 0x17
        const val KEY = 0x18
        const val ROTATE = 0x19
        const val ORIENT = 0x1A
        const val PING = 0x20
        const val PONG = 0x21
        const val BYE = 0x30

        /** 2.45: capacidades que se anuncian en el saludo (CHALLENGE / AUTH). */
        const val CAP_TOUCH = 1
        const val CAP_ROTATE = 2
        const val ORIENT_CAN = 1
        const val ORIENT_LAND = 2
        const val CTRL_OFF = 0
        const val CTRL_ON = 1
        const val CTRL_NO = 2
        const val T_DOWN = 0
        const val T_MOVE = 1
        const val T_UP = 2
        const val T_CANCEL = 3
        const val K_BACK = 1
        const val K_HOME = 2
        const val K_RECENTS = 3

        const val R_SIGNATURE = 1
        const val R_VERSION = 2
        const val R_BUSY = 3
        const val MAX_MSG = 4 * 1024 * 1024

        /** Llave pública de StradaOS Link oficial (X.509, RSA 2048). */
        private const val KEY_OFFICIAL =
            "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEA8CZBwe+d/2p5YlNsx72XZNg2YnAbkaB+fdNdapkn1YKfOf9D9sA4yEI9Kw6kI7yUI1PDzjwXIT1MZZD5BLdt3HCtwBOrSsKbP8JmSxgMJxXwnGC7EjWWFDNHjvD+kQ4B0DLtTFb/OWX/0c3NKH0zgwHZ" +
                "+xLVJvWhLAh7oFtr77HrOSL5tQBGQdiRnCJSljaYIW57pUWl6T2tef0tk68F1VfeZymSyqZh0loKOFm/rOxTIhlXTHNLVVrcWU76FC273Q0T3ISuYCjIci+zks9vDxKV37IqR/0V4KsHw1K3CWm3lV0QPbrHg8bfY+xI4yaCr6ng/5h1u7a2V9lRDOyLrwIDAQAB"

        /** Llave de las pruebas automáticas (la privada, PKCS8 en base64, está en .github/scripts/link-prueba.key): solo en StradaOS Prueba. */
        private const val KEY_TEST =
            "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAuIFw1NcokQHBQFSf+2shzuEsipinVjkDLAeDHi3Ms4MDgra9Fv6WH76Vyd+2coCeuM+eKAQdTTEuo+9jqfSH1+1XVS6cpL5625YrNtjouDQj5/CmikqNAi2yun7FTIsIWk2Wa4ZPr30s29psFm5+tbs0" +
                "vGRw2FDa3KX4KtASq9kgu1cdQf2i9BELN/nmZAzSbOzYBoIzsQWxHGb+MA8ofMagDYCHfqyZpC0Wq0xvZeHcTCCVORLF9G4w3joJFp40OXbknES85KZQI7sTlBDqPRGDPmhQDwpQkBjnj2bVrZuDNQeeOO8z6MtUlr7Q1a5Y9W7xqS8hRUL2t5OMBG1EYQIDAQAB"

        @JvmStatic
        @Throws(IOException::class)
        fun read(input: DataInputStream): Msg {
            val t = input.read()
            if (t < 0) throw EOFException()
            val n = input.readInt()
            if (n < 0 || n > MAX_MSG) throw IOException("mensaje de $n bytes")
            val d = ByteArray(n)
            input.readFully(d)
            return Msg(t, d)
        }

        /** Escribe un mensaje entero de una vez (el encabezado y los datos en el mismo paquete). */
        @JvmStatic
        @Throws(IOException::class)
        fun write(out: OutputStream, type: Int, data: ByteArray?) {
            val n = data?.size ?: 0
            val b = ByteArray(5 + n)
            b[0] = type.toByte()
            b[1] = (n ushr 24).toByte()
            b[2] = (n ushr 16).toByte()
            b[3] = (n ushr 8).toByte()
            b[4] = n.toByte()
            if (n > 0 && data != null) System.arraycopy(data, 0, b, 5, n)
            synchronized(out) {
                out.write(b)
                out.flush()
            }
        }

        @JvmStatic
        fun u16pair(a: Int, b: Int): ByteArray {
            return byteArrayOf((a ushr 8).toByte(), a.toByte(), (b ushr 8).toByte(), b.toByte())
        }

        @JvmStatic
        fun u16(d: ByteArray, at: Int): Int = ((d[at].toInt() and 255) shl 8) or (d[at + 1].toInt() and 255)

        @JvmStatic
        fun u32(d: ByteArray, at: Int): Int = (u16(d, at) shl 16) or u16(d, at + 2)

        @JvmStatic
        fun u32(v: Int): ByteArray {
            return byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
        }

        @JvmStatic
        fun u64(d: ByteArray, at: Int): Long {
            var v = 0L
            for (i in 0 until 8) v = (v shl 8) or (d[at + i].toLong() and 255)
            return v
        }

        @JvmStatic
        fun utf(o: ByteArrayOutputStream, s: String?) {
            val b = try {
                (s ?: "").toByteArray(Charsets.UTF_8)
            } catch (e: Exception) {
                ByteArray(0)
            }
            val n = Math.min(b.size, 400)
            o.write(n ushr 8)
            o.write(n)
            o.write(b, 0, n)
        }

        /** Lee un texto UTF (2 bytes de largo + bytes) desde pos[0] y avanza pos[0]. */
        @JvmStatic
        fun utf(d: ByteArray, pos: IntArray): String {
            val n = u16(d, pos[0])
            pos[0] += 2
            val s = try {
                String(d, pos[0], n, Charsets.UTF_8)
            } catch (e: Exception) {
                ""
            }
            pos[0] += n
            return s
        }

        /** ¿La firma es de StradaOS Link oficial (o, en la versión de prueba, de las pruebas automáticas)? */
        @JvmStatic
        fun verify(nonce: ByteArray, device: String, sig: ByteArray, allowTest: Boolean): Boolean {
            try {
                val m = ByteArrayOutputStream()
                m.write("SOSL1".toByteArray(Charsets.UTF_8))
                m.write(nonce)
                m.write(device.toByteArray(Charsets.UTF_8))
                val msg = m.toByteArray()
                if (check(KEY_OFFICIAL, msg, sig)) return true
                return allowTest && check(KEY_TEST, msg, sig)
            } catch (t: Throwable) {
                return false
            }
        }

        @Throws(Exception::class)
        private fun check(b64: String, msg: ByteArray, sig: ByteArray): Boolean {
            val der = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
            val k = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(der))
            val s = Signature.getInstance("SHA256withRSA")
            s.initVerify(k)
            s.update(msg)
            return s.verify(sig)
        }

        /** Separa SPS y PPS (cada uno con su código de inicio) para csd-0 y csd-1 del decodificador. */
        @JvmStatic
        fun splitCsd(d: ByteArray): Array<ByteArray?> {
            val starts = ArrayList<Int>()
            var i = 0
            while (i + 3 < d.size) {
                if (d[i].toInt() == 0 && d[i + 1].toInt() == 0 && (d[i + 2].toInt() == 1 || (d[i + 2].toInt() == 0 && d[i + 3].toInt() == 1))) {
                    starts.add(i)
                    i += if (d[i + 2].toInt() == 1) 2 else 3
                }
                i++
            }
            var sps: ByteArray? = null
            var pps: ByteArray? = null
            for (j in starts.indices) {
                val a = starts[j]
                val b = if (j + 1 < starts.size) starts[j + 1] else d.size
                val hdr = if (d[a + 2].toInt() == 1) 3 else 4
                if (a + hdr >= d.size) continue
                val type = d[a + hdr].toInt() and 0x1F
                val nal = ByteArray(b - a)
                System.arraycopy(d, a, nal, 0, nal.size)
                if (type == 7 && sps == null) sps = nal
                else if (type == 8 && pps == null) pps = nal
            }
            return arrayOf(sps, pps)
        }

        /** Direcciones IPv4 de esta pantalla en la red local (para conectar a mano desde el celular). */
        @JvmStatic
        fun localIps(): List<String> {
            val out = ArrayList<String>()
            try {
                val en = NetworkInterface.getNetworkInterfaces()
                while (en != null && en.hasMoreElements()) {
                    val ni = en.nextElement()
                    if (!ni.isUp || ni.isLoopback) continue
                    val ad = ni.inetAddresses
                    while (ad.hasMoreElements()) {
                        val a = ad.nextElement()
                        if (a is Inet4Address && !a.isLoopbackAddress) out.add(a.hostAddress ?: "")
                    }
                }
            } catch (ignored: Throwable) { }
            return out
        }

        /** Direcciones de difusión de las redes locales (además de 255.255.255.255). */
        @JvmStatic
        fun broadcasts(): List<InetAddress> {
            val out = ArrayList<InetAddress>()
            try {
                val en = NetworkInterface.getNetworkInterfaces()
                while (en != null && en.hasMoreElements()) {
                    val ni = en.nextElement()
                    if (!ni.isUp || ni.isLoopback) continue
                    for (ia: InterfaceAddress in ni.interfaceAddresses) {
                        val bc = ia.broadcast
                        if (bc != null) out.add(bc)
                    }
                }
            } catch (ignored: Throwable) { }
            try { out.add(InetAddress.getByName("255.255.255.255")) } catch (ignored: Throwable) { }
            return out
        }
    }
}
