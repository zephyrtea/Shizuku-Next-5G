package com.ysy.fivegswitch.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 运行日志总线：内存环形缓冲，自动裁剪（条数 + 字符总量双上限），
 * 支持「全局日志」开关（关闭后不再记录，避免持续膨胀）。
 */
object LogBus {
    const val MAX_ENTRIES = 300
    const val MAX_CHARS = 60_000

    @Volatile
    var loggingEnabled: Boolean = false
        private set

    private val mutex = Mutex()
    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    private val fmt = ThreadLocal.withInitial { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    private fun now(): String = fmt.get()!!.format(Date())

    fun setEnabled(v: Boolean) {
        loggingEnabled = v
    }

    suspend fun add(content: String, level: LogLevel = LogLevel.OK) {
        if (!loggingEnabled) return
        mutex.withLock {
            val entry = LogEntry(now(), content.take(2000), level)
            var next = (_logs.value + entry).takeLast(MAX_ENTRIES)
            var total = next.sumOf { it.content.length }
            var drop = 0
            while (next.size - drop > 1 && total > MAX_CHARS) {
                total -= next[drop].content.length
                drop++
            }
            if (drop > 0) next = next.subList(drop, next.size)
            _logs.value = next
        }
    }

    suspend fun cmd(content: String) = add(content, LogLevel.CMD)
    suspend fun ok(content: String) = add(content, LogLevel.OK)
    suspend fun warn(content: String) = add(content, LogLevel.WARN)
    suspend fun err(content: String) = add(content, LogLevel.ERROR)
    suspend fun close(content: String) = add(content, LogLevel.CLOSE)

    suspend fun clear() { mutex.withLock { _logs.value = emptyList() } }

    fun allText(): String = _logs.value.joinToString("\n") { "${it.time} ${it.content}" }
}
