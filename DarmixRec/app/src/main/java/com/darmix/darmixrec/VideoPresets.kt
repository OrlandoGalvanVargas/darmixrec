package com.darmix.darmixrec

data class VideoPreset(
    val title: String,
    val useCase: String,
    val tip: String,
    val seconds: Int,
    val resolution: VideoResolution,
    val fps: Int,
    val quality: VideoQuality,
    val codec: VideoCodecChoice,
    val audio: AudioSource,
    val orientation: GifOrientation,
    val delay: Int,
    val hideStatusBar: Boolean,
    val hideNavBar: Boolean,
) {
    val summary: String
        get() {
            val duration = if (seconds <= 0) "sin límite" else clockText(seconds * 1000L)
            val bars = when {
                hideStatusBar && hideNavBar -> "sin barras"
                hideStatusBar -> "sin barra de estado"
                hideNavBar -> "sin barra de navegación"
                else -> "con barras"
            }
            val orientationLabel = if (orientation == GifOrientation.AUTO) "" else " · ${orientation.label.lowercase()}"
            return "$duration · ${resolution.label} · $fps fps · ${quality.label} · ${codec.label} · " +
                "${audio.label.lowercase()} · cuenta de $delay s · $bars$orientationLabel"
        }
}

object VideoPresets {
    val default = VideoPreset(
        title = "Predeterminado",
        useCase = "Configuración general: buena nitidez y fluidez con un peso moderado.",
        tip = "Punto de partida para ajustar cualquier otro caso.",
        seconds = 0,
        resolution = VideoResolution.P1080,
        fps = 60,
        quality = VideoQuality.EQUILIBRADA,
        codec = VideoCodecChoice.AUTO,
        audio = AudioSource.INTERNAL,
        orientation = GifOrientation.AUTO,
        delay = 3,
        hideStatusBar = true,
        hideNavBar = true,
    )

    val all = listOf(
        default,
        VideoPreset(
            title = "Gameplay para YouTube",
            useCase = "Partidas completas con el sonido del juego, listas para subir y editar.",
            tip = "Durante la cuenta de 5 s abre el juego. Detén la grabación desde la burbuja o la notificación.",
            seconds = 0,
            resolution = VideoResolution.P1080,
            fps = 60,
            quality = VideoQuality.ALTA,
            codec = VideoCodecChoice.AUTO,
            audio = AudioSource.INTERNAL,
            orientation = GifOrientation.HORIZONTAL,
            delay = 5,
            hideStatusBar = false,
            hideNavBar = false,
        ),
        VideoPreset(
            title = "Gameplay con comentarios",
            useCase = "Partidas narradas: sonido del juego y tu voz en la misma pista.",
            tip = "Usa audífonos con micrófono para que el sonido del juego no se repita a través del micrófono.",
            seconds = 0,
            resolution = VideoResolution.P1080,
            fps = 60,
            quality = VideoQuality.ALTA,
            codec = VideoCodecChoice.AUTO,
            audio = AudioSource.BOTH,
            orientation = GifOrientation.HORIZONTAL,
            delay = 5,
            hideStatusBar = false,
            hideNavBar = false,
        ),
        VideoPreset(
            title = "Tutorial de app",
            useCase = "Explicar cómo se usa una app paso a paso, con tu voz.",
            tip = "Ensaya el recorrido antes de grabar y habla cerca del micrófono.",
            seconds = 0,
            resolution = VideoResolution.P1080,
            fps = 30,
            quality = VideoQuality.EQUILIBRADA,
            codec = VideoCodecChoice.AUTO,
            audio = AudioSource.MIC,
            orientation = GifOrientation.VERTICAL,
            delay = 3,
            hideStatusBar = true,
            hideNavBar = false,
        ),
        VideoPreset(
            title = "Clip para redes",
            useCase = "Videos verticales cortos para TikTok, Reels o Shorts.",
            tip = "H.264 se sube sin problemas a cualquier red social. Ajusta la duración si tu clip es más largo.",
            seconds = 60,
            resolution = VideoResolution.P1080,
            fps = 30,
            quality = VideoQuality.ALTA,
            codec = VideoCodecChoice.H264,
            audio = AudioSource.INTERNAL,
            orientation = GifOrientation.VERTICAL,
            delay = 3,
            hideStatusBar = true,
            hideNavBar = true,
        ),
        VideoPreset(
            title = "Enviar por WhatsApp",
            useCase = "Videos ligeros que llegan rápido y se reproducen en cualquier teléfono.",
            tip = "WhatsApp vuelve a comprimir los videos; si necesitas la calidad original, envíalo en .zip.",
            seconds = 120,
            resolution = VideoResolution.P720,
            fps = 30,
            quality = VideoQuality.LIGERA,
            codec = VideoCodecChoice.H264,
            audio = AudioSource.INTERNAL,
            orientation = GifOrientation.AUTO,
            delay = 3,
            hideStatusBar = true,
            hideNavBar = true,
        ),
        VideoPreset(
            title = "Reporte de error",
            useCase = "Mostrar un fallo a un equipo o en un issue, explicándolo con tu voz.",
            tip = "La barra de navegación queda visible para que se vea qué botón tocaste.",
            seconds = 0,
            resolution = VideoResolution.P720,
            fps = 30,
            quality = VideoQuality.LIGERA,
            codec = VideoCodecChoice.H264,
            audio = AudioSource.MIC,
            orientation = GifOrientation.AUTO,
            delay = 3,
            hideStatusBar = true,
            hideNavBar = false,
        ),
        VideoPreset(
            title = "Grabación larga",
            useCase = "Sesiones de una hora o más, como clases o transmisiones, cuidando el espacio.",
            tip = "Revisa el espacio libre antes de empezar: la grabación se detiene sola si se acaba.",
            seconds = 0,
            resolution = VideoResolution.P720,
            fps = 30,
            quality = VideoQuality.LIGERA,
            codec = VideoCodecChoice.AUTO,
            audio = AudioSource.INTERNAL,
            orientation = GifOrientation.AUTO,
            delay = 3,
            hideStatusBar = true,
            hideNavBar = true,
        ),
        VideoPreset(
            title = "Máxima calidad",
            useCase = "La imagen más nítida posible, a la resolución real de tu pantalla.",
            tip = "Es el modo más pesado; úsalo para clips cortos o cuando vayas a editar el video.",
            seconds = 0,
            resolution = VideoResolution.ORIGINAL,
            fps = 60,
            quality = VideoQuality.ALTA,
            codec = VideoCodecChoice.AUTO,
            audio = AudioSource.INTERNAL,
            orientation = GifOrientation.AUTO,
            delay = 3,
            hideStatusBar = false,
            hideNavBar = false,
        ),
    )
}
