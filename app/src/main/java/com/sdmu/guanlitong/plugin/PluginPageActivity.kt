package com.sdmu.guanlitong.plugin

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import com.sdmu.guanlitong.ui.theme.GuanLiTongTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * 原生 Compose 插件页宿主（宿主预声明）。
 *
 * 每个页面都是独立 Activity 实例（standard 启动模式），系统返回直接 finish；
 * 插件内容里没有页内栈，也不注册 BackHandler。
 */
class PluginPageActivity : ComponentActivity() {

    private var pluginId: String = ""

    companion object {
        const val EXTRA_PLUGIN_ID = "plugin_id"
        const val EXTRA_PAGE_ID = "page_id"
        const val EXTRA_ARGS = "plugin_args"
        const val EXTRA_RESULT = "plugin_result"

        fun intent(
            context: Context,
            pluginId: String,
            pageId: String,
            argsJson: String = "{}",
        ): Intent = Intent(context, PluginPageActivity::class.java)
            .putExtra(EXTRA_PLUGIN_ID, pluginId)
            .putExtra(EXTRA_PAGE_ID, pageId)
            .putExtra(EXTRA_ARGS, argsJson)
    }

    override fun onResume() {
        super.onResume()
        // 插件在页面打开期间被停用：再次回到前台时拒绝继续。
        if (pluginId.isNotBlank() && !PluginRegistry.isEnabled(applicationContext, pluginId)) {
            Toast.makeText(this, "插件已停用", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        PluginBootstrap.install(applicationContext)

        pluginId = intent.getStringExtra(EXTRA_PLUGIN_ID) ?: run {
            finish()
            return
        }
        val pageId = intent.getStringExtra(EXTRA_PAGE_ID) ?: run {
            finish()
            return
        }
        if (!PluginRegistry.isEnabled(applicationContext, pluginId)) {
            Toast.makeText(this, "插件已停用", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val argsJson = intent.getStringExtra(EXTRA_ARGS) ?: "{}"

        setContent {
            GuanLiTongTheme {
                PluginPageHost(pluginId, pageId, argsJson)
            }
        }
    }
}

private sealed interface PluginLoadState {
    data object Loading : PluginLoadState
    data class Ready(val plugin: InstalledPlugin, val module: PluginModule) : PluginLoadState
    data class Failed(val message: String) : PluginLoadState
}

@Composable
private fun PluginPageHost(pluginId: String, pageId: String, argsJson: String) {
    val context = LocalContext.current
    val activity = context as? ComponentActivity
    var state by remember(pluginId, pageId) { mutableStateOf<PluginLoadState>(PluginLoadState.Loading) }

    LaunchedEffect(pluginId, pageId) {
        state = withContext(Dispatchers.IO) {
            val plugin = PluginRegistry.plugin(pluginId)
                ?: return@withContext PluginLoadState.Failed("插件未安装：$pluginId")
            runCatching { PluginLoader.load(context.applicationContext, plugin) }
                .fold(
                    onSuccess = { PluginLoadState.Ready(plugin, it) },
                    onFailure = { error ->
                        // 旧插件若与当前宿主二进制不兼容，给可读提示，而不是把 NoSuchMethodError 原样摊给用户。
                        PluginLoadState.Failed(
                            when (error) {
                                is LinkageError -> "插件与当前版本不兼容，请在插件市场更新或重新安装"
                                else -> error.message ?: "插件加载失败"
                            }
                        )
                    },
                )
        }
    }

    when (val current = state) {
        PluginLoadState.Loading -> CenteredText("正在加载插件…")
        is PluginLoadState.Failed -> CenteredText(current.message)
        is PluginLoadState.Ready -> {
            val page = remember(current.module, pageId) {
                runCatching { current.module.pages().firstOrNull { it.id == pageId } }.getOrNull()
            }
            val decl = current.plugin.manifest.pages.firstOrNull { it.id == pageId }
            val content = page?.content
            if (page == null || content == null || activity == null) {
                CenteredText("页面不存在或没有原生内容")
            } else {
                val pageContext = remember(activity, pluginId, pageId, argsJson) {
                    ActivityPluginContext(activity, pluginId, pageId, parseArgs(argsJson))
                }
                val title = page.title.ifBlank { decl?.title ?: pageId }
                val hideHeader = page.hideHeader || decl?.hideHeader == true
                PluginPageScaffold(
                    title = title,
                    hideHeader = hideHeader,
                    activity = activity,
                    content = content,
                    pageContext = pageContext,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PluginPageScaffold(
    title: String,
    hideHeader: Boolean,
    activity: ComponentActivity,
    content: @Composable (PluginPageContext) -> Unit,
    pageContext: PluginPageContext,
) {
    // 大标题在插件内容滚动时收进标准标题栏；hideHeader 页面完全不挂接顶栏与嵌套滚动。
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = if (hideHeader) {
            Modifier
        } else {
            Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
        },
        topBar = {
            if (!hideHeader) {
                LargeFlexibleTopAppBar(
                    title = { Text(title) },
                    navigationIcon = {
                        IconButton(onClick = { activity.finish() }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "返回",
                            )
                        }
                    },
                    scrollBehavior = scrollBehavior,
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            content(pageContext)
        }
    }
}

@Composable
private fun CenteredText(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun parseArgs(json: String?): Map<String, String> = runCatching {
    val obj = JSONObject((json ?: "{}").take(64 * 1024))
    obj.keys().asSequence().associateWith { obj.optString(it) }
}.getOrDefault(emptyMap())

/** 原生页面的能力面：所有方法都在主线程，插件负责把阻塞操作切到后台。 */
private class ActivityPluginContext(
    private val activity: ComponentActivity,
    override val pluginId: String,
    override val pageId: String,
    override val args: Map<String, String>,
) : PluginPageContext {

    private val prefs = activity.getSharedPreferences("plugin_$pluginId", Context.MODE_PRIVATE)

    override fun toast(message: String) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
    }

    override fun openPage(pageId: String, args: Map<String, String>) {
        val json = JSONObject().apply {
            args.forEach { (key, value) -> put(key, value) }
        }.toString()
        if (!PluginNavigator.open(activity, pluginId, pageId, json)) {
            toast("页面不存在：$pageId")
        }
    }

    override fun close() {
        activity.finish()
    }

    override fun finishPage(result: String?) {
        activity.setResult(
            Activity.RESULT_OK,
            Intent().putExtra(PluginPageActivity.EXTRA_RESULT, result),
        )
        activity.finish()
    }

    override fun storageGet(key: String): String? = prefs.getString(key.take(128), null)

    override fun storagePut(key: String, value: String) {
        prefs.edit().putString(key.take(128), value.take(64 * 1024)).apply()
    }
}
