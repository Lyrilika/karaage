package app.karaage.wallpaper.ui.preview

import android.os.Build
import android.text.format.DateFormat
import android.view.TextureView
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import app.karaage.wallpaper.animation.Scene
import app.karaage.wallpaper.library.LibraryItem
import app.karaage.wallpaper.library.Pacing
import app.karaage.wallpaper.render.SceneHost
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import java.util.Date

@Composable
fun PreviewScreen(
    item: LibraryItem,
    current: Boolean,
    onClose: () -> Unit,
    onApply: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val colors = GlasmioTheme.colors
    val host = remember(item.id) {
        SceneHost("karaage-preview") { context.display }.apply {
            setPacing(Pacing.now(context))
            load(item.scene)
        }
    }
    val pacing by remember { Pacing.watch(context) }.collectAsState(Pacing.now(context))
    LaunchedEffect(host, pacing) { host.setPacing(pacing) }
    DisposableEffect(host) { onDispose { host.release() } }
    LifecycleStartEffect(host) {
        host.setVisible(true)
        onStopOrDispose { host.setVisible(false) }
    }
    var scene by remember(item.id) { mutableStateOf(Scene.LOCKED) }
    LaunchedEffect(host, scene) { host.moveTo(scene, animated = true) }

    GlasmioBackdropHost(
        modifier = Modifier.fillMaxSize().background(Color.Black),
        sampledContent = {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = {
                    TextureView(it).apply { surfaceTextureListener = SceneTexture(host) }
                },
                update = {
                    if (Build.VERSION.SDK_INT >= 35) {
                        val rate = pacing.panelRate(Pacing.modes(it.display))
                        it.requestedFrameRate = if (rate > 0f) rate else View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
                    }
                },
            )
        },
        overlayContent = {
            AnimatedVisibility(
                visible = scene == Scene.LOCKED,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 72.dp),
            ) {
                Text(
                    DateFormat.format(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm", Date()).toString(),
                    color = Color.White,
                    fontSize = 76.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Row(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                GlasmioIconButton(onClick = onClose) { SfIcon("xmark", "Close", tint = colors.content) }
                GlasmioIconButton(onClick = onDelete) { SfIcon("trash", "Delete", tint = colors.destructive) }
            }
            GlassSurface(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(12.dp),
                shape = RoundedCornerShape(30.dp),
            ) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Details(item)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SceneButton(if (scene == Scene.HOME) "Lock" else "Unlock", Modifier.weight(1f)) {
                            scene = if (scene == Scene.HOME) Scene.LOCKED else Scene.HOME
                        }
                        SceneButton(if (scene == Scene.SLEEP) "Wake" else "Sleep", Modifier.weight(1f)) {
                            scene = if (scene == Scene.SLEEP) Scene.LOCKED else Scene.SLEEP
                        }
                        GlasmioButton(
                            onClick = onApply,
                            modifier = Modifier.weight(1f),
                            emphasis = GlassEmphasis.Prominent,
                            size = GlasmioButtonSize.Large,
                        ) {
                            Text(if (current) "In use" else "Apply", fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun SceneButton(label: String, modifier: Modifier, onClick: () -> Unit) {
    GlasmioButton(onClick = onClick, modifier = modifier, size = GlasmioButtonSize.Large) {
        Text(label, fontWeight = FontWeight.SemiBold, color = GlasmioTheme.colors.content, maxLines = 1)
    }
}

@Composable
private fun Details(item: LibraryItem) {
    val colors = GlasmioTheme.colors
    Column(Modifier.padding(horizontal = 4.dp)) {
        Text(
            item.name,
            style = IosTypography.headline,
            fontWeight = FontWeight.SemiBold,
            color = colors.content,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        val detail = listOfNotNull(
            item.creator?.let { "By $it" },
            item.warnings.takeIf { it.isNotEmpty() }?.let { "Some effects in this wallpaper are not supported" },
        )
        if (detail.isNotEmpty()) {
            Text(
                detail.joinToString("\n"),
                style = IosTypography.footnote,
                color = colors.content.copy(alpha = 0.7f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
