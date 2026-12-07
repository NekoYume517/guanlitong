package com.sdmu.guanlitong.ui.features

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AddToHomeScreen
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.HistoryToggleOff
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.content.Context
import android.os.Build
import androidx.activity.compose.BackHandler
import com.sdmu.guanlitong.data.Account
import com.sdmu.guanlitong.data.FavoriteStore
import com.sdmu.guanlitong.data.FeatureAction
import com.sdmu.guanlitong.data.FEATURE_LAYOUT_PREF_KEY
import com.sdmu.guanlitong.data.FEATURE_LIST_STYLE_PREF_KEY
import com.sdmu.guanlitong.data.FeatureCatalog
import com.sdmu.guanlitong.data.FeatureGridMetrics
import com.sdmu.guanlitong.data.registry.EntryRegistry
import com.sdmu.guanlitong.data.isVisible
import com.sdmu.guanlitong.data.FeatureLayoutMode
import com.sdmu.guanlitong.data.FeatureListStyle
import com.sdmu.guanlitong.data.LoginMode
import com.sdmu.guanlitong.data.RecentFeatureCount
import com.sdmu.guanlitong.data.RecentFeatureStore
import com.sdmu.guanlitong.data.SchoolService
import kotlinx.coroutines.launch
import com.sdmu.guanlitong.data.SdgyPage
import com.sdmu.guanlitong.data.ServiceCatalog
import com.sdmu.guanlitong.data.ServiceFeature
import com.sdmu.guanlitong.data.sdgy.SdgyAppCatalog
import com.sdmu.guanlitong.data.sdgy.SdgyAppEntry
import com.sdmu.guanlitong.data.sdgy.SdgyAppGroup
import com.sdmu.guanlitong.data.sdgy.SdgyAppsStore
import com.sdmu.guanlitong.data.targetServiceId
import com.sdmu.guanlitong.ui.components.FeatureLongPressMenu
import com.sdmu.guanlitong.ui.components.FlowChipRow
import com.sdmu.guanlitong.ui.components.LongPressMenuItem
import com.sdmu.guanlitong.ui.sdgy.SdgyAppsContent

