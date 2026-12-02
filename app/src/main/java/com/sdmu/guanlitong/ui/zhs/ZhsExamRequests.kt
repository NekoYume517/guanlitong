package com.sdmu.guanlitong.ui.zhs

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 作业考试页之间的刷新信号。
 *
 * 列表是独立页面（PageActivity），作答页交卷后返回时列表实例还在，
 * `LaunchedEffect(refreshKey)` 不会重跑；靠这个版本号让列表重新拉一次分数。
 */
object ZhsExamRequests {

    private val _version = MutableStateFlow(0)

    val version: StateFlow<Int> = _version.asStateFlow()

    fun bump() {
        _version.value = _version.value + 1
    }
}
