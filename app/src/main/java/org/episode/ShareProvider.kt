package org.episode

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File

/** Read-only, narrowly scoped sharing; access requires Android's temporary URI grant. */
class ShareProvider: ContentProvider() {
    override fun onCreate() = true
    private fun file(uri: Uri): File {
        require(uri.pathSegments.size==1)
        val name=uri.lastPathSegment?:error("Missing file")
        require(Regex("[a-f0-9-]{36}\\.ogg").matches(name))
        val dir=File(requireNotNull(context).filesDir,"recordings")
        return File(dir,name).also{require(it.isFile)}
    }
    override fun getType(uri: Uri) = "audio/ogg"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        require(mode=="r");return ParcelFileDescriptor.open(file(uri),ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
        val f=file(uri);val columns=projection?:arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE)
        return MatrixCursor(columns).apply{addRow(columns.map{when(it){OpenableColumns.DISPLAY_NAME->"Episode-${f.name}";OpenableColumns.SIZE->f.length();else->null}})}
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = throw UnsupportedOperationException()
}
