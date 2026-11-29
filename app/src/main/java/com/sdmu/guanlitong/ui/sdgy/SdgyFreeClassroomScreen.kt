package com.sdmu.guanlitong.ui.sdgy

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith

import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.MeetingRoom
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.AlertDialog

import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.AccountStore
import com.sdmu.guanlitong.data.sdgy.SdgyClassroomSchedule
import com.sdmu.guanlitong.data.sdgy.SdgyFreeClassroomApi
import com.sdmu.guanlitong.data.sdgy.SdgyRepository
import com.sdmu.guanlitong.data.sdgy.SdgyFreeClassroomCodec
import com.sdmu.guanlitong.data.sdgy.SdgyFreeClassroomContext
import com.sdmu.guanlitong.data.sdgy.SdgyFreeClassroomQuery
import com.sdmu.guanlitong.ui.components.LoginRequired
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * 山管官方「空闲教室」的原生实现，仅渲染接口实际返回的教室名与可用状态。
 * 未登录时与课表、付款码等山管页面一致，只显示统一的登录入口。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SdgyFreeClassroomScreen(onBack: () -> Unit, onOpenAccount: () -> Unit) {
    val appContext = LocalContext.current
    val repository = rememberSdgyRepository()
    val scope = rememberCoroutineScope()
    val accountStore = remember(appContext) { AccountStore(appContext) }
    val accounts by accountStore.accounts.collectAsState()
    val sdgyAccount = accounts["sdgy"]
    val loggedIn = sdgyAccount?.loggedIn == true
    var context by remember { mutableStateOf<SdgyFreeClassroomContext?>(null) }
    var selectedRoom by rememberSaveable { mutableStateOf<String?>(null) }
    var dateText by rememberSaveable { mutableStateOf("") }
    var lessonsText by rememberSaveable { mutableStateOf("") }
    var building by rememberSaveable { mutableStateOf("") }
    var keyword by rememberSaveable { mutableStateOf("") }
    var rooms by remember { mutableStateOf<List<String>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var page by remember { mutableIntStateOf(1) }
    var hasMore by remember { mutableStateOf(false) }
    var showFilters by rememberSaveable { mutableStateOf(false) }
    var showDate by rememberSaveable { mutableStateOf(false) }
    var draftDate by remember { mutableStateOf<LocalDate?>(null) }
    var pendingDateApply by rememberSaveable { mutableStateOf(false) }
    var searchGeneration by remember { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    // 同一次换票只能有一个会话在用：两次换票可能互相当掉网页会话，
    // 所以在页面内串行化请求；这是挂起锁，不会阻塞界面线程。
    val requestLock = remember { Mutex() }

    fun query(): SdgyFreeClassroomQuery? {
        val current = context ?: return null
        return runCatching {
            SdgyFreeClassroomQuery(
                date = dateText.ifBlank { current.selectedDate.toString() }.let(LocalDate::parse),
                lessons = SdgyFreeClassroomCodec.parseLessons(lessonsText, current.maxLesson),
                building = building, keyword = keyword,
            )
        }.getOrNull()
    }

    fun refresh() {
        if (loading) return
        val generation = ++searchGeneration
        loading = true
        error = null
        val draftDate = dateText
        val draftLessons = lessonsText
        val draftBuilding = building
        val draftKeyword = keyword
        scope.launch {
            try {
                // 取默认值、刷新条件和查询共用同一次换票，避免前一次换票被后一次顶掉。
                val result = withTimeout(65_000) {
                    withContext(Dispatchers.IO) {
                        requestLock.withLock {
                            repository.call { client ->
                                val session = SdgyFreeClassroomApi.open(client)
                                val base = session.context()
                                val nextQuery = SdgyFreeClassroomQuery(
                                    date = draftDate.ifBlank { base.selectedDate.toString() }.let(LocalDate::parse),
                                    lessons = SdgyFreeClassroomCodec.parseLessons(
                                        draftLessons.ifBlank { base.lessons.joinToString(",") },
                                        base.maxLesson,
                                    ),
                                    building = draftBuilding,
                                    keyword = draftKeyword,
                                )
                                require(nextQuery.date in base.termStart..base.termEnd) {
                                    "请选择 ${base.termStart} 至 ${base.termEnd} 之间的日期"
                                }
                                require(nextQuery.lessons.isNotEmpty()) { "请至少选择一个节次" }
                                session.query(nextQuery, 1)
                            }
                        }
                    }
                }
                val fresh = result.context
                if (generation != searchGeneration) return@launch
                context = fresh
                dateText = fresh.selectedDate.toString()
                lessonsText = fresh.lessons.joinToString(",")
                building = fresh.building
                rooms = result.rooms
                page = 1
                hasMore = result.hasMore
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (generation == searchGeneration) error = e.sdgyMessage()
            } finally {
                if (generation == searchGeneration) loading = false
            }
        }
    }

    fun loadMore() {
        val currentQuery = query() ?: return
        if (loading || loadingMore || !hasMore) return
        loadingMore = true
        scope.launch {
            try {
                val result = withContext(Dispatchers.IO) {
                    requestLock.withLock {
                        repository.call { client ->
                            SdgyFreeClassroomApi.open(client).query(currentQuery, page + 1)
                        }
                    }
                }
                rooms = (rooms + result.rooms).distinct()
                page = result.page
                hasMore = result.hasMore
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                error = e.sdgyMessage()
            } finally {
                loadingMore = false
            }
        }
    }

    // 未登录不发请求；登录状态或最近登录时间变化后自动加载。
    LaunchedEffect(loggedIn, sdgyAccount?.lastLoginAt) {
        if (loggedIn) refresh()
    }
    LaunchedEffect(listState, rooms.size, hasMore, loading, loadingMore) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last ->
                val total = listState.layoutInfo.totalItemsCount
                if (total > 0 && last >= total - 3) loadMore()
            }
    }

    val activeContext = context
    val needLogin = needsSdgyLogin(loggedIn, error)
    AnimatedContent(
        targetState = selectedRoom,
        modifier = Modifier.fillMaxSize(),
        transitionSpec = {
            // 与 AppRoot 的页面转场一致：进入时从右侧滑入，返回时反向滑出。
            if (targetState != null) {
                (slideInHorizontally(animationSpec = tween(320)) { it } + fadeIn(animationSpec = tween(200)))
                    .togetherWith(
                        slideOutHorizontally(animationSpec = tween(320)) { -it / 4 } +
                            fadeOut(animationSpec = tween(200))
                    )
            } else {
                (slideInHorizontally(animationSpec = tween(320)) { -it / 4 } + fadeIn(animationSpec = tween(200)))
                    .togetherWith(
                        slideOutHorizontally(animationSpec = tween(320)) { it } + fadeOut(animationSpec = tween(200))
                    )
            }
        },
        label = "classroom",
    ) { openRoom ->
        // 转场期间返回键只收起教室详情，不会把空闲教室页一并退出。
        val animating = transition.currentState != transition.targetState
        BackHandler(enabled = openRoom != null || animating) { selectedRoom = null }
        if (openRoom != null && activeContext != null) {
            ClassroomScheduleScreen(
                repository = repository,
                context = activeContext,
                classroom = openRoom,
                onBack = { selectedRoom = null },
                onOpenAccount = onOpenAccount,
            )
        } else {
            SdgyScaffold(
                title = "空闲教室", onBack = onBack,
                actions = {
                    // 未登录时只留登录入口，不摆点了也没用的筛选和查询。
                    if (!needLogin) {
                        IconButton(onClick = { showFilters = true }, enabled = context != null && !loading) {
                            Icon(Icons.Outlined.FilterList, contentDescription = "筛选")
                        }
                        IconButton(onClick = ::refresh, enabled = !loading) {
                            Icon(Icons.Outlined.Search, contentDescription = "查询")
                        }
                    }
                },
            ) { padding ->
                if (needLogin) {
                    LoginRequired(onLogin = onOpenAccount, modifier = Modifier.padding(padding))
                } else {
                    LazyColumn(
                        state = listState, modifier = Modifier.padding(padding).fillMaxSize(),
                        contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        item {
                            SelectionSummary(
                                date = dateText.ifBlank { context?.selectedDate?.toString().orEmpty() },
                                lessons = lessonsText, building = building, keyword = keyword,
                                onKeywordChange = { keyword = it }, onSearch = ::refresh,
                            )
                        }
                        if (error != null) {
                            item { ErrorState(error = error.orEmpty(), onRetry = ::refresh) }
                        }
                        if (loading && rooms.isEmpty()) {
                            item { LoadingState() }
                        } else if (error == null && rooms.isEmpty() && context != null) {
                            item { EmptyState() }
                        }
                        items(rooms, key = { it }) { room ->
                            ClassroomCard(room, onClick = { selectedRoom = room })
                        }
                        if (loadingMore) {
                            item { Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                            } }
                        }
                        if (!hasMore && rooms.isNotEmpty()) {
                            item { Text("已显示全部结果", style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) }
                        }
                    }
                }
            }
        }
    }

    if (showFilters) {
        context?.let { current ->
            FilterSheet(
                context = current, date = draftDate ?: dateText.ifBlank { current.selectedDate.toString() }.let(LocalDate::parse),
                lessons = SdgyFreeClassroomCodec.parseLessons(lessonsText, current.maxLesson),
                building = building, onDismiss = { showFilters = false; draftDate = null },
                onDate = { pendingDateApply = true; showFilters = false; showDate = true },
                onApply = { newDate, newLessons, newBuilding ->
                    dateText = newDate.toString()
                    draftDate = null
                    lessonsText = newLessons.toSortedSet().joinToString(",")
                    building = newBuilding
                    showFilters = false
                    refresh()
                },
            )
        }
    }
    if (showDate) {
        context?.let { current ->
            val initial = (draftDate ?: dateText.ifBlank { current.selectedDate.toString() }.let(LocalDate::parse))
            val picker = rememberDatePickerState(
                initialSelectedDateMillis = initial.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
            )
            DatePickerDialog(
                onDismissRequest = {
                    showDate = false
                    if (pendingDateApply) showFilters = true
                    pendingDateApply = false
                },
                confirmButton = { TextButton(onClick = {
                    picker.selectedDateMillis?.let {
                        val selected = java.time.Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()
                        if (pendingDateApply) draftDate = selected else dateText = selected.toString()
                    }
                    showDate = false
                    if (pendingDateApply) showFilters = true else refresh()
                    pendingDateApply = false
                }) { Text("确定") } },
                dismissButton = { TextButton(onClick = {
                    showDate = false
                    if (pendingDateApply) showFilters = true
                    pendingDateApply = false
                }) { Text("取消") } },
            ) { DatePicker(state = picker, title = null, headline = null, showModeToggle = false) }
        }
    }
}

