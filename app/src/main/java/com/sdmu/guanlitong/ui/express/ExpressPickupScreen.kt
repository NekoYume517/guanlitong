package com.sdmu.guanlitong.ui.express

import android.content.Intent
import android.graphics.BitmapFactory
import android.provider.MediaStore
import android.util.Base64
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.sdmu.guanlitong.data.express.pickup.model.CodeType
import com.sdmu.guanlitong.data.express.pickup.model.ExpressDetail
import com.sdmu.guanlitong.data.express.pickup.model.ExpressItem
import com.sdmu.guanlitong.data.express.pickup.model.ExpressStatus
import com.sdmu.guanlitong.data.express.pickup.model.Platform
import com.sdmu.guanlitong.data.express.pickup.model.TrackPoint
import com.sdmu.guanlitong.data.express.pickup.platform.pdd.PddQrClient
import com.sdmu.guanlitong.data.express.pickup.platform.sf.SfAdapter
import com.sdmu.guanlitong.ui.components.CenteredLoading
import com.sdmu.guanlitong.ui.components.CenteredMessage
import com.sdmu.guanlitong.ui.components.InlineLoading
import com.sdmu.guanlitong.ui.components.LoginRequired
import com.sdmu.guanlitong.ui.components.TabGroup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val ORDERED_PLATFORMS = listOf(
    Platform.TAOBAO,
    Platform.PDD,
    Platform.JD,
    Platform.SF,
    Platform.RYLL,
)

private val IDENTITY_PLATFORMS = ORDERED_PLATFORMS

