package com.nova.player.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate

data class BookFile(val uri: String, val name: String, val duration: Long, val marks: List<Mark> = emptyList()) {
    val title: String get() = name.substringBeforeLast('.', name)
}

data class Chapter(
    val index: Int,
    val title: String,
    val fileIndex: Int,
    /** Position inside the file. */
    val start: Long,
    val end: Long,
    /** Position inside the whole book. */
    val absStart: Long,
) {
    val length: Long get() = end - start
    val absEnd: Long get() = absStart + length
}

data class Book(
    val id: String,
    val title: String,
    val author: String?,
    val sourceId: String,
    val files: List<BookFile>,
    val cover: String?,
    val added: Long,
) {
    val duration: Long = files.sumOf { it.duration }

    /** Offsets of each file inside the book. */
    val offsets: LongArray = LongArray(files.size).also { arr ->
        var acc = 0L
        files.forEachIndexed { i, f -> arr[i] = acc; acc += f.duration }
    }

    val chapters: List<Chapter> by lazy {
        val out = ArrayList<Chapter>()
        files.forEachIndexed { fi, f ->
            val marks = f.marks.filter { it.startMs < f.duration || f.duration <= 0 }.sortedBy { it.startMs }
            if (marks.size > 1) {
                marks.forEachIndexed { mi, m ->
                    val end = marks.getOrNull(mi + 1)?.startMs ?: f.duration
                    val title = m.title.ifBlank { "Глава ${out.size + 1}" }
                    out += Chapter(out.size, title, fi, m.startMs, end, offsets[fi] + m.startMs)
                }
            } else {
                out += Chapter(out.size, f.title, fi, 0, f.duration, offsets[fi])
            }
        }
        out
    }

    fun abs(fileIndex: Int, pos: Long): Long =
        if (fileIndex in files.indices) offsets[fileIndex] + pos else 0

    /** Book position → (file, position in file). */
    fun locate(abs: Long): Pair<Int, Long> {
        if (files.isEmpty()) return 0 to 0
        val a = abs.coerceIn(0, duration)
        var i = files.lastIndex
        while (i > 0 && offsets[i] > a) i--
        return i to (a - offsets[i])
    }

    fun chapterAt(fileIndex: Int, pos: Long): Chapter? =
        chapters.lastOrNull { it.fileIndex < fileIndex || (it.fileIndex == fileIndex && it.start <= pos) } ?: chapters.firstOrNull()
}

data class Bookmark(val id: Long, val fileIndex: Int, val pos: Long, val note: String, val created: Long)

/** A position the listener left by jumping (chapter, bookmark, long seek) — for "undo". */
data class Jump(val fileIndex: Int, val pos: Long, val at: Long, val reason: String)

data class BookState(
    val fileIndex: Int = 0,
    val pos: Long = 0,
    /** 0 = use the default speed. */
    val speed: Float = 0f,
    val finished: Boolean = false,
    val lastPlayed: Long = 0,
    val listened: Long = 0,
    val bookmarks: List<Bookmark> = emptyList(),
    val characters: String = "",
    val jumps: List<Jump> = emptyList(),
    /** User-picked cover (file in app storage), empty = automatic. */
    val cover: String = "",
) {
    val started: Boolean get() = lastPlayed > 0 || fileIndex > 0 || pos > 0
}

enum class BookStatus { NEW, LISTENING, FINISHED }

fun BookState?.status(): BookStatus = when {
    this == null -> BookStatus.NEW
    finished -> BookStatus.FINISHED
    started -> BookStatus.LISTENING
    else -> BookStatus.NEW
}

object BookStore {
    private val scope = MainScope()
    private lateinit var app: Context

    private val _books = MutableStateFlow<List<Book>>(emptyList())
    val books: StateFlow<List<Book>> = _books
    private val _states = MutableStateFlow<Map<String, BookState>>(emptyMap())
    val states: StateFlow<Map<String, BookState>> = _states
    /** Listening time per day (yyyy-MM-dd → ms). */
    private val _days = MutableStateFlow<Map<String, Long>>(emptyMap())
    val days: StateFlow<Map<String, Long>> = _days

