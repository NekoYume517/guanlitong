package com.sdmu.guanlitong.ui.plugin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.plugin.MarketRelease
import com.sdmu.guanlitong.data.plugin.PluginMarketApi
import com.sdmu.guanlitong.plugin.PluginInstaller
import com.sdmu.guanlitong.plugin.PluginPreview
import com.sdmu.guanlitong.plugin.PluginRegistry
import com.sdmu.guanlitong.plugin.PluginSourceStore
import com.sdmu.guanlitong.ui.components.MarkdownText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 已安装插件详情：名称/版本/来源 + README（Markdown）。
 *
 * README 优先读插件目录里的 `README.md`；没有则按来源仓库拉 GitHub README。
 * 有来源仓库时提供「从来源更新」，复用 Release 安装流程。
 * 独立 Activity，返回由系统栈负责（nav.back() 即 finish）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginDetailScreen(
    pluginId: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var readme by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var previewError by remember { mutableStateOf<String?>(null) }
    var confirmPreview by remember { mutableStateOf<PluginPreview?>(null) }
    var release by remember { mutableStateOf<MarketRelease?>(null) }
    val plugin = remember(pluginId) { PluginRegistry.plugin(pluginId) }
    val source = remember(pluginId) { PluginSourceStore.get(context, pluginId) }

    LaunchedEffect(pluginId) {
        loading = true
        val dir = plugin?.dir
        val local = withContext(Dispatchers.IO) {
            if (dir != null) {
                val file = File(dir, "README.md")
                if (file.isFile) runCatching { file.readText() }.getOrNull() else null
            } else {
                null
            }
        }
        readme = local ?: source?.let { src ->
            withContext(Dispatchers.IO) {
                runCatching { PluginMarketApi.readme(src.owner, src.repo) }.getOrNull()
            }
        }
        loading = false
    }

    fun startUpdate() {
        val src = source ?: return
        scope.launch {
            busy = true
            message = null
            previewError = null
            try {
                val rel = withContext(Dispatchers.IO) { PluginMarketApi.latestRelease(src.owner, src.repo) }
                release = rel
                val preview = withContext(Dispatchers.IO) { prepareReleasePreview(context, rel) }
                if (preview.ok) {
                    confirmPreview = preview
                } else {
                    previewError = preview.error ?: "插件包无效"
                    PluginInstaller.discardPreview(preview)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                previewError = e.message ?: "检查更新失败，稍后再试"
            } finally {
                busy = false
            }
        }
    }

    fun install(confirmed: PluginPreview) {
        val src = source ?: return
        val rel = release ?: return
        confirmPreview = null
        scope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) { PluginInstaller.installPreview(context, confirmed) }
            val manifest = confirmed.manifest
            if (result.success && manifest != null) {
                recordReleaseSource(context, manifest.id, src.owner, src.repo, rel)
            }
            busy = false
            message = result.message
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(plugin?.manifest?.name ?: "插件详情") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
        bottomBar = {
            if (source != null) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(bottom = 8.dp))
                        Button(
                            onClick = { startUpdate() },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("从来源更新")
                        }
                    }
                }
            }
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
        ) {
            if (plugin == null) {
                Text(
                    "插件不存在或已被删除",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                return@Column
            }
            Text(
                plugin.manifest.name,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                buildString {
                    append(plugin.manifest.id)
                    if (plugin.manifest.version > 0) append(" · v${plugin.manifest.version}")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            source?.let { src ->
                Spacer(Modifier.height(4.dp))
                Text(
                    buildString {
                        append("来源：${src.fullName}")
                        if (src.tag.isNotBlank()) append(" · ${src.tag}")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(16.dp))

            previewError?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(10.dp))
            }
            message?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.height(10.dp))
            }

            when {
                loading -> CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                readme.isNullOrBlank() -> Text(
                    "这个插件没有提供说明",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                else -> MarkdownText(readme.orEmpty())
            }
        }
    }

    confirmPreview?.let { preview ->
        PluginInstallConfirmDialog(
            preview = preview,
            confirmLabel = "更新",
            onConfirm = { install(preview) },
            onDismiss = {
                PluginInstaller.discardPreview(preview)
                confirmPreview = null
            },
        )
    }
}
