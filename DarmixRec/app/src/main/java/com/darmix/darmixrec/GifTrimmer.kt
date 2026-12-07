package com.darmix.darmixrec

import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

class GifTrimException(message: String) : IOException(message)

class GifFrameRef(
    val gceStart: Int,
    val gceEnd: Int,
    val imageStart: Int,
    val imageEnd: Int,
    val x: Int,
    val y: Int,
    val w: Int,
    val h: Int,
    val delayCs: Int,
    val disposal: Int,
    val transparent: Int,
    val tableOffset: Int,
    val tableEntries: Int,
    val interlaced: Boolean,
    val dataOffset: Int,
) {
    val bytes: Int get() = (if (gceStart >= 0) gceEnd - gceStart else 0) + imageEnd - imageStart
}

class GifFrameIndex private constructor(
    val data: ByteArray,
    val width: Int,
    val height: Int,
    val prefix: ByteArray,
    val frames: List<GifFrameRef>,
    val globalTableOffset: Int,
    val globalTableEntries: Int,
) {
    val startsCs: LongArray = LongArray(frames.size + 1).also { s ->
        for (i in frames.indices) s[i + 1] = s[i] + displayCs(frames[i].delayCs)
    }

    val usesRestorePrevious: Boolean = frames.any { it.disposal == 3 }

    companion object {
        fun displayCs(delayCs: Int): Int = if (delayCs < 2) 10 else delayCs

        fun parse(file: File): GifFrameIndex = parse(file.readBytes())

        fun parse(data: ByteArray): GifFrameIndex {
            if (data.size < 13) throw GifTrimException("Archivo GIF incompleto")
            val sig = String(data, 0, 6, Charsets.US_ASCII)
            if (sig != "GIF89a" && sig != "GIF87a") throw GifTrimException("No es un archivo GIF")
            val width = u16(data, 6)
            val height = u16(data, 8)
            if (width <= 0 || height <= 0) throw GifTrimException("Dimensiones inválidas")
            val packed = data[10].toInt() and 0xFF
            var pos = 13
            var gctOffset = -1
            var gctEntries = 0
            if (packed and 0x80 != 0) {
                gctOffset = 13
                gctEntries = 2 shl (packed and 7)
                pos += gctEntries * 3
            }
            val prefix = ByteArrayOutputStream()
            prefix.write(data, 0, pos)
            val frames = ArrayList<GifFrameRef>()
            var gceStart = -1
            var gceEnd = -1
            var delay = 0
            var disposal = 0
            var transparent = -1
            while (pos < data.size) {
                when (data[pos].toInt() and 0xFF) {
                    0x21 -> {
                        val start = pos
                        val label = byteAt(data, pos + 1)
                        pos += 2
                        if (label == 0xF9) {
                            val size = byteAt(data, pos)
                            if (size >= 4) {
                                val p = byteAt(data, pos + 1)
                                disposal = (p shr 2) and 7
                                delay = u16(data, pos + 2)
                                transparent = if (p and 1 != 0) byteAt(data, pos + 4) else -1
                            }
                            pos = skipBlocks(data, pos)
                            gceStart = start
                            gceEnd = pos
                        } else if (label == 0xFF) {
                            val size = byteAt(data, pos)
                            val id = if (pos + 1 + size <= data.size) String(data, pos + 1, minOf(size, 11), Charsets.US_ASCII) else ""
                            pos = skipBlocks(data, pos)
                            if (frames.isEmpty() && (id == "NETSCAPE2.0" || id == "ANIMEXTS1.0")) prefix.write(data, start, pos - start)
                        } else {
                            pos = skipBlocks(data, pos)
                        }
                    }
                    0x2C -> {
                        if (pos + 10 > data.size) break
                        val start = pos
                        val fx = u16(data, pos + 1)
                        val fy = u16(data, pos + 3)
                        val fw = u16(data, pos + 5)
                        val fh = u16(data, pos + 7)
                        val ip = byteAt(data, pos + 9)
                        pos += 10
                        var tableOffset = -1
                        var tableEntries = 0
                        if (ip and 0x80 != 0) {
                            tableOffset = pos
                            tableEntries = 2 shl (ip and 7)
                            pos += tableEntries * 3
                        }
                        val dataOffset = pos
                        pos = skipBlocks(data, pos + 1)
                        if (pos > data.size) break
                        frames.add(
                            GifFrameRef(
                                gceStart, gceEnd, start, pos, fx, fy, fw, fh, delay, disposal, transparent,
                                tableOffset, tableEntries, ip and 0x40 != 0, dataOffset,
                            )
                        )
                        gceStart = -1
                        gceEnd = -1
                        delay = 0
                        disposal = 0
                        transparent = -1
                    }
                    0x3B -> break
                    0x00 -> pos++
                    else -> break
                }
            }
            if (frames.isEmpty()) throw GifTrimException("El GIF no tiene cuadros")
            return GifFrameIndex(data, width, height, prefix.toByteArray(), frames, gctOffset, gctEntries)
        }

        private fun byteAt(data: ByteArray, i: Int): Int = if (i < data.size) data[i].toInt() and 0xFF else 0

        private fun u16(data: ByteArray, i: Int): Int = byteAt(data, i) or (byteAt(data, i + 1) shl 8)

        private fun skipBlocks(data: ByteArray, from: Int): Int {
            var pos = from
            while (pos < data.size) {
                val n = data[pos].toInt() and 0xFF
                pos++
                if (n == 0) return pos
                pos += n
            }
            return data.size + 1
        }
    }
}

