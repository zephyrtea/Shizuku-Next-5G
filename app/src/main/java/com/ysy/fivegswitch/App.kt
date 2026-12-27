package com.ysy.fivegswitch

import android.app.Application
import android.util.Log
import com.ysy.fivegswitch.core.ShizukuBackend
import com.ysy.fivegswitch.data.AppStorage
import com.ysy.fivegswitch.data.CrashHandler
import com.ysy.fivegswitch.data.HistoryStore

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        // 全局异常兜底：崩溃日志写入 Download/双卡5G开关，避免静默闪退
        CrashHandler.install(this)
        // 清理旧版本缓存目录与上次未完成的更新下载（异常退出兜底），保证 Download 专属目录不残留半成品
        AppStorage.cleanupOnAppStart(this)
        val processName = try { getProcessName() } catch (th: Throwable) {
            Log.w(TAG, "getProcessName failed: $th"); null
        }
        if (processName == null || processName == packageName) {
            Log.i(TAG, "main process onCreated")
            ShizukuBackend.attach(this)
            HistoryStore.attach(this)
            // 不在启动时主动绑定 UserService：按需在已授权且刷新状态时再连接，减少常驻开销
        } else {
            Log.i(TAG, "非主进程($processName)，跳过初始化")
        }
    }

    companion object { private const val TAG = "5GSwitch" }
}
