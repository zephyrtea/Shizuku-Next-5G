package com.ysy.fivegswitch

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "dualsim5g_prefs")

/** 本地配置持久化：所有开关 / 选项 / 历史均在重启后保留 */
object Prefs {
    const val TILE_LABEL_MAX = 12
    const val THEME_FOLLOW = 0
    const val THEME_LIGHT = 1
    const val THEME_DARK = 2

    /** 磁贴点击方式：按 App 配置 / 总开关 / 仅卡 1 / 仅卡 2 */
    const val TILE_MODE_CONFIG = 0
    const val TILE_MODE_MASTER = 1
    const val TILE_MODE_SLOT0 = 2
    const val TILE_MODE_SLOT1 = 3

    private val K_THEME = intPreferencesKey("theme")
    private val K_TILE_LABEL = stringPreferencesKey("tile_label")
    private val K_TILE_MODE = intPreferencesKey("tile_mode")
    private val K_FORCE_ALL = booleanPreferencesKey("force_all")
    private val K_ALIGN_MASK = booleanPreferencesKey("align_mask")
    private val K_GLOBAL_LOG = booleanPreferencesKey("global_log")
    private val K_HIDE_BG = booleanPreferencesKey("hide_background")
    private val K_TAB = intPreferencesKey("tab")
    private val K_LOG_LEVEL = intPreferencesKey("log_level")
    private val K_ONBOARD_DONE = booleanPreferencesKey("onboard_done")
    private val K_INJECT_FAIL = booleanPreferencesKey("inject_fail")
    private val K_INJECT_CODE = intPreferencesKey("inject_code")
    private val K_HISTORY = stringPreferencesKey("history")
    private val K_CFG_SLOT0 = booleanPreferencesKey("cfg_slot0")
    private val K_CFG_SLOT1 = booleanPreferencesKey("cfg_slot1")
    private val K_PK_REFRESHED = intPreferencesKey("pk_refreshed_version")

    /** 已执行过「重启 PowerKeeper 刷新省电策略名单」的 App 版本号（0 = 从未执行） */
    suspend fun pkRefreshedVersion(ctx: Context): Int = ctx.dataStore.data.map { it[K_PK_REFRESHED] ?: 0 }.first()
    suspend fun setPkRefreshedVersion(ctx: Context, v: Int) { ctx.dataStore.edit { it[K_PK_REFRESHED] = v } }

    fun theme(ctx: Context): Flow<Int> = ctx.dataStore.data.map { it[K_THEME] ?: THEME_FOLLOW }
    suspend fun setTheme(ctx: Context, v: Int) { ctx.dataStore.edit { it[K_THEME] = v } }

    fun tileLabel(ctx: Context): Flow<String> = ctx.dataStore.data.map { it[K_TILE_LABEL] ?: "" }
    suspend fun setTileLabel(ctx: Context, v: String) {
        val t = v.trim().take(TILE_LABEL_MAX)
        ctx.dataStore.edit { it[K_TILE_LABEL] = t }
    }

    /** 磁贴点击方式（0 按 App 配置 / 1 总开关 / 2 仅卡 1 / 3 仅卡 2） */
    fun tileMode(ctx: Context): Flow<Int> = ctx.dataStore.data.map {
        (it[K_TILE_MODE] ?: TILE_MODE_CONFIG).coerceIn(TILE_MODE_CONFIG, TILE_MODE_SLOT1)
    }
    suspend fun setTileMode(ctx: Context, v: Int) {
        ctx.dataStore.edit { it[K_TILE_MODE] = v.coerceIn(TILE_MODE_CONFIG, TILE_MODE_SLOT1) }
    }

    fun forceAll(ctx: Context): Flow<Boolean> = ctx.dataStore.data.map { it[K_FORCE_ALL] ?: false }
    suspend fun setForceAll(ctx: Context, v: Boolean) { ctx.dataStore.edit { it[K_FORCE_ALL] = v } }

    // 同时对齐 AOSP 位图：默认开启；写入源头键后同步写底层位图保证立刻生效
    fun alignMask(ctx: Context): Flow<Boolean> = ctx.dataStore.data.map { it[K_ALIGN_MASK] ?: true }
    fun alignMaskSync(ctx: Context): Boolean = com.ysy.fivegswitch.fiveg.MiuiSettings.alignMaskSync(ctx)
    suspend fun setAlignMask(ctx: Context, v: Boolean) {
        ctx.dataStore.edit { it[K_ALIGN_MASK] = v }
        com.ysy.fivegswitch.fiveg.MiuiSettings.setAlignMaskSync(ctx, v)
    }

