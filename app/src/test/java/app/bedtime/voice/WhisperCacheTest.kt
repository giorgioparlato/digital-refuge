package app.bedtime.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WhisperCacheTest {
    @Test
    fun reusesCachedModelWithinIdleWindowAndEvictsWhenTimerFires() {
        var nextHandle = 10L
        val loaded = mutableListOf<String>()
        val freed = mutableListOf<Long>()
        val timers = mutableListOf<Pair<Boolean, () -> Unit>>()
        var cancelled = 0

        val cache = WhisperCache(
            loader = { path -> loaded += path; nextHandle++ },
            freer = { freed += it },
            stampOf = { ModelStamp(100L, 1_000L) },
            scheduleIdle = { _, action ->
                val idx = timers.size
                timers += true to action
                {
                    if (timers[idx].first) {
                        timers[idx] = false to action
                        cancelled++
                    }
                }
            },
        )

        val first = cache.use("/models/base.bin") { it }
        val second = cache.use("/models/base.bin") { it }
        assertEquals(10L, first)
        assertEquals(10L, second)
        assertEquals(1, loaded.size)
        assertEquals(1, cancelled)
        assertEquals(emptyList<Long>(), freed)

        // Idle timer fires: frees the cached handle.
        timers.last().second()
        assertEquals(listOf(10L), freed)

        // Next transcription reloads a fresh handle.
        val third = cache.use("/models/base.bin") { it }
        assertEquals(11L, third)
        assertEquals(2, loaded.size)
    }

    @Test
    fun reloadsAndFreesOldHandleWhenModelFileChanges() {
        var nextHandle = 1L
        val freed = mutableListOf<Long>()
        var stamp = ModelStamp(100L, 1_000L)
        val cache = WhisperCache(
            loader = { nextHandle++ },
            freer = { freed += it },
            stampOf = { stamp },
            scheduleIdle = { _, _ -> {} },
        )

        assertEquals(1L, cache.use("/models/m.bin") { it })
        stamp = ModelStamp(200L, 2_000L)
        assertEquals(2L, cache.use("/models/m.bin") { it })
        assertEquals(listOf(1L), freed)
    }

    @Test
    fun releaseWhileIdleFreesImmediatelyAndWhileInUseDefersUntilDone() {
        var nextHandle = 100L
        val freed = mutableListOf<Long>()
        val cache = WhisperCache(
            loader = { nextHandle++ },
            freer = { freed += it },
            stampOf = { ModelStamp(50L, 500L) },
            scheduleIdle = { _, _ -> {} },
        )

        // Release while idle frees immediately.
        cache.use("/models/m.bin") { it }
        cache.release()
        assertEquals(listOf(100L), freed)

        // Release called mid-transcription waits until block returns, then frees immediately.
        cache.use("/models/m.bin") { h ->
            cache.release()
            assertEquals(listOf(100L), freed)
            h
        }
        assertEquals(listOf(100L, 101L), freed)
    }

    @Test
    fun returnsNullWhenLoaderFails() {
        val cache = WhisperCache(
            loader = { 0L },
            freer = { error("should not free 0") },
            stampOf = { ModelStamp(0L, 0L) },
            scheduleIdle = { _, _ -> {} },
        )
        assertNull(cache.use("/missing.bin") { it })
    }
}
