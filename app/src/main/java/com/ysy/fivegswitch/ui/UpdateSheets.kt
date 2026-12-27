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
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ysy.fivegswitch.R
import com.ysy.fivegswitch.data.UpdateChecker

/** 底部 BottomSheet 统一规格：悬浮卡片（四角圆角）+ 左右 / 底边留白，不紧贴屏幕底边 */
private val SHEET_SHAPE = RoundedCornerShape(24.dp)
private val SHEET_MAX_FRACTION = 0.76f
private val SHEET_SIDE_MARGIN = 12.dp
private val SHEET_BOTTOM_MARGIN = 12.dp

/**
 * 底部 BottomSheet 共用容器（更新日志与下载进度完全一致的边距与圆角样式）：
 * 全屏遮罩 + 底部悬浮卡片；卡片底部额外保留 navigationBarsPadding + SHEET_BOTTOM_MARGIN，
 * 左右各留 SHEET_SIDE_MARGIN，点击遮罩或系统返回键视为取消。
 */
@Composable
private fun UpdateBottomSheet(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val t = LocalTokens.current
    val maxHeight = (LocalConfiguration.current.screenHeightDp * SHEET_MAX_FRACTION).dp
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(t.scrim)
                .miuixClickable(radius = 0.dp, onClick = onDismiss),
            contentAlignment = Alignment.BottomCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = SHEET_SIDE_MARGIN)
                    .navigationBarsPadding()
                    .padding(bottom = SHEET_BOTTOM_MARGIN)
                    .heightIn(max = maxHeight)
                    .clip(SHEET_SHAPE)
                    .background(t.card)
                    .then(if (t.isDark) Modifier.border(1.dp, t.cardStroke, SHEET_SHAPE) else Modifier)
                    .miuixClickable(radius = 0.dp) { },
                content = content
            )
        }
    }
}

/** 底部操作按钮行：两个弹窗共用同一内外边距（左右 20dp / 底部 18dp），保持节奏一致 */
@Composable
private fun SheetActions(
    cancelText: String,
    confirmText: String,
    confirmEnabled: Boolean,
    onCancel: () -> Unit,
    onConfirm: () -> Unit
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 18.dp)
    ) {
        SoftButton(
            text = cancelText,
            onClick = onCancel,
            modifier = Modifier.weight(1f)
        )
        PrimaryButton(
            text = confirmText,
            enabled = confirmEnabled,
            onClick = onConfirm,
            modifier = Modifier.weight(1f)
        )
    }
}

/**
 * 更新日志底部 BottomSheet：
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
    UpdateBottomSheet(onDismiss = onCancel) {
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
                .padding(horizontal = 20.dp)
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
        SheetActions(
            cancelText = stringResource(R.string.update_log_cancel),
            confirmText = stringResource(R.string.update_log_install),
            confirmEnabled = true,
            onCancel = onCancel,
            onConfirm = onInstall
        )
    }
}

/**
 * 下载进度底部 BottomSheet（与更新日志弹窗共用 UpdateBottomSheet 与 SheetActions，边距样式一致）：
 * 标题「正在下载」+ 版本号 + 进度条 + 「取消」「下载中」按钮。
 * progress 为 null 时展示不确定进度动画（总大小未知）。
 */
@Composable
fun UpdateDownloadSheet(
    version: String,
    progress: Float?,
    onCancel: () -> Unit
) {
    val t = LocalTokens.current
    UpdateBottomSheet(onDismiss = onCancel) {
        Spacer(Modifier.height(24.dp))
        Text(
            stringResource(R.string.update_download_title),
            color = t.text,
            style = AppText.dialogTitle,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.update_download_version, version),
            color = t.text,
            style = AppText.rowTitle,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        )
        Spacer(Modifier.height(18.dp))
        UpdateProgressBar(progress)
        Spacer(Modifier.height(22.dp))
        SheetActions(
            cancelText = stringResource(R.string.update_download_cancel),
            confirmText = stringResource(R.string.update_download_running),
            confirmEnabled = false,
            onCancel = onCancel,
            onConfirm = { }
        )
    }
}

/** 下载进度条：浅灰圆角轨道 + 蓝色填充；总大小未知（progress = null）时显示循环滑动的短条 */
@Composable
private fun UpdateProgressBar(progress: Float?) {
    val t = LocalTokens.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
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

/** 把已下载到 Download/双卡5G开关/ 的 APK（MediaStore content://）交给系统安装器；失败返回 false */
internal fun installDownloadedApk(ctx: Context, uri: Uri): Boolean = try {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        setDataAndType(uri, "application/vnd.android.package-archive")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    ctx.startActivity(intent)
    true
} catch (_: Throwable) {
    false
}
