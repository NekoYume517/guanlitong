package com.sdmu.guanlitong.ui.plugin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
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

/**
 * 市场仓库详情：README（Markdown）+ 底部全宽安装按钮。
 *
 * 安装流程：下载 latest release 的 .gyt → 预览 → 确认 → 落盘 → 记录来源仓库。
 * 独立 Activity，返回由系统栈负责（nav.back() 即 finish）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginMarketDetailScreen(
    owner: String,
    repo: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var readme by remember { mutableStateOf<String?>(null) }
    var release by remember { mutableStateOf<MarketRelease?>(null) }
    var releaseError by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var confirmPreview by remember { mutableStateOf<PluginPreview?>(null) }
    // 安装、下载的结果是一次性提示，走底部提示条。
    val feedback = rememberTransientFeedbackState()
    val snackbar = rememberFeedbackSnackbarHostState()
    feedback.connectSnackbar(snackbar)
    // 这个仓库若已装成插件，记录其版本与安装时的 tag，用来决定按钮是「安装/更新/已安装」。
    var installedId by remember { mutableStateOf<String?>(null) }
    var installedVersion by remember { mutableStateOf(0) }
    var installedTag by remember { mutableStateOf("") }

    LaunchedEffect(owner, repo) {
        loading = true
        val rel = withContext(Dispatchers.IO) { runCatching { PluginMarketApi.latestRelease(owner, repo) } }
        release = rel.getOrNull()
        releaseError = rel.exceptionOrNull()?.message
        readme = withContext(Dispatchers.IO) { runCatching { PluginMarketApi.readme(owner, repo) }.getOrNull() }
        val id = PluginSourceStore.findPluginId(context, owner, repo)
        installedId = id
        installedVersion = id?.let { PluginRegistry.plugin(it)?.manifest?.version } ?: 0
        installedTag = id?.let { PluginSourceStore.get(context, it)?.tag }.orEmpty()
        loading = false
    }

    fun startInstall() {
        val target = release ?: return
        scope.launch {
            busy = true
            try {
                val preview = withContext(Dispatchers.IO) { prepareReleasePreview(context, target) }
                if (preview.ok) {
                    confirmPreview = preview
                } else {
                    feedback.show(preview.error ?: "插件包无效", actionLabel = "重试") { startInstall() }
                    PluginInstaller.discardPreview(preview)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                feedback.show(e.message ?: "下载失败，稍后再试", actionLabel = "重试") { startInstall() }
            } finally {
                busy = false
            }
        }
    }

    fun install(confirmed: PluginPreview) {
        val target = release ?: return
        confirmPreview = null
        scope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) { PluginInstaller.installPreview(context, confirmed) }
            val manifest = confirmed.manifest
            if (result.success && manifest != null) {
                recordReleaseSource(context, manifest.id, owner, repo, target)
                installedId = manifest.id
                installedVersion = manifest.version
                installedTag = target.tag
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
                title = { Text("$owner/$repo") },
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
            Surface(color = MaterialTheme.colorScheme.surface) {
                val currentRelease = release
                val hasUpdate = installedId != null && currentRelease != null &&
                    currentRelease.tag.isNotBlank() && currentRelease.tag != installedTag
                val upToDate = installedId != null && !hasUpdate
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    if (busy) WavyLoading(Modifier.fillMaxWidth().padding(bottom = 8.dp))
                    Button(
                        onClick = { startInstall() },
                        enabled = !busy && currentRelease != null && !upToDate,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            when {
                                currentRelease == null -> "没有可安装的插件包"
                                upToDate -> if (installedVersion > 0) "已安装 v$installedVersion" else "已安装"
                                hasUpdate -> "更新到 ${currentRelease.tag}"
                                else -> "安装"
                            }
                        )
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
            release?.let { rel ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "最新版本 ${rel.tag.ifBlank { "—" }}",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    if (rel.sizeBytes > 0) {
                        Text(
                            " · ${formatPluginSize(rel.sizeBytes)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
            releaseError?.takeIf { release == null }?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(Modifier.height(12.dp))
            }
            when {
                loading -> CenteredLoading(Modifier.fillMaxWidth().padding(vertical = 24.dp))
                readme.isNullOrBlank() -> Text(
                    "这个仓库没有提供 README",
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
            onConfirm = { install(preview) },
            onDismiss = {
                PluginInstaller.discardPreview(preview)
                confirmPreview = null
            },
        )
    }
}
