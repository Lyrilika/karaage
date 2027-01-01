package app.karaage.wallpaper.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import app.karaage.wallpaper.format.ImportException
import app.karaage.wallpaper.library.Catalogue
import app.karaage.wallpaper.library.CatalogueEntry
import app.karaage.wallpaper.library.Library
import app.karaage.wallpaper.library.LibraryItem
import app.karaage.wallpaper.library.Pacing
import app.karaage.wallpaper.ui.browse.BrowseBar
import app.karaage.wallpaper.ui.browse.BrowsePage
import app.karaage.wallpaper.ui.browse.BrowseState
import app.karaage.wallpaper.ui.browse.DetailScreen
import app.karaage.wallpaper.ui.browse.Transfer
import app.karaage.wallpaper.ui.components.Alerts
import app.karaage.wallpaper.ui.components.BottomBar
import app.karaage.wallpaper.ui.components.TopFade
import app.karaage.wallpaper.ui.components.pageColor
import app.karaage.wallpaper.ui.library.LibraryBar
import app.karaage.wallpaper.ui.library.LibraryPage
import app.karaage.wallpaper.ui.library.LibraryState
import app.karaage.wallpaper.ui.preview.PreviewScreen
import app.karaage.wallpaper.ui.preview.WallpaperControl
import app.karaage.wallpaper.update.Updater
import io.github.neoruaa.glasmio.core.GlasmioTheme
import io.github.neoruaa.glasmio.glass.GlasmioBackdropHost
import io.github.neoruaa.glasmio.glass.GlassSurface
import io.github.neoruaa.glasmio.icons.SfSymbol
import io.github.neoruaa.glasmio.scaffold.GlasmioProgressIndicator
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

enum class AppTab(val title: String, val symbol: String, val fallback: SfSymbol) {
    BROWSE("Browse", "square.grid.2x2", SfSymbol.Layers),
    LIBRARY("Library", "rectangle.stack", SfSymbol.SquareStackFilled),
}

