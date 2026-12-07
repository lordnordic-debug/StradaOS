package com.stradaos.launcher

import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import android.util.Base64
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.PublicKey
import java.security.SecureRandom
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.ArrayList
import java.util.HashSet
import java.util.Locale

/**
 * Desbloqueo de los temas de pago (Fase 3, 2.27).
 *
 * Cada pantalla tiene un ID corto (XXXX-XXXX) que la persona escribe en el mensaje de su donación en Ko-fi.
 * Andrés corre la Action «Licencia» con ese ID: crea un código STRD-XXXX-XXXX y una licencia firmada con la
 * llave de publicación de StradaOS (la misma del APK, guardada en los secretos de GitHub) en la rama «licencias».
 * La app solo trae la llave pública: con el código baja su licencia una vez (o la lee de una USB) y la guarda.
 *
 * Licencia:   STRADAOS-LIC-1 / id=XXXXXXXX / temas=faro / fecha=AAAA-MM-DD / firma=base64
 * Se firma:   "STRADAOS-LIC-1|" + id + "|" + temas + "|" + fecha  (SHA256withRSA)
 * Archivo:    l/<los 32 primeros hex de sha256("strd-lic|" + id + "|" + código)>.txt
 */
object Lic {
    const val HEAD = "STRADAOS-LIC-1"
    private const val PUB = "MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAqwazG5DcLSkf7nnyL6Jst4NvL5SBN8DWKCmvmX46NOO8Tmge50pUrbxqjxfdTPhMmIemZBCXCBGGmYSekGFYYQwifAYT6mXbbrD2yO99JzqkAK/T7KlIbx0w6Hg/7QOlA8QNGOs3EkSPkmGBNumr+m6V1Ya+OezwyX2RJDGIaj0LNTCKFYkFuC1iFXBa2AfNVCjoKRm0WAZ5nrizZi48MDNzw50lghh35b4vhfuo3VmkOeOLTgBrMm6BwQLAWoS3KyuDFnsgEGPOwyqkYzRZ4R2bzZP+Vdtze1AmhegI6x1mfehFgCQedBdC4ztS7yKWq2zmdJa5J9Ol/GwXT2AShwIDAQAB"
    private const val ALPHA = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"   // base32 de Crockford (sin I, L, O, U)
    private val URLS = arrayOf(
        "https://raw.githubusercontent.com/lordnordic-debug/StradaOS/licencias/l/",
        "https://cdn.jsdelivr.net/gh/lordnordic-debug/StradaOS@licencias/l/"
    )

    private var cachedId: String? = null
    private var cachedRecords: String? = null
    private var cachedThemes: HashSet<String>? = null

    // ───────────────────────── ID de la pantalla ─────────────────────────

    /** ID de 8 letras de esta pantalla, sin guion. Sale del ANDROID_ID; si la pantalla no tiene uno propio, de uno al azar guardado. */
    @JvmStatic
    @Synchronized
    fun id(c: Context): String {
        cachedId?.let { return it }
        var seed: String? = null
        try {
            seed = Settings.Secure.getString(c.contentResolver, Settings.Secure.ANDROID_ID)
        } catch (ignored: Throwable) {
        }
        if (seed == null || seed.length < 8 || "9774d56d682e549c".equals(seed, ignoreCase = true) || seed.matches(Regex("0+"))) {
            val p = c.getSharedPreferences("launcher", 0)
            var s = p.getString("lic_seed", null)
            if (s == null) {
                val r = ByteArray(16)
                SecureRandom().nextBytes(r)
                s = "r" + hex(r)
                p.edit().putString("lic_seed", s).commit()
            }
            seed = s
        }
        cachedId = b32(sha("stradaos-id|" + (seed ?: "")), 8)
        return cachedId ?: ""
    }

    /** El ID como se muestra: XXXX-XXXX. */
    @JvmStatic
    fun shown(c: Context): String {
        val i = id(c)
        return i.substring(0, 4) + "-" + i.substring(4)
    }

    // ───────────────────────── temas desbloqueados ─────────────────────────

    @JvmStatic
    @Synchronized
    fun has(c: Context, theme: String?): Boolean {
        val recs = c.getSharedPreferences("launcher", 0).getString("lic_records", "") ?: ""
        if (cachedThemes == null || recs != cachedRecords) {
            val t = HashSet<String>()
            for (r in recs.split("\n\n")) {
                val th = valid(c, r)
                if (th != null) t.addAll(th)
            }
            cachedThemes = t
            cachedRecords = recs
        }
        return cachedThemes?.contains(theme) ?: false
    }

