package com.sdmu.guanlitong.data.jwxt

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 验证码识别：离线跑 ddddocr 的 `common_old.ort`（CRNN + CTC，ORT 格式）。
 *
 * 与 ddddocr Python 版保持一致：
 * 1. 按高度 64 等比缩放，转灰度；
 * 2. 归一化到 [-1, 1]，输入形状 `[1, 1, 64, W]`（输入名 `input1`）；
 * 3. 输出是每帧的字符下标，跳过重复帧与空白类 0，再按 charset 映射。
 *
 * 模型和字符集随 APK 打包在 `assets/ddddocr/`，不联网、不上传图片。
 * 只保留 6 位 ASCII 字母数字，作为登录框默认值，用户可改。
 * 分类层已裁到「空白 + 62 个字母数字」（8210 → 63 类，8.2MB → 63KB），
 * 只删未使用的输出行，保留字符的推理结果不变。
 */
object CaptchaOcr {

    private const val CAPTCHA_LENGTH = 6
    private const val MODEL_ASSET = "ddddocr/common_old.ort"
    private const val CHARSET_ASSET = "ddddocr/charset.json"
    private const val INPUT_NAME = "input1"
    private const val TARGET_HEIGHT = 64

    @Volatile
    private var session: OrtSession? = null

    @Volatile
    private var charset: List<String> = emptyList()

    suspend fun recognize(context: Context, bytes: ByteArray): String = withContext(Dispatchers.Default) {
        val bitmap = runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
            .getOrNull() ?: return@withContext ""
        if (bitmap.width <= 0 || bitmap.height <= 0) return@withContext ""

        val session = ensureSession(context) ?: return@withContext ""
        val input = toModelInput(bitmap)
        val env = OrtEnvironment.getEnvironment()
        // ORT 的 FloatBuffer 入参要求直接缓冲区，否则不会拷贝到 native 侧。
        val direct = ByteBuffer.allocateDirect(input.data.size * Float.SIZE_BYTES)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
            .apply {
                put(input.data)
                rewind()
            }
        val tensor = OnnxTensor.createTensor(
            env,
            direct,
            longArrayOf(1, 1, TARGET_HEIGHT.toLong(), input.width.toLong()),
        )
        tensor.use {
            session.run(mapOf(INPUT_NAME to it)).use { result ->
                val output = result.get(0) as? OnnxTensor ?: return@withContext ""
                decode(output.longBuffer, charset)
            }
        }
    }

    /** 首次使用时加载 5MB 的 ORT 格式模型；之后复用同一个 session。 */
    private fun ensureSession(context: Context): OrtSession? {
        session?.let { return it }
        synchronized(this) {
            session?.let { return it }
            return runCatching {
                val appContext = context.applicationContext
                val model = appContext.assets.open(MODEL_ASSET).use { it.readBytes() }
                val options = OrtSession.SessionOptions()
                val created = OrtEnvironment.getEnvironment().createSession(model, options)
                charset = readCharset(appContext)
                session = created
                created
            }.getOrNull()
        }
    }

    private fun readCharset(context: Context): List<String> = runCatching {
        val raw = context.assets.open(CHARSET_ASSET).bufferedReader().use { it.readText() }
        val array = JSONObject(raw).optJSONArray("charset") ?: return emptyList()
        List(array.length()) { array.optString(it) }
    }.getOrDefault(emptyList())

    private class ModelInput(val data: FloatArray, val width: Int)

    private fun toModelInput(bitmap: Bitmap): ModelInput {
        val targetWidth = max(
            1,
            (bitmap.width * TARGET_HEIGHT.toFloat() / bitmap.height.coerceAtLeast(1)).roundToInt(),
        )
        val scaled = Bitmap.createScaledBitmap(bitmap, targetWidth, TARGET_HEIGHT, true)
        val pixels = IntArray(targetWidth * TARGET_HEIGHT)
        scaled.getPixels(pixels, 0, targetWidth, 0, 0, targetWidth, TARGET_HEIGHT)
        val data = FloatArray(pixels.size) { index ->
            val color = pixels[index]
            val gray = 0.299f * Color.red(color) + 0.587f * Color.green(color) + 0.114f * Color.blue(color)
            gray / 127.5f - 1f
        }
        return ModelInput(data, targetWidth)
    }

    private fun decode(buffer: LongBuffer, charset: List<String>): String {
        val indices = LongArray(buffer.remaining())
        buffer.get(indices)
        return decodeIndices(indices, charset)
    }

    /**
     * CTC 贪心解码：跳过重复帧与空白类，再按字符集映射。
     * 纯逻辑，供解码与单测复用。
     */
    internal fun decodeIndices(indices: LongArray, charset: List<String>): String {
        val text = buildString {
            var last = 0L
            indices.forEach { value ->
                if (value == last) return@forEach
                last = value
                if (value > 0 && value < charset.size) append(charset[value.toInt()])
            }
        }
        val cleaned = buildString {
            text.forEach { char ->
                if (char.code < 128 && char.isLetterOrDigit()) append(char)
            }
        }
        return if (cleaned.length <= CAPTCHA_LENGTH) cleaned else cleaned.take(CAPTCHA_LENGTH)
    }
}