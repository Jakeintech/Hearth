package tv.hearth.launcher.backdrop

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackdropStoreTest {
    @get:Rule val temp = TemporaryFolder()

    private fun png(w: Int, h: Int): ByteArray = ByteArrayOutputStream().also {
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()

    private val junk = "not an image".toByteArray()

    @Test fun sampleSize_8kImage_is4() = assertEquals(4, sampleSize(7680, 4320))

    @Test fun sampleSize_small_is1() = assertEquals(1, sampleSize(100, 100))

    @Test fun save_largeImage_isStoredNoBiggerThanTheScreen() {
        val store = BackdropStore(temp.root)
        assertTrue(store.save("com.example") { png(4000, 3000).inputStream() })
        val bitmap = decodeBackdrop(store.imageFor("com.example")!!)!!
        assertTrue(bitmap.width <= 1920 && bitmap.height <= 1080)
    }

    @Test fun save_notAnImage_returnsFalseAndKeepsOldImage() {
        val store = BackdropStore(temp.root)
        store.save("com.example") { png(64, 36).inputStream() }
        assertFalse(store.save("com.example") { junk.inputStream() })
        assertNotNull(decodeBackdrop(store.imageFor("com.example")!!))
    }

    @Test fun save_nullStream_returnsFalse() {
        assertFalse(BackdropStore(temp.root).save("com.example") { null })
        assertNull(BackdropStore(temp.root).imageFor("com.example"))
    }

    @Test fun decode_aCorruptPushedFile_isNull() {
        assertNull(decodeBackdrop(File(temp.root, "com.example.jpg").apply { writeBytes(junk) }))
    }

    @Test fun imageFor_findsAPushedPng_andClearRemovesIt() {
        File(temp.root, "com.example.png").writeBytes(png(8, 8))
        val store = BackdropStore(temp.root)
        assertNotNull(store.imageFor("com.example"))
        store.clear("com.example")
        assertNull(store.imageFor("com.example"))
    }
}
