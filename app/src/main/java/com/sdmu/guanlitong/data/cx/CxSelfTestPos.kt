package com.sdmu.guanlitong.data.cx

import kotlin.math.floor
import kotlin.random.Random

/**
 * 旧项目 `enc_utils.py` 的逐行 Kotlin 移植（纯算法，不联网）。
 *
 * `pos` 不是空串：它是 save_answer URL 里的混淆参数
 * `pos=<26位hex>&rd=<float>&value=(x|y)&qid=<qid>&_edt=<ts+r3>`。
 */
object CxSelfTestPos {

    private const val HEX = "f042fcf1f483b05ae5f316d02cdd02d6"
    private const val MOD = (1L shl 31) - 1

    fun getPos(
        uid: String,
        qid: String = "",
        random: Random = Random.Default,
        nowMs: Long = System.currentTimeMillis(),
    ): String {
        val r1 = random.nextInt(0, 10)
        val r2 = random.nextInt(0, 10)
        val ts = nowMs.toString()
        val input = HEX + ts.drop(4) + r1 + r2 + uid
        val h = hashInput(input, isTrusted = false, randEq2 = r1 == 2)
        val hmod = h % 10
        val r3 = "" + r1 + r2 + hmod
        val seed = (if (qid.isNotEmpty()) "_$qid" else "") + "|" + r3
        val coords = "(${random.nextInt(100, 2001)}|${random.nextInt(100, 2001)})"
        val xored = lcgXor(coords, seed, random)
        val rd = random.nextDouble()
        val edt = ts + r3
        val valueUrl = coords.replace("|", "%7C")
        return "pos=$xored&rd=$rd&value=$valueUrl&qid=$qid&_edt=$edt"
    }

    private fun hashInput(s: String, isTrusted: Boolean, randEq2: Boolean): Long {
        var h = 0L
        if (isTrusted && !randEq2) {
            for (c in s) {
                h = (h shl 4) + c.code
                if ((h and 0x70000000L) != 0L) {
                    h = h xor (h shr 0x18)
                    h = h and 0x70000000L.inv()
                }
            }
            h = h and 0x7FFFFFFFL
        } else if (isTrusted && randEq2) {
            for (c in s) h = (h shl 5) - h + c.code
            h = h and 0x7FFFFFFFL
        } else {
            for (c in s) h = (h shl 5) - h + c.code
            h = h and 0xFFFFFFFL
        }
        return h
    }

    private fun seedToCc(seed: String): String =
        seed.map { it.code.toString() }.joinToString("")

    private fun lcgXor(coords: String, seed: String, random: Random): String {
        if (seed.isEmpty()) return ""
        val cc = seedToCc(seed)
        if (cc.length < 5) return ""
        val pos = cc.length / 5
        // Python: cc[pos]+cc[2pos]+cc[3pos]+cc[4pos] 都是单个数字字符。
        val mult = (
            "${cc[pos]}${cc[2 * pos]}${cc[3 * pos]}${cc[4 * pos]}"
            ).toLongOrNull() ?: return ""
        val off = (cc.length / 2).toLong()
        if (mult < 2) return ""
        val extra = random.nextLong(0, 100_000_000L)
        // Python: str(int(cc)+extra)。cc 很长时 int() 也是大整数；加 extra 不会影响
        // 前 10 位（只有长度 ≤15 时才实际算和，避免 Long 溢出）。
        val ccDigits = cc.trimStart('0').ifEmpty { "0" }
        var vs = if (ccDigits.length <= 15) {
            (ccDigits.toLong() + extra).toString()
        } else {
            ccDigits
        }
        if (vs.length > 10) vs = vs.take(10)
        var v = (mult * (vs.toLongOrNull() ?: 0L) + off) % MOD
        val out = StringBuilder()
        for (c in coords) {
            val x = c.code xor floor(v.toDouble() / MOD * 255).toInt()
            out.append("%02x".format(x))
            v = (mult * v + off) % MOD
        }
        return out.toString() + "%08x".format(extra)
    }
}