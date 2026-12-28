package com.ysy.fivegswitch.ui

import android.Manifest
import android.app.ActivityManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ysy.fivegswitch.core.ShizukuBackend
import com.ysy.fivegswitch.data.RadioStateWatcher
import com.ysy.fivegswitch.service.KeepAliveService
import com.ysy.fivegswitch.tile.NrTileService
import com.ysy.fivegswitch.usvc.UserServiceClient
import rikka.shizuku.Shizuku

class MainActivity : ComponentActivity() {
    private lateinit var vm: PanelViewModel
    // 电话权限按需申请：仅在用户点击「授予权限」时触发，不在启动时批量申请
    private val phonePermLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (::vm.isInitialized) vm.onPhonePermissionResult(granted)
        // 刚授予电话权限时，前台可能未经历 pause/resume：立即补注册实时 5G 状态监听
        if (granted) ensureRadioWatcher()
    }
    private var hideBackgroundPref = true
    private val permissionListener = Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
        if (requestCode == ShizukuBackend.REQUEST_CODE && ::vm.isInitialized) {
            vm.setAuthResult(grantResult == PackageManager.PERMISSION_GRANTED)
        }
    }
    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        if (::vm.isInitialized) vm.onShizukuDead()
    }
    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        // Shizuku 重启/重新到达：清掉 UserService 绑定失败冷却，再静默刷新状态（授权回调后还会再 warmup 一次）
        try { UserServiceClient.resetFailure() } catch (_: Throwable) {}
        if (::vm.isInitialized) vm.refreshSilently()
    }

    /** 磁贴操作完成后广播：App 开关页收到后静默刷新双卡实时 5G 状态，UI 同步更新 */
    private val tileRefreshReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (::vm.isInitialized) vm.refreshSilently()
        }
    }

    private val mainHandler = Handler(Looper.getMainLooper())
    /** 实时 5G 状态监听：服务态 / 显示制式（5G/4G）变化时与系统广播共用同一条 700ms 防抖静默刷新 */
    private var radioWatcher: RadioStateWatcher? = null

    private fun ensureRadioWatcher() {
        if (radioWatcher == null) {
            radioWatcher = RadioStateWatcher(applicationContext) {
                mainHandler.removeCallbacks(systemSyncRunnable)
                mainHandler.postDelayed(systemSyncRunnable, 700L)
            }
        }
        radioWatcher?.start()
    }

    /** 系统双卡状态变化后延迟合并刷新，避免开机/SIM 状态连续广播导致多次读取与提示 */
    private val systemSyncRunnable = Runnable {
        if (::vm.isInitialized) vm.refreshSilently()
    }

    /**
     * 系统双卡状态自动同步：SIM 状态变化、默认数据卡/默认卡变化、飞行模式切换时，
     * 自动静默刷新面板并同步磁贴。只触发读取，不改写任何设置。
     */
    private val systemStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            mainHandler.removeCallbacks(systemSyncRunnable)
            mainHandler.postDelayed(systemSyncRunnable, 700L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 35) {
            window.isNavigationBarContrastEnforced = false
        }
        startKeepAlive()
        try { Shizuku.addRequestPermissionResultListener(permissionListener) } catch (_: Throwable) {}
        try { Shizuku.addBinderDeadListener(binderDeadListener) } catch (_: Throwable) {}
        try { Shizuku.addBinderReceivedListener(binderReceivedListener) } catch (_: Throwable) {}
        vm = ViewModelProvider(this, PanelViewModel.Factory(applicationContext))[PanelViewModel::class.java]
        vm.init()
        try {
            val filter = IntentFilter(NrTileService.ACTION_REFRESH_APP)
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(tileRefreshReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(tileRefreshReceiver, filter)
            }
        } catch (_: Throwable) {}
        try {
            val filter = IntentFilter().apply {
                addAction("android.intent.action.SIM_STATE_CHANGED")
                addAction("android.intent.action.ACTION_DEFAULT_DATA_SUBSCRIPTION_CHANGED")
                addAction("android.intent.action.ACTION_DEFAULT_SUBSCRIPTION_CHANGED")
                addAction(Intent.ACTION_AIRPLANE_MODE_CHANGED)
            }
            // 电话 / SIM 广播由系统与电话进程（非系统 UID）发送，需使用 RECEIVER_EXPORTED 才能稳定收到
            if (Build.VERSION.SDK_INT >= 33) {
                registerReceiver(systemStateReceiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(systemStateReceiver, filter)
            }
        } catch (_: Throwable) {}
        setContent {
            val ui by vm.ui.collectAsStateWithLifecycle()
            // 仅订阅本页需要的三个字段：其余 UiState 变化不会触发 Activity 根内容重组
            val phonePermSeq by remember { derivedStateOf { ui.phonePermRequestSeq } }
            val hideBackground by remember { derivedStateOf { ui.hideBackground } }
            val themeMode by remember { derivedStateOf { ui.themeMode } }
            LaunchedEffect(phonePermSeq) {
                if (phonePermSeq > 0) {
                    try {
                        phonePermLauncher.launch(Manifest.permission.READ_PHONE_STATE)
                    } catch (_: Throwable) {
                        vm.onPhonePermissionResult(false)
                    }
                }
            }
            // 隐藏后台：开启时不在最近任务中显示本应用；关闭时保留在最近任务（所有支持 API 2x+ 的版本均动态设置）
            LaunchedEffect(hideBackground) {
                hideBackgroundPref = hideBackground
                applyHideBackground(hideBackground)
            }
            AppTheme(themeMode) {
                PanelScreen(vm)
            }
        }
    }

    /** 启动轻量后台保活服务（不显示通知），切到后台后尽量维持进程 */
    private fun startKeepAlive() {
        try {
            startService(Intent(this, KeepAliveService::class.java))
        } catch (_: Throwable) {
        }
    }

    /**
     * 隐藏后台：
     * - 开启：任务排除出最近任务（卡片移除），并关闭最近任务截图预览；
     * - 关闭：恢复出现在最近任务列表并启用预览卡片。
     * 不结束 Activity / 服务，后台进程保持运行。
     */
    private fun applyHideBackground(hide: Boolean) {
        try {
            if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!hide)
        } catch (_: Throwable) {
        }
        try {
            // AppTask.setExcludeFromRecents 自 API 21 起可用：按开关动态加入 / 移出最近任务（不再写死在清单里）
            val am = getSystemService(ActivityManager::class.java) ?: return
            am.appTasks.forEach { task ->
                try { task.setExcludeFromRecents(hide) } catch (_: Throwable) {}
            }
        } catch (_: Throwable) {
        }
    }

    override fun onResume() {
        super.onResume()
        // 每次回到前台重新套用「隐藏后台」（任务可能被系统重建）；并静默刷新状态（含通知权限、电池优化、写权限等），
        // 不弹「正在刷新 / 刷新成功」提示、不写手动刷新日志（仅日志页「刷新」按钮等显式操作才有提示）
        applyHideBackground(hideBackgroundPref)
        ensureRadioWatcher()
        if (::vm.isInitialized) vm.refreshSilently()
    }

    override fun onPause() {
        // 仅前台监听实时 5G 状态变化，退到后台立即注销，避免无意义唤醒与耗电
        try { radioWatcher?.stop() } catch (_: Throwable) {}
        super.onPause()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(systemSyncRunnable)
        try { radioWatcher?.stop() } catch (_: Throwable) {}
        radioWatcher = null
        try { unregisterReceiver(tileRefreshReceiver) } catch (_: Throwable) {}
        try { unregisterReceiver(systemStateReceiver) } catch (_: Throwable) {}
        try { Shizuku.removeRequestPermissionResultListener(permissionListener) } catch (_: Throwable) {}
        try { Shizuku.removeBinderDeadListener(binderDeadListener) } catch (_: Throwable) {}
        try { Shizuku.removeBinderReceivedListener(binderReceivedListener) } catch (_: Throwable) {}
        // 退出 / 销毁界面时清理尚未完成的更新下载记录（正常取消由下载器协程清理，此处为同步兜底）
        try { com.ysy.fivegswitch.data.AppStorage.cleanupPendingUpdateApks(this) } catch (_: Throwable) {}
        super.onDestroy()
    }
}
