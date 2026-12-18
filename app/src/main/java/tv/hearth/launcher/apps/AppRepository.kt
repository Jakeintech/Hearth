package tv.hearth.launcher.apps

import android.content.Context
import android.content.Intent

/** The installed apps a remote can open: one tile per app, its TV screen preferred. */
class AppRepository(private val context: Context) {
    fun load(): List<AppEntry> {
        val pm = context.packageManager
        val helpers = Helpers(context)
        return listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)
            .flatMap { pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(it), 0) }
            .map { it.activityInfo }
            .filter { it.packageName != context.packageName }
            .distinctBy { it.packageName }
            .map { AppEntry(it.packageName, it.loadLabel(pm).toString(), it.name, helpers.isHelper(it)) }
    }
}
