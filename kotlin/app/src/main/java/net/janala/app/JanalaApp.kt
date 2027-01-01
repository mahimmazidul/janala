// Application entry: creates the single repository container and caps the Coil image cache.
package net.janala.app

import android.app.Application
import coil.Coil
import coil.ImageLoader
import coil.memory.MemoryCache
import net.janala.app.data.AppContainer

class JanalaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Cap decode cache at 12% of app heap (max 48 MB) to keep Android 15+ smooth under load.
        val budget = (Runtime.getRuntime().maxMemory() * 0.12).toLong()
            .coerceAtMost(48L * 1024 * 1024).toInt()
        Coil.setImageLoader(ImageLoader.Builder(this)
            .memoryCache(MemoryCache.Builder(this).maxSizeBytes(budget).build())
            .crossfade(false)
            .build())
    }
}
