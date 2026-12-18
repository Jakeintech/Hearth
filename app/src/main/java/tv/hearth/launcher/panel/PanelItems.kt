package tv.hearth.launcher.panel

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.tv.TvContract
import android.media.tv.TvInputManager
import android.provider.Settings
import tv.hearth.launcher.R

/** One control: what it says, its symbol, and what OK opens. */
data class PanelItem(val id: String, val label: String, val icon: Int, val intent: Intent, val isInput: Boolean = false)

/** As tvOS Control Center: one large tile, two pills beside it, then round buttons. Inputs keep their names. */
data class PanelLayout(val large: PanelItem?, val pills: List<PanelItem>, val round: List<PanelItem>, val inputs: List<PanelItem>)

fun panelLayout(items: List<PanelItem>): PanelLayout {
    val (inputs, system) = items.partition { it.isInput }
    return PanelLayout(system.firstOrNull(), system.drop(1).take(2), system.drop(3), inputs)
}

/** Only what this TV can actually open is shown, in the given order. */
fun panelItems(candidates: List<PanelItem>, resolves: (Intent) -> Boolean): List<PanelItem> =
    candidates.filter { resolves(it.intent) }

/**
 * Whether [intent] leads to a screen Hearth may open. A TV can list a screen and keep it to itself, as Fire
 * TVs do with parts of Android's settings: a button for one would do nothing.
 */
fun canOpen(context: Context, intent: Intent): Boolean {
    val screen = context.packageManager.resolveActivity(intent, 0)?.activityInfo ?: return false
    // "android" is the system's own question of which app to use.
    if (screen.packageName == context.packageName || screen.packageName == "android") return true
    return screen.exported && screen.permission.let { it == null || context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
}

fun systemItems(context: Context): List<PanelItem> {
    fun item(id: String, label: Int, icon: Int, intent: Intent) = PanelItem(id, context.getString(label), icon, intent)
    fun own(className: String) = Intent().setClassName(context, "tv.hearth.launcher.$className")
    return listOf(
        item("saver", R.string.panel_screensaver, R.drawable.ic_moon, own("saver.SaverActivity")),
        item("wifi", R.string.panel_wifi, R.drawable.ic_wifi, Intent(Settings.ACTION_WIFI_SETTINGS)),
        item("bluetooth", R.string.panel_bluetooth, R.drawable.ic_bluetooth, Intent(Settings.ACTION_BLUETOOTH_SETTINGS)),
        item("sound", R.string.panel_sound, R.drawable.ic_speaker, Intent(Settings.ACTION_SOUND_SETTINGS)),
        item("display", R.string.panel_display, R.drawable.ic_display, Intent(Settings.ACTION_DISPLAY_SETTINGS)),
        item("settings", R.string.settings, R.drawable.ic_gear, Intent(Settings.ACTION_SETTINGS)),
        item("hearth", R.string.panel_hearth, R.drawable.ic_sliders, own("settings.SettingsActivity")),
    )
}

/** The TV's HDMI and other inputs, each opened the standard Android TV way. */
fun passthroughInputs(context: Context): List<PanelItem> = runCatching {
    val inputs = context.getSystemService(TvInputManager::class.java) ?: return emptyList()
    inputs.tvInputList.filter { it.isPassthroughInput }.map { input ->
        PanelItem(
            input.id,
            input.loadLabel(context).toString(),
            R.drawable.ic_input,
            Intent(Intent.ACTION_VIEW, TvContract.buildChannelUriForPassthroughInput(input.id)),
            isInput = true,
        )
    }
}.getOrDefault(emptyList())
