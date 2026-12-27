package com.ysy.fivegswitch.data

import kotlinx.coroutines.sync.Mutex

/**
 * 全局写入闸门（同一进程内面板 / 磁贴共用）：
 * 整个「写入 + 校验 + 回滚」期间持有，避免面板与磁贴并发写同一张卡、
 * 或一方回滚覆盖另一方刚写入的结果。
 */
object WriteGate {
    const val OWNER_PANEL = "面板"
    const val OWNER_TILE = "磁贴"
    private val mutex = Mutex()

    @Volatile
    private var owner: String? = null

    /** 当前持有者（面板 / 磁贴），无人持有时返回 null */
    fun owner(): String? = owner

    fun tryAcquire(label: String): Boolean {
        if (!mutex.tryLock()) return false
        owner = label
        return true
    }

    fun release() {
        owner = null
        try {
            mutex.unlock()
        } catch (_: Throwable) {
        }
    }
}
