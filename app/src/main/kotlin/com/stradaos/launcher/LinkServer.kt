package com.stradaos.launcher

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.view.Surface
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom

/**
 * Receptor de StradaOS Link en la pantalla: avisa por la red local que está aquí, espera la conexión del celular,
 * comprueba que sea la app oficial y pasa el video al decodificador mientras el panel del celular está a la vista.
 * Solo corre con «Pantalla del celular» encendida (Ajustes → Conexión). Una sola sesión a la vez.
 */
class LinkServer private constructor(c: Context, l: Listener, allowTest: Boolean) {

    interface Listener {
        /** Cambió el estado (conectado, desconectado, tamaño del video, demora). Siempre en el hilo principal. */
        fun onLinkChanged()

        /** Un celular se acaba de conectar (para abrir el panel). */
        fun onLinkConnected()
    }

    private val app: Context = c.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val listener: Listener? = l
    private val allowTest: Boolean = allowTest
    @Volatile private var running = false
    private var udp: DatagramSocket? = null
    private var server: ServerSocket? = null
    private var sock: Socket? = null
    private var out: OutputStream? = null
    private var mlock: WifiManager.MulticastLock? = null
    private var name = "StradaOS"
    private val id = java.lang.Long.toHexString(SecureRandom().nextLong())

    // estado (se lee desde el hilo principal)
    @JvmField @Volatile var state: Int = OFF
    @JvmField @Volatile var device: String = ""
    @JvmField @Volatile var videoW: Int = 0
    @JvmField @Volatile var videoH: Int = 0
    @JvmField @Volatile var rttMs: Int = -1
    @JvmField @Volatile var showing: Boolean = false
    @JvmField @Volatile var error: String? = null

    /** r2b: último error al abrir el decodificador (StradaOS Prueba lo muestra en el panel). */
    @JvmField @Volatile var decError: String? = null

    /** Ya se dibujó al menos un cuadro en el panel. */
    @JvmField @Volatile var live: Boolean = false

    /** 2.45: el celular sabe recibir toques (StradaOS Link 1.1+ anunció CAP_TOUCH). */
    @JvmField @Volatile var touchCapable: Boolean = false

    /** 2.45: estado del control táctil que manda el celular (Link.CTRL_*; -1 = aún no lo dijo). */
    @JvmField @Volatile var control: Int = -1

    /** 2.45 r2: el celular sabe girar a horizontal (Link 1.1+) y su estado (Link.ORIENT_*; -1 = aún no lo dijo). */
    @JvmField @Volatile var rotateCapable: Boolean = false
    @JvmField @Volatile var orient: Int = -1

    /** 2.45: toques y botones que se mandaron en esta conexión (diagnóstico de StradaOS Prueba y regresión). */
    @JvmField @Volatile var touchesSent: Int = 0

    // 2.45: un solo hilo para los toques (llegan hasta 60 por segundo: un hilo por mensaje sería demasiado)
    private var ctlThread: HandlerThread? = null
    private var ctl: Handler? = null
    private val tlock = Any()
    private var pendingMove: ByteArray? = null

    // video
    private val lock = Any()
    private var surface: Surface? = null
    private var surfW = 0
    private var surfH = 0
    private var dec: LinkDecoder? = null
    private var csd: ByteArray? = null
    private var cfgW = 0
    private var cfgH = 0
    private var lastKeyAsk = 0L

    /**
     * r8: cuadros por segundo que se le piden al celular (Link 1.0.5+ los manda a ritmo fijo). Vive en la sesión y no en
     * el decodificador, que se vuelve a abrir al girar el celular o al esconder el panel.
     */
    @Volatile private var rateIdx = 0
    private var lastSlower = 0L
    private var lastFaster = 0L
    private var rateLocked = false          // subir el ritmo la volvió a atrasar: se queda así hasta desconectar

    fun setName(n: String) {
        name = n
    }

    private fun begin() {
        running = true
        state = WAITING
        try {
            val wm = app.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            if (wm != null) {
                val ml = wm.createMulticastLock("StradaOS Link")
                ml.setReferenceCounted(false)
                ml.acquire()
                mlock = ml
            }
        } catch (ignored: Throwable) { }
        thread("StradaLinkUdp") { udpLoop() }
        thread("StradaLinkBeacon") { beaconLoop() }
        thread("StradaLinkTcp") { acceptLoop() }
        changed()
    }

