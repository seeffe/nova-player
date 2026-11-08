package com.nova.player.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

fun formatTime(ms: Long): String {
    if (ms <= 0) return "0:00"
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, sec)
    else String.format(Locale.US, "%d:%02d", m, sec)
}

fun formatSize(bytes: Long): String {
    if (bytes <= 0) return "0 Б"
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1 -> String.format(Locale.getDefault(), "%.2f ГБ", gb)
        mb >= 1 -> String.format(Locale.getDefault(), "%.1f МБ", mb)
        kb >= 1 -> String.format(Locale.getDefault(), "%.0f КБ", kb)
        else -> "$bytes Б"
    }
}

fun formatDate(epochSeconds: Long): String =
    SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(epochSeconds * 1000))

fun resolutionLabel(w: Int, h: Int): String? {
    val s = min(w, h)
    return when {
        s <= 0 -> null
        s >= 2160 -> "4K"
        s >= 1440 -> "1440p"
        s >= 1080 -> "1080p"
        s >= 720 -> "720p"
        s >= 480 -> "480p"
        else -> "${s}p"
    }
}

fun pluralRu(n: Int, one: String, few: String, many: String): String {
    val n10 = abs(n) % 10
    val n100 = abs(n) % 100
    return when {
        n10 == 1 && n100 != 11 -> one
        n10 in 2..4 && n100 !in 12..14 -> few
        else -> many
    }
}

fun speedLabel(s: Float): String {
    val r = (s * 100).roundToInt() / 100f
    val txt = if (r == r.roundToInt().toFloat()) r.roundToInt().toString()
    else String.format(Locale.US, "%.2f", r).trimEnd('0').trimEnd('.')
    return "${txt}x"
}

fun codecName(mime: String?, codecs: String? = null): String? {
    val m = when (mime) {
        null -> null
        "application/x-media3-cues" -> codecs
        else -> mime
    } ?: return codecs
    return when (m.lowercase()) {
        "audio/ac3" -> "AC3"
        "audio/eac3" -> "E-AC3"
        "audio/eac3-joc" -> "E-AC3 Atmos"
        "audio/ac4" -> "AC4"
        "audio/vnd.dts" -> "DTS"
        "audio/vnd.dts.hd" -> "DTS-HD"
        "audio/vnd.dts.hd;profile=lbr" -> "DTS Express"
        "audio/vnd.dts.uhd;profile=p2" -> "DTS:X"
        "audio/true-hd" -> "TrueHD"
        "audio/mp4a-latm" -> "AAC"
        "audio/mpeg" -> "MP3"
        "audio/mpeg-l2" -> "MP2"
        "audio/opus" -> "Opus"
        "audio/vorbis" -> "Vorbis"
        "audio/flac" -> "FLAC"
        "audio/alac" -> "ALAC"
        "audio/raw" -> "PCM"
        "audio/3gpp" -> "AMR"
        "video/avc" -> "H.264"
        "video/hevc" -> "HEVC"
        "video/x-vnd.on2.vp8" -> "VP8"
        "video/x-vnd.on2.vp9" -> "VP9"
        "video/av01" -> "AV1"
        "video/mp4v-es" -> "MPEG-4"
        "video/mpeg2" -> "MPEG-2"
        "video/dolby-vision" -> "Dolby Vision"
        "video/3gpp" -> "H.263"
        "application/x-subrip" -> "SRT"
        "text/x-ssa" -> "ASS"
        "text/vtt" -> "WebVTT"
        "application/pgs" -> "PGS"
        "application/ttml+xml" -> "TTML"
        "application/vobsub" -> "VobSub"
        "application/cea-608" -> "CEA-608"
        "application/cea-708" -> "CEA-708"
        "application/dvbsubs" -> "DVB"
        "application/x-quicktime-tx3g" -> "TX3G"
        else -> m.substringAfter('/').substringAfter("x-").uppercase()
    }
}

fun channelsLabel(n: Int): String? = when (n) {
    -1, 0 -> null
    1 -> "Моно"
    2 -> "Стерео"
    6 -> "5.1"
    8 -> "7.1"
    else -> "$n кан."
}
