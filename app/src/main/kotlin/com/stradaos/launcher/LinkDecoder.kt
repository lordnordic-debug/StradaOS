package com.stradaos.launcher

import android.media.MediaCodec
import android.media.MediaFormat
import android.view.Surface
import java.nio.ByteBuffer

/**
 * Decodificador H.264 del video que manda StradaOS Link. Usa el decodificador de la pantalla (MediaCodec existe desde
 * Android 4.1) y dibuja directo en la superficie del panel, sin copias. Las entradas llegan desde el hilo de la red y
 * las salidas se sacan en un hilo propio, así un cuadro nunca espera al siguiente.
 */
class LinkDecoder(surface: Surface, w: Int, h: Int, csd: ByteArray, ev: Events) {

    interface Events {
        /** El decodificador perdió cuadros o se reinició: hace falta un cuadro clave. */
        fun needKeyframe()

        /** Primer cuadro dibujado (para quitar el «Conectando…» del panel). */
        fun firstFrame()

        /** r5: el decodificador no se pudo vaciar: hay que cerrarlo y abrir uno nuevo. */
        fun restart()

        /**
         * r8: el decodificador no alcanza con el ritmo actual (se le acumulan cuadros o no tiene dónde recibirlos):
         * LinkServer le pide al celular menos cuadros por segundo y, al llegar al mínimo, un video más pequeño.
         */
        fun behind(w: Int, h: Int, why: String)

        /** r8: 20 s sin atraso: si se había bajado el ritmo (por un atasco pasajero), se puede volver a subir uno. */
        fun healthy()
    }

    val width: Int
    val height: Int
    private val codec: MediaCodec
    private val events: Events
    private var inputs: Array<ByteBuffer>
    @Volatile private var running = true
    private var waitKey = true
    private var shown = false
    private val out: Thread
    var frames: Long = 0
    var dropped: Long = 0

    /** r5: SPS + PPS para volver a dárselos al decodificador después de vaciarlo. */
    private val config: ByteArray?
    @Volatile private var needConfig = false

    // r5: cuadros por segundo que llegan (diagnóstico de StradaOS Prueba)
    private var fpsFrom = 0L
    private var fpsCount = 0
    @Volatile private var fpsValue = -1

    // r5: vaciados por atraso. r8: solo de emergencia (más de 0,6 s de atraso); lo normal es bajar el ritmo
    private var lastCatchUp = 0L
    @Volatile var catchUpCount: Int = 0
    @Volatile private var gen = 0
    @Volatile private var dead = false

    // r8: cuadros que entraron al decodificador y cuadros que salieron (dibujados o saltados): la diferencia es la cola
    @Volatile private var queued: Long = 0
    @Volatile private var outs: Long = 0
    private var lastCheck = 0L
    private var behindSince = 0L
    private var healthySince = 0L
    private val fullAt = LongArray(3)
    private var fullIdx = 0

    /** 2.44 r2: el SPS se ajustó para mostrar cada cuadro sin guardarlo (ver Sps). */
    val spsFixed: Boolean

    // demora del decodificador: cuándo entró cada cuadro (cola en orden de entrada) y promedio de lo que tarda en salir
    private val inPts = LongArray(64)
    private val inAt = LongArray(64)
    private var inHead = 0
    private var inCount = 0
    private var misses = 0
    private var orderMode = false
    private var missLogged = false
    @Volatile private var delayAvg = -1f

