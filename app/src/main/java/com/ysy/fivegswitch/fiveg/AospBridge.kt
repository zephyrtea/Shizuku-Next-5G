package com.ysy.fivegswitch.fiveg

import android.content.Context
import android.os.Process
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import android.telephony.TelephonyManager
import android.util.Log
import com.ysy.fivegswitch.core.Backend
import com.ysy.fivegswitch.usvc.Usvc

/**
 * 标准 API 与 shell 读写 —— 原样沿用 zip 权威实现 fiveg/AospBridge.java。
 * shell 命令一字不改。
 */
object AospBridge {
    private const val TAG = "5GSwitch"

    data class Target(val subId: Int, val slot: Int, val valid: Boolean) {
        fun text(): String = if (!valid) "subId=无效 slot=${if (slot < 0) "?" else slot.toString()}" else "subId=$subId slot=$slot"
    }

    data class Io(val mask: Long, val source: String, val log: String)

    fun resolve(context: Context, slotReq: Int): Target {
        return try {
            val sm = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
                ?: return Target(-1, -1, false)
            var list: List<SubscriptionInfo>? = null
            if (slotReq < 0) {
                val def = SubscriptionManager.getDefaultDataSubscriptionId()
                if (SubscriptionManager.isValidSubscriptionId(def)) {
                    val slotIndex = try { SubscriptionManager.getSlotIndex(def) } catch (_: Throwable) { -1 }
                    return Target(def, slotIndex, true)
                }
                list = try { sm.activeSubscriptionInfoList } catch (_: Throwable) { null }
                if (list.isNullOrEmpty()) return Target(-1, -1, false)
                val info = list[0]
                return Target(info.subscriptionId, info.simSlotIndex, true)
            }
            val forSlot = try {
                sm.getActiveSubscriptionInfoForSimSlotIndex(slotReq)
            } catch (th: Throwable) {
                Log.w(TAG, "getActiveSubscriptionInfoForSimSlotIndex($slotReq) failed: $th")
                null
            }
            if (forSlot != null) return Target(forSlot.subscriptionId, forSlot.simSlotIndex, true)
            list = try { sm.activeSubscriptionInfoList } catch (th: Throwable) {
                Log.w(TAG, "getActiveSubscriptionInfoList failed: $th")
                null
            }
            list?.firstOrNull { it.simSlotIndex == slotReq }?.let {
                return Target(it.subscriptionId, it.simSlotIndex, true)
            }
            Target(-1, slotReq, false)
        } catch (th: Throwable) {
            Log.w(TAG, "resolve target failed: $th")
            Target(-1, -1, false)
        }
    }

    fun listSubs(context: Context): String {
        return try {
            val sm = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
            val list = sm?.activeSubscriptionInfoList
            if (!list.isNullOrEmpty()) {
                list.joinToString("; ") { "${Usvc.KEY_SLOT}${it.simSlotIndex}=sub${it.subscriptionId}" }
            } else "(无活动卡)"
        } catch (th: Throwable) {
            "读取失败: $th"
        }
    }

    private fun tmForSub(context: Context, subId: Int): TelephonyManager? {
        val tm = context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager ?: return null
        return try {
            tm.createForSubscriptionId(subId)
        } catch (_: Throwable) {
            null
        }
    }

    /** 通过反射调用 getAllowedNetworkTypesForReason(0)，兼容 minSdk 30（该 API 自 31 引入） */
    fun readMask(context: Context, subId: Int): Long {
        if (!SubscriptionManager.isValidSubscriptionId(subId)) return -1L
        return try {
            val tm = tmForSub(context, subId) ?: return -1L
            val m = TelephonyManager::class.java.getMethod("getAllowedNetworkTypesForReason", Int::class.javaPrimitiveType)
            (m.invoke(tm, 0) as? Number)?.toLong() ?: -1L
        } catch (th: Throwable) {
            Log.d(TAG, "readMask(sub=$subId) failed: $th")
            -1L
        }
    }

    fun readMaskViaShell(backend: Backend?, subId: Int, slot: Int): Long {
        if (backend != null && backend.ready()) {
            if (slot >= 0) {
                val cmds = arrayOf(
                    "cmd phone get-allowed-network-types-for-users -s $slot",
                    "cmd phone get-allowed-network-types-for-users $slot"
                )
                for (cmd in cmds) {
                    val r = backend.exec(cmd)
                    Log.d(TAG, "get-types slot=$slot code=${r.code} out=${oneLine(r.out)} err=${oneLine(r.err)}")
                    if (r.ok() && r.out.isNotEmpty()) {
                        val parsed = NrBitmap.fromNames(r.out)
                        if (parsed >= 0) return parsed
                    }
                }
            }
            if (SubscriptionManager.isValidSubscriptionId(subId)) {
                val viaIsub = readMaskViaIsub(backend, subId)
                if (viaIsub >= 0) return viaIsub
            }
        }
        return -1L
    }

