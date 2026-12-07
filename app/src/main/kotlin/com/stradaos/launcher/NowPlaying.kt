package com.stradaos.launcher

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import java.util.Locale

/**
 * Pista en reproducción.
 * 1) Pantalla de control remoto del sistema (API oculta de Android 4.0–4.3): Open Headunit, PlayerPro, etc.
 * 2) Avisos (broadcasts) de reproductores comunes y de apps Bluetooth de radios Android.
 */
class NowPlaying(c: Context, l: Listener) {

    class Track {
        @JvmField var title: String? = null
        @JvmField var artist: String? = null
        @JvmField var album: String? = null
        @JvmField var source: String? = null
        /** null = desconocido */
        @JvmField var playing: Boolean? = null
        @JvmField var durationMs: Long = -1     // -1 = desconocido
        @JvmField var positionMs: Long = -1     // -1 = desconocido
        @JvmField var art: Bitmap? = null
        @JvmField var artSet: Boolean = false   // true si este aviso trae carátula (o la borra)
        @JvmField var clear: Boolean = false    // no hay nada sonando
        @JvmField var origin: String? = "bc"    // rcc = control remoto del sistema, bt = Bluetooth, unit = apps del equipo, bc = reproductores
        @JvmField var polled: Boolean = false   // leído al servicio Bluetooth (no aviso del celular): su play/pausa es local, no del A2DP real
    }

    interface Listener {
        fun onTrack(t: Track)
    }

    private val ctx: Context = c.applicationContext
    private val listener: Listener = l
    private val ui = Handler(Looper.getMainLooper())
    private var display: Any? = null
    private var registered = false
    private var lastSource: String? = null
    private var lastMeta: Bundle? = null
    private var btTitle: String? = null
    private var btArtist: String? = null

    fun start() {
        val f = IntentFilter()
        for (a in ACTIONS) f.addAction(a)
        for (a in arrayOf(AVRCP_MEDIA, AVRCP_PLAYBACK, CLW_INFO, CLW_STATE, CLW_TIME, CLW_IMAGE)) f.addAction(a)
        val extra = ctx.getSharedPreferences("launcher", 0).getString("extra_actions", "")!!.split(Regex("[,\\s]+"))
        for (a in extra) if (a.trim().length > 3) f.addAction(a.trim())
        // 2.47: pantallas TW / Topway (com.tw.bt): la canción solo llega si se le pide (ver Tw)
        f.addAction(Tw.SEND_ID3)
        val tw = Tw.check(ctx)
        if (tw) f.addAction(Tw.BT_CONNECTED)
        // Versión Play (targetSdk 36): desde Android 14 hay que decir que el receptor escucha a otras apps (los avisos
        // de música de la radio y de los reproductores no son del sistema); sin eso Android no lo registra
        try {
            if (Canal.PLAY && android.os.Build.VERSION.SDK_INT >= 33) ctx.registerReceiver(receiver, f, 2 /* RECEIVER_EXPORTED */)
            else ctx.registerReceiver(receiver, f)
            registered = true
        } catch (ignored: Throwable) { }
        registerDisplay()
        if (tw) {
            Tw.bind(ctx)
            ui.removeCallbacks(twAsk)
            ui.postDelayed(twAsk, 1500)
        }
    }

    /** Pide la canción a com.tw.bt al arrancar y cada 90 s (si su proceso se reinicia, deja de avisar). */
    private val twAsk: Runnable = object : Runnable {
        override fun run() {
            Tw.ask(ctx)
            ui.removeCallbacks(this)
            if (registered) ui.postDelayed(this, 90000)
        }
    }

    fun stop() {
        ui.removeCallbacks(twAsk)
        ui.removeCallbacks(twPause)
        if (registered) {
            try { ctx.unregisterReceiver(receiver) } catch (ignored: Throwable) { }
            registered = false
        }
        unregisterDisplay()
    }

