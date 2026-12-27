package com.ysy.fivegswitch.fiveg

import android.content.Context
import com.ysy.fivegswitch.core.Backend

/** 双卡遍历与状态聚合 —— 沿用 zip 权威实现 fiveg/BothSlots.java 的语义 */
object BothSlots {
    val SLOTS = intArrayOf(0, 1)

    data class State(val s0: FiveG.Snapshot?, val s1: FiveG.Snapshot?) {
        fun slotState(slot: Int): Int = when (slot) {
            0 -> s0?.state ?: -1
            1 -> s1?.state ?: -1
            else -> -1
        }
        fun readable(): Boolean = slotState(0) >= 0 || slotState(1) >= 0
        fun line(): String = "卡 1 ${FiveG.txt(slotState(0))} / 卡 2 ${FiveG.txt(slotState(1))}"
    }

    fun read(context: Context, backend: Backend?): State {
        val s0 = try { FiveG.snapshot(context, backend, 0) } catch (_: Throwable) { null }
        val s1 = try { FiveG.snapshot(context, backend, 1) } catch (_: Throwable) { null }
        return State(s0, s1)
    }

    fun slotName(slot: Int): String = when (slot) {
        0 -> "卡 1"
        1 -> "卡 2"
        else -> "slot $slot"
    }

    /**
     * 一致性核对（不误报）：
     * - 无可用卡：无法核对；状态或位图读不到：无法核对（不再当作「一致」或「需核对」）；
     * - 关闭「同时对齐 AOSP 位图」时只写源头键，不比较位图；
     * - 开启对齐时逐张比较「最终判定 state」与「位图 maskState」，列出不一致的具体卡。
     */
    fun consistency(st: State, alignMask: Boolean): String {
        val valid = listOfNotNull(st.s0, st.s1).filter { it.targetValid }
        if (valid.isEmpty()) return "无可用卡，无法核对"
        val readable = valid.filter { it.maskState >= 0 && it.state >= 0 }
        if (readable.isEmpty()) return "状态或位图读不到，无法核对"
        if (!alignMask) return "仅按源头键写入，不比较位图"
        val bad = readable.filter { it.maskState != it.state }
        return if (bad.isEmpty()) "一致"
        else "需核对：" + bad.joinToString("；") { "卡 ${it.slot + 1} 状态 ${FiveG.txt(it.state)} / 位图 ${FiveG.txt(it.maskState)}" }
    }
}
