package com.example.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SyncQrPayloadTest {
    @Test
    fun validQr_givesCredentials() {
        val r = SyncQrPayload.parse("""{"url":"https://lich.example.com","token":"abc123"}""")
        assertEquals(SyncQrPayload.Result.Ok(SyncCredentials("https://lich.example.com", "abc123")), r)
    }

    @Test
    fun rejectsNonJson_missingFields_httpAndBlank() {
        listOf(
            "https://zalo.me/login/abc", // QR khác (ví dụ QR đăng nhập Zalo)
            """{"url":"https://lich.example.com"}""",
            """{"url":"http://lich.example.com","token":"abc"}""",
            """{"url":"https://lich.example.com","token":"a b"}""",
            "", null
        ).forEach { assertTrue("phải từ chối: $it", SyncQrPayload.parse(it) is SyncQrPayload.Result.Invalid) }
    }

    @Test
    fun agentAppQr_isNamedInTheMessage() {
        val expected = SyncQrPayload.Result.Invalid("Đây là mã của app agent, không phải mã đồng bộ lịch")
        assertEquals(expected, SyncQrPayload.parse("""{"v":1,"url":"wss://relay.example.workers.dev","token":"abc"}"""))
    }

    @Test
    fun otherQrs_areNotMistakenForAgentAppQr() {
        assertEquals(
            SyncQrPayload.Result.Invalid("Địa chỉ agent lịch phải dùng HTTPS"),
            SyncQrPayload.parse("""{"url":"http://lich.example.com","token":"abc"}""")
        )
        // Nhận ra bằng địa chỉ, không bằng trường `v`: mã đồng bộ lịch sau này có thể cũng có `v`
        assertEquals(
            SyncQrPayload.Result.Ok(SyncCredentials("https://lich.example.com", "abc")),
            SyncQrPayload.parse("""{"v":1,"url":"https://lich.example.com","token":"abc"}""")
        )
    }
}
