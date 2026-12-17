package com.darmix.darmixrec

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.darmix.darmixrec.ui.theme.DxColors
import kotlinx.coroutines.delay
import com.darmix.darmixrec.ui.theme.DxType

@Immutable
data class DxAccent(val main: Color, val deep: Color, val tint: Color, val soft: Color, val selected: Color)

val GreenAccent = DxAccent(DxColors.Green, DxColors.GreenDeep, DxColors.GreenTint, DxColors.GreenSoft, DxColors.GreenSelected)
val BlueAccent = DxAccent(DxColors.Blue, DxColors.BlueDeep, DxColors.BlueTint, DxColors.BlueSoft, DxColors.BlueSelected)

val LocalDxAccent = compositionLocalOf { GreenAccent }

private val CardShape = RoundedCornerShape(20.dp)

@Composable
fun rememberModeAccent(video: Boolean): DxAccent {
    val target = if (video) BlueAccent else GreenAccent
    val main by animateColorAsState(target.main, label = "accentMain")
    val deep by animateColorAsState(target.deep, label = "accentDeep")
    val tint by animateColorAsState(target.tint, label = "accentTint")
    val soft by animateColorAsState(target.soft, label = "accentSoft")
    val selected by animateColorAsState(target.selected, label = "accentSelected")
    return DxAccent(main, deep, tint, soft, selected)
}

@Composable
fun DxCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    shape: Shape = CardShape,
    color: Color = DxColors.Surface,
    border: BorderStroke? = null,
    elevated: Boolean = true,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed && onClick != null && enabled) 0.975f else 1f,
        spring(stiffness = Spring.StiffnessMediumLow),
        label = "cardPress",
    )
    var m = modifier.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
    if (elevated) m = m.shadow(2.dp, shape, clip = false, ambientColor = DxColors.Shadow, spotColor = DxColors.Shadow)
    m = m.clip(shape).background(color)
    if (border != null) m = m.border(border, shape)
    if (onClick != null) {
        m = m.clickable(interactionSource = source, indication = ripple(), enabled = enabled, role = Role.Button, onClick = onClick)
    }
    Box(m, contentAlignment = contentAlignment, content = content)
}

@Composable
fun DxIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = DxColors.Surface,
    enabled: Boolean = true,
) {
    DxCard(
        modifier = modifier.size(44.dp),
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        color = color,
        contentAlignment = Alignment.Center,
    ) {
        Image(icon, contentDescription = contentDescription, modifier = Modifier.size(20.dp))
    }
}

@Composable
fun DxTopBar(title: String, onBack: () -> Unit, modifier: Modifier = Modifier, backIcon: ImageVector? = null, trailing: @Composable () -> Unit = {}) {
    Row(
        modifier.fillMaxWidth().heightIn(min = 46.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DxIconButton(backIcon ?: remember { DxUiIcons.back(DxColors.Ink) }, "Regresar", onBack)
        Text(
            title,
            style = DxType.screenTitle,
            color = DxColors.Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
        )
        Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) { trailing() }
    }
}

@Composable
fun DxWordmark(modifier: Modifier = Modifier, size: androidx.compose.ui.unit.TextUnit = 23.sp) {
    val text: AnnotatedString = remember {
        buildAnnotatedString {
            withStyle(SpanStyle(color = DxColors.Ink)) { append("Darmix") }
            withStyle(SpanStyle(color = DxColors.Green)) { append("Rec") }
        }
    }
    Text(text, style = DxType.wordmark.copy(fontSize = size), modifier = modifier, maxLines = 1)
}

@Composable
fun DxAutoText(
    text: String,
    style: androidx.compose.ui.text.TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    minSize: androidx.compose.ui.unit.TextUnit = 9.sp,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = style.copy(color = color),
        maxLines = 1,
        autoSize = TextAutoSize.StepBased(minFontSize = minSize, maxFontSize = style.fontSize, stepSize = 0.5.sp),
    )
}

@Composable
fun <T> DxSegmented(
    options: List<T>,
    selected: T?,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val haptic = LocalHapticFeedback.current
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(DxColors.Field)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { option ->
            val on = option == selected
            val bg by animateColorAsState(if (on) DxColors.Surface else DxColors.Field, label = "segBg")
            val fg by animateColorAsState(if (on) DxColors.Ink else DxColors.InkSoft, label = "segFg")
            val shape = RoundedCornerShape(9.dp)
            Box(
                Modifier
                    .weight(1f)
                    .height(36.dp)
                    .then(if (on) Modifier.shadow(1.dp, shape, ambientColor = DxColors.Shadow, spotColor = DxColors.Shadow) else Modifier)
                    .clip(shape)
                    .background(bg)
                    .clickable(enabled = enabled, role = Role.RadioButton) {
                        if (!on) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(option)
                        }
                    }
                    .padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                DxAutoText(label(option), DxType.segment, fg)
            }
        }
    }
}