    private fun end() {
        running = false
        state = OFF
        try { udp?.close() } catch (ignored: Throwable) { }
        try { server?.close() } catch (ignored: Throwable) { }
        closeSession(true)
        try { mlock?.release() } catch (ignored: Throwable) { }
        synchronized(tlock) {
            ctlThread?.quit()
            ctlThread = null
            ctl = null
        }
        synchronized(lock) {
            val d = dec
            if (d != null) {
                d.release()
                dec = null
                live = false
            }
        }
    }

    // ───────────── descubrimiento ─────────────

    private fun hereMsg(): ByteArray {
        return try {
            (Link.MAGIC + "\n" + Link.VERSION + "\nHERE\n" + Link.TCP_PORT + "\n" + name + "\n" + id).toByteArray(Charsets.UTF_8)
        } catch (e: Exception) {
            ByteArray(0)
        }
    }

    private fun udpLoop() {
        var tries = 0
        while (running && tries < 30) {
            try {
                val s = DatagramSocket(null as java.net.SocketAddress?)
                s.reuseAddress = true
                s.broadcast = true
                s.bind(InetSocketAddress(Link.UDP_PORT))
                udp = s
                val buf = ByteArray(512)
                while (running) {
                    val p = DatagramPacket(buf, buf.size)
                    s.receive(p)
                    val m = String(p.data, 0, p.length, Charsets.UTF_8)
                    if (m.startsWith(Link.MAGIC + "\n") && m.contains("\nPROBE")) {
                        val r = hereMsg()
                        s.send(DatagramPacket(r, r.size, p.address, p.port))
                    }
                }
                return
            } catch (t: Throwable) {
                if (!running) return
                Guard.log("Link: UDP " + t)
                SystemClock.sleep(3000L)
            }
            tries++
        }
    }

    /** Cada 2 s, mientras nadie está conectado: «aquí estoy» por difusión (el celular lo ve sin preguntar). */
    private fun beaconLoop() {
        while (running) {
            val u = udp
            if (state == WAITING && u != null) {
                val r = hereMsg()
                // la lista de redes cambia (Wi-Fi que se conecta): se vuelve a leer en cada aviso
                val to = Link.broadcasts()
                for (a in to) {
                    try { u.send(DatagramPacket(r, r.size, a, Link.UDP_PORT)) } catch (ignored: Throwable) { }
                }
            }
            SystemClock.sleep(2000L)
        }
    }

    // ───────────── sesión ─────────────

    private fun acceptLoop() {
        var tries = 0
        while (running && tries < 30) {
            try {
                val ss = ServerSocket()
                ss.reuseAddress = true
                ss.bind(InetSocketAddress(Link.TCP_PORT))
                server = ss
                while (running) {
                    val c = ss.accept()
                    if (sock != null) {                     // ya hay un celular: se rechaza con motivo
                        try {
                            Link.write(c.getOutputStream(), Link.REJECT, byteArrayOf(Link.R_BUSY.toByte()))
                        } catch (ignored: Throwable) { }
                        try { c.close() } catch (ignored: Throwable) { }
                        continue
                    }
                    session(c)
                }
                return
            } catch (t: Throwable) {
                if (!running) return
                Guard.log("Link: TCP " + t)
                SystemClock.sleep(3000L)
            }
            tries++
        }
    }

