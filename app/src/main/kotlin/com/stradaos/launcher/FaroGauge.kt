package com.stradaos.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View

/**
 * Velocímetro del tema Faro (Bloque 16): aro fino abierto abajo con el avance más grueso (grafito en claro, cobre con
 * brillo en oscuro). Tres modos, los mismos de StradaOS: 2 mixto (aro + número grande), 1 analógico (aro con puntos y
 * una aguja fina) y 0 digital (número grande con una línea de avance debajo). El circulito del límite solo aparece
 * cuando la navegación integrada trae el límite real de la vía.
 *
 * Igual que Gauge: la aguja y el número se acercan a la velocidad nueva fotograma a fotograma (sin saltos entre
 * lecturas del GPS) y solo redibuja mientras se mueve. Funciona desde Android 4.1.
 */
class FaroGauge(c: Context, scale: Float) : View(c) {

    private val k: Float
    private var mode = 2
    private var light = false
    private var mph = false
    private var ok = false
    /** Carbono: avance plateado en vez de cobre. */
    private var cDeep = Faro.COPPER_DEEP
    private var cMid = Faro.COPPER
    private var cLight = Faro.COPPER_LIGHT
    private var max = 200f
    private var target = 0f
    private var cur = 0f
    private var last = 0L
    private var limit = 0
    private var text = 0xFFF2F3F5.toInt()
    private var muted = 0xFF8C919A.toInt()
    private var track = 0xFF2A2D33.toInt()

    private val pTrack = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pProg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pGlow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pDot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pNum = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pBig = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pUnit = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pBg = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()
    private val rot = Matrix()

    init {
        k = scale
        for (p in arrayOf(pTrack, pProg, pGlow)) { p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND }
        pBig.textAlign = Paint.Align.CENTER
        pBig.typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
        pUnit.textAlign = Paint.Align.CENTER
        pNum.textAlign = Paint.Align.CENTER
    }

    /** Colores del tema (claro u oscuro). */
    fun setTheme(isLight: Boolean, textColor: Int, mutedColor: Int) {
        light = isLight
        text = textColor
        muted = mutedColor
        track = Faro.track(isLight)
        val carb = Prem.carb()
        cDeep = if (carb) Carbono.SILVER_DEEP else Faro.COPPER_DEEP
        cMid = if (carb) Carbono.SILVER else Faro.COPPER
        cLight = if (carb) Carbono.SILVER_LIGHT else Faro.COPPER_LIGHT
        invalidate()
    }

    /** 0 digital, 1 analógico, 2 mixto (el valor de la preferencia «speedo»). */
    fun setMode(m: Int) { mode = m; invalidate() }

    fun setUnit(isMph: Boolean) { mph = isMph; max = if (isMph) 120f else 200f; invalidate() }

    /** Límite de la vía en la unidad elegida (0 = desconocido: no se muestra). */
    fun setLimit(l: Int) { if (l != limit) { limit = l; invalidate() } }

    /** Cuentarrevoluciones chico centrado debajo de «km/h» (ver [Tach]). */
    private val tach = Tach()

    /** RPM del escáner para el cuentarrevoluciones chico; NaN lo esconde. */
    fun setRpm(rpm: Float) { if (tach.set(rpm)) postInvalidateOnAnimation() }

    /** Velocidad ya en la unidad elegida. Sin GPS el avance vuelve a cero y el número muestra «--». */
    fun setSpeed(v: Float, hasFix: Boolean) {
        ok = hasFix
        val t = if (hasFix) Math.max(0f, Math.min(max * 1.05f, v)) else 0f
        if (t == target) { invalidate(); return }
        target = t
        if (last == 0L) last = SystemClock.uptimeMillis() - 16
        postInvalidateOnAnimation()
    }

    private fun progColor(): Int = if (light) text else cLight

