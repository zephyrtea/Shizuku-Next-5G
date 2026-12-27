package com.ysy.fivegswitch.fiveg

/**
 * 位图常量与运算 —— 原样沿用 zip 权威实现 fiveg/Mask.java。
 * NR = 1<<19 (0x80000)，ALL = 0xDFBFF，NO_NR = 0x5FBFF，20 位位图。
 * 禁止改动 shell 命令与位图算法。
 */
object NrBitmap {
    const val ALL = 916479L        // 0xDFBFF 全制式含 NR
    const val NO_NR = 392191L      // 0x5FBFF 全制式不含 NR
    const val NR = 524288L         // 1<<19 = 0x80000
    const val LTE = 4096L
    const val LTE_CA = 262144L
    const val IWLAN = 131072L
    private val NAMES = arrayOf("GPRS", "EDGE", "UMTS", "HSDPA", "HSUPA", "HSPA", "LTE", "HSPA+", "GSM", "TD_SCDMA", "LTE_CA", "NR")
    private val BITS = longArrayOf(1, 2, 4, 128, 256, 512, LTE, 16384, 32768, 65536, LTE_CA, NR)

    fun hasNr(mask: Long): Boolean = (mask and NR) != 0L

    fun withNr(maskInput: Long, on: Boolean): Long {
        var mask = maskInput
        if (mask <= 0) mask = if (on) ALL else NO_NR
        val result = (if (on) mask or NR else mask and (-NR - 1)) and 1048575L // 0xFFFFF 保留 20 位
        return if (result == 0L) (if (on) ALL else NO_NR) else result
    }

    fun fromNames(input: String?): Long {
        if (input == null) return -1L
        val s = input.trim()
        if (s.isEmpty()) return -1L
        if (s.matches(Regex("[01]{4,20}"))) {
            return s.toLongOrNull(2) ?: -1L
        }
        if (s.startsWith("0x") || s.startsWith("0X")) {
            return s.substring(2).toLongOrNull(16) ?: -1L
        }
        if (s.matches(Regex("[0-9]{1,9}"))) {
            return s.toLongOrNull() ?: -1L
        }
        var mask = 0L
        var matched = 0
        for (tok in s.split(Regex("[|&,;\\s]+"))) {
            val t = tok.trim()
            if (t.isEmpty()) continue
            for (i in NAMES.indices) {
                if (NAMES[i].equals(t, ignoreCase = true)) {
                    mask = mask or BITS[i]
                    matched++
                    break
                }
            }
        }
        return if (matched > 0) mask else -1L
    }

    fun toBinary(mask: Long): String {
        var s = java.lang.Long.toBinaryString(mask and 1048575L)
        while (s.length < 20) s = "0$s"
        return s
    }

    fun toHex(mask: Long): String = if (mask < 0) "-" else "0x${java.lang.Long.toHexString(mask)}"

    fun describe(mask: Long): String {
        if (mask < 0) return "读不到"
        val sb = StringBuilder(toHex(mask)).append(" [")
        var first = true
        for (i in NAMES.indices) {
            if ((BITS[i] and mask) != 0L) {
                if (!first) sb.append('|')
                sb.append(NAMES[i])
                first = false
            }
        }
        return sb.append(']').toString()
    }
}

/** 兼容旧命名 */
internal typealias Mask = NrBitmap
