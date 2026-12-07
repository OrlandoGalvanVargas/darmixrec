package com.darmix.darmixrec

import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.os.Build
import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.darmix.darmixrec.ui.theme.DxColors
import com.darmix.darmixrec.ui.theme.DxType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private enum class HistoryFilter(val label: String) { ALL("Todo"), GIF("GIF"), VIDEO("Video") }

private fun historySize(bytes: Long): String =
    if (bytes >= 1024L * 1024 * 1024) {
        String.format(Locale.getDefault(), "%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    } else {
        formatBytes(bytes)
    }

private fun dayLabel(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Hoy"
    today.minusDays(1) -> "Ayer"
    else -> date.format(DateTimeFormatter.ofPattern("d 'de' MMMM", Locale.getDefault()))
}

private fun loadThumb(entry: HistoryEntry, target: Int = 240): ImageBitmap? = try {
    when (entry.kind) {
        CaptureKind.GIF -> {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(entry.file.absolutePath, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= target && bounds.outHeight / (sample * 2) >= target) sample *= 2
            BitmapFactory.decodeFile(entry.file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
        }
        CaptureKind.VIDEO -> {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(entry.file.absolutePath)
                val frame = if (Build.VERSION.SDK_INT >= 27) {
                    retriever.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, target, target)
                } else {
                    retriever.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }
                frame?.asImageBitmap()
            } finally {
                runCatching { retriever.release() }
            }
        }
    }
} catch (_: Throwable) {
    null
}

private sealed interface HistoryRow {
    data class Header(val label: String) : HistoryRow
    data class Item(val entry: HistoryEntry) : HistoryRow
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HistoryScreen(refreshKey: Int, onOpen: (HistoryEntry) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var localRefresh by remember { mutableIntStateOf(0) }
    var filterName by rememberSaveable { mutableStateOf(HistoryFilter.ALL.name) }
    val filter = HistoryFilter.valueOf(filterName)
    var selection by remember { mutableStateOf(emptySet<String>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    val selecting = selection.isNotEmpty()
    val use24h = remember { DateFormat.is24HourFormat(context) }

    val entries by produceState(emptyList<HistoryEntry>(), refreshKey, localRefresh) {
        value = withContext(Dispatchers.IO) { CaptureHistory.entries(context) }
    }
    val visible = entries.filter {
        when (filter) {
            HistoryFilter.ALL -> true
            HistoryFilter.GIF -> it.kind == CaptureKind.GIF
            HistoryFilter.VIDEO -> it.kind == CaptureKind.VIDEO
        }
    }
    val rows = remember(visible) {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        buildList {
            var lastDay: LocalDate? = null
            visible.forEach { entry ->
                val day = Instant.ofEpochMilli(entry.createdMs).atZone(zone).toLocalDate()
                if (day != lastDay) {
                    add(HistoryRow.Header(dayLabel(day, today)))
                    lastDay = day
                }
                add(HistoryRow.Item(entry))
            }
        }
    }
    val totalBytes = entries.sumOf { it.bytes }

    fun toggle(entry: HistoryEntry) {
        selection = if (entry.id in selection) selection - entry.id else selection + entry.id
    }

    CompositionLocalProvider(LocalDxAccent provides GreenAccent) {
        Box(Modifier.fillMaxSize().background(DxColors.Canvas)) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 150.dp),
                modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing),
                contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 12.dp, bottom = if (selecting) 120.dp else 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "top") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (selecting) {
                            DxTopBar(
                                title = if (selection.size == 1) "1 seleccionada" else "${selection.size} seleccionadas",
                                onBack = { selection = emptySet() },
                                backIcon = remember { DxUiIcons.close(DxColors.Ink) },
                            )
                        } else {
                            DxTopBar(
                                title = "Historial",
                                onBack = onClose,
                                trailing = {
                                    if (entries.isNotEmpty()) {
                                        DxIconButton(remember { DxUiIcons.check(DxColors.Ink) }, "Seleccionar", {
                                            selection = setOf(visible.firstOrNull()?.id ?: return@DxIconButton)
                                        })
                                    }
                                },
                            )
                        }
                        DxSegmented(HistoryFilter.entries, filter, { it.label }, { filterName = it.name; selection = emptySet() })
                        RetentionCard(entries.size, totalBytes)
                    }
                }
                if (rows.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                        EmptyHistory(filter)
                    }
                }
                rows.forEach { row ->
                    when (row) {
                        is HistoryRow.Header -> item(span = { GridItemSpan(maxLineSpan) }, key = "h_${row.label}") {
                            Text(row.label, style = DxType.title, color = DxColors.Ink, modifier = Modifier.padding(start = 2.dp, top = 6.dp))
                        }
                        is HistoryRow.Item -> item(key = row.entry.id) {
                            HistoryTile(
                                entry = row.entry,
                                use24h = use24h,
                                selecting = selecting,
                                selected = row.entry.id in selection,
                                onClick = {
                                    if (selecting) toggle(row.entry) else onOpen(row.entry)
                                },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    toggle(row.entry)
                                },
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = selecting,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter),
            ) {
                Surface(
                    color = DxColors.Surface,
                    shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                    shadowElevation = 14.dp,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        DxSecondaryButton(
                            "Compartir",
                            onClick = {
                                val files = entries.filter { it.id in selection }.map { it.file }.filter { it.exists() }
                                CaptureHistory.share(context, files)
                            },
                            modifier = Modifier.weight(1f),
                            icon = remember { DxUiIcons.share(DxColors.Green) },
                            color = DxColors.Field,
                            height = 56.dp,
                        )
                        DxPrimaryButton(
                            text = "Eliminar",
                            onClick = { confirmDelete = true },
                            modifier = Modifier.weight(1f),
                            icon = remember { DxUiIcons.trash(Color.White) },
                        )
                    }
                }
            }
        }

        if (confirmDelete) {
            val count = selection.size
            ConfirmDiscardSheet(
                title = if (count == 1) "¿Eliminar 1 captura?" else "¿Eliminar $count capturas?",
                message = "Se borrarán del historial. Las que guardaste en la galería no se ven afectadas.",
                confirmLabel = "Eliminar",
                onConfirm = {
                    confirmDelete = false
                    val ids = selection
                    selection = emptySet()
                    scope.launch {
                        withContext(Dispatchers.IO) { CaptureHistory.delete(context, ids) }
                        localRefresh++
                    }
                },
                onDismiss = { confirmDelete = false },
            )
        }
    }
}

