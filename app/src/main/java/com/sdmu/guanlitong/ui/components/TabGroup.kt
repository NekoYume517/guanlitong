package com.sdmu.guanlitong.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Text
import androidx.compose.material3.ToggleButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/**
 * 全 App 统一的 M3 Expressive 分组标签（connected button group）。
 *
 * 一级/二级页里所有「互斥视图切换」都用这一份；[scrollable] 用于选项很多、
 * 不适合换行的场景（课表周次、重修筛选等）。
 *
 * 多选场景（如空闲教室节次）用 [MultiTabGroup]：外观一致，但可以同时选中多个。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun TabGroup(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    scrollable: Boolean = false,
) {
    if (labels.isEmpty()) return
    if (scrollable) {
        LazyRow(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        ) {
            itemsIndexed(labels) { index, label ->
                TabButton(
                    label = label,
                    index = index,
                    count = labels.size,
                    selected = selectedIndex == index,
                    enabled = enabled,
                    onClick = { onSelect(index) },
                )
            }
        }
    } else {
        FlowRow(
            modifier = modifier,
            horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            labels.forEachIndexed { index, label ->
                TabButton(
                    label = label,
                    index = index,
                    count = labels.size,
                    selected = selectedIndex == index,
                    enabled = enabled,
                    onClick = { onSelect(index) },
                )
            }
        }
    }
}

/** 多选版分组标签：外观与 [TabGroup] 一致，多个项可以同时选中。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MultiTabGroup(
    labels: List<String>,
    selectedIndices: Set<Int>,
    onToggle: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    if (labels.isEmpty()) return
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        labels.forEachIndexed { index, label ->
            TabButton(
                label = label,
                index = index,
                count = labels.size,
                selected = index in selectedIndices,
                enabled = enabled,
                onClick = { onToggle(index) },
                multiSelect = true,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun TabButton(
    label: String,
    index: Int,
    count: Int,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    multiSelect: Boolean = false,
) {
    ToggleButton(
        checked = selected,
        onCheckedChange = { checked ->
            // 单选：点当前项不重复回调；多选：取消勾选也要回调。
            if (multiSelect || (checked && !selected)) onClick()
        },
        enabled = enabled,
        shapes = when {
            count == 1 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
            index == 0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
            index == count - 1 -> ButtonGroupDefaults.connectedTrailingButtonShapes()
            else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
        },
        modifier = Modifier.semantics {
            role = if (multiSelect) Role.Checkbox else Role.RadioButton
        },
    ) {
        Text(label)
    }
}