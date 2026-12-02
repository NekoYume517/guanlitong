package com.sdmu.guanlitong.ui.components

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * 浮球内容（学习通 / 知到共用）：课程名、「当前/总数」、时长与进度条。
 *
 * 宽度上限取「父布局宽度 72%」与 240dp 的较小者：课程名再长也只单行省略，
 * 下面那一行始终单行、不换行，窄屏/大字号下气泡也不会溢出屏幕。
 *
 * 两个模块各自把任务状态映射成 [StudyBallState]，渲染与拖拽逻辑只有这一份。
 */
data class StudyBallState(
    val courseName: String = "",
    /** 「3/12」或「第2轮」。 */
    val primary: String = "",
    /** 「12:03/25:00」这类时长对比。 */
    val secondary: String = "",
    /** 进度条 0..1。 */
    val fraction: Float = 0f,
)

/**
 * 浮球在进程内的位置与收起状态。
 *
 * 正式浮球用 [StudyBallSlot] 这一份，跨 Activity（MainActivity ↔ PageActivity）保持；
 * debug 预览各用各自的一份。只存屏幕坐标与贴边方向，不落盘、不存任务信息。
 */
class StudyBallController {
    internal var position by mutableStateOf<Offset?>(null)
    internal var movedByUser by mutableStateOf(false)
    internal var side by mutableStateOf(StudyBallSide.NONE)
    internal var capsuleSize by mutableStateOf(IntSize.Zero)
}

/** 正式浮球的进程内单例：切换 Activity 时只换宿主，位置/收起状态不变。 */
object StudyBallSlot {
    val controller = StudyBallController()
}

/**
 * 用法：作为内容区最外层的最后一个子元素铺满可用区域即可（例如放在 Scaffold 的
 * content Box 里）。它本身是透明 Box，只有球体那一小块可点、可拖；球体位置由
 * [controller] 持有（默认只在本组件内 remember，不落盘）。
 *
 * 拖到左/右边缘松手会收成贴在边上的半球，点半球再展开成完整胶囊。
 *
 * @param bottomAvoid 球所在区域底部还要额外让出的高度（例如 App 自己的底部导航栏）。
 * @param controller 跨 Activity 复用的位置/收起状态；预览等独立场景可不传。
 */
