package com.sdmu.guanlitong.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.plugin.PluginNavigator
import com.sdmu.guanlitong.plugin.PluginRegistry

/** 各服务共用初始未登录门；会话失效只追加必要说明，不改固定动作。 */
@Composable
fun LoginRequired(
    onLogin: () -> Unit,
    modifier: Modifier = Modifier,
    supportingText: String? = null,
    /** 传服务 id 时，额外展示该服务下的插件账号页入口。 */
    serviceId: String? = null,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("未登录", style = MaterialTheme.typography.titleMedium)
        if (!supportingText.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                supportingText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = onLogin) { Text("去登录") }
        if (!serviceId.isNullOrBlank()) {
            PluginAccountHints(serviceId)
        }
    }
}

/** 登录提示里的插件账号入口：只展示与该服务关联、且页面存在的账号页。 */
@Composable
private fun PluginAccountHints(serviceId: String) {
    val context = LocalContext.current
    val revision by PluginRegistry.revision.collectAsState()
    val accounts = remember(revision, serviceId) {
        PluginRegistry.all()
            .filter { plugin -> PluginRegistry.isEnabled(context, plugin.manifest.id) }
            .flatMap { plugin ->
                plugin.manifest.accounts
                    .filter {
                        it.serviceId == serviceId &&
                            PluginRegistry.pageDecl(plugin.manifest.id, it.pageId) != null
                    }
                    .map { plugin.manifest.id to it }
            }
    }
    if (accounts.isEmpty()) return

    Spacer(Modifier.height(12.dp))
    Text(
        "插件账号",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    accounts.forEach { (pluginId, account) ->
        TextButton(
            onClick = { PluginNavigator.open(context, pluginId, account.pageId) },
        ) {
            Text(account.title)
        }
    }
}
