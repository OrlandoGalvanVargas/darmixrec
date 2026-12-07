package com.darmix.darmixrec

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.darmix.darmixrec.ui.theme.DxColors
import com.darmix.darmixrec.ui.theme.DxType
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun UpdateHost(enabled: Boolean) {
    val context = LocalContext.current
    val state by AppUpdates.state.collectAsState()
    val dismissed by AppUpdates.dismissed.collectAsState()
    val resumes by RecorderState.activityResumes.collectAsState()
    LaunchedEffect(Unit) { AppUpdates.refresh(context) }
    if (!enabled || dismissed || state is UpdateState.None) return
    val canInstall = remember(resumes, state) { AppUpdates.canInstall(context) }
    UpdateSheet(
        state = state,
        installed = remember { AppUpdates.installedVersion(context) },
        canInstall = canInstall,
        onDownload = { AppUpdates.startDownload(context) },
        onCancel = { AppUpdates.cancelDownload() },
        onInstall = { context.findActivity()?.let { AppUpdates.install(it) } },
        onOpenSettings = { context.findActivity()?.let { AppUpdates.openInstallSettings(it) } },
        onLater = { AppUpdates.dismissed.value = true },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UpdateSheet(
    state: UpdateState,
    installed: String,
    canInstall: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onInstall: () -> Unit,
    onOpenSettings: () -> Unit,
    onLater: () -> Unit,
) {
    val release = when (state) {
        is UpdateState.Available -> state.release
        is UpdateState.Downloading -> state.release
        is UpdateState.Ready -> state.release
        UpdateState.None -> return
    }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun close() {
        scope.launch { sheetState.hide() }.invokeOnCompletion { onLater() }
    }
    val ready = state is UpdateState.Ready
    ModalBottomSheet(
        onDismissRequest = onLater,
        sheetState = sheetState,
        containerColor = DxColors.Surface,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        dragHandle = { SheetHandle() },
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(60.dp).clip(RoundedCornerShape(18.dp)).background(DxColors.GreenTint),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(remember(ready) { updateIcon(ready) }, contentDescription = null, modifier = Modifier.size(40.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (ready) "Lista para instalar" else "Hay una actualización", style = DxType.heading, color = DxColors.Ink)
                    Text(
                        if (ready) "Descarga completa" else publishedText(release.publishedAt),
                        style = DxType.sub,
                        color = DxColors.Muted,
                        modifier = Modifier.padding(top = 3.dp),
                    )
                }
            }

            VersionCompare(installed, release)

            if (release.notes.isNotEmpty()) ReleaseNotes(release.notes)

            when (state) {
                is UpdateState.Available -> {
                    if (state.failed) {
                        Text(
                            "No se completó la descarga. Revisa tu conexión e intenta de nuevo.",
                            style = DxType.sub,
                            color = DxColors.RedDeep,
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        DxPrimaryButton(
                            text = if (state.failed) "Reintentar" else "Descargar",
                            onClick = onDownload,
                            modifier = Modifier.fillMaxWidth(),
                            color = DxColors.Green,
                            deep = DxColors.GreenDeep,
                            icon = remember { DxUiIcons.download(Color.White) },
                        )
                        DxSecondaryButton("Más tarde", onClick = { close() }, modifier = Modifier.fillMaxWidth(), color = DxColors.Field, height = 52.dp)
                    }
                }
                is UpdateState.Downloading -> {
                    DownloadProgress(state.read, state.total)
                    DxSecondaryButton("Cancelar descarga", onClick = onCancel, modifier = Modifier.fillMaxWidth(), color = DxColors.Field, height = 52.dp)
                }
                is UpdateState.Ready -> {
                    if (!canInstall) InstallPermissionNotice()
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        DxPrimaryButton(
                            text = if (canInstall) "Instalar" else "Abrir ajustes",
                            onClick = if (canInstall) onInstall else onOpenSettings,
                            modifier = Modifier.fillMaxWidth(),
                            color = DxColors.Green,
                            deep = DxColors.GreenDeep,
                            icon = if (canInstall) remember { installIcon() } else null,
                        )
                        DxSecondaryButton("Más tarde", onClick = { close() }, modifier = Modifier.fillMaxWidth(), color = DxColors.Field, height = 52.dp)
                    }
                    if (canInstall) {
                        Text(
                            "Android pedirá confirmar. Tus capturas y ajustes se conservan.",
                            style = DxType.sub,
                            color = DxColors.Muted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                UpdateState.None -> Unit
            }
        }
    }
}

@Composable
private fun VersionCompare(installed: String, release: ReleaseInfo) {
    Row(Modifier.fillMaxWidth().height(82.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(16.dp))
                .background(DxColors.Field)
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Text("Instalada", style = DxType.sub, color = DxColors.Muted)
            DxAutoText(installed, DxType.stat.copy(fontSize = 26.sp), DxColors.InkSoft, minSize = 16.sp)
        }
        Row(
            Modifier
                .weight(1.3f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(16.dp))
                .background(DxColors.GreenTint)
                .border(1.5.dp, DxColors.GreenSoft, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Disponible", style = DxType.sub.copy(fontWeight = FontWeight.SemiBold), color = DxColors.GreenDeep)
                DxAutoText(release.version, DxType.stat.copy(fontSize = 30.sp), DxColors.Green, minSize = 16.sp)
            }
            if (release.size > 0) {
                Text(
                    sizeLabel(release.size),
                    style = DxType.sub.copy(fontWeight = FontWeight.SemiBold),
                    color = DxColors.GreenDeep,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun ReleaseNotes(notes: List<String>) {
    val check = remember { noteCheckIcon() }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xFFF7F7F3))
            .heightIn(max = 260.dp)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("QUÉ CAMBIA", style = DxType.sub.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp), color = DxColors.Muted)
        notes.forEach { note ->
            Row {
                Image(check, contentDescription = null, modifier = Modifier.padding(top = 2.dp).size(16.dp))
                Spacer(Modifier.width(10.dp))
                Text(note, style = DxType.body, color = DxColors.Ink)
            }
        }
    }
}

@Composable
private fun DownloadProgress(read: Long, total: Long) {
    val fraction = if (total > 0) (read.toFloat() / total).coerceIn(0f, 1f) else 0f
    val shown by animateFloatAsState(fraction, tween(220), label = "progress")
    Column(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Descargando", style = DxType.labelBold, color = DxColors.Ink, modifier = Modifier.weight(1f))
            Text(if (total > 0) "${(fraction * 100).toInt()} %" else "…", style = DxType.labelBold, color = DxColors.Green)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(DxColors.Track),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(shown)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(5.dp))
                    .background(DxColors.Green),
            )
        }
        Text(
            if (total > 0) "${sizeLabel(read)} de ${sizeLabel(total)} · puedes seguir usando la app" else "Puedes seguir usando la app",
            style = DxType.sub,
            color = DxColors.Muted,
        )
    }
}

