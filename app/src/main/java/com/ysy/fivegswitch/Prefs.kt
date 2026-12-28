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
    private val K_CFG_VER = intPreferencesKey("cfg_ver")
    /** 「按配置」配置格式版本：1 = 配置只由 App 内显式切换更新，磁贴 / 被动刷新不再回写 */
    private const val CFG_SCHEMA_VER = 1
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
     * App 内保存的双卡 5G 开关配置（磁贴「按配置」模式使用）：
     * 仅由 App 内显式切换（开关页总开关 / 单卡开关成功）写入，代表「用户希望哪张卡开着」；
     * 磁贴点击与被动刷新都不回写（否则磁贴关闭单卡后会把配置冲成全关，再点开时误开另一张卡）。
     * 首次 / 旧版本升级后由 [migrateSlotConfig] 以实际状态初始化一次。
     */
    fun slotConfig(ctx: Context): Flow<List<Boolean>> =
        ctx.dataStore.data.map { listOf(it[K_CFG_SLOT0] ?: true, it[K_CFG_SLOT1] ?: true) }

    suspend fun setSlotConfig(ctx: Context, slot: Int, on: Boolean) {
        ctx.dataStore.edit { it[if (slot == 0) K_CFG_SLOT0 else K_CFG_SLOT1] = on }
    }

    /**
     * 初始化 / 迁移「按配置」配置：
     * - 未迁移（cfg_ver < 1）：用首次读到的真实双卡状态覆盖（旧版本每次刷新都会回写实际状态，
     *   这里一次性重置为实际状态，修复被旧逻辑冲坏的配置）；
     * - 已迁移：只补齐尚未记录的卡，绝不覆盖用户已有配置。
     */
    suspend fun migrateSlotConfig(ctx: Context, actual0: Boolean?, actual1: Boolean?) {
        ctx.dataStore.edit { p ->
            val ver = p[K_CFG_VER] ?: 0
            if (ver < CFG_SCHEMA_VER) {
                if (actual0 != null) p[K_CFG_SLOT0] = actual0 else p.remove(K_CFG_SLOT0)
                if (actual1 != null) p[K_CFG_SLOT1] = actual1 else p.remove(K_CFG_SLOT1)
                if (actual0 != null || actual1 != null) p[K_CFG_VER] = CFG_SCHEMA_VER
            } else {
                if (p[K_CFG_SLOT0] == null && actual0 != null) p[K_CFG_SLOT0] = actual0
                if (p[K_CFG_SLOT1] == null && actual1 != null) p[K_CFG_SLOT1] = actual1
            }
        }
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
