package app.karaage.wallpaper.ui.library

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.karaage.wallpaper.library.LibraryItem
import app.karaage.wallpaper.library.Pacing
import app.karaage.wallpaper.ui.components.LargeTitle
import app.karaage.wallpaper.ui.components.Notice
import app.karaage.wallpaper.ui.components.topSpace
import app.karaage.wallpaper.update.Release
import app.karaage.wallpaper.update.UpdateState
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.core.IosTypography
import io.github.neoruaa.glasmio.icons.SfIcon
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioContextualAction
import io.github.neoruaa.glasmio.ui.GlasmioContextualActionStyle
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioIconButton
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioListSwipeActions
import io.github.neoruaa.glasmio.ui.GlasmioSegmentedControl
import io.github.neoruaa.glasmio.ui.GlasmioSwipeActionsConfiguration
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val RATES = listOf(30, 60, 90, 120)

@Stable
class LibraryState {
    val list = LazyListState()
    var selecting by mutableStateOf(false)
    var chosen by mutableStateOf(emptySet<String>())

    fun toggle(id: String) {
        chosen = if (id in chosen) chosen - id else chosen + id
    }

    fun finish() {
        selecting = false
        chosen = emptySet()
    }
}

@Composable
fun LibraryPage(
    state: LibraryState,
    items: List<LibraryItem>,
    active: String?,
    rate: Int,
    saving: Boolean,
    update: UpdateState,
    automatic: Boolean,
    allowed: Boolean,
    bottom: Dp,
    onRate: (Int) -> Unit,
    onAutomatic: (Boolean) -> Unit,
    onAllow: () -> Unit,
    onCheck: () -> Unit,
    onUpdate: (Release) -> Unit,
    onOpen: (LibraryItem) -> Unit,
    onDelete: (List<LibraryItem>) -> Unit,
) {
    val colors = GlasmioTheme.colors
    LazyColumn(
        state = state.list,
        contentPadding = PaddingValues(16.dp, topSpace(), 16.dp, bottom + 20.dp),
        modifier = Modifier.fillMaxSize().background(colors.groupedBackground),
    ) {
        item(key = "title") { LargeTitle("Library") }
        if (items.isEmpty()) {
            item(key = "empty") {
                Notice("rectangle.stack", "No Wallpapers", "Wallpapers you download or import will appear here.")
            }
        } else {
            item(key = "count") { SectionLabel(if (items.size == 1) "1 item" else "${items.size} items") }
            item(key = "wallpapers") {
                GlasmioGroupedList {
                    items.forEachIndexed { index, item ->
                        GlasmioListSwipeActions(
                            trailingSwipeActions = GlasmioSwipeActionsConfiguration(
                                listOf(
                                    GlasmioContextualAction(
                                        title = "Delete",
                                        style = GlasmioContextualActionStyle.Destructive,
                                        systemName = "trash",
                                        handler = { onDelete(listOf(item)) },
                                    ),
                                ),
                                performsFirstActionWithFullSwipe = false,
                            ),
                            enabled = !state.selecting,
                        ) {
                            GlasmioListRow(
                                title = item.name,
                                subtitle = if (item.id == active) "In use" else item.creator ?: "Imported",
                                leading = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        if (state.selecting) {
                                            val on = item.id in state.chosen
                                            SfIcon(
                                                if (on) "checkmark.circle.fill" else "circle",
                                                if (on) "Selected" else "Not selected",
                                                tint = if (on) colors.accent else colors.content.copy(alpha = 0.35f),
                                            )
                                        }
                                        Snapshot(item.lockedThumbnail, item.name)
                                    }
                                },
                                onClick = { if (state.selecting) state.toggle(item.id) else onOpen(item) },
                                showTopSeparator = index > 0,
                                showDisclosure = !state.selecting,
                            )
                        }
                    }
                }
            }
        }
        item(key = "options") {
            SectionLabel("Playback")
            GlasmioGroupedList {
                GlasmioListRow(
                    title = "Frame Rate",
                    subtitle = when {
                        saving && rate > Pacing.SAVER_RATE -> "${Pacing.SAVER_RATE} while Battery Saver is on"
                        rate <= 30 -> "Uses the least battery"
                        rate <= 60 -> "Standard"
                        rate <= 90 -> "Smoother, uses more battery"
                        else -> "Smoothest, uses more battery"
                    },
                    trailing = {
                        GlasmioSegmentedControl(
                            items = RATES.map { it to it.toString() },
                            selected = RATES.firstOrNull { it >= rate } ?: RATES.last(),
                            onSelected = onRate,
                            modifier = Modifier.width(188.dp),
                        )
                    },
                    showTopSeparator = false,
                )
            }
        }
        item(key = "updates") {
            SectionLabel("Updates")
            UpdateList(update, automatic, allowed, onAutomatic, onAllow, onCheck, onUpdate)
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = IosTypography.subheadline,
        fontWeight = FontWeight.SemiBold,
        color = GlasmioTheme.colors.content.copy(alpha = 0.6f),
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp),
    )
}

@Composable
private fun Snapshot(file: File, name: String) {
    val shape = RoundedCornerShape(10.dp)
    val image by produceState<ImageBitmap?>(null, file) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path)?.asImageBitmap() }
    }
    Box(
        Modifier.padding(vertical = 6.dp).size(62.dp, 88.dp).clip(shape)
            .background(GlasmioTheme.colors.content.copy(alpha = 0.08f))
            .border(0.5.dp, GlasmioTheme.colors.separator, shape),
    ) { image?.let { Image(it, "$name, lock screen", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
}

@Composable
fun LibraryBar(state: LibraryState, empty: Boolean, onDelete: () -> Unit) {
    val colors = GlasmioTheme.colors
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.selecting) {
            GlasmioButton(onClick = state::finish) { Text("Cancel", color = colors.content) }
            GlasmioIconButton(onClick = onDelete, enabled = state.chosen.isNotEmpty()) {
                SfIcon(
                    "trash",
                    "Delete",
                    tint = colors.destructive.copy(alpha = if (state.chosen.isEmpty()) 0.35f else 1f),
                )
            }
        } else {
            Box(Modifier)
            if (!empty) {
                GlasmioButton(onClick = { state.selecting = true }) { Text("Select", color = colors.content) }
            }
        }
    }
}
