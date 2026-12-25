package app.vellum.launcher

import android.app.Application
import android.content.ComponentCallbacks2
import app.vellum.launcher.data.AppRepository

class VellumApp : Application() {
    lateinit var repository: AppRepository
        private set

    override fun onCreate() {
        super.onCreate()
        repository = AppRepository(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            repository.trimIconCache(keepRatio = 0.25f)
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        repository.clearIconCache()
    }
}
