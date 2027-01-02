package com.example.sync

import android.database.sqlite.SQLiteConstraintException
import android.util.Log
import androidx.room.withTransaction
import com.example.data.AppDatabase
import com.example.data.SampleDataSeeder
import com.example.data.entities.EventEntity
import com.example.data.entities.SyncRejectionEntity
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import retrofit2.HttpException
import java.io.IOException
import kotlin.coroutines.cancellation.CancellationException

/** Kết quả một lần đồng bộ; Worker dựa vào đây để quyết định thử lại hay không. */
sealed class SyncOutcome {
    data class Success(val stats: SyncStats) : SyncOutcome()
    /** Chưa quét QR, hoặc token đã bị từ chối (401): không đồng bộ, không báo lỗi, app vẫn chạy offline. */
    data class Skipped(val reason: String) : SyncOutcome()
    /** 401: dừng, không tự thử lại cho đến khi có token mới (doc 14 mục 3.4). */
    object AuthFailed : SyncOutcome()
    data class Failed(val retryable: Boolean, val message: String) : SyncOutcome()
}

data class SyncStats(
    var pushed: Int = 0,
    var rejected: Int = 0,
    var pulledApplied: Int = 0,
    var conflictsKeptLocal: Int = 0,
    var skippedRows: Int = 0,
    /** Lịch, danh mục hoặc mốc nhắc đã đổi: cần đặt lại chuông và làm mới widget. */
    var alarmsAffected: Boolean = false,
    /** Sự kiện lần đầu về máy này: mốc nhắc đã lỡ mà chưa tới giờ thì phải báo ngay. */
    val newEventIds: MutableSet<String> = mutableSetOf()
)

/**
 * Một lần đồng bộ (doc 14 mục 2, 4): đẩy hết các bảng rồi kéo hết các bảng. Chạy lại nhiều lần vẫn an toàn.
 * Log chỉ có số dòng, không có nội dung lịch hay token (doc 14 mục 8.2).
 */
