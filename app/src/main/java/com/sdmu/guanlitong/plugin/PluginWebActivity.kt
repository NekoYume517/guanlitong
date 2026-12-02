package com.sdmu.guanlitong.plugin

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.sdmu.guanlitong.BuildConfig
import com.sdmu.guanlitong.ui.theme.GuanLiTongTheme
import java.io.ByteArrayInputStream
import java.io.File

/**
 * WebView 插件页宿主（宿主预声明，独立 Activity）。
 *
 * 方案选择：**https 虚拟源 + 拦截本地资源 + 显式 CORS 头**，不用 file://。
 * - 页面地址固定为 `https://appassets.androidplatform.net/plugin/{id}/...`，
 *   与普通 https 页面同源，避免 file:// 的 opaque origin 与 universal access；
 * - [WebViewClient.shouldInterceptRequest] 把该 origin 映射到插件 zip 的 `assets/`，
 *   并在响应里补 `Access-Control-Allow-Origin: *` 等头，页面 fetch/XHR 可用；
 * - [WebViewClient.shouldOverrideUrlLoading] 只允许插件自身 origin，外链交系统浏览器，
 *   防止“取消 CORS 的 WebView”变成任意站点容器；
 * - 不重写返回键、不维护 WebView 历史：系统返回直接 finish 当前 Activity。
 */
class PluginWebActivity : ComponentActivity() {

    companion object {
        private const val EXTRA_PLUGIN_ID = "plugin_id"
        private const val EXTRA_PAGE_ID = "page_id"
        private const val EXTRA_TITLE = "plugin_title"
        private const val EXTRA_WEB_ENTRY = "plugin_web_entry"
        private const val EXTRA_HIDE_HEADER = "plugin_hide_header"
        private const val EXTRA_ARGS = "plugin_args"

        private const val ASSET_HOST = "appassets.androidplatform.net"

        fun intent(
            context: Context,
            pluginId: String,
            page: PluginPageDecl,
            argsJson: String = "{}",
        ): Intent = Intent(context, PluginWebActivity::class.java)
            .putExtra(EXTRA_PLUGIN_ID, pluginId)
            .putExtra(EXTRA_PAGE_ID, page.id)
            .putExtra(EXTRA_TITLE, page.title)
            .putExtra(EXTRA_WEB_ENTRY, page.webEntry)
            .putExtra(EXTRA_HIDE_HEADER, page.hideHeader)
            .putExtra(EXTRA_ARGS, argsJson)
    }

    private lateinit var webView: WebView
    private lateinit var assetsDir: File
    private var pluginId = ""
    private var pageId = ""
    private var title = ""
    private var hideHeader = false
    private var argsJson = "{}"

