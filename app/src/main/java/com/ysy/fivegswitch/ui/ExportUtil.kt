package com.ysy.fivegswitch.ui

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 文件导出：统一写入 /storage/emulated/0/Download，命名固定前缀 + 时间戳，并自动裁剪旧导出 */
fun fileStamp(): String = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())

fun dateStamp(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

fun copyText(ctx: Context, text: String) {
    try {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
        cm?.setPrimaryClip(android.content.ClipData.newPlainText("双卡5G开关", text))
    } catch (_: Throwable) {}
}

/**
 * 导出文本到 Download 目录。
 * @return 实际文件名；失败返回 null
 */
fun exportText(ctx: Context, prefix: String, text: String, maxFiles: Int = 5): String? {
    val fileName = "$prefix-${fileStamp()}.txt"
    return try {
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, fileName)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/")
        }
        val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return null
        ctx.contentResolver.openOutputStream(uri)?.use { os -> os.write(text.toByteArray(Charsets.UTF_8)) }
        try { pruneOldExports(ctx, prefix, maxFiles) } catch (_: Throwable) {}
        fileName
    } catch (_: Throwable) {
        null
    }
}

/** 自动裁剪：同一前缀的导出文件只保留最近 maxFiles 份，避免长期占用存储 */
private fun pruneOldExports(ctx: Context, prefix: String, maxFiles: Int) {
    if (maxFiles <= 0) return
    val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
    val projection = arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.DISPLAY_NAME, MediaStore.Downloads.DATE_ADDED)
    val selection = "${MediaStore.Downloads.DISPLAY_NAME} LIKE ? AND ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?"
    val args = arrayOf("$prefix-%", "%${Environment.DIRECTORY_DOWNLOADS}%")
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
