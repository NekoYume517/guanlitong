package com.sdmu.guanlitong.ui.cx

import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MediumFlexibleTopAppBar
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.cx.CxCredStore
import com.sdmu.guanlitong.data.cx.CxSelfTestExport
import com.sdmu.guanlitong.data.cx.CxSelfTestExportParser
import com.sdmu.guanlitong.data.cx.CxSelfTestExportStore
import com.sdmu.guanlitong.data.cx.signAccountKey
import com.sdmu.guanlitong.ui.sdgy.SdgyMessage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun currentAccountKey(context: Context): String =
    CxCredStore(context.applicationContext).session?.let(::signAccountKey).orEmpty()

/** 我的导出：所有已导出的自测，点进去预览，可再导出 MD/JSON。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CxSelfTestExportsScreen(
    onBack: () -> Unit,
    onOpen: (id: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val accountKey = remember(context) { currentAccountKey(context) }
    val store = remember(context) { CxSelfTestExportStore(context.applicationContext) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var items by remember { mutableStateOf<List<CxSelfTestExport>>(emptyList()) }
    LaunchedEffect(accountKey, refreshKey) {
        items = store.list(accountKey)
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text("我的导出") },
                subtitle = { Text("学习通自测") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { padding ->
        if (items.isEmpty()) {
            SdgyMessage(
                text = "还没有导出的自测。在「已完成」的自测右侧点「导出」。",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            )
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(items, key = { it.id }) { export ->
                Card(
                    onClick = { onOpen(export.id) },
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                export.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${export.questions.size} 题 · ${export.courseName.ifBlank { "学习通" }}" +
                                    " · ${formatExportTime(export.exportedAtMs)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            Icons.Outlined.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.outline,
                        )
                    }
                }
            }
        }
    }
}

/** 导出预览：逐题展示正确答案，可导出 Markdown / JSON。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CxSelfTestExportDetailScreen(
    exportId: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val accountKey = remember(context) { currentAccountKey(context) }
    val store = remember(context) { CxSelfTestExportStore(context.applicationContext) }
    val export = remember(exportId, accountKey) { store.find(accountKey, exportId) }

    // 用系统「新建文件」选择框直接把内容写进用户选的位置，不再走分享面板。
    val markdownSaver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown"),
    ) { uri ->
        val current = export ?: return@rememberLauncherForActivityResult
        if (uri != null) saveExportFile(context, uri, CxSelfTestExportParser.toMarkdown(current))
    }
    val jsonSaver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        val current = export ?: return@rememberLauncherForActivityResult
        if (uri != null) saveExportFile(context, uri, CxSelfTestExportParser.toJson(current))
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            MediumFlexibleTopAppBar(
                title = { Text(export?.title ?: "导出详情") },
                subtitle = { Text("学习通自测 · 仅正确答案") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
        bottomBar = {
            if (export != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Button(
                        onClick = { markdownSaver.launch(safeExportFileName(export.title, "md")) },
                        modifier = Modifier.weight(1f),
                    ) { Text("导出 Markdown") }
                    OutlinedButton(
                        onClick = { jsonSaver.launch(safeExportFileName(export.title, "json")) },
                        modifier = Modifier.weight(1f),
                    ) { Text("导出 JSON") }
                }
            }
        },
    ) { padding ->
        if (export == null) {
            SdgyMessage(
                text = "这条导出已不存在",
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            )
            return@Scaffold
        }
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(export.questions, key = { it.index }) { q ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            "${q.index}. ${q.type}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(q.title, style = MaterialTheme.typography.bodyLarge)
                        q.options.forEach { opt ->
                            Text(opt, style = MaterialTheme.typography.bodyMedium)
                        }
                        Text(
                            "正确答案：${q.correctAnswer.ifBlank { "（无）" }}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                        if (q.analysis.isNotBlank()) {
                            Text("解析：${q.analysis}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
}

private fun formatExportTime(ms: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(ms))

/** 系统文件选择框返回 uri 后，把内容写进去。 */
private fun saveExportFile(context: Context, uri: android.net.Uri, content: String) {
    try {
        val stream = context.contentResolver.openOutputStream(uri)
            ?: throw IllegalStateException("无法打开目标文件")
        stream.use { it.write(content.toByteArray(Charsets.UTF_8)) }
        Toast.makeText(context, "已保存", Toast.LENGTH_SHORT).show()
    } catch (e: Throwable) {
        Toast.makeText(context, "保存失败：${e.message ?: e.javaClass.simpleName}", Toast.LENGTH_LONG).show()
    }
}

/** 文件名里去掉系统不允许的字符，保留标题可读性。 */
private fun safeExportFileName(title: String, ext: String): String {
    val base = title.ifBlank { "自测导出" }
        .replace(Regex("""[\\/:*?"<>|]"""), "_")
        .take(60)
    return "$base.$ext"
}
