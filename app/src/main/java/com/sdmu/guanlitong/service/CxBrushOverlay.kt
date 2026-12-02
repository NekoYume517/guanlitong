package com.sdmu.guanlitong.service

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView

/** 悬浮窗展示的聚合状态（任意 BrushTaskRegistry 任务）。 */
data class BrushOverlayState(
    val title: String,
    val detail: String,
    val percent: Int,
)

/**
 * 刷课系统悬浮窗（TYPE_APPLICATION_OVERLAY），展示 [BrushTaskRegistry] 的聚合状态。
 *
 * - 宽度固定为屏幕 1/3；可拖动，位置夹在状态栏/导航栏之间；
 * - 拖到左右边缘松手会平滑收成贴边的小把手，点把手再平滑展开；
 * - 空闲 [IDLE_ALPHA_DELAY_MS] 后 alpha 动画变暗，触摸/拖动/进度变化恢复；
 * - 拖动时显示底部红色「删除」目标，松手命中只关闭悬浮窗（不影响任务）；
 * - 位移动画统一用 ValueAnimator，避免瞬跳；所有 view 操作都在主线程。
 */
internal class BrushOverlayWindow(
    private val context: Context,
    private val onOpen: () -> Unit,
    private val onClosedByUser: () -> Unit,
    /** 真实的挂载状态回传：addView 成功才 true，移除/失败为 false。 */
    private val onAttachedChanged: (Boolean) -> Unit = {},
) {

    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    private var card: LinearLayout? = null
    private var cardParams: WindowManager.LayoutParams? = null
    private var handle: TextView? = null
    private var handleParams: WindowManager.LayoutParams? = null
    private var titleView: TextView? = null
    private var detailView: TextView? = null
    private var progressView: ProgressBar? = null
    private var deleteView: View? = null
    private var deleteBounds: CxOverlayBounds? = null
    private var state: BrushOverlayState? = null
    private var animator: ValueAnimator? = null

    private var screen = CxOverlayBounds(0, 0, 0, 0)
    private var topInset = 0
    private var bottomInset = 0
    private var dock = CxOverlayDock.NONE
    private var dockY = 0

    private var downRawX = 0f
    private var downRawY = 0f
    private var downOffsetX = 0f
    private var downOffsetY = 0f
    private var dragging = false

    private val idleRunnable = Runnable {
        if (!dragging) {
            (card ?: handle)?.animate()?.alpha(IDLE_ALPHA)?.setDuration(FADE_MS)?.start()
        }
    }

    fun showOrUpdate(next: BrushOverlayState) = main.post {
        if (!canDraw()) {
            Log.w(TAG, "overlay permission missing, skip")
            return@post
        }
        state = next
        when {
            card != null -> updateInternal(next)
            handle != null -> Unit // 收起状态下只保存状态，展开时再渲染
            else -> try {
                refreshMetrics()
                showCard(animateIn = false)
            } catch (e: Throwable) {
                Log.w(TAG, "add overlay failed: ${e.javaClass.simpleName}")
                removeInternal()
            }
        }
    }

    fun remove() = main.post { removeInternal() }

    private fun canDraw(): Boolean = try {
        Settings.canDrawOverlays(context)
    } catch (e: Throwable) {
        false
    }

    private fun refreshMetrics() {
        screen = screenBounds()
        val insets = overlayInsets()
        topInset = insets.first
        bottomInset = insets.second
    }

    private fun buildCard(): LinearLayout {
        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(BACKGROUND)
            }
            setPadding(dp(12), dp(10), dp(12), dp(10))
            alpha = 0f
        }
        titleView = TextView(context).apply {
            setTextColor(Color.WHITE)
            textSize = 13f
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            text = "刷课"
        }
        progressView = ProgressBar(
            context,
            null,
            android.R.attr.progressBarStyleHorizontal,
        ).apply {
            max = 100
            progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(ACCENT)
        }
        detailView = TextView(context).apply {
            setTextColor(0xFFD6D6D6.toInt())
            textSize = 11f
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            text = "准备中"
        }
        container.addView(titleView)
        container.addView(
            progressView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(4),
            ).apply { topMargin = dp(6) },
        )
        container.addView(
            detailView,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(6) },
        )
        container.setOnTouchListener(touchListener)
        return container
    }

    private fun showCard(animateIn: Boolean) {
        if (card != null) return
        val width = CxOverlayPolicy.widthPx(screen.width)
        val container = buildCard()
        val y = CxOverlayPolicy.clampY(
            dockY.takeIf { dock != CxOverlayDock.NONE } ?: (screen.height / 4),
            dp(72),
            screen.height,
            topInset,
            bottomInset,
        )
        val dockedX = when (dock) {
            CxOverlayDock.LEFT -> dp(16)
            CxOverlayDock.RIGHT -> (screen.width - width - dp(16)).coerceAtLeast(0)
            CxOverlayDock.NONE -> (screen.width - width - dp(16)).coerceAtLeast(0)
        }
        val startX = if (animateIn && dock != CxOverlayDock.NONE) {
            if (dock == CxOverlayDock.LEFT) -dp(12) else screen.width - dp(12)
        } else {
            dockedX
        }
        val lp = WindowManager.LayoutParams(
            width,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = startX
            this.y = y
        }
        windowManager.addView(container, lp)
        card = container
        cardParams = lp
        onAttachedChanged(true)
        state?.let(::updateInternal)
        container.post {
            val p = cardParams ?: return@post
            p.y = CxOverlayPolicy.clampY(p.y, container.height, screen.height, topInset, bottomInset)
            updateLayoutSafe()
        }
        animateX(lp, from = startX, to = dockedX)
        container.animate().alpha(1f).setDuration(FADE_MS).start()
        scheduleIdle()
    }

    private fun updateInternal(next: BrushOverlayState) {
        state = next
        titleView?.text = next.title
        detailView?.text = next.detail
        progressView?.progress = next.percent.coerceIn(0, 100)
        if (!dragging) {
            setOpaque()
            scheduleIdle()
        }
    }

    private fun collapseTo(side: CxOverlayDock) {
        val container = card ?: return
        val p = cardParams ?: return
        dock = side
        dockY = p.y
        val offX = CxOverlayPolicy.collapsedCardX(side, p.width, screen.width, dp(12))
        animateX(p, from = p.x, to = offX) {
            if (card === container) {
                runCatching { windowManager.removeView(container) }
                card = null
                cardParams = null
                titleView = null
                detailView = null
                progressView = null
                showHandle()
            }
        }
    }

    private fun showHandle() {
        if (handle != null) return
        val handleWidth = CxOverlayPolicy.handleWidthPx(context.resources.displayMetrics.density)
        val handleHeight = dp(48)
        val view = TextView(context).apply {
            text = if (dock == CxOverlayDock.LEFT) "›" else "‹"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 16f
            alpha = 0f
            background = GradientDrawable().apply {
                cornerRadius = dp(12).toFloat()
                setColor(BACKGROUND)
            }
        }
        val lp = WindowManager.LayoutParams(
            handleWidth,
            handleHeight,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = CxOverlayPolicy.collapsedHandleX(dock, screen.width, handleWidth)
            y = CxOverlayPolicy.clampY(dockY, handleHeight, screen.height, topInset, bottomInset)
        }
        view.setOnClickListener {
            pokeOpaque()
            expandFromDock()
        }
        try {
            windowManager.addView(view, lp)
        } catch (e: Throwable) {
            Log.w(TAG, "add handle failed: ${e.javaClass.simpleName}")
            return
        }
        handle = view
        handleParams = lp
        onAttachedChanged(true)
        view.animate().alpha(1f).setDuration(FADE_MS).start()
        scheduleIdle()
    }

    private fun expandFromDock() {
        val view = handle ?: return
        val side = dock
        runCatching { windowManager.removeView(view) }
        handle = null
        handleParams = null
        if (side == CxOverlayDock.NONE) return
        try {
            showCard(animateIn = true)
        } catch (e: Throwable) {
            Log.w(TAG, "expand overlay failed: ${e.javaClass.simpleName}")
        }
    }

    private val touchListener = View.OnTouchListener { _, event ->
        val p = cardParams ?: return@OnTouchListener false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                // 记住手指相对窗口左上角的偏移，拖动时用 rawX - offset 直接跟随。
                downOffsetX = event.rawX - p.x
                downOffsetY = event.rawY - p.y
                dragging = false
                pokeOpaque()
                true
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (!dragging && kotlin.math.hypot(dx.toDouble(), dy.toDouble()) > touchSlop) {
                    dragging = true
                    showDeleteTarget()
                }
                if (dragging) {
                    val viewWidth = card?.width ?: p.width
                    val viewHeight = card?.height ?: dp(72)
                    // 水平/垂直都允许拖到屏幕边缘：删除区在导航栏上方，卡片必须能压到它。
                    p.x = (event.rawX - downOffsetX).toInt()
                    p.y = (event.rawY - downOffsetY).toInt()
                        .coerceIn(topInset, (screen.height - viewHeight).coerceAtLeast(topInset))
                    updateLayoutSafe()
                    highlightDeleteTarget(p.x, p.y, viewWidth, viewHeight)
                }
                true
            }

            MotionEvent.ACTION_UP -> {
                val viewWidth = card?.width ?: p.width
                val viewHeight = card?.height ?: dp(72)
                // 先取删除区与命中结果，再隐藏目标；hideDeleteTarget 会清掉 bounds。
                val deleteHit = dragging && deleteBounds?.let { target ->
                    CxOverlayPolicy.hitsDelete(p.x, p.y, viewWidth, viewHeight, target)
                } == true
                hideDeleteTarget()
                if (dragging) {
                    dragging = false
                    when {
                        deleteHit -> closeByUser()

                        else -> {
                            val edge = CxOverlayPolicy.dockSideForRelease(
                                x = p.x,
                                viewWidth = viewWidth,
                                screenWidth = screen.width,
                            )
                            if (edge != CxOverlayDock.NONE) {
                                collapseTo(edge)
                            } else {
                                animateX(
                                    p,
                                    from = p.x,
                                    to = CxOverlayPolicy.dragClampX(
                                        p.x,
                                        viewWidth,
                                        screen.width,
                                        dp(24),
                                    ),
                                )
                                scheduleIdle()
                            }
                        }
                    }
                } else {
                    scheduleIdle()
                    onOpen()
                }
                true
            }

            MotionEvent.ACTION_CANCEL -> {
                hideDeleteTarget()
                dragging = false
                scheduleIdle()
                true
            }

            else -> false
        }
    }

    private fun animateX(
        p: WindowManager.LayoutParams,
        from: Int,
        to: Int,
        onEnd: (() -> Unit)? = null,
    ) {
        animator?.cancel()
        animator = ValueAnimator.ofInt(from, to).apply {
            duration = MOVE_MS
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                p.x = it.animatedValue as Int
                updateLayoutSafe()
            }
            if (onEnd != null) addListener(object : android.animation.AnimatorListenerAdapter() {
                private var cancelled = false

                override fun onAnimationCancel(animation: android.animation.Animator) {
                    cancelled = true
                }

                override fun onAnimationEnd(animation: android.animation.Animator) {
                    if (!cancelled) onEnd()
                }
            })
            start()
        }
    }

    private fun updateLayoutSafe() {
        val view = card ?: return
        val p = cardParams ?: return
        try {
            windowManager.updateViewLayout(view, p)
        } catch (e: Throwable) {
            Log.w(TAG, "update overlay failed: ${e.javaClass.simpleName}")
        }
    }

    private fun showDeleteTarget() {
        if (deleteView != null) return
        // 每次拖动开始时重算屏幕/insets，避免旋转或导航栏变化后矩形过期。
        refreshMetrics()
        val size = dp(64)
        val view = TextView(context).apply {
            text = "删除"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 12f
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(DELETE_BG)
            }
        }
        // 显式放在导航栏上方、手指够得到的位置；bounds 直接由坐标得出，
        // 不再依赖 getLocationOnScreen（不同 ROM 对 overlay 窗口返回不稳定）。
        val targetX = (screen.width - size) / 2
        val targetY = (screen.height - bottomInset - size - dp(16)).coerceAtLeast(topInset)
        val lp = WindowManager.LayoutParams(
            size,
            size,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = targetX
            y = targetY
        }
        try {
            windowManager.addView(view, lp)
        } catch (e: Throwable) {
            Log.w(TAG, "add delete target failed: ${e.javaClass.simpleName}")
            return
        }
        deleteView = view
        deleteBounds = CxOverlayBounds(
            left = targetX,
            top = targetY,
            right = targetX + size,
            bottom = targetY + size,
        )
    }

    private fun highlightDeleteTarget(x: Int, y: Int, viewWidth: Int, viewHeight: Int) {
        val target = deleteBounds ?: return
        deleteView?.alpha = if (CxOverlayPolicy.hitsDelete(x, y, viewWidth, viewHeight, target)) {
            1f
        } else {
            0.6f
        }
    }

    private fun hideDeleteTarget() {
        deleteView?.let { runCatching { windowManager.removeView(it) } }
        deleteView = null
        deleteBounds = null
    }

    private fun closeByUser() {
        removeInternal()
        onClosedByUser()
    }

    private fun removeInternal() {
        main.removeCallbacks(idleRunnable)
        animator?.cancel()
        animator = null
        hideDeleteTarget()
        card?.let { runCatching { windowManager.removeView(it) } }
        handle?.let { runCatching { windowManager.removeView(it) } }
        card = null
        cardParams = null
        handle = null
        handleParams = null
        titleView = null
        detailView = null
        progressView = null
        dock = CxOverlayDock.NONE
        onAttachedChanged(false)
    }

    private fun pokeOpaque() {
        (card ?: handle)?.animate()?.alpha(1f)?.setDuration(120)?.start()
        scheduleIdle()
    }

    private fun setOpaque() {
        card?.animate()?.alpha(1f)?.setDuration(120)?.start()
    }

    private fun scheduleIdle() {
        main.removeCallbacks(idleRunnable)
        main.postDelayed(idleRunnable, IDLE_ALPHA_DELAY_MS)
    }

    private fun screenBounds(): CxOverlayBounds = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val bounds = windowManager.currentWindowMetrics.bounds
        CxOverlayBounds(bounds.left, bounds.top, bounds.right, bounds.bottom)
    } else {
        val metrics = context.resources.displayMetrics
        CxOverlayBounds(0, 0, metrics.widthPixels, metrics.heightPixels)
    }

    private fun overlayInsets(): Pair<Int, Int> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val insets = windowManager.currentWindowMetrics.windowInsets
            .getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout(),
            )
        insets.top to insets.bottom
    } else {
        dp(24) to dp(48)
    }

    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density + 0.5f).toInt()

    private companion object {
        const val TAG = "BrushOverlay"
        const val IDLE_ALPHA_DELAY_MS = 2_500L
        const val FADE_MS = 260L
        const val MOVE_MS = 220L
        const val IDLE_ALPHA = 0.5f
        val BACKGROUND = 0xE61E1E20.toInt()
        val ACCENT = 0xFF7FB8FF.toInt()
        val DELETE_BG = 0xE6D32F2F.toInt()
    }
}
