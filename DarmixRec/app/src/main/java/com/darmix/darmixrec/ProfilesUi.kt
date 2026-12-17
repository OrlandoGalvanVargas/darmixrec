package com.darmix.darmixrec

import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.darmix.darmixrec.ui.theme.DxColors
import com.darmix.darmixrec.ui.theme.DxType
import kotlinx.coroutines.launch

@Immutable
data class ProfileItem(val title: String, val brief: String, val iconKey: String)

private val GifProfileVisuals = mapOf(
    "Equilibrado" to ("eq" to "Sirve para casi todo"),
    "Paso a paso" to ("steps" to "Explicar cómo se hace algo en una app"),
    "Momento corto" to ("loop" to "Una animación o reacción de segundos"),
    "Reportar un problema" to ("bug" to "Enviar un fallo a soporte o a alguien"),
    "Recorrer una página" to ("scrollpage" to "Chats, redes y textos largos"),
    "Juego o video horizontal" to ("landscape" to "Pantalla acostada, mucho movimiento"),
    "Ligero para enviar" to ("send" to "El menor peso posible para chats"),
    "Para web o presentación" to ("web" to "Carga rápida en una página o diapositiva"),
)

private val VideoProfileVisuals = mapOf(
    "Predeterminado" to ("pred" to "Nítido y fluido con peso moderado"),
    "Gameplay para YouTube" to ("youtube" to "Partidas completas con sonido del juego"),
    "Gameplay con comentarios" to ("commentary" to "Juego y tu voz en una pista"),
    "Tutorial de app" to ("tutorial" to "Paso a paso con tu voz"),
    "Clip para redes" to ("social" to "TikTok, Reels o Shorts"),
    "Enviar por WhatsApp" to ("chat" to "Ligero y rápido de enviar"),
    "Reporte de error" to ("error" to "Un fallo explicado con tu voz"),
    "Grabación larga" to ("long" to "Clases o sesiones de horas"),
    "Máxima calidad" to ("max" to "Resolución real de tu pantalla"),
)

val GifProfileItems: List<ProfileItem> = RecordingPresets.all.map { p ->
    val visual = GifProfileVisuals[p.title]
    ProfileItem(p.title, visual?.second ?: p.useCase, visual?.first ?: "eq")
}

val VideoProfileItems: List<ProfileItem> = VideoPresets.all.map { p ->
    val visual = VideoProfileVisuals[p.title]
    ProfileItem(p.title, visual?.second ?: p.useCase, visual?.first ?: "pred")
}

internal fun profileGlyph(key: String, accent: Color, soft: Color): ImageVector =
    useCaseIcon(key, accent, soft) ?: profileIcon(key, iconPalette(accent, soft, false))

@Composable
fun DurationStepper(
    value: String,
    unit: String,
    range: String,
    canDecrease: Boolean,
    canIncrease: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
    onEdit: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    unlimited: Boolean? = null,
    onUnlimitedChange: (Boolean) -> Unit = {},
) {
    val accent = LocalDxAccent.current
    val free = unlimited == true
    DxCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Duración máxima", style = DxType.title, color = DxColors.Ink, modifier = Modifier.weight(1f))
                if (!free) Text(range, style = DxType.sub, color = DxColors.Muted)
            }
            Row(
                Modifier
                    .padding(top = 12.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(DxColors.Field)
                    .padding(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StepButton(
                    icon = remember { DxUiIcons.minus(DxColors.Ink) },
                    description = "Menos tiempo",
                    background = DxColors.Surface,
                    enabled = enabled && !free && canDecrease,
                    onClick = onDecrease,
                )
                Row(
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = enabled && !free, role = Role.Button, onClick = onEdit)
                        .semantics { contentDescription = if (free) "Duración sin límite" else "Duración $value $unit. Toca para elegir un valor exacto" },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(if (free) "Sin límite" else value, style = DxType.stat.copy(fontSize = if (free) 26.sp else 30.sp), color = accent.deep, maxLines = 1)
                    if (!free && unit.isNotEmpty()) {
                        Spacer(Modifier.width(4.dp))
                        Text(unit, style = DxType.labelBold.copy(fontSize = 17.sp), color = accent.deep, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
                    }
                }
                StepButton(
                    icon = remember { DxUiIcons.plus(Color.White) },
                    description = "Más tiempo",
                    background = accent.main,
                    enabled = enabled && !free && canIncrease,
                    onClick = onIncrease,
                )
            }
            if (unlimited != null) {
                Row(
                    Modifier
                        .padding(top = 12.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = enabled, role = Role.Switch) { onUnlimitedChange(!free) }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Sin límite", style = DxType.labelBold.copy(fontSize = 15.5.sp), color = DxColors.Ink)
                        Text(
                            "Si el espacio se agota, se guarda sola",
                            style = DxType.sub.copy(fontSize = 13.sp),
                            color = DxColors.Muted,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    DxSwitch(checked = free, onCheckedChange = onUnlimitedChange, enabled = enabled)
                }
            }
        }
    }
}

@Composable
private fun StepButton(icon: ImageVector, description: String, background: Color, enabled: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(15.dp))
            .background(if (enabled) background else background.copy(alpha = 0.45f))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Image(icon, contentDescription = null, modifier = Modifier.size(22.dp))
    }
}

