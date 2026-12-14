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

    @Test fun cardHeight_neverStretchesAPicture() {
        assertEquals(90f, cardHeight(180, density = 2f), 0f)
        assertEquals(190f, cardHeight(512, density = 2f), 0f)
    }

    @Test fun bigCard_takesTheBanner_onlyWhenItHasThePixels() {
        assertEquals(true, bannerFillsCard(640, vector = false))
        assertEquals(true, bannerFillsCard(320, vector = true))
        assertEquals(false, bannerFillsCard(320, vector = false))
    }

    @Test fun iconPixels_aDrawingIsDrawnLarge_aPictureKeepsItsOwnSize() {
        assertEquals(512, iconPixels(108, scalable = true))
        assertEquals(192, iconPixels(192, scalable = false))
        assertEquals(512, iconPixels(1024, scalable = false))
    }

    @Test fun bigCard_takesTheIconOnlyWhenItIsLargeEnoughToStandThere() {
        assertEquals(true, cardTakesIcon(bannerFills = false, hasBanner = true, iconPixels = 512))
        assertEquals(false, cardTakesIcon(bannerFills = false, hasBanner = true, iconPixels = 130))
        assertEquals(false, cardTakesIcon(bannerFills = true, hasBanner = true, iconPixels = 512))
        assertEquals(true, cardTakesIcon(bannerFills = false, hasBanner = false, iconPixels = 130))
    }
}
