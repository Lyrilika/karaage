package app.karaage.wallpaper.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioButtonSize

@Composable
fun LargeTitle(text: String) {
    Text(
        text,
        style = IosTypography.largeTitle,
        fontWeight = FontWeight.Bold,
        color = GlasmioTheme.colors.content,
        modifier = Modifier.padding(top = 4.dp, bottom = 10.dp),
    )
}

@Composable
fun Notice(symbol: String, title: String, text: String, action: String? = null, onAction: () -> Unit = {}) {
    val colors = GlasmioTheme.colors
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 96.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        SfIcon(symbol, null, tint = colors.content.copy(alpha = 0.5f), size = 48.dp)
        Text(
            title,
            style = IosTypography.title2,
            fontWeight = FontWeight.Bold,
            color = colors.content,
            modifier = Modifier.padding(top = 14.dp),
        )
        Text(
            text,
            style = IosTypography.subheadline,
            color = colors.content.copy(alpha = 0.62f),
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (action != null) {
            Spacer(Modifier.height(20.dp))
            GlasmioButton(onClick = onAction, emphasis = GlassEmphasis.Prominent, size = GlasmioButtonSize.Large) {
                Text(action, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 22.dp))
            }
        }
    }
}

@Composable
fun topSpace(): Dp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 60.dp

@Composable
fun TopFade(color: Color) {
    val height = topSpace() + 8.dp
    Box(
        Modifier.fillMaxWidth().height(height).background(
            Brush.verticalGradient(
                0f to color.copy(alpha = 0.94f),
                0.35f to color.copy(alpha = 0.72f),
                0.7f to color.copy(alpha = 0.26f),
                1f to color.copy(alpha = 0f),
            ),
        ),
    )
}

@Composable
fun pageColor(): Color = if (GlasmioTheme.colors.isDark) Color.Black else Color.White
