package com.sdmu.guanlitong.data.llm

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.util.concurrent.atomic.AtomicBoolean

sealed interface DeepSeekCallbackParse {
    data class Success(val code: String) : DeepSeekCallbackParse

    /** 只用于本地 400 与错误面板，不包含 code/state 原文。 */
    data class Invalid(val reason: String) : DeepSeekCallbackParse
}

const val DEEPSEEK_CALLBACK_PATH = "/oauth/callback"

/**
 * 纯解析回调请求行；只认一次 `GET /oauth/callback`，
 * code/state 必须各出现一次，state 与本次 attempt 等长并常量时间比较。
 */
fun parseCallbackRequest(
    requestLine: String,
    expectedState: String,
): DeepSeekCallbackParse {
    val parts = requestLine.trim().split(Regex("\\s+"))
    if (parts.size < 3) return DeepSeekCallbackParse.Invalid("请求格式无效")
    if (parts[0] != "GET") return DeepSeekCallbackParse.Invalid("请求方法不支持")

    val target = parts[1]
    if (target.substringBefore('?') != DEEPSEEK_CALLBACK_PATH) {
        return DeepSeekCallbackParse.Invalid("回调路径不匹配")
    }
    val query = target.substringAfter('?', "")
    if (query.isEmpty()) return DeepSeekCallbackParse.Invalid("缺少回调参数")

    val pairs = query.split('&').mapNotNull { part ->
        val index = part.indexOf('=')
        if (index <= 0) return@mapNotNull null
        decode(part.substring(0, index)) to decode(part.substring(index + 1))
    }
    val codes = pairs.filter { it.first == "code" }.map { it.second }
    val states = pairs.filter { it.first == "state" }.map { it.second }
    if (codes.size != 1) return DeepSeekCallbackParse.Invalid("授权码缺失或重复")
    if (states.size != 1) return DeepSeekCallbackParse.Invalid("state 缺失或重复")

    val code = codes[0]
    if (code.isEmpty()) return DeepSeekCallbackParse.Invalid("授权码为空")
    val state = states[0]
    if (state.length != expectedState.length ||
        !constantTimeEquals(state, expectedState)
    ) {
        return DeepSeekCallbackParse.Invalid("state 校验失败")
    }
    return DeepSeekCallbackParse.Success(code)
}

private fun constantTimeEquals(left: String, right: String): Boolean {
    val a = left.toByteArray(Charsets.UTF_8)
    val b = right.toByteArray(Charsets.UTF_8)
    if (a.size != b.size) return false
    var diff = 0
    for (i in a.indices) diff = diff or (a[i].toInt() xor b[i].toInt())
    return diff == 0
}

private fun decode(value: String): String =
    runCatching { URLDecoder.decode(value, "UTF-8") }.getOrDefault(value)

/**
 * 只绑定 127.0.0.1 的一次性回调服务器。
 *
 * 必须先用 [start] 拿到真实端口、拼出 redirect_uri 再发 auth_init；
 * 只接受一次 GET，处理完立即关闭，不对外监听、不打印 code/state。
 */
class DeepSeekCallbackServer private constructor(
    private val socket: ServerSocket,
) {
    val port: Int = socket.localPort
    val redirectUri: String = "http://127.0.0.1:$port$DEEPSEEK_CALLBACK_PATH"

    private val closed = AtomicBoolean(false)

    suspend fun awaitCode(
        expectedState: String,
        timeoutMs: Long,
    ): DeepSeekResult<String> = withContext(Dispatchers.IO) {
        try {
            socket.soTimeout = timeoutMs.coerceIn(1_000L, 600_000L).toInt()
            val client = socket.accept()
            client.use { conn ->
                conn.soTimeout = 10_000
                val reader = conn.getInputStream().bufferedReader(Charsets.UTF_8)
                val requestLine = reader.readLine().orEmpty()
                // 读完请求头即可，不读取、不记录任何 query 内容。
                while (true) {
                    val line = reader.readLine() ?: break
                    if (line.isEmpty()) break
                }
                when (val parsed = parseCallbackRequest(requestLine, expectedState)) {
                    is DeepSeekCallbackParse.Invalid -> {
                        respond(conn, 400, ERROR_HTML)
                        DeepSeekResult.Failure(parsed.reason)
                    }
                    is DeepSeekCallbackParse.Success -> {
                        respond(conn, 200, SUCCESS_HTML)
                        DeepSeekResult.Success(parsed.code)
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SocketTimeoutException) {
            DeepSeekResult.Failure("登录超时，请重试")
        } catch (t: Throwable) {
            DeepSeekResult.Failure("登录已取消")
        } finally {
            close()
        }
    }

    fun close() {
        if (closed.compareAndSet(false, true)) {
            runCatching { socket.close() }
        }
    }

    private fun respond(conn: Socket, status: Int, html: String) {
        val body = html.toByteArray(Charsets.UTF_8)
        val reason = if (status == 200) "OK" else "Bad Request"
        val header = buildString {
            append("HTTP/1.1 ").append(status).append(' ').append(reason).append("\r\n")
            append("Content-Type: text/html; charset=utf-8\r\n")
            append("Content-Length: ").append(body.size).append("\r\n")
            append("Connection: close\r\n\r\n")
        }.toByteArray(Charsets.UTF_8)
        runCatching {
            val out = conn.getOutputStream()
            out.write(header)
            out.write(body)
            out.flush()
        }
    }

    companion object {
        fun start(): DeepSeekCallbackServer? = runCatching {
            val socket = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
            DeepSeekCallbackServer(socket)
        }.getOrNull()

        private const val SUCCESS_HTML =
            "<!doctype html><meta charset=\"utf-8\"><title>登录完成</title>" +
                "<p>登录完成，可以关闭此标签页。</p>"
        private const val ERROR_HTML =
            "<!doctype html><meta charset=\"utf-8\"><title>登录失败</title>" +
                "<p>登录回调无效，请回到 App 重试。</p>"
    }
}