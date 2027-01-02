package com.stradaos.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.media.audiofx.Equalizer;
import android.media.audiofx.Virtualizer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

/**
 * 2.64: ecualizador de StradaOS (gratis para todos). Viene APAGADO: sin encenderlo no se crea ningún efecto y el sonido de
 * la pantalla queda como siempre.
 *
 * Actúa sobre la salida de sonido de Android (sesión 0): la música de las apps, USB por una app, Android Auto y CarPlay si
 * suenan por Android. El Bluetooth, la radio o el AUX que suenan por la placa no pasan por Android: ahí manda el
 * ecualizador de la pantalla.
 *
 * Android 9 o más nuevo: {@link EqDyn} (DynamicsProcessing), con 32 puntos para dibujar la curva tal cual, balance, limitador
 * y modo noche. En los anteriores, {@link Equalizer} con las bandas que traiga el equipo (casi siempre 5): la misma curva,
 * leída en cada una de esas bandas. Cada fuente (Bluetooth, USB y apps, Android Auto) guarda su propio sonido.
 */
final class Eq {
    private Eq() { }

    static final int N = 10;
    static final float[] F0 = {31, 62, 125, 250, 500, 1000, 2000, 4000, 8000, 16000};
    static final float MAX = 12;
    static final String FLAT = "Plano", CUSTOM = "Personalizado";
    static final String[] PRESETS = {"Plano", "Urbano", "Vallenato", "Salsa", "Rock", "Pop", "Electrónica", "Clásica", "Jazz", "Voz y pódcast", "Más graves", "De noche"};
    private static final float[][] GAINS = {
        {0, 0, 0, 0, 0, 0, 0, 0, 0, 0}, {6, 7, 5, 1, -1, 0, 1, 2, 3, 3}, {1, 2, 3, 2, 1, 2, 4, 4, 3, 2}, {2, 3, 2, 0, 1, 2, 3, 4, 4, 3},
        {5, 4, 2, 0, -1, 0, 2, 3, 4, 4}, {-1, 1, 3, 4, 3, 1, 0, 1, 2, 2}, {6, 5, 2, 0, -2, 0, 1, 3, 5, 5}, {3, 2, 1, 0, 0, 0, -1, 1, 2, 3},
        {3, 2, 1, 2, -1, -1, 0, 1, 3, 3}, {-5, -4, -1, 2, 4, 5, 4, 2, 0, -2}, {8, 7, 5, 2, 0, 0, 0, 0, 0, 0}, {-3, -2, 0, 2, 3, 3, 2, 1, -1, -2}};

    /** Fuentes: cada una con su sonido. */
    static final int BT = 0, APPS = 1, AA = 2;
    static final String[] SOURCES = {"Bluetooth", "USB y apps", "Android Auto"};

    // efectos
    static final int BASS = 0, LOUD = 1, WIDE = 2, BAL = 3, PRE = 4, LIMIT = 5, NIGHT = 6, SPEED = 7;
    static final String[] FX = {"Refuerzo de graves", "Sonoridad", "Sonido envolvente", "Balance", "Ganancia", "Limitador", "Modo noche", "Según la velocidad"};
    static final String[] FX_D = {"Más golpe abajo", "Cuerpo a volumen bajo", "Abre el estéreo", "Izquierda y derecha", "Nivel de entrada", "Evita la distorsión",
        "Iguala lo fuerte y lo suave", "Sube al ir más rápido"};
    private static final int[] FX_V = {45, 60, 30, 50, 50, 80, 50, 40};

    /** Una curva: ganancia, frecuencia y ancho de cada banda. */
    static final class Curve {
        float[] g = new float[N], f = F0.clone(), q = new float[N];
        String name = FLAT;
        Curve() { java.util.Arrays.fill(q, 1); }
        Curve copy() { Curve c = new Curve(); c.g = g.clone(); c.f = f.clone(); c.q = q.clone(); c.name = name; return c; }

        /** dB de la curva en esa frecuencia (las bandas se suman; cada una es una campana de ancho 1/Q). */
        float at(double hz) {
            double a = 0;
            for (int i = 0; i < N; i++) {
                if (g[i] == 0) continue;
                double z = Math.log(hz / f[i]) / Math.log(2) * q[i] * 1.15;
                a += g[i] * Math.exp(-z * z);
            }
            return (float) a;
        }

