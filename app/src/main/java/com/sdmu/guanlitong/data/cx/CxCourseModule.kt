package com.sdmu.guanlitong.data.cx

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.PlayLesson
import androidx.compose.material.icons.outlined.Quiz
import androidx.compose.ui.graphics.vector.ImageVector
import com.sdmu.guanlitong.data.CxPage

/**
 * 课程功能页上的一个模块入口。
 *
 * [target] 为空表示该模块尚未接入：UI 显示「即将支持」并禁用点击，不伪造入口。
 * 以后接入新模块时只往 [cxCourseModules] 里加一行，页面和导航都不用改。
 */
data class CxCourseModule(
    val id: String,
    val title: String,
    val description: String,
    val icon: ImageVector,
    /** 点击后要去的原生页；null = 尚未接入。 */
    val target: CxPage?,
) {
    val available: Boolean get() = target != null
}

/**
 * 课程功能页的模块列表，顺序即展示顺序。
 *
 * 章节刷课、资料与自测已接入；暂不展示作业等未接入模块，只保留真实可用的入口。
 */
val cxCourseModules: List<CxCourseModule> = listOf(
    CxCourseModule(
        id = "chapters",
        title = "章节刷课",
        description = "扫描章节树，逐节播放音视频",
        icon = Icons.Outlined.PlayLesson,
        target = CxPage.CourseDetail,
    ),
    CxCourseModule(
        id = "materials",
        title = "资料",
        description = "课程资料与课件",
        icon = Icons.Outlined.Description,
        target = CxPage.Materials,
    ),
    CxCourseModule(
        id = "selftest",
        title = "自测",
        description = "模拟测验 · 题库抽题",
        icon = Icons.Outlined.Quiz,
        target = CxPage.SelfTest,
    ),
)

/** 按 id 取模块点开后的目标页；未接入或 id 不存在都返回 null。 */
fun cxCourseModuleTarget(id: String): CxPage? =
    cxCourseModules.firstOrNull { it.id == id }?.target