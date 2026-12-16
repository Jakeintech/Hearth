package tv.hearth.launcher.home

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What TCL's start-up list looks for, and what keeps Hearth out of the TV's list of inputs. */
@RunWith(RobolectricTestRunner::class)
class BootPassServiceTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val found = context.packageManager
        .queryIntentServices(Intent("android.media.tv.TvInputService"), PackageManager.GET_META_DATA)
        .map { it.serviceInfo }.filter { it.packageName == context.packageName }

    @Test
    fun `it is found as a TV input that only the system can bind`() {
        assertEquals(listOf("android.permission.BIND_TV_INPUT"), found.map { it.permission })
    }

    @Test
    fun `it describes no input, so the TV has none to list`() {
        assertNull(found.single().metaData?.get("android.media.tv.input"))
    }
}
