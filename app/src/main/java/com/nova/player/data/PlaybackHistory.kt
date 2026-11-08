package com.nova.player.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

data class HistoryEntry(
    val uri: String,
    val title: String,
    val position: Long,
    val duration: Long,
    val lastPlayed: Long,
    val isVideo: Boolean,
) {
    val progress: Float get() = if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f
    val resumable: Boolean get() = duration > 0 && position > 5_000 && position < duration - 8_000
    val finished: Boolean get() = duration > 0 && position >= duration - 8_000
}

/** Remembers playback positions (resume) and the recently played list. */
object PlaybackHistory {
    private const val MAX = 400
    private lateinit var sp: SharedPreferences
    private val map = LinkedHashMap<String, HistoryEntry>()
    private val _flow = MutableStateFlow<List<HistoryEntry>>(emptyList())
    val flow: StateFlow<List<HistoryEntry>> = _flow

    fun init(context: Context) {
        sp = context.getSharedPreferences("nova_history", Context.MODE_PRIVATE)
        val raw = sp.getString("data", null)
        if (raw != null) {
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val e = HistoryEntry(
                        uri = o.getString("u"),
                        title = o.optString("t"),
                        position = o.optLong("p"),
                        duration = o.optLong("d"),
                        lastPlayed = o.optLong("l"),
                        isVideo = o.optBoolean("v", true),
                    )
                    map[e.uri] = e
                }
            } catch (_: Exception) {
            }
        }
        publish()
    }

    @Synchronized
    fun get(uri: String): HistoryEntry? = map[uri]

    @Synchronized
    fun update(uri: String, title: String, position: Long, duration: Long, isVideo: Boolean) {
        map[uri] = HistoryEntry(uri, title, position, duration, System.currentTimeMillis(), isVideo)
        if (map.size > MAX) {
            map.values.sortedBy { it.lastPlayed }.take(map.size - MAX).forEach { map.remove(it.uri) }
        }
        publish()
        persist()
    }

    @Synchronized
    fun remove(uri: String) {
        if (map.remove(uri) != null) {
            publish(); persist()
        }
    }

    @Synchronized
    fun clear() {
        map.clear(); publish(); persist()
    }

    private fun publish() {
        _flow.value = map.values.sortedByDescending { it.lastPlayed }
    }

    private fun persist() {
        val arr = JSONArray()
        map.values.forEach {
            arr.put(
                JSONObject()
                    .put("u", it.uri).put("t", it.title).put("p", it.position)
                    .put("d", it.duration).put("l", it.lastPlayed).put("v", it.isVideo)
            )
        }
        sp.edit { putString("data", arr.toString()) }
    }
}
