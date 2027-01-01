package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.models.MeetingSlot
import com.example.models.SlotProposal
import com.example.models.reminderOffsetText
import com.example.ui.theme.greenBadgeTextColor
import com.example.ui.theme.isDarkSurface
import com.example.util.SlotFinder

/** Thẻ các khung giờ trống app tìm được: chọn MỘT giờ rồi thêm vào lịch. */
@Composable
fun SlotChoiceCard(
    proposal: SlotProposal,
    onSelect: (MeetingSlot) -> Unit,
    onReminderChange: (Boolean) -> Unit,
    onAdd: () -> Unit
) {
    val added = proposal.added
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        modifier = Modifier.fillMaxWidth().testTag("card_slot_choice")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = proposal.request.title,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = listOf(
                    proposal.whereText,
                    SlotFinder.durationText(proposal.request.durationMinutes.toLong()),
                    if (proposal.isOpen) "chọn 1 giờ" else ""
                ).filter { it.isNotBlank() }.joinToString(" • "),
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))

            Column(modifier = Modifier.selectableGroup()) {
                proposal.options.forEachIndexed { index, slot ->
                    SlotRow(
                        slot = slot,
                        isBest = proposal.options.size > 1 && slot == proposal.best,
                        isSelected = slot == (added ?: proposal.selected),
                        enabled = proposal.isOpen,
                        onSelect = { onSelect(slot) },
                        modifier = Modifier.testTag("slot_option_$index")
                    )
                }
            }

            proposal.notice?.let {
                Text(
                    text = it,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 4.dp).testTag("slot_notice")
                )
            }
            Spacer(modifier = Modifier.height(8.dp))

            if (added != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = greenBadgeTextColor(),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Đã thêm vào lịch: ${added.label}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = greenBadgeTextColor()
                    )
                }
            } else if (proposal.replaced) {
                Text(
                    text = "Đã có gợi ý mới hơn bên dưới",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(value = proposal.hasReminder, role = Role.Checkbox, onValueChange = onReminderChange)
                        .padding(vertical = 6.dp)
                        .testTag("slot_reminder")
                ) {
                    Checkbox(checked = proposal.hasReminder, onCheckedChange = null, modifier = Modifier.padding(end = 8.dp))
                    Text("Nhắc trước ${reminderOffsetText(proposal.reminderOffsetMins)}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                }
                Button(
                    onClick = onAdd,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth().testTag("btn_add_slot")
                ) {
                    Text("Thêm ${proposal.selected.label}", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SlotRow(
    slot: MeetingSlot,
    isBest: Boolean,
    isSelected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        verticalAlignment = Alignment.Top,
        modifier = modifier
            .fillMaxWidth()
            .selectable(selected = isSelected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .padding(vertical = 6.dp)
    ) {
        RadioButton(
            selected = isSelected,
            onClick = null,
            enabled = enabled,
            modifier = Modifier.padding(top = 2.dp, end = 8.dp)
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = slot.label,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (isBest) {
                Text(
                    text = "Phù hợp nhất",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            slot.reasons.forEach {
                Text(text = it, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            slot.warnings.forEach {
                Text(
                    text = "⚠ $it",
                    fontSize = 12.sp,
                    color = if (isDarkSurface()) Color(0xFFFBBF24) else Color(0xFFB45309)
                )
            }
        }
    }
}
