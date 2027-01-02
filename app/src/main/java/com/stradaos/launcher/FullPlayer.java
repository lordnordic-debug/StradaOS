package com.stradaos.launcher;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.os.Build;
import android.text.Layout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.List;

/**
 * 2.64: el reproductor a pantalla completa. Se abre desde la carátula de cualquier tema de inicio (Main.fpOpen) y muestra la
 * misma pista que la tarjeta: no lee nada por su cuenta, todo se lo pide a {@link Host}. Los temas están en {@link Skins}.
 *
 * Lienzo: 1024 x 600 en horizontal y 720 x 960 en vertical (las medidas del diseño aprobado el 2 ene. 2027); lo que sobre
 * de ancho o de alto se reparte en cada tema. Todo en unidades del lienzo; {@code s} las pasa a píxeles.
 */
final class FullPlayer extends FrameLayout {

    interface Host {
        String title();
        String artist();
        String source();                 // ya traducida, como se muestra
        int sourceKind();                // 0 app o USB, 1 Bluetooth, 2 Android Auto / CarPlay
        Bitmap art();
        boolean playing();
        long pos();                      // -1 = no se sabe
        long dur();                      // -1 = no se sabe
        boolean session();               // la pista viene de una app con sesión multimedia: cola, adelantar, aleatorio, repetir
        void media(int which);           // -1 anterior, 0 play/pausa, 1 siguiente
        void seek(long ms);
        float vol();                     // 0..1; -1 = la pantalla no lo dice
        void volStep(int dir);
        void volSet(float f);
        void openEq();
        void openShop();
        void closing();                  // empieza a cerrarse: que el inicio vuelva a dibujarse
        void closed();
        void opened();
        void hint(String es);
        String clock();
        boolean light();
        int accent();
        boolean motion();                // fondos animados
        boolean online();                // carátulas de internet permitidas
        SongQueue songs();
    }

    private final Host host;
    final String skin;
    private final boolean light, vertical, still;
    private final float s, W, H;
    private final FrameLayout stage;
    private Skins.Pal pal;
    private String palOf = "";
    private Bitmap palArt;

    // lo que se actualiza
    private PlayerKit.Back back;
    private PlayerKit.Txt title, artist, pos, dur, nextT;
    private PlayerKit.Cover cover, sleeve, nextC;
    private PlayerKit.Disc disc;
    private PlayerKit.Seek seek;
    private PlayerKit.VolBar vol;
    private PlayerKit.Arc arc;
    private PlayerKit.Btn play, shuf, rep, prev, next;
    private Fan fan;
    private Chip src, clock;
    private LinearLayout inlineQueue;
    private int inlineRows;
    private float inlineRowH;
    private FrameLayout panel, scrim;
    private LinearLayout panelList;
    private boolean panelOpen;
    private final List<View> slide = new ArrayList<View>();
    private View pop;
    private float topX, topRight, topY;
    private final List<View> topRightViews = new ArrayList<View>();

    // colores del tema
    private int ink, chipBg, chipRing, dim, acc = 4, act, track, qBg, qInk, qLine;
    private boolean posRange, oneTime, remain;
    private String prevIc = PlayerKit.PREV, nextIc = PlayerKit.NEXT;

    /** Aleatorio y repetir: la app no dice en qué estado los tiene; se recuerda lo último que se pidió, por app. */
    private static final java.util.HashMap<String, int[]> MODES = new java.util.HashMap<String, int[]>();

    /** still = solo para una miniatura: sin animaciones ni cola. */
    FullPlayer(Context c, Host h, String skin, boolean light, int w, int hh, boolean still) {
        super(c);
        host = h;
        this.skin = Skins.known(skin) ? skin : Skins.STRADA;
        this.light = light;
        this.still = still;
        vertical = hh >= w * 1.05f;
        s = vertical ? w / 720f : Math.min(w / 1024f, hh / 600f);
        W = w / s;
        H = hh / s;
        setClickable(true);                 // lo de atrás no recibe toques
        stage = new FrameLayout(c);
        stage.setClipChildren(false);
        addView(stage, new LayoutParams(-1, -1));
        pal = Skins.palette(h.art(), h.accent());
        colors();
        if (Skins.ORBITA.equals(this.skin)) orbita();
        else if (Skins.VITRINA.equals(this.skin)) vitrina();
        else if (Skins.DIAGONAL.equals(this.skin)) diagonal();
        else if (Skins.BRASA.equals(this.skin)) brasa();
        else if (Skins.VINILO.equals(this.skin)) vinilo();
        else strada();
        if (!still) panel();
        song();
        tick();
    }

    // ───────────────────────── armado ─────────────────────────

    private void put(View v, float x, float y, float w, float h) { put(stage, v, x, y, w, h); }

    private void put(ViewGroup p, View v, float x, float y, float w, float h) {
        LayoutParams lp = new LayoutParams(Math.round(w * s), Math.round(h * s), Gravity.TOP | Gravity.LEFT);
        lp.leftMargin = Math.round(x * s);
        lp.topMargin = Math.round(y * s);
        p.addView(v, lp);
    }

    /** Pone la vista y la hace entrar subiendo un poco. */
    private void in(View v, float x, float y, float w, float h) { put(v, x, y, w, h); slide.add(v); }

    private void colors() {
        String k = skin;
        int q;
        if (Skins.ORBITA.equals(k)) { q = light ? 0xFF1B1724 : 0xFFFFFFFF; ink = q; chipBg = PlayerKit.a(q, 0.10f); track = light ? 0x571B1724 : 0x57FFFFFF; }
        else if (Skins.VITRINA.equals(k)) { ink = light ? 0xFF241A22 : 0xFFFFFFFF; chipBg = light ? 0xC2FFFFFF : 0x80221C22; chipRing = light ? 0x14241A22 : 0x3DFFFFFF; track = PlayerKit.a(ink, 0.28f); act = ink; }
        else if (Skins.DIAGONAL.equals(k)) { ink = light ? 0xFF17181D : 0xFFFFFFFF; chipBg = PlayerKit.a(ink, 0.10f); track = light ? 0xFFCDD2DC : 0xFF2B2F3A; }
        else if (Skins.BRASA.equals(k)) { ink = light ? 0xFF221A16 : 0xFFFFFFFF; chipBg = light ? 0xF2F4EEE9 : 0xB8140C0A; track = light ? 0xFFDFD5CE : 0xFF35302D; }
        else if (Skins.VINILO.equals(k)) { ink = light ? 0xFF26141A : 0xFFFFFFFF; chipBg = light ? 0xD1FFFFFF : 0x21FFFFFF; track = light ? 0x4D3C191E : 0x4DFFFFFF; }
        else { ink = light ? 0xFF17181D : 0xFFFFFFFF; chipBg = vertical ? (light ? 0xE6FFFFFF : 0xB80C0E14) : PlayerKit.a(ink, 0.12f); track = PlayerKit.a(ink, 0.24f); }
        dim = light ? 0xB817181D : 0xD1FFFFFF;
        acc = light ? 5 : 4;
        qBg = light ? 0xFFFFFFFF : 0xFF17171D;
        qInk = light ? 0xFF17181D : 0xFFFFFFFF;
        qLine = light ? 0x1F17181D : 0x24FFFFFF;
    }

    private int accent() { return act != 0 ? act : pal.get(acc); }

    private String t(String es) { return I18n.t(es); }

    private PlayerKit.Btn btn(String icon, float size, int bg, String desc, final Runnable r) {
        PlayerKit.Btn b = new PlayerKit.Btn(getContext(), s, icon, size, ink, bg, t(desc));
        b.setOnClickListener(new OnClickListener() { public void onClick(View v) { r.run(); } });
        return b;
    }

    private PlayerKit.Txt txt(float size, float min, int lines, int align, int grav, int color, Typeface f) {
        // el tamaño de letra de Apariencia también cuenta aquí, hasta donde quepa (Txt la achica si no)
        float k = Math.max(1, Math.min(1.2f, Main.FONT));
        return new PlayerKit.Txt(getContext(), s, size * k, min, lines,
            align == 0 ? Layout.Alignment.ALIGN_CENTER : align < 0 ? Layout.Alignment.ALIGN_NORMAL : Layout.Alignment.ALIGN_OPPOSITE, grav, color, f);
    }

    private PlayerKit.Btn media(final int which, String icon, float size, int bg) {
        return btn(icon, size, bg, which < 0 ? "Canción anterior" : which > 0 ? "Canción siguiente" : "Reproducir o pausar",
            new Runnable() { public void run() { host.media(which); soon(); } });
    }

    /** Los cinco botones de una fila, centrados en (cx, cy). box = lado de aleatorio, anterior, play; gap = separación. */
    private void row(float cx, float cy, float gap, float side, float pv, float pl, float icSide, float icPv, float icPl, int playBg, int playInk) {
        shuf = mode(true, icSide);
        rep = mode(false, icSide);
        prev = media(-1, prevIc, icPv, 0);
        next = media(1, nextIc, icPv, 0);
        play = media(0, PlayerKit.PLAY, icPl, playBg);
        play.color(playInk);
        float w = side * 2 + pv * 2 + pl + gap * 4, x = cx - w / 2;
        in(shuf, x, cy - side / 2, side, side); x += side + gap;
        in(prev, x, cy - pv / 2, pv, pv); x += pv + gap;
        in(play, x, cy - pl / 2, pl, pl); x += pl + gap;
        in(next, x, cy - pv / 2, pv, pv); x += pv + gap;
        in(rep, x, cy - side / 2, side, side);
    }

