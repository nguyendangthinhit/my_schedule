package com.example.sync

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Agent lịch giả theo doc 14 mục 3 cho test: trả trang pull cấu hình sẵn theo (bảng, con trỏ),
 * kết quả push do test quyết định, và ghi lại các yêu cầu nhận được.
 */
class FakeCalendarAgentServer {
    val server = MockWebServer()
    private val moshi = Moshi.Builder().build()
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    )

    /** (bảng, con trỏ "after" hoặc null) -> trang trả về. Không cấu hình thì trả trang rỗng. */
    val pullPages = mutableMapOf<Pair<String, String?>, PullPage>()

    /** Có giá trị thì mọi lượt kéo bảng `notes` nhận trang này (xem [FakeNotesServer]). */
    var notesPage: PullPage? = null

    /** Quyết định kết quả từng dòng đẩy lên; mặc định `applied`. */
    var onPush: (table: String, row: Map<String, Any?>) -> Map<String, Any?> = { _, row ->
        mapOf("id" to row["id"], "status" to "applied")
    }

    /** Mã HTTP ép cho mọi yêu cầu (401, 500...); null = bình thường. */
    var forcedHttpCode: Int? = null

    /** Mã HTTP ép riêng cho lượt kéo của một bảng. */
    val pullHttpCodes = mutableMapOf<String, Int>()

    /** Mã HTTP ép riêng cho lượt đẩy của một bảng. */
    val pushHttpCodes = mutableMapOf<String, Int>()

    /** Server nhận và ghi xong nhưng máy không biết: trả 503 (ngắt kết nối thì OkHttp tự gửi lại nên không thử được). */
    var loseNextPushResponse = false

    val pushedRows = CopyOnWriteArrayList<Pair<String, Map<String, Any?>>>()
    val pullRequests = CopyOnWriteArrayList<Pair<String, String?>>()
    val pushSizes = CopyOnWriteArrayList<Int>()
    val pullLimits = CopyOnWriteArrayList<String?>()
    val authHeaders = CopyOnWriteArrayList<String?>()

    data class PullPage(val rows: List<Map<String, Any?>>, val next: String?, val hasMore: Boolean = false)

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                authHeaders += request.getHeader("Authorization")
                forcedHttpCode?.let { return MockResponse().setResponseCode(it) }
                val url = request.requestUrl!!
                return when (url.encodedPath) {
                    "/sync/v1/push" -> handlePush(request)
                    "/sync/v1/pull" -> {
                        pullLimits += url.queryParameter("limit")
                        handlePull(url.queryParameter("table")!!, url.queryParameter("after"))
                    }
                    "/sync/v1/status" -> json(mapOf("server_time" to 1_000L))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun handlePush(request: RecordedRequest): MockResponse {
        val body = mapAdapter.fromJson(request.body.readUtf8())!!
        val table = body["table"] as String
        val rows = body["rows"] as List<Map<String, Any?>>
        pushSizes += rows.size
        pushHttpCodes[table]?.let { return MockResponse().setResponseCode(it) }
        val results = rows.map { row ->
            pushedRows += table to row
            onPush(table, row)
        }
        if (loseNextPushResponse) {
            loseNextPushResponse = false
            return MockResponse().setResponseCode(503)
        }
        return json(mapOf("results" to results))
    }

    private fun handlePull(table: String, after: String?): MockResponse {
        pullRequests += table to after
        pullHttpCodes[table]?.let { return MockResponse().setResponseCode(it) }
        val page = notesPage?.takeIf { table == "notes" } ?: pullPages[table to after] ?: PullPage(emptyList(), after, false)
        return json(mapOf("rows" to page.rows, "next" to page.next, "has_more" to page.hasMore))
    }

    private fun json(body: Map<String, Any?>) =
        MockResponse().setHeader("Content-Type", "application/json").setBody(mapAdapter.toJson(body))

    fun baseUrl(): String = server.url("/").toString()

    fun shutdown() = server.shutdown()
}

class InMemorySyncCredentialsStore(var value: SyncCredentials? = null) : SyncCredentialsStore {
    override fun load() = value
    override fun save(credentials: SyncCredentials) { value = credentials }
    override fun clear() { value = null }
}

class InMemorySyncStateStore : SyncStateStore {
    val cursors = mutableMapOf<String, String>()
    var authFailed = false
    var lastMessage: String? = null
    override suspend fun getCursor(table: String) = cursors[table]
    override suspend fun setCursor(table: String, cursor: String) { cursors[table] = cursor }
    override suspend fun isAuthFailed() = authFailed
    override suspend fun setAuthFailed(failed: Boolean) { authFailed = failed }
    override suspend fun recordRun(atMillis: Long, ok: Boolean, message: String) { lastMessage = message }
    override suspend fun resetForNewConnection() { authFailed = false; cursors.clear() }
    var clockSkewMs: Long? = null
    override suspend fun setClockSkew(skewMs: Long?) { clockSkewMs = skewMs }
}
