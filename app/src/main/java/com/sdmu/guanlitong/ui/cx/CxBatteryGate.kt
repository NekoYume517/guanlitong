package com.sdmu.guanlitong.ui.cx

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * 刷课启动前的电池优化硬检查：未加入白名单时阻塞一次，给「去设置允许后台运行」；
 * 用户可以选择「仍然继续」，但会看到息屏可能中断的说明。已在白名单则直接放行。
 */
@Stable
class CxBatteryGate(
    private val isIgnored: () -> Boolean,
    private val openSettings: () -> Unit,
) {

    internal var pending by mutableStateOf<(() -> Unit)?>(null)
        private set

    /** 白名单内直接执行；否则挂起动作，等弹窗里的选择。 */
    fun require(onProceed: () -> Unit) {
        if (isIgnored()) onProceed() else pending = onProceed
    }

    internal fun clear() {
        pending = null
    }

    internal fun skipAndProceed() {
        val action = pending ?: return
        pending = null
        action()
    }

    internal fun openSettingsThenClear() {
        pending = null
        openSettings()
    }
}

@Composable
fun rememberCxBatteryGate(): CxBatteryGate {
    val context = LocalContext.current
    return remember(context) {
        CxBatteryGate(
            isIgnored = { isBatteryOptimizationIgnored(context) },
            openSettings = { openBatteryOptimizationRequest(context) },
        )
    }
}

@Composable
fun CxBatteryGateDialog(gate: CxBatteryGate) {
    if (gate.pending == null) return
    AlertDialog(
        onDismissRequest = { gate.clear() },
        title = { Text("建议允许后台运行") },
        text = {
            Text(
                "还没有把管院通加入电池优化白名单。息屏或系统空闲时，刷课可能被暂停或结束；" +
                    "允许后更稳，但仍不保证所有机型都不被清理。",
            )
        },
        confirmButton = {
            TextButton(onClick = { gate.openSettingsThenClear() }) {
                Text("去设置允许后台运行")
            }
        },
        dismissButton = {
            TextButton(onClick = { gate.skipAndProceed() }) { Text("仍然继续") }
        },
    )
}
