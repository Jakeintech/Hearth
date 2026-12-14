package tv.hearth.launcher.panel

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PanelItemsTest {
    private fun item(id: String) = PanelItem(id, id, 0, Intent(id))

    @Test fun panelItems_dropsUnresolvableKeepsOrder() {
        val items = panelItems(listOf(item("a"), item("b"), item("c"))) { it.action != "b" }
        assertEquals(listOf("a", "c"), items.map { it.id })
    }

    @Test fun panelItems_nothingResolves_isEmpty() {
        assertTrue(panelItems(listOf(item("a"))) { false }.isEmpty())
    }
}
