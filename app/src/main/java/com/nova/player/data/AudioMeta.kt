package com.nova.player.data

import android.content.ContentUris
import android.content.Context
import android.media.MediaMetadataRetriever
import android.os.Build
import android.provider.MediaStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Meta(
    val duration: Long,
    val title: String?,
    val artist: String?,
    val album: String?,
    val albumId: Long = -1,
    val marks: List<Mark> = emptyList(),
)

/**
 * Tags and duration of files found via SAF. MediaStore is used where it already knows the file (fast);
 * otherwise MediaMetadataRetriever reads the file once and the result is cached on disk.
 */
object AudioMeta {
    private val cache = HashMap<String, Meta>()
    private var loaded = false
    private var dirty = false

    private fun file(ctx: Context) = File(ctx.filesDir, "meta_cache.json")

    @Synchronized
    private fun load(ctx: Context) {
        if (loaded) return
        loaded = true
        runCatching {
            val f = file(ctx)
            if (!f.exists()) return
            val o = JSONObject(f.readText())
            o.keys().forEach { k ->
                val m = o.getJSONObject(k)
                val marks = m.optJSONArray("c")?.let { a ->
                    (0 until a.length()).map { i -> a.getJSONArray(i).let { Mark(it.getLong(0), it.getString(1)) } }
                } ?: emptyList()
                cache[k] = Meta(
                    m.optLong("d"), m.optString("t").ifEmpty { null }, m.optString("a").ifEmpty { null },
                    m.optString("b").ifEmpty { null }, m.optLong("i", -1), marks,
                )
            }
        }
    }

    @Synchronized
    fun flush(ctx: Context) {
        if (!dirty) return
        dirty = false
        runCatching {
            val o = JSONObject()
            cache.forEach { (k, m) ->
                val j = JSONObject().put("d", m.duration).put("t", m.title ?: "").put("a", m.artist ?: "")
                    .put("b", m.album ?: "").put("i", m.albumId)
                if (m.marks.isNotEmpty()) j.put("c", JSONArray(m.marks.map { JSONArray().put(it.startMs).put(it.title) }))
                o.put(k, j)
            }
            file(ctx).writeText(o.toString())
        }
    }

    private fun key(f: DocFile) = "${f.uri}|${f.size}|${f.modified}"

    /** MediaStore rows by absolute path — one query for the whole scan. */
    class StoreIndex(val byPath: Map<String, Meta>, val ids: Map<String, Long>)

    @Suppress("DEPRECATION")
    fun storeIndex(ctx: Context): StoreIndex {
        val map = HashMap<String, Meta>()
        val ids = HashMap<String, Long>()
        val coll = if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        runCatching {
            ctx.contentResolver.query(
                coll,
                arrayOf(
                    MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.DURATION,
                    MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
                    MediaStore.Audio.Media.ALBUM_ID,
                ),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val path = c.getString(1) ?: continue
                    val artist = c.getString(4)
                    map[path] = Meta(
                        c.getLong(2), c.getString(3),
                        if (artist.isNullOrBlank() || artist == "<unknown>") null else artist,
                        c.getString(5), c.getLong(6),
                    )
                    ids[path] = c.getLong(0)
                }
            }
        }
        return StoreIndex(map, ids)
    }

    fun get(ctx: Context, f: DocFile, index: StoreIndex?, wantMarks: Boolean = false): Meta {
        load(ctx)
        val k = key(f)
        synchronized(this) { cache[k] }?.let { return it }
        val marksNeeded = wantMarks && f.ext in setOf("m4b", "m4a", "mp4", "m4v", "aac")
        val fromStore = f.path?.let { index?.byPath?.get(it) }
        val meta = if (fromStore != null && fromStore.duration > 0 && !marksNeeded) {
            fromStore
        } else {
            val r = read(ctx, f) ?: fromStore ?: Meta(0, null, null, null)
            if (marksNeeded) r.copy(marks = ChapterReader.readMp4(ctx, f.uri)) else r
        }
        synchronized(this) {
            cache[k] = meta
            dirty = true
        }
        return meta
    }

    private fun read(ctx: Context, f: DocFile): Meta? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(ctx, f.uri)
            Meta(
                duration = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0,
                title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() },
                artist = (r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?: r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST))?.takeIf { it.isNotBlank() },
                album = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.takeIf { it.isNotBlank() },
            )
        } catch (_: Exception) {
            null
        } finally {
            runCatching { r.release() }
        }
    }

    fun albumArt(albumId: Long) =
        if (albumId > 0) ContentUris.withAppendedId(android.net.Uri.parse("content://media/external/audio/albumart"), albumId) else null
}
