package com.ysy.fivegswitch.core

import android.content.Context
import android.util.Log
import com.ysy.fivegswitch.usvc.UserServiceClient
import moe.shizuku.server.IShizukuService
import rikka.shizuku.Shizuku
import java.util.concurrent.TimeUnit

object ShizukuBackend : Backend() {
    const val REQUEST_CODE = 1001
    private const val TAG = "5GSwitch"
    @Volatile private var sApp: Context? = null

    fun attach(context: Context?) {
        if (context != null) {
            sApp = context.applicationContext ?: context
        }
    }

    fun alive(): Boolean = try { Shizuku.pingBinder() } catch (_: Throwable) { false }
    fun granted(): Boolean = try { alive() && Shizuku.checkSelfPermission() == 0 } catch (_: Throwable) { false }

    fun request() {
        try {
            if (alive()) Shizuku.requestPermission(REQUEST_CODE)
        } catch (th: Throwable) {
            Log.w(TAG, "requestPermission failed: $th")
        }
    }

    override fun id(): String = "shizuku"
    override fun ready(): Boolean = granted()

    override fun detail(): String {
        return try {
            if (!alive()) return "Shizuku 未运行（binder 不可用）"
            val v = "v${Shizuku.getVersion()}"
            if (granted()) "$v 已授权" else "$v 未授权"
        } catch (th: Throwable) {
            th.toString()
        }
    }

    /**
     * 真实探测写入通道：执行一次真实 shell 调用（true）。
     * 判定可写必须以一次真实的远程调用为依据，不能只读 alive/granted 布尔标志——
     * binder 已到达但 attachApplication/授权态尚未同步时，布尔标志可能给出假阳性。
     * 探测通过 = binder 存活 + 已授权 + 与写入同一条通道真实可用。
     */
    fun probeWriteChannel(): Boolean = try {
        alive() && granted() && exec("true").ok()
    } catch (_: Throwable) { false }

    override fun exec(cmd: String): Result {
        if (!alive()) return Result(126, "", "Shizuku 未运行（pingBinder=false）")
        if (!granted()) return Result(126, "", "Shizuku 未授权")
        val viaBinder = execViaBinder(cmd)
        if (viaBinder != null && viaBinder.code != -2) return viaBinder
        val app = sApp ?: return Result(-3, "", "两条通道都不可用：${viaBinder?.err ?: ""}")
        val raw = UserServiceClient.execRaw(app, cmd, 12000L)
            ?: return Result(-3, "", "UserService 不可用（${UserServiceClient.detail()}）")
        val parts = raw.split('\u0001', limit = -1)
        if (parts.size < 3) return Result(-3, "", "UserService 回包异常: $raw")
        val code = parts[0].trim().toIntOrNull() ?: -3
        return Result(code, parts[1].trim(), parts[2].trim())
    }

    private fun execViaBinder(cmd: String): Result? {
        var rp: RemoteProcess? = null
        var th: Throwable? = null
        try {
            val svc = IShizukuService.Stub.asInterface(Shizuku.getBinder()) ?: return null
            val remote = svc.newProcess(arrayOf("sh", "-c", cmd), null, null)
                ?: return Result(-2, "", "newProcess returned null")
            val p = RemoteProcess(remote)
            rp = p
            val sb = StringBuilder()
            val sb2 = StringBuilder()
            val t1 = pump(p.inputStream, sb)
            val t2 = pump(p.errorStream, sb2)
            if (!p.waitFor(10L, TimeUnit.SECONDS)) {
                p.destroy()
                return Result(-1, "", "timeout")
            }
            val code = p.exitValue()
            t1?.join(800L)
            t2?.join(800L)
            return Result(code, sb.toString().trim(), sb2.toString().trim())
        } catch (t: Throwable) {
            th = t
        } finally {
            try { rp?.destroy() } catch (_: Throwable) {}
        }
        Log.w(TAG, "binder exec failed: $th")
        return Result(-2, "", th.toString())
    }
}
