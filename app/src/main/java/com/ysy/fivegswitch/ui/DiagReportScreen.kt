package com.ysy.fivegswitch.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.Download
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Share2
import com.composables.icons.lucide.X
import com.ysy.fivegswitch.R
import com.ysy.fivegswitch.data.DiagReporter

/** 报告正文：等宽字体 + 应用统一小字号阶（12sp / 行高 19sp） */
private val ReportMono: TextStyle = AppText.log.copy(
    fontFamily = FontFamily.Monospace,
    lineHeight = 19.sp
)
private val ReportMonoSection: TextStyle = AppText.body.copy(
    fontFamily = FontFamily.Monospace,
    fontWeight = FontWeight.SemiBold
)

/**
 * 诊断报告独立视图：
 *  - 顶部标题 + 复制 / 分享 / 下载 / 关闭
 *  - 正文等宽逐行渲染原始字段：顶级行、二级缩进（两空格）、卡 1 / 卡 2 分节标题、UserService / 降级说明警示块（橙色左边条）、冒号前键名加粗
 *  - 判定 / 降级结论单独成卡，键值分行
 */
@Composable
fun DiagReportScreen(
    text: String,
    verdict: String,
    degrade: String,
    loading: Boolean,
    onClose: () -> Unit,
    onToast: (String) -> Unit
) {
    val t = LocalTokens.current
    val ctx = LocalContext.current
    val scroll = rememberScrollState()
    val copiedMsg = stringResource(R.string.copied)
    val shareTitle = stringResource(R.string.diag_share)
    val closeDesc = stringResource(R.string.diag_close)
    val copyDesc = stringResource(R.string.diag_copy)
    val shareDesc = stringResource(R.string.diag_share)
    val exportDesc = stringResource(R.string.diag_export)
    val buildingMsg = stringResource(R.string.diag_building_toast)
    val titleDesc = stringResource(R.string.diag_title)
    val lines = remember(text) { text.lines() }
    // 一键保存完整报告到 Download/双卡5G开关/：顶部下载图标与结论卡「保存报告」按钮共用同一动作
    val saveReport: () -> Unit = {
        when {
            loading -> onToast(buildingMsg)
            else -> {
                val name = exportText(ctx, ctx.getString(R.string.diag_export_prefix), text)
                onToast(
                    if (name != null) ctx.getString(R.string.export_success_fmt, name)
                    else ctx.getString(R.string.export_failed)
                )
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(t.pageBg)
            .semantics { contentDescription = titleDesc }
            .padding(horizontal = Dim.pagePad, vertical = 8.dp)
    ) {
        // 顶部标题 + 四个同规格图标按钮（圆角方形灰底）
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(
                stringResource(R.string.diag_title),
                color = t.text,
                style = AppText.pageTitle,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                softWrap = false
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                ReportActionButton(Lucide.Copy, copyDesc) {
                    if (loading) { onToast(buildingMsg); return@ReportActionButton }
                    copyText(ctx, text)
                    onToast(copiedMsg)
                }
                ReportActionButton(Lucide.Share2, shareDesc) {
                    if (loading) { onToast(buildingMsg); return@ReportActionButton }
                    try {
                        val intent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        ctx.startActivity(Intent.createChooser(intent, shareTitle))
                        onToast(ctx.getString(R.string.share_open_toast))
                    } catch (_: Throwable) {
                        copyText(ctx, text)
                        onToast(copiedMsg)
                    }
                }
                ReportActionButton(Lucide.Download, exportDesc, onClick = saveReport)
                ReportActionButton(Lucide.X, closeDesc, onClick = onClose)
            }
        }
        Spacer(Modifier.height(8.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(scroll)
        ) {
            // 报告正文卡（card-2 底 + 细描边，分级缩进等宽逐行）
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(t.surface2)
                    .border(1.dp, t.surface2Stroke, RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            ) {
                if (loading && lines.none { it.isNotBlank() }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = t.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.diag_loading), color = t.text2, style = AppText.bodySmall)
                    }
                } else {
                    lines.forEachIndexed { idx, raw ->
                        if (raw.isEmpty()) return@forEachIndexed
                        if (idx > 0) Spacer(Modifier.height(2.dp))
                        ReportLine(raw)
                    }
                }
            }
            Spacer(Modifier.height(Dim.cardGap))
            // 判定 / 降级结论卡
            CardBox {
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.diag_conclusion),
                        color = t.text3,
                        style = AppText.body,
                        modifier = Modifier.width(44.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        verdict,
                        color = t.text,
                        style = AppText.body,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.diag_degrade),
                        color = t.text3,
                        style = AppText.body,
                        modifier = Modifier.width(44.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        degrade.ifBlank { if (loading) stringResource(R.string.diag_loading) else "-" },
                        color = t.text,
                        style = AppText.body,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(12.dp))
                // 两种复制粒度：精简判定（结论两行，适合直接发反馈）/ 完整报告（全部字段）
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    SoftButton(
                        text = stringResource(R.string.diag_copy_brief),
                        iconVector = Lucide.Copy,
                        onClick = {
                            if (loading) { onToast(buildingMsg); return@SoftButton }
                            val brief = buildString {
                                append(verdict)
                                if (degrade.isNotBlank()) append('\n').append(degrade)
                            }
                            copyText(ctx, brief)
                            onToast(copiedMsg)
                        },
                        modifier = Modifier.weight(1f)
                    )
                    SoftButton(
                        text = stringResource(R.string.diag_copy_full),
                        iconVector = Lucide.Copy,
                        onClick = {
                            if (loading) { onToast(buildingMsg); return@SoftButton }
                            copyText(ctx, text)
                            onToast(copiedMsg)
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(8.dp))
                // 一键保存：完整报告直接写入 Download/双卡5G开关/（同样支持顶部下载图标）
                SoftButton(
                    text = stringResource(R.string.diag_save),
                    iconVector = Lucide.Download,
                    onClick = saveReport,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** 单行报告：按缩进 / 分节 / 警示块 / 键值加粗规则渲染，内容原样不裁剪 */
@Composable
private fun ReportLine(raw: String) {
    val t = LocalTokens.current
    val indented = raw.startsWith("  ")
    val line = if (indented) raw.trimStart() else raw
    val isSection = !indented && (line == DiagReporter.slotSection(0) || line == DiagReporter.slotSection(1))
    val isWarnMain = !indented && line.startsWith(DiagReporter.USVC_KEY)
    val isWarnSub = indented && line.startsWith(DiagReporter.DEGRADE_KEY)
    val isWarn = isWarnMain || isWarnSub
    val colon = line.indexOf(':')
    val splitKey = !isSection && colon >= 0

    if (isSection) {
        Text(
            line,
            color = t.text,
            style = ReportMonoSection,
            modifier = Modifier.padding(top = 6.dp, bottom = 1.dp)
        )
        return
    }

    if (isWarn) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 3.dp)
                .height(IntrinsicSize.Min)
        ) {
            Box(
                Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(t.lvWarn)
            )
            Spacer(Modifier.width(if (isWarnSub) 9.dp else 8.dp))
            ReportLineText(line, splitKey, colon, Modifier.weight(1f).padding(start = if (isWarnSub) 6.dp else 0.dp, top = 2.dp, bottom = 2.dp))
        }
        return
    }

    ReportLineText(
        line = line,
        splitKey = splitKey,
        colon = colon,
        modifier = Modifier.padding(start = if (indented) 12.dp else 0.dp)
    )
}

@Composable
private fun ReportLineText(
    line: String,
    splitKey: Boolean,
    colon: Int,
    modifier: Modifier = Modifier
) {
    val t = LocalTokens.current
    if (splitKey) {
        val annotated = remember(line, t.text, t.text2) {
            val key = line.substring(0, colon + 1)
            val value = line.substring(colon + 1)
            buildAnnotatedString {
                withStyle(SpanStyle(color = t.text, fontWeight = FontWeight.SemiBold)) {
                    append(key)
                }
                withStyle(SpanStyle(color = t.text2)) {
                    append(value)
                }
            }
        }
        Text(
            text = annotated,
            style = ReportMono,
            modifier = modifier
        )
    } else {
        Text(
            text = line,
            color = t.text2,
            style = ReportMono,
            modifier = modifier
        )
    }
}

/** 报告顶部图标按钮：40dp 圆角方形灰底 + 16dp lucide 单色图标（略大于原 34dp，便于点按） */
@Composable
private fun ReportActionButton(
    icon: ImageVector,
    desc: String,
    onClick: () -> Unit
) {
    val t = LocalTokens.current
    val src = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(40.dp)
            .pressScale(src)
            .clip(RoundedCornerShape(Dim.smallRadius))
            .background(t.badgeBg)
            .miuixClickable(role = Role.Button, radius = Dim.smallRadius, interactionSource = src, onClick = onClick)
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center
    ) {
        AppIconVector(icon, t.text2, 16.dp)
    }
}