    /** Non-null while scanning: human readable progress. */
    val scanning = MutableStateFlow<String?>(null)
    private var scanJob: Job? = null
    private var saveJob: Job? = null

    private fun booksFile() = File(app.filesDir, "books.json")
    private fun stateFile() = File(app.filesDir, "book_state.json")

    fun init(context: Context) {
        app = context.applicationContext
        runCatching { if (booksFile().exists()) _books.value = parseBooks(JSONArray(booksFile().readText())) }
        runCatching {
            if (stateFile().exists()) {
                val o = JSONObject(stateFile().readText())
                val s = o.optJSONObject("books") ?: JSONObject()
                _states.value = s.keys().asSequence().associateWith { parseState(s.getJSONObject(it)) }
                val d = o.optJSONObject("days") ?: JSONObject()
                _days.value = d.keys().asSequence().associateWith { d.getLong(it) }
            }
        }
    }

    fun book(id: String?): Book? = id?.let { i -> _books.value.firstOrNull { it.id == i } }
    fun state(id: String): BookState = _states.value[id] ?: BookState()

    fun update(id: String, f: (BookState) -> BookState) {
        _states.value = _states.value + (id to f(state(id)))
        scheduleSave()
    }

    fun addListened(id: String, ms: Long) {
        if (ms <= 0) return
        update(id) { it.copy(listened = it.listened + ms) }
        val day = LocalDate.now().toString()
        _days.value = _days.value + (day to ((_days.value[day] ?: 0) + ms))
    }

