package tv.hearth.launcher.now

import org.junit.Assert.assertEquals
import org.junit.Test

class TitlePartsTest {
    @Test fun aDashSplitsTheNameFromTheVersion_andFromKeepsItsWord() {
        assertEquals("My Body Isn't Ready" to "Orchestral Version from Sound City", titleParts("My Body Isn't Ready - Orchestral Version from Sound City"))
        assertEquals("Good Life" to "2026 Remastered", titleParts("Good Life - 2026 Remastered"))
    }

    @Test fun brackets_loseTheirBrackets() {
        assertEquals("Without You" to "feat. Usher", titleParts("Without You (feat. Usher)"))
        assertEquals("Song" to "Live", titleParts("Song [Live]"))
        assertEquals("If You're Too Shy" to "Let Me Know, Edit", titleParts("If You're Too Shy (Let Me Know) - Edit"))
    }

    @Test fun featAndFrom_keepTheirWord() {
        assertEquals("Paris" to "feat. Someone", titleParts("Paris feat. Someone"))
        assertEquals("Theme" to "from The Movie", titleParts("Theme from The Movie"))
    }

    @Test fun aPlainTitle_hasNoDetail_andAnEmptyNameIsNotSplit() {
        assertEquals("Breakeven" to null, titleParts("Breakeven"))
        assertEquals("(Intro)" to null, titleParts("(Intro)"))
        assertEquals("Heart-Shaped Box" to null, titleParts("Heart-Shaped Box"))
    }
}