@Composable
fun ProfileSection(
    item: ProfileItem,
    adjusted: Boolean,
    resultLabel: String,
    summary: String,
    onChange: () -> Unit,
    onAdjust: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val accent = LocalDxAccent.current
    val icon = remember(item.iconKey, accent.main, accent.soft) { profileGlyph(item.iconKey, accent.main, accent.soft) }
    val chevron = remember { DxUiIcons.chevronRight(DxColors.InkSoft) }
    DxCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp)) {
            Text("¿Qué vas a grabar?", style = DxType.title, color = DxColors.Ink)
            Row(
                Modifier
                    .padding(top = 12.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(accent.tint)
                    .clickable(enabled = enabled, role = Role.Button, onClick = onChange)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DxIconTile(icon, size = 52.dp, iconSize = 34.dp, color = DxColors.Surface)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            item.title,
                            style = DxType.labelBold.copy(fontSize = 17.sp),
                            color = DxColors.Ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (adjusted) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Ajustado",
                                style = DxType.sub.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                                color = accent.deep,
                                maxLines = 1,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(DxColors.Surface)
                                    .padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                    Text(item.brief, style = DxType.sub, color = DxColors.InkSoft, modifier = Modifier.padding(top = 2.dp))
                }
                Spacer(Modifier.width(8.dp))
                Image(chevron, contentDescription = null, modifier = Modifier.size(20.dp))
            }
            Row(Modifier.padding(top = 14.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(resultLabel, style = DxType.sub, color = DxColors.Muted)
                    Text(summary, style = DxType.label.copy(fontWeight = FontWeight.SemiBold), color = DxColors.Ink, modifier = Modifier.padding(top = 2.dp))
                }
                Spacer(Modifier.width(10.dp))
                DxSecondaryButton("Ajustar", onClick = onAdjust, enabled = enabled, color = DxColors.Field, height = 40.dp)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfilePickerSheet(
    video: Boolean,
    selectedTitle: String,
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val accent = LocalDxAccent.current
    val items = if (video) VideoProfileItems else GifProfileItems
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DxColors.Surface,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        sheetGesturesEnabled = false,
        dragHandle = null,
    ) {
        CompositionLocalProvider(LocalOverscrollFactory provides null) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, top = 20.dp, bottom = 22.dp),
        ) {
            Row(Modifier.padding(start = 10.dp, end = 6.dp, bottom = 12.dp), verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text("¿Qué vas a grabar?", style = DxType.heading.copy(fontSize = 21.sp), color = DxColors.Ink)
                    Text(
                        if (video) "La resolución, la calidad y el audio se ajustan solos" else "La fluidez, el ancho y la calidad se ajustan solos",
                        style = DxType.sub.copy(fontSize = 13.5.sp),
                        color = DxColors.Muted,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                SheetClose { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } }
            }
            items.forEachIndexed { index, item ->
                val selected = item.title == selectedTitle
                val icon = remember(item.iconKey, accent.main, accent.soft) { profileGlyph(item.iconKey, accent.main, accent.soft) }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(if (selected) accent.tint else Color.Transparent)
                        .clickable(role = Role.RadioButton) {
                            scope.launch { sheetState.hide() }.invokeOnCompletion { onSelect(index) }
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DxIconTile(icon, size = 50.dp, iconSize = 32.dp, color = if (selected) DxColors.Surface else accent.tint)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.title, style = DxType.labelBold.copy(fontSize = 16.sp), color = DxColors.Ink)
                        Text(item.brief, style = DxType.sub, color = DxColors.InkSoft, modifier = Modifier.padding(top = 2.dp))
                    }
                    Spacer(Modifier.width(10.dp))
                    DxRadio(selected)
                }
            }
        }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormatSheet(
    video: Boolean,
    item: ProfileItem,
    adjusted: Boolean,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val accent = LocalDxAccent.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val icon = remember(item.iconKey, accent.main, accent.soft) { profileGlyph(item.iconKey, accent.main, accent.soft) }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DxColors.Surface,
        shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
        sheetGesturesEnabled = false,
        dragHandle = null,
    ) {
        CompositionLocalProvider(LocalOverscrollFactory provides null) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 22.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DxIconTile(icon, size = 52.dp, iconSize = 34.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(if (video) "Ajustar el video" else "Ajustar el GIF", style = DxType.heading.copy(fontSize = 20.sp), color = DxColors.Ink)
                    Text("A partir de ${item.title}", style = DxType.sub.copy(fontSize = 13.sp), color = DxColors.Muted, modifier = Modifier.padding(top = 2.dp))
                }
                Spacer(Modifier.width(12.dp))
                SheetClose { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } }
            }
            Column(Modifier.padding(top = 22.dp), verticalArrangement = Arrangement.spacedBy(18.dp), content = content)
            Row(Modifier.padding(top = 24.dp).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DxSecondaryButton(
                    "Restablecer",
                    onClick = onReset,
                    enabled = adjusted,
                    color = DxColors.Field,
                    height = 54.dp,
                    modifier = Modifier.weight(1f),
                )
                DxPrimaryButton(
                    "Listo",
                    onClick = { scope.launch { sheetState.hide() }.invokeOnCompletion { onDismiss() } },
                    color = accent.main,
                    deep = accent.deep,
                    height = 54.dp,
                    modifier = Modifier.weight(1.4f),
                )
            }
        }
        }
    }
}

@Composable
private fun SheetClose(onClick: () -> Unit) {
    DxIconButton(
        icon = remember { DxUiIcons.close(DxColors.Ink) },
        contentDescription = "Cerrar",
        onClick = onClick,
        color = DxColors.Field,
    )
}
