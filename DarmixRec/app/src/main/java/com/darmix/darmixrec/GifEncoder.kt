package com.darmix.darmixrec

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.Arrays
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class GifQuality(
    val label: String,
    val description: String,
    val dither: Boolean,
    val lossy: Int,
) {
    MAXIMA(
        "Máxima",
        "Colores exactos en cada cuadro y degradados suavizados. Genera el archivo más pesado.",
        true,
        0,
    ),
    EQUILIBRADA(
        "Equilibrada",
        "Admite variaciones de color mínimas, difíciles de notar, para reducir el peso. Recomendada.",
        true,
        200,
    ),
    LIGERA(
        "Ligera",
        "Igual que Equilibrada, pero sin suavizar degradados. Archivo menor cuando hay fotos, videos o degradados.",
        false,
        200,
    ),
}

class GifEncoder(
    private val out: OutputStream,
    private val width: Int,
    private val height: Int,
    quality: GifQuality,
    private val loopCount: Int = 0,
) {
    private companion object {
        const val RGB_MASK = 0x00FFFFFF
        const val TRANSPARENT = -1
        const val OPAQUE_TRIAL_MIN_PERCENT = 30
    }

    private val size = width * height
    private val previousRaw = IntArray(size)
    private val canvas = IntArray(size)
    private val rect = IntArray(size)
    private val keep = ShortArray(size)
    private val paletteKeys = IntArray(512)
    private val paletteSlots = IntArray(512)
    private val indicesA = ByteArray(size)
    private val indicesB = ByteArray(size)
    private var paletteA = ByteArray(768)
    private var paletteB = ByteArray(768)
    private var pendingPalette = ByteArray(768)
    private var streamA = ByteArrayOutputStream(64 * 1024)
    private var streamB = ByteArrayOutputStream(64 * 1024)
    private var pendingStream = ByteArrayOutputStream(64 * 1024)
    private val quantizer = ColorQuantizer()
    private val lzw = LzwWriter()
    private val dither = quality.dither
    private val lossy = quality.lossy
    private var hasPrevious = false
    private var pending: PendingFrame? = null
    private var headerWritten = false

    var framesWritten: Int = 0
        private set

    private class PendingFrame(
        val x: Int,
        val y: Int,
        val w: Int,
        val h: Int,
        val bits: Int,
        val minCodeSize: Int,
        val transparentIndex: Int,
        val startCs: Long,
    )

    private class Encoded(val colors: Int, val bits: Int, val minCodeSize: Int)

    fun addFrame(pixels: IntArray, timeMs: Long): Boolean {
        require(pixels.size >= size) { "Tamaño de cuadro inválido" }
        val last = pending
        val startCs = if (last == null) 0L else (timeMs + 5) / 10
        if (last != null && startCs - last.startCs < 2) return false

        var x0 = 0
        var y0 = 0
        var x1 = width - 1
        var y1 = height - 1
        if (hasPrevious) {
            var minX = width
            var minY = height
            var maxX = -1
            var maxY = -1
            for (y in 0 until height) {
                val row = y * width
                var first = -1
                var x = 0
                while (x < width) {
                    if (needsUpdate(pixels[row + x], row + x)) {
                        first = x
                        break
                    }
                    x++
                }
                if (first < 0) continue
                var lastX = width - 1
                while (lastX > first && !needsUpdate(pixels[row + lastX], row + lastX)) lastX--
                if (first < minX) minX = first
                if (lastX > maxX) maxX = lastX
                if (y < minY) minY = y
                maxY = y
            }
            if (maxX < 0) return false
            x0 = minX
            y0 = minY
            x1 = maxX
            y1 = maxY
        }

        val w = x1 - x0 + 1
        val h = y1 - y0 + 1
        val total = w * h
        var needed = 0
        for (row in 0 until h) {
            val base = (y0 + row) * width + x0
            val rowOffset = row * w
            for (col in 0 until w) {
                val i = base + col
                val raw = pixels[i]
                val c = raw and RGB_MASK
                if (!hasPrevious || needsUpdate(raw, i)) {
                    rect[rowOffset + col] = c
                    needed++
                } else {
                    rect[rowOffset + col] = TRANSPARENT
                }
                previousRaw[i] = c
            }
        }

        val useTransparency = needed < total
        val a = encode(w, h, x0, y0, indicesA, paletteA, streamA, useTransparency)
        var useB = false
        var b: Encoded? = null
        if (useTransparency && needed * 100L >= total * OPAQUE_TRIAL_MIN_PERCENT) {
            for (row in 0 until h) {
                val base = (y0 + row) * width + x0
                val rowOffset = row * w
                for (col in 0 until w) {
                    if (rect[rowOffset + col] == TRANSPARENT) rect[rowOffset + col] = canvas[base + col]
                }
            }
            val candidate = encode(w, h, x0, y0, indicesB, paletteB, streamB, false)
            if (streamB.size() + candidate.colors * 3 < streamA.size() + a.colors * 3) {
                useB = true
                b = candidate
            }
        }

        val chosen = if (useB) b!! else a
        val indices = if (useB) indicesB else indicesA
        val palette = if (useB) paletteB else paletteA
        val transparentIndex = if (!useB && useTransparency) a.colors else -1

        for (row in 0 until h) {
            val base = (y0 + row) * width + x0
            val rowOffset = row * w
            for (col in 0 until w) {
                val idx = indices[rowOffset + col].toInt() and 0xFF
                if (idx != transparentIndex) {
                    val o = idx * 3
                    canvas[base + col] = (palette[o].toInt() and 0xFF) or
                            ((palette[o + 1].toInt() and 0xFF) shl 8) or
                            ((palette[o + 2].toInt() and 0xFF) shl 16)
                }
            }
        }

        if (last != null) writeFrame(last, (startCs - last.startCs).toInt())

        if (useB) {
            val p = pendingPalette
            pendingPalette = paletteB
            paletteB = p
            val s = pendingStream
            pendingStream = streamB
            streamB = s
        } else {
            val p = pendingPalette
            pendingPalette = paletteA
            paletteA = p
            val s = pendingStream
            pendingStream = streamA
            streamA = s
        }
        pending = PendingFrame(x0, y0, w, h, chosen.bits, chosen.minCodeSize, transparentIndex, startCs)
        hasPrevious = true
        return true
    }

    private fun encode(
        w: Int,
        h: Int,
        x0: Int,
        y0: Int,
        indices: ByteArray,
        palette: ByteArray,
        stream: ByteArrayOutputStream,
        transparency: Boolean,
    ): Encoded {
        val colors = quantizer.quantize(rect, w, h, x0, y0, indices, palette, 256, dither, transparency)
        val used = colors + if (transparency) 1 else 0
        var bits = 1
        while ((1 shl bits) < used) bits++
        val minCodeSize = max(2, bits)
        if (lossy > 0) lzw.setSimilar(palette, colors, lossy) else lzw.clearSimilar()
        val alternatives = if (transparency) mapUnchanged(w, h, x0, y0, palette, colors) else null
        stream.reset()
        lzw.write(indices, w * h, minCodeSize, stream, alternatives)
        return Encoded(colors, bits, minCodeSize)
    }

    private fun mapUnchanged(w: Int, h: Int, x0: Int, y0: Int, palette: ByteArray, colors: Int): ShortArray {
        Arrays.fill(paletteKeys, -1)
        for (k in 0 until colors) {
            val c = (palette[k * 3].toInt() and 0xFF) or
                    ((palette[k * 3 + 1].toInt() and 0xFF) shl 8) or
                    ((palette[k * 3 + 2].toInt() and 0xFF) shl 16)
            var slot = (c * -1640531535) ushr 23
            while (paletteKeys[slot] != -1 && paletteKeys[slot] != c) slot = (slot + 1) and 511
            if (paletteKeys[slot] == -1) {
                paletteKeys[slot] = c
                paletteSlots[slot] = k
            }
        }
        for (row in 0 until h) {
            val base = (y0 + row) * width + x0
            val rowOffset = row * w
            for (col in 0 until w) {
                val i = rowOffset + col
                if (rect[i] != TRANSPARENT) {
                    keep[i] = -1
                    continue
                }
                val c = canvas[base + col]
                var slot = (c * -1640531535) ushr 23
                var found = -1
                while (true) {
                    val k = paletteKeys[slot]
                    if (k == c) {
                        found = paletteSlots[slot]
                        break
                    }
                    if (k == -1) break
                    slot = (slot + 1) and 511
                }
                keep[i] = found.toShort()
            }
        }
        return keep
    }

    fun finish(endMs: Long): Int {
        val p = pending ?: return 0
        val endCs = (endMs + 5) / 10
        writeFrame(p, (endCs - p.startCs).coerceIn(2L, 65535L).toInt())
        pending = null
        out.write(0x3B)
        out.flush()
        return framesWritten
    }

    private fun needsUpdate(raw: Int, i: Int): Boolean {
        val c = raw and RGB_MASK
        if (c == previousRaw[i]) return false
        return c != canvas[i]
    }

    private fun writeFrame(f: PendingFrame, delayCs: Int) {
        if (!headerWritten) writeHeader()
        val cs = delayCs.coerceIn(2, 65535)
        val hasTransparency = f.transparentIndex >= 0
        out.write(
            byteArrayOf(
                0x21, 0xF9.toByte(), 0x04,
                if (hasTransparency) 0x05 else 0x04,
                (cs and 0xFF).toByte(), ((cs shr 8) and 0xFF).toByte(),
                (if (hasTransparency) f.transparentIndex else 0).toByte(),
                0x00,
            )
        )
        out.write(0x2C)
        writeShort(f.x)
        writeShort(f.y)
        writeShort(f.w)
        writeShort(f.h)
        out.write(0x80 or (f.bits - 1))
        out.write(pendingPalette, 0, (1 shl f.bits) * 3)
        out.write(f.minCodeSize)
        pendingStream.writeTo(out)
        framesWritten++
    }

    private fun writeHeader() {
        out.write("GIF89a".toByteArray(Charsets.US_ASCII))
        writeShort(width)
        writeShort(height)
        out.write(0x00)
        out.write(0x00)
        out.write(0x00)
        out.write(byteArrayOf(0x21, 0xFF.toByte(), 0x0B))
        out.write("NETSCAPE2.0".toByteArray(Charsets.US_ASCII))
        out.write(
            byteArrayOf(
                0x03, 0x01,
                (loopCount and 0xFF).toByte(), ((loopCount shr 8) and 0xFF).toByte(),
                0x00,
            )
        )
        headerWritten = true
    }

    private fun writeShort(v: Int) {
        out.write(v and 0xFF)
        out.write((v shr 8) and 0xFF)
    }
}

