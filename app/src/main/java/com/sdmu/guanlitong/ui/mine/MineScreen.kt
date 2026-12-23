package com.sdmu.guanlitong.ui.mine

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.BuildConfig
import com.sdmu.guanlitong.data.Account
import com.sdmu.guanlitong.data.AppIcon
import com.sdmu.guanlitong.data.AppIconStore
import com.sdmu.guanlitong.data.SchoolService
import com.sdmu.guanlitong.data.ServiceCatalog
import com.sdmu.guanlitong.data.jwxt.JwxtSource
import com.sdmu.guanlitong.plugin.PluginNavigator
import com.sdmu.guanlitong.plugin.PluginRegistry
import com.sdmu.guanlitong.ui.components.ServiceBadge
import com.sdmu.guanlitong.ui.components.SectionTitle
import com.sdmu.guanlitong.ui.components.StatusDot
import com.sdmu.guanlitong.ui.update.UpdateState
import com.sdmu.guanlitong.ui.update.updateStatusText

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
    onOpenLlmSettings: () -> Unit = {},
    onOpenPluginManager: () -> Unit = {},
    onOpenRatingHistory: () -> Unit = {},
    onOpenAbout: () -> Unit = {},
    onOpenAppIcon: () -> Unit = {},
) {
    val accountServices = ServiceCatalog.accountServices
    // 账号入口只有一个，登录状态跟随当前教务数据来源显示。
    fun statusAccountOf(service: SchoolService): Account? =
        accounts[if (service.id == "jwxt" && jwxtSource == JwxtSource.Grab) "grab" else service.id]

    val loggedInCount = accountServices.count { statusAccountOf(it)?.loggedIn == true }
    val context = LocalContext.current
    var showClearDialog by remember { mutableStateOf(false) }
    var currentIcon by remember { mutableStateOf(AppIconStore.current(context)) }
    // 从图标页返回时刷新一次，避免这里还显示切换前的名字。
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) currentIcon = AppIconStore.current(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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
                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
            )
        }
        item {
            SettingsRow(
                icon = Icons.Outlined.RateReview,
                title = "评价中心",
                subtitle = "看课程评价、搜索课程，管理自己的评价",
                onClick = onOpenRatingHistory,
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
                icon = Icons.Outlined.Extension,
                title = "插件管理",
                subtitle = "安装 .gyt、卸载与版本校验",
                onClick = onOpenPluginManager,
            )
        }
        item {
            SettingsRow(
                icon = Icons.Outlined.Palette,
                title = "更换应用图标",
                subtitle = when (currentIcon) {
                    AppIcon.SCHOOL -> "当前：校徽"
                    AppIcon.DEFAULT -> "当前：默认"
                },
                onClick = onOpenAppIcon,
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
                onClick = onOpenAbout,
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
            text = { Text("教务系统、教务助手、山管 App、第二课堂、学习通和知到的账号、密码、网页登录状态和课表缓存都会被删除，需要重新登录。") },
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

    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountManagementScreen(
    accounts: Map<String, Account>,
    jwxtSource: JwxtSource,
    onBack: () -> Unit,
    onOpenAccount: (SchoolService) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val accountServices = ServiceCatalog.accountServices
    fun statusAccountOf(service: SchoolService): Account? =
        accounts[if (service.id == "jwxt" && jwxtSource == JwxtSource.Grab) "grab" else service.id]

    // 快递助手没有单一账号：有任意平台凭据即视为已登录，行内展示平台数量。
    remember(context) { com.sdmu.guanlitong.data.express.pickup.PickupGraph.init(context) }
    val expressCredentials by com.sdmu.guanlitong.data.express.pickup.PickupGraph.session.credentials.collectAsState()

    val pluginRevision by PluginRegistry.revision.collectAsState()
    val pluginAccounts = remember(pluginRevision) {
        PluginRegistry.all()
            .filter { plugin -> PluginRegistry.isEnabled(context, plugin.manifest.id) }
            .flatMap { plugin ->
                plugin.manifest.accounts
                    .filter { account -> PluginRegistry.pageDecl(plugin.manifest.id, account.pageId) != null }
                    .map { account -> plugin.manifest.id to account }
            }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("账号管理") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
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
                if (service.id == "express") {
                    val count = expressCredentials.size
                    AccountRow(
                        service = service,
                        account = statusAccountOf(service),
                        subtitleOverride = if (count > 0) "已登录 $count 个平台" else "管理五个快递平台账号",
                        loggedInOverride = count > 0,
                    ) { onOpenAccount(service) }
                } else {
                    AccountRow(service, statusAccountOf(service)) { onOpenAccount(service) }
                }
            }
            if (pluginAccounts.isNotEmpty()) {
                item {
                    Text(
                        "插件账号",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
                items(pluginAccounts.size) { index ->
                    val (pluginId, account) = pluginAccounts[index]
                    OutlinedCard(
                        onClick = { PluginNavigator.open(context, pluginId, account.pageId) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.outlinedCardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                account.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            if (account.subtitle.isNotBlank()) {
                                Text(
                                    account.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                "插件 · $pluginId",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                }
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
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Outlined.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(32.dp),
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
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@Composable
private fun AccountRow(
    service: SchoolService,
    account: Account?,
    subtitleOverride: String? = null,
    loggedInOverride: Boolean? = null,
    onClick: () -> Unit,
) {
    val loggedIn = loggedInOverride ?: (account?.loggedIn == true)
    OutlinedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ServiceBadge(service = service, size = 42.dp)
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = service.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    text = subtitleOverride
                        ?: account?.displayName?.takeIf { it.isNotBlank() }
                        ?: "未登录",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StatusDot(loggedIn = loggedIn)
            Spacer(modifier = Modifier.width(12.dp))
            Icon(
                imageVector = Icons.Outlined.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(20.dp),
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
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(24.dp),
            )
            Spacer(modifier = Modifier.width(16.dp))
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
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
