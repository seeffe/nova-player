@file:OptIn(ExperimentalMaterial3Api::class)

package com.nova.player.ui

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nova.player.data.Audio
import com.nova.player.data.HistoryEntry
import com.nova.player.data.PlaybackHistory
import com.nova.player.data.Video
import com.nova.player.player.QueueItem
import com.nova.player.player.playQueue
import com.nova.player.player.toQueueItem
import com.nova.player.util.formatTime
import com.nova.player.util.pluralRu

// ---------------------------------------------------------------------------- home

@Composable
fun HomeScreen(vm: LibraryViewModel) {
    var showUrl by remember { mutableStateOf(false) }
    val pickers = rememberSourcePickers(vm)
    val scroll = TopAppBarDefaults.enterAlwaysScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            if (vm.searching) {
                SearchTopBar(vm)
            } else {
                TopAppBar(
                    title = { Text("Nova Player", fontWeight = FontWeight.Bold) },
                    actions = {
                        IconButton(onClick = { vm.searching = true }) { Icon(Icons.Rounded.Search, "Поиск") }
                        when (vm.tab) {
                            2 -> {
                                AddBookMenu(pickers)
                                BookSortMenu()
                            }
                            3 -> Unit
                            else -> {
                                if (vm.tab == 0) IconButton(onClick = { showUrl = true }) { Icon(Icons.Rounded.Link, "Сетевой поток") }
                                if (vm.tab == 1) IconButton(onClick = { vm.push(Route.Sources) }) { Icon(Icons.Rounded.Folder, "Папки и файлы") }
                                SortButton(vm)
                            }
                        }
                        IconButton(onClick = { vm.push(Route.Settings) }) { Icon(Icons.Rounded.Settings, "Настройки") }
                    },
                    scrollBehavior = scroll,
                    colors = TopAppBarDefaults.topAppBarColors(scrolledContainerColor = MaterialTheme.colorScheme.surface),
                )
            }
        },
        bottomBar = {
            Column {
                MiniPlayer(onOpenBook = { vm.push(Route.BookRoute(it)) })
                NavigationBar {
                    NavigationBarItem(
                        selected = vm.tab == 0,
                        onClick = { vm.tab = 0 },
                        icon = { Icon(Icons.Rounded.VideoLibrary, null) },
                        label = { Text("Видео") },
                    )
                    NavigationBarItem(
                        selected = vm.tab == 1,
                        onClick = { vm.tab = 1 },
                        icon = { Icon(Icons.Rounded.MusicNote, null) },
                        label = { Text("Музыка") },
                    )
                    NavigationBarItem(
                        selected = vm.tab == 2,
                        onClick = { vm.tab = 2 },
                        icon = { Icon(Icons.AutoMirrored.Rounded.MenuBook, null) },
                        label = { Text("Книги") },
                    )
                    NavigationBarItem(
                        selected = vm.tab == 3,
                        onClick = { vm.tab = 3 },
                        icon = { Icon(Icons.Rounded.History, null) },
                        label = { Text("Недавние") },
                    )
                }
            }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (vm.searching) {
                SearchResults(vm)
            } else {
                when (vm.tab) {
                    0 -> VideosTab(vm)
                    1 -> MusicTab(vm)
                    2 -> BooksTab(vm, pickers)
                    else -> RecentTab(vm)
                }
            }
        }
    }
    if (showUrl) NetworkStreamDialog(onDismiss = { showUrl = false })
}

@Composable
private fun SortButton(vm: LibraryViewModel) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { Icon(Icons.AutoMirrored.Rounded.Sort, "Сортировка и вид") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (vm.tab == 1) {
                listOf("Название", "Исполнитель", "Дата добавления", "Длительность").forEachIndexed { i, label ->
                    SortItem(label, vm.audioSort == i, vm.audioAsc) { vm.chooseAudioSort(i) }
                }
            } else {
                listOf("Название", "Дата", "Размер", "Длительность").forEachIndexed { i, label ->
                    SortItem(label, vm.videoSort == i, vm.videoAsc) { vm.chooseVideoSort(i) }
                }
                HorizontalDivider()
                DropdownMenuItem(
                    text = { Text(if (vm.folderMode) "Показать все видео" else "Показать папки") },
                    leadingIcon = { Icon(if (vm.folderMode) Icons.Rounded.VideoLibrary else Icons.Rounded.Folder, null) },
                    onClick = { vm.toggleFolderMode(); open = false },
                )
                DropdownMenuItem(
                    text = { Text(if (vm.grid) "Список" else "Сетка") },
                    leadingIcon = { Icon(if (vm.grid) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView, null) },
                    onClick = { vm.toggleGrid(); open = false },
                )
            }
        }
    }
}

