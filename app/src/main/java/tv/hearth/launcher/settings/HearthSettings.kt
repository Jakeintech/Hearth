package tv.hearth.launcher.settings

import android.content.Context
import tv.hearth.launcher.saver.saverImages

class HearthSettings(private val context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    /** Icons per row, 4 to 6. */
    var columns: Int
        get() = prefs.getInt("columns", 6).coerceIn(4, 6)
        set(value) = prefs.edit().putInt("columns", value.coerceIn(4, 6)).apply()

    /** The moving picture behind the full-screen player: an id from [tv.hearth.launcher.now.PlayerStyle]. */
    var playerStyle: String
        get() = prefs.getString("player_style", null) ?: "colours"
        set(value) = prefs.edit().putString("player_style", value).apply()

    /** How strongly the player's visuals move, 0 (calm) to 4 (intense). */
    var visualIntensity: Int
        get() = prefs.getInt("visual_intensity", 2).coerceIn(0, 4)
        set(value) = prefs.edit().putInt("visual_intensity", value.coerceIn(0, 4)).apply()

    /** How early the words are shown, in milliseconds: sets the lyrics against the sound for this TV. */
    var lyricsLead: Int
        get() = prefs.getInt("lyricsLead", 500)
        set(value) = prefs.edit().putInt("lyricsLead", value).apply()

    /** Whether the song's artist and title may be sent to LRCLIB to fetch its lyrics. Off until chosen. */
    var lyrics: Boolean
        get() = prefs.getBoolean("lyrics", false)
        set(value) = prefs.edit().putBoolean("lyrics", value).apply()

    /** Whether moving and choosing make a sound, where the build has sounds. */
    var sounds: Boolean
        get() = prefs.getBoolean("sounds", true)
        set(value) = prefs.edit().putBoolean("sounds", value).apply()

    /** Whether apps' posters are shown. Off means no network use at all. */
    var posters: Boolean
        get() = prefs.getBoolean("posters", true)
        set(value) = prefs.edit().putBoolean("posters", value).apply()

    /** A bundled picture behind Home, or null for a backdrop made from each app. */
    var wallpaper: String?
        get() = prefs.getString("wallpaper", null)?.takeIf { it in saverImages(context) }
        set(value) = prefs.edit().putString("wallpaper", value).apply()
}
