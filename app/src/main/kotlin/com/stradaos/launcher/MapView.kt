package com.stradaos.launcher

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/** Tarjeta central: mapa estilizado con ruta roja (decorativo). */
class MapView(c: Context, scale: Float, radiusPx: Float) : View(c) {
    private val s: Float = scale
    private val radius: Float = radiusPx
    private val road = Paint(Paint.ANTI_ALIAS_FLAG)
    private val route = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val clip = Path()
    private val line = Path()
    /** Reutilizado en cada dibujo: onDraw no debe crear objetos. */
    private val bounds = RectF()

    init {
        road.style = Paint.Style.STROKE
        road.strokeCap = Paint.Cap.ROUND
        road.strokeJoin = Paint.Join.ROUND
        road.color = if (Theme.MAP_LIGHT) 0xFFD3D8E0.toInt() else 0xFF2B2F38.toInt()
        route.style = Paint.Style.STROKE
        route.strokeCap = Paint.Cap.ROUND
        route.strokeJoin = Paint.Join.ROUND
        setLayerType(LAYER_TYPE_SOFTWARE, null) // clipPath fiable en GPUs antiguas
    }

    override fun onDraw(cv: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        clip.reset()
        bounds.set(0f, 0f, w, h)
        clip.addRoundRect(bounds, radius, radius, Path.Direction.CW)
        cv.save()
        cv.clipPath(clip)
        cv.drawColor(if (Theme.MAP_LIGHT) 0xFFEDF0F4.toInt() else 0xFF1A1D23.toInt())
        drawRoads(cv, w, h)
        drawBackgroundRoute(cv, w, h)
        drawRoute(cv, w, h)
        drawPosition(cv, w, h)
        cv.restore()
    }

    private fun drawRoads(cv: Canvas, w: Float, h: Float) {
        for (r in ROADS) {
            road.strokeWidth = r[4] * s
            cv.drawLine(r[0] * w, r[1] * h, r[2] * w, r[3] * h, road)
        }
    }

    private fun drawBackgroundRoute(cv: Canvas, w: Float, h: Float) {
        line.reset()
        line.moveTo(-0.1f * w, 0.95f * h)
        line.lineTo(0.45f * w, 0.55f * h)
        line.lineTo(1.1f * w, 0.85f * h)
        road.strokeWidth = 6 * s
        cv.drawPath(line, road)
    }

    private fun drawRoute(cv: Canvas, w: Float, h: Float) {
        val kx = w / 420f
        val ky = h / 380f
        line.reset()
        line.moveTo(ROUTE[0] * kx, ROUTE[1] * ky)
        var i = 2
        while (i < ROUTE.size) {
            line.lineTo(ROUTE[i] * kx, ROUTE[i + 1] * ky)
            i += 2
        }
        route.color = (Theme.RED and 0x00FFFFFF) or 0x40000000
        route.strokeWidth = 14 * s
        cv.drawPath(line, route)
        route.color = Theme.RED
        route.strokeWidth = 5 * s
        cv.drawPath(line, route)
    }

    private fun drawPosition(cv: Canvas, w: Float, h: Float) {
        val kx = w / 420f
        val ky = h / 380f
        val px = 242 * kx
        val py = 196 * ky
        fill.color = (Theme.RED and 0x00FFFFFF) or 0x40000000
        cv.drawCircle(px, py, 18 * s, fill)
        fill.color = Color.WHITE
        cv.drawCircle(px, py, 9 * s, fill)
        fill.color = Theme.RED
        cv.drawCircle(px, py, 6 * s, fill)
    }

    private companion object {
        // carreteras en coordenadas normalizadas: x1,y1,x2,y2,ancho(px de diseño)
        val ROADS = arrayOf(
            floatArrayOf(-0.1f, 0.18f, 1.1f, 0.05f, 10f),
            floatArrayOf(-0.1f, 0.45f, 1.1f, 0.30f, 14f),
            floatArrayOf(-0.1f, 0.78f, 1.1f, 0.60f, 8f),
            floatArrayOf(0.12f, -0.1f, 0.30f, 1.1f, 8f),
            floatArrayOf(0.55f, -0.1f, 0.62f, 1.1f, 16f),
            floatArrayOf(0.86f, -0.1f, 0.80f, 1.1f, 8f)
        )

        // ruta en px de diseño (tarjeta 420x380)
        val ROUTE = floatArrayOf(248f, 330f, 246f, 250f, 240f, 140f, 330f, 112f, 470f, 92f)
    }
}
