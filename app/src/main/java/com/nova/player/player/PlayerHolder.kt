@file:OptIn(UnstableApi::class)

package com.nova.player.player

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.mediacodec.MediaCodecUtil
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import com.nova.player.data.PlaybackHistory
import com.nova.player.data.Prefs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Process-wide owner of the ExoPlayer instance. Shared by PlayerActivity (video surface + UI),
 * PlaybackService (media session / notification / background audio) and the library mini player.
 */
object PlayerHolder {
    private lateinit var app: Context
    private val scope = MainScope()

    private val _player = MutableStateFlow<ExoPlayer?>(null)
    val playerFlow: StateFlow<ExoPlayer?> = _player
    val player: ExoPlayer? get() = _player.value

    var videoDecoder: String? = null
        private set
    var audioDecoder: String? = null
        private set

    /** Position the current item was resumed from (consumed by the UI to show a hint). */
    val resumeHint = MutableStateFlow<Long?>(null)

    /** 0 = off, -1 = end of current item, otherwise wall-clock time when playback pauses. */
    val sleepAt = MutableStateFlow(0L)
    val loading = MutableStateFlow(false)

    /** True while the video is shown in a picture-in-picture window (the mini player hides). */
    val pipActive = MutableStateFlow(false)

    /** Set by PlaybackService so the media session follows player rebuilds / release. */
    var sessionHook: ((ExoPlayer?) -> Unit)? = null

    private var saveJob: Job? = null
    private var sleepJob: Job? = null
    private val processedSubs = HashSet<String>()
    private var pendingTextLabel: String? = null

    private var lastId: String? = null
    private var lastTitle: String = ""
    private var lastDuration: Long = 0
    private var lastIsVideo: Boolean = true

    fun getOrCreate(context: Context): ExoPlayer {
        player?.let { return it }
        app = context.applicationContext
        val p = build()
        _player.value = p
        startSaver()
        return p
    }

    private val softwareFirst = MediaCodecSelector { mimeType, requiresSecure, requiresTunneling ->
        MediaCodecUtil.getDecoderInfos(mimeType, requiresSecure, requiresTunneling)
            .sortedBy { if (it.softwareOnly) 0 else 1 }
    }