        JSONObject json() throws Exception {
            JSONObject o = new JSONObject().put("n", name);
            o.put("g", arr(g)); o.put("f", arr(f)); o.put("q", arr(q));
            return o;
        }
        static Curve from(JSONObject o) {
            Curve c = new Curve();
            if (o == null) return c;
            c.name = o.optString("n", FLAT);
            read(o.optJSONArray("g"), c.g, -MAX, MAX); read(o.optJSONArray("f"), c.f, 20, 20000); read(o.optJSONArray("q"), c.q, 0.25f, 8);
            return c;
        }
        private static JSONArray arr(float[] v) throws Exception { JSONArray a = new JSONArray(); for (float x : v) a.put(Math.round(x * 100) / 100.0); return a; }
        private static void read(JSONArray a, float[] v, float lo, float hi) {
            if (a == null || a.length() != v.length) return;
            for (int i = 0; i < v.length; i++) { double d = a.optDouble(i, v[i]); if (!Double.isNaN(d)) v[i] = (float) Math.max(lo, Math.min(hi, d)); }
        }
    }

    static Curve preset(String name) {
        for (int i = 0; i < PRESETS.length; i++) if (PRESETS[i].equals(name)) { Curve c = new Curve(); c.g = GAINS[i].clone(); c.name = name; return c; }
        return null;
    }

    // ───────────────────────── lo guardado ─────────────────────────

    static boolean on;
    /** [fuente][0 = A, 1 = B] */
    static final Curve[][] curves = new Curve[3][2];
    static final int[] ab = new int[3];
    static final Curve[] mine = new Curve[3];
    static final boolean[] fxOn = new boolean[8];
    static final int[] fxV = FX_V.clone();
    /** La fuente que suena ahora. */
    static int source = APPS;
    private static boolean loaded;
    private static Context app;

    private static SharedPreferences p() { return app.getSharedPreferences("launcher", 0); }

    static void load(Context c) {
        if (loaded) return;
        app = c.getApplicationContext();
        reload(c);
    }

    /** También después de restaurar una copia. */
    static void reload(Context c) {
        app = c.getApplicationContext();
        loaded = true;
        JSONObject o = null;
        try { String t = p().getString("eq_state", null); if (t != null) o = new JSONObject(t); } catch (Throwable ignored) { }
        on = p().getBoolean("eq_on", false);
        for (int i = 0; i < 3; i++) {
            for (int k = 0; k < 2; k++) curves[i][k] = Curve.from(o == null ? null : o.optJSONObject("c" + i + k));
            ab[i] = o == null ? 0 : o.optInt("ab" + i, 0) & 1;
            mine[i] = o == null || o.optJSONObject("m" + i) == null ? null : Curve.from(o.optJSONObject("m" + i));
        }
        for (int i = 0; i < 8; i++) { fxOn[i] = o != null && o.optBoolean("x" + i, false); fxV[i] = o == null ? FX_V[i] : Math.max(0, Math.min(100, o.optInt("v" + i, FX_V[i]))); }
    }

    static void save() {
        try {
            JSONObject o = new JSONObject();
            for (int i = 0; i < 3; i++) {
                for (int k = 0; k < 2; k++) o.put("c" + i + k, curves[i][k].json());
                o.put("ab" + i, ab[i]);
                if (mine[i] != null) o.put("m" + i, mine[i].json());
            }
            for (int i = 0; i < 8; i++) { o.put("x" + i, fxOn[i]); o.put("v" + i, fxV[i]); }
            p().edit().putString("eq_state", o.toString()).putBoolean("eq_on", on).apply();
        } catch (Throwable e) { Guard.log("Ecualizador, guardar: " + e); }
    }

    static Curve cur(int src) { return curves[src][ab[src]]; }

    // ───────────────────────── sonido ─────────────────────────

    private static EqDyn dyn;
    private static Equalizer old;
    private static Virtualizer wide;
    private static boolean wideBad;
    private static String state = "apagado";
    private static int fails;
    /** Solo la regresión: 1 = como si Android fuera anterior al 9; 2 = como si la pantalla no dejara. */
    static int test;
    private static final Handler ui = new Handler(Looper.getMainLooper());

    /** ¿Este equipo tiene balance, limitador y modo noche? */
    static boolean full() { return Build.VERSION.SDK_INT >= 28 && test != 1 && !dynBad; }
    private static boolean dynBad;
    static boolean usable(int fx) { return fx == WIDE ? !wideBad : fx == BAL || fx == LIMIT || fx == NIGHT ? full() : true; }
    /** La pantalla no dejó crear ningún efecto. */
    static boolean blocked() { return on && dyn == null && old == null && fails > 0; }

    static float volume() {
        try {
            AudioManager am = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
            return am.getStreamVolume(AudioManager.STREAM_MUSIC) / (float) Math.max(1, am.getStreamMaxVolume(AudioManager.STREAM_MUSIC));
        } catch (Throwable e) { return 0.5f; }
    }

