package com.sdmu.guanlitong.data.rating

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.Signature
import java.security.spec.ECGenParameterSpec

/**
 * 设备身份密钥：Android Keystore 里的 EC P-256 密钥对。
 *
 * - `device_key` = 公钥 SPKI DER 的 SHA-256 小写 hex；
 * - 绑定时上报 base64(SPKI DER)，服务端也接受这种格式；
 * - 写请求用 ECDSA/SHA-256 签名（DER 编码后 base64）。
 *
 * Keystore 私钥不可导出；签名格式与 `server/app/signing.py` 对齐。
 */
class DeviceKeyStore {

    @Synchronized
    fun deviceKey(): String = RatingSigning.sha256Hex(publicKeyDer())

    @Synchronized
    fun publicKeyBase64(): String = Base64.encodeToString(publicKeyDer(), Base64.NO_WRAP)

    /** 对签名原文签名，返回 base64(DER ECDSA)。 */
    @Synchronized
    fun sign(message: String): String {
        val signature = Signature.getInstance("SHA256withECDSA")
        signature.initSign(keyPair().private)
        signature.update(message.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(signature.sign(), Base64.NO_WRAP)
    }

    private fun publicKeyDer(): ByteArray = keyPair().public.encoded

    private fun keyPair(): java.security.KeyPair {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getEntry(ALIAS, null) as? KeyStore.PrivateKeyEntry)?.let { entry ->
            return java.security.KeyPair(entry.certificate.publicKey, entry.privateKey)
        }
        val generator = KeyPairGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_EC,
            ANDROID_KEYSTORE,
        )
        generator.initialize(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_SIGN)
                .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .build()
        )
        return generator.generateKeyPair()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "guanlitong_rating_device_key"
    }
}