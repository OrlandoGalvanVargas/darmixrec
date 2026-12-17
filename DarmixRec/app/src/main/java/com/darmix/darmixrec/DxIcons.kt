package com.darmix.darmixrec

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import com.darmix.darmixrec.ui.theme.DxColors
import kotlin.math.min

internal class DxIconBuilder(private val builder: ImageVector.Builder) {
    fun path(d: String, fill: Color? = null, stroke: Color? = null, width: Float = 1.8f) {
        builder.addPath(
            pathData = addPathNodes(d),
            fill = fill?.let { SolidColor(it) },
            stroke = stroke?.let { SolidColor(it) },
            strokeLineWidth = width,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }

    fun rect(x: Float, y: Float, w: Float, h: Float, r: Float, fill: Color? = null, stroke: Color? = null, width: Float = 1.8f) {
        val rr = min(r, min(w, h) / 2f)
        val d = "M${x + rr},${y}H${x + w - rr}A$rr,$rr 0 0 1 ${x + w},${y + rr}V${y + h - rr}" +
            "A$rr,$rr 0 0 1 ${x + w - rr},${y + h}H${x + rr}A$rr,$rr 0 0 1 $x,${y + h - rr}V${y + rr}" +
            "A$rr,$rr 0 0 1 ${x + rr},${y}Z"
        path(d, fill, stroke, width)
    }

    fun circle(cx: Float, cy: Float, r: Float, fill: Color? = null, stroke: Color? = null, width: Float = 1.8f) {
        val d = "M${cx - r},${cy}A$r,$r 0 1 0 ${cx + r},${cy}A$r,$r 0 1 0 ${cx - r},${cy}Z"
        path(d, fill, stroke, width)
    }
}

internal fun dxIcon(name: String, viewport: Float = 28f, block: DxIconBuilder.() -> Unit): ImageVector {
    val builder = ImageVector.Builder(
        name = name,
        defaultWidth = viewport.dp,
        defaultHeight = viewport.dp,
        viewportWidth = viewport,
        viewportHeight = viewport,
    )
    DxIconBuilder(builder).block()
    return builder.build()
}

internal data class DxIconPalette(val ink: Color, val accent: Color, val soft: Color, val ring: Color, val inverted: Boolean)

internal fun iconPalette(accent: Color, soft: Color, inverted: Boolean): DxIconPalette =
    if (inverted) {
        DxIconPalette(Color.White, Color.White, Color.White.copy(alpha = 0.38f), accent, true)
    } else {
        DxIconPalette(DxColors.Ink, accent, soft, Color.White, false)
    }

internal fun profileIcon(key: String, p: DxIconPalette): ImageVector = dxIcon("profile_$key") {
    val s = p.ink
    val a = p.accent
    val t = p.soft
    fun phone() = rect(8.5f, 3.5f, 11f, 21f, 3f, stroke = s)
    fun landscape() {
        rect(2.5f, 7.5f, 23f, 13f, 3.4f, stroke = s)
        path("M8.2 11.4v5.2M5.6 14h5.2", stroke = a, width = 2.1f)
    }
    when (key) {
        "splash" -> {
            phone()
            rect(11f, 9.5f, 6f, 6f, 1.8f, fill = a)
            path("M11.6 19.6a3 3 0 0 0 4.8 0", stroke = s, width = 1.6f)
        }
        "micro" -> {
            phone()
            rect(10.6f, 11.8f, 6.8f, 4.4f, 2.2f, fill = t)
            circle(15.2f, 14f, 2.6f, fill = a)
        }
        "demo" -> {
            phone()
            path("M12.3 10.6v6.8l5.2-3.4z", fill = a, stroke = a, width = 1.2f)
        }
        "flow" -> {
            rect(2.5f, 6.5f, 9f, 15f, 2.4f, stroke = s)
            rect(16.5f, 6.5f, 9f, 15f, 2.4f, fill = a, stroke = a)
            path("M12.6 14h2.6M13.9 12.4l1.6 1.6-1.6 1.6", stroke = s, width = 1.6f)
        }
        "readme" -> {
            rect(6.5f, 3.5f, 15f, 21f, 2.6f, stroke = s)
            rect(9.4f, 6.6f, 9.2f, 6.6f, 1.4f, fill = a)
            path("M9.6 17h8.8M9.6 20.4h5.6", stroke = s, width = 1.6f)
        }
        "error" -> {
            phone()
            path("M11.4 9.6h5.2M11.4 12.6h3.4", stroke = s, width = 1.5f)
            circle(19.5f, 19.5f, 5f, fill = if (p.inverted) Color.White else DxColors.Red, stroke = if (p.inverted) p.ring else Color.White, width = 1.6f)
            path("M19.5 17v3", stroke = if (p.inverted) DxColors.Red else Color.White, width = 1.7f)
            circle(19.5f, 22f, 0.95f, fill = if (p.inverted) DxColors.Red else Color.White)
        }
        "scroll" -> {
            phone()
            rect(10.8f, 7f, 6.4f, 3f, 1f, fill = a)
            rect(10.8f, 12f, 6.4f, 3f, 1f, fill = t)
            rect(10.8f, 17f, 6.4f, 3f, 1f, fill = t)
            path("M23.4 11.5v6M21.6 15.8l1.8 1.8 1.8-1.8", stroke = a, width = 1.6f)
        }
        "game" -> {
            rect(2.5f, 7.5f, 23f, 13f, 3.4f, stroke = s)
            path("M8.6 11.2v5.6M5.8 14h5.6", stroke = a, width = 2.2f)
            circle(19f, 12.4f, 1.4f, fill = a)
            circle(21.6f, 15.6f, 1.4f, fill = s)
        }
        "floating" -> {
            phone()
            path("M11.4 9.6h5.2M11.4 12.6h5.2M11.4 15.6h3.4", stroke = s, width = 1.5f)
            circle(20.2f, 18.6f, 4.6f, fill = a, stroke = if (p.inverted) p.ring else Color.White, width = 1.8f)
        }
        "youtube" -> {
            landscape()
            path("M17.2 11.2v5.6l4.4-2.8z", fill = a, stroke = a, width = 1f)
        }
        "commentary" -> {
            landscape()
            rect(17.6f, 10.4f, 3.6f, 5.6f, 1.8f, fill = a)
            path("M16.2 14.6a3.2 3.2 0 0 0 6.4 0M19.4 17.8v1.4", stroke = s, width = 1.4f)
        }
        "tutorial" -> {
            phone()
            circle(14f, 12.4f, 2f, fill = a)
            circle(14f, 12.4f, 4.4f, stroke = t, width = 1.8f)
            rect(11.6f, 18.4f, 4.8f, 2.2f, 1.1f, fill = s)
        }
        "social" -> {
            rect(7.5f, 2.5f, 13f, 23f, 3f, fill = t)
            path("M12 10.4v7.2l5.6-3.6z", fill = a, stroke = a, width = 1.2f)
            rect(7.5f, 2.5f, 13f, 23f, 3f, stroke = s)
        }
        "chat" -> {
            path("M24 13.2a9.6 9.6 0 0 1-14 8.5L4.4 23.2l1.6-5.2A9.6 9.6 0 1 1 24 13.2z", stroke = s)
            path("M12 9.6v7.2l5.6-3.6z", fill = a, stroke = a, width = 1.2f)
        }
        "long" -> {
            phone()
            rect(10.8f, 7f, 6.4f, 14f, 1.6f, fill = t)
            rect(10.8f, 11f, 6.4f, 10f, 1.6f, fill = a)
        }
        "max" -> {
            phone()
            path("M10.4 11.6l1.8-2.6h3.6l1.8 2.6L14 17.6z", fill = a, stroke = a, width = 1.2f)
            path("M10.6 20.6h6.8", stroke = s, width = 1.6f)
        }
        else -> {
            phone()
            circle(14f, 14f, 3.4f, fill = a)
            circle(14f, 14f, 5.6f, stroke = a, width = 1.4f)
        }
    }
}

internal object DxGlyphs {
    fun gifFormat(accent: Color, soft: Color) = dxIcon("gif_format") {
        rect(9.5f, 3.5f, 14f, 14f, 3f, fill = soft)
        rect(6.5f, 6.5f, 14f, 14f, 3f, fill = Color.White, stroke = DxColors.Ink, width = 1.7f)
        rect(3.5f, 10.5f, 14f, 14f, 3f, fill = accent)
        path("M8.6 14.6v5.8l4.6-2.9z", fill = Color.White)
    }

