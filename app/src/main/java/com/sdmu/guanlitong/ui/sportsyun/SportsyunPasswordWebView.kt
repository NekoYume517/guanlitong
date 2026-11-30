package com.sdmu.guanlitong.ui.sportsyun

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.webkit.CookieManager
import android.webkit.CookieSyncManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.sdmu.guanlitong.data.sportsyun.SPORTSYUN_BASE_URL
import com.sdmu.guanlitong.data.sportsyun.SPORTSYUN_PASSWORD_URL
import com.sdmu.guanlitong.data.sportsyun.SportsyunSession

/** 只传会话 Cookie；网页的密码输入、提交和成功结果均由体测网站负责。 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
internal fun SportsyunPasswordWebView(session: SportsyunSession?, modifier: Modifier = Modifier) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var firstLoad by remember { mutableStateOf(true) }
    // 可观察的网页历史：无历史时 BackHandler 不接管，交给外层导航的预测返回。
    var canGoBack by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose {
            webView?.apply {
                stopLoading()
                loadUrl("about:blank")
                destroy()
            }
            webView = null
        }
    }
    BackHandler(enabled = canGoBack) { webView?.goBack() }

    Box(modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                WebView(context).apply {
                    setBackgroundColor(android.graphics.Color.WHITE)
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        databaseEnabled = true
                        useWideViewPort = true
                        loadWithOverviewMode = true
                        builtInZoomControls = true
                        displayZoomControls = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        cacheMode = WebSettings.LOAD_NO_CACHE
                        allowFileAccess = false
                        allowContentAccess = false
                        mediaPlaybackRequiresUserGesture = true
                        // 不注入账号、密码或脚本，不覆盖网页表单提交。
                        setSaveFormData(false)
                        @Suppress("DEPRECATION")
                        savePassword = false
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                            isForceDarkAllowed = false
                        }
                    }
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            super.onPageStarted(view, url, favicon)
                            progress = 5
                            error = null
                            canGoBack = view?.canGoBack() == true
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            progress = 100
                            canGoBack = view?.canGoBack() == true
                            // 只同步应用登录得到的 JSESSIONID，不回读网页 Cookie。
                            // 网页之后产生的会话不写入本地持久化，避免误认改密成功。
                        }

                        override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                            super.doUpdateVisitedHistory(view, url, isReload)
                            canGoBack = view?.canGoBack() == true
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            resourceError: WebResourceError?,
                        ) {
                            super.onReceivedError(view, request, resourceError)
                            if (request?.isForMainFrame == true) error = "修改密码页暂时打不开"
                        }

                        // 不拦截 http 表单跳转，尤其不能将网页的 POST 重写成 GET。
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): Boolean = request?.url?.scheme !in setOf("http", "https")
                    }
                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            progress = newProgress
                        }
                    }
                    webView = this
                }
            },
            update = { view ->
                if (firstLoad || retry > 0) {
                    session?.cookies?.get("JSESSIONID")?.takeIf { it.isNotBlank() }?.let { value ->
                        // 不把 Cookie 写入日志；只允许体测站点的会话进入 WebView。
                        CookieManager.getInstance().apply {
                            setCookie(SPORTSYUN_BASE_URL, "JSESSIONID=$value; Path=/")
                            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.LOLLIPOP) {
                                flush()
                            } else {
                                @Suppress("DEPRECATION")
                                CookieSyncManager.getInstance().sync()
                            }
                        }
                    }
                    view.loadUrl(SPORTSYUN_PASSWORD_URL)
                    firstLoad = false
                    retry = 0
                }
            },
        )
        if (progress in 1..99) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter),
            )
        }
        error?.let {
            Column(
                Modifier.fillMaxSize().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(it, color = MaterialTheme.colorScheme.error)
                Button(onClick = { error = null; retry++ }, modifier = Modifier.padding(top = 12.dp)) {
                    Text("重新加载")
                }
            }
        }
        if (progress == 0) CircularProgressIndicator(Modifier.align(Alignment.Center))
    }
}
