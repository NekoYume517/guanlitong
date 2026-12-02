package com.sdmu.guanlitong.widget

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity as actionStartActivityIntent
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.appwidget.cornerRadius
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.layout.ColumnScope
import androidx.glance.layout.RowScope
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle


import com.sdmu.guanlitong.MainActivity
import com.sdmu.guanlitong.data.WidgetType
import com.sdmu.guanlitong.data.WidgetCardPadding
import com.sdmu.guanlitong.data.WidgetCardPaddingSmall
import com.sdmu.guanlitong.data.WidgetTitleGap
import com.sdmu.guanlitong.data.jwxt.CachedTimetable
import com.sdmu.guanlitong.data.jwxt.Course
import java.time.LocalDate
import com.sdmu.guanlitong.data.ServiceCatalog
import com.sdmu.guanlitong.ui.format.semesterText

abstract class DesktopWidgetReceiver : GlanceAppWidgetReceiver() {
    abstract val size: DesktopSize
    override val glanceAppWidget: GlanceAppWidget
        get() = DesktopAppWidget(size)

    override fun onUpdate(
        context: Context,
        appWidgetManager: android.appwidget.AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        // Glance 依据本地缓存重绘；网络刷新由 WorkManager 兜底负责。
        // 系统可能合并或延迟 updatePeriodMillis，仅作为机会性时间重绘。
        DesktopWidgetRefreshSchedule.ensurePeriodic(context)
        super.onUpdate(context, appWidgetManager, appWidgetIds)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        DesktopWidgetStore(context).delete(appWidgetIds)
        super.onDeleted(context, appWidgetIds)
        DesktopWidgetRefreshSchedule.cancelIfNoWidgets(context)
    }
}

class SmallDesktopWidgetReceiver : DesktopWidgetReceiver() { override val size = DesktopSize.Small }
class MediumDesktopWidgetReceiver : DesktopWidgetReceiver() { override val size = DesktopSize.Medium }
class LargeDesktopWidgetReceiver : DesktopWidgetReceiver() { override val size = DesktopSize.Large }

/** 只有一个内容实现，三个系统入口只传入尺寸，不额外暴露内部卡片。 */
class DesktopAppWidget(private val size: DesktopSize) : GlanceAppWidget() {
    override val sizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val state = DesktopData.load(context, size, (id as androidx.glance.appwidget.AppWidgetId).appWidgetId)
        provideContent {
            GlanceTheme(colors = WidgetColors.colors) {
                DesktopContent(state)
            }
        }
    }
}

private object WidgetColors {
    val colors = androidx.glance.material3.ColorProviders(
        light = androidx.compose.material3.expressiveLightColorScheme(),
        dark = androidx.compose.material3.darkColorScheme(),
    )
}

@Composable
private fun DesktopContent(state: DesktopState) {
    Column(
        modifier = GlanceModifier.fillMaxSize()
            .background(GlanceTheme.colors.surface)
            .clickable(onClick = actionStartActivity<MainActivity>())
            .padding(
                if (state.size == DesktopSize.Small) WidgetCardPaddingSmall else WidgetCardPadding,
            )
            .cornerRadius(24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.Start,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = state.title,
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = if (state.size == DesktopSize.Small) 14.sp else 16.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
        }
        Spacer(GlanceModifier.height(WidgetTitleGap))
        if (state.type == WidgetType.NextClass) {
            NextClassDesktop(state)
        } else {
            GenericDesktop(state)
        }
    }
}

