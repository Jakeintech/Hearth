package tv.hearth.launcher.home

import tv.hearth.launcher.now.NowSource
import tv.hearth.launcher.now.NowPlaying
import tv.hearth.launcher.shelf.readPosters
import tv.hearth.launcher.shelf.openIntent
import tv.hearth.launcher.shelf.Poster
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import androidx.lifecycle.viewModelScope
import android.content.pm.PackageManager
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import tv.hearth.launcher.apps.AppEntry
import tv.hearth.launcher.apps.AppRepository
import tv.hearth.launcher.apps.FOLDER_KEY_PREFIX
import tv.hearth.launcher.apps.LayoutStore
import tv.hearth.launcher.settings.HearthSettings

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = AppRepository(application)
    private val layout = LayoutStore(application)
    private val settings = HearthSettings(application)
    private var home: List<AppEntry> = emptyList()
    private var folders: Map<String, List<AppEntry>> by mutableStateOf(emptyMap())

    var columns by mutableIntStateOf(settings.columns)
        private set
    var wallpaper by mutableStateOf(settings.wallpaper)
        private set
    var hidden by mutableStateOf<List<AppEntry>>(emptyList())
        private set
    var state by mutableStateOf(HomeState(emptyList(), emptyList(), null))
        private set

    /** The tile being moved with the arrows, if any. */
    var moving by mutableStateOf<String?>(null)
        private set

    /** The folder shown open, if any. */
    var openFolder by mutableStateOf<String?>(null)
        private set

    /** The app with focus inside the open folder. */
    var folderFocus by mutableStateOf<String?>(null)
        private set

    fun reload() {
        val lastIndex = home.indexOfFirst { it.key == state.focused }
        val arrangement = layout.arrange(repository.load()) { folder, _ -> AppEntry(folder.key, folder.name, "") }
        columns = settings.columns
        wallpaper = settings.wallpaper
        home = arrangement.home
        hidden = arrangement.hidden
        folders = arrangement.folders.mapKeys { FOLDER_KEY_PREFIX + it.key }
        state = homeState(home, columns, state.focused, lastIndex)
        if (folders[openFolder].isNullOrEmpty()) openFolder = null
    }

    fun focus(key: String) {
        if (home.none { it.key == key }) folderFocus = key
        else if (state.focused != key) state = state.copy(focused = key)
    }

    fun entry(key: String?): AppEntry? =
        home.firstOrNull { it.key == key } ?: folders.values.firstNotNullOfOrNull { apps -> apps.firstOrNull { it.key == key } }

    fun folderApps(folder: String?): List<AppEntry> = folders[folder].orEmpty()

    /** The folders an app can be put in, as (key, name). */
    fun folderChoices(): List<AppEntry> = home.filter { it.key.startsWith(FOLDER_KEY_PREFIX) }

    fun closeFolder() {
        openFolder = null
        moving = null
    }

    /** Opens a folder, or the app. False, with Home brought up to date, if the app is gone. */
    fun launch(key: String): Boolean {
        val app = entry(key) ?: return false
        if (key.startsWith(FOLDER_KEY_PREFIX)) {
            openFolder = key
            return true
        }
        val opened = runCatching {
            getApplication<Application>().startActivity(
                Intent(Intent.ACTION_MAIN)
                    .setComponent(ComponentName(app.key, app.activity))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED),
            )
        }.isSuccess
        if (!opened) reload()
        return opened
    }

    /** Every app that can be seen, those in folders included. */
    fun allApps(): List<AppEntry> =
        home.flatMap { folders[it.key] ?: listOf(it) }.sortedBy { it.label.lowercase() }

    fun unhide(key: String) {
        layout.unhide(key)
        reload()
    }

    fun pinToDock(key: String) {
        layout.pinToDock(key)
        reload()
    }

    fun chooseColumns(count: Int) {
        settings.columns = count
        reload()
    }

    fun chooseWallpaper(name: String?) {
        settings.wallpaper = name
        reload()
    }

    /** What is playing, where the owner has let Hearth see it. */
    var now by mutableStateOf<NowPlaying?>(null)
        private set

    private val nowSource = NowSource(application) { now = it }

    fun showNow(playing: NowPlaying?) {
        now = playing
    }

    fun watchNow() = nowSource.start()

    fun stopWatchingNow() = nowSource.stop()

    override fun onCleared() = nowSource.stop()

    /** What apps offer to show above the dock, by package. */
    var posters by mutableStateOf<Map<String, List<Poster>>>(emptyMap())
        private set

    fun showPosters(byApp: Map<String, List<Poster>>) {
        posters = byApp
    }

    /** Reads what apps published, if the owner wants posters and has allowed it. */
    fun loadPosters() {
        val app = getApplication<Application>()
        if (!settings.posters || app.checkSelfPermission(TV_LISTINGS) != PackageManager.PERMISSION_GRANTED) {
            posters = emptyMap()
            return
        }
        viewModelScope.launch { posters = withContext(Dispatchers.IO) { readPosters(app.contentResolver) } }
    }

    /** Opens what the poster is for; the app itself if the link leads nowhere. */
    fun openPoster(app: String, poster: Poster) {
        val opened = openIntent(poster.intent, app)?.let { intent ->
            runCatching { getApplication<Application>().startActivity(intent) }.isSuccess
        } ?: false
        if (!opened) launch(app)
    }

    fun choosePosters(on: Boolean) {
        settings.posters = on
        showsPosters = on
        loadPosters()
    }

    var showsPosters by mutableStateOf(settings.posters)
        private set

    var playerStyle by mutableStateOf(tv.hearth.launcher.now.PlayerStyle.of(settings.playerStyle))
        private set

    fun choosePlayerStyle(style: tv.hearth.launcher.now.PlayerStyle) {
        settings.playerStyle = style.id
        playerStyle = style
    }

    var visualIntensity by mutableIntStateOf(settings.visualIntensity)
        private set

    fun chooseIntensity(step: Int) {
        settings.visualIntensity = step
        visualIntensity = settings.visualIntensity
    }

    var showsLyrics by mutableStateOf(settings.lyrics)
        private set

    fun chooseLyrics(on: Boolean) {
        settings.lyrics = on
        showsLyrics = on
    }

    var lyricsLead by mutableStateOf(settings.lyricsLead)
        private set

    fun chooseLyricsLead(millis: Int) {
        settings.lyricsLead = millis
        lyricsLead = millis
    }

    /** Down on the Lyrics tab: off, then on with the words shown 0, 0.25, 0.5 ... seconds early, then off. */
    fun stepLyrics() {
        val steps = LYRICS_LEADS
        if (!showsLyrics) {
            chooseLyrics(true)
            chooseLyricsLead(steps.first())
        } else {
            val next = steps.indexOf(lyricsLead) + 1
            if (next in 1..steps.lastIndex) chooseLyricsLead(steps[next]) else chooseLyrics(false)
        }
    }

    var playsSounds by mutableStateOf(settings.sounds)
        private set

    fun chooseSounds(on: Boolean) {
        settings.sounds = on
        playsSounds = on
    }

    fun startMove(key: String) {
        moving = key
        focus(key)
    }

    fun move(dir: Dir) {
        val key = moving ?: return
        val inside = folderApps(openFolder).takeIf { apps -> apps.any { it.key == key } }
        val list = inside ?: home
        val to = neighbor(list.indexOfFirst { it.key == key }, dir, columns, list.size) ?: return
        if (inside != null) layout.moveInFolder(key, list[to].key) else layout.move(key, list[to].key)
        reload()
        focus(key)
    }

    fun endMove() {
        moving = null
    }

    fun hide(key: String) {
        layout.hide(key)
        reload()
    }

    /** [folder] is a folder's key, or null for a new folder called [newName]. */
    fun addToFolder(key: String, folder: String?, newName: String) {
        layout.putInFolder(key, folder?.removePrefix(FOLDER_KEY_PREFIX), newName)
        reload()
    }

    fun takeOutOfFolder(key: String) {
        layout.takeOutOfFolder(key)
        reload()
        focus(key)
    }

    fun ungroup(folder: String) {
        layout.ungroup(folder.removePrefix(FOLDER_KEY_PREFIX))
        reload()
    }

    /** System apps cannot be removed, so they are not offered. */
    fun canUninstall(key: String): Boolean = runCatching {
        getApplication<Application>().packageManager.getApplicationInfo(key, 0).flags and ApplicationInfo.FLAG_SYSTEM == 0
    }.getOrDefault(false)

    /** The system asks the owner to confirm; Home reloads when the package goes. */
    fun uninstall(key: String) {
        runCatching {
            getApplication<Application>().startActivity(
                Intent(Intent.ACTION_DELETE, Uri.parse("package:$key")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }
}

const val TV_LISTINGS = "android.permission.READ_TV_LISTINGS"

/** The steps of how early the words can be shown, in milliseconds. */
val LYRICS_LEADS = listOf(0, 250, 500, 750, 1000, 1500)
