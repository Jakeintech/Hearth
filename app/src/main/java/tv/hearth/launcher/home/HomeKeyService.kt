package tv.hearth.launcher.home

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.provider.Settings
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import tv.hearth.launcher.HomeActivity

/**
 * Optional, for TVs that ignore the default-launcher setting. It acts on the Home key, and on one
 * spare button if the owner has named it: it asks for no screen content and no events.
 */
class HomeKeyService : AccessibilityService() {
    private var taking = false
    private var opening: Intent? = null

    fun onKeyEventForTest(event: KeyEvent) = onKeyEvent(event)

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_HOME) return spare(event)
        val health = HomeHealth(this)
        // A press is decided once, on the way down, so that its release goes the same way.
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) taking = health.canOpen()
        return when (homeKeyDecision(event.keyCode, event.action, taking)) {
            KeyDecision.Pass -> false
            KeyDecision.Consume -> true
            KeyDecision.ConsumeAndOpen -> open(health)
        }
    }

    /** The owner's spare button, if this is it and its app is still there; otherwise the TV's. */
    private fun spare(event: KeyEvent): Boolean {
        val chosen = remoteButton(Settings.Global.getString(contentResolver, "hearth_remote_button"))
        if (chosen?.keyCode != event.keyCode) return false
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            opening = packageManager.getLeanbackLaunchIntentForPackage(chosen.packageName)
                ?: packageManager.getLaunchIntentForPackage(chosen.packageName)
        }
        val intent = opening ?: return false
        if (event.action == KeyEvent.ACTION_UP) runCatching { startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        return true
    }

    private fun open(health: HomeHealth): Boolean {
        health.requested()
        return runCatching {
            // The category is how Home knows to go back to its first app.
            startActivity(
                Intent(this, HomeActivity::class.java).addCategory(Intent.CATEGORY_HOME)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.isSuccess
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) = Unit

    override fun onInterrupt() = Unit
}
