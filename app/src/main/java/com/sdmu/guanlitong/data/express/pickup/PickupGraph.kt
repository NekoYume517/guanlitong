package com.sdmu.guanlitong.data.express.pickup

import android.content.Context
import com.sdmu.guanlitong.data.express.pickup.model.Platform
import com.sdmu.guanlitong.data.express.pickup.platform.api.PlatformAdapter
import com.sdmu.guanlitong.data.express.pickup.platform.jd.JdAdapter
import com.sdmu.guanlitong.data.express.pickup.platform.pdd.PddAdapter
import com.sdmu.guanlitong.data.express.pickup.platform.pdd.PddAntiContent
import com.sdmu.guanlitong.data.express.pickup.platform.pdd.PddQrClient
import com.sdmu.guanlitong.data.express.pickup.platform.ryll.RyllAdapter
import com.sdmu.guanlitong.data.express.pickup.platform.sf.SfAdapter
import com.sdmu.guanlitong.data.express.pickup.platform.taobao.TaobaoAdapter
import com.sdmu.guanlitong.data.express.pickup.storage.CredentialStore

/**
 * 快递助手模块的手写依赖图（全 App 不引入 DI 框架）。
 *
 * 生命周期与进程一致；在页面首次组合时用 applicationContext 初始化一次即可。
 */
object PickupGraph {

    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        if (appContext == null) appContext = context.applicationContext
    }

    private fun ctx(): Context = appContext
        ?: error("PickupGraph 未初始化：应在页面创建时调用 PickupGraph.init(context)")

    val credentials: CredentialStore by lazy { CredentialStore(ctx()) }

    val antiContent: PddAntiContent by lazy { PddAntiContent(ctx()) }

    val pdd: PddAdapter by lazy { PddAdapter(antiContent) }
    val taobao: TaobaoAdapter by lazy { TaobaoAdapter() }
    val jd: JdAdapter by lazy { JdAdapter() }
    val sf: SfAdapter by lazy {
        SfAdapter(
            onCookieRefreshed = { newCookie ->
                session.updateTokenQuietly(Platform.SF, newCookie)
            },
            onStaticSeg = { seg ->
                session.updateExtraQuietly(Platform.SF, "staticSeg", seg)
            },
        )
    }
    val ryll: RyllAdapter by lazy {
        RyllAdapter(onPinFetched = { pin ->
            session.updateExtraQuietly(Platform.RYLL, "pin", pin)
        })
    }

    val registry: PlatformRegistry by lazy {
        PlatformRegistry(
            mapOf<Platform, PlatformAdapter>(
                Platform.PDD to pdd,
                Platform.TAOBAO to taobao,
                Platform.JD to jd,
                Platform.SF to sf,
                Platform.RYLL to ryll,
            ),
        )
    }

    val session: SessionRepository by lazy { SessionRepository(credentials) }

    val pddQrClient: PddQrClient by lazy { PddQrClient(antiContent) }

    fun appContextOrNull(): Context? = appContext
}