@Composable
private fun InstallPermissionNotice() {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(DxColors.AmberTint)
            .padding(14.dp),
    ) {
        Box(
            Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(DxColors.Surface),
            contentAlignment = Alignment.Center,
        ) {
            Image(remember { shieldIcon() }, contentDescription = null, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text("Falta un permiso", style = DxType.labelBold, color = DxColors.Ink)
            Text(
                "Android requiere autorizar a DarmixRec para instalar apps. Activa la opción y regresa: la instalación sigue sola.",
                style = DxType.sub,
                color = DxColors.InkSoft,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

private fun publishedText(millis: Long): String {
    if (millis <= 0L) return "Versión más reciente en GitHub"
    val locale = Locale.forLanguageTag("es-MX")
    val date = Date(millis)
    val year = Calendar.getInstance().apply { time = date }.get(Calendar.YEAR)
    val current = Calendar.getInstance().get(Calendar.YEAR)
    val pattern = if (year == current) "d 'de' MMMM" else "d 'de' MMMM 'de' yyyy"
    return "Publicada el " + SimpleDateFormat(pattern, locale).format(date)
}

private fun sizeLabel(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 10) String.format(Locale.US, "%.0f MB", mb) else String.format(Locale.US, "%.1f MB", mb)
}

private fun updateIcon(ready: Boolean) = dxIcon(if (ready) "update_ready" else "update_available", 40f) {
    rect(9f, 4f, 19f, 31f, 4.5f, fill = Color.White, stroke = DxColors.Ink, width = 2.2f)
    path("M15.5 9h6", stroke = DxColors.Ink, width = 2.2f)
    circle(28f, 27f, 9f, fill = DxColors.Green, stroke = DxColors.GreenTint, width = 2.5f)
    if (ready) {
        path("M24.2 27.2l2.6 2.6 5-5.2", stroke = Color.White, width = 2.2f)
    } else {
        path("M28 22.5v8.2M24.6 27.4l3.4 3.4 3.4-3.4", stroke = Color.White, width = 2.2f)
    }
}

private fun installIcon() = dxIcon("install_check", 24f) {
    circle(12f, 12f, 10.5f, fill = Color.White)
    path("M7.4 12.3l3.1 3.1 6.1-6.5", stroke = DxColors.Green, width = 2.7f)
}

private fun noteCheckIcon() = dxIcon("note_check", 24f) {
    path("M5 12.5l4.5 4.5L19 7.5", stroke = DxColors.Green, width = 2.6f)
}

private fun shieldIcon() = dxIcon("install_shield", 24f) {
    path("M12 3l7 3v5c0 4.5-3 8.3-7 10-4-1.7-7-5.5-7-10V6z", stroke = Color(0xFFB7801A), width = 2.2f)
    path("M12 8.5v4.5M12 16.2v0.3", stroke = Color(0xFFB7801A), width = 2.2f)
}
