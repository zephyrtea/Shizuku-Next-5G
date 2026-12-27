package com.ysy.fivegswitch.fiveg

import android.content.Context
import android.telephony.TelephonyManager

/** NR 实时状态探测 —— 原样沿用 zip 权威实现 fiveg/NrProbe.java，并支持按 subId 分卡探测 */
object NrProbe {
    fun state(context: Context, subId: Int = -1): String {
        return try {
            val base = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return "-"
            val tm = if (subId > 0) base.createForSubscriptionId(subId) else base
            val s = tm.serviceState?.toString() ?: return "-"
            var idx = s.indexOf("nrState=")
            if (idx < 0) idx = s.indexOf("mNrState=")
            if (idx < 0) return "-"
            val end = s.indexOf(' ', idx)
            (if (end > idx) s.substring(idx, end) else s.substring(idx)).replace(" ", "")
        } catch (_: Throwable) {
            "-"
        }
    }
}
