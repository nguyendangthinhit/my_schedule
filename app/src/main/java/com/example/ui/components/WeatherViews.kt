package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.example.models.DayWeather
import com.example.models.WeatherPart
import com.example.models.WeatherSky
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val UPDATED_AT = DateTimeFormatter.ofPattern("HH:mm dd/MM")
private const val FORECAST_DAYS_AHEAD = 6L

/** Giờ hiện tại, đổi khi quay lại app và khi sang giờ mới, để các buổi đã qua tự biến mất. */
@Composable
private fun rememberNow(): LocalDateTime {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                now = LocalDateTime.now()
                delay(Duration.between(now, now.truncatedTo(ChronoUnit.HOURS).plusHours(1)).toMillis() + 1_000)
            }
        }
    }
    return now
}

/**
 * Thời tiết của một ngày: một dòng tóm tắt, bấm vào thì mở bốn buổi, kèm nguồn và giờ cập nhật
 * (giấy phép CC BY 4.0 của Open-Meteo yêu cầu ghi nguồn).
 * [ready]: người dùng đang bật thời tiết và đã đọc xong dữ liệu; khi đó ngày nào thiếu dự báo thì nói rõ là chưa có.
 */
@Composable
fun DayWeatherSection(
    date: LocalDate,
    weather: DayWeather?,
    ready: Boolean,
    modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = false,
    now: LocalDateTime = rememberNow()
) {
    if (weather == null) {
        val inRange = date in now.toLocalDate()..now.toLocalDate().plusDays(FORECAST_DAYS_AHEAD)
        if (ready && inRange) SmallText("Chưa có dự báo thời tiết", modifier.testTag("weather_missing"))
        return
    }
    var expanded by rememberSaveable { mutableStateOf(initiallyExpanded) }
    val parts = weather.parts(now)
    val isToday = date == now.toLocalDate()

    Column(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable(onClickLabel = if (expanded) "Ẩn các buổi" else "Xem theo buổi") { expanded = !expanded }
                .testTag("weather_summary")
        ) {
            if (weather.emoji.isNotEmpty()) Text(weather.emoji, fontSize = 18.sp)
            Text(
                text = listOfNotNull(weather.temperatureText, weather.rainChance(now)?.let { "mưa $it%" })
                    .joinToString("  ").ifEmpty { weather.description },
                fontSize = 15.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val next = parts.firstOrNull { it.code != null }
            if (isToday && next != null && !expanded) {
                Text(
                    text = "• ${next.name}: ${WeatherSky.describe(next.code).lowercase()}",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
            Icon(
                if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
        if (expanded) {
            if (parts.isEmpty()) SmallText(if (isToday) "Các buổi hôm nay đã qua" else "Chưa có số liệu theo buổi")
            parts.forEach { WeatherPartRow(it) }
        }
        SmallText("Dự báo: Open-Meteo.com · cập nhật ${formatUpdatedAt(weather.updatedAt)}")
    }
}

/** "💧20%" dưới ô ngày. [reserveSpace]: ngày không có dự báo vẫn chừa chỗ để các ô cao bằng nhau. */
@Composable
fun RainChanceLabel(weather: DayWeather?, isSelected: Boolean, reserveSpace: Boolean) {
    if (!reserveSpace) return
    Text(
        text = weather?.rainChance(rememberNow())?.let { "💧$it%" }.orEmpty(),
        fontSize = 9.sp,
        lineHeight = 11.sp,
        maxLines = 1,
        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun WeatherPartRow(part: WeatherPart) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp).testTag("weather_part"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.width(64.dp)) {
            Text(part.name, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
            Text("${part.startHour}h-${part.endHour}h", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(WeatherSky.emoji(part.code), fontSize = 16.sp, modifier = Modifier.width(28.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = listOfNotNull(
                    part.code?.let { WeatherSky.describe(it) },
                    part.rainChance?.let { "mưa $it%" }
                ).joinToString(", ").ifEmpty { "Không rõ" },
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            val details = listOfNotNull(
                temperatureRange(part),
                part.rainMm?.takeIf { it >= 0.05 }?.let { "${String.format(Locale.forLanguageTag("vi"), "%.1f", it)} mm" },
                part.cloudCover?.let { "mây $it%" }
            )
            if (details.isNotEmpty()) SmallText(details.joinToString(" · "))
        }
    }
}

@Composable
private fun SmallText(text: String, modifier: Modifier = Modifier) {
    Text(text, fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

private fun temperatureRange(part: WeatherPart): String? {
    val low = part.tempMin ?: return null
    val high = part.tempMax ?: return null
    return if (low == high) "$low°C" else "$low-$high°C"
}

private fun formatUpdatedAt(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(UPDATED_AT)
