package com.sdmu.guanlitong.data.express.pickup.platform.api

import android.util.Log
import com.sdmu.guanlitong.BuildConfig

/**
 * 快递助手模块日志入口。
 *
 * 只记录流程与错误信息，绝不打印 Cookie、Token、手机号、验证码或请求体。
 * 保留内存环方便调试页查看，但不会把敏感字段写进去。
 */
object PickupLog {

    private const val TAG = "ExpressPickup"
    private const val CAP = 400

    private val lines = ArrayDeque<String>(CAP)

    @Synchronized
    fun dump(): String = lines.joinToString("\n")

    @Synchronized
    fun clear() = lines.clear()

    fun d(tag: String, msg: String) = record("D", tag, msg, null)

    fun i(tag: String, msg: String) = record("I", tag, msg, null)

    fun w(tag: String, msg: String, err: Throwable? = null) = record("W", tag, msg, err)

    fun e(tag: String, msg: String, err: Throwable? = null) = record("E", tag, msg, err)

    private fun record(level: String, tag: String, msg: String, err: Throwable?) {
        val line = buildString {
            append(level).append('/').append(tag).append(": ").append(msg)
            err?.let { append("  !! ").append(it.javaClass.simpleName).append(": ").append(it.message) }
        }
        synchronized(lines) {
            if (lines.size >= CAP) lines.removeFirst()
            lines.addLast(line)
        }
        // 内存环保留，但 release 包不把协议流程写进 logcat，避免第三方日志读取到运行细节。
        if (BuildConfig.DEBUG) {
            when (level) {
                "D" -> Log.d("$TAG/$tag", msg)
                "W" -> Log.w("$TAG/$tag", msg, err)
                "E" -> Log.e("$TAG/$tag", msg, err)
                else -> Log.i("$TAG/$tag", msg)
            }
        }
    }
}