    private fun session(c: Socket) {
        sock = c
        thread("StradaLinkSession", Runnable {
            try {
                c.tcpNoDelay = true
                c.soTimeout = 9000
                try { c.receiveBufferSize = 512 * 1024 } catch (ignored: Throwable) { }
                val input = DataInputStream(BufferedInputStream(c.getInputStream(), 64 * 1024))
                val output = c.getOutputStream()
                out = output
                // 1) número al azar + datos de la pantalla
                val nonce = ByteArray(32)
                SecureRandom().nextBytes(nonce)
                val ch = ByteArrayOutputStream()
                ch.write(Link.VERSION)
                ch.write(nonce)
                val wh = screenPx()
                ch.write(Link.u16pair(wh[0], wh[1]))
                Link.utf(ch, name)
                ch.write(Link.u32(Link.CAP_TOUCH or Link.CAP_ROTATE))   // 2.45: Link 1.0.x ignora lo que sobra
                Link.write(output, Link.CHALLENGE, ch.toByteArray())
                // 2) la firma de la app oficial
                val a = Link.read(input)
                if (a.type != Link.AUTH) throw java.io.IOException("se esperaba AUTH")
                val pos = intArrayOf(1)
                val ver = a.data[0].toInt() and 255
                val appVer = Link.utf(a.data, pos)
                val dev = Link.utf(a.data, pos)
                val sl = Link.u16(a.data, pos[0])
                val sig = ByteArray(sl)
                System.arraycopy(a.data, pos[0] + 2, sig, 0, sl)
                val at = pos[0] + 2 + sl                     // 2.45: capacidades del celular (Link 1.1+)
                val caps = if (a.data.size >= at + 4) Link.u32(a.data, at) else 0
                if (ver != Link.VERSION) {
                    Link.write(output, Link.REJECT, byteArrayOf(Link.R_VERSION.toByte()))
                    fail("Versión de StradaOS Link distinta: actualiza las dos apps")
                    return@Runnable
                }
                if (!Link.verify(nonce, dev, sig, allowTest)) {
                    Link.write(output, Link.REJECT, byteArrayOf(Link.R_SIGNATURE.toByte()))
                    fail("Esa app no es StradaOS Link oficial")
                    return@Runnable
                }
                Link.write(output, Link.WELCOME, null)
                device = if (dev.isNotEmpty()) dev else "Android"
                error = null
                rttMs = -1
                rateIdx = 0                 // el celular arranca a 30
                lastSlower = 0
                lastFaster = 0
                rateLocked = false
                touchCapable = (caps and Link.CAP_TOUCH) != 0
                rotateCapable = (caps and Link.CAP_ROTATE) != 0
                control = -1
                orient = -1
                touchesSent = 0
                synchronized(tlock) { pendingMove = null }
                state = CONNECTED
                Guard.log("Link: conectado " + device + " (" + appVer + ")" + (if (touchCapable) " con control táctil" else ""))
                main.post {
                    val l = listener
                    if (l != null) {
                        l.onLinkChanged()
                        l.onLinkConnected()
                    }
                }
                sendView()
                thread("StradaLinkPing") { pingLoop(c) }
                // 3) video
                while (running && sock === c) {
                    val m = Link.read(input)
                    when (m.type) {
                        Link.CONFIG -> onConfig(m.data)
                        Link.FRAME -> onFrame(m.data)
                        Link.PING -> Link.write(output, Link.PONG, m.data)
                        Link.PONG ->
                            if (m.data.size == 8) {
                                rttMs = Math.max(0L, SystemClock.uptimeMillis() - Link.u64(m.data, 0)).toInt()
                                changed()
                            }
                        Link.CTRL ->
                            if (m.data.isNotEmpty() && (m.data[0].toInt() and 255) != control) {
                                control = m.data[0].toInt() and 255
                                Guard.log("Link: control táctil " + (if (control == Link.CTRL_ON) "listo" else if (control == Link.CTRL_NO) "no disponible en este celular" else "sin activar en el celular"))
                                changed()
                            }
                        Link.ORIENT ->
                            if (m.data.isNotEmpty() && (m.data[0].toInt() and 255) != orient) {
                                orient = m.data[0].toInt() and 255
                                Guard.log("Link: giro " + (if ((orient and Link.ORIENT_CAN) == 0) "sin permiso en el celular" else if ((orient and Link.ORIENT_LAND) != 0) "horizontal" else "normal"))
                                changed()
                            }
                        Link.BYE -> throw EOFException()
                        else -> {}
                    }
                }
            } catch (t: Throwable) {
                if (running && sock === c) Guard.log("Link: fin de sesión " + t)
            } finally {
                if (sock === c) closeSession(false)
            }
        })
    }

    private fun fail(msg: String) {
        error = msg
        Guard.log("Link: " + msg)
        changed()
    }

    private fun pingLoop(c: Socket) {
        val b = ByteArray(8)
        while (running && sock === c) {
            var t = SystemClock.uptimeMillis()
            for (i in 7 downTo 0) {
                b[i] = t.toByte()
                t = t ushr 8
            }
            val o = out ?: return
            try { Link.write(o, Link.PING, b) } catch (e: Throwable) { return }
            SystemClock.sleep(2000L)
        }
    }

