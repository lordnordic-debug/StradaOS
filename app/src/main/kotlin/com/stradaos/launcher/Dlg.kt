package com.stradaos.launcher

import android.app.AlertDialog
import android.content.Context
import android.content.DialogInterface
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.StateListDrawable
import android.os.Bundle
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup
import android.view.Window
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import java.util.ArrayList

/**
 * Ventana de StradaOS (2.21): una tarjeta redondeada con los colores del tema, el acento y botones grandes para
 * tocar con el carro en marcha, igual en Android 4.1 que en Android 15. Reemplaza el contenido de las ventanas
 * del sistema (Holo en las pantallas viejas, Material en las nuevas), que no combinaban con el launcher.
 *
 * Sigue siendo un AlertDialog flotante (misma ventana, mismo oscurecido de fondo, mismo comportamiento con el
 * teclado y con Atrás): lo único propio es lo que se dibuja adentro. La arma [TB].
 */
class Dlg(private val p: TB) : AlertDialog(p.ctx, p.theme) {
    private var S = 1f

    init {
        setCancelable(p.cancelable)
        if (p.cancelable) setCanceledOnTouchOutside(true)
        if (p.onCancel != null) setOnCancelListener(p.onCancel)
    }

    override fun onCreate(b: Bundle?) {
        // A propósito sin super.onCreate(): ahí AlertDialog instala su diseño del sistema; aquí el contenido es propio.
        val w = window ?: return
        try {
            w.requestFeature(Window.FEATURE_NO_TITLE)
        } catch (ignored: Throwable) {
        }
        w.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        // en Android 4.x la ventana del diálogo es opaca: sin esto, las esquinas redondeadas salen negras
        w.setFormat(android.graphics.PixelFormat.TRANSLUCENT)
        val dm = context.resources.displayMetrics
        val sw = dm.widthPixels
        val sh = dm.heightPixels
        S = if (sw >= sh) Math.min(sw / 1024f, sh / 600f) else Math.min(sw / 600f, sh / 1024f)
        if (S <= 0) S = 1f
        val width = Math.min(sw * 0.94f, (if (p.wide) 640 else 540) * S).toInt()
        setContentView(card((sh * 0.9f).toInt()), ViewGroup.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT))
        w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    private fun px(v: Float): Int = (v * S).toInt()

