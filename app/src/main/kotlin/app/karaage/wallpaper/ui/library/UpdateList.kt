package app.karaage.wallpaper.ui.library

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import app.karaage.wallpaper.update.Release
import app.karaage.wallpaper.update.UpdateState
import app.karaage.wallpaper.update.Updater
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.GlassEmphasis
import io.github.neoruaa.glasmio.scaffold.GlasmioProgressIndicator
import io.github.neoruaa.glasmio.ui.GlasmioButton
import io.github.neoruaa.glasmio.ui.GlasmioGroupedList
import io.github.neoruaa.glasmio.ui.GlasmioListRow
import io.github.neoruaa.glasmio.ui.GlasmioSwitch

@Composable
internal fun UpdateList(
    state: UpdateState,
    automatic: Boolean,
    allowed: Boolean,
    onAutomatic: (Boolean) -> Unit,
    onAllow: () -> Unit,
    onCheck: () -> Unit,
    onUpdate: (Release) -> Unit,
) {
    GlasmioGroupedList {
        GlasmioListRow(
            title = "Automatic Updates",
            subtitle = when {
                !automatic -> "Off"
                allowed -> "From GitHub, on Wi-Fi while idle"
                else -> "Tap to let Karaage install updates"
            },
            trailing = { GlasmioSwitch(automatic, onAutomatic) },
            onClick = if (automatic && !allowed) onAllow else null,
            showTopSeparator = false,
        )
        GlasmioListRow(
            title = "Karaage ${Updater.INSTALLED}",
            subtitle = describe(state),
            trailing = {
                when (state) {
                    is UpdateState.Available -> Action("Update", prominent = true) { onUpdate(state.release) }
                    is UpdateState.Failed -> Action("Try Again") { state.release?.let(onUpdate) ?: onCheck() }
                    UpdateState.Idle, UpdateState.Current -> Action("Check", onClick = onCheck)
                    else -> GlasmioProgressIndicator()
                }
            },
            showTopSeparator = true,
        )
    }
}

@Composable
private fun Action(title: String, prominent: Boolean = false, onClick: () -> Unit) {
    GlasmioButton(onClick = onClick, emphasis = if (prominent) GlassEmphasis.Prominent else GlassEmphasis.Regular) {
        Text(title, color = if (prominent) Color.White else GlasmioTheme.colors.content)
    }
}

private fun describe(state: UpdateState): String = when (state) {
    UpdateState.Idle -> "Installed version"
    UpdateState.Checking -> "Checking for updates"
    UpdateState.Current -> "Up to date"
    is UpdateState.Available -> "${state.release.version} is available"
    is UpdateState.Downloading -> "Downloading ${state.release.version}, ${(state.fraction * 100).toInt()}%"
    is UpdateState.Installing -> "Installing, Karaage will close"
    is UpdateState.Failed -> state.message
}
