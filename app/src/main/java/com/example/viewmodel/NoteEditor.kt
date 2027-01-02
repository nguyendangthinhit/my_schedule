package com.example.viewmodel

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.data.NoteRepository
import com.example.data.NoteSaveResult
import com.example.data.entities.NoteEntity
import com.example.models.NoteDraft
import com.example.models.NoteRules
import com.example.models.toDraft
import com.example.util.NoteAi
import com.example.util.NoteAiResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID

enum class NoteSaveStatus { EMPTY, UNSAVED, SAVED, FAILED }

/**
 * Một ghi chú đang mở để viết: tự lưu vào Room, và theo kịp khi đồng bộ thay dòng đó trong lúc đang gõ.
 * Mọi hàm chạy trên luồng chính. [scope] phải sống lâu hơn màn hình để lần lưu cuối chạy xong.
 */
class NoteEditor(
    private val repository: NoteRepository,
    private val scope: CoroutineScope,
    opened: NoteEntity?,
    private val onNotice: (String) -> Unit,
    private val onGone: (NoteEditor) -> Unit,
    private val ai: NoteAi? = null,
    private val clock: () -> Long = System::currentTimeMillis
) {
    val isNew = opened == null
    private val id = MutableStateFlow(opened?.id ?: UUID.randomUUID().toString())
    /** Dòng Room mà chữ đang hiện dựa vào; null khi ghi chú mới chưa lưu lần nào. */
    private var baseline: NoteEntity? = opened

    var draft by mutableStateOf(opened?.toDraft() ?: NoteDraft())
        private set
    var status by mutableStateOf(if (opened == null) NoteSaveStatus.EMPTY else NoteSaveStatus.SAVED)
        private set

    var aiWorking by mutableStateOf(false)
        private set
    /** Nội dung trước khi AI viết lại, để đổi lại được cho tới khi rời màn viết. */
    private var otherBody by mutableStateOf<String?>(null)
    val canSwapBack: Boolean get() = otherBody != null && !aiWorking
    private var aiJob: Job? = null

    private val saving = Mutex()
    private var timer: Job? = null
    private var unsavedSince: Long? = null
    private var closed = false

    @OptIn(ExperimentalCoroutinesApi::class)
    private val watcher = scope.launch {
        id.flatMapLatest(repository::observe).filterNotNull().collect { row ->
            val seen = baseline
            if (seen != null && row.updatedAt != seen.updatedAt) save()
        }
    }

    fun onTitleChange(text: String) {
        val title = text.replace('\n', ' ')
        if (fits(title, draft.title, NoteRules.MAX_TITLE, "Tiêu đề tối đa 200 ký tự")) edit(draft.copy(title = title))
    }

    fun onBodyChange(text: String) {
        if (fits(text, draft.body, NoteRules.MAX_BODY, "Một ghi chú tối đa 20.000 ký tự")) edit(draft.copy(body = text))
    }

    /** Quá dài thì không nhận phần vừa thêm, thay vì cắt đuôi: chèn vào giữa mà cắt đuôi là mất chữ đã viết. */
    private fun fits(new: String, old: String, max: Int, limit: String): Boolean {
        if (new.length <= max || NoteRules.length(new) <= maxOf(max, NoteRules.length(old))) return true
        onNotice("$limit, phần vừa thêm chưa được ghi.")
        return false
    }

    /** Nhãn và ghim lưu ngay, không chờ như khi gõ chữ. */
    fun setLabel(label: String?) {
        edit(draft.copy(label = label))
        saveNow()
    }

    fun togglePin() {
        edit(draft.copy(isPinned = !draft.isPinned))
        saveNow()
    }

    /** AI tổng hợp và viết lại nội dung ngay trong ô viết. Lỗi thì chữ của người dùng giữ nguyên. */
    fun rewriteWithAi() {
        val writer = ai ?: return
        if (closed || aiWorking) return
        val asked = draft
        if (asked.body.isBlank()) return onNotice("Bạn viết nội dung trước rồi bấm AI.")
        aiWorking = true
        aiJob = scope.launch {
            try {
                when (val result = writer.rewrite(asked.title, asked.body)) {
                    is NoteAiResult.Failed -> onNotice(result.reason)
                    is NoteAiResult.Written -> when {
                        draft.body != asked.body -> onNotice("Ghi chú vừa đổi trong lúc AI viết, bạn bấm AI lại nhé.")
                        NoteRules.length(result.body) > NoteRules.MAX_BODY -> onNotice("Bản AI viết dài quá 20.000 ký tự nên không dùng được.")
                        else -> replaceBody(result.body)
                    }
                }
            } finally {
                aiWorking = false
            }
        }
    }

    /** Đổi qua lại giữa bản trước và bản AI viết, không mất bản nào. */
    fun swapBack() {
        if (canSwapBack) otherBody?.let(::replaceBody)
    }

    private fun replaceBody(body: String) {
        otherBody = draft.body
        edit(draft.copy(body = body))
        saveNow()
    }

    private fun edit(new: NoteDraft) {
        if (closed || new == draft) return
        draft = new
        status = if (new.isBlank) NoteSaveStatus.EMPTY else NoteSaveStatus.UNSAVED
        // Ngừng gõ 1 giây thì lưu; gõ liên tục thì 10 giây một lần
        val since = unsavedSince ?: clock().also { unsavedSince = it }
        saveAfter(minOf(IDLE_MS, since + MAX_UNSAVED_MS - clock()))
    }

    private fun saveAfter(waitMs: Long) {
        timer?.cancel()
        timer = scope.launch {
            delay(waitMs)
            saveNow() // việc riêng: gõ tiếp chỉ huỷ hẹn giờ, không huỷ lần ghi đang chạy
        }
    }

    fun saveNow(): Job = scope.launch { save() }

    /** Trả về false khi ghi lỗi. Mỗi lúc chỉ một lần lưu, lần sau dựa vào kết quả của lần trước. */
    private suspend fun save(): Boolean = saving.withLock {
        val sent = draft
        unsavedSince = null
        try {
            apply(repository.save(id.value, baseline, sent), sent)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Notes", "Lưu ghi chú lỗi: ${e.javaClass.simpleName}") // không ghi nội dung ra log
            status = NoteSaveStatus.FAILED
            if (!closed) saveAfter(RETRY_MS)
            false
        }
    }

    private fun apply(result: NoteSaveResult, sent: NoteDraft) {
        when (result) {
            NoteSaveResult.Unchanged -> Unit
            NoteSaveResult.DeletedElsewhere -> if (!closed) onGone(this)
            is NoteSaveResult.Saved -> {
                baseline = result.note
                draft = draft.rebase(from = sent, onto = result.note.toDraft())
                id.value = result.note.id
                if (result.movedToCopy) onNotice("Nơi khác vừa sửa ghi chú này. Phần bạn viết được giữ ở bản trùng đang mở.")
            }
        }
        status = when {
            draft.isBlank -> NoteSaveStatus.EMPTY
            draft == baseline?.toDraft() -> NoteSaveStatus.SAVED
            else -> NoteSaveStatus.UNSAVED
        }
    }

    /**
     * Rời màn viết: lưu nốt. Chữ bị xoá sạch thì không ghi bản rỗng mà đưa bản đã lưu gần nhất vào Thùng rác.
     * [onTrashed] nhận ghi chú vừa vào Thùng rác để cho hoàn tác.
     */
    fun close(onTrashed: (NoteEntity) -> Unit = {}) = finish { saved -> if (saved && draft.isBlank) trash(onTrashed) }

    /** Xoá: chữ vừa gõ cũng được lưu trước, để khôi phục lại được đủ. */
    fun delete(onTrashed: (NoteEntity) -> Unit) = finish { trash(onTrashed) }

    private fun finish(last: suspend (saved: Boolean) -> Unit) {
        if (closed) return
        closed = true
        aiJob?.cancel()
        timer?.cancel()
        scope.launch {
            var saved = save()
            repeat(2) { if (!saved) { delay(RETRY_MS); saved = save() } }
            if (!saved) onNotice("Chưa lưu được phần vừa viết. Hãy kiểm tra bộ nhớ máy.")
            try {
                last(saved)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Notes", "Đóng ghi chú lỗi: ${e.javaClass.simpleName}")
            }
            watcher.cancel()
        }
    }

    private suspend fun trash(onTrashed: (NoteEntity) -> Unit) {
        val stored = baseline ?: return // ghi chú mới chưa lưu lần nào
        repository.moveToTrash(stored.id)?.let(onTrashed)
    }

    companion object {
        const val IDLE_MS = 1_000L
        const val MAX_UNSAVED_MS = 10_000L
        const val RETRY_MS = 5_000L
    }
}
