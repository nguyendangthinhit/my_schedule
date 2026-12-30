package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.models.Stay
import com.example.models.StayCalendar
import com.example.viewmodel.StayViewModel
import java.time.LocalDate

/** Danh sách các chặng nơi ở (mới nhất trước) và form thêm/sửa. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StayManagerSheet(
    stays: List<Stay>,
    activeDate: LocalDate,
    viewModel: StayViewModel,
    onDismiss: () -> Unit
) {
    // Chưa có chặng nào thì mở thẳng form thêm
    var showForm by remember { mutableStateOf(stays.isEmpty()) }
    var editing by remember { mutableStateOf<Stay?>(null) }
    var pendingDelete by remember { mutableStateOf<Stay?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            if (showForm) {
                StayEditForm(
                    editing = editing,
                    stays = stays,
                    activeDate = activeDate,
                    onSave = viewModel::save,
                    onClose = { showForm = false; editing = null }
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Nơi ở", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Button(onClick = { showForm = true }, modifier = Modifier.testTag("btn_add_stay")) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Text("Thêm nơi ở", modifier = Modifier.padding(start = 4.dp))
                    }
                }
                if (stays.isEmpty()) {
                    Text(
                        "Chưa có nơi ở nào.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
                LazyColumn(modifier = Modifier.padding(top = 8.dp)) {
                    items(stays.sortedByDescending { it.start }, key = { it.id }) { stay ->
                        StayRow(
                            stay = stay,
                            onEdit = { editing = stay; showForm = true },
                            onDelete = { pendingDelete = stay }
                        )
                    }
                }
            }
        }
    }

    pendingDelete?.let { stay ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Xoá nơi ở?") },
            text = { Text("\"${stay.placeName}\" (${StayCalendar.describeRange(stay)}) sẽ không còn trên lịch. Các sự kiện vẫn giữ nguyên.") },
            confirmButton = {
                TextButton(onClick = { viewModel.delete(stay.id); pendingDelete = null }) { Text("Xoá") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Huỷ") } }
        )
    }
}

@Composable
private fun StayRow(stay: Stay, onEdit: () -> Unit, onDelete: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClickLabel = "Sửa", onClick = onEdit).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(14.dp).background(stayColor(stay.colorHex), CircleShape))
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            Text(stay.placeName, fontWeight = FontWeight.Medium)
            Text(
                StayCalendar.describeRange(stay),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Default.Delete, contentDescription = "Xoá ${stay.placeName}")
        }
    }
}