    fun videoFormat(accent: Color, soft: Color) = dxIcon("video_format") {
        rect(7.5f, 3.5f, 17f, 11f, 3f, fill = soft)
        rect(5.5f, 7.5f, 17f, 11f, 3f, fill = Color.White, stroke = DxColors.Ink, width = 1.7f)
        rect(3.5f, 12.5f, 15f, 11f, 3f, fill = accent)
        path("M18.5 16l4.5-2.6v9.2l-4.5-2.6z", fill = accent)
        path("M9 15.8v4.4l3.6-2.2z", fill = Color.White)
    }

    fun audio(source: AudioSource, accent: Color, soft: Color) = when (source) {
        AudioSource.MIC -> dxIcon("audio_mic", 32f) {
            rect(11.4f, 3.5f, 9.2f, 15f, 4.6f, fill = accent)
            path("M7 15.5a9 9 0 0 0 18 0M16 24.5v4M11.5 28.5h9", stroke = DxColors.Ink, width = 2.2f)
        }
        AudioSource.NONE -> dxIcon("audio_none", 32f) {
            path("M5.5 12h3.8l5.2-4.6v17.2l-5.2-4.6H5.5A1.8 1.8 0 0 1 3.7 18.2v-4.4A1.8 1.8 0 0 1 5.5 12z", fill = DxColors.Field, stroke = DxColors.Ink, width = 2.2f)
            path("M20 12.5l7 7M27 12.5l-7 7", stroke = DxColors.Muted, width = 2.2f)
        }
        AudioSource.BOTH -> dxIcon("audio_both", 32f) {
            path("M4.6 12.4h2.8l4.2-3.7v14.6l-4.2-3.7H4.6A1.5 1.5 0 0 1 3.1 18.1v-4.2A1.5 1.5 0 0 1 4.6 12.4z", fill = soft, stroke = DxColors.Ink, width = 2f)
            path("M14.6 13.2a4.2 4.2 0 0 1 0 5.6", stroke = accent, width = 2f)
            rect(20.2f, 4.5f, 6.6f, 11.6f, 3.3f, fill = accent)
            path("M17.4 12.8a6.1 6.1 0 0 0 12.2 0M23.5 18.9v4.6M20.4 27.5h6.2M23.5 23.5v4", stroke = DxColors.Ink, width = 2f)
        }
        AudioSource.INTERNAL -> dxIcon("audio_internal", 32f) {
            path("M5.5 12h3.8l5.2-4.6v17.2l-5.2-4.6H5.5A1.8 1.8 0 0 1 3.7 18.2v-4.4A1.8 1.8 0 0 1 5.5 12z", fill = soft, stroke = DxColors.Ink, width = 2.2f)
            path("M19.4 12.4a5.2 5.2 0 0 1 0 7.2M23.2 9a10 10 0 0 1 0 14", stroke = accent, width = 2.2f)
        }
    }

