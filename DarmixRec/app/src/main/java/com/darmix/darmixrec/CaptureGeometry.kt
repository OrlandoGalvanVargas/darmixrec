package com.darmix.darmixrec

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class BarInsets(val top: Int, val bottom: Int, val left: Int, val right: Int)

data class CaptureGeometry(
    val contentW: Int,
    val contentH: Int,
    val vdW: Int,
    val vdH: Int,
    val srcLeft: Int,
    val srcTop: Int,
    val srcW: Int,
    val srcH: Int,
    val outW: Int,
    val outH: Int,
) {
    val isPortrait: Boolean get() = contentH >= contentW

    companion object {
        const val MIN_SIDE = 16

        fun compute(
            baseW: Int,
            baseH: Int,
            orientation: GifOrientation,
            requestedShortSide: Int,
            insets: BarInsets?,
            supersample: Boolean = true,
        ): CaptureGeometry {
            var cw = max(baseW, MIN_SIDE)
            var ch = max(baseH, MIN_SIDE)
            val swap = when (orientation) {
                GifOrientation.AUTO -> false
                GifOrientation.VERTICAL -> cw > ch
                GifOrientation.HORIZONTAL -> ch > cw
            }
            if (swap) {
                val t = cw
                cw = ch
                ch = t
            }
            val shortSide = min(cw, ch)
            val targetShort = (if (requestedShortSide <= 0) shortSide else min(requestedShortSide, shortSide))
                .coerceAtLeast(MIN_SIDE)
            val factor = targetShort.toDouble() / shortSide
            val vdFactor = if (supersample) min(1.0, 2.0 * factor) else factor
            val vdW = max(MIN_SIDE, (cw * vdFactor).roundToInt())
            val vdH = max(MIN_SIDE, (ch * vdFactor).roundToInt())

            var top = 0
            var bottom = 0
            var left = 0
            var right = 0
            if (insets != null) {
                top = (insets.top * vdFactor).roundToInt().coerceAtLeast(0)
                bottom = (insets.bottom * vdFactor).roundToInt().coerceAtLeast(0)
                left = (insets.left * vdFactor).roundToInt().coerceAtLeast(0)
                right = (insets.right * vdFactor).roundToInt().coerceAtLeast(0)
            }
            if (vdW - left - right < MIN_SIDE) {
                left = 0
                right = 0
            }
            if (vdH - top - bottom < MIN_SIDE) {
                top = 0
                bottom = 0
            }
            val srcW = vdW - left - right
            val srcH = vdH - top - bottom
            val outScale = factor / vdFactor
            return CaptureGeometry(
                contentW = cw,
                contentH = ch,
                vdW = vdW,
                vdH = vdH,
                srcLeft = left,
                srcTop = top,
                srcW = srcW,
                srcH = srcH,
                outW = max(1, (srcW * outScale).roundToInt()),
                outH = max(1, (srcH * outScale).roundToInt()),
            )
        }
    }
}