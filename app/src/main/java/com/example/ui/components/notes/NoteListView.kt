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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.CloudUpload
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.entities.NoteEntity
import com.example.models.NoteRules
import com.example.util.DateUtils
import com.example.viewmodel.NotesListState
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Danh sách ghi chú: ghim lên đầu, rồi sửa gần nhất trước. [state] null là chưa đọc xong. */
@Composable
fun NoteListView(
    state: NotesListState?,
    query: String,
    onSearch: (String) -> Unit,
    onFilter: (String?) -> Unit,
    onOpen: (NoteEntity) -> Unit,
    onOpenTrash: () -> Unit
) {
    var searching by rememberSaveable { mutableStateOf(query.isNotEmpty()) }
    fun stopSearching() { searching = false; onSearch("") }
    BackHandler(enabled = searching, onBack = ::stopSearching)

    Column(modifier = Modifier.fillMaxSize()) {
        if (searching) SearchField(query, onSearch, ::stopSearching)
        else Header(onSearch = { searching = true }, onOpenTrash = onOpenTrash)
        if (state == null) return@Column

        if (state.labels.isNotEmpty()) LabelFilters(state, onFilter)
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag("note_list"),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (state.pinned.isNotEmpty()) {
                section("GHIM", state.pinned, onOpen)
                if (state.others.isNotEmpty()) section("KHÁC", state.others, onOpen)
            } else {
                items(state.others, key = { it.id }) { NoteCard(it, onOpen) }
            }
            if (state.pinned.isEmpty() && state.others.isEmpty()) item {
                Text(
                    if (state.hasAnyNote) "Không có ghi chú nào khớp." else "Chưa có ghi chú nào. Bấm + để viết.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 24.dp)
                )
            }
        }
    }
}

@Composable
private fun Header(onSearch: () -> Unit, onOpenTrash: () -> Unit) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "Ghi chú", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onSearch, modifier = Modifier.testTag("btn_search_notes")) {
            Icon(Icons.Default.Search, contentDescription = "Tìm trong ghi chú")
        }
        IconButton(onClick = { menuOpen = true }, modifier = Modifier.testTag("btn_notes_menu")) {
            Icon(Icons.Default.MoreVert, contentDescription = "Thêm")
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(text = { Text("Thùng rác") }, onClick = { menuOpen = false; onOpenTrash() })
            }
        }
    }
}

@Composable
private fun SearchField(query: String, onSearch: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    OutlinedTextField(
        value = query, onValueChange = onSearch, singleLine = true,
        placeholder = { Text("Tìm trong ghi chú") },
        trailingIcon = {
            IconButton(onClick = onClose) { Icon(Icons.Default.Close, contentDescription = "Đóng tìm kiếm") }
        },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
            .focusRequester(focus).testTag("input_search_notes")
    )
}

@Composable
private fun LabelFilters(state: NotesListState, onFilter: (String?) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item { NoteLabelChip("Tất cả", selected = state.activeLabel == null, onClick = { onFilter(null) }) }
        items(state.labels, key = { it }) { label ->
            NoteLabelChip(label, selected = state.activeLabel == label, onClick = { onFilter(label) })
        }
    }
}

private fun LazyListScope.section(title: String, notes: List<NoteEntity>, onOpen: (NoteEntity) -> Unit) {
    item(key = "section_$title") {
        Text(
            title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
    items(notes, key = { it.id }) { NoteCard(it, onOpen) }
}

@Composable
private fun NoteCard(note: NoteEntity, onOpen: (NoteEntity) -> Unit) {
    val preview = remember(note.title, note.body) { NoteRules.preview(note) }
    Surface(
        onClick = { onOpen(note) }, shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth().testTag("note_card")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    NoteRules.headline(note), fontWeight = FontWeight.SemiBold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                )
                Text(
                    noteTime(note.updatedAt), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (preview.isNotEmpty()) Text(
                preview, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (note.label != null || note.dirty) Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
            ) {
                note.label?.let { NoteLabelTag(it, Modifier.weight(1f, fill = false)) }
                if (note.dirty) PendingSyncMark()
            }
        }
    }
}

@Composable
private fun PendingSyncMark() {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.CloudUpload, contentDescription = null, tint = color, modifier = Modifier.size(14.dp))
        Text("chờ đồng bộ", style = MaterialTheme.typography.labelSmall, color = color)
    }
}

private val TIME = DateTimeFormatter.ofPattern("HH:mm")
private val DAY = DateTimeFormatter.ofPattern("dd/MM")
private val DAY_AND_YEAR = DateTimeFormatter.ofPattern("dd/MM/yyyy")

/** Hôm nay thì hiện giờ, trong năm thì ngày và tháng, xa hơn thì thêm năm. */
internal fun noteTime(millis: Long, today: LocalDate = LocalDate.now(DateUtils.EVENT_ZONE)): String {
    val at = Instant.ofEpochMilli(millis).atZone(DateUtils.EVENT_ZONE)
    return when {
        at.toLocalDate() == today -> TIME.format(at)
        at.year == today.year -> DAY.format(at)
        else -> DAY_AND_YEAR.format(at)
    }
}
