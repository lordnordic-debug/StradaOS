package com.stradaos.launcher

import java.util.Collections
import java.util.HashSet
import java.util.Locale
import java.util.Set

/**
 * 2.30 (#50): apps de Android Auto / CarPlay con una notificación activa (ZLink, AutoKit, Open Headunit…), que llena
 * MediaListener. Va en una clase aparte y simple porque MediaListener extiende NotificationListenerService, que no existe
 * en Android 4.1 y 4.2: tocarla desde ahí cierra la app.
 */
object Projection {
    /** Todas las apps de proyección con notificación (para el diagnóstico). */
    @JvmField
    val any: MutableSet<String> = Collections.synchronizedSet(HashSet())

    /** Las mismas, solo con notificación multimedia (están reproduciendo algo del celular). Es la que usa ▶. */
    @JvmField
    val media: MutableSet<String> = Collections.synchronizedSet(HashSet())

    @JvmStatic
    fun isProjection(pkg: String?): Boolean {
        if (pkg == null) return false
        val p = pkg.lowercase(Locale.US)
        if (p == Main.PKG_HUR || p == "gb.xxy.hr") return true
        for (k in arrayOf(
            "zlink", "carlink", "autokit", "carplay", "phonemirror",
            "speedplay", "tlink.", "androidauto", "android.projection"
        )) {
            if (p.contains(k)) return true
        }
        return false
    }

    @JvmStatic
    fun clear() {
        any.clear()
        media.clear()
    }

    @JvmStatic
    fun describe(s: MutableSet<String>): String = synchronized(s) { if (s.isEmpty()) "ninguna" else s.toString() }
}