    override fun onDraw(c: Canvas) {
        drawGauge(c)
        // el cuentarrevoluciones va encima de todo (el brillo del modo claro no lo apaga)
        val d = Math.min(width, height).toFloat()
        if (d <= 0) return
        if (tach.step()) postInvalidateOnAnimation()
        if (tach.visible()) {
            // centrado debajo de «km/h», en el hueco de abajo del aro (el aro deja libres los 90° de abajo)
            val cx = width / 2f
            val cy = height / 2f
            if (mode == 0) {
                // digital: debajo de la línea de avance (que va en cy + 0,31·d)
                val tr = d * 0.08f
                tach.draw(c, cx, cy + d * 0.34f + tr, tr, 0xFFE5332A.toInt(), text, muted)
            } else {
                // analógico y mixto: «km/h» va en cy + 0,46·r (0,50·r en el analógico)
                val r = d / 2f * 0.80f
                val tr = r * 0.28f
                tach.draw(c, cx, cy + r * (if (mode == 1) 0.86f else 0.82f), tr, 0xFFE5332A.toInt(), text, muted)
            }
        }
    }

    private fun drawGauge(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        if (last != 0L) {
            val dt = Math.min(0.1f, Math.max(0f, (now - last) / 1000f))
            cur += (target - cur) * (1f - Math.exp((-dt / TAU).toDouble()).toFloat())
            if (Math.abs(target - cur) < 0.04f) { cur = target; last = 0 }
            else { last = now; postInvalidateOnAnimation() }
        }
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val cy = h / 2f
        val d = Math.min(w, h)
        if (d <= 0) return
        // brillo detrás del velocímetro en el modo claro (como la referencia)
        if (light) {
            pBg.shader = RadialGradient(cx, cy, d / 2f, intArrayOf(0xD9FFFFFF.toInt(), 0x66FFFFFF, 0x00FFFFFF),
                floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, d / 2f, pBg)
        }
        val frac = Math.max(0f, Math.min(1f, cur / max))
        val num = if (ok) Math.round(if (cur < 1.5f && target == 0f) 0f else cur).toString() else "--"
        val unit = if (mph) "mph" else "km/h"
        if (mode == 0) { drawDigital(c, w, h, cx, cy, d, frac, num, unit); return }

        val r = d / 2f * 0.80f
        rect.set(cx - r, cy - r, cx + r, cy + r)
        // pista fina
        pTrack.color = track
        pTrack.strokeWidth = Math.max(1.5f, r * 0.028f)
        c.drawArc(rect, START, SWEEP, false, pTrack)
        val sweep = SWEEP * frac
        if (sweep > 0.5f) {
            if (!light) {
                // brillo: el mismo arco ancho y casi transparente
                pGlow.shader = null
                pGlow.color = Aurora.a(cMid, 0.16f)
                pGlow.strokeWidth = r * 0.17f
                c.drawArc(rect, START, sweep, false, pGlow)
                val f = Math.max(0.02f, sweep / 360f)
                val sg = SweepGradient(cx, cy, intArrayOf(cDeep, cMid, cLight, cLight),
                    floatArrayOf(0f, f * 0.5f, f, 1f))
                rot.setRotate(START, cx, cy)
                sg.setLocalMatrix(rot)
                pProg.shader = sg
                pProg.color = 0xFF000000.toInt()
            } else {
                pProg.shader = null
                pProg.color = text
            }
            pProg.strokeWidth = r * 0.065f
            c.drawArc(rect, START, sweep, false, pProg)
            pProg.shader = null
        }
        if (mode == 1) {
            // puntos cada 20 y números chicos cada 40
            pDot.style = Paint.Style.FILL
            pNum.color = muted
            pNum.textSize = r * 0.13f
            var v = 0
            while (v <= max) {
                val a = Math.toRadians((START + SWEEP * v / max).toDouble())
                val cs = Math.cos(a).toFloat()
                val sn = Math.sin(a).toFloat()
                val major = v % 20 == 0
                pDot.color = if (major) Aurora.a(text, 0.55f) else Aurora.a(text, 0.22f)
                c.drawCircle(cx + cs * r * 0.86f, cy + sn * r * 0.86f, r * (if (major) 0.022f else 0.013f), pDot)
                if (v % 40 == 0) {
                    val rl = r * 0.68f
                    c.drawText(v.toString(), cx + cs * rl, cy + sn * rl - (pNum.ascent() + pNum.descent()) / 2f, pNum)
                }
                v += 10
            }
            // aguja fina
            val na = Math.toRadians((START + sweep).toDouble())
            val ncs = Math.cos(na).toFloat()
            val nsn = Math.sin(na).toFloat()
            pGlow.shader = null
            pGlow.strokeWidth = Math.max(2f, r * 0.03f)
            pGlow.color = progColor()
            c.drawLine(cx + ncs * r * 0.10f, cy + nsn * r * 0.10f, cx + ncs * r * 0.80f, cy + nsn * r * 0.80f, pGlow)
            pDot.color = progColor()
            c.drawCircle(cx, cy, r * 0.06f, pDot)
            pUnit.color = muted
            pUnit.textSize = r * 0.13f
            c.drawText(if (ok) "$num $unit" else unit, cx, cy + r * 0.50f, pUnit)
        } else {
            pBig.color = text
            pBig.textSize = r * 0.68f
            c.drawText(num, cx, cy + r * 0.20f, pBig)
            pUnit.color = muted
            pUnit.textSize = r * 0.14f
            c.drawText(unit, cx, cy + r * 0.46f, pUnit)
        }
        drawLimit(c, cx + r * 0.98f, cy - r * 0.86f, r * 0.20f)
    }

