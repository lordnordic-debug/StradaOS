package com.stradaos.launcher

import android.app.PendingIntent
import android.graphics.Bitmap
import android.os.Bundle

/** Lo que recibe RcDisplay (pantalla de control remoto de Android 4.0–4.3). */
interface RcCallback {
    fun clientId(pi: PendingIntent?, clearing: Boolean)

    /** pos = -1 si la versión de Android no la informa. */
    fun playbackState(state: Int, pos: Long)

    fun metadata(m: Bundle?)
    fun artwork(b: Bitmap?)
    fun allMetadata(m: Bundle?, b: Bitmap?)
}
