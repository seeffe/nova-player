package com.nova.player

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.memory.MemoryCache
import coil3.request.crossfade
import com.nova.player.data.MediaThumbFetcher
import com.nova.player.data.MediaThumbKeyer
import com.nova.player.data.PlaybackHistory
import com.nova.player.data.Prefs
import com.nova.player.ui.theme.ThemeState

class NovaApp : Application(), SingletonImageLoader.Factory {

    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        PlaybackHistory.init(this)
        ThemeState.load()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(MediaThumbKeyer())
                add(MediaThumbFetcher.Factory())
            }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.25).build() }
            .crossfade(true)
            .build()
}
