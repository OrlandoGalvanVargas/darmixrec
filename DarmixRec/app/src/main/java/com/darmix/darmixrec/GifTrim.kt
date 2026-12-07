package com.darmix.darmixrec

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.darmix.darmixrec.ui.theme.DxColors
import com.darmix.darmixrec.ui.theme.DxType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.IntBuffer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object GifTrimBackup {
    private fun dir(context: Context): File = File(context.cacheDir, "gif_trim_backup").apply { mkdirs() }

    private fun backupOf(context: Context, file: File): File = File(dir(context), file.name)

    fun has(context: Context, file: File): Boolean = backupOf(context, file).exists()

    fun store(context: Context, file: File) {
        val backup = backupOf(context, file)
        if (!backup.exists()) file.copyTo(backup)
    }

    fun restore(context: Context, file: File): Boolean {
        val backup = backupOf(context, file)
        if (!backup.exists()) return false
        val tmp = File(file.parentFile, file.name + ".restore")
        backup.copyTo(tmp, overwrite = true)
        val ok = replace(tmp, file)
        if (ok) backup.delete()
        return ok
    }

    fun clear(context: Context) {
        File(context.cacheDir, "gif_trim_backup").deleteRecursively()
    }

    fun replace(source: File, target: File): Boolean {
        if (source.renameTo(target)) return true
        return try {
            source.copyTo(target, overwrite = true)
            source.delete()
            true
        } catch (_: Throwable) {
            source.delete()
            false
        }
    }
}

private class TrimSession(val index: GifFrameIndex, val renderer: GifFrameRenderer) {
    val lock = Mutex()
}

private fun seconds(cs: Long): String = String.format(Locale.getDefault(), "%.2f s", cs / 100.0)

private fun renderBitmap(session: TrimSession, frame: Int, pixels: IntArray): Bitmap {
    session.renderer.frameAt(frame, pixels)
    val bitmap = Bitmap.createBitmap(session.index.width, session.index.height, Bitmap.Config.ARGB_8888)
    bitmap.copyPixelsFromBuffer(IntBuffer.wrap(pixels))
    return bitmap
}

private const val STRIP_THUMBS = 10
private const val STRIP_THUMB_PX = 120

private fun stripThumbnails(session: TrimSession): List<ImageBitmap> {
    val count = session.index.frames.size
    if (count == 0) return emptyList()
    val n = min(STRIP_THUMBS, count)
    val buffer = IntArray(session.index.width * session.index.height)
    return (0 until n).map { k ->
        val frame = if (n == 1) 0 else k * (count - 1) / (n - 1)
        val full = renderBitmap(session, frame, buffer)
        val longest = max(full.width, full.height)
        val scaled = if (longest > STRIP_THUMB_PX) {
            val ratio = STRIP_THUMB_PX.toFloat() / longest
            Bitmap.createScaledBitmap(full, max(1, (full.width * ratio).roundToInt()), max(1, (full.height * ratio).roundToInt()), true)
        } else {
            full
        }
        if (scaled !== full) full.recycle()
        scaled.asImageBitmap()
    }
}

