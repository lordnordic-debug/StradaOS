package com.stradaos.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.graphics.Typeface;
import android.os.Build;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;

import java.util.HashMap;

/**
 * 2.64: las piezas del reproductor a pantalla completa (ver FullPlayer). Todas se dibujan solas, sin XML ni librerías, y
 * funcionan desde Android 4.1. Las animaciones usan imágenes ya hechas y transformaciones (barato en las pantallas sencillas).
 */
final class PlayerKit {
    private PlayerKit() { }

    static final int SDK = Build.VERSION.SDK_INT;
    /** Cada cuánto se redibuja lo que se mueve: las pantallas viejas van a la mitad. */
    static final int FRAME = SDK < 21 ? 50 : 33;

    static int a(int color, float alpha) { return color & 0xFFFFFF | Math.round(255 * Math.max(0, Math.min(1, alpha))) << 24; }
    static float ease(float t) { t = Math.max(0, Math.min(1, t)); float u = 1 - t; return 1 - u * u * u; }

    // ───────────────────────── íconos (24 x 24) ─────────────────────────
    // Cada pieza: «-» trazo, «*» relleno y trazo, «#» trazo grueso (pausa), «o x y r» círculo, «f x y r» punto lleno.

    static final String
        EXPAND = "- M 14 4 L 20 4 L 20 10 M 20 4 L 13 11 M 10 20 L 4 20 L 4 14 M 4 20 L 11 13",
        DOWN = "- M 5 9 L 12 16 L 19 9",
        BT = "- M 7 8 L 17 16 L 12 20 L 12 4 L 17 8 L 7 16",
        QUEUE = "- M 4 7 L 20 7 M 4 12 L 20 12 M 4 17 L 13 17",
        EQ = "- M 5 4 L 5 10 M 5 14 L 5 20 M 12 4 L 12 14 M 12 18 L 12 20 M 19 4 L 19 6 M 19 10 L 19 20|o 5 12 2|o 12 16 2|o 19 8 2",
        SKIN = "- M 12 3 C 7.03 3 3 7.03 3 12 C 3 16.97 7.03 21 12 21 C 13.7 21 14 19.8 13.5 18.7 C 12.8 17.1 13.8 15.5 15.5 15.5 L 18 15.5 C 19.66 15.5 21 14.16 21 12.5 C 21 7 17 3 12 3 Z|f 7.5 11.5 1.6|f 11 7.5 1.6|f 15.8 8.8 1.6",
        SHUF = "- M 3 7 L 6.5 7 C 8.5 7 9.7 8 10.8 9.7 L 13.2 14.3 C 14.3 16 15.5 17 17.5 17 L 21 17 M 3 17 L 6.5 17 C 8.1 17 9.2 16.4 10.1 15.3 M 13.9 8.7 C 14.8 7.6 15.9 7 17.5 7 L 21 7 M 18 4 L 21 7 L 18 10 M 18 14 L 21 17 L 18 20",
        REP = "- M 4 11 L 4 9 C 4 7.34 5.34 6 7 6 L 20 6 M 17 3 L 20 6 L 17 9 M 20 13 L 20 15 C 20 16.66 18.66 18 17 18 L 4 18 M 7 21 L 4 18 L 7 15",
        PREV = "- M 6 5 L 6 19|* M 19 5.5 L 19 18.5 L 9 12 L 19 5.5 Z",
        NEXT = "- M 18 5 L 18 19|* M 5 5.5 L 5 18.5 L 15 12 L 5 5.5 Z",
        PREV2 = "* M 12 6 L 12 18 L 3 12 L 12 6 Z|* M 21 6 L 21 18 L 12 12 L 21 6 Z",
        NEXT2 = "* M 12 6 L 12 18 L 21 12 L 12 6 Z|* M 3 6 L 3 18 L 12 12 L 3 6 Z",
        PAUSE = "# M 8 5 L 8 19 M 16 5 L 16 19",
        PLAY = "* M 7 4.5 L 7 19.5 L 20 12 L 7 4.5 Z",
        VDN = "- M 5 9.5 L 5 14.5 L 8.5 14.5 L 13 18.5 L 13 5.5 L 8.5 9.5 L 5 9.5 Z M 16.5 9.5 C 17.85 10.89 17.85 13.11 16.5 14.5",
        VUP = "- M 4 9.5 L 4 14.5 L 7.5 14.5 L 12 18.5 L 12 5.5 L 7.5 9.5 L 4 9.5 Z M 15.5 9 C 16.36 9.76 16.85 10.85 16.85 12 C 16.85 13.15 16.36 14.24 15.5 15 M 18 6.5 C 20.92 9.59 20.92 14.41 18 17.5",
        MUTE = "- M 4 9.5 L 4 14.5 L 7.5 14.5 L 12 18.5 L 12 5.5 L 7.5 9.5 L 4 9.5 Z M 16 10 L 20 14 M 20 10 L 16 14",
        X = "- M 6 6 L 18 18 M 18 6 L 6 18",
        BACK = "- M 15 5 L 8 12 L 15 19",
        POWER = "- M 12 4 L 12 12 M 7 6.5 C 4.68 8.57 3.88 11.86 4.99 14.77 C 6.1 17.67 8.89 19.59 12 19.59 C 15.11 19.59 17.9 17.67 19.01 14.77 C 20.12 11.86 19.32 8.57 17 6.5",
        OK = "- M 5 12.5 L 9.5 17 L 19 7.5",
        UNDO = "- M 5 9 L 14 9 C 16.76 9 19 11.24 19 14 C 19 16.76 16.76 19 14 19 L 8 19 M 9 5 L 5 9 L 9 13",
        REDO = "- M 19 9 L 10 9 C 7.24 9 5 11.24 5 14 C 5 16.76 7.24 19 10 19 L 16 19 M 15 5 L 19 9 L 15 13",
        NOTE = "- M 9 18 L 9 6 L 19 4 L 19 15|o 6.5 18 2.5|o 16.5 15 2.5",
        USB = "- M 12 3 L 12 17 M 12 3 L 9.5 6.5 L 14.5 6.5 L 12 3 Z M 12 13 L 7 10 L 7 7.5 M 12 15 L 17 12 L 17 9|f 12 19 2|f 7 7 1.3|f 17 8.5 1.3",
        CAR = "- M 5 11 L 6.6 6.5 C 6.82 5.63 7.6 5.02 8.5 5 L 15.5 5 C 16.4 5.02 17.18 5.63 17.4 6.5 L 19 11 M 4 11 L 20 11 L 20 17 L 4 17 L 4 11 Z M 6 17 L 6 19 M 18 17 L 18 19 M 7.5 14 L 7.51 14 M 16.5 14 L 16.51 14",
        CHEV = "- M 6 9 L 12 15 L 18 9";

