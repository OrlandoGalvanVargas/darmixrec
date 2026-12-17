package com.darmix.darmixrec

data class RecordingPreset(
    val title: String,
    val useCase: String,
    val tip: String,
    val seconds: Int,
    val fps: Int,
    val width: Int,
    val quality: GifQuality,
    val delay: Int,
    val hideStatusBar: Boolean,
    val hideNavBar: Boolean,
    val orientation: GifOrientation = GifOrientation.AUTO,
) {
    val summary: String
        get() {
            val widthLabel = if (width == 0) "Original" else "$width px"
            val bars = when {
                hideStatusBar && hideNavBar -> "sin barras"
                hideStatusBar -> "sin barra de estado"
                hideNavBar -> "sin barra de navegación"
                else -> "con barras"
            }
            val orientationLabel = if (orientation == GifOrientation.AUTO) "" else " · ${orientation.label.lowercase()}"
            return "$seconds s · $fps fps · $widthLabel · ${quality.label} · cuenta de $delay s · $bars$orientationLabel"
        }
}

object RecordingPresets {
    val default = RecordingPreset(
        title = "Equilibrado",
        useCase = "Configuración general que sirve para casi cualquier grabación.",
        tip = "Punto de partida para ajustar cualquier otro caso.",
        seconds = 10,
        fps = 20,
        width = 720,
        quality = GifQuality.EQUILIBRADA,
        delay = 3,
        hideStatusBar = true,
        hideNavBar = true,
    )

    val all = listOf(
        default,
        RecordingPreset(
            title = "Paso a paso",
            useCase = "Recorridos completos dentro de una app: registro, compra o configuración.",
            tip = "La cuenta de 5 s da tiempo de llegar a la primera pantalla.",
            seconds = 20,
            fps = 15,
            width = 720,
            quality = GifQuality.EQUILIBRADA,
            delay = 5,
            hideStatusBar = true,
            hideNavBar = true,
        ),
        RecordingPreset(
            title = "Momento corto",
            useCase = "Una animación, una reacción o una función que dura pocos segundos.",
            tip = "Haz la acción una sola vez y deja que la grabación termine sola.",
            seconds = 5,
            fps = 30,
            width = 720,
            quality = GifQuality.EQUILIBRADA,
            delay = 3,
            hideStatusBar = true,
            hideNavBar = true,
        ),
        RecordingPreset(
            title = "Reportar un problema",
            useCase = "Mostrar un fallo a soporte o a otra persona por chat.",
            tip = "La barra de navegación queda visible para que se vea qué botón tocaste.",
            seconds = 15,
            fps = 10,
            width = 480,
            quality = GifQuality.LIGERA,
            delay = 3,
            hideStatusBar = true,
            hideNavBar = false,
        ),
        RecordingPreset(
            title = "Recorrer una página",
            useCase = "Chats, redes sociales, listas o textos largos.",
            tip = "Desplázate despacio y con ritmo constante: el desplazamiento rápido pesa mucho más.",
            seconds = 10,
            fps = 15,
            width = 720,
            quality = GifQuality.EQUILIBRADA,
            delay = 3,
            hideStatusBar = true,
            hideNavBar = true,
        ),
        RecordingPreset(
            title = "Juego o video horizontal",
            useCase = "Juegos y videos a pantalla completa con el teléfono acostado.",
            tip = "Durante la cuenta de 5 s abre el juego o gira el video.",
            seconds = 8,
            fps = 20,
            width = 480,
            quality = GifQuality.LIGERA,
            delay = 5,
            hideStatusBar = false,
            hideNavBar = false,
            orientation = GifOrientation.HORIZONTAL,
        ),
        RecordingPreset(
            title = "Ligero para enviar",
            useCase = "El menor peso posible para mandarlo rápido por chat.",
            tip = "Ideal para conexiones lentas o cuando el detalle fino no importa.",
            seconds = 10,
            fps = 15,
            width = 360,
            quality = GifQuality.LIGERA,
            delay = 3,
            hideStatusBar = true,
            hideNavBar = true,
        ),
        RecordingPreset(
            title = "Para web o presentación",
            useCase = "Una página, un portafolio o una diapositiva donde debe cargar rápido.",
            tip = "Si la acción dura menos, ajusta la duración a la acción más un segundo.",
            seconds = 8,
            fps = 20,
            width = 480,
            quality = GifQuality.EQUILIBRADA,
            delay = 3,
            hideStatusBar = true,
            hideNavBar = true,
        ),
    )
}