/** 与课表、付款码一致：账号未登录，或请求因为登录问题失败时，显示统一的登录入口而不是错误卡。 */
internal fun needsSdgyLogin(loggedIn: Boolean, error: String?): Boolean =
    !loggedIn || isSdgyLoginProblem(error)

internal fun isSdgyLoginProblem(error: String?): Boolean = error?.contains("登录") == true

@Composable
private fun ClassroomScheduleScreen(
    repository: SdgyRepository,
    context: SdgyFreeClassroomContext,
    classroom: String,
    onBack: () -> Unit,
    onOpenAccount: () -> Unit,
) {
    var schedule by remember(classroom) { mutableStateOf<SdgyClassroomSchedule?>(null) }
    var refreshing by remember(classroom) { mutableStateOf(true) }
    var error by remember(classroom) { mutableStateOf<String?>(null) }
    var tick by remember(classroom) { mutableIntStateOf(0) }
    var detail by remember(classroom) { mutableStateOf<TimetableCourseSlot?>(null) }
    val requestLock = remember(classroom) { Mutex() }

    // 已有课表时刷新不清空页面，只在右上角显示进度。
    LaunchedEffect(classroom, context, tick) {
        error = null
        refreshing = true
        val result = runCatching {
            withTimeout(35_000) {
                withContext(Dispatchers.IO) {
                    requestLock.withLock {
                        repository.call { client ->
                            SdgyFreeClassroomApi.open(client).schedule(context, classroom)
                        }
                    }
                }
            }
        }
        result.onSuccess {
            schedule = it
        }.onFailure {
            if (it is CancellationException) throw it
            error = it.sdgyMessage()
        }
        refreshing = false
    }

    val dayNames = listOf("一", "二", "三", "四", "五", "六", "日")
    val current = schedule
    val slots = remember(current) {
        current?.courses?.map {
            TimetableCourseSlot(it.day, it.start, it.end, it.name, it.room, it.teacher)
        }.orEmpty()
    }
    SdgyScaffold(
        title = classroom,
        onBack = onBack,
        actions = {
            if (current != null && refreshing) {
                // 与 IconButton 同为 48dp，刷新时标题不会左右跳动。
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                }
            } else {
                IconButton(onClick = { tick++ }, enabled = !refreshing) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (current == null) {
                when {
                    refreshing -> SdgyLoading("正在加载课表…")
                    isSdgyLoginProblem(error) -> LoginRequired(onLogin = onOpenAccount)
                    else -> Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        ErrorState(error.orEmpty(), onRetry = { tick++ })
                    }
                }
            } else {
                if (error != null) {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            error.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { tick++ }) { Text("重试") }
                    }
                }
                AnimatedVisibility(
                    visible = true,
                    enter = fadeIn(tween(220)),
                    modifier = Modifier.weight(1f),
                ) {
                    TimetableWeekGrid(
                        week = current.weekNum,
                        dates = current.dates,
                        firstDayOfWeek = current.firstDayOfWeek,
                        slots = slots,
                        times = current.sections,
                        selectedDate = current.selectedDate,
                        onCourseClick = { detail = it },
                    )
                }
            }
        }
    }

    detail?.let { course ->
        AlertDialog(
            onDismissRequest = { detail = null },
            title = { Text(course.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (course.teacher.isNotBlank()) Text(course.teacher)
                    Text(
                        listOf(
                            "周${dayNames.getOrElse(course.day - 1) { course.day.toString() }} 第${course.start}-${course.end}节",
                            course.room,
                        ).joinToString("\n"),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = { TextButton(onClick = { detail = null }) { Text("关闭") } },
        )
    }
}

@Composable
private fun SelectionSummary(date: String, lessons: String, building: String, keyword: String,
                             onKeywordChange: (String) -> Unit, onSearch: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.CalendarMonth, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                Text(displayDate(date), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Text(
                "第 ${lessons.replace(",", "、")} 节" + if (building.isBlank()) "" else " · $building",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            OutlinedTextField(
                value = keyword, onValueChange = onKeywordChange, modifier = Modifier.fillMaxWidth(),
                singleLine = true, placeholder = { Text("搜索教室") },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                trailingIcon = { TextButton(onClick = onSearch) { Text("查询") } },
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            )
        }
    }
}

@Composable
private fun ClassroomCard(room: String, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(Icons.Outlined.MeetingRoom, null, modifier = Modifier.padding(10.dp), tint = MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.width(12.dp))
            Text(room, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Text("空闲", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun LoadingState() {
    Row(Modifier.fillMaxWidth().padding(vertical = 32.dp), horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(10.dp))
        Text("正在查询空闲教室", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun EmptyState() {
    Column(Modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Outlined.MeetingRoom, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        Text("这个时段没有空闲教室", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        Text("可以更换日期或节次再查", color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ErrorState(error: String, onRetry: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(error, color = MaterialTheme.colorScheme.onErrorContainer)
            Button(onClick = onRetry) { Text("重试") }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterSheet(context: SdgyFreeClassroomContext, date: LocalDate, lessons: Set<Int>,
                        building: String, onDismiss: () -> Unit, onDate: () -> Unit,
                        onApply: (LocalDate, Set<Int>, String) -> Unit) {
    var selectedLessons by remember { mutableStateOf(lessons) }
    var selectedBuilding by remember { mutableStateOf(building) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("筛选", style = MaterialTheme.typography.titleLarge)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("日期", style = MaterialTheme.typography.labelLarge)
                    Text(displayDate(date.toString()), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onDate) { Text("选择日期") }
            }
            Text("节次（可多选）", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (1..context.maxLesson).forEach { lesson ->
                    FilterChip(
                        selected = lesson in selectedLessons,
                        onClick = { selectedLessons = if (lesson in selectedLessons) selectedLessons - lesson else selectedLessons + lesson },
                        label = { Text(lesson.toString()) },
                    )
                }
            }
            if (context.buildings.isNotEmpty()) {
                Text("教学楼", style = MaterialTheme.typography.labelLarge)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = selectedBuilding.isBlank(), onClick = { selectedBuilding = "" }, label = { Text("全部") })
                    context.buildings.forEach { name ->
                        FilterChip(selected = selectedBuilding == name, onClick = {
                            selectedBuilding = if (selectedBuilding == name) "" else name
                        }, label = { Text(name) })
                    }
                }
            }
            Button(onClick = { onApply(date, selectedLessons, selectedBuilding) },
                modifier = Modifier.fillMaxWidth(), enabled = selectedLessons.isNotEmpty()) {
                Text("查询")
            }
        }
    }
}

private fun displayDate(value: String): String = runCatching {
    val date = LocalDate.parse(value)
    val weekday = when (date.dayOfWeek) {
        DayOfWeek.MONDAY -> "一"; DayOfWeek.TUESDAY -> "二"; DayOfWeek.WEDNESDAY -> "三"
        DayOfWeek.THURSDAY -> "四"; DayOfWeek.FRIDAY -> "五"; DayOfWeek.SATURDAY -> "六"
        DayOfWeek.SUNDAY -> "日"
    }
    "${date.format(DateTimeFormatter.ofPattern("M月d日", Locale.CHINA))} 星期$weekday"
}.getOrDefault(value)
