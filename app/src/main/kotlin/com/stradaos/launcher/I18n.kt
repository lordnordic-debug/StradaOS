package com.stradaos.launcher

import android.content.Context
import android.content.SharedPreferences
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.ArrayList
import java.util.Comparator
import java.util.HashMap
import java.util.HashSet
import java.util.Locale
import java.util.regex.Matcher
import java.util.regex.Pattern

/**
 * Idiomas de StradaOS (español, inglés, portugués, italiano, alemán, malayo, árabe, turco, francés, chino, húngaro, polaco, ruso). El código se escribe en español y cada texto se traduce al
 * mostrarse (tv(), toast(), ventanas TB, etc.) buscándolo en assets/i18n/LANG.txt.
 *
 * Formato del archivo: una línea por texto, «español<TAB>traducción». «\n» representa un salto de línea.
 * Un texto con {} es un patrón: «Guardado: {}<TAB>Saved: {}». Lo que va en {} también se traduce si está en la
 * tabla. En la traducción, {1}, {2}… permiten cambiar el orden. Si un texto no está en la tabla queda en español.
 */
object I18n {
    @JvmField
    val CODES = arrayOf("es", "en", "pt", "it", "de", "ms", "ar", "tr", "fr", "zh", "hu", "pl", "ru")

    @JvmField
    val NAMES = arrayOf("Español", "English", "Português", "Italiano", "Deutsch", "Melayu", "العربية", "Türkçe", "Français", "中文", "Magyar", "Polski", "Русский")

    @JvmField
    var lang = "es"

    @JvmField
    var loc = Locale("es", "CO")

    /** Locale de los números: en árabe se usan dígitos latinos (0-9), no ٠-٩. */
    @JvmField
    var num: Locale = loc

    private val map = HashMap<String, String>()
    private val pats = ArrayList<Pat>()
    private val cache = HashMap<String, String>()

    /** Solo en StradaOS Prueba: anota en el logcat (StradaI18n) cada texto que quedó sin traducir. */
    private var audit = false
    private val missed = HashSet<String>()
    private val WORD: Pattern = Pattern.compile("[a-záéíóúñ]{3,}")

    private class Pat {
        lateinit var re: Pattern
        lateinit var out: String
        var lit = 0   // letras fijas: se prueban primero los patrones más específicos
    }

    /** Idioma guardado («auto», «es», «en», «pt», «it», «de», «ms», «ar», «tr», «fr», «zh», «hu»). Instalaciones anteriores a los idiomas siguen en español. */
    @JvmStatic
    fun pref(p: SharedPreferences): String {
        var v: String? = p.getString("lang", null)
        if (v == null) {
            v = if (p.getBoolean("setup_done", false)) "es" else "auto"
            p.edit().putString("lang", v).apply()
        }
        return v
    }

    /** Idioma del sistema si es uno de los disponibles; si no, inglés. */
    @JvmStatic
    fun system(): String {
        val l = Locale.getDefault().language
        for (c in CODES) if (c == l) return l
        return "en"
    }

    @JvmStatic
    fun init(c: Context, p: SharedPreferences) {
        val v = pref(p)
        set(c, if ("auto" == v) system() else v)
    }

    @JvmStatic
    @Synchronized
    fun set(c: Context?, code: String?) {
        var cd = code ?: "es"
        lang = cd
        audit = c != null && c.packageName.endsWith(".debug")
        missed.clear()
        loc = when (cd) {
            "en" -> Locale.US
            "pt" -> Locale("pt", "BR")
            "it" -> Locale.ITALY
            "de" -> Locale.GERMANY
            "ms" -> Locale("ms", "MY")
            "ar" -> Locale("ar")
            "tr" -> Locale("tr", "TR")
            "fr" -> Locale.FRANCE
            "zh" -> Locale.SIMPLIFIED_CHINESE
            "hu" -> Locale("hu", "HU")
            "pl" -> Locale("pl", "PL")
            "ru" -> Locale("ru", "RU")
            else -> Locale("es", "CO")
        }
        num = if ("ar" == cd) Locale.US else loc
        map.clear()
        pats.clear()
        cache.clear()
        if ("es" == cd) return
        try {
            val r = BufferedReader(InputStreamReader(c!!.assets.open("i18n/" + cd + ".txt"), "UTF-8"))
            var line = r.readLine()
            while (line != null) {
                if (line.isEmpty() || line.startsWith("#")) {
                    line = r.readLine()
                    continue
                }
                val tab = line.indexOf('\t')
                if (tab <= 0) {
                    line = r.readLine()
                    continue
                }
                val k = line.substring(0, tab).replace("\\n", "\n")
                val t = line.substring(tab + 1).replace("\\n", "\n")
                if (k.contains("{}")) addPattern(k, t) else map[k] = t
                line = r.readLine()
            }
            r.close()
        } catch (e: Throwable) {
            Guard.log("No se pudo cargar el idioma " + cd + ": " + e)
        }
        pats.sortWith(Comparator { a, b -> b.lit - a.lit })
    }

    private fun addPattern(k: String, t: String) {
        val re = StringBuilder("^")
        val parts = splitPattern(k)
        var lit = 0
        for (i in parts.indices) {
            if (i > 0) re.append("(.+?)")
            re.append(Pattern.quote(parts[i]))
            lit += parts[i].length
        }
        re.append("$")
        val p = Pat()
        p.re = Pattern.compile(re.toString(), Pattern.DOTALL)
        p.out = t
        p.lit = lit
        pats.add(p)
    }

    @JvmStatic
    fun t(cs: CharSequence?): String {
        if (cs == null) return ""
        val s = cs.toString()
        if ("es" == lang || s.isEmpty()) return s
        return tr(s, 0)
    }