    private fun closeSession(bye: Boolean) {
        val c = sock
        sock = null
        if (c != null) {
            if (bye) try { Link.write(c.getOutputStream(), Link.BYE, null) } catch (ignored: Throwable) { }
            try { c.close() } catch (ignored: Throwable) { }
        }
        synchronized(lock) {
            val d = dec
            if (d != null) {
                d.release()
                dec = null
                live = false
            }
            csd = null
            cfgW = 0
            cfgH = 0
        }
        val was = state == CONNECTED
        if (running) state = WAITING
        touchCapable = false
        rotateCapable = false
        control = -1
        orient = -1
        synchronized(tlock) { pendingMove = null }
        videoW = 0
        videoH = 0
        rttMs = -1
        if (was) changed()
    }

    /** Termina la sesión desde la pantalla (botón «Desconectar»). */
    fun disconnect() {
        thread("StradaLinkBye") { closeSession(true) }
    }

    private fun screenPx(): IntArray {
        val dm = app.resources.displayMetrics
        return intArrayOf(dm.widthPixels, dm.heightPixels)
    }

    private fun onConfig(d: ByteArray) {
        val w = Link.u16(d, 0)
        val h = Link.u16(d, 2)
        val c = ByteArray(d.size - 4)
        System.arraycopy(d, 4, c, 0, c.size)
        val resized = w != videoW || h != videoH
        synchronized(lock) {
            csd = c
            cfgW = w
            cfgH = h
            val dd = dec
            if (dd != null) {
                dd.release()
                dec = null
                live = false
            }
        }
        videoW = w
        videoH = h
        if (resized) changed()   // el panel cambia de forma (vertical ↔ horizontal) y pone la superficie del tamaño nuevo
        openDecoder()
    }

    private fun onFrame(d: ByteArray) {
        val dd = synchronized(lock) { dec }
        if (dd == null) return
        val key = (d[0].toInt() and 1) != 0
        dd.feed(d, 9, d.size - 9, Link.u64(d, 1), key)
    }

    /** Abre el decodificador cuando hay video y la superficie del panel ya tiene el tamaño del video. */
    private fun openDecoder() {
        synchronized(lock) {
            val s = surface ?: return
            val cfg = csd ?: return
            if (dec != null) return
            if (surfW != cfgW || surfH != cfgH) return      // espera a que la superficie tome el tamaño nuevo
            try {
                dec = LinkDecoder(s, cfgW, cfgH, cfg, object : LinkDecoder.Events {
                    override fun needKeyframe() {
                        askKey()
                    }

                    override fun firstFrame() {
                        live = true
                        changed()
                    }

                    override fun restart() {
                        restartDecoder()
                    }

                    override fun behind(w: Int, h: Int, why: String) {
                        slower(w, h, why)
                    }

                    override fun healthy() {
                        faster()
                    }
                })
                error = null
                decError = null
            } catch (t: Throwable) {
                Guard.log("Link: el decodificador no aceptó $cfgW×$cfgH: $t")
                decError = cfgW.toString() + "×" + cfgH + " · " + (t.message ?: t.toString())
                val w = cfgW
                val h = cfgH
                thread("StradaLinkFail", Runnable {
                    try { Link.write(out!!, Link.DEC_FAIL, Link.u16pair(w, h)) } catch (ignored: Throwable) { }
                })
                return
            }
        }
        askKey()
    }

    /**
     * r8: la pantalla no alcanza con el ritmo actual: primero menos cuadros por segundo (30 → 24 → 20 → 15) y, ya en
     * 15, un video más pequeño (hasta 480). Como mucho un cambio cada 4 s, para que el anterior alcance a notarse.
     */
    private fun slower(w: Int, h: Int, why: String) {
        val now = SystemClock.uptimeMillis()
        synchronized(RATES) {
            if (now - lastSlower < 4000) return
            lastSlower = now
            if (lastFaster > 0 && now - lastFaster < 15000) rateLocked = true
        }
        val o = out
        if (o == null || state != CONNECTED) return
        if (rateIdx < RATES.size - 1) {
            rateIdx++
            val f = RATES[rateIdx]
            Guard.log("Link: la pantalla no alcanza (" + why + "), se piden " + f + " cuadros por segundo")
            thread("StradaLinkFps", Runnable {
                try { Link.write(o, Link.FPS, byteArrayOf(f.toByte())) } catch (ignored: Throwable) { }
            })
        } else if (Math.max(w, h) > 480) {
            Guard.log("Link: la pantalla no alcanza con " + w + "×" + h + " a " + RATES[rateIdx] + " fps (" + why + "), se pide un video más pequeño")
            thread("StradaLinkSlow", Runnable {
                try { Link.write(o, Link.DEC_FAIL, Link.u16pair(w, h)) } catch (ignored: Throwable) { }
            })
        }
        changed()
    }