    private fun drawDigital(c: Canvas, w: Float, h: Float, cx: Float, cy: Float, d: Float, frac: Float, num: String, unit: String) {
        pBig.color = text
        pBig.textSize = d * 0.40f
        val base = cy + d * 0.10f
        c.drawText(num, cx, base, pBig)
        pUnit.color = muted
        pUnit.textSize = d * 0.08f
        c.drawText(unit, cx, base + d * 0.12f, pUnit)
        // línea de avance
        val lw = d * 0.56f
        val y = base + d * 0.21f
        val x0 = cx - lw / 2
        val x1 = cx + lw / 2
        pTrack.color = track
        pTrack.strokeWidth = Math.max(1.5f, d * 0.014f)
        c.drawLine(x0, y, x1, y, pTrack)
        if (frac > 0.005f) {
            pProg.shader = null
            pProg.color = if (light) text else cMid
            pProg.strokeWidth = Math.max(2f, d * 0.024f)
            c.drawLine(x0, y, x0 + lw * frac, y, pProg)
        }
        drawLimit(c, cx + d * 0.36f, cy - d * 0.30f, d * 0.08f)
    }

    /** Circulito del límite (solo con la navegación integrada y la vía con límite conocido). */
    private fun drawLimit(c: Canvas, x: Float, y: Float, rr: Float) {
        if (limit <= 0) return
        val over = ok && cur > limit + 2
        pDot.style = Paint.Style.FILL
        pDot.color = if (light) 0xFFFFFFFF.toInt() else 0xFF17191D.toInt()
        c.drawCircle(x, y, rr, pDot)
        pDot.style = Paint.Style.STROKE
        pDot.strokeWidth = Math.max(1.5f, rr * 0.16f)
        pDot.color = if (over) 0xFFFF453A.toInt() else if (light) 0xFFC9CDD3.toInt() else 0xFF3A3E45.toInt()
        c.drawCircle(x, y, rr, pDot)
        pDot.style = Paint.Style.FILL
        pNum.color = text
        pNum.textSize = rr * (if (limit >= 100) 0.78f else 0.92f)
        pNum.typeface = Typeface.DEFAULT_BOLD
        c.drawText(limit.toString(), x, y - (pNum.ascent() + pNum.descent()) / 2f, pNum)
        pNum.typeface = Typeface.DEFAULT
    }

    private companion object {
        private const val START = 135f
        private const val SWEEP = 270f
        private const val TAU = 0.42f
    }
}
