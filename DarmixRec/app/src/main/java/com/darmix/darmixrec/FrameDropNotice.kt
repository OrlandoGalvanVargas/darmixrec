package com.darmix.darmixrec

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.darmix.darmixrec.ui.theme.DxColors
import com.darmix.darmixrec.ui.theme.DxType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun FrameDropNotice(file: File?, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val path = file?.absolutePath
    val drop by produceState<FrameDrop?>(null, path) {
        value = if (file == null) null else withContext(Dispatchers.IO) { CaptureHistory.dropFor(context, file) }
    }
    var dismissed by remember(path) { mutableStateOf(false) }
    val current = drop
    if (current != null && !dismissed) {
        Box(modifier) { FrameDropCard(current) { dismissed = true } }
    }
}

@Composable
private fun FrameDropCard(drop: FrameDrop, onDismiss: () -> Unit) {
    val icon = remember { frameDropIcon() }
    val close = remember { DxUiIcons.close(DxColors.InkSoft) }
    DxCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(52.dp).clip(RoundedCornerShape(15.dp)).background(DxColors.AmberTint),
                contentAlignment = Alignment.Center,
            ) {
                Image(icon, contentDescription = null, modifier = Modifier.size(38.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Fluidez real: ${drop.realFps} de ${drop.targetFps} fps", style = DxType.labelBold, color = DxColors.Ink)
                Text(
                    "El teléfono se saturó y omitió cuadros. Baja la fluidez o cierra otras apps.",
                    style = DxType.sub,
                    color = DxColors.InkSoft,
                )
            }
            Box(
                Modifier.align(Alignment.Top).size(40.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) {
                Image(close, contentDescription = "Cerrar aviso", modifier = Modifier.size(16.dp))
            }
        }
    }
}
