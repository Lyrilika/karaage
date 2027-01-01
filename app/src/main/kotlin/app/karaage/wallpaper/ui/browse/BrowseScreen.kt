package app.karaage.wallpaper.ui.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.karaage.wallpaper.library.CatalogueOrder
import app.karaage.wallpaper.library.CatalogueSource
import app.karaage.wallpaper.ui.components.LargeTitle
import app.karaage.wallpaper.ui.components.Notice
import app.karaage.wallpaper.ui.components.topSpace
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.glass.GlasmioToolbarActionGroup
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.scaffold.GlasmioPullToRefreshBox
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioMenu
import io.github.neoruaa.glasmio.ui.GlasmioMenuItem
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl

@Composable
fun BrowsePage(state: BrowseState, bottom: Dp, onConnect: () -> Unit, onRefresh: () -> Unit) {
    val listing = state.listings[state.source]
    LaunchedEffect(state.source, state.connected) {
        if (state.connected && state.listings[state.source] !is Listing.Ready) state.load(state.source)
    }
    GlasmioPullToRefreshBox(
        isRefreshing = state.refreshing,
        onRefresh = { if (state.connected) onRefresh() },
        modifier = Modifier.fillMaxSize(),
        indicatorPadding = PaddingValues(top = topSpace()),
    ) {
        val entries = (listing as? Listing.Ready)?.entries
        val shown = remember(entries, state.query, state.order, state.refreshing) { entries?.let(state::shown) }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(164.dp),
            state = state.grids.getValue(state.source),
            contentPadding = PaddingValues(16.dp, topSpace(), 16.dp, bottom + 20.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "title", span = { GridItemSpan(maxLineSpan) }) {
                Column(Modifier.padding(bottom = 4.dp)) {
                    LargeTitle(state.source.title)
                    if (state.connected) SearchField(state.query) { state.query = it }
                }
            }
            when {
                !state.connected -> item(key = "connect", span = { GridItemSpan(maxLineSpan) }) {
                    Notice(
                        symbol = "square.grid.2x2",
                        title = "Community Wallpapers",
                        text = "Browsing connects to GitHub, which will see your IP address. " +
                            "The artwork belongs to its creators.",
                        action = "Connect",
                        onAction = onConnect,
                    )
                }
                listing == Listing.Failed -> item(key = "failed", span = { GridItemSpan(maxLineSpan) }) {
                    Notice("photo", "Unable to Load", "Check your connection and try again.", "Retry", onRefresh)
                }
                shown == null -> items(6, key = { "placeholder$it" }) { PlaceholderCard() }
                shown.isEmpty() -> item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                    Notice("magnifyingglass", "No Results", "Nothing matches “${state.query.trim()}”.")
                }
                else -> items(shown, key = { it.key }) { entry ->
                    WallpaperCard(state.catalogue, entry) { centre ->
                        state.origin = centre
                        state.selected = entry
                    }
                }
            }
        }
    }
}

@Composable
fun BrowseBar(state: BrowseState, importing: Boolean, onImport: () -> Unit) {
    var sorting by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        GlassSurface(Modifier.width(212.dp).height(44.dp), shape = CircleShape) {
            GlasmioSegmentedControl(
                items = CatalogueSource.entries.map { it to it.title },
                selected = state.source,
                onSelected = { state.source = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                height = 36.dp,
            )
        }
        GlasmioToolbarActionGroup {
            GlasmioIconButton(onClick = onImport, enabled = !importing) {
                SfIcon("square.and.arrow.down", "Import Wallpaper", tint = GlasmioTheme.colors.accent)
            }
            GlasmioMenu(
                expanded = sorting,
                onExpandedChange = { sorting = it },
                itemCount = CatalogueOrder.entries.size,
                reserveCheckmarkSpace = true,
                anchor = { open ->
                    GlasmioIconButton(onClick = open) {
                        SfIcon("arrow.up.arrow.down", "Sort", tint = GlasmioTheme.colors.accent)
                    }
                },
            ) { backdrop, close ->
                CatalogueOrder.entries.forEach { order ->
                    GlasmioMenuItem(
                        title = order.title,
                        onClick = {
                            state.choose(order)
                            close()
                        },
                        checked = state.order == order,
                        systemName = order.symbol,
                        backdrop = backdrop,
                    )
                }
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val colors = GlasmioTheme.colors
    BasicTextField(
        value = query,
        onValueChange = onChange,
        singleLine = true,
        textStyle = IosTypography.body.copy(color = colors.content),
        cursorBrush = SolidColor(colors.accent),
        modifier = Modifier.fillMaxWidth().height(44.dp).clip(CircleShape)
            .background(colors.content.copy(alpha = 0.075f)),
    ) { field ->
        Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            SfIcon("magnifyingglass", null, tint = colors.content.copy(alpha = 0.7f), size = 20.dp)
            Box(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                if (query.isEmpty()) Text("Search", style = IosTypography.body, color = colors.content.copy(alpha = 0.6f))
                field()
            }
            if (query.isNotEmpty()) {
                Box(Modifier.size(28.dp).clip(CircleShape).clickable { onChange("") }, Alignment.Center) {
                    SfIcon("xmark", "Clear", tint = colors.content.copy(alpha = 0.6f), size = 15.dp)
                }
            }
        }
    }
}
