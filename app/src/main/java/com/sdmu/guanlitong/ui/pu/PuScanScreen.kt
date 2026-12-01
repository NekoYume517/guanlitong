package com.sdmu.guanlitong.ui.pu

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.pu.PuActions
import com.sdmu.guanlitong.data.pu.PuActivity
import com.sdmu.guanlitong.data.pu.PuScan
import com.sdmu.guanlitong.data.pu.PuScanResult
import com.sdmu.guanlitong.data.pu.mask
import com.sdmu.guanlitong.ui.components.QrScannerDialog
import com.sdmu.guanlitong.ui.sdgy.SdgyKeyValueRow
import com.sdmu.guanlitong.ui.sdgy.SdgyScaffold
import com.sdmu.guanlitong.ui.sdgy.SdgySectionTitle
import kotlinx.coroutines.launch

/**
 * 签到员扫码。
 *
 * 流程与官方一致：**先选可签到的活动，再扫码，最后提交**。
 *
 * 1. 进入页面拉 `apis/activity/canSignList`，列出当前账号有权限签到的活动；
 * 2. 选定活动后打开相机，扫学生个人码（`xyhui://user/{uid}/…`）或活动码；
 * 3. 确认后真实提交 `apis/activity/signIn`（个人码）或 `apis/activity/signIn/activity/code`（活动码）。
 *
 * 服务端会再校验一次操作人是不是该活动的签到员，不是就回 `不是签到员`，这里原样透出。
 * 拿不到可签到列表时（非签到员），保留手填活动 ID 的入口，避免页面直接死掉。
 */
@Composable
fun PuScanScreen(
    onBack: () -> Unit,
    onOpenAccount: () -> Unit,
    onOpenActivity: (Long) -> Unit,
    initialActivityId: Long? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val store = rememberPuCredStore()
    val scope = rememberCoroutineScope()

    var activities by remember { mutableStateOf<List<PuActivity>>(emptyList()) }
    var listLoading by remember { mutableStateOf(true) }
    var listError by remember { mutableStateOf<String?>(null) }
    var listKey by remember { mutableIntStateOf(0) }

    var selectedId by remember { mutableStateOf(initialActivityId) }
    var selectedName by remember { mutableStateOf("") }
    var manualId by remember { mutableStateOf("") }

    var scanning by remember { mutableStateOf(false) }
    var raw by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<PuScanResult?>(null) }
    var showRaw by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var actionMessage by remember { mutableStateOf<String?>(null) }
    var authLost by remember { mutableStateOf(false) }

    LaunchedEffect(listKey, store.loggedIn) {
        if (!store.loggedIn) return@LaunchedEffect
        listLoading = true
        listError = null
        when (val r = puCall(context) { PuActions.canSignList() }) {
            is PuOutcome.Ok -> activities = r.value
            is PuOutcome.AuthLost -> authLost = true
            is PuOutcome.Fail -> listError = r.detail ?: r.message
        }
        listLoading = false
    }

    if (scanning) {
        QrScannerDialog(
            onDismiss = { scanning = false },
            onDecoded = { text ->
                raw = text
                result = PuScan.classify(text)
                showRaw = false
                actionMessage = null
                scanning = false
            },
        )
    }

    fun pick(id: Long, name: String) {
        selectedId = id
        selectedName = name
        result = null
        raw = null
        actionMessage = null
    }

    SdgyScaffold(title = "签到员扫码", onBack = onBack, modifier = modifier) { padding ->
        when {
            !store.loggedIn -> PuLoginPrompt(onOpenAccount, Modifier.fillMaxSize().padding(padding))

            authLost -> PuErrorState(PU_AUTH_LOST, null, Modifier.fillMaxSize().padding(padding))

            selectedId == null -> ActivityPicker(
                activities = activities,
                loading = listLoading,
                error = listError,
                manualId = manualId,
                onManualChange = { manualId = it.filter(Char::isDigit) },
                onPick = { pick(it.id, it.name) },
                onUseManual = {
                    val id = manualId.toLongOrNull() ?: 0L
                    if (id > 0L) pick(id, "")
                },
                onRetry = { listKey++ },
                modifier = Modifier.fillMaxSize().padding(padding),
            )

            else -> Column(
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                SelectedActivityCard(
                    activityId = selectedId!!,
                    name = selectedName,
                    onChange = {
                        selectedId = null
                        selectedName = ""
                        result = null
                        raw = null
                        actionMessage = null
                    },
                )

                if (actionMessage != null) {
                    MessageCard(actionMessage.orEmpty()) { actionMessage = null }
                }

                if (result == null) {
                    ScanIdleCard(onScan = { scanning = true })
                } else {
                    when (val r = result!!) {
                        is PuScanResult.User -> UserResultCard(
                            result = r,
                            busy = busy,
                            message = null,
                            onSignIn = {
                                scope.launch {
                                    busy = true
                                    actionMessage = null
                                    when (val outcome = puCall(context) {
                                        PuActions.signInFor(selectedId!!, r.uid)
                                    }) {
                                        is PuOutcome.Ok -> {
                                            actionMessage = "签到成功：" .plus(summary(outcome.value))
                                            result = null
                                            raw = null
                                        }

                                        is PuOutcome.AuthLost -> authLost = true
                                        is PuOutcome.Fail -> actionMessage = outcome.detail ?: outcome.message
                                    }
                                    busy = false
                                }
                            },
                        )

                        is PuScanResult.Activity -> ActivityResultCard(
                            result = r,
                            busy = busy,
                            message = null,
                            onOpenActivity = { if (r.id > 0L) onOpenActivity(r.id) },
                            onSignIn = {
                                scope.launch {
                                    busy = true
                                    actionMessage = null
                                    when (val outcome = puCall(context) {
                                        PuActions.scanSignIn(selectedId!!, raw.orEmpty())
                                    }) {
                                        is PuOutcome.Ok -> {
                                            actionMessage = "签到已提交：" .plus(summary(outcome.value))
                                            result = null
                                            raw = null
                                        }

                                        is PuOutcome.AuthLost -> authLost = true
                                        is PuOutcome.Fail -> actionMessage = outcome.detail ?: outcome.message
                                    }
                                    busy = false
                                }
                            },
                        )

                        is PuScanResult.Text -> TextResultCard(
                            raw = r.raw,
                            showRaw = showRaw,
                            onToggleRaw = { showRaw = !showRaw },
                        )
                    }

                    Spacer(Modifier.height(2.dp))
                    OutlinedButton(onClick = { scanning = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("重新扫描")
                    }
                }
            }
        }
    }
}