    private fun build(): ExoPlayer {
        val mode = Prefs.decoderMode
        val renderers = DefaultRenderersFactory(app)
            .setExtensionRendererMode(
                if (mode == 0) DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON
                else DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER
            )
            .setEnableDecoderFallback(true)
        if (mode == 2) renderers.setMediaCodecSelector(softwareFirst)

        val lang = Locale.getDefault().language
        val trackSelector = DefaultTrackSelector(app)
        trackSelector.parameters = trackSelector.buildUponParameters()
            .setPreferredAudioLanguage(lang)
            .setPreferredTextLanguage(lang)
            .build()

        val http = DefaultHttpDataSource.Factory()
            .setUserAgent("NovaPlayer/1.0 (Android)")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
        val dataSource = DefaultDataSource.Factory(app, http)

        val p = ExoPlayer.Builder(app, renderers)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSource))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setSeekBackIncrementMs(Prefs.seekStep * 1000L)
            .setSeekForwardIncrementMs(Prefs.seekStep * 1000L)
            .build()
        p.addListener(listener)
        p.addAnalyticsListener(analytics)
        p.pauseAtEndOfMediaItems = !Prefs.autoPlayNext
        AudioFx.attach(p.audioSessionId)
        return p
    }

    private val analytics = object : AnalyticsListener {
        override fun onVideoDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            videoDecoder = decoderName
        }

        override fun onAudioDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long,
        ) {
            audioDecoder = decoderName
        }
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            val item = player.currentMediaItem ?: return
            val q = item.localConfiguration?.tag as? QueueItem
            lastId = item.mediaId
            lastIsBook = q?.bookId != null
            lastTitle = player.mediaMetadata.title?.toString() ?: q?.title ?: lastTitle
            val d = player.duration
            if (d != C.TIME_UNSET && d > 0) lastDuration = d
            val tracks = player.currentTracks
            lastIsVideo = if (!tracks.isEmpty) tracks.containsType(C.TRACK_TYPE_VIDEO) else (q?.isVideo ?: true)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val p = player ?: return
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT) {
                markFinished()
            }
            if (mediaItem != null && Prefs.resume && !isBook(mediaItem) &&
                (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO || reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)
            ) {
                val e = PlaybackHistory.get(mediaItem.mediaId)
                if (e != null && e.resumable) {
                    p.seekTo(e.position)
                    resumeHint.value = e.position
                }
            }
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) lastDuration = 0
            ensureSubs(p.currentMediaItemIndex)
            ensureSubs(p.currentMediaItemIndex + 1)
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) markFinished()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) saveProgress()
        }

        override fun onAudioSessionIdChanged(audioSessionId: Int) {
            AudioFx.attach(audioSessionId)
        }

        override fun onTracksChanged(tracks: Tracks) {
            val label = pendingTextLabel ?: return
            for (g in tracks.groups) {
                if (g.type != C.TRACK_TYPE_TEXT) continue
                for (i in 0 until g.length) {
                    if (g.getTrackFormat(i).label == label) {
                        pendingTextLabel = null
                        selectTrack(g, i)
                        return
                    }
                }
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM && sleepAt.value == -1L) {
                sleepAt.value = 0
                player?.pauseAtEndOfMediaItems = !Prefs.autoPlayNext
            }
        }
    }

    fun isBook(item: MediaItem?): Boolean = (item?.localConfiguration?.tag as? QueueItem)?.bookId != null

    private var lastIsBook = false

    private fun markFinished() {
        if (lastIsBook) return
        val id = lastId ?: return
        if (lastDuration > 0) PlaybackHistory.update(id, lastTitle, lastDuration, lastDuration, lastIsVideo)
    }

    fun saveProgress() {
        val p = player ?: return
        val item = p.currentMediaItem ?: return
        if (p.isCurrentMediaItemLive) return
        if (isBook(item)) return
        val d = p.duration
        if (d == C.TIME_UNSET || d <= 0) return
        val q = item.localConfiguration?.tag as? QueueItem
        val title = p.mediaMetadata.title?.toString() ?: q?.title ?: item.mediaId
        PlaybackHistory.update(item.mediaId, title, p.currentPosition.coerceIn(0, d), d, lastIsVideo)
    }

    private fun startSaver() {
        saveJob?.cancel()
        saveJob = scope.launch {
            while (true) {
                delay(5_000)
                if (player?.isPlaying == true) saveProgress()
            }
        }
    }

    // ---------------------------------------------------------------- queue

    fun play(context: Context, items: List<QueueItem>, index: Int) {
        if (items.isEmpty()) return
        val p = getOrCreate(context)
        val idx = index.coerceIn(0, items.lastIndex)
        processedSubs.clear()
        pendingTextLabel = null
        loading.value = true
        scope.launch {
            val start = items[idx]
            val startSubs = if (start.isVideo && start.path != null) {
                withContext(Dispatchers.IO) { runCatching { Subtitles.findSidecar(app, start.path) }.getOrDefault(emptyList()) }
            } else emptyList()
            processedSubs.add(start.uri.toString())
            val mediaItems = items.mapIndexed { i, q -> buildMediaItem(q, if (i == idx) startSubs else emptyList()) }
            val entry = if (Prefs.resume) PlaybackHistory.get(start.uri.toString()) else null
            val startPos = if (entry != null && entry.resumable) entry.position else 0L
            val target = player ?: p
            target.setMediaItems(mediaItems, idx, startPos)
            target.playbackParameters = PlaybackParameters.DEFAULT
            target.skipSilenceEnabled = false
            target.setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true
            )
            target.shuffleModeEnabled = false
            target.prepare()
            target.playWhenReady = true
            resumeHint.value = if (startPos > 0) startPos else null
            loading.value = false
            ensureSubs(idx + 1)
        }
    }

    private fun buildMediaItem(q: QueueItem, subs: List<MediaItem.SubtitleConfiguration>): MediaItem {
        val b = MediaItem.Builder()
            .setUri(q.uri)
            .setMediaId(q.uri.toString())
            .setTag(q)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(q.title)
                    .setDisplayTitle(q.title)
                    .setArtist(q.subtitle)
                    .setArtworkUri(q.artUri)
                    .build()
            )
            .setSubtitleConfigurations(subs)
        val scheme = q.uri.scheme?.lowercase()
        if (scheme == "http" || scheme == "https") {
            val s = q.uri.toString().lowercase()
            when {
                s.contains(".m3u8") -> b.setMimeType(MimeTypes.APPLICATION_M3U8)
                s.contains(".mpd") -> b.setMimeType(MimeTypes.APPLICATION_MPD)
                s.contains(".ism") -> b.setMimeType(MimeTypes.APPLICATION_SS)
            }
        }
        return b.build()
    }

    /** Lazily attaches sidecar subtitles to queue items as they become current / next. */
    private fun ensureSubs(index: Int) {
        val p = player ?: return
        if (index !in 0 until p.mediaItemCount) return
        val item = p.getMediaItemAt(index)
        val q = item.localConfiguration?.tag as? QueueItem ?: return
        val path = q.path ?: return
        if (!q.isVideo || !processedSubs.add(item.mediaId)) return
        scope.launch {
            val subs = withContext(Dispatchers.IO) { runCatching { Subtitles.findSidecar(app, path) }.getOrDefault(emptyList()) }
            if (subs.isEmpty()) return@launch
            val pl = player ?: return@launch
            val i = (0 until pl.mediaItemCount).firstOrNull { pl.getMediaItemAt(it).mediaId == item.mediaId } ?: return@launch
            val updated = pl.getMediaItemAt(i).buildUpon().setSubtitleConfigurations(subs).build()
            replaceKeepingPosition(pl, i, updated)
        }
    }

    private fun replaceKeepingPosition(p: ExoPlayer, index: Int, item: MediaItem) {
        val isCurrent = index == p.currentMediaItemIndex
        val pos = p.currentPosition
        val playWhenReady = p.playWhenReady
        p.replaceMediaItem(index, item)
        if (isCurrent) {
            p.seekTo(index, pos)
            p.playWhenReady = playWhenReady
        }
    }

    fun addExternalSubtitle(context: Context, uri: Uri, onResult: (Boolean) -> Unit) {
        scope.launch {
            val cfg = withContext(Dispatchers.IO) { Subtitles.fromUri(context.applicationContext, uri) }
            val p = player
            val item = p?.currentMediaItem
            if (cfg == null || p == null || item == null) {
                onResult(false)
                return@launch
            }
            val existing = item.localConfiguration?.subtitleConfigurations.orEmpty()
                .map { it.buildUpon().setSelectionFlags(0).build() }
            val updated = item.buildUpon().setSubtitleConfigurations(existing + cfg).build()
            pendingTextLabel = cfg.label
            replaceKeepingPosition(p, p.currentMediaItemIndex, updated)
            onResult(true)
        }
    }

    // ---------------------------------------------------------------- tracks

    fun selectTrack(group: Tracks.Group, index: Int) {
        val p = player ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(group.type, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, index))
            .build()
    }

    fun disableTrackType(type: Int) {
        val p = player ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(type)
            .setTrackTypeDisabled(type, true)
            .build()
    }

    fun autoTrack(type: Int) {
        val p = player ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(type)
            .setTrackTypeDisabled(type, false)
            .build()
    }

    // ---------------------------------------------------------------- sleep timer

    fun setSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        val p = player
        p?.volume = 1f
        p?.pauseAtEndOfMediaItems = !Prefs.autoPlayNext
        when {
            minutes == 0 -> sleepAt.value = 0
            minutes < 0 -> {
                sleepAt.value = -1
                p?.pauseAtEndOfMediaItems = true
            }
            else -> {
                val at = System.currentTimeMillis() + minutes * 60_000L
                sleepAt.value = at
                sleepJob = scope.launch {
                    delay(at - System.currentTimeMillis() - 8_000)
                    // gentle fade-out over the last 8 seconds
                    for (i in 1..16) {
                        player?.volume = 1f - i / 16f
                        delay(500)
                    }
                    player?.pause()
                    player?.volume = 1f
                    sleepAt.value = 0
                }
            }
        }
    }

    // ---------------------------------------------------------------- lifecycle

    /** Recreates the player (e.g. after decoder change) keeping queue, position and track choices. */
    fun rebuild(context: Context) {
        val old = player ?: run {
            getOrCreate(context); return
        }
        val items = (0 until old.mediaItemCount).map { old.getMediaItemAt(it) }
        val index = old.currentMediaItemIndex
        val pos = old.currentPosition
        val playWhenReady = old.playWhenReady
        val params = old.trackSelectionParameters
        val playback = old.playbackParameters
        val repeat = old.repeatMode
        val shuffle = old.shuffleModeEnabled
        old.removeListener(listener)
        AudioFx.release()
        videoDecoder = null
        audioDecoder = null
        val n = build()
        n.trackSelectionParameters = params
        n.playbackParameters = playback
        n.repeatMode = repeat
        n.shuffleModeEnabled = shuffle
        if (items.isNotEmpty()) {
            n.setMediaItems(items, index, pos)
            n.prepare()
            n.playWhenReady = playWhenReady
        }
        _player.value = n
        sessionHook?.invoke(n)
        old.release()
    }

    fun release() {
        saveProgress()
        sleepJob?.cancel()
        sleepAt.value = 0
        saveJob?.cancel()
        val p = player ?: return
        _player.value = null
        sessionHook?.invoke(null)
        AudioFx.release()
        p.removeListener(listener)
        p.release()
        videoDecoder = null
        audioDecoder = null
        processedSubs.clear()
        runCatching { app.stopService(Intent(app, PlaybackService::class.java)) }
    }
}
