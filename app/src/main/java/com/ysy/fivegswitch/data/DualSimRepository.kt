package com.ysy.fivegswitch.data

import android.content.Context
import android.os.PowerManager
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import com.ysy.fivegswitch.Prefs
import com.ysy.fivegswitch.core.Backends
import com.ysy.fivegswitch.core.Env
import com.ysy.fivegswitch.fiveg.BothSlots
import com.ysy.fivegswitch.fiveg.FiveG
import com.ysy.fivegswitch.fiveg.MiuiSettings
import com.ysy.fivegswitch.fiveg.NrBitmap
import com.ysy.fivegswitch.usvc.UserServiceClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

/** 真实设备状态读取与聚合，subId 每次从 SubscriptionManager 重新解析，禁止缓存 */
class DualSimRepository(private val context: Context) {

    fun isAircraftMode(): Boolean = Env.isAircraftMode(context)

    fun shizukuVersion(): Int = try { Shizuku.getVersion() } catch (_: Throwable) { 0 }
    fun shizukuAlive(): Boolean = try { Shizuku.pingBinder() } catch (_: Throwable) { false }
    fun shizukuGranted(): Boolean = Backends.shizuku().granted()
    /** 是否已安装 Shizuku 管理器（与「服务是否在运行」分开判断，避免把已安装误报成未安装） */
    fun shizukuInstalled(): Boolean = Env.isShizukuInstalled(context)

    /** 是否已豁免电池优化（PowerManager 真实状态） */
    private fun isBatteryExempt(): Boolean = try {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isIgnoringBatteryOptimizations(context.packageName) ?: false
    } catch (_: Throwable) { false }

    /** 是否无网络连接（本应用离线运行，仅用于给出明确提示） */
    fun isOffline(): Boolean = try {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager
        if (cm == null) false else cm.activeNetwork == null
    } catch (_: Throwable) { false }

    /**
     * 查询卡片是否支持 5G：以调制解调器/框架声明的 supported network types 是否包含 NR 位为准。
     * 能力接口读取失败时保守返回 true（不误伤可正常使用的机型）；
     * 不再因为「位图可读」就直接当作支持 5G（关闭 5G 时位图本来就不含 NR 位）。
     */
    @Suppress("UNCHECKED_CAST")
    private fun slotSupported(subId: Int): Boolean {
        return try {
            val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return true
            val subTm = tm.createForSubscriptionId(subId)
            val m = TelephonyManager::class.java.getMethod("getSupportedNetworkTypes")
            val caps = m.invoke(subTm) as? LongArray ?: return true
            if (caps.isEmpty()) return true
            caps.any { (it and NrBitmap.NR) != 0L }
        } catch (_: Throwable) {
            true
        }
    }

    private fun carrierOf(subId: Int, slot: Int): String {
        return try {
            val sm = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            val info = sm?.activeSubscriptionInfoList?.firstOrNull { it.subscriptionId == subId }
            info?.carrierName?.toString() ?: "卡${slot + 1}"
        } catch (_: Throwable) {
            "卡${slot + 1}"
        }
    }

    suspend fun readState(): ReadResult = withContext(Dispatchers.IO) { readStateBlocking() }

    /** 同步读取（供上层在带超时的独立线程中调用，避免阻塞调用拖垮超时控制） */
    fun readStateBlocking(): ReadResult {
        val backend = Backends.active(context)
        val st = BothSlots.read(context, backend)
        val aircraft = isAircraftMode()
        val granted = shizukuGranted()
        val alive = shizukuAlive()
        val installed = shizukuInstalled()
        val version = shizukuVersion()
        val direct = MiuiSettings.canDirect(context)
        val writable = granted || direct
        val alignMask = Prefs.alignMaskSync(context)
        val auth = when {
            !installed -> AuthState.NOT_INSTALLED
            !alive -> AuthState.NOT_RUNNING
            !granted -> AuthState.UNAUTHORIZED
            else -> AuthState.GRANTED
        }
        val s0 = buildSlotUi(st.s0, 0, writable, aircraft)
        val s1 = buildSlotUi(st.s1, 1, writable, aircraft)
        val available = listOf(s0, s1).filter { it.available }
        val master = computeMaster(available, s0, s1)
        // 无卡 = 两个槽位都没有有效 SIM；有卡但没有任何一张可用 = 不支持 5G / 已停用
        val noSim = !s0.present && !s1.present
        val bothUnsupported = !noSim && available.isEmpty()
        val consistent = !BothSlots.consistency(st, alignMask).startsWith("需核对")
        return ReadResult(
            authState = auth,
            shizukuInstalled = installed,
            shizukuRunning = alive,
            shizukuVersion = version,
            writeDirect = direct,
            batteryExempt = isBatteryExempt(),
            userServiceDetail = UserServiceClient.detail(),
            userServiceConnected = UserServiceClient.isReady(),
            aircraftMode = aircraft,
            noSim = noSim,
            bothUnsupported = bothUnsupported,
            slot0 = s0,
            slot1 = s1,
            master = master,
            snapshotText = buildSnapshotText(st, backend),
            consistencyOk = consistent,
            offline = isOffline()
        )
    }

