package com.ysy.fivegswitch.core

import android.content.Context

/** 仅保留 Shizuku 写入方案 */
object Backends {
    fun active(context: Context): Backend? {
        ShizukuBackend.attach(context)
        if (ShizukuBackend.ready()) return ShizukuBackend
        // 不在这里自动弹 Shizuku 授权框：读状态（含磁贴刷新）不应打断用户，
        // 授权只由面板里的「去授权」/ 首次引导显式触发。
        return null
    }

    fun shizuku(): ShizukuBackend = ShizukuBackend
}
