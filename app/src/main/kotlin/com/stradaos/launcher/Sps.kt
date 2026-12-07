package com.stradaos.launcher

import java.io.ByteArrayOutputStream
import java.util.ArrayList

/**
 * 2.44 (Bloque 30, ronda 2): ajuste del SPS de H.264 para que el decodificador de la pantalla muestre cada cuadro apenas
 * lo termina, sin guardarlo.
 *
 * Si el SPS no dice cuántos cuadros puede reordenar el video (VUI → bitstream_restriction), muchos decodificadores de
 * radios (MediaTek/Autochips, como el del Picanto) llenan su memoria de cuadros antes de mostrar el primero: con un
 * video de 464×1024 eso son hasta 9 cuadros, y con la pantalla quieta el celular manda uno cada 100 ms, así que la
 * imagen llega casi un segundo tarde. Los celulares (Qualcomm, Exynos) casi nunca escriben ese dato. Aquí se agrega
 * (o se corrige) con max_num_reorder_frames = 0 y max_dec_frame_buffering = cuadros de referencia: el video de
 * StradaOS Link es Baseline, sin cuadros B, así que es exactamente lo que ya pasa (en otros perfiles solo se toca si el
 * SPS ya dice que no hay cuadros reordenados). Es lo mismo que hace Moonlight.
 *
 * Java puro (sin Android): se prueba en la computadora. Si algo del SPS no se entiende, devuelve null y se usa el
 * original sin tocar.
 */
object Sps {

    /**
     * nal = un SPS con su código de inicio (00 00 01 o 00 00 00 01) o sin él. Devuelve el SPS nuevo con el mismo código
     * de inicio, o null si no se pudo leer (o no es un SPS).
     */
    @JvmStatic
    fun lowLatency(nal: ByteArray?): ByteArray? {
        try {
            if (nal == null) return null
            var sc = 0
            if (nal.size > 4 && nal[0].toInt() == 0 && nal[1].toInt() == 0 && nal[2].toInt() == 1) sc = 3
            else if (nal.size > 5 && nal[0].toInt() == 0 && nal[1].toInt() == 0 && nal[2].toInt() == 0 && nal[3].toInt() == 1) sc = 4
            if (nal.size <= sc + 4 || (nal[sc].toInt() and 0x1F) != 7) return null
            val rbsp = unescape(nal, sc + 1, nal.size)
            val fixed = rewrite(rbsp) ?: return null
            val esc = escape(fixed)
            val r = ByteArray(sc + 1 + esc.size)
            System.arraycopy(nal, 0, r, 0, sc + 1)
            System.arraycopy(esc, 0, r, sc + 1, esc.size)
            return r
        } catch (t: Throwable) {
            return null
        }
    }

    /** Busca los SPS dentro de un bloque Annex B (varios NAL) y los cambia; null si no había ninguno o no se pudo. */
    @JvmStatic
    fun fixAnnexB(d: ByteArray, off: Int, len: Int): ByteArray? {
        val end = off + len
        val nals = ArrayList<IntArray>()
        var start = -1
        var i = off
        while (i + 2 < end) {
            if (d[i].toInt() == 0 && d[i + 1].toInt() == 0 && d[i + 2].toInt() == 1) {
                val s = if (i > off && d[i - 1].toInt() == 0) i - 1 else i
                if (start >= 0) nals.add(intArrayOf(start, s))
                start = s
                i += 2
            }
            i++
        }
        if (start < 0) return null
        nals.add(intArrayOf(start, end))
        var any = false
        val o = ByteArrayOutputStream(len + 16)
        if (nals[0][0] > off) o.write(d, off, nals[0][0] - off)
        for (n in nals) {
            val hdr = if (d[n[0] + 2].toInt() == 1) 3 else 4
            if (n[0] + hdr < n[1] && (d[n[0] + hdr].toInt() and 0x1F) == 7) {
                val one = ByteArray(n[1] - n[0])
                System.arraycopy(d, n[0], one, 0, one.size)
                val f = lowLatency(one)
                if (f != null) {
                    o.write(f, 0, f.size)
                    any = true
                    continue
                }
            }
            o.write(d, n[0], n[1] - n[0])
        }
        return if (any) o.toByteArray() else null
    }

    // ───────────────────────── lectura y escritura del SPS ─────────────────────────

