package com.darmix.darmixrec

import android.Manifest
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.Animatable
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.ImageView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.darmix.darmixrec.ui.theme.DxColors
import com.darmix.darmixrec.ui.theme.DxType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.util.Locale

data class GifInfo(val width: Int, val height: Int, val frames: Int, val durationMs: Long, val bytes: Long)

object GifInfoReader {
    fun read(file: File): GifInfo? = try {
        DataInputStream(BufferedInputStream(FileInputStream(file), 64 * 1024)).use { input ->
            val header = ByteArray(6)
            input.readFully(header)
            if (String(header, Charsets.US_ASCII) !in setOf("GIF87a", "GIF89a")) return null
            val width = readShort(input)
            val height = readShort(input)
            val packed = input.readUnsignedByte()
            input.skipFully(2)
            if (packed and 0x80 != 0) input.skipFully(3 * (1 shl ((packed and 7) + 1)))
            var frames = 0
            var durationCs = 0L
            var pendingDelay = 0
            loop@ while (true) {
                when (input.readUnsignedByte()) {
                    0x21 -> {
                        val label = input.readUnsignedByte()
                        if (label == 0xF9) {
                            val size = input.readUnsignedByte()
                            input.skipFully(1)
                            pendingDelay = readShort(input)
                            input.skipFully(size - 3)
                            skipSubBlocks(input)
                        } else {
                            skipSubBlocks(input)
                        }
                    }
                    0x2C -> {
                        input.skipFully(8)
                        val imagePacked = input.readUnsignedByte()
                        if (imagePacked and 0x80 != 0) input.skipFully(3 * (1 shl ((imagePacked and 7) + 1)))
                        input.skipFully(1)
                        skipSubBlocks(input)
                        frames++
                        durationCs += if (pendingDelay > 0) pendingDelay else 10
                        pendingDelay = 0
                    }
                    0x3B -> break@loop
                    else -> break@loop
                }
            }
            GifInfo(width, height, frames, durationCs * 10, file.length())
        }
    } catch (_: EOFException) {
        null
    } catch (_: Throwable) {
        null
    }

    private fun readShort(input: DataInputStream): Int {
        val lo = input.readUnsignedByte()
        val hi = input.readUnsignedByte()
        return lo or (hi shl 8)
    }

    private fun skipSubBlocks(input: DataInputStream) {
        while (true) {
            val size = input.readUnsignedByte()
            if (size == 0) return
            input.skipFully(size)
        }
    }

    private fun DataInputStream.skipFully(count: Int) {
        var left = count
        while (left > 0) {
            val skipped = skipBytes(left)
            if (skipped <= 0) {
                readUnsignedByte()
                left--
            } else {
                left -= skipped
            }
        }
    }
}

fun formatBytes(bytes: Long): String =
    if (bytes < 1024 * 1024) {
        "${(bytes + 512) / 1024} KB"
    } else {
        String.format(Locale.getDefault(), "%.1f MB", bytes / (1024.0 * 1024.0))
    }

private fun loadGifDrawable(context: Context, file: File): Drawable? = try {
    if (Build.VERSION.SDK_INT >= 28) {
        ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)).also {
            if (it is AnimatedImageDrawable) it.repeatCount = AnimatedImageDrawable.REPEAT_INFINITE
        }
    } else {
        BitmapFactory.decodeFile(file.absolutePath)?.let { BitmapDrawable(context.resources, it) }
    }
} catch (_: Throwable) {
    null
}

@Composable
fun GifPlayer(file: File, playing: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val drawable by produceState<Drawable?>(null, file.absolutePath, file.lastModified()) {
        value = withContext(Dispatchers.IO) { loadGifDrawable(context, file) }
    }
    val loaded = drawable
    if (loaded == null) {
        Box(modifier, contentAlignment = Alignment.Center) {
            CircularProgressIndicator(color = DxColors.Green, strokeWidth = 3.dp, modifier = Modifier.size(30.dp))
        }
        return
    }
    AndroidView(
        factory = { ctx ->
            ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        },
        update = { view ->
            if (view.drawable !== loaded) view.setImageDrawable(loaded)
            val animatable = loaded as? Animatable
            if (animatable != null) {
                if (playing && !animatable.isRunning) animatable.start()
                if (!playing && animatable.isRunning) animatable.stop()
            }
        },
        onRelease = { view ->
            (view.drawable as? Animatable)?.stop()
            view.setImageDrawable(null)
        },
        modifier = modifier,
    )
}

