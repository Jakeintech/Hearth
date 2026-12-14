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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tv.hearth.launcher.R
import tv.hearth.launcher.ui.Palette
import tv.hearth.launcher.ui.Pressable
import tv.hearth.launcher.ui.Type

/**
 * tvOS draws one of two top shelves for an app: full-screen art that Up opens wider, or a row of
 * large cards. Here the app's pictures decide: only large ones can carry the whole screen.
 */
enum class ShelfStyle { None, Carousel, Row }

/** [width] of the app's first picture, or null while it is not known. */
fun shelfStyle(width: Int?): ShelfStyle = when {
    width == null -> ShelfStyle.None
    width >= 1280 -> ShelfStyle.Carousel
    else -> ShelfStyle.Row
}

private val CardShape = RoundedCornerShape(12.dp)

/** Large cards above the dock under a section title; only the focused card is named. */
@Composable
fun RowShelf(
    heading: String,
    posters: List<Poster>,
    images: PosterImages,
    requester: (Int) -> FocusRequester,
    onFocus: (Int) -> Unit,
    onOpen: (Poster) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        BasicText(heading, Modifier.padding(horizontal = 45.dp), style = Type.Headline.copy(color = Palette.SecondaryLabel), maxLines = 1)
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 45.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(30.dp),
        ) {
            posters.forEachIndexed { index, poster ->
                key(poster.art) {
                    Column(Modifier.width(420.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        var named = false
                        Pressable(
                            { onOpen(poster) }, Modifier.size(420.dp, 236.dp),
                            focusRequester = requester(index), focusedScale = 1.06f, label = poster.title,
                        ) { press ->
                            named = press.focused
                            if (press.focused) onFocus(index)
                            val picture by produceState<Bitmap?>(null, poster.art) {
                                value = withContext(Dispatchers.IO) { images.load(poster.art, width = 840) }
                            }
                            Box(Modifier.fillMaxSize().shadow(if (press.focused) 18.dp else 0.dp, CardShape).clip(CardShape).background(Color(0xFF3A3A3C))) {
                                picture?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                                Column(
                                    Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                                        .then(if (press.focused) Modifier.background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000)))) else Modifier)
                                        .padding(start = 14.dp, end = 14.dp, top = if (press.focused) 34.dp else 0.dp, bottom = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    if (press.focused) {
                                        BasicText(poster.title, style = Type.Headline, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        listOfNotNull(episodeLine(poster), timeLeft(poster)).joinToString("  ·  ").ifEmpty { null }?.let {
                                            BasicText(it, style = Type.Caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                    progress(poster.positionMillis, poster.durationMillis)?.let { ProgressBar(it, Modifier.fillMaxWidth()) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** At rest under full-screen art: what Up does. */
@Composable
fun FullScreenHint(modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Image(painterResource(R.drawable.ic_chevron), null, Modifier.size(20.dp))
        BasicText(stringResource(R.string.shelf_full_screen), style = Type.Caption.copy(color = Palette.Label))
    }
}

/** The art alone, with page dots and arrows; Down puts those away and leaves only the picture. */
@Composable
fun FullScreenShelf(
    posters: List<Poster>,
    current: Int,
    chrome: Boolean,
    appName: String,
    requester: FocusRequester,
    onOpen: (Poster) -> Unit,
) {
    val poster = posters.getOrNull(current) ?: return
    Pressable({ onOpen(poster) }, Modifier.fillMaxSize(), focusRequester = requester, focusedScale = 1f, label = poster.title) {
        if (!chrome) return@Pressable
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color(0xCC000000)))) {
            Lockup(poster, appName, full = true, Modifier.align(Alignment.BottomStart).padding(start = 45.dp, bottom = 52.dp))
            Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                posters.indices.forEach { i ->
                    Box(Modifier.size(6.dp).clip(CircleShape).background(if (i == current) Color.White else Color(0x66FFFFFF)))
                }
            }
            if (current > 0) Arrow(-90f, Modifier.align(Alignment.CenterStart).padding(start = 26.dp))
            if (current < posters.lastIndex) Arrow(90f, Modifier.align(Alignment.CenterEnd).padding(end = 26.dp))
        }
    }
}

@Composable
private fun Arrow(turn: Float, modifier: Modifier) {
    Box(modifier.size(34.dp).clip(CircleShape).background(Color(0x66000000)), contentAlignment = Alignment.Center) {
        Image(painterResource(R.drawable.ic_chevron), null, Modifier.size(18.dp).rotate(turn))
    }
}
