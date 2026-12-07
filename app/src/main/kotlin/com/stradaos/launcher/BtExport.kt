package com.stradaos.launcher

import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.content.pm.ServiceInfo
import android.os.Build
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Arrays
import java.util.Collections
import java.util.Comparator
import java.util.Date
import java.util.Locale
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 2.38 (#79, LexicoON, pantallas K2501/NWD sin ADB): guarda en un .zip la app de música Bluetooth de fábrica (y las
 * apps de fábrica parecidas) con un informe de sus servicios, para decompilarla y enseñarle a BtBridge a leerla.
 * Solo copia los archivos .apk que Android ya deja leer a cualquier app; no toca nada del sistema.
 */
class BtExport private constructor() {

    class App {
        @JvmField var pkg: String? = null
        @JvmField var label: String? = null
        @JvmField var src: String? = null
        @JvmField var size: Long = 0
        @JvmField var guessed: Boolean = false
    }

    /** Resultado de la exportación. */
    class Result {
        @JvmField var zip: File? = null
        @JvmField var apps: Int = 0
        @JvmField var bytes: Long = 0
        @JvmField var error: String? = null
    }

    companion object {
        private val KEYS = arrayOf("bt", "blue", "a2dp", "avrcp", "music", "musica", "audio", "media", "nwd", "nowada",
            "phone", "dialer", "goc", "mcu", "canbus", "carservice", "sound")
        private const val MAX_APP = 80L * 1024 * 1024

        /** Apps de fábrica que pueden tener el Bluetooth; la que StradaOS cree que es la de música Bluetooth va primero. */
        @JvmStatic
        fun candidates(c: Context, guessedPkg: String?): List<App> {
            val pm = c.packageManager
            val out = ArrayList<App>()
            val all: List<ApplicationInfo>
            try {
                all = pm.getInstalledApplications(0)
            } catch (e: Throwable) {
                return out
            }
            for (ai in all) {
                try {
                    if (ai.packageName == c.packageName || ai.packageName.startsWith("com.google.")) continue
                    val sys = (ai.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP)) != 0
                    val label = pm.getApplicationLabel(ai).toString()
                    val key = (ai.packageName + " " + label).lowercase(Locale.US)
                    val guessed = ai.packageName == guessedPkg
                    var want = guessed || "com.android.bluetooth" == ai.packageName
                    if (!want && sys) for (k in KEYS) if (key.contains(k)) {
                        want = true
                        break
                    }
                    if (!want) continue
                    val src = ai.sourceDir ?: continue
                    val a = App()
                    a.pkg = ai.packageName
                    a.label = label
                    a.src = src
                    a.size = File(src).length()
                    a.guessed = guessed
                    out.add(a)
                } catch (ignored: Throwable) { }
            }
            Collections.sort(out, Comparator<App> { x, y ->
                val r = rank(x) - rank(y)
                if (r != 0) r else (x.label ?: "").compareTo(y.label ?: "", ignoreCase = true)
            })
            return out
        }

        private fun rank(a: App): Int {
            if (a.guessed) return 0
            val k = (a.pkg + " " + a.label).lowercase(Locale.US)
            if (k.contains("bt") || k.contains("blue") || k.contains("a2dp") || k.contains("avrcp")) return 1
            if (k.contains("music") || k.contains("musica") || k.contains("audio")) return 2
            return 3
        }

        /** Archivos de una app: el .apk, sus partes (Android 5+) y el código ya optimizado si está a la vista (.odex). */
        private fun files(c: Context, pkg: String): List<File> {
            val out = ArrayList<File>()
            try {
                val ai = c.packageManager.getApplicationInfo(pkg, 0)
                val srcDir = ai.sourceDir ?: return out
                val apk = File(srcDir)
                out.add(apk)
                if (Build.VERSION.SDK_INT >= 21) {
                    try {
                        val sp = ApplicationInfo::class.java.getField("splitSourceDirs").get(ai)
                        if (sp is Array<*>) for (s in sp) if (s is String) out.add(File(s))
                    } catch (ignored: Throwable) { }
                }
                val base = if (srcDir.endsWith(".apk")) srcDir.substring(0, srcDir.length - 4) else srcDir
                val odex = File("$base.odex")
                if (odex.isFile) out.add(odex)
                val oat = File(apk.parentFile, "oat")
                if (oat.isDirectory) addAll(oat, out, 3)
            } catch (ignored: Throwable) { }
            return out
        }

        private fun addAll(d: File, out: MutableList<File>, depth: Int) {
            val fs = d.listFiles() ?: return
            for (f in fs) {
                if (f.isDirectory) {
                    if (depth > 0) addAll(f, out, depth - 1)
                } else if (f.canRead()) out.add(f)
            }
        }

