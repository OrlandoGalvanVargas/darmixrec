package com.darmix.darmixrec

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.os.Environment
import android.system.Os
import androidx.core.content.FileProvider
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class CaptureKind { GIF, VIDEO }

data class FrameDrop(val targetFps: Int, val realFps: Int) {
    companion object {
        fun measure(targetFps: Int, kept: Int, missed: Int): FrameDrop? {
            val total = kept + missed
            if (targetFps <= 1 || total <= 0 || missed < targetFps) return null
            val ratio = missed.toDouble() / total
            if (ratio < 0.10) return null
            val real = Math.round(targetFps * (1.0 - ratio)).toInt().coerceIn(1, targetFps - 1)
            return FrameDrop(targetFps, real)
        }
    }
}

data class HistoryEntry(
    val id: String,
    val kind: CaptureKind,
    val file: File,
    val createdMs: Long,
    val durationMs: Long,
    val bytes: Long,
    val saved: Boolean,
    val source: String?,
    val drop: FrameDrop? = null,
)

object CaptureHistory {
    const val MAX_ENTRIES = 20
    const val MAX_AGE_DAYS = 7
    const val MAX_TOTAL_BYTES = 2L * 1024 * 1024 * 1024
    private const val MAX_AGE_MS = MAX_AGE_DAYS * 24L * 60 * 60 * 1000
    private const val PREFS = "darmixrec_history"
    private const val KEY = "entries"
    private val lock = Any()

    fun gifDir(context: Context): File = File(context.filesDir, "history/gifs").apply { mkdirs() }

