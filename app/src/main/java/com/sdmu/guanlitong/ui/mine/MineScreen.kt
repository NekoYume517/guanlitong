package com.sdmu.guanlitong.ui.mine

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.IconButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.BuildConfig
import com.sdmu.guanlitong.data.Account
import com.sdmu.guanlitong.data.FeatureCatalog
import com.sdmu.guanlitong.data.RecentFeatureStore
import com.sdmu.guanlitong.data.SchoolService
import com.sdmu.guanlitong.data.ServiceCatalog
import com.sdmu.guanlitong.data.jwxt.JwxtSource
import com.sdmu.guanlitong.data.smartnow.DailyRoutine
import com.sdmu.guanlitong.ui.components.ServiceBadge
import com.sdmu.guanlitong.ui.components.SectionTitle
import com.sdmu.guanlitong.ui.components.StatusDot
import com.sdmu.guanlitong.ui.update.UpdateState
import com.sdmu.guanlitong.ui.update.updateStatusText
import com.sdmu.guanlitong.widget.CampusZone
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun MineScreen(
    accounts: Map<String, Account>,
    onOpenAccount: (SchoolService) -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier,
    jwxtSource: JwxtSource = JwxtSource.Official,
    versionName: String = "",
    updateState: UpdateState = UpdateState.Idle,
    onCheckUpdate: () -> Unit = {},
    onShowOnboarding: () -> Unit = {},
    onOpenAccountManagement: () -> Unit = {},
    onOpenSmartNowDebug: () -> Unit = {},
    onOpenLlmSettings: () -> Unit = {},
) {
    val accountServices = ServiceCatalog.accountServices
    // 账号入口只有一个，登录状态跟随当前教务数据来源显示。
    fun statusAccountOf(service: SchoolService): Account? =
        accounts[if (service.id == "jwxt" && jwxtSource == JwxtSource.Grab) "grab" else service.id]

    val loggedInCount = accountServices.count { statusAccountOf(it)?.loggedIn == true }
    var showClearDialog by remember { mutableStateOf(false) }
    var showAboutDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 120.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ProfileCard(
                loggedInCount = loggedInCount,
                totalCount = accountServices.size,
                onOpenAccountManagement = onOpenAccountManagement,
            )
        }
        item {
            SectionTitle(
                text = "应用设置",
                modifier = Modifier.padding(top = 12.dp, bottom = 2.dp),
            )
        }
        item {
            SettingsRow(
                icon = Icons.Outlined.Psychology,
                title = "大模型 API",
                subtitle = "管理模型配置，密钥只保存在本机",
                onClick = onOpenLlmSettings,
            )
        }
        item {
            SettingsRow(
                icon = Icons.Outlined.SystemUpdate,
                title = "检查更新",
                subtitle = updateStatusText(updateState, versionName),
                onClick = onCheckUpdate,
            )
        }
        item {
            SettingsRow(
                icon = Icons.Outlined.Slideshow,
                title = "重看启动引导",
                subtitle = "再看一遍首次使用的介绍",
                onClick = onShowOnboarding,
            )
        }
        item {
            SettingsRow(
                icon = Icons.Outlined.Info,
                title = "关于管院通",
                subtitle = "非官方校园服务整合工具",
                onClick = { showAboutDialog = true },
            )
        }
        item {
            SettingsRow(
                icon = Icons.Outlined.DeleteOutline,
                title = "退出全部账号",
                subtitle = "退出账号并删除登录信息、课表缓存",
                destructive = true,
                onClick = { showClearDialog = true },
            )
        }
        if (BuildConfig.DEBUG) {
            item {
                SettingsRow(
                    icon = Icons.Outlined.Info,
                    title = "智能推荐调试",
                    subtitle = "查看推荐概率与数据来源",
                    onClick = onOpenSmartNowDebug,
                )
            }
        }
        item {
            Text(
                text = "管院通 ${versionName.ifBlank { BuildConfig.VERSION_NAME }} · 仅用于个人学习与校园生活",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            )
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("退出全部账号？") },
            text = { Text("教务系统、抢课助手、山管 App、第二课堂、学习通和知到的账号、密码、网页登录状态和课表缓存都会被删除，需要重新登录。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        onClearAll()
                    },
                ) { Text("退出并清除") }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("取消") }
            },
        )
    }

    if (showAboutDialog) {
        AlertDialog(
            onDismissRequest = { showAboutDialog = false },
            title = { Text("关于管院通") },
            text = {
                Text(
                    "查课表、成绩、考试和选课，管理教务与山管 App 账号。\n\n" +
                        "本应用由学生开发，与山东管理学院官方无关。",
                )
            },
            confirmButton = {
                TextButton(onClick = { showAboutDialog = false }) { Text("关闭") }
            },
        )
    }
}