    private fun buildSlotUi(
        snap: FiveG.Snapshot?,
        slot: Int,
        writable: Boolean,
        aircraft: Boolean
    ): SlotUi {
        val present = snap != null && snap.targetValid
        if (!present || snap == null) {
            return SlotUi(
                slot = slot,
                present = false,
                available = false,
                chip = if (aircraft) ChipState.NO_SERVICE else ChipState.NO_SIM
            )
        }
        val supported = slotSupported(snap.subId)
        val chip = when {
            aircraft -> ChipState.NO_SERVICE
            !supported -> ChipState.UNSUPPORTED
            !writable -> ChipState.READ_ONLY
            snap.state == 1 -> ChipState.ON
            snap.state == 0 -> ChipState.OFF
            else -> ChipState.UNKNOWN
        }
        return SlotUi(
            slot = slot,
            subId = snap.subId,
            carrier = carrierOf(snap.subId, slot),
            mask = snap.mask,
            state = snap.state,
            present = true,
            available = supported,
            chip = chip
        )
    }

    private fun computeMaster(available: List<SlotUi>, s0: SlotUi, s1: SlotUi): MasterState {
        if (available.isEmpty()) return MasterState.NO_AVAILABLE
        // 任一可用卡状态未知（-1）时不臆测为「关」，统一标为未知
        if (available.any { it.state !in 0..1 }) return MasterState.UNKNOWN
        val onCount = available.count { it.state == 1 }
        if (available.size == 1) {
            return if (onCount == 1) MasterState.SINGLE_ON else MasterState.SINGLE_OFF
        }
        return when (onCount) {
            available.size -> MasterState.ALL_ON
            0 -> MasterState.ALL_OFF
            else -> MasterState.PARTIAL
        }
    }

    /** 动态快照：格式对齐《5G 开关 Pro》四级信息（状态 / 源头 / 位图+MIUI / 后端+卡槽+写权限），双卡明细原样保留 */
    private fun buildSnapshotText(st: BothSlots.State, backend: com.ysy.fivegswitch.core.Backend?): String {
        val s0 = st.s0
        val s1 = st.s1
        val srcSlot = when {
            s0 != null && s0.setting >= 0 -> s0
            s1 != null && s1.setting >= 0 -> s1
            s0 != null -> s0
            s1 != null -> s1
            else -> null
        }
        val setting = srcSlot?.setting ?: -1
        val settingRaw = srcSlot?.settingRaw ?: "null"
        val settingSource = srcSlot?.settingSource ?: "-"

        val validSnaps = listOfNotNull(s0, s1).filter { it.targetValid }
        val stateSource = validSnaps.map { it.source }.distinct().let { if (it.isEmpty()) "未知" else it.joinToString(" / ") }
        val conflict = setting >= 0 && validSnaps.any { it.maskState >= 0 && it.maskState != setting }
        fun slotStateText(s: FiveG.Snapshot?): String = if (s == null || !s.targetValid) "无卡" else FiveG.txt(s.state)
        val stateLine = "状态：卡 1 ${slotStateText(s0)} · 卡 2 ${slotStateText(s1)}（$stateSource）" +
            if (conflict) "  ⚠ 源头与位图不一致" else ""
        val sourceLine = "源头：fiveg_user_enable=${if (setting >= 0) settingRaw else "读不到"}（$settingSource）"
        val maskPart = "卡 1 ${if (s0 != null && s0.targetValid && s0.mask >= 0) NrBitmap.toHex(s0.mask) else "读不到"} · 卡 2 ${if (s1 != null && s1.targetValid && s1.mask >= 0) NrBitmap.toHex(s1.mask) else "读不到"}"
        val miuiText = if ((s0?.miui ?: -1) == (s1?.miui ?: -1)) FiveG.txt(s0?.miui ?: -1) else "卡 1 ${FiveG.txt(s0?.miui ?: -1)} / 卡 2 ${FiveG.txt(s1?.miui ?: -1)}"
        val bitmapLine = "位图：$maskPart   MIUI：$miuiText（仅参考）"
        val slotText = if (validSnaps.isEmpty()) "无卡" else validSnaps.map { it.slot }.distinct().joinToString(" / ")
        val direct = MiuiSettings.canDirect(context)
        val backendText = when {
            backend != null -> backend.id()
            direct -> "无（直写源头键）"
            else -> "无（未授权，请点「去授权」）"
        }
        val writeText = if (direct) "直写" else "shell"
        // 后端 / 卡槽 / 写权限拆成两行，避免 1080 宽屏上「写权限」被从中间折行
        val backendLine = "后端：$backendText"
        val slotLine = "卡槽：$slotText   写权限：$writeText"
        val raw1 = "卡 1 mask=${NrBitmap.toHex(s0?.mask ?: -1)} subId=${s0?.subId ?: -1} nrState=${s0?.nrState ?: "-"}"
        val raw2 = "卡 2 mask=${NrBitmap.toHex(s1?.mask ?: -1)} subId=${s1?.subId ?: -1} nrState=${s1?.nrState ?: "-"}"
        return "$stateLine\n$sourceLine\n$bitmapLine\n$backendLine\n$slotLine\n$raw1\n$raw2\n版本: ${com.ysy.fivegswitch.BuildConfig.VERSION_NAME} (${com.ysy.fivegswitch.BuildConfig.VERSION_CODE})"
    }

    data class ReadResult(
        val authState: AuthState,
        val shizukuInstalled: Boolean,
        val shizukuRunning: Boolean,
        val shizukuVersion: Int,
        val writeDirect: Boolean,
        val batteryExempt: Boolean,
        val userServiceDetail: String,
        val userServiceConnected: Boolean,
        val aircraftMode: Boolean,
        val noSim: Boolean,
        val bothUnsupported: Boolean,
        val slot0: SlotUi,
        val slot1: SlotUi,
        val master: MasterState,
        val snapshotText: String,
        val consistencyOk: Boolean,
        val offline: Boolean = false
    )
}
