package tv.hearth.launcher

import tv.hearth.launcher.sound.appSounds
import tv.hearth.launcher.home.TV_LISTINGS
import androidx.activity.result.contract.ActivityResultContracts
import android.content.pm.PackageManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import tv.hearth.launcher.home.HomeHealth
import tv.hearth.launcher.home.HomeScreen
import tv.hearth.launcher.home.HomeViewModel
import tv.hearth.launcher.ui.HearthTheme

private const val HEALTHY_AFTER_MILLIS = 500L

class HomeActivity : ComponentActivity() {
    private val main = Handler(Looper.getMainLooper())
    private val healthy = Runnable { HomeHealth(this).resumed() }

    private val askListings = registerForActivityResult(ActivityResultContracts.RequestPermission()) { model.loadPosters() }

    private val model: HomeViewModel by viewModels()
    private var homePresses by mutableIntStateOf(0)

    private val packages = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = model.reload()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Back has nowhere to go from Home.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = Unit
        })
        registerReceiver(packages, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        })
        model.reload()
        model.loadPosters()
        // Asked once, the first time: it is what lets apps' posters be shown.
        val asked = getSharedPreferences("settings", MODE_PRIVATE)
        if (model.showsPosters && !asked.getBoolean("asked_listings", false) &&
            checkSelfPermission(TV_LISTINGS) != PackageManager.PERMISSION_GRANTED && knowsListings()
        ) {
            asked.edit().putBoolean("asked_listings", true).apply()
            runCatching { askListings.launch(TV_LISTINGS) }
        }
        setContent { HearthTheme { HomeScreen(model, homePresses) } }
    }

    /** Not every TV has the permission at all, and asking for one it lacks shows the owner nothing useful. */
    private fun knowsListings() = runCatching { packageManager.getPermissionInfo(TV_LISTINGS, 0) }.isSuccess

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) homePresses++
    }

    override fun onResume() {
        super.onResume()
        appSounds(this).hush(700)
        // Recorded a moment later, so that a crash while the screen is first drawn does not count.
        main.postDelayed(healthy, HEALTHY_AFTER_MILLIS)
        // Settings may have changed the row length, the wallpaper or what is hidden.
        model.reload()
        // What was watched since, and how far.
        model.loadPosters()
        model.watchNow()
    }

    override fun onPause() {
        model.stopWatchingNow()
        main.removeCallbacks(healthy)
        super.onPause()
    }

    override fun onDestroy() {
        unregisterReceiver(packages)
        super.onDestroy()
    }
}