@Composable
fun DxChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ((Color) -> ImageVector)? = null,
    emphasis: Boolean = false,
    enabled: Boolean = true,
) {
    val accent = LocalDxAccent.current
    val haptic = LocalHapticFeedback.current
    val bg by animateColorAsState(
        when {
            selected -> accent.main
            emphasis -> accent.tint
            else -> DxColors.Field
        },
        label = "chipBg",
    )
    val fg by animateColorAsState(
        when {
            selected -> Color.White
            emphasis -> accent.main
            else -> DxColors.InkSoft
        },
        label = "chipFg",
    )
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier
            .height(40.dp)
            .then(if (selected) Modifier.shadow(3.dp, shape, ambientColor = accent.main, spotColor = accent.main) else Modifier)
            .clip(shape)
            .background(bg)
            .clickable(enabled = enabled, role = Role.RadioButton) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            }
            .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            val vector = remember(fg) { icon(fg) }
            Image(vector, contentDescription = null, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(5.dp))
        }
        DxAutoText(text, DxType.chip, fg)
    }
}

@Composable
fun DxIconTile(icon: ImageVector, modifier: Modifier = Modifier, size: Dp = 46.dp, iconSize: Dp = 30.dp, color: Color = LocalDxAccent.current.tint) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(color),
        contentAlignment = Alignment.Center,
    ) {
        Image(icon, contentDescription = null, modifier = Modifier.size(iconSize))
    }
}

@Composable
fun DxField(label: String, modifier: Modifier = Modifier, hint: String? = null, description: String? = null, tag: String? = null, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = DxType.label.copy(fontSize = 13.5.sp), color = DxColors.Ink, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
            if (tag != null) {
                val accent = LocalDxAccent.current
                Spacer(Modifier.width(8.dp))
                Text(
                    tag,
                    style = DxType.sub.copy(fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
                    color = accent.deep,
                    maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(accent.tint).padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            if (hint != null) {
                Spacer(Modifier.width(10.dp))
                Text(
                    hint,
                    style = DxType.sub,
                    color = DxColors.Muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    modifier = Modifier.weight(1f),
                )
            }
        }
        content()
        if (description != null) {
            Text(description, style = DxType.sub, color = DxColors.Muted, modifier = Modifier.padding(top = 7.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DxGroup(
    icon: ImageVector,
    title: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    scrollState: ScrollState? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
    val chevron = remember { DxUiIcons.chevronDown(DxColors.InkSoft) }
    val requester = remember { BringIntoViewRequester() }
    var shown by remember { mutableStateOf(expanded) }
    var restoreTo by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(expanded) {
        if (scrollState == null || expanded == shown) return@LaunchedEffect
        shown = expanded
        if (expanded) {
            restoreTo = scrollState.value
            delay(380)
            requester.bringIntoView()
        } else {
            val target = restoreTo
            restoreTo = null
            if (target != null) {
                delay(240)
                scrollState.animateScrollTo(target.coerceAtMost(scrollState.maxValue))
            }
        }
    }
    DxCard(modifier.fillMaxWidth().bringIntoViewRequester(requester)) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DxIconTile(icon, size = 54.dp, iconSize = 38.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = DxType.title, color = DxColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        summary,
                        style = DxType.sub,
                        color = DxColors.Muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Spacer(Modifier.width(8.dp))
                Image(chevron, contentDescription = if (expanded) "Contraer" else "Expandir", modifier = Modifier.size(18.dp).rotate(rotation))
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(),
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    content = content,
                )
            }
        }
    }
}

@Composable
fun DxSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, enabled: Boolean = true) {
    val accent = LocalDxAccent.current
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = accent.main,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = Color.White,
            uncheckedTrackColor = Color(0xFFD9D9D2),
            uncheckedBorderColor = Color.Transparent,
        ),
    )
}

@Composable
fun DxSwitchRow(title: String, subtitle: String?, checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Switch) { onCheckedChange(!checked) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = DxType.label, color = DxColors.Ink)
            if (subtitle != null) Text(subtitle, style = DxType.sub, color = DxColors.Muted)
        }
        DxSwitch(checked, onCheckedChange)
    }
}

