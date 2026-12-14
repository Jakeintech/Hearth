package tv.hearth.launcher.sound

import android.app.Application
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import tv.hearth.launcher.settings.HearthSettings

/** Hearth's sounds have their own switch: a TV with its system sounds off can still have them. */
@RunWith(RobolectricTestRunner::class)
class SoundSettingTest {
    @Test fun sounds_areOnUntilTurnedOffInHearth_whateverTheTvSays() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Settings.System.putInt(app.contentResolver, Settings.System.SOUND_EFFECTS_ENABLED, 0)
        assertTrue(soundsWanted(app))
        HearthSettings(app).sounds = false
        assertFalse(soundsWanted(app))
    }
}
