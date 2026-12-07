package com.stradaos.launcher

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.SystemClock
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale

/**
 * 2.31 (#51): puerto serie por USB para los escáneres ELM327 de cable, sin librerías. En muchas pantallas (FYT y
 * otras) el Bluetooth no es el de Android sino un módulo aparte, así que el escáner Bluetooth no empareja; el cable USB
 * sí lo ve Android. Entiende los chips de casi todos esos cables: CH340/CH341, FTDI (FT232), Prolific PL2303,
 * Silicon Labs CP210x y los que se presentan como puerto serie estándar (CDC-ACM).
 *
 * Dirección: «usb:VVVV:PPPP» (fabricante y producto en hexadecimal), así sigue sirviendo aunque el cable cambie de
 * puerto. Todo es bloqueante y se usa desde el hilo de [Obd]. USB host existe desde Android 3.1 (API 12).
 */
class UsbSerial private constructor(private val type: Int) {

    private var conn: UsbDeviceConnection? = null
    private var data: UsbInterface? = null
    private var control: UsbInterface? = null
    private var epIn: UsbEndpoint? = null
    private var epOut: UsbEndpoint? = null
    private val rx = ByteArray(4096)
    private val buf = ByteArray(4096)
    private var pos = 0
    private var len = 0

    @JvmField
    val chipName: String = nameOf(type)

    // ── qué chip es ──

    // ── abrir y configurar ──

    private fun claim(d: UsbDevice) {
        val c = conn ?: throw IOException("Sin conexión")
        if (type == CDC) {
            for (i in 0 until d.interfaceCount) {
                val f = d.getInterface(i)
                if (f.interfaceClass == UsbConstants.USB_CLASS_COMM && control == null) control = f
                if (f.interfaceClass == UsbConstants.USB_CLASS_CDC_DATA && data == null && bulkPair(f) != null) data = f
            }
            control?.let { c.claimInterface(it, true) }
        } else {
            var i = 0
            while (i < d.interfaceCount && data == null) {
                val f = d.getInterface(i)
                if (bulkPair(f) != null) data = f
                i++
            }
        }
        val dta = data ?: throw IOException("El cable USB no tiene canal de datos")
        if (!c.claimInterface(dta, true)) throw IOException("Otra app está usando el cable USB")
        val p = bulkPair(dta) ?: throw IOException("El cable USB no tiene canal de datos")
        epIn = p[0]
        epOut = p[1]
    }

    private fun ctrl(reqType: Int, req: Int, value: Int, index: Int, b: ByteArray?, n: Int): Int {
        val c = conn ?: return -1
        return c.controlTransfer(reqType, req, value, index, b, n, TIMEOUT)
    }

    private fun init(d: UsbDevice) {
        when (type) {
            CH34X -> {
                val b = ByteArray(8)
                ctrl(0xC0, 0x5F, 0, 0, b, 2)
                ctrl(0x40, 0xA1, 0, 0, null, 0)
                ctrl(0x40, 0x9A, 0x2518, 0x00C3, null, 0)      // 8 bits, sin paridad, 1 bit de parada; recibe y envía
                ctrl(0x40, 0xA1, 0x501F, 0xD90A, null, 0)
            }

            FTDI -> {
                ctrl(0x40, 0, 0, 1, null, 0)                    // reinicio (índice 1 = primer puerto)
                ctrl(0x40, 4, 0x0008, 1, null, 0)               // 8N1
                ctrl(0x40, 2, 0, 1, null, 0)                    // sin control de flujo
            }

            PL2303 -> {
                var raw: ByteArray? = null
                try {
                    raw = conn?.rawDescriptors
                } catch (_: Throwable) {
                }
                val hx = raw == null || raw.size < 8 || ((raw[4].toInt() and 0xFF) != 0x02 && (raw[7].toInt() and 0xFF) == 0x40)
                val b = ByteArray(1)
                ctrl(0xC0, 1, 0x8484, 0, b, 1)
                ctrl(0x40, 1, 0x0404, 0, null, 0)
                ctrl(0xC0, 1, 0x8484, 0, b, 1)
                ctrl(0xC0, 1, 0x8383, 0, b, 1)
                ctrl(0xC0, 1, 0x8484, 0, b, 1)
                ctrl(0x40, 1, 0x0404, 1, null, 0)
                ctrl(0xC0, 1, 0x8484, 0, b, 1)
                ctrl(0xC0, 1, 0x8383, 0, b, 1)
                ctrl(0x40, 1, 0, 1, null, 0)
                ctrl(0x40, 1, 1, 0, null, 0)
                ctrl(0x40, 1, 2, if (hx) 0x44 else 0x24, null, 0)
            }

            CP210X -> {
                ctrl(0x41, 0x00, 0x0001, 0, null, 0)            // encender el puerto
                ctrl(0x41, 0x03, 0x0800, 0, null, 0)            // 8N1
            }

            CDC -> {
            }
        }
        setLines(true)
    }

