@file:OptIn(UnstableApi::class)

package com.nova.player.player

import android.content.Context
import android.content.Intent
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.nova.player.data.Book
import com.nova.player.data.BookStore
import com.nova.player.data.Bookmark
import com.nova.player.data.Chapter
import com.nova.player.data.Jump
import com.nova.player.data.Prefs
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.sqrt

sealed interface SleepMode {
    data object Off : SleepMode
    /** Pause at [endAt] (wall clock); [minutes] is used to restart the timer on shake. */
    data class Timer(val endAt: Long, val minutes: Int) : SleepMode
    /** Pause when the current chapter ends. */
    data class ChapterEnd(val chapterIndex: Int) : SleepMode
}

/** Audiobook playback on top of the shared ExoPlayer: per-book position, chapters, bookmarks, sleep timer. */
object BookPlayer {
    private lateinit var app: Context
    private val scope = MainScope()

    private val _bookId = MutableStateFlow<String?>(null)
    /** Book currently loaded into the player (null when the player plays something else). */
    val bookId: StateFlow<String?> = _bookId

    val sleep = MutableStateFlow<SleepMode>(SleepMode.Off)
    /** Shown briefly after a shake extended / resumed the timer. */
    val toast = MutableStateFlow<String?>(null)

    private var attached: ExoPlayer? = null
    private var tickJob: Job? = null
    private var lastTick = 0L
    private var pausedAt = 0L
    private var sleepPausedAt = 0L
    private var fading = false

    val player: ExoPlayer? get() = PlayerHolder.player?.takeIf { _bookId.value != null }
    val book: Book? get() = BookStore.book(_bookId.value)

    fun init(context: Context) {
        app = context.applicationContext
        // Follow player rebuilds (decoder change) and release.
        scope.launch {
            PlayerHolder.playerFlow.collect { np ->
                if (np == null) {
                    if (_bookId.value != null) saveNow()
                    _bookId.value = null
                    attached?.removeListener(listener)
                    attached = null
                    tickJob?.cancel()
                    if (sleep.value !is SleepMode.Off) setSleep(SleepMode.Off)
                } else if (np !== attached && attached != null) {
                    attached?.removeListener(listener)
                    attached = np
                    np.addListener(listener)
                }
            }
        }
    }

    // ------------------------------------------------------------------ open / position

