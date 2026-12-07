package com.stradaos.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import java.util.Locale

/**
 * Gráfico grande de un dato: valor actual, mínimo, máximo y promedio del período, escala con grilla, eje de tiempo,
 * zonas de aviso y alerta sombreadas con sus umbrales, y lectura de cualquier punto deslizando el dedo.
 */
class ObdChart(c: Context, @JvmField val s: Obd.Sensor, @JvmField val win: Long, scale: Float, private val scrub: Boolean) :
    View(c), Obd.Listener {

    @JvmField
    var drawn = -1L

    private val vs = FloatArray(Obd.Sensor.LONG)
    private val ts = LongArray(Obd.Sensor.LONG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG)
    private val grid = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val zone = Paint()
    private val lim = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val area = Path()
    private val r = RectF()
    private var touchX = -1f

    private val k: Float = scale

    /** Umbrales que se miran para agrandar la escala (se reutiliza el arreglo para no reservar memoria en onDraw). */
    private val spanLims = FloatArray(4)
    private val thresholds = Array(8) { FloatArray(2) }

    init {
        grid.strokeWidth = Math.max(1, px(1f)).toFloat()
        line.style = Paint.Style.STROKE
        line.strokeWidth = px(2.5f).toFloat()
        line.strokeJoin = Paint.Join.ROUND
        line.strokeCap = Paint.Cap.ROUND
        lim.style = Paint.Style.STROKE
        lim.strokeWidth = px(1.5f).toFloat()
        lim.pathEffect = DashPathEffect(floatArrayOf(px(7f).toFloat(), px(5f).toFloat()), 0f)
    }

    private fun px(v: Float): Int = Math.round(v * k)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        Obd.addListener(this)
    }

    override fun onDetachedFromWindow() {
        Obd.removeListener(this)
        super.onDetachedFromWindow()
    }

    override fun onObd() {
        if (drawn != s.pushes) invalidate()
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!scrub) return super.onTouchEvent(e)
        val a = e.actionMasked
        if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
            touchX = e.x
            parent.requestDisallowInterceptTouchEvent(true)
        } else if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) {
            touchX = -1f
        }
        invalidate()
        return true
    }

    fun color(level: Int): Int =
        if (level == Obd.CRIT) ObdActivity.DANGER else if (level == Obd.WARN) ObdActivity.AMBER else Theme.RED

    fun fmt(v: Float): String {
        val span = s.max - s.min
        return if (span <= 20 || "V" == s.unit || s.oneDecimal || s.pid == -2 || s.pid == -3) String.format(I18n.num, "%.1f", v)
        else I18n.integer(Math.round(v).toLong())
    }

    /** Paso «redondo» de la grilla (1, 2, 2,5 o 5 × 10^n) para unas 4 divisiones. */
    fun niceStep(span: Float): Float {
        val raw = span / 4.0
        val mag = Math.pow(10.0, Math.floor(Math.log10(raw)))
        val f = raw / mag
        return ((if (f < 1.5) 1.0 else if (f < 2.25) 2.0 else if (f < 3.5) 2.5 else if (f < 7.5) 5.0 else 10.0) * mag).toFloat()
    }

    override fun onDraw(c: Canvas) {
        drawn = s.pushes
        val w = width.toFloat()
        val h = height.toFloat()
        bg.color = Theme.CARD
        r.set(0f, 0f, w, h)
        c.drawRoundRect(r, px(16f).toFloat(), px(16f).toFloat(), bg)
        val now = System.currentTimeMillis()
        val n = s.since(now - win, vs, ts)
        val small = h < px(230f)

        // ── encabezado: nombre, valor actual y estadísticas del período ──
        val pad = px(14f).toFloat()
        val lvl = s.level
        txt.typeface = Typeface.DEFAULT
        txt.textAlign = Paint.Align.LEFT
        var min = Float.MAX_VALUE
        var max = -Float.MAX_VALUE
        var sum = 0f
        for (i in 0 until n) {
            min = Math.min(min, vs[i])
            max = Math.max(max, vs[i])
            sum += vs[i]
        }
        val valueText = if (s.has()) fmt(s.value) else "—"
        var headH: Float
        if (small) {
            txt.textSize = px(15f).toFloat()
            txt.color = Theme.SOFT
            c.drawText(I18n.t(s.label), pad, pad + px(20f), txt)
            val lw = txt.measureText(I18n.t(s.label))
            txt.typeface = Typeface.DEFAULT_BOLD
            txt.textSize = px(26f).toFloat()
            txt.color = if (lvl == Obd.OK) Theme.TEXT else color(lvl)
            c.drawText(valueText, pad + lw + px(12f), pad + px(22f), txt)
            val vw = txt.measureText(valueText)
            txt.typeface = Typeface.DEFAULT
            txt.textSize = px(14f).toFloat()
            txt.color = Theme.MUTED
            c.drawText(s.unit, pad + lw + px(16f) + vw, pad + px(22f), txt)
            headH = px(40f).toFloat()
        } else {
            txt.textSize = px(16f).toFloat()
            txt.color = Theme.SOFT
            c.drawText(I18n.t(s.label), pad, pad + px(14f), txt)
            txt.typeface = Typeface.DEFAULT_BOLD
            txt.textSize = px(44f).toFloat()
            txt.color = if (lvl == Obd.OK) Theme.TEXT else color(lvl)
            c.drawText(valueText, pad, pad + px(60f), txt)
            val vw = txt.measureText(valueText)
            txt.typeface = Typeface.DEFAULT
            txt.textSize = px(18f).toFloat()
            txt.color = Theme.MUTED
            c.drawText(s.unit, pad + vw + px(8f), pad + px(60f), txt)
            headH = px(84f).toFloat()
        }
        if (n > 0) {
            val st = I18n.t("mín") + " " + fmt(min) + "   " + I18n.t("máx") + " " + fmt(max) + "   " + I18n.t("prom") + " " + fmt(sum / n)
            txt.textSize = px((if (small) 13 else 15).toFloat()).toFloat()
            txt.color = Theme.SOFT
            // tarjeta angosta (inicio): las estadísticas van en su propia línea, debajo del valor
            val narrow = txt.measureText(st) + txt.measureText(I18n.t(s.label)) + px((if (small) 160 else 40).toFloat()) > w - pad * 2
            if (narrow) {
                txt.textAlign = Paint.Align.LEFT
                txt.textSize = px(13f).toFloat()
                c.drawText(st, pad, headH + px(6f), txt)
                headH += px(16f)
            } else {
                txt.textAlign = Paint.Align.RIGHT
                c.drawText(st, w - pad, pad + px((if (small) 20 else 14).toFloat()), txt)
            }
        }

        // ── zona del gráfico ──
        val left = px(58f).toFloat()
        val right = w - px(18f)
        val top = headH + px(12f)
        val bottom = h - px(30f)
        if (bottom - top < px(30f)) return
        // escala: los datos del período con margen, sin hacer ruido de las variaciones mínimas
        var lo = if (n > 0) min else s.min
        var hi = if (n > 0) max else s.max
        val minSpan = (s.max - s.min) * 0.08f
        if (hi - lo < minSpan) {
            val mid = (hi + lo) / 2
            lo = mid - minSpan / 2
            hi = mid + minSpan / 2
        }
        val span = hi - lo
        lo -= span * 0.12f
        hi += span * 0.12f
        // si un umbral está cerca, que se vea
        spanLims[0] = s.hi1
        spanLims[1] = s.hi2
        spanLims[2] = s.lo1
        spanLims[3] = s.lo2
        for (t in spanLims) if (!t.isNaN() && t > lo - span * 0.6f && t < hi + span * 0.6f) {
            lo = Math.min(lo, t - span * 0.05f)
            hi = Math.max(hi, t + span * 0.05f)
        }
        if (!s.abs1.isNaN()) {
            lo = Math.min(lo, -s.abs1 * 1.1f)
            hi = Math.max(hi, s.abs1 * 1.1f)
        }
        val flo = lo
        val fhi = hi
        val ftop = top
        val fbot = bottom
        val plotH = bottom - top
        val plotW = right - left

        // zonas de aviso (ámbar) y alerta (rojo)
        zone.color = (ObdActivity.AMBER and 0x00FFFFFF) or 0x1C000000
        if (!s.hi1.isNaN()) c.drawRect(left, yOf(if (s.hi2.isNaN()) fhi else Math.min(s.hi2, fhi), flo, fhi, ftop, fbot), right, yOf(s.hi1, flo, fhi, ftop, fbot), zone)
        if (!s.lo1.isNaN()) c.drawRect(left, yOf(s.lo1, flo, fhi, ftop, fbot), right, yOf(if (s.lo2.isNaN()) flo else Math.max(s.lo2, flo), flo, fhi, ftop, fbot), zone)
        if (!s.abs1.isNaN()) {
            c.drawRect(left, yOf(Math.min(s.abs2, fhi), flo, fhi, ftop, fbot), right, yOf(s.abs1, flo, fhi, ftop, fbot), zone)
            c.drawRect(left, yOf(-s.abs1, flo, fhi, ftop, fbot), right, yOf(Math.max(-s.abs2, flo), flo, fhi, ftop, fbot), zone)
        }
        zone.color = (ObdActivity.DANGER and 0x00FFFFFF) or 0x24000000
        if (!s.hi2.isNaN() && s.hi2 < fhi) c.drawRect(left, top, right, yOf(s.hi2, flo, fhi, ftop, fbot), zone)
        if (!s.lo2.isNaN() && s.lo2 > flo) c.drawRect(left, yOf(s.lo2, flo, fhi, ftop, fbot), right, bottom, zone)
        if (!s.abs2.isNaN()) {
            if (s.abs2 < fhi) c.drawRect(left, top, right, yOf(s.abs2, flo, fhi, ftop, fbot), zone)
            if (-s.abs2 > flo) c.drawRect(left, yOf(-s.abs2, flo, fhi, ftop, fbot), right, bottom, zone)
        }

        // grilla horizontal con los valores
        val step = niceStep(hi - lo)
        txt.textAlign = Paint.Align.RIGHT
        txt.textSize = px(13f).toFloat()
        txt.color = Theme.MUTED
        txt.typeface = Typeface.DEFAULT
        grid.color = (Theme.MUTED and 0x00FFFFFF) or 0x33000000
        var g = Math.ceil((lo / step).toDouble()).toFloat() * step
        while (g <= hi) {
            val y = yOf(g, flo, fhi, ftop, fbot)
            c.drawLine(left, y, right, y, grid)
            c.drawText(if (step < 1) String.format(I18n.num, "%.1f", g) else I18n.integer(Math.round(g).toLong()), left - px(8f), y + px(5f), txt)
            g += step
        }
        // eje de tiempo
        txt.textAlign = Paint.Align.CENTER
        val fewTicks = plotW < px(300f)       // tarjeta angosta: solo inicio, medio y «ahora»
        for (i in 0..4) {
            val x = left + plotW * i / 4f
            c.drawLine(x, top, x, bottom, grid)
            if (fewTicks && i % 2 == 1) continue
            val ago = win * (4 - i) / 4
            val t = if (i == 4) I18n.t("ahora") else if (ago >= 60000) "-" + (ago / 60000) + " min" else "-" + (ago / 1000) + " s"
            c.drawText(t, Math.max(left + px(16f), Math.min(right - px(16f), x)), bottom + px(20f), txt)
        }
        // umbrales con su nombre
        txt.textAlign = Paint.Align.LEFT
        txt.textSize = px(12f).toFloat()
        thresholds[0][0] = s.hi1
        thresholds[0][1] = 1f
        thresholds[1][0] = s.hi2
        thresholds[1][1] = 2f
        thresholds[2][0] = s.lo1
        thresholds[2][1] = 1f
        thresholds[3][0] = s.lo2
        thresholds[3][1] = 2f
        thresholds[4][0] = s.abs1
        thresholds[4][1] = 1f
        thresholds[5][0] = s.abs2
        thresholds[5][1] = 2f
        thresholds[6][0] = -s.abs1
        thresholds[6][1] = 1f
        thresholds[7][0] = -s.abs2
        thresholds[7][1] = 2f
        for (t in thresholds) {
            if (t[0].isNaN() || t[0] < lo || t[0] > hi) continue
            val y = yOf(t[0], flo, fhi, ftop, fbot)
            lim.color = if (t[1] == 2f) ObdActivity.DANGER else ObdActivity.AMBER
            c.drawLine(left, y, right, y, lim)
            txt.color = if (t[1] == 2f) ObdActivity.DANGER else ObdActivity.AMBER
            c.drawText(I18n.t(if (t[1] == 2f) "alerta" else "aviso") + " " + fmt(t[0]), left + px(6f), y - px(4f), txt)
        }

        if (n < 2) {
            txt.textAlign = Paint.Align.CENTER
            txt.textSize = px(14f).toFloat()
            txt.color = Theme.MUTED
            var msg = I18n.t(if (Obd.running()) "Esperando datos…" else "Monitor apagado · toca para conectar")
            if (txt.measureText(msg) > right - left - px(8f)) msg = I18n.t(if (Obd.running()) "Esperando datos…" else "Monitor apagado")
            c.drawText(msg, (left + right) / 2, (top + bottom) / 2, txt)
            return
        }
        // línea (se corta si faltaron datos más de 10 s) y relleno con degradado
        path.reset()
        area.reset()
        var opened = false
        var firstX = 0f
        var lastX = 0f
        var lastY = 0f
        for (i in 0 until n) {
            val x = right - (now - ts[i]) / win.toFloat() * plotW
            val y = yOf(vs[i], flo, fhi, ftop, fbot)
            if (x < left) continue
            if (opened && i > 0 && ts[i] - ts[i - 1] > 10000) {
                area.lineTo(lastX, bottom)
                area.lineTo(firstX, bottom)
                area.close()
                opened = false
            }
            if (!opened) {
                path.moveTo(x, y)
                area.moveTo(x, bottom)
                area.lineTo(x, y)
                firstX = x
                opened = true
            } else {
                path.lineTo(x, y)
                area.lineTo(x, y)
            }
            lastX = x
            lastY = y
        }
        if (opened) {
            area.lineTo(lastX, bottom)
            area.lineTo(firstX, bottom)
            area.close()
        }
        val col = color(lvl)
        fill.shader = LinearGradient(0f, top, 0f, bottom, (col and 0x00FFFFFF) or 0x66000000, col and 0x00FFFFFF, Shader.TileMode.CLAMP)
        c.drawPath(area, fill)
        line.color = col
        c.drawPath(path, line)
        // punto del valor actual con halo
        dot.color = (col and 0x00FFFFFF) or 0x44000000
        c.drawCircle(lastX, lastY, px(10f).toFloat(), dot)
        dot.color = col
        c.drawCircle(lastX, lastY, px(5f).toFloat(), dot)

        // lectura con el dedo: línea vertical, punto y globo con valor y hora
        if (touchX >= left && touchX <= right) {
            val t = now - ((right - touchX) / plotW * win).toLong()
            var best = -1
            var bd = Long.MAX_VALUE
            for (i in 0 until n) {
                val dd = Math.abs(ts[i] - t)
                if (dd < bd) {
                    bd = dd
                    best = i
                }
            }
            if (best >= 0) {
                val x = right - (now - ts[best]) / win.toFloat() * plotW
                val y = yOf(vs[best], flo, fhi, ftop, fbot)
                grid.color = Theme.SOFT
                c.drawLine(x, top, x, bottom, grid)
                dot.color = Theme.TEXT
                c.drawCircle(x, y, px(6f).toFloat(), dot)
                val a = fmt(vs[best]) + " " + s.unit
                val b = java.text.SimpleDateFormat("HH:mm:ss", Locale.US).format(java.util.Date(ts[best])) +
                    " · " + I18n.t("hace") + " " + (if ((now - ts[best]) >= 60000) ((now - ts[best]) / 60000).toString() + " min" else ((now - ts[best]) / 1000).toString() + " s")
                txt.typeface = Typeface.DEFAULT_BOLD
                txt.textSize = px(16f).toFloat()
                val bw = Math.max(txt.measureText(a), txt.measureText(b) * 0.85f) + px(20f)
                val bh = px(48f).toFloat()
                val bx = Math.max(left, Math.min(right - bw, x - bw / 2))
                var by = Math.max(top, y - bh - px(14f))
                if (by + bh > y - px(6f) && y - bh - px(14f) < top) by = y + px(14f)
                bg.color = Theme.INNER
                r.set(bx, by, bx + bw, by + bh)
                c.drawRoundRect(r, px(10f).toFloat(), px(10f).toFloat(), bg)
                txt.textAlign = Paint.Align.LEFT
                txt.color = Theme.TEXT
                c.drawText(a, bx + px(10f), by + px(21f), txt)
                txt.typeface = Typeface.DEFAULT
                txt.textSize = px(13f).toFloat()
                txt.color = Theme.SOFT
                c.drawText(b, bx + px(10f), by + px(39f), txt)
            }
        }
    }

    fun yOf(v: Float, lo: Float, hi: Float, top: Float, bottom: Float): Float {
        val f = (v - lo) / (hi - lo)
        return bottom - Math.max(0f, Math.min(1f, f)) * (bottom - top)
    }
}
