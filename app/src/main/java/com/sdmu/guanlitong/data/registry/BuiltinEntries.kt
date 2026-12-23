package com.sdmu.guanlitong.data.registry

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AirportShuttle
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Book
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.CastForEducation
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ElectricalServices
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.EventNote
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.HowToReg
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.LocalShipping
import androidx.compose.material.icons.outlined.LockReset
import androidx.compose.material.icons.outlined.MedicalServices
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.QrCodeScanner
import androidx.compose.material.icons.outlined.RateReview
import androidx.compose.material.icons.outlined.Repeat
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material.icons.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Wifi
import androidx.compose.material.icons.outlined.WorkspacePremium
import androidx.compose.ui.graphics.Color
import com.sdmu.guanlitong.data.CxPage
import com.sdmu.guanlitong.data.FeatureAction
import com.sdmu.guanlitong.data.JwxtPage
import com.sdmu.guanlitong.data.LoginMode
import com.sdmu.guanlitong.data.PuPage
import com.sdmu.guanlitong.data.SchoolService
import com.sdmu.guanlitong.data.SdgyPage
import com.sdmu.guanlitong.data.ServiceFeature
import com.sdmu.guanlitong.data.SportsyunPage
import com.sdmu.guanlitong.data.WidgetType
import com.sdmu.guanlitong.data.ZhsPage

/**
 * 全部内置服务、功能入口与小组件声明。
 *
 * 这里只是“初始数据”，不再被页面直接引用：页面统一读取 [EntryRegistry] / [WidgetCatalog]。
 * 新增内置项在对应列表追加；插件/扩展走运行时 register，不需要改本文件。
 *
 * 每个服务用 [SchoolService.showInFeatures] / [SchoolService.showInAccounts] 声明它是否
 * 出现在「功能」页与「账号管理」页，取代原先按 id 硬编码过滤的写法。
 */
internal object BuiltinEntries {

    val services: List<SchoolService> = listOf(
        SchoolService(
            id = "jwxt",
            name = "教务系统",
            summary = "选课 · 成绩 · 考试安排",
            defaultUrl = "https://jwxt.sdmu.edu.cn/jwglxt/xtgl/login_slogin.html",
            loginMode = LoginMode.WEB,
            icon = Icons.Outlined.School,
            accent = Color(0xFF2F6BFF),
            showInFeatures = true,
            showInAccounts = true,
        ),
        SchoolService(
            id = "grab",
            name = "教务助手",
            summary = "自建教务数据代理",
            defaultUrl = "https://jwxt.bansonic.top",
            loginMode = LoginMode.CREDENTIAL,
            icon = Icons.Outlined.Bolt,
            accent = Color(0xFFF08A24),
            // 只作为教务数据源，不进功能页与账号管理。
            showInFeatures = false,
            showInAccounts = false,
        ),
        SchoolService(
            id = "sdgy",
            name = "山管 App",
            summary = "移动校园 · 统一身份认证",
            defaultUrl = "http://222.206.86.42:8081",
            loginMode = LoginMode.CREDENTIAL,
            icon = Icons.Outlined.PhoneAndroid,
            accent = Color(0xFF1E9E6A),
            showInFeatures = true,
            showInAccounts = true,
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
            showInFeatures = true,
            showInAccounts = true,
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
            showInFeatures = true,
            showInAccounts = true,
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
            showInFeatures = true,
            showInAccounts = true,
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
            showInFeatures = true,
            showInAccounts = true,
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
            // 只作为功能页入口，不需要账号管理里的登录区。
            showInFeatures = true,
            showInAccounts = false,
        ),
        SchoolService(
            id = "express",
            name = "快递助手",
            summary = "查询快递 · 查询取件码 · 出示身份码",
            defaultUrl = "",
            // 五平台账号各自登录，不依赖通用账密表单；在账号管理里作为独立登录渠道出现。
            loginMode = LoginMode.CREDENTIAL,
            icon = Icons.Outlined.LocalShipping,
            accent = Color(0xFF5B6ABF),
            configurable = false,
            requiresAccount = false,
            showInFeatures = true,
            showInAccounts = true,
        ),
    )

