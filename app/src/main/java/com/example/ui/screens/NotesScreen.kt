package com.example.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.MyApplication
import com.example.ui.components.notes.NoteEditorView
import com.example.ui.components.notes.NoteListView
import com.example.ui.components.notes.NoteTrashView
import com.example.util.NoteAiWriter
import com.example.viewmodel.NotesMessage
import com.example.viewmodel.NotesViewModel
import com.example.viewmodel.NotesViewModelFactory
import kotlinx.coroutines.flow.collectLatest

/** Tab Ghi chú: danh sách, màn viết hoặc Thùng rác. [onWritingChange] để ẩn thanh dưới khi đang mở màn viết. */
@Composable
fun NotesScreen(
    onWritingChange: (Boolean) -> Unit = {},
    viewModel: NotesViewModel = with(LocalContext.current.applicationContext as MyApplication) {
        viewModel(factory = NotesViewModelFactory(noteRepository, saveScope, NoteAiWriter(this)))
    }
) {
    val list by viewModel.list.collectAsState()
    val query by viewModel.query.collectAsState()
    val trash by viewModel.trash.collectAsState()
    var showTrash by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val editor = viewModel.editor

    DisposableEffect(editor != null) {
        onWritingChange(editor != null)
        onDispose { onWritingChange(false) }
    }
    // App xuống nền hoặc sang tab khác: lưu ngay, không chờ hẹn giờ
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.editor?.saveNow() }
    LaunchedEffect(viewModel) {
        viewModel.messages.collectLatest { message ->
            when (message) {
                is NotesMessage.Info -> snackbar.showSnackbar(message.text, duration = SnackbarDuration.Long)
                is NotesMessage.Trashed -> {
                    val result = snackbar.showSnackbar("Đã xoá", actionLabel = "Hoàn tác", duration = SnackbarDuration.Long)
                    if (result == SnackbarResult.ActionPerformed) viewModel.undoTrash(message.note)
                }
            }
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            if (editor == null && !showTrash) FloatingActionButton(
                onClick = viewModel::openNew, modifier = Modifier.testTag("btn_add_note"),
                containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary
            ) { Icon(Icons.Default.Add, contentDescription = "Ghi chú mới") }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when {
                editor != null -> NoteEditorView(
                    editor, labels = list?.labels.orEmpty(),
                    onClose = viewModel::closeEditor, onDelete = viewModel::deleteOpenNote
                )
                showTrash -> NoteTrashView(
                    trash, onRestore = viewModel::restore, onDeleteForever = viewModel::deleteForever,
                    onClose = { showTrash = false }
                )
                else -> NoteListView(
                    list, query, onSearch = viewModel::search, onFilter = viewModel::filterBy,
                    onOpen = viewModel::open, onOpenTrash = { showTrash = true }
                )
            }
        }
    }
}
