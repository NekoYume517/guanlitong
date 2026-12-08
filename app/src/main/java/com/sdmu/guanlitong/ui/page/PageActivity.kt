package com.sdmu.guanlitong.ui.page

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.lifecycleScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.sdmu.guanlitong.data.AppRepository
import com.sdmu.guanlitong.ui.AppForeground
import com.sdmu.guanlitong.ui.isForegroundActivity
import com.sdmu.guanlitong.service.BrushOverlayManager
import com.sdmu.guanlitong.ui.components.BrushBallHost
import com.sdmu.guanlitong.ui.components.BrushBallOpenGuard
import com.sdmu.guanlitong.ui.components.StudyBallPresence
import com.sdmu.guanlitong.ui.zhs.ZhsReloginDialog
import com.sdmu.guanlitong.ui.components.brushTaskRoute
import com.sdmu.guanlitong.ui.theme.GuanLiTongTheme
import kotlinx.coroutines.launch

/**
 * 全屏页面的统一 Activity 容器：每个功能/详情/账号/网页都是 task 栈里的一个实例，
 * 系统返回手势与窗口动画（含 Android 16 预测性返回）由 Android 自己绘制。
 * 页面切换使用系统默认转场，不做自定义窗口动画。
 *
 * - 非导出、standard 启动模式：每次打开都是新实例，返回即 finish，回到真实来源；
 * - Intent 只带路由字符串（稳定 ID / 受控枚举 / 不透明句柄），不放课程对象、登录 URL、Token；
 * - 内容由 [PageScreens] 按路由模板解析；无法安全恢复时 finish 回来源，不留空页。
 */
class PageActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // 系统可能在新进程直接恢复栈顶全屏页，不能依赖 MainActivity 已启动。
        PageRepositoryHolder.get(applicationContext)
        val route = intent.getStringExtra(EXTRA_ROUTE)
        if (route.isNullOrBlank()) {
            finish()
            return
        }
        // 点开功能时先尝试恢复该服务登录态（最多 3 次），页面取数时就不必先吃一次 401。
        lifecycleScope.launch {
            runCatching {
                com.sdmu.guanlitong.data.AutoLogin.ensureForRoute(
                    applicationContext,
                    route,
                    com.sdmu.guanlitong.data.AutoLoginTrigger.FeatureClick,
                )
            }
        }
        setContent {
            GuanLiTongTheme {
                PageBody(route)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        AppForeground.attach(this)
        // 只有整个 App 从后台回来才恢复全局悬浮窗；应用内切换 Activity 不恢复。
        if (AppForeground.consumeReturnedFromBackground()) {
            BrushOverlayManager.onAppForeground(this)
        }
        StudyBallPresence.attach(this)
    }

    override fun onPause() {
        StudyBallPresence.detach(this)
        AppForeground.detach(this)
        super.onPause()
    }

    companion object {
        const val EXTRA_ROUTE = "page_route"

        fun intent(context: Context, route: String): Intent =
            Intent(context, PageActivity::class.java).apply { putExtra(EXTRA_ROUTE, route) }

        /** 打开全屏页面：新实例入 task 栈，系统负责返回与默认转场。 */
        fun start(context: Context, route: String) {
            context.startActivity(intent(context, route))
        }

        /** 显式业务替换：当前页用新页替换自己，返回不再回到已失效的页面。 */
        fun replace(activity: ComponentActivity, route: String) {
            activity.startActivity(intent(activity, route))
            activity.finish()
        }
    }
}

@Composable
private fun PageBody(route: String) {
    val activity = LocalContext.current as ComponentActivity
    val content = remember(route, activity) { PageScreens.resolve(route, PageNavigator(activity)) }
    if (content == null) {
        // 路由无法识别/无法安全恢复：回来源。
        LaunchedEffect(route) { activity.finish() }
        Box(Modifier.fillMaxSize())
    } else {
        // 全屏页同样挂刷课浮球：与根页共用一份位置/收起状态，切换不闪断。
        Box(Modifier.fillMaxSize()) {
            content()
            BrushBallHost(
                onOpenTask = { task ->
                    val target = brushTaskRoute(activity, task)
                    // 已经在同一个任务页（同路径，忽略 query）：再点球什么都不做，避免无限叠页。
                    if (target != null &&
                        !BrushBallOpenGuard.isSamePage(route, target) &&
                        BrushBallOpenGuard.allow(android.os.SystemClock.uptimeMillis())
                    ) {
                        PageActivity.start(activity, target)
                    }
                },
            )
        }
    }
    // 全局知到重登弹窗只由当前前台 Activity 渲染；否则会由后台 MainActivity 弹出。
    if (isForegroundActivity()) ZhsReloginDialog()
}

/** 全屏页面的导航出口：前进开新 Activity，返回 finish 自己。 */
class PageNavigator(val activity: ComponentActivity) {
    val context: Context get() = activity

    /** 插件路由交给宿主预声明的插件 Activity；其它路由仍走 PageActivity。 */
    fun open(route: String) {
        if (com.sdmu.guanlitong.plugin.PluginNavigator.open(activity, route)) return
        PageActivity.start(activity, route)
    }

    fun back() = activity.finish()

    fun replace(route: String) = PageActivity.replace(activity, route)
}

/** 根页和全屏页共用进程内仓库，任一 Activity 都可独立初始化。 */
object PageRepositoryHolder {
    @Volatile
    private var instance: AppRepository? = null

    fun get(context: Context): AppRepository = instance ?: synchronized(this) {
        instance ?: run {
            // 插件入口必须先注册进 EntryRegistry，再创建依赖功能目录的仓库。
            com.sdmu.guanlitong.plugin.PluginBootstrap.install(context.applicationContext)
            AppRepository(context.applicationContext).also { instance = it }
        }
    }
}
