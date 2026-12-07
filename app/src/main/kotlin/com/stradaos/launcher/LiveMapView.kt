package com.stradaos.launcher

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.LruCache
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import java.io.File
import java.io.FileOutputStream
import java.util.HashSet
import java.util.LinkedList

/**
 * Mapa en vivo: teselas de OpenStreetMap centradas en tu posición GPS (en modo oscuro se oscurecen).
 * Guarda las teselas en el equipo para verlas sin internet por donde ya pasaste, y si hay un mapa sin conexión
 * (archivo .map, ver OfflineMap) lo dibuja desde el archivo.
 *
 * Movimiento: el GPS da una posición por segundo; entre una y otra la posición y el rumbo se interpolan y el mapa
 * se redibuja a ~30 cuadros por segundo, para que la flecha avance suave y no a saltos.
 *
 * Dos modos (2.35): «Seguir» (centrado en el carro, como siempre) y «Explorar» (se entra tocando el mapa: se arrastra
 * con el dedo, se acerca o aleja con dos dedos, doble toque o los botones + y −, del zoom 4 —todo el país— al máximo de
 * la fuente). En «Explorar» el norte queda arriba; el botón de centrar vuelve a «Seguir», y con el carro andando vuelve
 * solo tras [RETURN_MS] sin tocarlo.
 */
class LiveMapView(c: Context, scale: Float, radiusPx: Float) : View(c) {
    // ── «Explorar» (2.35) ──
    /** Avisa al entrar o salir de «Explorar» (Carbono esconde el reproductor y el clima flotantes). */
    interface Listener { fun onExplore(on: Boolean) }
    /** La velocidad de ahora en km/h (GPS o escáner); NaN si no se sabe. La pone Main. */
    interface Speed { fun kmh(): Float }

    @JvmField var exploreListener: Listener? = null

    private var exploring = false
    private var ownButtons = false
    private var dragExplores = true
    /** Centro explorado en coordenadas del mundo (0 a 1 en x y en y, Mercator). */
    private var eX = 0.0
    private var eY = 0.0
    private var savedZoom = 0
    private var savedUserZoom = false
    private var lastTouch = 0L
    /** Pellizco en curso: escala sobre el zoom entero (entre 0,5 y 2) alrededor del punto entre los dedos. */
    private var pinch = 1f
    private var pinchX = 0f
    private var pinchY = 0f
    private var ctlTop = 0f
    private var ctlBottom = 0f
    private var navTopY = -1f
    private var navReserve = 0f
    /** Lado del botón redondo del navegador: 1 derecha, -1 izquierda, 0 no hay. */
    private var navSide = 0
    private var pressedBtn = -1
    private val btn = arrayOf(RectF(), RectF(), RectF())   // +, −, centrar
    private val btnBg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val btnFg = Paint(Paint.ANTI_ALIAS_FLAG)
    private var gd: GestureDetector? = null
    private var sgd: ScaleGestureDetector? = null

    private val s: Float
    private val radius: Float
    private val fileTile: Int                 // tamaño en px de las teselas dibujadas desde el archivo
    private val dir: File
    private val bright: Int
    private val sp: SharedPreferences
    private val ui = Handler(Looper.getMainLooper())
    private val pending = HashSet<Long>()
    private val failed = HashSet<Long>()
    private val queue = LinkedList<Long>()
    private var workers = 0

    // posición: destino (última lectura del GPS) y la que se está mostrando, que avanza hacia él
    private var tLat = Double.NaN
    private var tLon = Double.NaN
    private var tBr = Float.NaN
    private var aLat = 0.0
    private var aLon = 0.0
    private var dLat = Double.NaN
    private var dLon = Double.NaN
    private var aBr = 0f
    private var dBr = Float.NaN
    private var aStart = 0L
    private var aDur = 1L
    private var lastFixAt = 0L
    private var zoom = 16
    private var netErrors = 0

    // Zoom suave (en «Seguir»): «zoom» es el nivel al que se va; zv es el que se ve, que llega a él en ZOOM_MS (antes
    // saltaba de golpe, p. ej. al pasar de 70 km/h). Mientras cambia, se agrandan o achican las teselas que ya se estaban
    // viendo y se piden las del nivel nuevo; lo que falte se cubre con lo que haya en memoria de otro nivel (drawFallback).
    // En «Explorar» el zoom cambia como hasta ahora (zv = zoom): el pellizco y el doble toque llevan su propia escala.
    private var zv = 16f
    private var zFrom = 16f
    private var zStart = 0L
    // Al terminar, las teselas que se veían se desvanecen encima de las nuevas en FADE_MS, para que los nombres no
    // cambien de tamaño de golpe. Solo con el mapa opaco: con las teselas translúcidas (Aurora, Cobalto, Faro), dos
    // capas juntas se verían más oscuras un momento.
    private var lastLv = -1
    private var fadeLv = -1
    private var fadeAt = 0L
    private var lastKmh = Float.NaN   // última velocidad (para volver al zoom según la velocidad)

    private val tile = Paint(Paint.FILTER_BITMAP_FLAG)
    private val grid = Paint()
    private val arrow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val corner = Paint(Paint.ANTI_ALIAS_FLAG)
    private val routeOut = Paint(Paint.ANTI_ALIAS_FLAG)
    private val routeIn = Paint(Paint.ANTI_ALIAS_FLAG)
    private val routeBack = Paint(Paint.ANTI_ALIAS_FLAG)
    private val destPin = Paint(Paint.ANTI_ALIAS_FLAG)
    private val corners = Path()
    // Tema Aurora (2.24): el fondo de la pantalla detrás del mapa. Con él se tapan las esquinas (en vez del color
    // liso, que en Aurora se veía como puntas) y las teselas se dibujan un poco transparentes encima. Barato: es un
    // rectángulo con un BitmapShader del fondo ya pintado; no hay capas por software ni clipPath.
    private var backdrop: Bitmap? = null
    private var backHolder: View? = null
    private val back = Paint(Paint.FILTER_BITMAP_FLAG)
    private val backM = Matrix()
    private val locA = IntArray(2)
    private val locB = IntArray(2)

    // Tema Faro (2.25): el mapa en el tono del tema. Mismas teselas que Cobalto, con menos color (gris azulado en
    // oscuro, suave en claro). Es un filtro de color al dibujar (la GPU lo hace gratis); el tráfico conserva sus colores.
    private val tileTone = Paint(Paint.FILTER_BITMAP_FLAG)
    private var toned = false

    // Tema Faro (2.25): dónde va la atribución de OSM (px; alineada a la izquierda), si no se navega.
    private var attrX = -1f
    private var attrY = -1f
    private var attrCenter = false
    private var attrMaxW = 0f

    // Sport Cockpit (2.40): el mapa llena la píldora, pero en «Cabina» solo se ve por un hueco redondo. El carro se
    // centra en ese hueco (focus, en px); el hueco crece hasta la píldora y el centro lo sigue cuadro a cuadro.
    private var focusOn = false
    private var fL = 0f
    private var fT = 0f
    private var fR = 0f
    private var fB = 0f

    // Tema Cobalto: el mapa se difumina hacia un borde (1 = derecha, 2 = abajo) hasta quedar en el fondo.
    private var fadeEdge = 0
    private var fadeLen = 0f

    // ── 2.43 (#62): vista inclinada («3D») ──
    // El plano del mapa se inclina hacia atrás alrededor del carro (perspectiva con una Matrix: la GPU la dibuja igual
    // que el giro, sin capas por software). Solo siguiendo al carro: explorando queda plano. En Sport Cockpit se
    // inclina también dentro del círculo de Cabina y de la píldora (la cámara se mide con el hueco, no con la vista). Al entrar y salir se inclina poco a poco. Con la vista inclinada el carro baja
    // un poco (se ve más camino por delante) y arriba el mapa se desvanece hacia el fondo, donde las teselas lejanas
    // se ven chicas.
    private var tiltV = 0f          // inclinación que se ve ahora (0..TILT)
    private var tiltAt = 0L
    private var tiltMoving = false
    private val tiltM = Matrix()
    private val tiltInv = Matrix()
    private val tiltVals = FloatArray(9)
    private val tiltPts = FloatArray(8)
    private var viewTilt = false
    private val horizon = Paint()
    private var horizonColor = 0
    private var horizonH = 0

    // ── 2.43 (#85): nombre de la calle debajo de la flecha ──
    private val roadBg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val roadTxt = Paint(Paint.ANTI_ALIAS_FLAG)
    private val roadR = RectF()

    // Premium Cards (2.39): el reproductor tapa la parte izquierda del mapa. Ahí no se ve el mapa (queda el fondo del
    // tema, con su esquina redonda en el borde nuevo) y el carro se centra en lo que sí se ve. Al esconder el
    // reproductor, Main baja el valor cuadro a cuadro y el mapa «crece» hacia la izquierda sin rearmar la vista.
    private var leftInsetPx = 0f

    // 2.42 (#91): Premium Cards con el reproductor a la derecha: lo mismo, tapando la parte derecha del mapa
    private var rightInset = 0f

    // 2.43: fluidez medida en la pantalla (cuadros seguidos mientras el mapa se mueve), para comparar 2D y 3D
    private val fpsMs = LongArray(2)
    private val fpsN = IntArray(2)
    private var lastDrawAt = 0L
    private var lastTiles = 0

    private var userZoom = false

    // ── Posición del carro «Abajo» (#68) ──
    // Durante la navegación y con el mapa según tu dirección, el carro baja hasta ~78 % de lo que se ve del mapa (sin el
    // panel de abajo ni el letrero de la guía arriba): se ve más camino por delante que por detrás. Sin ruta o con norte
    // arriba queda donde estuvo siempre (con norte arriba «adelante» puede ser cualquier lado); en «Explorar», como
    // siempre. Con «Centro», todo como antes. Al empezar o terminar la ruta, o al abrir o cerrar el panel, el carro se
    // desliza a su nuevo sitio.
    private var coverB = 0f
    private var lowY = -1f
    private var lowAt = 0L
    private var lowMoving = false   // todavía deslizándose: hace falta otro cuadro
    private var holdLowFlag = false // ruta recién empezada sin seguir al carro: la altura queda quieta hasta autoZoom()

    // ── Vuelta suave al carro al empezar una ruta ──
    // Explorando cerca del carro (p. ej. alejado para elegir el destino con el toque largo), la vista vuelve a él
    // deslizándose en BACK_MS (posición, giro y altura; el zoom en ZOOM_MS) en vez de saltar. Lejos (más de dos pantallas
    // o muchos niveles de zoom) salta como follow(): por el camino no habría teselas. El botón de centrar y la vuelta
    // sola de «Explorar» siguen saltando como siempre.
    private var backing = false
    private var backX = 0.0   // desfase vista − carro al empezar, en Mercator (0..1)
    private var backY = 0.0
    private var backBr = 0f   // giro de la vista respecto al rumbo y altura del centro, al empezar
    private var backCy = 0f
    private var backAt = 0L

    // ── «Navegar hasta aquí» (toque largo) ──
    private var pressXPos = 0f
    private var pressYPos = 0f
    // la vista tal como se dibujó por última vez (para pasar un punto de la pantalla a coordenadas)
    private var viewFx = 0.0
    private var viewFy = 0.0
    private var viewN = 1
    private var viewTs = 1f
    private var viewCx = 0f
    private var viewCy = -1f
    private var viewBr = 0f
    private var viewPinch = 1f
    private var viewPX = 0f
    private var viewPY = 0f
    private var viewRot = false
    // alfiler del punto elegido (mientras se pregunta si navegar hasta allí)
    private var pinLat = Double.NaN
    private var pinLon = 0.0
    private val pinPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pinPath = Path()
    private val rf = RectF()

    // trapecio de lo que se ve con la vista inclinada, en coordenadas de dibujo antes del giro (4 puntos x,y)
    private val quadM = Matrix()
    private val quadInv = Matrix()
    private val quad = FloatArray(8)
    private var qMinX = 0f
    private var qMaxX = 0f
    private var qMinY = 0f
    private var qMaxY = 0f
    private var qSign = 1f

    private val rng = IntArray(4)
    private val oldDst = Rect()
    private val src = Rect()
    private val sub = Rect()
    private val tri = Path()
    private val routePath = Path()
    private val dst = Rect()

