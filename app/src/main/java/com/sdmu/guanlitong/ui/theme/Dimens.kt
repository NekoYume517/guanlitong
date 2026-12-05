package com.sdmu.guanlitong.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 全应用的尺寸、间距、圆角设计变量。界面里不再散写魔法数字，偏离的数值归到最接近的档位。
 *
 * - 尺寸只有少量档位（[SizeXs] … [SizeXxxl]），同类图标和头像使用统一的容器尺寸。
 * - 间距是 4 或 8 的倍数，同级元素之间保持等距。
 * - 圆角只取 [Shapes] 的档位；嵌套时内圆角 = max(0, 外圆角 − 内边距)，两层圆心重合。
 * - 高级感来自结构，不添加渐变、玻璃或 3D 效果。
 */
object Dimens {
    /** 尺寸档位。 */
    val SizeXs: Dp = 8.dp
    val SizeS: Dp = 16.dp
    val SizeM: Dp = 24.dp
    val SizeL: Dp = 32.dp
    val SizeXl: Dp = 40.dp
    val SizeXxl: Dp = 48.dp
    val SizeXxxl: Dp = 64.dp

    /** 行内图标（按钮里、列表尾部）与卡片主图标的尺寸。 */
    val IconSmall: Dp = SizeS
    val IconMedium: Dp = SizeM

    /** 页面内容左右边距、卡片内边距。 */
    val ScreenPadding: Dp = 16.dp

    /** 同级元素之间的间距。 */
    val SpaceXs: Dp = 4.dp
    val SpaceSmall: Dp = 8.dp
    val SpaceMedium: Dp = 12.dp
    val SpaceLarge: Dp = 16.dp
    val SpaceXl: Dp = 24.dp
    val SpaceXxl: Dp = 32.dp

    /** 列表项之间的间距。 */
    val ListItemSpacing: Dp = SpaceMedium

    /** 圆角档位，与 Material 形状尺度一一对应。 */
    val RadiusSmall: Dp = 10.dp
    val RadiusMedium: Dp = 14.dp
    val RadiusLarge: Dp = 20.dp
    val RadiusXl: Dp = 28.dp

    /** 嵌套元素的圆角：外层圆角减去内边距，结果不小于 0，两层圆角同心。 */
    fun innerRadius(outer: Dp, padding: Dp): Dp = (outer - padding).coerceAtLeast(0.dp)

    val ShapeSmall: RoundedCornerShape = RoundedCornerShape(RadiusSmall)
    val ShapeMedium: RoundedCornerShape = RoundedCornerShape(RadiusMedium)
    val ShapeLarge: RoundedCornerShape = RoundedCornerShape(RadiusLarge)
    val ShapeXl: RoundedCornerShape = RoundedCornerShape(RadiusXl)
}
