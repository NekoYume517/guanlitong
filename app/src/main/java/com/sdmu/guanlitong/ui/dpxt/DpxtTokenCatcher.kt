package com.sdmu.guanlitong.ui.dpxt

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.sdmu.guanlitong.data.sdgy.SdgyConst
import com.sdmu.guanlitong.data.sdgy.SdgyWebAuth
import kotlinx.coroutines.delay

/**
 * 无界面 WebView：加载 springboard 换票地址，拦截 `/api/yidongduan` 响应里的
 * `accessToken`（JWT）并回传原生。
 *
 * 与官方网页容器同一套免登方式：先把 Access-Token / Unique-Code / AppType 写进请求头和
 * Cookie，服务端经 CAS 换票后跳到督评落地页；落地页的 XHR 里带着 JWT。
 *
 * JWT 只经 [onToken] 回流到内存，不落盘、不打印。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun DpxtTokenCatcher(
    springboardUrl: String,
    auth: SdgyWebAuth,
    onToken: (String) -> Unit,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestOnToken by rememberUpdatedState(onToken)
    val latestOnError by rememberUpdatedState(onError)
    var webView by remember { mutableStateOf<WebView?>(null) }
    val delivered = remember(springboardUrl) { booleanArrayOf(false) }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    fun deliver(token: String) {
        if (token.isBlank() || delivered[0]) return
        delivered[0] = true
        latestOnToken(token)
    }

    DisposableEffect(springboardUrl) {
        onDispose {
            webView?.apply {
                stopLoading()
                loadUrl("about:blank")
                destroy()
            }
            webView = null
        }
    }

    // 落地页是单页应用，可能在任意时刻发起 XHR；周期注入直到拿到 JWT，避免被早期脚本抢先。
    LaunchedEffect(webView, springboardUrl) {
        val view = webView ?: return@LaunchedEffect
        var waited = 0
        while (waited < 30_000 && !delivered[0]) {
            view.evaluateJavascript(HOOK_SCRIPT, null)
            delay(250)
            waited += 250
        }
        if (!delivered[0]) latestOnError("打不开，请连接校园网后重试")
    }

    AndroidView(
        modifier = modifier.width(1.dp).height(1.dp),
        factory = { ctx ->
            WebView(ctx).apply {
                setBackgroundColor(android.graphics.Color.WHITE)
                settings.apply {
                    javaScriptEnabled = true
                    domStorageEnabled = true
                    databaseEnabled = true
                    mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                    cacheMode = WebSettings.LOAD_DEFAULT
                    javaScriptCanOpenWindowsAutomatically = true
                    mediaPlaybackRequiresUserGesture = false
                }
                CookieManager.getInstance().setAcceptCookie(true)
                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                addJavascriptInterface(
                    object {
                        @JavascriptInterface
                        fun postToken(token: String?) {
                            if (token.isNullOrBlank()) return
                            mainHandler.post { deliver(token) }
                        }
                    },
                    "GuanLiTongDpxt",
                )
                webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        super.onPageStarted(view, url, favicon)
                        view?.evaluateJavascript(HOOK_SCRIPT, null)
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        view?.evaluateJavascript(HOOK_SCRIPT, null)
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?,
                    ) {
                        super.onReceivedError(view, request, error)
                        // 换票过程中的 302 取消（net::ERR_ABORTED = -3）是正常现象，
                        // 只有真正的主文档失败才算错误。
                        if (request?.isForMainFrame == true && !delivered[0] &&
                            error?.errorCode != -3
                        ) {
                            latestOnError("打不开，请连接校园网后重试")
                        }
                    }
                }
                applyCredentials(auth, springboardUrl)
                loadUrl(springboardUrl, auth.headers)
                webView = this
            }
        },
        update = { if (webView == null) webView = it },
    )
}

/** 凭据逐条写进 Cookie：CookieManager 一次只认一条 Set-Cookie。 */
private fun applyCredentials(auth: SdgyWebAuth, target: String) {
    val manager = CookieManager.getInstance()
    val urls = linkedSetOf(SdgyConst.SERVER)
    val uri = runCatching { Uri.parse(target) }.getOrNull()
    if (uri != null) urls += "${uri.scheme}://${uri.authority}"
    urls.forEach { url ->
        auth.cookies.forEach { (name, value) -> manager.setCookie(url, "$name=$value") }
    }
    manager.flush()
}

/**
 * 注入脚本：给 fetch / XMLHttpRequest 打补丁，监听 `/api/yidongduan` 的响应，
 * 从中取 `accessToken` 交给原生桥；再兜底扫一遍 localStorage 里像 JWT 的值。
 */
private const val HOOK_SCRIPT = """
(function(){
  if (window.__guanlitongDpxtHook) return;
  window.__guanlitongDpxtHook = true;
  var isJwt = function(t){ return typeof t === 'string' && t.length > 40 && t.split('.').length === 3; };
  var emit = function(t){ if(isJwt(t)){ try { window.GuanLiTongDpxt.postToken(t); } catch(e) {} } };
  var grab = function(txt){ if(!txt) return; try { var j = JSON.parse(txt); var t = j && (j.accessToken || (j.data && j.data.accessToken)); emit(t); } catch(e) {} };
  var of = window.fetch;
  if (of) {
    window.fetch = function(){
      var p = of.apply(this, arguments);
      try {
        var u = arguments[0];
        if (u && typeof u === 'object') { u = u.url; }
        if (String(u).indexOf('/api/yidongduan') >= 0) {
          p.then(function(r){ try { r.clone().text().then(grab); } catch(e) {} });
        }
      } catch(e) {}
      return p;
    };
  }
  var xo = XMLHttpRequest.prototype.open;
  var xs = XMLHttpRequest.prototype.send;
  XMLHttpRequest.prototype.open = function(m, u){ this.__dpxtUrl = u; return xo.apply(this, arguments); };
  XMLHttpRequest.prototype.send = function(){
    var self = this;
    try {
      this.addEventListener('load', function(){
        try { if (String(self.__dpxtUrl).indexOf('/api/yidongduan') >= 0) { grab(self.responseText); } } catch(e) {}
      });
    } catch(e) {}
    return xs.apply(this, arguments);
  };
  var scan = function(){
    try {
      for (var i = 0; i < localStorage.length; i++) {
        var v = localStorage.getItem(localStorage.key(i));
        if (isJwt(v)) { emit(v); }
        if (v && v.length > 10 && v.indexOf('accessToken') >= 0) {
          try { var o = JSON.parse(v); if (o && o.accessToken) { emit(o.accessToken); } } catch(e) {}
        }
      }
    } catch(e) {}
  };
  setTimeout(scan, 1500);
  setTimeout(scan, 4000);
})();
"""