    /** r8: 20 s estable con el ritmo bajado: se sube uno (solo los cuadros por segundo, nunca el tamaño). */
    private fun faster() {
        val now = SystemClock.uptimeMillis()
        synchronized(RATES) {
            if (rateIdx == 0 || rateLocked || now - lastSlower < 20000 || now - lastFaster < 20000) return
            lastFaster = now
        }
        val o = out
        if (o == null || state != CONNECTED) return
        rateIdx--
        val f = RATES[rateIdx]
        Guard.log("Link: la pantalla va al día, se suben a " + f + " cuadros por segundo")
        thread("StradaLinkFps", Runnable {
            try { Link.write(o, Link.FPS, byteArrayOf(f.toByte())) } catch (ignored: Throwable) { }
        })
        changed()
    }

    /** Cuadros por segundo pedidos al celular (diagnóstico de StradaOS Prueba). */
    fun fpsTarget(): Int = RATES[rateIdx]

    /** Cuadros en cola dentro del decodificador (-1 = sin decodificador), para el diagnóstico de StradaOS Prueba. */
    fun decoderPending(): Int {
        val d = synchronized(lock) { dec }
        return d?.pending() ?: -1
    }

    /** Gancho de pruebas «celular-lento»: actúa como si la pantalla no alcanzara (para la regresión). */
    fun debugSlower() {
        synchronized(RATES) { lastSlower = 0 }
        slower(videoW, videoH, "prueba")
    }

    /** r5: el decodificador no se pudo vaciar: se cierra y se abre otro con la misma configuración. */
    private fun restartDecoder() {
        thread("StradaLinkRestart", Runnable {
            synchronized(lock) {
                val d = dec
                if (d != null) {
                    d.release()
                    dec = null
                }
            }
            openDecoder()
        })
    }

    /** Cuadros por segundo que llegan (-1 = aún no se sabe), para el diagnóstico de StradaOS Prueba. */
    fun decoderFps(): Int {
        val d = synchronized(lock) { dec }
        return d?.fps() ?: -1
    }

    /** Veces que el decodificador se vació por atraso en esta conexión (diagnóstico de StradaOS Prueba). */
    fun catchUps(): Int {
        val d = synchronized(lock) { dec }
        return d?.catchUpCount ?: 0
    }

    private fun askKey() {
        val now = SystemClock.uptimeMillis()
        if (now - lastKeyAsk < 400) return
        lastKeyAsk = now
        val o = out ?: return
        if (state != CONNECTED) return
        thread("StradaLinkKey", Runnable {
            try { Link.write(o, Link.KEYFRAME, null) } catch (ignored: Throwable) { }
        })
    }

    private fun sendView() {
        val o = out ?: return
        if (state != CONNECTED) return
        val on = showing
        thread("StradaLinkView", Runnable {
            try { Link.write(o, Link.VIEW, byteArrayOf((if (on) 1 else 0).toByte())) } catch (ignored: Throwable) { }
        })
    }

    /** La superficie del panel (null = el panel se escondió). w×h = tamaño de su búfer. */
    fun setSurface(s: Surface?, w: Int, h: Int) {
        synchronized(lock) {
            val d = dec
            if (d != null && (s !== surface || w != surfW || h != surfH)) {
                d.release()
                dec = null
                live = false
            }
            surface = s
            surfW = w
            surfH = h
        }
        val on = s != null
        if (on != showing) {
            showing = on
            sendView()
        }
        if (on) openDecoder()
    }

    fun hasPicture(): Boolean = live

    // ───────────── 2.45: control táctil ─────────────

    /** true si se puede tocar el celular desde la pantalla ahora mismo. */
    fun canTouch(): Boolean = state == CONNECTED && touchCapable && control == Link.CTRL_ON

