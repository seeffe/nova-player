package com.nova.player.ui

import android.app.Application
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nova.player.data.Audio
import com.nova.player.data.Folder
import com.nova.player.data.MediaRepository
import com.nova.player.data.NaturalOrder
import com.nova.player.data.Prefs
import com.nova.player.data.Video
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Route {
    data object Home : Route
    data class FolderRoute(val id: String, val name: String) : Route
    data object Settings : Route
    data object Sources : Route
    data class BookRoute(val id: String) : Route
}

class LibraryViewModel(app: Application) : AndroidViewModel(app) {

    private val _videos = MutableStateFlow<List<Video>>(emptyList())
    val videos: StateFlow<List<Video>> = _videos
    private val _audios = MutableStateFlow<List<Audio>>(emptyList())
    val audios: StateFlow<List<Audio>> = _audios

    var loading by mutableStateOf(false)
        private set
    var loadedOnce by mutableStateOf(false)
        private set

    val stack = mutableStateListOf<Route>(Route.Home)
    var tab by mutableIntStateOf(0)
    var searching by mutableStateOf(false)
    var query by mutableStateOf("")

    var videoSort by mutableIntStateOf(Prefs.videoSort)
        private set
    var videoAsc by mutableStateOf(Prefs.videoAsc)
        private set
    var grid by mutableStateOf(Prefs.videoGrid)
        private set
    var folderMode by mutableStateOf(Prefs.folderMode)
        private set
    var audioSort by mutableIntStateOf(Prefs.audioSort)
        private set
    var audioAsc by mutableStateOf(Prefs.audioAsc)
        private set

    private var observer: ContentObserver? = null
    private var loadJob: Job? = null
    private var debounceJob: Job? = null

    fun push(route: Route) {
        stack.add(route)
    }

    fun pop() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    fun refresh(silent: Boolean = false) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (!silent) loading = true
            val ctx = getApplication<Application>()
            val (v, a) = withContext(Dispatchers.IO) {
                val v = runCatching { MediaRepository.loadVideos(ctx) }.getOrDefault(emptyList())
                val a = runCatching {
                    if (Prefs.musicOnlySources && com.nova.player.data.SourceStore.music().isNotEmpty()) MediaRepository.loadAudioFromSources(ctx)
                    else MediaRepository.loadAudio(ctx)
                }.getOrDefault(emptyList())
                v to a
            }
            _videos.value = v
            _audios.value = a
            loading = false
            loadedOnce = true
            registerObserver()
        }
    }

    fun sourcesChanged(books: Boolean) {
        if (books) com.nova.player.data.BookStore.rescan()
        else refresh(silent = true)
    }

    fun refreshIfNeeded() {
        if (!loadedOnce && loadJob?.isActive != true) refresh()
    }

    private fun registerObserver() {
        if (observer != null) return
        val o = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                debounceJob?.cancel()
                debounceJob = viewModelScope.launch {
                    delay(1_500)
                    refresh(silent = true)
                }
            }
        }
        val cr = getApplication<Application>().contentResolver
        runCatching {
            cr.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, o)
            cr.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, o)
        }
        observer = o
    }

    override fun onCleared() {
        observer?.let { getApplication<Application>().contentResolver.unregisterContentObserver(it) }
        super.onCleared()
    }

    // ---------------------------------------------------------------- sorting

    fun chooseVideoSort(sort: Int) {
        if (videoSort == sort) {
            videoAsc = !videoAsc
            Prefs.videoAsc = videoAsc
        } else {
            videoSort = sort
            videoAsc = sort == 0
            Prefs.videoSort = sort
            Prefs.videoAsc = videoAsc
        }
    }

    fun toggleGrid() {
        grid = !grid
        Prefs.videoGrid = grid
    }

    fun toggleFolderMode() {
        folderMode = !folderMode
        Prefs.folderMode = folderMode
    }

    fun chooseAudioSort(sort: Int) {
        if (audioSort == sort) {
            audioAsc = !audioAsc
        } else {
            audioSort = sort
            audioAsc = sort <= 1
        }
        Prefs.audioSort = audioSort
        Prefs.audioAsc = audioAsc
    }

    fun sortVideos(list: List<Video>): List<Video> {
        val sorted = when (videoSort) {
            1 -> list.sortedBy { it.dateModified }
            2 -> list.sortedBy { it.size }
            3 -> list.sortedBy { it.duration }
            else -> list.sortedWith(compareBy(NaturalOrder) { it.name })
        }
        return if (videoAsc) sorted else sorted.reversed()
    }

    fun folders(sortedVideos: List<Video>): List<Folder> {
        val list = sortedVideos.groupBy { it.folderId }.map { (id, vs) ->
            Folder(id, vs.first().folderName, vs.first().folderPath, vs)
        }
        val sorted = when (videoSort) {
            1 -> list.sortedBy { it.lastModified }
            2 -> list.sortedBy { it.totalSize }
            3 -> list.sortedBy { it.videos.size }
            else -> list.sortedWith(compareBy(NaturalOrder) { it.name })
        }
        return if (videoAsc) sorted else sorted.reversed()
    }

    fun sortAudios(list: List<Audio>): List<Audio> {
        val sorted = when (audioSort) {
            1 -> list.sortedWith(compareBy<Audio, String>(NaturalOrder) { it.artist }.thenBy(NaturalOrder) { it.title })
            2 -> list.sortedBy { it.dateAdded }
            3 -> list.sortedBy { it.duration }
            else -> list.sortedWith(compareBy(NaturalOrder) { it.title })
        }
        return if (audioAsc) sorted else sorted.reversed()
    }
}