class GifFrameRenderer(private val index: GifFrameIndex, memoryBudgetBytes: Long = 32L * 1024 * 1024) {
    private companion object {
        const val MAX_CODES = 4096
        const val OPAQUE = -0x1000000
    }

    private val size = index.width * index.height
    private val canvas = IntArray(size)
    private val step: Int
    private val checkpoints = HashMap<Int, IntArray>()
    private var indices = ByteArray(0)
    private val prefix = ShortArray(MAX_CODES)
    private val suffix = ByteArray(MAX_CODES)
    private val stack = ByteArray(MAX_CODES + 1)
    private val tableScratch = IntArray(256)
    private var current = -1

    var opaqueFrames: BooleanArray = BooleanArray(index.frames.size)
        private set

    init {
        val maxPoints = (memoryBudgetBytes / (size.toLong() * 4)).coerceAtLeast(1L)
        step = ((index.frames.size + maxPoints - 1) / maxPoints).toInt().coerceAtLeast(1)
    }

    fun prepare(onProgress: (Float) -> Unit = {}) {
        if (index.usesRestorePrevious) throw GifTrimException("Este GIF usa un modo de animación que no se puede recortar")
        canvas.fill(0)
        current = -1
        val n = index.frames.size
        for (i in 0 until n) {
            advanceTo(i)
            var opaque = true
            for (p in canvas) {
                if (p ushr 24 == 0) {
                    opaque = false
                    break
                }
            }
            opaqueFrames[i] = opaque
            if (i % step == 0) checkpoints[i] = canvas.copyOf()
            if (i % 16 == 0) onProgress(i.toFloat() / n)
        }
        onProgress(1f)
    }

    @Synchronized
    fun frameAt(i: Int, out: IntArray) {
        val target = i.coerceIn(0, index.frames.size - 1)
        if (target != current) {
            if (target < current || target - current > step) {
                val base = (target / step) * step
                val snapshot = checkpoints[base]
                if (snapshot != null) {
                    snapshot.copyInto(canvas)
                    current = base
                } else {
                    canvas.fill(0)
                    current = -1
                }
            }
            while (current < target) advanceTo(current + 1)
        }
        canvas.copyInto(out)
    }

    private fun advanceTo(i: Int) {
        if (i > 0) {
            val prev = index.frames[i - 1]
            if (prev.disposal == 2) clearRect(prev)
        }
        draw(index.frames[i])
        current = i
    }

    private fun clearRect(f: GifFrameRef) {
        for (row in f.y until minOf(index.height, f.y + f.h)) {
            val base = row * index.width
            for (col in f.x until minOf(index.width, f.x + f.w)) canvas[base + col] = 0
        }
    }