@Composable
private fun NextClassDesktop(state: DesktopState) {
    val snapshot = state.nextClass
    when {
        !snapshot.hasTimetable -> {
            DesktopMessage("打开一次课表后显示")
        }
        snapshot.upcoming.isEmpty() -> {
            DesktopMessage("接下来一周没有课")
        }
        state.size == DesktopSize.Small -> {
            // 2x2 卡片保持单列：大字号时间 + 课名 + 一行状态，避免两列把课名挤成省略号。
            val first = snapshot.upcoming.first()
            Text(
                text = if (first.isOngoing) "上课中" else first.start?.let(::formatClock) ?: "下一节",
                style = TextStyle(color = GlanceTheme.colors.primary, fontSize = 25.sp, fontWeight = FontWeight.Bold),
                maxLines = 1,
            )
            Text(
                text = first.course.name,
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
            Text(
                text = listOf(
                    dayPrefix(first, snapshot.today),
                    first.course.room.takeIf { it.isNotBlank() }?.let { "@$it" },
                    countdownLabel(first),
                ).filterNotNull().filter { it.isNotBlank() }.joinToString(" · "),
                style = captionStyle(),
                maxLines = 2,
            )
        }
        else -> {
            val visible = snapshot.upcoming.take(if (state.size == DesktopSize.Large) 3 else 2)
            Column(modifier = GlanceModifier.fillMaxWidth()) {
                visible.forEachIndexed { index, item ->
                    if (index > 0) Spacer(GlanceModifier.height(8.dp))
                    NextTimelineGlanceRow(
                        item = item,
                        today = snapshot.today,
                        emphasis = index == 0,
                    )
                }
            }
        }
    }
    val savedLabel = snapshot.savedAt.takeIf { it > 0 }
        ?.let(::formatDesktopUpdatedLabel)
    val statusLabel = when {
        !snapshot.hasTimetable ->
            if (state.refreshIssue) "刷新失败，打开 App 重试" else ""
        state.refreshIssue -> "更新失败 · ${savedLabel ?: "打开 App 重试"}"
        snapshot.sessionLost -> "未登录，${savedLabel ?: "显示上次课表"}"
        savedLabel != null -> savedLabel
        else -> "显示上次课表"
    }
    Spacer(GlanceModifier.height(6.dp))
    Text(
        text = if (statusLabel.isEmpty()) "长按编辑" else "$statusLabel · 长按编辑",
        style = TextStyle(
            color = GlanceTheme.colors.onSurfaceVariant,
            fontSize = 10.sp,
        ),
        maxLines = 1,
    )
}

/**
 * 桌面侧的「下一节课」时间线行，列宽与概览共用 [NextLabelWidth]。
 *
 * 左列是固定宽度的倒计时胶囊，右列用 `defaultWeight()` 吃掉剩余宽度；所有行右列起点一致。
 */
@Composable
private fun NextTimelineGlanceRow(
    item: UpcomingClass,
    today: LocalDate,
    emphasis: Boolean,
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = GlanceModifier
                .width(NextLabelWidth)
                .height(26.dp)
                .background(GlanceTheme.colors.secondaryContainer)
                .cornerRadius(13.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = countdownLabel(item),
                style = TextStyle(
                    color = GlanceTheme.colors.onSecondaryContainer,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
        }
        Spacer(GlanceModifier.width(10.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                text = "${item.course.name} · ${startLabel(item, today)}",
                style = TextStyle(
                    color = GlanceTheme.colors.onSurface,
                    fontSize = if (emphasis) 15.sp else 13.sp,
                    fontWeight = if (emphasis) FontWeight.Bold else FontWeight.Medium,
                ),
                maxLines = 1,
            )
            if (item.course.room.isNotBlank()) {
                Text(
                    text = "@${item.course.room}",
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 10.sp),
                    maxLines = 1,
                )
            }
        }
    }
}

