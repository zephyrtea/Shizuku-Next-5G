package com.ysy.fivegswitch.ui

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * 磁贴长按入口：系统派发 ACTION_QS_TILE_PREFERENCES 时启动本透明 Activity，
 * 不做界面渲染，直接把 App 主界面（MainActivity）带到前台后立即结束。
 */
class TilePrefsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            startActivity(intent)
        } catch (_: Throwable) {
        }
        finish()
    }
}
