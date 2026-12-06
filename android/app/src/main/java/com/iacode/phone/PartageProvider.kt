package com.iacode.phone

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File

/**
 * Donne accès (en lecture seule) aux discussions à partager, rangées dans cache/partage/.
 * L'appli qui reçoit le partage (WhatsApp, Messages…) n'obtient que le fichier choisi.
 */
class PartageProvider : ContentProvider() {
    private fun fichier(uri: Uri): File? {
        val dossier = File(context!!.cacheDir, "partage")
        val f = File(dossier, uri.lastPathSegment ?: return null)
        return if (f.canonicalPath.startsWith(dossier.canonicalPath + File.separator) && f.isFile) f else null
    }

    override fun onCreate() = true
    override fun getType(uri: Uri) = TYPE

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        val f = fichier(uri) ?: return null
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? {
        val f = fichier(uri) ?: return null
        return MatrixCursor(arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)).apply { addRow(arrayOf(f.name, f.length())) }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0

    companion object {
        const val TYPE = "application/vnd.iacode+json"
        fun uri(pkg: String, nom: String): Uri = Uri.parse("content://$pkg.partage/${Uri.encode(nom)}")
    }
}