internal class LzwWriter {
    private companion object {
        const val HASH_BITS = 14
        const val HASH_SIZE = 1 shl HASH_BITS
        const val HASH_MULT = -1640531535
        const val MAX_MAX_CODE = 1 shl 12
        const val MAX_SIMILAR = 6
    }

    private val simStart = IntArray(257)
    private val simList = IntArray(256 * MAX_SIMILAR)
    private val simDist = IntArray(256)
    private var lossyEnabled = false

    private val hashKeys = IntArray(HASH_SIZE)
    private val hashCodes = IntArray(HASH_SIZE)
    private val block = ByteArray(255)
    private var blockLen = 0
    private var accum = 0
    private var accumBits = 0
    private var clearCode = 0
    private var initBits = 0
    private var nBits = 0
    private var maxCode = 0
    private var freeEnt = 0
    private var clearFlag = false
    private var sink: OutputStream? = null

    fun clearSimilar() {
        lossyEnabled = false
    }

    fun setSimilar(palette: ByteArray, colors: Int, threshold: Int) {
        var n = 0
        for (a in 0 until colors) {
            simStart[a] = n
            val ar = palette[a * 3].toInt() and 0xFF
            val ag = palette[a * 3 + 1].toInt() and 0xFF
            val ab = palette[a * 3 + 2].toInt() and 0xFF
            var found = 0
            for (b in 0 until colors) {
                if (b == a) continue
                val dr = ar - (palette[b * 3].toInt() and 0xFF)
                val dg = ag - (palette[b * 3 + 1].toInt() and 0xFF)
                val db = ab - (palette[b * 3 + 2].toInt() and 0xFF)
                val d = 2 * dr * dr + 4 * dg * dg + 3 * db * db
                if (d > threshold) continue
                var pos = found
                if (found < MAX_SIMILAR) {
                    found++
                } else if (d >= simDist[MAX_SIMILAR - 1]) {
                    continue
                } else {
                    pos = MAX_SIMILAR - 1
                }
                while (pos > 0 && simDist[pos - 1] > d) {
                    simDist[pos] = simDist[pos - 1]
                    simList[n + pos] = simList[n + pos - 1]
                    pos--
                }
                simDist[pos] = d
                simList[n + pos] = b
            }
            n += found
        }
        for (a in colors..256) simStart[a] = n
        lossyEnabled = n > 0
    }

