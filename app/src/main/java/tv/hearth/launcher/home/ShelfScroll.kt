package tv.hearth.launcher.home

/**
 * How far Home scrolls to show the focused tile. Android TV's own rule pulls focus to the upper
 * third, which would lift the dock off its place; tvOS leaves it low until you move below it.
 */
fun shelfScroll(offset: Float, size: Float, container: Float, margin: Float, restTop: Float): Float {
    val overflow = offset + size - (container - margin)
    return when {
        overflow > 0f -> overflow
        offset < restTop -> offset - restTop
        else -> 0f
    }
}
