package com.ysy.fivegswitch.fiveg

import android.content.Context
import android.provider.Settings
import com.ysy.fivegswitch.core.Backend

/**
 * 系统「5G」源头设置键 fiveg_user_enable 读写（参考《5G 开关 Pro 2.8》做法）：
 * - 读取：本进程直读 Settings.Global（免权限），失败再用 Shizuku shell `settings get global`；
 * - 写入：自动用 shell 授予本应用 WRITE_SECURE_SETTINGS 后直接 putInt（最快），未授予时退回 `settings put global`；
 * - 写权限自授 6 小时内最多尝试一次，结果保存在同步 SharedPreferences，供写入与快照同步读取。
 */
object MiuiSettings {
    const val PERM = "android.permission.WRITE_SECURE_SETTINGS"
    const val KEY = "fiveg_user_enable"

    private const val SP = "fiveg_aux"
    private const val K_GRANT_AT = "grant_at"
    private const val K_GRANT_OK = "grant_ok"
    private const val K_GRANT_MSG = "grant_msg"
    const val GRANT_COOLDOWN_MS = 6 * 60 * 60 * 1000L

    @Volatile private var localBlocked = false

    /** 同步缓存（与 DataStore 的 align_mask 保持镜像，供无协程上下文的核心层同步读取） */
    private const val K_ALIGN_MASK = "align_mask"

    data class Val(val value: Int, val raw: String, val source: String) {
        fun known(): Boolean = value >= 0
    }

    /** 写权限自授状态：直写 / shell、上次自授结果与 6 小时冷却剩余 */
    data class GrantInfo(
        val direct: Boolean,
        val lastAt: Long,
        val lastOk: Boolean,
        val msg: String,
        val cooldownRemainMs: Long
    )

    /** 原值读不到时，仅当明确是「键不存在 / 空串」才视为原值未设置 */
    fun isAbsentRaw(raw: String): Boolean = raw == "null" || raw == "空串"

    private fun sp(context: Context) = context.getSharedPreferences(SP, Context.MODE_PRIVATE)

    fun alignMaskSync(context: Context): Boolean = sp(context).getBoolean(K_ALIGN_MASK, true)

    fun setAlignMaskSync(context: Context, v: Boolean) {
        sp(context).edit().putBoolean(K_ALIGN_MASK, v).apply()
    }

    fun readLocal(context: Context): Val {
        if (localBlocked) return Val(-1, "本进程无读权限", "app")
        return try {
            val s = Settings.Global.getString(context.contentResolver, KEY)
            val raw = s?.trim() ?: "null"
            Val(parse(raw), if (raw.isEmpty()) "空串" else raw, "app")
        } catch (e: SecurityException) {
            localBlocked = true
            Val(-1, "ERR ${e.javaClass.simpleName}", "app")
        } catch (th: Throwable) {
            Val(-1, "ERR ${th.javaClass.simpleName}", "app")
        }
    }

    fun readViaBackend(backend: Backend?): Val {
        if (backend == null || !backend.ready()) return Val(-1, "无后端", "-")
        val r = backend.exec("settings get global $KEY")
        if (!r.ok()) return Val(-1, "失败[${r.code}] ${oneLine(r.text())}", backend.id())
        val raw = r.out.trim()
        if (raw.isEmpty() || raw.equals("null", ignoreCase = true)) return Val(-1, "null", backend.id())
        return Val(parse(raw), raw, backend.id())
    }

    /** 本进程优先；读不到再用后端；都读不到返回本进程结果（app） */
    fun read(context: Context, backend: Backend?): Val {
        val local = readLocal(context)
        if (local.known()) return local
        val via = readViaBackend(backend)
        return if (via.known()) via else local
    }

    fun canDirect(context: Context): Boolean = try {
        context.checkSelfPermission(PERM) == android.content.pm.PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) { false }

    /** 当前写权限状态与上次自授记录（供设置页展示） */
    fun grantInfo(context: Context): GrantInfo {
        val s = sp(context)
        val at = s.getLong(K_GRANT_AT, 0L)
        val remain = if (at > 0) (GRANT_COOLDOWN_MS - (System.currentTimeMillis() - at)).coerceAtLeast(0L) else 0L
        return GrantInfo(
            direct = canDirect(context),
            lastAt = at,
            lastOk = s.getBoolean(K_GRANT_OK, false),
            msg = s.getString(K_GRANT_MSG, "") ?: "",
            cooldownRemainMs = remain
        )
    }

