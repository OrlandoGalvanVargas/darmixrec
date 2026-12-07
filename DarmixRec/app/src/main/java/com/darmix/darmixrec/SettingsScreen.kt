package com.darmix.darmixrec

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.darmix.darmixrec.ui.theme.DxColors
import com.darmix.darmixrec.ui.theme.DxType
import com.darmix.darmixrec.ui.theme.Familjen

private const val ISLA_TEXT = "Arriba al centro, sobre la hora y la batería. Si quitas la barra de estado, no aparece en la grabación."
private const val CIRCULO_TEXT = "Pequeño y movible a cualquier lugar. Su área se rellena para que no aparezca en la grabación."

@Composable
fun SettingsScreen(
    bubbleStyle: BubbleStyle,
    onBubbleStyle: (BubbleStyle) -> Unit,
    allowAppChoice: Boolean,
    onAllowAppChoice: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val accent = GreenAccent
    val version = remember {
        runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: ""
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(DxColors.Canvas)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        DxTopBar("Ajustes", onBack = onClose)

        SettingsSection("Burbuja de control")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BubbleStyleCard(BubbleStyle.ISLA, "Isla superior", bubbleStyle == BubbleStyle.ISLA, { onBubbleStyle(BubbleStyle.ISLA) }, Modifier.weight(1f))
            BubbleStyleCard(BubbleStyle.CIRCULO, "Círculo flotante", bubbleStyle == BubbleStyle.CIRCULO, { onBubbleStyle(BubbleStyle.CIRCULO) }, Modifier.weight(1f))
        }
        Text(
            if (bubbleStyle == BubbleStyle.ISLA) ISLA_TEXT else CIRCULO_TEXT,
            style = DxType.sub.copy(fontSize = 13.sp),
            color = DxColors.Muted,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        if (Build.VERSION.SDK_INT >= 34) {
            SettingsSection("Qué se graba")
            DxCard(Modifier.fillMaxWidth()) {
                Column {
                    OptionRow(
                        icon = remember { DxGlyphs.fullScreen(accent.main, accent.soft) },
                        title = "Pantalla completa",
                        subtitle = "Todo lo visible, incluso ventanas flotantes",
                        selected = !allowAppChoice,
                        onClick = { onAllowAppChoice(false) },
                    )
                    RowDivider()
                    OptionRow(
                        icon = remember { DxGlyphs.singleApp(accent.main) },
                        title = "Elegir al iniciar",
                        subtitle = "Todo o únicamente la app que selecciones",
                        selected = allowAppChoice,
                        onClick = { onAllowAppChoice(true) },
                    )
                }
            }
        }

        SettingsSection("Acceso rápido")
        QuickTileCard()

        SettingsSection("Permisos")
        PermissionsCard(onboarding = false)

        Text(
            if (version.isBlank()) "DarmixRec" else "DarmixRec · versión $version",
            style = DxType.sub.copy(fontSize = 13.sp),
            color = DxColors.Muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 14.dp),
        )
    }
}

private fun tileIcon() = dxIcon("quick_tile") {
    rect(3.5f, 4.5f, 21f, 19f, 5f, stroke = DxColors.Ink)
    rect(7f, 8.5f, 6f, 4f, 2f, fill = DxColors.GreenSoft)
    rect(15f, 8.5f, 6f, 4f, 2f, fill = DxColors.GreenSoft)
    rect(7f, 15f, 6f, 4f, 2f, fill = DxColors.GreenSoft)
    rect(15f, 15f, 6f, 4f, 2f, fill = DxColors.Green)
    circle(18f, 17f, 1.1f, fill = Color.White)
}

@Composable
private fun QuickTileCard() {
    val context = LocalContext.current
    val resumes by RecorderState.activityResumes.collectAsState()
    var enabled by remember { mutableStateOf(QuickRecord.isEnabled(context)) }
    val addedFlow by QuickRecord.tileAdded.collectAsState()
    val added = remember(resumes, addedFlow, enabled) { enabled && QuickRecord.isAdded(context) }
    var requestFailed by remember { mutableStateOf(false) }
    val canRequest = Build.VERSION.SDK_INT >= 33
    DxCard(Modifier.fillMaxWidth()) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Switch) {
                        enabled = !enabled
                        QuickRecord.setEnabled(context, enabled)
                        requestFailed = false
                    }
                    .padding(horizontal = 14.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DxIconTile(remember { tileIcon() }, color = GreenAccent.tint)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Botón en Ajustes rápidos", style = DxType.labelBold, color = DxColors.Ink)
                    Text(
                        if (enabled) "Graba y detén desde el panel de notificaciones" else "Desactivado: no aparece en el panel",
                        style = DxType.sub,
                        color = DxColors.Muted,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                CompositionLocalProvider(LocalDxAccent provides GreenAccent) {
                    DxSwitch(enabled, { value ->
                        enabled = value
                        QuickRecord.setEnabled(context, value)
                        requestFailed = false
                    })
                }
            }
            if (enabled) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(1.dp).background(DxColors.Divider))
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        when {
                            added -> "Ya está en tu panel"
                            canRequest && !requestFailed -> "Agrégalo con un toque"
                            else -> "Abre el panel, toca editar y arrastra DarmixRec"
                        },
                        style = DxType.sub.copy(fontSize = 13.sp),
                        color = DxColors.InkSoft,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    when {
                        added -> DxPill("En el panel", DxColors.GreenTint, DxColors.Green, icon = remember { DxUiIcons.check(DxColors.Green) })
                        canRequest && !requestFailed -> DxSmallButton("Agregar", {
                            requestQuickTile(context) { ok ->
                                if (ok) QuickRecord.setAdded(context, true) else requestFailed = true
                            }
                        }, color = DxColors.Green)
                    }
                }
            }
        }
    }
}

