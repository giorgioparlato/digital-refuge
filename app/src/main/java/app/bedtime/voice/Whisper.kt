package app.bedtime.voice

import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Whisper on the phone (whisper.cpp, built in cpp/): a model loaded from a file you chose, and audio,
 * 16 kHz mono, turned into words. Nothing leaves the phone. Not there on a 32-bit phone: [available].
 *
 * The native model stays warm for 60 seconds after a transcription so back-to-back recordings skip the
 * reload cost, then frees itself automatically — or right away on [release] (e.g. under memory pressure).
 */
object Whisper {
    val available: Boolean = runCatching { System.loadLibrary("refuge_whisper") }.isSuccess

    private external fun load(path: String): Long
    private external fun transcribe(handle: Long, audio: FloatArray, threads: Int, language: String): ByteArray?
    private external fun free(handle: Long)

    private val cache = WhisperCache(
        loader = ::load,
        freer = ::free,
    )

    /**
     * The words in [audio] (16 kHz mono, -1 to 1) with the model at [modelPath], in [language] ("auto" to
     * find it); null if the model won't load or it fails. Slow: call it off the main thread.
     */
    fun words(modelPath: String, audio: FloatArray, language: String = "auto"): String? {
        if (!available) return null
        val threads = Runtime.getRuntime().availableProcessors().coerceIn(2, 6)
        return cache.use(modelPath) { handle ->
            transcribe(handle, audio, threads, language)?.toString(Charsets.UTF_8)?.trim()
        }
    }

    /** Frees any cached native model right away (or as soon as an in-flight transcription finishes). */
    fun release() {
        if (!available) return
        cache.release()
    }
}

internal data class ModelStamp(val length: Long, val lastModified: Long)

internal data class ModelKey(val path: String, val stamp: ModelStamp)

/**
 * Keeps at most one native Whisper handle cached for [idleMs] after use. Never blocks [release] while a
 * transcription is running: instead marks it to free immediately when the active call completes.
 */
internal class WhisperCache(
    private val loader: (String) -> Long,
    private val freer: (Long) -> Unit,
    private val stampOf: (String) -> ModelStamp = ::fileStamp,
    private val idleMs: Long = IDLE_TTL_MS,
    private val scheduleIdle: (delayMs: Long, action: () -> Unit) -> () -> Unit = ::scheduleDaemon,
) {
    private val transcribeLock = Any()
    private val lock = Any()
    private var handle: Long = 0L
    private var key: ModelKey? = null
    private var inUse: Boolean = false
    private var releaseWhenDone: Boolean = false
    private var cancelTimer: (() -> Unit)? = null

    fun <T> use(modelPath: String, block: (Long) -> T): T? = synchronized(transcribeLock) {
        val wanted = ModelKey(modelPath, stampOf(modelPath))
        var toFreeBeforeLoad = 0L
        var current: Long
        synchronized(lock) {
            cancelTimer?.invoke()
            cancelTimer = null
            releaseWhenDone = false
            if (handle != 0L && key == wanted) {
                current = handle
                inUse = true
            } else {
                toFreeBeforeLoad = handle
                handle = 0L
                key = null
                current = 0L
                inUse = true
            }
        }
        if (toFreeBeforeLoad != 0L) freer(toFreeBeforeLoad)
        if (current == 0L) {
            val loaded = loader(modelPath)
            if (loaded == 0L) {
                synchronized(lock) { inUse = false }
                return null
            }
            synchronized(lock) {
                handle = loaded
                key = wanted
                current = loaded
            }
        }
        try {
            block(current)
        } finally {
            var toFreeAfter = 0L
            synchronized(lock) {
                inUse = false
                if (releaseWhenDone) {
                    toFreeAfter = handle
                    handle = 0L
                    key = null
                    releaseWhenDone = false
                } else if (handle != 0L) {
                    val expected = handle
                    cancelTimer = scheduleIdle(idleMs) { evictIfSame(expected) }
                }
            }
            if (toFreeAfter != 0L) freer(toFreeAfter)
        }
    }

    fun release() {
        var toFree = 0L
        synchronized(lock) {
            cancelTimer?.invoke()
            cancelTimer = null
            if (inUse) {
                releaseWhenDone = true
            } else {
                toFree = handle
                handle = 0L
                key = null
            }
        }
        if (toFree != 0L) freer(toFree)
    }

    private fun evictIfSame(expected: Long) {
        var toFree = 0L
        synchronized(lock) {
            if (!inUse && handle == expected && handle != 0L) {
                toFree = handle
                handle = 0L
                key = null
                cancelTimer = null
            }
        }
        if (toFree != 0L) freer(toFree)
    }

    companion object {
        const val IDLE_TTL_MS = 60_000L

        private val scheduler by lazy {
            Executors.newSingleThreadScheduledExecutor { runnable ->
                Thread(runnable, "whisper-idle").apply { isDaemon = true }
            }
        }

        private fun fileStamp(path: String): ModelStamp {
            val file = File(path)
            return ModelStamp(file.length(), file.lastModified())
        }

        private fun scheduleDaemon(delayMs: Long, action: () -> Unit): () -> Unit {
            val future = scheduler.schedule(action, delayMs, TimeUnit.MILLISECONDS)
            return { future.cancel(false) }
        }
    }
}
