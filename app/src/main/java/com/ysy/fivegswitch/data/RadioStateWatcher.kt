package com.ysy.fivegswitch.data

import android.Manifest
import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.ServiceState
import android.telephony.TelephonyCallback
import android.telephony.TelephonyDisplayInfo
import android.telephony.TelephonyManager

/**
 * 实时 5G 状态监听：监听「服务态」与「服务显示制式」（5G/4G 图标切换、信号恢复、漫游/制式变化）变化，
 * 变化时回调 onChanged，由调用方做防抖后静默刷新面板并同步磁贴。
 * - API 31+：TelephonyCallback（ServiceStateListener + DisplayInfoChangedListener）
 * - API 30：PhoneStateListener（LISTEN_SERVICE_STATE | LISTEN_DISPLAY_INFO_CHANGED）
 * 未授予 READ_PHONE_STATE 或系统服务不可用时静默不注册；任何异常都在内部吞掉，不影响主流程。
 */
class RadioStateWatcher(private val ctx: Context, private val onChanged: () -> Unit) {
    private val tm: TelephonyManager? = try {
        ctx.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
    } catch (_: Throwable) {
        null
    }
    private var modern: TelephonyCallback? = null
    private var legacy: PhoneStateListener? = null
    private var started = false

    private fun hasPermission(): Boolean = try {
        ctx.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    @SuppressLint("MissingPermission")
    fun start() {
        val m = tm ?: return
        if (started || !hasPermission()) return
        started = true
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                startModern(m)
            } else {
                startLegacy(m)
            }
        } catch (_: Throwable) {
            stop()
        }
    }

    @TargetApi(Build.VERSION_CODES.S)
    private fun startModern(m: TelephonyManager) {
        val cb = object : TelephonyCallback(), TelephonyCallback.ServiceStateListener, TelephonyCallback.DisplayInfoListener {
            override fun onServiceStateChanged(serviceState: ServiceState) {
                try { onChanged() } catch (_: Throwable) {}
            }

            override fun onDisplayInfoChanged(telephonyDisplayInfo: TelephonyDisplayInfo) {
                try { onChanged() } catch (_: Throwable) {}
            }
        }
        m.registerTelephonyCallback(ctx.mainExecutor, cb)
        modern = cb
    }

    @Suppress("DEPRECATION")
    @TargetApi(Build.VERSION_CODES.R)
    private fun startLegacy(m: TelephonyManager) {
        val l = object : PhoneStateListener() {
            override fun onServiceStateChanged(serviceState: ServiceState?) {
                try { onChanged() } catch (_: Throwable) {}
            }

            override fun onDisplayInfoChanged(telephonyDisplayInfo: TelephonyDisplayInfo) {
                try { onChanged() } catch (_: Throwable) {}
            }
        }
        m.listen(l, PhoneStateListener.LISTEN_SERVICE_STATE or PhoneStateListener.LISTEN_DISPLAY_INFO_CHANGED)
        legacy = l
    }

    fun stop() {
        if (!started) return
        started = false
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                modern?.let { tm?.unregisterTelephonyCallback(it) }
            } else {
                @Suppress("DEPRECATION")
                legacy?.let { tm?.listen(it, PhoneStateListener.LISTEN_NONE) }
            }
        } catch (_: Throwable) {
        }
        modern = null
        legacy = null
    }
}