    /** DTR y RTS encendidos: algunos cables no hablan sin ellos. */
    private fun setLines(on: Boolean) {
        when (type) {
            CH34X -> ctrl(0x40, 0xA4, if (on) ((1 shl 5) or (1 shl 6)).inv() and 0xFFFF else 0xFFFF, 0, null, 0)
            FTDI -> ctrl(0x40, 1, if (on) 0x0303 else 0x0300, 1, null, 0)
            PL2303 -> ctrl(0x21, 0x22, if (on) 3 else 0, 0, null, 0)
            CP210X -> ctrl(0x41, 0x07, if (on) 0x0303 else 0x0300, 0, null, 0)
            CDC -> ctrl(0x21, 0x22, if (on) 3 else 0, control?.id ?: 0, null, 0)
        }
    }

    fun setBaud(baud: Int) {
        val r: Int
        when (type) {
            CH34X -> {
                var factor = 1532620800L / baud
                var divisor = 3L
                while (factor > 0xFFF0 && divisor > 0) {
                    factor = factor shr 3
                    divisor--
                }
                if (factor > 0xFFF0) throw IOException("El cable USB no aceptó la velocidad")
                factor = 0x10000 - factor
                divisor = divisor or 0x0080
                ctrl(0x40, 0x9A, 0x1312, ((factor and 0xFF00) or divisor).toInt(), null, 0)
                r = ctrl(0x40, 0x9A, 0x0F2C, (factor and 0xFF).toInt(), null, 0)
            }

            FTDI -> {
                var div = (24000000 shl 1) / baud
                div = (div + 1) shr 1
                val sub = div and 7
                div = div shr 3
                var value = div
                var index = 0
                when (sub) {
                    4 -> value = value or 0x4000
                    2 -> value = value or 0x8000
                    1 -> value = value or 0xC000
                    3 -> index = 1
                    5 -> {
                        value = value or 0x4000
                        index = 1
                    }

                    6 -> {
                        value = value or 0x8000
                        index = 1
                    }

                    7 -> {
                        value = value or 0xC000
                        index = 1
                    }

                    else -> {
                    }
                }
                r = ctrl(0x40, 3, value, index, null, 0)
            }

            CP210X -> {
                val b = byteArrayOf(baud.toByte(), (baud shr 8).toByte(), (baud shr 16).toByte(), (baud shr 24).toByte())
                r = ctrl(0x41, 0x1E, 0, 0, b, 4)
            }

            else -> {   // PL2303 y CDC: «line coding» estándar de 7 bytes
                val b = byteArrayOf(baud.toByte(), (baud shr 8).toByte(), (baud shr 16).toByte(), (baud shr 24).toByte(), 0, 0, 8)
                val idx = if (type == CDC) (control?.id ?: 0) else 0
                r = ctrl(0x21, 0x20, 0, idx, b, 7)
            }
        }
        if (r < 0) throw IOException("El cable USB no aceptó la velocidad")
        pos = 0
        len = 0
    }

    // ── leer y escribir ──

    /** Llena el búfer con lo que haya llegado, esperando como mucho waitMs. FTDI antepone 2 bytes de estado a cada paquete. */
    private fun fill(waitMs: Int) {
        if (pos < len) return
        val c = conn ?: return
        val ep = epIn ?: return
        val n = c.bulkTransfer(ep, rx, rx.size, Math.max(1, waitMs))
        pos = 0
        len = 0
        if (n <= 0) return
        if (type == FTDI) {
            var mp = ep.maxPacketSize
            if (mp <= 2) mp = 64
            var off = 0
            while (off < n) {
                val end = Math.min(n, off + mp)
                var i = off + 2
                while (i < end) {
                    buf[len++] = rx[i]
                    i++
                }
                off += mp
            }
        } else {
            System.arraycopy(rx, 0, buf, 0, n)
            len = n
        }
    }

