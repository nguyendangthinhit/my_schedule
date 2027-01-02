package com.example.viewmodel

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.NoteRepository
import com.example.data.entities.NoteEntity
import com.example.models.NoteRules
import com.example.util.NoteAi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class NotesListState(
    val pinned: List<NoteEntity>,
    val others: List<NoteEntity>,
    val labels: List<String>,
    /** Nhãn đang lọc; null là "Tất cả". */
    val activeLabel: String?,
    val hasAnyNote: Boolean
)

sealed interface NotesMessage {
    data class Info(val text: String) : NotesMessage
    data class Trashed(val note: NoteEntity) : NotesMessage
}

/** Màn Ghi chú: danh sách, tìm, lọc nhãn, Thùng rác và ghi chú đang mở ([editor]). */
class NotesViewModel(
    private val repository: NoteRepository,
    private val saveScope: CoroutineScope,
    private val ai: NoteAi? = null
) : ViewModel() {
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()
    private val labelFilter = MutableStateFlow<String?>(null)

    /** Chữ để tìm chỉ tính lại khi ghi chú đổi, không tính lại theo từng chữ gõ vào ô tìm. */
    private val searchable = repository.notes.map { notes -> notes.map { it to NoteRules.searchText(it) } }

    /** Null khi chưa đọc xong Room. */
    val list: StateFlow<NotesListState?> = combine(searchable, _query, labelFilter) { notes, query, wanted ->
        val labels = NoteRules.labelsOf(notes.map { it.first })
        // Nhãn đang lọc không còn ghi chú nào thì quay về "Tất cả"
        val key = wanted?.let(NoteRules::labelKey)
        val active = labels.firstOrNull { NoteRules.labelKey(it) == key }
        val search = NoteRules.searchKey(query)
        val shown = notes
            .filter { (note, text) -> (active == null || note.label?.let(NoteRules::labelKey) == key) && search in text }
            .map { it.first }
        val (pinned, others) = shown.partition { it.isPinned }
        NotesListState(pinned, others, labels, active, notes.isNotEmpty())
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val trash: StateFlow<List<NoteEntity>> = repository.trash
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    var editor by mutableStateOf<NoteEditor?>(null)
        private set

    private val _messages = Channel<NotesMessage>(Channel.BUFFERED)
    val messages: Flow<NotesMessage> = _messages.receiveAsFlow()

    fun search(text: String) { _query.value = text }
    fun filterBy(label: String?) { labelFilter.value = label }

    fun openNew() = open(null)

    fun open(note: NoteEntity?) {
        if (editor != null) return
        editor = NoteEditor(
            repository, saveScope, note, ai = ai,
            onNotice = { _messages.trySend(NotesMessage.Info(it)) },
            onGone = { gone ->
                if (editor === gone) closeEditor()
                _messages.trySend(NotesMessage.Info("Ghi chú này vừa bị xoá ở nơi khác."))
            }
        )
    }

    fun closeEditor() {
        editor?.close(::announceTrashed)
        editor = null
    }

    fun deleteOpenNote() {
        editor?.delete(::announceTrashed)
        editor = null
    }

    private fun announceTrashed(note: NoteEntity) { _messages.trySend(NotesMessage.Trashed(note)) }

    fun undoTrash(trashed: NoteEntity) = restore(trashed.id, trashed.updatedAt)

    fun restore(noteId: String, trashedVersion: Long? = null) = write {
        // Không còn trong Thùng rác: nơi khác vừa sửa nên đồng bộ đã đưa nó trở lại, hoặc nơi khác vừa xoá hẳn
        if (!repository.restore(noteId, trashedVersion)) {
            _messages.trySend(NotesMessage.Info("Ghi chú này vừa đổi ở nơi khác, hãy xem lại trong danh sách."))
        }
    }

    fun deleteForever(noteId: String) = write { repository.deleteForever(noteId) }

    private fun write(action: suspend () -> Unit) {
        saveScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Notes", "Ghi lỗi: ${e.javaClass.simpleName}")
                _messages.trySend(NotesMessage.Info("Chưa làm được, bạn thử lại nhé."))
            }
        }
    }

    override fun onCleared() = closeEditor()
}

class NotesViewModelFactory(
    private val repository: NoteRepository,
    private val saveScope: CoroutineScope,
    private val ai: NoteAi
) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        if (modelClass.isAssignableFrom(NotesViewModel::class.java)) {
            @Suppress("UNCHECKED_CAST")
            return NotesViewModel(repository, saveScope, ai) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class")
    }
}
