package com.stradaos.launcher

import android.content.Context
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Socket
import java.net.URL
import java.security.KeyStore
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * Descargas HTTPS que también funcionan en Android 4.x:
 * - activa TLS 1.2 (viene apagado en Android 4.1–4.4)
 * - confía en certificados raíz actuales incluidos en la app (además de los del sistema)
 */
object Net {
    private var factory: SSLSocketFactory? = null

    @JvmField
    var initInfo = "sin iniciar"

    @JvmStatic
    @Synchronized
    fun init(c: Context) {
        if (factory != null) return
        try {
            val system = defaultTm(null)
            val ks = KeyStore.getInstance(KeyStore.getDefaultType())
            ks.load(null, null)
            val input = c.assets.open("roots.pem")
            val raw = ByteArrayOutputStream()
            val rb = ByteArray(16384)
            var rn = input.read(rb)
            while (rn > 0) {
                raw.write(rb, 0, rn)
                rn = input.read(rb)
            }
            input.close()
            val pem = String(raw.toByteArray(), Charsets.US_ASCII)
            val cf = CertificateFactory.getInstance("X.509")
            var i = 0
            var bad = 0
            var at = 0
            while (true) {   // uno por uno: Android 4.x no entiende algunas raíces nuevas y fallaría todo el archivo
                val s0 = pem.indexOf("-----BEGIN CERTIFICATE-----", at)
                if (s0 < 0) break
                val e0 = pem.indexOf("-----END CERTIFICATE-----", s0)
                if (e0 < 0) break
                at = e0 + 25
                try {
                    val cert: Certificate = cf.generateCertificate(ByteArrayInputStream(pem.substring(s0, at).toByteArray(Charsets.US_ASCII)))
                    ks.setCertificateEntry("root" + i++, cert)
                } catch (t: Throwable) {
                    bad++
                }
            }
            val bundled = defaultTm(ks)
            val both = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<out X509Certificate>?, auth: String?) {
                    system.checkClientTrusted(chain, auth)
                }

                override fun checkServerTrusted(chain: Array<out X509Certificate>?, auth: String?) {
                    try {
                        system.checkServerTrusted(chain, auth)
                    } catch (e: java.security.cert.CertificateException) {
                        bundled.checkServerTrusted(chain, auth)
                    }
                }

                override fun getAcceptedIssuers(): Array<X509Certificate> = system.acceptedIssuers
            }
            var ctx: SSLContext
            try {
                ctx = SSLContext.getInstance("TLSv1.2")
            } catch (e: Throwable) {
                ctx = SSLContext.getInstance("TLS")
            }
            ctx.init(null, arrayOf<TrustManager>(both), null)
            // Android 5+ ya trae TLS 1.2 y buenos cifrados: solo se agregan las raíces. Tocar los cifrados ahí rompía
            // el mapa en Android 9 (se colaba TLS_FALLBACK_SCSV y los servidores con TLS 1.3 cortaban el saludo).
            factory = if (android.os.Build.VERSION.SDK_INT >= 21) ctx.socketFactory else Tls12Factory(ctx.socketFactory)
            initInfo = "TLS listo (" + ctx.protocol + "), " + i + " raíces" + (if (bad > 0) ", " + bad + " omitidas" else "")
        } catch (e: Throwable) {
            factory = null
            initInfo = "TLS no disponible: " + e
        }
    }

    @Throws(Exception::class)
    private fun defaultTm(ks: KeyStore?): X509TrustManager {
        val f = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        f.init(ks)
        for (t in f.trustManagers) if (t is X509TrustManager) return t
        throw IllegalStateException("sin TrustManager")
    }

    @JvmStatic
    @Throws(Exception::class)
    fun get(url: String, timeoutMs: Int): ByteArray {
        try {
            return get(url, timeoutMs, factory)
        } catch (e: javax.net.ssl.SSLException) {
            // si el saludo seguro falla con nuestra configuración, se reintenta con la del sistema
            if (factory == null || !url.startsWith("https")) throw e
            return get(url, timeoutMs, null)
        }
    }

    /** Conexión configurada (TLS 1.2 y raíces actuales en Android 4.x) para descargas grandes por partes. */
    @JvmStatic
    @Throws(Exception::class)
    fun open(url: String, timeoutMs: Int): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        val f = factory
        if (c is HttpsURLConnection && f != null) c.sslSocketFactory = f
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        c.setRequestProperty("User-Agent", "StradaOS (Android head unit launcher; offline maps)")
        c.setRequestProperty("Accept-Encoding", "identity")
        return c
    }

    @Throws(Exception::class)
    private fun get(url: String, timeoutMs: Int, f: SSLSocketFactory?): ByteArray {
        val c = URL(url).openConnection() as HttpURLConnection
        if (c is HttpsURLConnection && f != null) c.sslSocketFactory = f
        c.connectTimeout = timeoutMs
        c.readTimeout = timeoutMs
        c.setRequestProperty("User-Agent", "StradaOS/2.1 (Android head unit launcher)")
        try {
            val code = c.responseCode
            if (code != 200) throw Exception("HTTP " + code)
            val input = c.inputStream
            val out = ByteArrayOutputStream()
            val buf = ByteArray(16384)
            var n = input.read(buf)
            while (n > 0) {
                out.write(buf, 0, n)
                n = input.read(buf)
            }
            input.close()
            return out.toByteArray()
        } finally {
            c.disconnect()
        }
    }

    /** Envuelve la fábrica para encender TLS 1.1/1.2 en cada socket. */
    private class Tls12Factory(private val d: SSLSocketFactory) : SSLSocketFactory() {
        private fun on(s: Socket, host: String? = null): Socket {
            if (s is SSLSocket) {
                try { // Android 4.x trae pocos cifrados activados: se encienden los demás, menos los inseguros y las señales
                    val ok = java.util.ArrayList<String>()
                    for (c in s.supportedCipherSuites) {
                        if (c.contains("SCSV") || c.contains("_anon_") || c.contains("NULL") || c.contains("EXPORT")
                            || c.contains("_RC4_") || c.contains("_DES_") || c.contains("_MD5")) continue
                        ok.add(c)
                    }
                    if (ok.isNotEmpty()) s.enabledCipherSuites = ok.toTypedArray()
                } catch (ignored: Throwable) {
                }
                if (host != null) {
                    try {
                        s.javaClass.getMethod("setHostname", String::class.java).invoke(s, host)
                    } catch (ignored: Throwable) {
                    }   // SNI
                    try {
                        s.javaClass.getMethod("setUseSessionTickets", Boolean::class.javaPrimitiveType).invoke(s, true)
                    } catch (ignored: Throwable) {
                    }
                }
                try {
                    val sup = s.supportedProtocols
                    val want = java.util.ArrayList<String>()
                    for (p in sup) if (p == "TLSv1.2" || p == "TLSv1.3" || p == "TLSv1.1") want.add(p)
                    if (want.isNotEmpty()) s.enabledProtocols = want.toTypedArray()
                } catch (ignored: Throwable) {
                }
            }
            return s
        }

        override fun getDefaultCipherSuites(): Array<String> = d.defaultCipherSuites

        override fun getSupportedCipherSuites(): Array<String> = d.supportedCipherSuites

        override fun createSocket(s: Socket?, h: String?, p: Int, a: Boolean): Socket =
            on(d.createSocket(s, h, p, a), h)

        override fun createSocket(h: String?, p: Int): Socket = on(d.createSocket(h, p), h)

        override fun createSocket(h: String?, p: Int, l: InetAddress?, lp: Int): Socket = on(d.createSocket(h, p, l, lp), h)

        override fun createSocket(h: InetAddress?, p: Int): Socket = on(d.createSocket(h, p))

        override fun createSocket(h: InetAddress?, p: Int, l: InetAddress?, lp: Int): Socket = on(d.createSocket(h, p, l, lp))
    }
}
