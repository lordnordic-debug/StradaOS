package com.stradaos.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.view.MotionEvent
import android.view.View
import java.util.HashMap
import java.util.Locale

/**
 * 2.38 (#80 de Audex-ia, saludo por voz #48): bienvenida al encender, unos 7 segundos.
 *
 * Fondo negro; el logo oficial (assets/logo.png, tal cual) queda fijo en el centro, encima del nombre y separado de él.
 * Por detrás de todo pasa una luz suave, de un lado a otro y despacio: el logo, las letras de «StradaOS» y el saludo
 * se iluminan solo donde la luz queda detrás de ellos. La segunda pasada termina en el centro, la luz se abre y todo
 * queda iluminado por completo; luego se desvanece hacia el launcher. Si suena la voz, el final la espera (hasta unos
 * segundos más) para que el nombre se diga entero.
 *
 * Se dibuja en código (sin video ni librerías) y solo con lo que el dibujo acelerado de Android 4.1 ya soporta: texto
 * y rectángulos con degradado y el mapa de bits del logo. Cada degradado tiene su propio objeto (en Android 4.x el
 * dibujo acelerado guarda una sola matriz por degradado y por cuadro). Tocar la pantalla o Atrás la salta.
 */
class Welcome(c: Context, greet: String?) : View(c) {
    companion object {
        const val DUR = 7600L

        // tiempos (ms)
        private const val FADE_IN = 700L
        private const val P1A = 400L
        private const val P1B = 3200L
        private const val P2B = 5200L
        private const val REV_A = 4900L
        private const val REV_B = 6100L
        private const val HOLD = 6900L
        private const val OUT = 700L
        private const val VOICE_MAX = 5000L

        private const val GR = 100f   // radio base de los degradados (se escalan con la matriz)

        /** Estado de la última voz (para Ajustes): null = bien o sin probar. */
        @JvmField
        @Volatile
        var voiceNote: String? = null

        private fun text(color: Int): Paint {
            val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
            p.color = color
            p.textAlign = Paint.Align.CENTER
            return p
        }

        private fun clamp(v: Float): Float = if (v < 0) 0f else if (v > 1) 1f else v

        private fun easeInOut(p: Float): Float = (0.5 - 0.5 * Math.cos(Math.PI * p.toDouble())).toFloat()

        private fun a(f: Float): Int = Math.max(0, Math.min(255, Math.round(255f * f)))
    }

    /** Cuando empieza a iluminarse todo (cuando suena la voz). */
    @JvmField
    var onImpact: Runnable? = null

    /** Al terminar (quien la puso la quita). */
    @JvmField
    var onEnd: Runnable? = null

    /** La voz, si hay: el final la espera. */
    @JvmField
    var voice: Voice? = null

    /** Solo pruebas: la animación queda quieta en ese instante (ms). */
    @JvmField
    var freezeAt = -1L

    private val word = "StradaOS"
    private val greet: String = greet ?: ""
    private var src: Bitmap? = null
    private var logo: Bitmap? = null
    private var t0 = -1L
    private var outA = HOLD
    private var impacted = false
    private var ended = false

    private val dimP = text(0xFF202227.toInt())
    private val litP = text(Color.WHITE)
    private val fullP = text(Color.WHITE)
    private val gDimP = text(0xFF1F2126.toInt())
    private val gLitP = text(Color.WHITE)
    private val gFullP = text(0xFFD3D6DD.toInt())
    private val backP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val logoP = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var litG: RadialGradient? = null
    private var gLitG: RadialGradient? = null
    private var backG: RadialGradient? = null
    private var glowG: RadialGradient? = null
    private val mx = Matrix()

    // medidas (px de la pantalla)
    private var W = 0f
    private var H = 0f
    private var u = 0f
    private var ts = 0f
    private var gs = 0f
    private var by = 0f
    private var gy = 0f
    private var midY = 0f
    private var gMidY = 0f
    private var L = 0f
    private var logoY = 0f
    private var wordW = 0f
    private var blockMid = 0f

