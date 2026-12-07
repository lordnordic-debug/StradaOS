package com.stradaos.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.content.res.Resources
import android.graphics.drawable.Drawable
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.InputStream
import java.util.ArrayList
import java.util.HashMap
import java.util.HashSet

/**
 * Packs de íconos instalados (2.19, Reinaldo, MIGSGx #12): el formato estándar de ADW/Nova/Apex/GO, un archivo
 * «appfilter.xml» que dice qué dibujo usar para cada app. Solo se cambian las apps que el pack conoce; las demás
 * quedan con su ícono de siempre. Funciona desde Android 4.1 (sin APIs nuevas).
 */
class IconPack private constructor(@JvmField val pkg: String, private val res: Resources) {

    private val byComponent = HashMap<String, String>()
    private val byPackage = HashMap<String, String>()
    private val cache = HashMap<String, Drawable?>()

    companion object {
        @JvmField
        val ACTIONS = arrayOf(
            "org.adw.launcher.THEMES", "com.novalauncher.THEME", "com.gau.go.launcherex.theme",
            "com.anddoes.launcher.THEME", "com.teslacoilsw.launcher.THEME",
        )

        private var cached: IconPack? = null

        /** Packs instalados: {paquete, nombre}. */
        @JvmStatic
        fun installed(c: Context): MutableList<Array<String>> {
            val pm = c.packageManager
            val out = ArrayList<Array<String>>()
            val seen = HashSet<String>()
            for (a in ACTIONS) {
                val list = try {
                    pm.queryIntentActivities(Intent(a), 0)
                } catch (e: Throwable) {
                    continue
                }
                if (list == null) continue
                for (r in list) {
                    val p = r.activityInfo.packageName
                    if (!seen.add(p)) continue
                    val label: String = try {
                        r.activityInfo.applicationInfo.loadLabel(pm).toString()
                    } catch (e: Throwable) {
                        p
                    }
                    out.add(arrayOf(p, label))
                }
            }
            return out
        }

        /** El pack elegido (se carga una vez y queda en memoria); null si no hay o no se pudo leer. */
        @JvmStatic
        fun get(c: Context, pkg: String?): IconPack? {
            if (pkg == null || pkg.isEmpty()) return null
            val cachedPack = cached
            if (cachedPack != null && cachedPack.pkg == pkg) return cachedPack
            try {
                val p = IconPack(pkg, c.packageManager.getResourcesForApplication(pkg))
                p.parse(c)
                if (p.byComponent.isEmpty()) return null
                cached = p
                return p
            } catch (e: Throwable) {
                Guard.log("Pack de íconos " + pkg + ": " + e)
                return null
            }
        }
    }

    fun size(): Int = byComponent.size

    @Throws(Exception::class)
    private fun parse(c: Context) {
        var x: XmlPullParser? = null
        var input: InputStream? = null
        val id = res.getIdentifier("appfilter", "xml", pkg)
        if (id != 0) x = res.getXml(id)
        else {
            try {
                input = res.assets.open("appfilter.xml")
                val f = XmlPullParserFactory.newInstance()
                x = f.newPullParser()
                x.setInput(input, "UTF-8")
            } catch (e: Throwable) {
                x = null
            }
        }
        val parser = x ?: return
        try {
            var ev = parser.eventType
            while (ev != XmlPullParser.END_DOCUMENT) {
                if (ev == XmlPullParser.START_TAG && "item" == parser.name) {
                    val comp = parser.getAttributeValue(null, "component")
                    val draw = parser.getAttributeValue(null, "drawable")
                    if (comp != null && draw != null && draw.isNotEmpty()) {
                        // «ComponentInfo{paquete/Actividad}»
                        val a = comp.indexOf('{')
                        val b = comp.lastIndexOf('}')
                        if (a >= 0 && b > a) {
                            val flat = comp.substring(a + 1, b).trim()
                            val slash = flat.indexOf('/')
                            if (slash > 0) {
                                val p = flat.substring(0, slash)
                                var cls = flat.substring(slash + 1)
                                if (cls.startsWith(".")) cls = p + cls
                                byComponent["$p/$cls"] = draw
                                if (!byPackage.containsKey(p)) byPackage[p] = draw
                            }
                        }
                    }
                }
                ev = parser.next()
            }
        } finally {
            if (input != null) try {
                input.close()
            } catch (ignored: Throwable) {
            }
        }
    }

    /** Dibujo del pack para esa actividad (o, si no está exacta, para su app); null si el pack no la tiene. */
    fun icon(cn: ComponentName?): Drawable? {
        if (cn == null) return null
        var cls = cn.className
        if (cls.startsWith(".")) cls = cn.packageName + cls
        var name = byComponent[cn.packageName + "/" + cls]
        if (name == null) name = byPackage[cn.packageName]
        if (name == null) return null
        if (cache.containsKey(name)) return cache[name]
        var d: Drawable? = null
        try {
            var id = res.getIdentifier(name, "drawable", pkg)
            if (id == 0) id = res.getIdentifier(name, "mipmap", pkg)
            if (id != 0) d = res.getDrawable(id)
        } catch (e: Throwable) {
            d = null
        }
        cache[name] = d
        return d
    }
}