@Composable
fun GifTrimDialog(file: File, onApplied: (GifTrimResult) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var session by remember { mutableStateOf<TrimSession?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var loadProgress by remember { mutableFloatStateOf(0f) }
    var start by remember { mutableIntStateOf(0) }
    var end by remember { mutableIntStateOf(0) }
    var editingEnd by remember { mutableStateOf(false) }
    var startBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var endBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var thumbs by remember { mutableStateOf<List<ImageBitmap>>(emptyList()) }
    var working by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(file.absolutePath) {
        try {
            val loaded = withContext(Dispatchers.IO) {
                val index = GifFrameIndex.parse(file)
                val renderer = GifFrameRenderer(index)
                renderer.prepare { p -> scope.launch { loadProgress = p } }
                TrimSession(index, renderer)
            }
            start = 0
            end = (loaded.index.frames.size - 1).coerceAtLeast(0)
            session = loaded
        } catch (e: OutOfMemoryError) {
            loadError = "No hay memoria suficiente para preparar este GIF."
        } catch (e: Throwable) {
            loadError = e.message ?: "No se pudo leer el GIF."
        }
    }

    val current = session
    val count = current?.index?.frames?.size ?: 0

    val startPixels = remember(current) { current?.let { IntArray(it.index.width * it.index.height) } }
    val endPixels = remember(current) { current?.let { IntArray(it.index.width * it.index.height) } }

    LaunchedEffect(current) {
        val s = current ?: return@LaunchedEffect
        thumbs = try {
            s.lock.withLock { withContext(Dispatchers.Default) { stripThumbnails(s) } }
        } catch (_: OutOfMemoryError) {
            emptyList()
        }
    }
    LaunchedEffect(current, start) {
        val s = current ?: return@LaunchedEffect
        val buffer = startPixels ?: return@LaunchedEffect
        delay(30)
        startBitmap = s.lock.withLock { withContext(Dispatchers.Default) { renderBitmap(s, start, buffer) } }
    }
    LaunchedEffect(current, end) {
        val s = current ?: return@LaunchedEffect
        val buffer = endPixels ?: return@LaunchedEffect
        delay(30)
        endBitmap = s.lock.withLock { withContext(Dispatchers.Default) { renderBitmap(s, end, buffer) } }
    }

    fun setStart(value: Int) {
        start = value.coerceIn(0, end)
        editingEnd = false
    }

    fun setEnd(value: Int) {
        end = value.coerceIn(start, (count - 1).coerceAtLeast(0))
        editingEnd = true
    }

    fun apply() {
        val s = current ?: return
        working = true
        message = null
        scope.launch {
            val result = s.lock.withLock {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val tmp = File(file.parentFile, file.name + ".trim")
                        val r = GifTrimmer.trim(s.index, s.renderer, start, end, tmp)
                        GifTrimBackup.store(context, file)
                        if (!GifTrimBackup.replace(tmp, file)) error("No se pudo reemplazar el archivo.")
                        r
                    }
                }
            }
            working = false
            result.fold(
                onSuccess = { onApplied(it) },
                onFailure = { message = it.message ?: "No se pudo recortar." },
            )
        }
    }

    Dialog(
        onDismissRequest = { if (!working) onClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnBackPress = !working),
    ) {
        CompositionLocalProvider(LocalDxAccent provides GreenAccent) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(DxColors.Canvas)
                    .safeDrawingPadding()
                    .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                DxTopBar(
                    "Recortar GIF",
                    onBack = { if (!working) onClose() },
                    backIcon = remember { DxUiIcons.close(DxColors.Ink) },
                )

                if (current == null) {
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        val error = loadError
                        if (error != null) {
                            Text(error, style = DxType.body, color = DxColors.Red, textAlign = TextAlign.Center)
                        } else {
                            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                DxIconTile(remember { DxUiIcons.scissors(DxColors.Green) }, size = 56.dp, iconSize = 24.dp)
                                Text("Preparando los cuadros", style = DxType.labelBold, color = DxColors.Ink)
                                LinearProgressIndicator(
                                    progress = { loadProgress },
                                    color = DxColors.Green,
                                    trackColor = DxColors.GreenTint,
                                    modifier = Modifier.fillMaxWidth(0.6f).height(6.dp).clip(RoundedCornerShape(3.dp)),
                                )
                            }
                        }
                    }
                } else {
                    TrimControls(
                        index = current.index,
                        start = start,
                        end = end,
                        count = count,
                        editingEnd = editingEnd,
                        startBitmap = startBitmap,
                        endBitmap = endBitmap,
                        thumbs = thumbs,
                        working = working,
                        message = message,
                        onStart = { setStart(it) },
                        onEnd = { setEnd(it) },
                        onApply = { apply() },
                    )
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.TrimControls(
    index: GifFrameIndex,
    start: Int,
    end: Int,
    count: Int,
    editingEnd: Boolean,
    startBitmap: Bitmap?,
    endBitmap: Bitmap?,
    thumbs: List<ImageBitmap>,
    working: Boolean,
    message: String?,
    onStart: (Int) -> Unit,
    onEnd: (Int) -> Unit,
    onApply: () -> Unit,
) {
    val startCs = index.startsCs[start]
    val endCs = index.startsCs[end + 1]
    val totalCs = index.startsCs[count]

    Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        FramePane(
            title = "Inicio",
            time = seconds(startCs),
            frameNumber = start + 1,
            bitmap = startBitmap,
            active = !editingEnd,
            onPrevious = { onStart(start - 1) },
            onNext = { onStart(start + 1) },
            canPrevious = start > 0 && !working,
            canNext = start < end && !working,
            modifier = Modifier.weight(1f),
        )
        FramePane(
            title = "Final",
            time = seconds(endCs),
            frameNumber = end + 1,
            bitmap = endBitmap,
            active = editingEnd,
            onPrevious = { onEnd(end - 1) },
            onNext = { onEnd(end + 1) },
            canPrevious = end > start && !working,
            canNext = end < count - 1 && !working,
            modifier = Modifier.weight(1f),
        )
    }

    if (count > 1) {
        Column {
            TrimStrip(
                count = count,
                start = start,
                end = end,
                thumbs = thumbs,
                enabled = !working,
                onStart = onStart,
                onEnd = onEnd,
            )
            Row(Modifier.fillMaxWidth().padding(top = 4.dp, start = 2.dp, end = 2.dp)) {
                Text("0.00 s", style = DxType.sub, color = DxColors.Muted, modifier = Modifier.weight(1f))
                Text(seconds(totalCs), style = DxType.sub, color = DxColors.Muted)
            }
        }
    }

    DxCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp, horizontal = 6.dp)) {
            TrimStat("${end - start + 1}", "de $count cuadros", Modifier.weight(1f))
            TrimStat(seconds(endCs - startCs), "de ${seconds(totalCs)}", Modifier.weight(1f))
            TrimStat(formatBytes(GifTrimmer.estimateBytes(index, start, end)), "peso estimado", Modifier.weight(1f))
        }
    }

    Text(
        message ?: "Cada cuadro conserva su imagen y velocidad. Puedes deshacerlo en la vista previa.",
        style = DxType.sub.copy(fontSize = 13.sp),
        color = if (message != null) DxColors.Red else DxColors.Muted,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
    )

    if (working) {
        LinearProgressIndicator(
            color = DxColors.Green,
            trackColor = DxColors.GreenTint,
            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
        )
    }

    DxPrimaryButton(
        text = "Aplicar recorte",
        onClick = onApply,
        modifier = Modifier.fillMaxWidth(),
        color = DxColors.Green,
        deep = DxColors.GreenDeep,
        icon = remember { DxUiIcons.scissors(Color.White) },
        enabled = !working && (start > 0 || end < count - 1),
    )
}