    init {
        try {
            val input = c.assets.open("logo.png")
            src = BitmapFactory.decodeStream(input)
            input.close()
        } catch (ignored: Throwable) { }
        isClickable = true
        val bold = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        for (p in arrayOf(dimP, litP, fullP)) p.typeface = bold
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (w <= 0 || h <= 0) return
        W = w.toFloat()
        H = h.toFloat()
        u = Math.min(w.toFloat() / 1024f, h.toFloat() / 600f)
        ts = 124f * u
        dimP.textSize = ts
        wordW = dimP.measureText(word)
        if (wordW > W * 0.8f) { ts *= W * 0.8f / wordW; dimP.textSize = ts; wordW = dimP.measureText(word) }
        litP.textSize = ts
        fullP.textSize = ts
        gs = 30f * u
        gDimP.textSize = gs
        val gw = gDimP.measureText(greet)
        if (gw > W * 0.9f) gs *= W * 0.9f / gw
        gDimP.textSize = gs
        gLitP.textSize = gs
        gFullP.textSize = gs
        L = 96f * u
        // bloque centrado en la pantalla: logo, espacio, nombre y saludo (medidas desde la línea base del nombre)
        val gap = 38f * u
        val top = ts * 0.74f + gap + L           // del renglón del nombre hacia arriba
        val bottom = ts * 0.62f + gs * 0.3f      // hacia abajo, hasta el pie del saludo
        by = H / 2f + (top - bottom) / 2f
        midY = by - ts * 0.36f
        gy = by + ts * 0.62f
        gMidY = gy - gs * 0.35f
        logoY = by - ts * 0.74f - gap - L / 2f
        blockMid = (logoY + gMidY) / 2f
        val s0 = src
        if (s0 != null) {
            val px = Math.max(16, Math.round(L))
            try { logo = Bitmap.createScaledBitmap(s0, px, px, true) } catch (e: Throwable) { logo = s0 }
        }
        // luz de las letras: blanca en el centro, un poco rosada en el borde (el rojo del logo) y transparente afuera
        val lc = intArrayOf(0xFFFFFFFF.toInt(), 0xFFFFDDD4.toInt(), 0x00FE3211)
        val lp = floatArrayOf(0f, 0.5f, 1f)
        litG = RadialGradient(0f, 0f, GR, lc, lp, Shader.TileMode.CLAMP)
        gLitG = RadialGradient(0f, 0f, GR, lc, lp, Shader.TileMode.CLAMP)
        litP.shader = litG
        gLitP.shader = gLitG
        // la luz de atrás: blanca cálida en el centro que se vuelve roja y se apaga
        // (solo 3 colores, como todos los degradados de aquí: con 4 el dibujo por software de Android 14 tumbaba el emulador)
        backG = RadialGradient(0f, 0f, GR, intArrayOf(0x3CFFF3EE, 0x18FE5A3C, 0x00FE3211),
            floatArrayOf(0f, 0.42f, 1f), Shader.TileMode.CLAMP)
        backP.shader = backG
        // brillo rojo final detrás de todo el bloque
        glowG = RadialGradient(0f, 0f, GR, intArrayOf(0x46FE3211, 0x1AFE3211, 0x00FE3211), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        glowP.shader = glowG
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_UP) skip()
        return true
    }

    /** Salta al final (se desvanece). Si aún no había empezado la voz, tampoco suena. */
    fun skip() {
        val now = SystemClock.uptimeMillis()
        if (freezeAt >= 0) { freezeAt = -1; impacted = true; outA = HOLD; t0 = now - HOLD; invalidate(); return }
        val t = if (t0 < 0) 0L else now - t0
        if (t >= outA) return
        impacted = true
        outA = Math.max(t, REV_B)
        t0 = now - outA
        invalidate()
    }

    /** Milisegundos que le faltan (para no abrir otras cosas encima). */
    fun remaining(): Long {
        if (ended) return 0
        val t = if (t0 < 0) 0L else SystemClock.uptimeMillis() - t0
        return Math.max(0L, outA + OUT - t)
    }

    /** Pone el degradado centrado en (x, y) con radios rx, ry. */
    private fun place(g: Shader, x: Float, y: Float, rx: Float, ry: Float) {
        mx.setScale(rx / GR, ry / GR)
        mx.postTranslate(x, y)
        g.setLocalMatrix(mx)
    }

