package com.darmix.darmixrec

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.darmix.darmixrec.ui.theme.DxColors
import com.darmix.darmixrec.ui.theme.DxType

@Immutable
data class ProfileItem(val title: String, val brief: String, val iconKey: String)

private val GifProfileVisuals = mapOf(
    "Predeterminado" to ("pred" to "Punto de partida general"),
    "Splash o arranque" to ("splash" to "Logos y pantallas de carga"),
    "Microinteracción" to ("micro" to "Un botón, un menú, una transición"),
    "Demo rápida" to ("demo" to "Una función en pocos segundos"),
    "Flujo o tutorial" to ("flow" to "Recorridos paso a paso"),
    "Portafolio o README" to ("readme" to "GitHub y web, carga rápida"),
    "Reporte de error" to ("error" to "Mostrar un fallo en un chat"),
    "Scroll de listas" to ("scroll" to "Feeds, chats y texto largo"),
    "Video o juego horizontal" to ("game" to "YouTube, juegos, cámara"),
    "Ventanas flotantes" to ("floating" to "Burbujas y overlays"),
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
    ProfileItem(p.title, visual?.second ?: p.useCase, visual?.first ?: "pred")
}

val VideoProfileItems: List<ProfileItem> = VideoPresets.all.map { p ->
    val visual = VideoProfileVisuals[p.title]
    ProfileItem(p.title, visual?.second ?: p.useCase, visual?.first ?: "pred")
}

@Composable
private fun ProfileCard(item: ProfileItem, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val accent = LocalDxAccent.current
    val icon = remember(item.iconKey, selected, accent.main, accent.soft) {
        profileIcon(item.iconKey, iconPalette(accent.main, accent.soft, selected))
    }
    DxCard(
        modifier = modifier,
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(18.dp),
        color = if (selected) accent.selected else DxColors.Surface,
        border = if (selected) BorderStroke(2.dp, accent.main) else null,
    ) {
        Column(Modifier.padding(12.dp)) {
            DxIconTile(icon, size = 54.dp, iconSize = 38.dp, color = if (selected) accent.main else accent.tint)
            Text(
                item.title,
                style = DxType.labelBold,
                color = DxColors.Ink,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 10.dp),
            )
            Text(
                item.brief,
                style = DxType.sub,
                color = DxColors.Muted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
    }
}

@Composable
fun ProfileCarousel(
    items: List<ProfileItem>,
    activeTitle: String?,
    onSelect: (Int) -> Unit,
    onSeeAll: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val accent = LocalDxAccent.current
    val state = rememberLazyListState()
    val activeIndex = items.indexOfFirst { it.title == activeTitle }
    LaunchedEffect(activeIndex, items) {
        if (activeIndex >= 0) {
            val info = state.layoutInfo
            val visible = info.visibleItemsInfo.firstOrNull { it.index == activeIndex }
            val fullyVisible = visible != null &&
                visible.offset >= info.viewportStartOffset &&
                visible.offset + visible.size <= info.viewportEndOffset
            if (!fullyVisible) state.animateScrollToItem(activeIndex)
        }
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Perfil", style = DxType.title, color = DxColors.Ink)
            if (activeIndex < 0) {
                Text(
                    "Personalizado",
                    style = DxType.sub,
                    color = DxColors.Muted,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Box(Modifier.weight(1f))
            Text(
                "Ver los ${items.size}",
                style = DxType.label.copy(fontSize = 13.sp),
                color = accent.main,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = enabled, role = Role.Button, onClick = onSeeAll)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
        LazyRow(
            state = state,
            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            itemsIndexed(items, key = { _, item -> item.title }) { index, item ->
                ProfileCard(
                    item = item,
                    selected = index == activeIndex,
                    onClick = { onSelect(index) },
                    enabled = enabled,
                    modifier = Modifier.width(144.dp).heightIn(min = 172.dp),
                )
            }
        }
    }
}

@Composable
fun ProfilesScreen(video: Boolean, activeTitle: String?, onSelect: (Int) -> Unit, onClose: () -> Unit) {
    val items = if (video) VideoProfileItems else GifProfileItems
    val activeIndex = items.indexOfFirst { it.title == activeTitle }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 150.dp),
        modifier = Modifier
            .fillMaxSize()
            .background(DxColors.Canvas)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                DxTopBar(if (video) "Perfiles de video" else "Perfiles de GIF", onBack = onClose)
                Text(
                    if (video) "Elige según el uso que tendrá tu video" else "Elige el más parecido a lo que vas a grabar",
                    style = DxType.sub.copy(fontSize = 13.5.sp),
                    color = DxColors.Muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 6.dp),
                )
            }
        }
        itemsIndexed(items, key = { _, item -> item.title }) { index, item ->
            ProfileCard(
                item = item,
                selected = index == activeIndex,
                onClick = { onSelect(index) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
            )
        }
    }
}
