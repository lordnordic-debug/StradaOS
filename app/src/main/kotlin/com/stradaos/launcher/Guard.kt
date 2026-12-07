package com.stradaos.launcher

import android.content.Context
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Registro de fallos: guarda los cierres inesperados y los bloqueos de la pantalla (hilo principal sin responder)
 * para poder diagnosticar pantallas que no tenemos. Se ve en Ajustes → Acerca de → Registro de fallos y también
 * se copia a StradaDiag/fallos.txt cuando el equipo lo permite.
 */
object Guard {
    const val FILE = "fallos.txt"
    const val MAX = 64L * 1024

    private var app: Context? = null

    @Volatile
    private var pong = 0L

    @Volatile
    private var running = false
    private var watchdog: Thread? = null

    /** Instala el registro de cierres inesperados (una vez por proceso). */
    @JvmStatic
    fun install(c: Context) {
        if (app != null) return
        app = c.applicationContext
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler(object : Thread.UncaughtExceptionHandler {
            override fun uncaughtException(t: Thread, e: Throwable) {
                try {
                    val sw = StringWriter()
                    e.printStackTrace(PrintWriter(sw))
                    log("CIERRE INESPERADO en el hilo «" + t.name + "»\n" + cut(sw.toString(), 6000))
                } catch (ignored: Throwable) {
                }
                prev?.uncaughtException(t, e)
            }
        })
    }

    /** Vigila el hilo principal: si no responde en 8 s, guarda dónde estaba trabado (una vez por bloqueo). */
    @JvmStatic
    @Synchronized
    fun startWatchdog() {
        if (running) return
        running = true
        val main = Handler(Looper.getMainLooper())
        val ping = Runnable { pong = SystemClock.uptimeMillis() }
        pong = SystemClock.uptimeMillis()
        val wd = Thread(Runnable {
            var reported = false
            while (running) {
                main.post(ping)
                try {
                    Thread.sleep(2000)
                } catch (e: InterruptedException) {
                    return@Runnable
                }
                val late = SystemClock.uptimeMillis() - pong
                if (late > 8000 && !reported) {
                    reported = true
                    val sb = StringBuilder("BLOQUEO: la pantalla de StradaOS no responde hace ")
                        .append(late / 1000).append(" s. Estaba en:\n")
                    for (el in Looper.getMainLooper().thread.stackTrace)
                        sb.append("    at ").append(el).append('\n')
                    log(cut(sb.toString(), 6000))
                } else if (late < 4000 && reported) {
                    reported = false
                    log("La pantalla de StradaOS volvió a responder.")
                }
            }
        }, "StradaOS-vigia")
        wd.isDaemon = true
        wd.priority = Thread.MIN_PRIORITY
        wd.start()
        watchdog = wd
    }

    @JvmStatic
    @Synchronized
    fun stopWatchdog() {
        running = false
        watchdog?.interrupt()
        watchdog = null
    }

    /** Agrega una línea al registro (archivo interno y, si se puede, StradaDiag/fallos.txt). */
    @JvmStatic
    @Synchronized
    fun log(msg: String) {
        val a = app ?: return
        val head = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            .toString() + " · v" + Updates.currentVersion(a) + " · Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")" +
            " · " + Build.MANUFACTURER + " " + Build.MODEL + "\n"
        val entry = head + msg + "\n\n"
        append(File(a.filesDir, FILE), entry)
        try {
            val d = File(if (Canal.PLAY) Store.root() else Environment.getExternalStorageDirectory(), "StradaDiag")
            if (d.isDirectory || d.mkdirs()) append(File(d, FILE), entry)
        } catch (ignored: Throwable) {
        }
    }

    /** Texto del registro (lo más reciente al final), o null si está vacío. */
    @JvmStatic
    fun read(c: Context): String? {
        val f = File(c.filesDir, FILE)
        if (!f.exists() || f.length() == 0L) return null
        try {
            val input = FileInputStream(f)
            val b = ByteArray(Math.min(f.length(), MAX).toInt())
            var n = 0
            var r = input.read(b, n, b.size - n)
            while (n < b.size && r > 0) {
                n += r
                if (n >= b.size) break
                r = input.read(b, n, b.size - n)
            }
            input.close()
            return String(b, 0, n, Charsets.UTF_8)
        } catch (e: Throwable) {
            return null
        }
    }

    @JvmStatic
    fun clear(c: Context) {
        try {
            File(c.filesDir, FILE).delete()
        } catch (ignored: Throwable) {
        }
    }

    private fun append(f: File, s: String) {
        val a = app ?: return
        try {
            if (f.length() > MAX) {   // se queda con la mitad más reciente
                val old = read(a)
                val o = FileOutputStream(f, false)
                if (old != null && f.parentFile == a.filesDir)
                    o.write(old.substring(old.length / 2).toByteArray(Charsets.UTF_8))
                o.close()
            }
            val o = FileOutputStream(f, true)
            o.write(s.toByteArray(Charsets.UTF_8))
            o.close()
        } catch (ignored: Throwable) {
        }
    }

    private fun cut(s: String, max: Int): String = if (s.length <= max) s else s.substring(0, max) + "\n…"
}
