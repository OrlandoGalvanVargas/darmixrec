package com.darmix.darmixrec

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.sp
import com.darmix.darmixrec.ui.theme.DxColors
import com.darmix.darmixrec.ui.theme.DxType
import android.Manifest
import android.graphics.Color as AndroidColor
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class VideoInfo(
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val bytes: Long,
    val codec: String,
    val hasAudio: Boolean,
)

object VideoInfoReader {
    fun read(file: File): VideoInfo? {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(file.absolutePath)
            var width = 0
            var height = 0
            var duration = 0L
            var codec = ""
            var hasAudio = false
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/")) {
                    width = format.getInteger(MediaFormat.KEY_WIDTH)
                    height = format.getInteger(MediaFormat.KEY_HEIGHT)
                    if (format.containsKey(MediaFormat.KEY_DURATION)) duration = format.getLong(MediaFormat.KEY_DURATION) / 1000
                    codec = when (mime) {
                        MediaFormat.MIMETYPE_VIDEO_HEVC -> "H.265"
                        MediaFormat.MIMETYPE_VIDEO_AVC -> "H.264"
                        else -> mime.removePrefix("video/").uppercase()
                    }
                } else if (mime.startsWith("audio/")) {
                    hasAudio = true
                }
            }
            if (width == 0) null else VideoInfo(width, height, duration, file.length(), codec, hasAudio)
        } catch (_: Throwable) {
            null
        } finally {
            extractor.release()
        }
    }
}

private fun videoSizeText(bytes: Long): String =
    if (bytes >= 1024L * 1024 * 1024) {
        String.format(java.util.Locale.getDefault(), "%.1f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    } else {
        formatBytes(bytes)
    }

@Composable
private fun VideoStat(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        DxAutoText(value, DxType.labelBold.copy(fontSize = 15.sp), DxColors.Ink, minSize = 10.sp)
        Text(label, style = DxType.sub, color = DxColors.Muted, maxLines = 1)
    }
}

