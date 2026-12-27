package com.ysy.fivegswitch.fiveg

import android.content.Context
import com.ysy.fivegswitch.BuildConfig
import com.ysy.fivegswitch.Prefs
import com.ysy.fivegswitch.core.Backends
import com.ysy.fivegswitch.data.LogBus

/**
 * 系统省电策略名单自愈（小米 / 澎湃 OS）：
 * PowerKeeper 只在开机（或进程重建）时计算一次「无桌面启动图标应用」名单（user_de_configured_apps），
 * 被写进该名单的应用在「应用信息 → 省电策略 / 电量消耗」里会看不到四档省电策略。
 * 旧版本（没有启动入口时）已被写进名单，覆盖安装新版本并不会触发 PowerKeeper 重算，
 * 因此这里在版本变化后通过 Shizuku（shell）重启一次 PowerKeeper，让它按当前启动入口重新计算名单。
 * 每个版本只执行一次；没有 Shizuku 授权时跳过，等授权后（刷新 / 磁贴刷新）再补做。
 */
object PowerKeeperFix {
    private const val PKG = "com.miui.powerkeeper"

    private fun installed(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(PKG, 0)
        true
    } catch (_: Throwable) {
        false
    }

    /** @return true 表示本次真正重启了 PowerKeeper 并已记录版本 */
    suspend fun ensure(context: Context): Boolean {
        if (!installed(context)) return false
        val code = try { Prefs.pkRefreshedVersion(context) } catch (_: Throwable) { return false }
        if (code == BuildConfig.VERSION_CODE) return false
        val backend = Backends.active(context) ?: return false
        val r = try { backend.exec("am force-stop $PKG") } catch (_: Throwable) { null } ?: return false
        if (!r.ok()) return false
        try { Prefs.setPkRefreshedVersion(context, BuildConfig.VERSION_CODE) } catch (_: Throwable) {}
        LogBus.ok("已重启系统省电策略进程（PowerKeeper），重新识别应用启动入口")
        return true
    }
}