    override fun onResume() {
        super.onResume()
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
        pageId = intent.getStringExtra(EXTRA_PAGE_ID) ?: run {
            finish()
            return
        }
        if (!PluginRegistry.isEnabled(applicationContext, pluginId)) {
            Toast.makeText(this, "插件已停用", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        title = intent.getStringExtra(EXTRA_TITLE) ?: pageId
        hideHeader = intent.getBooleanExtra(EXTRA_HIDE_HEADER, false)
        argsJson = (intent.getStringExtra(EXTRA_ARGS) ?: "{}").take(64 * 1024)

        val plugin = PluginRegistry.plugin(pluginId) ?: run {
            finish()
            return
        }
        assetsDir = File(
            plugin.dir ?: File(filesDir, "plugins/$pluginId"),
            "assets",
        ).canonicalFile

        val entry = sanitizeEntry(intent.getStringExtra(EXTRA_WEB_ENTRY) ?: "index.html") ?: run {
            finish()
            return
        }

        webView = createWebView()
        webView.addJavascriptInterface(Bridge(), "GuanLiTong")
        webView.loadUrl("https://$ASSET_HOST/plugin/$pluginId/$entry")

        setContent {
            GuanLiTongTheme {
                WebPage(
                    webView = webView,
                    title = title,
                    hideHeader = hideHeader,
                    onBack = { finish() },
                )
            }
        }
    }

    override fun onDestroy() {
        if (::webView.isInitialized) {
            webView.stopLoading()
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.destroy()
        }
        super.onDestroy()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView(): WebView {
        val view = WebView(this)
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            // 走 https 虚拟源，不需要 file:// 与本机文件访问。
            allowFileAccess = false
            allowContentAccess = false
            @Suppress("DEPRECATION")
            allowFileAccessFromFileURLs = false
            @Suppress("DEPRECATION")
            allowUniversalAccessFromFileURLs = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            mediaPlaybackRequiresUserGesture = true
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            loadWithOverviewMode = true
            useWideViewPort = true
        }
        view.webViewClient = Client()
        if (BuildConfig.DEBUG) WebView.setWebContentsDebuggingEnabled(true)
        return view
    }

    private inner class Client : WebViewClient() {
        override fun shouldInterceptRequest(
            view: WebView?,
            request: WebResourceRequest?,
        ): WebResourceResponse? = intercept(request)

        override fun shouldOverrideUrlLoading(
            view: WebView?,
            request: WebResourceRequest?,
        ): Boolean = handleUrl(request?.url)
    }

    private fun intercept(request: WebResourceRequest?): WebResourceResponse? {
        val url = request?.url ?: return null
        if (url.host != ASSET_HOST) return null

        val prefix = "/plugin/$pluginId/"
        val path = url.path ?: return notFound()
        if (!path.startsWith(prefix)) return notFound()

        if (request.method?.equals("OPTIONS", ignoreCase = true) == true) {
            return WebResourceResponse(
                "text/plain",
                "utf-8",
                204,
                "No Content",
                corsHeaders(),
                ByteArrayInputStream(ByteArray(0)),
            )
        }

        var relative = path.removePrefix(prefix)
        if (relative.isBlank() || relative.endsWith('/')) relative += "index.html"

        val file = runCatching { File(assetsDir, relative).canonicalFile }.getOrNull()
            ?: return notFound()
        val base = assetsDir.canonicalPath + File.separator
        if (!file.path.startsWith(base) || !file.isFile) return notFound()

        val mime = mimeOf(file.name)
        val encoding = if (isText(mime)) "utf-8" else null
        return WebResourceResponse(mime, encoding, 200, "OK", corsHeaders(), file.inputStream())
    }

    private fun handleUrl(url: Uri?): Boolean {
        if (url == null) return true
        if (url.scheme == "about") return false
        val own = url.scheme == "https" &&
            url.host == ASSET_HOST &&
            url.path?.startsWith("/plugin/$pluginId/") == true
        if (own) return false
        // 外链只交系统浏览器，不允许在当前取消 CORS 的 WebView 里继续加载。
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, url)) }
        return true
    }

    private fun corsHeaders(): HashMap<String, String> = hashMapOf(
        "Access-Control-Allow-Origin" to "*",
        "Access-Control-Allow-Methods" to "GET, POST, PUT, DELETE, OPTIONS",
        "Access-Control-Allow-Headers" to "*",
        "Cache-Control" to "no-cache",
    )

    private fun notFound(): WebResourceResponse = WebResourceResponse(
        "text/plain",
        "utf-8",
        404,
        "Not Found",
        corsHeaders(),
        ByteArrayInputStream("Not found".toByteArray()),
    )

    private fun mimeOf(name: String): String = when (
        name.substringAfterLast('.', "").lowercase()
    ) {
        "html", "htm" -> "text/html"
        "css" -> "text/css"
        "js", "mjs" -> "application/javascript"
        "json" -> "application/json"
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "gif" -> "image/gif"
        "svg" -> "image/svg+xml"
        "woff" -> "font/woff"
        "woff2" -> "font/woff2"
        "ttf" -> "font/ttf"
        "ico" -> "image/x-icon"
        "wasm" -> "application/wasm"
        else -> "application/octet-stream"
    }

    private fun isText(mime: String): Boolean =
        mime.startsWith("text/") ||
            mime == "application/javascript" ||
            mime == "application/json" ||
            mime == "image/svg+xml"

    private fun sanitizeEntry(raw: String): String? {
        val value = raw.substringBefore('?').substringBefore('#').trimStart('/')
        if (value.isBlank() || value.contains("..") || value.startsWith('/')) return null
        return value
    }

    private fun prefs() = getSharedPreferences("plugin_$pluginId", Context.MODE_PRIVATE)

    /**
     * 版本化 JS 桥：只暴露白名单方法，不暴露 Cookie/Token/密码或宿主内部对象。
     * 页面通过 `window.GuanLiTong.xxx` 调用；参数做长度限制与校验。
     */
    inner class Bridge {

        @JavascriptInterface
        fun version(): Int = PLUGIN_API_VERSION

        @JavascriptInterface
        fun args(): String = argsJson

        @JavascriptInterface
        fun toast(message: String) {
            runCatching {
                val safe = message.take(200)
                runOnUiThread {
                    Toast.makeText(this@PluginWebActivity, safe, Toast.LENGTH_SHORT).show()
                }
            }
        }

        @JavascriptInterface
        fun close() {
            runCatching { runOnUiThread { finish() } }
        }

        @JavascriptInterface
        fun openPage(pageId: String, argsJson: String?) {
            runCatching {
                if (!PluginRoutes.isValidId(pageId)) return@runCatching
                val safeArgs = (argsJson ?: "{}").take(64 * 1024)
                runOnUiThread {
                    if (!PluginNavigator.open(this@PluginWebActivity, pluginId, pageId, safeArgs)) {
                        Toast.makeText(
                            this@PluginWebActivity,
                            "页面不存在：$pageId",
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                }
            }
        }

        @JavascriptInterface
        fun storageGet(key: String): String? = runCatching {
            prefs().getString(key.take(128), null)
        }.getOrNull()

        @JavascriptInterface
        fun storagePut(key: String, value: String) {
            runCatching {
                prefs().edit().putString(key.take(128), value.take(64 * 1024)).apply()
            }
        }

        @JavascriptInterface
        fun finishPage(resultJson: String?) {
            runCatching {
                val result = resultJson?.take(64 * 1024)
                runOnUiThread {
                    setResult(
                        Activity.RESULT_OK,
                        Intent().putExtra(PluginPageActivity.EXTRA_RESULT, result),
                    )
                    finish()
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WebPage(
    webView: WebView,
    title: String,
    hideHeader: Boolean,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            if (!hideHeader) {
                TopAppBar(
                    title = { Text(title) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "返回",
                            )
                        }
                    },
                )
            }
        },
    ) { padding ->
        AndroidView(
            factory = { webView },
            modifier = Modifier.fillMaxSize().padding(padding),
        )
    }
}
