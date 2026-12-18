package tv.hearth.launcher.apps

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LayoutStoreTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private fun app(k: String) = AppEntry(k, k.uppercase(), "$k.Main")
    private fun LayoutStore.arr(vararg k: String) =
        arrange(k.map(::app)) { f, _ -> AppEntry(f.key, f.name, "") }
    private fun LayoutStore.keys(vararg k: String) = arr(*k).home.map { it.key }

    @Test fun arrange_newApp_joinsAtEnd() {
        val store = LayoutStore(context)
        store.keys("b", "c")
        assertEquals(listOf("b", "c", "a"), store.keys("a", "b", "c"))
    }

    @Test fun arrange_missingThenReturned_keepsPlace() {
        val store = LayoutStore(context)
        store.keys("a", "b", "c")
        assertEquals(listOf("a", "c"), store.keys("a", "c"))
        assertEquals(listOf("a", "b", "c"), LayoutStore(context).keys("a", "b", "c"))
    }

    @Test fun arrange_corruptFolderJson_startsWithNoFolders() {
        context.getSharedPreferences("layout", Context.MODE_PRIVATE).edit().putString("folders", "{not json").commit()
        val store = LayoutStore(context)
        assertEquals(listOf("a"), store.keys("a"))
        assertTrue(store.folders().isEmpty())
    }

    @Test fun arrange_emptyList_returnsEmptyHome() {
        assertTrue(LayoutStore(context).keys().isEmpty())
    }

    @Test fun move_ontoLaterTile_shiftsBetween() {
        val store = LayoutStore(context)
        store.keys("a", "b", "c")
        store.move("a", "c")
        assertEquals(listOf("b", "c", "a"), store.keys("a", "b", "c"))
    }

    @Test fun putInFolder_lastAppLeaves_folderRemoved() {
        val store = LayoutStore(context)
        store.keys("a", "b")
        val id = store.putInFolder("a", null, "Folder")
        assertEquals(listOf("folder:$id", "b"), store.keys("a", "b"))
        store.takeOutOfFolder("a")
        assertEquals(listOf("a", "b"), store.keys("a", "b"))
        assertTrue(store.folders().isEmpty())
    }

    @Test fun hide_thenUnhide_restoresPosition() {
        val store = LayoutStore(context)
        store.keys("a", "b", "c")
        store.hide("b")
        assertEquals(listOf("a", "c"), store.keys("a", "b", "c"))
        assertEquals(listOf("b"), store.arr("a", "b", "c").hidden.map { it.key })
        store.unhide("b")
        assertEquals(listOf("a", "b", "c"), store.keys("a", "b", "c"))
    }

    @Test fun pinToDock_movesToFront_evenFromAFolder() {
        val store = LayoutStore(context)
        store.keys("a", "b", "c")
        store.pinToDock("c")
        assertEquals(listOf("c", "a", "b"), store.keys("a", "b", "c"))
        store.putInFolder("b", null, "Folder")
        store.pinToDock("b")
        assertEquals(listOf("b", "c", "a"), store.keys("a", "b", "c"))
    }

    @Test fun arrange_helper_isHiddenUntilAskedFor_evenIfItWasOnHomeBefore() {
        LayoutStore(context).keys("a", "b", "c")
        val apps = listOf(app("a"), app("b").copy(helper = true), app("c"))
        fun read() = LayoutStore(context).arrange(apps) { f, _ -> AppEntry(f.key, f.name, "") }
        assertEquals(listOf("a", "c"), read().home.map { it.key })
        assertEquals(listOf("b"), read().hidden.map { it.key })
        LayoutStore(context).unhide("b")
        assertEquals(listOf("a", "b", "c"), read().home.map { it.key })
        assertTrue(read().hidden.isEmpty())
        LayoutStore(context).hide("b")
        assertEquals(listOf("b"), read().hidden.map { it.key })
        LayoutStore(context).unhide("b")
        assertEquals(listOf("a", "b", "c"), read().home.map { it.key })
    }

    @Test fun arrange_helperInAFolder_isHiddenThereToo() {
        val store = LayoutStore(context)
        store.keys("a", "b")
        val id = store.putInFolder("a", null, "Folder")
        store.putInFolder("b", id, "Folder")
        val apps = listOf(app("a"), app("b").copy(helper = true))
        val arranged = store.arrange(apps) { f, _ -> AppEntry(f.key, f.name, "") }
        assertEquals(listOf("a"), arranged.folders[id]!!.map { it.key })
        assertEquals(listOf("b"), arranged.hidden.map { it.key })
    }

    /** Settings and Home each hold their own store over the same preferences. */
    @Test fun aChangeByOneStore_isNotOverwrittenByAnother() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val apps = listOf(AppEntry("a", "a", ""), AppEntry("b", "b", ""))
        fun LayoutStore.keys() = arrange(apps) { f, _ -> AppEntry(f.key, f.name, "") }.home.map { it.key }
        val home = LayoutStore(context)
        home.keys()
        home.hide("a")
        val settings = LayoutStore(context)
        settings.keys()
        settings.unhide("a")
        assertEquals(listOf("a", "b"), home.keys())
        settings.pinToDock("b")
        assertEquals(listOf("b", "a"), home.keys())
    }
}
