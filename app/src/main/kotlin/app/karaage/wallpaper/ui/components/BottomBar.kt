package app.karaage.wallpaper.ui.components

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.karaage.wallpaper.ui.AppTab
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.CompactBottomControlSize
import io.github.neoruaa.glasmio.ui.GlasmioNavigationBar
import io.github.neoruaa.glasmio.ui.GlasmioNavigationIcon
import io.github.neoruaa.glasmio.ui.GlasmioTabItem

@Composable
internal fun BottomBar(tab: AppTab, modifier: Modifier, onSelect: (AppTab) -> Unit) {
    val icons = remember {
        AppTab.entries.associateWith { entry ->
            val icon: GlasmioNavigationIcon = { slot, size, tint -> SfIcon(entry.symbol, null, slot, tint, size) }
            icon
        }
    }
    val inset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    GlasmioNavigationBar(
        items = AppTab.entries.map { GlasmioTabItem(it, it.title, it.fallback) },
        selectedKey = tab,
        onSelected = onSelect,
        onExpand = {},
        compactProgress = remember { mutableFloatStateOf(0f) },
        compactSize = CompactBottomControlSize,
        modifier = modifier.padding(bottom = inset + 4.dp).width(216.dp),
        iconOverrides = icons,
    )
}
