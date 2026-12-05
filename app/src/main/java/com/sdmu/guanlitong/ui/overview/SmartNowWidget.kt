package com.sdmu.guanlitong.ui.overview

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.List
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.Account
import com.sdmu.guanlitong.data.FeatureCatalog
import com.sdmu.guanlitong.data.RecentFeatureStore
import com.sdmu.guanlitong.data.ServiceCatalog
import com.sdmu.guanlitong.data.ServiceFeature
import com.sdmu.guanlitong.data.WidgetSize
import com.sdmu.guanlitong.data.cx.CxCredStore
import com.sdmu.guanlitong.data.cx.CxInboxType
import com.sdmu.guanlitong.data.cx.CxNoticeStore
import com.sdmu.guanlitong.data.cx.CxProgressStore
import com.sdmu.guanlitong.data.cx.CxSignSnapshotStore
import com.sdmu.guanlitong.data.cx.CxStudySnapshotStore
import com.sdmu.guanlitong.data.cx.belongsTo
import com.sdmu.guanlitong.data.cx.signAccountKey
import com.sdmu.guanlitong.data.cx.typeOfNtype
import com.sdmu.guanlitong.data.jwxt.CachedTimetable
import com.sdmu.guanlitong.data.jwxt.JwxtExamCache
import com.sdmu.guanlitong.data.jwxt.JwxtSource
import com.sdmu.guanlitong.data.pu.PuActions
import com.sdmu.guanlitong.data.pu.PuCache
import com.sdmu.guanlitong.data.sdgy.SdgyAppCatalog
import com.sdmu.guanlitong.data.srun.SrunStore
import com.sdmu.guanlitong.data.smartnow.SmartNowActivity
import com.sdmu.guanlitong.data.smartnow.SmartNowCatalog
import com.sdmu.guanlitong.data.smartnow.SmartNowEngine
import com.sdmu.guanlitong.data.smartnow.SmartNowExamState
import com.sdmu.guanlitong.data.smartnow.SmartNowInput
import com.sdmu.guanlitong.data.smartnow.SmartNowKind
import com.sdmu.guanlitong.data.smartnow.SmartNowNetwork
import com.sdmu.guanlitong.data.smartnow.SmartNowSign
import com.sdmu.guanlitong.data.smartnow.SmartNowSignItem
import com.sdmu.guanlitong.data.smartnow.SmartNowStudy
import com.sdmu.guanlitong.data.smartnow.SmartNowSuggestion
import com.sdmu.guanlitong.data.smartnow.SmartNowUnread
import com.sdmu.guanlitong.data.smartnow.TermProgress
import com.sdmu.guanlitong.data.zhs.ZhsProgressStore
import com.sdmu.guanlitong.data.zhs.ZhsSessionStore
import com.sdmu.guanlitong.widget.CampusZone
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDateTime

