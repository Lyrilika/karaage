package app.karaage.wallpaper.update

import android.content.Context
import android.os.SystemClock
import app.karaage.wallpaper.BuildConfig
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class Updater private constructor(private val context: Context) {
    private val preferences = context.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val installer = UpdateInstaller(context)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutex = Mutex()
    private val mutableState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    private val mutableAutomatic = MutableStateFlow(preferences.getBoolean(KEY_AUTOMATIC, true))
    private val mutableWaiting = MutableStateFlow<Release?>(null)

    @Volatile
    private var committed = 0L

    val state: StateFlow<UpdateState> = mutableState
    val automatic: StateFlow<Boolean> = mutableAutomatic
    val waiting: StateFlow<Release?> = mutableWaiting

    val isAllowed: Boolean
        get() = installer.isAllowed

    fun schedule() = UpdateJob.schedule(context, automatic.value)

    fun setAutomatic(enabled: Boolean) {
        preferences.edit().putBoolean(KEY_AUTOMATIC, enabled).apply()
        mutableAutomatic.value = enabled
        schedule()
    }

    fun refresh() {
        if (state.value is UpdateState.Installing && SystemClock.elapsedRealtime() - committed > INSTALL_MS) cancelled()
        val age = System.currentTimeMillis() - preferences.getLong(KEY_CHECKED, 0)
        val recent = state.value != UpdateState.Idle && age in 0..RECENT_MS
        if (!automatic.value || recent || state.value.isBusy) return
        scope.launch {
            val release = mutex.withLock { check(quiet = true) } ?: return@launch
            val asked = release.version.toString() == preferences.getString(KEY_ASK, null)
            if (asked || !isAllowed) mutableWaiting.value = release
        }
    }

    fun checkNow() {
        if (state.value.isBusy) return
        scope.launch { mutex.withLock { check(quiet = false) } }
    }

    fun updateNow(release: Release) {
        dismiss()
        if (state.value.isBusy) return
        scope.launch { mutex.withLock { update(release, attended = true) } }
    }

    fun dismiss() {
        mutableWaiting.value = null
    }

    suspend fun updateUnattended() = mutex.withLock {
        if (!automatic.value || !isAllowed) return@withLock
        val release = check(quiet = true) ?: return@withLock
        if (release.version.toString() != preferences.getString(KEY_HELD, null)) update(release, attended = false)
    }

    internal fun needsConfirmation(session: Int, version: String) {
        installer.abandon(session)
        preferences.edit().putString(KEY_ASK, version).apply()
        hold(version)
        cancelled()
    }

    internal fun cancelled() {
        val installing = state.value as? UpdateState.Installing
        mutableState.value = installing?.let { UpdateState.Available(it.release) } ?: UpdateState.Idle
    }

    internal fun refused(message: String, version: String, isFinal: Boolean) {
        if (isFinal) hold(version)
        mutableState.value = UpdateState.Failed(message, (state.value as? UpdateState.Installing)?.release)
    }

    private fun hold(version: String) = preferences.edit().putString(KEY_HELD, version).apply()

    private suspend fun check(quiet: Boolean): Release? {
        val before = state.value
        mutableState.value = UpdateState.Checking
        return try {
            val latest = withContext(Dispatchers.IO) { ReleaseSource.latest() }
            preferences.edit().putLong(KEY_CHECKED, System.currentTimeMillis()).apply()
            val newer = latest?.takeIf { it.version > INSTALLED }
            mutableState.value = newer?.let(UpdateState::Available) ?: UpdateState.Current
            newer
        } catch (e: CancellationException) {
            mutableState.value = before
            throw e
        } catch (e: Exception) {
            mutableState.value = if (quiet) before else UpdateState.Failed(explain(e), null)
            null
        }
    }

    private suspend fun update(release: Release, attended: Boolean) {
        val file = File.createTempFile("download", ".apk", context.cacheDir)
        try {
            mutableState.value = UpdateState.Downloading(release, 0f)
            withContext(Dispatchers.IO) {
                ReleaseSource.download(release, file) { fraction ->
                    ensureActive()
                    mutableState.value = UpdateState.Downloading(release, fraction)
                }
                installer.verify(file)
                committed = SystemClock.elapsedRealtime()
                mutableState.value = UpdateState.Installing(release)
                installer.install(file, release, attended)
            }
        } catch (e: CancellationException) {
            mutableState.value = UpdateState.Available(release)
            throw e
        } catch (e: Exception) {
            if (e is UpdateException && e.isFinal) hold(release.version.toString())
            mutableState.value = UpdateState.Failed(explain(e), release)
        } finally {
            file.delete()
        }
    }

    private fun explain(error: Exception): String = when (error) {
        is UpdateException -> error.message.orEmpty()
        is IOException -> "Could not reach GitHub"
        else -> "The update could not be installed"
    }

    companion object {
        val INSTALLED: Version = Version.parse(BuildConfig.VERSION_NAME) ?: Version(0, 0, 0)
        private const val KEY_AUTOMATIC = "automatic"
        private const val KEY_CHECKED = "checked"
        private const val KEY_HELD = "held"
        private const val KEY_ASK = "ask"
        private const val INSTALL_MS = 60_000L
        private const val RECENT_MS = 6 * 60 * 60 * 1000L

        @Volatile
        private var instance: Updater? = null

        fun get(context: Context): Updater = instance ?: synchronized(this) {
            instance ?: Updater(context.applicationContext).also { instance = it }
        }
    }
}
