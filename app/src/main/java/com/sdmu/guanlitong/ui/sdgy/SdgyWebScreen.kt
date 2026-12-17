package com.sdmu.guanlitong.ui.sdgy

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import com.sdmu.guanlitong.BuildConfig
import com.sdmu.guanlitong.data.sdgy.SdgyConst
import com.sdmu.guanlitong.data.sdgy.SdgyWebAuth
import com.sdmu.guanlitong.ui.components.CenteredLoading
import com.sdmu.guanlitong.ui.components.CenteredMessage
import com.sdmu.guanlitong.ui.components.WebPageLoading
import kotlinx.coroutines.CancellationException

/**
 * 官方功能里的网页部分：内置 WebView + 山管免登凭据。
 *
 * 打开顺序与官方一致：
 *  - LX=2：先走 `api/lapp/springboard?yyid=`，由服务端换票后跳到最终页面；
 *  - LX=4/6（h5=true）：直接加载条目里的 URL；
 *  - LX=8：目标地址直接拼 `accessToken/uniqueCode/yyid`；
 *  - 其他：有 URL 就直开，没有就走跳板。
 *
 * 首次加载带 Access-Token/Unique-Code/AppType 请求头，并把同款凭据写进
 * Cookie，后续同域跳转、页面里的 XHR 都能继续用。
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun SdgyWebScreen(
    title: String,
    appId: String,
    url: String,
    lx: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** 部分页面（如督评）用固定高度/滚动容器布局，在 WebView 里会算错高度；开启后强制撑开。 */
    forceExpand: Boolean = false,
) {
    val repository = rememberSdgyRepository()
    val context = LocalContext.current

    var resolvedUrl by remember(title, appId, url, lx) { mutableStateOf<String?>(null) }
    var auth by remember(title, appId, url, lx) { mutableStateOf<SdgyWebAuth?>(null) }
    var loadingError by remember { mutableStateOf<String?>(null) }
    var retryToken by remember { mutableIntStateOf(0) }
    // 网页内部跳转后的真实地址，供右上角「浏览器打开」使用。
    var currentUrl by remember(title, appId, url, lx) { mutableStateOf("") }

    LaunchedEffect(title, appId, url, lx, retryToken) {
        resolvedUrl = null
        currentUrl = ""
        loadingError = null
        try {
            val credentials = repository.call(forceCheck = true) { it.webAuth() }
            val target = when {
                // 官方 LX=8：第三方单点，凭据直接拼在目标地址上。
                lx == "8" && url.isNotBlank() ->
                    repository.call { it.thirdPartySsoUrl(url, appId) }
                // 官方 LX=4/6（h5=true）：直接加载 URL，不再走跳板。
                (lx == "4" || lx == "6") && url.isNotBlank() -> url
                // 官方 LX=2：先走 springboard，由服务端换票后 302 到真实页面。
                lx == "2" && appId.isNotBlank() ->
                    repository.call { it.springboardUrl(appId) }
                url.isNotBlank() -> url
                appId.isNotBlank() -> repository.call { it.springboardUrl(appId) }
                else -> ""
            }
            if (target.isBlank()) {
                loadingError = "这个功能暂时用不了"
            } else {
                auth = credentials
                resolvedUrl = target
                currentUrl = target
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            loadingError = e.sdgyMessage()
        }
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = {
                    Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            val target = currentUrl
                            if (target.isNotBlank()) {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse(target)),
                                    )
                                }
                            }
                        },
                        enabled = currentUrl.isNotBlank(),
                    ) {
                        Icon(
                            Icons.AutoMirrored.Outlined.OpenInNew,
                            contentDescription = "在浏览器打开",
                        )
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            val target = resolvedUrl
            when {
                loadingError != null -> CenteredMessage(
                    text = loadingError.orEmpty(),
                    modifier = Modifier.fillMaxSize(),
                    onRetry = { retryToken++ },
                )
                target == null -> CenteredLoading(Modifier.fillMaxSize())
                else -> {
                    SdgyWebView(
                        target = target,
                        auth = auth,
                        onBack = onBack,
                        onUrlChanged = { currentUrl = it },
                        forceExpand = forceExpand,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SdgyWebView(
    target: String,
    auth: SdgyWebAuth?,
    onBack: () -> Unit,
    onUrlChanged: (String) -> Unit,
    forceExpand: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var webView by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableIntStateOf(0) }
    var pageError by remember { mutableStateOf<String?>(null) }
    // 可观察的「网页是否有历史」：无历史时 BackHandler 不接管，交给 NavHost 预测返回。
    var canGoBack by remember { mutableStateOf(false) }
    // 首屏加载完过一次之后，页面内跳转就只在顶部显示进度条，不再整屏转圈。
    var pageShown by remember { mutableStateOf(false) }
    var fileCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }

    val fileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        fileCallback?.onReceiveValue(
            WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data),
        )
        fileCallback = null
    }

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

    BackHandler(enabled = canGoBack) {
        webView?.goBack()
    }

    Box(modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    setBackgroundColor(android.graphics.Color.WHITE)
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        databaseEnabled = true
                        useWideViewPort = true
                        // 督评页用固定高度布局，overview 缩放会让中间题目算错高度，改为 100% 初始缩放。
                        loadWithOverviewMode = !forceExpand
                        builtInZoomControls = true
                        displayZoomControls = false
                        mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        cacheMode = WebSettings.LOAD_DEFAULT
                        javaScriptCanOpenWindowsAutomatically = true
                        setSupportMultipleWindows(true)
                        mediaPlaybackRequiresUserGesture = false
                        userAgentString = "$userAgentString GuanLiTong/${BuildConfig.VERSION_NAME}"
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            isForceDarkAllowed = false
                        }
                    }
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    if (forceExpand) setInitialScale(100)

                    webViewClient = object : WebViewClient() {
                        override fun onPageStarted(
                            view: WebView?,
                            url: String?,
                            favicon: android.graphics.Bitmap?,
                        ) {
                            super.onPageStarted(view, url, favicon)
                            progress = 5
                            pageError = null
                            url?.let(onUrlChanged)
                            canGoBack = view?.canGoBack() == true
                            if (forceExpand) view?.evaluateJavascript(FORCE_EXPAND_SCRIPT, null)
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            progress = 100
                            pageShown = true
                            url?.let(onUrlChanged)
                            canGoBack = view?.canGoBack() == true
                            if (auth != null) applyWebCookies(auth, target)
                            if (forceExpand) view?.evaluateJavascript(FORCE_EXPAND_SCRIPT, null)
                        }

                        override fun doUpdateVisitedHistory(
                            view: WebView?,
                            url: String?,
                            isReload: Boolean,
                        ) {
                            super.doUpdateVisitedHistory(view, url, isReload)
                            url?.let(onUrlChanged)
                            canGoBack = view?.canGoBack() == true
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: android.webkit.WebResourceError?,
                        ) {
                            super.onReceivedError(view, request, error)
                            if (request?.isForMainFrame == true) {
                                // 打不开时交给错误态，不再让转圈停在空白页上。
                                pageShown = true
                                pageError = "页面暂时打不开"
                            }
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): Boolean {
                            val uri = request?.url ?: return false
                            val scheme = uri.scheme.orEmpty()
                            if (scheme != "http" && scheme != "https") {
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, uri))
                                }
                                return true
                            }
                            // 同域后续请求靠 Cookie 免登；这里不能重新 loadUrl，
                            // 否则会把官方页面里的 POST 表单变成 GET，直接丢数据。
                            return false
                        }
                    }

                    webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            progress = newProgress
                        }

                        override fun onCreateWindow(
                            view: WebView?,
                            isDialog: Boolean,
                            isUserGesture: Boolean,
                            resultMsg: android.os.Message?,
                        ): Boolean {
                            if (view == null || resultMsg == null) return false
                            val child = WebView(view.context)
                            child.webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    childView: WebView?,
                                    request: WebResourceRequest?,
                                ): Boolean {
                                    val next = request?.url ?: return false
                                    view.loadUrl(next.toString())
                                    child.destroy()
                                    return true
                                }
                            }
                            (resultMsg.obj as WebView.WebViewTransport).webView = child
                            resultMsg.sendToTarget()
                            return true
                        }

                        override fun onShowFileChooser(
                            view: WebView?,
                            callback: ValueCallback<Array<Uri>>?,
                            params: FileChooserParams?,
                        ): Boolean {
                            if (callback == null || params == null) return false
                            fileCallback?.onReceiveValue(null)
                            fileCallback = callback
                            return runCatching {
                                fileLauncher.launch(params.createIntent())
                                true
                            }.getOrDefault(false)
                        }
                    }

                    setDownloadListener { downloadUrl, _, _, _, _ ->
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(downloadUrl)),
                            )
                        }
                    }

                    if (auth != null) applyWebCookies(auth, target)
                    if (auth != null && (target.startsWith(SdgyConst.SERVER))) {
                        loadUrl(target, auth.headers)
                    } else {
                        loadUrl(target)
                    }
                    webView = this
                }
            },
            update = { view ->
                if (webView == null) webView = view
            },
        )

        WebPageLoading(
            loading = progress in 1..99 && pageError == null,
            pageShown = pageShown,
            progress = { progress / 100f },
        )

        if (pageError != null) {
            CenteredMessage(
                text = "页面暂时打不开",
                modifier = Modifier.fillMaxSize(),
                onRetry = {
                    pageError = null
                    webView?.reload()
                },
            )
        }
    }
}