    private fun draw(f: GifFrameRef) {
        val table = loadTable(f) ?: return
        val count = f.w * f.h
        if (indices.size < count) indices = ByteArray(count)
        val decoded = decodeLzw(f.dataOffset, count)
        var pass = 0
        var stepRows = 8
        var line = 0
        for (row in 0 until f.h) {
            val srcRow = if (f.interlaced) {
                if (line >= f.h) {
                    pass++
                    when (pass) {
                        1 -> {
                            line = 4
                            stepRows = 8
                        }
                        2 -> {
                            line = 2
                            stepRows = 4
                        }
                        else -> {
                            line = 1
                            stepRows = 2
                        }
                    }
                }
                val r = line
                line += stepRows
                r
            } else {
                row
            }
            val y = f.y + srcRow
            if (y >= index.height) continue
            val start = row * f.w
            if (start >= decoded) continue
            val base = y * index.width
            val limit = minOf(f.w, decoded - start)
            for (col in 0 until limit) {
                val x = f.x + col
                if (x >= index.width) break
                val idx = indices[start + col].toInt() and 0xFF
                if (idx != f.transparent) canvas[base + x] = table[idx]
            }
        }
    }

    private fun loadTable(f: GifFrameRef): IntArray? {
        val offset = if (f.tableOffset >= 0) f.tableOffset else index.globalTableOffset
        val entries = if (f.tableOffset >= 0) f.tableEntries else index.globalTableEntries
        if (offset < 0) return null
        val d = index.data
        for (k in 0 until 256) {
            tableScratch[k] = if (k < entries && offset + k * 3 + 2 < d.size) {
                OPAQUE or (d[offset + k * 3].toInt() and 0xFF) or
                        ((d[offset + k * 3 + 1].toInt() and 0xFF) shl 8) or
                        ((d[offset + k * 3 + 2].toInt() and 0xFF) shl 16)
            } else {
                OPAQUE
            }
        }
        return tableScratch
    }

    private fun decodeLzw(dataOffset: Int, count: Int): Int {
        val d = index.data
        if (dataOffset >= d.size) return 0
        val minCodeSize = d[dataOffset].toInt() and 0xFF
        if (minCodeSize < 1 || minCodeSize > 11) return 0
        val clear = 1 shl minCodeSize
        val end = clear + 1
        var codeSize = minCodeSize + 1
        var codeMask = (1 shl codeSize) - 1
        var available = clear + 2
        var oldCode = -1
        var first = 0
        var datum = 0
        var bits = 0
        var pos = dataOffset + 1
        var blockLeft = 0
        var written = 0
        for (c in 0 until clear) {
            prefix[c] = -1
            suffix[c] = c.toByte()
        }
        val out = indices
        while (written < count) {
            while (bits < codeSize) {
                if (blockLeft == 0) {
                    if (pos >= d.size) return written
                    blockLeft = d[pos].toInt() and 0xFF
                    pos++
                    if (blockLeft == 0) return written
                }
                if (pos >= d.size) return written
                datum = datum or ((d[pos].toInt() and 0xFF) shl bits)
                pos++
                blockLeft--
                bits += 8
            }
            val code = datum and codeMask
            datum = datum ushr codeSize
            bits -= codeSize
            if (code == clear) {
                codeSize = minCodeSize + 1
                codeMask = (1 shl codeSize) - 1
                available = clear + 2
                oldCode = -1
                continue
            }
            if (code == end) break
            if (oldCode == -1) {
                if (code >= clear) break
                out[written++] = suffix[code]
                oldCode = code
                first = code
                continue
            }
            if (code > available) break
            var top = 0
            var cur = code
            if (code == available) {
                stack[top++] = first.toByte()
                cur = oldCode
            }
            while (cur >= clear) {
                stack[top++] = suffix[cur]
                cur = prefix[cur].toInt()
            }
            first = suffix[cur].toInt() and 0xFF
            stack[top++] = first.toByte()
            if (available < MAX_CODES) {
                prefix[available] = oldCode.toShort()
                suffix[available] = first.toByte()
                available++
                if (available and codeMask == 0 && available < MAX_CODES) {
                    codeSize++
                    codeMask += available
                }
            }
            oldCode = code
            val n = minOf(top, count - written)
            for (k in 0 until n) out[written + k] = stack[top - 1 - k]
            written += n
        }
        return written
    }
}

class GifTrimResult(val bytes: Long, val frames: Int, val durationMs: Long, val firstFrameExact: Boolean)