    /** Temas de la licencia si la firma es buena y es de esta pantalla; si no, null. */
    @JvmStatic
    fun valid(c: Context, rec: String): MutableList<String>? {
        try {
            var id: String? = null
            var temas: String? = null
            var fecha: String? = null
            var firma: String? = null
            var head = false
            for (raw in rec.replace("\r", "").split("\n")) {
                val line = raw.trim()
                if (line == HEAD) head = true
                else if (line.startsWith("id=")) id = line.substring(3).trim()
                else if (line.startsWith("temas=")) temas = line.substring(6).trim()
                else if (line.startsWith("fecha=")) fecha = line.substring(6).trim()
                else if (line.startsWith("firma=")) firma = line.substring(6).trim()
            }
            if (!head || id == null || temas == null || fecha == null || firma == null) return null
            if (id != id(c)) return null
            val k: PublicKey = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(Base64.decode(PUB, Base64.DEFAULT)))
            val sg = Signature.getInstance("SHA256withRSA")
            sg.initVerify(k)
            sg.update((HEAD + "|" + id + "|" + temas + "|" + fecha).toByteArray(Charsets.UTF_8))
            if (!sg.verify(Base64.decode(firma, Base64.DEFAULT))) return null
            val out = ArrayList<String>()
            for (t in temas.split(",")) if (t.trim().isNotEmpty()) out.add(t.trim().lowercase(Locale.US))
            return out
        } catch (e: Throwable) {
            return null
        }
    }

    /** Guarda una licencia buena (sin repetirla). Devuelve sus temas o null si no sirve en esta pantalla. */
    @JvmStatic
    @Synchronized
    fun add(c: Context, rec: String): MutableList<String>? {
        val r = rec.replace("\r", "").trim()
        val th = valid(c, r) ?: return null
        val p = c.getSharedPreferences("launcher", 0)
        val recs = p.getString("lic_records", "") ?: ""
        if (!recs.contains(r)) p.edit().putString("lic_records", if (recs.isEmpty()) r else recs + "\n\n" + r).commit()
        cachedThemes = null
        return th
    }

    // ───────────────────────── código y archivo ─────────────────────────

    /** El código tal como lo escribió la persona → 8 letras (sin STRD ni guiones; O→0, I/L→1), o null si no sirve. */
    @JvmStatic
    fun normCode(input: String?): String? {
        if (input == null) return null
        var s = input.uppercase(Locale.US).replace(Regex("[^0-9A-Z]"), "")
        if (s.startsWith("STRD")) s = s.substring(4)
        s = s.replace('O', '0').replace('I', '1').replace('L', '1')
        if (s.length != 8) return null
        for (i in 0 until 8) if (ALPHA.indexOf(s[i]) < 0) return null
        return s
    }

    @JvmStatic
    fun fileName(id: String, code: String): String = hex(sha("strd-lic|" + id + "|" + code)).substring(0, 32) + ".txt"

    const val OK = 0
    const val NOT_FOUND = 1
    const val NO_NET = 2
    const val BAD = 3

    @JvmField
    var lastThemes: MutableList<String>? = null

    /** Baja la licencia del código (en un hilo aparte). */
    @JvmStatic
    fun fetch(c: Context, code: String): Int {
        val name = fileName(id(c), code)
        var reached = false
        for (base in URLS) {
            try {
                val h: HttpURLConnection = Net.open(base + name + "?t=" + (System.currentTimeMillis() / 60000), 12000)
                val rc = h.responseCode
                reached = true
                if (rc != 200) {
                    h.disconnect()
                    continue
                }
                val body = String(Backup.readAll(h.inputStream), Charsets.UTF_8)
                h.disconnect()
                val th = add(c, body) ?: return BAD
                lastThemes = th
                return OK
            } catch (e: Throwable) {
                Guard.log("Licencia: " + e)
            }
        }
        return if (reached) NOT_FOUND else NO_NET
    }

    /** Busca licencias en la memoria de la pantalla y en las USB. Devuelve los temas que quedaron desbloqueados. */
    @JvmStatic
    fun importUsb(c: Context): MutableList<String> {
        val roots = ArrayList<File>()
        roots.add(Backup.primary())
        roots.addAll(Backup.removable(c))
        val dirs = ArrayList<File>()
        for (r in roots) {
            dirs.add(r)
            dirs.add(File(r, "StradaOS"))
            dirs.add(File(r, "Download"))
        }
        val got = ArrayList<String>()
        for (d in dirs) {
            var fs: Array<File>? = null
            try {
                fs = d.listFiles()
            } catch (ignored: Throwable) {
            }
            if (fs == null) continue
            for (f in fs) {
                val n = f.name.lowercase(Locale.US)
                val lic = n.startsWith("stradaos-licencia") || n.startsWith("stradaos-license") || n.matches(Regex("[0-9a-f]{32}\\.txt"))
                if (!f.isFile || !lic || f.length() > 8192) continue
                try {
                    val th = add(c, String(Backup.readAll(FileInputStream(f)), Charsets.UTF_8))
                    if (th != null) for (t in th) if (!got.contains(t)) got.add(t)
                } catch (ignored: Throwable) {
                }
            }
        }
        return got
    }

    // ───────────────────────── utilidades ─────────────────────────

    private fun sha(s: String): ByteArray {
        try {
            return MessageDigest.getInstance("SHA-256").digest(s.toByteArray(Charsets.UTF_8))
        } catch (e: Throwable) {
            return ByteArray(32)
        }
    }

    @JvmStatic
    fun hex(b: ByteArray): String {
        val sb = StringBuilder()
        for (x in b) sb.append(String.format(Locale.US, "%02x", x.toInt() and 0xff))
        return sb.toString()
    }

    /** Los primeros n caracteres en base32 de Crockford. */
    @JvmStatic
    fun b32(b: ByteArray, n: Int): String {
        val sb = StringBuilder()
        var buf = 0
        var bits = 0
        var i = 0
        while (sb.length < n) {
            if (bits < 5) {
                buf = (buf shl 8) or (b[i++].toInt() and 0xff)
                bits += 8
            }
            sb.append(ALPHA[(buf shr (bits - 5)) and 31])
            bits -= 5
        }
        return sb.toString()
    }
}
