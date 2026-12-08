package app.bedtime

import android.app.Application
import android.content.ComponentCallbacks2
import app.bedtime.data.Problems
import app.bedtime.service.BlockingState
import app.bedtime.voice.Whisper

/** Starts the problems log (writing a crash into it before Android handles it as usual) and picks up a running break. */
class RefugeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Problems.init(this)
        BlockingState.init(this)
        // Notes out to your folder on each change, once that's switched on.
        app.bedtime.service.AutoExport.start(this)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            Problems.note("crash in ${thread.name}", error)
            previous?.uncaughtException(thread, error)
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN || level == ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            Whisper.release()
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        Whisper.release()
    }
}
