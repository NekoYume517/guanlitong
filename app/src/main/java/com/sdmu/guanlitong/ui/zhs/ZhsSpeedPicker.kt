package com.sdmu.guanlitong.ui.zhs

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import com.sdmu.guanlitong.data.zhs.ZhsSpeedChoice
import com.sdmu.guanlitong.ui.components.TabGroup

/**
 * 倍速档位选择器：章节页开始前与进度页运行中共用。
 *
 * 运行中调用方把选中项接 [com.sdmu.guanlitong.data.zhs.ZhsTaskController.chooseSpeed]，
 * 正在播的视频在下一次上报前就按新倍率重排。
 */
@Composable
internal fun SpeedPicker(
    selected: ZhsSpeedChoice,
    enabled: Boolean,
    onSelect: (ZhsSpeedChoice) -> Unit,
) {
    val rateIndex = if (selected.custom) ZhsSpeedChoice.RATES.indexOf(selected.rate) else -1
    TabGroup(
        labels = listOf("默认") + ZhsSpeedChoice.RATES.map { "${it.toInt()}x" },
        selectedIndex = if (rateIndex >= 0) rateIndex + 1 else -1,
        onSelect = { index ->
            onSelect(
                if (index == 0) ZhsSpeedChoice.DEFAULT
                else ZhsSpeedChoice.custom(ZhsSpeedChoice.RATES[index - 1])
            )
        },
        enabled = enabled,
        scrollable = true,
    )
}
