package com.stradaos.launcher

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import android.os.Environment
import android.util.Log
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.LinkedList
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * 2.35 r5: diagnóstico del video de la tarjeta del centro. Por cada video: el formato (códec, tamaño, perfil y nivel de
 * H.264), si la pantalla dice que lo puede decodificar, y qué pasó al abrirlo (errores, reintentos, primer cuadro). Lo
 * último queda en memoria para «Diagnóstico del video» (Ajustes → Mapa y clima) y todo se guarda en
 * StradaDiag/video.txt, para pedírselo a quien tenga un problema con un video.
 *
 * Todo con APIs de Android 4.1 (MediaExtractor, MediaCodecList); el tamaño máximo de cada decodificador solo se sabe
 * en Android 5+ ({@link Modern#videoMax}).
 */
object VideoLog {
    private val LINES = LinkedList<String>()
    private const val KEEP = 60

    /** Lo que se sabe de un archivo de video (lo arma {@link #probe} en otro hilo). */
    class Info {
        @JvmField var mime = ""
        @JvmField var codec = ""
        @JvmField var profile = ""
        @JvmField var w = 0
        @JvmField var h = 0
        @JvmField var hdr = false
        @JvmField var video = false

        /** null = no se sabe; false = la pantalla dice que no lo puede decodificar. */
        @JvmField var ok: Boolean? = null
        @JvmField var why = ""

        /** Lo máximo que declara la pantalla para ese códec, p. ej. «H.264 hasta 4.1» (para el aviso). */
        @JvmField var limit = ""

        /** Pista de audio («mp4a-latm», «sin audio») y cuadros por segundo, para el diagnóstico. */
        @JvmField var audio = ""
        @JvmField var fps = ""

        /** La pista de video solo se vio abriendo el archivo (no por la ruta). */
        @JvmField var fd = false

        /** «1080×1920 · H.264 High 4.0», para los avisos. */
        fun shortText(): String {
            val b = StringBuilder()
            if (w > 0 && h > 0) b.append(w).append('×').append(h)
            if (codec.isNotEmpty()) {
                if (b.length > 0) b.append(" · ")
                b.append(codec)
            }
            if (profile.isNotEmpty()) b.append(' ').append(profile)
            return b.toString()
        }

        /** Para el diagnóstico: lo de {@link #shortText} y además fps, audio y si se leyó por el archivo abierto. */
        fun longText(): String {
            val b = StringBuilder(shortText())
            if (fps.isNotEmpty()) b.append(" · ").append(fps).append(" fps")
            if (audio.isNotEmpty()) b.append(" · audio ").append(audio)
            if (fd) b.append(" · fd")
            return b.toString()
        }
    }

    @Synchronized
    @JvmStatic
    fun log(s: String) {
        val line = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date()) + "  " + s
        LINES.add(line)
        while (LINES.size > KEEP) LINES.removeFirst()
        Log.i("StradaVideo", s)
        try {
            IO.execute(Runnable { save(line) })
        } catch (ignored: Throwable) {
        }
    }

    /** El archivo se escribe en otro hilo (en las radios la memoria es lenta). */
    private val IO: ExecutorService = Executors.newSingleThreadExecutor()

    /** Lo último, para la ventana del diagnóstico. */
    @Synchronized
    @JvmStatic
    fun text(): String {
        val b = StringBuilder()
        for (l in LINES) b.append(l).append('\n')
        return b.toString()
    }

    /** Agrega al archivo de StradaDiag (si pasa de 256 KB, empieza de nuevo y guarda el anterior como video-1.txt). */
    private var wroteDecoders = false

    private fun save(line: String) {
        try {
            val dir = File(if (Canal.PLAY) Store.root() else Environment.getExternalStorageDirectory(), "StradaDiag")
            if (!dir.isDirectory && !dir.mkdirs()) return
            val f = File(dir, "video.txt")
            var head = !f.exists()
            if (f.length() > 256L * 1024) {
                val old = File(dir, "video-1.txt")
                old.delete()
                f.renameTo(old)
                head = true
            }
            val o = FileOutputStream(f, true)
            try {
                if (head) o.write((device() + "\n" + (if (decs != null) decoders() else "") + "\n").toByteArray(Charsets.UTF_8))
                else if (!wroteDecoders && decs != null) o.write((decoders() + "\n").toByteArray(Charsets.UTF_8))
                wroteDecoders = wroteDecoders || decs != null
                o.write((SimpleDateFormat("yyyy-MM-dd ", Locale.US).format(Date()) + line + "\n").toByteArray(Charsets.UTF_8))
            } finally {
                o.close()
            }
        } catch (ignored: Throwable) {
        }
    }

    @JvmStatic
    fun device(): String {
        return Build.MANUFACTURER + " " + Build.MODEL + " (" + Build.HARDWARE + ") · Android " + Build.VERSION.RELEASE +
                " (API " + Build.VERSION.SDK_INT + ")"
    }

    /** Un decodificador de video y lo que declara (se lee una sola vez: en Android 4.x leerlo abre el decodificador). */
    private class Dec {
        var name: String = ""
        var mime: String = ""
        var pl: Array<IntArray> = emptyArray()   // {perfil, nivel}
        var caps: Any? = null                    // CodecCapabilities (Android 5+: tamaño máximo)
    }

    @Volatile
    private var decs: List<Dec>? = null

    /**
     * Lee los decodificadores de video. En Android 4.x, preguntar lo que soporta un decodificador lo abre por un momento:
     * con un video sonando, en radios con un solo decodificador eso podría trabarlo. Por eso se lee una vez, antes del
     * primer video (VideoCard.load) y nunca con el reproductor abierto en Android 4.x.
     */
    /** Candado propio (no el de la clase): leer los decodificadores tarda y no debe frenar a {@link #log}. */
    private val DEC = Any()

    @JvmStatic
    fun ensureDecoders(): Boolean {
        if (decs != null) return true
        synchronized(DEC) {
            return ensureDecodersLocked()
        }
    }

    private fun ensureDecodersLocked(): Boolean {
        if (decs != null) return true
        if (Build.VERSION.SDK_INT < 21 && VideoCard.playerBusy) return false
        VideoCard.extracting.incrementAndGet()
        try {
            return readDecoders()
        } finally {
            VideoCard.extracting.decrementAndGet()
        }
    }

    private fun readDecoders(): Boolean {
        val out = ArrayList<Dec>()
        try {
            val n = MediaCodecList.getCodecCount()
            for (i in 0 until n) {
                val ci = MediaCodecList.getCodecInfoAt(i)
                if (ci.isEncoder) continue
                for (type in ci.supportedTypes) {
                    if (!type.lowercase(Locale.US).startsWith("video/")) continue
                    val d = Dec()
                    d.name = ci.name
                    d.mime = type
                    d.pl = emptyArray()
                    try {
                        val cc = ci.getCapabilitiesForType(type)
                        d.caps = cc
                        val pls = cc.profileLevels
                        if (pls != null) {
                            d.pl = Array(pls.size) { k -> intArrayOf(pls[k].profile, pls[k].level) }
                        }
                    } catch (ignored: Throwable) {
                    }
                    out.add(d)
                }
            }
        } catch (ignored: Throwable) {
        }
        decs = out
        return true
    }

    /** Los decodificadores de video de la pantalla, con lo que declaran (H.264: nivel máximo por perfil). */
    @JvmStatic
    fun decoders(): String {
        if (!ensureDecoders()) return "(" + I18n.t("se leen con el video detenido") + ")\n"
        val all = decs ?: emptyList()
        val b = StringBuilder()
        for (d in all) {
            b.append(d.name).append(": ").append(codecName(d.mime))
            if ("video/avc".equals(d.mime, ignoreCase = true)) b.append(' ').append(avcLevels(d.pl))
            if (Build.VERSION.SDK_INT >= 21 && d.caps != null) {
                try {
                    b.append(' ').append(Modern.videoMax(d.caps as MediaCodecInfo.CodecCapabilities))
                } catch (ignored: Throwable) {
                }
            }
            b.append('\n')
        }
        if (all.isEmpty()) b.append("?\n")
        return b.toString()
    }

    /** «(Baseline 5.1, Main 4.1, High 4.1)»: el nivel más alto que declara para cada perfil. */
    private fun avcLevels(pls: Array<IntArray>): String {
        val profs = intArrayOf(1, 2, 8, 16)
        val names = arrayOf("Baseline", "Main", "High", "High10")
        val b = StringBuilder("(")
        for (k in profs.indices) {
            var max = 0
            for (pl in pls) if (pl[0] == profs[k]) max = Math.max(max, pl[1])
            if (max == 0) continue
            if (b.length > 1) b.append(", ")
            b.append(names[k]).append(' ').append(levelName(max))
        }
        return b.append(')').toString()
    }

    /** Nivel de MediaCodecInfo (bit) → «4.1». */
    private fun levelName(bit: Int): String {
        val bits = intArrayOf(1, 2, 4, 8, 0x10, 0x20, 0x40, 0x80, 0x100, 0x200, 0x400, 0x800, 0x1000, 0x2000, 0x4000, 0x8000, 0x10000)
        val n = arrayOf("1", "1b", "1.1", "1.2", "1.3", "2", "2.1", "2.2", "3", "3.1", "3.2", "4", "4.1", "4.2", "5", "5.1", "5.2")
        for (i in bits.indices.reversed()) if (bit >= bits[i]) return n[i]
        return "?"
    }

    /** level_idc del SPS (31 = 3.1) → bit de MediaCodecInfo. */
    private fun levelBit(idc: Int): Int {
        val idcs = intArrayOf(10, 11, 12, 13, 20, 21, 22, 30, 31, 32, 40, 41, 42, 50, 51, 52)
        val bits = intArrayOf(1, 4, 8, 0x10, 0x20, 0x40, 0x80, 0x100, 0x200, 0x400, 0x800, 0x1000, 0x2000, 0x4000, 0x8000, 0x10000)
        for (i in idcs.indices.reversed()) if (idc >= idcs[i]) return bits[i]
        return 1
    }

    @JvmStatic
    fun codecName(mime: String): String {
        val m = mime.lowercase(Locale.US)
        if (m == "video/avc") return "H.264"
        if (m == "video/hevc") return "H.265"
        if (m.contains("dolby-vision")) return "Dolby Vision"
        if (m == "video/mp4v-es") return "MPEG-4"
        if (m == "video/3gpp") return "H.263"
        if (m.contains("vp8")) return "VP8"
        if (m.contains("vp9")) return "VP9"
        if (m.contains("av01")) return "AV1"
        if (m.contains("mpeg2")) return "MPEG-2"
        return mime
    }

    /**
     * Lee el archivo (sin decodificar nada): códec, tamaño, perfil/nivel de H.264 (del SPS en «csd-0»), si es HDR y si
     * algún decodificador de la pantalla dice que puede con él. Tarda unos milisegundos; va en otro hilo.
     */
    @JvmStatic
    fun probe(f: File): Info {
        val inf = probeWith(f, false)
        // 2.35 r6: en el Picanto el lector de Android no veía la pista de video de un .mov por la ruta; por el archivo
        // abierto (FileDescriptor) a veces sí
        if (!inf.video) {
            val b = probeWith(f, true)
            if (b.video) {
                b.fd = true
                return b
            }
        }
        return inf
    }

    private fun probeWith(f: File, fdIn: Boolean): Info {
        var fd = fdIn
        if (Canal.PLAY && f is DocFile) fd = true   // carpeta elegida con el selector de Android: sin ruta de verdad
        val inf = Info()
        val ex = MediaExtractor()
        var ins: FileInputStream? = null
        try {
            if (fd) {
                val fs = if (Canal.PLAY) Store.`in`(f) else FileInputStream(f)
                ins = fs
                ex.setDataSource(fs.fd)
            } else ex.setDataSource(f.absolutePath)
            var videoTrack = -1
            for (i in 0 until ex.trackCount) {
                val fm = ex.getTrackFormat(i)
                val mime = fm.getString(MediaFormat.KEY_MIME)
                if (mime != null && mime.startsWith("audio/") && inf.audio.isEmpty()) inf.audio = mime.substring(6)
                if (mime != null && mime.startsWith("video/") && videoTrack < 0) videoTrack = i
            }
            if (inf.audio.isEmpty()) inf.audio = "-"
            if (videoTrack >= 0) {
                val fm = ex.getTrackFormat(videoTrack)
                val mime = fm.getString(MediaFormat.KEY_MIME) ?: ""
                inf.video = true
                inf.mime = mime
                inf.codec = codecName(mime)
                try {
                    inf.w = fm.getInteger(MediaFormat.KEY_WIDTH)
                    inf.h = fm.getInteger(MediaFormat.KEY_HEIGHT)
                } catch (ignored: Throwable) {
                }
                try {
                    if (fm.containsKey("frame-rate")) inf.fps = fm.getInteger("frame-rate").toString()
                } catch (ignored: Throwable) {
                }
                if (mime.contains("dolby-vision")) inf.hdr = true
                try {
                    if (fm.containsKey("color-transfer")) {
                        val t = fm.getInteger("color-transfer")
                        if (t == 6 || t == 7) inf.hdr = true
                    }
                } catch (ignored: Throwable) {
                }
                var prof = -1
                var lvl = -1
                if ("video/avc".equals(mime, ignoreCase = true)) {
                    try {
                        val sps = fm.getByteBuffer("csd-0")
                        if (sps != null) {
                            val b = ByteArray(Math.min(sps.remaining(), 64))
                            sps.duplicate().get(b)
                            var k = 0
                            while (k + 3 < b.size) {
                                if ((b[k].toInt() and 0x1F) == 7 && (k == 0 || b[k - 1].toInt() == 1)) {
                                    prof = b[k + 1].toInt() and 0xFF
                                    lvl = b[k + 3].toInt() and 0xFF
                                    break
                                }
                                k++
                            }
                        }
                    } catch (ignored: Throwable) {
                    }
                    if (prof > 0) inf.profile = avcProfile(prof) + " " + (lvl / 10) + "." + (lvl % 10)
                }
                check(inf, prof, lvl)
            }
        } catch (e: Throwable) {
            inf.why = "MediaExtractor: " + e.javaClass.simpleName
        } finally {
            try {
                ex.release()
            } catch (ignored: Throwable) {
            }
            try {
                if (ins != null) ins.close()
            } catch (ignored: Throwable) {
            }
        }
        return inf
    }

    private fun avcProfile(idc: Int): String = when (idc) {
        66 -> "Baseline"
        77 -> "Main"
        88 -> "Extended"
        100 -> "High"
        110 -> "High10"
        122 -> "High422"
        244 -> "High444"
        else -> "perfil " + idc
    }

    /** ¿Algún decodificador declara que puede con este video? (las radios a veces declaran de menos: es una pista) */
    private fun check(inf: Info, profIdc: Int, lvlIdc: Int) {
        val all = decs ?: return     // se leen antes del primer video (VideoCard.load), nunca mientras abre uno
        val want = if (profIdc == 66) 1 else if (profIdc == 77) 2 else if (profIdc == 100) 8 else if (profIdc == 110) 16 else 0
        // 2.35 r6: los decodificadores que no declaran niveles (en el Picanto, OMX.mtkwfd…avc: el de duplicar la
        // pantalla por Wi-Fi) no cuentan si otro del mismo códec sí declara; si no, el aviso diría «OK» de más
        var anyDeclared = false
        for (d in all) if (d.mime.equals(inf.mime, ignoreCase = true) && d.pl.isNotEmpty()) anyDeclared = true
        var any = false
        var fits = false
        var maxLevel = 0
        for (d in all) {
            if (!d.mime.equals(inf.mime, ignoreCase = true)) continue
            if (anyDeclared && d.pl.isEmpty()) continue
            any = true
            var ok = true
            if (want > 0 && lvlIdc > 0 && d.pl.isNotEmpty()) {
                ok = false
                val lb = levelBit(lvlIdc)
                for (pl in d.pl) {
                    if (pl[0] >= want) maxLevel = Math.max(maxLevel, pl[1])
                    if (pl[0] >= want && pl[1] >= lb) ok = true   // un perfil mayor cubre los menores
                }
            }
            if (ok && Build.VERSION.SDK_INT >= 21 && d.caps != null) {
                try {
                    ok = Modern.videoSizeOk(d.caps as MediaCodecInfo.CodecCapabilities, inf.w, inf.h)
                } catch (ignored: Throwable) {
                }
            }
            if (ok) fits = true
        }
        inf.ok = fits
        if (maxLevel > 0) inf.limit = inf.codec + " " + levelName(maxLevel)
        if (!any) inf.why = I18n.t("la pantalla no tiene decodificador") + " " + inf.codec
        else if (!fits) inf.why = I18n.t("pide más de lo que decodifica la pantalla") + (if (inf.limit.isNotEmpty()) " (" + inf.limit + ")" else "")
    }

    /** Lo ya leído de cada archivo (ruta|tamaño|fecha), para el selector y para no volver a leerlo. */
    private val CACHE = HashMap<String, Info>()

    private fun key(f: File): String = f.absolutePath + "|" + f.length() + "|" + f.lastModified()

    /** El veredicto ya leído (null si todavía no se leyó o si no hay decodificadores leídos). */
    @JvmStatic
    fun cached(f: File): Info? {
        synchronized(CACHE) {
            return CACHE[key(f)]
        }
    }

    /** {@link #probe} con caché (el veredicto solo se guarda si ya se leyeron los decodificadores). */
    @JvmStatic
    fun probeCached(f: File): Info {
        val k = key(f)
        synchronized(CACHE) {
            val i = CACHE[k]
            if (i != null) return i
        }
        val i = probe(f)
        if (decs != null) synchronized(CACHE) { CACHE[k] = i }
        return i
    }
}
