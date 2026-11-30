package com.sdmu.guanlitong.ui.navigation

import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination

/**
 * 导航原语，全 App 只有一个 NavController：
 * - [open]：二级页入栈（幂等由 [NavPolicy.shouldPush] 判断）；
 * - [selectRoot]：根 Tab 用官方 saveState/restoreState 保留各 Tab 滚动与子状态；
 * - [openDeepLink]：通知/小组件落地，清到概览再压目标，返回键回概览；
 * - [popOrExit]：弹栈，栈空时返回 false 由系统退出 Activity。
 *
 * 决策逻辑在 [NavPolicy]，这里只负责调用 NavController。
 */
class NavActions(private val navController: NavController) {

    /**
     * 二级页入栈。
     *
     * 不使用 `launchSingleTop`：2.10.2 的 singleTop 只比较同一 NavDestination，
     * 与参数无关——在「网页 A」上开「网页 B」会把 A 顶掉，系统返回跳过 A。
     * 这里改为普通 navigate：参数不同就产生独立 entry，返回栈完整。
     * 「同目标同参数不重复入栈」由调用方按真实栈顶路由判断（见 AppRoot.goForward）。
     */
    fun open(route: String) {
        navController.navigate(route)
    }

    /**
     * 根 Tab：弹出目标 Tab 之上的页面；已在该 Tab 时不做任何事（不重建、不丢滚动）。
     * saveState/restoreState 保留各 Tab 状态；popUpTo(概览) 保证返回键回概览。
     */
    fun selectRoot(root: String) {
        require(root in Routes.roots) { "unknown root: $root" }
        if (navController.currentDestination?.route == root) return
        navController.navigate(root) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    /** 深链：目标是根 Tab 时等价于 [selectRoot]；否则清到概览再压目标。 */
    fun openDeepLink(route: String) {
        if (route in Routes.roots) {
            selectRoot(route)
            return
        }
        navController.navigate(route) {
            popUpTo(Routes.OVERVIEW) { inclusive = false }
            launchSingleTop = true
        }
    }

    /** 返回：有上一页就弹栈；栈空时返回 false，由系统 finish Activity。 */
    fun popOrExit(): Boolean {
        if (navController.previousBackStackEntry != null) {
            return navController.popBackStack()
        }
        return false
    }
}
