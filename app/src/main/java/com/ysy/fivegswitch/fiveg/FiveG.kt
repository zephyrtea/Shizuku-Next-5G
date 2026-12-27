package com.ysy.fivegswitch.fiveg

import android.content.Context
import android.telephony.SubscriptionManager
import android.util.Log
import com.ysy.fivegswitch.Prefs
import com.ysy.fivegswitch.core.Backend
import com.ysy.fivegswitch.usvc.UserServiceClient
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 切换总控与校验 —— 主干语义沿用 zip 权威实现 fiveg/FiveG.java。
 * 四级降级：usvc → cmd-phone → settings → MIUI 私有接口；写后轮询回读校准。
 * 保留全部原始 shell 命令与位图算法，并增加可取消/回滚能力供 UI 编排。
 */
object FiveG {
    private const val TAG = "5GSwitch"
    private val sRunning = AtomicBoolean(false)

    data class Snapshot(
        var setting: Int = -1,
        var settingRaw: String = "null",
        var settingSource: String = "-",
        var miui: Int = -1,
        var mask: Long = -1L,
        var maskSource: String = "-",
        var maskState: Int = -1,
        var state: Int = -1,
        var dataType: Int = -1,
        var nrState: String = "-",
        var source: String = "未知",
        var slot: Int = -1,
        var subId: Int = -1,
        var targetValid: Boolean = false
    )

    data class Step(val path: String, val ok: Boolean, val detail: String)

    data class Report(
        var before: Int = -1,
        var after: Int = -1,
        var ok: Boolean = false,
        var message: String = "",
        var subId: Int = -1,
        var slot: Int = -1,
        var mask: Long = -1L,
        val steps: MutableList<Step> = mutableListOf()
    )

    /** 写入失败异常，code 对应提示词错误码表；steps 携带写入过程每层通道的原始结果供日志输出 */
    class WriteException(
        val code: Int,
        val subId: Int,
        val readMask: Long,
        override val message: String,
        val steps: List<Step> = emptyList()
    ) : Exception(message)

    fun snapshot(context: Context, backend: Backend?, slotReq: Int = -1): Snapshot {
        val s = Snapshot()
        val target = AospBridge.resolve(context, slotReq)
        s.targetValid = target.valid
        s.subId = target.subId
        s.slot = target.slot
        val mset = MiuiSettings.read(context, backend)
        s.setting = mset.value
        s.settingRaw = mset.raw
        s.settingSource = mset.source
        // 无卡 / 目标无效时不再读取 MIUI 私有接口与位图，避免把默认卡参考值挂到无卡槽位
        s.miui = if (s.targetValid && MiuiBridge.available()) MiuiBridge.read(s.slot) else -1
        val io = if (s.targetValid) AospBridge.readMaskIo(context, backend, s.subId, s.slot)
        else AospBridge.Io(-1L, "-", "无卡")
        s.mask = io.mask
        s.maskSource = io.source
        s.maskState = AospBridge.stateOf(s.mask)
        // 数据制式与 NR 状态都按该槽位自己的 subId 读取，避免两张卡都落到默认数据卡
        s.dataType = if (s.targetValid) AospBridge.dataNetworkType(context, s.subId) else -1
        s.nrState = if (s.targetValid) NrProbe.state(context, s.subId) else "-"
        val alignMask = Prefs.alignMaskSync(context)
        val canShell = backend != null && backend.ready()
        // 源头键（fiveg_user_enable）与位图一致时按源头判定；不一致时以位图为准确认（对齐关闭或无 shell 时按源头）
        val sourceWins = s.setting >= 0 && (!alignMask || s.maskState < 0 || s.maskState == s.setting || !canShell)
        s.state = when {
            !s.targetValid -> -1
            sourceWins -> s.setting
            s.maskState >= 0 -> s.maskState
            s.miui >= 0 -> s.miui
            else -> -1
        }
        s.source = when {
            !s.targetValid -> "无卡"
            sourceWins -> "MIUI 设置键"
            s.maskState >= 0 -> if (io.source == "app") "AOSP 位图" else "AOSP 位图(shell)"
            s.miui >= 0 -> "MIUI 接口（仅参考）"
            else -> "未知"
        }
        return s
    }

