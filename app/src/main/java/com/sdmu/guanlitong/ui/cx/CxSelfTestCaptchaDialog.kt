package com.sdmu.guanlitong.ui.cx

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sdmu.guanlitong.data.cx.CxApi
import com.sdmu.guanlitong.data.cx.CxSession

/**
 * 自测入口的官方验证码。
 *
 * 只做一件事：用当前账号的 Cookie 与 UA 打开官方页面，由用户**亲自**完成
 * 滑动/点选验证；拦截跳转里的一次性 `captchavalidate` 后关闭。不做任何行为
 * 模拟，也不读取验证码图像。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CxSelfTestCaptchaDialog(
    url: String,
    session: CxSession,
    onValidate: (String) -> Unit,
    onPreviewUrl: (String) -> Unit = {},
    onDismiss: () -> Unit,
) {
    var webView by remember { mutableStateOf<WebView?>(null) }
    var delivered by remember { mutableStateOf(false) }
    var previewCaptured by remember { mutableStateOf(false) }
    var zoomPercent by remember { mutableIntStateOf(DEFAULT_ZOOM_PERCENT) }

    fun capturePreview(rawUrl: String): Boolean {
        if (previewCaptured) return false
        val looksPreview = rawUrl.contains("/exam/preview") ||
            rawUrl.contains("/exam/phone/preview") ||
            rawUrl.contains("/exam-ans/mooc2/exam/preview") ||
            (rawUrl.contains("preview?") && rawUrl.contains("examRelationId="))
        if (!looksPreview) return false
        previewCaptured = true
        onPreviewUrl(rawUrl)
        return true
    }

    fun applyZoom(percent: Int) {
        zoomPercent = percent.coerceIn(MIN_ZOOM_PERCENT, MAX_ZOOM_PERCENT)
        webView?.evaluateJavascript(
            "document.documentElement.style.zoom='${zoomPercent / 100.0}';",
            null,
        )
    }

    fun deliver(rawUrl: String): Boolean {
        val token = runCatching {
            Uri.parse(rawUrl).getQueryParameter("captchavalidate")
        }.getOrNull().orEmpty()
        if (token.isBlank() || delivered) return false
        delivered = true
        // Uri.getQueryParameter 已经解码一次；再解会把 token 里的 "+" 变成空格。
        onValidate(token)
        // 不拦截跳转：让页面带着 token 继续进入答题页，随后再触发「整卷浏览」。
        return false
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { webView?.destroy() }
            webView = null
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    Text(
                        "学习通安全验证",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 4.dp),
                    )
                    TextButton(onClick = { applyZoom(zoomPercent - ZOOM_STEP) }) {
                        Text("A−")
                    }
                    Text(
                        "$zoomPercent%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(onClick = { applyZoom(zoomPercent + ZOOM_STEP) }) {
                        Text("A+")
                    }
                    TextButton(onClick = onDismiss) { Text("取消") }
                }
                Text(
                    "页面若仍偏大，可用 A− / A+ 调整整页缩放，完成验证后会自动继续。",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp),
                )
                AndroidView(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    factory = { context ->
                        WebView(context).apply {
                            @SuppressLint("SetJavaScriptEnabled")
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.userAgentString = CxApi.MOBILE_UA
                            // 手机宽度排版，避免考试验证页按桌面宽度把字撑得巨大。
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.textZoom = 100
                            settings.setSupportZoom(true)
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            // 页面自身常用于考试页的固定宽度/超大字，先按 50% 初始缩放。
                            setInitialScale(INITIAL_SCALE_PERCENT)
                            CookieManager.getInstance().apply {
                                setAcceptCookie(true)
                                for ((key, value) in session.cookies) {
                                    for (host in COOKIE_HOSTS) {
                                        setCookie(host, "$key=$value")
                                    }
                                }
                                flush()
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(
                                    view: WebView,
                                    request: android.webkit.WebResourceRequest,
                                ): Boolean {
                                    val target = request.url.toString()
                                    if (capturePreview(target)) return true
                                    deliver(target)
                                    return false
                                }

                                @Deprecated("Deprecated in Java")
                                override fun shouldOverrideUrlLoading(
                                    view: WebView,
                                    url: String,
                                ): Boolean {
                                    if (capturePreview(url)) return true
                                    deliver(url)
                                    return false
                                }

                                override fun onPageFinished(view: WebView, url: String) {
                                    // 有些考试页没有 viewport meta，按桌面宽度渲染会字巨大。
                                    // 只补 viewport 与图片/容器宽度，不改验证码控件本身。
                                    view.evaluateJavascript(VIEWPORT_SCRIPT, null)
                                    view.evaluateJavascript(CAPTCHA_FOCUS_SCRIPT, null)
                                    view.evaluateJavascript(
                                        "document.documentElement.style.zoom='" +
                                            "${DEFAULT_ZOOM_PERCENT / 100.0}';",
                                        null,
                                    )
                                    if (capturePreview(url)) return
                                    deliver(url)
                                    // 答题页加载后自动点击「整卷浏览」，捕获 preview 跳转。
                                    view.evaluateJavascript(PREVIEW_CLICK_SCRIPT, null)
                                }
                            }
                            loadUrl(url)
                            webView = this
                        }
                    },
                )
            }
        }
    }
}

/**
 * 只在页面缺 viewport 或元素超宽时兜底；不碰验证码/考试按钮自身的事件与布局。
 */
