package com.stradaos.launcher;

import android.graphics.Bitmap;

import java.util.ArrayList;
import java.util.List;

/**
 * 2.64: qué sonó y qué sigue, para las carátulas de los lados y la cola del reproductor a pantalla completa.
 *
 * Lo anterior sale siempre de un historial propio (sirve con cualquier fuente: USB, Bluetooth, Android Auto, CarPlay…), que
 * solo vive en la memoria. Lo que sigue sale de la cola que publique la app de música (Android 5+, ver MsCtl); si no la
 * comparte, solo se sabe cuando el usuario se devolvió con «anterior».
 */
final class SongQueue {
    static final class Item {
        String title, artist, art;       // art = dirección de la carátula en la cola, si la app la da
        long ms = -1, id = -1;            // id = puesto en la cola de la app (para saltar a ella)
        Bitmap cover;
        boolean asked;                    // la carátula de la cola ya se pidió

        String key() { return SongQueue.key(title, artist); }
    }

    static String key(String t, String a) { return (t == null ? "" : t.trim().toLowerCase(java.util.Locale.US)) + "|" + (a == null ? "" : a.trim().toLowerCase(java.util.Locale.US)); }

    private static final int MAX = 30;
    private final ArrayList<Item> past = new ArrayList<Item>();
    private int at = -1;
    private List<Item> queue;
    private int qAt = -1;

    /** Llega con cada cambio de la pista. Devuelve true si es una canción distinta. */
    boolean now(String title, String artist, long ms, Bitmap cover) {
        if (title == null && artist == null) return false;
        String k = key(title, artist);
        Item c = at >= 0 ? past.get(at) : null;
        boolean fresh = false;
        // el artista puede llegar un momento después que el título: es la misma canción
        boolean same = c != null && (k.equals(c.key()) || c.artist == null && title != null && title.equals(c.title));
        if (!same) {
            fresh = true;
            if (at > 0 && k.equals(past.get(at - 1).key())) at--;
            else if (at + 1 < past.size() && k.equals(past.get(at + 1).key())) at++;
            else {
                while (past.size() > at + 1) past.remove(past.size() - 1);
                past.add(new Item());
                if (past.size() > MAX) past.remove(0);
                at = past.size() - 1;
            }
            c = past.get(at);
        }
        c.title = title;
        if (artist != null) c.artist = artist;
        if (ms > 0) c.ms = ms;
        if (cover != null && !cover.isRecycled()) { if (c.cover != cover && (fresh || c.cover == null || !small(c.cover, cover))) c.cover = shrink(cover); }
        // lejos de la que suena no hace falta guardar la imagen
        for (int i = 0; i < past.size(); i++) if (Math.abs(i - at) > 12) past.get(i).cover = null;
        return fresh;
    }

    /** ¿La guardada es la versión chica de esta? (para no volver a achicarla con cada aviso) */
    private Bitmap lastBig;
    private boolean small(Bitmap saved, Bitmap big) { return lastBig == big; }

    private Bitmap shrink(Bitmap b) {
        lastBig = b;
        int m = Math.max(b.getWidth(), b.getHeight());
        if (m <= 420) return b;
        try { return Bitmap.createScaledBitmap(b, Math.max(1, b.getWidth() * 420 / m), Math.max(1, b.getHeight() * 420 / m), true); }
        catch (Throwable e) { return null; }
    }

    /** La cola de la app y el puesto de la que suena; null = no la comparte. Las carátulas ya bajadas se conservan. */
    void queue(List<Item> q, int index) {
        if (q != null && queue != null) for (Item n : q) for (Item o : queue)
            if (o.id == n.id && o.key().equals(n.key())) { if (n.cover == null) n.cover = o.cover; n.asked = o.asked; break; }
        queue = q;
        qAt = q == null ? -1 : index;
    }

    boolean shared() { return queue != null && qAt >= 0; }

    Item current() { return at >= 0 ? past.get(at) : null; }

    /** La canción a «o» puestos de la que suena (−1 la anterior, 1 la que sigue); null = no se sabe. */
    Item get(int o) {
        if (o == 0) return current();
        Item q = shared() && qAt + o >= 0 && qAt + o < queue.size() ? queue.get(qAt + o) : null;
        if (o < 0) {
            Item h = at + o >= 0 ? past.get(at + o) : null;
            if (q == null) return h;
            if (h != null && h.key().equals(q.key()) && q.cover == null) q.cover = h.cover;
            return q;
        }
        if (q != null) return q;
        if (shared()) return null;
        return at + o < past.size() ? past.get(at + o) : null;
    }

    /** ¿Puede haber una siguiente? En la última de una cola conocida, no. */
    boolean ahead() { return !shared() || qAt + 1 < queue.size(); }

    /** Lo que se ve en la ventana «Cola»: la que suena y lo que sigue. */
    List<Item> list(int max) {
        ArrayList<Item> l = new ArrayList<Item>();
        for (int o = 0; o < max; o++) { Item i = get(o); if (i == null) break; l.add(i); }
        return l;
    }

    /** Lo que ya sonó, de la más reciente a la más vieja. */
    List<Item> before(int max) {
        ArrayList<Item> l = new ArrayList<Item>();
        for (int i = at - 1; i >= 0 && l.size() < max; i--) l.add(past.get(i));
        return l;
    }

    int number() { return shared() ? qAt : at; }
}
