package com.sdmu.guanlitong.ui.plugin

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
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
import com.sdmu.guanlitong.plugin.PluginInstaller
import com.sdmu.guanlitong.plugin.PluginRegistry
import com.sdmu.guanlitong.plugin.PluginRow
import com.sdmu.guanlitong.plugin.PluginSource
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
fun PluginManagerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf(PluginInstaller.list(context)) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var confirmUninstall by remember { mutableStateOf<PluginRow?>(null) }

    fun refresh() {
        rows = PluginInstaller.list(context)
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            message = null
            val result = withContext(Dispatchers.IO) { PluginInstaller.install(context, uri) }
            busy = false
            message = result.message
            refresh()
        }
    }

    // 大标题在插件列表滚动时收进标准标题栏。
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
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
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

            LazyColumn(
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Text(
                        "插件包为 .gyt（zip）。安装后入口会出现在功能页/概览；升级需要重启应用生效。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                item {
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
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("添加插件")
                    }
                }
                message?.let { text ->
                    item {
                        Text(
                            text,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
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
                        onUninstall = { confirmUninstall = row },
                        onToggle = { enabled ->
                            scope.launch {
                                busy = true
                                val ok = withContext(Dispatchers.IO) {
                                    PluginRegistry.setEnabled(context, row.id, enabled)
                                }
                                busy = false
                                message = when {
                                    !ok -> "操作失败：插件不存在或校验未通过"
                                    enabled -> "已启用「${row.name}」；若刚更新过插件，重启应用后生效"
                                    else -> "已停用「${row.name}」"
                                }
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
                            message = if (removed) "已卸载「${row.name}」" else "卸载失败"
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
    onUninstall: () -> Unit,
    onToggle: (Boolean) -> Unit,
) {
    OutlinedCard(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.outlinedCardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (row.valid) {
                    Switch(checked = row.enabled, onCheckedChange = onToggle)
                }
                if (row.source != PluginSource.COMPILED) {
                    TextButton(onClick = onUninstall) { Text("卸载") }
                }
            }
            Text(
                buildString {
                    append(row.id)
                    if (row.version > 0) append(" · v${row.version}")
                    append(" · ${formatSize(row.sizeBytes)}")
                    append(if (row.source == PluginSource.COMPILED) " · 内置插件" else " · 本地安装")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (!row.valid) {
                Text(
                    row.reason ?: "校验失败",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        }
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format("%.1f KB", bytes / 1024.0)
    else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
}