    fun recording(accent: Color, soft: Color) = dxIcon("recording") {
        rect(6f, 2f, 16f, 24f, 4f, fill = Color.White, stroke = DxColors.Ink, width = 2f)
        path("M11 5.2h6", stroke = DxColors.Ink, width = 1.8f)
        circle(14f, 15f, 5.6f, stroke = soft, width = 2.6f)
        path("M14 9.4A5.6 5.6 0 1 1 8.4 15", stroke = accent, width = 2.6f)
        circle(14f, 15f, 2.4f, fill = DxColors.Red)
    }

    fun batch(accent: Color, soft: Color) = dxIcon("batch") {
        rect(10f, 2.5f, 15f, 15f, 3.4f, fill = soft)
        rect(6.8f, 5.8f, 15f, 15f, 3.4f, fill = accent)
        rect(3f, 9.5f, 15.5f, 15.5f, 3.4f, fill = Color.White, stroke = DxColors.Ink, width = 2f)
        circle(8.2f, 14.6f, 1.6f, fill = accent)
        path("M5.6 22.2l3.8-3.6 2.4 2.2 2.4-2.6 2.6 3", stroke = DxColors.Ink, width = 1.8f)
    }

    fun fullScreen(accent: Color, soft: Color) = dxIcon("full_screen_v2", 32f) {
        path("M3.5 9.5V6.5a3 3 0 0 1 3-3h3M22.5 3.5h3a3 3 0 0 1 3 3v3M28.5 22.5v3a3 3 0 0 1-3 3h-3M9.5 28.5h-3a3 3 0 0 1-3-3v-3", stroke = accent, width = 2.2f)
        rect(10f, 6.5f, 12f, 19f, 3f, fill = soft, stroke = DxColors.Ink, width = 2.2f)
        rect(14.2f, 11.5f, 5.6f, 4.6f, 1.2f, fill = accent)
    }

