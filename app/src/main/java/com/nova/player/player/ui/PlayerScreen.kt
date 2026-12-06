@file:OptIn(UnstableApi::class)

package com.nova.player.player.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Forward30
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Replay30
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import coil3.compose.AsyncImage
import com.nova.player.data.MediaThumb
import com.nova.player.data.Prefs
import com.nova.player.player.Indicator
import com.nova.player.player.Panel
import com.nova.player.player.PlayerActivity
import com.nova.player.player.PlayerState
import com.nova.player.util.formatTime
import com.nova.player.util.resolutionLabel
import com.nova.player.util.speedLabel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

private val Scrim = Color.Black.copy(alpha = 0.55f)
private val Dim = Color.White.copy(alpha = 0.7f)

@Composable
fun PlayerScreen(a: PlayerActivity) {
    val st = a.st
    CompositionLocalProvider(LocalContentColor provides Color.White) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            AndroidView(factory = { a.createPlayerView(it) }, modifier = Modifier.fillMaxSize())
            if (!st.isVideo) AudioArt(st)
            GestureLayer(a)
            if (st.indicator == null && (st.loading || (st.playbackState == Player.STATE_BUFFERING && st.playWhenReady))) {
                CircularProgressIndicator(
                    modifier = Modifier.align(Alignment.Center).size(56.dp),
                    color = Color.White,
                    strokeWidth = 3.dp,
                )
            }
            TapSeekOverlay(st)
            IndicatorOverlay(st, Modifier.align(Alignment.Center))
            if (st.fastPlay) FastPlayBadge(Modifier.align(Alignment.TopCenter).padding(top = 28.dp))
            if (!st.inPip) {
                AnimatedVisibility(
                    visible = st.controlsVisible && !st.locked && st.indicator == null,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(220)),
                ) { Controls(a) }
                AnimatedVisibility(
                    visible = st.controlsVisible && st.locked,
                    modifier = Modifier.align(Alignment.CenterStart),
                    enter = fadeIn(),
                    exit = fadeOut(),
                ) {
                    IconButton(
                        onClick = { a.toggleLock() },
                        modifier = Modifier
                            .windowInsetsPadding(WindowInsets.displayCutout)
                            .padding(start = 28.dp)
                            .size(60.dp)
                            .background(Scrim, CircleShape),
                    ) { Icon(Icons.Rounded.Lock, "Разблокировать", Modifier.size(28.dp)) }
                }
                MessageOverlay(st, Modifier.align(Alignment.TopCenter))
                ResumeHint(a, Modifier.align(Alignment.BottomStart))
                Panels(a)
                st.error?.let { ErrorCard(a, it) }
            }
        }
    }

    LaunchedEffect(st.controlsVisible, st.isPlaying, st.touchTick, st.panel, st.scrubbing, st.locked, st.isVideo, st.error) {
        val autoHide = st.locked || (st.isPlaying && st.isVideo)
        if (st.controlsVisible && autoHide && st.panel == Panel.None && !st.scrubbing && st.error == null) {
            delay(if (st.locked) 2_500 else 3_800)
            st.controlsVisible = false
        }
    }
    LaunchedEffect(st.indicatorTick) {
        delay(900)
        if (!st.gestureActive) st.indicator = null
    }
}

// ---------------------------------------------------------------------------- gestures

