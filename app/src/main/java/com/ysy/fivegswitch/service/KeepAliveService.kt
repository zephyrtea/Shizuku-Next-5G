package com.ysy.fivegswitch.service

import android.app.Service
import android.content.Intent
import android.os.IBinder

/**
 * 轻量后台保活服务：不启动前台、不显示任何通知。
 * 仅以 START_STICKY 略微提升进程优先级，切到后台后尽量维持磁贴与状态同步；
 * 系统回收后会尝试重建。由主界面启动。
 */
class KeepAliveService : Service() {
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null
}
