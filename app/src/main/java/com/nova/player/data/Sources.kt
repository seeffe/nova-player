package com.nova.player.data

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** What a picked folder / file is used for. */
enum class SourceKind {
    MUSIC_FOLDER, MUSIC_FILE,
    /** Root folder: every sub-folder with audio is a separate book. */
    BOOK_ROOT,
    /** One folder = one book (sub-folders such as CD1/CD2 are merged into it). */
    BOOK_FOLDER,
    /** Files picked together = one book (e.g. a single .m4b). */
    BOOK_FILES;

    val isBook get() = this == BOOK_ROOT || this == BOOK_FOLDER || this == BOOK_FILES
    val isFolder get() = this == MUSIC_FOLDER || this == BOOK_ROOT || this == BOOK_FOLDER
}

data class Source(
    val id: String,
    val kind: SourceKind,
    /** Tree uri for folders; for files — the list of document uris. */
    val uris: List<String>,
    val label: String,
)

object SourceStore {
    private val _flow = MutableStateFlow<List<Source>>(emptyList())
    val flow: StateFlow<List<Source>> = _flow

    fun init() {
        _flow.value = runCatching { parse(Prefs.sourcesJson) }.getOrDefault(emptyList())
    }

    private fun parse(raw: String): List<Source> {
        val arr = JSONArray(raw)
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            val kind = runCatching { SourceKind.valueOf(o.getString("k")) }.getOrNull() ?: return@mapNotNull null
            val u = o.getJSONArray("u")
            Source(o.getString("id"), kind, (0 until u.length()).map { u.getString(it) }, o.optString("l"))
        }
    }

    private fun save(list: List<Source>) {
        _flow.value = list
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(JSONObject().put("id", s.id).put("k", s.kind.name).put("u", JSONArray(s.uris)).put("l", s.label))
        }
        Prefs.sourcesJson = arr.toString()
    }

    fun music() = _flow.value.filter { !it.kind.isBook }
    fun books() = _flow.value.filter { it.kind.isBook }

    fun addFolder(ctx: Context, tree: Uri, kind: SourceKind): Source? {
        persist(ctx, tree)
        val key = tree.toString()
        _flow.value.firstOrNull { it.kind == kind && it.uris == listOf(key) }?.let { return null }
        val s = Source(System.nanoTime().toString(36), kind, listOf(key), Saf.treeLabel(tree))
        save(_flow.value + s)
        return s
    }

    fun addFiles(ctx: Context, files: List<Uri>, kind: SourceKind, label: String? = null): Source? {
        if (files.isEmpty()) return null
        files.forEach { persist(ctx, it) }
        val names = files.map { Saf.displayName(ctx, it) ?: it.lastPathSegment.orEmpty() }
        val l = label ?: if (files.size == 1) names[0] else "${names[0]} + ещё ${files.size - 1}"
        val s = Source(System.nanoTime().toString(36), kind, files.map { it.toString() }, l)
        save(_flow.value + s)
        return s
    }

    fun remove(ctx: Context, id: String) {
        val s = _flow.value.firstOrNull { it.id == id } ?: return
        val rest = _flow.value - s
        save(rest)
        // Release permissions nobody else uses any more.
        val stillUsed = rest.flatMap { it.uris }.toSet()
        s.uris.filter { it !in stillUsed }.forEach { u ->
            runCatching {
                ctx.contentResolver.releasePersistableUriPermission(Uri.parse(u), Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    private fun persist(ctx: Context, uri: Uri) {
        runCatching { ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
    }
}

/** A file found through the Storage Access Framework. */
data class DocFile(
    val uri: Uri,
    val docId: String,
    val name: String,
    /** Folder names from the scanned root down to the file's parent. */
    val dirs: List<String>,
    val dirIds: List<String>,
    val size: Long,
    val modified: Long,
    val mime: String?,
) {
    val ext: String get() = name.substringAfterLast('.', "").lowercase()
    val isAudio: Boolean get() = ext in AUDIO_EXT || (mime?.startsWith("audio/") == true && ext !in PLAYLIST_EXT)
    val isImage: Boolean get() = ext in IMAGE_EXT
    val isCue: Boolean get() = ext == "cue"

    /** Best-effort absolute path (primary storage / SD card) to match MediaStore rows. */
    val path: String? get() = Saf.docIdToPath(docId)

    companion object {
        val AUDIO_EXT = setOf(
            "mp3", "m4a", "m4b", "aac", "ogg", "oga", "opus", "flac", "wav", "wma", "mka",
            "ape", "alac", "aif", "aiff", "amr", "3gp", "mp2", "ac3", "dts", "webm", "wv", "mpc",
        )
        val IMAGE_EXT = setOf("jpg", "jpeg", "png", "webp")
        private val PLAYLIST_EXT = setOf("m3u", "m3u8", "pls", "cue")
    }
}

object Saf {
    private val COLS = arrayOf(
        DocumentsContract.Document.COLUMN_DOCUMENT_ID,
        DocumentsContract.Document.COLUMN_DISPLAY_NAME,
        DocumentsContract.Document.COLUMN_MIME_TYPE,
        DocumentsContract.Document.COLUMN_SIZE,
        DocumentsContract.Document.COLUMN_LAST_MODIFIED,
    )

    fun treeLabel(tree: Uri): String {
        val id = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return tree.toString()
        val rel = id.substringAfter(':', "")
        return if (rel.isBlank()) (if (id.startsWith("primary")) "Внутренняя память" else id.substringBefore(':')) else rel.substringAfterLast('/')
    }

    fun treePath(tree: Uri): String {
        val id = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return ""
        val vol = id.substringBefore(':')
        val rel = id.substringAfter(':', "")
        val v = if (vol == "primary") "Память" else vol
        return if (rel.isBlank()) v else "$v/$rel"
    }

    fun docIdToPath(docId: String): String? {
        val colon = docId.indexOf(':')
        if (colon <= 0) return null
        val vol = docId.substring(0, colon)
        val rel = docId.substring(colon + 1)
        return when {
            vol == "primary" -> "/storage/emulated/0/$rel"
            vol.matches(Regex("[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}")) -> "/storage/$vol/$rel"
            else -> null
        }
    }

    fun displayName(ctx: Context, uri: Uri): String? = runCatching {
        ctx.contentResolver.query(uri, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    /** Single picked document → DocFile. */
    fun describe(ctx: Context, uri: Uri): DocFile? = runCatching {
        ctx.contentResolver.query(uri, COLS, null, null, null)?.use { c ->
            if (!c.moveToFirst()) return@use null
            DocFile(
                uri = uri,
                docId = c.getString(0) ?: uri.toString(),
                name = c.getString(1) ?: uri.lastPathSegment.orEmpty(),
                dirs = emptyList(),
                dirIds = emptyList(),
                mime = c.getString(2),
                size = if (c.isNull(3)) 0 else c.getLong(3),
                modified = if (c.isNull(4)) 0 else c.getLong(4),
            )
        }
    }.getOrNull()

    /** Recursively lists every file under a tree uri. Folders containing .nomedia are scanned too. */
    fun walk(ctx: Context, tree: Uri, maxDepth: Int = 12): List<DocFile> {
        val rootId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return emptyList()
        val out = ArrayList<DocFile>()
        fun visit(docId: String, dirs: List<String>, dirIds: List<String>, depth: Int) {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
            val sub = ArrayList<Pair<String, String>>()
            runCatching {
                ctx.contentResolver.query(children, COLS, null, null, null)?.use { c ->
                    while (c.moveToNext()) {
                        val id = c.getString(0) ?: continue
                        val name = c.getString(1) ?: continue
                        val mime = c.getString(2)
                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            if (!name.startsWith(".")) sub += id to name
                        } else {
                            out += DocFile(
                                uri = DocumentsContract.buildDocumentUriUsingTree(tree, id),
                                docId = id,
                                name = name,
                                dirs = dirs,
                                dirIds = dirIds,
                                mime = mime,
                                size = if (c.isNull(3)) 0 else c.getLong(3),
                                modified = if (c.isNull(4)) 0 else c.getLong(4),
                            )
                        }
                    }
                }
            }
            if (depth < maxDepth) sub.forEach { (id, name) -> visit(id, dirs + name, dirIds + id, depth + 1) }
        }
        visit(rootId, emptyList(), emptyList(), 0)
        return out
    }
}