@Composable
private fun GestureLayer(a: PlayerActivity) {
    val st = a.st
    val scope = rememberCoroutineScope()
    Box(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                val slop = viewConfiguration.touchSlop
                val longPress = viewConfiguration.longPressTimeoutMillis
                val doubleTapTimeout = 260L
                val edge = 36.dp.toPx()
                var lastTapAt = 0L
                var lastTapPos = Offset.Zero
                var chainUntil = 0L
                var chainZone = 0
                var singleJob: Job? = null

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val start = down.position
                    val w = size.width.toFloat()
                    val h = size.height.toFloat()
                    var last = start
                    // 1 = tap, 2 = drag, 3 = pinch, 4 = long press
                    val kind = withTimeoutOrNull(longPress) {
                        var r = 0
                        while (r == 0) {
                            val ev = awaitPointerEvent()
                            if (ev.changes.count { it.pressed } >= 2) {
                                r = 3
                            } else {
                                val c = ev.changes.firstOrNull { it.id == down.id }
                                if (c == null || !c.pressed) {
                                    r = 1
                                } else {
                                    last = c.position
                                    if ((c.position - start).getDistance() > slop) r = 2
                                }
                            }
                        }
                        r
                    } ?: 4

                    val zone = when {
                        start.x < w * 0.35f -> -1
                        start.x > w * 0.65f -> 1
                        else -> 0
                    }
                    val nearEdge = start.y < edge || start.y > h - edge

                    when (kind) {
                        1 -> {
                            val now = SystemClock.uptimeMillis()
                            val dt = Prefs.gDoubleTap && !st.locked
                            if (!dt) {
                                a.onTap()
                            } else if (zone != 0 && now < chainUntil && zone == chainZone) {
                                singleJob?.cancel()
                                a.tapSeek(zone)
                                chainUntil = now + 650
                            } else if (now - lastTapAt < doubleTapTimeout && (start - lastTapPos).getDistance() < 120.dp.toPx()) {
                                singleJob?.cancel()
                                lastTapAt = 0
                                if (zone == 0) {
                                    a.togglePlay()
                                } else {
                                    a.tapSeek(zone)
                                    chainZone = zone
                                    chainUntil = now + 650
                                }
                            } else {
                                lastTapAt = now
                                lastTapPos = start
                                singleJob = scope.launch {
                                    delay(doubleTapTimeout)
                                    a.onTap()
                                }
                            }
                        }

                        2 -> {
                            val d = last - start
                            val mode = if (abs(d.x) > abs(d.y)) 0 else if (start.x < w / 2) 1 else 2
                            val enabled = !st.locked && !nearEdge && when (mode) {
                                0 -> Prefs.gSeek
                                1 -> Prefs.gBrightness
                                else -> Prefs.gVolume
                            }
                            if (!enabled) {
                                consumeUntilUp()
                            } else {
                                when (mode) {
                                    0 -> a.beginSeekGesture()
                                    1 -> a.beginBrightness()
                                    else -> a.beginVolume()
                                }
                                drag(down.id) { c ->
                                    val delta = c.positionChange()
                                    c.consume()
                                    when (mode) {
                                        0 -> a.onSeekGesture(delta.x / w)
                                        1 -> a.onBrightness(-delta.y / h)
                                        else -> a.onVolume(-delta.y / h)
                                    }
                                }
                                when (mode) {
                                    0 -> a.endSeekGesture()
                                    1 -> a.endBrightness()
                                    else -> a.endVolume()
                                }
                            }
                        }

                        3 -> {
                            if (st.locked || !Prefs.gPinch) {
                                consumeUntilUp()
                            } else {
                                a.beginZoom()
                                while (true) {
                                    val ev = awaitPointerEvent()
                                    if (ev.changes.none { it.pressed }) break
                                    val z = ev.calculateZoom()
                                    if (z != 1f) a.onZoom(z)
                                    ev.changes.forEach { it.consume() }
                                }
                                a.endZoom()
                            }
                        }

                        else -> {
                            if (!st.locked && Prefs.gLongPress && st.isPlaying) {
                                a.startFastPlay()
                                consumeUntilUp()
                                a.stopFastPlay()
                            } else {
                                consumeUntilUp()
                            }
                        }
                    }
                }
            }
    )
}

private suspend fun AwaitPointerEventScope.consumeUntilUp() {
    while (true) {
        val ev = awaitPointerEvent()
        ev.changes.forEach { it.consume() }
        if (ev.changes.none { it.pressed }) break
    }
}

// ---------------------------------------------------------------------------- controls

@Composable
private fun Controls(a: PlayerActivity) {
    val st = a.st
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(140.dp)
                .align(Alignment.TopCenter)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent)))
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(if (st.isVideo) 200.dp else 300.dp)
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
        )
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.displayCutout)
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            TopBar(a)
            Spacer(Modifier.weight(1f))
            if (!st.isVideo) {
                CenterButtons(a, Modifier.align(Alignment.CenterHorizontally).padding(bottom = 8.dp))
            }
            BottomBar(a)
        }
        if (st.isVideo) CenterButtons(a, Modifier.align(Alignment.Center))
    }
}

