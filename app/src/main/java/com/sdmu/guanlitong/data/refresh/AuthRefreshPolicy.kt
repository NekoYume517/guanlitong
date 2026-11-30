package com.sdmu.guanlitong.data.refresh

/**
 * 自动重登代次只消费一次：页面记住已处理代次，之后重新进入仍走 30 分钟 TTL。
 * 首次进入时若进程内已有重登代次（>0），视为一次待处理变化。
 */
object AuthRefreshPolicy {
    const val INITIAL_HANDLED_GENERATION = 0

    fun shouldForce(handledGeneration: Int, currentGeneration: Int): Boolean =
        currentGeneration != handledGeneration
}

/** 进程内消费重登代次：同一代次只触发一次强制刷新，页面重建/重进不会重复。 */
class AuthGenerationTracker(
    initialHandledGeneration: Int = AuthRefreshPolicy.INITIAL_HANDLED_GENERATION,
) {
    private var handledGeneration = initialHandledGeneration

    @Synchronized
    fun consume(currentGeneration: Int): Boolean {
        val force = AuthRefreshPolicy.shouldForce(handledGeneration, currentGeneration)
        if (force) handledGeneration = currentGeneration
        return force
    }
}
