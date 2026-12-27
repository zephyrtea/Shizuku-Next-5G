package com.ysy.fivegswitch.data

import android.content.Context
import android.os.Build
import com.ysy.fivegswitch.BuildConfig
import com.ysy.fivegswitch.core.Backends
import com.ysy.fivegswitch.core.Env
import com.ysy.fivegswitch.fiveg.AospBridge
import com.ysy.fivegswitch.fiveg.BothSlots
import com.ysy.fivegswitch.fiveg.FiveG
import com.ysy.fivegswitch.fiveg.MiuiBridge
import com.ysy.fivegswitch.fiveg.MiuiSettings
import com.ysy.fivegswitch.fiveg.NrBitmap
import com.ysy.fivegswitch.usvc.UserServiceClient
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

object DiagReporter {
    /** 诊断报告打包结果：正文 + 判定 + 降级结论（全部由真实状态生成，打开报告时在 IO 线程构建） */
    data class Report(val text: String, val verdict: String, val degrade: String)

    private fun stamp(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())
        sdf.timeZone = TimeZone.getTimeZone("GMT+8")
        return sdf.format(Date())
    }

    /** 诊断报告全文：内容顺序固定，由真实设备状态生成 */
    fun buildReport(context: Context, tileLabel: String, forceAll: Boolean, alignMask: Boolean, themeMode: Int): Report {
        val backend = Backends.active(context)
        val mset = MiuiSettings.read(context, backend)
        val direct = MiuiSettings.canDirect(context)
        val sh = Backends.shizuku()
        val shGranted = sh.granted()
        val shAlive = try { sh.alive() } catch (_: Throwable) { false }
        val installed = Env.isShizukuInstalled(context)
        val channel = when {
            shGranted -> "Shizuku 已授权"
            direct -> "仅直写（Shizuku 未连接/未授权，只能写源头键 fiveg_user_enable）"
            else -> "无可用写入通道"
        }

        // 双卡状态只读取一次（此前逐卡 snapshot 后又整组读一次，重复执行 shell 探测）
        val st = BothSlots.read(context, backend)

        val sb = StringBuilder()
        sb.append("机型: ${Build.MANUFACTURER} ${Build.BRAND} ${Build.MODEL}\n")
        sb.append("系统: Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n")
        sb.append("后端: ${backend?.id() ?: "无"}\n")
        val shVer = try { rikka.shizuku.Shizuku.getVersion() } catch (_: Throwable) { 0 }
        sb.append("Shizuku: 已安装=${if (installed) "是" else "否"} 运行中=${if (shAlive) "是" else "否"} " +
            "版本=${if (shVer > 0) "v$shVer" else "未知"} 授权=${if (shGranted) "已授权" else "未授权"}\n")
        sb.append("授权态: ${if (shGranted) "已授权" else "未授权"}\n")
        sb.append("源头键 fiveg_user_enable: ${mset.raw} → ${FiveG.txt(mset.value)}（${mset.source}）  写权限: ${if (direct) "直写" else "shell"}\n")
        sb.append("写入通道: $channel\n")
        sb.append("对齐 AOSP 位图: ${if (alignMask) "开" else "关"}\n")
        sb.append("在用车: ${AospBridge.listSubs(context)}\n")
        for (slot in 0..1) {
            val snap = (if (slot == 0) st.s0 else st.s1) ?: FiveG.Snapshot()
            sb.append("${BothSlots.slotName(slot)}:\n")
            sb.append("  解析目标: ${if (snap.targetValid) "subId=${snap.subId} slot=${snap.slot}" else "无效（该槽无卡 / 读不到 subscription）"}\n")
            sb.append("  MIUI 5G 开关: ${FiveG.txt(snap.miui)}（仅参考）\n")
            sb.append("  AOSP 位图: ${NrBitmap.describe(snap.mask)} (${snap.maskSource}) → ${FiveG.txt(snap.maskState)}\n")
            sb.append("  最终判定: ${FiveG.txt(snap.state)} 来源: ${snap.source}\n")
            sb.append("  数据制式: ${AospBridge.typeName(snap.dataType)}\n")
            sb.append("  nrState: ${if (snap.nrState == "-") "nrState=****（探测失败）" else snap.nrState}\n")
        }
        val usvcReady = UserServiceClient.isReady()
        sb.append("UserService: ${UserServiceClient.detail()} state=${UserServiceClient.state()} info=${UserServiceClient.info(context) ?: "（探测失败）"}\n")
        val degrade = if (usvcReady) {
            "UserService 已连接（uid=2000），未发生降级；读取与写入走 Shizuku binder / UserService。"
        } else {
            "UserService ${UserServiceClient.detail()}；已自动降级 binder 直连，NR 状态探测可能失败，判定以 AOSP 位图与源头键为准。"
        }
        sb.append("  降级说明: $degrade\n")
        sb.append("MIUI 接口清单: ${MiuiBridge.api()}\n")
        sb.append("位图说明: bit19=NR(0x80000) bit18=LTE_CA(0x40000) bit17=IWLAN(0x20000) bit12=LTE(0x1000)\n")
        sb.append("最近切换记录（最多 12 条）:\n")
        val hist = HistoryStore.recent()
        if (hist.isEmpty()) sb.append("  （无）\n")
        else hist.forEach { sb.append("  ${it.time} ${it.target} ${it.action} ${it.result}\n") }
        sb.append("当前场景/状态: ${st.line()}\n")
        sb.append("一致性: ${BothSlots.consistency(st, alignMask)}\n")
        sb.append("磁贴名: $tileLabel\n")
        sb.append("主题: ${when (themeMode) { 1 -> "浅色"; 2 -> "深色"; else -> "跟随系统" }}\n")
        sb.append("写入层: ${if (forceAll) "全部写入层" else "AOSP 位图"}  对齐位图: ${if (alignMask) "开" else "关"}\n")
        sb.append("故障注入: ${if (BuildConfig.DEBUG) "仅 Debug 可用" else "无"}\n")
        sb.append("版本: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})\n")
        sb.append("时间戳(UTC+8): ${stamp()}\n")

        // 判定：逐卡给出真实状态与来源，并纳入源头键、对齐设置与写入通道（不再用「任一卡含 NR」笼统概括）
        val snaps = listOf(st.s0, st.s1)
        val parts = snaps.mapIndexed { idx, sn ->
            if (sn == null || !sn.targetValid) "卡 ${idx + 1} 无卡"
            else "卡 ${idx + 1} ${FiveG.txt(sn.state)}（${sn.source}，位图 ${NrBitmap.toHex(sn.mask)}）"
        }
        val conflict = mset.value >= 0 && snaps.any {
            it != null && it.targetValid && it.maskState >= 0 && it.maskState != mset.value
        }
        val verdict = buildString {
            append(parts.joinToString(" / "))
            append("；源头键 fiveg_user_enable=${mset.raw}（${mset.source}）")
            append("；对齐位图：${if (alignMask) "开" else "关"}")
            append("；写入通道：$channel")
            if (conflict) append("；⚠ 源头与位图不一致")
        }
        return Report(sb.toString(), verdict, degrade)
    }
}
