package com.stradaos.launcher

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.lang.reflect.Field
import java.lang.reflect.InvocationHandler
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Proxy

/**
 * Pantallas HCN / Hengchen (issue #5: Android 8.1, chip AC8227L). El reproductor de fábrica (com.hcn.AutoMediaPlayer)
 * no pone la canción en su MediaSession, pero el sistema trae un servicio propio, «sourceinfo» (clases
 * android.sourceservice.*), que dice qué fuente suena y, para archivos locales, la ruta del archivo, el estado
 * («start», «paused», «stopped»), la duración y el tiempo. El launcher de fábrica lee las etiquetas del archivo
 * (título, artista, carátula) y StradaOS hace lo mismo.
 *
 * Todo va por reflexión: en cualquier otra pantalla la clase no existe, start() devuelve false y no hace nada más.
 * Solo se lee; nunca se le manda nada al servicio (ni se pide audio ni se tocan los efectos).
 */
class Hcn(c: Context, l: NowPlaying.Listener) {
    companion object {
        const val PLAYER = "com.hcn.AutoMediaPlayer"

        // ── para el diagnóstico ──
        @JvmField
        var status = "no se probó"

        @JvmField
        var lastInfo = "ninguna"

        @JvmField
        var sourcePkg = ""

        @JvmField
        var tagStatus = "—"

        @JvmField
        var lastAt = 0L

        @JvmField
        var events = 0

        @JvmField
        var present = false      // la pantalla tiene el servicio

        private var instance: Hcn? = null

        /** Hay una canción local de la pantalla sonando: lo que mande el Bluetooth (celular en pausa) no la reemplaza. */
        @JvmStatic
        fun blocksBt(): Boolean {
            val h = instance
            return h != null && h.shown && "start".equals(h.curState, ignoreCase = true)
        }

        @JvmStatic
        fun simulate(file: String?, state: String?, posS: Int, durS: Int) {
            val h = instance ?: return
            val f = Fake()
            f.fileName = file
            f.state = state
            f.position = posS * 1000
            f.duration = durS * 1000
            if (!h.running) status = "simulado (gancho de prueba)"
            sourcePkg = if (file == null || file.isEmpty()) "" else PLAYER
            h.process(f, true)
        }

        @JvmStatic
        fun report(): String {
            val b = StringBuilder("Pantalla HCN (servicio sourceinfo): ").append(status)
            val h = instance
            if (!present && h != null && !h.shown) return b.toString()
            b.append("\n  fuente del equipo: ").append(if (sourcePkg.isEmpty()) "—" else sourcePkg)
            b.append("\n  última lectura: ").append(lastInfo)
            if (lastAt > 0) b.append(", hace ").append((SystemClock.elapsedRealtime() - lastAt) / 1000).append(" s")
            b.append("\n  avisos recibidos: ").append(events)
            b.append("\n  etiquetas del archivo: ").append(tagStatus)
            return b.toString()
        }

        // ── utilidades ──
        private fun sf(o: Any?, name: String): String? {
            try {
                val f: Field = o!!.javaClass.getField(name)
                val v = f.get(o)
                return v?.toString()
            } catch (e: Throwable) {
                return null
            }
        }

        private fun nf(o: Any?, name: String): Long {
            try {
                val v = o!!.javaClass.getField(name).get(o)
                return if (v is Number) v.toLong() else -1
            } catch (e: Throwable) {
                return -1
            }
        }

        private fun clean(s: String?): String? {
            if (s == null) return null
            val t = s.trim()
            if (t.isEmpty() || "<unknown>".equals(t, ignoreCase = true) || "unknown".equals(t, ignoreCase = true)) return null
            return t
        }

        @JvmStatic
        fun fromFileName(path: String): String {
            var n = path.substring(path.lastIndexOf('/') + 1)
            val dot = n.lastIndexOf('.')
            if (dot > 0) n = n.substring(0, dot)
            n = n.replace('_', ' ')
            n = n.replace(Regex("\\s+"), " ").trim()
            return if (n.isEmpty()) path else n
        }

        private fun decode(b: ByteArray, max: Int): Bitmap? {
            val o = BitmapFactory.Options()
            o.inJustDecodeBounds = true
            BitmapFactory.decodeByteArray(b, 0, b.size, o)
            var s = 1
            while (o.outWidth / (s * 2) >= max && o.outHeight / (s * 2) >= max) s *= 2
            val o2 = BitmapFactory.Options()
            o2.inSampleSize = s
            return BitmapFactory.decodeByteArray(b, 0, b.size, o2)
        }

        private fun err(e: Throwable?): String {
            if (e == null) return "?"
            val m = e.message
            return e.javaClass.simpleName + (if (m != null) ": " + m else "")
        }
    }

