package com.stradaos.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.os.SystemClock;

/**
 * 2.64: temas («skins») del reproductor a pantalla completa. Van en su propia lista, aparte de los temas de inicio (Prem):
 * «todos» en licencia.yml sigue siendo solo los de inicio. Los de pago se desbloquean igual que los otros: licencia firmada
 * (Lic) en la versión de GitHub o compra de Google Play («rep_<id>», ver Pay).
 *
 * licencia.yml lee la línea PAID de este archivo: un tema nuevo de pago sirve allá sin tocar el workflow.
 */
final class Skins {
    private Skins() { }

    static final String STRADA = "strada", ORBITA = "orbita", VITRINA = "vitrina", DIAGONAL = "diagonal", BRASA = "brasa", VINILO = "vinilo";
    static final String[] PAID = {"orbita", "vitrina", "diagonal", "brasa", "vinilo"};
    static final String[] IDS = {STRADA, ORBITA, VITRINA, DIAGONAL, BRASA, VINILO};

    static boolean known(String id) {
        for (String x : IDS) if (x.equals(id)) return true;
        return false;
    }

    static boolean free(String id) { return STRADA.equals(id); }

    static String name(String id) {
        return ORBITA.equals(id) ? "Órbita" : VITRINA.equals(id) ? "Vitrina" : DIAGONAL.equals(id) ? "Diagonal"
            : BRASA.equals(id) ? "Brasa" : VINILO.equals(id) ? "Vinilo" : "Strada";
    }

    static String desc(String id) {
        return ORBITA.equals(id) ? "Carátula redonda con el volumen en un arco que se arrastra y dos luces que flotan detrás"
            : VITRINA.equals(id) ? "Las carátulas en abanico sobre un degradado que se mueve con los colores de la canción"
            : DIAGONAL.equals(id) ? "Carátulas inclinadas, haces de luz que cruzan el fondo y la cola siempre a la vista"
            : BRASA.equals(id) ? "Un resplandor late detrás de las tarjetas y abajo se ve lo que sigue"
            : VINILO.equals(id) ? "El disco sale de la funda y gira mientras suena la música"
            : "La carátula en grande y el fondo con el color de la canción";
    }

    // ───────────────────────── prueba gratis de 20 minutos ─────────────────────────
    // Aparte de la prueba de los temas de inicio (Trial): se puede tener una de cada tipo a la vez. Una sola vez por tema.
    // Los minutos solo cuentan con el reproductor abierto, y el tema no cambia mientras el carro se mueve.

