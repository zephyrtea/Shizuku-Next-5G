package com.ysy.fivegswitch.data

import android.content.Context
import com.ysy.fivegswitch.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 切换历史：最多 12 条，持久化到 DataStore，重启不丢 */
object HistoryStore {
    private const val MAX = 12
    private const val SEP = "\t"

    /** 切换结果文案统一常量（新增时在 resultKind 中补充分类） */
    const val RESULT_OK = "成功"
    const val RESULT_ABORT_ROLLED = "已中止·已回滚"
    const val RESULT_ABORT_UNROLLED = "已中止·回滚未完成"
    const val RESULT_FAIL_ROLLED = "失败·已回滚"
    const val RESULT_FAIL_UNROLLED = "失败·回滚未完成"
    const val RESULT_DROP_ROLLED = "掉线·已回滚"
    const val RESULT_DROP_UNROLLED = "掉线·回滚未完成"
    const val RESULT_BUSY = "被占用·未执行"

    /** 结果文案 → 徽章分类（兼容历史版本已持久化的中文结果串） */
    fun resultKind(result: String): HistoryResult = when {
        result == RESULT_OK -> HistoryResult.OK
        result == RESULT_ABORT_ROLLED -> HistoryResult.ABORTED
        result == RESULT_ABORT_UNROLLED -> HistoryResult.ABORTED_INCOMPLETE
        result.startsWith("掉线") -> HistoryResult.DISCONNECTED
        result.startsWith("失败") -> HistoryResult.FAILED
        else -> HistoryResult.BUSY
    }
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var appContext: Context? = null
    private val _history = MutableStateFlow<List<HistoryEntry>>(emptyList())
    val history: StateFlow<List<HistoryEntry>> = _history.asStateFlow()

    private val fmt = ThreadLocal.withInitial { SimpleDateFormat("HH:mm:ss", Locale.getDefault()) }

    fun attach(ctx: Context) {
        appContext = ctx.applicationContext
        scope.launch {
            try {
                val raw = Prefs.historyRaw(ctx.applicationContext).first()
                val parsed = decode(raw)
                if (parsed.isNotEmpty()) mutex.withLock { if (_history.value.isEmpty()) _history.value = parsed }
            } catch (_: Throwable) {}
        }
    }

    suspend fun add(target: String, action: String, result: String) {
        mutex.withLock {
            val entry = HistoryEntry(fmt.get()!!.format(Date()), target, action, result)
            val next = (listOf(entry) + _history.value).take(MAX)
            _history.value = next
            persist(next)
        }
    }

    suspend fun clear() {
        mutex.withLock {
            _history.value = emptyList()
            persist(emptyList())
        }
    }

    private suspend fun persist(list: List<HistoryEntry>) {
        val ctx = appContext ?: return
        try {
            val raw = list.joinToString("\n") { "${it.time}$SEP${it.target}$SEP${it.action}$SEP${it.result}" }
            Prefs.setHistoryRaw(ctx, raw)
        } catch (_: Throwable) {}
    }

    private fun decode(raw: String): List<HistoryEntry> {
        if (raw.isBlank()) return emptyList()
        return raw.lineSequence().mapNotNull { line ->
            val p = line.split(SEP)
            if (p.size >= 4) HistoryEntry(p[0], p[1], p[2], p[3]) else null
        }.take(MAX).toList()
    }

    fun recent(): List<HistoryEntry> = _history.value.take(MAX)
}
