@file:OptIn(UnstableApi::class)

package com.nova.player.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService

/** Media session + notification so playback survives in the background and reacts to headsets. */
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val p = PlayerHolder.player
        if (p == null) {
            stopSelf()
            return
        }
        val activity = PendingIntent.getActivity(
            this, 0,
            Intent(this, PlayerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val s = MediaSession.Builder(this, p).setSessionActivity(activity).build()
        session = s
        addSession(s)
        PlayerHolder.sessionHook = { np ->
            if (np == null) {
                session?.let { removeSession(it); it.release() }
                session = null
                stopSelf()
            } else {
                session?.player = np
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) {
            PlayerHolder.release()
            stopSelf()
        }
    }

    override fun onDestroy() {
        PlayerHolder.sessionHook = null
        session?.release()
        session = null
        super.onDestroy()
    }
}