    /** rbsp sin el byte de encabezado del NAL. */
    @JvmStatic
    fun rewrite(rbsp: ByteArray): ByteArray? {
        val r = R(rbsp)
        val w = W()
        val profile = r.u(8)
        w.u(profile, 8)
        w.u(r.u(8), 8)                       // banderas de restricción
        w.u(r.u(8), 8)                       // nivel
        w.ue(r.ue())                         // seq_parameter_set_id
        if (profile == 100 || profile == 110 || profile == 122 || profile == 244 || profile == 44 || profile == 83
            || profile == 86 || profile == 118 || profile == 128 || profile == 138 || profile == 139 || profile == 134
            || profile == 135) {
            val chroma = r.ue()
            w.ue(chroma)
            if (chroma == 3) w.u(r.u(1), 1)
            w.ue(r.ue())                     // bit_depth_luma_minus8
            w.ue(r.ue())                     // bit_depth_chroma_minus8
            w.u(r.u(1), 1)                   // qpprime_y_zero_transform_bypass_flag
            val sm = r.u(1)
            w.u(sm, 1)
            if (sm == 1) {
                val lists = if (chroma == 3) 12 else 8
                for (i in 0 until lists) {
                    val present = r.u(1)
                    w.u(present, 1)
                    if (present == 1) {
                        val size = if (i < 6) 16 else 64
                        var last = 8
                        var next = 8
                        for (j in 0 until size) {
                            if (next != 0) {
                                val delta = r.se()
                                w.se(delta)
                                next = (last + delta + 256) % 256
                            }
                            last = if (next == 0) last else next
                        }
                    }
                }
            }
        }
        w.ue(r.ue())                         // log2_max_frame_num_minus4
        val poc = r.ue()
        w.ue(poc)
        if (poc == 0) w.ue(r.ue())
        else if (poc == 1) {
            w.u(r.u(1), 1)
            w.se(r.se())
            w.se(r.se())
            val n = r.ue()
            w.ue(n)
            if (n > 255) return null
            for (i in 0 until n) w.se(r.se())
        }
        val refs = r.ue()
        w.ue(refs)
        w.u(r.u(1), 1)                       // gaps_in_frame_num_value_allowed_flag
        w.ue(r.ue())                         // pic_width_in_mbs_minus1
        w.ue(r.ue())                         // pic_height_in_map_units_minus1
        val fmo = r.u(1)
        w.u(fmo, 1)
        if (fmo == 0) w.u(r.u(1), 1)
        w.u(r.u(1), 1)                       // direct_8x8_inference_flag
        val crop = r.u(1)
        w.u(crop, 1)
        if (crop == 1) for (i in 0 until 4) w.ue(r.ue())
        val dpb = Math.max(1, refs)
        // Baseline (66) no tiene cuadros B: siempre se puede. En otros perfiles solo si el SPS ya dice «0 reordenados»
        // (si no, cambiar el dato desordenaría el video).
        val base = profile == 66
        val vui = r.u(1)
        w.u(1, 1)
        if (vui == 0) {
            if (!base) return null
            // VUI nueva: todo apagado menos bitstream_restriction
            for (i in 0 until 8) w.u(0, 1)   // aspect, overscan, video_signal, chroma_loc, timing, nal_hrd, vcl_hrd, pic_struct
            w.u(1, 1)
            restriction(w, 1, 2, 1, 15, 15, dpb)
        } else {
            val ar = r.u(1)
            w.u(ar, 1)
            if (ar == 1) {
                val idc = r.u(8)
                w.u(idc, 8)
                if (idc == 255) {
                    w.u(r.u(16), 16)
                    w.u(r.u(16), 16)
                }
            }
            val ov = r.u(1)
            w.u(ov, 1)
            if (ov == 1) w.u(r.u(1), 1)
            val vs = r.u(1)
            w.u(vs, 1)
            if (vs == 1) {
                w.u(r.u(3), 3)
                w.u(r.u(1), 1)
                val cd = r.u(1)
                w.u(cd, 1)
                if (cd == 1) w.u(r.u(24), 24)
            }
            val cl = r.u(1)
            w.u(cl, 1)
            if (cl == 1) {
                w.ue(r.ue())
                w.ue(r.ue())
            }
            val ti = r.u(1)
            w.u(ti, 1)
            if (ti == 1) {
                w.u(r.u(32), 32)
                w.u(r.u(32), 32)
                w.u(r.u(1), 1)
            }
            val nal = r.u(1)
            w.u(nal, 1)
            if (nal == 1 && !hrd(r, w)) return null
            val vcl = r.u(1)
            w.u(vcl, 1)
            if (vcl == 1 && !hrd(r, w)) return null
            if (nal == 1 || vcl == 1) w.u(r.u(1), 1)   // low_delay_hrd_flag
            w.u(r.u(1), 1)                   // pic_struct_present_flag
            val br = r.u(1)
            w.u(1, 1)
            if (br == 1) {
                val mv = r.u(1)
                val bytes = r.ue()
                val bits = r.ue()
                val lh = r.ue()
                val lv = r.ue()
                val reorder = r.ue()         // max_num_reorder_frames y max_dec_frame_buffering: se cambian
                r.ue()
                if (!base && reorder != 0) return null
                restriction(w, mv, bytes, bits, lh, lv, dpb)
            } else {
                if (!base) return null
                restriction(w, 1, 2, 1, 15, 15, dpb)
            }
        }
        if (r.overrun()) return null
        // rbsp_trailing_bits
        w.u(1, 1)
        w.align()
        return w.bytes()
    }

