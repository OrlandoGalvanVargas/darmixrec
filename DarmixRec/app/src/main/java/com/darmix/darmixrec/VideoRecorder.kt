package com.darmix.darmixrec

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.view.Surface
import androidx.core.content.ContextCompat
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

internal class AudioPipeline(
    private val context: Context,
    private val projection: MediaProjection?,
    private val source: AudioSource,
    private val muxer: MuxerSink,
    private val clock: RecordingClock,
) {
    private companion object {
        const val SAMPLE_RATE = 48_000
        const val FRAMES = 1024
        const val BITRATE = 192_000
        const val BUFFER_NS = FRAMES * 1_000_000_000L / SAMPLE_RATE
        const val SNAP_US = 200_000.0
        const val MAX_SLEW_US = 400.0
        const val SLEW_GAIN = 0.02
    }

    private val timestamp = AudioTimestamp()
    private var timestampFailures = 0

    private var internal: AudioRecord? = null
    private var mic: AudioRecord? = null
    private var codec: MediaCodec? = null
    private var thread: Thread? = null
    @Volatile private var running = false
    @Volatile var paused = false

    var warning: String? = null
        private set

    @SuppressLint("MissingPermission")
    fun prepare(): Boolean {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            warning = "Sin permiso de micrófono: el video se grabó sin audio."
            return false
        }
        if (source.usesInternal) {
            internal = if (Build.VERSION.SDK_INT >= 29 && projection != null) {
                try {
                    val config = AudioPlaybackCaptureConfiguration.Builder(projection)
                        .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                        .addMatchingUsage(AudioAttributes.USAGE_GAME)
                        .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                        .build()
                    AudioRecord.Builder()
                        .setAudioPlaybackCaptureConfig(config)
                        .setAudioFormat(pcmFormat(AudioFormat.CHANNEL_IN_STEREO))
                        .setBufferSizeInBytes(bufferSize(AudioFormat.CHANNEL_IN_STEREO))
                        .build()
                        .takeIf { it.state == AudioRecord.STATE_INITIALIZED }
                } catch (_: Throwable) {
                    null
                }
            } else {
                null
            }
            if (internal == null) warning = "No se pudo capturar el audio interno en este teléfono."
        }
        if (source.usesMic) {
            mic = try {
                AudioRecord.Builder()
                    .setAudioSource(MediaRecorder.AudioSource.MIC)
                    .setAudioFormat(pcmFormat(AudioFormat.CHANNEL_IN_MONO))
                    .setBufferSizeInBytes(bufferSize(AudioFormat.CHANNEL_IN_MONO))
                    .build()
                    .takeIf { it.state == AudioRecord.STATE_INITIALIZED }
            } catch (_: Throwable) {
                null
            }
            if (mic == null) warning = "No se pudo abrir el micrófono."
        }
        if (internal == null && mic == null) return false
        return try {
            val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, SAMPLE_RATE, 2).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, BITRATE)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, FRAMES * 4 * 2)
            }
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC).apply {
                configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                start()
            }
            true
        } catch (_: Throwable) {
            warning = "No se pudo iniciar el codificador de audio."
            releaseRecords()
            false
        }
    }

    fun start() {
        running = true
        internal?.startRecording()
        mic?.startRecording()
        thread = Thread({ loop() }, "DarmixRec-audio").apply {
            priority = Thread.MAX_PRIORITY
            start()
        }
    }

    fun stop() {
        running = false
        for (r in listOf(internal, mic)) {
            try {
                r?.stop()
            } catch (_: Throwable) {
            }
        }
        thread?.join(4000)
        thread = null
        releaseRecords()
        try {
            codec?.stop()
        } catch (_: Throwable) {
        }
        try {
            codec?.release()
        } catch (_: Throwable) {
        }
        codec = null
    }

    private fun captureTimeNs(record: AudioRecord, framePosition: Long, readDoneNs: Long): Long {
        if (timestampFailures < 50) {
            val ok = try {
                record.getTimestamp(timestamp, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS && timestamp.nanoTime > 0
            } catch (_: Throwable) {
                false
            }
            if (ok) {
                timestampFailures = 0
                return timestamp.nanoTime + (framePosition - timestamp.framePosition) * 1_000_000_000L / SAMPLE_RATE
            }
            timestampFailures++
        }
        return readDoneNs - BUFFER_NS
    }

    private fun loop() {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val c = codec ?: return
        val info = MediaCodec.BufferInfo()
        val internalBuf = ShortArray(FRAMES * 2)
        val micBuf = ShortArray(FRAMES)
        val mixed = ShortArray(FRAMES * 2)
        val master = internal ?: mic ?: return
        var masterFrames = 0L
        var queuedFrames = 0L
        var offsetUs = 0.0
        var anchored = false
        var lastPtsUs = -1L
        try {
            while (running) {
                val gotInternal = internal?.let { readFully(it, internalBuf) } ?: false
                val gotMic = mic?.let { readFully(it, micBuf) } ?: false
                val captureNs = captureTimeNs(master, masterFrames, System.nanoTime())
                masterFrames += FRAMES
                if (paused) {
                    drain(c, info, false)
                    continue
                }
                val elapsedNs = clock.elapsedNs(captureNs)
                if (elapsedNs < 0) {
                    drain(c, info, false)
                    continue
                }
                val measuredUs = elapsedNs / 1000.0
                val nominalUs = queuedFrames * 1_000_000.0 / SAMPLE_RATE
                val error = measuredUs - (nominalUs + offsetUs)
                if (!anchored || abs(error) > SNAP_US) {
                    offsetUs = measuredUs - nominalUs
                    anchored = true
                } else {
                    offsetUs += (error * SLEW_GAIN).coerceIn(-MAX_SLEW_US, MAX_SLEW_US)
                }
                var ptsUs = (nominalUs + offsetUs).toLong()
                if (ptsUs <= lastPtsUs) ptsUs = lastPtsUs + 1
                lastPtsUs = ptsUs
                for (i in 0 until FRAMES) {
                    val m = if (gotMic) micBuf[i].toInt() else 0
                    val l = (if (gotInternal) internalBuf[2 * i].toInt() else 0) + m
                    val r = (if (gotInternal) internalBuf[2 * i + 1].toInt() else 0) + m
                    mixed[2 * i] = l.coerceIn(-32768, 32767).toShort()
                    mixed[2 * i + 1] = r.coerceIn(-32768, 32767).toShort()
                }
                val index = c.dequeueInputBuffer(10_000)
                if (index >= 0) {
                    val input = c.getInputBuffer(index) ?: continue
                    input.clear()
                    input.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(mixed)
                    c.queueInputBuffer(index, 0, FRAMES * 4, ptsUs, 0)
                    queuedFrames += FRAMES
                }
                drain(c, info, false)
            }
            val index = c.dequeueInputBuffer(20_000)
            if (index >= 0) {
                c.queueInputBuffer(index, 0, 0, max(lastPtsUs, 0L) + BUFFER_NS / 1000, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            }
            drain(c, info, true)
        } catch (_: Throwable) {
            muxer.dropAudio()
        }
    }

    private fun readFully(record: AudioRecord, buffer: ShortArray): Boolean {
        var offset = 0
        while (offset < buffer.size && running) {
            val n = record.read(buffer, offset, buffer.size - offset)
            if (n <= 0) return offset > 0
            offset += n
        }
        return offset == buffer.size
    }

    private fun drain(c: MediaCodec, info: MediaCodec.BufferInfo, untilEos: Boolean) {
        val deadline = System.nanoTime() + 2_000_000_000L
        while (true) {
            val index = c.dequeueOutputBuffer(info, if (untilEos) 10_000 else 0)
            when {
                index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> muxer.addAudio(c.outputFormat)
                index >= 0 -> {
                    val out = c.getOutputBuffer(index)
                    if (out != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        muxer.write(false, out, info)
                    }
                    c.releaseOutputBuffer(index, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                }
                else -> if (!untilEos || System.nanoTime() > deadline) return
            }
        }
    }

    private fun pcmFormat(channelMask: Int): AudioFormat =
        AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(channelMask)
            .build()

    private fun bufferSize(channelMask: Int): Int {
        val min = AudioRecord.getMinBufferSize(SAMPLE_RATE, channelMask, AudioFormat.ENCODING_PCM_16BIT)
        return max(min * 2, FRAMES * 4 * 8)
    }

    private fun releaseRecords() {
        for (r in listOf(internal, mic)) {
            try {
                r?.stop()
            } catch (_: Throwable) {
            }
            try {
                r?.release()
            } catch (_: Throwable) {
            }
        }
        internal = null
        mic = null
    }
}

class VideoRecorder(
    private val context: Context,
    private val projection: MediaProjection?,
    private val output: File,
    private val inW: Int,
    private val inH: Int,
    private val srcLeft: Int,
    private val srcTop: Int,
    private val srcW: Int,
    private val srcH: Int,
    private val fps: Int,
    private val quality: VideoQuality,
    private val codecChoice: VideoCodecChoice,
    private val audioSource: AudioSource,
    private val maskProvider: () -> GlMask?,
    private val onFirstFrame: () -> Unit,
) {
    private val codecThread = HandlerThread("DarmixRec-codec").apply { start() }
    private val codecHandler = Handler(codecThread.looper)
    private var codec: MediaCodec? = null
    private var encoderSurface: Surface? = null
    private var compositor: GlCompositor? = null
    private var audio: AudioPipeline? = null
    private val clock = RecordingClock()
    private lateinit var muxer: MuxerSink
    private val videoDone = CountDownLatch(1)
    @Volatile private var codecError: Throwable? = null

    internal var plan: EncoderPlan? = null
        private set

    val warning: String? get() = audio?.warning ?: audioWarning
    private var audioWarning: String? = null

    val inputSurface: Surface get() = compositor!!.inputSurface

    fun prepare() {
        val p = EncoderPlanner.plan(srcW, srcH, fps, quality, codecChoice)
            ?: error("el teléfono no tiene un codificador de video compatible con esta resolución")
        plan = p

        var expectAudio = false
        if (audioSource != AudioSource.NONE) {
            val tentative = MuxerSink(output, true)
            val pipeline = AudioPipeline(context, projection, audioSource, tentative, clock)
            if (pipeline.prepare()) {
                audio = pipeline
                muxer = tentative
                expectAudio = true
            } else {
                audioWarning = pipeline.warning
                tentative.discard()
            }
        }
        if (!expectAudio) muxer = MuxerSink(output, false)

        val c = createCodec(p)
        codec = c
        val surface = c.createInputSurface()
        encoderSurface = surface
        c.start()

        val scale = minOf(p.width.toDouble() / srcW, p.height.toDouble() / srcH)
        val regionW = p.width / scale
        val regionH = p.height / scale
        val left = srcLeft + (srcW - regionW) / 2.0
        val top = srcTop + (srcH - regionH) / 2.0
        val crop = floatArrayOf(
            (left / inW).toFloat(),
            (1.0 - (top + regionH) / inH).toFloat(),
            ((left + regionW) / inW).toFloat(),
            (1.0 - top / inH).toFloat(),
        )
        compositor = GlCompositor(surface, inW, inH, p.width, p.height, crop, p.fps, clock, maskProvider, onFirstFrame).also { it.init() }
    }

    private fun createCodec(p: EncoderPlan): MediaCodec {
        var last: Throwable? = null
        for (minimal in listOf(false, true)) {
            val c = try {
                MediaCodec.createByCodecName(p.codecName)
            } catch (e: Throwable) {
                last = e
                continue
            }
            try {
                c.setCallback(callback, codecHandler)
                c.configure(EncoderPlanner.format(p, minimal), null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                return c
            } catch (e: Throwable) {
                last = e
                c.release()
            }
        }
        throw IllegalStateException("no se pudo configurar el codificador: ${last?.message}")
    }

    private val callback = object : MediaCodec.Callback() {
        override fun onInputBufferAvailable(codec: MediaCodec, index: Int) = Unit

        override fun onOutputBufferAvailable(codec: MediaCodec, index: Int, info: MediaCodec.BufferInfo) {
            try {
                val out = codec.getOutputBuffer(index)
                if (out != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                    muxer.write(true, out, info)
                }
                codec.releaseOutputBuffer(index, false)
            } catch (e: Throwable) {
                codecError = e
            }
            if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) videoDone.countDown()
        }

        override fun onError(codec: MediaCodec, e: MediaCodec.CodecException) {
            codecError = e
            videoDone.countDown()
        }

        override fun onOutputFormatChanged(codec: MediaCodec, format: MediaFormat) {
            muxer.addVideo(format)
        }
    }

    fun start() {
        clock.start(System.nanoTime())
        compositor?.start()
        audio?.start()
    }

    fun pause() {
        clock.pause(System.nanoTime())
        audio?.paused = true
        compositor?.pause()
    }

    fun resume() {
        clock.resume(System.nanoTime())
        audio?.paused = false
        compositor?.resume()
    }

    val framesRendered: Int get() = compositor?.framesRendered ?: 0

    val framesMissed: Int get() = compositor?.framesMissed ?: 0

    val targetFps: Int get() = plan?.fps ?: fps

    fun finish(): Int {
        val frames = framesRendered
        compositor?.stop()
        try {
            codec?.signalEndOfInputStream()
        } catch (_: Throwable) {
            videoDone.countDown()
        }
        audio?.stop()
        videoDone.await(6, TimeUnit.SECONDS)
        val ok = if (::muxer.isInitialized) muxer.finish() else false
        release()
        codecError?.let { if (!ok) throw IllegalStateException(it.message ?: "error del codificador") }
        if (!ok || frames == 0) error("no se capturó ningún cuadro")
        return frames
    }

    fun release() {
        compositor?.release()
        compositor = null
        try {
            codec?.stop()
        } catch (_: Throwable) {
        }
        try {
            codec?.release()
        } catch (_: Throwable) {
        }
        codec = null
        encoderSurface?.release()
        encoderSurface = null
        audio?.stop()
        audio = null
        codecThread.quitSafely()
    }

    fun abort() {
        try {
            compositor?.stop()
        } catch (_: Throwable) {
        }
        audio?.stop()
        if (::muxer.isInitialized) muxer.discard()
        release()
    }

    companion object {
        fun estimateMbPerMinute(width: Int, height: Int, fps: Int, quality: VideoQuality, hevc: Boolean): Int {
            val bps = width.toDouble() * height * fps * quality.bitsPerPixel * (if (hevc) 1.0 else 1.5) + 192_000
            return (bps * 60 / 8 / 1024 / 1024).roundToInt()
        }
    }
}
