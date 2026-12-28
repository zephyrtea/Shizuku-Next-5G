package com.ysy.fivegswitch.ui

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.ysy.fivegswitch.BuildConfig
import com.ysy.fivegswitch.Prefs
import com.ysy.fivegswitch.R
import com.ysy.fivegswitch.core.Backends
import com.ysy.fivegswitch.core.Env
import com.ysy.fivegswitch.data.AuthState
import com.ysy.fivegswitch.data.DesyncInfo
import com.ysy.fivegswitch.data.DiagReporter
import com.ysy.fivegswitch.data.DualSimRepository
import com.ysy.fivegswitch.data.Feedback
import com.ysy.fivegswitch.data.HistoryStore
import com.ysy.fivegswitch.data.LogBus
import com.ysy.fivegswitch.data.MasterState
import com.ysy.fivegswitch.data.SlotUi
import com.ysy.fivegswitch.data.UiState
import com.ysy.fivegswitch.data.UpdateChecker
import com.ysy.fivegswitch.data.WriteGate
import com.ysy.fivegswitch.data.WritingProgress
import com.ysy.fivegswitch.fiveg.FiveG
import com.ysy.fivegswitch.fiveg.MiuiSettings
import com.ysy.fivegswitch.fiveg.NrBitmap
import com.ysy.fivegswitch.tile.NrTileService
import com.ysy.fivegswitch.usvc.UserServiceClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import java.util.concurrent.atomic.AtomicBoolean

class PanelViewModel(private val appContext: Context) : ViewModel() {
    companion object {
        /** 等待 Shizuku 授权的最长时间（固定 8 秒） */
        const val AUTH_TIMEOUT_MS = 8_000L
        /** 手动刷新 / 状态读取超时（固定 8 秒；超时走失败反馈：错误日志 + 红色提示） */
        const val REFRESH_TIMEOUT_MS = 8_000L
        const val TOAST_TONE_NEUTRAL = 0
        const val TOAST_TONE_OK = 1
        const val TOAST_TONE_ERROR = 2
        /** Shizuku 官方发布页（未安装 Shizuku 时的下载引导） */
        const val SHIZUKU_RELEASES_URL = "https://github.com/RikkaApps/Shizuku/releases"
    }

    private val repo = DualSimRepository(appContext)
    private val writer = com.ysy.fivegswitch.data.ShizukuNrWriter(appContext)
    private val refreshMutex = Mutex()
    private val cancelFlag = AtomicBoolean(false)
    /** 状态读取放到独立线程池执行，配合 future.get 超时让 8 秒上限真实生效（阻塞调用可被中断） */
    private val readPool = Executors.newCachedThreadPool { r ->
        Thread(r, "state-read").apply { isDaemon = true }
    }
    @Volatile private var phonePermKnown = false
    private var writeJob: Job? = null
    private var authTimeoutJob: Job? = null
    /** 是否处于用户主动发起的授权等待中（仅此时 WAITING 状态不被普通刷新覆盖） */
    @Volatile private var authRequesting = false
    private var initializedLogs = false
    private var lastManualActionAt = 0L

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    fun init() {
        phonePermKnown = hasPhonePermission()
        _ui.update { it.copy(phonePermGranted = phonePermKnown) }
        viewModelScope.launch {
            // 先同步日志使能位，再启动首次状态刷新：避免冷启动首轮日志在配置流收集前被丢掉
            try {
                val gl = Prefs.globalLog(appContext).first()
                LogBus.setEnabled(gl)
                _ui.update { it.copy(globalLog = gl) }
            } catch (_: Throwable) {}
            launch { Prefs.theme(appContext).collect { v -> _ui.update { it.copy(themeMode = v) } } }
            launch { Prefs.tileLabel(appContext).collect { v -> _ui.update { it.copy(tileLabel = v) } } }
            launch { Prefs.tileMode(appContext).collect { v -> _ui.update { it.copy(tileMode = v) } } }
            launch { Prefs.forceAll(appContext).collect { v -> _ui.update { it.copy(forceAllLayers = v) } } }
            launch { Prefs.alignMask(appContext).collect { v -> _ui.update { it.copy(alignMask = v) } } }
            launch {
                Prefs.globalLog(appContext).collect { v ->
                    LogBus.setEnabled(v)
                    _ui.update { it.copy(globalLog = v) }
                }
            }
            launch { Prefs.hideBackground(appContext).collect { v -> _ui.update { it.copy(hideBackground = v) } } }
            launch { Prefs.tab(appContext).collect { v -> _ui.update { it.copy(tab = v) } } }
            launch { Prefs.logLevel(appContext).collect { v -> _ui.update { it.copy(logFilter = v) } } }
            // 仅 Debug：故障注入持久化状态（Release 不订阅，避免无意义的 DataStore 读取与状态更新）
            if (BuildConfig.DEBUG) {
                launch { Prefs.injectFail(appContext).collect { v -> _ui.update { it.copy(injectFail = v) } } }
                launch { Prefs.injectCode(appContext).collect { v -> _ui.update { it.copy(injectCode = v) } } }
            }
            launch { LogBus.logs.collect { v -> _ui.update { it.copy(logs = v) } } }
            launch { HistoryStore.history.collect { v -> _ui.update { it.copy(history = v) } } }
            refreshNow()
        }
    }

    private fun hasPhonePermission(): Boolean = try {
        appContext.checkSelfPermission(android.Manifest.permission.READ_PHONE_STATE) == android.content.pm.PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) { false }

