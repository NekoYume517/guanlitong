package com.sdmu.guanlitong

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import com.sdmu.guanlitong.data.SessionKeeper
import com.sdmu.guanlitong.data.srun.SrunAutoAuthMonitor
import com.sdmu.guanlitong.data.srun.SrunAutoResult
import com.sdmu.guanlitong.service.BrushOverlayManager
import com.sdmu.guanlitong.service.SrunAutoNotifier
import com.sdmu.guanlitong.ui.AppForeground
import com.sdmu.guanlitong.ui.AppRoot
import com.sdmu.guanlitong.ui.CxDeepLink
import com.sdmu.guanlitong.ui.FeatureDeepLink
import com.sdmu.guanlitong.ui.ZhsDeepLink
import com.sdmu.guanlitong.ui.components.StudyBallPresence
import com.sdmu.guanlitong.ui.page.PageRepositoryHolder
import com.sdmu.guanlitong.ui.theme.GuanLiTongTheme
import com.sdmu.guanlitong.widget.refreshDesktopWidgets
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    /** 注册系统网络回调：应用进程存活时响应 Wi-Fi 变化，不启动定时任务。 */
    private var srunAutoAuth: SrunAutoAuthMonitor? = null

    companion object {
        /** 通知深链回现有根页，再开目标，避免在详情上创建第二个 MainActivity。 */
        fun deepLinkIntent(context: android.content.Context): Intent =
            Intent(context, MainActivity::class.java).addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP,
            )
    }

    /** 已有根页时，新交付的通知或小组件 Intent 走这里。 */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // 没有深链参数的 intent（例如签到成功通知）不动 pending，避免吞掉还没消费的路由。
        CxDeepLink.routeOf(intent)?.let { CxDeepLink.pending.value = it }
        FeatureDeepLink.routeOf(intent)?.let { FeatureDeepLink.pending.value = it }
        if (ZhsDeepLink.routeOf(intent)) ZhsDeepLink.pending.value = true
    }

    override fun onResume() {
        super.onResume()
        AppForeground.attach(this)
        // 只有整个 App 从后台回来才恢复全局悬浮窗；应用内切换 Activity 不恢复。
        if (AppForeground.consumeReturnedFromBackground()) {
            BrushOverlayManager.onAppForeground(this)
        }
        // 刷课浮球只挂在当前前台的 Activity 上，避免新旧页交接时出现两个球。
        StudyBallPresence.attach(this)
        refreshDesktopWidgets(this)
        // 三个账号的统一保活：会话失效就自动重登，失败也不退出登录。
        lifecycleScope.launch {
            SessionKeeper.onAppForeground(this@MainActivity)
        }
    }

    override fun onPause() {
        AppForeground.detach(this)
        StudyBallPresence.detach(this)
        super.onPause()
    }

    override fun onDestroy() {
        srunAutoAuth?.dispose()
        srunAutoAuth = null
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 冷启动（savedInstanceState == null）才把启动 Intent 里的深链放进 pending。
        // 旋转/系统恢复时 NavController 恢复旧栈，不再重复解析同一个 Intent，
        // 避免已消费的深链再次跳转、重复记「最近使用」。onNewIntent 始终只处理新交付的 Intent。
        if (savedInstanceState == null) {
            CxDeepLink.pending.value = CxDeepLink.routeOf(intent)
            FeatureDeepLink.pending.value = FeatureDeepLink.routeOf(intent)
            ZhsDeepLink.pending.value = ZhsDeepLink.routeOf(intent)
        }
        // 根页与全屏页订阅同一个仓库实例，保留进程内的账号与设置状态。
        val repository = PageRepositoryHolder.get(applicationContext)
        val refresher = com.sdmu.guanlitong.data.refresh.CacheRefreshService.coordinator(applicationContext)
        lifecycleScope.launch {
            repository.accounts.accounts.collect { accounts ->
                val generation = accounts.entries.joinToString("|") {
                    "${it.key}:${it.value.username.hashCode()}:${it.value.loggedIn}:${it.value.lastLoginAt}"
                }
                refresher.onAccountsChanged(generation)
            }
        }
        if (savedInstanceState == null) {
            lifecycleScope.launch {
                // 等已有保活单飞结束后再取数，避免同一教务会话同时重登/拉取。
                SessionKeeper.onAppForeground(this@MainActivity)
                refresher.prewarmStartup()
            }
        }
        srunAutoAuth = SrunAutoAuthMonitor(applicationContext, lifecycleScope) { result, _ ->
            SrunAutoNotifier.notify(
                this,
                success = result is SrunAutoResult.Success,
                detail = (result as? SrunAutoResult.Failure)?.message.orEmpty(),
            )
        }.also { it.observeSetting() }
        lifecycleScope.launch {
            // 全屏校园网页与主界面共用账号状态；不用强转页面 Context。
            repository.accounts.accounts.collect { srunAutoAuth?.syncSetting() }
        }
        setContent {
            GuanLiTongTheme {
                AppRoot(repository)
            }
        }
    }
}