    private fun text(t: CharSequence?, size: Float, color: Int, bold: Boolean): TextView {
        val v = TextView(context)
        v.text = t
        v.setTextColor(color)
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * S * Theme.FONT)
        v.typeface = Typeface.create("sans-serif", if (bold) Typeface.BOLD else Typeface.NORMAL)
        return v
    }

    private fun round(color: Int, r: Float): GradientDrawable {
        val d = GradientDrawable()
        d.setColor(color)
        d.cornerRadius = r * S
        return d
    }

    private fun button(color: Int, r: Float): Drawable {
        val d = StateListDrawable()
        d.addState(intArrayOf(android.R.attr.state_pressed), round(pressedOf(color), r))
        d.addState(IntArray(0), round(color, r))
        return d
    }

    /** Fondo de una fila de lista: transparente, y al tocarla un recuadro redondeado que no llega a los bordes. */
    private fun rowBg(): Drawable {
        val d = StateListDrawable()
        d.addState(intArrayOf(android.R.attr.state_pressed), InsetDrawable(round(Theme.INNER, 14f), px(10f), px(1f), px(10f), px(1f)))
        d.addState(IntArray(0), ColorDrawable(Color.TRANSPARENT))
        return d
    }

    private fun card(maxH: Int): View {
        val c = context
        val card = Card(c, maxH)
        val bg = round(Theme.CARD, 28f)
        bg.setStroke(Math.max(1, px(1f)), if (Theme.LIGHT) 0x1A000000 else 0x26FFFFFF)
        card.background = bg

        val title = p.t(p.title)
        val hasTitle = title != null && title.isNotEmpty()
        val hasButtons = p.posT != null || p.negT != null || p.neuT != null
        val hasList = p.items != null || p.adapter != null
        val ct = p.customTitle
        val custom = !hasTitle && ct != null
        card.setPadding(0, px(if (hasTitle) 22f else if (custom) 0f else 14f), 0, px(if (hasButtons) 16f else 14f))

        if (custom && ct != null) {
            // encabezado propio (desde 2.26 se perdía: TB no lo guardaba y el menú salía sin el kilometraje)
            if (ct.parent is ViewGroup) (ct.parent as ViewGroup).removeView(ct)
            card.addView(ct)
        }

        if (hasTitle) {
            val t = text(title, 21f, Theme.TEXT, true)
            t.gravity = Gravity.CENTER_HORIZONTAL
            t.maxLines = 3
            t.ellipsize = TextUtils.TruncateAt.END
            t.setPadding(px(28f), 0, px(28f), 0)
            card.addView(t)
            // rayita con el color de acento: la firma de las ventanas de StradaOS
            val line = FrameLayout(c)
            val pill = View(c)
            pill.background = round(Theme.RED, 2f)
            val lp = FrameLayout.LayoutParams(px(38f), px(4f))
            lp.gravity = Gravity.CENTER_HORIZONTAL
            lp.topMargin = px(11f)
            lp.bottomMargin = px(if (hasList) 8f else 10f)
            line.addView(pill, lp)
            card.addView(line)
        }

        val pm = p.message
        val msg = if (p.diag && pm != null) pretty(if (p.translate) I18n.lines(pm.toString()) else pm.toString()) else p.t(pm)
        if (msg != null && msg.isNotEmpty()) {
            val brief = !p.diag && msg.length <= 160 && msg.toString().indexOf('\n') < 0
            val m = text(msg, if (p.diag) 14.5f else 16f, if (p.diag) Theme.TEXT else Theme.SOFT, false)
            m.setLineSpacing(0f, 1.22f)
            m.gravity = if (brief) Gravity.CENTER_HORIZONTAL else Gravity.LEFT
            m.setPadding(px(28f), px(4f), px(28f), px(if (hasList || p.view != null) 8f else 12f))
            val pv = p.view
            if (!hasList && pv == null) {
                val sv = ScrollView(c)
                sv.addView(m)
                card.addView(sv)
                card.flex = sv
            } else card.addView(m)
        }

        if (hasList) {
            val lv = list()
            card.addView(lv)
            card.flex = lv
        } else {
            val pv = p.view
            if (pv != null) {
                var v = pv
                if (v.parent is ViewGroup) (v.parent as ViewGroup).removeView(v)
                if (!scrolls(v)) {
                    // contenido que no se desplaza solo: en pantallas bajas se puede deslizar en vez de quedar cortado
                    val sv = ScrollView(c)
                    sv.addView(v, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                    v = sv
                }
                card.addView(v)
                card.flex = v
            }
        }

        if (hasButtons) card.addView(buttons(c))
        return card
    }

    private fun list(): ListView {
        val c = context
        val lv = ListView(c)
        lv.setCacheColorHint(Color.TRANSPARENT)
        lv.selector = ColorDrawable(Color.TRANSPARENT)
        lv.divider = InsetDrawable(ColorDrawable(if (Theme.LIGHT) 0x14000000 else 0x18FFFFFF), px(26f), 0, px(26f), 0)
        lv.dividerHeight = Math.max(1, px(1f))
        lv.isVerticalFadingEdgeEnabled = false
        val ad = p.adapter
        if (ad != null) {
            lv.selector = rowBg()
            lv.adapter = ad
        } else {
            val src = p.items
            if (src != null) {
                val it = arrayOfNulls<CharSequence>(src.size)
                for (i in it.indices) it[i] = p.t(src[i])
                lv.adapter = object : BaseAdapter() {
                    override fun getCount(): Int = it.size
                    override fun getItem(pos: Int): Any? = it[pos]
                    override fun getItemId(pos: Int): Long = pos.toLong()

                    override fun getView(pos: Int, cv: View?, parent: ViewGroup?): View {
                        val sel = p.single && pos == p.checked
                        val row = LinearLayout(c)
                        row.gravity = Gravity.CENTER_VERTICAL
                        row.minimumHeight = px(54f)
                        row.background = rowBg()   // antes del margen: en Android 4.x el fondo reemplaza el margen interno
                        row.setPadding(px(28f), px(9f), px(24f), px(9f))
                        val t = text(it[pos], 17f, if (sel) Theme.RED else Theme.TEXT, sel)
                        row.addView(t, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                        if (p.single) {
                            // elegido: círculo con el acento y un punto; los demás, un aro tenue
                            val dot = FrameLayout(c)
                            val ring = GradientDrawable()
                            ring.shape = GradientDrawable.OVAL
                            if (sel) ring.setColor(Theme.RED)
                            else {
                                ring.setColor(Color.TRANSPARENT)
                                ring.setStroke(Math.max(2, px(2f)), Theme.MUTED)
                            }
                            dot.background = ring
                            if (sel) {
                                val inside = View(c)
                                val g = GradientDrawable()
                                g.shape = GradientDrawable.OVAL
                                g.setColor(Color.WHITE)
                                inside.background = g
                                val lp = FrameLayout.LayoutParams(px(9f), px(9f))
                                lp.gravity = Gravity.CENTER
                                dot.addView(inside, lp)
                            }
                            val dlp = LinearLayout.LayoutParams(px(22f), px(22f))
                            dlp.leftMargin = px(12f)
                            row.addView(dot, dlp)
                        }
                        return row
                    }
                }
                if (p.single && p.checked > 3) lv.setSelection(p.checked - 2)
            }
        }
        lv.setOnItemClickListener { _, _, pos, _ ->
            p.itemsL?.onClick(this, pos)
            if (!p.single) dismiss()   // igual que AlertDialog: las listas de una sola opción las cierra quien las abrió
        }
        return lv
    }

    private fun buttons(c: Context): View {
        val txt = arrayOf(p.t(p.neuT), p.t(p.negT), p.t(p.posT))
        val ls = arrayOf(p.neuL, p.negL, p.posL)
        val which = intArrayOf(DialogInterface.BUTTON_NEUTRAL, DialogInterface.BUTTON_NEGATIVE, DialogInterface.BUTTON_POSITIVE)
        var n = 0
        var longest = 0f
        val probe = text("", 16f, Color.WHITE, true)
        for (t in txt) if (t != null) {
            n++
            longest = Math.max(longest, probe.paint.measureText(t.toString()))
        }
        val dm = c.resources.displayMetrics
        val cardW = Math.min(dm.widthPixels * 0.94f, (if (p.wide) 640 else 540) * S)
        val slot = (cardW - px(18f) * 2 - px(10f) * (n - 1)) / n
        val stack = n > 1 && longest + px(28f) > slot   // textos largos: un botón debajo del otro
        val bar = LinearLayout(c)
        bar.orientation = if (stack) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
        bar.setPadding(px(18f), px(12f), px(18f), 0)
        var added = 0
        for (k in 0 until 3) {
            val i = if (stack) 2 - k else k   // apilados: el principal arriba
            val label = txt[i] ?: continue
            val main = i == 2
            val b = text(label, 16f, if (main) Color.WHITE else Theme.TEXT, true)
            b.gravity = Gravity.CENTER
            b.setSingleLine(true)
            b.ellipsize = TextUtils.TruncateAt.END
            b.background = button(if (main) Theme.RED else Theme.BTN, 25f)
            b.setPadding(px(12f), 0, px(12f), 0)
            b.isClickable = true
            b.setOnClickListener {
                ls[i]?.onClick(this, which[i])
                dismiss()
            }
            val lp = if (stack) LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, px(50f))
            else LinearLayout.LayoutParams(0, px(50f), 1f)
            if (added > 0) {
                if (stack) lp.topMargin = px(10f) else lp.leftMargin = px(10f)
            }
            bar.addView(b, lp)
            added++
        }
        return bar
    }

    /**
     * La tarjeta: apila sus partes y, si no caben en el alto disponible, solo se encoge la parte «flexible»
     * (el mensaje, la lista o el contenido propio, que se desplazan); el título y los botones siempre se ven.
     */
    class Card(c: Context, private val maxH: Int) : ViewGroup(c) {
        var flex: View? = null

        override fun onMeasure(wSpec: Int, hSpec: Int) {
            val w = MeasureSpec.getSize(wSpec)
            var limit = maxH
            if (MeasureSpec.getMode(hSpec) != MeasureSpec.UNSPECIFIED) limit = Math.min(limit, MeasureSpec.getSize(hSpec))
            val cw = MeasureSpec.makeMeasureSpec(Math.max(0, w - paddingLeft - paddingRight), MeasureSpec.EXACTLY)
            var used = paddingTop + paddingBottom
            for (i in 0 until childCount) {
                val ch = getChildAt(i)
                if (ch === flex || ch.visibility == View.GONE) continue
                ch.measure(cw, MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
                used += ch.measuredHeight
            }
            val f = flex
            if (f != null && f.visibility != View.GONE) {
                val room = Math.max(limit - used, Math.min(limit / 3, 160))
                f.measure(cw, MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST))
                used += f.measuredHeight
            }
            setMeasuredDimension(w, used)
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            var y = paddingTop
            val x = paddingLeft
            for (i in 0 until childCount) {
                val ch = getChildAt(i)
                if (ch.visibility == View.GONE) continue
                ch.layout(x, y, x + ch.measuredWidth, y + ch.measuredHeight)
                y += ch.measuredHeight
            }
        }
    }

    companion object {
        /** Mezcla un color con negro (oscuro) o blanco (claro) para el estado «presionado». */
        @JvmStatic
        fun pressedOf(color: Int): Int {
            val k = if (Theme.LIGHT) 0 else 255
            val f = 0.14f
            val r = (Color.red(color) + (k - Color.red(color)) * f).toInt()
            val g = (Color.green(color) + (k - Color.green(color)) * f).toInt()
            val b = (Color.blue(color) + (k - Color.blue(color)) * f).toInt()
            return Color.argb(255, r, g, b)
        }

        /**
         * Texto de diagnóstico con formato: en cada línea (y en cada parte separada por « · ») el nombre del dato va
         * en gris y el valor en el color del texto; ✓ en verde y ✗ en rojo.
         */
        @JvmStatic
        fun pretty(s: String?): CharSequence? {
            if (s == null) return null
            val b = SpannableStringBuilder(s)
            var at = 0
            for (line in splitLines(s)) {
                var lead = 0
                while (lead < line.length && line[lead] == ' ') lead++
                if (lead < line.length) {
                    val first = line[lead]
                    if (first == '✓') b.setSpan(ForegroundColorSpan(0xFF3DDC84.toInt()), at + lead, at + lead + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    else if (first == '✗') b.setSpan(ForegroundColorSpan(0xFFFF5A4F.toInt()), at + lead, at + lead + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
                var seg = lead
                while (seg < line.length) {
                    var end = line.indexOf(" · ", seg)
                    if (end < 0) end = line.length
                    var colon = line.indexOf(": ", seg)
                    if (colon < 0 && line.endsWith(":") && end == line.length) colon = line.length - 1
                    if (colon > seg && colon < end && colon - seg <= 64)
                        b.setSpan(ForegroundColorSpan(Theme.MUTED), at + seg, at + colon + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    seg = end + 3
                }
                at += line.length + 1
            }
            return b
        }

        /** ¿La vista ya trae su propio desplazamiento (lista o ScrollView)? */
        private fun scrolls(v: View): Boolean {
            if (v is ScrollView || v is AbsListView) return true
            if (v is ViewGroup) {
                for (i in 0 until v.childCount) if (scrolls(v.getChildAt(i))) return true
            }
            return false
        }

        /** Igual que String.split("\n", -1): conserva las líneas vacías del final. */
        private fun splitLines(s: String): Array<String> {
            val out = ArrayList<String>()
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
    }
}