    // 默认关闭：不记录新的运行日志
    fun globalLog(ctx: Context): Flow<Boolean> = ctx.dataStore.data.map { it[K_GLOBAL_LOG] ?: false }
    suspend fun setGlobalLog(ctx: Context, v: Boolean) { ctx.dataStore.edit { it[K_GLOBAL_LOG] = v } }

    // 隐藏后台：默认开启，开启时不在最近任务列表中显示本应用
    fun hideBackground(ctx: Context): Flow<Boolean> = ctx.dataStore.data.map { it[K_HIDE_BG] ?: true }
    suspend fun setHideBackground(ctx: Context, v: Boolean) { ctx.dataStore.edit { it[K_HIDE_BG] = v } }

    fun tab(ctx: Context): Flow<Int> = ctx.dataStore.data.map { (it[K_TAB] ?: 0).coerceIn(0, 2) }
    suspend fun setTab(ctx: Context, v: Int) { ctx.dataStore.edit { it[K_TAB] = v.coerceIn(0, 2) } }

    fun logLevel(ctx: Context): Flow<Int> = ctx.dataStore.data.map { it[K_LOG_LEVEL] ?: 0 }
    suspend fun setLogLevel(ctx: Context, v: Int) { ctx.dataStore.edit { it[K_LOG_LEVEL] = v } }

    fun onboardDone(ctx: Context): Flow<Boolean> = ctx.dataStore.data.map { it[K_ONBOARD_DONE] ?: false }
    suspend fun setOnboardDone(ctx: Context, v: Boolean) { ctx.dataStore.edit { it[K_ONBOARD_DONE] = v } }


    // 仅 Debug 诊断用：模拟写入失败的一次性标记与错误码（界面读取并持久化）
    fun injectFail(ctx: Context): Flow<Boolean> = ctx.dataStore.data.map { it[K_INJECT_FAIL] ?: false }
    suspend fun setInjectFail(ctx: Context, v: Boolean) { ctx.dataStore.edit { it[K_INJECT_FAIL] = v } }

    fun injectCode(ctx: Context): Flow<Int> = ctx.dataStore.data.map { it[K_INJECT_CODE] ?: 255 }
    suspend fun setInjectCode(ctx: Context, v: Int) { ctx.dataStore.edit { it[K_INJECT_CODE] = v } }

    fun historyRaw(ctx: Context): Flow<String> = ctx.dataStore.data.map { it[K_HISTORY] ?: "" }
    suspend fun setHistoryRaw(ctx: Context, v: String) { ctx.dataStore.edit { it[K_HISTORY] = v } }

    /**
     * App 内保存的双卡 5G 开关配置（磁贴「按 App 配置」模式使用）：
     * 默认双开；App 每次读到真实状态（面板刷新 / 写入成功）后更新为实际状态。
     */
    fun slotConfig(ctx: Context): Flow<List<Boolean>> =
        ctx.dataStore.data.map { listOf(it[K_CFG_SLOT0] ?: true, it[K_CFG_SLOT1] ?: true) }

    suspend fun setSlotConfig(ctx: Context, slot: Int, on: Boolean) {
        ctx.dataStore.edit { it[if (slot == 0) K_CFG_SLOT0 else K_CFG_SLOT1] = on }
    }

    /**
     * 一键恢复默认设置：仅重置用户选项（外观 / 磁贴名与点击方式 / 写入层 / 对齐位图 / 全局日志 / 隐藏后台 / 日志筛选级别）；
     * 运行日志、切换历史、引导完成标记与磁贴「按配置」记录不受影响。
     */
    suspend fun resetAll(ctx: Context) {
        ctx.dataStore.edit {
            it.remove(K_THEME)
            it.remove(K_TILE_LABEL)
            it.remove(K_TILE_MODE)
            it.remove(K_FORCE_ALL)
            it.remove(K_ALIGN_MASK)
            it.remove(K_GLOBAL_LOG)
            it.remove(K_HIDE_BG)
            it.remove(K_LOG_LEVEL)
        }
        try { com.ysy.fivegswitch.fiveg.MiuiSettings.setAlignMaskSync(ctx, true) } catch (_: Throwable) {}
    }
}
