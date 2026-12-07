package com.stradaos.launcher

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** «Abrir StradaOS al encender»: para pantallas que siempre arrancan en su menú de fábrica (funciona en Android 4 a 9). */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (!c.getSharedPreferences("launcher", 0).getBoolean("boot_open", false)) return
        try {
            c.startActivity(
                Intent(c, Main::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            )
        } catch (_: Throwable) {
        }
    }
}
