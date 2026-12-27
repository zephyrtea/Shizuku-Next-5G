package com.ysy.fivegswitch.tile

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * 开机完成 / 覆盖安装完成后主动让磁贴刷新：
 * - 背景：SystemUI 在重启或应用更新后仍显示磁贴「上次保存的渲染状态」，TileService 只有被
 *   SystemUI bind（展开快捷面板 / requestListeningState）后才会回读真实 5G 状态。
 *   因此重启后、首次展开面板前，磁贴可能与真实状态不一致——此时 Shizuku 服务通常尚未启动，
 *   磁贴应显示「Shizuku 未连接」并置灰，而不是重启前的旧开关状态。
 * - 职责只有一件事：触发 TileService.requestListeningState → SystemUI 重 bind 磁贴 →
 *   NrTileService.onStartListening → 既有真实回读渲染（与面板展开、点击后刷新共用同一套逻辑）。
 * - 不读状态、不写 shell、不启动前台服务、不加常驻通知；接收器在收到广播后立即结束。
 * - BOOT_COMPLETED 需要 RECEIVE_BOOT_COMPLETED 权限；MY_PACKAGE_REPLACED 是系统在覆盖安装
 *   （adb install -r / 应用商店更新）后自动发出的受保护广播，不需要任何权限。
 */
class TileStateRefreshReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                Log.i(TAG, "BOOT_COMPLETED → request tile listening")
                NrTileService.requestSync(context)
            }
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                Log.i(TAG, "MY_PACKAGE_REPLACED → request tile listening")
                NrTileService.requestSync(context)
            }
        }
    }

    private companion object {
        const val TAG = "5GSwitch"
    }
}
