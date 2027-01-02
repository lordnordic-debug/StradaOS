package com.stradaos.launcher;

import android.annotation.TargetApi;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaDescription;
import android.media.MediaMetadata;
import android.media.session.MediaController;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.net.Uri;
import android.os.Bundle;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * 2.64, Android 5+: lo que la app de música deja hacer desde afuera (cola, adelantar, aleatorio, repetir) con la sesión que
 * muestra {@link MediaWatcher}. Solo se carga con SDK_INT >= 21. Anterior, siguiente y play/pausa NO pasan por aquí: siguen
 * por Main.mediaClick, que conoce los casos de cada pantalla.
 */
@TargetApi(21)
final class MsCtl {
    private MsCtl() { }

    // Lo que usan las apps hechas con MediaSessionCompat o Media3 (casi todas): banderas y órdenes de AndroidX
    private static final long CAN_REPEAT = 1L << 18, CAN_SHUFFLE = 1L << 21;
    private static final String SET_REPEAT = "android.support.v4.media.session.action.SET_REPEAT_MODE", ARG_REPEAT = "android.support.v4.media.session.action.ARGUMENT_REPEAT_MODE";
    private static final String SET_SHUFFLE = "android.support.v4.media.session.action.SET_SHUFFLE_MODE", ARG_SHUFFLE = "android.support.v4.media.session.action.ARGUMENT_SHUFFLE_MODE";

    private static long actions(MediaController c) {
        PlaybackState s = c == null ? null : c.getPlaybackState();
        return s == null ? 0 : s.getActions();
    }

    private static PlaybackState.CustomAction custom(MediaController c, String... words) {
        PlaybackState s = c == null ? null : c.getPlaybackState();
        if (s == null || s.getCustomActions() == null) return null;
        for (PlaybackState.CustomAction a : s.getCustomActions()) {
            String t = (a.getAction() + " " + a.getName()).toLowerCase(java.util.Locale.US);
            for (String w : words) if (t.contains(w)) return a;
        }
        return null;
    }

    static boolean canSeek() {
        try { return (actions(MediaWatcher.shown()) & PlaybackState.ACTION_SEEK_TO) != 0; } catch (Throwable e) { return false; }
    }

    static boolean seek(long ms) {
        try { MediaWatcher.shown().getTransportControls().seekTo(ms); return true; } catch (Throwable e) { return false; }
    }

    private static PlaybackState.CustomAction shuffleAction(MediaController c) { return custom(c, "shuffle", "aleator"); }
    private static PlaybackState.CustomAction repeatAction(MediaController c) { return custom(c, "repeat", "repetir", "loop"); }

    static boolean canShuffle() {
        try { MediaController c = MediaWatcher.shown(); return (actions(c) & CAN_SHUFFLE) != 0 || shuffleAction(c) != null; } catch (Throwable e) { return false; }
    }

    static boolean canRepeat() {
        try { MediaController c = MediaWatcher.shown(); return (actions(c) & CAN_REPEAT) != 0 || repeatAction(c) != null; } catch (Throwable e) { return false; }
    }

    /** mode: 0 apagado, 1 encendido. */
    static boolean shuffle(int mode) { return send(true, mode == 1 ? 1 : 0); }

    /** mode: 0 apagado, 1 toda la lista, 2 esta canción. (En AndroidX: 0 ninguno, 1 una, 2 todas.) */
    static boolean repeat(int mode) { return send(false, mode == 1 ? 2 : mode == 2 ? 1 : 0); }

    private static boolean send(boolean shuffle, int v) {
        try {
            MediaController c = MediaWatcher.shown();
            if ((actions(c) & (shuffle ? CAN_SHUFFLE : CAN_REPEAT)) != 0) {
                Bundle b = new Bundle();
                b.putInt(shuffle ? ARG_SHUFFLE : ARG_REPEAT, v);
                c.getTransportControls().sendCustomAction(shuffle ? SET_SHUFFLE : SET_REPEAT, b);
                return true;
            }
            PlaybackState.CustomAction a = shuffle ? shuffleAction(c) : repeatAction(c);
            if (a == null) return false;
            c.getTransportControls().sendCustomAction(a, a.getExtras());
            return true;
        } catch (Throwable e) { return false; }
    }