@Composable
private fun TrimStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        DxAutoText(value, DxType.title.copy(fontSize = 17.sp), DxColors.Ink, minSize = 11.sp)
        Text(label, style = DxType.sub, color = DxColors.Muted, maxLines = 1)
    }
}

@Composable
private fun FramePane(
    title: String,
    time: String,
    frameNumber: Int,
    bitmap: Bitmap?,
    active: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    canPrevious: Boolean,
    canNext: Boolean,
    modifier: Modifier = Modifier,
) {
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    DxCard(
        modifier = modifier.fillMaxHeight(),
        border = if (active) BorderStroke(2.dp, DxColors.Green) else null,
    ) {
        Column(Modifier.fillMaxSize().padding(10.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = DxType.labelBold, color = DxColors.Ink, modifier = Modifier.weight(1f))
                Text(time, style = DxType.labelBold.copy(fontSize = 13.sp), color = DxColors.Green)
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(DxColors.Track),
                contentAlignment = Alignment.Center,
            ) {
                if (image != null) {
                    Image(
                        bitmap = image,
                        contentDescription = "$title, $time",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize().padding(6.dp),
                    )
                } else {
                    CircularProgressIndicator(color = DxColors.Green, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                StepButton(remember { DxUiIcons.chevronLeft(DxColors.Ink) }, "Cuadro anterior", canPrevious, onPrevious)
                Text(
                    "Cuadro $frameNumber",
                    style = DxType.sub.copy(fontSize = 13.sp),
                    color = DxColors.InkSoft,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier.weight(1f),
                )
                StepButton(remember { DxUiIcons.chevronRight(DxColors.Ink) }, "Cuadro siguiente", canNext, onNext)
            }
        }
    }
}

@Composable
private fun StepButton(icon: ImageVector, description: String, enabled: Boolean, onClick: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    Box(
        Modifier
            .size(width = 40.dp, height = 36.dp)
            .clip(RoundedCornerShape(11.dp))
            .background(DxColors.Field)
            .clickable(enabled = enabled, role = Role.Button, onClickLabel = description) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .alpha(if (enabled) 1f else 0.35f),
        contentAlignment = Alignment.Center,
    ) {
        Image(icon, contentDescription = description, modifier = Modifier.size(16.dp))
    }
}

@Composable
private fun TrimStrip(
    count: Int,
    start: Int,
    end: Int,
    thumbs: List<ImageBitmap>,
    enabled: Boolean,
    onStart: (Int) -> Unit,
    onEnd: (Int) -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val handleWidth = 14.dp
    val latestStart by rememberUpdatedState(start)
    val latestEnd by rememberUpdatedState(end)
    val latestOnStart by rememberUpdatedState(onStart)
    val latestOnEnd by rememberUpdatedState(onEnd)
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(66.dp)
            .semantics { contentDescription = "Selección de cuadros ${start + 1} a ${end + 1} de $count" },
    ) {
        val handlePx = with(density) { handleWidth.toPx() }
        val widthPx = with(density) { maxWidth.toPx() }
        val trackLeft = handlePx
        val trackWidth = (widthPx - handlePx * 2).coerceAtLeast(1f)

        Row(
            Modifier
                .padding(horizontal = handleWidth, vertical = 4.dp)
                .fillMaxSize()
                .clip(RoundedCornerShape(10.dp))
                .background(DxColors.Track),
        ) {
            thumbs.forEach { thumb ->
                Image(
                    bitmap = thumb,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }

        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(count, enabled, widthPx) {
                    if (!enabled) return@pointerInput
                    var draggingEnd = false
                    fun frameAt(x: Float): Int = (((x - trackLeft) / trackWidth) * count).roundToInt()
                    detectDragGestures(
                        onDragStart = { offset ->
                            val startX = trackLeft + trackWidth * latestStart / count
                            val endX = trackLeft + trackWidth * (latestEnd + 1) / count
                            draggingEnd = abs(offset.x - endX) < abs(offset.x - startX)
                        },
                        onDrag = { change, _ ->
                            change.consume()
                            if (draggingEnd) {
                                val target = (frameAt(change.position.x) - 1).coerceIn(latestStart, count - 1)
                                if (target != latestEnd) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    latestOnEnd(target)
                                }
                            } else {
                                val target = frameAt(change.position.x).coerceIn(0, latestEnd)
                                if (target != latestStart) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    latestOnStart(target)
                                }
                            }
                        },
                    )
                },
        ) {
            val top = 4.dp.toPx()
            val bottom = size.height - 4.dp.toPx()
            val startX = trackLeft + trackWidth * start / count
            val endX = trackLeft + trackWidth * (end + 1) / count
            val dim = DxColors.Canvas.copy(alpha = 0.78f)
            if (startX > trackLeft) drawRect(dim, Offset(trackLeft, top), Size(startX - trackLeft, bottom - top))
            if (endX < trackLeft + trackWidth) drawRect(dim, Offset(endX, top), Size(trackLeft + trackWidth - endX, bottom - top))
            val border = 4.dp.toPx()
            val green = DxColors.Green
            drawRect(green, Offset(startX, 0f), Size(endX - startX, border))
            drawRect(green, Offset(startX, size.height - border), Size(endX - startX, border))
            val radius = CornerRadius(5.dp.toPx())
            drawRoundRect(green, Offset(startX - handlePx, 0f), Size(handlePx, size.height), radius)
            drawRoundRect(green, Offset(endX, 0f), Size(handlePx, size.height), radius)
            val mid = size.height / 2
            val arm = 5.dp.toPx()
            val chevron = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            val leftX = startX - handlePx / 2
            drawPath(
                Path().apply {
                    moveTo(leftX + arm * 0.45f, mid - arm)
                    lineTo(leftX - arm * 0.45f, mid)
                    lineTo(leftX + arm * 0.45f, mid + arm)
                },
                Color.White,
                style = chevron,
            )
            val rightX = endX + handlePx / 2
            drawPath(
                Path().apply {
                    moveTo(rightX - arm * 0.45f, mid - arm)
                    lineTo(rightX + arm * 0.45f, mid)
                    lineTo(rightX - arm * 0.45f, mid + arm)
                },
                Color.White,
                style = chevron,
            )
        }
    }
}
