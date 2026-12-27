package com.ysy.fivegswitch.ui

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import com.ysy.fivegswitch.data.AppStorage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 文件导出：统一写入 /storage/emulated/0/Download/双卡5G开关/（应用专属子目录），
 * 命名固定前缀 + 时间戳，并自动裁剪该前缀的旧导出，不在 Download 根目录散落文件。
 */
fun fileStamp(): String = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())

fun dateStamp(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

fun copyText(ctx: Context, text: String) {
    try {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        cm?.setPrimaryClip(android.content.ClipData.newPlainText("双卡5G开关", text))
    } catch (_: Throwable) {}
}

/**
 * 导出文本到 Download/双卡5G开关/ 目录。
 * @return 实际文件名；失败返回 null（失败时不会留下空文件或残缺文件）
 */
fun exportText(ctx: Context, prefix: String, text: String, maxFiles: Int = 5): String? {
    val fileName = "$prefix-${fileStamp()}.txt"
    val uri = AppStorage.insertDownload(ctx, fileName, "text/plain", pending = false) ?: return null
    return try {
        val os = ctx.contentResolver.openOutputStream(uri) ?: run {
            AppStorage.deleteUri(ctx, uri)
            return null
        }
        os.use { it.write(text.toByteArray(Charsets.UTF_8)) }
        try { pruneOldExports(ctx, prefix, maxFiles) } catch (_: Throwable) {}
        fileName
    } catch (_: Throwable) {
        AppStorage.deleteUri(ctx, uri)
        null
    }
}

/** 自动裁剪：本应用专属目录下同一前缀的导出文件只保留最近 maxFiles 份，避免长期占用存储 */
private fun pruneOldExports(ctx: Context, prefix: String, maxFiles: Int) {
    if (maxFiles <= 0) return
    val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
    val projection = arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME, MediaStore.Downloads.DATE_ADDED)
    val selection = "${MediaStore.Downloads.DISPLAY_NAME} LIKE ? AND ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?"
    val args = arrayOf("$prefix-%", "${AppStorage.DOWNLOAD_RELATIVE_PATH}%")
    val rows = mutableListOf<Triple<Long, String, Long>>()
    ctx.contentResolver.query(collection, projection, selection, args, "${MediaStore.Downloads.DATE_ADDED} DESC")?.use { c ->
        val idIdx = c.getColumnIndexOrThrow(MediaStore.Downloads._ID)
        val nameIdx = c.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
        val dateIdx = c.getColumnIndexOrThrow(MediaStore.Downloads.DATE_ADDED)
        while (c.moveToNext()) {
            val name = c.getString(nameIdx) ?: continue
            if (!name.startsWith(prefix)) continue
            rows.add(Triple(c.getLong(idIdx), name, c.getLong(dateIdx)))
        }
    }
    rows.sortByDescending { it.third }
    rows.drop(maxFiles).forEach { (id, _, _) ->
        try {
            val uri = ContentUris.withAppendedId(collection, id)
            ctx.contentResolver.delete(uri, null, null)
        } catch (_: Throwable) {}
    }
}
