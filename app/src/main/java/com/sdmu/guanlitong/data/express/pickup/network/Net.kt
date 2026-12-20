package com.sdmu.guanlitong.data.express.pickup.network

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * 快递模块共享的 OkHttp 基础配置。各平台客户端在此基础上自行追加超时或 Cookie 处理。
 * 不挂请求体日志拦截器，避免 Cookie、Token、手机号写入日志。
 */
object Net {
    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
