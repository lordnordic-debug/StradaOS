package com.stradaos.launcher

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Necesario para leer las sesiones multimedia en Android 5+ (el usuario lo activa en "Acceso a notificaciones"). */
class MediaListener : NotificationListenerService() {
    override fun onListenerConnected() {
        connected = true
        MediaWatcher.kick(this)
        try {
            Projection.clear()
            val a = activeNotifications
            if (a != null) for (n in a) note(n)
        } catch (_: Throwable) {
        }
    }

    override fun onListenerDisconnected() {
        connected = false
        Projection.clear()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        try {
            note(sbn)
        } catch (_: Throwable) {
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        try {
            val p = sbn.packageName
            if (!Projection.isProjection(p)) return
            val a = activeNotifications
            var still = false
            var media = false
            if (a != null) for (n in a) {
                if (p == n.packageName) {
                    still = true
                    if (isMedia(n)) media = true
                }
            }
            if (!still) Projection.any.remove(p)
            if (!media) Projection.media.remove(p)
        } catch (_: Throwable) {
            Projection.any.remove(sbn.packageName)
            Projection.media.remove(sbn.packageName)
        }
    }

    companion object {
        @JvmField
        var connected = false

        @JvmStatic
        fun isMedia(n: StatusBarNotification): Boolean = try {
            n.notification.extras.containsKey(Notification.EXTRA_MEDIA_SESSION)
        } catch (_: Throwable) {
            false
        }

        /** 2.30 (#50): anota las apps de Android Auto / CarPlay con notificación (ver Projection). */
        private fun note(n: StatusBarNotification) {
            val p = n.packageName
            if (!Projection.isProjection(p)) return
            Projection.any.add(p)
            if (isMedia(n)) Projection.media.add(p)
        }
    }
}