@Composable
private fun SortItem(label: String, selected: Boolean, asc: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = {
            Text(
                label,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            )
        },
        trailingIcon = {
            if (selected) Icon(if (asc) Icons.Rounded.ArrowUpward else Icons.Rounded.ArrowDownward, null, tint = MaterialTheme.colorScheme.primary)
        },
        onClick = onClick,
    )
}

@Composable
private fun SearchTopBar(vm: LibraryViewModel) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    TopAppBar(
        navigationIcon = {
            IconButton(onClick = { vm.searching = false; vm.query = "" }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") }
        },
        title = {
            TextField(
                value = vm.query,
                onValueChange = { vm.query = it },
                placeholder = { Text("Поиск видео, музыки и книг") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        },
        actions = {
            if (vm.query.isNotEmpty()) IconButton(onClick = { vm.query = "" }) { Icon(Icons.Rounded.Close, "Очистить") }
        },
    )
}

// ---------------------------------------------------------------------------- videos

@Composable
private fun VideosTab(vm: LibraryViewModel) {
    val ctx = LocalContext.current
    val videos by vm.videos.collectAsStateWithLifecycle()
    val history by PlaybackHistory.flow.collectAsStateWithLifecycle()
    val histMap = remember(history) { history.associateBy { it.uri } }
    val sorted = remember(videos, vm.videoSort, vm.videoAsc) { vm.sortVideos(videos) }
    val folders = remember(sorted, vm.videoSort, vm.videoAsc) { vm.folders(sorted) }
    val byUri = remember(videos) { videos.associateBy { it.uri.toString() } }
    val continueList = remember(history, byUri) {
        history.asSequence()
            .filter { it.isVideo && it.resumable }
            .mapNotNull { e -> byUri[e.uri]?.let { it to e } }
            .take(12)
            .toList()
    }

    fun playInFolder(v: Video) {
        val list = folders.firstOrNull { it.id == v.folderId }?.videos ?: listOf(v)
        ctx.playQueue(list.map { it.toQueueItem() }, list.indexOf(v).coerceAtLeast(0))
    }

    val actions = rememberVideoActions(vm) { v -> playInFolder(v) }

    PullToRefreshBox(isRefreshing = vm.loading, onRefresh = { vm.refresh() }, modifier = Modifier.fillMaxSize()) {
        if (videos.isEmpty()) {
            if (vm.loadedOnce) EmptyState(Icons.Rounded.VideoLibrary, "Видео не найдены", "Снятые и скачанные видео появятся здесь. Потяните вниз, чтобы обновить.")
        } else if (vm.folderMode) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                if (continueList.isNotEmpty()) {
                    item(key = "continue") { ContinueRow(continueList) { v -> playInFolder(v) } }
                }
                item(key = "folders_header") {
                    SectionHeader("Папки · ${folders.size}")
                }
                items(folders, key = { it.id }) { f ->
                    val newCount = f.videos.count { isNew(it, histMap[it.uri.toString()]) }
                    FolderRow(f, newCount) { vm.push(Route.FolderRoute(f.id, f.name)) }
                }
            }
        } else {
            VideoList(
                videos = sorted,
                histMap = histMap,
                grid = vm.grid,
                header = if (continueList.isNotEmpty()) ({ ContinueRow(continueList) { v -> playInFolder(v) } }) else null,
                onPlay = { i -> ctx.playQueue(sorted.map { it.toQueueItem() }, i) },
                onMore = actions,
            )
        }
    }
}