    override fun onDraw(c: Canvas) {
        if (W <= 0) return
        val now = SystemClock.uptimeMillis()
        if (t0 < 0) t0 = now
        val t = if (freezeAt >= 0) freezeAt.toFloat() else (now - t0).toFloat()
        // el final espera a que termine la voz (como mucho VOICE_MAX más)
        val v = voice
        if (freezeAt < 0 && t >= outA && t < HOLD + VOICE_MAX && v != null && v.busy()) outA = t.toLong() + 1

        val ga = if (t < outA) 1f else 1f - clamp((t - outA) / OUT.toFloat())
        val dimA = clamp(t / FADE_IN.toFloat())
        val cx = W / 2

        // la luz de atrás: entra por la izquierda, cruza despacio, vuelve y se queda en el centro
        val lx: Float
        if (t < P1B) lx = -0.25f * W + 1.5f * W * easeInOut(clamp((t - P1A) / (P1B - P1A).toFloat()))
        else lx = 1.25f * W - 0.75f * W * (1 - (1 - clamp((t - P1B) / (P2B - P1B).toFloat())) * (1 - clamp((t - P1B) / (P2B - P1B).toFloat())))
        val full = easeInOut(clamp((t - REV_A) / (REV_B - REV_A).toFloat()))
        val gFull = easeInOut(clamp((t - REV_A - 300) / (REV_B - REV_A).toFloat()))
        if (t >= REV_A && !impacted && freezeAt < 0) {
            impacted = true
            if (onImpact != null) try { onImpact?.run() } catch (ignored: Throwable) { }
        }

        c.drawColor(Color.argb(a(ga), 0, 0, 0))

        // 1) la luz detrás de todo; al final se abre y deja un brillo rojo detrás del bloque
        if (full < 1) {
            val rx = ts * 2.3f * (1 + 1.2f * full)
            val ry = ts * 1.7f * (1 + 0.8f * full)
            val bg = backG
            if (bg != null) place(bg, lx, blockMid, rx, ry)
            backP.alpha = a(ga * dimA * (1 - full))
            c.drawRect(lx - rx, blockMid - ry, lx + rx, blockMid + ry, backP)
        }
        if (full > 0) {
            val rx = Math.max(wordW * 0.85f, L * 2)
            val ry = ts * 1.9f
            val gl = glowG
            if (gl != null) place(gl, cx, blockMid, rx, ry)
            glowP.alpha = a(ga * full)
            c.drawRect(cx - rx, blockMid - ry, cx + rx, blockMid + ry, glowP)
        }

        // 2) el logo: apagado, se enciende cuando la luz pasa detrás, y entero al final
        val lg = logo
        if (lg != null) {
            val d = (lx - cx) / (ts * 1.6f)
            val lit = Math.max(full, Math.exp((-d * d).toDouble()).toFloat())
            logoP.alpha = a(ga * Math.max(dimA * 0.16f, lit))
            c.drawBitmap(lg, cx - lg.width.toFloat() / 2f, logoY - lg.height.toFloat() / 2f, logoP)
        }

        // 3) el nombre: apagado, iluminado donde la luz queda detrás, y entero al final
        dimP.alpha = a(dimA * ga * (1 - full))
        c.drawText(word, cx, by, dimP)
        if (full < 1) {
            val g = litG
            if (g != null) place(g, lx, midY, ts * 1.6f, ts * 1.2f)
            litP.alpha = a(ga * dimA * (1 - full))
            c.drawText(word, cx, by, litP)
        }
        if (full > 0) {
            fullP.alpha = a(ga * full)
            c.drawText(word, cx, by, fullP)
        }

        // 4) el saludo, igual (un poco menos de luz)
        if (greet.isNotEmpty()) {
            gDimP.alpha = a(dimA * ga * (1 - gFull))
            c.drawText(greet, cx, gy, gDimP)
            if (gFull < 1) {
                val g = gLitG
                if (g != null) place(g, lx, gMidY, ts * 1.5f, ts * 1.0f)
                gLitP.alpha = a(ga * dimA * 0.85f * (1 - gFull))
                c.drawText(greet, cx, gy, gLitP)
            }
            if (gFull > 0) {
                gFullP.alpha = a(ga * gFull)
                c.drawText(greet, cx, gy, gFullP)
            }
        }

        if (freezeAt >= 0) return
        if (t >= outA + OUT) {
            if (!ended) {
                ended = true
                post { onEnd?.run() }
            }
            return
        }
        postInvalidateOnAnimation()
    }

    // ───────────────────────── voz ─────────────────────────

    /**
     * Saludo por voz con el motor de voz del sistema (sin internet). Arranca al empezar la bienvenida (el motor tarda
     * en cargar en las radios lentas) y habla cuando se le pide, si ya está listo; si llega tarde, habla al estar listo
     * dentro de unos segundos o no habla. Si no hay voz para el idioma, solo queda el texto.
     */
    class Voice(c: Context, private val text: String, private val loc: Locale) : TextToSpeech.OnInitListener {
        private val h = Handler(Looper.getMainLooper())
        private var tts: TextToSpeech? = null
        private var ready = false
        private var want = false
        private var done = false
        private var retried = false
        private var wantAt = 0L
        private var saidAt = 0L
        private val app: Context = c.applicationContext
        private var focus: AudioManager.OnAudioFocusChangeListener? = null

