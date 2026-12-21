package com.falso.zlink;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.session.MediaSession;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.util.Log;
import android.view.KeyEvent;

/**
 * 2.54 r2, solo para la regresión: imita a Z-Link (com.zjinnova.zlink). Abre una sesión multimedia ACTIVA y VACÍA (sin
 * estado ni canción) y, con «sonido=1», reproduce silencio por STREAM_MUSIC desde un servicio en primer plano. Anota en
 * el registro (etiqueta ZLINKFALSO) los botones que le llegan. Uso:
 *   am start -n com.falso.zlink/.Z --es sonido 1|0     am start -n com.falso.zlink/.Z --es fin 1
 */
public class Z extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Intent i = new Intent(this, S.class);
        i.putExtras(getIntent());
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(i); else startService(i);
        finish();
    }

    public static class S extends Service {
        static MediaSession session;
        static AudioTrack track;
        static volatile boolean on;

        @Override public IBinder onBind(Intent i) { return null; }

        @Override public int onStartCommand(Intent i, int f, int id) {
            Notification.Builder nb;
            if (Build.VERSION.SDK_INT >= 26) {
                NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                nm.createNotificationChannel(new NotificationChannel("z", "ZLINK", NotificationManager.IMPORTANCE_LOW));
                nb = new Notification.Builder(this, "z");
            } else nb = new Notification.Builder(this);
            Notification n = nb.setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("ZLINK").setContentText("Conectado").build();
            if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, 2 /* MEDIA_PLAYBACK */); else startForeground(1, n);
            if (i != null && "1".equals(i.getStringExtra("fin"))) { stopAll(); stopSelf(); return START_NOT_STICKY; }
            if (session == null) {
                session = new MediaSession(this, "zlink");
                session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
                session.setCallback(new MediaSession.Callback() {
                    @Override public boolean onMediaButtonEvent(Intent e) {
                        KeyEvent k = e.getParcelableExtra(Intent.EXTRA_KEY_EVENT);
                        if (k != null && k.getAction() == KeyEvent.ACTION_DOWN) Log.i("ZLINKFALSO", getPackageName() + ": tecla " + k.getKeyCode());
                        return true;
                    }
                    @Override public void onSkipToNext() { Log.i("ZLINKFALSO", getPackageName() + ": control siguiente"); }
                    @Override public void onSkipToPrevious() { Log.i("ZLINKFALSO", getPackageName() + ": control anterior"); }
                    @Override public void onPlay() { Log.i("ZLINKFALSO", getPackageName() + ": control play"); }
                    @Override public void onPause() { Log.i("ZLINKFALSO", getPackageName() + ": control pausa"); }
                });
                // 2.54.1: «estado=pausa» = una app con una canción vieja en pausa (sesión CON datos), como la que se
                // quedaba con los botones en la pantalla de Phil
                if (i != null && "pausa".equals(i.getStringExtra("estado"))) {
                    session.setPlaybackState(new android.media.session.PlaybackState.Builder()
                        .setState(android.media.session.PlaybackState.STATE_PAUSED, 0, 1f)
                        .setActions(android.media.session.PlaybackState.ACTION_PLAY_PAUSE | android.media.session.PlaybackState.ACTION_SKIP_TO_NEXT
                            | android.media.session.PlaybackState.ACTION_SKIP_TO_PREVIOUS).build());
                    session.setMetadata(new android.media.MediaMetadata.Builder()
                        .putString(android.media.MediaMetadata.METADATA_KEY_TITLE, "Cancion vieja")
                        .putString(android.media.MediaMetadata.METADATA_KEY_ARTIST, "App vieja").build());
                }
                session.setActive(true);   // sin setPlaybackState ni setMetadata: vacía, como la de Z-Link
                Log.i("ZLINKFALSO", getPackageName() + ": sesión activa");
            }
            String s = i != null ? i.getStringExtra("sonido") : null;
            if ("1".equals(s)) startSound(); else if ("0".equals(s)) stopSound();
            return START_NOT_STICKY;
        }

        private void startSound() {
            if (on) return;
            on = true;
            new Thread(new Runnable() { public void run() {
                try {
                    int min = AudioTrack.getMinBufferSize(44100, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
                    track = new AudioTrack(AudioManager.STREAM_MUSIC, 44100, AudioFormat.CHANNEL_OUT_MONO,
                            AudioFormat.ENCODING_PCM_16BIT, Math.max(min, 8820), AudioTrack.MODE_STREAM);
                    track.play();
                    Log.i("ZLINKFALSO", "sonido: " + track.getPlayState());
                    short[] z = new short[2205];
                    while (on) track.write(z, 0, z.length);
                    track.stop(); track.release(); track = null;
                } catch (Throwable e) { Log.i("ZLINKFALSO", "sonido falló: " + e); on = false; }
            }}, "zlink-sonido").start();
        }

        private void stopSound() { on = false; }

        private void stopAll() {
            stopSound();
            if (session != null) { session.setActive(false); session.release(); session = null; }
            Log.i("ZLINKFALSO", "fin");
        }
    }
}