    private fun restriction(w: W, mv: Int, bytes: Int, bits: Int, lh: Int, lv: Int, dpb: Int) {
        w.u(mv, 1)
        w.ue(bytes)
        w.ue(bits)
        w.ue(lh)
        w.ue(lv)
        w.ue(0)                              // max_num_reorder_frames
        w.ue(dpb)                            // max_dec_frame_buffering
    }

    private fun hrd(r: R, w: W): Boolean {
        val cnt = r.ue()
        w.ue(cnt)
        if (cnt > 31) return false
        w.u(r.u(4), 4)
        w.u(r.u(4), 4)
        for (i in 0..cnt) {
            w.ue(r.ue())
            w.ue(r.ue())
            w.u(r.u(1), 1)
        }
        w.u(r.u(5), 5)
        w.u(r.u(5), 5)
        w.u(r.u(5), 5)
        w.u(r.u(5), 5)
        return true
    }

    // ───────────────────────── bytes de prevención (00 00 03) ─────────────────────────

    @JvmStatic
    fun unescape(d: ByteArray, from: Int, to: Int): ByteArray {
        val o = ByteArrayOutputStream(to - from)
        var zeros = 0
        for (i in from until to) {
            val b = d[i].toInt() and 255
            if (zeros >= 2 && b == 3) {
                zeros = 0
                continue
            }
            o.write(b)
            zeros = if (b == 0) zeros + 1 else 0
        }
        return o.toByteArray()
    }

    @JvmStatic
    fun escape(d: ByteArray): ByteArray {
        val o = ByteArrayOutputStream(d.size + 8)
        var zeros = 0
        for (x in d) {
            val b = x.toInt() and 255
            if (zeros >= 2 && b <= 3) {
                o.write(3)
                zeros = 0
            }
            o.write(b)
            zeros = if (b == 0) zeros + 1 else 0
        }
        return o.toByteArray()
    }

    // ───────────────────────── bits ─────────────────────────

    private class R(private val d: ByteArray) {
        private var pos = 0

        fun bit(): Int {
            val i = pos shr 3
            val b = if (i < d.size) (d[i].toInt() shr (7 - (pos and 7))) and 1 else 0
            pos++
            return b
        }

        fun u(n: Int): Int {
            var v = 0
            for (i in 0 until n) v = (v shl 1) or bit()
            return v
        }

        fun ue(): Int {
            var z = 0
            while (bit() == 0) {
                if (++z > 31) throw IllegalStateException("ue")
            }
            return if (z == 0) 0 else ((1L shl z) - 1 + u(z)).toInt()
        }

        fun se(): Int {
            val k = ue()
            return if ((k and 1) == 1) (k + 1) / 2 else -(k / 2)
        }

        fun overrun(): Boolean = pos > d.size * 8
    }

    private class W {
        private val o = ByteArrayOutputStream()
        private var cur = 0
        private var n = 0

        fun bit(b: Int) {
            cur = (cur shl 1) or (b and 1)
            if (++n == 8) {
                o.write(cur)
                cur = 0
                n = 0
            }
        }

        fun u(v: Int, bits: Int) {
            for (i in bits - 1 downTo 0) bit((v ushr i) and 1)
        }

        fun ue(v: Int) {
            val x = v.toLong() + 1
            val len = 64 - java.lang.Long.numberOfLeadingZeros(x)
            for (i in 0 until len - 1) bit(0)
            for (i in len - 1 downTo 0) bit(((x ushr i) and 1L).toInt())
        }

        fun se(v: Int) {
            ue(if (v <= 0) -2 * v else 2 * v - 1)
        }

        fun align() {
            while (n != 0) bit(0)
        }

        fun bytes(): ByteArray = o.toByteArray()
    }
}
