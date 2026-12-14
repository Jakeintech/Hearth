package tv.hearth.launcher.panel

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PanelLayoutTest {
    private fun item(id: String, isInput: Boolean = false) = PanelItem(id, id, 0, Intent(id), isInput)

    @Test fun panelLayout_oneLarge_twoPills_thenRoundButtons_withInputsNamed() {
        val layout = panelLayout(
            listOf("saver", "wifi", "sound", "display", "settings").map { item(it) } + item("hdmi1", isInput = true),
        )
        assertEquals("saver", layout.large?.id)
        assertEquals(listOf("wifi", "sound"), layout.pills.map { it.id })
        assertEquals(listOf("display", "settings"), layout.round.map { it.id })
        assertEquals(listOf("hdmi1"), layout.inputs.map { it.id })
    }
}