    private PlayerKit.Btn mode(final boolean shuffle, float ic) {
        return btn(shuffle ? PlayerKit.SHUF : PlayerKit.REP, ic, 0, shuffle ? "Aleatorio" : "Repetir", new Runnable() { public void run() { toggleMode(shuffle); } });
    }

    private PlayerKit.Seek seek(float thick, int barsN) {
        seek = new PlayerKit.Seek(getContext(), s, track, accent());
        seek.thick = thick;
        seek.bars = barsN;
        seek.cb = new PlayerKit.Drag() { public void on(float f, boolean done) {
            long d = host.dur();
            if (d <= 0) return;
            times(Math.round(f * (double) d), d);
            if (done) { host.seek(Math.round(f * (double) d)); soon(); }
        }};
        seek.no = new Runnable() { public void run() { host.hint(host.session() ? "Esta app de música no deja mover la canción desde afuera." : "Con esta fuente la canción solo se mueve desde el celular o su app."); } };
        seek.setContentDescription(t("Posición de la canción"));
        return seek;
    }

    private void timesRow(float x, float y, float w, float size, int color) {
        pos = txt(size, size, 1, -1, 0, color, PlayerKit.regular());
        dur = txt(size, size, 1, 1, 0, color, PlayerKit.regular());
        in(pos, x, y, w / 2, size * 1.5f);
        in(dur, x + w / 2, y, w / 2, size * 1.5f);
    }

    private PlayerKit.VolBar volBar(int bg, int ring, int color) {
        vol = new PlayerKit.VolBar(getContext(), s, color, bg, ring);
        vol.cb = volCb;
        vol.setContentDescription(t("Volumen"));
        return vol;
    }

    private final PlayerKit.Vol volCb = new PlayerKit.Vol() {
        public void step(int d) { host.volStep(d); postDelayed(volSoon, 120); postDelayed(volSoon, 450); }
        public void set(float f) { host.volSet(f); postDelayed(volSoon, 900); }
    };
    private final Runnable volSoon = new Runnable() { public void run() { volume(); } };

    /** Barra de arriba: volver, fuente y hora a la izquierda; volumen, cola, ecualizador y temas a la derecha. */
    private void top(float x, float y, float right, boolean withVol, boolean withQueue) {
        topX = x; topY = y; topRight = right;
        PlayerKit.Btn b = btn(PlayerKit.DOWN, 26, chipBg, "Volver a StradaOS", new Runnable() { public void run() { close(); } });
        b.ring = chipRing;
        put(b, x, y, 52, 52);
        src = new Chip(getContext(), 15, true);
        clock = new Chip(getContext(), 16, false);
        put(src, x + 64, y + 8, 60, 36);
        put(clock, x + 64, y + 8, 60, 36);
        float rx = right;
        PlayerKit.Btn k = btn(PlayerKit.SKIN, 24, chipBg, "Temas del reproductor", new Runnable() { public void run() { host.openShop(); } });
        PlayerKit.Btn e = btn(PlayerKit.EQ, 24, chipBg, "Ecualizador", new Runnable() { public void run() { host.openEq(); } });
        k.ring = e.ring = chipRing;
        rx -= 52; put(k, rx, y, 52, 52);
        rx -= 62; put(e, rx, y, 52, 52);
        if (withQueue) {
            PlayerKit.Btn q = btn(PlayerKit.QUEUE, 24, chipBg, "Ver la cola", new Runnable() { public void run() { queue(true); } });
            q.ring = chipRing;
            rx -= 62; put(q, rx, y, 52, 52);
        }
        if (withVol) { rx -= 186; put(volBar(chipBg, chipRing, ink), rx, y, 176, 52); }
        topRight = rx;
    }

    // ── 1 · Strada (gratis): la carátula de borde a borde y el fondo con su color ──

    private void strada() {
        back = new PlayerKit.Back(getContext(), s, light ? 7 : 6);
        put(back, 0, 0, W, H);
        cover = new PlayerKit.Cover(getContext(), 0);
        int playBg = light ? 0xFF17181D : 0xFFFFFFFF, playInk = light ? 0xFFFFFFFF : 0xFF14161B;
        if (vertical) {
            float ch = Math.max(380, H * 0.52f);
            put(cover, 0, 0, W, ch);
            pop = cover;
            top(24, 20, W - 24, true, true);
            float g = Math.min(30, (H - ch - 46 - 40 - 96 - 76) / 4), y = ch + Math.max(10, (H - ch - (100 + 34 + g + 96 + g + 76)) / 2);
            title = txt(46, 26, 2, 0, 1, ink, PlayerKit.medium()); in(title, 40, y, W - 80, 100); y += 100 + 6;
            artist = txt(24, 16, 1, 0, 0, PlayerKit.a(ink, 0.8f), PlayerKit.regular()); in(artist, 40, y, W - 80, 32); y += 30 + g;
            row(W / 2, y + 48, 26, 64, 76, 96, 26, 40, 44, playBg, playInk); y += 96 + g;
            in(seek(8, 0), 56, y, W - 112, 48);
            timesRow(56, y + 48, W - 112, 18, PlayerKit.a(ink, 0.85f));
            return;
        }
        float cw = 464 + (W - 1024) * 0.5f;
        put(cover, W - cw, 0, cw, H);
        pop = cover;
        top(24, 20, W - cw - 24, false, true);
        put(volBar(light ? 0xE6FFFFFF : 0xB80C0E14, 0, ink), W - 24 - 200, 20, 200, 52);
        float aw = W - cw - 96, w = Math.min(600, aw), x = 48 + (aw - w) / 2, y = 112 + Math.max(0, (H - 152 - 363) / 2);
        title = txt(40, 24, 2, 0, 1, ink, PlayerKit.medium()); in(title, x, y, w, 94); y += 94 + 8;
        artist = txt(21, 15, 1, 0, 0, PlayerKit.a(ink, 0.8f), PlayerKit.regular()); in(artist, x, y, w, 28); y += 28 + 30;
        row(x + w / 2, y + 48, 10, 64, 76, 96, 26, 40, 44, playBg, playInk); y += 96 + 30;
        in(seek(8, 0), x, y, w, 48);
        timesRow(x, y + 48, w, 16, PlayerKit.a(ink, 0.85f));
    }

    // ── 2 · Órbita ──

    private void orbita() {
        int base = light ? 0xFFF4F2F9 : 0xFF0D0B16;
        back = vertical ? new PlayerKit.Back(getContext(), s, base, new PlayerKit.Light(-160, 60, 640, 640, 2, 0.5f, PlayerKit.D1, 15), new PlayerKit.Light(260, H * 0.4f, 680, 680, 1, light ? 0.3f : 0.36f, PlayerKit.D2, 19))
            : new PlayerKit.Back(getContext(), s, base, new PlayerKit.Light(-180, H - 540, 640, 640, 2, 0.5f, PlayerKit.D1, 15), new PlayerKit.Light(W - 504, -220, 680, 680, 1, light ? 0.3f : 0.36f, PlayerKit.D2, 19));
        put(back, 0, 0, W, H);
        float D, dx, dy;
        float low = 32;                     // margen de abajo; en pantallas muy altas el conjunto se centra
        if (vertical) {
            D = Math.min(600, Math.min(W - 80, H * 0.53f)); dx = (W - D) / 2; dy = 24;
            float more = H - low - (dy + D + 8) - 92 - 36 - 84 - 30 - 92 - 170;
            if (more > 0) { dy += more * 0.45f; low += more * 0.55f; }
        }
        else { D = Math.min(W / 2 - 40, 452 + (H - 600) * 0.6f); dx = 40 + Math.max(0, (W / 2 - 20 - 40 - D) / 2); dy = 76 + Math.max(0, (H - 72 - 76 - D) / 2); }
        FrameLayout g = new FrameLayout(getContext());
        g.setClipChildren(false);
        put(g, dx, dy, D, D);
        pop = g;
        arc = new PlayerKit.Arc(getContext(), s, ink, accent(), light ? 0x471B1724 : 0);
        arc.cb = volCb;
        arc.setContentDescription(t("Arco de volumen"));
        put(g, arc, 0, 0, D, D);
        float a = D * 0.642f + 8, o = (D - a) / 2;
        cover = new PlayerKit.Cover(getContext(), a * s);
        cover.ring = light ? 0xFFFFFFFF : 0xEBFFFFFF; cover.ringW = 4 * s;
        View sh = new Shade(getContext(), light ? 0x59322850 : 0x8C000000);
        put(g, sh, o - 30, o - 10, a + 60, a + 60);
        put(g, cover, o, o, a, a);
        PlayerKit.Btn dn = btn(PlayerKit.VDN, 26, 0, "Bajar volumen", new Runnable() { public void run() { volCb.step(-1); } });
        PlayerKit.Btn up = btn(PlayerKit.VUP, 26, 0, "Subir volumen", new Runnable() { public void run() { volCb.step(1); } });
        float vy = D / 2 - 76;
        put(g, dn, 10, vy, 60, 60);
        put(g, up, D - 70, vy, 60, 60);
        top(24, 20, W - 24, false, true);
        Typeface f = PlayerKit.font(getContext(), "unbounded");
        int pInk = light ? 0xFFFFFFFF : 0xFF14101C;
        if (vertical) {
            float y = dy + D + 8, free = H - low - y, th = Math.min(92, free - 32 - 84 - 30 - 92 - 24);
            title = txt(33, 20, 2, 0, 1, ink, f); in(title, 40, y, W - 80, th); y += th + 6;
            artist = txt(22, 15, 1, 0, 0, PlayerKit.a(ink, 0.82f), PlayerKit.regular()); in(artist, 56, y, W - 112, 30);
            y = H - low - 92;
            row(W / 2, y + 46, 30, 64, 76, 92, 26, 38, 40, accent(), pInk);
            y -= 30 + Math.max(0, (free - th - 36 - 84 - 30 - 92) / 3);
            timesRow(56, y, W - 112, 18, PlayerKit.a(ink, 0.9f));
            in(seek(8, 48), 56, y - 88, W - 112, 84);
            return;
        }
        float x = W / 2 + 28, w = Math.min(560, W - x - 48), y = 110 + Math.max(0, (H - 160 - 374) / 2);
        title = txt(31, 19, 2, -1, 1, ink, f); in(title, x, y, w, 84); y += 84 + 8;
        artist = txt(20, 15, 1, -1, 0, PlayerKit.a(ink, 0.82f), PlayerKit.regular()); in(artist, x, y, w, 28); y += 28 + 20;
        in(seek(8, 48), x, y, w, 86);
        timesRow(x, y + 92, w, 17, PlayerKit.a(ink, 0.9f)); y += 92 + 26 + 20;
        row(x + w / 2, y + 46, (w - 64 * 2 - 76 * 2 - 92) / 4, 64, 76, 92, 26, 38, 40, accent(), pInk);
    }