    /** ¿Hay traducción exacta de este texto en el idioma de ahora? (en español, siempre) */
    @JvmStatic
    @Synchronized
    fun has(s: String?): Boolean {
        if ("es" == lang || s != null && map.containsKey(s)) return true
        return s != null && tr(s, 0) != s              // con patrón («… del cilindro {}.»)
    }

    /** Texto de varias líneas (diagnósticos): se traduce cada línea por separado. */
    @JvmStatic
    fun lines(s: String?): String? {
        if (s == null || "es" == lang) return s
        val ls = splitLines(s)
        val b = StringBuilder()
        for (i in ls.indices) {
            if (i > 0) b.append('\n')
            val l = ls[i]
            // eventos con la hora adelante («12:03:11 el celular empezó a sonar»): la hora queda y se traduce el resto
            val timed = l.length > 9 && l[2] == ':' && l[5] == ':' && l[8] == ' ' && Character.isDigit(l[0])
            b.append(if (l.isEmpty()) "" else if (timed) l.substring(0, 9) + (t(l.substring(9)) ?: "") else (t(l) ?: ""))
        }
        return b.toString()
    }

    /** Texto con %s, %d… (formato de Java) traducido y luego completado. */
    @JvmStatic
    fun f(es: String, vararg args: Any?): String {
        return String.format(num, t(es) ?: es, *args)
    }

    @Synchronized
    private fun tr(s: String, depth: Int): String {
        val hit = map[s]
        if (hit != null) return hit
        if (depth > 3 || s.length > 600) return s
        val c = cache[s]
        if (c != null) return c
        var out = s
        // espacios alrededor (p. ej. «  Cerrar ✕»): se traducen sin ellos
        val trim = s.trim()
        if (trim.length != s.length && trim.isNotEmpty()) {
            val in2 = tr(trim, depth + 1)
            if (in2 != trim) out = s.replace(trim, in2)
        }
        if (out === s) {
            for (p in pats) {
                val m = p.re.matcher(s)
                if (!m.matches()) continue
                val r = p.out
                var seq = 0
                val sb = StringBuilder()
                var i = 0
                while (i < r.length) {
                    val ch = r[i]
                    if (ch == '{' && i + 1 < r.length) {
                        val close = r.indexOf('}', i)
                        if (close > i) {
                            val inner = r.substring(i + 1, close)
                            var g = -1
                            if (inner.isEmpty()) g = ++seq
                            else try {
                                g = Integer.parseInt(inner)
                            } catch (ignored: NumberFormatException) {
                            }
                            if (g >= 1 && g <= m.groupCount()) {
                                sb.append(tr(m.group(g) ?: "", depth + 1))
                                i = close + 1
                                continue
                            }
                        }
                    }
                    sb.append(ch)
                    i++
                }
                out = sb.toString()
                break
            }
        }
        if (audit && out == s && missed.size < 3000 && WORD.matcher(s).find() && missed.add(s))
            android.util.Log.w("StradaI18n", lang + "\t" + s.replace("\n", "\\n"))
        if (cache.size > 3000) cache.clear()
        cache[s] = out
        return out
    }

    /** Números enteros con el locale de los números (dígitos latinos en árabe). */
    @JvmStatic
    fun integer(v: Long): String {
        return java.text.NumberFormat.getIntegerInstance(num).format(v)
    }

    /** Fecha/hora con nombres del idioma pero dígitos latinos (en árabe, Android usaría ٠-٩). */
    @JvmStatic
    fun latin(df: java.text.DateFormat): java.text.DateFormat {
        if (num !== loc) {
            val nf = java.text.NumberFormat.getIntegerInstance(num)
            nf.isGroupingUsed = false
            df.numberFormat = nf
        }
        return df
    }

    @JvmStatic
    fun sdf(pattern: String): java.text.SimpleDateFormat {
        return latin(java.text.SimpleDateFormat(pattern, loc)) as java.text.SimpleDateFormat
    }

    /** Patrón de la fecha de la pantalla de inicio. */
    @JvmStatic
    fun datePattern(): String {
        if ("en" == lang) return "EEEE, MMMM d"
        if ("it" == lang || "fr" == lang) return "EEEE d MMMM"
        if ("de" == lang) return "EEEE, d. MMMM"
        if ("ms" == lang || "tr" == lang) return "EEEE, d MMMM"
        if ("ar" == lang) return "EEEE، d MMMM"
        if ("zh" == lang) return "EEEE, M月d日"
        if ("hu" == lang) return "MMMM d., EEEE"
        if ("pl" == lang || "ru" == lang) return "EEEE, d MMMM"
        return "EEEE, d 'de' MMMM"
    }

    /** Igual que String.split("\n", -1): conserva las líneas vacías del final. */
    private fun splitLines(s: String): Array<String> {        val out = ArrayList<String>()
        var start = 0
        for (i in s.indices) {
            if (s[i] == '\n') {
                out.add(s.substring(start, i))
                start = i + 1
            }
        }
        out.add(s.substring(start))
        return out.toTypedArray()
    }

    /** Igual que String.split("\\{\\}", -1): conserva las partes vacías (también las del final). */
    private fun splitPattern(k: String): Array<String> {
        val out = ArrayList<String>()
        var start = 0
        var i = 0
        while (i + 1 < k.length) {
            if (k[i] == '{' && k[i + 1] == '}') {
                out.add(k.substring(start, i))
                i += 2
                start = i
            } else i++
        }
        out.add(k.substring(start))
        return out.toTypedArray()
    }
}
