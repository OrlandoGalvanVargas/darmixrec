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
        title = "Predeterminado",
        useCase = "Configuración general para demos y recorridos cortos.",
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
            title = "Splash o arranque",
            useCase = "Animación de inicio de una app, logos y pantallas de carga.",
            tip = "Deja el ícono visible y tócalo justo al terminar la cuenta regresiva.",
            seconds = 5,
            fps = 30,
            width = 720,
            quality = GifQuality.MAXIMA,
            delay = 3,
            hideStatusBar = true,
            hideNavBar = true,
        ),
        RecordingPreset(
            title = "Microinteracción",
            useCase = "Animaciones breves: un botón, un menú que se despliega, una transición.",
            tip = "Haz la interacción una sola vez y deja que la grabación termine sola.",
            seconds = 4,
            fps = 30,
            width = 0,
            quality = GifQuality.MAXIMA,
            delay = 3,
            hideStatusBar = true,
            hideNavBar = true,
        ),
        RecordingPreset(
            title = "Demo rápida",
            useCase = "Mostrar una función concreta en 3 a 5 segundos de acción.",
            tip = "Ensaya el recorrido antes de grabar para no rebasar el tiempo.",
            seconds = 7,
            fps = 20,
            width = 720,
            quality = GifQuality.EQUILIBRADA,
            delay = 3,
            hideStatusBar = true,
            hideNavBar = true,
        ),
        RecordingPreset(
            title = "Flujo o tutorial",
            useCase = "Recorridos completos: registro, compra, configuración paso a paso.",
            tip = "La cuenta de 5 s da tiempo de llegar a la primera pantalla del flujo.",
            seconds = 20,
            fps = 15,
            width = 720,
            quality = GifQuality.EQUILIBRADA,
            delay = 5,
            hideStatusBar = true,
            hideNavBar = true,
        ),
        RecordingPreset(
            title = "Portafolio o README",
            useCase = "GIF para GitHub, tu portafolio o una página web, donde importa que cargue rápido.",
            tip = "Si la acción dura menos, ajusta la duración a la acción más un segundo.",
            seconds = 8,
            fps = 20,
            width = 480,
            quality = GifQuality.EQUILIBRADA,
            delay = 3,
            hideStatusBar = true,
            hideNavBar = true,
        ),
        RecordingPreset(
            title = "Reporte de error",
            useCase = "Mostrar un fallo a alguien por WhatsApp o en un issue.",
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
            title = "Scroll de listas",
            useCase = "Feeds, listas largas, chats o páginas con mucho texto.",
            tip = "Desplázate despacio y con ritmo constante: el scroll rápido pesa mucho más.",
            seconds = 10,
            fps = 15,
            width = 720,
            quality = GifQuality.EQUILIBRADA,
            delay = 3,
            hideStatusBar = true,
            hideNavBar = true,
        ),
        RecordingPreset(
            title = "Video o juego horizontal",
            useCase = "Videos a pantalla completa y juegos en horizontal: YouTube, juegos, cámara.",
            tip = "Durante la cuenta de 5 s abre el juego o gira el video. Sin recortes, porque a pantalla completa no hay barras.",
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
            title = "Ventanas flotantes",
            useCase = "Mascota flotante, burbujas de chat u otros overlays sobre la pantalla.",
            tip = "Usa pantalla completa: en el modo \"Compartir una app\" los overlays no se graban.",
            seconds = 10,
            fps = 15,
            width = 720,
            quality = GifQuality.EQUILIBRADA,
            delay = 3,
            hideStatusBar = true,
            hideNavBar = false,
        ),
    )
}
