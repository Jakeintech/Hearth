package tv.hearth.launcher.home

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import tv.hearth.launcher.apps.AppEntry
import tv.hearth.launcher.apps.AppRepository
import tv.hearth.launcher.apps.LayoutStore

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = AppRepository(application)
    private val layout = LayoutStore(application)
    private var home: List<AppEntry> = emptyList()

    val columns = 6
    var state by mutableStateOf(HomeState(emptyList(), emptyList(), null))
        private set

    fun reload() {
        val lastIndex = home.indexOfFirst { it.key == state.focused }
        home = layout.arrange(repository.load()) { folder, _ -> AppEntry(folder.key, folder.name, "") }.home
        state = homeState(home, columns, state.focused, lastIndex)
    }

    fun focus(key: String) {
        if (state.focused != key) state = state.copy(focused = key)
    }

    fun entry(key: String?): AppEntry? = home.firstOrNull { it.key == key }

    /** False, with Home brought up to date, if the app is no longer there to open. */
    fun launch(key: String): Boolean {
        val app = entry(key) ?: return false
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
}