@Composable
private fun OverlayButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xC71C211E))
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Image(icon, contentDescription = description, modifier = Modifier.size(18.dp))
    }
}

@Composable
fun FullscreenGifViewer(file: File, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            GifPlayer(
                file,
                playing = true,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 5f)
                            offset = if (scale <= 1f) Offset.Zero else offset + pan
                        }
                    }
                    .pointerInput(Unit) {
                        detectTapGestures(onDoubleTap = {
                            if (scale > 1f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                scale = 2.5f
                            }
                        })
                    },
            )
            OverlayButton(
                remember { DxUiIcons.close(Color.White) },
                "Cerrar",
                onClose,
                Modifier
                    .align(Alignment.TopEnd)
                    .safeDrawingPadding()
                    .padding(14.dp),
            )
            Text(
                "Pellizca para ampliar · doble toque para acercar o restablecer",
                color = Color.White.copy(alpha = 0.72f),
                style = DxType.sub.copy(fontSize = 13.sp),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .safeDrawingPadding()
                    .padding(18.dp),
            )
        }
    }
}

private fun decodeGifThumb(file: File, target: Int = 160): ImageBitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= target && bounds.outHeight / (sample * 2) >= target) sample *= 2
    BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
} catch (_: Throwable) {
    null
}

@Composable
private fun GifThumb(file: File, version: Int, selected: Boolean, onClick: () -> Unit) {
    val thumb by produceState<ImageBitmap?>(null, file.absolutePath, file.lastModified(), version) {
        value = withContext(Dispatchers.IO) { decodeGifThumb(file) }
    }
    val shape = RoundedCornerShape(12.dp)
    Box(
        Modifier
            .size(width = 48.dp, height = 62.dp)
            .then(if (selected) Modifier.border(BorderStroke(2.5.dp, DxColors.Green), shape) else Modifier)
            .padding(if (selected) 3.dp else 0.dp)
            .clip(RoundedCornerShape(if (selected) 9.dp else 12.dp))
            .background(DxColors.Track)
            .clickable(role = Role.Button, onClick = onClick)
            .alpha(if (selected) 1f else 0.8f),
        contentAlignment = Alignment.Center,
    ) {
        val image = thumb
        if (image != null) {
            Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun GifStatsCard(info: GifInfo?) {
    DxCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(vertical = 11.dp, horizontal = 6.dp)) {
            PreviewStat(info?.let { "${it.width} × ${it.height}" } ?: "…", "Tamaño", Modifier.weight(1.25f))
            PreviewStat(info?.let { String.format(Locale.getDefault(), "%.1f s", it.durationMs / 1000.0) } ?: "…", "Duración", Modifier.weight(1f))
            PreviewStat(info?.frames?.toString() ?: "…", "Cuadros", Modifier.weight(1f))
            PreviewStat(info?.let { formatBytes(it.bytes) } ?: "…", "Peso", Modifier.weight(1f))
        }
    }
}

@Composable
private fun PreviewStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        DxAutoText(value, DxType.labelBold.copy(fontSize = 15.sp), DxColors.Ink, minSize = 10.sp)
        Text(label, style = DxType.sub, color = DxColors.Muted, maxLines = 1)
    }
}