/** 节次胶囊（Glance）：固定宽度容器，文字居中。 */
@Composable
private fun PeriodGlanceChip(course: Course, width: Dp, fontSize: androidx.compose.ui.unit.TextUnit = 10.sp) {
    Box(
        modifier = GlanceModifier
            .width(width)
            .height(22.dp)
            .background(GlanceTheme.colors.secondaryContainer)
            .cornerRadius(9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "${course.startPeriod}–${course.endPeriod}节",
            style = TextStyle(
                color = GlanceTheme.colors.onSecondaryContainer,
                fontSize = fontSize,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
    }
}

/**
 * 桌面侧的今日课程行。
 *
 * 中/大号三列：节次 | 课程名（weight）| 时间（右对齐）。小号（2x2）放不下三列，
 * 改成两行：课名占满第一行，第二行「节次 | 开始时间」，列宽见 `Today*WidthSmall`。
 */
@Composable
private fun TodayCourseGlanceRow(course: Course, timeLabel: String, compact: Boolean = false) {
    if (compact) {
        Column(modifier = GlanceModifier.fillMaxWidth()) {
            Text(
                text = course.name,
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
            Spacer(GlanceModifier.height(2.dp))
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PeriodGlanceChip(course, TodayPeriodWidthSmall, 9.sp)
                Spacer(GlanceModifier.defaultWeight())
                Box(
                    modifier = GlanceModifier.width(TodayTimeWidthSmall),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    Text(
                        text = timeLabel.substringBefore("–"),
                        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 9.sp),
                        maxLines = 1,
                    )
                }
            }
        }
        return
    }
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PeriodGlanceChip(course, TodayPeriodWidth)
        Spacer(GlanceModifier.width(8.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                text = course.name,
                style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 13.sp, fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
            if (course.room.isNotBlank()) {
                Text(
                    text = "@${course.room}",
                    style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 10.sp),
                    maxLines = 1,
                )
            }
        }
        Spacer(GlanceModifier.width(8.dp))
        Box(
            modifier = GlanceModifier.width(TodayTimeWidth),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Text(
                text = timeLabel,
                style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 10.sp),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun GenericDesktop(state: DesktopState) {
    when (state.type) {
        WidgetType.TodayCourses -> {
            if (state.cached == null) {
                DesktopMessage(
                    if (state.refreshIssue) "刷新失败，打开 App 重试" else "打开一次课表后显示"
                )
            } else if (state.todayCourses.isEmpty()) {
                DesktopMessage("今天没有课")
            } else {
                if (state.size != DesktopSize.Small) TodayDayTape(state)
                state.todayCourses.take(if (state.size == DesktopSize.Medium) 2 else 4).forEachIndexed { index, course ->
                    if (index > 0) Spacer(GlanceModifier.height(6.dp))
                    TodayCourseGlanceRow(
                        course = course,
                        timeLabel = courseClockLabel(state.cached.timetable, course),
                        compact = state.size == DesktopSize.Small,
                    )
                }
            }
            LastUpdatedLine(state)
        }
        WidgetType.Semester -> {
            val timetable = state.cached?.timetable
            if (timetable == null) {
                DesktopMessage(
                    if (state.refreshIssue) "刷新失败，打开 App 重试" else "打开一次课表后显示"
                )
            } else {
                Text("第 ${state.currentWeek} 周", style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 26.sp, fontWeight = FontWeight.Bold))
                Text(semesterText(timetable.xnm, timetable.xqm), style = bodyStyle())
                Text("本周共 ${state.weekCourses} 门课", style = captionStyle())
                LastUpdatedLine(state)
            }
        }
        WidgetType.QuickActions -> {
            val actions = state.quickActions
            if (actions.isEmpty()) {
                DesktopMessage("打开 App 后使用快捷功能")
            } else {
                val compact = state.size != DesktopSize.Large
                val columns = if (state.size == DesktopSize.Small) 1 else 2
                Column(modifier = GlanceModifier.fillMaxWidth()) {
                    actions.chunked(columns).forEachIndexed { index, rowActions ->
                        if (index > 0) Spacer(GlanceModifier.height(if (compact) 3.dp else 6.dp))
                        Row(
                            modifier = GlanceModifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            rowActions.forEach { action ->
                                QuickActionDesktopCell(
                                    action = action,
                                    compact = compact,
                                    modifier = GlanceModifier.defaultWeight(),
                                )
                            }
                            repeat(columns - rowActions.size) {
                                Spacer(GlanceModifier.defaultWeight())
                            }
                        }
                    }
                }
            }
        }
        WidgetType.Accounts -> {
            val accountLimit = when (state.size) {
                DesktopSize.Small -> 2
                DesktopSize.Medium -> 4
                DesktopSize.Large -> 5
            }
            state.accounts.take(accountLimit).forEach { (label, loggedIn) ->
                Row {
                    Text(label, style = bodyStyle(), modifier = GlanceModifier.defaultWeight())
                    Text(if (loggedIn) "已登录" else "未登录", style = captionStyle())
                }
                Spacer(GlanceModifier.height(7.dp))
            }
        }
        WidgetType.CxSign -> CxSignDesktop(state)
        WidgetType.CxInbox -> CxInboxDesktop(state)
        WidgetType.Grades -> GradesDesktop(state)
        WidgetType.Pu -> PuDesktop(state)
        WidgetType.CxStudy -> CxStudyDesktop(state)
        WidgetType.Plugin -> PluginDesktop(state)

        WidgetType.SmartNow -> Unit // 概览专属情境卡，桌面不提供
        WidgetType.NextClass -> Unit
    }
    Spacer(GlanceModifier.fillMaxWidth())
}

/**
 * 插件桌面小组件的通用渲染。
 * AppWidgetProvider 必须由宿主预声明，插件只提供标题/副标题等元数据，
 * 这里不执行插件代码、也不注册新的 Provider。
 */
@Composable
private fun PluginDesktop(state: DesktopState) {
    // 标题已由 DesktopContent 统一渲染；这里使用插件声明的正文与强调色。
    val plugin = state.plugin
    val text = plugin?.desktopText?.takeIf { it.isNotBlank() }
        ?: plugin?.desktopSubtitle?.takeIf { it.isNotBlank() }
        ?: plugin?.subtitle?.takeIf { it.isNotBlank() }
        ?: "由宿主通用卡片渲染"
    val accent = plugin?.desktopAccent?.let { hex ->
        runCatching {
            val argb = android.graphics.Color.parseColor(hex)
            ColorProvider(Color(argb), Color(argb))
        }.getOrNull()
    }
    Text(
        text = text,
        style = TextStyle(
            color = accent ?: GlanceTheme.colors.onSurfaceVariant,
            fontSize = 12.sp,
        ),
        maxLines = 3,
    )
}

@Composable
private fun QuickActionDesktopCell(
    action: DesktopQuickAction,
    compact: Boolean,
    modifier: GlanceModifier,
) {
    val context = LocalContext.current
    Column(
        modifier = modifier
            .padding(2.dp)
            .background(GlanceTheme.colors.secondaryContainer)
            .cornerRadius(12.dp)
            .padding(horizontal = 6.dp, vertical = if (compact) 2.dp else 7.dp)
            .clickable(onClick = actionStartActivityIntent(quickActionIntent(context, action))),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = action.title,
            style = TextStyle(
                color = GlanceTheme.colors.onSecondaryContainer,
                fontSize = if (compact) 12.sp else 13.sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
    }
}

/** 桌面卡片上的「上次更新」；刷新失败时明确标出来，但旧数据仍然保留。 */
@Composable
private fun LastUpdatedLine(state: DesktopState) {
    val savedAt = state.cached?.savedAt?.takeIf { it > 0 } ?: return
    Spacer(GlanceModifier.height(6.dp))
    Text(
        text = if (state.refreshIssue) "更新失败 · ${formatDesktopUpdatedLabel(savedAt)}"
        else formatDesktopUpdatedLabel(savedAt),
        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 10.sp),
        maxLines = 1,
    )
}

@Composable
private fun DesktopMessage(text: String) {
    // 空态/错误态与正文同一个起始 x，不做居中提示。
    Column(modifier = GlanceModifier.fillMaxWidth().height(80.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.Start) {
        Text(text, style = bodyStyle())
    }
}

@Composable
private fun bodyStyle() = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 13.sp)

@Composable
private fun captionStyle() = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp)

fun openDesktopWidgetConfiguration(context: Context, appWidgetId: Int, size: DesktopSize): Intent =
    Intent(context, DesktopWidgetConfigActivity::class.java).apply {
        putExtra(android.appwidget.AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        putExtra(EXTRA_DESKTOP_SIZE, size.key)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
    }
