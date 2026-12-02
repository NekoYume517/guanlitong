package com.sdmu.guanlitong.plugin

import android.util.Log
import com.sdmu.guanlitong.BuildConfig
import java.io.File
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.X509EncodedKeySpec
import java.util.Base64

/**
 * 动态插件校验：API 版本、Compose 版本、classes.dex 哈希，以及可选的 detached 签名。
 *
 * 说明：
 * - 哈希在 manifest 提供时强制校验；未提供哈希时仅 Debug 放行。
 * - 签名公钥配置后，manifest 必须带 signature 且校验通过；公钥留空时只记录警告。
 *   公钥属于宿主发布配置，不应该由插件或远端下发。
 */
object PluginVerifier {
    private const val TAG = "PluginVerifier"

    /** 宿主编译使用的 Compose BOM；插件 manifest 声明后必须一致。 */
    const val HOST_COMPOSE_VERSION = "2026.11.01"

    /** 配置后启用签名强校验；格式为 X.509 SubjectPublicKeyInfo 的 Base64。 */
    const val SIGNING_PUBLIC_KEY_BASE64 = ""

    fun verify(manifest: PluginManifest, dir: File): Boolean =
        verifyDetailed(manifest, dir) == null

    /** 返回 null 表示通过，否则返回可直接展示的失败原因。 */
    fun verifyDetailed(manifest: PluginManifest, dir: File): String? {
        if (manifest.apiVersion > PLUGIN_API_VERSION) {
            return "插件 API 版本 ${manifest.apiVersion} 高于宿主支持的 $PLUGIN_API_VERSION"
        }
        PluginVersionMatcher.check(manifest, BuildConfig.VERSION_NAME)?.let { return it }

        val compose = manifest.composeVersion
        if (!compose.isNullOrBlank() && compose != HOST_COMPOSE_VERSION) {
            return "插件 Compose 版本 $compose 与宿主 $HOST_COMPOSE_VERSION 不一致"
        }
        val dex = File(dir, "classes.dex")
        if (!dex.isFile) return "插件缺少 classes.dex"

        val expected = manifest.sha256
        if (!expected.isNullOrBlank()) {
            if (!sha256(dex).equals(expected, ignoreCase = true)) {
                return "classes.dex 哈希不匹配"
            }
        } else if (!BuildConfig.DEBUG) {
            return "正式版要求 manifest.sha256"
        }

        val signature = manifest.signature
        if (SIGNING_PUBLIC_KEY_BASE64.isNotBlank()) {
            if (signature.isNullOrBlank() || !verifySignature(dex.readBytes(), signature)) {
                return "插件签名无效"
            }
        } else if (!signature.isNullOrBlank()) {
            Log.w(TAG, "插件 ${manifest.id} 带签名但宿主未配置公钥，已跳过签名校验")
        }
        return null
    }

    fun sha256(file: File): String = sha256(file.readBytes())

    fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    private fun verifySignature(data: ByteArray, signatureBase64: String): Boolean = runCatching {
        val keyBytes = Base64.getDecoder().decode(SIGNING_PUBLIC_KEY_BASE64)
        val key = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(keyBytes))
        val verifier = Signature.getInstance("SHA256withRSA").apply {
            initVerify(key)
            update(data)
        }
        verifier.verify(Base64.getDecoder().decode(signatureBase64))
    }.getOrDefault(false)
}
