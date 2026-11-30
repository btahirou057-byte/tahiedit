package com.tahiedit.app

import android.app.ActivityManager
import android.app.Application
import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.VideoFrameDecoder
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.tahiedit.app.data.ProjectRepository
import com.tahiedit.app.data.SettingsStore

class TahiApp : Application(), ImageLoaderFactory {

    lateinit var repository: ProjectRepository
        private set
    lateinit var settings: SettingsStore
        private set

    override fun onCreate() {
        super.onCreate()
        repository = ProjectRepository(this)
        settings = SettingsStore(this)
    }

    override fun newImageLoader(): ImageLoader {
        val lowRam = isLowMemoryDevice(this)
        return ImageLoader.Builder(this)
            .components { add(VideoFrameDecoder.Factory()) }
            .memoryCache {
                MemoryCache.Builder(this).maxSizePercent(if (lowRam) 0.12 else 0.22).build()
            }
            .diskCache {
                DiskCache.Builder().directory(cacheDir.resolve("thumbs")).maxSizeBytes(120L * 1024 * 1024).build()
            }
            .crossfade(true)
            .build()
    }

    companion object {
        fun isLowMemoryDevice(context: Context): Boolean {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            return am.isLowRamDevice || am.memoryClass <= 192
        }
    }
}

val Context.app: TahiApp get() = applicationContext as TahiApp