@Composable
fun AccountManagementScreen(
    accounts: Map<String, Account>,
    jwxtSource: JwxtSource,
    onBack: () -> Unit,
    onOpenAccount: (SchoolService) -> Unit,
    modifier: Modifier = Modifier,
) {
    val accountServices = ServiceCatalog.accountServices
    fun statusAccountOf(service: SchoolService): Account? =
        accounts[if (service.id == "jwxt" && jwxtSource == JwxtSource.Grab) "grab" else service.id]

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("账号管理") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(accountServices.size) { index ->
                val service = accountServices[index]
                AccountRow(service, statusAccountOf(service)) { onOpenAccount(service) }
            }
        }
    }
}

@Composable
private fun ProfileCard(
    loggedInCount: Int,
    totalCount: Int,
    onOpenAccountManagement: () -> Unit,
) {
    Card(
        onClick = onOpenAccountManagement,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(62.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(34.dp),
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "我的校园账号",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "已登录 $loggedInCount/$totalCount 个服务",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun AccountRow(
    service: SchoolService,
    account: Account?,
    onClick: () -> Unit,
) {
    val loggedIn = account?.loggedIn == true
    OutlinedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ServiceBadge(service = service, size = 42.dp)
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = service.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = account?.displayName?.takeIf { it.isNotBlank() } ?: "未登录",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StatusDot(loggedIn = loggedIn)
            Spacer(modifier = Modifier.width(10.dp))
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    OutlinedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
// ── 智能推荐调试（仅 Debug） ─────────────────────────────────

/**
 * 展示 DailyRoutine 给每个功能排出的 24 小时推荐时段，供调试排查。
 *
 * 只读 RecentFeatureStore 的事件快照，不写盘、不联网；30 秒 tick 刷新当前时刻。
 * 推荐时段与来源来自纯 JVM 的 [DailyRoutine.hourlyPlan] / [DailyRoutine.featurePlans]，
 * 不改变生产推荐语义。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartNowDebugScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = remember(context) { RecentFeatureStore.get(context) }
    val counts by store.counts.collectAsState()
    val events = remember(counts) { store.eventsSnapshot() }
    var now by remember { mutableStateOf(LocalDateTime.now(CampusZone)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = LocalDateTime.now(CampusZone)
        }
    }

    val features = remember { FeatureCatalog.features }
    val titles = remember(features) { features.associate { it.id to it.title } }
    val currentType = DailyRoutine.dayTypeOf(now.toLocalDate())
    var selectedType by remember { mutableStateOf<DailyRoutine.DayType?>(null) }
    val viewType = selectedType ?: currentType
    val featureIds = remember(features) { features.map { it.id } }
    val stats = remember(events, now, viewType) {
        DailyRoutine.debugStats(events, now, viewType, featureIds)
    }
    val hourlyPlan = remember(events, now.toLocalDate(), viewType, featureIds) {
        DailyRoutine.hourlyPlan(events, now.toLocalDate(), viewType, featureIds)
    }
    val featurePlans = remember(hourlyPlan) {
        DailyRoutine.featurePlans(hourlyPlan).associateBy { it.featureId }
    }
    val ordered = remember(stats, featurePlans) {
        // 稳定排序：有推荐的按最早小时靠前，没有的排在后面，组内保留原概率顺序。
        stats.sortedBy { featurePlans[it.featureId]?.ranges?.firstOrNull()?.first ?: 24 }
    }
    val top = ordered.take(6)
    var showAll by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("智能推荐调试") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Row(
                                modifier = Modifier.weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                DailyRoutine.DayType.entries.forEach { type ->
                                    FilterChip(
                                        selected = viewType == type,
                                        onClick = { selectedType = type },
                                        label = { Text(typeLabel(type)) },
                                    )
                                }
                            }
                            Text(
                                text = nowRecommendation(hourlyPlan, titles, now),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        HourlyPlanTimeline(
                            plansByFeature = featurePlans,
                            currentTime = now.toLocalTime(),
                            titles = titles,
                        )
                        top.forEach { stat ->
                            DebugPlanRow(
                                stat = stat,
                                title = titles[stat.featureId],
                                plan = featurePlans[stat.featureId],
                                now = now,
                            )
                        }
                        if (stats.size > top.size) {
                            TextButton(onClick = { showAll = true }) {
                                Text("查看全部（${stats.size}）")
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAll) {
        ModalBottomSheet(
            onDismissRequest = { showAll = false },
            sheetState = sheetState,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text(
                        text = "智能推荐调试 · 全部功能",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                items(ordered.size) { index ->
                    val stat = ordered[index]
                    DebugPlanRow(
                        stat = stat,
                        title = titles[stat.featureId],
                        plan = featurePlans[stat.featureId],
                        now = now,
                    )
                }
            }
        }
    }
}

/** 顶部时间轴的当前推荐说明：`现在 8:00 · 课表、我的课程`。 */
private fun nowRecommendation(
    plans: List<DailyRoutine.HourPlan>,
    titles: Map<String, String>,
    now: LocalDateTime,
): String {
    val names = plans.getOrNull(now.hour)?.featureIds.orEmpty().map { titles[it] ?: it }
    val clock = now.toLocalTime().format(DEBUG_TIME)
    return if (names.isEmpty()) "现在没有推荐" else "现在 $clock · ${names.joinToString("、")}"
}

private val SERVICE_SHORT_NAMES = mapOf(
    "cx" to "超星",
    "zhs" to "知到",
    "jwxt" to "教务",
    "pu" to "二课",
    "sdgy" to "一卡通",
)

/** 时间轴左标签：只有在标题重名时才追加服务短名，避免两行都叫「我的课程」。 */
private fun timelineLabel(
    featureId: String,
    titles: Map<String, String>,
    duplicateTitles: Set<String>,
): String {
    val title = titles[featureId] ?: featureId
    if (title !in duplicateTitles) return title
    val prefix = featureId.substringBefore('.')
    return "$title·${SERVICE_SHORT_NAMES[prefix] ?: prefix}"
}

/** 相邻整点区间格式化为 `07:00–10:00`。 */
private fun formatHourRange(range: IntRange): String =
    "%02d:00–%02d:00".format(range.first, range.last + 1)

private fun formatHourRanges(ranges: List<IntRange>): String =
    if (ranges.isEmpty()) "今天不推荐" else "推荐 " + ranges.joinToString("、") { formatHourRange(it) }

/**
 * 「24 小时推荐」时间轴：左侧功能名，右侧 24 小时轨道，相邻整点合并成段，
 * 所有轨道共用当前时刻竖线；底轴只标 0/6/12/18/24。
 */
@Composable
private fun HourlyPlanTimeline(
    plansByFeature: Map<String, DailyRoutine.FeaturePlan>,
    currentTime: java.time.LocalTime,
    titles: Map<String, String>,
) {
    val primary = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val ink = MaterialTheme.colorScheme.onSurfaceVariant
    val rows = plansByFeature.values
        .filter { it.ranges.isNotEmpty() }
        .sortedWith(
            compareBy<DailyRoutine.FeaturePlan> { it.ranges.first().first }
                .thenByDescending { it.ranges.sumOf { range -> range.last - range.first + 1 } },
        )
        .take(8)
    val duplicateTitles = rows
        .groupBy { titles[it.featureId] ?: it.featureId }
        .filterValues { it.size > 1 }
        .keys
    val nowHour = currentTime.hour + currentTime.minute / 60f
    val rowHeight = 22.dp
    val axisHeight = 18.dp
    // 能完整放下「我的课程·超星」这类 7 个汉字；再长的标题仍然省略。
    val labelWidth = 96.dp
    val trackHeight = rowHeight * rows.size + axisHeight

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(trackHeight)
            .semantics {
                contentDescription = "24 小时推荐时间轴，共 ${rows.size} 个功能"
            },
    ) {
        val textPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = ink.toArgb()
            textSize = 11.dp.toPx()
        }
        // 按最长标签实测宽度放宽，96dp 起、110dp 封顶，避免后缀被省略又不挤压轨道。
        val longestLabel = rows.maxOfOrNull {
            textPaint.measureText(timelineLabel(it.featureId, titles, duplicateTitles))
        } ?: 0f
        val label = (longestLabel + 8.dp.toPx())
            .coerceIn(labelWidth.toPx(), 110.dp.toPx())
        val right = 4.dp.toPx()
        val rowPx = rowHeight.toPx()
        val trackWidth = size.width - label - right
        fun x(hour: Float) = label + trackWidth * (hour / 24f)
        val axisPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = ink.toArgb()
            textSize = 10.dp.toPx()
        }

        rows.forEachIndexed { index, featurePlan ->
            val centerY = rowPx * (index + 0.5f)
            val title = timelineLabel(featurePlan.featureId, titles, duplicateTitles)
            drawContext.canvas.nativeCanvas.drawText(
                android.text.TextUtils.ellipsize(title, android.text.TextPaint(textPaint), label - 8.dp.toPx(), android.text.TextUtils.TruncateAt.END).toString(),
                0f,
                centerY + 4.dp.toPx(),
                textPaint,
            )
            drawLine(
                grid.copy(alpha = 0.35f),
                androidx.compose.ui.geometry.Offset(label, centerY),
                androidx.compose.ui.geometry.Offset(size.width - right, centerY),
                1.dp.toPx(),
            )
            featurePlan.ranges.forEach { segment ->
                val startX = x(segment.first.toFloat())
                val endX = x(segment.last + 1f)
                drawRoundRect(
                    color = primary,
                    topLeft = androidx.compose.ui.geometry.Offset(startX, centerY - 3.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(endX - startX, 6.dp.toPx()),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()),
                )
            }
        }

        val markerX = x(nowHour)
        drawLine(
            primary.copy(alpha = 0.55f),
            androidx.compose.ui.geometry.Offset(markerX, 0f),
            androidx.compose.ui.geometry.Offset(markerX, rowPx * rows.size),
            1.dp.toPx(),
        )
        drawCircle(primary, radius = 3.dp.toPx(), center = androidx.compose.ui.geometry.Offset(markerX, 3.dp.toPx()))

        for (hour in listOf(0, 6, 12, 18, 24)) {
            val labelX = (x(hour.toFloat()) - 6.dp.toPx()).coerceAtLeast(0f)
            drawContext.canvas.nativeCanvas.drawText(
                hour.toString(),
                labelX,
                rowPx * rows.size + 12.dp.toPx(),
                axisPaint,
            )
        }
    }
}

private fun typeLabel(type: DailyRoutine.DayType): String = when (type) {
    DailyRoutine.DayType.WORKDAY -> "工作日"
    DailyRoutine.DayType.WEEKEND -> "周末"
}

@Composable
private fun DebugPlanRow(
    stat: DailyRoutine.DebugStat,
    title: String?,
    plan: DailyRoutine.FeaturePlan?,
    now: LocalDateTime,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title ?: stat.featureId,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = formatHourRanges(plan?.ranges.orEmpty()),
            style = MaterialTheme.typography.labelMedium,
            color = if (plan == null) {
                MaterialTheme.colorScheme.onSurfaceVariant
            } else {
                MaterialTheme.colorScheme.primary
            },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.End,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            text = planMeta(stat, plan, now),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 第二行：推荐时段按全天推荐整点聚合来源与天数；没有推荐时才用当前时段的天数。 */
private fun planMeta(
    stat: DailyRoutine.DebugStat,
    plan: DailyRoutine.FeaturePlan?,
    now: LocalDateTime,
): String = buildString {
    append(stat.featureId)
    append(" · ")
    if (plan == null) {
        append(
            when {
                stat.featureDays >= DailyRoutine.MIN_DISTINCT_DAYS -> "真实"
                stat.fromPrior -> "预设"
                else -> "无数据"
            },
        )
        append(" ${stat.featureDays}/${stat.activeDays}")
        if (stat.lastOpenedAt > 0L) {
            append(" · 最近 ")
            append(debugTimeLabel(stat.lastOpenedAt, now))
        }
    } else {
        append(if (plan.fromHabit) "真实" else "预设")
        append(" ${plan.featureDays}/${plan.activeDays}")
        if (plan.lastOpenedAt > 0L) {
            append(" · 最近 ")
            append(debugTimeLabel(plan.lastOpenedAt, now))
        }
    }
}

private fun debugTimeLabel(atMs: Long, now: LocalDateTime): String {
    val at = Instant.ofEpochMilli(atMs).atZone(CampusZone)
    val clock = at.toLocalTime().format(DEBUG_TIME)
    return if (at.toLocalDate() == now.toLocalDate()) {
        clock
    } else {
        "${at.monthValue}/${at.dayOfMonth} $clock"
    }
}

private val DEBUG_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm", Locale.CHINA)