    @JvmField
    val `in`: InputStream = object : InputStream() {
        override fun available(): Int {
            fill(30)
            return len - pos
        }

        override fun read(): Int {
            val end = SystemClock.elapsedRealtime() + 8000
            while (pos >= len) {
                if (conn == null) return -1
                if (SystemClock.elapsedRealtime() > end) throw IOException("El escáner no responde")
                fill(200)
            }
            return buf[pos++].toInt() and 0xFF
        }
    }

    @JvmField
    val out: OutputStream = object : OutputStream() {
        override fun write(b: Int) {
            write(byteArrayOf(b.toByte()), 0, 1)
        }

        override fun write(b: ByteArray, off: Int, n: Int) {
            val c = conn ?: throw IOException("Sin conexión")
            val ep = epOut ?: throw IOException("Sin conexión")
            val chunk = if (off == 0) b else java.util.Arrays.copyOfRange(b, off, off + n)
            val done = c.bulkTransfer(ep, chunk, n, TIMEOUT)
            if (done < 0) throw IOException("Se desconectó el cable USB")
        }
    }

    /** Descarta lo que haya en el cable. */
    fun drain() {
        pos = 0
        len = 0
        for (i in 0 until 10) {
            fill(20)
            if (len == 0) break
            pos = 0
            len = 0
        }
    }

    /** Lee lo que llegue durante ms (para reconocer al ELM327 al probar velocidades). */
    fun readFor(ms: Int): String {
        val sb = StringBuilder()
        val end = SystemClock.elapsedRealtime() + ms
        while (SystemClock.elapsedRealtime() < end) {
            fill(50)
            while (pos < len) sb.append((buf[pos++].toInt() and 0xFF).toChar())
            if (sb.indexOf(">") >= 0) break
        }
        return sb.toString()
    }

    fun close() {
        try {
            setLines(false)
        } catch (_: Throwable) {
        }
        try {
            data?.let { conn?.releaseInterface(it) }
        } catch (_: Throwable) {
        }
        try {
            control?.let { conn?.releaseInterface(it) }
        } catch (_: Throwable) {
        }
        try {
            conn?.close()
        } catch (_: Throwable) {
        }
        conn = null
    }