@Composable
private fun VideoOverlayButton(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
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

@OptIn(UnstableApi::class)
@Composable
fun VideoPreviewDialog(
    file: File,
    note: String?,
    onClose: () -> Unit,
    onDiscarded: () -> Unit,
    fromHistory: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var fullscreen by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf(note) }
    var working by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var handled by remember { mutableStateOf(false) }
    var confirmClose by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    fun requestClose() {
        if (handled || fromHistory) onClose() else confirmClose = true
    }

    val info by produceState<VideoInfo?>(null, file.absolutePath) {
        value = withContext(Dispatchers.IO) { VideoInfoReader.read(file) }
    }

    val visible by RecorderState.activityVisible.collectAsState()
    var autoStarted by remember { mutableStateOf(false) }
    var resumeOnReturn by remember { mutableStateOf(false) }

    val player = remember(file.absolutePath) {
        ExoPlayer.Builder(context)
            .setAudioAttributes(
                androidx.media3.common.AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(Uri.fromFile(file)))
                prepare()
                playWhenReady = false
            }
    }
    DisposableEffect(player) {
        onDispose { player.release() }
    }
    LaunchedEffect(visible, player) {
        if (visible) {
            if (!autoStarted) {
                autoStarted = true
                player.play()
            } else if (resumeOnReturn) {
                player.play()
            }
            resumeOnReturn = false
        } else {
            resumeOnReturn = player.isPlaying
            player.pause()
        }
    }

    fun save() {
        scope.launch {
            working = true
            progress = 0f
            val ok = withContext(Dispatchers.IO) {
                GifExport.saveVideoToGallery(context, file) { percent ->
                    scope.launch { progress = percent / 100f }
                }
            }
            working = false
            progress = null
            if (ok) handled = true
            message = if (ok) "Guardado en Películas/DarmixRec." else "No se pudo guardar el video."
        }
    }

    val storageLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) save() else message = "Sin el permiso de almacenamiento no se puede guardar en la galería."
    }

    Dialog(onDismissRequest = { requestClose() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        CompositionLocalProvider(LocalDxAccent provides BlueAccent) {
            if (fullscreen) {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                this.player = player
                                useController = true
                                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                setBackgroundColor(AndroidColor.BLACK)
                                setShutterBackgroundColor(AndroidColor.BLACK)
                            }
                        },
                        onRelease = { it.player = null },
                        modifier = Modifier.fillMaxSize().safeDrawingPadding(),
                    )
                    VideoOverlayButton(
                        remember { DxUiIcons.close(Color.White) },
                        "Salir de pantalla completa",
                        { fullscreen = false },
                        Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(14.dp),
                    )
                }
            } else {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(DxColors.Canvas)
                        .safeDrawingPadding()
                        .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    DxTopBar(
                        title = "Vista previa",
                        onBack = { requestClose() },
                        backIcon = remember { DxUiIcons.close(DxColors.Ink) },
                        trailing = {
                            DxIconButton(
                                remember { DxUiIcons.trash(DxColors.Red) },
                                "Descartar",
                                { confirmDiscard = true },
                                color = DxColors.RedTint,
                                enabled = !working,
                            )
                        },
                    )

                    DxCard(Modifier.fillMaxWidth()) {
                        val current = info
                        Row(Modifier.fillMaxWidth().padding(vertical = 11.dp, horizontal = 6.dp)) {
                            VideoStat(current?.let { "${it.width} × ${it.height}" } ?: "…", "Tamaño", Modifier.weight(1.3f))
                            VideoStat(current?.let { clockText(it.durationMs) } ?: "…", "Duración", Modifier.weight(1f))
                            VideoStat(current?.let { videoSizeText(it.bytes) } ?: "…", "Peso", Modifier.weight(1f))
                            VideoStat(current?.codec ?: "…", if (current?.hasAudio == true) "Con audio" else "Sin audio", Modifier.weight(1f))
                        }
                    }

                    FrameDropNotice(file)

                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .heightIn(min = 150.dp)
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color.Black),
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    this.player = player
                                    useController = true
                                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                                    setBackgroundColor(AndroidColor.BLACK)
                                    setShutterBackgroundColor(AndroidColor.BLACK)
                                }
                            },
                            onRelease = { it.player = null },
                            modifier = Modifier.fillMaxSize(),
                        )
                        VideoOverlayButton(
                            remember { DxUiIcons.expand(Color.White) },
                            "Pantalla completa",
                            { fullscreen = true },
                            Modifier.align(Alignment.TopEnd).padding(12.dp),
                        )
                    }

                    progress?.let {
                        LinearProgressIndicator(
                            progress = { it },
                            color = DxColors.Blue,
                            trackColor = DxColors.BlueTint,
                            modifier = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)),
                        )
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

                    DxPrimaryButton(
                        text = "Guardar en la galería",
                        onClick = {
                            if (GifExport.needsLegacyStoragePermission(context)) {
                                storageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                            } else {
                                save()
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        color = DxColors.Blue,
                        deep = DxColors.BlueDeep,
                        icon = remember { DxUiIcons.download(Color.White) },
                        enabled = !working,
                    )

                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        DxSecondaryButton(
                            "WhatsApp",
                            onClick = {
                                player.pause()
                                message = GifExport.sendVideoToWhatsApp(context, file)
                                if (message == null) handled = true
                            },
                            modifier = Modifier.weight(1f),
                            icon = remember { DxUiIcons.zipChat(DxColors.Blue) },
                            enabled = !working,
                        )
                        DxSecondaryButton(
                            "WhatsApp (.zip)",
                            onClick = {
                                player.pause()
                                scope.launch {
                                    working = true
                                    message = "Preparando el .zip…"
                                    val zip = withContext(Dispatchers.IO) { runCatching { GifExport.buildZip(context, listOf(file)) } }
                                    working = false
                                    message = zip.fold(
                                        onSuccess = { GifExport.sendToWhatsApp(context, it) },
                                        onFailure = { "No se pudo crear el .zip: ${it.message}" },
                                    )
                                    if (message == null) handled = true
                                }
                            },
                            modifier = Modifier.weight(1f),
                            icon = remember { DxUiIcons.zipChat(DxColors.Blue) },
                            enabled = !working,
                        )
                    }
                    Text(
                        "WhatsApp lo comprime de nuevo; en .zip llega con la calidad original.",
                        style = DxType.sub,
                        color = DxColors.Muted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    DxSecondaryButton(
                        "Compartir con otra app",
                        onClick = {
                            player.pause()
                            GifExport.shareVideo(context, file)
                            handled = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                        icon = remember { DxUiIcons.share(DxColors.Blue) },
                        enabled = !working,
                    )
                }
            }
        }
    }

    if (confirmDiscard) {
        ConfirmDiscardSheet(
            title = "¿Descartar el video?",
            message = "Se eliminará y no podrás recuperarlo.",
            confirmLabel = "Descartar",
            onConfirm = {
                confirmDiscard = false
                player.stop()
                scope.launch {
                    withContext(Dispatchers.IO) { file.delete() }
                    onDiscarded()
                }
            },
            onDismiss = { confirmDiscard = false },
        )
    }

    if (confirmClose) {
        UnsavedSheet(
            title = "El video no se ha guardado",
            message = "Queda en el historial de la app durante ${CaptureHistory.MAX_AGE_DAYS} días.",
            saveLabel = "Guardar en la galería",
            onSave = {
                confirmClose = false
                if (GifExport.needsLegacyStoragePermission(context)) {
                    storageLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                } else {
                    save()
                }
            },
            onDiscard = {
                confirmClose = false
                onClose()
            },
            onDismiss = { confirmClose = false },
        )
    }
}