object GifTrimmer {
    fun estimateBytes(index: GifFrameIndex, start: Int, end: Int): Long {
        var total = index.prefix.size.toLong() + 1
        for (i in start..end) total += index.frames[i].bytes
        if (start > 0) total += index.frames[0].bytes - index.frames[start].bytes
        return total
    }

    fun trim(index: GifFrameIndex, renderer: GifFrameRenderer, start: Int, end: Int, output: File): GifTrimResult {
        val n = index.frames.size
        require(start in 0 until n && end in start until n) { "Rango inválido" }
        var exact = true
        BufferedOutputStream(FileOutputStream(output), 128 * 1024).use { out ->
            out.write(index.prefix)
            if (start == 0) {
                writeFrame(out, index, index.frames[0])
            } else {
                val first = index.frames[start]
                if (first.disposal == 2 || !renderer.opaqueFrames[start]) {
                    throw GifTrimException("No se puede recortar el inicio en este punto del GIF")
                }
                val canvas = IntArray(index.width * index.height)
                renderer.frameAt(start, canvas)
                val layered = layeredFirstFrame(index, canvas, first.delayCs)
                if (layered != null) {
                    out.write(layered)
                } else {
                    exact = false
                    out.write(rebuiltFirstFrame(index, canvas, first.delayCs))
                }
            }
            for (i in start + 1..end) writeFrame(out, index, index.frames[i])
            out.write(0x3B)
        }
        val durationCs = index.startsCs[end + 1] - index.startsCs[start]
        return GifTrimResult(output.length(), end - start + 1, durationCs * 10, exact)
    }

    private fun writeFrame(out: BufferedOutputStream, index: GifFrameIndex, f: GifFrameRef) {
        if (f.gceStart >= 0) out.write(index.data, f.gceStart, f.gceEnd - f.gceStart)
        out.write(index.data, f.imageStart, f.imageEnd - f.imageStart)
    }

    private fun rebuiltFirstFrame(index: GifFrameIndex, canvas: IntArray, delayCs: Int): ByteArray {
        val encoded = ByteArrayOutputStream(64 * 1024)
        val encoder = GifEncoder(encoded, index.width, index.height, GifQuality.MAXIMA)
        encoder.addFrame(canvas, 0)
        encoder.finish(GifFrameIndex.displayCs(delayCs) * 10L)
        val single = GifFrameIndex.parse(encoded.toByteArray())
        val f = single.frames[0]
        val result = ByteArrayOutputStream(f.imageEnd - f.imageStart + 8)
        result.write(byteArrayOf(0x21, 0xF9.toByte(), 0x04, 0x04, (delayCs and 0xFF).toByte(), ((delayCs shr 8) and 0xFF).toByte(), 0x00, 0x00))
        result.write(single.data, f.imageStart, f.imageEnd - f.imageStart)
        return result.toByteArray()
    }

    private const val MAX_LAYERS = 4
    private const val LAYER_CS = 2
    private const val TABLE_BITS = 12
    private const val TABLE_SIZE = 1 shl TABLE_BITS

