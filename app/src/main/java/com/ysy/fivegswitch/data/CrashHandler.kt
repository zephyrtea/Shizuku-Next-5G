package com.ysy.fivegswitch.data

import android.content.Context
import android.os.Build
import com.ysy.fivegswitch.R
import com.ysy.fivegswitch.ui.exportText
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 全局异常兜底：未捕获异常经 exportText 写入 Download/双卡5G开关/双卡5G开关-崩溃-时间.txt（最多保留 3 份），
 * 再交给系统默认处理器，避免静默闪退、方便定位。
 */
object CrashHandler {
    private const val MAX_CRASH_FILES = 3

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is Handler) return
        Thread.setDefaultUncaughtExceptionHandler(Handler(app, previous))
    }

    fun record(context: Context, th: Throwable, threadName: String = Thread.currentThread().name): String? {
        return try {
            val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
            val body = buildString {
                append("时间: $stamp\n")
                append("线程: $threadName\n")
                append("版本: ${com.ysy.fivegswitch.BuildConfig.VERSION_NAME} (${com.ysy.fivegswitch.BuildConfig.VERSION_CODE})\n")
                append("机型: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n")
                append("异常: ${th.javaClass.name}: ${th.message}\n\n")
                append("堆栈:\n")
                append(android.util.Log.getStackTraceString(th))
            }
            val name = try { context.getString(R.string.crash_export_prefix) } catch (_: Throwable) { "双卡5G开关-崩溃" }
            exportText(context, name, body, maxFiles = MAX_CRASH_FILES)
        } catch (_: Throwable) {
            null
        }
    }

    private class Handler(private val app: Context, private val previous: Thread.UncaughtExceptionHandler?) :
        Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            record(app, e, t.name)
            try { previous?.uncaughtException(t, e) } catch (_: Throwable) {}
        }
    }
}
