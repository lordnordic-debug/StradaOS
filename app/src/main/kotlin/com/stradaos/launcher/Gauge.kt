package com.stradaos.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View

/**
 * Velocímetro analógico (2.20, diseño de Andrés): aro, marcas con números, relleno del color de acento que crece con
 * la velocidad y se apaga al frenar, y aguja. La aguja no salta entre lecturas del GPS (una por segundo): se mueve
 * fotograma a fotograma hacia la velocidad nueva con una curva suave, así que nunca da tirones. Solo dibuja mientras
 * se mueve; quieta no gasta batería ni procesador. Funciona desde Android 4.1 (postInvalidateOnAnimation es API 16).
 */
class Gauge(c: Context, scale: Float) : View(c) {

    private val k: Float                 // escala del lienzo de StradaOS (px por unidad)
    private var accent = 0
    private var ring = 0
    private var soft = 0
    private var max = 200f
    private var step = 20f
    private var unit = "km/h"
    private var number = true
    private var ok = false
    private var small = false
    private var target = 0f
    private var cur = 0f
    private var last = 0L

    private val pRing = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pEdge = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pTick = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pNum = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pBig = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pUnit = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pNeedle = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pGlow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val rot = Matrix()
    /** Cuentarrevoluciones chico al lado (solo con RPM del escáner y la opción encendida). */
    private val tach = Tach()

    init {
        k = scale
        for (p in arrayOf(pRing, pFill, pEdge, pTick, pNeedle, pGlow)) p.style = Paint.Style.STROKE
        pRing.strokeCap = Paint.Cap.ROUND
        pEdge.strokeCap = Paint.Cap.BUTT
        pNeedle.strokeCap = Paint.Cap.ROUND
        pGlow.strokeCap = Paint.Cap.ROUND
        pNum.textAlign = Paint.Align.CENTER
        pBig.textAlign = Paint.Align.CENTER
        pBig.typeface = Typeface.DEFAULT_BOLD
        pUnit.textAlign = Paint.Align.CENTER
        setColors(0xFFE5332A.toInt(), Color.WHITE, 0xFFB8BEC8.toInt())
    }

    fun setColors(accent: Int, ring: Int, soft: Int) {
        this.accent = accent
        this.ring = ring
        this.soft = soft
        invalidate()
    }

    /** Escala y unidad: 0–200 km/h (marcas cada 20) o 0–120 mph (cada 20). */
    fun setUnit(mph: Boolean) {
        unit = if (mph) "mph" else "km/h"
        max = if (mph) 120f else 200f
        step = 20f
        invalidate()
    }

    /** Mixto: con el número grande en el centro. Analógico: solo la aguja. */
    fun setNumber(show: Boolean) { number = show; invalidate() }

    /** Versión chica (sobre el mapa): menos números y trazos más finos. */
    fun setSmall(v: Boolean) { small = v; invalidate() }

    private var compact = false
    /** Pegado arriba, sin la prolongación del aro (tarjeta del vehículo, 2.20.1). */
    fun setCompact(v: Boolean) { compact = v; invalidate() }

    /** RPM del escáner para el cuentarrevoluciones chico; NaN lo esconde. */
    fun setRpm(rpm: Float) { if (tach.set(rpm)) postInvalidateOnAnimation() }

    /** Velocidad ya en la unidad elegida. Sin GPS la aguja vuelve a cero y el número muestra «--». */
    fun setSpeed(v: Float, hasFix: Boolean) {
        ok = hasFix
        val t = if (hasFix) Math.max(0f, Math.min(max * 1.05f, v)) else 0f
        if (t == target) { if (!hasFix) invalidate(); return }
        target = t
        if (last == 0L) last = SystemClock.uptimeMillis() - 16
        postInvalidateOnAnimation()
    }

