package com.stradaos.launcher

import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.util.ArrayList

/** Pista en reproducción en Android 5+: cualquier app de música, Android Auto/CarPlay nativos, Bluetooth del sistema. */
class MediaWatcher(c: Context, l: NowPlaying.Listener) {
    private val ctx: Context = c.applicationContext
    private val listener: NowPlaying.Listener = l
    private val ui = Handler(Looper.getMainLooper())
    private var msm: MediaSessionManager? = null
    private var current: MediaController? = null

    /** Todas las sesiones activas, cada una con su escucha: si otra app empieza a sonar (p. ej. un video que
     *  se puso en segundo plano), el reproductor pasa a ella aunque la lista de sesiones no haya cambiado. */
    private val all = ArrayList<MediaController>()
    private val allCb = ArrayList<MediaController.Callback>()

    init {
        instance = this
    }

    fun start(): Boolean {
        return try {
            val m = ctx.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            msm = m
            val cn = ComponentName(ctx, MediaListener::class.java)
            m.removeOnActiveSessionsChangedListener(sessions)
            m.addOnActiveSessionsChangedListener(sessions, cn)
            pick(m.getActiveSessions(cn))
            true
        } catch (e: Throwable) {
            false   // sin "Acceso a notificaciones"
        }
    }

    fun stop() {
        try { msm?.removeOnActiveSessionsChangedListener(sessions) } catch (ignored: Throwable) { }
        val c = current
        if (c != null) try { c.unregisterCallback(cb) } catch (ignored: Throwable) { }
        current = null
        watchAll(null)
    }

    /** Escucha el estado de todas las sesiones (no solo la que se muestra). */
    private fun watchAll(list: List<MediaController>?) {
        for (i in all.indices) try { all[i].unregisterCallback(allCb[i]) } catch (ignored: Throwable) { }
        all.clear()
        allCb.clear()
        if (list == null) return
        for (m in list) {
            val c = object : MediaController.Callback() {
                override fun onPlaybackStateChanged(st: PlaybackState?) {
                    // otra app empezó a sonar y la que se muestra no: pasar a la que suena
                    val cur = current
                    if (st != null && st.state == PlaybackState.STATE_PLAYING &&
                        (cur == null || (cur.sessionToken != m.sessionToken && !playing(cur)))
                    ) {
                        switchTo(m)
                    }
                }
            }
            try {
                m.registerCallback(c, ui)
                all.add(m)
                allCb.add(c)
            } catch (ignored: Throwable) { }
        }
    }

    private fun switchTo(best: MediaController?) {
        val cur = current
        if (cur != null && best != null && cur.sessionToken == best.sessionToken) {
            emit()
            return
        }
        if (cur != null) try { cur.unregisterCallback(cb) } catch (ignored: Throwable) { }
        current = best
        val now = current
        if (now != null) now.registerCallback(cb, ui)
        emit()
    }

    private val sessions: MediaSessionManager.OnActiveSessionsChangedListener =
        object : MediaSessionManager.OnActiveSessionsChangedListener {
            override fun onActiveSessionsChanged(list: MutableList<MediaController>?) {
                pick(list)
            }
        }

    private fun pick(list: List<MediaController>?) {
        watchAll(list)
        var best: MediaController? = null
        if (list != null) {
            for (m in list) if (playing(m)) {
                best = m
                break
            }
            // nada suena: se mantiene la que se mostraba si sigue activa; si no, la primera de la lista
            if (best == null && current != null) {
                val cur = current
                if (cur != null) for (m in list) if (m.sessionToken == cur.sessionToken) {
                    best = m
                    break
                }
            }
            if (best == null && list.isNotEmpty()) best = list[0]
        }
        switchTo(best)
    }

    /** true si hay una sesión activa de cualquier app (aunque esté en pausa). */
    fun hasSession(): Boolean = current != null

    private val cb: MediaController.Callback = object : MediaController.Callback() {
        override fun onMetadataChanged(m: MediaMetadata?) {
            emit()
        }

        override fun onPlaybackStateChanged(s: PlaybackState?) {
            emit()
        }

        override fun onSessionDestroyed() {
            start()
        }
    }