    // ── 3 · Vitrina ──

    private void vitrina() {
        prevIc = PlayerKit.PREV2; nextIc = PlayerKit.NEXT2;
        int b = light ? 7 : 6;
        float m = light ? 0.5f : 1f;
        back = vertical ? new PlayerKit.Back(getContext(), s, b, new PlayerKit.Light(-260, -200, 900, 800, 1, m, PlayerKit.D1, 13), new PlayerKit.Light(180, 40, 800, 700, 3, 0.8f, PlayerKit.D2, 17),
                new PlayerKit.Light(-120, H - 540, 1000, 820, 2, m, PlayerKit.D3, 15), new PlayerKit.Light(20, H * 0.17f, 700, 600, b, 0.6f, PlayerKit.D2, 21))
            : new PlayerKit.Back(getContext(), s, b, new PlayerKit.Light(-220, -260, 900, 820, 1, m, PlayerKit.D1, 13), new PlayerKit.Light(W - 604, -200, 820, 700, 3, 0.85f, PlayerKit.D2, 17),
                new PlayerKit.Light(W - 724, H - 420, 900, 720, 2, m, PlayerKit.D3, 15), new PlayerKit.Light(W / 2 - 392, 40, 760, 520, b, 0.7f, PlayerKit.D2, 21));
        put(back, 0, 0, W, H);
        int glass = light ? 0xC2FFFFFF : 0x80221C22, edge = light ? 0x1A241A22 : 0x4DFFFFFF, pBg = light ? 0xFF241A22 : 0xFFFFFFFF, pInk = light ? 0xFFFFFFFF : 0xFF1C1418;
        float k, cw, ch;
        if (vertical) { k = Math.min(1.25f, (H - 310 - 44 - 96) / 410f); cw = 320 * k; ch = 410 * k; }
        else { k = Math.min(1.4f, (H - 142 - 46 - 92) / 304f); cw = 236 * k; ch = 304 * k; }
        fan = new Fan(getContext(), false, cw, ch);
        float fy = vertical ? 96 + (H - 310 - 24 - 96 - ch) / 2 : 90 + (H - 142 - 20 - 90 - ch) / 2;
        put(fan, 0, fy - 20, W, ch + 60);
        fan.place(W / 2, 20, vertical ? 0.66f : 0.805f);
        pop = fan;
        top(24, 20, W - 24, true, true);
        if (vertical) {
            float pw = W - 80, x = 40, y = H - 310;
            in(new Pane(getContext(), 56, glass, edge), x - 20, y - 20, pw + 40, 290);
            in(seek(7, 0), x + 40, y + 30, pw - 80, 40);
            seek.fill = ink;
            timesRow(x + 40, y + 68, pw - 80, 18, ink);
            row(W / 2, y + 250 - 24 - 50, (pw - 80 - 68 * 2 - 80 * 2 - 100) / 4, 68, 80, 100, 25, 34, 40, pBg, pInk);
            return;
        }
        float pw = Math.min(1040, W - 104), x = (W - pw) / 2, y = H - 142;
        in(new Pane(getContext(), 52, glass, edge), x - 20, y - 20, pw + 40, 144);
        row(x + 22 + 176, y + 52, 4, 60, 68, 80, 25, 34, 40, pBg, pInk);
        float sx = x + 22 + 352 + 30, sw = x + pw - 40 - sx;
        in(seek(7, 0), sx, y + 20, sw, 40);
        timesRow(sx, y + 56, sw, 16, ink);
    }

    // ── 4 · Diagonal ──

    private void diagonal() {
        back = new PlayerKit.Back(getContext(), s, light ? 0xFFECEEF3 : 0xFF07080C,
            new PlayerKit.Light(80, -60, 260, H + 120, 1, 0.30f, PlayerKit.BEAM, 14), new PlayerKit.Light(W * 0.42f, -60, 120, H + 120, 1, 0.34f, PlayerKit.BEAM, 9),
            new PlayerKit.Light(W * 0.6f, -60, 340, H + 120, 1, 0.22f, PlayerKit.BEAM, 18));
        put(back, 0, 0, W, H);
        int bar = light ? 0xFFFFFFFF : 0xFF06070A;
        if (vertical) {
            float k = Math.min(H * 0.344f, 400), y = 112;
            fan = new Fan(getContext(), true, k, k);
            put(fan, 0, y - 10, W, k + 60);
            fan.place(W - 68 - k / 2, 10, k / 236f * 0.9f);
            pop = fan;
            float qy = y + k + 24, room = H - 228 - qy;
            inlineRowH = Math.max(60, Math.min(70, room / 4));
            inlineRows = Math.max(1, Math.min(8, (int) ((room + 2) / inlineRowH)));
            queueInline(48, qy, W - 96, inlineRows * inlineRowH);
            View bb = new View(getContext()); bb.setBackgroundColor(bar);
            put(bb, 0, H - 206, W, 208);
            edgeSeek(H - 206);
            title = txt(27, 18, 1, -1, 0, ink, PlayerKit.bold()); in(title, 40, H - 180, W - 80 - 160, 36);
            dur = txt(18, 16, 1, 1, 0, ink, PlayerKit.regular()); oneTime = true; in(dur, W - 40 - 160, H - 180, 160, 36);
            float cy = H - 62;
            shuf = mode(true, 28); rep = mode(false, 28);
            prev = media(-1, prevIc, 34, 0); next = media(1, nextIc, 34, 0); play = media(0, PlayerKit.PLAY, 44, 0);
            in(shuf, 40, cy - 34, 68, 68); in(rep, W - 108, cy - 34, 68, 68);
            in(prev, W / 2 - 48 - 30 - 84, cy - 42, 84, 84); in(play, W / 2 - 48, cy - 48, 96, 96); in(next, W / 2 + 48 + 30, cy - 42, 84, 84);
            top(24, 20, W - 24, true, false);
            return;
        }
        float qx = W - 348 - Math.max(0, (W - 1024) * 0.08f), k = Math.min((qx - 38) / 611f, Math.min(1.35f, 1 + (H - 600) / 420f + (W - 1024) / 1600f)), c = 236 * k;   // 611 = lo que ocupan las tres carátulas
        fan = new Fan(getContext(), true, c, c);
        float fy = 90 + (H - 136 - 90 - 20 - c) / 2;
        put(fan, 0, fy - 10, qx, c + 60);
        fan.place((qx - 14) / 2 + 172 * k, 10, k);
        pop = fan;
        PlayerKit.Txt qh = txt(18, 14, 1, -1, 0, ink, PlayerKit.medium());
        qh.set(t("Cola"));
        in(qh, qx, 92, 300, 26);
        float room = H - 136 - 26 - 124;
        inlineRowH = 76;
        inlineRows = Math.max(2, Math.min(7, (int) ((room + 12) / inlineRowH)));
        inlineRowH = Math.min(84, (room + 6) / inlineRows);
        queueInline(qx, 122, W - qx - 36, inlineRows * inlineRowH);
        View bb = new View(getContext()); bb.setBackgroundColor(bar);
        put(bb, 0, H - 136, W, 138);
        edgeSeek(H - 136);
        float side = (W - 72) / 3;
        title = txt(26, 17, 2, -1, 1, ink, PlayerKit.bold()); in(title, 36, H - 118, Math.min(side, W / 2 - 180 - 36), 62);
        dur = txt(17, 15, 1, -1, 0, PlayerKit.a(ink, 0.85f), PlayerKit.regular()); oneTime = true; in(dur, 36, H - 52, side, 28);
        float cy = H - 62;
        prev = media(-1, prevIc, 34, 0); next = media(1, nextIc, 34, 0); play = media(0, PlayerKit.PLAY, 44, 0);
        in(prev, W / 2 - 45 - 18 - 78, cy - 39, 78, 78); in(play, W / 2 - 45, cy - 45, 90, 90); in(next, W / 2 + 45 + 18, cy - 39, 78, 78);
        shuf = mode(true, 28); rep = mode(false, 28);
        in(shuf, W - 36 - 146, cy - 34, 68, 68); in(rep, W - 36 - 68, cy - 34, 68, 68);
        top(24, 20, W - 24, true, false);
    }

