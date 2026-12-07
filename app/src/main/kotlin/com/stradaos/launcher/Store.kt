package com.stradaos.launcher

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.UriPermission
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.util.ArrayList

/**
 * Almacenamiento de la versión de Google Play en Android 11+ (bloque P3).
 *
 * Con targetSdk 36, Android 11+ no deja leer por su ruta los archivos que no son de StradaOS (un .map, una copia
 * .json) y Play no permite los permisos de fotos y videos (READ_MEDIA_IMAGES / READ_MEDIA_VIDEO) a un launcher.
 * Entonces, en esa versión:
 * - los mapas, las copias y los videos de otra carpeta o de una USB se eligen con el selector de Android (SAF) y
 *   StradaOS guarda el permiso de esa carpeta o ese archivo (takePersistableUriPermission);
 * - las fotos (foto del vehículo, fondo de Mirage, íconos) salen del selector de fotos de Android;
 * - StradaOS/ y StradaDiag/ van dentro de Download/ (Android 11+ deja crear archivos ahí sin permisos);
 * - los mapas que descarga van a la carpeta propia de StradaOS (Android/data/…), que se lee sin permisos.
 *
 * Solo se usa con [Canal.PLAY]: los llamados van detrás de «Canal.PLAY &&», que el compilador quita de la
 * versión de GitHub (esa sigue leyendo la memoria y las USB como siempre, desde Android 4.1).
 */
object Store {
    @JvmField
    var app: Context? = null

    @JvmStatic
    fun init(c: Context?) { if (app == null && c != null) app = c.applicationContext }

    /** ¿Los archivos de afuera se eligen con el selector de Android? Versión Play en Android 11+. */
    @JvmStatic
    fun saf(): Boolean = Canal.PLAY && Build.VERSION.SDK_INT >= 30

    /**
     * Dónde van las carpetas StradaOS/ (copias) y StradaDiag/ (diagnóstico): la raíz de la memoria; en la versión Play
     * con Android 11+, Download/ (es la única carpeta a la vista donde una app puede crear archivos sin permisos).
     */
    @JvmStatic
    fun root(): File {
        if (saf()) return Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
        return Environment.getExternalStorageDirectory()
    }

    // ───────────────────────── archivos sueltos (el .map) ─────────────────────────

    @JvmStatic
    fun isContent(s: String?): Boolean = s != null && s.startsWith("content:")

    /** Abre un archivo por su ruta, por su «content://…» (selector de Android) o por una ruta de carpeta elegida (DocFile). */
    @JvmStatic
    @Throws(IOException::class)
    fun `in`(f: File): FileInputStream {
        if (f is DocFile) return open(f.uri())
        return FileInputStream(f)
    }

    @JvmStatic
    @Throws(IOException::class)
    fun open(u: Uri): FileInputStream {
        val pfd = ctx().contentResolver.openFileDescriptor(u, "r")
        if (pfd == null) throw IOException("sin permiso para leer el archivo")
        return ParcelFileDescriptor.AutoCloseInputStream(pfd)
    }

    /** Nombre que muestra el selector (p. ej. «colombia.map»); si no se puede leer, el final de la dirección. */
    @JvmStatic
    fun name(u: Uri): String {
        var c: Cursor? = null
        try {
            c = ctx().contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            if (c != null && c.moveToFirst() && !c.isNull(0)) return c.getString(0)
        } catch (ignored: Throwable) {
        } finally {
            if (c != null) try {
                c.close()
            } catch (ignored: Throwable) {
            }
        }
        val s = u.lastPathSegment
        if (s == null) return "?"
        val k = s.lastIndexOf('/')
        return if (k >= 0) s.substring(k + 1) else s
    }

    /** Guarda el permiso para seguir leyendo ese archivo o esa carpeta después de reiniciar. */
    @JvmStatic
    fun keep(u: Uri): Boolean {
        try {
            ctx().contentResolver.takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            return true
        } catch (e: Throwable) {
            Guard.log("Permiso de archivo (SAF): " + e)
            return false
        }
    }

