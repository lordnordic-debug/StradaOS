package com.stradaos.launcher

import android.app.Activity
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * Gráficos grandes del escáner OBD-II (los abre el panel del vehículo o Ajustes → Datos en vivo): escala con grilla,
 * zonas de aviso y alerta, mín/máx/promedio, períodos de 1 a 30 min y hasta 3 datos apilados. Diseño de los
 * gráficos: PR #42 (Jaacern). El monitor corre en [ObdService]: cerrar esta pantalla no lo detiene.
 */
class ObdActivity : Activity(), Obd.Listener {

    private lateinit var prefs: SharedPreferences
    private var u = 1f
    private var frame: FrameLayout? = null
    private val sel = ArrayList<Obd.Sensor>()
    private val charts = ArrayList<ObdChart>()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        prefs = Obd.prefs(this)
        I18n.init(this, prefs)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or WindowManager.LayoutParams.FLAG_FULLSCREEN)
        val first = ObdDialogs.sensorOf(if (intent.getStringExtra("chart") != null) intent.getStringExtra("chart") else "coolant")
        sel.add(first ?: Obd.COOLANT)
        build()
    }

    override fun onResume() {
        super.onResume()
        Obd.addListener(this)
    }

    override fun onPause() {
        Obd.removeListener(this)
        super.onPause()
    }

    override fun onConfigurationChanged(c: Configuration) {
        super.onConfigurationChanged(c)
        build()
    }

    override fun onObd() {
        for (c in charts) if (c.drawn != c.s.pushes) c.invalidate()
    }

    private fun px(v: Float): Int = Math.round(v * u)

    private fun build() {
        val m: DisplayMetrics = resources.displayMetrics
        val w = m.widthPixels
        val h = m.heightPixels
        u = Math.min(Math.max(w, h) / 1024f, Math.min(w, h) / 600f)
        charts.clear()
        val win = prefs.getLong("obd_chart_win", 300000)
        val f: FrameLayout
        val cur = frame
        if (cur == null) {
            f = FrameLayout(this)
            frame = f
            setContentView(f)
        } else f = cur
        f.removeAllViews()

        val d = LinearLayout(this)
        d.orientation = LinearLayout.VERTICAL
        d.setBackgroundColor(Theme.BG)
        d.setPadding(px(16f), px(10f), px(16f), px(10f))

        val head = LinearLayout(this)
        head.gravity = Gravity.CENTER_VERTICAL
        val back = pill("←", Theme.BTN, Theme.TEXT)
        back.setOnClickListener { finish() }
        head.addView(back, LinearLayout.LayoutParams(px(56f), px(44f)))
        val title = tv(I18n.t("Gráficos en vivo"), 20f, Theme.TEXT, true)
        title.setPadding(px(14f), 0, 0, 0)
        head.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val wl = arrayOf("15 s", "1 min", "5 min", "15 min", "30 min")
        for (i in WINDOWS.indices) {
            val wv = WINDOWS[i]
            val c = pill(wl[i], if (wv == win) Theme.RED else Theme.BTN, if (wv == win) 0xFFFFFFFF.toInt() else Theme.TEXT)
            c.setTextSize(0, px(14f).toFloat())
            c.setOnClickListener {
                prefs.edit().putLong("obd_chart_win", wv).apply()
                build()
            }
            head.addView(c, lp(ViewGroup.LayoutParams.WRAP_CONTENT, px(40f), px(8f), 0))
        }
        d.addView(head)

        // botones de los datos: tocar agrega o quita (hasta 3 a la vez)
        val hs = HorizontalScrollView(this)
        hs.isHorizontalScrollBarEnabled = false
        val chips = LinearLayout(this)
        chips.setPadding(0, px(8f), 0, px(8f))
        for (x in Obd.ALL) {
            if (!x.has() && !sel.contains(x)) continue
            val on = sel.contains(x)
            val c = pill((if (on) "✓ " else "") + I18n.t(x.label), if (on) Theme.RED else Theme.BTN, if (on) 0xFFFFFFFF.toInt() else Theme.TEXT)
            c.setTextSize(0, px(14f).toFloat())
            c.setOnClickListener {
                if (sel.contains(x)) {
                    if (sel.size > 1) sel.remove(x)
                } else {
                    if (sel.size >= 3) sel.removeAt(0)
                    sel.add(x)
                }
                build()
            }
            chips.addView(c, lp(ViewGroup.LayoutParams.WRAP_CONTENT, px(38f), 0, px(8f)))
        }
        hs.addView(chips)
        d.addView(hs)

        for (i in sel.indices) {
            val c = ObdChart(this, sel[i], win, u, true)
            charts.add(c)
            val l = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            if (i > 0) l.topMargin = px(10f)
            d.addView(c, l)
        }
        val hint = tv(
            I18n.t("Desliza el dedo sobre un gráfico para ver el valor de cada momento. Toca los datos de arriba para comparar hasta 3."),
            12f, Theme.MUTED, false
        )
        hint.setPadding(px(4f), px(6f), 0, 0)
        d.addView(hint)
        f.addView(d, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    private fun tv(s: CharSequence?, size: Float, color: Int, bold: Boolean): TextView {
        val t = TextView(this)
        t.text = s
        t.setTextSize(0, px(size).toFloat())
        t.setTextColor(color)
        if (bold) t.typeface = Typeface.DEFAULT_BOLD
        return t
    }

    private fun pill(s: CharSequence?, bg: Int, fg: Int): TextView {
        val t = tv(s, 16f, fg, true)
        t.gravity = Gravity.CENTER
        t.setPadding(px(16f), 0, px(16f), 0)
        val g = GradientDrawable()
        g.setColor(bg)
        g.cornerRadius = px(12f).toFloat()
        t.background = g
        return t
    }

    private fun lp(w: Int, h: Int, left: Int, right: Int): LinearLayout.LayoutParams {
        val l = LinearLayout.LayoutParams(w, h)
        l.leftMargin = left
        l.rightMargin = right
        return l
    }

    companion object {
        const val AMBER = ObdDialogs.AMBER
        const val DANGER = ObdDialogs.DANGER
        const val GOOD = ObdDialogs.GOOD

        /** Ventanas de los gráficos; la de 15 s sirve con la lectura agrupada (varias lecturas por segundo). */
        @JvmField
        val WINDOWS = longArrayOf(15000, 60000, 300000, 900000, 1800000)
    }
}
