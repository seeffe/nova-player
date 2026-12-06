@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)

package com.nova.player.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.List
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import com.nova.player.data.Book
import com.nova.player.data.BookState
import com.nova.player.data.BookStatus
import com.nova.player.data.BookStore
import com.nova.player.data.MediaThumb
import com.nova.player.data.NaturalOrder
import com.nova.player.data.Prefs
import com.nova.player.data.SourceKind
import com.nova.player.data.SourceStore
import com.nova.player.data.status
import com.nova.player.player.BookPlayer
import com.nova.player.player.SleepMode
import com.nova.player.util.formatTime
import com.nova.player.util.pluralRu
import com.nova.player.util.speedLabel
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------- helpers

fun formatLong(ms: Long): String {
    val m = (ms / 60_000).coerceAtLeast(0)
    val h = m / 60
    return when {
        h > 0 && m % 60 > 0 -> "$h ч ${m % 60} мин"
        h > 0 -> "$h ч"
        m > 0 -> "$m мин"
        else -> "< 1 мин"
    }
}

private val coverPalette = listOf(
    Color(0xFF2F4D27), Color(0xFF27453D), Color(0xFF3D3A22), Color(0xFF3A2A40), Color(0xFF223A4D), Color(0xFF4D2E27),
)

@Composable
fun BookCover(book: Book, modifier: Modifier = Modifier, corner: Int = 12) {
    val states by BookStore.states.collectAsStateWithLifecycle()
    val custom = states[book.id]?.cover?.takeIf { it.isNotEmpty() }
    val tone = coverPalette[(book.title.hashCode() and 0x7fffffff) % coverPalette.size]
    Box(
        modifier
            .clip(RoundedCornerShape(corner.dp))
            .background(Brush.linearGradient(listOf(tone, MaterialTheme.colorScheme.surfaceContainerLowest))),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.AutoMirrored.Rounded.MenuBook, null, tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f), modifier = Modifier.size(22.dp))
            Spacer(Modifier.height(4.dp))
            Text(
                book.title,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                fontSize = 10.sp,
                lineHeight = 12.sp,
            )
        }
        val model: Any? = custom?.let { java.io.File(it) } ?: book.cover?.let { Uri.parse(it) } ?: book.files.firstOrNull()?.let { MediaThumb(Uri.parse(it.uri), false) }
        if (model != null) {
            AsyncImage(model = model, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

private fun bookProgress(book: Book, st: BookState?): Float {
    if (st == null || book.duration <= 0) return 0f
    if (st.finished) return 1f
    return (book.abs(st.fileIndex, st.pos).toFloat() / book.duration).coerceIn(0f, 1f)
}

/** Pickers for library sources; results are stored and the library is rescanned. */
class SourcePickers(val pickFolder: (SourceKind) -> Unit, val pickFiles: (SourceKind) -> Unit)

@Composable
fun rememberSourcePickers(vm: LibraryViewModel): SourcePickers {
    val ctx = LocalContext.current
    var pendingKind by remember { mutableStateOf(SourceKind.BOOK_ROOT) }
    val tree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val s = SourceStore.addFolder(ctx, uri, pendingKind)
            if (s == null) Toast.makeText(ctx, "Эта папка уже добавлена", Toast.LENGTH_SHORT).show()
            vm.sourcesChanged(pendingKind.isBook)
        }
    }
    val docs = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            SourceStore.addFiles(ctx, uris, pendingKind)
            vm.sourcesChanged(pendingKind.isBook)
        }
    }
    return remember {
        SourcePickers(
            pickFolder = { k -> pendingKind = k; runCatching { tree.launch(null) } },
            pickFiles = { k -> pendingKind = k; runCatching { docs.launch(arrayOf("audio/*", "application/ogg", "application/octet-stream", "video/mp4")) } },
        )
    }
}

@Composable
fun AddBookMenu(pickers: SourcePickers) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Rounded.Add, "Добавить книги") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { MenuText("Папка с книгами", "Каждая подпапка — отдельная книга") },
                leadingIcon = { Icon(Icons.Rounded.CreateNewFolder, null) },
                onClick = { open = false; pickers.pickFolder(SourceKind.BOOK_ROOT) },
            )
            DropdownMenuItem(
                text = { MenuText("Одна книга — папка", "Все файлы внутри, включая CD1/CD2") },
                leadingIcon = { Icon(Icons.Rounded.Folder, null) },
                onClick = { open = false; pickers.pickFolder(SourceKind.BOOK_FOLDER) },
            )
            DropdownMenuItem(
                text = { MenuText("Одна книга — файлы", "Например, один .m4b или несколько mp3") },
                leadingIcon = { Icon(Icons.Rounded.AudioFile, null) },
                onClick = { open = false; pickers.pickFiles(SourceKind.BOOK_FILES) },
            )
        }
    }
}

