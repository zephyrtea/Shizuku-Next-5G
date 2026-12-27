package com.ysy.fivegswitch.core

import android.content.Context
import android.provider.Settings

/** 跨模块共用的系统环境读取（避免多处重复实现同一判断） */
object Env {
    /** 是否已安装 Shizuku 管理器（与「服务是否在运行」分开判断） */
    fun isShizukuInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo("moe.shizuku.privileged.api", 0)
        true
    } catch (_: Throwable) {
        false
    }

    /** 是否处于飞行模式 */
    fun isAircraftMode(context: Context): Boolean = try {
        Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1
    } catch (_: Throwable) {
        false
    }
}
