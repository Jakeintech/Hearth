package tv.hearth.launcher.saver

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent

/** The screensaver on request. Hearth's own pictures end on any button. */
class SaverActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (startTvScreensaver()) {
            finish()
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { Saver() }
    }

    /**
     * Android gives apps no call for this; its own "start screensaver now" screen does it. Where a TV
     * lacks that screen, or has screensavers switched off, Hearth's pictures stand in.
     */
    private fun startTvScreensaver(): Boolean = runCatching {
        if (Settings.Secure.getInt(contentResolver, "screensaver_enabled", 1) == 0) return false
        startActivity(Intent().setClassName("com.android.systemui", "com.android.systemui.Somnambulator"))
    }.isSuccess

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_UP) finish()
        return true
    }
}
