package com.sdmu.guanlitong.service

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import com.sdmu.guanlitong.MainActivity
import com.sdmu.guanlitong.ui.brush.BrushTaskPickerActivity
import com.sdmu.guanlitong.ui.components.brushTaskRoute
import com.sdmu.guanlitong.ui.page.PageActivity
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch

/** 把共享任务表聚合成一个悬浮窗文案/进度（纯逻辑，便于单测）。 */
object BrushOverlaySummary {

    /** 任务来源的中文标题，不把「学习通刷课」写死到所有任务上。 */
    fun sourceTitle(source: BrushTaskSource): String = when (source) {
        BrushTaskSource.CX_STUDY -> "学习通刷课"
        BrushTaskSource.CX_MATERIAL -> "学习通资料"
        BrushTaskSource.ZHS_STUDY -> "知到刷课"
        BrushTaskSource.ZHS_EXAM -> "知到刷分"
        BrushTaskSource.ZHS_MEET -> "知到见面课"
    }

    fun from(tasks: List<BrushTaskSnapshot>): BrushOverlayState {
        if (tasks.isEmpty()) return BrushOverlayState("刷课", "", 0)
        val percent = (tasks.map { it.progress.coerceIn(0f, 1f) }.average() * 100)
            .roundToInt()
            .coerceIn(0, 100)
        val single = tasks.singleOrNull()
        if (single != null) {
            // 有分数标签时 detail 只留标题/副标题，避免和「第 N 轮 · 19/21 分」重复。
            val detail = if (single.progressLabel.isNotBlank()) {
                listOf(single.title, single.subtitle)
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
            } else {
                listOf(single.title, single.subtitle.ifBlank { single.statusText })
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
            }
            return BrushOverlayState(
                title = "${sourceTitle(single.source)} · ${single.titleLabel(percent)}",
                detail = detail,
                percent = percent,
            )
        }
        val detail = tasks.take(2).joinToString(" · ") { task ->
            "${sourceTitle(task.source)} ${task.progressLabel.ifBlank { task.statusText.ifBlank { task.subtitle } }}"
                .trim()
        }
        return BrushOverlayState(
            title = "${tasks.size} 个任务 · $percent%",
            detail = detail,
            percent = percent,
        )
    }

    /**
     * 标题里的进度标签：优先任务自带的分数；知到刷分没有卷面总分时退回轮次文本，
     * 不显示按轮次粗估出来的假百分比；其余来源保持原有百分比。
     */
    private fun BrushTaskSnapshot.titleLabel(percent: Int): String =
        progressLabel.ifBlank {
            if (source == BrushTaskSource.ZHS_EXAM) {
                statusText.ifBlank { "$percent%" }
            } else {
                "$percent%"
            }
        }
}

/**
 * 进程内唯一的系统悬浮窗：订阅 [BrushTaskRegistry]，任意刷课/刷时长任务
 * （学习通章节、学习通资料、知到）都汇总进同一个窗，不会出现两个。
 *
 * 由各前台服务在任务启动时调用 [ensureStarted]；之后完全由任务表驱动：
 * 有任务且权限/开关允许就展示/刷新，任务清空就移除。用户拖到底部删除后，
 * 本次进程不再自动弹出，直到所有任务结束。
 */
object BrushOverlayManager {

    private const val TAG = "BrushOverlayManager"

    private var scope: CoroutineScope? = null
    private var window: BrushOverlayWindow? = null
    private var dismissedByUser = false
    private var latestTasks: List<BrushTaskSnapshot> = emptyList()

    private val _showing = MutableStateFlow(false)

    /** 全局悬浮窗是否正在展示；App 内 StudyBall 据此让位。 */
    val showing: StateFlow<Boolean> = _showing.asStateFlow()

    fun ensureStarted(context: Context) {
        if (scope != null) return
        val app = context.applicationContext
        val newScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = newScope
        newScope.launch {
            BrushTaskRegistry.tasks.collect { tasks ->
                latestTasks = tasks
                render(app, tasks)
            }
        }
    }

    /**
     * 用最近一次任务表重新渲染：用户切换「后台悬浮窗」开关或从授权页返回时调用，
     * 不必等下一次任务进度变化。管理器尚未启动 / 没有任务时安全返回。
     */
    fun refresh(context: Context) {
        if (scope == null) return
        render(context.applicationContext, latestTasks)
    }

    /**
     * App 回到前台：拖到底部删除只是临时隐藏，有任务且有权限就恢复显示，
     * 应用内球继续让位。没有任务或没权限时安全返回，不改任何状态。
     */
    fun onAppForeground(context: Context) {
        if (scope == null) return
        val app = context.applicationContext
        val canDraw = try {
            Settings.canDrawOverlays(app)
        } catch (e: Throwable) {
            false
        }
        if (!CxOverlayPolicy.shouldAutoReopen(
                hasTasks = latestTasks.isNotEmpty(),
                canDrawOverlays = canDraw,
            )
        ) {
            return
        }
        dismissedByUser = false
        render(app, latestTasks)
    }

    private fun render(context: Context, tasks: List<BrushTaskSnapshot>) {
        if (tasks.isEmpty()) {
            dismissedByUser = false
            window?.remove()
            window = null
            _showing.value = false
            return
        }
        val canDraw = try {
            Settings.canDrawOverlays(context)
        } catch (e: Throwable) {
            false
        }
        // 显示条件只认系统权限；旧的 enabled 偏好不再参与。
        if (!CxOverlayPolicy.shouldShow(canDraw)) {
            window?.remove()
            window = null
            _showing.value = false
            return
        }
        if (dismissedByUser) {
            _showing.value = false
            return
        }
        val current = window ?: BrushOverlayWindow(
            context = context,
            onOpen = { openTarget(context) },
            onClosedByUser = {
                // 拖删除只做内存里的临时隐藏；App 回到前台会自动恢复，不持久化关闭。
                dismissedByUser = true
                window = null
                _showing.value = false
            },
            // 只有 addView 真正成功才让应用内球让位；权限/ROM 拒绝时 showing 保持 false。
            onAttachedChanged = { attached -> _showing.value = attached },
        ).also { window = it }
        current.showOrUpdate(BrushOverlaySummary.from(tasks))
    }

    /**
     * 与应用内球完全一致的打开逻辑：单任务复用 [brushTaskRoute]（含学习通章节、
     * 资料、知到的课程上下文处理）；拿不到 route 或多任务时回主界面。
     * 悬浮窗用的是 application context，因此必须带 NEW_TASK 才能拉回前台。
     */
    private fun openTarget(context: Context) {
        val single = latestTasks.singleOrNull()
        // 多任务：交给透明选择器弹底部 sheet，由用户决定进哪个进度页。
        if (single == null && latestTasks.size > 1) {
            try {
                context.startActivity(
                    Intent(context, BrushTaskPickerActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            } catch (e: Throwable) {
                Log.w(TAG, "open picker failed: ${e.javaClass.simpleName}")
            }
            return
        }
        val route = single?.let { brushTaskRoute(context, it) }
        try {
            val intent = if (route != null) {
                PageActivity.intent(context, route).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
            } else {
                Intent(context, MainActivity::class.java).addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
            }
            context.startActivity(intent)
        } catch (e: Throwable) {
            Log.w(TAG, "open target failed: ${e.javaClass.simpleName}")
        }
    }
}
