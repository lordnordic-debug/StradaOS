package com.stradaos.launcher

import android.content.Intent
import android.media.MediaMetadata
import android.media.session.PlaybackState
import android.os.Bundle
import android.os.SystemClock

/**
 * Android 5+ (solo se llama ahí): la canción que manda el Bluetooth del sistema (AVRCP) en el aviso
 * «android.bluetooth.avrcp-controller.profile.action.TRACK_EVENT». Trae la canción como MediaMetadata y el estado
 * como PlaybackState (no como textos), por eso antes StradaOS lo recibía pero no lo entendía (issue #5: pantallas
 * HCN con el celular por Bluetooth o con Android Auto inalámbrico por ZLink, que manda la canción por AVRCP).
 */
class AvrcpMeta private constructor() {
    companion object {
        const val ACTION = "android.bluetooth.avrcp-controller.profile.action.TRACK_EVENT"
        const val EXTRA_METADATA = "android.bluetooth.avrcp-controller.profile.extra.METADATA"
        const val EXTRA_PLAYBACK = "android.bluetooth.avrcp-controller.profile.extra.PLAYBACK"
        const val META = 1
        const val STATE = 2

        /** Llena la pista con lo que traiga el aviso: devuelve META y/o STATE según lo que traía (0 = nada). */
        @JvmStatic
        fun fill(x: Bundle, t: NowPlaying.Track): Int {
            var got = 0
            val m = x.get(EXTRA_METADATA)
            if (m is MediaMetadata) {
                t.title = clean(m.getString(MediaMetadata.METADATA_KEY_TITLE))
                t.artist = clean(m.getString(MediaMetadata.METADATA_KEY_ARTIST))
                if (t.artist == null) t.artist = clean(m.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST))
                t.album = clean(m.getString(MediaMetadata.METADATA_KEY_ALBUM))
                val d = m.getLong(MediaMetadata.METADATA_KEY_DURATION)
                if (d > 0) t.durationMs = d
                got = got or META
            }
            val p = x.get(EXTRA_PLAYBACK)
            if (p is PlaybackState) {
                val s = p.state
                if (s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING ||
                    s == PlaybackState.STATE_FAST_FORWARDING || s == PlaybackState.STATE_REWINDING
                ) {
                    t.playing = true
                } else if (s == PlaybackState.STATE_PAUSED || s == PlaybackState.STATE_STOPPED) {
                    t.playing = false
                }
                var pos = p.position
                if (pos >= 0) {
                    if (t.playing == true && p.lastPositionUpdateTime > 0) {
                        val ago = SystemClock.elapsedRealtime() - p.lastPositionUpdateTime
                        if (ago > 0 && ago < 60000) {
                            pos += (ago * if (p.playbackSpeed > 0) p.playbackSpeed else 1f).toLong()
                        }
                    }
                    t.positionMs = pos
                }
                got = got or STATE
            }
            return got
        }

        private fun clean(v: String?): String? {
            if (v == null) return null
            val s = v.trim()
            return if (s.isEmpty() || "Not Provided".equals(s, ignoreCase = true) ||
                "unknown".equals(s, ignoreCase = true)
            ) null else s
        }

        /** Pruebas (StradaOS Prueba): arma el mismo aviso que manda el sistema. estado: 3 sonando, 2 en pausa. */
        @JvmStatic
        fun testIntent(title: String?, artist: String?, state: Int, posMs: Long, durMs: Long): Intent {
            val i = Intent(ACTION)
            if (title != null) {
                val b = MediaMetadata.Builder()
                    .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                    .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                if (durMs > 0) b.putLong(MediaMetadata.METADATA_KEY_DURATION, durMs)
                i.putExtra(EXTRA_METADATA, b.build())
            }
            if (state >= 0) {
                i.putExtra(
                    EXTRA_PLAYBACK,
                    PlaybackState.Builder()
                        .setState(state, posMs, 1f, SystemClock.elapsedRealtime())
                        .build()
                )
            }
            return i
        }
    }
}
