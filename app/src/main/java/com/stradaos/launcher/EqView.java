package com.stradaos.launcher;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.view.View;

import java.util.ArrayList;
import java.util.List;

/**
 * 2.64: la pantalla del ecualizador (Simple, Avanzado y Efectos). Se dibuja entera en un solo lienzo: cada control anota su
 * zona al dibujarse y el toque busca ahí. El sonido lo hace {@link Eq}. 1024 x 600 en horizontal, 720 x 960 en vertical.
 */
final class EqView extends View {

    interface Host { void close(); void factory(); boolean board(int source); void profiles(EqView v); void hint(String es); }

    static final int SIMPLE = 0, ADV = 1, FX = 2;

    private final Host host;
    private final boolean light, vertical;
    private final float s, W, H;
    private int tab = ADV, src, sel = 2;
    private final int bg, ink, sub, card, line, dots, red, pink, grey, on, onT;
    private final Typeface mono, pixel;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path path = new Path();

    private static final class Hit { RectF r; Runnable tap; Slide drag; boolean vert; }
    private interface Slide { void on(float f); }
    private final List<Hit> hits = new ArrayList<Hit>();
    private Hit held;
    private float downX, downY;

    private final List<Eq.Curve> past = new ArrayList<Eq.Curve>(), fut = new ArrayList<Eq.Curve>();
    private boolean kept;

    EqView(Context c, Host h, boolean light, int w, int hh) {
        super(c);
        host = h;
        this.light = light;
        vertical = hh >= w * 1.05f;
        s = vertical ? Math.min(w / 720f, hh / 820f) : Math.min(w / 1024f, hh / 600f);
        W = w / s; H = hh / s;
        bg = light ? 0xFFD9DAD9 : 0xFF131416; ink = light ? 0xFF0B0B0C : 0xFFF2F2F0; sub = light ? 0xFF4C4D50 : 0xFFB9B9B6; card = light ? 0xFFECEDED : 0xFF222326;
        line = light ? 0xFF9B9C9E : 0xFF55565A; dots = light ? 0xFFB9BABC : 0xFF4C4D52; red = light ? 0xFFD4260F : 0xFFFF4A2E; pink = light ? 0x42D4260F : 0x57FF4A2E;
        grey = light ? 0xFFA6A7A9 : 0xFF77787D; on = ink; onT = light ? 0xFFF4F4F3 : 0xFF131416;
        mono = PlayerKit.font(c, "dmmono");
        pixel = PlayerKit.font(c, "doto");
        Eq.load(c);
        src = Eq.source;
        setBackgroundColor(bg);
    }

    void tab(int t) { tab = t; invalidate(); }
    void source(int k) { if (k == src) return; src = k; past.clear(); fut.clear(); invalidate(); }
    int source() { return src; }

    private Eq.Curve cur() { return Eq.cur(src); }

    private void changed() { Eq.save(); if (src == Eq.source) Eq.apply(); invalidate(); }

    /** Guarda cómo estaba para «Deshacer» (un solo paso por cada vez que se arrastra). */
    private void keep() {
        if (kept && held != null) return;
        kept = true;
        past.add(cur().copy());
        if (past.size() > 30) past.remove(0);
        fut.clear();
    }

    void use(Eq.Curve c) { if (c == null) return; kept = false; keep(); Eq.curves[src][Eq.ab[src]] = c.copy(); changed(); }

    private void edited() { cur().name = Eq.CUSTOM; changed(); }

    private void back(List<Eq.Curve> a, List<Eq.Curve> b) {
        if (a.isEmpty()) return;
        b.add(cur().copy());
        Eq.curves[src][Eq.ab[src]] = a.remove(a.size() - 1);
        changed();
    }

    // ───────────────────────── dibujo ─────────────────────────

    private static String t(String es) { return I18n.t(es); }

    private void hit(float x, float y, float w, float h, Runnable tap, Slide drag, boolean vert) {
        Hit k = new Hit();
        k.r = new RectF(x * s, y * s, (x + w) * s, (y + h) * s);
        k.tap = tap; k.drag = drag; k.vert = vert;
        hits.add(k);
    }

