package com.stradaos.launcher

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException
import java.util.HashMap

/** Entrega al instalador de Android 7+ solo los APK que el usuario eligió (content:// en vez de file://). */
class ApkProvider : ContentProvider() {
    override fun onCreate(): Boolean {
        AUTH = context!!.packageName + ".apk"
        return true
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val segment = uri.lastPathSegment
        val f = if (segment == null) null else synchronized(files) { files[segment] }
        if (f == null) throw FileNotFoundException()
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun getType(uri: Uri): String {
        val s = uri.lastPathSegment
        if (s != null && (s.endsWith(".mp4") || s.endsWith(".m4v"))) return "video/mp4"
        if (s != null && s.endsWith(".mkv")) return "video/x-matroska"
        if (s != null && VideoCard.isVideo(s)) return "video/*"
        return "application/vnd.android.package-archive"
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0

    companion object {
        @JvmField
        var AUTH = "com.stradaos.launcher.apk"

        private val files = HashMap<String, File>()

        @JvmStatic
        fun share(f: File): Uri = share(f, ".apk")

        /** Igual, para otros archivos (un video para abrirlo en VLC); el tipo sale de la extensión. */
        @JvmStatic
        fun share(f: File, ext: String): Uri {
            val token = java.lang.Long.toHexString(System.nanoTime()) + ext
            synchronized(files) { files[token] = f }
            return Uri.parse("content://$AUTH/$token")
        }
    }
}
