package tv.hearth.launcher.lumen

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import tv.hearth.launcher.now.Lyric
import tv.hearth.launcher.now.Pulse

/** Shows Lumen to a made-up beat and a cover of two plain colours. Extras: `--ei seed 7 --es top '#FF7A1A' --es foot '#7A2BD0' --ez beside true --es sing 'one line/another line' --ei every 6000 --es style Coaster`. */
class LumenPreview : ComponentActivity() {
    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        val art = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(art)
        canvas.drawColor(android.graphics.Color.parseColor(intent.getStringExtra("top") ?: "#FF8A1A"))
        canvas.drawRect(0f, 36f, 64f, 64f, Paint().apply { color = android.graphics.Color.parseColor(intent.getStringExtra("foot") ?: "#C12BE0") })
        val seed = intent.getIntExtra("seed", 7)
        val beside = intent.getBooleanExtra("beside", false)
        val from = android.os.SystemClock.uptimeMillis()
        val lines = intent.getStringExtra("sing")?.split('/')?.mapIndexed { i, l -> Lyric(6_000L + intent.getIntExtra("every", 6_000).toLong() * i, l) }
        val style = intent.getStringExtra("style")?.let(Style::valueOf)
        setContent { Lumen(art, seed, Pulse.Drawn, calm = false, beside = beside, playing = true, lyrics = lines, position = { if (lines == null) -1 else android.os.SystemClock.uptimeMillis() - from }, style = style) }
    }
}
