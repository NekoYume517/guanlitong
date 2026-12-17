package com.sdmu.guanlitong.ui.jwxt

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sdmu.guanlitong.data.jwxt.JwxtSemesters
import com.sdmu.guanlitong.data.jwxt.SelectOption
import kotlinx.coroutines.launch

/**
 * 教务页面的学期选择控件：左侧当前选择，右侧日历图标，整块可点，弹出底部选择面板。
 *
 * 选项为空时是否仍然显示由 [showAllWhenEmpty] 决定：课表的空值表示「跟随当前学期」，
 * 即使没有历史学期也必须能显示和切回；其它页面没有选项时整块隐藏。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JwxtSemesterTabs(
    options: List<SelectOption>,
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    horizontalPadding: Dp = 16.dp,
    /** 空选中值的叫法：课表是「本学期」，其它页是「全部学期」。 */
    allLabel: String = "全部学期",
    showAllWhenEmpty: Boolean = false,
    /** 课表这类「空值=当前学期」的页面：面板不再单独显示空白行，改用带圆点的当前学期行。 */
    allIsCurrent: Boolean = false,
    /** 没有「全部学期」语义的页面（如督评）关闭这一行，避免选出一个空学期。 */
    allowAll: Boolean = true,
    /** 当前学期代码，用于在面板里标记和去重；默认按上海时区算。 */
    currentKey: String = JwxtSemesters.currentKey(),
) {
    if (!JwxtSemesters.shouldShow(options, showAllWhenEmpty)) return
    var open by remember { mutableStateOf(false) }
    // 状态提到 if 之外，关闭后保持 Hidden，下次展开才有进入动画。
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    // 选中后先播完收起动画再移除并回调，避免面板被瞬时销毁。
    val selectAndClose: (String) -> Unit = { value ->
        scope.launch { sheetState.hide() }.invokeOnCompletion {
            if (!sheetState.isVisible) {
                open = false
                onSelect(value)
            }
        }
    }
    val current = JwxtSemesters.selectedDisplay(selected, options, allLabel)
    val sheetOptions = JwxtSemesters.sheetOptions(options, currentKey, allIsCurrent)
    val groups = JwxtSemesters.groupByYear(sheetOptions)

    Surface(
        modifier = modifier
            .padding(horizontal = horizontalPadding)
            .clip(RoundedCornerShape(50))
            .clickable { open = true },
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                current,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.Outlined.CalendarMonth,
                contentDescription = "选择学期",
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (open) {
        ModalBottomSheet(
            onDismissRequest = { open = false },
            sheetState = sheetState,
        ) {
            Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
                Text(
                    "选择学期",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                LazyColumn {
                    // 课表的空选中值就是「当前学期」，不再额外列一条重复的空白行。
                    if (allowAll && !allIsCurrent) {
                        item(key = "all") {
                            TermRow(
                                label = allLabel,
                                selected = selected.isBlank(),
                                isCurrent = false,
                                onClick = { selectAndClose(JwxtSemesters.ALL) },
                            )
                        }
                    }
                    groups.forEach { (year, itemsInYear) ->
                        item(key = "year-$year") {
                            Text(
                                year,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
                            )
                        }
                        items(itemsInYear, key = { it.value }) { option ->
                            val isCurrent = JwxtSemesters.matchesCurrent(option.value, option.label, currentKey)
                            // 课表点当前学期回到空值，保持「跟随接口当前学期」的原有语义。
                            val clickValue = if (allIsCurrent && isCurrent) JwxtSemesters.ALL else option.value
                            TermRow(
                                label = option.label,
                                selected = selected == option.value ||
                                    (allIsCurrent && selected.isBlank() && isCurrent),
                                isCurrent = isCurrent,
                                onClick = { selectAndClose(clickValue) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TermRow(label: String, selected: Boolean, isCurrent: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (isCurrent) {
            Box(
                Modifier.padding(start = 8.dp).size(6.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
        if (selected) {
            Icon(
                Icons.Outlined.Check,
                contentDescription = "已选择",
                tint = MaterialTheme.colorScheme.primary,
            )
        }
    }
}
