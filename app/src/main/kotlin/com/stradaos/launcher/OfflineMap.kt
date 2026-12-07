package com.stradaos.launcher

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.text.Normalizer
import java.util.Arrays
import java.util.Collections
import java.util.Locale
import java.util.PriorityQueue

/**
 * Mapa sin conexión: lee un archivo .map de mapsforge (p. ej. colombia.map de download.mapsforge.org) y dibuja
 * teselas de 256 px con el estilo de StradaOS (claro u oscuro), sin internet.
 *
 * El lector sigue la especificación del formato y está adaptado del lector de mapsforge
 * (https://github.com/mapsforge/mapsforge, LGPL-3.0; © mapsforge.org y colaboradores), reducido a lo que el mapa
 * del inicio necesita. Los datos del mapa son © colaboradores de OpenStreetMap (ODbL).
 */
class OfflineMap private constructor(
    /** El archivo por su ruta; null si se abrió con el selector de Android (versión Play, Android 11+). */
    @JvmField val file: File?,
    /** Lo que quedó en el ajuste «map_file» (ruta o content://…) y el nombre que se muestra. */
    @JvmField val id: String,
    @JvmField val name: String,
    private val raf: Closeable
) {
    // ── archivo ──
    private val ch: FileChannel = if (raf is RandomAccessFile) raf.channel else (raf as java.io.FileInputStream).channel
    @JvmField var fileSize: Long = 0
    @JvmField var mapDate: Long = 0
    @JvmField var minLat: Double = 0.0
    @JvmField var minLon: Double = 0.0
    @JvmField var maxLat: Double = 0.0
    @JvmField var maxLon: Double = 0.0
    private var debug = false
    private lateinit var poiK: Array<String>
    private lateinit var poiV: Array<String>
    private lateinit var wayK: Array<String>
    private lateinit var wayV: Array<String>
    private var subs: Array<Sub?>? = null   // por nivel de zoom
    private var zMin = 127
    private var zMax = -128

    class Sub {
        @JvmField var base = 0
        @JvmField var zMin = 0
        @JvmField var zMax = 0
        @JvmField var start = 0L
        @JvmField var size = 0L
        @JvmField var indexStart = 0L
        @JvmField var indexEnd = 0L
        @JvmField var left = 0L
        @JvmField var top = 0L
        @JvmField var right = 0L
        @JvmField var bottom = 0L
        @JvmField var w = 0L
        @JvmField var h = 0L
        @JvmField var blocks = 0L
    }

    private val indexCache = object : LinkedHashMap<Long, ByteArray>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, ByteArray>): Boolean = size > 48
    }
    private var blockBytes = 0L
    private val blockCache = LinkedHashMap<Long, ByteArray>(16, 0.75f, true)

    // estadísticas para el diagnóstico
    @JvmField @Volatile var rendered = 0
    @JvmField @Volatile var renderMs = 0L

    private val range = arrayOfNulls<LongArray>(23)   // por zoom: {x0, x1, y0, y1} de las teselas del archivo

    init {
        fileSize = ch.size()
        try {
            val head = read(0, 24)
            val magic = String(head, 0, 20, Charsets.UTF_8)
            if (magic != "mapsforge binary OSM") throw IOException("no es un mapa de mapsforge (.map)")
            val rest = getInt(head, 20)
            if (rest < 70 || rest > 1000000) throw IOException("cabecera inválida")
            val b = Buf(read(24, rest))
            val version = b.int32()
            if (version < 3 || version > 5) throw IOException("versión de mapa no compatible: " + version)
            if (b.int64() != fileSize) throw IOException("el archivo está incompleto (¿se copió entero?)")
            mapDate = b.int64()
            minLat = b.int32() / 1e6
            minLon = b.int32() / 1e6
            maxLat = b.int32() / 1e6
            maxLon = b.int32() / 1e6
            b.short16()                                   // tamaño de tesela del archivo (no se usa)
            val proj = b.str()
            if (proj != "Mercator") throw IOException("proyección no compatible: " + proj)
            val flags = b.byte8()
            debug = (flags and 0x80) != 0
            if ((flags and 0x40) != 0) {
                b.int32()
                b.int32()
            }
            if ((flags and 0x20) != 0) b.byte8()
            if ((flags and 0x10) != 0) b.str()
            if ((flags and 0x08) != 0) b.str()
            if ((flags and 0x04) != 0) b.str()
            val pt = tags(b)
            poiK = pt[0]
            poiV = pt[1]
            val wt = tags(b)
            wayK = wt[0]
            wayV = wt[1]
            val n = b.byte8()
            if (n < 1) throw IOException("mapa sin datos")
            val tmp = arrayOfNulls<Sub>(n)
            for (i in 0 until n) {
                val s = Sub()
                s.base = b.byte8()
                s.zMin = b.byte8()
                s.zMax = b.byte8()
                s.start = b.int64()
                s.size = b.int64()
                if (s.base < 0 || s.base > 20 || s.zMin > s.zMax || s.start < 70 || s.start >= fileSize) throw IOException("subarchivo inválido")
                s.indexStart = s.start + (if (debug) 16 else 0)
                s.left = tileX(minLon, s.base)
                s.right = tileX(maxLon, s.base)
                s.top = tileY(maxLat, s.base)
                s.bottom = tileY(minLat, s.base)
                s.w = s.right - s.left + 1
                s.h = s.bottom - s.top + 1
                s.blocks = s.w * s.h
                s.indexEnd = s.indexStart + s.blocks * 5
                tmp[i] = s
                zMin = Math.min(zMin, s.zMin)
                zMax = Math.max(zMax, s.zMax)
            }
            val all = arrayOfNulls<Sub>(zMax + 1)
            for (s in tmp) {
                val sb = s ?: continue
                for (z in sb.zMin..sb.zMax) all[z] = sb
            }
            subs = all
        } catch (e: IOException) {
            close()
            throw e
        } catch (e: RuntimeException) {
            close()
            throw IOException("archivo dañado (" + e.javaClass.simpleName + ")")
        }
    }

    private constructor(f: File) : this(f, f.absolutePath, f.name, RandomAccessFile(f, "r"))

    fun close() {
        try {
            ch.close()
        } catch (ignored: Throwable) {
        }
        try {
            raf.close()
        } catch (ignored: Throwable) {
        }
    }

    /** ¿La tesela cae (al menos en parte) dentro del área del archivo? */
    fun covers(z: Int, x: Int, y: Int): Boolean {
        val n = (1 shl z).toDouble()
        val lon0 = x / n * 360 - 180
        val lon1 = (x + 1) / n * 360 - 180
        val lat0 = tileLat((y + 1).toLong(), z)
        val lat1 = tileLat(y.toLong(), z)
        return lon1 >= minLon && lon0 <= maxLon && lat1 >= minLat && lat0 <= maxLat
    }

    /** Como covers(), pero con los límites ya calculados (se llama en cada cuadro). */
    fun coversFast(z: Int, x: Int, y: Int): Boolean {
        if (z < 0 || z > 22) return false
        var r = range[z]
        if (r == null) {
            r = longArrayOf(tileX(minLon, z), tileX(maxLon, z), tileY(maxLat, z), tileY(minLat, z))
            range[z] = r
        }
        return x >= r[0] && x <= r[1] && y >= r[2] && y <= r[3]
    }

    /** ¿El punto está dentro del área del archivo? */
    fun contains(lat: Double, lon: Double): Boolean {
        return lat >= minLat && lat <= maxLat && lon >= minLon && lon <= maxLon
    }

    // ── lectura de bajo nivel ──

    private fun read(pos: Long, len: Int): ByteArray {
        val out = ByteArray(len)
        val bb = ByteBuffer.wrap(out)
        synchronized(ch) {
            ch.position(pos)
            while (bb.hasRemaining()) if (ch.read(bb) < 0) throw IOException("fin de archivo inesperado")
        }
        return out
    }

    private fun tags(b: Buf): Array<Array<String>> {
        val n = b.short16()
        val k = Array(n) { "" }
        val v = Array(n) { "" }
        for (i in 0 until n) {
            val t = b.str()
            val eq = t.indexOf('=')
            k[i] = if (eq < 0) t else t.substring(0, eq)
            v[i] = if (eq < 0) "" else t.substring(eq + 1)
        }
        return arrayOf(k, v)
    }

    /** Búfer con las lecturas del formato (enteros de largo variable, cadenas UTF-8…). */
    class Buf(val d: ByteArray) {
        var p = 0
        fun byte8(): Int = d[p++].toInt()
        fun short16(): Int {
            p += 2
            return (d[p - 2].toInt() shl 8) or (d[p - 1].toInt() and 0xff)
        }

        fun int32(): Int {
            p += 4
            return (d[p - 4].toInt() shl 24) or ((d[p - 3].toInt() and 0xff) shl 16) or ((d[p - 2].toInt() and 0xff) shl 8) or (d[p - 1].toInt() and 0xff)
        }

        fun int64(): Long {
            var v = 0L
            for (i in 0 until 8) v = (v shl 8) or (d[p + i].toLong() and 0xffL)
            p += 8
            return v
        }

        fun uvar(): Int {
            var v = 0
            var sh = 0
            while ((d[p].toInt() and 0x80) != 0) {
                v = v or ((d[p++].toInt() and 0x7f) shl sh)
                sh += 7
            }
            return v or (d[p++].toInt() shl sh)
        }

        fun svar(): Int {
            var v = 0
            var sh = 0
            while ((d[p].toInt() and 0x80) != 0) {
                v = v or ((d[p++].toInt() and 0x7f) shl sh)
                sh += 7
            }
            if ((d[p].toInt() and 0x40) != 0) return -(v or ((d[p++].toInt() and 0x3f) shl sh))
            return v or ((d[p++].toInt() and 0x3f) shl sh)
        }

        fun str(): String = str(uvar())
        fun str(len: Int): String {
            if (len < 0 || p + len > d.size) throw IndexOutOfBoundsException("cadena")
            p += len
            return String(d, p - len, len, Charsets.UTF_8)
        }
    }

    private fun indexEntry(s: Sub, block: Long): Long {
        val ib = block / 128
        val key = s.start * 31 + ib
        val blk: ByteArray = synchronized(indexCache) { indexCache[key] } ?: run {
            val pos = s.indexStart + ib * 640
            val len = Math.min(640L, s.indexEnd - pos).toInt()
            val data = read(pos, len)
            synchronized(indexCache) { indexCache[key] = data }
            data
        }
        val o = (block % 128).toInt() * 5
        return ((blk[o].toLong() and 0xffL) shl 32) or ((blk[o + 1].toLong() and 0xffL) shl 24) or
            ((blk[o + 2].toLong() and 0xffL) shl 16) or ((blk[o + 3].toLong() and 0xffL) shl 8) or (blk[o + 4].toLong() and 0xffL)
    }

    private fun block(s: Sub, block: Long): ByteArray? {
        val key = s.start * 1000003L + block
        synchronized(blockCache) {
            val c = blockCache[key]
            if (c != null) return c
        }
        val cur = indexEntry(s, block) and 0x7FFFFFFFFFL
        if (cur < 1 || cur > s.size) return null
        val next = if (block + 1 == s.blocks) s.size else indexEntry(s, block + 1) and 0x7FFFFFFFFFL
        if (next > s.size) return null
        val len = next - cur
        if (len <= 0 || len > 10000000 || s.start + cur + len > fileSize) return null
        val data = read(s.start + cur, len.toInt())
        synchronized(blockCache) {
            blockCache[key] = data
            blockBytes += data.size
            // caché de bloques: ~12 MB (los bloques de una ciudad grande pueden pesar 1-3 MB)
            val it = blockCache.entries.iterator()
            while ((blockBytes > 12L * 1024 * 1024 || blockCache.size > 12) && it.hasNext()) {
                val e = it.next()
                if (e.key == key) continue
                blockBytes -= e.value.size
                it.remove()
            }
        }
        return data
    }

    // ── proyección (Mercator, en unidades de tesela) ──

    // ── datos de una tesela ──

    /** Elemento ya clasificado y en píxeles de la tesela. */
    class W {
        @JvmField var kind = 0
        @JvmField var layer = 0
        @JvmField var tunnel = false
        @JvmField var name: String? = null
        @JvmField var ref: String? = null
        @JvmField var pts: Array<FloatArray>? = null
    }

    private fun roadClass(v0: String): Int {
        var v = v0
        if (v.endsWith("_link")) v = v.substring(0, v.length - 5)
        if (v == "pedestrian") return 2
        for (i in ROADS.indices) if (ROADS[i] == v) return i
        return -1
    }

    private fun classify(ids: IntArray, n: Int, z: Int): Int {
        var kind = 0
        for (i in 0 until n) {
            val k = wayK[ids[i]]
            val v = wayV[ids[i]]
            var c = 0
            if (k == "highway") {
                val rc = roadClass(v)
                if (rc >= 0) {
                    val minZ = if (rc >= 6) 0 else if (rc >= 3) 13 else if (rc == 2) 14 else 15
                    if (z >= minZ) c = ROAD + rc
                }
            } else if (k == "natural") {
                if (v == "sea" || v == "issea") c = SEA
                else if (v == "nosea" || v == "land") c = LAND
                else if (v == "water" || v == "bay") c = WATER
                else if (v == "wood") c = FOREST
                else if (v == "scrub" || v == "grassland" || v == "heath") c = GREEN
            } else if (k == "waterway") {
                if (v == "riverbank" || v == "dock") c = WATER
                else if (v == "river" || v == "canal") c = RIVER
                else if (z >= 14 && (v == "stream" || v == "drain" || v == "ditch")) c = STREAM
            } else if (k == "landuse") {
                if (v == "reservoir" || v == "basin") c = WATER
                else if (v == "forest") c = FOREST
                else if (v == "grass" || v == "meadow" || v == "recreation_ground" || v == "village_green" || v == "cemetery") c = GREEN
                else if (v == "residential" || v == "commercial" || v == "retail" || v == "industrial") c = URBAN
            } else if (k == "leisure") {
                if (v == "park" || v == "garden" || v == "pitch" || v == "golf_course" || v == "nature_reserve" || v == "playground" || v == "stadium") c = GREEN
            } else if (k == "building") {
                if (z >= 16 && v != "no") c = BUILDING
            } else if (k == "railway") {
                if (v == "rail" || v == "light_rail" || v == "narrow_gauge") c = RAIL
            }
            if (c > kind) kind = c   // una vía con building=* y highway=* queda como vía
        }
        return kind
    }

    private class Data {
        val ways = ArrayList<W>()
        val places = ArrayList<Array<Any>>()   // {nombre, x, y, rango}
    }

    private fun read(z: Int, x: Int, y: Int, size: Float): Data {
        val out = Data()
        val qz = Math.max(zMin, Math.min(zMax, z))
        val s = subs?.getOrNull(qz) ?: return out
        var fx: Long
        var fy: Long
        var tx: Long
        var ty: Long
        var useMask = false
        var mask = 0
        if (qz < s.base) {
            val d = s.base - qz
            fx = x.toLong() shl d
            fy = y.toLong() shl d
            tx = fx + (1L shl d) - 1
            ty = fy + (1L shl d) - 1
        } else if (qz > s.base) {
            val d = qz - s.base
            fx = (x ushr d).toLong()
            tx = fx
            fy = (y ushr d).toLong()
            ty = fy
            useMask = true
            mask = bitmask(x.toLong(), y.toLong(), d)
        } else {
            fx = x.toLong()
            tx = fx
            fy = y.toLong()
            ty = fy
        }
        val bx0 = Math.max(fx - s.left, 0)
        val by0 = Math.max(fy - s.top, 0)
        val bx1 = Math.min(tx - s.left, s.w - 1)
        val by1 = Math.min(ty - s.top, s.h - 1)
        val scale = (1 shl z).toDouble()
        var row = by0
        while (row <= by1) {
            var col = bx0
            while (col <= bx1) {
                val bn = row * s.w + col
                val data = block(s, bn)
                if (data != null) {
                    val tLat = tileLat(s.top + row, s.base)
                    val tLon = (s.left + col).toDouble() / (1L shl s.base) * 360 - 180
                    try {
                        parseBlock(Buf(data), s, qz, useMask, mask, tLat, tLon, z, x, y, size, scale, out)
                    } catch (e: RuntimeException) {
                        // bloque dañado o fuera de rango: se ignora, el resto de la tesela se dibuja igual
                    }
                }
                col++
            }
            row++
        }
        return out
    }

    private fun parseBlock(b: Buf, s: Sub, qz: Int, useMask: Boolean, mask: Int, tLat: Double, tLon: Double,
                           z: Int, x: Int, y: Int, size: Float, scale: Double, out: Data) {
        if (debug) b.str(32)
        val rows = s.zMax - s.zMin + 1
        val r = qz - s.zMin
        var pois = 0
        var ways = 0
        var cp = 0
        var cw = 0
        for (i in 0 until rows) {
            cp += b.uvar()
            cw += b.uvar()
            if (i == r) {
                pois = cp
                ways = cw
            }
        }
        var firstWay = b.uvar()
        firstWay += b.p
        if (firstWay > b.d.size) return
        val tagIds = IntArray(16)
        // POI: solo nombres de lugares (ciudad, barrio…)
        for (i in 0 until pois) {
            if (debug) b.str(32)
            val la = tLat + b.svar() / 1e6
            val lo = tLon + b.svar() / 1e6
            val sp = b.byte8()
            val nt = sp and 0x0f
            var rank = 0
            for (t in 0 until nt) {
                val id = b.uvar()
                if (id < 0 || id >= poiK.size) return
                tagIds[t] = id
            }
            for (t in 0 until nt) {
                val id = tagIds[t]
                skipVarValue(b, poiV[id], poiK[id])
                if (poiK[id] == "place") {
                    val v = poiV[id]
                    rank = if (v == "city") 5 else if (v == "town") 4 else if (v == "village" || v == "suburb") 3
                    else if (v == "neighbourhood" || v == "quarter") 2 else if (v == "hamlet") 1 else 0
                }
            }
            val fb = b.byte8()
            val name = if ((fb and 0x80) != 0) local(b.str()) else null
            if ((fb and 0x40) != 0) b.str()
            if ((fb and 0x20) != 0) b.svar()
            if (rank > 0 && name != null) {
                val minZ = if (rank >= 4) 0 else if (rank == 3) 13 else 15
                if (z >= minZ) out.places.add(arrayOf<Any>(name, ((lonX(lo, z) - x) * size).toFloat(), ((latY(la, z) - y) * size).toFloat(), rank))
            }
        }
        if (b.p > firstWay) return
        b.p = firstWay
        val margin = size * 0.15f
        for (i in 0 until ways) {
            if (debug) b.str(32)
            val sz = b.uvar()
            if (sz < 0) return
            val end = b.p + sz
            if (useMask) {
                val tm = b.short16()
                if ((mask and tm) == 0) {
                    b.p = end
                    continue
                }
            } else b.p += 2
            val sp = b.byte8()
            val layer = (sp and 0xf0) ushr 4
            val nt = sp and 0x0f
            var tunnel = false
            for (t in 0 until nt) {
                val id = b.uvar()
                if (id < 0 || id >= wayK.size) return
                tagIds[t] = id
            }
            for (t in 0 until nt) {
                val id = tagIds[t]
                skipVarValue(b, wayV[id], wayK[id])
                if (wayK[id] == "tunnel" && wayV[id] != "no") tunnel = true
            }
            val kind = classify(tagIds, nt, z)
            if (kind == 0) {
                b.p = end
                continue
            }
            val fb = b.byte8()
            val name = if ((fb and 0x80) != 0) local(b.str()) else null
            if ((fb and 0x40) != 0) b.str()
            val ref = if ((fb and 0x20) != 0) b.str() else null   // número de la vía («45»), para el nombre de la calle (#85)
            if ((fb and 0x10) != 0) {
                b.svar()
                b.svar()
            }
            val blocks = if ((fb and 0x08) != 0) b.uvar() else 1
            val dd = (fb and 0x04) != 0
            for (k in 0 until blocks) {
                val nc = b.uvar()
                if (nc < 1 || nc > Short.MAX_VALUE) return
                val pts = Array(nc) { FloatArray(0) }
                var minx = Float.MAX_VALUE
                var miny = Float.MAX_VALUE
                var maxx = -Float.MAX_VALUE
                var maxy = -Float.MAX_VALUE
                for (c in 0 until nc) {
                    val nn = b.uvar()
                    if (nn < 2 || nn > Short.MAX_VALUE) return
                    val p = FloatArray(nn * 2)
                    var la = tLat + b.svar() / 1e6
                    var lo = tLon + b.svar() / 1e6
                    var dla = 0.0
                    var dlo = 0.0
                    for (q in 0 until nn) {
                        if (q > 0) {
                            val a = b.svar() / 1e6
                            val o = b.svar() / 1e6
                            if (dd) {
                                dla += a
                                dlo += o
                                la += dla
                                lo += dlo
                            } else {
                                la += a
                                lo += o
                            }
                        }
                        val px = ((lonX(lo, z) - x) * size).toFloat()
                        val py = ((latY(la, z) - y) * size).toFloat()
                        p[q * 2] = px
                        p[q * 2 + 1] = py
                        if (px < minx) minx = px
                        if (px > maxx) maxx = px
                        if (py < miny) miny = py
                        if (py > maxy) maxy = py
                    }
                    pts[c] = p
                }
                if (maxx < -margin || minx > size + margin || maxy < -margin || miny > size + margin) continue
                val w = W()
                w.kind = kind
                w.layer = layer
                w.tunnel = tunnel
                w.name = name
                w.ref = ref
                w.pts = pts
                out.ways.add(w)
            }
            b.p = end
        }
    }

    /** Nombres en varios idiomas («Base\ren\bEnglish…»): se usa el principal (el local). */
    private fun local(s: String?): String? {
        if (s == null) return null
        val r = s.indexOf('\r')
        val n = if (r >= 0) s.substring(0, r) else s
        return if (n.trim().isEmpty()) null else n
    }

    // ── dibujo ──

    class Palette {
        @JvmField var land = 0
        @JvmField var sea = 0
        @JvmField var urban = 0
        @JvmField var green = 0
        @JvmField var forest = 0
        @JvmField var building = 0
        @JvmField var rail = 0
        @JvmField var text = 0
        @JvmField var halo = 0
        @JvmField var casing = 0
        @JvmField var minor = 0
        @JvmField var road = IntArray(ROADS.size)
    }

    /** Dibuja la tesela z/x/y en un mapa de bits de size×size. */
    fun render(z: Int, x: Int, y: Int, size: Int, light: Boolean, bright: Int): Bitmap {
        val t0 = System.currentTimeMillis()
        val d = read(z, x, y, size.toFloat())
        val pal = palette(light, bright)
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.RGB_565)
        val c = Canvas(bmp)
        c.drawColor(pal.land)
        val k = size / 256f
        val zf = Math.pow(2.0, (z - 16) * 0.8).toFloat()

        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        fill.style = Paint.Style.FILL
        val line = Paint(Paint.ANTI_ALIAS_FLAG)
        line.style = Paint.Style.STROKE
        line.strokeCap = Paint.Cap.ROUND
        line.strokeJoin = Paint.Join.ROUND
        val path = Path()

        // áreas y líneas que no son vías, en orden de tipo
        val order = intArrayOf(SEA, LAND, URBAN, GREEN, FOREST, WATER, RIVER, STREAM, BUILDING, RAIL)
        for (kind in order) {
            for (w in d.ways) {
                if (w.kind != kind) continue
                val area = kind <= WATER || kind == BUILDING
                val pts = w.pts
                if (area) {
                    fill.color = if (kind == SEA || kind == WATER) pal.sea else if (kind == LAND) pal.land else if (kind == URBAN) pal.urban
                    else if (kind == GREEN) pal.green else if (kind == FOREST) pal.forest else pal.building
                    path.reset()
                    path.fillType = Path.FillType.EVEN_ODD   // el primer anillo es el exterior; los demás, huecos
                    if (pts != null) for (p in pts) addPoly(path, p, true)
                    c.drawPath(path, fill)
                } else {
                    if (kind == RAIL) {
                        line.color = pal.rail
                        line.strokeWidth = Math.max(1f, 1.6f * k * Math.max(zf, 0.6f))
                    } else {
                        line.color = pal.sea
                        line.strokeWidth = Math.max(1f, (if (kind == RIVER) 5f else 1.6f) * k * zf)
                    }
                    path.reset()
                    if (pts != null) for (p in pts) addPoly(path, p, false)
                    c.drawPath(path, line)
                }
            }
        }

        // vías: por capa (túneles abajo, puentes arriba); en cada capa, bordes y luego relleno, de menor a mayor
        val roads = ArrayList<W>()
        for (w in d.ways) if (w.kind >= ROAD) roads.add(w)
        java.util.Collections.sort(roads, Comparator<W> { a, b -> if (a.layer != b.layer) a.layer - b.layer else a.kind - b.kind })
        var i = 0
        while (i < roads.size) {
            var j = i
            while (j < roads.size && roads[j].layer == roads[i].layer) j++
            for (pass in 0..1) {
                for (q in i until j) {
                    val w = roads[q]
                    val rc = w.kind - ROAD
                    val wd = Math.max(if (rc <= 1) 0.8f else 1.1f, ROAD_W[rc] * k * zf)
                    if (pass == 0) {
                        if (rc == 0) continue   // las trochas van sin borde
                        line.color = pal.casing
                        line.strokeWidth = wd + Math.max(1.2f, 1.6f * k)
                    } else {
                        line.color = pal.road[rc]
                        line.strokeWidth = wd
                    }
                    line.alpha = if (w.tunnel) 110 else 255
                    path.reset()
                    val pts = w.pts
                    if (pts != null) for (p in pts) addPoly(path, p, false)
                    c.drawPath(path, line)
                }
            }
            i = j
        }
        line.alpha = 255

        drawLabels(c, d, z, size, k, pal)
        rendered++
        renderMs += System.currentTimeMillis() - t0
        return bmp
    }

    private fun addPoly(path: Path, p: FloatArray, close: Boolean) {
        path.moveTo(p[0], p[1])
        var q = 2
        while (q < p.size) {
            path.lineTo(p[q], p[q + 1])
            q += 2
        }
        if (close) path.close()
    }

    private fun drawLabels(c: Canvas, d: Data, z: Int, size: Int, k: Float, pal: Palette) {
        val txt = Paint(Paint.ANTI_ALIAS_FLAG)
        txt.color = pal.text
        val halo = Paint(Paint.ANTI_ALIAS_FLAG)
        halo.color = pal.halo
        halo.style = Paint.Style.STROKE
        halo.strokeJoin = Paint.Join.ROUND
        val used = ArrayList<RectF>()
        val pad = 3 * k

        // nombres de calles, siguiendo la vía (solo si caben enteros dentro de la tesela)
        if (z >= 14) {
            txt.textSize = (if (z >= 16) 11f else 10f) * k
            halo.textSize = txt.textSize
            halo.strokeWidth = 3f * k
            val done = HashSet<String>()
            val named = ArrayList<W>()
            for (w in d.ways) if (w.kind >= ROAD && w.name != null && (z >= 15 || w.kind - ROAD >= 6)) named.add(w)
            java.util.Collections.sort(named, Comparator<W> { a, b -> b.kind - a.kind })   // primero las vías principales
            val pm = PathMeasure()
            val run = Path()
            for (w in named) {
                val nm = w.name ?: continue
                if (done.contains(nm)) continue
                val tw = txt.measureText(nm)
                val wp = w.pts ?: continue
                for (p in wp) {
                    // tramo más largo con todos sus puntos dentro de la tesela
                    var bestA = -1
                    var bestB = -1
                    var bestLen = 0f
                    var a = -1
                    var len = 0f
                    for (q in 0..p.size / 2) {
                        val inside = q < p.size / 2 && p[q * 2] >= pad && p[q * 2] <= size - pad && p[q * 2 + 1] >= pad && p[q * 2 + 1] <= size - pad
                        if (inside) {
                            if (a < 0) {
                                a = q
                                len = 0f
                            } else len += Math.hypot((p[q * 2] - p[q * 2 - 2]).toDouble(), (p[q * 2 + 1] - p[q * 2 - 1]).toDouble()).toFloat()
                        } else {
                            if (a >= 0 && q - 1 > a && len > bestLen) {
                                bestLen = len
                                bestA = a
                                bestB = q - 1
                            }
                            a = -1
                        }
                    }
                    if (bestA < 0 || bestLen < tw + 8 * k) continue
                    val rev = p[bestB * 2] < p[bestA * 2]   // que el texto no quede al revés
                    run.reset()
                    var minx = Float.MAX_VALUE
                    var miny = Float.MAX_VALUE
                    var maxx = -Float.MAX_VALUE
                    var maxy = -Float.MAX_VALUE
                    for (q in 0..bestB - bestA) {
                        val idx = if (rev) bestB - q else bestA + q
                        val px = p[idx * 2]
                        val py = p[idx * 2 + 1]
                        if (q == 0) run.moveTo(px, py) else run.lineTo(px, py)
                        minx = Math.min(minx, px)
                        maxx = Math.max(maxx, px)
                        miny = Math.min(miny, py)
                        maxy = Math.max(maxy, py)
                    }
                    val box = RectF(minx - 4 * k, miny - 6 * k, maxx + 4 * k, maxy + 6 * k)
                    var hit = false
                    for (u in used) if (RectF.intersects(u, box)) {
                        hit = true
                        break
                    }
                    if (hit) continue
                    pm.setPath(run, false)
                    val off = (pm.length - tw) / 2
                    val vo = txt.textSize * 0.35f
                    c.drawTextOnPath(nm, run, off, vo, halo)
                    c.drawTextOnPath(nm, run, off, vo, txt)
                    used.add(box)
                    done.add(nm)
                    break
                }
            }
        }

        // ciudades, pueblos y barrios
        java.util.Collections.sort(d.places, Comparator<Array<Any>> { a, b -> (b[3] as Int) - (a[3] as Int) })
        val bold = Paint(txt)
        bold.typeface = android.graphics.Typeface.DEFAULT_BOLD
        val bhalo = Paint(halo)
        bhalo.typeface = android.graphics.Typeface.DEFAULT_BOLD
        for (pl in d.places) {
            val name = pl[0] as String
            val px = pl[1] as Float
            val py = pl[2] as Float
            val rank = pl[3] as Int
            val ts = (if (rank >= 5) 15f else if (rank == 4) 13.5f else if (rank == 3) 12f else 11f) * k
            bold.textSize = ts
            bhalo.textSize = ts
            bhalo.strokeWidth = 3.5f * k
            val tw = bold.measureText(name)
            val box = RectF(px - tw / 2 - 2 * k, py - ts, px + tw / 2 + 2 * k, py + ts * 0.35f)
            if (box.left < pad || box.top < pad || box.right > size - pad || box.bottom > size - pad) continue
            var hit = false
            for (u in used) if (RectF.intersects(u, box)) {
                hit = true
                break
            }
            if (hit) continue
            c.drawText(name, px - tw / 2, py, bhalo)
            c.drawText(name, px - tw / 2, py, bold)
            used.add(box)
        }
    }

    fun describe(): String {
        val df = I18n.latin(java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM, I18n.loc))
        return name + " · " + (fileSize / (1024 * 1024)) + " MB · " + df.format(java.util.Date(mapDate))
    }

    // ───────────────────────── lectura directa y utilidades ─────────────────────────

    private fun blockRaw(s: Sub, block: Long): ByteArray? {
        synchronized(blockCache) {
            val c = blockCache[s.start * 1000003L + block]
            if (c != null) return c
        }
        val cur = indexEntry(s, block) and 0x7FFFFFFFFFL
        if (cur < 1 || cur > s.size) return null
        val next = if (block + 1 == s.blocks) s.size else indexEntry(s, block + 1) and 0x7FFFFFFFFFL
        if (next > s.size) return null
        val len = next - cur
        if (len <= 0 || len > 10000000 || s.start + cur + len > fileSize) return null
        return read(s.start + cur, len.toInt())
    }

    /**
     * 2.43 (#85): nombre de la vía por la que va el carro, como en Waze. Se leen las vías de la tesela de zoom 16 del
     * punto (unos 600 m, con su margen) y gana la vía con nombre más cercana, a menos de 30 m; si se conoce el rumbo,
     * las que cruzan de lado cuentan como más lejos (así, en un cruce gana la calle por la que se va y no la que
     * atraviesa). Sin nombre pero con número de vía («45») se usa el número. null si no hay ninguna cerca.
     */
    fun roadNameAt(lat: Double, lon: Double, br: Float): String? {
        if (!contains(lat, lon)) return null
        val z = 16
        val x = tileX(lon, z).toInt()
        val y = tileY(lat, z).toInt()
        val d = read(z, x, y, 256f)
        val px = (lonX(lon, z) - x) * 256
        val py = (latY(lat, z) - y) * 256
        val mpp = 40075016.686 * Math.cos(Math.toRadians(lat)) / (256.0 * (1 shl z))   // metros por px
        val hasBr = !br.isNaN()
        var best = Double.MAX_VALUE
        var out: String? = null
        for (w in d.ways) {
            val wp = w.pts
            if (w.kind < ROAD || wp == null) continue
            var nm = w.name?.trim()
            if (nm.isNullOrEmpty()) nm = w.ref?.trim()?.takeIf { it.isNotEmpty() }
            if (nm == null) continue
            for (p in wp) {
                var i = 0
                while (i + 3 < p.size) {
                    val ax = p[i].toDouble()
                    val ay = p[i + 1].toDouble()
                    val bx = p[i + 2].toDouble()
                    val by = p[i + 3].toDouble()
                    val vx = bx - ax
                    val vy = by - ay
                    val l2 = vx * vx + vy * vy
                    val t = if (l2 > 0) Math.max(0.0, Math.min(1.0, ((px - ax) * vx + (py - ay) * vy) / l2)) else 0.0
                    val dx = ax + vx * t - px
                    val dy = ay + vy * t - py
                    val dm = Math.sqrt(dx * dx + dy * dy) * mpp
                    if (dm > 30) {
                        i += 2
                        continue
                    }
                    var score = dm
                    if (hasBr && l2 > 0) {
                        val segBr = Math.toDegrees(Math.atan2(vx, -vy))   // y de la tesela crece hacia el sur
                        val diff = Math.toRadians(segBr - br)
                        score += 22 * Math.abs(Math.sin(diff))   // de lado: hasta 22 m «más lejos» (doble sentido: da igual ida o vuelta)
                    }
                    if (score < best) {
                        best = score
                        out = nm
                    }
                    i += 2
                }
            }
        }
        return out
    }

    // ───────────────────────── búsqueda sin conexión (lugares, POIs y calles) ─────────────────────────

    class SearchHit {
        @JvmField var name: String? = null
        @JvmField var tag: String? = null
        @JvmField var lat = 0.0
        @JvmField var lon = 0.0
        @JvmField var distM = 0.0
        @JvmField var score = 0
    }

    /** Busca ciudades, POIs o calles dentro del archivo .map sin usar red. */
    fun searchOffline(query: String?, cat: String?, nearLat: Double, nearLon: Double, limit: Int): ArrayList<SearchHit> {
        val out = ArrayList<SearchHit>()
        val subArr = subs
        if (subArr == null || subArr.isEmpty()) return out
        var nLat = nearLat
        var nLon = nearLon
        if (nLat.isNaN() || nLon.isNaN() || !contains(nLat, nLon)) {
            nLat = (minLat + maxLat) * 0.5
            nLon = (minLon + maxLon) * 0.5
        }
        val qFold = fold(query)
        val tokens = if (qFold.isNotEmpty()) qFold.split(Regex("\\s+")).toTypedArray() else emptyArray<String>()
        if (cat == null && tokens.isEmpty()) return out

        val bestByKey = HashMap<String, SearchHit>()
        val visitedSubBlocks = HashSet<Long>()
        val deadline = System.currentTimeMillis() + 1400L

        // 1. Subarchivos generales (ciudades y pueblos en toda la región/país cuando busca por texto)
        if (cat == null) {
            val overviews = ArrayList<Sub>()
            for (s in subArr) {
                if (s != null && s.zMax < zMax && !overviews.contains(s)) overviews.add(s)
            }
            for (s in overviews) {
                if (System.currentTimeMillis() > deadline) break
                if (s.blocks <= 48) {
                    var bn = 0L
                    while (bn < s.blocks) {
                        if (System.currentTimeMillis() > deadline) break
                        val col = bn % s.w
                        val row = bn / s.w
                        scanSearchBlock(s, row.toInt(), col.toInt(), false, qFold, tokens, null, nLat, nLon, bestByKey, visitedSubBlocks)
                        bn++
                    }
                } else {
                    scanSpiral(s, nLat, nLon, 3, false, qFold, tokens, null, bestByKey, visitedSubBlocks, deadline)
                }
            }
        }

        // 2. Subarchivo de detalle alrededor de la posición (POIs y calles con nombre)
        val detail = subArr.getOrNull(zMax)
        if (detail != null) {
            val rad = if (cat != null) 3 else 4 // hasta (2*rad+1)^2 bloques alrededor (~15-22 km)
            scanSpiral(detail, nLat, nLon, rad, cat == null, qFold, tokens, cat, bestByKey, visitedSubBlocks, deadline)
        }

        out.addAll(bestByKey.values)
        Collections.sort(out, Comparator<SearchHit> { a, b ->
            if (b.score != a.score) (if (b.score > a.score) 1 else -1)
            else (if (a.distM < b.distM) -1 else if (a.distM > b.distM) 1 else 0)
        })
        if (out.size > limit) return ArrayList(out.subList(0, limit))
        return out
    }

    private fun scanSpiral(s: Sub, nearLat: Double, nearLon: Double, maxRad: Int, scanWays: Boolean,
                           qFold: String, tokens: Array<String>, cat: String?,
                           best: HashMap<String, SearchHit>, visited: HashSet<Long>, deadline: Long) {
        val cCol = (tileX(nearLon, s.base) - s.left).toInt()
        val cRow = (tileY(nearLat, s.base) - s.top).toInt()
        for (r in 0..maxRad) {
            for (dr in -r..r) {
                for (dc in -r..r) {
                    if (Math.abs(dr) != r && Math.abs(dc) != r) continue
                    if (System.currentTimeMillis() > deadline) return
                    val rr = cRow + dr
                    val cc = cCol + dc
                    if (rr < 0 || rr >= s.h || cc < 0 || cc >= s.w) continue
                    scanSearchBlock(s, rr, cc, scanWays, qFold, tokens, cat, nearLat, nearLon, best, visited)
                }
            }
        }
    }

    private fun scanSearchBlock(s: Sub, row: Int, col: Int, scanWays: Boolean,
                                qFold: String, tokens: Array<String>, cat: String?,
                                nearLat: Double, nearLon: Double,
                                best: HashMap<String, SearchHit>, visited: HashSet<Long>) {
        val bn = row.toLong() * s.w + col
        val bKey = s.start * 1000003L + bn
        if (!visited.add(bKey)) return
        val data: ByteArray
        try {
            data = blockRaw(s, bn) ?: return
        } catch (e: Throwable) {
            return
        }
        val tLat = tileLat(s.top + row, s.base)
        val tLon = (s.left + col).toDouble() / (1L shl s.base) * 360 - 180
        val b = Buf(data)
        try {
            if (debug) b.str(32)
            val rows = s.zMax - s.zMin + 1
            var totalPois = 0
            var totalWays = 0
            for (i in 0 until rows) {
                totalPois += b.uvar()
                totalWays += b.uvar()
            }
            val firstWay = b.uvar() + b.p
            if (firstWay > b.d.size) return
            val tagIds = IntArray(16)
            for (i in 0 until totalPois) {
                if (debug) b.str(32)
                val la = tLat + b.svar() / 1e6
                val lo = tLon + b.svar() / 1e6
                val sp = b.byte8()
                val nt = sp and 0x0f
                for (t in 0 until nt) {
                    val id = b.uvar()
                    if (id < 0 || id >= poiK.size) return
                    tagIds[t] = id
                }
                var tagLabel: String? = null
                var boost = 0
                var catOk = cat == null
                for (t in 0 until nt) {
                    val id = tagIds[t]
                    val k = poiK[id]
                    val v = poiV[id]
                    skipVarValue(b, v, k)
                    if (k == "place") {
                        tagLabel = v
                        if (v == "city") boost = 50
                        else if (v == "town") boost = 40
                        else if (v == "village" || v == "suburb") boost = 30
                        else boost = 15
                    } else if (k == "amenity" || k == "shop" || k == "tourism" || k == "railway" || k == "aeroway") {
                        if (tagLabel == null) tagLabel = v
                        boost = Math.max(boost, 22)
                        if (cat != null && matchesCat(cat, k, v)) catOk = true
                    }
                }
                val fb = b.byte8()
                var name = if ((fb and 0x80) != 0) local(b.str()) else null
                if ((fb and 0x40) != 0) b.str()
                if ((fb and 0x20) != 0) b.svar()
                if (!catOk) continue
                if (name == null) {
                    if (cat == null) continue
                    name = prettyTag(tagLabel)
                }
                val matchSc = if (cat != null) 100 else matchScore(name, qFold, tokens)
                if (matchSc <= 0) continue
                val h = SearchHit()
                h.name = name
                h.tag = if (tagLabel != null) tagLabel else "poi"
                h.lat = la
                h.lon = lo
                h.distM = distM(nearLat, nearLon, la, lo)
                h.score = matchSc + boost - Math.min(45.0, h.distM / 5000.0).toInt()
                addHit(best, h)
            }
            if (!scanWays || b.p > firstWay) return
            b.p = firstWay
            for (i in 0 until totalWays) {
                if (debug) b.str(32)
                val sz = b.uvar()
                if (sz < 0) return
                val end = b.p + sz
                b.p += 2
                val sp = b.byte8()
                val nt = sp and 0x0f
                for (t in 0 until nt) {
                    val id = b.uvar()
                    if (id < 0 || id >= wayK.size) return
                    tagIds[t] = id
                }
                var hw: String? = null
                for (t in 0 until nt) {
                    val id = tagIds[t]
                    skipVarValue(b, wayV[id], wayK[id])
                    if (wayK[id] == "highway") hw = wayV[id]
                }
                if (roadRank(hw) < 0) {
                    b.p = end
                    continue
                }
                val fb = b.byte8()
                val name = if ((fb and 0x80) != 0) local(b.str()) else null
                if ((fb and 0x40) != 0) b.str()
                val ref = if ((fb and 0x20) != 0) b.str() else null
                if ((fb and 0x10) != 0) {
                    b.svar()
                    b.svar()
                }
                val label = if (name != null) name else (if (ref != null && ref.trim().isNotEmpty()) ref.trim() else null)
                val matchSc = if (label != null) matchScore(label, qFold, tokens) else 0
                if (matchSc <= 0) {
                    b.p = end
                    continue
                }
                val bc = if ((fb and 0x08) != 0) b.uvar() else 1
                if (bc >= 1 && b.p < end) {
                    val nc = b.uvar()
                    if (nc >= 1 && b.p < end) {
                        b.uvar()
                        val la = tLat + b.svar() / 1e6
                        val lo = tLon + b.svar() / 1e6
                        val h = SearchHit()
                        h.name = label
                        h.tag = "street"
                        h.lat = la
                        h.lon = lo
                        h.distM = distM(nearLat, nearLon, la, lo)
                        h.score = matchSc + 5 - Math.min(35.0, h.distM / 3000.0).toInt()
                        addHit(best, h)
                    }
                }
                b.p = end
            }
        } catch (ignored: RuntimeException) {
        }
    }

    private fun addHit(best: HashMap<String, SearchHit>, h: SearchHit) {
        val k = fold(h.name) + "|" + (if (h.tag == "street") "s" else "p")
        val prev = best[k]
        if (prev == null || h.score > prev.score || (h.score == prev.score && h.distM < prev.distM)) {
            best[k] = h
        }
    }

    private fun matchScore(name: String, qFold: String, tokens: Array<String>): Int {
        val nf = fold(name)
        if (nf.isEmpty()) return 0
        if (nf == qFold) return 140
        if (nf.startsWith(qFold)) return 115
        if (nf.contains(qFold)) return 95
        for (t in tokens) if (!nf.contains(t)) return 0
        return 80
    }

    private fun matchesCat(cat: String, k: String, v: String): Boolean {
        if (cat == "fuel") return k == "amenity" && v == "fuel"
        if (cat == "health") return k == "amenity" && (v == "hospital" || v == "clinic" || v == "pharmacy" || v == "doctors")
        if (cat == "parking") return k == "amenity" && v == "parking"
        if (cat == "food") return (k == "amenity" && (v == "restaurant" || v == "cafe" || v == "fast_food")) ||
            (k == "shop" && (v == "supermarket" || v == "convenience"))
        return false
    }

    private fun prettyTag(v: String?): String {
        if (v == "fuel") return "Estación de servicio"
        if (v == "hospital") return "Hospital"
        if (v == "clinic") return "Clínica"
        if (v == "pharmacy") return "Farmacia"
        if (v == "parking") return "Parqueadero"
        if (v == "restaurant") return "Restaurante"
        if (v == "supermarket") return "Supermercado"
        return v ?: "Lugar"
    }

    // ───────────────────────── enrutamiento sin conexión sobre .map (A* por corredor) ─────────────────────────

    class RawHop {
        @JvmField var lat = 0.0
        @JvmField var lon = 0.0
        @JvmField var distM = 0.0
        @JvmField var durS = 0.0
        @JvmField var name: String? = null
        @JvmField var rank = 0
        @JvmField var deg = 0
        @JvmField var roundabout = false
        @JvmField var maxSpeedKmh: Short = 0
        @JvmField var flags: Byte = 0
    }

    class RawRoute {
        @JvmField var startLat = 0.0
        @JvmField var startLon = 0.0
        @JvmField var totalDistM = 0.0
        @JvmField var totalDurS = 0.0
        @JvmField val hops = ArrayList<RawHop>()
    }

    private class REdge(t: Int, dist: Float, c: Float, n: String?, r: Int, rb: Boolean, fl: Byte, ms: Short) {
        @JvmField var to = t
        @JvmField var d = dist
        @JvmField var cost = c
        @JvmField var name = n
        @JvmField var rank: Byte = r.toByte()
        @JvmField var flags: Byte = fl
        @JvmField var roundabout = rb
        @JvmField var maxSpeedKmh: Short = ms
    }

    private class BEp {
        @JvmField var node = 0
        @JvmField var blkId = 0
        @JvmField var rank = 0
        @JvmField var dir: Byte = 0
    }

    private class BSeg {
        @JvmField var u = 0
        @JvmField var v = 0
        @JvmField var blkId = 0
        @JvmField var rank = 0
        @JvmField var name: String? = null
        @JvmField var oneway = false
        @JvmField var roundabout = false
        @JvmField var flags: Byte = 0
        @JvmField var maxSpeedKmh: Short = 0
    }

    private inner class CorridorGraph(s: Sub, r0: Int, r1: Int, c0: Int, c1: Int) {
        val sub: Sub = s
        val minRow: Int
        val maxRow: Int
        val minCol: Int
        val maxCol: Int
        val keyToId = HashMap<Long, Int>(8192)
        var latArr = DoubleArray(4096)
        var lonArr = DoubleArray(4096)
        var nodeRank = ByteArray(4096)
        var adj = arrayOfNulls<ArrayList<REdge>>(4096)
        var nNodes = 0
        var blocksLoaded = 0
        val loadedBlks = HashSet<Int>()
        val epBuckets = HashMap<Long, ArrayList<BEp>>()
        val segBuckets = HashMap<Long, ArrayList<BSeg>>()

        init {
            minRow = Math.max(0, r0)
            maxRow = Math.min(s.h.toInt() - 1, r1)
            minCol = Math.max(0, c0)
            maxCol = Math.min(s.w.toInt() - 1, c1)
        }

        fun nodeId(la: Double, lo: Double, rank: Int): Int {
            val qla = Math.round(la * 200000.0)
            val qlo = Math.round(lo * 200000.0)
            val k = (qla shl 32) or (qlo and 0xFFFFFFFFL)
            val ex = keyToId[k]
            if (ex != null) {
                val id = ex
                if (rank > nodeRank[id].toInt()) nodeRank[id] = rank.toByte()
                return id
            }
            val id = nNodes++
            if (id >= latArr.size) {
                val nl = latArr.size * 2
                latArr = Arrays.copyOf(latArr, nl)
                lonArr = Arrays.copyOf(lonArr, nl)
                nodeRank = Arrays.copyOf(nodeRank, nl)
                adj = Arrays.copyOf(adj, nl)
            }
            keyToId[k] = id
            latArr[id] = la
            lonArr[id] = lo
            nodeRank[id] = rank.toByte()
            return id
        }

        fun addEdge(u: Int, v: Int, d: Float, cost: Float, nm: String?, rank: Int, rb: Boolean, flags: Byte, maxSp: Short) {
            var l = adj[u]
            if (l == null) {
                l = ArrayList(4)
                adj[u] = l
            }
            for (i in 0 until l.size) {
                val ex = l[i]
                if (ex.to == v) {
                    if (cost < ex.cost) {
                        ex.cost = cost
                        ex.d = d
                        ex.name = nm
                        ex.rank = rank.toByte()
                        ex.roundabout = rb
                        ex.flags = flags
                        ex.maxSpeedKmh = maxSp
                    }
                    return
                }
            }
            l.add(REdge(v, d, cost, nm, rank, rb, flags, maxSp))
        }

        fun ensureAround(la: Double, lo: Double, padBlocks: Int) {
            val col = (tileX(lo, sub.base) - sub.left).toInt()
            val row = (tileY(la, sub.base) - sub.top).toInt()
            for (r in row - padBlocks..row + padBlocks) {
                for (c in col - padBlocks..col + padBlocks) {
                    if (blocksLoaded >= 120 || nNodes >= 85000) return
                    loadBlock(r, c)
                }
            }
        }

        fun loadBlock(row: Int, col: Int) {
            if (row < minRow || row > maxRow || col < minCol || col > maxCol) return
            val blkId = (row shl 16) or col
            if (!loadedBlks.add(blkId)) return
            blocksLoaded++
            val bn = row.toLong() * sub.w + col
            val data = blockRaw(sub, bn) ?: return
            val tLat = tileLat(sub.top + row, sub.base)
            val bLat = tileLat(sub.top + row + 1, sub.base)
            val tLon = (sub.left + col).toDouble() / (1L shl sub.base) * 360 - 180
            val rLon = (sub.left + col + 1).toDouble() / (1L shl sub.base) * 360 - 180
            val blk = Buf(data)
            if (debug) blk.str(32)
            val rows = sub.zMax - sub.zMin + 1
            var maxPois = 0
            var maxWays = 0
            for (z in 0 until rows) {
                maxPois += blk.uvar()
                maxWays += blk.uvar()
            }
            val firstWay = blk.uvar() + blk.p
            if (firstWay > data.size) return
            blk.p = firstWay
            val tagIds = IntArray(16)
            val newEps = ArrayList<BEp>()
            val newSegs = ArrayList<BSeg>()

            for (i in 0 until maxWays) {
                if (debug) blk.str(32)
                val sz = blk.uvar()
                if (sz < 0) return
                val end = blk.p + sz
                blk.p += 2
                val sp = blk.byte8()
                val nt = sp and 0x0f
                for (t in 0 until nt) {
                    val id = blk.uvar()
                    if (id < 0 || id >= wayK.size) return
                    tagIds[t] = id
                }
                var hw: String? = null
                var ow = 0
                var blocked = false
                var rb = false
                var toll = false
                var maxSp: Short = 0
                for (t in 0 until nt) {
                    val tid = tagIds[t]
                    val k = wayK[tid]
                    val v = wayV[tid]
                    val want = k == "maxspeed" || k == "maxspeed:forward" || k == "toll"
                    val value = readTagVar(blk, v, k, want)
                    if (k == "highway") hw = v
                    else if (k == "oneway") ow = if (v == "-1") -1 else if (v == "yes") 1 else 0
                    else if (k == "junction" && (v == "roundabout" || v == "circular")) rb = true
                    else if ((k == "motor_vehicle" || k == "access") && (v == "no" || v == "private")) blocked = true
                    else if (k == "toll") {
                        if (value != null && value != "no" && value != "false") toll = true
                    } else if (k == "maxspeed") {
                        val ms = parseMaxSpeedKmh(value)
                        if (ms > 0) maxSp = ms
                    } else if (k == "maxspeed:forward" && maxSp.toInt() == 0) {
                        val ms = parseMaxSpeedKmh(value)
                        if (ms > 0) maxSp = ms
                    }
                }
                val rank = roadRank(hw)
                if (rank < 0 || blocked) {
                    blk.p = end
                    continue
                }
                val edgeFlags = ((if (toll) FLAG_TOLL else 0) or (if (rank >= 9) FLAG_MOTORWAY else 0)).toByte()
                val fb = blk.byte8()
                var nm = if ((fb and 0x80) != 0) local(blk.str()) else ""
                if ((fb and 0x40) != 0) blk.str()
                val ref = if ((fb and 0x20) != 0) blk.str() else ""
                if (nm == null || nm.isEmpty()) nm = ref.trim()
                if (!rb && isRoundaboutName(nm)) rb = true
                if ((fb and 0x10) != 0) {
                    blk.svar()
                    blk.svar()
                }
                val bc = if ((fb and 0x08) != 0) blk.uvar() else 1
                val dd = (fb and 0x04) != 0
                for (k in 0 until bc) {
                    val nc = blk.uvar()
                    for (c in 0 until nc) {
                        val nn = blk.uvar()
                        var la = tLat + blk.svar() / 1e6
                        var lo = tLon + blk.svar() / 1e6
                        var dla = 0.0
                        var dlo = 0.0
                        var prevId = -1
                        var prevLa = 0.0
                        var prevLo = 0.0
                        for (q in 0 until nn) {
                            if (q > 0) {
                                val a = blk.svar() / 1e6
                                val o = blk.svar() / 1e6
                                if (dd) {
                                    dla += a
                                    dlo += o
                                    la += dla
                                    lo += dlo
                                } else {
                                    la += a
                                    lo += o
                                }
                            }
                            val id = nodeId(la, lo, rank)
                            if ((q == 0 || q == nn - 1) && nearBorder(la, lo, tLat, bLat, tLon, rLon)) {
                                val ep = BEp()
                                ep.node = id
                                ep.blkId = blkId
                                ep.rank = rank
                                ep.dir = (if (ow == 0) 0 else (if ((q == 0 && ow == 1) || (q == nn - 1 && ow == -1)) 1 else 2)).toByte()
                                val bk = bucketKey(la, lo)
                                var eb = epBuckets[bk]
                                if (eb == null) {
                                    eb = ArrayList(4)
                                    epBuckets[bk] = eb
                                }
                                eb.add(ep)
                                newEps.add(ep)
                            }
                            if (q > 0 && id != prevId) {
                                val d = distM(prevLa, prevLo, la, lo)
                                val spd = if (maxSp > 0) Math.min(speedMps(rank), maxSp / 3.6) else speedMps(rank)
                                val cost = d / spd
                                if (ow >= 0) addEdge(prevId, id, d.toFloat(), cost.toFloat(), nm, rank, rb, edgeFlags, maxSp)
                                if (ow <= 0) addEdge(id, prevId, d.toFloat(), cost.toFloat(), nm, rank, rb, edgeFlags, maxSp)
                                if (nearBorder(la, lo, tLat, bLat, tLon, rLon) || nearBorder(prevLa, prevLo, tLat, bLat, tLon, rLon)) {
                                    val sr = BSeg()
                                    sr.u = if (ow == -1) id else prevId
                                    sr.v = if (ow == -1) prevId else id
                                    sr.blkId = blkId
                                    sr.rank = rank
                                    sr.name = nm
                                    sr.oneway = ow != 0
                                    sr.roundabout = rb
                                    sr.flags = edgeFlags
                                    sr.maxSpeedKmh = maxSp
                                    val bk = bucketKey((prevLa + la) * 0.5, (prevLo + lo) * 0.5)
                                    var sb = segBuckets[bk]
                                    if (sb == null) {
                                        sb = ArrayList(4)
                                        segBuckets[bk] = sb
                                    }
                                    sb.add(sr)
                                    newSegs.add(sr)
                                }
                            }
                            prevId = id
                            prevLa = la
                            prevLo = lo
                        }
                    }
                }
                blk.p = end
            }
            for (ep in newEps) stitchEp(ep)
            for (sr in newSegs) {
                val bLa = Math.floor(latArr[sr.u] * 1000.0).toLong()
                val bLo = Math.floor(lonArr[sr.u] * 1000.0).toLong()
                for (dla in -1L..1L) {
                    for (dlo in -1L..1L) {
                        val eps = epBuckets[((bLa + dla) shl 32) or ((bLo + dlo) and 0xFFFFFFFFL)]
                        if (eps != null) for (ep in eps) tryStitchPair(ep, sr)
                    }
                }
            }
        }

        private fun nearBorder(la: Double, lo: Double, tLat: Double, bLat: Double, tLon: Double, rLon: Double): Boolean {
            return Math.abs(la - tLat) < 0.0007 || Math.abs(la - bLat) < 0.0007 ||
                Math.abs(lo - tLon) < 0.0008 || Math.abs(lo - rLon) < 0.0008
        }

        private fun bucketKey(la: Double, lo: Double): Long {
            return (Math.floor(la * 1000.0).toLong() shl 32) or (Math.floor(lo * 1000.0).toLong() and 0xFFFFFFFFL)
        }

        private fun stitchEp(ep: BEp) {
            val bLa = Math.floor(latArr[ep.node] * 1000.0).toLong()
            val bLo = Math.floor(lonArr[ep.node] * 1000.0).toLong()
            for (dla in -1L..1L) {
                for (dlo in -1L..1L) {
                    val srs = segBuckets[((bLa + dla) shl 32) or ((bLo + dlo) and 0xFFFFFFFFL)]
                    if (srs != null) for (sr in srs) tryStitchPair(ep, sr)
                }
            }
        }

        private fun tryStitchPair(ep: BEp, sr: BSeg) {
            if (sr.blkId == ep.blkId) return
            if (Math.abs(sr.rank - ep.rank) > 1 && !(sr.rank >= 6 && ep.rank >= 6)) return
            val ela = latArr[ep.node]
            val elo = lonArr[ep.node]
            val pt = ptSeg(ela, elo, latArr[sr.u], lonArr[sr.u], latArr[sr.v], lonArr[sr.v])
            if (pt[0] >= 3.5) return
            val dU = distM(ela, elo, latArr[sr.u], lonArr[sr.u])
            val dV = distM(ela, elo, latArr[sr.v], lonArr[sr.v])
            val tgt = if (dU < dV) sr.u else sr.v
            if (tgt == ep.node) return
            val spd = if (sr.maxSpeedKmh > 0) Math.min(speedMps(sr.rank), sr.maxSpeedKmh / 3.6) else speedMps(sr.rank)
            if (ep.dir.toInt() == 0 && !sr.oneway) {
                val d = Math.min(dU, dV)
                addEdge(ep.node, tgt, d.toFloat(), (d / spd).toFloat(), sr.name, sr.rank, sr.roundabout, sr.flags, sr.maxSpeedKmh)
                addEdge(tgt, ep.node, d.toFloat(), (d / spd).toFloat(), sr.name, sr.rank, sr.roundabout, sr.flags, sr.maxSpeedKmh)
            } else {
                if (ep.dir.toInt() == 2 || ep.dir.toInt() == 0) addEdge(ep.node, sr.v, dV.toFloat(), (dV / spd).toFloat(), sr.name, sr.rank, sr.roundabout, sr.flags, sr.maxSpeedKmh)
                if (ep.dir.toInt() == 1 || ep.dir.toInt() == 0) addEdge(sr.u, ep.node, dU.toFloat(), (dU / spd).toFloat(), sr.name, sr.rank, sr.roundabout, sr.flags, sr.maxSpeedKmh)
            }
        }
    }

    /** Calcula una ruta en auto sin conexión dentro del archivo .map (A* sobre las vías del subarchivo de detalle). */
    fun routeOffline(la1: Double, lo1: Double, la2: Double, lo2: Double): RawRoute? {
        return routeOffline(la1, lo1, la2, lo2, false, false)
    }

    fun routeOffline(la1: Double, lo1: Double, la2: Double, lo2: Double, avoidTolls: Boolean, avoidHighways: Boolean): RawRoute? {
        val subArr = subs
        if (subArr == null || subArr.isEmpty() || !contains(la1, lo1) || !contains(la2, lo2)) return null
        if (distM(la1, lo1, la2, lo2) > 65000) return null
        val detail = subArr.getOrNull(zMax) ?: return null
        try {
            val pad = Math.max(0.035, distM(la1, lo1, la2, lo2) / 111320.0 * 0.35)
            val c0 = (tileX(Math.min(lo1, lo2) - pad, detail.base) - detail.left).toInt()
            val c1 = (tileX(Math.max(lo1, lo2) + pad, detail.base) - detail.left).toInt()
            val r0 = (tileY(Math.max(la1, la2) + pad, detail.base) - detail.top).toInt()
            val r1 = (tileY(Math.min(la1, la2) - pad, detail.base) - detail.top).toInt()
            val g = CorridorGraph(detail, r0, r1, c0, c1)
            g.ensureAround(la1, lo1, 1)
            g.ensureAround(la2, lo2, 1)

            val starts = topCandidates(g, la1, lo1, 6)
            val goals = topCandidates(g, la2, lo2, 6)
            if (starts.isEmpty() || goals.isEmpty()) return null

            var gCost = FloatArray(Math.max(8192, g.nNodes * 2))
            Arrays.fill(gCost, Float.MAX_VALUE)
            var prevN = IntArray(gCost.size)
            var prevE = arrayOfNulls<REdge>(gCost.size)
            Arrays.fill(prevN, -1)

            val pq = PriorityQueue<DoubleArray>(128, Comparator<DoubleArray> { a, b -> java.lang.Double.compare(a[0], b[0]) })
            for (se in starts.entries) {
                val sid = se.key
                val ic = (se.value / 8.0).toFloat()
                gCost[sid] = ic
                pq.add(doubleArrayOf(ic + distM(g.latArr[sid], g.lonArr[sid], la2, lo2) / 27.0, ic.toDouble(), sid.toDouble()))
            }

            val deadline = System.currentTimeMillis() + 3500L
            var reached = -1
            var exp = 0
            while (!pq.isEmpty() && exp < 75000 && System.currentTimeMillis() < deadline) {
                val cur = pq.poll()
                val u = cur[2].toInt()
                val ug = cur[1].toFloat()
                if (ug > gCost[u] + 1e-4f) continue
                exp++
                if (goals.containsKey(u)) {
                    reached = u
                    break
                }
                g.ensureAround(g.latArr[u], g.lonArr[u], 1)
                if (g.nNodes >= gCost.size) {
                    val nl = gCost.size * 2
                    val ol = gCost.size
                    gCost = Arrays.copyOf(gCost, nl)
                    Arrays.fill(gCost, ol, nl, Float.MAX_VALUE)
                    prevN = Arrays.copyOf(prevN, nl)
                    Arrays.fill(prevN, ol, nl, -1)
                    prevE = Arrays.copyOf(prevE, nl)
                }
                val es = g.adj[u] ?: continue
                for (i in 0 until es.size) {
                    val ed = es[i]
                    var mult = 1f
                    if (avoidTolls && (ed.flags.toInt() and FLAG_TOLL) != 0) mult *= 30f
                    if (avoidHighways && ((ed.flags.toInt() and FLAG_MOTORWAY) != 0 || ed.rank.toInt() >= 9)) mult *= 25f
                    val ng = ug + ed.cost * mult
                    if (ng < gCost[ed.to]) {
                        gCost[ed.to] = ng
                        prevN[ed.to] = u
                        prevE[ed.to] = ed
                        val h = distM(g.latArr[ed.to], g.lonArr[ed.to], la2, lo2) / 27.0
                        pq.add(doubleArrayOf(ng + h * 1.15, ng.toDouble(), ed.to.toDouble()))
                    }
                }
            }
            if (reached < 0) return null

            val rev = ArrayList<REdge>()
            var cur = reached
            while (prevN[cur] != -1) {
                rev.add(prevE[cur] ?: break)
                cur = prevN[cur]
            }
            val rr = RawRoute()
            rr.startLat = g.latArr[cur]
            rr.startLon = g.lonArr[cur]
            for (i in rev.indices.reversed()) {
                val ed = rev[i]
                val hop = RawHop()
                hop.lat = g.latArr[ed.to]
                hop.lon = g.lonArr[ed.to]
                hop.distM = ed.d.toDouble()
                hop.durS = ed.cost.toDouble()
                hop.name = ed.name
                hop.rank = ed.rank.toInt()
                hop.roundabout = ed.roundabout
                hop.maxSpeedKmh = ed.maxSpeedKmh
                hop.flags = ed.flags
                hop.deg = if (g.adj[ed.to] != null) g.adj[ed.to]!!.size else 1
                rr.hops.add(hop)
                rr.totalDistM += ed.d
                rr.totalDurS += ed.cost
            }
            return if (rr.hops.isEmpty()) null else rr
        } catch (e: Throwable) {
            return null
        }
    }

    /** Escanea POIs de radares («highway=speed_camera» / «enforcement=maxspeed») dentro de una caja geográfica. */
    fun findSpeedCameras(minLa: Double, minLo: Double, maxLa: Double, maxLo: Double): ArrayList<DoubleArray> {
        val out = ArrayList<DoubleArray>()
        val subArr = subs
        if (subArr == null || zMax < 0 || zMax >= subArr.size) return out
        val detail = subArr[zMax] ?: return out
        val qMinLa = Math.max(minLat, minLa)
        val qMaxLa = Math.min(maxLat, maxLa)
        val qMinLo = Math.max(minLon, minLo)
        val qMaxLo = Math.min(maxLon, maxLo)
        if (qMinLa > qMaxLa || qMinLo > qMaxLo) return out

        val c0 = Math.max(0, (tileX(qMinLo, detail.base) - detail.left).toInt())
        val c1 = Math.min(detail.w.toInt() - 1, (tileX(qMaxLo, detail.base) - detail.left).toInt())
        val r0 = Math.max(0, (tileY(qMaxLa, detail.base) - detail.top).toInt())
        val r1 = Math.min(detail.h.toInt() - 1, (tileY(qMinLa, detail.base) - detail.top).toInt())
        val deadline = System.currentTimeMillis() + 900L
        val seen = HashSet<Long>()
        var blocks = 0
        val tagIds = IntArray(16)
        for (row in r0..r1) {
            for (col in c0..c1) {
                if (System.currentTimeMillis() > deadline || blocks++ > 160) return out
                val bn = row.toLong() * detail.w + col
                val data: ByteArray
                try {
                    data = blockRaw(detail, bn) ?: continue
                } catch (e: Throwable) {
                    continue
                }
                val tLat = tileLat(detail.top + row, detail.base)
                val tLon = (detail.left + col).toDouble() / (1L shl detail.base) * 360 - 180
                val b = Buf(data)
                try {
                    if (debug) b.str(32)
                    val rows = detail.zMax - detail.zMin + 1
                    var totalPois = 0
                    for (z in 0 until rows) {
                        totalPois += b.uvar()
                        b.uvar()
                    }
                    val firstWay = b.uvar() + b.p
                    if (firstWay > b.d.size) continue
                    for (i in 0 until totalPois) {
                        if (debug) b.str(32)
                        val la = tLat + b.svar() / 1e6
                        val lo = tLon + b.svar() / 1e6
                        val sp = b.byte8()
                        var nt = sp and 0x0f
                        for (t in 0 until nt) {
                            val id = b.uvar()
                            if (id < 0 || id >= poiK.size) {
                                nt = -1
                                break
                            }
                            tagIds[t] = id
                        }
                        if (nt < 0) break
                        var isCam = false
                        var camSp: Short = 0
                        for (t in 0 until nt) {
                            val id = tagIds[t]
                            val k = poiK[id]
                            val v = poiV[id]
                            val value = readTagVar(b, v, k, k == "maxspeed")
                            if ((k == "highway" && v == "speed_camera") || (k == "enforcement" && v == "maxspeed")) {
                                isCam = true
                            } else if (k == "maxspeed") {
                                camSp = parseMaxSpeedKmh(value)
                            }
                        }
                        val fb = b.byte8()
                        if ((fb and 0x80) != 0) b.str()
                        if ((fb and 0x40) != 0) b.str()
                        if ((fb and 0x20) != 0) b.svar()
                        if (isCam && la >= qMinLa && la <= qMaxLa && lo >= qMinLo && lo <= qMaxLo) {
                            val key = (Math.round(la * 1e5) shl 32) or (Math.round(lo * 1e5) and 0xFFFFFFFFL)
                            if (seen.add(key)) out.add(doubleArrayOf(la, lo, camSp.toDouble()))
                        }
                    }
                } catch (ignored: RuntimeException) {
                }
            }
        }
        return out
    }

    private fun topCandidates(g: CorridorGraph, la: Double, lo: Double, k: Int): HashMap<Int, Double> {
        val cands = ArrayList<DoubleArray>()
        for (i in 0 until g.nNodes) {
            val a = g.adj[i]
            if (a == null || a.isEmpty()) continue
            val d = distM(la, lo, g.latArr[i], g.lonArr[i])
            if (d > 450) continue
            val pen = if (g.nodeRank[i] < 3) 60.0 else 0.0
            cands.add(doubleArrayOf(d + pen, i.toDouble(), d))
        }
        Collections.sort(cands, Comparator<DoubleArray> { a, b -> java.lang.Double.compare(a[0], b[0]) })
        val out = HashMap<Int, Double>()
        for (i in 0 until Math.min(k, cands.size)) out[cands[i][1].toInt()] = cands[i][2]
        return out
    }

    companion object {
        @JvmStatic
        fun open(f: File): OfflineMap {
            if (!f.isFile) throw IOException("no se encuentra el archivo")
            if (!f.canRead()) throw IOException("sin permiso para leer el archivo")
            return OfflineMap(f)
        }

        /** Versión Play (Android 11+): el .map elegido con el selector de Android (content://…, con permiso guardado). */
        @JvmStatic
        fun open(u: android.net.Uri): OfflineMap {
            val ins: java.io.FileInputStream
            try {
                ins = Store.open(u)
            } catch (e: SecurityException) {
                throw IOException("sin permiso para leer el archivo")
            } catch (e: java.io.FileNotFoundException) {
                throw IOException("no se encuentra el archivo")
            }
            return OfflineMap(null, u.toString(), Store.name(u), ins)
        }

        private fun getInt(b: ByteArray, o: Int): Int {
            return (b[o].toInt() shl 24) or ((b[o + 1].toInt() and 0xff) shl 16) or ((b[o + 2].toInt() and 0xff) shl 8) or (b[o + 3].toInt() and 0xff)
        }

        @JvmStatic
        fun lonX(lon: Double, z: Int): Double = (lon + 180) / 360 * (1 shl z)

        @JvmStatic
        fun latY(lat: Double, z: Int): Double {
            val sn = Math.sin(Math.toRadians(lat))
            val y = 0.5 - Math.log((1 + sn) / (1 - sn)) / (4 * Math.PI)
            return Math.min(Math.max(0.0, y), 1.0) * (1 shl z)
        }

        @JvmStatic
        fun tileLat(y: Long, z: Int): Double {
            val v = 0.5 - y.toDouble() / (1L shl z)
            return 90 - 360 * Math.atan(Math.exp(-v * 2 * Math.PI)) / Math.PI
        }

        @JvmStatic
        fun tileX(lon: Double, z: Int): Long {
            return Math.min(Math.max(0.0, Math.floor(lonX(lon, z))), ((1L shl z) - 1).toDouble()).toLong()
        }

        @JvmStatic
        fun tileY(lat: Double, z: Int): Long {
            return Math.min(Math.max(0.0, Math.floor(latY(lat, z))), ((1L shl z) - 1).toDouble()).toLong()
        }

        private fun bitmask(tx: Long, ty: Long, diff: Int): Int {
            if (diff == 1) {
                if (tx % 2 == 0L && ty % 2 == 0L) return 0xcc00
                if (tx % 2 == 1L && ty % 2 == 0L) return 0x3300
                if (tx % 2 == 0L) return 0xcc
                return 0x33
            }
            val sx = tx ushr (diff - 2)
            val sy = ty ushr (diff - 2)
            val px = sx ushr 1
            val py = sy ushr 1
            val q: IntArray
            if (px % 2 == 0L && py % 2 == 0L) q = intArrayOf(0x8000, 0x4000, 0x800, 0x400)
            else if (px % 2 == 1L && py % 2 == 0L) q = intArrayOf(0x2000, 0x1000, 0x200, 0x100)
            else if (px % 2 == 0L) q = intArrayOf(0x80, 0x40, 0x8, 0x4)
            else q = intArrayOf(0x20, 0x10, 0x2, 0x1)
            return q[(sx % 2).toInt() + 2 * (sy % 2).toInt()]
        }

        // tipos de elemento, en orden de dibujo
        const val SEA = 1
        const val LAND = 2
        const val URBAN = 3
        const val GREEN = 4
        const val FOREST = 5
        const val WATER = 6
        const val RIVER = 7
        const val STREAM = 8
        const val BUILDING = 9
        const val RAIL = 10
        const val ROAD = 20   // ROAD + clase de vía (0 = la menor)

        // clases de vía, de menor a mayor
        @JvmField val ROADS = arrayOf("track", "service", "living_street", "residential", "unclassified", "road",
            "tertiary", "secondary", "primary", "trunk", "motorway")

        const val FLAG_TOLL = 1
        const val FLAG_MOTORWAY = 2

        /** Mapas v5: algunas etiquetas guardan su valor dentro del elemento («%b», «%i»…); hay que saltarlo o leerlo. */
        private fun readTagVar(b: Buf, v: String, k: String, wantValue: Boolean): String {
            if (v.length != 2 || v[0] != '%') return v
            when (v[1]) {
                'b' -> {
                    val raw = b.byte8() and 0xff
                    return if (wantValue) raw.toString() else v
                }
                'h' -> {
                    val raw = b.short16()
                    return if (wantValue) raw.toString() else v
                }
                'i' -> {
                    val raw = b.int32()
                    return if (wantValue) raw.toString() else v
                }
                'f' -> {
                    val raw = java.lang.Float.intBitsToFloat(b.int32())
                    return if (wantValue) Math.round(raw).toString() else v
                }
                's' -> {
                    val raw = b.str()
                    return if (wantValue) raw else v
                }
                else -> return v
            }
        }

        private fun skipVarValue(b: Buf, v: String, k: String) {
            readTagVar(b, v, k, false)
        }

        @JvmStatic
        fun parseMaxSpeedKmh(raw: String?): Short {
            if (raw == null) return 0
            val s = raw.trim().lowercase(Locale.US)
            if (s.isEmpty()) return 0
            val mph = s.indexOf("mph") >= 0
            var i = 0
            while (i < s.length && !Character.isDigit(s[i])) {
                // solo aceptar números al inicio o después de prefijo de país como «ES:urban»
                if (i > 4) return 0
                i++
            }
            var value = 0
            var digits = 0
            while (i < s.length && Character.isDigit(s[i])) {
                value = value * 10 + (s[i] - '0')
                digits++
                i++
                if (digits > 3) return 0
            }
            if (digits == 0) return 0
            if (mph) value = Math.round(value * 1.60934).toInt()
            return if (value in 5..220) value.toShort() else 0
        }

        private fun roadRank(hw0: String?): Int {
            if (hw0 == null) return -1
            var hw = hw0
            if (hw.endsWith("_link")) hw = hw.substring(0, hw.length - 5)
            if (hw == "service") return 1
            if (hw == "living_street") return 2
            if (hw == "residential") return 3
            if (hw == "unclassified" || hw == "road") return 4
            if (hw == "tertiary") return 5
            if (hw == "secondary") return 6
            if (hw == "primary") return 7
            if (hw == "trunk") return 8
            if (hw == "motorway") return 9
            return -1
        }

        private fun speedMps(rank: Int): Double {
            when (rank) {
                9 -> return 27.0
                8 -> return 22.0
                7 -> return 18.0
                6 -> return 15.0
                5 -> return 12.0
                4 -> return 10.0
                3 -> return 8.0
                2 -> return 5.5
                else -> return 4.5
            }
        }

        private fun ptSeg(pla: Double, plo: Double, ala: Double, alo: Double, bla: Double, blo: Double): DoubleArray {
            val ky = 111320.0
            val kx = ky * Math.cos(Math.toRadians(pla))
            val ax = (alo - plo) * kx
            val ay = (ala - pla) * ky
            val bx = (blo - plo) * kx
            val by = (bla - pla) * ky
            val dx = bx - ax
            val dy = by - ay
            val len2 = dx * dx + dy * dy
            val t = if (len2 > 1e-6) Math.max(0.0, Math.min(1.0, -(ax * dx + ay * dy) / len2)) else 0.0
            val px = ax + dx * t
            val py = ay + dy * t
            return doubleArrayOf(Math.sqrt(px * px + py * py), t)
        }

        private fun fold(s: String?): String {
            if (s == null) return ""
            val norm = Normalizer.normalize(s, Normalizer.Form.NFD)
            val sb = StringBuilder(norm.length)
            for (i in 0 until norm.length) {
                val ch = norm[i]
                if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) sb.append(Character.toLowerCase(ch))
            }
            return sb.toString().trim()
        }

        private fun isRoundaboutName(name: String?): Boolean {
            if (name == null || name.isEmpty()) return false
            val lf = fold(name)
            return lf.contains("rotonda") || lf.contains("roundabout") || lf.contains("glorieta") || lf.contains("retonda") || lf.contains("rotary")
        }

        @JvmStatic
        fun distM(la1: Double, lo1: Double, la2: Double, lo2: Double): Double {
            val ky = 111320.0
            val kx = ky * Math.cos(Math.toRadians((la1 + la2) * 0.5))
            val dy = (la2 - la1) * ky
            val dx = (lo2 - lo1) * kx
            return Math.sqrt(dx * dx + dy * dy)
        }

        private fun palette(light: Boolean, bright: Int): Palette {
            val p = Palette()
            if (light) {
                p.land = 0xFFF2EFE9.toInt()
                p.sea = 0xFFAAD3DF.toInt()
                p.urban = 0xFFE9E5DF.toInt()
                p.green = 0xFFCDEBC0.toInt()
                p.forest = 0xFFB5D9A4.toInt()
                p.building = 0xFFDCD3CC.toInt()
                p.rail = 0xFF9A9A9A.toInt()
                p.text = 0xFF2B2E34.toInt()
                p.halo = 0xF0FFFFFF.toInt()
                p.casing = 0xFFC4BCB2.toInt()
                val r = intArrayOf(0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(),
                    0xFFFFFFFF.toInt(), 0xFFF7FABF.toInt(), 0xFFFCD6A4.toInt(), 0xFFF9B29C.toInt(), 0xFFE892A2.toInt())
                p.road = r
            } else {
                p.land = 0xFF1C1F25.toInt()
                p.sea = 0xFF15293B.toInt()
                p.urban = 0xFF20232A.toInt()
                p.green = 0xFF1C2B23.toInt()
                p.forest = 0xFF1A2A21.toInt()
                p.building = 0xFF2A2E36.toInt()
                p.rail = 0xFF4E545F.toInt()
                p.text = 0xFFD5D9E0.toInt()
                p.halo = 0xE0101216.toInt()
                p.casing = 0xFF111317.toInt()
                val r = intArrayOf(0xFF353A44.toInt(), 0xFF3A3F49.toInt(), 0xFF3F4550.toInt(), 0xFF444A56.toInt(), 0xFF444A56.toInt(), 0xFF444A56.toInt(),
                    0xFF59606D.toInt(), 0xFF6A7180.toInt(), 0xFF8A6D45.toInt(), 0xFFA2703F.toInt(), 0xFFB8773E.toInt())
                p.road = r
                val lift = if (bright <= 0) 0f else if (bright == 1) 0.06f else 0.13f
                if (lift > 0) {
                    p.land = mix(p.land, lift)
                    p.urban = mix(p.urban, lift)
                    p.green = mix(p.green, lift)
                    p.forest = mix(p.forest, lift)
                    p.building = mix(p.building, lift)
                    p.sea = mix(p.sea, lift)
                    for (i in r.indices) r[i] = mix(r[i], lift * 1.6f)
                }
            }
            p.minor = p.road[0]
            return p
        }

        private fun mix(c: Int, t: Float): Int {
            var r = (c shr 16) and 0xff
            var g = (c shr 8) and 0xff
            var b = c and 0xff
            r += ((255 - r) * t).toInt()
            g += ((255 - g) * t).toInt()
            b += ((255 - b) * t).toInt()
            return (c and 0xff000000.toInt()) or (r shl 16) or (g shl 8) or b
        }

        // ancho de cada clase de vía a zoom 16 (px en tesela de 256)
        private val ROAD_W = floatArrayOf(1.4f, 2.6f, 3.6f, 4.4f, 4.4f, 4.4f, 5.4f, 6.2f, 7.2f, 8.2f, 9.0f)
    }
}
