package com.sdmu.guanlitong.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.cx.CxCourse
import com.sdmu.guanlitong.data.cx.CxCourseIndex
import com.sdmu.guanlitong.data.cx.CxCredStore
import com.sdmu.guanlitong.data.cx.CxDocTaskStatus
import com.sdmu.guanlitong.service.BrushTaskRegistry
import com.sdmu.guanlitong.service.BrushTaskRoutes
import com.sdmu.guanlitong.service.BrushTaskSnapshot
import com.sdmu.guanlitong.ui.navigation.Routes

/**
 * 当前哪个 Activity 拥有刷课浮球。
 *
 * MainActivity 与每个 PageActivity 在 onResume 挂载自己、onPause 摘掉自己；
 * 浮球只在「最后 resume 的那个 Activity」的组合里渲染，所以 Activity 切换时
 * 不会出现两个球。状态只是进程内 Compose 状态，进程被杀后不保留（符合要求）。
 */
object StudyBallPresence {

    private var current by mutableStateOf<Activity?>(null)

    /** 组合里读它：owner 变化会触发重组，旧 Activity 的球立即消失。 */
    val owner: Activity? get() = current

    fun attach(activity: Activity) {
        if (current !== activity) current = activity
    }

    fun detach(activity: Activity) {
        if (current === activity) current = null
    }
}

/**
 * 跨 Activity 的刷课浮球宿主：放在每个 Activity 的 Compose 内容最上层即可。
 *
 * - 只有 [StudyBallPresence.owner] 是本 Activity 时才渲染，避免双球；
 * - 透明区域不拦截触摸（Compose 命中测试只命中球体上的 pointerInput），
 *   因此页面其余部分照常可点；
 * - 自动套 [WindowInsets.safeDrawing]，避开状态栏/导航栏/挖孔；
 * - 根页底栏由调用方通过 [bottomAvoid] 让出。
 */
@Composable
fun BrushBallHost(
    onOpenTask: (BrushTaskSnapshot) -> Unit,
    bottomAvoid: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    val activity = LocalContext.current.findActivity()
    val currentOwner = StudyBallPresence.owner
    if (activity == null || currentOwner !== activity) return
    val tasks by BrushTaskRegistry.tasks.collectAsState()
    if (tasks.isEmpty()) return
    val latestOnOpenTask = rememberUpdatedState(onOpenTask)
    BrushTaskBall(
        tasks = tasks,
        onOpenTask = { task -> latestOnOpenTask.value(task) },
        modifier = modifier.windowInsetsPadding(WindowInsets.safeDrawing),
        bottomAvoid = bottomAvoid,
        controller = StudyBallSlot.controller,
    )
}

/**
 * 刷课任务 → 全屏页路由。MainActivity 与 PageActivity 共用，保证点球后进的是同一个页面。
 *
 * 学习通课件任务需要课程名片：只存进程内 [CxCourseIndex]（路由只带 courseId/clazzId），
 * 拿不到当前会话或课程上下文时返回 null，由调用方忽略这次点击。
 */
fun brushTaskRoute(context: Context, task: BrushTaskSnapshot): String? = when (task.route) {
    BrushTaskRoutes.CX_STUDY -> Routes.CX_STUDY
    BrushTaskRoutes.ZHS_STUDY -> Routes.ZHS_STUDY
    BrushTaskRoutes.CX_MATERIAL -> {
        val courseContext = CxDocTaskStatus.state.value.course ?: return null
        val target = CxCourse(
            courseId = courseContext.courseId,
            clazzId = courseContext.clazzId,
            personId = courseContext.personId,
            name = courseContext.name,
            teacher = "",
            coverUrl = "",
            link = "",
        )
        CxCourseIndex.save(CxCredStore(context.applicationContext).session, listOf(target))
        Routes.cxCourseMaterials(target.courseId, target.clazzId)
    }
    else -> null
}

/** Compose 的 LocalContext 通常是 Activity 的包装，向上找真正的 Activity。 */
internal fun Context.findActivity(): Activity? {
    var context: Context = this
    while (context is ContextWrapper) {
        if (context is Activity) return context
        context = context.baseContext
    }
    return null
}