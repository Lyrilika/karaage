package app.karaage.wallpaper.ui.browse

import android.content.Intent
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.widget.ImageView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import app.karaage.wallpaper.library.Catalogue
import app.karaage.wallpaper.library.CatalogueEntry
import app.karaage.wallpaper.ui.components.pageColor
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.scaffold.GlasmioProgressIndicator
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioIconButton

sealed interface Transfer {
    data object Idle : Transfer
    data class Downloading(val fraction: Float) : Transfer
    data object Importing : Transfer
    data class Failed(val message: String) : Transfer
}

@Composable
fun DetailScreen(
    catalogue: Catalogue,
    entry: CatalogueEntry,
    transfer: Transfer,
    onClose: () -> Unit,
    onDownload: () -> Unit,
) {
    val colors = GlasmioTheme.colors
    GlasmioBackdropHost(
        modifier = Modifier.fillMaxSize(),
        sampledContent = {
            Column(
                Modifier.fillMaxSize().background(pageColor()).verticalScroll(rememberScrollState())
                    .statusBarsPadding().navigationBarsPadding()
                    .padding(start = 16.dp, end = 16.dp, top = 64.dp, bottom = 104.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(Modifier.widthIn(max = 500.dp)) {
                    Hero(catalogue, entry)
                    if (entry.description.isNotEmpty()) {
                        Text(
                            entry.description,
                            style = IosTypography.body,
                            color = colors.content.copy(alpha = 0.62f),
                            modifier = Modifier.padding(start = 4.dp, end = 4.dp, top = 20.dp),
                        )
                    }
                    SourceLink(entry)
                }
            }
        },
        overlayContent = {
            Box(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 6.dp)) {
                GlasmioIconButton(onClick = onClose, enabled = transfer != Transfer.Importing) {
                    SfIcon("xmark", "Close", tint = colors.content)
                }
                Text(
                    "Preview",
                    style = IosTypography.headline,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.content,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            DownloadBar(transfer, onDownload, Modifier.align(Alignment.BottomCenter))
        },
    )
}

@Composable
private fun SourceLink(entry: CatalogueEntry) {
    val context = LocalContext.current
    Text(
        "View Source",
        style = IosTypography.subheadline,
        color = GlasmioTheme.colors.accent,
        modifier = Modifier.padding(top = 12.dp).clip(CircleShape).clickable {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(entry.source.page))) }
        }.padding(horizontal = 4.dp, vertical = 8.dp),
    )
}

@Composable
private fun Hero(catalogue: Catalogue, entry: CatalogueEntry) {
    val preview by produceState<Drawable?>(null, entry.key) { value = catalogue.animated(entry) }
    val shape = RoundedCornerShape(28.dp)
    Box(
        Modifier.fillMaxWidth().aspectRatio(0.72f).shadow(24.dp, shape).clip(shape)
            .background(Color(0xFF1C1C1E)).border(0.5.dp, Color.White.copy(alpha = 0.16f), shape),
        Alignment.Center,
    ) {
        StillPreview(catalogue, entry)
        preview?.let { drawable ->
            AndroidView(
                factory = { ImageView(it).apply { scaleType = ImageView.ScaleType.CENTER_CROP } },
                update = {
                    it.setImageDrawable(drawable)
                    (drawable as? AnimatedImageDrawable)?.start()
                },
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(0f to Color.Transparent, 0.5f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.82f)),
            ),
        )
        Column(Modifier.align(Alignment.BottomStart).padding(20.dp)) {
            Text(
                entry.name,
                style = IosTypography.title2,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (entry.creator.isNotEmpty()) {
                Text(
                    entry.creator,
                    style = IosTypography.subheadline,
                    color = Color.White.copy(alpha = 0.72f),
                    maxLines = 1,
                    modifier = Modifier.padding(top = 5.dp),
                )
            }
        }
        entry.award?.let {
            Text(
                it,
                style = IosTypography.caption,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                modifier = Modifier.align(Alignment.TopStart).padding(14.dp).clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 11.dp, vertical = 7.dp),
            )
        }
    }
}

@Composable
private fun DownloadBar(transfer: Transfer, onDownload: () -> Unit, modifier: Modifier) {
    val fraction by animateFloatAsState((transfer as? Transfer.Downloading)?.fraction ?: 0f, label = "download")
    Column(
        modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (transfer is Transfer.Failed) {
            GlassSurface(Modifier.padding(bottom = 10.dp), shape = RoundedCornerShape(20.dp)) {
                Text(
                    transfer.message,
                    style = IosTypography.footnote,
                    color = GlasmioTheme.colors.content,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }
        Box(Modifier.widthIn(max = 500.dp).fillMaxWidth().height(50.dp)) {
            val idle = transfer == Transfer.Idle || transfer is Transfer.Failed
            GlasmioButton(
                onClick = { if (idle) onDownload() },
                modifier = Modifier.fillMaxSize(),
                emphasis = GlassEmphasis.Prominent,
                size = GlasmioButtonSize.Large,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when (transfer) {
                        Transfer.Importing -> GlasmioProgressIndicator(color = Color.White)
                        is Transfer.Failed -> SfIcon("arrow.clockwise", null, tint = Color.White, size = 20.dp)
                        else -> SfIcon("arrow.down.circle.fill", null, tint = Color.White, size = 20.dp)
                    }
                    Text(
                        when (transfer) {
                            Transfer.Idle -> "Download"
                            is Transfer.Downloading -> "${(transfer.fraction * 100).toInt()}%"
                            Transfer.Importing -> "Importing…"
                            is Transfer.Failed -> "Try Again"
                        },
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                    )
                }
            }
            if (transfer is Transfer.Downloading) {
                Box(Modifier.fillMaxSize().clip(CircleShape)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(Color.White.copy(alpha = 0.24f)))
                }
            }
        }
    }
}
