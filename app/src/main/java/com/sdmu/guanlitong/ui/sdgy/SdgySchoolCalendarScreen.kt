package com.sdmu.guanlitong.ui.sdgy

import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NavigateBefore
import androidx.compose.material.icons.automirrored.outlined.NavigateNext
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.sdgy.SdgyCalendarEvent
import com.sdmu.guanlitong.data.sdgy.SdgySchoolCalendar
import com.sdmu.guanlitong.data.sdgy.SdgySchoolCalendarApi
import com.sdmu.guanlitong.data.sdgy.SdgySchoolCalendarCodec
import com.sdmu.guanlitong.ui.components.CenteredLoading
import com.sdmu.guanlitong.ui.components.InlineLoading
import com.sdmu.guanlitong.ui.components.connectSnackbar
import com.sdmu.guanlitong.ui.components.rememberFeedbackSnackbarHostState
import com.sdmu.guanlitong.ui.components.rememberTransientFeedbackState
import com.sdmu.guanlitong.ui.theme.Dimens
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val CACHE_PREFS = "sdgy_calendar"
private const val CACHE_KEY = "cache"

/**
 * 山管校历（纯原生）。
 *
 * 学期起止、事项日期和各月事项都来自学校校历页面；页面公开可读，不需要山管登录态。
 * 周次按官方页面的算法由开学日期推出。取到的内容存成本地缓存，断网或学校服务器关机时照常可看。
 */
@Composable
fun SdgySchoolCalendarScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(CACHE_PREFS, Context.MODE_PRIVATE) }
    val today = remember { LocalDate.now() }
    val thisMonth = remember { YearMonth.from(today) }
    var month by rememberSaveable { mutableStateOf(thisMonth) }

    var calendar by remember { mutableStateOf<SdgySchoolCalendar?>(null) }
    var months by remember { mutableStateOf<Map<YearMonth, List<SdgyCalendarEvent>>>(emptyMap()) }
    // 每个月份是在第几次刷新时取的：手动刷新会重取，切换月份不重复请求。
    val fetchedAt = remember { mutableMapOf<YearMonth, Int>() }
    var refreshing by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    // 已有校历但刷新失败：一次性提示，不打断页面。
    val feedback = rememberTransientFeedbackState()
    val snackbar = rememberFeedbackSnackbarHostState()
    feedback.connectSnackbar(snackbar)
    var missing by remember { mutableStateOf<Set<YearMonth>>(emptySet()) }
    var tick by remember { mutableIntStateOf(0) }

    suspend fun persist() {
        val snapshot = calendar ?: return
        val json = withContext(Dispatchers.Default) { SdgySchoolCalendarCodec.encode(snapshot, months) }
        withContext(Dispatchers.IO) { prefs.edit().putString(CACHE_KEY, json).apply() }
    }

    LaunchedEffect(tick) {
        if (tick == 0) {
            // 先把上次保存的校历读出来直接显示，再去联网刷新。
            val saved = withContext(Dispatchers.IO) {
                prefs.getString(CACHE_KEY, null)?.let(SdgySchoolCalendarCodec::decode)
            }
            if (saved != null) {
                calendar = saved.first
                months = saved.second + months
            }
        }
        refreshing = true
        val result = runCatching { withContext(Dispatchers.IO) { SdgySchoolCalendarApi.calendar() } }
        result.onSuccess {
            calendar = it
            error = null
            persist()
        }.onFailure {
            if (it is CancellationException) throw it
            if (calendar == null) error = it.sdgyMessage()
            else feedback.show("校历没刷新成功，现在显示的是之前保存的内容", actionLabel = "重试") { tick++ }
        }
        refreshing = false
    }

    LaunchedEffect(month, tick) {
        coroutineScope {
            listOf(month, month.minusMonths(1)).forEach { target ->
                if (fetchedAt[target] == tick) return@forEach
                launch {
                    val result = runCatching {
                        withContext(Dispatchers.IO) { SdgySchoolCalendarApi.events(target) }
                    }
                    result.onSuccess {
                        months = months + (target to it)
                        fetchedAt[target] = tick
                        missing = missing - target
                        persist()
                    }.onFailure {
                        if (it is CancellationException) throw it
                        if (target !in months) missing = missing + target
                    }
                }
            }
        }
    }

    fun turn(forward: Boolean) {
        month = if (forward) month.plusMonths(1) else month.minusMonths(1)
    }

    val current = calendar
    SdgyScaffold(
        title = "校历",
        onBack = onBack,
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbar) },
        actions = {
            if (current != null && month != thisMonth) {
                IconButton(onClick = { month = thisMonth }) {
                    Icon(Icons.Outlined.Today, contentDescription = "回到本月")
                }
            }
            if (refreshing) {
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    InlineLoading(size = Dimens.SizeM)
                }
            } else {
                IconButton(onClick = { tick++ }) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            when {
                current == null && refreshing -> SdgyLoading("正在加载校历…")
                current == null -> SdgyMessage(
                    error.orEmpty().ifBlank { "校历没加载出来" },
                    onRetry = { tick++ },
                )
                else -> CalendarBody(
                    calendar = current,
                    month = month,
                    months = months,
                    missing = missing,
                    today = today,
                    onTurn = ::turn,
                    onRetry = { tick++ },
                )
            }
        }
    }
}

