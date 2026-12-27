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
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.ysy.fivegswitch.R
import com.ysy.fivegswitch.data.UpdateChecker

/**
 * 底部 BottomSheet 统一规格（与参考截图逐像素对齐）：
 * 白色悬浮卡片 32dp 大圆角、左右 / 底边各 12dp 留白不贴边；内容左右内边距 24dp；
 * 底部两个等宽按钮高 49dp、圆角 16dp、间距 12dp、底边距 24dp；卡片最高约半屏。
 */
private val SHEET_SHAPE = RoundedCornerShape(32.dp)
private val SHEET_MAX_FRACTION = 0.52f
private val SHEET_SIDE_MARGIN = 12.dp
private val SHEET_BOTTOM_MARGIN = 12.dp
private val SHEET_PAD_H = 24.dp
private val SHEET_BTN_HEIGHT = 49.dp
private val SHEET_BTN_RADIUS = 16.dp

/** 弹窗强调色（参考截图按钮 / 进度条蓝） */
private val SHEET_ACCENT = Color(0xFF4980F7)

/* 参考截图配色：标题纯黑 / 副标题 #333 / 正文 #666 / 分割线 #D9D9D9 / 取消按钮 #F0F0F0 */
private val SHEET_TITLE_LIGHT = Color(0xFF000000)
private val SHEET_SUB_LIGHT = Color(0xFF333333)
private val SHEET_BODY_LIGHT = Color(0xFF666666)
private val SHEET_DIVIDER_LIGHT = Color(0xFFD9D9D9)
private val SHEET_CANCEL_BG_LIGHT = Color(0xFFF0F0F0)
private val SHEET_CANCEL_FG_LIGHT = Color(0xFF303030)

/**
 * 底部 BottomSheet 共用容器（更新日志与下载进度完全一致的边距与圆角样式）：
 * 全屏遮罩 + 底部悬浮卡片；卡片底部保留 navigationBarsPadding + SHEET_BOTTOM_MARGIN，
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

/** 底部操作按钮行：左右 24dp、上 18dp、下 24dp，两按钮等宽、间距 12dp */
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
            .padding(start = SHEET_PAD_H, end = SHEET_PAD_H, top = 18.dp, bottom = SHEET_PAD_H)
    ) {
        SheetButton(
            text = cancelText,
            enabled = true,
            primary = false,
            onClick = onCancel,
            modifier = Modifier.weight(1f)
        )
        SheetButton(
            text = confirmText,
            enabled = confirmEnabled,
            primary = true,
            onClick = onConfirm,
            modifier = Modifier.weight(1f)
        )
    }
}

/** 弹窗大按钮：高 49dp、圆角 16dp、16sp Medium；左取消浅灰底深字，右主按钮蓝底白字（禁用为淡蓝底白字） */
@Composable
private fun SheetButton(
    text: String,
    enabled: Boolean,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val t = LocalTokens.current
    val src = remember { MutableInteractionSource() }
    val bg = when {
        primary && enabled -> SHEET_ACCENT
        primary -> SHEET_ACCENT.copy(alpha = 0.30f)
        t.isDark -> t.btnSoftBg
        else -> SHEET_CANCEL_BG_LIGHT
    }
    val fg = when {
        primary && enabled -> Color.White
        primary -> Color.White.copy(alpha = 0.9f)
        t.isDark -> t.text
        else -> SHEET_CANCEL_FG_LIGHT
    }
    Row(
        modifier = modifier
            .height(SHEET_BTN_HEIGHT)
            .pressScale(src)
            .clip(RoundedCornerShape(SHEET_BTN_RADIUS))
            .background(bg)
            .miuixClickable(
                enabled = enabled,
                role = Role.Button,
                radius = SHEET_BTN_RADIUS,
                interactionSource = src,
                onClick = onClick
            ),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = text,
            color = fg,
            style = AppText.button.copy(fontSize = 16.sp, lineHeight = 22.sp),
            maxLines = 1
        )
    }
}

/** 弹窗标题色：浅色为纯黑，深色沿用主题主文字 */
@Composable
private fun sheetTitleColor(): Color {
    val t = LocalTokens.current
    return if (t.isDark) t.text else SHEET_TITLE_LIGHT
}

/** 弹窗副标题色：#333（深色为主题主文字降一点对比） */
@Composable
private fun sheetSubColor(): Color {
    val t = LocalTokens.current
    return if (t.isDark) t.text.copy(alpha = 0.85f) else SHEET_SUB_LIGHT
}

/** 弹窗正文色：#666 */
@Composable
private fun sheetBodyColor(): Color {
    val t = LocalTokens.current
    return if (t.isDark) t.text2 else SHEET_BODY_LIGHT
}

/**
 * 更新日志底部 BottomSheet：
 * 居中标题「更新日志」+ 居中副标题「v最新 · 当前 v本地」；
 * 内滚区展示版本号大标题、分割线、日期与 Release 更新日志；底部固定「取消」「下载并安装」。
 */