    private var lastTrim = 0L

    private var zoomBias = 0

    init {
        s = scale
        radius = radiusPx
        fileTile = Math.round(256 * Math.max(1f, Math.min(2f, scale)))   // nítidas también en pantallas densas
        dir = File(c.cacheDir, "tiles_v3")   // v3: se guarda la tesela original; el estilo se aplica al mostrarla
        dir.mkdirs()
        deleteOld(File(c.cacheDir, "tiles"))
        deleteOld(File(c.cacheDir, "tiles_v2"))
        bright = c.getSharedPreferences("launcher", 0).getInt("map_bright", 1)
        grid.color = if (Theme.MAP_LIGHT) 0xFFD5D9E0.toInt() else 0xFF22252C.toInt()
        grid.strokeWidth = if (s > 1f) s else 1f
        text.color = if (Theme.MAP_LIGHT) 0x99000000.toInt() else 0x99FFFFFF.toInt()
        text.textSize = 10 * s
        corner.color = Theme.BG
        routeOut.style = Paint.Style.STROKE
        routeOut.strokeCap = Paint.Cap.ROUND
        routeOut.strokeJoin = Paint.Join.ROUND
        routeOut.strokeWidth = 11 * s
        routeIn.style = Paint.Style.STROKE
        routeIn.strokeCap = Paint.Cap.ROUND
        routeIn.strokeJoin = Paint.Join.ROUND
        routeIn.strokeWidth = 6 * s
        routeBack.style = Paint.Style.STROKE
        routeBack.strokeCap = Paint.Cap.ROUND
        routeBack.strokeWidth = 3.5f * s
        routeBack.pathEffect = android.graphics.DashPathEffect(floatArrayOf(10 * s, 8 * s), 0f)
        // Sin capa por software: el mapa se dibuja con la GPU (mucho más fluido). Las esquinas redondeadas no se
        // recortan (clipPath no funciona con GPU antes de Android 4.3): se tapan con el color del fondo.
        Net.init(c)
        sp = c.getSharedPreferences("launcher", 0)
        val custom = (sp.getString("map_url", "") ?: "").trim()
        URLS[0] = custom
        if (custom.length > 0) provider = 0
        else if (okCount == 0) {
            // empezar por la fuente que funcionó la última vez: así, sin internet, se encuentra lo que ya está en caché
            val saved = sp.getInt("map_provider", 0)
            if (saved > 0 && saved < URLS.size) provider = saved
        }
        loadFile(c)
        tilt3d = sp.getBoolean("map_tilt", false)
        roadLabel = sp.getBoolean("map_road_name", true)
        RoadName.onChange = Runnable { invalidate() }
        roadBg.style = Paint.Style.FILL
        roadTxt.textSize = 14 * s
        roadTxt.isFakeBoldText = true
    }

    fun setTone(f: ColorFilter?) {
        toned = f != null
        tileTone.colorFilter = f
        invalidate()
    }

    fun setAttribution(x: Float, y: Float) { attrX = x; attrY = y; attrCenter = false; attrMaxW = 0f; invalidate() }
    /** Sport Cockpit: la atribución centrada en x (dentro del círculo o de la píldora). */
    fun setAttributionCentered(x: Float, y: Float) { setAttributionCentered(x, y, 0f) }
    /** Igual, pero sin pasar de maxW px: se achica o va en dos líneas (el círculo de Sport Cockpit, con el mapa sin conexión). */
    fun setAttributionCentered(x: Float, y: Float, maxW: Float) { attrX = x; attrY = y; attrCenter = true; attrMaxW = maxW; invalidate() }

    fun setHoleFocus(l: Float, t: Float, r: Float, b: Float) {
        focusOn = true; fL = l; fT = t; fR = r; fB = b
        invalidate()
    }
    fun clearHoleFocus() { if (focusOn) { focusOn = false; invalidate() } }

    fun setFade(edge: Int, len: Float) {
        fadeEdge = edge
        fadeLen = len
        invalidate()
    }

    /** Franjas del fondo con opacidad creciente (sin capas ni ComposeShader: barato también en Android 4.1). */
    private fun drawFade(c: Canvas, w: Float, h: Float) {
        if (fadeEdge == 0 || fadeLen <= 0) return
        val n = 32
        val len = Math.min(fadeLen, if (fadeEdge == 1) w else h)
        val step = len / n
        val e0 = (if (fadeEdge == 1) w else h) - len
        for (i in 0 until n) {
            val t = (i + 1f) / n
            back.alpha = Math.round(255 * t * t * (3 - 2 * t))   // curva suave
            // bordes en píxeles enteros y sin pisarse: si se pisan quedan rayitas más oscuras
            val a0 = Math.round(e0 + i * step).toFloat()
            val a1 = if (i == n - 1) (if (fadeEdge == 1) w else h) else Math.round(e0 + (i + 1) * step).toFloat()
            if (fadeEdge == 1) c.drawRect(a0, 0f, a1, h, back)
            else c.drawRect(0f, a0, w, a1, back)
        }
        back.alpha = 255
    }