/**
 * 概览「现在可以做」：把本地数据直接读成 1–3 条能看懂的摘要。
 *
 * 优先级：进行中签到 > 考试 > 即将上课 > 刷课进行中 > 临近活动/未读 > 首课摘要/真实空档。
 * 素材全部来自本地快照与缓存（课表、考试、签到、刷课、收件箱、第二课堂），不发请求、
 * 不生成任何凭据；签到按当前账号与时效过滤，账号切换或快照陈旧不会误报。
 * 紧急内容之后，用近 7 天打开事件按「一天 24 小时」的通用概率补充最多 2 条功能入口，
 * 所有功能共用一套模型；没有足够内容就整卡不出现，不硬凑。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SmartNowWidget(
    size: WidgetSize,
    cached: CachedTimetable?,
    accounts: Map<String, Account>,
    jwxtSource: JwxtSource,
    /** 与考试页请求时一致的教务根地址（AppRoot 的 access.origin，随来源切换更新）。 */
    examOrigin: String,
    recentFeatures: RecentFeatureStore?,
    /** 编辑页/添加面板的预览：没有真实内容时允许显示明确标注的示例。 */
    preview: Boolean = false,
    onOpenFeature: (ServiceFeature) -> Unit,
) {
    val context = LocalContext.current
    val examsVersion by JwxtExamCache.version.collectAsState()
    var now by remember { mutableStateOf(LocalDateTime.now(CampusZone)) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000)
            now = LocalDateTime.now(CampusZone)
        }
    }

    // 与考试页写入端同一套身份：来源 + 请求时的根地址 + 当前登录的活动账号。
    val activeAccount = (if (jwxtSource == JwxtSource.Grab) accounts["grab"] else accounts["jwxt"])
        ?.takeIf { it.loggedIn }
    val account = activeAccount?.username.orEmpty()
    val examCache = remember(context, examsVersion, jwxtSource, examOrigin, account) {
        if (examOrigin.isBlank() || account.isBlank()) {
            null
        } else {
            JwxtExamCache.peek(context, jwxtSource.key, examOrigin, account)
        }
    }
    val exams = examCache?.exams.orEmpty()
    val examState = remember(activeAccount, examOrigin, examCache) {
        SmartNowExamState(
            loggedIn = activeAccount != null,
            configured = examOrigin.isNotBlank(),
            cachePresent = examCache != null,
        )
    }
    // 学习通本地快照：签到按当前账号过滤，账号切换后旧账号数据不会串进来。
    val cxAccountKey = remember(context) {
        CxCredStore(context).session?.let(::signAccountKey).orEmpty()
    }
    val cxLoggedIn = cxAccountKey.isNotBlank()
    val signLive by CxSignSnapshotStore.state(context).collectAsState()
    val studyLive by CxStudySnapshotStore.state(context).collectAsState()
    val sign = remember(signLive, cxAccountKey) {
        signLive?.takeIf { it.belongsTo(cxAccountKey) }?.let { snapshot ->
            SmartNowSign(
                updatedAtMs = snapshot.updatedAtMs,
                items = snapshot.ongoingSorted().map {
                    SmartNowSignItem(
                        courseName = it.courseName,
                        modeLabel = it.modeLabel,
                        endsAtMs = it.endsAtMs,
                    )
                },
            )
        }
    }
    val study = remember(studyLive, cxAccountKey) {
        studyLive?.takeIf { cxLoggedIn }?.let { snapshot ->
            SmartNowStudy(
                updatedAtMs = snapshot.updatedAtMs,
                running = snapshot.running,
                courseName = snapshot.courseName,
                percent = snapshot.overallPercent.takeIf { snapshot.total > 0 },
            )
        }
    }
    // 收件箱没有版本流：按 5 分钟一档重读本地库，避免每 30 秒解析一遍。
    val unreadBucket = now.toLocalDate().toEpochDay() * 288L + now.hour * 12L + now.minute / 5
    val unread = remember(context, cxAccountKey, unreadBucket) {
        readUnread(context, cxAccountKey)
    }
    val network = remember(context, unreadBucket) { readNetwork(context) }
    // 学期进度只读本地快照：知到列表刷新时写、学习通扫描/刷课结束时写，不发请求。
    val zhsAccount = remember(context) { ZhsSessionStore(context.applicationContext).account }
    val zhsProgress = remember(context, zhsAccount, now) {
        zhsAccount?.let { ZhsProgressStore.load(context, it) }
    }
    val cxProgress = remember(context, cxAccountKey, now) {
        CxProgressStore.load(context, cxAccountKey)
    }
    val cxCourseCount = remember(cxAccountKey, now) {
        com.sdmu.guanlitong.data.refresh.CxCourseListStore.peek(cxAccountKey)?.value?.size ?: 0
    }
    val termProgress = remember(cached, now, zhsProgress, cxProgress, cxCourseCount) {
        TermProgress.evaluate(
            timetable = cached?.timetable,
            cachedAt = cached?.savedAt ?: 0L,
            now = now,
            zhs = zhsProgress,
            cx = cxProgress,
            cxCourseCount = cxCourseCount,
        )
    }
    val puVersion by PuCache.version.collectAsState()
    val puCache = remember(context, puVersion) { PuCache.peek(context) }
    val activities = remember(puCache) {
        puCache?.activities.orEmpty().mapNotNull { activity ->
            val start = PuActions.tsMs(activity.startTime)
            if (start <= 0L) return@mapNotNull null
            SmartNowActivity(
                name = activity.name,
                startMs = start,
                endMs = PuActions.tsMs(activity.endTime),
                place = activity.address.ifBlank { activity.signPlace },
            )
        }
    }

    val catalog = remember { smartNowCatalog() }
    // counts 在每次打开历史变化时发射；用它让 eventsSnapshot 与建议同步更新。
    val openEventsVersion by (recentFeatures?.openEventsVersion ?: remember {
        kotlinx.coroutines.flow.MutableStateFlow(0)
    }).collectAsState()
    val recentEvents = remember(recentFeatures, openEventsVersion) {
        recentFeatures?.eventsSnapshot().orEmpty()
    }
    val activityCacheSavedAt = puCache?.savedAt

    val suggestions = remember(
        now,
        cached,
        exams,
        recentEvents,
        sign,
        study,
        unread,
        activities,
        activityCacheSavedAt,
        network,
        examState,
        termProgress,
    ) {
        SmartNowEngine.suggest(
            input = SmartNowInput(
                now = now,
                cached = cached,
                exams = exams,
                recentEvents = recentEvents,
                sign = sign,
                study = study,
                unread = unread,
                activities = activities,
                activitiesFresh = SmartNowEngine.isActivityCacheFresh(
                    savedAt = activityCacheSavedAt,
                    nowMs = now.atZone(CampusZone).toInstant().toEpochMilli(),
                ),
                network = network,
                examState = examState,
                termProgress = termProgress,
            ),
            catalog = catalog,
        )
    }
    val shown = when {
        suggestions.isNotEmpty() -> suggestions
        preview -> PREVIEW_SAMPLES
        else -> return
    }

    val featuresById = remember { smartNowFeatures().associateBy { it.id } }
    var showAll by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // 选中事项后先播完收起动画，再移除面板并打开功能。
    val openFromSheet: (ServiceFeature) -> Unit = { feature ->
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            if (!sheetState.isVisible) {
                showAll = false
                onOpenFeature(feature)
            }
        }
    }
    val rows = remember(shown, featuresById) {
        shown.mapNotNull { suggestion ->
            if (suggestion.kind == SmartNowKind.MORE) {
                suggestion to null
            } else {
                featuresById[suggestion.featureId]?.let { suggestion to it }
            }
        }
    }
    if (rows.isEmpty()) return

    WidgetCard(
        title = "现在可以做",
        size = size,
        titleStyle = MaterialTheme.typography.titleLarge,
        headerTopPadding = 12.dp,
        headerGap = 16.dp,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            rows.forEachIndexed { index, (suggestion, feature) ->
                if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                }
                SmartNowRow(
                    suggestion = suggestion,
                    icon = feature?.icon ?: Icons.AutoMirrored.Outlined.List,
                    iconUrl = feature?.iconUrl.orEmpty(),
                    onClick = {
                        if (feature != null) onOpenFeature(feature) else showAll = true
                    },
                )
            }
        }
    }

    if (showAll) {
        val overflow = rows.firstOrNull { it.first.kind == SmartNowKind.MORE }
            ?.first?.overflow.orEmpty()
        ModalBottomSheet(
            onDismissRequest = { showAll = false },
            sheetState = sheetState,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "全部重要事项",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                overflow.forEach { suggestion ->
                    featuresById[suggestion.featureId]?.let { feature ->
                        SmartNowRow(
                            suggestion = suggestion,
                            icon = feature.icon,
                            iconUrl = feature.iconUrl,
                            onClick = { openFromSheet(feature) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SmartNowRow(
    suggestion: SmartNowSuggestion,
    icon: ImageVector,
    iconUrl: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.secondaryContainer,
        ) {
            Box(
                modifier = Modifier.size(30.dp),
                contentAlignment = Alignment.Center,
            ) {
                val remote = com.sdmu.guanlitong.ui.components.rememberRemoteIcon(iconUrl)
                if (remote != null) {
                    androidx.compose.foundation.Image(
                        bitmap = remote,
                        contentDescription = null,
                        contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                        modifier = Modifier.size(20.dp),
                    )
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = suggestion.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = suggestion.reason,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** 本地收件箱未读：只统计当前账号、只读本地库。 */
private fun readUnread(context: Context, accountKey: String): SmartNowUnread? {
    if (accountKey.isBlank()) return null
    val important = CxNoticeStore(context).notices(accountKey)
        .filter { !it.localRead && isImportantNotice(it.ntype) }
    val latest = important.maxByOrNull { it.timeMs } ?: return null
    return SmartNowUnread(
        importantCount = important.size,
        latestTitle = latest.title.takeIf { it.isNotBlank() } ?: "通知",
        latestAtMs = latest.timeMs,
    )
}

/** 只把能可靠判断的通知类/考试类放进重要层；不解析正文猜截止时间。 */
private fun isImportantNotice(ntype: String): Boolean =
    typeOfNtype(ntype).let { it == CxInboxType.NOTICE || it == CxInboxType.EXAM }

/** 校园网只认最近一次自动认证的明确失败；未开启自动认证时不读状态，更不当成离线。 */
private fun readNetwork(context: Context): SmartNowNetwork? {
    val store = SrunStore(context)
    if (!store.isAutoEnabled()) return null
    val state = store.autoState()
    if (!state.outcomeKey.endsWith("Failure")) return null
    return SmartNowNetwork(
        attemptedAtMs = state.attemptedAt,
        failed = true,
        message = state.message,
    )
}

/** 只是预览条目，不在正式卡里出现；每行都明确写「示例」。 */
private val PREVIEW_SAMPLES = listOf(
    SmartNowSuggestion(
        featureId = SmartNowEngine.CX_SIGN_ID,
        title = "签到 · 剩 8 分钟",
        reason = "示例 · 高等数学 · 手势签到",
        score = 0,
        key = "preview-sign",
    ),
    SmartNowSuggestion(
        featureId = SmartNowEngine.EXAMS_ID,
        title = "考试 · 明天上午 09:00",
        reason = "示例 · 大学英语 · @博学楼 201",
        score = 0,
        key = "preview-exam",
    ),
    SmartNowSuggestion(
        featureId = SmartNowEngine.TIMETABLE_ID,
        title = "课表 · 今天第一节 16:00",
        reason = "示例 · 羽毛球俱乐部1",
        score = 0,
        key = "preview-class",
    ),
)

// ── 目录 ────────────────────────────────────────────────────

private fun smartNowFeatures(): List<ServiceFeature> {
    val sdgyApps = SdgyAppCatalog.fallback()
        .flatMap { group -> group.apps }
        .map { FeatureCatalog.sdgyApp(it) }
    return FeatureCatalog.features + sdgyApps
}

private fun smartNowCatalog(): SmartNowCatalog {
    val features = smartNowFeatures()
    return SmartNowCatalog(
        titles = features.associate { it.id to it.title },
        freeClassroomId = features.firstOrNull { it.title.contains("空闲教室") }?.id,
        services = features.associate { it.id to (ServiceCatalog.byId(it.serviceId)?.name ?: it.serviceId) },
    )
}
