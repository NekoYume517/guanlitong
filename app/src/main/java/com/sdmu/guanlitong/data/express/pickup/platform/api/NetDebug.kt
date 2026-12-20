package com.sdmu.guanlitong.data.express.pickup.platform.api

import okhttp3.Interceptor

/**
 * 快递协议请求的调试拦截器。
 *
 * 这里故意不做任何请求/响应记录：快递平台请求里带有 Cookie、Token、手机号与验证码，
 * 写进 logcat 或导出日志会泄露账号凭据。保留拦截器挂载点只是为了不改动各适配器构造。
 */
object NetDebug {

    val interceptor = Interceptor { chain -> chain.proceed(chain.request()) }
}