    fun singleApp(accent: Color) = dxIcon("single_app_v2", 32f) {
        rect(7f, 2.5f, 18f, 27f, 4f, stroke = DxColors.Ink, width = 2.2f)
        rect(10.6f, 7.2f, 4.4f, 4.4f, 1.3f, stroke = DxColors.Ink, width = 1.6f)
        rect(17f, 7.2f, 4.4f, 4.4f, 1.3f, stroke = DxColors.Ink, width = 1.6f)
        rect(10.6f, 13.6f, 4.4f, 4.4f, 1.3f, stroke = DxColors.Ink, width = 1.6f)
        rect(16.4f, 13f, 5.6f, 5.6f, 1.6f, fill = accent)
        path("M13.6 24.5h4.8", stroke = DxColors.Ink, width = 2.2f)
    }

    fun quickTile(accent: Color) = dxIcon("quick_tile_v2", 32f) {
        rect(3f, 4f, 26f, 24f, 6f, stroke = DxColors.Ink, width = 2.2f)
        rect(7f, 8.2f, 8f, 6f, 3f, stroke = DxColors.Ink, width = 1.6f)
        rect(17f, 8.2f, 8f, 6f, 3f, stroke = DxColors.Ink, width = 1.6f)
        rect(7f, 17.8f, 8f, 6f, 3f, stroke = DxColors.Ink, width = 1.6f)
        rect(16.4f, 17.2f, 9.2f, 7.2f, 3.6f, fill = accent)
        circle(21f, 20.8f, 1.7f, fill = Color.White)
    }

    fun notifications(accent: Color) = dxIcon("notifications_v2", 32f) {
        path("M9 21.5V14a7 7 0 0 1 14 0v7.5l2 2.5H7z", stroke = DxColors.Ink, width = 2.2f)
        path("M13.4 27.2a2.8 2.8 0 0 0 5.2 0", stroke = DxColors.Ink, width = 2.2f)
        circle(23.6f, 8.4f, 4.2f, fill = accent, stroke = Color.White, width = 2f)
    }

    fun overlay(accent: Color) = dxIcon("overlay_v2", 32f) {
        rect(4.5f, 3f, 14f, 26f, 3.6f, stroke = DxColors.Ink, width = 2.2f)
        path("M8.5 9h6M8.5 13h4", stroke = DxColors.Ink, width = 2.2f)
        circle(21.5f, 19.5f, 7.2f, fill = accent, stroke = Color.White, width = 2.2f)
        path("M19.6 17v5M23.4 17v5", stroke = Color.White, width = 2.2f)
    }

    fun popups(accent: Color) = dxIcon("popups", 32f) {
        rect(3f, 8f, 20f, 20f, 3.6f, stroke = DxColors.Ink, width = 2.2f)
        rect(10f, 3.5f, 19f, 14f, 3.2f, fill = Color.White, stroke = accent, width = 2.2f)
        path("M10 6.7a3.2 3.2 0 0 1 3.2-3.2h12.6A3.2 3.2 0 0 1 29 6.7V8H10z", fill = accent)
        path("M14 12.5h8", stroke = DxColors.Ink, width = 2f)
    }

