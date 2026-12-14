package tv.hearth.launcher.home

/** From the dock's tile to the next row's, less the tile itself: the room for a name under it. */
const val ROW_GAP = 55f

/** The dock tile's bottom at rest; taller tiles start higher, so it never leaves the screen. */
private const val DOCK_BOTTOM = 487f
private const val HIGHEST = 90f
private const val LOWEST_BOTTOM = 451f
private const val ARRIVE = 180f

/**
 * How far up Home is scrolled, in dp, with focus on [row] (0 is the dock), as tvOS 27 does it: the
 * dock is the resting page; leaving it jumps the page up so the first row sits just under the dock;
 * after that the page moves only when the focused row would pass a limit, so going back up leaves
 * it still for a while.
 */
fun scrollFor(row: Int, current: Float, tileHeight: Float): Float {
    if (row <= 0) return 0f
    val dock = DOCK_BOTTOM - tileHeight
    val top = dock + row * (tileHeight + ROW_GAP)
    val from = if (current > 0f) current else dock + tileHeight + ROW_GAP - ARRIVE
    return from.coerceIn(top - (LOWEST_BOTTOM - tileHeight), top - HIGHEST)
}