@Composable
fun AppScreen(incoming: MutableStateFlow<List<Uri>>) {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("browse", Context.MODE_PRIVATE) }
    val library = remember { Library.get(context) }
    val browse = remember {
        BrowseState(Catalogue(context.applicationContext), preferences.getBoolean(KEY_CONNECTED, false))
    }
    val shelf = remember { LibraryState() }
    val items by library.items.collectAsState()
    val chosen by library.activeId.collectAsState()
    val rate by library.frameRate.collectAsState()
    val pacing by remember { Pacing.watch(context) }.collectAsState(Pacing.now(context))
    val updater = remember { Updater.get(context) }
    val update by updater.state.collectAsState()
    val automatic by updater.automatic.collectAsState()
    val waiting by updater.waiting.collectAsState()
    val pending by incoming.collectAsState()
    val scope = rememberCoroutineScope()
    var shown by remember { mutableStateOf(WallpaperControl.isShownAnywhere(context)) }
    var current by remember { mutableStateOf(WallpaperControl.isCurrent(context)) }
    var allowed by remember { mutableStateOf(updater.isAllowed) }
    LifecycleResumeEffect(Unit) {
        allowed = updater.isAllowed
        shown = WallpaperControl.isShownAnywhere(context)
        current = WallpaperControl.isCurrent(context)
        updater.schedule()
        updater.refresh()
        onPauseOrDispose {}
    }
    val active = chosen.takeIf { shown }
    var tab by rememberSaveable { mutableStateOf(AppTab.BROWSE) }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<List<LibraryItem>>(emptyList()) }
    var transfer by remember { mutableStateOf<Transfer>(Transfer.Idle) }
    var job by remember { mutableStateOf<Job?>(null) }
    var screen by remember { mutableStateOf(IntSize(1, 1)) }

    fun reveal(added: List<LibraryItem>) {
        tab = AppTab.LIBRARY
        openId = added.singleOrNull()?.id
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) incoming.value = uris
    }

    LaunchedEffect(pending) {
        val uris = pending.ifEmpty { return@LaunchedEffect }
        incoming.value = emptyList()
        browse.selected = null
        openId = null
        scope.launch {
            importing = true
            val added = ArrayList<LibraryItem>()
            try {
                for (uri in uris) {
                    try {
                        added += library.importUri(uri)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        problem = explain(e)
                    }
                }
            } finally {
                importing = false
            }
            if (added.isNotEmpty()) reveal(added)
        }
    }

    val focus = LocalFocusManager.current
    LaunchedEffect(browse.selected, openId, tab) {
        if (browse.selected != null || openId != null || tab != AppTab.BROWSE) focus.clearFocus()
    }

    fun download(entry: CatalogueEntry) {
        transfer = Transfer.Downloading(0f)
        job = scope.launch {
            try {
                val added = browse.catalogue.download(entry, library) { fraction ->
                    transfer = if (fraction == null) Transfer.Importing else Transfer.Downloading(fraction)
                }
                transfer = Transfer.Idle
                browse.selected = null
                reveal(added)
            } catch (e: CancellationException) {
                transfer = Transfer.Idle
                throw e
            } catch (e: Exception) {
                transfer = Transfer.Failed(explain(e))
            }
        }
    }

    fun closeDetail() {
        if (transfer == Transfer.Importing) return
        job?.cancel()
        transfer = Transfer.Idle
        browse.selected = null
    }

    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 74.dp
    Box(Modifier.fillMaxSize().onSizeChanged { screen = it }) {
        GlasmioBackdropHost(
            modifier = Modifier.fillMaxSize(),
            sampledContent = {
                GlasmioBackdropHost(
                    sampledColor = if (tab == AppTab.BROWSE) pageColor() else GlasmioTheme.colors.groupedBackground,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when (tab) {
                        AppTab.BROWSE -> BrowsePage(
                            browse,
                            bottom,
                            onConnect = {
                                preferences.edit().putBoolean(KEY_CONNECTED, true).apply()
                                browse.connected = true
                            },
                            onRefresh = {
                                scope.launch {
                                    browse.refreshing = true
                                    try {
                                        browse.load(browse.source)
                                    } finally {
                                        browse.refreshing = false
                                    }
                                }
                            },
                        )
                        AppTab.LIBRARY -> LibraryPage(
                            shelf,
                            items,
                            active,
                            rate = rate,
                            saving = pacing.saving,
                            update = update,
                            automatic = automatic,
                            allowed = allowed,
                            bottom = bottom,
                            onRate = library::setFrameRate,
                            onAutomatic = updater::setAutomatic,
                            onAllow = { allowInstalls(context) },
                            onCheck = updater::checkNow,
                            onUpdate = updater::updateNow,
                            onOpen = { openId = it.id },
                            onDelete = { deleting = it },
                        )
                    }
                    TopFade(if (tab == AppTab.BROWSE) pageColor() else GlasmioTheme.colors.groupedBackground)
                }
            },
            overlayContent = {
                when (tab) {
                    AppTab.BROWSE -> BrowseBar(browse, importing) { picker.launch(arrayOf("*/*")) }
                    AppTab.LIBRARY -> LibraryBar(shelf, items.isEmpty()) {
                        deleting = items.filter { it.id in shelf.chosen }
                    }
                }
                BottomBar(tab, Modifier.align(Alignment.BottomCenter)) {
                    shelf.finish()
                    tab = it
                }
                if (importing) {
                    GlassSurface(Modifier.align(Alignment.Center), shape = RoundedCornerShape(18.dp)) {
                        Row(
                            Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlasmioProgressIndicator()
                            Text("Importing…", color = GlasmioTheme.colors.content)
                        }
                    }
                }
                Alerts(
                    problem = problem,
                    deleting = deleting,
                    active = active,
                    update = waiting,
                    onDismissUpdate = updater::dismiss,
                    onUpdate = {
                        openId = null
                        browse.selected = null
                        tab = AppTab.LIBRARY
                        updater.updateNow(it)
                    },
                    onDismissProblem = { problem = null },
                    onDismissDelete = { deleting = emptyList() },
                    onDelete = { doomed ->
                        deleting = emptyList()
                        shelf.finish()
                        if (doomed.any { it.id == openId }) openId = null
                        scope.launch { doomed.forEach { library.delete(it) } }
                    },
                )
            },
        )

        val origin = TransformOrigin(browse.origin.x / screen.width, browse.origin.y / screen.height)
        var last by remember { mutableStateOf<CatalogueEntry?>(null) }
        browse.selected?.let { last = it }
        AnimatedVisibility(
            visible = browse.selected != null,
            enter = scaleIn(ZOOM, 0.4f, origin) + fadeIn(spring(stiffness = Spring.StiffnessMedium)),
            exit = scaleOut(ZOOM, 0.4f, origin) + fadeOut(spring(stiffness = Spring.StiffnessMedium)),
        ) {
            BackHandler(onBack = ::closeDetail)
            last?.let { entry ->
                DetailScreen(browse.catalogue, entry, transfer, ::closeDetail) { download(entry) }
            }
        }

        items.firstOrNull { it.id == openId }?.let { open ->
            BackHandler { openId = null }
            PreviewScreen(
                item = open,
                current = open.id == active && current,
                onClose = { openId = null },
                onApply = {
                    library.setActive(open.id)
                    if (!WallpaperControl.isCurrent(context)) WallpaperControl.openPicker(context)
                },
                onDelete = { deleting = listOf(open) },
            )
        }
    }
}

private fun allowInstalls(context: Context) {
    val settings = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.fromParts("package", context.packageName, null))
    runCatching { context.startActivity(settings) }
}

private fun explain(error: Exception): String = when (error) {
    is ImportException -> error.message ?: "The wallpaper could not be imported"
    is IOException -> "Could not read or download the file"
    else -> "This wallpaper could not be read"
}

private val ZOOM = spring<Float>(dampingRatio = 0.86f, stiffness = 380f)

private const val KEY_CONNECTED = "connected"
