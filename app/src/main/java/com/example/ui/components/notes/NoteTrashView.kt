package com.example.ui.components.notes

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.entities.NoteEntity
import com.example.models.NoteRules

/** Thùng rác: khôi phục, hoặc xoá hẳn sau khi hỏi lại. Không tự dọn theo thời gian. */
@Composable
fun NoteTrashView(
    notes: List<NoteEntity>,
    onRestore: (String) -> Unit,
    onDeleteForever: (String) -> Unit,
    onClose: () -> Unit
) {
    var confirming by remember { mutableStateOf<NoteEntity?>(null) }
    BackHandler(onBack = onClose)

    Column(modifier = Modifier.fillMaxSize()) {
        Row(modifier = Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Quay lại danh sách")
            }
            Text("Thùng rác", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (notes.isEmpty()) item {
                Text(
                    "Thùng rác trống.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 24.dp)
                )
            }
            items(notes, key = { it.id }) { note ->
                TrashCard(note, onRestore = { onRestore(note.id) }, onDeleteForever = { confirming = note })
            }
        }
    }

    confirming?.let { note ->
        AlertDialog(
            onDismissRequest = { confirming = null },
            title = { Text("Xoá hẳn ghi chú?") },
            text = {
                Text(
                    "\"${NoteRules.limit(NoteRules.headline(note), 80)}\" sẽ mất ở cả điện thoại và web, không khôi phục lại được."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { onDeleteForever(note.id); confirming = null },
                    modifier = Modifier.testTag("btn_confirm_delete_forever")
                ) { Text("Xoá hẳn", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirming = null }) { Text("Huỷ") } }
        )
    }
}

@Composable
private fun TrashCard(note: NoteEntity, onRestore: () -> Unit, onDeleteForever: () -> Unit) {
    val preview = remember(note.title, note.body) { NoteRules.preview(note) }
    Surface(
        shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth().testTag("trash_card")
    ) {
        Column(modifier = Modifier.padding(start = 12.dp, top = 12.dp, end = 12.dp)) {
            Text(NoteRules.headline(note), fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (preview.isNotEmpty()) Text(
                preview, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onDeleteForever) { Text("Xoá hẳn", color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = onRestore) { Text("Khôi phục") }
            }
        }
    }
}
