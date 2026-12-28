package com.ysy.fivegswitch.ui

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import com.ysy.fivegswitch.data.AppStorage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 文件导出：统一写入 /storage/emulated/0/Download/双卡5G开关/（应用专属子目录），
 * 命名固定前缀 + 时间戳，并自动裁剪该前缀的旧导出，不在 Download 根目录散落文件。
 * 时间格式化器按线程复用（避免每次调用新建 SimpleDateFormat）。
 */
private val FILE_STAMP_FMT = ThreadLocal.withInitial { SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US) }
private val DATE_STAMP_FMT = ThreadLocal.withInitial { SimpleDateFormat("yyyy-MM-dd", Locale.US) }

fun fileStamp(): String = FILE_STAMP_FMT.get()!!.format(Date())

fun dateStamp(): String = DATE_STAMP_FMT.get()!!.format(Date())

/** 通过系统浏览器打开外部链接；失败返回 false（不抛异常） */
fun openInBrowser(ctx: Context, url: String): Boolean = try {
    ctx.startActivity(
        Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
    true
} catch (_: Throwable) {
    false
}

/** 打开系统「应用详情」页；失败返回 false */
fun openAppDetailsPage(ctx: Context): Boolean = try {
    ctx.startActivity(
        Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
    true
} catch (_: Throwable) {
    false
}

/** 是否小米系（MIUI / HyperOS）：按厂商与品牌判断，用于电池优化页的小米专属跳转 */
private fun isMiui(): Boolean {
    val m = android.os.Build.MANUFACTURER ?: ""
    val b = android.os.Build.BRAND ?: ""
    return m.equals("Xiaomi", ignoreCase = true) || m.equals("Redmi", ignoreCase = true) || m.equals("POCO", ignoreCase = true) ||
        b.equals("Xiaomi", ignoreCase = true) || b.equals("Redmi", ignoreCase = true) || b.equals("POCO", ignoreCase = true)
}

/**
 * 小米系回退（显式 powerkeeper 页全部不可用时）：走系统标准「请求忽略电池优化」Intent
 * （`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` + `package:` URI），由系统按版本自行路由：
 *   · HyperOS 4（Android 17）：`com.miui.securitycenter/.powercenter.legacypowerrank.PowerDetailActivity`
 *     即「电量详情」页（应用耗电 + 省电策略：无限制 / 智能限制 / 10 分钟关闭 / 禁止后台运行）
 *   · MIUI 14：`com.miui.powerkeeper/.ui.HiddenAppsConfigActivity`（需显式组件带包名 extra 才有数据，故不优先）
 * 清单已声明 `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 权限，可直接拉起。
 */
private fun openRequestIgnoreBattery(ctx: Context): Boolean = try {
    ctx.startActivity(
        Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            .setData(Uri.fromParts("package", ctx.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
    true
} catch (_: Throwable) {
    false
}

/**
 * 小米系：显式启动 powerkeeper 的「电量详情 / 省电策略」页（应用名、耗电比例指向本应用）。
 * 逐级尝试多个候选 Activity；任一步失败则继续下一步，全部失败返回 false 由调用方走原有逻辑。
 */
private fun openMiuiPowerDetail(ctx: Context): Boolean {
    if (!isMiui()) return false
    val pkg = ctx.packageName
    val label = runCatching {
        ctx.applicationInfo.loadLabel(ctx.packageManager).toString()
    }.getOrDefault(pkg)
    val comps = listOf(
        "com.miui.powerkeeper.ui.AppDetailActivity",
        "com.miui.powerkeeper.ui.HiddenAppsConfigActivity",
        "com.miui.powerkeeper.ui.HiddenAppsContainerManagementActivity"
    )
    for (cls in comps) {
        val ok = runCatching {
            ctx.startActivity(Intent().apply {
                setClassName("com.miui.powerkeeper", cls)
                putExtra("extra_pkg_name", pkg)
                putExtra("extra_pkgname", pkg)
                putExtra("package_name", pkg)
                putExtra("packageName", pkg)
                putExtra("package_label", label)
                putExtra("pkgName", pkg)
                putExtra("title", label)
                putExtra("drainType", "APP")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        }.isSuccess
        if (ok) return true
    }
    return false
}

/**
 * 小米系（HyperOS 4 / Android 17 起 powerkeeper 已无 UI 页面）：回退到系统设置的本应用
 * 「应用的电池使用情况（电量详情）」页（VIEW_ADVANCED_POWER_USAGE_DETAIL + package URI）。
 */
private fun openAdvancedPowerUsageDetail(ctx: Context): Boolean = try {
    ctx.startActivity(
        Intent("android.settings.VIEW_ADVANCED_POWER_USAGE_DETAIL")
            .setData(Uri.fromParts("package", ctx.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )
    true
} catch (_: Throwable) {
    false
}

/** 打开系统「电池优化」页：小米系直达应用电量详情 / 省电策略页，其余品牌保持原系统电池优化列表；失败返回 false */
fun openBatteryOptimizationPage(ctx: Context): Boolean {
    if (isMiui()) {
        // 显式 powerkeeper 页优先（MIUI 14 的 HiddenAppsConfigActivity 需要显式组件 + 包名 extra）；
        // 全部不可用时（HyperOS 4 起）再走系统标准「请求忽略电池优化」Intent，由系统路由到
        // 安全中心「电量详情」页（legacypowerrank.PowerDetailActivity）。
        if (openMiuiPowerDetail(ctx)) return true
        if (openRequestIgnoreBattery(ctx)) return true
        if (openAdvancedPowerUsageDetail(ctx)) return true
    }
    return try {
        ctx.startActivity(
            Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    } catch (_: Throwable) {
        false
    }
}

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
