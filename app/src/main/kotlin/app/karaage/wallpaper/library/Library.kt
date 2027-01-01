package app.karaage.wallpaper.library

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import app.karaage.wallpaper.animation.Scene
import app.karaage.wallpaper.format.ImportException
import app.karaage.wallpaper.format.TendiesArchive
import app.karaage.wallpaper.format.TendiesPackage
import app.karaage.wallpaper.render.Thumbnails
import java.io.File
import java.io.InputStream
import java.util.UUID
import kotlin.concurrent.thread
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class Library private constructor(context: Context) {
    private val resolver = context.contentResolver
    private val root = File(context.filesDir, "wallpapers").apply { mkdirs() }
    private val staging = File(context.filesDir, "staging")
    private val ownUid = context.applicationInfo.uid
    private val packages = context.packageManager
    private val preferences: SharedPreferences = context.getSharedPreferences("library", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val state = MutableStateFlow(scan())
    private val activeState = MutableStateFlow(preferences.getString(KEY_ACTIVE, null))
    private val rateState = MutableStateFlow(preferences.getInt(KEY_RATE, DEFAULT_RATE))

    init {
        thread(name = "karaage-cleanup", priority = Thread.MIN_PRIORITY) {
            val started = System.currentTimeMillis()
            fun isOld(file: File) = file.lastModified() < started - STALE_MS
            staging.listFiles().orEmpty().filter(::isOld).forEach { it.deleteRecursively() }
            context.cacheDir.listFiles().orEmpty()
                .filter { it.isFile && it.name.startsWith("download") && isOld(it) }.forEach { it.delete() }
        }
    }

    val items: StateFlow<List<LibraryItem>> = state
    val activeId: StateFlow<String?> = activeState
    val frameRate: StateFlow<Int> = rateState

    fun item(id: String?): LibraryItem? = state.value.firstOrNull { it.id == id }

    fun setActive(id: String?) {
        preferences.edit().putString(KEY_ACTIVE, id).apply()
        activeState.value = id
    }

    fun setFrameRate(fps: Int) {
        preferences.edit().putInt(KEY_RATE, fps).apply()
        rateState.value = fps
    }

    suspend fun importUri(uri: Uri): List<LibraryItem> = withContext(Dispatchers.IO) {
        if (uri.scheme != "content") throw ImportException("This file cannot be opened")
        val provider = uri.authority?.substringAfterLast('@')?.let { packages.resolveContentProvider(it, 0) }
        if (provider?.applicationInfo?.uid == ownUid) throw ImportException("This file cannot be opened")
        val label = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        }.getOrNull()
        val stream = try {
            resolver.openInputStream(uri)
        } catch (_: SecurityException) {
            null
        } ?: throw ImportException("This file cannot be opened")
        import(stream, label.orEmpty(), null)
    }

    suspend fun import(stream: InputStream, label: String, creator: String?): List<LibraryItem> =
        withContext(Dispatchers.IO) {
            val work = File(staging, UUID.randomUUID().toString())
            try {
                val unpacked = File(work, "unpacked")
                TendiesArchive.extract(stream, unpacked)
                mutex.withLock {
                    val bundles = TendiesPackage.wallpapers(unpacked)
                    if (bundles.isEmpty()) {
                        throw ImportException("This file has no artwork of its own, only settings for artwork built into iOS")
                    }
                    val title = title(label)
                    var failure: Exception? = null
                    val added = bundles.take(MAX_BUNDLES).mapIndexedNotNull { index, bundle ->
                        val name = if (bundles.size == 1) title else "$title ${index + 1}"
                        try {
                            store(bundle, work, name, creator)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            failure = e
                            null
                        }
                    }
                    if (added.isEmpty()) throw failure ?: ImportException("No wallpaper was found in this file")
                    state.value = scan()
                    added
                }
            } finally {
                work.deleteRecursively()
            }
        }

    suspend fun delete(item: LibraryItem) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (activeState.value == item.id) setActive(null)
            item.directory.deleteRecursively()
            state.value = scan()
        }
    }

    private fun store(bundle: File, work: File, name: String, creator: String?): LibraryItem {
        val scene = TendiesPackage.load(bundle)
        val id = UUID.randomUUID().toString()
        val draft = File(work, id).apply { mkdirs() }
        val item = LibraryItem(id, name, creator, System.currentTimeMillis(), scene.warnings.toList(), draft)
        val images = Thumbnails.render(scene, THUMB_WIDTH, THUMB_HEIGHT, listOf(Scene.LOCKED, Scene.HOME))
        save(images[0], item.lockedThumbnail)
        save(images[1], item.homeThumbnail)
        if (!bundle.renameTo(item.scene)) throw ImportException("The wallpaper could not be stored")
        File(draft, META).writeText(
            JSONObject().put("name", name).put("creator", creator).put("added", item.added)
                .put("warnings", JSONArray(item.warnings)).toString(),
        )
        val final = File(root, id)
        if (!draft.renameTo(final)) throw ImportException("The wallpaper could not be stored")
        return item.copy(directory = final)
    }

    private fun save(bitmap: Bitmap, file: File) {
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 85, it) }
        bitmap.recycle()
    }

    private fun title(label: String): String =
        label.substringBeforeLast('.').replace('_', ' ').trim().take(80).ifEmpty { "Wallpaper" }

    private fun scan(): List<LibraryItem> = root.listFiles().orEmpty().mapNotNull { directory ->
        runCatching {
            val meta = JSONObject(File(directory, META).readText())
            val warnings = meta.optJSONArray("warnings")
            LibraryItem(
                id = directory.name,
                name = meta.getString("name"),
                creator = meta.optString("creator").ifEmpty { null },
                added = meta.optLong("added"),
                warnings = List(warnings?.length() ?: 0) { warnings!!.getString(it) },
                directory = directory,
            )
        }.getOrNull()
    }.sortedByDescending { it.added }

    companion object {
        const val DEFAULT_RATE = 60
        private const val KEY_ACTIVE = "active"
        private const val KEY_RATE = "frameRate"
        private const val META = "meta.json"
        private const val THUMB_WIDTH = 540
        private const val THUMB_HEIGHT = 1170
        private const val MAX_BUNDLES = 20
        private const val STALE_MS = 60 * 60 * 1000L

        @Volatile
        private var instance: Library? = null

        fun get(context: Context): Library = instance ?: synchronized(this) {
            instance ?: Library(context.applicationContext).also { instance = it }
        }
    }
}
