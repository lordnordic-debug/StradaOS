package com.stradaos.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Matrix;
import android.os.Handler;
import android.os.Looper;
import android.text.Layout;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

/**
 * 2.64: «Temas del reproductor». Las miniaturas son el propio tema dibujado en chico con la canción que suena, en el modo
 * (claro u oscuro) y la forma (horizontal o vertical) de esta pantalla.
 */
final class SkinShop extends FrameLayout {

    interface Host {
        void close();
        String using();
        boolean unlocked(String id);
        String price(String id);          // «3 USD», el precio de Google Play, o null si no se muestra
        void use(String id);
        void buy(String id);
        void trial(String id);
        boolean canTry(String id);
        FullPlayer.Host player();
    }

    private final Host host;
    private final float s, W, H;
    private final boolean vertical, light;
    private final int ink, bg, sub, line, red;
    private final Cell[] cells = new Cell[Skins.IDS.length];
    private String sel;
    private final FrameLayout foot;
    private float footW, footH;
    private final int fullW, fullH;
    private final Handler h = new Handler(Looper.getMainLooper());

    SkinShop(Context c, Host host, boolean light, int w, int hh) {
        super(c);
        this.host = host;
        this.light = light;
        fullW = w; fullH = hh;
        vertical = hh >= w * 1.05f;
        s = vertical ? Math.min(w / 720f, hh / 820f) : Math.min(w / 1024f, hh / 600f);
        W = w / s; H = hh / s;
        bg = light ? 0xFFF1F2F5 : 0xFF101217; ink = light ? 0xFF17181D : 0xFFFFFFFF; sub = light ? 0xFF555962 : 0xFFC9CCD4; line = light ? 0x2617181D : 0x24FFFFFF; red = light ? 0xFFD4260F : 0xFFFF4A2E;
        setBackgroundColor(bg);
        setClickable(true);
        sel = host.using();
        PlayerKit.Btn b = new PlayerKit.Btn(c, s, PlayerKit.BACK, 28, ink, 0, I18n.t("Volver al reproductor"));
        b.setOnClickListener(new OnClickListener() { public void onClick(View v) { SkinShop.this.host.close(); } });
        put(b, 20, 16, 52, 52);
        PlayerKit.Txt t = new PlayerKit.Txt(c, s, 28, 18, 1, Layout.Alignment.ALIGN_NORMAL, 0, ink, PlayerKit.bold());
        t.set(I18n.t("Temas del reproductor"));
        put(t, 80, 16, W - 110, 52);
        float fh = vertical ? 190 : 104, gx = 18, gy = 16, top = 82, room = H - top - fh - 16, ratio = hh / (float) w, label = 34, th = 0;
        int cols = 3, rows = 2;
        for (int n = vertical ? 2 : 3; n <= 3; n++) {        // de pie, dos o tres por fila: como queden más grandes
            int m = (Skins.IDS.length + n - 1) / n;
            float z = Math.min((W - 56 - gx * (n - 1)) / n * ratio, (room - gy * (m - 1)) / m - label);
            if (z > th) { th = z; cols = n; rows = m; }
        }
        float tw = th / ratio;
        float total = tw * cols + gx * (cols - 1), x0 = (W - total) / 2, block = (th + label) * rows + gy * (rows - 1), y0 = top + Math.max(0, (room - block) / 2);
        for (int i = 0; i < Skins.IDS.length; i++) {
            final String id = Skins.IDS[i];
            cells[i] = new Cell(c, id);
            cells[i].th = th;
            put(cells[i], x0 + i % cols * (tw + gx) - 4, y0 + i / cols * (th + label + gy) - 4, tw + 8, th + label + 8);
            cells[i].setOnClickListener(new OnClickListener() { public void onClick(View v) { sel = id; refresh(); } });
        }
        foot = new FrameLayout(c);
        footW = W - 56; footH = fh;
        put(foot, 28, H - fh - 12, footW, fh);
        refresh();
        for (int i = 0; i < cells.length; i++) {        // una por una, para que la ventana abra de una vez
            final Cell k = cells[i];
            final int px = Math.round(tw * s);
            h.postDelayed(new Runnable() { public void run() {
                if (getParent() == null) return;
                k.art = FullPlayer.thumb(getContext(), SkinShop.this.host.player(), k.id, SkinShop.this.light, fullW, fullH, px);
                k.invalidate();
            }}, 60 + i * 60);
        }
    }

    @Override protected void onDetachedFromWindow() { super.onDetachedFromWindow(); h.removeCallbacksAndMessages(null); }

    private void put(View v, float x, float y, float w, float hh) { put(this, v, x, y, w, hh); }
    private void put(ViewGroup p, View v, float x, float y, float w, float hh) {
        LayoutParams lp = new LayoutParams(Math.round(w * s), Math.round(hh * s), Gravity.TOP | Gravity.LEFT);
        lp.leftMargin = Math.round(x * s);
        lp.topMargin = Math.round(y * s);
        p.addView(v, lp);
    }

