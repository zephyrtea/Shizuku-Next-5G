package com.ysy.fivegswitch.tile

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.ysy.fivegswitch.Prefs
import com.ysy.fivegswitch.R
import com.ysy.fivegswitch.core.Backends
import com.ysy.fivegswitch.core.Env
import com.ysy.fivegswitch.data.HistoryStore
import com.ysy.fivegswitch.data.LogBus
import com.ysy.fivegswitch.data.ShizukuNrWriter
import com.ysy.fivegswitch.data.WriteGate
import com.ysy.fivegswitch.fiveg.BothSlots
import com.ysy.fivegswitch.fiveg.FiveG
import com.ysy.fivegswitch.fiveg.MiuiSettings
import com.ysy.fivegswitch.ui.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

/**
 * 快捷设置磁贴：
 * - 点击：等待 Shizuku 就绪（真实探测 + 明确上限，期间磁贴显示「处理中」）→
 *   按「磁贴点击方式」决定策略（默认按 App 配置）：
 *   · 按配置：双卡均开启 → 双卡整体关闭；单卡开启 → 只关闭已开启的那张卡；
 *     双卡均关闭 → 只开启 App 内配置为打开的卡（配置也全关时按总开关联动全部开启）。
 *   · 总开关：未全开 → 全部开启；已全开 → 全部关闭。
 *   · 仅卡 1 / 仅卡 2：只切换对应卡，若该卡无卡 / 状态未知则提示不执行。
 *   下发指令后先等待系统状态同步，再整组回读校验一致性；未一致会重试一次，仍不一致才回滚。
 *   「未生效/读不到」类异常不提前回滚，统一交给整组校验裁决，避免开启方向回读滞后被误判为失败。
 *   失败时回滚全部目标卡（不只已写入的），保证整组一致；历史与提示区分「未连接/未授权/超时（未执行）」
 *   与「写入失败（已回滚）」。操作完成后广播通知 App 开关页刷新实时状态。
 * - 长按：系统派发 ACTION_QS_TILE_PREFERENCES → TilePrefsActivity → 打开 App 主界面
 * - 仅使用 Shizuku 后端；连接就绪判断与写入核心与主界面共用（Backends / ShizukuNrWriter / FiveG）
 * - 与面板写入通过 WriteGate 全进程互斥，避免双方并发写同一张卡或互相回滚
 */
class NrTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    @Volatile private var busy = false

    private data class TileResult(val msg: String, val openPanel: Boolean = false)
    private data class RenderData(
        val writable: Boolean,
        val alive: Boolean,
        val state: BothSlots.State?,
        val label: String
    )

    private enum class ReadyState { READY, READY_DIRECT, NOT_CONNECTED, NOT_AUTHORIZED, TIMEOUT }

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener { refreshAsync() }
    private val binderDeadListener = Shizuku.OnBinderDeadListener { refreshAsync() }

    override fun onCreate() {
        super.onCreate()
        // 磁贴自身监听 Shizuku 到达/断开：冷启动时服务端异步推送 binder，
        // 到达后立即重渲染磁贴（不再停留在「未授权/关闭」）；Shizuku 退出后同步变为「未连接」。
        try { Shizuku.addBinderReceivedListenerSticky(binderReceivedListener) } catch (_: Throwable) {}
        try { Shizuku.addBinderDeadListener(binderDeadListener) } catch (_: Throwable) {}
    }

    override fun onDestroy() {
        try { Shizuku.removeBinderReceivedListener(binderReceivedListener) } catch (_: Throwable) {}
        try { Shizuku.removeBinderDeadListener(binderDeadListener) } catch (_: Throwable) {}
        scope.cancel()
        super.onDestroy()
    }

    override fun onTileAdded() {
        super.onTileAdded()
        refreshAsync()
    }

    override fun onStartListening() {
        super.onStartListening()
        refreshAsync()
    }

    override fun onClick() {
        super.onClick()
        if (isLocked) {
            unlockAndRun { doToggle() }
        } else {
            doToggle()
        }
    }

    private fun doToggle() {
        scope.launch {
            if (busy) return@launch
            busy = true
            var result: TileResult? = null
            try {
                renderBusy()
                result = withContext(Dispatchers.IO) { toggleAll() }
            } catch (ce: CancellationException) {
                throw ce
            } catch (th: Throwable) {
                LogBus.err("磁贴切换异常: ${th.javaClass.simpleName}: ${th.message}")
                result = TileResult(getString(R.string.tile_toggle_fail))
            } finally {
                busy = false
                val r = result
                if (r != null) {
                    try {
                        android.widget.Toast.makeText(applicationContext, r.msg, android.widget.Toast.LENGTH_SHORT).show()
                    } catch (_: Throwable) {}
                    if (r.openPanel) openPanel()
                }
                refreshAsync()
                notifyAppRefresh()
            }
        }
    }

    /**
     * 等待 Shizuku 就绪（真实条件判断 + 明确上限，不使用硬编码休眠掩盖）：
     * - binder 存活且已授权后，以一次真实 shell 往返（probeWriteChannel）为就绪依据；
     * - binder 已在但未授权：等待无意义，立即返回 NOT_AUTHORIZED 由用户去授权；
     * - 上限 READY_TIMEOUT_MS：真机实测冷进程启动后服务端推送 binder 约 60ms 到达
     *   （logcat「binder received」），推送为异步广播在系统繁忙时可能延迟至秒级；
     *   本工程既有 UserServiceClient.BIND_TIMEOUT_MS = 5000ms，同量级叠加探测往返
     *   与轮询开销后取 6000ms 作为上限。
     */
    private suspend fun awaitBackendReady(): ReadyState {
        val sh = Backends.shizuku()
        val direct = MiuiSettings.canDirect(this)
        // 已获 WRITE_SECURE_SETTINGS 直写权限：Shizuku 未授权/未连接时直接走「仅写源头键」降级路径
        if (direct && !sh.granted()) return ReadyState.READY_DIRECT
        val deadline = SystemClock.elapsedRealtime() + READY_TIMEOUT_MS
        while (true) {
            if (sh.alive()) {
                if (!sh.granted()) return if (direct) ReadyState.READY_DIRECT else ReadyState.NOT_AUTHORIZED
                if (sh.probeWriteChannel()) return ReadyState.READY
            }
            if (SystemClock.elapsedRealtime() >= deadline) break
            delay(READY_POLL_MS)
        }
        return when {
            direct -> ReadyState.READY_DIRECT
            sh.alive() -> ReadyState.TIMEOUT
            else -> ReadyState.NOT_CONNECTED
        }
    }

    private suspend fun syncLogEnabled(ctx: Context) {
        val on = try { Prefs.globalLog(ctx).first() } catch (_: Throwable) { false }
        LogBus.setEnabled(on)
    }

    /** 点击磁贴切换：先拿全进程写入闸门，再等待就绪 → 按磁贴模式 + 实时状态定方向 → 写入 → 校验 → 提交 */
    private suspend fun toggleAll(): TileResult {
        val ctx = applicationContext
        syncLogEnabled(ctx)
        if (!WriteGate.tryAcquire(WriteGate.OWNER_TILE)) {
            val owner = WriteGate.owner()
            val msg = if (owner == WriteGate.OWNER_PANEL) getString(R.string.write_busy_panel) else getString(R.string.tile_err_busy)
            LogBus.warn("磁贴：另一入口正在切换（${owner ?: "未知"}），本次未执行")
            return TileResult(msg)
        }
        try {
            return toggleAllLocked()
        } finally {
            WriteGate.release()
        }
    }

    private suspend fun toggleAllLocked(): TileResult {
        val ctx = applicationContext
        // 1) 等待依赖就绪（不因「还没连上」判定失败；未授权不等待，直接给可操作提示）
        when (awaitBackendReady()) {
            ReadyState.NOT_CONNECTED -> {
                LogBus.err("磁贴：Shizuku 未连接（等待 ${READY_TIMEOUT_MS}ms 仍无 binder），本次未执行")
                HistoryStore.add("磁贴", "切换", "Shizuku 未连接·未执行")
                return TileResult(getString(R.string.tile_err_not_connected), openPanel = true)
            }
            ReadyState.NOT_AUTHORIZED -> {
                LogBus.warn("磁贴：Shizuku 未授权，本次未执行")
                HistoryStore.add("磁贴", "切换", "Shizuku 未授权·未执行")
                return TileResult(getString(R.string.tile_need_auth), openPanel = true)
            }
            ReadyState.TIMEOUT -> {
                LogBus.err("磁贴：Shizuku 就绪等待超时（${READY_TIMEOUT_MS}ms），本次未执行")
                HistoryStore.add("磁贴", "切换", "Shizuku 未就绪·等待超时未执行")
                return TileResult(getString(R.string.tile_err_ready_timeout))
            }
            ReadyState.READY -> {}
            ReadyState.READY_DIRECT -> {}
        }
        // 仅直写模式（Shizuku 未就绪但已获直写权限）：backend 可为空，写入降级为只写源头键
        val backend = Backends.active(ctx)
        if (Env.isAircraftMode(ctx)) return TileResult(getString(R.string.link_rule_flight))

        // 2) 读取磁贴点击方式与写入层设置
        val mode = try { Prefs.tileMode(ctx).first() } catch (_: Throwable) { Prefs.TILE_MODE_CONFIG }
        val forceAll = try { Prefs.forceAll(ctx).first() } catch (_: Throwable) { false }

        // 3) 获取双卡实时 5G 状态（每次点击实时回读，不使用磁贴缓存）。
        //    「按配置」模式必须所有可用卡状态都已知才决策：若某张卡瞬时读不到（state=-1），
        //    旧逻辑只按其余卡判断，可能把「配置为关」的卡当成「配置全关→全开」而误开另一张卡。
        //    读不到时先重试几次，仍未知则放弃本次切换（不写入），绝不猜测。
        var st = BothSlots.read(ctx, backend)
        var present = listOfNotNull(st.s0, st.s1).filter { it.targetValid && it.subId > 0 }
        if (present.isEmpty()) return TileResult(getString(R.string.tile_no_slot))
        if (mode == Prefs.TILE_MODE_CONFIG) {
            var attempt = 0
            while (present.any { it.state !in 0..1 } && attempt < STATE_RETRY_TIMES) {
                attempt++
                LogBus.warn("磁贴：按配置读取状态有未知卡（${stateLine(present)}），重试第 $attempt 次")
                delay(STATE_RETRY_MS)
                st = BothSlots.read(ctx, backend)
                present = listOfNotNull(st.s0, st.s1).filter { it.targetValid && it.subId > 0 }
                if (present.isEmpty()) return TileResult(getString(R.string.tile_no_slot))
            }
        }

        // 首次 / 升级后以实际状态初始化「按配置」底表；磁贴自身绝不回写配置
        // （按配置模式关闭单卡后若把配置改成全关，再点开时会走「配置全关→全开」而误开原本关闭的另一张卡）
        val a0 = st.s0?.takeIf { it.targetValid && it.subId > 0 && it.state in 0..1 }?.let { it.state == 1 }
        val a1 = st.s1?.takeIf { it.targetValid && it.subId > 0 && it.state in 0..1 }?.let { it.state == 1 }
        try { Prefs.migrateSlotConfig(ctx, a0, a1) } catch (_: Throwable) {}
        val cfg = try { Prefs.slotConfig(ctx).first() } catch (_: Throwable) { listOf(true, true) }

        val enable: Boolean
        val targets: List<FiveG.Snapshot>
        val action: String
        when (mode) {
            Prefs.TILE_MODE_MASTER -> {
                if (present.any { it.state !in 0..1 }) return unknownState(present)
                enable = !present.all { it.state == 1 }
                targets = present
                action = if (enable) "全开" else "全关"
            }
            Prefs.TILE_MODE_SLOT0, Prefs.TILE_MODE_SLOT1 -> {
                val slotIdx = if (mode == Prefs.TILE_MODE_SLOT0) 0 else 1
                val s = present.firstOrNull { it.slot == slotIdx }
                    ?: return TileResult(getString(R.string.tile_slot_missing))
                if (s.state !in 0..1) return TileResult(getString(R.string.tile_slot_unknown))
                enable = s.state != 1
                targets = listOf(s)
                action = if (enable) "开卡 ${slotIdx + 1}" else "关卡 ${slotIdx + 1}"
            }
            else -> {
                // 配置模式：任何可用卡状态未知都不决策（避免把未知卡当作「关」；上面的重试已用尽）
                if (present.any { it.state !in 0..1 }) return unknownState(present)
                val snaps = present
                val onSnaps = snaps.filter { it.state == 1 }
                LogBus.cmd("磁贴：按配置 读取[${stateLine(snaps)}] 配置[卡 1 ${if (cfg.getOrNull(0) != false) "开" else "关"} / 卡 2 ${if (cfg.getOrNull(1) != false) "开" else "关"}]")
                when {
                    // 双卡均开启 → 执行双卡整体切换（总开关联动：全部关闭）
                    onSnaps.size == snaps.size -> {
                        enable = false; targets = snaps; action = "全关"
                    }
                    // 单卡开启 → 只操作已开启的那张卡，不影响另一张
                    onSnaps.size == 1 -> {
                        enable = false; targets = onSnaps
                        action = if (onSnaps[0].slot == 0) "关卡 1" else "关卡 2"
                    }
                    // 双卡均关闭 → 只开启 App 内配置为打开的卡（绝不重新打开手动关闭的卡）；
                    // 仅当配置里所有可用卡都为「关」时，才按总开关联动规则全部开启
                    else -> {
                        enable = true
                        val wantOn = snaps.filter { cfg.getOrNull(it.slot) != false }
                        targets = if (wantOn.isEmpty()) snaps else wantOn
                        action = if (targets.size == snaps.size) "全开" else "按配置开启"
                    }
                }
            }
        }
        val writer = ShizukuNrWriter(ctx)
        val originalMasks = targets.associate { it.slot to it.mask }
        val originalSource = try { MiuiSettings.read(ctx, backend) } catch (_: Throwable) { null }
        try {
            for (s in targets) {
                LogBus.cmd("磁贴：回读 卡 ${s.slot + 1} ${stateText(s.state)} → setNr subId=${s.subId} slot=${s.slot} → ${if (enable) "ON" else "OFF"}")
                // 仅 debug 包生效的故障注入：settings put global dbg_5g_fail_slot <卡号> 使该卡写入抛错
                if (com.ysy.fivegswitch.BuildConfig.DEBUG) {
                    val failSlot = try { android.provider.Settings.Global.getInt(ctx.contentResolver, "dbg_5g_fail_slot", 0) } catch (_: Throwable) { 0 }
                    if (failSlot == s.slot + 1) {
                        LogBus.err("磁贴：注入故障——卡 ${s.slot + 1} 写入失败（dbg_5g_fail_slot=$failSlot）")
                        throw java.io.IOException("injected failure: slot ${s.slot + 1}")
                    }
                }
                try {
                    writer.writeSlot(
                        slot = s.slot,
                        enable = enable,
                        forceAll = forceAll,
                        isCancelled = { false }
                    )
                } catch (e: FiveG.WriteException) {
                    if (e.code == 3 || e.code == 255) {
                        // 「未生效/读不到」多为 modem 状态回读滞后（开启方向常见）：shell 写可能已生效。
                        // 不在此提前回滚，统一交给下方「等待 + 整组回读校验」裁决；校验不通过仍会整组回滚。
                        LogBus.warn("磁贴：卡 ${s.slot + 1} 写入回读未同步（${e.message}），交由整组校验裁决")
                    } else {
                        throw e
                    }
                }
            }
        } catch (ce: CancellationException) {
            withContext(NonCancellable) { rollbackAll(writer, targets, originalMasks, originalSource, backend) }
            throw ce
        } catch (th: Throwable) {
            // 被其他入口占用 / 已中止：本次未执行，不能误回滚
            if (th is FiveG.WriteException && th.code == 4) {
                LogBus.warn("磁贴：切换被占用或已中止（${th.message}），本次未执行")
                HistoryStore.add("磁贴", action, "被占用·未执行")
                return TileResult(getString(R.string.tile_err_busy))
            }
            // 真实写入失败：回滚全部目标卡（不只已写入的），并同步回滚源头键（与界面路径一致）
            withContext(NonCancellable) { rollbackAll(writer, targets, originalMasks, originalSource, backend) }
            val codeNote = if (th is FiveG.WriteException) {
                " code=${th.code} subId=${th.subId} read=${com.ysy.fivegswitch.fiveg.NrBitmap.toHex(th.readMask)}"
            } else ""
            LogBus.err("磁贴 setNr fail$codeNote: ${th.javaClass.simpleName}: ${th.message}")
            val dead = th is FiveG.WriteException && th.code == -1
            HistoryStore.add("磁贴", action, if (dead) "Shizuku 掉线·已回滚" else "失败·已回滚")
            return TileResult(getString(if (dead) R.string.tile_err_disconnected else R.string.tile_err_write_rejected))
        }
        // 4) 下发指令后等待系统状态同步完成，再整组回读做一致性校验（权威判定），防止误判失败回滚
        delay(WRITE_SETTLE_MS)
        var verified = verify(backend, targets, enable)
        if (!verified) {
            LogBus.warn("磁贴：首次回读未一致，等待系统同步后重试校验")
            delay(VERIFY_RETRY_MS)
            verified = verify(backend, targets, enable)
        }
        if (!verified) {
            withContext(NonCancellable) { rollbackAll(writer, targets, originalMasks, originalSource, backend) }
            LogBus.err("磁贴：状态一致性校验未通过，已回滚到原状态")
            HistoryStore.add("磁贴", action, "校验未过·已回滚")
            return TileResult(getString(R.string.tile_toggle_fail))
        }
        // 5) 提交结果：「按配置」底表保持用户配置不变（不改写 Prefs.slotConfig），
        //    这样磁贴只关掉单卡后再点开，只会重新打开配置为开的那张卡，不会连带打开原本关闭的卡
        LogBus.ok("磁贴：${action}成功（等待 ${WRITE_SETTLE_MS}ms 后回读校验一致，写入 ${targets.size} 张卡）")
        HistoryStore.add("磁贴", action, "成功")
        return TileResult(resultMsg(targets, enable))
    }

    /** 回读目标卡真实状态，与目标方向比对 */
    private suspend fun verify(backend: com.ysy.fivegswitch.core.Backend?, targets: List<FiveG.Snapshot>, enable: Boolean): Boolean {
        val st = BothSlots.read(applicationContext, backend)
        val ok = targets.all { st.slotState(it.slot) == (if (enable) 1 else 0) }
        LogBus.cmd("磁贴：回读校验 ${st.line()}（目标 ${if (enable) "全开" else "目标关闭"}，${if (ok) "一致" else "不一致"}）")
        return ok
    }

    /** 回滚全部目标卡（不只已写入的）与源头键：任一卡失败时整组恢复到原 mask / 原源头键，不留部分生效状态 */
    private suspend fun rollbackAll(
        writer: ShizukuNrWriter,
        targets: List<FiveG.Snapshot>,
        originalMasks: Map<Int, Long>,
        originalSource: MiuiSettings.Val?,
        backend: com.ysy.fivegswitch.core.Backend?
    ) {
        for (s in targets) {
            val orig = originalMasks[s.slot] ?: continue
            if (orig >= 0) {
                val r = try {
                    writer.rollbackSlot(s.slot, orig)
                } catch (th: Throwable) {
                    "回滚异常 ${th.javaClass.simpleName}: ${th.message}"
                }
                LogBus.warn("磁贴：↩ 回滚 卡 ${s.slot + 1} → $r")
            }
        }
        if (originalSource != null) {
            try {
                when {
                    originalSource.value >= 0 -> {
                        val r = MiuiSettings.write(applicationContext, backend, originalSource.value == 1)
                        LogBus.warn("磁贴：↩ 回滚源头 fiveg_user_enable → ${originalSource.value} $r")
                    }
                    MiuiSettings.isAbsentRaw(originalSource.raw) -> {
                        val r = MiuiSettings.delete(applicationContext, backend)
                        LogBus.warn("磁贴：↩ 回滚源头 fiveg_user_enable → 删除（恢复未设置） $r")
                    }
                    else -> LogBus.warn("磁贴：↩ 源头键原值未知（${originalSource.raw}），跳过恢复")
                }
            } catch (th: Throwable) {
                LogBus.err("磁贴：回滚源头键异常 ${th.javaClass.simpleName}: ${th.message}")
            }
        }
    }

    /** 按实际操作对象生成结果提示：双卡 → 双卡文案；单卡 → 对应卡 1 / 卡 2 文案 */
    private fun resultMsg(targets: List<FiveG.Snapshot>, enable: Boolean): String = when {
        targets.size >= 2 -> getString(if (enable) R.string.tile_toggle_on else R.string.tile_toggle_off)
        targets[0].slot == 0 -> getString(if (enable) R.string.tile_toggle_s0_on else R.string.tile_toggle_s0_off)
        else -> getString(if (enable) R.string.tile_toggle_s1_on else R.string.tile_toggle_s1_off)
    }

    private fun stateText(state: Int): String = when (state) {
        1 -> "开"
        0 -> "关"
        else -> "未知"
    }

    private fun stateLine(snaps: List<FiveG.Snapshot>): String =
        snaps.joinToString(" / ") { "卡 ${it.slot + 1} ${stateText(it.state)}" }.ifEmpty { "无可用卡" }

    /** 有可用卡状态未知：记录日志并放弃本次切换（不猜测、不写入） */
    private suspend fun unknownState(snaps: List<FiveG.Snapshot>): TileResult {
        LogBus.warn("磁贴：可用卡状态未知（${stateLine(snaps)}），本次未执行")
        return TileResult(getString(R.string.tile_state_unknown))
    }

    /** 处理中状态：等待就绪 / 写入期间磁贴亮起并显示「处理中…」，不显示成「关闭」 */
    private fun renderBusy() {
        val tile = qsTile ?: return
        try {
            tile.state = Tile.STATE_ACTIVE
            tile.subtitle = getString(R.string.tile_busy)
            tile.updateTile()
        } catch (_: Throwable) {}
    }

    /** 磁贴操作完成后广播通知 App 开关页刷新实时状态（App 在前台 / 后台均会收到，页面 UI 同步更新） */
    private fun notifyAppRefresh() {
        try {
            sendBroadcast(Intent(ACTION_REFRESH_APP).setPackage(packageName))
        } catch (_: Throwable) {}
    }

    /** 打开 App 主界面（供未授权兜底等使用） */
    private fun openPanel() {
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        try {
            if (Build.VERSION.SDK_INT >= 34) {
                val pi = PendingIntent.getActivity(
                    this, 0, intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        } catch (_: Throwable) {
            try { startActivity(intent) } catch (_: Throwable) {}
        }
    }

    private fun refreshAsync() {
        scope.launch {
            val data = withContext(Dispatchers.IO) {
                val ctx = applicationContext
                // 先读全局日志开关并启用日志，再执行任何会写日志的动作（避免首轮日志丢失）
                syncLogEnabled(ctx)
                val label = try { Prefs.tileLabel(ctx).first() } catch (_: Throwable) { "" }
                val sh = Backends.shizuku()
                val alive = try { sh.alive() } catch (_: Throwable) { false }
                val granted = try { sh.granted() } catch (_: Throwable) { false }
                val direct = MiuiSettings.canDirect(ctx)
                // 已获直写权限但 Shizuku 未连接时，磁贴仍可用（只写源头键降级路径）
                val writable = granted || direct
                if (writable) {
                    try { com.ysy.fivegswitch.fiveg.PowerKeeperFix.ensure(ctx) } catch (_: Throwable) {}
                }
                val state = if (writable) {
                    try { BothSlots.read(ctx, Backends.active(ctx)) } catch (_: Throwable) { null }
                } else null
                RenderData(writable, alive, state, label)
            }
            render(data)
        }
    }

    private fun render(data: RenderData) {
        if (busy) return
        val tile = qsTile ?: return
        val name = data.label.ifEmpty { getString(com.ysy.fivegswitch.R.string.tile_default_label) }
        tile.label = name
        tile.contentDescription = getString(com.ysy.fivegswitch.R.string.tile_desc)
        if (!data.writable || data.state == null || !data.state.readable()) {
            // 注意：HyperOS 控制中心会把 STATE_UNAVAILABLE 的磁贴当作不可点击（handleClick: is unavailable），
            // 而未授权时用户恰恰只能靠点磁贴打开面板去授权，所以这里用 INACTIVE + 副标题表达不可用。
            tile.state = Tile.STATE_INACTIVE
            tile.subtitle = getString(
                if (!data.alive) com.ysy.fivegswitch.R.string.tile_state_not_conn
                else com.ysy.fivegswitch.R.string.tile_state_unauth
            )
        } else {
            val st = data.state
            val allSlots = listOfNotNull(st.s0, st.s1).filter { it.targetValid && it.subId > 0 }
            val states = allSlots.filter { it.state >= 0 }
            val onList = states.filter { it.state == 1 }
            if (states.isEmpty() || (states.size < allSlots.size && onList.isEmpty())) {
                // 状态未知（-1）不再按「5G 已关闭」展示
                tile.state = Tile.STATE_INACTIVE
                tile.subtitle = getString(com.ysy.fivegswitch.R.string.tile_state_unknown)
            } else {
                tile.state = when {
                    onList.isNotEmpty() -> Tile.STATE_ACTIVE
                    else -> Tile.STATE_INACTIVE
                }
                // 提示语：双卡开启显示双卡状态；单卡开启显示对应卡 1 / 卡 2 状态；双卡关闭显示「5G 已关闭」
                tile.subtitle = when {
                    states.size == allSlots.size && states.size == 2 && onList.size == 2 -> "卡 1 开 · 卡 2 开"
                    onList.size == 1 -> getString(
                        if (onList[0].slot == 0) com.ysy.fivegswitch.R.string.tile_state_s0_on
                        else com.ysy.fivegswitch.R.string.tile_state_s1_on
                    )
                    states.size < allSlots.size -> getString(com.ysy.fivegswitch.R.string.tile_state_unknown)
                    else -> getString(com.ysy.fivegswitch.R.string.tile_state_off)
                }
            }
        }
        tile.updateTile()
    }

    companion object {
        const val ACTION_REFRESH_APP = "com.ysy.fivegswitch.action.REFRESH_APP"
        /** 下发指令后等待系统状态同步的时间（ms） */
        private const val WRITE_SETTLE_MS = 1500L
        /** 首次校验不一致时的重试等待时间（ms） */
        private const val VERIFY_RETRY_MS = 2000L
        /** 等待 Shizuku 就绪上限（ms）。取值依据见 awaitBackendReady 注释（实测推送 ~60ms + 既有 5000ms 量级） */
        private const val READY_TIMEOUT_MS = 6000L
        /** 就绪轮询间隔（ms）：等待条件为真实探测，间隔仅控制探测节奏 */
        private const val READY_POLL_MS = 250L
        /** 「按配置」点击时某张卡状态瞬时未知的读取重试次数与间隔 */
        private const val STATE_RETRY_TIMES = 2
        private const val STATE_RETRY_MS = 350L

        fun requestSync(context: Context) {
            try {
                TileService.requestListeningState(context, ComponentName(context, NrTileService::class.java))
            } catch (_: Throwable) {}
        }
    }
}
