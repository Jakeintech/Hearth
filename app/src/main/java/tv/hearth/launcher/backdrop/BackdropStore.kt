package tv.hearth.launcher.backdrop

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File
import java.io.InputStream

private const val MAX_WIDTH = 1920
private const val MAX_HEIGHT = 1080

/** The power of two to decode at so that a picture is no bigger than the screen. */
fun sampleSize(width: Int, height: Int): Int {
    var sample = 1
    while (width / sample > MAX_WIDTH || height / sample > MAX_HEIGHT) sample *= 2
    return sample
}

/** [open] read twice: for the size, then the picture. Null for anything that is not an image. */
private fun decodeSampled(open: () -> InputStream?): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    open()?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight) }
    open()?.use { BitmapFactory.decodeStream(it, null, options) }
}.getOrNull()

/** A stored or pushed backdrop, never larger than the screen; null if it cannot be read. */
fun decodeBackdrop(file: File): Bitmap? = decodeSampled { file.inputStream() }

/**
 * The owner's own backdrop per app, `<package>.jpg` or `.png` in [dir]. A computer can push files
 * there, so nothing read from it is trusted to be small or to be a picture.
 */
class BackdropStore(private val dir: File) {
    private fun file(key: String, extension: String) =
        File(dir, key.replace(Regex("[^A-Za-z0-9._-]"), "_") + "." + extension)

    fun imageFor(key: String): File? = listOf("jpg", "png").map { file(key, it) }.firstOrNull(File::isFile)

    fun save(key: String, open: () -> InputStream?): Boolean {
        val bitmap = decodeSampled(open) ?: return false
        return runCatching {
            dir.mkdirs()
            val temp = File(dir, "saving.tmp")
            temp.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it)) }
            clear(key)
            check(temp.renameTo(file(key, "jpg")))
        }.isSuccess
    }

    fun clear(key: String) {
        listOf("jpg", "png").forEach { file(key, it).delete() }
    }
}