/**
 * 功能页：左侧是纯文字的服务二级栏，右侧是该服务的功能胶囊（两列）。
 *
 * 顶部搜索会跨所有服务检索功能；不搜索时只看当前服务。
 * 功能定义都在 [FeatureCatalog]，点击后的跳转由外层处理。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun FeaturesScreen(
    accounts: Map<String, Account>,
    selectedServiceId: String,
    onSelectService: (String) -> Unit,
    query: String,
    onQueryChange: (String) -> Unit,
    onOpenFeature: (ServiceFeature) -> Unit,
    onOpenAccount: (SchoolService) -> Unit,
    onOpenSdgyNative: (SdgyPage) -> Unit = { _ -> },
    onOpenSdgyWeb: (title: String, appId: String, url: String, lx: String) -> Unit = { _, _, _, _ -> },
    /** 由 AppRoot 保存，覆盖页退出后仍保留各服务右侧面板的滚动位置。 */
    scrollStates: MutableMap<String, ScrollState>,
    searchScrollState: ScrollState,
    sdgyListState: LazyListState,
    modifier: Modifier = Modifier,
    dataSourceLabel: String? = null,
    statusAccount: Account? = null,
    /** 数据来源是教务助手时，才展示抢课任务这类教务助手专属功能。 */
    grabSource: Boolean = false,
    /** 功能页的收藏；由 AppRoot 持有，切换页面后收藏不丢。 */
    favorites: FavoriteStore,
    recentFeatures: RecentFeatureStore,
    /** 根底栏高度：内容区在底栏上方结束，不滚到底栏下面。 */
    bottomBarHeight: Dp = 0.dp,
) {
    val context = LocalContext.current
    // 「最近使用」插在收藏和教务系统之间；两个特殊分类都不需要登录服务。
    // 插件安装/卸载会 bump revision，功能页随之重组出新分类。
    val registryRevision by EntryRegistry.revision.collectAsState()
    val services = remember(registryRevision) {
        listOf(FAVORITES_TAB, RECENT_TAB) + ServiceCatalog.featureServices
    }
    val selected = services.firstOrNull { it.id == selectedServiceId } ?: ServiceCatalog.featureServices.first()
    val account = accounts[selected.id]

    // 山管功能表由本页持有：山管面板刷新后写回这里，收藏页立刻能看到新条目。
    var sdgyGroups by remember {
        mutableStateOf(SdgyAppsStore.load(context)?.groups ?: SdgyAppCatalog.fallback())
    }

    val favoriteIds by favorites.ids.collectAsState()
    val favoriteFeatures = remember(favoriteIds, sdgyGroups) {
        favoriteIds.mapNotNull { id -> resolveFavorite(id, sdgyGroups) }
    }
    val favoriteIdSet = remember(favoriteIds) { favoriteIds.toSet() }
    val recentCounts by recentFeatures.counts.collectAsState()
    val recentFeaturesList = remember(recentCounts, sdgyGroups) {
        recentCounts.mapNotNull { count ->
            resolveFeature(count.featureId, sdgyGroups)?.let { count to it }
        }
    }
    LaunchedEffect(selectedServiceId) {
        if (selectedServiceId == RECENT_ID) {
            recentFeatures.refresh()
            while (true) {
                kotlinx.coroutines.delay(60_000)
                recentFeatures.refresh()
            }
        }
    }

    // 右上角三个点切换布局：按分类查看（默认），或把全部服务平铺成一页。
    // 选择存在本机，下次打开还是上次那种。
    val layoutPrefs = remember(context) {
        context.getSharedPreferences("guanlitong_ui", Context.MODE_PRIVATE)
    }
    var layoutMode by remember {
        mutableStateOf(
            FeatureLayoutMode.fromKey(layoutPrefs.getString(FEATURE_LAYOUT_PREF_KEY, null)),
        )
    }
    var layoutMenuOpen by remember { mutableStateOf(false) }
    // 列表样式与「按分类/全部平铺」相互独立，存在同一个偏好文件里，默认流式。
    var listStyle by remember {
        mutableStateOf(
            FeatureListStyle.fromKey(layoutPrefs.getString(FEATURE_LIST_STYLE_PREF_KEY, null)),
        )
    }

    // 长按胶囊弹菜单，点了「收藏 / 取消收藏」才真的改。
    var menuTarget by remember { mutableStateOf<LongPressTarget?>(null) }
    val menuSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var menuVisible by remember { mutableStateOf(false) }
    // 关闭菜单统一走这里：先播退场动画，播完由 onDismiss 真正移除。
    val closeMenu = remember {
        { menuVisible = false }
    }
    // 收藏结果用页面内的提示条：系统 Toast 在弹层关闭的同一瞬间弹出时，
    // 部分真机会把它放大到整屏，页面内的提示条不另开窗口，没有这个问题。
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val toggleFavorite: (ServiceFeature) -> Unit = remember(favorites, scope, snackbarHostState) {
        { feature ->
            val removing = favorites.isFavorite(feature.id)
            if (removing) favorites.remove(feature.id) else favorites.add(feature.id)
            menuVisible = false
            scope.launch {
                snackbarHostState.currentSnackbarData?.dismiss()
                snackbarHostState.showSnackbar(
                    message = if (removing) "已取消收藏「${feature.title}」" else "已收藏「${feature.title}」",
                    duration = SnackbarDuration.Short,
                )
            }
        }
    }
    val openMenuFor: (ServiceFeature, Rect) -> Unit = remember(favorites, listStyle) {
        { feature, anchor ->
            if (menuTarget == null) {
                menuTarget = LongPressTarget(
                    feature = feature,
                    anchor = anchor,
                    favorited = favorites.isFavorite(feature.id),
                    style = listStyle,
                )
                menuVisible = true
            }
        }
    }
    val openMenuForEntry: (SdgyAppEntry, Rect) -> Unit = remember(favorites, listStyle) {
        { entry, anchor -> openMenuFor(FeatureCatalog.sdgyApp(entry), anchor) }
    }
    // 「收藏」分类里的胶囊不标星，浮起的那份也保持一致。
    val openMenuForFavorite: (ServiceFeature, Rect) -> Unit = remember(favorites, listStyle) {
        { feature, anchor ->
            if (menuTarget == null) {
                menuTarget = LongPressTarget(
                    feature = feature,
                    anchor = anchor,
                    favorited = false,
                    style = listStyle,
                )
                menuVisible = true
            }
        }
    }
    fun openRecentMenu(
        feature: ServiceFeature,
        count: RecentFeatureCount,
        anchor: Rect,
        source: FeatureMenuSource,
    ) {
        if (menuTarget != null) return
        val spec = featureMenuSpec(source)
        menuTarget = LongPressTarget(
            feature = feature,
            anchor = anchor,
            favorited = favorites.isFavorite(feature.id),
            recentCount = if (spec.useRecentRow) count else null,
            showRemoveRecent = spec.showRemoveRecent,
            style = listStyle,
        )
        menuVisible = true
    }
    val openMenuForRecent: (ServiceFeature, RecentFeatureCount, Rect) -> Unit = remember(favorites, listStyle) {
        { feature, count, anchor ->
            openRecentMenu(feature, count, anchor, FeatureMenuSource.RecentTab)
        }
    }
    val openMenuForRecentStacked: (ServiceFeature, RecentFeatureCount, Rect) -> Unit = remember(favorites, listStyle) {
        { feature, count, anchor ->
            openRecentMenu(feature, count, anchor, FeatureMenuSource.RecentStacked)
        }
    }
    // 主布局与样式切换都要收起已打开的长按菜单，所以放在菜单状态之后。
    val chooseLayout: (FeatureLayoutMode) -> Unit = { mode ->
        layoutMode = mode
        layoutMenuOpen = false
        menuVisible = false
        menuTarget = null
        layoutPrefs.edit().putString(FEATURE_LAYOUT_PREF_KEY, mode.key).apply()
    }
    val chooseListStyle: (FeatureListStyle) -> Unit = { style ->
        listStyle = style
        layoutMenuOpen = false
        menuVisible = false
        menuTarget = null
        layoutPrefs.edit().putString(FEATURE_LIST_STYLE_PREF_KEY, style.key).apply()
    }

    val keyword = query.trim()
    val searching = keyword.isNotEmpty()
    val results = remember(keyword, grabSource, sdgyGroups) {
        if (keyword.isEmpty()) {
            emptyList()
        } else {
            // 山管的网页功能不在 FeatureCatalog 里，得从功能表里按名字和说明搜。
            val sdgyMatches = sdgyGroups.asSequence()
                .flatMap { it.apps.asSequence() }
                .filter { entry ->
                    entry.name.contains(keyword, ignoreCase = true) ||
                        entry.description.contains(keyword, ignoreCase = true)
                }
                .map { FeatureCatalog.sdgyApp(it) }
                .toList()
            // 山管的一卡通、用电等已由上面的条目覆盖，目录里不再重复列一遍。
            val featureMatches = FeatureCatalog.features.filter { feature ->
                feature.serviceId != "sdgy" &&
                    feature.isVisible(accounts, grabSource) &&
                    (
                        featureMatchesQuery(feature, ServiceCatalog.byId(feature.serviceId)?.name.orEmpty(), keyword)
                        )
            }
            featureMatches + sdgyMatches
        }
    }

    // 弹层的坐标原点是页面左上角，胶囊量到的却是窗口坐标；
    // 记下页面原点，把胶囊位置减掉它，才和弹层对齐（否则整体偏一个状态栏）。
    var pageOrigin by remember { mutableStateOf(Offset.Zero) }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onGloballyPositioned { pageOrigin = it.positionInWindow() },
    ) {
        // 手机高度优先：分类占一列会把右侧挤成一条窄缝，改成顶部横滑。
        val compact = maxWidth < 600.dp
        val density = LocalDensity.current
        val statusBarTop = with(density) { WindowInsets.statusBars.getTop(density).toDp() }
        // 当前可见内容区的滚动位置：搜索、平铺、分栏各用各的 state，标题跟着它一起收起。
        val activeScroll = when {
            searching -> searchScrollState
            layoutMode == FeatureLayoutMode.Stacked ->
                scrollStates.getOrPut(FeatureLayoutMode.Stacked.key) { ScrollState(0) }
            else -> scrollStates.getOrPut(selected.id) { ScrollState(0) }
        }
        // 滚动距离与头部高度同为 112dp：标题收完时内容正好补上，不会跳一下。
        val collapsePx = with(density) { 112.dp.toPx() }
        val headerT = (activeScroll.value.toFloat() / collapsePx).coerceIn(0f, 1f)
        val barAlpha by animateFloatAsState(
            targetValue = if (headerT > 0.98f) 1f else 0f,
            animationSpec = tween(160),
            label = "featuresCollapsedBar",
        )

        CompositionLocalProvider(
            LocalFeatureListStyle provides listStyle,
            LocalFeatureLayoutMode provides layoutMode,
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(bottom = bottomBarHeight),
        ) {
            Column(
                modifier = Modifier
                    .padding(start = 20.dp, end = 20.dp)
                    .padding(top = statusBarTop)
                    .height(112.dp * (1f - headerT))
                    .clipToBounds()
                    .graphicsLayer { alpha = (1f - headerT * 1.15f).coerceIn(0f, 1f) },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "功能",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    Box {
                        IconButton(onClick = { layoutMenuOpen = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "布局方式")
                        }
                        DropdownMenu(
                            expanded = layoutMenuOpen,
                            onDismissRequest = { layoutMenuOpen = false },
                        ) {
                            Text(
                                text = "列表布局",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                            LayoutMenuItem(
                                text = "全部平铺",
                                selected = layoutMode == FeatureLayoutMode.Stacked,
                                onClick = { chooseLayout(FeatureLayoutMode.Stacked) },
                            )
                            LayoutMenuItem(
                                text = "分栏布局",
                                selected = layoutMode == FeatureLayoutMode.Split,
                                onClick = { chooseLayout(FeatureLayoutMode.Split) },
                            )
                            HorizontalDivider(Modifier.padding(vertical = 8.dp))
                            Text(
                                text = "列表样式",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                            )
                            FeatureListStyle.entries.forEach { style ->
                                LayoutMenuItem(
                                    text = style.label,
                                    selected = listStyle == style,
                                    onClick = { chooseListStyle(style) },
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.padding(top = 4.dp))
                TextField(
                    value = query,
                    onValueChange = onQueryChange,
                    placeholder = { Text("搜索功能") },
                    leadingIcon = {
                        Icon(Icons.Outlined.Search, contentDescription = null)
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { onQueryChange("") }) {
                                Icon(Icons.Outlined.Close, contentDescription = "清空搜索")
                            }
                        }
                    },
                    singleLine = true,
                    shape = CircleShape,
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.padding(top = 12.dp))

            // 主布局切换与列表样式一致：淡入淡出加轻微缩放，滚动状态仍由外层 scrollStates 保存。
            AnimatedContent(
                targetState = if (searching) null else layoutMode,
                transitionSpec = {
                    // 搜索切换直接换内容，避免新旧两侧同时淡出时出现整页空白。
                    if (targetState == null || initialState == null) {
                        fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                    } else {
                        ((fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.97f)) togetherWith
                            (fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.97f)))
                            .using(SizeTransform(clip = false))
                    }
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentKey = { layout -> if (searching) "search" else layout },
                label = "mainLayout",
            ) { layout ->
            Box(Modifier.fillMaxSize()) {
            if (searching) {
                // 搜索时两种布局都只显示搜索结果，不显示服务栏或分类 tab。
                FeaturePaneContent(
                    selected = selected,
                    account = account,
                    searching = searching,
                    keyword = keyword,
                    results = results,
                    dataSourceLabel = dataSourceLabel,
                    statusAccount = statusAccount,
                    grabSource = grabSource,
                    onOpenFeature = onOpenFeature,
                    onOpenAccount = onOpenAccount,
                    onOpenSdgyNative = onOpenSdgyNative,
                    onOpenSdgyWeb = onOpenSdgyWeb,
                    scrollStates = scrollStates,
                    searchScrollState = searchScrollState,
                    sdgyListState = sdgyListState,
                    sdgyGroups = sdgyGroups,
                    onSdgyGroupsChange = { sdgyGroups = it },
                    favoriteFeatures = favoriteFeatures,
                    recentFeatures = recentFeaturesList,
                    favoriteIds = favoriteIdSet,
                    onOpenMenuFor = openMenuFor,
                    onOpenMenuForFavorite = openMenuForFavorite,
                    onOpenMenuForRecent = openMenuForRecent,
                    onOpenMenuForEntry = openMenuForEntry,
                    modifier = Modifier.fillMaxSize(),
                )
            } else if (layout == FeatureLayoutMode.Stacked) {
                // 全部平铺：一页里按服务分节，一级标题是服务，二级标题是官方分组。
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    StackedFeaturesPane(
                        services = services,
                        favoriteFeatures = favoriteFeatures,
                        recentFeatures = recentFeaturesList,
                        favoriteIds = favoriteIdSet,
                        onOpenMenuForFavorite = openMenuForFavorite,
                        onOpenMenuForRecent = openMenuForRecentStacked,
                        sdgyGroups = sdgyGroups,
                        grabSource = grabSource,
                        onOpenFeature = onOpenFeature,
                        onOpenMenuFor = openMenuFor,
                        scrollState = scrollStates.getOrPut(FeatureLayoutMode.Stacked.key) {
                            ScrollState(0)
                        },
                        modifier = (if (compact) {
                            Modifier.fillMaxWidth()
                        } else {
                            Modifier.widthIn(max = 760.dp).fillMaxWidth()
                        }).fillMaxHeight(),
                    )
                }
            } else {
                // 分栏：手机和平板都用左侧竖栏，宽度按可用宽度算，不再退回顶部横 tab。
                BoxWithConstraints(Modifier.fillMaxSize()) {
                // 最小 104dp：扣掉列表与条目的内边距后仍能完整放下「校园网认证」。
                // 手机约 104–115dp，平板最多 124dp；分割线跟着左栏右边缘走。
                val railWidth = (maxWidth * 0.28f).coerceIn(104.dp, 124.dp)
                val railState = rememberLazyListState()
                // 服务多时竖栏可以滚动，切服务后把选中项滚进可视区。
                LaunchedEffect(selected.id) {
                    val index = services.indexOfFirst { it.id == selected.id }
                    if (index >= 0) railState.animateScrollToItem(index)
                }
                Row(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = railState,
                        modifier = Modifier
                            .width(railWidth)
                            .fillMaxHeight(),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        items(services.size, key = { services[it].id }) { index ->
                            val service = services[index]
                            ServiceRailTab(
                                service = service,
                                selected = service.id == selected.id,
                                onClick = { onSelectService(service.id) },
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .width(1.dp)
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    )

                    FeaturePaneContent(
                        selected = selected,
                        account = account,
                        searching = searching,
                        keyword = keyword,
                        results = results,
                        dataSourceLabel = dataSourceLabel,
                        statusAccount = statusAccount,
                        grabSource = grabSource,
                        onOpenFeature = onOpenFeature,
                        onOpenAccount = onOpenAccount,
                        onOpenSdgyNative = onOpenSdgyNative,
                        onOpenSdgyWeb = onOpenSdgyWeb,
                        scrollStates = scrollStates,
                        searchScrollState = searchScrollState,
                        sdgyListState = sdgyListState,
                        sdgyGroups = sdgyGroups,
                        onSdgyGroupsChange = { sdgyGroups = it },
                        favoriteFeatures = favoriteFeatures,
                        recentFeatures = recentFeaturesList,
                        favoriteIds = favoriteIdSet,
                        onOpenMenuFor = openMenuFor,
                        onOpenMenuForFavorite = openMenuForFavorite,
                        onOpenMenuForRecent = openMenuForRecent,
                        onOpenMenuForEntry = openMenuForEntry,
                        // 右栏左侧只留 8dp，内容整体左移；右侧 12dp 防止贴边。
                        modifier = Modifier.fillMaxSize().padding(start = 8.dp, end = 12.dp),
                    )
                }
                }
            }
            }
            }
        }
        }

        // 滚出标题后顶部的小标题条：只留「功能」和回到搜索的入口。
        if (barAlpha > 0.01f) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .graphicsLayer { alpha = barAlpha }
                    .background(MaterialTheme.colorScheme.background)
                    .padding(start = 20.dp, end = 8.dp, top = statusBarTop)
                    .height(52.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "功能",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { scope.launch { activeScroll.animateScrollTo(0) } }) {
                    Icon(Icons.Outlined.Search, contentDescription = "回到搜索")
                }
            }
        }

        // 提示条要抬到底部导航栏上方，不能压在 tab 底下。
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 20.dp)
                .padding(bottom = bottomBarHeight + 16.dp),
        )

        // 长按：统一从底部弹出操作 sheet。
        val target = menuTarget
        if (target != null) {
            fun closeSheet(after: () -> Unit = {}) {
                scope.launch { runCatching { menuSheetState.hide() } }.invokeOnCompletion {
                    menuTarget = null
                    after()
                }
            }
            BackHandler(enabled = true) { closeSheet() }
            ModalBottomSheet(
                onDismissRequest = { closeSheet() },
                sheetState = menuSheetState,
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ) {
                val shortcutIcon = rememberFeatureShortcutIcon(target.feature)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(bottom = 8.dp),
                ) {
                    Text(
                        text = target.feature.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    )
                    val removing = favorites.isFavorite(target.feature.id)
                    LongPressMenuItem(
                        text = if (removing) "取消收藏" else "收藏",
                        icon = {
                            Icon(
                                if (removing) Icons.Outlined.Star else Icons.Outlined.StarBorder,
                                contentDescription = null,
                            )
                        },
                        onClick = {
                            closeSheet { toggleFavorite(target.feature) }
                        },
                    )
                    LongPressMenuItem(
                        text = "添加到桌面",
                        icon = { Icon(Icons.Outlined.AddToHomeScreen, contentDescription = null) },
                        onClick = {
                            closeSheet {
                                if (FeatureShortcut.request(context, target.feature, shortcutIcon)) {
                                    scope.launch { snackbarHostState.showSnackbar("请在系统弹窗里确认添加") }
                                } else {
                                    scope.launch {
                                        val result = snackbarHostState.showSnackbar(
                                            message = "当前桌面不支持添加快捷方式",
                                            actionLabel = "去设置",
                                            duration = SnackbarDuration.Long,
                                        )
                                        if (result == SnackbarResult.ActionPerformed) {
                                            runCatching {
                                                context.startActivity(
                                                    Intent(
                                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                        Uri.parse("package:${context.packageName}"),
                                                    ),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        },
                    )
                    if (target.showRemoveRecent) {
                        LongPressMenuItem(
                            text = "从最近使用移除",
                            icon = { Icon(Icons.Outlined.HistoryToggleOff, contentDescription = null) },
                            onClick = {
                                closeSheet { recentFeatures.remove(target.feature.id) }
                            },
                        )
                    }
                }
            }
        }
    }
}


/** 右上角布局菜单的一项，当前生效的那项带勾。 */
@Composable
private fun LayoutMenuItem(text: String, selected: Boolean, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(text) },
        trailingIcon = {
            if (selected) Icon(Icons.Outlined.Check, contentDescription = "当前布局")
        },
        onClick = onClick,
    )
}

/**
 * 「全部平铺」布局：所有服务排在同一页里。
 * 一级标题是服务名，二级标题是山管官方分组；有收藏时收藏排在最前面。
 */
@Composable
private fun StackedFeaturesPane(
    services: List<SchoolService>,
    favoriteFeatures: List<ServiceFeature>,
    recentFeatures: List<Pair<RecentFeatureCount, ServiceFeature>>,
    favoriteIds: Set<String>,
    sdgyGroups: List<SdgyAppGroup>,
    grabSource: Boolean,
    onOpenFeature: (ServiceFeature) -> Unit,
    onOpenMenuFor: (ServiceFeature, Rect) -> Unit,
    onOpenMenuForFavorite: (ServiceFeature, Rect) -> Unit,
    onOpenMenuForRecent: (ServiceFeature, RecentFeatureCount, Rect) -> Unit,
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .verticalScroll(scrollState)
            .padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp),
    ) {
        if (favoriteFeatures.isNotEmpty()) {
            StackedSectionTitle("收藏")
            FeatureChipRows(favoriteFeatures, onOpenFeature, onOpenMenuForFavorite)
        }
        if (recentFeatures.isNotEmpty()) {
            StackedSectionTitle("最近使用")
            FeatureChipRows(
                recentFeatures.map { it.second },
                onOpenFeature,
                { feature, anchor ->
                    val count = recentFeatures.first { it.second.id == feature.id }.first
                    onOpenMenuForRecent(feature, count, anchor)
                },
                favoriteIds = favoriteIds,
            )
        }

        services.filter { it.id != FAVORITES_ID && it.id != RECENT_ID }.forEach { service ->
            if (service.id == "sdgy") {
                StackedSectionTitle(service.name)
                sdgyGroups.forEach { group ->
                    if (group.apps.isEmpty()) return@forEach
                    StackedGroupTitle(group.name)
                    FeatureChipRows(
                        features = group.apps.map { FeatureCatalog.sdgyApp(it) },
                        onOpenFeature = onOpenFeature,
                        onLongPress = onOpenMenuFor,
                        favoriteIds = favoriteIds,
                    )
                }
            } else {
                val features = FeatureCatalog.forService(service.id)
                    .filter { grabSource || !it.grabSourceOnly }
                if (features.isEmpty()) return@forEach
                StackedSectionTitle(service.name)
                FeatureChipRows(features, onOpenFeature, onOpenMenuFor, favoriteIds)
            }
        }
    }
}

