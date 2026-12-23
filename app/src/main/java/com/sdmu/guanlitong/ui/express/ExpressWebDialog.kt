package com.sdmu.guanlitong.ui.express

import android.annotation.SuppressLint
import android.graphics.Color
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay

/**
 * 淘宝安全验证 / 完整网页登录、拼多多二次验证网页共用的 WebView 对话框。
 *
 * 不注入任何 JS 读取页面内容，只在 CookieManager 里等待目标平台下发的登录 Cookie；
 * 命中后把 Cookie 头交回控制器完成协议收尾。Cookie 不打印日志。
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun ExpressWebDialog(
    dialog: ExpressWebDialog,
    onDetect: (cookieHeader: String) -> Boolean,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .height(560.dp),
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surface,
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = dialog.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onDismiss) { Text("关闭") }
                }
                Box(Modifier.fillMaxWidth().weight(1f)) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                setBackgroundColor(Color.WHITE)
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.userAgentString = settings.userAgentString.replace("; wv", "")
                                val cm = CookieManager.getInstance()
                                cm.setAcceptCookie(true)
                                cm.setAcceptThirdPartyCookies(this, true)
                                for ((url, cookie) in dialog.presetCookies) {
                                    cm.setCookie(url, cookie)
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun onPageFinished(view: WebView, url: String) {
                                        cm.flush()
                                    }
                                }
                                loadUrl(dialog.url)
                            }
                        },
                    )
                }
            }
        }
    }

    LaunchedEffect(dialog, dialog.kind) {
        val cm = CookieManager.getInstance()
        val urls = dialog.probeUrls.ifEmpty { listOf(dialog.url) }
        while (true) {
            delay(700)
            val all = linkedMapOf<String, String>()
            for (url in urls) {
                val header = cm.getCookie(url).orEmpty()
                for (part in header.split(';')) {
                    val kv = part.trim()
                    val idx = kv.indexOf('=')
                    if (idx > 0) {
                        val k = kv.substring(0, idx).trim()
                        val v = kv.substring(idx + 1).trim()
                        if (v.isNotEmpty()) all[k] = v
                    }
                }
            }
            if (all.isEmpty()) continue
            val accepted = when (dialog.kind) {
                WebKind.TAOBAO_RISK, WebKind.TAOBAO_FULL_LOGIN ->
                    all.containsKey("cookie2") || all.containsKey("unb")
                WebKind.PDD_VERIFY -> all.containsKey("PDDAccessToken")
                else -> false
            }
            if (accepted) {
                val header = all.entries.joinToString("; ") { "${it.key}=${it.value}" }
                if (onDetect(header)) break
            }
        }
    }
}