    void refresh() {
        for (Cell c : cells) c.invalidate();
        foot.removeAllViews();
        final String id = sel;
        boolean own = host.unlocked(id), trying = Skins.trying(getContext(), id), used = id.equals(host.using());
        PlayerKit.Txt n = new PlayerKit.Txt(getContext(), s, 26, 18, 1, Layout.Alignment.ALIGN_NORMAL, 0, ink, PlayerKit.bold());
        n.set(Skins.name(id));
        PlayerKit.Txt d = new PlayerKit.Txt(getContext(), s, 16, 12, vertical ? 2 : 3, Layout.Alignment.ALIGN_NORMAL, -1, sub, PlayerKit.regular());
        d.set(I18n.t(Skins.desc(id)) + (trying ? ". " + I18n.t("Quedan {} min de prueba").replace("{}", String.valueOf(Skins.tryLeftMin(getContext()))) : ""));
        boolean two = !own && host.canTry(id) || trying;
        float bw = vertical ? (footW - 12) / 2 : two ? 210 : 230, bx = vertical ? footW : footW - (two ? bw * 2 + 12 : bw), tw = vertical ? footW : bx - 24;
        put(foot, n, 0, vertical ? 4 : 10, tw, 34);
        put(foot, d, 0, vertical ? 42 : 46, tw, vertical ? 52 : 56);
        float by = vertical ? footH - 72 : (footH - 60) / 2;
        String price = host.price(id);
        if (own && !trying) {
            Pill p = new Pill(getContext(), I18n.t(used ? "En uso" : "Usar este tema"), !used);
            if (!used) p.setOnClickListener(new OnClickListener() { public void onClick(View v) { host.use(id); } });
            put(foot, p, vertical ? 0 : footW - bw, by, vertical ? footW : bw, 60);
            return;
        }
        Pill buy = new Pill(getContext(), price != null ? I18n.t("Comprar por {}").replace("{}", price) : I18n.t("Desbloquear"), true);
        buy.setOnClickListener(new OnClickListener() { public void onClick(View v) { host.buy(id); } });
        put(foot, buy, vertical ? (two ? bw + 12 : 0) : footW - bw, by, vertical && !two ? footW : bw, 60);
        if (!two) return;
        Pill tr = new Pill(getContext(), trying ? I18n.t(used ? "En uso" : "Usar este tema") : I18n.t("Probar {} min gratis").replace("{}", "20"), false);
        if (!trying || !used) tr.setOnClickListener(new OnClickListener() { public void onClick(View v) { if (Skins.trying(getContext(), id)) host.use(id); else host.trial(id); } });
        put(foot, tr, vertical ? 0 : footW - bw * 2 - 12, by, bw, 60);
    }

    private final class Pill extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final android.text.TextPaint tp = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final String text; private final boolean full;
        Pill(Context c, String t, boolean full) { super(c); text = t; this.full = full; setContentDescription(t); }
        @Override public void setPressed(boolean on) { super.setPressed(on); setAlpha(on ? 0.7f : 1); }
        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), hh = getHeight();
            r.set(0, 0, w, hh);
            p.setStyle(full ? Paint.Style.FILL : Paint.Style.STROKE); p.setStrokeWidth(1.5f * s); p.setColor(full ? ink : PlayerKit.a(ink, 0.4f));
            if (!full) r.inset(s, s);
            c.drawRoundRect(r, hh / 2, hh / 2, p);
            tp.setColor(full ? bg : ink); tp.setTypeface(PlayerKit.medium()); tp.setTextSize(18 * s);
            float m = tp.measureText(text), max = w - 28 * s;
            if (m > max) tp.setTextSize(Math.max(12 * s, 18 * s * max / m));
            String t = android.text.TextUtils.ellipsize(text, tp, max, android.text.TextUtils.TruncateAt.END).toString();
            c.drawText(t, (w - tp.measureText(t)) / 2, hh / 2 - (tp.ascent() + tp.descent()) / 2, tp);
        }
    }

    private final class Cell extends View {
        final String id;
        float th;
        Bitmap art;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final android.text.TextPaint tp = new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final RectF r = new RectF();
        private final Matrix m = new Matrix();
        Cell(Context c, String id) { super(c); this.id = id; setContentDescription(Skins.name(id)); }

        @Override protected void onDraw(Canvas c) {
            float w = getWidth(), g = 4 * s;
            r.set(g, g, w - g, g + th * s);
            p.reset(); p.setAntiAlias(true); p.setFilterBitmap(true);
            if (art != null) PlayerKit.cover(p, m, art, r); else p.setColor(line);
            c.drawRoundRect(r, 16 * s, 16 * s, p);
            boolean on = id.equals(sel), used = id.equals(host.using());
            p.reset(); p.setAntiAlias(true); p.setStyle(Paint.Style.STROKE); p.setStrokeWidth((on ? 3 : 1.5f) * s); p.setColor(on ? red : line);
            c.drawRoundRect(r, 16 * s, 16 * s, p);
            String tag = I18n.t(used ? "En uso" : Skins.free(id) ? "Gratis" : Skins.trying(getContext(), id) ? "En prueba" : host.unlocked(id) ? "Tuyo" : host.price(id) != null ? host.price(id) : "Premium");
            tp.setTextSize(17 * s); tp.setTypeface(PlayerKit.medium());
            float y = g + (th + 21) * s - (tp.ascent() + tp.descent()) / 2, tw = tp.measureText(tag);
            tp.setColor(used ? red : sub);
            c.drawText(tag, w - g - 2 * s - tw, y, tp);
            tp.setColor(ink);
            c.drawText(android.text.TextUtils.ellipsize(Skins.name(id), tp, w - 2 * g - tw - 14 * s, android.text.TextUtils.TruncateAt.END).toString(), g + 2 * s, y, tp);
        }
    }
}
