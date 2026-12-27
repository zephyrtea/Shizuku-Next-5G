package com.ysy.fivegswitch.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.ysy.fivegswitch.R
import com.ysy.fivegswitch.data.UpdateChecker
import java.io.File

private val SHEET_SHAPE = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val SHEET_MAX_FRACTION = 0.78f

/**
 * 更新日志底部弹窗（对齐屏幕底部、仅上方大圆角）：
 * 标题「更新日志」+ 副标题「v最新 · 当前 v本地」；内滚区展示版本号、日期与 Release 更新日志；
 * 底部固定「取消」「下载并安装」两个按钮。
 */
@Composable
fun UpdateLogSheet(
    info: UpdateChecker.Result.Newer,
    onCancel: () -> Unit,
    onInstall: () -> Unit
) {
    val t = LocalTokens.current
    val maxHeight = (LocalConfiguration.current.screenHeightDp * SHEET_MAX_FRACTION).dp
    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(t.scrim)
                .miuixClickable(radius = 0.dp, onClick = onCancel),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .clip(SHEET_SHAPE)
                    .background(t.card)
                    .then(if (t.isDark) Modifier.border(1.dp, t.cardStroke, SHEET_SHAPE) else Modifier)
                    .miuixClickable(radius = 0.dp) { }
            ) {
                // 固定头部：标题 + 版本对比
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 22.dp, bottom = 14.dp)
                ) {
                    Text(
                        stringResource(R.string.update_log_title),
                        color = t.text,
                        style = AppText.dialogTitle
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.update_log_subtitle, info.latestVersion, info.currentVersion),
                        color = t.text2,
                        style = AppText.body
                    )
                }
                // 可滚动的更新日志正文
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 22.dp)
                ) {
                    Text(
                        stringResource(R.string.update_log_version, info.latestVersion),
                        color = t.text,
                        style = AppText.pageTitle
                    )
                    Spacer(Modifier.height(8.dp))
                    ThinDivider()
                    Spacer(Modifier.height(10.dp))
                    if (info.publishedDate.isNotBlank()) {
                        Text(
                            stringResource(
                                R.string.update_log_date_fmt,
                                UpdateChecker.normalizeVersion(info.latestVersion),
                                info.publishedDate
                            ),
                            color = t.text2,
                            style = AppText.bodySmall
                        )
                        Spacer(Modifier.height(12.dp))
                    }
                    if (info.notes.isBlank()) {
                        Text(
                            stringResource(R.string.update_log_empty),
                            color = t.text2,
                            style = AppText.body
                        )
                    } else {
                        ReleaseNotesBody(info.notes)
                    }
                    Spacer(Modifier.height(8.dp))
                }
                // 固定底部按钮：取消 / 下载并安装（让出系统导航栏区域）
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 14.dp)
                        .navigationBarsPadding()
                ) {
                    SoftButton(
                        text = stringResource(R.string.update_log_cancel),
                        onClick = onCancel,
                        modifier = Modifier.weight(1f)
                    )
                    PrimaryButton(
                        text = stringResource(R.string.update_log_install),
                        onClick = onInstall,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/**
 * 下载进度底部弹窗：标题「正在下载」+ 版本号 + 进度条 + 「取消」「下载中」按钮。
 * progress 为 null 时展示不确定进度动画（总大小未知）。
 */
@Composable
fun UpdateDownloadSheet(
    version: String,
    progress: Float?,
    onCancel: () -> Unit
) {
    val t = LocalTokens.current
    Dialog(
        onDismissRequest = onCancel,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(t.scrim)
                .miuixClickable(radius = 0.dp, onClick = onCancel),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(SHEET_SHAPE)
                    .background(t.card)
                    .then(if (t.isDark) Modifier.border(1.dp, t.cardStroke, SHEET_SHAPE) else Modifier)
                    .miuixClickable(radius = 0.dp) { }
            ) {
                Spacer(Modifier.height(24.dp))
                Text(
                    stringResource(R.string.update_download_title),
                    color = t.text,
                    style = AppText.dialogTitle
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    stringResource(R.string.update_download_version, version),
                    color = t.text,
                    style = AppText.rowTitle
                )
                Spacer(Modifier.height(18.dp))
                UpdateProgressBar(progress)
                Spacer(Modifier.height(22.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 22.dp, vertical = 14.dp)
                        .navigationBarsPadding()
                ) {
                    SoftButton(
                        text = stringResource(R.string.update_download_cancel),
                        onClick = onCancel,
                        modifier = Modifier.weight(1f)
                    )
                    PrimaryButton(
                        text = stringResource(R.string.update_download_running),
                        enabled = false,
                        onClick = { },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/** 下载进度条：浅灰圆角轨道 + 蓝色填充；总大小未知（progress = null）时显示循环滑动的短条 */
@Composable
private fun UpdateProgressBar(progress: Float?) {
    val t = LocalTokens.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp)
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(t.btnBg)
    ) {
        if (progress != null) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .clip(RoundedCornerShape(3.dp))
                    .background(t.primary)
            )
        } else {
            val transition = rememberInfiniteTransition(label = "update_progress")
            val pos by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart),
                label = "update_progress_pos"
            )
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val barW = maxWidth * 0.32f
                Box(
                    modifier = Modifier
                        .offset(x = (maxWidth - barW) * pos)
                        .width(barW)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(3.dp))
                        .background(t.primary)
                )
            }
        }
    }
}

