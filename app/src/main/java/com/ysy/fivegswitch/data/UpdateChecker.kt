package com.ysy.fivegswitch.data

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/**
 * 检查更新：读取本项目 GitHub Release 最新 tag 并与本地版本比较。
 * 仅在用户主动点击「检查更新」时发起一次 HTTPS 请求，不联网轮询、不上传任何本机数据。
 * 发现新版本后由应用内底部弹窗展示更新日志，用户确认后直接下载 Release 中的 APK 并调起系统安装器；
 * 问题反馈仍通过系统浏览器打开 GitHub Issues，应用本身不内嵌 WebView。
 */
object UpdateChecker {
    const val REPO = "zephyrtea/Shizuku-Next-5G"
    const val RELEASES_PAGE = "https://github.com/$REPO/releases"
    const val ISSUES_NEW_PAGE = "https://github.com/$REPO/issues/new"
    private const val LATEST_RELEASE_API = "https://api.github.com/repos/$REPO/releases/latest"
    private const val CONNECT_TIMEOUT_MS = 8000
    private const val READ_TIMEOUT_MS = 8000

    sealed class Result {
        /**
         * 远端版本比本地新。
         * notes / publishedDate / apkUrl / apkName / apkSize 供更新日志与内置下载弹窗使用；
         * 若 Release 未上传 APK 附件，apkUrl 为空字符串。
         */
        data class Newer(
            val latestVersion: String,
            val currentVersion: String,
            val releaseUrl: String,
            val notes: String = "",
            val publishedDate: String = "",
            val apkUrl: String = "",
            val apkName: String = "",
            val apkSize: Long = 0L
        ) : Result()
        /** 已是最新版本（远端不高于本地） */
        data class Latest(val currentVersion: String) : Result()
        /** 网络异常（无法解析域名 / 连接超时 / 读写失败） */
        data class NetworkError(val reason: String) : Result()
        /** GitHub 返回非 200 状态码 */
        data class HttpError(val code: Int) : Result()
        /** 返回内容无法解析出版本号 */
        data class ParseError(val detail: String) : Result()
    }

    /** 去掉前缀 v / V、预发布后缀等，仅保留主版本数字串（如 v1.6.9 -> 1.6.9） */
    fun normalizeVersion(raw: String?): String =
        raw.orEmpty().trim().removePrefix("v").removePrefix("V").substringBefore('-').substringBefore('+').trim()

