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

    fun audio(accent: Color) = dxIcon("audio") {
        rect(3.5f, 3.5f, 11f, 21f, 3f, stroke = DxColors.Ink)
        rect(6.6f, 15f, 4.8f, 2.2f, 1.1f, fill = DxColors.Ink)
        path("M7.4 9.4v2.6M9 8v5.4M10.6 9.4v2.6", stroke = accent, width = 1.6f)
        rect(18f, 7f, 5f, 8.6f, 2.5f, fill = accent)
        path("M16.2 13.4a4.3 4.3 0 0 0 8.6 0M20.5 17.8v3", stroke = DxColors.Ink, width = 1.6f)
    }

    fun recording(accent: Color, soft: Color) = dxIcon("recording") {
        rect(7.5f, 2.5f, 13f, 23f, 3.4f, stroke = DxColors.Ink)
        circle(14f, 14f, 4.6f, stroke = soft, width = 2.4f)
        path("M14 9.4a4.6 4.6 0 0 1 4.6 4.6", stroke = accent, width = 2.4f)
        circle(14f, 14f, 1.5f, fill = DxColors.Red)
    }

    fun batch(accent: Color, soft: Color) = dxIcon("batch") {
        rect(2.5f, 8.5f, 9f, 12f, 2.4f, fill = soft)
        rect(9.5f, 6.5f, 9f, 15f, 2.4f, fill = Color.White, stroke = DxColors.Ink, width = 1.7f)
        rect(16.5f, 8.5f, 9f, 12f, 2.4f, fill = accent)
        rect(5f, 23.4f, 18f, 2.2f, 1.1f, fill = DxColors.Ink)
    }

    fun fullScreen(accent: Color, soft: Color) = dxIcon("full_screen") {
        rect(7.5f, 2.5f, 13f, 23f, 3.4f, fill = soft, stroke = DxColors.Ink)
        circle(17f, 9f, 2.6f, fill = accent)
    }

    fun singleApp(accent: Color) = dxIcon("single_app") {
        rect(7.5f, 2.5f, 13f, 23f, 3.4f, stroke = DxColors.Ink)
        rect(10.2f, 8f, 7.6f, 11f, 1.8f, fill = accent)
    }

    fun notifications(accent: Color, soft: Color) = dxIcon("notifications") {
        rect(7.5f, 2.5f, 13f, 23f, 3.4f, stroke = DxColors.Ink)
        rect(9.8f, 6f, 8.4f, 4.6f, 1.6f, fill = accent)
        path("M10.6 14.4h6.8M10.6 17.6h4.6", stroke = soft)
    }

    fun overlay(accent: Color) = dxIcon("overlay") {
        rect(5.5f, 2.5f, 13f, 23f, 3.4f, stroke = DxColors.Ink)
        path("M8.6 8.6h6.8M8.6 11.8h4.4", stroke = DxColors.Ink, width = 1.5f)
        circle(19.6f, 17.6f, 5.4f, fill = accent, stroke = Color.White)
        circle(19.6f, 17.6f, 1.7f, fill = Color.White)
    }

    fun microphone(accent: Color) = dxIcon("microphone") {
        rect(10.2f, 3.5f, 7.6f, 13f, 3.8f, fill = accent)
        path("M6.8 13.4a7.2 7.2 0 0 0 14.4 0M14 20.6v3.6M10.4 24.4h7.2", stroke = DxColors.Ink)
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
