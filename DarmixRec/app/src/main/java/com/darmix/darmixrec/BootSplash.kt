package com.darmix.darmixrec

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

object AppBoot {
    val ready = MutableStateFlow(false)
    @Volatile var overlayDone = false
}

private val SplashBackground = Color(0xFFECEBE7)
private val FrameSize = 288.dp
private val SphereSize = 39.4.dp
private val SphereRestX = 3.4.dp
private val OrbitCenterX = 2.8.dp
private val OrbitCenterY = 0.7.dp
private val OrbitRadius = 92.dp
private const val QUICK_START_MS = 450L
private const val LAP_MS = 1150

@Composable
fun BootOverlay(onFinished: () -> Unit) {
    val ready by AppBoot.ready.collectAsState()
    val readyState = rememberUpdatedState(ready)
    val finish by rememberUpdatedState(onFinished)
    val out = remember { Animatable(0f) }
    val angle = remember { Animatable(0f) }
    val press = remember { Animatable(1f) }
    val grow = remember { Animatable(1f) }
    val fade = remember { Animatable(1f) }

    LaunchedEffect(Unit) {
        val quick = withTimeoutOrNull(QUICK_START_MS) { snapshotFlow { readyState.value }.first { it } } != null
        if (!quick) {
            val spin: Job = launch {
                while (true) {
                    angle.animateTo(angle.value + 360f, tween(LAP_MS, easing = LinearEasing))
                }
            }
            out.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
            snapshotFlow { readyState.value }.first { it }
            spin.cancel()
            val target = ceil(angle.value / 360f) * 360f
            val remaining = ((target - angle.value) / 360f * LAP_MS).toInt().coerceAtLeast(120)
            angle.animateTo(target, tween(remaining, easing = LinearOutSlowInEasing))
            out.animateTo(0f, tween(320, easing = FastOutSlowInEasing))
        }
        press.animateTo(0.9f, tween(120, easing = FastOutSlowInEasing))
        launch { press.animateTo(1f, tween(320, easing = FastOutSlowInEasing)) }
        launch { grow.animateTo(1.35f, tween(340, easing = FastOutSlowInEasing)) }
        fade.animateTo(0f, tween(340, easing = LinearEasing))
        finish()
    }

    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fade.value }
            .background(SplashBackground)
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown().consume()
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        val scale = press.value * grow.value
        Box(
            Modifier
                .size(FrameSize)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
            contentAlignment = Alignment.Center,
        ) {
            Image(painterResource(R.drawable.boot_d), contentDescription = null, modifier = Modifier.size(FrameSize))
            val o = out.value
            val radians = angle.value * PI.toFloat() / 180f
            val orbitX = OrbitCenterX + OrbitRadius * cos(radians)
            val orbitY = OrbitCenterY + OrbitRadius * sin(radians)
            val x = SphereRestX + (orbitX - SphereRestX) * o
            val y = orbitY * o
            val depth = 1f + 0.12f * o * sin(radians)
            Box(
                Modifier
                    .offset(x = x + 5.dp * o, y = y + 9.dp * o)
                    .size(SphereSize * 0.8f)
                    .graphicsLayer {
                        alpha = 0.22f * o
                        scaleX = depth
                        scaleY = depth * 0.7f
                    }
                    .blur(8.dp)
                    .background(Color(0xFF1C211E), CircleShape),
            )
            Image(
                painterResource(R.drawable.boot_sphere),
                contentDescription = null,
                modifier = Modifier
                    .offset(x = x, y = y)
                    .size(SphereSize)
                    .graphicsLayer {
                        scaleX = depth
                        scaleY = depth
                    },
            )
        }
    }
}
