package com.ysy.fivegswitch.usvc

import android.app.Service
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.util.Log
import com.ysy.fivegswitch.fiveg.AospBridge
import com.ysy.fivegswitch.fiveg.Mask
import com.ysy.fivegswitch.fiveg.MiuiBridge
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

class UserService : Service() {
    private var messenger: Messenger? = null
    private var thread: HandlerThread? = null
    private var worker: Handler? = null

    override fun onCreate() {
        super.onCreate()
        Log.i(TAG, "usvc onCreate uid=${android.os.Process.myUid()} pid=${android.os.Process.myPid()}")
        val ht = HandlerThread("usvc").also { it.start() }
        thread = ht
        val w = object : Handler(ht.looper) {
            override fun handleMessage(msg: Message) = dispatch(msg)
        }
        worker = w
        messenger = Messenger(w)
    }

    override fun onBind(intent: Intent?): IBinder? = messenger?.binder

    override fun onDestroy() {
        thread?.quitSafely()
        super.onDestroy()
    }

    private fun dispatch(msg: Message) {
        val result = try {
            when (msg.what) {
                Usvc.MSG_SET_MASK -> {
                    val data = msg.data
                    val subId = msg.arg1
                    val slot = data?.getInt(Usvc.KEY_SLOT, -1) ?: -1
                    val mask = data?.getLong(Usvc.KEY_MASK, -1L) ?: -1L
                    applyMask(subId, slot, mask)
                }
                Usvc.MSG_EXEC -> execRaw(msg.data?.getString(Usvc.KEY_CMD) ?: "")
                else -> "uid=${android.os.Process.myUid()} pid=${android.os.Process.myPid()} tm=${MiuiBridge.hasTm()} state=${txt(MiuiBridge.read())} cards=${AospBridge.listSubs(this)}"
            }
        } catch (th: Throwable) {
            "EX ${Log.getStackTraceString(th)}"
        }
        reply(msg, result)
    }

    private fun reply(msg: Message, result: String) {
        val to = msg.replyTo ?: return
        try {
            val bundle = Bundle().apply { putString(Usvc.KEY_RESULT, result) }
            val out = Message.obtain(null as Handler?, msg.what).apply { data = bundle }
            to.send(out)
        } catch (th: Throwable) {
            Log.w(TAG, "reply failed: $th")
        }
    }

    private fun applyMask(subId: Int, slot: Int, mask: Long): String {
        val head = "uid=${android.os.Process.myUid()} sub=$subId slot=$slot mask=${Mask.toHex(mask)}"
        val api = AospBridge.applyMaskByApi(this, subId, mask)
        if (api.startsWith("ok")) return "ok $head | api:$api"
        if (slot >= 0) {
            val sh = exec("cmd phone set-allowed-network-types-for-users -s $slot ${Mask.toBinary(mask)}")
            return if (sh.startsWith("ok")) "ok $head | api:$api | sh:$sh" else "FAIL $head | api:$api | sh:$sh"
        }
        return "FAIL $head | api:$api（slot 未知，无法走 cmd phone）"
    }

    private fun exec(cmd: String): String {
        val raw = execRaw(cmd)
        val parts = raw.split('\u0001', limit = -1)
        if (parts.size < 3) return "FAIL $raw"
        var out = parts[1].trim()
        var err = parts[2].trim()
        if (out.isEmpty()) out = err
        return (if (parts[0] == "0") "ok" else "FAIL") + " [${parts[0]}] $out"
    }

    private fun execRaw(cmd: String): String {
        var proc: Process? = null
        return try {
            val p = Runtime.getRuntime().exec(arrayOf("sh", "-c", cmd))
            proc = p
            val sb = StringBuilder()
            val sb2 = StringBuilder()
            val t1 = pump(p.inputStream, sb)
            val t2 = pump(p.errorStream, sb2)
            if (!p.waitFor(8L, TimeUnit.SECONDS)) {
                p.destroy()
                return "-1\u0001\u0001timeout"
            }
            val code = p.exitValue()
            t1?.join(500L)
            t2?.join(500L)
            val result = "$code\u0001$sb\u0001$sb2"
            p.destroy()
            result
        } catch (th: Throwable) {
            "-2\u0001\u0001$th"
        } finally {
            proc?.destroy()
        }
    }

    private fun pump(inputStream: InputStream, sb: StringBuilder): Thread {
        val t = Thread({
            val buf = ByteArray(4096)
            while (true) {
                try {
                    val n = inputStream.read(buf)
                    if (n <= 0) return@Thread
                    sb.append(String(buf, 0, n, StandardCharsets.UTF_8))
                } catch (_: Throwable) {
                    return@Thread
                }
            }
        }, "usvc-pump")
        t.isDaemon = true
        t.start()
        return t
    }

    companion object {
        private const val TAG = "5GSwitch"
        internal fun txt(state: Int): String = when {
            state < 0 -> "未知"
            state == 1 -> "开"
            else -> "关"
        }
    }
}