@Composable
private fun ContinueRow(list: List<Pair<Video, HistoryEntry>>, onPlay: (Video) -> Unit) {
    Column {
        SectionHeader("Продолжить просмотр")
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(list, key = { it.first.id }) { (v, e) ->
                Column(
                    Modifier
                        .width(184.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onPlay(v) }
                ) {
                    VideoThumb(v.uri, Modifier.fillMaxWidth().aspectRatio(16f / 9f), progress = e.progress)
                    Spacer(Modifier.height(6.dp))
                    Text(v.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        "Осталось ${formatTime(e.duration - e.position)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.height(6.dp))
    }
}

/** Long-press / ⋮ actions for a video: sheet, info dialog, delete flow. */
@Composable
private fun rememberVideoActions(vm: LibraryViewModel, onPlay: (Video) -> Unit): (Video) -> Unit {
    var sheet by remember { mutableStateOf<Video?>(null) }
    var info by remember { mutableStateOf<Video?>(null) }
    var confirm by remember { mutableStateOf<Video?>(null) }
    val delete = rememberDeleter { uri ->
        PlaybackHistory.remove(uri.toString())
        vm.refresh(silent = true)
    }
    sheet?.let { v ->
        VideoActionsSheet(
            v = v,
            onDismiss = { sheet = null },
            onPlay = { onPlay(v) },
            onPlayFromStart = { PlaybackHistory.remove(v.uri.toString()); onPlay(v) },
            onInfo = { info = v },
            onDelete = { if (android.os.Build.VERSION.SDK_INT >= 30) delete(v.uri) else confirm = v },
        )
    }
    info?.let { VideoInfoDialog(it) { info = null } }
    confirm?.let { v -> ConfirmDeleteDialog(v.name, onConfirm = { delete(v.uri) }, onDismiss = { confirm = null }) }
    return { v -> sheet = v }
}

@Composable
private fun VideoList(
    videos: List<Video>,
    histMap: Map<String, HistoryEntry>,
    grid: Boolean,
    header: (@Composable () -> Unit)?,
    onPlay: (Int) -> Unit,
    onMore: (Video) -> Unit,
) {
    if (grid) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(168.dp),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (header != null) item(span = { GridItemSpan(maxLineSpan) }) { header() }
            gridItemsIndexed(videos, key = { _, v -> v.id }) { i, v ->
                VideoCard(v, histMap[v.uri.toString()], onClick = { onPlay(i) }, onMore = { onMore(v) })
            }
        }
    } else {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            if (header != null) item(key = "header") { header() }
            itemsIndexed(videos, key = { _, v -> v.id }) { i, v ->
                VideoRow(v, histMap[v.uri.toString()], onClick = { onPlay(i) }, onMore = { onMore(v) })
            }
        }
    }
}

