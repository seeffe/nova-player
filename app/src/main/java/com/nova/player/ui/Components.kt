@file:OptIn(UnstableApi::class, ExperimentalMaterial3Api::class)

package com.nova.player.ui

import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.text.format.DateUtils
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.ExoPlayer
import coil3.compose.AsyncImage
import com.nova.player.data.Audio
import com.nova.player.data.Folder
import com.nova.player.data.HistoryEntry
import com.nova.player.data.MediaThumb
import com.nova.player.data.PlaybackHistory
import com.nova.player.data.Prefs
import com.nova.player.data.Video
import com.nova.player.player.PlayerActivity
import com.nova.player.player.PlayerHolder
import com.nova.player.player.QueueItem
import com.nova.player.player.playQueue
import com.nova.player.util.formatDate
import com.nova.player.util.formatSize
import com.nova.player.util.formatTime
import com.nova.player.util.pluralRu
import com.nova.player.util.resolutionLabel
import kotlinx.coroutines.delay

// ---------------------------------------------------------------------------- thumbnails

@Composable
fun VideoThumb(
    uri: Uri?,
    modifier: Modifier = Modifier,
    duration: Long = 0,
    progress: Float = 0f,
    isVideo: Boolean = true,
    corner: Int = 12,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(corner.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            if (isVideo) Icons.Rounded.Movie else Icons.Rounded.MusicNote,
            null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
            modifier = Modifier.size(28.dp),
        )
        if (uri != null && (uri.scheme == "content" || uri.scheme == "file")) {
            AsyncImage(
                model = MediaThumb(uri, isVideo),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
        if (duration > 0) {
            Text(
                formatTime(duration),
                color = Color.White,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(5.dp)
                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(5.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
        if (progress > 0f) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color.Black.copy(alpha = 0.4f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).background(MaterialTheme.colorScheme.primary))
            }
        }
    }
}

@Composable
fun NewBadge() {
    Text(
        "NEW",
        color = Color.White,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

fun isNew(v: Video, history: HistoryEntry?): Boolean =
    history == null && System.currentTimeMillis() / 1000 - v.dateAdded < 3 * 24 * 3600

private fun videoInfoLine(v: Video): String = listOfNotNull(
    resolutionLabel(v.width, v.height),
    formatSize(v.size),
).joinToString(" · ")

// ---------------------------------------------------------------------------- rows

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoRow(v: Video, history: HistoryEntry?, onClick: () -> Unit, onMore: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onMore)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        VideoThumb(
            v.uri,
            Modifier.width(132.dp).aspectRatio(16f / 9f),
            duration = v.duration,
            progress = history?.progress ?: 0f,
        )
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(v.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isNew(v, history)) {
                    NewBadge()
                    Spacer(Modifier.width(6.dp))
                }
                Text(videoInfoLine(v), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        IconButton(onClick = onMore) { Icon(Icons.Rounded.MoreVert, "Действия", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoCard(v: Video, history: HistoryEntry?, onClick: () -> Unit, onMore: () -> Unit) {
    Column(
        Modifier
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onMore)
            .padding(4.dp)
    ) {
        VideoThumb(v.uri, Modifier.fillMaxWidth().aspectRatio(16f / 9f), v.duration, history?.progress ?: 0f)
        Spacer(Modifier.height(6.dp))
        Text(v.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isNew(v, history)) {
                NewBadge()
                Spacer(Modifier.width(6.dp))
            }
            Text(videoInfoLine(v), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun FolderRow(f: Folder, newCount: Int, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(54.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(30.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    f.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (newCount > 0) {
                    Spacer(Modifier.width(8.dp))
                    NewBadge()
                }
            }
            val n = f.videos.size
            Text(
                "$n ${pluralRu(n, "видео", "видео", "видео")} · ${formatSize(f.totalSize)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            f.path?.let {
                Text(
                    it.removePrefix("/storage/emulated/0"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun AudioRow(a: Audio, playing: Boolean, onClick: () -> Unit) {
    val primary = MaterialTheme.colorScheme.primary
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
            AsyncImage(
                model = if (Build.VERSION.SDK_INT >= 29) MediaThumb(a.uri, false) else a.artUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (playing) {
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.GraphicEq, null, tint = primary)
                }
            }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                a.title,
                style = MaterialTheme.typography.titleSmall,
                color = if (playing) primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                "${a.artist} · ${formatTime(a.duration)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun HistoryRow(e: HistoryEntry, onClick: () -> Unit, onRemove: () -> Unit) {
    val uri = remember(e.uri) { e.uri.toUri() }
    val local = uri.scheme == "content" || uri.scheme == "file"
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (local) {
            VideoThumb(
                uri,
                if (e.isVideo) Modifier.width(120.dp).aspectRatio(16f / 9f) else Modifier.size(64.dp),
                progress = e.progress,
                isVideo = e.isVideo,
            )
        } else {
            Box(
                Modifier.width(120.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Rounded.Link, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(e.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val status = when {
                e.finished -> "Просмотрено"
                e.duration > 0 -> "Осталось ${formatTime(e.duration - e.position)}"
                else -> null
            }
            val time = DateUtils.getRelativeTimeSpanString(e.lastPlayed, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
            Text(
                listOfNotNull(status, time).joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        IconButton(onClick = onRemove) { Icon(Icons.Rounded.Close, "Убрать из истории", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier, trailing: @Composable (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, text: String) {
    Column(
        Modifier.fillMaxSize().padding(40.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, null, Modifier.size(64.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

// ---------------------------------------------------------------------------- now playing

class NowPlaying(
    val player: ExoPlayer?,
    val mediaId: String?,
    val uri: Uri?,
    val title: String,
    val artist: String?,
    val isVideo: Boolean,
    val isPlaying: Boolean,
    val hasNext: Boolean,
    val progress: Float,
) {
    val active: Boolean get() = player != null && mediaId != null
}

@Composable
fun rememberNowPlaying(): NowPlaying {
    val player by PlayerHolder.playerFlow.collectAsStateWithLifecycle()
    var tick by remember { mutableIntStateOf(0) }
    var progress by remember { mutableFloatStateOf(0f) }
    DisposableEffect(player) {
        val p = player
        val l = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                tick++
            }
        }
        p?.addListener(l)
        onDispose { p?.removeListener(l) }
    }
    LaunchedEffect(player) {
        while (true) {
            val p = player
            progress = if (p != null && p.duration > 0) (p.currentPosition.toFloat() / p.duration).coerceIn(0f, 1f) else 0f
            delay(500)
        }
    }
    @Suppress("UNUSED_VARIABLE") val t = tick
    val p = player
    val item = p?.currentMediaItem
    val q = item?.localConfiguration?.tag as? QueueItem
    val tracks = p?.currentTracks
    return NowPlaying(
        player = p,
        mediaId = item?.mediaId,
        uri = item?.localConfiguration?.uri,
        title = p?.mediaMetadata?.title?.toString() ?: q?.title ?: "",
        artist = p?.mediaMetadata?.artist?.toString() ?: q?.subtitle,
        isVideo = if (tracks != null && !tracks.isEmpty) tracks.containsType(androidx.media3.common.C.TRACK_TYPE_VIDEO) else (q?.isVideo ?: true),
        isPlaying = p?.isPlaying == true,
        hasNext = p?.hasNextMediaItem() == true,
        progress = progress,
    )
}

@Composable
fun MiniPlayer(modifier: Modifier = Modifier, onOpenBook: ((String) -> Unit)? = null) {
    val np = rememberNowPlaying()
    val bookId by com.nova.player.player.BookPlayer.bookId.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val inPip by PlayerHolder.pipActive.collectAsStateWithLifecycle()
    AnimatedVisibility(np.active && !inPip, modifier, enter = expandVertically(), exit = shrinkVertically()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .fillMaxWidth()
                .clickable {
                    val b = bookId
                    if (b != null && onOpenBook != null) onOpenBook(b)
                    else ctx.startActivity(Intent(ctx, PlayerActivity::class.java))
                },
        ) {
            Column {
                Box(Modifier.fillMaxWidth().height(2.dp).background(MaterialTheme.colorScheme.outlineVariant)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(np.progress).background(MaterialTheme.colorScheme.primary))
                }
                Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    val book = com.nova.player.data.BookStore.book(bookId)
                    if (book != null) BookCover(book, Modifier.size(44.dp), corner = 8)
                    else VideoThumb(
                        np.uri,
                        if (np.isVideo) Modifier.width(72.dp).aspectRatio(16f / 9f) else Modifier.size(44.dp),
                        isVideo = np.isVideo,
                        corner = 8,
                    )
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(np.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        np.artist?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    IconButton(onClick = { np.player?.let { Util.handlePlayPauseButtonAction(it) } }) {
                        Icon(if (np.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, if (np.isPlaying) "Пауза" else "Играть")
                    }
                    if (book != null) {
                        IconButton(onClick = { com.nova.player.player.BookPlayer.back() }) { Icon(Icons.Rounded.Replay, "Назад") }
                    } else if (np.hasNext) {
                        IconButton(onClick = { np.player?.seekToNextMediaItem() }) { Icon(Icons.Rounded.SkipNext, "Следующий") }
                    }
                    IconButton(onClick = { PlayerHolder.release() }) { Icon(Icons.Rounded.Close, "Остановить") }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------- dialogs & actions

fun shareMedia(ctx: Context, uri: Uri, mime: String) {
    val i = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { ctx.startActivity(Intent.createChooser(i, "Поделиться")) }
}

/** Returns a function that deletes a MediaStore item, asking the system for consent where required. */
@Composable
fun rememberDeleter(onDeleted: (Uri) -> Unit): (Uri) -> Unit {
    val ctx = LocalContext.current
    var pending by remember { mutableStateOf<Uri?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        val u = pending
        if (res.resultCode == Activity.RESULT_OK && u != null) {
            if (Build.VERSION.SDK_INT == 29) runCatching { ctx.contentResolver.delete(u, null, null) }
            onDeleted(u)
        }
        pending = null
    }
    return { uri: Uri ->
        pending = uri
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                val pi = MediaStore.createDeleteRequest(ctx.contentResolver, listOf(uri))
                launcher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
            } else {
                ctx.contentResolver.delete(uri, null, null)
                onDeleted(uri)
            }
        } catch (e: SecurityException) {
            if (Build.VERSION.SDK_INT >= 29 && e is RecoverableSecurityException) {
                launcher.launch(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
            } else {
                Toast.makeText(ctx, "Не удалось удалить файл", Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {
            Toast.makeText(ctx, "Не удалось удалить файл", Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
fun VideoActionsSheet(
    v: Video,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onPlayFromStart: () -> Unit,
    onInfo: () -> Unit,
    onDelete: () -> Unit,
) {
    val ctx = LocalContext.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            VideoThumb(v.uri, Modifier.width(96.dp).aspectRatio(16f / 9f), v.duration, corner = 10)
            Spacer(Modifier.width(14.dp))
            Text(v.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(8.dp))
        SheetItem(Icons.Rounded.PlayArrow, "Воспроизвести") { onDismiss(); onPlay() }
        if (PlaybackHistory.get(v.uri.toString())?.resumable == true) {
            SheetItem(Icons.Rounded.Replay, "Смотреть с начала") { onDismiss(); onPlayFromStart() }
        }
        SheetItem(Icons.Rounded.Share, "Поделиться") { onDismiss(); shareMedia(ctx, v.uri, "video/*") }
        SheetItem(Icons.Rounded.Info, "Свойства") { onDismiss(); onInfo() }
        SheetItem(Icons.Rounded.Delete, "Удалить", MaterialTheme.colorScheme.error) { onDismiss(); onDelete() }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SheetItem(icon: ImageVector, text: String, tint: Color = MaterialTheme.colorScheme.onSurface, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(text, color = tint) },
        leadingContent = { Icon(icon, null, tint = tint) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
fun VideoInfoDialog(v: Video, onDismiss: () -> Unit) {
    val rows = listOfNotNull(
        "Название" to v.name,
        v.path?.let { "Путь" to it },
        "Размер" to formatSize(v.size),
        if (v.duration > 0) "Длительность" to formatTime(v.duration) else null,
        if (v.width > 0) "Разрешение" to "${v.width}×${v.height}" else null,
        "Изменён" to formatDate(v.dateModified),
    )
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text("OK") } },
        title = { Text("Свойства") },
        text = {
            Column {
                rows.forEach { (k, value) ->
                    Text(k, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(value, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 10.dp))
                }
            }
        },
    )
}

@Composable
fun ConfirmDeleteDialog(name: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Удалить файл?") },
        text = { Text("«$name» будет удалён с устройства без возможности восстановления.") },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onConfirm() }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

@Composable
fun NetworkStreamDialog(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    var url by remember { mutableStateOf("") }
    val recent = remember { Prefs.recentUrls }
    fun open() {
        val u = url.trim()
        if (u.isEmpty()) return
        val withScheme = if (u.contains("://")) u else "https://$u"
        Prefs.recentUrls = listOf(withScheme) + recent.filter { it != withScheme }
        val uri = withScheme.toUri()
        ctx.playQueue(listOf(QueueItem(uri, uri.lastPathSegment ?: uri.host ?: withScheme, isVideo = true)), 0)
        onDismiss()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Сетевой поток") },
        text = {
            Column {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Ссылка: http, https, rtsp, HLS, DASH") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { open() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (recent.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    Text("Недавние", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    recent.take(5).forEach { r ->
                        Text(
                            r,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth().clickable { url = r }.padding(vertical = 8.dp),
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { open() }, enabled = url.isNotBlank()) { Text("Открыть") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}