    /** Copies a picked image into app storage and uses it as the book's cover. */
    fun setCover(id: String, source: Uri?) {
        scope.launch {
            val old = state(id).cover
            val path = if (source == null) "" else withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(app.filesDir, "covers").apply { mkdirs() }
                    val f = File(dir, "${stableId(id).toULong().toString(16)}_${System.currentTimeMillis()}.img")
                    app.contentResolver.openInputStream(source)!!.use { input -> f.outputStream().use { input.copyTo(it) } }
                    f.absolutePath
                }.getOrNull()
            } ?: return@launch
            if (old.isNotEmpty() && old != path) withContext(Dispatchers.IO) { runCatching { File(old).delete() } }
            update(id) { it.copy(cover = path) }
        }
    }

    fun todayListened(): Long = _days.value[LocalDate.now().toString()] ?: 0

    private fun scheduleSave() {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(1_500)
            saveNow()
        }
    }

    fun saveNow() {
        val books = JSONObject()
        _states.value.forEach { (k, v) -> books.put(k, stateJson(v)) }
        val days = JSONObject()
        _days.value.entries.sortedBy { it.key }.takeLast(400).forEach { days.put(it.key, it.value) }
        val txt = JSONObject().put("books", books).put("days", days).toString()
        runCatching {
            val tmp = File(app.filesDir, "book_state.tmp")
            tmp.writeText(txt)
            tmp.renameTo(stateFile())
        }
    }

    // ------------------------------------------------------------------ scanning

    fun rescan() {
        if (scanJob?.isActive == true) return
        scanJob = scope.launch {
            scanning.value = "Поиск файлов…"
            val result = withContext(Dispatchers.IO) { runCatching { scanAll() }.getOrNull() }
            if (result != null) {
                _books.value = result
                withContext(Dispatchers.IO) {
                    runCatching { booksFile().writeText(booksJson(result).toString()) }
                    AudioMeta.flush(app)
                }
            }
            scanning.value = null
        }
    }

    private fun scanAll(): List<Book> {
        val sources = SourceStore.books()
        if (sources.isEmpty()) return emptyList()
        val index = AudioMeta.storeIndex(app)
        val old = _books.value.associateBy { it.id }
        val out = ArrayList<Book>()
        for (s in sources) {
            when (s.kind) {
                SourceKind.BOOK_FILES -> {
                    val docs = s.uris.mapNotNull { Saf.describe(app, Uri.parse(it)) }
                    out += buildBook("f:${s.id}", s.label, null, s, docs, emptyList(), index, old)
                }
                SourceKind.BOOK_FOLDER -> {
                    val all = Saf.walk(app, Uri.parse(s.uris[0]))
                    val audio = all.filter { it.isAudio }
                    out += buildBook("d:${s.id}", Saf.treeLabel(Uri.parse(s.uris[0])), null, s, audio, all, index, old)
                }
                SourceKind.BOOK_ROOT -> out += scanRoot(s, index, old)
                else -> Unit
            }
        }
        return out.filter { it.files.isNotEmpty() }.distinctBy { it.id }
    }

    private val discName = Regex("^(cd|disc|disk|диск|часть|part|pt|том|vol|volume)[\\s._-]*\\d+.*|\\d{1,3}$", RegexOption.IGNORE_CASE)

    private fun scanRoot(s: Source, index: AudioMeta.StoreIndex, old: Map<String, Book>): List<Book> {
        val tree = Uri.parse(s.uris[0])
        val all = Saf.walk(app, tree)
        val audio = all.filter { it.isAudio }
        val out = ArrayList<Book>()
        val rootFiles = audio.filter { it.dirs.isEmpty() }
        if (rootFiles.isNotEmpty()) {
            val packed = rootFiles.all { it.ext in setOf("m4b", "m4a", "mp4") } || rootFiles.size == 1
            if (packed) {
                rootFiles.forEach { f -> out += buildBook("r:${f.docId}", f.name.substringBeforeLast('.'), null, s, listOf(f), emptyList(), index, old) }
            } else {
                out += buildBook("r:${s.id}", Saf.treeLabel(tree), null, s, rootFiles, all.filter { it.dirs.isEmpty() }, index, old)
            }
        }
        // Book folder of each nested file: its parent, or the grand-parent when the parent is "CD1" / "Часть 2" etc.
        val groups = LinkedHashMap<String, MutableList<DocFile>>()
        val levels = HashMap<String, Int>()
        for (f in audio) {
            if (f.dirs.isEmpty()) continue
            var level = f.dirs.size
            if (level >= 2 && discName.matches(f.dirs[level - 1].trim())) level--
            val key = f.dirIds[level - 1]
            groups.getOrPut(key) { ArrayList() } += f
            levels[key] = level
        }
        for ((dirId, files) in groups) {
            val level = levels[dirId] ?: continue
            val dirs = files[0].dirs
            val title = dirs[level - 1]
            val author = if (level >= 2) dirs[level - 2] else null
            val extras = all.filter { it.dirIds.size >= level && it.dirIds[level - 1] == dirId }
            out += buildBook("b:$dirId", title, author, s, files, extras, index, old)
        }
        return out
    }

    private fun buildBook(
        id: String,
        title: String,
        author: String?,
        s: Source,
        audio: List<DocFile>,
        extras: List<DocFile>,
        index: AudioMeta.StoreIndex,
        old: Map<String, Book>,
    ): Book {
        val sorted = audio.sortedWith(compareBy(NaturalOrder) { (it.dirs + it.name).joinToString("/") })
        val cues = extras.filter { it.isCue }.flatMap { ChapterReader.readCue(app, it.uri).entries }.associate { it.key to it.value }
        val files = sorted.mapIndexed { i, f ->
            scanning.value = "«$title»: ${i + 1} из ${sorted.size}"
            val m = AudioMeta.get(app, f, index, wantMarks = true)
            val cue = cues[f.name.substringBeforeLast('.').lowercase()] ?: if (sorted.size == 1 && cues.size == 1) cues.values.first() else null
            BookFile(f.uri.toString(), f.name, m.duration, if (m.marks.size > 1) m.marks else cue ?: emptyList())
        }
        val firstMeta = sorted.firstOrNull()?.let { AudioMeta.get(app, it, index) }
        val images = extras.filter { it.isImage }
        val cover = images.firstOrNull { it.name.lowercase().substringBeforeLast('.') in setOf("cover", "folder", "front", "обложка") }
            ?: images.maxByOrNull { it.size }
        val niceTitle = if (audio.size == 1 && firstMeta?.album != null && id.startsWith("r:")) firstMeta.album else title
        val book = Book(
            id = id,
            title = niceTitle,
            author = author ?: firstMeta?.artist,
            sourceId = s.id,
            files = files,
            cover = cover?.uri?.toString(),
            added = old[id]?.added ?: System.currentTimeMillis(),
        )
        // Carry over progress from Smart AudioBook Player the first time we see the book.
        if (_states.value[id] == null) {
            extras.filter { it.name == "position.sabp.dat" }.minByOrNull { it.dirs.size }?.let { f ->
                SabpImport.read(app, f.uri)?.let { r -> SabpImport.toState(book, r) }?.let { st ->
                    _states.value = _states.value + (id to st.copy(characters = "", jumps = emptyList()))
                    scheduleSave()
                }
            }
        }
        return book
    }

    // ------------------------------------------------------------------ json

    private fun booksJson(list: List<Book>) = JSONArray().also { arr ->
        list.forEach { b ->
            arr.put(
                JSONObject().put("id", b.id).put("t", b.title).put("a", b.author ?: "").put("s", b.sourceId)
                    .put("c", b.cover ?: "").put("ad", b.added)
                    .put("f", JSONArray().also { fa ->
                        b.files.forEach { f ->
                            val o = JSONObject().put("u", f.uri).put("n", f.name).put("d", f.duration)
                            if (f.marks.isNotEmpty()) o.put("m", JSONArray(f.marks.map { JSONArray().put(it.startMs).put(it.title) }))
                            fa.put(o)
                        }
                    })
            )
        }
    }

    private fun parseBooks(arr: JSONArray): List<Book> = (0 until arr.length()).map { i ->
        val o = arr.getJSONObject(i)
        val fa = o.getJSONArray("f")
        Book(
            id = o.getString("id"),
            title = o.optString("t"),
            author = o.optString("a").ifEmpty { null },
            sourceId = o.optString("s"),
            cover = o.optString("c").ifEmpty { null },
            added = o.optLong("ad"),
            files = (0 until fa.length()).map { j ->
                val f = fa.getJSONObject(j)
                val m = f.optJSONArray("m")
                BookFile(
                    f.getString("u"), f.optString("n"), f.optLong("d"),
                    m?.let { a -> (0 until a.length()).map { k -> a.getJSONArray(k).let { Mark(it.getLong(0), it.getString(1)) } } } ?: emptyList(),
                )
            },
        )
    }

    private fun stateJson(s: BookState) = JSONObject()
        .put("fi", s.fileIndex).put("p", s.pos).put("sp", s.speed.toDouble()).put("fin", s.finished)
        .put("lp", s.lastPlayed).put("ls", s.listened).put("ch", s.characters).put("cv", s.cover)
        .put("bm", JSONArray(s.bookmarks.map { JSONObject().put("id", it.id).put("fi", it.fileIndex).put("p", it.pos).put("n", it.note).put("c", it.created) }))
        .put("j", JSONArray(s.jumps.map { JSONObject().put("fi", it.fileIndex).put("p", it.pos).put("at", it.at).put("r", it.reason) }))

    private fun parseState(o: JSONObject): BookState {
        val bm = o.optJSONArray("bm") ?: JSONArray()
        val j = o.optJSONArray("j") ?: JSONArray()
        return BookState(
            fileIndex = o.optInt("fi"),
            pos = o.optLong("p"),
            speed = o.optDouble("sp", 0.0).toFloat(),
            finished = o.optBoolean("fin"),
            lastPlayed = o.optLong("lp"),
            listened = o.optLong("ls"),
            characters = o.optString("ch"),
            cover = o.optString("cv"),
            bookmarks = (0 until bm.length()).map { i ->
                bm.getJSONObject(i).let { Bookmark(it.getLong("id"), it.optInt("fi"), it.optLong("p"), it.optString("n"), it.optLong("c")) }
            },
            jumps = (0 until j.length()).map { i ->
                j.getJSONObject(i).let { Jump(it.optInt("fi"), it.optLong("p"), it.optLong("at"), it.optString("r")) }
            },
        )
    }
}
