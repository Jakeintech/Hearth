package tv.hearth.launcher.home

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.hearth.launcher.home.MenuAction.*

class MenuActionsTest {
    @Test fun anApp_canMoveFolderHideAndUninstall() = assertEquals(
        listOf(Move, Folder, Hide, ChangeBackdrop, Uninstall),
        menuActions(isFolder = false, inFolder = false, canPick = true, hasImage = false, canUninstall = true),
    )

    @Test fun aSystemAppInAFolder_withItsOwnImage_andNoPicker() = assertEquals(
        listOf(Move, RemoveFromFolder, Hide, ClearBackdrop),
        menuActions(isFolder = false, inFolder = true, canPick = false, hasImage = true, canUninstall = false),
    )

    @Test fun aFolder_canOnlyMoveOrUngroup() = assertEquals(
        listOf(Move, Ungroup),
        menuActions(isFolder = true, inFolder = false, canPick = true, hasImage = false, canUninstall = false),
    )
}
