package com.stradaos.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.SystemClock;

/**
 * Motohoras del vehículo: se acumulan mientras la pantalla está encendida (aprox. del tiempo con el
 * carro encendido en pantallas de auto) o, aunque la pantalla esté apagada, con el escáner OBD en
 * vivo y el motor en marcha (RPM > 400). Lo mueven {@link Main} (ticker propio + receptor de
 * pantalla) y {@link ObdService} con cada lectura del escáner. Se guarda en «engine_hours».
 */
public final class EngineHours {
    private static final float RPM_ON = 400f;
    private static final long SAVE_EVERY_MS = 60000L;

    private static long countingSince;
    private static long pendingMs;
    private static long lastSaveAt;
    private static boolean counting;

    private EngineHours() {}

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("launcher", Context.MODE_PRIVATE);
    }

    /** Horas totales (guardadas + lo pendiente de esta sesión). */
    static float hours(SharedPreferences p) {
        return p.getFloat("engine_hours", 0f) + pendingMs / 3600000f;
    }

    static float hours(Context c) { return hours(prefs(c)); }

    /** El escáner está en vivo y el motor gira (RPM recientes > 400). */
    static boolean engineOnObd() {
        return Obd.running() && Obd.status == Obd.LIVE && Obd.RPM.has()
            && Obd.RPM.value > RPM_ON
            && SystemClock.elapsedRealtime() - Obd.RPM.at <= 5000;
    }

    /**
     * ¿Hay que contar ahora? Con la pantalla encendida o con el escáner OBD en vivo y el motor en
     * marcha: lo que se cumpla primero (pueden ser las dos cosas a la vez).
     */
    static boolean shouldCount(boolean screenOn) {
        return screenOn || engineOnObd();
    }

    /**
     * Actualiza el contador. Llamar con cierta frecuencia (ticker, lecturas OBD, screen on/off).
     * @param screenOn pantalla encendida según el receptor de la actividad; desde el servicio OBD
     *                 se pasa false y solo cuenta el motor.
     */
    static synchronized void tick(Context c, boolean screenOn) {
        boolean want = shouldCount(screenOn);
        long now = SystemClock.elapsedRealtime();
        if (counting) {
            long dt = now - countingSince;
            if (dt > 0 && dt < 10 * 60000L) pendingMs += dt;   // ignora saltos absurdos (pausa profunda)
            countingSince = now;
        }
        if (want) {
            if (!counting) { counting = true; countingSince = now; }
        } else {
            counting = false;
        }
        if (pendingMs >= 5000L && (pendingMs >= 60000L || now - lastSaveAt > SAVE_EVERY_MS)) {
            flush(prefs(c));
        }
    }

    /** Fuerza guardar lo pendiente (onPause, screen off, etc.). */
    static synchronized void flush(SharedPreferences p) {
        if (pendingMs <= 0) { lastSaveAt = SystemClock.elapsedRealtime(); return; }
        float add = pendingMs / 3600000f;
        pendingMs = 0;
        lastSaveAt = SystemClock.elapsedRealtime();
        p.edit().putFloat("engine_hours", p.getFloat("engine_hours", 0f) + add).apply();
    }

    static synchronized void flush(Context c) { flush(prefs(c)); }

    /** Corrige el total (p. ej. el usuario escribe el valor del tablero o de un contador). */
    static synchronized void setHours(SharedPreferences p, float h) {
        pendingMs = 0;
        counting = false;
        p.edit().putFloat("engine_hours", Math.max(0f, h)).apply();
    }

    /**
     * Texto corto con minutos: «12 h 30 min», «200 h» (cuando los minutos son cero) o «35 min» (menos de
     * una hora). El contador tiene precisión de minutos, así que el redondeo es al minuto más cercano.
     */
    static String fmt(float hours) {
        long total = Math.round(Math.max(0f, hours) * 60f);
        long hh = total / 60, mm = total % 60;
        if (hh <= 0) return I18n.integer(mm) + " min";
        if (mm == 0) return I18n.integer(hh) + " h";
        return I18n.integer(hh) + " h " + I18n.integer(mm) + " min";
    }
}
