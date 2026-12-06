package com.nova.player.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.File

data class Video(
    val id: Long,
    val uri: Uri,
    val name: String,
    val path: String?,
    val folderId: String,
    val folderName: String,
    val folderPath: String?,
    val duration: Long,
    val size: Long,
    val dateAdded: Long,
    val dateModified: Long,
    val width: Int,
    val height: Int,
) {
    val title: String get() = name.substringBeforeLast('.', name).ifBlank { name }
}

data class Folder(
    val id: String,
    val name: String,
    val path: String?,
    val videos: List<Video>,
) {
    val totalSize: Long = videos.sumOf { it.size }
    val lastModified: Long = videos.maxOfOrNull { it.dateModified } ?: 0L
}

data class Audio(
    val id: Long,
    val uri: Uri,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val duration: Long,
    val size: Long,
    val dateAdded: Long,
    val path: String?,
    val fromSaf: Boolean = false,
) {
    val artUri: Uri? get() = if (albumId > 0) ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId) else null
}

/** Stable 64-bit id for things that have no MediaStore id (FNV-1a). */
fun stableId(s: String): Long {
    var h = -0x340d631b7bdddcdbL
    for (c in s) {
        h = h xor c.code.toLong()
        h *= 0x100000001b3L
    }
    return h
}

object MediaRepository {

    /** Music from the folders / files the user picked (Storage Access Framework). */
    fun loadAudioFromSources(context: Context): List<Audio> {
        val sources = SourceStore.music()
        if (sources.isEmpty()) return emptyList()
        val index = AudioMeta.storeIndex(context)
        val docs = sources.flatMap { s ->
            if (s.kind.isFolder) Saf.walk(context, Uri.parse(s.uris[0])).filter { it.isAudio }
            else s.uris.mapNotNull { Saf.describe(context, Uri.parse(it)) }
        }.distinctBy { it.uri.toString() }
        val out = docs.map { f ->
            val m = AudioMeta.get(context, f, index)
            Audio(
                id = stableId(f.uri.toString()),
                uri = f.uri,
                title = m.title ?: f.name.substringBeforeLast('.'),
                artist = m.artist ?: "Неизвестный исполнитель",
                album = m.album ?: f.dirs.lastOrNull().orEmpty(),
                albumId = m.albumId,
                duration = m.duration,
                size = f.size,
                dateAdded = f.modified / 1000,
                path = f.path,
                fromSaf = true,
            )
        }
        AudioMeta.flush(context)
        return out
    }

    private fun videoCollection(): Uri =
        if (Build.VERSION.SDK_INT >= 29) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        else MediaStore.Video.Media.EXTERNAL_CONTENT_URI

    private fun audioCollection(): Uri =
        if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI

    @Suppress("DEPRECATION")
    fun loadVideos(context: Context): List<Video> {
        val collection = videoCollection()
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DATA,
            MediaStore.Video.Media.BUCKET_ID,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
        )
        val out = ArrayList<Video>()
        context.contentResolver.query(collection, projection, null, null, null)?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val iName = c.getColumnIndexOrThrow(MediaStore.Video.Media.DISPLAY_NAME)
            val iData = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATA)
            val iBucket = c.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_ID)
            val iBucketName = c.getColumnIndexOrThrow(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            val iDur = c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)
            val iSize = c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE)
            val iAdded = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_ADDED)
            val iMod = c.getColumnIndexOrThrow(MediaStore.Video.Media.DATE_MODIFIED)
            val iW = c.getColumnIndexOrThrow(MediaStore.Video.Media.WIDTH)
            val iH = c.getColumnIndexOrThrow(MediaStore.Video.Media.HEIGHT)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val path = c.getString(iData)
                val name = c.getString(iName) ?: path?.substringAfterLast('/') ?: "video_$id"
                val parent = path?.let { File(it).parent }
                val bucketName = c.getString(iBucketName) ?: parent?.substringAfterLast('/') ?: "Память"
                val bucketId = c.getString(iBucket) ?: parent ?: bucketName
                out += Video(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    name = name,
                    path = path,
                    folderId = bucketId,
                    folderName = bucketName,
                    folderPath = parent,
                    duration = c.getLong(iDur),
                    size = c.getLong(iSize),
                    dateAdded = c.getLong(iAdded),
                    dateModified = c.getLong(iMod),
                    width = c.getInt(iW),
                    height = c.getInt(iH),
                )
            }
        }
        return out
    }

    @Suppress("DEPRECATION")
    fun loadAudio(context: Context): List<Audio> {
        val collection = audioCollection()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DATA,
        )
        val out = ArrayList<Audio>()
        context.contentResolver.query(
            collection, projection, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, null
        )?.use { c ->
            val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val iTitle = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val iName = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val iArtist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val iAlbum = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val iAlbumId = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val iDur = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val iSize = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            val iAdded = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val iData = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            while (c.moveToNext()) {
                val id = c.getLong(iId)
                val artist = c.getString(iArtist)
                out += Audio(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    title = c.getString(iTitle) ?: c.getString(iName) ?: "Трек $id",
                    artist = if (artist.isNullOrBlank() || artist == "<unknown>") "Неизвестный исполнитель" else artist,
                    album = c.getString(iAlbum) ?: "",
                    albumId = c.getLong(iAlbumId),
                    duration = c.getLong(iDur),
                    size = c.getLong(iSize),
                    dateAdded = c.getLong(iAdded),
                    path = c.getString(iData),
                )
            }
        }
        return out
    }
}

/** Natural ordering: "Episode 2" < "Episode 10". */
object NaturalOrder : Comparator<String> {
    override fun compare(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (ca.isDigit() && cb.isDigit()) {
                var ei = i
                while (ei < a.length && a[ei].isDigit()) ei++
                var ej = j
                while (ej < b.length && b[ej].isDigit()) ej++
                val na = a.substring(i, ei).trimStart('0')
                val nb = b.substring(j, ej).trimStart('0')
                if (na.length != nb.length) return na.length - nb.length
                val c = na.compareTo(nb)
                if (c != 0) return c
                i = ei
                j = ej
            } else {
                val c = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (c != 0) return c
                i++
                j++
            }
        }
        return (a.length - i) - (b.length - j)
    }
}
