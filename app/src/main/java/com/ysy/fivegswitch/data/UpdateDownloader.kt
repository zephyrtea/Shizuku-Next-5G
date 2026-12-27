package com.ysy.fivegswitch.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipInputStream

/**
 * 更新安装包下载器：
 *  - 直接写入 /storage/emulated/0/Download/双卡5G开关/ 下的本应用专属子目录（MediaStore Downloads，
 *    下载中 IS_PENDING=1，完成后置 0；不向应用缓存或其他目录写零散文件）；
 *  - 每次都是全新完整下载，不发送 Range、不接受 206，不启用断点续传；
 *  - 取消 / 失败 / 退出时立即删除未完成的 MediaStore 记录与文件，完成后校验 APK 确为本应用安装包；
 *  - 支持协程取消（取消即断开连接并清理半成品）。
 */
object UpdateDownloader {
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val BUFFER_SIZE = 64 * 1024
    private const val APK_MIME = "application/vnd.android.package-archive"

    /** 下载失败，reason 为可直接展示给用户的中文原因 */
    class DownloadException(val reason: String) : IOException(reason)

    /** 下载完成但内容不是本应用的有效 APK */
    class InvalidApkException : IOException("invalid apk")

    /**
     * 阻塞式下载（调用方放在 Dispatchers.IO 的协程内）。
     * @param destName 保存到 Download/双卡5G开关/ 下的文件名（.apk）
     * @param expectedSize Release API 返回的 asset 字节数（0 表示未知）
     * @param onProgress 下载进度回调（已下载字节、总字节；总字节未知时为 -1）
     * @return 已完成的 MediaStore content:// URI（IS_PENDING 已置 0），可直接交给系统安装器
     */
    suspend fun download(
        ctx: Context,
        url: String,
        destName: String,
        expectedSize: Long = 0L,
        onConnection: (HttpURLConnection?) -> Unit = {},
        onProgress: suspend (downloaded: Long, total: Long) -> Unit
    ): Uri {
        val app = ctx.applicationContext
        val resolver = app.contentResolver
        // 清掉本应用目录下历史更新包，避免旧安装包与新安装包并存占用空间
        AppStorage.clearUpdateApks(app)
        val uri = AppStorage.insertDownload(app, destName, APK_MIME, pending = true)
            ?: throw DownloadException("无法创建下载文件，请检查存储空间")
        AppStorage.rememberPending(app, uri)
        var completed = false
        var conn: HttpURLConnection? = null
        try {
            val c = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = true
                // 明确不启用断点续传：不设置 Range，也不接受 206 Partial Content
                setRequestProperty("Accept", "application/octet-stream")
                setRequestProperty("User-Agent", "Shizuku-Next-5G-Update")
            }
            conn = c
            onConnection(c)
            val code = c.responseCode
            if (code != 200) throw DownloadException("服务器返回 HTTP $code")
            val total = c.contentLengthLong.takeIf { it > 0 } ?: expectedSize.takeIf { it > 0 } ?: -1L
            var downloaded = 0L
            var lastNotifyAt = 0L
            val output = resolver.openOutputStream(uri, "w")
                ?: throw DownloadException("无法写入下载文件，请检查存储空间")
            output.use { out ->
                c.inputStream.use { input ->
                    val buf = ByteArray(BUFFER_SIZE)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        downloaded += n
                        val now = System.currentTimeMillis()
                        val finished = total > 0 && downloaded >= total
                        if (now - lastNotifyAt >= 80 || finished) {
                            lastNotifyAt = now
                            onProgress(downloaded, total)
                        }
                    }
                }
                out.flush()
            }
            if (downloaded <= 0L) throw DownloadException("下载内容为空")
            if (total > 0 && downloaded != total) throw DownloadException("下载不完整，请稍后重试")
            onProgress(downloaded, if (total > 0) total else downloaded)
            // 校验确实是本应用的安装包（ZIP 内含 AndroidManifest.xml 且 package 与当前应用一致）
            if (!isOurApk(app, uri, app.packageName)) throw InvalidApkException()
            val done = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
                put(MediaStore.Downloads.SIZE, downloaded)
            }
            try { resolver.update(uri, done, null, null) } catch (_: Throwable) {}
            AppStorage.clearPending(app)
            completed = true
            return uri
        } catch (e: DownloadException) {
            throw e
        } catch (e: InvalidApkException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw DownloadException("连接超时，请检查网络后重试")
        } catch (e: UnknownHostException) {
            throw DownloadException("无法连接网络，请检查网络后重试")
        } catch (e: IOException) {
            throw DownloadException("网络异常，请稍后重试")
        } finally {
            if (!completed) {
                // 取消 / 失败 / 中断：删除未完成的记录与文件（CancellationException 同样走这里）
                AppStorage.deleteUri(app, uri)
                AppStorage.clearPending(app)
            }
            try { conn?.disconnect() } catch (_: Throwable) {}
            try { onConnection(null) } catch (_: Throwable) {}
        }
    }

    /** 校验下载内容为本应用 APK：读取 MediaStore 流中的 AndroidManifest.xml 并解析 package 名 */
    private fun isOurApk(ctx: Context, uri: Uri, expectedPackage: String): Boolean {
        val manifest = readManifestBytes(ctx, uri) ?: return false
        val pkg = parseManifestPackage(manifest) ?: return false
        return pkg == expectedPackage
    }

    private fun readManifestBytes(ctx: Context, uri: Uri): ByteArray? = try {
        ctx.contentResolver.openInputStream(uri)?.use { raw ->
            ZipInputStream(BufferedInputStream(raw)).use zip@ { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.name == "AndroidManifest.xml") {
                        val out = ByteArrayOutputStream()
                        val buf = ByteArray(8192)
                        var total = 0
                        while (true) {
                            val n = zip.read(buf)
                            if (n < 0) break
                            total += n
                            if (total > 8 * 1024 * 1024) return@zip null
                            out.write(buf, 0, n)
                        }
                        return@zip out.toByteArray()
                    }
                }
                null
            }
        }
    } catch (_: Throwable) {
        null
    }

    /** 解析 Android 二进制 XML（AXML）中根节点 &lt;manifest&gt; 的 package 属性 */
    private fun parseManifestPackage(bytes: ByteArray): String? {
        if (bytes.size < 8) return null
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val fileType = buf.getShort(0).toInt() and 0xFFFF
        if (fileType != 0x0003) return null
        val headerSize = buf.getShort(2).toInt() and 0xFFFF
        val fileSize = buf.getInt(4)
        val end = minOf(bytes.size, if (fileSize > 0) fileSize else bytes.size)
        var strings: List<String>? = null
        var pos = headerSize
        while (pos + 8 <= end) {
            val type = buf.getShort(pos).toInt() and 0xFFFF
            val chunkHeader = buf.getShort(pos + 2).toInt() and 0xFFFF
            val chunkSize = buf.getInt(pos + 4)
            if (chunkSize < 8 || pos + chunkSize > bytes.size) break
            if (type == 0x0001) {
                strings = readStringPool(buf, bytes, pos, chunkHeader)
            } else if (type == 0x0102) {
                val pool = strings ?: return null
                val ext = pos + 16
                if (ext + 20 > pos + chunkSize) return null
                val tagNameIdx = buf.getInt(ext + 4)
                if (tagNameIdx !in pool.indices || pool[tagNameIdx] != "manifest") return null
                val attrStart = buf.getShort(ext + 8).toInt() and 0xFFFF
                val attrSize = buf.getShort(ext + 10).toInt() and 0xFFFF
                val attrCount = buf.getShort(ext + 12).toInt() and 0xFFFF
                val step = if (attrSize >= 20) attrSize else 20
                val attrsBase = ext + attrStart
                for (i in 0 until attrCount) {
                    val a = attrsBase + i * step
                    if (a + 20 > pos + chunkSize) break
                    val nameIdx = buf.getInt(a + 4)
                    if (nameIdx !in pool.indices || pool[nameIdx] != "package") continue
                    val rawValue = buf.getInt(a + 8)
                    val dataType = buf.get(a + 15).toInt() and 0xFF
                    val data = buf.getInt(a + 16)
                    val idx = when {
                        rawValue >= 0 -> rawValue
                        dataType == 0x03 -> data
                        else -> -1
                    }
                    return if (idx in pool.indices) pool[idx] else null
                }
                return null
            }
            pos += chunkSize
        }
        return null
    }

    private fun readStringPool(buf: ByteBuffer, bytes: ByteArray, chunkStart: Int, headerSize: Int): List<String>? {
        if (chunkStart + 28 > bytes.size) return null
        val stringCount = buf.getInt(chunkStart + 8)
        val flags = buf.getInt(chunkStart + 16)
        val stringsStart = buf.getInt(chunkStart + 20)
        if (stringCount < 0 || stringCount > 1_000_000) return null
        val utf8 = (flags and 0x100) != 0
        val offsetsBase = chunkStart + headerSize
        val stringsBase = chunkStart + stringsStart
        if (offsetsBase + stringCount * 4 > bytes.size) return null
        val out = ArrayList<String>(stringCount)
        for (i in 0 until stringCount) {
            val off = buf.getInt(offsetsBase + i * 4)
            var p = stringsBase + off
            if (p < 0 || p >= bytes.size) { out.add(""); continue }
            if (utf8) {
                // UTF-16 字符数（1 或 2 字节），仅跳过
                val a = bytes[p].toInt() and 0xFF
                p += 1
                if ((a and 0x80) != 0) p += 1
                if (p >= bytes.size) { out.add(""); continue }
                var len = bytes[p].toInt() and 0xFF
                p += 1
                if ((len and 0x80) != 0) {
                    if (p >= bytes.size) { out.add(""); continue }
                    len = ((len and 0x7F) shl 8) or (bytes[p].toInt() and 0xFF)
                    p += 1
                }
                if (p + len > bytes.size) { out.add(""); continue }
                out.add(String(bytes, p, len, Charsets.UTF_8))
            } else {
                if (p + 2 > bytes.size) { out.add(""); continue }
                var len = buf.getShort(p).toInt() and 0xFFFF
                p += 2
                if ((len and 0x8000) != 0) {
                    if (p + 2 > bytes.size) { out.add(""); continue }
                    len = ((len and 0x7FFF) shl 16) or (buf.getShort(p).toInt() and 0xFFFF)
                    p += 2
                }
                val byteLen = len * 2
                if (byteLen < 0 || p + byteLen > bytes.size) { out.add(""); continue }
                out.add(String(bytes, p, byteLen, Charsets.UTF_16LE))
            }
        }
        return out
    }
}
