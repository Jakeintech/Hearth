package tv.hearth.launcher.shelf

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PosterImagesTest {
    @get:Rule val folder = TemporaryFolder()
    private var fetches = 0

    private fun png(): ByteArray = ByteArrayOutputStream().also {
        Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()

    private fun images(body: ByteArray?) = PosterImages(folder.root) { fetches++; body }

    @Test fun load_plainHttp_isRefusedWithoutFetching() {
        assertNull(images(png()).load("http://x.test/a.png"))
        assertEquals(0, fetches)
    }

    @Test fun load_secondTime_comesFromDisk() {
        assertNotNull(images(png()).load("https://x.test/a.png"))
        assertNotNull(images(null).load("https://x.test/a.png"))
        assertEquals(1, fetches)
    }

    @Test fun load_notAPicture_isNull_andNotKept() {
        assertNull(images("<html>".toByteArray()).load("https://x.test/a.png"))
        assertEquals(0, folder.root.listFiles()!!.size)
    }
}
