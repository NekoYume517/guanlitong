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
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.plugin.MarketRelease
import com.sdmu.guanlitong.data.plugin.PluginMarketApi
import com.sdmu.guanlitong.plugin.PluginInstaller
import com.sdmu.guanlitong.plugin.PluginPreview
import com.sdmu.guanlitong.plugin.PluginRegistry
import com.sdmu.guanlitong.plugin.PluginSourceStore
import com.sdmu.guanlitong.ui.components.CenteredLoading
import com.sdmu.guanlitong.ui.components.MarkdownText
import com.sdmu.guanlitong.ui.components.WavyLoading
import com.sdmu.guanlitong.ui.components.TransientFeedbackState
import com.sdmu.guanlitong.ui.components.connectSnackbar
import com.sdmu.guanlitong.ui.components.rememberFeedbackSnackbarHostState
import com.sdmu.guanlitong.ui.components.rememberTransientFeedbackState
import androidx.compose.material3.SnackbarHost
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
    // 安装、检查更新的结果是一次性提示，走底部提示条；下面的局部函数要用，先声明。
    val feedback = rememberTransientFeedbackState()
    val snackbar = rememberFeedbackSnackbarHostState()
    feedback.connectSnackbar(snackbar)
    var busy by remember { mutableStateOf(false) }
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
            try {
                val rel = withContext(Dispatchers.IO) { PluginMarketApi.latestRelease(src.owner, src.repo) }
                release = rel
                val preview = withContext(Dispatchers.IO) { prepareReleasePreview(context, rel) }
                if (preview.ok) {
                    confirmPreview = preview
                } else {
                    feedback.show(preview.error ?: "插件包无效", actionLabel = "重试") { startUpdate() }
                    PluginInstaller.discardPreview(preview)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                feedback.show(e.message ?: "检查更新失败，稍后再试", actionLabel = "重试") { startUpdate() }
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
            feedback.show(result.message)
        }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text(plugin?.manifest?.name ?: "插件详情") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
        bottomBar = {
            if (source != null) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        if (busy) WavyLoading(Modifier.fillMaxWidth().padding(bottom = 8.dp))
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
                .padding(16.dp),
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
            Spacer(Modifier.height(8.dp))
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

            when {
                loading -> CenteredLoading(Modifier.fillMaxWidth().padding(vertical = 24.dp))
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
