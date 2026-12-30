package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Place
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.models.Stay
import com.example.models.StayCalendar
import com.example.models.StaySegment

/** Màu lưu dạng chữ; giá trị hỏng thì dùng xám thay vì làm sập màn lịch. */
fun stayColor(colorHex: String): Color = try {
    Color(android.graphics.Color.parseColor(colorHex))
} catch (_: IllegalArgumentException) {
    Color.Gray
}

/** Độ đậm của nền nơi ở: đủ thấy nhưng số ngày vẫn đọc được ở cả hai giao diện sáng, tối. */
const val STAY_TINT_ALPHA = 0.20f

/** Tô nền ô ngày: trái là 0 giờ, phải là 24 giờ, nên các ngày liền nhau nối thành một dải. */
fun Modifier.stayDayTint(segments: List<StaySegment>, alpha: Float): Modifier =
    if (segments.isEmpty()) this else drawBehind {
        segments.forEach { s ->
            val left = size.width * s.startHour / 24f
            val right = size.width * s.endHour / 24f
            drawRect(stayColor(s.stay.colorHex), Offset(left, 0f), Size(right - left, size.height), alpha)
        }
    }

/** Tô nền cột giờ của lịch tuần/ngày; đỉnh cột là [startHour]. */
fun Modifier.stayTimelineTint(
    segments: List<StaySegment>,
    alpha: Float,
    hourHeight: Dp,
    startHour: Int,
    endHour: Int
): Modifier = if (segments.isEmpty()) this else drawBehind {
    segments.forEach { s ->
        val from = s.startHour.coerceAtLeast(startHour.toFloat())
        val to = s.endHour.coerceAtMost(endHour.toFloat())
        if (to > from) {
            val hourPx = hourHeight.toPx()
            drawRect(
                color = stayColor(s.stay.colorHex),
                topLeft = Offset(0f, (from - startHour) * hourPx),
                size = Size(size.width, (to - from) * hourPx),
                alpha = alpha
            )
        }
    }
}

/** Dòng "đang ở đâu" của một ngày. */
@Composable
fun StayDayLabel(segments: List<StaySegment>, modifier: Modifier = Modifier) {
    if (segments.isEmpty()) return
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            Icons.Default.Place,
            contentDescription = "Nơi ở",
            tint = stayColor(segments.first().stay.colorHex),
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = StayCalendar.describeDay(segments),
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(start = 6.dp)
        )
    }
}

/** Chú thích màu của các nơi trong khoảng đang xem, bấm vào để thêm hoặc sửa. */
@Composable
fun StayLegendBar(visibleStays: List<Stay>, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClickLabel = "Quản lý nơi ở", onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 6.dp)
            .testTag("btn_manage_stays"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Default.Place,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(16.dp)
        )
        if (visibleStays.isEmpty()) {
            Text(
                text = "Thêm nơi ở để tô màu lịch",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(start = 6.dp)
            )
        } else {
            Row(
                modifier = Modifier.weight(1f).padding(start = 6.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                visibleStays.distinctBy { it.placeName.trim().lowercase() }.forEach { stay ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(stayColor(stay.colorHex), CircleShape))
                        Text(
                            text = stay.placeName,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                }
            }
        }
        Icon(
            Icons.Default.Edit,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp).size(14.dp)
        )
    }
}
