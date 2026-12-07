package com.stradaos.launcher

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock

/**
 * Cuentarrevoluciones chico que acompaña al velocímetro (Ajustes → Tu vehículo → «Revoluciones junto al velocímetro»,
 * apagado de fábrica): aro abierto abajo como el del velocímetro, relleno del color de acento, zona roja desde 6000 rpm
 * y el número al centro. Lo dibujan [Gauge] (a la izquierda si sobra ancho, si no en la esquina de abajo a la
 * izquierda) y [FaroGauge] (centrado debajo de «km/h»). Carbono usa su versión digital ([Carbono.Rpm]). Solo aparece
 * mientras el escáner OBD entrega las RPM.
 *
 * La aguja no salta entre lecturas (~5 por segundo con la lectura agrupada): se acerca con la misma curva suave que el
 * velocímetro. El dueño de la vista llama a [step] en cada fotograma y vuelve a dibujar mientras devuelva true.
 */
class Tach {
    private var target = Float.NaN
    private var cur = 0f
    private var last = 0L
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val red = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG)
    private val big = Paint(Paint.ANTI_ALIAS_FLAG)
    private val small = Paint(Paint.ANTI_ALIAS_FLAG)
    private val needle = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    init {
        for (p in arrayOf(ring, fill, red, tick, needle)) { p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND }
        fill.strokeCap = Paint.Cap.BUTT
        red.strokeCap = Paint.Cap.BUTT
        big.textAlign = Paint.Align.CENTER
        big.typeface = Typeface.DEFAULT_BOLD
        small.textAlign = Paint.Align.CENTER
    }

    /** RPM del escáner, o NaN para esconderlo. Devuelve true si cambió algo que haya que dibujar. */
    fun set(rpm: Float): Boolean {
        val had = !target.isNaN()
        if (rpm.isNaN()) { target = Float.NaN; return had }
        val t = Math.max(0f, Math.min(MAX * 1.05f, rpm))
        if (!had) { cur = t; target = t; return true }
        if (t == target) return false
        target = t
        if (last == 0L) last = SystemClock.uptimeMillis() - 16
        return true
    }

    fun visible(): Boolean = !target.isNaN()

    /** Valor que se ve ahora (se acerca a la lectura nueva cuadro a cuadro); para Sport Cockpit, que lo dibuja a su modo. */
    fun value(): Float = cur

    /** Avanza la animación; true mientras la aguja se sigue moviendo. */
    fun step(): Boolean {
        if (last == 0L || target.isNaN()) return false
        val now = SystemClock.uptimeMillis()
        val dt = Math.min(0.1f, Math.max(0f, (now - last) / 1000f))
        cur += (target - cur) * (1f - Math.exp((-dt / TAU).toDouble()).toFloat())
        if (Math.abs(target - cur) < 5) { cur = target; last = 0; return false }
        last = now
        return true
    }

    /** Dibuja el cuentarrevoluciones de radio r centrado en (cx, cy). */
    fun draw(c: Canvas, cx: Float, cy: Float, r: Float, accent: Int, ringColor: Int, soft: Int) {
        if (target.isNaN() || r < 8) return
        val frac = Math.max(0f, Math.min(1f, cur / MAX))
        ring.color = (ringColor and 0x00FFFFFF) or 0xB0000000.toInt()
        ring.strokeWidth = Math.max(1.2f, r * 0.045f)
        rect.set(cx - r, cy - r, cx + r, cy + r)
        c.drawArc(rect, START, SWEEP, false, ring)
        // pista, zona roja y relleno
        val rb = r * 0.78f
        val bw = r * 0.22f
        rect.set(cx - rb, cy - rb, cx + rb, cy + rb)
        fill.strokeWidth = bw
        fill.color = (ringColor and 0x00FFFFFF) or 0x14000000
        c.drawArc(rect, START, SWEEP, false, fill)
        red.strokeWidth = bw * 0.35f
        red.color = 0xB0E5332A.toInt()
        val rr = r * 0.92f
        rect.set(cx - rr, cy - rr, cx + rr, cy + rr)
        c.drawArc(rect, START + SWEEP * RED / MAX, SWEEP * (1 - RED / MAX), false, red)
        rect.set(cx - rb, cy - rb, cx + rb, cy + rb)
        val sweep = SWEEP * frac
        if (sweep > 0.5f) {
            fill.color = if (cur >= RED) 0xF2E5332A.toInt() else (accent and 0x00FFFFFF) or 0xD0000000.toInt()
            c.drawArc(rect, START, sweep, false, fill)
        }
        // marcas cada 1000 rpm
        tick.strokeWidth = Math.max(1f, r * 0.03f)
        for (i in 0..(MAX / 1000).toInt()) {
            val a = Math.toRadians((START + SWEEP * i * 1000 / MAX).toDouble())
            val cs = Math.cos(a).toFloat()
            val sn = Math.sin(a).toFloat()
            val r1 = r * 0.84f
            val r2 = r * 0.96f
            tick.color = if (i * 1000 >= RED) 0xFFE5332A.toInt() else (ringColor and 0x00FFFFFF) or 0x90000000.toInt()
            c.drawLine(cx + cs * r1, cy + sn * r1, cx + cs * r2, cy + sn * r2, tick)
        }
        // aguja corta
        val na = Math.toRadians((START + sweep).toDouble())
        val ncs = Math.cos(na).toFloat()
        val nsn = Math.sin(na).toFloat()
        needle.color = ringColor
        needle.strokeWidth = Math.max(1.5f, r * 0.05f)
        c.drawLine(cx + ncs * r * 0.55f, cy + nsn * r * 0.55f, cx + ncs * r * 0.98f, cy + nsn * r * 0.98f, needle)
        // número (de a 50 rpm, para que no tiemble) y «rpm»
        big.color = ringColor
        big.textSize = r * 0.40f
        c.drawText(I18n.integer((Math.round(cur / 50f) * 50).toLong()), cx, cy + r * 0.14f, big)
        small.color = soft
        small.textSize = r * 0.20f
        c.drawText("rpm", cx, cy + r * 0.48f, small)
    }

    companion object {
        const val MAX = 7000f
        const val RED = 6000f
        private const val START = 150f
        private const val SWEEP = 240f
        private const val TAU = 0.25f
    }
}
