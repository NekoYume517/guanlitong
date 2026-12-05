package com.sdmu.guanlitong.ui.cx

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sdmu.guanlitong.service.BrushOverlayManager
import com.sdmu.guanlitong.service.CxOverlayPolicy
import com.sdmu.guanlitong.service.CxOverlaySettings

private const val TAG = "CxOverlayUi"

private fun canDrawOverlay(context: Context): Boolean = try {
    Settings.canDrawOverlays(context)
} catch (e: Throwable) {
    false
}

/** 打开系统的「显示在其他应用上层」授权页；没有该页就退到应用详情。 */
fun openOverlaySettings(context: Context) {
    val packageUri = Uri.parse("package:${context.packageName}")
    val intents = listOf(
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, packageUri),
        Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri),
    )
    for (intent in intents) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        } catch (e: Throwable) {
            Log.i(TAG, "overlay settings unavailable: ${intent.action}")
        }
    }
}

/**
 * 「开启悬浮窗」的一次性推荐：从未推荐且没有权限时问一次；用户选完后记住，
 * 不再反复弹。无论选哪个，[require] 传入的开始动作都会继续执行（不阻塞刷课）。
 */
@Stable
class CxOverlayPrompt(
    private val shouldAsk: () -> Boolean,
    private val markRecommended: () -> Unit,
    private val openSettings: () -> Unit,
) {

    internal var pending by mutableStateOf<(() -> Unit)?>(null)
        private set

    fun require(action: () -> Unit) {
        if (shouldAsk()) pending = action else action()
    }

    internal fun skipAndProceed() {
        val action = pending ?: return
        pending = null
        markRecommended()
        action()
    }

    internal fun openSettingsAndProceed() {
        val action = pending ?: return
        pending = null
        markRecommended()
        openSettings()
        action()
    }

    internal fun clear() {
        pending = null
    }
}

@Composable
fun rememberCxOverlayPrompt(): CxOverlayPrompt {
    val context = LocalContext.current
    val settings = remember(context) { CxOverlaySettings(context.applicationContext) }
    return remember(context, settings) {
        CxOverlayPrompt(
            shouldAsk = {
                CxOverlayPolicy.shouldRecommend(
                    hasPermission = canDrawOverlay(context),
                    alreadyRecommended = settings.wasRecommended(),
                )
            },
            markRecommended = { settings.markRecommended() },
            openSettings = { openOverlaySettings(context) },
        )
    }
}

@Composable
fun CxOverlayPromptDialog(prompt: CxOverlayPrompt) {
    if (prompt.pending == null) return
    AlertDialog(
        onDismissRequest = { prompt.clear() },
        title = { Text("开启后台悬浮窗？") },
        text = {
            Text("在其它应用或桌面也能看到刷课进度和当前任务点；悬浮窗可拖动，拖到底部「删除」即可关闭，不影响刷课。")
        },
        confirmButton = {
            TextButton(onClick = { prompt.openSettingsAndProceed() }) { Text("去开启") }
        },
        dismissButton = {
            TextButton(onClick = { prompt.skipAndProceed() }) { Text("暂不开启") }
        },
    )
}

/**
 * 后台悬浮窗状态卡：权限就是开关，没有可关闭的 Switch。
 * 已授权显示「已开启」并说明拖删除只是临时隐藏、回前台自动恢复；
 * 未授权提供直达系统授权页的入口。
 */
@Composable
fun CxOverlaySwitchCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(canDrawOverlay(context)) }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                granted = canDrawOverlay(context)
                // 从授权页返回后立刻生效，不等下一次任务进度变化。
                BrushOverlayManager.refresh(context.applicationContext)
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("后台悬浮窗", style = MaterialTheme.typography.titleSmall)
                    Text(
                        if (granted) {
                            "已开启：在其它应用/桌面显示刷课进度"
                        } else {
                            "未授予悬浮窗权限"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (granted) {
                    Text(
                        "已开启",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                if (granted) {
                    "拖到底部「删除」只是暂时隐藏，回到前台会自动恢复；" +
                        "要关闭请到系统设置撤销「显示在其他应用上层」权限"
                } else {
                    "授权后自动显示，不需要额外开关"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!granted) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { openOverlaySettings(context) }) { Text("去授权") }
                }
            }
        }
    }
}
