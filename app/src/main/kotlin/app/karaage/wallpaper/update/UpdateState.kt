package app.karaage.wallpaper.update

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object Current : UpdateState
    data class Available(val release: Release) : UpdateState
    data class Downloading(val release: Release, val fraction: Float) : UpdateState
    data class Installing(val release: Release) : UpdateState
    data class Failed(val message: String, val release: Release?) : UpdateState
}

val UpdateState.isBusy: Boolean
    get() = this is UpdateState.Checking || this is UpdateState.Downloading || this is UpdateState.Installing
