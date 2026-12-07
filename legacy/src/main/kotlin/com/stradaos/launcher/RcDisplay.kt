package com.stradaos.launcher

import android.app.PendingIntent
import android.graphics.Bitmap
import android.os.Bundle

/**
 * Se compila aparte (contra el stub de src/hiddenapi) y se carga por reflexión, para que el resto
 * del código nunca vea la API oculta android.media.IRemoteControlDisplay. En el equipo, la clase
 * padre es la real del sistema (Android 4.0–4.3), con su propio onTransact.
 */
class RcDisplay(private val cb: RcCallback) : android.media.IRemoteControlDisplay.Stub() {
    override fun setCurrentClientId(generationId: Int, clientMediaIntent: PendingIntent, clearing: Boolean) {
        cb.clientId(clientMediaIntent, clearing)
    }

    override fun setPlaybackState(generationId: Int, state: Int, stateChangeTimeMs: Long) {
        cb.playbackState(state, -1)
    }

    override fun setTransportControlFlags(generationId: Int, transportControlFlags: Int) {
    }

    override fun setMetadata(generationId: Int, metadata: Bundle) {
        cb.metadata(metadata)
    }

    override fun setArtwork(generationId: Int, artwork: Bitmap) {
        cb.artwork(artwork)
    }

    override fun setAllMetadata(generationId: Int, metadata: Bundle, artwork: Bitmap) {
        cb.allMetadata(metadata, artwork)
    }

    // variantes de otras versiones de Android 4.x
    fun setEnabled(e: Boolean) {
    }

    fun setCurrentClientId(
        generationId: Int,
        clientMediaIntent: PendingIntent,
        clearing: Boolean,
        x: Boolean
    ) {
        cb.clientId(clientMediaIntent, clearing)
    }

    fun setPlaybackState(
        generationId: Int,
        state: Int,
        stateChangeTimeMs: Long,
        pos: Long,
        speed: Float
    ) {
        cb.playbackState(state, pos)
    }
}
