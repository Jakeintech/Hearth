package tv.hearth.launcher.home

import android.content.Context
import android.os.SystemClock
import androidx.core.content.edit

/** Remembers, across process deaths, whether the last request to open Home was answered. */
class HomeHealth(context: Context) {
    private val prefs = context.getSharedPreferences("home_health", Context.MODE_PRIVATE)

    fun canOpen(): Boolean =
        canOpenHome(prefs.getLong(REQUESTED, 0), prefs.getLong(RESUMED, 0), SystemClock.elapsedRealtime())

    /** Keeps the oldest unanswered request, so repeated presses do not reset the clock. */
    fun requested() {
        if (prefs.getLong(REQUESTED, 0) <= prefs.getLong(RESUMED, 0) ||
            prefs.getLong(REQUESTED, 0) > SystemClock.elapsedRealtime()
        ) prefs.edit(commit = true) { putLong(REQUESTED, SystemClock.elapsedRealtime()) }
    }

    fun resumed() = prefs.edit { putLong(RESUMED, SystemClock.elapsedRealtime()) }

    private companion object {
        const val REQUESTED = "requested"
        const val RESUMED = "resumed"
    }
}