/**
 * 快递助手独立页面：五平台账号登录、包裹与取件码、单号查询、身份码。
 *
 * 所有数据由各平台适配器直连官方接口取得，凭据只在本机加密保存；页面只读，不代下单、不代取件。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpressPickupScreen(
    onBack: () -> Unit,
    initialTab: ExpressPickupTab = ExpressPickupTab.Parcels,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = remember(context) { ExpressPickupController(context, scope) }
    val state = controller.state
    val snackbar = remember { SnackbarHostState() }
    var initialTabApplied by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { controller.dispose() }
    }

    LaunchedEffect(Unit) {
        if (!initialTabApplied) {
            initialTabApplied = true
            if (initialTab != ExpressPickupTab.Parcels) controller.setTab(initialTab)
        }
    }

    LaunchedEffect(state.loggedIn) {
        if (state.tab == ExpressPickupTab.Parcels && state.loggedIn.isNotEmpty() && !state.parcelsLoaded) {
            controller.loadParcels(force = true)
        }
    }

    LaunchedEffect(state.tab) {
        if (state.tab == ExpressPickupTab.Parcels && state.loggedIn.isNotEmpty() && !state.parcelsLoaded) {
            controller.loadParcels(force = false)
        }
        if (state.tab == ExpressPickupTab.Identity) {
            val p = state.selectedIdentity
            if (controller.isLoggedIn(p) && state.identityCodes[p] == null && state.identityErrors[p] == null) {
                controller.refreshIdentity(p)
            }
        }
    }

    LaunchedEffect(state.message) {
        val msg = state.message ?: return@LaunchedEffect
        snackbar.showSnackbar(msg)
        controller.clearMessage()
    }

    // 京东滑块 / 顺丰极验：原生 Activity 承载 WebView，避免 Compose 容器不出帧。
    LaunchedEffect(state.webDialog) {
        val dialog = state.webDialog ?: return@LaunchedEffect
        if (dialog.kind == WebKind.JD_CAPTCHA || dialog.kind == WebKind.SF_GEETEST) {
            CaptchaActivity.onResult = { json ->
                if (dialog.kind == WebKind.JD_CAPTCHA) controller.jdOnCaptchaResult(json.orEmpty())
                else controller.sfOnCaptchaResult(json.orEmpty())
            }
            val intent = Intent(context, CaptchaActivity::class.java).apply {
                putExtra(CaptchaActivity.EXTRA_URL, dialog.url)
                putExtra(CaptchaActivity.EXTRA_ASSET, dialog.asset)
            }
            runCatching { context.startActivity(intent) }.onFailure {
                CaptchaActivity.onResult = null
                controller.dismissWebDialog()
                controller.showMessage("无法打开安全验证页面")
            }
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Text("快递助手") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            TabGroup(
                labels = ExpressPickupTab.entries.map { it.label },
                selectedIndex = state.tab.ordinal,
                onSelect = { controller.setTab(ExpressPickupTab.entries[it]) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            Box(Modifier.fillMaxWidth().weight(1f)) {
                when (state.tab) {
                    ExpressPickupTab.Parcels -> ParcelsTab(
                        state = state,
                        controller = controller,
                        onGoAccounts = { controller.setTab(ExpressPickupTab.Accounts) },
                    )
                    ExpressPickupTab.Lookup -> LookupTab(state = state, controller = controller)
                    ExpressPickupTab.Identity -> IdentityTab(state = state, controller = controller)
                    ExpressPickupTab.Accounts -> AccountsTab(state = state, controller = controller)
                }
            }
        }
    }

    // 多账号选择
    if (state.tbAccounts.isNotEmpty()) {
        AlertDialog(
            onDismissRequest = controller::taobaoDismissAccounts,
            title = { Text("选择淘宝账号") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    state.tbAccounts.forEach { acc ->
                        TextButton(
                            onClick = { controller.taobaoSelectAccount(acc.uniqId) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = acc.nick.ifBlank { "淘宝账号" } + if (acc.mostFrequent) "（常用）" else "",
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = controller::taobaoDismissAccounts) { Text("取消") } },
        )
    }

    // 包裹详情
    state.detailFor?.let { item ->
        ExpressDetailDialog(
            item = item,
            detail = state.detail,
            loading = state.detailLoading,
            error = state.detailError,
            onDismiss = controller::dismissDetail,
        )
    }

    // 拼多多扫码弹窗
    state.pddQr?.let { qr ->
        PddQrDialog(
            qr = qr,
            busy = state.busy,
            onVerifySms = controller::pddVerifySms,
            onAnswerQuiz = controller::pddAnswerQuiz,
            onDismiss = controller::pddCancelQr,
        )
    }

    // 网页登录 / 验证弹窗（淘宝、拼多多）
    state.webDialog?.let { dialog ->
        if (dialog.kind == WebKind.TAOBAO_RISK || dialog.kind == WebKind.TAOBAO_FULL_LOGIN || dialog.kind == WebKind.PDD_VERIFY) {
            ExpressWebDialog(
                dialog = dialog,
                onDetect = { header ->
                    controller.onWebCookies(header)
                    controller.state.webDialog == null
                },
                onDismiss = controller::dismissWebDialog,
            )
        }
    }
}

// ==================== 包裹列表 ====================

@Composable
private fun ParcelsTab(
    state: ExpressPickupUiState,
    controller: ExpressPickupController,
    onGoAccounts: () -> Unit,
) {
    val parcelPlatforms = setOf(Platform.SF, Platform.TAOBAO, Platform.PDD, Platform.RYLL)
    val hasAny = state.loggedIn.any { it in parcelPlatforms }
    if (!hasAny && state.parcels.isEmpty()) {
        LoginRequired(
            onLogin = onGoAccounts,
            modifier = Modifier.fillMaxSize(),
            supportingText = "登录淘宝、拼多多、顺丰或如意邻里后，可在这里查看包裹、取件码与物流详情。",
        )
        return
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "共 ${state.parcels.size} 件",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = { controller.loadParcels(force = true) },
                enabled = !state.parcelsLoading,
            ) {
                if (state.parcelsLoading) {
                    InlineLoading(size = 18.dp)
                } else {
                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(4.dp))
                Text("刷新")
            }
        }
        state.parcelsError?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        when {
            state.parcelsLoading && state.parcels.isEmpty() ->
                CenteredLoading(text = "正在读取各平台包裹…")
            state.parcels.isEmpty() ->
                CenteredMessage(
                    text = state.parcelsError ?: "暂无待取件或运输中的包裹",
                    modifier = Modifier.fillMaxSize(),
                )
            else -> {
                val sections = listOf(
                    "待取件" to state.parcels.filter { it.status == ExpressStatus.WAIT_PICKUP },
                    "运输中" to state.parcels.filter {
                        it.status == ExpressStatus.IN_TRANSIT || it.status == ExpressStatus.UNKNOWN
                    },
                    "已签收" to state.parcels.filter {
                        it.status == ExpressStatus.PICKED || it.status == ExpressStatus.TIMEOUT
                    },
                ).filter { it.second.isNotEmpty() }
                LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    sections.forEach { (title, items) ->
                        item(key = "section_$title") {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                        items(items, key = { it.platform.name + "|" + it.id }) { item ->
                            ExpressCard(item = item, onClick = { controller.loadDetail(item) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpressCard(item: ExpressItem, onClick: () -> Unit) {
    OutlinedCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = item.station.ifBlank { "${item.platform.label}包裹" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = item.platform.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            item.trackingNo?.takeIf { it.isNotBlank() }?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            item.summary?.takeIf { it.isNotBlank() }?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!item.pickupCode.isNullOrBlank()) {
                val source = item.pickupCodeSource?.takeIf { it != item.platform }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "取件码 ${item.pickupCode}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (source != null) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "来自${source.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpressDetailDialog(
    item: ExpressItem,
    detail: ExpressDetail?,
    loading: Boolean,
    error: String?,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = detail?.trackingNo?.takeIf { it.isNotBlank() }
                    ?: item.trackingNo?.takeIf { it.isNotBlank() }
                    ?: item.station.ifBlank { "包裹详情" },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!item.pickupCode.isNullOrBlank()) {
                    Text(
                        text = "取件码 ${item.pickupCode}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                when {
                    loading -> Box(Modifier.fillMaxWidth().height(120.dp)) { CenteredLoading() }
                    detail != null -> {
                        DetailSummary(detail)
                        HorizontalDivider()
                        TrackTimeline(detail.tracks)
                    }
                    else -> Text(
                        text = error ?: "暂无更多物流详情",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } },
    )
}

@Composable
private fun DetailSummary(detail: ExpressDetail) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        detail.statusDesc?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        }
        listOfNotNull(
            detail.courier?.takeIf { it.isNotBlank() }?.let { "快递 $it" },
            detail.goodsName?.takeIf { it.isNotBlank() },
            detail.fromTo?.takeIf { it.isNotBlank() },
            detail.sender?.takeIf { it.isNotBlank() }?.let { "寄 $it" },
            detail.receiver?.takeIf { it.isNotBlank() }?.let { "收 $it" },
        ).forEach {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun TrackTimeline(tracks: List<TrackPoint>) {
    if (tracks.isEmpty()) {
        Text(
            text = "暂无物流轨迹",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        tracks.forEachIndexed { index, track ->
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .size(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (index == 0) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant
                        )
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    track.opTime?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    track.opName?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    }
                    track.description?.takeIf { it.isNotBlank() }?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

// ==================== 单号查询 ====================

@Composable
private fun LookupTab(state: ExpressPickupUiState, controller: ExpressPickupController) {
    var input by rememberSaveable { mutableStateOf("") }
    var suffix by rememberSaveable { mutableStateOf("") }
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            label = { Text("快递单号（可粘贴整段物流/短信）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = suffix,
            onValueChange = { value ->
                suffix = value.filter { it.isDigit() }.take(4)
            },
            label = { Text("收件手机后四位（顺丰/圆通可选）") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        Button(
            onClick = { controller.lookup(input, suffix) },
            enabled = !state.lookupSearching && input.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (state.lookupSearching) {
                InlineLoading(size = 18.dp, color = MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.width(8.dp))
                Text("查询中…")
            } else {
                Text("查询")
            }
        }
        state.lookupNotice?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        state.lookupResult?.let { result ->
            OutlinedCard(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.outlinedCardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                ),
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = result.number,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                    )
                    result.pickupCode?.let { code ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = "取件码",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = code.code,
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = "来自${code.platform.label}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            TextButton(onClick = {
                                clipboard.setText(AnnotatedString(code.code))
                                Toast.makeText(context, "已复制取件码", Toast.LENGTH_SHORT).show()
                            }) { Text("复制") }
                        }
                    }
                    result.item?.let { item ->
                        if (item.pickupCode.isNullOrBlank()) {
                            AgentInfoRow(item)
                        }
                    }
                    result.notice?.let {
                        Text(
                            text = it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    result.needSuffixPlatform?.let { platform ->
                        Text(
                            text = "请在上方填写收件手机后 4 位，再点查询（${platform.label}）",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    result.detail?.let {
                        HorizontalDivider()
                        DetailSummary(it)
                        if (it.tracks.isNotEmpty()) {
                            HorizontalDivider()
                            TrackTimeline(it.tracks)
                        }
                    }
                }
            }
        }
        Text(
            text = "只查询已登录平台里的包裹与公开查件；未登录或接口未返回时会说明原因。手机后四位只用于本次请求，不写入日志和缓存。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}

@Composable
private fun AgentInfoRow(item: ExpressItem) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = item.station.ifBlank { item.platform.label },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
        item.summary?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

// ==================== 身份码 ====================

@Composable
private fun IdentityTab(state: ExpressPickupUiState, controller: ExpressPickupController) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var nowSec by remember { mutableLongStateOf(System.currentTimeMillis() / 1000) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            nowSec = System.currentTimeMillis() / 1000
        }
    }

    LaunchedEffect(state.selectedIdentity, state.loggedIn) {
        val p = state.selectedIdentity
        if (controller.isLoggedIn(p) && state.identityCodes[p] == null && state.identityErrors[p] == null) {
            controller.refreshIdentity(p)
        }
    }

    val selectedPlatform = state.selectedIdentity
    if (!controller.isLoggedIn(selectedPlatform)) {
        Column(Modifier.fillMaxSize()) {
            TabGroup(
                labels = IDENTITY_PLATFORMS.map { it.label },
                selectedIndex = IDENTITY_PLATFORMS.indexOf(selectedPlatform),
                onSelect = { controller.selectIdentity(IDENTITY_PLATFORMS[it]) },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            LoginRequired(
                onLogin = { controller.setTab(ExpressPickupTab.Accounts) },
                modifier = Modifier.fillMaxSize(),
                supportingText = "登录${selectedPlatform.label}后即可出示身份码。",
            )
        }
        return
    }

    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        TabGroup(
            labels = IDENTITY_PLATFORMS.map { it.label },
            selectedIndex = IDENTITY_PLATFORMS.indexOf(selectedPlatform),
            onSelect = { controller.selectIdentity(IDENTITY_PLATFORMS[it]) },
        )
        val platform = selectedPlatform

        val code = state.identityCodes[platform]
        val loading = platform in state.identityLoading
        val error = state.identityErrors[platform]
        val sfSeg = if (platform == Platform.SF) controller.sfStaticSeg() else null
        val displayContent = if (platform == Platform.SF && sfSeg != null) {
            SfAdapter.build(nowSec, sfSeg)
        } else {
            code?.content
        }

        OutlinedCard(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.outlinedCardColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            ),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = platform.label + "身份码",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                when {
                    loading && displayContent == null -> {
                        Box(Modifier.fillMaxWidth().height(220.dp)) { CenteredLoading() }
                    }
                    displayContent != null -> {
                        val type = if (platform == Platform.RYLL) CodeType.BARCODE else CodeType.QR
                        PickupCodeImage(
                            content = displayContent,
                            type = type,
                            modifier = Modifier.size(if (type == CodeType.BARCODE) 260.dp else 240.dp),
                        )
                        Text(
                            text = displayContent,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 1.sp,
                            ),
                            textAlign = TextAlign.Center,
                        )
                        val expireAt = code?.expireAt
                        val remain = expireAt?.let { ((it - System.currentTimeMillis()) / 1000).coerceAtLeast(0) }
                        if (remain != null) {
                            Text(
                                text = if (remain > 0) "有效期约剩 $remain 秒" else "已过期，请点击刷新",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (remain > 0) MaterialTheme.colorScheme.onSurfaceVariant
                                else MaterialTheme.colorScheme.error,
                            )
                        }
                        if (platform == Platform.SF) {
                            Text(
                                text = "顺丰身份码每秒自动变化，无需手动刷新",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = {
                                clipboard.setText(AnnotatedString(displayContent))
                                Toast.makeText(context, "已复制身份码", Toast.LENGTH_SHORT).show()
                            }) { Text("复制") }
                            TextButton(
                                onClick = { controller.refreshIdentity(platform, force = true) },
                                enabled = !loading,
                            ) { Text("刷新") }
                        }
                    }
                    else -> {
                        Text(
                            text = error ?: "还没有获取身份码",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (error != null) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Button(
                            onClick = { controller.refreshIdentity(platform, force = true) },
                            enabled = !loading,
                        ) {
                            if (loading) InlineLoading(size = 18.dp, color = MaterialTheme.colorScheme.onPrimary)
                            else Text("获取身份码")
                        }
                    }
                }
            }
        }
        Text(
            text = "到驿站后将屏幕亮度调高，对准扫码设备；动态码过期后重新获取即可。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}

// ==================== 账号登录 ====================

@Composable
private fun AccountsTab(state: ExpressPickupUiState, controller: ExpressPickupController) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "快递账号",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = controller::checkLoginStates,
                    enabled = state.loggedIn.isNotEmpty() && !state.busy,
                ) { Text("检查登录状态") }
            }
        }
        item {
            Text(
                text = "各平台账号只用你在官方 App 绑定的手机号登录，凭据经 Android Keystore 加密后仅保存在本机，用来读取包裹、取件码和身份码。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        items(ORDERED_PLATFORMS, key = { it.name }) { platform ->
            PlatformAccountCard(state = state, controller = controller, platform = platform)
        }
    }
}

@Composable
private fun PlatformAccountCard(
    state: ExpressPickupUiState,
    controller: ExpressPickupController,
    platform: Platform,
) {
    val logged = controller.isLoggedIn(platform)
    val needRelogin = controller.needRelogin(platform)
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = platform.label,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = when {
                        needRelogin -> "登录已失效"
                        logged -> "已登录"
                        else -> "未登录"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    color = when {
                        needRelogin -> MaterialTheme.colorScheme.error
                        logged -> Color(0xFF2E9B5B)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
                if (logged) {
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { controller.logout(platform) }) { Text("退出") }
                }
            }
            if (needRelogin) {
                Text(
                    text = "登录态可能已失效，请退出后重新登录。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (!logged) {
                when (platform) {
                    Platform.TAOBAO -> TaobaoLoginForm(state, controller)
                    Platform.PDD -> PddLoginForm(state, controller)
                    Platform.JD -> JdLoginForm(state, controller)
                    Platform.SF -> SfLoginForm(state, controller)
                    Platform.RYLL -> RyllLoginForm(state, controller)
                }
            }
        }
    }
}

@Composable
private fun TaobaoLoginForm(state: ExpressPickupUiState, controller: ExpressPickupController) {
    var phone by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "淘宝 / 菜鸟 · 手机号 + 短信验证码登录",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = phone,
            onValueChange = { phone = it.filter { c -> c.isDigit() }.take(11) },
            label = { Text("手机号") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(
            onClick = { controller.taobaoSendSms(phone) },
            enabled = !state.busy && phone.length == 11,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (state.tbSmsSent) "重新发送验证码" else "发送验证码") }
        if (state.tbSmsSent) {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.filter { c -> c.isDigit() }.take(6) },
                label = { Text("短信验证码") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { controller.taobaoLogin(code) },
                enabled = !state.busy && code.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("登录淘宝") }
        }
        TextButton(
            onClick = controller::taobaoOpenWebLogin,
            enabled = !state.busy,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("网页版登录（短信安全验证异常时）") }
    }
}

@Composable
private fun PddLoginForm(state: ExpressPickupUiState, controller: ExpressPickupController) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "拼多多 / 多多驿站 · 扫码登录",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = controller::pddStartQr,
            enabled = !state.busy && state.pddQr == null,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("扫码登录") }
        Text(
            "扫码登录不会让本机拼多多 App 下线；若触发二次验证，会在弹窗里提示输短信码或选择题。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
        )
    }
}

@Composable
private fun JdLoginForm(state: ExpressPickupUiState, controller: ExpressPickupController) {
    var phone by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var showPaste by rememberSaveable { mutableStateOf(false) }
    var ptKey by rememberSaveable { mutableStateOf("") }
    var pin by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "京东 · 短信验证码登录（发码前先过滑块）",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = phone,
            onValueChange = { phone = it.filter { c -> c.isDigit() }.take(11) },
            label = { Text("手机号") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(
            onClick = { controller.jdPrepareSms(phone) },
            enabled = !state.busy && phone.length == 11,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (state.jdSmsSent) "重新获取验证码" else "获取验证码") }
        if (state.jdSmsSent) {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.filter { c -> c.isDigit() }.take(6) },
                label = { Text("短信验证码") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { controller.jdVerifySms(code) },
                enabled = !state.busy && code.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("登录京东") }
        }
        TextButton(onClick = { showPaste = !showPaste }) {
            Text(if (showPaste) "收起粘贴登录" else "粘贴 pt_key / pin 兜底")
        }
        if (showPaste) {
            OutlinedTextField(
                value = ptKey,
                onValueChange = { ptKey = it },
                label = { Text("pt_key") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = pin,
                onValueChange = { pin = it },
                label = { Text("pin") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { controller.jdLoginManual(ptKey, pin) },
                enabled = !state.busy && ptKey.isNotBlank() && pin.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("保存京东凭据") }
        }
    }
}

@Composable
private fun SfLoginForm(state: ExpressPickupUiState, controller: ExpressPickupController) {
    var phone by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var showPaste by rememberSaveable { mutableStateOf(false) }
    var token by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "顺丰 · 短信验证码登录（发码前先过滑块）",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = phone,
            onValueChange = { phone = it.filter { c -> c.isDigit() }.take(11) },
            label = { Text("手机号") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(
            onClick = { controller.sfStartCaptcha(phone) },
            enabled = !state.busy && phone.length == 11,
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (state.sfSmsSent) "重新获取验证码" else "获取验证码") }
        if (state.sfSmsSent) {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.filter { c -> c.isDigit() }.take(6) },
                label = { Text("短信验证码") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { controller.sfLoginSms(code) },
                enabled = !state.busy && code.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("登录顺丰") }
        }
        TextButton(onClick = { showPaste = !showPaste }) {
            Text(if (showPaste) "收起兜底登录" else "粘贴 YJY-Auth 兜底")
        }
        if (showPaste) {
            OutlinedTextField(
                value = token,
                onValueChange = { token = it },
                label = { Text("YJY-Auth token") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { controller.sfLoginManual(token) },
                enabled = !state.busy && token.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("保存顺丰凭据") }
        }
    }
}

@Composable
private fun RyllLoginForm(state: ExpressPickupUiState, controller: ExpressPickupController) {
    var phone by rememberSaveable { mutableStateOf("") }
    var captcha by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "如意邻里（圆通驿站）· 图形验证码 + 短信验证码登录",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        val vcodeBitmap = remember(state.ryllVcodeBase64) {
            state.ryllVcodeBase64?.let { raw ->
                runCatching {
                    val b64 = raw.substringAfter("base64,", raw)
                    val bytes = Base64.decode(b64, Base64.DEFAULT)
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }.getOrNull()
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (vcodeBitmap != null) {
                Image(
                    bitmap = vcodeBitmap,
                    contentDescription = "图形验证码",
                    modifier = Modifier
                        .size(width = 112.dp, height = 40.dp)
                        .clip(RoundedCornerShape(6.dp)),
                    contentScale = ContentScale.Fit,
                )
            }
            OutlinedButton(
                onClick = controller::ryllFetchVcode,
                enabled = !state.busy,
            ) { Text(if (vcodeBitmap == null) "获取图形码" else "换一张") }
        }
        OutlinedTextField(
            value = captcha,
            onValueChange = { captcha = it.take(4) },
            label = { Text("图形验证码") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = phone,
            onValueChange = { phone = it.filter { c -> c.isDigit() }.take(11) },
            label = { Text("手机号") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedButton(
            onClick = { controller.ryllSendSms(phone, captcha) },
            enabled = !state.busy && phone.length == 11 && captcha.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(if (state.ryllSmsSent) "重新发送短信" else "发送短信验证码") }
        if (state.ryllSmsSent) {
            OutlinedTextField(
                value = code,
                onValueChange = { code = it.filter { c -> c.isDigit() }.take(6) },
                label = { Text("短信验证码") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = { controller.ryllLogin(code) },
                enabled = !state.busy && code.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("登录如意邻里") }
        }
    }
}

// ==================== 拼多多扫码 / 二次验证弹窗 ====================

@Composable
private fun PddQrDialog(
    qr: PddQrUi,
    busy: Boolean,
    onVerifySms: (String) -> Unit,
    onAnswerQuiz: (List<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var smsCode by remember { mutableStateOf("") }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(20.dp),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "拼多多扫码登录",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
                qr.hint?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                if (qr.content != null && !qr.smsVerify && qr.quiz == null) {
                    PickupCodeImage(
                        content = qr.content,
                        type = CodeType.QR,
                        modifier = Modifier.size(240.dp),
                    )
                    TextButton(onClick = {
                        scope.launch {
                            val ok = withContext(Dispatchers.IO) {
                                runCatching {
                                    val bmp = encodeQrBitmap(qr.content) ?: return@runCatching false
                                    MediaStore.Images.Media.insertImage(
                                        context.contentResolver,
                                        bmp,
                                        "pdd_login_qr_${System.currentTimeMillis()}.png",
                                        "拼多多登录二维码",
                                    ) != null
                                }.getOrDefault(false)
                            }
                            Toast.makeText(
                                context,
                                if (ok) "已保存到相册，可用其他设备上的拼多多扫码" else "保存失败",
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    }) { Text("保存二维码到相册") }
                }
                if (qr.smsVerify) {
                    OutlinedTextField(
                        value = smsCode,
                        onValueChange = { smsCode = it.filter { c -> c.isDigit() }.take(6) },
                        label = { Text("短信验证码") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = { onVerifySms(smsCode) },
                        enabled = smsCode.isNotBlank() && !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("验证并登录") }
                }
                qr.quiz?.let { quiz ->
                    PddQuizSection(quiz = quiz, msg = qr.quizMsg, busy = busy, onSubmit = onAnswerQuiz)
                }
            }
        }
    }
}

@Composable
private fun PddQuizSection(
    quiz: PddQrClient.QuizQuestion,
    msg: String?,
    busy: Boolean,
    onSubmit: (List<String>) -> Unit,
) {
    val multi = quiz.correctAnswerCnt > 1
    var single by remember(quiz.questionId) { mutableStateOf<String?>(null) }
    var multiSet by remember(quiz.questionId) { mutableStateOf(setOf<String>()) }
    val selected = if (multi) multiSet.toList() else listOfNotNull(single)
    val canSubmit = selected.isNotEmpty() && (!multi || selected.size == quiz.correctAnswerCnt) && !busy
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = quiz.desc.ifBlank { "请选择正确答案" } + if (multi) "（需选 ${quiz.correctAnswerCnt} 项）" else "（单选）",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        if (!msg.isNullOrBlank()) {
            Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        }
        for ((key, value) in quiz.options) {
            val checked = if (multi) key in multiSet else single == key
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        if (multi) {
                            multiSet = if (key in multiSet) multiSet - key
                            else if (multiSet.size < quiz.correctAnswerCnt) multiSet + key else multiSet
                        } else {
                            single = key
                        }
                    }
                    .padding(vertical = 4.dp),
            ) {
                if (multi) {
                    Checkbox(checked = checked, onCheckedChange = null)
                } else {
                    RadioButton(selected = checked, onClick = null)
                }
                Spacer(Modifier.width(8.dp))
                if (value.startsWith("http")) {
                    AsyncImage(
                        model = value,
                        contentDescription = "选项图片",
                        modifier = Modifier.size(width = 140.dp, height = 90.dp),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    Text(value, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        Button(
            onClick = { onSubmit(selected) },
            enabled = canSubmit,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (busy) InlineLoading(size = 18.dp, color = MaterialTheme.colorScheme.onPrimary)
            else Text(if (multi) "提交答案（${selected.size}/${quiz.correctAnswerCnt}）" else "提交答案")
        }
    }
}
