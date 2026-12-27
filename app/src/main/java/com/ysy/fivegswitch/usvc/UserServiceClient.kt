package com.ysy.fivegswitch.usvc

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.util.Log
import com.ysy.fivegswitch.core.ShizukuBackend
import rikka.shizuku.Shizuku
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

object UserServiceClient {
    private const val BIND_TIMEOUT_MS = 5000L
    private const val FAIL_COOLDOWN_MS = 30_000L
    const val STATE_NOT_READY = 0
    const val STATE_READY = 1
    const val STATE_FAILED = 2
    private const val TAG = "5GSwitch"
    private val LOCK = Any()
    private val sWarming = AtomicBoolean(false)

    @Volatile private var sBinder: IBinder? = null
    @Volatile private var sDeadHooked = false
    @Volatile private var sLatch: CountDownLatch? = null
    @Volatile private var sReplyHandler: Handler? = null
    @Volatile private var sReplyThread: HandlerThread? = null
    @Volatile private var sDetail = "未连接"
    @Volatile private var sState = STATE_NOT_READY
    @Volatile private var sFailAt = 0L

    private val CONN = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            sBinder = binder
            sState = STATE_READY
            sDetail = "已连接（uid=2000）"
            Log.i(TAG, "usvc connected: $name")
            sLatch?.countDown()
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            sBinder = null
            sState = STATE_NOT_READY
            sDetail = "已断开"
            Log.w(TAG, "usvc disconnected: $name")
        }
    }

    fun state(): Int = if (sBinder != null) STATE_READY else sState
    fun detail(): String = sDetail
    fun isReady(): Boolean = sBinder != null

    /** 授权成功后调用：清掉失败冷却，允许立刻重绑一次 */
    fun resetFailure() {
        sFailAt = 0L
        if (sBinder == null) {
            sState = STATE_NOT_READY
            sDetail = "未连接"
        }
    }

    fun warmup(contextParam: Context) {
        if (sBinder == null && System.currentTimeMillis() - sFailAt >= FAIL_COOLDOWN_MS &&
            ShizukuBackend.granted() && sWarming.compareAndSet(false, true)) {
            val context = contextParam.applicationContext ?: contextParam
            Thread({
                try {
                    ensureReady(context, BIND_TIMEOUT_MS)
                } finally {
                    sWarming.set(false)
                }
            }, "usvc-warm").start()
        }
    }

    fun ensureReady(contextParam: Context, timeoutMs: Long): Boolean {
        var context = contextParam
        if (sBinder != null) return true
        // 已知失败后冷却期内直接返回，避免每次刷新/诊断都卡 5 秒等绑定超时
        val now = System.currentTimeMillis()
        if (sState == STATE_FAILED && now - sFailAt < FAIL_COOLDOWN_MS) return false
        if (Looper.myLooper() == Looper.getMainLooper()) {
            sDetail = "拒绝在主线程绑定 UserService"
            return false
        }
        if (!ShizukuBackend.alive()) {
            // Shizuku 未运行不是绑定失败：不写入 30 秒冷却，binder 到达后可立即重连
            sState = STATE_NOT_READY
            sDetail = "Shizuku 未运行（pingBinder=false）"
            return false
        }
        if (!ShizukuBackend.granted()) {
            // 未授权不自动弹授权框（面板里有「去授权」），也不计入失败冷却
            sState = STATE_NOT_READY
            sDetail = "Shizuku 未授权"
            return false
        }
        context = context.applicationContext ?: context
        val deadline = System.currentTimeMillis() + maxOf(timeoutMs, BIND_TIMEOUT_MS)
        if (sBinder != null) return true
        val remain = deadline - System.currentTimeMillis()
        if (remain > 0) {
            bindOnce(context, minOf(BIND_TIMEOUT_MS, remain))
            if (sBinder != null) {
                sState = STATE_READY
                sDetail = "已连接（uid=2000）"
                return true
            }
            sleepQuiet(300L)
        }
        return sBinder != null
    }

    private fun bindOnce(context: Context, timeoutMs: Long) {
        synchronized(LOCK) {
            if (sBinder != null) return
            val latch = CountDownLatch(1)
            sLatch = latch
            try {
                hookDead()
                val args = Shizuku.UserServiceArgs(ComponentName(context.packageName, UserService::class.java.name))
                    .processNameSuffix("usvc")
                    .debuggable(false)
                    .version(1)
                    .daemon(false)
                Shizuku.bindUserService(args, CONN)
                if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS) && sBinder == null) {
                    sState = STATE_FAILED
                    sFailAt = System.currentTimeMillis()
                    sDetail = "未连接（Shizuku 拉起服务失败：ClassCastException，服务实例无法转成 IBinder）→ 已改用 binder 直连通道"
                    Log.w(TAG, sDetail)
                }
            } catch (th: Throwable) {
                sState = STATE_FAILED
                sFailAt = System.currentTimeMillis()
                sDetail = "绑定异常: $th"
                Log.w(TAG, "bindUserService failed", th)
            } finally {
                sLatch = null
            }
        }
    }

    private fun hookDead() {
        if (sDeadHooked) return
        try {
            Shizuku.addBinderDeadListener {
                sBinder = null
                sState = STATE_NOT_READY
                sDetail = "Shizuku 已断开"
                Log.w(TAG, "shizuku binder dead, usvc invalidated")
            }
            sDeadHooked = true
        } catch (th: Throwable) {
            Log.w(TAG, "addBinderDeadListener failed: $th")
        }
    }

    fun call(context: Context, what: Int, arg1: Int, bundle: Bundle?, timeoutMs: Long): String? {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            sDetail = "拒绝在主线程调用"
            return null
        }
        if (!ensureReady(context, timeoutMs)) return null
        val latch = CountDownLatch(1)
        val result = arrayOfNulls<String>(1)
        return try {
            val messenger = Messenger(object : Handler(replyLooper()) {
                override fun handleMessage(msg: Message) {
                    val data = msg.data
                    result[0] = data?.getString(Usvc.KEY_RESULT)
                    latch.countDown()
                }
            })
            val msg = Message.obtain(null, what, arg1, 0).apply {
                replyTo = messenger
                if (bundle != null) data = bundle
            }
            val binder = sBinder ?: run {
                sDetail = "binder 已失效"
                return null
            }
            Messenger(binder).send(msg)
            if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS)) {
                sDetail = "调用超时（${timeoutMs}ms 无应答）"
                return null
            }
            result[0]
        } catch (th: Throwable) {
            sDetail = "调用失败: $th"
            Log.w(TAG, "usvc call failed", th)
            null
        }
    }

    @Synchronized
    private fun replyLooper(): Looper {
        if (sReplyHandler == null) {
            val ht = HandlerThread("usvc-reply").also { it.start() }
            sReplyThread = ht
            sReplyHandler = Handler(ht.looper)
        }
        return sReplyHandler!!.looper
    }

    fun setMask(context: Context, subId: Int, slot: Int, mask: Long): String? {
        val bundle = Bundle().apply {
            putInt(Usvc.KEY_SLOT, slot)
            putLong(Usvc.KEY_MASK, mask)
        }
        return call(context, Usvc.MSG_SET_MASK, subId, bundle, 6000L)
    }

    fun info(context: Context): String? = if (sBinder != null) call(context, Usvc.MSG_INFO, 0, null, 1500L) else null

    fun execRaw(context: Context, cmd: String, timeoutMs: Long): String? {
        val bundle = Bundle().apply { putString(Usvc.KEY_CMD, cmd) }
        return call(context, Usvc.MSG_EXEC, 0, bundle, timeoutMs)
    }

    private fun sleepQuiet(ms: Long) {
        try { Thread.sleep(ms) } catch (_: InterruptedException) { Thread.currentThread().interrupt() }
    }
}
