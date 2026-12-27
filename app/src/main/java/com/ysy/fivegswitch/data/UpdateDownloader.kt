package com.ysy.fivegswitch.data

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException

/**
 * 更新安装包下载器：从 GitHub API 的 Release asset 端点（Accept: application/octet-stream，302 到附件 CDN）
 * 下载 APK 到应用私有缓存目录。仅在用户于「更新日志」底部弹窗点击「下载并安装」后调用一次；
 * 支持协程取消（取消即断开连接并删除半成品）。
 */
object UpdateDownloader {
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val BUFFER_SIZE = 64 * 1024

    /** 下载失败，reason 为可直接展示给用户的中文原因 */
    class DownloadException(val reason: String) : IOException(reason)

    /**
     * 阻塞式下载（调用方放在 Dispatchers.IO 的协程内）。
     * @param dest 最终文件路径；下载过程中写入 dest.name + ".part"，完成后改名
     * @param expectedSize Release API 返回的 asset 字节数（0 表示未知）
     * @param onProgress 下载进度回调（已下载字节、总字节；总字节未知时为 -1）
     */
    suspend fun download(
        url: String,
        dest: File,
        expectedSize: Long = 0L,
        onConnection: (HttpURLConnection?) -> Unit = {},
        onProgress: suspend (downloaded: Long, total: Long) -> Unit
    ) {
        dest.parentFile?.mkdirs()
        val part = File(dest.parentFile, dest.name + ".part")
        part.delete()
        var conn: HttpURLConnection? = null
        try {
            val c = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                setRequestProperty("Accept", "application/octet-stream")
                setRequestProperty("User-Agent", "Shizuku-Next-5G-Update")
            }
            conn = c
            onConnection(c)
            val code = c.responseCode
            if (code != 200 && code != 206) throw DownloadException("服务器返回 HTTP $code")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: expectedSize.takeIf { it > 0 } ?: -1L
            var downloaded = 0L
            var lastNotifyAt = 0L
            c.inputStream.use { input ->
                part.outputStream().use { output ->
                    val buf = ByteArray(BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        downloaded += n
                        val now = System.currentTimeMillis()
                        val finished = total > 0 && downloaded >= total
                        if (now - lastNotifyAt >= 80 || finished) {
                            lastNotifyAt = now
                            onProgress(downloaded, total)
                        }
                    }
                    output.flush()
                }
            }
            if (downloaded <= 0L) throw DownloadException("下载内容为空")
            if (total > 0 && downloaded != total) throw DownloadException("下载不完整，请稍后重试")
            onProgress(downloaded, if (total > 0) total else downloaded)
            if (dest.exists()) dest.delete()
            if (!part.renameTo(dest)) {
                part.copyTo(dest, overwrite = true)
                part.delete()
            }
        } catch (e: DownloadException) {
            part.delete()
            throw e
        } catch (e: SocketTimeoutException) {
            part.delete()
            throw DownloadException("连接超时，请检查网络后重试")
        } catch (e: UnknownHostException) {
            part.delete()
            throw DownloadException("无法连接网络，请检查网络设置后重试")
        } catch (e: IOException) {
            part.delete()
            throw DownloadException("网络异常，请稍后重试")
        } catch (e: Throwable) {
            // 含协程取消（CancellationException）：清理半成品后继续向上抛
            part.delete()
            throw e
        } finally {
            try { conn?.disconnect() } catch (_: Throwable) {}
            try { onConnection(null) } catch (_: Throwable) {}
        }
    }
}
