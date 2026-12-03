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
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.sdmu.guanlitong.R
import com.sdmu.guanlitong.data.zhs.ZhsMeetTaskController
import com.sdmu.guanlitong.data.zhs.ZhsMeetTaskState
import com.sdmu.guanlitong.ui.navigation.Routes
import com.sdmu.guanlitong.ui.page.PageActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 见面课刷时长的常驻通知，结构照 [ZhsExamTaskService]：
 * 任务在 [ZhsMeetTaskController] 里跑，本服务只负责前台通知与「停止」。
 */
class ZhsMeetTaskService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var observer: Job? = null
    private var wakeLock: BrushWakeLock? = null

    /** 本轮任务是否已发过终态通知；observer 重复收到 finished 时只发一次。 */
    private var finalNotified = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return when (intent?.action) {
            ACTION_STOP -> {
                ZhsMeetTaskController.stop()
                START_NOT_STICKY
            }

            ACTION_START -> {
                ensureChannel()
                finalNotified = false
                ServiceCompat.startForeground(this, NOTIFICATION_ID, builder(null).build(), type)
                BrushOverlayManager.ensureStarted(this)
                if (ZhsMeetTaskController.state.value == null) {
                    finishForeground()
                } else {
                    observe()
                }
                START_STICKY
            }

            else -> {
                stopSelf()
                START_NOT_STICKY
            }
        }
    }

    private fun observe() {
        if (observer != null) return
        observer = scope.launch {
            ZhsMeetTaskController.state.collect { state ->
                if (state == null) return@collect
                if (state.running) {
                    acquireWakeLock()
                    notify(state)
                } else if (state.finished) {
                    // 终态单独一条通知，再摘前台通知；失败时正文带原因，用户能看到。
                    notifyFinal(state)
                    finishForeground()
                }
            }
        }
    }

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val lock = wakeLock ?: BrushWakeLock.create(this, WAKE_LOCK_TAG).also { wakeLock = it }
        lock.acquire()
    }

    private fun notify(state: ZhsMeetTaskState) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, builder(state).build())
    }

    /**
     * 终态单独一条通知：摘掉前台通知时不会把它一起清掉。
     * 成功/失败/手动停止各给标题，正文用 [ZhsMeetTaskState.message]，失败原因原样带出。
     * 同一轮任务只发一次，observer 重复收到 finished 也不会连发。
     */
    private fun notifyFinal(state: ZhsMeetTaskState) {
        if (finalNotified) return
        finalNotified = true
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val stopped = !state.success && state.message.contains("已手动停止")
        val title = when {
            state.success -> "见面课刷时长完成"
            stopped -> "见面课刷时长已停止"
            else -> "见面课刷时长失败"
        }
        val text = state.message.ifBlank {
            when {
                state.success -> "已刷完 ${state.doneMinutes} 分钟"
                stopped -> "已停止，完成 ${state.doneMinutes}/${state.totalMinutes} 分钟"
                else -> "任务失败，请打开应用查看"
            }
        }
        manager.notify(
            FINAL_NOTIFICATION_ID,
            NotificationCompat.Builder(this, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_foreground)
                .setContentTitle(title)
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setAutoCancel(true)
                .setContentIntent(openAppIntent())
                .build(),
        )
    }

    private fun builder(state: ZhsMeetTaskState?): NotificationCompat.Builder {
        val stop = PendingIntent.getService(
            this, 1,
            Intent(this, ZhsMeetTaskService::class.java).setAction(ACTION_STOP),
            PENDING_FLAGS,
        )
        val text = if (state == null) {
            "准备开始"
        } else {
            "${state.doneMinutes}/${state.totalMinutes} 分钟 · ${state.speedLabel} · ${state.message}"
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("知到 · ${state?.title ?: "见面课回放"}")
            .setContentText(text)
            .setOnlyAlertOnce(true)
            .setOngoing(state?.running == true)
            .setContentIntent(openAppIntent())
            .addAction(0, "停止", stop)
            .apply {
                if (state != null && state.running && state.totalMinutes > 0) {
                    setProgress(1000, (state.fraction * 1000).roundToInt(), false)
                }
            }
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
    }

    private fun finishForeground() {
        wakeLock?.release()
        wakeLock = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this, 2,
        PageActivity.intent(this, Routes.zhsMeetProgress()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PENDING_FLAGS,
    )

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "知到见面课", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "见面课回放刷时长进度"
                    setShowBadge(false)
                },
            )
        }
    }

    override fun onDestroy() {
        wakeLock?.release()
        observer?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    private val type: Int
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }

    companion object {
        private const val WAKE_LOCK_TAG = "guanlitong:zhs-meet"
        private const val CHANNEL_ID = "zhs_meet_task"
        private const val NOTIFICATION_ID = 2005
        private const val FINAL_NOTIFICATION_ID = 2303
        private const val PENDING_FLAGS =
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

        const val ACTION_START = "com.sdmu.guanlitong.zhs.meet.START"
        const val ACTION_STOP = "com.sdmu.guanlitong.zhs.meet.STOP"

        fun start(context: Context) {
            context.startForegroundService(
                Intent(context, ZhsMeetTaskService::class.java).setAction(ACTION_START),
            )
        }

        fun stop(context: Context) {
            context.startService(
                Intent(context, ZhsMeetTaskService::class.java).setAction(ACTION_STOP),
            )
        }
    }
}
