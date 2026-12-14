package tv.hearth.launcher.saver

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CreditsTest {
    @Test fun everyBundledImage_hasACreditLine_withLicence() {
        val images = File("src/main/assets/saver").listFiles().orEmpty()
        assertTrue("no bundled images", images.isNotEmpty())
        val credits = File("../docs/CREDITS.md").takeIf(File::exists)?.readLines().orEmpty()
        for (image in images) {
            val line = credits.firstOrNull { image.name in it }
            assertTrue("${image.name} has no credit", line != null && ("Public domain" in line || "CC0" in line))
        }
    }
}