        /** Informe: equipo, cada app con sus servicios/receptores/proveedores y los servicios que están corriendo. */
        @JvmStatic
        fun report(c: Context, apps: List<App>): String {
            val b = StringBuilder()
            b.append("StradaOS · exportación de apps de Bluetooth (#79)\n")
            b.append("Equipo: ").append(Build.MANUFACTURER).append(" / ").append(Build.MODEL).append(" / ").append(Build.DEVICE)
                .append(" / ").append(Build.PRODUCT).append(" / placa ").append(Build.BOARD).append(" / hw ").append(Build.HARDWARE).append('\n')
            b.append("Android: ").append(Build.VERSION.RELEASE).append(" (API ").append(Build.VERSION.SDK_INT).append(") ").append(Build.DISPLAY).append('\n')
            b.append("Fingerprint: ").append(Build.FINGERPRINT).append("\n\n")
            val pm = c.packageManager
            for (a in apps) {
                b.append("■ ").append(a.label).append(" · ").append(a.pkg).append('\n')
                try {
                    val pi = pm.getPackageInfo(a.pkg ?: "", PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS
                        or PackageManager.GET_ACTIVITIES or PackageManager.GET_PROVIDERS)
                    b.append("  versión ").append(pi.versionName).append(" (").append(pi.versionCode).append(") · ").append(a.src).append('\n')
                    val acts = pi.activities
                    if (acts != null) for (x in acts) b.append("  activity ").append(x.name).append(if (x.exported) " (exported)" else "").append('\n')
                    val svcs = pi.services
                    if (svcs != null) for (x in svcs) {
                        b.append("  service  ").append(x.name).append(if (x.exported) " (exported)" else "")
                            .append(if (x.permission != null) " perm=" + x.permission else "").append('\n')
                    }
                    val recvs = pi.receivers
                    if (recvs != null) for (x in recvs) b.append("  receiver ").append(x.name).append(if (x.exported) " (exported)" else "").append('\n')
                    val provs = pi.providers
                    if (provs != null) for (x in provs) b.append("  provider ").append(x.name).append(" auth=").append(x.authority).append('\n')
                } catch (e: Throwable) {
                    b.append("  ").append(e).append('\n')
                }
                b.append('\n')
            }
            try {
                val am = c.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
                val rs = am.getRunningServices(300)
                b.append("Servicios corriendo ahora (mejor exportar con el celular sonando por Bluetooth):\n")
                if (rs != null) for (r in rs)
                    b.append("  ").append(r.service.flattenToShortString()).append(if (r.foreground) " [primer plano]" else "").append('\n')
            } catch (ignored: Throwable) { }
            b.append("\n/system/framework:\n")
            try {
                val fw = File("/system/framework").list()
                if (fw != null) {
                    Arrays.sort(fw)
                    for (f in fw) b.append("  ").append(f).append('\n')
                }
            } catch (ignored: Throwable) { }
            b.append("\nEventos Bluetooth de StradaOS:\n").append(BtBridge.logText()).append('\n')
            return b.toString()
        }

        /**
         * Escribe «StradaDiag/apps-bluetooth-FECHA.zip» en la memoria elegida. Si Android no deja escribir en su raíz
         * (memorias USB en Android 4.4 a 10), en la carpeta propia de StradaOS dentro de esa memoria.
         */
        @JvmStatic
        fun export(c: Context, apps: List<App>, root: File): Result {
            val r = Result()
            val name = zipName()
            val dirs = ArrayList<File>()
            dirs.add(File(root, "StradaDiag"))
            val rp = canon(root)
            for (d in Backup.appDirs(c)) if (d != null && canon(d).startsWith(rp)) dirs.add(File(d, "StradaDiag"))
            for (dir in dirs) {
                val t = write(c, apps, dir, name)
                if (t.error == null) return t
                if (r.error == null) r.error = t.error
            }
            return r
        }

        private fun canon(f: File): String {
            return try {
                f.canonicalPath
            } catch (e: Throwable) {
                f.absolutePath
            }
        }

        @JvmStatic
        fun zipName(): String {
            return "apps-bluetooth-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".zip"
        }

        private fun write(c: Context, apps: List<App>, dir: File, name: String): Result {
            var r = Result()
            val zip = File(dir, name)
            try {
                if (!dir.isDirectory && !dir.mkdirs() && !dir.isDirectory) throw IOException("no se pudo crear $dir")
                r = writeZip(c, apps, FileOutputStream(zip))
                if (r.error != null) throw IOException(r.error ?: "")
                r.zip = zip
            } catch (e: Throwable) {
                r.error = (e.message ?: e).toString()
                zip.delete()
            }
            return r
        }

        /** Escribe el .zip (informe + archivos de cada app) en el destino y lo cierra. */
        @JvmStatic
        fun writeZip(c: Context, apps: List<App>, os: OutputStream): Result {
            val r = Result()
            var z: ZipOutputStream? = null
            try {
                val zz = ZipOutputStream(BufferedOutputStream(os, 65536))
                z = zz
                zz.setLevel(Deflater.BEST_SPEED)   // los .apk ya vienen comprimidos: no vale la pena gastar la radio en eso
                zz.putNextEntry(ZipEntry("info.txt"))
                zz.write(report(c, apps).toByteArray(Charsets.UTF_8))
                zz.closeEntry()
                val buf = ByteArray(65536)
                for (a in apps) {
                    var appBytes = 0L
                    for (f in files(c, a.pkg ?: "")) {
                        if (appBytes + f.length() > MAX_APP) continue
                        var input: InputStream? = null
                        try {
                            input = FileInputStream(f)
                            var rel = f.name
                            val parent = f.parentFile
                            if (parent != null && !rel.endsWith(".apk")) rel = parent.name + "_" + rel
                            zz.putNextEntry(ZipEntry(a.pkg + "/" + rel))
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                zz.write(buf, 0, n)
                                appBytes += n
                            }
                            zz.closeEntry()
                        } catch (ignored: java.io.FileNotFoundException) {   // sin permiso para leer ese archivo: se sigue con el resto
                        } finally {
                            try { input?.close() } catch (ignored: Throwable) { }
                        }
                    }
                    if (appBytes > 0) r.apps++
                    r.bytes += appBytes
                }
                zz.finish()
                zz.close()
                z = null
                if (r.apps == 0 && apps.isNotEmpty()) r.error = "no se pudo leer ninguna app"
            } catch (e: Throwable) {
                r.error = (e.message ?: e).toString()
                try { z?.close() } catch (ignored: Throwable) { }
            }
            return r
        }
    }
}
