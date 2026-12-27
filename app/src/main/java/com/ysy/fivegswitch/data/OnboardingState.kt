package com.ysy.fivegswitch.data

/**
 * 首次设置引导（3 步）：
 * 0 = 检测 Shizuku，1 = 授权 Shizuku，2 = 打开 5G 开关入口。
 * 右上角叉号关闭后保存标记，下次启动不再自动弹出；系统返回键仅暂缓并记住当前步骤。
 */
object OnboardingState {
    const val STEP_DETECT = 0
    const val STEP_AUTH = 1
    const val STEP_DIAL = 2
    const val TOTAL = 3

    fun title(step: Int): String = when (step) {
        STEP_DETECT -> "检测 Shizuku"
        STEP_AUTH -> "授权 Shizuku"
        else -> "打开 5G 开关入口"
    }
}
