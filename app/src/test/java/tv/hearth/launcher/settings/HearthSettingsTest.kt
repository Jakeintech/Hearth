package tv.hearth.launcher.settings

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import tv.hearth.launcher.saver.saverImages

@RunWith(RobolectricTestRunner::class)
class HearthSettingsTest {
    private val context: Context = RuntimeEnvironment.getApplication()

    @Test fun columns_defaultsTo6() = assertEquals(6, HearthSettings(context).columns)

    @Test fun columns_outOfRange_clampsTo4to6() {
        HearthSettings(context).columns = 2
        assertEquals(4, HearthSettings(context).columns)
        HearthSettings(context).columns = 9
        assertEquals(6, HearthSettings(context).columns)
    }

    @Test fun wallpaper_bundledPicture_isKept() {
        val name = saverImages(context).first()
        HearthSettings(context).wallpaper = name
        assertEquals(name, HearthSettings(context).wallpaper)
    }

    @Test fun wallpaper_unknownAsset_readsAsNull() {
        HearthSettings(context).wallpaper = "gone.jpg"
        assertNull(HearthSettings(context).wallpaper)
    }
}
