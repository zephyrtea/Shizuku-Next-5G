package com.ysy.fivegswitch.data

import android.os.Build
import com.ysy.fivegswitch.BuildConfig
import com.ysy.fivegswitch.fiveg.FiveG
import com.ysy.fivegswitch.fiveg.NrBitmap

/**
 * 问题反馈模板：自动带入设备型号、Android 版本、Shizuku 状态、SIM 卡槽信息与 App 版本。
 * 仅拼装文本并生成 GitHub Issues 新建页链接，不自动提交；最终是否提交由用户在浏览器中决定。
 */
object Feedback {

    fun issueTitle(): String = "[问题反馈] ${Build.MODEL} · Android ${Build.VERSION.RELEASE}"

    fun issueBody(state: UiState, switchDiag: String = ""): String = buildString {
        append("### 现象\n（请描述遇到的问题或建议）\n\n")
        append("### 复现步骤\n1. \n2. \n\n")
        append("### 期望结果\n\n\n")
        append("### 实际结果\n\n\n")
        append("---\n")
        append("### 诊断信息（自动生成，提交前可自行删改）\n")
        append("- 设备型号：").append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append('\n')
        append("- Android 版本：").append(Build.VERSION.RELEASE).append("（API ").append(Build.VERSION.SDK_INT).append("）\n")
        append("- Shizuku 状态：").append(shizukuText(state)).append('\n')
        append("- SIM 卡槽：").append(slotsText(state)).append('\n')
        append("- App 版本：v").append(BuildConfig.VERSION_NAME).append("（").append(BuildConfig.VERSION_CODE).append("）\n")
        if (switchDiag.isNotBlank()) {
            append(switchDiag).append('\n')
        }
    }

    private fun shizukuText(s: UiState): String {
        val installed = if (s.shizukuInstalled) "已安装" else "未安装"
        val running = when {
            s.shizukuRunning || s.shizukuVersion > 0 -> "运行中"
            s.shizukuInstalled -> "未运行"
            else -> ""
        }
        val ver = if (s.shizukuVersion > 0) " v${s.shizukuVersion}" else ""
        val auth = when (s.authState) {
            AuthState.GRANTED -> "已授权"
            AuthState.DENIED -> "已拒绝授权"
            AuthState.UNAUTHORIZED -> "未授权"
            AuthState.WAITING -> "连接中"
            AuthState.TIMEOUT -> "连接超时"
            AuthState.NOT_RUNNING -> "服务未运行"
            AuthState.NOT_INSTALLED -> "未安装"
        }
        val write = if (s.writeDirect) "直写" else "shell"
        return buildString {
            append(installed)
            if (running.isNotEmpty()) append(" · ").append(running).append(ver)
            append(" · ").append(auth).append(" · 写权限 ").append(write)
        }
    }

    private fun slotsText(s: UiState): String {
        if (!s.phonePermGranted) return "未授予电话权限（READ_PHONE_STATE），无法读取卡槽"
        return "${slotText("卡 1", s.slot0)} · ${slotText("卡 2", s.slot1)}"
    }

    private fun slotText(label: String, slot: SlotUi): String = when {
        !slot.present -> "$label 无卡"
        slot.subId <= 0 -> "$label 有卡（未就绪）"
        else -> buildString {
            append(label).append(" subId=").append(slot.subId)
            append(" 5G=").append(FiveG.txt(slot.state))
            if (slot.mask >= 0) append("（").append(NrBitmap.toHex(slot.mask)).append("）")
        }
    }
}
