package com.sdmu.guanlitong.data.llm

/**
 * 大模型服务的三种 API 形态。
 *
 * [AUTO] 只是表单里的待探测值，真正发请求前必须解析成具体格式；
 * 持久化 id 与显示名分离，改名不会让旧配置失效。
 */
enum class LlmApiFormat(val id: String, val displayName: String) {
    AUTO("auto", "自动探测"),
    CHAT_COMPLETIONS("chat_completions", "Chat Completions"),
    RESPONSES("responses", "Responses"),
    ANTHROPIC("anthropic", "Anthropic");

    companion object {
        /** 旧配置缺字段或写入未知值时回退自动探测，不抛异常。 */
        fun fromId(id: String?): LlmApiFormat =
            entries.firstOrNull { it.id == id } ?: AUTO
    }
}
