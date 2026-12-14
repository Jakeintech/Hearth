package tv.hearth.launcher.home

import tv.hearth.launcher.apps.AppEntry

data class HomeState(val dock: List<AppEntry>, val rows: List<List<AppEntry>>, val focused: String?)

/** Splits Home into the dock and the rows under it, keeping focus where the eye already is. */
fun homeState(home: List<AppEntry>, columns: Int, focused: String?, lastIndex: Int): HomeState {
    val kept = home.firstOrNull { it.key == focused } ?: home.getOrNull(lastIndex.coerceIn(0, maxOf(home.lastIndex, 0)))
    return HomeState(home.take(columns), home.drop(columns).chunked(columns), kept?.key)
}