    private fun emit() {
        val t = NowPlaying.Track()
        t.origin = "ms"
        val cur = current
        if (cur == null) {
            t.clear = true
            t.artSet = true
        } else {
            try {
                t.source = ctx.packageManager.getApplicationLabel(
                    ctx.packageManager.getApplicationInfo(cur.packageName, 0)
                ).toString()
            } catch (e: Throwable) {
                t.source = cur.packageName
            }
            val m = cur.metadata
            if (m != null) {
                t.title = m.getString(MediaMetadata.METADATA_KEY_TITLE)
                if (t.title == null) t.title = m.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
                t.artist = m.getString(MediaMetadata.METADATA_KEY_ARTIST)
                if (t.artist == null) t.artist = m.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)
                t.album = m.getString(MediaMetadata.METADATA_KEY_ALBUM)
                val d = m.getLong(MediaMetadata.METADATA_KEY_DURATION)
                if (d > 0) t.durationMs = d
                var art = m.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                if (art == null) art = m.getBitmap(MediaMetadata.METADATA_KEY_ART)
                if (art == null) art = m.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
                t.art = art
                t.artSet = true
            }
            val st = cur.playbackState
            if (st != null) {
                t.playing = st.state == PlaybackState.STATE_PLAYING || st.state == PlaybackState.STATE_BUFFERING
                var pos = st.position
                if (pos >= 0) {
                    if (t.playing == true && st.lastPositionUpdateTime > 0)
                        pos += ((SystemClock.elapsedRealtime() - st.lastPositionUpdateTime) * st.playbackSpeed).toLong()
                    t.positionMs = pos
                }
            }
        }
        listener.onTrack(t)
    }

    /** Controles: 1 siguiente, -1 anterior, 0 play/pausa. Devuelve false si no hay sesión. */
    fun command(which: Int): Boolean {
        val c = current ?: return false
        val tc = c.transportControls
        if (which == 1) tc.skipToNext()
        else if (which == -1) tc.skipToPrevious()
        else {
            val st = c.playbackState
            if (st != null && st.state == PlaybackState.STATE_PLAYING) tc.pause() else tc.play()
        }
        return true
    }

    companion object {
        private var instance: MediaWatcher? = null

        @JvmStatic
        fun kick(c: Context) {
            instance?.start()
        }

        private fun playing(m: MediaController): Boolean {
            return try {
                val st = m.playbackState
                st != null && (st.state == PlaybackState.STATE_PLAYING || st.state == PlaybackState.STATE_BUFFERING)
            } catch (e: Throwable) {
                false
            }
        }

        /** Para el diagnóstico: cada sesión multimedia activa (app, estado, canción). «*» = la que se muestra. */
        @JvmStatic
        fun report(): String {
            val w = instance ?: return "el lector no arrancó"
            val list: List<MediaController>?
            try {
                list = w.msm!!.getActiveSessions(ComponentName(w.ctx, MediaListener::class.java)) as List<MediaController>?
            } catch (e: Throwable) {
                return "sin acceso (" + e.javaClass.simpleName + ")"
            }
            if (list == null || list.isEmpty()) return "ninguna (ninguna app publica lo que suena)"
            val sb = StringBuilder(list.size.toString())
            for (m in list) {
                val cur = w.current
                val isCur = cur != null && cur.sessionToken == m.sessionToken
                var st = "?"
                try {
                    val p = m.playbackState
                    if (p != null) st = if (p.state == PlaybackState.STATE_PLAYING) "sonando"
                    else if (p.state == PlaybackState.STATE_PAUSED) "en pausa"
                    else if (p.state == PlaybackState.STATE_BUFFERING) "cargando" else "estado " + p.state
                } catch (ignored: Throwable) { }
                var song = "sin datos de la canción"
                try {
                    val md = m.metadata
                    if (md != null) {
                        val t = md.getString(MediaMetadata.METADATA_KEY_TITLE)
                        val a = md.getString(MediaMetadata.METADATA_KEY_ARTIST)
                        if (t != null || a != null) song = "«" + t + "» — " + a
                    }
                } catch (ignored: Throwable) { }
                sb.append("\n  ").append(if (isCur) "* " else "· ").append(m.packageName).append(": ").append(st).append(", ").append(song)
            }
            return sb.toString()
        }
    }
}
