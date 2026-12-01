package com.sdmu.guanlitong.ui.settings

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.sdmu.guanlitong.data.llm.DeepSeekAccountApi
import com.sdmu.guanlitong.data.llm.DeepSeekAccountStore
import com.sdmu.guanlitong.data.llm.DeepSeekAttempt
import com.sdmu.guanlitong.data.llm.DeepSeekCallbackServer
import com.sdmu.guanlitong.data.llm.DeepSeekAccountUpsertResult
import com.sdmu.guanlitong.data.llm.DeepSeekLoginUrl
import com.sdmu.guanlitong.data.llm.LlmConfigStore
import com.sdmu.guanlitong.data.llm.DeepSeekLoginUrls
import com.sdmu.guanlitong.data.llm.DeepSeekResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** 普通 Chrome 移动端 UA（不带 `; wv`），平台与 WAF 对 WebView 标识更严格。 */
private const val DEEPSEEK_MOBILE_UA =
    "Mozilla/5.0 (Linux; Android 15; Pixel 9) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

/**
 * 只修光标的幂等脚本：解决 React 受控输入 + 输入法组合事件把光标重置到开头、
 * 导致字符倒序插入的问题。只操作 INPUT/TEXTAREA 的 selection，不读取、不转发任何值，
 * 也不碰 fetch/XHR。
 */
private const val DEEPSEEK_CARET_FIX_JS = """
(function () {
  if (window.__gltCaretFix) return;
  window.__gltCaretFix = true;
  function isField(el) { return !!el && (el.tagName === 'INPUT' || el.tagName === 'TEXTAREA'); }
  function toEnd(el) {
    try {
      if (!isField(el)) return;
      var len = (el.value || '').length;
      el.setSelectionRange(len, len);
    } catch (e) {}
  }
  document.addEventListener('focusin', function (e) {
    var el = e.target;
    if (isField(el)) setTimeout(function () { toEnd(el); }, 0);
  }, true);
  document.addEventListener('beforeinput', function (e) {
    var el = e.target;
    if (!isField(el)) return;
    if (el.selectionStart === 0 && el.selectionEnd === 0 && (el.value || '').length > 0) {
      toEnd(el);
    }
  }, true);
  document.addEventListener('input', function (e) {
    var el = e.target;
    if (!isField(el)) return;
    setTimeout(function () {
      try {
        if (document.activeElement === el && el.selectionStart === 0 && (el.value || '').length > 0) {
          toEnd(el);
        }
      } catch (err) {}
    }, 0);
  }, true);
  document.addEventListener('compositionend', function (e) {
    var el = e.target;
    if (!isField(el)) return;
    setTimeout(function () { toEnd(el); }, 0);
  }, true);
  var style = document.createElement('style');
  style.textContent = 'input,textarea{direction:ltr!important;unicode-bidi:normal!important;text-align:left!important}';
  (document.head || document.documentElement).appendChild(style);
})();
"""

private fun injectCaretFix(view: WebView?) {
    view?.evaluateJavascript(DEEPSEEK_CARET_FIX_JS, null)
}

/**
 * DeepSeek 官方账号登录（DSH PKCE 流程）：
 * 先在本机 127.0.0.1 起一次性回调服务器，用真实端口 auth_init，
 * WebView 只承载授权页；平台跳回 loopback 时由本地服务器接收 code。
 *
 * WebView 不拦截回调 URL、不注册 JS 接口、不注入读取凭据的脚本；
 * token 只在交易所与本地加密存储之间流转，不写日志、不进路由。
 * 系统返回交给 PageActivity，本页不拦截。
 */