@Composable
private fun TopBar(a: PlayerActivity) {
    val st = a.st
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { a.onBackButton() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Назад") }
        Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
            Text(
                st.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val sub = buildList {
                if (st.count > 1) add("${st.index + 1} из ${st.count}")
                if (st.isVideo) resolutionLabel(st.videoW, st.videoH)?.let { add(it) }
                if (!st.isVideo) st.artist?.let { add(it) }
                if (st.sleepAt != 0L) add("таймер сна")
            }.joinToString(" · ")
            if (sub.isNotEmpty()) {
                Text(sub, style = MaterialTheme.typography.labelMedium, color = Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (st.speed != 1f) {
            TextButton(onClick = { st.panel = Panel.Speed }) {
                Text(speedLabel(st.speed), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
        }
        IconButton(onClick = { st.panel = Panel.Subtitle }) { Icon(Icons.Rounded.Subtitles, "Субтитры") }
        IconButton(onClick = { st.panel = Panel.Audio }) { Icon(Icons.Rounded.Audiotrack, "Аудиодорожка") }
        if (st.count > 1) {
            IconButton(onClick = { st.panel = Panel.Playlist }) { Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, "Плейлист") }
        }
        IconButton(onClick = { st.panel = Panel.Menu }) { Icon(Icons.Rounded.MoreVert, "Ещё") }
    }
}

private fun replayIcon(step: Int): ImageVector = when (step) {
    5 -> Icons.Rounded.Replay5
    10 -> Icons.Rounded.Replay10
    30 -> Icons.Rounded.Replay30
    else -> Icons.Rounded.FastRewind
}

private fun forwardIcon(step: Int): ImageVector = when (step) {
    5 -> Icons.Rounded.Forward5
    10 -> Icons.Rounded.Forward10
    30 -> Icons.Rounded.Forward30
    else -> Icons.Rounded.FastForward
}

@Composable
private fun CenterButtons(a: PlayerActivity, modifier: Modifier) {
    val st = a.st
    val step = Prefs.seekStep
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        RoundButton(Icons.Rounded.SkipPrevious, "Предыдущий", 52.dp) { a.prev() }
        RoundButton(replayIcon(step), "Назад $step сек", 52.dp) { a.seekBy(-step * 1000L) }
        val ended = st.playbackState == Player.STATE_ENDED
        Box(
            Modifier
                .size(76.dp)
                .clip(CircleShape)
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable { a.togglePlay() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                when {
                    ended -> Icons.Rounded.Replay
                    st.playWhenReady -> Icons.Rounded.Pause
                    else -> Icons.Rounded.PlayArrow
                },
                contentDescription = if (st.playWhenReady) "Пауза" else "Играть",
                modifier = Modifier.size(46.dp),
            )
        }
        RoundButton(forwardIcon(step), "Вперёд $step сек", 52.dp) { a.seekBy(step * 1000L) }
        RoundButton(Icons.Rounded.SkipNext, "Следующий", 52.dp, enabled = st.hasNext) { a.next() }
    }
}

@Composable
private fun RoundButton(icon: ImageVector, desc: String, size: androidx.compose.ui.unit.Dp, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.3f))
            .clickable(enabled = enabled, onClick = onClick)
            .alpha(if (enabled) 1f else 0.35f),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, desc, Modifier.size(30.dp)) }
}

@Composable
private fun BottomBar(a: PlayerActivity) {
    val st = a.st
    val primary = MaterialTheme.colorScheme.primary
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                formatTime(st.position),
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 10.dp),
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            )
            SeekBar(
                position = st.position,
                duration = st.duration,
                buffered = st.buffered,
                onStart = { a.seekBarStart() },
                onMove = { a.seekBarMove(it) },
                onEnd = { a.seekBarEnd(it) },
                modifier = Modifier.weight(1f),
            )
            Text(
                if (st.duration <= 0) "LIVE" else if (st.showRemaining) "−" + formatTime(st.duration - st.position) else formatTime(st.duration),
                fontSize = 13.sp,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable { a.toggleRemaining() }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { a.toggleLock() }) { Icon(Icons.Rounded.LockOpen, "Заблокировать экран") }
            if (st.isVideo) {
                IconButton(onClick = { a.cycleAspect() }) { Icon(Icons.Rounded.AspectRatio, "Масштаб") }
                IconButton(onClick = { a.cycleOrientation() }) { Icon(Icons.Rounded.ScreenRotation, "Ориентация") }
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { st.panel = Panel.Speed }) { Icon(Icons.Rounded.Speed, "Скорость") }
            IconButton(onClick = { a.cycleRepeat() }) {
                Icon(
                    if (st.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                    "Повтор",
                    tint = if (st.repeatMode != Player.REPEAT_MODE_OFF) primary else Color.White,
                )
            }
            if (st.isVideo && a.pipSupported) {
                IconButton(onClick = { a.enterPip() }) { Icon(Icons.Rounded.PictureInPictureAlt, "Картинка в картинке") }
            }
            if (st.isVideo) {
                IconButton(onClick = { a.toggleBackground() }) {
                    Icon(Icons.Rounded.Headphones, "Фоновое воспроизведение", tint = if (st.bgAudio) primary else Color.White)
                }
            }
        }
    }
}

