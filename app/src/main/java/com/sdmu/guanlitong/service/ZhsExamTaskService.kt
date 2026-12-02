package com.sdmu.guanlitong.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.sdmu.guanlitong.R
import com.sdmu.guanlitong.data.zhs.ZhsExamTaskController
import com.sdmu.guanlitong.data.zhs.ZhsExamTaskProgress
import com.sdmu.guanlitong.data.zhs.ZhsExamTaskState
import com.sdmu.guanlitong.ui.navigation.Routes
import com.sdmu.guanlitong.ui.page.PageActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 知到单元测试刷分的常驻通知服务，结构照 [ZhsTaskService]：
 *
 * - 任务由 [ZhsExamTaskController] 在进程内跑，本服务只负责前台通知与「停止」按钮，
 *   前台服务把进程保活，离开页面/锁屏后刷分继续；
 * - 进度通知按「文案或进度变化」+ [CxStudyNoticeProgress.MIN_INTERVAL_MS] 节流；
 * - 结束时发一条终态通知，再摘前台通知并停服务。
 *
 * intent == null（进程被杀后系统拉回）不做恢复，直接停服务。
 */
class ZhsExamTaskService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observer: Job? = null

    private var lastPostedProgress: Int? = null
    private var lastPostedText: String? = null
    private var lastPostedAtMillis = 0L

    private var wakeLock: BrushWakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "service created")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Log.i(TAG, "start action=${intent?.action}")
        return when (intent?.action) {
            ACTION_STOP -> {
                ZhsExamTaskController.stop()
                START_NOT_STICKY
            }

            ACTION_START -> {
                startForegroundNotification()
                BrushOverlayManager.ensureStarted(this)
                // 控制器先同步置状态再起服务；这里为空说明没有真实任务，别留常驻通知。
                if (ZhsExamTaskController.state.value == null) {
                    finishForeground()
                } else {
                    observe()
                }
                START_STICKY
            }

            else -> {
                // 不做进程恢复：没有显式 START 就没有可继续的任务。
                stopSelf()
                START_NOT_STICKY
            }
        }
    }

    override fun onDestroy() {
        Log.i(TAG, "service destroyed")
        wakeLock?.release()
        observer?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private fun observe() {
        if (observer != null) return
        observer = scope.launch {
            ZhsExamTaskController.state.collect { state ->
                if (state == null) return@collect
                if (state.running) {
                    acquireWakeLock()
                    notify(state, final = false)
                } else if (state.finished) {
                    notifyFinal(state)
                    finishForeground()
                }
            }
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val lock = wakeLock ?: BrushWakeLock.create(this, WAKE_LOCK_TAG).also {
            wakeLock = it
        }
        if (lock.acquire()) Log.i(TAG, "wake lock acquired") else Log.w(TAG, "wake lock unavailable")
    }

    private fun startForegroundNotification() {
        ensureChannel()
        lastPostedProgress = null
        lastPostedText = null
        lastPostedAtMillis = 0L
        val state = ZhsExamTaskController.state.value
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            builder(state, textOf(state)).build(),
            foregroundType,
        )
    }

    private fun notify(state: ZhsExamTaskState, final: Boolean) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val text = textOf(state)
        val scaled = (ZhsExamTaskProgress.fraction(
            state.round, state.maxRounds, state.score, state.totalScore,
        ) * 1000).roundToInt()
        val now = SystemClock.elapsedRealtime()
        val changed = text != lastPostedText || scaled != lastPostedProgress
        val shouldPost = CxStudyNoticeProgress.shouldPost(
            final = final,
            changed = changed,
            lastPostAtMillis = lastPostedText?.let { lastPostedAtMillis },
            nowMillis = now,
        )
        if (!shouldPost) return
        lastPostedProgress = scaled
        lastPostedText = text
        lastPostedAtMillis = now
        manager.notify(NOTIFICATION_ID, builder(state, text).build())
    }

    /** 终态单独一条，摘前台通知时不会把它一起清掉。 */
    private fun notifyFinal(state: ZhsExamTaskState) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(
            FINAL_NOTIFICATION_ID,
            NotificationCompat.Builder(this, PROGRESS_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle("知到 · ${state.title.ifBlank { "单元测试" }}")
                .setContentText(state.message.ifBlank { "刷分结束" })
                .setStyle(NotificationCompat.BigTextStyle().bigText(state.message.ifBlank { "刷分结束" }))
                .setAutoCancel(true)
                .setContentIntent(openAppIntent())
                .build(),
        )
    }

    private fun builder(state: ZhsExamTaskState?, text: String): NotificationCompat.Builder {
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, ZhsExamTaskService::class.java).setAction(ACTION_STOP),
            PENDING_FLAGS,
        )
        val running = state?.running == true
        return NotificationCompat.Builder(this, PROGRESS_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("知到 · ${state?.title?.ifBlank { "单元测试" } ?: "单元测试"}")
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(running)
            .setContentIntent(openAppIntent())
            .addAction(0, "停止", stop)
            .apply {
                val active = state
                if (active != null && active.running) {
                    val total = active.totalScore
                    val score = active.score
                    if (score != null && total != null && total > 0) {
                        val scaled = (ZhsExamTaskProgress.fraction(
                            active.round, active.maxRounds, score, total,
                        ) * 1000).roundToInt()
                        setProgress(1000, scaled, false)
                    } else {
                        // 没有卷面总分，按轮次算出的百分比是假进度，改用不确定进度。
                        setProgress(0, 0, true)
                    }
                } else {
                    setProgress(0, 0, false)
                }
            }
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
    }

    private fun textOf(state: ZhsExamTaskState?): String {
        if (state == null) return "准备启动任务"
        if (state.round <= 0) return state.message.ifBlank { "准备启动任务" }
        val roundText = if (state.maxRounds > 0) {
            "第 ${state.round}/${state.maxRounds} 轮"
        } else {
            "第 ${state.round} 轮"
        }
        // 分数放最前，和悬浮窗口径一致；没有卷面总分时不显示假百分比，只报轮次。
        val total = state.totalScore
        val scoreText = if (state.score != null && total != null && total > 0) {
            "${state.score}/$total 分"
        } else {
            ""
        }
        val tail = state.message.takeIf { it.isNotBlank() && !state.finished }
        return listOf(scoreText, roundText, tail)
            .filterNotNull()
            .filter { it.isNotBlank() }
            .joinToString(" · ")
    }

    private fun finishForeground() {
        wakeLock?.release()
        wakeLock = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        2,
        PageActivity.intent(this, Routes.zhsExamProgress()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PENDING_FLAGS,
    )

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(PROGRESS_CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(
                    PROGRESS_CHANNEL_ID,
                    "知到刷分",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "知到单元测试刷分进度"
                    setShowBadge(false)
                },
            )
        }
    }

    private val foregroundType: Int
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }

    companion object {
        private const val TAG = "ZhsExamTaskService"
        private const val WAKE_LOCK_TAG = "guanlitong:zhs-exam"
        private const val PROGRESS_CHANNEL_ID = "zhs_exam_task"
        private const val NOTIFICATION_ID = 2004
        private const val FINAL_NOTIFICATION_ID = 2302
        private const val PENDING_FLAGS =
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        const val ACTION_START = "com.sdmu.guanlitong.zhs.exam.START"
        const val ACTION_STOP = "com.sdmu.guanlitong.zhs.exam.STOP"

        fun start(context: Context) {
            val intent = Intent(context, ZhsExamTaskService::class.java).setAction(ACTION_START)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, ZhsExamTaskService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }
    }
}