    fun write(indices: ByteArray, count: Int, minCodeSize: Int, out: OutputStream, alternatives: ShortArray? = null) {
        sink = out
        clearCode = 1 shl minCodeSize
        val eofCode = clearCode + 1
        initBits = minCodeSize + 1
        nBits = initBits
        maxCode = (1 shl nBits) - 1
        freeEnt = clearCode + 2
        clearFlag = false
        accum = 0
        accumBits = 0
        blockLen = 0
        Arrays.fill(hashKeys, -1)

        emit(clearCode)
        var ent = indices[0].toInt() and 0xFF
        for (i in 1 until count) {
            val c = indices[i].toInt() and 0xFF
            val key = (c shl 12) or ent
            var slot = (key * HASH_MULT) ushr (32 - HASH_BITS)
            var found = false
            while (true) {
                val k = hashKeys[slot]
                if (k == key) {
                    ent = hashCodes[slot]
                    found = true
                    break
                }
                if (k == -1) break
                slot = (slot + 1) and (HASH_SIZE - 1)
            }
            if (found) continue
            if (alternatives != null) {
                val a = alternatives[i].toInt()
                if (a >= 0) {
                    val altKey = (a shl 12) or ent
                    var s2 = (altKey * HASH_MULT) ushr (32 - HASH_BITS)
                    while (true) {
                        val k = hashKeys[s2]
                        if (k == altKey) {
                            ent = hashCodes[s2]
                            indices[i] = a.toByte()
                            found = true
                            break
                        }
                        if (k == -1) break
                        s2 = (s2 + 1) and (HASH_SIZE - 1)
                    }
                    if (found) continue
                }
            }
            if (lossyEnabled && c < 256) {
                for (j in simStart[c] until simStart[c + 1]) {
                    val alt = simList[j]
                    val altKey = (alt shl 12) or ent
                    var s2 = (altKey * HASH_MULT) ushr (32 - HASH_BITS)
                    while (true) {
                        val k = hashKeys[s2]
                        if (k == altKey) {
                            ent = hashCodes[s2]
                            indices[i] = alt.toByte()
                            found = true
                            break
                        }
                        if (k == -1) break
                        s2 = (s2 + 1) and (HASH_SIZE - 1)
                    }
                    if (found) break
                }
                if (found) continue
            }

            emit(ent)
            ent = c
            if (freeEnt < MAX_MAX_CODE) {
                hashKeys[slot] = key
                hashCodes[slot] = freeEnt++
            } else {
                Arrays.fill(hashKeys, -1)
                freeEnt = clearCode + 2
                clearFlag = true
                emit(clearCode)
            }
        }
        emit(ent)
        emit(eofCode)
        if (accumBits > 0) addByte(accum and 0xFF)
        flushBlock()
        out.write(0)
        sink = null
    }

