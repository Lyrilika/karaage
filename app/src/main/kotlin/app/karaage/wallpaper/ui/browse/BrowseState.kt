package app.karaage.wallpaper.ui.browse

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import app.karaage.wallpaper.library.Catalogue
import app.karaage.wallpaper.library.CatalogueEntry
import app.karaage.wallpaper.library.CatalogueOrder
import app.karaage.wallpaper.library.CatalogueSource
import kotlinx.coroutines.CancellationException

sealed interface Listing {
    data object Loading : Listing
    data object Failed : Listing
    data class Ready(val entries: List<CatalogueEntry>) : Listing
}

@Stable
class BrowseState(val catalogue: Catalogue, connected: Boolean) {
    var connected by mutableStateOf(connected)
    var source by mutableStateOf(CatalogueSource.CAPLAYGROUND)
    var order by mutableStateOf(CatalogueOrder.RANDOM)
    var query by mutableStateOf("")
    var refreshing by mutableStateOf(false)
    var selected by mutableStateOf<CatalogueEntry?>(null)
    var origin by mutableStateOf(Offset.Zero)
    val listings = mutableStateMapOf<CatalogueSource, Listing>()
    val grids = CatalogueSource.entries.associateWith { LazyGridState() }
    private var seed by mutableLongStateOf(System.nanoTime())

    fun choose(next: CatalogueOrder) {
        order = next
        seed = System.nanoTime()
    }

    fun shown(entries: List<CatalogueEntry>): List<CatalogueEntry> {
        val text = query.trim()
        return order.arrange(entries, seed).filter {
            text.isEmpty() || it.name.contains(text, true) || it.creator.contains(text, true)
        }
    }

    suspend fun load(target: CatalogueSource) {
        val previous = listings[target]
        if (previous !is Listing.Ready) listings[target] = Listing.Loading
        try {
            listings[target] = Listing.Ready(catalogue.load(target))
        } catch (e: CancellationException) {
            if (previous !is Listing.Ready) listings.remove(target)
            throw e
        } catch (_: Exception) {
            if (previous !is Listing.Ready) listings[target] = Listing.Failed
        }
    }
}
