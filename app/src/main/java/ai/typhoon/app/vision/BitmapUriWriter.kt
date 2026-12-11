package ai.typhoon.app.vision

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream

/**
 * The camera contract returns a [Bitmap], while ML Kit wants a URI on modern
 * versions of the vision APIs. This bridges the two via a private, short-lived
 * cache file — deleted on the next write so photos never accumulate.
 */
object BitmapUriWriter {

    fun writeToCache(context: Context, bitmap: Bitmap): Uri? = runCatching {
        val dir = File(context.cacheDir, "scan").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val file = File(dir, "scan_${System.currentTimeMillis()}.jpg")
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    }.getOrNull()
}