    private fun emit(code: Int) {
        accum = accum or (code shl accumBits)
        accumBits += nBits
        while (accumBits >= 8) {
            addByte(accum and 0xFF)
            accum = accum ushr 8
            accumBits -= 8
        }
        if (freeEnt > maxCode || clearFlag) {
            if (clearFlag) {
                nBits = initBits
                maxCode = (1 shl nBits) - 1
                clearFlag = false
            } else {
                nBits++
                maxCode = if (nBits == 12) MAX_MAX_CODE else (1 shl nBits) - 1
            }
        }
    }

    private fun addByte(b: Int) {
        block[blockLen++] = b.toByte()
        if (blockLen == 255) flushBlock()
    }

    private fun flushBlock() {
        if (blockLen > 0) {
            val s = sink!!
            s.write(blockLen)
            s.write(block, 0, blockLen)
            blockLen = 0
        }
    }
}

internal class ColorQuantizer {
    private companion object {
        const val EXACT_BITS = 10
        const val EXACT_SIZE = 1 shl EXACT_BITS
        const val EXACT_MASK = EXACT_SIZE - 1
        const val BIN_COUNT = 1 shl 18
        const val HASH_MULT = -1640531535
        const val DITHER_THRESHOLD = 144
        val DITHER = intArrayOf(0, 8, 2, 10, 12, 4, 14, 6, 3, 11, 1, 9, 15, 7, 13, 5)
            .map { (it * 2 - 15) * 3 / 4 }
            .toIntArray()
    }

