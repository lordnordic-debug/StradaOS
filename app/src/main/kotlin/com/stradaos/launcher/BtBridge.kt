package com.stradaos.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.SystemClock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.LinkedList
import java.util.Locale

/**
 * Consulta directa a la app Bluetooth de fábrica (com.clw.btmusic / IBTPlaybackService).
 *
 * En estas pantallas el audio A2DP solo sale por los parlantes cuando la pantalla de «Audio Bluetooth»
 * pasa al frente: el sistema cambia la fuente de audio según la app de fuente que se abrió por última vez
 * (probado en 2.9.0: llamar solo a setBTMusicMode() desde el servicio no basta). StradaOS mantiene vivo
 * el servicio para saber cuándo el celular empieza a sonar y avisa a Main, que abre esa pantalla un
 * instante y vuelve a donde estaba el usuario.
 */
class BtBridge(c: Context, l: Listener) {

    interface Listener {
        fun onBtState(t: NowPlaying.Track)
    }

    /** Main: el celular empezó a sonar (flanco pausa → sonando). */
    @JvmField var onPhoneStarted: Runnable? = null

    /** Main: el servicio de fábrica se cerró (suele pasar cuando otra fuente toma el audio). */
    @JvmField var onLost: Runnable? = null

    private val ctx: Context = c.applicationContext
    private val listener: Listener = l
    private val ui = Handler(Looper.getMainLooper())
    private var binder: IBinder? = null
    private var bound = false
    private var boundAuto = false
    private var autoCreate = false
    private var pendingActivate = false
    /** Último estado leído del celular conectado por Bluetooth (null = todavía no se sabe). */
    @Volatile private var a2dpState: Boolean? = null

    /** null = aún no se ha visto el estado: el primer dato no cuenta como «empezó a sonar» (abría la app al arrancar). */
    @Volatile private var wasPlaying: Boolean? = null
    @Volatile private var polling = false
    private var lastActivate = 0L
    private var pauseAutoUntil = 0L
    private val drops = LongArray(3)
    private var dropIdx = 0

    // Issue #30: en radios sin la app de Clinkway, connect() intentaba arrancar su servicio cada 2 s
    // («Unable to start service … not found» en el logcat). Se revisa si existe, como mucho una vez por minuto.
    private var pkgCheckedAt = 0L
    private var pkgThere = false

    private val conn: ServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(n: ComponentName?, b: IBinder?) {
            binder = b
            log("conectado a la app Bluetooth")
            if (pendingActivate) {
                pendingActivate = false
                activateAudio()
            }
            refresh()
        }

