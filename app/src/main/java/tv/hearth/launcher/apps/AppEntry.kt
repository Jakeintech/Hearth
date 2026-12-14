package tv.hearth.launcher.apps

/** A tile on Home. [key] is the package name, or `folder:<id>`; [activity] is what OK opens. */
data class AppEntry(val key: String, val label: String, val activity: String)
