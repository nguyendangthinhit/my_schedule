package com.example.ui.components

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.models.STAY_COLORS
import com.example.models.Stay
import com.example.models.StayCalendar
import com.example.util.DateUtils
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter

private val DATE_FORMAT = DateTimeFormatter.ofPattern("dd/MM/yyyy")
private val TIME_FORMAT = DateTimeFormatter.ofPattern("HH:mm")

/** Form thêm/sửa một chặng. Giờ để trống nghĩa là từ đầu ngày / đến hết ngày. */
@Composable
fun StayEditForm(
    editing: Stay?,
    stays: List<Stay>,
    activeDate: LocalDate,
    onSave: (String?, String, LocalDateTime, LocalDateTime, String, (String?) -> Unit) -> Unit,
    onClose: () -> Unit
) {
    // Thêm mới đúng ngày rời nơi cũ thì nối tiếp luôn từ giờ rời đi
    val initialStart = remember {
        editing?.start
            ?: stays.map { it.end }.firstOrNull { it.toLocalDate() == activeDate && it.toLocalTime() != LocalTime.MIDNIGHT }
            ?: activeDate.atStartOfDay()
    }
    val initialEnd = remember { editing?.end ?: initialStart.toLocalDate().plusDays(1).atStartOfDay() }
    val endsAtMidnight = initialEnd.toLocalTime() == LocalTime.MIDNIGHT

    var place by remember { mutableStateOf(editing?.placeName ?: "") }
    var pickedColor by remember { mutableStateOf<String?>(null) } // null: màu đi theo tên nơi
    val color = pickedColor ?: StayCalendar.suggestedColor(place, editing, stays)
    var startDate by remember { mutableStateOf(initialStart.toLocalDate()) }
    var startTime by remember { mutableStateOf(initialStart.toLocalTime().takeIf { it != LocalTime.MIDNIGHT }) }
    var endDate by remember { mutableStateOf(if (endsAtMidnight) initialEnd.toLocalDate().minusDays(1) else initialEnd.toLocalDate()) }
    var endTime by remember { mutableStateOf(initialEnd.toLocalTime().takeIf { !endsAtMidnight }) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }

    fun changePlace(name: String) {
        place = name
        error = null
    }

    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            if (editing == null) "Thêm nơi ở" else "Sửa nơi ở",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        OutlinedTextField(
            value = place,
            onValueChange = ::changePlace,
            label = { Text("Bạn ở đâu? (Quê, Đà Nẵng...)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("input_stay_place")
        )
        val knownPlaces = stays.map { it.placeName }.distinctBy { it.trim().lowercase() }
        if (knownPlaces.isNotEmpty()) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                knownPlaces.forEach { name -> SuggestionChip(onClick = { changePlace(name); pickedColor = null }, label = { Text(name) }) }
            }
        }
        DateTimeRow(
            label = "Từ", date = startDate, time = startTime, emptyTimeText = "Đầu ngày",
            onDate = { startDate = it; if (endDate < it) endDate = it; error = null },
            onTime = { startTime = it; error = null }
        )
        DateTimeRow(
            label = "Đến", date = endDate, time = endTime, emptyTimeText = "Hết ngày",
            onDate = { endDate = it; error = null },
            onTime = { endTime = it; error = null }
        )
        ColorRow(selected = color, onSelect = { pickedColor = it })
        error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onClose) { Text("Huỷ") }
            Button(
                enabled = !saving,
                modifier = Modifier.padding(start = 8.dp).testTag("btn_save_stay"),
                onClick = {
                    saving = true
                    val start = startDate.atTime(startTime ?: LocalTime.MIDNIGHT)
                    val end = endTime?.let { endDate.atTime(it) } ?: endDate.plusDays(1).atStartOfDay()
                    onSave(editing?.id, place, start, end, color) { problem ->
                        saving = false
                        error = problem
                        if (problem == null) onClose()
                    }
                }
            ) { Text("Lưu") }
        }
    }
}

@Composable
private fun DateTimeRow(
    label: String,
    date: LocalDate,
    time: LocalTime?,
    emptyTimeText: String,
    onDate: (LocalDate) -> Unit,
    onTime: (LocalTime?) -> Unit
) {
    val context = LocalContext.current
    Column {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                DatePickerDialog(
                    context, { _, y, m, d -> onDate(LocalDate.of(y, m + 1, d)) },
                    date.year, date.monthValue - 1, date.dayOfMonth
                ).show()
            }) { Text("${DateUtils.getVietnameseDayOfWeek(date.dayOfWeek, short = true)}, ${date.format(DATE_FORMAT)}") }
            OutlinedButton(onClick = {
                val initial = time ?: LocalTime.of(9, 0)
                TimePickerDialog(context, { _, h, min -> onTime(LocalTime.of(h, min)) }, initial.hour, initial.minute, true).show()
            }) { Text(time?.format(TIME_FORMAT) ?: emptyTimeText) }
            if (time != null) TextButton(onClick = { onTime(null) }) { Text(emptyTimeText) }
        }
    }
}

@Composable
private fun ColorRow(selected: String, onSelect: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        STAY_COLORS.forEachIndexed { index, hex ->
            val isSelected = hex.equals(selected, ignoreCase = true)
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .clickable { onSelect(hex) }
                    .semantics { contentDescription = "Màu ${index + 1}${if (isSelected) ", đang chọn" else ""}" }
                    .border(2.dp, if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent, CircleShape)
                    .padding(5.dp)
                    .background(stayColor(hex), CircleShape)
            )
        }
    }
}