@Composable
fun UpdateLogSheet(
    info: UpdateChecker.Result.Newer,
    onCancel: () -> Unit,
    onInstall: () -> Unit
) {
    val t = LocalTokens.current
    val titleC = sheetTitleColor()
    val subC = sheetSubColor()
    val bodyC = sheetBodyColor()
    UpdateBottomSheet(onDismiss = onCancel) {
        // 固定头部：居中标题 + 版本对比
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 24.dp, bottom = 14.dp)
        ) {
            Text(
                stringResource(R.string.update_log_title),
                color = titleC,
                style = AppText.pageTitle,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.update_log_subtitle, info.latestVersion, info.currentVersion),
                color = subC,
                style = AppText.body.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
                textAlign = TextAlign.Center
            )
        }
        // 可滚动的更新日志正文
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = SHEET_PAD_H)
        ) {
            Text(
                stringResource(R.string.update_log_version, info.latestVersion),
                color = titleC,
                style = AppText.pageTitle
            )
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(if (t.isDark) t.cardStroke else SHEET_DIVIDER_LIGHT)
            )
            Spacer(Modifier.height(14.dp))
            if (info.publishedDate.isNotBlank()) {
                Text(
                    stringResource(
                        R.string.update_log_date_fmt,
                        UpdateChecker.normalizeVersion(info.latestVersion),
                        info.publishedDate
                    ),
                    color = bodyC,
                    style = AppText.bodySmall
                )
                Spacer(Modifier.height(16.dp))
            }
            if (info.notes.isBlank()) {
                Text(
                    stringResource(R.string.update_log_empty),
                    color = bodyC,
                    style = notesTextStyle()
                )
            } else {
                ReleaseNotesBody(info.notes, bodyC)
            }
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
 * 居中标题「正在下载」+ 居中版本号 + 进度条 + 「取消」「下载中」按钮。
 * progress 为 null 时展示不确定进度动画（总大小未知）。
 */
@Composable
fun UpdateDownloadSheet(
    version: String,
    progress: Float?,
    onCancel: () -> Unit
) {
    val titleC = sheetTitleColor()
    val subC = sheetSubColor()
    UpdateBottomSheet(onDismiss = onCancel) {
        Spacer(Modifier.height(24.dp))
        Text(
            stringResource(R.string.update_download_title),
            color = titleC,
            style = AppText.pageTitle,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SHEET_PAD_H)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(R.string.update_download_version, version),
            color = subC,
            style = AppText.body.copy(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = SHEET_PAD_H)
        )
        Spacer(Modifier.height(12.dp))
        UpdateProgressBar(progress)
        SheetActions(
            cancelText = stringResource(R.string.update_download_cancel),
            confirmText = stringResource(R.string.update_download_running),
            confirmEnabled = false,
            onCancel = onCancel,
            onConfirm = { }
        )
    }
}

/** 下载进度条：6dp 高圆角轨道（#F0F0F0）+ 蓝色填充；总大小未知（progress = null）时显示循环滑动的短条 */
@Composable
private fun UpdateProgressBar(progress: Float?) {
    val t = LocalTokens.current
    val track = if (t.isDark) t.btnBg else SHEET_CANCEL_BG_LIGHT
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = SHEET_PAD_H)
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(track)
    ) {
        if (progress != null) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .clip(RoundedCornerShape(3.dp))
                    .background(SHEET_ACCENT)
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
                        .background(SHEET_ACCENT)
                )
            }
        }
    }
}

/** 日志正文样式：14sp / 行高 17.5sp，行距紧凑与参考截图一致 */
private fun notesTextStyle(): TextStyle = TextStyle(
    fontFamily = FontFamily.Default,
    fontSize = 14.sp,
    lineHeight = 17.5.sp,
    fontWeight = FontWeight.Normal
)

/** 将 Release 的 Markdown 更新日志按块排版：标题 / 分隔线 / 段落与列表；块间距 17dp，行内 **粗体** 与 `代码` 轻量处理 */
@Composable
private fun ReleaseNotesBody(notes: String, bodyColor: Color) {
    val t = LocalTokens.current
    val lines = notes.replace("\r\n", "\n").lines()
    val normalStyle = notesTextStyle()
    val headingStyle = notesTextStyle().copy(fontWeight = FontWeight.SemiBold)
    var blockCount = 0
    var i = 0
    while (i < lines.size) {
        val raw = lines[i].trimEnd()
        val trimmed = raw.trim()
        when {
            trimmed.isEmpty() -> i++
            trimmed == "---" || trimmed == "***" || trimmed == "___" -> {
                if (blockCount > 0) Spacer(Modifier.height(17.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(if (t.isDark) t.cardStroke else SHEET_DIVIDER_LIGHT)
                )
                blockCount++
                i++
            }
            trimmed.startsWith("#") -> {
                val title = trimmed.trimStart('#').trim()
                if (title.isNotEmpty()) {
                    if (blockCount > 0) Spacer(Modifier.height(17.dp))
                    Text(title, color = bodyColor, style = headingStyle)
                    blockCount++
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
                if (blockCount > 0) Spacer(Modifier.height(17.dp))
                Text(block, color = bodyColor, style = normalStyle)
                blockCount++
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
