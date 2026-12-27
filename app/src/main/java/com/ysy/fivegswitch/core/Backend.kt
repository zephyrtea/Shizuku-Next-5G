package com.ysy.fivegswitch.core

import java.io.InputStream
import java.nio.charset.StandardCharsets

abstract class Backend {
    abstract fun detail(): String
    abstract fun exec(cmd: String): Result
    abstract fun id(): String
    abstract fun ready(): Boolean

    data class Result(val code: Int, val out: String, val err: String) {
        fun ok(): Boolean = code == 0
        fun text(): String = if (out.isNotEmpty()) out else err
    }

    protected fun pump(inputStream: InputStream?, sb: StringBuilder): Thread? {
        if (inputStream == null) return null
        val t = Thread {
            val buf = ByteArray(4096)
            while (true) {
                try {
                    val n = inputStream.read(buf)
                    if (n <= 0) return@Thread
                    sb.append(String(buf, 0, n, StandardCharsets.UTF_8))
                } catch (_: Throwable) {
                    return@Thread
                }
            }
        }
        t.isDaemon = true
        t.start()
        return t
    }
}