    fun microphone(accent: Color) = dxIcon("microphone_v2", 32f) {
        rect(11.4f, 3.5f, 9.2f, 15f, 4.6f, fill = accent)
        path("M7 15.5a9 9 0 0 0 18 0M16 24.5v4M11.5 28.5h9", stroke = DxColors.Ink, width = 2.2f)
    }
}

internal object DxUiIcons {
    private fun ui(name: String, block: DxIconBuilder.() -> Unit) = dxIcon(name, 24f, block)

    fun history(c: Color) = ui("history") {
        path("M4 12a8 8 0 1 0 2.4-5.7", stroke = c, width = 1.9f)
        path("M4 4v4h4", stroke = c, width = 1.9f)
        path("M12 8v4l3 2", stroke = c, width = 1.9f)
    }

    fun settings(c: Color) = ui("settings") {
        circle(12f, 12f, 3f, stroke = c, width = 1.9f)
        path(
            "M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1" +
                "a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3" +
                "a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9" +
                "a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1" +
                "a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z",
            stroke = c,
            width = 1.9f,
        )
    }

    fun image(c: Color) = ui("image") {
        rect(3f, 4f, 18f, 16f, 3f, stroke = c, width = 2f)
        circle(9f, 10f, 1.6f, stroke = c, width = 2f)
        path("M21 15l-5-5-9 9", stroke = c, width = 2f)
    }

    fun video(c: Color) = ui("video") {
        rect(3f, 6f, 13f, 12f, 2.5f, stroke = c, width = 2f)
        path("M16 10.5l5-3v9l-5-3", stroke = c, width = 2f)
    }

    fun pencil(c: Color) = ui("pencil") {
        path("M16.5 3.5a2.1 2.1 0 0 1 3 3L7 19l-4 1 1-4z", stroke = c, width = 2.4f)
    }

    fun chevronDown(c: Color) = ui("chevron_down") { path("M6 9l6 6 6-6", stroke = c, width = 2.2f) }

    fun back(c: Color) = ui("back") { path("M15 5l-7 7 7 7", stroke = c, width = 2.2f) }

    fun close(c: Color) = ui("close") { path("M6 6l12 12M18 6L6 18", stroke = c, width = 2.2f) }

    fun share(c: Color) = ui("share") {
        path("M12 15V3M7 8l5-5 5 5", stroke = c, width = 2.1f)
        path("M5 13v6a2 2 0 0 0 2 2h10a2 2 0 0 0 2-2v-6", stroke = c, width = 2.1f)
    }

    fun pause(c: Color) = ui("pause") {
        rect(6f, 5f, 4f, 14f, 1.2f, fill = c)
        rect(14f, 5f, 4f, 14f, 1.2f, fill = c)
    }

    fun play(c: Color) = ui("play") { path("M7.5 5.2v13.6l10.6-6.8z", fill = c, stroke = c, width = 1.4f) }

    fun stop(c: Color) = ui("stop") { rect(6f, 6f, 12f, 12f, 2.6f, fill = c) }

    fun check(c: Color) = ui("check") { path("M5 12.5l4.5 4.5L19 7.5", stroke = c, width = 3f) }

    fun record(c: Color) = ui("record") {
        circle(12f, 12f, 8.4f, stroke = c, width = 3f)
        circle(12f, 12f, 3.6f, fill = c)
    }

    fun scissors(c: Color) = ui("scissors") {
        circle(6f, 6f, 3f, stroke = c, width = 2f)
        circle(6f, 18f, 3f, stroke = c, width = 2f)
        path("M20 4L8.1 15.9M14.5 14.5L20 20M8.1 8.1L12 12", stroke = c, width = 2f)
    }

    fun undo(c: Color) = ui("undo") {
        path("M9 14L4 9l5-5", stroke = c, width = 2f)
        path("M4 9h11a5 5 0 0 1 0 10h-3", stroke = c, width = 2f)
    }

