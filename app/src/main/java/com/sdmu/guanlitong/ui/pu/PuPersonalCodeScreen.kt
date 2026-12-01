package com.sdmu.guanlitong.ui.pu

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sdmu.guanlitong.data.pu.PuActions
import com.sdmu.guanlitong.data.pu.PuPersonalCode
import com.sdmu.guanlitong.data.pu.PuPersonalCodec
import com.sdmu.guanlitong.data.pu.mask
import com.sdmu.guanlitong.ui.sdgy.QrImage
import com.sdmu.guanlitong.ui.sdgy.SdgyLoading
import com.sdmu.guanlitong.ui.sdgy.SdgyScaffold
import kotlinx.coroutines.delay

/** 二维码边长（§4.2）。 */
private val PERSONAL_QR_SIZE = 352.dp

/** `refresh` 钳制范围（§4.2）：服务端给越界值也不能把客户端拖死。 */
private const val REFRESH_MIN_SECONDS = 5
private const val REFRESH_MAX_SECONDS = 600

/** 每隔这么久重新对一次服务端时间，纠正本机时钟漂移。 */
private const val RESYNC_SECONDS = 300

/**
 * 我的签到码。
 *
 * 官方个人码明文是 `xyhui://user/{uid}/{秒级时间戳}/{username}`，DES 加密后固定 76 字符。
 * 刷新时**只有时间戳在变**，uid 与账号不变，所以本地就能重算：
 *
 * - 首次（以及每 [RESYNC_SECONDS] 秒、手动刷新）向服务端取一次 uid/username 与服务端秒；
 * - 其余时间本机每秒推进时间戳、本地重新加密，**不再发请求**；
 * - 时间戳以服务端时间锚定，否则签到员端的时间校验会判过期。
 */
@Composable
fun PuPersonalCodeScreen(onBack: () -> Unit, onOpenAccount: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = rememberPuCredStore()

    var seed by remember { mutableStateOf<PuPersonalCode?>(null) }
    var code by remember { mutableStateOf<String?>(null) }
    var anchorTs by remember { mutableLongStateOf(0L) }
    var elapsed by remember { mutableIntStateOf(0) }
    var refreshSeconds by remember { mutableIntStateOf(30) }
    var remaining by remember { mutableIntStateOf(30) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var authLost by remember { mutableStateOf(false) }
    var refreshKey by remember { mutableIntStateOf(0) }

    // 1) 取种子：uid / username / 服务端秒 / 刷新间隔
    LaunchedEffect(refreshKey, store.loggedIn) {
        if (!store.loggedIn) return@LaunchedEffect
        if (seed == null) loading = true
        when (val r = puCall(context) { PuActions.personalCode() }) {
            is PuOutcome.Ok -> {
                seed = r.value
                anchorTs = r.value.ts
                elapsed = 0
                refreshSeconds = r.value.refresh.coerceIn(REFRESH_MIN_SECONDS, REFRESH_MAX_SECONDS)
                remaining = refreshSeconds
                code = r.value.code
                error = null
                loading = false
            }

            is PuOutcome.AuthLost -> {
                authLost = true
                loading = false
            }

            is PuOutcome.Fail -> {
                loading = false
                error = r.message
                // 已有种子时继续用本地时间戳续跑，不因一次刷新失败就断码。
                if (seed == null) return@LaunchedEffect
            }
        }
    }

    // 2) 本地 tick：每秒推进时间戳，到点重新加密，不发网络请求
    LaunchedEffect(seed, refreshSeconds) {
        val current = seed ?: return@LaunchedEffect
        var sinceResync = 0
        while (true) {
            delay(1_000L)
            if (authLost) return@LaunchedEffect
            elapsed += 1
            sinceResync += 1
            remaining = (refreshSeconds - elapsed).coerceAtLeast(0)
            if (elapsed >= refreshSeconds) {
                elapsed = 0
                remaining = refreshSeconds
                anchorTs += refreshSeconds
                val ts = anchorTs
                code = runCatching {
                    PuPersonalCodec.encode(current.uid, current.username, ts)
                }.getOrElse { code }
            }
            if (sinceResync >= RESYNC_SECONDS) {
                sinceResync = 0
                refreshKey++
            }
        }
    }

    SdgyScaffold(
        title = "我的签到码",
        onBack = onBack,
        modifier = modifier,
        actions = {
            if (store.loggedIn && !authLost) {
                IconButton(onClick = { refreshKey++ }, enabled = !loading) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "立即刷新")
                }
            }
        },
    ) { padding ->
        when {
            !store.loggedIn -> PuLoginPrompt(onOpenAccount, Modifier.fillMaxSize().padding(padding))

            authLost -> PuErrorState(PU_AUTH_LOST, null, Modifier.fillMaxSize().padding(padding))

            loading && code == null -> SdgyLoading("正在生成签到码…", Modifier.fillMaxSize().padding(padding))

            code == null || seed == null -> PuErrorState(
                error ?: "签到码生成失败",
                onRetry = { refreshKey++ },
                modifier = Modifier.fillMaxSize().padding(padding),
            )

            else -> {
                val current = seed!!
                Column(
                    Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    QrImage(
                        text = code!!,
                        modifier = Modifier.size(PERSONAL_QR_SIZE),
                        sizePx = 1024,
                    )

                    Spacer(Modifier.height(24.dp))

                    Text(
                        current.name.ifBlank { "第二课堂用户" },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "账号 ${mask(current.username)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(14.dp))

                    val fraction = (remaining.toFloat() / refreshSeconds.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (remaining > 0) "$remaining 秒后自动刷新" else "正在换码…",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "每 $refreshSeconds 秒刷新",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (error != null) {
                        Spacer(Modifier.height(12.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = MaterialTheme.shapes.medium,
                        ) {
                            Row(
                                Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "刷新失败，展示的是上一次的码",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { refreshKey++ }) { Text("重试") }
                            }
                        }
                    }

                    Spacer(Modifier.height(18.dp))
                    Text(
                        "让签到员用「签到员扫码」对准这个二维码，扫到即完成签到。二维码每 $refreshSeconds 秒自动更换，截图会过期。",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "码长 ${code!!.length} 字符 · 本地生成",
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    )
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }
}