    override fun onDraw(c: Canvas) {
        // ── animación: acercamiento exponencial, independiente de los fotogramas por segundo ──
        val now = SystemClock.uptimeMillis()
        if (last != 0L) {
            val dt = Math.min(0.1f, Math.max(0f, (now - last) / 1000f))
            cur += (target - cur) * (1f - Math.exp((-dt / TAU).toDouble()).toFloat())
            if (Math.abs(target - cur) < 0.04f) { cur = target; last = 0 }
            else { last = now; postInvalidateOnAnimation() }
        }

        if (tach.step()) postInvalidateOnAnimation()
        val W = width.toFloat()
        val h = height.toFloat()
        var w = W
        // con el cuentarrevoluciones: va a la izquierda y el velocímetro se corre a la derecha, sin taparse. Si sobra
        // ancho, al costado; si es cuadrado, el velocímetro se achica y el cuentarrevoluciones queda abajo a la izquierda
        var tr = 0f
        var tchX = 0f
        var tchY = 0f
        var off = 0f
        var side = false
        if (tach.visible()) {
            side = W > h * 1.3f
            if (side) { tr = Math.min(h * 0.34f, W * 0.16f); off = tr * 2.3f }
            else { tr = Math.min(W, h) * 0.19f; off = tr * 1.7f; tchX = tr * 1.02f; tchY = h - tr * 1.02f }
            w = W - off
        }
        val r: Float
        val cx = off + w / 2f
        val cy: Float
        if (compact) {
            // tarjeta del vehículo: pegado arriba y sin la prolongación del aro, para que quepa lo más grande posible
            r = Math.min(w / 2f * 0.97f, (h - 2) / 1.56f)
            cy = r * 1.03f + 1
        } else {
            r = Math.min(w, h) / 2f * 0.96f
            cy = h / 2f + r * 0.04f
        }
        val frac = Math.max(0f, Math.min(1f, cur / max))
        val sweepNow = SWEEP * frac

        // aro exterior (abierto abajo, como el del diseño)
        pRing.color = ring
        pRing.strokeWidth = Math.max(1.5f, r * 0.03f)
        rect.set(cx - r, cy - r, cx + r, cy + r)
        if (compact) c.drawArc(rect, START, SWEEP, false, pRing)
        else c.drawArc(rect, START - 22, SWEEP + 44, false, pRing)

        // relleno: más transparente al inicio y más intenso junto a la aguja
        val rb = r * 0.77f
        val bw = r * 0.30f
        rect.set(cx - rb, cy - rb, cx + rb, cy + rb)
        pFill.strokeWidth = bw
        // pista vacía muy tenue para que se vea el recorrido
        pFill.shader = null
        pFill.color = (ring and 0x00FFFFFF) or 0x10000000
        c.drawArc(rect, START, SWEEP, false, pFill)
        if (sweepNow > 0.6f) {
            val f = sweepNow / 360f
            val a0 = (accent and 0x00FFFFFF) or 0x10000000
            val a1 = (accent and 0x00FFFFFF) or 0x80000000.toInt()
            val a2 = (accent and 0x00FFFFFF) or 0xF2000000.toInt()
            val sg = SweepGradient(cx, cy, intArrayOf(a0, a1, a2, a2), floatArrayOf(0f, f * 0.55f, f, 1f))
            rot.setRotate(START, cx, cy)
            sg.setLocalMatrix(rot)
            pFill.color = 0xFF000000.toInt()   // opaco: el color de la pista (casi transparente) atenuaba el degradado
            pFill.shader = sg
            c.drawArc(rect, START, sweepNow, false, pFill)
            pFill.shader = null
            // borde exterior encendido
            val re = r * 0.925f
            rect.set(cx - re, cy - re, cx + re, cy + re)
            pEdge.color = accent
            pEdge.strokeWidth = Math.max(1.5f, r * 0.022f)
            c.drawArc(rect, START, sweepNow, false, pEdge)
        }

        // marcas y números
        val n = Math.round(max / (step / 2))
        val labelEvery = if (small) step * 2 else step
        pNum.color = soft
        pNum.textSize = r * (if (small) 0.15f else 0.11f)
        for (i in 0..n) {
            val v = i * step / 2
            val major = i % 2 == 0
            val a = Math.toRadians((START + SWEEP * v / max).toDouble())
            val cs = Math.cos(a).toFloat()
            val sn = Math.sin(a).toFloat()
            val r1 = r * (if (major) 0.80f else 0.86f)
            val r2 = r * 0.92f
            pTick.color = (ring and 0x00FFFFFF) or (if (major) 0xB0000000.toInt() else 0x55000000)
            pTick.strokeWidth = Math.max(1f, r * (if (major) 0.018f else 0.010f))
            c.drawLine(cx + cs * r1, cy + sn * r1, cx + cs * r2, cy + sn * r2, pTick)
            if (major && (v % labelEvery == 0f || v == max)) {
                val rl = r * 0.64f
                val ty = cy + sn * rl - (pNum.ascent() + pNum.descent()) / 2f
                c.drawText(Math.round(v).toString(), cx + cs * rl, ty, pNum)
            }
        }

        // aguja con brillo
        val na = Math.toRadians((START + sweepNow).toDouble())
        val ncs = Math.cos(na).toFloat()
        val nsn = Math.sin(na).toFloat()
        val n1 = if (number) r * 0.50f else r * 0.06f
        val n2 = r * 0.97f
        pGlow.color = (accent and 0x00FFFFFF) or 0x66000000
        pGlow.strokeWidth = r * 0.08f
        c.drawLine(cx + ncs * n1, cy + nsn * n1, cx + ncs * n2, cy + nsn * n2, pGlow)
        pNeedle.color = ring
        pNeedle.strokeWidth = Math.max(2f, r * 0.028f)
        c.drawLine(cx + ncs * n1, cy + nsn * n1, cx + ncs * n2, cy + nsn * n2, pNeedle)

        // centro: número grande (mixto) y la unidad
        pUnit.color = accent
        pUnit.textSize = r * (if (small) 0.16f else 0.12f)
        if (number) {
            pBig.color = ring
            pBig.textSize = r * (if (small) 0.46f else 0.40f)
            val s = if (ok) Math.round(if (cur < 1.5f && target == 0f) 0f else cur).toString() else "--"
            c.drawText(s, cx, cy + r * (if (small) 0.16f else 0.14f), pBig)
            c.drawText(unit, cx, cy - r * (if (small) 0.24f else 0.26f), pUnit)
        } else {
            c.drawText(unit, cx, cy + r * 0.30f, pUnit)
            pBig.color = ring
            c.drawCircle(cx, cy, r * 0.06f, pBig)
        }
        if (tach.visible()) {
            if (side) { tchX = tr * 1.1f; tchY = Math.min(h - tr * 1.05f, cy + r * 0.2f) }
            tach.draw(c, tchX, tchY, tr, accent, ring, soft)
        }
    }

    private companion object {
        private const val START = 150f
        private const val SWEEP = 240f   // de las 8 a las 4 del reloj
        private const val TAU = 0.42f    // segundos: cuanto más alto, más suave
    }
}
