package com.stradaos.launcher

import android.view.View
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController

/**
 * Barras del sistema en Android 11+ (2.21.1). Solo se llama cuando SDK_INT >= 30: en estas versiones la barra de
 * navegación (y la barra de tareas de las pantallas grandes en Android 12L+) se oculta con WindowInsetsController;
 * las banderas viejas de setSystemUiVisibility ya no alcanzan para la barra de tareas.
 */
class Bars private constructor() {
    companion object {
        /**
         * Versión Play, Android 15+ (targetSdk 35+ obliga el borde a borde): el contenido de la ventana deja el espacio de
         * las barras del sistema que estén a la vista y del recorte de la cámara. Con las barras ocultas el espacio es 0.
         */
        @JvmStatic
        fun edgeToEdge(a: android.app.Activity) {
            val content = a.findViewById<View>(android.R.id.content) ?: return
            content.setOnApplyWindowInsetsListener { v, ins ->
                val i = ins.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(i.left, i.top, i.right, i.bottom)
                ins
            }
            content.requestApplyInsets()
        }

        @JvmStatic
        fun navigation(w: Window, hide: Boolean) {
            val c = w.insetsController ?: return
            if (hide) {
                c.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                c.hide(WindowInsets.Type.navigationBars())
            } else {
                c.show(WindowInsets.Type.navigationBars())
            }
        }
    }
}