    private void edgeSeek(float y) {
        seek(6, 0).glow = true;
        put(seek, 0, y - 22, W, 44);
        slide.add(seek);
    }

    private void queueInline(float x, float y, float w, float h) {
        inlineQueue = new LinearLayout(getContext());
        inlineQueue.setOrientation(LinearLayout.VERTICAL);
        in(inlineQueue, x, y, w, h);
    }

    // ── 5 · Brasa ──

    private void brasa() {
        int card = light ? 0xFFFFFFFF : 0xFF171413, btn = light ? 0xFFF0E9E4 : 0xFF2C2927, sub = light ? 0xFF67594F : 0xFFC9C1BB;
        int base = light ? 0xFFE9E1DB : 0xFF050404;
        if (vertical) {
            float ch = H - 480;
            back = new PlayerKit.Back(getContext(), s, base, new PlayerKit.Light(20, ch - 240, 680, 620, 1, 1, PlayerKit.BREATH, 4.5f));
            put(back, 0, 0, W, H);
            cover = new PlayerKit.Cover(getContext(), 44 * s);
            put(cover, 16, 16, W - 32, ch);
            pop = cover;
            float y = 16 + ch + 12, x = 16, w = W - 32;
            in(new Pane(getContext(), 44, card, 0), x - 20, y - 20, w + 40, 362);
            title = txt(38, 22, 1, 0, 0, ink, PlayerKit.medium()); in(title, x + 40, y + 24, w - 80, 48);
            artist = txt(21, 15, 1, 0, 0, sub, PlayerKit.regular()); in(artist, x + 40, y + 74, w - 80, 28);
            timesRow(x + 40, y + 114, w - 80, 18, ink);
            emberSeek(x + 40, y + 140, w - 80);
            ember(x + w / 2, y + 322 - 28 - 42, w - 80, 84, 190, 12, btn);
            nextCard(x, H - 118, w, 102, card, sub);
            top(40, 38, W - 40, true, true);
            return;
        }
        float cw = 540 + (W - 1024) * 0.45f, x = cw + 32, w = W - x - 16, h = H - 148;
        back = new PlayerKit.Back(getContext(), s, base, new PlayerKit.Light(x - 242, -60, 620, H + 120, 1, 1, PlayerKit.BREATH, 4.5f));
        put(back, 0, 0, W, H);
        cover = new PlayerKit.Cover(getContext(), 44 * s);
        put(cover, 16, 16, cw, H - 32);
        pop = cover;
        in(new Pane(getContext(), 44, card, 0), x - 20, -4, w + 40, h + 40);
        float extra = Math.max(0, h - 452) / 4, y = 16 + 80 + extra;
        title = txt(34, 21, 2, 0, 1, ink, PlayerKit.medium()); in(title, x + 24, y, w - 48, 76); y += 76 + 6;
        artist = txt(20, 15, 1, 0, 0, sub, PlayerKit.regular()); in(artist, x + 28, y, w - 56, 26); y += 26 + 10 + extra;
        timesRow(x + 28, y, w - 56, 17, ink); y += 22;
        emberSeek(x + 28, y, w - 56); y += 46 + 8 + extra;
        ember(x + w / 2, y + 37, w - 56, 74, 112, 8, btn); y += 74 + 18 + extra;
        float vw = Math.min(420, w - 82);
        in(volBar(btn, 0, ink), x + (w - vw) / 2, y, vw, 52);
        nextCard(x, H - 120, w, 104, card, sub);
        top(36, 34, W - 40, false, true);
    }

    private void emberSeek(float x, float y, float w) { seek(7, 0).knob = 12; seek.fade = true; in(seek, x, y, w, 46); }

    private void ember(float cx, float cy, float w, float b, float pw, float gap, int bg) {
        shuf = mode(true, 26); rep = mode(false, 26);
        prev = media(-1, prevIc, 32, bg); next = media(1, nextIc, 32, bg); play = media(0, PlayerKit.PLAY, 38, bg);
        in(shuf, cx - w / 2, cy - 26, 52, 52); in(rep, cx + w / 2 - 52, cy - 26, 52, 52);
        in(prev, cx - pw / 2 - gap - b, cy - b / 2, b, b); in(play, cx - pw / 2, cy - b / 2, pw, b); in(next, cx + pw / 2 + gap, cy - b / 2, b, b);
    }

    private void nextCard(float x, float y, float w, float h, int card, int sub) {
        FrameLayout f = new FrameLayout(getContext());
        Pane p = new Pane(getContext(), 40, card, 0);
        put(f, p, 0, 0, w + 40, h + 40);
        in(f, x - 20, y - 20, w + 40, h + 40);
        nextC = new PlayerKit.Cover(getContext(), 16 * s);
        put(f, nextC, 20 + 22, 20 + (h - 60) / 2, 60, 60);
        PlayerKit.Txt l = txt(15, 12, 1, -1, 0, sub, PlayerKit.regular());
        l.set(t("A continuación"));
        put(f, l, 20 + 98, 20 + h / 2 - 26, w - 98 - 64, 22);
        nextT = txt(20, 15, 1, -1, 0, ink, PlayerKit.medium());
        put(f, nextT, 20 + 98, 20 + h / 2 - 2, w - 98 - 64, 28);
        PlayerKit.Btn n = new PlayerKit.Btn(getContext(), s, nextIc, 28, ink, 0, t("Poner la siguiente"));
        put(f, n, 20 + w - 70, 20 + (h - 56) / 2, 56, 56);
        OnClickListener go = new OnClickListener() { public void onClick(View v) { host.media(1); soon(); } };
        f.setOnClickListener(go);
        n.setOnClickListener(go);
    }

    // ── 6 · Vinilo ──

    private void vinilo() {
        int sub = light ? 0xFF5D454C : 0xFFCFC6CD, b = light ? 7 : 6, l2 = light ? 0xFFFFFFFF : 2;
        float a2 = light ? 0.95f : 0.38f;
        float z, x, y, low = 34;
        if (vertical) {
            z = Math.min(450, H * 0.415f);
            back = new PlayerKit.Back(getContext(), s, b, new PlayerKit.Light(-240, -260, 900, 820, 1, 0.48f, PlayerKit.D1, 17), new PlayerKit.Light(40, H - 480, 800, 700, l2, a2, PlayerKit.D2, 15));
            x = (W - z * 1.42f) / 2; y = 104;
            float more = H - low - (y + z + 34) - 104 - 34 - 72 - 30 - 96 - 130;      // muy alta: el conjunto se centra
            if (more > 0) { y += more * 0.45f; low += more * 0.55f; }
        } else {
            z = Math.min(430, 330 + (H - 600) * 0.5f + (W - 1024) * 0.12f);
            back = new PlayerKit.Back(getContext(), s, b, new PlayerKit.Light(-260, -280, 760, 760, 1, 0.48f, PlayerKit.D1, 17), new PlayerKit.Light(W - 504, H - 480, 700, 640, l2, a2, PlayerKit.D2, 15));
            x = 54 + (W - 1024) * 0.12f; y = 84 + (H - 84 - 50 - z) / 2;
        }
        put(back, 0, 0, W, H);
        final float ds = z * 0.94f;
        disc = new PlayerKit.Disc(getContext(), s, light);
        float out = z * (vertical ? 0.44f : 0.455f);
        put(disc, x + z * 0.036f + (still ? out : 0), y + z * 0.03f, ds, ds);
        discOut = still ? 0 : out * s;
        Shade sh = new Shade(getContext(), light ? 0x57280A00 : 0x99000000);
        sh.square = true;
        put(sh, x - 34, y - 14, z + 68, z + 68);
        sleeve = new PlayerKit.Cover(getContext(), 6 * s);
        sleeve.spine = true;
        put(sleeve, x, y, z, z);
        sleeve.setRotation(-4);
        sh.setRotation(-4);
        pop = sleeve;
        top(24, 20, W - 24, true, true);
        int pBg = light ? 0xFF26141A : 0xFFFFFFFF, pInk = light ? 0xFFFFFFFF : 0xFF1A1014;
        remain = true;
        if (vertical) {
            float ty = y + z + 34, free = H - low - ty, th = Math.min(104, free - 34 - 72 - 30 - 96 - 20), g = Math.max(4, (free - th - 34 - 72 - 30 - 96) / 2);
            title = txt(46, 26, 2, -1, 1, ink, PlayerKit.bold()); in(title, 56, ty, W - 112, th); ty += th + 4;
            artist = txt(23, 16, 1, -1, 0, sub, PlayerKit.regular()); in(artist, 56, ty, W - 112, 30); ty += 30 + g;
            in(seek(8, 56), 56, ty, W - 112, 72);
            timesRow(56, ty + 74, W - 112, 17, sub);
            row(W / 2, H - low - 48, (W - 112 - 62 * 2 - 76 * 2 - 96) / 4, 62, 76, 96, 27, 38, 42, pBg, pInk);
            return;
        }
        float cx = x + z * 1.43f + 30, w = Math.min(600, W - cx - 48), cy = 104 + Math.max(0, (H - 148 - 372) / 2);
        cx += Math.max(0, (W - cx - 48 - w) / 2);
        title = txt(42, 24, 2, -1, 1, ink, PlayerKit.bold()); in(title, cx, cy, w, 96); cy += 96 + 8;
        artist = txt(21, 15, 1, -1, 0, sub, PlayerKit.regular()); in(artist, cx, cy, w, 28); cy += 28 + 24;
        in(seek(8, 56), cx, cy, w, 72);
        timesRow(cx, cy + 76, w, 17, sub); cy += 76 + 26 + 18;
        row(cx + w / 2, cy + 48, (w - 62 * 2 - 76 * 2 - 96) / 4, 62, 76, 96, 27, 38, 42, pBg, pInk);
    }