    private val exactKeys = IntArray(EXACT_SIZE)
    private val exactVals = IntArray(EXACT_SIZE)

    private val counts = IntArray(BIN_COUNT)
    private val rSum = IntArray(BIN_COUNT)
    private val gSum = IntArray(BIN_COUNT)
    private val bSum = IntArray(BIN_COUNT)
    private val bins = IntArray(BIN_COUNT)
    private val sortKeys = LongArray(BIN_COUNT)

    private val cacheStamp = IntArray(BIN_COUNT)
    private val cacheIndex = ByteArray(BIN_COUNT)
    private val cacheDist = IntArray(BIN_COUNT)
    private var stamp = 0
    private var lastDist = 0

    private val pr = IntArray(256)
    private val pg = IntArray(256)
    private val pb = IntArray(256)
    private var paletteSize = 0

    private val boxStart = IntArray(256)
    private val boxEnd = IntArray(256)
    private val boxAxis = IntArray(256)
    private val boxRange = IntArray(256)
    private val boxCount = IntArray(256)

    private val accR = LongArray(256)
    private val accG = LongArray(256)
    private val accB = LongArray(256)
    private val accN = LongArray(256)

    fun quantize(
        rect: IntArray,
        w: Int,
        h: Int,
        ox: Int,
        oy: Int,
        indices: ByteArray,
        palette: ByteArray,
        maxColors: Int,
        dither: Boolean,
        transparent: Boolean,
    ): Int {
        val total = w * h
        val limit = maxColors.coerceIn(1, if (transparent) 255 else 256)
        if (collectExact(rect, total, limit)) {
            mapExact(rect, total, indices)
        } else {
            buildPalette(rect, total, limit)
            mapNearest(rect, w, h, ox, oy, indices, dither)
        }
        Arrays.fill(palette, 0)
        for (k in 0 until paletteSize) {
            palette[k * 3] = pr[k].toByte()
            palette[k * 3 + 1] = pg[k].toByte()
            palette[k * 3 + 2] = pb[k].toByte()
        }
        return paletteSize
    }

    private fun exactSlot(c: Int): Int = (c * HASH_MULT) ushr (32 - EXACT_BITS)

