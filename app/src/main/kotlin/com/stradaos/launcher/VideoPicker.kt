package com.stradaos.launcher

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaMetadataRetriever
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.TextUtils
import android.util.LruCache
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.LinkedHashMap
import java.util.LinkedList
import java.util.Locale
import java.util.TreeMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * 2.35 (ronda 3): «Elegir video» como un gestor de archivos. Arriba, los almacenamientos (memoria de la pantalla y cada
 * USB o tarjeta conectada); adentro, las carpetas que tienen videos (con cuántos) y los videos con su miniatura y su
 * duración. «‹» (o Atrás) sube una carpeta. Abre en la carpeta del video que suena. Al elegir un video, la lista de
 * reproducción pasa a ser esa carpeta ({@link Cb#chosen}).
 *
 * Solo muestra carpetas que llevan a algún video: así no hay que atravesar Android, DCIM vacías, etc. La búsqueda es la
 * misma de la tarjeta (en otro hilo, con límite de carpetas). Las miniaturas se sacan de a una en otro hilo y se guardan
 * en la caché de la app (no se vuelven a calcular al abrir de nuevo).
 */
class VideoPicker(c: Context, playing: String?, start: String?, private val cb: Cb?) : LinearLayout(c) {

    interface Cb {
        fun chosen(folder: File?, videos: MutableList<File>, index: Int)

        /** Versión Play en Android 11+: «Agregar carpeta…» (el selector de carpetas de Android). */
        fun addFolder()
    }

    /** Una carpeta (o un almacenamiento) con sus videos directos y las subcarpetas que llevan a videos. */
    class Node(
        @JvmField val dir: File?,
        @JvmField val label: String,
        /** 0 carpeta, 1 memoria de la pantalla, 2 USB o tarjeta. */
        @JvmField val kind: Int,
        @JvmField val parent: Node?
    ) {
        @JvmField
        val kids = TreeMap<String, Node>()

        @JvmField
        val videos = ArrayList<File>()

        @JvmField
        var total = 0
    }

    private val playing: String = playing ?: ""
    private val startAt: String? = start
    private val S: Float
    private val back: TextView
    private val crumb: TextView
    private val msg: TextView
    private val lv: ListView
    private val h = Handler(Looper.getMainLooper())
    private val thumbs: Thumbs

    /** Raíz virtual: sus hijos son los almacenamientos. */
    private var top: Node? = null
    private var cur: Node? = null
    private val rows = ArrayList<Any>()
    private val adapter: BaseAdapter
    @Volatile
    private var stopped = false

    /** Ya entró o salió de alguna carpeta (al ponerse al día la lista, no se le cambia de lugar). */
    private var moved = false

    init {
        val dm = c.resources.displayMetrics
        val sw = dm.widthPixels
        val sh = dm.heightPixels
        val k = if (sw >= sh) Math.min(sw / 1024f, sh / 600f) else Math.min(sw / 600f, sh / 1024f)
        S = if (k > 0) k else 1f
        thumbs = Thumbs(c, h)
        orientation = LinearLayout.VERTICAL

        // barra de ruta: «‹» para subir y dónde está (se corta por el principio para que se vea la carpeta de ahora)
        val path = LinearLayout(c)
        path.gravity = Gravity.CENTER_VERTICAL
        path.setPadding(px(18f), 0, px(22f), px(6f))
        back = text("‹", 28f, Theme.TEXT, true)
        back.gravity = Gravity.CENTER
        val bb = android.graphics.drawable.GradientDrawable()
        bb.setColor(Theme.BTN)
        bb.cornerRadius = px(14f).toFloat()
        back.background = bb
        back.setPadding(0, 0, 0, px(3f))
        back.setOnClickListener { up() }
        path.addView(back, LayoutParams(px(46f), px(40f)))
        crumb = text("", 15f, Theme.SOFT, false)
        crumb.setSingleLine(true)
        crumb.ellipsize = TextUtils.TruncateAt.START
        val cl = LayoutParams(0, -2, 1f)
        cl.leftMargin = px(12f)
        path.addView(crumb, cl)
        // versión Play en Android 11+: solo se ven las carpetas elegidas con el selector de Android; aquí se agrega otra
        if (Canal.PLAY && Store.saf()) {
            val add = text(I18n.t("Agregar carpeta…"), 15f, Theme.TEXT, true)
            add.gravity = Gravity.CENTER
            val ab = android.graphics.drawable.GradientDrawable()
            ab.setColor(Theme.BTN)
            ab.cornerRadius = px(14f).toFloat()
            add.background = ab
            add.setPadding(px(16f), 0, px(16f), 0)
            add.setSingleLine(true)
            add.setOnClickListener { cb?.addFolder() }
            val al = LayoutParams(-2, px(40f))
            al.leftMargin = px(10f)
            path.addView(add, al)
        }
        addView(path, LayoutParams(-1, -2))

        val box = FrameLayout(c)
        lv = ListView(c)
        lv.cacheColorHint = Color.TRANSPARENT
        lv.selector = android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
        lv.divider = android.graphics.drawable.InsetDrawable(
            android.graphics.drawable.ColorDrawable(if (Theme.LIGHT) 0x14000000 else 0x18FFFFFF.toInt()), px(26f), 0, px(26f), 0
        )
        lv.dividerHeight = Math.max(1, px(1f))
        lv.setVerticalFadingEdgeEnabled(false)
        adapter = object : BaseAdapter() {
            override fun getCount(): Int = rows.size

            override fun getItem(p: Int): Any = rows[p]

            override fun getItemId(p: Int): Long = p.toLong()

            override fun getView(p: Int, cv: View?, parent: ViewGroup?): View = row(p, cv)
        }
        lv.adapter = adapter
        lv.setOnItemClickListener { _, _, p, _ -> tap(p) }
        box.addView(lv, FrameLayout.LayoutParams(-1, -1))
        msg = text(I18n.t("Buscando videos…"), 16f, Theme.MUTED, false)
        msg.gravity = Gravity.CENTER
        msg.setPadding(px(24f), 0, px(24f), 0)
        box.addView(msg, FrameLayout.LayoutParams(-1, -1))
        addView(box, LayoutParams(-1, 0, 1f))
        back.alpha = 0.35f
        load(c)
    }

    private fun px(v: Float): Int = Math.round(v * S)

    private fun text(t: CharSequence, size: Float, color: Int, bold: Boolean): TextView {
        val v = TextView(context)
        v.setText(t)
        v.setTextColor(color)
        v.setTextSize(TypedValue.COMPLEX_UNIT_PX, size * S * Theme.FONT)
        if (bold) v.typeface = Typeface.DEFAULT_BOLD
        return v
    }

    /** Alto fijo (lo que quepa, hasta 420): la ventana no salta de tamaño al cambiar de carpeta. */
    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val want = px(420f)
        val mode = View.MeasureSpec.getMode(hSpec)
        val hh = if (mode == View.MeasureSpec.UNSPECIFIED) want else Math.min(want, View.MeasureSpec.getSize(hSpec))
        super.onMeasure(wSpec, View.MeasureSpec.makeMeasureSpec(hh, View.MeasureSpec.EXACTLY))
    }

    /** Ya no se ve: deja de sacar miniaturas. */
    fun stop() {
        stopped = true
        thumbs.stop()
    }

    /** Sube una carpeta; false si ya está en los almacenamientos (Atrás cierra la ventana). */
    fun up(): Boolean {
        val c = cur ?: return false
        val p = c.parent ?: return false
        moved = true
        show(p, c)
        return true
    }

    // ───────────────────────── búsqueda ─────────────────────────

    /**
     * Muestra al instante la última búsqueda (o, la primera vez, lo que Android ya tiene indexado) y en otro hilo
     * vuelve a buscar en la memoria y las USB; al terminar, pone la lista al día sin moverla de carpeta ni de lugar.
     */
    private fun load(c: Context) {
        var cached: Node? = null
        synchronized(LOCK) { cached = cache }
        val cd = cached
        if (cd != null) apply(cd)
        val app = c.applicationContext
        Thread(Runnable {
            if (cd == null) {
                val quick = index(app, false)
                if (quick.total > 0) h.post(Runnable { apply(quick) })
            }
            val full = index(app, true)
            synchronized(LOCK) {
                cache = full
                cacheAt = SystemClock.uptimeMillis()
            }
            h.post(Runnable { apply(full) })
        }, "StradaVideoPicker").start()
    }

    /** Pone un árbol nuevo: la primera vez abre donde toca; después conserva la carpeta y el lugar de la lista. */
    private fun apply(t: Node?) {
        if (stopped || t == null) return
        // mientras no haya navegado, se vuelve a abrir donde toca (la búsqueda completa puede traer la carpeta del video)
        val first = top == null || !moved
        val was = cur
        top = t
        if (first) {
            var start = t
            val target = if (startAt == null) File(playing).parent else startAt
            if (target != null && target.length > 0) {
                val n = find(t, target)
                if (n != null) start = n
            }
            // con una sola memoria y sin USB, se entra directo a ella
            if (start === t && t.kids.size == 1 && "" != startAt) start = t.kids.values.iterator().next()
            show(start, null)
            return
        }
        var n = t
        val wasDir = was?.dir
        if (was != null && was.parent != null && wasDir != null) {
            val f = find(t, wasDir.absolutePath)
            if (f != null) n = f
        }
        val pos = lv.firstVisiblePosition
        val v0 = lv.getChildAt(0)
        val off = if (v0 != null) v0.top else 0
        show(n, null)
        val nd = n.dir
        if (nd != null && wasDir != null && nd.absolutePath == wasDir.absolutePath) lv.setSelectionFromTop(pos, off)
    }

    // ───────────────────────── lista ─────────────────────────

    private fun show(n: Node, from: Node?) {
        cur = n
        rows.clear()
        rows.addAll(n.kids.values)
        rows.addAll(n.videos)
        adapter.notifyDataSetChanged()
        back.alpha = if (n.parent == null) 0.35f else 1f
        val sb = StringBuilder()
        var k: Node? = n
        while (k != null && k.parent != null) {
            if (sb.length > 0) sb.insert(0, "  ›  ")
            sb.insert(0, k.label)
            k = k.parent
        }
        crumb.setText(if (n.parent == null) I18n.t("Almacenamientos") else sb.toString())
        if (rows.isEmpty()) {
            msg.setText(I18n.t("No hay videos en esta carpeta"))
            msg.visibility = View.VISIBLE
        } else msg.visibility = View.GONE
        // al subir, queda a la vista la carpeta de donde venía; al entrar, el video que suena
        var sel = 0
        if (from != null) sel = Math.max(0, rows.indexOf(from))
        else for (i in rows.indices) {
            val r = rows[i]
            if (r is File && r.absolutePath == playing) sel = i
        }
        lv.setSelection(Math.max(0, sel - 1))
    }

    /** Gancho de prueba: tocar la fila n. */
    fun tapRow(p: Int) {
        tap(p)
    }

    private fun tap(p: Int) {
        if (p < 0 || p >= rows.size) return
        val o = rows[p]
        if (o is Node) {
            moved = true
            show(o, null)
        } else if (o is File) {
            val cbb = cb ?: return
            val c = cur ?: return
            cbb.chosen(c.dir, ArrayList(c.videos), c.videos.indexOf(o))
        }
    }

    private class Holder {
        lateinit var thumb: Thumb
        lateinit var name: TextView
        lateinit var sub: TextView
        lateinit var arrow: TextView
    }

    private fun row(p: Int, cv: View?): View {
        val hd: Holder
        val r: LinearLayout
        if (cv == null) {
            val c = context
            r = LinearLayout(c)
            r.gravity = Gravity.CENTER_VERTICAL
            r.minimumHeight = px(70f)
            r.background = rowBg()
            r.setPadding(px(22f), px(8f), px(20f), px(8f))
            hd = Holder()
            hd.thumb = Thumb(c, S)
            r.addView(hd.thumb, LayoutParams(px(96f), px(54f)))
            val col = LinearLayout(c)
            col.orientation = LinearLayout.VERTICAL
            hd.name = text("", 16f, Theme.TEXT, true)
            hd.name.maxLines = 2
            hd.name.ellipsize = TextUtils.TruncateAt.END
            hd.sub = text("", 13f, Theme.MUTED, false)
            hd.sub.setSingleLine(true)
            col.addView(hd.name)
            col.addView(hd.sub)
            val ll = LayoutParams(0, -2, 1f)
            ll.leftMargin = px(14f)
            r.addView(col, ll)
            hd.arrow = text("›", 24f, Theme.MUTED, false)
            val al = LayoutParams(-2, -2)
            al.leftMargin = px(8f)
            r.addView(hd.arrow, al)
            r.tag = hd
            r.layoutParams = AbsListView.LayoutParams(-1, -2)
        } else {
            r = cv as LinearLayout
            hd = r.tag as Holder
        }
        val o = rows[p]
        if (o is Node) {
            hd.thumb.setIcon(if (o.kind == 0) Thumb.FOLDER else if (o.kind == 1) Thumb.MEMORY else Thumb.USB)
            thumbs.cancel(hd.thumb)
            hd.name.setText(o.label)
            hd.name.setTextColor(Theme.TEXT)
            hd.sub.setText(if (o.total == 0) I18n.t("Sin videos") else o.total.toString() + " " + I18n.t("videos"))
            hd.arrow.visibility = View.VISIBLE
        } else {
            val f = o as File
            val now = f.absolutePath == playing
            hd.thumb.setIcon(Thumb.FILM)
            hd.thumb.setPlaying(now)
            thumbs.request(f, hd.thumb)
            hd.name.setText(f.name)
            hd.name.setTextColor(if (now) Theme.RED else Theme.TEXT)
            hd.sub.setText(if (now) I18n.t("Reproduciendo") else size(f.length()))
            hd.sub.setTextColor(Theme.MUTED)
            hd.arrow.visibility = View.GONE
            verdict(f, hd.thumb, hd.sub, now)
        }
        return r
    }

    /**
     * 2.35 r6: si la pantalla dice que no puede con ese video (p. ej. 1080×1920 H.264 High 4.2 en una radio que llega a
     * 4.1), la fila lo avisa en rojo antes de elegirlo: «No compatible con esta pantalla · 1080×1920 · H.264 High 4.2».
     */
    private fun verdict(f: File, v: Thumb, sub: TextView, now: Boolean) {
        // 2.35 r7: ya se probó y no abrió en esta pantalla (lo marca la tarjeta del video)
        if (!now && VideoCard.badMark(context, f).exists()) {
            val c = VideoLog.cached(f)
            sub.setText(I18n.t("No se puede reproducir aquí") + (if (c != null && c.shortText().length > 0) " · " + c.shortText() else ""))
            sub.setTextColor(Theme.RED)
            if (c != null) return
        }
        val info = VideoLog.cached(f)
        if (info != null) {
            showVerdict(info, sub, now)
            return
        }
        val k = v.key
        try {
            INFO.execute(Runnable {
                if (stopped || k == null || k != v.key) return@Runnable
                val r = VideoLog.probeCached(f)
                h.post(Runnable { if (!stopped && k == v.key) showVerdict(r, sub, now) })
            })
        } catch (ignored: Throwable) {
        }
    }

    private fun showVerdict(inf: VideoLog.Info?, sub: TextView, now: Boolean) {
        if (inf == null || now) return
        // marcado como «no se puede reproducir aquí»: se le suma el formato en cuanto se sabe
        if (sub.currentTextColor == Theme.RED && inf.shortText().length > 0 && (inf.ok == null || inf.ok == true)) {
            sub.setText(I18n.t("No se puede reproducir aquí") + " · " + inf.shortText())
            return
        }
        if (inf.ok == null || inf.ok == true) return
        sub.setText(I18n.t("No compatible con esta pantalla") + " · " + inf.shortText())
        sub.setTextColor(Theme.RED)
    }

    private fun rowBg(): android.graphics.drawable.Drawable {
        val d = android.graphics.drawable.StateListDrawable()
        val g = android.graphics.drawable.GradientDrawable()
        g.setColor(Theme.INNER)
        g.cornerRadius = px(14f).toFloat()
        d.addState(intArrayOf(android.R.attr.state_pressed), android.graphics.drawable.InsetDrawable(g, px(10f), px(1f), px(10f), px(1f)))
        d.addState(intArrayOf(), android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        return d
    }

    // ───────────────────────── miniatura ─────────────────────────

    /** Cuadrito redondeado: la miniatura del video (recortada al centro) con su duración, o un ícono dibujado. */
    class Thumb(c: Context, private val s: Float) : View(c) {
        companion object {
            const val FOLDER = 0
            const val MEMORY = 1
            const val USB = 2
            const val FILM = 3
        }

        @Volatile
        @JvmField
        var key: String? = null
        private var bmp: Bitmap? = null
        private var dur = -1L
        private var icon = FILM
        private var playing = false
        private var shader: BitmapShader? = null
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val img = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val line = Paint(Paint.ANTI_ALIAS_FLAG)
        private val txt = Paint(Paint.ANTI_ALIAS_FLAG)
        private val rf = RectF()
        private val path = Path()
        private val m = Matrix()

        init {
            line.setStyle(Paint.Style.STROKE)
            line.setStrokeJoin(Paint.Join.ROUND)
            line.setStrokeCap(Paint.Cap.ROUND)
            txt.typeface = Typeface.DEFAULT_BOLD
            txt.setTextSize(11 * s)
            txt.setColor(Color.WHITE)
        }

        fun setIcon(i: Int) {
            icon = i
            bmp = null
            shader = null
            dur = -1
            playing = false
            invalidate()
        }

        fun setPlaying(on: Boolean) {
            playing = on
            invalidate()
        }

        fun set(b: Bitmap?, d: Long) {
            if (b !== bmp) shader = if (b != null) BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) else null
            bmp = b
            dur = d
            invalidate()
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val hh = height.toFloat()
            val r = 10 * s
            rf.set(0f, 0f, w, hh)
            fill.setShader(null)
            fill.setColor(if (icon == FILM) 0xFF15171B.toInt() else Theme.INNER)
            c.drawRoundRect(rf, r, r, fill)
            val b = bmp
            val sh = shader
            if (b != null && sh != null && !b.isRecycled) {
                val k = Math.max(w / b.width, hh / b.height)
                m.setScale(k, k)
                m.postTranslate((w - b.width * k) / 2f, (hh - b.height * k) / 2f)
                sh.setLocalMatrix(m)
                img.setShader(sh)
                c.drawRoundRect(rf, r, r, img)
            } else drawIcon(c, w, hh)
            if (icon == FILM && dur > 0) {
                val t = VideoPicker.time(dur)
                val tw = txt.measureText(t)
                val pad = 4 * s
                val bh = 16 * s
                rf.set(w - tw - pad * 2 - 4 * s, hh - bh - 4 * s, w - 4 * s, hh - 4 * s)
                fill.setColor(0xCC000000.toInt())
                c.drawRoundRect(rf, 5 * s, 5 * s, fill)
                c.drawText(t, rf.left + pad, rf.bottom - 4.5f * s, txt)
            }
            if (playing) {
                line.setColor(Theme.RED)
                line.setStrokeWidth(2.5f * s)
                rf.set(1.25f * s, 1.25f * s, w - 1.25f * s, hh - 1.25f * s)
                c.drawRoundRect(rf, r, r, line)
            }
        }

        /** Íconos simples dibujados (Android 4.1 no tiene emojis de color). */
        private fun drawIcon(c: Canvas, w: Float, hh: Float) {
            val cx = w / 2
            val cy = hh / 2
            val u = Math.min(w, hh) / 54f
            val col = if (icon == FILM) 0xFF5A6070.toInt() else Theme.RED
            fill.setColor(col)
            line.setColor(col)
            line.setStrokeWidth(2.4f * u)
            path.reset()
            if (icon == FOLDER) {
                val l = cx - 20 * u
                val t = cy - 14 * u
                val rr = cx + 20 * u
                val b = cy + 14 * u
                path.moveTo(l, t + 4 * u)
                path.lineTo(l + 13 * u, t + 4 * u)
                path.lineTo(l + 17 * u, t)
                path.lineTo(rr, t)
                path.lineTo(rr, b)
                path.lineTo(l, b)
                path.close()
                fill.setAlpha(255)
                c.drawPath(path, fill)
                fill.setColor(0x33FFFFFF.toInt())
                c.drawRect(l, t + 9 * u, rr, t + 11 * u, fill)
            } else if (icon == MEMORY) {
                rf.set(cx - 14 * u, cy - 18 * u, cx + 14 * u, cy + 18 * u)
                c.drawRoundRect(rf, 4 * u, 4 * u, line)
                for (i in -1..1) c.drawLine(cx + i * 6 * u, cy - 12 * u, cx + i * 6 * u, cy - 4 * u, line)
            } else if (icon == USB) {
                rf.set(cx - 10 * u, cy - 6 * u, cx + 10 * u, cy + 20 * u)
                c.drawRoundRect(rf, 4 * u, 4 * u, fill)
                rf.set(cx - 7 * u, cy - 19 * u, cx + 7 * u, cy - 6 * u)
                c.drawRect(rf, line)
                fill.setColor(0xFF15171B.toInt())
                c.drawRect(cx - 4 * u, cy - 15 * u, cx - 1 * u, cy - 11 * u, fill)
                c.drawRect(cx + 1 * u, cy - 15 * u, cx + 4 * u, cy - 11 * u, fill)
            } else {
                // película: triángulo de «play» en un círculo
                c.drawCircle(cx, cy, 14 * u, line)
                path.moveTo(cx - 4 * u, cy - 7 * u)
                path.lineTo(cx + 7 * u, cy)
                path.lineTo(cx - 4 * u, cy + 7 * u)
                path.close()
                c.drawPath(path, fill)
            }
        }
    }

    /**
     * Saca las miniaturas y la duración en otro hilo (dos a la vez en equipos de 4 núcleos o más con Android 5+; las
     * que se piden último van primero: las filas a la vista). Orden: la caché de la app (`vthumbs/`, unas 300) → la
     * miniatura que Android ya tiene hecha (la de la Galería, instantánea) → sacar un cuadro del video (lo más lento).
     * La duración sale de lo indexado por Android cuando la tiene, así aparece en cuanto se ve la fila.
     */
    class Thumbs(c: Context, private val ui: Handler) {
        private val ctx: Context = c.applicationContext
        private val dir = File(c.cacheDir, "vthumbs")
        private val queue = LinkedList<Array<Any?>>()

        /** Claves que un hilo ya está sacando (ListView pide la misma fila varias veces; no se hace dos veces). */
        private val busy = java.util.HashSet<String>()
        private var workers = 0
        @Volatile
        private var stopped = false

        fun cancel(v: Thumb) {
            v.key = null
        }

        fun request(f: File, v: Thumb) {
            val k = key(f)
            v.key = k
            val b = MEM[k]
            var d: Long? = null
            var none = false
            synchronized(DUR) {
                d = DUR[k]
                none = NONE.contains(k)
            }
            if (d == null) {
                var ms: LongArray? = null
                synchronized(VideoPicker.MS) { ms = VideoPicker.MS[f.absolutePath] }
                val found = ms
                if (found != null && found[1] > 0) d = found[1]
            }
            val dd = d
            v.set(b, dd ?: -1L)
            if (b != null || none) return
            synchronized(queue) {
                queue.addFirst(arrayOf<Any?>(f, k, v))
                if (queue.size > 60) queue.removeLast()
                (queue as java.lang.Object).notifyAll()
            }
            val max = if (Build.VERSION.SDK_INT >= 21 && Runtime.getRuntime().availableProcessors() >= 4) 2 else 1
            while (workers < max) {
                workers++
                val t = Thread(Runnable { loop() }, "StradaThumbs")
                t.priority = Thread.MIN_PRIORITY
                t.start()
            }
        }

        fun stop() {
            stopped = true
            synchronized(queue) {
                queue.clear()
                (queue as java.lang.Object).notifyAll()
            }
        }

        private fun loop() {
            trim()
            while (!stopped) {
                var job: Array<Any?>? = null
                var abort = false
                synchronized(queue) {
                    while (queue.isEmpty() && !stopped) {
                        try {
                            (queue as java.lang.Object).wait()
                        } catch (e: InterruptedException) {
                            abort = true
                            return@synchronized
                        }
                    }
                    if (stopped) {
                        abort = true
                    } else {
                        val j = queue.removeFirst()
                        val jk = j[1] as String
                        // la fila ya muestra otro video, o ya se está sacando
                        if (jk == (j[2] as Thumb).key && busy.add(jk)) job = j
                    }
                }
                if (abort) return
                val jb = job ?: continue
                val f = jb[0] as File
                val k = jb[1] as String
                val v = jb[2] as Thumb
                var d = -1L
                var b: Bitmap? = null
                try {
                    val jpg = File(dir, "$k.jpg")
                    val txt = File(dir, "$k.d")
                    val none = File(dir, "$k.n")
                    // 2.35 r5: «.d» sin imagen ni «.n» = una miniatura que falló antes (quizá con un video sonando): se
                    // vuelve a intentar. «.n» = de verdad no se pudo sacar (sin video sonando): no se reintenta.
                    if (txt.exists() && (jpg.exists() || none.exists())) {
                        d = readLong(txt)
                        if (jpg.exists()) b = decode(jpg)
                    } else {
                        // 2.35 r5: en muchas radios hay un solo decodificador de video. No se saca un cuadro (ni se le pide a
                        // Android, que también lo saca con el decodificador) mientras el video de la tarjeta está abriendo:
                        // le quitaría el decodificador. Y el reproductor espera a que termine el que está en curso
                        // (VideoCard.extracting).
                        // (se anota antes de mirar la hora: así, o el reproductor ve esta miniatura y espera, o la
                        // miniatura ve que el reproductor está abriendo y espera ella)
                        var got = false
                        while (!stopped && !got) {
                            while (!stopped && SystemClock.uptimeMillis() < VideoCard.openingUntil) {
                                try {
                                    Thread.sleep(150)
                                } catch (e: InterruptedException) {
                                    break
                                }
                            }
                            if (stopped) break
                            VideoCard.extracting.incrementAndGet()
                            if (SystemClock.uptimeMillis() >= VideoCard.openingUntil) got = true
                            else VideoCard.extracting.decrementAndGet()
                        }
                        if (!got) {
                            synchronized(queue) { busy.remove(k) }
                            continue
                        }
                        val playing = VideoCard.playerBusy
                        var busyFail = false
                        var ms: LongArray? = null
                        synchronized(VideoPicker.MS) { ms = VideoPicker.MS[f.absolutePath] }
                        val found = ms
                        try {
                            if (found != null) {
                                b = system(found[0])
                                if (found[1] > 0) d = found[1]
                            }
                            if (b == null || d <= 0) {
                                val frame = b == null
                                val r = extract(f, frame)
                                if (d <= 0) d = r[0] as Long
                                if (b == null) b = r[1] as Bitmap?
                                // con un video sonando, el decodificador puede estar ocupado: se reintenta más tarde
                                busyFail = frame && b == null && (playing || VideoCard.playerBusy)
                                if (frame && b == null && !busyFail) VideoLog.log(I18n.t("Sin miniatura") + " · " + f.name)
                            }
                        } finally {
                            VideoCard.extracting.decrementAndGet()
                        }
                        dir.mkdirs()
                        if (b == null && !busyFail) FileOutputStream(none).close()
                        val bb = b
                        if (bb != null) {
                            val o = FileOutputStream(jpg)
                            try {
                                bb.compress(Bitmap.CompressFormat.JPEG, 82, o)
                            } finally {
                                o.close()
                            }
                            b = small(bb)
                        }
                        val o = FileOutputStream(txt)
                        try {
                            o.write(d.toString().toByteArray(Charsets.UTF_8))
                        } finally {
                            o.close()
                        }
                    }
                } catch (ignored: Throwable) {
                }
                val fb = b
                val fd = d
                val retry = b == null && !File(dir, "$k.n").exists()
                synchronized(queue) { busy.remove(k) }
                ui.post(Runnable {
                    if (fb != null) MEM.put(k, fb)
                    synchronized(DUR) {
                        DUR[k] = fd
                        if (fb == null && !retry) NONE.add(k)
                    }
                    if (k == v.key) v.set(fb, fd)
                })
            }
            synchronized(queue) { workers-- }
        }

        /** La miniatura que Android ya tiene hecha para ese video (de la Galería). */
        private fun system(id: Long): Bitmap? {
            try {
                var b: Bitmap?
                if (Build.VERSION.SDK_INT >= 29) b = Modern.videoThumb(ctx, id, 192, 192)
                else {
                    val o = BitmapFactory.Options()
                    o.inSampleSize = 2
                    b = android.provider.MediaStore.Video.Thumbnails.getThumbnail(
                        ctx.contentResolver, id,
                        android.provider.MediaStore.Video.Thumbnails.MINI_KIND, o
                    )
                }
                if (b == null) return null
                if (b.width > 192) {
                    val s = Bitmap.createScaledBitmap(b, 192, Math.max(1, Math.round(192f * b.height / b.width)), true)
                    if (s !== b) b.recycle()
                    b = s
                }
                return b
            } catch (e: Throwable) {
                return null
            }
        }

        /** En memoria van en RGB_565 (la mitad): caben el doble sin que se pierdan al ir y volver en la lista. */
        private fun small(b: Bitmap): Bitmap {
            if (b.config == Bitmap.Config.RGB_565) return b
            try {
                val c = b.copy(Bitmap.Config.RGB_565, false)
                if (c != null) {
                    b.recycle()
                    return c
                }
            } catch (ignored: Throwable) {
            }
            return b
        }

        private fun decode(jpg: File): Bitmap? {
            val o = BitmapFactory.Options()
            o.inPreferredConfig = Bitmap.Config.RGB_565
            return BitmapFactory.decodeFile(jpg.absolutePath, o)
        }

        /**
         * Duración y (si frame) un cuadro chico (192 px de ancho como mucho) del 15 % del video (el primero suele ser
         * negro). Sin frame solo lee los datos del archivo: no decodifica nada.
         */
        fun extract(f: File, frame: Boolean): Array<Any?> {
            val a = extract(f, frame, false)
            // 2.35 r6: si por la ruta no se leyó nada, se prueba abriendo el archivo (algunas radios MediaTek leen
            // distinto por la ruta y por el archivo abierto)
            if ((a[0] as Long) <= 0 && a[1] == null) {
                val b = extract(f, frame, true)
                if ((b[0] as Long) > 0 || b[1] != null) return b
            }
            return a
        }

        private fun extract(f: File, frame: Boolean, fdIn: Boolean): Array<Any?> {
            var fd = fdIn
            if (Canal.PLAY && f is DocFile) fd = true   // carpeta elegida con el selector de Android
            var d = -1L
            var out: Bitmap? = null
            val r = MediaMetadataRetriever()
            var ins: FileInputStream? = null
            try {
                if (fd) {
                    val fs = if (Canal.PLAY) Store.`in`(f) else FileInputStream(f)
                    ins = fs
                    r.setDataSource(fs.fd)
                } else r.setDataSource(f.absolutePath)
                try {
                    d = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
                } catch (ignored: Throwable) {
                }
                if (frame) {
                    val us = if (d > 0) Math.min(d * 150, 15000000L) else 1000000L
                    val full = if (Build.VERSION.SDK_INT >= 27) Modern.scaledFrame(r, us, 192, 192)
                    else r.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    if (full != null) {
                        val w = full.width
                        val hh = full.height
                        if (w > 192) {
                            out = Bitmap.createScaledBitmap(full, 192, Math.max(1, Math.round(192f * hh / w)), true)
                            if (out !== full) full.recycle()
                        } else out = full
                    }
                }
            } catch (ignored: Throwable) {     // formato que la radio no lee, o sin memoria para un video 4K
            } finally {
                try {
                    r.release()
                } catch (ignored: Throwable) {
                }
                try {
                    if (ins != null) ins.close()
                } catch (ignored: Throwable) {
                }
            }
            return arrayOf<Any?>(d, out)
        }

        private fun readLong(f: File): Long {
            try {
                val ins = FileInputStream(f)
                try {
                    val b = ByteArray(32)
                    val n = ins.read(b)
                    return if (n > 0) String(b, 0, n, Charsets.UTF_8).trim().toLong() else -1
                } finally {
                    ins.close()
                }
            } catch (e: Throwable) {
                return -1
            }
        }

        /** Deja las 300 miniaturas más nuevas (600 archivos: imagen + duración). */
        private fun trim() {
            try {
                val fs = dir.listFiles() ?: return
                if (fs.size <= 600) return
                fs.sortWith(Comparator { a, b -> b.lastModified().compareTo(a.lastModified()) })
                for (i in 600 until fs.size) fs[i].delete()
            } catch (ignored: Throwable) {
            }
        }

        companion object {
            private val MEM: LruCache<String, Bitmap> = object : LruCache<String, Bitmap>(
                Math.max(3L * 1024 * 1024, Math.min(12L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 16)).toInt()
            ) {
                override fun sizeOf(k: String, b: Bitmap): Int = b.byteCount
            }
            private val DUR = HashMap<String, Long>()

            /** Videos de los que no se pudo sacar miniatura (no se reintentan). */
            private val NONE = java.util.HashSet<String>()

            fun key(f: File): String {
                val s = f.absolutePath + "|" + f.length() + "|" + f.lastModified()
                var hsh = -3750763034362895579L          // 0xcbf29ce484222325L
                for (i in s.indices) {
                    hsh = hsh xor s[i].code.toLong()
                    hsh *= 1099511628211L                // 0x100000001b3L
                }
                return java.lang.Long.toHexString(hsh)
            }

            /**
             * 2.35 r7: miniatura tomada por la tarjeta del video mientras suena ({@code VideoCard.grabThumb}). Reemplaza
             * la marca «no se pudo sacar» (.n): en el Picanto sacar un cuadro aparte nunca funciona.
             */
            fun fromPlayer(c: Context, f: File, b: Bitmap, d: Long) {
                val k = key(f)
                val dir = File(c.cacheDir, "vthumbs")
                MEM.put(k, b)
                synchronized(DUR) {
                    NONE.remove(k)
                    if (d > 0) DUR[k] = d
                }
                Thread(Runnable {
                    try {
                        dir.mkdirs()
                        val jpg = File(dir, "$k.jpg")
                        val o = FileOutputStream(jpg)
                        try {
                            b.compress(Bitmap.CompressFormat.JPEG, 82, o)
                        } finally {
                            o.close()
                        }
                        val txt = File(dir, "$k.d")
                        var dd = d
                        if (dd <= 0 && txt.exists()) dd = readLong(txt)
                        val o2 = FileOutputStream(txt)
                        try {
                            o2.write(dd.toString().toByteArray(Charsets.UTF_8))
                        } finally {
                            o2.close()
                        }
                        File(dir, "$k.n").delete()
                        VideoLog.log(I18n.t("Miniatura tomada del video") + " · " + f.name)
                    } catch (ignored: Throwable) {
                    }
                }, "StradaThumbSave").start()
            }

            private fun readLong(f: File): Long {
                try {
                    val ins = FileInputStream(f)
                    try {
                        val b = ByteArray(32)
                        val n = ins.read(b)
                        return if (n > 0) String(b, 0, n, Charsets.UTF_8).trim().toLong() else -1
                    } finally {
                        ins.close()
                    }
                } catch (e: Throwable) {
                    return -1
                }
            }
        }
    }

    companion object {
        /** Última búsqueda (se muestra al instante al abrir; luego se pone al día sola). */
        private var cache: Node? = null
        private var cacheAt = 0L

        @Volatile
        private var building = false

        /** Lo que Android ya sabe de cada video (MediaStore): ruta → {id, duración ms}. */
        @JvmField
        val MS = HashMap<String, LongArray>()

        /** Candado de la última búsqueda (en el Java era el de la clase). */
        private val LOCK = Any()

        private val INFO: ExecutorService = Executors.newSingleThreadExecutor()

        /** Olvida la última búsqueda (versión Play: se agregó una carpeta con el selector de Android). */
        @JvmStatic
        fun forget() {
            synchronized(LOCK) {
                cache = null
                cacheAt = 0
            }
        }

        /** Arma la búsqueda en segundo plano (al cargar la tarjeta), para que «Elegir video» abra al instante. */
        @JvmStatic
        fun prewarm(c: Context) {
            synchronized(LOCK) {
                if (building || (cache != null && SystemClock.uptimeMillis() - cacheAt < 60000)) return
                building = true
            }
            val app = c.applicationContext
            Thread(Runnable {
                try {
                    val t = index(app, true)
                    synchronized(LOCK) {
                        cache = t
                        cacheAt = SystemClock.uptimeMillis()
                    }
                } catch (ignored: Throwable) {
                } finally {
                    building = false
                }
            }, "StradaVideoIndex").start()
        }

        /** Los videos que Android ya tiene indexados (instantáneo); llena {@link #MS} con su id y duración. */
        @JvmStatic
        fun msVideos(c: Context): MutableList<File> {
            val out = ArrayList<File>()
            var cu: android.database.Cursor? = null
            try {
                cu = c.contentResolver.query(
                    android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    arrayOf(
                        android.provider.MediaStore.Video.Media._ID, android.provider.MediaStore.Video.Media.DATA,
                        android.provider.MediaStore.Video.Media.DURATION
                    ),
                    android.provider.MediaStore.Video.Media.SIZE + " > 102400", null, null
                )
                if (cu != null) {
                    val m = HashMap<String, LongArray>()
                    while (cu.moveToNext()) {
                        val path = cu.getString(1)
                        if (path == null || !VideoCard.isVideo(File(path).name)) continue
                        m[path] = longArrayOf(cu.getLong(0), if (cu.isNull(2)) -1 else cu.getLong(2))
                        out.add(File(path))
                    }
                    synchronized(MS) { MS.putAll(m) }
                }
            } catch (ignored: Throwable) {
            } finally {
                try {
                    cu?.close()
                } catch (ignored: Throwable) {
                }
            }
            return out
        }

        /**
         * Arma el árbol de carpetas con videos de cada almacenamiento. Junta lo que Android ya tiene indexado con la
         * búsqueda en las carpetas (fs = true; las USB de muchas radios no se indexan); con fs = false, solo lo indexado.
         */
        @JvmStatic
        fun index(c: Context, fs: Boolean): Node {
            val top = Node(null, "", 0, null)
            val roots = ArrayList<File>()
            val kinds = ArrayList<Int>()
            val saf = Canal.PLAY && Store.saf()
            if (saf) {
                // versión Play en Android 11+: las carpetas elegidas con el selector de Android (Android ya no deja buscar)
                for (t in Store.trees()) {
                    roots.add(t)
                    kinds.add(3)
                }
            } else {
                roots.add(Backup.primary())
                kinds.add(1)
                try {
                    for (u in Backup.removable(c)) {
                        roots.add(u)
                        kinds.add(2)
                    }
                } catch (ignored: Throwable) {
                }
            }
            val all = LinkedHashMap<String, File>()
            if (!saf) for (f in msVideos(c)) if (f.exists()) all[f.absolutePath] = f
            if (fs) {
                val seen = java.util.HashSet<String>()
                val budget = intArrayOf(6000)
                for (r in roots) {
                    val found = ArrayList<File>()
                    try {
                        VideoCard.scan(r, 0, found, seen, budget)
                    } catch (ignored: Throwable) {
                    }
                    for (f in found) all[f.absolutePath] = f
                }
            }
            for (i in roots.indices) {
                val r = roots[i]
                val kind = kinds[i]
                val label = if (kind == 1) I18n.t("Memoria de la pantalla") else if (kind == 3) r.name else I18n.t("Memoria USB") + " · " + r.name
                // carpeta elegida con el selector: ícono de USB solo si es de una USB o tarjeta (no de la memoria interna)
                val rn = Node(r, label, if (kind == 3) (if (Store.isRemovable(r)) 2 else 0) else kind, top)
                top.kids[String.format(Locale.US, "%03d", i)] = rn
                val base = r.absolutePath
                for (f in all.values) {
                    val p = f.absolutePath
                    if (!p.startsWith("$base/")) continue
                    val parts = p.substring(base.length + 1).split("/")
                    var n = rn
                    n.total++
                    top.total++
                    var d = r
                    for (k in 0 until parts.size - 1) {
                        d = File(d, parts[k])
                        val key = parts[k].lowercase(Locale.US) + "\u0000" + parts[k]
                        var ch = n.kids[key]
                        if (ch == null) {
                            ch = Node(d, parts[k], 0, n)
                            n.kids[key] = ch
                        }
                        n = ch
                        n.total++
                    }
                    n.videos.add(f)
                }
            }
            sortAll(top)
            return top
        }

        private fun sortAll(n: Node) {
            n.videos.sortWith(Comparator { a, b -> a.name.compareTo(b.name, ignoreCase = true) })
            for (k in n.kids.values) sortAll(k)
        }

        /** El nodo de esa carpeta (o el más cercano que la contiene). */
        private fun find(top: Node, path: String): Node? {
            for (r in top.kids.values) {
                val base = r.dir?.absolutePath ?: continue
                if (path != base && !path.startsWith("$base/")) continue
                var n = r
                if (path.length > base.length) {
                    for (part in path.substring(base.length + 1).split("/")) {
                        val ch = n.kids[part.lowercase(Locale.US) + "\u0000" + part] ?: break
                        n = ch
                    }
                }
                return n
            }
            return null
        }

        @JvmStatic
        fun size(b: Long): String {
            if (b >= 1024L * 1024 * 1024) {
                var sep = ','
                try {
                    sep = java.text.DecimalFormatSymbols(I18n.loc).decimalSeparator
                } catch (ignored: Throwable) {
                }
                return String.format(Locale.US, "%.1f GB", b / (1024f * 1024 * 1024)).replace('.', if (sep == ',') ',' else '.')
            }
            return Math.max(1, Math.round(b / (1024f * 1024))).toString() + " MB"
        }

        @JvmStatic
        fun time(ms: Long): String {
            val t = Math.max(0L, ms / 1000)
            val hh = t / 3600
            val m = (t / 60) % 60
            val s = t % 60
            return if (hh > 0) String.format(Locale.US, "%d:%02d:%02d", hh, m, s) else String.format(Locale.US, "%d:%02d", m, s)
        }
    }
}
