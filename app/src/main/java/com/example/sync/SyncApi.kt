package com.example.sync

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.POST
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

/**
 * API đồng bộ của agent lịch (doc 14 mục 3). Dòng dữ liệu là map tên cột snake_case -> giá trị,
 * đúng cột đồng bộ của bảng theo doc 13; chuyển đổi với entity Room ở `SyncRowMappers`.
 */
typealias SyncRow = Map<String, @JvmSuppressWildcards Any?>

@JsonClass(generateAdapter = true)
data class SyncPushRequest(
    @Json(name = "table") val table: String,
    @Json(name = "rows") val rows: List<SyncRow>
)

@JsonClass(generateAdapter = true)
data class SyncPushResult(
    @Json(name = "id") val id: String,
    @Json(name = "status") val status: String, // applied | stale | rejected
    @Json(name = "error") val error: String? = null,
    @Json(name = "server_row") val serverRow: SyncRow? = null
)

@JsonClass(generateAdapter = true)
data class SyncPushResponse(@Json(name = "results") val results: List<SyncPushResult>)

@JsonClass(generateAdapter = true)
data class SyncPullResponse(
    @Json(name = "rows") val rows: List<SyncRow>,
    @Json(name = "next") val next: String? = null,
    @Json(name = "has_more") val hasMore: Boolean = false
)

/** Doc 14 mục 3.3: giờ server ở trường `server_time` (epoch ms), user chốt 2026-12-11. */
@JsonClass(generateAdapter = true)
data class SyncStatusResponse(@Json(name = "server_time") val serverTime: Long? = null)

interface SyncApi {
    @POST("sync/v1/push")
    suspend fun push(@Body body: SyncPushRequest): SyncPushResponse

    @GET("sync/v1/pull")
    suspend fun pull(
        @Query("table") table: String,
        @Query("after") after: String?,
        @Query("limit") limit: Int
    ): SyncPullResponse

    @GET("sync/v1/status")
    suspend fun status(): SyncStatusResponse

    companion object {
        const val PUSH_BATCH_SIZE = 100
        const val PULL_PAGE_SIZE = 200

        /** Dùng chung kết nối giữa các lần đồng bộ: app đang mở thì đồng bộ vài giây một lần. */
        private val baseClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(30, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build()
        }

        /**
         * Tạo client có token. Chỉ HTTPS (doc 14 mục 8.2); `requireHttps = false` chỉ dùng cho test với server giả.
         * Không gắn log BODY: nội dung lịch và token không được ra Logcat.
         */
        fun create(credentials: SyncCredentials, requireHttps: Boolean = true): SyncApi {
            require(!requireHttps || credentials.baseUrl.startsWith("https://")) { "Agent lịch phải dùng HTTPS" }
            val client = baseClient.newBuilder()
                .addInterceptor { chain ->
                    chain.proceed(
                        chain.request().newBuilder()
                            .header("Authorization", "Bearer ${credentials.token}")
                            .build()
                    )
                }
                .build()
            val baseUrl = if (credentials.baseUrl.endsWith("/")) credentials.baseUrl else credentials.baseUrl + "/"
            return Retrofit.Builder()
                .baseUrl(baseUrl)
                .client(client)
                .addConverterFactory(MoshiConverterFactory.create(Moshi.Builder().build()))
                .build()
                .create(SyncApi::class.java)
        }
    }
}