    // ── avisos de reproductores ──
    private val receiver: BroadcastReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            try {
                val intent = i ?: return
                if (Tw.BT_CONNECTED == intent.action) { handleVendor(Tw.BT_CONNECTED, null); return }   // sin extras
                val x = intent.extras ?: return
                val a = intent.action ?: return
                if (handleVendor(a, x)) return
                if (AvrcpMeta.ACTION == a && android.os.Build.VERSION.SDK_INT >= 21 && handleAvrcp(x)) return
                val t = Track()
                t.title = str(x, "track", "title", "song", "name", "com.maxmpz.audioplayer.TRACK", "id3_title", "music_title", "TITLE")
                t.artist = str(x, "artist", "singer", "id3_artist", "music_artist", "ARTIST")
                t.album = str(x, "album", "id3_album", "music_album", "ALBUM")
                if (x.containsKey("playing")) t.playing = bool(x.get("playing"))
                else if (x.containsKey("isPlaying")) t.playing = bool(x.get("isPlaying"))
                else if (x.containsKey("playstate")) t.playing = bool(x.get("playstate"))
                t.durationMs = num(x, "duration", "length", "total_time", "DURATION")
                t.positionMs = num(x, "position", "playbackPosition", "current_time", "POSITION")
                if (t.durationMs > 0 && t.durationMs < 36000) t.durationMs *= 1000 // venía en segundos
                if (t.positionMs > 0 && t.durationMs > 0 && t.positionMs < 36000 && t.durationMs >= 36000 && t.positionMs * 1000 <= t.durationMs) t.positionMs *= 1000
                t.source = sourceFromAction(a)
                if (t.title == null && t.artist == null && t.playing == null) return
                emit(t)
            } catch (ignored: Throwable) { }
        }
    }

    // ── pantallas TW (com.tw.bt) ──
    private var twLastPos = -1L
    private var twMovedAt = 0L
    private var twPlaying = false

    /** El aviso de com.tw.bt no dice si suena: si el tiempo avanza, suena; si deja de avanzar 3 s, está en pausa. */
    private val twPause: Runnable = object : Runnable {
        override fun run() {
            if (!twPlaying || android.os.SystemClock.elapsedRealtime() - twMovedAt < 2900) return
            twPlaying = false
            val t = Track()
            t.origin = "bt"
            t.source = "Bluetooth"
            t.title = btTitle
            t.artist = btArtist
            t.playing = false
            if (t.title != null || t.artist != null) emit(t)
        }
    }

    private fun handleTw(x: Bundle): Boolean {
        val t = Track()
        t.origin = "bt"
        t.source = "Bluetooth"
        t.title = str(x, "musicTitle")
        t.artist = str(x, "musicArtist")
        val pos = num(x, "musicProgress")
        val dur = num(x, "musicDuration")
        val secs = dur > 0 && dur < 36000            // en ms; si viniera en segundos
        if (dur > 0) t.durationMs = if (secs) dur * 1000 else dur
        if (pos >= 0) t.positionMs = if (secs) pos * 1000 else pos
        Tw.noteReceived(t.title, t.artist, t.positionMs, t.durationMs)
        val newSong = t.title != null && t.title != btTitle
        if (t.title != null) btTitle = t.title
        if (t.artist != null) btArtist = t.artist
        if (pos >= 0) {
            if (twLastPos >= 0 && pos != twLastPos && !newSong) {
                twPlaying = true
                twMovedAt = android.os.SystemClock.elapsedRealtime()
                t.playing = true
                ui.removeCallbacks(twPause)
                ui.postDelayed(twPause, 3000)
            } else if (twPlaying) t.playing = true
            twLastPos = pos
        }
        if (t.title == null && t.artist == null) {
            // el celular se desconectó (com.tw.bt borra la canción): se deja de mostrar
            if (btTitle == null && btArtist == null) return true
            btTitle = null
            btArtist = null
            twPlaying = false
            twLastPos = -1
            t.clear = true
            t.playing = false
        }
        emit(t)
        return true
    }

    /** Avisos propios de la pantalla (Bluetooth Autochips y widget multimedia Clinkway). */
    private fun handleVendor(a: String?, x: Bundle?): Boolean {
        if (Tw.SEND_ID3 == a) return handleTw(x!!)
        if (Tw.BT_CONNECTED == a) {
            ui.postDelayed({ Tw.ask(ctx) }, 1500)
            return true
        }
        val b = x ?: return false
        if (AVRCP_MEDIA == a) {
            val t = Track()
            t.origin = "bt"
            t.source = "Bluetooth"
            t.title = str(b, AVRCP + "extra.MEDIA_TITLE")
            t.artist = str(b, AVRCP + "extra.MEDIA_ARTIST")
            if (t.title != null) btTitle = t.title
            if (t.artist != null) btArtist = t.artist
            t.album = str(b, AVRCP + "extra.MEIDA_ALBUM", AVRCP + "extra.MEDIA_ALBUM")
            emit(t)
            return true
        }
        if (AVRCP_PLAYBACK == a) {
            val t = Track()
            t.origin = "bt"
            t.source = "Bluetooth"
            t.title = btTitle   // el aviso de tiempo no trae título: se usa el último conocido
            t.artist = btArtist
            val len = num(b, AVRCP + "extra.MEDIA_LENGTH")
            val pos = num(b, AVRCP + "extra.MEDIA_POSITION")
            if (len > 0) t.durationMs = len
            if (pos >= 0) t.positionMs = pos
            val st = b.get(AVRCP + "extra.PLAYBACK_STATUS")
            if (st is Number) t.playing = st.toInt() == 1
            emit(t)
            return true
        }
        if (CLW_INFO == a || CLW_STATE == a || CLW_TIME == a || CLW_IMAGE == a) {
            val t = Track()
            val type = if (b.containsKey("Media_Type")) b.getInt("Media_Type", -1) else -1
            t.source = if (type == 3) "Bluetooth" else "Equipo"
            t.origin = if (type == 3) "bt" else "unit"
            if (CLW_INFO == a) {
                t.title = str(b, "Media_Title")
                t.artist = str(b, "Media_Artist")
                t.album = str(b, "Media_Album")
                if (type == 3) {
                    if (t.title != null) btTitle = t.title
                    if (t.artist != null) btArtist = t.artist
                }
            } else if (CLW_STATE == a) {
                val st = b.get("Play_State")
                if (st != null) t.playing = bool(st)
            } else if (CLW_TIME == a) {
                val cur = num(b, "Media_Current_Time")
                val tot = num(b, "Media_Total_Time")
                if (tot > 0) t.durationMs = tot
                if (cur >= 0) t.positionMs = cur
            } else {
                var img = b.get("Media_Image")
                if (img == null) img = b.get("artwork")
                if (img is Bitmap) {
                    t.art = img
                    t.artSet = true
                } else if (img is String) {
                    try {
                        t.art = android.graphics.BitmapFactory.decodeFile(img)
                        t.artSet = t.art != null
                    } catch (ignored: Throwable) { }
                } else if (img is ByteArray) {
                    try {
                        t.art = android.graphics.BitmapFactory.decodeByteArray(img, 0, img.size)
                        t.artSet = t.art != null
                    } catch (ignored: Throwable) { }
                }
                if (!t.artSet) return true
            }
            emit(t)
            return true
        }
        return false
    }

    /** Aviso TRACK_EVENT del Bluetooth del sistema: canción (MediaMetadata) y/o estado (PlaybackState). */
    private fun handleAvrcp(x: Bundle): Boolean {
        val t = Track()
        t.origin = "bt"
        t.source = "Bluetooth"
        val got = AvrcpMeta.fill(x, t)
        if (got == 0) return false
        if ((got and AvrcpMeta.META) != 0) {
            btTitle = t.title
            btArtist = t.artist
        } else {
            t.title = btTitle   // el aviso de estado no trae la canción: se usa la última conocida
            t.artist = btArtist
        }
        avrcpCount++
        avrcpAt = android.os.SystemClock.elapsedRealtime()
        avrcpLast = "«" + btTitle + "» — " + btArtist +
            (if (t.playing == null) "" else if (t.playing == true) " · sonando" else " · en pausa") +
            (if (t.positionMs >= 0) " · " + (t.positionMs / 1000) + " s" else "")
        if (t.title == null && t.artist == null && t.playing == null) return true
        emit(t)
        return true
    }

    private fun sourceFromAction(a: String): String {
        val l = a.lowercase(Locale.getDefault())
        if (l.contains("bluetooth") || l.contains(".bt") || l.contains("avrcp") || l.contains("a2dp")) return "Bluetooth"
        if (l.contains("spotify")) return "Spotify"
        if (l.contains("playerpro")) return "PlayerPro"
        if (l.contains("maxmpz")) return "Poweramp"
        if (l.contains("deezer")) return "Deezer"
        if (l.contains("vlc")) return "VLC"
        if (l.contains("com.android.music")) return "Música"
        val s = a.substring(0, a.lastIndexOf('.'))
        val p = s.split(Regex("\\."))
        val n = if (p.size > 1) p[1] else p[0]
        return n.substring(0, 1).uppercase(Locale.getDefault()) + n.substring(1)
    }

    private fun emit(t: Track) {
        ui.post { listener.onTrack(t) }
    }

    // ── pantalla de control remoto del sistema ──
    private fun registerDisplay() {
        if (android.os.Build.VERSION.SDK_INT < 14 || android.os.Build.VERSION.SDK_INT > 18) return
        try {
            val rcd = Class.forName("android.media.IRemoteControlDisplay")
            display = Class.forName("com.stradaos.launcher.RcDisplay").getConstructor(RcCallback::class.java).newInstance(Display())
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            try {
                AudioManager::class.java.getMethod("registerRemoteControlDisplay", rcd).invoke(am, display)
            } catch (e: NoSuchMethodException) {
                AudioManager::class.java.getMethod("registerRemoteControlDisplay", rcd, Integer.TYPE, Integer.TYPE)
                    .invoke(am, display, 300, 300)
            }
            try { // pedir carátula (Android 4.0–4.2)
                AudioManager::class.java.getMethod("remoteControlDisplayUsesBitmapSize", rcd, Integer.TYPE, Integer.TYPE)
                    .invoke(am, display, 300, 300)
            } catch (ignored: Throwable) { }
        } catch (e: Throwable) {
            display = null
        }
    }

    private fun unregisterDisplay() {
        if (display == null) return
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            AudioManager::class.java.getMethod("unregisterRemoteControlDisplay", Class.forName("android.media.IRemoteControlDisplay")).invoke(am, display)
        } catch (ignored: Throwable) { }
        display = null
    }

    private fun sourceFrom(pi: PendingIntent): String? {
        return try {
            val pkg = pi.targetPackage
            val pm = ctx.packageManager
            pm.getApplicationLabel(pm.getApplicationInfo(pkg ?: return null, 0)).toString()
        } catch (e: Throwable) {
            null
        }
    }

    private fun fromMeta(m: Bundle?): Track {
        val t = Track()
        t.origin = "rcc"
        t.source = lastSource
        if (m != null) {
            t.title = m.getString("7")                        // TITLE
            t.artist = m.getString("2")                       // ARTIST
            if (t.artist == null) t.artist = m.getString("13") // ALBUMARTIST
            t.album = m.getString("1")                        // ALBUM
            try {
                val d = m.getLong("9", -1)
                if (d > 0) t.durationMs = d
            } catch (ignored: Throwable) { }
        }
        return t
    }

    private inner class Display : RcCallback {
        override fun clientId(pi: PendingIntent?, clearing: Boolean) {
            try {
                if (clearing) {
                    lastSource = null
                    lastMeta = null
                    val t = Track()
                    t.origin = "rcc"
                    t.clear = true
                    t.artSet = true
                    emit(t)
                } else if (pi != null) {
                    lastSource = sourceFrom(pi)
                }
            } catch (ignored: Throwable) { }
        }

        override fun playbackState(state: Int, pos: Long) {
            try {
                val tr = fromMeta(lastMeta)
                tr.playing = state == 3 || state == 4 || state == 5 || state == 8
                if (pos >= 0) tr.positionMs = pos
                emit(tr)
            } catch (ignored: Throwable) { }
        }

        override fun metadata(m: Bundle?) {
            try {
                lastMeta = m
                emit(fromMeta(m))
            } catch (ignored: Throwable) { }
        }

        override fun artwork(b: Bitmap?) {
            try {
                val t = fromMeta(lastMeta)
                t.art = if (b == null) null else b.copy(Bitmap.Config.ARGB_8888, false)
                t.artSet = true
                emit(t)
            } catch (ignored: Throwable) { }
        }

        override fun allMetadata(m: Bundle?, b: Bitmap?) {
            try {
                lastMeta = m
                val t = fromMeta(m)
                t.art = if (b == null) null else b.copy(Bitmap.Config.ARGB_8888, false)
                t.artSet = true
                emit(t)
            } catch (ignored: Throwable) { }
        }
    }

    companion object {
        private val ACTIONS = arrayOf(
            // reproductores
            "com.android.music.metachanged", "com.android.music.playstatechanged",
            "com.android.music.playbackcomplete", "com.android.music.queuechanged",
            "com.spotify.music.metadatachanged", "com.spotify.music.playbackstatechanged",
            "com.tbig.playerpro.metachanged", "com.tbig.playerpro.playstatechanged",
            "com.maxmpz.audioplayer.TRACK_CHANGED", "com.maxmpz.audioplayer.STATUS_CHANGED",
            "com.htc.music.metachanged", "com.htc.music.playstatechanged",
            "com.sec.android.app.music.metachanged", "com.miui.player.metachanged",
            "com.andrew.apollo.metachanged", "com.andrew.apollo.playstatechanged",
            "com.jrtstudio.AnotherMusicPlayer.metachanged", "com.jrtstudio.music.metachanged",
            "com.doubleTwist.androidPlayer.metachanged", "com.real.IMP.metachanged",
            "com.amazon.mp3.metachanged", "fm.last.android.metachanged",
            "deezer.android.app.metachanged", "com.lge.music.metachanged",
            "com.sonyericsson.music.metachanged", "com.rdio.android.metachanged",
            "com.samsung.sec.android.MusicPlayer.metachanged", "com.nullsoft.winamp.metachanged",
            "org.videolan.vlc.metachanged",
            // Bluetooth (AVRCP) de Android y de radios chinas conocidas
            "android.bluetooth.avrcp-controller.profile.action.TRACK_EVENT",
            "com.android.bluetooth.a2dpsink.action.METADATA_CHANGED",
            "com.android.music.bluetooth.metachanged",
            "com.microntek.music.report", "com.microntek.bt.report",
            "com.syu.bt.music.id3", "com.syu.ms.bt.id3",
            "com.goodocom.gocsdk.music.info", "com.goodocom.gocsdk.action.MUSIC_INFO",
            "com.ts.bt.music.info", "com.fyt.bt.music.id3",
            "com.autochips.bluetooth.MUSIC_INFO", "com.autochips.bt.music.id3",
            "com.nwd.action.ACTION_BT_MUSIC_ID3"
        )

        // ── Bluetooth de esta pantalla (Autochips AC8227 / apps Clinkway "com.clw") ──
        private const val AVRCP = "com.autochips.bluetooth.avrcpct.AvrcpCtPlayerUtility."
        private const val AVRCP_MEDIA = AVRCP + "action.ACTION_MEDIA_DATA_UPDATE"
        private const val AVRCP_PLAYBACK = AVRCP + "action.ACTION_PLAYBACK_DATA_UPDATE"
        private const val CLW_INFO = "com.clw.intent.MEDIA_INFO"
        private const val CLW_STATE = "com.clw.intent.MEDIA_PLAY_STATE"
        private const val CLW_TIME = "com.clw.intent.MEDIA_PLAY_TIME_INFO"
        private const val CLW_IMAGE = "com.clw.intent.MEDIA_PLAY_IMAGE_INFO"

        // ── Bluetooth del sistema (AVRCP de Android 5+): para el diagnóstico ──
        @JvmField var avrcpLast: String = "ninguno"
        @JvmField var avrcpAt: Long = 0
        @JvmField var avrcpCount: Int = 0

        private fun str(x: Bundle, vararg keys: String): String? {
            for (k in keys) {
                val o = x.get(k)
                if (o is String) {
                    val s = o.trim()
                    if (s.length > 0 && !"Not Provided".equals(s, true) && !"unknown".equals(s, true)) return s
                }
            }
            return null
        }

        private fun num(x: Bundle, vararg keys: String): Long {
            for (k in keys) {
                val o = x.get(k)
                if (o is Number) return o.toLong()
                if (o is String) try { return o.trim().toLong() } catch (ignored: Exception) { }
            }
            return -1
        }

        private fun bool(o: Any?): Boolean? {
            if (o is Boolean) return o
            if (o is Number) {
                val v = o.toInt()
                return v == 1 || v == 3
            }
            if (o is String) return "true".equals(o, true) || "1" == o || "playing".equals(o, true)
            return null
        }
    }
}