    /** 手动立即申请写权限（忽略 6 小时冷却，供设置页「重新申请写权限」使用） */
    fun grantNow(context: Context, backend: Backend?): String {
        if (canDirect(context)) {
            val msg = context.getString(com.ysy.fivegswitch.R.string.write_perm_has)
            sp(context).edit()
                .putLong(K_GRANT_AT, System.currentTimeMillis())
                .putBoolean(K_GRANT_OK, true)
                .putString(K_GRANT_MSG, msg)
                .apply()
            return msg
        }
        if (backend == null || !backend.ready()) {
            return context.getString(com.ysy.fivegswitch.R.string.write_perm_no_shizuku)
        }
        val r = backend.exec("pm grant ${context.packageName} $PERM")
        val ok = canDirect(context)
        val msg = if (ok) context.getString(com.ysy.fivegswitch.R.string.write_perm_granted)
        else context.getString(com.ysy.fivegswitch.R.string.write_perm_grant_failed_fmt, r.code, oneLine(r.text()))
        sp(context).edit()
            .putLong(K_GRANT_AT, System.currentTimeMillis())
            .putBoolean(K_GRANT_OK, ok)
            .putString(K_GRANT_MSG, msg)
            .apply()
        return msg
    }

    /** 自动把 WRITE_SECURE_SETTINGS 授予本应用（6 小时内最多一次），返回过程说明 */
    fun ensureGrant(context: Context, backend: Backend?): String {
        if (canDirect(context)) {
            sp(context).edit().putBoolean(K_GRANT_OK, true).apply()
            return context.getString(com.ysy.fivegswitch.R.string.write_perm_has)
        }
        if (backend == null || !backend.ready()) return "无后端"
        val s = sp(context)
        val at = s.getLong(K_GRANT_AT, 0L)
        if (at > 0 && System.currentTimeMillis() - at < GRANT_COOLDOWN_MS) {
            return context.getString(com.ysy.fivegswitch.R.string.write_perm_cooldown_skip)
        }
        return grantNow(context, backend)
    }

    /** 写源头键：能直写就 putInt，否则走 shell；返回实际命中的通道与结果 */
    fun write(context: Context, backend: Backend?, on: Boolean): String {
        val want = if (on) 1 else 0
        val sb = StringBuilder()
        if (canDirect(context)) {
            try {
                Settings.Global.putInt(context.contentResolver, KEY, want)
                sb.append("app=$want")
                if (readLocal(context).value == want) return sb.toString()
                sb.append("(回读未变)")
            } catch (th: Throwable) {
                sb.append("app!").append(th.javaClass.simpleName)
            }
        }
        if (backend == null || !backend.ready()) {
            return if (sb.isEmpty()) "无写权限且无后端" else "$sb / 无后端"
        }
        val r = backend.exec("settings put global $KEY $want")
        if (sb.isNotEmpty()) sb.append(" / ")
        sb.append(backend.id()).append('[').append(r.code).append(']')
        if (!r.ok()) sb.append(' ').append(oneLine(r.text()))
        return sb.toString()
    }

    /** 删除源头键（回滚：写入前该键不存在时恢复为未设置），返回实际命中的通道与结果 */
    fun delete(context: Context, backend: Backend?): String {
        val sb = StringBuilder()
        if (canDirect(context)) {
            try {
                Settings.Global.putString(context.contentResolver, KEY, null)
                sb.append("app=null")
                if (readLocal(context).value < 0) return sb.toString()
                sb.append("(回读仍存在)")
            } catch (th: Throwable) {
                sb.append("app!").append(th.javaClass.simpleName)
            }
        }
        if (backend == null || !backend.ready()) {
            return if (sb.isEmpty()) "无写权限且无后端" else "$sb / 无后端"
        }
        val r = backend.exec("settings delete global $KEY")
        if (sb.isNotEmpty()) sb.append(" / ")
        sb.append(backend.id()).append('[').append(r.code).append(']')
        if (!r.ok()) sb.append(' ').append(oneLine(r.text()))
        return sb.toString()
    }

    private fun parse(raw: String): Int = when {
        raw == "1" || raw.equals("true", ignoreCase = true) -> 1
        raw == "0" || raw.equals("false", ignoreCase = true) -> 0
        else -> -1
    }

    private fun oneLine(s: String?): String {
        if (s == null) return ""
        val t = s.replace('\n', ' ').trim()
        return if (t.length > 80) t.substring(0, 80) + "…" else t
    }
}