    static String pkg() { try { return MediaWatcher.shown().getPackageName(); } catch (Throwable e) { return ""; } }

    /** Lee la cola de la app y la deja en q (o null si no la comparte o no se encuentra la que suena). */
    static void read(SongQueue q, String title) {
        List<SongQueue.Item> out = null;
        int at = -1;
        try {
            MediaController c = MediaWatcher.shown();
            List<MediaSession.QueueItem> l = c == null ? null : c.getQueue();
            if (l != null && l.size() > 1) {
                PlaybackState s = c.getPlaybackState();
                long active = s == null ? -1 : s.getActiveQueueItemId();
                int byId = -1, byTitle = -1;
                int n = Math.min(l.size(), 400);
                out = new ArrayList<SongQueue.Item>(n);
                for (int i = 0; i < n; i++) {
                    MediaSession.QueueItem m = l.get(i);
                    MediaDescription d = m.getDescription();
                    SongQueue.Item x = new SongQueue.Item();
                    x.id = m.getQueueId();
                    x.title = d.getTitle() == null ? null : d.getTitle().toString();
                    x.artist = d.getSubtitle() == null ? null : d.getSubtitle().toString();
                    x.cover = d.getIconBitmap();
                    x.art = d.getIconUri() == null ? null : d.getIconUri().toString();
                    Bundle e = d.getExtras();
                    if (e != null) try { long ms = e.getLong(MediaMetadata.METADATA_KEY_DURATION, -1); if (ms > 0) x.ms = ms; } catch (Throwable ignored) { }
                    if (x.id == active && active != MediaSession.QueueItem.UNKNOWN_ID && byId < 0) byId = i;
                    if (byTitle < 0 && title != null && title.equals(x.title)) byTitle = i;
                    out.add(x);
                }
                // manda el puesto que dice la app si el título coincide; si no, el título (algunas dejan el puesto viejo)
                at = byId >= 0 && (byTitle < 0 || title != null && title.equals(out.get(byId).title)) ? byId : byTitle;
            }
        } catch (Throwable e) { out = null; }
        q.queue(at >= 0 ? out : null, at);
    }

    static boolean jump(long id) {
        try { MediaWatcher.shown().getTransportControls().skipToQueueItem(id); return true; } catch (Throwable e) { return false; }
    }

    /** Carátula de la cola (en un hilo aparte). Las de internet, solo si el usuario activó «Buscar carátulas en internet». */
    static Bitmap art(Context c, String uri, boolean online) {
        try {
            byte[] b = null;
            if (uri.startsWith("http")) { if (!online) return null; Net.init(c); b = Net.get(uri, 9000); }
            BitmapFactory.Options o = new BitmapFactory.Options();
            o.inJustDecodeBounds = true;
            decode(c, uri, b, o);
            if (o.outWidth <= 0) return null;
            int k = 1;
            while (Math.max(o.outWidth, o.outHeight) / (k * 2) >= 320) k *= 2;
            o = new BitmapFactory.Options();
            o.inSampleSize = k;
            return decode(c, uri, b, o);
        } catch (Throwable e) { return null; }
    }

    private static Bitmap decode(Context c, String uri, byte[] b, BitmapFactory.Options o) throws Exception {
        if (b != null) return BitmapFactory.decodeByteArray(b, 0, b.length, o);
        InputStream in = c.getContentResolver().openInputStream(Uri.parse(uri));
        try { return BitmapFactory.decodeStream(in, null, o); } finally { if (in != null) in.close(); }
    }
}
