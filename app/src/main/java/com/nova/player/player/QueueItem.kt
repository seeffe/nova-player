package com.nova.player.player

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.nova.player.data.Audio
import com.nova.player.data.Video

/** Everything the player needs to know about one entry of the play queue. */
data class QueueItem(
    val uri: Uri,
    val title: String,
    val subtitle: String? = null,
    val path: String? = null,
    val artUri: Uri? = null,
    val isVideo: Boolean = true,
    val size: Long = 0,
    /** Set for audiobook chapters: progress is kept by BookPlayer, not by the generic history. */
    val bookId: String? = null,
)

fun Video.toQueueItem() = QueueItem(uri = uri, title = title, path = path, isVideo = true, size = size)

fun Audio.toQueueItem() = QueueItem(
    uri = uri, title = title, subtitle = artist, path = path, artUri = artUri, isVideo = false, size = size
)

/** Hand-off of a (possibly large) queue to PlayerActivity without parceling it. */
object PlayQueue {
    private var pending: Pair<List<QueueItem>, Int>? = null

    fun set(items: List<QueueItem>, index: Int) {
        pending = items to index
    }

    fun take(): Pair<List<QueueItem>, Int>? = pending.also { pending = null }
}

fun Context.playQueue(items: List<QueueItem>, index: Int) {
    if (items.isEmpty()) return
    PlayQueue.set(items, index.coerceIn(0, items.lastIndex))
    val intent = Intent(this, PlayerActivity::class.java).setAction(PlayerActivity.ACTION_PLAY_QUEUE)
    if (this !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    startActivity(intent)
}
