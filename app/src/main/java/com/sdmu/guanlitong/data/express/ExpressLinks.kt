package com.sdmu.guanlitong.data.express

/**
 * 快递 / 电商平台的身份码（取件码）直达入口表。
 *
 * 深链全部来自对各平台官方 App 内部路由的逆向，并参考了 GitHub 上同类开源实现的写法
 * （fengye102/open-pickup-launcher、cjajk/ParcelHub、yimeifun/PickTool）。
 *
 * 平台改版随时可能让某条深链失效：那时只改这张表，不要改启动逻辑。判断顺序见
 * [ExpressLauncher]：逐条试首选深链 → 降级深链 → 网页兜底 → 按包名启动 App 首页。
 *
 * 这里只放公开的 App 入口，不含任何账号、Cookie 或取件码；身份码由目标 App 用当前登录
 * 会话实时生成，本应用拿不到也不保存。
 */
data class ExpressPlatform(
    val id: String,
    val name: String,
    val summary: String,
    /** 目标 App 的包名，按优先级排列；部分平台有新旧两个包名。 */
    val packages: List<String>,
    /** 身份码 / 取件码深链，首选在前，逐条降级。 */
    val deepLinks: List<String>,
    /** 深链全部失败后的网页兜底；空串表示该平台没有可用的网页入口。 */
    val webUrl: String = "",
)

object ExpressLinks {

    val platforms: List<ExpressPlatform> = listOf(
        ExpressPlatform(
            id = "cainiao",
            name = "菜鸟裹裹",
            summary = "驿站身份码",
            packages = listOf("com.cainiao.wireless"),
            deepLinks = listOf(
                "cainiao://desktop/station_code",
            ),
            webUrl = "https://market.m.taobao.com/app/cn-yz/multi-activity/authCode.html?bizEntry=ALIPAY_GUOGUO",
        ),
        ExpressPlatform(
            id = "taobao",
            name = "淘宝",
            summary = "取件码页面",
            packages = listOf("com.taobao.taobao"),
            deepLinks = listOf(
                // 淘宝没有裸身份码 scheme，只能把官方 H5 用 tbopen 包一层。
                "taobao://m.taobao.com/tbopen/index.html?h5Url=https%3A%2F%2Fpages-fast.m.taobao.com%2Fwow%2Fz%2Funiapp%2F1011717%2Flast-mile-fe%2Fend-collect-platform%2Fidentity-code%3Fx-ssr%3Dtrue",
                "tbopen://m.taobao.com/tbopen/index.html?h5Url=https%3A%2F%2Fpages-fast.m.taobao.com%2Fwow%2Fz%2Funiapp%2F1011717%2Flast-mile-fe%2Fend-collect-platform%2Fidentity-code%3Fx-ssr%3Dtrue",
            ),
            webUrl = "https://pages-fast.m.taobao.com/wow/z/uniapp/1011717/last-mile-fe/end-collect-platform/identity-code?x-ssr=true",
        ),
        ExpressPlatform(
            id = "pinduoduo",
            name = "拼多多",
            summary = "取件身份码",
            packages = listOf("com.xunmeng.pinduoduo"),
            deepLinks = listOf(
                // tab=ID_CODE 直接落到「多多取快递」的身份码页；后面的参数越少越通用。
                "pinduoduo://com.xunmeng.pinduoduo/mdkd/package?tab=ID_CODE&entry_source=11&refer_page_name=login&refer_page_sn=10169",
                "pinduoduo://com.xunmeng.pinduoduo/mdkd/package?tab=ID_CODE&entry_source=11",
                "pinduoduo://com.xunmeng.pinduoduo/mdkd/package",
            ),
            webUrl = "https://m.pinduoduo.net/mdkd/package?entry_source=18&extra_params=from_wx_jump%3D1&p_channel=0",
        ),
        ExpressPlatform(
            id = "jd",
            name = "京东",
            summary = "出库码",
            packages = listOf("com.jingdong.app.mall"),
            deepLinks = listOf(
                "openjd://virtual?params=%7B%22category%22%3A%22jump%22%2C%22des%22%3A%22express%2Fidentity_code%22%7D",
            ),
            webUrl = "https://order.jd.com/center/list.action",
        ),
        ExpressPlatform(
            id = "sf",
            name = "顺丰",
            summary = "打开顺丰 App",
            packages = listOf("com.sf.activity", "com.sfexpress.activity"),
            // 顺丰没有公开的身份码深链，只能拉起 App 由用户自己进去出示。
            deepLinks = listOf(
                "sf-express://",
                "sfexpress://",
            ),
            webUrl = "",
        ),
    )

    fun byId(id: String): ExpressPlatform? = platforms.firstOrNull { it.id == id }
}
