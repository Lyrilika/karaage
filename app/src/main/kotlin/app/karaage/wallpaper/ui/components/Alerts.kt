package app.karaage.wallpaper.ui.components

import androidx.compose.runtime.Composable
import app.karaage.wallpaper.library.LibraryItem
import app.karaage.wallpaper.update.Release
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonRole
import io.github.neoruaa.glasmio.ui.GlasmioAlertButtonSpec
import io.github.neoruaa.glasmio.ui.GlasmioAlertDialog

@Composable
internal fun Alerts(
    problem: String?,
    deleting: List<LibraryItem>,
    active: String?,
    update: Release?,
    onDismissUpdate: () -> Unit,
    onUpdate: (Release) -> Unit,
    onDismissProblem: () -> Unit,
    onDismissDelete: () -> Unit,
    onDelete: (List<LibraryItem>) -> Unit,
) {
    if (update != null) {
        GlasmioAlertDialog(
            onDismissRequest = onDismissUpdate,
            title = "Karaage ${update.version} Is Available",
            message = "Android needs you to confirm this update. Your wallpapers and settings are kept.",
            buttons = listOf(
                GlasmioAlertButtonSpec("Later", onDismissUpdate, GlasmioAlertButtonRole.Cancel),
                GlasmioAlertButtonSpec("Update", { onUpdate(update) }),
            ),
        )
    }
    if (problem != null) {
        GlasmioAlertDialog(
            onDismissRequest = onDismissProblem,
            title = "Unable to Import Wallpaper",
            message = problem,
            buttons = listOf(GlasmioAlertButtonSpec("OK", onDismissProblem)),
        )
    }
    if (deleting.isNotEmpty()) {
        GlasmioAlertDialog(
            onDismissRequest = onDismissDelete,
            title = deleting.singleOrNull()?.let { "Delete “${it.name}”?" } ?: "Delete ${deleting.size} Wallpapers?",
            message = if (deleting.any { it.id == active }) {
                "This includes the wallpaper in use. Your screens will turn black until you apply another one."
            } else {
                "The copy in this app is removed. Your original files are not touched."
            },
            buttons = listOf(
                GlasmioAlertButtonSpec("Cancel", onDismissDelete, GlasmioAlertButtonRole.Cancel),
                GlasmioAlertButtonSpec("Delete", { onDelete(deleting) }, GlasmioAlertButtonRole.Destructive),
            ),
        )
    }
}
