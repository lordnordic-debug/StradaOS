package com.stradaos.launcher

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Notification
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Parcelable
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import java.util.ArrayList
import java.util.HashSet
import java.util.Locale
import java.util.regex.Matcher
import java.util.regex.Pattern

/**
 * Lee SOLO la notificación de Open Headunit (pista + carátula de Android Auto).
 * Hay que activarlo una vez en Ajustes → Accesibilidad → "Carátula de Android Auto".
 */
class NotifArt : AccessibilityService() {

    interface Listener {
        fun onAaNotification(art: Bitmap?, texts: List<String>)
    }

    /*
     * Pista leída de la notificación multimedia de Open Headunit: título, artista, «mm:ss / mm:ss» y el botón
     * del medio («Pausa» = sonando). Sirve cuando el celular de Android Auto NO está emparejado por Bluetooth:
     * ahí la notificación es la única fuente de la canción.
     */

    /** Lo que se saca de los textos de la notificación. */
    private class Parsed {
        var title: String? = null
        var sub: String? = null
        val others: MutableList<String> = ArrayList()
        val buttons: MutableList<String> = ArrayList()
    }

    override fun onServiceConnected() {
        running = true
        self = this
        applyGuard()
    }

    // ───── 2.47: «Volver a StradaOS si aparece el menú de fábrica» (pantallas que no respetan el launcher elegido) ─────

    /** Vuelve a leer el ajuste: con la vuelta activa escucha también las ventanas que se abren (de todas las apps). */
    private fun applyGuard() {
        try {
            val info = serviceInfo ?: return
            val on = guardOn(this)
            if (on) {
                info.eventTypes = AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                info.packageNames = null
                homes = otherHomes(this)
            } else {
                info.eventTypes = AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED
                info.packageNames = arrayOf("com.andrerinas.headunitrevived")
            }
            serviceInfo = info
        } catch (ignored: Throwable) { }
    }

