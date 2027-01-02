package com.stradaos.launcher;

import android.annotation.TargetApi;
import android.media.audiofx.DynamicsProcessing;

/** 2.64, Android 9+: el sonido de {@link Eq} con DynamicsProcessing. Solo se carga con SDK_INT >= 28. */
@TargetApi(28)
final class EqDyn {
    static final int BANDS = 32;
    private static final int CH = 2;
    private final DynamicsProcessing fx;
    private final float[] top = new float[BANDS], mid = new float[BANDS];

    EqDyn() {
        // puntos a la misma distancia al oído entre 20 Hz y 20 kHz; «top» es hasta dónde llega cada uno
        for (int i = 0; i < BANDS; i++) {
            top[i] = (float) (20 * Math.pow(1000, (i + 1) / (double) BANDS));
            mid[i] = (float) (20 * Math.pow(1000, (i + 0.5) / BANDS));
        }
        DynamicsProcessing.Config.Builder b = new DynamicsProcessing.Config.Builder(DynamicsProcessing.VARIANT_FAVOR_FREQUENCY_RESOLUTION, CH,
            true, BANDS, true, 1, false, 0, true);
        fx = new DynamicsProcessing(0, 0, b.build());
    }

    void set(Eq.Curve c, float vol) {
        float hi = 0;
        for (int i = 0; i < BANDS; i++) {
            float g = Eq.gainAt(mid[i], c, vol);
            hi = Math.max(hi, g);
            fx.setPreEqBandAllChannelsTo(i, new DynamicsProcessing.EqBand(true, top[i], g));
        }
        boolean night = Eq.fxOn[Eq.NIGHT];
        float n = Eq.fxV[Eq.NIGHT] / 100f;
        // modo noche: baja lo fuerte y sube un poco todo
        fx.setMbcBandAllChannelsTo(0, new DynamicsProcessing.MbcBand(night, 20000, 12, 220, night ? 1.5f + 4.5f * n : 1, -18 - 16 * n, 8, -90, 1, 0, night ? 3 + 7 * n : 0));
        float bal = Eq.fxOn[Eq.BAL] ? (Eq.fxV[Eq.BAL] - 50) / 50f : 0, pre = Eq.pre();
        fx.setInputGainbyChannel(0, pre + side(-bal));
        fx.setInputGainbyChannel(1, pre + side(bal));
        boolean lim = Eq.fxOn[Eq.LIMIT];
        float th = lim ? -(100 - Eq.fxV[Eq.LIMIT]) / 10f : -0.1f;
        // aun apagado, un freno a tope evita que una curva muy alta se distorsione
        fx.setLimiterAllChannelsTo(new DynamicsProcessing.Limiter(true, lim || hi + pre > 0.5f, 0, 1, 60, lim ? 20 : 10, th, 0));
        fx.setEnabled(true);
        if (!fx.hasControl()) throw new IllegalStateException("otra app tiene el control");
    }

    /** dB del lado que se baja: 0 al medio, −40 al extremo. */
    private static float side(float b) { return b >= 0 ? 0 : (float) Math.max(-40, 20 * Math.log10(Math.max(0.01, 1 + b))); }

    void release() { try { fx.setEnabled(false); } catch (Throwable ignored) { } try { fx.release(); } catch (Throwable ignored) { } }
}