@Composable
private fun ToolChip(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .height(42.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(DxColors.Track)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.4f)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Image(icon, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = DxType.labelBold.copy(fontSize = 14.sp), color = DxColors.Ink, maxLines = 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GifPreviewDialog(
    files: List<File>,
    batchMode: Boolean,
    canAddMore: Boolean,
    onRecordAnother: () -> Unit,
    onFilesChanged: () -> Unit,
    onClose: () -> Unit,
    fromHistory: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = (files.size - 1).coerceAtLeast(0)) { files.size }
    var playing by remember { mutableStateOf(true) }
    val visible by RecorderState.activityVisible.collectAsState()
    var fullscreen by remember { mutableStateOf<File?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    var handled by remember { mutableStateOf(false) }
    var confirmClose by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var trimTarget by remember { mutableStateOf<File?>(null) }
    var version by remember { mutableIntStateOf(0) }

    DisposableEffect(Unit) {
        onDispose { GifTrimBackup.clear(context) }
    }

    fun requestClose() {
        if (handled || fromHistory) onClose() else confirmClose = true
    }

    val infos by produceState<Map<String, GifInfo>>(emptyMap(), files, version) {
        value = withContext(Dispatchers.IO) {
            files.mapNotNull { f -> GifInfoReader.read(f)?.let { f.absolutePath to it } }.toMap()
        }
    }

    val currentFile = files.getOrNull(pagerState.currentPage.coerceIn(0, (files.size - 1).coerceAtLeast(0)))
    val many = files.size > 1

    fun save(list: List<File>) {
        scope.launch {
            working = true
            val saved = withContext(Dispatchers.IO) { GifExport.saveAllToGallery(context, list) }
            working = false
            if (saved == list.size) handled = true
            message = when {
                saved == list.size && list.size == 1 -> "Guardado en Imágenes/DarmixRec."
                saved == list.size -> "Se guardaron los ${list.size} GIF en Imágenes/DarmixRec."
                else -> "Se guardaron $saved de ${list.size} GIF."
            }
        }
    }

    val storageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) save(files) else message = "Sin el permiso de almacenamiento no se puede guardar en la galería."
    }

    fun startSave() {
        if (GifExport.needsLegacyStoragePermission(context)) {
            storageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            save(files)
        }
    }

    Dialog(
        onDismissRequest = { requestClose() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        CompositionLocalProvider(LocalDxAccent provides GreenAccent) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(DxColors.Canvas)
                    .safeDrawingPadding()
                    .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                DxTopBar(
                    title = if (many) "Conjunto · ${pagerState.currentPage + 1} de ${files.size}" else "Vista previa",
                    onBack = { requestClose() },
                    backIcon = remember { DxUiIcons.close(DxColors.Ink) },
                    trailing = {
                        DxIconButton(
                            remember { DxUiIcons.trash(DxColors.Red) },
                            if (many) "Descartar el conjunto" else "Descartar",
                            { confirmDiscard = true },
                            color = DxColors.RedTint,
                            enabled = !working,
                        )
                    },
                )

                GifStatsCard(currentFile?.let { infos[it.absolutePath] })
                FrameDropNotice(currentFile)

                Box(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .heightIn(min = 150.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(DxColors.Track),
                ) {
                    HorizontalPager(state = pagerState, modifier = Modifier.fillMaxSize()) { page ->
                        val file = files[page]
                        Box(Modifier.fillMaxSize().padding(12.dp)) {
                            GifPlayer(
                                file,
                                playing = visible && playing && page == pagerState.currentPage && fullscreen == null && trimTarget == null,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Box(
                                Modifier
                                    .fillMaxSize()
                                    .clickable(role = Role.Button, onClickLabel = "Pantalla completa") { fullscreen = file },
                            )
                        }
                    }
                    OverlayButton(
                        remember(playing) { if (playing) DxUiIcons.pause(Color.White) else DxUiIcons.play(Color.White) },
                        if (playing) "Pausar" else "Reproducir",
                        { playing = !playing },
                        Modifier.align(Alignment.BottomStart).padding(12.dp),
                    )
                    OverlayButton(
                        remember { DxUiIcons.expand(Color.White) },
                        "Pantalla completa",
                        { fullscreen = currentFile },
                        Modifier.align(Alignment.BottomEnd).padding(12.dp),
                    )
                }

                if (batchMode) {
                    val totalBytes = remember(files, version) { files.sumOf { it.length() } }
                    DxCard(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                itemsIndexed(files, key = { _, f -> f.absolutePath }) { index, file ->
                                    GifThumb(file, version, index == pagerState.currentPage) {
                                        scope.launch { pagerState.animateScrollToPage(index) }
                                    }
                                }
                                if (canAddMore) {
                                    item(key = "add") {
                                        Box(
                                            Modifier
                                                .size(width = 48.dp, height = 62.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(DxColors.GreenTint)
                                                .clickable(enabled = !working, role = Role.Button, onClickLabel = "Grabar otro", onClick = onRecordAnother),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Image(remember { DxUiIcons.plus(DxColors.Green) }, contentDescription = "Grabar otro", modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                Text("${files.size} GIF", style = DxType.labelBold, color = DxColors.Ink)
                                Text(formatBytes(totalBytes), style = DxType.sub, color = DxColors.Muted)
                            }
                        }
                    }
                }

                val canUndo = version >= 0 && currentFile != null && GifTrimBackup.has(context, currentFile)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ToolChip(remember { DxUiIcons.scissors(DxColors.Ink) }, "Recortar", currentFile != null && !working) {
                        trimTarget = currentFile
                    }
                    if (canUndo) {
                        ToolChip(remember { DxUiIcons.undo(DxColors.Ink) }, "Deshacer recorte", !working) {
                            val target = currentFile ?: return@ToolChip
                            scope.launch {
                                working = true
                                val ok = withContext(Dispatchers.IO) {
                                    GifTrimBackup.restore(context, target).also { if (it) CaptureHistory.sync(context, target) }
                                }
                                working = false
                                handled = false
                                version++
                                onFilesChanged()
                                message = if (ok) "Se restauró el GIF original." else "No se pudo deshacer el recorte."
                            }
                        }
                    }
                    if (batchMode && many) {
                        ToolChip(remember { DxUiIcons.removeOne(DxColors.Ink) }, "Quitar este", !working) {
                            val target = currentFile ?: return@ToolChip
                            scope.launch {
                                withContext(Dispatchers.IO) { target.delete() }
                                message = null
                                onFilesChanged()
                                if (files.size <= 1) onClose()
                            }
                        }
                    }
                }

                message?.let {
                    Text(
                        it,
                        style = DxType.sub.copy(fontSize = 13.sp),
                        color = DxColors.InkSoft,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                    )
                }

                if (working) {
                    LinearProgressIndicator(
                        color = DxColors.Green,
                        trackColor = DxColors.GreenTint,
                        modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                    )
                }

                DxPrimaryButton(
                    text = if (many) "Guardar los ${files.size} en la galería" else "Guardar en la galería",
                    onClick = { startSave() },
                    modifier = Modifier.fillMaxWidth(),
                    color = DxColors.Green,
                    deep = DxColors.GreenDeep,
                    icon = remember { DxUiIcons.download(Color.White) },
                    enabled = !working && files.isNotEmpty(),
                )

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DxSecondaryButton(
                        "WhatsApp (.zip)",
                        onClick = {
                            scope.launch {
                                working = true
                                val zip = withContext(Dispatchers.IO) { runCatching { GifExport.buildZip(context, files) } }
                                working = false
                                message = zip.fold(
                                    onSuccess = { GifExport.sendToWhatsApp(context, it) },
                                    onFailure = { "No se pudo crear el .zip: ${it.message}" },
                                )
                                if (message == null) handled = true
                            }
                        },
                        modifier = Modifier.weight(1f),
                        icon = remember { DxUiIcons.zipChat(DxColors.Green) },
                        enabled = !working && files.isNotEmpty(),
                    )
                    DxSecondaryButton(
                        "Compartir",
                        onClick = {
                            GifExport.shareGeneric(context, files)
                            handled = true
                        },
                        modifier = Modifier.weight(1f),
                        icon = remember { DxUiIcons.share(DxColors.Green) },
                        enabled = !working && files.isNotEmpty(),
                    )
                }
            }
        }
    }

    fullscreen?.let { file -> FullscreenGifViewer(file) { fullscreen = null } }

    trimTarget?.let { target ->
        GifTrimDialog(
            file = target,
            onApplied = { result ->
                trimTarget = null
                handled = false
                scope.launch(Dispatchers.IO) { CaptureHistory.sync(context, target) }
                version++
                onFilesChanged()
                message = "Recortado: ${result.frames} cuadros, " +
                    String.format(Locale.getDefault(), "%.2f s", result.durationMs / 1000.0) +
                    ", ${formatBytes(result.bytes)}." +
                    if (result.firstFrameExact) "" else " El primer cuadro tenía demasiados colores y se ajustó con una reducción mínima."
            },
            onClose = { trimTarget = null },
        )
    }

    if (confirmDiscard) {
        ConfirmDiscardSheet(
            title = if (many) "¿Descartar el conjunto?" else "¿Descartar el GIF?",
            message = if (many) "Se eliminarán los ${files.size} GIF y no podrás recuperarlos." else "Se eliminará y no podrás recuperarlo.",
            confirmLabel = if (many) "Descartar todo" else "Descartar",
            onConfirm = {
                confirmDiscard = false
                scope.launch {
                    withContext(Dispatchers.IO) { files.forEach { it.delete() } }
                    onFilesChanged()
                    onClose()
                }
            },
            onDismiss = { confirmDiscard = false },
        )
    }

    if (confirmClose) {
        UnsavedSheet(
            title = if (many) "Los GIF no se han guardado" else "El GIF no se ha guardado",
            message = if (many) {
                "Cada GIF queda en el historial de la app durante ${CaptureHistory.MAX_AGE_DAYS} días."
            } else {
                "Queda en el historial de la app durante ${CaptureHistory.MAX_AGE_DAYS} días."
            },
            saveLabel = if (many) "Guardar los ${files.size} en la galería" else "Guardar en la galería",
            onSave = {
                confirmClose = false
                startSave()
            },
            onDiscard = {
                confirmClose = false
                onClose()
            },
            onDismiss = { confirmClose = false },
        )
    }
}
