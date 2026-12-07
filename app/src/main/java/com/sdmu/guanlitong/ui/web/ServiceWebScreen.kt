package com.sdmu.guanlitong.ui.web

import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.sdmu.guanlitong.data.CookieUtils
import com.sdmu.guanlitong.data.SchoolService
import com.sdmu.guanlitong.ui.components.WebPageLoading

/** 直接用表单 POST 完成站点登录；比在网页里点按钮少一次重复提交。 */
data class WebLoginPost(val url: String, val fields: Map<String, String>)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServiceWebScreen(
    service: SchoolService,
    startUrl: String,
    onBack: () -> Unit,
    onLoggedIn: () -> Unit,
    modifier: Modifier = Modifier,
    /** 原生已登录的会话 Cookie；只注入当前站点，用来让网页沿用登录态。 */
    sessionCookies: Map<String, String> = emptyMap(),
    /** 直接提交站点登录表单；为空时按普通网页加载。 */
    loginPost: WebLoginPost? = null,
    /** 加载前先清掉该站点的旧会话 Cookie，避免带着失效会话去提交登录表单。 */
    clearCookiesBeforeLoad: Boolean = false,
    /** 桌面站点可能需要白底，否则透明底 + 深色主题会把黑字吞掉。 */
    whiteBackground: Boolean = false,
    /** 登录成功后用这段 HTML 代替站点的 frameset（Chromium 对老 frameset 布局高度为 0）。 */
    postLoginHtml: String? = null,
) {
    val context = LocalContext.current
    var progress by remember { mutableIntStateOf(0) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    var currentUrl by remember { mutableStateOf(startUrl) }
    // 可观察的「网页是否有历史」：由页面导航回调驱动，决定 BackHandler 是否接管。
    // 无历史时 enabled=false，手势/返回键交给 NavHost 的预测返回预览并弹栈。
    var canGoBack by remember { mutableStateOf(false) }
    // 首屏加载完过一次之后，页面内跳转就只在顶部显示进度条，不再整屏转圈。
    var pageShown by remember { mutableStateOf(false) }
    var wrappedAfterLogin by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            webView?.apply {
                stopLoading()
                destroy()
            }
            webView = null
        }
    }

    BackHandler(enabled = canGoBack) {
        webView?.goBack()
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text = service.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "返回",
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { webView?.reload() }) {
                        Icon(Icons.Outlined.Refresh, contentDescription = "刷新")
                    }
                    IconButton(
                        onClick = {
                            runCatching {
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl))
                                )
                            }
                        },
                        enabled = currentUrl.isNotBlank(),
                    ) {
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = "在浏览器打开")
                    }
                },
            )
        },
    ) { padding ->
        if (startUrl.isBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(32.dp),
                ) {
                    Text(
                        text = "${service.name}暂时用不了",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    TextButton(onClick = onBack) { Text("返回") }
                }
            }
            return@Scaffold
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        setBackgroundColor(
                            if (whiteBackground) android.graphics.Color.WHITE
                            else android.graphics.Color.TRANSPARENT,
                        )
                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            databaseEnabled = true
                            // 老式 frameset 页面在 overview 缩放下会算出 0 高度，体测站要按原尺寸渲染。
                            useWideViewPort = !whiteBackground
                            loadWithOverviewMode = !whiteBackground
                            builtInZoomControls = true
                            displayZoomControls = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            cacheMode = WebSettings.LOAD_DEFAULT
                            // 体测等老站点没有深色样式，禁止 WebView 自动反色，避免整页黑底黑字。
                            @Suppress("DEPRECATION")
                            isForceDarkAllowed = false
                            userAgentString = "$userAgentString GuanLiTong/1.0"
                        }
                        CookieManager.getInstance().setAcceptCookie(true)
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                super.onPageStarted(view, url, favicon)
                                progress = 5
                                currentUrl = url ?: currentUrl
                                canGoBack = view?.canGoBack() == true
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                progress = 100
                                pageShown = true
                                val landed = url ?: currentUrl
                                currentUrl = landed
                                canGoBack = view?.canGoBack() == true
                                // 登录 POST 成功后，站点的 frameset 在 Chromium 里高度为 0；
                                // 换成同源的 iframe 外壳（菜单 + 内容），后续点击都在同一个 WebView 内打开。
                                if (
                                    loginPost != null && postLoginHtml != null && !wrappedAfterLogin &&
                                    landed.contains("studentFrame", ignoreCase = true)
                                ) {
                                    view?.evaluateJavascript("!!document.querySelector('frameset')") { has ->
                                        if (has == "true" && !wrappedAfterLogin) {
                                            wrappedAfterLogin = true
                                            view.loadDataWithBaseURL(
                                                landed,
                                                postLoginHtml,
                                                "text/html",
                                                "UTF-8",
                                                landed,
                                            )
                                        }
                                    }
                                }
                                if (CookieUtils.looksLoggedIn(service.id, landed)) {
                                    onLoggedIn()
                                }
                            }

                            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                super.doUpdateVisitedHistory(view, url, isReload)
                                // 历史变化（含 SPA 内部跳转）也更新可观察状态。
                                canGoBack = view?.canGoBack() == true
                            }

                            override fun shouldOverrideUrlLoading(
                                view: WebView?,
                                request: WebResourceRequest?,
                            ): Boolean {
                                val uri = request?.url ?: return false
                                val scheme = uri.scheme.orEmpty()
                                if (scheme == "http" || scheme == "https") return false
                                runCatching {
                                    ctx.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                }
                                return true
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                            }
                        }
                        if (clearCookiesBeforeLoad) {
                            val manager = CookieManager.getInstance()
                            manager.setCookie(startUrl, "JSESSIONID=; Max-Age=0; Path=/")
                            @Suppress("DEPRECATION")
                            runCatching { manager.flush() }
                        }
                        if (loginPost != null) {
                            val body = loginPost.fields.entries.joinToString("&") { (key, value) ->
                                java.net.URLEncoder.encode(key, "UTF-8") + "=" +
                                    java.net.URLEncoder.encode(value, "UTF-8")
                            }
                            postUrl(loginPost.url, body.toByteArray(Charsets.UTF_8))
                        } else if (sessionCookies.isEmpty()) {
                            loadUrl(startUrl)
                        } else {
                            val validCookies = sessionCookies.filter {
                                it.key.isNotBlank() && it.value.isNotBlank()
                            }
                            if (validCookies.isEmpty()) {
                                loadUrl(startUrl)
                            } else {
                            // setCookie 是异步的：等每个 Cookie 都写进 WebView 存储后再加载，
                            // 同时额外给首屏带上 Cookie 头，避免第一次请求抢在落盘之前。
                            val manager = CookieManager.getInstance()
                            val remaining = java.util.concurrent.atomic.AtomicInteger(validCookies.size)
                            val loaded = java.util.concurrent.atomic.AtomicBoolean(false)
                            val cookieHeader = validCookies.entries.joinToString("; ") {
                                "${it.key}=${it.value}"
                            }
                            val loadOnce = {
                                if (loaded.compareAndSet(false, true)) {
                                    @Suppress("DEPRECATION")
                                    runCatching { manager.flush() }
                                    post { loadUrl(startUrl, mapOf("Cookie" to cookieHeader)) }
                                }
                            }
                            validCookies.forEach { (name, value) ->
                                manager.setCookie(startUrl, "$name=$value; Path=/") {
                                    if (remaining.decrementAndGet() == 0) loadOnce()
                                }
                            }
                            // 回调迟迟不来也别把页面卡在空白：800ms 后照常带 Cookie 头加载。
                            postDelayed({ loadOnce() }, 800L)
                            }
                        }
                        webView = this
                    }
                },
            )
            WebPageLoading(
                loading = progress in 1..99,
                pageShown = pageShown,
                progress = { progress / 100f },
            )
        }
    }
}