    private fun layeredFirstFrame(index: GifFrameIndex, canvas: IntArray, delayCs: Int): ByteArray? {
        val keys = IntArray(TABLE_SIZE) { -1 }
        val counts = IntArray(TABLE_SIZE)
        var unique = 0
        for (p in canvas) {
            val c = p and 0xFFFFFF
            var slot = (c * -1640531535) ushr (32 - TABLE_BITS)
            while (true) {
                val k = keys[slot]
                if (k == c) {
                    counts[slot]++
                    break
                }
                if (k == -1) {
                    unique++
                    if (unique > 256 + 255 * (MAX_LAYERS - 1)) return null
                    keys[slot] = c
                    counts[slot] = 1
                    break
                }
                slot = (slot + 1) and (TABLE_SIZE - 1)
            }
        }
        val order = (0 until TABLE_SIZE).filter { keys[it] != -1 }.sortedByDescending { counts[it] }
        val layerOf = IntArray(TABLE_SIZE) { -1 }
        val indexOf = IntArray(TABLE_SIZE)
        val palettes = ArrayList<IntArray>()
        var pos = 0
        var layer = 0
        while (pos < order.size) {
            val capacity = if (layer == 0) 256 else 255
            val take = minOf(capacity, order.size - pos)
            val palette = IntArray(take)
            for (j in 0 until take) {
                val slot = order[pos + j]
                palette[j] = keys[slot]
                layerOf[slot] = layer
                indexOf[slot] = j
            }
            palettes.add(palette)
            pos += take
            layer++
        }
        val layers = palettes.size
        val totalCs = GifFrameIndex.displayCs(delayCs)
        val firstDelays = IntArray(layers) { LAYER_CS }
        firstDelays[layers - 1] = maxOf(LAYER_CS, totalCs - LAYER_CS * (layers - 1))
        if (layers == 1) firstDelays[0] = delayCs

        fun slotOf(c: Int): Int {
            var slot = (c * -1640531535) ushr (32 - TABLE_BITS)
            while (keys[slot] != c) slot = (slot + 1) and (TABLE_SIZE - 1)
            return slot
        }

        val w = index.width
        val h = index.height
        val out = ByteArrayOutputStream(64 * 1024)
        val lzw = LzwWriter()
        val base = palettes[0]
        val nearestCache = HashMap<Int, Int>()
        for (l in 0 until layers) {
            val palette = palettes[l]
            val transparent = if (l == 0) -1 else palette.size
            var x0 = w
            var y0 = h
            var x1 = -1
            var y1 = -1
            if (l == 0) {
                x0 = 0
                y0 = 0
                x1 = w - 1
                y1 = h - 1
            } else {
                for (y in 0 until h) {
                    val row = y * w
                    for (x in 0 until w) {
                        if (layerOf[slotOf(canvas[row + x] and 0xFFFFFF)] == l) {
                            if (x < x0) x0 = x
                            if (x > x1) x1 = x
                            if (y < y0) y0 = y
                            y1 = y
                        }
                    }
                }
                if (x1 < 0) continue
            }
            val rw = x1 - x0 + 1
            val rh = y1 - y0 + 1
            val indices = ByteArray(rw * rh)
            for (y in 0 until rh) {
                val row = (y0 + y) * w + x0
                for (x in 0 until rw) {
                    val c = canvas[row + x] and 0xFFFFFF
                    val slot = slotOf(c)
                    indices[y * rw + x] = when {
                        layerOf[slot] == l -> indexOf[slot]
                        l == 0 -> nearestCache.getOrPut(c) { nearest(base, c) }
                        else -> transparent
                    }.toByte()
                }
            }
            val used = palette.size + if (transparent >= 0) 1 else 0
            var bits = 1
            while ((1 shl bits) < used) bits++
            val minCodeSize = maxOf(2, bits)
            val d = firstDelays[l]
            out.write(
                byteArrayOf(
                    0x21, 0xF9.toByte(), 0x04,
                    if (transparent >= 0) 0x05 else 0x04,
                    (d and 0xFF).toByte(), ((d shr 8) and 0xFF).toByte(),
                    (if (transparent >= 0) transparent else 0).toByte(), 0x00,
                )
            )
            out.write(0x2C)
            for (v in intArrayOf(x0, y0, rw, rh)) {
                out.write(v and 0xFF)
                out.write((v shr 8) and 0xFF)
            }
            out.write(0x80 or (bits - 1))
            for (k in 0 until (1 shl bits)) {
                val c = if (k < palette.size) palette[k] else 0
                out.write(c and 0xFF)
                out.write((c shr 8) and 0xFF)
                out.write((c shr 16) and 0xFF)
            }
            out.write(minCodeSize)
            lzw.write(indices, indices.size, minCodeSize, out)
        }
        return out.toByteArray()
    }

    private fun nearest(palette: IntArray, c: Int): Int {
        val r = c and 0xFF
        val g = (c shr 8) and 0xFF
        val b = (c shr 16) and 0xFF
        var best = 0
        var bestDist = Int.MAX_VALUE
        for (k in palette.indices) {
            val p = palette[k]
            val dr = r - (p and 0xFF)
            val dg = g - ((p shr 8) and 0xFF)
            val db = b - ((p shr 16) and 0xFF)
            val dist = 2 * dr * dr + 4 * dg * dg + 3 * db * db
            if (dist < bestDist) {
                bestDist = dist
                best = k
            }
        }
        return best
    }
}