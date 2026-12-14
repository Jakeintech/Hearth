package tv.hearth.launcher.shelf

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.hearth.launcher.ui.Palette
import tv.hearth.launcher.ui.Pressable
import tv.hearth.launcher.ui.Type

private val CardShape = RoundedCornerShape(10.dp)

/** The focused app's posters, in a row just above the dock, under the current title. */
@Composable
fun Shelf(
    posters: List<Poster>,
    current: Int,
    images: PosterImages,
    requester: (Int) -> FocusRequester,
    onFocus: (Int) -> Unit,
    onOpen: (Poster) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        BasicText(
            posters.getOrNull(current)?.title.orEmpty(),
            Modifier.padding(horizontal = 45.dp),
            style = Type.Headline.copy(color = Palette.Label, shadow = Shadow(Color(0xCC000000), blurRadius = 12f)),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 45.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            posters.forEachIndexed { index, poster ->
                key(poster.art) {
                    Pressable(
                        { onOpen(poster) }, Modifier.size(144.dp, 81.dp),
                        focusRequester = requester(index), focusedScale = 1.21f, label = poster.title,
                    ) { press ->
                        if (press.focused) onFocus(index)
                        val picture by produceState<Bitmap?>(null, poster.art) {
                            value = withContext(Dispatchers.IO) { images.load(poster.art, width = 320) }
                        }
                        Box(Modifier.fillMaxSize().shadow(if (press.focused) 14.dp else 0.dp, CardShape).clip(CardShape).background(Color(0xFF3A3A3C))) {
                            picture?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                        }
                    }
                }
            }
        }
    }
}
