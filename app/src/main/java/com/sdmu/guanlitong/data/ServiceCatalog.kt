package com.sdmu.guanlitong.data

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.CastForEducation
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.ui.graphics.Color

/**
 * 校园服务目录。目前只保留官方教务系统与抢课助手，其他服务等确认后逐个加回来。
 */
object ServiceCatalog {

    val services: List<SchoolService> = listOf(
        SchoolService(
            id = "jwxt",
            name = "教务系统",
            summary = "选课 · 成绩 · 考试安排",
            defaultUrl = "https://jwxt.sdmu.edu.cn/jwglxt/xtgl/login_slogin.html",
            loginMode = LoginMode.WEB,
            icon = Icons.Outlined.School,
            accent = Color(0xFF2F6BFF),
        ),
        SchoolService(
            id = "grab",
            name = "抢课助手",
            summary = "自建抢课系统 · 教务数据代理",
            defaultUrl = "https://jwxt.bansonic.top",
            loginMode = LoginMode.CREDENTIAL,
            icon = Icons.Outlined.Bolt,
            accent = Color(0xFFF08A24),
        ),
        SchoolService(
            id = "sdgy",
            name = "山管 App",
            summary = "移动校园 · 统一身份认证",
            defaultUrl = "http://222.206.86.42:8081",
            loginMode = LoginMode.CREDENTIAL,
            icon = Icons.Outlined.PhoneAndroid,
            accent = Color(0xFF1E9E6A),
        ),
SchoolService(
            id = "pu",
            name = "第二课堂",
            summary = "活动报名 · 签到签退 · 学时统计",
            defaultUrl = "",
            loginMode = LoginMode.CREDENTIAL,
            icon = Icons.Outlined.EventAvailable,
            accent = Color(0xFFE0457B),
            configurable = false,
            requiresAccount = true,
        ),
        SchoolService(
            id = "cx",
            name = "学习通",
            summary = "课程列表 · 教师",
            defaultUrl = "",
            loginMode = LoginMode.CREDENTIAL,
            icon = Icons.AutoMirrored.Outlined.MenuBook,
            accent = Color(0xFF2CB5A0),
            configurable = false,
            requiresAccount = true,
        ),
        SchoolService(
            id = "zhs",
            name = "知到",
            summary = "智慧树 · 我的课程",
            defaultUrl = "",
            loginMode = LoginMode.CREDENTIAL,
            icon = Icons.Outlined.CastForEducation,
            accent = Color(0xFFF07B23),
            configurable = false,
            requiresAccount = true,
        ),
        SchoolService(
            id = "sportsyun",
            name = "体测查询",
            summary = "体测成绩 · 运动处方 · 评分标准",
            defaultUrl = "http://sdgl.sportsyun.cn/",
            loginMode = LoginMode.CREDENTIAL,
            icon = Icons.Outlined.FitnessCenter,
            accent = Color(0xFF167C80),
            configurable = false,
            requiresAccount = true,
        ),
        SchoolService(
            id = "srun",
            name = "校园网认证",
            summary = "深澜门户 · 登录 · 注销",
            defaultUrl = "https://wlrz.sdmu.edu.cn",
            loginMode = LoginMode.CREDENTIAL,
            icon = Icons.Outlined.Wifi,
            accent = Color(0xFF1677B8),
            configurable = false,
        ),
    )

    /** 「功能」页顶部的分类：教务系统、山管 App、第二课堂、学习通与校园网认证。 */
    val featureServices: List<SchoolService>
        get() = services.filter {
            it.id == "jwxt" || it.id == "sdgy" || it.id == "pu" || it.id == "cx" || it.id == "zhs" || it.id == "srun" || it.id == "sportsyun"
        }

    /** 「我的」与概览「账号状态」展示需要独立登录的服务；抢课助手只作为数据源。 */
    val accountServices: List<SchoolService>
        get() = services.filter {
            it.id == "jwxt" || it.id == "sdgy" || it.id == "pu" || it.id == "cx" || it.id == "zhs" || it.id == "sportsyun"
        }

    fun byId(id: String): SchoolService? = services.firstOrNull { it.id == id }
}
