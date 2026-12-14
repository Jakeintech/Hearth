package tv.hearth.launcher.shelf

import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PostersTest {
    private fun row(pkg: String, title: String, art: String? = "https://x.test/$title.jpg", watchNext: Boolean = false) =
        Row(pkg, title, art, null, watchNext)

    @Test fun postersByApp_keepsSecurePictures_continueWatchingFirst_upToTheCap() {
        val posters = postersByApp(
            listOf(
                row("a", "one"), row("a", "two", art = "http://x.test/2.jpg"), row("a", "three", art = null),
                row("a", "four"), row("a", "seen", watchNext = true), row("b", "tcl", art = "android.resource://b/1"),
            ),
            cap = 2,
        )
        assertEquals(setOf("a"), posters.keys)
        assertEquals(listOf("seen", "one"), posters.getValue("a").map { it.title })
    }

    private fun open(intent: Intent) = openIntent(intent.toUri(Intent.URI_INTENT_SCHEME), "good.app")

    @Test fun openIntent_keepsTheLink_butOnlyIntoThePublishingApp() {
        val result = open(Intent(Intent.ACTION_VIEW, Uri.parse("https://x.test/film")))!!
        assertEquals("good.app", result.`package`)
        assertEquals("https://x.test/film", result.dataString)
    }

    @Test fun openIntent_dropsAnotherAppsScreen_grantsAndSelector() {
        val sneaky = Intent(Intent.ACTION_VIEW, Uri.parse("content://tv.hearth.launcher/x"))
            .setClassName("tv.hearth.launcher", "tv.hearth.launcher.settings.SettingsActivity")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val result = open(sneaky)!!
        assertNull(result.component)
        assertNull(result.selector)
        assertEquals("good.app", result.`package`)
        assertEquals(0, result.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    @Test fun openIntent_keepsAScreenOfThePublishingApp() {
        val own = Intent(Intent.ACTION_VIEW).setClassName("good.app", "good.app.Film")
        assertEquals("good.app.Film", open(own)!!.component?.className)
    }

    @Test fun openIntent_nothingUsable_isNull() {
        assertNull(openIntent(null, "good.app"))
        assertNull(openIntent("intent:#Intent;launchFlags=zz;end", "good.app"))
    }
}
