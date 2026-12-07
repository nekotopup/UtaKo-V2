package com.utako.app

import android.app.Application
import com.utako.app.data.source.OkHttpDownloader
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.Localization

class MusicApp : Application(), androidx.work.Configuration.Provider {
    override val workManagerConfiguration get() = androidx.work.Configuration.Builder().build()

    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        com.utako.app.data.AppVersion.name = BuildConfig.VERSION_NAME
        container = AppContainer(this)
        val errors = container.errorLog
        com.utako.app.data.Log.sink = { tag, message -> android.util.Log.w(tag, message); errors.add(tag, message) }
        // a crash is written down before Android closes the app, so it can be pasted into a bug report next time
        val crash = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            errors.add("crash", "on ${thread.name}: ${e.stackTraceToString().take(8_000)}")
            crash?.uncaughtException(thread, e)
        }
        NewPipe.init(OkHttpDownloader(container.client), Localization("en", "US"))
        com.utako.app.data.spotifried.enqueueYearLookup(this)
        // The account sync is started by the app's own screen, not here: this runs for every test too, and a sync
        // loop per test would pile up until the test machine runs out of memory.
    }
}
