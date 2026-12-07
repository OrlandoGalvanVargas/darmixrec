package com.darmix.darmixrec

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object GifExport {

    const val MAX_BATCH_GIFS = 10
    const val MAX_BATCH_BYTES = 64L * 1024 * 1024

    private const val ALBUM = "DarmixRec"
    private const val WHATSAPP = "com.whatsapp"
    private const val WHATSAPP_BUSINESS = "com.whatsapp.w4b"
    private const val IO_BUFFER = 64 * 1024

    fun tempDir(context: Context): File = File(context.cacheDir, "gifs").apply { mkdirs() }

    fun tempGifs(context: Context): List<File> =
        tempDir(context).listFiles { f -> f.extension == "gif" }?.sortedBy { it.name }.orEmpty()

    fun videoDir(context: Context): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: File(context.filesDir, "Movies")
        return File(base, "recordings").apply { mkdirs() }
    }

    fun latestVideo(context: Context): File? =
        CaptureHistory.latest(context, CaptureKind.VIDEO)
            ?: videoDir(context).listFiles { f -> f.extension == "mp4" && f.length() > 0 }?.maxByOrNull { it.lastModified() }

    fun saveVideoToGallery(context: Context, file: File, onProgress: (Int) -> Unit): Boolean {
        val ok = if (Build.VERSION.SDK_INT >= 29) saveVideoWithMediaStore(context, file, onProgress) else saveVideoLegacy(context, file, onProgress)
        if (ok) CaptureHistory.markSaved(context, file)
        return ok
    }

    @RequiresApi(29)
    private fun saveVideoWithMediaStore(context: Context, file: File, onProgress: (Int) -> Unit): Boolean {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, file.name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/" + ALBUM)
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        val uri = try {
            resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
        } catch (_: Throwable) {
            null
        } ?: return false
        return try {
            val stream = resolver.openOutputStream(uri) ?: error("sin flujo de salida")
            stream.use { out -> copyWithProgress(file, out, onProgress) }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            true
        } catch (_: Throwable) {
            try {
                resolver.delete(uri, null, null)
            } catch (_: Throwable) {
            }
            false
        }
    }

    private fun saveVideoLegacy(context: Context, file: File, onProgress: (Int) -> Unit): Boolean = try {
        @Suppress("DEPRECATION")
        val movies = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
        val dir = File(movies, ALBUM).apply { mkdirs() }
        val target = uniqueFile(dir, file.name)
        FileOutputStream(target).use { out -> copyWithProgress(file, out, onProgress) }
        MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf("video/mp4"), null)
        true
    } catch (_: Throwable) {
        false
    }

    private fun copyWithProgress(file: File, out: java.io.OutputStream, onProgress: (Int) -> Unit) {
        val total = file.length().coerceAtLeast(1L)
        val buffer = ByteArray(1024 * 1024)
        var copied = 0L
        var lastPercent = -1
        file.inputStream().use { input ->
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                copied += n
                val percent = (copied * 100 / total).toInt()
                if (percent != lastPercent) {
                    lastPercent = percent
                    onProgress(percent)
                }
            }
        }
    }

    fun sendVideoToWhatsApp(context: Context, file: File): String? {
        val uri = uriFor(context, file)
        for (pkg in listOf(WHATSAPP, WHATSAPP_BUSINESS)) {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "video/mp4"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(file.name, uri)
                setPackage(pkg)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            try {
                context.startActivity(intent)
                return null
            } catch (_: ActivityNotFoundException) {
            }
        }
        return "WhatsApp no está instalado."
    }

    fun shareVideo(context: Context, file: File) {
        val uri = uriFor(context, file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Compartir video"))
    }

    fun clearTemp(context: Context) {
        tempDir(context).listFiles()?.forEach { it.delete() }
    }

    fun needsLegacyStoragePermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < 29 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED

    fun saveToGallery(context: Context, file: File): Boolean =
        if (Build.VERSION.SDK_INT >= 29) saveWithMediaStore(context, file) else saveLegacy(context, file)

    fun saveAllToGallery(context: Context, gifs: List<File>): Int = gifs.count { gif ->
        saveToGallery(context, gif).also { ok -> if (ok) CaptureHistory.markSaved(context, gif) }
    }

    @RequiresApi(29)
    private fun saveWithMediaStore(context: Context, file: File): Boolean {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, file.name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/gif")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + ALBUM)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = try {
            resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
        } catch (_: Throwable) {
            null
        } ?: return false
        return try {
            val stream = resolver.openOutputStream(uri) ?: error("sin flujo de salida")
            stream.use { out -> file.inputStream().use { it.copyTo(out, IO_BUFFER) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            true
        } catch (_: Throwable) {
            try {
                resolver.delete(uri, null, null)
            } catch (_: Throwable) {
            }
            false
        }
    }

    private fun saveLegacy(context: Context, file: File): Boolean = try {
        @Suppress("DEPRECATION")
        val pictures = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES)
        val dir = File(pictures, ALBUM).apply { mkdirs() }
        val target = uniqueFile(dir, file.name)
        file.copyTo(target)
        MediaScannerConnection.scanFile(context, arrayOf(target.absolutePath), arrayOf("image/gif"), null)
        true
    } catch (_: Throwable) {
        false
    }

    private fun uniqueFile(dir: File, name: String): File {
        var candidate = File(dir, name)
        var n = 1
        while (candidate.exists()) {
            candidate = File(dir, "${name.substringBeforeLast('.')}_$n.${name.substringAfterLast('.')}")
            n++
        }
        return candidate
    }

    private fun uriFor(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, context.packageName + ".fileprovider", file)

    fun buildZip(context: Context, gifs: List<File>): File {
        require(gifs.isNotEmpty()) { "No hay GIF para enviar." }
        val dir = tempDir(context)
        dir.listFiles { f -> f.extension == "zip" }?.forEach { it.delete() }
        val zipName = if (gifs.size == 1) {
            gifs[0].nameWithoutExtension + ".zip"
        } else {
            "DarmixRec_conjunto_${gifs.size}gifs_" +
                SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".zip"
        }
        val zip = File(dir, zipName)
        ZipOutputStream(BufferedOutputStream(FileOutputStream(zip), IO_BUFFER)).use { out ->
            out.setMethod(ZipOutputStream.STORED)
            for (gif in gifs) {
                val length = gif.length()
                val entry = ZipEntry(gif.name).apply {
                    method = ZipEntry.STORED
                    size = length
                    compressedSize = length
                    crc = crcOf(gif)
                }
                out.putNextEntry(entry)
                gif.inputStream().use { it.copyTo(out, IO_BUFFER) }
                out.closeEntry()
            }
        }
        return zip
    }

    private fun crcOf(file: File): Long {
        val crc = CRC32()
        val buffer = ByteArray(IO_BUFFER)
        file.inputStream().use { input ->
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                crc.update(buffer, 0, n)
            }
        }
        return crc.value
    }

    fun sendToWhatsApp(context: Context, zip: File): String? {
        val uri = uriFor(context, zip)
        for (pkg in listOf(WHATSAPP, WHATSAPP_BUSINESS)) {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri(zip.name, uri)
                setPackage(pkg)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            try {
                context.startActivity(intent)
                return null
            } catch (_: ActivityNotFoundException) {
            }
        }
        return "WhatsApp no está instalado."
    }

    fun shareGeneric(context: Context, gifs: List<File>) {
        if (gifs.isEmpty()) return
        val uris = gifs.map { uriFor(context, it) }
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        }
        intent.type = "image/gif"
        intent.clipData = ClipData.newRawUri(gifs[0].name, uris[0]).apply {
            uris.drop(1).forEach { addItem(ClipData.Item(it)) }
        }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(intent, "Compartir GIF"))
    }
}