    /** holder: la vista que tiene el fondo estirado a su tamaño. alpha: opacidad de las teselas (1 = como siempre). */
    fun setBackdrop(bmp: Bitmap?, holder: View?, alpha: Float) {
        backdrop = bmp
        backHolder = holder
        if (bmp != null) back.shader = android.graphics.BitmapShader(bmp, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
        else back.shader = null
        tile.alpha = if (bmp != null) Math.round(255 * Math.max(0.5f, Math.min(1f, alpha))) else 255
        invalidate()
    }

    /** Ubica el fondo según dónde está el mapa en la ventana (también mientras se anima). */
    private fun syncBackdrop(): Boolean {
        val bd = backdrop ?: return false
        val holder = backHolder ?: return false
        if (holder.width <= 0) return false
        getLocationInWindow(locA)
        holder.getLocationInWindow(locB)
        backM.setScale(holder.width / bd.width.toFloat(), holder.height / bd.height.toFloat())
        backM.postTranslate((locB[0] - locA[0]).toFloat(), (locB[1] - locA[1]).toFloat())
        back.shader?.setLocalMatrix(backM)
        return true
    }

    /** Matriz de la inclinación t (grados) alrededor de (cx, cy), con la cámara a d px. */
    private fun tiltMatrix(t: Float, cx: Float, cy: Float, d: Float) {
        val r = Math.toRadians(t.toDouble())
        tiltVals[0] = 1f; tiltVals[1] = 0f; tiltVals[2] = 0f
        tiltVals[3] = 0f; tiltVals[4] = Math.cos(r).toFloat(); tiltVals[5] = 0f
        tiltVals[6] = 0f; tiltVals[7] = (-Math.sin(r) / d).toFloat(); tiltVals[8] = 1f
        tiltM.setValues(tiltVals)
        tiltM.preTranslate(-cx, -cy)
        tiltM.postTranslate(cx, cy)
    }

    /** Inclinación de este cuadro: va hacia «want» con un deslizamiento suave (tiltMoving = hace falta otro cuadro). */
    private fun stepTilt(want: Boolean, now: Long): Float {
        val target = if (want) TILT else 0f
        val dt = Math.min(50L, Math.max(0L, now - tiltAt))
        tiltAt = now
        tiltV += (target - tiltV) * (1f - Math.exp(-dt / 140.0).toFloat())
        if (Math.abs(target - tiltV) < 0.3f) tiltV = target
        tiltMoving = tiltV != target
        return tiltV
    }

    /**
     * Etiqueta con el nombre de la vía, centrada debajo del carro (x, y). Si abajo no cabe (panel de Android Auto,
     * el reproductor de Carbono, el borde del hueco de Cabina) va encima; si tampoco, no se dibuja.
     */
    private fun drawRoadName(c: Canvas, x: Float, y: Float, w: Float, h: Float) {
        val n = RoadName.current() ?: return
        var l = leftInsetPx + 8 * s
        var r = w - rightInset - 8 * s
        var bottom = h - Math.max(coverB, ctlBottom) - 6 * s
        val top0 = 6 * s
        var top = top0
        if (fadeEdge == 2 && fadeLen > 0) bottom = Math.min(bottom, h - fadeLen * 0.55f)
        if (focusOn) { l = Math.max(l, fL + 6 * s); r = Math.min(r, fR - 6 * s); top = fT + 6 * s; bottom = Math.min(bottom, fB - 6 * s) }
        val maxW = Math.min(r - l, Math.min(380 * s, (w - leftInsetPx - rightInset) * 0.7f))
        val padX = 12 * s
        val ph = 28 * s
        if (maxW < 90 * s) return
        roadTxt.textSize = 14 * s
        val t = android.text.TextUtils.ellipsize(n, android.text.TextPaint(roadTxt), maxW - 2 * padX, android.text.TextUtils.TruncateAt.END).toString()
        if (t.length == 0) return
        val tw = roadTxt.measureText(t)
        val pw = tw + 2 * padX
        var py = y + 27 * s
        if (py + ph > bottom) py = y - 30 * s - ph   // abajo no cabe: encima del carro
        if (py < top || py + ph > bottom) return
        val px = Math.max(l, Math.min(r - pw, x - pw / 2f))
        roadR.set(px, py, px + pw, py + ph)
        val light = Theme.MAP_LIGHT
        roadBg.color = if (light) 0xF2FFFFFF.toInt() else 0xEB1C1E23.toInt()
        c.drawRoundRect(roadR, ph / 2f, ph / 2f, roadBg)
        roadBg.color = if (light) 0x22000000 else 0x33FFFFFF
        roadBg.style = Paint.Style.STROKE
        roadBg.strokeWidth = if (s > 1f) s else 1f
        c.drawRoundRect(roadR, ph / 2f, ph / 2f, roadBg)
        roadBg.style = Paint.Style.FILL
        roadTxt.color = if (light) 0xFF1A1D24.toInt() else 0xFFFFFFFF.toInt()
        val fm = roadTxt.fontMetrics
        c.drawText(t, px + padX, py + ph / 2f - (fm.ascent + fm.descent) / 2f, roadTxt)
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        buildCorners(w.toFloat(), h.toFloat())
    }

    private fun buildCorners(w: Float, h: Float) {
        corners.reset()
        corners.fillType = Path.FillType.EVEN_ODD
        corners.addRect(-2f, -2f, w + 2, h + 2, Path.Direction.CW)
        val l = Math.min(leftInsetPx, Math.max(0f, w - 2 * radius))
        val r = Math.max(l + 2 * radius, w - Math.min(rightInset, Math.max(0f, w - 2 * radius)))
        corners.addRoundRect(RectF(l, 0f, Math.min(w, r), h), radius, radius, Path.Direction.CW)
    }

    fun setLeftInset(pxIn: Float) {
        val px = Math.max(0f, pxIn)
        if (px == leftInsetPx) return
        leftInsetPx = px
        buildCorners(width.toFloat(), height.toFloat())
        invalidate()
    }

    fun leftInset(): Float = leftInsetPx

    fun setRightInset(pxIn: Float) {
        val px = Math.max(0f, pxIn)
        if (px == rightInset) return
        rightInset = px
        buildCorners(width.toFloat(), height.toFloat())
        invalidate()
    }

    private fun tileFile(pv: Int, layer: Int, z: Int, x: Int, y: Int): File =
        File(dir, "$pv" + "_" + layer + "_" + z + "_" + x + "_" + y + (if (Theme.MAP_LIGHT && pv == 5) "L" else "") + ".png")

    /** Clave de una tesela: capa, estilo (claro/oscuro y brillo), fuente, zoom, x, y. */
    private fun key(layer: Int, pv: Int, z: Int, x: Int, y: Int): Long {
        val style = (if (Theme.MAP_LIGHT) 4 else 0) or (bright and 3)
        return (layer.toLong() shl 61) or (style.toLong() shl 58) or (pv.toLong() shl 55) or (z.toLong() shl 48) or (x.toLong() shl 24) or y.toLong()
    }

    /** Tesela guardada de cualquier fuente (sin internet vale cualquiera). Devuelve {bitmap, fuente} o null. */
    private fun cachedAny(z: Int, x: Int, y: Int): Array<Any>? {
        for (q in 1 until URLS.size) {
            val g = tileFile(q, 0, z, x, y)
            if (!g.exists()) continue
            val b = BitmapFactory.decodeFile(g.absolutePath)
            if (b != null) return arrayOf<Any>(b, q)
        }
        return null
    }

    fun hasFix(): Boolean = !tLat.isNaN()

    /** ¿La posición actual se dibuja desde el mapa sin conexión? */
    fun usingFile(): Boolean {
        val f = fileMap
        return f != null && !tLat.isNaN() && f.contains(tLat, tLon)
    }

    private fun fps(i: Int, name: String): String {
        if (fpsN[i] < 30) return ""
        return "\nCuadros por segundo en movimiento (" + name + "): " + Math.round(1000.0 * fpsN[i] / Math.max(1, fpsMs[i]))
    }

    fun diag(): String {
        var cached = 0
        val fs = dir.listFiles()
        if (fs != null) cached = fs.size
        val f = fileMap
        val file = if (f != null)
            f.describe() + (if (usingFile()) " · en uso" else " · fuera del área del archivo") +
                (if (f.rendered > 0) "\nTeselas dibujadas desde el archivo: " + f.rendered + " · " + (f.renderMs / f.rendered) + " ms cada una" else "")
        else if (fileErr != null) "error: " + fileErr else "ninguno"
        return "Posición: " + (if (tLat.isNaN()) "sin GPS" else String.format(java.util.Locale.US, "%.5f, %.5f", tLat, tLon)) +
            "\nZoom: " + zoom + "\nMapa sin conexión: " + file +
            "\nProveedor: " + NAMES[provider] +
            (if (okCount == 0 && rounds > 0) " · ninguna fuente respondió (" + rounds + " vueltas)" else "") +
            "\nTráfico en vivo: " + (if (trafficTpl() != null) "activo" else "inactivo") +
            "\nVista: " + (if (tilt3d) "3D" else "2D") + " · teselas en el último cuadro: " + lastTiles +
            fps(0, "2D") + fps(1, "3D") +
            "\nTeselas descargadas: " + okCount + " · en caché: " + cached +
            "\nErrores seguidos: " + netErrors + "\nÚltimo error: " + lastError +
            "\n\nFuentes probadas:" + sources() +
            "\n" + Net.initInfo + "\nAndroid " + android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + ")"
    }

    fun offline(): Boolean = netErrors >= 3

    fun setPosition(la: Double, lo: Double, br: Float, speedKmh: Float) {
        val now = SystemClock.uptimeMillis()
        step(now)
        val snap = dLat.isNaN() || now - lastFixAt > 5000 ||
            Math.abs(la - dLat) > 0.003 || Math.abs(lo - dLon) > 0.003   // ~300 m: salto, no movimiento
        tLat = la
        tLon = lo
        if (!br.isNaN()) tBr = br
        if (snap) {
            dLat = la; aLat = la; dLon = lo; aLon = lo; dBr = tBr; aBr = tBr
            aDur = 1
        } else {
            aLat = dLat; aLon = dLon; aBr = if (dBr.isNaN()) tBr else dBr
            // la animación dura lo que tardó en llegar esta lectura: así la flecha llega justo cuando llega la siguiente
            aDur = Math.max(300L, Math.min(1500L, now - lastFixAt))
        }
        aStart = now
        lastFixAt = now
        lastKmh = speedKmh
        // si la posición saltó (primera lectura, sin GPS un rato) el zoom también va directo
        if (!userZoom && !exploring) zoomTo(autoLevel(speedKmh), !snap)
        trimDisk()
        invalidate()
    }

    /**
     * Zoom según la velocidad: 17 en ciudad, 16 desde 35 km/h y 15 desde 70. Para volver a acercar hay que bajar de
     * 30 y 65 (5 km/h menos): así, andando justo alrededor de un límite (35 en ciudad), el zoom no va y viene.
     */
    /** Sport Cockpit: en el círculo de «Cabina» el zoom automático va un nivel más lejos (se ven más calles). */
    fun setZoomBias(b: Int) {
        if (b == zoomBias) return
        zoomBias = b
        if (!userZoom && !exploring && !tLat.isNaN()) { zoomTo(autoLevel(lastKmh), true); invalidate() }
    }

    private fun autoLevel(kmh: Float): Int {
        val near = (if (kmh > 70) 15 else if (kmh > 35) 16 else 17) + zoomBias   // lo más cerca que puede estar a esta velocidad
        val far = (if (kmh > 65) 15 else if (kmh > 30) 16 else 17) + zoomBias    // lo más lejos (con el margen); entre los dos, se queda
        return Math.max(far, Math.min(zoom, near))
    }

    /** Va al nivel z: con anim, desde el zoom que se ve ahora (también si iba a medio camino); si no, de golpe. */
    private fun zoomTo(z: Int, anim: Boolean) {
        if (z == zoom && (anim || zv == z.toFloat())) return   // ya va hacia ahí: no se reinicia (el GPS llama cada segundo)
        val now = SystemClock.uptimeMillis()
        stepZoom(now)
        zoom = z
        zFrom = if (anim) zv else z.toFloat()
        if (!anim) zv = z.toFloat()
        zStart = now
        lastLv = -1
        fadeLv = -1
        invalidate()
    }

    /** Calcula el zoom que se ve ahora. Devuelve true si todavía va en camino. */
    private fun stepZoom(now: Long): Boolean {
        if (zv == zoom.toFloat()) return false
        val t = Math.min(1f, Math.max(0f, (now - zStart) / ZOOM_MS.toFloat()))
        zv = if (t >= 1f) zoom.toFloat() else zFrom + (zoom - zFrom) * t * t * (3 - 2 * t)   // arranca y frena suave
        return zv != zoom.toFloat()
    }

    /** Calcula la posición que se muestra ahora. Devuelve true si todavía va en camino. */
    private fun step(now: Long): Boolean {
        if (tLat.isNaN()) return false
        val f = Math.min(1f, Math.max(0f, (now - aStart) / aDur.toFloat()))
        dLat = aLat + (tLat - aLat) * f
        dLon = aLon + (tLon - aLon) * f
        if (!tBr.isNaN()) {
            if (aBr.isNaN()) aBr = tBr
            val d = ((tBr - aBr) % 360 + 540) % 360 - 180     // giro más corto
            dBr = aBr + d * f
        }
        return f < 1f
    }

    /**
     * Main: al empezar una ruta explorando o con zoom a mano, la altura del carro queda quieta para que la vista no se
     * mueva; baja («Abajo») recién cuando vuelve a «Seguir» (autoZoom).
     */
    fun holdLow(hold: Boolean) {
        holdLowFlag = hold
        invalidate()
    }

    /** Main: px de abajo del mapa que tapa el panel (Android Auto/CarPlay, o el reproductor y el clima de Carbono). */
    fun setBottomCover(px: Float) {
        coverB = px
        invalidate()
    }

    /** Altura del carro en pantalla con «Abajo»; cy0 = la de siempre (nunca sube más que ella). */
    private fun lowCy(cy0: Float, low: Boolean, h: Float, now: Long): Float {
        var t = cy0
        if (low) {
            val cover = Math.max(coverB, if (fadeEdge == 2) fadeLen * 0.5f else 0f)   // Cobalto vertical: se difumina abajo
            val top = 84 * s   // arriba, el letrero de la guía
            val bottom = h - cover
            t = Math.max(cy0, Math.min(top + (bottom - top) * LOW_AT, h - 40 * s))
        }
        if (holdLowFlag && lowY >= 0) t = lowY   // esperando a autoZoom(): la vista no se mueve hasta que vuelve a seguir
        if (lowY < 0) lowY = t
        else {   // deslizar: tras un rato sin dibujar, se cuenta como un cuadro (empieza a moverse desde donde estaba)
            val dt = Math.min(50L, Math.max(0L, now - lowAt))
            lowY += (t - lowY) * (1f - Math.exp(-dt / 110.0).toFloat())
            if (Math.abs(t - lowY) < 0.5f) lowY = t
        }
        lowAt = now
        lowMoving = lowY != t
        return lowY
    }

    /** Toque: cambia el nivel de zoom (14→17). */
    fun cycleZoom() {
        userZoom = true
        zoom = if (zoom >= 17) 14 else zoom + 1
        invalidate()
    }

    /** Acercar (+1) o alejar (-1) con los botones del mapa (Faro y Carbono, y los de «Explorar»). */
    fun zoomBy(d: Int) {
        if (exploring) { lastTouch = SystemClock.uptimeMillis(); zoom = Math.max(MINZ, Math.min(maxZoom(), zoom + d)); invalidate(); return }
        userZoom = true; zoomTo(Math.max(11, Math.min(18, zoom + d)), true)
    }

    /**
     * Botón de centrar (Faro y Carbono) y al empezar una ruta (backToCar): vuelve a «Seguir» y al zoom según la
     * velocidad (el que tendría ahora, aunque antes se hubiera alejado o acercado a mano; se desliza hasta él).
     */
    fun autoZoom() {
        holdLowFlag = false   // con «Abajo», el carro baja ahora, al volver a seguirlo
        if (exploring) follow()
        userZoom = false
        zoomTo(if (hasFix()) autoLevel(lastKmh) else 16, true)
    }

    /** true si la vista sigue al carro con el zoom según la velocidad (ni explorando ni con zoom a mano). */
    fun isFollowing(): Boolean = !exploring && !userZoom

    /** Main, al empezar una ruta: como autoZoom(), pero explorando cerca del carro vuelve a él deslizándose. */
    fun backToCar() {
        if (!exploring || dLat.isNaN()) { autoZoom(); return }
        var ox = eX - wx(dLon)
        var oy = eY - wy(dLat)
        ox -= Math.floor(ox + 0.5)   // por el camino corto (el mundo da la vuelta)
        val z0 = zoom
        val px = Math.hypot(ox, oy) * 256 * s * (1 shl z0)   // a cuántos px del centro estaba el carro
        autoZoom()
        if (px > 2 * Math.max(width, height) || Math.abs(zoom - z0) > 5) return   // lejos: de golpe
        val now = SystemClock.uptimeMillis()
        zFrom = z0.toFloat(); zv = zFrom; zStart = now; lastLv = -1; fadeLv = -1   // el zoom, desde el que se exploraba
        backX = ox; backY = oy
        backBr = if (dBr.isNaN()) 0f else ((0 - dBr) % 360 + 540) % 360 - 180   // explorando, norte arriba
        backCy = height / 2f
        lowY = -1f   // «Abajo»: la altura final ya; el deslizamiento lo lleva backCy
        backing = true
        backAt = now
        invalidate()
    }

    /** Dónde fue el último toque largo, en px de la vista. */
    fun pressX(): Float = pressXPos
    fun pressY(): Float = pressYPos

    /** Coordenadas {lat, lon} del último toque largo; null si el mapa aún no se dibujó. */
    fun pressedLatLon(): DoubleArray? = latLonAt(pressXPos, pressYPos)

    /** Coordenadas {lat, lon} del punto (x, y) de la vista tal como se dibujó por última vez (zoom, giro, pellizco). */
    fun latLonAt(xIn: Float, yIn: Float): DoubleArray? {
        if (viewCy < 0) return null
        var x = xIn
        var y = yIn
        if (viewPinch != 1f) {   // pellizco en curso: se deshace la escala
            x = viewPX + (x - viewPX) / viewPinch
            y = viewPY + (y - viewPY) / viewPinch
        }
        if (viewTilt) {   // vista inclinada: el punto de la pantalla, llevado al plano del mapa
            val pt = floatArrayOf(x, y)
            tiltInv.mapPoints(pt)
            x = pt[0]; y = pt[1]
        }
        var dx = (x - viewCx).toDouble()
        var dy = (y - viewCy).toDouble()
        if (viewRot) {   // el mapa está girado -viewBr alrededor del centro: se deshace el giro
            val r = Math.toRadians(viewBr.toDouble())
            val cos = Math.cos(r)
            val sin = Math.sin(r)
            val ux = dx * cos - dy * sin
            val uy = dx * sin + dy * cos
            dx = ux
            dy = uy
        }
        var mx = (viewFx + dx / viewTs) / viewN
        val my = Math.max(0.0, Math.min(1.0, (viewFy + dy / viewTs) / viewN))
        mx -= Math.floor(mx)
        return doubleArrayOf(lat(my), lon(mx))
    }

    /** Muestra el alfiler en (lat, lon); NaN lo quita. */
    fun setPin(lat: Double, lon: Double) {
        pinLat = lat
        pinLon = lon
        invalidate()
    }

    // ───────────────────────── «Explorar» ─────────────────────────

    fun isExploring(): Boolean = exploring

    /** Faro y Carbono traen sus propios botones de zoom y de centrar: el mapa no dibuja los suyos. */
    fun setOwnButtons(own: Boolean) { ownButtons = own; invalidate() }

    /** Sin carrusel, arrastrar el mapa también entra a «Explorar»; en el carrusel, arrastrar de lado cambia de página. */
    fun setDragExplores(on: Boolean) { dragExplores = on }

    /**
     * Lo que tapan otras cosas del tema (px), para ubicar los botones de «Explorar»: arriba, abajo (el panel de Android
     * Auto y CarPlay) y el botón redondo del navegador (lado, dónde empieza y el ancho que ocupa con su margen).
     */
    fun setControlsInset(top: Float, bottom: Float, navSide: Int, navTop: Float, navReserve: Float) {
        ctlTop = top; ctlBottom = bottom; this.navSide = navSide; navTopY = navTop; this.navReserve = navReserve
        invalidate()
    }

    /** Entra a «Explorar» desde donde está el carro (sin ubicación todavía no hay nada que explorar). */
    fun explore() {
        if (exploring) return
        val la = if (!dLat.isNaN()) dLat else tLat
        val lo = if (!dLon.isNaN()) dLon else tLon
        if (la.isNaN()) return
        eX = wx(lo); eY = wy(la)
        savedZoom = zoom; savedUserZoom = userZoom
        exploring = true
        lastTouch = SystemClock.uptimeMillis()
        ui.removeCallbacks(returnCheck)
        ui.postDelayed(returnCheck, 1000L)
        exploreListener?.onExplore(true)
        invalidate()
    }

    /** Vuelve a «Seguir»: centrado en el carro y con el zoom que tenía antes de explorar. */
    fun follow() {
        if (!exploring) return
        exploring = false
        pinch = 1f
        zoom = savedZoom; userZoom = savedUserZoom
        zv = zoom.toFloat(); zFrom = zv; lastLv = -1; fadeLv = -1   // la vista salta al carro: el zoom también, sin deslizarse
        ui.removeCallbacks(returnCheck)
        exploreListener?.onExplore(false)
        invalidate()
    }

    private val returnCheck: Runnable = object : Runnable {
        override fun run() {
            if (!exploring) return
            val spd = speedSrc
            val v = if (spd != null) spd.kmh() else Float.NaN
            if (!v.isNaN() && v > 5 && SystemClock.uptimeMillis() - lastTouch > RETURN_MS) { follow(); return }
            ui.postDelayed(this, 1000L)
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        ui.removeCallbacks(returnCheck)
    }

    private fun maxZoom(): Int {
        val fm = fileMap
        if (fm != null && (if (exploring) fm.contains(lat(eY), lon(eX)) else !dLat.isNaN() && fm.contains(dLat, dLon))) return 18
        return MAXZ[provider]
    }

    /** Mueve el centro explorado (px de pantalla, en el sentido contrario al dedo). */
    private fun pan(dx: Float, dy: Float) {
        val k = 256 * s * (1 shl zoom).toDouble() * pinch
        eX += dx / k; eY += dy / k
        eX -= Math.floor(eX)
        eY = Math.max(0.0, Math.min(1.0, eY))
        invalidate()
    }

    /** Cambia el zoom dejando quieto lo que está bajo (px, py). */
    private fun zoomAt(dz: Int, px: Float, py: Float) {
        val nz = Math.max(MINZ, Math.min(maxZoom(), zoom + dz))
        if (nz == zoom) return
        val cx = leftInsetPx + (width - leftInsetPx - rightInset) / 2f
        val cy = height / 2f
        val k0 = 256 * s * (1 shl zoom).toDouble()
        val k1 = 256 * s * (1 shl nz).toDouble()
        val wxp = eX + (px - cx) / k0
        val wyp = eY + (py - cy) / k0
        eX = wxp - (px - cx) / k1; eY = wyp - (py - cy) / k1
        eX -= Math.floor(eX)
        eY = Math.max(0.0, Math.min(1.0, eY))
        zoom = nz
        invalidate()
    }

    /** Termina el pellizco: queda en el zoom entero más cercano. */
    private fun endPinch() {
        if (pinch == 1f) return
        val dz = if (pinch >= 1.41f) 1 else if (pinch <= 0.71f) -1 else 0
        val p = pinch
        pinch = 1f
        if (dz != 0) zoomAt(dz, pinchX, pinchY)
        else invalidate()
        if (p != 1f) lastTouch = SystemClock.uptimeMillis()
    }

    private fun initGestures() {
        gd = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean { if (!exploring) explore(); return true }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (!exploring) explore()
                if (exploring) zoomAt(1, e.x, e.y)
                return true
            }
            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                if (sgd?.isInProgress() == true) return true
                if (!exploring) {
                    if (!dragExplores) return false
                    explore()
                    if (!exploring) return false
                    parent?.requestDisallowInterceptTouchEvent(true)
                }
                pan(dx, dy)
                return true
            }
            override fun onLongPress(e: MotionEvent) {
                if (sgd?.isInProgress() == true) return
                pressXPos = e.x; pressYPos = e.y   // para «Navegar hasta aquí» (Main)
                performLongClick()
            }
        })
        gd?.setIsLongpressEnabled(true)
        sgd = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScaleBegin(d: ScaleGestureDetector): Boolean {
                if (!exploring) explore()
                if (!exploring) return false
                parent?.requestDisallowInterceptTouchEvent(true)
                pinchX = d.focusX; pinchY = d.focusY; pinch = 1f
                return true
            }
            override fun onScale(d: ScaleGestureDetector): Boolean {
                pinch *= d.scaleFactor
                val mz = maxZoom()
                // pasa de zoom entero sobre la marcha: la escala queda entre 0,5 y 2 (pocas teselas a la vez)
                while (pinch >= 2f && zoom < mz) { zoomAt(1, pinchX, pinchY); pinch /= 2f }
                while (pinch <= 0.5f && zoom > MINZ) { zoomAt(-1, pinchX, pinchY); pinch *= 2f }
                if (zoom >= mz) pinch = Math.min(pinch, 1.25f)
                if (zoom <= MINZ) pinch = Math.max(pinch, 0.8f)
                lastTouch = SystemClock.uptimeMillis()
                invalidate()
                return true
            }
            override fun onScaleEnd(d: ScaleGestureDetector) { endPinch() }
        })
    }

    private fun hitButton(x: Float, y: Float): Int {
        if (!exploring || ownButtons) return -1
        val pad = 6 * s
        for (i in btn.indices) {
            val r = btn[i]
            if (x >= r.left - pad && x <= r.right + pad && y >= r.top - pad && y <= r.bottom + pad) return i
        }
        return -1
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (gd == null) initGestures()
        val a = e.actionMasked
        lastTouch = SystemClock.uptimeMillis()
        // explorando, el carrusel no se lleva el arrastre (el mapa se mueve con el dedo)
        if (a == MotionEvent.ACTION_DOWN && exploring) parent?.requestDisallowInterceptTouchEvent(true)
        if (a == MotionEvent.ACTION_DOWN) { pressedBtn = hitButton(e.x, e.y); if (pressedBtn >= 0) { invalidate(); return true } }
        if (pressedBtn >= 0) {
            if (a == MotionEvent.ACTION_UP && hitButton(e.x, e.y) == pressedBtn) {
                if (pressedBtn == 0) zoomBy(1) else if (pressedBtn == 1) zoomBy(-1) else follow()
            }
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { pressedBtn = -1; invalidate() }
            return true
        }
        sgd?.onTouchEvent(e)
        gd?.onTouchEvent(e)
        if ((a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) && sgd?.isInProgress() != true) endPinch()
        return true
    }

    /** Botones de «Explorar» (+, −, centrar), a la derecha y antes del difuminado de Cobalto. */
    private fun drawButtons(c: Canvas, w: Float, h: Float) {
        if (!exploring || ownButtons) return
        val b = 40 * s
        val gap = 8 * s
        val total = 3 * b + 2 * gap
        // Cobalto (el mapa se difumina a la derecha): a la izquierda, para no tapar la flecha del carro
        val left = fadeEdge == 1 && fadeLen > 0
        val side = if (left) -1 else 1
        val edge = if (left) 12 * s else w - 12 * s          // borde exterior de la columna
        val top = ctlTop + 8 * s
        var bottom = h - ctlBottom - 8 * s
        if (fadeEdge == 2 && fadeLen > 0) bottom = Math.min(bottom, h - fadeLen * 0.6f)
        val navHere = navSide == side && navTopY >= 0
        val above = if (navHere) Math.min(bottom, navTopY - 8 * s) else bottom
        var x0: Float
        var y0: Float
        var row = false
        if (above - top >= total) { x0 = edge; y0 = top + (above - top - total) / 2f }
        else if (navHere && bottom - top >= total) { x0 = edge - side * navReserve; y0 = top + (bottom - top - total) / 2f }
        else {
            // tarjeta baja (Aurora): en fila, arriba, corrida al lado del botón del navegador si quedaría a su altura
            row = true
            y0 = top
            x0 = if (navHere && navTopY < y0 + b + 8 * s) edge - side * navReserve else edge
        }
        for (i in 0..2) {
            val bx = if (row) x0 - side * i * (b + gap) else x0
            val by = if (row) y0 else y0 + i * (b + gap)
            if (side > 0) btn[i].set(bx - b, by, bx, by + b) else btn[i].set(bx, by, bx + b, by + b)
        }
        btnBg.color = if (Theme.MAP_LIGHT) 0xF2FFFFFF.toInt() else 0xEB1C1E23.toInt()
        val fg = if (Theme.MAP_LIGHT) 0xFF1A1D24.toInt() else 0xFFFFFFFF.toInt()
        btnFg.strokeWidth = 2.4f * s
        btnFg.strokeCap = Paint.Cap.ROUND
        for (i in 0..2) {
            val r = btn[i]
            btnBg.alpha = if (pressedBtn == i) 150 else 255
            c.drawRoundRect(r, b / 2, b / 2, btnBg)
            val mx = r.centerX()
            val my = r.centerY()
            val l = 8 * s
            btnFg.color = if (i == 2) Theme.RED else fg
            btnFg.style = Paint.Style.STROKE
            if (i < 2) {
                c.drawLine(mx - l, my, mx + l, my, btnFg)
                if (i == 0) c.drawLine(mx, my - l, mx, my + l, btnFg)
            } else {
                c.drawCircle(mx, my, 7 * s, btnFg)
                c.drawLine(mx, my - 11 * s, mx, my - 8 * s, btnFg)
                c.drawLine(mx, my + 8 * s, mx, my + 11 * s, btnFg)
                c.drawLine(mx - 11 * s, my, mx - 8 * s, my, btnFg)
                c.drawLine(mx + 8 * s, my, mx + 11 * s, my, btnFg)
                btnFg.style = Paint.Style.FILL
                c.drawCircle(mx, my, 3 * s, btnFg)
            }
        }
    }

    /** Pruebas: fija el zoom (14–18), de golpe para que la captura salga ya en ese nivel. */
    fun setZoom(z: Int) { userZoom = true; zoomTo(Math.max(10, Math.min(18, z)), false) }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val bd = syncBackdrop()
        if (bd) c.drawRect(0f, 0f, w, h, back)
        else c.drawColor(if (Theme.MAP_LIGHT) 0xFFE8EBF0.toInt() else 0xFF15171C.toInt())
        val now = SystemClock.uptimeMillis()
        if (lastDrawAt > 0 && now - lastDrawAt < 250) {   // cuadro seguido del anterior: cuenta para la fluidez
            val k = if (viewTilt) 1 else 0
            fpsMs[k] += now - lastDrawAt; fpsN[k]++
            if (fpsN[k] > 600) { fpsMs[k] /= 2; fpsN[k] /= 2 }
        }
        lastDrawAt = now
        val moving = step(now)
        val ex = exploring
        if (ex) { zv = zoom.toFloat(); zFrom = zv; fadeLv = -1; backing = false }   // explorando, el zoom cambia de golpe como siempre
        val wasZooming = zv != zoom.toFloat()
        var zooming = stepZoom(now)
        var fading = false
        viewCy = -1f

        if (ex || !dLat.isNaN()) {
            val fm = fileMap
            val mz = maxZoom()
            if (zoom > mz) {
                zoom = mz
                zv = Math.min(zv, zoom.toFloat())   // sigue desde lo que se ve, sin pasar del máximo de la fuente
                zFrom = zv
                zStart = now
                zooming = zv != zoom.toFloat()
            }
            // nivel de las teselas: mientras cambia el zoom, el del lado de donde se viene (al acercar, el de abajo
            // agrandado hasta 2×; al alejar, el de arriba achicado hasta ½), que son las que ya están y se ven nítidas.
            // Las del nivel nuevo se piden aparte (prefetch) y se ven al terminar.
            val lv = if (zv > zoom) Math.ceil((zv - 0.001f).toDouble()).toInt() else Math.floor((zv + 0.001f).toDouble()).toInt()
            val ask = !zooming
            if (zooming) lastLv = lv
            else if (wasZooming) {   // acaba de llegar: lo que se veía se desvanece encima
                fadeLv = if (lastLv != zoom && tile.alpha == 255) lastLv else -1
                fadeAt = now
            }
            val n = 1 shl lv
            // volviendo al carro deslizándose (backToCar): bk va de 1 (lo que se exploraba) a 0 (el carro)
            var bk = 0f
            if (backing) {
                val t = (now - backAt) / BACK_MS.toFloat()
                if (t >= 1f) backing = false
                else bk = 1 - t * t * (3 - 2 * t)
            }
            val fx: Double
            val fy: Double
            if (ex) { fx = eX * n; fy = eY * n }
            else {
                fx = ((dLon + 180.0) / 360.0 + backX * bk) * n
                val latR = Math.toRadians(dLat)
                fy = ((1.0 - Math.log(Math.tan(latR) + 1.0 / Math.cos(latR)) / Math.PI) / 2.0 + backY * bk) * n
            }
            val ts = 256 * s * Math.pow(2.0, (zv - lv).toDouble()).toFloat()   // tamaño de tesela en pantalla
            val rot = !ex && headingUp && !dBr.isNaN()   // explorando: norte arriba
            val mapBr = if (rot) dBr + backBr * bk else 0f             // al volver al carro, el giro también se desliza
            var cx = leftInsetPx + (w - leftInsetPx - rightInset) / 2f
            var cy = if (ex) h / 2f else if (Nav.active != null) (if (rot) h * 0.54f else h * 0.50f) else h * 0.42f
            if (focusOn && !ex) {
                val fh = fB - fT
                cx = (fL + fR) / 2f
                cy = fT + (if (Nav.active != null) (if (rot) fh * 0.54f else fh * 0.50f) else fh * 0.46f)
            }
            // eligiendo entre varias rutas (Nav.altRoutes) todavía no se navega: el carro baja al elegir una
            if (carLow && !ex) cy = lowCy(cy, rot && Nav.active != null && Nav.altRoutes == null, h, now)
            // 2.43 (#62): vista inclinada solo siguiendo al carro (explorando, plana al instante: el dedo mueve el mapa plano)
            val tv: Float
            if (ex) { tiltV = 0f; tiltMoving = false; tv = 0f }
            else tv = stepTilt(tilt3d, now)
            val tilted = tv > 0.05f
            // lo que se ve del mapa: toda la vista o, en Sport Cockpit, el hueco (círculo de Cabina o píldora de Mapa)
            val vT = if (focusOn) fT else 0f
            val vB = if (focusOn) fB else h
            val vL = if (focusOn) fL else 0f
            val vR = if (focusOn) fR else w
            if (tilted) {
                // el carro baja (más camino por delante), pero sin meterse detrás del panel de abajo (Android Auto y
                // CarPlay, el reproductor de Carbono…): queda espacio para el nombre de la calle debajo
                val target: Float
                if (focusOn) target = vT + (vB - vT) * 0.64f
                else {
                    var bot = h - Math.max(coverB, ctlBottom)
                    if (fadeEdge == 2 && fadeLen > 0) bot = Math.min(bot, h - fadeLen * 0.5f)
                    target = Math.min(h * 0.64f, bot * 0.74f)
                }
                cy += (Math.max(cy, target) - cy) * (tv / TILT)
            }
            if (bk > 0) cy += (backCy - cy) * bk
            viewFx = fx; viewFy = fy; viewN = n; viewTs = ts; viewCx = cx; viewCy = cy   // para latLonAt (toque largo)
            viewRot = rot; viewBr = mapBr
            viewPinch = if (ex) pinch else 1f
            viewPX = pinchX; viewPY = pinchY
            // pellizco en curso: lo que se ve de la pantalla, antes de la escala
            var vl = 0f
            var vr = w
            var vt = 0f
            var vb = h
            if (ex && pinch != 1f) {
                vl = pinchX - pinchX / pinch; vr = pinchX + (w - pinchX) / pinch
                vt = pinchY - pinchY / pinch; vb = pinchY + (h - pinchY) / pinch
                c.save()
                c.scale(pinch, pinch, pinchX, pinchY)
            }
            viewTilt = tilted
            if (tilted) {
                // lo que se ve de la pantalla, llevado al plano del mapa (antes del giro): un trapecio, ancho arriba
                // la cámara, a 1,2 veces el alto de lo que se ve: así la inclinación se nota igual en una vista chica
                // (el círculo de Cabina) que en una grande; nunca se ve el horizonte
                val dCam = 1.2f * (vB - vT)
                tiltMatrix(tv, cx, cy, dCam)
                tiltM.invert(tiltInv)
                quadM.set(tiltM)
                if (rot) quadM.preRotate(-mapBr, cx, cy)
                quadM.invert(quadInv)
                val qT = Math.max(vT, cy - 0.9f * dCam / Math.tan(Math.toRadians(tv.toDouble())).toFloat())   // por debajo del horizonte
                quad[0] = vL; quad[1] = qT; quad[2] = vR; quad[3] = qT; quad[4] = vR; quad[5] = vB; quad[6] = vL; quad[7] = vB
                quadInv.mapPoints(quad)
                quadPrep()
            }
            var tx0 = Math.floor(fx + (vl - cx) / ts).toInt() - 1
            var tx1 = Math.floor(fx + (vr - cx) / ts).toInt() + 1
            var ty0 = Math.floor(fy + (vt - cy) / ts).toInt() - 1
            var ty1 = Math.floor(fy + (vb - cy) / ts).toInt() + 1
            if (tilted) {
                tx0 = Math.floor(fx + (qMinX - cx) / ts).toInt()
                tx1 = Math.floor(fx + (qMaxX - cx) / ts).toInt()
                ty0 = Math.floor(fy + (qMinY - cy) / ts).toInt()
                ty1 = Math.floor(fy + (qMaxY - cy) / ts).toInt()
                c.save()
                c.concat(tiltM)
                if (rot) { c.save(); c.rotate(-mapBr, cx, cy) }
            } else if (rot) {
                // al girar hacen falta teselas en un círculo alrededor de la posición (hasta la esquina más lejana)
                val rr = Math.sqrt((Math.max(cx, w - cx) * Math.max(cx, w - cx) + Math.max(cy, h - cy) * Math.max(cy, h - cy)).toDouble()).toFloat() / ts
                tx0 = Math.floor(fx - rr).toInt()
                tx1 = Math.floor(fx + rr).toInt()
                ty0 = Math.floor(fy - rr).toInt()
                ty1 = Math.floor(fy + rr).toInt()
                c.save()
                c.rotate(-mapBr, cx, cy)
            }
            var anyFile = false
            var tiles = 0
            val trTpl = trafficTpl()
            val trPv = if (trTpl != null) trafficEpochPv() else 0
            for (tx in tx0..tx1) {
                for (ty in ty0..ty1) {
                    if (ty < 0 || ty >= n) continue
                    val wx = ((tx % n) + n) % n
                    val left = cx + ((tx - fx) * ts).toFloat()
                    val top = cy + ((ty - fy) * ts).toFloat()
                    if (tilted && !inQuad(left + ts / 2f, top + ts / 2f, ts * 0.71f)) continue   // fuera de lo que se ve
                    dst.set(Math.round(left), Math.round(top), Math.round(left + ts) + 1, Math.round(top + ts) + 1)
                    tiles++
                    // explorando lejos (zoom < 9) el archivo no se dibuja: serían teselas enormes y lentas
                    val fromFile = fm != null && (!ex || lv >= 9) && fm.coversFast(lv, wx, ty)
                    val b = get(lv, wx, ty, if (fromFile) L_FILE else L_BASE, ask)   // al cambiar el zoom, solo de memoria
                    if (b != null) {
                        tile.isFilterBitmap = rot || tilted || b.width != dst.width()
                        var tp = tile
                        if (toned) { tileTone.alpha = tile.alpha; tileTone.isFilterBitmap = tile.isFilterBitmap; tp = tileTone }
                        c.drawBitmap(b, null, dst, tp)
                        if (trTpl != null && lv >= 11) {
                            val tr = getTraffic(lv, wx, ty, trPv, ask)
                            if (tr != null) c.drawBitmap(tr, null, dst, tile)
                        }
                        if (fromFile) anyFile = true
                        else if (LABELS[provider] != null) {
                            val l = get(lv, wx, ty, L_LABELS, ask)
                            if (l != null) c.drawBitmap(l, null, dst, if (toned) tileTone else tile)
                        }
                    } else if (!drawFallback(c, fm, lv, wx, ty, left, top, ts, zv > zoom)) {
                        c.drawLine(dst.left.toFloat(), dst.top.toFloat(), dst.right.toFloat(), dst.top.toFloat(), grid)
                        c.drawLine(dst.left.toFloat(), dst.top.toFloat(), dst.left.toFloat(), dst.bottom.toFloat(), grid)
                    }
                }
            }
            lastTiles = tiles
            if (zooming) prefetch(fm, fx, fy, lv, cx, cy, w, h, rot || tilted)
            else if (fadeLv >= 0) {
                val t = (now - fadeAt) / FADE_MS.toFloat()
                if (t >= 1f) fadeLv = -1
                else { drawOld(c, fm, fx, fy, lv, cx, cy, w, h, rot || tilted, 1f - t); fading = true }
            }
            drawRoute(c, fx, fy, cx, cy, ts, n)
            if (!pinLat.isNaN()) drawPin(c, mapX(pinLon, fx, cx, ts, n), mapY(pinLat, fy, cy, ts, n), mapBr)
            // volviendo al carro: la flecha en su sitio del mapa, dentro del giro (apunta según el rumbo)
            if (bk > 0) drawMarker(c, mapX(dLon, fx, cx, ts, n), mapY(dLat, fy, cy, ts, n), false)
            if (rot) c.restore()
            if (tilted) {
                c.restore()
                // arriba, lo lejano se desvanece hacia el fondo del mapa
                if (!bd) drawHorizon(c, vL, vT, vR, vB - vT, tv / TILT)
            }
            if (!ex) {
                if (bk == 0f) drawMarker(c, cx, cy, rot)
                if (bk == 0f && roadLabel) drawRoadName(c, cx, cy, w, h)
            } else if (!dLat.isNaN()) drawMarker(c, mapX(dLon, fx, cx, ts, n), mapY(dLat, fy, cy, ts, n), false)
            if (ex && pinch != 1f) c.restore()
            if (bd) drawFade(c, w, h)
            val attr = if (anyFile) I18n.t("© colaboradores de OpenStreetMap") + " · mapsforge"
                else if (provider == 5) "© Esri, HERE, Garmin, © OpenStreetMap"
                else if (provider == 4) "© OpenStreetMap, SRTM · © OpenTopoMap"
                else I18n.t("© colaboradores de OpenStreetMap")
            var ax = w - text.measureText(attr) - 10 * s
            var ay = (if (Nav.active != null) 96 else 14) * s
            if (attrY >= 0 && (Nav.active == null || attrCenter)) {
                ax = if (attrCenter) attrX - text.measureText(attr) / 2f else attrX + leftInsetPx
                ay = attrY
            }
            if (bd && fadeEdge == 1 && fadeLen > 0) {
                // Cobalto: antes del difuminado (si no, queda detrás de la tarjeta del reproductor) y un poco más
                // arriba para no rozar los botones de la esquina
                ax = Math.max(12 * s, w - fadeLen * 0.72f - text.measureText(attr))
                if (Nav.active == null) ay = 13 * s
            }
            if (attrCenter && attrMaxW > 0 && attrY >= 0 && text.measureText(attr) > attrMaxW) drawAttrFit(c, attr, ay)
            else c.drawText(attr, ax, ay, text)
        }
        if (bd) c.drawPath(corners, back)
        else {
            corner.color = Theme.BG
            c.drawPath(corners, corner)
        }
        drawButtons(c, w, h)
        if (moving || zooming || fading || backing || (carLow && !ex && lowMoving) || tiltMoving) postInvalidateDelayed(FRAME_MS.toLong())
    }

    /**
     * Atribución centrada que no cabe en attrMaxW (2.41, Sport Cockpit con «© colaboradores de OpenStreetMap ·
     * mapsforge»): se achica hasta un 62 %; si aun así no cabe y tiene « · », va en dos líneas (la primera más
     * arriba, donde el círculo es más ancho). El tamaño de la letra se devuelve al terminar.
     */
    private fun drawAttrFit(c: Canvas, attr: String, ay: Float) {
        val ts0 = text.textSize
        val tw = text.measureText(attr)
        try {
            val cut = attr.indexOf(" · ")
            if (attrMaxW / tw < 0.8f && cut > 0) {
                val a1 = attr.substring(0, cut)
                val a2 = attr.substring(cut + 3)
                val k = Math.max(0.62f, Math.min(1f, attrMaxW / Math.max(text.measureText(a1), text.measureText(a2))))
                text.textSize = ts0 * k
                val lh = ts0 * k * 1.15f
                c.drawText(a1, attrX - text.measureText(a1) / 2f, ay - lh, text)
                c.drawText(a2, attrX - text.measureText(a2) / 2f, ay, text)
            } else {
                text.textSize = ts0 * Math.max(0.62f, attrMaxW / tw)
                c.drawText(attr, attrX - text.measureText(attr) / 2f, ay, text)
            }
        } finally { text.textSize = ts0 }
    }

    /**
     * La tesela (z, x, y) todavía no está: se dibuja con lo que ya hay en memoria, sin pedir nada. El trozo que le
     * toca de la de 1 a 3 niveles más arriba (más borrosa) y, si no hay o si se está alejando (out), encima las 4 del
     * nivel de abajo (al alejar, las que se estaban viendo: más nítidas). Así, al cambiar el zoom no aparecen cuadros
     * vacíos mientras llegan las nuevas. Devuelve false si no hay nada que dibujar.
     */
    private fun drawFallback(c: Canvas, fm: OfflineMap?, z: Int, x: Int, y: Int, left: Float, top: Float, ts: Float, out: Boolean): Boolean {
        var tp = tile
        tile.isFilterBitmap = true
        if (toned) { tileTone.alpha = tile.alpha; tileTone.isFilterBitmap = true; tp = tileTone }
        var any = false
        var d = 1
        while (d <= 3 && d <= z) {
            val p = peek(fm, z - d, x shr d, y shr d)
            if (p != null) {
                val m = (1 shl d) - 1
                val pw = p.width shr d
                val ph = p.height shr d
                if (pw >= 1 && ph >= 1) {
                    src.set((x and m) * pw, (y and m) * ph, (x and m) * pw + pw, (y and m) * ph + ph)
                    c.drawBitmap(p, src, dst, tp)
                    any = true
                    break
                }
            }
            d++
        }
        if (any && !out) return true
        val half = ts / 2f
        for (i in 0..1) {
            for (j in 0..1) {
                val ch = peek(fm, z + 1, x * 2 + i, y * 2 + j) ?: continue
                val l = left + i * half
                val t = top + j * half
                sub.set(Math.round(l), Math.round(t), Math.round(l + half) + 1, Math.round(t + half) + 1)
                c.drawBitmap(ch, null, sub, tp)
                any = true
            }
        }
        return any
    }

    /** Fin del cambio de zoom: las teselas del nivel fadeLv (las que se veían) encima, con opacidad a. Solo de memoria. */
    private fun drawOld(c: Canvas, fm: OfflineMap?, fx: Double, fy: Double, lv: Int, cx: Float, cy: Float, w: Float, h: Float, rot: Boolean, a: Float) {
        val m = Math.pow(2.0, (fadeLv - lv).toDouble())
        val gx = fx * m
        val gy = fy * m   // posición en teselas de ese nivel
        val ts = (256 * s / m).toFloat()
        val n = 1 shl fadeLv
        val r = range(gx, gy, ts, cx, cy, w, h, rot)
        val p = if (toned) tileTone else tile
        val alpha = p.alpha
        p.alpha = Math.round(alpha * a)
        p.isFilterBitmap = true
        for (tx in r[0]..r[1]) {
            for (ty in r[2]..r[3]) {
                if (ty < 0 || ty >= n) continue
                val b = peek(fm, fadeLv, ((tx % n) + n) % n, ty) ?: continue
                val left = cx + ((tx - gx) * ts).toFloat()
                val top = cy + ((ty - gy) * ts).toFloat()
                oldDst.set(Math.round(left), Math.round(top), Math.round(left + ts) + 1, Math.round(top + ts) + 1)
                c.drawBitmap(b, null, oldDst, p)
            }
        }
        p.alpha = alpha
    }

    /** Teselas que cubren la vista {x0, x1, y0, y1}, con la posición (gx, gy) en teselas de ts px en pantalla. */
    private fun range(gx: Double, gy: Double, ts: Float, cx: Float, cy: Float, w: Float, h: Float, rot: Boolean): IntArray {
        if (viewTilt) {   // vista inclinada: el trapecio de lo que se ve (ya con el giro)
            rng[0] = Math.floor(gx + (qMinX - cx) / ts).toInt()
            rng[1] = Math.floor(gx + (qMaxX - cx) / ts).toInt()
            rng[2] = Math.floor(gy + (qMinY - cy) / ts).toInt()
            rng[3] = Math.floor(gy + (qMaxY - cy) / ts).toInt()
            return rng
        }
        if (rot) {
            // al girar, un círculo alrededor de la posición (hasta la esquina más lejana)
            val rr = Math.sqrt((Math.max(cx, w - cx) * Math.max(cx, w - cx) + Math.max(cy, h - cy) * Math.max(cy, h - cy)).toDouble()).toFloat() / ts
            rng[0] = Math.floor(gx - rr).toInt()
            rng[1] = Math.floor(gx + rr).toInt()
            rng[2] = Math.floor(gy - rr).toInt()
            rng[3] = Math.floor(gy + rr).toInt()
        } else {
            rng[0] = Math.floor(gx - cx / ts).toInt()
            rng[1] = Math.floor(gx + (w - cx) / ts).toInt()
            rng[2] = Math.floor(gy - cy / ts).toInt()
            rng[3] = Math.floor(gy + (h - cy) / ts).toInt()
        }
        return rng
    }

    /** Tesela que ya está en memoria (si no está, no la pide). */
    private fun peek(fm: OfflineMap?, z: Int, x: Int, y: Int): Bitmap? {
        val f = fm != null && fm.coversFast(z, x, y)
        return get(z, x, y, if (f) L_FILE else L_BASE, false)
    }

    /** Mientras cambia el zoom: pide ya las teselas del nivel nuevo que se verán al terminar. */
    private fun prefetch(fm: OfflineMap?, fx: Double, fy: Double, lv: Int, cx: Float, cy: Float, w: Float, h: Float, rot: Boolean) {
        val m = Math.pow(2.0, (zoom - lv).toDouble())
        val gx = fx * m
        val gy = fy * m   // posición en teselas del nivel nuevo
        val n = 1 shl zoom
        val r = range(gx, gy, 256 * s, cx, cy, w, h, rot)
        for (tx in r[0]..r[1]) {
            for (ty in r[2]..r[3]) {
                if (ty < 0 || ty >= n) continue
                if (viewTilt) {
                    val ts1 = 256 * s
                    if (!inQuad(cx + ((tx - gx) * ts1).toFloat() + ts1 / 2f, cy + ((ty - gy) * ts1).toFloat() + ts1 / 2f, ts1 * 0.71f)) continue
                }
                val wx = ((tx % n) + n) % n
                val f = fm != null && fm.coversFast(zoom, wx, ty)
                get(zoom, wx, ty, if (f) L_FILE else L_BASE, true)
                if (!f && LABELS[provider] != null) get(zoom, wx, ty, L_LABELS, true)
            }
        }
    }

    private fun quadPrep() {
        qMinX = quad[0]; qMaxX = quad[0]
        qMinY = quad[1]; qMaxY = quad[1]
        var area = 0f
        for (i in 0..3) {
            val x = quad[i * 2]
            val y = quad[i * 2 + 1]
            qMinX = Math.min(qMinX, x); qMaxX = Math.max(qMaxX, x); qMinY = Math.min(qMinY, y); qMaxY = Math.max(qMaxY, y)
            val j = (i + 1) % 4
            area += x * quad[j * 2 + 1] - quad[j * 2] * y
        }
        qSign = if (area >= 0) 1f else -1f
    }

    /** ¿El punto (x, y) cae dentro del trapecio, con margen m (px)? Sirve para no pedir ni dibujar teselas que no se ven. */
    private fun inQuad(x: Float, y: Float, m: Float): Boolean {
        for (i in 0..3) {
            val j = (i + 1) % 4
            val ax = quad[i * 2]
            val ay = quad[i * 2 + 1]
            val ex = quad[j * 2] - ax
            val ey = quad[j * 2 + 1] - ay
            val len = Math.sqrt((ex * ex + ey * ey).toDouble()).toFloat()
            if (len < 1e-3f) continue
            val side = qSign * (ex * (y - ay) - ey * (x - ax)) / len   // > 0 adentro
            if (side < -m) return false
        }
        return true
    }

    /** Degradado arriba: del color del fondo del mapa (con la opacidad a) a transparente, en el 30 % de arriba. */
    private fun drawHorizon(c: Canvas, l: Float, top: Float, r: Float, h: Float, a: Float) {
        val col = if (Theme.MAP_LIGHT) 0xFFE8EBF0.toInt() else 0xFF15171C.toInt()
        val hh = Math.round(h * 0.30f)
        if (col != horizonColor || hh != horizonH || horizon.shader == null) {
            horizonColor = col; horizonH = hh
            horizon.shader = android.graphics.LinearGradient(0f, 0f, 0f, hh.toFloat(), col, col and 0x00FFFFFF, android.graphics.Shader.TileMode.CLAMP)
        }
        horizon.alpha = Math.round(255 * Math.max(0f, Math.min(1f, a)))
        c.save()
        c.translate(0f, top)
        c.drawRect(l, 0f, r, hh.toFloat(), horizon)
        c.restore()
    }

    private fun drawMarker(c: Canvas, x: Float, y: Float, rotated: Boolean) {
        halo.color = (Theme.RED and 0x00FFFFFF) or 0x40000000
        c.drawCircle(x, y, 22 * s, halo)
        c.save()
        c.rotate(if (rotated || dBr.isNaN()) 0f else dBr, x, y)
        tri.reset()
        tri.moveTo(x, y - 14 * s)
        tri.lineTo(x + 10 * s, y + 11 * s)
        tri.lineTo(x, y + 5 * s)
        tri.lineTo(x - 10 * s, y + 11 * s)
        tri.close()
        arrow.style = Paint.Style.FILL
        arrow.color = Theme.RED
        c.drawPath(tri, arrow)
        arrow.style = Paint.Style.STROKE
        arrow.strokeWidth = 2 * s
        arrow.color = 0xFFFFFFFF.toInt()
        c.drawPath(tri, arrow)
        c.restore()
    }

    /** Alfiler con la punta en (x, y); br deshace el giro del mapa para que quede derecho. */
    private fun drawPin(c: Canvas, x: Float, y: Float, br: Float) {
        val r = 12 * s
        val hh = 30 * s
        val cy = y - hh
        val a = Math.toDegrees(Math.acos((r / hh).toDouble())).toFloat()   // tangentes desde la punta hasta la cabeza
        c.save()
        if (br != 0f) c.rotate(br, x, y)
        pinPaint.style = Paint.Style.FILL
        pinPaint.color = 0x40000000
        rf.set(x - 7 * s, y - 2.5f * s, x + 7 * s, y + 2.5f * s)
        c.drawOval(rf, pinPaint)
        pinPath.reset()
        pinPath.moveTo(x, y)
        rf.set(x - r, cy - r, x + r, cy + r)
        pinPath.arcTo(rf, 90 - a, -(360 - 2 * a), false)
        pinPath.close()
        pinPaint.color = Theme.RED
        c.drawPath(pinPath, pinPaint)
        pinPaint.style = Paint.Style.STROKE
        pinPaint.strokeWidth = 2.5f * s
        pinPaint.color = 0xFFFFFFFF.toInt()
        c.drawPath(pinPath, pinPaint)
        pinPaint.style = Paint.Style.FILL
        c.drawCircle(x, cy, 4.5f * s, pinPaint)
        c.restore()
    }

    private fun mapX(lon: Double, fx: Double, cx: Float, ts: Float, n: Int): Float {
        var dx = (lon + 180.0) / 360.0 * n - fx
        if (dx > n * 0.5) dx -= n.toDouble()
        else if (dx < -n * 0.5) dx += n.toDouble()
        return cx + (dx * ts).toFloat()
    }

    private fun mapY(lat: Double, fy: Double, cy: Float, ts: Float, n: Int): Float {
        val cLat = Math.max(-85.0511, Math.min(85.0511, lat))
        val lr = Math.toRadians(cLat)
        val py = (1.0 - Math.log(Math.tan(lr) + 1.0 / Math.cos(lr)) / Math.PI) / 2.0 * n
        return cy + ((py - fy) * ts).toFloat()
    }

    private fun drawRoute(c: Canvas, fx: Double, fy: Double, cx: Float, cy: Float, ts: Float, n: Int) {
        val alts = Nav.altRoutes
        if (alts != null && alts.size > 1) {
            routeBack.color = if (Theme.MAP_LIGHT) 0x554A5568 else 0x779AA2B1
            for (ai in alts.indices) {
                val ar = alts[ai]
                if (ar == null || ar === Nav.active) continue
                val apts = ar.pts ?: continue
                if (apts.size < 4) continue
                val an = apts.size / 2
                routePath.reset()
                var lx = mapX(apts[1], fx, cx, ts, n)
                var ly = mapY(apts[0], fy, cy, ts, n)
                routePath.moveTo(lx, ly)
                for (i in 1 until an) {
                    val sx = mapX(apts[i * 2 + 1], fx, cx, ts, n)
                    val sy = mapY(apts[i * 2], fy, cy, ts, n)
                    if (i == an - 1 || Math.abs(sx - lx) >= 2f || Math.abs(sy - ly) >= 2f) {
                        routePath.lineTo(sx, sy)
                        lx = sx
                        ly = sy
                    }
                }
                c.drawPath(routePath, routeBack)
            }
        }
        val r = Nav.active ?: return
        val pts = r.pts ?: return
        if (pts.size < 4) return
        val nPts = pts.size / 2
        val start = Math.max(0, Math.min(nPts - 1, Nav.curPtIdx))
        val offRoute = Nav.offlineOffRoute
        // dónde está el carro en pantalla: en «Seguir» es el centro; explorando, donde cae su posición (si no, la ruta
        // salía del centro de la vista y la raya seguía al dedo)
        var carX = cx
        var carY = cy
        if ((exploring || backing) && !dLat.isNaN()) { carX = mapX(dLon, fx, cx, ts, n); carY = mapY(dLat, fy, cy, ts, n) }
        val startX = if (offRoute) mapX(pts[start * 2 + 1], fx, cx, ts, n) else carX
        val startY = if (offRoute) mapY(pts[start * 2], fy, cy, ts, n) else carY
        if (offRoute) {
            routePath.reset()
            routePath.moveTo(carX, carY)
            routePath.lineTo(startX, startY)
            routeBack.color = if (Theme.MAP_LIGHT) 0xAA000000.toInt() else 0xCCFFFFFF.toInt()
            c.drawPath(routePath, routeBack)
        }
        routePath.reset()
        routePath.moveTo(startX, startY)
        var lastX = startX
        var lastY = startY
        // Pantallas lentas (Picanto, Android 4.2): solo se dibuja lo que cae cerca de la vista, y se saltan puntos a menos
        // de 3 px. Antes se armaba la ruta entera en cada cuadro (~30 por segundo mientras el mapa se mueve).
        val mg = (width + height).toFloat()
        val minX = -mg
        val minY = -mg
        val maxX = width + mg
        val maxY = height + mg
        var penUp = false
        for (i in start + 1 until nPts) {
            val sx = mapX(pts[i * 2 + 1], fx, cx, ts, n)
            val sy = mapY(pts[i * 2], fy, cy, ts, n)
            val out = sx < minX || sx > maxX || sy < minY || sy > maxY
            if (out) {
                // fuera de la vista: no se dibuja, pero se recuerda el punto para retomar la línea si la ruta vuelve
                lastX = sx; lastY = sy; penUp = true
                continue
            }
            if (penUp) { routePath.moveTo(lastX, lastY); penUp = false }
            if (i == nPts - 1 || Math.abs(sx - lastX) >= 3f || Math.abs(sy - lastY) >= 3f) {
                routePath.lineTo(sx, sy)
                lastX = sx
                lastY = sy
            }
        }
        routeOut.color = if (Theme.MAP_LIGHT) 0x66000000 else 0xCC0D0E11.toInt()
        routeIn.color = Theme.RED
        c.drawPath(routePath, routeOut)
        c.drawPath(routePath, routeIn)

        // paradas intermedias
        if (r.waypoints.size > 0) {
            destPin.style = Paint.Style.FILL
            for (wi in r.waypoints.indices) {
                val wp = r.waypoints[wi]
                val wpx = mapX(wp.lon, fx, cx, ts, n)
                val wpy = mapY(wp.lat, fy, cy, ts, n)
                destPin.color = 0xFFFFFFFF.toInt()
                c.drawCircle(wpx, wpy, 7.5f * s, destPin)
                destPin.color = 0xFFF5A623.toInt()
                c.drawCircle(wpx, wpy, 4.8f * s, destPin)
            }
        }

        // radares fijos en la ruta
        if (r.cameras.size > 0) {
            destPin.style = Paint.Style.FILL
            for (ci in r.cameras.indices) {
                val cam = r.cameras[ci]
                val kx = mapX(cam.lon, fx, cx, ts, n)
                val ky = mapY(cam.lat, fy, cy, ts, n)
                destPin.color = 0xFFFFFFFF.toInt()
                c.drawCircle(kx, ky, 6f * s, destPin)
                destPin.color = 0xFFE63946.toInt()
                c.drawCircle(kx, ky, 3.8f * s, destPin)
            }
        }

        // incidentes de tráfico reportados
        if (r.incidents.size > 0) {
            destPin.style = Paint.Style.FILL
            for (ii in r.incidents.indices) {
                val inc = r.incidents[ii]
                val ix = mapX(inc.lon, fx, cx, ts, n)
                val iy = mapY(inc.lat, fy, cy, ts, n)
                destPin.color = 0xFF1A1D24.toInt()
                c.drawCircle(ix, iy, 7f * s, destPin)
                destPin.color = if (inc.category == 8 || inc.category == 1) 0xFFE63946.toInt() else 0xFFF5A623.toInt()
                c.drawCircle(ix, iy, 4.5f * s, destPin)
            }
        }

        // destino
        val dxS = mapX(r.destLon, fx, cx, ts, n)
        val dyS = mapY(r.destLat, fy, cy, ts, n)
        destPin.style = Paint.Style.FILL
        destPin.color = 0xFFFFFFFF.toInt()
        c.drawCircle(dxS, dyS, 10 * s, destPin)
        destPin.color = Theme.RED
        c.drawCircle(dxS, dyS, 6.5f * s, destPin)
    }

    // ── teselas ──

    /** ask: si no está en memoria, pedirla (false = solo mirar). */
    private fun get(z: Int, x: Int, y: Int, layer: Int, ask: Boolean): Bitmap? {
        return getKeyed(key(layer, if (layer == L_FILE) 0 else provider, z, x, y), ask)
    }

    private fun getTraffic(z: Int, x: Int, y: Int, tpv: Int, ask: Boolean): Bitmap? {
        return getKeyed(key(L_TRAFFIC, tpv, z, x, y), ask)
    }

    private fun getKeyed(k: Long, ask: Boolean): Bitmap? {
        val b = mem.get(k)
        if (b != null || !ask) return b
        synchronized(queue) {
            if (!pending.contains(k) && !failed.contains(k)) {
                pending.add(k)
                queue.addFirst(k)
                // explorando se piden muchas teselas seguidas: las más viejas (ya fuera de la vista) se descartan
                while (queue.size > 64) pending.remove(queue.removeLast())
                if (workers < 2) { workers++; Thread(worker).start() }
            }
        }
        return null
    }

    private fun trafficEpochPv(): Int {
        return ((trafficGen + (System.currentTimeMillis() / TRAFFIC_TTL_MS)) and 7L).toInt()
    }

    fun trafficTpl(): String? {
        if (!sp.getBoolean("map_traffic", false)) return null
        val custom = (sp.getString("traffic_url", "") ?: "").trim()
        if (custom.length > 0) return custom
        val key = (sp.getString("tomtom_key", "") ?: "").trim()
        if (key.length == 0) return null
        try {
            val ek = java.net.URLEncoder.encode(key, "UTF-8")
            return "https://api.tomtom.com/traffic/map/4/tile/flow/" +
                (if (Theme.MAP_LIGHT) "relative0" else "relative0-dark") +
                "/{z}/{x}/{y}.png?tileSize=256&key=" + ek
        } catch (e: Throwable) {
            return null
        }
    }

    private fun fetchTrafficTile(z: Int, x: Int, y: Int): Bitmap? {
        val tpl = trafficTpl() ?: return null
        val tag = tpl.hashCode() and 0xFFFF
        val f = File(dir, "tr_" + (if (Theme.MAP_LIGHT) "l" else "d") + "_" + tag + "_" + z + "_" + x + "_" + y + ".png")
        val now = System.currentTimeMillis()
        if (f.exists() && Math.abs(now - f.lastModified()) < TRAFFIC_TTL_MS) {
            val b = BitmapFactory.decodeFile(f.absolutePath)
            if (b != null) return b
        }
        if (offline()) return null
        try {
            val url = tpl.replace("{z}", z.toString()).replace("{x}", x.toString()).replace("{y}", y.toString())
            val data = Net.get(url, 6000)
            val b = BitmapFactory.decodeByteArray(data, 0, data.size)
            if (b != null) {
                val os = FileOutputStream(f)
                os.write(data)
                os.close()
                return b
            }
        } catch (ignored: Throwable) { }
        return null
    }

    /** Cuerpo de un trabajo de la cola de teselas (equivale al antiguo bucle con «continue»). */
    private fun processTile(k: Long) {
        var b: Bitmap? = null
        var layer = (k ushr 61).toInt() and 3
        var pv = (k ushr 55).toInt() and 7
        val z = (k ushr 48).toInt() and 31
        val x = (k ushr 24).toInt() and 0xFFFFFF
        val y = k.toInt() and 0xFFFFFF
        try {
            if (layer == L_FILE) {
                val fm = fileMap
                if (fm != null) b = fm.render(z, x, y, fileTile, Theme.MAP_LIGHT, bright)
            } else if (layer == L_TRAFFIC) {
                b = fetchTrafficTile(z, x, y)
            } else {
                val f = tileFile(pv, layer, z, x, y)
                if (f.exists()) b = BitmapFactory.decodeFile(f.absolutePath)
                // sin internet: no esperar a que falle la descarga si ya hay una tesela guardada de otra fuente
                if (b == null && layer == 0 && offline()) {
                    val any = cachedAny(z, x, y)
                    if (any != null) { b = any[0] as Bitmap; pv = any[1] as Int }
                }
                if (b == null) {
                    var tpl = if (layer == 1) LABELS[pv]!! else URLS[pv]
                    if (Theme.MAP_LIGHT) tpl = tpl.replace("Dark_Gray", "Light_Gray")
                    val url = tpl.replace("{z}", z.toString()).replace("{x}", x.toString()).replace("{y}", y.toString())
                    val data = try {
                        Net.get(url, 8000)
                    } catch (ex: Throwable) {
                        lastError = "[" + NAMES[pv] + "] " + ex
                        if (layer == 0) ERR[pv] = shortErr(ex)
                        // Sin internet (no resuelve el nombre) no es culpa de la fuente: no se cambia de fuente,
                        // y si hay una tesela guardada de otra fuente se muestra esa.
                        val noNet = ex is java.net.UnknownHostException || ex is java.net.ConnectException
                        if (layer == 0) {
                            val any = cachedAny(z, x, y)
                            if (any != null) {
                                netErrors++
                                netOffline = netErrors >= 3
                                val ab: Bitmap = if (DARKEN[any[1] as Int] && !Theme.MAP_LIGHT) darken(any[0] as Bitmap, bright) else any[0] as Bitmap
                                val fk0 = k
                                ui.post {
                                    synchronized(queue) { pending.remove(fk0) }
                                    mem.put(fk0, ab)
                                    invalidate()
                                }
                                return
                            }
                        }
                        if (!noNet && provider == pv && okCount == 0 && layer == 0) {
                            var nx = pv
                            do { nx = (nx + 1) % URLS.size; if (nx == 1) rounds++ } while (URLS[nx].length == 0)
                            provider = nx
                        }
                        throw ex
                    }
                    okCount++
                    if (layer == 0) ERR[pv] = "OK"
                    if (layer == 0 && pv > 0 && sp.getInt("map_provider", 0) != pv) sp.edit().putInt("map_provider", pv).apply()
                    b = BitmapFactory.decodeByteArray(data, 0, data.size)
                    if (b != null) {
                        val os = FileOutputStream(f)
                        os.write(data)
                        os.close()
                        netErrors = 0
                        netOffline = false
                    }
                }
                if (b != null && DARKEN[pv] && layer == 0 && !Theme.MAP_LIGHT) b = darken(b, bright)
            }
        } catch (e: Throwable) {
            if (layer != L_FILE && layer != L_TRAFFIC) { netErrors++; netOffline = netErrors >= 3 }
            else if (layer == L_FILE) lastError = "[archivo] " + e
        }
        val fk = k
        val fb = b
        ui.post {
            synchronized(queue) { pending.remove(fk) }
            if (fb != null) { mem.put(fk, fb); invalidate() }
            else retryLater(fk)
        }
    }

    private val worker: Runnable = object : Runnable {
        override fun run() {
            android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
            while (true) {
                var k = 0L
                synchronized(queue) {
                    if (queue.isEmpty()) { workers--; return }
                    k = queue.removeFirst()
                }
                processTile(k)
            }
        }
    }

    private fun retryLater(k: Long) {
        synchronized(queue) { failed.add(k) }
        ui.postDelayed({
            synchronized(queue) { failed.remove(k) }
            invalidate()
        }, if (rounds >= 2) 60000L else 15000L)
        trimDisk()
    }

    /** Limita la caché en disco a ~60 MB. */
    private fun trimDisk() {
        val now = System.currentTimeMillis()
        if (now - lastTrim < 600000) return
        lastTrim = now
        Thread {
            val fs = dir.listFiles() ?: return@Thread
            var total = 0L
            for (f in fs) total += f.length()
            if (total < 60L * 1024 * 1024) return@Thread
            java.util.Arrays.sort(fs) { a, b ->
                val d = a.lastModified() - b.lastModified()
                if (d > 0) 1 else if (d < 0) -1 else 0
            }
            for (f in fs) {
                if (total < 45L * 1024 * 1024) break
                total -= f.length()
                f.delete()
            }
        }.start()
    }

    companion object {
        // proveedores en orden: si uno falla en esta pantalla (TLS antiguo, bloqueo), se prueba el siguiente
        // {z} {x} {y}. CARTO ya exige clave (devolvía "API KEY REQUIRED"), así que se usan fuentes sin clave.
        @JvmField val ESRI = "https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/"
        // Las fuentes por http redirigen a https (HTTP 301), y los CDN grandes (Esri, OSM) exigen cifrados
        // que Android 4.x no tiene. Los servidores comunitarios (Alemania, Francia, OpenTopoMap) suelen
        // aceptar cifrados más antiguos. El usuario también puede poner su propia fuente.
        @JvmField val URLS = arrayOf(
            "",                                                          // 0: fuente personalizada (ajustes)
            "https://tile.openstreetmap.de/{z}/{x}/{y}.png",
            "https://a.tile.openstreetmap.fr/osmfr/{z}/{x}/{y}.png",
            "https://tile-a.openstreetmap.fr/hot/{z}/{x}/{y}.png",
            "https://a.tile.opentopomap.org/{z}/{x}/{y}.png",
            ESRI + "World_Dark_Gray_Base/MapServer/tile/{z}/{y}/{x}",
            "https://tile.openstreetmap.org/{z}/{x}/{y}.png",
        )
        @JvmField val LABELS: Array<String?> = arrayOf(null, null, null, null, null, ESRI + "World_Dark_Gray_Reference/MapServer/tile/{z}/{y}/{x}", null)
        @JvmField val DARKEN = booleanArrayOf(true, true, true, true, true, false, true)
        @JvmField val NAMES = arrayOf("Personalizada", "OSM Alemania", "OSM Francia", "OSM Humanitario", "OpenTopoMap", "Esri gris oscuro", "OpenStreetMap")
        @JvmField val MAXZ = intArrayOf(18, 18, 18, 18, 17, 16, 18)
        @JvmField val ERR = arrayOfNulls<String>(7)
        @JvmField var rounds = 0      // vueltas completas sin éxito
        @JvmField var provider = 1             // índice del que funciona
        @JvmField var lastError = "—"
        @JvmField var okCount = 0

        // capas de una tesela: 0 mapa, 1 nombres (Esri), 2 mapa sin conexión (archivo), 3 tráfico en vivo
        private const val L_BASE = 0
        private const val L_LABELS = 1
        private const val L_FILE = 2
        private const val L_TRAFFIC = 3
        private const val FRAME_MS = 33   // ~30 cuadros por segundo mientras se mueve
        private const val TRAFFIC_TTL_MS = 240000L // refresco cada 4 minutos
        @JvmField @Volatile var trafficGen = 0

        @JvmStatic
        fun clearTrafficCache() { trafficGen++; mem.evictAll() }

        // ── mapa sin conexión (archivo .map), compartido entre vistas ──
        @JvmField var fileMap: OfflineMap? = null
        @JvmField var fileErr: String? = null

        /** Abre (o cierra) el mapa sin conexión según el ajuste «map_file». */
        @JvmStatic
        fun loadFile(c: Context) {
            if (Canal.PLAY) Store.init(c)
            val p = c.getSharedPreferences("launcher", 0).getString("map_file", "") ?: ""
            if (p.length == 0) {
                if (fileMap != null) { fileMap?.close(); mem.evictAll() }
                fileMap = null; fileErr = null
                return
            }
            val current = fileMap
            if (current != null && current.id == p) return
            current?.close()
            mem.evictAll()   // otro archivo: lo ya dibujado no sirve
            fileMap = null
            try {
                fileMap = if (Canal.PLAY && Store.isContent(p)) OfflineMap.open(android.net.Uri.parse(p)) else OfflineMap.open(File(p))
                fileErr = null
            } catch (e: Throwable) {
                fileErr = if (e.message != null) e.message else e.javaClass.simpleName
            }
        }

        @JvmField var speedSrc: Speed? = null
        const val MINZ = 4
        /** Con el carro andando, vuelve a «Seguir» tras este tiempo sin tocar el mapa (decisión de Andrés: 10 a 15 s). */
        const val RETURN_MS = 12000L

        // compartida entre vistas: al reconstruir el inicio (cambiar un ajuste) no se vuelve a dibujar todo
        // 2.43: ~20 MB como siempre; si la app tiene mucha memoria (pantallas densas, donde cada tesela del archivo pesa
        // hasta 4 veces más), hasta 40 MB: la vista inclinada muestra más teselas a la vez
        private val mem: LruCache<Long, Bitmap> = object : LruCache<Long, Bitmap>(memBytes()) {
            override fun sizeOf(k: Long, b: Bitmap): Int = b.rowBytes * b.height
        }

        private fun memBytes(): Int {
            val max = Runtime.getRuntime().maxMemory()
            return Math.max(20L * 1024 * 1024, Math.min(40L * 1024 * 1024, max / 8)).toInt()
        }

        /** Mapa claro → estilo oscuro (invierte y gira el tono 180°, como el "modo noche" de muchos mapas). */
        /** Modo oscuro para mapas claros: invierte, gira el tono 180° (el agua sigue azul, los parques verdes,
         *  el texto queda blanco) y aclara según el nivel de brillo (0 bajo, 1 medio, 2 alto). */
        @JvmStatic
        fun darken(src: Bitmap, level: Int): Bitmap {
            val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
            val m = android.graphics.ColorMatrix(floatArrayOf(
                -1f, 0f, 0f, 0f, 255f, 0f, -1f, 0f, 0f, 255f, 0f, 0f, -1f, 0f, 255f, 0f, 0f, 0f, 1f, 0f))
            m.postConcat(android.graphics.ColorMatrix(floatArrayOf(
                -0.574f, 1.43f, 0.144f, 0f, 0f,
                0.426f, 0.43f, 0.144f, 0f, 0f,
                0.426f, 1.43f, -0.856f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f)))
            val lift = if (level <= 0) 14f else if (level == 1) 40f else 64f
            val k = if (level <= 0) 0.85f else if (level == 1) 0.80f else 0.78f
            m.postConcat(android.graphics.ColorMatrix(floatArrayOf(
                k, 0f, 0f, 0f, lift, 0f, k, 0f, 0f, lift, 0f, 0f, k * 1.05f, 0f, lift + 4, 0f, 0f, 0f, 1f, 0f)))
            val pt = Paint(Paint.FILTER_BITMAP_FLAG)
            pt.colorFilter = android.graphics.ColorMatrixColorFilter(m)
            Canvas(out).drawBitmap(src, 0f, 0f, pt)
            src.recycle()
            return out
        }

        private fun deleteOld(d: File) {
            if (!d.exists()) return
            Thread {
                val fs = d.listFiles()
                if (fs != null) for (f in fs) f.delete()
                d.delete()
            }.start()
        }

        @JvmField @Volatile var netOffline = false

        @JvmStatic
        fun isOffline(): Boolean = netOffline

        private fun sources(): String {
            val b = StringBuilder()
            for (i in URLS.indices) {
                if (URLS[i].length == 0) continue
                b.append("\n• ").append(NAMES[i]).append(": ").append(if (ERR[i] == null) "sin probar" else ERR[i])
            }
            return b.toString()
        }

        private fun shortErr(e: Throwable): String {
            val m = e.message.toString()
            if (m.contains("handshake") || m.contains("SSL")) return "cifrado no compatible"
            if (m.startsWith("HTTP")) return m
            if (e is java.net.UnknownHostException) return "sin internet / DNS"
            if (e is java.net.SocketTimeoutException) return "tiempo agotado"
            if (e is java.security.cert.CertificateException || m.contains("Certificate") || m.contains("Trust")) return "certificado"
            return e.javaClass.simpleName
        }

        @JvmStatic
        fun wx(lon: Double): Double = (lon + 180.0) / 360.0

        @JvmStatic
        fun wy(lat: Double): Double {
            val r = Math.toRadians(Math.max(-85.0511, Math.min(85.0511, lat)))
            return (1.0 - Math.log(Math.tan(r) + 1.0 / Math.cos(r)) / Math.PI) / 2.0
        }

        @JvmStatic
        fun lon(x: Double): Double = x * 360.0 - 180.0

        @JvmStatic
        fun lat(y: Double): Double = Math.toDegrees(Math.atan(Math.sinh(Math.PI * (1 - 2 * y))))

        private const val ZOOM_MS = 800
        private const val FADE_MS = 250
        private const val BACK_MS = 500
        private const val LOW_AT = 0.78f
        private const val TILT = 42f

        /** true: el mapa gira según la dirección del carro (arriba = hacia donde vas). false: norte arriba. */
        @JvmField var headingUp = false
        @JvmField var carLow = false
        @JvmField var tilt3d = false
        @JvmField var roadLabel = true
    }
}
