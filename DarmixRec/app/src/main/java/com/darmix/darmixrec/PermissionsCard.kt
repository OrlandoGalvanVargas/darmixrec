package com.darmix.darmixrec

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.darmix.darmixrec.ui.theme.DxColors
import com.darmix.darmixrec.ui.theme.DxType

@Composable
fun PermissionsCard(onboarding: Boolean, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val accent = GreenAccent
    val resumes by RecorderState.activityResumes.collectAsState()
    var refresh by remember { mutableIntStateOf(0) }
    val hasNotif = remember(resumes, refresh) { DxPermissions.hasNotifications(context) }
    val hasMic = remember(resumes, refresh) { DxPermissions.hasMicrophone(context) }
    val hasOverlay = remember(resumes, refresh) { DxPermissions.hasOverlay(context) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }
    val micLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { refresh++ }

    fun request(permission: String, launch: () -> Unit) {
        if (DxPermissions.blocked(context, permission)) {
            DxPermissions.openAppDetails(context)
        } else {
            DxPermissions.markAsked(context, permission)
            launch()
        }
    }

    DxCard(modifier.fillMaxWidth()) {
        Column {
            if (DxPermissions.notificationsApply) {
                PermissionRow(
                    icon = remember { DxGlyphs.notifications(accent.main, accent.soft) },
                    title = "Notificaciones",
                    subtitle = if (onboarding) "Pausar y detener desde la barra de notificaciones" else "Controles de pausa y detener",
                    tag = if (onboarding) "Recomendado" else null,
                    granted = hasNotif,
                    onboarding = onboarding,
                    onActivate = { request(Manifest.permission.POST_NOTIFICATIONS) { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) } },
                )
                PermissionDivider()
            }
            PermissionRow(
                icon = remember { DxGlyphs.overlay(accent.main) },
                title = "Mostrar sobre otras apps",
                subtitle = if (onboarding) "La burbuja con el cronómetro mientras grabas" else "Necesario para la burbuja de control",
                tag = if (onboarding) "Recomendado" else null,
                granted = hasOverlay,
                onboarding = onboarding,
                onActivate = { DxPermissions.openOverlaySettings(context) },
            )
            if (DxPermissions.isXiaomiFamily) {
                PermissionDivider()
                PermissionRow(
                    icon = remember { DxGlyphs.overlay(accent.main) },
                    title = "Ventanas emergentes",
                    subtitle = "Xiaomi lo pide aparte para la burbuja",
                    tag = if (onboarding) "Recomendado" else null,
                    granted = null,
                    onboarding = onboarding,
                    onActivate = { DxPermissions.openXiaomiPopups(context) },
                )
            }
            PermissionDivider()
            PermissionRow(
                icon = remember { DxGlyphs.microphone(accent.main) },
                title = "Micrófono",
                subtitle = "Tu voz en los videos",
                tag = if (onboarding) "Opcional" else null,
                granted = hasMic,
                onboarding = onboarding,
                onActivate = { request(Manifest.permission.RECORD_AUDIO) { micLauncher.launch(Manifest.permission.RECORD_AUDIO) } },
            )
        }
    }
}

@Composable
private fun PermissionDivider() {
    Box(Modifier.fillMaxWidth().padding(horizontal = 14.dp).height(1.dp).background(DxColors.Divider))
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tag: String?,
    granted: Boolean?,
    onboarding: Boolean,
    onActivate: () -> Unit,
) {
    val check = remember { DxUiIcons.check(DxColors.Green) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DxIconTile(icon, color = GreenAccent.tint)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = DxType.labelBold, color = DxColors.Ink)
            Text(subtitle, style = DxType.sub, color = DxColors.Muted, modifier = Modifier.padding(top = 1.dp))
            if (tag != null) {
                Text(
                    tag,
                    style = DxType.sub.copy(fontSize = 11.5.sp),
                    color = DxColors.Faint,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        when (granted) {
            true -> DxPill(if (onboarding) "Listo" else "Concedido", DxColors.GreenTint, DxColors.Green, icon = check)
            false -> DxSmallButton(if (onboarding) "Permitir" else "Activar", onActivate, color = DxColors.Green)
            null -> DxSmallButton("Revisar", onActivate, color = DxColors.Green)
        }
    }
}
