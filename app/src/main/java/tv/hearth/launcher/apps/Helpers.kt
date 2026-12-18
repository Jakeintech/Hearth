package tv.hearth.launcher.apps

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.Settings
import androidx.core.graphics.drawable.toBitmap
import tv.hearth.launcher.isFireTv
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Whether an app starts out hidden, as one of the TV's own helpers. Fire TVs list a number of Amazon's
 * internal parts as if they were apps; nobody drew those an icon, so each is the same green robot.
 *
 * Only on a Fire TV: elsewhere nothing is hidden that the owner has not hidden. Only what came with the TV,
 * never what a person installed. And only if it shows the robot: Amazon's app store, its photos and others a
 * person does open also come without a banner or a TV entry, so going by those would hide them too.
 * [defaultIcon] is asked last, as it has to draw the icon to tell.
 */
fun isHelper(fireTv: Boolean, preinstalled: Boolean, hasBanner: Boolean, settingsOrStore: Boolean, defaultIcon: () -> Boolean): Boolean =
    fireTv && preinstalled && !hasBanner && !settingsOrStore && defaultIcon()

/** Tells the helpers among the apps on this TV. One is made for each reading of the list. */
internal class Helpers(private val context: Context, private val fireTv: Boolean = isFireTv(context)) {
    private val pm = context.packageManager

    /** The TV's settings and its store stay, whatever they look like. */
    private val keep: Set<String> by lazy {
        listOf(Intent(Settings.ACTION_SETTINGS), Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=${context.packageName}")))
            .flatMap { pm.queryIntentActivities(it, 0) }.mapTo(HashSet()) { it.activityInfo.packageName }
    }

    fun isHelper(app: ActivityInfo): Boolean = isHelper(
        fireTv = fireTv,
        preinstalled = app.applicationInfo.flags and ApplicationInfo.FLAG_SYSTEM != 0,
        hasBanner = app.bannerResource != 0,
        settingsOrStore = fireTv && app.packageName in keep,
        // An update moves the app to another place, so its icon is looked at again.
        defaultIcon = { judged.getOrPut("${app.name} ${app.applicationInfo.sourceDir}") { hasDefaultIcon(app) } },
    )

    private fun hasDefaultIcon(app: ActivityInfo): Boolean = runCatching {
        sameLook(app.loadIcon(pm).look(), pm.defaultActivityIcon.look())
    }.getOrDefault(false)

    private companion object {
        val judged = ConcurrentHashMap<String, Boolean>()
    }
}

private const val DRAWN = 96
private const val LOOK = 8

private fun Drawable.look(): IntArray? =
    iconLook(IntArray(DRAWN * DRAWN).also { toBitmap(DRAWN, DRAWN).getPixels(it, 0, DRAWN, 0, 0, DRAWN, DRAWN) }, DRAWN)

/**
 * An icon of [size] by [size] pixels as 8 by 8 colours, from edge to edge of what is solid in it. An app can
 * ask for the default icon or carry its own copy, which is drawn smaller with a shadow round it; cut to the
 * edges the two are alike. Null for an icon with nothing solid in it; 0 where a square is clear.
 */
internal fun iconLook(pixels: IntArray, size: Int): IntArray? {
    val solid = pixels.indices.filter { pixels[it] ushr 24 >= 200 }
    if (solid.isEmpty()) return null
    val left = solid.minOf { it % size }
    val width = solid.maxOf { it % size } - left + 1
    val top = solid.first() / size
    val height = solid.last() / size - top + 1
    val sums = Array(LOOK * LOOK) { IntArray(4) }
    for (i in solid) {
        val sum = sums[(i / size - top) * LOOK / height * LOOK + (i % size - left) * LOOK / width]
        sum[0] += pixels[i] shr 16 and 0xFF
        sum[1] += pixels[i] shr 8 and 0xFF
        sum[2] += pixels[i] and 0xFF
        sum[3]++
    }
    return IntArray(sums.size) { i ->
        val (r, g, b, n) = sums[i]
        if (n == 0) 0 else (0xFF shl 24) or (r / n shl 16) or (g / n shl 8) or b / n
    }
}

/**
 * Measured on pictures of a Fire TV's grid: the copies of the robot were within 5 of one another (of 255, per
 * colour, on average), and the nearest of the other icons was 54 away.
 */
private const val ALIKE = 20

internal fun sameLook(a: IntArray?, b: IntArray?): Boolean {
    if (a == null || b == null) return false
    // Squares clear in one only, at rounded corners, say nothing about the drawing; many of them do.
    val both = a.indices.filter { a[it] != 0 && b[it] != 0 }
    if (both.size < a.size * 3 / 4) return false
    val off = both.sumOf { i -> intArrayOf(16, 8, 0).sumOf { abs((a[i] shr it and 0xFF) - (b[i] shr it and 0xFF)) } }
    return off <= ALIKE * 3 * both.size
}
