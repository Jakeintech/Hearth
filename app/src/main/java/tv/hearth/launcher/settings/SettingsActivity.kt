package tv.hearth.launcher.settings

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import tv.hearth.launcher.home.HomeViewModel
import tv.hearth.launcher.ui.HearthTheme

/** Hearth's own settings, opened from Control Center. */
class SettingsActivity : ComponentActivity() {
    private val model: HomeViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        model.reload()
        setContent { HearthTheme { SettingsScreen(model) } }
    }
}
