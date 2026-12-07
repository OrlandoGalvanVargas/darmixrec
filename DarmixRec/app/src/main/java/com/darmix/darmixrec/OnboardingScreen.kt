package com.darmix.darmixrec

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.darmix.darmixrec.ui.theme.DxColors
import com.darmix.darmixrec.ui.theme.DxType
import com.darmix.darmixrec.ui.theme.Familjen

@Composable
fun OnboardingScreen(onStart: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(DxColors.Canvas)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            OnboardingHero(Modifier.padding(top = 18.dp).width(170.dp).height(150.dp))
            DxWordmark(Modifier.padding(top = 22.dp), size = 27.sp)
            Text(
                "Graba tu pantalla en GIF o en video. Activa estos permisos para aprovechar todas las funciones.",
                style = DxType.body.copy(fontSize = 15.sp),
                color = DxColors.InkSoft,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp, start = 12.dp, end = 12.dp),
            )
            PermissionsCard(onboarding = true, modifier = Modifier.padding(top = 22.dp))
            Text(
                "Puedes cambiarlos después en Ajustes",
                style = DxType.sub.copy(fontSize = 13.sp),
                color = DxColors.Muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 12.dp, bottom = 16.dp),
            )
        }
        DxPrimaryButton(
            text = "Empezar",
            onClick = onStart,
            modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 18.dp),
            color = DxColors.Green,
            deep = DxColors.GreenDeep,
        )
    }
}

@Composable
private fun OnboardingHero(modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer()
    val timeStyle = remember { TextStyle(fontFamily = Familjen, fontWeight = FontWeight.Bold, fontSize = 10.sp, color = Color.White) }
    Canvas(modifier.clipToBounds()) {
        val w = size.width
        val h = size.height
        val stroke = 3.dp.toPx()
        val phoneW = w * 0.53f
        val left = (w - phoneW) / 2
        val top = h * 0.04f
        val phoneH = h * 1.2f
        val radius = CornerRadius(phoneW * 0.2f)
        drawRoundRect(Color.White, Offset(left, top), Size(phoneW, phoneH), radius)
        drawRoundRect(DxColors.Ink, Offset(left, top), Size(phoneW, phoneH), radius, style = Stroke(stroke))

        val pillW = phoneW * 0.6f
        val pillH = h * 0.115f
        val pillLeft = left + (phoneW - pillW) / 2
        val pillTop = top + h * 0.05f
        drawRoundRect(Color(0xFF111412), Offset(pillLeft, pillTop), Size(pillW, pillH), CornerRadius(pillH / 2))
        drawCircle(Color(0xFFFF453A), pillH * 0.18f, Offset(pillLeft + pillH * 0.58f, pillTop + pillH / 2))
        val time = measurer.measure("00:04", timeStyle)
        drawText(time, topLeft = Offset(pillLeft + pillW - time.size.width - pillH * 0.45f, pillTop + (pillH - time.size.height) / 2))

        val pad = phoneW * 0.13f
        val cardLeft = left + pad
        val cardW = phoneW - pad * 2
        val cardTop = top + h * 0.25f
        val cardH = h * 0.27f
        drawRoundRect(Color(0xFFD7E6EE), Offset(cardLeft, cardTop), Size(cardW, cardH), CornerRadius(cardW * 0.1f))
        val hill = Path().apply {
            moveTo(cardLeft, cardTop + cardH * 0.8f)
            lineTo(cardLeft + cardW * 0.27f, cardTop + cardH * 0.45f)
            lineTo(cardLeft + cardW * 0.45f, cardTop + cardH * 0.65f)
            lineTo(cardLeft + cardW * 0.7f, cardTop + cardH * 0.3f)
            lineTo(cardLeft + cardW, cardTop + cardH * 0.7f)
            lineTo(cardLeft + cardW, cardTop + cardH)
            lineTo(cardLeft, cardTop + cardH)
            close()
        }
        drawPath(hill, Color(0xFF7FA88A))
        drawCircle(Color(0xFFF2D27A), cardW * 0.07f, Offset(cardLeft + cardW * 0.8f, cardTop + cardH * 0.25f))

        val lineH = h * 0.045f
        drawRoundRect(DxColors.Ink, Offset(cardLeft, cardTop + cardH + h * 0.07f), Size(cardW * 0.66f, lineH), CornerRadius(lineH / 2))
        drawRoundRect(Color(0xFFE3E3DC), Offset(cardLeft, cardTop + cardH + h * 0.16f), Size(cardW * 0.9f, lineH * 0.85f), CornerRadius(lineH / 2))
        drawRoundRect(Color(0xFFF1F1EC), Offset(cardLeft, cardTop + cardH + h * 0.26f), Size(cardW, h * 0.16f), CornerRadius(cardW * 0.1f))
    }
}