    /** Lanza una excepción si el decodificador no acepta este tamaño (el celular baja la resolución y vuelve a probar). */
    init {
        width = w
        height = h
        events = ev
        val sp = Link.splitCsd(csd)
        val fixed = sp[0]?.let { Sps.lowLatency(it) }
        var c: MediaCodec? = null
        var last: Exception? = null
        var usedFix = false
        val errs = StringBuilder()
        // r2b: escalera de intentos. Algunas pantallas (una tablet Huawei con Android 12) no abrían el decodificador en
        // la r2: primero SPS ajustado con las claves de baja demora, luego sin las claves, y al final todo como en la r1.
        val ladder = if (fixed != null) arrayOf(intArrayOf(1, 1), intArrayOf(1, 0), intArrayOf(0, 1), intArrayOf(0, 0))
        else arrayOf(intArrayOf(0, 1), intArrayOf(0, 0))
        for (at in ladder) {
            if (c != null) break
            val useFix = at[0] == 1
            val keys = at[1] == 1
            val s0 = if (useFix) fixed else sp[0]
            val f = MediaFormat.createVideoFormat("video/avc", w, h)
            if (s0 != null) f.setByteBuffer("csd-0", ByteBuffer.wrap(s0))
            val pps = sp[1]
            if (pps != null) f.setByteBuffer("csd-1", ByteBuffer.wrap(pps))
            // un cuadro clave de 720p puede pasar del búfer que algunas pantallas dan por defecto
            f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, Math.max(256 * 1024, w * h))
            if (keys) {
                // pantallas nuevas: modo de baja demora y prioridad de tiempo real
                if (android.os.Build.VERSION.SDK_INT >= 30) f.setInteger("low-latency", 1)
                if (android.os.Build.VERSION.SDK_INT >= 23) f.setInteger("priority", 0)
            }
            var m: MediaCodec? = null
            try {
                val mm = MediaCodec.createDecoderByType("video/avc")
                m = mm
                mm.configure(f, surface, null, 0)
                mm.setVideoScalingMode(MediaCodec.VIDEO_SCALING_MODE_SCALE_TO_FIT)
                mm.start()
                c = mm
                usedFix = useFix
                if (errs.length > 0) Guard.log("Link: decodificador abierto con SPS " + (if (useFix) "ajustado" else "original") +
                    (if (keys) "" else ", sin claves de baja demora") + " (antes: " + errs + ")")
            } catch (e: Exception) {
                last = e
                errs.append(if (errs.length > 0) " | " else "").append(if (useFix) "SPS aj." else "SPS orig.").append(if (keys) "+claves" else "")
                    .append(": ").append(e.javaClass.simpleName).append(if (e.message != null) " " + e.message else "")
                if (m != null) try { m.release() } catch (ignored: Throwable) { }
            }
        }
        if (c == null) {
            throw Exception(errs.toString(), last)
        }
        spsFixed = usedFix
        val s0 = if (usedFix) fixed else sp[0]
        val pps = sp[1]
        config = if (s0 != null && pps != null) {
            val cfg = ByteArray(s0.size + pps.size)
            System.arraycopy(s0, 0, cfg, 0, s0.size)
            System.arraycopy(pps, 0, cfg, s0.size, pps.size)
            cfg
        } else null
        codec = c
        inputs = c.inputBuffers
        out = Thread(Runnable { drain() }, "StradaLinkOut")
        out.start()
    }

    /** Un cuadro desde la red. Si el decodificador está lleno se descarta y se espera el próximo cuadro clave. */
    fun feed(data: ByteArray, offset: Int, length: Int, ptsUs: Long, key: Boolean) {
        if (!running || dead) return
        countFps()
        if (!waitKey && check()) return
        if (waitKey && !key) {
            dropped++
            return
        }
        if (needConfig) {
            if (!key) {
                dropped++
                return
            }
            if (!queueConfig()) return
        }
        var d = data
        var off = offset
        var len = length
        if (key && spsFixed && hasSps(d, off, len)) {           // SPS repetido dentro del cuadro clave: también se ajusta
            val f = Sps.fixAnnexB(d, off, len)
            if (f != null) {
                d = f
                off = 0
                len = f.size
            }
        }
        try {
            // r8: si el decodificador no tiene dónde recibir, se espera un poco antes de botar el cuadro: hasta 400 ms un
            // cuadro clave (si se bota, se pide otro, y con un decodificador lento se botaba también ese: la imagen no
            // aparecía nunca; visto en el emulador de Android 10) y hasta 120 ms los demás. Esperar ya es señal de atraso.
            var i = codec.dequeueInputBuffer(40000L)
            if (i < 0) {
                inputFull()
                var t = if (key) 9 else 2
                while (i < 0 && t > 0 && running && !dead) {
                    i = codec.dequeueInputBuffer(40000L)
                    t--
                }
            }
            if (i < 0) {
                dropped++
                waitKey = true
                events.needKeyframe()
                return
            }
            val b = inputs[i]
            b.clear()
            if (len > b.capacity()) {          // cuadro más grande que el búfer: se descarta (pasa muy rara vez)
                codec.queueInputBuffer(i, 0, 0, ptsUs, 0)
                dropped++
                waitKey = true
                events.needKeyframe()
                return
            }
            b.put(d, off, len)
            var n = len
            if (len + AUD.size <= b.capacity()) {
                b.put(AUD)
                n += AUD.size
            }
            synchronized(inPts) {
                if (inCount == inPts.size) {
                    inHead = (inHead + 1) % inPts.size
                    inCount--
                }
                val t = (inHead + inCount) % inPts.size
                inPts[t] = ptsUs
                inAt[t] = android.os.SystemClock.uptimeMillis()
                inCount++
            }
            codec.queueInputBuffer(i, 0, n, ptsUs, 0)
            queued++
            waitKey = false
            frames++
        } catch (e: IllegalStateException) {
            Guard.log("Link: decodificador " + e)
            waitKey = true
            events.needKeyframe()
        }
    }

    private fun drain() {
        val info = MediaCodec.BufferInfo()
        while (running) {
            try {
                val g = gen
                var o = codec.dequeueOutputBuffer(info, 20000L)
                if (o >= 0) {
                    // r5: si ya hay otro cuadro listo detrás, este se suelta sin dibujar: siempre se ve el más nuevo
                    var pts = info.presentationTimeUs
                    while (true) {
                        val nx = codec.dequeueOutputBuffer(info, 0L)
                        if (nx < 0 || g != gen) break
                        codec.releaseOutputBuffer(o, false)
                        outs++
                        measure(pts)
                        o = nx
                        pts = info.presentationTimeUs
                    }
                    if (g != gen) continue           // se vació mientras tanto: esos números ya no valen
                    codec.releaseOutputBuffer(o, true)
                    outs++
                    measure(pts)
                    if (!shown) {
                        shown = true
                        events.firstFrame()
                    }
                }
                // INFO_OUTPUT_BUFFERS_CHANGED / INFO_OUTPUT_FORMAT_CHANGED / INFO_TRY_AGAIN_LATER: nada que hacer
            } catch (t: Throwable) {
                if (running) {
                    Guard.log("Link: salida " + t)
                    try { Thread.sleep(30L) } catch (e: InterruptedException) { return }
                }
            }
        }
    }

    /**
     * r9: antes se buscaba el pts exacto, pero el decodificador del Picanto (Android 4.2) devuelve casi siempre un pts
     * distinto al que entró con el ritmo fijo de Link 1.0.5 (fotos de la r8), así que «dec» salía «…» casi siempre. Ahora: los cuadros salen en el mismo
     * orden en que entran (sin cuadros B), así que se toma el más viejo de la cola que esté a menos de 8 ms del pts de
     * salida (los más viejos que él no salieron: se olvidan). Si 30 seguidos no coinciden, se cuenta solo por orden.
     */
    private fun measure(pts: Long) {
        val now = android.os.SystemClock.uptimeMillis()
        var at = -1L
        synchronized(inPts) {
            if (!orderMode) {
                while (inCount > 0 && inPts[inHead] < pts - 8000) {
                    inHead = (inHead + 1) % inPts.size
                    inCount--
                }
                if (inCount > 0 && Math.abs(inPts[inHead] - pts) <= 8000) misses = 0
                else if (++misses >= 30) {
                    orderMode = true
                    Guard.log("Link: el pts de salida no coincide con el de entrada, la demora se mide por orden")
                } else if (!missLogged && inCount > 0) {
                    missLogged = true
                    Guard.log("Link: pts distinto a la salida (entró " + inPts[inHead] + ", salió " + pts + ")")
                }
            }
            // por orden: los que el decodificador botó por dentro no se cuentan (la cola no puede ser más larga que lo que
            // de verdad está adentro), así la demora no crece sola
            if (orderMode) while (inCount > pending() + 1) {
                inHead = (inHead + 1) % inPts.size
                inCount--
            }
            if (inCount > 0 && (orderMode || Math.abs(inPts[inHead] - pts) <= 8000)) {
                at = inAt[inHead]
                inHead = (inHead + 1) % inPts.size
                inCount--
            }
        }
        if (at < 0) return
        val d = (now - at).toFloat()
        delayAvg = if (delayAvg < 0) d else delayAvg * 0.85f + d * 0.15f
    }

    private fun countFps() {
        val now = android.os.SystemClock.uptimeMillis()
        if (fpsFrom == 0L) fpsFrom = now
        fpsCount++
        if (now - fpsFrom >= 1000) {
            fpsValue = Math.round(fpsCount * 1000f / (now - fpsFrom))
            fpsCount = 0
            fpsFrom = now
        }
    }

    /** Cuadros por segundo que llegan del celular, o -1 si aún no se sabe. */
    fun fps(): Int = fpsValue

    /** Cuadros dentro del decodificador (entraron y aún no salen). Lo normal en el Picanto: 1-3. */
    fun pending(): Int = Math.max(0L, queued - outs).toInt()

    /**
     * r8: ¿el decodificador alcanza? La causa de fondo de los retrasos de la r1-r7 era que el celular mandaba un ritmo
     * disparejo (hasta 48 cuadros por segundo moviéndose y 12-22 con la pantalla quieta): ahora StradaOS Link manda un
     * ritmo fijo, y si esta pantalla no alcanza con él, se le pide uno menor (30 → 24 → 20 → 15) en vez de vaciar.
     * Atrasado = 6 o más cuadros en cola, o más de 220 ms de demora, durante 2 s seguidos (una ráfaga del Wi-Fi no
     * cuenta). Emergencia (vaciar): 20 cuadros en cola o más de 0,6 s. Devuelve true si se vació (el cuadro se descarta).
     */
    private fun check(): Boolean {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - lastCheck < 250) return false
        lastCheck = now
        val p = pending()
        val d = if (delayAvg < 0) -1 else Math.round(delayAvg)
        if ((p >= 20 || d > 600) && now - lastCatchUp > 3000) {
            events.behind(width, height, "atraso de " + (if (d >= 0) "$d ms" else "$p cuadros"))
            catchUp(now, p, d)
            return true
        }
        if (p < 6 && (d < 0 || d <= 220)) {
            behindSince = 0
            // r9: si la demora no se pudo medir, vale solo la cola (antes el ritmo nunca volvía a subir)
            if (p <= 2 && d < 120) {
                if (healthySince == 0L) healthySince = now
                else if (now - healthySince >= 20000) {
                    healthySince = 0
                    events.healthy()
                }
            } else healthySince = 0
            return false
        }
        healthySince = 0
        if (behindSince == 0L) behindSince = now
        else if (now - behindSince >= 2000) {
            behindSince = 0
            events.behind(width, height, "cola de $p cuadros, $d ms")
        }
        return false
    }

    /** r8: el decodificador no tenía dónde recibir el cuadro: tres veces en 2 s = no alcanza con este ritmo. */
    private fun inputFull() {
        val now = android.os.SystemClock.uptimeMillis()
        val first = fullAt[fullIdx]
        fullAt[fullIdx] = now
        fullIdx = (fullIdx + 1) % fullAt.size
        if (first > 0 && now - first < 2000) {
            fullAt.fill(0L)
            events.behind(width, height, "decodificador lleno")
        }
    }

    /** Emergencia: tira lo atrasado (flush), espera un cuadro clave y vuelve a ver la imagen al día. */
    private fun catchUp(now: Long, p: Int, d: Int) {
        lastCatchUp = now
        catchUpCount++
        Guard.log("Link: el decodificador se atrasó ($p cuadros, $d ms), se vacía ($catchUpCount)")
        gen++
        try {
            codec.flush()
        } catch (t: Throwable) {
            Guard.log("Link: flush " + t)
            dead = true
            events.restart()
            return
        }
        synchronized(inPts) {
            inHead = 0
            inCount = 0
            misses = 0
        }
        delayAvg = -1f
        queued = 0
        outs = 0
        behindSince = 0
        waitKey = true
        needConfig = config != null
        dropped++
        events.needKeyframe()
    }

    /** Después de vaciarlo, el decodificador vuelve a recibir el SPS y el PPS antes del cuadro clave. */
    private fun queueConfig(): Boolean {
        try {
            val i = codec.dequeueInputBuffer(40000L)
            if (i < 0) {
                events.needKeyframe()
                return false
            }
            val b = inputs[i]
            b.clear()
            // needConfig solo se enciende cuando config no es nulo (ver catchUp)
            val cc = config!!
            b.put(cc)
            codec.queueInputBuffer(i, 0, cc.size, 0, MediaCodec.BUFFER_FLAG_CODEC_CONFIG)
            needConfig = false
            return true
        } catch (t: Throwable) {
            Guard.log("Link: config " + t)
            dead = true
            events.restart()
            return false
        }
    }

    /** Lo que tarda un cuadro desde que llega hasta que se dibuja (promedio, ms), o -1 si aún no se sabe. */
    fun delayMs(): Int = if (delayAvg < 0) -1 else Math.round(delayAvg)

    fun release() {
        if (!running) return
        running = false
        try { out.join(300L) } catch (ignored: InterruptedException) { }
        try { codec.stop() } catch (ignored: Throwable) { }
        try { codec.release() } catch (ignored: Throwable) { }
    }

    companion object {
        /**
         * r5: vuelve el delimitador (AUD, 00 00 00 01 09 F0) al final de cada cuadro, siempre encendido. En la r3 con y sin
         * dio parecido, pero en la r4 sin él el Picanto volvió a 79-133 ms con la pantalla quieta. No le hace daño a nadie.
         */
        private val AUD = byteArrayOf(0, 0, 0, 1, 9, 0xF0.toByte())

        private fun hasSps(d: ByteArray, off: Int, len: Int): Boolean {
            val end = Math.min(off + len, off + 256)
            var i = off
            while (i + 3 < end) {
                if (d[i].toInt() == 0 && d[i + 1].toInt() == 0 && d[i + 2].toInt() == 1 && (d[i + 3].toInt() and 0x1F) == 7) return true
                i++
            }
            return false
        }
    }
}
