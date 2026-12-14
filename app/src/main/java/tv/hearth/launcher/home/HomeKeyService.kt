package tv.hearth.launcher.home

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import tv.hearth.launcher.HomeActivity

/**
 * Optional, for TVs that ignore the default-launcher setting. It filters the Home key and nothing
 * else: it asks for no screen content and no events.
 */
class HomeKeyService : AccessibilityService() {
    private var taking = false

    fun onKeyEventForTest(event: KeyEvent) = onKeyEvent(event)

    override fun onKeyEvent(event: KeyEvent): Boolean {
        val health = HomeHealth(this)
        // A press is decided once, on the way down, so that its release goes the same way.
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) taking = health.canOpen()
        return when (homeKeyDecision(event.keyCode, event.action, taking)) {
            KeyDecision.Pass -> false
            KeyDecision.Consume -> true
            KeyDecision.ConsumeAndOpen -> open(health)
        }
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