    private static final HashMap<String, Path[]> PATHS = new HashMap<String, Path[]>();
    private static final HashMap<String, String> KINDS = new HashMap<String, String>();

    private static Path[] paths(String d) {
        Path[] p = PATHS.get(d);
        if (p != null) return p;
        String[] parts = d.split("\\|");
        p = new Path[parts.length];
        StringBuilder kinds = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            String[] t = parts[i].split(" ");
            Path x = new Path();
            char m = t[0].charAt(0);
            kinds.append(m);
            if (m == 'o' || m == 'f') x.addCircle(f(t[1]), f(t[2]), f(t[3]), Path.Direction.CW);
            else for (int k = 1; k < t.length; ) {
                char c = t[k].charAt(0);
                if (c == 'M') { x.moveTo(f(t[k + 1]), f(t[k + 2])); k += 3; }
                else if (c == 'L') { x.lineTo(f(t[k + 1]), f(t[k + 2])); k += 3; }
                else if (c == 'C') { x.cubicTo(f(t[k + 1]), f(t[k + 2]), f(t[k + 3]), f(t[k + 4]), f(t[k + 5]), f(t[k + 6])); k += 7; }
                else { x.close(); k++; }
            }
            p[i] = x;
        }
        PATHS.put(d, p);
        KINDS.put(d, kinds.toString());
        return p;
    }

    private static float f(String s) { return Float.parseFloat(s); }

    /** Dibuja el ícono centrado en (cx, cy) con lado size. */
    static void icon(Canvas c, String d, float cx, float cy, float size, int color, Paint p) {
        Path[] ps = paths(d);
        String kinds = KINDS.get(d);
        c.save();
        c.translate(cx - size / 2, cy - size / 2);
        c.scale(size / 24f, size / 24f);
        p.reset();
        p.setAntiAlias(true);
        p.setColor(color);
        p.setStrokeJoin(Paint.Join.ROUND);
        for (int i = 0; i < ps.length; i++) {
            char m = kinds.charAt(i);
            p.setStyle(m == 'f' ? Paint.Style.FILL : m == '*' ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
            p.setStrokeCap(m == '#' ? Paint.Cap.BUTT : Paint.Cap.ROUND);
            p.setStrokeWidth(m == '#' ? 4.2f : 2f);
            c.drawPath(ps[i], p);
        }
        c.restore();
    }

    // ───────────────────────── letras propias ─────────────────────────

    private static final HashMap<String, Typeface> FONTS = new HashMap<String, Typeface>();

    /** Letra de assets/fuentes (licencia OFL); lo que no tenga (chino, árabe…) lo pone la letra del sistema. */
    static Typeface font(Context c, String name) {
        Typeface t = FONTS.get(name);
        if (t == null) {
            try { t = Typeface.createFromAsset(c.getAssets(), "fuentes/" + name + ".ttf"); } catch (Throwable e) { t = Typeface.DEFAULT; }
            FONTS.put(name, t);
        }
        return t;
    }

    static Typeface medium() { return Typeface.create("sans-serif-medium", SDK < 21 ? Typeface.BOLD : Typeface.NORMAL); }
    static Typeface regular() { return Typeface.create("sans-serif", Typeface.NORMAL); }
    static Typeface bold() { return Typeface.create("sans-serif", Typeface.BOLD); }

    // ───────────────────────── botón con ícono ─────────────────────────

    static final class Btn extends View {
        private final float s;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        String icon, label;
        float size;
        int color, bg, ring;
        boolean dot, one, dim;

        Btn(Context c, float s, String icon, float size, int color, int bg, String desc) {
            super(c);
            this.s = s; this.icon = icon; this.size = size; this.color = color; this.bg = bg;
            setContentDescription(desc);
            setClickable(true);
        }

        void set(String ic) { if (!ic.equals(icon)) { icon = ic; invalidate(); } }
        void color(int c) { if (c != color) { color = c; invalidate(); } }
        void back(int c) { if (c != bg) { bg = c; invalidate(); } }
        void state(boolean dot, boolean one, boolean dim) {
            if (this.dot == dot && this.one == one && this.dim == dim) return;
            this.dot = dot; this.one = one; this.dim = dim;
            invalidate();
        }

        @Override public void setPressed(boolean on) { boolean was = isPressed(); super.setPressed(on); if (was != on) invalidate(); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), k = isPressed() ? 0.93f : 1f;
            if (k != 1f) c.scale(k, k, w / 2, h / 2);
            float rad = Math.min(w, h) / 2;
            r.set(0, 0, w, h);
            if (bg != 0) { p.reset(); p.setAntiAlias(true); p.setColor(bg); c.drawRoundRect(r, rad, rad, p); }
            else if (isPressed()) { p.reset(); p.setAntiAlias(true); p.setColor(a(color, 0.14f)); c.drawRoundRect(r, rad, rad, p); }
            if (ring != 0) {
                p.reset(); p.setAntiAlias(true); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * s); p.setColor(ring);
                r.inset(0.75f * s, 0.75f * s);
                c.drawRoundRect(r, rad, rad, p);
            }
            int col = dim ? a(color, 0.38f * Color.alpha(color) / 255f) : color;
            PlayerKit.icon(c, icon, w / 2, h / 2, size * s, col, p);
            if (dot) { p.reset(); p.setAntiAlias(true); p.setColor(col); c.drawCircle(w / 2, h - 8 * s, 3 * s, p); }
            if (one) {
                p.reset(); p.setAntiAlias(true); p.setColor(col); p.setTypeface(bold()); p.setTextSize(13 * s); p.setTextAlign(Paint.Align.CENTER);
                c.drawText("1", w - 12 * s, 17 * s, p);
            }
        }
    }

    // ───────────────────────── texto que se acomoda ─────────────────────────

    /** Texto en hasta «lines» renglones; si no cabe, se achica hasta min y, si aún no cabe, termina en «…». */
    static final class Txt extends View {
        private final float s;
        private final TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final float size, min;
        private final int lines;
        private final Layout.Alignment al;
        private final int grav;              // -1 arriba, 0 al medio, 1 abajo
        private CharSequence text = "";
        private StaticLayout lay;
        private int layW = -1;
        float tracking;

        Txt(Context c, float s, float size, float min, int lines, Layout.Alignment al, int grav, int color, Typeface tf) {
            super(c);
            this.s = s; this.size = size; this.min = min; this.lines = lines; this.al = al; this.grav = grav;
            p.setColor(color);
            p.setTypeface(tf);
        }

        void set(CharSequence t) {
            if (t == null) t = "";
            if (t.toString().equals(text.toString())) return;
            text = t; lay = null;
            invalidate();
        }
        void color(int c) { if (p.getColor() != c) { p.setColor(c); invalidate(); } }
        String text() { return text.toString(); }

        private void fit(int w, int h) {
            layW = w;
            for (float z = size; ; z -= Math.max(1, size * 0.05f)) {
                boolean last = z <= min;
                p.setTextSize(Math.max(z, min) * s);
                lay = new StaticLayout(text, p, w, al, 1f, 0f, false);
                boolean wordCut = false;                   // una palabra partida en dos renglones: mejor más chica
                for (int i = 0; i + 1 < lay.getLineCount(); i++) {
                    int e = lay.getLineEnd(i);
                    if (e > 0 && e < text.length() && Character.isLetterOrDigit(text.charAt(e - 1)) && Character.isLetterOrDigit(text.charAt(e)) && text.charAt(e) < 0x2E80) wordCut = true;
                }
                if (lay.getLineCount() <= lines && lay.getHeight() <= h + 2 && !wordCut) return;
                if (last) break;
            }
            int n = Math.max(1, Math.min(lines, lay.getLineCount()));
            while (n > 1 && lay.getLineBottom(n - 1) > h + 2) n--;
            if (lay.getLineCount() > n) {
                int st = lay.getLineStart(n - 1);
                CharSequence rest = TextUtils.ellipsize(text.subSequence(st, text.length()).toString().replace('\n', ' '), p, w - 1, TextUtils.TruncateAt.END);
                lay = new StaticLayout(text.subSequence(0, st).toString() + rest, p, w, al, 1f, 0f, false);
            }
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || text.length() == 0) return;
            if (lay == null || layW != w) fit(w, h);
            float y = grav < 0 ? 0 : grav == 0 ? (h - lay.getHeight()) / 2f : h - lay.getHeight();
            c.save();
            c.translate(0, y);
            lay.draw(c);
            c.restore();
        }
    }

    // ───────────────────────── carátula ─────────────────────────

    /** Recorta la imagen al centro para que llene la caja. */
    static void cover(Paint p, Matrix m, Bitmap b, RectF r) {
        BitmapShader sh = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
        float k = Math.max(r.width() / b.getWidth(), r.height() / b.getHeight());
        m.setScale(k, k);
        m.postTranslate(r.centerX() - b.getWidth() * k / 2, r.centerY() - b.getHeight() * k / 2);
        sh.setLocalMatrix(m);
        p.setShader(sh);
    }

    /** Sin carátula: degradado con los colores del tema y una nota. */
    static void blank(Canvas c, Paint p, RectF r, float rad, Skins.Pal q) {
        p.reset();
        p.setAntiAlias(true);
        p.setShader(new LinearGradient(r.left, r.top, r.right, r.bottom, q.c2, q.c1, Shader.TileMode.CLAMP));
        c.drawRoundRect(r, rad, rad, p);
        icon(c, NOTE, r.centerX(), r.centerY(), Math.min(r.width(), r.height()) * 0.34f, 0xD9FFFFFF, p);
    }

    /** Una carátula con esquinas redondas (o redonda). Al cambiar de canción pasa de una a otra poco a poco. */
    static final class Cover extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF r = new RectF();
        private final Matrix m = new Matrix();
        private Bitmap cur, old;
        private boolean has;
        private long at;
        float rad;
        int ring; float ringW;
        boolean spine;                       // funda de vinilo: la luz del lomo a la izquierda
        Skins.Pal pal = new Skins.Pal(), oldPal = pal;

        Cover(Context c, float rad) { super(c); this.rad = rad; }

        void set(Bitmap b, Skins.Pal q) {
            if (b != null && b.isRecycled()) b = null;
            if (has && b == cur) { if (q != pal) { pal = q; if (b == null) invalidate(); } return; }
            old = has ? cur : b;
            oldPal = has ? pal : q;
            cur = b;
            pal = q;
            at = has ? SystemClock.uptimeMillis() : 0;
            has = true;
            invalidate();
        }

        private void one(Canvas c, Bitmap b, Skins.Pal q, float alpha) {
            if (b == null || b.isRecycled()) {
                if (alpha < 1) c.saveLayerAlpha(r, Math.round(255 * alpha), Canvas.ALL_SAVE_FLAG);
                blank(c, p, r, rad, q);
                if (alpha < 1) c.restore();
                return;
            }
            p.reset();
            p.setAntiAlias(true);
            p.setFilterBitmap(true);
            cover(p, m, b, r);
            p.setAlpha(Math.round(255 * alpha));
            if (rad <= 0) c.drawRect(r, p); else c.drawRoundRect(r, rad, rad, p);
        }

        @Override protected void onDraw(Canvas c) {
            float in = ring != 0 ? ringW : 0;
            r.set(in, in, getWidth() - in, getHeight() - in);
            float t = at == 0 ? 1 : Math.min(1, (SystemClock.uptimeMillis() - at) / 700f);
            if (t < 1) one(c, old, oldPal, 1);
            one(c, cur, pal, t);
            if (spine) {
                p.reset();
                p.setAntiAlias(true);
                p.setShader(new LinearGradient(0, 0, getWidth() * 0.045f, 0, new int[]{0x57000000, 0x33FFFFFF, 0x00FFFFFF}, new float[]{0, 0.5f, 1}, Shader.TileMode.CLAMP));
                c.drawRect(0, 0, getWidth() * 0.045f, getHeight(), p);
            }
            if (ring != 0) {
                p.reset();
                p.setAntiAlias(true);
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(ringW);
                p.setColor(ring);
                r.inset(-ringW / 2, -ringW / 2);
                float q = rad + ringW / 2;
                c.drawRoundRect(r, q, q, p);
            }
            if (t < 1) postInvalidateDelayed(FRAME); else { at = 0; old = null; }
        }
    }

    // ───────────────────────── fondo con luces que se mueven ─────────────────────────

    static final int D1 = 1, D2 = 2, D3 = 3, BREATH = 4, BEAM = 5;

    static final class Light {
        final float x, y, w, h, alpha, sec;
        final int role, move;
        /** role: 1-7 = color de la carátula (ver Skins.Pal.get), u otro color fijo. */
        Light(float x, float y, float w, float h, int role, float alpha, int move, float sec) {
            this.x = x; this.y = y; this.w = w; this.h = h; this.role = role; this.alpha = alpha; this.move = move; this.sec = sec;
        }
    }

    private static Bitmap blob, beam;

    /** Mancha redonda que se apaga hacia el borde y franja que se apaga a los lados: blancas, se tiñen al dibujar. */
    private static void masks() {
        if (blob != null && !blob.isRecycled()) return;
        int n = 160;
        int[] px = new int[n * n];
        for (int y = 0; y < n; y++) for (int x = 0; x < n; x++) {
            double d = Math.hypot(x + 0.5 - n / 2.0, y + 0.5 - n / 2.0) / (n / 2.0);
            px[y * n + x] = (int) Math.round(255 * Math.max(0, 1 - d)) << 24 | 0xFFFFFF;
        }
        blob = Bitmap.createBitmap(px, n, n, Bitmap.Config.ARGB_8888);
        int w = 128;
        int[] q = new int[w * 2];
        for (int i = 0; i < w * 2; i++) q[i] = (int) Math.round(255 * (1 - Math.abs((i % w + 0.5) / (w / 2.0) - 1))) << 24 | 0xFFFFFF;
        beam = Bitmap.createBitmap(q, w, 2, Bitmap.Config.ARGB_8888);
    }

    static final class Back extends View {
        private final float s;
        private final Light[] ls;
        private final int base;
        private final Paint p = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        private final RectF r = new RectF();
        private final ColorFilter[] cf;
        private final int[] cfc;
        private Skins.Pal from, to;
        private long at;
        private final long born = SystemClock.uptimeMillis();
        /** false = quieto (Ajustes → «Fondos animados», o con el reproductor cerrándose). */
        boolean moving = true;

        Back(Context c, float s, int base, Light... ls) {
            super(c);
            this.s = s; this.base = base; this.ls = ls;
            cf = new ColorFilter[ls.length];
            cfc = new int[ls.length];
            masks();
        }

        void set(Skins.Pal q) {
            if (to != null && q.same(to)) return;
            from = to == null ? q : now();
            to = q;
            at = SystemClock.uptimeMillis();
            invalidate();
        }

        private Skins.Pal now() {
            float t = Math.min(1, (SystemClock.uptimeMillis() - at) / 1300f);
            return t >= 1 || from == null ? to : Skins.Pal.mix(from, to, ease(t));
        }

        @Override protected void onDraw(Canvas c) {
            if (to == null) return;
            Skins.Pal q = now();
            c.drawColor(q.get(base) | 0xFF000000);
            double sec = (SystemClock.uptimeMillis() - born) / 1000.0 + 3;
            for (int i = 0; i < ls.length; i++) {
                Light l = ls[i];
                double u = sec / l.sec % 2;
                float t = (float) (0.5 - 0.5 * Math.cos(Math.PI * (u > 1 ? 2 - u : u)));
                float dx = 0, dy = 0, k = 1, al = l.alpha;
                if (l.move == D1) { dx = -60 + 180 * t; dy = -30 + 100 * t; k = 1 + 0.25f * t; }
                else if (l.move == D2) { dx = 70 - 200 * t; dy = 40 - 100 * t; k = 1.15f - 0.25f * t; }
                else if (l.move == D3) { dx = -40 + 130 * t; dy = 60 - 150 * t; k = 0.9f + 0.4f * t; }
                else if (l.move == BREATH) { al *= 0.45f + 0.55f * t; k = 0.94f + 0.12f * t; }
                else if (l.move == BEAM) dx = -260 + 580 * t;
                int col = q.get(l.role) | 0xFF000000;
                if (cf[i] == null || cfc[i] != col) { cf[i] = new PorterDuffColorFilter(col, PorterDuff.Mode.SRC_IN); cfc[i] = col; }
                p.setColorFilter(cf[i]);
                p.setAlpha(Math.round(255 * Math.min(1, al)));
                float w = l.w * k, h = l.h * k, x = l.x + dx - (w - l.w) / 2, y = l.y + dy - (h - l.h) / 2;
                r.set(x * s, y * s, (x + w) * s, (y + h) * s);
                if (l.move == BEAM) {
                    c.save();
                    c.translate(r.centerX(), r.centerY());
                    c.skew(-0.325f, 0);
                    c.translate(-r.centerX(), -r.centerY());
                    c.drawBitmap(beam, null, r, p);
                    c.restore();
                } else c.drawBitmap(blob, null, r, p);
            }
            boolean fading = SystemClock.uptimeMillis() - at < 1300;
            if ((moving && ls.length > 0 || fading) && isShown()) postInvalidateDelayed(FRAME);
        }

        void moving(boolean on) { if (moving != on) { moving = on; invalidate(); } }
    }

    // ───────────────────────── línea de tiempo ─────────────────────────

    interface Drag { void on(float f, boolean done); }

    static final class Seek extends View {
        private final float s;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        float thick = 8, knob; int track, fill; boolean fade, glow;
        int bars; int barOn;                 // > 0: barras de sonido en vez de línea
        private int seed;
        private float pos = -1, drag = -1;
        boolean can;
        Drag cb; Runnable no;

        Seek(Context c, float s, int track, int fill) { super(c); this.s = s; this.track = track; this.fill = fill; }

        void set(float f) { if (Math.abs(f - pos) > 0.0004f) { pos = f; if (drag < 0) invalidate(); } }
        void colors(int fill, int barOn) { if (this.fill != fill || this.barOn != barOn) { this.fill = fill; this.barOn = barOn; invalidate(); } }
        void song(String k) { int h = k == null ? 0 : k.hashCode(); if (h != seed) { seed = h; invalidate(); } }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), f = Math.max(0, Math.min(1, drag >= 0 ? drag : pos)), y = h / 2;
            p.reset();
            p.setAntiAlias(true);
            if (bars > 0) {
                float gap = 3 * s, bw = (w - gap * (bars - 1)) / bars;
                for (int i = 0; i < bars; i++) {
                    double q = Math.abs(Math.sin((i + 1) * 12.9898 + seed % 977 * 0.73) * 43758.5453) % 1;
                    double e = 0.35 + 0.65 * Math.abs(Math.sin(i * 9.0 / bars + seed % 31));
                    float bh = (float) (0.10 + 0.88 * q * e) * h;
                    p.setColor(i <= f * bars && pos >= 0 ? barOn : track);
                    r.set(i * (bw + gap), y - bh / 2, i * (bw + gap) + bw, y + bh / 2);
                    c.drawRoundRect(r, bw / 2, bw / 2, p);
                }
                return;
            }
            float t = thick * s / 2, rr = glow ? 0 : t;
            p.setColor(track);
            r.set(0, y - t, w, y + t);
            c.drawRoundRect(r, rr, rr, p);
            if (pos < 0 && drag < 0) return;
            float x = w * f;
            if (glow) for (int i = 4; i > 0; i--) { p.setColor(a(fill, 0.07f)); r.set(0, y - t - i * 3 * s, x + i * 2 * s, y + t + i * 3 * s); c.drawRect(r, p); }
            p.setColor(fill);
            if (fade && x > 1) p.setShader(new LinearGradient(0, 0, x, 0, a(fill, 0), fill, Shader.TileMode.CLAMP));
            r.set(0, y - t, x, y + t);
            if (x > 1) c.drawRoundRect(r, rr, rr, p);
            p.setShader(null);
            float kr = knob > 0 ? knob * s : drag >= 0 ? 9 * s : 0;
            if (kr > 0) c.drawCircle(Math.max(kr, Math.min(w - kr, x)), y, kr, p);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            int a = e.getActionMasked();
            if (!can) { if (a == MotionEvent.ACTION_UP && no != null) no.run(); return true; }
            float f = Math.max(0, Math.min(1, e.getX() / Math.max(1, getWidth())));
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
                getParent().requestDisallowInterceptTouchEvent(true);
                drag = f;
                if (cb != null) cb.on(f, false);
            } else if (a == MotionEvent.ACTION_UP) { drag = -1; pos = f; if (cb != null) cb.on(f, true); }
            else if (a == MotionEvent.ACTION_CANCEL) drag = -1;
            invalidate();
            return true;
        }
    }

    // ───────────────────────── volumen ─────────────────────────

    interface Vol { void step(int dir); void set(float f); }

    /** − barra + en una píldora. Con la barra se arrastra. Si la pantalla no dice su volumen (v < 0), solo − y +. */
    static final class VolBar extends View {
        private final float s;
        private final int color, bg, ring;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float v = -1;
        private int zone;
        private boolean held;
        private long setAt;
        Vol cb;

        VolBar(Context c, float s, int color, int bg, int ring) { super(c); this.s = s; this.color = color; this.bg = bg; this.ring = ring; }

        void set(float f) { if (SystemClock.uptimeMillis() - setAt < 700) return; if (f != v) { v = f; invalidate(); } }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), b = 52 * s, y = h / 2;
            r.set(0, 0, w, h);
            p.reset(); p.setAntiAlias(true); p.setColor(bg);
            c.drawRoundRect(r, h / 2, h / 2, p);
            if (ring != 0) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * s); p.setColor(ring); r.inset(0.75f * s, 0.75f * s); c.drawRoundRect(r, h / 2, h / 2, p); }
            icon(c, VDN, b / 2, y, 24 * s, zone == 1 ? a(color, 0.55f) : color, p);
            icon(c, VUP, w - b / 2, y, 24 * s, zone == 3 ? a(color, 0.55f) : color, p);
            float x0 = b, x1 = w - b, f = Math.max(0, Math.min(1, v));
            p.reset(); p.setAntiAlias(true);
            p.setColor(a(color, 0.26f));
            r.set(x0, y - 3 * s, x1, y + 3 * s);
            c.drawRoundRect(r, 3 * s, 3 * s, p);
            if (v < 0) return;
            p.setColor(color);
            r.right = x0 + (x1 - x0) * f;
            if (f > 0.02f) c.drawRoundRect(r, 3 * s, 3 * s, p);
            c.drawCircle(x0 + (x1 - x0) * f, y, (held ? 10 : 8) * s, p);
        }

        private final Runnable again = new Runnable() { public void run() { if (zone == 1 || zone == 3) { cb.step(zone == 1 ? -1 : 1); postDelayed(this, 180); } } };

        @Override public boolean onTouchEvent(MotionEvent e) {
            float w = getWidth(), b = 52 * s, x = e.getX();
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) {
                getParent().requestDisallowInterceptTouchEvent(true);
                zone = x < b - 6 * s ? 1 : x > w - b + 6 * s ? 3 : v >= 0 ? 2 : 0;
                if (zone == 1 || zone == 3) { cb.step(zone == 1 ? -1 : 1); postDelayed(again, 500); }
            }
            if (zone == 2 && (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE)) {
                held = true;
                v = Math.max(0, Math.min(1, (x - b) / (w - 2 * b)));
                setAt = SystemClock.uptimeMillis();
                cb.set(v);
            }
            if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { zone = 0; held = false; removeCallbacks(again); }
            invalidate();
            return true;
        }
    }

    /** Órbita: el volumen en el arco de abajo de la carátula. Se arrasta con el dedo. */
    static final class Arc extends View {
        private final float s;
        private final int ink, knobRing;
        private int fill;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private float v = -1;
        private boolean on;
        private long setAt;
        Vol cb;

        Arc(Context c, float s, int ink, int fill, int knobRing) { super(c); this.s = s; this.ink = ink; this.fill = fill; this.knobRing = knobRing; }

        void set(float f) { if (SystemClock.uptimeMillis() - setAt < 700) return; if (f != v) { v = f; invalidate(); } }
        void fill(int c) { if (c != fill) { fill = c; invalidate(); } }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), cx = w / 2, cy = w / 2, R = w / 2 - 40 * s, T = w / 2 - 18 * s;
            p.reset(); p.setAntiAlias(true); p.setStyle(Paint.Style.STROKE);
            p.setColor(a(ink, 0.5f)); p.setStrokeWidth(2 * s);
            int n = 36;
            for (int i = 0; i <= n; i++) {
                double g = Math.PI * i / n;
                float q = (float) Math.cos(g), z = (float) Math.sin(g);
                c.drawLine(cx - q * (T - 4.5f * s), cy + z * (T - 4.5f * s), cx - q * (T + 4.5f * s), cy + z * (T + 4.5f * s), p);
            }
            p.setStrokeCap(Paint.Cap.ROUND); p.setStrokeWidth(12 * s); p.setColor(a(ink, 0.16f));
            r.set(cx - R, cy - R, cx + R, cy + R);
            c.drawArc(r, 180, -180, false, p);
            if (v < 0) return;
            p.setColor(fill);
            if (v > 0.005f) c.drawArc(r, 180, -180 * v, false, p);
            double g = Math.PI * v;
            float x = cx - R * (float) Math.cos(g), y = cy + R * (float) Math.sin(g);
            p.setStyle(Paint.Style.FILL);
            if (knobRing != 0) { p.setColor(knobRing); c.drawCircle(x, y, 16.5f * s, p); }
            p.setColor(0xFFFFFFFF); c.drawCircle(x, y, 15 * s, p);
            p.setColor(fill); c.drawCircle(x, y, 6 * s, p);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            float w = getWidth(), x = e.getX() - w / 2, y = e.getY() - w / 2, d = (float) Math.hypot(x, y), R = w / 2 - 40 * s;
            int a = e.getActionMasked();
            if (a == MotionEvent.ACTION_DOWN) { on = v >= 0 && y > -22 * s && Math.abs(d - R) < 46 * s; if (!on) return false; getParent().requestDisallowInterceptTouchEvent(true); }
            if (!on) return false;
            if (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE) {
                v = y <= 0 ? (x < 0 ? 0 : 1) : (float) (Math.atan2(y, -x) / Math.PI);
                setAt = SystemClock.uptimeMillis();
                cb.set(v);
                invalidate();
            } else on = false;
            return true;
        }
    }

    // ───────────────────────── disco de vinilo ─────────────────────────

    static final class Disc extends View {
        private final float s;
        private Bitmap plate;
        private final Cover label;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private boolean playing;
        private final boolean light;
        private float ang;
        private long last;

        Disc(Context c, float s, boolean light) { super(c); this.s = s; this.light = light; label = new Cover(c, 0); }

        void set(Bitmap b, Skins.Pal q) { label.set(b, q); invalidate(); }
        void playing(boolean on) { if (on != playing) { playing = on; last = 0; invalidate(); } }

        private void make(int w) {
            plate = Bitmap.createBitmap(w, w, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(plate);
            Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
            float R = w / 2f - 1;
            q.setColor(0xFF17171A);
            c.drawCircle(w / 2f, w / 2f, R, q);
            q.setStyle(Paint.Style.STROKE);
            q.setStrokeWidth(Math.max(0.8f, 1.1f * s));
            for (float a = R * 0.37f; a < R - s; a += 3.2f * s) { q.setColor(((int) (a / s)) % 23 < 3 ? 0xFF0E0E10 : 0xFF27272C); c.drawCircle(w / 2f, w / 2f, a, q); }
            q.setStyle(Paint.Style.FILL);
            q.setShader(new SweepGradient(w / 2f, w / 2f, new int[]{0x00FFFFFF, 0x00FFFFFF, 0x33FFFFFF, 0x00FFFFFF, 0x00FFFFFF, 0x29FFFFFF, 0x00FFFFFF, 0x00FFFFFF},
                new float[]{0, 0.06f, 0.13f, 0.20f, 0.52f, 0.63f, 0.72f, 1}));
            c.drawCircle(w / 2f, w / 2f, R, q);
            if (!light) { q.setShader(null); q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(1.5f * s); q.setColor(0x38FFFFFF); c.drawCircle(w / 2f, w / 2f, R - s, q); }
        }

        @Override protected void onDraw(Canvas c) {
            int w = getWidth();
            if (w <= 0) return;
            if (plate == null || plate.getWidth() != w) try { make(w); } catch (Throwable e) { return; }
            c.drawBitmap(plate, 0, 0, p);
            long now = SystemClock.uptimeMillis();
            if (playing) { if (last > 0) ang = (ang + Math.min(200, now - last) * 360f / 9000f) % 360; last = now; }
            float l = w * 0.36f, o = (w - l) / 2;
            c.save();
            c.rotate(ang, w / 2f, w / 2f);
            c.translate(o, o);
            label.rad = l / 2;
            label.layout(0, 0, (int) l, (int) l);
            label.draw(c);
            c.restore();
            p.setColor(0x59000000); c.drawCircle(w / 2f, w / 2f, 9 * s, p);
            p.setColor(0xFFEFEAF2); c.drawCircle(w / 2f, w / 2f, 6.5f * s, p);
            if ((playing || label.at != 0) && isShown()) postInvalidateDelayed(FRAME);
        }

        @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); plate = null; }
    }

    /** Sombra suave debajo de una tarjeta (una sola imagen estirada, sin capas). */
    static void shadow(Canvas c, Paint p, RectF r, float rad, float blur, int color) {
        int w = Math.round(r.width()), h = Math.round(r.height());
        if (w <= 0 || h <= 0 || blur < 1) return;
        // se difumina una sola vez, en chico, y se estira: queda suave y cuesta casi nada en cada cuadro
        float k = Math.min(1, 8f / blur), pad = blur * 1.4f;
        String key = w + "x" + h + "/" + Math.round(rad) + "/" + Math.round(blur) + "/" + color;
        Bitmap b;
        synchronized (SHADOWS) { b = SHADOWS.get(key); }
        if (b == null) {
            try {
                b = Bitmap.createBitmap(Math.max(1, Math.round((w + 2 * pad) * k)), Math.max(1, Math.round((h + 2 * pad) * k)), Bitmap.Config.ARGB_8888);
                Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
                q.setColor(color);
                q.setMaskFilter(new android.graphics.BlurMaskFilter(Math.max(0.5f, blur * 0.85f * k), android.graphics.BlurMaskFilter.Blur.NORMAL));
                new Canvas(b).drawRoundRect(new RectF(pad * k, pad * k, (pad + w) * k, (pad + h) * k), rad * k, rad * k, q);
            } catch (Throwable e) { return; }
            synchronized (SHADOWS) { SHADOWS.put(key, b); }
        }
        p.reset();
        p.setAntiAlias(true);
        p.setFilterBitmap(true);
        c.drawBitmap(b, null, new RectF(r.left - pad, r.top - pad, r.right + pad, r.bottom + pad), p);
    }

    private static final java.util.LinkedHashMap<String, Bitmap> SHADOWS = new java.util.LinkedHashMap<String, Bitmap>(16, 0.75f, true) {
        @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, Bitmap> e) { return size() > 16; }
    };
}
