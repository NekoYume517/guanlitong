package com.sdmu.guanlitong.ui.navigation

/**
 * 导航决策的纯逻辑，与 NavController 解耦，便于 JVM 测试。
 *
 * 系统返回完全交给官方栈：根 Tab 切换用 `popUpTo(概览)` 弹出其它 Tab，
 * 返回键自然回概览；二级页由系统或页面内部 BackHandler（网页历史优先）处理，
 * AppRoot 不再拦截预测性返回。
 */
object NavPolicy {

    /** 当前目的地是不是根 Tab（底栏只在根 Tab 显示）。 */
    fun isRoot(route: String?): Boolean = route != null && route in Routes.roots

    /** 二级页是否需要真正入栈：当前已在同一路由时不重复压栈。 */
    fun shouldPush(currentRoute: String?, target: String): Boolean = currentRoute != target

    /**
     * 深链落地目标是否合法：根 Tab 直接接受；其它必须是路由表能识别的目的地。
     * 网页/句柄类目的地由专门入口负责，不接受外部字符串直达。
     */
    fun deepLink(route: String?): String? {
        if (route.isNullOrBlank()) return null
        if (route in Routes.roots) return route
        return if (Routes.decode(route) != null) route else null
    }

    /** 仅体测数据页显式携带的回跳标记，在该服务确认登录成功后生效。 */
    fun loginReturnTarget(serviceId: String, returnRoute: String?, loginSucceeded: Boolean): String? {
        if (!loginSucceeded || serviceId != "sportsyun") return null
        val destination = returnRoute?.let(Routes::decode) as? Dest.Sportsyun ?: return null
        return destination.route.takeIf {
            destination.page in setOf(
                com.sdmu.guanlitong.data.SportsyunPage.Current,
                com.sdmu.guanlitong.data.SportsyunPage.History,
                com.sdmu.guanlitong.data.SportsyunPage.Prescription,
                com.sdmu.guanlitong.data.SportsyunPage.Standards,
            )
        }
    }

    /** 根 Tab 点击：当前 Tab 已在栈顶时不入栈，但仍允许弹出它上面的二级页。 */
    fun shouldNavigateRoot(currentRoute: String?, target: String): Boolean {
        require(target in Routes.roots) { "unknown root: $target" }
        return currentRoute != target
    }
}
