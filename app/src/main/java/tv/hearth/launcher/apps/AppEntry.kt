package tv.hearth.launcher.apps

/**
 * A tile on Home. [key] is the package name, or `folder:<id>`; [activity] is what OK opens. A [helper] is a
 * part of the TV rather than an app to open, and is hidden until the owner asks for it: see [isHelper].
 */
data class AppEntry(val key: String, val label: String, val activity: String, val helper: Boolean = false)