private fun historyIcon() = dxIcon("history_retention") {
    rect(7.5f, 3f, 15f, 12.5f, 3f, fill = DxColors.GreenSoft)
    rect(4f, 6.5f, 15f, 12.5f, 3f, fill = Color.White, stroke = DxColors.Ink, width = 1.7f)
    path("M5.6 17.4l4-3.8 2.8 2.6 1.8-1.6 3.4 2.8", stroke = DxColors.Green, width = 1.6f)
    circle(14.8f, 10.4f, 1.4f, fill = DxColors.Amber)
    circle(20f, 20f, 6f, fill = DxColors.Green, stroke = Color.White)
    path("M20 17.2V20l1.9 1.2", stroke = Color.White, width = 1.6f)
}

@Composable
private fun RetentionCard(count: Int, totalBytes: Long) {
    DxCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            DxIconTile(remember { historyIcon() }, iconSize = 34.dp, color = DxColors.GreenTint)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    "Se guardan las últimas ${CaptureHistory.MAX_ENTRIES} por ${CaptureHistory.MAX_AGE_DAYS} días",
                    style = DxType.labelBold.copy(fontSize = 13.5.sp),
                    color = DxColors.Ink,
                )
                Text(
                    "${if (count == 1) "1 captura" else "$count capturas"} · ${historySize(totalBytes)} dentro de la app",
                    style = DxType.sub,
                    color = DxColors.Muted,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
        }
    }
}

@Composable
private fun EmptyHistory(filter: HistoryFilter) {
    Column(
        Modifier.fillMaxWidth().padding(vertical = 48.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DxIconTile(remember { historyIcon() }, size = 64.dp, iconSize = 44.dp, color = DxColors.GreenTint)
        Text(
            when (filter) {
                HistoryFilter.ALL -> "Aún no hay capturas"
                HistoryFilter.GIF -> "Aún no hay GIF"
                HistoryFilter.VIDEO -> "Aún no hay videos"
            },
            style = DxType.title.copy(fontSize = 17.sp),
            color = DxColors.Ink,
            modifier = Modifier.padding(top = 16.dp),
        )
        Text(
            "Lo que grabes aparecerá aquí durante ${CaptureHistory.MAX_AGE_DAYS} días.",
            style = DxType.body,
            color = DxColors.Muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HistoryTile(
    entry: HistoryEntry,
    use24h: Boolean,
    selecting: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val thumb by produceState<ImageBitmap?>(null, entry.file.absolutePath, entry.bytes) {
        value = withContext(Dispatchers.IO) { loadThumb(entry) }
    }
    val kindColor = if (entry.kind == CaptureKind.GIF) DxColors.Green else DxColors.Blue
    val shape = RoundedCornerShape(16.dp)
    val time = remember(entry.createdMs, use24h) {
        Instant.ofEpochMilli(entry.createdMs).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern(if (use24h) "HH:mm" else "h:mm a", Locale.getDefault()))
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.84f)
                .then(if (selected) Modifier.border(BorderStroke(3.dp, DxColors.Green), shape) else Modifier)
                .clip(shape)
                .background(if (entry.kind == CaptureKind.GIF) DxColors.GreenTint else Color(0xFF1C2430))
                .combinedClickable(role = Role.Button, onClick = onClick, onLongClick = onLongClick),
        ) {
            val image = thumb
            if (image != null) {
                Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(kindColor)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(if (entry.kind == CaptureKind.GIF) "GIF" else "Video", style = DxType.buttonSmall.copy(fontSize = 11.sp), color = Color.White)
            }
            if (entry.durationMs > 0) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(8.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xB8141815))
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                ) {
                    Text(clockText(entry.durationMs), style = DxType.buttonSmall.copy(fontSize = 11.5.sp), color = Color.White)
                }
            }
            if (selecting) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(if (selected) DxColors.Green else Color(0x40141815))
                        .border(2.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) Image(remember { DxUiIcons.check(Color.White) }, contentDescription = null, modifier = Modifier.size(13.dp))
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(time, style = DxType.labelBold.copy(fontSize = 13.sp), color = DxColors.Ink, modifier = Modifier.weight(1f), maxLines = 1)
            if (entry.saved) {
                Image(remember { DxUiIcons.check(DxColors.Green) }, contentDescription = null, modifier = Modifier.size(12.dp))
                Spacer(Modifier.width(4.dp))
                Text("En galería", style = DxType.labelBold.copy(fontSize = 12.sp), color = DxColors.Green, maxLines = 1)
            } else {
                Text(historySize(entry.bytes), style = DxType.sub, color = DxColors.Muted, maxLines = 1)
            }
        }
    }
}
