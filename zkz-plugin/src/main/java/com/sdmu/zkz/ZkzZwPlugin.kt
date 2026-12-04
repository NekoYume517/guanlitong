package com.sdmu.zkz

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.plugin.PluginEntryDecl
import com.sdmu.guanlitong.plugin.PluginManifest
import com.sdmu.guanlitong.plugin.PluginModule
import com.sdmu.guanlitong.plugin.PluginPage
import com.sdmu.guanlitong.plugin.PluginPageContext
import com.sdmu.guanlitong.plugin.PluginPageDecl
import com.sdmu.guanlitong.plugin.PluginPageType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 编译期内置插件：把 zkz_zw.py 的零宽字符补丁做成一个原生页。
 *
 * 只声明一个页面、一个功能入口；不注册小组件或账号页。
 */
class ZkzZwPluginModule : PluginModule {

    override fun manifest(): PluginManifest = PluginManifest(
        id = PLUGIN_ID,
        name = "打印助手",
        version = 1,
        apiVersion = com.sdmu.guanlitong.plugin.PLUGIN_API_VERSION,
        composeVersion = "2026.11.01",
        hostVersionConstraints = listOf("1-2"),
        pages = listOf(
            PluginPageDecl("main", "打印防加价", PluginPageType.NATIVE),
        ),
        entries = listOf(
            PluginEntryDecl(
                id = "zkz.main",
                pageId = "main",
                title = "打印防加价",
                subtitle = "PDF 文字层零宽处理",
                serviceId = PLUGIN_ID,
                icon = "print",
                quick = false,
            ),
        ),
    )

    override fun pages(): List<PluginPage> = listOf(
        PluginPage("main", "打印防加价", content = { ctx -> ZkzZwPage(ctx) }),
    )

    companion object {
        const val PLUGIN_ID = "zkz-zw"
    }
}

private class PickedPdf(
    val name: String,
    val originalSize: Long,
    val result: ZwPdfPatcher.Result,
)

private const val MAX_INPUT_BYTES = 64 * 1024 * 1024L

@Composable
private fun ZkzZwPage(ctx: PluginPageContext) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var picked by remember { mutableStateOf<PickedPdf?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            error = null
            status = null
            picked = null
            val outcome = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: error("无法读取所选文件")
                    if (bytes.size > MAX_INPUT_BYTES) {
                        error("PDF 超过 64 MB，暂时处理不了")
                    }
                    val result = ZwPdfPatcher.patch(bytes)
                    PickedPdf(
                        name = displayName(context, uri) ?: "document.pdf",
                        originalSize = bytes.size.toLong(),
                        result = result,
                    )
                }
            }
            busy = false
            outcome.onSuccess { pdf ->
                picked = pdf
                if (pdf.result.patchedObjects == 0) {
                    error = "没有找到需要处理的文字层，可能是扫描件或文字已经转成图片。"
                } else {
                    status = "已处理 ${pdf.result.patchedObjects} 处字体映射"
                }
            }.onFailure {
                error = it.message ?: "处理失败"
            }
        }
    }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        val current = picked ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            error = null
            val saved = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(current.result.bytes)
                    } ?: error("无法写入所选位置")
                }
            }
            busy = false
            saved.onSuccess {
                status = "已保存，页面显示与原件一致"
                ctx.toast("已保存")
            }.onFailure {
                error = "保存失败：${it.message}"
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(
            "选一份 PDF，在文字层里的「准」「考」「证」后面插入零宽字符。页面显示不变，" +
                "但复制或识别出的文字不再连成「准考证」，避免被打印店按关键词加价。",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Button(
            onClick = {
                picker.launch(arrayOf("application/pdf", "application/octet-stream"))
            },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Icon(Icons.Outlined.PictureAsPdf, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("选择 PDF")
        }

        if (busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        error?.let { message ->
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        status?.let { message ->
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
            )
        }

        picked?.let { pdf ->
            if (pdf.result.patchedObjects > 0) {
                OutlinedCard(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.outlinedCardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            pdf.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "原文件 ${formatSize(pdf.originalSize)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(2.dp))
                        Button(
                            onClick = { saver.launch(outputName(pdf.name)) },
                            enabled = !busy,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("保存为新 PDF")
                        }
                    }
                }
            }
        }

        Text(
            "只处理带文字层的 PDF；扫描件、图片型 PDF 没有可修改的字体映射。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun displayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
}.getOrNull()

private fun outputName(name: String): String {
    val base = name.substringBeforeLast('.', name).ifBlank { "document" }
    return "${base}_zw.pdf"
}

private fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> String.format("%.1f KB", bytes / 1024.0)
    else -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
}