package com.darmix.darmixrec

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.muxer.BufferInfo
import androidx.media3.muxer.FragmentedMp4Muxer
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.ArrayDeque

internal class RecordingClock {
    private var startNs = 0L
    private var pausedNs = 0L
    private var pauseAtNs = 0L
    private var started = false
    private var paused = false

    @Synchronized
    fun start(nowNs: Long) {
        startNs = nowNs
        pausedNs = 0L
        paused = false
        started = true
    }

    @Synchronized
    fun pause(nowNs: Long) {
        if (started && !paused) {
            paused = true
            pauseAtNs = nowNs
        }
    }

    @Synchronized
    fun resume(nowNs: Long) {
        if (started && paused) {
            pausedNs += nowNs - pauseAtNs
            paused = false
        }
    }

    @Synchronized
    fun elapsedNs(atNs: Long): Long = if (started) atNs - startNs - pausedNs else -1L
}

internal fun partialFileFor(output: File): File = File(output.parentFile, output.nameWithoutExtension + ".fmp4")

@OptIn(UnstableApi::class)
internal class MuxerSink(private val output: File, private var expectAudio: Boolean) {
    private class Pending(val isVideo: Boolean, val data: ByteBuffer, val info: MediaCodec.BufferInfo)

    private val partial = partialFileFor(output)
    private var muxer: FragmentedMp4Muxer? = null
    private var videoFormat: MediaFormat? = null
    private var audioFormat: MediaFormat? = null
    private var videoTrack = -1
    private var audioTrack = -1
    private var started = false
    private var closed = false
    private var pendingBytes = 0L
    private val pending = ArrayDeque<Pending>()

    @Synchronized
    fun addVideo(format: MediaFormat) {
        if (videoFormat != null || started) return
        videoFormat = format
        maybeStart()
    }

    @Synchronized
    fun addAudio(format: MediaFormat) {
        if (audioFormat != null || started || !expectAudio) return
        audioFormat = format
        maybeStart()
    }

    @Synchronized
    fun dropAudio() {
        if (started) return
        expectAudio = false
        audioFormat = null
        pending.removeAll { !it.isVideo }
        maybeStart()
    }

    @Synchronized
    fun write(isVideo: Boolean, buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        if (closed) return
        if (!isVideo && audioTrack < 0 && started) return
        if (!started) {
            if (pendingBytes > 96L * 1024 * 1024) return
            val copy = ByteBuffer.allocateDirect(info.size)
            buffer.position(info.offset)
            buffer.limit(info.offset + info.size)
            copy.put(buffer)
            copy.flip()
            val meta = MediaCodec.BufferInfo().apply { set(0, info.size, info.presentationTimeUs, info.flags) }
            pending.add(Pending(isVideo, copy, meta))
            pendingBytes += info.size
            return
        }
        writeSample(if (isVideo) videoTrack else audioTrack, buffer, info)
    }

    private fun writeSample(track: Int, buffer: ByteBuffer, info: MediaCodec.BufferInfo) {
        val m = muxer ?: return
        buffer.position(info.offset)
        buffer.limit(info.offset + info.size)
        val flags = if (info.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0) C.BUFFER_FLAG_KEY_FRAME else 0
        m.writeSampleData(track, buffer, BufferInfo(info.presentationTimeUs, info.size, flags))
    }

    private fun maybeStart() {
        val video = videoFormat ?: return
        if (started || closed || (expectAudio && audioFormat == null)) return
        partial.parentFile?.mkdirs()
        val m = FragmentedMp4Muxer.Builder(FileOutputStream(partial))
            .setSampleCopyingEnabled(true)
            .build()
        muxer = m
        videoTrack = m.addTrack(MediaFormatUtil.createFormatFromMediaFormat(video))
        val audio = audioFormat
        if (expectAudio && audio != null) audioTrack = m.addTrack(MediaFormatUtil.createFormatFromMediaFormat(audio))
        started = true
        while (pending.isNotEmpty()) {
            val p = pending.removeFirst()
            if (!p.isVideo && audioTrack < 0) continue
            writeSample(if (p.isVideo) videoTrack else audioTrack, p.data, p.info)
        }
        pendingBytes = 0L
    }

    private fun closeMuxer() {
        if (closed) return
        closed = true
        try {
            muxer?.close()
        } catch (_: Throwable) {
        }
        muxer = null
        pending.clear()
    }

    @Synchronized
    fun finish(): Boolean {
        val wasStarted = started
        closeMuxer()
        if (!wasStarted) {
            partial.delete()
            return false
        }
        return Mp4Finalizer.finalize(partial, output)
    }

    @Synchronized
    fun discard() {
        closeMuxer()
        partial.delete()
    }
}

internal object Mp4Finalizer {
    private const val BUFFER_BYTES = 8 * 1024 * 1024

    fun finalize(partial: File, output: File): Boolean {
        if (!partial.exists() || partial.length() == 0L) {
            partial.delete()
            return false
        }
        output.delete()
        if (remux(partial, output)) {
            partial.delete()
            return true
        }
        output.delete()
        return partial.renameTo(output) && output.length() > 0
    }

    private fun remux(source: File, target: File): Boolean {
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        var started = false
        var samples = 0
        return try {
            extractor.setDataSource(source.absolutePath)
            val mux = MediaMuxer(target.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            muxer = mux
            val map = IntArray(extractor.trackCount) { -1 }
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                if (!mime.startsWith("video/") && !mime.startsWith("audio/")) continue
                map[i] = mux.addTrack(format)
                extractor.selectTrack(i)
            }
            if (map.none { it >= 0 }) return false
            mux.start()
            started = true
            val buffer = ByteBuffer.allocateDirect(BUFFER_BYTES)
            val info = MediaCodec.BufferInfo()
            while (true) {
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) break
                val track = map.getOrElse(extractor.sampleTrackIndex) { -1 }
                if (track >= 0 && size > 0) {
                    val flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                    info.set(0, size, extractor.sampleTime, flags)
                    mux.writeSampleData(track, buffer, info)
                    samples++
                }
                if (!extractor.advance()) break
            }
            samples > 0
        } catch (_: Throwable) {
            false
        } finally {
            try {
                if (started) muxer?.stop()
            } catch (_: Throwable) {
                samples = 0
            }
            try {
                muxer?.release()
            } catch (_: Throwable) {
            }
            extractor.release()
        }.let { it && samples > 0 && target.length() > 0 }
    }
}

object VideoRecovery {
    fun pending(context: Context): List<File> =
        GifExport.videoDir(context).listFiles { f -> f.extension == "fmp4" }?.sortedByDescending { it.lastModified() }.orEmpty()

    fun recover(context: Context, partials: List<File>): File? {
        val dir = GifExport.videoDir(context)
        var recovered: File? = null
        for (partial in partials) {
            if (!partial.exists()) continue
            if (recovered == null) {
                val output = File(dir, partial.nameWithoutExtension + ".mp4")
                if (Mp4Finalizer.finalize(partial, output)) {
                    recovered = output
                    continue
                }
            }
            partial.delete()
        }
        return recovered
    }
}