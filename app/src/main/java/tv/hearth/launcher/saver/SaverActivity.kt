package tv.hearth.launcher.saver

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent

private const val FLYOVERS = "com.neilturner.aerialviews"

/** The screensaver on request. Hearth's own pictures end on any button. */
class SaverActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (startFlyovers()) {
            finish()
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { Saver() }
    }

    /**
     * Aerial Views, a separate open source app, plays moving aerial video and offers a screen that
     * starts it. Android gives apps no call to start the TV's screensaver, and not every TV has a
     * system screen that will, so this is asked for by name.
     */
    private fun startFlyovers(): Boolean = runCatching {
        startActivity(Intent().setClassName(FLYOVERS, "$FLYOVERS.ui.screensaver.TestActivity"))
    }.isSuccess

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_UP) finish()
        return true
    }
}
