package org.episode

import android.content.*
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import java.io.File

/** Grants the external camera access to one session's output, not the audio library. */
class CameraProvider:ContentProvider() {
    override fun onCreate()=true
    private fun file(uri:Uri):File {
        val parts=uri.pathSegments
        require(parts.size==2 && Regex("project-[a-f0-9-]{36}").matches(parts[0]) && parts[1]=="camera.jpg")
        return File(requireNotNull(context).cacheDir,"${parts[0]}/camera.jpg").also{require(it.parentFile!!.isDirectory)}
    }
    override fun getType(uri:Uri)="image/jpeg"
    override fun openFile(uri:Uri,mode:String):ParcelFileDescriptor {
        val flags=when(mode){"r"->ParcelFileDescriptor.MODE_READ_ONLY;"w","wt"->ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE;"rw"->ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE;"rwt"->ParcelFileDescriptor.MODE_READ_WRITE or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE;else->throw IllegalArgumentException("Unsupported mode")}
        return ParcelFileDescriptor.open(file(uri),flags)
    }
    override fun query(uri:Uri,projection:Array<out String>?,selection:String?,selectionArgs:Array<out String>?,sortOrder:String?):Cursor {
        val f=file(uri);val columns=projection?:arrayOf(OpenableColumns.DISPLAY_NAME,OpenableColumns.SIZE)
        return MatrixCursor(columns).apply{addRow(columns.map{when(it){OpenableColumns.DISPLAY_NAME->f.name;OpenableColumns.SIZE->f.length();else->null}})}
    }
    override fun insert(uri:Uri,values:ContentValues?):Uri?=throw UnsupportedOperationException()
    override fun update(uri:Uri,values:ContentValues?,selection:String?,selectionArgs:Array<out String>?)=throw UnsupportedOperationException()
    override fun delete(uri:Uri,selection:String?,selectionArgs:Array<out String>?)=throw UnsupportedOperationException()
}
