package com.darmix.darmixrec

import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.hardware.display.DisplayManager
import android.os.Build
import android.view.Display
import android.view.Gravity
import android.view.WindowManager

enum class BubbleStyle(val label: String, val description: String) {
    ISLA(
        "Isla superior",
        "Arriba al centro, sobre la hora y la batería. Si quitas la barra de estado, no aparece en la grabación.",
    ),
    CIRCULO(
        "Círculo flotante",
        "Pequeño y movible a cualquier lugar. Su área se rellena para que no aparezca en la grabación.",
    ),
}

enum class MaskKind { INPAINT, BACKGROUND }

interface RecordingOverlay {
    val maskKind: MaskKind
    val needsReferenceFrame: Boolean
    fun show(): Boolean
    fun dismiss()
    fun render(state: RecState)
    fun maskRects(): Array<android.graphics.Rect>
    fun setHiddenForReference(hidden: Boolean)
}

fun createRecordingOverlay(
    style: BubbleStyle,
    context: Context,
    onTogglePause: () -> Unit,
    onStop: () -> Unit,
    onOpenApp: () -> Unit,
): RecordingOverlay = when (style) {
    BubbleStyle.ISLA -> RecordingBubble(context, onTogglePause, onStop, onOpenApp)
    BubbleStyle.CIRCULO -> FloatingCircleOverlay(context, onTogglePause, onStop, onOpenApp)
}

internal fun overlayContext(context: Context): Context =
    if (Build.VERSION.SDK_INT >= 30) {
        val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        context.createDisplayContext(display)
            .createWindowContext(WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
    } else {
        context
    }

internal fun overlayLayoutParams(
    width: Int,
    height: Int,
    gravity: Int,
    x: Int,
    y: Int,
    secure: Boolean,
): WindowManager.LayoutParams {
    var flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
    if (secure) flags = flags or WindowManager.LayoutParams.FLAG_SECURE
    return WindowManager.LayoutParams(
        width,
        height,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        flags,
        PixelFormat.TRANSLUCENT,
    ).apply {
        this.gravity = gravity
        this.x = x
        this.y = y
        if (Build.VERSION.SDK_INT >= 30) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= 28) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        title = "DarmixRec"
    }
}

internal fun clockText(ms: Long): String {
    val total = (ms / 1000).toInt()
    val s = total % 60
    val m = (total / 60) % 60
    val h = total / 3600
    val ss = if (s < 10) "0$s" else "$s"
    return if (h > 0) "$h:${if (m < 10) "0$m" else "$m"}:$ss" else "$m:$ss"
}

internal val ISLAND_GRAVITY = Gravity.TOP or Gravity.CENTER_HORIZONTAL

internal fun overlayTypeface(context: Context): Typeface =
    try {
        context.resources.getFont(R.font.familjen_grotesk_bold)
    } catch (_: Throwable) {
        Typeface.DEFAULT_BOLD
    }