@Composable
fun DxPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = DxColors.Red,
    deep: Color = DxColors.RedDeep,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = 56.dp,
) {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val drop by animateDpAsState(if (pressed && enabled) 2.dp else 0.dp, spring(stiffness = Spring.StiffnessHigh), label = "drop")
    val shape = RoundedCornerShape(17.dp)
    val body = if (enabled) color else color.copy(alpha = 0.4f)
    val lip = if (enabled) deep else Color.Transparent
    Box(
        modifier
            .height(height + 3.dp)
            .drawBehind {
                drawRoundRect(
                    color = lip,
                    topLeft = Offset(0f, 3.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(size.width, size.height - 3.dp.toPx()),
                    cornerRadius = CornerRadius(17.dp.toPx()),
                )
            },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(height)
                .offset(y = drop)
                .clip(shape)
                .background(body)
                .clickable(interactionSource = source, indication = ripple(color = Color.White), enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 18.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Image(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
            }
            DxAutoText(text, DxType.button, Color.White, minSize = 12.sp)
        }
    }
}

@Composable
fun DxSecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    color: Color = DxColors.Surface,
    textColor: Color = DxColors.Ink,
    height: Dp = 50.dp,
) {
    DxCard(
        modifier = modifier.height(height),
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(15.dp),
        color = color,
        elevated = color == DxColors.Surface,
        contentAlignment = Alignment.Center,
    ) {
        Row(Modifier.padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Image(icon, contentDescription = null, modifier = Modifier.size(19.dp))
                Spacer(Modifier.width(9.dp))
            }
            DxAutoText(text, DxType.labelBold.copy(fontSize = 15.sp), if (enabled) textColor else textColor.copy(alpha = 0.4f), minSize = 11.sp)
        }
    }
}

@Composable
fun DxRadio(selected: Boolean, modifier: Modifier = Modifier) {
    val accent = LocalDxAccent.current
    val ring by animateDpAsState(if (selected) 7.dp else 2.dp, label = "radio")
    val color by animateColorAsState(if (selected) accent.main else DxColors.Outline, label = "radioColor")
    Box(modifier.size(22.dp).border(ring, color, CircleShape))
}

@Composable
fun DxPill(text: String, background: Color, foreground: Color, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    Row(
        modifier.height(30.dp).clip(RoundedCornerShape(10.dp)).background(background).padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Image(icon, contentDescription = null, modifier = Modifier.size(13.dp))
            Spacer(Modifier.width(5.dp))
        }
        Text(text, style = DxType.buttonSmall.copy(fontSize = 13.sp), color = foreground, maxLines = 1)
    }
}

@Composable
fun DxSmallButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = LocalDxAccent.current.main) {
    val shape = RoundedCornerShape(11.dp)
    Box(
        modifier
            .height(36.dp)
            .shadow(2.dp, shape, ambientColor = color, spotColor = color)
            .clip(shape)
            .background(color)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 15.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = DxType.buttonSmall, color = Color.White, maxLines = 1)
    }
}

@Composable
fun DxModeSwitch(video: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val accent = LocalDxAccent.current
    val haptic = LocalHapticFeedback.current
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(17.dp))
            .background(DxColors.Track)
            .padding(4.dp),
    ) {
        val half = (maxWidth - 4.dp) / 2
        val thumbX by animateDpAsState(if (video) half + 4.dp else 0.dp, spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow), label = "modeThumb")
        val thumbShape = RoundedCornerShape(13.dp)
        Box(
            Modifier
                .offset(x = thumbX)
                .width(half)
                .fillMaxHeight()
                .shadow(2.dp, thumbShape, ambientColor = DxColors.Shadow, spotColor = DxColors.Shadow)
                .clip(thumbShape)
                .background(DxColors.Surface),
        )
        Row(Modifier.fillMaxWidth().fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            listOf(false, true).forEach { isVideo ->
                val on = isVideo == video
                val fg by animateColorAsState(if (on) DxColors.Ink else DxColors.InkSoft, label = "modeFg")
                val iconColor = if (on) accent.main else DxColors.InkSoft
                val icon = remember(isVideo, iconColor) { if (isVideo) DxUiIcons.video(iconColor) else DxUiIcons.image(iconColor) }
                Row(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(thumbShape)
                        .clickable(enabled = enabled && !on, role = Role.Tab) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onChange(isVideo)
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (isVideo) "Video" else "GIF",
                        style = DxType.title.copy(fontSize = 16.sp),
                        color = if (enabled) fg else fg.copy(alpha = 0.5f),
                    )
                }
            }
        }
    }
}

@Composable
fun DxNotice(
    text: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    tone: Color = DxColors.Amber,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val close = remember { DxUiIcons.close(DxColors.InkSoft) }
    val alert = remember(tone) { DxUiIcons.alert(tone) }
    DxCard(modifier.fillMaxWidth(), color = DxColors.Surface) {
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(alert, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            Text(text, style = DxType.sub.copy(fontSize = 13.sp), color = DxColors.Ink, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.width(8.dp))
                DxSmallButton(actionLabel, onAction, color = DxColors.Ink)
            }
            Box(
                Modifier.size(40.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Image(close, contentDescription = "Cerrar aviso", modifier = Modifier.size(16.dp))
            }
        }
    }
}
