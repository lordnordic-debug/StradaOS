package com.stradaos.launcher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder

/**
 * Mantiene vivo el monitor OBD ([Obd]) mientras se usan otras apps: servicio en primer plano con una
 * notificación que muestra temperatura, voltaje y RPM (al tocarla se abre el panel del vehículo). Se apaga en Ajustes →
 * Tu vehículo → Escáner OBD-II.
 */
class ObdService : Service(), Obd.Listener {
    private var lastNotif = 0L

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        I18n.init(this, Obd.prefs(this)) // por si Android reinició el servicio sin abrir StradaOS
        startForeground(ID, build())
        Obd.addListener(this)
        Obd.start(this)
        return START_STICKY
    }

    override fun onDestroy() {
        Obd.removeListener(this)
        Obd.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onObd() {
        val now = System.currentTimeMillis()
        if (now - lastNotif < 3000) return // la notificación no necesita cada lectura
        lastNotif = now
        try {
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(ID, build())
        } catch (_: Throwable) {
        }
    }

    @Suppress("DEPRECATION")
    private fun build(): Notification {
        val b: Notification.Builder
        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(CHANNEL) == null) {
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, I18n.t("Monitor del vehículo"), NotificationManager.IMPORTANCE_LOW)
                )
            }
            b = Notification.Builder(this, CHANNEL)
        } else {
            b = Notification.Builder(this)
        }
        val open = Intent(this, Main::class.java)
            .putExtra("vehiculo", true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) // abre el panel del vehículo
        val pi = PendingIntent.getActivity(
            this, 0, open,
            if (Build.VERSION.SDK_INT >= 23) PendingIntent.FLAG_IMMUTABLE else 0
        )
        b.setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(I18n.t("Monitor del vehículo"))
            .setContentText(Obd.summary())
            .setContentIntent(pi)
            .setOngoing(true)
        return if (Build.VERSION.SDK_INT >= 16) b.build() else b.getNotification()
    }

    companion object {
        private const val ID = 7311
        private const val CHANNEL = "obd"

        @JvmStatic
        fun start(c: Context) {
            val i = Intent(c, ObdService::class.java)
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i) else c.startService(i)
        }

        @JvmStatic
        fun stop(c: Context) {
            c.stopService(Intent(c, ObdService::class.java))
        }
    }
}