    fun videoDir(context: Context): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: File(context.filesDir, "Movies")
        return File(base, "history").apply { mkdirs() }
    }

    fun add(context: Context, file: File, drop: FrameDrop? = null): File? = try {
        synchronized(lock) {
            val kind = if (file.extension.equals("mp4", ignoreCase = true)) CaptureKind.VIDEO else CaptureKind.GIF
            val target = if (kind == CaptureKind.VIDEO) {
                val moved = File(videoDir(context), file.name)
                if (moved.absolutePath == file.absolutePath) {
                    file
                } else {
                    moved.delete()
                    if (file.renameTo(moved)) moved else if (copy(file, moved)) {
                        file.delete()
                        moved
                    } else {
                        return@synchronized null
                    }
                }
            } else {
                val linked = File(gifDir(context), file.name)
                if (!linkOrCopy(file, linked)) return@synchronized null
                linked
            }
            val entries = load(context).filterNot { it.id == target.name }.toMutableList()
            entries += HistoryEntry(
                id = target.name,
                kind = kind,
                file = target,
                createdMs = System.currentTimeMillis(),
                durationMs = durationOf(target, kind),
                bytes = target.length(),
                saved = false,
                source = if (kind == CaptureKind.GIF) file.absolutePath else null,
                drop = drop,
            )
            store(context, prune(context, entries))
            target
        }
    } catch (_: Throwable) {
        null
    }

    fun entries(context: Context): List<HistoryEntry> = try {
        synchronized(lock) {
            val pruned = prune(context, load(context))
            store(context, pruned)
            pruned.sortedByDescending { it.createdMs }
        }
    } catch (_: Throwable) {
        emptyList()
    }

    fun dropFor(context: Context, file: File): FrameDrop? = try {
        synchronized(lock) {
            val path = file.absolutePath
            load(context).firstOrNull { it.file.absolutePath == path || it.source == path }?.drop
        }
    } catch (_: Throwable) {
        null
    }

    fun latest(context: Context, kind: CaptureKind): File? =
        entries(context).firstOrNull { it.kind == kind && it.file.exists() }?.file

    fun sync(context: Context, file: File) {
        try {
            synchronized(lock) {
                val entries = load(context).map { entry ->
                    when {
                        entry.file.absolutePath == file.absolutePath ->
                            entry.copy(bytes = file.length(), durationMs = durationOf(file, entry.kind))
                        entry.source == file.absolutePath && file.exists() -> {
                            entry.file.delete()
                            if (linkOrCopy(file, entry.file)) {
                                entry.copy(bytes = entry.file.length(), durationMs = durationOf(entry.file, entry.kind), saved = false)
                            } else {
                                entry
                            }
                        }
                        else -> entry
                    }
                }
                store(context, entries)
            }
        } catch (_: Throwable) {
        }
    }

    fun markSaved(context: Context, file: File) {
        try {
            synchronized(lock) {
                val path = file.absolutePath
                val entries = load(context).map {
                    if (it.file.absolutePath == path || it.source == path) it.copy(saved = true) else it
                }
                store(context, entries)
            }
        } catch (_: Throwable) {
        }
    }

    fun delete(context: Context, ids: Collection<String>) {
        try {
            synchronized(lock) {
                val keep = load(context).filter { entry ->
                    if (entry.id in ids) {
                        entry.file.delete()
                        false
                    } else {
                        true
                    }
                }
                store(context, keep)
            }
        } catch (_: Throwable) {
        }
    }

    fun share(context: Context, files: List<File>) {
        if (files.isEmpty()) return
        val authority = context.packageName + ".fileprovider"
        val uris = files.map { FileProvider.getUriForFile(context, authority, it) }
        val allGif = files.all { it.extension.equals("gif", ignoreCase = true) }
        val allVideo = files.all { it.extension.equals("mp4", ignoreCase = true) }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        intent.type = when {
            allGif -> "image/gif"
            allVideo -> "video/mp4"
            else -> "*/*"
        }
        intent.clipData = ClipData.newRawUri(files[0].name, uris[0]).apply {
            uris.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(intent, "Compartir capturas"))
    }

    private fun prune(context: Context, input: List<HistoryEntry>): List<HistoryEntry> {
        val now = System.currentTimeMillis()
        val sorted = input.filter { it.file.exists() }.sortedByDescending { it.createdMs }
        val kept = mutableListOf<HistoryEntry>()
        var total = 0L
        sorted.forEachIndexed { index, entry ->
            val newest = index == 0
            val fits = kept.size < MAX_ENTRIES && now - entry.createdMs <= MAX_AGE_MS && total + entry.bytes <= MAX_TOTAL_BYTES
            if (newest || fits) {
                kept += entry
                total += entry.bytes
            } else {
                entry.file.delete()
            }
        }
        val known = kept.map { it.file.absolutePath }.toSet()
        listOf(gifDir(context), videoDir(context)).forEach { dir ->
            dir.listFiles()?.forEach { if (it.absolutePath !in known) it.delete() }
        }
        return kept
    }

    private fun load(context: Context): List<HistoryEntry> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val o = array.optJSONObject(i) ?: return@mapNotNull null
                val kind = runCatching { CaptureKind.valueOf(o.getString("kind")) }.getOrNull() ?: return@mapNotNull null
                HistoryEntry(
                    id = o.getString("id"),
                    kind = kind,
                    file = File(o.getString("path")),
                    createdMs = o.getLong("created"),
                    durationMs = o.optLong("duration", 0L),
                    bytes = o.optLong("bytes", 0L),
                    saved = o.optBoolean("saved", false),
                    source = o.optString("source").ifBlank { null },
                    drop = if (o.has("dropTarget")) FrameDrop(o.optInt("dropTarget"), o.optInt("dropReal")) else null,
                )
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun store(context: Context, entries: List<HistoryEntry>) {
        val array = JSONArray()
        entries.forEach { e ->
            array.put(
                JSONObject()
                    .put("id", e.id)
                    .put("kind", e.kind.name)
                    .put("path", e.file.absolutePath)
                    .put("created", e.createdMs)
                    .put("duration", e.durationMs)
                    .put("bytes", e.bytes)
                    .put("saved", e.saved)
                    .put("source", e.source ?: "")
                    .apply {
                        e.drop?.let {
                            put("dropTarget", it.targetFps)
                            put("dropReal", it.realFps)
                        }
                    },
            )
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, array.toString()).apply()
    }

    private fun linkOrCopy(source: File, target: File): Boolean {
        target.delete()
        return try {
            Os.link(source.absolutePath, target.absolutePath)
            true
        } catch (_: Throwable) {
            copy(source, target)
        }
    }

    private fun copy(source: File, target: File): Boolean = try {
        source.copyTo(target, overwrite = true)
        true
    } catch (_: Throwable) {
        target.delete()
        false
    }

    private fun durationOf(file: File, kind: CaptureKind): Long = when (kind) {
        CaptureKind.GIF -> GifInfoReader.read(file)?.durationMs ?: 0L
        CaptureKind.VIDEO -> {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            } catch (_: Throwable) {
                0L
            } finally {
                runCatching { retriever.release() }
            }
        }
    }
}
