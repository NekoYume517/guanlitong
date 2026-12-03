package com.sdmu.guanlitong.data.rating

import java.security.MessageDigest
import java.util.UUID

/**
 * 请求签名原文（服务端 `app/signing.py` 的同一契约）：
 *
 * ```
 * METHOD\nPATH\nsha256hex(原始body)\nTIMESTAMP\nNONCE
 * ```
 *
 * 纯函数，方便 JVM 单测；实际签名由 [DeviceKeyStore] 用 Keystore 里的 EC 私钥完成。
 */
object RatingSigning {

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    fun signatureMessage(
        method: String,
        path: String,
        rawBody: ByteArray,
        timestamp: Long,
        nonce: String,
    ): String = listOf(
        method.uppercase(),
        path,
        sha256Hex(rawBody),
        timestamp.toString(),
        nonce,
    ).joinToString("\n")

    /** 一次性 nonce：只含服务端允许的 `[A-Za-z0-9._:-]{8,128}`。 */
    fun newNonce(): String = UUID.randomUUID().toString().replace("-", "")
}