    static final long TRY_MS = 20 * 60000L;

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("launcher", 0); }

    static boolean tryUsed(Context c, String id) { return p(c).getBoolean("try_used_rep_" + id, false); }
    static String trying(Context c) { String t = p(c).getString("try_rep", ""); return t.length() == 0 ? null : t; }
    static boolean trying(Context c, String id) { return id != null && id.equals(trying(c)); }
    static int tryLeftMin(Context c) { return (int) ((Math.max(0, p(c).getLong("try_rep_left", 0)) + 59999) / 60000); }

    static void tryStart(Context c, String id) {
        p(c).edit().putBoolean("try_used_rep_" + id, true).putString("try_rep", id).putLong("try_rep_left", TRY_MS).commit();
        tickAt = 0;
    }

    static void tryEnd(Context c) { p(c).edit().remove("try_rep").remove("try_rep_left").commit(); tickAt = 0; }

    /** Solo para la regresión: deja la prueba en estos milisegundos. */
    static void tryLeft(Context c, long ms) { p(c).edit().putLong("try_rep_left", ms).commit(); }

    private static long tickAt;

    /** Con el reproductor abierto, cada pocos segundos. true = se acabó el tiempo. */
    static boolean tryTick(Context c, boolean open) {
        if (trying(c) == null) return false;
        long now = SystemClock.uptimeMillis(), dt = tickAt == 0 ? 0 : Math.min(60000, now - tickAt);
        tickAt = open ? now : 0;
        long left = p(c).getLong("try_rep_left", 0);
        if (open && dt > 0) { left = Math.max(0, left - dt); p(c).edit().putLong("try_rep_left", left).apply(); }
        return left <= 0;
    }

    // ───────────────────────── colores de la carátula ─────────────────────────

    /**
     * Los colores que usan los temas, sacados de la carátula: c1 el que manda, c2 otro distinto y más oscuro, c3 el más claro;
     * k el acento sobre fondo oscuro, kd el acento sobre fondo claro, dk el fondo oscuro y lt el fondo claro.
     */
    static final class Pal {
        int c1, c2, c3, k, kd, dk, lt;

        int get(int role) { return role == 1 ? c1 : role == 2 ? c2 : role == 3 ? c3 : role == 4 ? k : role == 5 ? kd : role == 6 ? dk : role == 7 ? lt : role; }

        static Pal mix(Pal a, Pal b, float t) {
            Pal o = new Pal();
            o.c1 = lerp(a.c1, b.c1, t); o.c2 = lerp(a.c2, b.c2, t); o.c3 = lerp(a.c3, b.c3, t); o.k = lerp(a.k, b.k, t);
            o.kd = lerp(a.kd, b.kd, t); o.dk = lerp(a.dk, b.dk, t); o.lt = lerp(a.lt, b.lt, t);
            return o;
        }

        boolean same(Pal o) { return o != null && c1 == o.c1 && c2 == o.c2 && c3 == o.c3 && k == o.k && dk == o.dk; }
    }

    static int lerp(int a, int b, float t) {
        int r = 0;
        for (int sh = 24; sh >= 0; sh -= 8) {
            int x = a >>> sh & 255, y = b >>> sh & 255;
            r |= Math.round(x + (y - x) * t) << sh;
        }
        return r;
    }

    private static int hsv(float h, float s, float v) {
        return Color.HSVToColor(new float[]{(h % 360 + 360) % 360, Math.max(0, Math.min(1, s)), Math.max(0, Math.min(1, v))});
    }

    static float lum(int c) {
        double[] v = {Color.red(c) / 255.0, Color.green(c) / 255.0, Color.blue(c) / 255.0};
        for (int i = 0; i < 3; i++) v[i] = v[i] <= 0.03928 ? v[i] / 12.92 : Math.pow((v[i] + 0.055) / 1.055, 2.4);
        return (float) (0.2126 * v[0] + 0.7152 * v[1] + 0.0722 * v[2]);
    }

    /** Aclara (up) u oscurece el color, sin cambiarle el tono, hasta que se lea sobre un fondo oscuro (o claro). */
    private static int readable(float h, float s, float v, boolean up) {
        for (int i = 0; i < 30; i++) {
            float l = lum(hsv(h, s, v));
            if (up ? l >= 0.34f : l <= 0.13f) break;
            if (up) { if (v < 1) v = Math.min(1, v + 0.08f); else s -= 0.05f; }
            else { v -= 0.05f; }
        }
        return hsv(h, s, v);
    }

    static Pal palette(Bitmap b, int accent) {
        float[] w = new float[24], sat = new float[24], val = new float[24];
        float[] hx = new float[24], hy = new float[24];
        float total = 0, grey = 0, greyV = 0;
        if (b != null && !b.isRecycled()) try {
            Bitmap t = Bitmap.createScaledBitmap(b, 32, 32, true);
            int[] px = new int[32 * 32];
            t.getPixels(px, 0, 32, 0, 0, 32, 32);
            float[] q = new float[3];
            for (int c : px) {
                if (Color.alpha(c) < 128) continue;
                Color.colorToHSV(c, q);
                float m = q[1] * q[1] * (0.25f + q[2]);
                total += 1;
                if (q[1] < 0.16f || q[2] < 0.12f) { grey += 1; greyV += q[2]; continue; }
                int i = (int) (q[0] / 15) % 24;
                w[i] += m; sat[i] += q[1] * m; val[i] += q[2] * m;
                hx[i] += Math.cos(Math.toRadians(q[0])) * m; hy[i] += Math.sin(Math.toRadians(q[0])) * m;
            }
        } catch (Throwable ignored) { total = 0; }
        int best = -1;
        for (int i = 0; i < 24; i++) if (best < 0 || w[i] > w[best]) best = i;
        float sum = 0;
        for (float x : w) sum += x;
        Pal o = new Pal();
        if (total == 0) {                                  // sin carátula: con el color de acento del usuario
            float[] q = new float[3];
            Color.colorToHSV(accent, q);
            if (q[1] < 0.12f) { q[0] = 220; q[1] = 0.12f; }
            return make(o, q[0], q[1], Math.max(0.6f, q[2]), q[0] - 42, q[1], q[0] + 32, q[1]);
        }
        if (sum < total * 0.012f) {                        // en blanco y negro
            float v = grey > 0 ? greyV / grey : 0.5f;
            return make(o, 220, 0.07f, Math.max(0.55f, v), 232, 0.12f, 210, 0.04f);
        }
        float h1 = hue(hx[best], hy[best]), s1 = sat[best] / w[best], v1 = val[best] / w[best];
        int second = -1, third = -1;
        for (int i = 0; i < 24; i++) {
            if (w[i] < sum * 0.03f) continue;
            float d = dist(hue(hx[i], hy[i]), h1);
            if (d > 28 && (second < 0 || w[i] > w[second])) second = i;
        }
        for (int i = 0; i < 24; i++) {
            if (i == best || i == second || w[i] < sum * 0.02f) continue;
            if (third < 0 || val[i] / w[i] > val[third] / w[third]) third = i;
        }
        float h2 = second >= 0 ? hue(hx[second], hy[second]) : h1 - 34, s2 = second >= 0 ? sat[second] / w[second] : s1;
        float h3 = third >= 0 ? hue(hx[third], hy[third]) : h1 + 24, s3 = third >= 0 ? sat[third] / w[third] : s1 * 0.8f;
        return make(o, h1, Math.max(0.3f, s1), Math.max(0.5f, v1), h2, s2, h3, s3);
    }

    private static Pal make(Pal o, float h1, float s1, float v1, float h2, float s2, float h3, float s3) {
        o.c1 = hsv(h1, Math.min(0.92f, s1 * 1.05f), Math.min(1, v1 * 1.1f));
        o.c2 = hsv(h2, Math.min(0.9f, s2 * 1.1f), 0.55f);
        o.c3 = hsv(h3, Math.min(0.68f, s3), 0.98f);
        o.k = readable(h1, Math.min(0.75f, s1), 1f, true);
        o.kd = readable(h1, Math.min(0.95f, s1 * 1.2f), 0.72f, false);
        o.dk = hsv(h2, Math.min(0.7f, s2 * 0.9f), 0.16f);
        o.lt = hsv(h1, Math.min(0.15f, s1 * 0.2f), 0.985f);
        return o;
    }

    private static float hue(float x, float y) { return (float) ((Math.toDegrees(Math.atan2(y, x)) + 360) % 360); }
    private static float dist(float a, float b) { float d = Math.abs(a - b) % 360; return d > 180 ? 360 - d : d; }
}