    fun removeOne(c: Color) = ui("remove_one") {
        rect(3f, 3f, 18f, 18f, 4f, stroke = c, width = 2f)
        path("M8 12h8", stroke = c, width = 2f)
    }

    fun trash(c: Color) = ui("trash") {
        path("M4 7h16M10 11v6M14 11v6M6 7l1 12a2 2 0 0 0 2 2h6a2 2 0 0 0 2-2l1-12M9 7V4h6v3", stroke = c, width = 2f)
    }

    fun expand(c: Color) = ui("expand") {
        path("M4 9V4h5M20 9V4h-5M4 15v5h5M20 15v5h-5", stroke = c, width = 2.2f)
    }

    fun chevronRight(c: Color) = ui("chevron_right") { path("M9 5l7 7-7 7", stroke = c, width = 2.4f) }

    fun chevronLeft(c: Color) = ui("chevron_left") { path("M15 5l-7 7 7 7", stroke = c, width = 2.4f) }

    fun zipChat(c: Color) = ui("zip_chat") {
        path("M20 11.5a8 8 0 0 1-11.7 7.1L4 20l1.4-4.2A8 8 0 1 1 20 11.5z", stroke = c, width = 2f)
        rect(9f, 8.5f, 6f, 6f, 1.4f, stroke = c, width = 2f)
    }

    fun download(c: Color) = ui("download") {
        path("M12 4v11M7 10l5 5 5-5", stroke = c, width = 2.2f)
        path("M5 19h14", stroke = c, width = 2.2f)
    }

    fun plus(c: Color) = ui("plus") { path("M12 5v14M5 12h14", stroke = c, width = 2.4f) }

    fun minus(c: Color) = ui("minus") { path("M5 12h14", stroke = c, width = 2.4f) }

