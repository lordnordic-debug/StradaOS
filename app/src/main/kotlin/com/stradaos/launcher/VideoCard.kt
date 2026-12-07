package com.stradaos.launcher

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SurfaceTexture
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Video en lugar del mapa (Ajustes → Mapa y clima → «Tarjeta del centro: Video», opción nueva; de fábrica sigue el mapa):
 * reproduce los videos de la memoria y de las USB con el reproductor de Android (MP4/H.264 y la mayoría de los MKV, según
 * lo que decodifique la radio), pasa al siguiente al terminar y salta los que no puede leer. «Pantalla completa» abre el
 * mismo video en VLC (u otra app de video) desde donde iba.
 *
 * Se dibuja en un TextureView (no en un VideoView, que va en una capa aparte y no admite transparencia): el video se ajusta
 * a la tarjeta sin deformarse y sus bordes se desvanecen hacia el fondo del tema ({@link Feather}), sin cortes rectos.
 *
 * En movimiento (más de 5 km/h por el GPS o el escáner) la imagen se tapa y el audio sigue. La tapa es oscura y deja
 * ver el video muy difuminado detrás (Android 12+: difuminado en vivo; Android 4–11: copias chiquitas unas 8 veces por
 * segundo con fundido). Según «video_moving»:
 *   «ask» (de fábrica): pregunta «¿Quieres seguir viendo el video?» con Sí / No. «Sí» abre un aviso de cuidado al
 *   manejar (Main, {@link Host#confirmMoving}) y solo si el conductor lo confirma se ve el video, hasta la próxima
 *   detención. «No» deja la tapa (tocarla vuelve a preguntar). Así la decisión es del conductor, avisado.
 *   «cover»: tapa siempre, sin pregunta.
 * («warn», de la Prueba anterior, cuenta como «ask».) Sin datos de velocidad (sin GPS ni escáner) cuenta como en
 * movimiento. La pregunta vuelve a salir cada vez que el carro arranca después de estar detenido 5 s. Abrir el video
 * en VLC (mantener ⛶) solo funciona detenido.
 *
 * 2.35 (carrusel del centro): la tarjeta empieza inactiva y no busca videos hasta que se muestra por primera vez
 * ({@link #setActive}). Al pasar al mapa se guarda el segundo y se suelta el reproductor.
 */
class VideoCard(
    c: Context,
    private val s: Float,
    private val prefs: SharedPreferences,
    private val speed: Speed?,
    private val host: Host?
) : FrameLayout(c) {

    /** La velocidad de ahora en km/h (GPS o escáner); NaN si no se sabe. */
    interface Speed {
        fun kmh(): Float
    }

    /** Quien muestra la tarjeta: la agranda dentro de StradaOS (0 en su lugar, 1 «Solo video», 2 pantalla completa). */
    interface Host {
        fun videoMode(v: VideoCard, mode: Int)

        /** Lista para elegir un video ({@link #files()}, {@link #playAt}). */
        fun pickVideo(v: VideoCard)

        /** «Sí, seguir viendo» en movimiento: aviso de cuidado; si lo confirma, {@link #acceptMoving()}. */
        fun confirmMoving(v: VideoCard)
    }

    companion object {
        @JvmField
        val EXT = arrayOf(".mp4", ".m4v", ".mkv", ".webm", ".3gp", ".mov", ".avi", ".ts")
        private const val MOVING_KMH = 5f

        /** Detenido este tiempo, el próximo arranque vuelve a mostrar el aviso. */
        private const val STOP_RESET_MS = 5000L

        /**
         * 2.35 r5: en muchas radios hay un solo decodificador de video. Si el selector está sacando una miniatura cuando se
         * abre un video, el reproductor no consigue el decodificador y el video «no se puede reproducir» (o suena sin
         * imagen). Por eso: el reproductor espera a que terminen las miniaturas en curso ({@link #extracting}) y las
         * miniaturas no empiezan mientras un video está abriendo ({@link #openingUntil}).
         */
        @JvmField
        val extracting = AtomicInteger()

        @JvmField
        @Volatile
        var openingUntil = 0L

        /** Hay un reproductor abierto (las miniaturas que fallen ahora se reintentan después). */
        @JvmField
        @Volatile
        var playerBusy = false

        /** Android 12+: el video mismo se difumina en vivo (RenderEffect), sin copias. */
        private val LIVE_BLUR = Build.VERSION.SDK_INT >= 31

        /** Videos de una carpeta (o de toda la memoria y las USB si «dir» está vacía), ordenados por carpeta y nombre. */
        @JvmStatic
        fun find(dir: String?): List<File> {
            val roots = java.util.LinkedHashSet<String>()
            if (dir != null && dir.length > 0) roots.add(dir)
            else if (Canal.PLAY && Store.saf()) {
                // versión Play en Android 11+: las carpetas elegidas con el selector de Android
                for (t in Store.trees()) roots.add(t.path)
            } else {
                roots.add(android.os.Environment.getExternalStorageDirectory().absolutePath)
                val sec = System.getenv("SECONDARY_STORAGE")
                if (sec != null) for (r in sec.split(":")) if (r.length > 0) roots.add(r)
                roots.add("/storage")
                roots.add("/mnt")
            }
            val out = ArrayList<File>()
            val seen = java.util.HashSet<String>()
            val budget = intArrayOf(6000)
            for (r in roots) scan(if (Canal.PLAY) Store.file(r) else File(r), 0, out, seen, budget)
            out.sortWith(Comparator { a, b -> a.absolutePath.compareTo(b.absolutePath, ignoreCase = true) })
            return out
        }

        @JvmStatic
        fun scan(d: File, depth: Int, out: MutableList<File>, seen: MutableSet<String>, budget: IntArray) {
            if (depth > 5 || budget[0]-- <= 0 || out.size >= 1000) return
            val canon: String
            try {
                canon = d.canonicalPath
            } catch (e: Throwable) {
                return
            }
            if (!seen.add(canon)) return
            val fs: Array<File>?
            try {
                fs = d.listFiles()
            } catch (e: Throwable) {
                return
            }
            if (fs == null) return
            for (f in fs) {
                val n = f.name
                if (n.startsWith(".")) continue
                if (f.isDirectory) {
                    if (n == "Android" || n == "obb" || n == "asec" || n == "secure" || n == "runtime") continue
                    scan(f, depth + 1, out, seen, budget)
                } else if (isVideo(n) && f.length() > 100L * 1024) {
                    val c: String
                    try {
                        c = f.canonicalPath
                    } catch (e: Throwable) {
                        continue
                    }
                    if (seen.add(c)) out.add(f)
                }
            }
        }

        /** 2.35: los videos de una sola carpeta (sin subcarpetas), por nombre: la lista que se eligió en «Elegir video». */
        @JvmStatic
        fun folder(d: File): List<File> {
            val out = ArrayList<File>()
            var fs: Array<File>? = null
            try {
                fs = d.listFiles()
            } catch (e: Throwable) {
                fs = null
            }
            if (fs != null) for (f in fs) if (!f.name.startsWith(".") && f.isFile && isVideo(f.name) && f.length() > 100L * 1024) out.add(f)
            out.sortWith(Comparator { a, b -> a.name.compareTo(b.name, ignoreCase = true) })
            return out
        }

        @JvmStatic
        fun isVideo(name: String): Boolean {
            val n = name.lowercase(Locale.US)
            for (e in EXT) if (n.endsWith(e)) return true
            return false
        }

        /** Duración del reproductor ya listo (0 si no se sabe; las radios a veces dan cientos de horas). */
        private fun duration(m: MediaPlayer): Int {
            try {
                val d = m.duration
                return if (d > 0 && d < 24 * 3600 * 1000) d else 0
            } catch (t: Throwable) {
                return 0
            }
        }

        /** Casi negra (fundido de entrada o cuadro vacío). */
        private fun dark(b: Bitmap): Boolean {
            var sum = 0L
            var n = 0
            val w = b.width
            val hh = b.height
            for (y in 1..5) for (x in 1..5) {
                val c = b.getPixel(x * w / 6, y * hh / 6)
                sum += ((c shr 16) and 0xFF) + ((c shr 8) and 0xFF) + (c and 0xFF)
                n++
            }
            return sum / (n * 3) < 10
        }

        /** Marca de «no se pudo reproducir en esta pantalla» (en la caché de las miniaturas; la lee también el selector). */
        @JvmStatic
        fun badMark(c: Context, f: File): File = File(File(c.cacheDir, "vthumbs"), VideoPicker.Thumbs.key(f) + ".x")

        /** Difuminado de caja (horizontal y vertical) en el lugar; para bitmaps chiquitos. */
        @JvmStatic
        fun boxBlur(b: Bitmap, r: Int) {
            val w = b.width
            val hh = b.height
            var px = IntArray(w * hh)
            var out = IntArray(w * hh)
            b.getPixels(px, 0, w, 0, 0, w, hh)
            for (pass in 0..1) {
                val horiz = pass == 0
                val lines = if (horiz) hh else w
                val len = if (horiz) w else hh
                for (l in 0 until lines) {
                    for (i in 0 until len) {
                        var rs = 0
                        var gs = 0
                        var bs = 0
                        var n = 0
                        var k = Math.max(0, i - r)
                        val kEnd = Math.min(len - 1, i + r)
                        while (k <= kEnd) {
                            val c = px[if (horiz) l * w + k else k * w + l]
                            rs += (c shr 16) and 255
                            gs += (c shr 8) and 255
                            bs += c and 255
                            n++
                            k++
                        }
                        out[if (horiz) l * w + i else i * w + l] = 0xFF000000.toInt() or ((rs / n) shl 16) or ((gs / n) shl 8) or (bs / n)
                    }
                }
                val t = px
                px = out
                out = t
            }
            b.setPixels(px, 0, w, 0, 0, w, hh)
        }
    }

    private val h = Handler(Looper.getMainLooper())
    /** La transformación de {@link #fit} (se aplica también al TextureView nuevo). */
    private var texMatrix: Matrix? = null
    /** Cuadros que llegaron desde que se abrió el video de ahora (0 = todavía no se ve nada). */
    private var frames = 0
    /** El reproductor ya está listo: antes, en las radios MediaTek, getDuration/getCurrentPosition dan basura. */
    private var prepared = false
    /** Reintentos del video de ahora (se reinician al cambiar de video). */
    private var tries = 0
    /** Videos seguidos que no se pudieron abrir (si son todos los de la lista, se deja de saltar). */
    private var failStreak = 0
    /** Lo que se sabe del archivo de ahora (códec, tamaño), para los avisos y el diagnóstico. */
    private var info: VideoLog.Info? = null
    private var openAt = 0L
    /** Archivo esperando a que terminen las miniaturas para abrirse. */
    private var pending: File? = null
    private var waitSince = 0L

    private var mp: MediaPlayer? = null
    private var surface: Surface? = null
    private var current: File? = null
    private var vw = 0
    private var vh = 0
    private var blurMs = 125
    private var blurFront = false
    private var liveBlurOn = false
    private var liveBlurFailed = false
    private var declined = false
    private var list: List<File> = ArrayList()
    private var at = -1
    private var resumeMs = 0
    private var paused = false
    private var warnAccepted = false
    private var scanning = false
    private var active = false
    private var loaded = false
    private var stoppedSince = 0L
    private var lastInfo: String? = null
    /** Archivo cuyo formato se está leyendo (no se lee dos veces al reintentar). */
    private var probing: File? = null
    private var thumbTries = 0
    /** El selector está abierto en Android 4: el video soltó el decodificador para que se puedan hacer las miniaturas. */
    private var held = false
    /** El archivo abierto cuando el reproductor lee por descriptor (se cierra al soltarlo). */
    private var fdStream: FileInputStream? = null
    private var hdrOn: Boolean? = null

    // ───────────────────────── lo que se arma en el constructor ─────────────────────────

    private lateinit var tex: TextureView
    private lateinit var fullBtn: TextView
    /** Íconos de pausa/reproducir y de pantalla completa/cerrar (cambian según el estado). */
    private lateinit var playIco: CtlIcon
    private lateinit var fullIco: CtlIcon
    /** «Solo video»: el ícono de cuatro esquinas del «Solo mapa» de Aurora (hacia afuera agranda, hacia adentro vuelve). */
    private lateinit var bigIcon: Aurora.Corners
    /** 0 en su tarjeta, 1 «Solo video», 2 pantalla completa. */
    @JvmField
    var mode = 0

    /** El video, del tamaño que le toca para no deformarse, con los bordes desvanecidos. */
    private val videoBox: Feather
    /** La línea iluminada alrededor del video, como las tarjetas del tema Cobalto. */
    private val edge: GlowEdge
    private val title: TextView
    private val empty: TextView
    private val playBtn: TextView
    private val bar: LinearLayout
    /** 2.35: barra de línea de tiempo (posición / duración; arrastrar para adelantar o retroceder). */
    private val line: Timeline
    /** Capa del tamaño del video con el título y los controles. */
    private val ui: FrameLayout
    private val cover: FrameLayout
    private val coverText: TextView
    private val coverSub: TextView
    private val coverAsk: TextView
    private val coverBtns: LinearLayout
    /**
     * El video difuminado detrás de la tapa, del tamaño y en el lugar del video (Android 4–11). Son dos: cada cuadro
     * nuevo aparece sobre el anterior con un fundido, así no se ve a saltos aunque se copie pocas veces.
     */
    private val blurImg: ImageView
    private val blurImg2: ImageView

    // ───────────────────────── tareas repetidas ─────────────────────────

    /** Abre el video que esperaba a las miniaturas. */
    private val pendingOpen: Runnable = Runnable {
        val f = pending
        if (f != null && active && current === f && mp == null && surface != null) open(f)
    }

    /**
     * 2.35 r7: miniatura tomada del video que suena, si el selector no la tiene. En el Picanto (Android 4.2, un solo
     * decodificador) sacar un cuadro aparte no funciona con ningún video; así, los que se ven una vez ya quedan con
     * miniatura. Se toma a los 2,5 s (no el primer cuadro, que suele ser negro) y, si sale casi negra, se reintenta.
     */
    private val grabThumb: Runnable = object : Runnable {
        override fun run() {
            val f = current
            if (f == null || mp == null || !prepared || frames < 5 || vw <= 0 || vh <= 0 || !active) return
            if (File(File(context.cacheDir, "vthumbs"), VideoPicker.Thumbs.key(f) + ".jpg").exists()) return
            var b: Bitmap? = null
            try {
                var w = 192
                var hh = Math.max(1, Math.round(192f * vh / vw))
                if (hh > 340) {
                    hh = 340
                    w = Math.max(1, Math.round(340f * vw / vh))
                }
                b = tex.getBitmap(w, hh)
            } catch (ignored: Throwable) {
            }
            val bm = b ?: return
            if (dark(bm)) {
                bm.recycle()
                if (++thumbTries < 4) h.postDelayed(this, 3000L)
                return
            }
            VideoPicker.Thumbs.fromPlayer(context, f, bm, line.dur.toLong())
        }
    }

    /** Listo y sonando, pero sin ningún cuadro: el decodificador de video no arrancó (el audio sí). */
    private val pictureCheck: Runnable = Runnable {
        val m = mp
        if (m == null || !prepared || frames > 0 || paused || !active) return@Runnable
        val f = current ?: return@Runnable
        var playing: Boolean
        try {
            playing = m.isPlaying
        } catch (t: Throwable) {
            playing = false
        }
        if (!playing) return@Runnable
        val inf = info
        if (inf != null && !inf.video) return@Runnable      // solo audio (un .mp4 sin video): nada que mostrar
        // si la pantalla ya dijo que no puede con este video, no se reintenta (el audio sigue)
        if (tries < 2 && !knownBad()) {
            failedOrRetry(f, I18n.t("sin imagen"))
            return@Runnable
        }
        VideoLog.log(I18n.t("sin imagen") + " · " + f.name)
        val d = detail()
        showProblem(I18n.t("La pantalla no puede mostrar la imagen de este video") + (if (d.length > 0) "\n" + d else ""))
    }

    private val hideControls: Runnable = Runnable { if (!paused) controls(false) }

    /** Mientras se ven los controles, la línea de tiempo se pone al día dos veces por segundo. */
    private val timeTick: Runnable = object : Runnable {
        override fun run() {
            if (!active || bar.visibility != View.VISIBLE) return
            try {
                val m = mp
                if (m != null && prepared) {
                    line.set(m.currentPosition, duration(m))
                    line.visibility = if (line.dur > 0) View.VISIBLE else View.INVISIBLE
                }
            } catch (ignored: Throwable) {
            }
            h.postDelayed(this, 500L)
        }
    }

    /**
     * El video difuminado de la tapa (Android 4–11): una copia chiquita del cuadro de ahora (32 px de ancho), agrandada
     * al doble y pasada dos veces por un difuminado de caja; la ImageView la estira al tamaño del video. Unas 8 veces
     * por segundo, con un fundido entre una y otra para que se vea fluido. Si en la pantalla tarda mucho (radios
     * lentas), copia menos seguido (hasta 3 por segundo); si va sobrado, hasta 12.
     */
    private val blurTick: Runnable = object : Runnable {
        override fun run() {
            if (!active || cover.visibility != View.VISIBLE) return
            val t0 = SystemClock.uptimeMillis()
            try {
                if (vw > 0 && vh > 0 && mp != null && tex.isAvailable) {
                    val w0 = 32
                    val h0 = Math.max(4, Math.round(32f * vh / vw))
                    val small = tex.getBitmap(w0, h0)
                    if (small != null) {
                        val big = Bitmap.createScaledBitmap(small, w0 * 2, h0 * 2, true)
                        if (big !== small) small.recycle()
                        boxBlur(big, 3)
                        boxBlur(big, 3)
                        // fundido del cuadro anterior al nuevo, sin cambiar el orden (el oscurecido y el texto siguen
                        // encima): si se ve la de arriba, el nuevo va abajo y la de arriba se desvanece; si no, el nuevo va
                        // arriba y aparece
                        if (blurFront) {
                            blurImg.setImageBitmap(big)
                            blurImg2.animate().alpha(0f).setDuration(blurMs.toLong()).start()
                        } else {
                            blurImg2.setImageBitmap(big)
                            blurImg2.animate().cancel()
                            blurImg2.alpha = 0f
                            blurImg2.animate().alpha(1f).setDuration(blurMs.toLong()).start()
                        }
                        blurFront = !blurFront
                    }
                }
            } catch (ignored: Throwable) {
            }
            val took = SystemClock.uptimeMillis() - t0
            if (took > 30) blurMs = Math.min(330, blurMs + 40)
            else if (took < 12) blurMs = Math.max(85, blurMs - 10)
            h.postDelayed(this, blurMs.toLong())
        }
    }

    private val tick: Runnable = object : Runnable {
        override fun run() {
            if (!active) return
            val v = speed?.kmh() ?: Float.NaN
            val unknown = v.isNaN()
            val moving = unknown || v > MOVING_KMH
            val now = SystemClock.elapsedRealtime()
            if (!moving) {
                if (stoppedSince == 0L) stoppedSince = now
            } else stoppedSince = 0
            // detenido unos segundos: el próximo arranque vuelve a avisar (no solo la primera vez)
            if (stoppedSince != 0L && now - stoppedSince > STOP_RESET_MS) {
                warnAccepted = false
                declined = false
            }
            val ask = "cover" != prefs.getString("video_moving", "ask")
            if (moving && list.isNotEmpty()) {
                coverText.setText(I18n.t(if (unknown) "Solo se muestra con el carro detenido" else "Imagen en pausa mientras manejas · el audio sigue"))
                coverSub.setText(I18n.t("Sin GPS ni escáner no se sabe si el carro va andando"))
                coverSub.visibility = if (unknown) View.VISIBLE else View.GONE
                val showAsk = ask && !declined
                coverAsk.visibility = if (showAsk) View.VISIBLE else View.GONE
                coverBtns.visibility = if (showAsk) View.VISIBLE else View.GONE
                setCovered(!(ask && warnAccepted))
            } else {
                setCovered(false)
            }
            h.postDelayed(this, 1000L)
        }
    }

    init {
        // sin fondo: alrededor del video (y en sus bordes desvanecidos) se ve el fondo del tema
        tex = makeTexture()
        videoBox = Feather(c)
        videoBox.addView(tex, FrameLayout.LayoutParams(-1, -1))
        addView(videoBox, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        edge = GlowEdge(c, Theme.LIGHT, s)
        addView(edge, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))

        // Controles dentro del video (título arriba, botones abajo al centro), no en el borde de la tarjeta: cada tema
        // pone ahí sus propios botones (Faro: búsqueda, navegación y zoom) y los tapaban. Aparecen al tocar el video y
        // se esconden solos a los 4 s mientras reproduce; en pausa quedan a la vista.
        ui = FrameLayout(c)
        ui.setOnClickListener { controls(bar.visibility != View.VISIBLE) }
        title = text(13f, Color.WHITE, true)
        title.setShadowLayer(4 * s, 0f, 0f, Color.BLACK)
        title.setSingleLine(true)
        title.ellipsize = TextUtils.TruncateAt.END
        val tl = FrameLayout.LayoutParams(-1, -2, Gravity.TOP)
        tl.setMargins(Math.round(16 * s), Math.round(12 * s), Math.round(16 * s), 0)
        ui.addView(title, tl)
        bar = LinearLayout(c)
        bar.gravity = Gravity.CENTER
        // íconos dibujados en código: Android 4.1/4.2 no tienen ⏮ ⏭ ☰ ⛶ ▶ en su letra (salían cuadros vacíos)
        playBtn = button("")
        val prevTv = button("")
        val nextTv = button("")
        val bigTv = button("")
        val fbTv = button("")
        val pickTv = button("")
        playIco = CtlIcon(c, CtlIcon.PAUSE)
        fullIco = CtlIcon(c, CtlIcon.FULL)
        pickTv.setOnClickListener {
            val hs = host
            if (hs != null && list.isNotEmpty()) hs.pickVideo(this@VideoCard)
            controls(true)
        }
        title.setOnClickListener {
            val hs = host
            if (hs != null && list.isNotEmpty()) hs.pickVideo(this@VideoCard)
            controls(true)
        }
        val bigBox = FrameLayout(c)
        bigIcon = Aurora.Corners(c, Color.WHITE, 1.8f * s)
        val il = FrameLayout.LayoutParams(Math.round(22 * s), Math.round(22 * s), Gravity.CENTER)
        bigBox.addView(bigTv, FrameLayout.LayoutParams(-1, -1))
        bigBox.addView(bigIcon, il)
        prevTv.setOnClickListener {
            prev()
            controls(true)
        }
        playBtn.setOnClickListener {
            toggle()
            controls(true)
        }
        nextTv.setOnClickListener {
            next()
            controls(true)
        }
        fullBtn = fbTv
        // «Solo video»: ocupa el inicio entre la hora y el dock, en todos los temas (como el «Solo mapa» de Aurora)
        bigTv.setOnClickListener {
            val hs = host
            if (hs != null) hs.videoMode(this@VideoCard, if (mode == 1) 0 else 1)
            controls(true)
        }
        // toque: pantalla completa dentro de StradaOS (sigue desde el mismo segundo); mantener: abrir en VLC (solo detenido:
        // en VLC no hay tapa que valga)
        fbTv.setOnClickListener {
            val hs = host
            if (hs != null) hs.videoMode(this@VideoCard, if (mode == 2) 0 else 2) else if (stopped()) fullscreen()
            controls(true)
        }
        fbTv.setOnLongClickListener {
            if (stopped()) fullscreen()
            else {
                title.setText(I18n.t("Solo se muestra con el carro detenido"))
                controls(true)
            }
            true
        }
        val boxes = arrayOf<View>(
            iconBox(pickTv, CtlIcon(c, CtlIcon.LIST)),
            iconBox(prevTv, CtlIcon(c, CtlIcon.PREV)),
            iconBox(playBtn, playIco),
            iconBox(nextTv, CtlIcon(c, CtlIcon.NEXT)),
            bigBox,
            iconBox(fbTv, fullIco)
        )
        for (b in boxes) {
            val l = LinearLayout.LayoutParams(Math.round(46 * s), Math.round(40 * s))
            l.setMargins(Math.round(4 * s), 0, Math.round(4 * s), 0)
            bar.addView(b, l)
        }
        val bl = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        bl.bottomMargin = Math.round(14 * s)
        ui.addView(bar, bl)
        bar.visibility = View.INVISIBLE     // aparecen con el primer video (sin videos no hay controles vacíos)
        line = Timeline(c, s, object : Timeline.L {
            override fun seek(ms: Int) {
                try {
                    val m = mp
                    if (m != null && prepared) m.seekTo(ms) else resumeMs = ms
                } catch (ignored: Throwable) {
                }
                controls(true)
            }

            override fun touching() {
                h.removeCallbacks(hideControls)
            }
        })
        val ll = FrameLayout.LayoutParams(-1, Math.round(30 * s), Gravity.BOTTOM)
        ll.setMargins(Math.round(16 * s), 0, Math.round(16 * s), Math.round(60 * s))
        ui.addView(line, ll)
        line.visibility = View.INVISIBLE
        addView(ui, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))

        empty = text(15f, 0xFFB8BEC6.toInt(), false)
        empty.gravity = Gravity.CENTER
        empty.setPadding(Math.round(24 * s), 0, Math.round(24 * s), 0)
        addView(empty, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))

        // tapa para cuando el auto avanza (también con los bordes desvanecidos): oscura, con el video muy difuminado detrás
        cover = FrameLayout(c)
        cover.setBackgroundColor(0xFF0B0C0E.toInt())
        cover.setOnClickListener {
            if (declined) {           // dijo «No» y tocó: vuelve a preguntar
                declined = false
                refresh()
            }
        }
        blurImg = ImageView(c)
        blurImg.scaleType = ImageView.ScaleType.FIT_XY
        cover.addView(blurImg, FrameLayout.LayoutParams(0, 0, Gravity.CENTER))
        blurImg2 = ImageView(c)
        blurImg2.scaleType = ImageView.ScaleType.FIT_XY
        cover.addView(blurImg2, FrameLayout.LayoutParams(0, 0, Gravity.CENTER))
        val scrim = View(c)
        scrim.setBackgroundColor(0x8C000000.toInt())
        cover.addView(scrim, FrameLayout.LayoutParams(-1, -1))
        val cv = LinearLayout(c)
        cv.orientation = LinearLayout.VERTICAL
        cv.gravity = Gravity.CENTER
        coverText = text(17f, Color.WHITE, true)
        coverText.gravity = Gravity.CENTER
        coverText.setPadding(Math.round(20 * s), 0, Math.round(20 * s), 0)
        coverSub = text(13f, 0xFFB8BEC6.toInt(), false)
        coverSub.gravity = Gravity.CENTER
        coverSub.setPadding(Math.round(20 * s), Math.round(6 * s), Math.round(20 * s), 0)
        coverSub.visibility = View.GONE
        coverText.setShadowLayer(6 * s, 0f, 0f, Color.BLACK)
        coverAsk = text(15f, Color.WHITE, false)
        coverAsk.gravity = Gravity.CENTER
        coverAsk.setPadding(Math.round(20 * s), Math.round(16 * s), Math.round(20 * s), 0)
        coverAsk.setText(I18n.t("¿Quieres seguir viendo el video?"))
        coverBtns = LinearLayout(c)
        coverBtns.gravity = Gravity.CENTER
        val yes = button(I18n.t("Sí"))
        val no = button(I18n.t("No"))
        yes.setTextSize(0, 16 * s)
        no.setTextSize(0, 16 * s)
        yes.setOnClickListener {
            val hs = host
            if (hs != null) hs.confirmMoving(this@VideoCard) else acceptMoving()
        }
        no.setOnClickListener {
            declined = true
            refresh()
        }
        for (b in arrayOf(yes, no)) {
            val bp = LinearLayout.LayoutParams(Math.round(96 * s), Math.round(44 * s))
            bp.setMargins(Math.round(6 * s), 0, Math.round(6 * s), 0)
            coverBtns.addView(b, bp)
        }
        cv.addView(coverText, LinearLayout.LayoutParams(-2, -2))
        cv.addView(coverSub, LinearLayout.LayoutParams(-2, -2))
        cv.addView(coverAsk, LinearLayout.LayoutParams(-2, -2))
        val ol = LinearLayout.LayoutParams(-2, -2)
        ol.topMargin = Math.round(12 * s)
        cv.addView(coverBtns, ol)
        cover.addView(cv, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
        cover.visibility = View.GONE
        val coverBox = Feather(c)
        coverBox.addView(cover, FrameLayout.LayoutParams(-1, -1))
        addView(coverBox, FrameLayout.LayoutParams(-1, -1))

        empty.visibility = View.GONE
    }

    /** Un TextureView con su escucha: solo el que está puesto ({@link #tex}) abre y cierra el reproductor. */
    private fun makeTexture(): TextureView {
        val t = TextureView(context)
        t.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            private var mine: Surface? = null

            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, hh: Int) {
                if (t !== tex) return
                val m = Surface(st)
                mine = m
                surface = m
                val f = current
                if (f != null && active) open(f)
            }

            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, hh: Int) {}

            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                // la pantalla se fue al fondo o la tarjeta se quitó: se guarda dónde iba y se suelta el reproductor
                if (t === tex) {
                    if (mp != null) {
                        resumeMs = position()
                        closePlayer()
                    }
                    surface = null
                }
                mine?.let {
                    it.release()
                    mine = null
                }
                return true
            }

            override fun onSurfaceTextureUpdated(st: SurfaceTexture) {
                if (t !== tex) return
                if (frames++ == 0) firstFrame()
            }
        }
        texMatrix?.let { t.setTransform(it) }
        return t
    }

    /** Cambia el TextureView por uno nuevo (sin el último cuadro del video anterior y con una superficie limpia). */
    private fun newTexture() {
        closePlayer()
        val old = tex
        tex = makeTexture()
        surface = null
        hdrOn = null
        videoBox.addView(tex, 0, FrameLayout.LayoutParams(-1, -1))
        videoBox.removeView(old)     // su escucha suelta su superficie
    }

    /**
     * Página activa del carrusel (o la tarjeta sola): la primera vez busca los videos; al volver sigue desde donde iba.
     * Inactiva: guarda el segundo, suelta el reproductor y deja de revisar la velocidad.
     */
    fun setActive(on: Boolean) {
        if (on == active) return
        active = on
        h.removeCallbacks(tick)
        if (on) {
            if (!loaded) {
                loaded = true
                load()
            } else {
                val f = current
                if (f != null && surface != null) open(f)
            }
            h.post(tick)
        } else {
            if (at >= 0) {
                resumeMs = position()
                prefs.edit().putInt("video_pos", resumeMs).apply()
            }
            closePlayer()
            h.removeCallbacks(hideControls)
            h.removeCallbacks(timeTick)
        }
    }

    fun isActive(): Boolean = active

    private fun text(sp: Float, color: Int, bold: Boolean): TextView {
        val t = TextView(context)
        t.setTextSize(0, sp * s)
        t.setTextColor(color)
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
        return t
    }

    /** El botón con su ícono encima, centrado (el ícono no toma los toques: van al botón). */
    private fun iconBox(b: TextView, icon: View): View {
        val box = FrameLayout(context)
        box.addView(b, FrameLayout.LayoutParams(-1, -1))
        box.addView(icon, FrameLayout.LayoutParams(Math.round(22 * s), Math.round(22 * s), Gravity.CENTER))
        return box
    }

    /** Íconos de los controles del video, dibujados (iguales en Android 4.1 y en Android 15). */
    class CtlIcon(c: Context, private var kind: Int) : View(c) {
        companion object {
            const val PREV = 0
            const val NEXT = 1
            const val LIST = 2
            const val PLAY = 3
            const val PAUSE = 4
            const val FULL = 5
            const val CLOSE = 6
        }

        private val p = Paint(Paint.ANTI_ALIAS_FLAG)
        private val st = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()

        init {
            p.setColor(Color.WHITE)
            st.setColor(Color.WHITE)
            st.setStyle(Paint.Style.STROKE)
            st.setStrokeCap(Paint.Cap.ROUND)
            st.setStrokeJoin(Paint.Join.ROUND)
        }

        fun set(k: Int) {
            if (k != kind) {
                kind = k
                invalidate()
            }
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val hh = height.toFloat()
            val u = Math.min(w, hh) / 22f
            val cx = w / 2
            val cy = hh / 2
            st.setStrokeWidth(2.2f * u)
            path.reset()
            when (kind) {
                PREV, NEXT -> {
                    val d = if (kind == PREV) -1f else 1f
                    c.drawRect(cx + d * 6 * u - u, cy - 7 * u, cx + d * 6 * u + u, cy + 7 * u, p)
                    path.moveTo(cx + d * 4 * u, cy)
                    path.lineTo(cx - d * 7 * u, cy - 7 * u)
                    path.lineTo(cx - d * 7 * u, cy + 7 * u)
                    path.close()
                    c.drawPath(path, p)
                }

                LIST -> for (i in -1..1) c.drawLine(cx - 7 * u, cy + i * 6 * u, cx + 7 * u, cy + i * 6 * u, st)

                PLAY -> {
                    path.moveTo(cx - 5 * u, cy - 8 * u)
                    path.lineTo(cx + 8 * u, cy)
                    path.lineTo(cx - 5 * u, cy + 8 * u)
                    path.close()
                    c.drawPath(path, p)
                }

                PAUSE -> {
                    c.drawRect(cx - 6 * u, cy - 7 * u, cx - 2 * u, cy + 7 * u, p)
                    c.drawRect(cx + 2 * u, cy - 7 * u, cx + 6 * u, cy + 7 * u, p)
                }

                FULL -> {
                    val a = 8 * u
                    val b = 3.5f * u
                    var sx = -1
                    while (sx <= 1) {
                        var sy = -1
                        while (sy <= 1) {
                            path.moveTo(cx + sx * a, cy + sy * (a - b))
                            path.lineTo(cx + sx * a, cy + sy * a)
                            path.lineTo(cx + sx * (a - b), cy + sy * a)
                            sy += 2
                        }
                        sx += 2
                    }
                    c.drawPath(path, st)
                }

                CLOSE -> {
                    c.drawLine(cx - 6 * u, cy - 6 * u, cx + 6 * u, cy + 6 * u, st)
                    c.drawLine(cx + 6 * u, cy - 6 * u, cx - 6 * u, cy + 6 * u, st)
                }
            }
        }
    }

    private fun button(label: String): TextView {
        val b = text(18f, Color.WHITE, true)
        b.setText(label)
        b.gravity = Gravity.CENTER
        val g = GradientDrawable()
        g.setColor(0xB0202428.toInt())
        g.cornerRadius = 12 * s
        b.setBackgroundDrawable(g)
        return b
    }

    // ───────────────────────── lista de videos ─────────────────────────

    /** Busca los videos en otro hilo (en una USB grande tarda unos segundos) y arranca donde había quedado. */
    fun load() {
        if (scanning) return
        scanning = true
        empty.setText(I18n.t("Buscando videos en la memoria y las USB…"))
        empty.visibility = View.VISIBLE
        val dir = prefs.getString("video_dir", "") ?: ""
        val flat = prefs.getBoolean("video_flat", false)
        Thread(Runnable {
            // lo que decodifica la pantalla, una sola vez y antes del primer video (en Android 4.x leerlo abre los
            // decodificadores: con un video sonando podría trabarlo)
            try {
                VideoLog.ensureDecoders()
            } catch (ignored: Throwable) {
            }
            var f0 = if (flat) folder(if (Canal.PLAY) Store.file(dir) else File(dir)) else find(dir)
            // la carpeta elegida en «Elegir video» ya no está (USB quitada): se buscan todos
            if (flat && f0.isEmpty()) f0 = find("")
            val found = f0
            h.post(Runnable {
                scanning = false
                list = found
                if (list.isEmpty()) {
                    // versión Play en Android 11+: sin una carpeta elegida con el selector de Android no se ve ningún video
                    if (Canal.PLAY && Store.saf() && !Store.hasTrees())
                        empty.setText(I18n.t("Elige la carpeta de tus videos (en la memoria o en una USB) en Ajustes → Mapa y clima → Carpeta de videos."))
                    else empty.setText(I18n.t("No hay videos. Copia videos (MP4 o MKV) a la memoria o a una USB, o elige la carpeta en Ajustes → Mapa y clima."))
                    empty.visibility = View.VISIBLE
                    title.setText("")
                    h.removeCallbacks(hideControls)
                    bar.visibility = View.INVISIBLE
                    return@Runnable
                }
                empty.visibility = View.GONE
                // «Elegir video» abre al instante: su búsqueda se arma unos segundos después (sin estorbar al video)
                h.postDelayed(Runnable {
                    try {
                        VideoPicker.prewarm(context)
                    } catch (ignored: Throwable) {
                    }
                }, 4000L)
                val last = prefs.getString("video_last", "") ?: ""
                var i = 0
                for (k in list.indices) if (list[k].absolutePath == last) i = k
                resumeMs = if (last.length > 0 && list[i].absolutePath == last) prefs.getInt("video_pos", 0) else 0
                play(i)
            })
        }, "StradaVideos").start()
    }

    // ───────────────────────── reproducción ─────────────────────────

    private fun name(): String = if (at >= 0 && at < list.size) list[at].name else ""

    private fun play(i: Int) {
        if (list.isEmpty()) return
        at = (i + list.size) % list.size
        val f = list[at]
        title.setText((at + 1).toString() + "/" + list.size + " · " + f.name)
        controls(true)
        prefs.edit().putString("video_last", f.absolutePath).putInt("video_pos", 0).apply()
        tries = 0
        h.removeCallbacks(pictureCheck)
        empty.visibility = View.GONE
        // superficie nueva para cada video: sin el último cuadro del anterior y sin arrastrar un fallo
        if (frames > 0 || current != null) newTexture()
        open(f)
    }

    /** Abre el video en el TextureView; si todavía no hay superficie, se abre cuando aparezca. */
    private fun open(f: File) {
        if (current !== f) {
            info = null
            tries = 0
            probing = null
        }
        current = f
        closePlayer()
        h.removeCallbacks(pendingOpen)
        line.set(0, 0)
        if (surface == null || !active || held) return
        val now = SystemClock.uptimeMillis()
        // las miniaturas no empiezan mientras abre; si hay una en curso, se espera a que suelte el decodificador (hasta 3 s)
        openingUntil = now + 6000
        if (extracting.get() > 0) {
            if (pending !== f) {
                pending = f
                waitSince = now
            }
            if (now - waitSince < 3000) {
                h.postDelayed(pendingOpen, 120L)
                return
            }
            VideoLog.log(I18n.t("Miniatura en curso: se abre igual") + " · " + f.name)
        }
        pending = null
        if (info == null && probing !== f) {
            probing = f
            probe(f)
        }
        val m = MediaPlayer()
        mp = m
        playerBusy = true
        prepared = false
        frames = 0
        openAt = now
        VideoLog.log(I18n.t("Abrir") + " " + f.name + " · " + (f.length() / 1024) + " KB" + (if (tries > 0) " · " + I18n.t("reintento") + " " + tries else "") + (if (tries == 1) " · fd" else ""))
        // 2.35 r6: el primer reintento abre el archivo y le pasa el descriptor (FileDescriptor) en vez de la ruta: algunas
        // radios MediaTek leen distinto por la ruta (nombres con espacios, extensión) y por el archivo abierto
        // versión Play (carpeta elegida con el selector de Android): siempre por el descriptor, no tiene ruta de verdad
        val byFd = tries == 1 || (Canal.PLAY && f is DocFile)
        try {
            if (byFd) {
                val fs = if (Canal.PLAY) Store.`in`(f) else FileInputStream(f)
                fdStream = fs
                m.setDataSource(fs.fd)
            } else m.setDataSource(f.absolutePath)
            m.setSurface(surface)
            m.setOnPreparedListener {
                if (mp !== m) return@setOnPreparedListener
                prepared = true
                openingUntil = SystemClock.uptimeMillis() + 1500
                fit(m.videoWidth, m.videoHeight)
                val start = resumeMs
                if (resumeMs > 0) {
                    m.seekTo(resumeMs)
                    resumeMs = 0
                }
                if (!paused) m.start()
                val d = duration(m)
                line.set(start, d)
                if (bar.visibility == View.VISIBLE) line.visibility = if (line.dur > 0) View.VISIBLE else View.INVISIBLE
                VideoLog.log(I18n.t("Preparado") + " " + m.videoWidth + "×" + m.videoHeight + " · " + VideoPicker.time(d.toLong())
                        + " · " + (SystemClock.uptimeMillis() - openAt) + " ms")
                // si en unos segundos no llega ningún cuadro (suena sin imagen), se reintenta o se avisa
                h.removeCallbacks(pictureCheck)
                h.postDelayed(pictureCheck, 4000L)
            }
            m.setOnVideoSizeChangedListener { _, w, hh -> if (mp === m) fit(w, hh) }
            m.setOnCompletionListener { if (mp === m) next() }
            m.setOnInfoListener { _, what, extra ->
                // 3 = primer cuadro (se anota aparte); el mismo aviso seguido se anota una vez
                val k = what.toString() + "/" + extra
                if (mp === m && what != 3 && k != lastInfo) {
                    lastInfo = k
                    VideoLog.log("info $k")
                }
                false
            }
            m.setOnErrorListener { _, what, extra ->
                if (mp === m) failedOrRetry(f, "error $what/$extra")
                true
            }
            m.prepareAsync()
        } catch (t: Throwable) {
            failedOrRetry(f, t.javaClass.simpleName)
        }
    }

    /** Llegó el primer cuadro del video de ahora. */
    private fun firstFrame() {
        failStreak = 0
        h.removeCallbacks(pictureCheck)
        val f = current
        if (f != null) {
            val mark = badMark(f)
            Thread(Runnable {
                try {
                    if (mark.exists()) mark.delete()
                } catch (ignored: Throwable) {
                }
            }, "StradaVideoMark").start()
        }
        thumbTries = 0
        h.removeCallbacks(grabThumb)
        h.postDelayed(grabThumb, 2500L)
        if (empty.visibility == View.VISIBLE && list.isNotEmpty() && !scanning) empty.visibility = View.GONE
        VideoLog.log(I18n.t("Primer cuadro") + " · " + (SystemClock.uptimeMillis() - openAt) + " ms")
    }

    /** Aviso en el centro del video (no se esconde con los controles) y la forma de verlo igual. */
    private fun showProblem(msg: String) {
        empty.setText(msg + "\n\n" + (if (knownBad()) I18n.t("Conviértelo a H.264 de 720p o 1080p horizontal, a 30 cuadros por segundo") + "\n" else "") +
                I18n.t("Mantén presionado el botón de pantalla completa para abrirlo en VLC u otra app"))
        empty.visibility = View.VISIBLE
    }

    /**
     * Si un video no abre (o suena sin imagen), se reintenta hasta dos veces con una superficie nueva: al cambiar de
     * video el decodificador del anterior a veces todavía no está libre (videos 4K/8K), y en radios con un solo
     * decodificador puede estar ocupado un momento. Solo si vuelve a fallar se avisa y se pasa al siguiente.
     */
    private fun failedOrRetry(f: File, why: String) {
        val inf = info
        VideoLog.log("[!] " + why + " · " + f.name + (if (inf != null && inf.ok == false) " · " + inf.why else ""))
        val pos = if (prepared) position() else resumeMs
        closePlayer()
        if (tries < 2 && !knownBad()) {
            tries++
            h.postDelayed(Runnable {
                if (!active || current !== f || mp != null) return@Runnable
                resumeMs = pos
                newTexture()         // el TextureView nuevo abre el video cuando tenga su superficie
                current = f
            }, if (tries == 1) 700L else 1500L)
            return
        }
        failed()
    }

    /** Formato que la radio no decodifica: se avisa y se pasa al siguiente (VLC u otra app quizá sí lo lean). */
    private fun failed() {
        closePlayer()
        if (!active) return
        failStreak++
        val cur = current
        if (cur != null) {
            val mark = badMark(cur)
            Thread(Runnable {
                try {
                    mark.parentFile.mkdirs()
                    FileOutputStream(mark).close()
                } catch (ignored: Throwable) {
                }
            }, "StradaVideoMark").start()
        }
        val d = detail()
        title.setText(I18n.t("No se puede reproducir aquí") + ": " + name())
        showProblem(I18n.t("No se puede reproducir aquí") + ": " + name() + (if (d.length > 0) "\n" + d else ""))
        if (failStreak >= list.size) {
            // ninguno abre: no se sigue dando vueltas
            VideoLog.log(I18n.t("Ningún video de la lista se pudo abrir"))
            return
        }
        val f = current
        h.postDelayed(Runnable { if (current === f && mp == null && active) next() }, 3000L)
    }

    private fun closePlayer() {
        h.removeCallbacks(pictureCheck)
        h.removeCallbacks(grabThumb)
        prepared = false
        playerBusy = false
        val m = mp
        if (m != null) {
            try {
                m.release()
            } catch (ignored: Throwable) {
            }
            mp = null
        }
        val fs = fdStream
        if (fs != null) {
            try {
                fs.close()
            } catch (ignored: Throwable) {
            }
            fdStream = null
        }
    }

    /**
     * 2.35 r6: en Android 4 (radios con un solo decodificador, como el Picanto), mientras el selector está abierto el
     * video se detiene y suelta el decodificador: con el video sonando, las miniaturas no salían. Queda el último
     * cuadro a la vista y, si se cierra sin elegir, sigue desde donde iba. Las miniaturas quedan guardadas.
     */
    fun holdForPicker(on: Boolean) {
        if (on == held) return
        held = on
        if (on) {
            h.removeCallbacks(pendingOpen)
            if (mp != null) {
                resumeMs = position()
                closePlayer()
            }
        } else if (active && current != null && mp == null && surface != null) {
            val f = current
            if (f != null) open(f)
        }
    }

    /** La pantalla dice que no puede con este video (ya se leyó su formato). */
    private fun knownBad(): Boolean = info?.ok == false

    /** El formato y, si se sabe, por qué no se puede: «1080×1920 · H.264 High 4.2\npide más de… (H.264 4.1)». */
    private fun detail(): String {
        val inf = info ?: return ""
        var d = inf.shortText()
        if (knownBad() && inf.why.length > 0) d += (if (d.length > 0) "\n" else "") + inf.why
        return d
    }

    private fun position(): Int {
        try {
            val m = mp
            return if (m != null && prepared) m.currentPosition else resumeMs
        } catch (t: Throwable) {
            return 0
        }
    }

    /** Lee el formato del archivo en otro hilo (para los avisos, el diagnóstico y los videos HDR). */
    private fun probe(f: File) {
        if (Build.VERSION.SDK_INT >= 17) setHdr(false)
        Thread(Runnable {
            val inf = VideoLog.probeCached(f)
            VideoLog.log(f.name + " · " + (if (inf.video) inf.longText() else I18n.t("sin video")) +
                    (if (inf.ok == null) "" else if (inf.ok == true) " · OK" else " · [!] " + inf.why) + (if (inf.hdr) " · HDR" else ""))
            h.post(Runnable {
                if (f !== current) return@Runnable
                info = inf
                if (Build.VERSION.SDK_INT >= 17) setHdr(inf.hdr)
            })
        }, "StradaVideoInfo").start()
    }

    /**
     * Tamaño del video sin deformarlo. En su tarjeta y en pantalla completa entra completo y centrado; en «Solo video»
     * es panorámico: ocupa todo el ancho del área y, si no alcanza el alto, recorta un poco arriba y abajo (el
     * TextureView se escala con una matriz para no estirar la imagen; el difuminado disimula el recorte).
     */
    private fun fit(w: Int, hh: Int) {
        if (w <= 0 || hh <= 0) return
        vw = w
        vh = hh
        val cw = width
        val ch = height
        if (cw <= 0 || ch <= 0) return
        val bw: Int
        val bh: Int
        if (mode == 1) {
            bw = cw
            bh = Math.min(ch, Math.round(cw * hh / w.toFloat()))
        } else {
            val k = Math.min(cw / w.toFloat(), ch / hh.toFloat())
            bw = Math.round(w * k)
            bh = Math.round(hh * k)
        }
        // el TextureView estira el video a su tamaño: se corrige para que quede con su proporción, recortado al centro
        var sx = 1f
        var sy = 1f
        val natH = bw * hh / w.toFloat()
        if (natH > bh + 1) sy = natH / bh
        val m = Matrix()
        m.setScale(sx, sy, bw / 2f, bh / 2f)
        texMatrix = m
        tex.setTransform(m)
        val l = videoBox.layoutParams as FrameLayout.LayoutParams
        l.width = bw
        l.height = bh
        l.gravity = Gravity.CENTER
        videoBox.layoutParams = l
        val el = edge.layoutParams as FrameLayout.LayoutParams
        el.width = l.width
        el.height = l.height
        el.gravity = Gravity.CENTER
        edge.layoutParams = el
        // los controles nunca más angostos que sus 6 botones (con videos verticales se cortaban)
        val ul = ui.layoutParams as FrameLayout.LayoutParams
        ul.width = Math.min(cw, Math.max(l.width, Math.round(6 * 54 * s + 16 * s)))
        ul.height = l.height
        ul.gravity = Gravity.CENTER
        ui.layoutParams = ul
        for (bi in arrayOf<View>(blurImg, blurImg2)) {
            val gl = bi.layoutParams as FrameLayout.LayoutParams
            gl.width = l.width
            gl.height = l.height
            gl.gravity = Gravity.CENTER
            bi.layoutParams = gl
        }
    }

    /** Muestra u oculta el título y los botones; a la vista se esconden solos a los 4 s (salvo en pausa). */
    private fun controls(on: Boolean) {
        bar.visibility = if (on) View.VISIBLE else View.INVISIBLE
        title.visibility = if (on) View.VISIBLE else View.INVISIBLE
        line.visibility = if (on && line.dur > 0) View.VISIBLE else View.INVISIBLE
        h.removeCallbacks(hideControls)
        h.removeCallbacks(timeTick)
        if (on) {
            h.postDelayed(hideControls, 4000L)
            timeTick.run()
        }
    }

    override fun onSizeChanged(w: Int, hh: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, hh, ow, oh)
        if (vw > 0) post(Runnable { fit(vw, vh) })
    }

    /** Lo llama el host al cambiar de tamaño: el botón del modo activo pasa a ✕ (volver a la tarjeta). */
    fun setMode(m: Int) {
        mode = m
        bigIcon.inward = m == 1
        bigIcon.invalidate()
        fullIco.set(if (m == 2) CtlIcon.CLOSE else CtlIcon.FULL)
        if (vw > 0) post(Runnable { fit(vw, vh) })
    }

    fun files(): List<File> = list

    /** Ruta del video de ahora (o el último que sonó). */
    fun currentPath(): String = if (at >= 0 && at < list.size) list[at].absolutePath else prefs.getString("video_last", "") ?: ""

    /** 2.35: eligió un video en el selector: la lista pasa a ser su carpeta y arranca en ese video. */
    fun playList(l: List<File>?, i: Int) {
        if (l == null || l.isEmpty()) return
        list = ArrayList(l)
        loaded = true
        empty.visibility = View.GONE
        resumeMs = 0
        paused = false
        playIco.set(CtlIcon.PAUSE)
        failStreak = 0
        held = false
        val idx = Math.max(0, Math.min(i, list.size - 1))
        if (active) play(idx)
        else {
            at = idx
            val f = list[idx]
            current = f
            prefs.edit().putString("video_last", f.absolutePath).putInt("video_pos", 0).apply()
        }
    }

    fun index(): Int = at

    /** Reproduce el video i de la lista (elegido en la lista de Main). */
    fun playAt(i: Int) {
        if (list.isNotEmpty() && active) {
            resumeMs = 0
            paused = false
            failStreak = 0
            playIco.set(CtlIcon.PAUSE)
            play(i)
        }
    }

    /** Ganchos de prueba: controles a la vista y saltar a un momento (como soltar la línea de tiempo ahí). */
    fun showControls() {
        controls(true)
    }

    fun seekTest(ms: Int) {
        try {
            val m = mp
            if (m != null && prepared) m.seekTo(ms)
        } catch (ignored: Throwable) {
        }
        line.set(ms, line.dur)
        controls(true)
    }

    /** Revisa ya la velocidad y la tapa (sin duplicar la revisión de cada segundo). */
    private fun refresh() {
        h.removeCallbacks(tick)
        if (active) tick.run()
    }

    /** Confirmó el aviso de cuidado: el video se ve hasta que el carro se detenga. */
    fun acceptMoving() {
        warnAccepted = true
        declined = false
        setCovered(false)
    }

    fun next() {
        if (list.isNotEmpty() && active) {
            resumeMs = 0
            play(step(at, 1))
        }
    }

    fun prev() {
        if (list.isNotEmpty()) {
            resumeMs = 0
            play(step(at, -1))
        }
    }

    /**
     * 2.35 r7: el siguiente (o anterior) que no se marcó como «no se pudo reproducir en esta pantalla»: en el Picanto
     * cada video que no abre costaba 3–5 s de aviso en cada vuelta. Si todos están marcados, el de al lado. Desde
     * «Elegir video» se puede volver a probar cualquiera.
     */
    private fun step(from: Int, dir: Int): Int {
        val n = list.size
        for (k in 1 until n) {
            val i = ((from + dir * k) % n + n) % n
            if (!badMark(list[i]).exists()) return i
        }
        return from + dir
    }

    /** Marca de «no se pudo reproducir en esta pantalla» (en la caché de las miniaturas; la lee también el selector). */
    private fun badMark(f: File): File = VideoCard.badMark(context, f)

    fun toggle() {
        paused = !paused
        try {
            val m = mp
            if (m != null && prepared) {
                if (paused) m.pause() else m.start()
            }
        } catch (ignored: Throwable) {
        }
        playIco.set(if (paused) CtlIcon.PLAY else CtlIcon.PAUSE)
    }

    /** Abrir en VLC (o la app de video que elija el usuario), desde donde iba: mantener presionado ⛶. */
    private fun fullscreen() {
        if (at < 0 || at >= list.size) return
        val f = list[at]
        val pos = position()
        val m = mp
        try {
            if (m != null && prepared && m.isPlaying) m.pause()
        } catch (ignored: Throwable) {
        }
        paused = true
        playIco.set(CtlIcon.PLAY)
        val ext = f.name.substring(f.name.lastIndexOf('.'))
        val i = Intent(Intent.ACTION_VIEW)
        i.setDataAndType(ApkProvider.share(f, ext), "video/*")
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        i.putExtra("position", pos.toLong())           // VLC: empieza desde aquí
        i.putExtra("title", f.name)
        try {
            context.packageManager.getPackageInfo("org.videolan.vlc", 0)
            i.setPackage("org.videolan.vlc")
            context.startActivity(i)
        } catch (notVlc: Throwable) {
            try {
                context.startActivity(Intent.createChooser(i, I18n.t("Ver en pantalla completa")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (t: Throwable) {
                title.setText(I18n.t("No hay una app de video para la pantalla completa"))
            }
        }
    }

    /** La pantalla de inicio se va al fondo: se guarda dónde iba. */
    fun onPause() {
        if (at >= 0 && active) prefs.edit().putInt("video_pos", position()).apply()
        val m = mp
        try {
            if (m != null && prepared && m.isPlaying) m.pause()
        } catch (ignored: Throwable) {
        }
    }

    fun onResume() {
        try {
            val m = mp
            if (active && !paused && m != null && prepared) m.start()
        } catch (ignored: Throwable) {
        }
    }

    /** La tarjeta se reemplaza (cambio de tema o de ajustes): suelta el reproductor. */
    fun release() {
        h.removeCallbacks(tick)
        h.removeCallbacks(blurTick)
        h.removeCallbacks(hideControls)
        h.removeCallbacks(timeTick)
        h.removeCallbacks(pendingOpen)
        onPause()
        closePlayer()
        active = false
    }

    /**
     * Contenedor con los bordes desvanecidos: lo de adentro se dibuja en una capa y una máscara (opaca al centro,
     * transparente en el borde, con una curva suave) le recorta la transparencia. Así el video no termina en un corte recto.
     */
    class Feather(c: Context) : FrameLayout(c) {
        private var mask: Bitmap? = null
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)

        init {
            paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }

        override fun onSizeChanged(w: Int, hh: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, hh, ow, oh)
            mask = build(w, hh)
        }

        override fun dispatchDraw(c: Canvas) {
            val mk = mask
            if (mk == null) {
                super.dispatchDraw(c)
                return
            }
            //noinspection deprecation (la versión sin banderas es API 21; StradaOS corre desde 4.1)
            val sc = c.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null, Canvas.ALL_SAVE_FLAG)
            super.dispatchDraw(c)
            c.drawBitmap(mk, 0f, 0f, paint)
            c.restoreToCount(sc)
        }

        companion object {
            /** Opaca al centro y transparente en los bordes: el difuminado ocupa el 8 % del lado corto. */
            @JvmStatic
            fun build(w: Int, hh: Int): Bitmap? {
                if (w <= 0 || hh <= 0) return null
                val f = 0.08f * Math.min(w, hh)
                val b = Bitmap.createBitmap(w, hh, Bitmap.Config.ALPHA_8)
                val c = Canvas(b)
                // curva suave (no lineal) para que no se note dónde empieza el difuminado
                val col = intArrayOf(0x00000000, 0x30000000, 0x90000000.toInt(), 0xE0000000.toInt(), 0xFF000000.toInt(),
                        0xFF000000.toInt(), 0xE0000000.toInt(), 0x90000000.toInt(), 0x30000000, 0x00000000)
                val fx = f / w
                val fy = f / hh
                val p = Paint()
                p.shader = LinearGradient(0f, 0f, w.toFloat(), 0f, col, stops(fx), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w.toFloat(), hh.toFloat(), p)
                val q = Paint()
                q.xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
                q.shader = LinearGradient(0f, 0f, 0f, hh.toFloat(), col, stops(fy), Shader.TileMode.CLAMP)
                c.drawRect(0f, 0f, w.toFloat(), hh.toFloat(), q)
                return b
            }

            private fun stops(f: Float): FloatArray =
                    floatArrayOf(0f, f * 0.25f, f * 0.55f, f * 0.8f, f, 1 - f, 1 - f * 0.8f, 1 - f * 0.55f, 1 - f * 0.25f, 1f)
        }
    }

    /**
     * Borde iluminado como el de las tarjetas «Música» y «Mi vehículo» del tema Cobalto ({@link Cobalto.SkewCard}): una
     * línea fina que se apaga hacia el medio de cada lado y, en las esquinas de arriba a la izquierda y abajo a la
     * derecha, un brillo (núcleo casi blanco y halo azul). En el tema claro, solo la línea blanca.
     */
    class GlowEdge(c: Context, private val light: Boolean, s: Float) : View(c) {
        private val stroke: Float = Math.max(1f, 1.3f * s)
        private val rad: Float = 14 * s
        private val line = Paint(Paint.ANTI_ALIAS_FLAG)
        private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
        private val halo = Paint(Paint.ANTI_ALIAS_FLAG)
        private val path = Path()
        private var g1: Shader? = null
        private var g2: Shader? = null
        private var h1: Shader? = null
        private var h2: Shader? = null

        init {
            for (p in arrayOf(line, glow, halo)) {
                p.setStyle(Paint.Style.STROKE)
                p.setStrokeCap(Paint.Cap.ROUND)
            }
            line.setStrokeWidth(stroke)
            glow.setStrokeWidth(stroke * 2f)
            halo.setStrokeWidth(stroke * 8f)
        }

        override fun onSizeChanged(w: Int, hh: Int, ow: Int, oh: Int) {
            super.onSizeChanged(w, hh, ow, oh)
            val e = stroke * 4
            val l = e
            val t = e
            val r = w - e
            val b = hh - e
            path.reset()
            path.addRoundRect(RectF(l, t, r, b), rad, rad, Path.Direction.CW)
            // la línea: fuerte en las dos esquinas con brillo y apagada en las otras dos
            val ec = Cobalto.glassEdge(light)
            val clear = ec and 0x00FFFFFF
            line.shader = LinearGradient(l, t, r, b, intArrayOf(ec, clear, clear, ec), floatArrayOf(0f, 0.38f, 0.62f, 1f), Shader.TileMode.CLAMP)
            val gr = rad * 2.6f
            val x1 = l + rad * 0.3f
            val y1 = t + rad * 0.3f
            val x2 = r - rad * 0.3f
            val y2 = b - rad * 0.3f
            val hot = if (light) 0xCCFFFFFF.toInt() else 0xF2D6ECFF.toInt()
            val mid = if (light) 0x40FFFFFF else 0x807FB6FF.toInt()
            val soft = if (light) 0x30FFFFFF else 0x557FB6FF.toInt()
            g1 = RadialGradient(x1, y1, gr, intArrayOf(hot, mid, 0), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            g2 = RadialGradient(x2, y2, gr, intArrayOf(hot, mid, 0), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            h1 = RadialGradient(x1, y1, gr * 0.8f, intArrayOf(soft, 0), null, Shader.TileMode.CLAMP)
            h2 = RadialGradient(x2, y2, gr * 0.8f, intArrayOf(soft, 0), null, Shader.TileMode.CLAMP)
        }

        override fun onDraw(c: Canvas) {
            if (g1 == null) return
            c.drawPath(path, line)
            if (light) return     // en claro: solo la línea, como Cobalto
            halo.shader = h1
            c.drawPath(path, halo)
            halo.shader = h2
            c.drawPath(path, halo)
            glow.shader = g1
            c.drawPath(path, glow)
            glow.shader = g2
            c.drawPath(path, glow)
        }
    }

    /**
     * Línea de tiempo del video: a la izquierda lo que va, a la derecha lo que dura, y en medio la barra con su punto.
     * Tocar o arrastrar mueve el punto (muestra el tiempo al que va) y al soltar salta ahí. Mientras se arrastra, el
     * carrusel no se lleva el gesto ni se esconden los controles.
     */
    class Timeline(c: Context, private val s: Float, private val l: L) : View(c) {
        interface L {
            fun seek(ms: Int)
            fun touching()
        }

        @JvmField
        var pos = 0

        @JvmField
        var dur = 0
        private var drag = -1
        private var seekAt = 0L
        private val rect = RectF()
        private val track = Paint(Paint.ANTI_ALIAS_FLAG)
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val knob = Paint(Paint.ANTI_ALIAS_FLAG)
        private val txt = Paint(Paint.ANTI_ALIAS_FLAG)

        init {
            track.setColor(0x55FFFFFF)
            knob.setColor(Color.WHITE)
            knob.setShadowLayer(3 * s, 0f, 0f, 0x99000000.toInt())
            txt.setColor(Color.WHITE)
            txt.setTextSize(12 * s)
            txt.typeface = Typeface.DEFAULT_BOLD
            txt.setShadowLayer(3 * s, 0f, 0f, Color.BLACK)
            if (Build.VERSION.SDK_INT < 28) setLayerType(View.LAYER_TYPE_SOFTWARE, null)   // sombras en Android 4–8
        }

        /** Posición y duración del reproductor (mientras arrastra, o justo después de saltar, la posición no se pisa). */
        fun set(p: Int, d: Int) {
            dur = d
            if (drag < 0 && SystemClock.uptimeMillis() - seekAt > 900) pos = p
            invalidate()
        }

        private fun labelW(): Float = txt.measureText(if (dur >= 3600000) "0:00:00" else "00:00") + 10 * s

        override fun onDraw(c: Canvas) {
            if (dur <= 0) return
            val w = width.toFloat()
            val hh = height.toFloat()
            val lw = labelW()
            val cy = hh / 2f
            val x0 = lw
            val x1 = w - lw
            val th = 4 * s
            val p = if (drag >= 0) drag else Math.min(pos, dur)
            val x = x0 + (x1 - x0) * (p / dur.toFloat())
            fill.setColor(Theme.RED)
            val r = rect
            r.set(x0, cy - th / 2, x1, cy + th / 2)
            c.drawRoundRect(r, th, th, track)
            r.right = x
            c.drawRoundRect(r, th, th, fill)
            c.drawCircle(x, cy, (if (drag >= 0) 9 else 7) * s, knob)
            val ty = cy - (txt.descent() + txt.ascent()) / 2
            txt.setTextAlign(Paint.Align.LEFT)
            c.drawText(VideoPicker.time(p.toLong()), 0f, ty, txt)
            txt.setTextAlign(Paint.Align.RIGHT)
            c.drawText(VideoPicker.time(dur.toLong()), w, ty, txt)
        }

        private fun at(x: Float): Int {
            val lw = labelW()
            val x0 = lw
            val x1 = width - lw
            val f = (x - x0) / Math.max(1f, x1 - x0)
            return Math.round(Math.max(0f, Math.min(1f, f)) * dur)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (dur <= 0) return false
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    val pa = parent
                    if (pa != null) pa.requestDisallowInterceptTouchEvent(true)
                    drag = at(e.x)
                    l.touching()
                    invalidate()
                    return true
                }

                MotionEvent.ACTION_MOVE -> {
                    drag = at(e.x)
                    l.touching()
                    invalidate()
                    return true
                }

                MotionEvent.ACTION_UP -> {
                    val to = at(e.x)
                    drag = -1
                    pos = to
                    seekAt = SystemClock.uptimeMillis()
                    invalidate()
                    l.seek(to)
                    return true
                }

                MotionEvent.ACTION_CANCEL -> {
                    drag = -1
                    invalidate()
                    l.seek(pos)
                    return true
                }
            }
            return true
        }
    }

    // ───────────────────────── videos HDR ─────────────────────────

    private fun setHdr(on: Boolean) {
        if (Build.VERSION.SDK_INT < 17 || (hdrOn != null && hdrOn == on)) return
        hdrOn = on
        try {
            if (!on) {
                tex.setLayerPaint(null)
                return
            }
            val cm = ColorMatrix()
            cm.setSaturation(1.35f)
            val k = 1.15f
            val t = (-0.5f * k + 0.5f) * 255f
            cm.postConcat(ColorMatrix(floatArrayOf(k, 0f, 0f, 0f, t, 0f, k, 0f, 0f, t, 0f, 0f, k, 0f, t, 0f, 0f, 0f, 1f, 0f)))
            val p = Paint()
            p.colorFilter = ColorMatrixColorFilter(cm)
            tex.setLayerPaint(p)
        } catch (ignored: Throwable) {
        }
    }

    // ───────────────────────── en movimiento ─────────────────────────

    /** ¿Se sabe que el carro está detenido? (velocidad conocida y de 5 km/h o menos) */
    private fun stopped(): Boolean {
        val v = speed?.kmh() ?: Float.NaN
        return !v.isNaN() && v <= MOVING_KMH
    }

    /**
     * La tapa es opaca, pero sus bordes se desvanecen: mientras está puesta, el video queda casi transparente para que
     * no se asome por ahí. No se oculta del todo: el reproductor necesita que alguien siga tomando sus cuadros (si no,
     * en algunas radios se traba también el audio).
     *
     * Android 12+: en vez de copias, el video mismo se difumina en vivo (fluido) y la tapa queda transparente con el
     * oscurecido encima; el difuminado es tan fuerte que no se distingue nada.
     */
    private fun setCovered(on: Boolean) {
        val was = cover.visibility == View.VISIBLE
        cover.visibility = if (on) View.VISIBLE else View.GONE
        edge.visibility = if (on) View.INVISIBLE else View.VISIBLE
        h.removeCallbacks(blurTick)
        if (LIVE_BLUR && !liveBlurFailed) {
            if (on && !liveBlurOn) {
                try {
                    VideoBlur31.on(videoBox, 34 * s)
                    liveBlurOn = true
                } catch (t: Throwable) {
                    liveBlurFailed = true
                }
            } else if (!on && liveBlurOn) {
                try {
                    VideoBlur31.off(videoBox)
                } catch (ignored: Throwable) {
                }
                liveBlurOn = false
            }
            if (!liveBlurFailed) {
                cover.setBackgroundColor(if (on) Color.TRANSPARENT else 0xFF0B0C0E.toInt())
                videoBox.alpha = 1f
                return
            }
            // si el sistema no lo deja, se usa lo de Android 4–11 (sin mostrar el video)
            cover.setBackgroundColor(0xFF0B0C0E.toInt())
        }
        videoBox.alpha = if (on) 0.02f else 1f
        if (on) {
            if (!was) {
                blurImg.animate().cancel()
                blurImg2.animate().cancel()
                blurImg.alpha = 1f
                blurImg2.alpha = 0f
                blurFront = false
                blurTick.run()
            } else h.postDelayed(blurTick, blurMs.toLong())
        }
    }
}
