package com.stradaos.launcher

import android.content.Context
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Color
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.PrintWriter

/**
 * Diagnóstico. Antes era la clase estática `Diag` (export de apps de audio/Bluetooth de fábrica) y
 * recibió las utilidades que antes eran estáticos de `Main`: el texto de compatibilidad («Android
 * de la pantalla»), el nombre corto de un error de red, el QR de verificación de APK y los íconos
 * de demostración.
 */
internal object Diag {

    private val KEYS = arrayOf("bt", "blue", "music", "audio", "media", "radio", "mcu", "car", "avrcp",
            "a2dp", "goc", "syu", "can", "phone", "dial", "aux", "service", "launcher", "setting", "auto", "nav",
            "conn", "usb", "easy", "carbit", "link")

    /** Devuelve la carpeta donde quedó todo (o un mensaje de error). */
    internal fun export(c: Context): String {
        val out = File(if (Canal.PLAY) Store.root() else android.os.Environment.getExternalStorageDirectory(), "StradaDiag")
        out.mkdirs()
        val pm = c.getPackageManager()
        var copied = 0
        var bytes: Long = 0
        var w: PrintWriter? = null
        try {
            w = PrintWriter(FileOutputStream(File(out, "info.txt")))
            w.println("Build: " + android.os.Build.MANUFACTURER + " / " + android.os.Build.MODEL + " / " + android.os.Build.DEVICE + " / " + android.os.Build.PRODUCT)
            w.println("Android: " + android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + ") " + android.os.Build.DISPLAY)
            w.println("Fingerprint: " + android.os.Build.FINGERPRINT)
            w.println()
            val list = pm.getInstalledApplications(0)
            for (ai in list) {
                val label = pm.getApplicationLabel(ai).toString()
                val sys = (ai.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                w.println((if (sys) "[sys] " else "[usr] ") + ai.packageName + " | " + label + " | " + ai.sourceDir)
                val key = (ai.packageName + " " + label).lowercase(java.util.Locale.US)
                var want = false
                for (k in KEYS) if (key.contains(k)) { want = true; break }
                if (ai.packageName.startsWith("com.google.") || ai.packageName == c.getPackageName()) want = false
                if (!want) continue
                try {
                    val pi = pm.getPackageInfo(ai.packageName,
                            android.content.pm.PackageManager.GET_SERVICES or android.content.pm.PackageManager.GET_RECEIVERS or android.content.pm.PackageManager.GET_ACTIVITIES or android.content.pm.PackageManager.GET_PROVIDERS)
                    if (pi.services != null) for (si in pi.services) w.println("      service  " + si.name + (if (si.exported) " (exported)" else ""))
                    if (pi.receivers != null) for (ri in pi.receivers) w.println("      receiver " + ri.name + (if (ri.exported) " (exported)" else ""))
                    if (pi.providers != null) for (pr in pi.providers) w.println("      provider " + pr.name + " auth=" + pr.authority)
                } catch (ignored: Throwable) { }
                // versión Play: solo la lista (no se copian APK de otras apps: en un celular eran cientos de MB)
                if (Canal.PLAY) { copied++; continue }
                val src = File(ai.sourceDir)
                if (src.length() > 40L * 1024 * 1024) continue
                bytes += copy(src, File(out, ai.packageName + ".apk"))
                val base = ai.sourceDir.substring(0, ai.sourceDir.length - 4)
                val odex = File(base + ".odex")
                if (odex.exists()) bytes += copy(odex, File(out, ai.packageName + ".odex"))
                copied++
            }
        } catch (e: Throwable) {
            if (w != null) w.println("ERROR: " + e)
        } finally {
            if (w != null) w.close()
        }
        // Bluetooth: servicios corriendo y eventos recientes (sirve para dar soporte a otras marcas)
        var bw: PrintWriter? = null
        try {
            bw = PrintWriter(FileOutputStream(File(out, "bluetooth.txt")))
            bw.println("App Bluetooth Clinkway: " + (if (BtBridge.available(c)) "sí" else "no") + " · activaciones: " + BtBridge.activations)
            bw.println("Pantalla FYT: " + (if (Fyt.detect(c)) "sí (plataforma " + Fyt.platform() + ")" else "no") + " · luces (car_mode): " + Fyt.lights(c))
            bw.println()
            bw.println("Servicios corriendo ahora (haz el diagnóstico con el celular sonando por Bluetooth):")
            val am = c.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val rs = am.getRunningServices(300)
            if (rs != null) for (r in rs) {
                bw.println("  " + r.service.flattenToShortString() + (if (r.foreground) " [primer plano]" else "") + (if (r.started) " [iniciado]" else "") + " clientes=" + r.clientCount)
            }
            bw.println()
            bw.println("Eventos Bluetooth de StradaOS:")
            bw.println(BtBridge.logText())
            bw.println()
            bw.println(Hcn.report())
            bw.println(Tw.report())
            bw.println("Volver a StradaOS al tocar Inicio: " + (if (NotifArt.guardOn(c)) "activado" else "apagado")
                + " · accesibilidad " + (if (NotifArt.running) "activa" else "apagada") + " · veces " + NotifArt.guardCount
                + " · launchers de fábrica " + NotifArt.otherHomes(c))
            bw.println("Bluetooth del sistema (AVRCP): " + NowPlaying.avrcpCount + " avisos · último: " + NowPlaying.avrcpLast)
        } catch (e: Throwable) {
            if (bw != null) bw.println("ERROR: " + e)
        } finally {
            if (bw != null) bw.close()
        }
        return out.absolutePath + "  (" + copied + " apps" + (if (Canal.PLAY) ")" else ", " + bytes / 1024 / 1024 + " MB)")
    }

    private fun copy(a: File, b: File): Long {
        var `in`: InputStream? = null
        var os: OutputStream? = null
        var n: Long = 0
        try {
            `in` = FileInputStream(a)
            os = FileOutputStream(b)
            val buf = ByteArray(65536)
            var r: Int
            while (`in`.read(buf).also { r = it } > 0) { os.write(buf, 0, r); n += r.toLong() }
        } catch (ignored: Throwable) {
        } finally {
            try { `in`?.close() } catch (ignored: Throwable) { }
            try { os?.close() } catch (ignored: Throwable) { }
        }
        return n
    }

    internal fun compatLine(b: StringBuilder, name: String, needs: String, ok: Boolean, note: String?) {
        b.append(if (ok) "✓ " else "✗ ").append(I18n.t(name)).append("\n     ").append(I18n.t("Requiere:")).append(" ").append(I18n.t(needs))
        if (note != null) b.append("\n     ").append(I18n.t("Aquí:")).append(" ").append(I18n.t(note))
        b.append("\n\n")
    }

    internal fun androidName(api: Int): String {
        val n = arrayOf("4.1", "4.2", "4.3", "4.4", "4.4W", "5.0", "5.1", "6.0", "7.0", "7.1", "8.0", "8.1", "9", "10", "11", "12", "12L", "13", "14", "15", "16", "17")
        val i = api - 16
        return if (i >= 0 && i < n.size) "Android " + n[i] else "API " + api
    }

    internal fun shortNetErr(e: String): String {
        if (e.contains("SSL") || e.contains("handshake")) return "cifrado no compatible"
        if (e.contains("UnknownHost")) return "sin internet"
        if (e.contains("Timeout")) return "tiempo agotado"
        return "error de red"
    }

    internal fun qrBitmap(text: String, size: Int): Bitmap {
        val q = io.nayuki.qrcodegen.QrCode.encodeText(text, io.nayuki.qrcodegen.QrCode.Ecc.MEDIUM)
        val border = 2
        val n = q.size + border * 2
        val scale = Math.max(1, size / n)
        val b = Bitmap.createBitmap(n * scale, n * scale, Bitmap.Config.RGB_565)
        b.eraseColor(Color.WHITE)
        val c = android.graphics.Canvas(b)
        val p = android.graphics.Paint()
        p.color = Color.BLACK
        for (y in 0 until q.size)
            for (x in 0 until q.size)
                if (q.getModule(x, y)) c.drawRect(((x + border) * scale).toFloat(), ((y + border) * scale).toFloat(), ((x + border + 1) * scale).toFloat(), ((y + border + 1) * scale).toFloat(), p)
        return b
    }

    internal val APP_ORDERS = arrayOf("az", "za", "used", "installed", "manual")
    internal val APP_ORDER_NAMES = arrayOf("A-Z", "Z-A", "Usadas recientemente", "Instaladas recientemente", "A mano")

    /** Clave de una app del cajón: paquete/actividad (una app puede tener varios íconos). */
    internal fun compKey(r: ResolveInfo): String { return r.activityInfo.packageName + "/" + r.activityInfo.name }

    internal fun demoIcon(color: Int, ch: String): Bitmap {
        val b = Bitmap.createBitmap(AppIcons.SIZE, AppIcons.SIZE, Bitmap.Config.ARGB_8888)
        val c = android.graphics.Canvas(b)
        val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        p.color = color
        val r = AppIcons.SIZE * 0.22f
        c.drawRoundRect(android.graphics.RectF(12f, 12f, (AppIcons.SIZE - 12).toFloat(), (AppIcons.SIZE - 12).toFloat()), r, r, p)
        p.color = Color.WHITE
        p.textSize = AppIcons.SIZE * 0.5f
        p.textAlign = android.graphics.Paint.Align.CENTER
        p.isFakeBoldText = true
        c.drawText(ch, AppIcons.SIZE / 2f, AppIcons.SIZE / 2f - (p.ascent() + p.descent()) / 2f, p)
        return b
    }
}