private const val VIEWPORT_SCRIPT = """
(function() {
  var head = document.head || document.getElementsByTagName('head')[0];
  if (!head) return;
  var meta = document.querySelector('meta[name="viewport"]');
  if (!meta) {
    meta = document.createElement('meta');
    meta.setAttribute('name', 'viewport');
    head.appendChild(meta);
  }
  meta.setAttribute('content',
    'width=device-width, initial-scale=1.0, maximum-scale=3.0, user-scalable=yes');
  var style = document.createElement('style');
  style.innerHTML =
    'html,body{max-width:100%!important;overflow-x:auto!important;}' +
    'img,video{max-width:100%!important;height:auto!important;}' +
    'table{max-width:100%!important;}';
  head.appendChild(style);
})();
"""

/**
 * 考试须知通常是整页最大的一块；只把说明/考试信息折叠，保留「我已阅读」和
 * 「开始考试」按钮，点击后官方验证码会以弹层出现。绝不改验证码控件本身。
 */
private const val CAPTCHA_FOCUS_SCRIPT = """
(function() {
  var head = document.head || document.getElementsByTagName('head')[0];
  if (!head) return;
  var style = document.createElement('style');
  style.innerHTML =
    '.examNotesRich,.marTop25,.exam_descrip,.examinfo,.info{display:none!important;}' +
    'body{background:#fff!important;}';
  head.appendChild(style);
})();
"""

/** 答题页出现后自动点「整卷浏览」；捕获跳转 URL 后交给原生 exam.load 路线。 */
private const val PREVIEW_CLICK_SCRIPT = """
(function() {
  if (window.__cxPreviewClicked) return;
  var el = document.getElementById('topreview1') || document.getElementById('topreview2')
      || document.querySelector('.topreview');
  if (el) { window.__cxPreviewClicked = true; el.click(); return; }
  if (typeof topreview === 'function') { window.__cxPreviewClicked = true; topreview(); return; }
  var nodes = document.querySelectorAll('a,div,span,button');
  for (var i = 0; i < nodes.length; i++) {
    if ((nodes[i].innerText || '').indexOf('整卷浏览') >= 0) {
      window.__cxPreviewClicked = true; nodes[i].click(); return;
    }
  }
})();
"""

private const val DEFAULT_ZOOM_PERCENT = 60
private const val MIN_ZOOM_PERCENT = 30
private const val MAX_ZOOM_PERCENT = 150
private const val ZOOM_STEP = 10
private const val INITIAL_SCALE_PERCENT = 50

private val COOKIE_HOSTS = listOf(
    "https://mooc1-2.chaoxing.com",
    "https://mooc1.chaoxing.com",
    "https://mooc1-1.chaoxing.com",
    "https://mooc1-api.chaoxing.com",
    "https://mooc2-ans.chaoxing.com",
    "https://captcha.chaoxing.com",
    "https://data-xxt.aichaoxing.com",
)