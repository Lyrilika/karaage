package app.karaage.wallpaper.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import java.io.File

class UpdateInstaller(private val context: Context) {
    private val packages = context.packageManager
    private val installer = packages.packageInstaller

    val isAllowed: Boolean
        get() = packages.canRequestPackageInstalls()

    fun verify(file: File) {
        val flags = PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
        val own = packages.getPackageInfo(context.packageName, flags)
        val next = packages.getPackageArchiveInfo(file.path, flags) ?: throw UpdateException("The update is damaged")
        if (next.packageName != own.packageName) throw UpdateException("The update is for a different app", isFinal = true)
        if (next.longVersionCode <= own.longVersionCode) {
            throw UpdateException("The update is not newer than this version", isFinal = true)
        }
        if (signers(next).isEmpty() || signers(next) != signers(own)) {
            throw UpdateException("Signed with a different key, reinstall from GitHub", isFinal = true)
        }
    }

    fun install(file: File, release: Release, attended: Boolean) {
        installer.mySessions.forEach { runCatching { installer.abandonSession(it.sessionId) } }
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(file.length())
            setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, file.length()).use { output ->
                    file.inputStream().use { it.copyTo(output) }
                    session.fsync(output)
                }
                session.commit(result(id, release, attended).intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        }
    }

    fun abandon(id: Int) {
        runCatching { installer.abandonSession(id) }
    }

    private fun result(id: Int, release: Release, attended: Boolean): PendingIntent = PendingIntent.getBroadcast(
        context,
        id,
        Intent(context, UpdateReceiver::class.java)
            .putExtra(UpdateReceiver.ATTENDED, attended)
            .putExtra(UpdateReceiver.VERSION, release.version.toString()),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )

    private fun signers(info: PackageInfo): Set<String> =
        info.signingInfo?.apkContentsSigners.orEmpty().map { it.toCharsString() }.toSet()
}
