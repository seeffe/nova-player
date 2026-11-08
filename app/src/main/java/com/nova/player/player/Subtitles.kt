package com.nova.player.player

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale

/**
 * External subtitle handling: sidecar discovery next to the video and conversion of legacy
 * encodings (e.g. Windows-1251 Cyrillic .srt files) to UTF-8 so they never show as garbage.
 */
object Subtitles {

    private val extMime = mapOf(
        "srt" to MimeTypes.APPLICATION_SUBRIP,
        "vtt" to MimeTypes.TEXT_VTT,
        "webvtt" to MimeTypes.TEXT_VTT,
        "ass" to MimeTypes.TEXT_SSA,
        "ssa" to MimeTypes.TEXT_SSA,
        "ttml" to MimeTypes.APPLICATION_TTML,
        "dfxp" to MimeTypes.APPLICATION_TTML,
    )

    private val cyrillicLangs = setOf("ru", "uk", "be", "bg", "sr", "kk", "mk", "ky", "tg", "mn")

    fun mimeFor(name: String): String? = extMime[name.substringAfterLast('.', "").lowercase()]

    /** Finds "movie.srt", "movie.rus.srt", "movie_en.ass"... next to [videoPath]. */
    fun findSidecar(context: Context, videoPath: String): List<MediaItem.SubtitleConfiguration> {
        val video = File(videoPath)
        val dir = video.parentFile ?: return emptyList()
        val base = video.nameWithoutExtension
        val files = try {
            dir.listFiles()
        } catch (_: SecurityException) {
            null
        } ?: return emptyList()
        val candidates = files
            .filter { it.isFile && it.name.startsWith(base, ignoreCase = true) && mimeFor(it.name) != null && it.canRead() }
            .sortedBy { it.name.length }
            .take(12)
        return candidates.mapIndexedNotNull { i, f ->
            val label = f.name.substring(base.length).substringBeforeLast('.')
                .trim('.', ' ', '_', '-').ifEmpty { "Внешние" }
            val utf8 = toUtf8Copy(context, f.readBytes(), f.absolutePath + f.length(), f.extension) ?: return@mapIndexedNotNull null
            MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(utf8))
                .setMimeType(mimeFor(f.name))
                .setLabel(label)
                .setLanguage(guessLanguage(label))
                .setSelectionFlags(if (i == 0) C.SELECTION_FLAG_DEFAULT else 0)
                .build()
        }
    }

    /** Builds a selectable subtitle configuration from a user-picked document. */
    fun fromUri(context: Context, uri: Uri): MediaItem.SubtitleConfiguration? {
        return try {
            var name = uri.lastPathSegment?.substringAfterLast('/') ?: "subtitles.srt"
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0)?.let { name = it }
            }
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            if (bytes.isEmpty() || bytes.size > 20 * 1024 * 1024) return null
            val mime = mimeFor(name) ?: sniffMime(bytes)
            val ext = when (mime) {
                MimeTypes.TEXT_VTT -> "vtt"
                MimeTypes.TEXT_SSA -> "ass"
                MimeTypes.APPLICATION_TTML -> "ttml"
                else -> "srt"
            }
            val file = toUtf8Copy(context, bytes, uri.toString() + bytes.size, ext) ?: return null
            MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(file))
                .setMimeType(mime)
                .setLabel(name)
                .setLanguage(guessLanguage(name.substringBeforeLast('.')))
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
        } catch (_: Exception) {
            null
        }
    }

    private fun sniffMime(bytes: ByteArray): String {
        val head = String(bytes, 0, minOf(bytes.size, 512), Charsets.ISO_8859_1)
        return when {
            head.contains("WEBVTT") -> MimeTypes.TEXT_VTT
            head.contains("[Script Info]", ignoreCase = true) -> MimeTypes.TEXT_SSA
            head.contains("<tt", ignoreCase = true) -> MimeTypes.APPLICATION_TTML
            else -> MimeTypes.APPLICATION_SUBRIP
        }
    }

    private fun toUtf8Copy(context: Context, bytes: ByteArray, key: String, ext: String): File? = try {
        val dir = File(context.cacheDir, "subs").apply { mkdirs() }
        val out = File(dir, "${key.hashCode().toUInt()}_${bytes.size}.${ext.lowercase()}")
        if (!out.exists()) out.writeText(decode(bytes), Charsets.UTF_8)
        out
    } catch (_: Exception) {
        null
    }

    fun decode(bytes: ByteArray): String {
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        try {
            return decoder.decode(ByteBuffer.wrap(bytes)).toString()
        } catch (_: CharacterCodingException) {
        }
        val legacy = if (Locale.getDefault().language in cyrillicLangs || looksCyrillic1251(bytes)) "windows-1251" else "windows-1252"
        return String(bytes, Charset.forName(legacy))
    }

    /** In CP1251 Russian text, lowercase letters 0xE0..0xFF dominate the high byte range. */
    private fun looksCyrillic1251(bytes: ByteArray): Boolean {
        var high = 0
        var lowerCyr = 0
        for (b in bytes) {
            val v = b.toInt() and 0xFF
            if (v >= 0x80) {
                high++
                if (v >= 0xE0) lowerCyr++
            }
        }
        return high > 20 && lowerCyr.toFloat() / high > 0.55f
    }

    private fun guessLanguage(label: String): String? {
        val t = label.lowercase()
        return when {
            Regex("(^|[^a-z])(ru|rus|russian)([^a-z]|$)").containsMatchIn(t) -> "ru"
            Regex("(^|[^a-z])(en|eng|english)([^a-z]|$)").containsMatchIn(t) -> "en"
            Regex("(^|[^a-z])(uk|ukr|ukrainian)([^a-z]|$)").containsMatchIn(t) -> "uk"
            else -> null
        }
    }
}