    /** 由界面按钮按需触发系统电话权限申请（不在启动时批量申请） */
    fun requestPhonePermission() {
        if (hasPhonePermission()) {
            phonePermKnown = true
            _ui.update { it.copy(phonePermGranted = true) }
            toast(appContext.getString(R.string.phone_perm_already))
            viewModelScope.launch { refreshNow() }
            return
        }
        toast(appContext.getString(R.string.requesting_phone_perm))
        _ui.update { it.copy(phonePermRequestSeq = it.phonePermRequestSeq + 1) }
    }

    /** 系统电话权限（READ_PHONE_STATE）授权结果回调；没有它读不到 SIM/subId */
    fun onPhonePermissionResult(granted: Boolean) {
        phonePermKnown = true
        _ui.update { it.copy(phonePermGranted = granted) }
        if (!granted) toast(appContext.getString(R.string.perm_denied_toast))
        else toast(appContext.getString(R.string.phone_perm_granted_toast))
        viewModelScope.launch {
            LogBus.cmd(if (granted) "已授予「电话」权限" else "未授予「电话」权限（仅可读取受限状态）")
            refreshNow()
            if (granted) writeInitialLogsIfNeeded()
        }
    }

    private fun writeInitialLogsIfNeeded() {
        if (initializedLogs) return
        initializedLogs = true
        viewModelScope.launch {
            val s = _ui.value
            LogBus.cmd("后端：Shizuku v${s.shizukuVersion} ${if (s.authState == AuthState.GRANTED) "已授权" else "未授权"} · binder 直连（UserService ${if (s.userServiceConnected) "已连接" else "未连接"}）")
            LogBus.ok("读取当前状态：卡 1 ${FiveG.txt(s.slot0.state)} / 卡 2 ${FiveG.txt(s.slot1.state)} → 总开关 ${masterLabel(s.master)}（${NrBitmap.toHex(s.slot0.mask)} / ${NrBitmap.toHex(s.slot1.mask)}）")
            LogBus.close("提示：底部圆角底栏切「开关 / 日志 / 设置」")
        }
    }

    private fun masterLabel(m: MasterState): String = when (m) {
        MasterState.ALL_ON -> "全部开启"
        MasterState.ALL_OFF -> "全部关闭"
        MasterState.PARTIAL -> "部分开启"
        MasterState.SINGLE_ON -> "单卡已开启"
        MasterState.SINGLE_OFF -> "单卡已关闭"
        MasterState.NO_AVAILABLE -> "无可用卡"
        MasterState.UNKNOWN -> "状态未知"
    }

    fun toast(msg: String) = pushToast(msg, TOAST_TONE_NEUTRAL)

    fun toastSuccess(msg: String) = pushToast(msg, TOAST_TONE_OK)

    fun toastError(msg: String) = pushToast(msg, TOAST_TONE_ERROR)

    private fun pushToast(msg: String, tone: Int) {
        _ui.update { it.copy(toast = msg, toastSeq = it.toastSeq + 1, toastTone = tone) }
    }

    /**
     * 日志页「刷新」按钮入口：三态反馈（进行中禁用防重入 → 成功绿色提示 / 失败红色提示），
     * 成功与失败分别写入成功 / 错误日志；底层读取复用 refreshNow()（内部 8 秒超时真实生效）。
     */
    fun refresh() {
        if (_ui.value.refreshing) return
        _ui.update { it.copy(refreshing = true) }
        toast(appContext.getString(R.string.refreshing))
        viewModelScope.launch {
            try {
                LogBus.cmd("刷新状态快照…")
                val ok = refreshNow()
                if (ok) {
                    val head = _ui.value.snapshotText.lineSequence().firstOrNull().orEmpty().removePrefix("状态：")
                    LogBus.ok("状态回读：$head")
                    toastSuccess(appContext.getString(R.string.refresh_ok_toast))
                } else {
                    val reason = _ui.value.loadError?.takeIf { it.isNotBlank() }
                        ?: appContext.getString(R.string.refresh_unknown_reason)
                    LogBus.err(appContext.getString(R.string.refresh_fail_log_fmt, reason))
                    toastError(appContext.getString(R.string.refresh_fail_toast_fmt, reason))
                }
            } finally {
                _ui.update { it.copy(refreshing = false) }
            }
        }
    }

    /** 静默刷新（系统双卡状态变化 / 磁贴同步用）：不弹提示、不写「手动刷新」日志，成功后同步磁贴 */
    fun refreshSilently() {
        if (_ui.value.refreshing) return
        viewModelScope.launch {
            try { refreshNow() } catch (_: Throwable) {}
            try { NrTileService.requestSync(appContext) } catch (_: Throwable) {}
        }
    }