    /** Lo que se le suma al sonido en esa frecuencia: la curva de la fuente, los graves y la sonoridad. */
    static float gainAt(double hz, Curve c, float vol) {
        float g = Math.max(-MAX, Math.min(MAX, c.at(hz)));
        if (fxOn[BASS]) { double z = Math.log(hz / 90) / Math.log(2); g += 9f * fxV[BASS] / 100f * (float) (1 / (1 + Math.exp(z * 3))); }
        if (fxOn[LOUD]) {
            float k = fxV[LOUD] / 100f * Math.max(0, 1 - vol);
            g += 9f * k * (float) (1 / (1 + Math.exp(Math.log(hz / 130) / Math.log(2) * 2.4)));
            g += 5f * k * (float) (1 / (1 + Math.exp(-Math.log(hz / 7000) / Math.log(2) * 2.4)));
        }
        return Math.max(-18, Math.min(18, g));
    }

    static float pre() { return fxOn[PRE] ? (fxV[PRE] - 50) / 50f * 12 : 0; }

    private static final Runnable applyRun = new Runnable() { public void run() { applyNow(); } };

    /** Aplica lo que haya guardado en memoria (como mucho cada 60 ms: al arrastrar llegan muchos cambios). */
    static void apply() { ui.removeCallbacks(applyRun); ui.postDelayed(applyRun, 60); }

    static void applyNow() {
        if (app == null) return;
        ui.removeCallbacks(applyRun);
        if (!on) { release(); state = "apagado"; return; }
        if (test == 2) { release(); fails = 1; state = "la pantalla no lo permite (prueba)"; return; }
        Curve c = cur(source);
        float vol = volume();
        try {
            if (full()) try {
                if (dyn == null) { closeOld(); dyn = new EqDyn(); }
                dyn.set(c, vol);
                state = "DynamicsProcessing, " + EqDyn.BANDS + " puntos";
                fails = 0;
            } catch (Throwable e) {
                // algunos equipos con Android 9+ no lo traen: se sigue con el ecualizador de siempre
                Guard.note("Ecualizador: " + e);
                if (dyn != null) { dyn.release(); dyn = null; }
                dynBad = true;
            }
            if (!full()) {
                if (old == null) { old = new Equalizer(0, 0); }
                short n = old.getNumberOfBands();
                short[] lim = old.getBandLevelRange();
                for (short i = 0; i < n; i++) {
                    int[] r = old.getBandFreqRange(i);
                    double a = Math.max(20, r[0] / 1000.0), b = Math.min(20000, Math.max(a * 1.1, r[1] / 1000.0)), sum = 0;
                    for (int k = 0; k < 5; k++) sum += gainAt(a * Math.pow(b / a, (k + 0.5) / 5), c, vol);
                    int mb = Math.round((float) (sum / 5 + pre()) * 100);
                    old.setBandLevel(i, (short) Math.max(lim[0], Math.min(lim[1], mb)));
                }
                old.setEnabled(true);
                state = "Equalizer, " + n + " bandas";
                fails = 0;
            }
        } catch (Throwable e) {
            fails++;
            closeOld();
            state = "no se pudo: " + e.getClass().getSimpleName() + " " + e.getMessage();
            Guard.note("Ecualizador: " + e);
        }
        virt();
        if (app.getPackageName().endsWith(".debug")) android.util.Log.i("StradaCaso", "eq " + report());
    }

    private static void virt() {
        if (!fxOn[WIDE] || wideBad) { if (wide != null) { try { wide.release(); } catch (Throwable ignored) { } wide = null; } return; }
        try {
            if (wide == null) wide = new Virtualizer(0, 0);
            if (wide.getStrengthSupported()) wide.setStrength((short) (fxV[WIDE] * 10));
            wide.setEnabled(true);
        } catch (Throwable e) {
            wideBad = true;
            Guard.note("Sonido envolvente: " + e);
            if (wide != null) try { wide.release(); } catch (Throwable ignored) { }
            wide = null;
        }
    }

    private static void closeOld() { if (old != null) { try { old.release(); } catch (Throwable ignored) { } old = null; } }

    /** Suelta todo: el sonido vuelve a ser el de la pantalla. */
    static void release() {
        ui.removeCallbacks(applyRun);
        if (dyn != null) { dyn.release(); dyn = null; }
        closeOld();
        if (wide != null) { try { wide.release(); } catch (Throwable ignored) { } wide = null; }
    }

    static void setSource(int s) { if (s == source) return; source = s; if (on) apply(); }

    /** El volumen cambió: la sonoridad depende de él. */
    static void volumeMoved() { if (on && fxOn[LOUD]) apply(); }

    static String report() {
        Curve c = cur(source);
        StringBuilder b = new StringBuilder(on ? "encendido" : "apagado").append(" · ").append(state).append(" · ").append(SOURCES[source]).append(" · ").append(c.name).append(" [");
        for (int i = 0; i < N; i++) b.append(i > 0 ? " " : "").append(String.format(Locale.US, "%.1f", c.g[i]));
        b.append("]");
        for (int i = 0; i < 8; i++) if (fxOn[i]) b.append(" · ").append(FX[i]).append(' ').append(fxV[i]);
        return b.toString();
    }
}