@Composable
fun SeekBar(
    position: Long,
    duration: Long,
    buffered: Long,
    onStart: () -> Unit,
    onMove: (Long) -> Unit,
    onEnd: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val primary = MaterialTheme.colorScheme.primary
    var dragging by remember { mutableStateOf(false) }
    var frac by remember { mutableFloatStateOf(0f) }
    val enabled = duration > 0
    val shown = when {
        dragging -> frac
        enabled -> (position.toFloat() / duration).coerceIn(0f, 1f)
        else -> 0f
    }
    val bufFrac = if (enabled) (buffered.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val thumb by animateDpAsState(if (dragging) 9.dp else 6.5.dp, label = "thumb")
    val track by animateDpAsState(if (dragging) 5.dp else 3.5.dp, label = "track")
    Canvas(
        modifier
            .height(36.dp)
            .pointerInput(duration) {
                if (!enabled) return@pointerInput
                detectTapGestures(onTap = { o ->
                    val f = (o.x / size.width).coerceIn(0f, 1f)
                    onEnd((f * duration).toLong())
                })
            }
            .pointerInput(duration) {
                if (!enabled) return@pointerInput
                detectHorizontalDragGestures(
                    onDragStart = { o ->
                        dragging = true
                        frac = (o.x / size.width).coerceIn(0f, 1f)
                        onStart()
                        onMove((frac * duration).toLong())
                    },
                    onDragEnd = {
                        dragging = false
                        onEnd((frac * duration).toLong())
                    },
                    onDragCancel = {
                        dragging = false
                        onEnd((frac * duration).toLong())
                    },
                    onHorizontalDrag = { change, amount ->
                        change.consume()
                        frac = (frac + amount / size.width).coerceIn(0f, 1f)
                        onMove((frac * duration).toLong())
                    },
                )
            }
    ) {
        val cy = size.height / 2
        val th = track.toPx()
        drawLine(Color.White.copy(alpha = 0.25f), Offset(0f, cy), Offset(size.width, cy), th, StrokeCap.Round)
        if (bufFrac > 0f) drawLine(Color.White.copy(alpha = 0.45f), Offset(0f, cy), Offset(size.width * bufFrac, cy), th, StrokeCap.Round)
        if (shown > 0f) drawLine(primary, Offset(0f, cy), Offset(size.width * shown, cy), th, StrokeCap.Round)
        if (enabled) drawCircle(primary, thumb.toPx(), Offset(size.width * shown, cy))
    }
}

// ---------------------------------------------------------------------------- overlays

@Composable
private fun BoxScope.TapSeekOverlay(st: PlayerState) {
    val ts = st.tapSeek ?: return
    LaunchedEffect(ts) {
        delay(750)
        if (st.tapSeek == ts) st.tapSeek = null
    }
    val left = ts.zone < 0
    Box(
        Modifier
            .fillMaxHeight()
            .fillMaxWidth(0.36f)
            .align(if (left) Alignment.CenterStart else Alignment.CenterEnd)
            .clip(
                if (left) RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50)
                else RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50)
            )
            .background(Color.White.copy(alpha = 0.12f)),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(if (left) Icons.Rounded.FastRewind else Icons.Rounded.FastForward, null, Modifier.size(40.dp))
            Text("${ts.seconds} сек", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        }
    }
}

@Composable
private fun IndicatorOverlay(st: PlayerState, modifier: Modifier) {
    var last by remember { mutableStateOf<Indicator?>(null) }
    st.indicator?.let { last = it }
    AnimatedVisibility(
        visible = st.indicator != null,
        modifier = modifier,
        enter = fadeIn(tween(90)),
        exit = fadeOut(tween(260)),
    ) {
        Surface(color = Scrim, contentColor = Color.White, shape = RoundedCornerShape(20.dp)) {
            when (val i = last) {
                is Indicator.Seek -> Column(
                    Modifier.padding(horizontal = 28.dp, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        formatTime(i.target),
                        fontSize = 32.sp,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.headlineMedium.copy(fontFeatureSettings = "tnum"),
                    )
                    Text(
                        (if (i.delta >= 0) "+" else "−") + formatTime(abs(i.delta)) + "  /  " + formatTime(i.duration),
                        color = Dim,
                        style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                    )
                }
                is Indicator.Brightness -> LevelIndicator(Icons.Rounded.BrightnessMedium, i.value, "${(i.value * 100).roundToInt()}%")
                is Indicator.Volume -> {
                    val icon = if (i.level <= 0.001f) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp
                    if (i.boosted) {
                        LevelIndicator(icon, (i.level - 1f).coerceIn(0f, 1f), "${(i.level * 100).roundToInt()}%", MaterialTheme.colorScheme.primary, "Усиление")
                    } else {
                        LevelIndicator(icon, i.level.coerceIn(0f, 1f), "${(i.level * 100).roundToInt()}%")
                    }
                }
                is Indicator.Zoom -> Row(Modifier.padding(horizontal = 22.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.ZoomIn, null)
                    Spacer(Modifier.width(10.dp))
                    Text("${(i.value * 100).roundToInt()}%", fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                }
                null -> {}
            }
        }
    }
}

@Composable
private fun LevelIndicator(icon: ImageVector, fraction: Float, label: String, color: Color = Color.White, caption: String? = null) {
    Column(Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
        Row(Modifier.width(240.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(26.dp), tint = color)
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier
                    .weight(1f)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.25f))
            ) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(color))
            }
            Spacer(Modifier.width(12.dp))
            Text(
                label,
                modifier = Modifier.width(48.dp),
                textAlign = TextAlign.End,
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            )
        }
        if (caption != null) Text(caption, color = color, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 38.dp, top = 4.dp))
    }
}