@Composable
private fun MenuText(title: String, sub: String) {
    Column {
        Text(title)
        Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun BookSortMenu() {
    var open by remember { mutableStateOf(false) }
    var sort by remember { mutableIntStateOf(Prefs.bookSort) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.Rounded.SortByAlpha, "Сортировка книг") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            listOf("Недавние", "Название", "Автор", "Прогресс").forEachIndexed { i, label ->
                DropdownMenuItem(
                    text = { Text(label, color = if (sort == i) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface) },
                    trailingIcon = { if (sort == i) Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary) },
                    onClick = { sort = i; Prefs.bookSort = i; BookSortState.sort = i; open = false },
                )
            }
            HorizontalDivider()
            val grid = BookSortState.grid
            DropdownMenuItem(
                text = { Text(if (grid) "Показать списком" else "Показать плиткой") },
                leadingIcon = { Icon(if (grid) Icons.AutoMirrored.Rounded.List else Icons.Rounded.GridView, null) },
                onClick = { BookSortState.grid = !grid; Prefs.bookGrid = !grid; open = false },
            )
        }
    }
}

/** Opens the system photo picker and sets the picked image as the cover of a book. */
@Composable
fun rememberCoverPicker(): (String) -> Unit {
    var target by remember { mutableStateOf<String?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val id = target
        if (uri != null && id != null) BookStore.setCover(id, uri)
        target = null
    }
    return { id ->
        target = id
        runCatching { launcher.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
    }
}

object BookSortState {
    var grid by mutableStateOf(Prefs.bookGrid)
    var sort by mutableIntStateOf(Prefs.bookSort)
    var filter by mutableIntStateOf(Prefs.bookFilter)
}

// ---------------------------------------------------------------------------- library tab

@Composable
fun BooksTab(vm: LibraryViewModel, pickers: SourcePickers) {
    val ctx = LocalContext.current
    val books by BookStore.books.collectAsStateWithLifecycle()
    val states by BookStore.states.collectAsStateWithLifecycle()
    val sources by SourceStore.flow.collectAsStateWithLifecycle()
    val scanning by BookStore.scanning.collectAsStateWithLifecycle()
    val current by BookPlayer.bookId.collectAsStateWithLifecycle()
    val days by BookStore.days.collectAsStateWithLifecycle()
    val hasSources = sources.any { it.kind.isBook }

    if (!hasSources) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(28.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                Modifier.size(88.dp).clip(RoundedCornerShape(26.dp)).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.AutoMirrored.Rounded.MenuBook, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.primary) }
            Spacer(Modifier.height(20.dp))
            Text("Аудиокниги", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            Text(
                "Укажите папку, где лежат книги. Каждая подпапка станет книгой, а место остановки будет запоминаться для каждой отдельно.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            Button(onClick = { pickers.pickFolder(SourceKind.BOOK_ROOT) }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Rounded.CreateNewFolder, null); Spacer(Modifier.width(8.dp)); Text("Выбрать папку с книгами")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { pickers.pickFolder(SourceKind.BOOK_FOLDER) }, modifier = Modifier.fillMaxWidth()) { Text("Добавить одну книгу (папка)") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { pickers.pickFiles(SourceKind.BOOK_FILES) }, modifier = Modifier.fillMaxWidth()) { Text("Добавить файлы (.m4b, .mp3…)") }
        }
        return
    }

    val filter = BookSortState.filter
    val sort = BookSortState.sort
    val counts = remember(books, states) { books.groupingBy { states[it.id].status() }.eachCount() }
    val shown = remember(books, states, filter, sort) {
        val f = books.filter {
            when (filter) {
                1 -> states[it.id].status() == BookStatus.LISTENING
                2 -> states[it.id].status() == BookStatus.NEW
                3 -> states[it.id].status() == BookStatus.FINISHED
                else -> true
            }
        }
        when (sort) {
            1 -> f.sortedWith(compareBy(NaturalOrder) { it.title })
            2 -> f.sortedWith(compareBy<Book, String>(NaturalOrder) { it.author ?: "яяя" }.thenBy(NaturalOrder) { it.title })
            3 -> f.sortedByDescending { bookProgress(it, states[it.id]) }
            else -> f.sortedWith(compareByDescending<Book> { states[it.id]?.lastPlayed ?: 0 }.thenBy(NaturalOrder) { it.title })
        }
    }
    val last = remember(books, states) {
        books.filter { states[it.id].status() == BookStatus.LISTENING }.maxByOrNull { states[it.id]?.lastPlayed ?: 0 }
    }

    val pickCover = rememberCoverPicker()
    PullToRefreshBoxCompat(refreshing = scanning != null, onRefresh = { BookStore.rescan() }) {
        val grid = BookSortState.grid
        val full: (androidx.compose.foundation.lazy.grid.LazyGridItemSpanScope) -> androidx.compose.foundation.lazy.grid.GridItemSpan =
            { androidx.compose.foundation.lazy.grid.GridItemSpan(it.maxLineSpan) }
        androidx.compose.foundation.lazy.grid.LazyVerticalGrid(
            columns = if (grid) androidx.compose.foundation.lazy.grid.GridCells.Adaptive(112.dp) else androidx.compose.foundation.lazy.grid.GridCells.Fixed(1),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            scanning?.let { s ->
                item(key = "scan", span = full) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Text("Сканирование · $s", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                }
            }
            if (last != null) {
                item(key = "continue", span = full) {
                    ContinueBookCard(last, states[last.id], playing = current == last.id, today = days[java.time.LocalDate.now().toString()] ?: 0,
                        onOpen = { vm.push(Route.BookRoute(last.id)) },
                        onPlay = {
                            if (current == last.id) BookPlayer.toggle() else BookPlayer.open(ctx, last, play = true)
                        })
                }
            }
            item(key = "filters", span = full) {
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val labels = listOf(
                        "Все · ${books.size}",
                        "Слушаю · ${counts[BookStatus.LISTENING] ?: 0}",
                        "Новые · ${counts[BookStatus.NEW] ?: 0}",
                        "Прослушаны · ${counts[BookStatus.FINISHED] ?: 0}",
                    )
                    itemsIndexed(labels) { i, l ->
                        FilterChip(
                            selected = filter == i,
                            onClick = { BookSortState.filter = i; Prefs.bookFilter = i },
                            label = { Text(l) },
                        )
                    }
                }
            }
            if (shown.isEmpty() && scanning == null) {
                item(key = "empty", span = full) {
                    Box(Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                        Text(
                            if (books.isEmpty()) "В выбранных папках не нашлось аудиофайлов" else "Здесь пока пусто",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
            items(shown.size, key = { shown[it].id }) { i ->
                val b = shown[i]
                if (grid) BookTile(b, states[b.id], playing = current == b.id, onCover = pickCover, onClick = { vm.push(Route.BookRoute(b.id)) })
                else BookRow(b, states[b.id], playing = current == b.id, onCover = pickCover, onClick = { vm.push(Route.BookRoute(b.id)) })
            }
        }
    }
}

@Composable
private fun PullToRefreshBoxCompat(refreshing: Boolean, onRefresh: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    androidx.compose.material3.pulltorefresh.PullToRefreshBox(isRefreshing = false, onRefresh = onRefresh, modifier = Modifier.fillMaxSize(), content = content)
}

@Composable
private fun ContinueBookCard(book: Book, st: BookState?, playing: Boolean, today: Long, onOpen: () -> Unit, onPlay: () -> Unit) {
    val progress = bookProgress(book, st)
    val chapter = st?.let { book.chapterAt(it.fileIndex, it.pos) }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onOpen),
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("ПРОДОЛЖИТЬ", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                Spacer(Modifier.weight(1f))
                if (today > 0) Text("сегодня ${formatLong(today)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                BookCover(book, Modifier.size(84.dp), corner = 14)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(book.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    book.author?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    chapter?.let {
                        Spacer(Modifier.height(4.dp))
                        Text("Глава ${it.index + 1} из ${book.chapters.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.width(8.dp))
                FilledIconButton(onClick = onPlay, modifier = Modifier.size(56.dp)) {
                    Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, null, Modifier.size(30.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape), drawStopIndicator = {}, gapSize = 0.dp)
            Spacer(Modifier.height(6.dp))
            Row {
                Text("${(progress * 100).roundToInt()}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.weight(1f))
                val left = ((book.duration - book.abs(st?.fileIndex ?: 0, st?.pos ?: 0)) / BookPlayer.speedOf(book.id)).toLong()
                Text("осталось ${formatLong(left)}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun BookRow(b: Book, st: BookState?, playing: Boolean, onCover: (String) -> Unit, onClick: () -> Unit) {
    val status = st.status()
    val progress = bookProgress(b, st)
    var menu by remember { mutableStateOf(false) }
    Box {
        Row(
            Modifier
                .fillMaxWidth()
                .combinedClickable(onClick = onClick, onLongClick = { menu = true })
                .padding(horizontal = 16.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box {
                BookCover(b, Modifier.size(64.dp), corner = 10)
                if (playing) {
                    Box(Modifier.size(64.dp).clip(RoundedCornerShape(10.dp)).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    b.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    listOfNotNull(b.author, formatLong(b.duration), "${b.chapters.size} ${pluralRu(b.chapters.size, "глава", "главы", "глав")}").joinToString(" · "),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                when (status) {
                    BookStatus.NEW -> StatusPill("Новая", MaterialTheme.colorScheme.secondary)
                    BookStatus.FINISHED -> StatusPill("Прослушана", MaterialTheme.colorScheme.onSurfaceVariant)
                    BookStatus.LISTENING -> Row(verticalAlignment = Alignment.CenterVertically) {
                        LinearProgressIndicator(progress = { progress }, modifier = Modifier.weight(1f).height(4.dp).clip(CircleShape), drawStopIndicator = {}, gapSize = 0.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("${(progress * 100).roundToInt()}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        BookMenu(b, st, menu, onDismiss = { menu = false }, onCover = onCover)
    }
}

@Composable
private fun BookMenu(b: Book, st: BookState?, open: Boolean, onDismiss: () -> Unit, onCover: (String) -> Unit) {
    val status = st.status()
    DropdownMenu(expanded = open, onDismissRequest = onDismiss) {
        DropdownMenuItem(
            text = { Text("Своя обложка…") }, leadingIcon = { Icon(Icons.Rounded.Image, null) },
            onClick = { onDismiss(); onCover(b.id) },
        )
        if (st?.cover?.isNotEmpty() == true) DropdownMenuItem(
            text = { Text("Вернуть обложку из файлов") }, leadingIcon = { Icon(Icons.Rounded.HideImage, null) },
            onClick = { onDismiss(); BookStore.setCover(b.id, null) },
        )
        if (status != BookStatus.FINISHED) DropdownMenuItem(
            text = { Text("Отметить прослушанной") }, leadingIcon = { Icon(Icons.Rounded.DoneAll, null) },
            onClick = { onDismiss(); BookStore.update(b.id) { it.copy(finished = true, lastPlayed = maxOf(it.lastPlayed, 1)) } },
        )
        if (status != BookStatus.NEW) DropdownMenuItem(
            text = { Text("Отметить как новую") }, leadingIcon = { Icon(Icons.Rounded.RestartAlt, null) },
            onClick = { onDismiss(); BookStore.update(b.id) { it.copy(finished = false, fileIndex = 0, pos = 0, lastPlayed = 0) } },
        )
    }
}

@Composable
private fun BookTile(b: Book, st: BookState?, playing: Boolean, onCover: (String) -> Unit, onClick: () -> Unit) {
    val status = st.status()
    val progress = bookProgress(b, st)
    var menu by remember { mutableStateOf(false) }
    Box(Modifier.padding(horizontal = 6.dp, vertical = 8.dp).padding(start = 0.dp)) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .combinedClickable(onClick = onClick, onLongClick = { menu = true })
                .padding(4.dp),
        ) {
            Box {
                BookCover(b, Modifier.fillMaxWidth().aspectRatio(1f), corner = 14)
                if (playing) {
                    Box(Modifier.matchParentSize().clip(RoundedCornerShape(14.dp)).background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.GraphicEq, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
                    }
                }
                if (status == BookStatus.FINISHED) {
                    Icon(
                        Icons.Rounded.CheckCircle, "Прослушана", tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).background(MaterialTheme.colorScheme.surface, CircleShape),
                    )
                }
                if (status == BookStatus.LISTENING) {
                    LinearProgressIndicator(
                        progress = { progress },
                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp).height(4.dp).clip(CircleShape),
                        trackColor = Color.Black.copy(alpha = 0.55f),
                        drawStopIndicator = {}, gapSize = 0.dp,
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                b.title,
                style = MaterialTheme.typography.labelLarge,
                color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                minLines = 2,
            )
            Text(
                b.author ?: formatLong(b.duration),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        BookMenu(b, st, menu, onDismiss = { menu = false }, onCover = onCover)
    }
}

@Composable
private fun StatusPill(text: String, color: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = Modifier.border(1.dp, color.copy(alpha = 0.5f), CircleShape).padding(horizontal = 8.dp, vertical = 2.dp),
    )
}

// ---------------------------------------------------------------------------- player screen

private enum class BookSheet { None, Chapters, Bookmarks, Speed, Sleep, More, History, Characters }

@Composable
fun BookScreen(vm: LibraryViewModel, id: String) {
    val ctx = LocalContext.current
    val books by BookStore.books.collectAsStateWithLifecycle()
    val states by BookStore.states.collectAsStateWithLifecycle()
    val current by BookPlayer.bookId.collectAsStateWithLifecycle()
    val sleep by BookPlayer.sleep.collectAsStateWithLifecycle()
    val toast by BookPlayer.toast.collectAsStateWithLifecycle()
    val book = books.firstOrNull { it.id == id }
    if (book == null) {
        LaunchedEffect(Unit) { vm.pop() }
        return
    }
    val st = states[id] ?: BookState()
    val active = current == id

    // Load the book (paused) so the controls work right away.
    LaunchedEffect(id) { if (!active) BookPlayer.open(ctx, book, play = false) }

    var playing by remember { mutableStateOf(false) }
    var abs by remember { mutableLongStateOf(book.abs(st.fileIndex, st.pos)) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(active) {
        while (true) {
            val p = BookPlayer.player
            playing = p?.isPlaying == true || (p?.playWhenReady == true && p.playbackState == androidx.media3.common.Player.STATE_BUFFERING)
            if (active && p != null) abs = BookPlayer.currentAbs()
            now = System.currentTimeMillis()
            delay(250)
        }
    }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(toast) {
        toast?.let { snack.showSnackbar(it); BookPlayer.toast.value = null }
    }

    val (fi, pos) = book.locate(abs)
    val chapter = book.chapterAt(fi, pos) ?: book.chapters.firstOrNull()
    val speed = BookPlayer.speedOf(id)
    var sheet by remember { mutableStateOf(BookSheet.None) }
    var scrub by remember { mutableStateOf<Float?>(null) }

    Scaffold(
        snackbarHost = { SnackbarHost(snack) },
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { vm.pop() }) { Icon(Icons.Rounded.KeyboardArrowDown, "Свернуть") } },
                title = {},
                actions = {
                    IconButton(onClick = { sheet = BookSheet.Bookmarks }) {
                        BadgedBox(badge = { if (st.bookmarks.isNotEmpty()) Badge(containerColor = MaterialTheme.colorScheme.primary) { Text("${st.bookmarks.size}") } }) {
                            Icon(Icons.Rounded.Bookmarks, "Закладки")
                        }
                    }
                    IconButton(onClick = { sheet = BookSheet.More }) { Icon(Icons.Rounded.MoreVert, "Ещё") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
            )
        },
    ) { pad ->
        Column(
            Modifier
                .padding(pad)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BookCover(
                book,
                Modifier
                    .fillMaxWidth(0.78f)
                    .aspectRatio(1f)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp)),
                corner = 22,
            )
            Spacer(Modifier.height(18.dp))
            Text(book.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            book.author?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
            Spacer(Modifier.height(12.dp))
            // chapter chip
            Surface(
                onClick = { sheet = BookSheet.Chapters },
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Rounded.List, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        chapter?.let { "${it.index + 1}/${book.chapters.size} · ${it.title}" } ?: "—",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 260.dp),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))

            // chapter-relative seek bar
            val cStart = chapter?.absStart ?: 0
            val cLen = (chapter?.length ?: book.duration).coerceAtLeast(1)
            val inChapter = (abs - cStart).coerceIn(0, cLen)
            Slider(
                value = scrub ?: (inChapter.toFloat() / cLen),
                onValueChange = { scrub = it },
                onValueChangeFinished = {
                    scrub?.let { v -> BookPlayer.seekBook(cStart + (v * cLen).toLong(), record = false) }
                    scrub = null
                },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(Modifier.fillMaxWidth()) {
                val shown = scrub?.let { (it * cLen).toLong() } ?: inChapter
                Text(formatTime(shown), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text("−" + formatTime(((cLen - shown) / speed).toLong()), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(4.dp))
            val bookFrac = if (book.duration > 0) abs.toFloat() / book.duration else 0f
            Text(
                "Книга ${(bookFrac * 100).roundToInt()}% · осталось ${formatLong(((book.duration - abs) / speed).toLong())}" +
                    if (speed != 1f) " при ${speedLabel(speed)}" else "",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(18.dp))

            // transport
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { BookPlayer.prevChapter() }, modifier = Modifier.size(52.dp)) { Icon(Icons.Rounded.SkipPrevious, "Предыдущая глава", Modifier.size(32.dp)) }
                SkipButton(Prefs.bookSkipBack, forward = false) { BookPlayer.back() }
                FilledIconButton(onClick = { BookPlayer.toggle() }, modifier = Modifier.size(78.dp)) {
                    Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (playing) "Пауза" else "Слушать", Modifier.size(44.dp))
                }
                SkipButton(Prefs.bookSkipFwd, forward = true) { BookPlayer.forward() }
                IconButton(onClick = { BookPlayer.nextChapter() }, modifier = Modifier.size(52.dp)) { Icon(Icons.Rounded.SkipNext, "Следующая глава", Modifier.size(32.dp)) }
            }
            Spacer(Modifier.height(22.dp))

            // tools
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                ToolButton(Icons.Rounded.Speed, speedLabel(speed), active = speed != 1f) { sheet = BookSheet.Speed }
                val sleepLabel = when (val s = sleep) {
                    is SleepMode.Timer -> formatTime((s.endAt - now).coerceAtLeast(0))
                    is SleepMode.ChapterEnd -> "конец гл."
                    SleepMode.Off -> "Сон"
                }
                ToolButton(Icons.Rounded.Bedtime, sleepLabel, active = sleep !is SleepMode.Off) { sheet = BookSheet.Sleep }
                ToolButton(Icons.Rounded.BookmarkAdd, "Закладка") {
                    if (BookPlayer.addBookmark() != null) Toast.makeText(ctx, "Закладка добавлена", Toast.LENGTH_SHORT).show()
                }
                ToolButton(Icons.AutoMirrored.Rounded.Undo, "Назад", enabled = st.jumps.isNotEmpty()) { sheet = BookSheet.History }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    when (sheet) {
        BookSheet.None -> Unit
        BookSheet.Chapters -> ChaptersSheet(book, chapter?.index ?: 0, abs, onDismiss = { sheet = BookSheet.None })
        BookSheet.Bookmarks -> BookmarksSheet(book, st, onDismiss = { sheet = BookSheet.None })
        BookSheet.Speed -> SpeedSheet(speed, onDismiss = { sheet = BookSheet.None })
        BookSheet.Sleep -> SleepSheet(sleep, now, onDismiss = { sheet = BookSheet.None })
        BookSheet.History -> HistorySheet(book, st, onDismiss = { sheet = BookSheet.None })
        BookSheet.Characters -> CharactersSheet(book, st, onDismiss = { sheet = BookSheet.None })
        BookSheet.More -> MoreSheet(book, st, onDismiss = { sheet = BookSheet.None }, open = { sheet = it })
    }
}

@Composable
private fun SkipButton(seconds: Int, forward: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(60.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Replay, if (forward) "Вперёд на $seconds с" else "Назад на $seconds с", Modifier.size(44.dp).graphicsLayer { if (forward) scaleX = -1f })
            Text("$seconds", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, fontSize = 10.sp, modifier = Modifier.padding(top = 3.dp))
        }
    }
}

@Composable
private fun ToolButton(icon: ImageVector, label: String, active: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    val color = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        active -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Column(
        Modifier.clip(RoundedCornerShape(14.dp)).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp).widthIn(min = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(46.dp).clip(CircleShape).background(if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = color) }
        Spacer(Modifier.height(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
    }
}

// ---------------------------------------------------------------------------- sheets

@Composable
private fun Sheet(onDismiss: () -> Unit, title: String, trailing: @Composable (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
            trailing?.invoke()
        }
        content()
        Spacer(Modifier.navigationBarsPadding().height(12.dp))
    }
}

@Composable
private fun ChaptersSheet(book: Book, currentIndex: Int, abs: Long, onDismiss: () -> Unit) {
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentIndex - 2).coerceAtLeast(0))
    Sheet(onDismiss, "Главы · ${book.chapters.size}") {
        LazyColumn(state = listState, modifier = Modifier.fillMaxWidth().heightIn(max = 520.dp)) {
            items(book.chapters, key = { it.index }) { c ->
                val cur = c.index == currentIndex
                val done = c.absEnd <= abs
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { BookPlayer.goToChapter(c); onDismiss() }
                        .background(if (cur) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f) else Color.Transparent)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "${c.index + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (cur) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(36.dp),
                    )
                    Text(
                        c.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = when {
                            cur -> MaterialTheme.colorScheme.primary
                            done -> MaterialTheme.colorScheme.onSurfaceVariant
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        fontWeight = if (cur) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (done) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(8.dp))
                    Text(formatTime(c.length), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun BookmarksSheet(book: Book, st: BookState, onDismiss: () -> Unit) {
    var editing by remember { mutableStateOf<com.nova.player.data.Bookmark?>(null) }
    Sheet(onDismiss, "Закладки · ${st.bookmarks.size}", trailing = {
        TextButton(onClick = { BookPlayer.addBookmark()?.let { editing = it } }) {
            Icon(Icons.Rounded.BookmarkAdd, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Добавить")
        }
    }) {
        if (st.bookmarks.isEmpty()) {
            Text(
                "Закладок пока нет. Кнопка «Закладка» на экране плеера ставит её одним нажатием, а заметку можно дописать здесь.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(20.dp),
            )
        }
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 480.dp)) {
            items(st.bookmarks, key = { it.id }) { bm ->
                val c = book.chapterAt(bm.fileIndex, bm.pos)
                Row(
                    Modifier.fillMaxWidth().clickable { BookPlayer.goToBookmark(bm); onDismiss() }.padding(start = 20.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.Bookmark, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            bm.note.ifBlank { c?.title ?: "Закладка" },
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            "${c?.let { "Гл. ${it.index + 1} · " } ?: ""}${formatTime(book.abs(bm.fileIndex, bm.pos) - (c?.absStart ?: 0))} · ${
                                SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(bm.created))
                            }",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { editing = bm }) { Icon(Icons.Rounded.Edit, "Заметка", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    IconButton(onClick = { BookPlayer.deleteBookmark(book.id, bm.id) }) { Icon(Icons.Rounded.DeleteOutline, "Удалить", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
            }
        }
    }
    editing?.let { bm ->
        var text by remember(bm.id) { mutableStateOf(bm.note) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("Заметка к закладке") },
            text = { OutlinedTextField(value = text, onValueChange = { text = it }, placeholder = { Text("Что здесь важного?") }, minLines = 2) },
            confirmButton = { TextButton(onClick = { BookPlayer.editBookmark(book.id, bm.id, text.trim()); editing = null }) { Text("Сохранить") } },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("Отмена") } },
        )
    }
}

@Composable
private fun SpeedSheet(speed: Float, onDismiss: () -> Unit) {
    var v by remember { mutableFloatStateOf(speed) }
    Sheet(onDismiss, "Скорость · ${speedLabel(v)}") {
        Column(Modifier.padding(horizontal = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FilledTonalIconButton(onClick = { v = (v - 0.05f).coerceAtLeast(0.5f); BookPlayer.setSpeed(v) }) { Icon(Icons.Rounded.Remove, "Медленнее") }
                Slider(
                    value = v,
                    onValueChange = { v = (it * 20).roundToInt() / 20f },
                    onValueChangeFinished = { BookPlayer.setSpeed(v) },
                    valueRange = 0.5f..3.5f,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                )
                FilledTonalIconButton(onClick = { v = (v + 0.05f).coerceAtMost(3.5f); BookPlayer.setSpeed(v) }) { Icon(Icons.Rounded.Add, "Быстрее") }
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.8f, 1f, 1.1f, 1.2f, 1.25f, 1.3f, 1.4f, 1.5f, 1.75f, 2f, 2.5f, 3f).forEach { s ->
                    FilterChip(selected = kotlin.math.abs(v - s) < 0.01f, onClick = { v = s; BookPlayer.setSpeed(s) }, label = { Text(speedLabel(s)) })
                }
            }
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = { Prefs.bookDefaultSpeed = v }) {
                Text("Сделать ${speedLabel(v)} скоростью по умолчанию для новых книг")
            }
            Text(
                "Скорость запоминается для каждой книги отдельно. Голос не становится «мультяшным» — тон сохраняется.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SleepSheet(mode: SleepMode, now: Long, onDismiss: () -> Unit) {
    var custom by remember { mutableFloatStateOf(Prefs.bookSleepMinutes.toFloat()) }
    Sheet(onDismiss, when (mode) {
        is SleepMode.Timer -> "Таймер сна · ${formatTime((mode.endAt - now).coerceAtLeast(0))}"
        is SleepMode.ChapterEnd -> "Таймер сна · до конца главы"
        SleepMode.Off -> "Таймер сна"
    }) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(5, 10, 15, 20, 30, 45, 60, 90).forEach { m ->
                    FilterChip(
                        selected = mode is SleepMode.Timer && mode.minutes == m,
                        onClick = { BookPlayer.setSleepMinutes(m); onDismiss() },
                        label = { Text("$m мин") },
                    )
                }
                FilterChip(selected = mode is SleepMode.ChapterEnd, onClick = { BookPlayer.setSleepChapterEnd(); onDismiss() }, label = { Text("Конец главы") })
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Своё: ${custom.roundToInt()} мин", modifier = Modifier.width(120.dp))
                Slider(value = custom, onValueChange = { custom = it }, valueRange = 1f..180f, modifier = Modifier.weight(1f))
                TextButton(onClick = { BookPlayer.setSleepMinutes(custom.roundToInt()); onDismiss() }) { Text("Старт") }
            }
            if (mode !is SleepMode.Off) {
                OutlinedButton(onClick = { BookPlayer.setSleep(SleepMode.Off); onDismiss() }, modifier = Modifier.fillMaxWidth()) { Text("Выключить таймер") }
            }
            Spacer(Modifier.height(8.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            SheetSwitch(Icons.Rounded.Vibration, "Встряхнуть — продлить", "Встряхните телефон, пока таймер идёт, — он начнётся заново. В течение 5 минут после остановки встряхивание снова включит книгу.", Prefs.bookShake) { Prefs.bookShake = it }
            SheetSwitch(Icons.AutoMirrored.Rounded.VolumeUp, "Плавное затухание", "Последние 15 секунд громкость снижается, телефон коротко вибрирует.", Prefs.bookFade) { Prefs.bookFade = it }
            SheetSwitch(Icons.Rounded.NightsStay, "Ночной автотаймер", "С ${Prefs.bookNightFrom}:00 до ${Prefs.bookNightTo}:00 таймер на ${Prefs.bookSleepMinutes} мин включается сам при запуске книги.", Prefs.bookNightSleep) { Prefs.bookNightSleep = it }
        }
    }
}

@Composable
private fun SheetSwitch(icon: ImageVector, title: String, sub: String, initial: Boolean, onChange: (Boolean) -> Unit) {
    var on by remember { mutableStateOf(initial) }
    Row(
        Modifier.fillMaxWidth().clickable { on = !on; onChange(on) }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(sub, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = on, onCheckedChange = { on = it; onChange(it) })
    }
}

@Composable
private fun HistorySheet(book: Book, st: BookState, onDismiss: () -> Unit) {
    Sheet(onDismiss, "Вернуться назад") {
        Text(
            "Места, откуда вы перескакивали (главы, закладки, большая перемотка). Если промахнулись пальцем — нажмите, и книга вернётся туда.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
        )
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 460.dp)) {
            items(st.jumps) { j ->
                val c = book.chapterAt(j.fileIndex, j.pos)
                ListItem(
                    headlineContent = { Text("${c?.let { "Гл. ${it.index + 1} · " } ?: ""}${formatTime(book.abs(j.fileIndex, j.pos) - (c?.absStart ?: 0))}") },
                    supportingContent = { Text("${j.reason} · ${SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(j.at))}") },
                    leadingContent = { Icon(Icons.Rounded.History, null) },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    modifier = Modifier.clickable { BookPlayer.undoTo(j); onDismiss() },
                )
            }
        }
    }
}

@Composable
private fun CharactersSheet(book: Book, st: BookState, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(st.characters) }
    Sheet(onDismiss, "Персонажи и заметки", trailing = {
        TextButton(onClick = { BookStore.update(book.id) { it.copy(characters = text) }; onDismiss() }) { Text("Сохранить") }
    }) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            placeholder = { Text("Зориан — главный герой, застрял во временной петле\nЗак — …") },
            minLines = 8,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        )
    }
}

@Composable
private fun MoreSheet(book: Book, st: BookState, onDismiss: () -> Unit, open: (BookSheet) -> Unit) {
    var boost by remember { mutableFloatStateOf(Prefs.bookBoost) }
    val pickCover = rememberCoverPicker()
    Sheet(onDismiss, book.title) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            MoreItem(Icons.Rounded.Groups, "Персонажи и заметки", if (st.characters.isBlank()) "Список героев, чтобы не путаться" else st.characters.lineSequence().first()) { open(BookSheet.Characters) }
            MoreItem(Icons.AutoMirrored.Rounded.List, "Главы", "${book.chapters.size} · ${formatLong(book.duration)}") { open(BookSheet.Chapters) }
            MoreItem(Icons.Rounded.Image, "Своя обложка", if (st.cover.isEmpty()) "Выбрать картинку из галереи" else "Нажмите, чтобы заменить") { pickCover(book.id) }
            if (st.cover.isNotEmpty()) MoreItem(Icons.Rounded.HideImage, "Вернуть обложку из файлов", null) { BookStore.setCover(book.id, null); onDismiss() }
            MoreItem(Icons.Rounded.History, "История переходов", "${st.jumps.size} ${pluralRu(st.jumps.size, "место", "места", "мест")}") { open(BookSheet.History) }
            MoreItem(Icons.Rounded.Timer, "Прослушано", "${formatLong(st.listened)} в этой книге · сегодня ${formatLong(BookStore.todayListened())}") {}
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 6.dp))
            SheetSwitch(Icons.Rounded.GraphicEq, "Пропуск тишины", "Вырезает паузы чтеца — книга короче на 5–15%", Prefs.bookSkipSilence) { BookPlayer.setSkipSilence(it) }
            SheetSwitch(Icons.Rounded.Replay, "Умный откат после паузы", "После паузы отматывает 3–30 с, чтобы вспомнить контекст", Prefs.bookAutoRewind) { Prefs.bookAutoRewind = it }
            Text("Усиление громкости: +${(boost * 100).roundToInt()}%", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 6.dp))
            Slider(value = boost, onValueChange = { boost = it }, onValueChangeFinished = { BookPlayer.setBoost(boost) }, valueRange = 0f..1f)
            Text("Перемотка кнопками", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 4.dp))
            var back by remember { mutableIntStateOf(Prefs.bookSkipBack) }
            var fwd by remember { mutableIntStateOf(Prefs.bookSkipFwd) }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("назад", modifier = Modifier.width(58.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                listOf(5, 10, 15, 30, 60).forEach { s -> FilterChip(selected = back == s, onClick = { back = s; Prefs.bookSkipBack = s }, label = { Text("$s") }, modifier = Modifier.padding(end = 6.dp)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("вперёд", modifier = Modifier.width(58.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                listOf(5, 10, 15, 30, 60).forEach { s -> FilterChip(selected = fwd == s, onClick = { fwd = s; Prefs.bookSkipFwd = s }, label = { Text("$s") }, modifier = Modifier.padding(end = 6.dp)) }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 6.dp))
            if (st.finished) {
                MoreItem(Icons.Rounded.RestartAlt, "Начать заново", null) {
                    BookStore.update(book.id) { it.copy(finished = false) }
                    BookPlayer.seekBook(0, reason = "Начать заново"); onDismiss()
                }
            } else {
                MoreItem(Icons.Rounded.DoneAll, "Отметить прослушанной", null) {
                    BookStore.update(book.id) { it.copy(finished = true) }; onDismiss()
                }
            }
        }
    }
}

@Composable
private fun MoreItem(icon: ImageVector, title: String, sub: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            sub?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
    }
}

// ---------------------------------------------------------------------------- sources

@Composable
fun SourcesScreen(vm: LibraryViewModel) {
    val ctx = LocalContext.current
    val sources by SourceStore.flow.collectAsStateWithLifecycle()
    val pickers = rememberSourcePickers(vm)
    var onlySources by remember { mutableStateOf(Prefs.musicOnlySources) }
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { vm.pop() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") } },
                title = { Text("Папки и файлы") },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.padding(pad).fillMaxSize(), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                SectionHeader("Музыка")
                ListItem(
                    headlineContent = { Text("Только выбранные папки") },
                    supportingContent = {
                        Text(
                            if (onlySources) "Во вкладке «Музыка» — только то, что добавлено ниже"
                            else "Сейчас показывается вся музыка с телефона. Включите, чтобы оставить только свои папки и файлы"
                        )
                    },
                    trailingContent = {
                        Switch(checked = onlySources, onCheckedChange = { onlySources = it; Prefs.musicOnlySources = it; vm.refresh(silent = true) })
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                )
            }
            items(sources.filter { !it.kind.isBook }, key = { it.id }) { s -> SourceRow(s) { SourceStore.remove(ctx, s.id); vm.sourcesChanged(false) } }
            item {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pickers.pickFolder(SourceKind.MUSIC_FOLDER) }) { Icon(Icons.Rounded.CreateNewFolder, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Папка") }
                    OutlinedButton(onClick = { pickers.pickFiles(SourceKind.MUSIC_FILE) }) { Icon(Icons.Rounded.AudioFile, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Файлы") }
                }
            }
            item { SectionHeader("Аудиокниги") }
            items(sources.filter { it.kind.isBook }, key = { it.id }) { s -> SourceRow(s) { SourceStore.remove(ctx, s.id); vm.sourcesChanged(true) } }
            item {
                FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { pickers.pickFolder(SourceKind.BOOK_ROOT) }) { Text("Папка с книгами") }
                    OutlinedButton(onClick = { pickers.pickFolder(SourceKind.BOOK_FOLDER) }) { Text("Книга-папка") }
                    OutlinedButton(onClick = { pickers.pickFiles(SourceKind.BOOK_FILES) }) { Text("Книга-файлы") }
                }
                Text(
                    "Доступ выдаётся через системный выбор папки и сохраняется после перезапуска. Файлы с .nomedia и вне медиатеки тоже находятся.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                )
            }
        }
    }
}

@Composable
private fun SourceRow(s: com.nova.player.data.Source, onRemove: () -> Unit) {
    val (icon, kind) = when (s.kind) {
        SourceKind.MUSIC_FOLDER -> Icons.Rounded.Folder to "Папка с музыкой"
        SourceKind.MUSIC_FILE -> Icons.Rounded.AudioFile to "${s.uris.size} ${pluralRu(s.uris.size, "файл", "файла", "файлов")}"
        SourceKind.BOOK_ROOT -> Icons.Rounded.CreateNewFolder to "Папка с книгами"
        SourceKind.BOOK_FOLDER -> Icons.AutoMirrored.Rounded.MenuBook to "Книга (папка)"
        SourceKind.BOOK_FILES -> Icons.AutoMirrored.Rounded.MenuBook to "Книга (${s.uris.size} ${pluralRu(s.uris.size, "файл", "файла", "файлов")})"
    }
    val path = if (s.kind.isFolder) com.nova.player.data.Saf.treePath(Uri.parse(s.uris[0])) else null
    ListItem(
        headlineContent = { Text(s.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(listOfNotNull(kind, path).joinToString(" · "), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingContent = { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) },
        trailingContent = { IconButton(onClick = onRemove) { Icon(Icons.Rounded.Close, "Убрать") } },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}
