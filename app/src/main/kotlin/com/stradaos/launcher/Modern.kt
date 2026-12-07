package com.stradaos.launcher

import android.Manifest
import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import java.util.ArrayList

/** Funciones de Android 6+ (solo se llaman cuando el equipo las tiene). */
object Modern {

    /** Pide los permisos que el launcher necesita (Android 6+). Devuelve true si ya estaban todos. */
    @JvmStatic
    fun ensurePermissions(a: Activity, req: Int): Boolean {
        val need = ArrayList<String>()
        var all = if (android.os.Build.VERSION.SDK_INT >= 33)
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, "android.permission.READ_MEDIA_IMAGES")
        else
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.READ_EXTERNAL_STORAGE)
        // Versión Play: en Android 11+ los archivos se eligen con el selector de Android (sin permisos de almacenamiento;
        // Play no deja a un launcher los de fotos y videos). Android 6 a 10 sigue leyendo la memoria como siempre.
        if (Canal.PLAY) all = if (android.os.Build.VERSION.SDK_INT >= 30)
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        else
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.READ_EXTERNAL_STORAGE)
        for (p in all) if (a.checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) need.add(p)
        // Versión Play (targetSdk 36): Android 12+ pide aparte el Bluetooth (música, escáner OBD-II) y Android 13+ las
        // notificaciones (la del monitor del vehículo). La de GitHub (targetSdk 28) los tiene al instalar.
        if (Canal.PLAY) {
            val more = ArrayList<String>()
            if (android.os.Build.VERSION.SDK_INT >= 31) more.add("android.permission.BLUETOOTH_CONNECT")
            if (android.os.Build.VERSION.SDK_INT >= 33) more.add("android.permission.POST_NOTIFICATIONS")
            for (p in more) if (a.checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) need.add(p)
        }
        if (need.isEmpty()) return true
        a.requestPermissions(need.toTypedArray(), req)
        return false
    }

    /** ¿Están dados estos permisos? Antes de Android 6 se dan al instalar: siempre true. */
    @JvmStatic
    fun hasPermissions(a: Activity, vararg perms: String): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 23) return true
        for (p in perms) if (a.checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) return false
        return true
    }

    @JvmStatic
    fun requestPermissions(a: Activity, req: Int, vararg perms: String) {
        if (android.os.Build.VERSION.SDK_INT < 23) return
        a.requestPermissions(perms, req)
    }

    /** Android 8+: permiso por app para instalar APKs. */
    @JvmStatic
    fun canInstall(a: Activity): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 26) return true
        if (a.packageManager.canRequestPackageInstalls()) return true
        try {
            a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.packageName))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (ignored: Throwable) {
        }
        return false
    }

    /** Android 7+: el permiso está dado pero el sistema no conectó el lector (pasa en algunas pantallas): pedirlo otra vez. */
    @JvmStatic
    fun rebindListener(c: Context) {
        if (android.os.Build.VERSION.SDK_INT < 24) return
        try {
            android.service.notification.NotificationListenerService.requestRebind(
                ComponentName(c, MediaListener::class.java))
        } catch (ignored: Throwable) {
        }
    }

    @JvmStatic
    fun notificationAccess(c: Context): Boolean {
        val s = Settings.Secure.getString(c.contentResolver, "enabled_notification_listeners")
        return s != null && s.contains(c.packageName)
    }

    /** «Mostrar sobre otras apps» (Android 6+): en Android 10+ es lo que deja abrirse solo al encender (2.47). */
    @JvmStatic
    fun canOverlay(c: Context): Boolean {
        try {
            return android.os.Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c)
        } catch (e: Throwable) {
            return true
        }
    }

    /** Android 10+: ventana del sistema «¿Usar StradaOS como app de inicio?». Devuelve false si no se pudo pedir. */
    @JvmStatic
    fun requestHomeRole(a: Activity, req: Int): Boolean {
        if (android.os.Build.VERSION.SDK_INT < 29) return false
        val rm = a.getSystemService(android.app.role.RoleManager::class.java)
        if (rm == null || !rm.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME)) return false
        a.startActivityForResult(rm.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME), req)
        return true
    }

    /** 2.31: nombre del producto USB (Android 5+), para mostrar el cable del escáner. */
    @JvmStatic
    fun usbProductName(d: android.hardware.usb.UsbDevice): String? {
        return d.productName
    }

    /** 2.35: la miniatura que Android ya tiene hecha de un video (Android 10+, API 29). */
    @JvmStatic
    @Throws(java.io.IOException::class)
    fun videoThumb(c: android.content.Context, id: Long, w: Int, h: Int): android.graphics.Bitmap? {
        return c.contentResolver.loadThumbnail(android.content.ContentUris.withAppendedId(
            android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id), android.util.Size(w, h), null)
    }

    /** 2.35: cuadro de un video ya achicado (Android 8.1+, API 27): no arma la imagen a tamaño completo en memoria. */
    @JvmStatic
    fun scaledFrame(r: android.media.MediaMetadataRetriever, us: Long, w: Int, h: Int): android.graphics.Bitmap? {
        return r.getScaledFrameAtTime(us, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC, w, h)
    }

    /** 2.35 r5: tamaño máximo que declara un decodificador de video (Android 5+, API 21), p. ej. «≤1920×1088». */
    @JvmStatic
    fun videoMax(c: android.media.MediaCodecInfo.CodecCapabilities): String {
        val v = c.videoCapabilities ?: return ""
        return "≤" + v.supportedWidths.upper + "×" + v.supportedHeights.upper
    }

    /** 2.35 r5: ¿el decodificador declara que puede con ese tamaño? (Android 5+, API 21) */
    @JvmStatic
    fun videoSizeOk(c: android.media.MediaCodecInfo.CodecCapabilities, w: Int, h: Int): Boolean {
        val v = c.videoCapabilities ?: return true
        return w <= 0 || h <= 0 || v.isSizeSupported(w, h)
    }
}