    private fun collectExact(rect: IntArray, total: Int, limit: Int): Boolean {
        Arrays.fill(exactKeys, -1)
        paletteSize = 0
        var previous = -2
        for (i in 0 until total) {
            val c = rect[i]
            if (c < 0 || c == previous) continue
            previous = c
            var s = exactSlot(c)
            while (true) {
                val k = exactKeys[s]
                if (k == c) break
                if (k == -1) {
                    if (paletteSize == limit) return false
                    exactKeys[s] = c
                    exactVals[s] = paletteSize
                    pr[paletteSize] = c and 0xFF
                    pg[paletteSize] = (c shr 8) and 0xFF
                    pb[paletteSize] = (c shr 16) and 0xFF
                    paletteSize++
                    break
                }
                s = (s + 1) and EXACT_MASK
            }
        }
        return true
    }

    private fun mapExact(rect: IntArray, total: Int, indices: ByteArray) {
        val transparentIndex = paletteSize.toByte()
        var previous = -2
        var previousIndex: Byte = 0
        for (i in 0 until total) {
            val c = rect[i]
            if (c < 0) {
                indices[i] = transparentIndex
                continue
            }
            if (c != previous) {
                var s = exactSlot(c)
                while (exactKeys[s] != c) s = (s + 1) and EXACT_MASK
                previousIndex = exactVals[s].toByte()
                previous = c
            }
            indices[i] = previousIndex
        }
    }

    private fun buildPalette(rect: IntArray, total: Int, limit: Int) {
        var used = 0
        for (i in 0 until total) {
            val c = rect[i]
            if (c < 0) continue
            val r = c and 0xFF
            val g = (c shr 8) and 0xFF
            val b = (c shr 16) and 0xFF
            val bin = ((r shr 2) shl 12) or ((g shr 2) shl 6) or (b shr 2)
            if (counts[bin] == 0) bins[used++] = bin
            counts[bin]++
            rSum[bin] += r
            gSum[bin] += g
            bSum[bin] += b
        }

        var nb = 1
        boxStart[0] = 0
        boxEnd[0] = used
        analyze(0)
        while (nb < limit) {
            var best = -1
            var bestScore = 0L
            for (b in 0 until nb) {
                if (boxEnd[b] - boxStart[b] < 2) continue
                val score = boxCount[b].toLong() * boxRange[b]
                if (score > bestScore) {
                    bestScore = score
                    best = b
                }
            }
            if (best < 0) break
            split(best, nb)
            nb++
        }

        for (b in 0 until nb) {
            var r = 0L
            var g = 0L
            var bl = 0L
            var c = 0L
            for (i in boxStart[b] until boxEnd[b]) {
                val bin = bins[i]
                r += rSum[bin]
                g += gSum[bin]
                bl += bSum[bin]
                c += counts[bin]
            }
            if (c > 0) {
                pr[b] = ((r + c / 2) / c).toInt()
                pg[b] = ((g + c / 2) / c).toInt()
                pb[b] = ((bl + c / 2) / c).toInt()
            } else {
                pr[b] = 0
                pg[b] = 0
                pb[b] = 0
            }
        }
        paletteSize = nb

        refine(used)

        for (j in 0 until used) {
            val bin = bins[j]
            counts[bin] = 0
            rSum[bin] = 0
            gSum[bin] = 0
            bSum[bin] = 0
        }
    }

    private fun refine(used: Int) {
        val nb = paletteSize
        val work = used.toLong() * nb
        val iterations = when {
            work <= 8_000_000L -> 2
            work <= 24_000_000L -> 1
            else -> 0
        }
        repeat(iterations) {
            Arrays.fill(accR, 0, nb, 0L)
            Arrays.fill(accG, 0, nb, 0L)
            Arrays.fill(accB, 0, nb, 0L)
            Arrays.fill(accN, 0, nb, 0L)
            for (j in 0 until used) {
                val bin = bins[j]
                val cnt = counts[bin]
                val k = nearestIndex(rSum[bin] / cnt, gSum[bin] / cnt, bSum[bin] / cnt)
                accR[k] += rSum[bin].toLong()
                accG[k] += gSum[bin].toLong()
                accB[k] += bSum[bin].toLong()
                accN[k] += cnt.toLong()
            }
            for (k in 0 until nb) {
                val n = accN[k]
                if (n > 0) {
                    pr[k] = ((accR[k] + n / 2) / n).toInt()
                    pg[k] = ((accG[k] + n / 2) / n).toInt()
                    pb[k] = ((accB[k] + n / 2) / n).toInt()
                }
            }
        }
    }

