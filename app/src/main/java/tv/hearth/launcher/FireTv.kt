package tv.hearth.launcher

import android.content.Context
import android.os.Build

/** Amazon's own mark for a Fire TV, with the maker's name for a set that lacks it. scripts/install.sh asks the same. */
fun isFireTv(context: Context): Boolean = isFireTv(
    marked = context.packageManager.hasSystemFeature("amazon.hardware.fire_tv"),
    maker = Build.MANUFACTURER,
)

internal fun isFireTv(marked: Boolean, maker: String?): Boolean = marked || maker.equals("Amazon", ignoreCase = true)