    internal fun readMaskViaIsub(backend: Backend, subId: Int): Long {
        val r = backend.exec("dumpsys isub")
        Log.d(TAG, "isub read sub=$subId code=${r.code} outLen=${r.out.length} err=${oneLine(r.err)}")
        if (r.ok() && r.out.isNotEmpty()) {
            val prefix = "id=$subId "
            for (part in r.out.split("[SubscriptionInfoInternal:")) {
                val s = part.trim()
                val idx = s.indexOf("allowedNetworkTypesForReasons=user=")
                if (s.startsWith(prefix) && idx >= 0) {
                    val start = idx + 35
                    var end = start
                    while (end < s.length && s[end].isDigit()) end++
                    if (end > start) {
                        return s.substring(start, end).toLongOrNull() ?: continue
                    }
                }
            }
        }
        return -1L
    }

    fun readMaskIo(context: Context, backend: Backend?, subId: Int, slot: Int): Io {
        val app = readMask(context, subId)
        if (app >= 0) return Io(app, "app", "")
        val shell = readMaskViaShell(backend, subId, slot)
        if (shell >= 0) return Io(shell, "shell", "")
        return Io(-1L, "-", "app 与 shell 都读不到")
    }

    fun applyMaskByApi(context: Context, subId: Int, mask: Long): String {
        if (!SubscriptionManager.isValidSubscriptionId(subId)) return "FAIL 无效 subId=$subId"
        return try {
            val tm = tmForSub(context, subId)
                ?: return "FAIL 无 TelephonyManager（进程可能未 attach Context）"
            val m = TelephonyManager::class.java.getMethod(
                "setAllowedNetworkTypesForReason", Int::class.javaPrimitiveType, Long::class.javaPrimitiveType
            )
            m.invoke(tm, 0, mask)
            "ok uid=${Process.myUid()} reason=USER mask=${NrBitmap.toHex(mask)}"
        } catch (e: SecurityException) {
            "FAIL SecurityException（当前 uid=${Process.myUid()} 无 MODIFY_PHONE_STATE）: ${e.message}"
        } catch (th: Throwable) {
            val cause = th.cause ?: th
            "FAIL $cause"
        }
    }

    fun setMaskViaShell(backend: Backend?, slot: Int, mask: Long): String {
        if (backend == null) return "FAIL 无 shell 后端"
        if (!backend.ready()) return "FAIL 后端不可用: ${backend.detail()}"
        if (slot < 0) return "FAIL slot 无效，无法定位 subId"
        val cmds = arrayOf(
            "cmd phone set-allowed-network-types-for-users -s $slot ${NrBitmap.toBinary(mask)}",
            "cmd phone set-allowed-network-types-for-users -s $slot 0x${java.lang.Long.toHexString(mask)}",
            "cmd phone set-allowed-network-types-for-users -s $slot $mask"
        )
        val sb = StringBuilder()
        for (cmd in cmds) {
            val r = backend.exec(cmd)
            if (sb.isNotEmpty()) sb.append(" / ")
            sb.append('[').append(r.code).append("] ").append(oneLine(r.text()))
            if (r.ok()) return sb.toString()
        }
        return "FAIL $sb"
    }

    fun setMaskViaSettings(backend: Backend?, subId: Int, on: Boolean): String {
        if (backend == null || !backend.ready()) return "FAIL 无 shell 后端"
        if (!SubscriptionManager.isValidSubscriptionId(subId)) return "FAIL 无效 subId=$subId"
        val key = "preferred_network_mode$subId"
        val value = if (on) "20" else "11"
        val r = backend.exec("settings put global $key $value")
        val desc = "settings $key=$value [${r.code}] ${oneLine(r.text())}"
        if (!r.ok()) return "FAIL $desc"
        return "$desc → 回读 ${oneLine(backend.exec("settings get global $key").text())}"
    }

    fun stateOf(mask: Long): Int = if (mask < 0) -1 else (if (NrBitmap.hasNr(mask)) 1 else 0)

    /** 按 subId 读取该卡当前数据制式（两卡各自独立，不再都取默认数据卡） */
    fun dataNetworkType(context: Context, subId: Int = -1): Int = try {
        val tm = if (subId > 0) tmForSub(context, subId)
        else context.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        tm?.dataNetworkType ?: -1
    } catch (_: Throwable) {
        -1
    }

    fun typeName(type: Int): String = when (type) {
        1 -> "GPRS"
        2 -> "EDGE"
        3 -> "UMTS"
        13 -> "LTE"
        20 -> "NR(5G)"
        8, 9, 10 -> "HSPA"
        else -> "type=$type"
    }

    fun oneLine(s: String?): String {
        if (s == null) return ""
        val t = s.replace('\n', ' ').trim()
        return if (t.length <= 160) t else t.substring(0, 160) + "…"
    }
}
