package app.karaage.wallpaper.library

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import android.view.Display
import kotlin.math.abs
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

data class Pacing(val rate: Int, val saving: Boolean) {
    fun panelRate(modes: List<Float>): Float = when {
        rate <= 60 -> 0f
        modes.any { abs(it - rate) < MODE_MARGIN } -> rate.toFloat()
        else -> modes.filter { it > rate }.minOrNull() ?: 0f
    }

    fun isUneven(modes: List<Float>): Boolean = panelRate(modes) > rate + MODE_MARGIN

    companion object {
        const val SAVER_RATE = 30
        private const val MODE_MARGIN = 3f

        fun of(chosen: Int, saving: Boolean): Pacing = Pacing(if (saving) minOf(chosen, SAVER_RATE) else chosen, saving)

        fun modes(display: Display?): List<Float> = display?.supportedModes.orEmpty().map { it.refreshRate }

        fun now(context: Context): Pacing = of(Library.get(context).frameRate.value, isSaving(context))

        fun watch(context: Context): Flow<Pacing> =
            combine(Library.get(context).frameRate, saver(context), ::of).distinctUntilChanged()

        private fun isSaving(context: Context): Boolean = context.getSystemService(PowerManager::class.java).isPowerSaveMode

        private fun saver(context: Context): Flow<Boolean> = callbackFlow {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    trySend(isSaving(context))
                }
            }
            context.registerReceiver(
                receiver,
                IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED),
                Context.RECEIVER_NOT_EXPORTED,
            )
            trySend(isSaving(context))
            awaitClose { context.unregisterReceiver(receiver) }
        }.conflate()
    }
}