    private val ctx: Context = c.applicationContext
    private val listener: NowPlaying.Listener = l
    private val ui = Handler(Looper.getMainLooper())
    private var info: Any? = null                       // android.sourceservice.SourceInfo
    private var getMusicInfo: Method? = null
    private var getSourcePackage: Method? = null
    private var setListener: Method? = null
    private var running = false

    // lo último que se mandó a la pantalla
    private var curFile: String? = null
    private var curState: String? = null
    private var rawPos = -1L
    private var rawAt = 0L           // último tiempo que dio el servicio y cuándo cambió
    private var sentPos = -1L
    private var sentAt = 0L
    private var sentPlaying = false
    private var shown = false
    private var tagFile: String? = null
    private var tTitle: String? = null
    private var tArtist: String? = null
    private var tAlbum: String? = null
    private var tArt: Bitmap? = null
    private var loadSeq = 0
    private var labelPkg: String? = null
    private var labelText: String? = null

    init {
        instance = this
    }

    /** Se llama en el hilo principal (SourceInfo arma su Handler con el hilo que lo crea). */
    fun start(): Boolean {
        val cls: Class<*>
        try {
            cls = Class.forName("android.sourceservice.SourceInfo")
        } catch (e: Throwable) {
            status = "no aplica (esta pantalla no es HCN)"
            return false
        }
        present = true
        try {
            info = cls.getMethod("getInstance").invoke(null)
            getMusicInfo = cls.getMethod("getMusicInfo")
        } catch (e: InvocationTargetException) {
            status = "el servicio sourceinfo no respondió: " + err(e.cause)
            return false
        } catch (e: Throwable) {
            status = "no se pudo abrir SourceInfo: " + err(e)
            return false
        }
        try {
            getSourcePackage = cls.getMethod("getSourcePackage")
        } catch (ignored: Throwable) {
        }
        running = true
        status = "conectado, se consulta cada 2 s (sin avisos)"
        try {
            val iface = Class.forName("android.sourceservice.SourceInfo\$OnEventListener")
            val sl = cls.getMethod("setOnEventListener", iface)
            setListener = sl
            val proxy = Proxy.newProxyInstance(Hcn::class.java.classLoader, arrayOf<Class<*>>(iface),
                InvocationHandler { p, m, a ->
                    val n = m.name
                    when (n) {
                        "onMusicEvent" -> {
                            events++
                            val mi = if (a != null && a.isNotEmpty()) a[0] else null
                            ui.post { if (running) process(mi, true) }
                            null
                        }
                        "onSourceChanged" -> {
                            events++
                            ui.post(poll)
                            null
                        }
                        "hashCode" -> System.identityHashCode(p)
                        "equals" -> a != null && a.isNotEmpty() && p === a[0]
                        "toString" -> "StradaOS"
                        else -> null
                    }
                })
            sl.invoke(info, proxy)
            status = "conectado, con avisos del servicio"
        } catch (e: Throwable) {
            setListener = null
            status = "conectado, sin avisos (" + err(e) + "): se consulta cada 2 s"
        }
        ui.post(poll)
        return true
    }

    fun stop() {
        running = false
        ui.removeCallbacks(poll)
        if (setListener != null) try {
            setListener?.invoke(info, null as Any?)
        } catch (ignored: Throwable) {
        }
    }

    private val poll: Runnable = object : Runnable {
        override fun run() {
            ui.removeCallbacks(poll)
            if (!running) return
            try {
                val gm = getMusicInfo ?: throw IllegalStateException("sin getMusicInfo")
                process(gm.invoke(info), false)
            } catch (e: Throwable) {
                lastInfo = "error al leer: " + err(if (e is InvocationTargetException) e.cause else e)
            }
            ui.postDelayed(poll, if (shown || PLAYER == sourcePkg) 2000 else 5000)
        }
    }

