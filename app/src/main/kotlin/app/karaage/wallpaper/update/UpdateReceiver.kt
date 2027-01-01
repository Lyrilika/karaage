package app.karaage.wallpaper.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller

class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val updater = Updater.get(context)
        val version = intent.getStringExtra(VERSION) ?: return
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_SUCCESS -> Unit
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                if (confirm != null && intent.getBooleanExtra(ATTENDED, false)) {
                    context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } else {
                    updater.needsConfirmation(intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, 0), version)
                }
            }
            PackageInstaller.STATUS_FAILURE_ABORTED -> updater.cancelled()
            PackageInstaller.STATUS_FAILURE_STORAGE -> updater.refused("There is not enough storage for the update", version, isFinal = false)
            else -> updater.refused("Android could not install the update", version, isFinal = true)
        }
    }

    companion object {
        const val ATTENDED = "attended"
        const val VERSION = "version"
    }
}