/**
 * CookieManager 一次只认一条 Set-Cookie，三个凭据必须逐条写。
 * 官方 LX=4 会把凭据写到目标站点；这里同样只在 .sdmu.edu.cn 校内站点铺开，
 * 公共站点（如 www.sdmu.edu.cn 新闻页）不接收 token。
 */
private fun applyWebCookies(auth: SdgyWebAuth, target: String) {
    val manager = CookieManager.getInstance()
    val urls = linkedSetOf(SdgyConst.SERVER)
    val uri = runCatching { Uri.parse(target) }.getOrNull()
    val host = uri?.host.orEmpty()
    if (uri != null && (host.endsWith(".sdmu.edu.cn") || host == "sdmu.edu.cn") &&
        !host.startsWith("www.")
    ) {
        urls += "${uri.scheme}://${uri.authority}"
    }
    urls.forEach { url ->
        auth.cookies.forEach { (name, value) ->
            manager.setCookie(url, "$name=$value")
        }
    }
    manager.flush()
}

/**
 * 强制撑开页面：部分页面（督评）依赖「固定高度 + overflow 滚动容器」布局，
 * WebView 里容器高度会被算成 0，中间的题目被裁掉。这里只放宽 html/body 的
 * 高度与滚动，并把高度受限的滚动容器改成 auto，不动 position，避免顶栏/底栏错位。
 */
private const val FORCE_EXPAND_SCRIPT = """
(function(){
  if (window.__gltForceExpand) return;
  // onPageStarted 时新文档可能还没解析出 head，先不置幂等标记，等 onPageFinished 再注入。
  if (!document.head) return;
  window.__gltForceExpand = true;
  var style = document.createElement('style');
  style.textContent = 'html,body{height:auto!important;min-height:100%!important;overflow-y:auto!important}';
  document.head.appendChild(style);
  var nodes = document.querySelectorAll('body *');
  for (var i = 0; i < nodes.length; i++) {
    var el = nodes[i];
    var cs = window.getComputedStyle(el);
    var oy = cs.overflowY;
    if ((oy === 'hidden' || oy === 'auto' || oy === 'scroll') &&
        el.scrollHeight > el.clientHeight + 4) {
      el.style.height = 'auto';
      el.style.maxHeight = 'none';
      el.style.overflowY = 'visible';
    }
    if (cs.contentVisibility === 'auto' || cs.contentVisibility === 'hidden') {
      el.style.contentVisibility = 'visible';
    }
  }
  window.dispatchEvent(new Event('resize'));
})();
"""
