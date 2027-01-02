package com.example.ui.components.notes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.models.NoteRules

/** Chọn một nhãn đã có hoặc gõ nhãn mới; mỗi ghi chú một nhãn. [onPick] nhận null khi bỏ nhãn. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NoteLabelDialog(current: String?, labels: List<String>, onPick: (String?) -> Unit, onDismiss: () -> Unit) {
    var typed by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nhãn") },
        text = {
            Column(modifier = Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    labels.forEach { label ->
                        NoteLabelChip(label, selected = label == current, onClick = { onPick(label) })
                    }
                }
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = NoteRules.limit(it.replace('\n', ' '), NoteRules.MAX_LABEL) },
                    label = { Text("Nhãn mới") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("input_note_label")
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = typed.isNotBlank(), modifier = Modifier.testTag("btn_save_note_label"),
                onClick = { onPick(NoteRules.cleanLabel(typed, labels)) }
            ) { Text("Dùng nhãn mới") }
        },
        dismissButton = {
            if (current != null) TextButton(onClick = { onPick(null) }) { Text("Bỏ nhãn") }
            TextButton(onClick = onDismiss) { Text("Huỷ") }
        }
    )
}

@Composable
fun NoteLabelChip(text: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected, onClick = onClick,
        label = { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    )
}

@Composable
fun NoteLabelTag(label: String, modifier: Modifier = Modifier) {
    Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(6.dp), modifier = modifier) {
        Text(
            label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