    fun open(context: Context, book: Book, play: Boolean) {
        if (book.files.isEmpty()) return
        if (_bookId.value == book.id && PlayerHolder.player != null) {
            if (play) player?.play()
            return
        }
        saveNow()
        val p = PlayerHolder.getOrCreate(context)
        val st = BookStore.state(book.id)
        val items = book.files.mapIndexed { i, f ->
            val q = QueueItem(uri = Uri.parse(f.uri), title = f.title, subtitle = book.title, isVideo = false, bookId = book.id)
            MediaItem.Builder()
                .setUri(f.uri)
                .setMediaId("book:${book.id}:$i")
                .setTag(q)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(if (book.files.size == 1) book.title else f.title)
                        .setArtist(if (book.files.size == 1) book.author else book.title)
                        .setAlbumTitle(book.title)
                        .setAlbumArtist(book.author)
                        .setDisplayTitle(if (book.files.size == 1) book.title else f.title)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_AUDIO_BOOK_CHAPTER)
                        .apply {
                            val custom = st.cover.takeIf { it.isNotEmpty() }?.let { Uri.fromFile(java.io.File(it)) }
                            (custom ?: book.cover?.let { Uri.parse(it) })?.let { setArtworkUri(it) }
                        }
                        .build()
                )
                .build()
        }
        val fi = st.fileIndex.coerceIn(0, book.files.lastIndex)
        // A finished book starts over.
        val (startFile, startPos) = if (st.finished) 0 to 0L else fi to st.pos
        _bookId.value = book.id
        Prefs.lastBookId = book.id
        // Treat the time since the last session as a pause (auto-rewind on first play).
        pausedAt = if (st.started && !st.finished) st.lastPlayed else 0
        p.setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true
        )
        p.setMediaItems(items, startFile, startPos)
        p.repeatMode = Player.REPEAT_MODE_OFF
        p.shuffleModeEnabled = false
        p.pauseAtEndOfMediaItems = false
        p.skipSilenceEnabled = Prefs.bookSkipSilence
        p.playbackParameters = PlaybackParameters(speedOf(book.id))
        AudioFx.setBoost(Prefs.bookBoost)
        p.prepare()
        // A finished book only starts over once it actually plays; just opening it keeps the check mark.
        if (st.finished && play) BookStore.update(book.id) { it.copy(finished = false, fileIndex = 0, pos = 0) }
        attach(p)
        runCatching { app.startService(Intent(app, PlaybackService::class.java)) }
        if (play) p.play()
    }

    private fun attach(p: ExoPlayer) {
        if (attached === p) return
        attached?.removeListener(listener)
        attached = p
        p.addListener(listener)
        tickJob?.cancel()
        lastTick = System.currentTimeMillis()
        tickJob = scope.launch {
            while (true) {
                delay(500)
                tick()
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val q = mediaItem?.localConfiguration?.tag as? QueueItem
            if (q?.bookId == null) {
                // Something else is playing now.
                if (_bookId.value != null) {
                    _bookId.value = null
                    setSleep(SleepMode.Off)
                }
                return
            }
            saveNow()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val id = _bookId.value ?: return
            val p = attached ?: return
            if (!isPlaying) {
                if (p.playbackState != Player.STATE_BUFFERING) pausedAt = System.currentTimeMillis()
                saveNow()
                return
            }
            // Resumed: rewind a little depending on how long the pause was.
            if (pausedAt > 0 && Prefs.bookAutoRewind) {
                val back = autoRewindMs(System.currentTimeMillis() - pausedAt)
                if (back > 0) seekBook(currentAbs() - back, record = false)
            }
            pausedAt = 0
            lastTick = System.currentTimeMillis()
            BookStore.update(id) { it.copy(lastPlayed = System.currentTimeMillis(), finished = false) }
            maybeNightTimer()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                val id = _bookId.value ?: return
                val b = book ?: return
                BookStore.update(id) { it.copy(finished = true, fileIndex = b.files.lastIndex, pos = b.files.last().duration) }
                if (sleep.value !is SleepMode.Off) setSleep(SleepMode.Off)
            }
        }
    }

    private fun autoRewindMs(pause: Long): Long = when {
        pause < 15_000 -> 0
        pause < 5 * 60_000 -> 3_000
        pause < 60 * 60_000 -> 10_000
        pause < 24 * 3600_000L -> 20_000
        else -> 30_000
    }

    private fun tick() {
        val id = _bookId.value ?: return
        val p = attached ?: return
        val now = System.currentTimeMillis()
        if (p.isPlaying) {
            val dt = (now - lastTick).coerceIn(0, 5_000)
            BookStore.addListened(id, (dt * p.playbackParameters.speed).toLong().coerceAtLeast(0))
            BookStore.update(id) { it.copy(fileIndex = p.currentMediaItemIndex, pos = p.currentPosition.coerceAtLeast(0)) }
        }
        lastTick = now
        checkSleep(p, now)
    }

    fun saveNow() {
        val id = _bookId.value ?: return
        val p = attached ?: return
        if (p.mediaItemCount == 0) return
        BookStore.update(id) { it.copy(fileIndex = p.currentMediaItemIndex, pos = p.currentPosition.coerceAtLeast(0)) }
        BookStore.saveNow()
    }

    fun currentAbs(): Long {
        val b = book ?: return 0
        val p = attached ?: return 0
        return b.abs(p.currentMediaItemIndex, p.currentPosition.coerceAtLeast(0))
    }

    fun currentChapter(): Chapter? {
        val b = book ?: return null
        val p = attached ?: return null
        return b.chapterAt(p.currentMediaItemIndex, p.currentPosition.coerceAtLeast(0))
    }

    // ------------------------------------------------------------------ controls

    fun toggle() {
        val p = player ?: return
        if (p.isPlaying) p.pause() else {
            if (p.playbackState == Player.STATE_ENDED) seekBook(0, record = false)
            p.play()
        }
    }

    fun seekBook(abs: Long, record: Boolean = true, reason: String = "Перемотка") {
        val b = book ?: return
        val p = attached ?: return
        if (record) recordJump(reason)
        val (fi, pos) = b.locate(abs.coerceIn(0, (b.duration - 500).coerceAtLeast(0)))
        if (fi == p.currentMediaItemIndex) p.seekTo(pos) else p.seekTo(fi, pos)
        BookStore.update(b.id) { it.copy(fileIndex = fi, pos = pos, finished = false) }
    }

    fun seekBy(deltaMs: Long) = seekBook(currentAbs() + deltaMs, record = abs(deltaMs) > 60_000)

    fun back() = seekBy(-Prefs.bookSkipBack * 1000L)
    fun forward() = seekBy(Prefs.bookSkipFwd * 1000L)

    fun goToChapter(c: Chapter, reason: String = "Переход к главе") = seekBook(c.absStart, record = true, reason = reason)

    fun nextChapter() {
        val b = book ?: return
        val c = currentChapter() ?: return
        b.chapters.getOrNull(c.index + 1)?.let { goToChapter(it, "Следующая глава") }
    }

    /** Like a CD player: back to the chapter start, or to the previous chapter if we're at the very beginning. */
    fun prevChapter() {
        val b = book ?: return
        val c = currentChapter() ?: return
        val inChapter = currentAbs() - c.absStart
        val target = if (inChapter > 4_000 || c.index == 0) c else b.chapters[c.index - 1]
        goToChapter(target, "Предыдущая глава")
    }

    fun speedOf(id: String): Float = BookStore.state(id).speed.takeIf { it > 0f } ?: Prefs.bookDefaultSpeed

    fun setSpeed(speed: Float) {
        val id = _bookId.value ?: return
        val s = (Math.round(speed * 20f) / 20f).coerceIn(0.5f, 3.5f)
        player?.playbackParameters = PlaybackParameters(s)
        BookStore.update(id) { it.copy(speed = s) }
    }

    fun setSkipSilence(on: Boolean) {
        Prefs.bookSkipSilence = on
        player?.skipSilenceEnabled = on
    }

    fun setBoost(v: Float) {
        Prefs.bookBoost = v
        if (player != null) AudioFx.setBoost(v)
    }

    // ------------------------------------------------------------------ bookmarks & history

    fun addBookmark(note: String = ""): Bookmark? {
        val id = _bookId.value ?: return null
        val p = attached ?: return null
        val bm = Bookmark(System.currentTimeMillis(), p.currentMediaItemIndex, p.currentPosition.coerceAtLeast(0), note, System.currentTimeMillis())
        BookStore.update(id) { it.copy(bookmarks = (it.bookmarks + bm).sortedBy { b -> book?.abs(b.fileIndex, b.pos) ?: 0 }) }
        return bm
    }

    fun editBookmark(bookId: String, bmId: Long, note: String) =
        BookStore.update(bookId) { s -> s.copy(bookmarks = s.bookmarks.map { if (it.id == bmId) it.copy(note = note) else it }) }

    fun deleteBookmark(bookId: String, bmId: Long) =
        BookStore.update(bookId) { s -> s.copy(bookmarks = s.bookmarks.filterNot { it.id == bmId }) }

    fun goToBookmark(bm: Bookmark) {
        val b = book ?: return
        seekBook(b.abs(bm.fileIndex, bm.pos), record = true, reason = "Переход к закладке")
    }

    private fun recordJump(reason: String) {
        val id = _bookId.value ?: return
        val p = attached ?: return
        val j = Jump(p.currentMediaItemIndex, p.currentPosition.coerceAtLeast(0), System.currentTimeMillis(), reason)
        BookStore.update(id) { it.copy(jumps = (listOf(j) + it.jumps).take(30)) }
    }

    fun undoTo(j: Jump) {
        val b = book ?: return
        seekBook(b.abs(j.fileIndex, j.pos), record = true, reason = "Возврат")
    }

    // ------------------------------------------------------------------ sleep timer

    fun setSleepMinutes(minutes: Int) {
        Prefs.bookSleepMinutes = minutes
        setSleep(SleepMode.Timer(System.currentTimeMillis() + minutes * 60_000L, minutes))
    }

    fun setSleepChapterEnd() {
        val c = currentChapter() ?: return
        setSleep(SleepMode.ChapterEnd(c.index))
    }

    fun setSleep(mode: SleepMode) {
        sleep.value = mode
        fading = false
        attached?.volume = 1f
        if (mode is SleepMode.Off) {
            if (System.currentTimeMillis() - sleepPausedAt > 5 * 60_000) unregisterShake()
        } else registerShake()
    }

    private fun checkSleep(p: ExoPlayer, now: Long) {
        when (val m = sleep.value) {
            is SleepMode.Timer -> {
                if (!p.isPlaying) return
                val left = m.endAt - now
                val fadeMs = if (Prefs.bookFade) 15_000 else 0
                if (left <= 0) {
                    sleepPause(p)
                } else if (left <= fadeMs) {
                    if (!fading) {
                        fading = true
                        vibrate(60)
                    }
                    p.volume = (left.toFloat() / fadeMs).coerceIn(0.05f, 1f)
                }
            }
            is SleepMode.ChapterEnd -> {
                val c = currentChapter() ?: return
                if (c.index != m.chapterIndex || currentAbs() >= c.absEnd - 700) sleepPause(p)
            }
            SleepMode.Off -> if (sleepPausedAt > 0 && now - sleepPausedAt > 5 * 60_000) {
                sleepPausedAt = 0
                unregisterShake()
            }
        }
    }

    private fun sleepPause(p: ExoPlayer) {
        p.pause()
        p.volume = 1f
        fading = false
        sleepPausedAt = System.currentTimeMillis()
        sleep.value = SleepMode.Off
        saveNow()
    }

    /** Automatic timer at night: when playback starts inside the configured hours. */
    private fun maybeNightTimer() {
        if (!Prefs.bookNightSleep || sleep.value !is SleepMode.Off) return
        val h = LocalTime.now().hour
        val from = Prefs.bookNightFrom
        val to = Prefs.bookNightTo
        val inside = if (from <= to) h in from until to else (h >= from || h < to)
        if (inside) {
            setSleepMinutes(Prefs.bookSleepMinutes)
            toast.value = "Ночной таймер сна: ${Prefs.bookSleepMinutes} мин"
        }
    }

    private fun onShake() {
        val p = attached ?: return
        if (!Prefs.bookShake) return
        when (val m = sleep.value) {
            is SleepMode.Timer -> {
                setSleep(SleepMode.Timer(System.currentTimeMillis() + m.minutes * 60_000L, m.minutes))
                vibrate(40)
                toast.value = "Таймер продлён на ${m.minutes} мин"
            }
            is SleepMode.ChapterEnd -> Unit
            SleepMode.Off -> if (sleepPausedAt > 0 && System.currentTimeMillis() - sleepPausedAt < 5 * 60_000) {
                sleepPausedAt = 0
                setSleepMinutes(Prefs.bookSleepMinutes)
                p.play()
                vibrate(40)
                toast.value = "Продолжаем · таймер ${Prefs.bookSleepMinutes} мин"
            }
        }
    }

    private var sensorManager: SensorManager? = null
    private var lastShake = 0L
    private val shakeListener = object : SensorEventListener {
        override fun onSensorChanged(e: SensorEvent) {
            val (x, y, z) = Triple(e.values[0], e.values[1], e.values[2])
            val g = sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH
            val now = System.currentTimeMillis()
            if (g > 2.3f && now - lastShake > 1_500) {
                lastShake = now
                scope.launch { onShake() }
            }
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private fun registerShake() {
        if (!Prefs.bookShake || sensorManager != null) return
        val sm = app.getSystemService(Context.SENSOR_SERVICE) as? SensorManager ?: return
        val acc = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        sm.registerListener(shakeListener, acc, SensorManager.SENSOR_DELAY_UI)
        sensorManager = sm
    }

    private fun unregisterShake() {
        sensorManager?.unregisterListener(shakeListener)
        sensorManager = null
    }

    @Suppress("DEPRECATION")
    private fun vibrate(ms: Long) {
        runCatching {
            val v = if (Build.VERSION.SDK_INT >= 31) (app.getSystemService(VibratorManager::class.java)).defaultVibrator
            else app.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }
}
