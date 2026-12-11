package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import com.example.data.entities.AiConversationEntity
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val UPDATED_FORMAT = DateTimeFormatter.ofPattern("HH:mm dd/MM/yyyy")

/** Danh sách các cuộc chat AI đã lưu: mở lại, xoá, hoặc bắt đầu cuộc chat mới. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiConversationListSheet(
    conversations: List<AiConversationEntity>,
    currentId: String,
    enabled: Boolean,
    onNew: () -> Unit,
    onOpen: (String) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var pendingDelete by remember { mutableStateOf<AiConversationEntity?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Các cuộc chat", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Button(onClick = onNew, enabled = enabled, modifier = Modifier.testTag("btn_new_ai_chat")) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text("Cuộc chat mới", modifier = Modifier.padding(start = 4.dp))
                }
            }
            if (!enabled) {
                Text(
                    "AI đang trả lời, chờ xong rồi mới đổi cuộc chat được.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (conversations.isEmpty()) {
                Text(
                    "Chưa có cuộc chat nào được lưu.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            }
            LazyColumn(modifier = Modifier.padding(top = 8.dp, bottom = 24.dp)) {
                items(conversations, key = { it.id }) { conversation ->
                    val isCurrent = conversation.id == currentId
                    Surface(
                        color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp)
                            .clickable(enabled = enabled && !isCurrent) { onOpen(conversation.id) }
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(conversation.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    Instant.ofEpochMilli(conversation.updatedAt)
                                        .atZone(ZoneId.systemDefault()).format(UPDATED_FORMAT),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { pendingDelete = conversation }, enabled = enabled || !isCurrent) {
                                Icon(Icons.Default.Delete, contentDescription = "Xoá cuộc chat")
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { conversation ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Xoá cuộc chat?") },
            text = { Text("\"${conversation.title}\" và toàn bộ tin nhắn trong đó sẽ bị xoá khỏi máy.") },
            confirmButton = {
                TextButton(onClick = { onDelete(conversation.id); pendingDelete = null }) { Text("Xoá") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Huỷ") } }
        )
    }
}