    private void box(Canvas c, float x, float y, float w, float h, float rad, int fill, int edge) {
        r.set(x * s, y * s, (x + w) * s, (y + h) * s);
        p.reset(); p.setAntiAlias(true);
        if (fill != 0) { p.setColor(fill); c.drawRoundRect(r, rad * s, rad * s, p); }
        if (edge != 0) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * s); p.setColor(edge); r.inset(0.75f * s, 0.75f * s); c.drawRoundRect(r, rad * s, rad * s, p); }
    }

    /** align: -1 izquierda (x = borde), 0 centro, 1 derecha. y = mitad del renglón. Se achica hasta 65 % antes de cortarse. */
    private float text(Canvas c, String t, float x, float y, float max, float size, int color, Typeface f, int align) {
        tp.setTypeface(f); tp.setColor(color); tp.setTextSize(size * s); tp.setTextAlign(Paint.Align.LEFT);
        tp.setFakeBoldText(false);
        float w = tp.measureText(t);
        // la letra no se achica justo en proporción (Android redondea cada letra): se baja hasta que quepa
        float z = size;
        while (w > max * s && z > size * 0.65f) { z = Math.max(size * 0.65f, Math.min(z * 0.98f, z * max * s / w)); tp.setTextSize(z * s); w = tp.measureText(t); }
        if (w > max * s + 1) { t = TextUtils.ellipsize(t, tp, max * s, TextUtils.TruncateAt.END).toString(); w = tp.measureText(t); }
        float px = x * s - (align == 0 ? w / 2 : align > 0 ? w : 0);
        c.drawText(t, px, y * s - (tp.ascent() + tp.descent()) / 2, tp);
        return w / s;
    }

    /** Texto en varios renglones; devuelve el alto. */
    private float para(Canvas c, String t, float x, float y, float w, float size, int color) {
        tp.setTypeface(mono); tp.setColor(color); tp.setTextSize(size * s); tp.setTextAlign(Paint.Align.LEFT);
        android.text.StaticLayout l = new android.text.StaticLayout(t, tp, Math.round(w * s), android.text.Layout.Alignment.ALIGN_NORMAL, 1.1f, 0, false);
        c.save(); c.translate(x * s, y * s); l.draw(c); c.restore();
        return l.getHeight() / s;
    }

    private void button(Canvas c, String t, float x, float y, float w, float h, float size, boolean sel, Runnable tap) {
        box(c, x, y, w, h, h / 2, sel ? on : 0, sel ? 0 : line);
        text(c, t, x + w / 2, y + h / 2, w - 20, size, sel ? onT : ink, mono, 0);
        hit(x, y, w, h, tap, null, false);
    }

    private void ic(Canvas c, String d, float cx, float cy, float size, int color) { PlayerKit.icon(c, d, cx * s, cy * s, size * s, color, p); }

    static String db(float g) {
        float v = Math.round(g * 10) / 10f;
        return (v > 0 ? "+" : v < 0 ? "\u2212" : "") + I18n.decimal(Math.abs(v), 1);
    }
    private static String hz(float f) { return f >= 1000 ? I18n.decimal(Math.round(f / 100) / 10f, f < 10000 && Math.round(f / 100) % 10 != 0 ? 1 : 0) + " kHz" : Math.round(f) + " Hz"; }
    private static String shortHz(float f) { return f >= 1000 ? I18n.decimal(Math.round(f / 100) / 10f, Math.round(f / 100) % 10 != 0 ? 1 : 0) + "K" : String.valueOf(Math.round(f)); }

    @Override protected void onDraw(Canvas c) {
        hits.clear();
        try { if (vertical) drawV(c); else drawH(c); } catch (Throwable e) { Guard.log("Ecualizador, dibujo: " + e); }
    }

    private void title(Canvas c, float x, float y, float max, float size) {
        ic(c, PlayerKit.BACK, x + 26, y, 28, ink);
        hit(x, y - 26, 52, 52, new Runnable() { public void run() { host.close(); } }, null, false);
        text(c, t("Ecualizador").toUpperCase(I18n.loc), x + 60, y, max - 60, size, ink, pixel, -1);
    }

    private void power(Canvas c, float x, float y) {
        box(c, x, y, 52, 52, 26, Eq.on ? red : 0, Eq.on ? 0 : line);
        ic(c, PlayerKit.POWER, x + 26, y + 26, 24, Eq.on ? (light ? 0xFFFFFFFF : 0xFF131416) : ink);
        hit(x, y, 52, 52, new Runnable() { public void run() {
            Eq.on = !Eq.on;
            Eq.save();
            Eq.applyNow();
            invalidate();
            if (Eq.blocked()) host.hint("Esta pantalla no deja que otra app cambie el sonido. Usa su propio ecualizador.");
        } }, null, false);
    }

    private void tabs(Canvas c, float x, float y, float w, float gap) {
        String[] n = {"Simple", "Avanzado", "Efectos"};
        for (int i = 0; i < 3; i++) {
            final int k = i;
            button(c, t(n[i]).toUpperCase(I18n.loc), x + i * (w + gap), y, w, 52, 16, tab == i, new Runnable() { public void run() { tab(k); } });
        }
    }

    private void profile(Canvas c, float x, float y, float w) {
        text(c, t("Perfil"), x, y + 14, w - 26, 13, sub, mono, -1);
        float q = text(c, t(cur().name), x, y + 36, w - 28, 17, ink, mono, -1);
        ic(c, PlayerKit.CHEV, x + Math.min(w - 12, q + 16), y + 36, 18, ink);
        hit(x, y, w, 52, new Runnable() { public void run() { host.profiles(EqView.this); } }, null, false);
    }

    private void sources(Canvas c, float x, float y, float[] w, float gap) {
        for (int i = 0; i < 3; i++) {
            final int k = i;
            box(c, x, y, w[i], 52, 26, src == i ? card : 0, src == i ? ink : line);
            text(c, t(Eq.SOURCES[i]), x + w[i] / 2, y + 26, w[i] - 24, 15, ink, mono, 0);
            hit(x, y, w[i], 52, new Runnable() { public void run() { source(k); } }, null, false);
            x += w[i] + gap;
        }
    }

    /** A/B, deshacer, rehacer y restablecer, pegados a la derecha. Ancho: 354. */
    private void tools(Canvas c, float right, float y) {
        float x = right - 354;
        box(c, x, y, 76, 52, 26, 0, line);
        text(c, Eq.ab[src] == 0 ? "A" : "B", x + 24, y + 26, 20, 19, red, mono, 0);
        text(c, "A/B", x + 50, y + 26, 34, 13, ink, mono, 0);
        hit(x, y, 76, 52, new Runnable() { public void run() { Eq.ab[src] ^= 1; past.clear(); fut.clear(); changed(); } }, null, false);
        x += 84;
        for (int i = 0; i < 2; i++) {
            final List<Eq.Curve> a = i == 0 ? past : fut, b = i == 0 ? fut : past;
            box(c, x, y, 58, 52, 26, 0, a.isEmpty() ? PlayerKit.a(line, 0.5f) : line);
            ic(c, i == 0 ? PlayerKit.UNDO : PlayerKit.REDO, x + 29, y + 26, 24, a.isEmpty() ? PlayerKit.a(ink, 0.4f) : ink);
            hit(x, y, 58, 52, new Runnable() { public void run() { back(a, b); } }, null, false);
            x += 66;
        }
        box(c, x, y, 138, 52, 18, red, 0);
        text(c, t("Restablecer").toUpperCase(I18n.loc), x + 69, y + 26, 118, 15, light ? 0xFFFFFFFF : 0xFF131416, mono, 0);
        hit(x, y, 138, 52, new Runnable() { public void run() { use(Eq.preset(Eq.FLAT)); } }, null, false);
    }

    private void drawH(Canvas c) {
        float right = W - 24;
        title(c, 20, 44, right - 52 - 8 - 358 - 20 - 20, 44);
        tabs(c, right - 52 - 8 - 358, 18, 114, 8);
        power(c, right - 52, 18);
        float free = right - 354 - 16 - 24 - 146;
        float[] w = {Math.min(112, free * 0.31f), Math.min(124, free * 0.33f), Math.min(140, free * 0.36f - 16)};
        profile(c, 24, 88, 146);
        sources(c, 24 + 146, 88, w, 8);
        tools(c, right, 88);
        float y = 158, h = H - y - 18, x = 24, cw = right - 24;
        int sv = dimmed(c);
        if (tab == SIMPLE) {
            float bw = Math.min(160, cw * 0.145f);
            simple(c, x, y + 4, bw, h - 4 - 34 - 10 - 30, 18);
            float px = x + bw * 3 + 36 + 44, pw = right - px;
            text(c, t("Ajustes listos"), px, y + 12, pw, 17, ink, mono, -1);
            presets(c, px, y + 42, pw, 3, Math.min(64, (h - 42 - 60 - 36) / 4), 12);
            where(c, px, y + h - 46, pw, 46);
        } else if (tab == ADV) {
            float pw = 276, gw = cw - pw - 24, ch = Math.max(110, h - 294);
            curve(c, x, y, gw, ch);
            bands(c, x, y + ch + 16, gw, h - ch - 16);
            box(c, right - pw, y, pw, h, 26, 0, line);
            band(c, right - pw + 20, y + 20, pw - 40, h - 40);
        } else effects(c, x, y, cw, h, 4, 14);
        if (sv >= 0) c.restoreToCount(sv);
    }

    private void drawV(Canvas c) {
        float x = 24, w = W - 48, right = W - 24;
        title(c, 16, 48, right - 52 - 16 - 16, 52);
        power(c, right - 52, 22);
        tabs(c, x, 96, (w - 18) / 3, 9);
        profile(c, x, 166, 180);
        float f = w - 188;
        sources(c, x + 188, 166, new float[]{f * 0.3f, f * 0.33f - 8, f * 0.37f - 8}, 8);
        float y = 236, h = H - 104 - y;
        int sv = dimmed(c);
        if (tab == SIMPLE) {
            float ph = Math.min(64, (h * 0.42f - 36) / 4), sh = h - (ph * 4 + 36) - 34 - 10 - 30 - 28;
            simple(c, x, y, (w - 36) / 3, sh, 18);
            presets(c, x, y + h - (ph * 4 + 36), w, 3, ph, 12);
        } else if (tab == ADV) {
            float ch = Math.min(240, h * 0.3f), bt = 74;
            curve(c, x, y, w, ch);
            bands(c, x, y + ch + 18, w, h - ch - 18 - bt - 16);
            float half = (w - 16) / 2;
            freq(c, x, y + h - bt, half);
            width(c, x + half + 16, y + h - bt, half);
        } else effects(c, x, y, w, h, 2, 14);
        if (sv >= 0) c.restoreToCount(sv);
        where(c, x, H - 84, w - 354 - 14, 60);
        tools(c, right, H - 76);
    }

    /** Apagado: los controles se ven tenues (pero se pueden preparar). */
    private int dimmed(Canvas c) { return Eq.on ? -1 : c.saveLayerAlpha(new RectF(0, (vertical ? 232 : 154) * s, getWidth(), (vertical ? H - 92 : H) * s), 120, Canvas.ALL_SAVE_FLAG); }

    // ── la curva ──

    private float lx(double f, float w) { return (float) (Math.log10(f / 20) / 3 * w); }

    private void curve(Canvas c, float x, float y, float w, float h) {
        box(c, x, y, w, h, 26, card, 0);
        p.reset(); p.setAntiAlias(true); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(Math.max(1, s)); p.setColor(PlayerKit.a(line, 0.45f));
        for (float f : new float[]{50, 100, 500, 1000, 5000, 10000}) { float q = (x + lx(f, w)) * s; c.drawLine(q, y * s, q, (y + h) * s, p); }
        p.setColor(PlayerKit.a(line, 0.8f));
        c.drawLine(x * s, (y + h / 2) * s, (x + w) * s, (y + h / 2) * s, p);
        Eq.Curve k = cur();
        path.reset();
        int n = 120;
        for (int i = 0; i <= n; i++) {
            float q = (x + w * i / n) * s, z = gy(k.at(20 * Math.pow(1000, i / (double) n)), y, h) * s;
            if (i == 0) path.moveTo(q, z); else path.lineTo(q, z);
        }
        p.setColor(ink); p.setStrokeWidth(2.5f * s); p.setStrokeJoin(Paint.Join.ROUND);
        c.drawPath(path, p);
        path.lineTo((x + w) * s, (y + h / 2) * s); path.lineTo(x * s, (y + h / 2) * s); path.close();
        p.setStyle(Paint.Style.FILL); p.setColor(PlayerKit.a(ink, 0.1f));
        c.drawPath(path, p);
        for (int i = 0; i < Eq.N; i++) {
            float q = x + lx(k.f[i], w), z = gy(k.at(k.f[i]), y, h);
            p.setColor(card); c.drawCircle(q * s, z * s, 10 * s, p);
            p.setColor(i == sel ? red : ink); c.drawCircle(q * s, z * s, 7 * s, p);
        }
        final float fx = x, fw = w;
        hit(x, y, w, h, new Runnable() { public void run() {       // tocar la curva elige la banda más cercana
            int best = 0;
            for (int i = 1; i < Eq.N; i++) if (Math.abs(fx + lx(cur().f[i], fw) - downX / s) < Math.abs(fx + lx(cur().f[best], fw) - downX / s)) best = i;
            sel = best; invalidate();
        } }, null, false);
    }

    private static float gy(float g, float y, float h) { return y + h / 2 - Math.max(-Eq.MAX, Math.min(Eq.MAX, g)) / Eq.MAX * (h / 2 - 14); }

    private void slider(Canvas c, float x, float y, float w, float h, float v, int back, int edge, int seg, int knob, float segW, float kw, float kh, Slide d) {
        box(c, x, y, w, h, Math.min(w / 2, 30), back, edge);
        float cx = x + w / 2, top = y + h * 0.08f, run = h * 0.84f;
        p.reset(); p.setAntiAlias(true); p.setColor(dots);
        for (int i = 0; i < 5; i++) c.drawCircle(cx * s, (top + run * i / 4) * s, 5 * s, p);
        float ky = top + run * (0.5f - v / (2 * Eq.MAX)), mid = top + run / 2;
        if (Math.abs(ky - mid) > 1) { p.setColor(seg); r.set((cx - segW / 2) * s, Math.min(ky, mid) * s, (cx + segW / 2) * s, Math.max(ky, mid) * s); float q = Math.min(10 * s, r.height() / 2); c.drawRoundRect(r, q, q, p); }
        p.setColor(knob);
        r.set((cx - kw / 2) * s, (ky - kh / 2) * s, (cx + kw / 2) * s, (ky + kh / 2) * s);
        c.drawRoundRect(r, kh / 2 * s, kh / 2 * s, p);
        hit(x - 6, top, w + 12, run, null, d, true);
    }

    private static float snap(float f) { float v = Math.round((1 - 2 * f) * Eq.MAX * 2) / 2f; return Math.abs(v) < 0.6f ? 0 : v; }

    private void bands(Canvas c, float x, float y, float w, float h) {
        float cell = w / Eq.N, bw = Math.min(50, cell * 0.66f);
        Eq.Curve k = cur();
        for (int i = 0; i < Eq.N; i++) {
            final int n = i;
            boolean me = i == sel;
            float cx = x + cell * (i + 0.5f);
            text(c, db(k.g[i]), cx, y + 9, cell - 4, 14, me ? red : ink, mono, 0);
            slider(c, cx - bw / 2, y + 24, bw, h - 50, k.g[i], me ? card : 0, me ? 0 : line, me ? pink : grey, me ? red : ink, 28, 30, 30, new Slide() { public void on(float f) {
                sel = n; keep(); cur().g[n] = snap(f); edited();
            } });
            text(c, shortHz(k.f[i]), cx, y + h - 10, cell - 2, 15, me ? red : ink, mono, 0);
        }
    }

    private void hbar(Canvas c, float x, float y, float w, float h, float f, boolean live, Slide d) {
        box(c, x, y, w, h, h / 2, card, 0);
        float q = Math.max(0, Math.min(1, f)) * w;
        c.save();
        c.clipRect(x * s, y * s, (x + q) * s, (y + h) * s);
        if (live) box(c, x, y, w, h, h / 2, pink, 0);
        c.restore();
        p.reset(); p.setAntiAlias(true); p.setColor(live ? red : grey);
        float kx = x + Math.max(8, Math.min(w - 8, q)), in = q < 14 || q > w - 14 ? h * 0.2f : 0;
        r.set((kx - 2) * s, (y + in) * s, (kx + 2) * s, (y + h - in) * s);
        c.drawRoundRect(r, 2 * s, 2 * s, p);
        hit(x, y, w, h, null, d, false);
    }

    private void freq(Canvas c, float x, float y, float w) {
        text(c, "F " + hz(cur().f[sel]), x, y + 11, w, 18, ink, mono, -1);
        hbar(c, x, y + 26, w, 48, (float) (Math.log10(cur().f[sel] / 20) / 3), true, new Slide() { public void on(float f) {
            keep();
            // no se cruza con sus vecinas
            float lo = sel > 0 ? cur().f[sel - 1] * 1.06f : 20, hi = sel < Eq.N - 1 ? cur().f[sel + 1] / 1.06f : 20000;
            cur().f[sel] = Math.max(lo, Math.min(hi, (float) (20 * Math.pow(1000, f)))); edited();
        } });
    }

    private void width(Canvas c, float x, float y, float w) {
        text(c, "Q " + I18n.decimal(cur().q[sel], 1), x, y + 11, w, 18, ink, mono, -1);
        hbar(c, x, y + 26, w, 48, (float) ((Math.log(cur().q[sel]) / Math.log(2) + 2) / 5), true, new Slide() { public void on(float f) {
            keep(); cur().q[sel] = (float) Math.max(0.25, Math.min(8, Math.pow(2, f * 5 - 2))); edited();
        } });
    }

    /** Panel de la derecha: la banda elegida. */
    private void band(Canvas c, float x, float y, float w, float h) {
        text(c, t("Banda elegida"), x, y + 9, w, 15, sub, mono, -1);
        text(c, hz(cur().f[sel]), x, y + 50, w, 50, ink, pixel, -1);
        text(c, db(cur().g[sel]) + " dB", x, y + 92, w, 22, red, mono, -1);
        float half = (w - 12) / 2, by = y + Math.max(130, (h - 74) * 0.52f);
        freq(c, x, by, half);
        width(c, x + half + 12, by, half);
        where(c, x, by + 74 + 16, w, y + h - by - 90);
    }

    /** Sobre qué sonido actúa; si el Bluetooth suena por la placa, el botón para abrir el de la pantalla. */
    private void where(Canvas c, float x, float y, float w, float h) {
        if (src == Eq.BT && host.board(src) || Eq.blocked()) {
            String m = t(Eq.blocked() ? "Esta pantalla no deja cambiar el sonido: usa su ecualizador." : "Este Bluetooth suena por la placa: usa el ecualizador de la pantalla.");
            float bw = 104;
            if (w >= 330 || h < 100) {
                float z = 14, th = para2(m, w - bw - 12, z);
                while (th > h + 4 && z > 10) { z -= 1; th = para2(m, w - bw - 12, z); }
                para(c, m, x, y + Math.max(0, (h - th) / 2), w - bw - 12, z, ink);
                button(c, t("Abrirlo"), x + w - bw, y + (h - 46) / 2, bw, 46, 15, false, new Runnable() { public void run() { host.factory(); } });
            } else {
                float th = para(c, m, x, y, w, 14, ink);
                button(c, t("Abrirlo"), x, y + Math.min(h - 46, th + 8), bw, 46, 15, false, new Runnable() { public void run() { host.factory(); } });
            }
            return;
        }
        ic(c, PlayerKit.OK, x + 9, y + h / 2, 18, sub);
        String m = t("Actúa sobre el sonido de Android");
        float th = para2(m, w - 28, 15);
        para(c, m, x + 28, y + (h - th) / 2, w - 28, 15, sub);
    }

    private float para2(String t, float w, float size) {
        tp.setTypeface(mono); tp.setTextSize(size * s);
        return new android.text.StaticLayout(t, tp, Math.round(Math.max(20, w) * s), android.text.Layout.Alignment.ALIGN_NORMAL, 1.1f, 0, false).getHeight() / s;
    }

    // ── simple ──

    private static final int[][] TRI = {{0, 4}, {4, 7}, {7, 10}};
    private static final String[] TRI_N = {"Graves", "Medios", "Agudos"};

    private void simple(Canvas c, float x, float y, float w, float h, float gap) {
        for (int i = 0; i < 3; i++) {
            final int a = TRI[i][0], b = TRI[i][1];
            float v = 0, cx = x + w / 2;
            for (int k = a; k < b; k++) v += cur().g[k];
            v /= b - a;
            text(c, db(v), cx, y + 16, w, 34, ink, pixel, 0);
            slider(c, x, y + 44, w, h, v, card, 0, pink, red, 64, 64, 38, new Slide() { public void on(float f) {
                keep();
                float want = snap(f), now = 0;
                for (int k = a; k < b; k++) now += cur().g[k];
                now /= b - a;
                for (int k = a; k < b; k++) cur().g[k] = Math.max(-Eq.MAX, Math.min(Eq.MAX, cur().g[k] + want - now));
                edited();
            } });
            text(c, t(TRI_N[i]), cx, y + 44 + h + 18, w, 18, ink, mono, 0);
            x += w + gap;
        }
    }

    private void presets(Canvas c, float x, float y, float w, int cols, float h, float gap) {
        float bw = (w - gap * (cols - 1)) / cols;
        for (int i = 0; i < Eq.PRESETS.length; i++) {
            final String n = Eq.PRESETS[i];
            button(c, t(n), x + i % cols * (bw + gap), y + i / cols * (h + gap), bw, h, 16, n.equals(cur().name), new Runnable() { public void run() { use(Eq.preset(n)); } });
        }
    }

    // ── efectos ──

    private String fxVal(int i) {
        int v = Eq.fxV[i];
        if (!Eq.fxOn[i]) return t("Apagado").toUpperCase(I18n.loc);
        if (i == Eq.BAL) return v == 50 ? t("Centro").toUpperCase(I18n.loc) : I18n.t(v < 50 ? "Izquierda" : "Derecha") + " " + Math.abs(v - 50) * 2;
        if (i == Eq.PRE) return db((v - 50) / 50f * 12) + " dB";
        if (i == Eq.LIMIT) return db(-(100 - v) / 10f) + " dB";
        if (i == Eq.SPEED) return t("+{} pasos").replace("{}", String.valueOf(Math.round(v / 10f)));
        return v + " %";
    }

    private void effects(Canvas c, float x, float y, float w, float h, int cols, float gap) {
        int rows = 8 / cols;
        float bw = (w - gap * (cols - 1)) / cols, bh = Math.min(vertical ? 176 : 230, (h - gap * (rows - 1)) / rows);
        for (int i = 0; i < 8; i++) {
            final int k = i;
            final boolean ok = Eq.usable(i);
            float bx = x + i % cols * (bw + gap), by = y + i / cols * (bh + gap);
            boolean live = Eq.fxOn[i] && ok;
            box(c, bx, by, bw, bh, 26, 0, line);
            text(c, t(Eq.FX[i]), bx + 16, by + 26, bw - 32 - 62, 17, ok ? ink : PlayerKit.a(ink, 0.5f), mono, -1);
            String d = t(ok ? Eq.FX_D[i] : i == Eq.WIDE ? "Esta pantalla no lo permite" : "Necesita Android 9 o más nuevo");
            float dz = 14, room = bh - 46 - 84;
            // tarjeta baja (pantallas verticales): la explicación y el valor van en el mismo renglón
            boolean low = room < 34;
            if (low) text(c, d, bx + 16, by + bh - 76, bw - 32 - 12 - text(c, fxVal(i), bx + bw - 16, by + bh - 76, (bw - 32) * 0.45f, 16, live ? ink : sub, mono, 1), 13, sub, mono, -1);
            else {
                while (dz > 10.5f && para2(d, bw - 32, dz) > room) dz -= 0.5f;
                para(c, d, bx + 16, by + 49, bw - 32, dz, sub);
            }
            // interruptor
            box(c, bx + bw - 16 - 56, by + 12, 56, 32, 16, live ? red : grey, 0);
            p.reset(); p.setAntiAlias(true); p.setColor(0xFFFFFFFF);
            c.drawCircle((bx + bw - 16 - 56 + (live ? 40 : 16)) * s, (by + 28) * s, 12 * s, p);
            hit(bx + bw - 90, by, 90, 54, new Runnable() { public void run() {
                if (!ok) { host.hint(k == Eq.WIDE ? "Esta pantalla no lo permite" : "Necesita Android 9 o más nuevo"); return; }
                Eq.fxOn[k] = !Eq.fxOn[k]; fxChanged();
            } }, null, false);
            if (!low) text(c, fxVal(i), bx + 16, by + bh - 14 - 46 - 18, bw - 32, 18, live ? ink : sub, mono, -1);
            hbar(c, bx + 16, by + bh - 14 - 46, bw - 32, 46, Eq.fxV[i] / 100f, live, !ok ? null : new Slide() { public void on(float f) {
                int v = Math.round(f * 100);
                if (k == Eq.BAL || k == Eq.PRE) { if (Math.abs(v - 50) < 4) v = 50; }
                if (k == Eq.SPEED) v = Math.max(10, v / 10 * 10);
                Eq.fxV[k] = v; Eq.fxOn[k] = true; fxChanged();
            } });
        }
    }

    private void fxChanged() { Eq.save(); Eq.apply(); invalidate(); }

    // ───────────────────────── toques ─────────────────────────

    @Override public boolean onTouchEvent(MotionEvent e) {
        int a = e.getActionMasked();
        float x = e.getX(), y = e.getY();
        if (a == MotionEvent.ACTION_DOWN) {
            held = null; kept = false; downX = x; downY = y;
            for (int i = hits.size() - 1; i >= 0; i--) if (hits.get(i).r.contains(x, y)) { held = hits.get(i); break; }
            if (held == null) for (Hit k : hits) if (k.drag != null && k.vert && x >= k.r.left && x <= k.r.right && y > k.r.top - 24 * s && y < k.r.bottom + 24 * s) { held = k; break; }
        }
        if (held == null) return true;
        if (held.drag != null && (a == MotionEvent.ACTION_DOWN || a == MotionEvent.ACTION_MOVE)) {
            float f = held.vert ? (y - held.r.top) / held.r.height() : (x - held.r.left) / held.r.width();
            held.drag.on(Math.max(0, Math.min(1, f)));
        }
        if (a == MotionEvent.ACTION_UP) {
            Hit k = held;
            held = null;
            if (k.tap != null && Math.abs(x - downX) < 30 * s && Math.abs(y - downY) < 30 * s) k.tap.run();
            kept = false;
        }
        if (a == MotionEvent.ACTION_CANCEL) { held = null; kept = false; }
        return true;
    }
}
