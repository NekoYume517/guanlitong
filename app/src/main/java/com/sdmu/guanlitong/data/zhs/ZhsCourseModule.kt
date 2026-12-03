package com.sdmu.guanlitong.data.zhs

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.PlayLesson
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.ui.graphics.vector.ImageVector

/** 知到课程功能页上的模块目标页。 */
enum class ZhsCoursePage { Chapters, Homework, Meet, Report, Qa }

/**
 * 课程功能页上的一个模块入口。
 *
 * [target] 为空表示该模块尚未接入：UI 显示「即将支持」并禁用点击，不伪造入口。
 * 以后新增模块只往 [zhsCourseModules] 里加一行，页面与导航不用改。
 */
data class ZhsCourseModule(
    val id: String,
    val title: String,
    val description: String,
    val icon: ImageVector,
    /** 点击后要去的原生页；null = 尚未接入。 */
    val target: ZhsCoursePage?,
) {
    val available: Boolean get() = target != null
}

/** 课程功能页的模块列表，顺序即展示顺序。 */
val zhsCourseModules: List<ZhsCourseModule> = listOf(
    ZhsCourseModule(
        id = "chapters",
        title = "章节刷课",
        description = "扫描章节树，定时或单节刷课",
        icon = Icons.Outlined.PlayLesson,
        target = ZhsCoursePage.Chapters,
    ),
    ZhsCourseModule(
        id = "homework",
        title = "作业考试",
        description = "单元测试列表、手动作答与自动刷分",
        icon = Icons.Outlined.Quiz,
        target = ZhsCoursePage.Homework,
    ),
    ZhsCourseModule(
        id = "meet",
        title = "见面课",
        description = "回放刷时长，可选上报速度并预估耗时",
        icon = Icons.Outlined.Videocam,
        target = ZhsCoursePage.Meet,
    ),
    ZhsCourseModule(
        id = "report",
        title = "成绩分析",
        description = "总分、学习进度与习惯",
        icon = Icons.Outlined.BarChart,
        target = ZhsCoursePage.Report,
    ),
    ZhsCourseModule(
        id = "qa",
        title = "课程问答",
        description = "最热 / 最新问题与 AI 自动发布",
        icon = Icons.Outlined.Forum,
        target = ZhsCoursePage.Qa,
    ),
)

/** 按 id 取模块点开后的目标页；未接入或 id 不存在都返回 null。 */
fun zhsCourseModuleTarget(id: String): ZhsCoursePage? =
    zhsCourseModules.firstOrNull { it.id == id }?.target