    /** 带真实超时的状态读取：阻塞读取放到独立线程，超时后立即返回 null 并中断该线程 */
    private suspend fun readStateTimed(timeoutMs: Long): DualSimRepository.ReadResult? = withContext(Dispatchers.IO) {
        val future = readPool.submit(Callable { repo.readStateBlocking() })
        try {
            future.get(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: TimeoutException) {
            future.cancel(true)
            null
        } catch (_: InterruptedException) {
            future.cancel(true)
            throw CancellationException("状态读取已取消")
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }

    suspend fun refreshNow(): Boolean {
        return refreshMutex.withLock {
            val perm = hasPhonePermission()
            phonePermKnown = true
            var ok = false
            try {
                val r = readStateTimed(REFRESH_TIMEOUT_MS)
                if (r == null) {
                    _ui.update {
                        it.copy(
                            loaded = true,
                            phonePermGranted = perm,
                            loadError = appContext.getString(R.string.refresh_timeout_reason)
                        )
                    }
                } else {
                    val gi = try { MiuiSettings.grantInfo(appContext) } catch (_: Throwable) { MiuiSettings.GrantInfo(false, 0L, false, "", 0L) }
                    val curAuth = _ui.value.authState
                    // 真实状态（已授权 / 未安装 / 未运行）优先覆盖超时、拒绝等一次性反馈；
                    // 仅在真实状态为「未授权」时保留 TIMEOUT / DENIED 提示，等待用户重试或授权结果。
                    val nextAuth = when {
                        r.authState == AuthState.GRANTED -> { authRequesting = false; AuthState.GRANTED }
                        r.authState == AuthState.NOT_INSTALLED -> { authRequesting = false; AuthState.NOT_INSTALLED }
                        r.authState == AuthState.NOT_RUNNING -> { authRequesting = false; AuthState.NOT_RUNNING }
                        authRequesting && curAuth == AuthState.WAITING -> AuthState.WAITING
                        curAuth == AuthState.TIMEOUT -> AuthState.TIMEOUT
                        curAuth == AuthState.DENIED -> AuthState.DENIED
                        else -> r.authState
                    }
                    _ui.update {
                        it.copy(
                            loaded = true,
                            loadError = null,
                            phonePermGranted = perm,
                            offline = r.offline,
                            authState = nextAuth,
                            shizukuInstalled = r.shizukuInstalled,
                            shizukuRunning = r.shizukuRunning,
                            shizukuVersion = r.shizukuVersion,
                            writeDirect = r.writeDirect,
                            grantLastAt = gi.lastAt,
                            grantLastOk = gi.lastOk,
                            grantMsg = gi.msg,
                            grantCooldownRemainMs = gi.cooldownRemainMs,
                            batteryExempt = r.batteryExempt,
                            userServiceDetail = r.userServiceDetail,
                            userServiceConnected = r.userServiceConnected,
                            aircraftMode = r.aircraftMode,
                            noSim = r.noSim,
                            bothUnsupported = r.bothUnsupported,
                            slot0 = r.slot0,
                            slot1 = r.slot1,
                            master = r.master,
                            snapshotText = r.snapshotText,
                            desync = if (r.consistencyOk) null else computeDesync(r.slot0, r.slot1)
                        )
                    }
                    // 每次读到真实双卡状态后，同步更新磁贴「按 App 配置」使用的每卡配置
                    try {
                        val current = Prefs.slotConfig(appContext).first()
                        listOf(r.slot0, r.slot1).forEach { s ->
                            if (s.available && s.state in 0..1) {
                                val on = s.state == 1
                                if (current.getOrNull(s.slot) != on) {
                                    Prefs.setSlotConfig(appContext, s.slot, on)
                                }
                            }
                        }
                    } catch (_: Throwable) {}
                    ok = true
                    if (r.authState == AuthState.GRANTED) {
                        try { UserServiceClient.warmup(appContext) } catch (_: Throwable) {}
                        // 小米/澎湃 OS：新版本首次授权后重启一次 PowerKeeper，刷新省电策略名单（每版本一次）
                        viewModelScope.launch(Dispatchers.IO) {
                            try { com.ysy.fivegswitch.fiveg.PowerKeeperFix.ensure(appContext) } catch (_: Throwable) {}
                        }
                    }
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (th: Throwable) {
                // 异常兜底：保留旧数据，给出可重试的友好提示，避免白屏 / 闪退
                _ui.update {
                    it.copy(
                        loaded = true,
                        phonePermGranted = perm,
                        loadError = th.message?.take(80) ?: th.javaClass.simpleName
                    )
                }
            }
            if (phonePermKnown) writeInitialLogsIfNeeded()
            ok
        }
    }

    private fun computeDesync(s0: SlotUi, s1: SlotUi): DesyncInfo? {
        val slot = listOf(s0, s1).firstOrNull { it.available && it.state >= 0 && it.mask >= 0 && (if (it.state == 1) !NrBitmap.hasNr(it.mask) else NrBitmap.hasNr(it.mask)) }
            ?: return null
        return DesyncInfo(
            slotName = if (slot.slot == 0) "卡 1" else "卡 2",
            uiText = FiveG.txt(slot.state),
            readMask = NrBitmap.toHex(slot.mask)
        )
    }

    /**
     * 授权等待 8 秒超时：先检查是否已有超时计时任务——存在且仍在计时则直接复用（时长固定 AUTH_TIMEOUT_MS = 8 秒）；
     * 不存在（或已结束）则新建 8 秒计时。计时到点仍处于 WAITING 时停止加载、转为 TIMEOUT 并结束本次等待。
     */
    private fun reuseOrStartAuthTimeout() {
        val existing = authTimeoutJob
        if (existing != null && existing.isActive) return
        authTimeoutJob = viewModelScope.launch {
            delay(AUTH_TIMEOUT_MS)
            if (_ui.value.authState == AuthState.WAITING && authRequesting) {
                authRequesting = false
                _ui.update { it.copy(authState = AuthState.TIMEOUT) }
                LogBus.warn("等待 Shizuku 授权超时（${AUTH_TIMEOUT_MS / 1000} 秒），已停止等待，可点「去授权」重试")
            }
        }
    }

    private fun clearAuthTimeout() {
        authRequesting = false
        authTimeoutJob?.cancel()
        authTimeoutJob = null
    }

    fun requestAuth() {
        val auth = _ui.value.authState
        if (auth == AuthState.WAITING) return
        // Shizuku 未运行/未安装时立即给出明确提示，不再空等 8 秒超时
        val alive = try { Backends.shizuku().alive() } catch (_: Throwable) { false }
        if (!alive) {
            val installed = _ui.value.shizukuInstalled || Env.isShizukuInstalled(appContext)
            val next = if (installed) AuthState.NOT_RUNNING else AuthState.NOT_INSTALLED
            _ui.update { it.copy(authState = next, shizukuInstalled = installed) }
            val msg = appContext.getString(if (installed) R.string.auth_not_running_toast else R.string.auth_not_installed_toast)
            toast(msg)
            viewModelScope.launch { LogBus.warn("无法请求 Shizuku 授权：$msg") }
            return
        }
        authRequesting = true
        _ui.update { it.copy(authState = AuthState.WAITING) }
        reuseOrStartAuthTimeout()
        toast(appContext.getString(R.string.auth_request_toast))
        viewModelScope.launch { LogBus.cmd("请求 Shizuku 授权…") }
        try { Backends.shizuku().request() } catch (th: Throwable) {
            clearAuthTimeout()
            _ui.update { it.copy(authState = AuthState.UNAUTHORIZED) }
            toast(appContext.getString(R.string.auth_request_failed_fmt, th.message ?: th.javaClass.simpleName))
        }
    }

    /** 未安装 Shizuku 时引导去发布页下载（通过系统浏览器打开，不内嵌 WebView） */
    fun openShizukuDownload() {
        if (openInBrowser(appContext, SHIZUKU_RELEASES_URL)) {
            toast(appContext.getString(R.string.shizuku_download_opening))
        } else {
            toast(appContext.getString(R.string.link_open_failed))
        }
    }

    /** 一键打开 Shizuku 管理器（未运行 / 未授权时引导用户去启动或授权） */
    fun openShizuku() {
        try {
            val intent = appContext.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
            if (intent == null) {
                toast(appContext.getString(R.string.auth_not_installed_toast))
                return
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            appContext.startActivity(intent)
            toast(appContext.getString(R.string.opening_shizuku_toast))
        } catch (_: Throwable) {
            toast(appContext.getString(R.string.open_shizuku_failed))
        }
    }

    /** 复制通过 ADB 启动 Shizuku 的命令（无线调试 / 已连接 ADB 时使用） */
    fun copyStartCommand() {
        copyText(appContext, "adb shell sh /storage/emulated/0/Android/data/moe.shizuku.privileged.api/start.sh")
        toast(appContext.getString(R.string.start_cmd_copied))
    }

    /** 设置页手动「重新申请写权限」：立即执行 pm grant（忽略 6 小时冷却），并刷新写权限状态与快照 */
    fun regrantWritePerm() {
        toast(appContext.getString(R.string.write_perm_granting_toast))
        viewModelScope.launch {
            val info = withContext(Dispatchers.IO) {
                val msg = try {
                    MiuiSettings.grantNow(appContext, Backends.active(appContext))
                } catch (th: Throwable) {
                    "申请写权限异常：${th.javaClass.simpleName} ${th.message ?: ""}"
                }
                LogBus.cmd("申请写权限：$msg")
                MiuiSettings.grantInfo(appContext)
            }
            _ui.update {
                it.copy(
                    writeDirect = info.direct,
                    grantLastAt = info.lastAt,
                    grantLastOk = info.lastOk,
                    grantMsg = info.msg,
                    grantCooldownRemainMs = info.cooldownRemainMs
                )
            }
            toast(
                info.msg.ifBlank {
                    appContext.getString(
                        if (info.direct) R.string.write_perm_direct_ok_toast else R.string.write_perm_request_failed_toast
                    )
                }
            )
            refreshNow()
        }
    }

    /**
     * 一键恢复默认设置：外观跟随系统、磁贴名清空、点击方式按配置、尝试全部写入层关、对齐 AOSP 位图开、
     * 全局日志关、隐藏后台开、日志筛选「全部」；运行日志与切换历史保留。
     */
    fun resetSettings() {
        viewModelScope.launch {
            try { Prefs.resetAll(appContext) } catch (_: Throwable) {}
            LogBus.setEnabled(false)
            _ui.update {
                it.copy(
                    themeMode = Prefs.THEME_FOLLOW,
                    tileLabel = "",
                    tileMode = Prefs.TILE_MODE_CONFIG,
                    forceAllLayers = false,
                    alignMask = true,
                    globalLog = false,
                    hideBackground = true,
                    logFilter = 0
                )
            }
            try { requestSyncTile() } catch (_: Throwable) {}
            toast(appContext.getString(R.string.reset_settings_done_toast))
        }
    }

    fun setAuthResult(granted: Boolean) {
        clearAuthTimeout()
        viewModelScope.launch {
            if (granted) {
                _ui.update { it.copy(authState = AuthState.GRANTED) }
                LogBus.ok("Shizuku 授权成功")
                toastSuccess(appContext.getString(R.string.auth_granted_toast))
                UserServiceClient.resetFailure()
                UserServiceClient.warmup(appContext)
                refreshNow()
            } else {
                _ui.update { it.copy(authState = AuthState.DENIED) }
                LogBus.err("Shizuku 授权被拒绝")
                toastError(appContext.getString(R.string.auth_denied_toast))
            }
        }
    }

    /** Shizuku binder 断开回调：立即切到「未连接」只读态，并让进行中的写入中止、等待其完成回滚 */
    fun onShizukuDead() {
        clearAuthTimeout()
        viewModelScope.launch {
            _ui.update { it.copy(authState = AuthState.NOT_RUNNING) }
            LogBus.err(appContext.getString(R.string.shizuku_dead_log))
            toast(appContext.getString(R.string.shizuku_dead_toast))
            val job = writeJob
            if (job != null && job.isActive) {
                cancelFlag.set(true)
                job.join()
            } else {
                _ui.update { it.copy(writing = null) }
            }
        }
    }

    fun setTab(tab: Int) {
        val t = tab.coerceIn(0, 2)
        viewModelScope.launch { Prefs.setTab(appContext, t) }
        _ui.update { it.copy(tab = t) }
    }

    fun setLogFilter(level: Int) {
        viewModelScope.launch { Prefs.setLogLevel(appContext, level) }
        _ui.update { it.copy(logFilter = level) }
    }

    fun setSearch(q: String) { _ui.update { it.copy(logSearch = q.take(80)) } }

    fun setTheme(mode: Int) {
        viewModelScope.launch { Prefs.setTheme(appContext, mode) }
        _ui.update { it.copy(themeMode = mode) }
    }

    fun setForceAll(v: Boolean) {
        viewModelScope.launch { Prefs.setForceAll(appContext, v) }
        _ui.update { it.copy(forceAllLayers = v) }
        toast(appContext.getString(if (v) R.string.force_all_on_toast else R.string.force_all_off_toast))
    }

    fun setAlignMask(v: Boolean) {
        viewModelScope.launch { Prefs.setAlignMask(appContext, v) }
        _ui.update { it.copy(alignMask = v) }
        toast(appContext.getString(if (v) R.string.align_mask_on_toast else R.string.align_mask_off_toast))
    }

    /** 隐藏后台：开启后不在最近任务中显示本应用（MainActivity 里应用 excludeFromRecents） */
    fun setHideBackground(v: Boolean) {
        viewModelScope.launch {
            Prefs.setHideBackground(appContext, v)
            _ui.update { it.copy(hideBackground = v) }
            toast(appContext.getString(if (v) R.string.hide_bg_on_toast else R.string.hide_bg_off_toast))
        }
    }

    fun setGlobalLog(v: Boolean) {
        // 先同步内存使能位与 UI 状态：保证「开启并反馈」紧接着生成的诊断能立即读到已开启；
        // 配置持久化异步写入（DataStore 写盘不阻塞主线程）
        LogBus.setEnabled(v)
        _ui.update { it.copy(globalLog = v) }
        toast(appContext.getString(if (v) R.string.global_log_on_toast else R.string.global_log_off_toast))
        viewModelScope.launch {
            try { Prefs.setGlobalLog(appContext, v) } catch (_: Throwable) {}
        }
    }

    fun setTileLabel(v: String) {
        viewModelScope.launch { Prefs.setTileLabel(appContext, v) }
        _ui.update { it.copy(tileLabel = v.trim().take(Prefs.TILE_LABEL_MAX)) }
    }

    /** 磁贴点击方式：0 按 App 配置 / 1 总开关 / 2 仅卡 1 / 3 仅卡 2 */
    fun setTileMode(mode: Int) {
        val m = mode.coerceIn(Prefs.TILE_MODE_CONFIG, Prefs.TILE_MODE_SLOT1)
        viewModelScope.launch { Prefs.setTileMode(appContext, m) }
        _ui.update { it.copy(tileMode = m) }
        requestSyncTile()
    }

    fun setInjectFail(v: Boolean) {
        if (!BuildConfig.DEBUG) return
        _ui.update { it.copy(injectFail = v) }
        viewModelScope.launch { Prefs.setInjectFail(appContext, v) }
    }

    fun setInjectCode(v: Int) {
        if (!BuildConfig.DEBUG) return
        _ui.update { it.copy(injectCode = v) }
        viewModelScope.launch { Prefs.setInjectCode(appContext, v) }
    }

    /** 按钮级节流：短时间内重复点击同一操作只执行一次 */
    private fun guardAction(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastManualActionAt < 350L) return false
        lastManualActionAt = now
        return true
    }

    private fun busyMessage(): String = appContext.getString(
        if (WriteGate.owner() == WriteGate.OWNER_TILE) R.string.write_busy_tile else R.string.write_busy_panel
    )

    fun toggleMaster() {
        if (!guardAction()) return
        if (_ui.value.writing != null || WriteGate.owner() != null) { toast(busyMessage()); return }
        val s = _ui.value
        if (s.authState != AuthState.GRANTED && !s.writeDirect) { toast(appContext.getString(R.string.need_write_auth_toast)); return }
        if (s.aircraftMode || s.noSim || s.bothUnsupported) { toast(appContext.getString(R.string.no_available_sim_toast)); return }
        if (s.master == MasterState.UNKNOWN) { toast(appContext.getString(R.string.state_unknown_refresh_toast)); return }
        val enable = s.master != MasterState.ALL_ON
        val slots = listOf(s.slot0, s.slot1).filter { it.available }
        if (slots.isEmpty()) { toast(appContext.getString(R.string.no_available_sim)); return }
        // 总开关只对「未达标」的可用卡补写（已处于目标状态的卡不重复下发）
        val targets = slots.filter { if (enable) it.state != 1 else it.state != 0 }
        if (targets.isEmpty()) {
            toast(appContext.getString(if (enable) R.string.both_already_on_toast else R.string.both_already_off_toast))
            return
        }
        toast(
            appContext.getString(
                R.string.switching_master_fmt,
                appContext.getString(if (enable) R.string.action_all_on else R.string.action_all_off)
            )
        )
        startWrite(targets, enable, isMaster = true)
    }

    fun toggleSlot(slot: Int) {
        if (!guardAction()) return
        if (_ui.value.writing != null || WriteGate.owner() != null) { toast(busyMessage()); return }
        val s = _ui.value
        if (s.authState != AuthState.GRANTED && !s.writeDirect) { toast(appContext.getString(R.string.need_write_auth_toast)); return }
        if (s.aircraftMode) { toast(appContext.getString(R.string.aircraft_on_hint_toast)); return }
        val uiSlot = if (slot == 0) s.slot0 else s.slot1
        if (!uiSlot.available) { toast(appContext.getString(R.string.slot_unsupported_toast)); return }
        if (uiSlot.state !in 0..1) { toast(appContext.getString(R.string.slot_unknown_refresh_toast)); return }
        val enable = uiSlot.state != 1
        toast(
            appContext.getString(
                R.string.switching_slot_fmt,
                appContext.getString(if (slot == 0) R.string.slot0_short else R.string.slot1_short),
                appContext.getString(if (enable) R.string.action_on else R.string.action_off)
            )
        )
        startWrite(listOf(uiSlot), enable, isMaster = false)
    }

    fun abortWrite() {
        if (_ui.value.writing == null) return
        cancelFlag.set(true)
        toast(appContext.getString(R.string.abort_requesting))
        viewModelScope.launch { LogBus.warn("用户点「中止」，等待当前命令返回后回滚") }
    }

    /** 写入过程每层通道的原始结果输出到运行日志（多机型排查依据：subId/slot/下发结果/回读/异常全链路） */
    private suspend fun logSteps(steps: List<FiveG.Step>) {
        for (s in steps) {
            val line = "[${s.path}] ${s.detail}"
            if (s.ok) LogBus.cmd(line) else LogBus.warn(line)
        }
    }

    private suspend fun injectFaultIfNeeded(subId: Int) {
        if (!BuildConfig.DEBUG) return
        if (!_ui.value.injectFail) return
        val code = _ui.value.injectCode
        _ui.update { it.copy(injectFail = false) }
        try { Prefs.setInjectFail(appContext, false) } catch (_: Throwable) {}
        throw FiveG.WriteException(code, subId, -1L, "故障注入错误码 $code")
    }

    private fun startWrite(slots: List<SlotUi>, enable: Boolean, isMaster: Boolean) {
        // 跨面板 / 磁贴全进程互斥：整个「写入 + 校验 + 回滚」期间持有
        if (!WriteGate.tryAcquire(WriteGate.OWNER_PANEL)) {
            toast(busyMessage())
            return
        }
        cancelFlag.set(false)
        writeJob = viewModelScope.launch {
            var cancelled = false
            var aborted = false
            val originalMasks = slots.associate { it.slot to it.mask }
            val originalSource: MiuiSettings.Val? = withContext(Dispatchers.IO) {
                try { MiuiSettings.read(appContext, Backends.active(appContext)) } catch (_: Throwable) { null }
            }
            val written = mutableListOf<Int>()
            val targetName = if (isMaster) "总开关" else (if (slots[0].slot == 0) "卡 1" else "卡 2")
            val action = if (enable) (if (isMaster) "全开" else "开") else (if (isMaster) "全关" else "关")
            try {
                for ((idx, slot) in slots.withIndex()) {
                    if (cancelFlag.get()) { aborted = true; break }
                    val displayName = if (slot.slot == 0) "卡 1" else "卡 2"
                    _ui.update {
                        it.copy(
                            writing = WritingProgress(
                                current = idx + 1,
                                total = slots.size,
                                slotName = displayName,
                                subId = slot.subId,
                                percent = (idx * 100) / slots.size
                            )
                        )
                    }
                    LogBus.cmd("setNr subId=${slot.subId} slot=${slot.slot} → ${if (enable) "ON" else "OFF"} (0x${java.lang.Long.toHexString(NrBitmap.withNr(slot.mask, enable))})")
                    injectFaultIfNeeded(slot.subId)
                    val report = writer.writeSlot(
                        slot = slot.slot,
                        enable = enable,
                        forceAll = _ui.value.forceAllLayers,
                        isCancelled = { cancelFlag.get() }
                    )
                    written.add(slot.slot)
                    logSteps(report.steps)
                    LogBus.ok("setNr ok subId=${slot.subId} slot=${slot.slot} ${report.message}")
                    _ui.update {
                        it.copy(
                            writing = WritingProgress(
                                current = idx + 1,
                                total = slots.size,
                                slotName = displayName,
                                subId = slot.subId,
                                percent = ((idx + 1) * 100) / slots.size
                            )
                        )
                    }
                }
                if (cancelFlag.get()) aborted = true
                if (aborted) {
                    val rbOk = withContext(NonCancellable) { rollbackSlots(written, originalMasks, originalSource) }
                    HistoryStore.add(targetName, action, if (rbOk) HistoryStore.RESULT_ABORT_ROLLED else HistoryStore.RESULT_ABORT_UNROLLED)
                    if (rbOk) {
                        LogBus.warn("已中止·已回滚")
                        toast(appContext.getString(R.string.abort_rolled_back_toast))
                    } else {
                        toast(appContext.getString(R.string.abort_rollback_incomplete_toast))
                    }
                } else {
                    HistoryStore.add(targetName, action, HistoryStore.RESULT_OK)
                    // App 内显式操作成功：更新「App 内保存的双卡 5G 开关配置」（磁贴「按配置」模式使用）
                    for (slot in slots) {
                        try { Prefs.setSlotConfig(appContext, slot.slot, enable) } catch (_: Throwable) {}
                    }
                    LogBus.ok("$targetName → $action 成功")
                    val skip = listOf(_ui.value.slot0, _ui.value.slot1).filter { !it.available }
                    if (isMaster && skip.size == 1 && slots.size == 1) {
                        toast(
                            appContext.getString(
                                R.string.master_skipped_fmt,
                                appContext.getString(if (skip[0].slot == 0) R.string.slot1_short else R.string.slot0_short),
                                appContext.getString(if (enable) R.string.action_on else R.string.action_off)
                            )
                        )
                    } else {
                        toast(appContext.getString(R.string.master_done_fmt, targetName, action))
                    }
                }
            } catch (e: FiveG.WriteException) {
                if (cancelFlag.get() || e.message == "已中止") {
                    // 用户主动中止：不是写入失败，不能按错误码 4 提示「部分失败」
                    val rbOk = withContext(NonCancellable) { rollbackSlots(written + slots.map { it.slot }, originalMasks, originalSource) }
                    HistoryStore.add(targetName, action, if (rbOk) HistoryStore.RESULT_ABORT_ROLLED else HistoryStore.RESULT_ABORT_UNROLLED)
                    if (rbOk) {
                        LogBus.warn("已中止·已回滚")
                        toast(appContext.getString(R.string.abort_rolled_back_toast))
                    } else {
                        toast(appContext.getString(R.string.abort_rollback_incomplete_toast))
                    }
                } else if (e.code == 4) {
                    // 另一入口正在切换：本次未执行，不执行回滚、不提示「部分失败已回滚」
                    LogBus.warn("未执行：${e.message}")
                    HistoryStore.add(targetName, action, HistoryStore.RESULT_BUSY)
                    toast(appContext.getString(R.string.tile_err_busy))
                } else {
                    logSteps(e.steps)
                    LogBus.err("setNr fail code=${e.code} subId=${e.subId} target=${if (enable) "ON" else "OFF"} read=${NrBitmap.toHex(e.readMask)} ${e.javaClass.simpleName}: ${e.message}")
                    val rbOk = withContext(NonCancellable) { rollbackSlots(written + slots.map { it.slot }, originalMasks, originalSource) }
                    LogBus.warn(if (rbOk) "↩ 回滚已执行（保持原状态）" else "⚠ 回滚未完成，部分改动可能残留")
                    val errMsg = errorToast(e.code)
                    HistoryStore.add(targetName, action, when {
                        e.code == -1 -> if (rbOk) HistoryStore.RESULT_DROP_ROLLED else HistoryStore.RESULT_DROP_UNROLLED
                        else -> if (rbOk) HistoryStore.RESULT_FAIL_ROLLED else HistoryStore.RESULT_FAIL_UNROLLED
                    })
                    toast(if (rbOk) errMsg else appContext.getString(R.string.write_failed_rollback_incomplete_toast))
                    if (e.code == -1) _ui.update { it.copy(authState = AuthState.UNAUTHORIZED) }
                }
            } catch (ce: CancellationException) {
                cancelled = true
                // 协程已取消：回滚与历史记录必须切到 NonCancellable，否则会被立即再次取消
                withContext(NonCancellable) {
                    val rbOk = rollbackSlots(written + slots.map { it.slot }, originalMasks, originalSource)
                    HistoryStore.add(targetName, action, if (rbOk) HistoryStore.RESULT_ABORT_ROLLED else HistoryStore.RESULT_ABORT_UNROLLED)
                    if (rbOk) LogBus.warn("写入任务取消·已回滚") else LogBus.err("写入任务取消·回滚未完成")
                }
                throw ce
            } catch (th: Throwable) {
                LogBus.err("setNr fail 异常: ${th.javaClass.simpleName}: ${th.message}")
                val rbOk = withContext(NonCancellable) { rollbackSlots(written + slots.map { it.slot }, originalMasks, originalSource) }
                toast(
                    appContext.getString(
                        if (rbOk) R.string.write_failed_rolled_back_toast
                        else R.string.write_failed_rollback_incomplete_toast
                    )
                )
            } finally {
                _ui.update { it.copy(writing = null) }
                try {
                    if (!cancelled) {
                        try { refreshNow() } catch (_: Throwable) {}
                        try { NrTileService.requestSync(appContext) } catch (_: Throwable) {}
                    }
                } finally {
                    WriteGate.release()
                }
            }
        }
    }

    /** 判断源头键写入/删除是否成功（app 直写或 shell 返回码 0） */
    private fun directOrShellOk(r: String): Boolean {
        val appOk = r.startsWith("app=") && !r.contains("(回读未变)") && !r.contains("(回读仍存在)")
        return appOk || Regex("\\[0\\]").containsMatchIn(r)
    }

    /**
     * 回滚位图与源头键：
     * - 源头键原值为数字 → 写回原值；原值明确为「未设置（null / 空串）」→ 删除该键恢复原状（不再跳过）；
     * - 返回 true 表示全部恢复成功；false 表示有项未恢复（已记错误日志，由调用方提示回滚未完成）。
     */
    private suspend fun rollbackSlots(slots: List<Int>, originalMasks: Map<Int, Long>, originalSource: MiuiSettings.Val?): Boolean {
        val distinct = slots.distinct()
        val fails = mutableListOf<String>()
        for (slot in distinct) {
            val mask = originalMasks[slot] ?: -1L
            if (mask >= 0) {
                val r = try { writer.rollbackSlot(slot, mask) } catch (th: Throwable) { "回滚异常 ${th.javaClass.simpleName}" }
                val rawOk = !r.startsWith("FAIL") && !r.startsWith("回滚异常") && !r.contains("无后端") && !r.contains("无 shell") && !r.contains("原状态未知")
                LogBus.warn("↩ 回滚 subId=${if (slot == 0) _ui.value.slot0.subId else _ui.value.slot1.subId} → ${NrBitmap.toHex(mask)}（保持原状态） $r")
                if (!rawOk) fails.add("卡 ${slot + 1} 位图：$r")
            }
        }
        if (originalSource != null) {
            val backend = Backends.active(appContext)
            when {
                originalSource.value >= 0 -> {
                    val r = try { MiuiSettings.write(appContext, backend, originalSource.value == 1) } catch (th: Throwable) { "回滚异常 ${th.javaClass.simpleName}" }
                    LogBus.warn("↩ 回滚源头 fiveg_user_enable → ${originalSource.value} $r")
                    if (!directOrShellOk(r)) fails.add("源头键：$r")
                }
                MiuiSettings.isAbsentRaw(originalSource.raw) -> {
                    val r = try { MiuiSettings.delete(appContext, backend) } catch (th: Throwable) { "回滚异常 ${th.javaClass.simpleName}" }
                    LogBus.warn("↩ 回滚源头 fiveg_user_enable → 删除（恢复未设置） $r")
                    if (!directOrShellOk(r)) fails.add("源头键：$r")
                }
                else -> LogBus.warn("↩ 源头键原值未知（${originalSource.raw}），跳过恢复")
            }
        }
        if (fails.isNotEmpty()) {
            LogBus.err("⚠ 回滚未完成：${fails.joinToString("；")}（请检查 Shizuku 授权/连接后核对状态）")
            return false
        }
        return true
    }

    private fun errorToast(code: Int): String = appContext.getString(
        when (code) {
            255 -> R.string.err_255
            3 -> R.string.err_3
            1 -> R.string.err_1
            -1 -> R.string.err_minus1
            else -> R.string.err_both
        }
    )

    fun syncActual() {
        if (!guardAction()) return
        viewModelScope.launch {
            LogBus.ok("按回读值重绘界面")
            val ok = refreshNow()
            if (ok) {
                toast(appContext.getString(R.string.sync_actual_done_toast))
            } else {
                val reason = _ui.value.loadError?.takeIf { it.isNotBlank() }
                    ?: appContext.getString(R.string.sync_retry_later)
                toastError(appContext.getString(R.string.sync_actual_failed_fmt, reason))
            }
        }
    }

    fun clearLogs() {
        viewModelScope.launch {
            LogBus.clear()
            toast(appContext.getString(R.string.logs_cleared_toast))
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            HistoryStore.clear()
            toast(appContext.getString(R.string.history_cleared_toast))
        }
    }

    fun exportLogs(): String {
        val s = _ui.value
        return buildString {
            append("导出时间: ${dateStamp()} ${fileStamp()}\n")
            append("UA: Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT})\n")
            append("版本: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n")
            append("[状态快照]\n").append(s.snapshotText).append('\n')
            append("[调用日志]\n").append(LogBus.allText())
        }
    }

    /** 诊断报告完整打包（正文 + 判定 + 降级结论）；含多次 shell 探测，调用方须放到 IO 线程 */
    fun buildDiagnosticsReport(): DiagReporter.Report {
        val s = _ui.value
        return try {
            DiagReporter.buildReport(appContext, s.tileLabel, s.forceAllLayers, s.alignMask, s.themeMode)
        } catch (th: Throwable) {
            val failed = "${appContext.getString(R.string.diag_title)}：${appContext.getString(R.string.diag_build_failed)}\n${th.javaClass.simpleName}: ${th.message}"
            DiagReporter.Report(failed, appContext.getString(R.string.diag_build_failed), "")
        }
    }

    /**
     * 问题反馈：一次构建同时返回「GitHub Issues 新建链接」与「可粘贴文本（标题 + 模板 + 诊断）」（不自动提交）。
     * 诊断含设备 / Shizuku / 卡槽摘要 + 5G/4G 切换状态（源头键、AOSP 位图 NR/LTE 位、数据制式、nrState、
     * 最终判定、最近切换记录、全局日志摘要）；全局日志未开启时由设置页先弹提示。
     */
    suspend fun buildFeedbackPayloadOffMain(): Pair<String, String>? = withContext(Dispatchers.IO) {
        val content = buildIssueContent() ?: return@withContext null
        UpdateChecker.newIssueUrl(content.first, content.second) to "标题：${content.first}\n\n${content.second}"
    }

    private fun buildIssueContent(): Pair<String, String>? = try {
        val s = _ui.value
        val diag = try { DiagReporter.buildIssueDiagnostics(appContext, s) } catch (_: Throwable) { "" }
        Feedback.issueTitle() to Feedback.issueBody(s, diag)
    } catch (_: Throwable) {
        null
    }

    fun requestSyncTile() = NrTileService.requestSync(appContext)

    fun appContextForUi(): Context = appContext

    /** 关闭引导（右上角 X / 返回退出）：标记已完成，下次启动不再自动进入（设置页「新手引导」仍可手动重放） */
    fun dismissOnboarding() {
        viewModelScope.launch {
            Prefs.setOnboardDone(appContext, true)
            toast(appContext.getString(R.string.onboarding_closed_toast))
        }
    }

    /** 引导最后一页点「完成」：标记已完成并提示 */
    fun finishOnboarding() {
        viewModelScope.launch {
            Prefs.setOnboardDone(appContext, true)
            toast(appContext.getString(R.string.step_finish_toast))
        }
    }

    override fun onCleared() {
        clearAuthTimeout()
        try { cancelFlag.set(true) } catch (_: Throwable) {}
        try { writeJob?.cancel() } catch (_: Throwable) {}
        try { readPool.shutdownNow() } catch (_: Throwable) {}
        super.onCleared()
    }

    class Factory(private val context: Context) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = PanelViewModel(context.applicationContext) as T
    }
}
