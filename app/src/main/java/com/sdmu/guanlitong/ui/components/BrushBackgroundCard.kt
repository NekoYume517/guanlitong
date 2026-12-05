package com.sdmu.guanlitong.ui.components

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.service.BrushRecoverySettings

/**
 * 刷课启动页共用的一块「后台运行」设置：
 * - 「自动恢复未完成任务」开关（默认开启，可手动关闭）；
 * - 「允许后台运行」入口，依次尝试白名单申请、应用详情与系统设置，打不开时明确提示。
 *
 * 明确告知：允许之后系统/厂商仍可能结束后台任务，不做绝对承诺。
 */
@Composable
fun BrushBackgroundCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val settings = remember(context) { BrushRecoverySettings(context) }
    var autoResume by remember { mutableStateOf(settings.autoResumeEnabled) }
    var batteryHint by remember { mutableStateOf(batteryStatusText(context)) }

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
                    Text(
                        "自动恢复未完成任务",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        "进程被系统结束后，下次启动重新接上刷课；默认开启，可随时关闭",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = autoResume,
                    onCheckedChange = { checked ->
                        autoResume = checked
                        settings.autoResumeEnabled = checked
                    },
                )
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "允许后台运行",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        "去系统设置关闭对本应用的电池优化；省电策略或厂商清理仍可能结束后台任务",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(
                    onClick = {
                        val opened = openBatterySettings(context)
                        batteryHint = batteryStatusText(context)
                        Toast.makeText(context, batteryHint, Toast.LENGTH_LONG).show()
                    },
                ) {
                    Text("去设置")
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                "电池优化：$batteryHint",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

private const val TAG = "BrushBackground"
private const val MANUAL_PATH = "系统设置 → 应用 → 管院通 → 电池 → 不限制"
internal const val BATTERY_SETTINGS_MANUAL_HINT = "请手动打开：$MANUAL_PATH"
internal const val BATTERY_SETTINGS_FALLBACK_HINT = "如页面没有入口，请手动设置：$MANUAL_PATH"

/** 只读展示电池优化状态；读不到时不做「已允许」的保证。 */
internal fun batteryStatusText(context: Context): String = try {
    val manager = context.getSystemService(PowerManager::class.java)
    when {
        manager == null -> "当前状态未知"
        manager.isIgnoringBatteryOptimizations(context.packageName) -> "已允许不受限制"
        else -> "未允许，可能影响后台刷课"
    }
} catch (e: RuntimeException) {
    Log.w(TAG, "read battery optimization state failed: ${e.javaClass.simpleName}")
    "当前状态未知"
}

/**
 * 按白名单申请 → 应用详情 → 系统设置依次尝试。厂商可能静默拒绝 action，
 * 所以先检查可解析的 Activity，再实际启动；两者都失败才试下一级。
 */
internal fun openBatterySettings(context: Context): Boolean {
    val packageUri = Uri.parse("package:${context.packageName}")
    val intents = listOf(
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri),
        Intent(Settings.ACTION_SETTINGS),
    )
    intents.forEachIndexed { index, intent ->
        if (launchIfResolvable(context, intent)) {
            Log.i(TAG, "battery settings opened by level=$index")
            Toast.makeText(
                context,
                if (index == 0) "请选择「不限制」或「允许」" else BATTERY_SETTINGS_FALLBACK_HINT,
                Toast.LENGTH_LONG,
            ).show()
            return true
        }
    }
    Log.w(TAG, "no battery settings activity available")
    Toast.makeText(context, "无法打开系统设置，$BATTERY_SETTINGS_MANUAL_HINT", Toast.LENGTH_LONG).show()
    return false
}

private fun launchIfResolvable(context: Context, intent: Intent): Boolean {
    try {
        if (context.packageManager.resolveActivity(intent, 0) == null) {
            Log.i(TAG, "battery settings level unresolved: ${intent.action}")
            return false
        }
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    } catch (e: ActivityNotFoundException) {
        Log.i(TAG, "battery settings level unavailable: ${intent.action}")
        return false
    } catch (e: SecurityException) {
        Log.w(TAG, "battery settings level denied: ${intent.action}")
        return false
    } catch (e: RuntimeException) {
        Log.w(TAG, "battery settings level failed: ${intent.action}, ${e.javaClass.simpleName}")
        return false
    }
}