    /**
     * 按点分数字段比较版本：a > b 返回正数，相等返回 0，小于返回负数。
     * 缺失字段按 0 处理，非数字段按 0 处理（例如 "1.7" 与 "1.7.0" 视为相等）。
     */
    fun compareVersions(a: String, b: String): Int {
        val pa = normalizeVersion(a).split('.').map { it.toIntOrNull() ?: 0 }
        val pb = normalizeVersion(b).split('.').map { it.toIntOrNull() ?: 0 }
        val n = maxOf(pa.size, pb.size)
        for (i in 0 until n) {
            val x = pa.getOrElse(i) { 0 }
            val y = pb.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    /** 检查结果内存缓存时长：10 分钟内重复点击直接复用，避免频繁触发 GitHub 未认证接口限流（60 次/小时/IP） */
    private const val CACHE_TTL_MS = 10 * 60 * 1000L
    private val cacheLock = Any()
    private var cacheAt = 0L
    private var cacheVersion = ""
    private var cacheResult: Result? = null

    /**
     * 同步请求 GitHub 最新 Release（带 10 分钟内存缓存）；调用方须放在 IO 线程（见 PanelViewModel / SettingsTab）。
     * @param force 为 true 时忽略缓存强制重新请求
     */
    fun checkLatest(currentVersion: String, force: Boolean = false): Result {
        val current = normalizeVersion(currentVersion)
        if (!force) {
            synchronized(cacheLock) {
                val cached = cacheResult
                if (cached != null && cacheVersion == current &&
                    android.os.SystemClock.elapsedRealtime() - cacheAt < CACHE_TTL_MS
                ) {
                    return cached
                }
            }
        }
        val result = fetchLatest(current)
        // 仅缓存确定结果（有新版 / 已是最新）；网络与限流错误不缓存，便于用户稍后重试
        if (result is Result.Newer || result is Result.Latest) {
            synchronized(cacheLock) {
                cacheResult = result
                cacheVersion = current
                cacheAt = android.os.SystemClock.elapsedRealtime()
            }
        }
        return result
    }

    private fun fetchLatest(current: String): Result {
        val conn: HttpURLConnection = try {
            (URL(LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Shizuku-Next-5G/$current")
            }
        } catch (e: IOException) {
            return Result.NetworkError(friendlyNetworkReason(e))
        } catch (e: Throwable) {
            return Result.NetworkError("网络不可用")
        }
        try {
            val code = conn.responseCode
            if (code != 200) return Result.HttpError(code)
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = try {
                JSONObject(text)
            } catch (e: Throwable) {
                return Result.ParseError("响应不是有效 JSON")
            }
            val tag = json.optString("tag_name").ifBlank { json.optString("name") }
            val latest = normalizeVersion(tag)
            if (latest.isEmpty() || latest.split('.').none { it.toIntOrNull() != null }) {
                return Result.ParseError("缺少版本号")
            }
            val htmlUrl = json.optString("html_url").takeIf { it.startsWith("https://github.com/") } ?: RELEASES_PAGE
            return if (compareVersions(latest, current) > 0) {
                val notes = json.optString("body").trim()
                // published_at 形如 2026-12-27T08:00:00Z，仅取日期部分展示
                val publishedDate = json.optString("published_at").take(10)
                val apk = pickApkAsset(json.optJSONArray("assets"))
                Result.Newer(
                    latestVersion = latest,
                    currentVersion = current,
                    releaseUrl = htmlUrl,
                    notes = notes,
                    publishedDate = publishedDate,
                    apkUrl = apk?.first.orEmpty(),
                    apkName = apk?.second.orEmpty(),
                    apkSize = apk?.third ?: 0L
                )
            } else {
                Result.Latest(current)
            }
        } catch (e: IOException) {
            return Result.NetworkError(friendlyNetworkReason(e))
        } catch (e: Throwable) {
            return Result.NetworkError("网络异常")
        } finally {
            try { conn.disconnect() } catch (_: Throwable) {}
        }
    }

    private fun friendlyNetworkReason(e: Throwable): String = when (e) {
        is SocketTimeoutException -> "连接超时，请检查网络后重试"
        is UnknownHostException -> "无法连接网络，请检查网络设置后重试"
        else -> "网络异常，请稍后重试"
    }

    /**
     * 从 Release 的 assets 中挑选安装包：优先名称含 release 的 .apk，其次任意 .apk。
     * 下载地址优先使用 GitHub API 的资产端点（api.github.com/.../releases/assets/{id} + Accept: application/octet-stream，
     * 会 302 到附件 CDN，不经过 github.com 网页下载页）；缺少 id 时回退 browser_download_url。
     * 返回 (downloadUrl, name, size)；没有可用附件时返回 null。
     */
    private fun pickApkAsset(assets: org.json.JSONArray?): Triple<String, String, Long>? {
        if (assets == null) return null
        var fallback: Triple<String, String, Long>? = null
        for (i in 0 until assets.length()) {
            val a = assets.optJSONObject(i) ?: continue
            val name = a.optString("name")
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            val id = a.optLong("id", 0L)
            val browserUrl = a.optString("browser_download_url")
            val url = if (id > 0L) {
                "https://api.github.com/repos/$REPO/releases/assets/$id"
            } else if (browserUrl.startsWith("https://")) {
                browserUrl
            } else {
                continue
            }
            val item = Triple(url, name, a.optLong("size", 0L))
            if (name.contains("release", ignoreCase = true)) return item
            if (fallback == null) fallback = item
        }
        return fallback
    }

    /** GitHub Issue 新建页（带预填标题与正文） */
    fun newIssueUrl(title: String, body: String): String {
        val t = urlEncode(title)
        val b = urlEncode(body)
        return "$ISSUES_NEW_PAGE?title=$t&body=$b"
    }

    /** URL 查询参数编码：空格编码为 %20（兼容 GitHub 对 + 的处理差异） */
    private fun urlEncode(s: String): String =
        java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20")
}
