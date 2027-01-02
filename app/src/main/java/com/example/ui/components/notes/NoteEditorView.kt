package com.example.ui.components.notes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.example.models.NoteRules
import com.example.viewmodel.NoteEditor
import com.example.viewmodel.NoteSaveStatus

/** Màn viết một ghi chú. Chữ luôn là chữ thường trong ô nhập, không bao giờ được hiểu thành HTML hay lệnh. */
@Composable
fun NoteEditorView(editor: NoteEditor, labels: List<String>, onClose: () -> Unit, onDelete: () -> Unit) {
    val draft = editor.draft
    var choosingLabel by remember { mutableStateOf(false) }
    val bodyFocus = remember { FocusRequester() }
    LaunchedEffect(editor) { if (editor.isNew) bodyFocus.requestFocus() }
    BackHandler(onBack = onClose)

    Column(modifier = Modifier.fillMaxSize().imePadding()) {
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
            IconButton(onClick = onClose, modifier = Modifier.testTag("btn_note_back")) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Quay lại danh sách")
            }
            Spacer(modifier = Modifier.weight(1f))
            if (editor.canSwapBack) IconButton(onClick = editor::swapBack, modifier = Modifier.testTag("btn_note_swap_back")) {
                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = "Đổi lại bản trước khi AI viết")
            }
            AiButton(working = editor.aiWorking, onClick = editor::rewriteWithAi)
            IconButton(onClick = editor::togglePin, modifier = Modifier.testTag("btn_note_pin")) {
                Icon(
                    if (draft.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                    contentDescription = if (draft.isPinned) "Bỏ ghim" else "Ghim",
                    tint = if (draft.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { choosingLabel = true }, modifier = Modifier.testTag("btn_note_label")) {
                Icon(Icons.AutoMirrored.Outlined.Label, contentDescription = "Chọn nhãn")
            }
            IconButton(onClick = onDelete, modifier = Modifier.testTag("btn_note_delete")) {
                Icon(Icons.Outlined.Delete, contentDescription = "Xoá ghi chú")
            }
        }
        PlainField(
            draft.title, editor::onTitleChange, "Tiêu đề", Modifier.fillMaxWidth().testTag("note_title"),
            titleStyle = true, readOnly = editor.aiWorking
        )
        draft.label?.let { NoteLabelTag(it, Modifier.padding(start = 16.dp, bottom = 8.dp)) }
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outline)
        PlainField(
            draft.body, editor::onBodyChange, "Viết gì đó…",
            Modifier.fillMaxWidth().weight(1f).focusRequester(bodyFocus).testTag("note_body"),
            readOnly = editor.aiWorking
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            val small = MaterialTheme.typography.bodySmall
            Text(
                text = if (editor.aiWorking) "AI đang viết lại…" else statusText(editor.status), style = small, modifier = Modifier.testTag("note_status"),
                color = if (editor.status == NoteSaveStatus.FAILED) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            val length = remember(draft.body) { NoteRules.length(draft.body) }
            Text("%,d / 20.000".format(java.util.Locale.GERMANY, length), style = small, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    if (choosingLabel) {
        NoteLabelDialog(
            current = draft.label, labels = labels,
            onPick = { editor.setLabel(it); choosingLabel = false },
            onDismiss = { choosingLabel = false }
        )
    }
}

/** Một lần bấm là AI tự tổng hợp và viết lại nội dung ghi chú đang mở. */
@Composable
private fun AiButton(working: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = !working, modifier = Modifier.testTag("btn_note_ai")) {
        if (working) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
        else Icon(Icons.Filled.AutoAwesome, contentDescription = "Tổng hợp và viết lại bằng", modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text("AI", fontWeight = FontWeight.Bold)
    }
}

private fun statusText(status: NoteSaveStatus) = when (status) {
    NoteSaveStatus.EMPTY -> "Ghi chú trống, chưa lưu"
    NoteSaveStatus.UNSAVED -> "Đang lưu…"
    NoteSaveStatus.SAVED -> "Đã lưu trên máy"
    NoteSaveStatus.FAILED -> "Chưa lưu được, đang thử lại"
}

@Composable
private fun PlainField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier,
    titleStyle: Boolean = false,
    readOnly: Boolean = false
) {
    val style = if (titleStyle) MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
    else MaterialTheme.typography.bodyLarge
    TextField(
        value = value, onValueChange = onChange, modifier = modifier, textStyle = style, readOnly = readOnly,
        placeholder = { Text(placeholder, style = style) },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent
        )
    )
}
