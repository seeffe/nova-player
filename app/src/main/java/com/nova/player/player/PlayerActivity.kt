@file:OptIn(UnstableApi::class)

package com.nova.player.player

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import android.util.Rational
import android.view.KeyEvent
import android.view.PixelCopy
import android.view.SurfaceView
import android.view.WindowManager
import android.webkit.MimeTypeMap
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import com.nova.player.R
import com.nova.player.data.Prefs
import com.nova.player.player.ui.PlayerScreen
import com.nova.player.ui.theme.NovaTheme
import com.nova.player.util.channelsLabel
import com.nova.player.util.codecName
import com.nova.player.util.formatSize
import com.nova.player.util.formatTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

class PlayerActivity : ComponentActivity() {

    companion object {
        const val ACTION_PLAY_QUEUE = "com.nova.player.action.PLAY_QUEUE"
        private const val ACTION_PIP = "com.nova.player.action.PIP"
        private const val EXTRA_CMD = "cmd"
        private const val CMD_PLAY = 1
        private const val CMD_REW = 2
        private const val CMD_FWD = 3

        val ASPECT_NAMES = listOf("По размеру экрана", "Растянуть", "Обрезать по экрану", "16:9", "4:3")
        val ORIENTATION_NAMES = listOf("Ориентация по видео", "Альбомная", "Портретная", "Как в системе")
        val DECODER_NAMES = listOf("HW", "HW+", "SW")
    }

    val st = PlayerState()
    var player: ExoPlayer? = null
        private set
    private var playerView: PlayerView? = null
    private val audioManager by lazy { getSystemService(AUDIO_SERVICE) as AudioManager }
    private var keepAliveOnFinish = false
    private var receiverRegistered = false

    private var brightness = -1f
    private var volumeLevel = 0f
    private var seekTarget = 0L
    private var seekStart = 0L
    private var fastPrevSpeed = 1f

    val pipSupported: Boolean by lazy {
        packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }
    private val stepMs: Long get() = Prefs.seekStep * 1000L