private fun requestQuickTile(context: android.content.Context, onResult: (Boolean) -> Unit) {
    if (Build.VERSION.SDK_INT < 33) {
        onResult(false)
        return
    }
    val main = android.os.Handler(android.os.Looper.getMainLooper())
    try {
        val manager = context.getSystemService(android.app.StatusBarManager::class.java)
        if (manager == null) {
            onResult(false)
            return
        }
        manager.requestAddTileService(
            android.content.ComponentName(context, RecordTileService::class.java),
            "DarmixRec",
            android.graphics.drawable.Icon.createWithResource(context, R.drawable.ic_tile_record),
            { command -> main.post(command) },
        ) { result ->
            val ok = result == android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ||
                result == android.app.StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
            main.post { onResult(ok) }
        }
    } catch (_: Throwable) {
        main.post { onResult(false) }
    }
}

@Composable
private fun SettingsSection(title: String) {
    Text(title, style = DxType.title, color = DxColors.Ink, modifier = Modifier.padding(start = 2.dp, top = 10.dp))
}

@Composable
private fun RowDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(1.dp).background(DxColors.Divider))
}

@Composable
private fun OptionRow(icon: ImageVector, title: String, subtitle: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DxIconTile(icon, color = GreenAccent.tint)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = DxType.labelBold, color = DxColors.Ink)
            Text(subtitle, style = DxType.sub, color = DxColors.Muted, modifier = Modifier.padding(top = 1.dp))
        }
        Spacer(Modifier.width(10.dp))
        DxRadio(selected)
    }
}

@Composable
private fun BubbleStyleCard(style: BubbleStyle, label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val accent = GreenAccent
    DxCard(
        modifier = modifier,
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = if (selected) accent.selected else DxColors.Surface,
        border = if (selected) BorderStroke(2.dp, accent.main) else null,
    ) {
        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (selected) Color(0xFFE6F1EA) else Color(0xFFF7F7F3))
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                BubblePreview(style, Modifier.width(86.dp).aspectRatio(0.62f))
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                DxRadio(selected)
                Spacer(Modifier.width(8.dp))
                Text(label, style = DxType.labelBold, color = DxColors.Ink, maxLines = 1)
            }
        }
    }
}

@Composable
private fun BubblePreview(style: BubbleStyle, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val timeStyle = remember { TextStyle(fontFamily = Familjen, fontWeight = FontWeight.Bold, fontSize = 8.sp, color = Color.White) }
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        val stroke = 2.2.dp.toPx()
        drawRoundRect(DxColors.Field, Offset.Zero, Size(w, h), CornerRadius(w * 0.18f))
        drawRoundRect(DxColors.Ink, Offset(stroke / 2, stroke / 2), Size(w - stroke, h - stroke), CornerRadius(w * 0.18f), style = Stroke(stroke))
        placeholder(w, h)
        if (style == BubbleStyle.ISLA) {
            val pillW = w * 0.58f
            val pillH = h * 0.11f
            val left = (w - pillW) / 2
            val top = h * 0.05f
            drawRoundRect(DxColors.Ink, Offset(left, top), Size(pillW, pillH), CornerRadius(pillH / 2))
            drawCircle(Color(0xFFFF453A), pillH * 0.19f, Offset(left + pillH * 0.55f, top + pillH / 2))
            val layout = measurer.measure("00:04", timeStyle)
            drawText(layout, topLeft = Offset(left + pillW - layout.size.width - pillH * 0.4f, top + (pillH - layout.size.height) / 2))
        } else {
            val r = w * 0.15f
            val c = Offset(w * 0.76f, h * 0.76f)
            drawCircle(DxColors.Ink, r, c)
            drawCircle(Color(0xFF5B605C), r * 0.72f, c, style = Stroke(r * 0.17f))
            drawArc(
                Color(0xFFFF453A), -90f, 110f, false,
                Offset(c.x - r * 0.72f, c.y - r * 0.72f), Size(r * 1.44f, r * 1.44f),
                style = Stroke(r * 0.17f, cap = StrokeCap.Round),
            )
            val sq = r * 0.5f
            drawRoundRect(Color.White, Offset(c.x - sq / 2, c.y - sq / 2), Size(sq, sq), CornerRadius(sq * 0.22f))
        }
    }
}

private fun DrawScope.placeholder(w: Float, h: Float) {
    val pad = w * 0.12f
    val block = Color(0xFFE3E3DC)
    drawRoundRect(block, Offset(pad, h * 0.22f), Size(w - pad * 2, h * 0.2f), CornerRadius(w * 0.07f))
    drawRoundRect(block, Offset(pad, h * 0.48f), Size(w * 0.46f, h * 0.06f), CornerRadius(h * 0.03f))
    drawRoundRect(block, Offset(pad, h * 0.58f), Size(w * 0.6f, h * 0.06f), CornerRadius(h * 0.03f))
    drawRoundRect(block, Offset(pad, h * 0.68f), Size(w * 0.4f, h * 0.06f), CornerRadius(h * 0.03f))
}
