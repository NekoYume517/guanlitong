package com.sdmu.example

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.plugin.PluginAccountDecl
import com.sdmu.guanlitong.plugin.PluginEntryDecl
import com.sdmu.guanlitong.plugin.PluginManifest
import com.sdmu.guanlitong.plugin.PluginModule
import com.sdmu.guanlitong.plugin.PluginPage
import com.sdmu.guanlitong.plugin.PluginPageContext
import com.sdmu.guanlitong.plugin.PluginPageDecl
import com.sdmu.guanlitong.plugin.PluginPageType
import com.sdmu.guanlitong.plugin.PluginWidget
import com.sdmu.guanlitong.plugin.PluginWidgetContext
import com.sdmu.guanlitong.plugin.PluginWidgetDecl

/**
 * 仓库内编译期示例插件（P1）：验证“原生 Compose 页 + 网页页 + 独立 Activity”契约。
 *
 * 它不经过 DexClassLoader，直接由宿主 PluginBootstrap 注册；
 * 动态插件只要实现同一个 [PluginModule]，走 zip + dex 即可复用同一套宿主逻辑。
 */
class ExamplePluginModule : PluginModule {

    override fun manifest(): PluginManifest = PluginManifest(
        id = PLUGIN_ID,
        name = "示例插件",
        version = 1,
        apiVersion = com.sdmu.guanlitong.plugin.PLUGIN_API_VERSION,
        // 匹配宿主 App 版本（BuildConfig.VERSION_NAME），不是 plugin-api 版本。
        hostVersionConstraints = listOf("1-2"),
        pages = listOf(
            PluginPageDecl("main", "示例插件", PluginPageType.NATIVE),
            PluginPageDecl("detail", "详情", PluginPageType.NATIVE),
            PluginPageDecl("account", "示例账号", PluginPageType.NATIVE),
            PluginPageDecl("web", "网页示例", PluginPageType.WEB, webEntry = "index.html"),
        ),
        widgets = listOf(
            PluginWidgetDecl(
                key = "status",
                title = "示例小组件",
                subtitle = "插件提供的概览卡片",
                desktopEnabled = true,
                defaultSize = "large",
                preferredSize = "large",
                spanX = 2,
                spanY = 2,
                slot = 0,
                order = 0,
                autoAdd = true,
                pageId = "main",
                desktopTitle = "示例小组件",
                desktopSubtitle = "桌面副标题",
                desktopText = "插件提供的桌面文案",
                desktopAccent = "#2CB5A0",
            ),
        ),
        accounts = listOf(
            PluginAccountDecl(
                id = "example.account",
                title = "示例账号",
                subtitle = "插件账号页 · 独立 Activity",
                serviceId = PLUGIN_ID,
                pageId = "account",
            ),
        ),
        entries = listOf(
            PluginEntryDecl(
                id = "example.main",
                pageId = "main",
                title = "示例插件",
                subtitle = "原生 Compose · 独立 Activity",
                serviceId = PLUGIN_ID,
                icon = "extension",
            ),
            PluginEntryDecl(
                id = "example.web",
                pageId = "web",
                title = "网页示例",
                subtitle = "WebView · JS Bridge",
                serviceId = PLUGIN_ID,
                icon = "web",
            ),
        ),
    )

    override fun pages(): List<PluginPage> = listOf(
        PluginPage("main", "示例插件", content = { ctx -> MainPage(ctx) }),
        PluginPage("detail", "详情", content = { ctx -> DetailPage(ctx) }),
        PluginPage("account", "示例账号", content = { ctx -> AccountPage(ctx) }),
        PluginPage("web", "网页示例", type = PluginPageType.WEB, webEntry = "index.html"),
    )

    override fun widgets(): List<PluginWidget> = listOf(
        PluginWidget(
            key = "status",
            title = "示例小组件",
            subtitle = "插件提供的概览卡片",
            desktopEnabled = true,
            defaultSize = "large",
            preferredSize = "large",
            spanX = 2,
            spanY = 2,
            slot = 0,
            order = 0,
            autoAdd = true,
            pageId = "main",
            desktopTitle = "示例小组件",
            desktopSubtitle = "桌面副标题",
            desktopText = "插件提供的桌面文案",
            desktopAccent = "#2CB5A0",
            content = { ctx -> ExampleWidget(ctx) },
        ),
    )

    companion object {
        const val PLUGIN_ID = "example-plugin"
    }
}

@Composable
private fun MainPage(ctx: PluginPageContext) {
    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("原生 Compose 插件页", style = MaterialTheme.typography.headlineSmall)
        Text(
            "这一页由插件代码绘制，宿主提供 Material 3 主题。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        Button(onClick = { ctx.openPage("detail") }) {
            Text("打开详情页（新 Activity）")
        }
        Button(onClick = { ctx.openPage("web") }) {
            Text("打开网页示例")
        }
        OutlinedButton(onClick = { ctx.close() }) {
            Text("关闭")
        }
    }
}

@Composable
private fun AccountPage(ctx: PluginPageContext) {
    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("示例账号页", style = MaterialTheme.typography.headlineSmall)
        Text(
            "从「我的 → 账号管理 → 插件账号」进入的独立 Activity。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = { ctx.openPage("detail") }) {
            Text("打开详情页")
        }
        OutlinedButton(onClick = { ctx.close() }) {
            Text("返回")
        }
    }
}

@Composable
private fun ExampleWidget(ctx: PluginWidgetContext) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("示例小组件", style = MaterialTheme.typography.titleSmall)
        Text(
            "尺寸：${ctx.size}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = { ctx.openPage("main") }) {
            Text("打开插件主页")
        }
    }
}

@Composable
private fun DetailPage(ctx: PluginPageContext) {
    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("详情页", style = MaterialTheme.typography.headlineSmall)
        Text(
            "这是另一个独立 Activity。按系统返回或下面的按钮都会逐层退回上一页。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = { ctx.close() }) {
            Text("返回")
        }
    }
}
