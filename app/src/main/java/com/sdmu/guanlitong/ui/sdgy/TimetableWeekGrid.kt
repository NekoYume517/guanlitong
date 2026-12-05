package com.sdmu.guanlitong.ui.sdgy

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private const val ROW_HEIGHT_DP = 52
private val GridPadding = 12.dp
private val TimeColumnWidth = 40.dp
private val HeaderHeight = 58.dp
private val weekDayNames = listOf("一", "二", "三", "四", "五", "六", "日")

/** 同一门课在各天使用同一种颜色；按课程首次出现的顺序取色，前几门课不会撞色。 */
private val CourseTints = listOf(
    Color(0xFFE8965A), // 橙
    Color(0xFF6FBF8F), // 绿
    Color(0xFFD4BD55), // 黄
    Color(0xFFE07A8A), // 红
    Color(0xFF7FA6E8), // 蓝
    Color(0xFF5DBDB5), // 青
    Color(0xFFB98CE0), // 紫
    Color(0xFFE08BC0), // 粉
)

data class TimetableCourseSlot(
    val day: Int,
    val start: Int,
    val end: Int,
    val name: String,
    val room: String = "",
    val teacher: String = "",
)

/** lane 从 0 起算；同一簇里节次有交叠的课程 lane 一定不同。 */
internal data class TimetableCoursePosition(
    val course: TimetableCourseSlot,
    val lane: Int,
    val laneCount: Int,
) {
    val startFraction: Float get() = lane.toFloat() / laneCount
    val widthFraction: Float get() = 1f / laneCount
}

/**
 * 计算课程在当天列内的横向位置：节次有交叠的课程并排分栏，互不相交的课程各占整列。
 * 分栏按开始节次分配，结果只取决于课程本身，与输入顺序无关。
 */
internal fun timetableCoursePositions(
    courses: List<TimetableCourseSlot>,
): List<TimetableCoursePosition> {
    val sorted = courses.distinct().sortedWith(
        compareBy({ it.day }, { it.start }, { it.end }, { it.name }, { it.teacher }, { it.room })
    )
    val positions = ArrayList<TimetableCoursePosition>(sorted.size)
    var index = 0
    while (index < sorted.size) {
        val first = sorted[index]
        var last = index
        var reach = first.end
        while (last + 1 < sorted.size && sorted[last + 1].day == first.day && sorted[last + 1].start <= reach) {
            last++
            reach = maxOf(reach, sorted[last].end)
        }
        positions += lanePositions(sorted.subList(index, last + 1))
        index = last + 1
    }
    return positions
}

/** 一簇互相交叠的课程：每门课放进第一条到它开始时已经空出的栏，栏数即同时进行的最大门数。 */
private fun lanePositions(cluster: List<TimetableCourseSlot>): List<TimetableCoursePosition> {
    val laneEnds = mutableListOf<Int>()
    val lanes = cluster.map { course ->
        var lane = laneEnds.indexOfFirst { it < course.start }
        if (lane == -1) {
            lane = laneEnds.size
            laneEnds.add(course.end)
        } else {
            laneEnds[lane] = course.end
        }
        course to lane
    }
    val count = laneEnds.size
    return lanes.map { (course, lane) -> TimetableCoursePosition(course, lane, count) }
}

/**
 * 教室周课表：一屏铺满一周，表头、节次时间栏和课程对齐，纵向滚动查看后面的节次。
 * 星期顺序、日期和周次均由调用方从服务端数据传入。
 */