@Composable
private fun FastPlayBadge(modifier: Modifier) {
    Surface(modifier, color = Scrim, contentColor = Color.White, shape = RoundedCornerShape(50)) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(speedLabel(Prefs.longPressSpeed), fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
            Icon(Icons.Rounded.FastForward, null, Modifier.size(20.dp))
        }
    }
}

@Composable
private fun MessageOverlay(st: PlayerState, modifier: Modifier) {
    var last by remember { mutableStateOf("") }
    st.message?.let { last = it }
    LaunchedEffect(st.messageTick) {
        delay(1_700)
        st.message = null
    }
    AnimatedVisibility(st.message != null, modifier.padding(top = 76.dp), enter = fadeIn(), exit = fadeOut()) {
        Surface(color = Scrim, contentColor = Color.White, shape = RoundedCornerShape(50)) {
            Text(last, Modifier.padding(horizontal = 18.dp, vertical = 9.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ResumeHint(a: PlayerActivity, modifier: Modifier) {
    val st = a.st
    if (st.resumeFrom < 0) return
    LaunchedEffect(st.resumeTick) {
        delay(6_000)
        st.resumeFrom = -1
    }
    Surface(
        modifier = modifier
            .windowInsetsPadding(WindowInsets.displayCutout)
            .padding(start = 16.dp, bottom = if (st.controlsVisible) 116.dp else 24.dp),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xEE1E2026),
        contentColor = Color.White,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Продолжено с ${formatTime(st.resumeFrom)}", Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = { a.restartFromBeginning() }) {
                Text("С НАЧАЛА", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun ErrorCard(a: PlayerActivity, message: String) {
    val st = a.st
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)).clickable(enabled = false) {}, contentAlignment = Alignment.Center) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xFF171D17),
            contentColor = Color.White,
            modifier = Modifier.widthIn(max = 440.dp).padding(24.dp),
        ) {
            Column(Modifier.padding(22.dp)) {
                Icon(Icons.Rounded.ErrorOutline, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(32.dp))
                Spacer(Modifier.height(12.dp))
                Text("Не удалось воспроизвести", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text(message, style = MaterialTheme.typography.bodyMedium, color = Dim)
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { a.closePlayer() }) { Text("Закрыть", color = Dim) }
                    if (st.hasNext) TextButton(onClick = { a.skipAfterError() }) { Text("Следующий") }
                    TextButton(onClick = { st.error = null; st.panel = Panel.Decoder }) { Text("Декодер") }
                    TextButton(onClick = { a.retryAfterError() }) { Text("Повторить") }
                }
            }
        }
    }
}

@Composable
private fun AudioArt(st: PlayerState) {
    val model: Any? = st.artData ?: st.artUri ?: st.mediaUri?.let { MediaThumb(it, video = false) }
    Box(Modifier.fillMaxSize()) {
        if (model != null) {
            AsyncImage(
                model = model,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().blur(70.dp).alpha(0.5f),
                contentScale = ContentScale.Crop,
            )
        }
        BoxWithConstraints(Modifier.fillMaxSize().padding(top = 72.dp, bottom = 210.dp)) {
            val side = minOf(maxWidth * 0.78f, maxHeight * 0.72f)
            val roomy = maxHeight > 280.dp
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    Modifier
                        .size(side)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFF1E261E)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Rounded.MusicNote, null, Modifier.size(side * 0.4f), tint = Color.White.copy(alpha = 0.3f))
                    if (model != null) AsyncImage(model = model, contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                }
                if (roomy) {
                    Spacer(Modifier.height(20.dp))
                    Text(
                        st.title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                    st.artist?.let {
                        Text(it, style = MaterialTheme.typography.bodyLarge, color = Dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}