    /**
     * Un toque sobre el video: x e y de 0 a 1 dentro del cuadro de video de vw×vh. Los movimientos se juntan: si el
     * anterior aún no salió, se manda solo el último (con la red lenta no se hace cola).
     */
    fun touch(action: Int, x: Float, y: Float, vw: Int, vh: Int) {
        if (!canTouch() || vw <= 0 || vh <= 0) return
        val nx = Math.max(0, Math.min(65535, Math.round(x * 65535)))
        val ny = Math.max(0, Math.min(65535, Math.round(y * 65535)))
        val msg = byteArrayOf(
            action.toByte(), (nx ushr 8).toByte(), nx.toByte(), (ny ushr 8).toByte(), ny.toByte(),
            (vw ushr 8).toByte(), vw.toByte(), (vh ushr 8).toByte(), vh.toByte()
        )
        val hh = ctlHandler() ?: return
        if (action == Link.T_MOVE) {
            val had = synchronized(tlock) {
                val h = pendingMove != null
                pendingMove = msg
                h
            }
            if (!had) hh.post(sendMove)
            return
        }
        hh.post(Runnable {
            sendMove.run()                       // el último movimiento sale antes que el «arriba»
            send(Link.TOUCH, msg)
        })
    }

    /** Botón del sistema del celular (Link.K_BACK, K_HOME, K_RECENTS). */
    fun key(k: Int) {
        if (!canTouch()) return
        val msg = byteArrayOf(k.toByte())
        ctlHandler()?.post(Runnable { send(Link.KEY, msg) })
    }

    /** 2.45 r2: ¿se puede girar el celular desde aquí? (Link 1.1+ con el permiso «Mostrar sobre otras apps») */
    fun canRotate(): Boolean = state == CONNECTED && rotateCapable && orient >= 0 && (orient and Link.ORIENT_CAN) != 0

    fun landscape(): Boolean = orient >= 0 && (orient and Link.ORIENT_LAND) != 0

    /** Pide poner el celular en horizontal (true) o dejarlo normal (false). */
    fun rotate(land: Boolean) {
        if (!canRotate()) return
        val msg = byteArrayOf((if (land) 1 else 0).toByte())
        ctlHandler()?.post(Runnable { send(Link.ROTATE, msg) })
    }

    private val sendMove: Runnable = Runnable {
        val d = synchronized(tlock) {
            val x = pendingMove
            pendingMove = null
            x
        }
        if (d != null) send(Link.TOUCH, d)
    }

    private fun send(type: Int, d: ByteArray?) {
        val o = out ?: return
        if (state != CONNECTED) return
        try {
            Link.write(o, type, d)
            touchesSent++
        } catch (ignored: Throwable) { }
    }

    private fun ctlHandler(): Handler? {
        synchronized(tlock) {
            if (ctl == null && running) {
                val t = HandlerThread("StradaLinkCtl", android.os.Process.THREAD_PRIORITY_DISPLAY)
                t.start()
                ctlThread = t
                ctl = Handler(t.looper)
            }
            return ctl
        }
    }

    /** Demora del decodificador de la pantalla en ms (-1 = aún no se sabe), para el diagnóstico de StradaOS Prueba. */
    fun decoderDelayMs(): Int {
        val d = synchronized(lock) { dec }
        return d?.delayMs() ?: -1
    }

    /** true si el decodificador usa el SPS ajustado (sin cuadros guardados). */
    fun decoderFixed(): Boolean {
        val d = synchronized(lock) { dec }
        return d != null && d.spsFixed
    }

    private fun changed() {
        main.post {
            val l = listener
            if (l != null && inst === this) l.onLinkChanged()
        }
    }

    companion object {
        const val OFF = 0
        const val WAITING = 1
        const val CONNECTED = 2

        private var inst: LinkServer? = null

        private val RATES = intArrayOf(30, 24, 20, 15)

        @JvmStatic
        fun get(): LinkServer? = inst

        @JvmStatic
        fun start(c: Context, screenName: String, l: Listener, allowTest: Boolean) {
            val cur = inst
            if (cur != null) {
                cur.name = screenName
                return
            }
            val s = LinkServer(c, l, allowTest)
            inst = s
            s.name = screenName
            s.begin()
        }

        @JvmStatic
        fun stop() {
            val s = inst
            inst = null
            s?.end()
        }

        private fun thread(n: String, r: Runnable) {
            // pila de 256 KB: como el hilo del escáner, para no depender de la pila chica de algunos Android 4.2
            val t = Thread(null, r, n, 256L * 1024)
            t.isDaemon = true
            t.start()
        }
    }
}