    private float discOut;

    // ───────────────────────── piezas propias ─────────────────────────

    /** La fuente (con su ícono) o la hora, en una píldora. */
    private final class Chip extends View {
        private final TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final float size;
        private final boolean withIcon;
        private String text = "", icon = PlayerKit.NOTE;

        Chip(Context c, float size, boolean withIcon) { super(c); this.size = size; this.withIcon = withIcon; p.setTypeface(PlayerKit.medium()); p.setTextSize(size * s); p.setColor(ink); }

        /** Ancho que pide, en unidades. */
        float want() { return text.length() == 0 ? 0 : p.measureText(text) / s + (withIcon ? 50 : 28) + 1; }

        boolean set(String t, String ic) { if (t == null) t = ""; if (t.equals(text) && ic.equals(icon)) return false; text = t; icon = ic; invalidate(); return true; }

        @Override protected void onDraw(Canvas c) {
            if (text.length() == 0) return;
            float w = getWidth(), h = getHeight();
            r.set(0, 0, w, h);
            q.reset(); q.setAntiAlias(true); q.setColor(chipBg);
            c.drawRoundRect(r, h / 2, h / 2, q);
            if (chipRing != 0) { q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(1.5f * s); q.setColor(chipRing); r.inset(0.75f * s, 0.75f * s); c.drawRoundRect(r, h / 2, h / 2, q); }
            float x = 14 * s;
            if (withIcon) { PlayerKit.icon(c, icon, 19 * s, h / 2, 18 * s, ink, q); x = 36 * s; }
            CharSequence e = TextUtils.ellipsize(text, p, w - x - 12 * s, TextUtils.TruncateAt.END);
            c.drawText(e.toString(), x, h / 2 - (p.ascent() + p.descent()) / 2, p);
        }
    }