    val features: List<ServiceFeature> = listOf(
        ServiceFeature(
            id = "jwxt.timetable",
            serviceId = "jwxt",
            title = "课表",
            subtitle = "按周查看课程",
            icon = Icons.Outlined.CalendarMonth,
            action = FeatureAction.Timetable,
            defaultQuick = true,
        ),
        ServiceFeature(
            id = "jwxt.grades",
            serviceId = "jwxt",
            title = "成绩查询",
            subtitle = "各学期成绩与绩点",
            icon = Icons.Outlined.Assessment,
            action = FeatureAction.Jwxt(JwxtPage.Grades),
            defaultQuick = true,
        ),
        ServiceFeature(
            id = "jwxt.academic",
            serviceId = "jwxt",
            title = "学业进度",
            subtitle = "培养方案完成度 · 学业预警",
            icon = Icons.Outlined.TrendingUp,
            action = FeatureAction.Jwxt(JwxtPage.Academic),
        ),
        ServiceFeature(
            id = "jwxt.retake",
            serviceId = "jwxt",
            title = "重修课程",
            subtitle = "按学期与部门查询重修开课",
            icon = Icons.Outlined.Repeat,
            action = FeatureAction.Jwxt(JwxtPage.Retake),
        ),
        ServiceFeature(
            id = "jwxt.plan",
            serviceId = "jwxt",
            title = "教学计划",
            subtitle = "本专业执行计划与修读要求",
            icon = Icons.Outlined.MenuBook,
            action = FeatureAction.Jwxt(JwxtPage.TeachingPlan),
        ),
        ServiceFeature(
            id = "jwxt.textbooks",
            serviceId = "jwxt",
            title = "教材明细",
            subtitle = "教材、出版社与选用状态",
            icon = Icons.Outlined.AutoStories,
            action = FeatureAction.Jwxt(JwxtPage.Textbooks),
        ),
        ServiceFeature(
            id = "jwxt.textbookOrders",
            serviceId = "jwxt",
            title = "教材预订",
            subtitle = "已选课程 · 预订与退订",
            icon = Icons.Outlined.Book,
            action = FeatureAction.Jwxt(JwxtPage.TextbookOrders),
        ),
        ServiceFeature(
            id = "jwxt.profile",
            serviceId = "jwxt",
            title = "个人信息",
            subtitle = "学籍、班级、专业与学院",
            icon = Icons.Outlined.Person,
            action = FeatureAction.Jwxt(JwxtPage.Profile),
        ),
        ServiceFeature(
            id = "jwxt.exams",
            serviceId = "jwxt",
            title = "考试安排",
            subtitle = "考试时间与考场",
            icon = Icons.Outlined.EventNote,
            action = FeatureAction.Jwxt(JwxtPage.Exams),
        ),
        ServiceFeature(
            id = "jwxt.selection",
            serviceId = "jwxt",
            title = "选课",
            subtitle = "可选与已选课程",
            icon = Icons.Outlined.HowToReg,
            action = FeatureAction.Jwxt(JwxtPage.Selection),
            defaultQuick = true,
        ),
        ServiceFeature(
            id = "jwxt.tasks",
            serviceId = "jwxt",
            title = "抢课任务",
            subtitle = "满员后自动等名额",
            icon = Icons.Outlined.Bolt,
            action = FeatureAction.Jwxt(JwxtPage.Tasks),
            grabSourceOnly = true,
        ),
        ServiceFeature(
            id = "sdgy.timetable",
            serviceId = "sdgy",
            title = "课表",
            subtitle = "按周查看 · 课程详情",
            icon = Icons.Outlined.CalendarMonth,
            action = FeatureAction.Timetable,
        ),
        ServiceFeature(
            id = "sdgy.pay",
            serviceId = "sdgy",
            title = "一卡通",
            subtitle = "余额 · 付款码",
            icon = Icons.Outlined.CreditCard,
            action = FeatureAction.Sdgy(SdgyPage.Pay),
        ),
        ServiceFeature(
            id = "sdgy.power",
            serviceId = "sdgy",
            title = "宿舍用电",
            subtitle = "剩余电量 · 近 14 天用量",
            icon = Icons.Outlined.ElectricalServices,
            action = FeatureAction.Sdgy(SdgyPage.Power),
        ),
        ServiceFeature(
            id = "sdgy.shot",
            serviceId = "sdgy",
            title = "请销假",
            subtitle = "生成申请图片",
            icon = Icons.Outlined.EditNote,
            action = FeatureAction.Sdgy(SdgyPage.Shot),
        ),
        ServiceFeature(
            id = "sdgy.dpxt",
            serviceId = "sdgy",
            title = "督评评教",
            subtitle = "评教任务 · 一键评教",
            icon = Icons.Outlined.RateReview,
            action = FeatureAction.Sdgy(SdgyPage.Dpxt),
        ),
        ServiceFeature(
            id = "pu.activities",
            serviceId = "pu",
            title = "活动列表",
            subtitle = "全部活动 · 搜索",
            icon = Icons.Outlined.EventNote,
            action = FeatureAction.Pu(PuPage.Activities),
        ),
        ServiceFeature(
            id = "pu.mine",
            serviceId = "pu",
            title = "我的活动",
            subtitle = "进行中 · 已结束",
            icon = Icons.Outlined.History,
            action = FeatureAction.Pu(PuPage.Mine),
        ),
        ServiceFeature(
            id = "pu.credit",
            serviceId = "pu",
            title = "学时统计",
            subtitle = "总量 · 按年聚合",
            icon = Icons.Outlined.WorkspacePremium,
            action = FeatureAction.Pu(PuPage.Credit),
        ),
        ServiceFeature(
            id = "pu.friends",
            serviceId = "pu",
            title = "好友",
            subtitle = "关注 · 粉丝 · 互关",
            icon = Icons.Outlined.People,
            action = FeatureAction.Pu(PuPage.Friends),
        ),
        ServiceFeature(
            id = "pu.scan",
            serviceId = "pu",
            title = "签到员扫码",
            subtitle = "扫学生个人码 · 代签到",
            icon = Icons.Outlined.QrCodeScanner,
            action = FeatureAction.Pu(PuPage.Scan),
        ),
        ServiceFeature(
            id = "pu.personalcode",
            serviceId = "pu",
            title = "二维码签到",
            subtitle = "出示二维码 · 30 秒刷新",
            icon = Icons.Outlined.QrCode2,
            action = FeatureAction.Pu(PuPage.PersonalCode),
        ),
        ServiceFeature(
            id = "cx.courses",
            serviceId = "cx",
            title = "我的课程",
            subtitle = "课程封面 · 教师",
            icon = Icons.AutoMirrored.Outlined.MenuBook,
            action = FeatureAction.Cx(CxPage.Courses),
        ),
        ServiceFeature(
            id = "cx.sign",
            serviceId = "cx",
            title = "签到",
            subtitle = "进行中 · 记录",
            icon = Icons.Outlined.TaskAlt,
            action = FeatureAction.Cx(CxPage.Sign),
        ),
        ServiceFeature(
            id = "cx.checkin",
            serviceId = "cx",
            title = "自动签到",
            subtitle = "签到 · 签退 · 定位",
            icon = Icons.Outlined.HowToReg,
            action = FeatureAction.Cx(CxPage.SignSettings),
        ),
        ServiceFeature(
            id = "cx.notices",
            serviceId = "cx",
            title = "收件箱",
            subtitle = "通知 · 签到 · 作业",
            icon = Icons.Outlined.Email,
            action = FeatureAction.Cx(CxPage.Inbox),
        ),
        ServiceFeature(
            id = "zhs.courses",
            serviceId = "zhs",
            title = "我的课程",
            subtitle = "共享课 · 翻转课",
            icon = Icons.Outlined.CastForEducation,
            action = FeatureAction.Zhs(ZhsPage.Courses),
        ),
        ServiceFeature(
            id = "sportsyun.current",
            serviceId = "sportsyun",
            title = "当前体测",
            subtitle = "项目成绩 · 总分与结论",
            icon = Icons.Outlined.FitnessCenter,
            action = FeatureAction.Sportsyun(SportsyunPage.Current),
        ),
        ServiceFeature(
            id = "sportsyun.history",
            serviceId = "sportsyun",
            title = "历年体测",
            subtitle = "学年成绩与等级",
            icon = Icons.Outlined.History,
            action = FeatureAction.Sportsyun(SportsyunPage.History),
        ),
        ServiceFeature(
            id = "sportsyun.prescription",
            serviceId = "sportsyun",
            title = "运动处方",
            subtitle = "健康诊断与锻炼建议",
            icon = Icons.Outlined.MedicalServices,
            action = FeatureAction.Sportsyun(SportsyunPage.Prescription),
        ),
        ServiceFeature(
            id = "sportsyun.standards",
            serviceId = "sportsyun",
            title = "评分标准",
            subtitle = "男女生 · BMI · 加分",
            icon = Icons.Outlined.Assessment,
            action = FeatureAction.Sportsyun(SportsyunPage.Standards),
        ),
        ServiceFeature(
            id = "sportsyun.password",
            serviceId = "sportsyun",
            title = "修改密码",
            subtitle = "修改体测账号密码",
            icon = Icons.Outlined.LockReset,
            action = FeatureAction.Sportsyun(SportsyunPage.Password),
        ),
        ServiceFeature(
            id = "srun.login",
            serviceId = "srun",
            title = "校园网认证",
            subtitle = "登录 · 注销 · 联网状态",
            icon = Icons.Outlined.Wifi,
            action = FeatureAction.Srun,
        ),
        // 快递助手：五平台账号登录 + 独立页面（Routes.EXPRESS_PICKUP）。
        ServiceFeature(
            id = "express.hub",
            serviceId = "express",
            title = "快递助手",
            subtitle = "查询快递 · 取件码 · 身份码",
            icon = Icons.Outlined.LocalShipping,
            action = FeatureAction.Route("express_pickup"),
        ),
        ServiceFeature(
            id = "express.lookup",
            serviceId = "express",
            title = "查询快递",
            subtitle = "按单号查物流与取件码",
            icon = Icons.Outlined.QrCodeScanner,
            action = FeatureAction.Route("express_pickup/Lookup"),
        ),
        ServiceFeature(
            id = "express.pickup",
            serviceId = "express",
            title = "查询取件码",
            subtitle = "单号 + 手机尾号查驿站取件码",
            icon = Icons.Outlined.LocalShipping,
            action = FeatureAction.Route("express_pickup/Lookup/pickup"),
        ),
        ServiceFeature(
            id = "express.idcode",
            serviceId = "express",
            title = "出示身份码",
            subtitle = "淘宝 · 拼多多 · 京东 · 顺丰 · 如意邻里",
            icon = Icons.Outlined.QrCode2,
            action = FeatureAction.Route("express_pickup/Identity"),
        ),
        // 快递助手快捷深链：平台、包名与深链全部集中在 ExpressLinks，这里只声明入口。
        ServiceFeature(
            id = "express.cainiao",
            serviceId = "express",
            title = "菜鸟身份码",
            subtitle = "驿站身份码",
            icon = Icons.Outlined.LocalShipping,
            action = FeatureAction.Express("cainiao"),
        ),
        ServiceFeature(
            id = "express.taobao",
            serviceId = "express",
            title = "淘宝身份码",
            subtitle = "取件码页面",
            icon = Icons.Outlined.ShoppingBag,
            action = FeatureAction.Express("taobao"),
        ),
        ServiceFeature(
            id = "express.pinduoduo",
            serviceId = "express",
            title = "拼多多身份码",
            subtitle = "取件身份码",
            icon = Icons.Outlined.Storefront,
            action = FeatureAction.Express("pinduoduo"),
        ),
        ServiceFeature(
            id = "express.jd",
            serviceId = "express",
            title = "京东身份码",
            subtitle = "出库码",
            icon = Icons.Outlined.Inventory2,
            action = FeatureAction.Express("jd"),
        ),
        ServiceFeature(
            id = "express.sf",
            serviceId = "express",
            // 顺丰没有公开的身份码深链，只能拉起 App 首页，所以标题不写「身份码」。
            title = "顺丰",
            subtitle = "打开顺丰 App",
            icon = Icons.Outlined.AirportShuttle,
            action = FeatureAction.Express("sf"),
        ),
    )

    /**
     * 内置小组件描述，从现有 [WidgetType] 枚举生成，保证顺序与行为完全不变。
     * [WidgetType.Plugin] 是插件卡片的承载类型，由插件注册表动态注册，不算内置项。
     */
    val widgets: List<WidgetDescriptor> =
        WidgetType.entries.filter { it != WidgetType.Plugin }.map { WidgetDescriptor.of(it) }
}
