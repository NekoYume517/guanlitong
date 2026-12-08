package com.sdmu.guanlitong.ui.plugin

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.plugin.PluginMarketApi
import com.sdmu.guanlitong.plugin.PluginIcons
import com.sdmu.guanlitong.plugin.PluginInstaller
import com.sdmu.guanlitong.plugin.PluginRegistry
import com.sdmu.guanlitong.plugin.PluginRow
import com.sdmu.guanlitong.plugin.PluginSource
import com.sdmu.guanlitong.plugin.PluginSourceStore
import com.sdmu.guanlitong.ui.components.WavyLoading
import com.sdmu.guanlitong.ui.components.TransientFeedbackState
import com.sdmu.guanlitong.ui.components.connectSnackbar
import com.sdmu.guanlitong.ui.components.rememberFeedbackSnackbarHostState
import com.sdmu.guanlitong.ui.components.rememberTransientFeedbackState
import androidx.compose.material3.SnackbarHost
import com.sdmu.guanlitong.ui.components.rememberRemoteIcon
import com.sdmu.guanlitong.ui.navigation.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 插件管理页（PageActivity 路由 `plugin_manager`，独立 Activity，系统返回）。
 *
 * 只管理 .gyt 安装/卸载与列表；不实现页内返回。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PluginManagerScreen(onBack: () -> Unit, onOpen: (String) -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf(PluginInstaller.list(context)) }
    var busy by remember { mutableStateOf(false) }
    // 安装、更新、启停、卸载的结果是一次性提示，走底部提示条。
    val feedback = rememberTransientFeedbackState()
    var confirmUninstall by remember { mutableStateOf<PluginRow?>(null) }
    // 插件 id -> 可用的新 Release tag（仅对来自 GitHub 的插件检测）。
    var updates by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var updatingId by remember { mutableStateOf<String?>(null) }

    fun refresh() {
        rows = PluginInstaller.list(context)
    }

    // 安装的是 GitHub 市场插件时，去各来源仓库比对最新 Release tag。
    LaunchedEffect(rows) {
        val candidates = rows.filter { it.valid && it.repoFullName != null }
        updates = if (candidates.isEmpty()) {
            emptyMap()
        } else {
            withContext(Dispatchers.IO) {
                buildMap {
                    candidates.forEach { row ->
                        val src = PluginSourceStore.get(context, row.id) ?: return@forEach
                        val tag = runCatching { PluginMarketApi.latestRelease(src.owner, src.repo) }
                            .getOrNull()?.tag.orEmpty()
                        if (tag.isNotBlank() && tag != src.tag) put(row.id, tag)
                    }
                }
            }
        }
    }

    fun updatePlugin(row: PluginRow) {
        val src = PluginSourceStore.get(context, row.id) ?: return
        scope.launch {
            busy = true
            updatingId = row.id
            try {
                val rel = withContext(Dispatchers.IO) { PluginMarketApi.latestRelease(src.owner, src.repo) }
                val preview = withContext(Dispatchers.IO) { prepareReleasePreview(context, rel) }
                if (!preview.ok) {
                    feedback.show(preview.error ?: "插件包无效")
                    PluginInstaller.discardPreview(preview)
                } else {
                    val result = withContext(Dispatchers.IO) { PluginInstaller.installPreview(context, preview) }
                    val manifest = preview.manifest
                    if (result.success && manifest != null) {
                        recordReleaseSource(context, manifest.id, src.owner, src.repo, rel)
                    }
                    feedback.show(result.message)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                feedback.show(e.message ?: "更新失败，稍后再试")
            } finally {
                busy = false
                updatingId = null
                refresh()
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            val result = withContext(Dispatchers.IO) { PluginInstaller.install(context, uri) }
            busy = false
            feedback.show(result.message)
            refresh()
        }
    }

    // 大标题在插件列表滚动时收进标准标题栏。
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val snackbar = rememberFeedbackSnackbarHostState()
    feedback.connectSnackbar(snackbar)
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("插件管理") },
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
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (busy) WavyLoading(Modifier.fillMaxWidth())

            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text(
                        "插件包为 .gyt（zip）。安装后入口会出现在功能页/概览；升级需要重启应用生效。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                picker.launch(
                                    arrayOf(
                                        "application/zip",
                                        "application/octet-stream",
                                        "application/x-gyt",
                                        "application/gyt",
                                        "*/*",
                                    )
                                )
                            },
                            enabled = !busy,
                            modifier = Modifier.weight(1.3f),
                        ) {
                            Icon(Icons.Outlined.Add, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("添加插件")
                        }
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(
                                            Intent.ACTION_VIEW,
                                            Uri.parse(
                                                "https://github.com/NekoYume517/guanlitong/blob/main/docs/plugin-ecosystem.md"
                                            ),
                                        )
                                    )
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            Text("阅读开发文档", maxLines = 1, softWrap = false)
                        }
                    }
                }
                item {
                    OutlinedButton(
                        onClick = { onOpen(Routes.pluginMarket()) },
                        enabled = !busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("插件市场")
                    }
                }
                if (rows.isEmpty()) {
                    item {
                        Text(
                            "还没有安装插件",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(rows, key = { it.id }) { row ->
                    PluginRowCard(
                        row = row,
                        origin = when {
                            row.source == PluginSource.COMPILED -> "内置示例"
                            row.repoFullName != null -> "来自 GitHub · ${row.repoFullName}"
                            else -> "手动安装"
                        },
                        updateTag = updates[row.id],
                        updating = busy && updatingId == row.id,
                        onClick = { onOpen(Routes.pluginDetail(row.id)) },
                        onUpdate = { updatePlugin(row) },
                        onUninstall = { confirmUninstall = row },
                        onToggle = { enabled ->
                            scope.launch {
                                busy = true
                                val ok = withContext(Dispatchers.IO) {
                                    PluginRegistry.setEnabled(context, row.id, enabled)
                                }
                                busy = false
                                feedback.show(
                                    when {
                                        !ok -> "操作失败：插件不存在或校验未通过"
                                        enabled -> "已启用「${row.name}」；若刚更新过插件，重启应用后生效"
                                        else -> "已停用「${row.name}」"
                                    },
                                )
                                refresh()
                            }
                        },
                    )
                }
            }
        }
    }

    confirmUninstall?.let { row ->
        AlertDialog(
            onDismissRequest = { confirmUninstall = null },
            title = { Text("卸载「${row.name}」？") },
            text = { Text("会删除插件目录并移除入口，已打开的插件页需要重新进入。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmUninstall = null
                        scope.launch {
                            busy = true
                            val removed = withContext(Dispatchers.IO) {
                                PluginInstaller.uninstall(context, row.id)
                            }
                            busy = false
                            feedback.show(if (removed) "已卸载「${row.name}」" else "卸载失败")
                            refresh()
                        }
                    },
                ) { Text("卸载") }
            },
            dismissButton = {
                TextButton(onClick = { confirmUninstall = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun PluginRowCard(
    row: PluginRow,
    origin: String,
    updateTag: String?,
    updating: Boolean,
    onClick: () -> Unit,
    onUpdate: () -> Unit,
    onUninstall: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PluginThumb(row.iconUrl, row.iconKey)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    row.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    buildString {
                        append(row.id)
                        if (row.version > 0) append(" · v${row.version}")
                        append(" · ${formatSize(row.sizeBytes)}")
                        append(" · ").append(origin)
                        if (updateTag != null) append(" · 可更新 $updateTag")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (!row.valid) {
                    Text(
                        row.reason ?: "校验失败",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                if (row.valid) {
                    Switch(checked = row.enabled, onCheckedChange = onToggle)
                }
                if (updateTag != null) {
                    TextButton(onClick = onUpdate, enabled = !updating) {
                        Text(if (updating) "更新中…" else "更新")
                    }
                }
                if (row.source != PluginSource.COMPILED) {
                    TextButton(onClick = onUninstall) { Text("卸载") }
                }
            }
        }
    }
}

@Composable
private fun PluginThumb(iconUrl: String, iconKey: String) {
    val bitmap = rememberRemoteIcon(iconUrl)
    val fallback = remember(iconKey) { PluginIcons.resolve(iconKey) }
    Box(
        modifier = Modifier.size(40.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = null,
                modifier = Modifier.size(40.dp),
            )
        } else {
            Icon(
                fallback,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format("%.1f KB", bytes / 1024.0)
    else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
}