    /** Tarjeta de fondo con borde fino. Deja 20 unidades alrededor para la sombra. */
    private final class Pane extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final float rad; private final int fill, edge;
        Pane(Context c, float rad, int fill, int edge) { super(c); this.rad = rad * s; this.fill = fill; this.edge = edge; }
        @Override protected void onDraw(Canvas c) {
            float m = 20 * s;
            r.set(m, m, getWidth() - m, getHeight() - m);
            if (edge != 0) { r.offset(0, 6 * s); PlayerKit.shadow(c, p, r, rad, 13 * s, light ? 0x24462832 : 0x3D000000); r.offset(0, -6 * s); }
            p.reset(); p.setAntiAlias(true); p.setColor(fill);
            c.drawRoundRect(r, rad, rad, p);
            if (edge != 0) { p.setStyle(Paint.Style.STROKE); p.setStrokeWidth(1.5f * s); p.setColor(edge); r.inset(0.75f * s, 0.75f * s); c.drawRoundRect(r, rad, rad, p); }
        }
    }

    /** Sombra suave, redonda o cuadrada. */
    private final class Shade extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final int color;
        boolean square;
        Shade(Context c, int color) { super(c); this.color = color; }
        @Override protected void onDraw(Canvas c) {
            float m = (square ? 34 : 30) * s;
            r.set(m, m, getWidth() - m, getHeight() - m);
            PlayerKit.shadow(c, p, r, square ? 6 * s : r.width() / 2, m * 0.9f, color);
        }
    }

    // ── carátulas en abanico (Vitrina) o inclinadas (Diagonal) ──

    private final class Fan extends FrameLayout {
        final boolean slant;
        final float cw, ch, pad;            // pad = aire alrededor de cada carátula para su sombra y su inclinación
        float cx, cy, spread;
        private final List<Card> cards = new ArrayList<Card>();

        Fan(Context c, boolean slant, float cw, float ch) { super(c); this.slant = slant; this.cw = cw; this.ch = ch; pad = slant ? 26 + ch * 0.09f : 34; setClipChildren(false); setClipToPadding(false); }

        void place(float cx, float cy, float spread) { this.cx = cx; this.cy = cy; this.spread = spread; }

        /** Lugar de la tarjeta que está a «o» puestos de la del medio. */
        private void pose(Card k, int o, boolean animate, boolean open) {
            int A = Math.abs(o), d = o < 0 ? -1 : 1;
            float x, sc, al, ry = 0;
            if (slant) {
                x = o == 0 ? 0 : o == -1 ? -226 * spread : o == -2 ? -392 * spread : o < 0 ? -430 * spread : 170 * spread;
                sc = o == 0 ? 1 : o == -1 ? 0.72f : 0.6f;
                al = o == 0 || o == -1 || o == -2 && !vertical ? 1 : 0;
            } else {
                // el abanico del diseño: giro de 34° y cada puesto 130 más lejos, con 1100 de perspectiva
                float per = 1100f / (1100f + A * 130f);
                x = (A == 0 ? 0 : A == 1 ? 190 : A == 2 ? 330 : 400) * d * per * (vertical ? 1.05f : cw / 236f);
                sc = per;
                ry = A == 0 ? 0 : -34 * d;
                al = A > 2 ? 0 : 1;
            }
            if (!open) { x = 0; ry = 0; if (o != 0) al = 0; }
            k.off = o;
            k.setClickable(al > 0 && o != 0);
            // Android 4.1 y 4.2: girada en 3D, la letra se pierde y los bordes se engordan; como imagen ya dibujada sale bien
            if (PlayerKit.SDK < 18 && !still && !slant) k.setLayerType(o == 0 ? LAYER_TYPE_NONE : LAYER_TYPE_HARDWARE, null);
            if (!animate || still) {
                k.animate().cancel();
                k.setTranslationX(x * s); k.setScaleX(sc); k.setScaleY(sc); k.setRotationY(ry); k.setAlpha(al);
            } else k.animate().translationX(x * s).scaleX(sc).scaleY(sc).rotationY(ry).alpha(al).setDuration(620).setInterpolator(new DecelerateInterpolator(1.8f)).setStartDelay(0);
        }

        void set(boolean animate) {
            SongQueue q = host.songs();
            List<Card> keep = new ArrayList<Card>();
            for (int o = -2; o <= 2; o++) {
                SongQueue.Item it = item(o);
                boolean blind = it == null && o == 1 && (none() || q.ahead());
                if (it == null && !(blind && !slant) && o != 0) continue;
                String key = it == null ? o == 0 ? "nada" : "ciega" : it.key();
                Card k = null;
                for (Card c : cards) if (c.key.equals(key) && !keep.contains(c)) { k = c; break; }
                boolean fresh = k == null;
                if (fresh) {
                    k = new Card(getContext(), key);
                    put(this, k, cx - cw / 2 - pad, cy - pad, cw + 2 * pad, ch + 2 * pad);
                    k.pad = pad * s;
                    if (!slant) k.setCameraDistance(1100 * s * Math.max(1, cw / 236f));
                    final Card kk = k;
                    k.setOnClickListener(new OnClickListener() { public void onClick(View v) { pick(kk.off, kk.item); } });
                }
                k.bind(it, o == 0);
                if (fresh) { pose(k, o, false, true); if (animate) { float al = k.getAlpha(); k.setAlpha(0); k.animate().alpha(al).setDuration(400).setStartDelay(0); } }
                else pose(k, o, animate, true);
                keep.add(k);
            }
            for (final Card c : cards) if (!keep.contains(c)) {
                c.setClickable(false);
                if (!animate) removeView(c);
                else c.animate().alpha(0).setDuration(260).setStartDelay(0).withEndAction(new Runnable() { public void run() { post(new Runnable() { public void run() { removeView(c); } }); } });
            }
            cards.clear();
            cards.addAll(keep);
            for (int a = 2; a >= 0; a--) for (Card c : keep) if (Math.abs(c.off) == a) c.bringToFront();
        }

        void gather(boolean open) { for (Card c : cards) pose(c, c.off, true, open); }
        void fold() { for (Card c : cards) pose(c, c.off, false, false); }
    }

    private final class Card extends View {
        final String key;
        int off;
        SongQueue.Item item;
        private Bitmap art;
        private boolean center;
        float pad;                          // en píxeles
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Matrix m = new Matrix();
        private final Path strip = new Path();

        Card(Context c, String key) { super(c); this.key = key; }

        /** El aire de la sombra no se toca: deja pasar el toque a la carátula de atrás. */
        @Override public boolean onTouchEvent(MotionEvent e) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN && (e.getX() < pad || e.getY() < pad || e.getX() > getWidth() - pad || e.getY() > getHeight() - pad)) return false;
            return super.onTouchEvent(e);
        }

        void bind(SongQueue.Item it, boolean center) {
            item = it;
            this.center = center;
            Bitmap b = center && host.art() != null ? host.art() : it == null ? null : it.cover;
            art = b != null && !b.isRecycled() ? b : null;
            setContentDescription(it == null ? t("Siguiente") : (it.title == null ? "" : it.title));
            invalidate();
        }

        private void line(Canvas c, String t, float cx, float y, float w, float size, int color, Typeface f) {
            if (t == null || t.length() == 0) return;
            tp.setTypeface(f); tp.setTextSize(size * s); tp.setColor(color); tp.setTextAlign(Paint.Align.CENTER);
            float need = tp.measureText(t);
            if (need > w) tp.setTextSize(Math.max(size * 0.8f, size * w / need) * s);
            c.drawText(TextUtils.ellipsize(t, tp, w, TextUtils.TruncateAt.END).toString(), cx, y - (tp.ascent() + tp.descent()) / 2, tp);
        }

        private void image(Canvas c, float rad, Skins.Pal q) {
            if (art == null || art.isRecycled()) { PlayerKit.blank(c, p, r, rad, q); return; }
            p.reset(); p.setAntiAlias(true); p.setFilterBitmap(true);
            PlayerKit.cover(p, m, art, r);
            c.drawRoundRect(r, rad, rad, p);
        }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth() - 2 * pad, h = getHeight() - 2 * pad;
            c.translate(pad, pad);
            String ti = item == null ? center ? t("Nada sonando") : t("Siguiente") : item.title, ar = item == null ? null : item.artist;
            if (fan != null && fan.slant) {
                float sk = -0.158f, band = h * 0.23f, rad = 10 * s;
                c.save();
                c.translate(w / 2, h / 2); c.skew(sk, 0); c.translate(-w / 2, -h / 2);
                r.set(0, 0, w, h);
                r.offset(0, 8 * s);
                PlayerKit.shadow(c, p, r, rad, 12 * s, light ? 0x3D1E283C : 0x73000000);
                r.offset(0, -8 * s);
                if (art == null || art.isRecycled()) PlayerKit.blank(c, p, r, rad, pal);
                else {
                    p.reset(); p.setAntiAlias(true); p.setFilterBitmap(true);
                    RectF big = new RectF(-h * 0.08f, 0, w + h * 0.08f, h);
                    PlayerKit.cover(p, m, art, big);
                    m.postTranslate(-w / 2, -h / 2); m.postSkew(-sk, 0); m.postTranslate(w / 2, h / 2);   // la imagen queda derecha
                    p.getShader().setLocalMatrix(m);
                    c.drawRoundRect(r, rad, rad, p);
                }
                p.reset(); p.setAntiAlias(true); p.setColor(0xB8080A10);
                strip.reset();                      // con un trazado y no recortando: Android 4.1 no recorta bien lo inclinado
                r.set(0, h - band, w, h);
                strip.addRoundRect(r, new float[]{0, 0, 0, 0, rad, rad, rad, rad}, Path.Direction.CW);
                c.drawPath(strip, p);
                line(c, ti, w / 2, h - band / 2, w * 0.88f, 20 * w / (236 * s), 0xFFFFFFFF, PlayerKit.medium());
                c.restore();
                return;
            }
            float k = w / (vertical ? 320 : 236) / s, g = 8 * k * s, a = w - 2 * g, rad = 26 * k * s;
            r.set(0, 12 * s, w, h + 12 * s);
            PlayerKit.shadow(c, p, r, rad, 14 * s, light ? 0x42462832 : 0x66000000);
            r.set(0, 0, w, h);
            // el borde es un relleno y no un trazo: girada en 3D, Android 4.x engorda los trazos
            p.reset(); p.setAntiAlias(true); p.setColor(light ? 0xFFE9E8E9 : 0xFF7D787F);
            c.drawRoundRect(r, rad, rad, p);
            r.inset(1.5f * s, 1.5f * s);
            p.setColor(light ? 0xFFFFFFFF : 0xFF3A333D);
            c.drawRoundRect(r, rad - 1.5f * s, rad - 1.5f * s, p);
            r.set(g, g, g + a, g + a);
            image(c, 19 * k * s, pal);
            float y0 = g + a, mid = (y0 + h - g) / 2, big = (vertical ? 25 : 19) * k, sm = (vertical ? 18 : 15) * k;
            if (ar == null || ar.length() == 0) line(c, ti, w / 2, mid, w - 28 * k * s, big, ink, PlayerKit.medium());
            else {
                line(c, ti, w / 2, mid - sm * 0.68f * s, w - 28 * k * s, big, ink, PlayerKit.medium());
                line(c, ar, w / 2, mid + big * 0.68f * s, w - 28 * k * s, sm, PlayerKit.a(ink, 0.85f), PlayerKit.regular());
            }
        }
    }

    /** Tocar una carátula o un renglón de la cola. */
    private void pick(int o, SongQueue.Item it) {
        if (o == 0) return;
        if (it != null && it.id >= 0 && host.session() && PlayerKit.SDK >= 21 && MsCtl.jump(it.id)) { soon(); return; }
        if (o == 1 || o == -1) { host.media(o); soon(); return; }
        host.hint("Esta app de música solo deja pasar de una en una.");
    }

    // ───────────────────────── cola ─────────────────────────

    private void panel() {
        scrim = new FrameLayout(getContext());
        scrim.setBackgroundColor(0x66000000);
        scrim.setVisibility(GONE);
        scrim.setOnClickListener(new OnClickListener() { public void onClick(View v) { queue(false); } });
        addView(scrim, new LayoutParams(-1, -1));
        panel = new FrameLayout(getContext());
        final float pw = vertical ? W : Math.min(460, Math.max(410, W * 0.34f)), ph = vertical ? Math.min(700, H * 0.64f) : H;
        panel.setBackgroundDrawable(new Sheet());
        panel.setClickable(true);
        put(this, panel, vertical ? 0 : W - pw, vertical ? H - ph : 0, pw + 2, ph + 2);
        PlayerKit.Txt h = new PlayerKit.Txt(getContext(), s, 22, 16, 1, Layout.Alignment.ALIGN_NORMAL, 0, qInk, PlayerKit.medium());
        h.set(t("Cola"));
        put(panel, h, 24, 22, pw - 110, 52);
        PlayerKit.Btn x = new PlayerKit.Btn(getContext(), s, PlayerKit.X, 24, qInk, 0, t("Cerrar la cola"));
        x.setOnClickListener(new OnClickListener() { public void onClick(View v) { queue(false); } });
        put(panel, x, pw - 74, 22, 52, 52);
        ScrollView sv = new ScrollView(getContext());
        sv.setVerticalScrollBarEnabled(false);
        panelList = new LinearLayout(getContext());
        panelList.setOrientation(LinearLayout.VERTICAL);
        sv.addView(panelList, new LayoutParams(-1, -2));
        put(panel, sv, 22, 84, pw - 44, ph - 84);
        panel.setVisibility(GONE);
    }

    private final class Sheet extends android.graphics.drawable.Drawable {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        @Override public void draw(Canvas c) {
            p.setColor(qBg);
            float k = 32 * s;
            RectF r = new RectF(getBounds());
            if (vertical) r.bottom += k; else r.right += k;
            c.save();
            c.clipRect(getBounds());
            c.drawRoundRect(r, k, k, p);
            c.restore();
        }
        @Override public void setAlpha(int a) { }
        @Override public void setColorFilter(android.graphics.ColorFilter f) { }
        @Override public int getOpacity() { return android.graphics.PixelFormat.TRANSLUCENT; }
    }

    void queue(boolean on) {
        if (panel == null || on == panelOpen) return;
        panelOpen = on;
        float off = (vertical ? panel.getLayoutParams().height : panel.getLayoutParams().width) + 4;
        if (on) {
            fillQueue();
            panel.setVisibility(VISIBLE); scrim.setVisibility(VISIBLE); scrim.setAlpha(0);
            if (vertical) panel.setTranslationY(off); else panel.setTranslationX(off);
            scrim.animate().alpha(1).setDuration(260);
            panel.animate().translationX(0).translationY(0).setDuration(380).setInterpolator(new DecelerateInterpolator(1.8f)).withEndAction(null);
        } else {
            scrim.animate().alpha(0).setDuration(240);
            panel.animate().translationX(vertical ? 0 : off).translationY(vertical ? off : 0).setDuration(280).withEndAction(new Runnable() { public void run() {
                if (panelOpen) return;
                panel.setVisibility(GONE); scrim.setVisibility(GONE);
            }});
        }
    }

    private void fillQueue() {
        if (panelList == null) return;
        panelList.removeAllViews();
        SongQueue q = host.songs();
        List<SongQueue.Item> l = list(40), old = before(20);
        if (l.isEmpty()) note(panelList, "No hay nada sonando.");
        for (int i = 0; i < l.size(); i++) panelList.addView(new Row(getContext(), l.get(i), i, false), rowLp(74));
        if (!q.shared() && !none()) note(panelList, host.session() ? "Esta app de música no comparte lo que sigue." : "Con esta fuente no se sabe qué sigue.");
        if (!old.isEmpty()) {
            note(panelList, "Ya sonaron");
            for (int i = 0; i < old.size(); i++) panelList.addView(new Row(getContext(), old.get(i), -1 - i, false), rowLp(74));
        }
    }

    private void note(LinearLayout box, String es) {
        PlayerKit.Txt n = new PlayerKit.Txt(getContext(), s, 15, 12, 2, Layout.Alignment.ALIGN_NORMAL, 0, PlayerKit.a(qInk, 0.72f), PlayerKit.regular());
        n.set(t(es));
        box.addView(n, rowLp(54));
    }

    private LinearLayout.LayoutParams rowLp(float h) { return new LinearLayout.LayoutParams(-1, Math.round(h * s)); }

    private void fillInline() {
        if (inlineQueue == null) return;
        inlineQueue.removeAllViews();
        SongQueue q = host.songs();
        List<SongQueue.Item> l = list(inlineRows);
        int n = 0;
        for (; n < l.size(); n++) inlineQueue.addView(new Row(getContext(), l.get(n), n, true), rowLp(inlineRowH));
        if (none() || !q.shared()) {
            // sin cola: debajo de la que suena va lo que ya sonó
            List<SongQueue.Item> old = before(inlineRows - n);
            for (int i = 0; i < old.size(); i++) inlineQueue.addView(new Row(getContext(), old.get(i), -1 - i, true), rowLp(inlineRowH));
        }
    }

    private final class Row extends View {
        private final SongQueue.Item it;
        private final int off;
        private final boolean inline;
        private final TextPaint p = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final Paint q = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF r = new RectF();
        private final Matrix m = new Matrix();

        Row(Context c, SongQueue.Item it, int off, boolean inline) {
            super(c);
            this.it = it; this.off = off; this.inline = inline;
            setContentDescription(it.title);
            setOnClickListener(new OnClickListener() { public void onClick(View v) { pick(Row.this.off, Row.this.it); } });
        }

        @Override public void setPressed(boolean on) { super.setPressed(on); invalidate(); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), x;
            int base = inline ? ink : qInk, col = off == 0 ? pal.get(acc) : base;
            float fade = off == 0 ? 1 : off < 0 ? 0.66f : inline ? 0.86f : 1;
            if (isPressed()) c.drawColor(PlayerKit.a(base, 0.08f));
            if (inline) {
                p.setTypeface(PlayerKit.medium()); p.setTextSize(20 * s); p.setColor(PlayerKit.a(col, fade));
                int n = host.songs().number() + off + (none() ? 2 : 1);
                c.drawText(n < 1 ? "" : n < 10 ? "0" + n : String.valueOf(n), 0, h / 2 - (p.ascent() + p.descent()) / 2, p);
                x = 48 * s;
            } else {
                q.reset(); q.setColor(qLine);
                if (off != 0) c.drawRect(0, 0, w, Math.max(1, s), q);
                float a = 52 * s;
                r.set(0, (h - a) / 2, a, (h + a) / 2);
                Bitmap b = off == 0 && host.art() != null ? host.art() : it.cover;
                if (b == null || b.isRecycled()) { PlayerKit.blank(c, q, r, 10 * s, pal); want(it); }
                else { q.reset(); q.setAntiAlias(true); q.setFilterBitmap(true); PlayerKit.cover(q, m, b, r); c.drawRoundRect(r, 10 * s, 10 * s, q); }
                x = a + 14 * s;
            }
            String d = it.ms > 0 ? time(it.ms) : off == 0 && host.dur() > 0 ? time(host.dur()) : "";
            float dw = 0;
            p.setTypeface(PlayerKit.regular());
            if (d.length() > 0) {
                p.setTextSize((inline ? 17 : 15) * s); p.setColor(PlayerKit.a(inline ? col : base, fade * (inline ? 1 : 0.78f)));
                dw = p.measureText(d) + 12 * s;
                c.drawText(d, w - dw + 12 * s, h / 2 - (p.ascent() + p.descent()) / 2, p);
            }
            float tw = w - x - dw;
            boolean two = it.artist != null && it.artist.length() > 0;
            p.setTypeface(PlayerKit.medium()); p.setTextSize((inline ? 20 : 18) * s); p.setColor(PlayerKit.a(col, fade));
            c.drawText(TextUtils.ellipsize(it.title == null ? "—" : it.title, p, tw, TextUtils.TruncateAt.END).toString(), x, h / 2 + (two ? -3 * s : -(p.ascent() + p.descent()) / 2), p);
            if (two) {
                p.setTypeface(PlayerKit.regular()); p.setTextSize((inline ? 16 : 15) * s); p.setColor(PlayerKit.a(inline ? col : base, fade * 0.8f));
                c.drawText(TextUtils.ellipsize(it.artist, p, tw, TextUtils.TruncateAt.END).toString(), x, h / 2 + 18 * s, p);
            }
        }
    }

    // Con nada sonando, la última canción pasa a ser «la anterior»: en el medio no se muestra algo que ya no suena.
    private boolean none() { return host.title() == null && host.artist() == null; }
    private SongQueue.Item item(int o) { return !none() ? host.songs().get(o) : o < 0 ? host.songs().get(o + 1) : null; }
    private List<SongQueue.Item> list(int max) { return none() ? new ArrayList<SongQueue.Item>() : host.songs().list(max); }
    private List<SongQueue.Item> before(int max) {
        if (!none() || max < 1) return host.songs().before(max);
        List<SongQueue.Item> l = host.songs().before(max - 1);
        if (host.songs().current() != null) l.add(0, host.songs().current());
        return l;
    }

    /** Pide la carátula de una canción de la cola, una sola vez. */
    private void want(final SongQueue.Item it) {
        if (still || it == null || it.asked || it.art == null || it.cover != null || PlayerKit.SDK < 21) return;
        it.asked = true;
        final boolean net = host.online();
        final Context c = getContext().getApplicationContext();
        ART.execute(new Runnable() { public void run() {
            final Bitmap b = MsCtl.art(c, it.art, net);
            if (b != null) post(new Runnable() { public void run() { it.cover = b; sides(false); if (panelOpen) invalidateAll(panelList); } });
        }});
    }

    private static final java.util.concurrent.ExecutorService ART = java.util.concurrent.Executors.newSingleThreadExecutor();

    private static void invalidateAll(ViewGroup g) { for (int i = 0; i < g.getChildCount(); i++) g.getChildAt(i).invalidate(); }

    // ───────────────────────── datos ─────────────────────────

    static String time(long ms) {
        long x = Math.max(0, ms / 1000);
        return x >= 3600 ? x / 3600 + ":" + two(x / 60 % 60) + ":" + two(x % 60) : x / 60 + ":" + two(x % 60);
    }
    private static String two(long v) { return v < 10 ? "0" + v : String.valueOf(v); }

    private String shownKey;

    /** La pista cambió (o llegó su carátula, su duración, su fuente…). */
    void song() {
        String ti = host.title(), ar = host.artist();
        boolean none = ti == null && ar == null;
        Bitmap art = host.art();
        String key = SongQueue.key(ti, ar);
        if (art != palArt || !key.equals(palOf)) {
            // sin carátula todavía: se dejan los colores de la anterior un momento, hasta que llegue o se sepa que no hay
            palArt = art;
            palOf = key;
            pal = Skins.palette(art, host.accent());
        }
        if (back != null) back.set(pal);
        if (title != null) title.set(none ? t("Nada sonando") : ti != null ? ti : ar);
        if (artist != null) artist.set(none ? t("Radio, Bluetooth o USB") : ti == null ? "" : ar);
        if (cover != null) cover.set(art, pal);
        if (sleeve != null) sleeve.set(art, pal);
        if (disc != null) disc.set(art, pal);
        if (seek != null) {
            seek.song(key);
            int a = accent();
            if (seek.bars > 0) seek.colors(a, Skins.ORBITA.equals(skin) ? (light ? pal.kd : 0xFFFFFFFF) : a);
            else if (act == 0) seek.colors(a, 0);
        }
        if (arc != null) arc.fill(accent());
        if (play != null && Skins.ORBITA.equals(skin)) play.back(accent());
        sides(shownKey != null && !shownKey.equals(key) && !still);
        shownKey = key;
        state();
    }

    /** Las carátulas de los lados, la cola y «A continuación». */
    void sides(boolean animate) {
        SongQueue q = host.songs();
        for (int o = -2; o <= 2; o++) want(q.get(o));
        if (fan != null) fan.set(animate);
        if (nextT != null) {
            SongQueue.Item n = item(1);
            nextC.set(n == null ? null : n.cover, pal);
            nextT.set(n == null || n.title == null ? t(none() || q.ahead() ? "Siguiente canción" : "Última de la lista") : n.title);
        }
        fillInline();
        if (panelOpen) fillQueue();
    }

    /** Play/pausa, aleatorio, repetir y la barra de arriba. */
    void state() {
        boolean on = host.playing();
        if (play != null) play.set(on ? PlayerKit.PAUSE : PlayerKit.PLAY);
        if (disc != null) disc.playing(on && !still);
        boolean ms = host.session() && PlayerKit.SDK >= 21;
        int[] md = ms ? MODES.get(MsCtl.pkg()) : null;
        if (shuf != null) { boolean can = ms && MsCtl.canShuffle(), a = can && md != null && md[0] == 1; shuf.color(a ? accent() : dim); shuf.state(a, false, !can && !still); }
        if (rep != null) { boolean can = ms && MsCtl.canRepeat(); int v = can && md != null ? md[1] : 0; rep.color(v > 0 ? accent() : dim); rep.state(v > 0, v == 2, !can && !still); }
        if (seek != null) seek.can = ms && host.dur() > 0 && MsCtl.canSeek();
        topBar();
        volume();
    }

    private void topBar() {
        if (src == null) return;
        int k = host.sourceKind();
        boolean a = src.set(host.source(), k == 1 ? PlayerKit.BT : k == 2 ? PlayerKit.CAR : PlayerKit.NOTE), b = clock.set(host.clock(), "");
        if (!a && !b) return;
        float cw = clock.want(), x = topX + 64, free = topRight - 12 - x - cw - 12, sw = Math.min(src.want(), free);
        if (sw < 70) sw = 0;
        src.setVisibility(sw > 0 ? VISIBLE : GONE);
        move(src, x, sw);
        move(clock, sw > 0 ? x + sw + 12 : x, cw);
    }

    private void move(View v, float x, float w) {
        LayoutParams lp = (LayoutParams) v.getLayoutParams();
        int l = Math.round(x * s), ww = Math.round(w * s);
        if (lp.leftMargin == l && lp.width == ww) return;
        lp.leftMargin = l; lp.width = ww;
        v.setLayoutParams(lp);
    }

    void volume() {
        float v = host.vol();
        if (vol != null) vol.set(v);
        if (arc != null) arc.set(v);
    }

    /** Dos veces por segundo: el tiempo de la canción. */
    void tick() {
        long d = host.dur(), p = host.pos();
        if (seek != null) seek.set(d > 0 && p >= 0 ? p / (float) d : -1);
        times(p, d);
        if (clock != null) topBar();
    }

    private void times(long p, long d) {
        if (oneTime) { if (dur != null) dur.set(d > 0 ? (p >= 0 ? time(p) : "--:--") + " / " + time(d) : ""); return; }
        if (pos != null) pos.set(d > 0 && p >= 0 ? time(p) : "");
        if (dur != null) dur.set(d <= 0 ? "" : remain && p >= 0 ? "-" + time(d - p) : time(d));
    }

    private void toggleMode(boolean shuffle) {
        boolean ok = host.session() && PlayerKit.SDK >= 21 && (shuffle ? MsCtl.canShuffle() : MsCtl.canRepeat());
        if (!ok) { host.hint(host.session() ? "Esta app de música no deja cambiarlo desde afuera. Cámbialo en la app." : "Con esta fuente se cambia en el celular."); return; }
        String k = MsCtl.pkg();
        int[] m = MODES.get(k);
        if (m == null) MODES.put(k, m = new int[2]);
        int v = shuffle ? 1 - m[0] : (m[1] + 1) % 3;
        if (shuffle ? MsCtl.shuffle(v) : MsCtl.repeat(v)) m[shuffle ? 0 : 1] = v;
        state();
        soon();
    }

    private void soon() { removeCallbacks(again); postDelayed(again, 350); postDelayed(again, 1200); }
    private final Runnable again = new Runnable() { public void run() { state(); tick(); } };

    private final Runnable beat = new Runnable() { public void run() { tick(); volume(); postDelayed(this, 500); } };

    @Override protected void onAttachedToWindow() { super.onAttachedToWindow(); if (!still) { removeCallbacks(beat); post(beat); } }
    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); removeCallbacks(beat); removeCallbacks(again); removeCallbacks(volSoon); if (anim != null) anim.cancel(); }

    void motion(boolean on) { if (back != null) back.moving(on); }

    // ───────────────────────── entrada y salida ─────────────────────────

    private ValueAnimator anim;
    private float shown = 1;
    private RectF from;
    private final Path clip = new Path();
    private boolean closing;

    boolean isClosing() { return closing; }

    /** La tarjeta del inicio crece hasta llenar la pantalla. from = dónde está, en píxeles; null = sin animación. */
    void open(RectF from) {
        this.from = from;
        motion(host.motion());
        if (from == null) { shown = 1; if (discOut > 0) disc.setTranslationX(discOut); host.opened(); return; }
        shown = 0;
        float up = 26 * s;
        for (View v : slide) { v.setAlpha(0); v.setTranslationY(up); v.animate().alpha(1).translationY(0).setDuration(480).setStartDelay(160).setInterpolator(new DecelerateInterpolator(1.8f)); }
        if (fan != null) { fan.fold(); postDelayed(new Runnable() { public void run() { if (!closing) fan.gather(true); } }, 170); }
        else if (pop != null && pop != cover || Skins.BRASA.equals(skin) || Skins.ORBITA.equals(skin)) {
            pop.setScaleX(0.78f); pop.setScaleY(0.78f); pop.setAlpha(0);
            pop.animate().scaleX(1).scaleY(1).alpha(1).setDuration(560).setStartDelay(90).setInterpolator(new DecelerateInterpolator(1.8f));
        }
        if (discOut > 0) disc.animate().translationX(discOut).setDuration(900).setStartDelay(420).setInterpolator(new DecelerateInterpolator(1.8f));
        run(0, 1, 560, new Runnable() { public void run() { host.opened(); } });
    }

    /** Vuelve a encogerse hasta la tarjeta. */
    void close() {
        if (closing) return;
        closing = true;
        queue(false);
        motion(false);
        host.closing();
        if (discOut > 0) disc.animate().translationX(0).setDuration(260).setStartDelay(0);
        if (fan != null) fan.gather(false);
        for (View v : slide) v.animate().alpha(0).translationY(18 * s).setDuration(220).setStartDelay(0);
        if (from == null) { animate().alpha(0).setDuration(200).withEndAction(new Runnable() { public void run() { host.closed(); } }); return; }
        run(1, 0, 420, new Runnable() { public void run() { host.closed(); } });
    }

    private void run(float a, float b, long ms, final Runnable end) {
        if (anim != null) anim.cancel();
        anim = ValueAnimator.ofFloat(a, b);
        anim.setDuration(ms);
        anim.setInterpolator(b > a ? new DecelerateInterpolator(1.9f) : new android.view.animation.AccelerateDecelerateInterpolator());
        anim.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() { public void onAnimationUpdate(ValueAnimator v) { shown = (Float) v.getAnimatedValue(); invalidate(); } });
        anim.addListener(new AnimatorListenerAdapter() {
            boolean cut;
            @Override public void onAnimationCancel(Animator x) { cut = true; }
            @Override public void onAnimationEnd(Animator x) { if (!cut) post(end); }
        });
        anim.start();
    }

    @Override protected void dispatchDraw(Canvas c) {
        if (shown >= 1 || from == null) { super.dispatchDraw(c); return; }
        float w = getWidth(), h = getHeight(), q = shown, rad = 28 * s * (1 - q);
        RectF r = new RectF(from.left * (1 - q), from.top * (1 - q), from.right + (w - from.right) * q, from.bottom + (h - from.bottom) * q);
        int sv = c.save();
        // recortar con esquinas redondas: por hardware solo desde Android 4.3
        if (PlayerKit.SDK >= 18 || !c.isHardwareAccelerated()) { clip.reset(); clip.addRoundRect(r, rad, rad, Path.Direction.CW); c.clipPath(clip); }
        else c.clipRect(r);
        float al = Math.min(1, q / 0.16f);
        if (al < 1) c.saveLayerAlpha(r, Math.round(255 * al), Canvas.ALL_SAVE_FLAG);
        super.dispatchDraw(c);
        c.restoreToCount(sv);
    }

    /** Atrás: primero la cola, después el reproductor. */
    boolean back() {
        if (panelOpen) queue(false); else close();
        return true;
    }

    @Override public boolean onTouchEvent(MotionEvent e) { super.onTouchEvent(e); return true; }

    // ───────────────────────── miniatura ─────────────────────────

    /** El tema dibujado en chico, con la canción que suena (para elegirlo en «Temas del reproductor»). */
    static Bitmap thumb(Context c, Host h, String skin, boolean light, int fullW, int fullH, int w) {
        int hh = Math.max(1, Math.round(w * (fullH / (float) fullW)));
        try {
            FullPlayer f = new FullPlayer(c, h, skin, light, w, hh, true);
            f.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(hh, MeasureSpec.EXACTLY));
            f.layout(0, 0, w, hh);
            Bitmap b = Bitmap.createBitmap(w, hh, Bitmap.Config.ARGB_8888);
            f.draw(new Canvas(b));
            return b;
        } catch (Throwable e) { Guard.log("Miniatura del reproductor " + skin + ": " + e); return null; }
    }
}
