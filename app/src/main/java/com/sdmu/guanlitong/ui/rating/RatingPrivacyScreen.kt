package com.sdmu.guanlitong.ui.rating

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** 课程评价隐私说明：大白话说清收集范围、用途和保留时间。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RatingPrivacyScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    Scaffold(
        modifier = modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            LargeFlexibleTopAppBar(
                title = { Text("评价隐私说明") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                scrollBehavior = scrollBehavior,
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                ),
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { Lead("这门课的老师值不值得选，只有上过的人最清楚。评价只为帮同学在选课时做参考：不问「学到了多少」，只看老师怎么上课、怎么点名、怎么给分。所以我们会尽量少收集，并且只把结果留给要选课的同学看。") }

            item {
                Section(
                    "会收集什么",
                    listOf(
                        "你的学号：服务端只保存不可逆的哈希，用来保证「一人一门课一票」。",
                        "设备标识与手机型号：防止同一台设备反复换号刷分。",
                        "提交时的 IP 地址：只用于处理刷分等异常，保留 90 天后清除。",
                        "评价内容、分数和提交时间：这是评价本身。",
                    ),
                )
            }
            item {
                Section(
                    "什么时候收集",
                    listOf(
                        "只有点「提交」时才会上传。填写过程中的草稿只存在你这台手机上，不会发出去。",
                        "不点提交、直接退出，草稿也只在本机。",
                    ),
                )
            }
            item {
                Section(
                    "谁能看到",
                    listOf(
                        "只有在本 App 里的同学能看到汇总分数和匿名留言，看不到你的学号、设备或 IP。",
                        "不会向任课老师、学院、学校或其他部门展示、汇报或提供任何评价数据。",
                        "管理员只在核实刷分、处理举报时，通过服务端记录溯源到提交身份，不用于任何对外报告。",
                    ),
                )
            }
            item {
                Section(
                    "用来做什么",
                    listOf(
                        "只在选课期间给同学做参考，了解老师严不严、点不点名、作业多少、给分情况。",
                        "统计结果不会主动向学校、老师或其他部门上报或展示，也不用于教师考评。",
                    ),
                )
            }
            item {
                Section(
                    "保留多久",
                    listOf(
                        "评价内容会长期保留，用于跨学期的课程参考。",
                        "IP 地址保留 90 天，之后自动清除。",
                        "当前学年窗口内，你可以修改或删除自己这台设备提交的评价；窗口结束后只能查看汇总。",
                    ),
                )
            }
            item {
                Section(
                    "想删除或申诉",
                    listOf(
                        "可以联系管院通管理员说明情况，申请删除评价或更正记录。",
                        "如果发现评价被误删、被刷分影响，也可以通过管理员反馈。",
                    ),
                )
            }
            item {
                Text(
                    "简单说：评价会给其他同学匿名看，只为选课参考；学号只以哈希形式存在，设备、IP 只在防刷和溯源时使用；评价数据不会上报或展示给老师、学校或其他部门。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Lead(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Section(title: String, lines: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
        )
        lines.forEach { line ->
            Text(
                "· $line",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}