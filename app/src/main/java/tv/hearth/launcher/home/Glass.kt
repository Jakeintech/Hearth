package tv.hearth.launcher.home

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.BitmapShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.hearth.launcher.backdrop.BackdropColors

private const val SOURCE_WIDTH = 120
private const val SOURCE_HEIGHT = 68

/**
 * What glass shows: the backdrop at a sixteenth of the screen. Stretched back up it reads as a
 * heavy blur, and costs one small picture per app where a live blur costs every frame.
 */
fun glassSource(picture: Bitmap?, colors: BackdropColors): Bitmap {
    val out = Bitmap.createBitmap(SOURCE_WIDTH, SOURCE_HEIGHT, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(out)
    if (picture != null) {
        val soft = if (picture.config == Bitmap.Config.HARDWARE) picture.copy(Bitmap.Config.ARGB_8888, false) else picture
        val scaled = Bitmap.createScaledBitmap(soft, SOURCE_WIDTH, SOURCE_HEIGHT, true)
        canvas.drawBitmap(scaled, 0f, 0f, null)
    } else {
        val paint = Paint().apply {
            shader = LinearGradient(0f, 0f, 0f, SOURCE_HEIGHT.toFloat(), colors.top, colors.bottom, Shader.TileMode.CLAMP)
        }
        canvas.drawRect(0f, 0f, SOURCE_WIDTH.toFloat(), SOURCE_HEIGHT.toFloat(), paint)
    }
    return out
}

/** A frosted panel over the backdrop: the matching piece of [source], a tint and a lit rim. */
@Composable
fun GlassPanel(
    source: ImageBitmap?,
    modifier: Modifier = Modifier,
    radius: Dp = 24.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    var position by remember { mutableStateOf(Offset.Zero) }
    val screen = LocalContext.current.resources.displayMetrics
    val shader = remember(source) { source?.let { BitmapShader(it.asAndroidBitmap(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) } }
    val matrix = remember { Matrix() }
    Box(
        modifier
            .onGloballyPositioned { position = it.positionInRoot() }
            // Rounded shapes filled directly: clipping a full-screen picture to the panel cost far more.
            .drawBehind {
                val corner = CornerRadius(radius.toPx())
                if (shader != null && source != null) {
                    matrix.setScale(screen.widthPixels.toFloat() / source.width, screen.heightPixels.toFloat() / source.height)
                    matrix.postTranslate(-position.x, -position.y)
                    shader.setLocalMatrix(matrix)
                    drawRoundRect(ShaderBrush(shader), cornerRadius = corner)
                }
                // Smoked glass, as on tvOS: the artwork shows through, darkened.
                drawRoundRect(Color.Black.copy(alpha = 0.28f), cornerRadius = corner)
                drawRoundRect(Color.White.copy(alpha = 0.16f), cornerRadius = corner, style = Stroke(1.dp.toPx()))
            },
        content = content,
    )
}