/** 把 `signInFor` 返回的模型压成一行提示，空则回退到「已提交」。 */
private fun summary(value: org.json.JSONObject?): String {
    if (value == null) return "已提交"
    val name = value.optString("name")
    val mid = value.optString("mid")
    return when {
        name.isNotBlank() && mid.isNotBlank() -> "$name · UID $mid"
        name.isNotBlank() -> name
        else -> "已提交"
    }
}

/** 第一步：选可签到活动（或手填 ID）。 */
@Composable
private fun ActivityPicker(
    activities: List<PuActivity>,
    loading: Boolean,
    error: String?,
    manualId: String,
    onManualChange: (String) -> Unit,
    onPick: (PuActivity) -> Unit,
    onUseManual: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SdgySectionTitle("选择要签到的活动")

        when {
            loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.size(10.dp))
                Text("正在获取可签到活动…", style = MaterialTheme.typography.bodyMedium)
            }

            error != null -> PuErrorState(error, onRetry = onRetry, modifier = Modifier.fillMaxWidth())

            activities.isEmpty() -> Card(
                Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            ) {
                Column(Modifier.padding(18.dp)) {
                    Text("没有可签到的活动", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "当前账号不是任何活动的签到员。可以由活动发起人在官方 App 里把你设为签到员，或直接在下方手填活动 ID 尝试。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            else -> LazyColumn(
                Modifier.fillMaxWidth().height(320.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(activities, key = { it.id }) { a ->
                    Card(
                        Modifier.fillMaxWidth().clickable { onPick(a) },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(
                                a.name.ifBlank { "活动 ${a.id}" },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                listOf(
                                    a.startTime.takeIf { it.isNotBlank() },
                                    a.signPlace.takeIf { it.isNotBlank() },
                                ).filterNotNull().joinToString(" · ").ifBlank { "ID ${a.id}" },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(4.dp))
        SdgySectionTitle("或手填活动 ID")
        OutlinedTextField(
            value = manualId,
            onValueChange = onManualChange,
            label = { Text("活动 ID") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        FilledTonalButton(
            onClick = onUseManual,
            enabled = manualId.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("使用这个活动")
        }
    }
}

/** 已选活动条：显示当前活动并提供更换。 */
@Composable
private fun SelectedActivityCard(activityId: Long, name: String, onChange: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("正在签到到", style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                name.ifBlank { "活动 $activityId" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                "活动 ID $activityId",
                style = MaterialTheme.typography.labelSmall,
            )
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onChange, contentPadding = PaddingValues(0.dp)) {
                Text("更换活动")
            }
        }
    }
}

@Composable
private fun MessageCard(text: String, onDismiss: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onDismiss) { Text("知道了") }
        }
    }
}

@Composable
private fun ScanIdleCard(onScan: () -> Unit) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(
            Modifier.fillMaxWidth().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                Icons.Outlined.QrCodeScanner,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(56.dp),
            )
            Spacer(Modifier.height(14.dp))
            Text("扫学生的签到码", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                "对准对方的「二维码签到」页面。扫到后确认即会真实提交到服务端。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(18.dp))
            FilledTonalButton(onClick = onScan, modifier = Modifier.fillMaxWidth()) {
                Text("打开相机扫码")
            }
        }
    }
}

