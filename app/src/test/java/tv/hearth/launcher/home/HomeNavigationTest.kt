package tv.hearth.launcher.home

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.runtime.CompositionLocalProvider
import tv.hearth.launcher.sound.LocalSounds
import tv.hearth.launcher.sound.Sounds
import tv.hearth.launcher.shelf.PosterImages
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.SemanticsNodeInteraction
import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Six in the dock (a1 to a6) and three below (a7 to a9), moved through as tvOS does it. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w960dp-h540dp-land-xhdpi")
class HomeNavigationTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context = RuntimeEnvironment.getApplication()
    private lateinit var model: HomeViewModel
    private val noises = mutableListOf<String>()
    private val heard = object : Sounds {
        override fun moved() { noises += "move" }
        override fun selected(): Boolean { noises += "select"; return true }
        override fun back() { noises += "back" }
    }

    /** Apple draws one kind of top shelf or the other; here the picture's width decides. */
    private val images = PosterImages(java.nio.file.Files.createTempDirectory("posters").toFile()) { url ->
        val width = if ("wide" in url) 1920 else 480
        java.io.ByteArrayOutputStream().also {
            Bitmap.createBitmap(width, width * 9 / 16, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.PNG, 100, it)
        }.toByteArray()
    }

    @Before fun setUp() {
        // As with a remote. Under touch, Android 9 gives a window that opens no focus.
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        val pm = shadowOf(context.packageManager)
        for (name in (1..9).map { "a$it" }) {
            val component = ComponentName(name, "$name.Main")
            pm.addActivityIfNotPresent(component).nonLocalizedLabel = name
            pm.addIntentFilterForActivity(
                component,
                IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER) },
            )
        }
        model = HomeViewModel(context).also { it.reload() }
        rule.setContent { CompositionLocalProvider(LocalSounds provides heard) { HomeScreen(model, homePresses = 0, images = images, lyricsFrom = lyricsSource) } }
        rule.waitForIdle()
    }

    private fun press(keys: List<Key>) {
        for (key in keys) {
            rule.onRoot().performKeyInput { keyDown(key); keyUp(key) }
            rule.waitForIdle()
        }
    }

    private fun assertFocus(name: String) = rule.onNodeWithContentDescription(name).assertIsFocused()

    private fun back() {
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
    }

    @Test fun right_atTheEndOfAShortRow_staysPut() {
        press(listOf(Key.DirectionDown, Key.DirectionRight, Key.DirectionRight, Key.DirectionRight))
        assertFocus("a9")
    }

    @Test fun down_fromTheLastColumn_takesTheEndOfAShortRow() {
        press(listOf(Key.DirectionRight, Key.DirectionRight, Key.DirectionRight, Key.DirectionRight, Key.DirectionRight))
        press(listOf(Key.DirectionDown))
        assertFocus("a9")
    }

    @Test fun upThenDown_keepsTheColumn() {
        press(listOf(Key.DirectionRight, Key.DirectionDown))
        assertFocus("a8")
        press(listOf(Key.DirectionUp))
        assertFocus("a2")
    }

    @Test fun up_fromTheDock_reachesTheClock_andDownComesBack() {
        press(listOf(Key.DirectionRight, Key.DirectionUp))
        assertFocus("Control Center")
        press(listOf(Key.DirectionDown))
        assertFocus("a2")
    }

    @Test fun back_returnsToTheFirstApp() {
        press(listOf(Key.DirectionDown, Key.DirectionRight))
        back()
        assertFocus("a1")
    }

    @Test fun back_onTheFirstApp_startsTheScreensaver() {
        back()
        val started = shadowOf(rule.activity).nextStartedActivity
        assertEquals("tv.hearth.launcher.saver.SaverActivity", started?.component?.className)
    }

    private fun publish(size: String) {
        val posters = listOf("First film", "Second film")
            .map { tv.hearth.launcher.shelf.Poster(it, "https://x.test/$size/${it.first()}.png", null, false) }
        rule.runOnIdle { model.showPosters(mapOf("a1" to posters)) }
        rule.mainClock.advanceTimeBy(1_000)
    }

    private fun await(exists: () -> SemanticsNodeInteraction) =
        rule.waitUntil(5_000) { rule.mainClock.advanceTimeBy(100); runCatching { exists().assertExists() }.isSuccess }

    private fun card(title: String) = rule.onNodeWithContentDescription(title)

    @Test fun smallPosters_areARow_thatUpEnters_thenTheClock_andDownComesBack() {
        publish("small")
        await { card("First film") }
        press(listOf(Key.DirectionUp))
        assertFocus("First film")
        press(listOf(Key.DirectionRight))
        assertFocus("Second film")
        press(listOf(Key.DirectionUp))
        assertFocus("Control Center")
        press(listOf(Key.DirectionDown, Key.DirectionDown))
        assertFocus("a1")
    }

    @Test fun back_fromTheRow_returnsToItsApp() {
        publish("small")
        await { card("First film") }
        press(listOf(Key.DirectionUp))
        back()
        assertFocus("a1")
    }

    @Test fun largePosters_fillTheScreen_withAHint_andNoRow() {
        publish("wide")
        await { rule.onNodeWithText("Press Up for full screen") }
        card("First film").assertDoesNotExist()
    }

    @Test fun fullScreen_pagesWithoutWrapping_downStays_andBackReturns() {
        publish("wide")
        await { rule.onNodeWithText("Press Up for full screen") }
        press(listOf(Key.DirectionUp))
        assertFocus("First film")
        press(listOf(Key.DirectionLeft))
        assertFocus("First film")
        press(listOf(Key.DirectionRight, Key.DirectionRight))
        assertFocus("Second film")
        press(listOf(Key.DirectionDown))
        assertFocus("Second film")
        back()
        assertFocus("a1")
    }

    @Test fun fourPerRow_keepsTheDockOnTheScreen() {
        tv.hearth.launcher.settings.HearthSettings(context).columns = 4
        rule.runOnIdle { model.reload() }
        rule.waitForIdle()
        val bottom = rule.onNodeWithContentDescription("a1").getUnclippedBoundsInRoot().bottom
        org.junit.Assert.assertTrue("dock bottom at $bottom", bottom.value <= 520f)
    }

    @Test fun theClock_opensControlCenter_onItsFirstButton() {
        press(listOf(Key.DirectionUp, Key.DirectionCenter))
        rule.onNodeWithText("Screensaver").assertIsFocused()
    }

    @Test fun insideAFolder_focusSurvivesRemovingTheFocusedApp() {
        rule.runOnIdle {
            model.addToFolder("a1", null, "Folder")
            model.addToFolder("a2", model.folderChoices().first().key, "Folder")
            model.launch(model.folderChoices().first().key)
        }
        rule.waitForIdle()
        assertFocus("a1")
        rule.runOnIdle { model.takeOutOfFolder("a1") }
        rule.waitForIdle()
        assertFocus("a2")
    }

    @Test fun fullScreen_saysWhichEpisodeAndHowMuchIsLeft() {
        val poster = tv.hearth.launcher.shelf.Poster(
            "A show", "https://x.test/wide/a.png", null, true,
            episodeTitle = "The one", season = "2", episode = "5",
            durationMillis = 2_400_000, positionMillis = 600_000,
        )
        rule.runOnIdle { model.showPosters(mapOf("a1" to listOf(poster))) }
        await { rule.onNodeWithText("S2, E5 · The one") }
        rule.onNodeWithText("30 min left").assertExists()
        rule.onNodeWithText("CONTINUE WATCHING").assertExists()
        press(listOf(Key.DirectionUp))
        await { rule.onNodeWithText("Resume") }
    }

    private val lyricsAsked = mutableListOf<String>()
    private val lyricsSource = tv.hearth.launcher.now.LyricsSource { url ->
        lyricsAsked += url
        """{"syncedLyrics":"[00:00.00] Sing along\n[01:30.00] Later"}"""
    }

    private val calls = mutableListOf<String>()
    private val controls = object : tv.hearth.launcher.now.Controls {
        override fun playPause() { calls += "playPause" }
        override fun next() { calls += "next" }
        override fun previous() { calls += "previous" }
        override fun open() { calls += "open" }
        override fun skipTo(id: Long) { calls += "skipTo$id" }
        override fun seekTo(positionMillis: Long) { calls += "seekTo$positionMillis" }
        override val canSeek: Boolean get() = seekable
    }
    private var seekable = false

    private fun play(packageName: String = "p", upNext: List<tv.hearth.launcher.now.QueueEntry> = emptyList()) = rule.runOnIdle {
        model.showNow(tv.hearth.launcher.now.NowPlaying(packageName, "A song", "A band", null, null, true, 0, 0, 1f, 60_000, controls, upNext = upNext))
    }

    @Test fun nowPlaying_growsWhenReached_buttonsAreInARow_clockIsToTheRight_andDownIsTheApps() {
        play()
        await { rule.onNodeWithContentDescription("Now playing: A song") }
        press(listOf(Key.DirectionUp))
        assertFocus("Now playing: A song")
        press(listOf(Key.DirectionLeft))
        assertFocus("Previous")
        press(listOf(Key.DirectionLeft))
        assertFocus("Previous")
        press(listOf(Key.DirectionRight, Key.DirectionRight))
        assertFocus("Next")
        press(listOf(Key.DirectionRight))
        assertFocus("Control Center")
        press(listOf(Key.DirectionLeft))
        assertFocus("Now playing: A song")
        press(listOf(Key.DirectionDown))
        assertFocus("a1")
    }

    @Test fun nowPlaying_buttonsPressTheirControls() {
        play()
        await { rule.onNodeWithContentDescription("Now playing: A song") }
        press(listOf(Key.DirectionUp, Key.DirectionCenter, Key.DirectionLeft, Key.DirectionCenter, Key.DirectionRight, Key.DirectionRight, Key.DirectionCenter))
        assertEquals(listOf("playPause", "previous", "next"), calls)
    }

    @Test fun player_opensWithUp_pausesWithOK_skipsWithTheArrows_andBackLeaves() {
        play()
        await { rule.onNodeWithContentDescription("Now playing: A song") }
        press(listOf(Key.DirectionUp, Key.DirectionUp))
        await { rule.onNodeWithText("Backgrounds") }
        press(listOf(Key.DirectionRight, Key.DirectionLeft, Key.DirectionCenter))
        assertEquals(listOf("next", "previous", "playPause"), calls)
        back()
        rule.onNodeWithText("Backgrounds").assertDoesNotExist()
        assertFocus("Now playing: A song")
    }

    @Test fun player_tabsChooseTheView_backgroundsAreChosenWithTheArrows_okReturnsToTheSong() {
        play()
        await { rule.onNodeWithContentDescription("Now playing: A song") }
        press(listOf(Key.DirectionUp, Key.DirectionUp, Key.DirectionUp, Key.DirectionRight, Key.DirectionRight, Key.DirectionDown))
        await { rule.onNodeWithText("Earth") }
        assertEquals(tv.hearth.launcher.now.PlayerStyle.Colours, model.playerStyle)
        press(listOf(Key.DirectionRight, Key.DirectionRight))
        assertEquals(tv.hearth.launcher.now.PlayerStyle.Waves, model.playerStyle)
        press(List(5) { Key.DirectionRight })
        assertEquals(tv.hearth.launcher.now.PlayerStyle.Still, model.playerStyle)
        press(listOf(Key.DirectionCenter))
        rule.onNodeWithText("Earth").assertDoesNotExist()
        assertEquals(emptyList<String>(), calls)
        assertEquals("still", tv.hearth.launcher.settings.HearthSettings(context).playerStyle)
    }

    @Test fun player_backClosesTheTabsThenTheView_thenThePlayer() {
        play()
        await { rule.onNodeWithContentDescription("Now playing: A song") }
        press(listOf(Key.DirectionUp, Key.DirectionUp, Key.DirectionUp, Key.DirectionRight, Key.DirectionRight, Key.DirectionDown))
        await { rule.onNodeWithText("Earth") }
        back()
        rule.onNodeWithText("Earth").assertDoesNotExist()
        rule.onNodeWithText("Backgrounds").assertExists()
        back()
        rule.onNodeWithText("Backgrounds").assertDoesNotExist()
        assertFocus("Now playing: A song")
    }

    @Test fun upNext_isATab_onlyWhenTheAppSharesAQueue_andOKPlaysTheHighlightedSong() {
        play()
        await { rule.onNodeWithContentDescription("Now playing: A song") }
        press(listOf(Key.DirectionUp, Key.DirectionUp))
        await { rule.onNodeWithText("Backgrounds") }
        rule.onNodeWithText("Up Next").assertDoesNotExist()
        play(upNext = listOf(tv.hearth.launcher.now.QueueEntry(7, "Second song", "B"), tv.hearth.launcher.now.QueueEntry(9, "Third song", "C")))
        await { rule.onNodeWithText("Up Next") }
        press(listOf(Key.DirectionUp, Key.DirectionRight, Key.DirectionRight, Key.DirectionDown))
        await { rule.onNodeWithText("Third song") }
        press(listOf(Key.DirectionDown, Key.DirectionCenter))
        assertEquals(listOf("skipTo9"), calls)
    }

    @Test fun lyrics_areOffByDefault_nothingIsAsked_andTheTabOffersTheSwitch() {
        play()
        await { rule.onNodeWithContentDescription("Now playing: A song") }
        press(listOf(Key.DirectionUp, Key.DirectionUp, Key.DirectionUp, Key.DirectionRight, Key.DirectionDown))
        await { rule.onNodeWithText("Lyrics are off") }
        assertEquals(emptyList<String>(), lyricsAsked)
        press(listOf(Key.DirectionCenter))
        await { rule.onNodeWithText("Sing") }
        assertEquals(true, model.showsLyrics)
        // Down steps how early the words show (on time by default), and past the last step it switches them off.
        press(listOf(Key.DirectionDown))
        assertEquals(250, model.lyricsLead)
        assertEquals(true, model.showsLyrics)
        press(List(4) { Key.DirectionDown })
        assertEquals(1500, model.lyricsLead)
        press(listOf(Key.DirectionDown))
        await { rule.onNodeWithText("Lyrics are off") }
        assertEquals(false, model.showsLyrics)
    }

    @Test fun lyrics_whenTurnedOn_areOnlyFetchedOnceThePlayerOpens_andHaveTheirOwnTab() {
        rule.runOnIdle { model.chooseLyrics(true) }
        play()
        await { rule.onNodeWithContentDescription("Now playing: A song") }
        assertEquals(emptyList<String>(), lyricsAsked)
        press(listOf(Key.DirectionUp, Key.DirectionUp))
        await { rule.onNodeWithText("Lyrics") }
        assertEquals(true, "artist_name=A+band" in lyricsAsked.first() && "track_name=A+song" in lyricsAsked.first())
        press(listOf(Key.DirectionUp, Key.DirectionRight, Key.DirectionDown))
        await { rule.onNodeWithText("Sing") }
        back()
        rule.onNodeWithText("Sing").assertDoesNotExist()
    }

    @Test fun player_rightJumpsFifteenSeconds_andTwoQuickPressesSkipTheSong() {
        seekable = true
        play()
        await { rule.onNodeWithContentDescription("Now playing: A song") }
        press(listOf(Key.DirectionUp, Key.DirectionUp))
        await { rule.onNodeWithText("Backgrounds") }
        press(listOf(Key.DirectionDown, Key.DirectionRight))
        assertEquals(true, calls.single().startsWith("seekTo"))
        calls.clear()
        press(listOf(Key.DirectionRight, Key.DirectionRight))
        assertEquals(listOf("next"), calls.filter { it == "next" })
    }

    @Test fun onThePlayingApp_upGoesStraightToThePlayer() {
        play("a1")
        await { rule.onNodeWithContentDescription("Now playing: A song") }
        press(listOf(Key.DirectionUp))
        assertFocus("Now playing: A song")
    }

    @Test fun fullScreenPosters_upGoesToThePlayer_whenSomethingPlays() {
        publish("wide")
        await { rule.onNodeWithText("Press Up for full screen") }
        play()
        press(listOf(Key.DirectionUp, Key.DirectionUp))
        assertFocus("Now playing: A song")
    }

    @Test fun theMusicStopping_closesThePlayer() {
        play()
        await { rule.onNodeWithContentDescription("Now playing: A song") }
        press(listOf(Key.DirectionUp, Key.DirectionUp))
        await { rule.onNodeWithText("Backgrounds") }
        rule.runOnIdle { model.showNow(null) }
        // The player waits a moment (between songs an app can report nothing) before it gives the screen up.
        rule.waitUntil(timeoutMillis = 5_000) { runCatching { assertFocus("a1") }.isSuccess }
        rule.onNodeWithText("Backgrounds").assertDoesNotExist()
    }

    @Test fun aSoundForEachMove_andNoneAtTheEndOfARow() {
        noises.clear()
        press(listOf(Key.DirectionRight))
        assertEquals(listOf("move"), noises)
        press(listOf(Key.DirectionLeft))
        noises.clear()
        press(listOf(Key.DirectionLeft))
        assertEquals(emptyList<String>(), noises)
        press(listOf(Key.DirectionRight))
        noises.clear()
        back()
        assertEquals(listOf("back", "move"), noises)
    }
}
