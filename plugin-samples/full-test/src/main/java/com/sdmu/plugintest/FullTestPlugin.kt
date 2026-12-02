package com.sdmu.plugintest

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.plugin.PLUGIN_API_VERSION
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
 * 全量 .gyt 测试插件：不参与宿主编译，只通过插件管理页安装。
 *
 * 覆盖：多原生页、WebView 页、多个功能入口、两个概览小组件（不同位置/尺寸）、
 * 桌面小组件声明、插件账号页、hostVersionConstraints、sha256。
 */
class FullTestPlugin : PluginModule {

    override fun manifest(): PluginManifest = PluginManifest(
        id = PLUGIN_ID,
        name = "全量测试插件",
        version = 1,
        apiVersion = PLUGIN_API_VERSION,
        composeVersion = "2026.11.01",
        entryClass = "com.sdmu.plugintest.FullTestPlugin",
        hostVersionConstraints = listOf("1-2", "regex:^1\\.[0-9.]+$"),
        pages = listOf(
            PluginPageDecl("home", "全量测试", PluginPageType.NATIVE),
            PluginPageDecl("detail", "测试详情", PluginPageType.NATIVE),
            PluginPageDecl("account", "测试账号", PluginPageType.NATIVE),
            PluginPageDecl("web", "网页测试", PluginPageType.WEB, webEntry = "index.html"),
        ),
        entries = listOf(
            PluginEntryDecl(
                id = "fulltest.home",
                pageId = "home",
                title = "全量测试插件",
                subtitle = "原生 Compose · 多页面",
                serviceId = PLUGIN_ID,
                icon = "extension",
            ),
            PluginEntryDecl(
                id = "fulltest.web",
                pageId = "web",
                title = "网页测试页",
                subtitle = "JS Bridge · CORS",
                serviceId = PLUGIN_ID,
                icon = "web",
            ),
            PluginEntryDecl(
                id = "fulltest.detail",
                pageId = "detail",
                title = "测试详情",
                subtitle = "独立 Activity · 系统返回",
                serviceId = PLUGIN_ID,
                icon = "book",
            ),
        ),
        widgets = listOf(
            PluginWidgetDecl(
                key = "main",
                title = "全量小组件",
                subtitle = "双列双行 · 自定义位置",
                desktopEnabled = true,
                defaultSize = "large",
                preferredSize = "large",
                spanX = 2,
                spanY = 2,
                slot = 0,
                order = 0,
                autoAdd = true,
                pageId = "home",
                desktopTitle = "全量桌面卡",
                desktopSubtitle = "插件桌面副标题",
                desktopText = "插件桌面正文",
                desktopAccent = "#E0457B",
            ),
            PluginWidgetDecl(
                key = "compact",
                title = "紧凑小组件",
                subtitle = "半宽单列",
                desktopEnabled = false,
                defaultSize = "small",
                preferredSize = "small",
                spanX = 1,
                spanY = 1,
                order = 1,
                autoAdd = true,
                pageId = "detail",
            ),
        ),
        accounts = listOf(
            PluginAccountDecl(
                id = "fulltest.account",
                title = "全量测试账号",
                subtitle = "插件账号页 · 独立 Activity",
                serviceId = PLUGIN_ID,
                pageId = "account",
            ),
        ),
    )

    override fun pages(): List<PluginPage> = listOf(
        PluginPage("home", "全量测试", content = { HomePage(it) }),
        PluginPage("detail", "测试详情", content = { DetailPage(it) }),
        PluginPage("account", "测试账号", content = { AccountPage(it) }),
        PluginPage("web", "网页测试", type = PluginPageType.WEB, webEntry = "index.html"),
    )

    override fun widgets(): List<PluginWidget> = listOf(
        PluginWidget(
            key = "main",
            title = "全量小组件",
            subtitle = "双列双行 · 自定义位置",
            desktopEnabled = true,
            defaultSize = "large",
            preferredSize = "large",
            spanX = 2,
            spanY = 2,
            slot = 0,
            order = 0,
            autoAdd = true,
            pageId = "home",
            desktopTitle = "全量桌面卡",
            desktopSubtitle = "插件桌面副标题",
            desktopText = "插件桌面正文",
            desktopAccent = "#E0457B",
            content = { MainWidget(it) },
        ),
        PluginWidget(
            key = "compact",
            title = "紧凑小组件",
            subtitle = "半宽单列",
            defaultSize = "small",
            preferredSize = "small",
            spanX = 1,
            spanY = 1,
            order = 1,
            autoAdd = true,
            pageId = "detail",
            content = { CompactWidget(it) },
        ),
    )

    companion object {
        const val PLUGIN_ID = "full-test"
    }
}

@Composable
private fun HomePage(ctx: PluginPageContext) {
    var stored by remember { mutableStateOf(ctx.storageGet("demo").orEmpty()) }
    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("全量测试插件", style = MaterialTheme.typography.headlineSmall)
        Text(
            "原生 Compose · 每个页面都是独立 Activity · 系统返回逐层退",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = { ctx.openPage("detail") }) { Text("打开详情页") }
        Button(onClick = { ctx.openPage("web") }) { Text("打开 WebView 页") }
        Button(onClick = { ctx.openPage("account") }) { Text("打开账号页") }
        OutlinedButton(onClick = { ctx.toast("来自全量插件的 toast") }) { Text("Toast") }
        OutlinedButton(
            onClick = {
                ctx.storagePut("demo", "saved-${System.currentTimeMillis()}")
                stored = ctx.storageGet("demo").orEmpty()
            },
        ) { Text("写入并读取插件存储") }
        if (stored.isNotBlank()) {
            Text("storage: $stored", style = MaterialTheme.typography.bodySmall)
        }
        OutlinedButton(onClick = { ctx.close() }) { Text("关闭") }
    }
}

@Composable
private fun DetailPage(ctx: PluginPageContext) {
    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("测试详情页", style = MaterialTheme.typography.headlineSmall)
        Text(
            "按系统返回或下面的按钮逐层退回。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = { ctx.openPage("home") }) { Text("回到首页") }
        OutlinedButton(onClick = { ctx.close() }) { Text("返回") }
    }
}

@Composable
private fun AccountPage(ctx: PluginPageContext) {
    Column(
        modifier = Modifier.fillMaxSize().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text("测试账号页", style = MaterialTheme.typography.headlineSmall)
        Text(
            "从「我的 → 账号管理 → 插件账号」进入的独立 Activity。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = { ctx.openPage("detail") }) { Text("打开详情页") }
        OutlinedButton(onClick = { ctx.close() }) { Text("返回") }
    }
}

@Composable
private fun MainWidget(ctx: PluginWidgetContext) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("全量小组件", style = MaterialTheme.typography.titleMedium)
        Text(
            "双列双行 · size=${ctx.size}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = { ctx.openPage("home") }) { Text("打开全量插件") }
    }
}

@Composable
private fun CompactWidget(ctx: PluginWidgetContext) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text("紧凑小组件", style = MaterialTheme.typography.titleSmall)
        Text(
            "半宽单列 · size=${ctx.size}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = { ctx.openPage("detail") }) { Text("查看详情") }
    }
}