        /**
         * 2.47 (#118, AC8227L con Android 8.1): al encender, el motor de voz puede tardar más de 6 s en cargar o fallar
         * la primera vez porque el sistema aún no lo arrancó. Ahora espera hasta 20 s para hablar (aunque ya terminó la
         * animación), reintenta una vez y pide el sonido (foco de audio) mientras habla.
         */
        private companion object {
            const val WAIT_MS = 20000L
        }

        init {
            create()
            h.postDelayed(Runnable { shutdown() }, 45000L)
        }

        private fun create() {
            try {
                tts = TextToSpeech(app, this)
            } catch (e: Throwable) {
                voiceNote = "No se encontró una voz en esta pantalla"
                tts = null
            }
        }

        override fun onInit(status: Int) {
            // en algunas versiones llega dentro del propio constructor (sin motor de voz): se atiende después
            h.post(Runnable { handleInit(status) })
        }

        private fun handleInit(status: Int) {
            val engine = tts ?: return
            if (done) return
            if (status != TextToSpeech.SUCCESS) {
                if (!retried) {      // al encender el motor aún no estaba listo: se prueba otra vez en 4 s
                    retried = true
                    try { engine.shutdown() } catch (ignored: Throwable) { }
                    tts = null
                    h.postDelayed(Runnable { if (!done) create() }, 4000L)
                    return
                }
                voiceNote = "No se encontró una voz en esta pantalla"
                shutdown()
                return
            }
            try {
                var use: Locale? = loc
                if (engine.isLanguageAvailable(use) < TextToSpeech.LANG_AVAILABLE) {
                    use = Locale(loc.language)
                    if (engine.isLanguageAvailable(use) < TextToSpeech.LANG_AVAILABLE) use = null
                }
                if (use == null) {
                    voiceNote = "No hay voz para este idioma en esta pantalla: solo se muestra el texto"
                    shutdown()
                    return
                }
                engine.setLanguage(use)
                ready = true
                voiceNote = null
                if (want && SystemClock.uptimeMillis() - wantAt < WAIT_MS) say()
            } catch (e: Throwable) {
                voiceNote = "No se encontró una voz en esta pantalla"
                shutdown()
            }
        }

        fun speak() {
            want = true
            wantAt = SystemClock.uptimeMillis()
            if (ready) say()
        }

        @Suppress("DEPRECATION")
        private fun say() {
            val engine = tts ?: return
            if (done) return
            try {
                try {
                    val f = AudioManager.OnAudioFocusChangeListener { }
                    focus = f
                    (app.getSystemService(Context.AUDIO_SERVICE) as AudioManager).requestAudioFocus(f, AudioManager.STREAM_MUSIC,
                        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                } catch (ignored: Throwable) { }
                val p = HashMap<String, String>()
                p[TextToSpeech.Engine.KEY_PARAM_STREAM] = AudioManager.STREAM_MUSIC.toString()
                engine.speak(text, TextToSpeech.QUEUE_FLUSH, p)
                // un silencio detrás: en algunas radios el sonido se corta al terminar y se comía el final del nombre
                engine.playSilence(900, TextToSpeech.QUEUE_ADD, p)
            } catch (ignored: Throwable) { }
            want = false
            saidAt = SystemClock.uptimeMillis()
            h.postDelayed(Runnable { shutdown() }, 15000L)
        }

        /** Todavía va a hablar o está hablando. */
        fun busy(): Boolean {
            val engine = tts
            if (done || engine == null) return false
            val now = SystemClock.uptimeMillis()
            if (want) return now - wantAt < WAIT_MS
            if (saidAt > 0 && now - saidAt < 1500) return true   // el motor tarda un momento en empezar
            return try { engine.isSpeaking } catch (e: Throwable) { false }
        }

        fun shutdown() {
            if (done) return
            done = true
            val engine = tts
            try { engine?.shutdown() } catch (ignored: Throwable) { }
            tts = null
            val f = focus
            try {
                if (f != null) (app.getSystemService(Context.AUDIO_SERVICE) as AudioManager).abandonAudioFocus(f)
            } catch (ignored: Throwable) { }
            focus = null
        }
    }
}
