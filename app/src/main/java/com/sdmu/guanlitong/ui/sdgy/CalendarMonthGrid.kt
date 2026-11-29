package com.sdmu.guanlitong.ui.sdgy

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.sdgy.SdgyCalendarWeek
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.abs

private val WeekColumnWidth = 36.dp
private val WeekRowHeight = 52.dp
private val DayCircleSize = 34.dp
private val weekdayNames = listOf("一", "二", "三", "四", "五", "六", "日")

/**
 * 一个月的校历网格：左侧是本学期周次，不在学期内的周标「假期」，右边周一到周日。
 * 今天用实心圆标出，被事项覆盖的日期下方加圆点；左右滑动交给调用方切换月份。
 */
@Composable
fun CalendarMonthGrid(
    month: YearMonth,
    weeks: List<SdgyCalendarWeek>,
    marked: Set<LocalDate>,
    today: LocalDate,
    modifier: Modifier = Modifier,
    onSwipe: (forward: Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val lineColor = scheme.outlineVariant.copy(alpha = 0.6f)
    val rowLineColor = scheme.outlineVariant.copy(alpha = 0.35f)
    val swipeThreshold = with(LocalDensity.current) { 56.dp.toPx() }
    var drag by remember { mutableFloatStateOf(0f) }

    Surface(
        modifier.pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragStart = { drag = 0f },
                onDragEnd = { if (abs(drag) > swipeThreshold) onSwipe(drag < 0f) },
                onDragCancel = {},
            ) { _, amount -> drag += amount }
        },
        shape = RoundedCornerShape(16.dp),
        color = scheme.surfaceContainerLow,
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().height(40.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "周次",
                    modifier = Modifier.width(WeekColumnWidth),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                weekdayNames.forEach { name ->
                    Text(
                        "周$name",
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium,
                        color = scheme.onSurface,
                    )
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 6.dp), color = lineColor)

            weeks.forEachIndexed { index, week ->
                // 今天所在的这一周，周次用主题色标出。
                val current = !today.isBefore(week.monday) && today.isBefore(week.monday.plusWeeks(1))
                Row(
                    Modifier.fillMaxWidth().height(WeekRowHeight),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        week.week?.toString() ?: "假期",
                        modifier = Modifier.width(WeekColumnWidth),
                        textAlign = TextAlign.Center,
                        style = if (week.week != null) MaterialTheme.typography.labelMedium
                        else MaterialTheme.typography.labelSmall,
                        fontWeight = if (current) FontWeight.SemiBold else FontWeight.Medium,
                        color = when {
                            current -> scheme.primary
                            week.week != null -> scheme.onSurfaceVariant
                            else -> scheme.onSurfaceVariant.copy(alpha = 0.7f)
                        },
                    )
                    repeat(7) { offset ->
                        val date = week.monday.plusDays(offset.toLong())
                        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                            // 不属于本月的日期留空，避免和周次看混。
                            if (YearMonth.from(date) == month) {
                                DayCell(
                                    date = date,
                                    isToday = date == today,
                                    inTerm = week.week != null,
                                    marked = date in marked,
                                )
                            }
                        }
                    }
                }
                if (index < weeks.lastIndex) {
                    HorizontalDivider(
                        Modifier.padding(start = WeekColumnWidth, end = 6.dp),
                        color = rowLineColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun DayCell(date: LocalDate, isToday: Boolean, inTerm: Boolean, marked: Boolean) {
    val scheme = MaterialTheme.colorScheme
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(DayCircleSize)
                .clip(CircleShape)
                .background(if (isToday) scheme.primary else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "${date.dayOfMonth}",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal,
                color = when {
                    isToday -> scheme.onPrimary
                    inTerm -> scheme.onSurface
                    else -> scheme.onSurfaceVariant
                },
            )
        }
        Spacer(Modifier.height(2.dp))
        Box(
            Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(if (marked) scheme.primary else Color.Transparent),
        )
    }
}