    companion object {
        const val CH34X = 1
        const val FTDI = 2
        const val PL2303 = 3
        const val CP210X = 4
        const val CDC = 5
        const val ACTION_PERMISSION = "com.stradaos.launcher.USB_PERMISSION"

        private const val TIMEOUT = 2000

        /** Cuándo se pidió el permiso por última vez (para no abrir dos ventanas de permiso seguidas). */
        private var askedAt = 0L

        @JvmStatic
        fun chip(d: UsbDevice): Int {
            val v = d.vendorId
            val p = d.productId
            if (v == 0x1A86 && (p == 0x7523 || p == 0x5523 || p == 0x7522 || p == 0x5512 || p == 0x55D4)) return CH34X
            if (v == 0x4348 && p == 0x5523) return CH34X
            if (v == 0x0403) return FTDI                                  // FT232R, FT231X, FT230X…
            if (v == 0x067B && p == 0x2303) return PL2303                // PL2303 clásico y HX (los HXN nuevos usan otro arranque)
            if (v == 0x10C4 && (p == 0xEA60 || p == 0xEA70 || p == 0xEA71 || p == 0xEA80)) return CP210X
            // puerto serie estándar: una interfaz de datos (clase 10) con dos extremos «bulk»
            for (i in 0 until d.interfaceCount) {
                val f = d.getInterface(i)
                if (f.interfaceClass == UsbConstants.USB_CLASS_CDC_DATA && bulkPair(f) != null) return CDC
            }
            return 0
        }

        @JvmStatic
        fun chipName(t: Int): String = nameOf(t)

        private fun nameOf(t: Int): String = when (t) {
            CH34X -> "CH340"
            FTDI -> "FTDI"
            PL2303 -> "PL2303"
            CP210X -> "CP210x"
            CDC -> "USB serie"
            else -> "USB"
        }

        @JvmStatic
        fun addr(d: UsbDevice): String =
            String.format(Locale.US, "usb:%04X:%04X", d.vendorId, d.productId)

        @JvmStatic
        fun label(d: UsbDevice): String {
            var n: String? = null
            try {
                if (android.os.Build.VERSION.SDK_INT >= 21) n = Modern.usbProductName(d)
            } catch (_: Throwable) {
            }
            val chip = chipName(chip(d))
            return (if (n != null && n.trim().isNotEmpty()) n.trim() + " · " else "") + chip +
                String.format(Locale.US, " (%04X:%04X)", d.vendorId, d.productId)
        }

        /** Equipos USB conectados que parecen un puerto serie (un escáner ELM327 de cable). */
        @JvmStatic
        fun find(c: Context): List<UsbDevice> {
            val out = ArrayList<UsbDevice>()
            try {
                val m = c.getSystemService(Context.USB_SERVICE) as UsbManager?
                val list = m?.deviceList ?: return out
                for (d in list.values) if (chip(d) != 0) out.add(d)
            } catch (_: Throwable) {
            }
            return out
        }

        @JvmStatic
        fun byAddr(c: Context, addr: String): UsbDevice? {
            for (d in find(c)) if (addr(d).equals(addr, ignoreCase = true)) return d
            return null
        }

        /** Pide el permiso de Android para usar el cable (una ventana en la pantalla). No espera la respuesta. */
        @JvmStatic
        fun askPermission(c: Context, d: UsbDevice) {
            try {
                val m = c.getSystemService(Context.USB_SERVICE) as UsbManager
                if (m.hasPermission(d)) return
                askedAt = SystemClock.elapsedRealtime()
                val i = Intent(ACTION_PERMISSION).setPackage(c.packageName)
                // Versión Play (targetSdk 36): desde Android 12 el PendingIntent dice si es modificable; el del permiso USB
                // tiene que serlo (Android le agrega el equipo y la respuesta)
                val fl = if (Canal.PLAY && android.os.Build.VERSION.SDK_INT >= 31) 0x02000000 /* FLAG_MUTABLE */ else 0
                m.requestPermission(d, PendingIntent.getBroadcast(c, 0, i, fl))
            } catch (_: Throwable) {
            }
        }

        /** Espera hasta 30 s a que el usuario dé el permiso (lo pide si nadie lo pidió hace poco). */
        @JvmStatic
        fun waitPermission(c: Context, d: UsbDevice): Boolean {
            val m = c.getSystemService(Context.USB_SERVICE) as UsbManager? ?: return false
            if (m.hasPermission(d)) return true
            // la ventana de permiso se abre como mucho una vez cada 10 minutos (si el usuario dijo que no, no insistir en
            // cada reintento); elegir el cable de nuevo en Conexión la vuelve a abrir al momento
            if (askedAt == 0L || SystemClock.elapsedRealtime() - askedAt > 600000) askPermission(c, d)
            val end = SystemClock.elapsedRealtime() + 30000
            while (SystemClock.elapsedRealtime() < end) {
                try {
                    Thread.sleep(300)
                } catch (_: InterruptedException) {
                    return false
                }
                try {
                    if (m.hasPermission(d)) return true
                } catch (_: Throwable) {
                }
            }
            return false
        }

        @JvmStatic
        fun open(c: Context, d: UsbDevice): UsbSerial {
            val t = chip(d)
            if (t == 0) throw IOException("Este cable USB no parece un escáner")
            val m = c.getSystemService(Context.USB_SERVICE) as UsbManager? ?: throw IOException("Este equipo no tiene USB para accesorios")
            val cn = m.openDevice(d) ?: throw IOException("Android no dejó abrir el cable USB")
            val s = UsbSerial(t)
            s.conn = cn
            try {
                s.claim(d)
                s.init(d)
            } catch (e: IOException) {
                s.close()
                throw e
            } catch (_: Throwable) {
                s.close()
                throw IOException("No se pudo preparar el cable USB")
            }
            return s
        }

        private fun bulkPair(f: UsbInterface): Array<UsbEndpoint>? {
            var inp: UsbEndpoint? = null
            var out: UsbEndpoint? = null
            for (i in 0 until f.endpointCount) {
                val e = f.getEndpoint(i)
                if (e.type != UsbConstants.USB_ENDPOINT_XFER_BULK) continue
                if (e.direction == UsbConstants.USB_DIR_IN) {
                    if (inp == null) inp = e
                } else if (out == null) out = e
            }
            return if (inp != null && out != null) arrayOf(inp, out) else null
        }
    }
}
