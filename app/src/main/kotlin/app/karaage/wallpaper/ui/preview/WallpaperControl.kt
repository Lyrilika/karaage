package app.karaage.wallpaper.ui.preview

import android.app.WallpaperManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import app.karaage.wallpaper.service.KaraageWallpaperService

object WallpaperControl {
    private fun component(context: Context) = ComponentName(context, KaraageWallpaperService::class.java)

    fun isShownAnywhere(context: Context): Boolean {
        val manager = WallpaperManager.getInstance(context)
        val ours = component(context)
        if (Build.VERSION.SDK_INT < 34) return manager.wallpaperInfo?.component == ours
        return manager.getWallpaperInfo(WallpaperManager.FLAG_SYSTEM)?.component == ours ||
            manager.getWallpaperInfo(WallpaperManager.FLAG_LOCK)?.component == ours
    }

    fun isCurrent(context: Context): Boolean {
        val manager = WallpaperManager.getInstance(context)
        val ours = component(context)
        if (Build.VERSION.SDK_INT < 34) return manager.wallpaperInfo?.component == ours
        val home = manager.getWallpaperInfo(WallpaperManager.FLAG_SYSTEM)?.component == ours
        val lockId = manager.getWallpaperId(WallpaperManager.FLAG_LOCK)
        val lock = lockId < 0 || manager.getWallpaperInfo(WallpaperManager.FLAG_LOCK)?.component == ours
        return home && lock
    }

    fun openPicker(context: Context) {
        val direct = Intent(WallpaperManager.ACTION_CHANGE_LIVE_WALLPAPER)
            .putExtra(WallpaperManager.EXTRA_LIVE_WALLPAPER_COMPONENT, component(context))
        runCatching { context.startActivity(direct) }.onFailure {
            runCatching { context.startActivity(Intent(WallpaperManager.ACTION_LIVE_WALLPAPER_CHOOSER)) }
        }
    }
}