        override fun onServiceDisconnected(n: ComponentName?) {
            binder = null
            wasPlaying = null
            log("la app Bluetooth se cerró")
            onLost?.let { ui.post(it) }
            if (!boundAuto) return
            // si el servicio se cierra una y otra vez, deja de mantenerlo vivo un rato
            val now = SystemClock.elapsedRealtime()
            drops[dropIdx++ % drops.size] = now
            var loop = true
            for (d in drops) if (d == 0L || now - d > 90000) loop = false
            if (loop) {
                pauseAutoUntil = now + 15 * 60000
                log("se reinicia muy seguido: pausa de 15 min")
                ui.post { disconnect() }
            }
        }
    }

    /**
     * true: mantiene vivo el servicio Bluetooth de fábrica (lo arranca si hace falta).
     * false: solo se conecta si ya está corriendo, sin cambiar nada.
     */
    fun setAutoCreate(on: Boolean) {
        autoCreate = on
    }

    /** Intenta conectarse. */
    fun connect() {
        if (!bound && !installed()) return
        val auto = wantAuto()
        if (bound && auto == boundAuto) return
        if (bound) disconnect()
        try {
            val i = Intent()
            i.setClassName(PKG, "com.clw.btmusic.BTPlaybackService")
            bound = ctx.bindService(i, conn, if (auto) Context.BIND_AUTO_CREATE else 0)
            boundAuto = bound && auto
        } catch (e: Throwable) {
            bound = false
        }
    }

    fun disconnect() {
        if (!bound) return
        try { ctx.unbindService(conn) } catch (ignored: Throwable) { }
        bound = false
        boundAuto = false
        binder = null
        wasPlaying = null
    }

    /**
     * Pide a la app de fábrica el modo de audio Bluetooth (lo mismo que hace su pantalla al abrirse).
     * Si el celular no está sonando, la app además le envía «play».
     */
    fun activateAudio() {
        val b = binder
        if (b == null) {
            if (available(ctx)) {
                pendingActivate = true
                try {
                    val i = Intent()
                    i.setClassName(PKG, "com.clw.btmusic.BTPlaybackService")
                    if (!bound || !boundAuto) {
                        if (bound) disconnect()
                        bound = ctx.bindService(i, conn, Context.BIND_AUTO_CREATE)
                        boundAuto = bound
                    }
                } catch (ignored: Throwable) { }
            }
            return
        }
        Thread {
            try {
                if (!bool(b, T_A2DP)) {
                    log("activar audio: el celular no está conectado por Bluetooth")
                    return@Thread
                }
                // con el celular en pausa, setBTMusicMode() no envía play (rompía el botón play en 2.9.0)
                if (!bool(b, T_IS_PLAYING)) {
                    log("activar audio: el celular está en pausa")
                    return@Thread
                }
                call(b, T_BT_MODE)
                lastActivate = SystemClock.elapsedRealtime()
                activations++
                log("modo de audio Bluetooth solicitado")
            } catch (e: Throwable) {
                log("activar audio falló: " + e)
            }
        }.start()
    }

    /**
     * Revisión rápida (cada 2 s): si el celular acaba de empezar a sonar y la app de fábrica no tiene
     * el audio, se lo pide. Solo actúa en el cambio de «pausado» a «sonando», para no pelear con la
     * radio u otra fuente que el usuario elija después.
     */
    fun poll(auto: Boolean) {
        val b = binder
        if (b == null || polling) return
        polling = true
        Thread {
            try {
                val on = bool(b, T_A2DP)
                a2dpState = on
                if (!on) {
                    wasPlaying = null
                    return@Thread
                }
                val playing = bool(b, T_IS_PLAYING)
                val rising = playing && wasPlaying == false
                wasPlaying = playing
                if (!auto || !rising) return@Thread
                // isAudioTmpLose() es true justo cuando la radio tiene el sonido: no se usa para descartar (bug de 2.9.0)
                if (SystemClock.elapsedRealtime() - lastActivate < 8000) return@Thread
                lastActivate = SystemClock.elapsedRealtime()
                log("el celular empezó a sonar")
                // no se llama a setBTMusicMode() aquí: en 2.9.0 no pasaba el sonido y dañaba el play/pausa
                onPhoneStarted?.let { ui.post(it) }
            } catch (e: Throwable) {
                log("revisión falló: " + e)
            } finally {
                polling = false
            }
        }.start()
    }

    fun isConnected(): Boolean {
        val b = binder
        return b != null && b.isBinderAlive
    }

    /** Último estado leído del celular conectado por Bluetooth (null = todavía no se sabe). Para el ícono de arriba. */
    fun a2dp(): Boolean? = if (isConnected()) a2dpState else null

    /** Lee el estado actual en un hilo aparte y lo entrega en la UI. */
    fun refresh() {
        val b = binder ?: return
        Thread {
            try {
                val t = NowPlaying.Track()
                t.origin = "bt"
                t.source = "Bluetooth"
                t.polled = true
                val on = bool(b, T_A2DP)
                a2dpState = on
                if (!on) {
                    t.clear = true
                } else {
                    call(b, T_REFRESH)                 // pide a la app que reenvíe la info
                    t.title = str(b, T_TITLE)
                    t.artist = str(b, T_ARTIST)
                    t.album = str(b, T_ALBUM)
                    var tot = lng(b, T_TOTAL)
                    var cur = lng(b, T_CURRENT)
                    if (tot > 0 && tot < 36000) {      // venía en segundos
                        tot *= 1000
                        cur *= 1000
                    }
                    if (tot > 0) t.durationMs = tot
                    if (cur >= 0 && tot > 0) t.positionMs = cur
                    t.playing = bool(b, T_IS_PLAYING)
                    if (t.title == null && t.artist == null && t.playing != true) return@Thread
                }
                ui.post { listener.onBtState(t) }
            } catch (ignored: Throwable) { }
        }.start()
    }

    /** Controles directos. Devuelve false si no hay conexión. */
    fun command(which: Int): Boolean {
        val b = binder ?: return false
        val code = if (which == 1) T_NEXT else if (which == -1) T_PREV else T_TOGGLE
        Thread { try { call(b, code) } catch (ignored: Throwable) { } }.start()
        return true
    }

    private fun installed(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (pkgCheckedAt == 0L || now - pkgCheckedAt > 60000) {
            pkgCheckedAt = now
            pkgThere = available(ctx)
        }
        return pkgThere
    }

    private fun wantAuto(): Boolean {
        return autoCreate && SystemClock.elapsedRealtime() > pauseAutoUntil
    }

    companion object {
        private const val DESCRIPTOR = "com.clw.btmusic.IBTPlaybackService"
        private const val T_TOGGLE = 1
        private const val T_PREV = 2
        private const val T_NEXT = 3
        private const val T_IS_PLAYING = 4
        private const val T_A2DP = 5
        private const val T_TMP_LOSE = 6
        private const val T_TITLE = 10
        private const val T_ARTIST = 11
        private const val T_ALBUM = 12
        private const val T_TOTAL = 13
        private const val T_CURRENT = 14
        private const val T_REFRESH = 15
        private const val T_BT_MODE = 16

        const val PKG = "com.clw.btmusic"

        /** Últimos eventos, para el diagnóstico. */
        private val LOG = LinkedList<String>()

        @JvmField @Volatile var activations: Long = 0

        @JvmStatic
        fun log(m: String) {
            try { android.util.Log.i("StradaBt", m) } catch (ignored: Throwable) { }
            synchronized(LOG) {
                LOG.addLast(SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()) + " " + m)
                while (LOG.size > 30) LOG.removeFirst()
            }
        }

        @JvmStatic
        fun logText(): String {
            val b = StringBuilder()
            synchronized(LOG) { for (l in LOG) b.append(l).append('\n') }
            return if (b.length == 0) "(sin eventos)" else b.toString()
        }

        @JvmStatic
        fun available(c: Context): Boolean {
            return try {
                c.packageManager.getPackageInfo(PKG, 0)
                true
            } catch (e: Throwable) {
                false
            }
        }

        private fun tx(b: IBinder, code: Int): Parcel {
            val d = Parcel.obtain()
            val r = Parcel.obtain()
            try {
                d.writeInterfaceToken(DESCRIPTOR)
                b.transact(code, d, r, 0)
                r.readException()
                return r
            } finally {
                d.recycle()
            }
        }

        private fun call(b: IBinder, code: Int) {
            tx(b, code).recycle()
        }

        private fun str(b: IBinder, code: Int): String? {
            val r = tx(b, code)
            try {
                val s = r.readString()
                return if (s == null || s.trim().length == 0 || "Not Provided".equals(s.trim(), true)) null else s.trim()
            } finally {
                r.recycle()
            }
        }

        private fun lng(b: IBinder, code: Int): Long {
            val r = tx(b, code)
            try {
                return r.readLong()
            } finally {
                r.recycle()
            }
        }

        private fun bool(b: IBinder, code: Int): Boolean {
            val r = tx(b, code)
            try {
                return r.readInt() != 0
            } finally {
                r.recycle()
            }
        }
    }
}
