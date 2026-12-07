package com.darmix.darmixrec

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.darmix.darmixrec.ui.theme.DxColors
import com.darmix.darmixrec.ui.theme.DxType
import kotlinx.coroutines.launch
import kotlin.math.abs

private val WheelRow = 46.dp
private const val WHEEL_ROWS = 5

@Composable
private fun DxWheel(
    range: IntRange,
    value: Int,
    onValue: (Int) -> Unit,
    caption: String,
    modifier: Modifier = Modifier,
    format: (Int) -> String = { if (it < 10) "0$it" else "$it" },
) {
    val accent = LocalDxAccent.current
    val haptic = LocalHapticFeedback.current
    val count = range.last - range.first + 1
    val state = rememberLazyListState(initialFirstVisibleItemIndex = (value - range.first).coerceIn(0, count - 1))
    val fling = rememberSnapFlingBehavior(lazyListState = state)
    val centered by remember(state) {
        derivedStateOf {
            val info = state.layoutInfo
            val middle = (info.viewportStartOffset + info.viewportEndOffset) / 2
            info.visibleItemsInfo.minByOrNull { abs(it.offset + it.size / 2 - middle) }?.index ?: state.firstVisibleItemIndex
        }
    }
    LaunchedEffect(centered) {
        val picked = (range.first + centered).coerceIn(range.first, range.last)
        if (picked != value) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onValue(picked)
        }
    }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(WheelRow * WHEEL_ROWS)
                .semantics { contentDescription = "$caption: ${format(value)}" },
        ) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth()
                    .height(WheelRow)
                    .clip(RoundedCornerShape(15.dp))
                    .background(DxColors.Surface),
            )
            LazyColumn(
                state = state,
                flingBehavior = fling,
                contentPadding = PaddingValues(vertical = WheelRow * (WHEEL_ROWS / 2)),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxSize(),
            ) {
                items(count) { index ->
                    val distance = abs(index - centered)
                    val selected = distance == 0
                    Box(
                        Modifier
                            .height(WheelRow)
                            .fillMaxWidth()
                            .graphicsLayer {
                                alpha = when (distance) {
                                    0 -> 1f
                                    1 -> 0.5f
                                    else -> 0.22f
                                }
                                val scale = if (selected) 1f else 0.82f
                                scaleX = scale
                                scaleY = scale
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            format(range.first + index),
                            style = DxType.stat.copy(fontSize = 28.sp),
                            color = if (selected) accent.main else DxColors.InkSoft,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        Text(caption, style = DxType.sub.copy(fontSize = 12.sp), color = DxColors.Muted, modifier = Modifier.padding(top = 8.dp))
    }
}

private fun durationWords(total: Int): String {
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    val parts = buildList {
        if (h > 0) add("$h h")
        if (m > 0) add("$m min")
        if (s > 0 || isEmpty()) add("$s s")
    }
    return parts.joinToString(" ")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DurationSheet(
    video: Boolean,
    initialSeconds: Int,
    maxSeconds: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    val accent = LocalDxAccent.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val start = initialSeconds.coerceIn(1, maxSeconds)
    var hours by rememberSaveable { mutableIntStateOf(if (video) start / 3600 else 0) }
    var minutes by rememberSaveable { mutableIntStateOf(if (video) (start % 3600) / 60 else 0) }
    var seconds by rememberSaveable { mutableIntStateOf(if (video) start % 60 else start) }
    val total = hours * 3600 + minutes * 60 + seconds
    val valid = total in 1..maxSeconds
    val maxHours = maxSeconds / 3600

    fun close(then: () -> Unit) {
        scope.launch { sheetState.hide() }.invokeOnCompletion { then() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetGesturesEnabled = false,
        containerColor = DxColors.Surface,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        dragHandle = { SheetHandle() },
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, bottom = 22.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DxIconTile(remember(accent.main, accent.soft) { DxGlyphs.recording(accent.main, accent.soft) }, size = 52.dp, iconSize = 34.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Duración personalizada", style = DxType.heading.copy(fontSize = 20.sp), color = DxColors.Ink)
                    Text(
                        if (video) "Video de hasta $maxHours horas" else "GIF de 1 a $maxSeconds segundos",
                        style = DxType.sub.copy(fontSize = 13.sp),
                        color = DxColors.Muted,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }

            Box(
                Modifier
                    .padding(top = 20.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(accent.tint)
                    .padding(horizontal = 12.dp, vertical = 14.dp),
            ) {
                if (video) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DxWheel(0..maxHours, hours, { hours = it }, "horas", Modifier.weight(1f), format = { "$it" })
                        WheelColon()
                        DxWheel(0..59, minutes, { minutes = it }, "minutos", Modifier.weight(1f))
                        WheelColon()
                        DxWheel(0..59, seconds, { seconds = it }, "segundos", Modifier.weight(1f))
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                        DxWheel(1..maxSeconds, seconds, { seconds = it }, "segundos", Modifier.width(140.dp), format = { "$it" })
                    }
                }
            }

            AnimatedContent(
                targetState = total,
                transitionSpec = {
                    (slideInVertically(tween(180)) { it / 2 } + fadeIn(tween(180))) togetherWith
                        (slideOutVertically(tween(140)) { -it / 2 } + fadeOut(tween(140)))
                },
                label = "durationResult",
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
            ) { value ->
                val message = when {
                    value < 1 -> "Elige al menos 1 segundo"
                    value > maxSeconds -> "El máximo es de $maxHours horas"
                    else -> "Se detiene sola a los ${durationWords(value)}"
                }
                Text(
                    message,
                    style = DxType.labelBold.copy(fontSize = 15.sp),
                    color = if (value in 1..maxSeconds) DxColors.Ink else DxColors.Red,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                DxSecondaryButton(
                    "Cancelar",
                    onClick = { close(onDismiss) },
                    modifier = Modifier.weight(1f),
                    color = DxColors.Field,
                    height = 56.dp,
                )
                DxPrimaryButton(
                    text = "Aplicar",
                    onClick = { if (valid) close { onConfirm(total) } },
                    modifier = Modifier.weight(1.3f),
                    color = accent.main,
                    deep = accent.deep,
                    icon = remember { DxUiIcons.check(Color.White) },
                    enabled = valid,
                )
            }
        }
    }
}

@Composable
private fun WheelColon() {
    Box(Modifier.height(WheelRow * WHEEL_ROWS), contentAlignment = Alignment.Center) {
        Text(":", style = DxType.stat.copy(fontSize = 26.sp), color = DxColors.InkSoft)
    }
}

@Composable
internal fun SheetHandle() {
    Box(
        Modifier
            .padding(top = 12.dp, bottom = 16.dp)
            .size(width = 40.dp, height = 5.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(Color(0xFFDCDCD5)),
    )
}

private fun unsavedIcon() = dxIcon("unsaved", 40f) {
    rect(4f, 7f, 26f, 22f, 5f, fill = Color.White, stroke = DxColors.Ink, width = 2.2f)
    circle(23f, 14f, 2.6f, fill = DxColors.Amber)
    path("M6 26l7-7 5 5 3-3 7 7", stroke = DxColors.Green, width = 2.2f)
    circle(30f, 29f, 8f, fill = Color(0xFFE9A21C), stroke = DxColors.AmberTint, width = 2.4f)
    path("M30 25v4.6", stroke = Color.White, width = 2.4f)
    circle(30f, 33f, 1.3f, fill = Color.White)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UnsavedSheet(
    title: String,
    message: String,
    saveLabel: String,
    onSave: () -> Unit,
    onDiscard: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun close(then: () -> Unit) {
        scope.launch { sheetState.hide() }.invokeOnCompletion { then() }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DxColors.Surface,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        dragHandle = { SheetHandle() },
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, bottom = 22.dp)) {
            Box(
                Modifier.size(72.dp).clip(RoundedCornerShape(22.dp)).background(DxColors.AmberTint),
                contentAlignment = Alignment.Center,
            ) {
                Image(remember { unsavedIcon() }, contentDescription = null, modifier = Modifier.size(48.dp))
            }
            Text(title, style = DxType.heading, color = DxColors.Ink, modifier = Modifier.padding(top = 16.dp))
            Text(message, style = DxType.body, color = DxColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
            DxPrimaryButton(
                text = saveLabel,
                onClick = { close(onSave) },
                modifier = Modifier.fillMaxWidth().padding(top = 22.dp),
                color = DxColors.Green,
                deep = DxColors.GreenDeep,
                icon = remember { DxUiIcons.download(Color.White) },
            )
            DxSecondaryButton(
                "Cerrar sin guardar",
                onClick = { close(onDiscard) },
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                color = DxColors.Field,
                height = 52.dp,
            )
        }
    }
}

private fun discardIcon() = dxIcon("discard", 40f) {
    rect(8f, 9f, 24f, 26f, 4f, fill = Color.White, stroke = DxColors.Ink, width = 2.2f)
    path("M5 9h30M15 9V5h10v4", stroke = DxColors.Ink, width = 2.2f)
    path("M16 16v12M24 16v12", stroke = DxColors.Red, width = 2.4f)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConfirmDiscardSheet(
    title: String,
    message: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun close(then: () -> Unit) {
        scope.launch { sheetState.hide() }.invokeOnCompletion { then() }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DxColors.Surface,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        dragHandle = { SheetHandle() },
    ) {
        Column(Modifier.fillMaxWidth().padding(start = 22.dp, end = 22.dp, bottom = 22.dp)) {
            Box(
                Modifier.size(72.dp).clip(RoundedCornerShape(22.dp)).background(DxColors.RedTint),
                contentAlignment = Alignment.Center,
            ) {
                Image(remember { discardIcon() }, contentDescription = null, modifier = Modifier.size(44.dp))
            }
            Text(title, style = DxType.heading, color = DxColors.Ink, modifier = Modifier.padding(top = 16.dp))
            Text(message, style = DxType.body, color = DxColors.InkSoft, modifier = Modifier.padding(top = 6.dp))
            DxPrimaryButton(
                text = confirmLabel,
                onClick = { close(onConfirm) },
                modifier = Modifier.fillMaxWidth().padding(top = 22.dp),
                color = DxColors.Red,
                deep = DxColors.RedDeep,
                icon = remember { DxUiIcons.trash(Color.White) },
            )
            DxSecondaryButton(
                "Cancelar",
                onClick = { close(onDismiss) },
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                color = DxColors.Field,
                height = 52.dp,
            )
        }
    }
}