    /**
     * 核心写入：与 zip 的 setLocked 语义一致，增加 forceAll（尝试全部写入层）与 cancel 检查。
     * 失败时抛 WriteException(code, ...)，由上层负责回滚。
     */
    fun setStrict(
        context: Context,
        backend: Backend?,
        on: Boolean,
        slotReq: Int,
        forceAll: Boolean = false,
        isCancelled: () -> Boolean = { false }
    ): Report {
        if (!sRunning.compareAndSet(false, true)) {
            throw WriteException(4, -1, -1L, "正在切换，请稍候")
        }
        try {
            return setLocked(context, backend, on, slotReq, forceAll, isCancelled)
        } finally {
            sRunning.set(false)
        }
    }

    private fun setLocked(
        context: Context,
        backend: Backend?,
        on: Boolean,
        slotReq: Int,
        forceAll: Boolean,
        isCancelled: () -> Boolean
    ): Report {
        val report = Report()
        val target = AospBridge.resolve(context, slotReq)
        val snap = snapshot(context, backend, slotReq)
        report.before = snap.state
        report.subId = target.subId
        report.slot = target.slot
        val want = if (on) 1 else 0
        report.steps.add(Step("目标卡", target.valid, "${target.text()}（现读 mask=${NrBitmap.toHex(snap.mask)}/${snap.maskSource}）"))
        if (!target.valid) {
            report.after = snap.state
            report.message = "找不到目标卡（slot $slotReq），请先在界面选择卡 1 / 卡 2"
            throw WriteException(1, -1, -1L, report.message)
        }
        val alignMask = Prefs.alignMaskSync(context)
        val base = if (snap.mask >= 0) snap.mask else (if (on) NrBitmap.ALL else NrBitmap.NO_NR)
        val targetMask = NrBitmap.withNr(base, on)
        report.mask = targetMask
        val srcMatches = snap.setting >= 0 && snap.setting == want
        if (alignMask && snap.maskState == want && (snap.setting < 0 || srcMatches)) {
            report.after = snap.state
            report.ok = true
            report.message = "已经是${txt(want)}（subId ${target.subId} mask ${NrBitmap.describe(snap.mask)}），无需切换"
            return report
        }
        if (!alignMask && (srcMatches || (snap.setting < 0 && snap.maskState == want))) {
            report.after = want
            report.ok = true
            report.message = "已经是${txt(want)}（subId ${target.subId} 源头 fiveg_user_enable=${snap.settingRaw}），无需切换"
            return report
        }

        if (isCancelled()) throw WriteException(4, target.subId, snap.mask, "已中止")

        val canShell = backend != null && backend.ready()
        if (!canShell && !MiuiSettings.canDirect(context)) {
            throw WriteException(-1, target.subId, snap.mask, "Shizuku 未授权或服务已断开，且没有直写权限")
        }

        // 源头键：写 fiveg_user_enable（自动申请 WRITE_SECURE_SETTINGS 直写，否则走 shell）
        val grantMsg = MiuiSettings.ensureGrant(context, backend)
        val srcWrite = MiuiSettings.write(context, backend, on)
        val srcVal = MiuiSettings.read(context, backend)
        val srcOk = srcVal.value == want
        report.steps.add(Step("miui-setting", srcOk, "fiveg_user_enable=${srcVal.raw}（${srcVal.source}）→ ${txt(srcVal.value)}；$grantMsg；$srcWrite"))

        var iVerify = -1
        if (srcOk && !alignMask) {
            // 对齐关闭：源头已生效即完成，不再写底层位图
            report.steps.add(Step("aosp-mask", true, "源头已生效，按设置跳过位图"))
            iVerify = want
        } else if (srcOk && !canShell) {
            // 仅直写权限（Shizuku 未连接）：只写源头键，位图暂不对齐
            report.steps.add(Step("aosp-mask", true, "Shizuku 未连接，仅写源头键（位图未对齐）"))
            iVerify = want
        } else if (!alignMask) {
            // 对齐关闭且源头写入失败：不写位图，按失败处理
            report.steps.add(Step("aosp-mask", false, "源头未生效，按设置不写位图"))
            iVerify = -1
        } else if (snap.maskState == want) {
            // 位图已是目标值，无需再写位图（仅对齐源头键）
            report.steps.add(Step("aosp-mask", true, "位图已是 ${txt(want)}，无需写"))
            iVerify = want
        } else {
            // 级别 1：uid=2000 UserService.setMask（仅 Shizuku 后端且 usvc 已连接）
            var usvcOk = false
            if (backend != null && backend.id() == "shizuku" && UserServiceClient.isReady()) {
                val res = UserServiceClient.setMask(context, target.subId, target.slot, targetMask)
                usvcOk = res != null && res.startsWith("ok")
                report.steps.add(Step("usvc", usvcOk, res ?: "无应答: ${UserServiceClient.detail()}"))
                if (usvcOk) iVerify = verify(context, backend, target, want, 3, 150L)
            } else {
                UserServiceClient.warmup(context)
                report.steps.add(Step("usvc", false, "未连接，已发起后台握手；本次走 cmd-phone（${UserServiceClient.detail()}）"))
            }

            if (isCancelled()) throw WriteException(4, target.subId, snap.mask, "已中止")

            // 级别 2：cmd-phone 固化（usvc 已连接时重试次数略多，其余统一 3 次）
            if (backend != null && backend.ready()) {
                val sh = AospBridge.setMaskViaShell(backend, target.slot, targetMask)
                report.steps.add(Step("cmd-phone", !sh.startsWith("FAIL"), "slot=${target.slot} mask=${NrBitmap.describe(targetMask)} $sh"))
                iVerify = verify(context, backend, target, want, if (usvcOk) 4 else 3, if (usvcOk) 200L else 150L)
            } else {
                report.steps.add(Step("cmd-phone", false, backend?.detail() ?: "无可用后端（Shizuku 未运行/未授权）"))
            }

            if (isCancelled()) throw WriteException(4, target.subId, snap.mask, "已中止")

            // 级别 3：settings 兜底
            if (iVerify != want && backend != null && backend.ready()) {
                val st = AospBridge.setMaskViaSettings(backend, target.subId, on)
                report.steps.add(Step("settings", !st.startsWith("FAIL"), st))
                if (!st.startsWith("FAIL")) {
                    report.steps.add(Step("提示", true, "已写 settings，需手动开关一次飞行模式让 modem 重新注册后生效"))
                    iVerify = verify(context, backend, target, want, 1, 0L)
                }
            }

            // 级别 4：MIUI 私有接口（默认数据卡，或 forceAll 时尝试全局）
            if (MiuiBridge.available() && (target.subId == SubscriptionManager.getDefaultDataSubscriptionId() || forceAll)) {
                val w = MiuiBridge.write(on, target.slot)
                report.steps.add(Step("miui-app", true, "$w（仅默认数据卡 / 全局开关，仅参考）"))
            } else if (MiuiBridge.available()) {
                report.steps.add(Step("miui-app", true, "跳过（该接口无 (int,boolean) 重载，只能作用于默认数据卡）"))
            }
        }

        val after = if (iVerify >= 0) iVerify else snap.state
        report.after = after
        report.ok = (iVerify == want)
        if (report.ok) {
            val srcTag = when {
                srcOk && alignMask && !canShell -> "（源头已写；Shizuku 未连接，位图未对齐）"
                srcOk -> "（源头已写）"
                else -> "（仅位图，源头未变）"
            }
            report.message = "已${if (on) "开启" else "关闭"} 5G（subId ${target.subId}）$srcTag"
            return report
        }
        val read = AospBridge.readMaskIo(context, backend, target.subId, target.slot).mask
        val code = if (iVerify < 0) 255 else 3
        val srcNote = if (!srcOk && srcVal.value >= 0) "；fiveg_user_enable 仍是${txt(srcVal.value)}" else ""
        report.message = if (iVerify < 0) "未生效：读不到 subId ${target.subId} 的位图，无法确认结果$srcNote"
        else "未生效，实际：${txt(report.after)}（subId ${target.subId}）$srcNote"
        throw WriteException(code, target.subId, read, report.message, report.steps.toList())
    }

    fun verify(context: Context, backend: Backend?, target: AospBridge.Target, want: Int, tries: Int, delayMs: Long): Int {
        var state = -1
        for (i in 0 until tries) {
            var mask = AospBridge.readMask(context, target.subId)
            if (mask < 0) mask = AospBridge.readMaskViaShell(backend, target.subId, target.slot)
            state = AospBridge.stateOf(mask)
            if (state == want) return want
            if (delayMs > 0) sleep(delayMs)
        }
        return state
    }

    fun txt(state: Int): String = when {
        state < 0 -> "未知"
        state == 1 -> "开"
        else -> "关"
    }

    fun sleep(ms: Long) {
        try { Thread.sleep(ms) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
    }
}