    private val subtitlePicker = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            PlayerHolder.addExternalSubtitle(this, uri) { ok ->
                showMessage(if (ok) "Субтитры загружены" else "Не удалось загрузить субтитры")
            }
        }
    }

    private val pipReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.getIntExtra(EXTRA_CMD, 0)) {
                CMD_PLAY -> togglePlay()
                CMD_REW -> seekBy(-stepMs)
                CMD_FWD -> seekBy(stepMs)
            }
        }
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            syncState()
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.width > 0 && videoSize.height > 0) {
                applyOrientation()
                playerView?.post {
                    applyAspect()
                    applyZoom()
                }
                updatePipParams()
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            syncState()
            applyOrientation()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            updatePipParams()
        }

        override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
            st.error = null
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                st.zoom = 1f
                applyZoom()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) st.controlsVisible = true
        }

        override fun onPlayerError(error: PlaybackException) {
            st.error = describeError(error)
            st.controlsVisible = true
        }
    }

    // ------------------------------------------------------------------ lifecycle

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Audiobooks have their own screen in the library: redirect notification / mini player taps there.
        val bookId = BookPlayer.bookId.value
        if (bookId != null && (intent?.action == null || intent?.action == Intent.ACTION_MAIN)) {
            keepAliveOnFinish = true
            startActivity(
                Intent(this, com.nova.player.ui.MainActivity::class.java)
                    .putExtra(com.nova.player.ui.MainActivity.EXTRA_BOOK, bookId)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            )
            finish()
            return
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= 28) {
            window.attributes = window.attributes.also {
                it.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        hideSystemBars()
        volumeControlStream = AudioManager.STREAM_MUSIC
        if (Prefs.rememberBrightness && Prefs.brightness > 0f) setWindowBrightness(Prefs.brightness)
        st.bgAudio = Prefs.backgroundPlay
        st.showRemaining = Prefs.showRemaining
        st.orientationMode = Prefs.orientation

        val p = PlayerHolder.getOrCreate(this)
        attachPlayer(p)
        runCatching { startService(Intent(this, PlaybackService::class.java)) }

        val handled = handleIntent(intent)
        if (!handled && p.mediaItemCount == 0) {
            finish()
            return
        }
        if (!handled) applyOrientation()

        ContextCompat.registerReceiver(this, pipReceiver, IntentFilter(ACTION_PIP), ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = onBack()
        })

        lifecycleScope.launch {
            PlayerHolder.playerFlow.collect { np ->
                if (np != null && np !== player) attachPlayer(np)
                else if (np == null && player != null) {
                    // Playback was stopped elsewhere (mini player / notification): close this screen too.
                    player?.removeListener(listener)
                    player = null
                    playerView?.player = null
                    finishAndRemoveTask()
                }
            }
        }
        lifecycleScope.launch {
            PlayerHolder.resumeHint.collect { v ->
                if (v != null) {
                    st.resumeFrom = v
                    st.resumeTick++
                    PlayerHolder.resumeHint.value = null
                }
            }
        }
        lifecycleScope.launch { PlayerHolder.sleepAt.collect { st.sleepAt = it } }
        lifecycleScope.launch { PlayerHolder.loading.collect { st.loading = it } }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    tick()
                    delay(200)
                }
            }
        }

        setContent { NovaTheme(forceDark = true) { PlayerScreen(this) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    override fun onStop() {
        super.onStop()
        PlayerHolder.saveProgress()
        val p = player ?: return
        val allowBackground = st.bgAudio || !st.isVideo
        val inPip = Build.VERSION.SDK_INT >= 26 && isInPictureInPictureMode
        if (!inPip && !allowBackground && !isChangingConfigurations) p.pause()
    }

    override fun onDestroy() {
        PlayerHolder.pipActive.value = false
        if (receiverRegistered) runCatching { unregisterReceiver(pipReceiver) }
        player?.removeListener(listener)
        playerView?.player = null
        if (isFinishing && !keepAliveOnFinish) PlayerHolder.release()
        super.onDestroy()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT in 26..30 && Prefs.autoPip && pipSupported &&
            player?.isPlaying == true && st.isVideo && !st.bgAudio
        ) enterPip()
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        st.inPip = isInPictureInPictureMode
        PlayerHolder.pipActive.value = isInPictureInPictureMode
        if (isInPictureInPictureMode) {
            st.controlsVisible = false
            st.panel = Panel.None
        } else if (lifecycle.currentState == Lifecycle.State.CREATED) {
            // PiP window was dismissed by the user.
            player?.pause()
            keepAliveOnFinish = false
            finishAndRemoveTask()
        } else {
            // Expanded back to full screen.
            st.controlsVisible = true
            st.touch()
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN) {
            if (event.action == KeyEvent.ACTION_DOWN) stepVolume(if (code == KeyEvent.KEYCODE_VOLUME_UP) 1 else -1)
            return true
        }
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (code) {
                KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
                    togglePlay(); return true
                }
                KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    seekBy(-stepMs); return true
                }
                KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    seekBy(stepMs); return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private fun onBack() {
        if (st.locked) {
            st.controlsVisible = true
            st.touch()
            showMessage("Экран заблокирован — нажмите на замок")
            return
        }
        if (st.panel != Panel.None) {
            st.panel = Panel.None
            return
        }
        keepAliveOnFinish = !st.isVideo && player?.isPlaying == true
        finish()
    }

    fun onBackButton() = onBack()

    // ------------------------------------------------------------------ setup

    fun createPlayerView(context: Context): PlayerView = PlayerView(context).apply {
        useController = false
        setShutterBackgroundColor(Color.BLACK)
        setKeepContentOnPlayerReset(true)
        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
        artworkDisplayMode = PlayerView.ARTWORK_DISPLAY_MODE_OFF
        setBackgroundColor(Color.BLACK)
        player = this@PlayerActivity.player
        playerView = this
        applySubtitleStyle()
        applyAspect()
    }

    private fun attachPlayer(p: ExoPlayer) {
        player?.removeListener(listener)
        player = p
        p.addListener(listener)
        playerView?.player = p
        syncState()
    }

    private fun handleIntent(intent: Intent?): Boolean {
        if (intent == null) return false
        val items: List<QueueItem>
        var index = 0
        when (intent.action) {
            ACTION_PLAY_QUEUE -> {
                val q = PlayQueue.take() ?: return false
                items = q.first
                index = q.second
            }
            Intent.ACTION_VIEW -> {
                val uri = intent.data ?: return false
                items = listOf(queueItemFromUri(uri, intent.type, intent.getStringExtra("title")))
            }
            Intent.ACTION_SEND -> {
                val uri = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?: intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()?.takeIf { it.startsWith("http") }?.toUri()
                    ?: return false
                items = listOf(queueItemFromUri(uri, intent.type, null))
            }
            else -> return false
        }
        if (items.isEmpty()) return false
        st.isVideo = items[index].isVideo
        st.locked = false
        st.zoom = 1f
        st.aspectMode = 0
        st.panel = Panel.None
        st.error = null
        st.resumeFrom = -1
        st.controlsVisible = true
        if (st.orientationMode == 0) {
            requestedOrientation = if (st.isVideo) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } else applyOrientation()
        applyAspect()
        applyZoom()
        PlayerHolder.play(this, items, index)
        return true
    }

    @Suppress("DEPRECATION")
    private fun queueItemFromUri(uri: Uri, type: String?, titleExtra: String?): QueueItem {
        var name: String? = titleExtra
        var path: String? = null
        var size = 0L
        when (uri.scheme) {
            ContentResolver.SCHEME_CONTENT -> runCatching {
                contentResolver.query(uri, null, null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val iName = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (iName >= 0 && name == null) name = c.getString(iName)
                        val iSize = c.getColumnIndex(OpenableColumns.SIZE)
                        if (iSize >= 0) size = c.getLong(iSize)
                        val iData = c.getColumnIndex(MediaStore.MediaColumns.DATA)
                        if (iData >= 0) path = c.getString(iData)
                    }
                }
            }
            ContentResolver.SCHEME_FILE -> path = uri.path
        }
        val local = uri.scheme == ContentResolver.SCHEME_CONTENT || uri.scheme == ContentResolver.SCHEME_FILE
        val rawName = name ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: uri.host ?: uri.toString()
        val title = if (local) rawName.substringBeforeLast('.').ifBlank { rawName } else rawName
        val mime = type
            ?: runCatching { contentResolver.getType(uri) }.getOrNull()
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(MimeTypeMap.getFileExtensionFromUrl(uri.toString()))
        val isVideo = mime?.startsWith("audio") != true
        return QueueItem(uri = uri, title = title, path = path, isVideo = isVideo, size = size)
    }

    private fun tick() {
        val p = player ?: return
        if (!st.scrubbing) {
            st.position = p.currentPosition
            st.buffered = p.bufferedPosition
        }
        val d = p.duration
        if (d != C.TIME_UNSET && d > 0) st.duration = d
    }

    private fun syncState() {
        val p = player ?: return
        st.isPlaying = p.isPlaying
        st.playWhenReady = p.playWhenReady
        st.playbackState = p.playbackState
        val d = p.duration
        st.duration = if (d == C.TIME_UNSET || d < 0) 0 else d
        if (!st.scrubbing) st.position = p.currentPosition
        st.buffered = p.bufferedPosition
        val item = p.currentMediaItem
        val q = item?.localConfiguration?.tag as? QueueItem
        val md = p.mediaMetadata
        st.title = md.title?.toString() ?: q?.title ?: ""
        st.artist = md.artist?.toString() ?: q?.subtitle
        st.artData = md.artworkData
        st.artUri = md.artworkUri ?: q?.artUri
        st.mediaUri = item?.localConfiguration?.uri
        val tracks = p.currentTracks
        if (!tracks.isEmpty) st.isVideo = tracks.containsType(C.TRACK_TYPE_VIDEO)
        else if (q != null && p.playbackState != Player.STATE_READY) st.isVideo = q.isVideo
        st.tracks = tracks
        st.videoW = p.videoSize.width
        st.videoH = p.videoSize.height
        if (!st.fastPlay) st.speed = p.playbackParameters.speed
        st.repeatMode = p.repeatMode
        st.shuffle = p.shuffleModeEnabled
        st.hasNext = p.hasNextMediaItem()
        st.hasPrev = p.hasPreviousMediaItem()
        st.index = p.currentMediaItemIndex
        st.count = p.mediaItemCount
    }

    // ------------------------------------------------------------------ gestures

    fun onTap() {
        if (st.panel != Panel.None) {
            st.panel = Panel.None
            return
        }
        st.controlsVisible = !st.controlsVisible
        st.touch()
    }

    fun tapSeek(zone: Int) {
        val p = player ?: return
        val d = p.duration
        var t = p.currentPosition + zone * stepMs
        t = if (d != C.TIME_UNSET && d > 0) t.coerceIn(0, d) else t.coerceAtLeast(0)
        p.seekTo(t)
        val now = System.currentTimeMillis()
        val prev = st.tapSeek
        val acc = if (prev != null && prev.zone == zone && now - prev.time < 1000) prev.seconds + Prefs.seekStep else Prefs.seekStep
        st.tapSeek = TapSeek(zone, acc, now)
    }

    fun beginSeekGesture() {
        val p = player ?: return
        if (p.isCurrentMediaItemLive || st.duration <= 0) return
        seekStart = p.currentPosition
        seekTarget = seekStart
        st.scrubbing = true
        st.gestureActive = true
        runCatching { p.isScrubbingModeEnabled = true }
    }

    fun onSeekGesture(fraction: Float) {
        val p = player ?: return
        if (!st.scrubbing) return
        val dur = st.duration
        val range = (dur / 20).coerceIn(60_000L, 300_000L).coerceAtMost(dur)
        seekTarget = (seekTarget + (fraction * range).toLong()).coerceIn(0, dur)
        p.seekTo(seekTarget)
        st.position = seekTarget
        showIndicator(Indicator.Seek(seekTarget, seekTarget - seekStart, dur))
    }

    fun endSeekGesture() {
        if (!st.scrubbing) return
        val p = player
        runCatching { p?.isScrubbingModeEnabled = false }
        p?.seekTo(seekTarget)
        st.scrubbing = false
        st.gestureActive = false
        st.indicatorTick++
    }

    fun beginBrightness() {
        brightness = currentBrightness()
        st.gestureActive = true
    }

    fun onBrightness(delta: Float) {
        brightness = (brightness + delta * 1.2f).coerceIn(0.01f, 1f)
        setWindowBrightness(brightness)
        showIndicator(Indicator.Brightness(brightness))
    }

    fun endBrightness() {
        st.gestureActive = false
        st.indicatorTick++
        if (Prefs.rememberBrightness) Prefs.brightness = brightness
    }

    private fun currentBrightness(): Float {
        val b = window.attributes.screenBrightness
        if (b >= 0) return b
        return runCatching {
            Settings.System.getInt(contentResolver, Settings.System.SCREEN_BRIGHTNESS) / 255f
        }.getOrDefault(0.5f)
    }

    private fun setWindowBrightness(value: Float) {
        window.attributes = window.attributes.also { it.screenBrightness = value }
    }

    private val maxVolume: Int get() = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)

    fun beginVolume() {
        volumeLevel = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) + AudioFx.boost * maxVolume
        st.gestureActive = true
    }

    fun onVolume(delta: Float) = setVolumeLevel(volumeLevel + delta * maxVolume * 1.2f)

    fun endVolume() {
        st.gestureActive = false
        st.indicatorTick++
    }

    private fun stepVolume(dir: Int) {
        val current = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) + AudioFx.boost * maxVolume
        setVolumeLevel(current.roundToInt() + dir.toFloat())
    }

    private fun setVolumeLevel(level: Float) {
        val max = maxVolume.toFloat()
        val cap = if (Prefs.volumeBoost) max * 2 else max
        volumeLevel = level.coerceIn(0f, cap)
        val target = volumeLevel.coerceAtMost(max).roundToInt()
        if (audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) != target) {
            runCatching { audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0) }
        }
        AudioFx.setBoost(((volumeLevel - max) / max).coerceAtLeast(0f))
        showIndicator(Indicator.Volume(volumeLevel / max, volumeLevel > max + 0.01f))
    }

    fun beginZoom() {
        st.gestureActive = true
    }

    fun onZoom(factor: Float) {
        st.zoom = (st.zoom * factor).coerceIn(0.5f, 4f)
        applyZoom()
        showIndicator(Indicator.Zoom(st.zoom))
    }

    fun endZoom() {
        st.gestureActive = false
        st.indicatorTick++
    }

    fun startFastPlay() {
        val p = player ?: return
        if (!p.isPlaying) return
        fastPrevSpeed = p.playbackParameters.speed
        st.fastPlay = true
        p.setPlaybackSpeed(Prefs.longPressSpeed)
    }

    fun stopFastPlay() {
        if (!st.fastPlay) return
        st.fastPlay = false
        player?.setPlaybackSpeed(fastPrevSpeed)
    }

    private fun showIndicator(i: Indicator) {
        st.indicator = i
        st.indicatorTick++
    }

    fun showMessage(text: String) {
        st.message = text
        st.messageTick++
    }

    // ------------------------------------------------------------------ controls

    fun togglePlay() {
        val p = player ?: return
        if (p.playbackState == Player.STATE_IDLE && p.playerError != null) {
            st.error = null
            p.prepare()
        }
        Util.handlePlayPauseButtonAction(p)
        st.touch()
    }

    fun seekBy(ms: Long) {
        val p = player ?: return
        val d = p.duration
        var t = p.currentPosition + ms
        t = if (d != C.TIME_UNSET && d > 0) t.coerceIn(0, d) else t.coerceAtLeast(0)
        p.seekTo(t)
        st.touch()
    }

    fun next() {
        PlayerHolder.saveProgress()
        player?.seekToNextMediaItem()
        st.touch()
    }

    fun prev() {
        val p = player ?: return
        if (p.currentPosition > 3_000 || !p.hasPreviousMediaItem()) p.seekTo(0)
        else {
            PlayerHolder.saveProgress()
            p.seekToPreviousMediaItem()
        }
        st.touch()
    }

    fun playAt(index: Int) {
        val p = player ?: return
        if (index == p.currentMediaItemIndex) return
        PlayerHolder.saveProgress()
        p.seekToDefaultPosition(index)
        p.play()
    }

    fun seekBarStart() {
        val p = player ?: return
        seekStart = p.currentPosition
        st.scrubbing = true
        runCatching { p.isScrubbingModeEnabled = true }
    }

    fun seekBarMove(pos: Long) {
        st.position = pos
        player?.seekTo(pos)
        showIndicator(Indicator.Seek(pos, pos - seekStart, st.duration))
        st.touch()
    }

    fun seekBarEnd(pos: Long) {
        val p = player ?: return
        runCatching { p.isScrubbingModeEnabled = false }
        p.seekTo(pos)
        st.position = pos
        st.scrubbing = false
        st.indicatorTick++
        st.touch()
    }

    fun restartFromBeginning() {
        player?.seekTo(0)
        st.resumeFrom = -1
    }

    fun toggleRemaining() {
        st.showRemaining = !st.showRemaining
        Prefs.showRemaining = st.showRemaining
    }

    fun toggleLock() {
        st.locked = !st.locked
        st.controlsVisible = true
        st.touch()
        if (st.locked) showMessage("Экран заблокирован")
    }

    fun cycleAspect() {
        st.aspectMode = (st.aspectMode + 1) % ASPECT_NAMES.size
        st.zoom = 1f
        applyAspect()
        applyZoom()
        showMessage(ASPECT_NAMES[st.aspectMode])
        st.touch()
    }

    fun cycleOrientation() {
        st.orientationMode = (st.orientationMode + 1) % ORIENTATION_NAMES.size
        applyOrientation()
        showMessage(ORIENTATION_NAMES[st.orientationMode])
        st.touch()
    }

    fun toggleBackground() {
        st.bgAudio = !st.bgAudio
        Prefs.backgroundPlay = st.bgAudio
        updatePipParams()
        showMessage(if (st.bgAudio) "Фоновое воспроизведение включено" else "Фоновое воспроизведение выключено")
        st.touch()
    }

    fun setSpeed(speed: Float) {
        val s = speed.coerceIn(0.25f, 4f)
        player?.setPlaybackSpeed(s)
        st.speed = s
    }

    fun cycleRepeat() {
        val p = player ?: return
        p.repeatMode = when (p.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        showMessage(
            when (p.repeatMode) {
                Player.REPEAT_MODE_ALL -> "Повтор списка"
                Player.REPEAT_MODE_ONE -> "Повтор текущего"
                else -> "Повтор выключен"
            }
        )
    }

    fun toggleShuffle() {
        val p = player ?: return
        p.shuffleModeEnabled = !p.shuffleModeEnabled
        showMessage(if (p.shuffleModeEnabled) "Перемешивание включено" else "Перемешивание выключено")
    }

    fun openSubtitlePicker() {
        st.panel = Panel.None
        runCatching { subtitlePicker.launch(arrayOf("*/*")) }
            .onFailure { showMessage("Нет приложения для выбора файлов") }
    }

    fun setDecoder(mode: Int) {
        if (Prefs.decoderMode == mode) return
        Prefs.decoderMode = mode
        PlayerHolder.rebuild(this)
        showMessage("Декодер: ${DECODER_NAMES[mode]}")
    }

    fun retryAfterError() {
        st.error = null
        player?.let {
            it.prepare()
            it.play()
        }
    }

    fun skipAfterError() {
        st.error = null
        player?.let {
            it.seekToNextMediaItem()
            it.prepare()
            it.play()
        }
    }

    fun closePlayer() {
        keepAliveOnFinish = false
        finish()
    }

    fun enterPip() {
        if (Build.VERSION.SDK_INT >= 26 && pipSupported) {
            runCatching { enterPictureInPictureMode(pipParams()) }
                .onFailure { showMessage("Картинка в картинке недоступна") }
        }
    }

    // ------------------------------------------------------------------ view helpers

    private fun hideSystemBars() {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
    }

    private fun applyAspect() {
        val pv = playerView ?: return
        pv.resizeMode = when (st.aspectMode) {
            1 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
            2 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
        }
        val frame = pv.findViewById<AspectRatioFrameLayout>(androidx.media3.ui.R.id.exo_content_frame) ?: return
        val vs = player?.videoSize
        val natural = if (vs != null && vs.width > 0 && vs.height > 0) vs.width * vs.pixelWidthHeightRatio / vs.height else 0f
        val ratio = when (st.aspectMode) {
            3 -> 16f / 9f
            4 -> 4f / 3f
            else -> natural
        }
        if (ratio > 0f) frame.setAspectRatio(ratio)
    }

    private fun applyZoom() {
        playerView?.videoSurfaceView?.let {
            it.scaleX = st.zoom
            it.scaleY = st.zoom
        }
    }

    private fun applyOrientation() {
        val vs = player?.videoSize
        val hasSize = vs != null && vs.width > 0 && vs.height > 0
        requestedOrientation = when (st.orientationMode) {
            0 -> when {
                !st.isVideo -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                hasSize && vs!!.width * vs.pixelWidthHeightRatio < vs.height -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
                hasSize -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else -> requestedOrientation
            }
            1 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            2 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            else -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        }
    }

    fun applySubtitleStyle() {
        val sv: SubtitleView = playerView?.subtitleView ?: return
        val bg = when (Prefs.subBg) {
            1 -> 0x99000000.toInt()
            2 -> Color.BLACK
            else -> Color.TRANSPARENT
        }
        val edge = if (Prefs.subOutline) CaptionStyleCompat.EDGE_TYPE_OUTLINE else CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
        val typeface = if (Prefs.subBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        sv.setStyle(CaptionStyleCompat(Prefs.subColor, bg, Color.TRANSPARENT, edge, Color.BLACK, typeface))
        sv.setApplyEmbeddedStyles(true)
        sv.setApplyEmbeddedFontSizes(false)
        sv.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * Prefs.subSize)
        sv.setBottomPaddingFraction(Prefs.subPosition)
    }

    // ------------------------------------------------------------------ PiP

    @RequiresApi(26)
    private fun pipParams(): PictureInPictureParams {
        val vs = player?.videoSize
        var ratio = if (vs != null && vs.width > 0 && vs.height > 0) {
            Rational((vs.width * vs.pixelWidthHeightRatio).roundToInt().coerceAtLeast(1), vs.height)
        } else Rational(16, 9)
        val f = ratio.toFloat()
        if (f > 2.39f) ratio = Rational(239, 100) else if (f < 0.42f) ratio = Rational(100, 239)
        val playing = player?.isPlaying == true
        val actions = listOf(
            pipAction(R.drawable.ic_pip_rewind, "Назад", CMD_REW),
            pipAction(if (playing) R.drawable.ic_pip_pause else R.drawable.ic_pip_play, if (playing) "Пауза" else "Играть", CMD_PLAY),
            pipAction(R.drawable.ic_pip_forward, "Вперёд", CMD_FWD),
        )
        val b = PictureInPictureParams.Builder().setAspectRatio(ratio).setActions(actions)
        if (Build.VERSION.SDK_INT >= 31) {
            b.setAutoEnterEnabled(Prefs.autoPip && playing && st.isVideo && !st.bgAudio)
            b.setSeamlessResizeEnabled(true)
        }
        return b.build()
    }

    @RequiresApi(26)
    private fun pipAction(icon: Int, title: String, cmd: Int): RemoteAction {
        val pi = PendingIntent.getBroadcast(
            this, cmd,
            Intent(ACTION_PIP).setPackage(packageName).putExtra(EXTRA_CMD, cmd),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return RemoteAction(Icon.createWithResource(this, icon), title, title, pi)
    }

    private fun updatePipParams() {
        if (Build.VERSION.SDK_INT >= 26 && pipSupported) runCatching { setPictureInPictureParams(pipParams()) }
    }

    // ------------------------------------------------------------------ screenshot

    fun takeScreenshot() {
        st.panel = Panel.None
        val sv = playerView?.videoSurfaceView as? SurfaceView
        val vs = player?.videoSize
        if (sv == null || vs == null || vs.width <= 0 || vs.height <= 0 || !st.isVideo) {
            showMessage("Скриншот недоступен")
            return
        }
        val scale = min(1f, 3840f / max(vs.width, vs.height))
        val w = (vs.width * scale).toInt().coerceAtLeast(1)
        val h = (vs.height * scale).toInt().coerceAtLeast(1)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            PixelCopy.request(sv, bmp, { result ->
                if (result == PixelCopy.SUCCESS) saveBitmap(bmp) else showMessage("Не удалось сделать скриншот")
            }, Handler(Looper.getMainLooper()))
        } catch (_: Exception) {
            showMessage("Не удалось сделать скриншот")
        }
    }

    private fun saveBitmap(bmp: Bitmap) {
        lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val name = "Nova_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".jpg"
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, name)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                        if (Build.VERSION.SDK_INT >= 29) {
                            put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Nova Player")
                            put(MediaStore.Images.Media.IS_PENDING, 1)
                        }
                    }
                    val uri = contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)!!
                    contentResolver.openOutputStream(uri)!!.use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
                    if (Build.VERSION.SDK_INT >= 29) {
                        values.clear()
                        values.put(MediaStore.Images.Media.IS_PENDING, 0)
                        contentResolver.update(uri, values, null, null)
                    }
                }.isSuccess
            }
            showMessage(if (ok) "Скриншот сохранён в Pictures/Nova Player" else "Не удалось сохранить скриншот")
        }
    }

    // ------------------------------------------------------------------ info

    fun mediaInfo(): List<Pair<String, String>> {
        val p = player ?: return emptyList()
        val item = p.currentMediaItem
        val q = item?.localConfiguration?.tag as? QueueItem
        val out = mutableListOf<Pair<String, String>>()
        out += "Название" to st.title
        (q?.path ?: item?.localConfiguration?.uri?.toString())?.let { out += "Путь" to it }
        if ((q?.size ?: 0L) > 0L) out += "Размер" to formatSize(q!!.size)
        if (st.duration > 0) out += "Длительность" to formatTime(st.duration)
        p.videoFormat?.let { f ->
            out += "Видео" to listOfNotNull(
                codecName(f.sampleMimeType, f.codecs),
                if (f.width > 0) "${f.width}×${f.height}" else null,
                if (f.frameRate > 0) String.format(Locale.US, "%.3g fps", f.frameRate) else null,
                if (f.bitrate > 0) "${f.bitrate / 1000} кбит/с" else null,
            ).joinToString(" · ")
        }
        PlayerHolder.videoDecoder?.let { out += "Видеодекодер" to "$it (${decoderKind(it)})" }
        p.audioFormat?.let { f ->
            out += "Аудио" to listOfNotNull(
                codecName(f.sampleMimeType, f.codecs),
                channelsLabel(f.channelCount),
                if (f.sampleRate > 0) "${f.sampleRate / 1000.0} кГц" else null,
                if (f.bitrate > 0) "${f.bitrate / 1000} кбит/с" else null,
                f.language,
            ).joinToString(" · ")
        }
        PlayerHolder.audioDecoder?.let { out += "Аудиодекодер" to "$it (${decoderKind(it)})" }
        (p.videoFormat?.containerMimeType ?: p.audioFormat?.containerMimeType)?.let {
            out += "Контейнер" to it.substringAfter('/').substringAfter("x-").uppercase()
        }
        val audioCount = st.tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }.sumOf { it.length }
        val textCount = st.tracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }.sumOf { it.length }
        out += "Дорожки" to "аудио: $audioCount, субтитры: $textCount"
        return out
    }

    private fun decoderKind(name: String): String = when {
        name.contains("ffmpeg", ignoreCase = true) -> "FFmpeg"
        name.startsWith("c2.android") || name.startsWith("OMX.google") -> "программный"
        else -> "аппаратный"
    }

    private fun describeError(e: PlaybackException): String = when (e.errorCode) {
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "Файл не найден или был удалён."
        PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> "Нет доступа к файлу."
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "Не удалось подключиться к сети. Проверьте соединение."
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "Сервер вернул ошибку. Ссылка может быть недействительной."
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED -> "Формат файла не поддерживается или файл повреждён."
        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
        PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FAILED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
        PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
            "Декодер не справился с этим форматом. Попробуйте другой декодер: меню ⋮ → Декодер."
        PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED -> "Не удалось инициализировать звук."
        else -> "${e.errorCodeName}: ${e.message ?: "неизвестная ошибка"}"
    }
}
