package com.sdmu.guanlitong.plugin

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 概览插件小组件的宿主渲染：首次组合时懒加载插件模块，再调用插件提供的 Compose 内容。
 *
 * 注册阶段不加载 dex，所以入口能立即出现；真正渲染时才付出加载成本。
 * 桌面小组件不经过这里，只使用 manifest 里的标题/副标题由宿主通用 RemoteViews 渲染。
 */
@Composable
fun PluginWidgetHost(pluginId: String, widgetKey: String, context: PluginWidgetContext) {
    val appContext = LocalContext.current.applicationContext
    if (!PluginRegistry.isEnabled(appContext, pluginId)) {
        PluginWidgetPlaceholder()
        return
    }
    val version = PluginRegistry.plugin(pluginId)?.manifest?.version ?: 0
    var module by remember(pluginId, version) { mutableStateOf<PluginModule?>(null) }

    LaunchedEffect(pluginId, version) {
        module = withContext(Dispatchers.IO) {
            val plugin = PluginRegistry.plugin(pluginId) ?: return@withContext null
            runCatching { PluginLoader.load(appContext, plugin) }.getOrNull()
        }
    }

    val content = runCatching {
        module?.widgets()?.firstOrNull { it.key == widgetKey }?.content
    }.getOrNull()
    if (content != null) {
        content(context)
    } else {
        PluginWidgetPlaceholder()
    }
}

@Composable
private fun PluginWidgetPlaceholder() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(4.dp),
    ) {
        Text("插件小组件", style = MaterialTheme.typography.titleSmall)
        Text(
            "正在加载或插件未提供内容",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
