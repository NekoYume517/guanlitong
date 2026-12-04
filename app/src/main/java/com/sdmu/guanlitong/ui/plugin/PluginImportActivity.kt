package com.sdmu.guanlitong.ui.plugin

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.core.content.IntentCompat
import com.sdmu.guanlitong.plugin.PluginInstaller
import com.sdmu.guanlitong.plugin.PluginPreview
import com.sdmu.guanlitong.ui.theme.GuanLiTongTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 系统「用管院通打开 / 分享到管院通」`.gyt`（zip）插件包的落点。
 *
 * 只做一件事：解析包内 manifest → 展示插件名称和基本信息 → 用户确认后才安装。
 * 不是启动入口，不进最近任务；从文件管理器或分享面板的 Intent 进入，处理完自行 finish。
 */
class PluginImportActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 独立进程入口：先把已装插件注册进统一注册表，冲突/重复安装判断才准确。
        com.sdmu.guanlitong.plugin.PluginBootstrap.install(applicationContext)
        val uri = resolveIncomingUri(intent)
        if (uri == null) {
            finish()
            return
        }
        setContent {
            GuanLiTongTheme {
                ImportScreen(uri = uri, onClose = { finish() })
            }
        }
    }

    /** ACTION_VIEW 的 data，或 ACTION_SEND 的 EXTRA_STREAM / clipData 里的第一个文件。 */
    private fun resolveIncomingUri(intent: Intent?): Uri? {
        intent ?: return null
        return when (intent.action) {
            Intent.ACTION_SEND -> {
                IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                    ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
            }
            else -> intent.data
        }
    }
}

private sealed interface ImportState {
    data object Loading : ImportState
    data class Ready(val preview: PluginPreview) : ImportState
    data class Invalid(val message: String) : ImportState
    data object Installing : ImportState
    data class Done(val message: String, val success: Boolean) : ImportState
}

@Composable
private fun ImportScreen(uri: Uri, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<ImportState>(ImportState.Loading) }
    // 预览占着一个 cache 临时目录；中途退出或失败要释放，避免残留副本。
    val pending = remember { mutableStateOf<PluginPreview?>(null) }
    DisposableEffect(Unit) {
        onDispose { pending.value?.let { PluginInstaller.discardPreview(it) } }
    }

    LaunchedEffect(uri) {
        val preview = withContext(Dispatchers.IO) {
            runCatching { PluginInstaller.preview(context, uri) }
                .getOrElse {
                    // 兜底：连预览都失败时给一个可关闭的错误状态。
                    null
                }
        }
        state = when {
            preview == null -> ImportState.Invalid("无法读取这个文件")
            preview.ok -> {
                pending.value = preview
                ImportState.Ready(preview)
            }
            else -> {
                // 无效预览也持有临时目录，用 pending 统一释放。
                pending.value = preview
                ImportState.Invalid(preview.error ?: "不是有效的插件包")
            }
        }
    }

    fun install(preview: PluginPreview) {
        state = ImportState.Installing
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { PluginInstaller.installPreview(context, preview) }
                    .getOrElse {
                        com.sdmu.guanlitong.plugin.PluginInstallResult(false, it.message ?: "安装失败")
                    }
            }
            pending.value = null // 已安装或已清理
            state = ImportState.Done(result.message, result.success)
        }
    }

    fun dismiss(preview: PluginPreview) {
        PluginInstaller.discardPreview(preview)
        pending.value = null
        onClose()
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.Center) {
            when (val current = state) {
                ImportState.Loading -> LoadingCard("正在读取插件包…")
                is ImportState.Installing -> LoadingCard("正在添加插件…")
                is ImportState.Invalid -> MessageCard(
                    title = "无法添加插件",
                    body = current.message,
                    confirmText = "关闭",
                    onConfirm = onClose,
                )
                is ImportState.Ready -> ConfirmCard(
                    preview = current.preview,
                    onConfirm = { install(current.preview) },
                    onDismiss = { dismiss(current.preview) },
                )
                is ImportState.Done -> MessageCard(
                    title = if (current.success) "已添加" else "添加失败",
                    body = current.message,
                    confirmText = if (current.success) "完成" else "关闭",
                    onConfirm = onClose,
                    error = !current.success,
                )
            }
        }
    }
}

@Composable
private fun LoadingCard(text: String) {
    Card(
        modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(
            Modifier.padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            CircularProgressIndicator()
            Text(text, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun ConfirmCard(
    preview: PluginPreview,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val manifest = preview.manifest ?: return
    Card(
        modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(22.dp).verticalScroll(rememberScrollState())) {
            Text(
                "添加插件「${manifest.name}」？",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(14.dp))
            InfoRow("标识", manifest.id)
            InfoRow("版本", "v${manifest.version}")
            InfoRow("大小", formatSize(preview.sizeBytes))
            val contents = buildList {
                if (manifest.pages.isNotEmpty()) add("${manifest.pages.size} 个页面")
                if (manifest.entries.isNotEmpty()) add("${manifest.entries.size} 个入口")
                if (manifest.widgets.isNotEmpty()) add("${manifest.widgets.size} 个小组件")
            }
            if (contents.isNotEmpty()) InfoRow("内容", contents.joinToString(" · "))
            val trust = buildList {
                if (!manifest.sha256.isNullOrBlank()) add("含完整性校验")
                if (!manifest.signature.isNullOrBlank()) add("已签名")
            }
            if (trust.isNotEmpty()) InfoRow("校验", trust.joinToString(" · "))
            Spacer(Modifier.height(12.dp))
            Text(
                "插件包会在应用内运行，只添加你信任的来源。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            ) {
                TextButton(onClick = onDismiss) { Text("取消") }
                Button(onClick = onConfirm) { Text("添加插件") }
            }
        }
    }
}

@Composable
private fun MessageCard(
    title: String,
    body: String,
    confirmText: String,
    onConfirm: () -> Unit,
    error: Boolean = false,
) {
    Card(
        modifier = Modifier.widthIn(max = 440.dp).fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(22.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                Button(onClick = onConfirm) { Text(confirmText) }
            }
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.widthIn(min = 56.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(start = 16.dp),
        )
    }
}

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format(java.util.Locale.US, "%.1f KB", bytes / 1024.0)
    else -> String.format(java.util.Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}