@Composable
private fun StackedSectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 20.dp, bottom = 12.dp),
    )
}

@Composable
private fun StackedGroupTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp, bottom = 8.dp),
    )
}

@Composable
private fun FeaturePaneContent(
    selected: SchoolService,
    account: Account?,
    searching: Boolean,
    keyword: String,
    results: List<ServiceFeature>,
    dataSourceLabel: String?,
    statusAccount: Account?,
    grabSource: Boolean,
    onOpenFeature: (ServiceFeature) -> Unit,
    onOpenAccount: (SchoolService) -> Unit,
    onOpenSdgyNative: (SdgyPage) -> Unit,
    onOpenSdgyWeb: (title: String, appId: String, url: String, lx: String) -> Unit,
    scrollStates: MutableMap<String, ScrollState>,
    searchScrollState: ScrollState,
    sdgyListState: LazyListState,
    sdgyGroups: List<SdgyAppGroup>,
    onSdgyGroupsChange: (List<SdgyAppGroup>) -> Unit,
    favoriteFeatures: List<ServiceFeature>,
    recentFeatures: List<Pair<RecentFeatureCount, ServiceFeature>>,
    favoriteIds: Set<String>,
    onOpenMenuFor: (ServiceFeature, Rect) -> Unit,
    onOpenMenuForFavorite: (ServiceFeature, Rect) -> Unit,
    onOpenMenuForRecent: (ServiceFeature, RecentFeatureCount, Rect) -> Unit,
    onOpenMenuForEntry: (SdgyAppEntry, Rect) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 切换分类时做一个短交叉淡入，比整块硬切更容易跟上。
    Crossfade(
        targetState = if (searching) null else selected,
        animationSpec = tween(durationMillis = 180),
        label = "featurePane",
        modifier = modifier,
    ) { pane ->
        when {
            pane == null -> SearchResultsPane(
                keyword = keyword,
                results = results,
                onOpenFeature = onOpenFeature,
                onOpenMenuFor = onOpenMenuFor,
                favoriteIds = favoriteIds,
                scrollState = searchScrollState,
                modifier = Modifier.fillMaxSize(),
            )
            pane.id == FAVORITES_ID -> FavoritesPane(
                features = favoriteFeatures,
                onOpenFeature = onOpenFeature,
                onOpenMenuFor = onOpenMenuForFavorite,
                scrollState = scrollStates.getOrPut(pane.id) { ScrollState(0) },
                modifier = Modifier.fillMaxSize(),
            )
            pane.id == RECENT_ID -> RecentFeaturesPane(
                features = recentFeatures,
                onOpenFeature = onOpenFeature,
                onOpenMenuFor = onOpenMenuForRecent,
                scrollState = scrollStates.getOrPut(pane.id) { ScrollState(0) },
                modifier = Modifier.fillMaxSize(),
            )
            pane.id == "sdgy" -> SdgyAppsContent(
                onOpenFeature = onOpenFeature,
                onOpenNative = onOpenSdgyNative,
                onOpenWeb = onOpenSdgyWeb,
                onOpenAccount = { onOpenAccount(pane) },
                modifier = Modifier.fillMaxSize(),
                listState = sdgyListState,
                showAccountCard = false,
                showSearch = false,
                externalQuery = "",
                flowChips = true,
                externalGroups = sdgyGroups,
                onGroupsChange = onSdgyGroupsChange,
                onLongPressEntry = onOpenMenuForEntry,
                favoriteIds = favoriteIds,
                // 山管应用与普通服务用同一份列表样式。
                listStyle = LocalFeatureListStyle.current,
            )
            else -> ServicePane(
                service = pane,
                account = account,
                dataSourceLabel = dataSourceLabel,
                statusAccount = statusAccount,
                grabSource = grabSource,
                onOpenFeature = onOpenFeature,
                onOpenAccount = onOpenAccount,
                onOpenSdgyNative = onOpenSdgyNative,
                onOpenSdgyWeb = onOpenSdgyWeb,
                onOpenMenuFor = onOpenMenuFor,
                favoriteIds = favoriteIds,
                scrollStates = scrollStates,
                sdgyListState = sdgyListState,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun ServiceRailTab(
    service: SchoolService,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
            )
            .clickable(onClick = onClick)
            // 左栏最窄约 96dp：内边距和竖条收一点，把宽度留给服务名。
            .padding(horizontal = 8.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 选中项多一条主色竖条，比只换底色更容易扫到。
        Box(
            modifier = Modifier
                .width(2.5.dp)
                .height(16.dp)
                .clip(CircleShape)
                .background(
                    if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
                ),
        )
        Spacer(Modifier.width(4.dp))
        // 默认字体一行为主；用户把系统字体调大时允许折成两行，避免服务名被省略。
        val fontScale = LocalDensity.current.fontScale
        Text(
            text = service.name,
            style = MaterialTheme.typography.bodyMedium,
            fontSize = if (fontScale > 1.3f) 12.sp else 13.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = if (fontScale > 1.15f) 2 else 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ServicePane(
    service: SchoolService,
    account: Account?,
    dataSourceLabel: String? = null,
    statusAccount: Account? = null,
    onOpenFeature: (ServiceFeature) -> Unit,
    onOpenAccount: (SchoolService) -> Unit,
    onOpenSdgyNative: (SdgyPage) -> Unit = { _ -> },
    onOpenSdgyWeb: (title: String, appId: String, url: String, lx: String) -> Unit = { _, _, _, _ -> },
    onOpenMenuFor: (ServiceFeature, Rect) -> Unit,
    favoriteIds: Set<String>,
    scrollStates: MutableMap<String, ScrollState>,
    sdgyListState: LazyListState,
    modifier: Modifier = Modifier,
    grabSource: Boolean = false,
) {
    val features = FeatureCatalog.forService(service.id)
        .filter { grabSource || !it.grabSourceOnly }
    val scrollState = scrollStates.getOrPut(service.id) { ScrollState(0) }

    Column(modifier = modifier.fillMaxHeight()) {
        if (service.id == "sdgy") {
            // 山管app 不再单开二级页：官方功能总表直接铺在右侧面板里。
            SdgyAppsContent(
                onOpenFeature = onOpenFeature,
                onOpenNative = onOpenSdgyNative,
                onOpenWeb = onOpenSdgyWeb,
                onOpenAccount = { onOpenAccount(service) },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                listState = sdgyListState,
                showAccountCard = false,
                showSearch = false,
                externalQuery = "",
                flowChips = true,
                favoriteIds = favoriteIds,
                listStyle = LocalFeatureListStyle.current,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            )
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(scrollState)
                    .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp),
            ) {
                if (features.isEmpty()) {
                    Text(
                        text = "这个服务还没有配置功能",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    FeatureChipRows(
                        features = features,
                        onOpenFeature = onOpenFeature,
                        onLongPress = onOpenMenuFor,
                        favoriteIds = favoriteIds,
                    )
                }
            }
        }
    }
}

/** 「收藏」分类：只放收藏过的功能，长按可以取消收藏。 */
@Composable
private fun FavoritesPane(
    features: List<ServiceFeature>,
    onOpenFeature: (ServiceFeature) -> Unit,
    onOpenMenuFor: (ServiceFeature, Rect) -> Unit,
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .verticalScroll(scrollState)
            .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp),
    ) {
        if (features.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = Icons.Outlined.StarOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(32.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "还没有收藏",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "在别的分类里长按一个功能，就会出现在这里",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        } else {
            FeatureChipRows(features = features, onOpenFeature = onOpenFeature, onLongPress = onOpenMenuFor)
        }
    }
}

/** 「最近使用」按近 7 天频次排序，展示前 8 个仍在目录中的功能。 */
@Composable
private fun RecentFeaturesPane(
    features: List<Pair<RecentFeatureCount, ServiceFeature>>,
    onOpenFeature: (ServiceFeature) -> Unit,
    onOpenMenuFor: (ServiceFeature, RecentFeatureCount, Rect) -> Unit,
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .verticalScroll(scrollState)
            .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp),
    ) {
        if (features.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(
                    imageVector = Icons.Outlined.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(32.dp),
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "还没有使用记录",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "打开功能后，近 7 天常用的会显示在这里",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                features.forEach { (count, feature) ->
                    RecentFeatureRow(
                        count = count,
                        feature = feature,
                        onClick = { onOpenFeature(feature) },
                        onLongPress = { _, anchor -> onOpenMenuFor(feature, count, anchor) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RecentFeatureRow(
    count: RecentFeatureCount,
    feature: ServiceFeature,
    onClick: () -> Unit,
    onLongPress: ((ServiceFeature, Rect) -> Unit)? = null,
) {
    var bounds by remember { mutableStateOf(Rect.Zero) }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { bounds = it.boundsInWindow() }
            .combinedClickable(
                onClick = onClick,
                onLongClick = { onLongPress?.invoke(feature, bounds) },
            ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = feature.icon,
                contentDescription = null,
                tint = ServiceCatalog.byId(feature.targetServiceId)?.accent
                    ?: MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = feature.title,
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = ServiceCatalog.byId(feature.serviceId)?.name ?: feature.serviceId,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "近 7 天 ${count.count} 次",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun SearchResultsPane(
    keyword: String,
    results: List<ServiceFeature>,
    onOpenFeature: (ServiceFeature) -> Unit,
    onOpenMenuFor: (ServiceFeature, Rect) -> Unit,
    favoriteIds: Set<String>,
    scrollState: ScrollState,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .verticalScroll(scrollState)
            .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
    ) {
        Text(
            text = "搜索结果",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )
        // 有结果时列表本身已经说明了一切，只有没搜到才需要写一句。
        if (results.isEmpty()) {
            Text(
                text = "没有找到「$keyword」",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        results.groupBy { it.serviceId }.forEach { (serviceId, features) ->
            val serviceName = ServiceCatalog.byId(serviceId)?.name ?: serviceId
            Text(
                text = serviceName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp, bottom = 8.dp),
            )
            FeatureChipRows(
                features = features,
                onOpenFeature = onOpenFeature,
                onLongPress = onOpenMenuFor,
                favoriteIds = favoriteIds,
            )
        }
    }
}

/** 页面级列表样式；普通列表与长按浮层共用同一套绘制。 */
internal val LocalFeatureListStyle = compositionLocalOf { FeatureListStyle.Flow }

/** 页面级主布局；多列样式据此决定 1 列（分栏）还是 2 列（全部平铺）。 */
internal val LocalFeatureLayoutMode = compositionLocalOf { FeatureLayoutMode.Stacked }

/**
 * 一组功能入口。样式切换时旧布局淡出、新布局淡入并轻微缩放，容器高度跟着内容动画，
 * 分节各自过渡，页面滚动状态仍由外层滚动容器保存。
 */
@Composable
private fun FeatureChipRows(
    features: List<ServiceFeature>,
    onOpenFeature: (ServiceFeature) -> Unit,
    /** 长按条目，带上它在窗口里的位置，用来定位菜单。 */
    onLongPress: ((ServiceFeature, Rect) -> Unit)? = null,
    /** 已收藏的入口在图标前打一颗星；「收藏」分类里全都有，就不用重复标。 */
    favoriteIds: Set<String> = emptySet(),
) {
    FeatureItemsAnimated(
        features = features,
        style = LocalFeatureListStyle.current,
        onOpenFeature = onOpenFeature,
        onLongPress = onLongPress,
        favoriteIds = favoriteIds,
    )
}

/**
 * 样式切换的唯一动画入口：普通功能列表和山管应用列表都走这里，
 * 避免一个列表有转场、另一个瞬时重排。只包一层 AnimatedContent，
 * 滚动容器留在外层，切样式不会重置位置。
 */
@Composable
internal fun FeatureItemsAnimated(
    features: List<ServiceFeature>,
    style: FeatureListStyle,
    onOpenFeature: (ServiceFeature) -> Unit,
    onLongPress: ((ServiceFeature, Rect) -> Unit)?,
    favoriteIds: Set<String>,
    modifier: Modifier = Modifier,
) {
    AnimatedContent(
        targetState = style,
        transitionSpec = {
            ((fadeIn(tween(220)) + scaleIn(tween(220), initialScale = 0.96f)) togetherWith
                (fadeOut(tween(160)) + scaleOut(tween(160), targetScale = 0.96f)))
                .using(SizeTransform(clip = false))
        },
        modifier = modifier.fillMaxWidth().animateContentSize(),
        label = "featureItemsStyle",
    ) { current ->
        FeatureItems(features, current, onOpenFeature, onLongPress, favoriteIds)
    }
}

/** 统一的功能条目排布；山管应用在功能页里也走这一份，样式与普通服务完全一致。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FeatureItems(
    features: List<ServiceFeature>,
    style: FeatureListStyle,
    onOpenFeature: (ServiceFeature) -> Unit,
    onLongPress: ((ServiceFeature, Rect) -> Unit)?,
    favoriteIds: Set<String>,
) {
    // 固定单元格宽度：功能不足一列时也保持 4 列/2 列的格子大小，不靠 weight 撑满整行。
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        when (style) {
            FeatureListStyle.Flow -> FlowChipRow(modifier = Modifier.fillMaxWidth()) {
                features.forEach { feature ->
                    FeatureItem(feature, style, feature.id in favoriteIds, onOpenFeature, onLongPress)
                }
            }

            FeatureListStyle.Grid,
            FeatureListStyle.Square,
            -> {
                // 分栏右栏较窄时降为 3 列，避免图标底和文字溢出单元格。
                val columns = FeatureGridMetrics.gridColumns(maxWidth.value)
                val cell = FeatureGridMetrics.cellWidthDp(maxWidth.value, columns).dp
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(
                        FeatureGridMetrics.SPACING_DP.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    maxItemsInEachRow = columns,
                ) {
                    features.forEach { feature ->
                        FeatureItem(
                            feature, style, feature.id in favoriteIds, onOpenFeature, onLongPress,
                            modifier = Modifier.width(cell),
                        )
                    }
                }
            }

            FeatureListStyle.Multi -> {
                // 列数只看主布局：分栏 1 列全宽，全部平铺 2 列。
                val columns = FeatureGridMetrics.multiColumns(LocalFeatureLayoutMode.current)
                val cell = FeatureGridMetrics.cellWidthDp(maxWidth.value, columns).dp
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(
                        FeatureGridMetrics.SPACING_DP.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    maxItemsInEachRow = columns,
                ) {
                    features.forEach { feature ->
                        FeatureItem(
                            feature, style, feature.id in favoriteIds, onOpenFeature, onLongPress,
                            modifier = Modifier.width(cell),
                        )
                    }
                }
            }

            FeatureListStyle.Single -> Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                features.forEach { feature ->
                    FeatureItem(
                        feature, style, feature.id in favoriteIds, onOpenFeature, onLongPress,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

/** 带点击与长按的条目外壳；所有样式都在这里量一次窗口位置，供菜单锚点使用。 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FeatureItem(
    feature: ServiceFeature,
    style: FeatureListStyle,
    favorited: Boolean,
    onOpenFeature: (ServiceFeature) -> Unit,
    onLongPress: ((ServiceFeature, Rect) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var bounds by remember { mutableStateOf(Rect.Zero) }
    Box(
        modifier
            .onGloballyPositioned { bounds = it.boundsInWindow() }
            .combinedClickable(
                onClick = { onOpenFeature(feature) },
                onLongClick = onLongPress?.let { open -> { open(feature, bounds) } },
            ),
    ) {
        FeatureItemBody(feature, style, favorited)
    }
}

/**
 * 只负责按样式画一个功能入口，不带点击。
 * 列表里和长按菜单里浮起的那一份用的是同一个，所以两处外观与尺寸一致。
 */
@Composable
internal fun FeatureItemBody(
    feature: ServiceFeature,
    style: FeatureListStyle,
    favorited: Boolean = false,
) {
    val accent = ServiceCatalog.byId(feature.targetServiceId)?.accent
        ?: MaterialTheme.colorScheme.primary
    when (style) {
        FeatureListStyle.Flow -> FlowEntry(feature, accent, favorited)
        FeatureListStyle.Grid -> TileEntry(feature, accent, favorited, square = false)
        FeatureListStyle.Square -> TileEntry(feature, accent, favorited, square = true)
        FeatureListStyle.Single -> SingleEntry(feature, accent, favorited)
        FeatureListStyle.Multi -> MultiEntry(feature, accent, favorited)
    }
}

@Composable
private fun FeatureIcon(feature: ServiceFeature, accent: Color, size: Dp) {
    val officialIcon = com.sdmu.guanlitong.ui.components.rememberRemoteIcon(feature.iconUrl)
    if (officialIcon != null) {
        androidx.compose.foundation.Image(
            bitmap = officialIcon,
            contentDescription = null,
            modifier = Modifier.size(size),
        )
    } else {
        Icon(
            imageVector = feature.icon,
            contentDescription = null,
            tint = accent,
            modifier = Modifier.size(size),
        )
    }
}

@Composable
private fun FlowEntry(feature: ServiceFeature, accent: Color, favorited: Boolean) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .padding(horizontal = 12.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (favorited) {
                Icon(
                    imageVector = Icons.Outlined.Star,
                    contentDescription = "已收藏",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(Modifier.width(4.dp))
            }
            FeatureIcon(feature, accent, 18.dp)
            Spacer(Modifier.width(8.dp))
            Text(
                text = feature.title,
                style = MaterialTheme.typography.labelLarge,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 宫格/方格：上面图标底，下面功能名；收藏用图标右上角的小星表示。 */
@Composable
private fun TileEntry(feature: ServiceFeature, accent: Color, favorited: Boolean, square: Boolean) {
    // 图标底跟随单元格宽度：分栏右栏的 3 列格子比全部平铺窄，固定 52dp 会溢出。
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val iconBase = FeatureGridMetrics.tileIconSizeDp(maxWidth.value).dp
        val narrow = maxWidth < 72.dp
        Column(
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(iconBase)
                    .clip(if (square) RoundedCornerShape(if (narrow) 12.dp else 16.dp) else CircleShape)
                    .background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                FeatureIcon(feature, accent, iconBase * 0.5f)
                if (favorited) {
                    Icon(
                        imageVector = Icons.Outlined.Star,
                        contentDescription = "已收藏",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(16.dp),
                    )
                }
            }
            Spacer(Modifier.width(4.dp))
            Text(
                text = feature.title,
                style = MaterialTheme.typography.labelMedium,
                // 格子很窄时不缩图标，改用小一号字号，一行省略。
                fontSize = if (narrow) 11.sp else 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, start = 4.dp, end = 4.dp),
            )
        }
    }
}

/** 垂直单列：左图标、标题与副标题、右侧箭头。 */
@Composable
private fun SingleEntry(feature: ServiceFeature, accent: Color, favorited: Boolean) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
        // 分栏右栏很窄时图标底收一点，正文区域留出更多宽度。
        val iconBase = minOf(38.dp, maxWidth * 0.18f)
            .coerceAtLeast(minOf(28.dp, maxWidth))
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(iconBase)
                    .clip(RoundedCornerShape(12.dp))
                    .background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                FeatureIcon(feature, accent, iconBase * 0.58f)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (favorited) {
                        Icon(
                            imageVector = Icons.Outlined.Star,
                            contentDescription = "已收藏",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        text = feature.title,
                        style = MaterialTheme.typography.bodyLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (feature.subtitle.isNotBlank()) {
                    Text(
                        text = feature.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(20.dp),
            )
        }
        }
    }
}

/** 多列卡片：两列，图标加标题与单行副标题。 */
@Composable
private fun MultiEntry(feature: ServiceFeature, accent: Color, favorited: Boolean) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
        // 两列卡片在分栏下只有约 100dp，图标底按可用宽度收，避免挤压标题。
        val iconBase = minOf(34.dp, maxWidth * 0.32f)
            .coerceAtLeast(minOf(22.dp, maxWidth))
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(iconBase)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accent.copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center,
            ) {
                FeatureIcon(feature, accent, iconBase * 0.6f)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (favorited) {
                        Icon(
                            imageVector = Icons.Outlined.Star,
                            contentDescription = "已收藏",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        text = feature.title,
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (feature.subtitle.isNotBlank()) {
                    Text(
                        text = feature.subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        }
    }
}

/** 「收藏」只是功能页里的一个分类，不是需要登录的服务，所以不进 [ServiceCatalog]。 */
private const val FAVORITES_ID = "favorites"
private const val RECENT_ID = "recent"

/** 布局偏好的存储：按分类查看（默认）或全部平铺。 */

/** 正被长按的功能，以及它在窗口里的位置。 */
private data class LongPressTarget(
    val feature: ServiceFeature,
    val anchor: Rect,
    /** 捕获原胶囊收藏态；最近使用行额外保留次数以复用同一行绘制。 */
    val favorited: Boolean,
    val recentCount: RecentFeatureCount? = null,
    val showRemoveRecent: Boolean = false,
    /** 长按那一刻的列表样式，浮层按同一份样式绘制。 */
    val style: FeatureListStyle = FeatureListStyle.Flow,
)

private val RECENT_TAB = SchoolService(
    id = RECENT_ID,
    name = "最近使用",
    summary = "",
    defaultUrl = "",
    loginMode = LoginMode.WEB,
    icon = Icons.Outlined.History,
    accent = Color.Unspecified,
    requiresAccount = false,
)

private val FAVORITES_TAB = SchoolService(
    id = FAVORITES_ID,
    name = "收藏",
    summary = "",
    defaultUrl = "",
    loginMode = LoginMode.WEB,
    icon = Icons.Outlined.Star,
    accent = Color.Unspecified,
    requiresAccount = false,
)

/**
 * 把收藏的 ID 还原成功能。教务的走静态目录；山管的条目要从功能表里找，
 * 服务端下架后就找不到，收藏页里不再显示（收藏记录本身保留，重新上架会回来）。
 */
private fun resolveFavorite(id: String, sdgyGroups: List<SdgyAppGroup>): ServiceFeature? =
    resolveFeature(id, sdgyGroups)

/** 收藏和最近使用共用 ID 还原；下架条目不显示，历史保留到自然过期。 */
private fun resolveFeature(id: String, sdgyGroups: List<SdgyAppGroup>): ServiceFeature? {
    FeatureCatalog.byId(id)?.let { return it }
    if (!id.startsWith("sdgy.app.")) return null
    val entryId = id.removePrefix("sdgy.app.")
    val entry = sdgyGroups.asSequence().flatMap { it.apps }.firstOrNull { it.id == entryId } ?: return null
    return FeatureCatalog.sdgyApp(entry)
}
