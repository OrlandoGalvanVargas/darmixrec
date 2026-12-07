package com.darmix.darmixrec

import kotlinx.coroutines.flow.MutableStateFlow

sealed interface RecState {
    data object Idle : RecState
    data class Countdown(val secondsLeft: Int, val paused: Boolean = false) : RecState
    data class Recording(val elapsedMs: Long, val maxMs: Long, val paused: Boolean = false) : RecState
    data class Saving(val pendingFrames: Int) : RecState
    data class Done(val path: String, val frames: Int, val note: String? = null) : RecState
    data class Error(val message: String) : RecState
}

enum class GifOrientation(val label: String, val description: String) {
    AUTO(
        "Automática",
        "Toma la orientación de la pantalla al terminar la cuenta regresiva. Si giras el teléfono durante la cuenta, el GIF se ajusta.",
    ),
    VERTICAL(
        "Vertical",
        "Siempre vertical. Si grabas algo horizontal, aparece con franjas arriba y abajo.",
    ),
    HORIZONTAL(
        "Horizontal",
        "Siempre horizontal, para videos y juegos. Si grabas algo vertical, aparece con franjas a los lados.",
    ),
}

object RecorderState {
    val state = MutableStateFlow<RecState>(RecState.Idle)
    val activityResumes = MutableStateFlow(0)
    val activityVisible = MutableStateFlow(false)

    @Volatile var cleanedOnStart = false
}