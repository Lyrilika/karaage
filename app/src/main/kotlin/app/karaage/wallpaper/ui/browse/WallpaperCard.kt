package app.karaage.wallpaper.ui.browse

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.karaage.wallpaper.library.Catalogue
import app.karaage.wallpaper.library.CatalogueEntry
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.scaffold.GlasmioProgressIndicator

@Composable
internal fun PlaceholderCard() {
    val fill = GlasmioTheme.colors.content.copy(alpha = 0.08f)
    Column {
        Box(Modifier.fillMaxWidth().aspectRatio(CARD_RATIO).clip(CARD_SHAPE).background(fill))
        Box(Modifier.padding(top = 10.dp).size(96.dp, 13.dp).clip(CircleShape).background(fill))
        Box(Modifier.padding(top = 7.dp).size(64.dp, 10.dp).clip(CircleShape).background(fill))
    }
}

@Composable
internal fun WallpaperCard(catalogue: Catalogue, entry: CatalogueEntry, onOpen: (Offset) -> Unit) {
    val colors = GlasmioTheme.colors
    var centre by remember { mutableStateOf(Offset.Zero) }
    Column(
        Modifier.clickable(remember { MutableInteractionSource() }, indication = null) { onOpen(centre) },
    ) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(CARD_RATIO)
                .onGloballyPositioned { centre = it.boundsInWindow().center }
                .clip(CARD_SHAPE).background(colors.content.copy(alpha = 0.08f))
                .border(0.5.dp, colors.separator.copy(alpha = 0.35f), CARD_SHAPE),
            Alignment.Center,
        ) { StillPreview(catalogue, entry) }
        Text(
            entry.name,
            style = IosTypography.subheadline,
            fontWeight = FontWeight.SemiBold,
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 9.dp),
        )
        if (entry.creator.isNotEmpty()) {
            Text(
                entry.creator,
                style = IosTypography.caption,
                color = colors.content.copy(alpha = 0.6f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

@Composable
fun StillPreview(catalogue: Catalogue, entry: CatalogueEntry) {
    var failed by remember(entry.key) { mutableStateOf(false) }
    val image by produceState<Bitmap?>(null, entry.key) {
        value = catalogue.still(entry)
        failed = value == null
    }
    val shown = image
    when {
        shown != null -> {
            val fade = remember(entry.key) { Animatable(0f) }
            LaunchedEffect(entry.key) { fade.animateTo(1f) }
            Image(
                shown.asImageBitmap(),
                entry.name,
                Modifier.fillMaxSize().graphicsLayer { alpha = fade.value },
                contentScale = ContentScale.Crop,
            )
        }
        failed -> SfIcon("photo", null, tint = GlasmioTheme.colors.content.copy(alpha = 0.5f), size = 28.dp)
        else -> GlasmioProgressIndicator()
    }
}

private val CARD_SHAPE = RoundedCornerShape(18.dp)

private const val CARD_RATIO = 0.72f
