package com.ysy.fivegswitch.data

import android.content.Context
import com.ysy.fivegswitch.core.Backends
import com.ysy.fivegswitch.fiveg.AospBridge
import com.ysy.fivegswitch.fiveg.FiveG
import com.ysy.fivegswitch.fiveg.MiuiSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 写入适配层：委托 zip 权威的 FiveG.setStrict，
 * 全部 shell 调用在 Dispatchers.IO，超时由 FiveG 内部控制；
 * 面板 / 磁贴之间的跨入口互斥由 WriteGate 负责。
 */
class ShizukuNrWriter(private val context: Context) {

    /**
     * 供 UI 强制写入：直接按目标布尔值写入，可回滚。
     * 已获 WRITE_SECURE_SETTINGS 直写权限但 Shizuku 未连接时，允许 backend 为空走「仅写源头键」降级路径。
     */
    suspend fun writeSlot(slot: Int, enable: Boolean, forceAll: Boolean, isCancelled: () -> Boolean): FiveG.Report =
        withContext(Dispatchers.IO) {
            val backend = Backends.active(context)
            if (backend == null && !MiuiSettings.canDirect(context)) {
                throw FiveG.WriteException(-1, -1, -1L, "Shizuku 未授权或服务已断开，且没有直写权限")
            }
            FiveG.setStrict(context, backend, enable, slot, forceAll, isCancelled)
        }

    /** 供 UI 中止/失败时按原 mask 回滚单卡 */
    suspend fun rollbackSlot(slot: Int, originalMask: Long): String = withContext(Dispatchers.IO) {
        if (originalMask < 0) return@withContext "原状态未知，跳过回滚"
        val backend = Backends.active(context) ?: return@withContext "无后端"
        AospBridge.setMaskViaShell(backend, slot, originalMask)
    }
}
