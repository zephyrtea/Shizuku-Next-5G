package com.ysy.fivegswitch.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import java.io.File

/**
 * 应用对外文件存储的唯一约定：
 *  - 所有导出文件（运行日志、诊断报告、崩溃日志）与更新安装包统一写入
 *    /storage/emulated/0/Download/双卡5G开关/ 下的本应用专属子目录；
 *  - 不再向 Download 根目录写零散文件，也不再把更新包放到应用缓存目录。
 * 本对象只负责 MediaStore 的写入/清理与旧缓存目录清理，不接触应用私有配置数据。
 */
object AppStorage {
    /** 应用专属子目录名（与文件前缀保持一致） */
    const val DOWNLOAD_SUBDIR = "双卡5G开关"
    /** MediaStore 使用的相对路径（必须以 / 结尾），对应 /storage/emulated/0/Download/双卡5G开关/ */
    const val DOWNLOAD_RELATIVE_PATH = "Download/$DOWNLOAD_SUBDIR/"

    private const val PREFS = "app_storage"
    private const val KEY_PENDING_URI = "pending_update_uri"
    /** 旧版本更新包缓存目录（cache/update），仅用于升级后清理遗留文件 */
    private const val LEGACY_UPDATE_CACHE = "update"

    /**
     * 在本应用专属目录插入一条 MediaStore Downloads 记录。
     * @param pending 为 true 时以 IS_PENDING=1 写入：文件对其他应用与文件管理器不可见，完成后置 0；
     *                未完成即被取消 / 失败时整条记录会被删除，不会留下残缺文件。
     */
    fun insertDownload(
        ctx: Context,
        displayName: String,
        mimeType: String,
        pending: Boolean
    ): Uri? = try {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, DOWNLOAD_RELATIVE_PATH)
            if (pending) put(MediaStore.Downloads.IS_PENDING, 1)
        }
        ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
    } catch (_: Throwable) {
        null
    }

    /** 删除一条 MediaStore 记录（同时移除对应文件）；失败忽略 */
    fun deleteUri(ctx: Context, uri: Uri?) {
        if (uri == null) return
        try { ctx.contentResolver.delete(uri, null, null) } catch (_: Throwable) {}
    }

    /** 记录/清除尚未完成的更新包记录，供下次启动兜底清理 */
    fun rememberPending(ctx: Context, uri: Uri) {
        try {
            ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putString(KEY_PENDING_URI, uri.toString()).commit()
        } catch (_: Throwable) {}
    }

    fun clearPending(ctx: Context) {
        try {
            ctx.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().remove(KEY_PENDING_URI).commit()
        } catch (_: Throwable) {}
    }

    /** 删除所有处于 IS_PENDING=1 的未完成记录（进程被杀等极端情况兜底） */
    fun cleanupPendingUpdateApks(ctx: Context) {
        val app = ctx.applicationContext
        val resolver = app.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        // 1) 上次记录的未完成记录
        try {
            val saved = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_PENDING_URI, null)
            if (!saved.isNullOrBlank()) {
                try { resolver.delete(Uri.parse(saved), null, null) } catch (_: Throwable) {}
                clearPending(app)
            }
        } catch (_: Throwable) {}
        // 2) 本应用目录下所有仍为 pending 的记录（仅本应用可见自己的 pending 记录）
        try {
            val selection = "${MediaStore.Downloads.RELATIVE_PATH} LIKE ? AND ${MediaStore.Downloads.IS_PENDING} = 1"
            val args = arrayOf("$DOWNLOAD_RELATIVE_PATH%")
            val ids = mutableListOf<Long>()
            resolver.query(collection, arrayOf(MediaStore.Downloads._ID), selection, args, null)?.use { c ->
                val idx = c.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                while (c.moveToNext()) ids.add(c.getLong(idx))
            }
            ids.forEach { id ->
                try { resolver.delete(ContentUris.withAppendedId(collection, id), null, null) } catch (_: Throwable) {}
            }
        } catch (_: Throwable) {}
    }

    /** 清理本应用目录下旧的更新安装包（仅 .apk），避免多次更新累积占用空间 */
    fun clearUpdateApks(ctx: Context) {
        try {
            val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val selection = "${MediaStore.Downloads.RELATIVE_PATH} LIKE ? AND ${MediaStore.Downloads.DISPLAY_NAME} LIKE ?"
            val args = arrayOf("$DOWNLOAD_RELATIVE_PATH%", "%.apk")
            val ids = mutableListOf<Long>()
            ctx.contentResolver.query(collection, arrayOf(MediaStore.Downloads._ID), selection, args, null)?.use { c ->
                val idx = c.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                while (c.moveToNext()) ids.add(c.getLong(idx))
            }
            ids.forEach { id ->
                try { ctx.contentResolver.delete(ContentUris.withAppendedId(collection, id), null, null) } catch (_: Throwable) {}
            }
        } catch (_: Throwable) {}
    }

    /** 清理旧版本留在应用缓存目录的更新半成品（cache/update） */
    fun cleanupLegacyCache(ctx: Context) {
        try {
            val dir = File(ctx.cacheDir, LEGACY_UPDATE_CACHE)
            if (dir.exists()) dir.deleteRecursively()
        } catch (_: Throwable) {}
    }

    /** 启动时统一清理：旧缓存目录 + 未完成下载记录 */
    fun cleanupOnAppStart(ctx: Context) {
        cleanupLegacyCache(ctx)
        cleanupPendingUpdateApks(ctx)
    }
}