class SyncEngine internal constructor(
    private val db: AppDatabase,
    private val credentials: SyncCredentialsStore,
    private val state: SyncStateStore,
    private val apiFactory: (SyncCredentials) -> SyncApi,
    private val onDataChanged: suspend (newEventIds: Set<String>) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis
) {
    /** Lịch trước, ghi chú sau: mỗi nhóm đẩy rồi kéo xong mới tới nhóm kế. */
    private val tableGroups = syncTables(db.syncDao(), NoteStaleResolver(db, clock)).groupBy { it.afterCalendar }.values

    suspend fun sync(): SyncOutcome = RUN_LOCK.withLock {
        val creds = credentials.load() ?: return SyncOutcome.Skipped("chưa kết nối")
        if (state.isAuthFailed()) return SyncOutcome.Skipped("token bị từ chối, cần quét lại QR")
        val stats = SyncStats()
        val outcome = try {
            val api = apiFactory(creds)
            db.syncDao().clearParentMissingRejections()
            for (tables in tableGroups) {
                // Lượt thứ hai cho dòng vừa sinh ra khi xử lý xung đột, để không phải chờ lần đồng bộ sau
                tables.forEach { if (push(api, it, stats)) push(api, it, stats) }
                tables.forEach { pull(api, it, stats) }
            }
            SyncOutcome.Success(stats)
        } catch (e: HttpException) {
            when (e.code()) {
                401 -> { state.setAuthFailed(true); SyncOutcome.AuthFailed }
                429, in 500..599 -> SyncOutcome.Failed(retryable = true, message = "HTTP ${e.code()}")
                else -> SyncOutcome.Failed(retryable = false, message = "HTTP ${e.code()}") // 400: lỗi code app
            }
        } catch (e: IOException) {
            SyncOutcome.Failed(retryable = true, message = "Mạng: ${e.javaClass.simpleName}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Dữ liệu server sai dạng, lỗi SQLite...: ghi nhận lỗi thay vì làm sập worker ở cùng chỗ mãi
            Log.w(TAG, "Đồng bộ lỗi: ${e.javaClass.simpleName}")
            SyncOutcome.Failed(retryable = false, message = "Lỗi: ${e.javaClass.simpleName}")
        } finally {
            // Kể cả khi bảng sau lỗi hoặc lần chạy bị huỷ: dòng đã vào Room và con trỏ đã qua nó, lần sau không kéo lại
            // nữa, nên không đặt chuông ngay bây giờ thì sự kiện đó không bao giờ kêu.
            if (stats.alarmsAffected) withContext(NonCancellable) { applyDataChange(stats.newEventIds) }
        }
        record(outcome)
        outcome
    }

    private suspend fun applyDataChange(newEventIds: Set<String>) = try {
        onDataChanged(newEventIds)
    } catch (e: Exception) {
        Log.w(TAG, "Không đặt lại được chuông/widget: ${e.javaClass.simpleName}")
    }

    /** Lưu thông tin kết nối mới (từ mã QR) và đặt lại trạng thái để đồng bộ chạy lại từ đầu. */
    suspend fun connect(newCredentials: SyncCredentials) = RUN_LOCK.withLock {
        markEverythingForPush()
        credentials.save(newCredentials)
        state.resetForNewConnection()
    }

    /**
     * Database phía server có thể đã làm mới, khi đó dòng "đã đẩy" chỉ còn trên máy này: gửi lại hết. Server đã có thì
     * trả `stale`, vô hại. Lịch mẫu cũ người dùng chưa động tới vẫn chỉ ở máy (AppDatabase.markSeedDataNotForSync).
     */
    private suspend fun markEverythingForPush() = db.withTransaction {
        val dao = db.syncDao()
        fun key(e: EventEntity) = listOf(e.title, e.startDate, e.startTime, e.endTime, e.boardId)
        val samples = SampleDataSeeder.getSampleEvents().map(::key).toSet()
        val localOnly = dao.cleanAppEvents().filter { key(it) in samples }.map { it.id }
        dao.markBoardsDirty()
        dao.markEventsDirtyExcept(localOnly)
        dao.markRemindersDirtyExcept(localOnly)
        dao.markCompletionsDirtyExcept(localOnly)
        dao.markStaysDirty()
        dao.markNotesDirty()
        dao.clearAllRejections()
    }

    /** Trả về true khi còn dòng phải đẩy thêm ngay (xem [SyncTable.resolveStale]). */
    private suspend fun <E : Any> push(api: SyncApi, table: SyncTable<E>, stats: SyncStats): Boolean {
        val dao = db.syncDao()
        var pushAgain = false
        table.pending().chunked(table.pushBatchSize).forEach { batch ->
            val sent = batch.associateBy(table.idOf)
            table.beforeSend(batch)
            val response = api.push(SyncPushRequest(table.name, batch.map(table.toRow)))
            for (result in response.results) {
                val row = sent[result.id] ?: continue
                val sentUpdatedAt = table.updatedAtOf(row)
                when (result.status) {
                    "applied" -> {
                        table.markClean(row)
                        dao.clearRejection(table.name, result.id)
                        stats.pushed++
                    }
                    "stale" -> {
                        // Bản server mới hơn: ghi đè Room (doc 14 mục 4.1), trừ khi người dùng đã sửa tiếp trong lúc
                        // gửi; khi đó so updated_at như lúc kéo về để không mất chỉnh sửa mới.
                        val current = table.findLocal(result.id)
                        val force = current != null && table.updatedAtOf(current) == sentUpdatedAt
                        val resolve = table.resolveStale
                        result.serverRow?.let {
                            if (resolve == null) applySafely(table, it, force, stats)
                            else if (resolveSafely(table.name, stats) { resolve(row, it) }) pushAgain = true
                        }
                    }
                    "rejected" -> {
                        dao.upsertRejection(SyncRejectionEntity(table.name, result.id, sentUpdatedAt, result.error, clock()))
                        stats.rejected++
                    }
                    else -> Log.w(TAG, "${table.name}: trạng thái lạ ${result.status}")
                }
            }
        }
        return pushAgain
    }

    /** Dòng server sai dữ liệu thì bỏ qua và đếm; bản trên máy còn nguyên, lần sau thử lại. */
    private suspend fun resolveSafely(tableName: String, stats: SyncStats, resolve: suspend () -> Boolean): Boolean = try {
        resolve()
    } catch (e: IllegalArgumentException) {
        stats.skippedRows++
        Log.w(TAG, "$tableName: bỏ qua dòng (INVALID)")
        false
    }

    private suspend fun <E : Any> pull(api: SyncApi, table: SyncTable<E>, stats: SyncStats) {
        var cursor = state.getCursor(table.name)
        while (true) {
            val page = api.pull(table.name, cursor, table.pullPageSize)
            var blockedByMissingParent = false
            db.withTransaction {
                for (row in page.rows) {
                    if (applySafely(table, row, force = false, stats) == ApplyResult.MISSING_PARENT) {
                        blockedByMissingParent = true
                        break
                    }
                }
            }
            // Dòng con tới trước dòng cha (agent ghi giữa hai lượt kéo): không đẩy con trỏ qua nó, lần sau kéo lại
            // trang này (ghi lại dòng đã có là vô hại). Chỉ lưu con trỏ sau khi trang đã vào Room (doc 14 mục 4.2).
            if (blockedByMissingParent) {
                Log.w(TAG, "${table.name}: dòng thiếu dòng cha, giữ con trỏ để kéo lại lần sau")
                break
            }
            val next = page.next
            if (next != null && next != cursor) state.setCursor(table.name, next)
            if (!page.hasMore || next == null || next == cursor) break
            cursor = next
        }
    }

    private enum class ApplyResult { APPLIED, UNCHANGED, MISSING_PARENT, INVALID }

    /** Ghi một dòng; dòng sai dữ liệu hoặc vi phạm ràng buộc SQLite bị bỏ qua và đếm, không làm hỏng cả lần đồng bộ. */
    private suspend fun <E : Any> applySafely(table: SyncTable<E>, row: SyncRow, force: Boolean, stats: SyncStats): ApplyResult {
        val result = try {
            apply(table, row, force, stats)
        } catch (e: IllegalArgumentException) {
            ApplyResult.INVALID
        } catch (e: SQLiteConstraintException) { // lỗi khác (đầy bộ nhớ...) phải dừng cả trang, không được mất dòng
            ApplyResult.INVALID
        }
        when (result) {
            ApplyResult.APPLIED -> {
                stats.pulledApplied++
                if (table.affectsAlarms) stats.alarmsAffected = true
            }
            ApplyResult.INVALID, ApplyResult.MISSING_PARENT -> {
                stats.skippedRows++
                Log.w(TAG, "${table.name}: bỏ qua dòng ($result)")
            }
            ApplyResult.UNCHANGED -> Unit
        }
        return result
    }

    /**
     * Ghi một dòng server vào Room theo luật doc 14 mục 4.2.
     * `force`: bản server chắc chắn thắng (kết quả `stale` khi đẩy, bản máy chưa sửa thêm).
     */
    private suspend fun <E : Any> apply(table: SyncTable<E>, row: SyncRow, force: Boolean, stats: SyncStats): ApplyResult {
        val id = row.str("id")
        val local = table.findLocal(id)
        val incoming = row.long("updated_at")
        if (local != null && !force) {
            val localUpdated = table.updatedAtOf(local)
            if (!table.isDirty(local) && incoming == localUpdated) return ApplyResult.UNCHANGED // bản app vừa đẩy
            if (table.isDirty(local) && (table.keepsDirtyRowsOnPull || incoming < localUpdated)) {
                Log.i(TAG, "${table.name}: xung đột, giữ bản trên máy, lần sau đẩy lên")
                stats.conflictsKeptLocal++
                return ApplyResult.UNCHANGED
            }
        }
        if (!table.parentExists(row)) return ApplyResult.MISSING_PARENT
        val entity = table.fromRow(row, local)
        table.upsert(entity)
        if (local == null && table.name == "events") stats.newEventIds += id
        table.afterApply(entity)
        db.syncDao().clearRejection(table.name, id) // bản server đã thay dòng từng bị từ chối
        return ApplyResult.APPLIED
    }

    private suspend fun record(outcome: SyncOutcome) {
        val (ok, message) = when (outcome) {
            is SyncOutcome.Success -> true to with(outcome.stats) {
                "đẩy $pushed, từ chối $rejected, kéo $pulledApplied, xung đột giữ máy $conflictsKeptLocal"
            }
            is SyncOutcome.Skipped -> return
            SyncOutcome.AuthFailed -> false to "token bị từ chối"
            is SyncOutcome.Failed -> false to outcome.message
        }
        state.recordRun(clock(), ok, message)
        Log.i(TAG, "Đồng bộ ${if (ok) "xong" else "lỗi"}: $message")
    }

    companion object {
        private const val TAG = "CalendarSync"
        /** Chỉ một lần đồng bộ chạy tại một thời điểm trong tiến trình (doc 14 mục 4.4). */
        private val RUN_LOCK = Mutex()
    }
}