@Composable
fun TimetableWeekGrid(
    week: Int,
    dates: List<LocalDate>,
    firstDayOfWeek: Int,
    slots: List<TimetableCourseSlot>,
    times: Map<Int, String>,
    selectedDate: LocalDate?,
    modifier: Modifier = Modifier,
    onCourseClick: (TimetableCourseSlot) -> Unit,
) {
    val orderedDays = (0..6).map { (firstDayOfWeek - 1 + it) % 7 + 1 }
    val dateFormat = remember { DateTimeFormatter.ofPattern("MM.dd") }
    val positions = remember(slots) { timetableCoursePositions(slots) }
    val tints = remember(slots) {
        slots.fold(LinkedHashMap<String, Color>()) { map, slot ->
            map.putIfAbsent(slot.name, CourseTints[map.size % CourseTints.size])
            map
        }
    }
    val maxSection = remember(slots, times) {
        maxOf(slots.maxOfOrNull { it.end } ?: 0, times.keys.maxOrNull() ?: 0, 1)
    }
    val lineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
    val rowLineColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)

    BoxWithConstraints(modifier) {
        val available = if (constraints.hasBoundedWidth) maxWidth else 360.dp
        val dayWidth = (available - GridPadding * 2 - TimeColumnWidth) / 7
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = GridPadding)
        ) {
            Spacer(Modifier.height(4.dp))
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                Column {
                    Row(
                        Modifier.fillMaxWidth().height(HeaderHeight),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            // 时间栏只有 40dp，周次用不带空格的紧凑写法才放得下；
                            // 左右内边距保持 2dp：取整到 4dp 后「第16周」这类两位数周次会被截断。
                            "第${week}周",
                            modifier = Modifier.width(TimeColumnWidth).padding(horizontal = 2.dp),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                        )
                        orderedDays.forEachIndexed { index, day ->
                            val date = dates.getOrNull(index)
                            val selected = date != null && date == selectedDate
                            Box(Modifier.weight(1f).padding(horizontal = 4.dp), contentAlignment = Alignment.Center) {
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            // 选中日只用主题色淡淡衬一层，不抢课程的视觉。
                                            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                            else Color.Transparent
                                        )
                                        .padding(vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Text(
                                        "周${weekDayNames[day - 1]}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                    Text(
                                        date?.format(dateFormat).orEmpty(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (selected) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 8.dp), color = lineColor)

                    Row(Modifier.fillMaxWidth().height(ROW_HEIGHT_DP.dp * maxSection)) {
                        // 竖线叠画在时间栏右缘，不占宽度，表头和课程的列严格对齐。
                        Box(Modifier.width(TimeColumnWidth).fillMaxHeight()) {
                            Column(Modifier.fillMaxSize()) {
                                (1..maxSection).forEach { period ->
                                    Column(
                                        Modifier.fillMaxWidth().height(ROW_HEIGHT_DP.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                    ) {
                                        Text(
                                            "$period",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontSize = 17.sp,
                                            lineHeight = 20.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        times[period]?.takeIf { it.isNotBlank() }?.let { time ->
                                            Text(
                                                time,
                                                style = MaterialTheme.typography.labelSmall,
                                                fontSize = 9.sp,
                                                lineHeight = 12.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                            )
                                        }
                                    }
                                }
                            }
                            VerticalDivider(Modifier.align(Alignment.CenterEnd), color = lineColor)
                        }
                        orderedDays.forEach { day ->
                            Box(Modifier.weight(1f).fillMaxHeight()) {
                                Column(Modifier.fillMaxSize()) {
                                    // 最后一行不画底线，避免压在容器圆角上。
                                    repeat(maxSection - 1) {
                                        Box(Modifier.fillMaxWidth().height(ROW_HEIGHT_DP.dp)) {
                                            HorizontalDivider(
                                                Modifier.align(Alignment.BottomCenter),
                                                color = rowLineColor,
                                            )
                                        }
                                    }
                                }
                                positions.filter { it.course.day == day }.forEach { position ->
                                    CourseCard(
                                        position = position,
                                        dayWidth = dayWidth,
                                        tint = tints.getValue(position.course.name),
                                        onClick = { onCourseClick(position.course) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/**
 * 课程卡片：按跨节数连续占满高度。并排分栏时每栏只有一列字宽，
 * 课程名逐字换行；单独占列时在课程名下方显示教师。
 */
@Composable
private fun CourseCard(
    position: TimetableCoursePosition,
    dayWidth: Dp,
    tint: Color,
    onClick: () -> Unit,
) {
    val course = position.course
    val rows = course.end - course.start + 1
    val narrow = position.laneCount > 1
    val nameLineHeight = if (narrow) 13.sp else 14.sp
    val cardHeight = (rows * ROW_HEIGHT_DP - 4).dp
    val showTeacher = !narrow && rows >= 2 && course.teacher.isNotBlank()
    val density = LocalDensity.current
    val textHeight = with(density) { (cardHeight - 12.dp).toSp() }.value
    val teacherBlock = with(density) { 14.dp.toSp() }.value
    val nameLines = ((if (showTeacher) textHeight - teacherBlock else textHeight) / nameLineHeight.value)
        .toInt()
        .coerceAtLeast(1)
    val shape = RoundedCornerShape(10.dp)

    Column(
        Modifier
            .width(dayWidth / position.laneCount)
            .offset(
                x = dayWidth * position.startFraction,
                y = ((course.start - 1) * ROW_HEIGHT_DP + 2).dp,
            )
            .height(cardHeight)
            .padding(horizontal = if (position.laneCount >= 3) 0.5.dp else 1.dp)
            .clip(shape)
            .background(tint.copy(alpha = 0.34f))
            .border(1.dp, tint.copy(alpha = 0.62f), shape)
            .clickable(onClick = onClick)
            .padding(
                horizontal = when {
                    position.laneCount >= 3 -> 0.5.dp
                    narrow -> 2.dp
                    else -> 3.dp
                },
                vertical = 8.dp,
            ),
    ) {
        Text(
            course.name,
            style = MaterialTheme.typography.bodySmall,
            fontSize = if (narrow) 10.sp else 10.5.sp,
            lineHeight = nameLineHeight,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = nameLines,
            overflow = TextOverflow.Ellipsis,
        )
        if (showTeacher) {
            Spacer(Modifier.height(4.dp))
            Text(
                course.teacher,
                style = MaterialTheme.typography.labelSmall,
                fontSize = 9.sp,
                lineHeight = 11.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