    private fun mapNearest(rect: IntArray, w: Int, h: Int, ox: Int, oy: Int, indices: ByteArray, dither: Boolean) {
        stamp++
        if (stamp == Int.MAX_VALUE) {
            Arrays.fill(cacheStamp, 0)
            stamp = 1
        }
        val transparentIndex = paletteSize.toByte()
        for (row in 0 until h) {
            val rowOffset = row * w
            val ditherRow = ((oy + row) and 3) shl 2
            for (col in 0 until w) {
                val i = rowOffset + col
                val c = rect[i]
                if (c < 0) {
                    indices[i] = transparentIndex
                    continue
                }
                val r = c and 0xFF
                val g = (c shr 8) and 0xFF
                val b = (c shr 16) and 0xFF
                var idx = lookup(r, g, b)
                if (dither && lastDist > DITHER_THRESHOLD) {
                    val o = DITHER[ditherRow or ((ox + col) and 3)]
                    idx = lookup(clamp(r + o), clamp(g + o), clamp(b + o))
                }
                indices[i] = idx.toByte()
            }
        }
    }

    private fun clamp(v: Int): Int = if (v < 0) 0 else if (v > 255) 255 else v

    private fun lookup(r: Int, g: Int, b: Int): Int {
        val bin = ((r shr 2) shl 12) or ((g shr 2) shl 6) or (b shr 2)
        if (cacheStamp[bin] == stamp) {
            lastDist = cacheDist[bin]
            return cacheIndex[bin].toInt() and 0xFF
        }
        val idx = nearestIndex((r and 0xFC) or 2, (g and 0xFC) or 2, (b and 0xFC) or 2)
        cacheStamp[bin] = stamp
        cacheIndex[bin] = idx.toByte()
        cacheDist[bin] = lastDist
        return idx
    }

    private fun nearestIndex(r: Int, g: Int, b: Int): Int {
        var best = 0
        var bestDist = Int.MAX_VALUE
        for (k in 0 until paletteSize) {
            val dr = r - pr[k]
            val dg = g - pg[k]
            val db = b - pb[k]
            val d = 2 * dr * dr + 4 * dg * dg + 3 * db * db
            if (d < bestDist) {
                bestDist = d
                best = k
                if (d == 0) break
            }
        }
        lastDist = bestDist
        return best
    }

    private fun channel(bin: Int, axis: Int): Int = when (axis) {
        0 -> (bin shr 12) and 63
        1 -> (bin shr 6) and 63
        else -> bin and 63
    }

    private fun analyze(b: Int) {
        var rMin = 63
        var rMax = 0
        var gMin = 63
        var gMax = 0
        var bMin = 63
        var bMax = 0
        var total = 0
        for (i in boxStart[b] until boxEnd[b]) {
            val bin = bins[i]
            val r = (bin shr 12) and 63
            val g = (bin shr 6) and 63
            val bl = bin and 63
            if (r < rMin) rMin = r
            if (r > rMax) rMax = r
            if (g < gMin) gMin = g
            if (g > gMax) gMax = g
            if (bl < bMin) bMin = bl
            if (bl > bMax) bMax = bl
            total += counts[bin]
        }
        val rr = (rMax - rMin).coerceAtLeast(0) * 7
        val gr = (gMax - gMin).coerceAtLeast(0) * 10
        val br = (bMax - bMin).coerceAtLeast(0) * 9
        if (gr >= rr && gr >= br) {
            boxAxis[b] = 1
            boxRange[b] = gr
        } else if (rr >= br) {
            boxAxis[b] = 0
            boxRange[b] = rr
        } else {
            boxAxis[b] = 2
            boxRange[b] = br
        }
        boxCount[b] = total
    }

