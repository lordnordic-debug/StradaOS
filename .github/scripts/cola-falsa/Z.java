package com.falso.cola;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.os.SystemClock;
import android.util.Log;

import java.util.ArrayList;
import java.util.List;

/**
 * 2.64, solo para la regresión: una app de música que comparte su cola, deja adelantar y atiende aleatorio y repetir como lo
 * hacen las apps con MediaSessionCompat / Media3. Anota lo que le llega con la etiqueta COLAFALSA.
 *   am start -n com.falso.cola/.Z --es cola 1|0 (0 = no comparte la cola ni deja adelantar)     --es fin 1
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
        static int at = 2;
        static boolean suena = true, cola = true;
        static long pos, posAt;

        @Override public IBinder onBind(Intent i) { return null; }

        static void log(String m) { Log.i("COLAFALSA", m); }

        static Bitmap dibujo(int i) {
            Bitmap b = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            int[] k = {0xFFE0525A, 0xFF14B8A6, 0xFF7A3CFF, 0xFFFF9F1C, 0xFF2D7FF9, 0xFF3DDC84};
            c.drawColor(k[i % 6]);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setColor(0xFF101217); c.drawCircle(150, 170, 90, p);
            p.setColor(0xFFFFFFFF); p.setTextSize(110); p.setTextAlign(Paint.Align.CENTER); c.drawText(String.valueOf(i + 1), 150, 210, p);
            return b;
        }

        void estado() {
            long a = PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS;
            if (cola) a |= PlaybackState.ACTION_SEEK_TO | PlaybackState.ACTION_SKIP_TO_QUEUE_ITEM | 1L << 18 | 1L << 21;
            session.setPlaybackState(new PlaybackState.Builder().setState(suena ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED, pos, 1f)
                .setActions(a).setActiveQueueItemId(cola ? 100 + at : MediaSession.QueueItem.UNKNOWN_ID).build());
        }

        void cancion(int n) {
            at = (n + 6) % 6; pos = 0;
            session.setMetadata(new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, "Cola " + (at + 1)).putString(MediaMetadata.METADATA_KEY_ARTIST, "Grupo " + (at + 1))
                .putLong(MediaMetadata.METADATA_KEY_DURATION, 200000).putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, dibujo(at)).build());
            estado();
        }

        @Override public int onStartCommand(Intent i, int f, int id) {
            Notification.Builder nb;
            if (Build.VERSION.SDK_INT >= 26) {
                ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(new NotificationChannel("z", "COLA", NotificationManager.IMPORTANCE_LOW));
                nb = new Notification.Builder(this, "z");
            } else nb = new Notification.Builder(this);
            Notification n = nb.setSmallIcon(android.R.drawable.ic_media_play).setContentTitle("COLA").setContentText("Sonando").build();
            if (Build.VERSION.SDK_INT >= 29) startForeground(1, n, 2); else startForeground(1, n);
            if (i != null && "1".equals(i.getStringExtra("fin"))) { if (session != null) { session.release(); session = null; } stopForeground(true); stopSelf(); return START_NOT_STICKY; }
            if (i != null && i.hasExtra("cola")) cola = "1".equals(i.getStringExtra("cola"));
            if (session == null) {
                session = new MediaSession(this, "cola");
                session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
                session.setCallback(new MediaSession.Callback() {
                    @Override public void onSkipToNext() { log("siguiente"); cancion(at + 1); }
                    @Override public void onSkipToPrevious() { log("anterior"); cancion(at - 1); }
                    @Override public void onSkipToQueueItem(long q) { log("salto " + (q - 99)); cancion((int) q - 100); }
                    @Override public void onPlay() { log("play"); suena = true; estado(); }
                    @Override public void onPause() { log("pausa"); suena = false; estado(); }
                    @Override public void onSeekTo(long p) { log("mover " + p / 1000); pos = p; estado(); }
                    @Override public void onCustomAction(String a, Bundle x) {
                        log("orden " + a.substring(a.lastIndexOf('.') + 1) + " " + (x == null ? "" : x.getInt("android.support.v4.media.session.action.ARGUMENT_REPEAT_MODE", -1) + "/" + x.getInt("android.support.v4.media.session.action.ARGUMENT_SHUFFLE_MODE", -1)));
                    }
                });
                session.setActive(true);
            }
            List<MediaSession.QueueItem> q = new ArrayList<MediaSession.QueueItem>();
            for (int k = 0; k < 6; k++) q.add(new MediaSession.QueueItem(new MediaDescription.Builder().setMediaId("m" + k).setTitle("Cola " + (k + 1)).setSubtitle("Grupo " + (k + 1)).setIconBitmap(Bitmap.createScaledBitmap(dibujo(k), 120, 120, true)).build(), 100 + k));
            session.setQueue(cola ? q : null);
            cancion(at);
            log("lista, cola " + cola);
            return START_NOT_STICKY;
        }
    }
}
