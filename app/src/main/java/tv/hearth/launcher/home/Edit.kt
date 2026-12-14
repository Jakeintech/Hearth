package tv.hearth.launcher.home

enum class Dir { Up, Down, Left, Right }

/** The tile a move in [dir] lands on, or null at an edge. Down into a short last row takes its end. */
fun neighbor(index: Int, dir: Dir, columns: Int, size: Int): Int? = when (dir) {
    Dir.Left -> (index - 1).takeIf { index % columns > 0 }
    Dir.Right -> (index + 1).takeIf { index % columns < columns - 1 && it < size }
    Dir.Up -> (index - columns).takeIf { it >= 0 }
    Dir.Down -> minOf(index + columns, size - 1).takeIf { it / columns > index / columns }
}

/** What holding OK on a tile offers. */
enum class MenuAction { Move, Folder, RemoveFromFolder, Ungroup, Hide, ChangeBackdrop, ClearBackdrop, Uninstall }

fun menuActions(isFolder: Boolean, inFolder: Boolean, canPick: Boolean, hasImage: Boolean, canUninstall: Boolean): List<MenuAction> =
    if (isFolder) listOf(MenuAction.Move, MenuAction.Ungroup) else listOfNotNull(
        MenuAction.Move,
        if (inFolder) MenuAction.RemoveFromFolder else MenuAction.Folder,
        MenuAction.Hide,
        MenuAction.ChangeBackdrop.takeIf { canPick },
        MenuAction.ClearBackdrop.takeIf { hasImage },
        MenuAction.Uninstall.takeIf { canUninstall },
    )