    /** Suelta el permiso guardado (al dejar de usar un mapa o quitar una carpeta de videos). */
    @JvmStatic
    fun release(u: Uri) {
        try {
            ctx().contentResolver.releasePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (ignored: Throwable) {
        }
    }

    // ───────────────────────── carpetas elegidas (videos) ─────────────────────────

    private fun isTree(u: Uri): Boolean {
        val seg = u.pathSegments
        return seg != null && seg.size >= 2 && "tree" == seg[0]
    }

    /** Las carpetas que el usuario eligió con el selector de Android (con permiso guardado), como DocFile. */
    @JvmStatic
    fun trees(): MutableList<DocFile> {
        val out = ArrayList<DocFile>()
        try {
            for (p in ctx().contentResolver.persistedUriPermissions) {
                val u = p.uri
                if (!p.isReadPermission || !isTree(u)) continue
                val r = DocFile.root(u)
                if (r != null) out.add(r)
            }
        } catch (e: Throwable) {
            Guard.log("Carpetas elegidas (SAF): " + e)
        }
        return out
    }

    /**
     * ¿La carpeta elegida es de una USB o una tarjeta? En el proveedor de almacenamiento de Android el id empieza por
     * el volumen: «primary:Movies» es la memoria interna y «1A2B-3C4D:Videos» una USB o tarjeta. Otros proveedores
     * (nube, apps) cuentan como carpeta normal.
     */
    @JvmStatic
    fun isRemovable(f: File): Boolean {
        if (f !is DocFile) return false
        val t = f.tree
        if (t == null || "com.android.externalstorage.documents" != t.authority) return false
        val id = f.docId
        return id != null && id.indexOf(':') > 0 && !id.startsWith("primary:") && !id.startsWith("home:")
    }

    /** ¿Hay alguna carpeta elegida? (sin preguntarle nada al proveedor: sirve en el hilo de la pantalla) */
    @JvmStatic
    fun hasTrees(): Boolean {
        try {
            for (p in ctx().contentResolver.persistedUriPermissions)
                if (p.isReadPermission && isTree(p.uri)) return true
        } catch (ignored: Throwable) {
        }
        return false
    }

    /** El permiso de la carpeta (tree) a la que pertenece esa ruta de DocFile, o null. */
    @JvmStatic
    fun treeOf(path: String?): Uri? {
        val key = DocFile.keyOf(path) ?: return null
        try {
            for (p in ctx().contentResolver.persistedUriPermissions)
                if (isTree(p.uri) && key == DocFile.key(p.uri)) return p.uri
        } catch (ignored: Throwable) {
        }
        return null
    }

    /**
     * La ruta como archivo: si es de una carpeta elegida con el selector («/saf/…»), el DocFile que corresponde (si
     * ya no está, p. ej. se quitó la USB, un File que no existe); si no, un File normal.
     */
    @JvmStatic
    fun file(path: String?): File {
        val p = path ?: ""
        if (DocFile.isDoc(p)) {
            val d = DocFile.resolve(p)
            if (d != null) return d
        }
        return File(p)
    }

    /** Para mostrar: «/saf/1a2b3c/Películas/Viaje» → «USB › Películas › Viaje» (con el nombre de la carpeta elegida). */
    @JvmStatic
    fun pretty(path: String?): String? {
        val p = path ?: return null
        if (!DocFile.isDoc(p)) return p
        val key = DocFile.keyOf(p) ?: return p
        val rest = if (p.length > DocFile.PREFIX.length + key.length) p.substring(DocFile.PREFIX.length + key.length + 1) else ""
        var head = "?"
        val t = treeOf(p)
        if (t != null) {
            val r = DocFile.root(t)
            if (r != null) head = r.name
        }
        return if (rest.isEmpty()) head else head + " › " + rest.replace("/", " › ")
    }

    // ───────────────────────── selectores ─────────────────────────

    /** Elegir un archivo (el .map, una copia .json) desde la memoria, una USB o la nube. */
    @JvmStatic
    fun openDocument(mime: String): Intent {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = mime
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        start(i, "Download")   // los mapas y las copias casi siempre están en Download
        return i
    }

    /** Dónde abre el selector la primera vez (Android 8+; después recuerda la última carpeta). */
    private fun start(i: Intent, folder: String) {
        if (Build.VERSION.SDK_INT >= 26)
            i.putExtra(DocumentsContract.EXTRA_INITIAL_URI,
                Uri.parse("content://com.android.externalstorage.documents/document/primary%3A" + folder))
    }

    /** Elegir una carpeta (la de los videos). */
    @JvmStatic
    fun openTree(): Intent {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        start(i, "Movies")
        return i
    }

    /**
     * Elegir una foto: el selector de fotos de Android (Android 13+, o 11-12 con Google Play actualizado) y, si no
     * está, el selector de archivos con imágenes. Ninguno pide permisos.
     */
    @JvmStatic
    fun pickImage(c: Context): Intent {
        val i = Intent("android.provider.action.PICK_IMAGES")
        i.type = "image/*"
        try {
            if (c.packageManager.resolveActivity(i, 0) != null) return i
        } catch (ignored: Throwable) {
        }
        return openDocument("image/*")
    }

    private fun ctx(): Context {
        return app ?: throw IllegalStateException("Store sin iniciar")
    }

    @JvmStatic
    fun cr(): ContentResolver = ctx().contentResolver

    /** Columnas que se piden de cada documento. */
    @JvmField
    val COLS = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED
    )
}