    /** Lee la información del servicio (MusicInfo: className, fileName, state, duration, position). */
    private fun process(mi: Any?, event: Boolean) {
        val now = SystemClock.elapsedRealtime()
        lastAt = now
        try {
            getSourcePackage?.let { sourcePkg = it.invoke(info)?.toString() ?: "null" }
        } catch (ignored: Throwable) {
        }
        if (mi == null) {
            lastInfo = "vacía"
            hide()
            return
        }
        val cls = sf(mi, "className")
        val file = sf(mi, "fileName")
        val state = sf(mi, "state")
        val dur = nf(mi, "duration")
        val pos = nf(mi, "position")
        lastInfo = cls + " · " + (if (file == null || file.isEmpty()) "(sin archivo)" else file) + " · " + state +
            " · " + (pos / 1000) + "/" + (dur / 1000) + " s" + (if (event) " (aviso)" else "")
        if (file == null || file.trim().isEmpty()) {
            hide()
            return
        }
        val playing = "start".equals(state, ignoreCase = true)
        val newFile = file != curFile
        val newState = if (state == null) curState != null else state != curState
        // ¿El tiempo que da el servicio está vivo? Si no cambió desde la lectura anterior, es el de la última orden
        // (empezar, pausa, adelantar) y no sirve para corregir: StradaOS sigue contando el suyo.
        val posFresh = event || newFile || (pos >= 0 && pos != rawPos)
        if (pos != rawPos) {
            rawPos = pos
            rawAt = now
        }
        curState = state
        if (newFile) {
            curFile = file
            loadTags(file, dur)
            return
        }
        if (file != tagFile) return   // aún leyendo las etiquetas
        val expected = if (sentPos < 0) -1L else sentPos + (if (sentPlaying) now - sentAt else 0)
        val drift = posFresh && pos >= 0 && (expected < 0 || Math.abs(expected - pos) > 2500)
        if (!newState && !drift) return
        send(playing, dur, if (posFresh) pos else -1L, false)
    }

    private fun send(playing: Boolean, dur: Long, pos: Long, withTags: Boolean) {
        val now = SystemClock.elapsedRealtime()
        val t = NowPlaying.Track()
        t.origin = "hcn"
        t.source = label()
        t.title = tTitle
        t.artist = if (tArtist != null) tArtist else if (withTags) "" else null   // archivo sin artista: no queda el del anterior
        t.album = tAlbum
        if (withTags) {
            t.art = tArt
            t.artSet = true
        }
        t.playing = playing
        if (dur > 0) t.durationMs = dur
        if (pos >= 0) {
            t.positionMs = pos
            sentPos = pos
        } else if (sentPos >= 0 && sentPlaying) sentPos += now - sentAt
        sentAt = now
        sentPlaying = playing
        shown = true
        listener.onTrack(t)
    }

    private fun hide() {
        curFile = null
        curState = null
        rawPos = -1
        sentPos = -1
        if (!shown) return
        shown = false
        val t = NowPlaying.Track()
        t.origin = "hcn"
        t.clear = true
        t.artSet = true
        listener.onTrack(t)
    }

    /** Título, artista, álbum y carátula del archivo (en otro hilo: puede tardar). Sin etiquetas, el nombre del archivo. */
    private fun loadTags(file: String, dur: Long) {
        val seq = ++loadSeq
        Thread(Runnable {
            var ti: String? = null
            var ar: String? = null
            var al: String? = null
            var st = ""
            var art: Bitmap? = null
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(file)
                ti = clean(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE))
                ar = clean(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST))
                if (ar == null) ar = clean(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST))
                al = clean(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM))
                val pic = r.embeddedPicture
                if (pic != null) art = decode(pic, 480)
                st = if (ti != null) "leídas" + (if (art != null) ", con carátula" else ", sin carátula") else "el archivo no trae título: se usa su nombre"
            } catch (e: Throwable) {
                st = "no se pudieron leer (" + err(e) + "): se usa el nombre del archivo"
            } finally {
                try {
                    r.release()
                } catch (ignored: Throwable) {
                }
            }
            if (ti == null) ti = fromFileName(file)
            val fTi = ti
            val fAr = ar
            val fAl = al
            val fSt = st
            val fArt = art
            ui.post {
                if (seq != loadSeq || file != curFile) return@post
                tagFile = file
                tTitle = fTi
                tArtist = fAr
                tAlbum = fAl
                tArt = fArt
                tagStatus = fSt
                val playing = "start".equals(curState, ignoreCase = true)
                var pos = rawPos
                if (pos >= 0 && playing) pos += SystemClock.elapsedRealtime() - rawAt
                send(playing, dur, pos, true)
            }
        }, "StradaHcn").start()
    }

    private fun label(): String? {
        val pkg = if (sourcePkg.isNotEmpty()) sourcePkg else PLAYER
        if (pkg == labelPkg) return labelText
        val l: String? = try {
            val pm: PackageManager = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Throwable) {
            I18n.t("Música")
        }
        labelPkg = pkg
        labelText = l
        return l
    }

    // ── pruebas (solo StradaOS Prueba): «hcn-sim:ruta,estado,posición_s,duración_s» ──
    class Fake {
        @JvmField
        var className = "com.hcn.MediaActivity.MusicPlayerUiActivity"
        @JvmField
        var fileName: String? = null
        @JvmField
        var state: String? = null
        @JvmField
        var duration = 0
        @JvmField
        var position = 0
    }
}
