package com.example.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Kết nối bằng QR (doc 14 mục 8.1): chỉ lưu token khi agent lịch chấp nhận; đo lệch giờ (mục 7). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncConnectionTest {
    private lateinit var db: AppDatabase
    private lateinit var fake: FakeCalendarAgentServer
    private lateinit var credentials: InMemorySyncCredentialsStore
    private lateinit var state: InMemorySyncStateStore
    private lateinit var connection: SyncConnection
    private val qr = """{"url":"https://lich.example.com","token":"qr-token"}"""

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java)
            .allowMainThreadQueries().build()
        fake = FakeCalendarAgentServer().also { it.server.start() }
        credentials = InMemorySyncCredentialsStore()
        state = InMemorySyncStateStore().apply { authFailed = true; cursors["events"] = "old" }
        // Server giả chạy HTTP: chuyển địa chỉ HTTPS trong QR sang server giả, giữ token
        val apiFactory = { c: SyncCredentials -> SyncApi.create(SyncCredentials(fake.baseUrl(), c.token), requireHttps = false) }
        val engine = SyncEngine(db, credentials, state, apiFactory, onDataChanged = {})
        connection = SyncConnection(engine, credentials, state, apiFactory, clock = { 0L })
    }

    @After
    fun tearDown() {
        db.close()
        fake.shutdown()
    }

    @Test
    fun validQr_savesCredentials_resetsState_runsFirstSync() = runBlocking {
        val result = connection.connectFromQr(qr)
        assertTrue(result is SyncConnection.Result.Ok)
        assertEquals("qr-token", credentials.value!!.token)
        assertEquals(false, state.authFailed)
        assertTrue("đã chạy đồng bộ lần đầu", fake.pullRequests.isNotEmpty())
        assertEquals("Bearer qr-token", fake.authHeaders.last())
        assertEquals(1_000L, state.clockSkewMs) // server_time 1000, giờ máy 0
    }

    @Test
    fun rejectedToken_isNotSaved() = runBlocking {
        fake.forcedHttpCode = 401
        val result = connection.connectFromQr(qr)
        assertEquals(SyncConnection.Result.Error("Token sai hoặc đã bị thu hồi"), result)
        assertNull(credentials.value)
    }

    @Test
    fun invalidQr_doesNotCallServer() = runBlocking {
        assertTrue(connection.connectFromQr("not a qr payload") is SyncConnection.Result.Error)
        assertEquals(0, fake.server.requestCount)
    }

    @Test
    fun skewOverTwoMinutes_isFlagged() {
        assertTrue(SyncConnection.isSkewTooLarge(3 * 60_000L))
        assertTrue(!SyncConnection.isSkewTooLarge(60_000L))
        assertTrue(!SyncConnection.isSkewTooLarge(null))
    }
}
