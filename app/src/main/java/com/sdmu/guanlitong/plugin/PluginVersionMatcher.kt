package com.sdmu.guanlitong.plugin

/**
 * 宿主版本约束匹配。
 *
 * 匹配对象是宿主 App 版本 `BuildConfig.VERSION_NAME`，不是 plugin-api 的 apiVersion；
 * apiVersion 仍由 [PluginVerifier] 单独做二进制契约握手。
 *
 * 单个条件支持：
 * - 精确 `1.6.1`
 * - 区间 `1-2`（主版本 1~2）、`1.5-1.7`
 * - 比较 `>=1.5`、`<=2`、`>1`、`<2`、`==1.6.1`
 * - 正则 `regex:^1\\.[0-9.]+$`，或以 `^` 开头 / `$` 结尾的字符串
 *
 * 数组内多个条件 OR；空数组视为兼容。`minHostVersion` 作为旧字段回退为 `>=x`。
 */
object PluginVersionMatcher {

    private val RANGE = Regex("^([0-9][0-9.]*)\\s*-\\s*([0-9][0-9.]*)$")
    private val OPERATORS = listOf(">=", "<=", "==", ">", "<", "=")

    /** 返回 null 表示兼容，否则返回可直接展示的原因。 */
    fun check(manifest: PluginManifest, hostVersion: String): String? {
        val constraints = manifest.hostVersionConstraints
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .ifEmpty {
                manifest.minHostVersion
                    .takeIf { it.isNotBlank() }
                    ?.let { listOf(">=$it") }
                    .orEmpty()
            }
        if (constraints.isEmpty()) return null
        if (constraints.any { matches(it, hostVersion) }) return null
        return "宿主版本 $hostVersion 不满足插件要求：${constraints.joinToString(" | ")}"
    }

    fun matches(constraint: String, hostVersion: String): Boolean {
        val value = constraint.trim()
        if (value.isEmpty()) return false
        if (value.startsWith("regex:", ignoreCase = true)) {
            return matchesRegex(value.substringAfter(':').trim(), hostVersion)
        }
        if (value.startsWith("^") || value.endsWith("$")) {
            return matchesRegex(value, hostVersion)
        }
        for (operator in OPERATORS) {
            if (!value.startsWith(operator)) continue
            val target = value.substring(operator.length).trim()
            val compared = compareVersions(hostVersion, target)
            return when (operator) {
                ">=" -> compared >= 0
                "<=" -> compared <= 0
                ">" -> compared > 0
                "<" -> compared < 0
                else -> compared == 0
            }
        }
        RANGE.matchEntire(value)?.let { match ->
            val low = match.groupValues[1]
            val high = match.groupValues[2]
            // 上限只比较写出来的段数：1-2 表示主版本 1 或 2，不会把 2.0.1 判为越界。
            return compareVersions(hostVersion, low) >= 0 &&
                comparePrefix(hostVersion, high) <= 0
        }
        return compareVersions(hostVersion, value) == 0
    }

    private fun matchesRegex(pattern: String, hostVersion: String): Boolean =
        runCatching { Regex(pattern).matches(hostVersion) }.getOrDefault(false)

    private fun parts(version: String): List<Int> =
        version.split('.').map { it.toIntOrNull() ?: 0 }

    private fun compareVersions(left: String, right: String): Int {
        val a = parts(left)
        val b = parts(right)
        val size = maxOf(a.size, b.size)
        for (index in 0 until size) {
            val x = a.getOrElse(index) { 0 }
            val y = b.getOrElse(index) { 0 }
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    private fun comparePrefix(value: String, target: String): Int {
        val a = parts(value)
        val b = parts(target)
        for (index in b.indices) {
            val x = a.getOrElse(index) { 0 }
            val y = b[index]
            if (x != y) return x.compareTo(y)
        }
        return 0
    }
}
