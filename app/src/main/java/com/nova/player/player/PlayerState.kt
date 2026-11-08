package com.nova.player.player

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.Player
import androidx.media3.common.Tracks

enum class Panel { None, Menu, Audio, Subtitle, Video, Speed, Sleep, Eq, SubStyle, Info, Playlist, Decoder }

sealed interface Indicator {
    data class Brightness(val value: Float) : Indicator
    data class Volume(val level: Float, val boosted: Boolean) : Indicator
    data class Seek(val target: Long, val delta: Long, val duration: Long) : Indicator
    data class Zoom(val value: Float) : Indicator
}

data class TapSeek(val zone: Int, val seconds: Int, val time: Long)

/** All UI state of the player screen, observed by Compose. */
class PlayerState {
    var isPlaying by mutableStateOf(false)
    var playWhenReady by mutableStateOf(false)
    var playbackState by mutableIntStateOf(Player.STATE_IDLE)
    var loading by mutableStateOf(false)
    var position by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)
    var buffered by mutableLongStateOf(0L)

    var title by mutableStateOf("")
    var artist by mutableStateOf<String?>(null)
    var artData by mutableStateOf<ByteArray?>(null)
    var artUri by mutableStateOf<Uri?>(null)
    var mediaUri by mutableStateOf<Uri?>(null)
    var isVideo by mutableStateOf(true)
    var videoW by mutableIntStateOf(0)
    var videoH by mutableIntStateOf(0)
    var tracks by mutableStateOf(Tracks.EMPTY)

    var index by mutableIntStateOf(0)
    var count by mutableIntStateOf(0)
    var hasNext by mutableStateOf(false)
    var hasPrev by mutableStateOf(false)
    var repeatMode by mutableIntStateOf(Player.REPEAT_MODE_OFF)
    var shuffle by mutableStateOf(false)
    var speed by mutableFloatStateOf(1f)

    var controlsVisible by mutableStateOf(true)
    var locked by mutableStateOf(false)
    var panel by mutableStateOf(Panel.None)
    var aspectMode by mutableIntStateOf(0)
    var orientationMode by mutableIntStateOf(0)
    var zoom by mutableFloatStateOf(1f)
    var inPip by mutableStateOf(false)
    var bgAudio by mutableStateOf(false)
    var showRemaining by mutableStateOf(false)
    var fastPlay by mutableStateOf(false)
    var scrubbing by mutableStateOf(false)
    var gestureActive by mutableStateOf(false)

    var indicator by mutableStateOf<Indicator?>(null)
    var indicatorTick by mutableIntStateOf(0)
    var tapSeek by mutableStateOf<TapSeek?>(null)
    var message by mutableStateOf<String?>(null)
    var messageTick by mutableIntStateOf(0)
    var touchTick by mutableIntStateOf(0)

    var resumeFrom by mutableLongStateOf(-1L)
    var resumeTick by mutableIntStateOf(0)
    var sleepAt by mutableLongStateOf(0L)
    var error by mutableStateOf<String?>(null)

    fun touch() {
        touchTick++
    }
}
