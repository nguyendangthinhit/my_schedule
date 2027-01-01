package com.example.sync

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LiveSyncTest {
    private val ok = SyncOutcome.Success(SyncStats())
    private val failed = SyncOutcome.Failed(retryable = true, message = "HTTP 503")

    @Test
    fun `keeps syncing while the app is open and stops when it is left`() = runTest {
        var runs = 0
        val job = launch { LiveSync(isOnline = { true }) { runs++; ok }.run() }
        advanceTimeBy(LiveSync.INTERVAL_MS * 3); runCurrent()
        assertEquals(3, runs)
        job.cancel()
        advanceTimeBy(LiveSync.INTERVAL_MS * 3); runCurrent()
        assertEquals(3, runs)
    }

    @Test
    fun `offline turns are skipped and syncing resumes when back online`() = runTest {
        var runs = 0
        var online = false
        val job = launch { LiveSync(isOnline = { online }) { runs++; ok }.run() }
        advanceTimeBy(LiveSync.INTERVAL_MS * 4); runCurrent()
        assertEquals(0, runs)
        online = true
        advanceTimeBy(LiveSync.INTERVAL_MS); runCurrent()
        assertEquals(1, runs)
        job.cancel()
    }

    @Test
    fun `an unexpected error does not end the loop`() = runTest {
        var runs = 0
        val job = launch { LiveSync(isOnline = { true }) { runs++; throw IOException("x") }.run() }
        advanceTimeBy(LiveSync.INTERVAL_MS * 3); runCurrent() // lượt đầu, rồi chờ gấp đôi
        assertEquals(2, runs)
        job.cancel()
    }

    @Test
    fun `a failing network check does not end the loop`() = runTest {
        var checks = 0
        var runs = 0
        val job = launch {
            LiveSync(isOnline = { if (checks++ == 0) throw SecurityException("API 30") else true }) { runs++; ok }.run()
        }
        advanceTimeBy(LiveSync.INTERVAL_MS * 3); runCurrent()
        assertEquals(1, runs)
        job.cancel()
    }

    @Test
    fun `errors slow it down up to a limit and success restores the pace`() {
        assertEquals(LiveSync.INTERVAL_MS * 2, LiveSync.nextWait(LiveSync.INTERVAL_MS, failed))
        assertEquals(LiveSync.MAX_WAIT_MS, LiveSync.nextWait(LiveSync.MAX_WAIT_MS, failed))
        assertEquals(LiveSync.INTERVAL_MS, LiveSync.nextWait(LiveSync.MAX_WAIT_MS, ok))
    }
}
