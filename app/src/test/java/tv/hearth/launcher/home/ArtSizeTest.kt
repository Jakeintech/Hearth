package tv.hearth.launcher.home

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.hearth.launcher.backdrop.cardHeight

class ArtSizeTest {
    @Test fun bannerWidth_keepsWhatTheAppShips_betweenATileAndTheBigCard() {
        assertEquals(640, bannerWidth(640, vector = false))
        assertEquals(720, bannerWidth(1280, vector = false))
        assertEquals(320, bannerWidth(160, vector = false))
        assertEquals(320, bannerWidth(-1, vector = false))
    }

    @Test fun bannerWidth_aDrawingHasNoPixels_soItIsDrawnLarge() = assertEquals(720, bannerWidth(320, vector = true))

    @Test fun cardHeight_neverStretchesAPictureMoreThanALittle() {
        assertEquals(117f, cardHeight(180, density = 2f), 0.5f)
        assertEquals(190f, cardHeight(405, density = 2f), 0f)
    }
}
