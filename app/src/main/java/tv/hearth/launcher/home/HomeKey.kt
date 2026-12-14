package tv.hearth.launcher.home

import android.view.KeyEvent

enum class KeyDecision { Pass, Consume, ConsumeAndOpen }

/** Only the Home key is ever taken, and only while Hearth is known to be able to open. */
fun homeKeyDecision(keyCode: Int, action: Int, canOpen: Boolean): KeyDecision = when {
    keyCode != KeyEvent.KEYCODE_HOME || !canOpen -> KeyDecision.Pass
    action == KeyEvent.ACTION_UP -> KeyDecision.ConsumeAndOpen
    else -> KeyDecision.Consume
}

private const val ANSWER_MILLIS = 3_000L

/**
 * False once a request to open Home went unanswered, so that a broken Hearth never traps the
 * owner: Home then falls through to the system until Hearth next comes to the front. Times are
 * milliseconds since boot, so a time "from the future" is from before a reboot.
 */
fun canOpenHome(requestedAt: Long, resumedAt: Long, now: Long): Boolean =
    requestedAt == 0L || requestedAt > now || resumedAt in requestedAt..now || now - requestedAt < ANSWER_MILLIS