@Composable
private fun ResultShell(
    kind: String,
    accent: Color,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Surface(color = accent, shape = RoundedCornerShape(8.dp)) {
                Text(
                    kind,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                )
            }
            Spacer(Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
private fun UserResultCard(
    result: PuScanResult.User,
    busy: Boolean,
    message: String?,
    onSignIn: () -> Unit,
) {
    ResultShell(
        kind = "学生个人码",
        accent = MaterialTheme.colorScheme.secondaryContainer,
    ) {
        Text(
            result.username.ifBlank { "第二课堂用户" },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(10.dp))
        SdgyKeyValueRow("账号", mask(result.username))
        SdgyKeyValueRow("UID", result.uid)
        Spacer(Modifier.height(12.dp))
        FilledTonalButton(
            onClick = onSignIn,
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (busy) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                Text("确认签到")
            }
        }
        if (message != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                message,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun ActivityResultCard(
    result: PuScanResult.Activity,
    busy: Boolean,
    message: String?,
    onOpenActivity: () -> Unit,
    onSignIn: () -> Unit,
) {
    val signedOutOfRange = result.type != 1
    ResultShell(
        kind = "活动签到码",
        accent = MaterialTheme.colorScheme.primaryContainer,
    ) {
        Text(
            result.title.ifBlank { if (result.id > 0L) "活动 ${result.id}" else "活动码" },
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(10.dp))
        SdgyKeyValueRow("码内活动 ID", if (result.id > 0L) result.id.toString() else "（无）")
        SdgyKeyValueRow("码类型", result.type.toString())
        if (signedOutOfRange) {
            Spacer(Modifier.height(6.dp))
            Text(
                "这个码不是签到类型（type=${result.type}），只能查看活动。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onOpenActivity,
                enabled = result.id > 0L,
                modifier = Modifier.weight(1f),
            ) {
                Text("查看活动")
            }
            FilledTonalButton(
                onClick = onSignIn,
                enabled = !busy && !signedOutOfRange,
                modifier = Modifier.weight(1f),
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("确认签到")
                }
            }
        }
        if (message != null) {
            Spacer(Modifier.height(10.dp))
            Text(
                message,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun TextResultCard(
    raw: String,
    showRaw: Boolean,
    onToggleRaw: () -> Unit,
) {
    ResultShell(
        kind = "未识别",
        accent = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Text(
            "这不是第二课堂的二维码",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "内容不匹配学生个人码（xyhui://user/…）或活动签到码格式。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(10.dp))
        TextButton(onClick = onToggleRaw, contentPadding = PaddingValues(0.dp)) {
            Text(if (showRaw) "隐藏原始内容" else "查看原始内容")
        }
        if (showRaw) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    raw,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(10.dp),
                )
            }
        }
    }
}
