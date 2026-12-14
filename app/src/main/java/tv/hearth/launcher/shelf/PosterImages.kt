package tv.hearth.launcher.shelf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

private const val LARGEST_DOWNLOAD = 8 * 1024 * 1024
private const val KEPT = 80

/**
 * Poster pictures, from the address an app published, kept on disk. This is the only code in Hearth
 * that uses the network. Https only; what comes back is size-capped and must be a picture.
 */
class PosterImages(private val dir: File, private val fetch: (String) -> ByteArray? = ::download) {
    private val memory = object : LruCache<String, Bitmap>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.width * value.height * 4
    }

    /** The picture at [url], no wider than about [width]. Blocks: call off the main thread. */
    fun load(url: String, width: Int = 1920): Bitmap? = runCatching {
        if (!url.startsWith("https://")) return null
        val file = File(dir, MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) })
        if (!file.exists()) {
            val bytes = fetch(url) ?: return null
            if (bounds { BitmapFactory.decodeByteArray(bytes, 0, bytes.size, it) } <= 0) return null
            dir.mkdirs()
            val part = File.createTempFile("part", null, dir)
            part.writeBytes(bytes)
            part.renameTo(file)
            trim()
        }
        val source = bounds { BitmapFactory.decodeFile(file.path, it) }
        var sample = 1
        while (source / (sample * 2) >= width) sample *= 2
        // A hardware bitmap goes to the GPU here, on this thread, not while a frame is being drawn.
        memory.get("${file.name}@$sample") ?: BitmapFactory.decodeFile(
            file.path,
            BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.HARDWARE },
        )?.also { memory.put("${file.name}@$sample", it) }
    }.getOrNull()

    private fun bounds(decode: (BitmapFactory.Options) -> Unit): Int =
        BitmapFactory.Options().apply { inJustDecodeBounds = true }.also(decode).outWidth

    private fun trim() {
        val files = dir.listFiles().orEmpty()
        if (files.size > KEPT) files.sortedBy { it.lastModified() }.take(files.size - KEPT).forEach { it.delete() }
    }
}

private fun download(url: String): ByteArray? = runCatching {
    val connection = URL(url).openConnection() as HttpsURLConnection
    connection.connectTimeout = 5_000
    connection.readTimeout = 8_000
    connection.inputStream.use { input ->
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            out.write(buffer, 0, read)
            if (out.size() > LARGEST_DOWNLOAD) return null
        }
        out.toByteArray()
    }
}.getOrNull()
