package com.stradaos.launcher

import android.content.Context
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * Guía del escáner OBD-II (2.26): textos cortos dentro del launcher, sin internet, en el idioma elegido.
 *
 * Cada idioma tiene su archivo en assets/guide/obd-LANG.txt (si falta, se usa el inglés y después el español).
 * Formato, una línea por elemento:
 *   # comentario
 *   == id | Título | Resumen corto (se ve en el índice)
 *   ### Subtítulo
 *   - Viñeta
 *   >> acción | Texto del botón      (acciones: obd_conn, obd_alerts, obd_codes, obd_live, obd_ai, demo, panel)
 *   Cualquier otra línea es un párrafo.
 * Los textos ya vienen traducidos: no pasan por I18n.t.
 */
object ObdGuide {
    const val PARA = 0
    const val BULLET = 1
    const val SUBHEAD = 2
    const val ACTION = 3

    class Item {
        @JvmField
        var type = 0

        @JvmField
        var text: String? = null

        @JvmField
        var action: String? = null
    }

    class Section {
        @JvmField
        var id = ""

        @JvmField
        var title = ""

        @JvmField
        var sub = ""

        @JvmField
        val items = ArrayList<Item>()
    }

    private var cachedLang: String? = null
    private var cached: MutableList<Section>? = null

    @JvmStatic
    @Synchronized
    fun load(c: Context): MutableList<Section> {
        val lang = I18n.lang
        val hit = cached
        if (hit != null && lang == cachedLang) return hit
        var out = read(c, lang)
        if (out.isEmpty() && lang != "en") out = read(c, "en")
        if (out.isEmpty()) out = read(c, "es")
        cached = out
        cachedLang = lang
        return out
    }

    @JvmStatic
    fun get(c: Context, id: String): Section? {
        for (s in load(c)) if (s.id == id) return s
        return null
    }

    /** La sección que sigue (null si es la última). */
    @JvmStatic
    fun next(c: Context, id: String): Section? {
        val all = load(c)
        for (i in 0 until all.size - 1) if (all[i].id == id) return all[i + 1]
        return null
    }

    private fun read(c: Context, lang: String): MutableList<Section> {
        val out = ArrayList<Section>()
        try {
            val r = BufferedReader(InputStreamReader(c.assets.open("guide/obd-$lang.txt"), "UTF-8"))
            var cur: Section? = null
            var line = r.readLine()
            while (line != null) {
                val text = line.trim()
                if (text.isEmpty() || text.startsWith("#") && !text.startsWith("###")) {
                    line = r.readLine()
                    continue
                }
                if (text.startsWith("==")) {
                    cur = parseSection(text)
                    out.add(cur)
                    line = r.readLine()
                    continue
                }
                val section = cur
                if (section != null) section.items.add(parseItem(text))
                line = r.readLine()
            }
            r.close()
        } catch (e: Throwable) {
            if (lang != "en") Guard.log("Guía OBD sin el idioma $lang: $e")
        }
        return out
    }

    private fun parseSection(text: String): Section {
        val p = text.substring(2).split("|", limit = 3)
        val section = Section()
        section.id = p[0].trim()
        section.title = if (p.size > 1) p[1].trim() else section.id
        section.sub = if (p.size > 2) p[2].trim() else ""
        return section
    }

    private fun parseItem(text: String): Item {
        val it = Item()
        when {
            text.startsWith("###") -> {
                it.type = SUBHEAD
                it.text = text.substring(3).trim()
            }
            text.startsWith(">>") -> {
                val p = text.substring(2).split("|", limit = 2)
                it.type = ACTION
                it.action = p[0].trim()
                it.text = if (p.size > 1) p[1].trim() else it.action
            }
            text.startsWith("- ") -> {
                it.type = BULLET
                it.text = text.substring(2).trim()
            }
            else -> {
                it.type = PARA
                it.text = text
            }
        }
        it.text = it.text?.replace("\\n", "\n")
        return it
    }
}