@Composable
fun StudyBall(
    state: StudyBallState,
    visible: Boolean,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier,
    bottomAvoid: Dp = 0.dp,
    /** 右上角红色计数徽标；null/0 不画。 */
    badge: Int? = null,
    controller: StudyBallController? = null,
) {
    val ctrl = controller ?: remember { StudyBallController() }
    var parentSize by remember { mutableStateOf(IntSize.Zero) }

    val density = LocalDensity.current
    val marginPx = with(density) { 16.dp.toPx() }
    val expandInsetPx = with(density) { 16.dp.toPx() }
    // 球体还没量出尺寸时先用近似值摆右下角，避免首帧贴在右边缘再跳回来。
    val estimateW = with(density) { 240.dp.toPx() }
    val estimateH = with(density) { 76.dp.toPx() }
    val bottomAvoidPx = with(density) { bottomAvoid.toPx() }
    val handleWidthPx = with(density) { 24.dp.toPx() }
    val handleHeightPx = with(density) { 48.dp.toPx() }
    val minVisiblePx = StudyBallDock.minVisiblePx(estimateW, handleWidthPx)

    // 动画状态机：拖动中位置直接跟手（snapTo），松手/贴边/展开才 tween；
    // 首次落位直接吸附，避免从屏幕外滑入。App 内浮球不做空闲降透明度。
    var dragging by remember { mutableStateOf(false) }
    var dockSide by remember { mutableStateOf(StudyBallSide.NONE) }
    var placed by remember { mutableStateOf(false) }
    val positionAnim = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    LaunchedEffect(ctrl.side) {
        if (ctrl.side != StudyBallSide.NONE) dockSide = ctrl.side
    }
    LaunchedEffect(ctrl.position, dragging) {
        val target = ctrl.position ?: return@LaunchedEffect
        if (dragging || !placed) {
            positionAnim.snapTo(target)
            placed = true
        } else if (positionAnim.value != target) {
            positionAnim.animateTo(target, tween(durationMillis = 220))
        }
    }
    val animatedPosition = positionAnim.value

    val parentW = parentSize.width.toFloat()
    val parentH = parentSize.height.toFloat()
    val capsuleW = ctrl.capsuleSize.width.takeIf { it > 0 }?.toFloat() ?: estimateW
    val capsuleH = ctrl.capsuleSize.height.takeIf { it > 0 }?.toFloat() ?: estimateH

    // 父布局或球体尺寸变化（旋转、分屏、换 Activity、回到前台）后重新钳制；
    // 已贴边时按新的屏宽重新贴到同一条边。
    LaunchedEffect(visible, parentSize, ctrl.capsuleSize, bottomAvoidPx) {
        if (!visible || parentSize == IntSize.Zero) return@LaunchedEffect
        val current = ctrl.position
        val currentWidth = if (ctrl.side == StudyBallSide.NONE) capsuleW else handleWidthPx
        val currentHeight = if (ctrl.side == StudyBallSide.NONE) capsuleH else handleHeightPx
        ctrl.position = when {
            current == null || (!ctrl.movedByUser && ctrl.side == StudyBallSide.NONE) -> Offset(
                (parentW - capsuleW - marginPx).coerceAtLeast(0f),
                (parentH - capsuleH - marginPx - bottomAvoidPx).coerceAtLeast(0f),
            )
            ctrl.side != StudyBallSide.NONE -> Offset(
                if (ctrl.side == StudyBallSide.LEFT) 0f else (parentW - handleWidthPx).coerceAtLeast(0f),
                StudyBallDock.clampY(current.y, handleHeightPx, parentH, bottomAvoidPx),
            )
            else -> {
                Offset(
                    StudyBallDock.clampDragX(current.x, capsuleW, parentW, minVisiblePx),
                    StudyBallDock.clampY(current.y, capsuleH, parentH, bottomAvoidPx),
                )
            }
        }
    }

    fun expand() {
        val side = ctrl.side
        if (side == StudyBallSide.NONE) return
        val currentY = ctrl.position?.y ?: 0f
        val y = StudyBallDock.clampY(
            StudyBallDock.centeredY(currentY, handleHeightPx, capsuleH),
            capsuleH,
            parentH,
            bottomAvoidPx,
        )
        ctrl.side = StudyBallSide.NONE
        ctrl.movedByUser = true
        ctrl.position = Offset(
            StudyBallDock.expandedX(side, capsuleW, parentW, expandInsetPx),
            y,
        )
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { parentSize = it },
        contentAlignment = Alignment.TopStart,
    ) {
        // 明确的最大宽度：屏宽 72% 与 240dp 取小，保证窄屏、大字号下都不越界。
        val bubbleMaxWidth = minOf(maxWidth * 0.72f, 240.dp)
        val pos = ctrl.position
        if (visible && pos != null) {
            Crossfade(
                targetState = ctrl.side != StudyBallSide.NONE,
                animationSpec = tween(durationMillis = 220),
                label = "study-ball-mode",
            ) { collapsed ->
                if (collapsed) {
                    val side = if (ctrl.side != StudyBallSide.NONE) ctrl.side else dockSide
                    val handleX = if (side == StudyBallSide.LEFT) {
                        0f
                    } else {
                        (parentW - handleWidthPx).coerceAtLeast(0f)
                    }
                    val handleY = StudyBallDock.clampY(
                        animatedPosition.y,
                        handleHeightPx,
                        parentH,
                        bottomAvoidPx,
                    )
                    Box(
                        modifier = Modifier.offset {
                            IntOffset(handleX.roundToInt(), handleY.roundToInt())
                        },
                    ) {
                        CollapsedBall(
                            side = side,
                            onExpand = ::expand,
                            modifier = Modifier.size(width = 24.dp, height = 48.dp),
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .offset {
                                IntOffset(animatedPosition.x.roundToInt(), animatedPosition.y.roundToInt())
                            }
                            .onSizeChanged { ctrl.capsuleSize = it }
                            // 给右上角徽标预留空间，避免被父层 clip/shape 裁掉。
                            .padding(top = 6.dp, end = 6.dp),
                    ) {
                    Surface(
                        modifier = Modifier
                            .widthIn(max = bubbleMaxWidth)
                            // 拖动超过 touch slop 才算拖动（detectDragGestures 内部按系统 slop 判定），
                            // 拖动会消费事件，clickable 的点击随即取消，不会「拖完又打开详情」。
                            .pointerInput(parentSize, ctrl.capsuleSize, bottomAvoidPx) {
                                detectDragGestures(
                                    onDragStart = {
                                        ctrl.movedByUser = true
                                        dragging = true
                                    },
                                    onDragEnd = {
                                        val p = ctrl.position ?: return@detectDragGestures
                                        val side = StudyBallDock.sideForRelease(
                                            p.x,
                                            capsuleW,
                                            parentW,
                                        )
                                        val (x, y) = if (side == StudyBallSide.NONE) {
                                            Pair(
                                                StudyBallDock.clampDragX(
                                                    p.x,
                                                    capsuleW,
                                                    parentW,
                                                    minVisiblePx,
                                                ),
                                                StudyBallDock.clampY(
                                                    p.y,
                                                    capsuleH,
                                                    parentH,
                                                    bottomAvoidPx,
                                                ),
                                            )
                                        } else {
                                            Pair(
                                                StudyBallDock.dockedX(side, capsuleW, parentW),
                                                StudyBallDock.collapsedY(
                                                    p.y,
                                                    capsuleH,
                                                    parentH,
                                                    handleHeightPx,
                                                    bottomAvoidPx,
                                                ),
                                            )
                                        }
                                        ctrl.side = side
                                        ctrl.position = Offset(x, y)
                                        dragging = false
                                    },
                                    onDragCancel = {
                                        dragging = false
                                    },
                                ) { change, dragAmount ->
                                    change.consume()
                                    ctrl.movedByUser = true
                                    ctrl.side = StudyBallSide.NONE
                                    val base = ctrl.position ?: Offset.Zero
                                    ctrl.position = Offset(
                                        StudyBallDock.clampDragX(
                                            base.x + dragAmount.x,
                                            capsuleW,
                                            parentW,
                                            minVisiblePx,
                                        ),
                                        StudyBallDock.clampY(
                                            base.y + dragAmount.y,
                                            capsuleH,
                                            parentH,
                                            bottomAvoidPx,
                                        ),
                                    )
                                }
                            }
                            .clickable(
                                onClickLabel = "打开刷课详情",
                                role = Role.Button,
                                onClick = onOpen,
                            ),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        tonalElevation = 3.dp,
                        shadowElevation = 6.dp,
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (state.courseName.isNotBlank()) {
                                Text(
                                    state.courseName,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    state.primary,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    state.secondary,
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = 6.dp),
                                )
                            }
                            LinearProgressIndicator(
                                progress = { state.fraction.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 3.dp)
                                    .height(3.dp),
                            )
                        }
                    }
                    if (badge != null && badge > 0) {
                        Surface(
                            modifier = Modifier.align(Alignment.TopEnd),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError,
                            tonalElevation = 0.dp,
                        ) {
                            Text(
                                badge.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
            }
            }
        }
    }
}

/**
 * 收起后的半球：平边贴在屏幕边缘，内容全部隐藏，只留一个指向屏内的箭头。
 * 点击只展开胶囊，不触发「打开进度页」。
 */
@Composable
private fun CollapsedBall(
    side: StudyBallSide,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = if (side == StudyBallSide.LEFT) {
        RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp)
    } else {
        RoundedCornerShape(topStart = 24.dp, bottomStart = 24.dp)
    }
    Surface(
        modifier = modifier.clickable(
            onClickLabel = "展开刷课浮球",
            role = Role.Button,
            onClick = onExpand,
        ),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
    ) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (side == StudyBallSide.LEFT) {
                    Icons.AutoMirrored.Filled.KeyboardArrowRight
                } else {
                    Icons.AutoMirrored.Filled.KeyboardArrowLeft
                },
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}