    private fun split(b: Int, newIdx: Int) {
        val start = boxStart[b]
        val end = boxEnd[b]
        val axis = boxAxis[b]
        for (i in start until end) {
            val bin = bins[i]
            sortKeys[i] = (channel(bin, axis).toLong() shl 20) or bin.toLong()
        }
        Arrays.sort(sortKeys, start, end)
        for (i in start until end) bins[i] = (sortKeys[i] and 0xFFFFF).toInt()

        val half = boxCount[b] / 2
        var acc = 0
        var mid = start + 1
        for (i in start until end - 1) {
            acc += counts[bins[i]]
            mid = i + 1
            if (acc >= half) break
        }

        boxStart[newIdx] = mid
        boxEnd[newIdx] = end
        boxEnd[b] = mid
        analyze(b)
        analyze(newIdx)
    }
}

internal class AreaResampler(
    private val srcW: Int,
    srcH: Int,
    private val dstW: Int,
    private val dstH: Int,
) {
    private val xTaps = Taps(srcW, dstW)
    private val yTaps = Taps(srcH, dstH)
    private val accR = IntArray(srcW)
    private val accG = IntArray(srcW)
    private val accB = IntArray(srcW)

    fun resample(src: IntArray, dst: IntArray) {
        for (dy in 0 until dstH) {
            Arrays.fill(accR, 0)
            Arrays.fill(accG, 0)
            Arrays.fill(accB, 0)
            for (t in yTaps.offset[dy] until yTaps.offset[dy + 1]) {
                val wy = yTaps.weight[t]
                val base = yTaps.index[t] * srcW
                for (x in 0 until srcW) {
                    val p = src[base + x]
                    accR[x] += (p and 0xFF) * wy
                    accG[x] += ((p shr 8) and 0xFF) * wy
                    accB[x] += ((p shr 16) and 0xFF) * wy
                }
            }
            val outRow = dy * dstW
            for (dx in 0 until dstW) {
                var r = 0
                var g = 0
                var b = 0
                for (t in xTaps.offset[dx] until xTaps.offset[dx + 1]) {
                    val wx = xTaps.weight[t]
                    val sx = xTaps.index[t]
                    r += accR[sx] * wx
                    g += accG[sx] * wx
                    b += accB[sx] * wx
                }
                dst[outRow + dx] = ((r + 32768) ushr 16) or
                        (((g + 32768) ushr 16) shl 8) or
                        (((b + 32768) ushr 16) shl 16)
            }
        }
    }

    private class Taps(srcLen: Int, dstLen: Int) {
        val offset = IntArray(dstLen + 1)
        val index: IntArray
        val weight: IntArray

        init {
            val scale = srcLen.toDouble() / dstLen
            val idx = ArrayList<Int>()
            val wts = ArrayList<Int>()
            for (i in 0 until dstLen) {
                offset[i] = idx.size
                val s0 = i * scale
                val s1 = min(srcLen.toDouble(), (i + 1) * scale)
                val span = s1 - s0
                val start = idx.size
                var sum = 0
                var maxPos = start
                var maxW = -1
                var j = floor(s0).toInt()
                val jEnd = min(srcLen - 1, ceil(s1).toInt() - 1)
                while (j <= jEnd) {
                    val cover = min(s1, j + 1.0) - max(s0, j.toDouble())
                    if (cover > 1e-9) {
                        val wInt = (cover / span * 256).roundToInt()
                        idx.add(j)
                        wts.add(wInt)
                        sum += wInt
                        if (wInt > maxW) {
                            maxW = wInt
                            maxPos = wts.size - 1
                        }
                    }
                    j++
                }
                if (idx.size == start) {
                    idx.add(min(srcLen - 1, floor(s0).toInt()))
                    wts.add(256)
                } else {
                    wts[maxPos] = wts[maxPos] + 256 - sum
                }
            }
            offset[dstLen] = idx.size
            index = idx.toIntArray()
            weight = wts.toIntArray()
        }
    }
}