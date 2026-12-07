package com.stradaos.launcher

import android.database.Cursor
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File
import java.util.ArrayList
import java.util.HashMap

/**
 * Un archivo o una carpeta dentro de una carpeta elegida con el selector de Android (versión Play, Android 11+).
 *
 * Se hace pasar por un [File] para que la tarjeta de video y «Elegir video» (que trabajan con File: nombre,
 * tamaño, fecha, carpetas) sigan iguales. Su ruta es inventada pero ordenada como una de verdad:
 * «/saf/&lt;clave de la carpeta elegida&gt;/Películas/Viaje/video.mp4», así se puede guardar en los ajustes
 * (video_dir, video_last) y volver a encontrar con [resolve]. Para leerlo se abre con [Store.in]
 * (nunca por la ruta). Solo lectura.
 */
class DocFile private constructor(
    private val docPath: String,
    @JvmField val tree: Uri,
    @JvmField val docId: String,
    private val docName: String,
    private val isDir: Boolean,
    private val byteSize: Long,
    private val modTime: Long
) : File(docPath) {

    companion object {
        const val PREFIX = "/saf/"

        /** Lo ya visto: ruta → documento (para no volver a preguntarle al proveedor por cada carpeta). */
        private val SEEN = HashMap<String, DocFile>()

        @JvmStatic
        fun isDoc(p: String?): Boolean = p != null && p.startsWith(PREFIX)

        /** Clave corta y fija de una carpeta elegida (va en la ruta). */
        @JvmStatic
        fun key(tree: Uri): String = Integer.toHexString(tree.toString().hashCode())

        @JvmStatic
        fun keyOf(path: String?): String? {
            if (!isDoc(path)) return null
            val p = path ?: return null
            val e = p.indexOf('/', PREFIX.length)
            return if (e < 0) p.substring(PREFIX.length) else p.substring(PREFIX.length, e)
        }

        /** La carpeta elegida misma (su nombre es el que muestra el selector: «Películas», «USB», …). */
        @JvmStatic
        fun root(tree: Uri): DocFile? {
            val path = PREFIX + key(tree)
            synchronized(SEEN) {
                val d = SEEN[path]
                if (d != null) return d
            }
            try {
                val id = DocumentsContract.getTreeDocumentId(tree)
                val u = DocumentsContract.buildDocumentUriUsingTree(tree, id)
                var nm: String? = null
                val c = Store.cr().query(u, Store.COLS, null, null, null)
                try {
                    if (c != null && c.moveToFirst()) nm = c.getString(1)
                } finally {
                    if (c != null) c.close()
                }
                if (nm == null) {
                    var n = id
                    val k = n.lastIndexOf(':')
                    if (k >= 0 && k < n.length - 1) n = n.substring(k + 1)
                    nm = n
                }
                val d = DocFile(path, tree, id, nm, true, 0, 0)
                synchronized(SEEN) { SEEN[path] = d }
                return d
            } catch (e: Throwable) {
                // la USB de esa carpeta no está puesta, o el permiso ya no sirve
                return null
            }
        }

        /** Vuelve a encontrar el documento de una ruta «/saf/…» (bajando carpeta por carpeta desde la elegida). */
        @JvmStatic
        fun resolve(path: String): DocFile? {
            synchronized(SEEN) {
                val d = SEEN[path]
                if (d != null) return d
            }
            val t = Store.treeOf(path) ?: return null
            var cur = root(t) ?: return null
            val rest = if (path.length > cur.docPath.length) path.substring(cur.docPath.length + 1) else ""
            if (rest.isEmpty()) return cur
            for (part in rest.split("/")) {
                var next: DocFile? = null
                val kids = cur.children() ?: return null
                for (k in kids) if (k.docName == part) {
                    next = k
                    break
                }
                if (next == null) for (k in kids) if (k.docName.equals(part, ignoreCase = true)) {
                    next = k
                    break
                }
                cur = next ?: return null
            }
            return cur
        }
    }

    fun uri(): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, docId)

    /** Lo que hay adentro (pregunta al proveedor cada vez: así se ven los videos nuevos). */
    private fun children(): Array<DocFile>? {
        if (!isDir) return null
        var c: Cursor? = null
        try {
            c = Store.cr().query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId), Store.COLS, null, null, null)
                ?: return null
            val out = ArrayList<DocFile>()
            while (c.moveToNext()) {
                val id = c.getString(0)
                val nm = c.getString(1)
                val mime = c.getString(2)
                if (id == null || nm == null || nm.isEmpty() || nm.indexOf('/') >= 0) continue
                val d = DocumentsContract.Document.MIME_TYPE_DIR == mime
                val sz = if (c.isNull(3)) 0L else c.getLong(3)
                val md = if (c.isNull(4)) 0L else c.getLong(4)
                out.add(DocFile(docPath + "/" + nm, tree, id, nm, d, sz, md))
            }
            synchronized(SEEN) {
                if (SEEN.size > 4000) SEEN.clear()
                for (f in out) SEEN[f.docPath] = f
            }
            return out.toTypedArray()
        } catch (e: Throwable) {
            return null
        } finally {
            if (c != null) try {
                c.close()
            } catch (ignored: Throwable) {
            }
        }
    }

    // ── lo que usan la tarjeta de video y «Elegir video» ──

    override fun getName(): String = docName
    override fun getPath(): String = docPath
    override fun getAbsolutePath(): String = docPath
    override fun getCanonicalPath(): String = docPath
    override fun getAbsoluteFile(): File = this
    override fun getCanonicalFile(): File = this
    override fun isDirectory(): Boolean = isDir
    override fun isFile(): Boolean = !isDir
    override fun exists(): Boolean = true
    override fun canRead(): Boolean = true
    override fun canWrite(): Boolean = false
    override fun isHidden(): Boolean = docName.startsWith(".")
    override fun length(): Long = if (isDir) 0 else byteSize
    override fun lastModified(): Long = modTime
    override fun delete(): Boolean = false
    override fun mkdir(): Boolean = false
    override fun mkdirs(): Boolean = false

    override fun getParent(): String? {
        val k = docPath.lastIndexOf('/')
        return if (k > PREFIX.length) docPath.substring(0, k) else null
    }

    override fun getParentFile(): File? {
        val p = parent ?: return null
        return Store.file(p)
    }

    override fun listFiles(): Array<File>? {
        val k = children() ?: return null
        return Array<File>(k.size) { k[it] }
    }

    override fun list(): Array<String>? {
        val k = children() ?: return null
        return Array(k.size) { k[it].docName }
    }

    override fun equals(other: Any?): Boolean = other is File && docPath == other.path
    override fun hashCode(): Int = docPath.hashCode() xor 1234321
    override fun toString(): String = docPath
}
