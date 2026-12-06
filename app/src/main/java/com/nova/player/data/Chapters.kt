package com.nova.player.data

import android.content.Context
import android.net.Uri
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** A chapter mark inside one audio file. */
data class Mark(val startMs: Long, val title: String)

/**
 * Reads chapter marks embedded in audio files:
 *  - MP4 / M4A / M4B: Nero `chpl` atom and QuickTime chapter text tracks (what iTunes / ffmpeg write);
 *  - CUE sheets next to the audio file.
 */
object ChapterReader {

    fun readMp4(ctx: Context, uri: Uri): List<Mark> = runCatching {
        ctx.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
            FileInputStream(pfd.fileDescriptor).channel.use { ch -> Mp4(ch).chapters() }
        } ?: emptyList()
    }.getOrDefault(emptyList())

    // ------------------------------------------------------------------ MP4

    private class Box(val type: String, val start: Long, val headerSize: Int, val size: Long) {
        val dataStart get() = start + headerSize
        val end get() = start + size
    }

    private class Mp4(val ch: FileChannel) {
        private val fileSize = ch.size()

        private fun read(pos: Long, len: Int): ByteBuffer {
            val b = ByteBuffer.allocate(len).order(ByteOrder.BIG_ENDIAN)
            var p = pos
            while (b.hasRemaining()) {
                val n = ch.read(b, p)
                if (n <= 0) break
                p += n
            }
            b.flip()
            return b
        }

        private fun children(from: Long, to: Long): List<Box> {
            val out = ArrayList<Box>()
            var p = from
            while (p + 8 <= to) {
                val h = read(p, 16)
                if (h.remaining() < 8) break
                var size = h.int.toLong() and 0xFFFFFFFFL
                val type = String(ByteArray(4).also { h.get(it) }, Charsets.ISO_8859_1)
                var header = 8
                if (size == 1L) {
                    if (h.remaining() < 8) break
                    size = h.long
                    header = 16
                } else if (size == 0L) size = to - p
                if (size < header || p + size > to + 8) break
                out += Box(type, p, header, size)
                p += size
            }
            return out
        }

        private fun child(parent: Box, type: String) = children(parent.dataStart, parent.end).firstOrNull { it.type == type }

        fun chapters(): List<Mark> {
            val moov = children(0, fileSize).firstOrNull { it.type == "moov" } ?: return emptyList()
            val top = children(moov.dataStart, moov.end)
            // 1) Nero chapters
            top.firstOrNull { it.type == "udta" }?.let { udta ->
                child(udta, "chpl")?.let { chpl -> parseChpl(chpl).takeIf { it.size > 1 }?.let { return it } }
            }
            // 2) QuickTime chapter track referenced by `tref/chap`
            val traks = top.filter { it.type == "trak" }
            val chapIds = HashSet<Int>()
            for (t in traks) {
                val tref = child(t, "tref") ?: continue
                val chap = child(tref, "chap") ?: continue
                val b = read(chap.dataStart, (chap.size - chap.headerSize).toInt().coerceAtMost(64))
                while (b.remaining() >= 4) chapIds += b.int
            }
            if (chapIds.isEmpty()) return emptyList()
            for (t in traks) {
                if (trackId(t) in chapIds) return parseTextTrack(t).takeIf { it.size > 1 } ?: continue
            }
            return emptyList()
        }

        private fun parseChpl(b: Box): List<Mark> {
            val len = (b.size - b.headerSize).toInt().coerceAtMost(1 shl 20)
            val d = read(b.dataStart, len)
            val version = d.get().toInt()
            d.position(d.position() + 3)
            if (version != 0) d.int
            val n = d.get().toInt() and 0xFF
            val out = ArrayList<Mark>()
            repeat(n) {
                if (d.remaining() < 9) return out
                val start = d.long / 10_000 // 100 ns units → ms
                val l = d.get().toInt() and 0xFF
                if (d.remaining() < l) return out
                val s = ByteArray(l).also { d.get(it) }
                out += Mark(start, decode(s).trim())
            }
            return out
        }

        private fun trackId(trak: Box): Int {
            val tkhd = child(trak, "tkhd") ?: return -1
            val d = read(tkhd.dataStart, 32)
            val v = d.get().toInt()
            d.position(4)
            d.position(d.position() + if (v == 1) 16 else 8)
            return d.int
        }

        private fun parseTextTrack(trak: Box): List<Mark> {
            val mdia = child(trak, "mdia") ?: return emptyList()
            val mdhd = child(mdia, "mdhd") ?: return emptyList()
            val h = read(mdhd.dataStart, 32)
            val v = h.get().toInt()
            h.position(4 + if (v == 1) 16 else 8)
            val timescale = h.int.toLong().takeIf { it > 0 } ?: return emptyList()
            val stbl = child(mdia, "minf")?.let { child(it, "stbl") } ?: return emptyList()
            val boxes = children(stbl.dataStart, stbl.end).associateBy { it.type }

            fun body(type: String): ByteBuffer? = boxes[type]?.let { read(it.dataStart, (it.size - it.headerSize).toInt().coerceAtMost(4 shl 20)) }

            // sample durations
            val durations = ArrayList<Long>()
            body("stts")?.let { d ->
                d.int
                val n = d.int
                repeat(n) {
                    val count = d.int
                    val delta = d.int.toLong() and 0xFFFFFFFFL
                    repeat(count.coerceAtMost(10_000)) { durations += delta }
                }
            } ?: return emptyList()
            // sample sizes
            val sizes = ArrayList<Int>()
            body("stsz")?.let { d ->
                d.int
                val fixed = d.int
                val n = d.int
                repeat(n.coerceAtMost(10_000)) { sizes += if (fixed != 0) fixed else d.int }
            } ?: return emptyList()
            // chunk offsets
            val offsets = ArrayList<Long>()
            body("stco")?.let { d ->
                d.int
                repeat(d.int) { offsets += d.int.toLong() and 0xFFFFFFFFL }
            } ?: body("co64")?.let { d ->
                d.int
                repeat(d.int) { offsets += d.long }
            } ?: return emptyList()
            // samples per chunk
            data class Run(val firstChunk: Int, val perChunk: Int)
            val runs = ArrayList<Run>()
            body("stsc")?.let { d ->
                d.int
                repeat(d.int) { runs += Run(d.int, d.int).also { d.int } }
            }
            if (runs.isEmpty()) runs += Run(1, 1)

            // sample → file offset
            val sampleOffsets = ArrayList<Long>()
            var sample = 0
            for (chunk in offsets.indices) {
                val run = runs.lastOrNull { it.firstChunk <= chunk + 1 } ?: runs[0]
                var off = offsets[chunk]
                repeat(run.perChunk) {
                    if (sample < sizes.size) {
                        sampleOffsets += off
                        off += sizes[sample]
                        sample++
                    }
                }
            }
            val out = ArrayList<Mark>()
            var t = 0L
            for (i in sampleOffsets.indices) {
                val size = sizes[i]
                var title = ""
                if (size >= 2) {
                    val d = read(sampleOffsets[i], size.coerceAtMost(4096))
                    val len = d.short.toInt() and 0xFFFF
                    val bytes = ByteArray(len.coerceAtMost(d.remaining())).also { d.get(it) }
                    title = decode(bytes).trim()
                }
                out += Mark(t * 1000 / timescale, title)
                t += durations.getOrElse(i) { 0 }
            }
            return out
        }
    }

    // ------------------------------------------------------------------ CUE

    /** CUE sheet → chapter marks per referenced file name (lower-case, without extension). */
    fun readCue(ctx: Context, uri: Uri): Map<String, List<Mark>> = runCatching {
        val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return emptyMap()
        val text = decode(bytes)
        val out = LinkedHashMap<String, MutableList<Mark>>()
        var file = ""
        var title: String? = null
        var trackNo = 0
        val q = Regex("\"(.*)\"")
        text.lineSequence().map { it.trim() }.forEach { line ->
            val up = line.uppercase()
            when {
                up.startsWith("FILE ") -> {
                    file = (q.find(line)?.groupValues?.get(1) ?: line.substring(5).substringBeforeLast(' ')).trim()
                        .substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.').lowercase()
                }
                up.startsWith("TRACK ") -> {
                    trackNo++; title = null
                }
                up.startsWith("TITLE ") && trackNo > 0 -> title = q.find(line)?.groupValues?.get(1) ?: line.substring(6)
                up.startsWith("INDEX 01 ") -> {
                    val p = line.substring(9).trim().split(':').mapNotNull { it.toIntOrNull() }
                    if (p.size == 3) {
                        val ms = (p[0] * 60L + p[1]) * 1000 + p[2] * 1000L / 75
                        out.getOrPut(file) { ArrayList() } += Mark(ms, title ?: "Глава $trackNo")
                    }
                }
            }
        }
        out
    }.getOrDefault(emptyMap())

    // ------------------------------------------------------------------ text

    fun decode(bytes: ByteArray): String {
        if (bytes.size >= 2) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            if (b0 == 0xFE && b1 == 0xFF) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
            if (b0 == 0xFF && b1 == 0xFE) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
            String(bytes, Charset.forName("windows-1251"))
        }
    }
}