    private fun onWindow(e: AccessibilityEvent) {
        val pkg = "" + e.packageName
        if (packageName == pkg) {
            factoryAllowed = false
            return
        }
        if (factoryAllowed || !homes.contains(pkg + "/" + e.className) || !guardOn(this)) return
        val now = SystemClock.elapsedRealtime()
        if (now - guardAt < 1500) return
        guardAt = now
        guardCount++
        try {
            startActivity(
                Intent(this, Main::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            )
            BtBridge.log("Inicio: apareció " + pkg + " y se volvió a StradaOS")
        } catch (ignored: Throwable) { }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        running = false
        self = null
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(e: AccessibilityEvent?) {
        val event = e ?: return
        try {
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                onWindow(event)
                return
            }
            if (event.eventType != AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) return
            if ("com.andrerinas.headunitrevived" != "" + event.packageName) return
            val p = event.parcelableData
            if (p !is Notification) return
            val n = p
            val texts = ArrayList<String>()
            val pr = Parsed()
            for (cs in event.text) if (cs != null && cs.isNotEmpty()) texts.add(cs.toString())
            collect(n.contentView, texts, pr)
            try { collect(n.bigContentView, texts, pr) } catch (ignored: Throwable) { }
            n.tickerText?.let { texts.add(it.toString()) }
            readExtras(n, pr)
            // Open Headunit también avisa la navegación, el arranque, etc. Solo sirve la de música:
            // trae carátula, el tiempo «mm:ss / mm:ss» o los botones anterior/pausa/siguiente.
            val act = actionTitles(n)
            var progress = false
            for (t in texts) if (PROGRESS_FULL.matcher(t.trim()).matches()) progress = true
            val sub = pr.sub
            if (sub != null && PROGRESS.matcher(sub.trim()).matches()) progress = true
            if (n.largeIcon == null && !progress && act.size < 3 && pr.buttons.size < 3) return
            parse(pr, texts, act)
            lastArt = n.largeIcon
            lastTexts = texts
            lastAt = SystemClock.elapsedRealtime()
            listener?.onAaNotification(lastArt, texts)
        } catch (ignored: Throwable) { }
    }

    private fun collect(rv: RemoteViews?, out: MutableList<String>, pr: Parsed) {
        if (rv == null) return
        try {
            val parent = FrameLayout(this)
            val v = rv.apply(this, parent)
            walk(v, out, pr)
        } catch (ignored: Throwable) { }
    }

    private fun walk(v: View, out: MutableList<String>, pr: Parsed) {
        if (v is TextView) {
            val t = v.text
            if (t != null && t.isNotEmpty()) {
                val s = t.toString()
                out.add(s)
                val id = v.id
                if (v is Button) pr.buttons.add(s)
                else if (id == android.R.id.title) {
                    if (pr.title == null) pr.title = s
                } else if (id != 0 && id == sysId("time")) { /* hora del sistema */
                } else if (v.javaClass.name.contains("DateTimeView") || v is Chronometer) {
                } else pr.others.add(s)
            }
        } else if (v is ViewGroup) {
            for (i in 0 until v.childCount) walk(v.getChildAt(i), out, pr)
        }
    }

    override fun onInterrupt() {
    }

    companion object {
        @JvmField var listener: Listener? = null
        @JvmField var lastArt: Bitmap? = null
        @JvmField var lastTexts: List<String> = ArrayList()
        @JvmField var lastAt: Long = 0
        @JvmField var running: Boolean = false
        @JvmField var lastTitle: String? = null
        @JvmField var lastArtist: String? = null
        @JvmField var lastPosMs: Long = -1
        @JvmField var lastDurMs: Long = -1
        @JvmField var lastPlaying: Boolean? = null

        private val PROGRESS: Pattern = Pattern.compile("^(\\d{1,3}):(\\d{2})(?:\\s*/\\s*(\\d{1,3}):(\\d{2}))?$")
        private val PROGRESS_FULL: Pattern = Pattern.compile("^\\d{1,3}:\\d{2}\\s*/\\s*\\d{1,3}:\\d{2}$")

        // Textos del botón del medio en los idiomas de Open Headunit.
        private val PAUSE = arrayOf("pause", "pausa", "pausar", "pauze", "pauza", "pauză", "пауза", "pozastavit",
            "szünet", "jeda", "duraklat", "tạm dừng", "暫停", "暂停", "一時停止", "일시중지", "إيقاف مؤقت", "रोकें",
            "หยุดชั่วคราว", "პაუზა")
        private val PLAY = arrayOf("play", "reproducir", "wiedergabe", "lecture", "riproduci", "afspelen",
            "odtwórz", "reproduzir", "redare", "воспроизвести", "відтворити", "přehrát", "lejátszás", "putar", "oynat",
            "phát", "播放", "再生", "재생", "تشغيل", "चलाएं", "เล่น", "დაკვრა")

        private var self: NotifArt? = null

        /** true mientras el usuario abrió el launcher de fábrica desde StradaOS (Salir de StradaOS): no se le saca de ahí. */
        @JvmField @Volatile var factoryAllowed: Boolean = false
        @JvmField @Volatile var guardAt: Long = 0
        @JvmField @Volatile var guardCount: Int = 0

        /** «paquete/actividad» de las otras pantallas de inicio; solo esas ventanas cuentan (no sus otras pantallas ni ventanitas). */
        @JvmField @Volatile var homes: HashSet<String> = HashSet()

        /** StradaOS abre otra app: si es el launcher de fábrica (Salir de StradaOS, el cajón de apps), se deja ahí. */
        @JvmStatic
        fun noteLaunch(i: Intent?) {
            if (i == null || homes.isEmpty()) return
            try {
                val p = if (i.component != null) i.component!!.packageName else i.`package`
                if (p == null && i.categories != null && i.categories!!.contains(Intent.CATEGORY_HOME)) {
                    factoryAllowed = true
                    return
                }
                if (p != null) for (h in homes) if (h.startsWith("$p/")) {
                    factoryAllowed = true
                    return
                }
            } catch (ignored: Throwable) { }
        }

        @JvmStatic
        fun guardOn(c: Context): Boolean {
            return !Canal.PLAY && c.getSharedPreferences("launcher", 0).getBoolean("home_guard", false)
        }

        @JvmStatic
        fun refresh() {
            val s = self
            if (s != null && running) s.applyGuard()
        }

        /** Actividades («paquete/clase») de las otras pantallas de inicio (el launcher de fábrica). */
        @JvmStatic
        fun otherHomes(c: Context): HashSet<String> {
            val out = HashSet<String>()
            try {
                val i = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                for (r in c.packageManager.queryIntentActivities(i, 0)) {
                    val p = r.activityInfo.packageName
                    val n = r.activityInfo.name
                    if (c.packageName == p || p.startsWith("com.stradaos.") || n.endsWith("FallbackHome")
                        || "com.android.provision" == p || "com.android.settings" == p || r.priority < 0
                    ) continue
                    out.add("$p/$n")
                    if (r.activityInfo.targetActivity != null) out.add(p + "/" + r.activityInfo.targetActivity)
                }
            } catch (ignored: Throwable) { }
            return out
        }

        private fun sysId(name: String): Int {
            return try {
                android.content.res.Resources.getSystem().getIdentifier(name, "id", "android")
            } catch (e: Throwable) {
                0
            }
        }

        /** Android 4.4+: título, texto y subtexto vienen ordenados en los extras. */
        private fun readExtras(n: Notification, pr: Parsed) {
            try {
                val b: Bundle? = if (android.os.Build.VERSION.SDK_INT >= 19) n.extras else {
                    val f = Notification::class.java.getDeclaredField("extras")
                    f.isAccessible = true
                    f.get(n) as? Bundle
                }
                if (b == null) return
                val ti = b.getCharSequence("android.title")
                val tx = b.getCharSequence("android.text")
                val su = b.getCharSequence("android.subText")
                if (ti != null && ti.isNotEmpty()) pr.title = ti.toString()
                if (tx != null && tx.isNotEmpty()) pr.others.add(0, tx.toString())
                if (su != null && su.isNotEmpty()) pr.sub = su.toString()
            } catch (ignored: Throwable) { }
        }

        /** Títulos de los botones de la notificación (en Android 4.1–4.3 el campo existe pero está oculto). */
        private fun actionTitles(n: Notification): Array<String?> {
            try {
                val f = Notification::class.java.getDeclaredField("actions")
                f.isAccessible = true
                val a = f.get(n) as Array<*>? ?: return arrayOfNulls(0)
                val out = arrayOfNulls<String>(a.size)
                for (i in a.indices) {
                    val tf = a[i]!!.javaClass.getDeclaredField("title")
                    tf.isAccessible = true
                    val t = tf.get(a[i])
                    out[i] = t?.toString()
                }
                return out
            } catch (e: Throwable) {
                return arrayOfNulls(0)
            }
        }

        private fun isClock(s: String): Boolean {
            val x = s.trim().lowercase(Locale.ROOT)
            return x.matches(Regex("^\\d{1,2}:\\d{2}(\\s*(a|p)\\.?\\s*m\\.?)?$"))
        }

        private fun labelState(s: String?): Int {
            if (s == null) return 0
            val x = s.trim().lowercase(Locale.ROOT)
            for (p in PAUSE) if (x == p) return 1
            for (p in PLAY) if (x == p) return 2
            return 0
        }

        private fun parse(pr: Parsed, texts: List<String>, act: Array<String?>) {
            var title = pr.title
            var prog: String? = null
            val sub = pr.sub
            if (sub != null && PROGRESS.matcher(sub.trim()).matches()) prog = sub.trim()
            if (prog == null) for (t in texts) if (PROGRESS_FULL.matcher(t.trim()).matches()) {
                prog = t.trim()
                break
            }
            if (prog == null) for (t in pr.others) if (PROGRESS.matcher(t.trim()).matches() && !isClock(t)) {
                prog = t.trim()
                break
            }
            val labels: MutableSet<String> = HashSet(pr.buttons)
            for (a in act) if (a != null) labels.add(a)
            var artist: String? = null
            for (t in pr.others) {
                val x = t.trim()
                if (x.isEmpty() || labels.contains(t) || x == prog || PROGRESS.matcher(x).matches()) continue
                val cur = title
                if (cur == null) {
                    title = x
                    continue
                }
                if (x.equals(cur.trim(), ignoreCase = true)) continue
                artist = x
                break
            }
            var pos = -1L
            var dur = -1L
            if (prog != null) {
                val m: Matcher = PROGRESS.matcher(prog)
                if (m.matches()) {
                    pos = (m.group(1)!!.toLong() * 60 + m.group(2)!!.toLong()) * 1000
                    if (m.group(3) != null) dur = (m.group(3)!!.toLong() * 60 + m.group(4)!!.toLong()) * 1000
                }
            }
            // El botón del medio (anterior · pausa/reproducir · siguiente).
            var st = 0
            if (act.size >= 3) st = labelState(act[1])
            if (st == 0) for (a in act) {
                val v = labelState(a)
                if (v != 0) {
                    st = v
                    break
                }
            }
            if (st == 0) for (b in pr.buttons) {
                val v = labelState(b)
                if (v != 0) {
                    st = v
                    break
                }
            }
            lastTitle = title
            lastArtist = artist
            lastPosMs = pos
            lastDurMs = dur
            lastPlaying = if (st == 1) true else if (st == 2) false else null
        }
    }
}