/** 将 Release 的 Markdown 更新日志按块排版：标题 / 分隔线 / 列表段落，行内 **粗体** 与 `代码` 做轻量处理 */
@Composable
private fun ReleaseNotesBody(notes: String) {
    val t = LocalTokens.current
    val lines = notes.replace("\r\n", "\n").lines()
    var i = 0
    while (i < lines.size) {
        val raw = lines[i].trimEnd()
        val trimmed = raw.trim()
        when {
            trimmed.isEmpty() -> {
                Spacer(Modifier.height(8.dp))
                i++
            }
            trimmed == "---" || trimmed == "***" || trimmed == "___" -> {
                Spacer(Modifier.height(6.dp))
                ThinDivider()
                Spacer(Modifier.height(6.dp))
                i++
            }
            trimmed.startsWith("#") -> {
                val title = trimmed.trimStart('#').trim()
                if (title.isNotEmpty()) {
                    Text(
                        title,
                        color = t.text,
                        style = if (trimmed.startsWith("## ") || trimmed.startsWith("# ")) AppText.subTitle else AppText.label
                    )
                    Spacer(Modifier.height(4.dp))
                }
                i++
            }
            else -> {
                val block = buildAnnotatedString {
                    var first = true
                    while (i < lines.size) {
                        val line = lines[i].trimEnd()
                        val tl = line.trim()
                        if (tl.isEmpty() || tl == "---" || tl == "***" || tl == "___" || tl.startsWith("#")) break
                        if (!first) append('\n')
                        first = false
                        appendInline(this, tl.removePrefix("> ").trim())
                        i++
                    }
                }
                Text(block, color = t.text2, style = AppText.body)
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

/** 行内 Markdown 轻量解析：**粗体** 转 SemiBold，去掉 `代码` 反引号，[文字](链接) 仅保留文字 */
private fun appendInline(b: AnnotatedString.Builder, raw: String) {
    var idx = 0
    var bold = false
    val buf = StringBuilder()
    fun flush() {
        if (buf.isEmpty()) return
        if (bold) {
            b.pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold))
            b.append(buf.toString())
            b.pop()
        } else {
            b.append(buf.toString())
        }
        buf.clear()
    }
    while (idx < raw.length) {
        val c = raw[idx]
        when {
            c == '*' && idx + 1 < raw.length && raw[idx + 1] == '*' -> {
                flush(); bold = !bold; idx += 2
            }
            c == '`' -> {
                flush(); idx += 1
            }
            c == '[' -> {
                val close = raw.indexOf(']', idx + 1)
                val open = if (close > 0) raw.indexOf('(', close + 1) else -1
                val end = if (open == close + 1) raw.indexOf(')', open + 1) else -1
                if (close > 0 && end > 0) {
                    flush(); buf.append(raw.substring(idx + 1, close)); idx = end + 1
                } else {
                    buf.append(c); idx++
                }
            }
            else -> {
                buf.append(c); idx++
            }
        }
    }
    flush()
}

/** 用 FileProvider 把已下载到 cache/update 的 APK 以 content:// 交给系统安装器；失败返回 false */
internal fun installDownloadedApk(ctx: Context, file: File): Boolean = try {
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    ctx.startActivity(intent)
    true
} catch (_: Throwable) {
    false
}
