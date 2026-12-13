package com.borealis.tv

import android.app.Application
import android.os.StrictMode
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.memory.MemoryCache

class BorealisApp : Application(), ImageLoaderFactory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        com.borealis.tv.ui.theme.Fonts.init(resources) // before StrictMode: a few small files, needed by the first frame
        container = AppContainer(this)
        if (BuildConfig.DEBUG) {
            // Any disk or network work on the main thread kills the debug app on purpose (spec: no main-thread I/O).
            StrictMode.setThreadPolicy(
                StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().penaltyDeath().build()
            )
        }
    }

    /** Posters and logos are the heaviest thing on screen: bounded memory cache, no fade animation. */
    override fun newImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.10).build() }
        .allowRgb565(true) // posters and logos at 16 bits per pixel: half the RAM, no visible difference at TV distance
        .crossfade(false)
        .respectCacheHeaders(false)
        .build()
}