    fun alert(c: Color) = ui("alert") {
        circle(12f, 12f, 9f, stroke = c, width = 2f)
        path("M12 7.5v5.5", stroke = c, width = 2.2f)
        circle(12f, 16.6f, 1.1f, fill = c)
    }
}

internal fun frameDropIcon(): ImageVector = dxIcon("frame_drop", 40f) {
    path("M5 25a15 15 0 0 1 30 0v2a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3z", fill = Color.White, stroke = DxColors.Ink, width = 2.2f)
    path("M10 25A10 10 0 0 1 30 25", stroke = Color(0xFFF6DFA6), width = 3.4f)
    path("M10 25A10 10 0 0 1 24.54 16.09", stroke = Color(0xFFE9A21C), width = 3.4f)
    path("M20 25L23.6 19.4", stroke = DxColors.Ink, width = 2.4f)
    circle(20f, 25f, 2.4f, fill = DxColors.Ink)
}

internal fun useCaseIcon(key: String, accent: Color, soft: Color): ImageVector? {
    val ink = DxColors.Ink
    return when (key) {
        "eq" -> dxIcon("use_eq", 32f) {
            path("M5 11h22M5 21h22", stroke = ink, width = 2.2f)
            circle(12f, 11f, 3.2f, fill = Color.White, stroke = ink, width = 2.2f)
            circle(20f, 21f, 3.2f, fill = accent, stroke = accent, width = 2.2f)
        }
        "steps" -> dxIcon("use_steps", 32f) {
            path("M4 27h7v-7h7v-7h7V6", stroke = ink, width = 2.2f)
            path("M21.5 9.5L25 6l3.5 3.5", stroke = accent, width = 2.2f)
            circle(7.5f, 23.5f, 2.4f, fill = accent)
        }
        "loop" -> dxIcon("use_loop", 32f) {
            path("M23.5 11.5A9 9 0 1 0 25 17", stroke = ink, width = 2.2f)
            path("M24.5 5.5v6.5H18", stroke = ink, width = 2.2f)
            circle(16f, 16f, 3.6f, fill = accent)
        }
        "bug" -> dxIcon("use_bug", 32f) {
            path("M6 7.5h20a2.5 2.5 0 0 1 2.5 2.5v11a2.5 2.5 0 0 1-2.5 2.5H14l-6 4.5v-4.5H6A2.5 2.5 0 0 1 3.5 21V10A2.5 2.5 0 0 1 6 7.5z", stroke = ink, width = 2.2f)
            path("M16 11.5v5.5", stroke = DxColors.Red, width = 2.6f)
            circle(16f, 20.3f, 1.5f, fill = DxColors.Red)
        }
        "scrollpage" -> dxIcon("use_scroll", 32f) {
            rect(7f, 3.5f, 14f, 25f, 3.5f, stroke = ink, width = 2.2f)
            path("M10.5 9h7M10.5 13.5h7M10.5 18h4.5", stroke = ink, width = 2.2f)
            path("M26 10v13M23.2 20.2l2.8 2.8 2.8-2.8", stroke = accent, width = 2.2f)
        }
        "landscape" -> dxIcon("use_landscape", 32f) {
            rect(3f, 9f, 26f, 15f, 4f, stroke = ink, width = 2.2f)
            path("M9.5 13.5v6M6.5 16.5h6", stroke = accent, width = 2.2f)
            path("M19 13.5l5 3-5 3z", fill = accent, stroke = accent, width = 2.2f)
        }
        "send" -> dxIcon("use_send", 32f) {
            path("M4.5 15.2L27 5.5l-6.2 21.5-5.3-8.5z", fill = soft, stroke = ink, width = 2.2f)
            path("M15.5 18.5L27 5.5", stroke = accent, width = 2.2f)
        }
        "web" -> dxIcon("use_web", 32f) {
            rect(3.5f, 6f, 25f, 20f, 3.5f, stroke = ink, width = 2.2f)
            path("M3.5 11.5h25", stroke = ink, width = 2.2f)
            rect(8f, 15f, 9f, 7f, 1.6f, fill = accent)
            path("M20 16h4.5M20 20h3", stroke = ink, width = 2.2f)
        }
        "pred" -> dxIcon("use_pred", 32f) {
            rect(3f, 8.5f, 19f, 15f, 4f, fill = soft, stroke = ink, width = 2.2f)
            path("M22 13.6l6.6-3.9v12.6L22 18.4z", fill = accent, stroke = accent, width = 2f)
            circle(12.5f, 16f, 3f, fill = accent)
        }
        "youtube" -> dxIcon("use_youtube", 32f) {
            path("M9.5 9h13a6.5 6.5 0 0 1 6.5 6.5v3.3a4.7 4.7 0 0 1-8.4 2.9L19.3 20h-6.6l-1.3 1.7A4.7 4.7 0 0 1 3 18.8v-3.3A6.5 6.5 0 0 1 9.5 9z", stroke = ink, width = 2.2f)
            path("M10 12.4v5.2M7.4 15h5.2", stroke = ink, width = 2.2f)
            path("M19.6 12.3l4.6 2.7-4.6 2.7z", fill = accent, stroke = accent, width = 1.6f)
        }
        "commentary" -> dxIcon("use_commentary", 32f) {
            path("M7.67 4.74h11.18a5.59 5.59 0 0 1 5.59 5.59v2.84a4.04 4.04 0 0 1-7.22 2.49L16.1 14.2h-5.68l-1.12 1.46A4.04 4.04 0 0 1 2.08 13.17v-2.84A5.59 5.59 0 0 1 7.67 4.74z", stroke = ink, width = 2f)
            path("M8.1 7.66v4.47M5.86 9.9h4.47", stroke = ink, width = 2f)
            circle(23.5f, 22.5f, 7.2f, fill = accent, stroke = Color.White, width = 2f)
            rect(21.6f, 16.8f, 3.8f, 6.6f, 1.9f, fill = Color.White)
            path("M19.8 21.6a3.7 3.7 0 0 0 7.4 0M23.5 25.3v1.2", stroke = Color.White, width = 1.7f)
        }
        "tutorial" -> dxIcon("use_tutorial", 32f) {
            rect(5f, 3f, 14f, 26f, 3.6f, stroke = ink, width = 2.2f)
            circle(12f, 14f, 5.4f, fill = soft)
            circle(12f, 14f, 2.6f, fill = accent)
            path("M9.6 24h4.8", stroke = ink, width = 2.2f)
            path("M23 12.2a5 5 0 0 1 0 7.6M26.4 9a9.6 9.6 0 0 1 0 14", stroke = accent, width = 2.2f)
        }
        "social" -> dxIcon("use_social", 32f) {
            rect(8f, 3f, 16f, 26f, 4f, fill = soft, stroke = ink, width = 2.2f)
            path("M13.6 11.6l6 3.9-6 3.9z", fill = accent, stroke = accent, width = 1.8f)
            path("M11.8 24.4h8.4", stroke = Color.White, width = 2.4f)
            path("M11.8 24.4h4.6", stroke = accent, width = 2.4f)
        }
        "chat" -> dxIcon("use_chat", 32f) {
            path("M16 4a12 12 0 1 1-6.1 22.3L4.2 28l1.7-5.6A12 12 0 0 1 16 4z", fill = soft.copy(alpha = 0.45f), stroke = ink, width = 2.2f)
            path("M13.2 11.3l7.2 4.7-7.2 4.7z", fill = accent, stroke = accent, width = 1.8f)
        }
        "error" -> dxIcon("use_error", 32f) {
            rect(3f, 5f, 22f, 17f, 4f, stroke = ink, width = 2.2f)
            path("M7.5 10.5h9M7.5 15h5.5", stroke = ink, width = 2.2f)
            circle(24.5f, 23f, 6.5f, fill = DxColors.Red, stroke = Color.White, width = 1.8f)
            path("M24.5 19.8v3.6", stroke = Color.White, width = 2.3f)
            circle(24.5f, 26.3f, 1.3f, fill = Color.White)
        }
        "long" -> dxIcon("use_long", 32f) {
            path("M8 3.5h16M8 28.5h16", stroke = ink, width = 2.2f)
            path("M10 3.5v3.8c0 3.6 6 5.8 6 8.7s-6 5.1-6 8.7v3.8M22 3.5v3.8c0 3.6-6 5.8-6 8.7s6 5.1 6 8.7v3.8", stroke = ink, width = 2.2f)
            path("M11.6 26.6c0-2.6 4.4-4.4 4.4-6.4 0 2 4.4 3.8 4.4 6.4z", fill = accent)
            path("M12.6 9h6.8c-1.2 1.7-3.4 2.9-3.4 4.1 0-1.2-2.2-2.4-3.4-4.1z", fill = soft)
        }
        "max" -> dxIcon("use_max", 32f) {
            path("M4 11V7.5A3.5 3.5 0 0 1 7.5 4H11M21 4h3.5A3.5 3.5 0 0 1 28 7.5V11M28 21v3.5a3.5 3.5 0 0 1-3.5 3.5H21M11 28H7.5A3.5 3.5 0 0 1 4 24.5V21", stroke = ink, width = 2.2f)
            rect(9.5f, 9.5f, 13f, 13f, 2.6f, fill = accent)
            path("M13 18.5l3-3.5 2 2 1.8-2", stroke = Color.White, width = 1.8f)
        }
        else -> null
    }
}

internal fun stopwatchIcon(accent: Color): ImageVector = dxIcon("stopwatch", 48f) {
    rect(21.3f, 7f, 5.4f, 5f, 1.2f, fill = DxColors.Ink)
    rect(16.5f, 2.4f, 15f, 6f, 3f, fill = DxColors.Red)
    circle(24f, 27f, 15.5f, fill = Color.White, stroke = DxColors.Ink, width = 2.8f)
    path("M24 27L24 14.8A12.2 12.2 0 0 1 33.35 34.84Z", fill = accent)
    path("M37.2 27h-2M24 40.2v-2M10.8 27h2", stroke = DxColors.Ink, width = 1.8f)
    path("M24 27L31.28 33.11", stroke = DxColors.Ink, width = 2.6f)
    circle(24f, 27f, 2.6f, fill = DxColors.Ink)
}
