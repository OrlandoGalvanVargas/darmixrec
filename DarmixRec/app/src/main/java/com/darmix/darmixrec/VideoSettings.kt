package com.darmix.darmixrec

import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.os.Build
import kotlin.math.max
import kotlin.math.roundToInt

enum class CaptureMode { GIF, VIDEO }

enum class VideoResolution(val label: String, val shortSide: Int) {
    P720("720p", 720),
    P1080("1080p", 1080),
    P1440("1440p", 1440),
    ORIGINAL("Original", 0),
}

enum class VideoQuality(val label: String, val description: String, val bitsPerPixel: Double) {
    ALTA(
        "Alta",
        "Máxima nitidez para YouTube y juegos con mucho movimiento. Archivo más pesado.",
        0.12,
    ),
    EQUILIBRADA(
        "Equilibrada",
        "Nítido en tutoriales y navegación con un peso moderado. Recomendada.",
        0.075,
    ),
    LIGERA(
        "Ligera",
        "Prioriza un archivo pequeño para compartir. Puede perder detalle en escenas rápidas.",
        0.045,
    ),
}

enum class VideoCodecChoice(val label: String, val description: String) {
    AUTO(
        "H.265 (HEVC)",
        "Cerca de la mitad de peso que H.264 con la misma calidad. Si el teléfono no lo admite, usa H.264.",
    ),
    H264(
        "H.264",
        "Compatible con cualquier editor o reproductor, a cambio de más peso.",
    ),
}

enum class AudioSource(val label: String, val description: String, val usesInternal: Boolean, val usesMic: Boolean) {
    NONE("Sin audio", "El video no lleva sonido.", false, false),
    INTERNAL(
        "Audio interno",
        "El sonido de juegos y videos (Android 10 o mayor). Algunas apps bloquean la captura de su audio.",
        true,
        false,
    ),
    MIC("Micrófono", "Tu voz y el sonido del entorno.", false, true),
    BOTH(
        "Interno + micrófono",
        "Sonido del teléfono y tu voz mezclados, ideal para comentar partidas o tutoriales.",
        true,
        true,
    ),
}

val VIDEO_DURATION_MINUTES = listOf(0, 1, 3, 5, 10, 30)

internal data class EncoderPlan(
    val codecName: String,
    val mime: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val bitrate: Int,
    val profile: Int?,
    val level: Int?,
    val vbr: Boolean,
)

internal object EncoderPlanner {
    private val scales = doubleArrayOf(1.0, 0.9, 0.8, 0.75, 2.0 / 3.0, 0.5)

    fun plan(srcW: Int, srcH: Int, fps: Int, quality: VideoQuality, choice: VideoCodecChoice): EncoderPlan? {
        val mimes = when (choice) {
            VideoCodecChoice.AUTO -> listOf(MediaFormat.MIMETYPE_VIDEO_HEVC, MediaFormat.MIMETYPE_VIDEO_AVC)
            VideoCodecChoice.H264 -> listOf(MediaFormat.MIMETYPE_VIDEO_AVC)
        }
        val fpsCandidates = listOf(fps, 60, 30).filter { it <= fps }.distinct()
        val encoders = mimes.associateWith { encodersFor(it) }
        for (scale in scales) {
            for (f in fpsCandidates) {
                for (mime in mimes) {
                    for (info in encoders[mime].orEmpty()) {
                        val caps = try {
                            info.getCapabilitiesForType(mime)
                        } catch (_: Throwable) {
                            continue
                        }
                        val video = caps.videoCapabilities ?: continue
                        val alignW = max(2, video.widthAlignment)
                        val alignH = max(2, video.heightAlignment)
                        val w = alignDown((srcW * scale).roundToInt(), alignW)
                        val h = alignDown((srcH * scale).roundToInt(), alignH)
                        if (w < 64 || h < 64) continue
                        if (!video.isSizeSupported(w, h)) continue
                        if (!video.areSizeAndRateSupported(w, h, f.toDouble())) continue
                        return build(info, caps, video, mime, w, h, f, quality)
                    }
                }
            }
        }
        return null
    }

    private fun build(
        info: MediaCodecInfo,
        caps: MediaCodecInfo.CodecCapabilities,
        video: MediaCodecInfo.VideoCapabilities,
        mime: String,
        w: Int,
        h: Int,
        fps: Int,
        quality: VideoQuality,
    ): EncoderPlan {
        val efficiency = if (mime == MediaFormat.MIMETYPE_VIDEO_AVC) 1.5 else 1.0
        val raw = w.toDouble() * h * fps * quality.bitsPerPixel * efficiency
        val range = video.bitrateRange
        val bitrate = raw.toLong().coerceIn(range.lower.toLong(), range.upper.toLong()).toInt()
        val vbr = caps.encoderCapabilities?.isBitrateModeSupported(MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR) == true
        var profile: Int? = null
        var level: Int? = null
        val wanted = when (mime) {
            MediaFormat.MIMETYPE_VIDEO_AVC -> MediaCodecInfo.CodecProfileLevel.AVCProfileHigh
            MediaFormat.MIMETYPE_VIDEO_HEVC -> MediaCodecInfo.CodecProfileLevel.HEVCProfileMain
            else -> null
        }
        if (wanted != null) {
            val levels = caps.profileLevels.filter { it.profile == wanted }
            if (levels.isNotEmpty()) {
                profile = wanted
                level = levels.maxOf { it.level }
            }
        }
        return EncoderPlan(info.name, mime, w, h, fps, bitrate, profile, level, vbr)
    }

    private fun encodersFor(mime: String): List<MediaCodecInfo> {
        val all = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { info ->
            info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
        }
        val hardware = all.filter { isHardware(it) }
        return if (mime == MediaFormat.MIMETYPE_VIDEO_AVC) hardware + all.filterNot { isHardware(it) } else hardware
    }

    private fun isHardware(info: MediaCodecInfo): Boolean =
        if (Build.VERSION.SDK_INT >= 29) {
            info.isHardwareAccelerated
        } else {
            val name = info.name.lowercase()
            !name.startsWith("omx.google.") && !name.startsWith("c2.android.") && !name.contains("sw")
        }

    private fun alignDown(value: Int, alignment: Int): Int = value - value % alignment

    fun format(plan: EncoderPlan, minimal: Boolean): MediaFormat =
        MediaFormat.createVideoFormat(plan.mime, plan.width, plan.height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, plan.bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, plan.fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 10)
            if (!minimal) {
                if (plan.vbr) {
                    setInteger(MediaFormat.KEY_BITRATE_MODE, MediaCodecInfo.EncoderCapabilities.BITRATE_MODE_VBR)
                }
                if (plan.profile != null && plan.level != null) {
                    setInteger(MediaFormat.KEY_PROFILE, plan.profile)
                    setInteger(MediaFormat.KEY_LEVEL, plan.level)
                }
                setInteger(MediaFormat.KEY_PRIORITY, 0)
                if (Build.VERSION.SDK_INT >= 29) setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
                setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
                setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
                setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            }
        }
}