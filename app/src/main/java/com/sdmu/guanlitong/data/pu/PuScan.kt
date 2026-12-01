package com.sdmu.guanlitong.data.pu

import org.json.JSONObject

/**
 * 扫码分类（§2.5）。
 *
 * 以 [parse] 为唯一真源，[classify] 只做「payload → UI」的映射，避免两套解析逻辑漂移。
 *
 * 识别顺序（即优先级）：
 * 1. `{` 开头且能解析出 `id`/`activityId` 或 `code` → [PuScanKind.ACTIVITY_CODE]；
 *    注意活动码里 `code` 是**时间戳**，不是用户 uid；
 * 2. `xyhui://user/` 明文 → [PuScanKind.PERSONAL]；
 * 3. 合法 Base64 且 DES 解出 `xyhui://user/` → [PuScanKind.PERSONAL]；
 * 4. 纯数字 10~16 位 → [PuScanKind.BARE_UID]；
 * 5. 其余 → [PuScanKind.TEXT]。
 *
 * 这里只做**本地**判定，不发请求、不抛异常；活动归属校验在 `PuActions` 里做。
 */
object PuScan {

    private const val USER_PREFIX = "xyhui://user/"
    private val UID_RE = Regex("\\d+")
    private val BARE_UID_RE = Regex("\\d{10,16}")

    /** 唯一解析入口。 */
    fun parse(raw: String): PuScanPayload {
        val s = raw.trim()
        if (s.isEmpty()) return PuScanPayload(PuScanKind.TEXT, raw = raw)

        if (s.startsWith("{")) {
            parseActivityCode(s)?.let { return it }
            return PuScanPayload(PuScanKind.TEXT, raw = raw)
        }

        parseUser(s)?.let { return it }

        val plain = PuPersonalCodec.decode(s)
        if (plain.isNotEmpty()) parseUser(plain)?.let { return it }

        if (BARE_UID_RE.matches(s)) {
            return PuScanPayload(PuScanKind.BARE_UID, uid = s, raw = raw)
        }
        return PuScanPayload(PuScanKind.TEXT, raw = raw)
    }

    fun classify(raw: String): PuScanResult {
        val p = parse(raw)
        return when (p.kind) {
            PuScanKind.PERSONAL -> PuScanResult.User(
                uid = p.uid,
                ts = p.ts,
                username = p.title,
                plain = decryptedPlain(raw),
            )

            // 裸数字既可能是 uid 也可能是时间戳，UI 侧沿用旧行为显示为「活动码」；
            // 动作层（PuActions.scanSignIn）走 parse()，按签到对象 uid 处理。
            PuScanKind.BARE_UID -> PuScanResult.Activity(
                mid = p.uid,
                id = 0L,
                title = "",
                type = 1,
            )

            PuScanKind.ACTIVITY_CODE -> PuScanResult.Activity(
                mid = p.ts,
                id = p.activityId,
                title = p.title,
                type = 1,
            )

            PuScanKind.TEXT -> PuScanResult.Text(raw)
        }
    }

    /** 个人码 Base64 → 明文；非法输入返回 `""`。 */
    fun decryptPersonalCode(b64: String): String = PuPersonalCodec.decode(b64)

    private fun decryptedPlain(raw: String): String {
        val s = raw.trim()
        if (s.startsWith(USER_PREFIX)) return s
        return PuPersonalCodec.decode(s)
    }

    private fun parseUser(plain: String): PuScanPayload? {
        if (!plain.startsWith(USER_PREFIX)) return null
        val rest = plain.removePrefix(USER_PREFIX)
        val parts = rest.split("/", limit = 3)
        val uid = parts.getOrNull(0).orEmpty().trim()
        if (!uid.matches(UID_RE)) return null
        val ts = parts.getOrNull(1).orEmpty().trim()
        val username = parts.getOrNull(2).orEmpty()
        return PuScanPayload(
            kind = PuScanKind.PERSONAL,
            uid = uid,
            ts = ts,
            title = username,
            raw = plain,
        )
    }

    /**
     * 主办方签到码：`{"code": <时间戳>, "id": <activityId>, "title": ..., "type": 1}`。
     *
     * `code` 是时间戳，绝不能当用户 uid 用（这是旧实现最严重的错误之一）。
     */
    private fun parseActivityCode(s: String): PuScanPayload? = runCatching {
        val j = JSONObject(s)
        val aid = j.optString("id", j.optString("activityId", "")).trim()
        // `code` 是官方字段；`timestamp` / `mid` 是历史变体，按优先级兜底。
        val ts = j.optString(
            "code",
            j.optString("timestamp", j.optString("mid", "")),
        ).trim()
        if (aid.isEmpty() && ts.isEmpty()) return@runCatching null
        PuScanPayload(
            kind = PuScanKind.ACTIVITY_CODE,
            activityId = aid.toLongOrNull() ?: 0L,
            ts = ts,
            title = j.optString("title", "").ifBlank { j.optString("name", "") },
            raw = s,
        )
    }.getOrNull()
}