@Composable
private fun CalendarBody(
    calendar: SdgySchoolCalendar,
    month: YearMonth,
    months: Map<YearMonth, List<SdgyCalendarEvent>>,
    missing: Set<YearMonth>,
    today: LocalDate,
    onTurn: (forward: Boolean) -> Unit,
    onRetry: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp)
    ) {
        Spacer(Modifier.height(4.dp))
        // 月份切换居中并紧跟标题，不贴屏幕两侧，避免和左上角的返回键混淆。
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { onTurn(false) }) {
                Icon(Icons.AutoMirrored.Outlined.NavigateBefore, contentDescription = "上个月")
            }
            Box(Modifier.widthIn(min = 108.dp), contentAlignment = Alignment.Center) {
                AnimatedContent(
                    targetState = month,
                    transitionSpec = {
                        val forward = targetState > initialState
                        (slideInHorizontally(tween(220)) { if (forward) it / 3 else -it / 3 } +
                            fadeIn(tween(160))) togetherWith
                            (slideOutHorizontally(tween(220)) { if (forward) -it / 3 else it / 3 } +
                                fadeOut(tween(160)))
                    },
                    label = "monthTitle",
                ) { shown ->
                    Text(
                        "${shown.year}年${shown.monthValue}月",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                }
            }
            IconButton(onClick = { onTurn(true) }) {
                Icon(Icons.AutoMirrored.Outlined.NavigateNext, contentDescription = "下个月")
            }
            Spacer(Modifier.weight(1f))
        }

        AnimatedContent(
            targetState = month,
            modifier = Modifier.fillMaxWidth(),
            transitionSpec = {
                val forward = targetState > initialState
                (slideInHorizontally(tween(260)) { if (forward) it else -it } + fadeIn(tween(160)))
                    .togetherWith(
                        slideOutHorizontally(tween(260)) { if (forward) -it else it } + fadeOut(tween(160))
                    )
            },
            label = "monthContent",
        ) { shown ->
            val weeks = remember(shown, calendar) {
                SdgySchoolCalendarCodec.monthWeeks(shown, calendar.terms)
            }
            val events = remember(shown, months) { SdgySchoolCalendarCodec.eventsIn(shown, months) }
            val dots = remember(calendar, events) {
                calendar.marked + events.flatMap { event ->
                    generateSequence(event.start) { it.plusDays(1) }
                        .takeWhile { it <= event.end }
                        .toList()
                }
            }
            Column {
                CalendarMonthGrid(
                    month = shown,
                    weeks = weeks,
                    marked = dots,
                    today = today,
                    modifier = Modifier.fillMaxWidth(),
                    onSwipe = onTurn,
                )
                Spacer(Modifier.height(20.dp))
                EventSection(
                    events = events,
                    loading = shown !in months && shown !in missing,
                    failed = shown in missing,
                    today = today,
                    onRetry = onRetry,
                )
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun EventSection(
    events: List<SdgyCalendarEvent>,
    loading: Boolean,
    failed: Boolean,
    today: LocalDate,
    onRetry: () -> Unit,
) {
    val secondary = MaterialTheme.colorScheme.onSurfaceVariant
    SdgySectionTitle("本月事项", Modifier.padding(horizontal = 4.dp))
    Spacer(Modifier.height(12.dp))
    when {
        loading -> CenteredLoading(Modifier.fillMaxWidth().padding(vertical = 8.dp), "正在加载事项")
        failed -> NoticeRow("本月事项没加载出来", onRetry)
        events.isEmpty() -> Text(
            "本月没有事项",
            style = MaterialTheme.typography.bodySmall,
            color = secondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
        )
        else -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            events.forEach { EventCard(it, today) }
        }
    }
}

@Composable
private fun EventCard(event: SdgyCalendarEvent, today: LocalDate) {
    val scheme = MaterialTheme.colorScheme
    val ongoing = event.covers(today)
    Card(
        // 已结束的事项整体变淡，把注意力留给还没发生的。
        Modifier.fillMaxWidth().alpha(if (event.end < today) 0.7f else 1f),
        // 与日历容器同一种底色，深色主题下卡片和页面才分得开。
        colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerLow),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    event.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(12.dp))
                if (ongoing) {
                    Text(
                        "进行中",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.primary,
                    )
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    SdgySchoolCalendarCodec.dateRange(event.start, event.end),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (ongoing) scheme.primary else scheme.onSurfaceVariant,
                )
            }
            if (event.remark.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    event.remark,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun NoticeRow(text: String, onRetry: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        TextButton(onClick = onRetry) { Text("重试") }
    }
}