@OptIn(ExperimentalMaterial3Api::class)
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun DeepSeekLoginScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val store = remember(context) { DeepSeekAccountStore(context) }
    val configStore = remember(context) { LlmConfigStore(context) }

    var attempt by remember { mutableStateOf<DeepSeekAttempt?>(null) }
    var callbackServer by remember { mutableStateOf<DeepSeekCallbackServer?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var beginLoading by remember { mutableStateOf(true) }
    var exchanging by remember { mutableStateOf(false) }
    var pageLoading by remember { mutableStateOf(true) }
    var finished by remember { mutableStateOf(false) }
    var startKey by remember { mutableIntStateOf(0) }
    var webView by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(startKey) {
        beginLoading = true
        error = null
        exchanging = false
        finished = false
        attempt = null
        callbackServer?.close()
        callbackServer = null

        // 先起监听拿真实端口，再 auth_init；不能只是拼一个没人监听的端口。
        val server = DeepSeekCallbackServer.start()
        if (server == null) {
            error = "无法启动本地回调服务，请重试"
            beginLoading = false
            return@LaunchedEffect
        }
        callbackServer = server

        val current = when (val begun = DeepSeekAccountApi.begin(server.redirectUri)) {
            is DeepSeekResult.Success -> begun.value
            is DeepSeekResult.Failure -> {
                error = begun.message
                server.close()
                callbackServer = null
                beginLoading = false
                return@LaunchedEffect
            }
        }
        attempt = current
        beginLoading = false
        pageLoading = true

        val timeoutMs = if (current.expiresAt > 0) {
            (current.expiresAt - System.currentTimeMillis()).coerceIn(30_000L, 600_000L)
        } else {
            600_000L
        }
        val callback = server.awaitCode(current.state, timeoutMs)
        if (!isActive) return@LaunchedEffect
        callbackServer = null
        when (callback) {
            is DeepSeekResult.Failure -> error = callback.message
            is DeepSeekResult.Success -> {
                exchanging = true
                when (val exchanged = DeepSeekAccountApi.exchange(
                    attempt = current,
                    code = callback.value,
                    deviceId = store.deviceId(),
                )) {
                    is DeepSeekResult.Failure -> {
                        exchanging = false
                        error = exchanged.message
                    }
                    is DeepSeekResult.Success -> {
                        if (!isActive) return@LaunchedEffect
                        val session = exchanged.value
                        val user = session.user
                            ?: (DeepSeekAccountApi.profile(session.token) as? DeepSeekResult.Success)?.value
                        if (store.save(session.token, user)) {
                            val displayName = user?.displayName ?: "官方账号"
                            when (
                                configStore.upsertDeepSeekAccount(
                                    token = session.token,
                                    displayName = displayName,
                                    accountId = user?.id,
                                )
                            ) {
                                DeepSeekAccountUpsertResult.FULL -> Toast.makeText(
                                    context,
                                    "模型配置已满，官方账号已登录但未写入列表",
                                    Toast.LENGTH_LONG,
                                ).show()
                                DeepSeekAccountUpsertResult.ENCRYPTION_FAILED -> Toast.makeText(
                                    context,
                                    "官方账号已登录，但本机安全存储不可用，未写入列表",
                                    Toast.LENGTH_LONG,
                                ).show()
                                DeepSeekAccountUpsertResult.CREATED,
                                DeepSeekAccountUpsertResult.UPDATED,
                                -> Unit
                            }
                            finished = true
                            onBack()
                        } else {
                            exchanging = false
                            error = "本机安全存储不可用，登录凭证未能保存"
                        }
                    }
                }
            }
        }
    }

    fun handleUrl(url: String): Boolean {
        return when (val target = DeepSeekLoginUrls.classify(url, attempt?.redirectUri.orEmpty())) {
            // 本地回调交给 WebView 真正请求回调服务器，App 层不能拦。
            is DeepSeekLoginUrl.Callback -> false
            is DeepSeekLoginUrl.InApp -> false
            is DeepSeekLoginUrl.External -> {
                val uri = runCatching { Uri.parse(target.url) }.getOrNull()
                val scheme = uri?.scheme?.lowercase()
                if (uri != null && (scheme == "http" || scheme == "https")) {
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
                }
                true
            }
        }
    }

    val client = remember(attempt) {
        object : WebViewClient() {
            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?,
            ): Boolean {
                val url = request?.url?.toString() ?: return false
                return handleUrl(url)
            }

            @Deprecated("Deprecated in Java")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean =
                url?.let(::handleUrl) ?: false

            override fun onPageFinished(view: WebView?, url: String?) {
                pageLoading = false
                injectCaretFix(view)
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                injectCaretFix(view)
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                webError: WebResourceError?,
            ) {
                if (request?.isForMainFrame != true) return
                val code = webError?.errorCode ?: -1
                pageLoading = false
                error = "页面加载失败（错误 $code）"
            }

            override fun onReceivedHttpError(
                view: WebView?,
                request: WebResourceRequest?,
                errorResponse: WebResourceResponse?,
            ) {
                if (request?.isForMainFrame != true) return
                val status = errorResponse?.statusCode ?: 0
                if (status < 400) return
                pageLoading = false
                error = "页面加载失败（HTTP $status）"
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            webView?.destroy()
            webView = null
            callbackServer?.close()
            if (!finished) {
                attempt?.let { current ->
                    // best-effort 取消授权，不阻塞页面关闭。
                    CoroutineScope(Dispatchers.IO).launch {
                        DeepSeekAccountApi.cancel(current)
                    }
                }
            }
        }
    }

    fun retry() {
        attempt = null
        error = null
        exchanging = false
        callbackServer?.close()
        callbackServer = null
        startKey += 1
    }

    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text("登录 DeepSeek") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
            )
        },
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            val current = attempt
            when {
                beginLoading -> {
                    Text(
                        text = "正在连接 DeepSeek…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                error != null -> {
                    ErrorPane(
                        message = error.orEmpty(),
                        onRetry = ::retry,
                        onBack = onBack,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
                current != null -> {
                    Column(Modifier.fillMaxSize()) {
                        if (pageLoading || exchanging) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                WebView(ctx).apply {
                                    settings.javaScriptEnabled = true
                                    settings.domStorageEnabled = true
                                    settings.allowFileAccess = false
                                    settings.allowContentAccess = false
                                    settings.userAgentString = DEEPSEEK_MOBILE_UA
                                    CookieManager.getInstance()
                                        .setAcceptThirdPartyCookies(this, true)
                                    webViewClient = client
                                    webChromeClient = object : WebChromeClient() {
                                        override fun onProgressChanged(
                                            view: WebView?,
                                            newProgress: Int,
                                        ) {
                                            pageLoading = newProgress < 100
                                        }
                                    }
                                    webView = this
                                    loadUrl(current.authorizeUrl)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrorPane(
    message: String,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "登录未完成",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(onClick = onRetry) { Text("重试") }
            TextButton(onClick = onBack) { Text("返回") }
            Spacer(Modifier.width(0.dp))
        }
    }
}