@Composable
fun FolderScreen(vm: LibraryViewModel, route: Route.FolderRoute) {
    val ctx = LocalContext.current
    val videos by vm.videos.collectAsStateWithLifecycle()
    val history by PlaybackHistory.flow.collectAsStateWithLifecycle()
    val histMap = remember(history) { history.associateBy { it.uri } }
    val list = remember(videos, vm.videoSort, vm.videoAsc, route.id) { vm.sortVideos(videos.filter { it.folderId == route.id }) }
    val actions = rememberVideoActions(vm) { v -> ctx.playQueue(list.map { it.toQueueItem() }, list.indexOf(v).coerceAtLeast(0)) }
    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton(onClick = { vm.pop() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") } },
                title = {
                    Column {
                        Text(route.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${list.size} ${pluralRu(list.size, "видео", "видео", "видео")}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { if (list.isNotEmpty()) ctx.playQueue(list.map { it.toQueueItem() }, 0) }) {
                        Icon(Icons.Rounded.PlayArrow, "Воспроизвести всё")
                    }
                    SortButton(vm)
                },
            )
        },
        bottomBar = { MiniPlayer(onOpenBook = { vm.push(Route.BookRoute(it)) }) },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (list.isEmpty()) {
                EmptyState(Icons.Rounded.Folder, "Папка пуста", "В этой папке больше нет видео")
            } else {
                VideoList(
                    videos = list,
                    histMap = histMap,
                    grid = vm.grid,
                    header = null,
                    onPlay = { i -> ctx.playQueue(list.map { it.toQueueItem() }, i) },
                    onMore = actions,
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------- music

@Composable
private fun MusicTab(vm: LibraryViewModel) {
    val ctx = LocalContext.current
    val audios by vm.audios.collectAsStateWithLifecycle()
    val sorted = remember(audios, vm.audioSort, vm.audioAsc) { vm.sortAudios(audios) }
    val np = rememberNowPlaying()
    PullToRefreshBox(isRefreshing = vm.loading, onRefresh = { vm.refresh() }, modifier = Modifier.fillMaxSize()) {
        if (audios.isEmpty()) {
            if (vm.loadedOnce) EmptyState(Icons.Rounded.MusicNote, "Музыка не найдена", "Аудиофайлы с устройства появятся здесь. Свои папки и файлы можно добавить кнопкой с папкой вверху.")
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
                item(key = "actions") {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(onClick = { ctx.playQueue(sorted.map { it.toQueueItem() }, 0) }) {
                            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Слушать")
                        }
                        OutlinedButton(onClick = { ctx.playQueue(sorted.shuffled().map { it.toQueueItem() }, 0) }) {
                            Icon(Icons.Rounded.Shuffle, null, Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Перемешать")
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            "${sorted.size} ${pluralRu(sorted.size, "трек", "трека", "треков")}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                itemsIndexed(sorted, key = { _, a -> a.uri.toString() }) { i, a ->
                    AudioRow(a, playing = np.mediaId == a.uri.toString()) {
                        ctx.playQueue(sorted.map { it.toQueueItem() }, i)
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------- recent

@Composable
private fun RecentTab(vm: LibraryViewModel) {
    val ctx = LocalContext.current
    val history by PlaybackHistory.flow.collectAsStateWithLifecycle()
    val videos by vm.videos.collectAsStateWithLifecycle()
    val audios by vm.audios.collectAsStateWithLifecycle()
    val videoMap = remember(videos) { videos.associateBy { it.uri.toString() } }
    val audioMap = remember(audios) { audios.associateBy { it.uri.toString() } }
    var confirmClear by remember { mutableStateOf(false) }

    if (history.isEmpty()) {
        EmptyState(Icons.Rounded.History, "История пуста", "Здесь будут файлы, которые вы недавно открывали.")
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item(key = "header") {
            SectionHeader("Недавно открытые") {
                TextButton(onClick = { confirmClear = true }) { Text("Очистить") }
            }
        }
        items(history, key = { it.uri }) { e ->
            HistoryRow(
                e,
                onClick = {
                    val item = videoMap[e.uri]?.toQueueItem()
                        ?: audioMap[e.uri]?.toQueueItem()
                        ?: QueueItem(Uri.parse(e.uri), e.title, isVideo = e.isVideo)
                    ctx.playQueue(listOf(item), 0)
                },
                onRemove = { PlaybackHistory.remove(e.uri) },
            )
        }
    }
    if (confirmClear) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Очистить историю?") },
            text = { Text("Список недавних и сохранённые позиции просмотра будут удалены.") },
            confirmButton = { TextButton(onClick = { PlaybackHistory.clear(); confirmClear = false }) { Text("Очистить") } },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Отмена") } },
        )
    }
}

// ---------------------------------------------------------------------------- search

@Composable
private fun SearchResults(vm: LibraryViewModel) {
    val ctx = LocalContext.current
    val videos by vm.videos.collectAsStateWithLifecycle()
    val audios by vm.audios.collectAsStateWithLifecycle()
    val history by PlaybackHistory.flow.collectAsStateWithLifecycle()
    val histMap = remember(history) { history.associateBy { it.uri } }
    val q = vm.query.trim()
    val vr = remember(videos, q) { if (q.isEmpty()) emptyList() else vm.sortVideos(videos.filter { it.name.contains(q, true) || it.folderName.contains(q, true) }) }
    val ar = remember(audios, q) {
        if (q.isEmpty()) emptyList<Audio>()
        else vm.sortAudios(audios.filter { it.title.contains(q, true) || it.artist.contains(q, true) || it.album.contains(q, true) })
    }
    val books by com.nova.player.data.BookStore.books.collectAsStateWithLifecycle()
    val br = remember(books, q) { if (q.isEmpty()) emptyList() else books.filter { it.title.contains(q, true) || it.author?.contains(q, true) == true } }
    val actions = rememberVideoActions(vm) { v -> ctx.playQueue(listOf(v.toQueueItem()), 0) }
    if (q.isEmpty()) {
        EmptyState(Icons.Rounded.Search, "Поиск", "Введите название файла, папки, исполнителя или альбома")
        return
    }
    if (vr.isEmpty() && ar.isEmpty() && br.isEmpty()) {
        EmptyState(Icons.Rounded.SearchOff, "Ничего не найдено", "Попробуйте другой запрос")
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        if (br.isNotEmpty()) {
            item { SectionHeader("Книги · ${br.size}") }
            items(br, key = { "b${it.id}" }) { b ->
                Row(
                    Modifier.fillMaxWidth().clickable { vm.searching = false; vm.query = ""; vm.push(Route.BookRoute(b.id)) }.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BookCover(b, Modifier.size(52.dp), corner = 10)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(b.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        b.author?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
                    }
                }
            }
        }
        if (vr.isNotEmpty()) {
            item { SectionHeader("Видео · ${vr.size}") }
            itemsIndexed(vr, key = { _, v -> "v${v.id}" }) { i, v ->
                VideoRow(v, histMap[v.uri.toString()], onClick = { ctx.playQueue(vr.map { it.toQueueItem() }, i) }, onMore = { actions(v) })
            }
        }
        if (ar.isNotEmpty()) {
            item { SectionHeader("Музыка · ${ar.size}") }
            itemsIndexed(ar, key = { _, a -> "a${a.uri}" }) { i, a ->
                AudioRow(a, playing = false) { ctx.playQueue(ar.map { it.toQueueItem() }, i) }
            }
        }
    }
}
