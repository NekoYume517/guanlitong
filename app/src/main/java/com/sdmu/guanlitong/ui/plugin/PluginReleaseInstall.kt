package com.sdmu.guanlitong.ui.plugin

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.plugin.MarketRelease
import com.sdmu.guanlitong.data.plugin.PluginMarketApi
import com.sdmu.guanlitong.data.plugin.PluginMarketException
import com.sdmu.guanlitong.plugin.PluginInstaller
import com.sdmu.guanlitong.plugin.PluginPreview
import com.sdmu.guanlitong.plugin.PluginSourceStore
import java.io.File

/**
 * 从 Release 下载 .gyt 并做成待确认的预览。
 *
 * 下载目录用完即删：`PluginInstaller.preview` 会把文件复制到自己的临时目录，
 * 之后确认安装/放弃都由预览对象负责清理。需要在 IO 线程调用。
 */
suspend fun prepareReleasePreview(context: Context, release: MarketRelease): PluginPreview {
    if (release.gytUrl.isBlank()) throw PluginMarketException("Release 里没有可下载的 .gyt")
    val dir = File(context.cacheDir, "plugin-market/${System.currentTimeMillis()}").apply { mkdirs() }
    val file = File(dir, "plugin.gyt")
    try {
        PluginMarketApi.download(release.gytUrl, file)
        return PluginInstaller.preview(context, Uri.fromFile(file))
    } finally {
        dir.deleteRecursively()
    }
}

/** 安装成功后记录来源仓库，供插件详情展示与「从来源更新」。 */
fun recordReleaseSource(
    context: Context,
    pluginId: String,
    owner: String,
    repo: String,
    release: MarketRelease,
) {
    PluginSourceStore.save(
        context,
        pluginId,
        PluginSourceStore.Source(
            owner = owner,
            repo = repo,
            tag = release.tag,
            asset = release.assetName,
            repoUrl = "https://github.com/$owner/$repo",
        ),
    )
}

/** 安装前确认：显示插件名、版本、大小；插件包会运行代码，提示只装可信来源。 */
@Composable
fun PluginInstallConfirmDialog(
    preview: PluginPreview,
    confirmLabel: String = "安装",
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val manifest = preview.manifest ?: return
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加插件「${manifest.name}」？") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("标识：${manifest.id}", style = MaterialTheme.typography.bodySmall)
                Text("版本：v${manifest.version}", style = MaterialTheme.typography.bodySmall)
                Text("大小：${formatPluginSize(preview.sizeBytes)}", style = MaterialTheme.typography.bodySmall)
                val contents = buildList {
                    if (manifest.pages.isNotEmpty()) add("${manifest.pages.size} 个页面")
                    if (manifest.entries.isNotEmpty()) add("${manifest.entries.size} 个入口")
                    if (manifest.widgets.isNotEmpty()) add("${manifest.widgets.size} 个小组件")
                }
                if (contents.isNotEmpty()) {
                    Text("内容：${contents.joinToString(" · ")}", style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "插件包会在应用内运行，只添加你信任的来源。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text(confirmLabel) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}

fun formatPluginSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
    else -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}
