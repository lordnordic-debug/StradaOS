package com.stradaos.launcher

import android.app.Activity
import android.app.AlertDialog
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.media.AudioManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.SystemClock
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.widget.AdapterView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.FileInputStream
import java.text.SimpleDateFormat
import java.util.ArrayList
import java.util.Calendar
import java.util.Collections
import java.util.Comparator
import java.util.Date
import java.util.HashMap
import java.util.Locale
import android.os.Looper
import kotlin.math.*
import com.stradaos.launcher.Diag.compatLine
import com.stradaos.launcher.Diag.androidName
import com.stradaos.launcher.Diag.shortNetErr
import com.stradaos.launcher.Diag.qrBitmap
import com.stradaos.launcher.Diag.compKey
import com.stradaos.launcher.Diag.demoIcon
import com.stradaos.launcher.Diag.APP_ORDERS
import com.stradaos.launcher.Diag.APP_ORDER_NAMES
import com.stradaos.launcher.Theme.RED
import com.stradaos.launcher.Theme.BG
import com.stradaos.launcher.Theme.CARD
import com.stradaos.launcher.Theme.INNER
import com.stradaos.launcher.Theme.BTN
import com.stradaos.launcher.Theme.DOCK
import com.stradaos.launcher.Theme.TEXT
import com.stradaos.launcher.Theme.MUTED
import com.stradaos.launcher.Theme.SOFT
import com.stradaos.launcher.Theme.CIRCLE
import com.stradaos.launcher.Theme.ICON
import com.stradaos.launcher.Theme.LIGHT
import com.stradaos.launcher.Theme.MAP_LIGHT
import com.stradaos.launcher.Theme.RED_DARK
import com.stradaos.launcher.Theme.FONT

class Main : Activity() {
    private lateinit var prefs: SharedPreferences
    private val h = Handler()
    private val apps: MutableList<ResolveInfo> = ArrayList()
    private val iconCache = HashMap<String, Bitmap>()

    private var root: FrameLayout? = null
    private var board: FrameLayout? = null
    private var drawer: FrameLayout? = null
    private var s = 1f
    private var builtW = 0
    private var builtH = 0
    /** Ancho extra (en unidades de 1024x600) en pantallas más anchas. */
    private var ex = 0f
    // ── diseño del inicio (Bloque 2) ──
    private var sideDock = false
    private var compactDock = false
    private var playerLeft = false
    private var showCar = false
    private var showMap = false
    private var railLeft = false
    private var dockLabels = false
    private var showPlayer = false
    private var carSpeed = false
    private var oilHome = false
    private var noDock = false
    private var dockCount = 7
    /** x donde empieza el área de tarjetas (con la barra lateral a la izquierda), alto de las tarjetas y arriba del dock. */
    private var ox = 0f
    private var cardH = 380f
    private var dockTop = 456f
    private var boardH = 600f
    /**
     * Diseño vertical (2.21, issue #17): pantallas en retrato tipo Tesla. El lienzo mide 720 de ancho y el alto que
     * tenga la pantalla: arriba el mapa grande, debajo la tarjeta del vehículo y el reproductor, y abajo la barra.
     * En horizontal mapY = rowY = 64 y mapH = cardH, o sea, todo queda como siempre.
     */
    private var vertical = false
    private var mapY = 64f
    private var mapH = 380f
    private var rowY = 64f
    /** Vertical con solo la tarjeta del vehículo: flota sobre una esquina del mapa y los botones del mapa le dejan sitio. */
    private var insL = 0f
    private var insR = 0f
    private var carCard: View? = null
    /** Columnas: x de la tarjeta del vehículo, del mapa y del reproductor, y anchos del mapa y del reproductor. */
    private var carX = 16f
    private var mapX = 328f
    private var mapW = 420f
    private var audX = 760f
    private var audW = 248f
    private var topSpeedTv: TextView? = null
    private var topOilTv: TextView? = null
    private var carGauge: Gauge? = null
    private var mapGauge: Gauge? = null
    private var mapGaugeBox: View? = null   // velocímetro del mapa en una esquina de abajo: baja junto con el panel
    private var wifiIc: ImageView? = null
    private var btIc: ImageView? = null
    /** Reproductor vertical (tarjeta alta, p. ej. con la barra lateral): carátula y botones más grandes. */
    private var tallPlayer = false
    /** Escala de 1024x600 para Ajustes, el cajón y sus ventanas: con la barra lateral el inicio se agranda, pero
     *  esas pantallas deben conservar su tamaño (en un S23 con barra lateral Ajustes quedaba cortado arriba). */
    private var uiS = 1f

    private var weatherTv: TextView? = null
    private var weatherCityTv: TextView? = null
    private var weatherIc: ImageView? = null
    private var weatherBox: LinearLayout? = null
    private var wLat = Double.NaN
    private var wLon = Double.NaN
    /** Última ubicación conocida para calcular el amanecer y el atardecer del tema automático (#33). */
    private var sunLat = Double.NaN
    private var sunLon = Double.NaN
    private var weatherAt = 0L
    private var weatherNow: Weather.Now? = null
    private var panelWx: LinearLayout? = null
    private var panelWxHours: LinearLayout? = null
    private var panelWxIc: ImageView? = null
    private var panelWxTemp: TextView? = null
    private var panelWxDesc: TextView? = null
    private var panelWxHiLo: TextView? = null
    private var settingsView: FrameLayout? = null
    private var settingsCat = -1
    private var timeTv: TextView? = null
    private var dateTv: TextView? = null
    private var greetTv: TextView? = null
    private var speedTv: TextView? = null
    private var gpsTv: TextView? = null
    private var aaBtnTv: TextView? = null
    private var aaSubTv: TextView? = null
    private var trackTv: TextView? = null
    private var artistTv: TextView? = null
    private var carTv: TextView? = null
    private var chipTv: TextView? = null
    private var nowPlaying: NowPlaying? = null
    private var playingState: Boolean? = null
    private var sourceTv: TextView? = null
    private var timePosTv: TextView? = null
    private var mapTagTv: TextView? = null
    private var cpSubTv: TextView? = null
    private var mapTagBox: View? = null
    private var navSearchBtn: View? = null
    private var navHud: View? = null
    private var navLaneBox: View? = null
    private var topNavPill: View? = null
    private var navTurnIc: Nav.ManeuverView? = null
    private var topNavIc: Nav.ManeuverView? = null
    private var navLaneView: Nav.LaneStripView? = null
    private var navDistTv: TextView? = null
    private var navStepTv: TextView? = null
    private var navEtaTv: TextView? = null
    private var speedSignTv: TextView? = null
    private var camBadgeTv: TextView? = null
    private var topNavDistTv: TextView? = null
    private val pendingStops: MutableList<Nav.Place> = ArrayList()
    private var liveMap: LiveMapView? = null
    private var mediaWatcher: MediaWatcher? = null
    private var hcn: Hcn? = null   // pantallas HCN / Hengchen (issue #5)
    private var askedPerms = false
    private var playerArt: PlayerArt? = null
    // estado de la pista
    private var curTitle: String? = null
    private var curArtist: String? = null
    private var curSource: String? = null
    private var curArt: Bitmap? = null
    /** Canción cuya carátula de internet ya se pidió (clave de CoverFetch): no se pide dos veces. */
    private var coverAsked: String? = null
    /**
     * Carátula de internet y su canción. Va aparte de curArt: algunas fuentes (ZLink por MediaSession) mandan «sin
     * carátula» en cada aviso de tiempo o de play/pausa y borrarían la de internet a cada segundo.
     */
    private var coverKey: String? = null
    private var coverArt: Bitmap? = null
    private var durMs = -1L
    private var posBaseMs = 0L
    private var posBaseAt = 0L
    // para el diagnóstico del reproductor: de dónde salió el tiempo y el último que mandó Bluetooth
    private var posSrc = "—"
    private var btPosMs = -1L
    private var btPosAt = 0L
    private var posKnown = false
    private var curOrigin: String? = null
    private var bt: BtBridge? = null
    private var gpsDot: View? = null
    private var playIc: ImageView? = null

    private var lm: LocationManager? = null
    private var lastFix = 0L
    private var lastFixAny = 0L
    private var gpsStartAt = 0L
    private var installing = false

    // ───────────────────────── ciclo de vida ─────────────────────────

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Guard.install(this)
        if (Canal.PLAY) Store.init(this)
        Guard.startWatchdog()
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN)
        window.setBackgroundDrawable(ColorDrawable(BG))
        prefs = getSharedPreferences("launcher", Context.MODE_PRIVATE)
        I18n.init(this, prefs)
        Mirage.init(this, prefs)
        LiveMapView.headingUp = prefs.getBoolean("map_heading", false)
        LiveMapView.carLow = prefs.getInt("map_car_pos", 0) == 1
        lm = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        if (packageName.endsWith(".debug") && "saltar" == intent?.getStringExtra("prueba"))
            prefs.edit().putBoolean("setup_done", true).apply()
        migrateOrSetup()
        if (Canal.PLAY) Pay.init(this, Runnable { playOwnedChanged() })
        testHook(intent)
        applyTheme()
        applyAccent()
        // escáner OBD-II: si está encendido y elegido, el monitor arranca con StradaOS (alertas aunque no se mire)
        if (obdOn() && prefs.contains("obd_addr") && prefs.getBoolean("obd_autostart", true) && !Obd.running()) {
            try { ObdService.start(this) } catch (ignored: Throwable) { }
        }

        root = object : FrameLayout(this) {
            override fun onSizeChanged(w: Int, hh: Int, ow: Int, oh: Int) {
                super.onSizeChanged(w, hh, ow, oh)
                if (w > 0 && hh > 0 && (w != builtW || hh != builtH)) {
                    builtW = w
                    builtH = hh
                    sizeStorm(w, hh)
                    val fw = w
                    val fh = hh
                    post(Runnable { build(fw, fh) })
                }
            }
        }
        root!!.setBackgroundColor(BG)
        setContentView(root)
        // Versión Play (targetSdk 36): desde Android 15 la ventana va siempre de borde a borde; el inicio no se mete
        // debajo de la barra de navegación (si no se ocultó) ni del recorte de la cámara
        if (Canal.PLAY && SDK >= 35) try { Bars.edgeToEdge(this) } catch (ignored: Throwable) { }
        try {
            var ll = lm!!.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            if (!validLoc(ll)) ll = lm!!.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
            if (!validLoc(ll)) ll = savedLoc()
            if (validLoc(ll)) { wLat = ll!!.latitude; wLon = ll!!.longitude }
        } catch (ignored: Throwable) { }
        if (prefs.contains("sun_lat")) { sunLat = prefs.getFloat("sun_lat", 0f).toDouble(); sunLon = prefs.getFloat("sun_lon", 0f).toDouble() }
        if (!wLat.isNaN()) sunSpot(wLat, wLon)
        loadApps()
        startOdo()
        if ("internal" == prefs.getString("nav_app", null) && Nav.restore(this)) LiveMapView.headingUp = true
        // mapa sin conexión: aviso al terminar la descarga y, si quedó a medias (se apagó el carro), continuarla
        MapDownload.onFinish = Runnable { onMapDownloadFinished() }
        if (MapDownload.paused(this) && !prefs.getBoolean("map_dl_user_paused", false)) {
            h.postDelayed(Runnable { if (!isFinishing()) MapDownload.resume(this@Main) }, 20000L)
        }

        val f = IntentFilter()
        f.addAction(Intent.ACTION_PACKAGE_ADDED)
        f.addAction(Intent.ACTION_PACKAGE_REMOVED)
        f.addAction(Intent.ACTION_PACKAGE_CHANGED)
        f.addDataScheme("package")
        registerReceiver(pkgReceiver, f)
        try {
            contentResolver.registerContentObserver(
                android.provider.Settings.System.getUriFor(android.provider.Settings.System.SCREEN_BRIGHTNESS), false, brightObs)
        } catch (ignored: Throwable) { }
        try {
            contentResolver.registerContentObserver(android.provider.Settings.System.getUriFor(Fyt.CAR_MODE), false, lightsObs)
        } catch (ignored: Throwable) { }
        startFyt()
        val t = IntentFilter(Intent.ACTION_TIME_TICK)
        t.addAction(Intent.ACTION_TIME_CHANGED)
        t.addAction(Intent.ACTION_TIMEZONE_CHANGED)
        registerReceiver(timeReceiver, t)
        try {
            registerReceiver(usbReceiver, IntentFilter("android.hardware.usb.action.USB_DEVICE_ATTACHED"))
        } catch (ignored: Throwable) { }
        try {
            registerReceiver(usbOffReceiver, IntentFilter("android.hardware.usb.action.USB_DEVICE_DETACHED"))
        } catch (ignored: Throwable) { }
        nowPlaying = NowPlaying(this, object : NowPlaying.Listener {
            override fun onTrack(t: NowPlaying.Track) { showTrack(t) }
        })
        try { nowPlaying!!.start() } catch (ignored: Throwable) { }
        NotifArt.listener = object : NotifArt.Listener {
            override fun onAaNotification(art: Bitmap?, texts: List<String>) {
                h.post(Runnable { applyAaNotif(art, texts) })
            }
        }
        if (SDK >= 21) {
            try {
                mediaWatcher = MediaWatcher(this, object : NowPlaying.Listener {
                    override fun onTrack(t: NowPlaying.Track) {
                        h.post(Runnable { showTrack(t) })
                    }
                })
                mediaWatcher!!.start()
            } catch (e: Throwable) { mediaWatcher = null }
        }
        bt = BtBridge(this, object : BtBridge.Listener {
            override fun onBtState(t: NowPlaying.Track) { showTrack(t) }
        })
        try {
            hcn = Hcn(this, object : NowPlaying.Listener {
                override fun onTrack(t: NowPlaying.Track) { showTrack(t) }
            })
            hcn!!.start()   // en cualquier otra pantalla no hace nada
        } catch (e: Throwable) { hcn = null }
        clwBt = BtBridge.available(this)
        prefs.registerOnSharedPreferenceChangeListener(backupWatch)
        try {
            val sf = IntentFilter(Intent.ACTION_SCREEN_OFF)
            sf.addAction(Intent.ACTION_SCREEN_ON)
            registerReceiver(screenReceiver, sf)
        } catch (ignored: Throwable) { }
        maybeWelcomeAtBoot()
        maybeBootApp()
        bt!!.onPhoneStarted = Runnable { onPhoneStartedBt() }
        bt!!.onLost = Runnable { btRouted = false }
        h.postDelayed(btTicker, 3000L)
        try {
            val bf = IntentFilter("android.bluetooth.device.action.ACL_CONNECTED")
            bf.addAction("android.bluetooth.a2dp-sink.profile.action.CONNECTION_STATE_CHANGED")
            registerReceiver(btConnReceiver, bf)
        } catch (ignored: Throwable) { }
    }

    // ───────────────────────── audio Bluetooth ─────────────────────────

    private var clwBt = false
    /** true cuando «Audio Bluetooth» fue la última app de fuente al frente (el sistema le dio el sonido). */
    private var btRouted = false
    private var lastBtConnect = 0L
    private var lastBtOpen = 0L

    /** Pantallas Clinkway: StradaOS pasa el sonido a Bluetooth cuando el celular empieza a sonar. */
    private fun btAutoOn(): Boolean {
        return clwBt && prefs.getBoolean("bt_auto3", false)
    }

    private val startedAt = SystemClock.elapsedRealtime()

    /** Paquete de la app que está al frente (Android 4.x; en versiones nuevas puede venir vacío). */
    private fun topPackage(): String? {
        try {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val t = am.getRunningTasks(1)
            if (t != null && !t.isEmpty() && t[0].topActivity != null) return t[0].topActivity!!.packageName
        } catch (ignored: Throwable) { }
        return null
    }

    /** Sigue qué app de fuente estuvo al frente por última vez. */
    private fun trackSource() {
        val top = topPackage() ?: return
        if (top == BtBridge.PKG) btRouted = true
        else for (p in OTHER_SOURCES) if (p == top) { if (btRouted) BtBridge.log("otra fuente al frente: " + top); btRouted = false }
    }

    /** El celular empezó a sonar por Bluetooth. */
    private fun onPhoneStartedBt() {
        if (!btAutoOn()) return
        if (SystemClock.elapsedRealtime() - startedAt < 60000) { BtBridge.log("no se cambió: StradaOS acaba de arrancar"); return }
        val top = topPackage()
        if (top != null && (top.contains("btphone") || top.contains("dialer") || top.contains("incallui"))) { BtBridge.log("no se cambió: llamada en curso"); return }
        if ("Android Auto" == curSource && aaRunning()) { BtBridge.log("no se cambió: Android Auto tiene el sonido"); return }
        trackSource()
        if (btRouted) { BtBridge.log("el sonido ya es Bluetooth"); return }
        openBtAudioApp(false)
    }

    /** Otras pantallas: al conectar el celular, abre un momento la app de música Bluetooth y vuelve. */
    private val btConnReceiver: BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val a = i.action
            if (a != null && a.contains("CONNECTION_STATE_CHANGED")) {
                var st = -1
                try { st = i.getIntExtra("android.bluetooth.profile.extra.STATE", -1) } catch (ignored: Throwable) { }
                if (st != 2) return  // 2 = conectado
            }
            BtBridge.log("celular conectado por Bluetooth")
            if (clwBt) { if (bt != null && btAutoOn()) bt!!.connect(); return }
            if (!prefs.getBoolean("bt_open_connect", false)) return
            val now = SystemClock.elapsedRealtime()
            if (now - lastBtConnect < 20000) return
            lastBtConnect = now
            h.postDelayed(Runnable { openBtAudioApp(false) }, 4000L)
        }
    }

    /** App de música Bluetooth de esta pantalla (la elegida o la que se detecta por el nombre). */
    private fun btMusicApp(): ComponentName? {
        val c = prefs.getString("btaudio", null)
        if (c != null) return ComponentName.unflattenFromString(c)
        val r = find("audio bluetooth|música bluetooth|musica bluetooth|bt music|bluetooth music|música bt|musica bt|a2dp",
                "btmusic|bt.music|bt_music|btaudio|a2dp|bluetoothmusic|music.bt")
        return if (r == null) null else ComponentName(r.activityInfo.packageName, r.activityInfo.name)
    }

    /** Abre la app de música Bluetooth un instante (para que tome el sonido) y regresa a donde estaba el usuario. */
    private fun openBtAudioApp(manual: Boolean): Boolean {
        val top = topPackage()
        if (!manual) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastBtOpen < 15000) return false
            if (top != null && (top.contains("backcar") || top.contains("avin") || top.contains("camera") || top.contains("dvr"))) {
                BtBridge.log("no se abrió la app BT: cámara de reversa al frente"); return false
            }
            if (top == null && !hasWindowFocus()) { BtBridge.log("no se abrió la app BT: no sé qué app está al frente"); return false }
            if (settingsView != null && hasWindowFocus()) { BtBridge.log("no se abrió la app BT: ajustes abiertos"); return false }
            lastBtOpen = now
        }
        // tarea a la que se vuelve después (otra app, por ejemplo Waze), o StradaOS
        var backTask = -1
        try {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val t = am.getRunningTasks(1)
            if (top != null && top != packageName && top != BtBridge.PKG && t != null && !t.isEmpty()) backTask = t[0].id
        } catch (ignored: Throwable) { }
        val back = backTask
        val cn = btMusicApp()
        if (cn == null) {
            if (manual) { toast("Elige primero la app de música Bluetooth"); pickFor("btaudio", "Música Bluetooth") }
            return false
        }
        try {
            val i = Intent(Intent.ACTION_MAIN)
            i.addCategory(Intent.CATEGORY_LAUNCHER)
            i.setComponent(cn)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            startActivity(i)
            btRouted = true
            BtBridge.activations++
            BtBridge.log("abierta " + cn.packageName + " para tomar el sonido" + (if (back >= 0) " (luego vuelve a " + top + ")" else ""))
        } catch (e: Throwable) {
            if (manual) toast("No se pudo abrir la app")
            return false
        }
        h.postDelayed(Runnable {
            // si el usuario ya cambió de app, no lo movemos
            val now = topPackage()
            BtBridge.log("revisando la vuelta: al frente " + now + (if (hasWindowFocus()) " (inicio con foco)" else ""))
            // 2.30 (#47): en Android 5+ el sistema solo deja ver las tareas propias y topPackage() responde StradaOS aunque
            // la app de música esté al frente; antes eso se leía como «el usuario abrió otra app» y nunca se volvía.
            val self = packageName == now
            if (self && hasWindowFocus()) { BtBridge.log("no se volvió: ya estás en el inicio"); return@Runnable }
            if (now != null && !(self && SDK >= 21) && now != BtBridge.PKG && now != (if (btMusicApp() != null) btMusicApp()!!.packageName else "")) {
                BtBridge.log("no se volvió: el usuario abrió " + now); return@Runnable
            }
            try {
                if (back >= 0) {
                    (getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).moveTaskToFront(back, 0)
                    BtBridge.log("vuelta a " + top)
                    return@Runnable
                }
            } catch (ignored: Throwable) { }
            BtBridge.log("vuelta al inicio")
            // 2.30: primero se trae al frente la tarea de StradaOS (permiso REORDER_TASKS); el startActivity queda de respaldo
            try { (getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).moveTaskToFront(taskId, 0) }
            catch (e: Throwable) { BtBridge.log("moveTaskToFront: " + e) }
            try {
                startActivity(Intent(this@Main, Main::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            } catch (e: Throwable) { BtBridge.log("no se pudo volver: " + e) }
        }, prefs.getInt("bt_return_ms", if (clwBt) 2000 else 2500).toLong())
        return true
    }

    override fun onDestroy() {
        if (Canal.PLAY) Pay.end()
        removeWelcome()
        try { welcomeVoice?.shutdown() } catch (ignored: Throwable) { }
        // fuera del hilo de la pantalla: en Android 17 (S23) quitar el observador llegó a esperar 12 s al sistema
        val cres = contentResolver
        val o1 = brightObs
        val o2 = lightsObs
        Thread(Runnable {
            try { if (o1 != null) cres.unregisterContentObserver(o1) } catch (ignored: Throwable) { }
            try { if (o2 != null) cres.unregisterContentObserver(o2) } catch (ignored: Throwable) { }
        }, "StradaObsOff").start()
        h.removeCallbacks(themeRecheck)
        stopFyt()
        try { unregisterReceiver(screenReceiver) } catch (ignored: Throwable) { }
        try { prefs.unregisterOnSharedPreferenceChangeListener(backupWatch) } catch (ignored: Throwable) { }
        try { unregisterReceiver(pkgReceiver) } catch (ignored: Exception) { }
        try { unregisterReceiver(timeReceiver) } catch (ignored: Exception) { }
        try { nowPlaying!!.stop() } catch (ignored: Throwable) { }
        try { unregisterReceiver(usbReceiver) } catch (ignored: Throwable) { }
        try { unregisterReceiver(usbOffReceiver) } catch (ignored: Throwable) { }
        try { bt!!.disconnect() } catch (ignored: Throwable) { }
        try { unregisterReceiver(btConnReceiver) } catch (ignored: Throwable) { }
        h.removeCallbacks(btTicker)
        h.removeCallbacks(aaWait)
        try { mediaWatcher?.stop() } catch (ignored: Throwable) { }
        try { hcn?.stop() } catch (ignored: Throwable) { }
        try { lm!!.removeUpdates(odoListener) } catch (ignored: Throwable) { }
        odoRunning = false
        if (odoPending > 0) prefs.edit().putFloat("odo_gps_m", prefs.getFloat("odo_gps_m", 0f) + odoPending).apply()
        Nav.shutdownTts()
        try { LinkServer.stop() } catch (ignored: Throwable) { }
        Guard.stopWatchdog()
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        videoCard?.onResume()
        Obd.addListener(obdWatch)
        try { odoFromObd() } catch (ignored: Throwable) { }   // lo recorrido con el escáner mientras StradaOS estaba detrás
        if (homeFixing && SDK < 29) h.postDelayed(Runnable { homeResult() }, 700L)
        immersive()
        if (SDK >= 23 && !askedPerms) {
            askedPerms = true
            try { Modern.ensurePermissions(this, 77) } catch (ignored: Throwable) { }
        }
        mediaWatcher?.start()
        guardUsb()
        maybeWeather()
        h.postDelayed(Runnable { autoChecks() }, 4000L)
        updateClock()
        refreshStates()
        startGps()
        h.postDelayed(ticker, 1000L)
        h.removeCallbacks(progressTick)
        h.post(progressTick)
        applyAaNotif(NotifArt.lastArt, NotifArt.lastTexts)
        hideIdle()
        idleReset()
        syncLink()
        if (pendingPhoneOpen) {
            pendingPhoneOpen = false
            val srv = LinkServer.get()
            if (srv != null && srv.state == LinkServer.CONNECTED) h.postDelayed(Runnable {
                if (!resumed) return@Runnable
                if (linkBtAudio()) { pendingPhoneOpen = true; return@Runnable }
                if (premium && Prem.mirage()) { renderMirageLink(); linkWarn(); return@Runnable }   // Mirage Glass: ya se ve en su ventana
                openPhonePanel()
            }, 400L)
        }
    }

    // ───────────────────────── pantalla en reposo (2.22, #27 / #28) ─────────────────────────
    // Tras X minutos sin tocar StradaOS, la pantalla se pone negra con la hora, la fecha y la velocidad.
    // Viene apagada (idle_on). Un toque la quita (ese toque no llega a lo de abajo).

    private var idleView: FrameLayout? = null
    private var idleClock: TextView? = null
    private var idleDate: TextView? = null
    private var idleSpeedTv: TextView? = null
    private var idleGauge: Gauge? = null
    private var idleSwallow = false

    private val idleRun: Runnable = Runnable { showIdle() }

    private fun idleReset() {
        h.removeCallbacks(idleRun)
        if (::prefs.isInitialized && prefs.getBoolean("idle_on", false))
            h.postDelayed(idleRun, prefs.getInt("idle_min", 2) * 60000L)
    }

    override fun dispatchTouchEvent(e: MotionEvent): Boolean {
        if (idleView != null || idleSwallow) {
            // el toque que despierta la pantalla no hace nada más
            if (e.action == MotionEvent.ACTION_DOWN) { hideIdle(); idleSwallow = true }
            if (e.action == MotionEvent.ACTION_UP || e.action == MotionEvent.ACTION_CANCEL) { idleSwallow = false; idleReset() }
            return true
        }
        if (e.action == MotionEvent.ACTION_DOWN) idleReset()
        return super.dispatchTouchEvent(e)
    }

    private fun idleColor(): Int {
        val c = IDLE_COLORS[Math.max(0, Math.min(IDLE_COLORS.size - 1, prefs.getInt("idle_color", 0)))]
        return if (c == 0) RED else c
    }

    private fun showIdle() {
        if (root == null || idleView != null) return
        val keep = s
        s = if (uiS > 0) uiS else s
        try { showIdle0() } catch (ignored: Throwable) { } finally { s = keep }
    }

    private fun showIdle0() {
        val col = idleColor()
        var f = floatArrayOf(1f, 1.25f, 1.5f)[Math.max(0, Math.min(2, prefs.getInt("idle_size", 0)))]
        val sp = prefs.getInt("idle_speed", prefs.getInt("speedo", 0))   // 0 digital, 1 analógico, 2 mixto, 3 sin velocidad
        val speedOn = sp != 3 && prefs.getBoolean("car_speed", true)
        if (!vertical && speedOn) f = Math.min(f, 1.25f)   // en horizontal, hora + velocímetro lado a lado deben caber en 1024
        val ov = FrameLayout(this)
        ov.setBackgroundColor(Color.BLACK)
        val box = LinearLayout(this)
        box.orientation = if (vertical) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        box.gravity = Gravity.CENTER
        val tc = LinearLayout(this)
        tc.orientation = LinearLayout.VERTICAL
        tc.gravity = Gravity.CENTER
        idleClock = tv("", 150 * f, col, false)
        idleClock!!.gravity = Gravity.CENTER
        idleDate = tv("", 30 * f, col, false)
        idleDate!!.gravity = Gravity.CENTER
        idleDate!!.alpha = 0.7f
        idleDate!!.setPadding(0, (10 * s).toInt(), 0, 0)
        tc.addView(idleClock, LinearLayout.LayoutParams(-2, -2))
        tc.addView(idleDate, LinearLayout.LayoutParams(-2, -2))
        box.addView(tc, LinearLayout.LayoutParams(-2, -2))
        if (speedOn) {
            val speed: View
            val gap = 56 * s
            if (sp == 0) {
                val sv = LinearLayout(this)
                sv.orientation = LinearLayout.HORIZONTAL
                sv.gravity = Gravity.BOTTOM
                idleSpeedTv = tv("--", 110 * f, col, true)
                val u = tv(if (useMph()) "mph" else "km/h", 30 * f, col, false)
                u.alpha = 0.7f
                u.setPadding((10 * s).toInt(), 0, 0, (14 * s * f).toInt())
                sv.addView(idleSpeedTv)
                sv.addView(u)
                speed = sv
            } else {
                idleGauge = Gauge(this, s * f)
                idleGauge!!.setColors(RED, col, (col and 0x00FFFFFF) or 0xB0000000.toInt())
                idleGauge!!.setUnit(useMph())
                idleGauge!!.setNumber(sp == 2)
                speed = idleGauge!!
            }
            val gs = (260 * s * f).toInt()
            val lp = if (sp == 0) LinearLayout.LayoutParams(-2, -2) else LinearLayout.LayoutParams(gs, gs)
            if (vertical) lp.topMargin = gap.toInt() else lp.leftMargin = (gap * 1.5f).toInt()
            box.addView(speed, lp)
        }
        ov.addView(box, FrameLayout.LayoutParams(-1, -1))
        idleView = ov
        root!!.addView(ov, FrameLayout.LayoutParams(-1, -1))
        updateIdleClock()
        setGps(lastOk, lastKmh)
    }

    private fun hideIdle() {
        if (idleView == null) return
        try { root!!.removeView(idleView) } catch (ignored: Throwable) { }
        idleView = null
        idleClock = null
        idleDate = null
        idleSpeedTv = null
        idleGauge = null
    }

    private fun updateIdleClock() {
        if (idleClock == null) return
        val now = Date()
        val fmt = prefs.getString("clock", "auto")
        val h24 = "24" == fmt || ("auto" == fmt && android.text.format.DateFormat.is24HourFormat(this))
        idleClock!!.text = I18n.sdf(if (h24) "HH:mm" else "h:mm").format(now)
        val d = I18n.sdf(I18n.datePattern()).format(now)
        idleDate!!.text = d.substring(0, 1).toUpperCase(I18n.loc) + d.substring(1)
    }

    /** Android 6+: respuesta a la solicitud de permisos. */
    override fun onRequestPermissionsResult(req: Int, perms: Array<String>, res: IntArray) {
        if (req == ObdDialogs.REQ_BT_SCAN) {
            obdDialogs().onPermission(res.size > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED)
            return
        }
        if (req == REQ_BTEXP_W) {   // 2.38 (#79): con o sin permiso se sigue (sin él, se guarda en la carpeta de la app)
            h.post(Runnable { btExport0() })
            return
        }
        if (req == REQ_STORAGE_W) {   // con o sin permiso se sigue (sin él, el mapa se guarda en la carpeta de la app)
            h.post(Runnable { chooseMapToDownload("") })
            return
        }
        if (req == REQ_VIDEO) {   // con permiso, la tarjeta vuelve a buscar los videos
            if (res.size > 0 && res[0] == PackageManager.PERMISSION_GRANTED) rebuild()
            else toast("Sin permiso de almacenamiento no se pueden buscar videos")
            return
        }
        if (req == REQ_STORAGE) {
            if (res.size > 0 && res[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) pickMapFile()
            else toast("Sin permiso de almacenamiento no se pueden buscar mapas")
            return
        }
        if (req == REQ_BACKUP_W) { h.post(Runnable { backupSave0() }); return }   // con o sin permiso se sigue
        if (req == REQ_BACKUP_R) { h.post(Runnable { backupRestore0() }); return }
        if (req != 77 && req != 78) return
        try { lm!!.removeUpdates(odoListener) } catch (ignored: Throwable) { }
        odoRunning = false
        startOdo()
        stopGps()
        startGps()
        seedLastLocation()
        updateMapTag()
    }

    override fun onPause() {
        super.onPause()
        resumed = false
        videoCard?.onPause()
        Obd.removeListener(obdWatch)
        obdDlg?.stopDiscovery()
        h.removeCallbacks(idleRun)
        stopGps()
        h.removeCallbacks(ticker)
        h.removeCallbacks(progressTick)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) immersive()
    }

    /** Tema «Sistema»: la pantalla pasó a modo oscuro o claro (p. ej. al encender las luces): se cambia al instante. */
    override fun onConfigurationChanged(c: android.content.res.Configuration) {
        super.onConfigurationChanged(c)
        try {
            if (!::prefs.isInitialized || root == null || !themeUses("system")) return
            val was = themeKey()
            applyTheme()
            if (was != themeKey()) { applyAccent(); rebuild() }
        } catch (e: Throwable) { Guard.log("Cambio de tema del sistema: " + e) }
    }

    override fun onNewIntent(i: Intent?) {
        super.onNewIntent(i)
        closeDrawer()
        if (i != null && i.getBooleanExtra("vehiculo", false)) h.post(Runnable { openVehiclePanel() })
        if (i != null && i.getBooleanExtra("celular", false)) h.post(Runnable { openPhonePanel() })
        testHook(i)
    }

    /**
     * Solo en la versión de prueba (paquete .debug): permite que las pruebas automáticas abran cada pantalla
     * sin tocar coordenadas. adb shell am start -n com.stradaos.launcher.debug/com.stradaos.launcher.Main --es prueba VALOR
     * VALOR: saltar (omite el asistente), inicio, ajustes:N, fyt-demo:139,1170 (datos del carro de prueba), boton:N (menú del botón N), elegir:N (lista de apps del botón N),
     * cajon (todas las apps), musica (lista de música preferida), asistente, demo-barra (cambia los botones 3 y 4), idioma:es|en|pt|auto,
     * ultimo-aceite / ultimo-alto / unidad-aceite (recordatorio de aceite), ocultas / ocultar-demo / ocultar-limpiar (apps ocultas),
     * salir-fabrica (abre el launcher de fábrica), desactivar (apaga StradaOS; solo lo usa salida.yml),
     * diseno:izq|der|sinauto|conauto|normal|compacta|lateral|plegar|base (diseño del inicio), sim:5 (1280x480).
     */
    private fun testHook(i: Intent?) {
        if (i == null || !packageName.endsWith(".debug")) return
        val v = i.getStringExtra("prueba") ?: return
        if ("saltar" == v) {
            prefs.edit().putBoolean("setup_done", true).putBoolean("home_never", true).apply()
            try { wizardDlg?.dismiss() } catch (ignored: Throwable) { }
        }
        h.postDelayed(Runnable {
            try {
                if (!v.startsWith("bienvenida")) removeWelcome()
                if (settingsView != null) closeSettings()
                closeDrawer()
                if (v.startsWith("ajustes:")) showSettings(Integer.parseInt(v.substring(8)))
                // 2.38: bienvenida completa («bienvenida») o quieta en un instante («bienvenida:3500», en ms)
                else if ("bienvenida" == v) showWelcome(-1L)
                else if (v.startsWith("bienvenida:")) showWelcome(v.substring(11).toLong())
                // 2.47: avisos de «Abrir StradaOS al encender» (Android 10+) y de «Volver a StradaOS al tocar Inicio»
                else if ("aviso-superponer" == v) askOverlay()
                else if ("aviso-inicio" == v) askGuardAccess()
                // 2.38 (#79): lista de apps para exportar, y exportar todas a la memoria de la pantalla
                else if ("exportar-bt" == v) btExport0()
                else if ("exportar-bt-todas" == v) {
                    val g = btMusicApp()
                    btExportRun(BtExport.candidates(this@Main, if (g != null) g.packageName else null), Backup.primary())
                }
                else if (v.startsWith("boton:")) dockMenu(Integer.parseInt(v.substring(6)), null)
                else if (v.startsWith("elegir:")) pickDock(Integer.parseInt(v.substring(7)), null)
                else if ("cajon" == v) openDrawer()
                // 2.41 (PR #82): editor de íconos de la primera app del cajón, e íconos propios de prueba a todas
                else if ("icono-editor" == v) { val l = iconTestApps(); if (!l.isEmpty()) editIcon(l[0]) }
                else if (v.startsWith("icono-demo:")) iconDemo(v.endsWith("1"))
                // 2.41 (#60): lo que pasa al encender con «Abrir una app al encender» (y «Reproducir al abrir»)
                else if ("al-encender" == v) runBootApp(300L)
                else if ("obd-demo" == v) obdDialogs().choose("demo", I18n.t("Auto simulado"))
                else if ("obd-off" == v) obdDialogs().turnOff()
                else if ("actualizacion-demo" == v) { testHookUpdateDemo() }
                // 2.41: la misma ventana con la marca «[](#sin-aviso)» en las notas: sin el aviso contra estafas
                else if ("actualizacion-sin-aviso" == v) { testHookUpdateSilent() }
                else if ("obd-elegir" == v) obdDialogs().pickAdapter()
                else if ("obd-usb" == v) obdDialogs().pickUsb()
                else if (v.startsWith("obd-addr:")) obdDialogs().choose(v.substring(9), "Prueba " + v.substring(9))
                else if (v.startsWith("obd-vel-demo:")) { obdSpeedDemo = v.endsWith("1"); showSpeed() }
                // 2.35: tarjeta del centro. centro:solo (solo mapa) | centro:mapa / centro:video (carrusel en esa página)
                else if (v.startsWith("centro:")) {
                    val c = v.substring(7)
                    prefs.edit().putString("center_card", if ("solo" == c) "map" else "both").putInt("center_page", if ("video" == c) 1 else 0).apply()
                    rebuild()
                }
                else if (v.startsWith("pagina:")) { centerPager?.flip(Integer.parseInt(v.substring(7))) }
                else if (v.startsWith("cabina:")) { val k = v.substring(7); ckSetWide(k.startsWith("1"), k.endsWith("a")) }   // 1/0, «a» = con animación
                // velocidad para el video: «video-vel:0», «video-vel:40», «video-vel:nan» (sin datos), «video-vel:x» (la real)
                else if (v.startsWith("video-vel:")) {
                    val k = v.substring(10)
                    testKmhOn = "x" != k
                    testKmh = if ("nan" == k || !testKmhOn) Float.NaN else k.toFloat()
                }
                else if (v.startsWith("video-modo:")) { videoCard?.let { videoMode(it, Integer.parseInt(v.substring(11))) } }
                else if (v.startsWith("video-aviso:")) { prefs.edit().putString("video_moving", if (v.endsWith("cover")) "cover" else "ask").apply() }
                else if ("video-elegir" == v) { videoCard?.let { pickVideo(it) } }
                // 2.35 r3: selector en los almacenamientos («video-elegir:arriba») o en una carpeta («video-elegir:/ruta»)
                else if (v.startsWith("video-elegir:")) { val a = v.substring(13); videoCard?.let { pickVideo(it, if ("arriba" == a) "" else a) } }
                // toca la fila n del selector abierto (carpeta: entra; video: lo elige)
                else if (v.startsWith("video-fila:")) { videoPicker?.tapRow(Integer.parseInt(v.substring(11))) }
                // controles a la vista (con la línea de tiempo) y saltar a un segundo
                else if ("video-controles" == v) { videoCard?.showControls() }
                else if (v.startsWith("video-ir:")) { videoCard?.seekTest(Integer.parseInt(v.substring(9)) * 1000) }
                else if ("video-cuidado" == v) { videoCard?.let { confirmVideoMoving(it) } }
                else if ("video-diag" == v) { showVideoDiag() }
                else if (v.startsWith("explorar:")) { liveMap?.let { if (v.endsWith("1")) it.explore() else it.follow() } }
                else if (v.startsWith("explorar-zoom:")) { liveMap?.let { m -> val d = Integer.parseInt(v.substring(14)); for (k in 0 until Math.abs(d)) m.zoomBy(if (d > 0) 1 else -1) } }
                else if ("obd-panel" == v) openVehiclePanel()
                // 2.44: pantalla del celular (StradaOS Link)
                else if ("celular-panel" == v) openPhonePanel()
                else if ("celular-cerrar" == v) { ppanel?.closeNow() }
                else if (v.startsWith("celular-ampliar:")) { ppanel?.setExpanded(v.endsWith("1")) }
                else if ("celular-ajustes" == v) showSettings(C_CONN)
                else if ("celular-lento" == v) { val ls = LinkServer.get(); ls?.debugSlower() }
                // 2.45: control táctil: toque o arrastre sobre el video (fracciones 0-1) y botones Atrás/Inicio/Recientes (0-2)
                else if (v.startsWith("celular-tocar:")) { testHookPhoneTouch(v) }
                else if (v.startsWith("celular-arrastrar:")) {
                    val q = v.substring(18).split(",")
                    ppanel?.debugTouch(q[0].toFloat(), q[1].toFloat(), q[2].toFloat(), q[3].toFloat())
                }
                else if (v.startsWith("celular-tecla:")) { ppanel?.debugNav(Integer.parseInt(v.substring(14))) }
                else if (v.startsWith("fondo-raiz:")) { testHookPremiumBackdrop(v) }          // diagnóstico: quita/pone el fondo del tema premium
                else if (v.startsWith("celular-fondo:")) { ppanel?.debugBackdrop(v.endsWith("1")) }
                else if (v.startsWith("tablero:")) { if (board != null) board!!.visibility = if (v.endsWith("1")) View.VISIBLE else View.INVISIBLE }
                // diagnóstico: qué vistas visibles hay en un punto de la pantalla (px), al logcat «StradaVistas»
                else if (v.startsWith("vistas-en:")) {
                    val xy = v.substring(10).split(",")
                    dumpViewsAt(window.decorView, Integer.parseInt(xy[0]), Integer.parseInt(xy[1]), 0)
                }
                else if (v.startsWith("celular-acceso:")) phost.pickSlot(Integer.parseInt(v.substring(15)))
                else if (v.startsWith("celular-acceso-menu:")) phost.slotMenu(Integer.parseInt(v.substring(20)))
                else if (v.startsWith("obd-ajustes:")) { settingsSub = v.substring(12); showSettings(C_VEHICLE) }
                else if ("ocultas" == v) manageHidden(null)
                else if ("salir-fabrica" == v) openFactoryLauncher()
                else if (v.startsWith("aa-simular:")) {
                    // simula Android Auto conectado (solo StradaOS Prueba, se pierde al cerrar la app)
                    aaSim = v.endsWith("1")
                    aaCheckedAt = 0L
                }
                else if (v.startsWith("aa-rcc:")) { testHookAaRcc(v) }
                else if (v.startsWith("hcn-sim:")) { testHookHcnSim(v) }
                else if (v.startsWith("avrcp-sim:") && SDK >= 21) { testHookAvrcpSim(v) }
                else if ("diag-reproductor" == v) showPlayerDiag()
                else if ("caratula-prueba" == v) testCovers()   // 2.36: prueba de la carátula por internet
                else if (v.startsWith("pista-sin-caratula:")) { testHookTrackNoCover(v) }
                else if (v.startsWith("aa-notif:")) { testHookAaNotif(v) }
                else if ("pista-demo" == v || v.startsWith("pista-demo:")) { testHookTrackDemo(v) }
                else if ("tema:claro" == v || "tema:oscuro" == v || "tema:sistema" == v) {
                    prefs.edit().putString("theme", if ("tema:claro" == v) "light" else if ("tema:sistema" == v) "system" else "dark").apply()
                    applyThemeNow(); applyAccent(); rebuild()
                }
                else if ("nav-buscar" == v) openNavSearch()
                else if ("nav-salir" == v) stopInternalNav()
                else if (v.startsWith("nav-ir:")) { testHookNavGo(v) }
                else if (v.startsWith("tema-gratis:")) {
                    // tema-gratis:N aplica el tema N (1-4) como al tocar su tarjeta
                    val n = Integer.parseInt(v.substring(12)) - 1
                    if (n >= 0 && n < FREE_THEMES.size) applyFreeTheme(FREE_THEMES[n])
                }
                // 2.46: Mirage Glass. mirage-fondo abre la ventana del fondo; mirage-tocar:x,y toca el video de su ventana;
                // mirage-ampliar abre el panel ampliado (le presta el video) y celular-cerrar lo devuelve
                else if ("mirage-fondo" == v) mirageWallDialog()
                else if (v.startsWith("mirage-tocar:")) {
                    val a = v.substring(13).split(",")
                    mgLink?.debugTouch(a[0].toFloat(), a[1].toFloat(), a[0].toFloat(), a[1].toFloat())
                }
                else if ("mirage-ampliar" == v) mirageExpand()
                else if (v.startsWith("tema-premium:")) {
                    // tema-premium:aurora lo aplica; «tema-premium:» lo quita
                    applyPremium(if (v.length > 13) v.substring(13) else null)
                }
                else if (v.startsWith("lic-prueba:")) prefs.edit().putBoolean("lic_test", v.endsWith("1")).apply()
                else if (v.startsWith("desbloquear:")) unlockDialog(v.substring(12))
                else if ("play-restaurar" == v) playRestore()
                else if (v.startsWith("play-comprado:")) playBought(v.substring(14))
                else if (v.startsWith("play-error:")) playError(Integer.parseInt(v.substring(11)))
                else if (v.startsWith("paquete:")) Prem.forceBundle = v.endsWith("1")
                else if (v.startsWith("lic-codigo:")) checkCode(Faro.ID, v.substring(11))
                else if ("lic-usb" == v) importLicense(Faro.ID)
                else if ("solo-mapa-anim" == v) toggleMapOnly()
                else if (v.startsWith("foto-demo:")) { testHookCarPhotoDemo(v) }
                else if (v.startsWith("foto-vacia:")) { testHookCarPhotoEmpty(v) }
                else if (v.startsWith("solo-mapa:")) {
                    prefs.edit().putBoolean("prem_map_only", v.endsWith("1")).apply()
                    rebuild()
                }
                else if (v.startsWith("pestana-temas:")) { testHookThemeTab(v) }
                else if (v.startsWith("vista-temas:")) { testHookThemeView(v) }
                else if (v.startsWith("fyt-demo:")) { testHookFytDemo(v) }
                else if ("reposo" == v) h.postDelayed(Runnable { showIdle() }, 1500L)
                else if (v.startsWith("pref:") && v.indexOf('=') > 5) { testHookPref(v) }
                else if (v.startsWith("diseno:")) { testHookDesign(v) }
                else if ("desactivar" == v && !otherHomes().isEmpty()) disableSelf(otherHomes()[0])   // solo instalador.yml
                else if ("musica" == v) pickFor("music_app", "Música", null)
                else if ("asistente" == v) wizard()
                else if (v.startsWith("idioma:")) setLanguage(v.substring(7))
                else if ("fijar-inicio" == v) makeDefaultHome()
                else if (v.startsWith("sim:")) { prefs.edit().putInt("sim_screen", Integer.parseInt(v.substring(4))).apply(); rebuild() }
                else if ("diag-mapa" == v) showMapDiag()
                else if (v.startsWith("bt-probar:")) { prefs.edit().putString("btaudio", v.substring(10)).apply(); openBtAudioApp(true) }
                else if ("clima" == v) showWeatherDetail()
                else if (v.startsWith("vel:")) { val kv = v.substring(4).toFloat(); setGps(true, kv) }
                else if (v.startsWith("pack:")) { prefs.edit().putString("icon_pack", v.substring(5)).putString("dock_style", "apps").apply(); rebuild() }
                else if ("demo-aceite" == v) {
                    prefs.edit().putBoolean("oil_on", true).putFloat("odo_base_km", 44200f).putFloat("odo_gps_m", 0f)
                        .putFloat("oil_last_km", 40000f).putFloat("oil_interval_km", 5000f).putFloat("oil_snooze_km", 0f).apply()
                    rebuild()
                }
                else if ("aviso-aceite" == v) {
                    prefs.edit().putFloat("odo_base_km", 45100f).putFloat("odo_gps_m", 0f).putFloat("oil_snooze_km", 0f).apply()
                    oilLater = false; rebuild(); oilAlert()
                }
                else if ("menu-aceite" == v) oilMenu()
                else if ("demo-mant" == v) { testHookMaintDemo() }
                else if ("aviso-mant" == v) { maintLater = false; oilLater = false; maintAlert() }
                else if ("menu-mant" == v) taskMenu(0)
                else if ("tiempo-mant" == v) askTime(I18n.t("¿Cada cuánto tiempo?"), 2L, 'w', object : TimeCb { override fun on(n: Long, unit: Char) { } })
                else if ("ultimo-aceite" == v) askLast(null)
                else if ("ultimo-alto" == v) saveLast(odoKm() / 0.621371f, null)   // el caso del issue #7: el número en millas
                else if ("unidad-aceite" == v) { prefs.edit().putString("speed_unit", "auto").remove("maint_unit").apply(); askOilUnit(Runnable { }) }
                else if ("ocultar-demo" == v && !apps.isEmpty()) { testHookHideDemo() }
                else if ("ocultar-limpiar" == v) { prefs.edit().remove("hidden_apps").apply(); closeDrawer() }
                else if ("navegar-aqui" == v) askNavHere(4.6097, -74.0817)   // 2.37: ventana del toque largo (PR #69)
                else if (v.startsWith("carro:")) {   // carro:abajo | carro:centro (#68)
                    val low = "abajo" == v.substring(6)
                    prefs.edit().putInt("map_car_pos", if (low) 1 else 0).apply(); LiveMapView.carLow = low
                    liveMap?.invalidate()
                }
                else if (v.startsWith("rumbo:")) { testHookHeading(v) }
                // 2.43: «mapa-3d:1|0» (vista inclinada), «calle:1|0» (nombre de la calle), «calle-demo:texto» (nombre fijo)
                else if (v.startsWith("mapa-3d:")) {
                    val on = v.endsWith("1")
                    prefs.edit().putBoolean("map_tilt", on).apply(); LiveMapView.tilt3d = on
                    liveMap?.invalidate()
                }
                else if (v.startsWith("calle:")) { testHookStreet(v) }
                else if (v.startsWith("calle-demo:")) { testHookStreetDemo(v) }
                else if (v.startsWith("mapa-archivo:")) {
                    prefs.edit().putString("map_file", v.substring(13)).apply()
                    LiveMapView.loadFile(this@Main); rebuild()
                }
                else if (v.startsWith("mapa-zoom:")) { liveMap?.setZoom(Integer.parseInt(v.substring(10))) }
                else if ("mapa-buscar" == v) pickMapFile()
                // P3 (versión Play, Android 11+): los selectores de Android para la carpeta de videos y el .map
                else if (Canal.PLAY && "saf-videos" == v) pickVideoTree(false)
                else if (Canal.PLAY && "saf-mapa" == v) pickMapDocument()
                else if (Canal.PLAY && "saf-foto" == v) browseImages()
                // P6: carpeta de videos (quitar una carpeta elegida), Android Auto sin app y diagnóstico
                else if ("carpeta-videos" == v) pickVideoDir()
                else if ("abrir-aa" == v) openAndroidAuto()
                else if (Canal.PLAY && "diag-exportar" == v) runDiag()
                else if ("mapa-diag" == v) showMapDiag()
                else if (v.startsWith("mapa-nombres:")) { testHookMapLabels(v) }
                else if (v.startsWith("mapa-lista")) chooseMapToDownload(if (v.length > 11) v.substring(11) else "")
                else if (v.startsWith("mapa-descargar:")) { val pth = v.substring(15); MapDownload.start(this@Main, pth, pth.substring(pth.lastIndexOf('/') + 1)) }
                else if ("mapa-pausar" == v) MapDownload.stop(false)
                else if ("mapa-continuar" == v) MapDownload.resume(this@Main)
                else if ("mapa-mover" == v) { testHookMapMove() }
                else if (v.startsWith("unidad:")) { prefs.edit().putString("speed_unit", v.substring(7)).apply(); rebuild() }
                else if ("odo-sim" == v) { testHookOdoSim() }
                else if ("verificar-apk" == v) { testHookVerifyApk() }
                else if ("aviso-inicio" == v) askDefaultHome(null)
                // 2.21: ventanas propias, copia de seguridad
                else if ("diag-reproductor" == v) showPlayerDiag()
                else if ("compat" == v) showCompat()
                else if ("ayuda-bt" == v) btHelp()
                else if ("fecha" == v) pickDate("¿Cuándo fue la última vez?", 0L, object : LongCb { override fun on(v: Long) { } })
                else if ("hora" == v) askDarkTime("dark_start", 18 * 60, "Oscuro desde")
                else if ("copia-guardar" == v) backupSave0()
                else if ("copia-restaurar" == v) backupRestore0()
                else if ("copia-prueba" == v) { testHookBackupTest() }
                else if ("demo-barra" == v && !apps.isEmpty()) { testHookBarsDemo() }
                else if ("nav-demo" == v) { testHookNavDemo() }
            } catch (e: Throwable) {
                Guard.log("Prueba «" + v + "» falló: " + e)
            }
        }, 1500L)
    }

    private fun testHookUpdateDemo() {
        // 2.35 r7: la ventana de «Nueva versión» con notas en español e inglés (sale la del idioma elegido)
        val r = Updates.Release()
        r.version = "9.9.9"
        r.notes = "# StradaOS 9.9.9\n\n- **Prueba.** Notas en español.\n\n[](#lang-en)\n# StradaOS 9.9.9 (English)\n\n- **Test.** Notes in English.\n\n---\n**Cómo instalar:** …"
        updateDialog(r)
    }

    private fun testHookUpdateSilent() {
        val r = Updates.Release()
        r.version = "9.9.9"
        r.notes = "# StradaOS 9.9.9\n\n- **Prueba.** Sin aviso.\n\n[](#sin-aviso)\n\n[](#lang-en)\n# StradaOS 9.9.9 (English)\n\n- **Test.** No notice."
        updateDialog(r)
    }

    private fun testHookPhoneTouch(v: String) {
        val xy = v.substring(14).split(",")
        val x = xy[0].toFloat()
        val y = xy[1].toFloat()
        ppanel?.debugTouch(x, y, x, y)
    }

    private fun testHookPremiumBackdrop(v: String) {
        val holder = premBgHolder
        if (holder != null) {
            if (v.endsWith("0")) holder.setBackgroundColor(BG)
            else if (premBg != null) holder.setBackground(android.graphics.drawable.BitmapDrawable(resources, premBg!!))
        }
    }

    private fun testHookAaRcc(v: String) {
        // canción por el control remoto de Open Headunit, sin tiempo: «aa-rcc:Título,duración_s»
        // (con coma: «|» lo corta la consola del equipo)
        val a = v.substring(7).split(",")
        val t = NowPlaying.Track()
        t.origin = "rcc"; t.title = a[0].replace('_', ' '); t.artist = "StradaOS"; t.source = "Android Auto"
        t.durationMs = if (a.size > 1) a[1].toLong() * 1000 else -1L; t.playing = true
        showTrack(t)
    }

    private fun testHookHcnSim(v: String) {
        // reproductor de una pantalla HCN: «hcn-sim:ruta,estado,posición_s,duración_s» (ruta vacía = nada)
        val a = v.substring(8).split(",")   // como el split de Java con límite -1: conserva los vacíos del final
        Hcn.simulate(a[0], if (a.size > 1) a[1] else "start", if (a.size > 2) Integer.parseInt(a[2]) else 0,
                if (a.size > 3) Integer.parseInt(a[3]) else 0)
    }

    private fun testHookAvrcpSim(v: String) {
        // aviso del Bluetooth del sistema: «avrcp-sim:Título,Artista,estado,posición_s,duración_s»
        // (título «-» = solo estado; estado 3 sonando, 2 en pausa, -1 sin estado)
        val a = v.substring(10).split(",")   // como el split de Java con límite -1: conserva los vacíos del final
        val ti = if ("-" == a[0]) null else a[0].replace('_', ' ')
        sendBroadcast(AvrcpMeta.testIntent(ti, if (a.size > 1) a[1].replace('_', ' ') else null,
                if (a.size > 2) Integer.parseInt(a[2]) else 3, if (a.size > 3) a[3].toLong() * 1000 else 0L,
                if (a.size > 4) a[4].toLong() * 1000 else 0L))
    }

    private fun testHookTrackNoCover(v: String) {
        // 2.36: canción por Bluetooth sin carátula, para la búsqueda en internet: «pista-sin-caratula:Título,Artista»
        val a = v.substring(19).split(",")
        curTitle = a[0].replace('_', ' '); curArtist = if (a.size > 1) a[1].replace('_', ' ') else null; curSource = "Bluetooth"
        curArt = null; durMs = 215000L; posBaseMs = 30000L; posBaseAt = SystemClock.elapsedRealtime(); posKnown = true; playingState = true
        renderTrack()
    }

    private fun testHookAaNotif(v: String) {
        // notificación de Open Headunit con el tiempo: «aa-notif:Título,posición_s,duración_s»
        val a = v.substring(9).split(",")
        val ps = a[1].toLong()
        val ds = a[2].toLong()
        val prog = String.format(Locale.US, "%02d:%02d / %02d:%02d", ps / 60, ps % 60, ds / 60, ds % 60)
        val tx = ArrayList<String>()
        tx.add(a[0].replace('_', ' ')); tx.add("StradaOS"); tx.add(prog)
        NotifArt.lastTitle = tx[0]; NotifArt.lastArtist = "StradaOS"
        NotifArt.lastPosMs = ps * 1000; NotifArt.lastDurMs = ds * 1000; NotifArt.lastPlaying = true
        NotifArt.lastTexts = tx; NotifArt.lastAt = SystemClock.elapsedRealtime()
        applyAaNotif(curArt, tx)
    }

    private fun testHookTrackDemo(v: String) {
        // canción de ejemplo con duración y posición, para ver la línea de tiempo en las capturas
        // («pista-demo:Night_Drive» cambia el título; «_» = espacio)
        curTitle = if (v.length > 11) v.substring(11).replace('_', ' ') else "Canción de prueba"; curArtist = "StradaOS"; curSource = "Bluetooth"
        durMs = 215000L; posBaseMs = 68000L; posBaseAt = SystemClock.elapsedRealtime(); posKnown = true; playingState = false
        // carátula de ejemplo (degradado con una nota), sin portadas reales
        val az = 400
        val art = Bitmap.createBitmap(az, az, Bitmap.Config.ARGB_8888)
        val cv = android.graphics.Canvas(art)
        val gp = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        gp.setShader(android.graphics.LinearGradient(0f, 0f, az.toFloat(), az.toFloat(), 0xFFFF5A36.toInt(), 0xFFB0124A.toInt(), android.graphics.Shader.TileMode.CLAMP))
        cv.drawRect(0f, 0f, az.toFloat(), az.toFloat(), gp)
        val note = asset("ic/music_note.png")
        if (note != null) cv.drawBitmap(note, null, android.graphics.RectF(az * 0.3f, az * 0.3f, az * 0.7f, az * 0.7f), null)
        curArt = art
        renderTrack()
    }

    private fun testHookNavGo(v: String) {
        // nav-ir:lat,lon,nombre — solo para capturas de la revisión
        val a = v.substring(7).split(",")
        val pl = Nav.Place()
        pl.lat = a[0].toDouble(); pl.lon = a[1].toDouble()
        pl.name = if (a.size > 2) a[2] else "Destino"
        android.util.Log.w("StradaNav", "nav-ir desde " + wLat + "," + wLon + " a " + v)
        startInternalNav(pl)
    }

    private fun testHookCarPhotoDemo(v: String) {
        // foto-demo:recorte (fondo transparente), foto-demo:normal (con fondo), «foto-demo:» la quita
        val k = v.substring(10)
        if (k.length == 0) CarPhoto.delete(this@Main)
        else {
            val b = Bitmap.createBitmap(600, 260, Bitmap.Config.ARGB_8888)
            val cv = android.graphics.Canvas(b)
            if ("normal" == k) cv.drawColor(0xFF8899AA.toInt())
            val pp = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            pp.setColor(0xFFC0392B.toInt())
            cv.drawRoundRect(android.graphics.RectF(40f, 110f, 560f, 200f), 40f, 40f, pp)
            cv.drawRoundRect(android.graphics.RectF(170f, 50f, 430f, 140f), 50f, 50f, pp)
            pp.setColor(0xFF111111.toInt())
            cv.drawCircle(160f, 200f, 42f, pp)
            cv.drawCircle(440f, 200f, 42f, pp)
            CarPhoto.save(this@Main, b)
        }
        rebuild()
    }

    private fun testHookCarPhotoEmpty(v: String) {
        // imágenes promocionales: en Cobalto, el recuadro de la foto sin el aviso «Toca para poner…»
        // (se pone la foto al armar la imagen); su posición queda en logcat (StradaPromo)
        emptyPhotoSlot = v.endsWith("1")
        rebuild()
    }

    private fun testHookThemeTab(v: String) {
        // 2.42: pestana-temas:0|1 abre Personalización en Temas gratis o Temas premium;
        // «pestana-temas:1:faro» además muestra la miniatura de Faro en el otro modo (su selector)
        val a = v.substring(14).split(":")
        styleTab = if ("1" == a[0]) 1 else 0
        if (a.size > 1) styleFlip.add(a[1])
        showSettings(C_STYLE)
    }

    private fun testHookThemeView(v: String) {
        // vista-temas:h|v elige la vista previa de Personalización
        stylePreview = if ("v" == v.substring(12)) 1 else 0
        stylePreviewFor = vertical
        showSettings(C_STYLE)
    }

    private fun testHookFytDemo(v: String) {
        // fyt-demo:139,1170 = 13,9 V y 17 °C, como si llegaran de com.syu.ms (con «Datos del carro» activado)
        val a = v.substring(9).split(",")
        val f = fyt
        if (f != null) {
            f.voltDeci = Integer.parseInt(a[0].trim())
            if (a.size > 1) f.tempDeci = Integer.parseInt(a[1].trim()) - 1000
            updateCarData()
        }
    }

    private fun testHookPref(v: String) {
        // pref:clave=valor (true/false, número o texto); «pref:clave=» la borra
        val k = v.substring(5, v.indexOf('='))
        val value = v.substring(v.indexOf('=') + 1)
        val e = prefs.edit()
        if (value.length == 0) e.remove(k)
        else if (value.startsWith("s:")) e.putString(k, value.substring(2))   // texto aunque parezca número («pref:clock=s:12»)
        else if ("true" == value || "false" == value) e.putBoolean(k, java.lang.Boolean.parseBoolean(value))
        else if (value.matches(Regex("-?\\d{1,9}"))) e.putInt(k, Integer.parseInt(value))
        else e.putString(k, value)
        e.apply()
        if (k.startsWith("fyt_data") || "hw" == k) { stopFyt(); startFyt() }
        if (k.startsWith("link_")) syncLink()
        applyThemeNow(); applyAccent(); rebuild()
    }

    private fun testHookDesign(v: String) {
        // diseno:izq|der|sinauto|conauto|normal|compacta|lateral|plegar|base  (base = como viene)
        val d = v.substring(7)
        val e = prefs.edit()
        if ("izq" == d) e.putString("player_side", "left")
        else if ("der" == d) e.putString("player_side", "right")
        else if ("sinauto" == d) e.putBoolean("show_car", false)
        else if ("conauto" == d) e.putBoolean("show_car", true)
        else if ("normal" == d || "compacta" == d || "lateral" == d)
            e.putString("dock_mode", if ("lateral" == d) "side" else if ("compacta" == d) "compact" else "normal")
        else if ("plegar" == d) e.putBoolean("aa_panel_open", false)
        else if ("sinnombres" == d) e.putBoolean("dock_labels", false)
        else if ("railizq" == d || "railder" == d) e.putString("rail_side", if ("railizq" == d) "left" else "right")
        else if ("siniconos" == d) e.putBoolean("status_icons", false)
        else if ("sinvelocidad" == d) e.putBoolean("car_speed", false)
        else if ("sinaceite" == d) e.putBoolean("oil_home", false)
        else if ("sinreproductor" == d) e.putBoolean("show_player", false)
        else if (d.startsWith("conexion-")) e.putString("conn_buttons", d.substring(9))
        else if (d.startsWith("nav-")) e.putInt("nav_btn_size", Integer.parseInt(d.substring(4)))
        else if ("navizq" == d) e.putString("nav_btn_side", "left")
        else if ("sinbarra" == d) e.putString("dock_mode", "none")
        else if (d.startsWith("velo-")) e.putInt("speedo", Integer.parseInt(d.substring(5)))
        else if ("velomapa" == d) e.putBoolean("map_gauge", true)
        else if (d.startsWith("esquina-")) e.putString("map_gauge_corner", d.substring(8))
        else if (d.startsWith("velotam-")) e.putInt("map_gauge_size", Integer.parseInt(d.substring(8)))
        else if (d.startsWith("botones-")) e.putInt("dock_count", Integer.parseInt(d.substring(8)))
        else if (d.startsWith("iconos-")) e.putInt("dock_icon_size", Integer.parseInt(d.substring(7)))
        else if ("estiloapps" == d) e.putString("dock_style", "apps")
        else if (d.startsWith("letra-")) e.putInt("font_size", Integer.parseInt(d.substring(6)))
        else if ("base" == d) e.remove("player_side").remove("show_car").remove("dock_mode").remove("aa_panel_open")
                .remove("dock_labels").remove("rail_side").remove("status_icons").remove("car_speed").remove("oil_home")
                .remove("show_player").remove("conn_buttons").remove("nav_btn_size").remove("nav_btn_side")
                .remove("dock_count").remove("dock_icon_size").remove("dock_style").remove("font_size")
                .remove("speedo").remove("map_gauge").remove("map_gauge_corner").remove("map_gauge_size")
        e.apply()
        rebuild()
    }

    private fun testHookMaintDemo() {
        val day = 86400000L
        val now2 = System.currentTimeMillis()
        prefs.edit().putString("maint", "[{\"t\":\"air\",\"km\":15000,\"mo\":12,\"lkm\":31000,\"ld\":" + (now2 - 200 * day)
            + "},{\"t\":\"insurance\",\"km\":0,\"mo\":12,\"ld\":" + (now2 - 350 * day) + "},{\"n\":\"Llantas nuevas\",\"km\":40000,\"mo\":0,\"lkm\":20000},{\"t\":\"wash\",\"km\":0,\"mo\":0,\"dd\":14,\"tu\":\"w\",\"ld\":"
            + (now2 - 9 * day) + "}]").apply()
        maintLater = false; rebuild()
    }

    private fun testHookHideDemo() {
        val hs = HashSet<String>()
        hs.add(compKey(apps[0]))
        if (apps.size > 1) hs.add(compKey(apps[1]))
        saveHidden(hs); closeDrawer(); openDrawer()
    }

    private fun testHookHeading(v: String) {
        prefs.edit().putBoolean("map_heading", "1" == v.substring(6)).apply(); LiveMapView.headingUp = "1" == v.substring(6); rebuild()
        h.postDelayed(Runnable {
            if (liveMap == null) return@Runnable
            val l = Location(LocationManager.GPS_PROVIDER)
            l.setLatitude(4.6533); l.setLongitude(-74.0836); l.setBearing(45f); l.setSpeed(12f); l.setTime(System.currentTimeMillis())
            feedMap(l)
        }, 1500L)
    }

    private fun testHookStreet(v: String) {
        val on = v.endsWith("1")
        prefs.edit().putBoolean("map_road_name", on).apply(); LiveMapView.roadLabel = on
        if (!on) RoadName.clear()
        liveMap?.invalidate()
    }

    private fun testHookStreetDemo(v: String) {
        val nm = v.substring(11).replace('_', ' ')   // «_» = espacio (adb corta en los espacios)
        roadDemo = nm.length > 0
        RoadName.demo(if (roadDemo) nm else null, wLat, wLon)
        liveMap?.invalidate()
    }

    private fun testHookMapLabels(v: String) {
        // registro (StradaMapas) con el nombre que la lista de descargas le da a cada archivo de una carpeta
        val folder = v.substring(13)
        Thread(Runnable {
            try {
                for (e in MapDownload.list(folder))
                    android.util.Log.w("StradaMapas", e.path + " = " + e.name)
            } catch (e: Throwable) { android.util.Log.w("StradaMapas", folder + " error " + e) }
        }).start()
    }

    private fun testHookMapMove() {
        // 20 posiciones, una por segundo, a ~43 km/h hacia el noreste (para ver el movimiento suave)
        val la0 = if (!wLat.isNaN()) wLat else 6.2442
        val lo0 = if (!wLon.isNaN()) wLon else -75.5680
        for (i in 0 until 20) {
            val n = i
            h.postDelayed(Runnable {
                val l = Location(LocationManager.GPS_PROVIDER)
                l.setLatitude(la0 + n * 0.000085); l.setLongitude(lo0 + n * 0.000085)
                l.setBearing(45f); l.setSpeed(12f); l.setTime(System.currentTimeMillis())
                feedMap(l)
            }, i * 1000L)
        }
    }

    private fun testHookOdoSim() {
        // 300 posiciones a 25 m una de otra, una por segundo (90 km/h): deben sumar 7,5 km
        val before = odoKm()
        odoLast = null
        val t0 = System.currentTimeMillis()
        var expect = 0f
        var prev: Location? = null
        for (i in 0..300) {
            val l = Location(LocationManager.GPS_PROVIDER)
            l.setLatitude(4.6 + i * 25 / 111320.0); l.setLongitude(-74.08); l.setTime(t0 + i * 1000L)
            odoStep(l)
            if (prev != null) expect += prev.distanceTo(l) / 1000f
            prev = l
        }
        // un salto imposible (50 km en 1 s) no debe sumarse
        val j = Location(LocationManager.GPS_PROVIDER)
        j.setLatitude(5.05); j.setLongitude(-74.08); j.setTime(t0 + 301000L)
        odoStep(j)
        prefs.edit().putFloat("odo_gps_m", prefs.getFloat("odo_gps_m", 0f) + odoPending).apply()
        odoPending = 0f
        updateOilBadge()
        val got = odoKm() - before
        Guard.log("PRUEBA odo-sim: ok=" + (Math.abs(got - expect) < 0.05f && expect > 7) + " sumo=" + got + " esperado=" + expect)
    }

    private fun testHookVerifyApk() {
        val own = verifyApk(File(packageCodePath))
        var other = false
        try { other = verifyApk(File(packageManager.getApplicationInfo("com.android.settings", 0).sourceDir)) } catch (ignored: Throwable) { }
        Guard.log("PRUEBA verificar-apk: propio=" + own + " otro=" + other)
    }

    private fun testHookBackupTest() {
        // ida y vuelta: se guarda una copia, se cambian datos, se restaura y deben volver los de antes
        prefs.edit().putString("car_name", "Carro de prueba").putFloat("odo_base_km", 12345.5f).putInt("accent", 0xFF2D7FF9.toInt()).apply()
        val json = Backup.build(this@Main)
        val f = Backup.save(this@Main, Backup.primary(), "StradaOS-backup-prueba.json", json)
        prefs.edit().putString("car_name", "Otro").putFloat("odo_base_km", 1f).remove("accent").putString("maint", "[]").apply()
        val err = Backup.apply(this@Main, String(Backup.readAll(FileInputStream(f)), charset("UTF-8")))
        val ok = err == null && "Carro de prueba" == prefs.getString("car_name", "") && prefs.getFloat("odo_base_km", 0f) == 12345.5f
            && prefs.getInt("accent", 0) == 0xFF2D7FF9.toInt() && Backup.apply(this@Main, "{\"app\":\"otra\"}") != null
        val found = Backup.find(this@Main).size
        Guard.log("PRUEBA copia: ok=" + ok + " error=" + err + " archivo=" + f + " encontradas=" + found + " usb=" + Backup.removable(this@Main))
        reloadAll()
    }

    private fun testHookBarsDemo() {
        val r = apps[0]
        prefs.edit().putString("dock_2", "fn:music")
            .putString("dock_3", "app:" + ComponentName(r.activityInfo.packageName, r.activityInfo.name).flattenToString())
            .putString("dock_3_name", "Mi app").apply()
        rebuild()
    }

    private fun testHookNavDemo() {
        val nr = Nav.Route()
        nr.pts = doubleArrayOf(4.6533, -74.0836, 4.6562, -74.0807, 4.6590, -74.0780, 4.6615, -74.0810)
        nr.cumDistM = doubleArrayOf(0.0, 455.0, 895.0, 1330.0)
        nr.totalDistM = 1330.0; nr.totalDurS = 180.0
        nr.destName = "Parque Simón Bolívar"; nr.destLat = 4.6615; nr.destLon = -74.0810
        val s0 = Nav.Step(); s0.lat = 4.6533; s0.lon = -74.0836; s0.icon = 0; s0.distM = 455.0; s0.street = "Av. Carrera 50"; s0.instruction = "Continúa por Av. Carrera 50"
        val s1 = Nav.Step(); s1.lat = 4.6562; s1.lon = -74.0807; s1.icon = 6; s1.distM = 440.0; s1.street = "Calle 53"; s1.instruction = "Gira a la izquierda en Calle 53"
        val s2 = Nav.Step(); s2.lat = 4.6615; s2.lon = -74.0810; s2.icon = 9; s2.distM = 0.0; s2.street = ""; s2.instruction = "Llegaste a tu destino"
        nr.steps.add(s0); nr.steps.add(s1); nr.steps.add(s2)
        nr.stepPtIdx = intArrayOf(0, 2, 3)
        Nav.activate(nr)
        LiveMapView.headingUp = true
        val l = Location(LocationManager.GPS_PROVIDER)
        l.setLatitude(4.6540); l.setLongitude(-74.0829); l.setBearing(45f); l.setSpeed(11f); l.setTime(System.currentTimeMillis())
        feedMap(l)
        updateNavHud()
    }

    override fun onBackPressed() {
        if (welcome != null) { welcome!!.skip(); return }   // 2.38: Atrás salta la bienvenida
        if (mirageWallOpen()) { closeMirageWall(); return }   // 2.46: la ventana del fondo de Mirage Glass
        if (videoBig != null && videoCard != null) { videoMode(videoCard!!, 0); return }
        if (liveMap != null && liveMap!!.isExploring()) { liveMap!!.follow(); return }
        if (vpanel != null && vpanel!!.isOpen()) { vpanel!!.close(); return }
        if (ppanel != null && ppanel!!.isOpen()) { if (ppanel!!.isExpanded()) ppanel!!.setExpanded(false) else ppanel!!.close(); return }
        if (settingsView != null) {
            if (settingsSub != null && settingsCat == C_VEHICLE) { settingsBack(); return }
            closeSettings(); return
        }
        closeDrawer() // es la pantalla de inicio: atrás no la cierra
    }

    /**
     * Protección: si el tamaño de la ventana cambia una y otra vez (barras del sistema que aparecen y desaparecen
     * al pedir pantalla completa), StradaOS se reconstruiría sin parar. Tras 5 cambios en 6 s deja de pedir
     * pantalla completa y lo anota en el registro de fallos.
     */
    private fun sizeStorm(w: Int, hh: Int) {
        val now = SystemClock.uptimeMillis()
        if (now - stormStart > 6000) { stormStart = now; stormCount = 0 }
        if (++stormCount >= 5 && !noImmersive) {
            noImmersive = true
            Guard.log("La ventana cambió de tamaño " + stormCount + " veces en 6 s (último " + w + "x" + hh + "): se desactiva la pantalla completa.")
            try { window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_VISIBLE } catch (ignored: Throwable) { }
            try { window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN) } catch (ignored: Throwable) { }
        }
    }
    private var stormStart = 0L
    private var stormCount = 0
    private var noImmersive = false

    private fun immersive() {
        if (noImmersive) return
        // 2.21.1 (PR #26 de wsx79): «Ocultar la barra del sistema» esconde también la barra de navegación (abajo o
        // al costado, como la del Ottocast P3), igual que Waze a pantalla completa; deslizando desde el borde vuelve
        // un momento. Solo desde Android 4.4: antes no existe el modo inmersivo y la barra volvería encima al tocar.
        val nav = if (SDK >= 19 && ::prefs.isInitialized && prefs.getBoolean("hide_navbar", false))
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION else 0
        try {
            var ui = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            ui = ui or View.SYSTEM_UI_FLAG_FULLSCREEN or nav or 0x00001000 /* IMMERSIVE_STICKY, API 19 */
            window.decorView.systemUiVisibility = ui
        } catch (ignored: Exception) { }
        // Android 11+: la barra de navegación y la barra de tareas se esconden (o vuelven) con el método nuevo
        if (SDK >= 30) try { Bars.navigation(window, nav != 0) } catch (ignored: Throwable) { }
    }

    /**
     * Corrección del velocímetro (2.21.1, PR #26 de wsx79): «+3» o «-2» en la unidad que se muestra, «+5%» en
     * porcentaje, para que coincida con el tablero (que casi siempre marca un poco más que el GPS). Solo cambia el
     * número que se ve: el kilometraje y los mantenimientos siguen con la distancia real del GPS.
     */
    private fun speedFix(v: Float): Float {
        if (v < 1) return v
        var out = v
        val o = prefs.getString("speed_offset", "0")!!.trim()
        try {
            if (o.endsWith("%")) out *= 1f + (o.substring(0, o.length - 1).replace("+", "")).toFloat() / 100f
            else out += o.replace("+", "").toFloat()
        } catch (ignored: NumberFormatException) { }
        return Math.max(0f, out)
    }

    /** Al conectar algo por USB: si aún no se eligió cómo conectar el celular y hay varias opciones, se pregunta. */
    private val usbReceiver: BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (prefs.getString("conn_app", null) == null && prefs.getString("aa", null) == null && connCandidates().size > 1 && hasWindowFocus())
                chooseConnection(null)
            else guardUsb()
        }
    }

    private var btPoll = 0
    private var usbTick = 0
    private var themeTick = 0
    private var usbWarned = false

    private fun processRunning(pkg: String): Boolean {
        try {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val ps = am.runningAppProcesses
            if (ps == null) return false
            for (p in ps)
                if (p.processName != null && (p.processName == pkg || p.processName.startsWith(pkg + ":"))) return true
        } catch (ignored: Throwable) { }
        return false
    }

    /** Si EasyConnection quedó corriendo, la cierra; si vuelve, pide al usuario «Forzar detención». */
    private fun guardUsb() {
        // Solo se vigila cuando el usuario eligió OTRA app para conectar el celular.
        var chosen = prefs.getString("conn_app", null)
        if (chosen == null && prefs.getString("aa", null) != null) {
            try { chosen = ComponentName.unflattenFromString(prefs.getString("aa", "")!!)!!.packageName } catch (ignored: Throwable) { }
        }
        if (chosen == null || USB_HOG_SET.contains(chosen) || prefs.getBoolean("allow_easyconn", false)) return
        val am = getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        for (pkg in USB_HOGS) {
            if (!installed(pkg) || !processRunning(pkg)) continue
            // Silencioso: con los datos de EasyConnection borrados, Android Auto funciona aunque siga corriendo.
            try { am.killBackgroundProcesses(pkg) } catch (ignored: Throwable) { }
        }
    }

    /** Bluetooth: sigue revisando aunque StradaOS esté detrás de otra app (Waze, Maps…). */
    private val btTicker: Runnable = object : Runnable {
        override fun run() {
            val b = bt
            if (b != null) {
                b.setAutoCreate(btAutoOn())
                b.connect()
                if (btAutoOn()) trackSource()
                if (b.isConnected()) b.poll(btAutoOn())
            }
            checkAaGone(false)
            h.postDelayed(this, 2000L)
        }
    }

    private val ticker: Runnable = object : Runnable {
        override fun run() {
            if (lastFix > 0 && SystemClock.elapsedRealtime() - lastFix > 6000) setGps(false, 0f)
            else if (lastFix == 0L) setGps(false, 0f)
            if (++usbTick % 5 == 0) guardUsb()
            if (bt != null && bt!!.isConnected() && (++btPoll % 3 == 0 || curTitle == null)) bt!!.refresh()
            // Android 5+: suena música sin canción y sin permiso → el reproductor lo dice (y se quita solo)
            if (trackTv != null && curTitle == null && curArtist == null && wantsNotifAccess() != notifHint) renderTrack()
            // permiso dado pero el sistema no conectó el lector (algunas pantallas): pedirlo otra vez cada minuto
            if (SDK >= 24 && usbTick % 30 == 0 && !MediaListener.connected && Modern.notificationAccess(this@Main)) {
                Modern.rebindListener(this@Main)
                mediaWatcher?.start()
            }
            updatePlayIcon()
            updateStatusIcons()
            if (++themeTick % 30 == 0) {
                val was = themeKey()
                applyTheme()
                if (was != themeKey()) { applyAccent(); rebuild() }
                maybeWeather()
            }
            h.postDelayed(this, 2000L)
        }
    }

    private val timeReceiver: BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) { updateClock() }
    }

    private val pkgReceiver: BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            loadApps()
            refreshStates()
        }
    }

    // ───────────────────────── construcción de la UI ─────────────────────────

    private fun build(W: Int, H: Int) {
        build0(W, H)
        attachVehicle()
        attachPhone()
    }

    private fun build0(W0: Int, H0: Int) {
        var W = W0
        var H = H0
        root!!.removeAllViews()
        idleView = null; idleClock = null; idleDate = null; idleSpeedTv = null; idleGauge = null
        // versión de prueba: simular otra pantalla (p. ej. una ancha de 1920x720 en una tablet)
        val sim = if (packageName.endsWith(".debug")) prefs.getInt("sim_screen", 0) else 0
        if (sim > 0) {
            val r = SIM_W[sim] / SIM_H[sim].toFloat()
            var pw = 0
            var ph = 0
            if (W / H.toFloat() > r) { pw = ((W - H * r) / 2).toInt(); W = (H * r).toInt() }
            else { ph = ((H - W / r) / 2).toInt(); H = (W / r).toInt() }
            root!!.setPadding(pw, ph, pw, ph)
            root!!.setBackgroundColor(Color.BLACK)
            val bg = View(this)
            bg.setBackgroundColor(BG)
            root!!.addView(bg, FrameLayout.LayoutParams(-1, -1))
        } else {
            root!!.setPadding(0, 0, 0, 0)
            root!!.setBackgroundColor(BG)
        }
        // Diseño del inicio (Ajustes → Apariencia → Diseño del inicio)
        val dm = prefs.getString("dock_mode", "normal")
        sideDock = "side" == dm
        compactDock = "compact" == dm
        noDock = "none" == dm   // 2.19 (MIGSGx #12): sin barra; el botón Apps va arriba junto al engranaje
        dockCount = Math.max(4, Math.min(10, prefs.getInt("dock_count", 7)))
        val fs = prefs.getInt("font_size", 1)
        FONT = if (fs == 0) 0.9f else if (fs == 2) 1.12f else if (fs == 3) 1.25f else 1f
        playerLeft = "left" == prefs.getString("player_side", "right")
        showCar = prefs.getBoolean("show_car", true)
        showMap = true   // «ocultar el mapa» del PR #35 queda para más adelante
        if (Nav.active != null && "internal" != prefs.getString("nav_app", null)) {
            Nav.stop(this)
            LiveMapView.headingUp = prefs.getBoolean("map_heading", false)
        }
        // 2.18: ocultar el reproductor (el mapa gana espacio), la velocidad y el servicio (carros sin GPS) y el aceite
        showPlayer = prefs.getBoolean("show_player", true)
        carSpeed = prefs.getBoolean("car_speed", true)
        oilHome = carSpeed && prefs.getBoolean("oil_home", true)
        // barra lateral: del lado del reproductor (como siempre) o fija a la izquierda / derecha (2.17, Druids07)
        val rs = prefs.getString("rail_side", "auto")
        railLeft = "left" == rs || ("right" != rs && playerLeft)
        dockLabels = prefs.getBoolean("dock_labels", true)
        // 2.24: tema premium «Aurora»: su propia distribución (la barra lateral y la compacta no aplican)
        premium = premiumActive()
        Prem.style = if (premium) prefs.getString("premium_theme", Aurora.ID)!! else Aurora.ID
        mapOnly = premium && Prem.mapOnlyOk() && prefs.getBoolean("prem_map_only", false)   // Cobalto y Faro son fijos: sin «Solo mapa»
        // Faro (2.25): qué tan visible es el mapa sobre el fondo. Auto (por defecto): suave en pantallas de alta
        // resolución y más fuerte en las pantallas sencillas de los radios (lado corto ≤ 720 px y densidad baja)
        var fml = prefs.getInt("faro_mapa", -1)
        if (fml < 0) fml = if (simpleScreen()) 1 else 0
        Faro.mapLevel = Math.max(0, Math.min(2, fml))
        if (premium) { sideDock = false; compactDock = false }
        // Lienzo virtual: 1024x600. Con la barra lateral los botones salen de abajo y el lienzo queda más bajo
        // (1128x460): en pantallas bajas y anchas como 1280x480 todo se ve ~30 % más grande.
        // Diseño (2.22, Jorge Morales): Automático = vertical si la pantalla es al menos 20 % más alta que ancha (como
        // siempre). Las pantallas tipo Tesla con barra de clima de fábrica quedan casi cuadradas: ahí se puede forzar.
        boxW = W; boxH = H
        // 2.22: Automático pasa a vertical desde 1,05·H (antes 1,2): en pantallas un poco más altas que anchas el diseño
        // horizontal queda chico en el medio (Jorge Morales). Quien ya tenía StradaOS con una pantalla así se queda en
        // horizontal (se guarda una sola vez); las instalaciones nuevas arrancan en vertical sin tocar Ajustes.
        if (!prefs.getBoolean("layout_mig_222", false)) {
            val me = prefs.edit().putBoolean("layout_mig_222", true)
            if (prefs.getBoolean("setup_done", false) && !prefs.contains("layout_mode") && H >= W * 1.05f && H < W * 1.2f)
                me.putString("layout_mode", "horizontal")
            me.apply()
        }
        val lmode = prefs.getString("layout_mode", "auto")
        vertical = if ("vertical" == lmode) canVertical(W, H) else "horizontal" != lmode && H >= W * 1.05f
        if (vertical) sideDock = false   // en vertical la barra va abajo (la lateral le quitaría ancho al mapa)
        if (premium) sideDock = false
        // Vertical bajo (2.22, Jorge Morales: Tesla con barra de clima, ~768×880): menos de 900 de alto en el lienzo de
        // 720 de ancho. La barra de botones normal se vuelve compacta para que el mapa tenga espacio. Las verticales de
        // siempre (768×1024 = 960, 1080×1920 = 1280) no cambian.
        shortVertical = vertical && H / (W / 720f) < 900
        if (shortVertical && !noDock) compactDock = true
        var dw = 1024f + (if (sideDock) RAIL + 8 else 0f)
        var dh = if (sideDock) 460f else 600f
        s = Math.min(W / dw, H / dh)
        if (vertical) buildVerticalMetrics(W, H)
        else {
        // pantallas más anchas que el lienzo (p. ej. 12,3" 1920x720): el mapa del centro se queda con el espacio extra
        ex = Math.max(0f, W / s - dw)
        if (ex < 24) ex = 0f
        // con la barra lateral en pantallas que no son tan bajas (p. ej. 1024x600) las tarjetas crecen hasta llenar
        // el alto, en vez de dejar franjas vacías arriba y abajo
        if (sideDock && H / s > dh + 1) dh = H / s
        uiS = Math.min(W / 1024f, H / 600f)
        boardH = dh
        ox = if (sideDock && railLeft) RAIL + 8 else 0f   // la barra lateral, por defecto del lado del reproductor (el del conductor)
        // compacta (2.17, Druids07): más baja que antes (500), con menos espacio arriba y abajo
        dockTop = if (sideDock) dh else if (noDock) 600f else if (compactDock) 512f else 456f
        cardH = if (sideDock) dh - 80 else dockTop - 76
        mapY = 64f
        rowY = 64f
        mapH = cardH
        insL = 0f
        insR = 0f
        }
        if (vertical) dh = boardH
        if (premium) premiumMetrics() else layoutColumns()
        window.setBackgroundDrawable(ColorDrawable(if (sim > 0) Color.BLACK else if (premium) Prem.base(LIGHT) else BG))
        if (premium) {
            // fondo con el arco difuminado y el grano (pintado una vez, a media resolución)
            premBg = Prem.background(Math.max(1, W), Math.max(1, H), LIGHT, RED)
            val ab = android.graphics.drawable.BitmapDrawable(resources, premBg)
            premBgHolder = if (sim > 0 && root!!.childCount > 0) root!!.getChildAt(0) else root
            premBgHolder!!.setBackground(ab)
        } else { premBg = null; premBgHolder = null }
        board = FrameLayout(this)
        val blp = FrameLayout.LayoutParams(((dw + ex) * s).toInt(), (dh * s).toInt())
        blp.gravity = Gravity.CENTER
        root!!.addView(board, blp)

        if (!sideDock && !noDock && !premium) {
            // franja del dock a todo el ancho (aunque la pantalla no sea 1024x600)
            val dockBg = View(this)
            dockBg.setBackgroundColor(DOCK)
            val dlp = FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                    (H - ((H - dh * s) / 2 + dockTop * s)).toInt() + 1)
            dlp.gravity = Gravity.BOTTOM
            root!!.addView(dockBg, 0, dlp)
        }

        carbMaintBox = null; carbRpm = null
        cardsClock = false; cdMaintBox = null; cdPlayerOuter = null; cdPlayerTab = null; cdPosTv = null; cdDurTv = null
        cdVolTv = null; cdCityTv = null; cdTopWxTv = null; cdWxIc = null; cdMapShadow = null
        cdAnim?.cancel(); cdAnim = null
        mgClock = false; mgGauge = null; mgStatusTv = null; mgMapCorners = null; mgWinCard = null; mgNavRow = null; mgWxIc = null; mgWxTv = null
        mgWxDesc = null; mgWxHiLo = null; mgMaintTv = null; mgMaintLeftTv = null; mgMaintIc = null; mgSpeedHead = null
        mgLink?.removeSurface(); mgLink = null
        ckClock = false; ckGauge = null; ckLogo = null; ckRing = null; ckHoleMask = null; ckTap = null; ckDot = null
        ckMapUi = null; ckMaintBox = null; ckWxIc = null; ckWxTv = null; ckCityTv = null
        ckAnim?.cancel(); ckAnim = null
        liveMap?.clearHoleFocus()
        if (premium) buildPremium()
        else {
            buildTop()
            buildCarCard()
            buildAaCard()
            buildAudioCard()
            if (!noDock) buildDock()
        }
        if (!showMap) updateNavHud()
        // vertical con solo la tarjeta del vehículo: flota encima del mapa
        if (!premium && vertical && showCar && !showPlayer && carCard != null) carCard!!.bringToFront()

        drawer = null
        settingsView = null
        updateClock()
        refreshStates()
        updateStatusIcons()
        showWeather()
        if (settingsCat >= 0) showSettings(settingsCat)
    }

    private var boxW = 0
    private var boxH = 0
    private var shortVertical = false

    private fun buildVerticalMetrics(W: Int, H: Int) {
        s = W / 720f
        val dh = H / s
        ex = (720 - 1024).toFloat()   // negativo: lo que va pegado a la derecha se corre hacia adentro
        uiS = s
        boardH = dh
        ox = 0f
        val dockH = if (noDock) 0f else if (compactDock) 88f else 144f
        dockTop = dh - dockH
        val avail = dockTop - 12 - 64   // del borde de arriba del mapa al borde de abajo de las tarjetas
        mapY = 64f
        insL = 0f
        insR = 0f
        if (!showMap) {
            mapH = 0f
            if (showCar && !showPlayer) {
                cardH = Math.min(440f, avail)
                rowY = mapY + (avail - cardH) * 0.5f
            } else {
                cardH = avail
                rowY = mapY
            }
        } else if (showCar && showPlayer && shortVertical) {
            // vertical bajo: tarjetas más bajas para que el mapa quede de un tamaño parecido al de ellas
            cardH = Math.max(330f, Math.min(360f, avail * 0.5f))
            mapH = avail - cardH - 12
            rowY = mapY + mapH + 12
        } else if (showCar && showPlayer) {
            // mapa arriba, y debajo el vehículo y el reproductor lado a lado
            cardH = Math.max(380f, Math.min(470f, avail * 0.38f))
            if (avail - cardH - 12 < 170) cardH = Math.max(300f, avail - 12 - 170)
            mapH = avail - cardH - 12
            rowY = mapY + mapH + 12
        } else if (showPlayer) {
            // solo el reproductor: una franja ancha debajo del mapa
            cardH = 156f
            mapH = avail - cardH - 12
            rowY = mapY + mapH + 12
        } else if (showCar) {
            // solo el vehículo: el mapa ocupa todo y la tarjeta flota en una esquina de abajo
            mapH = avail
            cardH = Math.min(380f, avail - 24)
            rowY = mapY + mapH - 12 - cardH
            if (playerLeft) insR = 312f else insL = 312f
        } else {
            mapH = avail
            cardH = 380f
            rowY = mapY
        }
    }

    private fun layoutColumns() {
        if (!showMap) {
            mapX = 16f; mapW = 0f
            if (vertical) {
                if (showCar && showPlayer) {
                    audW = 688f - 300 - 12
                    carX = if (playerLeft) 16f + audW + 12 else 16f
                    audX = if (playerLeft) 16f else 16f + 300 + 12
                } else {
                    audW = 688f
                    audX = 16f
                    carX = (720 - 300) * 0.5f
                }
                return
            }
            val content = 1024 + ex
            val x0 = ox + 16
            if (showCar && showPlayer) {
                val carW = 300f
                audW = Math.max(248f, content - 32 - 12 - carW)
                carX = if (playerLeft) x0 + audW + 12 else x0
                audX = if (playerLeft) x0 else x0 + carW + 12
            } else if (showPlayer) {
                audW = content - 32
                audX = x0
                carX = x0
            } else {
                audW = 248f
                audX = x0
                carX = x0 + Math.max(0f, (content - 32 - 300) * 0.5f)
            }
            return
        }
        if (vertical) {
            mapX = 16f
            mapW = 688f
            if (showCar && showPlayer) {
                audW = 688f - 300 - 12
                carX = if (playerLeft) 16f + audW + 12 else 16f
                audX = if (playerLeft) 16f else 16f + 300 + 12
            } else {
                audW = 688f
                audX = 16f
                carX = if (playerLeft) 16f + 688 - 12 - 300 else 16f + 12
            }
            return
        }
        val content = 1024 + ex
        audW = if (showCar) 248f else 300f
        val carW = if (showCar) 300f else 0f
        val audSlot = if (showPlayer) audW else 0f
        val leftW = if (playerLeft) audSlot else carW
        val rightW = if (playerLeft) carW else audSlot
        val x0 = ox + 16
        mapX = x0 + (if (leftW > 0) leftW + 12 else 0f)
        mapW = content - 32 - leftW - rightW - (if (leftW > 0) 12 else 0) - (if (rightW > 0) 12 else 0)
        val rightX = mapX + mapW + 12
        carX = if (playerLeft) rightX else x0
        audX = if (playerLeft) x0 else rightX
    }

    private fun buildTop() {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.isBaselineAligned = true
        timeTv = tv("", 30f, TEXT, true)
        dateTv = tv("", 14f, MUTED, false)
        dateTv!!.setPadding((12 * s).toInt(), 0, 0, 0)
        row.addView(timeTv)
        row.addView(dateTv)
        topSpeedTv = null
        if (!showCar && carSpeed && !prefs.getBoolean("map_gauge", false)) {
            // sin tarjeta del vehículo, la velocidad se muestra aquí
            topSpeedTv = tv("", 15f, TEXT, true)
            topSpeedTv!!.setPadding((16 * s).toInt(), 0, 0, 0)
            row.addView(topSpeedTv)
        }
        topOilTv = null
        topIconName = null
        if (!showCar && oilHome) {
            // …y también el aceite (toca para abrir su menú), para que no se pierda al ocultar la tarjeta
            topOilTv = tv("", 13f, TEXT, true)
            topOilTv!!.setBackground(round(CIRCLE, 12f))
            topOilTv!!.setPadding((10 * s).toInt(), (4 * s).toInt(), (12 * s).toInt(), (4 * s).toInt())
            setTopIcon("water_drop")
            topOilTv!!.compoundDrawablePadding = (6 * s).toInt()
            val olp = LinearLayout.LayoutParams(-2, -2)
            olp.leftMargin = (14 * s).toInt()
            row.addView(topOilTv, olp)
            topOilTv!!.setOnClickListener { badgeMenu() }
        }
        val pill = LinearLayout(this)
        pill.gravity = Gravity.CENTER_VERTICAL
        pill.setBackground(round(CIRCLE, 14f))
        pill.setPadding((8 * s).toInt(), (4 * s).toInt(), (11 * s).toInt(), (4 * s).toInt())
        val pIcBox = FrameLayout(this)
        pIcBox.setBackground(round(RED, 8f))
        topNavIc = Nav.ManeuverView(this)
        pIcBox.addView(topNavIc, FrameLayout.LayoutParams(-1, -1))
        pill.addView(pIcBox, LinearLayout.LayoutParams((22 * s).toInt(), (22 * s).toInt()))
        topNavDistTv = tv("", 13f, TEXT, true)
        topNavDistTv!!.setPadding((7 * s).toInt(), 0, 0, 0)
        pill.addView(topNavDistTv)
        val plp = LinearLayout.LayoutParams(-2, -2)
        plp.leftMargin = (12 * s).toInt()
        plp.gravity = Gravity.CENTER_VERTICAL
        pill.visibility = View.GONE
        pill.setOnClickListener { openNavMenu() }
        topNavPill = pill
        row.addView(pill, plp)
        placeWrap(board!!, row, ox + 24, 10f)

        val right = LinearLayout(this)
        right.gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
        weatherBox = LinearLayout(this)
        weatherBox!!.gravity = Gravity.CENTER_VERTICAL
        weatherIc = icon("cloud", 20f)
        weatherBox!!.addView(weatherIc, LinearLayout.LayoutParams((20 * s).toInt(), (20 * s).toInt()))
        weatherTv = tv("", 15f, TEXT, true)
        weatherTv!!.setPadding((6 * s).toInt(), 0, 0, 0)
        weatherBox!!.addView(weatherTv)
        weatherCityTv = tv("", 13f, MUTED, false)
        weatherCityTv!!.setPadding((6 * s).toInt(), 0, (14 * s).toInt(), 0)
        weatherBox!!.addView(weatherCityTv)
        val sep = View(this)
        sep.setBackgroundColor(BTN)
        weatherBox!!.addView(sep, LinearLayout.LayoutParams(Math.max(1, s.toInt()), (18 * s).toInt()))
        if (!showCar || vertical) sep.visibility = View.GONE   // sin saludo, sin separador
        if (vertical) {
            // en vertical no caben la ciudad ni el saludo: quedan la hora, la fecha corta, el clima y los íconos
            weatherCityTv!!.visibility = View.GONE
            if (!showCar) dateTv!!.visibility = View.GONE
        }
        weatherBox!!.visibility = View.GONE
        weatherBox!!.setOnClickListener { showWeatherDetail() }
        // Íconos de Wi-Fi y Bluetooth (2.17, Reinaldo y Daniel): ver si están activos sin abrir los ajustes
        wifiIc = null
        btIc = null
        addCarData(right)
        if (prefs.getBoolean("status_icons", true)) {
            val st = LinearLayout(this)
            st.gravity = Gravity.CENTER_VERTICAL
            st.setPadding(0, 0, (8 * s).toInt(), 0)
            wifiIc = statusIcon(st, "wifi", Runnable { toggleWifi() },
                Runnable { openSettingsPage(Settings.ACTION_WIFI_SETTINGS, Runnable { openSystemSettings() }) })
            btIc = statusIcon(st, "bluetooth", Runnable { toggleBt() },
                Runnable {
                    if (clwBt) openSlot(1)
                    else openSettingsPage(Settings.ACTION_BLUETOOTH_SETTINGS, Runnable { openSlot(1) })
                })
            right.addView(st)
        }
        right.addView(weatherBox)
        greetTv = tv("", 15f, SOFT, false)
        greetTv!!.setPadding((14 * s).toInt(), 0, 0, 0)
        right.addView(greetTv)
        // sin la tarjeta del vehículo, la velocidad y el aceite ocupan la barra de arriba: el saludo se oculta
        if (!showCar || vertical) greetTv!!.visibility = View.GONE
        place(board!!, right, ox + 400 + ex - (if (noDock) 50 else 0), 14f, 552f, 32f)
        // #81 (shaharyarz): la fecha y la velocidad van alineadas por la base del texto de la hora; el clima y el saludo
        // iban centrados en su caja y quedaban ~6 px más altos. Se bajan a la misma línea (con la métrica real de la
        // fuente, así cuadra también con los textos más grandes). Wi-Fi, Bluetooth y el engranaje no se mueven.
        val leftBase = 10 * s - timeTv!!.paint.fontMetrics.ascent
        alignToBase(weatherBox!!, weatherTv!!, 20 * s, 14 * s, 32 * s, leftBase)
        alignToBase(greetTv!!, greetTv!!, 0f, 14 * s, 32 * s, leftBase)
        if (noDock) {
            val appsBtn = circleIcon("apps", 40f, 22f, CIRCLE)
            place(board!!, appsBtn, ox + 914 + ex, 12f, 40f, 40f)
            appsBtn.setOnClickListener { openDrawer() }
        }
        val gear = circleIcon("settings", 40f, 22f, CIRCLE)
        place(board!!, gear, ox + 964 + ex, 12f, 40f, 40f)
        gear.setOnClickListener { openSettings() }
        greetTv!!.setOnClickListener { openSettings() }
    }

    /**
     * Corre «box» (centrado en una fila de alto rowH que empieza en rowTop) para que la base del texto «t» quede en
     * targetBase. minH = alto mínimo de la caja (p. ej. el de un ícono a su lado).
     */
    private fun alignToBase(box: View, t: TextView, minH: Float, rowTop: Float, rowH: Float, targetBase: Float) {
        try {
            val fm = t.paint.fontMetrics
            val th = fm.descent - fm.ascent
            val bh = Math.max(th, minH)
            val base = rowTop + (rowH - bh) / 2f + (bh - th) / 2f - fm.ascent
            box.translationY = Math.max(-16 * s, Math.min(16 * s, targetBase - base))
        } catch (ignored: Throwable) { }
    }

    private fun statusIcon(parent: LinearLayout, name: String, tap: Runnable, hold: Runnable): ImageView {
        val f = FrameLayout(this)
        val iv = icon(name, 20f)
        iv.tag = name
        val lp = FrameLayout.LayoutParams((20 * s).toInt(), (20 * s).toInt())
        lp.gravity = Gravity.CENTER
        f.addView(iv, lp)
        parent.addView(f, LinearLayout.LayoutParams((36 * s).toInt(), (32 * s).toInt()))
        f.setOnClickListener { tap.run() }
        f.setOnLongClickListener { hold.run(); true }
        return iv
    }

    private fun setStatusIcon(iv: ImageView, state: Int, on: String, off: String, connected: String) {
        val box = iv.parent as View
        if (state < 0) { box.visibility = View.GONE; return }
        box.visibility = View.VISIBLE
        val name = if (state == 0) off else if (state == 2) connected else on
        if (name != iv.tag) {
            iv.setImageBitmap(asset("ic/" + name + ".png"))
            iv.tag = name
        }
        iv.alpha = if (state == 2) 1f else 0.45f
    }

    /** Arriba: Wi-Fi y Bluetooth (atenuado = encendido sin conexión; tachado = apagado). */
    private fun updateStatusIcons() {
        wifiIc?.let { setStatusIcon(it, wifiState(), "wifi", "wifi_off", "wifi") }
        btIc?.let { setStatusIcon(it, btState(), "bluetooth", "bluetooth_disabled", "bluetooth_connected") }
    }

    private val statusRefresh: Runnable = Runnable { updateStatusIcons() }

    private fun wifiMgr(): android.net.wifi.WifiManager? {
        try { return applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager }
        catch (e: Throwable) { return null }
    }

    /** -1 sin Wi-Fi, 0 apagado, 1 encendido sin conexión, 2 conectado. */
    private fun wifiState(): Int {
        try {
            val wm = wifiMgr() ?: return -1
            if (!wm.isWifiEnabled) return 0
            val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
            val ni = cm?.getNetworkInfo(android.net.ConnectivityManager.TYPE_WIFI)
            return if (ni != null && ni.isConnected) 2 else 1
        } catch (e: Throwable) { return -1 }
    }

    /**
     * -1 sin Bluetooth, 0 apagado, 1 encendido sin celular, 2 celular conectado. En pantallas Clinkway el Bluetooth es
     * un módulo aparte de Android: el estado sale de su servicio (nunca «apagado»).
     */
    private fun btState(): Int {
        try {
            if (clwBt) {
                val a = if (bt != null) bt!!.a2dp() else null
                return if (a != null && a) 2 else 1
            }
            val ad = android.bluetooth.BluetoothAdapter.getDefaultAdapter() ?: return -1
            if (!ad.isEnabled) return 0
            for (p in intArrayOf(2 /* A2DP */, 1 /* HEADSET */, 11 /* A2DP_SINK */, 16 /* HEADSET_CLIENT */)) {
                try { if (ad.getProfileConnectionState(p) == android.bluetooth.BluetoothProfile.STATE_CONNECTED) return 2 }
                catch (ignored: Throwable) { }
            }
            return 1
        } catch (e: Throwable) { return -1 }
    }

    private fun toggleWifi() {
        val wm = wifiMgr() ?: return
        val on = wm.isWifiEnabled
        if (on && wifiState() == 2) {
            TB(this, dlg()).setTitle("¿Apagar el Wi-Fi?")
                .setMessage("La pantalla se queda sin internet (mapa en vivo, clima y actualizaciones).")
                .setPositiveButton("Apagar") { d, w -> setWifi(wm, false) }
                .setNegativeButton("Cancelar", null).show()
        } else setWifi(wm, !on)
    }

    private fun setWifi(wm: android.net.wifi.WifiManager, v: Boolean) {
        var ok = false
        try { ok = wm.setWifiEnabled(v) } catch (ignored: Throwable) { }
        if (!ok) {
            toast("Esta pantalla no deja cambiar el Wi-Fi desde otra app: abre sus ajustes")
            openSettingsPage(Settings.ACTION_WIFI_SETTINGS, Runnable { openSystemSettings() })
        } else toast(if (v) "Encendiendo el Wi-Fi…" else "Wi-Fi apagado")
        h.postDelayed(statusRefresh, 800L)
        h.postDelayed(statusRefresh, 3000L)
    }

    private fun toggleBt() {
        if (clwBt) { openSlot(1); return }
        val ad = try { android.bluetooth.BluetoothAdapter.getDefaultAdapter() } catch (e: Throwable) { return }
        if (ad == null) return
        val on = ad.isEnabled
        if (on && btState() == 2) {
            TB(this, dlg()).setTitle("¿Apagar el Bluetooth?")
                .setMessage("Se desconecta el celular (música y llamadas).")
                .setPositiveButton("Apagar") { d, w -> setBt(ad, false) }
                .setNegativeButton("Cancelar", null).show()
        } else setBt(ad, !on)
    }

    private fun setBt(ad: android.bluetooth.BluetoothAdapter, v: Boolean) {
        var ok = false
        try { ok = if (v) ad.enable() else ad.disable() } catch (ignored: Throwable) { }
        if (!ok) {
            toast("Esta pantalla no deja cambiar el Bluetooth desde otra app: abre sus ajustes")
            openSettingsPage(Settings.ACTION_BLUETOOTH_SETTINGS, Runnable { openSlot(1) })
        } else toast(if (v) "Encendiendo el Bluetooth…" else "Bluetooth apagado")
        h.postDelayed(statusRefresh, 800L)
        h.postDelayed(statusRefresh, 3000L)
    }

    /**
     * Abre una pantalla de los Ajustes de Android (Wi-Fi, Bluetooth). En Android 10+, si el launcher de fábrica no
     * muestra los Ajustes de Android, no se abren (lección de la TS10: quedaba todo en negro) y se usa la alternativa.
     */
    private fun openSettingsPage(action: String, fallback: Runnable) {
        if (SDK >= 29) {
            var aospVisible = false
            for (r in apps) if ("com.android.settings" == r.activityInfo.packageName) { aospVisible = true; break }
            if (!aospVisible) { fallback.run(); return }
        }
        try { startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (e: Throwable) { fallback.run() }
    }

    private fun buildCarCard() {
        val card = card(carX, rowY, 300f, cardH, CARD)
        carCard = card
        // barra de abajo compacta: la foto crece y la velocidad baja; sin velocidad (carros sin GPS) la foto llena el resto
        // 2.20: velocímetro analógico o mixto: el recuadro de la velocidad crece 70 y la foto se achica lo mismo
        val speedo = if (carSpeed) prefs.getInt("speedo", 0) else 0
        // 2.20.1: el velocímetro analógico ocupa todo el ancho y el mantenimiento va debajo, dentro del arco
        // el recuadro y la foto quedan del tamaño de la 2.20; adentro, velocímetro centrado y barrita de mantenimiento abajo
        val gx = if (speedo > 0) 70f else 0f
        val dy = cardH - 380 + (if (carSpeed) 0 else 130) - gx
        carTv = tv(carName(), 20f, TEXT, true)
        place(card, carTv!!, 20f, 16f, 260f, 26f)
        val chip = tv(prefs.getString("car_tag", ""), 11f, Color.WHITE, true)
        chipTv = chip
        chip.setPadding((8 * s).toInt(), (3 * s).toInt(), (8 * s).toInt(), (3 * s).toInt())
        chip.setBackground(round(RED, 8f))
        chip.visibility = if (prefs.getString("car_tag", "")!!.trim().length == 0) View.GONE else View.VISIBLE
        placeWrap(card, chip, 20f, 46f)

        val photo = CarPhoto.load(this)
        if (photo != null) {
            val car = ImageView(this)
            // 2.18: una foto con fondo (sin recortar) llena el recuadro con esquinas redondas; la recortada, como siempre
            var cutout = false
            try { cutout = CarPhoto.hasTransparency(photo) } catch (ignored: Throwable) { }
            if (cutout) car.setImageBitmap(photo)
            else car.setImageBitmap(CarPhoto.cardCrop(photo, (264 * s).toInt(), ((160 + dy) * s).toInt(), 16 * s))
            car.scaleType = ImageView.ScaleType.FIT_CENTER
            place(card, car, 18f, 78f, 264f, 160 + dy)
            car.setOnLongClickListener {
                photoMenu(); true
            }
        } else {
            val ph = LinearLayout(this)
            ph.orientation = LinearLayout.VERTICAL
            ph.gravity = Gravity.CENTER
            ph.setBackground(round(INNER, 16f))
            val ic = icon("directions_car", 72f)
            ic.alpha = 0.35f
            ph.addView(ic, LinearLayout.LayoutParams((72 * s).toInt(), (72 * s).toInt()))
            val t = tv("Toca para poner la foto de tu vehículo", 12f, MUTED, false)
            t.setSingleLine(false)   // con fuentes anchas (Samsung) se salía por la izquierda
            t.maxLines = 2
            t.gravity = Gravity.CENTER
            t.setPadding((12 * s).toInt(), (6 * s).toInt(), (12 * s).toInt(), 0)
            ph.addView(t, LinearLayout.LayoutParams(-1, -2))
            if (152 + dy < 110) t.visibility = View.GONE   // con el velocímetro analógico el recuadro es bajo
            place(card, ph, 18f, 82f, 264f, 152 + dy)
            ph.setOnClickListener { pickPhoto() }
        }

        val box = FrameLayout(this)
        box.setBackground(round(INNER, 16f))
        place(card, box, 12f, 250 + dy, 276f, 118 + gx)
        if (!carSpeed) box.visibility = View.GONE   // se arma igual: setGps y el kilometraje siguen funcionando

        val lbl = LinearLayout(this)
        lbl.gravity = Gravity.CENTER_VERTICAL
        val sp = icon("speed", 16f)
        sp.alpha = 0.6f
        lbl.addView(sp, LinearLayout.LayoutParams((16 * s).toInt(), (16 * s).toInt()))
        val vl = tv("Velocidad", 13f, MUTED, false)
        vl.setPadding((6 * s).toInt(), 0, 0, 0)
        lbl.addView(vl)
        placeWrap(box, lbl, 16f, 12f)

        val g = LinearLayout(this)
        g.gravity = Gravity.CENTER_VERTICAL
        gpsDot = View(this)
        gpsDot!!.setBackground(round(MUTED, 4f))
        g.addView(gpsDot, LinearLayout.LayoutParams((8 * s).toInt(), (8 * s).toInt()))
        gpsTv = tv("GPS", 11f, MUTED, false)
        gpsTv!!.setPadding((6 * s).toInt(), 0, 0, 0)
        g.addView(gpsTv)
        g.gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
        place(box, g, 120f, 12f, 140f, 18f)

        val sv = LinearLayout(this)
        sv.isBaselineAligned = true
        speedTv = tv("0", 56f, TEXT, true)
        val kmh = tv(if (useMph()) "mph" else "km/h", 15f, MUTED, false)
        kmh.setPadding((8 * s).toInt(), 0, 0, 0)
        sv.addView(speedTv)
        sv.addView(kmh)
        placeWrap(box, sv, 16f, 34f)
        carGauge = null
        if (speedo > 0) {
            lbl.visibility = View.GONE
            sv.visibility = View.GONE
            carGauge = Gauge(this, s)
            carGauge!!.setColors(RED, TEXT, SOFT)
            carGauge!!.setUnit(useMph())
            carGauge!!.setNumber(speedo == 2)
            // Velocímetro centrado, lo más grande que quepa; debajo (afuera del velocímetro) la barrita del mantenimiento
            val bh = 118 + gx
            val barH = 32f
            val gaugeH = if (oilHome) bh - barH - 8 else bh - 6
            carGauge!!.setCompact(true)
            place(box, carGauge!!, 4f, 3f, 268f, gaugeH)
            g.gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
            gpsTv!!.setTextSize(TypedValue.COMPLEX_UNIT_PX, gpsTv!!.textSize * 10f / 11f)
            box.removeView(g)   // ya estaba puesto: se vuelve a poner en la esquina de arriba a la derecha, fuera del aro
            place(box, g, 178f, 4f, 90f, 16f)
            if (oilHome) buildOilStrip(box, 10f, bh - barH - 6, 256f, barH)
        }
        if (oilHome && speedo == 0) buildOilBadge(box, 0f, 0f)
        if (!oilHome) { oilValTv = null; oilBar = null; oilBarBg = null; oilLblTv = null; oilIc = null }
        // Oculta: se arma igual (la velocidad y el aceite siguen actualizándose sin fallar) pero no se muestra.
        if (!showCar) board!!.removeView(card)
        setGps(false, 0f)
    }

    // ───────────────────────── recordatorio de cambio de aceite ─────────────────────────
    // StradaOS no puede leer el odómetro del tablero, así que lo estima: el usuario escribe el kilometraje una vez
    // y StradaOS le suma la distancia recorrida que mide el GPS. Todo se guarda en km; se muestra en km o millas.

    private var oilValTv: TextView? = null
    private var oilLblTv: TextView? = null
    private var oilIc: ImageView? = null
    private var oilBar: View? = null
    private var oilBarBg: View? = null
    private var odoLast: Location? = null
    private var odoPending = 0f
    private var odoSavedAt = 0L

    private fun odoKm(): Float = prefs.getFloat("odo_base_km", 0f) + prefs.getFloat("odo_gps_m", 0f) / 1000f
    private fun oilOn(): Boolean = prefs.getBoolean("oil_on", false)
    private fun oilNextKm(): Float = prefs.getFloat("oil_last_km", 0f) + prefs.getFloat("oil_interval_km", 5000f)
    // Unidad de los mantenimientos (aceite, tareas, kilometraje del tablero). Todo se guarda en km; esto es lo que se
    // muestra y se pide. #87 (RGalindo2004): puede ser distinta de la de la velocidad (carro importado que marca millas).
    private fun toUnit(km: Float): Float = if (maintMiles()) km * 0.621371f else km
    private fun fromUnit(v: Float): Float = if (maintMiles()) v / 0.621371f else v
    private fun unit(): String = if (maintMiles()) "mi" else "km"

    /** Millas en los mantenimientos: lo elegido en Tu vehículo → Unidades → Mantenimientos, o lo mismo que la velocidad. */
    private fun maintMiles(): Boolean {
        val u = prefs.getString("maint_unit", "same")
        if ("mi" == u) return true
        if ("km" == u) return false
        return useMph()
    }
    private fun fmtDist(km: Float): String {
        return I18n.integer(Math.round(toUnit(km)).toLong()) + " " + unit()
    }

    /** Distancia medida por el GPS (también con StradaOS detrás de otras apps). */
    private val odoListener: LocationListener = object : LocationListener {
        override fun onLocationChanged(l: Location) {
            try { odoStep(l) } catch (ignored: Throwable) { }
        }
        override fun onStatusChanged(p: String, st: Int, e: Bundle?) { }
        override fun onProviderEnabled(p: String) { }
        override fun onProviderDisabled(p: String) { }
    }

    private fun odoStep(l: Location) {
        if (!validLoc(l)) return
        if (!odoNeeded()) return
        // con el escáner OBD entregando la velocidad, la distancia la pone el escáner (#52): el GPS no suma, pero
        // sigue la posición para no sumar de golpe el tramo recorrido cuando el escáner se desconecte
        if (obdDistOn()) { odoLast = l; return }
        if (l.hasAccuracy() && l.accuracy > 40) return
        val last = odoLast
        if (last == null) { odoLast = l; return }
        val d = last.distanceTo(l)
        val dt = Math.max(1f, (l.time - last.time) / 1000f)
        if (d < 20) return                                 // ruido del GPS con el carro quieto
        if (d / dt > 70) { odoLast = l; return }           // salto imposible (> 250 km/h): se descarta
        odoLast = l
        odoAdd(d)
    }

    /** Suma metros al kilometraje estimado; se guarda cada 200 m o cada minuto. */
    private fun odoAdd(d: Float) {
        odoPending += d
        val now = SystemClock.elapsedRealtime()
        if (odoPending >= 200 || now - odoSavedAt > 60000) {
            prefs.edit().putFloat("odo_gps_m", prefs.getFloat("odo_gps_m", 0f) + odoPending).apply()
            odoPending = 0f
            odoSavedAt = now
            updateOilBadge()
        }
    }

    private var odoRunning = false

    /** El auto simulado no cuenta para el kilometraje ni la velocidad (salvo el ajuste de prueba). */
    private fun obdDemoAddr(): Boolean {
        return "demo" == prefs.getString("obd_addr", "demo") && !obdSpeedDemo &&
            !(packageName.endsWith(".debug") && prefs.getBoolean("obd_speed_demo", false))
    }

    /** El escáner está entregando la velocidad ahora (lectura de hace menos de 3 s). */
    private fun obdDistOn(): Boolean {
        return obdOn() && Obd.status == Obd.LIVE && Obd.SPEED.has() &&
            SystemClock.elapsedRealtime() - Obd.SPEED.at <= 3000 && !obdDemoAddr()
    }

    /** El odómetro del auto llegó por el escáner hace poco (PID A6): el kilometraje es el del tablero, no estimado. */
    private fun odoFromCar(): Boolean {
        return obdOn() && Obd.ODO.has() && Obd.ODO.value > 0 && SystemClock.elapsedRealtime() - Obd.ODO.at < 120000 &&
            !obdDemoAddr()
    }

    /**
     * #52: kilometraje con el escáner OBD, sin internet. Si el auto entrega su odómetro (PID A6) se toma tal cual;
     * si no, se suma lo recorrido con la velocidad del escáner (la misma que usa el tablero, así que se aleja menos
     * del odómetro real que el GPS). Se llama con cada lectura del escáner y al volver a StradaOS.
     */
    private fun odoFromObd() {
        val m = Obd.takeDistance()
        if (!obdOn() || obdDemoAddr()) return
        if (odoFromCar()) {
            val km = Obd.ODO.value
            if (Math.abs(km - prefs.getFloat("odo_base_km", -1f)) >= 0.1f || prefs.getFloat("odo_gps_m", 0f) != 0f || odoPending != 0f) {
                odoPending = 0f
                prefs.edit().putFloat("odo_base_km", km).putFloat("odo_gps_m", 0f).apply()
                updateOilBadge()
            }
            return
        }
        if (m > 0 && odoNeeded()) odoAdd(m.toFloat())
    }

    /** Solo escucha el GPS en segundo plano si el recordatorio está activo. */
    private fun startOdo() {
        val want = odoNeeded()
        if (want == odoRunning) return
        try {
            if (want) lm!!.requestLocationUpdates(LocationManager.GPS_PROVIDER, 2000L, 10f, odoListener)
            else lm!!.removeUpdates(odoListener)
            odoRunning = want
        } catch (ignored: Throwable) { }
        odoLast = null
    }

    private fun buildOilBadge(box: FrameLayout, oy: Float, ox: Float) {
        val sep = View(this)
        sep.setBackgroundColor(BTN)
        place(box, sep, 166 + ox, 40 + oy, 1f, 62f)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        val top = LinearLayout(this)
        top.gravity = Gravity.CENTER_VERTICAL
        val ic = icon("water_drop", 13f)
        ic.alpha = 0.6f
        top.addView(ic, LinearLayout.LayoutParams((13 * s).toInt(), (13 * s).toInt()))
        val t = tv("Aceite", 11f, MUTED, false)
        t.setPadding((4 * s).toInt(), 0, 0, 0)
        t.ellipsize = android.text.TextUtils.TruncateAt.END
        top.addView(t, LinearLayout.LayoutParams(0, -2, 1f))
        oilLblTv = t
        oilIc = ic
        col.addView(top)
        oilValTv = tv("", 14f, TEXT, true)
        oilValTv!!.setPadding(0, (5 * s).toInt(), 0, (6 * s).toInt())
        col.addView(oilValTv)
        val bar = FrameLayout(this)
        oilBarBg = bar
        bar.background = round(BTN, 2f)
        oilBar = View(this)
        bar.addView(oilBar, FrameLayout.LayoutParams(0, -1))
        col.addView(bar, LinearLayout.LayoutParams(-1, (4 * s).toInt()))
        place(box, col, 176 + ox, 44 + oy, 88 - ox, 58f)
        col.setOnClickListener { badgeMenu() }
        updateOilBadge()
    }

    /** Barrita del mantenimiento debajo del velocímetro analógico o mixto (2.20.1): ícono, nombre, lo que falta y la barra. */
    private fun buildOilStrip(box: FrameLayout, x: Float, y: Float, w: Float, h: Float) {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.background = round(BTN, 9f)
        col.setPadding((10 * s).toInt(), (4 * s).toInt(), (10 * s).toInt(), (5 * s).toInt())
        val row = LinearLayout(this)
        row.gravity = Gravity.CENTER_VERTICAL
        val ic = icon("water_drop", 14f)
        ic.alpha = 0.7f
        row.addView(ic, LinearLayout.LayoutParams((14 * s).toInt(), (14 * s).toInt()))
        val t = tv("Aceite", 12f, MUTED, false)
        t.setPadding((6 * s).toInt(), 0, (6 * s).toInt(), 0)
        t.isSingleLine = true
        t.ellipsize = android.text.TextUtils.TruncateAt.END
        row.addView(t, LinearLayout.LayoutParams(0, -2, 1f))
        oilLblTv = t
        oilIc = ic
        oilValTv = tv("", 13f, TEXT, true)
        oilValTv!!.isSingleLine = true
        row.addView(oilValTv, LinearLayout.LayoutParams(-2, -2))
        col.addView(row, LinearLayout.LayoutParams(-1, 0, 1f))
        val bar = FrameLayout(this)
        oilBarBg = bar
        bar.background = round(CARD, 2f)
        oilBar = View(this)
        bar.addView(oilBar, FrameLayout.LayoutParams(0, -1))
        val blp = LinearLayout.LayoutParams(-1, (3 * s).toInt())
        blp.topMargin = (2 * s).toInt()
        col.addView(bar, blp)
        place(box, col, x, y, w, h)
        col.setOnClickListener { badgeMenu() }
        updateOilBadge()
    }

    private fun updateOilBadge() {
        startOdo()
        renderFaroMaint()
        // 2.20: con mantenimientos propios, el recuadro y la barra de arriba muestran el más próximo
        val ni = nearestMaint()
        badgeTask = ni
        if (ni >= 0) { showTaskBadge(ni); return }
        val lbl = oilLblTv
        if (lbl != null) { lbl.text = I18n.t("Aceite"); oilIc!!.setImageBitmap(asset("ic/water_drop.png")) }
        setTopIcon("water_drop")
        val top = topOilTv
        if (top != null) {
            val l = oilNextKm() - odoKm()
            val iv = Math.max(1f, prefs.getFloat("oil_interval_km", 5000f))
            if (!oilOn()) { top.text = I18n.t("Aceite: configurar"); top.setTextColor(MUTED) }
            else if (Math.round(toUnit(l)) <= 0) { top.text = I18n.t("¡Cambiar aceite!"); top.setTextColor(RED) }
            else { top.text = I18n.t("Aceite: " + fmtDist(l)); top.setTextColor(if (l < iv * 0.1f) RED else TEXT) }
        }
        if (oilValTv == null) return
        if (!oilOn()) {
            oilValTv!!.text = I18n.t("Configurar")
            oilValTv!!.setTextColor(MUTED)
            oilBarBg!!.visibility = View.INVISIBLE
            return
        }
        val left = oilNextKm() - odoKm()
        val interval = Math.max(1f, prefs.getFloat("oil_interval_km", 5000f))
        oilBarBg!!.visibility = View.VISIBLE
        if (Math.round(toUnit(left)) <= 0) {          // también si falta menos de medio km (no mostrar «0 km»)
            oilValTv!!.text = I18n.t("¡Cambiar!")
            oilValTv!!.setTextColor(RED)
        } else {
            oilValTv!!.text = fmtDist(left)
            oilValTv!!.setTextColor(if (left < interval * 0.1f) RED else TEXT)
        }
        val used = Math.max(0f, Math.min(1f, 1 - left / interval))
        oilBarBg!!.post {
            val lp = oilBar!!.layoutParams
            lp.width = Math.max((2 * s).toInt(), (oilBarBg!!.width * used).toInt())
            oilBar!!.layoutParams = lp
            oilBar!!.background = round(if (used >= 0.9f) RED else 0xFF2DBE6C.toInt(), 2f)
        }
    }

    /** Toca el recuadro de aceite (o Ajustes → Tu vehículo). */
    private fun oilMenu() {
        if (!oilOn()) { oilSetup(); return }
        val left = oilNextKm() - odoKm()
        val head = (if (odoFromCar()) I18n.t("Kilometraje del auto (escáner OBD)") + ": " else I18n.t("Kilometraje estimado") + ": ≈ ") +
            fmtDist(odoKm()) + "\n" +
            I18n.t("Último cambio") + ": " + fmtDist(prefs.getFloat("oil_last_km", 0f)) + "\n" +
            I18n.t("Próximo cambio") + ": " + fmtDist(oilNextKm()) +
            "\n" + (if (Math.round(toUnit(left)) > 0) I18n.t("Faltan " + fmtDist(left)) else I18n.t("¡Ya toca!"))
        val ht = LinearLayout(this)
        ht.orientation = LinearLayout.VERTICAL
        val hp = (22 * s).toInt()
        ht.setPadding(hp, hp, hp, (6 * s).toInt())
        ht.addView(tv("Cambio de aceite", 19f, TEXT, true))
        val hs = tv(head, 14f, MUTED, false)
        hs.isSingleLine = false
        hs.maxLines = 5
        hs.setLineSpacing(3 * s, 1f)
        hs.setPadding(0, (6 * s).toInt(), 0, 0)
        ht.addView(hs)
        TB(this, dlg())
            .setCustomTitle(ht)
            .setItems(arrayOf<CharSequence>("Ya hice el cambio de aceite", "Corregir el kilometraje actual", "Corregir el último cambio", "Cambiar cada cuánto se hace", "Desactivar el recordatorio"),
                { _, w ->
                    if (w == 0) oilDone()
                    else if (w == 1) askOdo(null)
                    else if (w == 2) askLast(null)
                    else if (w == 3) askInterval(null)
                    else { prefs.edit().putBoolean("oil_on", false).apply(); updateOilBadge(); if (settingsView != null) showSettings(settingsCat) }
                })
            .setNegativeButton("Cerrar", null)
            .show()
    }

    /** Primera vez: kilometraje actual, cada cuánto y cuándo fue el último cambio. */
    private fun oilSetup() {
        TB(this, dlg())
            .setTitle("Recordatorio de cambio de aceite")
            .setMessage("StradaOS no puede leer el kilometraje del tablero del carro. Escríbelo una vez y StradaOS le irá sumando lo que recorras con el GPS, para avisarte cuando toque el cambio.\n\nDe vez en cuando puedes corregirlo con el valor real del tablero.")
            .setPositiveButton("Empezar") { _, _ ->
                askOilUnit(Runnable {
                    askOdo(Runnable {
                        askInterval(Runnable {
                            askLast(Runnable {
                                prefs.edit().putBoolean("oil_on", true).apply()
                                updateOilBadge()
                                toast(I18n.t("Próximo cambio") + ": " + fmtDist(oilNextKm()))
                                if (settingsView != null) showSettings(settingsCat)
                            })
                        })
                    })
                })
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /**
     * Unidad del tablero. En automático se decide por el idioma del sistema y casi todas las pantallas chinas vienen en
     * inglés de EE. UU. (= millas): por eso, antes de pedir números, se pregunta una vez y queda fija (issue #7).
     */
    private fun askOilUnit(next: Runnable) {
        // #87: con la unidad de los mantenimientos ya elegida (o la velocidad fija) no se pregunta
        if ("same" != prefs.getString("maint_unit", "same") || "auto" != prefs.getString("speed_unit", "auto")) { next.run(); return }
        TB(this, dlg())
            .setTitle("¿Tu tablero marca kilómetros o millas?")
            .setItems(arrayOf<CharSequence>("Kilómetros (km)", "Millas (mi)"), { _, w ->
                // la del tablero queda fija para los mantenimientos (#87) y, como antes, también para la velocidad (#7)
                prefs.edit().putString("speed_unit", if (w == 1) "mph" else "kmh").putString("maint_unit", if (w == 1) "mi" else "km").apply()
                next.run()
            })
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** Kilometraje del último cambio de aceite, sin tocar el kilometraje actual. Avisa si queda por encima del actual. */
    private fun askLast(next: Runnable?) {
        val def = if (prefs.contains("oil_last_km")) toUnit(prefs.getFloat("oil_last_km", 0f)) else toUnit(odoKm())
        askNumber(I18n.t("¿A cuántos " + unit() + " fue el último cambio de aceite?"), def, NumCb { v ->
            saveLast(fromUnit(v), next)
        })
    }

    private fun saveLast(km: Float, next: Runnable?) {
        val save = Runnable {
            prefs.edit().putFloat("oil_last_km", km).putFloat("oil_snooze_km", 0f).apply()
            updateOilBadge()
            if (next != null) next.run()
            else {
                toast(I18n.t("Próximo cambio") + ": " + fmtDist(oilNextKm()))
                if (settingsView != null) showSettings(settingsCat)
            }
        }
        // Más de 100 km por encima del kilometraje actual: casi seguro es un error de unidad o de dígitos.
        if (prefs.contains("odo_base_km") && km > odoKm() + 100) {
            TB(this, dlg())
                .setTitle("Revisa el último cambio")
                .setMessage(I18n.t("El último cambio (" + fmtDist(km) + ") queda por encima del kilometraje actual (" + fmtDist(odoKm()) + "). ¿Lo escribiste en otra unidad?"))
                .setPositiveButton("Corregir") { _, _ -> askLast(next) }
                .setNegativeButton("Guardar igual") { _, _ -> save.run() }
                .show()
        } else save.run()
    }

    private fun askOdo(next: Runnable?) {
        askNumber(I18n.t("Kilometraje actual del tablero") + " (" + unit() + ")", if (prefs.contains("odo_base_km")) toUnit(odoKm()) else -1f, NumCb { v ->
            prefs.edit().putFloat("odo_base_km", fromUnit(v)).putFloat("odo_gps_m", 0f).apply()
            odoPending = 0f
            updateOilBadge()
            if (next != null) next.run() else if (settingsView != null) showSettings(settingsCat)
        })
    }

    private fun askInterval(next: Runnable?) {
        val def = if (prefs.contains("oil_interval_km")) toUnit(prefs.getFloat("oil_interval_km", 5000f)) else (if (maintMiles()) 3000f else 5000f)
        askNumber(I18n.t("¿Cada cuántos " + unit() + " cambias el aceite?"), def, NumCb { v ->
            if (v < 100) { toast("Escribe un número válido"); return@NumCb }
            prefs.edit().putFloat("oil_interval_km", fromUnit(v)).putFloat("oil_snooze_km", 0f).apply()
            updateOilBadge()
            if (next != null) next.run() else if (settingsView != null) showSettings(settingsCat)
        })
    }

    /** «Ya lo hice»: confirma el kilometraje real y reinicia el conteo. */
    private fun oilDone() {
        askNumber(I18n.t("Kilometraje del tablero al hacer el cambio") + " (" + unit() + ")", toUnit(odoKm()), NumCb { v ->
            val km = fromUnit(v)
            prefs.edit().putFloat("odo_base_km", km).putFloat("odo_gps_m", 0f).putFloat("oil_last_km", km).putFloat("oil_snooze_km", 0f).apply()
            odoPending = 0f
            updateOilBadge()
            toast(I18n.t("Próximo cambio") + ": " + fmtDist(oilNextKm()))
            if (settingsView != null) showSettings(settingsCat)
        })
    }

    /** Aviso en el inicio cuando toca el cambio. «Aún no» lo vuelve a mostrar tras 100 km (60 mi). */
    private var oilDlg: android.app.Dialog? = null

    private fun oilAlert(): Boolean {
        if (oilLater || (oilDlg != null && oilDlg!!.isShowing)) return false
        if (!oilOn() || !prefs.contains("odo_base_km")) return false
        val now = odoKm()
        if (now < oilNextKm() || now < prefs.getFloat("oil_snooze_km", 0f)) return false
        oilDlg = TB(this, dlg())
            .setTitle("Es hora del cambio de aceite")
            .setMessage(I18n.t((if (odoFromCar()) "El kilometraje del auto es " else "El kilometraje estimado es ≈ ") + fmtDist(now) + " y ya toca el cambio de aceite (cada " + fmtDist(prefs.getFloat("oil_interval_km", 5000f)) + ").") +
                "\n\n" + I18n.t("¿Ya lo hiciste?"))
            .setPositiveButton("Ya lo hice") { _, _ -> oilDone() }
            .setNegativeButton("Aún no") { _, _ ->
                prefs.edit().putFloat("oil_snooze_km", odoKm() + (if (maintMiles()) 60 / 0.621371f else 100f)).apply()
            }
            .setOnCancelListener { oilLater = true }
            .show()
        return true
    }

    // ───────────────────────── mantenimientos a medida (2.20) ─────────────────────────
    // Tareas propias además del aceite: cada X km, cada N meses o lo que llegue primero. Se guardan como JSON en
    // «maint»: t (plantilla) o n (nombre propio), km (intervalo, 0 = no), mo (meses, 0 = no), lkm (km de la última
    // vez), ld (fecha de la última vez, ms), sz / sd (aviso pospuesto hasta ese km / esa fecha).
    // 2.20.1: también cada N días o semanas: dd (intervalo en días) y tu ("d" o "w"); en ese caso mo = 0.
    // Por meses se sigue guardando en «mo» como antes, así que lo ya configurado no cambia.
    // En las plantillas, la columna de tiempo es meses ("12") o lleva unidad ("2w" = cada 2 semanas, "10d").

    private var badgeTask = -1

    private fun maint(): MutableList<org.json.JSONObject> {
        val out = ArrayList<org.json.JSONObject>()
        try {
            val a = org.json.JSONArray(prefs.getString("maint", "[]"))
            for (i in 0 until a.length()) out.add(a.getJSONObject(i))
        } catch (ignored: Throwable) { }
        return out
    }

    private fun saveMaint(l: MutableList<org.json.JSONObject>) {
        val a = org.json.JSONArray()
        for (o in l) a.put(o)
        prefs.edit().putString("maint", a.toString()).apply()
        updateOilBadge()
    }

    private fun taskIcon(o: org.json.JSONObject): String {
        val ic = o.optString("ic", "")
        if (ic.length > 0) return ic
        val t = o.optString("t", "")
        for (tp in MAINT_TEMPLATES) if (tp[0] == t) return tp[4]
        return "build"
    }

    fun interface StrCb {
        fun on(v: String)
    }

    /** Cuadrícula de íconos de mantenimiento (2.20, Andrés): para reconocer cada uno sin leer. */
    private fun pickIcon(cur: String, cb: StrCb) {
        val dref = arrayOfNulls<android.app.AlertDialog>(1)
        val grid = LinearLayout(this)
        grid.orientation = LinearLayout.VERTICAL
        val pad = (16 * s).toInt()
        grid.setPadding(pad, pad / 2, pad, pad / 2)
        var rowL: LinearLayout? = null
        for (i in MAINT_ICONS.indices) {
            if (i % 6 == 0) { rowL = LinearLayout(this); rowL.gravity = Gravity.CENTER; grid.addView(rowL) }
            val ic = MAINT_ICONS[i]
            val cell = FrameLayout(this)
            cell.background = round(if (ic == cur) RED else BTN, 14f)
            val iv = icon(ic, 26f)
            if (ic == cur) iv.setColorFilter(Color.WHITE)
            val ilp = FrameLayout.LayoutParams((26 * s).toInt(), (26 * s).toInt())
            ilp.gravity = Gravity.CENTER
            cell.addView(iv, ilp)
            val lp = LinearLayout.LayoutParams((52 * s).toInt(), (52 * s).toInt())
            lp.setMargins((5 * s).toInt(), (5 * s).toInt(), (5 * s).toInt(), (5 * s).toInt())
            rowL!!.addView(cell, lp)
            cell.setOnClickListener {
                if (dref[0] != null) try { dref[0]!!.dismiss() } catch (ignored: Throwable) { }
                cb.on(ic)
            }
        }
        val sv = android.widget.ScrollView(this)
        sv.addView(grid)
        dref[0] = TB(this, dlg()).setTitle("Elige un ícono").setView(sv).setNegativeButton("Cancelar", null).show()
    }

    private fun taskName(o: org.json.JSONObject): String {
        val n = o.optString("n", "")
        if (n.length > 0) return n
        val t = o.optString("t", "")
        for (tp in MAINT_TEMPLATES) if (tp[0] == t) return I18n.t(tp[1])
        return I18n.t("Mantenimiento")
    }

    /** El odómetro estimado se necesita para el aceite o para alguna tarea por kilómetros. */
    private fun odoNeeded(): Boolean {
        if (oilOn()) return true
        for (o in maint()) if (o.optDouble("km", 0.0) > 0) return true
        return false
    }

    private fun taskKmLeft(o: org.json.JSONObject): Double = o.optDouble("lkm", 0.0) + o.optDouble("km", 0.0) - odoKm()

    private fun taskDaysLeft(o: org.json.JSONObject): Double {
        return (o.optLong("ld", 0) + taskDays(o) * 86400000.0 - System.currentTimeMillis()) / 86400000.0
    }

    /** Intervalo de tiempo en días (0 = no va por tiempo). */
    private fun taskDays(o: org.json.JSONObject): Double {
        val dd = o.optDouble("dd", 0.0)
        return if (dd > 0) dd else o.optDouble("mo", 0.0) * MONTH_MS / 86400000.0
    }

    /** Unidad con la que se configuró: 'd' días, 'w' semanas, 'm' meses. */
    private fun taskUnit(o: org.json.JSONObject): Char {
        if (o.optDouble("dd", 0.0) <= 0) return 'm'
        return if ("w" == o.optString("tu", "")) 'w' else 'd'
    }

    /** El número que escribió el usuario (en su unidad). */
    private fun taskTimeN(o: org.json.JSONObject): Long {
        val u = taskUnit(o)
        return Math.round(if (u == 'm') o.optDouble("mo", 0.0) else if (u == 'w') o.optDouble("dd", 0.0) / 7 else o.optDouble("dd", 0.0))
    }

    private fun setTaskTime(o: org.json.JSONObject, n: Double, u: Char) {
        try {
            o.remove("dd"); o.remove("tu")
            if (n <= 0) { o.put("mo", 0); return }
            if (u == 'm') { o.put("mo", n); return }
            o.put("mo", 0).put("dd", if (u == 'w') n * 7 else n).put("tu", u.toString())
        } catch (ignored: Throwable) { }
    }

    /** Tiempo de una plantilla: "12" (meses), "2w" (semanas) o "10d" (días). */
    private fun setTaskTime(o: org.json.JSONObject, tpIn: String) {
        var u = 'm'
        var tp = tpIn
        if (tp.endsWith("w") || tp.endsWith("d")) { u = tp[tp.length - 1]; tp = tp.substring(0, tp.length - 1) }
        setTaskTime(o, tp.toDouble(), u)
    }

    /** Qué tan cerca está (1 = recién hecho, 0 o menos = ya toca), por km o por fecha, lo que llegue primero. */
    private fun taskFrac(o: org.json.JSONObject): Double {
        var f = 9.0
        val km = o.optDouble("km", 0.0)
        val days = taskDays(o)
        if (km > 0 && prefs.contains("odo_base_km")) f = Math.min(f, taskKmLeft(o) / km)
        if (days > 0) f = Math.min(f, taskDaysLeft(o) / days)
        return f
    }

    private fun taskLeftText(o: org.json.JSONObject): String {
        val km = o.optDouble("km", 0.0)
        val days = taskDays(o)
        val byKm = km > 0 && prefs.contains("odo_base_km")
        val useKm = byKm && (days <= 0 || taskKmLeft(o) / km <= taskDaysLeft(o) / days)
        if (taskFrac(o) <= 0) return I18n.t("¡Ya toca!")
        if (useKm) return fmtDist(taskKmLeft(o).toFloat())
        val d = Math.round(Math.ceil(taskDaysLeft(o)))
        if (d >= 60) return I18n.t(I18n.integer(Math.round(d / 30.44)) + " meses")
        return I18n.t(I18n.integer(d) + (if (d == 1L) " día" else " días"))
    }

    private fun taskEvery(o: org.json.JSONObject): String {
        val km = o.optDouble("km", 0.0)
        val a = if (km > 0) I18n.t("Cada " + fmtDist(km.toFloat())) else ""
        val tn = taskTimeN(o)
        val b = if (taskDays(o) > 0) I18n.t(timeText(tn, taskUnit(o)).replace(tn.toString(), I18n.integer(tn))) else ""
        if (a.length > 0 && b.length > 0) return a + " · " + b + " " + I18n.t("(lo primero)")
        return if (a.length > 0) a else if (b.length > 0) Character.toUpperCase(b[0]) + b.substring(1) else ""
    }

    /**
     * El mantenimiento que más se acerca (índice), o -1 si es el aceite o no hay tareas. El aceite compite con la
     * misma medida (fracción que falta), así que sin tareas propias todo se ve exactamente como antes.
     */
    private fun nearestMaint(): Int {
        val l = maint()
        if (l.isEmpty()) return -1
        var best = if (oilOn()) ((oilNextKm() - odoKm()) / Math.max(1f, prefs.getFloat("oil_interval_km", 5000f))).toDouble() else 99.0
        var bi = -1
        for (i in l.indices) {
            val f = taskFrac(l[i])
            if (f < best) { best = f; bi = i }
        }
        return bi
    }

    /** Ícono de la píldora de arriba (aceite o el mantenimiento que se esté mostrando). */
    private var topIconName: String? = null

    private fun setTopIcon(name: String) {
        if (topOilTv == null || (name == topIconName && topOilTv!!.compoundDrawables[0] != null)) return
        topIconName = name
        val di = android.graphics.drawable.BitmapDrawable(resources, asset("ic/" + name + ".png"))
        di.setBounds(0, 0, (14 * s).toInt(), (14 * s).toInt())
        if (ICON != 0xFFFFFFFF.toInt()) di.setColorFilter(ICON, android.graphics.PorterDuff.Mode.SRC_IN)
        topOilTv!!.setCompoundDrawables(di, null, null, null)
    }

    private fun showTaskBadge(i: Int) {
        val o = maint()[i]
        val f = taskFrac(o)
        val left = taskLeftText(o)
        val due = f <= 0
        val warn = f < 0.1
        val top = topOilTv
        if (top != null) {
            setTopIcon(taskIcon(o))
            top.text = if (due) I18n.t("¡Toca: " + taskName(o) + "!") else taskName(o) + ": " + left
            top.setTextColor(if (warn) RED else TEXT)
        }
        if (oilValTv == null) return
        oilLblTv!!.text = taskName(o)
        oilIc!!.setImageBitmap(asset("ic/" + taskIcon(o) + ".png"))
        oilValTv!!.text = left
        oilValTv!!.setTextColor(if (warn) RED else TEXT)
        oilBarBg!!.visibility = View.VISIBLE
        val used = Math.max(0.0, Math.min(1.0, 1 - f)).toFloat()
        oilBarBg!!.post {
            val lp = oilBar!!.layoutParams
            lp.width = Math.max((2 * s).toInt(), (oilBarBg!!.width * used).toInt())
            oilBar!!.layoutParams = lp
            oilBar!!.background = round(if (used >= 0.9f) RED else 0xFF2DBE6C.toInt(), 2f)
        }
    }

    /** Toque en el recuadro del inicio: el aceite o el mantenimiento que se esté mostrando. */
    private fun badgeMenu() {
        if (badgeTask >= 0 && badgeTask < maint().size) taskMenu(badgeTask)
        else oilMenu()
    }

    /** Aviso en el inicio cuando toca una tarea. «Aún no»: otra vez en 100 km o en 7 días. */
    private fun maintAlert(): Boolean {
        if (maintLater || oilLater || (oilDlg != null && oilDlg!!.isShowing)) return false
        val l = maint()
        val now = System.currentTimeMillis()
        for (i in l.indices) {
            val o = l[i]
            if (taskFrac(o) > 0) continue
            if (o.optDouble("sz", 0.0) > odoKm() || o.optLong("sd", 0) > now) continue
            val idx = i
            oilDlg = TB(this, dlg())
                .setTitle(I18n.t("Es hora de: " + taskName(o)))
                .setMessage(I18n.t(taskEvery(o)) + "\n\n" + I18n.t("¿Ya lo hiciste?"))
                .setPositiveButton("Ya lo hice") { _, _ -> taskDone(idx, null) }
                .setNegativeButton("Aún no") { _, _ ->
                    try {
                        val l2 = maint()
                        val t = l2[idx]
                        t.put("sz", odoKm() + (if (maintMiles()) 60 / 0.621371f else 100f))
                        t.put("sd", System.currentTimeMillis() + 7 * 86400000L)
                        saveMaint(l2)
                    } catch (ignored: Throwable) { }
                }
                .setOnCancelListener { maintLater = true }
                .show()
            return true
        }
        return false
    }

    /** Ajustes → Tu vehículo → Otros mantenimientos. */
    private fun maintSection(body: LinearLayout) {
        val m = section(body, "Otros mantenimientos")
        val l = maint()
        for (i in l.indices) {
            val idx = i
            val o = l[i]
            rowIc(m, taskIcon(o), taskName(o), taskEvery(o), taskLeftText(o), Runnable { taskMenu(idx) })
        }
        rowIc(m, "add_circle", "Agregar mantenimiento", "Filtros, bujías, frenos, correa, SOAT… Avisa por kilómetros, por tiempo o lo que llegue primero", null,
            Runnable { addTask() })
    }

    private fun addTask() {
        val names = Array<CharSequence>(MAINT_TEMPLATES.size + 1) { "" }
        for (i in MAINT_TEMPLATES.indices) names[i] = I18n.t(MAINT_TEMPLATES[i][1])
        names[MAINT_TEMPLATES.size] = I18n.t("Otro (escribe el nombre)")
        TB(this, dlg()).raw()
            .setTitle(I18n.t("Agregar mantenimiento"))
            .setItems(names, { _, w ->
                val o = org.json.JSONObject()
                try {
                    if (w < MAINT_TEMPLATES.size) {
                        val tp = MAINT_TEMPLATES[w]
                        o.put("t", tp[0]).put("km", tp[2].toDouble())
                        setTaskTime(o, tp[3])
                        pickIcon(tp[4], StrCb { ic ->
                            try { o.put("ic", ic) } catch (ignored: Throwable) { }
                            taskSchedule(o, -1)
                        })
                    } else {
                        askText(I18n.t("Nombre del mantenimiento"), "", TextCb { v ->
                            val nm = v.trim()
                            if (nm.length == 0) return@TextCb
                            try { o.put("n", nm).put("km", 10000).put("mo", 12) } catch (ignored: Throwable) { }
                            pickIcon("build", StrCb { ic ->
                                try { o.put("ic", ic) } catch (ignored: Throwable) { }
                                taskSchedule(o, -1)
                            })
                        })
                    }
                } catch (ignored: Throwable) { }
            })
            .setNegativeButton(I18n.t("Cancelar"), null)
            .show()
    }

    /** Cada cuánto: por km, por tiempo o lo que llegue primero; después, la última vez. idx = -1 si es nueva. */
    private fun taskSchedule(o: org.json.JSONObject, idx: Int) {
        val km0 = o.optDouble("km", 0.0)
        val mo0 = taskDays(o)
        val n0 = taskTimeN(o)
        val u0 = taskUnit(o)
        val sel = if (km0 > 0 && mo0 > 0) 2 else if (mo0 > 0) 1 else 0
        val opts = arrayOf<CharSequence>(I18n.t("Por kilómetros"), I18n.t("Por tiempo"), I18n.t("Lo que llegue primero"))
        TB(this, dlg()).raw()
            .setTitle(taskName(o))
            .setSingleChoiceItems(opts, sel, { d, w ->
                d.dismiss()
                val askMonths = Runnable {
                    if (w == 0) { setTaskTime(o, 0.0, 'm'); taskLast(o, idx); return@Runnable }
                    askTime(I18n.t("¿Cada cuánto tiempo?"), if (mo0 > 0) n0 else 12L, if (mo0 > 0) u0 else 'm', TimeCb { n, u ->
                        setTaskTime(o, n.toDouble(), u)
                        taskLast(o, idx)
                    })
                }
                if (w == 1) { try { o.put("km", 0) } catch (ignored: Throwable) { }; askMonths.run(); return@setSingleChoiceItems }
                val askKm = Runnable {
                    askNumber(I18n.t("¿Cada cuántos " + unit() + "?"), if (km0 > 0) toUnit(km0.toFloat()) else (if (maintMiles()) 6000f else 10000f), NumCb { v ->
                        if (v < 100) { toast("Escribe un número válido"); return@NumCb }
                        try { o.put("km", fromUnit(v)) } catch (ignored: Throwable) { }
                        askMonths.run()
                    })
                }
                // las tareas por km necesitan el kilometraje del tablero (el mismo del aceite)
                if (!prefs.contains("odo_base_km")) {
                    TB(this, dlg())
                        .setTitle("Kilometraje del tablero")
                        .setMessage("StradaOS no puede leer el kilometraje del carro. Escríbelo una vez y StradaOS le suma lo que recorras con el GPS.")
                        .setPositiveButton("Escribirlo") { _, _ ->
                            askOilUnit(Runnable { askOdo(askKm) })
                        }
                        .setNegativeButton("Cancelar", null)
                        .show()
                } else askKm.run()
            })
            .show()
    }

    /** Última vez: kilometraje (si va por km) y fecha (si va por tiempo). */
    private fun taskLast(o: org.json.JSONObject, idx: Int) {
        // En Android 4.x el selector de fecha avisa dos veces (al tocar Listo y al cerrarse): se guarda una sola vez
        val saved = booleanArrayOf(false)
        val finish = Runnable {
            if (saved[0]) return@Runnable
            saved[0] = true
            try { o.remove("sz"); o.remove("sd") } catch (ignored: Throwable) { }
            val l = maint()
            if (idx >= 0 && idx < l.size) l[idx] = o else l.add(o)
            saveMaint(l)
            toast(taskName(o) + ": " + taskLeftText(o))
            if (settingsView != null) showSettings(settingsCat)
        }
        val askDate = Runnable {
            if (taskDays(o) <= 0) { finish.run(); return@Runnable }
            pickDate("¿Cuándo fue la última vez?", o.optLong("ld", 0), LongCb { when0 ->
                try { o.put("ld", Math.min(System.currentTimeMillis(), when0)) } catch (ignored: Throwable) { }
                finish.run()
            })
        }
        if (o.optDouble("km", 0.0) > 0) {
            val def = if (o.has("lkm")) toUnit(o.optDouble("lkm", 0.0).toFloat()) else toUnit(odoKm())
            askNumber(I18n.t("¿A cuántos " + unit() + " fue la última vez?"), def, NumCb { v ->
                try { o.put("lkm", fromUnit(v)) } catch (ignored: Throwable) { }
                askDate.run()
            })
        } else askDate.run()
    }

    private fun taskMenu(idx: Int) {
        val l = maint()
        if (idx < 0 || idx >= l.size) return
        val o = l[idx]
        val head = StringBuilder(taskEvery(o))
        if (o.optDouble("km", 0.0) > 0) head.append("\n").append(I18n.t("Última vez")).append(": ").append(fmtDist(o.optDouble("lkm", 0.0).toFloat()))
        if (taskDays(o) > 0 && o.optLong("ld", 0) > 0)
            head.append(if (o.optDouble("km", 0.0) > 0) " · " else "\n" + I18n.t("Última vez") + ": ").append(I18n.sdf("d MMM yyyy").format(Date(o.optLong("ld", 0))))
        head.append("\n").append(if (taskFrac(o) <= 0) I18n.t("¡Ya toca!") else I18n.t("Faltan " + taskLeftText(o)))
        val ht = LinearLayout(this)
        ht.orientation = LinearLayout.VERTICAL
        val hp = (22 * s).toInt()
        ht.setPadding(hp, hp, hp, (6 * s).toInt())
        val tt = LinearLayout(this)
        tt.gravity = Gravity.CENTER_VERTICAL
        val ti = icon(taskIcon(o), 24f)
        ti.setColorFilter(RED)
        tt.addView(ti, LinearLayout.LayoutParams((24 * s).toInt(), (24 * s).toInt()))
        val tn = tv(taskName(o), 19f, TEXT, true)
        tn.setPadding((10 * s).toInt(), 0, 0, 0)
        tt.addView(tn)
        ht.addView(tt)
        val hs = tv(head.toString(), 14f, MUTED, false)
        hs.isSingleLine = false
        hs.maxLines = 5
        hs.setLineSpacing(3 * s, 1f)
        hs.setPadding(0, (6 * s).toInt(), 0, 0)
        ht.addView(hs)
        TB(this, dlg())
            .setCustomTitle(ht)
            .setItems(arrayOf<CharSequence>("Ya lo hice", "Cambiar cada cuánto", "Corregir la última vez", "Cambiar el nombre", "Cambiar el ícono", "Borrar"),
                { _, w ->
                    if (w == 0) taskDone(idx, null)
                    else if (w == 1) taskSchedule(o, idx)
                    else if (w == 2) taskLast(o, idx)
                    else if (w == 3) askText(I18n.t("Nombre del mantenimiento"), taskName(o), TextCb { v ->
                        val nm = v.trim()
                        if (nm.length == 0) return@TextCb
                        try { o.put("n", nm) } catch (ignored: Throwable) { }
                        l[idx] = o; saveMaint(l); if (settingsView != null) showSettings(settingsCat)
                    })
                    else if (w == 4) pickIcon(taskIcon(o), StrCb { ic ->
                        try { o.put("ic", ic) } catch (ignored: Throwable) { }
                        l[idx] = o; saveMaint(l); if (settingsView != null) showSettings(settingsCat)
                    })
                    else TB(this, dlg())
                        .setTitle(I18n.t("¿Borrar «" + taskName(o) + "»?"))
                        .setPositiveButton("Borrar") { _, _ ->
                            l.removeAt(idx); saveMaint(l); if (settingsView != null) showSettings(settingsCat)
                        }
                        .setNegativeButton("Cancelar", null)
                        .show()
                })
            .setNegativeButton("Cerrar", null)
            .show()
    }

    /** «Ya lo hice»: si va por km confirma el kilometraje; la fecha es hoy. */
    private fun taskDone(idx: Int, next: Runnable?) {
        val l = maint()
        if (idx < 0 || idx >= l.size) return
        val o = l[idx]
        val save = Runnable {
            try { o.put("ld", System.currentTimeMillis()); o.remove("sz"); o.remove("sd") } catch (ignored: Throwable) { }
            l[idx] = o
            saveMaint(l)
            toast(taskName(o) + ": " + taskLeftText(o))
            if (settingsView != null) showSettings(settingsCat)
            if (next != null) next.run()
        }
        if (o.optDouble("km", 0.0) > 0) {
            askNumber(I18n.t("Kilometraje del tablero al hacerlo") + " (" + unit() + ")", toUnit(odoKm()), NumCb { v ->
                val km = fromUnit(v)
                try { o.put("lkm", km) } catch (ignored: Throwable) { }
                // de paso corrige el kilometraje estimado con el real del tablero
                prefs.edit().putFloat("odo_base_km", km).putFloat("odo_gps_m", 0f).apply()
                odoPending = 0f
                save.run()
            })
        } else save.run()
    }

    fun interface NumCb {
        fun on(v: Float)
    }

    /**
     * Campo de texto para las ventanas. La actividad usa un tema oscuro y las ventanas siguen el tema de StradaOS:
     * en modo claro el texto y la pista salían blancos sobre fondo blanco (visto en la 2.13 de prueba).
     */
    private fun field(): android.widget.EditText {
        val et = android.widget.EditText(this)
        et.setTextColor(if (LIGHT) 0xFF1A1A1A.toInt() else Color.WHITE)
        et.setHintTextColor(if (LIGHT) 0xFF7A808A.toInt() else 0xFFA0A6B0.toInt())
        // 2.21: recuadro redondeado del color del tema (antes, la raya del sistema, distinta en cada Android)
        et.background = round(INNER, 14f)
        et.setPadding((16 * s).toInt(), (12 * s).toInt(), (16 * s).toInt(), (12 * s).toInt())
        et.setTextSize(TypedValue.COMPLEX_UNIT_PX, 18 * s * FONT)
        return et
    }

    fun interface TimeCb {
        fun on(n: Long, unit: Char)
    }

    /** Número + unidad (días, semanas o meses) en un solo diálogo. */
    private fun askTime(title: String, def: Long, unit: Char, cb: TimeCb) {
        val et = field()
        et.isSingleLine = true
        et.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        et.setText(def.toString())
        et.setSelection(et.text.length)
        val rg = android.widget.RadioGroup(this)
        rg.orientation = LinearLayout.HORIZONTAL
        val units = charArrayOf('d', 'w', 'm')
        val names = arrayOf("Días", "Semanas", "Meses")
        for (i in 0..2) {
            val rb = android.widget.RadioButton(android.view.ContextThemeWrapper(this,
                if (LIGHT) android.R.style.Theme_DeviceDefault_Light else android.R.style.Theme_DeviceDefault))
            rb.id = 1000 + i
            rb.text = I18n.t(names[i])
            rb.setTextColor(if (LIGHT) 0xFF1A1A1A.toInt() else Color.WHITE)
            rb.setTextSize(TypedValue.COMPLEX_UNIT_PX, 15 * s * FONT)
            rb.setPadding(rb.paddingLeft, 0, (14 * s).toInt(), 0)
            rg.addView(rb, android.widget.RadioGroup.LayoutParams(-2, -2))
            if (units[i] == unit) rb.isChecked = true
        }
        if (rg.checkedRadioButtonId == -1) rg.check(1002)
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        val pad = (20 * s).toInt()
        wrap.setPadding(pad, pad / 2, pad, 0)
        wrap.addView(et, LinearLayout.LayoutParams(-1, -2))
        val rlp = LinearLayout.LayoutParams(-1, -2)
        rlp.topMargin = (10 * s).toInt()
        wrap.addView(rg, rlp)
        TB(this, dlg())
            .setTitle(title)
            .setView(wrap)
            .setPositiveButton("Guardar") { _, _ ->
                try {
                    val v = et.text.toString().replace("[^0-9]".toRegex(), "").toLong()
                    val i = Math.max(0, Math.min(2, rg.checkedRadioButtonId - 1000))
                    val u = units[i]
                    val maxV = if (u == 'd') 3650L else if (u == 'w') 520L else 240L
                    if (v < 1 || v > maxV) throw NumberFormatException()
                    cb.on(v, u)
                } catch (e: Throwable) { toast("Escribe un número válido") }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun askNumber(title: String, def: Float, cb: NumCb) {
        val et = field()
        et.isSingleLine = true
        et.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        if (def >= 0) { et.setText(Math.round(def).toString()); et.setSelection(et.text.length) }
        val wrap = FrameLayout(this)
        val pad = (20 * s).toInt()
        wrap.setPadding(pad, pad / 2, pad, 0)
        wrap.addView(et)
        TB(this, dlg())
            .setTitle(title)
            .setView(wrap)
            .setPositiveButton("Guardar") { _, _ ->
                try {
                    val v = et.text.toString().replace("[^0-9]".toRegex(), "").toFloat()
                    if (v < 0 || v > 5000000) throw NumberFormatException()
                    cb.on(v)
                } catch (e: Throwable) { toast("Escribe un número válido") }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** Video en lugar del mapa («center_card» = «video»), o null. */
    private var videoCard: VideoCard? = null

    /** Pruebas (solo StradaOS Prueba): velocidad fija para el video y el mapa («video-vel:»). */
    private var testKmhOn = false
    private var testKmh = Float.NaN

    /**
     * Velocidad de ahora para la tarjeta de video y el regreso de «Explorar»: la del GPS (de hace menos de 5 s) o la
     * del escáner, la mayor. NaN si no hay ninguna (el video lo cuenta como en movimiento).
     */
    private fun currentKmh(): Float {
        if (testKmhOn) return testKmh
        val now = SystemClock.elapsedRealtime()
        var v = if (lastOk && now - lastFix < 5000) lastKmh else Float.NaN
        if (Obd.SPEED.has() && now - Obd.SPEED.at < 5000) v = if (v.isNaN()) Obd.SPEED.value else Math.max(v, Obd.SPEED.value)
        return v
    }

    /**
     * Tamaños del video dentro de StradaOS: 0 en su tarjeta, 1 «Solo video» (como el «Solo mapa» de Aurora, en todos los
     * temas: ocupa el inicio entre la hora y el dock, con el fondo del tema) y 2 pantalla completa. La tarjeta se mueve a
     * una capa y vuelve a su lugar; el video sigue desde el mismo segundo.
     */
    private var videoBig: FrameLayout? = null
    private var videoHome: ViewGroup? = null
    private var videoHomeAt = 0
    private var videoBigMode = 0
    private var videoHomeLp: ViewGroup.LayoutParams? = null

    private fun videoMode(v: VideoCard, mode: Int) {
        val big0 = videoBig
        if (big0 != null) {                     // primero de vuelta a su tarjeta
            big0.removeView(v)
            (big0.parent as ViewGroup).removeView(big0)
            videoBig = null
            val home = videoHome
            if (home != null) home.addView(v, Math.min(videoHomeAt, home.childCount), videoHomeLp)
            videoHome = null
        }
        if (mode != 0 && v.parent is ViewGroup) {
            val home = v.parent as ViewGroup
            videoHome = home
            videoHomeAt = home.indexOfChild(v)
            videoHomeLp = v.layoutParams
            home.removeView(v)
            val big = FrameLayout(this)
            big.isClickable = true
            big.addView(v, FrameLayout.LayoutParams(-1, -1))
            videoBig = big
            if (mode == 2) {
                big.setBackgroundColor(Color.BLACK)
                root!!.addView(big, FrameLayout.LayoutParams(-1, -1))
            } else {
                big.setBackgroundColor(if (premium) Prem.base(LIGHT) else BG)
                if (premium && Prem.cockpit()) {
                    place(board!!, big, ckBodyX, ckBodyY, ckBodyW, ckBodyH)
                } else if (premium && Prem.cards()) {
                    place(board!!, big, cdBodyX, cdBodyY, cdBodyW, cdBodyH)
                } else if (premium && Prem.carb()) {
                    // Carbono: tarjeta del vehículo + mapa (debajo de su barra de arriba y sin tapar la barra de apps)
                    place(board!!, big, cbVX, cbVY, mapX + mapW - cbVX, mapY + mapH - cbVY)
                } else {
                    val top = 62f
                    val bottom = dockTop - (if (noDock) 16 else 12)
                    place(board!!, big, 12f, top, premW() - 24, bottom - top)
                }
                if (SDK >= 21) big.elevation = 40 * s   // encima de las tarjetas con sombra de los temas
            }
        }
        videoBigMode = if (videoBig != null) mode else 0
        v.setMode(videoBigMode)
    }

    /** «Mapa y video» (2.35): el carrusel de la tarjeta del centro, o null con «Mapa». */
    private var centerPager: CenterPager? = null
    /** Carbono: la caja del reproductor y el clima flotantes (se esconde en el video y al explorar el mapa). */
    private var carbOvLive: FrameLayout? = null

    private fun buildAaCard() {
        val big0 = videoBig
        if (big0 != null) { (big0.parent as ViewGroup).removeView(big0); videoBig = null; videoHome = null }
        val vc0 = videoCard
        if (vc0 != null) { vc0.release(); videoCard = null }
        centerPager = null
        carbOvLive = null
        LiveMapView.speedSrc = object : LiveMapView.Speed { override fun kmh(): Float = currentKmh() }
        if (!showMap) {
            liveMap = null; navHud = null; navTurnIc = null; navDistTv = null; navStepTv = null
            navEtaTv = null; navLaneBox = null; navLaneView = null; speedSignTv = null; camBadgeTv = null
            mapTagBox = null; mapTagTv = null; navSearchBtn = null; aaBtnTv = null; aaSubTv = null
            cpSubTv = null; mapGauge = null; mapGaugeBox = null; panelWx = null
            seedLastLocation()
            return
        }
        var cardView = FrameLayout(this)
        mapClipView = null
        if (premium) {
            // Aurora: el mapa va dentro de un marco con su tamaño final; al entrar a «Solo mapa» la tarjeta sube
            // dentro del marco y el borde de abajo se queda quieto (no se asoma por debajo junto a la barra)
            val clip = FrameLayout(this)
            place(board!!, clip, mapX, mapY, mapW, mapH)
            place(clip, cardView, 0f, 0f, mapW, mapH)
            mapClipView = clip
        } else place(board!!, cardView, mapX, mapY, mapW, mapH)
        mapCardView = cardView
        // 2.35 «Mapa y video»: la tarjeta es un carrusel. La página del mapa lleva todo lo de siempre (botones, clima,
        // navegación); la del video, solo el video (sin el mapa de adorno: alrededor se ve el fondo del tema).
        // Mirage Glass: la ventana muestra el mapa o el celular (sin el carrusel de video)
        val carousel = !(premium && Prem.mirage()) && "both" == prefs.getString("center_card", "map")
        // Sport Cockpit: siempre con el carrusel (aunque sea de una página) para deslizar entre Cabina y Mapa
        val ckPager = premium && Prem.cockpit()
        if (carousel || ckPager) {
            val outer = cardView
            val pager = CenterPager(this, s)
            centerPager = pager
            outer.addView(pager, FrameLayout.LayoutParams(-1, -1))
            cardView = FrameLayout(this)
            pager.addPage(cardView)
            if (carousel) {
                val vp = FrameLayout(this)
                val vc = VideoCard(this, s, prefs, object : VideoCard.Speed {
                    override fun kmh(): Float = currentKmh()
                }, object : VideoCard.Host {
                    override fun videoMode(v: VideoCard, mode: Int) { this@Main.videoMode(v, mode) }
                    override fun pickVideo(v: VideoCard) { this@Main.pickVideo(v) }
                    override fun confirmMoving(v: VideoCard) { this@Main.confirmVideoMoving(v) }
                })
                videoCard = vc
                vp.addView(vc, FrameLayout.LayoutParams(-1, -1))
                pager.addPage(vp)
            }
        }
        // fondo decorativo mientras no hay GPS; encima, el mapa en vivo (Faro: sin dibujo de relleno, el área queda limpia)
        if (!(premium && Prem.faroFam())) cardView.addView(MapView(this, s, 20 * s), FrameLayout.LayoutParams(-1, -1))
        if (!prefs.getBoolean("map_live", true)) { liveMap = null; seedLastLocation(); buildAaCardRest(cardView); startCenterPager(); return }
        val lmv = LiveMapView(this, s, 20 * s)
        liveMap = lmv
        cardView.addView(lmv, FrameLayout.LayoutParams(-1, -1))
        // Aurora: esquinas redondas de verdad sobre el fondo y el mapa un poco translúcido
        // (Mirage Glass: el mapa va nítido dentro del vidrio; sus esquinas las tapa Mirage.Corners)
        if (premium && premBg != null && !Prem.mirage()) lmv.setBackdrop(premBg, premBgHolder, Prem.mapAlpha(MAP_LIGHT))
        if (premium && Prem.faroFam()) { lmv.setAttribution(14 * s, (if (Prem.cards()) 82 else 70) * s); lmv.setTone(Faro.mapTone(MAP_LIGHT)) }
        // Cobalto: el mapa se difumina hasta donde empieza el reproductor (abajo, hacia las tarjetas, en vertical)
        if (premium && Prem.cob() && !mapOnly && premBg != null) lmv.setFade(if (vertical) 2 else 1, (if (vertical) 150f else Math.max(260f, mapW * 0.5f)) * s)
        lmv.visibility = if (premium && Prem.faroFam()) View.VISIBLE else View.INVISIBLE
        // 2.35: tocar el mapa entra a «Explorar» (antes cambiaba el zoom); mantener presionado: con la navegación
        // integrada, «Navegar hasta aquí» al punto tocado (también explorando); si no, el diagnóstico de siempre
        lmv.setOnLongClickListener {
            val p = if ("internal" == prefs.getString("nav_app", null) && liveMap != null) liveMap!!.pressedLatLon() else null
            if (p != null) askNavHere(p[0], p[1])
            else showMapDiag()
            true
        }
        lmv.setOwnButtons(premium && Prem.faroFam())   // Faro y Carbono ya tienen + − y centrar
        lmv.setDragExplores(!carousel && !ckPager)
        lmv.exploreListener = object : LiveMapView.Listener { override fun onExplore(on: Boolean) { applyCenterOverlays() } }
        seedLastLocation()

        buildAaCardRest(cardView)
        startCenterPager()
    }

    /** Deja el carrusel en la página de la última vez (el video solo se activa si se ve). */
    private fun startCenterPager() {
        val pager = centerPager ?: return
        pager.setListener(object : CenterPager.Listener {
            override fun onPage(p: Int) {
                prefs.edit().putInt("center_page", p).apply()
                if (videoCard != null && videoBig == null) videoCard!!.setActive(p == 1)
                if (p == 1 && liveMap != null) liveMap!!.follow()
                applyCenterOverlays()
                ckOnPage(p)
            }
        })
        pager.setPage(prefs.getInt("center_page", 0))
    }

    /** Carbono: el reproductor y el clima flotantes se esconden en la página del video y mientras se explora el mapa. */
    private fun applyCenterOverlays() {
        if (cdPlayerOuter != null) {
            // Premium Cards: en la página del video el reproductor se aparta (vuelve como estaba en la del mapa)
            val want = !(centerPager != null && centerPager!!.page() == 1) && prefs.getBoolean("cards_player_open", true)
            if (want != cdPlayerOpen) setCardsPlayer(want, true)
        }
        val ov = carbOvLive ?: return
        val hide = (centerPager != null && centerPager!!.page() == 1) || (liveMap != null && liveMap!!.isExploring())
        ov.animate().cancel()
        if (hide) {
            if (ov.visibility != View.VISIBLE) return
            ov.animate().alpha(0f).setDuration(200).withEndAction { ov.visibility = View.INVISIBLE }
        } else {
            if (ov.visibility == View.VISIBLE && ov.alpha == 1f) return
            ov.visibility = View.VISIBLE
            ov.animate().alpha(1f).setDuration(200)
        }
    }

    /** Mientras se arma la tarjeta: lo que el velocímetro chico ocupa a la derecha (para los botones de «Explorar»). */
    private var ctlTopEdge = 0f
    private var ctlBottomEdge = 9999f

    private fun buildAaCardRest(card: FrameLayout) {
        val faroT = premium && Prem.faroFam()
        if (faroT && Prem.cockpit()) buildCockpitMapTop(card)
        else if (faroT && Prem.cards()) buildCardsMapTop(card)
        else if (faroT) buildFaroMapTop(card)
        else { buildAaCardRestTopStrip(card) }

        buildAaCardRestHud(card)

        // 2.18: qué botones de conexión se ven (Reinaldo, MIGSGx #12). Con uno o ninguno, el clima usa el espacio libre.
        val cm = prefs.getString("conn_buttons", "both")
        // Carbono: Android Auto y CarPlay van en la barra de arriba (el reproductor y el clima flotan abajo del mapa)
        val carbT = premium && (Prem.carb() || Prem.cards() || Prem.cockpit() || Prem.mirage())
        val showAa = !carbT && ("both" == cm || "aa" == cm)
        val showCp = !carbT && ("both" == cm || "cp" == cm)
        val nBtn = (if (showAa) 1 else 0) + (if (showCp) 1 else 0)
        // Aurora con su cabecera: el clima ya tiene su tarjeta arriba (con «Solo mapa» vuelve al panel)
        val wx = nBtn < 2 && prefs.getBoolean("weather_on", true) && !(premium && !mapOnly)
        val hasPanel = nBtn > 0 || wx
        val panelY = if (hasPanel) mapH - 96 else mapH
        val panelW = mapW - 24 - insL - insR
        val panel = FrameLayout(this)
        panel.background = round(if (faroT) Faro.glass(LIGHT) else (CARD and 0x00FFFFFF) or 0xEB000000.toInt(), 16f)
        place(card, panel, 12 + insL, panelY, panelW, 84f)
        if (!hasPanel) panel.visibility = View.GONE

        // botón redondo del navegador: tamaño, lado u oculto (Tinoyevski #18, Andrés). Normal = el de siempre.
        val nbSize = prefs.getInt("nav_btn_size", 0)   // 0 normal, 1 grande, 2 muy grande, 3 oculto
        val nb = if (nbSize == 1) 68f else if (nbSize == 2) 84f else 52f
        val nbSide = prefs.getString("nav_btn_side", "auto")
        val nbLeft = "left" == nbSide || ("auto" == nbSide && playerLeft)
        val navBtn = circleIcon("map", nb, nb / 2, (CARD and 0x00FFFFFF) or 0xEB000000.toInt())
        place(card, navBtn, if (nbLeft) 12 + insL else mapW - 12 - nb - insR, panelY - 12 - nb, nb, nb)
        if (nbSize == 3 || faroT || (premium && Prem.mirage())) navBtn.visibility = View.GONE   // Faro: el buscador de arriba abre la navegación
        // 2.20 (Daniel): mini velocímetro sobre el mapa cuando la tarjeta del vehículo está oculta
        mapGauge = null
        ctlTopEdge = 0f
        ctlBottomEdge = 9999f
        var gaugeTopLeft = false
        // Aurora con «Solo mapa»: velocímetro mixto abajo a la izquierda (horizontal y vertical)
        val premGauge = premium && mapOnly && carSpeed
        if (premGauge || (!premium && !showCar && carSpeed && prefs.getBoolean("map_gauge", false))) {
            val gb = FrameLayout(this)
            val gauge = Gauge(this, s)
            mapGauge = gauge
            gauge.setColors(RED, TEXT, SOFT)
            gauge.setUnit(useMph())
            gauge.setSmall(true)
            if (premGauge) gauge.setNumber(true)
            gb.addView(gauge, FrameLayout.LayoutParams(-1, -1))
            // tamaño (pequeño/normal/grande) limitado para que en pantallas bajas no tape el mapa
            val gsz = if (premGauge) 1 else prefs.getInt("map_gauge_size", 1)
            var gs = if (gsz == 0) 108f else if (gsz == 2) 160f else 132f
            gs = Math.min(gs, Math.min(mapH * 0.45f, mapW * 0.42f))
            // sin círculo de fondo (2.34, Andrés): el velocímetro y las revoluciones van directo sobre el mapa
            gb.background = null
            if (premGauge) gb.background = round(if (LIGHT) 0xD9FFFFFF.toInt() else 0xD91B1724.toInt(), gs / 2)
            // esquina: automático = arriba, en el lado contrario al botón del navegador (como antes)
            var corner = if (premGauge) "bl" else prefs.getString("map_gauge_corner", "auto")
            if ("auto" == corner) corner = if (nbLeft) "tr" else "tl"
            val gLeft = corner!!.endsWith("l")
            val gBottom = corner!!.startsWith("b")
            gaugeTopLeft = gLeft && !gBottom
            var gx = if (gLeft) 12f else mapW - 12 - gs
            var gy = 52f
            if (gBottom) gx = if (gLeft) 12 + insL else mapW - 12 - gs - insR
            if (gBottom) {
                gy = Math.max(52f, panelY - 12 - gs)
                // abajo del mismo lado que el botón del navegador: se corre hacia adentro para no taparlo
                if (nbSize != 3 && gLeft == nbLeft) gx = if (gLeft) 12 + insL + nb + 12 else mapW - 12 - gs - insR - nb - 12
                mapGaugeBox = gb
            } else mapGaugeBox = null
            place(card, gb, gx, gy, gs, gs)
            if (!gLeft) { if (gBottom) ctlBottomEdge = Math.min(ctlBottomEdge, gy) else ctlTopEdge = Math.max(ctlTopEdge, gy + gs) }
        } else mapGaugeBox = null
        // 2.35: los botones de «Explorar» (a la derecha) quedan entre lo de arriba y lo de abajo de este tema
        if (liveMap != null && !faroT) {
            val cb = Math.min(if (hasPanel) panelY - 28 else mapH, ctlBottomEdge)
            val nbShown = nbSize != 3
            liveMap!!.setControlsInset(Math.max(56f, ctlTopEdge) * s, (mapH - cb) * s, if (!nbShown) 0 else if (nbLeft) -1 else 1,
                if (nbShown) (panelY - 12 - nb) * s else -1f, (nb + 12) * s)
        }
        ctlTopEdge = 0f
        ctlBottomEdge = 9999f

        val laneBox = FrameLayout(this)
        laneBox.background = round((CARD and 0x00FFFFFF) or 0xEB000000.toInt(), 10f)
        laneBox.setPadding((6 * s).toInt(), (4 * s).toInt(), (6 * s).toInt(), (4 * s).toInt())
        navLaneView = Nav.LaneStripView(this)
        navLaneView!!.setColors(TEXT, (MUTED and 0x00FFFFFF) or 0x66000000, BTN)
        laneBox.addView(navLaneView, FrameLayout.LayoutParams(-1, -1))
        laneBox.visibility = View.GONE
        navLaneBox = laneBox
        val laneW = Math.min(184f, Math.max(110f, mapW - 140))
        place(card, laneBox, (mapW - laneW) * 0.5f, 92f, laneW, 30f)

        speedSignTv = tv("", 15f, 0xFF181A1F.toInt(), true)
        speedSignTv!!.gravity = Gravity.CENTER
        speedSignTv!!.visibility = View.GONE
        val sdx = if (gaugeTopLeft) mapW - 58 else 12f
        place(card, speedSignTv!!, sdx, 92f, 46f, 46f)
        if (faroT) speedSignTv = null   // Faro: el límite va en el velocímetro

        camBadgeTv = tv("", 11f, Color.WHITE, true)
        camBadgeTv!!.background = round(0xFFD92B2B.toInt(), 10f)
        camBadgeTv!!.setPadding((8 * s).toInt(), (3 * s).toInt(), (8 * s).toInt(), (3 * s).toInt())
        camBadgeTv!!.visibility = View.GONE
        placeWrap(card, camBadgeTv!!, if (gaugeTopLeft) Math.max(12f, mapW - 108) else 12f, 144f)

        updateNavHud()
        navBtn.setOnClickListener {
            openNavApp()
        }
        navBtn.setOnLongClickListener {
            pickFor("nav_app", "Navegación")
            true
        }

        val slotW = (panelW - 28) / 2
        val fullW = panelW - 20
        var aa: View? = null
        var cp: View? = null
        if (!carbT) { aaBtnTv = null; aaSubTv = null; cpSubTv = null }
        var x = 10f
        if (showAa) {
            val aaV = projButton("navigation", "Android Auto", if (faroT) Faro.tile(LIGHT) else RED, !faroT)
            aa = aaV
            if (faroT) faroProj(aaV, true)
            aaBtnTv = aaV.tag as TextView
            val w = if (nBtn == 2 || wx) slotW else fullW
            place(panel, aaV, x, 10f, w, 64f)
            x += w + 8
        }
        if (showCp) {
            val cpV = projButton("phone_iphone", "CarPlay", if (faroT) Faro.tile(LIGHT) else BTN, false)
            cp = cpV
            if (faroT) faroProj(cpV, false)
            cpSubTv = cpV.tag as TextView
            val w = if (nBtn == 2 || wx) slotW else fullW
            place(panel, cpV, x, 10f, w, 64f)
            x += w + 8
        }
        if (!carbT) aaSubTv = aaBtnTv
        panelWx = null
        if (wx) buildPanelWeather(panel, x, if (nBtn == 0) fullW else slotW, nBtn == 0)

        // Android Auto / CarPlay plegables: una flechita los esconde para ver todo el mapa (Druids07, idea de Andrés).
        // Tocar o deslizar la flechita hacia arriba los muestra; hacia abajo (o deslizar los botones) los esconde.
        val handle = FrameLayout(this)
        handle.background = round(if (faroT) Faro.glass(LIGHT) else (CARD and 0x00FFFFFF) or 0xEB000000.toInt(), 11f)
        val chev = icon("chevron_right", 18f)
        val clp = FrameLayout.LayoutParams((18 * s).toInt(), (18 * s).toInt())
        clp.gravity = Gravity.CENTER
        handle.addView(chev, clp)
        place(card, handle, 12 + insL + (panelW - 64) / 2, panelY - 28, 64f, 24f)
        val shift = 96 * s
        val moving = if (mapGaugeBox != null) arrayOf<View>(panel, navBtn, handle, mapGaugeBox!!) else arrayOf<View>(panel, navBtn, handle)
        if (!hasPanel) handle.visibility = View.GONE
        val open0 = prefs.getBoolean("aa_panel_open", true)
        for (v in moving) v.translationY = if (open0) 0f else shift
        chev.rotation = if (open0) 90f else -90f
        // #68: lo que tapan abajo el panel y su flechita (abierto / plegado), para el carro «Abajo»
        val coverOpen = if (hasPanel) (mapH - panelY + 28) * s else 0f
        val coverShut = if (hasPanel) 28 * s else 0f
        if (liveMap != null) liveMap!!.setBottomCover(if (open0) coverOpen else coverShut)
        val setOpen = arrayOfNulls<Runnable>(2)   // [0] mostrar, [1] esconder
        for (k in 0 until 2) {
            val show = k == 0
            setOpen[k] = Runnable {
                prefs.edit().putBoolean("aa_panel_open", show).apply()
                for (v in moving) v.animate().translationY(if (show) 0f else shift).setDuration(220)
                chev.animate().rotation(if (show) 90f else -90f).setDuration(220)
                if (liveMap != null) liveMap!!.setBottomCover(if (show) coverOpen else coverShut)
            }
        }
        handle.setOnTouchListener(object : View.OnTouchListener {
            var y0 = 0f
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                if (e.actionMasked == MotionEvent.ACTION_DOWN) { y0 = e.rawY; return true }
                if (e.actionMasked != MotionEvent.ACTION_UP) return true
                val d = e.rawY - y0
                val isOpen = prefs.getBoolean("aa_panel_open", true)
                if (d < -12 * s) setOpen[0]!!.run()
                else if (d > 12 * s) setOpen[1]!!.run()
                else setOpen[if (isOpen) 1 else 0]!!.run()
                return true
            }
        })
        val swipeDown = object : View.OnTouchListener {
            var x0 = 0f
            var y0 = 0f
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                if (e.actionMasked == MotionEvent.ACTION_DOWN) { x0 = e.rawX; y0 = e.rawY; return false }
                if (e.actionMasked != MotionEvent.ACTION_UP) return false
                val dx = e.rawX - x0
                val d = e.rawY - y0
                if (d < 30 * s || d < 2 * Math.abs(dx)) return false
                val c = MotionEvent.obtain(e)
                c.action = MotionEvent.ACTION_CANCEL
                v.onTouchEvent(c)   // que no abra Android Auto/CarPlay
                c.recycle()
                setOpen[1]!!.run()
                return true
            }
        }
        if (panelWx != null) panelWx!!.setOnTouchListener(swipeDown)
        val aaV = aa
        if (aaV != null) {
            aaV.setOnTouchListener(swipeDown)
            aaV.setOnClickListener {
                openAndroidAuto()
            }
            aaV.setOnLongClickListener {
                chooseConnection(null)
                true
            }
        }
        val cpV = cp
        if (cpV != null) {
            cpV.setOnTouchListener(swipeDown)
            cpV.setOnClickListener {
                openCarPlay()
            }
            cpV.setOnLongClickListener {
                pickFor("carplay", "CarPlay")
                true
            }
        }
        updateMapTag()
    }

    /**
     * Clima en el panel del mapa (2.18, Reinaldo): ícono, temperatura, estado y máx/mín. A todo el ancho (sin botones
     * de conexión) también muestra las próximas horas. Tocarlo abre el detalle.
     */
    private fun buildPanelWeather(panel: FrameLayout, x: Float, w: Float, wide: Boolean) {
        val b = LinearLayout(this)
        b.gravity = Gravity.CENTER_VERTICAL
        b.background = round(BTN, 14f)
        b.setPadding((12 * s).toInt(), 0, (10 * s).toInt(), 0)
        panelWxIc = icon("cloud", 30f)
        b.addView(panelWxIc, LinearLayout.LayoutParams((30 * s).toInt(), (30 * s).toInt()))
        panelWxTemp = tv("--°", 22f, TEXT, true)
        panelWxTemp!!.setPadding((8 * s).toInt(), 0, (8 * s).toInt(), 0)
        b.addView(panelWxTemp)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        panelWxDesc = tv("Clima", 13f, TEXT, true)
        panelWxHiLo = tv("", 11f, MUTED, false)
        panelWxHiLo!!.setPadding(0, (3 * s).toInt(), 0, 0)
        col.addView(panelWxDesc)
        col.addView(panelWxHiLo)
        b.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        panelWxHours = null
        if (wide) {
            panelWxHours = LinearLayout(this)
            panelWxHours!!.gravity = Gravity.CENTER_VERTICAL or Gravity.RIGHT
            b.addView(panelWxHours, LinearLayout.LayoutParams(-2, -1))
        }
        place(panel, b, x, 10f, w, 64f)
        b.setOnClickListener {
            showWeatherDetail()
        }
        panelWx = b
        showPanelWeather()
    }

    /** Tira de arriba del mapa: etiqueta del GPS (toca para arreglarla) y botón «Ir a…». */
    private fun buildAaCardRestTopStrip(card: FrameLayout) {
    val topRow = LinearLayout(this)
    topRow.gravity = Gravity.CENTER_VERTICAL
    val tag = LinearLayout(this)
    tag.gravity = Gravity.CENTER_VERTICAL
    tag.background = round((CARD and 0x00FFFFFF) or 0xE0000000.toInt(), 12f)
    tag.setPadding((12 * s).toInt(), (7 * s).toInt(), (12 * s).toInt(), (7 * s).toInt())
    tag.addView(icon("my_location", 16f), LinearLayout.LayoutParams((16 * s).toInt(), (16 * s).toInt()))
    mapTagTv = tv("Buscando GPS…", 13f, TEXT, true)
    mapTagTv!!.setPadding((8 * s).toInt(), 0, 0, 0)
    tag.addView(mapTagTv)
    topRow.addView(tag)
    tag.setOnClickListener {
        fixGps()
    }

    val goBtn = LinearLayout(this)
    goBtn.gravity = Gravity.CENTER_VERTICAL
    goBtn.background = round((CARD and 0x00FFFFFF) or 0xE0000000.toInt(), 12f)
    goBtn.setPadding((10 * s).toInt(), (7 * s).toInt(), (12 * s).toInt(), (7 * s).toInt())
    val goIc = icon("navigation", 16f)
    goIc.setColorFilter(RED)
    goBtn.addView(goIc, LinearLayout.LayoutParams((16 * s).toInt(), (16 * s).toInt()))
    val goTv = tv("Ir a…", 13f, TEXT, true)
    goTv.setPadding((6 * s).toInt(), 0, 0, 0)
    goBtn.addView(goTv)
    val glp = LinearLayout.LayoutParams(-2, -2)
    glp.leftMargin = (8 * s).toInt()
    topRow.addView(goBtn, glp)
    goBtn.setOnClickListener {
        openNavSearch()
    }
    if (!prefs.getBoolean("map_live", true) || "internal" != prefs.getString("nav_app", null)) goBtn.visibility = View.GONE
    navSearchBtn = goBtn
    mapTagBox = topRow
    // Mirage Glass: la ventana es angosta; arriba solo «Ir a…» (con la navegación integrada) y sin la etiqueta del GPS
    if (premium && Prem.mirage()) { tag.visibility = View.GONE; (goBtn.layoutParams as LinearLayout.LayoutParams).leftMargin = 0 }
    placeWrap(card, topRow, if (premium && Prem.mirage()) 10f else 16f, if (premium && Prem.mirage()) 10f else 16f)
    }

    /** HUD de navegación: giro, distancia, hora de llegada, paso y botón de parar. */
    private fun buildAaCardRestHud(card: FrameLayout) {
val hud = LinearLayout(this)
hud.orientation = LinearLayout.HORIZONTAL
hud.gravity = Gravity.CENTER_VERTICAL
hud.background = round((CARD and 0x00FFFFFF) or 0xEB000000.toInt(), 16f)
hud.setPadding((10 * s).toInt(), (8 * s).toInt(), (10 * s).toInt(), (8 * s).toInt())
val turnBox = FrameLayout(this)
turnBox.background = round(RED, 12f)
navTurnIc = Nav.ManeuverView(this)
turnBox.addView(navTurnIc, FrameLayout.LayoutParams(-1, -1))
hud.addView(turnBox, LinearLayout.LayoutParams((48 * s).toInt(), (48 * s).toInt()))
val hudMid = LinearLayout(this)
hudMid.orientation = LinearLayout.VERTICAL
hudMid.setPadding((12 * s).toInt(), 0, (8 * s).toInt(), 0)
val hudTop = LinearLayout(this)
hudTop.gravity = Gravity.CENTER_VERTICAL
navDistTv = tv("", 19f, TEXT, true)
hudTop.addView(navDistTv, LinearLayout.LayoutParams(0, -2, 1f))
navEtaTv = tv("", 12f, MUTED, false)
navEtaTv!!.gravity = Gravity.RIGHT
navEtaTv!!.setPadding((8 * s).toInt(), (2 * s).toInt(), (4 * s).toInt(), (2 * s).toInt())
navEtaTv!!.setOnClickListener {
    val clock = !prefs.getBoolean("nav_eta_clock", false)
    prefs.edit().putBoolean("nav_eta_clock", clock).apply()
    updateNavHud()
    toast(if (clock) "Mostrando hora de llegada" else "Mostrando tiempo restante")
}
hudTop.addView(navEtaTv)
hudMid.addView(hudTop)
navStepTv = tv("", 13f, SOFT, false)
navStepTv!!.isSingleLine = false
navStepTv!!.maxLines = 2
navStepTv!!.setPadding(0, (2 * s).toInt(), 0, 0)
hudMid.addView(navStepTv)
hud.addView(hudMid, LinearLayout.LayoutParams(0, -2, 1f))
val stopBtn = tv("✕", 14f, TEXT, true)
stopBtn.gravity = Gravity.CENTER
stopBtn.background = round(BTN, 17f)
hud.addView(stopBtn, LinearLayout.LayoutParams((34 * s).toInt(), (34 * s).toInt()))
stopBtn.setOnClickListener {
    stopInternalNav()
}
hud.setOnClickListener {
    openNavMenu()
}
navHud = hud
place(card, hud, 12f, 12f, mapW - 24, 72f)
    }

    private fun deg(t: Double): String = I18n.integer(Math.round(t)) + "°"

    private fun hourLabel(hh: Int): String {
        val fmt = prefs.getString("clock", "auto")
        val h24 = "24" == fmt || ("auto" == fmt && android.text.format.DateFormat.is24HourFormat(this))
        val c = Calendar.getInstance()
        c.set(Calendar.HOUR_OF_DAY, hh)
        c.set(Calendar.MINUTE, 0)
        return I18n.sdf(if (h24) "HH:mm" else "h a").format(c.time)
    }

    private fun showPanelWeather() {
        renderFaroWx()
        renderCardsWx()
        renderCockpitWx()
        renderMirageWx()
        if (panelWx == null) return
        val n = weatherNow
        if (n == null) {
            panelWxIc!!.setImageBitmap(asset("ic/cloud.png"))
            panelWxTemp!!.text = "--°"
            panelWxDesc!!.text = I18n.t("Clima")
            panelWxHiLo!!.text = I18n.t(if (wLat.isNaN()) "Esperando la ubicación…" else "Cargando…")
            if (panelWxHours != null) panelWxHours!!.removeAllViews()
            return
        }
        panelWxIc!!.setImageBitmap(asset("ic/" + Weather.icon(n.code, n.day) + ".png"))
        panelWxTemp!!.text = deg(n.temp)
        panelWxDesc!!.text = I18n.t(Weather.describe(n.code))
        val d = n.today()
        val hl = if (d != null) I18n.t("Máx " + deg(d.hi) + " · Mín " + deg(d.lo)) else (n.city ?: "")
        panelWxHiLo!!.text = hl
        if (panelWxHours != null) {
            panelWxHours!!.removeAllViews()
            var i = 1
            while (i < n.hours.size && i <= 3) {
                val hr = n.hours[i]
                val c = LinearLayout(this)
                c.orientation = LinearLayout.VERTICAL
                c.gravity = Gravity.CENTER_HORIZONTAL
                c.addView(tv(hourLabel(hr.hour), 10f, MUTED, false))
                val ic = icon(Weather.icon(hr.code, hr.day), 16f)
                c.addView(ic, LinearLayout.LayoutParams((16 * s).toInt(), (16 * s).toInt()))
                c.addView(tv(deg(hr.temp), 12f, TEXT, true))
                val lp = LinearLayout.LayoutParams((52 * s).toInt(), -2)
                panelWxHours!!.addView(c, lp)
                i++
            }
        }
    }

    /** Probabilidad de lluvia con el ícono del paraguas (vacío si no va a llover). */
    private fun rainView(pct: Int, size: Float, gravity: Int): View {
        val l = LinearLayout(this)
        l.gravity = gravity
        if (pct > 0) {
            val u = icon("umbrella", size)
            u.alpha = 0.6f
            l.addView(u, LinearLayout.LayoutParams((size * s).toInt(), (size * s).toInt()))
            val t = tv(I18n.integer(pct.toLong()) + "%", size, MUTED, false)
            t.setPadding((3 * s).toInt(), 0, 0, 0)
            l.addView(t)
        } else l.addView(tv(" ", size, MUTED, false))
        return l
    }

    /** Detalle del clima: ahora, próximas horas y los próximos días (tocando el clima de arriba o el del panel). */
    private fun showWeatherDetail() {
        val n = weatherNow
        if (!prefs.getBoolean("weather_on", true)) { toast("El clima está apagado en Ajustes → Mapa y clima"); return }
        if (n == null) { toast(if (wLat.isNaN()) "Esperando la ubicación para el clima…" else "Cargando el clima…"); refreshWeatherNow(); return }
        val pad = (20 * s).toInt()
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(pad, pad / 2, pad, pad / 2)

        val head = LinearLayout(this)
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(icon(Weather.icon(n.code, n.day), 48f), LinearLayout.LayoutParams((48 * s).toInt(), (48 * s).toInt()))
        val big = tv(deg(n.temp) + n.unit, 40f, TEXT, true)
        big.setPadding((14 * s).toInt(), 0, (16 * s).toInt(), 0)
        head.addView(big)
        val hc = LinearLayout(this)
        hc.orientation = LinearLayout.VERTICAL
        hc.addView(tv(Weather.describe(n.code), 17f, TEXT, true))
        val extra = StringBuilder()
        if (!n.feels.isNaN()) extra.append(I18n.t("Sensación " + deg(n.feels)))
        if (n.humidity >= 0) extra.append(if (extra.length > 0) " · " else "").append(I18n.t("Humedad " + I18n.integer(n.humidity.toLong()) + "%"))
        if (!n.wind.isNaN()) extra.append(if (extra.length > 0) " · " else "").append(I18n.t("Viento " + I18n.integer(Math.round(n.wind)) + " " + n.windUnit))
        val ex2 = tv(extra.toString(), 13f, MUTED, false)
        ex2.isSingleLine = false
        ex2.setPadding(0, (4 * s).toInt(), 0, 0)
        hc.addView(ex2)
        head.addView(hc, LinearLayout.LayoutParams(0, -2, 1f))
        box.addView(head)

        if (n.hours.isNotEmpty()) {
            val ht = tv("PRÓXIMAS HORAS", 11f, MUTED, true)
            ht.setPadding(0, (16 * s).toInt(), 0, (6 * s).toInt())
            box.addView(ht)
            val hs = android.widget.HorizontalScrollView(this)
            hs.isHorizontalScrollBarEnabled = false
            val hrow = LinearLayout(this)
            for (i in n.hours.indices) {
                val hr = n.hours[i]
                val c = LinearLayout(this)
                c.orientation = LinearLayout.VERTICAL
                c.gravity = Gravity.CENTER_HORIZONTAL
                c.addView(tv(if (i == 0) I18n.t("Ahora") else hourLabel(hr.hour), 11f, MUTED, false))
                c.addView(icon(Weather.icon(hr.code, hr.day), 22f), LinearLayout.LayoutParams((22 * s).toInt(), (22 * s).toInt()))
                c.addView(tv(deg(hr.temp), 14f, TEXT, true))
                c.addView(rainView(hr.rain, 10f, Gravity.CENTER_HORIZONTAL))
                hrow.addView(c, LinearLayout.LayoutParams((64 * s).toInt(), -2))
            }
            hs.addView(hrow)
            box.addView(hs)
        }
        if (n.days.size > 1) {
            val dt = tv("PRÓXIMOS DÍAS", 11f, MUTED, true)
            dt.setPadding(0, (14 * s).toInt(), 0, (4 * s).toInt())
            box.addView(dt)
            val df = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US)
            for (i in n.days.indices) {
                val d = n.days[i]
                var name: String?
                if (i == 0) name = I18n.t("Hoy")
                else {
                    try { name = I18n.sdf("EEEE").format(df.parse(d.date)) } catch (e: Throwable) { name = d.date }
                    if (name!!.length > 0) name = Character.toUpperCase(name!![0]) + name!!.substring(1)
                }
                val r = LinearLayout(this)
                r.gravity = Gravity.CENTER_VERTICAL
                r.setPadding(0, (4 * s).toInt(), 0, (4 * s).toInt())
                r.addView(tv(name!!, 14f, TEXT, false), LinearLayout.LayoutParams(0, -2, 1f))
                r.addView(icon(Weather.icon(d.code, true), 20f), LinearLayout.LayoutParams((20 * s).toInt(), (20 * s).toInt()))
                r.addView(rainView(d.rain, 12f, Gravity.RIGHT or Gravity.CENTER_VERTICAL), LinearLayout.LayoutParams((64 * s).toInt(), -2))
                val t = tv(deg(d.hi) + " / " + deg(d.lo), 14f, TEXT, true)
                t.gravity = Gravity.RIGHT
                r.addView(t, LinearLayout.LayoutParams((100 * s).toInt(), -2))
                box.addView(r)
            }
        }
        val sv = android.widget.ScrollView(this)
        sv.addView(box)
        TB(this, dlg())
            .setTitle(n.city ?: I18n.t("Clima"))
            .setView(sv)
            .setPositiveButton("Cerrar", null)
            .show()
    }

    /** Botón de proyección: ícono + título + subtítulo (el subtítulo se guarda en getTag()). */
    private fun projButton(ic: String, title: String, color: Int, filled: Boolean): View {
        val b = LinearLayout(this)
        b.gravity = Gravity.CENTER_VERTICAL
        b.background = round(color, 14f)
        b.setPadding((12 * s).toInt(), 0, (8 * s).toInt(), 0)
        val pic = icon(ic, 26f)
        if (filled) pic.clearColorFilter()
        b.addView(pic, LinearLayout.LayoutParams((26 * s).toInt(), (26 * s).toInt()))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding((10 * s).toInt(), 0, 0, 0)
        col.addView(tv(title, 15f, if (filled) Color.WHITE else TEXT, true))
        val sub = tv("", 11f, if (filled) 0xD9FFFFFF.toInt() else MUTED, false)
        sub.setPadding(0, (3 * s).toInt(), 0, 0)
        col.addView(sub)
        b.addView(col, LinearLayout.LayoutParams(-1, -2))
        b.tag = sub
        return b
    }

    // ── mapa en vivo ──

    private fun seedLastLocation() {
        var best: Location? = null
        for (p in arrayOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, "passive")) {
            try {
                val l = lm!!.getLastKnownLocation(p)
                if (validLoc(l) && (best == null || l!!.time > best!!.time)) best = l
            } catch (ignored: Throwable) { }
        }
        if (best != null) { feedMap(best); return }
        // #37: la pantalla no recuerda ninguna ubicación buena (o solo el 0,0): se usa la última que guardó StradaOS.
        // Solo ubica el mapa; no pasa por la navegación para no recalcular con una posición vieja.
        val sv = savedLoc() ?: return
        if (wLat.isNaN() || wLon.isNaN()) { wLat = sv.latitude; wLon = sv.longitude }
        if (liveMap != null && !liveMap!!.hasFix()) {
            liveMap!!.setPosition(sv.latitude, sv.longitude, Float.NaN, 0f)
            liveMap!!.visibility = View.VISIBLE
            updateMapTag()
        }
    }

    private var locSavedAt = 0L

    /** Guarda la última ubicación buena del GPS (cada 2 min como mucho) para cuando la pantalla arranque sin señal. */
    private fun saveLoc(l: Location) {
        val now = SystemClock.elapsedRealtime()
        if (locSavedAt != 0L && now - locSavedAt < 120000) return
        locSavedAt = now
        prefs.edit().putFloat("last_lat", l.latitude.toFloat()).putFloat("last_lon", l.longitude.toFloat()).apply()
    }

    private fun savedLoc(): Location? {
        if (!prefs.contains("last_lat")) return null
        val l = Location("saved")
        l.latitude = prefs.getFloat("last_lat", 0f).toDouble()
        l.longitude = prefs.getFloat("last_lon", 0f).toDouble()
        return if (validLoc(l)) l else null
    }

    /** Pruebas: «calle-demo:texto» fija el nombre de la calle (las lecturas del GPS no lo cambian hasta «calle-demo:»). */
    private var roadDemo = false

    private fun feedMap(l: Location?) {
        if (l != null && !validLoc(l)) return
        if (l != null) {
            wLat = l.latitude; wLon = l.longitude
            if (Nav.active != null) {
                Nav.onLocation(this, l, useMph(), Runnable {
                    if (Nav.active == null) {
                        LiveMapView.headingUp = prefs.getBoolean("map_heading", false)
                        toast("Llegaste a tu destino")
                    }
                    updateNavHud()
                    if (liveMap != null) liveMap!!.invalidate()
                })
                updateNavHud()
            }
        }
        if (liveMap == null || l == null) return
        val kmh = if (l.hasSpeed()) l.speed * 3.6f else 0f
        liveMap!!.setPosition(l.latitude, l.longitude, if (l.hasBearing() && kmh > 4) l.bearing else Float.NaN, kmh)
        // 2.43 (#85): nombre de la calle debajo de la flecha (del archivo .map o por internet, con calma)
        if (LiveMapView.roadLabel && !roadDemo) RoadName.update(this, l.latitude, l.longitude, if (l.hasBearing() && kmh > 4) l.bearing else Float.NaN)
        liveMap!!.visibility = View.VISIBLE
        updateMapTag()
    }

    /** km/h o mph: lo elegido, o mph en EE. UU., Reino Unido, Liberia y Birmania. */
    private fun useMph(): Boolean {
        val u = prefs.getString("speed_unit", "auto")
        if ("mph" == u) return true
        if ("kmh" == u) return false
        val c = java.util.Locale.getDefault().country
        return "US" == c || "GB" == c || "LR" == c || "MM" == c
    }

    /** 0 = bien (o buscando señal), 1 = StradaOS sin permiso de ubicación, 2 = ubicación del equipo apagada. */
    private fun gpsState(): Int {
        try {
            if (SDK >= 23 && checkSelfPermission(android.Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) return 1
        } catch (ignored: Throwable) { }
        try {
            val gps = lm!!.isProviderEnabled(LocationManager.GPS_PROVIDER)
            var net = false
            try { net = lm!!.isProviderEnabled(LocationManager.NETWORK_PROVIDER) } catch (ignored: Throwable) { }
            if (!gps && !net) return 2
        } catch (ignored: Throwable) { }
        return 0
    }

    /** Toca el letrero del mapa: pide el permiso o abre los ajustes de ubicación según la causa. */
    private fun fixGps() {
        val st = gpsState()
        if (st == 1) {
            var asked = false
            if (!prefs.getBoolean("loc_asked", false)) {
                try { asked = !Modern.ensurePermissions(this, 78) } catch (ignored: Throwable) { }
            }
            if (!asked) {
                try {
                    startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + packageName))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    toast("Permisos → Ubicación → Permitir")
                } catch (e: Throwable) { toast("Activa la ubicación para StradaOS en los ajustes de la pantalla") }
            }
            prefs.edit().putBoolean("loc_asked", true).apply()
        } else if (st == 2) {
            try {
                startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                toast("Activa la ubicación (GPS)")
            } catch (e: Throwable) { toast("Activa la ubicación (GPS) en los ajustes de la pantalla") }
        } else {
            showMapDiag()
        }
    }

    /** Diagnóstico del mapa con la causa del GPS arriba. */
    private fun mapDiag(): String {
        val st = gpsState()
        var gpsOn = false
        var netOn = false
        try { gpsOn = lm!!.isProviderEnabled(LocationManager.GPS_PROVIDER) } catch (ignored: Throwable) { }
        try { netOn = lm!!.isProviderEnabled(LocationManager.NETWORK_PROVIDER) } catch (ignored: Throwable) { }
        var hasGps = false
        try { hasGps = lm!!.getProvider(LocationManager.GPS_PROVIDER) != null } catch (ignored: Throwable) { }
        val ago = if (lastFixAny > 0) (SystemClock.elapsedRealtime() - lastFixAny) / 1000 else -1L
        val head = "Permiso de ubicación: " + (if (st == 1) "NO (toca el letrero del mapa)" else "sí") +
            "\nGPS del equipo: " + (if (!hasGps) "no encontrado" else if (gpsOn) "encendido" else "apagado") +
            " · ubicación por red: " + (if (netOn) "encendida" else "apagada") +
            "\nÚltima señal: " + (if (ago < 0) "ninguna desde que abrió StradaOS" else if (ago < 120) "hace " + ago + " s" else "hace " + (ago / 60) + " min") +
            (if (gpsStartAt > 0) "\nBuscando desde hace " + ((SystemClock.elapsedRealtime() - gpsStartAt) / 60000) + " min" else "")
        return I18n.lines(head + "\n\n" + (if (liveMap != null) liveMap!!.diag() else "Mapa en vivo apagado"))!!
    }

    private fun showMapDiag() {
        TB(this, dlg()).diag().setTitle("Diagnóstico del mapa").setMessage(mapDiag()).setPositiveButton("OK", null).show()
    }

    /**
     * Toque largo en el mapa con la navegación integrada: alfiler en el punto y «Navegar hasta aquí» (solo Navegar y
     * Cancelar; las paradas siguen en el botón del navegador y el diagnóstico en Ajustes → Mapa).
     */
    private fun askNavHere(lat: Double, lon: Double) {
        val p = Nav.pointPlace(lat, lon)
        val where = tv("", 16f, SOFT, false)
        where.isSingleLine = false
        where.maxLines = 4
        where.gravity = Gravity.CENTER_HORIZONTAL
        where.setLineSpacing(0f, 1.22f)
        where.setPadding((28 * s).toInt(), (4 * s).toInt(), (28 * s).toInt(), (12 * s).toInt())
        where.text = p.name + "\n" + p.sub
        val open = booleanArrayOf(true)
        Nav.reverse(this, lat, lon, { places, _ ->
            if (!open[0] || places == null || places.isEmpty()) return@reverse
            val r = places[0]   // el nombre de la dirección; las coordenadas siguen siendo las tocadas
            p.name = r.name
            p.sub = r.sub
            where.text = if (r.sub != null && r.sub!!.length > 0) r.name + "\n" + r.sub else r.name
        })
        val d = TB(this, dlg()).setTitle("Navegar hasta aquí").setView(where)
            .setPositiveButton("Navegar", { _, _ -> startInternalNav(p) })
            .setNegativeButton("Cancelar", null)
            .create()
        d.setOnDismissListener {
            open[0] = false
            if (liveMap != null) liveMap!!.setPin(Double.NaN, 0.0)
        }
        if (liveMap != null) {
            val lmv = liveMap!!
            lmv.setPin(lat, lon)
            // la ventana va al lado contrario del alfiler, para que se vea dónde se tocó
            val at = IntArray(2)
            lmv.getLocationOnScreen(at)
            val x = at[0] + lmv.pressX()
            val y = at[1] + lmv.pressY()
            val dm = resources.displayMetrics
            val w = d.window
            if (w != null) {
                val lp = w.attributes
                if (dm.widthPixels >= dm.heightPixels) {
                    w.setGravity((if (x > dm.widthPixels / 2f) Gravity.LEFT else Gravity.RIGHT) or Gravity.CENTER_VERTICAL)
                    lp.x = (16 * s).toInt()
                } else {
                    w.setGravity((if (y > dm.heightPixels / 2f) Gravity.TOP else Gravity.BOTTOM) or Gravity.CENTER_HORIZONTAL)
                    lp.y = (16 * s).toInt()
                }
                w.attributes = lp
            }
        }
        d.show()
    }

    private fun updateMapTag() {
        val tag = mapTagTv ?: return
        val live = lastFix > 0
        val st = gpsState()
        if (!prefs.getBoolean("map_live", true)) tag.text = I18n.t("Mapa en vivo apagado")
        else if (!live && st == 1) tag.text = I18n.t("Sin permiso de ubicación · toca aquí")
        else if (!live && st == 2) tag.text = I18n.t("Ubicación apagada · toca aquí")
        else if (liveMap == null || !liveMap!!.hasFix())
            tag.text = I18n.t(if (gpsStartAt > 0 && SystemClock.elapsedRealtime() - gpsStartAt > 180000) "Sin señal GPS · toca aquí" else "Buscando GPS…")
        else if (liveMap!!.usingFile()) tag.text = I18n.t(if (live) "Mapa sin conexión" else "Sin señal GPS · mapa sin conexión")
        else if (liveMap!!.offline()) tag.text = I18n.t(if (live) "En vivo · sin internet" else "Sin señal GPS ni internet")
        else tag.text = I18n.t(if (live) "Mapa en vivo" else "Sin señal GPS · última posición")
        updateFaroPill()
    }

    private fun updateNavHud() {
        val r = Nav.active
        val mph = useMph()
        val st = Nav.currentStep()
        if (topNavPill != null) {
            val showPill = r != null && (!showMap || !prefs.getBoolean("map_live", true))
            topNavPill!!.visibility = if (showPill) View.VISIBLE else View.GONE
            if (showPill) {
                if (topNavIc != null) topNavIc!!.setIcon(if (st != null) st.icon else 0)
                if (topNavDistTv != null) {
                    val td = if (Nav.rerouting) I18n.t("Recalculando…")
                        else if (Nav.offlineOffRoute) Nav.fmtStepDist(Nav.offRouteM, mph)
                        else Nav.fmtStepDist(Nav.distToStepM, mph)
                    topNavDistTv!!.text = td
                }
            }
        }
        if (navHud == null || mapTagBox == null) return
        if (r == null) {
            navHud!!.visibility = View.GONE
            if (navLaneBox != null) navLaneBox!!.visibility = View.GONE
            if (speedSignTv != null) speedSignTv!!.visibility = View.GONE
            if (camBadgeTv != null) camBadgeTv!!.visibility = View.GONE
            mapTagBox!!.visibility = View.VISIBLE
            return
        }
        mapTagBox!!.visibility = View.GONE
        navHud!!.visibility = View.VISIBLE
        if (navTurnIc != null) navTurnIc!!.setIcon(if (st != null) st.icon else 0)
        if (navEtaTv != null) {
            var eta = Nav.fmtEta(this, Nav.remDurS, Nav.remDistM, mph)
            if ("map" == r.source && r.offline) eta = eta + " · " + I18n.t("aproximada")
            val dMin = Math.round(Nav.trafficDelayS / 60.0).toInt()
            if (dMin >= 1) {
                eta = eta + " (+" + dMin + " min)"
                navEtaTv!!.setTextColor(if (dMin >= 8) RED else 0xFFF5A623.toInt())
            } else {
                navEtaTv!!.setTextColor(MUTED)
            }
            navEtaTv!!.text = eta
        }
        if (navLaneBox != null && navLaneView != null) {
            // guía de carriles: para una próxima versión (opcional, sin ajuste todavía)
            if (prefs.getBoolean("nav_lanes", false) && st != null && st.lanes != null && st.lanes!!.isNotEmpty() && Nav.distToStepM <= 1200) {
                navLaneView!!.setLanes(st.lanes)
                navLaneBox!!.visibility = View.VISIBLE
            } else {
                navLaneBox!!.visibility = View.GONE
            }
        }
        if (speedSignTv != null) {
            if (Nav.curSpeedLimitKmh > 0 && prefs.getBoolean("nav_speed_alert", false)) {
                val v = if (mph) Math.max(5, (Math.round((Nav.curSpeedLimitKmh / 1.60934) / 5.0) * 5).toInt()) else Nav.curSpeedLimitKmh
                val sg = GradientDrawable()
                sg.shape = GradientDrawable.OVAL
                if (Nav.speedingAlert) {
                    sg.setColor(0xFFD92B2B.toInt())
                    speedSignTv!!.setTextColor(Color.WHITE)
                } else {
                    sg.setColor(0xFFFDFDFE.toInt())
                    sg.setStroke(Math.max(2, (4 * s).toInt()), 0xFFD92B2B.toInt())
                    speedSignTv!!.setTextColor(0xFF181A1F.toInt())
                }
                speedSignTv!!.background = sg
                speedSignTv!!.text = v.toString()
                speedSignTv!!.visibility = View.VISIBLE
            } else {
                speedSignTv!!.visibility = View.GONE
            }
        }
        if (camBadgeTv != null) {
            if (Nav.nearbyCamera != null && Nav.nearbyCameraDistM >= 0 && prefs.getBoolean("nav_speed_cams", false)) {
                camBadgeTv!!.text = I18n.t("Radar") + " · " + Nav.fmtStepDist(Nav.nearbyCameraDistM, mph)
                camBadgeTv!!.visibility = View.VISIBLE
            } else {
                camBadgeTv!!.visibility = View.GONE
            }
        }
        val stepTxt = if (st != null && st.instruction != null) I18n.t(st.instruction) else (r.destName ?: "")
        if (Nav.rerouting) {
            if (navDistTv != null) navDistTv!!.text = I18n.t("Recalculando…")
            if (navStepTv != null) navStepTv!!.text = stepTxt
        } else if (Nav.offlineOffRoute) {
            if (navDistTv != null) navDistTv!!.text = Nav.fmtStepDist(Nav.offRouteM, mph)
            if (navStepTv != null) navStepTv!!.text = I18n.t("Sin conexión · vuelve a la ruta")
        } else {
            if (navDistTv != null) navDistTv!!.text = Nav.fmtStepDist(Nav.distToStepM, mph)
            if (navStepTv != null) navStepTv!!.text = stepTxt
        }
    }

    private fun buildAudioCard() {
        val audioCard = card(audX, rowY, audW, cardH, CARD)
        // contenido centrado: la tarjeta es más ancha sin la del vehículo y más alta con la barra compacta
        val dx = (audW - 248) / 2
        val dy = (cardH - 380) / 2
        val audioLbl = tv("AUDIO", 11f, MUTED, true)
        placeWrap(audioCard, audioLbl, 18f, 14f)
        sourceTv = tv("", 11f, RED, true)
        sourceTv!!.gravity = Gravity.RIGHT
        sourceTv!!.isSingleLine = true
        sourceTv!!.setPadding(0, 0, (4 * s).toInt(), 0)   // la última letra en negrita se recortaba en Android 11
        place(audioCard, sourceTv!!, 70f, 14f, audW - 88, 18f)   // ancho de sobra: en Android 11 «BLUETOOTH» salía cortado
        val art = PlayerArt(this, s, asset("ic/music_note.png"))
        playerArt = art
        // Tarjeta alta (barra lateral): diseño vertical que llena el alto en vez de dejar espacio vacío (Andrés, Picanto)
        tallPlayer = cardH - 380 >= 60 || shortVertical   // vertical bajo: el mismo diseño, calculado con el alto real
        val prev: View
        val play: View
        val next: View
        if (vertical && cardH < 240) {
            // Franja ancha (vertical sin la tarjeta del vehículo): carátula a la izquierda, canción al centro y
            // botones grandes a la derecha
            tallPlayer = false
            val A = cardH - 28
            val tx = 14 + A + 18
            val bs = 60f
            val ps = 78f
            val gap = 10f
            val bx = audW - 18 - (bs * 2 + ps + gap * 2)
            val tw = bx - tx - 12
            place(audioCard, art, 14f, 14f, A, A)
            audioCard.removeView(audioLbl)
            audioCard.removeView(sourceTv)
            sourceTv!!.gravity = Gravity.LEFT
            place(audioCard, sourceTv!!, tx, 22f, tw, 18f)
            trackTv = tv("Nada sonando", 20f, TEXT, true)
            place(audioCard, trackTv!!, tx, 46f, tw, 30f)
            artistTv = tv("Radio, Bluetooth o USB", 14f, MUTED, false)
            place(audioCard, artistTv!!, tx, 80f, tw, 22f)
            timePosTv = tv("", 13f, MUTED, false)
            place(audioCard, timePosTv!!, tx, 108f, tw, 20f)
            prev = circleIcon("skip_previous", bs, bs / 2, BTN)
            play = circleIcon("play_arrow", ps, ps * 0.47f, RED)
            next = circleIcon("skip_next", bs, bs / 2, BTN)
            place(audioCard, prev, bx, (cardH - bs) / 2, bs, bs)
            place(audioCard, play, bx + bs + gap, (cardH - ps) / 2, ps, ps)
            place(audioCard, next, bx + bs + gap + ps + gap, (cardH - bs) / 2, bs, bs)
        } else if (tallPlayer) {
            val big = audW >= 290
            val low = cardH < 380
            val bs = if (low) 52f else if (big) 66f else 60f
            val ps = if (low) 66f else if (big) 86f else 76f
            val gap = if (big) 12f else 10f
            val yb = cardH - (if (low) 16 else 22) - ps    // botones abajo
            val yt = yb - 18 - 18                    // tiempo (el avance lo muestra el anillo de la carátula)
            val ya = yt - 6 - 20                     // artista
            val yti = ya - 28                        // canción
            val area = yti - 10 - 38
            val A = Math.min(audW - 56, area)
            place(audioCard, art, (audW - A) / 2, 38 + (area - A) / 2, A, A)
            trackTv = tv("Nada sonando", 19f, TEXT, true)
            trackTv!!.gravity = Gravity.CENTER_HORIZONTAL
            trackTv!!.isSingleLine = true
            trackTv!!.ellipsize = android.text.TextUtils.TruncateAt.END
            place(audioCard, trackTv!!, 18f, yti, audW - 36, 26f)
            artistTv = tv("Radio, Bluetooth o USB", 14f, MUTED, false)
            artistTv!!.gravity = Gravity.CENTER_HORIZONTAL
            artistTv!!.isSingleLine = true
            artistTv!!.ellipsize = android.text.TextUtils.TruncateAt.END
            place(audioCard, artistTv!!, 18f, ya, audW - 36, 20f)
            timePosTv = tv("", 13f, MUTED, false)
            timePosTv!!.gravity = Gravity.CENTER_HORIZONTAL
            place(audioCard, timePosTv!!, 18f, yt, audW - 36, 18f)
            prev = circleIcon("skip_previous", bs, bs / 2, BTN)
            play = circleIcon("play_arrow", ps, ps * 0.47f, RED)
            next = circleIcon("skip_next", bs, bs / 2, BTN)
            val x0 = (audW - (bs * 2 + ps + gap * 2)) / 2
            place(audioCard, prev, x0, yb + (ps - bs) / 2, bs, bs)
            place(audioCard, play, x0 + bs + gap, yb, ps, ps)
            place(audioCard, next, x0 + bs + gap + ps + gap, yb + (ps - bs) / 2, bs, bs)
        } else {
            // carátula un poco más chica y textos más arriba y más altos: con fuentes de sistema altas (Android 13+)
            // la última línea quedaba cortada contra el botón ▶ (issue #18)
            place(audioCard, art, 38 + dx, 32 + dy, 172f, 172f)
            trackTv = tv("Nada sonando", 17f, TEXT, true)
            trackTv!!.gravity = Gravity.CENTER
            place(audioCard, trackTv!!, 14f, 210 + dy, audW - 28, 28f)
            artistTv = tv("Radio, Bluetooth o USB", 13f, MUTED, false)
            artistTv!!.gravity = Gravity.CENTER
            place(audioCard, artistTv!!, 14f, 240 + dy, audW - 28, 22f)
            timePosTv = tv("", 12f, MUTED, false)
            timePosTv!!.gravity = Gravity.CENTER
            place(audioCard, timePosTv!!, 14f, 264 + dy, audW - 28, 20f)
            // botones más grandes (antes 52/64): se tocan mejor con el carro en marcha
            prev = circleIcon("skip_previous", 60f, 30f, BTN)
            play = circleIcon("play_arrow", 74f, 36f, RED)
            next = circleIcon("skip_next", 60f, 30f, BTN)
            place(audioCard, prev, 20 + dx, 300 + dy, 60f, 60f)
            place(audioCard, play, 87 + dx, 293 + dy, 74f, 74f)
            place(audioCard, next, 168 + dx, 300 + dy, 60f, 60f)
        }
        playIc = (play as FrameLayout).getChildAt(0) as ImageView
        val goPrev = mediaClick(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        val goNext = mediaClick(KeyEvent.KEYCODE_MEDIA_NEXT)
        prev.setOnClickListener(goPrev)
        play.setOnClickListener(mediaClick(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        next.setOnClickListener(goNext)
        // deslizar sobre la tarjeta: ← siguiente canción, → anterior (como pasar páginas)
        audioCard.setOnTouchListener(object : View.OnTouchListener {
            var x0 = 0f
            var y0 = 0f
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                if (e.actionMasked == MotionEvent.ACTION_DOWN) { x0 = e.x; y0 = e.y; return false }
                if (e.actionMasked != MotionEvent.ACTION_UP) return false
                val dx2 = e.x - x0
                val dy2 = e.y - y0
                if (Math.abs(dx2) < 60 * s || Math.abs(dx2) < 2 * Math.abs(dy2)) return false
                val c = MotionEvent.obtain(e)
                c.action = MotionEvent.ACTION_CANCEL
                v.onTouchEvent(c)   // que no cuente como toque (abrir la app) ni como toque largo
                c.recycle()
                val nextSong = dx2 < 0
                (if (nextSong) goNext else goPrev).onClick(v)
                art.animate().translationX((if (nextSong) -24 else 24) * s).setDuration(120).withEndAction {
                    art.animate().translationX(0f).setDuration(160)
                }
                return true
            }
        })
        audioCard.setOnLongClickListener {
            showPlayerDiag()
            true
        }
        audioCard.setOnClickListener {
            openMusicApp()
        }
        renderTrack()
        // Oculta (2.18): se arma igual (la música sigue actualizándose sin fallar) pero no se muestra
        if (!showPlayer) board!!.removeView(audioCard)
    }

    private fun buildWebCard() {
        val webCard = card(760 + ex, 260f, 248f, 184f, CARD)
        val icBox = FrameLayout(this)
        icBox.background = round(RED_DARK, 16f)
        val g = icon("public", 30f)
        val lp = FrameLayout.LayoutParams((30 * s).toInt(), (30 * s).toInt())
        lp.gravity = Gravity.CENTER
        icBox.addView(g, lp)
        place(webCard, icBox, 18f, 20f, 56f, 56f)
        placeWrap(webCard, tv("Navegador", 18f, TEXT, true), 18f, 94f)
        placeWrap(webCard, tv("Internet desde la pantalla", 12f, MUTED, false), 18f, 122f)
        val arrow = tv("›", 26f, RED, false)
        placeWrap(webCard, arrow, 214f, 130f)
        webCard.setOnClickListener {
            openBrowser()
        }
        webCard.setOnLongClickListener {
            pickFor("web", "Navegador")
            true
        }
    }

    // ───────────────────────── barra inferior personalizable ─────────────────────────
    // Cada botón guarda en "dock_N" una app ("app:paquete/Actividad") o una función ("fn:id"), y en "dock_N_name"
    // un nombre propio opcional. Sin nada guardado, cada botón hace lo de siempre (DOCK_DEFAULT).

    /** Función de fábrica del botón i según la cantidad de botones: «Apps» siempre al final (2.19). Con 7, lo de siempre. */
    private fun dockDefault(i: Int): String {
        if (i == dockCount - 1) return "apps"
        if (i < 6) return DOCK_DEFAULT[i]
        val extra = arrayOf("music", "nav", "aa")
        return extra[Math.min(extra.size - 1, i - 6)]
    }

    private fun dockFn(id: String): Array<String> {
        for (f in DOCK_FNS) if (f[0] == id) return f
        return DOCK_FNS[DOCK_FNS.size - 1]
    }

    /** Lo que hace el botón N: "app:…" o "fn:…". Si la app elegida ya no está instalada, vuelve a lo de siempre. */
    private fun dockTarget(i: Int): String {
        var t = prefs.getString("dock_" + i, null)
        if (t != null && t.startsWith("app:")) {
            val cn = ComponentName.unflattenFromString(t.substring(4))
            if (cn != null && installed(cn.packageName)) return t
            t = null
        }
        return t ?: "fn:" + dockDefault(i)
    }

    private fun dockName(i: Int): String {
        val custom = (prefs.getString("dock_" + i + "_name", "") ?: "").trim()
        if (custom.length > 0) return custom
        val t = dockTarget(i)
        if (t.startsWith("app:")) return labelOf(t.substring(4))
        val id = t.substring(3)
        return if ("web" == id) "Navegador" else dockFn(id)[1]
    }

    /** Pack de íconos elegido (2.19); null = íconos de siempre. */
    private fun iconPack(): IconPack? {
        val p = prefs.getString("icon_pack", "") ?: ""
        if (p.length == 0) return null
        val ip = IconPack.get(this, p)
        if (ip == null && !installed(p)) prefs.edit().remove("icon_pack").apply()
        return ip
    }

    /** Ícono propio de la app para el tema que se ve (cajón → dejar presionada → «Editar ícono»); null = no tiene. */
    private fun customIcon(key: String?): Drawable? {
        try {
            val b = AppIcons.get(this, key, LIGHT)
            return if (b != null) android.graphics.drawable.BitmapDrawable(resources, b) else null
        } catch (e: Throwable) { return null }
    }

    /** Ícono de una app de la lista: el propio si tiene, si no el del pack si lo trae, si no el de siempre. */
    private fun iconOf(r: ResolveInfo): Drawable? {
        val own = customIcon(AppIcons.key(r.activityInfo.packageName, r.activityInfo.name))
        if (own != null) return own
        return stockIcon(r)
    }

    /** Ícono sin el propio: el del pack o el de siempre. */
    private fun stockIcon(r: ResolveInfo): Drawable? {
        try {
            val ip = iconPack()
            if (ip != null) {
                val d = ip.icon(ComponentName(r.activityInfo.packageName, r.activityInfo.name))
                if (d != null) return d
            }
        } catch (ignored: Throwable) { }
        try {
            return r.loadIcon(packageManager)
        } catch (e: OutOfMemoryError) {
            // 2.31: pantallas con poca memoria y muchas apps (la regresión lo vio en Android 4.1): un ícono genérico
            // en vez de cerrar StradaOS
            System.gc()
            try { return resources.getDrawable(android.R.drawable.sym_def_app_icon) } catch (t: Throwable) { return null }
        }
    }

    /**
     * Con «Íconos de las apps» (2.19, Reinaldo, Lucas Cacciola): la app que abre cada función (radio, Bluetooth,
     * cámara, archivos, navegación, música) con su propio ícono. null = se queda el ícono redondo de StradaOS.
     */
    private fun fnAppIcon(id: String): Drawable? {
        try {
            var saved: String? = null
            var slot = -1
            when (id) {
                "radio" -> slot = 0
                "bt" -> slot = 1
                "cam" -> slot = 2
                "files" -> slot = 3
                "nav" -> {
                    saved = prefs.getString("nav_app", null)
                    if ("internal" == saved) saved = null
                }
                "music" -> saved = prefs.getString("music_app", null)
                else -> return null
            }
            if (slot >= 0) {
                saved = prefs.getString(SLOTS[slot][0], null)
                if (saved == null) {
                    val r = find(SLOTS[slot][2], SLOTS[slot][3])
                    return if (r != null) iconOf(r) else null
                }
            }
            return if (saved != null) appIcon(saved) else null
        } catch (e: Throwable) {
            return null
        }
    }

    private fun appIcon(component: String): Drawable? {
        val own = customIcon(AppIcons.key(component))
        if (own != null) return own
        try {
            val ip = iconPack()
            if (ip != null) {
                val d = ip.icon(ComponentName.unflattenFromString(component))
                if (d != null) return d
            }
        } catch (ignored: Throwable) { }
        try {
            return getPackageManager().getActivityIcon(ComponentName.unflattenFromString(component)!!)
        } catch (e: Throwable) {
            try {
                return getPackageManager().getApplicationIcon(ComponentName.unflattenFromString(component)!!.getPackageName())
            } catch (e2: Throwable) {
                return null
            }
        }
    }

    private fun buildDock() {
        // tamaños según la barra: normal (como siempre), compacta (menos alta) o lateral (botones al costado)
        // 2.19: cantidad de botones (4 a 10) y tamaño de los íconos (Tinoyevski #18, MIGSGx #12). 7 y normal = lo de siempre.
        val n = dockCount
        val isz = prefs.getInt("dock_icon_size", 1)
        // 2.36 (#74, shaharyarz): «Muy grande» (3) y «Enorme» (4). Con ellos los nombres también crecen y, en la barra
        // lateral, los botones se juntan en el centro en vez de repartirse a lo alto. Pequeño/Normal/Grande, como siempre.
        val big = isz >= 3
        val ik = if (isz == 0) 0.82f else if (isz == 2) 1.2f else if (isz == 3) 1.5f else if (isz >= 4) 1.8f else 1f
        val lk = if (isz == 3) 1.2f else if (isz >= 4) 1.35f else 1f
        val lblSize = (if (sideDock) 10 else if (compactDock) 12 else 13) * lk
        val lblPad = if (sideDock) 2f else if (compactDock) 2f else 8f
        val lblH = if (dockLabels) lblSize * FONT * 1.3f + lblPad else 0f
        val railX = if (railLeft) 16f else 1016 + ex
        val step0 = (boardH - 24) / n.toFloat()
        var cs0 = (if (sideDock) (if (dockLabels) 40 else 48) else if (compactDock) 50 else 64) * ik
        if (sideDock) cs0 = Math.min(cs0, step0 - (if (dockLabels) 18 else 6))          // que quepan en la barra lateral
        if (sideDock && big) cs0 = Math.min(cs0, Math.min(RAIL - 10, step0 - lblH - 6))
        if (big && !sideDock) {   // que el círculo y el nombre quepan en su franja
            val hAvail = if (compactDock) boardH - dockTop - 8 else if (dockLabels) 110f else 132f
            cs0 = Math.min(cs0, hAvail - lblH - 4)
        }
        // barra lateral agrupada (solo con los tamaños nuevos): cada botón ocupa lo justo y el grupo queda centrado
        val step = if (sideDock && big) Math.min(step0, cs0 + lblH + 16) else step0
        val railY0 = 12 + ((boardH - 24) - step * n) / 2
        val appStyle = "apps" == prefs.getString("dock_style", "circle")
        // botones a lo ancho: con 7 se usan las posiciones de siempre; con otra cantidad se reparten parejo
        val slotW = if (n == 7 && !vertical) 138 + ex / 6 else (948 + ex) / n.toFloat()
        val itemW = Math.min(120f, slotW - 4)
        val x0 = if (n == 7 && !vertical) 38f else 38 + (slotW - itemW) / 2
        if (vertical || big) cs0 = Math.min(cs0, (if (big) itemW else slotW) - 10)     // con muchos botones, que no se monten
        val cs = cs0          // círculo
        if (sideDock) {
            val rail = View(this)
            rail.setBackground(round(DOCK, 20f))
            place(board!!, rail, railX, 12f, RAIL, boardH - 24)
        }
        for (i in 0 until n) {
            val idx = i
            val t = dockTarget(i)
            val b = LinearLayout(this)
            b.setOrientation(LinearLayout.VERTICAL)
            b.setGravity(Gravity.CENTER_HORIZONTAL)
            val appIc = if (t.startsWith("app:")) appIcon(t.substring(4)) else if (appStyle) fnAppIcon(t.substring(3)) else null
            if (appIc != null) {
                val f = FrameLayout(this)
                val g = GradientDrawable()
                g.setShape(GradientDrawable.OVAL)
                g.setColor(CIRCLE)
                f.setBackground(g)
                val iv = ImageView(this)
                iv.setImageDrawable(appIc)
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER)
                val lp = FrameLayout.LayoutParams((cs * 0.69f * s).toInt(), (cs * 0.69f * s).toInt())
                lp.gravity = Gravity.CENTER
                f.addView(iv, lp)
                b.addView(f, LinearLayout.LayoutParams((cs * s).toInt(), (cs * s).toInt()))
            } else {
                val id = if (t.startsWith("fn:")) t.substring(3) else dockDefault(i)
                b.addView(circleIcon(dockFn(id)[2], cs, cs * 0.44f, CIRCLE), LinearLayout.LayoutParams((cs * s).toInt(), (cs * s).toInt()))
            }
            if (dockLabels) {
                val l = tv(dockName(i), lblSize, SOFT, false)
                l.setGravity(Gravity.CENTER_HORIZONTAL)
                l.setSingleLine(true)
                l.setEllipsize(android.text.TextUtils.TruncateAt.END)
                l.setPadding(0, (lblPad * s).toInt(), 0, 0)
                b.addView(l, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            } else {
                b.setGravity(Gravity.CENTER)   // sin nombres: el círculo queda centrado en la franja
            }
            if (sideDock) { b.setGravity(Gravity.CENTER); place(board!!, b, railX, railY0 + step * i, RAIL, step) }
            else if (compactDock) { b.setGravity(Gravity.CENTER); place(board!!, b, x0 + slotW * i, dockTop + 4, itemW, boardH - dockTop - 8) }
            else place(board!!, b, x0 + slotW * i, dockTop + (if (dockLabels) 18 else 6), itemW, if (dockLabels) 110f else 132f)
            b.setOnClickListener { runDock(idx) }
            b.setOnLongClickListener {
                dockMenu(idx, null)
                true
            }
        }
    }

    // ───────────────────────── tema premium «Aurora» (2.24, Bloque 14, fase 2) ─────────────────────────
    // Otra distribución del inicio: barra de arriba, cabecera con la hora grande y tres tarjetas translúcidas (música,
    // vehículo y clima), el mapa a lo ancho y la barra de apps tipo píldora con íconos sin círculos. «Solo mapa» oculta
    // la cabecera y el mapa crece hasta arriba. Usa los mismos campos que el inicio de siempre (timeTv, trackTv,
    // speedTv, oil…, panelWx…), así que el reloj, la música, el GPS, los mantenimientos y el clima se actualizan con el
    // código de siempre. Sin controles de aire acondicionado: StradaOS no los maneja.

    private var premium = false
    private var mapOnly = false
    private var premHeadY = 60f
    private var premHeadH = 0f
    private var premPillH = 0f
    /** Pantallas muy anchas y bajas (1280×480, 1920×720): hora y tarjetas en una columna a la izquierda y el mapa
     *  a la derecha con todo el alto; con la cabecera arriba el mapa quedaba como una franja. */
    private var premWide = false
    private var premColW = 0f
    private var mapCardView: View? = null
    private var mapClipView: FrameLayout? = null
    private var premTopRow: View? = null
    private var premBg: Bitmap? = null
    private var premBgHolder: View? = null
    /** Hora y tarjetas de la cabecera: se animan al entrar y salir de «Solo mapa». */
    private val premHeadViews = ArrayList<View>()

    /**
     * «Solo mapa» con transición: se toma una foto del inicio actual, se arma el nuevo debajo y la foto se desvanece
     * subiendo, mientras la cabecera baja y aparece (al volver) o el mapa sube a su sitio (al agrandarlo). Todo con
     * animaciones de vista (API 16) y sin volver a medir el mapa en cada cuadro: fluido también en el Picanto.
     */
    /** Mueve la tarjeta del mapa hasta su sitio redibujando el mapa en cada cuadro (el fondo de las esquinas y la
     *  transparencia se recalculan con la posición: así no se ve corrido mientras se mueve). */
    private fun slideMap(v: View, from: Float, `in`: android.animation.TimeInterpolator, delay: Long, dur: Long, end: Runnable?) {
        v.setTranslationY(from)
        val va = android.animation.ValueAnimator.ofFloat(from, 0f)
        va.setDuration(dur)
        va.setStartDelay(delay)
        va.setInterpolator(`in`)
        if (end != null) va.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(a: android.animation.Animator) { end.run() }
        })
        val slow = slowScreen()
        if (slow) {
            // pantallas modestas (Android 4.x, como el Picanto): el mapa se dibuja una vez en una capa y solo se mueve
            // esa capa; al terminar se redibuja en su sitio (esquinas y transparencia alineadas otra vez)
            v.setLayerType(View.LAYER_TYPE_HARDWARE, null)
            va.addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) {
                    v.setLayerType(View.LAYER_TYPE_NONE, null)
                    if (liveMap != null) liveMap!!.invalidate()
                }
            })
        }
        va.addUpdateListener { a ->
            v.setTranslationY(a.getAnimatedValue() as Float)
            if (!slow && liveMap != null) liveMap!!.invalidate()
        }
        va.start()
    }

    /**
     * Arranca las animaciones después del primer cuadro del inicio nuevo (el más pesado: armar las vistas y pedir el
     * mapa). Si arrancan antes, en pantallas lentas ese cuadro se come el comienzo y parecen un salto.
     */
    private fun afterFirstFrame(r: Runnable) {
        val b: View? = board
        if (b == null) { r.run(); return }
        b.getViewTreeObserver().addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                b.getViewTreeObserver().removeOnPreDrawListener(this)
                b.post(r)
                return true
            }
        })
    }

    /**
     * Entrar a «Solo mapa» (pedido de Andrés: sin desvanecer todo): la hora y las tarjetas se van hacia arriba una tras
     * otra, en el orden contrario al de volver, y el mapa sube hasta arriba. Las tarjetas que se van son fotos de las
     * de antes (el inicio nuevo ya está armado debajo); el mapa sube dentro de su marco con el borde de abajo quieto.
     */
    private fun enterMapOnly() {
        val heads = ArrayList<View>(premHeadViews)
        val shots = ArrayList<Bitmap>()
        val boxes = ArrayList<IntArray>()
        for (v in heads) {
            try {
                if (v.getWidth() <= 0 || v.getHeight() <= 0) continue
                val b = Bitmap.createBitmap(v.getWidth(), v.getHeight(), Bitmap.Config.ARGB_8888)
                v.draw(android.graphics.Canvas(b))
                shots.add(b)
                boxes.add(intArrayOf(v.getLeft(), v.getTop(), v.getWidth(), v.getHeight()))
            } catch (ignored: Throwable) { }
        }
        val cobT = Prem.cob()
        val rise = if (cobT) (if (cobTempH > 0) (cobTempH + 8) * s else 0f) else if (premWide) 0f else (premHeadH + 12) * s
        val vert = vertical
        mapOnly = true
        prefs.edit().putBoolean("prem_map_only", true).apply()
        rebuild()
        val dec = android.view.animation.DecelerateInterpolator(1.6f)
        val acc = android.view.animation.AccelerateInterpolator(1.2f)
        val n = shots.size
        val leaving = ArrayList<ImageView>()
        val dirs = ArrayList<Int>()
        for (i in n - 1 downTo 0) {
            val b = shots[i]
            val bx = boxes[i]
            val iv = ImageView(this)
            iv.setImageBitmap(b)
            val lp = FrameLayout.LayoutParams(bx[2], bx[3])
            lp.gravity = Gravity.TOP or Gravity.LEFT
            lp.leftMargin = bx[0]
            lp.topMargin = bx[1]
            // Aurora: debajo de todo (el mapa que sube las tapa). Cobalto: encima, y se van hacia los lados dejando
            // ver el mapa que ya ocupa todo
            if (cobT) board!!.addView(iv, lp) else board!!.addView(iv, 0, lp)
            iv.setTag(b)
            dirs.add(if (i == 0 || !cobT) 0 else if (vert) 2 else 1)
            leaving.add(iv)
        }
        // estado inicial ya puesto (el primer cuadro se ve como antes); las animaciones arrancan después de él
        if (mapCardView != null && rise > 0) mapCardView!!.setTranslationY(rise)
        if (premTopRow != null && !cobT) premTopRow!!.setAlpha(0f)   // Cobalto: la hora ya estaba arriba
        val mapV = mapCardView
        val topV: View? = if (cobT) null else premTopRow
        afterFirstFrame {
            for (j in leaving.indices) {
                val iv = leaving[j]
                val b = iv.getTag() as Bitmap
                val dir = dirs[j]
                val an = iv.animate().alpha(0f)
                if (dir == 1) an.translationX(48 * s) else if (dir == 2) an.translationY(48 * s) else an.translationY(-36 * s)
                an.setStartDelay(dur(45L * j)).setDuration(dur(300L)).setInterpolator(acc)
                    .withLayer().withEndAction {
                        if (iv.getParent() is ViewGroup) (iv.getParent() as ViewGroup).removeView(iv)
                        iv.setImageDrawable(null)
                        b.recycle()
                    }
            }
            // el mapa sube por encima de las tarjetas (que quedaron debajo) dentro de su marco
            if (mapV != null && rise > 0 && mapV == mapCardView) slideMap(mapV, rise, dec, dur(40L), dur(420L), null)
            // la hora pequeña de arriba aparece cuando la grande ya se fue (sin dos horas a la vez)
            if (topV != null) topV.animate().alpha(1f).setStartDelay(dur(if (cobT) 0L else 200L)).setDuration(dur(if (cobT) 1L else 220L))
        }
    }

    private fun toggleMapOnly() {
        if (!Prem.mapOnlyOk()) return   // Cobalto y Faro no tienen «Solo mapa»
        if (!mapOnly) { enterMapOnly(); return }
        var snap: Bitmap? = null
        var olp: FrameLayout.LayoutParams? = null
        // Volver: solo se funde la barra de arriba (hora chica → saludo). Antes era una foto del inicio entero que
        // bajaba al desvanecerse, y por eso la barra de apps salía duplicada un instante. La barra no se toca.
        try {
            val sh = Math.min(if (board != null) board!!.getHeight() else 0, ((premHeadY - 4) * s).toInt())
            if (board != null && board!!.getWidth() > 0 && sh > 0) {
                val bmp = Bitmap.createBitmap(board!!.getWidth(), sh, Bitmap.Config.ARGB_8888)
                snap = bmp
                board!!.draw(android.graphics.Canvas(bmp))
                olp = FrameLayout.LayoutParams(board!!.getWidth(), sh)
                olp.gravity = Gravity.TOP or Gravity.LEFT
            }
        } catch (e: Throwable) { if (snap != null) snap.recycle(); snap = null }
        mapOnly = !mapOnly
        prefs.edit().putBoolean("prem_map_only", mapOnly).apply()
        rebuild()
        val shot: Bitmap? = if (olp != null) snap else null
        val ov = ImageView(this)
        if (shot != null) {
            ov.setImageBitmap(shot)
            ov.setScaleType(ImageView.ScaleType.MATRIX)
            board!!.addView(ov, olp)
        }
        val dec = android.view.animation.DecelerateInterpolator(1.6f)
        // estado inicial (lo que se ve en el primer cuadro del inicio nuevo)
        val heads = ArrayList<View>(premHeadViews)
        val cobT = Prem.cob()
        for (i in heads.indices) {
            val v = heads[i]
            v.setAlpha(0f)
            // Cobalto: la temperatura baja desde arriba y las tarjetas entran desde el lado (desde abajo en vertical)
            if (cobT && i > 0) { if (vertical) v.setTranslationY(40 * s) else v.setTranslationX(40 * s) }
            else v.setTranslationY(-22 * s)
        }
        // al volver baja el marco del mapa completo, con todo lo de adentro: el panel de Android Auto / CarPlay
        // se mueve junto con el mapa si está abierto y sigue escondido si está plegado
        val mv: View? = if (mapClipView != null) mapClipView else mapCardView
        val from = if (Prem.cob()) -(if (cobTempH > 0) cobTempH + 8 else 0f) * s else -premHeadH * 0.45f * s
        if (mv != null) mv.setTranslationY(from)
        afterFirstFrame {
            if (shot != null) ov.animate().alpha(0f).setDuration(dur(240L)).withEndAction {
                if (ov.getParent() is ViewGroup) (ov.getParent() as ViewGroup).removeView(ov)
                ov.setImageDrawable(null)
                shot.recycle()
            }
            // la cabecera baja desde arriba, una tarjeta tras otra, y el mapa baja a su sitio
            var k = 0
            for (v in heads) {
                v.animate().alpha(1f).translationX(0f).translationY(0f).setStartDelay(dur((60 + 45 * k).toLong())).setDuration(dur(320L)).setInterpolator(dec).withLayer()
                k++
            }
            if (mv != null && from != 0f && (mv == mapClipView || mv == mapCardView)) slideMap(mv, from, dec, 0L, dur(380L), null)
        }
    }

    /** Tema premium elegido y desbloqueado. */
    private fun premiumActive(): Boolean {
        val id = prefs.getString("premium_theme", null)
        return id != null && premiumUnlocked(id)
    }

    /** Aurora y Cobalto son gratis para todos desde la 2.24. Los temas siguientes: en StradaOS Prueba sin código
     *  y, en la versión normal, con el código atado al ID de la pantalla (Fase 3). */
    private fun premiumUnlocked(id: String): Boolean {
        return Prem.known(id) && (Prem.free(id) || debugUnlock() || Lic.has(this, id) || (Canal.PLAY && Pay.owns(this, id)))
    }

    /** StradaOS Prueba aplica los temas sin código, salvo que se quiera probar el desbloqueo como en la versión normal. */
    private fun debugUnlock(): Boolean {
        return getPackageName().endsWith(".debug") && !prefs.getBoolean("lic_test", false)
    }

    /** Tarjeta translúcida con un borde fino de luz. */
    private fun glass(r: Float): GradientDrawable {
        val d: GradientDrawable
        if (Prem.cob()) {
            d = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Cobalto.glassTop(LIGHT), Cobalto.glassBottom(LIGHT)))
            d.setCornerRadius(r * s)
        } else d = round(Prem.glass(LIGHT), r)
        d.setStroke(Math.max(1, s.toInt()), Prem.glassEdge(LIGHT))
        return d
    }

    /** Ancho del lienzo del inicio (720 en vertical; 1024 + lo que sobre en pantallas anchas). */
    private fun premW(): Float = if (vertical) 720f else 1024 + ex

    /** Medidas: cabecera arriba, el mapa a lo ancho (desde arriba con «Solo mapa») y la píldora abajo. */
    private fun premiumMetrics() {
        premPillH = if (noDock) 0f else if (vertical) 68f else 64f
        dockTop = if (noDock) boardH else boardH - 16 - premPillH
        premHeadY = 60f
        if (Prem.mirage()) { mirageMetrics(); return }
        if (Prem.cockpit()) { cockpitMetrics(); return }
        if (Prem.cards()) { cardsMetrics(); return }
        if (Prem.carb()) { carbMetrics(); return }
        if (Prem.faro()) { faroMetrics(); return }
        if (Prem.cob()) { cobaltoMetrics(); return }
        if (mapOnly) premHeadH = 0f
        else if (vertical) premHeadH = (92 + 8 + (if (shortVertical) 150 else 172)).toFloat()
        else premHeadH = 150f
        mapX = 16f
        mapW = premW() - 32
        mapY = if (mapOnly) premHeadY else premHeadY + premHeadH + 12
        premWide = !vertical && !mapOnly && ex >= 380
        if (premWide) {
            premColW = 372 + Math.min(120f, (ex - 380) / 3f)
            mapX = 16 + premColW + 12
            mapW = premW() - 32 - premColW - 12
            mapY = premHeadY
        }
        mapH = Math.max(120f, dockTop - (if (noDock) 16f else 12f) - mapY)
        cardH = mapH; rowY = mapY; insL = 0f; insR = 0f
        carX = 16f; audX = 16f; audW = 248f
    }

    private fun buildPremium() {
        carCard = null; mapGauge = null; mapGaugeBox = null; carGauge = null; chipTv = null; carDataTv = null
        faroGauge = null; faroBar = null; faroWxIc = null; faroMaintBox = null; faroPillTv = null; carbMaintBox = null; carbRpm = null
        if (Prem.mirage()) { buildMirage(); setGps(false, 0f); return }
        if (Prem.cockpit()) { buildCockpit(); setGps(false, 0f); return }
        if (Prem.cards()) { buildCards(); setGps(false, 0f); return }
        if (Prem.carb()) { buildCarbono(); setGps(false, 0f); return }
        if (Prem.faro()) { buildFaro(); setGps(false, 0f); return }
        buildPremiumTop()
        buildAaCard()
        if (mapOnly) premiumDetached()
        else if (Prem.cob()) buildCobalto()
        else buildPremiumHeader()
        if (!noDock) buildPremiumDock()
        setGps(false, 0f)
    }

    // ───────────────────────── tema premium «Cobalto» (2.24) ─────────────────────────
    // Horizontal: temperatura arriba del mapa; el mapa se difumina hasta la tarjeta del reproductor; reproductor con la
    // carátula redonda; vehículo con el velocímetro arriba, el auto en el medio y el mantenimiento abajo. Vertical: el
    // mapa arriba (se difumina hacia las tarjetas) y reproductor y vehículo lado a lado. Reusa la barra de arriba, la
    // barra de apps, «Solo mapa» y las transiciones de Aurora.

    private var cobTempH = 0f
    private var cobColW = 0f
    private var cobCardsY = 0f
    private var cobCardsH = 0f

    private fun cobaltoMetrics() {
        val W0 = premW()
        var bottom = dockTop - (if (noDock) 16f else 12f)
        premHeadH = 0f
        premWide = false
        cobTempH = if (prefs.getBoolean("weather_on", true)) 52f else 0f
        mapX = 16f
        if (mapOnly) {
            mapY = premHeadY
            mapW = W0 - 32
        } else if (vertical) {
            cobCardsH = if (shortVertical) 360f else 450f   // más altas: llegan hasta el mapa
            cobCardsY = bottom - cobCardsH
            mapY = premHeadY + (if (cobTempH > 0) cobTempH + 8 else 0f)
            mapW = W0 - 32
            bottom = cobCardsY   // el difuminado termina donde empiezan las tarjetas
        } else {
            cobColW = 256 + Math.min(60f, Math.max(0f, ex) / 6f)
            val px = W0 - 16 - 2 * cobColW   // reproductor y vehículo pegados (como la referencia)
            mapY = premHeadY + (if (cobTempH > 0) cobTempH + 8 else 0f)
            // el difuminado termina donde empieza el reproductor (un poco por debajo de su borde inclinado)
            mapW = px - 16 + cobSkew(cobColW, bottom - premHeadY) * 0.5f
        }
        mapH = Math.max(120f, bottom - mapY)
        cardH = mapH; rowY = mapY; insL = 0f; insR = 0f
        carX = 16f; audX = 16f; audW = 248f
    }

    private fun buildCobalto() {
        premHeadViews.clear()
        val W0 = premW()
        if (cobTempH > 0) buildCobTemp(24f, premHeadY, (if (vertical) W0 - 32 else mapW) - 8, cobTempH)
        if (vertical) {
            val cw = (W0 - 32) / 2
            buildCobMusic(16f, cobCardsY, cw, cobCardsH)
            buildCobCar(16 + cw, cobCardsY, cw, cobCardsH)
        } else {
            val top = premHeadY
            val hh = dockTop - (if (noDock) 16f else 12f) - top
            val vx = W0 - 16 - cobColW
            val px = vx - cobColW
            buildCobMusic(px, top, cobColW, hh)
            buildCobCar(vx, top, cobColW, hh)
        }
    }

    /** Temperatura sobre el mapa: ícono, grados en grande, estado y máxima/mínima. */
    private fun buildCobTemp(x: Float, y: Float, w: Float, hh: Float) {
        val row = LinearLayout(this)
        row.setGravity(Gravity.CENTER_VERTICAL)
        val ic = icon("cloud", 34f)
        panelWxIc = ic
        row.addView(ic, LinearLayout.LayoutParams((34 * s).toInt(), (34 * s).toInt()))
        val temp = tv("--°", 30f, TEXT, true)
        panelWxTemp = temp
        temp.setPadding((10 * s).toInt(), 0, (12 * s).toInt(), 0)
        row.addView(temp)
        val col = LinearLayout(this)
        col.setOrientation(LinearLayout.VERTICAL)
        val desc = tv("Clima", 14f, TEXT, false)
        panelWxDesc = desc
        col.addView(desc)
        val hiLo = tv("", 12f, MUTED, false)
        panelWxHiLo = hiLo
        col.addView(hiLo)
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        panelWxHours = null
        panelWx = row
        place(board!!, row, x, y, w, hh)
        premHeadViews.add(row)
        row.setOnClickListener { showWeatherDetail() }
        showPanelWeather()
    }

    /** Reproductor: carátula redonda con el avance alrededor, canción y artista centrados y los controles abajo. */
    /** Inclinación de las tarjetas de Cobalto (el borde de arriba corrido a la derecha), en unidades del lienzo. */
    private fun cobSkew(w: Float, hh: Float): Float = Math.min(w * 0.22f, hh * 0.15f)

    private fun buildCobMusic(x: Float, y: Float, w: Float, hh: Float) {
        val card = FrameLayout(this)
        val sk = if (vertical) 0f else cobSkew(w, hh)   // en vertical, rectas (mismas luces y línea)
        card.setBackground(Cobalto.SkewCard(LIGHT, 24 * s, sk * s, s))
        place(board!!, card, x, y, w, hh)
        premHeadViews.add(card)
        val m = 16f
        placeWrap(card, tv("Música", 12f, MUTED, true), m + 6, 16f)
        val src = tv("", 11f, RED, true)
        sourceTv = src
        src.setGravity(Gravity.RIGHT)
        place(card, src, w * 0.38f, 14f, w * 0.62f - m, 16f)
        // elementos grandes: carátula, títulos y botones
        val d = if (vertical) Math.min(w * 0.56f, hh * 0.40f) else Math.min(w * 0.72f, hh * 0.44f)
        val ps = if (vertical) 56f else 60f
        var bs = ps - 8
        val tH = if (vertical) 24f else 28f
        val aH = if (vertical) 20f else 22f
        val block = d + 14 + tH + 2 + aH + 4 + 16
        val avail = hh - 38 - 16
        val total = block + 16 + ps
        val y0 = 38 + Math.max(0f, (avail - total) / 2)
        val art = PlayerArt(this, s, asset("ic/music_note.png"))
        playerArt = art
        // todo centrado en la parte visible de la tarjeta a esa altura (el borde izquierdo está inclinado)
        place(card, art, cobMid(w, hh, sk, y0 + d / 2) - d / 2, y0, d, d)
        val ty = y0 + d + 14
        val tx = sk * (ty + 30) / hh + m
        val tw = w - m - tx
        val track = tv("Nada sonando", if (vertical) 18f else 20f, TEXT, true)
        trackTv = track
        track.setGravity(Gravity.CENTER_HORIZONTAL)
        place(card, track, tx, ty, tw, tH)
        val artist = tv("Radio, Bluetooth o USB", if (vertical) 14f else 15f, MUTED, false)
        artistTv = artist
        artist.setGravity(Gravity.CENTER_HORIZONTAL)
        place(card, artist, tx, ty + tH + 2, tw, aH)
        val pos = tv("", 11f, MUTED, false)
        timePosTv = pos
        pos.setGravity(Gravity.CENTER_HORIZONTAL)
        place(card, pos, tx, ty + tH + 2 + aH + 4, tw, 16f)
        val ry = y0 + block + 16
        val cx = cobMid(w, hh, sk, ry + ps / 2)
        val aw = w - sk * (ry + ps) / hh - 16   // ancho visible a la altura de los botones
        if (ps + 2 * bs + 16 > aw) { bs = Math.max(36f, (aw - ps - 16) / 2) }
        val sp = Math.max(4f, Math.min(20f, (aw - ps - 2 * bs) / 4))
        val prev = circleIcon("skip_previous", bs, bs * 0.56f, 0)
        val next = circleIcon("skip_next", bs, bs * 0.56f, 0)
        prev.setBackground(round(Prem.soft(LIGHT), bs / 2))
        next.setBackground(round(Prem.soft(LIGHT), bs / 2))
        val play = circleIcon("play_arrow", ps, ps * 0.5f, RED)
        place(card, prev, cx - ps / 2 - sp - bs, ry + (ps - bs) / 2, bs, bs)
        place(card, play, cx - ps / 2, ry, ps, ps)
        place(card, next, cx + ps / 2 + sp, ry + (ps - bs) / 2, bs, bs)
        playIc = (play as FrameLayout).getChildAt(0) as ImageView
        val goPrev = mediaClick(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        val goNext = mediaClick(KeyEvent.KEYCODE_MEDIA_NEXT)
        prev.setOnClickListener(goPrev)
        play.setOnClickListener(mediaClick(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        next.setOnClickListener(goNext)
        card.setOnTouchListener(object : View.OnTouchListener {
            var x0t = 0f
            var y0t = 0f
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { x0t = e.getX(); y0t = e.getY(); return false }
                if (e.getActionMasked() != MotionEvent.ACTION_UP) return false
                val dx = e.getX() - x0t
                val dy = e.getY() - y0t
                if (Math.abs(dx) < 50 * s || Math.abs(dx) < 2 * Math.abs(dy)) return false
                val c = MotionEvent.obtain(e)
                c.setAction(MotionEvent.ACTION_CANCEL)
                v.onTouchEvent(c)
                c.recycle()
                (if (dx < 0) goNext else goPrev).onClick(v)
                return true
            }
        })
        card.setOnLongClickListener {
            showPlayerDiag()
            true
        }
        card.setOnClickListener { openMusicApp() }
        renderTrack()
    }

    /** Vehículo: velocímetro arriba (digital, analógico o mixto), el auto en el medio y el mantenimiento abajo. */
    private fun buildCobCar(x: Float, y: Float, w: Float, hh: Float) {
        val card = FrameLayout(this)
        val sk = if (vertical) 0f else cobSkew(w, hh)
        card.setBackground(Cobalto.SkewCard(LIGHT, 24 * s, sk * s, s))
        place(board!!, card, x, y, w, hh)
        premHeadViews.add(card)
        val m = 14f
        // nombre del vehículo y su etiqueta en el color de acento (la de Tu vehículo, como en el inicio de siempre)
        val nameRow = LinearLayout(this)
        nameRow.setGravity(Gravity.CENTER_VERTICAL)
        val car = tv(carName(), 12f, MUTED, true)
        carTv = car
        car.setMaxWidth(((w - 2 * m - 80) * 0.6f * s).toInt())
        nameRow.addView(car)
        val tag = prefs.getString("car_tag", "")!!.trim()
        val chip = tv(tag, 10f, Color.WHITE, true)
        chip.setPadding((7 * s).toInt(), (2 * s).toInt(), (7 * s).toInt(), (2 * s).toInt())
        chip.setBackground(round(RED, 7f))
        val clp = LinearLayout.LayoutParams(-2, -2)
        clp.leftMargin = (8 * s).toInt()
        nameRow.addView(chip, clp)
        if (tag.length == 0) chip.setVisibility(View.GONE)
        chipTv = chip
        place(card, nameRow, m + 8, 13f, w - 2 * m - 80, 22f)
        val g = LinearLayout(this)
        g.setGravity(Gravity.RIGHT or Gravity.CENTER_VERTICAL)
        val dot = View(this)
        gpsDot = dot
        dot.setBackground(round(MUTED, 4f))
        g.addView(dot, LinearLayout.LayoutParams((7 * s).toInt(), (7 * s).toInt()))
        val gtv = tv("GPS", 10f, MUTED, false)
        gpsTv = gtv
        gtv.setPadding((5 * s).toInt(), 0, 0, 0)
        g.addView(gtv)
        place(card, g, w - m - 100, 16f, 100f, 16f)
        val stripH = 38f
        val stripY = hh - stripH - 14
        val top = 36f
        val gh = if (carSpeed) Math.min(hh * 0.42f, w * 0.78f) else 0f
        // velocímetro
        val speedo = if (carSpeed) prefs.getInt("speedo", 0) else 0
        val sv = LinearLayout(this)
        sv.setBaselineAligned(true)
        sv.setGravity(Gravity.CENTER)
        val spd = tv("0", if (vertical) 52f else 60f, TEXT, true)
        speedTv = spd
        val unit = tv(if (useMph()) "mph" else "km/h", 14f, MUTED, false)
        unit.setPadding((6 * s).toInt(), 0, 0, 0)
        sv.addView(spd)
        sv.addView(unit)
        carGauge = null
        if (carSpeed && speedo > 0) {
            val cg = Gauge(this, s)
            carGauge = cg
            cg.setColors(RED, TEXT, SOFT)
            cg.setUnit(useMph())
            cg.setNumber(speedo == 2)
            cg.setCompact(gh < 170)
            val gx = sk * (top + gh / 2) / hh   // centrado en la parte visible (borde inclinado)
            place(card, cg, 10 + gx, top, w - 20 - gx, gh)
        } else if (carSpeed) {
            val gx = sk * (top + gh / 2) / hh
            place(card, sv, 10 + gx, top, w - 20 - gx, gh)
        }
        // la foto de Tu vehículo (como el inicio de siempre). Recortada (fondo transparente): completa y centrada, con
        // sombra suave. Con fondo: recuadro redondeado. Sin foto: tocar para ponerla.
        val cy = top + gh + (if (carSpeed) 4 else 0)
        val ch = (if (oilHome) stripY - 8 else hh - 12) - cy
        val px0 = sk * (cy + ch) / hh + m
        val pw = w - m - px0
        val oilTap = oilHome
        val cardTap = View.OnClickListener {
            if (oilTap) badgeMenu() else showSettings(C_VEHICLE)
        }
        val photoLong = View.OnLongClickListener {
            photoMenu()
            true
        }
        val photo = CarPhoto.load(this)
        if (photo != null) {
            var cut = false
            try { cut = CarPhoto.hasTransparency(photo) } catch (ignored: Throwable) { }
            val pv: View
            // en el mismo recuadro que «Toca para poner la foto»: completa, centrada y sin cortarse
            if (cut) {
                pv = Cobalto.CarFit(this, photo)
                place(card, pv, px0, cy + 4, pw, ch - 8)
            } else {
                val c = ImageView(this)
                c.setImageBitmap(CarPhoto.cardCrop(photo, (pw * s).toInt(), ((ch - 8) * s).toInt(), 16 * s))
                c.setScaleType(ImageView.ScaleType.FIT_CENTER)
                place(card, c, px0, cy + 4, pw, ch - 8)
                pv = c
            }
            pv.setOnClickListener(cardTap)
            pv.setOnLongClickListener(photoLong)
        } else if (emptyPhotoSlot) {
            val slot = View(this)
            place(card, slot, px0, cy + 4, pw, ch - 8)
            slot.postDelayed({
                val l = IntArray(2)
                slot.getLocationOnScreen(l)
                android.util.Log.w("StradaPromo", "hueco " + l[0] + "," + l[1] + "," + slot.getWidth() + "," + slot.getHeight())
            }, 2500)
        } else {
            val ph = LinearLayout(this)
            ph.setOrientation(LinearLayout.VERTICAL)
            ph.setGravity(Gravity.CENTER)
            ph.setBackground(round(Prem.soft(LIGHT), 16f))
            val isz = Math.min(56f, ch * 0.45f)
            val ic = icon("directions_car", isz)
            ic.setAlpha(0.4f)
            ph.addView(ic, LinearLayout.LayoutParams((isz * s).toInt(), (isz * s).toInt()))
            val t = tv("Toca para poner la foto de tu vehículo", 12f, MUTED, false)
            t.setSingleLine(false)
            t.setMaxLines(2)
            t.setGravity(Gravity.CENTER)
            t.setPadding((10 * s).toInt(), (4 * s).toInt(), (10 * s).toInt(), 0)
            ph.addView(t, LinearLayout.LayoutParams(-1, -2))
            if (ch < 90) t.setVisibility(View.GONE)
            place(card, ph, px0, cy + 4, pw, ch - 8)
            ph.setOnClickListener { pickPhoto() }
        }
        val ox = sk * (stripY + stripH) / hh + m   // la barrita del mantenimiento sigue el borde inclinado
        if (oilHome) premOilStrip(card, ox, stripY, w - ox - m, stripH)
        else { oilValTv = null; oilBar = null; oilBarBg = null; oilLblTv = null; oilIc = null }
        card.setOnClickListener {
            if (oilHome) badgeMenu() else showSettings(C_VEHICLE)
        }
    }

    // ───────────────────────── tema premium «Faro» (2.25, Bloque 16) ─────────────────────────
    // Horizontal: columna izquierda con el velocímetro arriba y el carro visto desde arriba (sin tarjeta, sobre el
    // fondo); la barra de estado arriba a la derecha; el mapa en trazo en el centro; clima y mantenimientos a la
    // derecha; el reproductor horizontal debajo del mapa y los mantenimientos; la barra de apps compacta abajo.
    // Vertical: el mapa arriba; debajo, la columna (velocímetro + carro) junto al clima y los mantenimientos; el
    // reproductor y la barra. Sin «Solo mapa» (tema fijo, como Cobalto).

    private var faroColX = 0f
    private var faroColY = 0f
    private var faroColW = 0f
    private var faroColH = 0f
    private var faroRX = 0f
    private var faroRW = 0f
    private var faroWxY = 0f
    private var faroWxH = 0f
    private var faroMtY = 0f
    private var faroMtH = 0f
    private var faroPlX = 0f
    private var faroPlY = 0f
    private var faroPlW = 0f
    private var faroPlH = 0f
    private var faroTopX = 0f
    private var faroGauge: FaroGauge? = null
    private var faroBar: Faro.Timeline? = null
    private var faroWxIc: Faro.Icon? = null
    private var faroCityTv: TextView? = null
    private var faroTempTv: TextView? = null
    private var faroHiLoTv: TextView? = null
    private var faroDescTv: TextView? = null
    private var faroRainTv: TextView? = null
    private var faroHumTv: TextView? = null
    private var faroPillTv: TextView? = null
    private var faroHours: LinearLayout? = null
    private var faroRainBox: LinearLayout? = null
    private var faroHumBox: LinearLayout? = null
    private var faroMaintBox: FrameLayout? = null
    private var faroMaintW = 0f
    private var faroMaintH = 0f
    private var faroHoursW = 0f
    private var faroPillIc: Faro.Icon? = null

    private fun faroMetrics() {
        val W0 = premW()
        premHeadH = 0f
        premWide = false
        premPillH = if (noDock) 0f else if (vertical) 60f else 56f
        dockTop = if (noDock) boardH else boardH - 10 - premPillH
        var bottom = dockTop - (if (noDock) 12f else 10f)
        val top = 8f
        val topH = 34f
        faroPlH = if (showPlayer) (if (vertical) 80f else 74f) else 0f
        faroPlY = bottom - faroPlH
        val above = faroPlY - (if (showPlayer) 10 else 0)   // donde terminan el mapa y las tarjetas
        val wx = prefs.getBoolean("weather_on", true)
        if (vertical) {
            val rh = if (shortVertical) 300f else Math.max(300f, Math.min(470f, boardH * 0.36f))
            val ry = above - rh
            faroTopX = 12f
            mapX = 12f; mapY = top + topH + 4; mapW = W0 - 24
            mapH = Math.max(120f, ry - 10 - mapY)
            faroColX = 12f; faroColY = ry; faroColW = 290f; faroColH = rh
            faroRX = faroColX + faroColW + 12; faroRW = W0 - 12 - faroRX
            faroWxY = ry; faroWxH = if (wx) Math.round(rh * 0.54f).toFloat() else 0f
            faroPlX = 12f; faroPlW = W0 - 24
        } else {
            // la columna llega hasta el borde de abajo: la barra de apps va solo debajo del reproductor
            faroColX = 12f; faroColY = top; faroColW = 292 + Math.min(64f, ex / 6f); faroColH = boardH - top
            val rx0 = faroColX + faroColW + 12
            faroRW = 324 + Math.min(48f, ex / 8f)
            faroRX = W0 - 12 - faroRW
            faroTopX = rx0
            mapX = rx0; mapY = top + topH + 4; mapW = faroRX - 12 - rx0
            mapH = Math.max(120f, above - mapY)
            faroWxY = mapY; faroWxH = if (wx) Math.round(mapH * 0.54f).toFloat() else 0f
            faroPlX = rx0; faroPlW = W0 - 12 - rx0
        }
        faroMtY = if (wx) faroWxY + faroWxH + 10 else faroWxY
        faroMtH = (if (vertical) faroColY + faroColH else mapY + mapH) - faroMtY
        cardH = mapH; rowY = mapY; insL = 0f; insR = 0f
        carX = 16f; audX = 16f; audW = 248f
    }

    private fun buildFaro() {
        premHeadViews.clear()
        faroGauge = null; faroBar = null; faroWxIc = null; faroMaintBox = null; faroPillTv = null; faroPillIc = null
        buildFaroTop()
        // en claro, el área del mapa con la misma sombra que las tarjetas (el mapa la tapa por dentro)
        if (LIGHT) {
            val sh = View(this)
            sh.setBackground(Faro.Card(true, 20 * s, 8 * s, s))
            place(board!!, sh, mapX - 8, mapY - 8, mapW + 16, mapH + 16)
        }
        buildAaCard()
        buildFaroColumn()
        if (faroWxH > 0) buildFaroWeather(faroRX, faroWxY, faroRW, faroWxH)
        else { faroWxIc = null; panelWx = null }
        buildFaroMaint(faroRX, faroMtY, faroRW, faroMtH)
        if (showPlayer) buildFaroPlayer(faroPlX, faroPlY, faroPlW, faroPlH)
        else { trackTv = null; artistTv = null; sourceTv = null; timePosTv = null; playerArt = null; playIc = null }
        if (!noDock) buildFaroDock()
        updateOilBadge()
    }

    /** Tarjeta translúcida de Faro. Devuelve el marco interior (w×hh) donde van las vistas. */
    private fun faroCard(x: Float, y: Float, w: Float, hh: Float): FrameLayout {
        val m = 8f
        val outer = FrameLayout(this)
        outer.setBackground(Faro.Card(LIGHT, 18 * s, m * s, s))
        place(board!!, outer, x - m, y - m, w + 2 * m, hh + 2 * m)
        val inner = FrameLayout(this)
        place(outer, inner, m, m, w, hh)
        return inner
    }

    /** Botón con un ícono de trazo centrado (área de toque más grande que el ícono). */
    private fun faroIconBtn(type: Int, box: Float, ic: Float, bg: Int): FrameLayout {
        val f = FrameLayout(this)
        if (bg != 0) {
            val d = round(bg, box * 0.3f)
            if (LIGHT) d.setStroke(Math.max(1, s.toInt()), 0x14000000)
            f.setBackground(d)
        }
        val i = Faro.Icon(this, type, TEXT)
        val lp = FrameLayout.LayoutParams((ic * s).toInt(), (ic * s).toInt())
        lp.gravity = Gravity.CENTER
        f.addView(i, lp)
        f.setTag(i)
        return f
    }

    /** Barra de estado: hora y fecha a la izquierda; Wi-Fi, Bluetooth (y Apps sin barra) y Ajustes a la derecha. */
    private fun buildFaroTop() {
        val W0 = premW()
        val x = faroTopX
        val w = W0 - 12 - x
        val row = LinearLayout(this)
        row.setGravity(Gravity.CENTER_VERTICAL)
        greetTv = tv("", 13f, MUTED, false)   // no se muestra (el reloj lo actualiza)
        timeTv = tv("", 17f, TEXT, true)
        val dt = tv("", 13f, MUTED, false)
        dateTv = dt
        dt.setPadding((10 * s).toInt(), 0, 0, 0)
        row.addView(timeTv)
        row.addView(dt)
        place(board!!, row, x + 4, 8f, w * 0.6f, 34f)
        premTopRow = row
        topSpeedTv = null; topOilTv = null; topIconName = null; weatherBox = null
        topNavPill = null; topNavIc = null; topNavDistTv = null

        val right = LinearLayout(this)
        right.setGravity(Gravity.RIGHT or Gravity.CENTER_VERTICAL)
        wifiIc = null
        btIc = null
        addCarData(right)
        if (prefs.getBoolean("status_icons", true)) {
            val st = LinearLayout(this)
            st.setGravity(Gravity.CENTER_VERTICAL)
            wifiIc = statusIcon(st, "wifi", Runnable { toggleWifi() },
                Runnable { openSettingsPage(Settings.ACTION_WIFI_SETTINGS, Runnable { openSystemSettings() }) })
            btIc = statusIcon(st, "bluetooth", Runnable { toggleBt() },
                Runnable {
                    if (clwBt) openSlot(1)
                    else openSettingsPage(Settings.ACTION_BLUETOOTH_SETTINGS, Runnable { openSlot(1) })
                })
            right.addView(st)
        }
        if (noDock) {
            val apps = faroIconBtn(Faro.I_APPS, 32f, 16f, Faro.tile(LIGHT))
            val alp = LinearLayout.LayoutParams((32 * s).toInt(), (32 * s).toInt())
            alp.leftMargin = (8 * s).toInt()
            right.addView(apps, alp)
            apps.setOnClickListener { openDrawer() }
        }
        val gear = circleIcon("settings", 32f, 18f, 0)
        val gd = round(Faro.tile(LIGHT), 16f)
        if (LIGHT) gd.setStroke(Math.max(1, s.toInt()), 0x14000000)
        gear.setBackground(gd)
        val glp = LinearLayout.LayoutParams((32 * s).toInt(), (32 * s).toInt())
        glp.leftMargin = (8 * s).toInt()
        right.addView(gear, glp)
        gear.setOnClickListener { openSettings() }
        place(board!!, right, x + w * 0.4f, 9f, w * 0.6f, 32f)
    }

    /** Columna izquierda: velocímetro arriba, nombre del vehículo con el GPS y el carro visto desde arriba. */
    private fun buildFaroColumn() {
        val x = faroColX
        val y = faroColY
        val w = faroColW
        val hh = faroColH
        val D = if (carSpeed) Math.min(w - 36, if (vertical) hh * 0.36f else (boardH - 16) * 0.33f) else 0f
        val gx = x + (w - D) / 2
        val gy = y + 6
        val labelH = 20f
        val carMax = Math.min(hh * 0.70f, 380f)
        val labelY = if (carSpeed) gy + D + 2 else y + Math.max(4f, (hh - carMax - labelH - 4) * 0.40f)
        // el carro (y su sombra) llega hasta abajo: en horizontal, hasta el borde de la pantalla
        val carY = labelY + labelH + 2
        val carH = Math.max(60f, if (carSpeed) y + hh - carY else Math.min(carMax, y + hh - carY))
        val col = Faro.car(prefs.getString("faro_car", "silver")!!)
        val car = Faro.Car(this, col, LIGHT)
        place(board!!, car, x, carY, w, carH)
        car.setOnClickListener { showSettings(C_VEHICLE) }
        car.setOnLongClickListener {
            chooseFaroCar()
            true
        }
        // faros: encendidos en oscuro; al pasar de claro a oscuro se encienden y de oscuro a claro se apagan
        val cr = Faro.carRect(w * s, carH * s)
        val lampY = carY + (cr.top + cr.height() * Faro.LAMP_Y) / s
        val lxL = (cr.left + cr.width() * Faro.LAMP_X) / s
        val lxR = (cr.left + cr.width() * (1 - Faro.LAMP_X)) / s
        val bTop = if (carSpeed) y else Math.max(y, lampY - 160)
        val bH = lampY + 16 - bTop
        val prev: Boolean? = faroLastLight
        faroLastLight = LIGHT
        val fadeOut = LIGHT && prev != null && prev == false
        if ((!LIGHT || fadeOut) && bH > 40) {
            val poolY = if (carSpeed) gy + D * 0.80f - bTop else (lampY - bTop) * 0.25f
            val beams = Faro.Beams(this, s, floatArrayOf(lxL * s, (lampY - bTop) * s, lxR * s, (lampY - bTop) * s),
                (if (carSpeed) gy + D * 0.5f - bTop else 0f) * s, w / 2 * s, poolY * s, w * 0.42f * s)
            place(board!!, beams, x, bTop, w, bH)
            if (fadeOut) {
                beams.setAlpha(1f)
                afterFirstFrame {
                    beams.animate().alpha(0f).setStartDelay(dur(150L)).setDuration(dur(700L)).withLayer().withEndAction {
                        if (beams.getParent() is ViewGroup) (beams.getParent() as ViewGroup).removeView(beams)
                    }
                }
            } else if (prev == null || prev == true) {
                beams.setAlpha(0f)
                afterFirstFrame {
                    beams.animate().alpha(1f).setStartDelay(dur(150L)).setDuration(dur(900L))
                        .setInterpolator(android.view.animation.AccelerateDecelerateInterpolator()).withLayer()
                }
            }
        }
        // velocímetro (mixto por defecto en Faro si nunca se eligió uno)
        speedTv = tv("0", 12f, TEXT, true)   // no se muestra: el número va en el velocímetro
        carGauge = null; mapGauge = null
        if (carSpeed) {
            val fg = FaroGauge(this, s)
            faroGauge = fg
            fg.setTheme(LIGHT, TEXT, MUTED)
            fg.setUnit(useMph())
            fg.setMode(if (prefs.contains("speedo")) prefs.getInt("speedo", 2) else 2)
            place(board!!, fg, gx, gy, D, D)
        }
        // nombre del vehículo y el GPS (donde la referencia dice «Comfort»)
        val lab = LinearLayout(this)
        lab.setGravity(Gravity.CENTER)
        val ctv = tv(carName(), 13f, MUTED, true)
        carTv = ctv
        ctv.setMaxWidth(((w - 90) * s).toInt())
        lab.addView(ctv)
        val dot = View(this)
        gpsDot = dot
        dot.setBackground(round(MUTED, 4f))
        val dlp = LinearLayout.LayoutParams((7 * s).toInt(), (7 * s).toInt())
        dlp.leftMargin = (10 * s).toInt()
        lab.addView(dot, dlp)
        val gtv = tv("GPS", 11f, MUTED, false)
        gpsTv = gtv
        gtv.setPadding((5 * s).toInt(), 0, 0, 0)
        lab.addView(gtv)
        place(board!!, lab, x, labelY, w, labelH)
        chipTv = null
        oilValTv = null; oilBar = null; oilBarBg = null; oilLblTv = null; oilIc = null
    }

    /**
     * Pantalla sencilla (la típica de los radios: 1024×600, 1280×720…): lado corto ≤ 720 px y densidad ≤ 240. En
     * esas pantallas el mapa de Faro va más fuerte por defecto; en celulares y tabletas de alta resolución, suave.
     */
    private fun simpleScreen(): Boolean {
        val dm = getResources().getDisplayMetrics()
        return Math.min(dm.widthPixels, dm.heightPixels) <= 720 && dm.densityDpi <= 240
    }

    /** Elegir el color del carro (presión larga sobre el carro o Ajustes → Personalización). */
    private fun chooseFaroCar() {
        val cols = Faro.CAR_COLORS
        val names = Array<CharSequence>(cols.size) { I18n.t(Faro.CAR_NAMES[it]) }
        val sel = Math.max(0, cols.indexOf(Faro.car(prefs.getString("faro_car", "silver")!!)))
        TB(this, dlg()).raw()
            .setTitle(I18n.t("Color del carro"))
            .setSingleChoiceItems(names, sel) { d, which ->
                d.dismiss()
                prefs.edit().putString("faro_car", cols[which]).apply()
                rebuild()
                if (settingsView != null) showSettings(settingsCat)
            }
            .show()
    }

    /** Clima: ciudad, temperatura grande, máxima/mínima, estado, lluvia y humedad, y las próximas horas abajo. */
    private fun buildFaroWeather(x: Float, y: Float, w: Float, hh: Float) {
        faroHrIc = 22f; faroHrGap = 8f
        val card = faroCard(x, y, w, hh)
        val m = 16f
        val city = tv("Clima", 13f, MUTED, true)
        faroCityTv = city
        place(card, city, m, 14f, w * 0.56f - m, 18f)
        val temp = tv("--°", 46f, TEXT, false)
        faroTempTv = temp
        temp.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL))
        place(card, temp, m - 2, 34f, w * 0.52f, 54f)
        val hiLo = tv("", 12f, MUTED, false)
        faroHiLoTv = hiLo
        place(card, hiLo, m, 92f, w * 0.5f, 16f)
        val isz = 40f
        val wic = Faro.Icon(this, Faro.I_CLOUD, TEXT)
        faroWxIc = wic
        wic.setStroke(1.35f)
        place(card, wic, w - m - isz, 12f, isz, isz)
        val desc = tv("", 14f, TEXT, false)
        faroDescTv = desc
        desc.setGravity(Gravity.RIGHT)
        place(card, desc, w * 0.36f, 58f, w * 0.64f - m, 19f)
        val meta = LinearLayout(this)
        meta.setGravity(Gravity.RIGHT or Gravity.CENTER_VERTICAL)
        val rainBox = LinearLayout(this)
        faroRainBox = rainBox
        rainBox.setGravity(Gravity.CENTER_VERTICAL)
        val ui = Faro.Icon(this, Faro.I_UMBRELLA, MUTED)
        rainBox.addView(ui, LinearLayout.LayoutParams((13 * s).toInt(), (13 * s).toInt()))
        val rainTv = tv("", 12f, MUTED, false)
        faroRainTv = rainTv
        rainTv.setPadding((4 * s).toInt(), 0, 0, 0)
        rainBox.addView(rainTv)
        meta.addView(rainBox)
        val humBox = LinearLayout(this)
        faroHumBox = humBox
        humBox.setGravity(Gravity.CENTER_VERTICAL)
        val di = Faro.Icon(this, Faro.I_DROP, MUTED)
        humBox.addView(di, LinearLayout.LayoutParams((13 * s).toInt(), (13 * s).toInt()))
        val humTv = tv("", 12f, MUTED, false)
        faroHumTv = humTv
        humTv.setPadding((4 * s).toInt(), 0, 0, 0)
        humBox.addView(humTv)
        val hlp = LinearLayout.LayoutParams(-2, -2)
        hlp.leftMargin = (12 * s).toInt()
        meta.addView(humBox, hlp)
        place(card, meta, w * 0.3f, 82f, w * 0.7f - m, 18f)
        // próximas horas
        val hy = Math.max(116f, hh * 0.52f)
        val hours = LinearLayout(this)
        faroHours = hours
        hours.setOrientation(LinearLayout.HORIZONTAL)
        faroHoursW = w - 2 * m + 8
        place(card, hours, m - 4, hy, faroHoursW, Math.max(40f, hh - hy - 10))
        card.setOnClickListener { showWeatherDetail() }
        renderFaroWx()
    }

    private fun renderFaroWx() {
        if (faroWxIc == null) return
        val n = weatherNow
        faroHours!!.removeAllViews()
        if (n == null) {
            faroCityTv!!.setText(I18n.t("Clima"))
            faroTempTv!!.setText("--°")
            faroHiLoTv!!.setText(I18n.t(if (wLat.isNaN()) "Esperando la ubicación…" else "Cargando…"))
            faroDescTv!!.setText("")
            faroRainBox!!.setVisibility(View.GONE)
            faroHumBox!!.setVisibility(View.GONE)
            faroWxIc!!.set(Faro.I_CLOUD)
            return
        }
        val city = n.city
        faroCityTv!!.setText(if (!city.isNullOrEmpty()) city else I18n.t("Clima"))
        faroTempTv!!.setText(deg(n.temp))
        val d = n.today()
        faroHiLoTv!!.setText(if (d != null) deg(d.hi) + " / " + deg(d.lo) else "")
        faroDescTv!!.setText(I18n.t(Weather.describe(n.code)))
        faroWxIc!!.set(Faro.weatherIcon(n.code, n.day))
        val rain = if (!n.hours.isEmpty() && n.hours[0].rain >= 0) n.hours[0].rain else if (d != null) d.rain else -1
        faroRainBox!!.setVisibility(if (rain >= 0) View.VISIBLE else View.GONE)
        if (rain >= 0) faroRainTv!!.setText(I18n.integer(rain.toLong()) + "%")
        faroHumBox!!.setVisibility(if (n.humidity >= 0) View.VISIBLE else View.GONE)
        if (n.humidity >= 0) faroHumTv!!.setText(I18n.integer(n.humidity.toLong()) + "%")
        val cols = Math.max(3, Math.min(6, (faroHoursW / 48).toInt()))
        var i = 0
        while (i < n.hours.size && i < cols) {
            val hr = n.hours[i]
            val c = LinearLayout(this)
            c.setOrientation(LinearLayout.VERTICAL)
            c.setGravity(Gravity.CENTER)
            val ht = tv(hourLabel(hr.hour), 11f, MUTED, false)
            ht.setGravity(Gravity.CENTER)
            c.addView(ht, LinearLayout.LayoutParams(-1, -2))
            val ic = Faro.Icon(this, Faro.weatherIcon(hr.code, hr.day), TEXT)
            val ilp = LinearLayout.LayoutParams((faroHrIc * s).toInt(), (faroHrIc * s).toInt())
            ilp.topMargin = (faroHrGap * s).toInt()
            ilp.bottomMargin = (faroHrGap * s).toInt()
            c.addView(ic, ilp)
            val tt = tv(deg(hr.temp), 13f, TEXT, true)
            tt.setGravity(Gravity.CENTER)
            c.addView(tt, LinearLayout.LayoutParams(-1, -2))
            faroHours!!.addView(c, LinearLayout.LayoutParams(0, -1, 1f))
            i++
        }
    }

    /** Próximos mantenimientos (los de Ajustes → Mantenimientos), del más urgente al más lejano. */
    private fun buildFaroMaint(x: Float, y: Float, w: Float, hh: Float) {
        val card = faroCard(x, y, w, hh)
        place(card, tv("Mantenimientos", 13f, TEXT, true), 16f, 12f, w - 32, 18f)
        val box = FrameLayout(this)
        faroMaintBox = box
        faroMaintW = w - 24
        faroMaintH = Math.max(32f, hh - 38 - 6)
        place(card, box, 12f, 38f, faroMaintW, faroMaintH)
        card.setOnClickListener { showSettings(C_MAINT) }
        renderFaroMaint()
    }

    private fun renderFaroMaint() {
        if (mgMaintTv != null) { renderMirageMaint(); return }
        if (ckMaintBox != null) { renderCockpitMaint(); return }
        if (cdMaintBox != null) { renderCardsMaint(); return }
        if (carbMaintBox != null) { renderCarbMaint(); return }
        if (faroMaintBox == null) return
        faroMaintBox!!.removeAllViews()
        val l = maint()
        val items = ArrayList<DoubleArray>()   // {lo que falta, índice} (índice -1 = aceite)
        if (oilOn()) items.add(doubleArrayOf(((oilNextKm() - odoKm()) / Math.max(1f, prefs.getFloat("oil_interval_km", 5000f))).toDouble(), -1.0))
        for (i in 0 until l.size) items.add(doubleArrayOf(taskFrac(l[i]), i.toDouble()))
        java.util.Collections.sort(items, Comparator { a, b -> java.lang.Double.compare(a[0], b[0]) })
        if (items.isEmpty()) {
            val e = LinearLayout(this)
            e.setOrientation(LinearLayout.VERTICAL)
            e.setGravity(Gravity.CENTER)
            val t1 = tv("Sin mantenimientos programados", 13f, MUTED, false)
            t1.setGravity(Gravity.CENTER)
            e.addView(t1, LinearLayout.LayoutParams(-1, -2))
            val t2 = tv("Toca para agregar uno", 12f, RED, true)
            t2.setGravity(Gravity.CENTER)
            t2.setPadding(0, (6 * s).toInt(), 0, 0)
            e.addView(t2, LinearLayout.LayoutParams(-1, -2))
            place(faroMaintBox!!, e, 0f, 0f, faroMaintW, faroMaintH)
            return
        }
        val fit = Math.max(1, (faroMaintH / 31).toInt())
        val rowH = faroMaintH / fit
        val lw = Math.min(124f, faroMaintW * 0.36f)
        for (k in 0 until items.size) {
            if (k >= fit) break
            val f = items[k][0]
            val idx = items[k][1].toInt()
            val name: String
            val left: String
            val ic: String
            if (idx < 0) {
                val lk = oilNextKm() - odoKm()
                name = I18n.t("Cambio de aceite")
                left = if (Math.round(toUnit(lk)) <= 0) I18n.t("¡Ya toca!") else fmtDist(lk)
                ic = "water_drop"
            } else {
                val o = l[idx]
                name = taskName(o)
                left = if (f <= 0) I18n.t("¡Ya toca!") else taskLeftText(o)
                ic = taskIcon(o)
            }
            val uc = Faro.urgency(f, LIGHT)
            val row = FrameLayout(this)
            val bar = View(this)
            bar.setBackground(round(uc, 2f))
            place(row, bar, 4f, rowH * 0.16f, 4f, rowH * 0.68f)
            val iv = icon(ic, 16f)
            iv.setAlpha(0.85f)
            place(row, iv, 16f, (rowH - 16) / 2, 16f, 16f)
            val nt = tv(name, 14f, TEXT, false)
            nt.setTypeface(Typeface.DEFAULT)
            place(row, nt, 40f, (rowH - 18) / 2, faroMaintW - 40 - lw - 8, 18f)
            val lt = tv(left, 13f, if (f < 0.15) uc else MUTED, f < 0.15)
            lt.setGravity(Gravity.RIGHT)
            place(row, lt, faroMaintW - lw - 4, (rowH - 17) / 2, lw, 17f)
            place(faroMaintBox!!, row, 0f, k * rowH, faroMaintW, rowH)
            row.setOnClickListener {
                if (idx < 0) oilMenu() else taskMenu(idx)
            }
        }
    }

    /** Reproductor horizontal: anterior, reproducir y siguiente; carátula; canción y artista; la línea de tiempo. */
    private fun buildFaroPlayer(x: Float, y: Float, w: Float, hh: Float) {
        val card = faroCard(x, y, w, hh)
        val cy = hh / 2
        val x0 = 14f
        val prev = faroIconBtn(Faro.I_PREV, 44f, 22f, 0)
        val next = faroIconBtn(Faro.I_NEXT, 44f, 22f, 0)
        val play = FrameLayout(this)
        val pi = ImageView(this)
        playIc = pi
        pi.setImageBitmap(asset("ic/play_arrow.png"))
        pi.setColorFilter(TEXT)
        val plp = FrameLayout.LayoutParams((34 * s).toInt(), (34 * s).toInt())
        plp.gravity = Gravity.CENTER
        play.addView(pi, plp)
        place(card, prev, x0, cy - 22, 44f, 44f)
        place(card, play, x0 + 48, cy - 24, 48f, 48f)
        place(card, next, x0 + 100, cy - 22, 44f, 44f)
        val ax = x0 + 100 + 44 + 16
        val asz = hh - 20
        val art = PlayerArt(this, s, asset("ic/music_note.png"))
        playerArt = art
        art.setTile(if (LIGHT) 0x14000000 else 0x1FFFFFFF)
        place(card, art, ax, (hh - asz) / 2, asz, asz)
        val tlW = Math.max(150f, Math.min(460f, w * 0.36f))
        val tlX = w - 18 - tlW
        val tx = ax + asz + 14
        val tw = Math.max(60f, tlX - 20 - tx)
        val track = tv("Nada sonando", 16f, TEXT, true)
        trackTv = track
        place(card, track, tx, cy - 20, tw, 20f)
        val artist = tv("Radio, Bluetooth o USB", 13f, MUTED, false)
        artistTv = artist
        place(card, artist, tx, cy + 3, tw, 17f)
        val src = tv("", 10f, MUTED, true)
        sourceTv = src
        place(card, src, tlX, cy - 18, tlW * 0.5f, 14f)
        val pos = tv("", 12f, MUTED, false)
        timePosTv = pos
        pos.setGravity(Gravity.RIGHT)
        place(card, pos, tlX + tlW * 0.4f, cy - 19, tlW * 0.6f, 16f)
        faroBar = Faro.Timeline(this, s, Faro.track(LIGHT), TEXT)
        place(card, faroBar!!, tlX - 5, cy + 3, tlW + 10, 18f)
        val goPrev = mediaClick(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        val goNext = mediaClick(KeyEvent.KEYCODE_MEDIA_NEXT)
        prev.setOnClickListener(goPrev)
        play.setOnClickListener(mediaClick(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        next.setOnClickListener(goNext)
        card.setOnTouchListener(object : View.OnTouchListener {
            var x0t = 0f
            var y0t = 0f
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { x0t = e.getX(); y0t = e.getY(); return false }
                if (e.getActionMasked() != MotionEvent.ACTION_UP) return false
                val dx = e.getX() - x0t
                val dy = e.getY() - y0t
                if (Math.abs(dx) < 50 * s || Math.abs(dx) < 2 * Math.abs(dy)) return false
                val c = MotionEvent.obtain(e)
                c.setAction(MotionEvent.ACTION_CANCEL)
                v.onTouchEvent(c)
                c.recycle()
                (if (dx < 0) goNext else goPrev).onClick(v)
                return true
            }
        })
        card.setOnLongClickListener {
            showPlayerDiag()
            true
        }
        card.setOnClickListener { openMusicApp() }
        renderTrack()
    }

    /** Barra de apps compacta y centrada: cada función en un recuadro redondeado; las apps con su propio ícono. */
    private fun buildFaroDock() {
        val n = dockCount
        val isz = prefs.getInt("dock_icon_size", 1)
        val ik = if (isz == 0) 0.86f else if (isz >= 2) 1.12f else 1f   // 2.36: Muy grande y Enorme = Grande aquí
        val pillH = premPillH
        // centrada en el reproductor y sin pasarse de sus bordes: crece desde el centro hacia los lados
        val areaX = faroPlX
        val areaW = faroPlW
        val itemW = Math.min(if (vertical) 66f else 62f, (areaW - 16) / n)
        val pillW = itemW * n + 16
        val px = areaX + (areaW - pillW) / 2
        val py = dockTop
        val bg = View(this)
        bg.setBackground(Faro.Card(LIGHT, Math.min(20f, pillH * 0.36f) * s, 8 * s, s))
        place(board!!, bg, px - 8, py - 8, pillW + 16, pillH + 16)
        val tsz = Math.min(Math.min(itemW - 14, pillH - 12) * ik, pillH - 6)
        val appStyle = "apps" == prefs.getString("dock_style", "circle")
        for (i in 0 until n) {
            val idx = i
            val t = dockTarget(i)
            val appIc = if (t.startsWith("app:")) appIcon(t.substring(4)) else if (appStyle) fnAppIcon(t.substring(3)) else null
            val b = FrameLayout(this)
            val inner: View
            if (appIc != null) {
                val iv = ImageView(this)
                iv.setImageDrawable(appIc)
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER)
                inner = iv
            } else {
                val id = if (t.startsWith("fn:")) t.substring(3) else dockDefault(i)
                val tile = FrameLayout(this)
                val d = round(Faro.tile(LIGHT), tsz * 0.26f)
                if (LIGHT) d.setStroke(Math.max(1, s.toInt()), 0x14000000)
                tile.setBackground(d)
                val g: View
                val gs: Float
                if ("apps" == id) {
                    g = Faro.Icon(this, Faro.I_APPS, Faro.pillIcon(LIGHT))
                    gs = tsz * 0.52f
                } else {
                    val iv = icon(dockFn(id)[2], tsz * 0.5f)
                    iv.setColorFilter(Faro.pillIcon(LIGHT))
                    g = iv
                    gs = tsz * 0.5f
                }
                val glp = FrameLayout.LayoutParams((gs * s).toInt(), (gs * s).toInt())
                glp.gravity = Gravity.CENTER
                tile.addView(g, glp)
                inner = tile
            }
            val lp = FrameLayout.LayoutParams((tsz * s).toInt(), (tsz * s).toInt())
            lp.gravity = Gravity.CENTER
            b.addView(inner, lp)
            place(board!!, b, px + 8 + itemW * i, py, itemW, pillH)
            b.setOnClickListener { runDock(idx) }
            b.setOnLongClickListener {
                dockMenu(idx, null)
                true
            }
        }
    }

    /**
     * Arriba del mapa: buscador discreto a la izquierda (con la navegación integrada abre «Ir a…»; si no, la app de
     * navegación) y, a la derecha, centrar (zoom automático) y acercar/alejar. Sin GPS el buscador muestra el estado.
     */
    private fun buildFaroMapTop(card: FrameLayout) {
        val box = FrameLayout(this)
        place(card, box, 0f, 0f, mapW, mapH)
        val pill = LinearLayout(this)
        pill.setGravity(Gravity.CENTER_VERTICAL)
        val pd = round(if (LIGHT) 0xF2FFFFFF.toInt() else 0xEB1C1E23.toInt(), 12f)
        if (LIGHT) pd.setStroke(Math.max(1, s.toInt()), 0x14000000)
        pill.setBackground(pd)
        pill.setPadding((12 * s).toInt(), 0, (12 * s).toInt(), 0)
        val pic = Faro.Icon(this, Faro.I_SEARCH, TEXT)
        faroPillIc = pic
        pill.addView(pic, LinearLayout.LayoutParams((18 * s).toInt(), (18 * s).toInt()))
        val ptv = tv("", 14f, TEXT, false)
        faroPillTv = ptv
        ptv.setPadding((10 * s).toInt(), 0, 0, 0)
        pill.addView(ptv, LinearLayout.LayoutParams(0, -2, 1f))
        val pw = Math.min(250f, Math.max(140f, mapW - 12 - 12 - 40 - 12))
        place(box, pill, 12f, 12f, pw, 40f)
        pill.setOnClickListener {
            if (liveMap == null || !liveMap!!.hasFix()) { fixGps(); return@setOnClickListener }
            if ("internal" == prefs.getString("nav_app", null)) openNavSearch() else openNavApp()
        }
        pill.setOnLongClickListener {
            pickFor("nav_app", "Navegación")
            true
        }
        // centrar + acercar / alejar
        val loc = faroIconBtn(Faro.I_LOCATE, 40f, 19f, if (LIGHT) 0xF2FFFFFF.toInt() else 0xEB1C1E23.toInt())
        place(box, loc, mapW - 12 - 40, 12f, 40f, 40f)
        loc.setOnClickListener { if (liveMap != null) liveMap!!.autoZoom() }
        val zc = LinearLayout(this)
        zc.setOrientation(LinearLayout.VERTICAL)
        val zd = round(if (LIGHT) 0xF2FFFFFF.toInt() else 0xEB1C1E23.toInt(), 12f)
        if (LIGHT) zd.setStroke(Math.max(1, s.toInt()), 0x14000000)
        zc.setBackground(zd)
        val zin = faroIconBtn(Faro.I_PLUS, 40f, 18f, 0)
        val zout = faroIconBtn(Faro.I_MINUS, 40f, 18f, 0)
        zc.addView(zin, LinearLayout.LayoutParams((40 * s).toInt(), (42 * s).toInt()))
        zc.addView(zout, LinearLayout.LayoutParams((40 * s).toInt(), (42 * s).toInt()))
        place(box, zc, mapW - 12 - 40, 60f, 40f, 84f)
        zin.setOnClickListener { if (liveMap != null) liveMap!!.zoomBy(1) }
        zout.setOnClickListener { if (liveMap != null) liveMap!!.zoomBy(-1) }
        if (mapH < 200) zc.setVisibility(View.GONE)
        mapTagTv = tv("", 13f, TEXT, true)   // no se muestra: el estado del GPS va en el buscador
        navSearchBtn = null
        mapTagBox = box
    }

    /** Faro: botón de Android Auto / CarPlay en un recuadro neutro con borde fino; el acento solo en el ícono. */
    private fun faroProj(b: View, accentIcon: Boolean) {
        if (LIGHT && b.getBackground() is GradientDrawable) (b.getBackground() as GradientDrawable).setStroke(Math.max(1, s.toInt()), 0x14000000)
        if (b is LinearLayout && b.getChildAt(0) is ImageView) {
            val ic = b.getChildAt(0) as ImageView
            if (accentIcon) ic.setColorFilter(RED) else ic.setColorFilter(TEXT)
        }
    }

    /** El texto del buscador: el estado del GPS mientras no hay ubicación; luego «Ir a…» o «Navegar». */
    private fun updateFaroPill() {
        if (faroPillTv == null) return
        val fix = liveMap != null && liveMap!!.hasFix()
        if (!fix) {
            faroPillTv!!.setText(if (mapTagTv != null) mapTagTv!!.getText() else "")
            faroPillTv!!.setTextColor(MUTED)
            faroPillIc!!.set(Faro.I_LOCATE)
        } else {
            faroPillTv!!.setText(I18n.t(if ("internal" == prefs.getString("nav_app", null)) "Ir a…" else "Navegar"))
            faroPillTv!!.setTextColor(if (Prem.cards() || Prem.cockpit()) MUTED else TEXT)   // Premium Cards: la ciudad arriba, esto debajo
            faroPillIc!!.set(Faro.I_SEARCH)
        }
    }

    // ───────────────────────── tema premium «Premium Cards» (2.39, Bloque 25) ─────────────────────────
    // Horizontal: barra de arriba (Android Auto y CarPlay a la izquierda, el logo al centro; velocidad, Wi-Fi,
    // Bluetooth, temperatura y Ajustes a la derecha; sin hora: la hora va en su tarjeta). Tres columnas: el
    // reproductor alto a la izquierda, el mapa en el centro y a la derecha la hora en grande, el clima con los próximos
    // días y el próximo mantenimiento con tres accesos a apps. La barra de apps va abajo (como la referencia) o en una
    // franja a la izquierda o a la derecha; a los costados, las tarjetas llegan hasta abajo.
    // El reproductor se esconde deslizándolo hacia la izquierda (o con su flechita): el mapa ya está debajo y su borde
    // izquierdo se corre cuadro a cuadro hasta ocupar el espacio (LiveMapView.setLeftInset), sin rearmar la pantalla.
    // Vertical: el mapa con el reproductor arriba; debajo, la hora y el clima en una fila y el mantenimiento con los
    // accesos; la barra abajo o a un costado.

    private var cdDock = "bottom"
    private var cdTopH = 0f
    private var cdRailX = 0f
    private var cdRailW = 0f
    private var cdBodyX = 0f
    private var cdBodyY = 0f
    private var cdBodyW = 0f
    private var cdBodyH = 0f
    private var cdDockX = 0f
    private var cdDockY = 0f
    private var cdDockW = 0f
    private var cdDockH = 0f
    private var cdPlX = 0f
    private var cdPlW = 0f
    private var cdClkX = 0f
    private var cdClkY = 0f
    private var cdClkW = 0f
    private var cdClkH = 0f
    private var cdWxX = 0f
    private var cdWxY = 0f
    private var cdWxW = 0f
    private var cdWxH = 0f
    private var cdMtX = 0f
    private var cdMtY = 0f
    private var cdMtW = 0f
    private var cdMtH = 0f
    /** Hasta dónde tapa el reproductor el mapa (abierto), y cuánto lo tapa ahora (cambia mientras se anima). */
    private var cdInsetOpen = 0f
    private var cdInsetNow = 0f
    private var cdPlayerOpen = false
    private var cardsClock = false
    /** 2.42 (#91): reproductor a la derecha (la columna de la hora, el clima y el mantenimiento pasa a la izquierda). */
    private var cdRight = false
    private var cdPlayerOuter: FrameLayout? = null
    private var cdMaintBox: FrameLayout? = null
    private var cdPlayerTab: View? = null
    private var cdMapShadow: Cards.MapShadow? = null
    /** Lo que va sobre el mapa y se corre con su borde izquierdo (entero o a la mitad, si va centrado). */
    private val cdMapShift = ArrayList<View>()
    private val cdMapShiftHalf = ArrayList<View>()
    private var cdAnim: android.animation.ValueAnimator? = null
    private var cdPosTv: TextView? = null
    private var cdDurTv: TextView? = null
    private var cdVolTv: TextView? = null
    private var cdCityTv: TextView? = null
    private var cdTopWxTv: TextView? = null
    private var cdWxDay: TextView? = null
    private var cdWxTemp: TextView? = null
    private var cdWxDesc: TextView? = null
    private var cdTopWxIc: Faro.Icon? = null
    private var cdWxIc: Faro.Icon? = null
    private var cdWxDays: LinearLayout? = null
    private var cdTopWx: LinearLayout? = null
    private var cdWxDaysW = 0f
    private var cdWxDaysH = 0f
    private var cdMaintW = 0f
    private var cdMaintH = 0f

    private fun cardsMetrics() {
        val W0 = premW()
        val H = boardH
        val m = 12f
        val gap = 12f
        premHeadH = 0f
        premWide = false
        var d = if (noDock) "none" else prefs.getString("cards_dock", "bottom")!!
        if ("left" != d && "right" != d && "none" != d) d = "bottom"
        cdDock = d
        val side = "left" == d || "right" == d
        cdRailW = if (side) (if (vertical) 80f else 84f) else 0f
        cdRailX = if ("right" == d) W0 - cdRailW else 0f
        val x0 = if ("left" == d) cdRailW + m else m
        val x1 = if ("right" == d) W0 - cdRailW - m else W0 - m
        cdTopH = 38f
        cbTopH = cdTopH   // las píldoras de Android Auto y CarPlay (carbProj) toman de aquí su radio
        val top = 8 + cdTopH + 8
        val bottomDock = "bottom" == d
        premPillH = if (bottomDock) (if (vertical) 76f else 66f) else 0f
        cdDockH = premPillH; cdDockX = x0; cdDockW = x1 - x0; cdDockY = H - 6 - cdDockH
        dockTop = if (bottomDock) cdDockY else H
        val bottom = if (bottomDock) cdDockY - 8 else H - m
        cdBodyX = x0; cdBodyY = top; cdBodyW = x1 - x0; cdBodyH = bottom - top
        val wx = prefs.getBoolean("weather_on", true)
        if (vertical) {
            val rowH = if (shortVertical) 150f else 184f
            val mtH = if (shortVertical) 116f else 132f
            cdMtX = x0; cdMtW = cdBodyW; cdMtH = mtH; cdMtY = bottom - mtH
            val rowY = cdMtY - gap - rowH
            mapX = x0; mapY = top; mapW = cdBodyW; mapH = Math.max(160f, rowY - gap - top)
            cdPlW = if (showPlayer) Math.min(340f, Math.max(250f, mapW * 0.44f)) else 0f
            val cw = if (wx) (cdBodyW - gap) * 0.46f else cdBodyW
            cdClkX = x0; cdClkY = rowY; cdClkW = cw; cdClkH = rowH
            cdWxX = x0 + cw + gap; cdWxY = rowY; cdWxW = if (wx) cdBodyW - cw - gap else 0f; cdWxH = rowH
        } else {
            // con el reproductor a la derecha (#91) las columnas van en espejo: hora/clima/mantenimiento, mapa, reproductor
            val pr = showPlayer && "right" == prefs.getString("cards_player", "left")
            val rw = 296 + Math.min(64f, Math.max(0f, ex) / 5f)
            val rx = if (pr) x0 else x1 - rw
            mapX = if (pr) x0 + rw + gap else x0; mapY = top; mapW = x1 - x0 - rw - gap; mapH = cdBodyH
            cdPlW = if (showPlayer) 296 + Math.min(64f, Math.max(0f, ex) / 5f) else 0f
            if (cdPlW > 0 && mapW - cdPlW - gap < 240) cdPlW = Math.max(236f, mapW - gap - 240)
            val avail = cdBodyH - (if (wx) 2 else 1) * gap
            if (wx) {
                cdClkH = Math.round(avail * 0.30f).toFloat()
                cdWxH = Math.round(avail * 0.37f).toFloat()
                cdMtH = avail - cdClkH - cdWxH
            } else {
                cdClkH = Math.round(avail * 0.48f).toFloat()
                cdWxH = 0f
                cdMtH = avail - cdClkH
            }
            cdClkX = rx; cdWxX = rx; cdMtX = rx
            cdClkW = rw; cdMtW = rw
            cdWxW = if (wx) rw else 0f
            cdClkY = top
            cdWxY = top + cdClkH + gap
            cdMtY = if (wx) cdWxY + cdWxH + gap else cdClkY + cdClkH + gap
        }
        cdRight = cdPlW > 0 && "right" == prefs.getString("cards_player", "left")
        cdPlX = if (cdRight) mapX + mapW - cdPlW else x0
        cdInsetOpen = if (cdPlW > 0) cdPlW + gap else 0f
        cardH = mapH; rowY = mapY; insL = 0f; insR = 0f
        carX = 16f; audX = 16f; audW = 248f
    }

    private fun buildCards() {
        premHeadViews.clear()
        faroGauge = null; faroBar = null; faroWxIc = null; faroMaintBox = null; faroPillTv = null; faroPillIc = null
        carbMaintBox = null; carbSetOpen = null
        cdMapShift.clear(); cdMapShiftHalf.clear()
        cdPlayerOuter = null; cdPlayerTab = null; cdMapShadow = null; cdMaintBox = null
        cdPosTv = null; cdDurTv = null; cdVolTv = null; cdCityTv = null; cdTopWxTv = null; cdTopWxIc = null; cdTopWx = null
        cdWxIc = null; cdWxDays = null
        if (cdAnim != null) { cdAnim!!.cancel(); cdAnim = null }
        // la velocidad va arriba (si está activada); estos no se ven, pero showSpeed los actualiza
        speedTv = tv("0", 12f, TEXT, true)
        gpsDot = View(this)
        gpsTv = tv("GPS", 11f, MUTED, false)
        carTv = tv(carName(), 13f, MUTED, true)
        chipTv = null
        oilValTv = null; oilBar = null; oilBarBg = null; oilLblTv = null; oilIc = null
        buildCardsTop()
        if (cdRailW > 0) buildCardsRail()
        // en claro, la tarjeta del mapa con sombra; su borde izquierdo sigue al reproductor
        if (LIGHT) {
            val sh = Cards.MapShadow(this, true, 20 * s, 8 * s, s)
            cdMapShadow = sh
            place(board!!, sh, mapX - 8, mapY - 8, mapW + 16, mapH + 16)
        }
        buildAaCard()
        if (!cdRight && navHud != null) cdMapShift.add(navHud!!)
        if (!cdRight && camBadgeTv != null) cdMapShift.add(camBadgeTv!!)
        if (navLaneBox != null) cdMapShiftHalf.add(navLaneBox!!)
        cdPlayerOpen = cdPlW > 0 && prefs.getBoolean("cards_player_open", true)
            && !(centerPager != null && centerPager!!.page() == 1)
        if (cdPlW > 0) buildCardsPlayer(cdPlX, mapY, cdPlW, mapH)
        else { trackTv = null; artistTv = null; sourceTv = null; timePosTv = null; playerArt = null; playIc = null }
        applyCardsInset(if (cdPlayerOpen) cdInsetOpen else 0f, true)
        buildCardsClock(cdClkX, cdClkY, cdClkW, cdClkH)
        if (cdWxW > 0) buildCardsWeather(cdWxX, cdWxY, cdWxW, cdWxH)
        else panelWx = null
        buildCardsMaint(cdMtX, cdMtY, cdMtW, cdMtH)
        if ("bottom" == cdDock) buildCardsDockRow()
        updateOilBadge()
        renderCardsWx()
    }

    /** Barra de arriba: Android Auto y CarPlay; el logo al centro; velocidad, Wi-Fi, Bluetooth, temperatura y Ajustes. */
    private fun buildCardsTop() {
        val W0 = premW()
        val x = if ("left" == cdDock) cdRailW + 12 else 12f
        val xr = if ("right" == cdDock) W0 - cdRailW - 12 else W0 - 12
        val w = xr - x
        val y = 8f
        topSpeedTv = null; topOilTv = null; topIconName = null; weatherBox = null
        topNavPill = null; topNavIc = null; topNavDistTv = null
        greetTv = tv("", 13f, MUTED, false)   // no se muestran: la hora y la fecha van en su tarjeta
        // el logo al centro (como la marca de la referencia); en vertical no cabe junto a los botones
        if (!vertical) {
            val logo = LinearLayout(this)
            logo.setGravity(Gravity.CENTER)
            val li = ImageView(this)
            li.setImageBitmap(asset("logo.png"))
            li.setScaleType(ImageView.ScaleType.FIT_CENTER)
            logo.addView(li, LinearLayout.LayoutParams((22 * s).toInt(), (22 * s).toInt()))
            val lt = tv("", 15f, TEXT, true)
            lt.setText("StradaOS")
            lt.setPadding((8 * s).toInt(), 0, 0, 0)
            logo.addView(lt)
            place(board!!, logo, x + w / 2 - 80, y, 160f, cdTopH)
        }
        val proj = LinearLayout(this)
        proj.setGravity(Gravity.LEFT or Gravity.CENTER_VERTICAL)
        val cm = prefs.getString("conn_buttons", "both")
        aaBtnTv = null; aaSubTv = null; cpSubTv = null
        if ("both" == cm || "aa" == cm) {
            val aa = carbProj("navigation", "Android Auto", true)
            aaBtnTv = aa.getTag() as TextView
            aaSubTv = aaBtnTv
            proj.addView(aa, LinearLayout.LayoutParams(-2, (cdTopH * s).toInt()))
            aa.setOnClickListener { openAndroidAuto() }
            aa.setOnLongClickListener {
                chooseConnection(null)
                true
            }
        }
        if ("both" == cm || "cp" == cm) {
            val cp = carbProj("phone_iphone", "CarPlay", false)
            cpSubTv = cp.getTag() as TextView
            val lp = LinearLayout.LayoutParams(-2, (cdTopH * s).toInt())
            lp.leftMargin = (8 * s).toInt()
            proj.addView(cp, lp)
            cp.setOnClickListener { openCarPlay() }
            cp.setOnLongClickListener {
                pickFor("carplay", "CarPlay")
                true
            }
        }
        place(board!!, proj, x, y, if (vertical) w * 0.5f else w / 2 - 88, cdTopH)

        val right = LinearLayout(this)
        right.setGravity(Gravity.RIGHT or Gravity.CENTER_VERTICAL)
        addCarData(right)
        if (carSpeed) {
            val ts = tv("", 15f, TEXT, true)
            topSpeedTv = ts
            ts.setPadding(0, 0, (10 * s).toInt(), 0)
            right.addView(ts)
        }
        wifiIc = null
        btIc = null
        if (prefs.getBoolean("status_icons", true)) {
            wifiIc = statusIcon(right, "wifi", Runnable { toggleWifi() },
                Runnable { openSettingsPage(Settings.ACTION_WIFI_SETTINGS, Runnable { openSystemSettings() }) })
            btIc = statusIcon(right, "bluetooth", Runnable { toggleBt() },
                Runnable {
                    if (clwBt) openSlot(1)
                    else openSettingsPage(Settings.ACTION_BLUETOOTH_SETTINGS, Runnable { openSlot(1) })
                })
        }
        if (prefs.getBoolean("weather_on", true)) {
            val tw = LinearLayout(this)
            cdTopWx = tw
            tw.setGravity(Gravity.CENTER_VERTICAL)
            tw.setPadding((6 * s).toInt(), 0, (4 * s).toInt(), 0)
            val ic = Faro.Icon(this, Faro.I_CLOUD, TEXT)
            cdTopWxIc = ic
            tw.addView(ic, LinearLayout.LayoutParams((20 * s).toInt(), (20 * s).toInt()))
            val tvw = tv("--°", 15f, TEXT, true)
            cdTopWxTv = tvw
            tvw.setPadding((6 * s).toInt(), 0, 0, 0)
            tw.addView(tvw)
            right.addView(tw, LinearLayout.LayoutParams(-2, (32 * s).toInt()))
            tw.setOnClickListener { showWeatherDetail() }
        }
        if (noDock) {
            val apps = faroIconBtn(Faro.I_APPS, 34f, 16f, Faro.tile(LIGHT))
            val alp = LinearLayout.LayoutParams((34 * s).toInt(), (34 * s).toInt())
            alp.leftMargin = (10 * s).toInt()
            right.addView(apps, alp)
            apps.setOnClickListener { openDrawer() }
        }
        val gear = circleIcon("settings", 34f, 18f, 0)
        val gd = round(Faro.tile(LIGHT), 17f)
        gd.setStroke(Math.max(1, s.toInt()), if (LIGHT) 0x14000000 else 0x14FFFFFF)
        gear.setBackground(gd)
        val glp = LinearLayout.LayoutParams((34 * s).toInt(), (34 * s).toInt())
        glp.leftMargin = (10 * s).toInt()
        right.addView(gear, glp)
        gear.setOnClickListener { openSettings() }
        premTopRow = right
        val rx = if (vertical) x + w * 0.5f else x + w / 2 + 88
        place(board!!, right, rx, y, xr - rx, cdTopH)
    }

    /** Un botón de la barra de apps: el ícono (el de la app o el de la función) y, si se quiere, su nombre debajo. */
    private fun cardsDockItem(i: Int, isz: Float, label: Boolean): View {
        val t = dockTarget(i)
        val appStyle = "apps" == prefs.getString("dock_style", "circle")
        val appIc = if (t.startsWith("app:")) appIcon(t.substring(4)) else if (appStyle) fnAppIcon(t.substring(3)) else null
        val b = LinearLayout(this)
        b.setOrientation(LinearLayout.VERTICAL)
        b.setGravity(Gravity.CENTER)
        val ic: View
        var sz = isz
        if (appIc != null) {
            val iv = ImageView(this)
            iv.setImageDrawable(appIc)
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER)
            ic = iv
            sz = isz * 1.18f
        } else {
            val id = if (t.startsWith("fn:")) t.substring(3) else dockDefault(i)
            if ("apps" == id) ic = Faro.Icon(this, Faro.I_APPS, Faro.pillIcon(LIGHT))
            else {
                val iv = icon(dockFn(id)[2], isz)
                iv.setColorFilter(Faro.pillIcon(LIGHT))
                ic = iv
            }
        }
        b.addView(ic, LinearLayout.LayoutParams((sz * s).toInt(), (sz * s).toInt()))
        if (label) {
            val tl = tv(dockName(i), 10.5f, MUTED, false)
            tl.setGravity(Gravity.CENTER)
            tl.setPadding((2 * s).toInt(), (5 * s).toInt(), (2 * s).toInt(), 0)
            b.addView(tl, LinearLayout.LayoutParams(-1, -2))
        }
        b.setOnClickListener { runDock(i) }
        b.setOnLongClickListener {
            dockMenu(i, null)
            true
        }
        return b
    }

    private fun cardsIconK(): Float {
        val isz = prefs.getInt("dock_icon_size", 1)
        return if (isz <= 0) 0.86f else if (isz == 2) 1.15f else if (isz == 3) 1.3f else if (isz >= 4) 1.42f else 1f
    }

    /** Barra de apps abajo, sin tarjeta: los íconos repartidos a lo ancho con su nombre debajo. */
    private fun buildCardsDockRow() {
        val n = dockCount
        val label = dockLabels && cdDockH >= 60
        val isz = Math.min((if (label) 28 else 34) * cardsIconK(), cdDockH - (if (label) 26 else 12))
        val row = LinearLayout(this)
        row.setGravity(Gravity.CENTER_VERTICAL)
        for (i in 0 until n) row.addView(cardsDockItem(i, isz, label), LinearLayout.LayoutParams(0, -1, 1f))
        place(board!!, row, cdDockX, cdDockY, cdDockW, cdDockH)
    }

    /** Barra de apps en una franja a un costado, de arriba abajo (si no caben, se desliza). */
    private fun buildCardsRail() {
        val n = dockCount
        val strip = View(this)
        strip.setBackgroundColor(Cards.rail(LIGHT))
        place(board!!, strip, cdRailX, 0f, cdRailW, boardH)
        val edge = View(this)
        edge.setBackgroundColor(Cards.railEdge(LIGHT))
        place(board!!, edge, if ("left" == cdDock) cdRailX + cdRailW - 1 else cdRailX, 0f, 1f, boardH)
        val avail = boardH - 24
        val item = Math.max(54f, Math.min(84f, avail / Math.max(1, n)))
        val label = dockLabels && item >= 62
        val isz = Math.min((if (label) 28 else 32) * cardsIconK(), item - (if (label) 30 else 16))
        val list = LinearLayout(this)
        list.setOrientation(LinearLayout.VERTICAL)
        list.setGravity(Gravity.CENTER)
        for (i in 0 until n) list.addView(cardsDockItem(i, isz, label), LinearLayout.LayoutParams(-1, (item * s).toInt()))
        val sv = android.widget.ScrollView(this)
        sv.setVerticalScrollBarEnabled(false)
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER)
        sv.setFillViewport(true)
        sv.addView(list, FrameLayout.LayoutParams(-1, -2))
        if (n * item <= avail) list.setMinimumHeight((avail * s).toInt())
        place(board!!, sv, cdRailX, 12f, cdRailW, avail)
    }

    /** Arriba a la izquierda del mapa: la ciudad y, debajo, el estado del GPS o «Ir a…». Centrar y zoom a la derecha. */
    private fun buildCardsMapTop(card: FrameLayout) {
        val box = FrameLayout(this)
        place(card, box, 0f, 0f, mapW, mapH)
        val blk = LinearLayout(this)
        blk.setGravity(Gravity.CENTER_VERTICAL)
        val pd = round(if (LIGHT) 0xF2FFFFFF.toInt() else 0xEB1C1D21.toInt(), 14f)
        if (LIGHT) pd.setStroke(Math.max(1, s.toInt()), 0x14000000)
        blk.setBackground(pd)
        blk.setPadding((12 * s).toInt(), 0, (12 * s).toInt(), 0)
        val pic = Faro.Icon(this, Faro.I_SEARCH, TEXT)
        faroPillIc = pic
        blk.addView(pic, LinearLayout.LayoutParams((18 * s).toInt(), (18 * s).toInt()))
        val col = LinearLayout(this)
        col.setOrientation(LinearLayout.VERTICAL)
        col.setPadding((10 * s).toInt(), 0, 0, 0)
        val city = tv("Mapa", 16f, TEXT, true)
        cdCityTv = city
        col.addView(city)
        val ptv = tv("", 12f, MUTED, false)
        faroPillTv = ptv
        ptv.setPadding(0, (3 * s).toInt(), 0, 0)
        col.addView(ptv)
        blk.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        val bw = Math.min(250f, Math.max(150f, mapW - cdInsetOpen - 12 - 12 - 40 - 12))
        place(box, blk, 12f, 12f, bw, 52f)
        if (!cdRight) cdMapShift.add(blk)
        blk.setOnClickListener {
            if (liveMap == null || !liveMap!!.hasFix()) { fixGps(); return@setOnClickListener }
            if ("internal" == prefs.getString("nav_app", null)) openNavSearch() else openNavApp()
        }
        blk.setOnLongClickListener {
            pickFor("nav_app", "Navegación")
            true
        }
        val btnBg = if (LIGHT) 0xF2FFFFFF.toInt() else 0xEB1C1D21.toInt()
        val loc = faroIconBtn(Faro.I_LOCATE, 40f, 19f, btnBg)
        place(box, loc, mapW - 12 - 40, 12f, 40f, 40f)
        loc.setOnClickListener { if (liveMap != null) liveMap!!.autoZoom() }
        val zc = LinearLayout(this)
        zc.setOrientation(LinearLayout.VERTICAL)
        val zd = round(btnBg, 12f)
        if (LIGHT) zd.setStroke(Math.max(1, s.toInt()), 0x14000000)
        zc.setBackground(zd)
        val zin = faroIconBtn(Faro.I_PLUS, 40f, 18f, 0)
        val zout = faroIconBtn(Faro.I_MINUS, 40f, 18f, 0)
        zc.addView(zin, LinearLayout.LayoutParams((40 * s).toInt(), (42 * s).toInt()))
        zc.addView(zout, LinearLayout.LayoutParams((40 * s).toInt(), (42 * s).toInt()))
        place(box, zc, mapW - 12 - 40, 60f, 40f, 84f)
        zin.setOnClickListener { if (liveMap != null) liveMap!!.zoomBy(1) }
        zout.setOnClickListener { if (liveMap != null) liveMap!!.zoomBy(-1) }
        if (mapH < 200) zc.setVisibility(View.GONE)
        if (cdRight) { cdMapShift.add(loc); cdMapShift.add(zc) }   // el reproductor tapa la derecha: se corren con él
        mapTagTv = tv("", 13f, TEXT, true)   // no se muestra: el estado del GPS va debajo de la ciudad
        navSearchBtn = null
        mapTagBox = box
    }

    /** Cuánto del mapa tapa el reproductor (en unidades del lienzo): el mapa, su sombra y lo que va encima. */
    private fun applyCardsInset(v: Float, fin: Boolean) {
        cdInsetNow = v
        if (liveMap != null) {
            liveMap!!.setLeftInset(if (cdRight) 0f else v * s)
            liveMap!!.setRightInset(if (cdRight) v * s else 0f)
        }
        if (cdMapShadow != null) cdMapShadow!!.setInset(v * s, cdRight)
        val t = if (cdRight) -v else v
        for (x in cdMapShift) x.setTranslationX(t * s)
        for (x in cdMapShiftHalf) x.setTranslationX(t * s / 2)
        if (fin && navHud != null && navHud!!.getLayoutParams() != null) {
            navHud!!.getLayoutParams().width = ((mapW - v - 24) * s).toInt()
            navHud!!.requestLayout()
        }
    }

    /** Mostrar o esconder el reproductor (open), con la animación del mapa. No guarda la preferencia. */
    private fun setCardsPlayer(open: Boolean, animate: Boolean) {
        if (cdPlayerOuter == null) return
        cdPlayerOpen = open
        val outer = cdPlayerOuter!!
        val tab = cdPlayerTab
        val hideX = cdHideX()
        val to = if (open) cdInsetOpen else 0f
        val from = cdInsetNow
        if (cdAnim != null) { cdAnim!!.cancel(); cdAnim = null }
        if (tab != null) {
            tab.animate().cancel()
            if (open) {
                tab.animate().alpha(0f).setStartDelay(0).setDuration(if (animate) dur(120L) else 0L).withEndAction { tab.setVisibility(View.GONE) }
            } else {
                tab.setVisibility(View.VISIBLE)
                tab.animate().alpha(1f).setStartDelay(if (animate) dur(160L) else 0L).setDuration(if (animate) dur(180L) else 0L)
            }
        }
        if (!animate) {
            outer.setTranslationX(if (open) 0f else hideX)
            applyCardsInset(to, true)
            return
        }
        val tx0 = outer.getTranslationX()
        val tx1 = if (open) 0f else hideX
        val a = android.animation.ValueAnimator.ofFloat(0f, 1f)
        a.setDuration(dur(280L))
        a.setInterpolator(android.view.animation.DecelerateInterpolator(1.6f))
        a.addUpdateListener { va ->
            val f = va.getAnimatedValue() as Float
            outer.setTranslationX(tx0 + (tx1 - tx0) * f)
            applyCardsInset(from + (to - from) * f, false)
        }
        a.addListener(object : android.animation.AnimatorListenerAdapter() {
            private var cancelled = false
            override fun onAnimationCancel(an: android.animation.Animator) { cancelled = true }
            override fun onAnimationEnd(an: android.animation.Animator) {
                if (cancelled) return
                outer.setTranslationX(tx1)
                applyCardsInset(to, true)
                if (cdAnim === a) cdAnim = null
            }
        })
        cdAnim = a
        a.start()
    }

    /** Hasta dónde se corre el reproductor al esconderse: hacia su borde (izquierdo, o derecho desde la 2.42). */
    private fun cdHideX(): Float = (if (cdRight) 1 else -1) * (cdPlW + 24) * s

    /** El usuario lo pide (deslizar, la flechita o la pestaña): se recuerda para la próxima vez. */
    private fun userCardsPlayer(open: Boolean) {
        prefs.edit().putBoolean("cards_player_open", open).apply()
        setCardsPlayer(open, true)
    }

    /**
     * Reproductor alto: la carátula grande, el volumen, anterior / reproducir / siguiente, la línea de tiempo con los
     * minutos, y el artista, la canción y la fuente. Se esconde deslizándolo hacia la izquierda; sigue sonando y
     * conserva la carátula (solo se corre fuera de la vista).
     */
    private fun buildCardsPlayer(x: Float, y: Float, w: Float, hh: Float) {
        val m = 8f
        val clip = FrameLayout(this)   // recorta el reproductor mientras se va hacia la izquierda
        place(board!!, clip, x - m, y - m, w + 2 * m, hh + 2 * m)
        val outer = FrameLayout(this)
        outer.setBackground(Faro.Card(LIGHT, 18 * s, m * s, s))
        place(clip, outer, 0f, 0f, w + 2 * m, hh + 2 * m)
        val card = FrameLayout(this)
        place(outer, card, m, m, w, hh)
        cdPlayerOuter = outer
        val p = 18f
        // flechita para esconderlo
        val hide = FrameLayout(this)
        val hic = icon("chevron_right", 20f)
        hic.setColorFilter(MUTED)
        if (!cdRight) hic.setRotation(180f)   // apunta hacia el borde por donde se va
        val hlp = FrameLayout.LayoutParams((20 * s).toInt(), (20 * s).toInt())
        hlp.gravity = Gravity.CENTER
        hide.addView(hic, hlp)
        hide.setBackground(round(Faro.soft(LIGHT), 14f))
        place(card, hide, if (cdRight) 10f else w - 10 - 32, 10f, 32f, 32f)
        hide.setOnClickListener { userCardsPlayer(false) }
        // medidas: lo de abajo es fijo y la carátula toma lo que queda (hasta el ancho de la tarjeta)
        val volH = 30f
        val ctlH = 56f
        val tlH = 30f
        val artH = 18 * FONT
        val titH = 26 * FONT
        val srcH = 16 * FONT
        val fixed = volH + ctlH + tlH + artH + 2 + titH + 2 + srcH
        val top0 = 44f
        val bottom0 = hh - 16
        val gaps = 4f
        var a = Math.min(w - 2 * 30, bottom0 - top0 - fixed - gaps * 8)
        a = Math.max(60f, a)
        val g = Math.max(8f, Math.min(22f, (bottom0 - top0 - fixed - a) / gaps))
        val total = a + fixed + g * gaps
        var yy = top0 + Math.max(0f, (bottom0 - top0 - total) / 2)
        val art = PlayerArt(this, s, asset("ic/music_note.png"))
        playerArt = art
        art.setTile(if (LIGHT) 0x12000000 else 0x1CFFFFFF)
        place(card, art, (w - a) / 2, yy, a, a)
        yy += a + g
        // volumen: − (parlante y %) +
        val vol = LinearLayout(this)
        vol.setGravity(Gravity.CENTER)
        val vdn = FrameLayout(this)
        val vup = FrameLayout(this)
        for (k in 0 until 2) {
            val f = if (k == 0) vdn else vup
            val ch = icon("chevron_right", 18f)
            ch.setColorFilter(MUTED)
            if (k == 0) ch.setRotation(180f)
            val lp = FrameLayout.LayoutParams((18 * s).toInt(), (18 * s).toInt())
            lp.gravity = Gravity.CENTER
            f.addView(ch, lp)
        }
        vol.addView(vdn, LinearLayout.LayoutParams((44 * s).toInt(), (volH * s).toInt()))
        val spk = Cards.Speaker(this, MUTED)
        vol.addView(spk, LinearLayout.LayoutParams((20 * s).toInt(), (20 * s).toInt()))
        val vtv = tv("", 12f, MUTED, true)
        cdVolTv = vtv
        vtv.setPadding((6 * s).toInt(), 0, 0, 0)
        vtv.setMinWidth((40 * s).toInt())
        vol.addView(vtv)
        vol.addView(vup, LinearLayout.LayoutParams((44 * s).toInt(), (volH * s).toInt()))
        place(card, vol, 10f, yy, w - 20, volH)
        vdn.setOnClickListener { cardsVolume(-1) }
        vup.setOnClickListener { cardsVolume(1) }
        updateCardsVol()
        yy += volH + g
        // anterior · reproducir/pausa · siguiente
        val prev = faroIconBtn(Faro.I_PREV, 48f, 26f, 0)
        val next = faroIconBtn(Faro.I_NEXT, 48f, 26f, 0)
        val play = FrameLayout(this)
        val pi = ImageView(this)
        playIc = pi
        pi.setImageBitmap(asset("ic/play_arrow.png"))
        pi.setColorFilter(TEXT)
        val plp = FrameLayout.LayoutParams((40 * s).toInt(), (40 * s).toInt())
        plp.gravity = Gravity.CENTER
        play.addView(pi, plp)
        val sp = Math.min(34f, (w - 2 * p - 3 * 52) / 2)
        val cx = w / 2
        place(card, prev, cx - 26 - sp - 48, yy + (ctlH - 48) / 2, 48f, 48f)
        place(card, play, cx - 28, yy, 56f, ctlH)
        place(card, next, cx + 26 + sp, yy + (ctlH - 48) / 2, 48f, 48f)
        val goPrev = mediaClick(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        val goNext = mediaClick(KeyEvent.KEYCODE_MEDIA_NEXT)
        prev.setOnClickListener(goPrev)
        play.setOnClickListener(mediaClick(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        next.setOnClickListener(goNext)
        yy += ctlH + g
        // línea de tiempo con el minuto actual y la duración
        val pos = tv("", 11f, MUTED, false)
        cdPosTv = pos
        place(card, pos, p, yy + 9, 48f, 14f)
        val durTv = tv("", 11f, MUTED, false)
        cdDurTv = durTv
        durTv.setGravity(Gravity.RIGHT)
        place(card, durTv, w - p - 48, yy + 9, 48f, 14f)
        faroBar = Faro.Timeline(this, s, Faro.track(LIGHT), RED)
        place(card, faroBar!!, p + 42, yy + 7, w - 2 * p - 84, 18f)
        timePosTv = tv("", 11f, MUTED, false)   // no se muestra: van separados a los lados de la línea
        yy += tlH + g
        val artist = tv("Radio, Bluetooth o USB", 14f, MUTED, false)
        artistTv = artist
        artist.setGravity(Gravity.CENTER_HORIZONTAL)
        place(card, artist, p, yy, w - 2 * p, artH)
        yy += artH + 2
        val track = tv("Nada sonando", 20f, TEXT, true)
        trackTv = track
        track.setGravity(Gravity.CENTER_HORIZONTAL)
        place(card, track, p, yy, w - 2 * p, titH)
        yy += titH + 2
        val src = tv("", 11f, SOFT, true)
        sourceTv = src
        src.setGravity(Gravity.CENTER_HORIZONTAL)
        src.setAlpha(0.7f)
        place(card, src, p, yy, w - 2 * p, srcH)
        // deslizar hacia la izquierda lo esconde; tocar abre la app de música; presión larga = diagnóstico
        card.setOnTouchListener(object : View.OnTouchListener {
            var x0t = 0f
            var y0t = 0f
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { x0t = e.getX(); y0t = e.getY(); return false }
                if (e.getActionMasked() != MotionEvent.ACTION_UP) return false
                var dx = e.getX() - x0t
                val dy = e.getY() - y0t
                if (cdRight) dx = -dx   // a la derecha se esconde deslizándolo hacia la derecha
                if (dx > -50 * s || Math.abs(dx) < 2 * Math.abs(dy)) return false
                val c = MotionEvent.obtain(e)
                c.setAction(MotionEvent.ACTION_CANCEL)
                v.onTouchEvent(c)
                c.recycle()
                userCardsPlayer(false)
                return true
            }
        })
        card.setOnLongClickListener {
            showPlayerDiag()
            true
        }
        card.setOnClickListener { openMusicApp() }
        // pestaña en el borde izquierdo del mapa para volver a sacarlo (tocarla o deslizarla hacia la derecha)
        val tab = FrameLayout(this)
        val td = round(if (LIGHT) 0xF2FFFFFF.toInt() else 0xEB25262A.toInt(), 12f)
        td.setStroke(Math.max(1, s.toInt()), if (LIGHT) 0x14000000 else 0x1AFFFFFF)
        tab.setBackground(td)
        val tic = icon("chevron_right", 20f)
        tic.setColorFilter(TEXT)
        if (cdRight) tic.setRotation(180f)
        val tlp = FrameLayout.LayoutParams((20 * s).toInt(), (20 * s).toInt())
        tlp.gravity = Gravity.CENTER
        tab.addView(tic, tlp)
        val note = icon("music_note", 14f)
        note.setColorFilter(RED)
        val nlp = FrameLayout.LayoutParams((14 * s).toInt(), (14 * s).toInt())
        nlp.gravity = Gravity.CENTER_HORIZONTAL or Gravity.TOP
        nlp.topMargin = (10 * s).toInt()
        tab.addView(note, nlp)
        place(board!!, tab, if (cdRight) x + w - 8 - 30 else x + 8, y + hh / 2 - 40, 30f, 80f)
        cdPlayerTab = tab
        tab.setOnTouchListener(object : View.OnTouchListener {
            var x0t = 0f
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { x0t = e.getRawX(); return true }
                if (e.getActionMasked() == MotionEvent.ACTION_UP) userCardsPlayer(true)
                return true
            }
        })
        outer.setTranslationX(if (cdPlayerOpen) 0f else cdHideX())
        tab.setAlpha(if (cdPlayerOpen) 0f else 1f)
        tab.setVisibility(if (cdPlayerOpen) View.GONE else View.VISIBLE)
        renderTrack()
    }

    private fun cardsVolume(dir: Int) {
        try {
            val am = getSystemService(AUDIO_SERVICE) as AudioManager
            am.adjustStreamVolume(AudioManager.STREAM_MUSIC, if (dir > 0) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER, 0)
        } catch (ignored: Throwable) { }
        updateCardsVol()
    }

    private fun updateCardsVol() {
        if (cdVolTv == null) return
        try {
            val am = getSystemService(AUDIO_SERVICE) as AudioManager
            val mx = Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC))
            cdVolTv!!.setText(I18n.integer(Math.round(100f * am.getStreamVolume(AudioManager.STREAM_MUSIC) / mx).toLong()) + "%")
        } catch (e: Throwable) { cdVolTv!!.setText("") }
    }

    /** La hora en grande (casi toda la tarjeta) y la fecha debajo. */
    private fun buildCardsClock(x: Float, y: Float, w: Float, hh: Float) {
        val card = faroCard(x, y, w, hh)
        val p = 20f
        val dateH = 20f
        var em = Math.min((w - 2 * p) / 2.75f, (hh - 2 * p + 4 - dateH - 6) / 1.0f)
        em = Math.max(28f, em)
        val tt = tv("", 1f, TEXT, false)
        timeTv = tt
        tt.setTextSize(TypedValue.COMPLEX_UNIT_PX, em * s)   // sin el tamaño de letra de Apariencia: ya llena la tarjeta
        tt.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL))
        tt.setEllipsize(null)
        val block = em * 1.02f + 6 + dateH
        val y0 = Math.max(10f, (hh - block) / 2)
        place(card, tt, p - em * 0.04f, y0, w - 2 * p + em * 0.08f, em * 1.1f)
        val dtv = tv("", 15f, MUTED, false)
        dateTv = dtv
        place(card, dtv, p, y0 + em * 1.02f + 6, w - 2 * p, dateH)
        cardsClock = true
    }

    /** Clima: el día, la temperatura y el estado a la izquierda; el ícono y los próximos días a la derecha. */
    private fun buildCardsWeather(x: Float, y: Float, w: Float, hh: Float) {
        val card = faroCard(x, y, w, hh)
        val p = 16f
        val colW = Math.min(170f, w * 0.47f)
        val lw = w - colW - p
        val tSize = Math.min(46f, Math.max(30f, hh * 0.27f))
        val block = 18 + 4 + tSize * 1.05f + 4 + 16
        val y0 = Math.max(p - 4, (hh - block) / 2)
        val day = tv("", 14f, MUTED, false)
        cdWxDay = day
        place(card, day, p, y0, lw - p, 18f)
        val temp = tv("--°", tSize, TEXT, false)
        cdWxTemp = temp
        temp.setTextSize(TypedValue.COMPLEX_UNIT_PX, tSize * s)   // ya es grande: sin el tamaño de letra de Apariencia
        temp.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL))
        place(card, temp, p - 2, y0 + 22, lw - p, tSize * 1.1f)
        val desc = tv("", 12f, MUTED, false)
        cdWxDesc = desc
        place(card, desc, p, y0 + 22 + tSize * 1.05f + 4, lw - p, 16f)
        val rx = w - colW - p + 6
        val isz = Math.min(44f, hh * 0.28f)
        val wic = Faro.Icon(this, Faro.I_CLOUD, TEXT)
        cdWxIc = wic
        wic.setStroke(1.35f)
        place(card, wic, rx, p - 2, isz, isz)
        val days = LinearLayout(this)
        cdWxDays = days
        days.setOrientation(LinearLayout.VERTICAL)
        cdWxDaysW = colW - 6
        cdWxDaysH = hh - (p - 2 + isz + 8) - p + 4
        place(card, days, rx, p - 2 + isz + 8, cdWxDaysW, cdWxDaysH)
        card.setOnClickListener { showWeatherDetail() }
    }

    private fun renderCardsWx() {
        if (!(premium && Prem.cards())) return
        val n = weatherNow
        if (cdTopWxTv != null) {
            cdTopWxTv!!.setText(if (n != null) deg(n.temp) else "--°")
            cdTopWxIc!!.set(if (n != null) Faro.weatherIcon(n.code, n.day) else Faro.I_CLOUD)
        }
        if (cdCityTv != null) {
            val city = if (n != null) n.city else null
            cdCityTv!!.setText(if (!city.isNullOrEmpty()) city else I18n.t("Mapa"))
        }
        if (cdWxIc == null) return
        val today = I18n.sdf("EEEE").format(Date())
        cdWxDay!!.setText(today.substring(0, 1).uppercase(I18n.loc) + today.substring(1))
        cdWxDays!!.removeAllViews()
        if (n == null) {
            cdWxTemp!!.setText("--°")
            cdWxDesc!!.setText(I18n.t(if (wLat.isNaN()) "Esperando la ubicación…" else "Cargando…"))
            cdWxIc!!.set(Faro.I_CLOUD)
            return
        }
        cdWxTemp!!.setText(deg(n.temp))
        cdWxDesc!!.setText(I18n.t(Weather.describe(n.code)))
        cdWxIc!!.set(Faro.weatherIcon(n.code, n.day))
        val rows = Math.max(1, Math.min(4, (cdWxDaysH / 19).toInt()))
        val longNames = cdWxDaysW >= 150
        val `in` = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val todayIso = `in`.format(Date())
        var shown = 0
        var i = 0
        while (i < n.days.size && shown < rows) {
            val d = n.days[i]
            // solo los días que vienen (el pronóstico guardado o un huso distinto pueden traer hoy o ayer primero)
            if (d.date == null || d.date!!.compareTo(todayIso) <= 0) { i++; continue }
            shown++
            val name = try {
                val s = I18n.sdf(if (longNames) "EEEE" else "EEE").format(`in`.parse(d.date!!))
                s.substring(0, 1).uppercase(I18n.loc) + s.substring(1)
            } catch (e: Throwable) { d.date!! }
            val r = LinearLayout(this)
            r.setGravity(Gravity.CENTER_VERTICAL)
            val nt = tv("", 12f, MUTED, false)
            nt.setText(name)
            nt.setPadding(0, 0, (8 * s).toInt(), 0)
            r.addView(nt, LinearLayout.LayoutParams(0, -2, 1f))
            val hi = tv("", 12f, TEXT, true)
            hi.setText(deg(d.hi))
            r.addView(hi)
            val lo = tv("", 12f, MUTED, false)
            lo.setText(deg(d.lo))
            lo.setGravity(Gravity.RIGHT)
            lo.setMinWidth((34 * s).toInt())
            r.addView(lo)
            cdWxDays!!.addView(r, LinearLayout.LayoutParams(-1, (19 * s).toInt()))
            i++
        }
    }

    /** El próximo mantenimiento y tres casillas para accesos directos a apps (con «+» mientras estén vacías). */
    private fun buildCardsMaint(x: Float, y: Float, w: Float, hh: Float) {
        val card = faroCard(x, y, w, hh)
        cdMaintBox = card
        cdMaintW = w
        cdMaintH = hh
        renderCardsMaint()
    }

    private fun renderCardsMaint() {
        val card = cdMaintBox
        if (card == null) return
        card.removeAllViews()
        val w = cdMaintW
        val hh = cdMaintH
        val p = 14f
        val gap = 10f
        // horizontal: el mantenimiento arriba y las casillas abajo; vertical (tarjeta ancha): lado a lado
        val wide = w >= 2.6f * hh
        val mx: Float
        val my: Float
        val mw: Float
        val mh: Float
        val sx: Float
        val sy: Float
        val sw: Float
        val sh: Float
        if (wide) {
            mw = (w - 2 * p - gap) * 0.5f; mh = hh - 2 * p; mx = p; my = p
            sx = p + mw + gap; sy = p; sw = w - p - sx; sh = hh - 2 * p
        } else {
            sh = Math.max(40f, Math.min(58f, (hh - 2 * p - gap) * 0.47f))
            mx = p; my = p; mw = w - 2 * p; mh = hh - 2 * p - gap - sh
            sx = p; sy = hh - p - sh; sw = w - 2 * p
        }
        // el mantenimiento más cercano (aceite o los de Ajustes → Mantenimientos)
        val l = maint()
        var best = Double.MAX_VALUE
        var idx0 = -2
        if (oilOn()) {
            best = ((oilNextKm() - odoKm()) / Math.max(1f, prefs.getFloat("oil_interval_km", 5000f))).toDouble()
            idx0 = -1
        }
        for (i in 0 until l.size) {
            val f = taskFrac(l[i])
            if (f < best) { best = f; idx0 = i }
        }
        val idx = idx0
        val item = FrameLayout(this)
        place(card, item, mx, my, mw, mh)
        val ts = Math.min(40f, mh)
        val tile = FrameLayout(this)
        tile.setBackground(round(Faro.tile(LIGHT), ts * 0.3f))
        place(item, tile, 0f, (mh - ts) / 2, ts, ts)
        val tx = ts + 12
        val tw = mw - tx
        if (idx == -2) {
            val iv = icon("build", ts * 0.52f)
            iv.setColorFilter(MUTED)
            val ilp = FrameLayout.LayoutParams((ts * 0.52f * s).toInt(), (ts * 0.52f * s).toInt())
            ilp.gravity = Gravity.CENTER
            tile.addView(iv, ilp)
            val t1 = tv("Sin mantenimientos programados", 13f, TEXT, true)
            place(item, t1, tx, mh / 2 - 19 * FONT, tw, 18 * FONT)
            val t2 = tv("Toca para agregar uno", 12f, RED, true)
            place(item, t2, tx, mh / 2 + 2, tw, 16 * FONT)
            item.setOnClickListener { showSettings(C_MAINT) }
        } else {
            val name: String
            val left: String
            val ic: String
            if (idx < 0) {
                val lk = oilNextKm() - odoKm()
                name = I18n.t("Cambio de aceite")
                left = if (Math.round(toUnit(lk)) <= 0) I18n.t("¡Ya toca!") else fmtDist(lk)
                ic = "water_drop"
            } else {
                val o = l[idx]
                name = taskName(o)
                left = if (best <= 0) I18n.t("¡Ya toca!") else taskLeftText(o)
                ic = taskIcon(o)
            }
            val uc = Faro.urgency(best, LIGHT)
            val iv = icon(ic, ts * 0.52f)
            iv.setColorFilter(TEXT)
            val ilp = FrameLayout.LayoutParams((ts * 0.52f * s).toInt(), (ts * 0.52f * s).toInt())
            ilp.gravity = Gravity.CENTER
            tile.addView(iv, ilp)
            val nH = 18 * FONT
            val lH = 16 * FONT
            val labH = 14 * FONT
            val bar = mh >= nH + lH + 14
            val withLab = mh >= nH + lH + (if (bar) 14 else 2) + labH + 6
            val block = (if (withLab) labH + 4 else 0f) + nH + 2 + lH + (if (bar) 10f else 0f)
            var ty = (mh - block) / 2
            if (withLab) {
                val lab = tv("Próximo mantenimiento", 11f, MUTED, false)
                place(item, lab, tx, ty, tw, labH)
                ty += labH + 4
            }
            val nt = tv("", 14f, TEXT, true)
            nt.setText(name)
            place(item, nt, tx, ty, tw, nH)
            val lt = tv("", 12f, if (best < 0.15) uc else MUTED, best < 0.15)
            lt.setText(left)
            place(item, lt, tx, ty + nH + 2, tw, lH)
            if (bar) {
                val by = ty + nH + 2 + lH + 6
                val bg = View(this)
                bg.setBackground(round(Faro.track(LIGHT), 2f))
                place(item, bg, tx, by, tw, 4f)
                val fg = View(this)
                fg.setBackground(round(uc, 2f))
                place(item, fg, tx, by, tw * Math.max(0.04, Math.min(1.0, best)).toFloat(), 4f)
            }
            item.setOnClickListener { if (idx < 0) oilMenu() else taskMenu(idx) }
        }
        // los tres accesos
        val cw = (sw - 2 * gap) / 3
        for (k in 0 until 3) {
            val slot = k
            val comp = prefs.getString("cards_app_$k", null)
            var d: Drawable? = null
            if (comp != null) {
                val cn = ComponentName.unflattenFromString(comp)
                if (cn != null && installed(cn.getPackageName())) d = appIcon(comp)
            }
            val c = FrameLayout(this)
            val bd = round(Faro.tile(LIGHT), 14f)
            if (LIGHT) bd.setStroke(Math.max(1, s.toInt()), 0x0F000000)
            c.setBackground(bd)
            place(card, c, sx + k * (cw + gap), sy, cw, sh)
            val isz = Math.min(cw, sh) * (if (d != null) 0.62f else 0.42f)
            val iv: View
            if (d != null) {
                val im = ImageView(this)
                im.setImageDrawable(d)
                im.setScaleType(ImageView.ScaleType.FIT_CENTER)
                iv = im
            } else {
                iv = Faro.Icon(this, Faro.I_PLUS, MUTED)
            }
            val lp = FrameLayout.LayoutParams((isz * s).toInt(), (isz * s).toInt())
            lp.gravity = Gravity.CENTER
            c.addView(iv, lp)
            if (d != null) {
                c.setOnClickListener { launchComponent(comp!!) }
                c.setOnLongClickListener {
                    cardsSlotMenu(slot)
                    true
                }
            } else {
                c.setOnClickListener { pickCardsSlot(slot) }
            }
        }
    }

    private fun launchComponent(comp: String) {
        try {
            val it = Intent(Intent.ACTION_MAIN)
            it.addCategory(Intent.CATEGORY_LAUNCHER)
            it.setComponent(ComponentName.unflattenFromString(comp))
            it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            startActivity(it)
        } catch (e: Throwable) {
            toast("No se pudo abrir la app. Déjala presionada para elegir otra.")
        }
    }

    /** Elegir la app de una casilla (el selector de apps de siempre). */
    private fun pickCardsSlot(slot: Int) {
        pickApp(I18n.t("Acceso directo"), null, null, true, object : TargetCb {
            override fun on(target: String) {
                if (!target.startsWith("app:")) return
                prefs.edit().putString("cards_app_$slot", target.substring(4)).apply()
                renderCardsMaint()
            }
        })
    }

    private fun cardsSlotMenu(slot: Int) {
        TB(this, dlg())
            .setTitle(labelOf(prefs.getString("cards_app_$slot", "")))
            .setItems(arrayOf<CharSequence>("Cambiar la app", "Quitar el acceso"), object : DialogInterface.OnClickListener {
                override fun onClick(d: DialogInterface?, w: Int) {
                    if (w == 0) pickCardsSlot(slot)
                    else { prefs.edit().remove("cards_app_$slot").apply(); renderCardsMaint() }
                }
            })
            .show()
    }

    // ───────────────────────── tema premium «Mirage Glass» (2.46, Bloque 32) ─────────────────────────
    // Tarjetas de vidrio sobre el fondo de pantalla elegido. La ventana del celular (StradaOS Link) va a la izquierda de
    // fábrica (o a la derecha) y sin celular muestra el mapa en vivo. Celular en vertical o sin celular: la ventana alta
    // y, al lado, hora + clima arriba, velocímetro + reproductor en el medio y la barra de apps abajo. Celular en
    // horizontal: la ventana se ensancha arriba y el reproductor y las apps pasan a una fila abajo. Cuando el celular
    // gira o se conecta/desconecta, el inicio se rearma con la forma nueva (onLinkChanged).

    private var mgClock = false
    private var mgGauge: Mirage.Speed? = null
    private var mgLink: LinkView? = null
    private var mgWinCard: Mirage.Card? = null
    private var mgMapCorners: Mirage.Corners? = null
    private var mgStatusTv: TextView? = null
    private var mgSpeedHead: TextView? = null
    private var mgWxTv: TextView? = null
    private var mgWxDesc: TextView? = null
    private var mgWxHiLo: TextView? = null
    private var mgMaintTv: TextView? = null
    private var mgMaintLeftTv: TextView? = null
    private var mgWxIc: Faro.Icon? = null
    private var mgMaintIc: ImageView? = null
    private var mgNavRow: LinearLayout? = null
    /** Forma con la que se armó el inicio: «i» sin celular, «v» celular en vertical, «h» en horizontal. */
    private var mgShape = ""
    private var mgWinX = 0f
    private var mgWinY = 0f
    private var mgWinW = 0f
    private var mgWinH = 0f
    private var mgColX = 0f
    private var mgColW = 0f
    private var mgTopH = 0f
    private var mgMidY = 0f
    private var mgMidH = 0f
    private var mgDockH = 0f
    private var mgBotY = 0f
    private var mgBotH = 0f

    private fun mirageShape(): String {
        val srv = LinkServer.get()
        if (srv == null || srv.state != LinkServer.CONNECTED) return "i"
        return if (srv.videoH > 0 && srv.videoW > srv.videoH) "h" else "v"
    }

    /** La ventana del celular está mostrando el video (para el aviso de manejo). */
    private fun mirageShowsPhone(): Boolean = mgLink != null && mgLink!!.visibility == View.VISIBLE

    private fun mirageMetrics() {
        val W0 = premW()
        val H = boardH
        val left = Mirage.windowLeft()
        mgShape = mirageShape()
        premHeadH = 0f
        premWide = false
        premPillH = 0f
        dockTop = H
        val srv = LinkServer.get()
        val a = if (srv != null && srv.videoW > 0 && srv.videoH > 0) srv.videoW / srv.videoH.toFloat() else 9 / 19.5f
        mgDockH = if (noDock) 0f else if (vertical) 84f else 78f
        if (vertical) {
            // pantalla vertical: la ventana a lo ancho arriba; debajo hora y clima, velocímetro y reproductor, y la barra
            mgWinX = MG_M; mgWinY = MG_M; mgWinW = W0 - 2 * MG_M
            val maxH = H * 0.44f
            mgWinH = if (mgShape == "h") Math.min(maxH, (mgWinW - 2 * MG_PAD) / a + 2 * MG_PAD + MG_NAVGAP + MG_NAV) else maxH
            mgColX = MG_M; mgColW = W0 - 2 * MG_M
            mgTopH = if (shortVertical) 136f else 156f
            mgMidY = mgWinY + mgWinH + MG_GAP + mgTopH + MG_GAP
            mgMidH = H - MG_M - (if (mgDockH > 0) mgDockH + MG_GAP else 0f) - mgMidY
            mgBotY = 0f; mgBotH = 0f
        } else if (mgShape == "h") {
            // celular en horizontal: la ventana ancha arriba (del lado elegido) y una fila abajo
            mgBotH = 116f
            mgColW = 312 + Math.min(80f, ex * 0.3f)
            mgWinW = W0 - 2 * MG_M - MG_GAP - mgColW
            mgWinH = H - 2 * MG_M - MG_GAP - mgBotH
            mgWinX = if (left) MG_M else W0 - MG_M - mgWinW
            mgWinY = MG_M
            mgColX = if (left) mgWinX + mgWinW + MG_GAP else MG_M
            mgTopH = 150f
            mgMidY = MG_M + mgTopH + MG_GAP
            mgMidH = mgWinY + mgWinH - mgMidY
            mgBotY = H - MG_M - mgBotH
        } else {
            // sin celular o celular en vertical: la ventana alta (con la forma del celular) y las tarjetas al lado
            val vh = H - 2 * MG_M - 2 * MG_PAD - MG_NAV - MG_NAVGAP
            mgWinW = if (mgShape == "v") Math.max(250f, Math.min(330f, vh * a + 2 * MG_PAD)) else 282f
            mgWinH = H - 2 * MG_M
            mgWinX = if (left) MG_M else W0 - MG_M - mgWinW
            mgWinY = MG_M
            mgColX = if (left) mgWinX + mgWinW + MG_GAP else MG_M
            mgColW = W0 - 2 * MG_M - MG_GAP - mgWinW
            mgTopH = 132f
            mgMidY = MG_M + mgTopH + MG_GAP
            mgMidH = H - MG_M - (if (mgDockH > 0) mgDockH + MG_GAP else 0f) - mgMidY
            mgBotY = 0f; mgBotH = 0f
        }
        // el mapa (y el video) van dentro de la ventana, arriba de la fila de estado
        mapX = mgWinX + MG_PAD; mapY = mgWinY + MG_PAD
        mapW = mgWinW - 2 * MG_PAD; mapH = mgWinH - 2 * MG_PAD - MG_NAVGAP - MG_NAV
        cardH = mapH; rowY = mapY; insL = 0f; insR = 0f
        carX = 16f; audX = 16f; audW = 248f
    }

    /** Tarjeta de vidrio en el tablero (con su sombra). */
    private fun mgCard(sh: Mirage.Shadows?, x: Float, y: Float, w: Float, hh: Float, r: Float): Mirage.Card {
        val c = Mirage.Card(this, s, r, LIGHT, premBgHolder)
        place(board!!, c, x, y, w, hh)
        if (sh != null) sh.add(x, y, w, hh, r)
        return c
    }

    /** Texto sobre el vidrio: blanco con sombra en oscuro, oscuro en claro. */
    private fun mgTv(t: String, size: Float, muted: Boolean, medium: Boolean): TextView {
        val v = tv(t, size, if (muted) Mirage.muted(LIGHT) else Mirage.text(LIGHT), medium)
        val sh = Mirage.textShadow(LIGHT)
        if (sh != 0) v.setShadowLayer(3 * s, 0f, 1 * s, sh)
        return v
    }

    private fun buildMirage() {
        premHeadViews.clear()
        faroGauge = null; faroBar = null; faroWxIc = null; faroMaintBox = null; faroPillTv = null; faroPillIc = null
        carbMaintBox = null; carbSetOpen = null
        cdMaintBox = null; cdPlayerOuter = null; cdPlayerTab = null; cdMapShadow = null
        cdPosTv = null; cdDurTv = null; cdVolTv = null; cdCityTv = null; cdTopWxTv = null; cdTopWxIc = null; cdTopWx = null
        cdWxIc = null; cdWxDays = null
        ckGauge = null; ckLogo = null; ckRing = null; ckHoleMask = null; ckTap = null; ckDot = null; ckMapUi = null
        ckMaintBox = null; ckWxIc = null; ckWxTv = null; ckCityTv = null
        topSpeedTv = null; topOilTv = null; topIconName = null; weatherBox = null
        topNavPill = null; topNavIc = null; topNavDistTv = null
        aaBtnTv = null; aaSubTv = null; cpSubTv = null
        wifiIc = null; btIc = null; premTopRow = null
        greetTv = tv("", 13f, MUTED, false)   // no se muestra (el reloj lo actualiza)
        // la velocidad va en el velocímetro; estos no se ven, pero showSpeed los actualiza
        speedTv = tv("0", 12f, TEXT, true)
        gpsDot = View(this)
        gpsTv = tv("GPS", 11f, MUTED, false)
        carTv = tv(carName(), 13f, MUTED, true)
        chipTv = null
        oilValTv = null; oilBar = null; oilBarBg = null; oilLblTv = null; oilIc = null
        val W0 = premW()
        val H = boardH
        val sh = Mirage.Shadows(this, s, LIGHT)
        place(board!!, sh, 0f, 0f, W0, H)
        // ── la ventana del celular: el mapa en vivo sin celular; con celular, su pantalla encima ──
        mgWinCard = mgCard(sh, mgWinX, mgWinY, mgWinW, mgWinH, 30f)
        buildAaCard()
        mgLink = LinkView(this, s)
        mgLink!!.setOverlay(Mirage.Corners(this, mgWinCard!!, 22 * s))   // esquinas redondas del video
        place(board!!, mgLink!!, mapX, mapY, mapW, mapH)
        mgMapCorners = Mirage.Corners(this, mgWinCard!!, 22 * s)       // esquinas redondas del mapa
        place(board!!, mgMapCorners!!, mapX, mapY, mapW, mapH)
        mgNavRow = LinearLayout(this)
        mgNavRow!!.setGravity(Gravity.CENTER_VERTICAL)
        place(board!!, mgNavRow!!, mgWinX + MG_PAD + 4, mgWinY + mgWinH - MG_PAD - MG_NAV, mgWinW - 2 * MG_PAD - 8, MG_NAV)
        renderMirageLink()
        // ── tarjetas ──
        val wx = prefs.getBoolean("weather_on", true)
        if (vertical) {
            val y = mgWinY + mgWinH + MG_GAP
            val cw = if (wx) (mgColW - MG_GAP) * 0.56f else mgColW
            buildMirageClock(sh, mgColX, y, cw, mgTopH, false)
            if (wx) buildMirageWeather(sh, mgColX + cw + MG_GAP, y, mgColW - cw - MG_GAP, mgTopH)
            val sw = if (showPlayer) (mgColW - MG_GAP) * 0.44f else mgColW
            buildMirageSpeed(sh, mgColX, mgMidY, sw, mgMidH)
            if (showPlayer) buildMiragePlayer(sh, mgColX + sw + MG_GAP, mgMidY, mgColW - sw - MG_GAP, mgMidH, false)
            else clearPlayerViews()
            if (mgDockH > 0) buildMirageDock(sh, mgColX, H - MG_M - mgDockH, mgColW, mgDockH)
        } else if (mgShape == "h") {
            buildMirageClock(sh, mgColX, MG_M, mgColW, mgTopH, true)
            buildMirageSpeed(sh, mgColX, mgMidY, mgColW, mgMidH)
            val grid = mgDockH > 0
            val pw = if (grid) mgWinW else W0 - 2 * MG_M
            val px = if (grid) mgWinX else MG_M
            if (showPlayer) buildMiragePlayer(sh, px, mgBotY, pw, mgBotH, true)
            else clearPlayerViews()
            if (grid) buildMirageGrid(sh, mgColX, mgBotY, mgColW, mgBotH)
        } else {
            val cw = if (wx) (mgColW - MG_GAP) * 1.35f / 2.35f else mgColW
            buildMirageClock(sh, mgColX, MG_M, cw, mgTopH, false)
            if (wx) buildMirageWeather(sh, mgColX + cw + MG_GAP, MG_M, mgColW - cw - MG_GAP, mgTopH)
            val sw = if (showPlayer) (mgColW - MG_GAP) / 2.25f else mgColW
            buildMirageSpeed(sh, mgColX, mgMidY, sw, mgMidH)
            if (showPlayer) buildMiragePlayer(sh, mgColX + sw + MG_GAP, mgMidY, mgColW - sw - MG_GAP, mgMidH, false)
            else clearPlayerViews()
            if (mgDockH > 0) buildMirageDock(sh, mgColX, H - MG_M - mgDockH, mgColW, mgDockH)
        }
        // tocar sostenido un espacio libre del fondo abre la ventana del fondo
        board!!.setOnLongClickListener { mirageWallDialog(); true }
        updateOilBadge()
        renderMirageWx()
    }

    private fun clearPlayerViews() { trackTv = null; artistTv = null; sourceTv = null; timePosTv = null; playerArt = null; playIc = null }

    /** La fila de abajo de la ventana: el estado y, con el celular conectado, Atrás · Inicio · Recientes (· Girar) y Ampliar. */
    private fun renderMirageLink() {
        if (mgNavRow == null) return
        if (mgLink != null) mgLink!!.refresh()
        // con el celular conectado el mapa se esconde (alrededor del video se ve el vidrio de la ventana)
        val video = mgLink != null && mgLink!!.visibility != View.GONE
        if (mapCardView != null) mapCardView!!.visibility = if (video) View.INVISIBLE else View.VISIBLE
        if (mgMapCorners != null) mgMapCorners!!.visibility = if (video) View.INVISIBLE else View.VISIBLE
        val srv = LinkServer.get()
        val conn = srv != null && srv.state == LinkServer.CONNECTED
        val key = (if (conn) "c" + srv!!.touchCapable + srv!!.rotateCapable else "i") + phoneOn()
        if (key == mgNavRow!!.getTag()) {
            if (conn) {
                val a = if (srv!!.canTouch()) 1f else 0.45f
                for (i in 1 until mgNavRow!!.childCount) {
                    val b = mgNavRow!!.getChildAt(i)
                    val t = b.getTag()
                    if (t == "rot") b.alpha = if (srv!!.canRotate()) 1f else 0.45f
                    else if (t == "key") b.alpha = a
                }
            }
            return
        }
        mgNavRow!!.setTag(key)
        mgNavRow!!.removeAllViews()
        mgStatusTv = mgTv("", 13f, !conn, true)
        // en la ventana angosta (celular en vertical) los botones ocupan la fila: solo el punto verde
        val narrowWin = mgWinW - 2 * MG_PAD < 400
        mgStatusTv!!.setText(if (conn) (if (narrowWin) "●" else "● " + I18n.t("Conectado")) else "○ " + I18n.t("Sin celular"))
        if (conn) mgStatusTv!!.setTextColor(if (LIGHT) 0xFF1E8A4E.toInt() else 0xFF7CF0AE.toInt())
        mgNavRow!!.addView(mgStatusTv, LinearLayout.LayoutParams(0, -2, 1f))
        val ic = Mirage.text(LIGHT)
        val bg = if (LIGHT) 0x33FFFFFF else 0x29FFFFFF
        val b = 34f
        if (conn) {
            val types = intArrayOf(PhonePanel.Glyph.BACK, PhonePanel.Glyph.HOME, PhonePanel.Glyph.RECENTS)
            val keys = intArrayOf(Link.K_BACK, Link.K_HOME, Link.K_RECENTS)
            val names = arrayOf("Atrás", "Inicio", "Recientes")
            for (i in 0 until 3) {
                if (!srv!!.touchCapable) break
                val k = keys[i]
                val g = PhonePanel.Glyph(this, types[i], ic)
                g.setBackground(round(bg, b / 2))
                g.setContentDescription(I18n.t(names[i]))
                g.setTag("key")
                g.setOnClickListener { mirageKey(k) }
                val lp = LinearLayout.LayoutParams((b * s).toInt(), (b * s).toInt())
                lp.leftMargin = (6 * s).toInt()
                mgNavRow!!.addView(g, lp)
            }
            if (srv!!.rotateCapable) {
                val g = PhonePanel.Glyph(this, PhonePanel.Glyph.ROTATE, ic)
                g.setBackground(round(bg, b / 2))
                g.setContentDescription(I18n.t("Girar el celular"))
                g.setTag("rot")
                g.setOnClickListener { mirageRotate() }
                val lp = LinearLayout.LayoutParams((b * s).toInt(), (b * s).toInt())
                lp.leftMargin = (6 * s).toInt()
                mgNavRow!!.addView(g, lp)
            }
            if (!narrowWin) mgNavRow!!.addView(mirageSwapBtn(ic, bg, b), mirageSwapLp(b))   // en la ventana ancha cabe
            val ex = PhonePanel.Glyph(this, PhonePanel.Glyph.EXPAND, ic)
            ex.setBackground(round(bg, b / 2))
            ex.setContentDescription(I18n.t("Ampliar"))
            ex.setOnClickListener { mirageExpand() }
            val lp = LinearLayout.LayoutParams((b * s).toInt(), (b * s).toInt())
            lp.leftMargin = (6 * s).toInt()
            mgNavRow!!.addView(ex, lp)
            renderMirageLink()   // atenúa los botones según el control táctil
        } else {
            // sin celular: un botón para conectarlo (abre el panel con los pasos y el código QR, o Ajustes si está apagado)
            val go = LinearLayout(this)
            go.setGravity(Gravity.CENTER_VERTICAL)
            go.setBackground(round(bg, b / 2))
            go.setPadding((10 * s).toInt(), 0, (12 * s).toInt(), 0)
            val g = PhonePanel.Glyph(this, PhonePanel.Glyph.PHONE, ic)
            go.addView(g, LinearLayout.LayoutParams((20 * s).toInt(), (20 * s).toInt()))
            val t = mgTv("Conectar", 13f, false, true)
            t.setPadding((6 * s).toInt(), 0, 0, 0)
            go.addView(t)
            go.setOnClickListener { openPhonePanel() }
            mgNavRow!!.addView(go, LinearLayout.LayoutParams(-2, (b * s).toInt()))
            mgNavRow!!.addView(mirageSwapBtn(ic, bg, b), mirageSwapLp(b))
        }
    }

    /**
     * 2.46 r4: ⇄ pasa la ventana del celular al otro lado (lo mismo que Ajustes → Personalización → Ajustes de Mirage
     * Glass → Ventana del celular); sirve igual con el celular en vertical u horizontal. En pantallas verticales la
     * ventana va a lo ancho y no se muestra.
     */
    private fun mirageSwapBtn(ic: Int, bg: Int, b: Float): View {
        val f = FrameLayout(this)
        f.setBackground(round(bg, b / 2))
        f.setContentDescription(I18n.t("Ventana del celular"))
        val sw = Mirage.Swap(this, ic)
        val lp = FrameLayout.LayoutParams((22 * s).toInt(), (22 * s).toInt())
        lp.gravity = Gravity.CENTER
        f.addView(sw, lp)
        if (vertical) f.setVisibility(View.GONE)
        f.setOnClickListener {
            prefs.edit().putString("mg_win", if (Mirage.windowLeft()) "right" else "left").apply()
            rebuild()
        }
        return f
    }

    private fun mirageSwapLp(b: Float): LinearLayout.LayoutParams {
        val lp = LinearLayout.LayoutParams((b * s).toInt(), (b * s).toInt())
        lp.leftMargin = (6 * s).toInt()
        return lp
    }

    private fun mirageKey(key: Int) {
        val srv = LinkServer.get()
        if (srv == null || srv.state != LinkServer.CONNECTED) return
        if (!srv.canTouch()) { if (mgLink != null) mgLink!!.showHint(LinkView.touchHint(srv)); return }
        srv.key(key)
    }

    private fun mirageRotate() {
        val srv = LinkServer.get()
        if (srv == null || srv.state != LinkServer.CONNECTED || mgLink == null) return
        if (!srv.canRotate()) {
            mgLink!!.showHint(I18n.t("Para girar el celular desde aquí, permite «Mostrar sobre otras apps» en StradaOS Link"))
            return
        }
        val land = !srv.landscape()
        srv.rotate(land)
        mgLink!!.showHint(I18n.t(if (land) "Celular en horizontal: las apps que solo funcionan en vertical pueden verse raras" else "Celular como estaba"))
    }

    /** «Ampliar»: el panel del celular a toda la pantalla (la ventana le presta el video mientras está abierto). */
    private fun mirageExpand() {
        if (mgLink != null) mgLink!!.setActive(false)
        openPhonePanel()
        if (ppanel != null && ppanel!!.isOpen()) ppanel!!.setExpanded(true)
        else if (mgLink != null) mgLink!!.setActive(true)
    }

    /** La hora en grande con la fecha (y el clima en una línea en la vista horizontal); Wi-Fi, Bluetooth y Ajustes arriba a la derecha. */
    private fun buildMirageClock(sh: Mirage.Shadows?, x: Float, y: Float, w: Float, hh: Float, withWx: Boolean) {
        val card = mgCard(sh, x, y, w, hh, MG_R)
        val p = 20f
        val icons = LinearLayout(this)
        icons.setGravity(Gravity.RIGHT or Gravity.CENTER_VERTICAL)
        if (prefs.getBoolean("status_icons", true)) {
            wifiIc = statusIcon(icons, "wifi", Runnable { toggleWifi() },
                Runnable { openSettingsPage(Settings.ACTION_WIFI_SETTINGS, Runnable { openSystemSettings() }) })
            btIc = statusIcon(icons, "bluetooth", Runnable { toggleBt() },
                Runnable {
                    if (clwBt) openSlot(1)
                    else openSettingsPage(Settings.ACTION_BLUETOOTH_SETTINGS, Runnable { openSlot(1) })
                })
            if (LIGHT) { wifiIc!!.setColorFilter(Mirage.text(true)); btIc!!.setColorFilter(Mirage.text(true)) }
        }
        if (noDock) {
            val apps = faroIconBtn(Faro.I_APPS, 32f, 18f, 0)
            (apps.getTag() as Faro.Icon).setColor(Mirage.text(LIGHT))
            icons.addView(apps, LinearLayout.LayoutParams((34 * s).toInt(), (32 * s).toInt()))
            apps.setOnClickListener { openDrawer() }
        }
        val gear = FrameLayout(this)
        val gi = icon("settings", 20f)
        gi.setColorFilter(Mirage.text(LIGHT))
        val glp = FrameLayout.LayoutParams((20 * s).toInt(), (20 * s).toInt())
        glp.gravity = Gravity.CENTER
        gear.addView(gi, glp)
        gear.setContentDescription(I18n.t("Ajustes"))
        icons.addView(gear, LinearLayout.LayoutParams((36 * s).toInt(), (32 * s).toInt()))
        gear.setOnClickListener { openSettings() }
        val iw = ((if (prefs.getBoolean("status_icons", true)) 72 else 0) + (if (noDock) 34 else 0) + 36).toFloat()
        // la hora tan grande como quepa (sin el tamaño de letra de Apariencia: ya llena la tarjeta)
        val dateH = 18f
        val wxH = if (withWx) 22f else 0f
        var em = Math.min((w - 2 * p) / (if (vertical) 3.4f else 3.9f), (hh - 2 * p + 6 - dateH - 8 - (if (wxH > 0) wxH + 8 else 0f)) / 1.0f)
        em = Math.max(30f, Math.min(if (withWx) 54f else 64f, em))
        timeTv = mgTv("", 1f, false, false)
        timeTv!!.setTextSize(TypedValue.COMPLEX_UNIT_PX, em * s)
        timeTv!!.setTypeface(Typeface.create("sans-serif", Typeface.BOLD))
        timeTv!!.setEllipsize(null)
        val block = em * 1.02f + 8 + dateH + (if (wxH > 0) wxH + 8 else 0f)
        val y0 = Math.max(12f, (hh - block) / 2)
        place(card, timeTv!!, p - em * 0.04f, y0, w - 2 * p + em * 0.08f, em * 1.12f)
        dateTv = mgTv("", 15f, true, false)
        place(card, dateTv!!, p, y0 + em * 1.02f + 8, w - 2 * p - iw, dateH)
        // Wi-Fi, Bluetooth y Ajustes a la derecha de la fecha (así nunca chocan con la hora grande)
        place(card, icons, w - 8 - iw, y0 + em * 1.02f + 8 + dateH / 2 - 16, iw, 32f)
        mgClock = true
        if (withWx) {
            val r = LinearLayout(this)
            r.setGravity(Gravity.CENTER_VERTICAL)
            mgWxIc = Faro.Icon(this, Faro.I_CLOUD, Mirage.text(LIGHT))
            mgWxIc!!.setStroke(1.8f)
            r.addView(mgWxIc, LinearLayout.LayoutParams((22 * s).toInt(), (22 * s).toInt()))
            mgWxTv = mgTv("--°", 15f, false, true)
            mgWxTv!!.setPadding((8 * s).toInt(), 0, 0, 0)
            r.addView(mgWxTv, LinearLayout.LayoutParams(0, -2, 1f))
            place(card, r, p, y0 + em * 1.02f + 8 + dateH + 8, w - 2 * p, wxH)
            if (!prefs.getBoolean("weather_on", true)) r.setVisibility(View.GONE)
            r.setOnClickListener { showWeatherDetail() }
        }
    }

    /** Clima: el ícono, la temperatura grande, el estado y la máxima/mínima. Tocarlo abre el detalle. */
    private fun buildMirageWeather(sh: Mirage.Shadows?, x: Float, y: Float, w: Float, hh: Float) {
        val card = mgCard(sh, x, y, w, hh, MG_R)
        val p = 18f
        val isz = Math.min(46f, Math.min(hh * 0.4f, w * 0.26f))
        val stacked = vertical || w < 230
        mgWxIc = Faro.Icon(this, Faro.I_CLOUD, Mirage.text(LIGHT))
        mgWxIc!!.setStroke(1.6f)
        val ts = Math.min(38f, hh * 0.3f)
        val tx = if (stacked) p else p + isz + 14
        val tw = w - tx - p
        val block = ts * 1.05f + 4 + 18 + 2 + 16
        val y0 = Math.max(10f, (hh - block) / 2)
        if (stacked) { place(card, mgWxIc!!, w - p - isz, p - 4, isz, isz) }
        else place(card, mgWxIc!!, p, (hh - isz) / 2, isz, isz)
        mgWxTv = mgTv("--°", ts, false, true)
        mgWxTv!!.setTextSize(TypedValue.COMPLEX_UNIT_PX, ts * s)
        mgWxTv!!.setTypeface(Typeface.create("sans-serif", Typeface.BOLD))
        place(card, mgWxTv!!, tx, y0, tw, ts * 1.12f)
        mgWxDesc = mgTv("", 14f, true, false)
        place(card, mgWxDesc!!, tx, y0 + ts * 1.05f + 4, tw, 18f)
        mgWxHiLo = mgTv("", 13f, true, false)
        place(card, mgWxHiLo!!, tx, y0 + ts * 1.05f + 4 + 18 + 2, tw, 16f)
        card.setOnClickListener { showWeatherDetail() }
    }

    private fun renderMirageWx() {
        if (!(premium && Prem.mirage()) || mgWxTv == null) return
        val n = weatherNow
        if (mgWxIc != null) mgWxIc!!.set(if (n != null) Faro.weatherIcon(n.code, n.day) else Faro.I_CLOUD)
        if (mgWxDesc == null) {
            // la línea de la tarjeta de la hora (vista horizontal)
            mgWxTv!!.setText(if (n != null) deg(n.temp) + " · " + I18n.t(Weather.describe(n.code)) else I18n.t(if (wLat.isNaN()) "Esperando la ubicación…" else "Cargando…"))
            return
        }
        if (n == null) {
            mgWxTv!!.setText("--°")
            mgWxDesc!!.setText(I18n.t(if (wLat.isNaN()) "Esperando la ubicación…" else "Cargando…"))
            mgWxHiLo!!.setText("")
            return
        }
        mgWxTv!!.setText(deg(n.temp))
        mgWxDesc!!.setText(I18n.t(Weather.describe(n.code)))
        var hl = ""
        if (n.days.isNotEmpty()) {
            val d = n.days[0]
            hl = I18n.t("Máx") + " " + deg(d.hi) + " · " + I18n.t("Mín") + " " + deg(d.lo)
        }
        mgWxHiLo!!.setText(hl)
    }

    /** Velocímetro (el estilo del ajuste «Velocímetro»; Mixto de fábrica) y el mantenimiento más cercano abajo. */
    private fun buildMirageSpeed(sh: Mirage.Shadows?, x: Float, y: Float, w: Float, hh: Float) {
        val card = mgCard(sh, x, y, w, hh, MG_R)
        val p = 18f
        val headH = 18f
        val mtH = 20f
        mgSpeedHead = mgTv("", 14f, true, true)
        mgSpeedHead!!.setText(I18n.t("Velocidad") + " · GPS")
        place(card, mgSpeedHead!!, p + 2, 14f, w - 2 * p, headH)
        mgGauge = Mirage.Speed(this, s)
        mgGauge!!.setTheme(LIGHT, RED, Mirage.text(LIGHT), Mirage.muted(LIGHT))
        mgGauge!!.setUnit(useMph())
        var mode = if (prefs.contains("speedo")) prefs.getInt("speedo", 2) else 2
        if (mode < 0 || mode > 2) mode = 2
        mgGauge!!.setMode(mode)
        if (!carSpeed) mgGauge!!.setAlpha(0.35f)
        val gy = 14 + headH + 2
        val gb = hh - 12 - mtH - 4
        if (mode == 0) place(card, mgGauge!!, p, gy, w - 2 * p, gb - gy)
        else place(card, mgGauge!!, 8f, gy, w - 16, gb - gy)
        val mt = LinearLayout(this)
        mt.setGravity(Gravity.CENTER_VERTICAL)
        mgMaintIc = icon("build", 17f)
        mgMaintIc!!.setColorFilter(Mirage.text(LIGHT))
        mt.addView(mgMaintIc, LinearLayout.LayoutParams((17 * s).toInt(), (17 * s).toInt()))
        mgMaintTv = mgTv("", 14f, true, false)
        mgMaintTv!!.setPadding((8 * s).toInt(), 0, (8 * s).toInt(), 0)
        mt.addView(mgMaintTv, LinearLayout.LayoutParams(0, -2, 1f))
        mgMaintLeftTv = mgTv("", 14f, false, true)
        mt.addView(mgMaintLeftTv)
        place(card, mt, p + 2, hh - 12 - mtH, w - 2 * p - 2, mtH)
        mt.setOnClickListener { showSettings(C_MAINT) }
        renderMirageMaint()
    }

    /** El mantenimiento más cercano (aceite o los de Ajustes → Mantenimientos) en una línea. */
    private fun renderMirageMaint() {
        if (mgMaintTv == null) return
        val l = maint()
        var best = Double.MAX_VALUE
        var idx = -2
        if (oilOn()) { best = ((oilNextKm() - odoKm()) / Math.max(1f, prefs.getFloat("oil_interval_km", 5000f))).toDouble(); idx = -1 }
        for (i in 0 until l.size) {
            val f = taskFrac(l[i])
            if (f < best) { best = f; idx = i }
        }
        if (idx == -2) {
            mgMaintIc!!.setImageBitmap(asset("ic/build.png"))
            mgMaintTv!!.setText(I18n.t("Sin mantenimientos programados"))
            mgMaintLeftTv!!.setText("")
            return
        }
        val name: String
        val left: String
        val ic: String
        if (idx < 0) {
            val lk = oilNextKm() - odoKm()
            name = I18n.t("Cambio de aceite")
            left = if (Math.round(toUnit(lk)) <= 0) I18n.t("¡Ya toca!") else fmtDist(lk)
            ic = "water_drop"
        } else {
            val o = l[idx]
            name = taskName(o)
            left = if (best <= 0) I18n.t("¡Ya toca!") else taskLeftText(o)
            ic = taskIcon(o)
        }
        mgMaintIc!!.setImageBitmap(asset("ic/$ic.png"))
        mgMaintTv!!.setText(name)
        mgMaintLeftTv!!.setText(left)
        mgMaintLeftTv!!.setTextColor(if (best <= 0) 0xFFFF6B5A.toInt() else Mirage.text(LIGHT))
    }

    /**
     * Reproductor: la carátula entera detrás y un vidrio que se funde con ella (abajo en la tarjeta alta, a la izquierda
     * en la fila de la vista horizontal); encima el título, el artista, la línea de tiempo y los botones.
     */
    private fun buildMiragePlayer(sh: Mirage.Shadows?, x: Float, y: Float, w: Float, hh: Float, horiz: Boolean) {
        val card = FrameLayout(this)
        place(board!!, card, x, y, w, hh)
        if (sh != null) sh.add(x, y, w, hh, MG_R)
        val cov = Mirage.Cover(this, s, asset("ic/music_note.png"), horiz, MG_R, RED)
        card.addView(cov, FrameLayout.LayoutParams(-1, -1))
        playerArt = cov
        val white = 0xFFFFFFFF.toInt()
        val p = 20f
        trackTv = tv("Nada sonando", if (horiz) 19f else 21f, white, true)
        trackTv!!.setShadowLayer(3 * s, 0f, 1 * s, 0x80000000.toInt())
        artistTv = tv("Radio, Bluetooth o USB", 14f, 0xDBFFFFFF.toInt(), false)
        artistTv!!.setShadowLayer(3 * s, 0f, 1 * s, 0x80000000.toInt())
        sourceTv = tv("", 11f, 0xB3FFFFFF.toInt(), true)   // no se muestra aparte: va con el artista
        timePosTv = tv("", 12f, 0xDBFFFFFF.toInt(), false)
        faroBar = Faro.Timeline(this, s, 0x4DFFFFFF, white)
        cdPosTv = tv("", 12f, 0xDBFFFFFF.toInt(), false)
        cdDurTv = tv("", 12f, 0xDBFFFFFF.toInt(), false)
        cdDurTv!!.setGravity(Gravity.RIGHT)
        val prev = mgCtlBtn(Faro.I_PREV, 44f, 26f, false)
        val next = mgCtlBtn(Faro.I_NEXT, 44f, 26f, false)
        val play = FrameLayout(this)
        val pb = round(0x38FFFFFF, 27f)
        pb.setStroke(Math.max(1, s.toInt()), 0x59FFFFFF)
        play.setBackground(pb)
        playIc = ImageView(this)
        playIc!!.setImageBitmap(asset("ic/play_arrow.png"))
        playIc!!.setColorFilter(white)
        val plp = FrameLayout.LayoutParams((28 * s).toInt(), (28 * s).toInt())
        plp.gravity = Gravity.CENTER
        play.addView(playIc, plp)
        prev.setOnClickListener(mediaClick(KeyEvent.KEYCODE_MEDIA_PREVIOUS))
        play.setOnClickListener(mediaClick(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        next.setOnClickListener(mediaClick(KeyEvent.KEYCODE_MEDIA_NEXT))
        if (horiz) {
            val bw = Math.min(w * 0.62f, w - 40)
            val cy = hh / 2
            val big = 50f
            val ctlW = 44 + 22 + big + 22 + 44
            val tx = p
            val tw = bw - ctlW - 18
            place(card, trackTv!!, tx, cy - 32, tw, 24f)
            place(card, artistTv!!, tx, cy - 6, tw, 18f)
            place(card, faroBar!!, tx - 4, cy + 18, tw + 8, 14f)
            val cx = tx + tw + 18
            place(card, prev, cx, cy - 22, 44f, 44f)
            place(card, play, cx + 44 + 22, cy - big / 2, big, big)
            pb.setCornerRadius(big / 2 * s)
            place(card, next, cx + 44 + 22 + big + 22, cy - 22, 44f, 44f)
        } else {
            val big = 54f
            val ctlY = hh - 16 - big
            val lineY = ctlY - 10 - 16 - 14
            place(card, cdPosTv!!, p, lineY + 16, 60f, 16f)
            place(card, cdDurTv!!, w - p - 60, lineY + 16, 60f, 16f)
            place(card, faroBar!!, p - 4, lineY, w - 2 * p + 8, 14f)
            place(card, artistTv!!, p, lineY - 8 - 18, w - 2 * p, 18f)
            place(card, trackTv!!, p, lineY - 8 - 18 - 2 - 26, w - 2 * p, 26f)
            val cx = w / 2
            val sp = Math.min(26f, (w - 2 * p - big - 88) / 2)
            place(card, prev, cx - big / 2 - sp - 44, ctlY + (big - 44) / 2, 44f, 44f)
            place(card, play, cx - big / 2, ctlY, big, big)
            place(card, next, cx + big / 2 + sp, ctlY + (big - 44) / 2, 44f, 44f)
        }
        card.setOnClickListener { openMusicApp() }
        card.setOnLongClickListener { showPlayerDiag(); true }
        renderTrack()
    }

    private fun mgCtlBtn(type: Int, box: Float, ic: Float, bg: Boolean): FrameLayout {
        val f = FrameLayout(this)
        if (bg) f.setBackground(round(0x29FFFFFF, box / 2))
        val i = Faro.Icon(this, type, 0xFFFFFFFF.toInt())
        i.setStroke(2f)
        val lp = FrameLayout.LayoutParams((ic * s).toInt(), (ic * s).toInt())
        lp.gravity = Gravity.CENTER
        f.addView(i, lp)
        return f
    }

    /** Barra de apps de vidrio: los botones repartidos a lo ancho, con su nombre debajo si caben. */
    private fun buildMirageDock(sh: Mirage.Shadows?, x: Float, y: Float, w: Float, hh: Float) {
        val card = mgCard(sh, x, y, w, hh, hh / 2)
        val n = dockCount
        val label = dockLabels && hh >= 60 && w / n >= 58
        val isz = Math.min((if (label) 26 else 32) * cardsIconK(), hh - (if (label) 30 else 16))
        val row = LinearLayout(this)
        row.setGravity(Gravity.CENTER_VERTICAL)
        for (i in 0 until n) row.addView(mirageDockItem(i, isz, label), LinearLayout.LayoutParams(0, -1, 1f))
        place(card, row, 10f, 0f, w - 20, hh)
    }

    private fun mirageDockItem(i: Int, isz: Float, label: Boolean): View {
        val t = dockTarget(i)
        val appStyle = "apps" == prefs.getString("dock_style", "circle")
        val appIc: Drawable? = if (t.startsWith("app:")) appIcon(t.substring(4)) else if (appStyle) fnAppIcon(t.substring(3)) else null
        val b = LinearLayout(this)
        b.setOrientation(LinearLayout.VERTICAL)
        b.setGravity(Gravity.CENTER)
        val ic: View
        var sz = isz
        val col = Mirage.text(LIGHT)
        if (appIc != null) {
            val iv = ImageView(this)
            iv.setImageDrawable(appIc)
            iv.setScaleType(ImageView.ScaleType.FIT_CENTER)
            ic = iv
            sz = isz * 1.18f
        } else {
            val id = if (t.startsWith("fn:")) t.substring(3) else dockDefault(i)
            if (id == "apps") { val fi = Faro.Icon(this, Faro.I_APPS, col); fi.setStroke(2f); ic = fi }
            else {
                val iv = icon(dockFn(id)[2], isz)
                iv.setColorFilter(col)
                ic = iv
            }
        }
        b.addView(ic, LinearLayout.LayoutParams((sz * s).toInt(), (sz * s).toInt()))
        if (label) {
            val tl = mgTv(dockName(i), 11.5f, false, false)
            tl.setGravity(Gravity.CENTER)
            tl.setPadding((2 * s).toInt(), (5 * s).toInt(), (2 * s).toInt(), 0)
            b.addView(tl, LinearLayout.LayoutParams(-1, -2))
        }
        b.setOnClickListener { runDock(i) }
        b.setOnLongClickListener { dockMenu(i, null); true }
        return b
    }

    /** Vista horizontal: las apps en una cuadrícula de 3×2 (con más de 6, la sexta abre el cajón). */
    private fun buildMirageGrid(sh: Mirage.Shadows?, x: Float, y: Float, w: Float, hh: Float) {
        val card = mgCard(sh, x, y, w, hh, MG_R)
        val n = Math.min(6, dockCount)
        val cw = (w - 16) / 3f
        val ch = (hh - 12) / 2f
        val t = Math.min(46f, Math.min(cw, ch) - 8)
        val col = Mirage.text(LIGHT)
        for (k in 0 until n) {
            val i = k
            val drawer = k == 5 && dockCount > 6
            val cell = FrameLayout(this)
            val tile = FrameLayout(this)
            tile.setBackground(round(if (LIGHT) 0x4DFFFFFF else 0x29FFFFFF, 14f))
            val ic: View
            val tg = dockTarget(i)
            val appStyle = "apps" == prefs.getString("dock_style", "circle")
            val appIc: Drawable? = if (drawer) null else if (tg.startsWith("app:")) appIcon(tg.substring(4)) else if (appStyle) fnAppIcon(tg.substring(3)) else null
            val isz: Float
            if (appIc != null) {
                val iv = ImageView(this)
                iv.setImageDrawable(appIc)
                iv.setScaleType(ImageView.ScaleType.FIT_CENTER)
                ic = iv
                isz = t * 0.78f
                tile.setBackground(null)
            } else {
                val id = if (drawer) "apps" else if (tg.startsWith("fn:")) tg.substring(3) else dockDefault(i)
                if (id == "apps") { val fi = Faro.Icon(this, Faro.I_APPS, col); fi.setStroke(2f); ic = fi }
                else { val iv = icon(dockFn(id)[2], t * 0.5f); iv.setColorFilter(col); ic = iv }
                isz = t * 0.5f
            }
            val ilp = FrameLayout.LayoutParams((isz * s).toInt(), (isz * s).toInt())
            ilp.gravity = Gravity.CENTER
            tile.addView(ic, ilp)
            val tlp = FrameLayout.LayoutParams((t * s).toInt(), (t * s).toInt())
            tlp.gravity = Gravity.CENTER
            cell.addView(tile, tlp)
            cell.setContentDescription(if (drawer) I18n.t("Apps") else dockName(i))
            place(card, cell, 8 + cw * (k % 3), 6 + ch * (k / 3), cw, ch)
            cell.setOnClickListener { if (drawer) openDrawer() else runDock(i) }
            if (!drawer) cell.setOnLongClickListener { dockMenu(i, null); true }
        }
    }

    // ── ventana «Fondo de Mirage Glass» ──

    /** Elegir el fondo (9 incluidos o una imagen propia), el vidrio, cuánto se oscurece el fondo y el modo. */
    private fun mirageWallDialog() {
        if (!(premium && Prem.mirage())) return
        val keep = s
        s = uiS
        try { mirageWallDialogIn() } finally { s = keep }
    }

    /** La ventana del fondo abierta (se pinta sobre todo, con el vidrio del tema). */
    private var mgWallOv: FrameLayout? = null

    private fun mirageWallOpen(): Boolean = mgWallOv != null && mgWallOv!!.getParent() != null

    private fun closeMirageWall() {
        if (mgWallOv != null && mgWallOv!!.getParent() != null) (mgWallOv!!.getParent() as ViewGroup).removeView(mgWallOv)
        mgWallOv = null
    }

    /**
     * 2.46 r4: la ventana del fondo con el mismo vidrio de las tarjetas (antes era la ventana común de StradaOS): el
     * título y el texto alineados con su margen, los fondos en una cuadrícula, una línea, las tres filas de píldoras al
     * lado de su nombre y Cancelar · Aplicar abajo a la derecha, como el diseño aprobado.
     */
    private fun mirageWallDialogIn() {
        closeMirageWall()
        val sel = arrayOf(Mirage.wall())
        val glass = intArrayOf(Mirage.glassLevel())
        val dim = intArrayOf(Mirage.dimLevel())
        val tm = prefs.getString("theme", "dark")
        val mode = intArrayOf(if (tm == "light") 1 else if (tm == "auto") 2 else if (tm == "dark") 0 else -1)
        val ov = FrameLayout(this)
        ov.setBackgroundColor(if (LIGHT) 0x40000000 else 0x8C000000.toInt())
        ov.setClickable(true)
        ov.setOnClickListener { closeMirageWall() }
        var W = root!!.getWidth() / s
        var H = root!!.getHeight() / s
        if (W <= 0 || H <= 0) { W = premW(); H = boardH }
        val cw = Math.min(W - 40, 820f)
        val pad = 28f
        val gap = 14f
        val ids = ArrayList<String>(java.util.Arrays.asList(*Mirage.WALLS))
        if (Mirage.ownFile().exists()) ids.add(Mirage.OWN)
        val total = ids.size + 1
        val per = if (cw >= 640) 5 else if (cw >= 480) 4 else 3
        val rows = (total + per - 1) / per
        val tw = (cw - 2 * pad - (per - 1) * gap) / per
        val th = tw * 0.6f
        val contentH = 26 + 6 + 18 + 16 + rows * (th + 26 + 10) + 22 + 3 * 46 + 18 + 46
        val ch = Math.min(H - 32, contentH + 2 * 24)
        val card = Mirage.Card(this, s, 28f, LIGHT, premBgHolder)
        card.setClickable(true)   // un toque dentro no la cierra
        place(ov, card, (W - cw) / 2, (H - ch) / 2, cw, ch)
        val sv = android.widget.ScrollView(this)
        sv.setVerticalScrollBarEnabled(false)
        card.addView(sv, FrameLayout.LayoutParams(-1, -1))
        val col = LinearLayout(this)
        col.setOrientation(LinearLayout.VERTICAL)
        col.setPadding((pad * s).toInt(), (24 * s).toInt(), (pad * s).toInt(), (24 * s).toInt())
        sv.addView(col, FrameLayout.LayoutParams(-1, -2))
        val title = mgTv("Fondo de Mirage Glass", 22f, false, true)
        col.addView(title, LinearLayout.LayoutParams(-1, -2))
        val sub = mgTv("Se ve detrás del vidrio. Elige uno incluido o una imagen tuya.", 13.5f, true, false)
        multiLine(sub)
        val slp = LinearLayout.LayoutParams(-1, -2)
        slp.topMargin = (4 * s).toInt()
        col.addView(sub, slp)
        val tiles = ArrayList<Mirage.Tile>()
        var row: LinearLayout? = null
        for (k in 0 until total) {
            if (k % per == 0) {
                row = LinearLayout(this)
                val rl = LinearLayout.LayoutParams(-1, -2)
                rl.topMargin = ((if (k == 0) 16 else 10) * s).toInt()
                col.addView(row, rl)
            }
            val cell = LinearLayout(this)
            cell.setOrientation(LinearLayout.VERTICAL)
            cell.setGravity(Gravity.CENTER_HORIZONTAL)
            val name: String
            if (k < ids.size) {
                val id = ids[k]
                val t = Mirage.Tile(this, s, id)
                t.selected = id == sel[0]
                tiles.add(t)
                cell.addView(t, LinearLayout.LayoutParams((tw * s).toInt(), (th * s).toInt()))
                name = Mirage.wallName(id)
                cell.setOnClickListener {
                    sel[0] = id
                    for (o in tiles) { o.selected = o === t; o.invalidate() }
                }
            } else {
                // «Elegir imagen…»: de la memoria o una USB (con miniaturas) o de la galería
                val add = LinearLayout(this)
                add.setOrientation(LinearLayout.VERTICAL)
                add.setGravity(Gravity.CENTER)
                val ad = GradientDrawable()
                ad.setCornerRadius(12 * s)
                ad.setColor(if (LIGHT) 0x1AFFFFFF else 0x0FFFFFFF)
                ad.setStroke(Math.max(1, (1.5f * s).toInt()), if (LIGHT) 0x80000000.toInt() else 0x8CFFFFFF.toInt(), 6 * s, 4 * s)
                add.setBackground(ad)
                val fi = icon("folder", 22f)
                fi.setColorFilter(Mirage.text(LIGHT))
                add.addView(fi, LinearLayout.LayoutParams((22 * s).toInt(), (22 * s).toInt()))
                val at = mgTv("Memoria o USB", 11f, false, true)
                at.setGravity(Gravity.CENTER)
                at.setPadding(0, (5 * s).toInt(), 0, 0)
                add.addView(at, LinearLayout.LayoutParams(-1, -2))
                cell.addView(add, LinearLayout.LayoutParams((tw * s).toInt(), (th * s).toInt()))
                name = "Elegir imagen…"
                cell.setOnClickListener {
                    closeMirageWall()
                    mirageOwnImage()
                }
            }
            val nm = mgTv(name, 12f, false, false)
            nm.setGravity(Gravity.CENTER)
            nm.setPadding(0, (6 * s).toInt(), 0, 0)
            cell.addView(nm, LinearLayout.LayoutParams(-1, -2))
            val clp = LinearLayout.LayoutParams(0, -2, 1f)
            if (k % per > 0) clp.leftMargin = (gap * s).toInt()
            row!!.addView(cell, clp)
        }
        var k = total % per
        while (k > 0 && k < per) {
            val clp = LinearLayout.LayoutParams(0, -2, 1f)
            clp.leftMargin = (gap * s).toInt()
            row!!.addView(View(this), clp)
            k++
        }
        val line = View(this)
        line.setBackgroundColor(if (LIGHT) 0x26000000 else 0x24FFFFFF)
        val llp = LinearLayout.LayoutParams(-1, Math.max(1, s.toInt()))
        llp.topMargin = (12 * s).toInt()
        llp.bottomMargin = llp.topMargin
        col.addView(line, llp)
        col.addView(mgSeg("Vidrio", arrayOf("Suave", "Medio", "Fuerte"), glass), segLp())
        col.addView(mgSeg("Oscurecer el fondo", arrayOf("No", "Un poco", "Más"), dim), segLp())
        col.addView(mgSeg("Modo", arrayOf("Oscuro", "Claro", "Automático"), mode), segLp())
        val btns = LinearLayout(this)
        btns.setGravity(Gravity.RIGHT or Gravity.CENTER_VERTICAL)
        val cancel = mgTv("Cancelar", 15f, false, true)
        cancel.setGravity(Gravity.CENTER)
        cancel.setPadding((26 * s).toInt(), 0, (26 * s).toInt(), 0)
        cancel.setBackground(round(if (LIGHT) 0x1F000000 else 0x29FFFFFF, 22f))
        cancel.setOnClickListener { closeMirageWall() }
        btns.addView(cancel, LinearLayout.LayoutParams(-2, (44 * s).toInt()))
        val ok = tv("Aplicar", 15f, 0xFFFFFFFF.toInt(), true)
        ok.setGravity(Gravity.CENTER)
        ok.setPadding((30 * s).toInt(), 0, (30 * s).toInt(), 0)
        ok.setBackground(round(RED, 22f))
        val olp = LinearLayout.LayoutParams(-2, (44 * s).toInt())
        olp.leftMargin = (12 * s).toInt()
        btns.addView(ok, olp)
        ok.setOnClickListener {
            closeMirageWall()
            val e = prefs.edit().putString("mg_wall", sel[0]).putInt("mg_glass", glass[0]).putInt("mg_dim", dim[0])
            if (mode[0] >= 0) e.putString("theme", if (mode[0] == 1) "light" else if (mode[0] == 2) "auto" else "dark")
            e.apply()
            applyThemeNow(); applyAccent(); rebuild()
            if (settingsView != null) showSettings(settingsCat)
        }
        val blp = LinearLayout.LayoutParams(-1, -2)
        blp.topMargin = (18 * s).toInt()
        col.addView(btns, blp)
        root!!.addView(ov, FrameLayout.LayoutParams(-1, -1))
        mgWallOv = ov
    }

    private fun segLp(): LinearLayout.LayoutParams {
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.topMargin = (10 * s).toInt()
        return lp
    }

    /** Fila con el nombre y, al lado, botones tipo píldora (el elegido con el color de acento). */
    private fun mgSeg(label: String, opts: Array<String>, value: IntArray): View {
        val r = LinearLayout(this)
        r.setGravity(Gravity.CENTER_VERTICAL)
        val l = mgTv(label, 15f, false, false)
        r.addView(l, LinearLayout.LayoutParams((180 * s).toInt(), -2))
        val bs = ArrayList<TextView>()
        val bgs = ArrayList<Array<GradientDrawable>>()
        for (i in opts.indices) {
            val k = i
            val b = tv(opts[i], 14f, Mirage.text(LIGHT), true)
            b.setGravity(Gravity.CENTER)
            b.setEllipsize(null)
            b.setPadding(0, 0, 0, 0)
            bs.add(b)
            bgs.add(arrayOf(round(if (LIGHT) 0x1F000000 else 0x29FFFFFF, 18f), round(RED, 18f)))
            b.setOnClickListener {
                value[0] = k
                for (j in bs.indices) mgSegStyle(bs[j], bgs[j], j == k)
            }
            mgSegStyle(b, bgs[i], i == value[0])
            // ancho medido a mano: con el alto fijo y la letra media, Android 14 recortaba la última letra («Suav»)
            val bw = Math.ceil((b.getPaint().measureText(b.getText().toString()) + 34 * s).toDouble()).toInt()
            val lp = LinearLayout.LayoutParams(bw, (36 * s).toInt())
            if (i > 0) lp.leftMargin = (8 * s).toInt()
            r.addView(b, lp)
        }
        return r
    }

    private fun mgSegStyle(b: TextView, bg: Array<GradientDrawable>, on: Boolean) {
        b.setBackground(if (on) bg[1] else bg[0])
        b.setTextColor(if (on) 0xFFFFFFFF.toInt() else Mirage.text(LIGHT))
    }

    /** «Elegir imagen…»: de la memoria o una USB (con miniaturas) o de la galería; se guarda una copia para el fondo. */
    private fun mirageOwnImage() {
        TB(this, dlg())
            .setTitle("Elegir imagen…")
            .setItems(arrayOf<CharSequence>("Memoria / USB", "Galería"), object : DialogInterface.OnClickListener {
                override fun onClick(d: DialogInterface?, w: Int) {
                    val read = object : ImageCb { override fun on(o: CarPhoto.Opener) { mirageSaveOwn(o) } }
                    if (w == 0 && Canal.PLAY && Store.saf()) pickImageDocument(REQ_ICON, read)
                    else if (w == 0) {
                        findImages(20000L, "Buscando imágenes…", object : FilesCb {
                            override fun on(found: List<File>) {
                                if (found.isEmpty()) { toast("No encontré imágenes (.png/.jpg). Cópialas a la memoria USB o a Download."); return }
                                val keep = s
                                s = uiS
                                try { imageList(found, read) } finally { s = keep }
                            }
                        })
                    } else {
                        try {
                            val i = Intent(Intent.ACTION_GET_CONTENT)
                            i.setType("image/*")
                            iconWait = read
                            startActivityForResult(Intent.createChooser(i, I18n.t("Elige la imagen")), REQ_ICON)
                        } catch (e: Throwable) { iconWait = null; toast("No se pudo abrir la imagen") }
                    }
                }
            })
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** Guarda la imagen elegida (achicada a lo justo, en JPEG) y la pone de fondo. */
    private fun mirageSaveOwn(o: CarPhoto.Opener) {
        val pd = ProgressDialogLite("Abriendo la imagen…")
        Thread(Runnable {
            var ok = false
            try {
                val src = CarPhoto.decode(o)
                if (src != null) {
                    val k = Math.min(1f, 1600f / Math.max(src.width, src.height))
                    val b = if (k < 1f) Bitmap.createScaledBitmap(src, Math.round(src.width * k), Math.round(src.height * k), true) else src
                    val out = java.io.FileOutputStream(Mirage.ownFile())
                    ok = b.compress(Bitmap.CompressFormat.JPEG, 88, out)
                    out.close()
                    if (b !== src) b.recycle()
                    src.recycle()
                }
            } catch (e: Throwable) { Guard.log("Mirage: imagen propia: " + e) }
            val fok = ok
            runOnUiThread(Runnable {
                pd.dismiss()
                if (!fok) { toast("No se pudo abrir la imagen"); return@Runnable }
                prefs.edit().putString("mg_wall", Mirage.OWN).apply()
                rebuild()
                mirageWallDialog()
            })
        }).start()
    }

    // ───────────────────────── tema premium «Sport Cockpit» (2.40, Bloque 26) ─────────────────────────
    // Horizontal: barra de arriba (Android Auto y CarPlay a la izquierda; Wi-Fi, Bluetooth y Ajustes a la derecha); la
    // barra de apps a la izquierda (de fábrica), a la derecha o abajo; el tablero en píldora y debajo el reproductor y
    // los próximos mantenimientos (el reproductor a la izquierda de fábrica; se cambian de lado). Vertical: la píldora
    // arriba y las dos tarjetas apiladas.
    // La píldora es un carrusel (CenterPager) con la página del mapa y, con «Mapa y video», la del video. La página del
    // mapa tiene dos vistas: Cabina (velocímetro, logo y el mapa en un círculo) y Mapa (el mapa llena la píldora y el
    // velocímetro queda chico abajo a la izquierda). Es el mismo LiveMapView del tamaño de la píldora: en Cabina solo
    // se ve por el hueco de una máscara (Cockpit.Mask) y el carro se centra en ese hueco (setFocus); al deslizar, el
    // hueco crece hasta la píldora cuadro a cuadro, sin rearmar nada (Android 4.2 del Picanto).

    private var ckDock = "left"
    private var ckPlayerLeft = true
    private var ckWide = false
    private var ckClock = false
    private var ckTopH = 0f
    private var ckRailX = 0f
    private var ckRailY = 0f
    private var ckRailW = 0f
    private var ckRailH = 0f
    private var ckDockX = 0f
    private var ckDockY = 0f
    private var ckDockW = 0f
    private var ckDockH = 0f
    private var ckBodyX = 0f
    private var ckBodyY = 0f
    private var ckBodyW = 0f
    private var ckBodyH = 0f
    private var ckPX = 0f
    private var ckPY = 0f
    private var ckPW = 0f
    private var ckPH = 0f
    private var ckIns = 0f
    private var ckPlX = 0f
    private var ckPlY = 0f
    private var ckPlW = 0f
    private var ckPlH = 0f
    private var ckMtX = 0f
    private var ckMtY = 0f
    private var ckMtW = 0f
    private var ckMtH = 0f
    /** Dentro de la píldora de adentro (unidades del lienzo): diámetro de los círculos, centros y la pestaña. */
    private var ckD = 0f
    private var ckGx = 0f
    private var ckMx = 0f
    private var ckCy = 0f
    private var ckLogoL = 0f
    private var ckLogoY = 0f
    private var ckTabW = 0f
    private var ckTabH = 0f
    private var ckGauge: Cockpit.Gauge? = null
    private var ckLogo: Cockpit.Logo? = null
    private var ckRing: Cockpit.Ring? = null
    private var ckHoleMask: Cockpit.Mask? = null
    private var ckTap: View? = null
    private var ckDot: View? = null
    private var ckMapUi: FrameLayout? = null
    private var ckMaintBox: FrameLayout? = null
    private var ckWxIc: Faro.Icon? = null
    private var ckWxTv: TextView? = null
    private var ckCityTv: TextView? = null
    /** 0 = Cabina, 1 = Mapa (cambia mientras se anima). */
    private var ckMorph = 0f
    private var ckAnim: android.animation.ValueAnimator? = null
    private var ckPillBmp: Bitmap? = null

    private fun cockpitMetrics() {
        val W0 = premW()
        val H = boardH
        val m = 12f
        val gap = 14f
        premHeadH = 0f
        premWide = false
        var d = if (noDock) "none" else prefs.getString("ck_dock", "left")
        if (d != "left" && d != "right" && d != "bottom" && d != "none") d = "left"
        ckDock = d
        ckPlayerLeft = "right" != prefs.getString("ck_player", "left")
        ckTopH = 38f
        cbTopH = ckTopH   // las píldoras de Android Auto y CarPlay (carbProj) toman de aquí su radio
        val top = 8 + ckTopH + 10
        val side = d == "left" || d == "right"
        ckRailW = if (side) (if (vertical) 80f else 76f) else 0f
        ckRailX = if (d == "right") W0 - m - ckRailW else m
        val x0 = if (d == "left") m + ckRailW + m else m
        val x1 = if (d == "right") W0 - m - ckRailW - m else W0 - m
        val bottomDock = d == "bottom"
        premPillH = if (bottomDock) (if (vertical) 76f else 64f) else 0f
        ckDockH = premPillH; ckDockX = x0; ckDockW = x1 - x0; ckDockY = H - 8 - ckDockH
        dockTop = if (bottomDock) ckDockY else H
        val bottom = if (bottomDock) ckDockY - 12 else H - m
        ckRailY = top; ckRailH = H - m - top
        ckBodyX = x0; ckBodyY = top; ckBodyW = x1 - x0; ckBodyH = bottom - top
        val bw = ckBodyW
        if (!vertical) {
            var cardH = Math.max(150, Math.min(190, Math.round(ckBodyH * 0.32f))).toFloat()
            ckPX = x0; ckPY = top; ckPW = bw; ckPH = ckBodyH - gap - cardH
            ckIns = Math.max(10f, Math.min(16f, ckPH * 0.045f))
            // los dos círculos y el logo tienen que caber a lo ancho (píldora de adentro ≥ 2,3 veces su alto)
            val maxIn = (ckPW - 2 * ckIns) / 2.3f
            if (ckPH - 2 * ckIns > maxIn) { ckPH = maxIn + 2 * ckIns; cardH = ckBodyH - gap - ckPH }
            val cy = top + ckPH + gap
            val cw = if (showPlayer) (bw - gap) / 2 else 0f
            ckPlW = cw; ckPlH = cardH; ckPlY = cy
            ckMtW = if (showPlayer) bw - gap - cw else bw; ckMtH = cardH; ckMtY = cy
            ckPlX = if (ckPlayerLeft) x0 else x0 + bw - cw
            ckMtX = if (!showPlayer) x0 else if (ckPlayerLeft) x0 + cw + gap else x0
        } else {
            // vertical: a lo ancho manda (los dos círculos y el logo en fila); las tarjetas apiladas y todo centrado
            ckIns = 12f
            val inH = Math.min(330f, (bw - 2 * ckIns) / 2.3f)
            ckPW = bw; ckPH = inH + 2 * ckIns; ckPX = x0
            val cardH = Math.max(160f, Math.min(230f, (ckBodyH - ckPH - 2 * gap) / 2))
            val total = ckPH + 2 * gap + (if (showPlayer) 2 else 1) * cardH - (if (showPlayer) 0f else gap)
            ckPY = top + Math.max(0f, (ckBodyH - total) / 2)
            val cy = ckPY + ckPH + gap
            ckPlX = x0; ckMtX = x0
            ckPlW = bw; ckMtW = bw
            ckPlH = cardH; ckMtH = cardH
            if (showPlayer) {
                if (ckPlayerLeft) { ckPlY = cy; ckMtY = cy + cardH + gap }   // «izquierda» = primero (arriba)
                else { ckMtY = cy; ckPlY = cy + cardH + gap }
            } else { ckPlW = 0f; ckMtY = cy }
        }
        // la píldora de adentro es la tarjeta del mapa (el carrusel)
        mapX = ckPX + ckIns; mapY = ckPY + ckIns; mapW = ckPW - 2 * ckIns; mapH = ckPH - 2 * ckIns
        ckD = mapH * 0.90f
        ckCy = mapH / 2
        ckGx = mapH / 2
        ckMx = mapW - mapH / 2
        // el disco del logo (70 % de su vista; el resto es el resplandor), chico para darle espacio a los círculos
        val free = ckMx - ckGx - ckD
        ckLogoL = Math.max(60f, Math.min(mapH * 0.44f, free / 0.78f))
        ckLogoY = mapH * 0.45f
        ckTabH = 34f
        ckTabW = Math.max(190f, Math.min(340f, ckMx - ckGx - ckD * 0.45f))
        cardH = mapH; rowY = mapY; insL = 0f; insR = 0f
        carX = 16f; audX = 16f; audW = 248f
    }

    private fun buildCockpit() {
        premHeadViews.clear()
        faroGauge = null; faroBar = null; faroWxIc = null; faroMaintBox = null; faroPillTv = null; faroPillIc = null
        carbMaintBox = null; carbSetOpen = null
        cdMaintBox = null; cdPlayerOuter = null; cdPlayerTab = null; cdMapShadow = null
        cdPosTv = null; cdDurTv = null; cdVolTv = null; cdCityTv = null; cdTopWxTv = null; cdTopWxIc = null; cdTopWx = null
        cdWxIc = null; cdWxDays = null
        ckGauge = null; ckLogo = null; ckRing = null; ckHoleMask = null; ckTap = null; ckDot = null; ckMapUi = null
        ckMaintBox = null; ckWxIc = null; ckWxTv = null; ckCityTv = null
        if (ckAnim != null) { ckAnim!!.cancel(); ckAnim = null }
        // la velocidad va en el velocímetro; estos no se ven, pero showSpeed los actualiza
        speedTv = tv("0", 12f, TEXT, true)
        gpsDot = View(this)
        gpsTv = tv("GPS", 11f, MUTED, false)
        carTv = tv(carName(), 13f, MUTED, true)
        chipTv = null
        oilValTv = null; oilBar = null; oilBarBg = null; oilLblTv = null; oilIc = null
        buildCockpitTop()
        if (ckRailW > 0) buildCockpitRail()
        // el fondo de la píldora (con margen para el brillo o la sombra); las máscaras lo usan para tapar las curvas
        val gm = 12f
        val holder = View(this)
        val f = Math.min(1f, 1.6f / Math.max(1f, s))   // pantallas densas: a menor resolución (menos memoria)
        val bw = Math.round((ckPW + 2 * gm) * s * f)
        val bh = Math.round((ckPH + 2 * gm) * s * f)
        ckPillBmp = Cockpit.pillBitmap(bw, bh, gm * s * f, ckIns * s * f, s * f, LIGHT, RED)
        if (ckPillBmp != null) holder.setBackground(android.graphics.drawable.BitmapDrawable(getResources(), ckPillBmp))
        place(board!!, holder, ckPX - gm, ckPY - gm, ckPW + 2 * gm, ckPH + 2 * gm)
        buildAaCard()
        val stage: FrameLayout? = if (centerPager != null && centerPager!!.childCount > 0) centerPager!!.getChildAt(0) as FrameLayout
            else if (mapCardView is FrameLayout) mapCardView as FrameLayout else null
        if (stage != null) buildCockpitStage(stage, holder)
        // encima del carrusel: las curvas de la píldora (fijas, también mientras pasa el video) y la pestaña
        val edge = Cockpit.Mask(this, ckPillBmp, holder, premBg, premBgHolder)
        place(board!!, edge, mapX, mapY, mapW, mapH)
        edge.setHole(0f, 0f, mapW * s, mapH * s, mapH / 2 * s)
        buildCockpitTab()
        if (showPlayer && ckPlW > 0) buildCockpitPlayer(ckPlX, ckPlY, ckPlW, ckPlH)
        else { trackTv = null; artistTv = null; sourceTv = null; timePosTv = null; playerArt = null; playIc = null }
        buildCockpitMaint(ckMtX, ckMtY, ckMtW, ckMtH)
        if (ckDock == "bottom") buildCockpitDockRow()
        updateOilBadge()
        renderCockpitWx()
    }

    /** Barra de arriba: Android Auto y CarPlay a la izquierda; Wi-Fi, Bluetooth y Ajustes a la derecha. */
    private fun buildCockpitTop() {
        val W0 = premW()
        val x = 12f
        val xr = W0 - 12
        val w = xr - x
        val y = 8f
        topSpeedTv = null; topOilTv = null; topIconName = null; weatherBox = null
        topNavPill = null; topNavIc = null; topNavDistTv = null
        greetTv = tv("", 13f, MUTED, false)   // no se muestra (el reloj lo actualiza)
        val proj = LinearLayout(this)
        proj.setGravity(Gravity.LEFT or Gravity.CENTER_VERTICAL)
        val cm = prefs.getString("conn_buttons", "both")
        aaBtnTv = null; aaSubTv = null; cpSubTv = null
        if (cm == "both" || cm == "aa") {
            val aa = carbProj("navigation", "Android Auto", true)
            aaBtnTv = aa.getTag() as TextView
            aaSubTv = aaBtnTv
            proj.addView(aa, LinearLayout.LayoutParams(-2, (ckTopH * s).toInt()))
            aa.setOnClickListener { openAndroidAuto() }
            aa.setOnLongClickListener { chooseConnection(null); true }
        }
        if (cm == "both" || cm == "cp") {
            val cp = carbProj("phone_iphone", "CarPlay", false)
            cpSubTv = cp.getTag() as TextView
            val lp = LinearLayout.LayoutParams(-2, (ckTopH * s).toInt())
            lp.leftMargin = (8 * s).toInt()
            proj.addView(cp, lp)
            cp.setOnClickListener { openCarPlay() }
            cp.setOnLongClickListener { pickFor("carplay", "CarPlay"); true }
        }
        place(board!!, proj, x, y, w * 0.6f, ckTopH)

        val right = LinearLayout(this)
        right.setGravity(Gravity.RIGHT or Gravity.CENTER_VERTICAL)
        addCarData(right)
        wifiIc = null
        btIc = null
        if (prefs.getBoolean("status_icons", true)) {
            wifiIc = statusIcon(right, "wifi", Runnable { toggleWifi() },
                Runnable { openSettingsPage(Settings.ACTION_WIFI_SETTINGS, Runnable { openSystemSettings() }) })
            btIc = statusIcon(right, "bluetooth", Runnable { toggleBt() },
                Runnable {
                    if (clwBt) openSlot(1)
                    else openSettingsPage(Settings.ACTION_BLUETOOTH_SETTINGS, Runnable { openSlot(1) })
                })
        }
        if (noDock) {
            val apps = faroIconBtn(Faro.I_APPS, 34f, 16f, Faro.tile(LIGHT))
            val alp = LinearLayout.LayoutParams((34 * s).toInt(), (34 * s).toInt())
            alp.leftMargin = (10 * s).toInt()
            right.addView(apps, alp)
            apps.setOnClickListener { openDrawer() }
        }
        val gear = circleIcon("settings", 34f, 18f, 0)
        val gd = round(Faro.tile(LIGHT), 17f)
        gd.setStroke(Math.max(1, s.toInt()), if (LIGHT) 0x14000000 else 0x14FFFFFF)
        gear.setBackground(gd)
        val glp = LinearLayout.LayoutParams((34 * s).toInt(), (34 * s).toInt())
        glp.leftMargin = (10 * s).toInt()
        right.addView(gear, glp)
        gear.setOnClickListener { openSettings() }
        premTopRow = right
        place(board!!, right, x + w * 0.6f, y, w * 0.4f, ckTopH)
    }

    /** Barra de apps a un costado: una tarjeta alta con los botones de arriba abajo (si no caben, se desliza). */
    private fun buildCockpitRail() {
        val n = dockCount
        val card = faroCard(ckRailX, ckRailY, ckRailW, ckRailH)
        val avail = ckRailH - 16
        val item = Math.max(54f, Math.min(84f, avail / Math.max(1, n)))
        val label = dockLabels && item >= 62
        val isz = Math.min((if (label) 28 else 32) * cardsIconK(), item - (if (label) 30 else 16))
        val list = LinearLayout(this)
        list.setOrientation(LinearLayout.VERTICAL)
        list.setGravity(Gravity.CENTER)
        for (i in 0 until n) list.addView(cardsDockItem(i, isz, label), LinearLayout.LayoutParams(-1, (item * s).toInt()))
        val sv = android.widget.ScrollView(this)
        sv.setVerticalScrollBarEnabled(false)
        sv.setOverScrollMode(View.OVER_SCROLL_NEVER)
        sv.setFillViewport(true)
        sv.addView(list, FrameLayout.LayoutParams(-1, -2))
        if (n * item <= avail) list.setMinimumHeight((avail * s).toInt())
        place(card, sv, 0f, 8f, ckRailW, avail)
    }

    /** Barra de apps abajo: una tarjeta a lo ancho con los botones repartidos. */
    private fun buildCockpitDockRow() {
        val n = dockCount
        val card = faroCard(ckDockX, ckDockY, ckDockW, ckDockH)
        val label = dockLabels && ckDockH >= 60
        val isz = Math.min((if (label) 26 else 32) * cardsIconK(), ckDockH - (if (label) 28 else 14))
        val row = LinearLayout(this)
        row.setGravity(Gravity.CENTER_VERTICAL)
        for (i in 0 until n) row.addView(cardsDockItem(i, isz, label), LinearLayout.LayoutParams(0, -1, 1f))
        place(card, row, 4f, 0f, ckDockW - 8, ckDockH)
    }

    /**
     * La página del mapa del carrusel: el mapa (ya puesto) queda debajo de la máscara con el hueco, el aro, el logo y el
     * velocímetro; lo que va sobre el mapa (buscador, botones, guía) pasa a una capa que solo se ve en la vista Mapa.
     */
    private fun buildCockpitStage(stage: FrameLayout, holder: View) {
        ckMapUi = FrameLayout(this)
        val kids = ArrayList<View>()
        for (i in 0 until stage.childCount) { val v = stage.getChildAt(i); if (v !== liveMap) kids.add(v) }
        for (v in kids) {
            val lp = v.getLayoutParams()
            stage.removeView(v)
            ckMapUi!!.addView(v, lp)
        }
        val r = mapH / 2
        // la guía de navegación y el aviso de cámara, adentro de las curvas de la píldora
        if (navHud != null && navHud!!.getLayoutParams() is FrameLayout.LayoutParams) {
            val lp = navHud!!.getLayoutParams() as FrameLayout.LayoutParams
            lp.leftMargin = (r * 0.84f * s).toInt()
            lp.width = ((mapW - 2 * r * 0.84f) * s).toInt()
            navHud!!.setLayoutParams(lp)
        }
        if (camBadgeTv != null && camBadgeTv!!.getLayoutParams() is FrameLayout.LayoutParams) {
            val lp = camBadgeTv!!.getLayoutParams() as FrameLayout.LayoutParams
            lp.leftMargin = (r * 0.84f * s).toInt()
            camBadgeTv!!.setLayoutParams(lp)
        }
        ckHoleMask = Cockpit.Mask(this, ckPillBmp, holder, premBg, premBgHolder)
        place(stage, ckHoleMask!!, 0f, 0f, mapW, mapH)
        ckRing = Cockpit.Ring(this, s, LIGHT, RED)
        place(stage, ckRing!!, 0f, 0f, mapW, mapH)
        ckLogo = Cockpit.Logo(this, asset("logo.png"), LIGHT, RED)
        place(stage, ckLogo!!, mapW / 2 - ckLogoL / 2, ckLogoY - ckLogoL / 2, ckLogoL, ckLogoL)
        ckGauge = Cockpit.Gauge(this, s)
        ckGauge!!.setTheme(LIGHT, RED, TEXT, MUTED)
        ckGauge!!.setUnit(useMph())
        place(stage, ckGauge!!, ckGx - ckD / 2, ckCy - ckD / 2, ckD, ckD)
        if (!carSpeed) ckGauge!!.setAlpha(0.35f)
        ckGauge!!.setOnClickListener { if (ckWide) ckSetWide(false, true) }   // el chico (vista Mapa) vuelve a Cabina
        // tocar el mapa redondo lo agranda (en la vista Mapa, tocarlo entra a «Explorar» como siempre)
        ckTap = View(this)
        place(stage, ckTap!!, ckMx - ckD / 2, ckCy - ckD / 2, ckD, ckD)
        ckTap!!.setOnClickListener { ckSetWide(true, true) }
        ckTap!!.setOnLongClickListener { showMapDiag(); true }
        stage.addView(ckMapUi, FrameLayout.LayoutParams(-1, -1))
        ckWide = prefs.getBoolean("ck_wide", false)
        ckApply(if (ckWide) 1f else 0f)
        ckFinish()
        if (centerPager != null) {
            centerPager!!.setDotsBottom((ckTabH * 0.62f + 10) * s)
            centerPager!!.setGate(object : CenterPager.Gate {
                override fun handles(dir: Int): Boolean {
                    if (centerPager == null || centerPager!!.childCount < 2) return true
                    if (dir > 0) return !ckWide        // Cabina → Mapa
                    if (ckWide) return true             // Mapa → Cabina
                    ckSetWide(true, false)              // Cabina → (hacia atrás) Video: entra con el mapa grande detrás
                    return false
                }

                override fun go(dir: Int) {
                    if (centerPager == null || centerPager!!.childCount < 2) ckSetWide(!ckWide, true)
                    else ckSetWide(dir > 0, true)
                }
            })
            centerPager!!.setVirtualDots(ckDots(), ckDotIndex())
        }
    }

    private fun ckDots(): Int = if (centerPager != null && centerPager!!.childCount > 1) 3 else 2
    private fun ckDotIndex(): Int = if (centerPager != null && centerPager!!.page() == 1) 2 else if (ckWide) 1 else 0

    /** El carrusel cambió de página: al volver del video hacia adelante (deslizar a la izquierda) se llega a Cabina. */
    private fun ckOnPage(p: Int) {
        if (ckHoleMask == null || centerPager == null) return
        if (p == 0 && centerPager!!.lastDir() > 0 && ckWide) ckSetWide(false, true)
        centerPager!!.setVirtualDots(ckDots(), ckDotIndex())
    }

    /** Cabina (0) → Mapa (1): el hueco, el aro, el centro del mapa, el velocímetro y el logo, cuadro a cuadro. */
    private fun ckApply(t: Float) {
        ckMorph = t
        val W = mapW
        val H = mapH
        val D = ckD
        val l = (ckMx - D / 2) * (1 - t)
        val tp = (ckCy - D / 2) * (1 - t)
        val rt = (ckMx + D / 2) + (W - ckMx - D / 2) * t
        val bt = (ckCy + D / 2) + (H - ckCy - D / 2) * t
        val rad = Math.min(rt - l, bt - tp) / 2
        if (ckHoleMask != null) ckHoleMask!!.setHole(l * s, tp * s, rt * s, bt * s, rad * s)
        if (ckRing != null) ckRing!!.set(l * s, tp * s, rt * s, bt * s, rad * s, 1 - t)
        if (liveMap != null) liveMap!!.setHoleFocus(l * s, tp * s, rt * s, bt * s)
        if (ckGauge != null) {
            // chico abajo a la izquierda, adentro de la curva de la píldora
            val small = H * 0.42f
            val sc = 1 + (small / D - 1) * t
            ckGauge!!.setScaleX(sc)
            ckGauge!!.setScaleY(sc)
            ckGauge!!.setTranslationY(H * 0.19f * t * s)
        }
        if (ckLogo != null) {
            val a = Math.max(0f, 1f - t * 1.7f)
            ckLogo!!.setAlpha(a)
            ckLogo!!.setScaleX(1 - 0.3f * t)
            ckLogo!!.setScaleY(1 - 0.3f * t)
            ckLogo!!.setVisibility(if (a <= 0.01f) View.INVISIBLE else View.VISIBLE)
        }
        if (ckMapUi != null) {
            val a = Math.max(0f, (t - 0.6f) / 0.4f)
            ckMapUi!!.setAlpha(a)
            ckMapUi!!.setVisibility(if (a <= 0.01f) View.GONE else View.VISIBLE)
        }
        if (ckTap != null) ckTap!!.setVisibility(if (t < 0.01f) View.VISIBLE else View.GONE)
        // en Cabina, tocar fuera del círculo no debe entrar a «Explorar» en el mapa escondido
        if (ckHoleMask != null) {
            ckHoleMask!!.setClickable(t < 0.5f)
            // en Mapa el hueco es toda la píldora: las curvas las tapa la máscara fija de encima
            ckHoleMask!!.setVisibility(if (t >= 0.999f) View.INVISIBLE else View.VISIBLE)
            ckHoleMask!!.setLive(t > 0.001f && t < 0.999f)
        }
    }

    /** Al terminar: la atribución del mapa adentro del círculo (Cabina) o abajo a la derecha (Mapa). */
    private fun ckFinish() {
        if (liveMap == null) return
        // Mapa: abajo, entre la pestaña y la curva derecha de la píldora
        // 2.41: con el mapa sin conexión la atribución es más ancha que el círculo y se cortaba: ahora tiene un ancho máximo
        if (ckWide) liveMap!!.setAttributionCentered(((mapW / 2 + ckTabW / 2) + (mapW - 80)) / 2 * s, (mapH - 24) * s,
            Math.max(60f, (mapW - 80) - (mapW / 2 + ckTabW / 2) - 16) * s)
        else liveMap!!.setAttributionCentered(ckMx * s, (ckCy + ckD * 0.33f) * s, ckD * 0.66f * s)
        liveMap!!.setZoomBias(if (ckWide) 0 else -1)
    }

    private fun ckSetWide(wide: Boolean, animate: Boolean) {
        if (ckHoleMask == null) return
        ckWide = wide
        prefs.edit().putBoolean("ck_wide", wide).apply()
        if (ckAnim != null) { ckAnim!!.cancel(); ckAnim = null }
        if (centerPager != null) centerPager!!.setVirtualDots(ckDots(), ckDotIndex())
        val from = ckMorph
        val to = if (wide) 1f else 0f
        if (!animate || from == to) { ckApply(to); ckFinish(); return }
        val a = android.animation.ValueAnimator.ofFloat(0f, 1f)
        a.setDuration(dur(420))
        a.setInterpolator(android.view.animation.DecelerateInterpolator(1.5f))
        a.addUpdateListener { va -> ckApply(from + (to - from) * (va.getAnimatedValue() as Float)) }
        a.addListener(object : android.animation.AnimatorListenerAdapter() {
            private var cancelled = false

            override fun onAnimationCancel(an: android.animation.Animator) { cancelled = true }

            override fun onAnimationEnd(an: android.animation.Animator) {
                if (cancelled) return
                ckApply(to)
                ckFinish()
                if (ckAnim === a) ckAnim = null
            }
        })
        ckAnim = a
        a.start()
    }

    /** Navegación con guía: la píldora pasa sola a la vista Mapa (también desde el video). */
    private fun cockpitShowMap() {
        if (ckHoleMask == null) return
        if (centerPager != null && centerPager!!.page() != 0) centerPager!!.setPage(0)
        if (!ckWide) ckSetWide(true, true)
    }

    /** Arriba al centro: la ciudad y, debajo, el estado del GPS o «Ir a…». A la derecha, centrar y zoom. */
    private fun buildCockpitMapTop(card: FrameLayout) {
        val box = FrameLayout(this)
        place(card, box, 0f, 0f, mapW, mapH)
        val blk = LinearLayout(this)
        blk.setGravity(Gravity.CENTER_VERTICAL)
        val pd = round(if (LIGHT) 0xF2FFFFFF.toInt() else 0xEB1B1C22.toInt(), 16f)
        pd.setStroke(Math.max(1, s.toInt()), if (LIGHT) 0x14000000 else 0x1AFFFFFF)
        blk.setBackground(pd)
        blk.setPadding((12 * s).toInt(), 0, (12 * s).toInt(), 0)
        faroPillIc = Faro.Icon(this, Faro.I_SEARCH, TEXT)
        blk.addView(faroPillIc, LinearLayout.LayoutParams((18 * s).toInt(), (18 * s).toInt()))
        val col = LinearLayout(this)
        col.setOrientation(LinearLayout.VERTICAL)
        col.setPadding((10 * s).toInt(), 0, 0, 0)
        ckCityTv = tv("Mapa", 15f, TEXT, true)
        col.addView(ckCityTv)
        faroPillTv = tv("", 11f, MUTED, false)
        faroPillTv!!.setPadding(0, (2 * s).toInt(), 0, 0)
        col.addView(faroPillTv)
        blk.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        val bw = Math.max(170f, Math.min(300f, mapW - 2 * mapH * 0.62f))
        place(box, blk, (mapW - bw) / 2, 12f, bw, 48f)
        blk.setOnClickListener {
            if (liveMap == null || !liveMap!!.hasFix()) { fixGps(); return@setOnClickListener }
            if (prefs.getString("nav_app", null) == "internal") openNavSearch() else openNavApp()
        }
        blk.setOnLongClickListener { pickFor("nav_app", "Navegación"); true }
        val btnBg = if (LIGHT) 0xF2FFFFFF.toInt() else 0xEB1B1C22.toInt()
        val bx = mapW - 30 - 40
        var by = mapH / 2 - 66
        val zoom = mapH >= 220
        if (!zoom) by = mapH / 2 - 20
        val loc = faroIconBtn(Faro.I_LOCATE, 40f, 19f, btnBg)
        place(box, loc, bx, by, 40f, 40f)
        loc.setOnClickListener { if (liveMap != null) liveMap!!.autoZoom() }
        val zc = LinearLayout(this)
        zc.setOrientation(LinearLayout.VERTICAL)
        val zd = round(btnBg, 12f)
        if (LIGHT) zd.setStroke(Math.max(1, s.toInt()), 0x14000000)
        zc.setBackground(zd)
        val zin = faroIconBtn(Faro.I_PLUS, 40f, 18f, 0)
        val zout = faroIconBtn(Faro.I_MINUS, 40f, 18f, 0)
        zc.addView(zin, LinearLayout.LayoutParams((40 * s).toInt(), (42 * s).toInt()))
        zc.addView(zout, LinearLayout.LayoutParams((40 * s).toInt(), (42 * s).toInt()))
        place(box, zc, bx, by + 48, 40f, 84f)
        zin.setOnClickListener { if (liveMap != null) liveMap!!.zoomBy(1) }
        zout.setOnClickListener { if (liveMap != null) liveMap!!.zoomBy(-1) }
        if (!zoom) zc.setVisibility(View.GONE)
        mapTagTv = tv("", 13f, TEXT, true)   // no se muestra: el estado del GPS va debajo de la ciudad
        navSearchBtn = null
        mapTagBox = box
    }

    /** Pestaña de abajo de la píldora: la hora, el clima y la fecha con el día. */
    private fun buildCockpitTab() {
        val tab = Cockpit.Tab(this, s, LIGHT, RED)
        val tx = mapX + mapW / 2 - ckTabW / 2
        val ty = mapY + mapH - ckTabH * 0.62f
        place(board!!, tab, tx, ty, ckTabW, ckTabH)
        val row = LinearLayout(this)
        row.setGravity(Gravity.CENTER)
        val fs = if (ckTabW >= 270) 14f else 12f
        timeTv = tv("", fs, TEXT, true)
        timeTv!!.setEllipsize(null)
        row.addView(timeTv)
        val wx = prefs.getBoolean("weather_on", true)
        if (wx) {
            row.addView(ckSep(), ckSepLp())
            ckWxIc = Faro.Icon(this, Faro.I_CLOUD, TEXT)
            row.addView(ckWxIc, LinearLayout.LayoutParams(((fs + 3) * s).toInt(), ((fs + 3) * s).toInt()))
            ckWxTv = tv("--°", fs, TEXT, false)
            ckWxTv!!.setPadding((5 * s).toInt(), 0, 0, 0)
            ckWxTv!!.setEllipsize(null)
            row.addView(ckWxTv)
            val wxTap = row   // tocar la pestaña abre el detalle del clima
            wxTap.setOnClickListener { showWeatherDetail() }
        }
        row.addView(ckSep(), ckSepLp())
        dateTv = tv("", fs, MUTED, false)
        dateTv!!.setEllipsize(null)
        row.addView(dateTv)
        place(tab, row, 0f, 2f, ckTabW, ckTabH - 2)
        ckClock = true
    }

    private fun ckSep(): View {
        val v = View(this)
        v.setBackgroundColor(if (LIGHT) 0x26000000 else 0x2EFFFFFF)
        return v
    }

    private fun ckSepLp(): LinearLayout.LayoutParams {
        val lp = LinearLayout.LayoutParams(Math.max(1, s.toInt()), (14 * s).toInt())
        lp.leftMargin = (10 * s).toInt()
        lp.rightMargin = lp.leftMargin
        return lp
    }

    private fun renderCockpitWx() {
        if (!(premium && Prem.cockpit())) return
        val n = weatherNow
        if (ckWxTv != null) {
            ckWxTv!!.setText(if (n != null) deg(n.temp) else "--°")
            ckWxIc!!.set(if (n != null) Faro.weatherIcon(n.code, n.day) else Faro.I_CLOUD)
        }
        if (ckCityTv != null) ckCityTv!!.setText(if (n != null && n.city != null && n.city!!.length > 0) n.city else I18n.t("Mapa"))
    }

    /**
     * Reproductor: la carátula redonda con el resplandor del acento a la izquierda; la canción y el artista, los minutos
     * con la línea de tiempo y abajo volumen −, anterior, reproducir (redondo, del color de acento), siguiente y
     * volumen +. El botón de arriba a la derecha abre la app de música (el puntito se enciende mientras suena).
     */
    private fun buildCockpitPlayer(x: Float, y: Float, w: Float, hh: Float) {
        val card = faroCard(x, y, w, hh)
        val p = 16f
        val d = Math.max(90f, Math.min(hh - 2 * p + 12, w * 0.36f))
        playerArt = PlayerArt(this, s, asset("ic/music_note.png"))
        playerArt!!.setDisc(if (LIGHT) 0xFFE3E5E9.toInt() else 0xFF2A2B32.toInt(), RED)
        place(card, playerArt!!, p - 8, (hh - d) / 2, d, d)
        val tx = p - 8 + d + 8
        val tw = w - tx - p
        // botón de la app de música (arriba a la derecha) con el puntito de «sonando»
        val app = FrameLayout(this)
        val ad = round(Cockpit.chip(LIGHT), 10f)
        if (LIGHT) ad.setStroke(Math.max(1, s.toInt()), 0x12000000)
        app.setBackground(ad)
        val ai = icon("music_note", 18f)
        ai.setColorFilter(TEXT)
        val alp = FrameLayout.LayoutParams((18 * s).toInt(), (18 * s).toInt())
        alp.gravity = Gravity.CENTER
        app.addView(ai, alp)
        place(card, app, w - p - 34, p - 2, 34f, 34f)
        ckDot = View(this)
        ckDot!!.setBackground(round(RED, 4f))
        place(card, ckDot!!, w - p - 34 + 26, p - 2 - 2, 9f, 9f)
        ckDot!!.setVisibility(View.INVISIBLE)
        app.setOnClickListener { openMusicApp() }
        app.setOnLongClickListener { pickFor("music_app", "Música"); true }
        val titH = 25 * FONT
        val artH = 18 * FONT
        val ctlH = 44f
        trackTv = tv("Nada sonando", 19f, TEXT, true)
        place(card, trackTv!!, tx, p, tw - 42, titH)
        artistTv = tv("Radio, Bluetooth o USB", 13f, MUTED, false)
        place(card, artistTv!!, tx, p + titH + 2, tw - 42, artH)
        sourceTv = tv("", 11f, SOFT, true)   // no se muestra (renderTrack lo llena)
        timePosTv = tv("", 11f, MUTED, false)   // no se muestra: los minutos van a los lados, arriba de la línea
        // los minutos arriba de la línea de tiempo (como la referencia)
        val ctlY = hh - p - ctlH + 4
        var lineY = ctlY - 12 - 10
        var minY = lineY - 16
        val topFree = p + titH + 2 + artH + 4
        if (minY < topFree) { minY = topFree; lineY = minY + 16 }
        cdPosTv = tv("", 11f, MUTED, false)
        place(card, cdPosTv!!, tx, minY, 60f, 14f)
        cdDurTv = tv("", 11f, MUTED, false)
        cdDurTv!!.setGravity(Gravity.RIGHT)
        place(card, cdDurTv!!, tx + tw - 60, minY, 60f, 14f)
        faroBar = Faro.Timeline(this, s, Faro.track(LIGHT), TEXT)
        place(card, faroBar!!, tx - 4, lineY - 4, tw + 8, 18f)
        // controles
        val cw = tw / 5f
        for (k in 0 until 5) {
            val cx = tx + cw * (k + 0.5f)
            if (k == 2) {
                val play = FrameLayout(this)
                play.setBackground(Cockpit.PlayBg(RED, LIGHT))
                playIc = ImageView(this)
                playIc!!.setImageBitmap(asset("ic/play_arrow.png"))
                playIc!!.setColorFilter(0xFFFFFFFF.toInt())
                val plp = FrameLayout.LayoutParams((24 * s).toInt(), (24 * s).toInt())
                plp.gravity = Gravity.CENTER
                play.addView(playIc, plp)
                place(card, play, cx - 26, ctlY - 4, 52f, 52f)
                play.setOnClickListener(mediaClick(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
            } else if (k == 1 || k == 3) {
                val b = faroIconBtn(if (k == 1) Faro.I_PREV else Faro.I_NEXT, 44f, 22f, 0)
                place(card, b, cx - 22, ctlY, 44f, 44f)
                b.setOnClickListener(mediaClick(if (k == 1) KeyEvent.KEYCODE_MEDIA_PREVIOUS else KeyEvent.KEYCODE_MEDIA_NEXT))
            } else {
                val dir = if (k == 0) -1 else 1
                val b = FrameLayout(this)
                b.setBackground(round(Cockpit.chip(LIGHT), 10f))
                val vi = Cockpit.Vol(this, TEXT, dir > 0)
                val vlp = FrameLayout.LayoutParams((22 * s).toInt(), (22 * s).toInt())
                vlp.gravity = Gravity.CENTER
                b.addView(vi, vlp)
                place(card, b, cx - 18, ctlY + 4, 36f, 36f)
                b.setOnClickListener { cardsVolume(dir) }
            }
        }
        card.setOnClickListener { openMusicApp() }
        card.setOnLongClickListener { showPlayerDiag(); true }
        renderTrack()
    }

    private fun buildCockpitMaint(x: Float, y: Float, w: Float, hh: Float) {
        val card = faroCard(x, y, w, hh)
        ckMaintBox = card
        ckMaintBoxW = w
        ckMaintBoxH = hh
        renderCockpitMaint()
    }

    private var ckMaintBoxW = 0f
    private var ckMaintBoxH = 0f

    /** «● PRÓXIMOS MANTENIMIENTOS» y los tres más cercanos con lo que falta para cada uno a la derecha. */
    private fun renderCockpitMaint() {
        val card = ckMaintBox ?: return
        card.removeAllViews()
        val w = ckMaintBoxW
        val hh = ckMaintBoxH
        val p = 16f
        val chip = LinearLayout(this)
        chip.setGravity(Gravity.CENTER_VERTICAL)
        chip.setBackground(round(Cockpit.chip(LIGHT), 14f))
        chip.setPadding((12 * s).toInt(), 0, (14 * s).toInt(), 0)
        val dot = View(this)
        dot.setBackground(round(RED, 4f))
        chip.addView(dot, LinearLayout.LayoutParams((8 * s).toInt(), (8 * s).toInt()))
        val ct = tv("", 12f, MUTED, false)
        ct.setText(I18n.t("Próximos mantenimientos").toUpperCase(I18n.loc))
        ct.setPadding((8 * s).toInt(), 0, 0, 0)
        chip.addView(ct)
        val clp = FrameLayout.LayoutParams(-2, (28 * s).toInt())
        clp.gravity = Gravity.TOP or Gravity.LEFT
        clp.leftMargin = (p * s).toInt()
        clp.topMargin = (p * s).toInt()
        card.addView(chip, clp)
        card.setOnClickListener { showSettings(C_MAINT) }
        val l = maint()
        val items = ArrayList<DoubleArray>()   // {lo que falta, índice} (índice -1 = aceite)
        if (oilOn()) items.add(doubleArrayOf(((oilNextKm() - odoKm()) / Math.max(1f, prefs.getFloat("oil_interval_km", 5000f))).toDouble(), -1.0))
        for (i in 0 until l.size) items.add(doubleArrayOf(taskFrac(l[i]), i.toDouble()))
        java.util.Collections.sort(items, java.util.Comparator { a, b -> java.lang.Double.compare(a[0], b[0]) })
        val y0 = p + 28 + 8
        val area = hh - y0 - p + 4
        if (items.isEmpty()) {
            val t1 = tv("Sin mantenimientos programados", 14f, TEXT, true)
            place(card, t1, p, y0 + area / 2 - 22 * FONT, w - 2 * p, 20 * FONT)
            val t2 = tv("Toca para agregar uno", 12f, RED, true)
            place(card, t2, p, y0 + area / 2 + 2, w - 2 * p, 16 * FONT)
            return
        }
        val rows = 3
        val rowH = area / rows
        val nameSize = Math.min(17f, Math.max(13f, rowH * 0.42f))
        for (k in 0 until Math.min(rows, items.size)) {
            val f = items[k][0]
            val idx = items[k][1].toInt()
            val name: String
            val left: String
            if (idx < 0) {
                val lk = oilNextKm() - odoKm()
                name = I18n.t("Cambio de aceite")
                left = if (Math.round(toUnit(lk)) <= 0) I18n.t("¡Ya toca!") else fmtDist(lk)
            } else {
                val o = l[idx]
                name = taskName(o)
                left = if (f <= 0) I18n.t("¡Ya toca!") else taskLeftText(o)
            }
            val uc = Faro.urgency(f, LIGHT)
            val row = FrameLayout(this)
            place(card, row, p - 4, y0 + k * rowH, w - 2 * p + 8, rowH)
            val b = View(this)
            b.setBackground(round(if (f < 0.15) uc else TEXT, 3f))
            place(row, b, 6f, rowH / 2 - 3, 6f, 6f)
            val lw = Math.min(140f, (w - 2 * p) * 0.42f)
            val nt = tv("", nameSize, TEXT, false)
            nt.setText(name)
            nt.setGravity(Gravity.CENTER_VERTICAL)
            place(row, nt, 22f, 0f, w - 2 * p + 8 - 22 - lw - 8, rowH)
            val lt = tv("", 12f, if (f < 0.15) uc else MUTED, f < 0.15)
            lt.setText(left)
            lt.setGravity(Gravity.CENTER_VERTICAL or Gravity.RIGHT)
            place(row, lt, w - 2 * p + 8 - lw - 6, 0f, lw, rowH)
            row.setOnClickListener { if (idx < 0) oilMenu() else taskMenu(idx) }
        }
    }

    // ───────────────────────── tema premium «Carbono» (2.33) ─────────────────────────
    // Horizontal: barra de arriba (Wi-Fi/Bluetooth, Android Auto y CarPlay, hora y fecha, Ajustes); barra de apps vertical
    // tipo píldora a la izquierda; tarjeta del vehículo (velocímetro grande, el carro y los dos mantenimientos más
    // cercanos); el mapa en su tarjeta con el reproductor y el clima flotando abajo. Vertical: el vehículo arriba (aro,
    // mantenimientos y carro en tres columnas), el mapa, reproductor + clima en una fila y la barra abajo. Reusa las
    // piezas de Faro (tarjeta, velocímetro, buscador del mapa, línea de tiempo, clima) con los colores de Carbono.

    private var cbTopH = 0f
    private var cbDockX = 0f
    private var cbDockY = 0f
    private var cbDockW = 0f
    private var cbDockH = 0f
    private var cbVX = 0f
    private var cbVY = 0f
    private var cbVW = 0f
    private var cbVH = 0f
    private var cbOvY = 0f
    private var cbOvH = 0f
    private var cbPlX = 0f
    private var cbPlW = 0f
    private var cbWxX = 0f
    private var cbWxW = 0f
    private var carbMaintBox: FrameLayout? = null
    /** Caja del tamaño del mapa donde flotan el reproductor y el clima de Carbono (solo mientras se arma). */
    private var carbOv: FrameLayout? = null
    private val carbOvViews: MutableList<View> = ArrayList()
    /** [0] mostrar, [1] esconder el reproductor y el clima de Carbono. */
    private var carbSetOpen: Array<Runnable?>? = null

    /** Tarjeta de Carbono dentro de la caja flotante del mapa (coordenadas del tablero). */
    private fun carbOvCard(x: Float, y: Float, w: Float, hh: Float): FrameLayout {
        if (carbOv == null) return faroCard(x, y, w, hh)
        val m = 8f
        val outer = FrameLayout(this)
        outer.setBackground(Faro.Card(LIGHT, 18 * s, m * s, s))
        place(carbOv!!, outer, x - mapX - m, y - mapY - m, w + 2 * m, hh + 2 * m)
        val inner = FrameLayout(this)
        place(outer, inner, m, m, w, hh)
        carbOvViews.add(outer)
        return inner
    }

    /**
     * Flechita sobre el reproductor y el clima de Carbono: los esconde hacia abajo para ver todo el mapa (como la de
     * Android Auto y CarPlay en los otros temas). Tocar o deslizar la flechita los muestra o esconde; deslizar el
     * reproductor hacia abajo también los esconde. Se recuerda («carb_ov_open»).
     */
    private fun buildCarbOvHandle() {
        val handle = FrameLayout(this)
        handle.setBackground(round(Faro.glass(LIGHT), 11f))
        val chev = icon("chevron_right", 18f)
        val clp = FrameLayout.LayoutParams((18 * s).toInt(), (18 * s).toInt())
        clp.gravity = Gravity.CENTER
        handle.addView(chev, clp)
        place(carbOv!!, handle, (mapW - 64) / 2, cbOvY - mapY - 32, 64f, 24f)
        val shift = (cbOvH + 14) * s
        val moving = ArrayList<View>(carbOvViews)
        moving.add(handle)
        val open0 = prefs.getBoolean("carb_ov_open", true)
        for (v in moving) v.setTranslationY(if (open0) 0f else shift)
        chev.setRotation(if (open0) 90f else -90f)
        // #68: lo que tapan abajo el reproductor, el clima y la flechita (abiertos / plegados), para el carro «Abajo»
        val coverOpen = (cbOvH + 12 + 32) * s
        val coverShut = coverOpen - shift
        if (liveMap != null) liveMap!!.setBottomCover(if (open0) coverOpen else coverShut)
        carbSetOpen = arrayOfNulls(2)
        for (k in 0 until 2) {
            val show = k == 0
            carbSetOpen!![k] = Runnable {
                prefs.edit().putBoolean("carb_ov_open", show).apply()
                for (v in moving) v.animate().translationY(if (show) 0f else shift).setDuration(220L)
                chev.animate().rotation(if (show) 90f else -90f).setDuration(220L)
                if (liveMap != null) liveMap!!.setBottomCover(if (show) coverOpen else coverShut)
            }
        }
        handle.setOnTouchListener(object : View.OnTouchListener {
            private var y0 = 0f

            override fun onTouch(v: View, e: MotionEvent): Boolean {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { y0 = e.getRawY(); return true }
                if (e.getActionMasked() != MotionEvent.ACTION_UP) return true
                val d = e.getRawY() - y0
                val isOpen = prefs.getBoolean("carb_ov_open", true)
                if (d < -12 * s) carbSetOpen!![0]!!.run()
                else if (d > 12 * s) carbSetOpen!![1]!!.run()
                else carbSetOpen!![if (isOpen) 1 else 0]!!.run()
                return true
            }
        })
    }

    private var carbMaintW = 0f
    private var carbMaintH = 0f
    /** Íconos de las horas del clima (Faro: 22 y 8 de aire; Carbono: más chicos para caber en la tarjeta flotante). */
    private var faroHrIc = 22f
    private var faroHrGap = 8f

    private fun carbMetrics() {
        val W0 = premW()
        val H = boardH
        val m = 12f
        premHeadH = 0f
        premWide = false
        cbTopH = 38f
        val top = 8 + cbTopH + 6
        val wx = prefs.getBoolean("weather_on", true)
        if (vertical) {
            premPillH = if (noDock) 0f else 66f
            cbDockX = m; cbDockW = W0 - 2 * m; cbDockH = premPillH; cbDockY = H - m - cbDockH
            dockTop = if (noDock) H else cbDockY
            cbVX = m; cbVY = top; cbVW = W0 - 2 * m; cbVH = if (shortVertical) 268f else 332f
            val bottom = if (noDock) H - m else cbDockY - m
            cbOvH = if (showPlayer || wx) (if (shortVertical) 126f else 134f) else 0f
            mapX = m; mapY = cbVY + cbVH + m; mapW = W0 - 2 * m
            mapH = Math.max(120f, bottom - mapY)
            cbOvY = mapY + mapH - 12 - cbOvH
            val gap = 10f
            val rowW = mapW - 24
            cbPlX = mapX + 12
            cbPlW = if (!wx) rowW else if (!showPlayer) 0f else (rowW - gap) * 0.58f
            cbWxX = cbPlX + (if (cbPlW > 0) cbPlW + gap else 0f)
            cbWxW = if (wx) mapX + 12 + rowW - cbWxX else 0f
        } else {
            premPillH = if (noDock) 0f else 62f
            // 2.42 (#91, carros con el volante a la derecha): la píldora de apps puede ir al borde derecho
            val dockR = !noDock && "right" == prefs.getString("carb_dock", "left")
            cbDockW = premPillH
            cbDockX = if (dockR) W0 - m - cbDockW else m
            cbVX = if (noDock || dockR) m else m + cbDockW + m
            cbVY = top
            cbVW = 392 + Math.min(110f, Math.max(0f, ex) / 4f)
            cbVH = H - m - top
            val n = Math.max(1, dockCount)
            cbDockH = Math.min(H - top - m, (n * 58 + 16).toFloat())
            cbDockY = top + (H - top - m - cbDockH) / 2
            dockTop = H
            mapX = cbVX + cbVW + m; mapY = top; mapW = (if (dockR) cbDockX - m else W0 - m) - mapX; mapH = H - m - top
            cbOvH = if (showPlayer || wx) 126f else 0f
            cbOvY = mapY + mapH - 12 - cbOvH
            val gap = 10f
            val rowW = mapW - 24
            cbPlX = mapX + 12
            cbPlW = if (!wx) rowW else if (!showPlayer) 0f else (rowW - gap) * 0.6f
            cbWxX = cbPlX + (if (cbPlW > 0) cbPlW + gap else 0f)
            cbWxW = if (wx) mapX + 12 + rowW - cbWxX else 0f
        }
        cardH = mapH; rowY = mapY; insL = 0f; insR = 0f
        carX = 16f; audX = 16f; audW = 248f
    }

    private fun buildCarbono() {
        premHeadViews.clear()
        faroGauge = null; faroBar = null; faroWxIc = null; faroMaintBox = null; faroPillTv = null; faroPillIc = null
        carbMaintBox = null
        carbSetOpen = null
        buildCarbTop()
        // en claro, el área del mapa con la misma sombra que las tarjetas (el mapa la tapa por dentro)
        if (LIGHT) {
            val sh = View(this)
            sh.setBackground(Faro.Card(true, 22 * s, 8 * s, s))
            place(board!!, sh, mapX - 8, mapY - 8, mapW + 16, mapH + 16)
        }
        buildAaCard()
        buildCarbVehicle()
        // el reproductor y el clima flotan sobre el mapa dentro de una caja del tamaño del mapa: al esconderlos bajan y
        // quedan recortados por su borde (la caja no toma toques: el mapa sigue respondiendo)
        carbOv = FrameLayout(this)
        place(board!!, carbOv!!, mapX, mapY, mapW, mapH)
        carbOvViews.clear()
        if (cbPlW > 0) buildCarbPlayer(cbPlX, cbOvY, cbPlW, cbOvH)
        else { trackTv = null; artistTv = null; sourceTv = null; timePosTv = null; playerArt = null; playIc = null }
        if (cbWxW > 0) buildCarbWeather(cbWxX, cbOvY, cbWxW, cbOvH)
        else { faroWxIc = null; panelWx = null }
        if (cbOvH > 0) buildCarbOvHandle()
        carbOvLive = carbOv
        carbOv = null
        if (carbOvLive != null && ((centerPager != null && centerPager!!.page() == 1) || (liveMap != null && liveMap!!.isExploring()))) {
            carbOvLive!!.setAlpha(0f)
            carbOvLive!!.setVisibility(View.INVISIBLE)
        }
        if (!noDock) buildCarbDock()
        updateOilBadge()
    }

    /** Píldora de Android Auto o CarPlay para la barra de arriba (el nombre de la app elegida, chiquito, debajo). */
    private fun carbProj(ic: String, title: String, accent: Boolean): LinearLayout {
        val b = LinearLayout(this)
        b.setGravity(Gravity.CENTER_VERTICAL)
        val d = round(Faro.tile(LIGHT), cbTopH / 2)
        d.setStroke(Math.max(1, s.toInt()), if (LIGHT) 0x14000000 else 0x14FFFFFF)
        b.setBackground(d)
        b.setPadding((12 * s).toInt(), 0, (14 * s).toInt(), 0)
        val pic = icon(ic, 20f)
        pic.setColorFilter(if (accent) RED else TEXT)
        b.addView(pic, LinearLayout.LayoutParams((20 * s).toInt(), (20 * s).toInt()))
        val col = LinearLayout(this)
        col.setOrientation(LinearLayout.VERTICAL)
        col.setPadding((9 * s).toInt(), 0, 0, 0)
        val t = tv(title, 13f, TEXT, true)
        col.addView(t)
        val sub = tv("", 10f, MUTED, false)
        sub.setPadding(0, (2 * s).toInt(), 0, 0)
        sub.setMaxWidth((118 * s).toInt())
        col.addView(sub)
        b.addView(col, LinearLayout.LayoutParams(-2, -2))
        b.setTag(sub)
        return b
    }

    /** Barra de arriba: Wi-Fi y Bluetooth, Android Auto y CarPlay a la izquierda; la hora y la fecha y Ajustes a la derecha. */
    private fun buildCarbTop() {
        val W0 = premW()
        val x = 12f
        val w = W0 - 24
        val y = 8f
        topSpeedTv = null; topOilTv = null; topIconName = null; weatherBox = null
        topNavPill = null; topNavIc = null; topNavDistTv = null
        greetTv = tv("", 13f, MUTED, false)   // no se muestra (el reloj lo actualiza)
        val left = LinearLayout(this)
        left.setGravity(Gravity.CENTER_VERTICAL)
        wifiIc = null
        btIc = null
        if (prefs.getBoolean("status_icons", true)) {
            wifiIc = statusIcon(left, "wifi", Runnable { toggleWifi() },
                Runnable { openSettingsPage(Settings.ACTION_WIFI_SETTINGS, Runnable { openSystemSettings() }) })
            btIc = statusIcon(left, "bluetooth", Runnable { toggleBt() },
                Runnable {
                    if (clwBt) openSlot(1)
                    else openSettingsPage(Settings.ACTION_BLUETOOTH_SETTINGS, Runnable { openSlot(1) })
                })
        }
        place(board!!, left, x, y, w * 0.3f, cbTopH)
        // Android Auto y CarPlay: siempre a la vista en la barra, centrados sobre la tarjeta del vehículo en horizontal
        val proj = LinearLayout(this)
        proj.setGravity(if (vertical) Gravity.LEFT or Gravity.CENTER_VERTICAL else Gravity.CENTER)
        val cm = prefs.getString("conn_buttons", "both")
        aaBtnTv = null; aaSubTv = null; cpSubTv = null
        if (cm == "both" || cm == "aa") {
            val aa = carbProj("navigation", "Android Auto", true)
            aaBtnTv = aa.getTag() as TextView
            aaSubTv = aaBtnTv
            val lp = LinearLayout.LayoutParams(-2, (cbTopH * s).toInt())
            proj.addView(aa, lp)
            aa.setOnClickListener { openAndroidAuto() }
            aa.setOnLongClickListener { chooseConnection(null); true }
        }
        if (cm == "both" || cm == "cp") {
            val cp = carbProj("phone_iphone", "CarPlay", false)
            cpSubTv = cp.getTag() as TextView
            val lp = LinearLayout.LayoutParams(-2, (cbTopH * s).toInt())
            lp.leftMargin = (8 * s).toInt()
            proj.addView(cp, lp)
            cp.setOnClickListener { openCarPlay() }
            cp.setOnLongClickListener { pickFor("carplay", "CarPlay"); true }
        }
        val icEnd = x + left.getChildCount() * 36 + 8
        if (vertical) place(board!!, proj, icEnd, y, w * 0.64f - icEnd, cbTopH)
        else {
            val px0 = Math.max(cbVX, icEnd)
            val px1 = cbVX + cbVW
            place(board!!, proj, px0, y, px1 - px0, cbTopH)
        }

        val right = LinearLayout(this)
        right.setGravity(Gravity.RIGHT or Gravity.CENTER_VERTICAL)
        addCarData(right)
        timeTv = tv("", 20f, TEXT, true)
        right.addView(timeTv)
        dateTv = tv("", 13f, MUTED, false)
        dateTv!!.setPadding((10 * s).toInt(), 0, (4 * s).toInt(), 0)
        right.addView(dateTv)
        premTopRow = right
        if (noDock) {
            val apps = faroIconBtn(Faro.I_APPS, 34f, 16f, Faro.tile(LIGHT))
            val alp = LinearLayout.LayoutParams((34 * s).toInt(), (34 * s).toInt())
            alp.leftMargin = (10 * s).toInt()
            right.addView(apps, alp)
            apps.setOnClickListener { openDrawer() }
        }
        val gear = circleIcon("settings", 34f, 18f, 0)
        val gd = round(Faro.tile(LIGHT), 17f)
        gd.setStroke(Math.max(1, s.toInt()), if (LIGHT) 0x14000000 else 0x14FFFFFF)
        gear.setBackground(gd)
        val glp = LinearLayout.LayoutParams((34 * s).toInt(), (34 * s).toInt())
        glp.leftMargin = (10 * s).toInt()
        right.addView(gear, glp)
        gear.setOnClickListener { openSettings() }
        place(board!!, right, x + w * 0.36f, y, w * 0.64f, cbTopH)
    }

    /**
     * Tarjeta del vehículo. Horizontal: el velocímetro a la izquierda y el carro grande a la derecha, con los dos
     * mantenimientos más cercanos abajo a todo el ancho. Vertical: velocímetro, mantenimientos uno sobre otro y el carro.
     */
    private fun buildCarbVehicle() {
        val w = cbVW
        val hh = cbVH
        val inP = 16f
        val card = faroCard(cbVX, cbVY, w, hh)
        carTv = tv(carName(), 13f, MUTED, true)   // no se muestra
        chipTv = null
        oilValTv = null; oilBar = null; oilBarBg = null; oilLblTv = null; oilIc = null
        carGauge = null; mapGauge = null; faroGauge = null
        val col = Carbono.car(prefs.getString("carb_car", "silver")!!)
        // el carro «sale» de la tarjeta: su parte de atrás queda cortada por el borde de arriba
        val CUT = 0.2f
        val speedH = if (carSpeed) 84f else 0f
        val mh: Float
        val mx: Float
        val my: Float
        val mw: Float
        val sx: Float
        val sy: Float
        val sw: Float
        val cw: Float
        var chF: Float
        val carCx: Float
        val stack: Boolean
        if (vertical) {
            // izquierda: velocidad arriba y los dos mantenimientos abajo; derecha: el carro
            chF = (hh - 6) / (1 - CUT)
            cw = chF * Carbono.CAR_ASPECT
            val colW = cw + 2 * inP
            carCx = w - colW / 2
            var mh2 = Math.min(124f, hh * 0.42f)
            var my2 = hh - inP - mh2
            mx = inP
            mw = w - colW - inP
            if (!carSpeed) { mh2 = hh - 2 * inP; my2 = inP }
            mh = mh2
            my = my2
            sx = inP; sy = inP; sw = mw
            stack = false
        } else {
            mh = Math.max(98f, Math.min(116f, hh * 0.21f))
            my = hh - inP - mh; mx = inP; mw = w - 2 * inP
            sy = my - 10 - speedH; sx = inP + 4; sw = w - 2 * inP
            val vis = sy - 4
            chF = vis / (1 - CUT)
            cw = Math.min(w * 0.66f, chF * Carbono.CAR_ASPECT)
            chF = cw / Carbono.CAR_ASPECT
            carCx = w / 2
            stack = false
        }
        val car = Carbono.Car(this, col, LIGHT)
        val vw = cw * (1 + 2 * Carbono.SH_X * 0.75f)
        val vh = chF * (1 + 2 * Carbono.SH_Y * 0.75f)
        val top = -chF * CUT
        place(card, car, carCx - vw / 2, top - (vh - chF) / 2, vw, vh)
        car.setOnClickListener { showSettings(C_VEHICLE) }
        car.setOnLongClickListener { chooseCarbCar(); true }
        // velocímetro digital: «Velocidad» (y el GPS/OBD) y el número grande con su unidad
        if (carSpeed) {
            val lab = LinearLayout(this)
            lab.setGravity(Gravity.CENTER_VERTICAL)
            lab.addView(tv("Velocidad", 14f, MUTED, false))
            gpsDot = View(this)
            gpsDot!!.setBackground(round(MUTED, 4f))
            val dlp = LinearLayout.LayoutParams((7 * s).toInt(), (7 * s).toInt())
            dlp.leftMargin = (12 * s).toInt()
            lab.addView(gpsDot, dlp)
            gpsTv = tv("GPS", 11f, MUTED, false)
            gpsTv!!.setPadding((5 * s).toInt(), 0, 0, 0)
            lab.addView(gpsTv)
            place(card, lab, sx, sy, sw, 20f)
            val num = LinearLayout(this)
            num.setGravity(Gravity.BOTTOM)
            speedTv = tv("0", 58f, TEXT, false)
            speedTv!!.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL))
            speedTv!!.setIncludeFontPadding(false)
            num.addView(speedTv)
            val unit = tv(if (useMph()) "mph" else "km/h", 17f, MUTED, false)
            unit.setPadding((8 * s).toInt(), 0, 0, (8 * s).toInt())
            num.addView(unit)
            place(card, num, sx - 3, sy + 22, sw, 62f)
            // revoluciones del escáner a la derecha de la velocidad (Ajustes → «Revoluciones junto al velocímetro»);
            // solo si queda ancho para no pisar el número (con 3 cifras y la unidad ocupa ~150)
            if (sw >= 270) {
                carbRpm = Carbono.Rpm(this, s, TEXT, MUTED, LIGHT)
                place(card, carbRpm!!, sx + sw - 104, sy + 2, 100f, 82f)
                showRpm()
            }
        } else {
            speedTv = tv("0", 12f, TEXT, true)   // no se muestra
            gpsDot = View(this)
            gpsTv = tv("GPS", 11f, MUTED, false)
        }
        carbMaintBox = FrameLayout(this)
        carbMaintW = mw; carbMaintH = mh
        carbMaintBox!!.setTag(if (stack) "v" else "h")
        place(card, carbMaintBox!!, mx, my, mw, mh)
        renderCarbMaint()
    }

    /** Elegir el color del carro de Carbono (presión larga sobre el carro o Ajustes → Personalización). */
    private fun chooseCarbCar() {
        val cols = Carbono.CAR_COLORS
        val names = Array<CharSequence>(cols.size) { i -> I18n.t(Carbono.CAR_NAMES[i]) }
        val sel = indexOfMax(cols, Carbono.car(prefs.getString("carb_car", "silver")!!))
        TB(this, dlg()).raw()
            .setTitle(I18n.t("Color del carro"))
            .setSingleChoiceItems(names, sel, object : DialogInterface.OnClickListener {
                override fun onClick(d: DialogInterface?, which: Int) {
                    d!!.dismiss()
                    prefs.edit().putString("carb_car", cols[which]).apply()
                    rebuild()
                    if (settingsView != null) showSettings(settingsCat)
                }
            })
            .show()
    }

    /** Los dos mantenimientos más cercanos (aceite + los de Ajustes → Mantenimientos), del más urgente al siguiente. */
    private fun renderCarbMaint() {
        if (carbMaintBox == null) return
        carbMaintBox!!.removeAllViews()
        val l = maint()
        val items = ArrayList<DoubleArray>()   // {lo que falta, índice} (índice -1 = aceite)
        if (oilOn()) items.add(doubleArrayOf(((oilNextKm() - odoKm()) / Math.max(1f, prefs.getFloat("oil_interval_km", 5000f))).toDouble(), -1.0))
        for (i in 0 until l.size) items.add(doubleArrayOf(taskFrac(l[i]), i.toDouble()))
        java.util.Collections.sort(items, java.util.Comparator { a, b -> java.lang.Double.compare(a[0], b[0]) })
        val stack = "v" == carbMaintBox!!.getTag()
        val gap = 10f
        val cw = if (stack) carbMaintW else (carbMaintW - gap) / 2
        val ch = if (stack) (carbMaintH - gap) / 2 else carbMaintH
        for (k in 0 until 2) {
            val x = if (stack) 0f else k * (cw + gap)
            val y = if (stack) k * (ch + gap) else 0f
            if (k >= items.size) {
                // sin mantenimiento (o solo uno): una tarjeta para agregar
                val e = carbInset()
                val col = LinearLayout(this)
                col.setOrientation(LinearLayout.VERTICAL)
                col.setGravity(Gravity.CENTER)
                val t1 = tv(if (k == 0) "Sin mantenimientos programados" else "Próximo mantenimiento", 12f, MUTED, false)
                t1.setGravity(Gravity.CENTER)
                t1.setSingleLine(false)
                t1.setMaxLines(2)
                col.addView(t1, LinearLayout.LayoutParams(-1, -2))
                val t2 = tv("Toca para agregar uno", 12f, RED, true)
                t2.setGravity(Gravity.CENTER)
                t2.setPadding(0, (6 * s).toInt(), 0, 0)
                col.addView(t2, LinearLayout.LayoutParams(-1, -2))
                place(e, col, 8f, 0f, cw - 16, ch)
                place(carbMaintBox!!, e, x, y, cw, ch)
                e.setOnClickListener { showSettings(C_MAINT) }
                continue
            }
            val f = items[k][0]
            val idx = items[k][1].toInt()
            val name: String
            val left: String
            val ic: String
            if (idx < 0) {
                val lk = oilNextKm() - odoKm()
                name = I18n.t("Cambio de aceite")
                left = if (Math.round(toUnit(lk)) <= 0) I18n.t("¡Ya toca!") else fmtDist(lk)
                ic = "water_drop"
            } else {
                val o = l[idx]
                name = taskName(o)
                left = if (f <= 0) I18n.t("¡Ya toca!") else taskLeftText(o)
                ic = taskIcon(o)
            }
            val uc = Faro.urgency(f, LIGHT)
            val c = carbInset()
            val p = 12f
            val iv = icon(ic, 20f)
            iv.setColorFilter(TEXT)
            iv.setAlpha(0.9f)
            place(c, iv, p, p, 20f, 20f)
            val dot = View(this)
            dot.setBackground(round(uc, 4f))
            place(c, dot, cw - p - 8, p + 6, 8f, 8f)
            val nt = tv(name, 14f, TEXT, true)
            nt.setSingleLine(false)
            nt.setMaxLines(if (ch >= 100) 2 else 1)
            val ny = p + 20 + 8
            val nh = if (ch >= 100) 36f else 18f
            place(c, nt, p, ny, cw - 2 * p, nh)
            val lt = tv(left, 12f, if (f < 0.15) uc else MUTED, f < 0.15)
            place(c, lt, p, ch - p - 8 - 16, cw - 2 * p, 16f)
            // barra de lo que falta (llena = recién hecho; vacía = ya toca)
            val bg = View(this)
            bg.setBackground(round(Faro.track(LIGHT), 2f))
            place(c, bg, p, ch - p - 4, cw - 2 * p, 4f)
            val fg = View(this)
            fg.setBackground(round(uc, 2f))
            val fr = Math.max(0.04, Math.min(1.0, f)).toFloat()
            place(c, fg, p, ch - p - 4, (cw - 2 * p) * fr, 4f)
            place(carbMaintBox!!, c, x, y, cw, ch)
            c.setOnClickListener { if (idx < 0) oilMenu() else taskMenu(idx) }
        }
    }

    /** Recuadro interior de Carbono (mantenimientos): un poco más claro que la tarjeta, con borde fino. */
    private fun carbInset(): FrameLayout {
        val f = FrameLayout(this)
        val d = round(Carbono.inset(LIGHT), 16f)
        d.setStroke(Math.max(1, s.toInt()), Carbono.insetEdge(LIGHT))
        f.setBackground(d)
        return f
    }

    /**
     * Reproductor (flota sobre el mapa en horizontal): carátula, canción y artista arriba; anterior, reproducir y
     * siguiente con la línea de tiempo abajo. Deslizar a los lados cambia de canción; presión larga = diagnóstico.
     */
    private fun buildCarbPlayer(x: Float, y: Float, w: Float, hh: Float) {
        val card = carbOvCard(x, y, w, hh)
        val p = 12f
        val asz = Math.min(56f, hh * 0.46f)
        playerArt = PlayerArt(this, s, asset("ic/music_note.png"))
        playerArt!!.setTile(if (LIGHT) 0x14000000 else 0x1FFFFFFF)
        place(card, playerArt!!, p, p, asz, asz)
        val tx = p + asz + 12
        val tw = w - tx - p
        trackTv = tv("Nada sonando", 15f, TEXT, true)
        place(card, trackTv!!, tx, p + asz / 2 - 19, tw, 19f)
        artistTv = tv("Radio, Bluetooth o USB", 12f, MUTED, false)
        place(card, artistTv!!, tx, p + asz / 2 + 3, tw, 16f)
        sourceTv = tv("", 10f, MUTED, true)   // no se muestra: no hay espacio para la fuente
        val cy = p + asz + (hh - p - asz) / 2
        val prev = faroIconBtn(Faro.I_PREV, 38f, 20f, 0)
        val next = faroIconBtn(Faro.I_NEXT, 38f, 20f, 0)
        val play = FrameLayout(this)
        val pd = GradientDrawable()
        pd.setShape(GradientDrawable.OVAL)
        pd.setColor(if (LIGHT) 0xFF1C1E23.toInt() else 0xFFF2F3F5.toInt())
        play.setBackground(pd)
        playIc = ImageView(this)
        playIc!!.setImageBitmap(asset("ic/play_arrow.png"))
        playIc!!.setColorFilter(if (LIGHT) 0xFFFFFFFF.toInt() else 0xFF15171B.toInt())
        val plp = FrameLayout.LayoutParams((24 * s).toInt(), (24 * s).toInt())
        plp.gravity = Gravity.CENTER
        play.addView(playIc, plp)
        place(card, prev, p - 4, cy - 19, 38f, 38f)
        place(card, play, p + 36, cy - 20, 40f, 40f)
        place(card, next, p + 80, cy - 19, 38f, 38f)
        val tlX = p + 128
        val tlW = w - tlX - p
        timePosTv = tv("", 11f, MUTED, false)
        timePosTv!!.setGravity(Gravity.RIGHT)
        place(card, timePosTv!!, tlX, cy - 17, tlW, 14f)
        faroBar = Faro.Timeline(this, s, Faro.track(LIGHT), TEXT)
        place(card, faroBar!!, tlX - 5, cy - 1, tlW + 10, 18f)
        if (tlW < 60) { timePosTv!!.setVisibility(View.GONE); faroBar!!.setVisibility(View.GONE) }
        val goPrev = mediaClick(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        val goNext = mediaClick(KeyEvent.KEYCODE_MEDIA_NEXT)
        prev.setOnClickListener(goPrev)
        play.setOnClickListener(mediaClick(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        next.setOnClickListener(goNext)
        card.setOnTouchListener(object : View.OnTouchListener {
            private var x0t = 0f
            private var y0t = 0f

            override fun onTouch(v: View, e: MotionEvent): Boolean {
                if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { x0t = e.getX(); y0t = e.getY(); return false }
                if (e.getActionMasked() != MotionEvent.ACTION_UP) return false
                val dx = e.getX() - x0t
                val dy = e.getY() - y0t
                if (dy > 40 * s && dy > 2 * Math.abs(dx) && carbSetOpen != null) {
                    val c = MotionEvent.obtain(e)
                    c.setAction(MotionEvent.ACTION_CANCEL)
                    v.onTouchEvent(c)
                    c.recycle()
                    carbSetOpen!![1]!!.run()
                    return true
                }
                if (Math.abs(dx) < 50 * s || Math.abs(dx) < 2 * Math.abs(dy)) return false
                val c = MotionEvent.obtain(e)
                c.setAction(MotionEvent.ACTION_CANCEL)
                v.onTouchEvent(c)
                c.recycle()
                (if (dx < 0) goNext else goPrev).onClick(v)
                return true
            }
        })
        card.setOnLongClickListener { showPlayerDiag(); true }
        card.setOnClickListener { openMusicApp() }
        renderTrack()
    }

    /** Clima compacto: ciudad y máx/mín arriba, temperatura con su ícono y estado, y las próximas horas abajo. */
    private fun buildCarbWeather(x: Float, y: Float, w: Float, hh: Float) {
        val card = carbOvCard(x, y, w, hh)
        val m = 12f
        val city = tv("Clima", 12f, MUTED, true)
        faroCityTv = city
        place(card, city, m, 10f, w * 0.6f - m, 16f)
        val hilo = tv("", 11f, MUTED, false)
        faroHiLoTv = hilo
        hilo.gravity = Gravity.RIGHT
        place(card, hilo, w * 0.5f, 11f, w * 0.5f - m, 15f)
        val temp = tv("--°", 32f, TEXT, false)
        faroTempTv = temp
        temp.typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        place(card, temp, m - 2, 28f, Math.min(90f, w * 0.42f), 38f)
        val isz = 26f
        val wic = Faro.Icon(this, Faro.I_CLOUD, TEXT)
        faroWxIc = wic
        wic.setStroke(1.35f)
        val ix = m + Math.min(84f, w * 0.40f)
        place(card, wic, ix, 33f, isz, isz)
        val desc = tv("", 12f, TEXT, false)
        faroDescTv = desc
        place(card, desc, ix + isz + 8, 39f, Math.max(10f, w - (ix + isz + 8) - m), 16f)
        // lluvia y humedad no caben: van ocultas (renderFaroWx las sigue llenando)
        val hidden = LinearLayout(this)
        hidden.visibility = View.GONE
        val rainBox = LinearLayout(this)
        faroRainBox = rainBox
        val rain = tv("", 11f, MUTED, false)
        faroRainTv = rain
        rainBox.addView(rain)
        val humBox = LinearLayout(this)
        faroHumBox = humBox
        val hum = tv("", 11f, MUTED, false)
        faroHumTv = hum
        humBox.addView(hum)
        hidden.addView(rainBox)
        hidden.addView(humBox)
        card.addView(hidden)
        val hy = 66f
        val hours = LinearLayout(this)
        faroHours = hours
        hours.orientation = LinearLayout.HORIZONTAL
        faroHoursW = w - 2 * m + 8
        place(card, hours, m - 4, hy, faroHoursW, Math.max(30f, hh - hy - 6))
        card.setOnClickListener { showWeatherDetail() }
        faroHrIc = 16f; faroHrGap = 3f
        renderFaroWx()
    }

    /**
     * Barra de apps tipo píldora: vertical a la izquierda en horizontal y abajo en vertical. Si no caben todas, se
     * desliza (hacia abajo o hacia los lados).
     */
    private fun buildCarbDock() {
        val n = dockCount
        val isz = prefs!!.getInt("dock_icon_size", 1)
        val ik = if (isz == 0) 0.86f else if (isz >= 2) 1.12f else 1f   // 2.36: Muy grande y Enorme = Grande aquí
        val vert = !vertical
        val thick = premPillH
        val item = if (vert) 58f else Math.max(60f, Math.min(84f, (cbDockW - 16) / Math.max(1, n)))
        val bg = View(this)
        bg.setBackground(Faro.Card(LIGHT, thick / 2 * s, 8 * s, s))
        place(board!!, bg, cbDockX - 8, cbDockY - 8, cbDockW + 16, cbDockH + 16)
        val list = LinearLayout(this)
        list.orientation = if (vert) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        list.gravity = Gravity.CENTER
        var tsz = Math.min(thick - 16, item - 12) * ik
        tsz = Math.min(tsz, thick - 8)
        val appStyle = "apps" == prefs!!.getString("dock_style", "circle")
        for (i in 0 until n) {
            val idx = i
            val t = dockTarget(i)
            val appIc: Drawable? = if (t.startsWith("app:")) appIcon(t.substring(4)) else if (appStyle) fnAppIcon(t.substring(3)) else null
            val b = FrameLayout(this)
            val inner: View
            if (appIc != null) {
                val iv = ImageView(this)
                iv.setImageDrawable(appIc)
                iv.scaleType = ImageView.ScaleType.FIT_CENTER
                inner = iv
            } else {
                val id = if (t.startsWith("fn:")) t.substring(3) else dockDefault(i)
                val tile = FrameLayout(this)
                val g: View
                val gs: Float
                if ("apps" == id) { g = Faro.Icon(this, Faro.I_APPS, Faro.pillIcon(LIGHT)); gs = tsz * 0.52f }
                else {
                    val iv = icon(dockFn(id)[2], tsz * 0.54f)
                    iv.setColorFilter(Faro.pillIcon(LIGHT))
                    g = iv
                    gs = tsz * 0.54f
                }
                val glp = FrameLayout.LayoutParams((gs * s).toInt(), (gs * s).toInt())
                glp.gravity = Gravity.CENTER
                tile.addView(g, glp)
                inner = tile
            }
            val lp = FrameLayout.LayoutParams((tsz * s).toInt(), (tsz * s).toInt())
            lp.gravity = Gravity.CENTER
            b.addView(inner, lp)
            list.addView(b, if (vert) LinearLayout.LayoutParams((thick * s).toInt(), (item * s).toInt())
                else LinearLayout.LayoutParams((item * s).toInt(), (thick * s).toInt()))
            b.setOnClickListener { runDock(idx) }
            b.setOnLongClickListener { dockMenu(idx, null); true }
        }
        val content = n * item
        val pad = 8f
        if (vert) {
            val sv = android.widget.ScrollView(this)
            sv.isVerticalScrollBarEnabled = false
            sv.overScrollMode = View.OVER_SCROLL_NEVER
            sv.isFillViewport = true
            sv.addView(list, FrameLayout.LayoutParams(-1, -2))
            place(board!!, sv, cbDockX, cbDockY + pad, cbDockW, cbDockH - 2 * pad)
            if (content <= cbDockH - 2 * pad) list.setMinimumHeight(((cbDockH - 2 * pad) * s).toInt())
        } else {
            val sv = android.widget.HorizontalScrollView(this)
            sv.isHorizontalScrollBarEnabled = false
            sv.overScrollMode = View.OVER_SCROLL_NEVER
            sv.isFillViewport = true
            sv.addView(list, FrameLayout.LayoutParams(-2, -1))
            place(board!!, sv, cbDockX + pad, cbDockY, cbDockW - 2 * pad, cbDockH)
            if (content <= cbDockW - 2 * pad) list.setMinimumWidth(((cbDockW - 2 * pad) * s).toInt())
        }
    }

    /** Barra de arriba: saludo (o la hora con «Solo mapa»), íconos, «Solo mapa» y Ajustes. */
    private fun buildPremiumTop() {
        val W0 = premW()
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        val greet = tv("", 16f, SOFT, false)
        greetTv = greet
        greet.setOnClickListener { openSettings() }
        if (mapOnly || Prem.cob()) {
            // sin cabecera: la hora y la fecha vuelven a la barra de arriba, como en el inicio de siempre
            // (Cobalto no tiene hora grande: siempre va aquí)
            row.isBaselineAligned = true
            row.gravity = Gravity.NO_GRAVITY
            val time = tv("", 30f, TEXT, true)
            timeTv = time
            val date = tv("", 14f, RED, true)
            dateTv = date
            date.setPadding((12 * s).toInt(), 0, 0, 0)
            row.addView(time)
            row.addView(date)
            if (vertical) date.visibility = View.GONE
        } else row.addView(greet)
        topSpeedTv = null   // con «Solo mapa» la velocidad va en el velocímetro del mapa
        topOilTv = null
        topIconName = null
        if (mapOnly && oilHome) {
            val oil = tv("", 13f, TEXT, true)
            topOilTv = oil
            oil.setBackground(glass(12f))
            oil.setPadding((10 * s).toInt(), (4 * s).toInt(), (12 * s).toInt(), (4 * s).toInt())
            setTopIcon("water_drop")
            oil.setCompoundDrawablePadding((6 * s).toInt())
            val olp = LinearLayout.LayoutParams(-2, -2)
            olp.leftMargin = (14 * s).toInt()
            row.addView(oil, olp)
            oil.setOnClickListener { badgeMenu() }
        }
        val pill = LinearLayout(this)
        pill.gravity = Gravity.CENTER_VERTICAL
        pill.setBackground(glass(14f))
        pill.setPadding((8 * s).toInt(), (4 * s).toInt(), (11 * s).toInt(), (4 * s).toInt())
        val pIcBox = FrameLayout(this)
        pIcBox.setBackground(round(RED, 8f))
        val mane = Nav.ManeuverView(this)
        topNavIc = mane
        pIcBox.addView(mane, FrameLayout.LayoutParams(-1, -1))
        pill.addView(pIcBox, LinearLayout.LayoutParams((22 * s).toInt(), (22 * s).toInt()))
        val dist = tv("", 13f, TEXT, true)
        topNavDistTv = dist
        dist.setPadding((7 * s).toInt(), 0, 0, 0)
        pill.addView(dist)
        val plp = LinearLayout.LayoutParams(-2, -2)
        plp.leftMargin = (12 * s).toInt()
        plp.gravity = Gravity.CENTER_VERTICAL
        pill.visibility = View.GONE
        pill.setOnClickListener { openNavMenu() }
        topNavPill = pill
        row.addView(pill, plp)
        placeWrap(board!!, row, 24f, if (mapOnly) 10f else 20f)
        premTopRow = row

        val right = LinearLayout(this)
        right.gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
        wifiIc = null
        btIc = null
        addCarData(right)
        if (prefs!!.getBoolean("status_icons", true)) {
            val st = LinearLayout(this)
            st.gravity = Gravity.CENTER_VERTICAL
            st.setPadding(0, 0, (4 * s).toInt(), 0)
            wifiIc = statusIcon(st, "wifi", Runnable { toggleWifi() },
                Runnable { openSettingsPage(Settings.ACTION_WIFI_SETTINGS, Runnable { openSystemSettings() }) })
            btIc = statusIcon(st, "bluetooth", Runnable { toggleBt() },
                Runnable {
                    if (clwBt) openSlot(1)
                    else openSettingsPage(Settings.ACTION_BLUETOOTH_SETTINGS, Runnable { openSlot(1) })
                })
            right.addView(st)
        }
        // el clima de arriba solo con «Solo mapa» (con la cabecera ya tiene su tarjeta)
        weatherBox = null
        if (mapOnly) {
            val wb = LinearLayout(this)
            weatherBox = wb
            wb.gravity = Gravity.CENTER_VERTICAL
            val wic = icon("cloud", 20f)
            weatherIc = wic
            wb.addView(wic, LinearLayout.LayoutParams((20 * s).toInt(), (20 * s).toInt()))
            val wt = tv("", 15f, TEXT, true)
            weatherTv = wt
            wt.setPadding((6 * s).toInt(), 0, 0, 0)
            wb.addView(wt)
            val wc = tv("", 13f, MUTED, false)
            weatherCityTv = wc
            wc.setPadding((6 * s).toInt(), 0, (8 * s).toInt(), 0)
            wb.addView(wc)
            if (vertical) wc.visibility = View.GONE
            wb.visibility = View.GONE
            wb.setOnClickListener { showWeatherDetail() }
            right.addView(wb)
        }
        var bx = W0 - 60   // Ajustes; a su izquierda «Solo mapa» y, sin barra, Apps
        val gear = circleIcon("settings", 40f, 22f, 0)
        gear.setBackground(glass(20f))
        place(board!!, gear, bx, 12f, 40f, 40f)
        gear.setOnClickListener { openSettings() }
        if (!Prem.cob()) {
            bx -= 50
            val tg = FrameLayout(this)
            tg.setBackground(glass(20f))
            val cr = Aurora.Corners(this, ICON, 2.2f * s)
            cr.inward = mapOnly
            tg.addView(cr, FrameLayout.LayoutParams(-1, -1))
            place(board!!, tg, bx, 12f, 40f, 40f)
            tg.setOnClickListener { toggleMapOnly() }
        }
        if (noDock) {
            bx -= 50
            val appsBtn = circleIcon("apps", 40f, 22f, 0)
            appsBtn.setBackground(glass(20f))
            place(board!!, appsBtn, bx, 12f, 40f, 40f)
            appsBtn.setOnClickListener { openDrawer() }
        }
        place(board!!, right, bx - 10 - 560, 16f, 560f, 32f)
    }

    /** Con «Solo mapa» no hay tarjetas: la velocidad y el GPS se siguen calculando (para la de arriba) sin mostrarse. */
    private fun premiumDetached() {
        speedTv = tv("0", 12f, TEXT, true)
        gpsTv = tv("", 10f, MUTED, false)
        gpsDot = View(this)
        carTv = null
        oilValTv = null; oilBar = null; oilBarBg = null; oilLblTv = null; oilIc = null
        trackTv = null; artistTv = null; sourceTv = null; timePosTv = null; playerArt = null; playIc = null
        updateOilBadge()
    }

    /** Cabecera: hora grande con la fecha en el acento, y las tarjetas de música, vehículo y clima. */
    private fun buildPremiumHeader() {
        premHeadViews.clear()
        val cw = premW() - 32
        val y = premHeadY
        val gap = 12f
        val wxOn = prefs!!.getBoolean("weather_on", true)
        val k = if (wxOn) 3 else 2
        val time = tv("", if (vertical) 54f else 56f, TEXT, true)
        timeTv = time
        val date = tv("", 17f, RED, true)
        dateTv = date
        date.setPadding((2 * s).toInt(), (6 * s).toInt(), 0, 0)
        val clock = LinearLayout(this)
        clock.orientation = LinearLayout.VERTICAL
        clock.gravity = Gravity.CENTER_VERTICAL or Gravity.LEFT
        clock.addView(time)
        clock.addView(date)
        premHeadViews.add(clock)
        var wy: Float
        var wh: Float
        var wW: Float
        var wx0: Float
        if (premWide) {
            // columna izquierda: la hora, la música a lo ancho y debajo el vehículo y el clima
            val colW = premColW
            val bottom = dockTop - (if (noDock) 16 else 12)
            val wy0 = y + 96
            val rowH = (bottom - wy0 - gap) / 2
            place(board!!, clock, 24f, y, colW - 8, 88f)
            buildPremMusic(16f, wy0, colW, rowH)
            val hw = if (wxOn) (colW - gap) / 2 else colW
            buildPremCar(16f, wy0 + rowH + gap, hw, rowH)
            if (wxOn) buildPremWeather(16 + hw + gap, wy0 + rowH + gap, hw, rowH)
            return
        }
        if (vertical) {
            place(board!!, clock, 24f, y, cw - 16, 92f)
            wy = y + 100
            wh = if (shortVertical) 150f else 172f
            wW = (cw - (k - 1) * gap) / k
            wx0 = 16f
        } else {
            wh = premHeadH
            wW = Math.min(240f, 188 + Math.max(0f, ex) / 6f)
            if (k == 2) wW = Math.min(260f, wW + 30)
            wx0 = 16 + cw - k * wW - (k - 1) * gap
            wy = y
            place(board!!, clock, 24f, y, wx0 - 24 - gap, wh)
        }
        var x = wx0
        buildPremMusic(x, wy, wW, wh)
        x += wW + gap
        buildPremCar(x, wy, wW, wh)
        x += wW + gap
        if (wxOn) buildPremWeather(x, wy, wW, wh)
    }

    private fun buildPremMusic(x: Float, y: Float, w: Float, hh: Float) {
        val card = FrameLayout(this)
        card.setBackground(glass(18f))
        place(board!!, card, x, y, w, hh)
        premHeadViews.add(card)
        val m = 14f
        placeWrap(card, tv("Música", 11f, MUTED, true), m, 12f)
        val src = tv("", 10f, RED, true)
        sourceTv = src
        src.gravity = Gravity.RIGHT
        src.setPadding(0, 0, (4 * s).toInt(), 0)
        place(card, src, w * 0.38f, 12f, w * 0.62f - m + 4, 16f)
        // horizontal: carátula un poco más chica para dejar aire entre la línea de tiempo y los botones
        val A = if (vertical) Math.min(hh * 0.46f, w * 0.36f) else Math.min(hh * 0.39f, w * 0.34f)
        val ay = if (vertical) 32f else 30f
        val art = PlayerArt(this, s, asset("ic/music_note.png"))
        playerArt = art
        // carátula cuadrada con esquinas redondas y el avance alrededor con la misma forma (como la referencia)
        art.setSquare(if (LIGHT) 0x1F000000 else 0x2EFFFFFF.toInt(), if (LIGHT) 0x14000000 else 0x1AFFFFFF)
        place(card, art, m, ay, A, A)
        val tx = m + A + 10
        val tw = w - tx - m + 2
        val track = tv("Nada sonando", 14f, TEXT, true)
        trackTv = track
        place(card, track, tx, ay + A * 0.5f - 21, tw, 20f)
        val artist = tv("Radio, Bluetooth o USB", 11f, MUTED, false)
        artistTv = artist
        place(card, artist, tx, ay + A * 0.5f + 3, tw, 16f)
        timePosTv = tv("", 10f, MUTED, false)   // no se muestra: el avance va en el anillo de la carátula
        val rowTop = ay + A + (if (vertical) 2 else 10)
        val rowH = hh - rowTop - (if (vertical) 6 else 8)
        val ps = Math.min(40f, rowH)
        val bs = ps
        val cx = w / 2
        val ry = rowTop + (rowH - ps) / 2
        val sp = Math.min(14f, (w - 3 * ps) / 4)
        val prev = circleIcon("skip_previous", bs, bs * 0.58f, 0)
        val next = circleIcon("skip_next", bs, bs * 0.58f, 0)
        prev.setBackground(round(Prem.soft(LIGHT), bs / 2))
        next.setBackground(round(Prem.soft(LIGHT), bs / 2))
        val play = circleIcon("play_arrow", ps, ps * 0.52f, RED)
        place(card, prev, cx - ps / 2 - sp - bs, ry, bs, bs)
        place(card, play, cx - ps / 2, ry, ps, ps)
        place(card, next, cx + ps / 2 + sp, ry, bs, bs)
        playIc = play.getChildAt(0) as ImageView
        val goPrev = mediaClick(KeyEvent.KEYCODE_MEDIA_PREVIOUS)
        val goNext = mediaClick(KeyEvent.KEYCODE_MEDIA_NEXT)
        prev.setOnClickListener(goPrev)
        play.setOnClickListener(mediaClick(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        next.setOnClickListener(goNext)
        // deslizar sobre la tarjeta: ← siguiente canción, → anterior (igual que el reproductor de siempre)
        card.setOnTouchListener(object : View.OnTouchListener {
            private var x0 = 0f
            private var y0 = 0f

            override fun onTouch(v: View, e: MotionEvent): Boolean {
                if (e.actionMasked == MotionEvent.ACTION_DOWN) { x0 = e.x; y0 = e.y; return false }
                if (e.actionMasked != MotionEvent.ACTION_UP) return false
                val dx = e.x - x0
                val dy = e.y - y0
                if (Math.abs(dx) < 50 * s || Math.abs(dx) < 2 * Math.abs(dy)) return false
                val c = MotionEvent.obtain(e)
                c.action = MotionEvent.ACTION_CANCEL
                v.onTouchEvent(c)
                c.recycle()
                (if (dx < 0) goNext else goPrev).onClick(v)
                return true
            }
        })
        card.setOnLongClickListener { showPlayerDiag(); true }
        card.setOnClickListener { openMusicApp() }
        renderTrack()
    }

    private fun buildPremCar(x: Float, y: Float, w: Float, hh: Float) {
        val card = FrameLayout(this)
        card.setBackground(glass(18f))
        place(board!!, card, x, y, w, hh)
        premHeadViews.add(card)
        val m = 14f
        // velocímetro elegido en Pantalla de inicio: digital (número) o analógico / mixto (el aro de StradaOS)
        val speedo = if (carSpeed) prefs!!.getInt("speedo", 0) else 0
        val stripH = 34f
        val stripY = hh - stripH - 8
        val car = tv(carName(), 11f, MUTED, true)
        carTv = car
        val g = LinearLayout(this)
        g.gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
        val dot = View(this)
        gpsDot = dot
        dot.setBackground(round(MUTED, 4f))
        g.addView(dot, LinearLayout.LayoutParams((7 * s).toInt(), (7 * s).toInt()))
        val gps = tv("GPS", 10f, MUTED, false)
        gpsTv = gps
        gps.setPadding((5 * s).toInt(), 0, 0, 0)
        g.addView(gps)
        val sv = LinearLayout(this)
        sv.isBaselineAligned = true
        val speed = tv("0", if (oilHome) 44f else 54f, TEXT, true)
        speedTv = speed
        val unit = tv(if (useMph()) "mph" else "km/h", 13f, MUTED, false)
        unit.setPadding((6 * s).toInt(), 0, 0, 0)
        sv.addView(speed)
        sv.addView(unit)
        carGauge = null
        if (speedo > 0) {
            // el aro ocupa la tarjeta (sin el nombre, que no cabría); el GPS queda como un punto en la esquina
            val gb = if (oilHome) stripY - 2 else hh - 6
            val gauge = Gauge(this, s)
            carGauge = gauge
            gauge.setColors(RED, TEXT, SOFT)
            gauge.setUnit(useMph())
            gauge.setNumber(speedo == 2)
            gauge.setCompact(true)
            place(card, gauge, 6f, 6f, w - 12, gb - 6)
            gps.visibility = View.GONE
            place(card, g, w - 22, 12f, 12f, 12f)
        } else {
            place(card, car, m, 12f, w - 2 * m - 70, 16f)
            place(card, g, w - m - 100, 12f, 100f, 16f)
            if (oilHome) placeWrap(card, sv, m, 34 + Math.max(0f, (stripY - 34 - 50) / 2))
            else placeWrap(card, sv, m, 34 + Math.max(0f, (hh - 34 - 64) / 2))
        }
        if (!carSpeed) {
            // carros sin GPS: la foto del vehículo (o su ícono) en lugar de la velocidad
            sv.visibility = View.GONE
            g.visibility = View.GONE
            val photo = CarPhoto.load(this)
            val pw = w - 2 * m + 8
            val ph = hh - 34 - 10
            if (photo != null) {
                val iv = ImageView(this)
                var cut = false
                try { cut = CarPhoto.hasTransparency(photo) } catch (ignored: Throwable) { }
                if (cut) iv.setImageBitmap(photo)
                else iv.setImageBitmap(CarPhoto.cardCrop(photo, (pw * s).toInt(), (ph * s).toInt(), 12 * s))
                iv.scaleType = ImageView.ScaleType.FIT_CENTER
                place(card, iv, m - 4, 34f, pw, ph)
            } else {
                val ic = icon("directions_car", 56f)
                ic.alpha = 0.4f
                place(card, ic, (w - 56) / 2, 34 + (ph - 56) / 2, 56f, 56f)
            }
        }
        if (oilHome) premOilStrip(card, m - 4, stripY, w - 2 * m + 8, stripH)
        else { oilValTv = null; oilBar = null; oilBarBg = null; oilLblTv = null; oilIc = null }
        card.setOnClickListener {
            if (oilHome) badgeMenu() else showSettings(C_VEHICLE)
        }
    }

    /** Mantenimiento más próximo dentro de la tarjeta del vehículo: ícono, nombre, lo que falta y la barra. */
    private fun premOilStrip(card: FrameLayout, x: Float, y: Float, w: Float, h: Float) {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setBackground(round(Prem.soft(LIGHT), 11f))
        col.setPadding((9 * s).toInt(), (5 * s).toInt(), (9 * s).toInt(), (6 * s).toInt())
        val row = LinearLayout(this)
        row.gravity = Gravity.CENTER_VERTICAL
        val ic = icon("water_drop", 13f)
        ic.alpha = 0.75f
        row.addView(ic, LinearLayout.LayoutParams((13 * s).toInt(), (13 * s).toInt()))
        val t = tv("Aceite", 11f, MUTED, false)
        t.setPadding((5 * s).toInt(), 0, (5 * s).toInt(), 0)
        row.addView(t, LinearLayout.LayoutParams(0, -2, 1f))
        oilLblTv = t
        oilIc = ic
        val value = tv("", 12f, TEXT, true)
        oilValTv = value
        row.addView(value, LinearLayout.LayoutParams(-2, -2))
        col.addView(row, LinearLayout.LayoutParams(-1, 0, 1f))
        val bar = FrameLayout(this)
        oilBarBg = bar
        bar.setBackground(round(if (LIGHT) 0x1F000000 else 0x29FFFFFF.toInt(), 2f))
        val fill = View(this)
        oilBar = fill
        bar.addView(fill, FrameLayout.LayoutParams(0, -1))
        val blp = LinearLayout.LayoutParams(-1, (3 * s).toInt())
        blp.topMargin = (3 * s).toInt()
        col.addView(bar, blp)
        place(card, col, x, y, w, h)
        col.setOnClickListener { badgeMenu() }
        updateOilBadge()
    }

    private fun buildPremWeather(x: Float, y: Float, w: Float, hh: Float) {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.gravity = Gravity.CENTER_HORIZONTAL
        card.setBackground(glass(18f))
        card.setPadding((10 * s).toInt(), (12 * s).toInt(), (10 * s).toInt(), (8 * s).toInt())
        place(board!!, card, x, y, w, hh)
        premHeadViews.add(card)
        val wl = tv("Clima", 11f, MUTED, true)
        wl.gravity = Gravity.CENTER_HORIZONTAL
        card.addView(wl)
        val isz = if (hh >= 170) 46f else 40f
        val wic = icon("cloud", isz)
        panelWxIc = wic
        val ilp = LinearLayout.LayoutParams((isz * s).toInt(), (isz * s).toInt())
        ilp.topMargin = ((if (hh >= 170) 10 else 6) * s).toInt()
        card.addView(wic, ilp)
        val temp = tv("--°", if (hh >= 170) 30f else 26f, TEXT, true)
        panelWxTemp = temp
        temp.setPadding(0, (4 * s).toInt(), 0, 0)
        temp.gravity = Gravity.CENTER_HORIZONTAL
        card.addView(temp)
        val desc = tv("Clima", 12f, TEXT, false)
        panelWxDesc = desc
        desc.setPadding(0, (4 * s).toInt(), 0, 0)
        desc.gravity = Gravity.CENTER_HORIZONTAL
        card.addView(desc)
        val hilo = tv("", 11f, MUTED, false)
        panelWxHiLo = hilo
        hilo.setPadding(0, (3 * s).toInt(), 0, 0)
        hilo.gravity = Gravity.CENTER_HORIZONTAL
        card.addView(hilo)
        panelWxHours = null
        panelWx = card
        card.setOnClickListener { showWeatherDetail() }
        showPanelWeather()
    }

    /** Barra de apps tipo píldora, centrada, con los íconos sin círculos (mismos botones y menús que la barra normal). */
    private fun buildPremiumDock() {
        val n = dockCount
        val isz = prefs!!.getInt("dock_icon_size", 1)
        val ik = if (isz == 0) 0.82f else if (isz >= 2) 1.2f else 1f   // 2.36: Muy grande y Enorme = Grande aquí
        val W0 = premW()
        val avail = W0 - 32
        val pillH = premPillH
        val itemW = Math.min(if (vertical) 80f else 84f, (avail - 24) / n)
        val pillW = itemW * n + 24
        val px = (W0 - pillW) / 2
        val py = dockTop
        val bg = View(this)
        val d = round(Prem.pill(LIGHT), pillH / 2)
        d.setStroke(Math.max(1, s.toInt()), Prem.pillEdge(LIGHT))
        bg.setBackground(d)
        place(board!!, bg, px, py, pillW, pillH)
        val ic = Math.min(itemW - 18, 30 * ik)
        val appStyle = "apps" == prefs!!.getString("dock_style", "circle")
        for (i in 0 until n) {
            val idx = i
            val t = dockTarget(i)
            val appIc: Drawable? = if (t.startsWith("app:")) appIcon(t.substring(4)) else if (appStyle) fnAppIcon(t.substring(3)) else null
            val b = FrameLayout(this)
            val iv: ImageView
            var sz = ic
            if (appIc != null) {
                iv = ImageView(this)
                iv.setImageDrawable(appIc)
                iv.scaleType = ImageView.ScaleType.FIT_CENTER
                sz = Math.min(itemW - 14, ic * 1.18f)
            } else {
                val id = if (t.startsWith("fn:")) t.substring(3) else dockDefault(i)
                iv = icon(dockFn(id)[2], ic)
                iv.setColorFilter(Prem.pillIcon(LIGHT))
            }
            val lp = FrameLayout.LayoutParams((sz * s).toInt(), (sz * s).toInt())
            lp.gravity = Gravity.CENTER
            b.addView(iv, lp)
            place(board!!, b, px + 12 + itemW * i, py, itemW, pillH)
            b.setOnClickListener { runDock(idx) }
            b.setOnLongClickListener { dockMenu(idx, null); true }
        }
    }

    // ── galería premium en Personalización ──

    /** id del tema premium o null para quitarlo. */
    private fun applyPremium(idIn: String?) {
        val id = if (idIn != null && !Prem.known(idIn)) null else idIn
        val e = prefs!!.edit()
        if (id != null) e.putString("premium_theme", id) else e.remove("premium_theme")
        e.apply()
        rebuild()
        showSettings(C_STYLE)
        if (id != null) toast(I18n.t("Tema aplicado:") + " " + I18n.t(Prem.name(id)))
        else toast("Tema premium quitado")
    }

    /** Temas premium (2.42): en cuadrícula, 2 por fila (3 con la vista vertical, que es alta), una miniatura por tema. */
    private fun premiumGallery(body: LinearLayout, portrait: Boolean) {
        val note = tv(if (Canal.PLAY) "Aurora y Cobalto son gratis. Los demás se compran una sola vez en Google Play. Todas las funciones de StradaOS siguen siendo gratis."
            else if (Prem.bundle()) "Aurora y Cobalto son gratis. Los demás se desbloquean con una donación de 5 USD, o 8 USD por dos temas. Todas las funciones de StradaOS siguen siendo gratis."
            else "Aurora y Cobalto son gratis. Los demás se desbloquean con una donación. Todas las funciones de StradaOS siguen siendo gratis.", 12f, MUTED, false)
        multiLine(note)
        note.setPadding((6 * s).toInt(), 0, (6 * s).toInt(), (10 * s).toInt())
        body.addView(note)
        val perRow = if (portrait) 3 else 2
        val gap = 12f
        var rowL: LinearLayout? = null
        for (k in 0 until Prem.IDS.size) {
            if (k % perRow == 0) {
                val row = LinearLayout(this)
                rowL = row
                row.orientation = LinearLayout.HORIZONTAL
                val rlp = LinearLayout.LayoutParams(-1, -2)
                rlp.bottomMargin = (gap * s).toInt()
                body.addView(row, rlp)
            }
            val clp = LinearLayout.LayoutParams(0, -1, 1f)
            if (k % perRow != perRow - 1) clp.rightMargin = (gap * s).toInt()
            rowL!!.addView(premiumCell(portrait, Prem.IDS[k]), clp)
        }
        // la última fila incompleta: celdas vacías para que las tarjetas no se estiren
        val rest = Prem.IDS.size % perRow
        if (rest > 0 && rowL != null) for (k in rest until perRow) {
            // alto MATCH_PARENT como las tarjetas: si una celda de la fila tiene alto fijo, LinearLayout toma ese alto
            // para toda la fila (1 px) y la última tarjeta queda cortada (2.46: Mirage Glass quedó sola en la fila 4)
            val clp = LinearLayout.LayoutParams(0, -1, 1f)
            if (k != perRow - 1) clp.rightMargin = (gap * s).toInt()
            rowL!!.addView(View(this), clp)
        }
        if (Canal.PLAY) {
            val rs = tv("Restaurar compras de Google Play", 13f, RED, true)
            rs.gravity = Gravity.CENTER
            rs.setPadding((8 * s).toInt(), (6 * s).toInt(), (8 * s).toInt(), (12 * s).toInt())
            rs.setOnClickListener { playRestore() }
            body.addView(rs, LinearLayout.LayoutParams(-1, -2))
        }
    }

    private fun premiumThumb(id: String, portrait: Boolean, light: Boolean, sel: Boolean): View {
        if (Cobalto.ID == id) { val t = Cobalto.Thumb(this, s, portrait, light); t.selected = sel; return t }
        if (Faro.ID == id) { val t = Faro.Thumb(this, s, portrait, light); t.selected = sel; return t }
        if (Carbono.ID == id) { val t = Carbono.Thumb(this, s, portrait, light); t.selected = sel; return t }
        if (Cards.ID == id) { val t = Cards.Thumb(this, s, portrait, light); t.selected = sel; return t }
        if (Cockpit.ID == id) { val t = Cockpit.Thumb(this, s, portrait, light); t.selected = sel; return t }
        if (Mirage.ID == id) { val t = Mirage.Thumb(this, s, portrait, light); t.selected = sel; return t }
        val t = Aurora.Thumb(this, s, portrait, light); t.selected = sel; return t
    }

    /** Una tarjeta de tema premium: la miniatura en el modo de la pantalla (con su selector Oscuro | Claro), el nombre,
     *  la descripción corta («Ver más» la abre completa) y el botón. */
    private fun premiumCell(portrait: Boolean, id: String): View {
        val unlocked = premiumUnlocked(id)
        val inUse = premiumActive() && id == prefs!!.getString("premium_theme", null)
        val free = Prem.free(id)
        val cell = LinearLayout(this)
        cell.orientation = LinearLayout.VERTICAL
        cell.setBackground(round(if (inUse) RED_DARK else CARD, 16f))
        val cp = (9 * s).toInt()
        cell.setPadding(cp, cp, cp, (11 * s).toInt())
        val flip = styleFlip.contains(id)
        val light = if (flip) !LIGHT else LIGHT
        val tb = FrameLayout(this)
        tb.addView(premiumThumb(id, portrait, light, inUse && !flip), FrameLayout.LayoutParams(-1, -2))
        // selector chiquito para ver el otro modo (el tema sigue el modo claro u oscuro de Apariencia)
        val chip = LinearLayout(this)
        chip.setBackground(round(0xAA000000.toInt(), 12f))
        val c2 = (2 * s).toInt()
        chip.setPadding(c2, c2, c2, c2)
        for (i in 0 until 2) {
            val on = (i == 1) == light
            val o = tv(if (i == 0) "Oscuro" else "Claro", 10.5f, if (on) Color.WHITE else 0xFFDDDDDD.toInt(), on)
            o.setText(o.text.toString() + " ")
            o.ellipsize = null
            o.setPadding((8 * s).toInt(), (3 * s).toInt(), (6 * s).toInt(), (3 * s).toInt())
            if (on) o.setBackground(round(RED, 10f))
            chip.addView(o)
        }
        chip.setOnClickListener {
            if (!styleFlip.remove(id)) styleFlip.add(id)
            showSettings(C_STYLE)
        }
        val chlp = FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.RIGHT)
        chlp.rightMargin = (6 * s).toInt()
        chlp.bottomMargin = (6 * s).toInt()
        tb.addView(chip, chlp)
        cell.addView(tb, LinearLayout.LayoutParams(-1, -2))
        val nameRow = LinearLayout(this)
        nameRow.gravity = Gravity.CENTER_VERTICAL
        nameRow.setPadding((2 * s).toInt(), (9 * s).toInt(), (2 * s).toInt(), 0)
        val nm = tv(Prem.name(id), 15f, TEXT, true)
        nameRow.addView(nm, LinearLayout.LayoutParams(0, -2, 1f))
        val badge = tv(if (inUse) "En uso" else if (free) "Gratis" else "Premium", 11f, if (inUse) 0xFFFFFFFF.toInt() else RED, true)
        badge.setBackground(if (inUse) round(RED, 10f) else round(RED_DARK, 10f))
        badge.setPadding((8 * s).toInt(), (2 * s).toInt(), (8 * s).toInt(), (2 * s).toInt())
        nameRow.addView(badge)
        cell.addView(nameRow)
        val ds = tv(Prem.desc(id), 11.5f, MUTED, false)
        ds.setSingleLine(false)
        ds.setMaxLines(2)
        ds.ellipsize = TextUtils.TruncateAt.END
        ds.setLineSpacing(2 * s, 1f)
        ds.setPadding((2 * s).toInt(), (4 * s).toInt(), (2 * s).toInt(), 0)
        cell.addView(ds)
        val br = LinearLayout(this)
        br.gravity = Gravity.CENTER_VERTICAL
        br.setPadding(0, (9 * s).toInt(), 0, 0)
        val btn = tv(if (!unlocked) "Desbloquear" else if (inUse) "Quitar" else "Aplicar", 13f, if (inUse) TEXT else 0xFFFFFFFF.toInt(), true)
        btn.setText(btn.text.toString() + " ")   // en negrita la última letra se recortaba
        btn.ellipsize = null
        btn.gravity = Gravity.CENTER
        btn.setBackground(round(if (inUse) BTN else RED, 16f))
        btn.setPadding((15 * s).toInt(), (7 * s).toInt(), (15 * s).toInt(), (7 * s).toInt())
        br.addView(btn)
        val more = tv("Ver más", 12f, SOFT, false)
        more.setPadding((12 * s).toInt(), (8 * s).toInt(), (8 * s).toInt(), (8 * s).toInt())
        br.addView(more)
        cell.addView(br)
        val act = View.OnClickListener { if (!unlocked) unlockDialog(id) else applyPremium(if (inUse) null else id) }
        btn.setOnClickListener(act)
        if (!inUse) cell.setOnClickListener(act)
        more.setOnClickListener {
            TB(this@Main, dlg()).raw()
                .setTitle(I18n.t(Prem.name(id)))
                .setMessage(I18n.t(Prem.desc(id)) + "\n\n" + I18n.t("Sigue el modo claro u oscuro de Apariencia."))
                .setPositiveButton(I18n.t("Cerrar"), null)
                .show()
        }
        if (packageName.endsWith(".debug") && !free) {
            // solo en StradaOS Prueba: probar el desbloqueo de verdad (con el ID y el código de esta pantalla)
            val t = prefs!!.getBoolean("lic_test", false)
            val tt = tv(if (t) "Prueba: volver a aplicar sin código" else "Prueba: desbloquear como en la versión normal", 11f, RED, true)
            multiLine(tt)
            tt.setPadding((2 * s).toInt(), (6 * s).toInt(), 0, 0)
            cell.addView(tt)
            tt.setOnClickListener {
                prefs!!.edit().putBoolean("lic_test", !t).apply()
                showSettings(C_STYLE)
            }
        }
        return cell
    }

    // ── Desbloqueo con donación (Fase 3, 2.27): ID de la pantalla → donación en Ko-fi → código STRD-XXXX-XXXX ──

    private fun unlockDialog(id: String) {
        if (Canal.PLAY) { playUnlock(id); return }
        val du = Updates.donateUrl(this)
        val url = if (du.startsWith("https://ko-fi.com/")) du else "https://ko-fi.com/stradaos"
        val box = LinearLayout(this)
        box.gravity = Gravity.CENTER_VERTICAL
        val pad = (20 * s).toInt()
        box.setPadding(pad, pad, pad, (6 * s).toInt())
        val dm = resources.displayMetrics
        val narrow = dm.widthPixels < dm.heightPixels
        box.orientation = if (narrow) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        val qr = ImageView(this)
        qr.setImageBitmap(qrBitmap(url, (170 * s).toInt()))
        box.addView(qr, LinearLayout.LayoutParams((170 * s).toInt(), (170 * s).toInt()))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(if (narrow) 0 else (20 * s).toInt(), if (narrow) (14 * s).toInt() else 0, 0, 0)
        val pack = Prem.bundle()   // con dos o más temas de pago: 8 USD por dos
        val m1 = tv(I18n.t(if (pack) "1. Dona en Ko-fi 5 USD por un tema o 8 USD por dos: escanea el código con tu celular o entra a {}."
            else "1. Dona 5 USD en Ko-fi: escanea el código con tu celular o entra a {}.").replace("{}", url.replace("https://", "")), 13f, SOFT, false)
        multiLine(m1)
        col.addView(m1)
        val m2 = tv(if (pack) "2. En el mensaje de la donación escribe el ID de esta pantalla y qué temas quieres:"
            else "2. En el mensaje de la donación escribe el ID de esta pantalla:", 13f, SOFT, false)
        multiLine(m2)
        m2.setPadding(0, (10 * s).toInt(), 0, (4 * s).toInt())
        col.addView(m2)
        val idv = tv("", 24f, RED, true)
        idv.setText(Lic.shown(this))
        idv.setPadding(0, 0, 0, (4 * s).toInt())
        col.addView(idv)
        val m3 = tv("3. Te enviamos un código STRD-XXXX-XXXX, casi siempre el mismo día. Escríbelo en «Tengo un código».", 13f, SOFT, false)
        multiLine(m3)
        m3.setPadding(0, (6 * s).toInt(), 0, 0)
        col.addView(m3)
        val m4 = tv("El tema queda en esta pantalla. Si cambias de radio o la restableces, escríbenos con el ID nuevo y te enviamos otro código sin costo.", 11f, MUTED, false)
        multiLine(m4)
        m4.setPadding(0, (10 * s).toInt(), 0, 0)
        col.addView(m4)
        box.addView(col, if (narrow) LinearLayout.LayoutParams(-1, -2) else LinearLayout.LayoutParams(0, -2, 1f))
        val sv = android.widget.ScrollView(this)
        sv.addView(box)
        TB(this, dlg()).wide()
            .setTitle(I18n.t("Desbloquear {}").replace("{}", Prem.name(id)))
            .setView(sv)
            .setPositiveButton("Tengo un código") { _, _ -> codeDialog(id) }
            .setNeutralButton("Archivo por USB") { _, _ -> importLicense(id) }
            .setNegativeButton("Cerrar", null)
            .show()
    }

    /** Versión de Google Play: el tema se compra con el cobro de Google (Play no deja ofrecer Ko-fi ni códigos). */
    // ── Versión de Google Play (P4): cada tema de pago se compra una sola vez con el cobro de Google (Pay) ──

    private var playBusy = false
    private var playToast: Toast? = null

    /** Aviso corto mientras se espera a Play: se quita apenas llega la respuesta (no queda encima del diálogo). */
    private fun playWait(m: String) {
        playWaitEnd()
        try { playToast = Toast.makeText(this, I18n.t(m), Toast.LENGTH_SHORT); playToast!!.show() } catch (ignored: Throwable) { }
    }

    private fun playWaitEnd() {
        if (playToast != null) try { playToast!!.cancel() } catch (ignored: Throwable) { }
        playToast = null
    }

    /** Desbloquear en la versión de Play: pide el precio a Play y abre la compra. */
    private fun playUnlock(id: String) {
        if (playBusy) return
        if (Pay.pending(this, id)) {
            TB(this, dlg()).setTitle(I18n.t("Desbloquear {}").replace("{}", Prem.name(id)))
                .setMessage("Tu pago está pendiente. Cuando Google lo confirme, el tema se desbloquea solo.")
                .setPositiveButton("OK", null)
                .setNeutralButton("Revisar ahora") { _, _ -> playRestore() }
                .show()
            return
        }
        if (Pay.price(id) != null) { playBuyDialog(id); return }
        playBusy = true
        val shown = booleanArrayOf(false)
        val late = Runnable {
            // Play no respondió a tiempo: el diálogo sale igual (sin precio) y la compra se intenta al tocar Comprar
            if (shown[0]) return@Runnable
            shown[0] = true
            playBusy = false
            playWaitEnd()
            playBuyDialog(id)
        }
        playWait("Conectando con Google Play…")
        h.postDelayed(late, 6000)
        Pay.prices(this, object : Pay.Cb {
            override fun done(code: Int) {
                if (shown[0] || isFinishing) return
                shown[0] = true
                playBusy = false
                playWaitEnd()
                h.removeCallbacks(late)
                if (code == Pay.OK && Pay.price(id) != null) playBuyDialog(id)
                else playError(if (code == Pay.OK) Pay.NOT_FOR_SALE else code)
            }
        })
    }

    private fun playBuyDialog(id: String) {
        val price = Pay.price(id)
        val known = price != null
        val msg = I18n.t("Compra {} una sola vez con Google Play. Es tuyo para siempre en todas las pantallas y celulares con tu cuenta de Google.")
            .replace("{}", Prem.name(id))
        TB(this, dlg()).raw()
            .setTitle(I18n.t("Desbloquear {}").replace("{}", Prem.name(id)))
            .setMessage(msg + "\n\n" + I18n.t("Todas las funciones de StradaOS siguen siendo gratis."))
            .setPositiveButton(if (known) I18n.t("Comprar · {}").replace("{}", price!!) else I18n.t("Comprar")) { _, _ -> playBuy(id) }
            .setNeutralButton(I18n.t("Restaurar compras")) { _, _ -> playRestore() }
            .setNegativeButton(I18n.t("Cancelar"), null)
            .show()
    }

    private fun playBuy(id: String) {
        if (playBusy) return
        playBusy = true
        Pay.buy(this, id, object : Pay.Cb {
            override fun done(code: Int) {
                playBusy = false
                if (isFinishing) return
                if (code == Pay.OK || Pay.owns(this@Main, id)) { playBought(id); return }
                if (code == Pay.CANCEL) return
                if (code == Pay.PENDING) {
                    TB(this@Main, dlg()).setTitle("Pago pendiente")
                        .setMessage("Tu pago está pendiente. Cuando Google lo confirme, el tema se desbloquea solo.")
                        .setPositiveButton("OK", null).show()
                    if (settingsView != null && settingsCat == C_STYLE) showSettings(C_STYLE)
                    return
                }
                playError(code)
            }
        })
    }

    private fun playBought(id: String) {
        if (settingsView != null && settingsCat == C_STYLE) showSettings(C_STYLE)
        TB(this, dlg()).raw()
            .setTitle(I18n.t("¡Listo!"))
            .setMessage(I18n.t("{} es tuyo. Gracias por apoyar StradaOS.").replace("{}", Prem.name(id)))
            .setPositiveButton(I18n.t("Aplicar ahora")) { _, _ -> applyPremium(id) }
            .setNegativeButton(I18n.t("Después"), null)
            .show()
    }

    private fun playRestore() {
        if (playBusy) return
        playBusy = true
        playWait("Buscando tus compras en Google Play…")
        Pay.refresh(this, object : Pay.Cb {
            override fun done(code: Int) {
                playBusy = false
                playWaitEnd()
                if (isFinishing) return
                if (code != Pay.OK) { playError(code); return }
                if (settingsView != null && settingsCat == C_STYLE) showSettings(C_STYLE)
                val n = Pay.ownedCount(this@Main)
                toast(if (n == 0) I18n.t("No encontramos temas comprados con esta cuenta de Google.")
                    else if (n == 1) I18n.t("Listo: tienes 1 tema comprado.")
                    else I18n.t("Listo: tienes {} temas comprados.").replace("{}", n.toString()))
            }
        })
    }

    private fun playError(code: Int) {
        val m = if (code == Pay.NOT_FOR_SALE) "Este tema todavía no está a la venta en Google Play. Inténtalo más tarde."
            else if (code == Pay.NET) "No hay conexión con Google Play. Revisa el internet e inténtalo de nuevo."
            else if (code == Pay.UNAVAILABLE) "Google Play no está disponible en este dispositivo o en esta cuenta. Abre Play Store, inicia sesión y vuelve a intentarlo."
            else "Google Play no pudo completar la compra. Inténtalo de nuevo; no se te cobró nada."
        val b = TB(this, dlg()).setTitle("Google Play").setMessage(m).setPositiveButton("OK", null)
        // Always in Prueba; in Play also when the theme is not for sale or fails, to diagnose from a screenshot.
        if (packageName.endsWith(".debug") || (Canal.PLAY && (code == Pay.NOT_FOR_SALE || code == Pay.ERROR) && Pay.lastDebug.isNotEmpty()))
            b.setNeutralButton(I18n.t("Detalle") + ": " + Pay.lastDebug, null)
        b.show()
    }

    /** Play cambió los temas comprados (compra nueva, pago confirmado o reembolso): se repinta lo que dependa de eso. */
    private fun playOwnedChanged() {
        h.post(Runnable {
            if (isFinishing) return@Runnable
            if (prefs!!.getString("premium_theme", null) != null) rebuild()
            if (settingsView != null && settingsCat == C_STYLE) showSettings(C_STYLE)
        })
    }

    private fun codeDialog(id: String) {
        val et = field()
        et.setSingleLine(true)
        et.setHint("STRD-XXXX-XXXX")
        et.setInputType(android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
            or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        val pad = (20 * s).toInt()
        box.setPadding(pad, (10 * s).toInt(), pad, 0)
        box.addView(et, LinearLayout.LayoutParams(-1, -2))
        val hint = tv(I18n.t("ID de esta pantalla: {}. Necesitas internet solo esta vez.").replace("{}", Lic.shown(this)), 12f, MUTED, false)
        multiLine(hint)
        hint.setPadding(0, (8 * s).toInt(), 0, 0)
        box.addView(hint)
        TB(this, dlg())
            .setTitle("Escribe tu código")
            .setView(box)
            .setPositiveButton("Desbloquear") { _, _ -> checkCode(id, et.text.toString()) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun checkCode(id: String, typed: String) {
        val code = Lic.normCode(typed)
        if (code == null) { toast("El código tiene 8 letras o números después de STRD, por ejemplo STRD-7KQ2-M9XA."); return }
        toast("Comprobando el código…")
        Thread(Runnable {
            val r = Lic.fetch(this@Main, code)
            h.post(Runnable { codeResult(id, r, Lic.lastThemes) })
        }).start()
    }

    private fun codeResult(id: String, r: Int, themes: List<String>?) {
        if (r == Lic.OK) { unlocked(id, themes); return }
        val msg = if (r == Lic.NO_NET)
            "No hay internet. Conéctate un momento (por ejemplo, con el celular como módem) y vuelve a intentarlo, o pide el archivo de licencia y pásalo por USB."
            else I18n.t("No encontramos ese código para esta pantalla. Revisa que esté bien escrito y que el ID que enviaste sea {}.").replace("{}", Lic.shown(this))
        TB(this, dlg()).setTitle("No se pudo desbloquear").setMessage(msg)
            .setPositiveButton("Intentar de nuevo") { _, _ -> codeDialog(id) }
            .setNegativeButton("Cerrar", null).show()
    }

    private fun importLicense(id: String) {
        toast("Buscando la licencia en la pantalla y en las USB…")
        Thread(Runnable {
            val got = Lic.importUsb(this@Main)
            h.post(Runnable {
                if (!got.isEmpty()) { unlocked(id, got); return@Runnable }
                TB(this@Main, dlg()).setTitle("No encontramos la licencia")
                    .setMessage(I18n.t("Copia el archivo que te enviamos (stradaos-licencia.txt) en la raíz de una USB, conéctala y vuelve a intentarlo. Tiene que ser para el ID {}.").replace("{}", Lic.shown(this@Main)))
                    .setPositiveButton("Intentar de nuevo") { _, _ -> importLicense(id) }
                    .setNegativeButton("Cerrar", null).show()
            })
        }).start()
    }

    private fun unlocked(id: String, themes: List<String>?) {
        val th = if (themes != null && themes.contains(id)) id else if (themes != null && !themes.isEmpty()) themes[0] else id
        if (settingsView != null && settingsCat == C_STYLE) showSettings(C_STYLE)
        TB(this, dlg())
            .setTitle("¡Listo!")
            .setMessage(I18n.t("{} quedó desbloqueado en esta pantalla. Gracias por apoyar StradaOS.").replace("{}", if (Prem.known(th)) Prem.name(th) else th))
            .setPositiveButton("Aplicar ahora") { _, _ -> if (Prem.known(th)) applyPremium(th) }
            .setNegativeButton("Después", null)
            .show()
    }

    private fun runDock(i: Int) {
        val t = dockTarget(i)
        if (t.startsWith("app:")) {
            try {
                val intent = Intent(Intent.ACTION_MAIN)
                intent.addCategory(Intent.CATEGORY_LAUNCHER)
                intent.component = ComponentName.unflattenFromString(t.substring(4))
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
                startActivity(intent)
            } catch (ignored: Throwable) {
                toast("No se pudo abrir «" + dockName(i) + "». Déjalo presionado para elegir otra app.")
            }
            return
        }
        runFn(t.substring(3))
    }

    private fun runFn(id: String) {
        when (id) {
            "radio" -> openSlot(0)
            "bt" -> openSlot(1)
            "cam" -> openSlot(2)
            "files" -> openSlot(3)
            "settings" -> openSlot(4)
            "web" -> openBrowser()
            "music" -> openMusicApp()
            "nav" -> openNavApp()
            "aa" -> openAndroidAuto()
            "carplay" -> openCarPlay()
            "nav_home" -> navigateSavedSlot("nav_home", "Casa")
            "nav_work" -> navigateSavedSlot("nav_work", "Trabajo")
            "obd" -> openVehiclePanel()
            "phone" -> openPhonePanel()
            else -> openDrawer()
        }
    }

    private fun navigateSavedSlot(key: String, label: String) {
        val p = Nav.savedPlace(this, key)
        if (p == null) {
            toast("Configura «" + label + "» primero en Navegación")
            if (prefs!!.getBoolean("map_live", true)) openNavSearch()
            return
        }
        startInternalNav(p)
    }


    /** Menú del botón N: cambiar app o función, cambiar nombre, volver a lo de siempre. */
    private fun dockMenu(i: Int, after: Runnable?) {
        val def = dockFn(dockDefault(i))[1]
        TB(this, dlg())
            .setTitle("Botón " + (i + 1) + " · " + dockName(i))
            .setItems(arrayOf<CharSequence>("Cambiar app o función", "Cambiar el nombre", "Restablecer (" + (if ("web" == dockDefault(i)) "Navegador" else def) + ")"),
                DialogInterface.OnClickListener { _, w ->
                    if (w == 0) pickDock(i, after)
                    else if (w == 1) renameDock(i, after)
                    else {
                        prefs!!.edit().remove("dock_" + i).remove("dock_" + i + "_name").apply()
                        toast("Botón restablecido")
                        dockChanged(after)
                    }
                })
            .setNegativeButton("Cerrar", null)
            .show()
    }

    private fun dockChanged(after: Runnable?) {
        rebuild()
        if (after != null) after.run()
    }

    private fun pickDock(i: Int, after: Runnable?) {
        val save = object : TargetCb {
            override fun on(target: String) {
                prefs!!.edit().putString("dock_" + i, target).remove("dock_" + i + "_name").apply()
                toast("Guardado: " + dockName(i))
                dockChanged(after)
            }
        }
        val extra = ArrayList<Array<String?>>()
        extra.add(arrayOf<String?>("fns", "★  Funciones de StradaOS (Música, Navegación, Android Auto…)", "apps"))
        pickApp("¿Qué abre el botón " + (i + 1) + "?", extra, null, true, object : TargetCb {
            override fun on(target: String) {
                if ("fns" != target) { save.on(target); return }
                val fns = ArrayList<Array<String?>>()
                for (f in DOCK_FNS) fns.add(arrayOf<String?>("fn:" + f[0], f[1], f[2]))
                pickApp("Función del botón " + (i + 1), fns, null, false, save)
            }
        })
    }

    private fun renameDock(i: Int, after: Runnable?) {
        val et = field()
        et.setSingleLine(true)
        et.setText(dockName(i))
        et.setSelection(et.text.length)
        val wrap = FrameLayout(this)
        val pad = (20 * s).toInt()
        wrap.setPadding(pad, pad / 2, pad, 0)
        wrap.addView(et)
        TB(this, dlg())
            .setTitle("Nombre del botón " + (i + 1) + " (vacío = el de la app)")
            .setView(wrap)
            .setPositiveButton("Guardar", DialogInterface.OnClickListener { _, _ ->
                prefs!!.edit().putString("dock_" + i + "_name", et.text.toString().trim()).apply()
                dockChanged(after)
            })
            .setNegativeButton("Cancelar", null)
            .show()
    }

    fun interface TargetCb {
        fun on(target: String)
    }

    /**
     * Lista para elegir una app, con su ícono. `extra`: opciones fijas arriba ({valor, texto, ícono}).
     * `pin`: paquetes que van primero (p. ej. apps de navegación). Devuelve "app:paquete/Actividad" o el valor extra.
     */
    private fun pickApp(title: String, extra: List<Array<out String?>>?, pin: Array<out String?>?, withApps: Boolean, cb: TargetCb) {
        val pm = packageManager
        val list = ArrayList<ResolveInfo>()
        if (withApps) {
            if (pin != null) for (p in pin) for (r in apps) if (r.activityInfo.packageName == p) list.add(r)
            for (r in apps) if (!list.contains(r)) list.add(r)
        }
        val nx = extra?.size ?: 0
        val icons = HashMap<Int, Drawable>()
        val ad = object : BaseAdapter() {
            override fun getCount(): Int = nx + list.size

            override fun getItem(pos: Int): Any = pos

            override fun getItemId(pos: Int): Long = pos.toLong()

            override fun getView(pos: Int, cv: View?, parent: ViewGroup?): View {
                val row = LinearLayout(this@Main)
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding((20 * s).toInt(), (10 * s).toInt(), (20 * s).toInt(), (10 * s).toInt())
                val t: TextView
                if (pos < nx) {
                    val e = extra!![pos]
                    val ic: View = if (e[2] != null) icon(e[2]!!, 28f) else View(this@Main)
                    row.addView(ic, LinearLayout.LayoutParams((36 * s).toInt(), (28 * s).toInt()))
                    t = tv(e[1]!!, 17f, if (LIGHT) 0xFF1A1A1A.toInt() else Color.WHITE, true)
                } else {
                    val r = list[pos - nx]
                    var d = icons[pos]
                    if (d == null) { try { d = iconOf(r) } catch (ignored: Throwable) { d = null }; if (d != null) icons[pos] = d }
                    val iv = ImageView(this@Main)
                    iv.setImageDrawable(d)
                    iv.scaleType = ImageView.ScaleType.FIT_CENTER
                    row.addView(iv, LinearLayout.LayoutParams((36 * s).toInt(), (36 * s).toInt()))
                    t = tv(r.loadLabel(pm).toString(), 17f, if (LIGHT) 0xFF1A1A1A.toInt() else Color.WHITE, false)
                }
                t.setPadding((16 * s).toInt(), 0, 0, 0)
                row.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                return row
            }
        }
        TB(this, dlg())
            .setTitle(title)
            .setAdapter(ad, DialogInterface.OnClickListener { _, which ->
                if (which < nx) cb.on(extra!![which][0]!!)
                else {
                    val r = list[which - nx]
                    cb.on("app:" + ComponentName(r.activityInfo.packageName, r.activityInfo.name).flattenToString())
                }
            })
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun firstInstalled(pkgs: Array<out String>): String? {
        for (p in pkgs) if (packageManager.getLaunchIntentForPackage(p) != null) return p
        return null
    }

    /** Toca el reproductor: la app de música elegida; si no hay, la de la fuente que suena. */
    private var notifHint = false

    /** Android 5+: suena música pero StradaOS no tiene «Acceso a notificaciones», así que no puede ver la canción. */
    private fun wantsNotifAccess(): Boolean {
        if (SDK < 21 || curTitle != null || curArtist != null || prefs!!.getBoolean("notif_hint_off", false)) return false
        try {
            if (Modern.notificationAccess(this)) return false
            return (getSystemService(Context.AUDIO_SERVICE) as AudioManager).isMusicActive
        } catch (ignored: Throwable) { return false }
    }

    /** Explica el permiso y abre el ajuste; si la pantalla no lo tiene, da el comando de ADB. */
    private fun askNotifAccess() {
        TB(this, dlg())
            .setTitle("Ver la canción de tus apps")
            .setMessage("Para mostrar la canción, el artista y la carátula de Spotify, YouTube Music y otras apps, StradaOS necesita «Acceso a notificaciones». Solo lo usa para leer lo que suena: no guarda ni envía nada.")
            .setPositiveButton("Activar", DialogInterface.OnClickListener { _, _ ->
                try { startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                catch (ignored: Throwable) { notifAccessAdb() }
            })
            .setNeutralButton("No volver a mostrar", DialogInterface.OnClickListener { _, _ ->
                prefs!!.edit().putBoolean("notif_hint_off", true).apply()
                renderTrack()
            })
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** Pantallas sin el ajuste de «Acceso a notificaciones»: se activa desde una computadora con ADB. */
    private fun notifAccessAdb() {
        val cn = packageName + "/" + MediaListener::class.java.name
        val cmd = if (SDK >= 27) "adb shell cmd notification allow_listener " + cn
            else "adb shell settings put secure enabled_notification_listeners " + cn
        TB(this, dlg()).raw()
            .setTitle(I18n.t("Ver la canción de tus apps"))
            .setMessage(I18n.t("Esta pantalla no tiene el ajuste de «Acceso a notificaciones». Se puede activar una sola vez desde una computadora con ADB:") + "\n\n" + cmd)
            .setPositiveButton("OK", null)
            .show()
    }

    private fun openMusicApp() {
        if (notifHint && wantsNotifAccess()) { askNotifAccess(); return }
        if (launchSaved("music_app")) return
        if ("Android Auto" == curSource && launchPkg(PKG_HUR)) return
        if ("Bluetooth" == curSource) { val cn = btMusicApp(); if (cn != null && launchComponent(cn)) return }
        val p = firstInstalled(MUSIC_PKGS)
        if (p != null && launchPkg(p)) return
        toast("Elige tu app de música")
        pickFor("music_app", "Música", null)
    }

    /** App de navegación elegida; si se elige integrada en el mapa, abre búsqueda/menú interno. */
    private fun openNavApp() {
        val navPref = prefs!!.getString("nav_app", null)
        if (prefs!!.getBoolean("map_live", true) && "internal" == navPref) {
            if (Nav.active != null) openNavMenu()
            else openNavSearch()
            return
        }
        openExternalNavApp()
    }

    private fun openExternalNavApp() {
        val navPref = prefs!!.getString("nav_app", null)
        if (navPref != null && "internal" != navPref && launchSaved("nav_app")) return
        val p = firstInstalled(NAV_PKGS)
        if (p != null && launchPkg(p)) return
        toast("Elige tu app de navegación")
        pickFor("nav_app", "Navegación", null)
    }

    private fun openNavSearch() {
        openNavSearch(false)
    }

    private fun openNavSearch(insertActive: Boolean) {
        if (!prefs!!.getBoolean("map_live", true)) { toast("Activa el mapa en vivo en Ajustes → Mapa y clima"); return }
        val dref = arrayOfNulls<android.app.AlertDialog>(1)
        val addStopMode = booleanArrayOf(false)
        val wrap = LinearLayout(this)
        wrap.orientation = LinearLayout.VERTICAL
        val pad = (20 * s).toInt()
        wrap.setPadding(pad, pad / 2, pad, 0)

        val et = field()
        et.setSingleLine(true)
        et.setHint(I18n.t(if (insertActive) "Buscar parada intermedia" else "Escribe una dirección o lugar"))
        et.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH)
        et.setOnEditorActionListener { _, actionId, event ->
            if (actionId == android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH
                    || (event != null && event.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)) {
                if (dref[0] != null) try { dref[0]!!.dismiss() } catch (ignored: Throwable) { }
                searchNav(et.text.toString(), insertActive, addStopMode[0])
                true
            } else false
        }
        wrap.addView(et, LinearLayout.LayoutParams(-1, -2))

        val sc = android.widget.ScrollView(this)
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.setPadding(0, (10 * s).toInt(), 0, 0)

        if (!insertActive && !pendingStops.isEmpty()) {
            val hdrRow = LinearLayout(this)
            hdrRow.gravity = Gravity.CENTER_VERTICAL
            val stHdr = tv(I18n.t("PARADAS") + " (" + pendingStops.size + ")", 11f, RED, true)
            hdrRow.addView(stHdr, LinearLayout.LayoutParams(0, -2, 1f))
            val clrBtn = tv("Limpiar", 11f, MUTED, true)
            clrBtn.setPadding((8 * s).toInt(), (4 * s).toInt(), (4 * s).toInt(), (4 * s).toInt())
            clrBtn.setOnClickListener {
                pendingStops.clear()
                if (dref[0] != null) try { dref[0]!!.dismiss() } catch (ignored: Throwable) { }
                openNavSearch(false)
            }
            hdrRow.addView(clrBtn)
            body.addView(hdrRow)
            for (i in 0 until pendingStops.size) {
                val stopIdx = i
                val st = pendingStops[i]
                val sRow = LinearLayout(this)
                sRow.gravity = Gravity.CENTER_VERTICAL
                sRow.setBackground(round(INNER, 10f))
                sRow.setPadding((12 * s).toInt(), (8 * s).toInt(), (12 * s).toInt(), (8 * s).toInt())
                val sTv = tv("", 13f, TEXT, true)
                sTv.setText((i + 1).toString() + ". " + st.name)
                sRow.addView(sTv, LinearLayout.LayoutParams(0, -2, 1f))
                val del = tv("✕", 13f, MUTED, true)
                del.setPadding((10 * s).toInt(), (2 * s).toInt(), (2 * s).toInt(), (2 * s).toInt())
                del.setOnClickListener {
                    if (stopIdx < pendingStops.size) pendingStops.removeAt(stopIdx)
                    if (dref[0] != null) try { dref[0]!!.dismiss() } catch (ignored: Throwable) { }
                    openNavSearch(false)
                }
                sRow.addView(del)
                val slp = LinearLayout.LayoutParams(-1, -2)
                slp.topMargin = (4 * s).toInt()
                slp.bottomMargin = (4 * s).toInt()
                body.addView(sRow, slp)
            }
        }

        if (!insertActive) {
            val addStopPill = tv("+ Añadir parada intermedia", 12f, SOFT, true)
            addStopPill.gravity = Gravity.CENTER
            addStopPill.setBackground(round(INNER, 10f))
            addStopPill.setPadding((12 * s).toInt(), (7 * s).toInt(), (12 * s).toInt(), (7 * s).toInt())
            addStopPill.setOnClickListener {
                addStopMode[0] = !addStopMode[0]
                addStopPill.setBackground(round(if (addStopMode[0]) RED else INNER, 10f))
                addStopPill.setTextColor(if (addStopMode[0]) Color.WHITE else SOFT)
                addStopPill.setText(I18n.t(if (addStopMode[0]) "Modo parada activo: elige una parada" else "+ Añadir parada intermedia"))
            }
            val alp = LinearLayout.LayoutParams(-1, -2)
            alp.bottomMargin = (8 * s).toInt()
            body.addView(addStopPill, alp)
        }

        val quickRow = LinearLayout(this)
        quickRow.orientation = LinearLayout.HORIZONTAL
        addQuickSlot(quickRow, "nav_home", "Casa", true, dref, insertActive, addStopMode)
        addQuickSlot(quickRow, "nav_work", "Trabajo", false, dref, insertActive, addStopMode)
        val qlp = LinearLayout.LayoutParams(-1, -2)
        qlp.bottomMargin = (8 * s).toInt()
        body.addView(quickRow, qlp)


        if (LiveMapView.fileMap != null) {
            val catRow = LinearLayout(this)
            catRow.orientation = LinearLayout.HORIZONTAL
            val cats = arrayOf(
                arrayOf("fuel", "Gasolina"),
                arrayOf("health", "Salud"),
                arrayOf("parking", "Parqueo"),
                arrayOf("food", "Comida")
            )
            for (i in cats.indices) {
                val cKey = cats[i][0]
                val cLbl = cats[i][1]
                val pill = tv(cLbl, 12f, TEXT, true)
                pill.gravity = Gravity.CENTER
                pill.setBackground(round(INNER, 10f))
                pill.setPadding((6 * s).toInt(), (8 * s).toInt(), (6 * s).toInt(), (8 * s).toInt())
                val plp = LinearLayout.LayoutParams(0, -2, 1f)
                if (i + 1 < cats.size) plp.rightMargin = (6 * s).toInt()
                catRow.addView(pill, plp)
                pill.setOnClickListener {
                    if (dref[0] != null) try { dref[0]!!.dismiss() } catch (ignored: Throwable) { }
                    searchNavCategory(cKey, cLbl, insertActive, addStopMode[0])
                }
            }
            val clp = LinearLayout.LayoutParams(-1, -2)
            clp.bottomMargin = (6 * s).toInt()
            body.addView(catRow, clp)
        }

        addPlaceSection(body, "FAVORITOS", Nav.favorites(this), dref, insertActive, addStopMode)
        addPlaceSection(body, "RECIENTES", Nav.recents(this), dref, insertActive, addStopMode)

        sc.addView(body, LinearLayout.LayoutParams(-1, -2))
        wrap.addView(sc, LinearLayout.LayoutParams(-1, -2))

        val b = TB(this, dlg()).wide()
            .setTitle(if (insertActive) "Añadir parada en ruta" else (if (!pendingStops.isEmpty()) "Elegir destino final" else "¿A dónde vamos?"))
            .setView(wrap)
            .setPositiveButton("Buscar") { _, _ -> searchNav(et.text.toString(), insertActive, addStopMode[0]) }
            .setNegativeButton("Cancelar", null)
        if (!insertActive && Nav.active != null) {
            b.setNeutralButton("Detener") { _, _ -> stopInternalNav() }
        }
        dref[0] = b.show()
    }

    private fun addQuickSlot(parent: LinearLayout, key: String, label: String, leftMarginRight: Boolean,
                            dref: Array<android.app.AlertDialog?>, insertActive: Boolean, addStopMode: BooleanArray?) {
        val saved = Nav.savedPlace(this, key)
        val slot = LinearLayout(this)
        slot.orientation = LinearLayout.VERTICAL
        slot.setBackground(round(INNER, 12f))
        slot.setPadding((12 * s).toInt(), (9 * s).toInt(), (12 * s).toInt(), (9 * s).toInt())
        slot.addView(tv(label, 14f, TEXT, true))
        val sub = tv("", 11f, if (saved != null) SOFT else MUTED, false)
        sub.setText(if (saved != null) saved.name else I18n.t("Toca para guardar GPS"))
        sub.setPadding(0, (2 * s).toInt(), 0, 0)
        slot.addView(sub)
        val lp = LinearLayout.LayoutParams(0, -2, 1f)
        if (leftMarginRight) lp.rightMargin = (8 * s).toInt()
        parent.addView(slot, lp)
        slot.setOnClickListener {
            if (dref[0] != null) try { dref[0]!!.dismiss() } catch (ignored: Throwable) { }
            if (saved != null) {
                handlePickedPlace(saved, insertActive, addStopMode != null && addStopMode[0])
            } else if (saveCurrentGpsAs(key, label)) {
                openNavSearch(insertActive)
            }
        }
        if (saved != null) {
            slot.setOnLongClickListener {
                if (dref[0] != null) try { dref[0]!!.dismiss() } catch (ignored: Throwable) { }
                val items = arrayOf<CharSequence>(
                    I18n.t("Ir ahora"),
                    I18n.t("Añadir como parada"),
                    I18n.t("Actualizar con GPS actual"),
                    I18n.t("Borrar")
                )
                TB(this@Main, dlg()).raw()
                    .setTitle(I18n.t(label))
                    .setItems(items, DialogInterface.OnClickListener { _, w ->
                        if (w == 0) startInternalNav(saved)
                        else if (w == 1) handlePickedPlace(saved, insertActive, true)
                        else if (w == 2) { if (saveCurrentGpsAs(key, label)) openNavSearch(insertActive) }
                        else {
                            Nav.setSavedPlace(this@Main, key, null)
                            toast("Eliminado")
                            openNavSearch(insertActive)
                        }
                    })
                    .setNegativeButton(I18n.t("Cancelar"), null)
                    .show()
                true
            }
        }
    }

    private fun saveCurrentGpsAs(key: String, label: String): Boolean {
        if (wLat.isNaN() || wLon.isNaN()) seedLastLocation()
        if (wLat.isNaN() || wLon.isNaN()) {
            toast("Esperando señal GPS para guardar ubicación")
            return false
        }
        val p = Nav.Place()
        p.name = I18n.t(label)
        p.sub = String.format(Locale.US, "%.5f, %.5f", wLat, wLon)
        p.lat = wLat
        p.lon = wLon
        Nav.setSavedPlace(this, key, p)
        toast(if ("nav_home" == key) "Guardado en Casa" else "Guardado en Trabajo")
        return true
    }

    private fun addPlaceSection(body: LinearLayout, title: String, items: List<Nav.Place>?,
                                dref: Array<android.app.AlertDialog?>, insertActive: Boolean, addStopMode: BooleanArray?) {
        if (items == null || items.isEmpty()) return
        val hdr = tv(title, 11f, MUTED, true)
        hdr.setPadding(0, (8 * s).toInt(), 0, (6 * s).toInt())
        body.addView(hdr)
        for (i in items.indices) {
            val p = items[i]
            val row = LinearLayout(this)
            row.orientation = LinearLayout.VERTICAL
            row.setBackground(round(INNER, 12f))
            row.setPadding((14 * s).toInt(), (10 * s).toInt(), (14 * s).toInt(), (10 * s).toInt())
            val nt = tv("", 15f, TEXT, true)
            nt.setText(p.name)
            row.addView(nt)
            if (p.sub != null && p.sub!!.length > 0) {
                val st = tv("", 12f, MUTED, false)
                st.setText(p.sub)
                st.setPadding(0, (2 * s).toInt(), 0, 0)
                row.addView(st)
            }
            val rlp = LinearLayout.LayoutParams(-1, -2)
            rlp.bottomMargin = (6 * s).toInt()
            body.addView(row, rlp)
            row.setOnClickListener {
                if (dref[0] != null) try { dref[0]!!.dismiss() } catch (ignored: Throwable) { }
                handlePickedPlace(p, insertActive, addStopMode != null && addStopMode[0])
            }
            row.setOnLongClickListener {
                if (dref[0] != null) try { dref[0]!!.dismiss() } catch (ignored: Throwable) { }
                openPlaceOptions(p)
                true
            }
        }
    }

    private fun openPlaceOptions(p: Nav.Place) {
        val fav = Nav.isFavorite(this, p)
        val items = arrayOf<CharSequence>(
            I18n.t("Ir ahora"),
            I18n.t("Añadir como parada"),
            I18n.t(if (fav) "Quitar de favoritos" else "Añadir a favoritos"),
            I18n.t("Guardar como Casa"),
            I18n.t("Guardar como Trabajo")
        )
        TB(this, dlg()).raw()
            .setTitle(p.name)
            .setItems(items, DialogInterface.OnClickListener { _, w ->
                if (w == 0) startInternalNav(p)
                else if (w == 1) handlePickedPlace(p, false, true)
                else if (w == 2) {
                    val added = Nav.toggleFavorite(this@Main, p)
                    toast(if (added) "Añadido a favoritos" else "Quitado de favoritos")
                } else if (w == 3) {
                    Nav.setSavedPlace(this@Main, "nav_home", p)
                    toast("Guardado en Casa")
                } else {
                    Nav.setSavedPlace(this@Main, "nav_work", p)
                    toast("Guardado en Trabajo")
                }
            })
            .setNegativeButton(I18n.t("Cerrar"), null)
            .show()
    }

    private fun handlePickedPlace(p: Nav.Place?, insertActive: Boolean, asStop: Boolean) {
        if (p == null) return
        if (insertActive) {
            insertStopIntoActive(p)
            return
        }
        if (asStop) {
            pendingStops.add(p)
            toast(I18n.t("Parada añadida") + ": " + p.name)
            openNavSearch(false)
            return
        }
        startInternalNav(p)
    }

    private fun insertStopIntoActive(stop: Nav.Place) {
        val cur = Nav.active
        if (cur == null) { startInternalNav(stop); return }
        val stops = ArrayList<Nav.Place>()
        stops.addAll(cur.waypoints)
        stops.add(stop)
        val dest = Nav.Place()
        dest.name = if (cur.destName != null && cur.destName!!.length > 0)
                cur.destName else String.format(Locale.US, "%.5f, %.5f", cur.destLat, cur.destLon)
        dest.lat = cur.destLat
        dest.lon = cur.destLon
        stops.add(dest)
        startRouteWithStops(stops, dest, false)
    }

    private fun searchNav(query: String?, insertActive: Boolean, asStop: Boolean) {
        val q = if (query == null) "" else query.trim()
        if (q.length == 0) { toast("Escribe una dirección o lugar"); return }
        toast("Buscando…")
        Nav.search(this, q, wLat, wLon, useMph(), object : Nav.SearchCb {
            override fun onResult(places: List<Nav.Place>?, error: String?) {
                if (isFinishing) return
                if (places == null) { toast(if (error != null) error else "No se pudo buscar"); return }
                if (places.isEmpty()) { toast("No se encontraron resultados"); return }
                val pfx = I18n.t(if (insertActive || asStop) "Elegir parada" else "Resultados")
                showSearchResults(pfx + ": " + q, places, insertActive, asStop)
            }
        })
    }

    private fun searchNavCategory(cat: String, label: String, insertActive: Boolean, asStop: Boolean) {
        if (wLat.isNaN() || wLon.isNaN()) seedLastLocation()
        toast("Buscando…")
        Nav.searchCategory(cat, wLat, wLon, useMph(), object : Nav.SearchCb {
            override fun onResult(places: List<Nav.Place>?, error: String?) {
                if (isFinishing) return
                if (places == null || places.isEmpty()) {
                    toast(if (error != null) error else "No se encontraron resultados")
                    return
                }
                val tit = if (insertActive || asStop) I18n.t("Elegir parada") + " · " + I18n.t(label) else I18n.t(label)
                showSearchResults(tit, places, insertActive, asStop)
            }
        })
    }

    private fun showSearchResults(title: String, places: List<Nav.Place>, insertActive: Boolean, asStop: Boolean) {
        val ad = object : BaseAdapter() {
            override fun getCount(): Int = places.size

            override fun getItem(pos: Int): Any = places[pos]

            override fun getItemId(pos: Int): Long = pos.toLong()

            override fun getView(pos: Int, cv: View?, parent: ViewGroup?): View {
                val p = places[pos]
                val row = LinearLayout(this@Main)
                row.orientation = LinearLayout.VERTICAL
                row.setPadding((22 * s).toInt(), (12 * s).toInt(), (22 * s).toInt(), (12 * s).toInt())
                val t = tv("", 16f, TEXT, true)
                t.setText(p.name)
                row.addView(t)
                if (p.sub != null && p.sub!!.length > 0) {
                    val sub = tv("", 13f, MUTED, false)
                    sub.setText(p.sub)
                    sub.setPadding(0, (2 * s).toInt(), 0, 0)
                    row.addView(sub)
                }
                return row
            }
        }
        TB(this@Main, dlg()).raw()
            .setTitle(title)
            .setAdapter(ad, DialogInterface.OnClickListener { _, w -> handlePickedPlace(places[w], insertActive, asStop) })
            .setNegativeButton(I18n.t("Cancelar"), null)
            .show()
    }

    private fun startInternalNav(dest: Nav.Place) {
        val stops = ArrayList<Nav.Place>(pendingStops.size + 1)
        stops.addAll(pendingStops)
        stops.add(dest)
        val wantAlt = stops.size == 1 && prefs!!.getBoolean("nav_alternatives", true)
        startRouteWithStops(stops, dest, wantAlt)
    }

    private fun startRouteWithStops(stops: List<Nav.Place>, dest: Nav.Place, wantAlt: Boolean) {
        if (wLat.isNaN() || wLon.isNaN()) seedLastLocation()
        if (wLat.isNaN() || wLon.isNaN()) {
            toast("Esperando señal GPS para calcular la ruta")
            return
        }
        Nav.saveRecent(this, dest)
        if (Nav.active == null) Nav.savedHeadingUp = prefs!!.getBoolean("map_heading", false)
        toast("Calculando ruta…")
        Nav.fetchRoutes(this, wLat, wLon, stops, wantAlt && stops.size == 1, object : Nav.RoutesCb {
            override fun onRoutes(routes: List<Nav.Route>?, error: String?) {
                if (isFinishing) return
                if (routes == null || routes.isEmpty()) {
                    android.util.Log.w("StradaNav", "sin ruta: " + error)
                    toast(if (error != null) error else "No se pudo calcular la ruta")
                    return
                }
                pendingStops.clear()
                cockpitShowMap()   // Sport Cockpit: la píldora pasa sola a la vista Mapa
                if (routes.size == 1) activateChosenRoute(routes[0])
                else showRouteChooser(routes)
            }
        })
    }

    private fun activateChosenRoute(r: Nav.Route) {
        Nav.activate(this, r)
        Nav.announceStart(this, r)
        LiveMapView.headingUp = true
        updateNavHud()
        // si se estaba explorando el mapa o tenía zoom a mano (p. ej. alejado para el toque largo), la guía arranca
        // mirando al carro con el zoom según la velocidad: primero se ve la ruta un momento y luego vuelve a «Seguir»,
        // deslizándose (si la ruta sigue activa)
        val lmv0 = liveMap
        if (lmv0 != null) {
            lmv0.invalidate()
            if (!lmv0.isFollowing()) {
                val lmv = lmv0
                lmv.holdLow(true)   // con «Abajo», el carro baja recién cuando la vista vuelve a él
                h.postDelayed(Runnable {
                    if (liveMap === lmv && Nav.active === r) lmv.backToCar()
                    else lmv.holdLow(false)
                }, 700)
            } else lmv0.holdLow(false)
        }
        if (!r.incidents.isEmpty()) {
            toast(r.incidents.size.toString() + " " + I18n.t(if (r.incidents.size == 1) "incidente en la ruta" else "incidentes en la ruta"))
        } else if ("cache" == r.source) {
            toast("Ruta guardada (sin conexión)")
        } else if (r.offline) {
            toast("Ruta aproximada (mapa local sin conexión)")
        }
    }

    private fun showRouteChooser(routes: List<Nav.Route>) {
        val prevActive = Nav.active
        Nav.active = routes[0]
        Nav.altRoutes = ArrayList(routes.subList(1, routes.size))
        if (liveMap != null) liveMap!!.invalidate()

        val mph = useMph()
        val ad = object : BaseAdapter() {
            override fun getCount(): Int = routes.size

            override fun getItem(pos: Int): Any = routes[pos]

            override fun getItemId(pos: Int): Long = pos.toLong()

            override fun getView(pos: Int, cv: View?, parent: ViewGroup?): View {
                val rt = routes[pos]
                val row = LinearLayout(this@Main)
                row.orientation = LinearLayout.VERTICAL
                row.setPadding((22 * s).toInt(), (12 * s).toInt(), (22 * s).toInt(), (12 * s).toInt())
                val t = tv("", 16f, if (pos == 0) RED else TEXT, true)
                t.setText(I18n.t("Ruta") + " " + (pos + 1) + (if (pos == 0) " · " + I18n.t("Más rápida") else ""))
                row.addView(t)
                var detail = Nav.fmtEta(this@Main, rt.totalDurS, rt.totalDistM, mph)
                val dMin = Math.round(rt.trafficDelayS / 60.0).toInt()
                if (dMin >= 1) detail += " (+" + dMin + " min)"
                if (!rt.incidents.isEmpty()) {
                    detail += " · " + rt.incidents.size + " " + I18n.t(if (rt.incidents.size == 1) "incidente" else "incidentes")
                }
                val sub = tv("", 13f, MUTED, false)
                sub.setText(detail)
                sub.setPadding(0, (2 * s).toInt(), 0, 0)
                row.addView(sub)
                return row
            }
        }
        val chosen = booleanArrayOf(false)
        TB(this@Main, dlg()).raw()
            .setTitle(I18n.t("Elegir ruta"))
            .setAdapter(ad, DialogInterface.OnClickListener { _, w ->
                chosen[0] = true
                activateChosenRoute(routes[w])
            })
            .setNegativeButton(I18n.t("Cancelar"), DialogInterface.OnClickListener { _, _ ->
                if (!chosen[0]) {
                    Nav.active = prevActive
                    Nav.altRoutes = null
                    updateNavHud()
                    if (liveMap != null) liveMap!!.invalidate()
                }
            })
            .setOnCancelListener(DialogInterface.OnCancelListener { _ ->
                if (!chosen[0]) {
                    Nav.active = prevActive
                    Nav.altRoutes = null
                    updateNavHud()
                    if (liveMap != null) liveMap!!.invalidate()
                }
            })
            .show()
    }

    private fun showIncidentsDialog(r: Nav.Route?) {
        if (r == null || r.incidents.isEmpty()) return
        val lay = LinearLayout(this)
        lay.orientation = LinearLayout.VERTICAL
        lay.setPadding((20 * s).toInt(), (8 * s).toInt(), (20 * s).toInt(), (8 * s).toInt())
        for (i in 0 until r.incidents.size) {
            val inc = r.incidents[i]
            val row = LinearLayout(this)
            row.orientation = LinearLayout.VERTICAL
            row.setBackground(round(INNER, 10f))
            row.setPadding((12 * s).toInt(), (9 * s).toInt(), (12 * s).toInt(), (9 * s).toInt())
            val t = tv("", 14f, TEXT, true)
            t.setSingleLine(false)
            t.setText(if (inc.desc != null && inc.desc!!.length > 0) inc.desc else Nav.incidentLabel(inc.category))
            row.addView(t)
            if (inc.delayS >= 60) {
                val sub = tv("", 12f, 0xFFF5A623.toInt(), false)
                sub.setText("+" + Math.round(inc.delayS / 60.0) + " min")
                sub.setPadding(0, (2 * s).toInt(), 0, 0)
                row.addView(sub)
            }
            val rlp = LinearLayout.LayoutParams(-1, -2)
            rlp.bottomMargin = (6 * s).toInt()
            lay.addView(row, rlp)
        }
        val sc = android.widget.ScrollView(this)
        sc.addView(lay)
        TB(this, dlg()).wide()
            .setTitle("Incidentes en la ruta")
            .setView(sc)
            .setPositiveButton("Cerrar", null)
            .show()
    }

    private fun stopInternalNav() {
        Nav.stop(this)
        LiveMapView.headingUp = prefs!!.getBoolean("map_heading", false)
        updateNavHud()
        if (liveMap != null) liveMap!!.invalidate()
    }

    private fun openNavMenu() {
        val r = Nav.active
        if (r == null) { openNavSearch(); return }
        val voice = prefs!!.getBoolean("nav_voice", true)
        val clockEta = prefs!!.getBoolean("nav_eta_clock", false)
        val heading = LiveMapView.headingUp
        val curDest = Nav.Place()
        curDest.name = if (r.destName != null && r.destName!!.length > 0)
                r.destName else String.format(Locale.US, "%.5f, %.5f", r.destLat, r.destLon)
        curDest.lat = r.destLat
        curDest.lon = r.destLon
        val favNow = Nav.isFavorite(this, curDest)

        val labels = ArrayList<String>()
        val actions = ArrayList<Runnable>()
        if (!r.incidents.isEmpty()) {
            labels.add(I18n.t("Incidentes en la ruta") + " (" + r.incidents.size + ")")
            actions.add(Runnable { showIncidentsDialog(r) })
        }
        labels.add(I18n.t("Cambiar destino"))
        actions.add(Runnable { openNavSearch(false) })
        labels.add(I18n.t("Añadir parada en ruta"))
        actions.add(Runnable { openNavSearch(true) })
        labels.add(I18n.t(if (clockEta) "Mostrar tiempo restante" else "Mostrar hora de llegada"))
        actions.add(Runnable {
            prefs!!.edit().putBoolean("nav_eta_clock", !clockEta).apply()
            updateNavHud()
        })
        labels.add(I18n.t(if (voice) "Silenciar voz de guía" else "Activar voz de guía"))
        actions.add(Runnable {
            prefs!!.edit().putBoolean("nav_voice", !voice).apply()
            toast(if (!voice) "Voz activada" else "Voz silenciada")
        })
        labels.add(I18n.t(if (heading) "Vista Norte arriba" else "Vista en dirección de marcha"))
        actions.add(Runnable {
            LiveMapView.headingUp = !heading
            if (liveMap != null) liveMap!!.invalidate()
        })
        labels.add(I18n.t("Recalcular ruta"))
        actions.add(Runnable {
            val stops = ArrayList<Nav.Place>()
            stops.addAll(r.waypoints)
            stops.add(curDest)
            startRouteWithStops(stops, curDest, false)
        })
        labels.add(I18n.t(if (favNow) "Quitar de favoritos" else "Añadir a favoritos"))
        actions.add(Runnable {
            val added = Nav.toggleFavorite(this@Main, curDest)
            toast(if (added) "Añadido a favoritos" else "Quitado de favoritos")
        })
        labels.add(I18n.t("Guardar como Casa"))
        actions.add(Runnable {
            Nav.setSavedPlace(this@Main, "nav_home", curDest)
            toast("Guardado en Casa")
        })
        labels.add(I18n.t("Guardar como Trabajo"))
        actions.add(Runnable {
            Nav.setSavedPlace(this@Main, "nav_work", curDest)
            toast("Guardado en Trabajo")
        })
        labels.add(I18n.t("Abrir en otra app"))
        actions.add(Runnable { openExternalNavApp() })
        labels.add(I18n.t("Detener navegación"))
        actions.add(Runnable { stopInternalNav() })

        var title = if (r.destName != null && r.destName!!.length > 0) r.destName!! else I18n.t("Navegación en el mapa")
        if ("cache" == r.source) title = title + " (" + I18n.t("ruta guardada") + ")"
        else if (r.offline) title = title + " (" + I18n.t("sin conexión · aproximada") + ")"
        else if ("tomtom" == r.source) title = title + " (" + I18n.t("con tráfico") + ")"
        TB(this, dlg()).raw()
            .setTitle(title)
            .setItems(Array<CharSequence>(labels.size) { labels[it] }, DialogInterface.OnClickListener { _, w ->
                if (w >= 0 && w < actions.size) actions[w].run()
            })
            .setNegativeButton(I18n.t("Cerrar"), null)
            .show()
    }

    private fun launchComponent(cn: ComponentName): Boolean {
        try {
            val i = Intent(Intent.ACTION_MAIN)
            i.addCategory(Intent.CATEGORY_LAUNCHER)
            i.component = cn
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            startActivity(i)
            return true
        } catch (ignored: Throwable) { return false }
    }

    private fun autoLabel(key: String, pkgs: Array<out String>, none: String): String {
        val c = prefs!!.getString(key, null)
        if ("nav_app" == key && "internal" == c) {
            return I18n.t("En el mapa de StradaOS")
        }
        if (c != null) return labelOf(c)
        val p = firstInstalled(pkgs)
        return if (p != null) "Automático · " + labelOf(p) else none
    }

    // ───────────────────────── helpers de UI ─────────────────────────

    /** Nombre del vehículo tal como está guardado (o el de fábrica). */
    private fun carName(): String = prefs.getString("car_name", "Mi vehículo")!!

    /** Índice de `v` en `list`, sin negativos (0 cuando no está): el patrón de todas las listas de Ajustes. */
    private fun indexOfMax(list: Array<String>, v: String?): Int = Math.max(0, java.util.Arrays.asList(*list).indexOf(v))

    private fun tv(t: String?, size: Float, color: Int, medium: Boolean): TextView {
        val v = TextView(this)
        v.setText(I18n.t(t ?: ""))
        v.setTextColor(color)
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * s * FONT)
        v.setIncludeFontPadding(false)
        v.setSingleLine(true)
        v.setEllipsize(TextUtils.TruncateAt.END)
        v.typeface = Typeface.create(if (medium) "sans-serif-medium" else "sans-serif", Typeface.NORMAL)
        return v
    }

    private fun round(color: Int, r: Float): GradientDrawable {
        val d = GradientDrawable()
        d.setColor(color)
        d.setCornerRadius(r * s)
        return d
    }

    private fun place(parent: ViewGroup, v: View, x: Float, y: Float, w: Float, hh: Float) {
        val lp = FrameLayout.LayoutParams((w * s).toInt(), (hh * s).toInt())
        lp.gravity = Gravity.TOP or Gravity.LEFT
        lp.leftMargin = (x * s).toInt()
        lp.topMargin = (y * s).toInt()
        parent.addView(v, lp)
    }

    private fun placeWrap(parent: ViewGroup, v: View, x: Float, y: Float) {
        val lp = FrameLayout.LayoutParams(-2, -2)
        lp.gravity = Gravity.TOP or Gravity.LEFT
        lp.leftMargin = (x * s).toInt()
        lp.topMargin = (y * s).toInt()
        parent.addView(v, lp)
    }

    private fun card(x: Float, y: Float, w: Float, hh: Float, color: Int): FrameLayout {
        val c = FrameLayout(this)
        c.setBackground(round(color, 20f))
        place(board!!, c, x, y, w, hh)
        return c
    }

    private fun icon(name: String, size: Float): ImageView {
        val v = ImageView(this)
        v.setImageBitmap(asset("ic/" + name + ".png"))
        v.scaleType = ImageView.ScaleType.FIT_CENTER
        if (ICON != 0xFFFFFFFF.toInt()) v.setColorFilter(ICON)
        return v
    }

    private fun circleIcon(name: String, d: Float, ic: Float, color: Int): FrameLayout {
        val f = FrameLayout(this)
        val g = GradientDrawable()
        g.setShape(GradientDrawable.OVAL)
        g.setColor(color)
        f.setBackground(g)
        val lp = FrameLayout.LayoutParams((ic * s).toInt(), (ic * s).toInt())
        lp.gravity = Gravity.CENTER
        val iv = icon(name, ic)
        if (color == RED) iv.clearColorFilter()
        f.addView(iv, lp)
        return f
    }

    private fun asset(path: String): Bitmap? {
        var b = iconCache[path]
        if (b != null) return b
        try {
            val input = assets.open(path)
            b = BitmapFactory.decodeStream(input)
            input.close()
            iconCache[path] = b!!
        } catch (e: Exception) {
            b = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        }
        return b
    }

    private fun toast(m: String) {
        Toast.makeText(this, I18n.t(m), Toast.LENGTH_LONG).show()
    }

    // ───────────────────────── reloj, GPS, audio ─────────────────────────

    private fun updateClock() {
        updateIdleClock()
        if (timeTv == null) return
        val now = Date()
        val fmt = prefs!!.getString("clock", "auto")
        val h24 = "24" == fmt || ("auto" == fmt && android.text.format.DateFormat.is24HourFormat(this))
        timeTv!!.setText(I18n.sdf(if (h24) "HH:mm" else "h:mm a").format(now))
        if ((cardsClock || ckClock || mgClock) && !h24) {
            // Premium Cards: la hora llena la tarjeta; «a. m.»/«PM» en pequeño para que quepa (Sport Cockpit: un poco)
            val tt = timeTv!!.text.toString()
            val sp = tt.indexOf(' ')
            if (sp > 0) {
                val ss = android.text.SpannableString(tt)
                ss.setSpan(android.text.style.RelativeSizeSpan(if (cardsClock) 0.34f else if (mgClock) 0.37f else 0.75f), sp, tt.length, 0)
                timeTv!!.setText(ss)
            }
        }
        val d = I18n.sdf(if (ckClock || mgClock || (vertical && !(premium && !mapOnly))) "EEE d MMM" else I18n.datePattern()).format(now)
        dateTv!!.setText(d.substring(0, 1).toUpperCase(I18n.loc) + d.substring(1))
        greetTv!!.setText(greetingText())
    }

    /** «Buenos días/Buenas tardes/Buenas noches, <nombre>» en el idioma del launcher (inicio y bienvenida). */
    private fun greetingText(): String {
        val hr = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val saludo = I18n.t(if (hr >= 5 && hr < 12) "Buenos días" else (if (hr >= 12 && hr < 19) "Buenas tardes" else "Buenas noches"))
        val nombre = prefs!!.getString("user_name", "")!!.trim()
        return if (nombre.length > 0) saludo + ", " + nombre else saludo
    }

    private val gpsListener: LocationListener = object : LocationListener {
        override fun onLocationChanged(l: Location) {
            if (!validLoc(l)) return   // 0,0 sin señal (#37): cuenta como «sin GPS»
            lastFix = SystemClock.elapsedRealtime()
            lastFixAny = lastFix
            setGps(true, if (l.hasSpeed()) l.speed * 3.6f else 0f)
            feedMap(l)
            sunSpot(l.latitude, l.longitude)
            saveLoc(l)
        }

        override fun onStatusChanged(p: String?, st: Int, e: Bundle?) { }

        override fun onProviderEnabled(p: String) { }

        override fun onProviderDisabled(p: String) { setGps(false, 0f) }
    }

    /** Ubicación por red (WiFi/datos): solo para ubicar el mapa mientras llega el GPS. */
    private val netListener: LocationListener = object : LocationListener {
        override fun onLocationChanged(l: Location) { if (lastFix == 0L && validLoc(l)) feedMap(l) }

        override fun onStatusChanged(p: String?, st: Int, e: Bundle?) { }

        override fun onProviderEnabled(p: String) { }

        override fun onProviderDisabled(p: String) { }
    }

    private fun startGps() {
        if (gpsStartAt == 0L) gpsStartAt = SystemClock.elapsedRealtime()
        try {
            lm!!.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0f, gpsListener)
            try { lm!!.requestLocationUpdates(LocationManager.NETWORK_PROVIDER, 10000, 0f, netListener) } catch (ignored: Throwable) { }
        } catch (e: Exception) {
            setGps(false, 0f)
        }
    }

    private fun stopGps() {
        try { lm!!.removeUpdates(gpsListener) } catch (ignored: Exception) { }
        try { lm!!.removeUpdates(netListener) } catch (ignored: Exception) { }
    }

    private var lastKmh = 0f
    private var lastOk = false

    private fun setGps(ok: Boolean, kmh: Float) {
        lastKmh = kmh
        lastOk = ok
        if (!ok && speedTv != null) lastFix = 0
        showSpeed()
    }

    /**
     * 2.29: con el escáner OBD-II conectado, el velocímetro del inicio usa la velocidad del carro (más exacta y sin el
     * retraso del GPS, también en túneles). Sin datos frescos del escáner (menos de 3 s) vuelve solo al GPS.
     * El auto simulado no cuenta, para no mostrar una velocidad falsa (salvo en StradaOS Prueba con «obd-vel-demo:1»).
     * Devuelve km/h o NaN.
     */
    private fun obdKmh(): Float {
        if (!obdOn() || !prefs!!.getBoolean("obd_speed", true) || Obd.status != Obd.LIVE || !Obd.SPEED.has()) return Float.NaN
        if (SystemClock.elapsedRealtime() - Obd.SPEED.at > 3000) return Float.NaN
        if (obdDemoAddr()) return Float.NaN
        return Obd.SPEED.value
    }

    private var obdSpeedDemo = false
    private var speedFromObd = false

    /** Revoluciones en digital de la tarjeta del vehículo de Carbono (null en los demás temas). */
    private var carbRpm: Carbono.Rpm? = null

    /** RPM del escáner para el cuentarrevoluciones junto al velocímetro; NaN si está apagado o no hay lectura reciente. */
    private fun obdRpm(): Float {
        if (!prefs!!.getBoolean("speedo_rpm", false) || !obdOn() || Obd.status != Obd.LIVE || !Obd.RPM.has()) return Float.NaN
        if (SystemClock.elapsedRealtime() - Obd.RPM.at > 3000) return Float.NaN
        if (obdDemoAddr()) return Float.NaN   // el auto simulado no cuenta, igual que la velocidad
        return Obd.RPM.value
    }

    private fun showRpm() {
        val r = obdRpm()
        carGauge?.setRpm(r)
        mapGauge?.setRpm(r)
        faroGauge?.setRpm(r)
        ckGauge?.setRpm(r)
        mgGauge?.setRpm(r)
        carbRpm?.set(r)
    }

    private fun showSpeed() {
        val ob = obdKmh()
        val fromObd = !ob.isNaN()
        speedFromObd = fromObd
        val ok = fromObd || lastOk
        val kmh = if (fromObd) ob else lastKmh
        var conv = if (useMph()) kmh * 0.621371f else kmh
        if (!fromObd) conv = speedFix(conv)      // la corrección del velocímetro es para el GPS
        if (idleView != null) {
            val iv = conv
            if (idleSpeedTv != null) idleSpeedTv!!.setText(if (ok) Math.round(if (kmh < 2) 0f else iv).toString() else "--")
            if (idleGauge != null) idleGauge!!.setSpeed(if (kmh < 2) 0f else iv, ok)
        }
        if (ppanel != null) ppanel!!.setSpeed(if (kmh < 2) 0f else conv, ok)
        if (speedTv == null) return
        val v = conv
        speedTv!!.setText(if (ok) Math.round(if (kmh < 2) 0f else v).toString() else "--")
        carGauge?.setSpeed(if (kmh < 2) 0f else v, ok)
        mapGauge?.setSpeed(if (kmh < 2) 0f else v, ok)
        val fg = faroGauge
        if (fg != null) {
            fg.setSpeed(if (kmh < 2) 0f else v, ok)
            val lim = if (Nav.active != null && Nav.curSpeedLimitKmh > 0)
                (if (useMph()) Math.max(5, (Math.round((Nav.curSpeedLimitKmh / 1.60934) / 5.0) * 5).toInt()) else Nav.curSpeedLimitKmh) else 0
            fg.setLimit(lim)
        }
        mgGauge?.setSpeed(if (kmh < 2) 0f else v, ok)
        if (mgSpeedHead != null) mgSpeedHead!!.setText(I18n.t("Velocidad") + " · " + (if (fromObd) "OBD" else "GPS"))
        val cg = ckGauge
        if (cg != null) {
            cg.setSpeed(if (kmh < 2) 0f else v, ok)
            cg.setLimit(if (Nav.active != null && Nav.curSpeedLimitKmh > 0)
                (if (useMph()) Math.max(5, (Math.round((Nav.curSpeedLimitKmh / 1.60934) / 5.0) * 5).toInt()) else Nav.curSpeedLimitKmh) else 0)
        }
        if (topSpeedTv != null) topSpeedTv!!.setText((if (ok) Math.round(if (kmh < 2) 0f else v).toString() else "--") + " " + (if (useMph()) "mph" else "km/h"))
        val gs = if (ok) 0 else gpsState()
        gpsTv!!.setText(if (fromObd) "OBD" else if (ok) "GPS" else I18n.t(if (gs == 1) "Sin permiso" else if (gs == 2) "GPS apagado" else "Buscando GPS"))
        gpsDot!!.setBackground(round(if (ok) 0xFF3DDC84.toInt() else MUTED, 4f))
        updateMapTag()
    }

    private fun mediaClick(code: Int): View.OnClickListener {
        return View.OnClickListener { _ ->
            val which = if (code == KeyEvent.KEYCODE_MEDIA_NEXT) 1 else if (code == KeyEvent.KEYCODE_MEDIA_PREVIOUS) -1 else 0
            var done = false

            if (mediaWatcher != null && "ms" == curOrigin) {
                try { done = mediaWatcher!!.command(which) } catch (ignored: Throwable) { }
            }
            if (!done && which == 0) done = startMusicApp()
            if (!done && !sendBtCommand(code)) sendMediaKey(code)
            h.postDelayed({ updatePlayIcon() }, 600)
        }
    }

    /**
     * ▶ sin nada sonando ni ninguna app de música activa (Android 5+, issue #2): le pide reproducir a la app de música
     * preferida con su receptor de teclas multimedia y, si en 2,5 s no suena nada, la abre. En Android 4 no se usa:
     * ahí ▶ es lo que pasa el sonido de la radio al Bluetooth.
     */
    private fun startMusicApp(): Boolean {
        if (SDK < 21 || "Bluetooth" == curSource || "Android Auto" == curSource) return false
        if (mediaWatcher != null && mediaWatcher!!.hasSession()) return false
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        if (am.isMusicActive()) return false
        // 2.30 (#50): con Android Auto o CarPlay conectado la música viene del celular; arrancar la app de la pantalla
        // hacía sonar dos canciones a la vez. ▶ queda como tecla multimedia normal.
        if (projectionActive()) { BtBridge.log("▶ no abre la app de música: Android Auto / CarPlay conectado"); return false }
        val saved = prefs.getString("music_app", null)
        val cn = if (saved != null) ComponentName.unflattenFromString(saved) else null
        val pkg = if (cn != null) cn.packageName else firstInstalled(MUSIC_PKGS)
        if (pkg == null) return false
        val t = SystemClock.uptimeMillis()
        for (a in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            val i = Intent(Intent.ACTION_MEDIA_BUTTON)
            i.setPackage(pkg)
            i.putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(t, t, a, KeyEvent.KEYCODE_MEDIA_PLAY, 0))
            try { sendBroadcast(i) } catch (ignored: Throwable) { }
        }
        h.postDelayed({
            if (am.isMusicActive()) return@postDelayed
            if (!launchSaved("music_app")) launchPkg(pkg)
        }, 2500)
        return true
    }

    /**
     * Android Auto o CarPlay sonando: Open Headunit vivo, celular por USB en modo Android Auto, o una app de proyección
     * (ZLink, AutoKit…) con notificación multimedia. Una app de proyección solo abierta, esperando el celular, no cuenta.
     */
    private fun projectionActive(): Boolean {
        try {
            if (aaRunning()) return true
            if (aaUsbState() == 1) return true
            return Projection.media.isNotEmpty()
        } catch (e: Throwable) {
            return false
        }
    }

    /** Si suena Bluetooth, controla directamente la app Bluetooth de fábrica (com.clw.btmusic). */
    private fun sendBtCommand(code: Int): Boolean {
        if ("Bluetooth" != curSource) return false
        if (bt != null && bt!!.command(if (code == KeyEvent.KEYCODE_MEDIA_NEXT) 1 else if (code == KeyEvent.KEYCODE_MEDIA_PREVIOUS) -1 else 0)) {
            h.postDelayed({ if (bt != null) bt!!.refresh() }, 700)
            return true
        }
        // 2.47: pantallas TW / Topway (com.tw.bt): por el servicio de comandos del equipo
        if (Tw.present && Tw.command(this, if (code == KeyEvent.KEYCODE_MEDIA_NEXT) 1 else if (code == KeyEvent.KEYCODE_MEDIA_PREVIOUS) -1 else 0)) return true
        if (!clwBt) return false // sin la app de Clinkway (issue #30)
        val a = if (code == KeyEvent.KEYCODE_MEDIA_NEXT) "com.clw.btmusic.next"
                else if (code == KeyEvent.KEYCODE_MEDIA_PREVIOUS) "com.clw.btmusic.previous" else "com.clw.btmusic.togglepause"
        try {
            val i = Intent(a)
            i.setClassName("com.clw.btmusic", "com.clw.btmusic.BTPlaybackService")
            return startService(i) != null
        } catch (e: Throwable) {
            return false
        }
    }

    private fun sendMediaKey(code: Int) {
        val t = SystemClock.uptimeMillis()
        val down = KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0)
        val up = KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0)
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        try {
            val m = AudioManager::class.java.getMethod("dispatchMediaKeyEvent", KeyEvent::class.java)
            m.invoke(am, down)
            m.invoke(am, up)
            return
        } catch (ignored: Throwable) { }
        val i1 = Intent(Intent.ACTION_MEDIA_BUTTON)
        i1.putExtra(Intent.EXTRA_KEY_EVENT, down)
        sendOrderedBroadcast(i1, null)
        val i2 = Intent(Intent.ACTION_MEDIA_BUTTON)
        i2.putExtra(Intent.EXTRA_KEY_EVENT, up)
        sendOrderedBroadcast(i2, null)
    }

    private fun updatePlayIcon() {
        if (playIc == null) return
        val am = getSystemService(AUDIO_SERVICE) as AudioManager
        val on = playingState ?: am.isMusicActive()
        playIc!!.setImageBitmap(asset(if (on) "ic/pause.png" else "ic/play_arrow.png"))
        if (ckDot != null) ckDot!!.visibility = if (on) View.VISIBLE else View.INVISIBLE
    }

    // ───────────────────────── pista en reproducción ─────────────────────────

    private fun showTrack(t: NowPlaying.Track) {
        val now = SystemClock.elapsedRealtime()
        if ("bt" == t.origin && t.positionMs >= 0) { btPosMs = t.positionMs; btPosAt = now }
        // Pantalla HCN con una canción local sonando (issue #5): el celular conectado por Bluetooth manda su canción
        // aunque esté en pausa; no reemplaza la del equipo. Al cambiar de fuente, el equipo borra el archivo y entra.
        if ("bt" == t.origin && "hcn" == curOrigin && Hcn.blocksBt()) return
        var hasContent = t.title != null || t.artist != null
        // Un aviso sin pista de otra fuente (p. ej. el sistema cuando entra la cámara de reversa)
        // no debe borrar ni pausar lo que muestra la fuente actual.
        if (curOrigin != null && curOrigin != t.origin && !hasContent) return
        // Con Android Auto conectado el celular manda la misma canción también por Bluetooth (AVRCP), a cada segundo
        // y a veces sin título (solo tiempo o estado). Mientras Android Auto sea la fuente, Bluetooth solo aporta
        // tiempo y estado: nunca cambia la etiqueta ni borra la pista. Antes esos avisos sin título ponían
        // «Bluetooth» y la notificación de Open Headunit volvía a poner «Android Auto»: la etiqueta titilaba.
        // Al quitar el cable, la canción de Bluetooth (cada 2 s) puede llegar antes que checkAaGone: antes cambiaba la
        // etiqueta a «Bluetooth» y la carátula de Android Auto se quedaba (Andrés, 16 nov.). Primero se hace la
        // desconexión completa (carátula fuera, registro, app Bluetooth) y después sigue lo de Bluetooth.
        if ("bt" == t.origin && "Android Auto" == curSource && "rcc" != curOrigin && !aaRunning())
            checkAaGone(false)
        val aaOwns = "rcc" == curOrigin || ("Android Auto" == curSource && aaRunning())
        // La canción vino de la notificación de Open Headunit (celular solo por cable, sin Bluetooth): lo que mande
        // Bluetooth con otro título es de otro celular o lo que la app Bluetooth recordaba. No lo reemplaza.
        // Excepción: Android Auto en pausa y el Bluetooth sí está sonando otra cosa.
        if ("aa" == curOrigin && "bt" == t.origin && aaRunning()
                && (t.clear || (t.title != null && !sameTitle(t.title, NotifArt.lastTitle)
                    && !textsMatch(NotifArt.lastTexts, t.title)))) {
            val aaPaused = NotifArt.lastPlaying == false || now - NotifArt.lastAt > 60000
            if (t.clear || !aaPaused || t.playing != true) return
        }
        if (aaOwns && "bt" == t.origin) {
            if (t.clear) return
            if (t.polled && t.playing == false) t.playing = null // estado local del servicio, no el real
            if (t.title == null || sameTitle(t.title, curTitle)) {
                t.title = null
                t.source = null
                t.artist = null
                hasContent = false
            } else if ("Android Auto" == curSource) {
                // Canción nueva: la notificación de Open Headunit suele llegar un instante después.
                // Se mantiene «Android Auto» unos segundos; si no llega, pasa a Bluetooth.
                t.source = null
                aaWaitTitle = t.title
                h.removeCallbacks(aaWait)
                h.postDelayed(aaWait, 5000)
            }
        }
        if (hasContent && !t.clear) curOrigin = t.origin
        if (t.clear) {
            curOrigin = null
            curTitle = null; curArtist = null; curSource = null
            curArt = null
            durMs = -1
            posKnown = false
            playingState = false
            renderTrack()
            return
        }
        val newTrack = t.title != null && t.title != curTitle
        if (newTrack) {
            posBaseMs = 0
            posBaseAt = now
            posKnown = true
            posSrc = "canción nueva"
            durMs = -1
            if (!t.artSet) curArt = null
            // ¿La notificación de Open Headunit ya trae la carátula de esta canción?
            if (!t.artSet && NotifArt.lastArt != null && textsMatch(NotifArt.lastTexts, t.title) && aaRunning()) {
                curArt = NotifArt.lastArt
                t.source = "Android Auto"
                aaWaitTitle = null
                h.removeCallbacks(aaWait)
            }
        }
        if (t.title != null) curTitle = t.title
        if (t.artist != null) curArtist = t.artist
        if (t.source != null) curSource = t.source
        if (t.durationMs > 0) durMs = t.durationMs
        if (t.artSet) curArt = t.art
        var pos = currentPos()
        if (t.positionMs >= 0) {
            // Con Android Auto, el tiempo bueno es el de la notificación de Open Headunit: si otra fuente (Bluetooth)
            // manda uno que se aleja más de 3 s, es el que no se corrigió al adelantar en el celular y se ignora.
            val aa = if ("aa" == t.origin) -1L else aaPosNow()
            if (aa >= 0 && Math.abs(t.positionMs - aa) > 3000) { pos = aa; posKnown = true; posSrc = "Android Auto" }
            else { pos = t.positionMs; posKnown = true; posSrc = t.origin.toString() }
        }
        if (t.playing != null) {
            playingState = t.playing
        }
        posBaseMs = pos
        posBaseAt = now
        renderTrack()
    }

    /**
     * Android Auto sigue conectado: Open Headunit corriendo y, además, el celular conectado por USB en modo
     * Android Auto (o, si nunca se vio por USB, p. ej. inalámbrico, una notificación de Open Headunit reciente).
     * Open Headunit sigue corriendo después de quitar el cable, así que el proceso solo no basta.
     * Se revisa cada 3 s como máximo.
     */
    private fun aaRunning(): Boolean {
        if (aaSim) return true
        val now = SystemClock.elapsedRealtime()
        if (now - aaCheckedAt > 3000) {
            aaCheckedAt = now
            var alive = processRunning(PKG_HUR)
            if (alive) {
                val usb = aaUsbState()
                if (usb == 1) aaUsbSeen = true
                else if (usb == 0) alive = !aaUsbSeen && NotifArt.lastAt > 0 && now - NotifArt.lastAt < 15000
            }
            aaRunningCached = alive
        }
        return aaRunningCached
    }

    /** 1 = hay un celular por USB en modo Android Auto (accesorio de Google), 0 = no hay, -1 = no se puede saber. */
    private fun aaUsbState(): Int {
        try {
            val um = getSystemService(USB_SERVICE) as android.hardware.usb.UsbManager?
            if (um == null) return -1
            val list = um.deviceList ?: return -1
            for (d in list.values)
                if (d.vendorId == 0x18D1 && d.productId >= 0x2D00 && d.productId <= 0x2D05) return 1
            return 0
        } catch (e: Throwable) {
            return -1
        }
    }
    private var aaUsbSeen = false

    /**
     * Si Android Auto tenía la canción y se desconectó (se quitó el cable), la fuente pasa a Bluetooth y, si está
     * activado, abre un instante la app de música Bluetooth para que el sonido vuelva al Bluetooth.
     */
    private fun checkAaGone(now: Boolean) {
        if ("Android Auto" != curSource || "rcc" == curOrigin) return
        if (now) aaCheckedAt = 0
        if (aaRunning()) return
        BtBridge.log("Android Auto se desconectó")
        aaWaitTitle = null
        h.removeCallbacks(aaWait)
        if ("aa" == curOrigin) {
            // La canción solo venía por Android Auto: se borra y entra lo que tenga Bluetooth (si hay).
            curOrigin = null
            curTitle = null; curArtist = null; curSource = null
            durMs = -1
            posKnown = false
            playingState = false
        } else curSource = "Bluetooth"
        curArt = null
        renderTrack()
        if (bt != null && bt!!.isConnected()) bt!!.refresh()
        if (prefs.getBoolean("aa_off_bt", true) && (clwBt || btMusicApp() != null)) {
            btRouted = false
            openBtAudioApp(false)
        }
    }

    private val usbOffReceiver: BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            h.postDelayed({ checkAaGone(true) }, 1500)
        }
    }
    private var aaCheckedAt = 0L
    private var aaRunningCached = false
    private var aaWaitTitle: String? = null

    /** Si la canción nueva no llegó por la notificación de Android Auto, la fuente pasa a Bluetooth. */
    private val aaWait: Runnable = object : Runnable {
        override fun run() {
            val w = aaWaitTitle
            aaWaitTitle = null
            if (w == null || "Android Auto" != curSource || !sameTitle(w, curTitle)) return
            curSource = "Bluetooth"
            curArt = null
            renderTrack()
        }
    }

    /**
     * Notificación de Open Headunit. Si es la canción que ya se muestra, pone la carátula (y «Android Auto»).
     * Si es otra canción y Android Auto está conectado, la notificación pasa a ser la fuente: es el caso del
     * celular conectado solo por cable, sin Bluetooth, donde el título nunca llega por Bluetooth.
     */
    private fun applyAaNotif(art: Bitmap?, texts: List<String?>) {
        val now = SystemClock.elapsedRealtime()
        val nt = NotifArt.lastTitle
        val fresh = nt != null && NotifArt.lastAt > 0 && now - NotifArt.lastAt < 15000
        val match = curTitle != null && (sameTitle(nt, curTitle) || textsMatch(texts, curTitle))
        if (!match) {
            if (!fresh || "rcc" == curOrigin || "ms" == curOrigin || !aaRunning()) return
            BtBridge.log("Android Auto: " + nt)
            curOrigin = "aa"
            curTitle = nt
            curArtist = NotifArt.lastArtist
            curSource = "Android Auto"
            curArt = art
            durMs = if (NotifArt.lastDurMs > 0) NotifArt.lastDurMs else -1L
            posBaseMs = Math.max(0L, NotifArt.lastPosMs)
            posBaseAt = now
            posKnown = NotifArt.lastPosMs >= 0
            if (posKnown) posSrc = "Android Auto"
            if (NotifArt.lastPlaying != null) playingState = NotifArt.lastPlaying
            aaWaitTitle = null
            h.removeCallbacks(aaWait)
            renderTrack()
            return
        }
        val own = "aa" == curOrigin
        // Al quitar el cable Open Headunit manda una última notificación: sin Android Auto no se pone su carátula.
        if (!aaRunning()) return
        if (art == null && !own) {
            // sin carátula no cambia la etiqueta ni la carátula, pero el tiempo sí se corrige
            if (fresh && aaFixPos(now)) renderTrack()
            return
        }
        if (aaWaitTitle != null && sameTitle(aaWaitTitle, curTitle)) { aaWaitTitle = null; h.removeCallbacks(aaWait) }
        if (art != null) curArt = art
        curSource = "Android Auto"
        if (own && fresh) {
            // Sin Bluetooth, el tiempo y el estado también salen de la notificación.
            if (curArtist == null && NotifArt.lastArtist != null) curArtist = NotifArt.lastArtist
            if (NotifArt.lastDurMs > 0) durMs = NotifArt.lastDurMs
            if (NotifArt.lastPosMs >= 0) { posBaseMs = NotifArt.lastPosMs; posBaseAt = now; posKnown = true; posSrc = "Android Auto" }
            if (NotifArt.lastPlaying != null) playingState = NotifArt.lastPlaying
        } else if (fresh) {
            aaFixPos(now)
        }
        renderTrack()
    }

    /**
     * La canción llega por otra fuente (el control remoto de Open Headunit, «rcc», o Bluetooth), que no trae el
     * tiempo o no lo corrige al adelantar desde el celular (Andrés, 18 nov.: adelantó de 0:46 a 2:34 y StradaOS
     * siguió en 1:11). La notificación de Open Headunit sí lo trae cada segundo: si se aleja más de 3 s de lo que
     * cuenta StradaOS, manda la notificación. Con 3 s de margen no se mueve por el redondeo. Devuelve si corrigió.
     */
    private fun aaFixPos(now: Long): Boolean {
        if (NotifArt.lastPosMs < 0) return false
        if (durMs <= 0 && NotifArt.lastDurMs > 0) durMs = NotifArt.lastDurMs
        if (posKnown && Math.abs(currentPos() - NotifArt.lastPosMs) <= 3000) return false
        posBaseMs = NotifArt.lastPosMs
        posBaseAt = now
        posKnown = true
        posSrc = "Android Auto (corregido)"
        return true
    }

    /** Tiempo de la notificación de Open Headunit si es de la canción actual y de hace 5 s o menos; si no, -1. */
    private fun aaPosNow(): Long {
        if (NotifArt.lastPosMs < 0 || NotifArt.lastAt == 0L || curTitle == null) return -1
        val age = SystemClock.elapsedRealtime() - NotifArt.lastAt
        if (age > 5000 || !aaRunning()) return -1
        if (!sameTitle(NotifArt.lastTitle, curTitle) && !textsMatch(NotifArt.lastTexts, curTitle)) return -1
        return NotifArt.lastPosMs + (if (NotifArt.lastPlaying == false) 0L else age)
    }

    private fun showPlayerDiag() {
        val msg = "Fuente: " + (curOrigin ?: "—") + " / " + (curSource ?: "—") +
            "\nPista: " + curTitle + " — " + curArtist +
            "\nCarátula: " + (if (curArt != null) curArt!!.width.toString() + "x" + curArt!!.height else "no") +
            "\nCarátula de internet: " + (if (prefs.getBoolean("cover_online", false)) CoverFetch.lastInfo +
                (if (coverArt != null) " · en pantalla " + coverArt!!.width + "x" + coverArt!!.height else "") else "apagada") +
            "\nTiempo en StradaOS: " + (currentPos() / 1000) + "/" + (durMs / 1000) + " s · " + posSrc +
            "\nÚltimo tiempo por Bluetooth: " + (if (btPosMs < 0) "ninguno"
                else (btPosMs / 1000).toString() + " s, hace " + ((SystemClock.elapsedRealtime() - btPosAt) / 1000) + " s") +
            "\n\nLector de notificaciones (accesibilidad): " + (if (NotifArt.running) "ACTIVO" else "apagado") +
            "\nÚltima notificación de Open Headunit: " + (if (NotifArt.lastAt == 0L) "ninguna"
                else ((SystemClock.elapsedRealtime() - NotifArt.lastAt) / 1000).toString() + " s, carátula " +
                (if (NotifArt.lastArt != null) "sí" else "no") + ", textos " + NotifArt.lastTexts +
                "\n  leída: «" + NotifArt.lastTitle + "» — " + NotifArt.lastArtist +
                " · " + (NotifArt.lastPosMs / 1000) + "/" + (NotifArt.lastDurMs / 1000) + " s · " +
                (if (NotifArt.lastPlaying == null) "estado ?" else if (NotifArt.lastPlaying == true) "sonando" else "en pausa")) +
            "\nOpen Headunit corriendo: " + (if (processRunning(PKG_HUR)) "sí" else "no") +
            " · celular por USB en modo Android Auto: " + (if (aaUsbState() == 1) "sí" else if (aaUsbState() == 0) "no" else "no se sabe") +
            "\nAndroid Auto conectado (para StradaOS): " + (if (aaRunning()) "sí" else "no") +
            "\nApps de Android Auto / CarPlay con notificación: " + Projection.describe(Projection.any) +
            " · multimedia: " + Projection.describe(Projection.media) +
            "\n▶ sin nada sonando abre tu app de música: " + (if (projectionActive()) "no (Android Auto / CarPlay conectado)" else "sí") +
            "\n\nMúsica de cualquier app (Android 5+): " + (if (SDK < 21) "no aplica en este Android"
                else "acceso a notificaciones " + (if (Modern.notificationAccess(this)) "SÍ" else "NO") + " · lector conectado " + (if (MediaListener.connected) "sí" else "no") +
                "\nSonido de música en el sistema: " + (if ((getSystemService(AUDIO_SERVICE) as AudioManager).isMusicActive()) "sí" else "no") +
                "\nSesiones multimedia: " + MediaWatcher.report()) +
            "\n\n" + Hcn.report() +
            "\n" + Tw.report() +
            "\nBluetooth del sistema (AVRCP): " + (if (NowPlaying.avrcpAt == 0L) "ningún aviso"
                else NowPlaying.avrcpCount.toString() + " avisos, el último hace " + ((SystemClock.elapsedRealtime() - NowPlaying.avrcpAt) / 1000) +
                " s: " + NowPlaying.avrcpLast) +
            "\nApp Bluetooth conectada: " + (if (bt != null && bt!!.isConnected()) "sí" else "no") +
            "\nAudio Bluetooth automático: " + (if (clwBt) (if (btAutoOn()) "activado" else "desactivado") else "no aplica (otra marca)") +
            (if (clwBt) "" else "\nApp de música Bluetooth: " + (if (btMusicApp() != null) btMusicApp()!!.packageName else "no encontrada") +
                " · abrir al conectar: " + (if (prefs.getBoolean("bt_open_connect", false)) "sí" else "no")) +
            "\nSonido en Bluetooth (estimado): " + (if (btRouted) "sí" else "no") + " · app al frente: " + topPackage() +
            "\nActivaciones: " + BtBridge.activations +
            "\n\nEventos Bluetooth:\n" + BtBridge.logText()
        TB(this, dlg()).diag()
            .setTitle("Diagnóstico del reproductor")
            .setMessage(msg)
            .setPositiveButton("OK", null)
            .setNeutralButton("Accesibilidad") { d, w -> openAccessibility() }
            .setNegativeButton("Exportar app Bluetooth") { d, w -> btExport() }
            .show()
    }

    // ───────────────────────── exportar la app Bluetooth de fábrica (2.38, #79) ─────────────────────────

    private var btExportPending: List<BtExport.App>? = null

    private fun btExport() {
        // Android 6 a 9: permiso para escribir en la memoria (en Android 10+ se usa el selector de archivos)
        if (SDK >= 23 && SDK <= 28 && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE), REQ_BTEXP_W)
            return
        }
        btExport0()
    }

    /** Elegir qué apps: todas las de fábrica parecidas (recomendado) o una sola. */
    private fun btExport0() {
        if (isFinishing) return
        val g = btMusicApp()
        val apps: List<BtExport.App> = BtExport.candidates(this, if (clwBt) BtBridge.PKG else g?.packageName)
        if (apps.isEmpty()) { toast("No se encontraron apps de Bluetooth de fábrica"); return }
        var total = 0L
        for (a in apps) total += a.size
        val items = Array<CharSequence>(apps.size + 1) { "" }
        items[0] = I18n.t("Todas las de Bluetooth y música de fábrica (recomendado)") + "\n" + apps.size + " apps · " + mb(total)
        for (i in apps.indices) {
            val a = apps[i]
            items[i + 1] = a.label + (if (a.guessed) "  ★ " + I18n.t("detectada") else "") + "\n" + a.pkg + " · " + mb(a.size)
        }
        TB(this, dlg()).raw().wide()
            .setTitle(I18n.t("¿Qué app exportar?"))
            .setItems(items) { d, w ->
                btExportWhere(if (w == 0) apps else java.util.Collections.singletonList(apps[w - 1]))
            }
            .setNegativeButton(I18n.t("Cancelar"), null)
            .show()
    }

    /** Elegir dónde: la memoria de la pantalla o una USB conectada. */
    private fun btExportWhere(apps: List<BtExport.App>) {
        val roots = ArrayList<File>()
        val items = ArrayList<String>()
        roots.add(Backup.primary())
        items.add(I18n.t("Memoria de la pantalla") + "\n" + File(Backup.primary(), "StradaDiag").absolutePath)
        for (u in Backup.removable(this)) {
            roots.add(u)
            items.add(I18n.t("Memoria USB") + "  ·  " + u.name + "\n" + File(u, "StradaDiag").absolutePath)
        }
        // selector de archivos de Android (4.4+); en Android 10+ es el único camino a una carpeta a la vista sin permisos
        var doc: Intent? = null
        if (SDK >= 19) {
            val d = Intent("android.intent.action.CREATE_DOCUMENT")
            d.addCategory(Intent.CATEGORY_OPENABLE)
            d.setType("application/zip")
            d.putExtra(Intent.EXTRA_TITLE, BtExport.zipName())
            doc = d
            try { if (packageManager.resolveActivity(d, 0) == null) doc = null } catch (e: Throwable) { doc = null }
        }
        val fdoc = doc
        if (fdoc != null && SDK >= 29) { btExportPick(apps, fdoc); return }
        if (fdoc != null) items.add(I18n.t("Elegir otra carpeta…"))
        if (items.size == 1) { btExportRun(apps, roots[0]); return }
        TB(this, dlg()).raw().wide()
            .setTitle(I18n.t("¿Dónde guardar el archivo?"))
            .setItems(Array<CharSequence>(items.size) { items[it] }) { d, w ->
                if (w < roots.size) btExportRun(apps, roots[w])
                else btExportPick(apps, fdoc)
            }
            .setNegativeButton(I18n.t("Cancelar"), null)
            .show()
    }

    private fun btExportPick(apps: List<BtExport.App>, doc: Intent?) {
        btExportPending = apps
        try { startActivityForResult(doc, REQ_BTEXP_CREATE) }
        catch (e: Throwable) { btExportRun(apps, Backup.primary()) }   // sin selector: a la memoria de la pantalla
    }

    /** El archivo elegido en el selector de Android. */
    private fun btExportDocument(uri: Uri) {
        val apps = btExportPending
        btExportPending = null
        if (apps == null) return
        toast("Exportando… puede tardar un minuto")
        Thread {
            var r: BtExport.Result
            try { r = BtExport.writeZip(this, apps, contentResolver.openOutputStream(uri)!!) }
            catch (e: Throwable) { r = BtExport.Result(); r.error = e.toString() }
            val fr = r
            val name = uri.lastPathSegment
            val where = name ?: uri.toString()
            h.post { btExportDone(fr, where, if (fr.error == null) fr.bytes else -1L) }
        }.start()
    }

    private fun btExportRun(apps: List<BtExport.App>, root: File) {
        toast("Exportando… puede tardar un minuto")
        Thread {
            val r = BtExport.export(this, apps, root)
            h.post {
                btExportDone(r, r.zip?.absolutePath, if (r.zip != null) r.zip!!.length() else -1L)
            }
        }.start()
    }

    private fun btExportDone(r: BtExport.Result, where: String?, size: Long) {
        if (isFinishing) return
        if (r.error != null || where == null) {
            TB(this, dlg()).raw().setTitle(I18n.t("No se pudo exportar"))
                .setMessage(I18n.t("No se pudo guardar el archivo") + "\n\n" + r.error).setPositiveButton("OK", null).show()
            return
        }
        val msg = I18n.t("Se guardó en:") + "\n" + where + "\n" + r.apps + " apps · " + mb(size) + "\n\n" +
            I18n.t("Adjunta ese archivo .zip en tu reporte de GitHub (o en el mensaje donde te lo pidieron). Si pesa más de 25 MB, súbelo a Google Drive y comparte el enlace.")
        TB(this, dlg()).raw().setTitle(I18n.t("Exportación lista")).setMessage(msg).setPositiveButton("OK", null).show()
    }

    /** «Mostrar sobre otras apps» para abrirse solo al encender (Android 10+, versión de GitHub). */
    private fun askOverlay() {
        TB(this, dlg()).setTitle("Abrir StradaOS al encender")
            .setMessage("Desde Android 10, una app solo puede abrirse sola al encender si tiene el permiso «Mostrar sobre otras apps». StradaOS lo usa únicamente para eso.\n\nEn la ventana que se abre, busca StradaOS y actívalo.")
            .setPositiveButton("Abrir el ajuste") { d, w ->
                try {
                    startActivity(Intent("android.settings.action.MANAGE_OVERLAY_PERMISSION", Uri.parse("package:" + packageName))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Throwable) {
                    try { startActivity(Intent("android.settings.action.MANAGE_OVERLAY_PERMISSION").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    catch (e2: Throwable) { toast("Esta pantalla no tiene ese ajuste") }
                }
            }
            .setNegativeButton("Ahora no") { d, w -> showSettings(settingsCat) }
            .show()
    }

    /** La vuelta a StradaOS usa el servicio de Accesibilidad de StradaOS (el mismo de la carátula de Open Headunit). */
    private fun askGuardAccess() {
        TB(this, dlg()).setTitle("Volver a StradaOS al tocar Inicio")
            .setMessage("Algunas pantallas abren su menú de fábrica al encender o al tocar Inicio aunque StradaOS sea el launcher. Con esto, StradaOS vuelve solo cuando aparece ese menú.\n\nPara verlo, Android pide activar la Accesibilidad de StradaOS («Carátula de Android Auto»). No lee lo que escribes ni guarda ni envía nada. Para entrar al menú de fábrica: Ajustes → Sistema → Abrir el launcher de fábrica.")
            .setPositiveButton("Abrir Accesibilidad") { d, w -> openAccessibility() }
            .setNegativeButton("Ahora no") { d, w -> showSettings(settingsCat) }
            .show()
    }

    private fun openAccessibility() {
        try {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            toast("Activa «Carátula de Android Auto» (StradaOS)")
        } catch (e: Throwable) {
            toast("No se pudo abrir Accesibilidad")
        }
    }

    private fun currentPos(): Long {
        var p = posBaseMs
        if (playingState == true) p += SystemClock.elapsedRealtime() - posBaseAt
        if (durMs > 0 && p > durMs) p = durMs
        return p
    }

    private fun renderTrack() {
        if (trackTv == null) return
        if (curTitle == null && curArtist == null) {
            notifHint = wantsNotifAccess()
            trackTv!!.text = I18n.t(if (notifHint) "Música sonando" else "Nada sonando")
            artistTv!!.text = I18n.t(if (notifHint) "Toca para ver la canción" else "Radio, Bluetooth o USB")
            sourceTv!!.text = ""
            timePosTv!!.text = ""
            playerArt!!.setArt(null)
            playerArt!!.setProgress(-1f)
            if (faroBar != null) faroBar!!.set(-1f)
            if (cdPosTv != null) { cdPosTv!!.text = ""; cdDurTv!!.text = "" }
        } else {
            val aaOff = curSource?.lowercase(ES)?.contains("headunit") == true
                    && ("Conectado".equals(curArtist, ignoreCase = true) || "Connected".equals(curArtist, ignoreCase = true))
            trackTv!!.text = curTitle ?: (if (curSource != null) I18n.t(curSource) else "")
            artistTv!!.text = if (aaOff) I18n.t("Activa «Pista actual de AA» en Open Headunit") else (curArtist ?: "")
            sourceTv!!.text = if (curSource != null) I18n.t(curSource).uppercase(I18n.loc) else ""
            playerArt!!.setArt(if (curArt != null || aaOff) curArt else onlineCover())
            updateProgress()
        }
        if (playIc != null) {
            val on = playingState
                    ?: (getSystemService(AUDIO_SERVICE) as AudioManager).isMusicActive()
            playIc!!.setImageBitmap(asset(if (on) "ic/pause.png" else "ic/play_arrow.png"))
            if (ckDot != null) ckDot!!.visibility = if (on) View.VISIBLE else View.INVISIBLE
        }
    }

    /**
     * Carátula de internet (Ajustes → Música) para la canción que llegó sin ella. Se espera 3 s: la notificación de
     * Open Headunit o la app pueden mandar la suya un instante después, y esa siempre manda.
     */
    private fun onlineCover(): Bitmap? {
        if (curTitle == null || curArtist == null || !prefs.getBoolean("cover_online", false)) return null
        if (curSource?.lowercase(ES)?.contains("radio") == true) return null   // nombre de la emisora, no una canción
        val k = CoverFetch.key(curArtist, curTitle)
        if (k == coverKey) return coverArt
        if (k == coverAsked) return null
        coverAsked = k
        h.postDelayed({
            if (curArt != null || curTitle == null || curArtist == null || k != CoverFetch.key(curArtist, curTitle)) return@postDelayed
            CoverFetch.fetch(this, curArtist, curTitle, object : CoverFetch.Listener {
                override fun onCover(key: String, art: Bitmap?) {
                    if (art == null) return
                    h.post {
                        // queda con su canción: solo se muestra mientras suene esa y la fuente no traiga carátula
                        coverKey = key
                        coverArt = art
                        renderTrack()
                    }
                }
            })
        }, 3000)
        return null
    }

    /**
     * 2.36: prueba de la carátula por internet, paso a paso (MusicBrainz, Cover Art Archive, iTunes y sus imágenes),
     * con la canción que suena. También queda en StradaDiag/caratulas.txt para pedírsela a quien no le funcione.
     */
    private fun testCovers() {
        toast("Probando…")
        val ar = curArtist
        val ti = curTitle
        val head = "Fuente: " + (curSource ?: "—") + "\nPista: " + (ti ?: "—") + " — " + (ar ?: "—") +
            "\nCarátula de la fuente: " + (if (curArt != null) curArt!!.width.toString() + "x" + curArt!!.height + " (con ella no se busca)" else "no") +
            "\nÚltima búsqueda: " + CoverFetch.lastInfo + "\n\n"
        Thread {
            val r = head + CoverFetch.test(this, ar, ti)
            try {
                val d = File(if (Canal.PLAY) Store.root() else android.os.Environment.getExternalStorageDirectory(), "StradaDiag")
                d.mkdirs()
                val o = java.io.FileOutputStream(File(d, "caratulas.txt"))
                o.write(r.toByteArray(Charsets.UTF_8))
                o.close()
            } catch (ignored: Throwable) { }
            h.post {
                if (isFinishing) return@post
                TB(this, dlg()).diag().setTitle("Prueba de carátulas")
                    .setMessage(r + "\n" + I18n.t("Se guarda en StradaDiag/caratulas.txt")).setPositiveButton("OK", null).show()
            }
        }.start()
    }

    private fun updateProgress() {
        updateCardsVol()
        if (cdPosTv != null) {
            val has = playerArt != null && (curTitle != null || curArtist != null) && durMs > 0
            cdPosTv!!.text = if (has && posKnown) fmt(currentPos()) else ""
            cdDurTv!!.text = if (has) fmt(durMs) else ""
        }
        if (playerArt == null || (curTitle == null && curArtist == null)) return
        if (durMs > 0 && posKnown) {
            val p = currentPos()
            playerArt!!.setProgress(p / durMs.toFloat())
            timePosTv!!.text = fmt(p) + "  /  " + fmt(durMs)
            if (faroBar != null) faroBar!!.set(p / durMs.toFloat())
        } else if (durMs > 0) {
            playerArt!!.setProgress(-1f)
            timePosTv!!.text = fmt(durMs)
            if (faroBar != null) faroBar!!.set(-1f)
        } else {
            playerArt!!.setProgress(-1f)
            timePosTv!!.text = ""
            if (faroBar != null) faroBar!!.set(-1f)
        }
    }

    private val progressTick: Runnable = object : Runnable {
        override fun run() {
            updateProgress()
            h.postDelayed(this, 1000)
        }
    }

    // ───────────────────────── configuración ─────────────────────────

    private fun openSettings() { showSettings(C_VEHICLE) }

    private fun usbHelp() {
        TB(this, dlg())
            .setTitle("«Ninguna aplic. funciona con este accesorio USB»")
            .setMessage("Ese aviso lo causa una app de espejo de fábrica (EasyConnection/CarbitLink) que toma el USB antes que la app que elegiste.\n\n1. Desconecta el celular.\n2. Ajustes → Aplicaciones → EasyConnection → «Borrar datos».\n3. Apaga y enciende el carro.\n4. En Open Headunit → USB, si tu celular aparece como «Ignorado», tócalo para permitirlo.")
            .setPositiveButton("Abrir EasyConnection") { d, w ->
                for (p in USB_HOGS) if (installed(p)) {
                    try { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + p)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (ignored: Throwable) { }
                    return@setPositiveButton
                }
                toast("No hay apps de espejo instaladas")
            }
            .setNegativeButton("Cerrar", null).show()
    }

    private fun runDiag() {
        toast("Exportando… puede tardar un minuto")
        Thread {
            val r = Diag.export(this)
            runOnUiThread {
                TB(this, dlg())
                    .setTitle("Diagnóstico listo")
                    .setMessage("Se guardó en:\n" + r + "\n\nCopia la carpeta StradaDiag a una memoria USB y adjúntala en un «issue» del repositorio de StradaOS en GitHub.")
                    .setPositiveButton("OK", null).show()
            }
        }.start()
    }

    private fun clockLabel(): String {
        val c = prefs.getString("clock", "auto")
        return if ("12" == c) "12 horas" else if ("24" == c) "24 horas" else "Automático"
    }

    private fun chooseClock() {
        val opts = arrayOf<CharSequence>("Automático", "12 horas (a.m./p.m.)", "24 horas")
        val vals = arrayOf("auto", "12", "24")
        TB(this, dlg())
            .setTitle("Formato de hora")
            .setItems(opts) { d, w ->
                prefs.edit().putString("clock", vals[w]).apply()
                updateClock()
            }.show()
    }

    fun interface TextCb { fun on(v: String) }

    /** Texto libre en una ventana (nombre de un mantenimiento, etc.). */
    private fun askText(title: String, def: String, cb: TextCb) {
        val et = field()
        et.isSingleLine = true
        et.setText(def)
        et.setSelection(et.text.length)
        val wrap = FrameLayout(this)
        val pad = (20 * s).toInt()
        wrap.setPadding(pad, pad / 2, pad, 0)
        wrap.addView(et)
        TB(this, dlg())
            .setTitle(title)
            .setView(wrap)
            .setPositiveButton("Guardar") { d, w -> cb.on(et.text.toString()) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun editText(key: String, title: String, def: String) {
        val et = field()
        et.isSingleLine = true
        et.setText(prefs.getString(key, def))
        et.setSelection(et.text.length)
        val wrap = FrameLayout(this)
        val pad = (20 * s).toInt()
        wrap.setPadding(pad, pad / 2, pad, 0)
        wrap.addView(et)
        TB(this, dlg())
            .setTitle(title)
            .setView(wrap)
            .setPositiveButton("Guardar") { d, w ->
                prefs.edit().putString(key, et.text.toString().trim()).apply()
                if ("city_manual" == key) refreshWeatherNow()
                if ("map_url" == key) toast("Se aplicará al reiniciar StradaOS")
                if ("tomtom_key" == key || "traffic_url" == key) {
                    if ("tomtom_key" == key && et.text.toString().trim().isNotEmpty()) {
                        prefs.edit().putBoolean("map_traffic", true).apply()
                        toast("Tráfico en vivo activado")
                    }
                    LiveMapView.clearTrafficCache()
                    if (liveMap != null) liveMap!!.invalidate()
                }
                if ("extra_actions" == key) {
                    try { nowPlaying!!.stop(); nowPlaying!!.start() } catch (ignored: Throwable) { }
                }
                builtW = 0
                build(root!!.width, root!!.height)
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // ───────────────────────── universal: asistente, color, foto, CarPlay ─────────────────────────

    private fun rebuild() {
        builtW = 0
        if (root!!.width > 0) build(root!!.width, root!!.height)
    }

    private fun applyAccent() {
        RED = prefs.getInt("accent", 0xFFFE3211.toInt())
        val r = (RED shr 16) and 255
        val g = (RED shr 8) and 255
        val b = RED and 255
        val br = (BG shr 16) and 255
        val bgc = (BG shr 8) and 255
        val bb = BG and 255
        val pct = if (LIGHT) 16 else 18
        RED_DARK = 0xFF000000.toInt() or ((r * pct / 100 + br * (100 - pct) / 100) shl 16) or
            ((g * pct / 100 + bgc * (100 - pct) / 100) shl 8) or (b * pct / 100 + bb * (100 - pct) / 100)
    }

    /** Usuario que actualiza desde una versión anterior: conserva su carro. Usuario nuevo: asistente. */
    private fun migrateOrSetup() {
        if (prefs.getBoolean("setup_done", false)) return
        var upgrade = false
        try {
            val pi = packageManager.getPackageInfo(packageName, 0)
            upgrade = pi.lastUpdateTime - pi.firstInstallTime > 60000
        } catch (ignored: Throwable) { }
        if (upgrade) {
            prefs.edit().putBoolean("setup_done", true).apply()
        } else {
            h.postDelayed({ wizard() }, 600)
        }
    }

    /** Cambia el idioma («auto», «es», «en», «pt», «it», «de», «ms», «ar») y reconstruye la pantalla. */
    private fun setLanguage(code: String) {
        prefs.edit().putString("lang", code).apply()
        I18n.set(this, if ("auto" == code) I18n.system() else code)
        rebuild()
    }

    /** Primer paso del asistente: idioma (preseleccionado el del sistema). */
    private fun wizard() {
        val sel = Math.max(0, java.util.Arrays.asList(*I18n.CODES).indexOf(I18n.lang))
        wizardDlg = TB(this, dlg()).raw()
            .setTitle("Idioma · Language · Langue · Lingua · Sprache · Bahasa · Dil · Nyelv · اللغة")
            .setSingleChoiceItems(arrayOf<CharSequence>(*I18n.NAMES), sel) { d, w ->
                d.dismiss()
                setLanguage(I18n.CODES[w])
                wizardWelcome()
            }
            .setCancelable(false)
            .show()
    }
    private var wizardDlg: android.app.Dialog? = null

    private fun wizardWelcome() {
        TB(this, dlg())
            .setTitle("Bienvenido a StradaOS")
            .setMessage("Vamos a dejar el launcher a tu gusto: tu nombre, tu vehículo, el color y la foto. Toma menos de un minuto y lo puedes cambiar después en el engranaje ⚙.")
            .setPositiveButton("Empezar") { d, w ->
                ask("user_name", "¿Cómo te llamas?", "") {
                ask("car_name", "Nombre del vehículo (ej.: Mazda 2, Spark GT)", "Mi vehículo") {
                ask("car_tag", "Etiqueta corta (versión o placa). Déjalo vacío si no quieres", "") {
                chooseAccent {
                chooseFontSize {
                    prefs.edit().putBoolean("setup_done", true).apply()
                    rebuild()
                    reviewShortcuts {
                        if (!askDefaultHome { pickPhoto() }) pickPhoto()
                    }
                }}
                }}
                }}
            .setNegativeButton("Después") { d, w -> prefs.edit().putBoolean("setup_done", true).apply() }
            .show()
    }

    // ── asistente: revisar qué app abre cada botón ──

    /** Qué app abre cada botón en esta pantalla: la elegida o la que StradaOS detectó. */
    private fun shortcutLabel(key: String): String {
        val c = prefs.getString(key, null)
        if (c != null) return labelOf(c)
        if ("btaudio" == key) { val cn = btMusicApp(); return if (cn != null) "Automático · " + labelOf(cn.flattenToString()) else "No encontrada" }
        if ("aa" == key) {
            val p = prefs.getString("conn_app", null)
            if (p != null) return labelOf(p)
            val cand = connCandidates()
            return if (cand.isEmpty()) "No encontrada" else "Automático · " + labelOf(cand[0])
        }
        for (sl in SLOTS) if (sl[0] == key) {
            val r = find(sl[2], sl[3])
            return if (r != null) "Automático · " + r.loadLabel(packageManager) else "No encontrada"
        }
        return "Automático"
    }

    /** Lista de botones con su app; tocar uno deja elegir otra. Funciona igual en cualquier versión de Android. */
    private fun reviewShortcuts(next: Runnable?) {
        val items = Array<CharSequence>(REVIEW.size) { "" }
        for (i in REVIEW.indices) items[i] = REVIEW[i][1] + "\n    → " + shortcutLabel(REVIEW[i][0])
        TB(this, dlg())
            .setTitle("¿Qué app abre cada botón?")
            .setItems(items) { d, w ->
                pickFor(REVIEW[w][0], REVIEW[w][1]) { reviewShortcuts(next) }
            }
            .setCancelable(false)
            .setPositiveButton("Están bien") { d, w ->
                refreshStates()
                next?.run()
            }
            .show()
    }

    private fun ask(key: String, title: String, def: String, next: Runnable?) {
        val et = field()
        et.isSingleLine = true
        et.setText(prefs.getString(key, def))
        et.setSelection(et.text.length)
        val wrap = FrameLayout(this)
        val pad = (20 * s).toInt()
        wrap.setPadding(pad, pad / 2, pad, 0)
        wrap.addView(et)
        TB(this, dlg())
            .setTitle(title)
            .setView(wrap)
            .setCancelable(false)
            .setPositiveButton("Siguiente") { d, w ->
                prefs.edit().putString(key, et.text.toString().trim()).apply()
                next?.run()
            }
            .show()
    }

    /** Asistente (2.19): tamaño de la letra. */
    private fun chooseFontSize(next: Runnable) {
        val o = arrayOf<CharSequence>(I18n.t("Pequeña"), I18n.t("Normal"), I18n.t("Grande"), I18n.t("Muy grande"))
        TB(this, dlg()).raw()
            .setTitle(I18n.t("Tamaño de la letra"))
            .setSingleChoiceItems(o, prefs.getInt("font_size", 1)) { d, w ->
                d.dismiss()
                prefs.edit().putInt("font_size", w).apply()
                rebuild()
                next.run()
            }
            .setCancelable(false)
            .show()
    }

    private fun chooseAccent(next: Runnable?) {
        TB(this, dlg())
            .setTitle("Color de acento")
            .setAdapter(object : BaseAdapter() {
                override fun getCount(): Int = ACCENT_NAMES.size
                override fun getItem(p: Int): Any = ACCENT_NAMES[p]
                override fun getItemId(p: Int): Long = p.toLong()
                override fun getView(p: Int, cv: View?, parent: ViewGroup?): View {
                    val row = LinearLayout(this@Main)
                    row.gravity = Gravity.CENTER_VERTICAL
                    val pad = (14 * s).toInt()
                    row.setPadding(pad * 2, pad, pad, pad)
                    val dot = View(this@Main)
                    val g = GradientDrawable()
                    g.shape = GradientDrawable.OVAL
                    g.setColor(ACCENT_COLORS[p])
                    dot.background = g
                    row.addView(dot, LinearLayout.LayoutParams((28 * s).toInt(), (28 * s).toInt()))
                    val t = tv(ACCENT_NAMES[p], 17f, TEXT, false)
                    t.setPadding(pad, 0, 0, 0)
                    row.addView(t)
                    return row
                }
            }) { d, w ->
                prefs.edit().putInt("accent", ACCENT_COLORS[w]).apply()
                applyAccent()
                if (next != null) next.run() else rebuild()
            }
            .setCancelable(next == null)
            .show()
    }

    // ── foto del vehículo ──

    private fun photoMenu() {
        val has = CarPhoto.load(this) != null
        val opts = if (has) arrayOf<CharSequence>("Elegir otra foto", "Quitar la foto") else arrayOf<CharSequence>("Elegir foto")
        TB(this, dlg())
            .setTitle("Foto del vehículo")
            .setItems(opts) { d, w ->
                if (w == 0) pickPhoto()
                else { CarPhoto.delete(this@Main); rebuild() }
            }.show()
    }

    private fun pickPhoto() {
        TB(this, dlg())
            .setTitle("¿De dónde sacamos la foto?")
            .setMessage("Consejo: usa una foto del carro de lado o de frente. Se usa tal cual, así que se ve mejor recortada (PNG sin fondo) o con un fondo liso.")
            .setPositiveButton("Memoria / USB") { d, w -> browseImages() }
            .setNeutralButton("Galería") { d, w ->
                try {
                    val i = Intent(Intent.ACTION_GET_CONTENT)
                    i.setType("image/*")
                    startActivityForResult(Intent.createChooser(i, "Elige la foto"), REQ_PHOTO)
                } catch (e: Throwable) { browseImages() }
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        super.onActivityResult(req, res, data)
        if (req == REQ_HOME) { homeResult(); return }
        if (Canal.PLAY && (req == REQ_MAP_DOC || req == REQ_VIDEO_TREE)) {
            if (res == RESULT_OK && data != null && data.data != null) {
                if (req == REQ_MAP_DOC) mapDocumentPicked(data.data!!) else videoTreePicked(data.data!!)
            } else videoTreeFromPicker = false
            return
        }
        if (req == REQ_BTEXP_CREATE) {
            if (res == RESULT_OK && data != null && data.data != null) btExportDocument(data.data!!)
            else btExportPending = null
            return
        }
        if (req == REQ_BACKUP_CREATE || req == REQ_BACKUP_OPEN) {
            if (res == RESULT_OK && data != null && data.data != null) backupDocument(data.data!!, req == REQ_BACKUP_CREATE)
            return
        }
        if (req == REQ_ICON) {
            val cb = iconWait
            iconWait = null
            if (cb != null && res == RESULT_OK && data != null && data.data != null) {
                val uri = data.data!!
                cb.on(object : CarPhoto.Opener {
                    override fun open(): InputStream = contentResolver.openInputStream(uri)!!
                })
            }
            return
        }
        if (req != REQ_PHOTO || res != RESULT_OK || data == null || data.data == null) return
        val uri = data.data!!
        processPhoto(object : CarPhoto.Opener {
            override fun open(): InputStream = contentResolver.openInputStream(uri)!!
        })
    }

    private fun browseImages() {
        // versión Play en Android 11+: Android no deja buscar fotos en la memoria; se eligen con su selector
        if (Canal.PLAY && Store.saf()) { pickImageDocument(REQ_PHOTO, null); return }
        findImages(15000, "Buscando fotos…") { found ->
            if (found.isEmpty()) {
                toast("No encontré fotos (.jpg/.png). Cópialas a la memoria USB o a Download.")
                return@findImages
            }
            val n = Math.min(found.size, 80)
            val names = Array<CharSequence>(n) { "" }
            for (i in 0 until n) names[i] = found[i].name + "  ·  " + found[i].parentFile.name
            TB(this, dlg())
                .setTitle("Elige la foto")
                .setItems(names) { d, w ->
                    val f = found[w]
                    processPhoto(object : CarPhoto.Opener {
                        override fun open(): InputStream = java.io.FileInputStream(f)
                    })
                }.setNegativeButton("Cancelar", null).show()
        }
    }

    fun interface FilesCb { fun on(found: List<File>) }

    /**
     * Versión Play en Android 11+: «Memoria / USB» abre el selector de archivos de Android con imágenes (llega a las
     * USB y no pide permisos). La foto vuelve por onActivityResult (REQ_PHOTO, o REQ_ICON con su ImageCb).
     */
    private fun pickImageDocument(req: Int, cb: ImageCb?) {
        if (req == REQ_ICON) iconWait = cb
        try { startActivityForResult(Store.openDocument("image/*"), req) }
        catch (e: Throwable) { iconWait = null; toast("No se pudo abrir el selector de archivos") }
    }

    /** Imágenes de la memoria y de las USB, las más nuevas primero (se buscan en segundo plano). */
    private fun findImages(minBytes: Long, msg: String, cb: FilesCb) {
        val pd = ProgressDialogLite(msg)
        Thread {
            val found = ArrayList<File>()
            val ext = android.os.Environment.getExternalStorageDirectory()
            val roots = arrayOf(ext.absolutePath, "/mnt", "/storage", "/udisk", "/mnt/usb_storage")
            synchronized(scanned) {
                scanned.clear()   // si no, la segunda búsqueda se saltaba las carpetas ya vistas
                scannedFiles.clear()
                for (r in roots) scanImages(File(r), 4, found, minBytes)
            }
            Collections.sort(found, Comparator<File> { a, b -> val x = b.lastModified() - a.lastModified(); if (x > 0) 1 else if (x < 0) -1 else 0 })
            runOnUiThread {
                pd.dismiss()
                cb.on(found)
            }
        }.start()
    }

    private val scanned = java.util.HashSet<String>()
    /** Imágenes ya listadas: una carpeta raíz que también cuelga de otra (/mnt/usb_storage en /mnt) salía dos veces. */
    private val scannedFiles = java.util.HashSet<String>()

    private fun scanImages(dir: File?, depth: Int, out: MutableList<File>, minBytes: Long) {
        if (depth < 0 || dir == null || out.size > 400) return
        var canon = dir.absolutePath
        try {
            canon = dir.canonicalPath
            if (!scanned.add(canon) && depth < 4) return
        } catch (ignored: Throwable) { }
        val fs = dir.listFiles() ?: return
        for (f in fs) {
            val n = f.name.lowercase(ES)
            if (f.isFile && (n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".png") || n.endsWith(".webp"))
                    && f.length() > minBytes && !n.startsWith(".") && scannedFiles.add(canon + "/" + f.name)) out.add(f)
        }
        for (f in fs) {
            val n = f.name
            if (f.isDirectory && !n.startsWith(".") && "Android" != n && "LOST.DIR" != n
                    && !n.equals("thumbnails", ignoreCase = true) && "StradaDiag" != n) scanImages(f, depth - 1, out, minBytes)
        }
    }

    private fun processPhoto(opener: CarPhoto.Opener) {
        // 2.18 (Andrés): ya no se quita el fondo solo; la foto se usa tal cual (derecha) y quitarlo es opcional
        val pd = ProgressDialogLite("Abriendo la foto…")
        Thread {
            var src: Bitmap? = null
            var err: String? = null
            var already = false
            try {
                val dec = CarPhoto.decode(opener)
                src = dec
                already = CarPhoto.hasTransparency(dec)
            } catch (e: Throwable) {
                err = e.message
            }
            val fsrc = src
            val ferr = err
            val falready = already
            runOnUiThread {
                pd.dismiss()
                if (fsrc == null) { toast("No se pudo abrir la imagen" + (if (ferr != null) ": " + ferr else "")); return@runOnUiThread }
                previewPhoto(fsrc, null, 0, falready)
            }
        }.start()
    }

    /**
     * Vista previa de la foto. Sin recortar: se guarda tal cual (achicada). «Quitar el fondo» es opcional y se puede
     * repetir con más fuerza; «Usar la foto original» vuelve a la foto completa.
     */
    private fun previewPhoto(src: Bitmap, cut: Bitmap?, strength: Int, already: Boolean) {
        val shown = if (cut != null) CarPhoto.fitToCard(cut) else if (already) CarPhoto.fitToCard(src) else CarPhoto.scaled(src, 900)
        val box = FrameLayout(this)
        box.setBackgroundColor(CARD)
        val pad = (16 * s).toInt()
        box.setPadding(pad, pad, pad, pad)
        val iv = ImageView(this)
        iv.setImageBitmap(shown)
        iv.scaleType = ImageView.ScaleType.FIT_CENTER
        val ivlp = FrameLayout.LayoutParams((396 * s).toInt(), (240 * s).toInt())
        ivlp.gravity = Gravity.CENTER   // en pantallas anchas la foto quedaba pegada a la izquierda
        box.addView(iv, ivlp)
        val title = if (already) "La foto ya trae fondo transparente"
                else if (cut == null) "Vista previa"
                else "Sin fondo · nivel " + (strength + 1) + " de 4" + (if (strength >= 2) " (también quita el reflejo del piso)" else "")
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.addView(box)
        val dref = arrayOfNulls<AlertDialog>(1)
        if (cut != null) {
            // botón de verdad (no un letrero): volver a la foto completa
            val back = tv("Usar la foto original, con fondo", 14f, TEXT, true)
            back.gravity = Gravity.CENTER
            back.background = round(BTN, 12f)
            back.setPadding(pad, (12 * s).toInt(), pad, (12 * s).toInt())
            back.setOnClickListener {
                if (dref[0] != null) try { dref[0]!!.dismiss() } catch (ignored: Throwable) { }
                previewPhoto(src, null, 0, false)
            }
            val lp = LinearLayout.LayoutParams(-1, -2)
            lp.setMargins(pad, pad / 2, pad, 0)
            col.addView(back, lp)
        }
        val b = TB(this, dlg())
            .setTitle(title)
            .setView(col)
            .setPositiveButton("Usar esta") { d, w ->
                if (CarPhoto.save(this@Main, shown)) { toast("Foto guardada"); rebuild() }
                else toast("No se pudo guardar la foto")
            }
            .setNegativeButton("Cancelar", null)
        if (!already && strength < 3) {
            b.setNeutralButton(if (cut == null) "Quitar el fondo" else "Quitar más fondo") { d, w ->
                val next = if (cut == null) 1 else strength + 1
                val pd = ProgressDialogLite("Quitando el fondo…")
                Thread {
                    var c2: Bitmap? = null
                    try { c2 = CarPhoto.removeBackground(src, next) } catch (ignored: Throwable) { }
                    val fc2 = c2
                    runOnUiThread {
                        pd.dismiss()
                        if (fc2 == null && cut == null) { toast("No se detectó un fondo liso: se usa la foto tal cual"); previewPhoto(src, null, 0, false) }
                        else if (fc2 != null) previewPhoto(src, fc2, next, false)
                        else previewPhoto(src, cut, strength, false)
                    }
                }.start()
            }
        }
        dref[0] = b.show()
    }

    /** Diálogo de espera simple (compatible con Android 4.1). */
    private inner class ProgressDialogLite(msg: String) {
        private val d: AlertDialog
        init {
            val l = LinearLayout(this@Main)
            l.gravity = Gravity.CENTER_VERTICAL
            val pad = (22 * s).toInt()
            l.setPadding(pad, pad, pad, pad)
            l.addView(android.widget.ProgressBar(this@Main))
            val t = tv(msg, 16f, TEXT, false)
            t.setPadding(pad, 0, 0, 0)
            l.addView(t)
            d = TB(this@Main, dlg()).setView(l).setCancelable(false).create()
            d.show()
        }
        fun dismiss() { try { d.dismiss() } catch (ignored: Throwable) { } }
    }

    // ── CarPlay (requiere adaptador USB con su app) ──

    /** App de proyección integrada en la pantalla (ZLink, CarLink, TLink, AutoKit…): suele manejar Android Auto y CarPlay. */
    private fun nativeProjectionApp(): String? {
        for (p in CARPLAY_PKGS) if (installed(p)) return p
        val r = find("carplay|zlink|carlink|autokit|tlink|speedplay", "carplay|zlink|carlink|autokit|tlink")
        // EasyConnection/Carbit es solo espejo de pantalla: no es Android Auto ni CarPlay
        if (r != null && r.activityInfo.packageName.startsWith("net.easyconn")) return null
        return r?.activityInfo?.packageName
    }

    private fun carPlayApp(): String? {
        val saved = prefs.getString("carplay", null)
        if (saved != null) return saved
        return nativeProjectionApp()
    }

    /** Nombre visible de un paquete o de un componente guardado. */
    private fun labelOf(pkgOrComponent: String?): String {
        try {
            val pkg = if (pkgOrComponent!!.contains("/")) ComponentName.unflattenFromString(pkgOrComponent)!!.packageName else pkgOrComponent
            val pm = packageManager
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
        } catch (e: Throwable) {
            return "App elegida"
        }
    }

    private fun openCarPlay() {
        if (launchSaved("carplay")) return
        val p = nativeProjectionApp()
        if (p != null && launchPkg(p)) return
        TB(this, dlg())
            .setTitle("Apple CarPlay")
            .setMessage("CarPlay necesita un chip de autenticación de Apple dentro del equipo, así que no se puede activar solo con una app.\n\n• Si tu pantalla trae CarPlay integrado, deja presionado este botón y elige su app (ZLink, CarLink, TLink…).\n• Si no, puedes usar un adaptador CarPlay USB para pantallas Android (tipo Carlinkit/AutoKit): instala su app y este botón la abrirá.")
            .setPositiveButton("Entendido", null)
            .setNeutralButton("Elegir app") { d, w -> pickFor("carplay", "CarPlay") }.show()
    }

    // ───────────────────────── tema (oscuro / claro / automático) ─────────────────────────

    private fun applyTheme() {
        val mode = prefs.getString("theme", "dark")
        LIGHT = !themeDark(mode!!)
        MAP_LIGHT = mapLight()
        if (LIGHT) {
            BG = 0xFFE9ECF1.toInt(); CARD = 0xFFFFFFFF.toInt(); INNER = 0xFFF1F3F7.toInt(); BTN = 0xFFE2E6EC.toInt(); DOCK = 0xFFDDE1E8.toInt()
            TEXT = 0xFF14161B.toInt(); MUTED = 0xFF6B7280.toInt(); SOFT = 0xFF3A404C.toInt(); CIRCLE = 0xFFFFFFFF.toInt(); ICON = 0xFFFFFFFF.toInt()
        } else {
            BG = 0xFF15171C.toInt(); CARD = 0xFF1E2128.toInt(); INNER = 0xFF262A33.toInt(); BTN = 0xFF2A2E37.toInt(); DOCK = 0xFF0D0E11.toInt()
            TEXT = 0xFFF2F3F5.toInt(); MUTED = 0xFF8B9099.toInt(); SOFT = 0xFFC5C8CE.toInt(); CIRCLE = 0xFF23262E.toInt(); ICON = 0xFFFFFFFF.toInt()
        }
    }

    // ── Espera antes de cambiar de tema (Auto, Sistema y Luces) ──
    // Caso típico: de noche, al apagar el carro se apagan las luces y la pantalla pasaba a claro de golpe.
    // Cada sentido tiene su espera (por defecto 0 = como siempre). El tema que se ve se guarda en theme_last_dark,
    // así que al encender de nuevo la pantalla arranca con el último tema y la espera también se respeta.
    private var themeShown: Boolean? = null
    private var themeWant: Boolean? = null
    private var themeWantAt = 0L
    private var themeForce = false

    /**
     * #86 (RGalindo2004): modo del mapa aparte del de la interfaz. «same» (de fábrica) = igual que la interfaz;
     * «auto» = por horario (el mismo de Apariencia → Tema); «system» = el modo oscuro de la pantalla (o las luces en FYT).
     */
    private fun mapLight(): Boolean {
        val m = prefs.getString("map_theme", "same")
        if ("dark" == m) return false
        if ("light" == m) return true
        if ("auto" == m) return !darkHours()
        if ("system" == m) return !systemNight()
        return LIGHT
    }

    /** Lo que se ve ahora (interfaz y mapa): si cambia algo, se vuelve a armar la pantalla. */
    private fun themeKey(): Int = (if (LIGHT) 1 else 0) or (if (MAP_LIGHT) 2 else 0)

    /** ¿La interfaz o el mapa usan este modo («system», «auto»…)? */
    private fun themeUses(mode: String): Boolean {
        return mode == prefs.getString("theme", "dark") || mode == prefs.getString("map_theme", "same")
    }

    /** Lo que pide el modo elegido, sin espera: true = oscuro. */
    private fun themeWanted(mode: String): Boolean {
        if ("dark" == mode) return true
        if ("light" == mode) return false
        if ("system" == mode) return systemNight()
        return darkHours()   // auto
    }

    /** Espera activada (Apariencia → Tema → «Espera para cambiar de tema»); apagada por defecto. */
    private fun themeDelayOn(): Boolean = prefs.getBoolean("theme_delay_on", false)

    /** ¿Oscuro? Aplica la espera elegida para cada sentido; los modos Oscuro y Claro cambian al instante. */
    private fun themeDark(mode: String): Boolean {
        val want = themeWanted(mode)
        val manual = "dark" == mode || "light" == mode
        val dDark = Math.min(5, prefs.getInt("theme_delay_dark", 0))
        val dLight = Math.min(5, prefs.getInt("theme_delay_light", 0))
        if (manual || themeForce || !themeDelayOn() || (dDark <= 0 && dLight <= 0)) { themeForce = false; return themeSettle(want) }
        if (themeShown == null) themeShown = prefs.getBoolean("theme_last_dark", want)   // al arrancar: el último tema
        if (themeShown == want) {
            themeWant = null
            h.removeCallbacks(themeRecheck)
            return want
        }
        val now = SystemClock.elapsedRealtime()
        if (themeWant == null || themeWant != want) { themeWant = want; themeWantAt = now }
        val left = themeWantAt + (if (want) dDark else dLight) * 1000L - now
        if (left <= 0) return themeSettle(want)
        h.removeCallbacks(themeRecheck)
        h.postDelayed(themeRecheck, left + 100)
        return themeShown!!
    }

    private fun themeSettle(dark: Boolean): Boolean {
        themeShown = dark
        themeWant = null
        h.removeCallbacks(themeRecheck)
        if (prefs.getBoolean("theme_last_dark", !dark) != dark) prefs.edit().putBoolean("theme_last_dark", dark).apply()
        return dark
    }

    /** Cambio pedido por el usuario (modo, horario…): se aplica ya, sin espera. */
    private fun applyThemeNow() {
        themeForce = true
        applyTheme()
    }

    private val themeRecheck: Runnable = object : Runnable {
        override fun run() {
            try {
                if (root == null) return
                val was = themeKey()
                applyTheme()
                if (was != themeKey()) { applyAccent(); rebuild() }
            } catch (e: Throwable) { Guard.log("Tema con espera: " + e) }
        }
    }

    // ── Modo «Sistema» en pantallas FYT: sigue las luces (Settings.System car_mode = 1 con las luces encendidas) ──
    // En estas pantallas el modo oscuro de Android está bloqueado (mNightModeLocked), así que uiMode nunca cambia.

    /** Luces del carro si la pantalla es FYT y las informa: 1 encendidas, 0 apagadas; -1 si no (se usa uiMode). */
    private fun fytLights(): Int = if (fytOn()) Fyt.lights(this) else -1

    /** Encendieron o apagaron las luces: en el modo «Sistema» de una FYT se revisa el tema (con la espera elegida). */
    private val lightsObs: android.database.ContentObserver = object : android.database.ContentObserver(Handler(android.os.Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            try {
                if (prefs == null || root == null || !themeUses("system") || !fytOn()) return
                h.removeCallbacks(brightApply)
                h.postDelayed(brightApply, 300)
            } catch (ignored: Throwable) { }
        }
    }

    // ── Equipo: marca de la pantalla (Ajustes → Tu vehículo → Equipo) ──

    /**
     * Pantalla FYT: elegida a mano o detectada (pref hw = auto | generic | fyt).
     * Por defecto «generic»: nada cambia hasta que el usuario elige FYT o Automático.
     */
    private fun fytOn(): Boolean {
        val hw = prefs.getString("hw", "generic")
        return "fyt" == hw || ("auto" == hw && Fyt.detect(this))
    }

    private var fyt: Fyt? = null
    private var carDataTv: TextView? = null

    /** Datos del carro de la FYT (batería y temperatura exterior): solo con la opción activada. */
    private fun startFyt() {
        if (fyt != null || !fytOn() || !prefs.getBoolean("fyt_data", false)) return
        try {
            val f = Fyt(this, object : Fyt.Listener { override fun onCarData() { updateCarData() } })
            fyt = f
            f.start()
        } catch (e: Throwable) { Guard.log("FYT: " + e); fyt = null }
    }

    private fun stopFyt() {
        if (fyt != null) try { fyt!!.stop() } catch (ignored: Throwable) { }
        fyt = null
        updateCarData()
    }

    /** Datos del carro en la barra de arriba, a la izquierda de los íconos de Wi-Fi y Bluetooth. */
    private fun addCarData(bar: LinearLayout) {
        carDataTv = tv("", 15f, TEXT, true)
        carDataTv!!.setPadding(0, 0, (12 * s).toInt(), 0)
        bar.addView(carDataTv)
        updateCarData()
    }

    /** «13,9 V · 17 °C»: lo que esté activado y haya llegado, o "" sin datos. */
    private fun carDataText(): String = carDataText(false)

    /** all = true: todo lo que llegó, aunque no se muestre en el inicio (para Ajustes). */
    private fun carDataText(all: Boolean): String {
        if (fyt == null) return ""
        val f = fyt!!
        val b = StringBuilder()
        if (f.hasVolt() && (all || prefs.getBoolean("fyt_volt", false)))
            b.append(String.format(java.util.Locale.getDefault(), "%.1f V", f.voltDeci / 10f))
        if (f.hasTemp() && (all || prefs.getBoolean("fyt_temp", false))) {
            if (b.length > 0) b.append("  ·  ")
            val c = f.tempDeci / 10f
            val fahrenheit = "F" == prefs.getString("temp_unit", "C")
            b.append(Math.round(if (fahrenheit) c * 9f / 5f + 32 else c)).append(if (fahrenheit) " °F" else " °C")
        }
        return b.toString()
    }

    private fun updateCarData() {
        if (carDataTv == null) return
        val t = carDataText()
        carDataTv!!.text = t
        carDataTv!!.visibility = if (t.isEmpty()) View.GONE else View.VISIBLE
    }

    /** Guarda la ubicación para el amanecer/atardecer solo si cambió bastante (~25 km): no escribe a cada lectura. */
    private fun sunSpot(la: Double, lo: Double) {
        if (!sunLat.isNaN() && Math.abs(la - sunLat) < 0.25 && Math.abs(lo - sunLon) < 0.25) return
        sunLat = la; sunLon = lo
        prefs.edit().putFloat("sun_lat", la.toFloat()).putFloat("sun_lon", lo.toFloat()).apply()
    }

    /** Amanecer y atardecer de hoy si el modo automático los usa y ya hay ubicación; si no, null (horas fijas). */
    private fun sunToday(): IntArray? {
        if (!prefs.getBoolean("auto_sun", false) || sunLat.isNaN()) return null
        return sunTimes(sunLat, sunLon, Calendar.getInstance())
    }

    /** Modo automático: ¿estamos en el horario oscuro? (por defecto de 6 p. m. a 6 a. m., como siempre). */
    private fun darkHours(): Boolean {
        // #36 (RGalindo2004): pantallas que bajan el brillo al prender las luces → oscuro con poco brillo.
        // Si la pantalla no informa su brillo, siguen las horas fijas.
        if (prefs.getBoolean("auto_bright", false)) {
            val b = brightnessPct()
            if (b >= 0) {
                val thr = prefs.getInt("bright_dark", 40)
                // 5 puntos de margen para volver a claro: el brillo automático de algunas pantallas oscila
                if (brightDark == null) brightDark = b < thr
                else if (brightDark == true && b >= thr + 5) brightDark = false
                else if (brightDark == false && b < thr) brightDark = true
                return brightDark!!
            }
        }
        val c = Calendar.getInstance()
        val m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        var a = prefs.getInt("dark_start", 18 * 60)
        var b = prefs.getInt("dark_end", 6 * 60)
        val sun = sunToday()
        if (sun != null) { a = sun[1]; b = sun[0] }
        if (a == b) return false
        return if (a < b) (m >= a && m < b) else (m >= a || m < b)
    }

    private var brightDark: Boolean? = null

    /** Brillo de la pantalla en % (0–100), o -1 si la pantalla no lo informa. */
    private fun brightnessPct(): Int {
        try {
            val v = android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.SCREEN_BRIGHTNESS, -1)
            if (v < 0) return -1
            return Math.min(100, Math.round(v * 100f / 255f))
        } catch (e: Throwable) { return -1 }
    }

    /** Cambió el brillo: en «Auto · Brillo de la pantalla» se revisa el tema enseguida (con 0,8 s de espera). */
    private val brightObs: android.database.ContentObserver = object : android.database.ContentObserver(Handler(android.os.Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            try {
                if (prefs == null || root == null || !themeUses("auto") || !prefs.getBoolean("auto_bright", false)) return
                h.removeCallbacks(brightApply)
                h.postDelayed(brightApply, 800)
            } catch (ignored: Throwable) { }
        }
    }

    private val brightApply: Runnable = object : Runnable {
        override fun run() {
            try {
                val was = themeKey()
                applyTheme()
                if (was != themeKey()) { applyAccent(); rebuild() }
                else if (settingsView != null && settingsCat == C_LOOK) showSettings(settingsCat)   // «Brillo actual» al día
            } catch (e: Throwable) { Guard.log("Tema por brillo: " + e) }
        }
    }

    /** Modo «Sistema»: sigue el modo oscuro de la pantalla (algunas lo activan al encender las luces del carro). */
    private fun systemNight(): Boolean {
        val l = fytLights()   // FYT: las luces del carro (car_mode); las demás pantallas, el modo oscuro de Android
        if (l >= 0) return l == 1
        try {
            return (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
                    android.content.res.Configuration.UI_MODE_NIGHT_YES
        } catch (e: Throwable) { return false }
    }

    /** Hora del día (minutos) con el formato elegido en Ajustes → Reloj. */
    private fun fmtMinutes(m: Int): String {
        val fmt = prefs.getString("clock", "auto")
        val h24 = "24" == fmt || ("auto" == fmt && android.text.format.DateFormat.is24HourFormat(this))
        val c = Calendar.getInstance()
        c.set(Calendar.HOUR_OF_DAY, m / 60)
        c.set(Calendar.MINUTE, m % 60)
        return I18n.sdf(if (h24) "HH:mm" else "h:mm a").format(c.time)
    }

    private fun askDarkTime(key: String, def: Int, title: String) {
        val cur = prefs.getInt(key, def)
        val fmt = prefs.getString("clock", "auto")
        val h24 = "24" == fmt || ("auto" == fmt && android.text.format.DateFormat.is24HourFormat(this))
        pickTime(title, cur, h24) { minutes ->
            prefs.edit().putInt(key, minutes).apply()
            val was = themeKey()
            applyThemeNow()   // horario elegido a mano: sin espera
            if (was != themeKey()) { applyAccent(); rebuild() }
            showSettings(settingsCat)
        }
    }

    fun interface LongCb { fun on(v: Long) }

    /**
     * Columna «▲ valor ▼» para elegir un número con el dedo (ventanas de hora y fecha, 2.21). Mantener presionado
     * repite. Reemplaza a los selectores del sistema, que cambian con cada versión de Android y no siguen el tema.
     */
    private fun stepper(up: Runnable, down: Runnable, value: TextView, w: Float): LinearLayout {
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_HORIZONTAL
        for (k in 0 until 2) {
            val act = if (k == 0) up else down
            val b = circleIcon("chevron_right", 50f, 26f, BTN)
            b.getChildAt(0).rotation = if (k == 0) -90f else 90f
            b.setOnTouchListener(object : View.OnTouchListener {
                val rep: Runnable = object : Runnable {
                    override fun run() {
                        if (b.windowToken == null) return   // la ventana se cerró con el dedo puesto
                        act.run()
                        h.postDelayed(this, 110)
                    }
                }
                override fun onTouch(v: View, e: MotionEvent): Boolean {
                    val a = e.actionMasked
                    if (a == MotionEvent.ACTION_DOWN) { act.run(); h.postDelayed(rep, 450); v.alpha = 0.6f }
                    else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { h.removeCallbacks(rep); v.alpha = 1f }
                    return true
                }
            })
            if (k == 1) col.addView(value, LinearLayout.LayoutParams((w * s).toInt(), (58 * s).toInt()))
            col.addView(b, LinearLayout.LayoutParams((50 * s).toInt(), (50 * s).toInt()))
        }
        return col
    }

    /** Ventana para elegir una hora del día (devuelve los minutos desde la medianoche). Los minutos van de 5 en 5. */
    private fun pickTime(title: String, minutes: Int, h24: Boolean, cb: IntCb) {
        val v = intArrayOf(Math.max(0, Math.min(23, minutes / 60)), Math.max(0, Math.min(55, (minutes % 60) / 5 * 5)))
        val hv = tv("", 34f, TEXT, true)
        val mv = tv("", 34f, TEXT, true)
        hv.gravity = Gravity.CENTER
        mv.gravity = Gravity.CENTER
        val show = object : Runnable {
            override fun run() {
                hv.text = if (h24) String.format(java.util.Locale.US, "%02d", v[0]) else ((v[0] + 11) % 12 + 1).toString() + (if (v[0] < 12) " AM" else " PM")
                mv.text = String.format(java.util.Locale.US, "%02d", v[1])
            }
        }
        show.run()
        val row = LinearLayout(this)
        row.gravity = Gravity.CENTER
        row.setPadding(0, (6 * s).toInt(), 0, (2 * s).toInt())
        row.addView(stepper(Runnable { v[0] = (v[0] + 1) % 24; show.run() },
            Runnable { v[0] = (v[0] + 23) % 24; show.run() }, hv, if (h24) 110f else 170f))
        val colon = tv(":", 34f, MUTED, true)
        colon.gravity = Gravity.CENTER
        row.addView(colon, LinearLayout.LayoutParams((28 * s).toInt(), -2))
        row.addView(stepper(Runnable { v[1] = (v[1] + 5) % 60; show.run() },
            Runnable { v[1] = (v[1] + 55) % 60; show.run() }, mv, 110f))
        TB(this, dlg())
            .setTitle(title)
            .setView(row)
            .setPositiveButton("Guardar") { d, w -> cb.on(v[0] * 60 + v[1]) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** Ventana para elegir una fecha (día, mes y año) que no pase de hoy. */
    private fun pickDate(title: String, `when`: Long, cb: LongCb) {
        val c = Calendar.getInstance()
        if (`when` > 0) c.setTimeInMillis(`when`)
        c.set(Calendar.HOUR_OF_DAY, 12)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        val names: Array<String>? = try { java.text.DateFormatSymbols(I18n.loc).shortMonths } catch (e: Throwable) { null }
        val months = names
        val dv = tv("", 32f, TEXT, true)
        val mv = tv("", 26f, TEXT, true)
        val yv = tv("", 32f, TEXT, true)
        val tvs = arrayOf(dv, mv, yv)
        for (t in tvs) t.gravity = Gravity.CENTER
        val show = object : Runnable {
            override fun run() {
                val now = System.currentTimeMillis()
                if (c.timeInMillis > now) c.setTimeInMillis(now)
                if (c.get(Calendar.YEAR) < 1990) c.set(Calendar.YEAR, 1990)
                val m = c.get(Calendar.MONTH)
                dv.text = c.get(Calendar.DAY_OF_MONTH).toString()
                mv.text = if (months != null && m < months.size && months[m].length > 0) months[m].replace(".", "") else (m + 1).toString()
                yv.text = c.get(Calendar.YEAR).toString()
            }
        }
        show.run()
        val fields = intArrayOf(Calendar.DAY_OF_MONTH, Calendar.MONTH, Calendar.YEAR)
        val widths = floatArrayOf(96f, 120f, 124f)
        val row = LinearLayout(this)
        row.gravity = Gravity.CENTER
        row.setPadding(0, (6 * s).toInt(), 0, (2 * s).toInt())
        // en inglés el mes va primero (Nov 14 2026); en los demás idiomas, el día
        val order = if ("en" == I18n.lang) intArrayOf(1, 0, 2) else intArrayOf(0, 1, 2)
        for (i in order) {
            val col = stepper(Runnable { c.add(fields[i], 1); show.run() },
                Runnable { c.add(fields[i], -1); show.run() }, tvs[i], widths[i])
            val lp = LinearLayout.LayoutParams(-2, -2)
            lp.leftMargin = (6 * s).toInt()
            lp.rightMargin = (6 * s).toInt()
            row.addView(col, lp)
        }
        TB(this, dlg())
            .setTitle(title)
            .setView(row)
            .setPositiveButton("Guardar") { d, w -> cb.on(c.timeInMillis) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    // ───────────────────────── clima ─────────────────────────

    private fun maybeWeather() {
        if (!prefs.getBoolean("weather_on", true) || wLat.isNaN()) { showWeather(); return }
        if (SystemClock.elapsedRealtime() - weatherAt < 30 * 60 * 1000L && weatherNow != null) return
        weatherAt = SystemClock.elapsedRealtime()
        Weather.fetch(this, wLat, wLon, object : Weather.Listener {
            override fun onWeather(n: Weather.Now?, err: String?) {
                h.post {
                    if (n != null) weatherNow = n
                    // sin datos, o con el pronóstico guardado (#46): reintenta en 5 min para traer el de internet
                    if (n == null || n.cachedAt > 0) weatherAt = SystemClock.elapsedRealtime() - 25 * 60 * 1000L
                    showWeather()
                }
            }
        })
    }

    private fun refreshWeatherNow() { weatherAt = 0; weatherNow = null; maybeWeather() }

    private fun showWeather() {
        showPanelWeather()
        if (ppanel != null) ppanel!!.refreshCards()
        if (weatherBox == null) return
        if (!prefs.getBoolean("weather_on", true) || weatherNow == null) { weatherBox!!.visibility = View.GONE; return }
        weatherBox!!.visibility = View.VISIBLE
        weatherIc!!.setImageBitmap(asset("ic/" + Weather.icon(weatherNow!!.code, weatherNow!!.day) + ".png"))
        weatherTv!!.text = Math.round(weatherNow!!.temp).toString() + "°" + weatherNow!!.unit
        weatherCityTv!!.text = weatherNow!!.city ?: I18n.t(Weather.describe(weatherNow!!.code))
    }

    // ───────────────────────── panel de ajustes ─────────────────────────

    fun interface IntCb { fun on(i: Int) }

    private var settingsScroll: android.widget.ScrollView? = null
    private var settingsScrollCat = -1
    private var settingsScrollSub = ""
    private var settingsPendingY = -1   // posición por restaurar en una página que aún no se ha acomodado

    private fun closeSettings() {
        settingsCat = -1
        styleTab = -1
        styleFlip.clear()
        settingsSub = null
        Obd.removeListener(obdSettingsL)
        settingsScroll = null; settingsScrollCat = -1; settingsPendingY = -1
        if (settingsView != null) { root!!.removeView(settingsView); settingsView = null }
        if (board != null) board!!.visibility = View.VISIBLE
    }

    private fun showSettings(cat: Int) {
        val keep = s
        s = uiS
        try { showSettings0(cat) } finally { s = keep }
    }

    private fun showSettings0(cat: Int) {
        if (cat == 0) { closeSettings(); return }
        if (cat != C_VEHICLE) settingsSub = null
        Obd.removeListener(obdSettingsL)
        obdLive.clear()
        // al cambiar un ajuste se redibuja la página: que se quede donde estaba, no que vuelva arriba
        // (algunos ajustes redibujan dos veces seguidas: la segunda vez la página anterior aún no se acomodó y su
        // posición sigue pendiente; se usa esa y no un 0)
        val subKey = settingsSub ?: ""
        val keepY = if (settingsScroll == null || settingsScrollCat != cat || subKey != settingsScrollSub) 0
                else if (settingsPendingY >= 0) settingsPendingY else settingsScroll!!.scrollY
        settingsPendingY = if (keepY > 0) keepY else -1
        settingsCat = cat
        if (settingsView != null) root!!.removeView(settingsView)
        settingsView = FrameLayout(this)
        settingsView!!.setBackgroundColor(BG)
        settingsView!!.isClickable = true
        root!!.addView(settingsView, FrameLayout.LayoutParams(-1, -1))
        // la pantalla de inicio no se dibuja detrás de los Ajustes: en algunas pantallas (Picanto, Android 4.2) se
        // colaba un borde de las tarjetas a través del fondo, y además ahorra trabajo mientras los Ajustes están abiertos
        if (board != null) board!!.visibility = View.INVISIBLE

        val panel = FrameLayout(this)
        val plp = FrameLayout.LayoutParams(((if (vertical) 720 else 1024) * s).toInt(), ((if (vertical) boardH else 600f) * s).toInt())
        plp.gravity = Gravity.CENTER
        settingsView!!.addView(panel, plp)

        if (vertical) settingsTabs(panel, cat)
        else {
        // barra lateral
        val side = LinearLayout(this)
        side.orientation = LinearLayout.VERTICAL
        side.setPadding((10 * s).toInt(), (12 * s).toInt(), (10 * s).toInt(), (12 * s).toInt())
        val sideSc = android.widget.ScrollView(this)
        sideSc.isVerticalScrollBarEnabled = false
        sideSc.background = round(CARD, 20f)
        sideSc.addView(side, FrameLayout.LayoutParams(-1, -2))
        place(panel, sideSc, 16f, 16f, 240f, 568f)
        val brand = LinearLayout(this)
        brand.gravity = Gravity.CENTER_VERTICAL
        brand.setPadding((8 * s).toInt(), 0, 0, (8 * s).toInt())
        val logo = ImageView(this)
        logo.setImageBitmap(asset("logo.png"))
        brand.addView(logo, LinearLayout.LayoutParams((30 * s).toInt(), (30 * s).toInt()))
        val bt = tv("StradaOS", 18f, TEXT, true)
        bt.setPadding((10 * s).toInt(), 0, 0, 0)
        brand.addView(bt)
        side.addView(brand)
        for (k in CAT_ORDER.indices) {
            val i = CAT_ORDER[k]
            val idx = i
            val sel = i == cat
            val grp = catGroup(i)
            if (grp != null) {
                val gt = tv("", 10.5f, MUTED, true)
                gt.text = if ("StradaOS" == grp) "STRADAOS" else I18n.t(grp).uppercase(I18n.loc)
                gt.setPadding((12 * s).toInt(), (6 * s).toInt(), 0, (3 * s).toInt())
                side.addView(gt)
            }
            val item = LinearLayout(this)
            item.gravity = Gravity.CENTER_VERTICAL
            item.setPadding((12 * s).toInt(), 0, (8 * s).toInt(), 0)
            if (sel) item.background = round(RED_DARK, 12f)
            val ic = icon(CAT_ICONS[i], 20f)
            if (sel) ic.setColorFilter(RED)
            else if (ICON == 0xFFFFFFFF.toInt()) ic.alpha = 0.7f
            item.addView(ic, LinearLayout.LayoutParams((20 * s).toInt(), (20 * s).toInt()))
            val lt = tv(CAT_NAMES[i], 14f, if (sel) RED else SOFT, sel)
            lt.setPadding((12 * s).toInt(), 0, 0, 0)
            item.addView(lt)
            // un poco más bajas desde la 2.42 para que quepan los títulos de los grupos
            val ilp = LinearLayout.LayoutParams(-1, (35 * s).toInt())
            ilp.bottomMargin = (2 * s).toInt()
            side.addView(item, ilp)
            if (i == 0) {
                val d = View(this)
                d.setBackgroundColor(BTN)
                val dl = LinearLayout.LayoutParams(-1, Math.max(1, s.toInt()))
                dl.topMargin = (2 * s).toInt()
                dl.bottomMargin = (8 * s).toInt()
                side.addView(d, dl)
            }
            item.setOnClickListener { _ -> settingsSub = null; showSettings(idx) }
        }
        }

        // contenido
        // La posición anterior se pone durante el acomodo (onLayout), antes del primer dibujo: si se pusiera después
        // (con post), se vería un cuadro con la página arriba y luego el salto a su sitio (un parpadeo).
        val sc = object : android.widget.ScrollView(this) {
            private var restored: Boolean = keepY <= 0
            override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
                super.onLayout(changed, l, t, r, b)
                if (!restored && childCount > 0 && getChildAt(0).height > 0) {
                    restored = true
                    scrollTo(0, keepY)   // ScrollView lo limita solo si la página quedó más corta
                    if (settingsScroll === this) settingsPendingY = -1
                }
            }
        }
        sc.isVerticalScrollBarEnabled = false
        if (vertical) place(panel, sc, 16f, 84f, 688f, boardH - 96)
        else place(panel, sc, 272f, 16f, 736f, 568f)
        settingsScroll = sc; settingsScrollCat = cat; settingsScrollSub = subKey
        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.setPadding((8 * s).toInt(), (6 * s).toInt(), (8 * s).toInt(), (24 * s).toInt())
        sc.addView(body, FrameLayout.LayoutParams(-1, -2))
        if (cat == C_VEHICLE && settingsSub != null) obdHeader(body)
        else {
        val title = tv(CAT_NAMES[cat], 24f, TEXT, true)
        title.setPadding((4 * s).toInt(), 0, 0, (14 * s).toInt())
        body.addView(title)
        }

        when (cat) {
            C_VEHICLE -> if (settingsSub != null) obdPage(body, settingsSub!!) else catVehicle(body)
            C_MAINT -> catMaint(body)
            C_HOME -> catHome(body)
            C_DOCK -> catDock(body)
            C_LOOK -> catLook(body)
            C_CONN -> catConnection(body)
            C_MAP -> catMapWeather(body)
            C_MUSIC -> catMusic(body)
            C_SYS -> catSystem(body)
            C_ABOUT -> catAbout(body)
            C_STYLE -> catStyle(body)
        }
    }

    /** Ajustes en vertical: las categorías van arriba, en una fila que se desliza, con la elegida a la vista. */
    private fun settingsTabs(panel: FrameLayout, cat: Int) {
        val tabs = LinearLayout(this)
        tabs.gravity = Gravity.CENTER_VERTICAL
        val chosen = arrayOfNulls<View>(1)
        for (k in CAT_ORDER.indices) {
            val i = CAT_ORDER[k]
            val idx = i
            val sel = i == cat
            val item = LinearLayout(this)
            item.gravity = Gravity.CENTER_VERTICAL
            item.setPadding((14 * s).toInt(), 0, (16 * s).toInt(), 0)
            item.background = round(if (sel) RED_DARK else CARD, 16f)
            val ic = icon(CAT_ICONS[i], 20f)
            if (sel) ic.setColorFilter(RED)
            else if (ICON == 0xFFFFFFFF.toInt()) ic.alpha = 0.7f
            item.addView(ic, LinearLayout.LayoutParams((20 * s).toInt(), (20 * s).toInt()))
            if (i > 0) {   // «Volver al inicio» es solo la flecha
                val lt = tv(CAT_NAMES[i], 14f, if (sel) RED else SOFT, sel)
                lt.setPadding((10 * s).toInt(), 0, 0, 0)
                item.addView(lt)
            }
            val ilp = LinearLayout.LayoutParams(-2, (48 * s).toInt())
            ilp.rightMargin = (8 * s).toInt()
            tabs.addView(item, ilp)
            if (sel) chosen[0] = item
            item.setOnClickListener { _ -> settingsSub = null; showSettings(idx) }
        }
        // la categoría elegida se deja a la vista durante el acomodo, antes de dibujar (sin salto)
        val hs = object : android.widget.HorizontalScrollView(this) {
            private var placed = false
            override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
                super.onLayout(changed, l, t, r, b)
                if (!placed && chosen[0] != null && chosen[0]!!.width > 0) {
                    placed = true
                    scrollTo(Math.max(0, chosen[0]!!.left - (width - chosen[0]!!.width) / 2), 0)
                }
            }
        }
        hs.isHorizontalScrollBarEnabled = false
        hs.addView(tabs, FrameLayout.LayoutParams(-2, -1))
        place(panel, hs, 16f, 18f, 688f, 52f)
    }

    // ── piezas de diseño ──

    // ───────────────────────── Personalización (2.24, Bloque 14) ─────────────────────────
    // Temas gratis: aplican con un toque combinaciones de lo que ya existe en Ajustes. No guardan nada propio:
    // el tema «en uso» es el que coincide con los ajustes actuales (si el usuario cambia algo, ninguno queda marcado).

    /**
     * corner: esquina del velocímetro sobre el mapa (bl/br) cuando no hay tarjeta del vehículo; panel: conexión abierta.
     */
    class FreeTheme(
        @JvmField val name: String,
        @JvmField val descH: String,
        @JvmField val descV: String,
        @JvmField val car: Boolean,
        @JvmField val left: Boolean,
        @JvmField val gauge: Boolean,
        @JvmField val corner: String?,
        @JvmField val compact: Boolean,
        @JvmField val panel: Boolean
    )

    /** Vista previa elegida en Personalización: -1 = la orientación actual, 0 = horizontal, 1 = vertical. */
    private var stylePreview = -1
    private var stylePreviewFor = false   // orientación en la que se eligió: al girar la pantalla vuelve a la actual

    // El panel de conexión se abre y se pliega a mano desde el mapa: no cuenta para marcar el tema «en uso».
    private fun themeInUse(t: FreeTheme): Boolean {
        return !premiumActive() && prefs.getBoolean("show_car", true) == t.car && prefs.getBoolean("show_player", true)
            && ("left" == prefs.getString("player_side", "right")) == t.left
            && "auto" == prefs.getString("nav_btn_side", "auto")
            && (t.car || (prefs.getBoolean("map_gauge", false) == t.gauge && prefs.getBoolean("car_speed", true)
                && t.corner == prefs.getString("map_gauge_corner", "auto")))
            && (if (t.compact) "compact" else "normal") == prefs.getString("dock_mode", "normal")
    }

    private fun applyFreeTheme(t: FreeTheme) {
        val e = prefs.edit()
            .putBoolean("show_car", t.car).putBoolean("show_player", true)
            .putString("player_side", if (t.left) "left" else "right")
            .putString("nav_btn_side", "auto")
            .putBoolean("aa_panel_open", t.panel)
            .putString("dock_mode", if (t.compact) "compact" else "normal")
            .remove("premium_theme")   // un tema gratis quita el premium
        if (!t.car) e.putBoolean("map_gauge", t.gauge).putBoolean("car_speed", true).putString("map_gauge_corner", t.corner)
        e.apply()
        rebuild()
        showSettings(C_STYLE)
        toast(I18n.t("Tema aplicado:") + " " + I18n.t(t.name))
    }

    /** Pestaña de Personalización (2.42): -1 = la del tema en uso, 0 = gratis, 1 = premium. */
    private var styleTab = -1
    /** Temas premium cuya miniatura se está viendo en el otro modo (claro u oscuro) con su selector. */
    private val styleFlip = java.util.HashSet<String>()

    /** Grupo de botones tipo «segmented» suelto (sin fila de ajuste). */
    private fun segGroup(opts: Array<String>, sel: Int, cb: IntCb): LinearLayout {
        val g = LinearLayout(this)
        g.background = round(BTN, 18f)
        val pp = (3 * s).toInt()
        g.setPadding(pp, pp, pp, pp)
        for (i in opts.indices) {
            val idx = i
            val on = i == sel
            val o = tv(opts[i], 13f, if (on) Color.WHITE else SOFT, on)
            o.gravity = Gravity.CENTER
            o.text = o.text.toString() + " "
            o.ellipsize = null
            o.setPadding((16 * s).toInt(), (7 * s).toInt(), (13 * s).toInt(), (7 * s).toInt())
            if (on) o.background = round(RED, 15f)
            o.setOnClickListener { cb.on(idx) }
            g.addView(o)
        }
        return g
    }

    private fun catStyle(body: LinearLayout) {
        secThemeOwn(body)   // 2.42: lo propio del tema premium puesto (antes en Pantalla de inicio)
        val intro = tv("Cambia el aspecto de la pantalla de inicio con un toque. Puedes seguir ajustando cada detalle en las demás secciones.", 13f, MUTED, false)
        multiLine(intro)
        intro.setPadding((6 * s).toInt(), 0, (6 * s).toInt(), (10 * s).toInt())
        body.addView(intro)

        // 2.42: pestañas Temas gratis | Temas premium (se abre en la del tema en uso) y, a la derecha, Horizontal | Vertical
        if (stylePreview >= 0 && stylePreviewFor != vertical) stylePreview = -1
        val portrait = if (stylePreview < 0) vertical else stylePreview == 1
        val tab = if (styleTab >= 0) styleTab else if (premiumActive()) 1 else 0
        val tabs = LinearLayout(this)
        tabs.gravity = Gravity.CENTER_VERTICAL
        tabs.addView(segGroup(arrayOf("Temas gratis", "Temas premium"), tab, IntCb { i ->
            styleTab = i
            settingsScroll = null   // la otra pestaña empieza arriba
            showSettings(C_STYLE)
        }))
        tabs.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        tabs.addView(segGroup(arrayOf("Horizontal", "Vertical"), if (portrait) 1 else 0, IntCb { i ->
            stylePreview = i
            stylePreviewFor = vertical
            showSettings(C_STYLE)
        }))
        tabs.setPadding((2 * s).toInt(), 0, (2 * s).toInt(), (12 * s).toInt())
        body.addView(tabs)
        if (tab == 1) { premiumGallery(body, portrait); return }

        // mismas reglas que la pantalla de inicio, para que la miniatura muestre lo que de verdad aparece
        val navShown = prefs.getInt("nav_btn_size", 0) != 3
        val cm = prefs.getString("conn_buttons", "both")
        val hasPanel = "none" != cm || prefs.getBoolean("weather_on", true)
        val labels = prefs.getBoolean("dock_labels", true)
        val forceCompact = portrait && vertical && shortVertical
        // horizontal: 2 por fila; vertical: las 4 en una fila (son altas)
        val perRow = if (portrait) 4 else 2
        val cellGap = if (portrait) 10f else 12f
        var rowL: LinearLayout? = null
        for (i in FREE_THEMES.indices) {
            val t = FREE_THEMES[i]
            if (i % perRow == 0) {
                val rl = LinearLayout(this)
                rl.orientation = LinearLayout.HORIZONTAL
                val rlp = LinearLayout.LayoutParams(-1, -2)
                rlp.bottomMargin = (cellGap * s).toInt()
                body.addView(rl, rlp)
                rowL = rl
            }
            val inUse = themeInUse(t)
            val cell = LinearLayout(this)
            cell.orientation = LinearLayout.VERTICAL
            cell.background = round(if (inUse) RED_DARK else CARD, 16f)
            val cp = ((if (portrait) 8 else 10) * s).toInt()
            cell.setPadding(cp, cp, cp, (12 * s).toInt())
            val th = ThemeThumb(this, s, portrait, t.car, t.left, t.gauge, "bl" == t.corner,
                t.compact || forceCompact, t.left, navShown, labels, t.panel && hasPanel)
            th.selected = inUse
            cell.addView(th, LinearLayout.LayoutParams(-1, -2))
            val nameRow = LinearLayout(this)
            nameRow.gravity = Gravity.CENTER_VERTICAL
            nameRow.setPadding((4 * s).toInt(), (10 * s).toInt(), (4 * s).toInt(), 0)
            val nm = tv(t.name, if (portrait) 14f else 15f, TEXT, true)
            multiLine(nm)
            nameRow.addView(nm, LinearLayout.LayoutParams(0, -2, 1f))
            if (inUse && !portrait) {
                val badge = tv("En uso", 11f, 0xFFFFFFFF.toInt(), true)
                badge.background = round(RED, 10f)
                badge.setPadding((8 * s).toInt(), (2 * s).toInt(), (8 * s).toInt(), (2 * s).toInt())
                nameRow.addView(badge)
            }
            cell.addView(nameRow)
            if (inUse && portrait) {
                // celda angosta: la etiqueta va debajo del nombre para que no lo corte
                val badge = tv("En uso", 11f, 0xFFFFFFFF.toInt(), true)
                badge.background = round(RED, 10f)
                badge.setPadding((8 * s).toInt(), (2 * s).toInt(), (8 * s).toInt(), (2 * s).toInt())
                val blp = LinearLayout.LayoutParams(-2, -2)
                blp.leftMargin = (4 * s).toInt()
                blp.topMargin = (4 * s).toInt()
                cell.addView(badge, blp)
            }
            // la descripción completa, sin cortar: dice exactamente lo que cambia al aplicar el tema
            val ds = tv(if (portrait) t.descV else t.descH, 12f, MUTED, false)
            multiLine(ds)
            ds.setLineSpacing(2 * s, 1f)
            ds.setPadding((4 * s).toInt(), (3 * s).toInt(), (4 * s).toInt(), 0)
            cell.addView(ds)
            val clp = LinearLayout.LayoutParams(0, -1, 1f)
            if (i % perRow != perRow - 1) clp.rightMargin = (cellGap * s).toInt()
            rowL!!.addView(cell, clp)
            cell.setOnClickListener { applyFreeTheme(t) }
        }
    }

    private fun section(body: LinearLayout, name: String?): LinearLayout {
        val h2 = tv(I18n.t(name).uppercase(I18n.loc), 11f, MUTED, true)
        h2.setPadding((6 * s).toInt(), (10 * s).toInt(), 0, (8 * s).toInt())
        body.addView(h2)
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = round(CARD, 16f)
        card.setPadding((18 * s).toInt(), (4 * s).toInt(), (18 * s).toInt(), (4 * s).toInt())
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.bottomMargin = (10 * s).toInt()
        body.addView(card, lp)
        return card
    }

    private fun rowBase(card: LinearLayout, title: String?, sub: String?): LinearLayout {
        if (card.childCount > 0) {
            val d = View(this)
            d.setBackgroundColor(BTN)
            card.addView(d, LinearLayout.LayoutParams(-1, Math.max(1, s.toInt())))
        }
        val r = LinearLayout(this)
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(0, (12 * s).toInt(), 0, (12 * s).toInt())
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        // separación con el control de la derecha: con letra XL el texto quedaba pegado a los botones (2.19)
        col.setPadding(0, 0, (16 * s).toInt(), 0)
        val t = tv(title ?: "", 15f, TEXT, true)
        t.isSingleLine = false
        col.addView(t)
        if (sub != null && sub.length > 0) {
            val st = tv(sub, 12f, MUTED, false)
            st.isSingleLine = false
            st.setPadding(0, (3 * s).toInt(), 0, 0)
            col.addView(st)
        }
        r.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        card.addView(r, LinearLayout.LayoutParams(-1, -2))
        return r
    }

    private fun row(card: LinearLayout, title: String?, sub: String?, value: String?, onClick: Runnable?) {
        val r = rowBase(card, title, sub)
        if (value != null) {
            val v = tv(value, 14f, MUTED, false)
            v.gravity = Gravity.RIGHT
            v.setPadding((12 * s).toInt(), 0, (4 * s).toInt(), 0)
            r.addView(v, LinearLayout.LayoutParams((220 * s).toInt(), -2))
        }
        if (onClick != null) {
            val ch = icon("chevron_right", 20f)
            ch.alpha = 0.6f
            r.addView(ch, LinearLayout.LayoutParams((20 * s).toInt(), (20 * s).toInt()))
            r.setOnClickListener { onClick.run() }
        }
    }

    /** Fila que muestra la opción elegida y abre una lista para cambiarla (cuando las opciones no caben en botones). */
    private fun choice(card: LinearLayout, title: String?, sub: String?, opts: Array<String>, sel: Int, cb: IntCb) {
        row(card, title, sub, I18n.t(opts[Math.max(0, Math.min(opts.size - 1, sel))]), Runnable {
            val tr = Array<CharSequence>(opts.size) { "" }
            for (i in opts.indices) tr[i] = I18n.t(opts[i])
            TB(this@Main, dlg()).raw()
                .setTitle(I18n.t(title))
                .setSingleChoiceItems(tr, sel, object : DialogInterface.OnClickListener {
                    override fun onClick(d: DialogInterface, w: Int) {
                        d.dismiss()
                        cb.on(w)
                    }
                })
                .show()
        })
    }

    private fun segmented(card: LinearLayout, title: String?, sub: String?, opts: Array<String>, sel: Int, cb: IntCb) {
        val r = rowBase(card, title, sub)
        val g = LinearLayout(this)
        g.background = round(BTN, 18f)
        val p = (3 * s).toInt()
        g.setPadding(p, p, p, p)
        for (i in opts.indices) {
            val idx = i
            val o = tv(opts[i], 13f, if (i == sel) Color.WHITE else SOFT, i == sel)
            o.gravity = Gravity.CENTER
            // en Android 11+ la «o» final salía cortada («Clarc»): un espacio al final le da aire a la última letra
            o.text = o.text.toString() + " "
            o.ellipsize = null
            o.setPadding((15 * s).toInt(), (7 * s).toInt(), (12 * s).toInt(), (7 * s).toInt())
            if (i == sel) o.background = round(RED, 15f)
            o.setOnClickListener { cb.on(idx) }
            g.addView(o)
        }
        r.addView(g)
    }

    private fun toggle(card: LinearLayout, title: String?, sub: String?, on: Boolean, cb: IntCb) {
        val r = rowBase(card, title, sub)
        val sw = FrameLayout(this)
        sw.background = round(if (on) RED else BTN, 14f)
        val knob = View(this)
        val k = GradientDrawable()
        k.shape = GradientDrawable.OVAL
        k.setColor(Color.WHITE)
        knob.background = k
        val klp = FrameLayout.LayoutParams((22 * s).toInt(), (22 * s).toInt())
        klp.gravity = (if (on) Gravity.RIGHT else Gravity.LEFT) or Gravity.CENTER_VERTICAL
        val km = (3 * s).toInt()
        klp.leftMargin = km
        klp.rightMargin = km
        sw.addView(knob, klp)
        r.addView(sw, LinearLayout.LayoutParams((50 * s).toInt(), (28 * s).toInt()))
        r.setOnClickListener { cb.on(if (on) 0 else 1) }
    }

    // ── 2.42 (Bloque 28, #91): las opciones según el tema puesto ──
    // Cada tema premium arma la pantalla con su propio código y solo usa parte de las opciones de Pantalla de inicio y
    // Barra de apps. Las que no usa se ven atenuadas, no se pueden tocar y dicen por qué; vuelven solas al cambiar de tema.

    /** El tema premium en uso, o null con un tema gratis (el diseño clásico, donde todo aplica). */
    private fun themeId(): String? = if (premiumActive()) prefs.getString("premium_theme", Aurora.ID) else null

    /** Por qué la opción no cambia nada con el tema puesto (en español, con el nombre del tema), o null si aplica. */
    private fun themeOff(opt: String): String? {
        val id = themeId()
        if (id == null) return null
        val au = Aurora.ID == id
        val cob = Cobalto.ID == id
        val fa = Faro.ID == id
        val cb = Carbono.ID == id
        val cd = Cards.ID == id
        val ck = Cockpit.ID == id
        val mg = Mirage.ID == id
        var r: String? = null
        if (mg) {
            // Mirage Glass: usa el velocímetro (sus 3 estilos), los nombres de la barra y ocultar el reproductor
            if ("player_side" == opt) r = "Con {} las tarjetas tienen un lugar fijo"
            else if ("show_car" == opt) r = "{} no tiene tarjeta del vehículo"
            else if ("map_gauge" == opt) r = "{} tiene su propio velocímetro"
            else if ("nav_btn" == opt) r = "Con {} se navega con «Ir a…» del mapa"
            else if ("oil_home" == opt) r = "{} tiene su propia tarjeta de mantenimientos"
            else if ("center_card" == opt) r = "Con {} la ventana muestra el mapa o tu celular"
            return if (r == null) null else r.replace("{}", Prem.name(id))
        }
        if ("player_side" == opt) r = if (cb) "Con {} el reproductor va sobre el mapa" else if (au || cob || fa) "Con {} las tarjetas tienen un lugar fijo" else null
        else if ("show_player" == opt) r = if (au || cob) "Con {} las tarjetas tienen un lugar fijo" else null
        else if ("show_car" == opt) r = if (au || cob) "Con {} las tarjetas tienen un lugar fijo" else if (fa || cb) "{} siempre muestra tu vehículo" else "{} no tiene tarjeta del vehículo"
        else if ("speedo" == opt) r = if (cb || cd || ck) "{} tiene su propio velocímetro" else null
        else if ("map_gauge" == opt) r = "{} tiene su propio velocímetro"
        else if ("nav_btn" == opt) r = if (fa || cb || cd || ck) "Con {} se navega con «Ir a…» del mapa" else null
        else if ("dock_labels" == opt) r = if (au || cob || fa || cb) "La barra de {} no tiene espacio para los nombres" else null
        else if ("oil_home" == opt) r = if (fa || cb || cd || ck) "{} tiene su propia tarjeta de mantenimientos" else null
        return if (r == null) null else r.replace("{}", Prem.name(id))
    }

    /** Atenúa la última fila de la tarjeta: no se puede tocar, dice por qué debajo del texto y al tocarla lo repite. */
    private fun dimLast(card: LinearLayout?, why: String?) {
        if (why == null || card == null) return
        var r: LinearLayout? = null
        var i = card.childCount - 1
        while (i >= 0 && r == null) {
            if (card.getChildAt(i) is LinearLayout) r = card.getChildAt(i) as LinearLayout
            i--
        }
        val rw = r ?: return
        lockTree(rw)
        rw.alpha = 0.42f
        if (rw.childCount > 0 && rw.getChildAt(0) is LinearLayout) {
            val w = tv(why, 12f, SOFT, false)
            w.isSingleLine = false
            w.typeface = Typeface.create("sans-serif", Typeface.ITALIC)
            w.setPadding(0, (4 * s).toInt(), 0, 0)
            (rw.getChildAt(0) as LinearLayout).addView(w)
        }
        rw.setOnClickListener { toast(why) }
    }

    /** Arriba de Pantalla de inicio y Barra de apps con un tema premium: cuál está puesto y qué significa lo atenuado. */
    private fun themeBanner(body: LinearLayout) {
        val id = themeId()
        if (id == null) return
        val b = LinearLayout(this)
        b.gravity = Gravity.CENTER_VERTICAL
        val d = round(RED_DARK, 16f)
        d.setStroke(Math.max(1, s.toInt()), (RED and 0x00FFFFFF) or 0x55000000)
        b.background = d
        b.setPadding((16 * s).toInt(), (12 * s).toInt(), (12 * s).toInt(), (12 * s).toInt())
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(0, 0, (12 * s).toInt(), 0)
        val t = tv("Tema en uso: " + Prem.name(id), 15f, TEXT, true)
        t.isSingleLine = false
        col.addView(t)
        val st = tv("Las opciones atenuadas no cambian nada con este tema. Vuelven a funcionar si cambias de tema.", 12f, SOFT, false)
        st.isSingleLine = false
        st.setPadding(0, (3 * s).toInt(), 0, 0)
        col.addView(st)
        b.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        val btn = tv("Cambiar tema", 13f, TEXT, true)
        btn.text = btn.text.toString() + " "
        btn.ellipsize = null
        btn.background = round(BTN, 16f)
        btn.setPadding((14 * s).toInt(), (8 * s).toInt(), (14 * s).toInt(), (8 * s).toInt())
        b.addView(btn)
        val go = View.OnClickListener { settingsSub = null; showSettings(C_STYLE) }
        btn.setOnClickListener(go)
        b.setOnClickListener(go)
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.bottomMargin = (4 * s).toInt()
        body.addView(b, lp)
    }

    private fun appLabel(key: String, def: String): String {
        val c = prefs.getString(key, null)
        return if (c == null) def else labelOf(c)
    }

    private fun edit(key: String, title: String, def: String): Runnable = Runnable { editText(key, title, def) }

    // ── categorías ──

    private fun catVehicle(body: LinearLayout) {
        val c = section(body, "Datos")
        row(c, "Tu nombre", "Aparece en el saludo de la pantalla de inicio", prefs.getString("user_name", ""), edit("user_name", "Tu nombre", ""))
        row(c, "Nombre del vehículo", null, prefs.getString("car_name", "Mi vehículo"), edit("car_name", "Nombre del vehículo", "Mi vehículo"))
        row(c, "Etiqueta", "Versión o placa. Déjala vacía para ocultarla", prefs.getString("car_tag", ""), edit("car_tag", "Etiqueta (vacío para ocultarla)", ""))
        val f = section(body, "Foto")
        row(f, "Foto del vehículo", "Se usa tal cual; si quieres, le puedes quitar el fondo", if (CarPhoto.load(this) != null) "Configurada" else "Sin foto",
            Runnable { photoMenu() })
        val un = section(body, "Unidades")
        val su = prefs.getString("speed_unit", "auto")
        segmented(un, "Velocidad", "Automático: mph en EE. UU. y Reino Unido", arrayOf("Auto", "km/h", "mph"), if ("kmh" == su) 1 else if ("mph" == su) 2 else 0,
            IntCb { i ->
                prefs.edit().putString("speed_unit", if (i == 1) "kmh" else if (i == 2) "mph" else "auto").apply(); rebuild(); showSettings(settingsCat)
            })
        // #87 (RGalindo2004): unidad del tablero para el aceite y los mantenimientos, aparte de la velocidad
        val mu = prefs.getString("maint_unit", "same")
        segmented(un, "Mantenimientos", "La de tu tablero, para el aceite y los mantenimientos (p. ej. un carro importado que marca millas)",
            arrayOf("Como la velocidad", "km", "mi"), if ("km" == mu) 1 else if ("mi" == mu) 2 else 0,
            IntCb { i ->
                prefs.edit().putString("maint_unit", if (i == 1) "km" else if (i == 2) "mi" else "same").apply(); rebuild(); showSettings(settingsCat)
            })
        val unitLbl = if (useMph()) " mph" else " km/h"
        val offLbl = Array(SPEED_OFFSETS.size) { "" }
        for (i in offLbl.indices)
            offLbl[i] = if (i == 0) I18n.t("Ninguna") else if (SPEED_OFFSETS[i].endsWith("%")) SPEED_OFFSETS[i].replace("%", " %") else SPEED_OFFSETS[i] + unitLbl
        choice(un, "Corrección del velocímetro", "Suma o resta a la velocidad del GPS para que coincida con el tablero de tu carro",
            offLbl, indexOfMax(SPEED_OFFSETS, prefs.getString("speed_offset", "0")), IntCb { i ->
                prefs.edit().putString("speed_offset", SPEED_OFFSETS[i]).apply(); rebuild(); showSettings(settingsCat)
            })
        // Equipo: marca de la pantalla. Automático detecta FYT (com.syu.ms); con FYT se ofrecen las luces y los datos del carro
        val eq = section(body, "Equipo")
        val hws = arrayOf("auto", "generic", "fyt")
        val det = Fyt.detect(this)
        val detTxt = if (det) I18n.t("Detectada:") + " FYT" + (if (Fyt.platform().length > 0) " · " + Fyt.platform() else "")
                else I18n.t("No se detectó una marca con funciones propias")
        segmented(eq, "Marca de la pantalla", detTxt, arrayOf("Auto", "Genérica", "FYT"),
            indexOfMax(hws, prefs.getString("hw", "generic")), IntCb { i ->
                prefs.edit().putString("hw", hws[i]).apply()
                stopFyt(); startFyt()
                applyThemeNow(); applyAccent(); rebuild(); showSettings(settingsCat)   // «Sistema» pasa a seguir (o no) las luces
            })
        if (fytOn()) {
            toggle(eq, "Datos del carro", "Elige qué datos del carro se ven arriba, junto al Wi-Fi",
                prefs.getBoolean("fyt_data", false), IntCb { i ->
                    prefs.edit().putBoolean("fyt_data", i == 1).apply()
                    if (i == 1) startFyt() else stopFyt()
                    rebuild(); showSettings(settingsCat)
                })
            if (prefs.getBoolean("fyt_data", false)) {
                toggle(eq, "Tensión de la batería", "Medida por la pantalla; no necesita la caja CAN",
                    prefs.getBoolean("fyt_volt", false), IntCb { i ->
                        prefs.edit().putBoolean("fyt_volt", i == 1).apply(); updateCarData(); showSettings(settingsCat)
                    })
                toggle(eq, "Temperatura exterior", "Del sensor del carro; necesita la caja CAN",
                    prefs.getBoolean("fyt_temp", false), IntCb { i ->
                        prefs.edit().putBoolean("fyt_temp", i == 1).apply(); updateCarData(); showSettings(settingsCat)
                    })
            }
            val fytNow = fyt
            if (fytNow != null) {
                val now = carDataText(true)
                row(eq, "Lectura actual", I18n.t("Servicio com.syu.ms:") + " " + I18n.t(fytNow.state)
                        + (if (fytNow.canType > 0) " · CAN " + fytNow.canType else if (fytNow.canType == 0) " · " + I18n.t("sin caja CAN") else ""),
                    if (now.length > 0) now else I18n.t("Esperando datos"), Runnable { showSettings(settingsCat) })
            }
            val l = Fyt.lights(this)
            row(eq, "Luces del carro", "Para seguirlas, elige Apariencia → Tema → Modo → Sistema",
                if (l < 0) I18n.t("Sin datos") else I18n.t(if (l == 1) "Encendidas" else "Apagadas"), Runnable { showSettings(C_LOOK) })
        }
        // 2.26: escáner OBD-II (motor del PR #42 de Jaacern). Apagado por defecto: sin él, nada cambia en el inicio
        val ob = section(body, "Escáner OBD-II")
        row(ob, "Guía del escáner", "Qué comprar, cómo conectarlo y qué significa cada cosa · sin internet", null, obdGo("obd_guide"))
        toggle(ob, "Monitor del motor", "Con un escáner ELM327 por Wi-Fi o Bluetooth: temperatura, batería, alertas por voz y códigos de falla",
            obdOn(), IntCb { i -> if (i == 1) obdDialogs().turnOn() else obdDialogs().turnOff() })
        if (obdOn()) {
            row(ob, "Escáner OBD-II", ObdDialogs.deviceName(this) + " · " + obdStateText(), null, obdGo("obd"))
            row(ob, "Abrir el panel del vehículo", "También con la pestaña del borde o con un botón de la barra", null,
                Runnable { openVehiclePanel() })
        }
        val mt = section(body, "Mantenimientos")
        row(mt, "Aceite, filtros, SOAT y más", "Ahora están en su propia sección", null, Runnable { showSettings(C_MAINT) })
    }

    /** Mantenimientos (2.20): el kilometraje, el aceite de siempre (sin perder lo configurado) y los demás. */
    private fun catMaint(body: LinearLayout) {
        val k = section(body, "Kilometraje")
        if (prefs.contains("odo_base_km"))
            rowIc(k, "speed", "Kilometraje actual", "Estimado con el GPS. Corrígelo con el del tablero cuando quieras", "≈ " + fmtDist(odoKm()),
                Runnable { askOdo(null) })
        else
            rowIc(k, "speed", "Kilometraje del tablero", "Escríbelo una vez y StradaOS le suma lo que recorras con el GPS", I18n.t("Configurar"),
                Runnable { askOilUnit(Runnable { askOdo(null) }) })
        val o = section(body, "Cambio de aceite")
        toggle(o, "Recordatorio de cambio de aceite", "Avisa cuando toca el cambio", oilOn(), IntCb { i ->
            if (i == 1 && !prefs.contains("odo_base_km")) { oilSetup(); return@IntCb }
            prefs.edit().putBoolean("oil_on", i == 1).apply(); updateOilBadge(); showSettings(settingsCat)
        })
        if (oilOn()) {
            row(o, "Cada cuánto", null, fmtDist(prefs.getFloat("oil_interval_km", 5000f)), Runnable { askInterval(null) })
            row(o, "Último cambio", "Kilometraje del tablero cuando se hizo", fmtDist(prefs.getFloat("oil_last_km", 0f)), Runnable { askLast(null) })
            row(o, "Próximo cambio", null, fmtDist(oilNextKm()), Runnable { oilMenu() })
            row(o, "Ya hice el cambio de aceite", null, null, Runnable { oilDone() })
        }
        addIcon(o, 0, "oil_barrel")
        maintSection(body)
        val h = section(body, "En el inicio")
        if (carSpeed) {
            toggle(h, "Mantenimiento en el inicio", "Junto a la velocidad se ve el más próximo (el aceite u otro). Los avisos siguen saliendo aunque lo ocultes",
                prefs.getBoolean("oil_home", true), IntCb { i ->
                    prefs.edit().putBoolean("oil_home", i == 1).apply(); rebuild()
                })
            dimLast(h, themeOff("oil_home"))
        } else
            row(h, "Mantenimiento en el inicio", "Se muestra junto a la velocidad: activa «Velocidad y servicio» en Pantalla de inicio", null,
                Runnable { showSettings(C_HOME) })
    }

    /** Ícono al comienzo de la fila «n» de una tarjeta de Ajustes (las filas van separadas por líneas). */
    private fun addIcon(card: LinearLayout, rowIndex: Int, ic: String) {
        try {
            var seen = -1
            for (i in 0 until card.childCount) {
                val v = card.getChildAt(i)
                if (v !is LinearLayout) continue
                if (++seen != rowIndex) continue
                val iv = icon(ic, 22f)
                iv.setColorFilter(RED)
                val lp = LinearLayout.LayoutParams((22 * s).toInt(), (22 * s).toInt())
                lp.rightMargin = (14 * s).toInt()
                v.addView(iv, 0, lp)
                return
            }
        } catch (ignored: Throwable) { }
    }

    private fun rowIc(card: LinearLayout, ic: String, title: String?, sub: String?, value: String?, onClick: Runnable?) {
        var before = 0
        for (i in 0 until card.childCount) if (card.getChildAt(i) is LinearLayout) before++
        row(card, title, sub, value, onClick)
        addIcon(card, before, ic)
    }

    private fun catLook(body: LinearLayout) {
        val c = section(body, "Tema")
        val t = prefs.getString("theme", "dark")
        val themes = arrayOf("dark", "light", "auto", "system")
        val fy = fytOn()
        segmented(c, "Modo", if (fy) "Auto: por horario. Sistema: sigue las luces del carro (pantalla FYT)"
                else "Auto: por horario. Sistema: sigue el modo oscuro de la pantalla (algunas lo cambian al encender las luces)",
            arrayOf("Oscuro", "Claro", "Auto", "Sistema"),
            indexOfMax(themes, t), IntCb { i ->
                prefs.edit().putString("theme", themes[i]).apply()
                applyThemeNow(); applyAccent(); rebuild(); showSettings(settingsCat)
            })
        if ("auto" == t) {
            val sunOn = prefs.getBoolean("auto_sun", false)
            val brOn = prefs.getBoolean("auto_bright", false)
            choice(c, "Horario", "Amanecer y atardecer: se calcula con el GPS, sin internet. Brillo: para pantallas que bajan el brillo al encender las luces",
                arrayOf("Horas fijas", "Amanecer y atardecer", "Brillo de la pantalla"),
                if (brOn) 2 else if (sunOn) 1 else 0, IntCb { i ->
                    prefs.edit().putBoolean("auto_sun", i == 1).putBoolean("auto_bright", i == 2).apply()
                    brightDark = null
                    applyThemeNow(); applyAccent(); rebuild(); showSettings(settingsCat)
                })
            val sun = sunToday()
            val bright = if (brOn) brightnessPct() else -1
            if (brOn && bright >= 0) {
                row(c, "Brillo actual", "Prende y apaga las luces del carro para ver cuánto cambia", "$bright %", null)
                val lv = intArrayOf(10, 15, 20, 25, 30, 35, 40, 45, 50, 60, 70, 80, 90)
                val lo = Array(lv.size) { "" }
                val cur = prefs.getInt("bright_dark", 40)
                var sel = 6
                for (i in lv.indices) { lo[i] = lv[i].toString() + " %"; if (lv[i] == cur) sel = i }
                choice(c, "Oscuro con brillo menor a", "Elige un nivel entre el brillo de día y el de noche", lo, sel, IntCb { i ->
                    prefs.edit().putInt("bright_dark", lv[i]).apply()
                    brightDark = null
                    applyThemeNow(); applyAccent(); rebuild(); showSettings(settingsCat)
                })
            } else if (!brOn && sunOn && sun != null) {
                row(c, "Hoy", I18n.t("Amanecer") + " " + fmtMinutes(sun[0]) + " · " + I18n.t("Atardecer") + " " + fmtMinutes(sun[1])
                    + " · " + I18n.t("oscuro desde el atardecer hasta el amanecer"), null, null)
            } else {
                if (brOn) row(c, "Esta pantalla no informa su brillo", "Mientras tanto usa las horas fijas", "", null)
                else if (sunOn) row(c, "Esperando la ubicación del GPS", "Mientras tanto usa las horas fijas", "", null)
                row(c, "Oscuro desde", null, fmtMinutes(prefs.getInt("dark_start", 18 * 60)), Runnable {
                    askDarkTime("dark_start", 18 * 60, "Oscuro desde")
                })
                row(c, "Claro desde", null, fmtMinutes(prefs.getInt("dark_end", 6 * 60)), Runnable {
                    askDarkTime("dark_end", 6 * 60, "Claro desde")
                })
            }
        }
        // Espera antes de cambiar de tema, en cada sentido (por defecto sin espera, como siempre)
        // primero solo el interruptor; las dos esperas aparecen al activarlo (menos cosas para quien no lo usa)
        if ("auto" == t || "system" == t) {
            val dOn = themeDelayOn()
            toggle(c, "Espera para cambiar de tema", "Evita cambios de golpe, p. ej. al apagar el carro de noche",
                dOn, IntCb { i ->
                    val e = prefs.edit().putBoolean("theme_delay_on", i == 1)
                    // al activarla por primera vez: 5 s para volver a claro, el caso típico
                    if (i == 1 && prefs.getInt("theme_delay_dark", 0) <= 0 && prefs.getInt("theme_delay_light", 0) <= 0)
                        e.putInt("theme_delay_light", 5)
                    e.apply()
                    applyThemeNow(); applyAccent(); rebuild(); showSettings(settingsCat)
                })
        }
        if (("auto" == t || "system" == t) && themeDelayOn()) {
            val dd = prefs.getInt("theme_delay_dark", 0)
            val dl = prefs.getInt("theme_delay_light", 0)
            var sd = 0
            var sl = 0
            for (i in THEME_DELAYS.indices) { if (THEME_DELAYS[i] == dd) sd = i; if (THEME_DELAYS[i] == dl) sl = i }
            choice(c, "Espera para pasar a oscuro", "Cuánto debe durar el cambio (luces encendidas, poco brillo…) antes de oscurecer",
                THEME_DELAY_LBL, sd, IntCb { i ->
                    prefs.edit().putInt("theme_delay_dark", THEME_DELAYS[i]).apply()
                    showSettings(settingsCat)
                })
            choice(c, "Espera para pasar a claro", "Útil si al apagar el carro de noche se apagan las luces y la pantalla pasa a claro de golpe",
                THEME_DELAY_LBL, sl, IntCb { i ->
                    prefs.edit().putInt("theme_delay_light", THEME_DELAYS[i]).apply()
                    showSettings(settingsCat)
                })
        }
        val a = section(body, "Color de acento")
        val r = rowBase(a, "Color", "Botones, anillo del reproductor, ruta y etiquetas")
        val dots = LinearLayout(this)
        val curAcc = prefs.getInt("accent", 0xFFFE3211.toInt())
        for (i in ACCENT_COLORS.indices) {
            val col = ACCENT_COLORS[i]
            val d = View(this)
            val g = GradientDrawable()
            g.shape = GradientDrawable.OVAL
            g.setColor(col)
            if (col == curAcc) g.setStroke((3 * s).toInt(), TEXT)
            d.background = g
            val lp = LinearLayout.LayoutParams((28 * s).toInt(), (28 * s).toInt())
            lp.leftMargin = (8 * s).toInt()
            dots.addView(d, lp)
            d.setOnClickListener {
                prefs.edit().putInt("accent", col).apply(); applyAccent(); rebuild()
            }
        }
        r.addView(dots)
        val tx = section(body, "Texto")
        segmented(tx, "Tamaño de la letra", "Para leer mejor de lejos o que quepa más", arrayOf("S", "M", "L", "XL"), prefs.getInt("font_size", 1), IntCb { i ->
            prefs.edit().putInt("font_size", i).apply(); rebuild(); showSettings(settingsCat)
        })
    }

    /** Íconos de la barra y pack de íconos. Desde la 2.42 están en Barra de apps (antes en Apariencia). */
    private fun secIcons(body: LinearLayout) {
        val ic = section(body, "Íconos")
        val appStyle = "apps" == prefs.getString("dock_style", "circle")
        segmented(ic, "Íconos de la barra", "Apps: el ícono de la app que abre cada botón (radio, cámara…)", arrayOf("StradaOS", "Apps"), if (appStyle) 1 else 0, IntCb { i ->
            prefs.edit().putString("dock_style", if (i == 1) "apps" else "circle").apply(); rebuild(); showSettings(settingsCat)
        })
        val packs = IconPack.installed(this)
        val curPack = prefs.getString("icon_pack", "")
        var curLabel = I18n.t("Ninguno")
        for (pk in packs) if (pk[0] == curPack) curLabel = pk[1]
        row(ic, "Pack de íconos", if (packs.isEmpty()) "Instala uno (los de Nova o ADW sirven) y elígelo aquí" else "Cambia los íconos de la barra y del cajón de apps",
            curLabel, Runnable {
                if (packs.isEmpty()) { toast("No hay packs de íconos instalados"); return@Runnable }
                val names = Array<CharSequence>(packs.size + 1) { "" }
                names[0] = I18n.t("Ninguno (íconos de siempre)")
                var sel = 0
                val cp = prefs.getString("icon_pack", "")
                for (i in packs.indices) { names[i + 1] = packs[i][1]; if (packs[i][0] == cp) sel = i + 1 }
                TB(this@Main, dlg()).raw()
                    .setTitle(I18n.t("Pack de íconos"))
                    .setSingleChoiceItems(names, sel, object : DialogInterface.OnClickListener {
                        override fun onClick(d: DialogInterface, w: Int) {
                            d.dismiss()
                            if (w == 0) prefs.edit().remove("icon_pack").apply()
                            else {
                                val pk = packs[w - 1][0]
                                val ip = IconPack.get(this@Main, pk)
                                if (ip == null) { toast("Ese pack no trae la lista de íconos (appfilter)"); return }
                                prefs.edit().putString("icon_pack", pk).apply()
                                if ("apps" != prefs.getString("dock_style", "circle")) prefs.edit().putString("dock_style", "apps").apply()
                                toast(I18n.t("Pack listo: {} íconos").replace("{}", ip.size().toString()))
                            }
                            rebuild(); showSettings(settingsCat)
                        }
                    })
                    .show()
            })
    }

    /** Pantalla de inicio: qué tarjetas se ven, la barra de arriba y el diseño. Con un tema premium, lo que el tema no
     *  usa sale atenuado y dice por qué (2.42, Bloque 28). El mapa pasó a Mapa y clima; el reposo y la pantalla
     *  completa, a Sistema; los ajustes propios del tema, a Personalización. */
    private fun catHome(body: LinearLayout) {
        themeBanner(body)
        if (boxW > 0 && canVertical(boxW, boxH)) {
            // Solo en pantallas casi cuadradas o verticales (en las horizontales no tiene sentido).
            val lk = arrayOf("auto", "horizontal", "vertical")
            val ds = section(body, "Diseño")
            segmented(ds, "Diseño de la pantalla", "Automático: según la forma de la pantalla. Elige Vertical si tu pantalla es vertical y se ve chica en el medio",
                arrayOf("Automático", "Horizontal", "Vertical"),
                indexOfMax(lk, prefs.getString("layout_mode", "auto")), IntCb { i ->
                    prefs.edit().putString("layout_mode", lk[i]).apply(); rebuild()
                })
        }
        val tid = themeId()
        val lay = section(body, "Tarjetas")
        // una sola fila para el lado del reproductor: el del diseño clásico o el propio de Premium Cards y Sport Cockpit
        val psKey = if (Cockpit.ID == tid) "ck_player" else if (Cards.ID == tid) "cards_player" else "player_side"
        val psLeft = "left" == prefs.getString(psKey, if (psKey == "player_side") "right" else "left")
        segmented(lay, "Reproductor de música", if (Cockpit.ID == tid) "Los mantenimientos van del otro lado." else "Ponlo del lado del conductor para tenerlo a la mano",
            arrayOf("Izquierda", "Derecha"), if (psLeft) 0 else 1, IntCb { i ->
                // botones en el orden de la pantalla: izquierda, derecha
                prefs.edit().putString(psKey, if (i == 0) "left" else "right").apply(); rebuild()
            })
        dimLast(lay, themeOff("player_side"))
        toggle(lay, "Tarjeta del reproductor", "Si la ocultas, el mapa gana espacio", showPlayer, IntCb { i ->
            prefs.edit().putBoolean("show_player", i == 1).apply(); rebuild()
        })
        dimLast(lay, themeOff("show_player"))
        toggle(lay, "Tarjeta del vehículo", "Si la ocultas, la velocidad pasa arriba y el mapa y el reproductor ganan espacio", showCar, IntCb { i ->
            prefs.edit().putBoolean("show_car", i == 1).apply(); rebuild()
        })
        dimLast(lay, themeOff("show_car"))
        toggle(lay, "Velocidad y servicio", "En la tarjeta del vehículo (o arriba si la ocultas). Apágalo si tu carro o pantalla no tiene GPS: la foto ocupa ese espacio",
            carSpeed, IntCb { i ->
                prefs.edit().putBoolean("car_speed", i == 1).apply(); rebuild()
            })
        // con un tema premium el velocímetro no depende de la tarjeta del vehículo del diseño clásico
        if (carSpeed && (showCar || tid != null)) {
            segmented(lay, "Velocímetro", "En la tarjeta del vehículo. Toma el color de acento", arrayOf("Digital", "Analógico", "Mixto"),
                prefs.getInt("speedo", 0), IntCb { i ->
                    prefs.edit().putInt("speedo", i).apply(); rebuild()
                })
            dimLast(lay, themeOff("speedo"))
        }
        // solo donde hay dónde dibujarlas: velocímetro analógico o mixto, Faro y Carbono (el digital de los demás
        // temas no tiene espacio libre al lado del número)
        if (carSpeed && (carGauge != null || mapGauge != null || faroGauge != null || carbRpm != null || ckGauge != null))
            toggle(lay, "Revoluciones junto al velocímetro", "Un cuentarrevoluciones chico al lado, con las RPM del escáner OBD (solo mientras está conectado)",
                prefs.getBoolean("speedo_rpm", false), IntCb { i ->
                    // rebuild() vuelve a dibujar Ajustes con el interruptor en su nuevo estado (antes solo se guardaba y el
                    // interruptor no cambiaba hasta salir y volver)
                    prefs.edit().putBoolean("speedo_rpm", i == 1).apply(); rebuild()
                })
        val top = section(body, "Barra de arriba")
        toggle(top, "Íconos de Wi-Fi y Bluetooth", "Arriba, junto al clima. Toca para encender o apagar; déjalo presionado para abrir sus ajustes",
            prefs.getBoolean("status_icons", true), IntCb { i ->
                prefs.edit().putBoolean("status_icons", i == 1).apply(); rebuild()
            })
        val ck = prefs.getString("clock", "auto")
        segmented(top, "Formato de hora", null, arrayOf("Auto", "12 h", "24 h"), if ("12" == ck) 1 else if ("24" == ck) 2 else 0,
            IntCb { i ->
                prefs.edit().putString("clock", if (i == 1) "12" else if (i == 2) "24" else "auto").apply(); updateClock(); showSettings(settingsCat)
            })
    }

    /** Pantalla en reposo (2.22). Desde la 2.42 está en Sistema. */
    private fun secIdle(body: LinearLayout) {
        // 2.22: pantalla en reposo (#27, #28), apagada por defecto
        val idl = section(body, "Pantalla en reposo")
        val idleOn = prefs.getBoolean("idle_on", false)
        toggle(idl, "Pantalla en reposo", "Si no tocas la pantalla un rato, se pone negra con la hora, la fecha y la velocidad. Un toque la quita",
            idleOn, IntCb { i ->
                prefs.edit().putBoolean("idle_on", i == 1).apply(); idleReset(); showSettings(settingsCat)
            })
        if (idleOn) {
            val mins = Array(IDLE_MIN.size) { "" }
            var mSel = 1
            for (i in IDLE_MIN.indices) {
                mins[i] = I18n.t(if (IDLE_MIN[i] == 1) "1 minuto" else IDLE_MIN[i].toString() + " minutos")
                if (IDLE_MIN[i] == prefs.getInt("idle_min", 2)) mSel = i
            }
            choice(idl, "Después de", "Tiempo sin tocar la pantalla", mins, mSel, IntCb { i ->
                prefs.edit().putInt("idle_min", IDLE_MIN[i]).apply(); idleReset(); showSettings(settingsCat)
            })
            choice(idl, "Velocidad", "Con el diseño de velocímetro que prefieras", arrayOf("Digital", "Analógico", "Mixto", "Sin velocidad"),
                prefs.getInt("idle_speed", prefs.getInt("speedo", 0)), IntCb { i ->
                    prefs.edit().putInt("idle_speed", i).apply(); showSettings(settingsCat)
                })
            segmented(idl, "Tamaño", null, arrayOf("Normal", "Grande", "Muy grande"), prefs.getInt("idle_size", 0), IntCb { i ->
                prefs.edit().putInt("idle_size", i).apply(); showSettings(settingsCat)
            })
            choice(idl, "Color de la letra", null, arrayOf("Blanco", "Color de acento", "Gris suave", "Ámbar"),
                prefs.getInt("idle_color", 0), IntCb { i ->
                    prefs.edit().putInt("idle_color", i).apply(); showSettings(settingsCat)
                })
            row(idl, "Ver ahora", "Toca la pantalla para volver", null, Runnable { showIdle() })
        }
    }

    /** Ocultar la barra del sistema. Desde la 2.42 está en Sistema. */
    private fun secFullscreen(body: LinearLayout) {
        if (SDK >= 19) {
            val scr = section(body, "Pantalla completa")
            toggle(scr, "Ocultar la barra del sistema", "Esconde también la barra de navegación de tu pantalla (abajo o al costado). Desliza desde el borde para verla un momento",
                prefs.getBoolean("hide_navbar", false), IntCb { i ->
                    prefs.edit().putBoolean("hide_navbar", i == 1).apply()
                    noImmersive = false; stormCount = 0
                    immersive(); rebuild(); showSettings(settingsCat)
                })
        }
    }

    /** Botones del mapa del inicio (conexión, navegador, velocímetro sobre el mapa). Desde la 2.42 están en Mapa y clima. */
    private fun secMapButtons(body: LinearLayout) {
        val mp = section(body, "Botones del mapa")
        val connKeys = arrayOf("both", "aa", "cp", "none")
        choice(mp, "Botones de conexión", "Con uno o ninguno, el clima ocupa el espacio libre del mapa",
            arrayOf("Android Auto y CarPlay", "Solo Android Auto", "Solo CarPlay", "Ninguno"),
            indexOfMax(connKeys, prefs.getString("conn_buttons", "both")), IntCb { i ->
                prefs.edit().putString("conn_buttons", connKeys[i]).apply(); rebuild()
            })
        val nbSize = prefs.getInt("nav_btn_size", 0)
        choice(mp, "Botón del navegador", "El botón redondo del mapa que abre tu app de navegación",
            arrayOf("Normal", "Grande", "Muy grande", "Oculto"), nbSize, IntCb { i ->
                prefs.edit().putInt("nav_btn_size", i).apply(); rebuild()
            })
        val navOff = themeOff("nav_btn")
        dimLast(mp, navOff)
        if (nbSize != 3 && navOff == null) {
            val sideKeys = arrayOf("auto", "left", "right")
            segmented(mp, "Lado del botón del navegador", "Automático: del lado del reproductor (el del conductor)",
                arrayOf("Automático", "Izquierda", "Derecha"),
                indexOfMax(sideKeys, prefs.getString("nav_btn_side", "auto")), IntCb { i ->
                    prefs.edit().putString("nav_btn_side", sideKeys[i]).apply(); rebuild()
                })
        }
        val mgOff = themeOff("map_gauge")
        if (carSpeed && !showCar) {
            val mg = prefs.getBoolean("map_gauge", false)
            toggle(mp, "Velocímetro sobre el mapa", "Redondo, en una esquina del mapa (en vez de la velocidad de arriba)", mg, IntCb { i ->
                prefs.edit().putBoolean("map_gauge", i == 1).apply(); rebuild()
            })
            dimLast(mp, mgOff)
            if (mg && mgOff == null) {
                val corners = arrayOf("auto", "tl", "tr", "bl", "br")
                choice(mp, "Esquina del velocímetro", "Automático: arriba, en el lado contrario al botón del navegador",
                    arrayOf("Automático", "Arriba a la izquierda", "Arriba a la derecha", "Abajo a la izquierda", "Abajo a la derecha"),
                    indexOfMax(corners, prefs.getString("map_gauge_corner", "auto")), IntCb { i ->
                        prefs.edit().putString("map_gauge_corner", corners[i]).apply(); rebuild()
                    })
                segmented(mp, "Tamaño del velocímetro", "En pantallas bajas se limita para no tapar el mapa", arrayOf("Pequeño", "Normal", "Grande"),
                    prefs.getInt("map_gauge_size", 1), IntCb { i ->
                        prefs.edit().putInt("map_gauge_size", i).apply(); rebuild()
                    })
            }
        }
    }

    /** Lo propio del tema premium en uso (color del carro, intensidad del mapa), arriba en Personalización (2.42). */
    private fun secThemeOwn(body: LinearLayout) {
        if (!premiumActive()) return
        val pid = prefs.getString("premium_theme", Aurora.ID)
        if (Mirage.ID == pid) {
            // Mirage Glass (2.46): el fondo (también con un toque sostenido en un espacio libre del inicio) y el lado de
            // la ventana del celular
            val pn = section(body, "Ajustes de " + Prem.name(pid))
            row(pn, "Fondo", "Detrás del vidrio. También tocando sostenido un espacio libre del inicio", I18n.t(Mirage.wallName(Mirage.wall())),
                Runnable { mirageWallDialog() })
            segmented(pn, "Ventana del celular", "Sin celular conectado muestra el mapa en vivo", arrayOf("Izquierda", "Derecha"),
                if (Mirage.windowLeft()) 0 else 1, IntCb { i ->
                    prefs.edit().putString("mg_win", if (i == 1) "right" else "left").apply(); rebuild(); showSettings(settingsCat)
                })
            return
        }
        if (!(Faro.ID == pid || Carbono.ID == pid || Cards.ID == pid || Cockpit.ID == pid)) return
        val pn = section(body, "Ajustes de " + Prem.name(pid))
        if (Carbono.ID == pid) {
            val ccols = Carbono.CAR_COLORS
            val cci = indexOfMax(ccols, Carbono.car(prefs.getString("carb_car", "silver")!!))
            choice(pn, "Color del carro", "El carro del tema Carbono, visto desde arriba. También se cambia con una presión larga sobre el carro.", Carbono.CAR_NAMES, cci, IntCb { i ->
                prefs.edit().putString("carb_car", ccols[i]).apply(); rebuild(); showSettings(settingsCat)
            })
        }
        if (Faro.ID == pid || Carbono.ID == pid || Cards.ID == pid || Cockpit.ID == pid) {
            if (Faro.ID == pid) {
                val cols = Faro.CAR_COLORS
                val ci = indexOfMax(cols, Faro.car(prefs.getString("faro_car", "silver")!!))
                choice(pn, "Color del carro", "El carro del tema Faro, visto desde arriba. También se cambia con una presión larga sobre el carro.", Faro.CAR_NAMES, ci, IntCb { i ->
                    prefs.edit().putString("faro_car", cols[i]).apply(); rebuild(); showSettings(settingsCat)
                })
            }
            segmented(pn, "Intensidad del mapa", "Qué tan visible es el mapa sobre el fondo. Auto lo pone más fuerte en las pantallas sencillas de los radios y suave en las de alta gama. Súbela si al sol no se ve bien.",
                arrayOf("Auto", "Baja", "Media", "Alta"), Math.max(-1, Math.min(2, prefs.getInt("faro_mapa", -1))) + 1, IntCb { i ->
                    if (i == 0) prefs.edit().remove("faro_mapa").apply() else prefs.edit().putInt("faro_mapa", i - 1).apply()
                    rebuild(); showSettings(settingsCat)
                })
        }
    }

    private fun catConnection(body: LinearLayout) {
        val c = section(body, "Celular")
        val chosen = prefs.getString("conn_app", null)
        row(c, "Cómo conectar el celular", "La app que se abre al conectar por USB", if (chosen != null) labelOf(chosen) else "Preguntar",
            Runnable { chooseConnection(null) })
        row(c, "App de Android Auto", "Botón naranja de la tarjeta central", appLabel("aa", "Automática"),
            Runnable { pickFor("aa", "Android Auto") })
        row(c, "App de CarPlay", "Requiere pantalla con CarPlay o un adaptador", appLabel("carplay", if (carPlayApp() != null) labelOf(carPlayApp()!!) else "Ninguna"),
            Runnable { pickFor("carplay", "CarPlay") })
        // 2.44: la pantalla del celular por Wi-Fi con StradaOS Link (gratis, sobre cualquier tema)
        val ph = section(body, "Pantalla del celular")
        toggle(ph, "Pantalla del celular", "Mira tu celular Android aquí con la app StradaOS Link, por Wi-Fi", phoneOn(), IntCb { i ->
            prefs.edit().putBoolean("link_on", i == 1).apply(); syncLink(); attachPhone(); showSettings(C_CONN)
        })
        if (phoneOn()) {
            row(ph, "Abrir el panel del celular", "También con la pestaña del borde o un botón «Celular» en la barra", null,
                Runnable { openPhonePanel() })
            toggle(ph, "Pestaña en el borde", "Del lado contrario al panel del vehículo", prefs.getBoolean("link_handle", true), IntCb { i ->
                prefs.edit().putBoolean("link_handle", i == 1).apply(); attachPhone(); showSettings(C_CONN)
            })
            toggle(ph, "Tarjetas junto al celular", "Clima, velocidad y accesos directos al lado del video", prefs.getBoolean("link_cards", true), IntCb { i ->
                prefs.edit().putBoolean("link_cards", i == 1).apply(); attachPhone(); showSettings(C_CONN)
            })
            if (clwBt || btMusicApp() != null)
                toggle(ph, "Pasar el sonido al Bluetooth", "Al conectar el celular abre un momento «Audio Bluetooth» para que el sonido salga por el carro", linkBtOn(), IntCb { i ->
                    prefs.edit().putBoolean("link_bt_audio", i == 1).apply(); showSettings(C_CONN)
                })
            val ips = Link.localIps()
            row(ph, "Dirección de esta pantalla", "Por si el celular no la encuentra solo: escríbela en StradaOS Link",
                if (ips.isEmpty()) I18n.t("Sin red") else TextUtils.join(", ", ips), null)
        }
        row(ph, "Descargar StradaOS Link", "La app gratis para el celular (Android 5 o más nuevo)", null,
            Runnable { linkDialog("StradaOS Link", I18n.t("Instala StradaOS Link en tu celular Android para ver su pantalla aquí."), PhonePanel.DOWNLOAD_URL) })
        val hl = section(body, "Ayuda")
        row(hl, "El celular dice «Ninguna aplic. funciona…»", "Cómo evitar que EasyConnection tome el USB", null,
            Runnable { usbHelp() })
    }

    /** Barra de apps: cómo se ve la barra, qué abre cada botón y el cajón. */
    private fun catDock(body: LinearLayout) {
        themeBanner(body)
        val tid = themeId()
        val lay = section(body, "Diseño de la barra")
        if (tid == null)
            segmented(lay, "Barra de botones", "Lateral: los botones van al costado y todo se ve más grande en pantallas bajas como 1280×480. Oculta: el botón Apps va arriba", arrayOf("Normal", "Compacta", "Lateral", "Oculta"),
                if (noDock) 3 else if (sideDock) 2 else if (compactDock) 1 else 0, IntCb { i ->
                    prefs.edit().putString("dock_mode", if (i == 3) "none" else if (i == 2) "side" else if (i == 1) "compact" else "normal").apply(); rebuild()
                })
        else
            // 2.42: los temas premium no tienen barra compacta ni lateral (cada uno tiene la suya): solo se ve o se oculta.
            // Al volver a mostrarla se conserva la compacta o la lateral que se usaba con el diseño clásico.
            segmented(lay, "Barra de botones", "Con un tema premium, la barra se ve o se oculta. El lado está aquí debajo si el tema lo permite",
                arrayOf("Visible", "Oculta"), if (noDock) 1 else 0, IntCb { i ->
                    if (i == 1) prefs.edit().putString("dock_mode", "none").apply()
                    else if (noDock) prefs.edit().putString("dock_mode", "normal").apply()
                    rebuild()
                })
        if (!noDock) {
            if (tid == null && sideDock) {
                val rs = prefs.getString("rail_side", "auto")
                segmented(lay, "Lado de la barra lateral", "Automático: del lado del reproductor", arrayOf("Automático", "Izquierda", "Derecha"),
                    if ("left" == rs) 1 else if ("right" == rs) 2 else 0, IntCb { i ->
                        prefs.edit().putString("rail_side", if (i == 1) "left" else if (i == 2) "right" else "auto").apply(); rebuild()
                    })
            }
            // 2.42 (#91): el lado de la barra de los temas que lo permiten, aquí donde uno lo busca (antes estaba en
            // Pantalla de inicio → Tema premium). Carbono: a la izquierda o a la derecha (en vertical va abajo).
            if (Carbono.ID == tid && !vertical) {
                segmented(lay, "Lado de la barra", "Del lado del conductor (volante a la derecha: Derecha)", arrayOf("Izquierda", "Derecha"),
                    if ("right" == prefs.getString("carb_dock", "left")) 1 else 0, IntCb { i ->
                        prefs.edit().putString("carb_dock", if (i == 1) "right" else "left").apply(); rebuild()
                    })
            } else if (Cards.ID == tid || Cockpit.ID == tid) {
                val cd = Cards.ID == tid
                val key = if (cd) "cards_dock" else "ck_dock"
                val cur = prefs.getString(key, if (cd) "bottom" else "left")
                val keys = arrayOf("left", "bottom", "right")
                val sel = if ("bottom" == cur) 1 else if ("right" == cur) 2 else 0
                segmented(lay, "Lado de la barra", if (cd) "A los costados, las tarjetas llegan hasta abajo." else "A un costado o abajo de todo.",
                    arrayOf("Izquierda", "Abajo", "Derecha"), sel, IntCb { i ->
                        prefs.edit().putString(key, keys[i]).apply(); rebuild()
                    })
            }
            toggle(lay, "Nombres de los botones", "Debajo de cada ícono de la barra", dockLabels, IntCb { i ->
                prefs.edit().putBoolean("dock_labels", i == 1).apply(); rebuild()
            })
            dimLast(lay, themeOff("dock_labels"))
            val counts = arrayOf("4", "5", "6", "7", "8", "9", "10")
            choice(lay, "Cantidad de botones", "«Apps» siempre queda al final", counts, dockCount - 4, IntCb { i ->
                prefs.edit().putInt("dock_count", i + 4).apply(); rebuild(); showSettings(settingsCat)
            })
            // Aurora, Cobalto, Faro y Carbono: la píldora no deja crecer los íconos más allá de «Grande»
            val xlCap = Aurora.ID == tid || Cobalto.ID == tid || Faro.ID == tid || Carbono.ID == tid
            choice(lay, "Tamaño de los íconos", if (xlCap) "Con " + Prem.name(tid) + ", Muy grande y Enorme se ven como Grande" else "«Muy grande» y «Enorme» también agrandan los nombres",
                arrayOf("Pequeño", "Normal", "Grande", "Muy grande", "Enorme"), Math.max(0, Math.min(4, prefs.getInt("dock_icon_size", 1))), IntCb { i ->
                prefs.edit().putInt("dock_icon_size", i).apply(); rebuild(); showSettings(settingsCat)
            })
        }
        secIcons(body)
        if (!noDock) {
            val c = section(body, "Botones (déjalos presionados en el inicio para cambiarlos)")
        for (i in 0 until dockCount) {
            val idx = i
            val t = dockTarget(i)
            val what = if (t.startsWith("app:")) "App: " + labelOf(t.substring(4)) else "Función: " + (if ("web" == t.substring(3)) "Navegador web" else dockFn(t.substring(3))[1])
            row(c, "Botón " + (i + 1) + " · " + dockName(i), what, null, Runnable {
                dockMenu(idx, Runnable { if (settingsView != null) showSettings(settingsCat) })
            })
        }
        row(c, "Revisar todos los botones", "Lista rápida de qué abre cada uno, como en el asistente", null, Runnable {
            reviewShortcuts(Runnable { if (settingsView != null) showSettings(settingsCat) })
        })
        }
        val fa = section(body, "Apps de cada función")
        val items = arrayOf(arrayOf("radio", "Radio"), arrayOf("bt", "Bluetooth"), arrayOf("cam", "Cámara"), arrayOf("web", "Navegador web"), arrayOf("files", "Archivos"))
        for (it in items) {
            row(fa, it[1], null, if ("web" == it[0]) appLabel(it[0], "Automático") else shortcutLabel(it[0]), Runnable { pickFor(it[0], it[1]) })
        }
        row(fa, "Música Bluetooth", "La app que hace sonar el Bluetooth (se usa para pasar el sonido)", shortcutLabel("btaudio"), Runnable { pickFor("btaudio", "Música Bluetooth") })
        val dw = section(body, "Cajón de apps")
        val nh = hiddenApps().size
        row(dw, "Apps ocultas", "No se ven en el cajón, pero siguen instaladas y se pueden poner en los botones", if (nh == 0) I18n.t("Ninguna") else nh.toString(),
            Runnable { manageHidden(Runnable { if (settingsView != null) showSettings(settingsCat) }) })
        val r = section(body, "Restablecer")
        row(r, "Restablecer accesos", "La barra vuelve a lo de siempre y se buscan las apps de fábrica", null, Runnable {
            val e = prefs.edit()
            for (k in arrayOf("radio", "bt", "cam", "files", "settings", "aa", "web", "carplay", "music_app", "nav_app")) e.remove(k)
            for (i in 0 until 10) e.remove("dock_$i").remove("dock_" + i + "_name")
            e.apply()
            toast("Accesos restablecidos")
            refreshStates()
            rebuild()
            showSettings(settingsCat)
        })
    }

    private fun catMapWeather(body: LinearLayout) {
        secMapButtons(body)   // 2.42: antes en Pantalla de inicio
        val w = section(body, "Clima")
        toggle(w, "Mostrar el clima", "Arriba, junto al saludo (necesita internet)", prefs.getBoolean("weather_on", true), IntCb { i ->
            prefs.edit().putBoolean("weather_on", i == 1).apply(); refreshWeatherNow(); showSettings(settingsCat)
        })
        segmented(w, "Unidad", null, arrayOf("°C", "°F"), if ("F" == prefs.getString("temp_unit", "C")) 1 else 0, IntCb { i ->
            prefs.edit().putString("temp_unit", if (i == 1) "F" else "C").apply(); refreshWeatherNow(); showSettings(settingsCat)
        })
        val manual = prefs.getString("city_manual", "")!!
        val wn = weatherNow
        row(w, "Ciudad", "Vacío = automática por GPS", if (manual.length > 0) manual else (if (wn != null && wn.city != null) (wn.city ?: "null") + " (GPS)" else "Automática"),
            edit("city_manual", "Ciudad (vacío = automática por GPS)", ""))
        val mo = section(body, "Mapa")
        val ml = mo
        val nv = mo
        val vid = "both" == prefs.getString("center_card", "map")
        segmented(mo, "En la tarjeta del centro", "Mapa y video: desliza la tarjeta para pasar del mapa a los videos de la memoria y las USB", arrayOf("Mapa", "Mapa y video"), if (vid) 1 else 0,
            IntCb { i ->
                prefs.edit().putString("center_card", if (i == 1) "both" else "map").apply()
                // versión Play en Android 11+: sin carpeta elegida, se abre el selector de carpetas de Android
                if (i == 1 && Canal.PLAY && Store.saf() && !Store.hasTrees()) pickVideoTree(false)
                else if (i == 1 && SDK >= 23 && checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
                    requestPermissions(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE), REQ_VIDEO)
                rebuild(); showSettings(settingsCat)
            })
        dimLast(mo, themeOff("center_card"))
        if (vid) {
            val vd = prefs.getString("video_dir", "")!!
            row(mo, "Carpeta de videos", if (Canal.PLAY && Store.saf()) "Toca para elegir la carpeta de tus videos (en la memoria o en una USB)" else "Toca para elegir. Si no eliges una, busca en toda la memoria y en las USB",
                if (vd.length == 0) I18n.t("Todas") else if (Canal.PLAY && DocFile.isDoc(vd)) Store.pretty(vd) else File(vd).name,
                Runnable { pickVideoDir() })
            segmented(mo, "Video en movimiento", "Sobre 5 km/h. La ley prohíbe ver video mientras se conduce",
                arrayOf("Preguntar", "Tapar siempre"), if ("cover" == prefs.getString("video_moving", "ask")) 1 else 0, IntCb { i ->
                    prefs.edit().putString("video_moving", if (i == 1) "cover" else "ask").apply(); showSettings(settingsCat) })
            row(mo, "Diagnóstico del video", "Formato de cada video y lo que decodifica la pantalla", null, Runnable { showVideoDiag() })
        }
        segmented(mo, "El mapa apunta", "Según tu dirección: gira con el carro mientras te mueves", arrayOf("Norte arriba", "Según tu dirección"),
            if (prefs.getBoolean("map_heading", false)) 1 else 0, IntCb { i ->
                prefs.edit().putBoolean("map_heading", i == 1).apply(); LiveMapView.headingUp = i == 1
                liveMap?.invalidate(); showSettings(settingsCat)
            })
        // 2.43 (#62): vista inclinada; (#85): nombre de la calle debajo de la flecha
        segmented(mo, "Vista del mapa", "3D: el mapa se inclina y ves más camino por delante (mejor con «Según tu dirección»). Si la pantalla va lenta, vuelve a 2D",
            arrayOf("2D", "3D"), if (prefs.getBoolean("map_tilt", false)) 1 else 0, IntCb { i ->
                prefs.edit().putBoolean("map_tilt", i == 1).apply(); LiveMapView.tilt3d = i == 1
                liveMap?.invalidate(); showSettings(settingsCat)
            })
        toggle(mo, "Nombre de la calle", "Debajo del carro, como en Waze. Con el mapa sin conexión sale del archivo .map; si no, se pregunta por internet",
            prefs.getBoolean("map_road_name", true), IntCb { i ->
                prefs.edit().putBoolean("map_road_name", i == 1).apply(); LiveMapView.roadLabel = i == 1
                if (i == 0) RoadName.clear()
                liveMap?.invalidate(); showSettings(settingsCat)
            })
        // #68: «Abajo» deja ver más camino por delante al navegar con el mapa según la dirección (Centro = como siempre)
        segmented(mo, "Posición del carro", "Abajo: al navegar ves más camino por delante (con el mapa según tu dirección)",
            arrayOf("Centro", "Abajo"), if (prefs.getInt("map_car_pos", 0) == 1) 1 else 0, IntCb { i ->
                prefs.edit().putInt("map_car_pos", i).apply(); LiveMapView.carLow = i == 1
                liveMap?.invalidate(); showSettings(settingsCat)
            })
        toggle(ml, "Mapa en vivo", "Apágalo si la pantalla va lenta: queda un mapa de adorno y el velocímetro sigue funcionando", prefs.getBoolean("map_live", true), IntCb { i ->
            prefs.edit().putBoolean("map_live", i == 1).apply(); rebuild(); showSettings(settingsCat)
        })
        row(nv, "App de navegación preferida", "Se abre con el botón del mapa (Waze, Maps, OsmAnd… o integrada en el mapa)", autoLabel("nav_app", NAV_PKGS, "Toca para elegir"),
            Runnable { pickFor("nav_app", "Navegación") })
        val navIn = "internal" == prefs.getString("nav_app", null)
        if (navIn) {
            toggle(nv, "Voz de navegación", "Indicaciones paso a paso habladas durante el recorrido", prefs.getBoolean("nav_voice", true), IntCb { i ->
                prefs.edit().putBoolean("nav_voice", i == 1).apply(); showSettings(settingsCat)
            })
            toggle(nv, "Tráfico en vivo", "Muestra congestión en el mapa y evita trancones (usa clave gratis de TomTom)", prefs.getBoolean("map_traffic", false), IntCb { i ->
                prefs.edit().putBoolean("map_traffic", i == 1).apply()
                LiveMapView.clearTrafficCache()
                liveMap?.invalidate()
                showSettings(settingsCat)
            })
            val ttKey = prefs.getString("tomtom_key", "")!!.trim()
            row(nv, "Clave gratis de TomTom", "Para capas de tráfico y rutas con tráfico (regístrate gratis en developer.tomtom.com)",
                if (ttKey.length > 0) "Configurada" else "Ninguna",
                edit("tomtom_key", "Clave API gratis de TomTom", ""))
        }
        var m: LinearLayout = mo
        // #86 (RGalindo2004): modo del mapa aparte del de la interfaz (p. ej. menús siempre oscuros y el mapa claro de día)
        val mapModes = arrayOf("same", "dark", "light", "auto", "system")
        val mapMode = prefs.getString("map_theme", "same")
        choice(m, "Modo del mapa", "Aparte del tema de la interfaz. Auto: por horario. Sistema: sigue el modo oscuro de la pantalla",
            arrayOf("Igual que la interfaz", "Oscuro", "Claro", "Auto", "Sistema"),
            indexOfMax(mapModes, mapMode), IntCb { i ->
                prefs.edit().putString("map_theme", mapModes[i]).apply()
                applyThemeNow(); applyAccent(); rebuild(); showSettings(settingsCat)
            })
        if ("auto" == mapMode && "auto" != prefs.getString("theme", "dark")
                && !prefs.getBoolean("auto_bright", false) && !prefs.getBoolean("auto_sun", false)) {
            // el horario es el mismo de Apariencia → Tema; aquí se puede cambiar sin pasar la interfaz a Auto
            row(m, "Mapa oscuro desde", null, fmtMinutes(prefs.getInt("dark_start", 18 * 60)), Runnable {
                askDarkTime("dark_start", 18 * 60, "Mapa oscuro desde")
            })
            row(m, "Mapa claro desde", null, fmtMinutes(prefs.getInt("dark_end", 6 * 60)), Runnable {
                askDarkTime("dark_end", 6 * 60, "Mapa claro desde")
            })
        }
        segmented(m, "Brillo del mapa", "Solo en modo oscuro", arrayOf("Bajo", "Medio", "Alto"), prefs.getInt("map_bright", 1), IntCb { i ->
            prefs.edit().putInt("map_bright", i).apply(); rebuild()
        })
        if (navIn) {
            val nvp = section(body, "Navegación")
            toggle(nvp, "Evitar peajes", "Intenta evitar vías de peaje al calcular la ruta", prefs.getBoolean("nav_avoid_tolls", false), IntCb { i ->
                prefs.edit().putBoolean("nav_avoid_tolls", i == 1).apply(); showSettings(settingsCat)
            })
            toggle(nvp, "Evitar autopistas", "Intenta evitar autopistas o vías rápidas", prefs.getBoolean("nav_avoid_motorways", false), IntCb { i ->
                prefs.edit().putBoolean("nav_avoid_motorways", i == 1).apply(); showSettings(settingsCat)
            })
            toggle(nvp, "Rutas alternativas", "Muestra 2 o 3 opciones de ruta antes de iniciar", prefs.getBoolean("nav_alternatives", true), IntCb { i ->
                prefs.edit().putBoolean("nav_alternatives", i == 1).apply(); showSettings(settingsCat)
            })
            toggle(nvp, "Mostrar hora de llegada", "Muestra la hora estimada en lugar del tiempo restante", prefs.getBoolean("nav_eta_clock", false), IntCb { i ->
                prefs.edit().putBoolean("nav_eta_clock", i == 1).apply(); updateNavHud(); showSettings(settingsCat)
            })
        }
        val off = section(body, "Mapa sin conexión")
        LiveMapView.loadFile(this)
        val mf = prefs.getString("map_file", "")!!
        row(off, "Archivo del mapa", "Un archivo .map (p. ej. colombia.map) en la memoria de la pantalla o en una USB: el mapa se ve sin internet",
            if (mf.length == 0) "Ninguno" else if (LiveMapView.fileMap != null) LiveMapView.fileMap!!.name else "Error",
            Runnable { pickMapFile() })
        if (mf.length > 0) {
            row(off, if (LiveMapView.fileMap != null) LiveMapView.fileMap!!.describe() else I18n.t("No se pudo abrir: " + LiveMapView.fileErr),
                "Toca para dejar de usarlo o borrarlo", null, Runnable { mapFileOptions() })
        }
        row(off, "Descargar un mapa", "Elige tu país: se descarga gratis de OpenStreetMap (mapsforge) y se usa sin internet", null,
            Runnable {
                if (MapDownload.running || MapDownload.paused(this@Main)) downloadOptions() else chooseMapToDownload("")
            })
        val status = tv("", 13f, RED, true)
        dlStatusTv = status
        status.setPadding((18 * s).toInt(), (4 * s).toInt(), (18 * s).toInt(), (12 * s).toInt())
        off.addView(status)
        refreshDownloadStatus()
        row(off, "¿Dónde consigo el mapa?", "Mapas gratis de OpenStreetMap por país", null, Runnable { mapHowTo() })
        m = section(body, "Avanzado")
        row(m, "Diagnóstico del mapa", "Fuentes probadas y errores", null, Runnable {
            TB(this@Main, dlg()).setTitle("Diagnóstico del mapa")
                .setMessage(mapDiag()).setPositiveButton("OK", null).show()
        })
        row(m, "Fuente del mapa (avanzado)", "URL propia con {z}/{x}/{y}", if (prefs.getString("map_url", "")!!.length > 0) "Personalizada" else "Automática",
            edit("map_url", "URL de teselas {z}/{x}/{y} (vacío = automático)", ""))
        if (navIn) {
            row(m, "Capa de tráfico propia (avanzado)", "URL transparente de tráfico con {z}/{x}/{y}", if (prefs.getString("traffic_url", "")!!.trim().length > 0) "Personalizada" else "Automática",
                edit("traffic_url", "URL capa de tráfico {z}/{x}/{y} (vacío = automático)", ""))
            row(m, "Servidor de rutas OSRM (avanzado)", "URL propia compatible con OSRM (vacío = automático)",
                if (prefs.getString("nav_route_url", "")!!.trim().length > 0) "Personalizada" else "Automática",
                edit("nav_route_url", "URL servidor OSRM (vacío = automático)", ""))
            toggle(m, "Compatibilidad TLS en rutas", "Para radios antiguas donde falle el HTTPS de rutas o búsqueda",
                prefs.getBoolean("nav_tls_compat", false), IntCb { i ->
                    prefs.edit().putBoolean("nav_tls_compat", i == 1).apply(); showSettings(settingsCat)
                })
        }
    }

    private var dlStatusTv: TextView? = null
    private val dlTicker: Runnable = Runnable { refreshDownloadStatus() }

    /** Muestra el avance de la descarga debajo de «Descargar un mapa» (se actualiza cada segundo). */
    private fun refreshDownloadStatus() {
        h.removeCallbacks(dlTicker)
        val statusTv = dlStatusTv
        if (statusTv == null || settingsView == null || statusTv.parent == null) return
        val st = MapDownload.status(this)
        statusTv.text = st ?: ""
        statusTv.visibility = if (st == null) View.GONE else View.VISIBLE
        if (MapDownload.running) h.postDelayed(dlTicker, 1000L)
    }

    /** Lista de continentes / países del servidor de mapas. */
    private var askedWrite = false

    private fun chooseMapToDownload(folder: String) {
        // Android 6–9: permiso para guardar en Download/StradaOS (se pide una sola vez). Android 10+ no lo tiene para
        // StradaOS: el mapa va a la carpeta propia de la app, sin pedir nada.
        if (folder.length == 0 && SDK >= 23 && SDK <= 28 && !askedWrite
                && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            askedWrite = true
            requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE), REQ_STORAGE_W)
            return
        }
        toast("Cargando la lista de mapas…")
        Thread(Runnable {
            Net.init(this)
            var list: MutableList<MapDownload.Entry>? = null
            var err: String? = null
            try { list = MapDownload.list(folder) } catch (e: Throwable) { err = if (e is java.net.UnknownHostException) I18n.t("sin internet") else e.message.toString() }
            val fl = list
            val fe = err
            h.post(Runnable {
                if (isFinishing) return@Runnable
                if (fl == null) {
                    TB(this@Main, dlg()).setTitle("No se pudo cargar la lista de mapas")
                        .setMessage(fe.toString() + "\n\n" + I18n.t("Revisa la conexión a internet e inténtalo de nuevo."))
                        .setPositiveButton("OK", null).show()
                    return@Runnable
                }
                showMapList(folder, fl)
            })
        }).start()
    }

    private fun showMapList(folder: String, list: MutableList<MapDownload.Entry>) {
        val items = Array<CharSequence>(list.size) { "" }
        val df = I18n.latin(java.text.DateFormat.getDateInstance(java.text.DateFormat.SHORT, I18n.loc))
        for (i in items.indices) {
            val e = list[i]
            if (e.dir) items[i] = e.name + (if (folder.length > 0) "  ·  " + I18n.t("por regiones") else "") + "  ›"
            else {
                var date = e.date
                try { date = df.format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(e.date)) } catch (ignored: Throwable) { }
                items[i] = e.name + "  ·  " + MapDownload.mb(e.size) + "  ·  " + date
            }
        }
        val b = TB(this, dlg()).setTitle(if (folder.length == 0) "Elige el continente" else "Elige el mapa")
            .setItems(items, object : DialogInterface.OnClickListener {
                override fun onClick(d: DialogInterface, w: Int) {
                    val e = list[w]
                    if (e.dir) chooseMapToDownload(e.path!!) else confirmDownload(e)
                }
            })
        b.setNegativeButton("Cancelar", null)
        b.show()
    }

    private fun confirmDownload(e: MapDownload.Entry) {
        val dir = MapDownload.folder(this)
        val free = MapDownload.free(if (dir.parentFile != null && !dir.exists()) dir.parentFile!! else dir)
        val where = dir.absolutePath.replace(android.os.Environment.getExternalStorageDirectory().absolutePath, I18n.t("memoria"))
        val msg = I18n.t("Tamaño") + ": " + MapDownload.mb(e.size) + "\n" + I18n.t("Se guarda en") + ": " + where +
            (if (free >= 0) "\n" + I18n.t("Espacio libre") + ": " + MapDownload.mb(free) else "") +
            "\n\n" + I18n.t("Usa datos: mejor con WiFi o un plan amplio. Puedes seguir usando la pantalla; si se corta la señal o la apagas, la descarga continúa después.")
        val noRoom = free >= 0 && free < e.size + 20L * 1024 * 1024
        val b = TB(this, dlg()).setTitle(I18n.t("Descargar") + " " + e.name).setMessage(if (noRoom) msg + "\n\n⚠ " + I18n.t("No hay espacio suficiente en la memoria.") else msg)
            .setNegativeButton("Cancelar", null)
        if (!noRoom) b.setPositiveButton("Descargar", object : DialogInterface.OnClickListener {
            override fun onClick(d: DialogInterface, w: Int) {
                prefs.edit().putBoolean("map_dl_user_paused", false).apply()
                MapDownload.start(this@Main, e.path!!, e.name!!)
                toast("Descargando el mapa… puedes seguir usando la pantalla")
                refreshDownloadStatus()
            }
        })
        b.show()
    }

    /** Descarga en curso o en pausa: pausar, continuar o cancelar. */
    private fun downloadOptions() {
        val run = MapDownload.running
        val b = TB(this, dlg()).setTitle(if (run) "Descarga en curso" else "Descarga en pausa").setMessage(MapDownload.status(this))
        if (run) b.setPositiveButton("Pausar", object : DialogInterface.OnClickListener {
            override fun onClick(d: DialogInterface, w: Int) {
                prefs.edit().putBoolean("map_dl_user_paused", true).apply()
                MapDownload.stop(false)
            }
        })
        else b.setPositiveButton("Continuar", object : DialogInterface.OnClickListener {
            override fun onClick(d: DialogInterface, w: Int) {
                prefs.edit().putBoolean("map_dl_user_paused", false).apply()
                MapDownload.resume(this@Main)
                refreshDownloadStatus()
            }
        })
        b.setNeutralButton("Cancelar descarga", object : DialogInterface.OnClickListener {
            override fun onClick(d: DialogInterface, w: Int) {
                if (MapDownload.running) MapDownload.stop(true)
                else {
                    val dest = prefs.getString("map_dl_dest", "")!!
                    if (dest.length > 0) File(dest + ".part").delete()
                    prefs.edit().remove("map_dl_path").remove("map_dl_name").remove("map_dl_dest").remove("map_dl_etag").remove("map_dl_total").apply()
                    MapDownload.error = null
                }
                toast("Descarga cancelada")
                if (settingsView != null) { rebuild(); showSettings(settingsCat) }
            }
        })
        b.setNegativeButton("Cerrar", null)
        b.show()
    }

    /** Mapa en uso: dejar de usarlo o, si lo descargó StradaOS, borrarlo. */
    private fun mapFileOptions() {
        val mf = prefs.getString("map_file", "")
        val doc = Canal.PLAY && Store.isContent(mf)
        val f = File(mf)
        val dir = MapDownload.folder(this)
        val ours = !doc && f.parentFile != null && f.parentFile == dir
        val title = if (LiveMapView.fileMap != null) LiveMapView.fileMap!!.name else if (doc) Store.name(Uri.parse(mf)) else f.name
        val b = TB(this, dlg()).setTitle(title)
            .setMessage(if (ours) "Este mapa lo descargó StradaOS. Puedes dejar de usarlo o borrarlo para liberar espacio." else "Puedes dejar de usar este mapa (el archivo no se borra).")
            .setPositiveButton("Dejar de usarlo", object : DialogInterface.OnClickListener {
                override fun onClick(d: DialogInterface, w: Int) {
                    prefs.edit().remove("map_file").apply()
                    LiveMapView.loadFile(this@Main)
                    if (doc) Store.release(Uri.parse(mf))
                    toast("Mapa sin conexión quitado")
                    rebuild(); showSettings(settingsCat)
                }
            })
            .setNegativeButton("Cancelar", null)
        if (ours) b.setNeutralButton("Borrar el archivo", object : DialogInterface.OnClickListener {
            override fun onClick(d: DialogInterface, w: Int) {
                prefs.edit().remove("map_file").apply()
                LiveMapView.loadFile(this@Main)
                f.delete()
                toast("Mapa borrado")
                rebuild(); showSettings(settingsCat)
            }
        })
        b.show()
    }

    /** Fin de una descarga (correcta o con error). */
    private fun onMapDownloadFinished() {
        if (MapDownload.error != null) {
            toast(I18n.t("Descarga en pausa") + ": " + MapDownload.error)
        } else if (MapDownload.finishedOk && LiveMapView.fileMap != null) {
            MapDownload.finishedOk = false
            toast("Mapa descargado y listo: " + LiveMapView.fileMap!!.file!!.name)
            rebuild()
            if (settingsView != null) showSettings(settingsCat)
            return
        }
        refreshDownloadStatus()
    }

    /** Ayuda: de dónde bajar un mapa .map y dónde ponerlo. */
    private fun mapHowTo() {
        TB(this, dlg()).setTitle("Mapa sin conexión")
            .setMessage("1. En un computador o celular, descarga el mapa de tu país (formato mapsforge, gratis):\ndownload.mapsforge.org/maps/v5\n\nColombia:\ndownload.mapsforge.org/maps/v5/south-america/colombia.map\n\n2. Cópialo a una memoria USB o a la carpeta Download de la pantalla.\n\n3. En Ajustes → Mapa y clima → Mapa sin conexión, toca «Archivo del mapa» y elígelo.\n\nEl mapa se usa en el inicio incluso con internet. Para actualizarlo, descarga uno nuevo y reemplaza el archivo.")
            .setPositiveButton("OK", null).show()
    }

    private fun pickVideo(v: VideoCard) { pickVideo(v, null) }

    /**
     * 2.35: «Elegir video» como un gestor de archivos (botón ☰ o el título del video): almacenamientos, carpetas con
     * «‹»/Atrás y videos con miniatura y duración. Al elegir uno, la lista de reproducción pasa a ser esa carpeta (se
     * recuerda: «video_dir» + «video_flat»). start: null = carpeta del video de ahora, "" = almacenamientos, o una ruta.
     */
    private fun pickVideo(v: VideoCard, start: String?) {
        val dd = arrayOfNulls<AlertDialog>(1)
        val vp = VideoPicker(this, v.currentPath(), start, object : VideoPicker.Cb {
            override fun chosen(folder: File?, videos: MutableList<File>, index: Int) {
                if (!videos.isEmpty() && index >= 0) {
                    prefs.edit().putString("video_dir", folder!!.absolutePath).putBoolean("video_flat", true).apply()
                    v.playList(videos, index)
                }
                // después de elegir: así, al cerrarse, el video de antes no vuelve a abrirse (Android 4)
                try { dd[0]?.dismiss() } catch (ignored: Throwable) { }
            }

            override fun addFolder() {
                try { dd[0]?.dismiss() } catch (ignored: Throwable) { }
                if (Canal.PLAY) pickVideoTree(true)
            }
        })
        // 2.35 r6: Android 4 (un solo decodificador): el video suelta el decodificador mientras se elige, para las miniaturas
        if (SDK < 21) v.holdForPicker(true)
        val d0 = TB(this, dlg()).wide().setTitle("Elegir video").setView(vp).setNegativeButton("Cancelar", null).show()
        dd[0] = d0
        d0.setOnDismissListener(object : DialogInterface.OnDismissListener {
            override fun onDismiss(d: DialogInterface) {
                vp.stop(); if (videoPicker === vp) videoPicker = null
                v.holdForPicker(false)     // se cerró sin elegir: el video sigue desde donde iba
            }
        })
        // Atrás sube una carpeta; en los almacenamientos, cierra
        d0.setOnKeyListener(object : DialogInterface.OnKeyListener {
            override fun onKey(d: DialogInterface, code: Int, e: KeyEvent): Boolean {
                if (code != KeyEvent.KEYCODE_BACK) return false
                if (e.action == KeyEvent.ACTION_UP && !vp.up()) d.dismiss()
                return true
            }
        })
        videoPicker = vp
    }

    /**
     * 2.35 r5: diagnóstico del video: la pantalla, sus decodificadores de video (qué perfiles y niveles de H.264 declara)
     * y lo último que pasó con cada video (formato, errores, reintentos, primer cuadro). También queda en
     * StradaDiag/video.txt.
     */
    private fun showVideoDiag() {
        val log = VideoLog.text()
        val msg = VideoLog.device() +
                "\n\n" + I18n.t("Decodificadores de video") + ":\n" + VideoLog.decoders() +
                "\n" + I18n.t("Últimos videos") + ":\n" + (if (log.length > 0) log else I18n.t("Todavía no se ha abierto ningún video") + "\n") +
                "\n" + I18n.t("Se guarda en StradaDiag/video.txt")
        TB(this, dlg()).diag().setTitle("Diagnóstico del video").setMessage(msg).setPositiveButton("OK", null).show()
    }

    /** El selector de videos abierto (para los ganchos de prueba). */
    private var videoPicker: VideoPicker? = null

    /**
     * En movimiento, «Sí, seguir viendo»: aviso de cuidado al manejar. Solo si lo confirma se ve el video (hasta que el
     * carro se detenga); la decisión queda en manos del conductor, avisado.
     */
    private fun confirmVideoMoving(v: VideoCard) {
        TB(this, dlg()).setTitle("Cuidado al manejar")
            .setMessage("Mantén la vista en el camino. Ver video mientras manejas es peligroso y en muchos países está prohibido. Si sigues, lo haces bajo tu responsabilidad.")
            .setPositiveButton("Seguir viendo", object : DialogInterface.OnClickListener {
                override fun onClick(d: DialogInterface, w: Int) { v.acceptMoving() }
            })
            .setNegativeButton("Cancelar", null).show()
    }

    /** Elegir la carpeta de videos entre las que tienen videos (memoria y USB), o «Todas». */
    private fun pickVideoDir() {
        // versión Play en Android 11+: sin carpetas elegidas todavía, directo al selector de carpetas de Android
        if (Canal.PLAY && Store.saf() && !Store.hasTrees()) { pickVideoTree(false); return }
        toast("Buscando videos…")
        Thread(Runnable {
            val found = VideoCard.find("")
            // versión Play en Android 11+: las carpetas elegidas (para «Quitar una carpeta…»; se pregunta al proveedor aquí, fuera de la pantalla)
            val trees: MutableList<DocFile> = if (Canal.PLAY && Store.saf()) Store.trees() else java.util.ArrayList<DocFile>()
            h.post(Runnable {
                if (isFinishing) return@Runnable
                val dirs = java.util.LinkedHashMap<String, Int>()
                for (f in found) { val d = f.parent!!; dirs[d] = if (dirs.containsKey(d)) dirs[d]!! + 1 else 1 }
                val keys = java.util.ArrayList<String>(dirs.keys)
                val saf = Canal.PLAY && Store.saf()
                val canRemove = saf && !trees.isEmpty()
                val items = Array<CharSequence>(keys.size + (if (saf) 2 else 1) + (if (canRemove) 1 else 0)) { "" }
                items[0] = I18n.t("Todas") + "  ·  " + found.size + " " + I18n.t("videos")
                for (i in keys.indices) items[i + 1] = if (saf) Store.pretty(keys[i]) + "  ·  " + dirs[keys[i]] + " " + I18n.t("videos")
                    else File(keys[i]).name + "  ·  " + dirs[keys[i]] + " " + I18n.t("videos") + "\n" + keys[i]
                if (saf) items[keys.size + 1] = I18n.t("Agregar carpeta…")
                if (canRemove) items[keys.size + 2] = I18n.t("Quitar una carpeta…")
                TB(this@Main, dlg()).setTitle("Carpeta de videos")
                    .setItems(items, object : DialogInterface.OnClickListener {
                        override fun onClick(d: DialogInterface, w: Int) {
                            if (saf && w == keys.size + 1) { pickVideoTree(false); return }
                            if (canRemove && w == keys.size + 2) { removeVideoTree(trees); return }
                            prefs.edit().putString("video_dir", if (w == 0) "" else keys[w - 1]).putBoolean("video_flat", false).putString("video_last", "").apply()
                            rebuild()
                            if (settingsView != null) showSettings(settingsCat)
                        }
                    })
                    .setNegativeButton("Cancelar", null).show()
            })
        }, "StradaVideosCarpetas").start()
    }

    /** Busca archivos .map en la memoria y en las USB, y deja elegir uno. */
    private fun pickMapFile() {
        if (!(Canal.PLAY && Store.saf()) && SDK >= 23 && checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE), REQ_STORAGE)
            return
        }
        toast("Buscando mapas…")
        Thread(Runnable {
            val found = findMapFiles()
            h.post(Runnable { showMapFiles(found) })
        }).start()
    }

    private fun showMapFiles(found: MutableList<File>) {
        if (isFinishing) return
        // versión Play en Android 11+: solo se ven los mapas que descargó StradaOS; los demás, con el selector de Android
        val saf = Canal.PLAY && Store.saf()
        if (saf && found.isEmpty()) { pickMapDocument(); return }
        if (found.isEmpty()) {
            TB(this, dlg()).setTitle("No se encontró ningún mapa")
                .setMessage("No hay archivos .map en la memoria de la pantalla ni en las USB conectadas. Toca «Cómo conseguirlo» para ver de dónde bajarlo.")
                .setPositiveButton("Cómo conseguirlo", object : DialogInterface.OnClickListener {
                    override fun onClick(d: DialogInterface, w: Int) { mapHowTo() }
                })
                .setNegativeButton("Cerrar", null).show()
            return
        }
        val items = Array<CharSequence>(found.size + (if (saf) 1 else 0)) { "" }
        for (i in found.indices) {
            val f = found[i]
            items[i] = f.name + "  ·  " + (f.length() / (1024 * 1024)) + " MB\n" + f.parent
        }
        if (saf) items[items.size - 1] = I18n.t("Buscar el archivo…")
        TB(this, dlg()).setTitle("Elige el mapa")
            .setItems(items, object : DialogInterface.OnClickListener {
                override fun onClick(d: DialogInterface, w: Int) {
                    if (w >= found.size) { pickMapDocument(); return }
                    val f = found[w]
                    useMapFile(f.absolutePath, f.name)
                }
            })
            .setNegativeButton("Cancelar", null).show()
    }

    /** Pone ese .map (ruta o, en la versión Play, content://…) como mapa sin conexión; false si no sirve. */
    private fun useMapFile(id: String, name: String): Boolean {
        val was = prefs.getString("map_file", "")!!
        prefs.edit().putString("map_file", id).apply()
        LiveMapView.loadFile(this)
        if (LiveMapView.fileMap == null) {
            if (was.length > 0) prefs.edit().putString("map_file", was).apply() else prefs.edit().remove("map_file").apply()
            val err = LiveMapView.fileErr
            LiveMapView.loadFile(this)
            TB(this, dlg()).setTitle("No se pudo usar este archivo")
                .setMessage(err + "\n\n" + I18n.t("Debe ser un mapa de mapsforge (.map) copiado completo."))
                .setPositiveButton("OK", null).show()
            return false
        }
        // versión Play: el permiso del mapa de antes (si era uno elegido con el selector) ya no hace falta
        if (Canal.PLAY && Store.isContent(was) && was != id) Store.release(Uri.parse(was))
        toast("Mapa sin conexión listo: " + name)
        rebuild()
        if (settingsView != null) showSettings(settingsCat)
        return true
    }

    /** «Agregar carpeta…» se pidió desde «Elegir video»: al volver, se abre otra vez en esa carpeta. */
    private var videoTreeFromPicker = false

    /** Versión Play en Android 11+: el .map se elige con el selector de Android (memoria, USB, …). */
    private fun pickMapDocument() {
        try { startActivityForResult(Store.openDocument("*/*"), REQ_MAP_DOC) }
        catch (e: Throwable) { toast("No se pudo abrir el selector de archivos") }
    }

    private fun mapDocumentPicked(u: Uri) {
        val kept = Store.keep(u)
        val name = Store.name(u)
        if (!name.lowercase(ES).endsWith(".map")) {
            if (kept) Store.release(u)
            TB(this, dlg()).setTitle("No se pudo usar este archivo")
                .setMessage(I18n.t("Debe ser un mapa de mapsforge (.map) copiado completo.")).setPositiveButton("OK", null).show()
            return
        }
        if (!useMapFile(u.toString(), name) && kept) Store.release(u)
    }

    /** Versión Play en Android 11+: «Agregar carpeta…» de videos con el selector de carpetas de Android. */
    private fun pickVideoTree(fromPicker: Boolean) {
        videoTreeFromPicker = fromPicker
        try { startActivityForResult(Store.openTree(), REQ_VIDEO_TREE) }
        catch (e: Throwable) { toast("No se pudo abrir el selector de archivos") }
    }

    /**
     * Versión Play en Android 11+: quitar una carpeta elegida con el selector. Se suelta el permiso (Android deja de
     * dársela a StradaOS); los videos no se borran. Si la carpeta de videos de ahora era esa, vuelve a «Todas».
     */
    private fun removeVideoTree(trees: List<DocFile>) {
        val names = Array<CharSequence>(trees.size) { i -> trees[i].name }
        TB(this, dlg()).setTitle("Quitar una carpeta…")
            .setItems(names, object : DialogInterface.OnClickListener {
                override fun onClick(d: DialogInterface, w: Int) {
                    val t = trees[w]
                    TB(this@Main, dlg()).setTitle(t.name)
                        .setMessage("StradaOS dejará de ver los videos de esta carpeta. Los videos no se borran.")
                        .setPositiveButton("Quitar", object : DialogInterface.OnClickListener {
                            override fun onClick(d2: DialogInterface, w2: Int) {
                                val key = DocFile.key(t.tree)
                                Store.release(t.tree)
                                val dir = prefs.getString("video_dir", "")
                                val last = prefs.getString("video_last", "")
                                val e = prefs.edit()
                                if (key == DocFile.keyOf(dir)) e.putString("video_dir", "").putBoolean("video_flat", false)
                                if (key == DocFile.keyOf(last)) e.putString("video_last", "")
                                e.apply()
                                VideoPicker.forget()
                                rebuild()
                                if (settingsView != null) showSettings(settingsCat)
                            }
                        })
                        .setNegativeButton("Cancelar", null).show()
                }
            })
            .setNegativeButton("Cancelar", null).show()
    }

    private fun videoTreePicked(u: Uri) {
        if (!Store.keep(u)) { toast("No se pudo abrir la carpeta"); return }
        val r = DocFile.root(u)
        if (r == null) { toast("No se pudo abrir la carpeta"); return }
        // la carpeta nueva queda como lista de reproducción (con sus subcarpetas)
        prefs.edit().putString("video_dir", r.path).putBoolean("video_flat", false).putString("video_last", "").apply()
        VideoPicker.forget()
        rebuild()
        if (settingsView != null) showSettings(settingsCat)
        val v = videoCard
        if (videoTreeFromPicker && v != null) {
            val start = r.path
            h.postDelayed(Runnable { if (videoCard === v) pickVideo(v, start) }, 600L)
        }
        videoTreeFromPicker = false
    }

    /** Archivos .map de más de 1 MB en la memoria interna, tarjetas y USB (hasta 4 carpetas de profundidad). */
    private fun findMapFiles(): MutableList<File> {
        val roots = java.util.LinkedHashSet<String>()
        if (Canal.PLAY && Store.saf()) {
            // versión Play en Android 11+: solo se pueden leer los mapas de StradaOS (los demás, con el selector)
            roots.add(MapDownload.folder(this).absolutePath)
            roots.add(File(Store.root(), "StradaOS").absolutePath)
        } else {
            roots.add(android.os.Environment.getExternalStorageDirectory().absolutePath)
            val sec = System.getenv("SECONDARY_STORAGE")
            if (sec != null) for (r in sec.split(":")) if (r.length > 0) roots.add(r)
            roots.add("/storage")
            roots.add("/mnt")
        }
        val out = java.util.ArrayList<File>()
        val seen = java.util.HashSet<String>()
        val budget = intArrayOf(4000)
        for (r in roots) scanMaps(File(r), 0, out, seen, budget)
        java.util.Collections.sort(out, Comparator<File> { a, b -> a.name.compareTo(b.name, ignoreCase = true) })
        return out
    }

    private fun scanMaps(d: File, depth: Int, out: MutableList<File>, seen: MutableSet<String>, budget: IntArray) {
        if (depth > 4 || budget[0]-- <= 0) return
        val canon: String = try { d.canonicalPath } catch (e: Throwable) { return }
        if (!seen.add(canon)) return
        val fs: Array<File>? = try { d.listFiles() } catch (e: Throwable) { return }
        if (fs == null) return
        for (f in fs) {
            val n = f.name
            if (n.startsWith(".")) continue
            if (f.isDirectory) {
                if (n == "Android" || n == "obb" || n == "asec" || n == "secure" || n == "runtime") continue
                scanMaps(f, depth + 1, out, seen, budget)
            } else if (n.lowercase(Locale.US).endsWith(".map") && f.length() > 1024 * 1024) {
                var c: String
                try { c = f.canonicalPath } catch (e: Throwable) { c = f.absolutePath }
                if (seen.add(c)) out.add(f)
            }
        }
    }

    private fun catMusic(body: LinearLayout) {
        val ma = section(body, "App de música")
        row(ma, "App de música preferida", "Se abre al tocar el reproductor del inicio", autoLabel("music_app", MUSIC_PKGS, "Toca para elegir"),
            Runnable { pickFor("music_app", "Música") })
        val c = section(body, "Pista en reproducción")
        // Play pide que la accesibilidad sea solo para personas con discapacidad: en esa versión no va (manifiesto de Play)
        if (!Canal.PLAY) row(c, "Carátula de Android Auto", "Lee la notificación de Open Headunit (accesibilidad)", if (NotifArt.running) "Activada" else "Desactivada",
            Runnable { openAccessibility() })
        if (SDK >= 18) row(c, "Música de cualquier app", "Spotify, YouTube Music y otras apps de la pantalla (acceso a notificaciones)",
            if (Modern.notificationAccess(this)) "Activado" else "Desactivado",
            Runnable {
                try { startActivity(Intent("android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                catch (e: Throwable) { notifAccessAdb() }
            })
        val online = prefs.getBoolean("cover_online", false)
        toggle(c, "Buscar carátulas en internet", "Si la canción llega sin carátula (p. ej. por Bluetooth), la busca en MusicBrainz y Cover Art Archive y, si no está, en iTunes o Deezer. Solo se envían el título y el artista",
            online, IntCb { i ->
                prefs.edit().putBoolean("cover_online", i == 1).apply()
                coverAsked = null
                coverKey = null
                coverArt = null
                renderTrack()
                showSettings(settingsCat)
            })
        if (online) row(c, "Probar la búsqueda de carátulas", "Prueba cada servidor con la canción que suena y muestra el error exacto", null,
            Runnable { testCovers() })
        if (online) row(c, "Borrar carátulas guardadas", "Las que se bajaron de internet y se guardaron en el equipo", null,
            Runnable {
                CoverFetch.clear(this@Main)
                coverAsked = null
                coverKey = null
                coverArt = null
                toast("Carátulas borradas")
            })
        row(c, "Diagnóstico del reproductor", "Fuente activa, lector de notificaciones y Bluetooth", null, Runnable { showPlayerDiag() })
        row(c, "Exportar la app de Bluetooth de fábrica", "Si la música Bluetooth no aparece en el inicio: guarda esa app en un archivo .zip (en la pantalla o en una USB) para enviarlo y que StradaOS aprenda a leerla. Sin ADB",
            null, Runnable { btExport() })
        val b = section(body, "Audio Bluetooth")
        row(b, "¿La música Bluetooth se corta o no aparece?", "Qué hacer en cada caso", null, Runnable { btHelp() })
        toggle(b, "Volver al Bluetooth al desconectar Android Auto", "Al quitar el cable, abre un instante la app de música Bluetooth para que el sonido siga por Bluetooth",
            prefs.getBoolean("aa_off_bt", true), IntCb { i ->
                prefs.edit().putBoolean("aa_off_bt", i == 1).apply(); showSettings(settingsCat)
            })
        if (clwBt) {
            row(b, "Escuchar el Bluetooth", "En esta pantalla, toca ▶ en el inicio: StradaOS pasa el sonido a Bluetooth (por ejemplo, si venías de la radio)", null, null)
            toggle(b, "Pasar a Bluetooth al dar play en el celular (en prueba)", "Abre un instante «Audio Bluetooth» y vuelve. En algunas pantallas no detecta el play del celular",
                prefs.getBoolean("bt_auto3", false), IntCb { i ->
                    prefs.edit().putBoolean("bt_auto3", i == 1).apply(); showSettings(settingsCat)
                })
            row(b, "Probar ahora", "Abre «Audio Bluetooth» un instante y vuelve al inicio", null,
                Runnable { closeSettings(); openBtAudioApp(true) })
        } else {
            toggle(b, "Abrir la app de música Bluetooth al conectar el celular", "Para pantallas que solo dejan sonar el Bluetooth con su app abierta: la abre un momento y vuelve al inicio",
                prefs.getBoolean("bt_open_connect", false), IntCb { i ->
                    prefs.edit().putBoolean("bt_open_connect", i == 1).apply(); showSettings(settingsCat)
                })
            val cn = btMusicApp()
            row(b, "App de música Bluetooth", "La que hace sonar el Bluetooth en esta pantalla",
                if (cn != null) labelOf(cn.flattenToString()) else "No encontrada",
                Runnable { pickFor("btaudio", "Música Bluetooth") })
            segmented(b, "Tiempo antes de volver al inicio", "Súbelo si el audio se corta al volver", arrayOf("1,5 s", "2,5 s", "4 s"),
                if (prefs.getInt("bt_return_ms", 2500) <= 1500) 0 else if (prefs.getInt("bt_return_ms", 2500) >= 4000) 2 else 1, IntCb { i ->
                    prefs.edit().putInt("bt_return_ms", if (i == 0) 1500 else if (i == 2) 4000 else 2500).apply(); showSettings(settingsCat)
                })
            row(b, "Probar ahora", "Abre la app de música Bluetooth y vuelve al inicio", null,
                Runnable { closeSettings(); openBtAudioApp(true) })
        }
        val a = section(body, "Avanzado")
        row(a, "Avisos extra de música", "Nombres de avisos (broadcast) de otros equipos", if (prefs.getString("extra_actions", "")!!.length > 0) "Configurados" else "Ninguno",
            edit("extra_actions", "Acciones de aviso extra (separadas por coma)", ""))
    }

    private fun catSystem(body: LinearLayout) {
        val lg = section(body, "Idioma")
        val lpref = I18n.pref(prefs)
        val li = java.util.Arrays.asList(*I18n.CODES).indexOf(lpref)
        row(lg, "Idioma", "Automático: el del sistema", if (li >= 0) I18n.NAMES[li] else I18n.t("Automático"), Runnable {
            val opts = Array<CharSequence>(I18n.NAMES.size + 1) { "" }
            opts[0] = I18n.t("Automático")
            System.arraycopy(I18n.NAMES, 0, opts, 1, I18n.NAMES.size)
            val sel = java.util.Arrays.asList(*I18n.CODES).indexOf(I18n.pref(prefs)) + 1
            TB(this@Main, dlg()).raw()
                .setTitle(I18n.t("Idioma"))
                .setSingleChoiceItems(opts, sel, object : DialogInterface.OnClickListener {
                    override fun onClick(d: DialogInterface, w: Int) {
                        d.dismiss()
                        setLanguage(if (w == 0) "auto" else I18n.CODES[w - 1])
                        showSettings(settingsCat)
                    }
                })
                .show()
        })
        val bk = section(body, "Copia de seguridad")
        val lastBk = prefs.getLong("backup_last", 0L)
        row(bk, "Guardar una copia", "Ajustes, mantenimientos, kilometraje y la foto del vehículo en un archivo, en la pantalla o en una USB. Nada se sube a internet",
            if (lastBk > 0) I18n.sdf("d MMM, HH:mm").format(Date(lastBk)) else null, Runnable { backupSave() })
        row(bk, "Restaurar una copia", "Recupera todo después de restablecer la pantalla, o pásalo a otra pantalla", null, Runnable { backupRestore() })
        toggle(bk, "Copia automática", if (Canal.PLAY && Store.saf()) "Cada vez que cambias algo se actualiza una copia en la carpeta Download/StradaOS" else "Cada vez que cambias algo se actualiza una copia en la pantalla y en la USB que esté conectada", prefs.getBoolean("backup_auto", false), IntCb { i ->
            prefs.edit().putBoolean("backup_auto", i == 1).apply()
            if (i == 1) { h.removeCallbacks(autoBackup); h.postDelayed(autoBackup, 500L) }
            showSettings(settingsCat)
        })
        val hm = section(body, "Al encender")
        val def = isDefaultHome()
        row(hm, "Launcher predeterminado", "La que aparece al encender y al tocar Inicio", if (def) "StradaOS ✓" else "Otra · toca para cambiar", Runnable {
            if (isDefaultHome()) homeHelp() else makeDefaultHome()
        })
        // 2.47 (Keishan_k, A18 con Android 13): desde Android 10, abrirse solo necesita «Mostrar sobre otras apps»
        val needOverlay = !Canal.PLAY && SDK >= 29 && !Modern.canOverlay(this)
        val bootTxt = if (!Canal.PLAY && SDK >= 29) {
            if (prefs.getBoolean("boot_open", false) && needOverlay) "Falta el permiso «Mostrar sobre otras apps»: toca para darlo"
            else "Para pantallas que siempre arrancan en su menú de fábrica. En Android 10 o más pide «Mostrar sobre otras apps»"
        } else if (SDK >= 29) "Para pantallas que siempre arrancan en su menú de fábrica (Android 4 a 9)"
        else "Para pantallas que siempre arrancan en su menú de fábrica"
        toggle(hm, "Abrir StradaOS al encender", bootTxt,
            prefs.getBoolean("boot_open", false), IntCb { i ->
                prefs.edit().putBoolean("boot_open", i == 1).apply()
                if (i == 1 && needOverlay) askOverlay() else showSettings(settingsCat)
            })
        if (!Canal.PLAY) {
            val gOn = prefs.getBoolean("home_guard", false)
            toggle(hm, "Volver a StradaOS al tocar Inicio", if (gOn && !NotifArt.running)
                    "Falta activar la Accesibilidad de StradaOS: toca para abrirla"
                    else "Para pantallas que vuelven a su menú de fábrica aunque StradaOS sea el launcher. Usa la Accesibilidad de StradaOS",
                gOn, IntCb { i ->
                    prefs.edit().putBoolean("home_guard", i == 1).apply()
                    NotifArt.refresh()
                    if (i == 1 && !NotifArt.running) askGuardAccess() else showSettings(settingsCat)
                })
        }
        // 2.21 (rvilonen-spec, #15): abrir una app al encender (la radio, para que empiece a sonar) y volver al inicio
        val bootApp = prefs.getString("boot_app", "")!!
        row(hm, "Abrir una app al encender", "StradaOS la abre un momento al arrancar (por ejemplo la radio, para que empiece a sonar) y vuelve al inicio",
            if (bootApp.length > 0) labelOf(bootApp) else I18n.t("Ninguna"), Runnable {
                val extra = ArrayList<Array<String?>>()
                extra.add(arrayOf("none", "Ninguna", null))
                pickApp("Abrir una app al encender", extra, null, true, TargetCb { t ->
                    if (t.startsWith("app:")) prefs.edit().putString("boot_app", t.substring(4)).apply()
                    else prefs.edit().remove("boot_app").apply()
                    showSettings(settingsCat)
                })
            })
        // #60 (VishwaPrabhathiya): que la app elegida además empiece a sonar (apagado de fábrica)
        if (bootApp.length > 0)
            toggle(hm, "Reproducir al abrir", "Le pide a la app que empiece a sonar. Casi todas las apps de música lo aceptan; algunas radios de fábrica no",
                prefs.getBoolean("boot_play", false), IntCb { i ->
                    prefs.edit().putBoolean("boot_play", i == 1).apply(); showSettings(settingsCat)
                })
        // 2.38 (#80, #48): bienvenida con el logo y saludo por voz; al activarla la voz viene encendida y se muestra una vez
        val wOn = prefs.getBoolean("welcome_on", false)
        toggle(hm, "Bienvenida al encender", "Una luz pasa detrás del logo y del nombre, todo se ilumina y te saluda (unos 7 segundos). Tócala para saltarla",
            wOn, IntCb { i ->
                val e = prefs.edit().putBoolean("welcome_on", i == 1)
                if (i == 1) e.putBoolean("welcome_voice", true)
                e.apply()
                showSettings(settingsCat)
                if (i == 1) showWelcome(-1L)
            })
        if (wOn) {
            val note = Welcome.voiceNote
            toggle(hm, "Saludo por voz", if (note != null) note else "Con la voz de la pantalla, sin internet. Si no hay voz para tu idioma, solo sale el texto",
                prefs.getBoolean("welcome_voice", true), IntCb { i ->
                    prefs.edit().putBoolean("welcome_voice", i == 1).apply(); showSettings(settingsCat)
                })
            row(hm, "Ver la bienvenida", if (prefs.getString("user_name", "")!!.trim().length == 0)
                    "Para que te salude por tu nombre, escríbelo en Tu vehículo → Tu nombre" else null, null,
                Runnable { showWelcome(-1L) })
        }
        // Salidas (issue #9): una pantalla Android 11 quedó atrapada en StradaOS tras elegirlo como launcher desde su
        // modo fábrica (toda app, incluso la ventana de desinstalar, se abría y volvía a StradaOS).
        // 2.42: antes al final de Pantalla de inicio
        secIdle(body)
        secFullscreen(body)
        val out = section(body, "Salir de StradaOS")
        row(out, "Abrir el launcher de fábrica", "Sale de StradaOS sin desinstalarlo", null, Runnable { openFactoryLauncher() })
        row(out, "Desactivar StradaOS", "Si la pantalla quedó atrapada en StradaOS: se apaga solo, sin ventanas de Android", null, Runnable { confirmDisableSelf() })
        row(out, "Desinstalar StradaOS", "Android pide confirmar", null, Runnable { uninstallSelf() })
        if (packageName.endsWith(".debug")) {
            val sm = section(body, "Versión de prueba")
            choice(sm, "Simular pantalla", "Para probar otros tamaños en una tablet o celular", arrayOf("Real", "1024×600", "1280×720", "1920×720", "2000×1200", "1280×480", "768×1024", "1080×1920"),
                prefs.getInt("sim_screen", 0), IntCb { i ->
                    prefs.edit().putInt("sim_screen", i).apply(); rebuild(); showSettings(settingsCat)
                })
        }
        val c = section(body, "Equipo")
        row(c, "Ajustes del equipo", "Los ajustes de la pantalla (los de la marca si los tiene)", null, Runnable {
            openSystemSettings()
        })
        row(c, "Asistente de configuración inicial", "Nombre, vehículo, color y foto", null, Runnable { closeSettings(); wizard() })
        val k = section(body, "Compatibilidad")
        row(k, "Qué funciona en esta pantalla", "Cada función, desde qué Android sirve y su estado aquí", null, Runnable { showCompat() })
        val d = section(body, "Soporte")
        row(d, "Exportar diagnóstico", if (Canal.PLAY) "Guarda información de las apps de audio en la carpeta Download" else "Guarda información de las apps de audio en la memoria interna", null, Runnable { runDiag() })
    }

    // ───────────────────────── copia de seguridad (2.21) ─────────────────────────
    // Idea de ashoksoft (Reddit): su pantalla hay que restablecerla de fábrica cada tanto y perdía el cambio de aceite,
    // el seguro y los mantenimientos. Todo va a un archivo en la memoria de la pantalla o en una USB; nada a la nube.

    private var askedBackupRead = false

    /** Selector de archivos de Android (4.4+), para guardar o abrir la copia en cualquier carpeta o memoria. */
    private fun backupDocIntent(create: Boolean): Intent? {
        if (SDK < 19) return null
        val i = Intent(if (create) "android.intent.action.CREATE_DOCUMENT" else "android.intent.action.OPEN_DOCUMENT")
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = if (create) "application/json" else "*/*"
        if (create) i.putExtra(Intent.EXTRA_TITLE, Backup.name())
        try { return if (packageManager.resolveActivity(i, 0) != null) i else null } catch (e: Throwable) { return null }
    }

    private fun backupSave() {
        // Android 6 a 9: permiso para escribir en la memoria (en Android 10+ se usa el selector de archivos)
        if (SDK >= 23 && SDK <= 28 && checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(android.Manifest.permission.WRITE_EXTERNAL_STORAGE), REQ_BACKUP_W)
            return
        }
        backupSave0()
    }

    private fun backupSave0() {
        if (isFinishing) return
        val roots = ArrayList<File>()
        val items = ArrayList<CharSequence>()
        roots.add(Backup.primary())
        items.add(I18n.t("Memoria de la pantalla") + "\n" + File(Backup.primary(), "StradaOS").absolutePath)
        for (u in Backup.removable(this)) {
            roots.add(u)
            items.add(I18n.t("Memoria USB") + "  ·  " + u.name + "\n" + u.absolutePath)
        }
        val doc = backupDocIntent(true)
        if (doc != null) items.add(I18n.t("Elegir otra carpeta…"))
        if (items.size == 1) { backupWrite(roots[0]); return }
        TB(this, dlg()).raw().wide()
            .setTitle(I18n.t("¿Dónde guardar la copia?"))
            .setItems(items.toTypedArray(), object : DialogInterface.OnClickListener {
                override fun onClick(d: DialogInterface, w: Int) {
                    if (w < roots.size) backupWrite(roots[w])
                    else try { startActivityForResult(doc!!, REQ_BACKUP_CREATE) } catch (e: Throwable) { toast("No se pudo abrir el selector de archivos") }
                }
            })
            .setNegativeButton(I18n.t("Cancelar"), null)
            .show()
    }

    private fun backupWrite(root: File) {
        Thread(Runnable {
            var f: File? = null
            var err: String? = null
            try { f = Backup.save(this@Main, root, Backup.name(), Backup.build(this@Main)) }
            catch (e: Throwable) { err = (e.message ?: e).toString() }
            val ff = f
            val fe = err
            h.post(Runnable { backupSaved(ff?.absolutePath, fe, root == Backup.primary()) })
        }).start()
    }

    private fun backupSaved(where: String?, err: String?, onScreen: Boolean) {
        if (isFinishing) return
        if (where == null) {
            TB(this, dlg()).raw()
                .setTitle(I18n.t("No se pudo guardar la copia"))
                .setMessage(I18n.t("Esa memoria no dejó escribir el archivo. Prueba con otra memoria o con «Elegir otra carpeta…».") + "\n\n" + err)
                .setPositiveButton("OK", null).show()
            return
        }
        prefs.edit().putLong("backup_last", System.currentTimeMillis()).apply()
        TB(this, dlg()).raw()
            .setTitle(I18n.t("Copia guardada"))
            .setMessage(I18n.t("Se guardó en:") + "\n" + where + (if (onScreen)
                "\n\n" + I18n.t("Al restablecer la pantalla de fábrica también se puede borrar su memoria: guarda otra copia en una USB para tenerla a salvo.")
                else ""))
            .setPositiveButton("OK", null).show()
        if (settingsView != null) showSettings(settingsCat)
    }

    /** Guardar o abrir la copia con el selector de archivos de Android. */
    private fun backupDocument(uri: Uri, create: Boolean) {
        Thread(Runnable {
            var text: String? = null
            var err: String? = null
            try {
                if (create) Backup.write(contentResolver.openOutputStream(uri)!!, Backup.build(this@Main))
                else text = String(Backup.readAll(contentResolver.openInputStream(uri)!!), Charsets.UTF_8)
            } catch (e: Throwable) { err = (e.message ?: e).toString() }
            val ft = text
            val fe = err
            h.post(Runnable {
                if (isFinishing) return@Runnable
                if (fe != null) {
                    TB(this@Main, dlg()).raw().setTitle(I18n.t(if (create) "No se pudo guardar la copia" else "No se pudo leer el archivo"))
                        .setMessage(fe).setPositiveButton("OK", null).show()
                } else if (create) {
                    prefs.edit().putLong("backup_last", System.currentTimeMillis()).apply()
                    toast("Copia guardada")
                    if (settingsView != null) showSettings(settingsCat)
                } else confirmRestore(ft)
            })
        }).start()
    }

    private fun backupRestore() {
        if (!(Canal.PLAY && Store.saf()) && SDK >= 23 && !askedBackupRead && checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED) {
            askedBackupRead = true
            requestPermissions(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE), REQ_BACKUP_R)
            return
        }
        backupRestore0()
    }

    private fun backupRestore0() {
        if (isFinishing) return
        toast("Buscando copias…")
        Thread(Runnable {
            val found = Backup.find(this@Main)
            h.post(Runnable { showBackups(found) })
        }).start()
    }

    private fun showBackups(found: List<Backup.Info>) {
        if (isFinishing) return
        val doc = backupDocIntent(false)
        if (found.isEmpty() && doc == null) {
            TB(this, dlg())
                .setTitle("No se encontró ninguna copia")
                .setMessage("No hay copias de StradaOS en la memoria de la pantalla ni en las USB conectadas. El archivo se llama «StradaOS-backup» y termina en .json.")
                .setPositiveButton("OK", null).show()
            return
        }
        val items = ArrayList<CharSequence>()
        val df = I18n.sdf("d MMM yyyy, HH:mm")
        for (i in found) {
            items.add(df.format(Date(i.created)) + "  ·  StradaOS " + i.version
                + (if (Backup.AUTO == i.file!!.name) "  ·  " + I18n.t("automática") else "") + "\n" + i.file!!.parent)
        }
        if (doc != null) items.add(I18n.t("Buscar el archivo…"))
        TB(this, dlg()).raw().wide()
            .setTitle(I18n.t(if (found.isEmpty()) "No se encontró ninguna copia" else "Elige la copia"))
            .setItems(items.toTypedArray(), object : DialogInterface.OnClickListener {
                override fun onClick(d: DialogInterface, w: Int) {
                    if (w >= found.size) {
                        try { startActivityForResult(doc!!, REQ_BACKUP_OPEN) } catch (e: Throwable) { toast("No se pudo abrir el selector de archivos") }
                        return
                    }
                    try { confirmRestore(String(Backup.readAll(java.io.FileInputStream(found[w].file!!)), Charsets.UTF_8)) }
                    catch (e: Throwable) { toast("No se pudo leer el archivo") }
                }
            })
            .setNegativeButton(I18n.t("Cancelar"), null)
            .show()
    }

    private fun confirmRestore(json: String?) {
        val i = if (json == null) null else Backup.peek(json)
        if (i == null) {
            TB(this, dlg()).setTitle("No se pudo restaurar")
                .setMessage("Este archivo no es una copia de seguridad de StradaOS").setPositiveButton("OK", null).show()
            return
        }
        val whenTxt = if (i.created > 0) I18n.sdf("d MMM yyyy, HH:mm").format(Date(i.created)) else "—"
        val msg = I18n.t("Copia del") + " " + whenTxt + "  ·  StradaOS " + i.version +
            (if (i.device!!.length > 0) "\n" + I18n.t("Pantalla:") + " " + i.device else "") +
            "\n" + I18n.t("Ajustes guardados:") + " " + i.settings + (if (i.photo) "  ·  " + I18n.t("con la foto del vehículo") else "") +
            "\n\n" + I18n.t("Se reemplaza toda la configuración actual de StradaOS por la de la copia.")
        TB(this, dlg()).raw()
            .setTitle(I18n.t("¿Restaurar esta copia?"))
            .setMessage(msg)
            .setPositiveButton(I18n.t("Restaurar"), object : DialogInterface.OnClickListener {
                override fun onClick(d: DialogInterface, w: Int) {
                    val err = Backup.apply(this@Main, json!!)
                    if (err != null) {
                        TB(this@Main, dlg()).setTitle("No se pudo restaurar").setMessage(err).setPositiveButton("OK", null).show()
                        return
                    }
                    reloadAll()
                    toast("Copia restaurada")
                }
            })
            .setNegativeButton(I18n.t("Cancelar"), null)
            .show()
    }

    /** Después de restaurar: idioma, tema, color, odómetro y pantalla se vuelven a armar con lo restaurado. */
    private fun reloadAll() {
        I18n.init(this, prefs)
        LiveMapView.headingUp = prefs.getBoolean("map_heading", false)
        LiveMapView.carLow = prefs.getInt("map_car_pos", 0) == 1
        applyThemeNow()
        applyAccent()
        try { lm!!.removeUpdates(odoListener) } catch (ignored: Throwable) { }
        odoRunning = false
        startOdo()
        weatherAt = 0
        rebuild()
        maybeWeather()
    }

    /** Copia automática: se actualiza poco después de cada cambio (y cada media hora si solo avanzó el kilometraje). */
    private var backupDue = 0L
    private val autoBackup: Runnable = Runnable {
        backupDue = 0
        if (!prefs.getBoolean("backup_auto", false)) return@Runnable
        Thread(Runnable {
            if (Backup.auto(this@Main) > 0) prefs.edit().putLong("backup_last", System.currentTimeMillis()).apply()
        }).start()
    }
    private val backupWatch: SharedPreferences.OnSharedPreferenceChangeListener = object : SharedPreferences.OnSharedPreferenceChangeListener {
        override fun onSharedPreferenceChanged(sp: SharedPreferences, key: String?) {
            if (key == null || Backup.skip(key) || !sp.getBoolean("backup_auto", false)) return
            val delay = if ("odo_gps_m" == key) 30 * 60000L else 8000L
            val due = SystemClock.uptimeMillis() + delay
            if (backupDue != 0L && backupDue <= due) return   // ya hay una programada para antes
            backupDue = due
            h.removeCallbacks(autoBackup)
            h.postDelayed(autoBackup, delay)
        }
    }

    // ───────────────────────── app al encender (2.21, #15) ─────────────────────────

    /**
     * Abre la app elegida un momento y vuelve al inicio. Solo al encender la pantalla (los primeros minutos desde
     * que arrancó Android): si StradaOS se reinicia más tarde (una actualización, un cierre) no se abre nada.
     */
    // ───────────────────────── bienvenida (2.38, #80 + #48) ─────────────────────────

    private var welcome: Welcome? = null
    private var welcomeVoice: Welcome.Voice? = null

    private fun welcomeOn(): Boolean {
        return prefs.getBoolean("welcome_on", false) && prefs.getBoolean("setup_done", false)
    }

    /** Al encender: como la app de encendido, solo en los primeros 4 minutos desde que arrancó el equipo. */
    private fun maybeWelcomeAtBoot() {
        if (welcomeBootDone) return
        welcomeBootDone = true
        if (!welcomeOn() || SystemClock.elapsedRealtime() > 4 * 60000L) return
        val boot = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        if (Math.abs(boot - prefs.getLong("welcome_boot", 0L)) < 120000) return   // ya salió en este arranque
        prefs.edit().putLong("welcome_boot", boot).apply()
        showWelcome(-1L)
    }

    /** Muestra la bienvenida encima de todo (también de los Ajustes). freeze ≥ 0: quieta en ese instante (pruebas). */
    private fun showWelcome(freeze: Long) {
        removeWelcome()
        val g = greetingText()
        val w = Welcome(this, g)
        w.freezeAt = freeze
        if (freeze < 0 && prefs.getBoolean("welcome_voice", true)) {
            try { welcomeVoice?.shutdown() } catch (ignored: Throwable) { }
            val v = Welcome.Voice(this, g + ".", I18n.loc)
            welcomeVoice = v
            w.voice = v
            w.onImpact = Runnable { v.speak() }
        }
        w.onEnd = Runnable { if (welcome === w) removeWelcome() }
        welcome = w
        try { addContentView(w, ViewGroup.LayoutParams(-1, -1)) }
        catch (e: Throwable) { welcome = null }
    }

    private fun removeWelcome() {
        val w = welcome
        welcome = null
        if (w == null) return
        try { (w.parent as ViewGroup).removeView(w) } catch (ignored: Throwable) { }
    }

    private fun maybeBootApp() {
        if (bootAppDone) return
        bootAppDone = true
        if (SystemClock.elapsedRealtime() > 4 * 60000L) return
        runBootApp(2000L)
    }

    /**
     * Muchas pantallas no se apagan del todo con el carro: se duermen. Al despertar después de un buen rato
     * (el carro estuvo apagado) también cuenta como «encender», si StradaOS es lo que está a la vista.
     */
    private var screenOffAt = 0L
    private val screenReceiver: BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (Intent.ACTION_SCREEN_OFF == i.action) { screenOffAt = SystemClock.elapsedRealtime(); return }
            if (screenOffAt > 0 && SystemClock.elapsedRealtime() - screenOffAt > 5 * 60000L && hasWindowFocus()) {
                if (welcomeOn()) showWelcome(-1L)
                runBootApp(1500L)
            }
            screenOffAt = 0
        }
    }

    private fun runBootApp(delay: Long) {
        val comp = prefs.getString("boot_app", "")!!
        if (comp.length == 0 || !prefs.getBoolean("setup_done", false)) return
        var d = delay
        val w = welcome
        if (w != null) d = Math.max(d, w.remaining() + 400)   // 2.38: primero termina la bienvenida
        h.postDelayed(Runnable {
            if (isFinishing) return@Runnable
            val cn = ComponentName.unflattenFromString(comp)
            if (cn == null || !launchComponent(cn)) return@Runnable
            val play = prefs.getBoolean("boot_play", false)
            if (play) bootPlay(cn.packageName)
            h.postDelayed(Runnable {
                // si el usuario ya abrió otra cosa, no se le quita
                val now = topPackage()
                if (now != null && now != cn.packageName && now != packageName) return@Runnable
                if (packageName == now && hasWindowFocus()) return@Runnable   // ya está en el inicio
                // 2.41: como la vuelta del Bluetooth (2.30): solo startActivity no traía StradaOS al frente (comprobado en
                // los emuladores 4.1, 4.2, 6 y 14: se quedaba en la app abierta). Primero la tarea propia (REORDER_TASKS).
                try { (getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager).moveTaskToFront(taskId, 0) }
                catch (e: Throwable) { BtBridge.log("Al encender, moveTaskToFront: " + e) }
                try {
                    startActivity(Intent(this@Main, Main::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
                } catch (ignored: Throwable) { }
                BtBridge.log("Al encender: vuelta al inicio")
            }, if (play) 4500L else 3500L)   // con «Reproducir al abrir», un poco más para que alcance a sonar
        }, d)
    }

    /**
     * #60 (VishwaPrabhathiya): con la app de música recién abierta al encender, le pide reproducir. Primero la tecla
     * ▶ dirigida a esa app (su receptor de teclas multimedia) y, si no suena, la tecla ▶ normal (la recibe la app
     * que tiene la sesión multimedia, que suele ser la que se acaba de abrir). Es PLAY, no play/pausa: si la app ya
     * empezó a sonar sola, no la pausa. Con Android Auto o CarPlay sonando no se toca nada (sonarían dos cosas).
     */
    private fun bootPlay(pkg: String) {
        val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        h.postDelayed(Runnable {
            try {
                if (am.isMusicActive() || projectionActive()) return@Runnable
                val t = SystemClock.uptimeMillis()
                for (a in intArrayOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                    val i = Intent(Intent.ACTION_MEDIA_BUTTON)
                    i.setPackage(pkg)
                    i.putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(t, t, a, KeyEvent.KEYCODE_MEDIA_PLAY, 0))
                    sendBroadcast(i)
                }
                BtBridge.log("Al encender: ▶ a " + pkg)
            } catch (e: Throwable) { Guard.log("Reproducir al abrir: " + e) }
        }, 2200L)
        h.postDelayed(Runnable {
            try {
                if (am.isMusicActive() || projectionActive()) return@Runnable
                sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY)
                BtBridge.log("Al encender: ▶ por tecla multimedia (" + pkg + " no sonó con la primera)")
            } catch (e: Throwable) { Guard.log("Reproducir al abrir: " + e) }
        }, 3400L)
    }

    /** Tabla de compatibilidad: qué función sirve desde qué Android o marca de pantalla, y cómo está aquí. */
    private fun showCompat() {
        val b = StringBuilder()
        b.append(I18n.t("Esta pantalla:")).append(" Android ").append(android.os.Build.VERSION.RELEASE).append(" (API ").append(SDK).append(")")
         .append(" · ").append(android.os.Build.MANUFACTURER).append(" ").append(android.os.Build.MODEL).append("\n")
        // «Android 8.1» → «8.1» (antes se comparaba con la palabra «Android» y el aviso salía en todas las pantallas)
        if (!android.os.Build.VERSION.RELEASE.startsWith(androidName(SDK).replace("Android ", "").replace("W", "").replace("L", "")))
            b.append(I18n.t("Ojo: la pantalla dice Android " + android.os.Build.VERSION.RELEASE + ", pero por dentro es " + androidName(SDK) + ".")).append("\n")
        b.append("\n")
        compatLine(b, "Inicio, mapa, clima, velocímetro", "Android 4.1+", true, null)
        compatLine(b, "Pista y carátula por Bluetooth", "Android 4.1+", true, if (clwBt) "app Bluetooth de fábrica detectada" else "depende de la marca")
        compatLine(b, "Botón ▶ del inicio pasa el sonido a Bluetooth", "Pantallas Clinkway / Autochips", clwBt, if (clwBt) "funciona aunque vengas de la radio" else "en otras marcas: «Abrir la app de música Bluetooth al conectar»")
        compatLine(b, "Pasar a Bluetooth al dar play en el celular (en prueba)", "Pantallas Clinkway / Autochips", clwBt, if (clwBt) (if (btAutoOn()) "activado" else "desactivado; en algunas pantallas no detecta el play del celular") else null)
        val fy = fytOn()
        val fyNote = if (fy) {
            if (Fyt.lights(this) >= 0) "luces detectadas" else "esta pantalla no informa las luces"
        } else if (Fyt.detect(this)) "pantalla FYT detectada: elígela en Tu vehículo → Equipo" else null
        compatLine(b, "Tema según las luces, batería y temperatura exterior", "Pantallas FYT (com.syu.ms)", fy, fyNote)
        if (!Canal.PLAY) compatLine(b, "Carátula de Android Auto (Open Headunit)", "Android 4.1+ · accesibilidad", true, if (NotifArt.running) "activada" else "falta activar la accesibilidad")
        compatLine(b, "Música de cualquier app (Spotify, YouTube…)", "Android 5+", SDK >= 21, if (SDK >= 21) (if (MediaListener.connected) "activada" else "falta dar acceso a notificaciones") else "no disponible en " + androidName(SDK))
        compatLine(b, "Android Auto con Open Headunit", "Android 4.1+ · cable USB", true, if (installed(PKG_HUR)) "Open Headunit instalado" else "falta instalar Open Headunit")
        compatLine(b, "Android Auto / CarPlay de la pantalla", "Si la pantalla lo trae", nativeProjectionApp() != null, if (nativeProjectionApp() != null) labelOf(nativeProjectionApp()!!) else "no detectado")
        compatLine(b, "CarPlay", "Pantalla con CarPlay o adaptador USB", carPlayApp() != null, if (carPlayApp() != null) labelOf(carPlayApp()!!) else "no detectado")
        compatLine(b, "Mapa en 3D (inclinado) y nombre de la calle", "Android 4.1+", true, if (LiveMapView.fileMap != null) "nombre de la calle desde el mapa sin conexión" else "nombre de la calle por internet (Photon)")
        compatLine(b, "Mapa con internet seguro (TLS 1.2)", "Android 4.1+ (StradaOS lo activa)", true, if (SDK < 20) "en Android 4.x solo algunos servidores de mapas responden" else null)
        compatLine(b, "Instalar actualizaciones desde la app", "Android 4.1+", true, if (SDK >= 26) "pide permiso «Instalar apps desconocidas»" else null)
        compatLine(b, "Íconos de Wi-Fi y Bluetooth arriba", "Android 4.1+", true, if (clwBt) "Bluetooth: estado del celular desde la app de fábrica; toca para abrirla" else null)
        compatLine(b, "Tema según el modo oscuro del sistema", "Pantallas que lo cambian (p. ej. con las luces)", true,
            if (systemNight()) "el sistema está en modo oscuro" else "el sistema está en modo claro")
        compatLine(b, "Copia de seguridad en un archivo (pantalla o USB)", "Android 4.1+", true, if (SDK >= 29) "en Android 10+ la carpeta se elige con el selector de archivos" else null)
        compatLine(b, "Diseño vertical", "Pantallas en vertical (tipo Tesla)", true, if (vertical) "en uso"
            else if (canVertical(boxW, boxH)) "se puede elegir en Ajustes → Pantalla de inicio → Diseño" else "esta pantalla es horizontal")
        b.append(I18n.t("Área útil de la pantalla:")).append(" ").append(boxW).append(" × ").append(boxH).append(" px\n")
        TB(this, dlg()).diag().setTitle("Compatibilidad").setMessage(b.toString().trim()).setPositiveButton("OK", null).show()
    }

    private fun btHelp() {
        TB(this, dlg())
            .setTitle("Música Bluetooth")
            .setMessage("• Se corta al salir de la app Bluetooth: sal con el botón Inicio (la casita), no con Atrás. Atrás cierra la app de fábrica y con ella la música.\n\n• No suena hasta abrir la app Bluetooth: activa «Abrir la app de música Bluetooth al conectar el celular» (aquí mismo). Abre la app un instante y vuelve al inicio.\n\n• La canción no aparece en el inicio (Android 5 o más nuevo): activa «Música de cualquier app» arriba y dale acceso a notificaciones a StradaOS.\n\n• Revisa en Ajustes → Accesos y apps que «Música Bluetooth» sea la app Bluetooth de tu pantalla.")
            .setPositiveButton("Entendido", null)
            .show()
    }

    private fun showGuardLog() {
        val read = Guard.read(this)
        if (read == null) { toast("No hay fallos registrados"); return }
        val t = if (read.length > 6000) "…" + read.substring(read.length - 6000) else read
        // el registro es para quien desarrolla StradaOS: los avisos se guardan en español, sea cual sea el idioma elegido
        val v = tv(I18n.t("Registro técnico para enviar al desarrollador (se guarda en español).") + "\n\n" + t, 12f, TEXT, false)
        v.isSingleLine = false
        v.setTextIsSelectable(true)
        v.setPadding((16 * s).toInt(), (8 * s).toInt(), (16 * s).toInt(), (8 * s).toInt())
        val sv = android.widget.ScrollView(this)
        sv.addView(v)
        TB(this, dlg())
            .setTitle("Registro de fallos")
            .setView(sv)
            .setPositiveButton("OK", null)
            .setNeutralButton("Borrar", DialogInterface.OnClickListener { _, _ ->
                Guard.clear(this); toast("Registro borrado"); if (settingsView != null) showSettings(settingsCat)
            })
            .show()
    }

    private fun catAbout(body: LinearLayout) {
        val c = section(body, "StradaOS")
        val r = rowBase(c, "StradaOS · Auto Head Unit UI", "Gratis y de código abierto. Una nueva vida para las pantallas Android del carro.")
        val logo = ImageView(this)
        logo.setImageBitmap(asset("logo.png"))
        r.addView(logo, 0, LinearLayout.LayoutParams((56 * s).toInt(), (56 * s).toInt()))
        (r.getChildAt(1).layoutParams as LinearLayout.LayoutParams).leftMargin = (14 * s).toInt()
        // 2.41: descarga oficial (por la página falsa stradaos.com)
        if (Canal.PLAY) row(c, "Descarga oficial", "StradaOS es gratis. Descárgalo solo desde Google Play, GitHub o nuestra página", null,
            Runnable { linkDialog("Descarga oficial", "Las únicas fuentes oficiales de StradaOS son Google Play, GitHub (github.com/lordnordic-debug/StradaOS) y nuestra página. Esta es StradaOS en Google Play:", Updates.PLAY_URL) })
        else row(c, "Descarga oficial", "StradaOS es gratis. Descárgalo solo desde GitHub o desde nuestra página", null,
            Runnable { linkDialog("Descarga oficial", "StradaOS es gratis y no se vende. Las únicas fuentes oficiales son GitHub (github.com/lordnordic-debug/StradaOS) y nuestra página:", Updates.SITE_URL) })
        row(c, "Versión", null, Updates.currentVersion(this), null)
        row(c, "Android de la pantalla", "Real: " + androidName(SDK) + " · ver qué funciona aquí", android.os.Build.VERSION.RELEASE + " (API " + SDK + ")", Runnable { showCompat() })
        row(c, "Registro de fallos", "Cierres inesperados o bloqueos de StradaOS en esta pantalla", if (Guard.read(this) == null) "Sin fallos" else "Ver",
            Runnable { showGuardLog() })

        val u = section(body, "Actualizaciones")
        if (Canal.PLAY) {   // las actualizaciones las entrega Google Play
            row(u, "Instalado desde Google Play", "Las actualizaciones llegan por esa app", null, null)
            row(u, "Canal de actualizaciones", null, "Google Play", null)
        } else {
        val fd = Updates.fromFdroid(this)
        if (fd) row(u, "Instalado desde " + Updates.storeName(this), "Las actualizaciones llegan por esa app", null, null)
        toggle(u, if (fd) "Avisar también de versiones en GitHub" else "Comprobar actualizaciones automáticamente",
            if (fd) "Opcional: las descargas de GitHub no pasan por la revisión de la tienda" else "Al abrir StradaOS con internet, una vez al día",
            prefs.getBoolean("auto_update", !fd), IntCb { i ->
                if (i == 1 && fd) {
                    TB(this, dlg()).setTitle("Actualizaciones desde GitHub")
                        .setMessage("Instalaste StradaOS desde " + Updates.storeName(this) + ". Si activas esto, StradaOS revisará una vez al día las versiones publicadas en github.com/" + Updates.OWNER + "/" + Updates.REPO + " y te ofrecerá descargarlas desde ahí.\n\nEsas descargas no pasan por la revisión de la tienda. Puede que GitHub tenga una versión un poco antes que la tienda.")
                        .setPositiveButton("Activar", DialogInterface.OnClickListener { _, _ ->
                            prefs.edit().putBoolean("auto_update", true).apply(); showSettings(settingsCat) })
                        .setNegativeButton("Cancelar", DialogInterface.OnClickListener { _, _ -> showSettings(settingsCat) })
                        .show()
                    return@IntCb
                }
                prefs.edit().putBoolean("auto_update", i == 1).apply(); showSettings(settingsCat)
            })
        row(u, "Canal de actualizaciones", null, if (fd) Updates.storeName(this) else "GitHub Releases", null)
        val last = prefs.getLong("upd_last", 0)
        row(u, "Buscar actualizaciones", if (last == 0L) "Aún no se ha comprobado"
                else "Última comprobación: " + SimpleDateFormat("yyyy-MM-dd HH:mm", ES).format(Date(last)), null,
            Runnable { checkUpdates(true) })
        }

        val k = section(body, "Comunidad")
        row(k, "Dar una estrella en GitHub", "Ayuda a que más personas encuentren StradaOS", "★",
            Runnable { linkDialog("Dar una estrella ⭐", "Abre el repositorio y toca «Star». ¡Gracias!", Updates.REPO_URL) })
        if (!Canal.PLAY) row(k, "Donar", "Si StradaOS revivió tu pantalla, invítame un café", "☕",
            Runnable { linkDialog("Apoya el proyecto ☕", "StradaOS es gratis. Las donaciones ayudan a mantenerlo y a probarlo en más pantallas.", Updates.donateUrl(this)) })
        row(k, "Reportar un problema o sugerir algo", "Crea un «issue» en GitHub (adjunta el diagnóstico)", null,
            Runnable { linkDialog("Reportar un problema", "Cuenta tu modelo de pantalla y su versión de Android. Puedes adjuntar la carpeta StradaDiag (Sistema → Exportar diagnóstico).", Updates.ISSUES_URL) })
        row(k, "Código fuente", Updates.REPO_URL.replace("https://", ""), null,
            Runnable { linkDialog("Código fuente", "Licencia GPL-3.0", Updates.REPO_URL) })

        val l = section(body, "Créditos y licencias")
        row(l, "Licencia", "GNU General Public License v3.0", null, null)
        row(l, "Mapas", "© colaboradores de OpenStreetMap, OpenTopoMap, Esri", null, null)
        row(l, "Clima", "Open-Meteo.com (CC BY 4.0)", null, null)
        row(l, "Android Auto", "Open Headunit (GPL-3.0) · Android Auto es marca de Google", null, null)
        row(l, "Códigos QR", "QR Code generator library · Project Nayuki (MIT)", null, null)
        row(l, "Íconos", "Material Symbols (Apache 2.0)", null, null)
        row(l, "Certificados raíz", "Mozilla CA (certifi, MPL-2.0)", null, null)
    }

    // ───────────────────────── actualizaciones, estrella y donaciones ─────────────────────────

    private var updBusy = false
    private var promptShown = false

    /** Al volver al inicio: busca versión nueva (1 vez al día) o, si toca, el recuadro «¿Te gusta StradaOS?». */
    private fun autoChecks() {
        val w = welcome
        if (w != null) { h.postDelayed(Runnable { autoChecks() }, w.remaining() + 800); return }
        if (!hasWindowFocus() || settingsView != null || drawer != null) return
        if (!homeAsked && prefs.getBoolean("setup_done", false) && !prefs.getBoolean("home_never", false) && askDefaultHome(null)) return
        if (oilAlert()) return
        if (maintAlert()) return
        val now = System.currentTimeMillis()
        var auto = prefs.getBoolean("auto_update", !Updates.fromFdroid(this))
        if (packageName.endsWith(".debug")) auto = false   // la versión de prueba no ofrece actualizar a la normal
        if (Canal.PLAY) auto = false                            // en Play actualiza la tienda
        if (auto && now - prefs.getLong("upd_last", 0) > 20L * 3600 * 1000) { checkUpdates(false); return }
        // recuadro tipo SimpMusic: tras 5 días de uso y 15 aperturas, y luego cada 45 días si eligió «Más tarde»
        val opens = prefs.getInt("opens", 0) + 1
        var first = prefs.getLong("first_use", 0)
        val e = prefs.edit().putInt("opens", opens)
        if (first == 0L) { first = now; e.putLong("first_use", first) }
        e.apply()
        val next = prefs.getLong("enjoy_next", first + 5L * 24 * 3600 * 1000)
        if (!promptShown && opens >= 15 && now >= next && !prefs.getBoolean("enjoy_done", false)) {
            promptShown = true
            enjoyDialog()
        }
    }

    private fun checkUpdates(manual: Boolean) {
        if (updBusy) return
        updBusy = true
        if (manual) toast("Buscando actualizaciones…")
        Updates.check(this, object : Updates.Listener {
            override fun onResult(r: Updates.Release?, err: String?) {
                h.post(Runnable {
                    updBusy = false
                    if (settingsView != null && settingsCat == C_ABOUT) showSettings(C_ABOUT)
                    if (r != null) {
                        if (manual || r.version != prefs.getString("upd_skip", "")) updateDialog(r)
                    } else if (manual) {
                        if (err != null) linkDialog("No se pudo comprobar", "Esta pantalla no logró conectarse con GitHub (" + shortNetErr(err) + "). Puedes revisar las versiones desde tu celular:", Updates.RELEASES_URL)
                        else TB(this@Main, dlg()).setTitle("Tienes la última versión (" + Updates.currentVersion(this@Main) + ")")
                            .setMessage("Fuentes consultadas:\n" + Updates.lastReport).setPositiveButton("OK", null).show()
                    }
                })
            }
        })
    }

    private fun updateDialog(r: Updates.Release) {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        val pad = (20 * s).toInt()
        box.setPadding(pad, pad / 2, pad, 0)
        val v = tv("Tienes la " + Updates.currentVersion(this) + " · nueva: " + r.version, 13f, MUTED, false)
        box.addView(v)
        // 2.41: aviso contra páginas falsas antes de las notas (se retira con «[](#sin-aviso)» en las notas; ver Updates)
        if (Updates.scamNotice(r.notes)) box.addView(scamCard())
        val sc = android.widget.ScrollView(this)
        // las notas vienen en español y en inglés (y a veces en más idiomas): se muestra la del idioma elegido
        val nt = Updates.plain(Updates.localNotes(r.notes))
        val notes = tv("Mejoras y correcciones.", 14f, TEXT, false)
        if (nt.length > 0) notes.text = nt
        notes.isSingleLine = false
        notes.setPadding(0, (10 * s).toInt(), 0, (10 * s).toInt())
        sc.addView(notes)
        // con el aviso contra estafas las notas quedan un poco más bajas, para que la ventana quepa en 600 px
        box.addView(sc, LinearLayout.LayoutParams(-1, ((if (Updates.scamNotice(r.notes)) 150 else 200) * s).toInt()))
        val b = TB(this, dlg())
            .setTitle("Nueva versión de StradaOS")
            .setView(box)
        if (Updates.fromFdroid(this) && !prefs.getBoolean("auto_update", false)) {
            // instalada desde una tienda: se actualiza por ahí; GitHub queda como opción explícita
            v.text = I18n.t("Tienes la " + Updates.currentVersion(this) + " · en GitHub: " + r.version
                + "\nActualiza desde " + Updates.storeName(this) + " cuando llegue. Descargar de GitHub omite la revisión de la tienda.")
            b.setPositiveButton("Entendido", null)
                .setNeutralButton("Ver en GitHub", DialogInterface.OnClickListener { _, _ ->
                    linkDialog("StradaOS " + r.version, "Descarga desde GitHub:", r.pageUrl) })
                .show()
            return
        }
        b
            .setPositiveButton(if (r.apkUrl != null) "Descargar e instalar" else "Ver en GitHub", DialogInterface.OnClickListener { _, _ ->
                if (r.apkUrl != null) downloadUpdate(r) else linkDialog("StradaOS " + r.version, "Descarga la nueva versión desde:", r.pageUrl)
            })
            .setNeutralButton("Omitir esta versión", DialogInterface.OnClickListener { _, _ ->
                prefs.edit().putString("upd_skip", r.version).apply() })
            .setNegativeButton("Más tarde", null)
        b.show()
    }

    /**
     * 2.41: tarjeta de aviso contra estafas (stradaos.com y páginas parecidas no son de StradaOS). Va en la ventana de
     * «Nueva versión», antes de las notas. Los textos pasan por I18n como todos, así que entran en cada idioma nuevo.
     */
    private fun scamCard(): View {
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        val p = (12 * s).toInt()
        card.setPadding(p, (10 * s).toInt(), p, (10 * s).toInt())
        val bg = GradientDrawable()
        bg.cornerRadius = 12 * s
        bg.setColor((RED and 0x00FFFFFF) or 0x22000000)
        bg.setStroke(Math.max(1, (1.5f * s).toInt()), (RED and 0x00FFFFFF) or 0x99000000.toInt())
        card.background = bg
        val t = tv("Cuidado con las estafas", 14f, RED, true)
        card.addView(t)
        val m = tv("StradaOS es gratis y no se vende. stradaos.com y páginas parecidas no son nuestras: no pagues ni descargues nada de ahí. Las únicas fuentes oficiales son:", 13f, TEXT, false)
        m.isSingleLine = false
        m.setPadding(0, (4 * s).toInt(), 0, 0)
        card.addView(m)
        val links = tv(Updates.REPO_URL.replace("https://", "") + "\n" + Updates.SITE_URL.replace("https://", "").replace(Regex("/$"), ""), 13f, TEXT, true)
        links.isSingleLine = false
        links.setPadding(0, (4 * s).toInt(), 0, 0)
        card.addView(links)
        val f = tv("Si algún día hay una página nueva, lo anunciaremos aquí y donde siempre hemos promocionado StradaOS.", 12f, MUTED, false)
        f.isSingleLine = false
        f.setPadding(0, (4 * s).toInt(), 0, 0)
        card.addView(f)
        val lp = LinearLayout.LayoutParams(-1, -2)
        lp.topMargin = (10 * s).toInt()
        card.layoutParams = lp
        return card
    }

    /** Descarga el APK y abre el instalador; si esta pantalla no puede conectarse, muestra el código QR. */
    private fun downloadUpdate(r: Updates.Release) {
        if (Canal.PLAY || !unknownSourcesOk()) return   // en Play actualiza la tienda
        val pd = ProgressDialogLite("Descargando StradaOS " + r.version + "…")
        Thread(Runnable {
            var out: File? = null
            try {
                val apkUrl = r.apkUrl
                if (apkUrl == null || !apkUrl.startsWith(Updates.APK_PREFIX)) throw Exception("origen no permitido")
                val data = Net.get(apkUrl, 60000)
                val dir = getExternalFilesDir(null) ?: filesDir
                dir.mkdirs()
                val f = File(dir, "StradaOS-" + r.version + ".apk")
                val os = java.io.FileOutputStream(f)
                os.write(data)
                os.close()
                f.setReadable(true, false)
                if (!verifyApk(f)) {
                    Guard.log("Actualización rechazada: el APK descargado no es StradaOS firmado con la misma llave.")
                    f.delete()
                } else out = f
            } catch (e: Throwable) { out = null }
            val f = out
            runOnUiThread(Runnable {
                pd.dismiss()
                if (f != null) installFile(f, "StradaOS " + r.version)
                else linkDialog("Descárgala desde tu celular", "Esta pantalla no pudo descargar el archivo. Escanea el código, descarga el APK y pásalo por USB.", r.pageUrl)
            })
        }).start()
    }

    private fun enjoyDialog() {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.gravity = Gravity.CENTER_HORIZONTAL
        val pad = (22 * s).toInt()
        box.setPadding(pad, pad, pad, (6 * s).toInt())
        val logo = ImageView(this)
        logo.setImageBitmap(asset("logo.png"))
        box.addView(logo, LinearLayout.LayoutParams((64 * s).toInt(), (64 * s).toInt()))
        val t = tv("¿Disfrutando StradaOS?", 20f, TEXT, true)
        t.gravity = Gravity.CENTER
        t.setPadding(0, (14 * s).toInt(), 0, (8 * s).toInt())
        box.addView(t)
        val m = tv(if (Canal.PLAY) "Si te gusta usar StradaOS, dale una estrella en GitHub."
            else "Si te gusta usar StradaOS, dale una estrella en GitHub. Y si revivió tu pantalla, considera invitarme un café ☕", 14f, SOFT, false)
        m.isSingleLine = false
        m.gravity = Gravity.CENTER
        box.addView(m)
        val enjoy = TB(this, dlg())
            .setView(box)
            .setPositiveButton("Dar una estrella", DialogInterface.OnClickListener { _, _ ->
                prefs.edit().putBoolean("enjoy_done", true).apply()
                linkDialog("Dar una estrella ⭐", "Abre el repositorio y toca «Star». ¡Gracias!", Updates.REPO_URL)
            })
        if (!Canal.PLAY) enjoy.setNeutralButton("Donar", DialogInterface.OnClickListener { _, _ ->
            prefs.edit().putBoolean("enjoy_done", true).apply()
            linkDialog("Apoya el proyecto ☕", "StradaOS es gratis. Las donaciones ayudan a mantenerlo.", Updates.donateUrl(this))
        })
        enjoy.setNegativeButton("Más tarde", DialogInterface.OnClickListener { _, _ ->
            prefs.edit().putLong("enjoy_next", System.currentTimeMillis() + 45L * 24 * 3600 * 1000).apply()
        })
            .show()
    }

    /** Enlace con código QR: en pantallas viejas el navegador no abre GitHub, pero el celular sí. */
    private fun linkDialog(title: String, msg: String, url: String) {
        val box = LinearLayout(this)
        box.gravity = Gravity.CENTER_VERTICAL
        val pad = (20 * s).toInt()
        box.setPadding(pad, pad, pad, (6 * s).toInt())
        val qr = ImageView(this)
        qr.setImageBitmap(qrBitmap(url, (200 * s).toInt()))
        box.addView(qr, LinearLayout.LayoutParams((200 * s).toInt(), (200 * s).toInt()))
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding((20 * s).toInt(), 0, 0, 0)
        val m = tv(msg, 14f, SOFT, false)
        m.isSingleLine = false
        col.addView(m)
        val hint = tv("Escanéalo con la cámara de tu celular o entra a:", 12f, MUTED, false)
        hint.isSingleLine = false
        hint.setPadding(0, (12 * s).toInt(), 0, (4 * s).toInt())
        col.addView(hint)
        val link = tv(url.replace("https://", ""), 13f, RED, true)
        link.isSingleLine = false
        col.addView(link)
        box.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        TB(this, dlg())
            .setTitle(title)
            .setView(box)
            .setPositiveButton("Abrir aquí", DialogInterface.OnClickListener { _, _ ->
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                catch (e: Throwable) { toast("No hay navegador disponible") }
            })
            .setNegativeButton("Cerrar", null)
            .show()
    }

    // ───────────────────────── apps ─────────────────────────

    private fun loadApps() {
        apps.clear()
        val i = Intent(Intent.ACTION_MAIN)
        i.addCategory(Intent.CATEGORY_LAUNCHER)
        val pm = packageManager
        for (r in pm.queryIntentActivities(i, 0)) {
            if (packageName != r.activityInfo.packageName) apps.add(r)
        }
        val labels = HashMap<ResolveInfo, String>()
        for (r in apps) labels[r] = r.loadLabel(pm).toString()
        Collections.sort(apps, Comparator<ResolveInfo> { a, b ->
            labels[a]!!.compareTo(labels[b]!!, ignoreCase = true)
        })
    }

    private fun installed(pkg: String): Boolean {
        try {
            packageManager.getPackageInfo(pkg, 0)
            return true
        } catch (e: Exception) {
            return false
        }
    }

    private fun refreshStates() {
        val go = navSearchBtn
        if (go != null) {
            val showGo = prefs.getBoolean("map_live", true) && "internal" == prefs.getString("nav_app", null)
            go.visibility = if (showGo) View.VISIBLE else View.GONE
        }
        if (aaBtnTv == null && cpSubTv == null) return
        val aa = aaBtnTv
        if (aa != null) {   // 2.18: con «Solo CarPlay» no hay botón de Android Auto
            val nat = nativeProjectionApp()
            val aaSaved = prefs.getString("aa", null)
            val chosen = prefs.getString("conn_app", null)
            if (aaSaved != null) aa.text = labelOf(aaSaved)
            else if (chosen != null && installed(chosen)) aa.text = labelOf(chosen)
            else if (connCandidates().size > 1) aa.text = I18n.t("Toca para elegir")
            else if (nat != null) aa.text = labelOf(nat)
            else if (installed(PKG_HUR)) aa.text = "Open Headunit · USB"
            else aa.text = I18n.t("Toca para instalar")
        }
        val cpApp = carPlayApp()
        val cp = cpSubTv
        if (cp != null) cp.text = if (cpApp != null) labelOf(cpApp) else I18n.t("Pantalla o adaptador")
        updatePlayIcon()
    }

    private fun find(labelKeys: String, pkgKeys: String): ResolveInfo? {
        val pm = packageManager
        if (labelKeys.length > 0) {
            for (k in labelKeys.split("|")) {
                for (r in apps) {
                    val l = r.loadLabel(pm).toString().lowercase(ES)
                    if (if (k.length <= 2) l == k || l.startsWith("$k ") else l.contains(k)) return r
                }
            }
        }
        if (pkgKeys.length > 0) {
            for (k in pkgKeys.split("|")) {
                for (r in apps) {
                    if (r.activityInfo.packageName.lowercase(ES).contains(k)) return r
                }
            }
        }
        return null
    }

    private fun launchSaved(key: String): Boolean {
        val c = prefs.getString(key, null) ?: return false
        try {
            val cn0 = ComponentName.unflattenFromString(c)
            if (cn0 != null) markUsed(cn0.packageName)
            val i = Intent(Intent.ACTION_MAIN)
            i.addCategory(Intent.CATEGORY_LAUNCHER)
            i.component = ComponentName.unflattenFromString(c)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            startActivity(i)
            return true
        } catch (e: Exception) {
            prefs.edit().remove(key).apply()
            return false
        }
    }

    private fun launch(r: ResolveInfo) {
        val i = Intent(Intent.ACTION_MAIN)
        i.addCategory(Intent.CATEGORY_LAUNCHER)
        i.component = ComponentName(r.activityInfo.packageName, r.activityInfo.name)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            startActivity(i)
            markUsed(r.activityInfo.packageName)
        } catch (e: Exception) {
            toast("No se pudo abrir la app")
        }
    }

    // ── orden del cajón (2.22, #27): A-Z (como siempre), Z-A, usadas o instaladas recientemente, o a mano ──

    /** Anota cuándo se abrió una app desde StradaOS (para «Usadas recientemente»; se guardan las últimas 60). */
    private fun markUsed(pkg: String?) {
        if (pkg == null) return
        val m = usedApps()
        m.remove(pkg)
        m[pkg] = System.currentTimeMillis()
        val b = StringBuilder()
        val skip = Math.max(0, m.size - 60)
        var n = 0
        for (e in m.entries) {
            if (n++ < skip) continue
            if (b.length > 0) b.append('\n')
            b.append(e.key).append('\t').append(e.value)
        }
        prefs.edit().putString("app_used", b.toString()).apply()
    }

    private fun usedApps(): java.util.LinkedHashMap<String, Long> {
        val m = java.util.LinkedHashMap<String, Long>()
        for (l in prefs.getString("app_used", "").orEmpty().split("\n")) {
            val t = l.indexOf('\t')
            if (t <= 0) continue
            try { m[l.substring(0, t)] = l.substring(t + 1).toLong() } catch (ignored: Throwable) { }
        }
        return m
    }

    private fun manualOrder(): MutableList<String> {
        val out = ArrayList<String>()
        for (k in prefs.getString("apps_manual", "").orEmpty().split("\n")) if (k.length > 0) out.add(k)
        return out
    }

    private fun saveManual(list: MutableList<ResolveInfo>) {
        val b = StringBuilder()
        for (r in list) { if (b.length > 0) b.append('\n'); b.append(compKey(r)) }
        prefs.edit().putString("apps_manual", b.toString()).putString("apps_order", "manual").apply()
    }

    /** Ordena la lista del cajón (llega en A-Z). Lo que no tenga dato (nunca abierta, fuera del orden a mano) va al final en A-Z. */
    private fun sortApps(list: MutableList<ResolveInfo>) {
        val o = prefs.getString("apps_order", "az")
        if ("za" == o) { Collections.reverse(list); return }
        val key = HashMap<ResolveInfo, Long>()
        if ("used" == o) {
            val u = usedApps()
            for (r in list) { val t = u[r.activityInfo.packageName]; key[r] = if (t != null) -t else 0L }
        } else if ("installed" == o) {
            val pm = packageManager
            for (r in list) {
                var t = 0L
                try { t = pm.getPackageInfo(r.activityInfo.packageName, 0).firstInstallTime } catch (ignored: Throwable) { }
                key[r] = -t
            }
        } else if ("manual" == o) {
            val m = manualOrder()
            for (r in list) { val ix = m.indexOf(compKey(r)); key[r] = if (ix >= 0) ix.toLong() - 100000 else 0L }
        } else return
        val az = HashMap<ResolveInfo, Int>()
        for (i in list.indices) az[list[i]] = i
        Collections.sort(list, Comparator<ResolveInfo> { a, b ->
            val c = key[a]!!.compareTo(key[b]!!)
            if (c != 0) c else az[a]!!.compareTo(az[b]!!)
        })
    }

    // 2.47: con «Volver a StradaOS al tocar Inicio», abrir el launcher de fábrica desde StradaOS sí se respeta
    override fun startActivity(intent: Intent) { NotifArt.noteLaunch(intent); super.startActivity(intent) }
    override fun startActivity(intent: Intent, options: Bundle?) { NotifArt.noteLaunch(intent); super.startActivity(intent, options) }

    private fun launchPkg(pkg: String): Boolean {
        val i = packageManager.getLaunchIntentForPackage(pkg) ?: return false
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            startActivity(i)
            return true
        } catch (e: Exception) {
            return false
        }
    }

    /**
     * Ajustes del equipo. En pantallas con Android 10 o más nuevo, la marca suele traer su propia app de ajustes
     * (la que muestra su launcher) y deja los Ajustes de Android ocultos y sin adaptar. Abrir esos Ajustes ocultos
     * dejó en negro una TS10 con Android 14 (todas las apps y la cámara en negro hasta reiniciar), así que en esas
     * pantallas se abre la app de ajustes de la marca; los Ajustes de Android solo si el launcher de fábrica los
     * muestra. En Android 4–9 se mantiene como siempre.
     */
    private fun openSystemSettings() {
        val pm = packageManager
        var vendor: ResolveInfo? = null
        var best = 0
        var aospVisible = false
        for (r in apps) {
            val pkg = r.activityInfo.packageName
            if ("com.android.settings" == pkg) { aospVisible = true; continue }
            val l = r.loadLabel(pm).toString().lowercase(ES).trim()
            val pl = pkg.lowercase(ES)
            if (pl.contains("bluetooth") || l.contains("bluetooth") || l.contains("wifi") || l.contains("wi-fi")) continue
            var score = 0
            if (l == "ajustes" || l == "configuración" || l == "configuracion" || l == "settings"
                    || l == "setting" || l == "设置" || l == "car settings" || l == "carsetting"
                    || l == "ajustes del coche" || l == "ajustes del vehículo" || l == "ajustes del carro") score = 3
            else if (pl.contains("carsetting") || pl.contains("car.setting") || pl.endsWith(".settings") || pl.endsWith(".setting")) score = 2
            else if (l.startsWith("ajustes") || l.startsWith("configuraci") || l.contains("settings") || pl.contains("setting")) score = 1
            if (score > best) { best = score; vendor = r }
        }
        if (SDK >= 29) {
            val v = vendor
            if (v != null) { launch(v); return }
            if (!aospVisible) {
                toast("Elige la app de ajustes de tu pantalla")
                pickFor("settings", "Ajustes")
                return
            }
        }
        try {
            startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Throwable) {
            toast("No se pudieron abrir los ajustes")
        }
    }

    // ───────────────────────── pantalla de inicio predeterminada ─────────────────────────

    private var homeAsked = false
    private var homeFixing = false

    /** Otras pantallas de inicio instaladas (el launcher de fábrica), sin StradaOS ni la de emergencia de Ajustes. */
    private fun otherHomes(): MutableList<ResolveInfo> {
        val out = ArrayList<ResolveInfo>()
        try {
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            for (r in packageManager.queryIntentActivities(i, 0)) {
                val p = r.activityInfo.packageName
                val n = r.activityInfo.name
                if (packageName == p || p.startsWith("com.stradaos.") || n.endsWith("FallbackHome")
                        || "com.android.provision" == p || r.priority < 0) continue
                out.add(r)
            }
        } catch (ignored: Throwable) { }
        return out
    }

    /** Abre el launcher de fábrica y deja de ser la elegida «Siempre» (si hay varias, pregunta cuál). */
    private fun openFactoryLauncher() {
        val homes = otherHomes()
        if (homes.isEmpty()) { toast("No encontré otra pantalla de inicio en este equipo"); return }
        if (homes.size == 1) { goHome(homes[0]); return }
        val pm = packageManager
        val names = Array<CharSequence>(homes.size) { homes[it].loadLabel(pm).toString() }
        TB(this, dlg()).setTitle("¿Cuál es el launcher de fábrica?")
            .setItems(names, DialogInterface.OnClickListener { _, w -> goHome(homes[w]) })
            .setNegativeButton("Cancelar", null).show()
    }

    private fun goHome(r: ResolveInfo) {
        try { packageManager.clearPackagePreferredActivities(packageName) } catch (ignored: Throwable) { }
        try {
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                .setComponent(ComponentName(r.activityInfo.packageName, r.activityInfo.name))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
        } catch (e: Throwable) { toast("No se pudo abrir") }
    }

    private fun confirmDisableSelf() {
        val homes = otherHomes()
        if (homes.isEmpty()) {
            // sin otra pantalla de inicio, desactivar dejaría el equipo sin inicio
            toast("No encontré otra pantalla de inicio: StradaOS no se puede desactivar en este equipo")
            return
        }
        TB(this, dlg())
            .setTitle("¿Desactivar StradaOS?")
            .setMessage("StradaOS deja de ser la pantalla de inicio, ya no se abre al encender y vuelve el launcher de fábrica. No pide confirmaciones de Android, así que sirve aunque la pantalla haya quedado atrapada.\n\nPara volver a usarlo después: desinstálalo desde los ajustes de la pantalla e instálalo de nuevo.")
            .setPositiveButton("Desactivar", DialogInterface.OnClickListener { _, _ -> disableSelf(homes[0]) })
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /**
     * Apaga StradaOS sin ventanas del sistema: desactiva sus componentes (una app puede hacerlo con los suyos sin
     * permisos) para que Android y el firmware ya no puedan abrirlo, borra la elección «Siempre» y abre el de fábrica.
     */
    private fun disableSelf(home: ResolveInfo) {
        val pm = packageManager
        prefs.edit().putBoolean("home_guard", false).putBoolean("boot_open", false).apply()
        NotifArt.refresh()
        try { pm.clearPackagePreferredActivities(packageName) } catch (ignored: Throwable) { }
        goHome(home)
        for (c in arrayOf<Class<*>>(BootReceiver::class.java, FakeHome::class.java, Main::class.java)) {
            try {
                pm.setComponentEnabledSetting(ComponentName(this, c), PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP)
            } catch (ignored: Throwable) { }
        }
        h.postDelayed(Runnable { finish() }, 800)
    }

    private fun uninstallSelf() {
        try {
            startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:" + packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Throwable) { toast("No se pudo abrir el ajuste") }
    }

    /** true si StradaOS es la app que abre Android al encender y al tocar Inicio. */
    private fun isDefaultHome(): Boolean {
        try {
            val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val r = packageManager.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)
            return r != null && r.activityInfo != null && packageName == r.activityInfo.packageName
        } catch (e: Throwable) {
            return true
        }
    }

    /** Aviso: StradaOS no es la pantalla de inicio (por eso al encender aparece el menú de fábrica). */
    private fun askDefaultHome(after: Runnable?): Boolean {
        if (isDefaultHome()) return false
        homeAsked = true
        TB(this, dlg())
            .setTitle("StradaOS aún no es tu pantalla de inicio")
            .setMessage("Por eso al encender el carro o al tocar Inicio aparece el menú de fábrica.\n\nToca «Fijar ahora», elige StradaOS y luego «Siempre».")
            .setPositiveButton("Fijar ahora", DialogInterface.OnClickListener { _, _ -> makeDefaultHome(); after?.run() })
            .setNegativeButton("Ahora no", DialogInterface.OnClickListener { _, _ -> after?.run() })
            .setNeutralButton("No volver a preguntar", DialogInterface.OnClickListener { _, _ ->
                prefs.edit().putBoolean("home_never", true).apply(); after?.run() })
            .show()
        return true
    }

    /** Android 10+: ventana del sistema para elegir la app de inicio. Android 4–9: lista «¿Qué app usar?». */
    private fun makeDefaultHome() {
        homeFixing = true
        if (SDK >= 29) {
            try { if (Modern.requestHomeRole(this, REQ_HOME)) return } catch (ignored: Throwable) { }
        }
        toast("Elige StradaOS y toca «Siempre»")
        val pm = packageManager
        val fake = ComponentName(this, FakeHome::class.java)
        try {
            pm.setComponentEnabledSetting(fake, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP)
            startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Throwable) {
            homeFixing = false
            homeHelp()
        } finally {
            try { pm.setComponentEnabledSetting(fake, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP) } catch (ignored: Throwable) { }
        }
    }

    /** Al volver de elegir: confirma o explica cómo hacerlo a mano. */
    private fun homeResult() {
        if (!homeFixing) return
        homeFixing = false
        if (isDefaultHome()) toast("Listo: StradaOS es tu pantalla de inicio")
        else homeHelp()
    }

    private fun homeHelp() {
        TB(this, dlg())
            .setTitle("Fijar StradaOS a mano")
            .setMessage("Algunas pantallas no muestran la lista para elegir. Prueba así:\n\n1. Toca el botón Inicio (la casita) de la pantalla. Si pregunta qué app usar, elige StradaOS → Siempre.\n2. Si no pregunta: en los ajustes de la pantalla busca Aplicaciones → Aplicaciones predeterminadas → Pantalla de inicio (o «App de inicio») y elige StradaOS.\n3. Con Android 10 o más nuevo, no lo elijas desde el modo fábrica de la pantalla («Launcher», «Interfaz» o «UI»): en algunas marcas eso deja las demás apps sin poder abrirse. En Android 4 a 9 sí puedes usar esa opción.\n\nSi tu pantalla siempre vuelve a su menú de fábrica al encender, activa «Abrir StradaOS al encender» en Ajustes → Sistema.")
            .setPositiveButton("Entendido", null)
            .show()
    }

    private fun openSlot(idx: Int) {
        val key = SLOTS[idx][0]
        if (launchSaved(key)) return
        if ("settings" == key) {
            openSystemSettings()
            return
        }
        val r = find(SLOTS[idx][2], SLOTS[idx][3])
        if (r != null) {
            launch(r)
        } else {
            toast("No encontré la app de " + SLOTS[idx][1] + ". Elígela de la lista.")
            pickFor(key, SLOTS[idx][1])
        }
    }

    private fun pickFor(key: String, name: String) { pickFor(key, name, null) }

    private fun pickFor(key: String, name: String, after: Runnable?) {
        val extra = ArrayList<Array<String>>()
        extra.add(arrayOf("auto", "↺  Automático (por defecto)", "restart_alt"))
        if ("nav_app" == key) extra.add(arrayOf("internal", "★  En el mapa de StradaOS (integrada)", "navigation"))
        val pin = if ("nav_app" == key) NAV_PKGS else if ("music_app" == key) MUSIC_PKGS else null
        pickApp("¿Qué app abre «" + name + "»?", extra, pin, true, TargetCb { target ->
            if ("auto" == target) {
                prefs.edit().remove(key).apply()
                toast("Restablecido")
            } else if ("internal" == target) {
                prefs.edit().putString(key, "internal").apply()
                toast("Guardado: Navegación en el mapa")
            } else {
                val c = target.substring(4)
                prefs.edit().putString(key, c).apply()
                toast("Guardado: " + labelOf(c))
            }
            // si deja la navegación integrada, la ruta en curso se detiene (si no, el recuadro de guía quedaba en el mapa)
            if ("nav_app" == key && "internal" != prefs.getString("nav_app", null) && Nav.active != null) {
                Nav.stop(this)
                // sin esto el recuadro de guía seguía en el mapa hasta tocarlo (Andrés, Picanto 16 nov.)
                LiveMapView.headingUp = prefs.getBoolean("map_heading", false)
                updateNavHud()
                liveMap?.invalidate()
            }
            refreshStates()
            if (after != null) after.run()
            else if (settingsView != null) showSettings(settingsCat)
        })
    }

    private fun openAndroidAuto() {
        if (launchSaved("aa")) return
        val chosen = prefs.getString("conn_app", null)
        if (chosen != null && launchPkg(chosen)) return
        val c = connCandidates()
        if (chosen == null && c.size > 1) {
            chooseConnection(Runnable { openAndroidAuto() })
            return
        }
        if (c.size == 1 && launchPkg(c[0])) return
        // versión Play en Android 11+: Android no deja buscar APK en la memoria; se manda a la página de la app
        if (Canal.PLAY && Store.saf()) { hurHowTo(); return }
        val apk = findApkOnUsb("revived")
        if (apk != null && compatible(apk)) {
            installFile(apk, "Open Headunit")
            return
        }
        if (Canal.PLAY) { hurHowTo(); return }
        TB(this, dlg())
            .setTitle("Android Auto")
            .setMessage("Esta pantalla no trae Android Auto integrado.\n\nInstala la app gratuita «Open Headunit» (github.com/andreknieriem/headunit-revived): copia su APK en la memoria USB o en Download y vuelve a tocar el botón. Luego conecta el celular por cable USB.")
            .setPositiveButton("Entendido", null)
            .setNeutralButton("Elegir app", DialogInterface.OnClickListener { _, _ -> pickFor("aa", "Android Auto") })
            .show()
    }

    /** Versión Play: cómo conseguir Open Headunit (Play no deja que StradaOS instale otras apps). */
    private fun hurHowTo() {
        TB(this, dlg())
            .setTitle("Android Auto")
            .setMessage("Esta pantalla no trae Android Auto integrado.\n\nInstala la app «Open Headunit»: está en Google Play y también gratis en su página de GitHub. Luego conecta el celular por cable USB.")
            .setPositiveButton("Ver la página", DialogInterface.OnClickListener { _, _ ->
                linkDialog("Open Headunit", "Descárgala e instálala en esta pantalla.", HUR_URL)
            })
            .setNegativeButton("Entendido", null)
            .setNeutralButton("Elegir app", DialogInterface.OnClickListener { _, _ -> pickFor("aa", "Android Auto") })
            .show()
    }

    // ── método de conexión del celular (lo elige el usuario) ──

    /** Apps de esta pantalla que pueden conectar el celular, en orden sugerido. */
    private fun connCandidates(): MutableList<String> {
        val out = ArrayList<String>()
        if (installed(PKG_HUR)) out.add(PKG_HUR)
        val nat = nativeProjectionApp()
        if (nat != null && !out.contains(nat)) out.add(nat)
        for (p in CARPLAY_PKGS) if (installed(p) && !out.contains(p)) out.add(p)
        for (p in USB_HOGS) if (installed(p) && !out.contains(p)) out.add(p)
        return out
    }

    private fun connDescription(pkg: String): String {
        if (PKG_HUR == pkg) return "Android Auto por cable USB (necesita la app Android Auto en el celular)"
        if (pkg.startsWith("net.easyconn") || pkg.startsWith("com.carbit")) return "Espejo de pantalla (necesita la app CarbitLink en el celular)"
        return "Android Auto / CarPlay integrados en la pantalla"
    }

    private fun chooseConnection(after: Runnable?) {
        val c = connCandidates()
        val items = ArrayList<CharSequence>()
        for (p in c) items.add(labelOf(p) + "\n" + connDescription(p))
        items.add("Otra app…")
        TB(this, dlg())
            .setTitle("¿Cómo quieres conectar tu celular?")
            .setItems(items.toTypedArray(), DialogInterface.OnClickListener { _, w ->
                if (w == c.size) { pickFor("aa", "Android Auto"); return@OnClickListener }
                prefs.edit().putString("conn_app", c[w]).remove("aa").apply()
                usbWarned = false
                toast("Conexión: " + labelOf(c[w]) + ". Cámbiala dejando presionado el botón.")
                refreshStates()
                if (settingsView != null) showSettings(settingsCat)
                if (!USB_HOG_SET.contains(c[w])) guardUsb()
                after?.run()
            })
            .setNegativeButton("Cancelar", null)
            .show()
    }


    private fun openBrowser() {
        if (launchSaved("web")) return
        for (p in arrayOf("org.mozilla.firefox", "org.mozilla.fennec_fdroid", "com.opera.mini.native",
                "com.opera.browser", PKG_WEB)) {
            if (launchPkg(p)) return
        }
        // versión Play en Android 11+: Android no deja buscar APK en la memoria (se sigue con el navegador de fábrica)
        val apk = if (Canal.PLAY && Store.saf()) null else findApkOnUsb("firefox", "navegador", "browser", "opera")
        if (apk != null && compatible(apk)) {
            installFile(apk, "el navegador")
            return
        }
        if (apk != null) toast("«" + apk.name + "» necesita un Android más nuevo que el de esta pantalla. Abro el navegador de fábrica.")
        if (launchPkg("com.android.browser")) return
        val r = find("navegador|browser|internet", "browser")
        if (r != null) { launch(r); return }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("http://www.google.com"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            toast("No encontré un navegador. Déjalo presionado para elegir uno.")
        }
    }

    /** true si el APK se puede instalar en esta versión de Android. */
    private fun compatible(apk: File): Boolean {
        try {
            return packageManager.getPackageArchiveInfo(apk.absolutePath, 0) != null
        } catch (e: Throwable) {
            return true
        }
    }

    private fun unknownSourcesOk(): Boolean {
        if (SDK >= 26) {
            try {
                if (Modern.canInstall(this)) return true
                toast("Permite «Instalar apps desconocidas» para StradaOS y vuelve a tocar.")
                return false
            } catch (e: Throwable) { return true }
        }
        try {
            if (Settings.Secure.getInt(contentResolver, Settings.Secure.INSTALL_NON_MARKET_APPS) == 1) return true
        } catch (e: Exception) {
            return true // si no se puede leer, deja que el instalador decida
        }
        toast("Activa «Orígenes desconocidos» y vuelve a tocar.")
        try {
            startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (ignored: Exception) { }
        return false
    }

    private fun installFromAsset(asset: String, name: String) {
        if (installing || !unknownSourcesOk()) return
        installing = true
        toast("Preparando " + name + "…")
        Thread(Runnable {
            var out: File? = null
            try {
                val dir = getExternalFilesDir(null) ?: filesDir
                dir.mkdirs()
                val f = File(dir, File(asset).name)
                out = f
                val ins = assets.open(asset)
                val os: OutputStream = FileOutputStream(f)
                val buf = ByteArray(65536)
                var n = ins.read(buf)
                while (n > 0) {
                    os.write(buf, 0, n)
                    n = ins.read(buf)
                }
                os.close()
                ins.close()
                f.setReadable(true, false)
                dir.setExecutable(true, false)
            } catch (e: Exception) {
                out = null
            }
            val f = out
            runOnUiThread(Runnable {
                installing = false
                if (f == null) toast("No se pudo preparar " + name)
                else installFile(f, name)
            })
        }).start()
    }

    /**
     * true si el APK es StradaOS (mismo paquete) y, cuando el equipo deja leer la firma, está firmado con la misma
     * llave que la app instalada. Si la firma no se puede leer, Android igual exige la misma llave para actualizar
     * un paquete ya instalado, así que basta con que el paquete coincida.
     */
    fun verifyApk(f: File): Boolean {
        try {
            val pm = packageManager
            val a = pm.getPackageArchiveInfo(f.absolutePath, PackageManager.GET_SIGNATURES)
            if (a == null || packageName != a.packageName) return false
            val aSig = a.signatures
            if (aSig == null || aSig.isEmpty()) return true
            val me = pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            val meSig = me.signatures
            if (meSig == null || meSig.isEmpty()) return true
            val mine = HashSet<String>()
            for (sg in meSig) mine.add(sg.toCharsString())
            val theirs = HashSet<String>()
            for (sg in aSig) theirs.add(sg.toCharsString())
            return mine == theirs
        } catch (e: Throwable) {
            return false
        }
    }

    private fun installFile(f: File, name: String) {
        if (Canal.PLAY) {   // Play no deja que la app instale otras apps: se instala con el administrador de archivos
            TB(this, dlg()).setTitle(name)
                .setMessage(I18n.t("Para instalarlo, abre «{}» con el administrador de archivos de la pantalla.").replace("{}", f.absolutePath))
                .setPositiveButton("OK", null).show()
        } else {
        if (!unknownSourcesOk()) return
        try {
            val i = Intent(Intent.ACTION_VIEW)
            if (SDK >= 24) {
                i.setDataAndType(ApkProvider.share(f), "application/vnd.android.package-archive")
                i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } else {
                i.setDataAndType(Uri.fromFile(f), "application/vnd.android.package-archive")
            }
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
        } catch (e: Exception) {
            toast("No se pudo abrir el instalador para " + name)
        }
        }
    }

    private fun findApkOnUsb(vararg keys: String): File? {
        val roots = arrayOf("/storage", "/mnt", "/mnt/media_rw", "/mnt/usb_storage", "/udisk", "/sdcard")
        val dl = File(android.os.Environment.getExternalStorageDirectory(), "Download")
        val hit0 = scanDir(dl, keys, 0)
        if (hit0 != null) return hit0
        for (r in roots) {
            val vols = File(r).listFiles() ?: continue
            for (v in vols) {
                val hit = scanDir(v, keys, 2)
                if (hit != null) return hit
            }
        }
        return null
    }

    private fun scanDir(dir: File?, keys: Array<out String>, depth: Int): File? {
        if (depth < 0 || dir == null || !dir.isDirectory) return null
        val fs = dir.listFiles() ?: return null
        for (f in fs) {
            val n = f.name.lowercase(ES)
            if (f.isFile && n.endsWith(".apk")) {
                for (k in keys) if (n.contains(k)) return f
            }
        }
        for (f in fs) {
            if (f.isDirectory && !f.name.startsWith(".") && "Android" != f.name) {
                val hit = scanDir(f, keys, depth - 1)
                if (hit != null) return hit
            }
        }
        return null
    }

    // ───────────────────────── cajón de apps ─────────────────────────

    private fun openDrawer() {
        val keep = s
        s = uiS
        try { openDrawer0() } finally { s = keep }
    }

    private fun openDrawer0() {
        if (drawer != null) return
        loadApps()
        val dr = FrameLayout(this)
        drawer = dr
        dr.setBackgroundColor((BG and 0x00FFFFFF) or 0xF5000000.toInt())
        dr.isClickable = true

        val title = tv("Aplicaciones  ·  Android " + android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + ")", 18f, TEXT, true)
        val tlp = FrameLayout.LayoutParams(-2, -2)
        tlp.leftMargin = (28 * s).toInt()
        tlp.topMargin = (20 * s).toInt()
        dr.addView(title, tlp)

        // Apps ocultas (issue #6): no se muestran aquí, pero siguen instaladas y se pueden elegir para los botones.
        val hidden = hiddenApps()
        val shown = ArrayList<ResolveInfo>()
        for (r in apps) if (!hidden.contains(compKey(r))) shown.add(r)
        val nHidden = apps.size - shown.size
        sortApps(shown)

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        bar.gravity = Gravity.CENTER_VERTICAL
        val oi = indexOfMax(APP_ORDERS, prefs.getString("apps_order", "az"))
        val ord = tv(I18n.t("Orden") + ": " + I18n.t(APP_ORDER_NAMES[oi]), 15f, SOFT, false)
        ord.gravity = Gravity.CENTER
        ord.background = round(BTN, 18f)
        ord.setPadding((16 * s).toInt(), (8 * s).toInt(), (16 * s).toInt(), (8 * s).toInt())
        val olp = LinearLayout.LayoutParams(-2, -2)
        olp.rightMargin = (10 * s).toInt()
        bar.addView(ord, olp)
        ord.setOnClickListener {
            val tr = Array<CharSequence>(APP_ORDER_NAMES.size) { I18n.t(APP_ORDER_NAMES[it]) }
            TB(this, dlg()).raw()
                .setTitle(I18n.t("Orden de las apps"))
                .setSingleChoiceItems(tr, oi, DialogInterface.OnClickListener { d, w ->
                    d.dismiss()
                    if (w == 4 && manualOrder().isEmpty()) {
                        saveManual(shown)   // arranca del orden que se ve
                        toast("Deja presionada una app y elige «Mover» para cambiarla de lugar")
                    }
                    prefs.edit().putString("apps_order", APP_ORDERS[w]).apply()
                    closeDrawer(); openDrawer()
                })
                .show()
        }
        if (nHidden > 0) {
            val hid = tv(I18n.t("Ocultas: " + nHidden), 15f, SOFT, false)
            hid.gravity = Gravity.CENTER
            hid.background = round(BTN, 18f)
            hid.setPadding((16 * s).toInt(), (8 * s).toInt(), (16 * s).toInt(), (8 * s).toInt())
            val hlp = LinearLayout.LayoutParams(-2, -2)
            hlp.rightMargin = (10 * s).toInt()
            bar.addView(hid, hlp)
            hid.setOnClickListener { manageHidden(Runnable { closeDrawer(); openDrawer() }) }
        }
        val close = tv("Cerrar  ✕", 15f, SOFT, false)
        close.gravity = Gravity.CENTER
        close.background = round(BTN, 18f)
        close.setPadding((16 * s).toInt(), (8 * s).toInt(), (16 * s).toInt(), (8 * s).toInt())
        bar.addView(close, LinearLayout.LayoutParams(-2, -2))
        val clp = FrameLayout.LayoutParams(-2, -2)
        clp.gravity = Gravity.TOP or Gravity.RIGHT
        clp.rightMargin = (24 * s).toInt()
        clp.topMargin = (16 * s).toInt()
        dr.addView(bar, clp)
        close.setOnClickListener { closeDrawer() }

        val pm = packageManager
        val grid = GridView(this)
        grid.numColumns = if (vertical) 4 else 6
        grid.verticalSpacing = (18 * s).toInt()
        grid.selector = ColorDrawable(Color.TRANSPARENT)
        grid.adapter = object : BaseAdapter() {
            override fun getCount(): Int = shown.size
            override fun getItem(p: Int): Any? = shown[p]
            override fun getItemId(p: Int): Long = p.toLong()
            override fun getView(p: Int, cv: View?, parent: ViewGroup?): View {
                val cell: LinearLayout
                val im: ImageView
                val lb: TextView
                if (cv == null) {
                    val keep = s
                    s = uiS   // las celdas se crean después de abrir el cajón: mismo tamaño que el resto del cajón
                    cell = LinearLayout(this@Main)
                    cell.orientation = LinearLayout.VERTICAL
                    cell.gravity = Gravity.CENTER_HORIZONTAL
                    cell.setPadding(0, (6 * s).toInt(), 0, (6 * s).toInt())
                    im = ImageView(this@Main)
                    cell.addView(im, LinearLayout.LayoutParams((56 * s).toInt(), (56 * s).toInt()))
                    lb = tv("", 13f, SOFT, false)
                    lb.gravity = Gravity.CENTER
                    lb.setPadding((4 * s).toInt(), (8 * s).toInt(), (4 * s).toInt(), 0)
                    cell.addView(lb, LinearLayout.LayoutParams(-1, -2))
                    s = keep
                } else {
                    cell = cv as LinearLayout
                    im = cell.getChildAt(0) as ImageView
                    lb = cell.getChildAt(1) as TextView
                }
                val r = shown[p]
                val d = iconOf(r)
                im.setImageDrawable(d)
                lb.text = r.loadLabel(pm)
                return cell
            }
        }
        val moving = arrayOfNulls<ResolveInfo>(1)
        val titleTv = title
        grid.setOnItemClickListener { _, _, p, _ ->
            if (moving[0] != null) {
                // modo «Mover»: la app elegida pasa al lugar tocado
                val m = moving[0]
                moving[0] = null
                shown.remove(m)
                shown.add(Math.min(p, shown.size), m!!)
                saveManual(shown)
                closeDrawer(); openDrawer()
                return@setOnItemClickListener
            }
            launch(shown[p])
        }
        // Dejar presionada una app: ocultarla del cajón, abrir su información en Android o cambiarle el ícono.
        grid.setOnItemLongClickListener { _, _, p, _ ->
            val r = shown[p]
            TB(this, dlg())
                .setTitle(r.loadLabel(pm).toString())
                .setItems(arrayOf<CharSequence>("Ocultar del cajón", "Desinstalar", "Información de la app", "Mover", "Editar ícono"), DialogInterface.OnClickListener { _, w ->
                    if (w == 4) { editIcon(r); return@OnClickListener }
                    if (w == 3) {
                        moving[0] = r
                        titleTv.text = I18n.t("Toca el lugar donde quieres poner «" + r.loadLabel(pm) + "»")
                        titleTv.setTextColor(RED)
                        return@OnClickListener
                    }
                    if (w == 0) {
                        val h = hiddenApps()
                        h.add(compKey(r))
                        saveHidden(h)
                        toast("Oculta. Para volver a verla: Ajustes → Accesos y apps → Apps ocultas")
                        closeDrawer()
                        openDrawer()
                    } else if (w == 1) {
                        // Android pide confirmar; las apps del sistema no se pueden quitar (Android lo avisa)
                        try {
                            startActivity(Intent(Intent.ACTION_DELETE, Uri.parse("package:" + r.activityInfo.packageName))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            closeDrawer()
                        } catch (e: Throwable) { toast("No se pudo abrir el ajuste") }
                    } else {
                        try {
                            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:" + r.activityInfo.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (e: Throwable) { toast("No se pudo abrir el ajuste") }
                    }
                })
                .setNegativeButton("Cancelar", null)
                .show()
            true
        }
        val glp = FrameLayout.LayoutParams(-1, -1)
        glp.topMargin = (76 * s).toInt()
        glp.leftMargin = (16 * s).toInt()
        glp.rightMargin = (16 * s).toInt()
        dr.addView(grid, glp)

        root!!.addView(dr, FrameLayout.LayoutParams(-1, -1))
    }

    // ── apps ocultas del cajón ──

    private fun hiddenApps(): HashSet<String> {
        val out = HashSet<String>()
        for (k in prefs.getString("hidden_apps", "").orEmpty().split("\n")) if (k.length > 0) out.add(k)
        return out
    }

    private fun saveHidden(set: MutableSet<String>) {
        val b = StringBuilder()
        for (k in set) { if (b.length > 0) b.append('\n'); b.append(k) }
        prefs.edit().putString("hidden_apps", b.toString()).apply()
    }

    /** Lista de todas las apps con casillas y buscador para elegir cuáles se ocultan del cajón. */
    private fun manageHidden(after: Runnable?) {
        val keep = s
        s = uiS
        try { manageHidden0(after) } finally { s = keep }
    }

    private fun manageHidden0(after: Runnable?) {
        loadApps()
        val pm = packageManager
        val sel = hiddenApps()
        val labels = HashMap<ResolveInfo, String>()
        for (r in apps) labels[r] = r.loadLabel(pm).toString()
        // primero las que ya están ocultas, luego el resto (ya vienen en orden alfabético)
        val all = ArrayList<ResolveInfo>()
        for (r in apps) if (sel.contains(compKey(r))) all.add(r)
        for (r in apps) if (!sel.contains(compKey(r))) all.add(r)
        val view = ArrayList<ResolveInfo>(all)
        val icons = HashMap<String, Drawable>()
        val fg = if (LIGHT) 0xFF1A1A1A.toInt() else Color.WHITE

        val ad = object : BaseAdapter() {
            override fun getCount(): Int = view.size
            override fun getItem(p: Int): Any? = view[p]
            override fun getItemId(p: Int): Long = p.toLong()
            override fun getView(p: Int, cv: View?, parent: ViewGroup?): View {
                val keep = s
                s = uiS
                try { return row(p) } finally { s = keep }
            }
            private fun row(p: Int): View {
                val r = view[p]
                val k = compKey(r)
                val row = LinearLayout(this@Main)
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding((8 * s).toInt(), (8 * s).toInt(), (8 * s).toInt(), (8 * s).toInt())
                var d = icons[k]
                if (d == null) { try { d = iconOf(r) } catch (e: Throwable) { d = null }; if (d != null) icons[k] = d }
                val iv = ImageView(this@Main)
                iv.setImageDrawable(d)
                iv.scaleType = ImageView.ScaleType.FIT_CENTER
                row.addView(iv, LinearLayout.LayoutParams((34 * s).toInt(), (34 * s).toInt()))
                val t = TextView(this@Main)
                t.text = labels[r]
                t.setTextColor(fg)
                t.setTextSize(TypedValue.COMPLEX_UNIT_PX, 17 * s)
                t.isSingleLine = true
                t.setPadding((14 * s).toInt(), 0, (8 * s).toInt(), 0)
                row.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                val cb = android.widget.CheckBox(this@Main)
                cb.isChecked = sel.contains(k)
                cb.isClickable = false
                cb.isFocusable = false
                row.addView(cb, LinearLayout.LayoutParams(-2, -2))
                return row
            }
        }

        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        val pad = (16 * s).toInt()
        box.setPadding(pad, pad / 2, pad, 0)
        val q = field()
        q.isSingleLine = true
        q.hint = I18n.t("Buscar app")
        box.addView(q, LinearLayout.LayoutParams(-1, -2))
        val lv = android.widget.ListView(this)
        lv.adapter = ad
        lv.setOnItemClickListener { _, _, p, _ ->
            val k = compKey(view[p])
            if (!sel.remove(k)) sel.add(k)
            ad.notifyDataSetChanged()
        }
        box.addView(lv, LinearLayout.LayoutParams(-1, (250 * s).toInt()))
        q.addTextChangedListener(object : android.text.TextWatcher {
            override fun beforeTextChanged(c: CharSequence?, a: Int, b: Int, d: Int) { }
            override fun onTextChanged(c: CharSequence?, a: Int, b: Int, d: Int) { }
            override fun afterTextChanged(e: android.text.Editable?) {
                val f = e.toString().trim().lowercase(I18n.loc)
                view.clear()
                for (r in all) if (f.length == 0 || labels[r]!!.lowercase(I18n.loc).contains(f)) view.add(r)
                ad.notifyDataSetChanged()
            }
        })

        TB(this, dlg())
            .setTitle("Apps ocultas en el cajón")
            .setView(box)
            .setPositiveButton("Guardar", DialogInterface.OnClickListener { _, _ ->
                // conserva las ocultas que ya no están instaladas (si se reinstalan, siguen ocultas)
                saveHidden(sel)
                toast(if (sel.isEmpty()) I18n.t("Se muestran todas las apps") else I18n.t("Apps ocultas: " + sel.size))
                after?.run()
            })
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun closeDrawer() {
        val dr = drawer
        if (dr != null) {
            root?.removeView(dr)
            drawer = null
        }
    }

    // ── ícono propio de una app (cajón → dejar presionada → «Editar ícono») ──
    // El mismo para los dos temas o uno para el claro y otro para el oscuro. Se ve en el cajón y en los botones que
    // abren esa app. Ver AppIcons.

    fun interface ImageCb {
        fun on(o: CarPhoto.Opener)
    }

    fun interface BmpCb {
        fun on(b: Bitmap?)
    }

    /** Quien espera la imagen que devuelve la galería (el editor de íconos); null = nadie. */
    private var iconWait: ImageCb? = null

    private fun editIcon(r: ResolveInfo) {
        val keep = s
        s = uiS
        try { editIcon0(r) } finally { s = keep }
    }

    private fun editIcon0(r: ResolveInfo) {
        val key = AppIcons.key(r.activityInfo.packageName, r.activityInfo.name)!!
        val stock = stockIcon(r)
        // lo que se va a guardar: [0] = tema claro, [1] = tema oscuro; null = el ícono de siempre
        val img = arrayOf(AppIcons.get(this, key, true), AppIcons.get(this, key, false))
        val same = booleanArrayOf(!AppIcons.separate(this, key))
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding((24 * s).toInt(), (4 * s).toInt(), (24 * s).toInt(), 0)
        val draw = arrayOfNulls<Runnable>(1)
        draw[0] = Runnable {
            val keep = s
            s = uiS   // se vuelve a dibujar al tocar: mismo tamaño que el resto del cajón
            try { iconEditorView(box, stock, img, same, draw[0]!!) } finally { s = keep }
        }
        draw[0]!!.run()
        val b = TB(this, dlg()).raw()
        b.setTitle(I18n.t("Editar ícono") + "  ·  " + r.loadLabel(packageManager))
            .setView(box)
            .setPositiveButton(I18n.t("Guardar"), DialogInterface.OnClickListener { _, _ ->
                // 2.41: «Uno para cada tema» sin ninguna imagen elegida no guarda nada (los dos quedan con el de siempre)
                // y al volver a abrir sale «El mismo en los dos temas»; se avisa para que no parezca que se perdió
                if (img[0] == null && img[1] == null && !AppIcons.has(this, key)) {
                    toast("No elegiste ninguna imagen: el ícono queda como estaba. Toca Claro u Oscuro para elegir una")
                    return@OnClickListener
                }
                saveIcon(key, same[0], img[0], img[1])
            })
            .setNegativeButton(I18n.t("Cancelar"), null)
        if (AppIcons.has(this, key)) b.setNeutralButton(I18n.t("Restablecer"), DialogInterface.OnClickListener { _, _ -> saveIcon(key, true, null, null) })
        b.show()
    }

    /** Contenido del editor: «el mismo / uno para cada tema» y cómo se ve el ícono sobre cada tema. */
    private fun iconEditorView(box: LinearLayout, stock: Drawable?, img: Array<Bitmap?>, same: BooleanArray, redraw: Runnable) {
        box.removeAllViews()
        val seg = LinearLayout(this)
        seg.background = round(BTN, 18f)
        val p = (3 * s).toInt()
        seg.setPadding(p, p, p, p)
        val opts = arrayOf("El mismo en los dos temas", "Uno para cada tema")
        for (i in 0 until 2) {
            val one = i == 0
            val sel = one == same[0]
            val o = tv(opts[i], 14f, if (sel) Color.WHITE else SOFT, sel)
            o.gravity = Gravity.CENTER
            o.setPadding((10 * s).toInt(), (9 * s).toInt(), (10 * s).toInt(), (9 * s).toInt())
            if (sel) o.background = round(RED, 15f)
            o.setOnClickListener {
                if (one == same[0]) return@setOnClickListener
                same[0] = one
                if (one) {
                    // un solo ícono: el que se ve ahora (o, si ese es el de siempre, el del otro tema)
                    val now = if (LIGHT) 0 else 1
                    val keep = if (img[now] != null) img[now] else img[1 - now]
                    img[0] = keep
                    img[1] = keep
                }
                redraw.run()
            }
            seg.addView(o, LinearLayout.LayoutParams(0, -2, 1f))
        }
        box.addView(seg, LinearLayout.LayoutParams(-1, -2))

        // vista previa sobre el fondo de cada tema; tocarla elige la imagen
        val row = LinearLayout(this)
        for (i in 0 until 2) {
            val t = i
            val light = t == 0
            val col = LinearLayout(this)
            col.orientation = LinearLayout.VERTICAL
            col.gravity = Gravity.CENTER_HORIZONTAL
            col.setPadding(0, (14 * s).toInt(), 0, (12 * s).toInt())
            col.background = round(if (light) 0xFFE9ECF1.toInt() else 0xFF15171C.toInt(), 16f)   // el fondo de los temas claro y oscuro
            val iv = ImageView(this)
            iv.scaleType = ImageView.ScaleType.FIT_CENTER
            if (img[t] != null) iv.setImageBitmap(img[t])
            else {
                var sd = stock   // una copia para cada vista previa (un Drawable no se comparte entre dos vistas)
                val cs = sd?.constantState
                if (sd != null && cs != null) sd = cs.newDrawable()
                iv.setImageDrawable(sd)
            }
            col.addView(iv, LinearLayout.LayoutParams((64 * s).toInt(), (64 * s).toInt()))
            val cap = tv(if (light) "Claro" else "Oscuro", 14f, if (light) 0xFF3A404C.toInt() else 0xFFC5C8CE.toInt(), false)
            cap.gravity = Gravity.CENTER
            cap.setPadding(0, (10 * s).toInt(), 0, 0)
            col.addView(cap, LinearLayout.LayoutParams(-1, -2))
            col.setOnClickListener {
                val title = if (same[0]) "Ícono para los dos temas" else if (t == 0) "Ícono para el tema claro" else "Ícono para el tema oscuro"
                iconSource(title, img[t] != null, BmpCb { b ->
                    if (same[0]) { img[0] = b; img[1] = b } else img[t] = b   // null = el ícono de siempre
                    redraw.run()
                })
            }
            val lp = LinearLayout.LayoutParams(0, -2, 1f)
            if (i == 0) lp.rightMargin = (12 * s).toInt()
            row.addView(col, lp)
        }
        val rlp = LinearLayout.LayoutParams(-1, -2)
        rlp.topMargin = (14 * s).toInt()
        box.addView(row, rlp)
        val hint = tv("Toca un ícono para cambiarlo. Mejor una imagen PNG cuadrada con fondo transparente", 13f, MUTED, false)
        hint.isSingleLine = false
        hint.ellipsize = null
        hint.setLineSpacing(0f, 1.15f)
        hint.setPadding(0, (12 * s).toInt(), 0, (4 * s).toInt())
        box.addView(hint, LinearLayout.LayoutParams(-1, -2))
    }

    /** De dónde sale la imagen: la memoria o una USB, la galería o el ícono de siempre (b = null). */
    private fun iconSource(title: String, hasOwn: Boolean, cb: BmpCb) {
        val items: Array<CharSequence> = if (hasOwn) arrayOf("Memoria / USB", "Galería", "Ícono original") else arrayOf("Memoria / USB", "Galería")
        TB(this, dlg())
            .setTitle(title)
            .setItems(items, DialogInterface.OnClickListener { _, w ->
                val read = ImageCb { o -> readIcon(o, cb) }
                if (w == 2) cb.on(null)
                else if (w == 0) browseIconFiles(read)
                else {
                    try {
                        val i = Intent(Intent.ACTION_GET_CONTENT)
                        i.type = "image/*"
                        iconWait = read
                        startActivityForResult(Intent.createChooser(i, I18n.t("Elige la imagen")), REQ_ICON)
                    } catch (e: Throwable) { iconWait = null; browseIconFiles(read) }
                }
            })
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** Abre la imagen en segundo plano y la deja cuadrada, del tamaño de un ícono. */
    private fun readIcon(o: CarPhoto.Opener, cb: BmpCb) {
        val pd = ProgressDialogLite("Abriendo la imagen…")
        Thread(Runnable {
            var b: Bitmap? = null
            try {
                val src = CarPhoto.decode(o)
                b = AppIcons.fit(src)
                src.recycle()
            } catch (e: Throwable) { Guard.log("Ícono propio: " + e) }
            val fb = b
            runOnUiThread(Runnable {
                pd.dismiss()
                if (fb == null) toast("No se pudo abrir la imagen")
                else cb.on(fb)
            })
        }).start()
    }

    /** Las imágenes de la memoria y de las USB con su miniatura (también las pequeñas: un ícono pesa poco). */
    private fun browseIconFiles(cb: ImageCb) {
        if (Canal.PLAY && Store.saf()) { pickImageDocument(REQ_ICON, cb); return }
        findImages(0, "Buscando imágenes…", FilesCb { found ->
            if (found.isEmpty()) { toast("No encontré imágenes (.png/.jpg). Cópialas a la memoria USB o a Download."); return@FilesCb }
            val keep = s
            s = uiS
            try { imageList(found, cb) } finally { s = keep }
        })
    }

    private fun imageList(found: List<File>, cb: ImageCb) {
        val list = ArrayList<File>(found.subList(0, Math.min(found.size, 120)))
        val thumbs = HashMap<File, Bitmap>()
        val asked = HashSet<File>()
        // miniaturas de a una en segundo plano: una foto grande tarda y la lista no se traba
        val work = java.util.concurrent.Executors.newSingleThreadExecutor()
        val px = (44 * s).toInt()
        val ad = object : BaseAdapter() {
            override fun getCount(): Int = list.size
            override fun getItem(p: Int): Any? = list[p]
            override fun getItemId(p: Int): Long = p.toLong()
            override fun getView(p: Int, cv: View?, parent: ViewGroup?): View {
                val keep = s
                s = uiS
                try { return row(p) } finally { s = keep }
            }
            private fun row(p: Int): View {
                val f = list[p]
                val row = LinearLayout(this@Main)
                row.gravity = Gravity.CENTER_VERTICAL
                row.setPadding((24 * s).toInt(), (8 * s).toInt(), (20 * s).toInt(), (8 * s).toInt())
                val iv = ImageView(this@Main)
                iv.scaleType = ImageView.ScaleType.FIT_CENTER
                val b = thumbs[f]
                if (b != null) iv.setImageBitmap(b)
                else if (asked.add(f)) {
                    try {
                        work.execute(Runnable {
                            val t = AppIcons.thumb(f, px)
                            if (t != null) runOnUiThread(Runnable { thumbs[f] = t; notifyDataSetChanged() })
                        })
                    } catch (ignored: Throwable) { }   // la lista ya se cerró
                }
                row.addView(iv, LinearLayout.LayoutParams(px, px))
                val txt = LinearLayout(this@Main)
                txt.orientation = LinearLayout.VERTICAL
                txt.setPadding((14 * s).toInt(), 0, 0, 0)
                val name = tv("", 16f, TEXT, false)
                name.text = f.name   // nombres de archivo: no se traducen
                txt.addView(name)
                val where = tv("", 12f, MUTED, false)
                val pf = f.parentFile
                where.text = if (pf != null) pf.name else ""
                where.setPadding(0, (4 * s).toInt(), 0, 0)
                txt.addView(where)
                row.addView(txt, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                return row
            }
        }
        val d = TB(this, dlg())
            .setTitle("Elige la imagen")
            .setAdapter(ad, DialogInterface.OnClickListener { _, w ->
                val f = list[w]
                cb.on(CarPhoto.Opener { java.io.FileInputStream(f) })
            })
            .setNegativeButton("Cancelar", null)
            .show()
        d.setOnDismissListener(DialogInterface.OnDismissListener { work.shutdownNow() })
    }

    /** Apps del cajón sin StradaOS (para los ganchos de prueba de íconos). */
    private fun iconTestApps(): MutableList<ResolveInfo> {
        val i = Intent(Intent.ACTION_MAIN)
        i.addCategory(Intent.CATEGORY_LAUNCHER)
        val out = ArrayList<ResolveInfo>()
        for (r in packageManager.queryIntentActivities(i, 0))
            if (!r.activityInfo.packageName.startsWith("com.stradaos.launcher")) out.add(r)
        Collections.sort(out, Comparator<ResolveInfo> { a, b -> a.activityInfo.packageName.compareTo(b.activityInfo.packageName) })
        return out
    }

    /**
     * Gancho de prueba «icono-demo:1»: ícono propio (claro = cuadro rojo, oscuro = cuadro azul, con la inicial) a todas
     * las apps del cajón, así la regresión los ve en el cajón y en la barra; «icono-demo:0» los quita.
     */
    private fun iconDemo(on: Boolean) {
        for (r in iconTestApps()) {
            val key = AppIcons.key(r.activityInfo.packageName, r.activityInfo.name)!!
            if (!on) { saveIconQuiet(key, true, null, null); continue }
            var ch = r.loadLabel(packageManager).toString()
            ch = if (ch.length > 0) ch.substring(0, 1).uppercase(ES) else "?"
            saveIconQuiet(key, false, demoIcon(0xFFE53935.toInt(), ch), demoIcon(0xFF1E88E5.toInt(), ch))
        }
        prefs.edit().putLong("app_icons_at", System.currentTimeMillis()).apply()
        val open = drawer != null
        rebuild()
        if (open) openDrawer()
    }

    private fun saveIconQuiet(key: String, same: Boolean, light: Bitmap?, dark: Bitmap?) {
        try { AppIcons.save(this, key, same, light, if (same) null else dark) }
        catch (e: Throwable) { Guard.log("Ícono de prueba: " + e) }
    }

    /** Guarda (o, con los dos en null, quita) el ícono propio y vuelve a dibujar el cajón y la pantalla de inicio. */
    private fun saveIcon(key: String, same: Boolean, light: Bitmap?, dark: Bitmap?) {
        try { AppIcons.save(this, key, same, light, if (same) null else dark) }
        catch (e: Throwable) { Guard.log("Guardar ícono propio: " + e); toast("No se pudo guardar el ícono") }
        prefs.edit().putLong("app_icons_at", System.currentTimeMillis()).apply()   // avisa a la copia automática
        val open = drawer != null
        rebuild()   // los botones de la barra que abren esta app
        if (open) openDrawer()
    }

    // ───────────────────────── Pantalla del celular (2.44, StradaOS Link) ─────────────────────────
    // El receptor (LinkServer) corre solo con el ajuste encendido. El panel (PhonePanel) va encima de cualquier tema,
    // del lado contrario al del vehículo, con su pestaña en el borde.

    private var ppanel: PhonePanel? = null
    /** StradaOS está a la vista (entre onResume y onPause). */
    private var resumed = false
    /** Un celular se conectó con StradaOS detrás: el panel se abre al volver al frente. */
    private var pendingPhoneOpen = false
    private var phandle: PhonePanel.Handle? = null

    private fun phoneOn(): Boolean { return prefs.getBoolean("link_on", false) }

    private fun linkName(): String {
        val car = prefs.getString("car_name", "")
        return if (car == null || car.trim().length == 0 || "Mi vehículo" == car) "StradaOS" else "StradaOS · " + car.trim()
    }

    /** Enciende, apaga o renombra el receptor según el ajuste. */
    private fun syncLink() {
        try {
            if (phoneOn()) LinkServer.start(this, linkName(), linkListener, packageName.endsWith(".debug"))
            else LinkServer.stop()
        } catch (e: Throwable) { Guard.log("Link: " + e) }
    }

    private val linkListener: LinkServer.Listener = object : LinkServer.Listener {
        override fun onLinkChanged() {
            val panel = ppanel
            panel?.refresh()
            val srv = LinkServer.get()
            val conn = srv != null && srv.state == LinkServer.CONNECTED
            phandle?.setConnected(conn)
            if (!conn) linkBtTried = false
            else if (panel != null && panel.isOpen()) linkWarn()
            // Mirage Glass (2.46): la ventana muestra el celular; si cambió de forma (se conectó, se fue o giró), el
            // inicio se rearma (no con Ajustes o el panel abiertos: se hace en el próximo aviso, llegan cada ~2 s)
            if (premium && Prem.mirage() && board != null && !isFinishing) {
                val busy = settingsView != null || (panel != null && panel.isOpen()) || mirageWallOpen()
                if (mirageShape() != mgShape && !busy) rebuild()
                else renderMirageLink()
                if (conn && resumed && !busy && mirageShowsPhone()) linkWarn()
            }
        }
        override fun onLinkConnected() {
            if (isFinishing) return
            if (!resumed) {
                // StradaOS estaba detrás (otra app abierta): se trae adelante (permiso REORDER_TASKS, como la vuelta del
                // Bluetooth de la 2.30) y el panel se abre al volver. En Android 10+ el sistema no deja traerla: queda la
                // pestaña en verde.
                pendingPhoneOpen = true
                try { (getSystemService(ACTIVITY_SERVICE) as android.app.ActivityManager).moveTaskToFront(taskId, 0) }
                catch (e: Throwable) { Guard.log("Link: moveTaskToFront " + e) }
                return
            }
            if (premium && Prem.mirage()) { linkBtAudio(); return }   // Mirage Glass: se ve solo en su ventana (onLinkChanged)
            if (settingsView != null) { toast(I18n.t("Celular conectado: ábrelo con la pestaña del borde")); return }
            if (linkBtAudio()) { pendingPhoneOpen = true; return }   // el panel se abre al volver de la app Bluetooth
            openPhonePanel()
        }
    }

    /** Ya se intentó pasar el sonido a Bluetooth en esta conexión del celular. */
    private var linkBtTried = false

    /**
     * «Pasar el sonido al Bluetooth»: apagado de fábrica (r3). En el Picanto el sonido no salía porque el celular no estaba
     * conectado por Bluetooth (Andrés tiene apagada la conexión automática), no por la fuente de audio; abrir la app un
     * instante no conecta nada. Queda para quien lo necesite; «Pasar a Bluetooth al dar play» ya cubre la fuente.
     */
    private fun linkBtOn(): Boolean { return prefs.getBoolean("link_bt_audio", false) }

    /**
     * 2.44 r2: al conectarse el celular, el sonido sale por el Bluetooth del carro solo si la app «Audio Bluetooth» de la
     * pantalla tomó la fuente de audio (en el Picanto había que abrirla a mano). Se abre un instante, como al empezar a
     * sonar por Bluetooth (2.9), y StradaOS vuelve con el panel. Una vez por conexión; true si la abrió.
     */
    private fun linkBtAudio(): Boolean {
        if (linkBtTried || !linkBtOn()) return false
        linkBtTried = true
        if (clwBt) {
            trackSource()
            if (btRouted) { BtBridge.log("Link: el sonido ya es Bluetooth"); return false }
        } else if (btMusicApp() == null) return false
        if ("Android Auto" == curSource && aaRunning()) { BtBridge.log("Link: Android Auto tiene el sonido"); return false }
        BtBridge.log("Link: celular conectado, se pasa el sonido a Bluetooth")
        return openBtAudioApp(false)
    }

    private val phost: PhonePanel.Host = object : PhonePanel.Host {
        override fun backdrop(): View? { return root }
        override fun openSettings() { showSettings(C_CONN) }
        override fun qr(text: String, size: Int): Bitmap? { return qrBitmap(text, size) }
        override fun onClosed() {
            // Mirage Glass: la ventana vuelve a tomar el video que le prestó al panel ampliado
            val ml = mgLink
            if (ml != null) { ml.setActive(true); renderMirageLink() }
        }
        override fun cover(covered: Boolean) {
            val b = board ?: return
            if (covered) b.visibility = View.INVISIBLE
            else if (settingsView == null) b.visibility = View.VISIBLE
        }
        override fun cardsOn(): Boolean { return prefs.getBoolean("link_cards", true) }
        override fun weather(): Weather.Now? { return if (prefs.getBoolean("weather_on", true)) weatherNow else null }
        override fun mph(): Boolean { return useMph() }
        override fun openWeather() { showWeatherDetail() }
        override fun slotIcon(slot: Int): Drawable? {
            val comp = prefs.getString("link_app_" + slot, null) ?: return null
            val cn = ComponentName.unflattenFromString(comp)
            return if (cn != null && installed(cn.packageName)) appIcon(comp) else null
        }
        override fun openSlot(slot: Int) {
            val comp = prefs.getString("link_app_" + slot, null) ?: return
            ppanel?.closeNow()
            launchComponent(comp)
        }
        override fun pickSlot(slot: Int) {
            pickApp(I18n.t("Acceso directo"), null, null, true, TargetCb { target ->
                if (target == null || !target.startsWith("app:")) return@TargetCb
                prefs.edit().putString("link_app_" + slot, target.substring(4)).apply()
                ppanel?.refreshCards()
            })
        }
        override fun slotMenu(slot: Int) {
            TB(this@Main, dlg())
                .setTitle(labelOf(prefs.getString("link_app_" + slot, "").orEmpty()))
                .setItems(arrayOf<CharSequence>("Cambiar la app", "Quitar el acceso"), DialogInterface.OnClickListener { _, w ->
                    if (w == 0) pickSlot(slot)
                    else { prefs.edit().remove("link_app_" + slot).apply(); ppanel?.refreshCards() }
                })
                .show()
        }
        override fun testBuild(): Boolean { return packageName.endsWith(".debug") }
    }

    /** Lado del panel del celular: el contrario al del vehículo (así nunca se cruzan). */
    private fun phoneLeft(): Boolean { return !vehicleLeft() }

    /** Índice de Ajustes dentro del inicio (para poner el panel debajo); -1 si no está. */
    private fun settingsIndex(rt: FrameLayout): Int {
        val sv = settingsView
        return if (sv != null && sv.parent === rt) rt.indexOfChild(sv) else -1
    }

    /** Pone (o quita) el panel y la pestaña del celular; van encima del tema y debajo de Ajustes. */
    private fun attachPhone() {
        val rt = root ?: return
        var wasOpen = false
        var wasBig = false
        val old = ppanel
        if (old != null) { wasOpen = old.isOpen(); wasBig = wasOpen && old.isExpanded() }
        val h0 = phandle
        if (h0 != null) { rt.removeView(h0); phandle = null }
        if (old != null) { old.closeNow(); rt.removeView(old); ppanel = null }
        if (!phoneOn() || rt.width <= 0 || s <= 0) return
        val left = phoneLeft()
        val panel = PhonePanel(this, s, rt.width / s, rt.height / s, left, phost)
        ppanel = panel
        var at = settingsIndex(rt)
        if (at >= 0) rt.addView(panel, at, FrameLayout.LayoutParams(-1, -1))
        else rt.addView(panel, FrameLayout.LayoutParams(-1, -1))
        // Mirage Glass: el celular ya tiene su ventana en el inicio (la pestaña sobraría encima de ella)
        if (prefs.getBoolean("link_handle", true) && !(premium && Prem.mirage())) {
            val hnd = PhonePanel.Handle(this, s, left, Runnable { openPhonePanel() })
            phandle = hnd
            val srv = LinkServer.get()
            hnd.setConnected(srv != null && srv.state == LinkServer.CONNECTED)
            val lp = FrameLayout.LayoutParams((26 * s).toInt(), (120 * s).toInt())
            lp.gravity = (if (left) Gravity.LEFT else Gravity.RIGHT) or Gravity.CENTER_VERTICAL
            at = settingsIndex(rt)
            if (at >= 0) rt.addView(hnd, at, lp)
            else rt.addView(hnd, lp)
        }
        if (wasOpen) { panel.open(); if (wasBig) panel.setExpanded(true) }
    }

    private fun dumpViewsAt(v: View, x: Int, y: Int, depth: Int) {
        if (v.visibility != View.VISIBLE) return
        val o = IntArray(2)
        v.getLocationOnScreen(o)
        if (x < o[0] || y < o[1] || x >= o[0] + v.width || y >= o[1] + v.height) return
        val sb = StringBuilder()
        for (i in 0 until depth) sb.append("  ")
        sb.append(v.javaClass.name.replace("com.stradaos.launcher.", "")).append(" [").append(o[0]).append(',').append(o[1])
            .append(' ').append(v.width).append('x').append(v.height).append("] a=").append(v.alpha)
            .append(" layer=").append(v.layerType).append(" tx=").append(v.translationX)
        val bg = v.background
        if (bg != null) sb.append(" bg=").append(bg.javaClass.simpleName)
        android.util.Log.i("StradaVistas", sb.toString())
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) dumpViewsAt(v.getChildAt(i), x, y, depth + 1)
        }
    }

    /** Abre el panel del celular; con el ajuste apagado lleva a Ajustes → Conexión. */
    private fun openPhonePanel() {
        if (!phoneOn()) { showSettings(C_CONN); toast(I18n.t("Enciende «Pantalla del celular» para usar StradaOS Link")); return }
        if (settingsView != null) closeSettings()
        closeDrawer()
        val vp = vpanel
        if (vp != null && vp.isOpen()) vp.closeNow()
        syncLink()
        if (ppanel == null) attachPhone()
        ppanel?.open()
        val srv = LinkServer.get()
        if (srv != null && srv.state == LinkServer.CONNECTED) linkWarn()
    }

    /**
     * 2.44 r10: la fase 1 no tapa video ni juegos en movimiento (llega con la fase 2), así que la primera vez que se ve un
     * celular conectado desde que se abrió StradaOS sale un aviso de manejo (Andrés, 2 dic.). Una vez por arranque.
     */
    private fun linkWarn() {
        if (linkWarned) return
        linkWarned = true
        h.postDelayed(Runnable {
            val panel = ppanel
            if (isFinishing || ((panel == null || !panel.isOpen()) && !mirageShowsPhone())) { linkWarned = false; return@Runnable }
            TB(this, dlg()).setTitle("Cuidado al manejar")
                .setMessage("Mientras manejas, usa la pantalla del celular solo para mapas, música y llamadas. No veas videos ni juegues: es peligroso y en muchos países está prohibido.")
                .setPositiveButton("Entendido", null).show()
        }, 600)
    }

    // ───────────────────────── Escáner OBD-II (2.26) ─────────────────────────
    // Motor del PR #42 (Jaacern). Nada cambia en las pantallas de inicio: el vehículo se ve en un panel que se despliega
    // encima de cualquier tema (VehiclePanel) y se configura en Ajustes → Tu vehículo → Escáner OBD-II.

    private var vpanel: VehiclePanel? = null
    private var vhandle: VehiclePanel.Handle? = null
    private var obdDlg: ObdDialogs? = null
    /** Subpágina de «Tu vehículo» (null = la categoría): obd, obd_conn, obd_alerts, obd_codes, obd_live, obd_ai, obd_adv. */
    private var settingsSub: String? = null
    private val obdLive = HashMap<String, TextView>()
    private var obdPageKey = ""
    private val critShown = HashSet<String>()

    private fun obdOn(): Boolean { return prefs.getBoolean("obd_on", false) }

    private fun obdDialogs(): ObdDialogs {
        var d = obdDlg
        if (d == null) {
            d = ObdDialogs(this, Runnable { obdChanged() })
            obdDlg = d
        }
        return d
    }

    /** Después de un cambio hecho en una ventana del escáner: redibuja Ajustes y el panel o la pestaña. */
    private fun obdChanged() {
        if (settingsView != null && settingsCat == C_VEHICLE) showSettings(C_VEHICLE)
        attachVehicle()
    }

    private fun vehicleLeft(): Boolean {
        val side = prefs.getString("obd_panel_side", "auto")
        return "left" == side || ("auto" == side && playerLeft)
    }

    private val vhost: VehiclePanel.Host = object : VehiclePanel.Host {
        override fun openSettings(sub: String?) { settingsSub = sub; showSettings(C_VEHICLE) }
        override fun openChart(key: String) { openObdChart(key) }
        override fun dialogs(): ObdDialogs { return obdDialogs() }
        override fun backdrop(): View? { return root }
        override fun onClosed() { }
    }

    /** Pone (o quita) el panel y la pestaña del borde según el ajuste; van encima del tema y debajo de Ajustes. */
    private fun attachVehicle() {
        val rt = root ?: return
        val old = vpanel
        val wasOpen = old != null && old.isOpen()
        val h0 = vhandle
        if (h0 != null) { rt.removeView(h0); vhandle = null }
        if (old != null) { old.closeNow(); rt.removeView(old); vpanel = null }
        if (!obdOn() || rt.width <= 0 || s <= 0) return
        val left = vehicleLeft()
        val panel = VehiclePanel(this, s, rt.width / s, rt.height / s, left, vhost)
        vpanel = panel
        var at = settingsIndex(rt)
        if (at >= 0) rt.addView(panel, at, FrameLayout.LayoutParams(-1, -1))
        else rt.addView(panel, FrameLayout.LayoutParams(-1, -1))
        if (prefs.getBoolean("obd_handle", true)) {
            val hnd = VehiclePanel.Handle(this, s, left, Runnable { openVehiclePanel() })
            vhandle = hnd
            val lp = FrameLayout.LayoutParams((26 * s).toInt(), (120 * s).toInt())
            lp.gravity = (if (left) Gravity.LEFT else Gravity.RIGHT) or Gravity.CENTER_VERTICAL
            at = settingsIndex(rt)
            if (at >= 0) rt.addView(hnd, at, lp)
            else rt.addView(hnd, lp)
        }
        if (wasOpen) panel.open()
    }

    /** Abre el panel del vehículo; con el monitor apagado lleva a sus ajustes. */
    private fun openVehiclePanel() {
        if (!obdOn()) { settingsSub = null; showSettings(C_VEHICLE); toast(I18n.t("Enciende el monitor del motor en «Escáner OBD-II»")); return }
        if (settingsView != null) closeSettings()
        closeDrawer()
        if (vpanel == null) attachVehicle()
        val p = ppanel
        if (p != null && p.isOpen()) p.closeNow()
        vpanel?.open()
    }

    private fun openObdChart(key: String) {
        try { startActivity(Intent(this, ObdActivity::class.java).putExtra("chart", key)) } catch (e: Throwable) { toast("No se pudo abrir la app") }
    }

    private fun obdStateText(): String {
        if (!Obd.running()) return I18n.t(if (prefs.contains("obd_addr")) "Apagado" else "Elige tu escáner")
        if (Obd.status == Obd.LIVE) return I18n.t("En vivo") + (if (Obd.vin != null) " · VIN " + Obd.vin else "")
        if (Obd.statusMsg.length > 0) return I18n.t(Obd.statusMsg)
        return I18n.t("Conectando…")
    }

    /** Alertas graves: abren el panel aunque se esté en otra cosa (una vez por alerta); también avisa a las ventanas. */
    private val obdWatch: Obd.Listener = object : Obd.Listener { override fun onObd() {
        obdDlg?.onObd()
        try { odoFromObd() } catch (ignored: Throwable) { }
        if (speedFromObd || !obdKmh().isNaN()) showSpeed()   // velocímetro del inicio con la velocidad del escáner
        showRpm()
        val now = HashSet<String>()
        var fresh = false
        synchronized(Obd.alerts) {
            for (a in Obd.alerts) if (a.level == Obd.CRIT) { now.add(a.key); if (!critShown.contains(a.key)) fresh = true }
        }
        critShown.retainAll(now)
        val vp = vpanel
        if (!fresh || vp == null) return
        // Se da por vista solo cuando el usuario la ve: con el panel abierto o en las páginas del escáner. Si llega
        // mientras está en otros ajustes, el panel se abre al volver al inicio (antes se perdía y nunca se abría).
        val sub = settingsSub
        var seen = vp.isOpen() || (settingsView != null && sub != null && sub.startsWith("obd")
            && !sub.startsWith("obd_guide"))
        if (!seen && obdOn() && prefs.getBoolean("obd_panel_auto", true) && settingsView == null && !isFinishing) {
            vp.open()
            seen = true
        }
        if (seen || !prefs.getBoolean("obd_panel_auto", true)) critShown.addAll(now)
    }}

    /** Mientras se ve una página del escáner en Ajustes: los valores cambian en su sitio; si cambia lo que hay, se redibuja. */
    private val obdSettingsL: Obd.Listener = object : Obd.Listener { override fun onObd() {
        if (settingsView == null || settingsCat != C_VEHICLE) return
        val k = obdStructure()
        if (k != obdPageKey) { showSettings(C_VEHICLE); return }
        for (e in obdLive.entries) {
            val v = obdLiveValue(e.key)
            if (v != null && !v.contentEquals(e.value.text)) e.value.text = v
        }
    }}

    private fun obdStructure(): String {
        val b = StringBuilder(settingsSub ?: "").append(Obd.running()).append(Obd.status == Obd.LIVE)
        val sub = settingsSub
        if ("obd_codes" == sub || "obd" == sub) b.append(Obd.dtcs).append(Obd.pending).append(Obd.lastDtcCheck > 0)
        if ("obd_alerts" == sub || "obd" == sub) synchronized(Obd.alerts) { for (a in Obd.alerts) b.append(a.key).append(a.level) }
        if ("obd_live" == sub) for (x in Obd.ALL) if (x.has()) b.append(x.key)
        return b.toString()
    }

    private fun obdLiveValue(key: String): String? {
        if ("status" == key) return obdStateText()
        val x = ObdDialogs.sensorOf(key)
        return if (x == null) null else if (x.has()) x.text() + " " + x.unit else "—"
    }

    /** Fila cuyo valor se actualiza solo (estado o un dato del motor). */
    private fun liveRow(card: LinearLayout, title: String, sub: String?, key: String, onClick: Runnable?) {
        row(card, title, sub, obdLiveValue(key), onClick)
        val r = card.getChildAt(card.childCount - 1) as LinearLayout
        if (r.childCount > 1 && r.getChildAt(1) is TextView) obdLive[key] = r.getChildAt(1) as TextView
    }

    private fun obdGo(sub: String): Runnable {
        return Runnable { settingsSub = sub; showSettings(C_VEHICLE) }
    }

    private fun settingsBack() {
        val sub = settingsSub
        if (sub != null && sub.startsWith("obd_guide:")) settingsSub = "obd_guide"
        else if ("obd_guide" == sub) settingsSub = if (obdOn()) "obd" else null
        else settingsSub = if ("obd" == sub) null else "obd"
        showSettings(C_VEHICLE)
    }

    /** Encabezado de una subpágina: volver y el título. */
    private fun obdHeader(body: LinearLayout) {
        var title = ""
        var back = "Tu vehículo"
        val sub = settingsSub
        for (pg in OBD_PAGES) if (pg[0] == sub) title = pg[1]
        if ("obd" != sub) back = "Escáner OBD-II"
        var raw = false
        if ("obd_guide" == sub) { title = "Guía del escáner"; back = if (obdOn()) "Escáner OBD-II" else "Tu vehículo" }
        else if (sub != null && sub.startsWith("obd_guide:")) {
            val g = ObdGuide.get(this, sub.substring(10))
            title = g?.title ?: ""
            raw = true;                                    // el título de la guía ya viene en el idioma elegido
            back = "Guía del escáner"
        }
        val b = tv("‹  " + I18n.t(back), 14f, RED, true)
        b.setPadding((4 * s).toInt(), (2 * s).toInt(), (12 * s).toInt(), (6 * s).toInt())
        b.setOnClickListener { settingsBack() }
        body.addView(b, LinearLayout.LayoutParams(-2, -2))
        val t = tv(if (raw) "" else title, 24f, TEXT, true)
        if (raw) { t.text = title; t.isSingleLine = false }
        t.setPadding((4 * s).toInt(), 0, 0, (14 * s).toInt())
        body.addView(t)
    }

    private fun obdPage(body: LinearLayout, sub: String) {
        val d = obdDialogs()
        if (sub.startsWith("obd_guide")) { guidePage(body, sub); return }   // se lee también con el monitor apagado
        obdPageKey = obdStructure()
        Obd.addListener(obdSettingsL)
        if (!obdOn() && "obd_ai" != sub && "obd_adv" != sub) {
            val c = section(body, "Monitor del motor")
            toggle(c, "Monitor del motor", "Está apagado: enciéndelo para conectar el escáner", false,
                IntCb { d.turnOn() })
            return
        }
        if ("obd" == sub) {
            val gu = section(body, "Guía")
            row(gu, "Guía del escáner", "Qué comprar, cómo conectarlo y qué significa cada cosa · sin internet", null, obdGo("obd_guide"))
            val st = section(body, "Estado")
            row(st, "Escáner", null, ObdDialogs.deviceName(this), obdGo("obd_conn"))
            liveRow(st, "Conexión", null, "status", obdGo("obd_conn"))
            row(st, "Abrir el panel del vehículo", "Medidores, alertas y códigos encima del tema que tengas", null,
                Runnable { openVehiclePanel() })
            val al: MutableList<Obd.Alert> = ArrayList()
            synchronized(Obd.alerts) { al.addAll(Obd.alerts) }
            var nc = Obd.dtcs.size
            for (x in Obd.pending) if (!Obd.dtcs.contains(x)) nc++
            val dg = section(body, "Diagnóstico")
            row(dg, "Alertas", "Qué vigila StradaOS y cuándo avisa por voz",
                if (al.isEmpty()) I18n.t("Todo normal") else I18n.t(if (al.size == 1) "1 activa" else al.size.toString() + " activas"), obdGo("obd_alerts"))
            row(dg, "Códigos de falla", "Qué significan y qué hacer; borrarlos con el motor apagado",
                if (nc == 0) I18n.t(if (Obd.lastDtcCheck > 0) "Ninguno" else "—") else nc.toString(), obdGo("obd_codes"))
            row(dg, "Datos en vivo", "Cada dato que entrega tu auto, con gráficos", null, obdGo("obd_live"))
            val mo = section(body, "Más")
            row(mo, "Inteligencia artificial", "Opcional: explica los códigos para tu auto en particular",
                I18n.t(if (DtcInfo.aiReady(this)) "Configurada" else "Sin configurar"), obdGo("obd_ai"))
            row(mo, "Avanzado", "Motor, protocolo, panel y escaneo completo", null, obdGo("obd_adv"))
        } else if ("obd_conn" == sub) {
            val c = section(body, "Escáner")
            row(c, "Escáner", "Bluetooth emparejado, Wi-Fi (IP y puerto), cable USB o un auto simulado para probar", ObdDialogs.deviceName(this),
                Runnable { d.pickAdapter() })
            row(c, "Buscar escáneres Bluetooth cercanos", "Empareja el escáner sin salir de StradaOS (clave 1234 o 0000)", null,
                Runnable { d.discover() })
            // 2.31 (#51): escáner por cable USB (pantallas cuyo Bluetooth no ve el escáner, como muchas FYT)
            row(c, "Escáner por cable USB", "Cable ELM327 USB (chips CH340, FTDI, PL2303 o CP2102)", null,
                Runnable { d.pickUsb() })
            liveRow(c, "Conexión", null, "status", Runnable { d.reconnect() })
            row(c, "Reconectar", null, null, Runnable { d.reconnect() })
            val o = section(body, "Al encender")
            toggle(o, "Conectar al iniciar StradaOS", "Las alertas funcionan aunque estés en otra app (con una notificación fija)",
                prefs.getBoolean("obd_autostart", true), IntCb { i ->
                    prefs.edit().putBoolean("obd_autostart", i == 1).apply(); showSettings(C_VEHICLE) })
            val h2 = section(body, "Ayuda")
            row(h2, "Cómo conectar el escáner", null, null, Runnable {
                TB(this, dlg()).setTitle("Cómo conectar el escáner")
                    .setMessage("1. Enchufa el escáner ELM327 en el conector OBD (bajo el volante) y pon el contacto.\n2. Bluetooth: emparéjalo con la clave 1234 o 0000. Wi-Fi: conecta la pantalla a la red del escáner y escribe su IP y puerto (casi siempre 192.168.0.10:35000). Cable USB: conéctalo a la pantalla y acepta el permiso que pide Android.\n3. Elígelo arriba en «Escáner».")
                    .setNegativeButton("Cerrar", null).show() })
            row(h2, "Registro de la conexión", "Lo que respondió el escáner (para reportar un problema)", null,
                Runnable { d.showLog() })
        } else if ("obd_alerts" == sub) {
            val now = section(body, "Ahora")
            val al: MutableList<Obd.Alert> = ArrayList()
            synchronized(Obd.alerts) { al.addAll(Obd.alerts) }
            if (al.isEmpty()) row(now, "Todo normal por ahora", null, null, null)
            for (a in al) row(now, a.title(), a.advice(), I18n.t(if (a.level == Obd.CRIT) "Alerta" else "Aviso"),
                Runnable { d.showAlert(a) })
            val av = section(body, "Avisos")
            toggle(av, "Avisos por voz", "Habla aunque estés en Waze o con música", prefs.getBoolean("obd_voice", true), IntCb { i ->
                prefs.edit().putBoolean("obd_voice", i == 1).apply(); Obd.reloadPrefs(this); showSettings(C_VEHICLE) })
            toggle(av, "Abrir el panel con una alerta grave", "Por ejemplo, el motor muy caliente o la batería que no carga",
                prefs.getBoolean("obd_panel_auto", true), IntCb { i ->
                    prefs.edit().putBoolean("obd_panel_auto", i == 1).apply(); showSettings(C_VEHICLE) })
            toggle(av, "Subida rápida del refrigerante", "Más de 4 °C por minuto con el motor caliente",
                prefs.getBoolean("obd_alert_coolant_rise", true), IntCb { i ->
                    prefs.edit().putBoolean("obd_alert_coolant_rise", i == 1).apply(); Obd.reloadPrefs(this); showSettings(C_VEHICLE) })
            toggle(av, "Códigos de falla nuevos (aviso por voz)", null,
                prefs.getBoolean("obd_alert_dtc", true), IntCb { i ->
                    prefs.edit().putBoolean("obd_alert_dtc", i == 1).apply(); Obd.reloadPrefs(this); showSettings(C_VEHICLE) })
            val th = section(body, "Cuándo avisa cada dato")
            for (x in ObdDialogs.alertSensors(prefs)) row(th, I18n.t(x.label), null, ObdDialogs.limits(x),
                Runnable { d.editAlert(x) })
        } else if ("obd_codes" == sub) {
            val codes = ArrayList<String>(Obd.dtcs)
            for (x in Obd.pending) if (!codes.contains(x)) codes.add(x)
            val c = section(body, "Códigos guardados en el auto")
            if (codes.isEmpty()) row(c, if (Obd.lastDtcCheck > 0) "El auto no tiene códigos guardados" else "Se revisan al conectar y cada 30 segundos", null, null, null)
            for (code in codes) {
                val e = DtcInfo.get(this, code)
                val pend = !Obd.dtcs.contains(code)
                val what = e.es ?: e.en ?: DtcInfo.system(code)
                row(c, code, what, I18n.t(if (pend) "Pendiente" else if (e.severity >= 3) "Grave" else if (e.severity == 1) "Leve" else "Revisar"),
                    Runnable { d.showCode(code) })
            }
            if (Obd.mil) row(c, "Luz del motor encendida", "El computador del motor confirmó una falla", null, null)
            // 2.47 (Reddit): también con códigos solo pendientes; el modo 04 borra los confirmados y los pendientes
            if (!codes.isEmpty() || Obd.mil) {
                val b = section(body, "Borrar")
                row(b, "Borrar códigos", "Con el motor apagado y el contacto puesto. Anota los códigos antes: no se puede deshacer", null,
                    Runnable { d.confirmClear() })
            }
            val rd = Scan.readiness(Obd.status01)
            if (rd != null) {
                val m = section(body, "Monitores de emisiones")
                row(m, rd, "✓ listo · ✗ aún no termina su prueba (normal después de borrar códigos o desconectar la batería).", null, null)
            }
        } else if ("obd_live" == sub) {
            val c = section(body, "Datos del motor")
            var n = 0
            for (x in Obd.ALL) {
                if (!x.has()) continue
                n++
                liveRow(c, I18n.t(x.label) + (if (x.pid == -2) " (" + I18n.t("calculado") + ")" else ""), null, x.key,
                    Runnable { openObdChart(x.key) })
            }
            if (n == 0) row(c, if (Obd.status == Obd.LIVE) "Esperando datos" else "Conecta el escáner para ver los datos", null, null, null)
            val g = section(body, "Gráficos")
            row(g, "Gráficos en vivo", "Hasta 3 datos a la vez, de 1 a 30 minutos", null, Runnable { openObdChart("coolant") })
        } else if ("obd_ai" == sub) {
            val pr = DtcInfo.preset(this)
            val c = section(body, "Proveedor")
            row(c, "Proveedor", null, I18n.t(pr[1]), Runnable { d.pickProvider() })
            row(c, "API key", "La tuya: cada consulta la cobra tu proveedor", ObdDialogs.mask(prefs.getString("ai_key", "")),
                Runnable { d.askKey() })
            row(c, "Modelo", null, if (DtcInfo.model(this).length > 0) DtcInfo.model(this) else I18n.t("elegir…"),
                Runnable { d.pickModel() })
            if ("custom" == pr[0]) row(c, "Dirección de la API", null, if (DtcInfo.baseUrl(this).length > 0) DtcInfo.baseUrl(this) else "—",
                Runnable { d.askUrl() })
            val pv = section(body, "Privacidad")
            row(pv, "Qué se envía", "Solo el código, el vehículo que escribas y los datos del motor de ese momento; nunca tu ubicación. Las respuestas se guardan en la pantalla", null, null)
            row(pv, "Tu vehículo (para la IA)", "Marca, modelo, año, motor y caja", if (prefs.getString("obd_vehicle", "").orEmpty().length > 0) prefs.getString("obd_vehicle", "").orEmpty() else "—",
                Runnable { d.askVehicle() })
            toggle(pv, "Enviar el VIN a la IA", "Identifica tu auto de forma única. Apagado por defecto", prefs.getBoolean("obd_ai_vin", false), IntCb { i ->
                prefs.edit().putBoolean("obd_ai_vin", i == 1).apply(); showSettings(C_VEHICLE) })
            val t = section(body, "Probar")
            row(t, "Probar la IA", "Pregunta por un código de ejemplo", null, Runnable { d.testAi() })
            if (prefs.getString("ai_key", "").orEmpty().length > 0) row(t, "Borrar la API key", null, null, Runnable {
                prefs.edit().remove("ai_key").apply(); showSettings(C_VEHICLE) })
        } else if ("obd_adv" == sub) {
            val m = section(body, "Motor")
            row(m, "Cilindrada del motor", "Para calcular el consumo en motores sin sensor MAF",
                String.format(java.util.Locale.US, "%.1f L", prefs.getFloat("obd_displacement", 2.4f)), Runnable { d.askDisplacement() })
            row(m, "Protocolo", "Automático casi siempre; fuerza uno si el escáner no lo detecta", ObdDialogs.protocolName(prefs.getString("obd_protocol", "auto")),
                Runnable { d.pickProtocol() })
            // #77: algunos ELM327 clon no entienden varios datos por consulta; se detecta solo, pero se puede apagar a mano
            val multiBad = prefs.getString("obd_multi_bad", "").orEmpty().length > 0
                && prefs.getString("obd_multi_bad", "") == prefs.getString("obd_addr", "demo")
            toggle(m, "Leer varios datos por consulta", if (multiBad)
                    "Tu escáner no lo entiende: StradaOS lee de a un dato. Actívalo para volver a probar"
                    else "Más rápido. Apágalo si tu escáner se desconecta a cada rato",
                prefs.getBoolean("obd_multi", true) && !multiBad, IntCb { i ->
                    prefs.edit().putBoolean("obd_multi", i == 1).remove("obd_multi_bad").apply()
                    d.reconnect() })
            val ve = section(body, "Velocímetro")
            toggle(ve, "Usar la velocidad del escáner", "Con el escáner conectado, el inicio muestra la velocidad del carro en vez de la del GPS: más exacta y sin retraso",
                prefs.getBoolean("obd_speed", true), IntCb { i ->
                    prefs.edit().putBoolean("obd_speed", i == 1).apply(); showSpeed(); showSettings(C_VEHICLE) })
            // Solo en StradaOS Prueba: ver el velocímetro con el auto simulado, para probar sin escáner
            if (packageName.endsWith(".debug"))
                toggle(ve, "Prueba: usar también el auto simulado", "Solo en StradaOS Prueba. Elige «Auto simulado» en Conexión y mira el inicio",
                    prefs.getBoolean("obd_speed_demo", false), IntCb { i ->
                        prefs.edit().putBoolean("obd_speed_demo", i == 1).apply(); showSpeed(); showSettings(C_VEHICLE) })
            val pn = section(body, "Panel del vehículo")
            val sides = arrayOf("auto", "left", "right")
            segmented(pn, "Lado del panel", "Automático: del lado del reproductor (el del conductor)", arrayOf("Automático", "Izquierda", "Derecha"),
                indexOfMax(sides, prefs.getString("obd_panel_side", "auto")), IntCb { i ->
                    prefs.edit().putString("obd_panel_side", sides[i]).apply(); attachVehicle(); attachPhone(); showSettings(C_VEHICLE) })
            toggle(pn, "Pestaña en el borde", "Toca o desliza la pestaña para abrir el panel. Sin ella, ábrelo con un botón de la barra",
                prefs.getBoolean("obd_handle", true), IntCb { i ->
                    prefs.edit().putBoolean("obd_handle", i == 1).apply(); attachVehicle(); showSettings(C_VEHICLE) })
            val sc = section(body, "Diagnóstico")
            row(sc, "Escanear todo lo que entrega el auto", "Informe de cada dato estándar y los propios de la marca. Solo lee", null,
                Runnable { d.scanAll() })
            if (Obd.report != null) row(sc, "Ver el último informe", null, null, Runnable { d.showReport() })
        }
    }

    // ── Guía del escáner (2.26): textos ya traducidos en assets/guide (ObdGuide), sin internet ──

    /** Fila con textos que ya vienen en el idioma elegido (no pasan por I18n.t). */
    private fun rowRaw(card: LinearLayout, title: String?, sub: String?, onClick: Runnable?) {
        val r = rowBase(card, "", null)
        val col = r.getChildAt(0) as LinearLayout
        (col.getChildAt(0) as TextView).text = title
        if (sub != null && sub.length > 0) {
            val st = tv("", 12f, MUTED, false)
            st.text = sub
            st.isSingleLine = false
            st.setPadding(0, (3 * s).toInt(), 0, 0)
            col.addView(st)
        }
        if (onClick != null) {
            val ch = icon("chevron_right", 20f)
            ch.alpha = 0.6f
            r.addView(ch, LinearLayout.LayoutParams((20 * s).toInt(), (20 * s).toInt()))
            r.setOnClickListener { onClick?.run() }
        }
    }

    private fun guideText(text: String?, size: Float, color: Int, medium: Boolean): TextView {
        val v = tv("", size, color, medium)
        // en árabe cada párrafo va de derecha a izquierda aunque empiece con una palabra latina (Groq, Claude…)
        v.text = if ("ar" == I18n.lang) "\u200F" + text else text
        v.isSingleLine = false
        v.ellipsize = null
        v.setLineSpacing(4 * s, 1f)
        return v
    }

    private fun guidePage(body: LinearLayout, sub: String) {
        if ("obd_guide" == sub) {
            val c = section(body, "Guía")
            for (g in ObdGuide.load(this))
                rowRaw(c, g.title, g.sub, obdGo("obd_guide:" + g.id))
            return
        }
        val id = sub.substring(10)
        val g = ObdGuide.get(this, id)
        if (g == null) { settingsSub = "obd_guide"; showSettings(C_VEHICLE); return }
        val card = LinearLayout(this)
        card.orientation = LinearLayout.VERTICAL
        card.background = round(CARD, 16f)
        card.setPadding((20 * s).toInt(), (16 * s).toInt(), (20 * s).toInt(), (8 * s).toInt())
        val clp = LinearLayout.LayoutParams(-1, -2)
        clp.bottomMargin = (10 * s).toInt()
        body.addView(card, clp)
        val acts = ArrayList<ObdGuide.Item>()
        for (it in g.items) {
            if (it.type == ObdGuide.ACTION) { acts.add(it); continue }
            if (it.type == ObdGuide.SUBHEAD) {
                val h = guideText(it.text, 15f, TEXT, true)
                h.setPadding(0, ((if (card.getChildCount() > 0) 10 else 0) * s).toInt(), 0, (8 * s).toInt())
                card.addView(h)
            } else if (it.type == ObdGuide.BULLET) {
                val r = LinearLayout(this)
                val rtl = "ar" == I18n.lang
                val dot = guideText("•", 14f, RED, true)
                dot.setPadding(if (rtl) (10 * s).toInt() else 0, 0, if (rtl) 0 else (10 * s).toInt(), 0)
                val bt = guideText(it.text, 14f, SOFT, false)
                if (rtl) bt.gravity = Gravity.RIGHT
                if (!rtl) r.addView(dot)
                r.addView(bt, LinearLayout.LayoutParams(0, -2, 1f))
                if (rtl) r.addView(dot)                       // la viñeta, a la derecha
                r.setPadding(if (rtl) 0 else (4 * s).toInt(), 0, if (rtl) (4 * s).toInt() else 0, (8 * s).toInt())
                card.addView(r)
            } else {
                val pt = guideText(it.text, 14f, SOFT, false)
                pt.setPadding(0, 0, 0, (10 * s).toInt())
                card.addView(pt)
            }
        }
        if (!acts.isEmpty()) {
            val h = body.getChildCount()
            val a = section(body, "")
            body.removeViewAt(h)                              // sin encabezado: los botones van justo debajo del texto
            for (it in acts) rowRaw(a, it.text, null, guideAction(it.action!!))
        }
        val nx = ObdGuide.next(this, id)
        if (nx != null) {
            val n = section(body, "Siguiente")
            rowRaw(n, nx.title, nx.sub, obdGo("obd_guide:" + nx.id))
        }
    }

    private fun guideAction(action: String): Runnable? {
        if ("demo" == action) return object : Runnable {
            override fun run() {
                val cur = prefs.getString("obd_addr", "") ?: ""
                // con un escáner real ya elegido no se cambia sin preguntar: se lleva a Conexión, donde se elige a propósito
                if (cur.length > 0 && "demo" != cur) { settingsSub = "obd_conn"; showSettings(C_VEHICLE); return }
                obdDialogs().choose("demo", I18n.t("Auto simulado"))
                settingsSub = "obd"; showSettings(C_VEHICLE)
            }
        }
        if ("panel" == action) return Runnable { openVehiclePanel() }
        if (action.startsWith("obd")) return obdGo(action)
        return null
    }


    companion object {

    const val PKG_HUR = "com.andrerinas.headunitrevived"
    const val PKG_WEB = "org.bromite.bromite"
    const val ASSET_HUR = "apps/headunit-revived.apk"

    @JvmField val ES = Locale("es", "CO")

    // ranuras configurables: id, nombre, palabras clave en el nombre de la app, palabras clave en el paquete
    @JvmField val SLOTS: Array<Array<String>> = arrayOf(
        arrayOf("radio", "Radio", "radio|fm|收音", "radio|fm"),
        arrayOf("bt", "Bluetooth", "bluetooth|bt|teléfono|telefono|phone", "bluetooth|.bt|btphone|btmusic"),
        arrayOf("cam", "Cámara", "cámara|camara|camera|avin|reversa|dvr", "avin|camera|dvr|backcar|reverse"),
        arrayOf("files", "Archivos", "archivo|explorador|gestor|file|files", "filemanager|fileexplorer|documentsui|file"),
        arrayOf("settings", "Ajustes", "", ""),
    )
    @JvmField val SLOT_ICONS = arrayOf("radio", "bluetooth", "photo_camera", "folder", "settings")

    /** Ancho de la barra lateral de botones (modo «Lateral»). */
    const val RAIL = 96f
    @JvmField val SIM_W = intArrayOf(0, 1024, 1280, 1920, 2000, 1280, 768, 1080, 768)
    @JvmField val SIM_H = intArrayOf(0, 600, 720, 720, 1200, 480, 1024, 1920, 880)   // 8: tipo Tesla con barra de clima (casi cuadrada)

    @JvmField val SDK = android.os.Build.VERSION.SDK_INT

    /** Apps de fuente de fábrica: si pasan al frente, el sonido deja de ser Bluetooth. */
    @JvmField val OTHER_SOURCES = arrayOf("com.clw.fmam", "com.clw.aux", "com.clw.dvd", "com.clw.video",
        "com.autochips.dvdplayer", "com.autochips.ipodplayer", "com.android.music", "com.clw.music", "com.clw.media")

    @JvmField val IDLE_MIN = intArrayOf(1, 2, 5, 10, 15, 30)
    @JvmField val IDLE_COLORS = intArrayOf(0xFFFFFFFF.toInt(), 0, 0xFF9AA0A8.toInt(), 0xFFFFB13B.toInt())   // 0 = color de acento

    @JvmField val SPEED_OFFSETS = arrayOf("0", "+1", "+2", "+3", "+4", "+5", "+7", "+10", "-1", "-2", "-3",
        "+3%", "+5%", "+7%", "+10%", "-5%")

    /** Apps de espejo de fábrica que se adelantan a Open Headunit al conectar el celular por USB. */
    @JvmField val USB_HOGS = arrayOf("net.easyconn", "com.carbit", "net.easyconn.carman")
    @JvmField val USB_HOG_SET: HashSet<String> = hashSetOf(*USB_HOGS)

    /** El diseño vertical cabe si la pantalla es casi cuadrada o más alta que ancha. */
    @JvmStatic private fun canVertical(W: Int, H: Int): Boolean = H >= W * 0.95f

    private var oilLater = false   // cerró el aviso sin elegir: se vuelve a mostrar la próxima vez que abra StradaOS

    @JvmField
    val MAINT_TEMPLATES = arrayOf(
        arrayOf("air", "Filtro de aire", "15000", "12", "air"),
        arrayOf("fuelfilter", "Filtro de combustible", "40000", "0", "filter_alt"),
        arrayOf("plugs", "Bujías", "30000", "0", "electric_bolt"),
        arrayOf("brakes", "Pastillas de freno", "25000", "0", "album"),
        arrayOf("brakefluid", "Líquido de frenos", "0", "24", "opacity"),
        arrayOf("coolant", "Refrigerante", "40000", "24", "severe_cold"),
        arrayOf("belt", "Correa de distribución", "60000", "60", "settings"),
        arrayOf("rotation", "Rotación de llantas", "10000", "0", "autorenew"),
        arrayOf("align", "Alineación y balanceo", "10000", "6", "tire_repair"),
        arrayOf("battery", "Revisión de la batería", "0", "12", "battery_charging_full"),
        arrayOf("ac", "Aire acondicionado", "0", "12", "ac_unit"),
        arrayOf("insurance", "Seguro obligatorio (SOAT)", "0", "12", "verified_user"),
        arrayOf("inspection", "Revisión técnico-mecánica", "0", "12", "fact_check"),
        arrayOf("wash", "Lavado", "0", "2w", "local_car_wash"),
    )

    /** Íconos para elegir al crear un mantenimiento. */
    @JvmField
    val MAINT_ICONS = arrayOf("build", "car_repair", "oil_barrel", "air", "filter_alt", "electric_bolt", "album", "opacity",
        "severe_cold", "thermostat", "settings", "autorenew", "tire_repair", "battery_charging_full", "ac_unit", "lightbulb",
        "local_gas_station", "local_car_wash", "cleaning_services", "handyman", "verified_user", "fact_check", "water_drop", "speed")

    private const val MONTH_MS = 30.44 * 86400000.0

    private var maintLater = false

    @JvmStatic
    private fun timeText(n: Long, u: Char): String {
        if (u == 'd') return if (n == 1L) "cada día" else "cada " + n + " días"
        if (u == 'w') return if (n == 1L) "cada semana" else "cada " + n + " semanas"
        return if (n == 1L) "cada mes" else "cada " + n + " meses"
    }

    /**
     * #37 (jothaxc): algunas pantallas mandan 0,0 («Null Island», en medio del mar) cuando no hay señal, en túneles
     * o al arrancar. Eso no es una ubicación: se ignora en el mapa, la navegación, el clima y el amanecer.
     */
    @JvmStatic
    fun validLoc(l: Location?): Boolean {
        if (l == null) return false
        val la = l.latitude
        val lo = l.longitude
        if (la.isNaN() || lo.isNaN() || Math.abs(la) > 90 || Math.abs(lo) > 180) return false
        return Math.abs(la) > 0.0001 || Math.abs(lo) > 0.0001
    }

    // ───────────────────────── barra inferior personalizable ─────────────────────────
    // Cada botón guarda en "dock_N" una app ("app:paquete/Actividad") o una función ("fn:id"), y en "dock_N_name"
    // un nombre propio opcional. Sin nada guardado, cada botón hace lo de siempre (DOCK_DEFAULT).

    @JvmField
    val DOCK_DEFAULT = arrayOf("radio", "bt", "cam", "web", "files", "settings", "apps")

    /** Funciones que puede tener un botón: id, nombre, ícono. */
    @JvmField
    val DOCK_FNS = arrayOf(
        arrayOf("radio", "Radio", "radio"), arrayOf("bt", "Bluetooth", "bluetooth"), arrayOf("cam", "Cámara", "photo_camera"),
        arrayOf("music", "Música", "music_note"), arrayOf("nav", "Navegación", "map"), arrayOf("aa", "Android Auto", "navigation"),
        arrayOf("carplay", "CarPlay", "phone_iphone"), arrayOf("web", "Navegador web", "public"), arrayOf("files", "Archivos", "folder"),
        arrayOf("nav_home", "Ir a Casa", "location_on"), arrayOf("nav_work", "Ir a Trabajo", "directions_car"),
        arrayOf("obd", "Vehículo (OBD-II)", "car_repair"), arrayOf("phone", "Celular", "phone_android"),
        arrayOf("settings", "Ajustes", "settings"), arrayOf("apps", "Apps", "apps"),
    )

    /** Android 4.x: pantallas de carro de gama baja. Animaciones un poco más largas y con capas. */
    @JvmStatic
    private fun slowScreen(): Boolean = SDK < 21

    /** Solo para las capturas promocionales (gancho «foto-vacia:1»). */
    private var emptyPhotoSlot = false

    /** Duración de una animación de Aurora: un 40 % más larga en pantallas lentas para que se aprecie. */
    @JvmStatic
    private fun dur(ms: Long): Long = if (slowScreen()) ms * 7 / 5 else ms

    /** Centro horizontal de una tarjeta inclinada a la altura y (el borde izquierdo se corre hacia la derecha al bajar). */
    @JvmStatic
    private fun cobMid(w: Float, hh: Float, sk: Float, y: Float): Float = (w + sk * Math.max(0f, Math.min(1f, y / hh))) / 2

    /** Modo del último inicio armado con Faro (null = ninguno todavía): para encender o apagar los faros. */
    private var faroLastLight: Boolean? = null

    private const val MG_M = 16f
    private const val MG_GAP = 16f
    private const val MG_PAD = 10f
    private const val MG_NAV = 36f
    private const val MG_NAVGAP = 8f
    private const val MG_R = 28f

    @JvmField
    val MUSIC_PKGS = arrayOf("com.spotify.music", "in.krosbits.musicolet", "com.google.android.apps.youtube.music",
        "com.maxrave.simpmusic", "com.maxmpz.audioplayer", "org.videolan.vlc", "deezer.android.app", "com.amazon.mp3",
        "com.apple.android.music", "com.soundcloud.android", "com.google.android.youtube", "com.aspiro.tidal", "com.zionhuang.music",
        "it.vfsfitvnm.vimusic", "app.vitune.android", "com.kapp.youtube.final")

    @JvmField
    val NAV_PKGS = arrayOf("com.waze", "com.google.android.apps.maps", "com.google.android.apps.mapslite", "com.sygic.aura",
        "net.osmand", "net.osmand.plus", "app.organicmaps", "com.mapswithme.maps.pro", "com.here.app.maps", "ru.yandex.yandexnavi",
        "com.huawei.maps.app", "cz.seznam.mapy", "com.tomtom.gplay.navapp", "com.navitel", "com.magicearth.app")

    /** Misma canción aunque una fuente la mande recortada o con otras mayúsculas. */
    @JvmStatic
    private fun sameTitle(a: String?, b: String?): Boolean {
        if (a == null || b == null) return false
        val x = a.trim().lowercase(ES)
        val y = b.trim().lowercase(ES)
        if (x == y) return true
        return Math.min(x.length, y.length) > 8 && (x.startsWith(y) || y.startsWith(x))
    }

    private var aaSim = false   // gancho «aa-simular:1» (pruebas)

    @JvmStatic
    private fun textsMatch(texts: List<String?>?, title: String?): Boolean {
        if (texts == null || title == null) return false
        val tt = title.trim().lowercase(ES)
        for (s in texts) {
            if (s == null) continue
            val x = s.trim().lowercase(ES)
            if (x == tt || (tt.length > 3 && x.contains(tt))) return true
        }
        return false
    }

    private const val REQ_BTEXP_W = 85
    private const val REQ_BTEXP_CREATE = 86

    @JvmStatic
    private fun mb(b: Long): String {
        return if (b >= 1024 * 1024) String.format(I18n.num, "%.1f MB", b / 1048576f) else Math.max(1L, b / 1024).toString() + " KB"
    }

    @JvmStatic
    private fun fmt(ms: Long): String {
        val sec = Math.max(0L, ms / 1000)
        return (sec / 60).toString() + ":" + (if (sec % 60 < 10) "0" else "") + (sec % 60)
    }

    @JvmField
    val ACCENT_NAMES = arrayOf("StradaOS", "Rojo", "Naranja", "Amarillo", "Verde", "Turquesa", "Azul", "Morado", "Rosa", "Plata")
    @JvmField
    val ACCENT_COLORS = intArrayOf(0xFFFE3211.toInt(), 0xFFE3262F.toInt(), 0xFFFF7A1A.toInt(), 0xFFF5B800.toInt(), 0xFF2DBE6C.toInt(), 0xFF14B8B0.toInt(), 0xFF2F7CF6.toInt(), 0xFF8E5CF7.toInt(), 0xFFE8457C.toInt(), 0xFF9AA3AF.toInt())
    @JvmField
    val CARPLAY_PKGS = arrayOf("com.zjinnova.zlink", "com.zjinnova.zlink5", "com.autokit", "cn.manstep.phonemirrorBox",
        "cn.manstep.phonemirrorBox.nomap", "com.suding.speedplay", "com.tlink.carplay", "com.syu.carlink", "com.carlinkit.autokit")

    @JvmField
    val REVIEW = arrayOf(
        arrayOf("radio", "Radio"), arrayOf("bt", "Bluetooth"), arrayOf("btaudio", "Música Bluetooth"),
        arrayOf("cam", "Cámara"), arrayOf("files", "Archivos"), arrayOf("aa", "Android Auto"))

    private const val REQ_PHOTO = 41

    @JvmStatic
    fun dlg(): Int = if (LIGHT) AlertDialog.THEME_DEVICE_DEFAULT_LIGHT else AlertDialog.THEME_DEVICE_DEFAULT_DARK

    @JvmField
    val THEME_DELAYS = intArrayOf(0, 1, 2, 3, 4, 5)
    @JvmField
    val THEME_DELAY_LBL = arrayOf("Sin espera", "1 s", "2 s", "3 s", "4 s", "5 s")

    /**
     * Minutos del día (hora local) de la salida [0] y la puesta [1] del sol, sin internet (fórmulas de NOAA,
     * error de 1–2 min). null si ese día no sale o no se pone (zonas polares).
     */
    @JvmStatic
    fun sunTimes(lat: Double, lon: Double, c: Calendar): IntArray? {
        val g = 2 * Math.PI / 365.0 * (c.get(Calendar.DAY_OF_YEAR) - 1)
        val eqt = 229.18 * (0.000075 + 0.001868 * Math.cos(g) - 0.032077 * Math.sin(g) - 0.014615 * Math.cos(2 * g) - 0.040849 * Math.sin(2 * g))
        val decl = 0.006918 - 0.399912 * Math.cos(g) + 0.070257 * Math.sin(g) - 0.006758 * Math.cos(2 * g) +
            0.000907 * Math.sin(2 * g) - 0.002697 * Math.cos(3 * g) + 0.00148 * Math.sin(3 * g)
        val la = Math.toRadians(lat)
        val cosH = Math.cos(Math.toRadians(90.833)) / (Math.cos(la) * Math.cos(decl)) - Math.tan(la) * Math.tan(decl)
        if (cosH > 1 || cosH < -1) return null
        val ha = Math.toDegrees(Math.acos(cosH))
        val tz = (c.get(Calendar.ZONE_OFFSET) + c.get(Calendar.DST_OFFSET)) / 60000.0
        val rise = Math.round(720 - 4 * (lon + ha) - eqt + tz).toInt()
        val set = Math.round(720 - 4 * (lon - ha) - eqt + tz).toInt()
        return intArrayOf(((rise % 1440) + 1440) % 1440, ((set % 1440) + 1440) % 1440)
    }

    // 2.20: Ajustes reordenados (Andrés): cada opción en el apartado donde uno la busca
    @JvmField
    val CAT_NAMES = arrayOf("Volver al inicio", "Tu vehículo", "Mantenimientos", "Pantalla de inicio", "Barra de apps", "Apariencia",
        "Conexión", "Mapa y clima", "Música", "Sistema", "Acerca de", "Personalización")
    @JvmField
    val CAT_ICONS = arrayOf("arrow_back", "directions_car", "car_repair", "dehaze", "apps", "palette", "usb", "map", "music_note", "tune", "info", "star")
    const val C_VEHICLE = 1
    const val C_MAINT = 2
    const val C_HOME = 3
    const val C_DOCK = 4
    const val C_LOOK = 5
    const val C_CONN = 6
    const val C_MAP = 7
    const val C_MUSIC = 8
    const val C_SYS = 9
    const val C_ABOUT = 10
    const val C_STYLE = 11
    /** Orden en pantalla (los números de categoría no cambian: los usan los ganchos de prueba «ajustes:N»). */
    // 2.42 (Bloque 28): en tres grupos: Pantalla · Tu carro · StradaOS
    @JvmField
    val CAT_ORDER = intArrayOf(0, C_STYLE, C_LOOK, C_HOME, C_DOCK, C_VEHICLE, C_MAINT, C_MAP, C_MUSIC, C_CONN, C_SYS, C_ABOUT)
    /** Título del grupo que empieza en esta categoría (barra lateral de Ajustes), o null. */
    @JvmStatic
    fun catGroup(c: Int): String? = if (c == C_STYLE) "Pantalla" else if (c == C_VEHICLE) "Tu carro" else if (c == C_SYS) "StradaOS" else null

    // Cada tema fija todo lo que se ve en su miniatura (lado de la música, velocímetro y su esquina, lado del botón del
    // navegador, panel de conexión y barra), para que la miniatura y la descripción coincidan con lo que se aplica.
    @JvmField
    val FREE_THEMES = arrayOf(
        FreeTheme("Clásico",
            "Vehículo a la izquierda, mapa en el centro y música a la derecha",
            "Mapa arriba; debajo, vehículo a la izquierda y música a la derecha",
            true, false, false, null, false, true),
        FreeTheme("Música a la izquierda",
            "Música a la izquierda, mapa en el centro y vehículo a la derecha",
            "Mapa arriba; debajo, música a la izquierda y vehículo a la derecha",
            true, true, false, null, false, true),
        FreeTheme("Mapa amplio",
            "Sin tarjeta del vehículo: mapa más ancho, velocímetro abajo a la izquierda y música a la derecha",
            "Sin tarjeta del vehículo: mapa más alto con el velocímetro abajo a la izquierda y la música a lo ancho",
            false, false, true, "bl", false, true),
        FreeTheme("Minimalista",
            "Música a la izquierda, velocímetro abajo a la derecha, panel de conexión plegado y barra compacta",
            "Mapa casi completo: velocímetro abajo a la derecha, panel de conexión plegado, música a lo ancho y barra compacta",
            false, true, true, "br", true, false),
    )

        @JvmStatic
        private fun multiLine(v: TextView) {
            v.isSingleLine = false
            v.maxLines = 6
            v.ellipsize = null
        }

        @JvmStatic
        private fun lockTree(v: View) {
            v.setOnClickListener(null)
            v.setOnLongClickListener(null)
            v.isClickable = false
            v.isLongClickable = false
            if (v is ViewGroup) for (i in 0 until v.childCount) lockTree(v.getChildAt(i))
        }

        private const val REQ_STORAGE = 79
        private const val REQ_STORAGE_W = 80
        private const val REQ_VIDEO = 85

        private const val REQ_MAP_DOC = 88
        private const val REQ_VIDEO_TREE = 89

        private const val REQ_BACKUP_W = 81
        private const val REQ_BACKUP_R = 82
        private const val REQ_BACKUP_CREATE = 83
        private const val REQ_BACKUP_OPEN = 84

        private var bootAppDone = false

        /** Una sola vez por arranque del equipo (aunque Android vuelva a crear la actividad). */
        private var welcomeBootDone = false

    const val REQ_HOME = 77

    const val HUR_URL = "https://github.com/andreknieriem/headunit-revived"

    private const val REQ_ICON = 87   // 86 es REQ_BTEXP_CREATE (2.38)

    /** El aviso de manejo ya salió desde que se abrió StradaOS. */
    private var linkWarned = false

    @JvmField
    val OBD_PAGES = arrayOf(
        arrayOf("obd", "Escáner OBD-II"), arrayOf("obd_conn", "Conexión"), arrayOf("obd_alerts", "Alertas"), arrayOf("obd_codes", "Códigos de falla"),
        arrayOf("obd_live", "Datos en vivo"), arrayOf("obd_ai", "Inteligencia artificial"), arrayOf("obd_adv", "Avanzado")
    )

// Sin miembros estáticos en este tramo (17106-17204): no se añade nada al companion object.

    }
}
