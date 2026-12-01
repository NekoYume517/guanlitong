package com.sdmu.guanlitong.data.sportsyun

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

const val SPORTSYUN_SERVICE_ID = "sportsyun"
const val SPORTSYUN_BASE_URL = "http://sdgl.sportsyun.cn/"
const val SPORTSYUN_PASSWORD_PATH = "student/modifyPassword.jsp"
const val SPORTSYUN_PASSWORD_URL = SPORTSYUN_BASE_URL + SPORTSYUN_PASSWORD_PATH

/** 服务端原始字符串一律保留，不能按经验补单位或重新计算成绩。 */
data class SportsyunScore(
    val name: String,
    val result: String,
    val score: String,
    val level: String,
)

data class SportsyunCurrent(
    val items: List<SportsyunScore>,
    val bonus: String,
    val deduction: String,
    val totalScore: String,
    val grade: String,
)

data class SportsyunHistoryRecord(
    val academicYear: String,
    val totalScore: String,
    val grade: String,
)

data class SportsyunPrescription(
    val metrics: List<SportsyunScore>,
    val totalScore: String,
    val bonus: String,
    val deduction: String,
    val diagnosis: String,
    val exercises: List<Pair<String, String>>,
)

data class SportsyunStandardEntry(
    val level: String,
    val score: String,
    val values: List<String>,
)

data class SportsyunStandardTable(
    val title: String,
    val metrics: List<String>,
    val entries: List<SportsyunStandardEntry>,
    val weights: List<Pair<String, String>>,
)

data class SportsyunGrid(val title: String, val rows: List<List<String>>)

data class SportsyunStandards(
    val male: SportsyunStandardTable,
    val female: SportsyunStandardTable,
    val bmi: SportsyunGrid,
    val bonus: SportsyunGrid,
)

/** 登录被接受但仍需修改密码时，会话保留用于原生的改密提交。 */
data class SportsyunSession(
    val cookies: Map<String, String>,
    val requiresPasswordChange: Boolean = false,
)

enum class SportsyunErrorKind {
    AUTH,
    PASSWORD_REQUIRED,
    INITIAL_PASSWORD,
    NETWORK,
    SERVER,
    PARSE,
}

class SportsyunException(
    val kind: SportsyunErrorKind,
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

fun Throwable.sportsyunMessage(): String = when {
    this is SportsyunException -> message ?: when (kind) {
        SportsyunErrorKind.AUTH -> "登录已过期"
        SportsyunErrorKind.PASSWORD_REQUIRED -> "重新登录需要输入密码"
        SportsyunErrorKind.INITIAL_PASSWORD -> "请先修改初始密码"
        SportsyunErrorKind.NETWORK -> "网络连接失败"
        SportsyunErrorKind.SERVER -> "体测服务暂时不可用"
        SportsyunErrorKind.PARSE -> "体测数据格式有变化"
    }
    this is UnknownHostException -> "找不到体测服务器，请检查网络"
    this is SocketTimeoutException -> "连接体测服务器超时"
    this is IOException -> "网络连接失败"
    else -> "体测数据没有加载成功"
}
