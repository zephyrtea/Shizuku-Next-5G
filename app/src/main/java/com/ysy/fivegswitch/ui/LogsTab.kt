package com.ysy.fivegswitch.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.CircleAlert
import com.composables.icons.lucide.CircleCheck
import com.composables.icons.lucide.CircleX
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.Download
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Search
import com.composables.icons.lucide.Terminal
import com.composables.icons.lucide.Trash2
import com.composables.icons.lucide.TriangleAlert
import com.composables.icons.lucide.X
import com.ysy.fivegswitch.R
import com.ysy.fivegswitch.data.HistoryResult
import com.ysy.fivegswitch.data.HistoryStore
import com.ysy.fivegswitch.data.LogEntry
import com.ysy.fivegswitch.data.LogLevel
import com.ysy.fivegswitch.data.UiState
import kotlinx.coroutines.launch

/** 类型分布刻度条显示门槛（与原型一致：日志 ≥ 20 条才显示） */
private const val TIMELINE_MIN_LOGS = 20

private val BlockShape = RoundedCornerShape(12.dp)

@Composable
fun LogsTab(
    state: UiState,
    vm: PanelViewModel,
    onOpenDiag: () -> Unit,
    onRequestClearLogs: () -> Unit,
    onRequestClearHistory: () -> Unit,
    onGoEnableGlobalLog: () -> Unit
) {
    val t = LocalTokens.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    // 多选按日志条目本身记录（而非下标）：日志追加 / 裁剪时不会错位，也不会被打断
    var selected by remember { mutableStateOf(setOf<LogEntry>()) }

    val copiedMsg = stringResource(R.string.copied)
    val copiedAllMsg = stringResource(R.string.copy_all_toast)
    val selectedMsg = stringResource(R.string.log_selected_toast)
    val unselectedMsg = stringResource(R.string.log_unselected_toast)
    val cmdLv = stringResource(R.string.filter_cmd)
    val okLv = stringResource(R.string.filter_ok)
    val warnLv = stringResource(R.string.filter_warn)
    val errLv = stringResource(R.string.filter_err)

    // 日志变化（追加 / 裁剪 / 清空）后只剔除已不存在的选中项，不再整组清空，后台新日志不会打断多选
    LaunchedEffect(state.logs) {
        if (selected.isNotEmpty()) {
            val present = state.logs.toSet()
            val kept = selected.filterTo(HashSet()) { it in present }
            if (kept.size != selected.size) selected = kept
        }
    }

    val filtered = remember(state.logs, state.logFilter, state.logSearch) {
        val q = state.logSearch.trim()
        state.logs.mapIndexedNotNull { idx, e ->
            // 按「展示级别」映射筛选：CLOSE 归属「命令」分组（与列表标签颜色一致）
            val levelOk = state.logFilter == 0 || levelFilterIndex(e.level) == state.logFilter
            val queryOk = q.isEmpty() || e.content.contains(q, ignoreCase = true)
            if (levelOk && queryOk) idx to e else null
        }
    }

    fun labelOf(level: LogLevel): String = when (displayLevel(level)) {
        LogLevel.OK -> okLv
        LogLevel.WARN -> warnLv
        LogLevel.ERROR -> errLv
        else -> cmdLv
    }

    fun lineOf(e: LogEntry): String = "${e.time} [${labelOf(e.level)}] ${e.content}"

    Column(verticalArrangement = Arrangement.spacedBy(Dim.cardGap)) {
        // ================= 1. Shizuku 运行状态卡 =================
        CardBox {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.shizuku_status),
                    color = t.text,
                    style = AppText.cardTitle,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    softWrap = false
                )
                TextActionButton(
                    text = if (state.refreshing) stringResource(R.string.refreshing_label) else stringResource(R.string.refresh),
                    enabled = !state.refreshing,
                    onClick = { vm.refresh() }
                )
                TextActionButton(
                    text = stringResource(R.string.diag_report),
                    onClick = onOpenDiag
                )
            }
            Spacer(Modifier.height(10.dp))
            // 状态快照：主行（卡1/卡2 开 · 一致）+ dim 行（mask / subId / nrState / 版本）原样逐行展示
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(BlockShape)
                    .background(t.surface2)
                    .border(1.dp, t.surface2Stroke, BlockShape)
                    .padding(horizontal = 11.dp, vertical = 10.dp)
            ) {
                Text(stringResource(R.string.status_snapshot), color = t.text3, style = AppText.desc)
                Spacer(Modifier.height(5.dp))
                val lines = remember(state.snapshotText) {
                    state.snapshotText.lines().filter { it.isNotEmpty() }
                }
                lines.forEachIndexed { idx, line ->
                    if (idx > 0) Spacer(Modifier.height(3.dp))
                    Text(
                        line,
                        color = if (idx == 0) t.text else t.text2,
                        style = if (idx == 0) AppText.body else AppText.bodySmall
                    )
                }
            }
            // 降级提示条：仅当 UserService 确实未连接时显示，且文案带上真实原因
            if (!state.userServiceConnected) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(BlockShape)
                        .background(t.surface2)
                        .border(1.dp, t.surface2Stroke, BlockShape)
                        .padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    AppIconVector(Lucide.CircleAlert, t.text3, 15.dp, Modifier.padding(top = 1.dp))
                    Spacer(Modifier.width(7.dp))
                    Text(
                        stringResource(R.string.degrade_hint_fmt, state.userServiceDetail),
                        color = t.text2,
                        style = AppText.desc
                    )
                }
            }
        }

        // ================= 2. 运行日志卡 =================
        CardBox {
            // 标题 + 总数徽标 + 操作
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        stringResource(R.string.running_logs),
                        color = t.text,
                        style = AppText.cardTitle,
                        maxLines = 1,
                        softWrap = false
                    )
                    Spacer(Modifier.width(5.dp))
                    Box(
                        modifier = Modifier
                            .heightIn(min = 18.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(t.badgeBg)
                            .padding(horizontal = 6.dp, vertical = 1.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "${state.logs.size}",
                            color = t.text2,
                            style = AppText.caption,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    LogActionButton(
                        text = stringResource(R.string.copy_all),
                        icon = Lucide.Copy,
                        onClick = {
                            copyText(ctx, state.logs.joinToString("\n") { lineOf(it) })
                            vm.toast(copiedAllMsg)
                        }
                    )
                    LogActionButton(
                        text = stringResource(R.string.export),
                        icon = Lucide.Download,
                        onClick = {
                            val name = exportText(ctx, ctx.getString(R.string.log_export_prefix), vm.exportLogs())
                            vm.toast(
                                if (name != null) ctx.getString(R.string.export_success_fmt, name)
                                else ctx.getString(R.string.export_failed)
                            )
                        }
                    )
                    LogActionButton(
                        text = stringResource(R.string.clear),
                        icon = Lucide.Trash2,
                        danger = true,
                        onClick = onRequestClearLogs
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            // 搜索框
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .clip(BlockShape)
                    .background(t.surface2)
                    .border(1.dp, t.surface2Stroke, BlockShape)
                    .padding(horizontal = 10.dp)
            ) {
                AppIconVector(Lucide.Search, t.text3, 15.dp)
                Spacer(Modifier.width(6.dp))
                BasicTextField(
                    value = state.logSearch,
                    onValueChange = { vm.setSearch(it) },
                    modifier = Modifier.weight(1f),
                    singleLine = true,
                    textStyle = AppText.body.copy(color = t.text),
                    cursorBrush = SolidColor(t.primary),
                    decorationBox = { inner ->
                        if (state.logSearch.isEmpty()) {
                            Text(stringResource(R.string.search_log_hint), color = t.text3, style = AppText.desc, maxLines = 1)
                        }
                        inner()
                    }
                )
                if (state.logSearch.isNotEmpty()) {
                    Box(
                        Modifier
                            .size(24.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .miuixClickable(role = Role.Button, radius = 12.dp) { vm.setSearch("") },
                        contentAlignment = Alignment.Center
                    ) {
                        AppIconVector(Lucide.X, t.text3, 14.dp)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            // 筛选胶囊：全部 / 命令 / 成功 / 警告 / 错误（圆角与卡片一致）
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val labels = listOf(
                    stringResource(R.string.filter_all),
                    cmdLv,
                    okLv,
                    warnLv,
                    errLv
                )
                labels.forEachIndexed { idx, label ->
                    val active = state.logFilter == idx
                    val src = remember(idx) { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .pressScale(src)
                            .clip(RoundedCornerShape(Dim.cardRadius))
                            .background(if (active) t.primary else t.badgeBg)
                            .miuixClickable(role = Role.Tab, radius = Dim.cardRadius, interactionSource = src) {
                                vm.setLogFilter(idx)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label,
                            color = if (active) Color.White else t.text2,
                            style = AppText.label,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
            // 类型分布刻度条 + 图例（日志 ≥ 20 条显示）
            if (state.logs.size >= TIMELINE_MIN_LOGS) {
                Spacer(Modifier.height(10.dp))
                LogTimelineBar(
                    logs = state.logs,
                    onJump = { absIdx ->
                        val pos = filtered.indexOfFirst { it.first == absIdx }
                        if (pos >= 0) {
                            scope.launch {
                                try { listState.animateScrollToItem(pos.coerceAtMost((filtered.size - 1).coerceAtLeast(0))) } catch (_: Throwable) {}
                            }
                        } else {
                            // 目标日志被当前筛选 / 搜索隐藏时给出明确反馈，不再点击无反应
                            vm.toast(ctx.getString(R.string.timeline_hidden_toast))
                        }
                    }
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LegendDot(t.lvCmd, cmdLv)
                    LegendDot(t.lvOk, okLv)
                    LegendDot(t.lvWarn, warnLv)
                    LegendDot(t.lvErr, errLv)
                }
            }
            Spacer(Modifier.height(10.dp))
            // 多选批量操作条：长按日志进入选中后出现，支持复制选中 / 导出当前筛选 / 取消
            if (selected.isNotEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(BlockShape)
                        .background(t.tagBg)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(R.string.log_selected_count_fmt, selected.size),
                            color = t.tagFg,
                            style = AppText.label,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            softWrap = false
                        )
                        TextActionButton(
                            text = stringResource(R.string.cancel_selection),
                            color = t.tagFg,
                            onClick = { selected = emptySet() }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        LogActionButton(
                            text = stringResource(R.string.copy_selected),
                            icon = Lucide.Copy,
                            onClick = {
                                val picked = state.logs.filter { it in selected }
                                if (picked.isNotEmpty()) {
                                    copyText(ctx, picked.joinToString("\n") { lineOf(it) })
                                    vm.toast(ctx.getString(R.string.log_copied_selected_fmt, picked.size))
                                }
                            }
                        )
                        LogActionButton(
                            text = stringResource(R.string.export_selected),
                            icon = Lucide.Download,
                            onClick = {
                                val picked = state.logs.filter { it in selected }
                                if (picked.isEmpty()) {
                                    vm.toast(ctx.getString(R.string.no_logs_filtered))
                                } else {
                                    val body = picked.joinToString("\n") { lineOf(it) }
                                    val name = exportText(ctx, ctx.getString(R.string.log_export_prefix) + ctx.getString(R.string.log_export_selected_suffix), body)
                                    vm.toast(
                                        if (name != null) ctx.getString(R.string.export_success_fmt, name)
                                        else ctx.getString(R.string.export_failed)
                                    )
                                }
                            }
                        )
                        LogActionButton(
                            text = stringResource(R.string.export_filtered),
                            icon = Lucide.Download,
                            onClick = {
                                if (filtered.isEmpty()) {
                                    vm.toast(ctx.getString(R.string.no_logs_filtered))
                                } else {
                                    val body = filtered.joinToString("\n") { lineOf(it.second) }
                                    val name = exportText(ctx, ctx.getString(R.string.log_export_prefix) + ctx.getString(R.string.log_export_filtered_suffix), body)
                                    vm.toast(
                                        if (name != null) ctx.getString(R.string.export_success_fmt, name)
                                        else ctx.getString(R.string.export_failed)
                                    )
                                }
                            }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
            }
            // 分级日志列表（限高内滚）
            when {
                state.logs.isEmpty() -> EmptyLogCard(
                    text = stringResource(if (state.globalLog) R.string.no_logs_hint else R.string.no_logs_global_off),
                    actionText = if (state.globalLog) null else stringResource(R.string.go_enable_global_log),
                    onAction = onGoEnableGlobalLog
                )
                filtered.isEmpty() -> EmptyLogCard(stringResource(R.string.no_logs_filtered))
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = Dim.logListMaxHeight),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(
                        count = filtered.size,
                        key = { filtered[it].first }
                    ) { i ->
                        val (_, entry) = filtered[i]
                        LogItemRow(
                            entry = entry,
                            selected = entry in selected,
                            onClick = {
                                copyText(ctx, lineOf(entry))
                                vm.toast(copiedMsg)
                            },
                            onLongClick = {
                                if (entry in selected) {
                                    selected = selected - entry
                                    vm.toast(unselectedMsg)
                                } else {
                                    selected = selected + entry
                                    vm.toast(selectedMsg)
                                }
                            }
                        )
                    }
                }
            }
            Spacer(Modifier.height(9.dp))
            // 底部提示：右侧平时留空，仅筛选 / 搜索后显示「筛选出 x 条」
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.log_footer),
                    color = t.text3,
                    style = AppText.caption,
                    maxLines = 1,
                    softWrap = false
                )
                Spacer(Modifier.weight(1f))
                if (filtered.size != state.logs.size) {
                    Text(
                        stringResource(R.string.log_visible_count, filtered.size),
                        color = t.text3,
                        style = AppText.caption,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // ================= 3. 切换历史卡 =================
        CardBox {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Text(
                    stringResource(R.string.switch_history),
                    color = t.text,
                    style = AppText.cardTitle,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    softWrap = false
                )
                TextActionButton(
                    text = stringResource(R.string.clear_history),
                    color = t.text3,
                    onClick = onRequestClearHistory
                )
            }
            Spacer(Modifier.height(2.dp))
            if (state.history.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(BlockShape)
                        .background(t.surface2)
                        .border(1.dp, t.surface2Stroke, BlockShape)
                        .padding(horizontal = 16.dp, vertical = 20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        stringResource(R.string.no_history),
                        color = t.text3,
                        style = AppText.desc,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                state.history.forEachIndexed { idx, h ->
                    if (idx > 0) ThinDivider()
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp)
                    ) {
                        Text(
                            h.time,
                            color = t.text3,
                            style = AppText.desc,
                            maxLines = 1,
                            softWrap = false
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${h.target} ${h.action}",
                            color = t.text,
                            style = AppText.body,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.width(8.dp))
                        HistoryBadge(h.result)
                    }
                }
            }
        }
    }
}

/** 运行日志级别 → 展示级别（提示类 CLOSE 归入「命令」蓝色终端样式，与原型四级别一致） */
private fun displayLevel(level: LogLevel): LogLevel =
    if (level == LogLevel.CLOSE) LogLevel.CMD else level

/** 展示级别 → 筛选胶囊下标（0 全部 / 1 命令 / 2 成功 / 3 警告 / 4 错误） */
private fun levelFilterIndex(level: LogLevel): Int = when (displayLevel(level)) {
    LogLevel.ERROR -> 4
    LogLevel.WARN -> 3
    LogLevel.OK -> 2
    else -> 1
}

private fun levelColor(level: LogLevel, t: Tokens): Color = when (displayLevel(level)) {
    LogLevel.OK -> t.lvOk
    LogLevel.WARN -> t.lvWarn
    LogLevel.ERROR -> t.lvErr
    else -> t.lvCmd
}

private fun levelIcon(level: LogLevel): ImageVector = when (displayLevel(level)) {
    LogLevel.OK -> Lucide.CircleCheck
    LogLevel.WARN -> Lucide.TriangleAlert
    LogLevel.ERROR -> Lucide.CircleX
    else -> Lucide.Terminal
}

@Composable
private fun levelLabelText(level: LogLevel): String = stringResource(
    when (displayLevel(level)) {
        LogLevel.OK -> R.string.filter_ok
        LogLevel.WARN -> R.string.filter_warn
        LogLevel.ERROR -> R.string.filter_err
        else -> R.string.filter_cmd
    }
)

/** 文本按钮（刷新 / 诊断报告 / 清空历史）：无底色，强调色或灰色文字，不折行 */
@Composable
private fun TextActionButton(
    text: String,
    color: Color? = null,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val t = LocalTokens.current
    val src = remember { MutableInteractionSource() }
    val fg = (color ?: t.primary).let { if (enabled) it else it.copy(alpha = 0.4f) }
    Box(
        modifier = Modifier
            .heightIn(min = 36.dp)
            .pressScale(src)
            .clip(RoundedCornerShape(Dim.smallRadius))
            .miuixClickable(
                enabled = enabled,
                role = Role.Button,
                radius = Dim.smallRadius,
                interactionSource = src,
                onClick = onClick
            )
            .padding(horizontal = 6.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            color = fg,
            style = AppText.label,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** 日志头部操作按钮（灰底圆角块 + lucide 图标 + 文字；清空为红色） */
@Composable
private fun LogActionButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    danger: Boolean = false
) {
    val t = LocalTokens.current
    val src = remember { MutableInteractionSource() }
    val fg = if (danger) t.danger else t.text2
    Row(
        modifier = Modifier
            .height(36.dp)
            .pressScale(src)
            .clip(RoundedCornerShape(Dim.smallRadius))
            .background(t.badgeBg)
            .miuixClickable(role = Role.Button, radius = Dim.smallRadius, interactionSource = src, onClick = onClick)
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppIconVector(icon, fg, 13.dp)
        Spacer(Modifier.width(3.dp))
        Text(text, color = fg, style = AppText.label, maxLines = 1, softWrap = false)
    }
}

/** 刻度条桶数：每段至少 3dp，超出则相邻日志聚合成桶 */
private fun bucketCount(widthPx: Float, n: Int, minSegPx: Float): Int {
    if (n <= 0) return 1
    val maxBuckets = (widthPx / minSegPx).toInt().coerceAtLeast(1)
    return minOf(n, maxBuckets)
}

/** 级别严重度：用于聚合桶着色（错误 > 警告 > 成功 > 命令） */
private fun severity(l: LogLevel): Int = when (l) {
    LogLevel.ERROR -> 3
    LogLevel.WARN -> 2
    LogLevel.OK -> 1
    else -> 0
}

/**
 * 类型分布刻度条：每条日志等宽一段按级别着色，点段定位到对应日志。
 * 日志条数很多（段宽 < 3dp）时自动按桶聚合，桶内取最严重的级别着色，点击跳至该桶第一条日志。
 */
@Composable
private fun LogTimelineBar(logs: List<LogEntry>, onJump: (Int) -> Unit) {
    val t = LocalTokens.current
    val jump by rememberUpdatedState(onJump)
    val minSegPx = with(LocalDensity.current) { 3.dp.toPx() }
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(RoundedCornerShape(3.dp))
            .background(t.surface2Stroke)
            .pointerInput(logs, minSegPx) {
                detectTapGestures { off ->
                    if (logs.isNotEmpty() && size.width > 0) {
                        val buckets = bucketCount(size.width.toFloat(), logs.size, minSegPx)
                        val b = (off.x / size.width * buckets).toInt().coerceIn(0, buckets - 1)
                        val first = (b.toLong() * logs.size / buckets).toInt().coerceIn(0, logs.size - 1)
                        jump(first)
                    }
                }
            }
    ) {
        val n = logs.size
        if (n == 0) return@Canvas
        val buckets = bucketCount(size.width, n, minSegPx)
        val segW = size.width / buckets
        val gap = if (segW > 4.dp.toPx()) 2.dp.toPx() else 1f
        val w = (segW - gap).coerceAtLeast(1f)
        if (buckets >= n) {
            logs.forEachIndexed { i, e ->
                drawRect(
                    color = levelColor(e.level, t),
                    topLeft = Offset(i * segW + gap / 2f, 0f),
                    size = Size(w, size.height)
                )
            }
        } else {
            for (b in 0 until buckets) {
                val from = (b.toLong() * n / buckets).toInt()
                val to = (((b + 1).toLong() * n) / buckets).toInt().coerceAtLeast(from + 1).coerceAtMost(n)
                var worst: LogLevel = LogLevel.CMD
                for (i in from until to) {
                    val lv = displayLevel(logs[i].level)
                    if (severity(lv) > severity(worst)) worst = lv
                }
                drawRect(
                    color = levelColor(worst, t),
                    topLeft = Offset(b * segW + gap / 2f, 0f),
                    size = Size(w, size.height)
                )
            }
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    val t = LocalTokens.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).clip(RoundedCornerShape(2.dp)).background(color))
        Spacer(Modifier.width(4.dp))
        Text(label, color = t.text2, style = AppText.caption, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun LogItemRow(
    entry: LogEntry,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val t = LocalTokens.current
    val accent = levelColor(entry.level, t)
    val src = remember { MutableInteractionSource() }
    val indication = remember(t.isDark) {
        SoftIndication(
            color = if (t.isDark) Color.White else Color.Black,
            cornerRadius = 12.dp,
            pressAlpha = if (t.isDark) 0.14f else 0.06f
        )
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(BlockShape)
            .background(t.surface2)
            .drawBehind {
                drawRect(color = accent, topLeft = Offset.Zero, size = Size(3.dp.toPx(), size.height))
            }
            .border(
                if (selected) 1.5.dp else 1.dp,
                if (selected) t.primary else t.surface2Stroke,
                BlockShape
            )
            .combinedClickable(
                interactionSource = src,
                indication = indication,
                role = Role.Button,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(start = 13.dp, end = 10.dp, top = 9.dp, bottom = 9.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                entry.time,
                color = t.text3,
                style = AppText.caption,
                maxLines = 1,
                softWrap = false
            )
            Spacer(Modifier.width(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIconVector(levelIcon(entry.level), accent, 13.dp)
                Spacer(Modifier.width(3.dp))
                Text(
                    levelLabelText(entry.level),
                    color = accent,
                    style = AppText.label,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(entry.content, color = t.text, style = AppText.body)
    }
}

@Composable
private fun EmptyLogCard(text: String, actionText: String? = null, onAction: (() -> Unit)? = null) {
    val t = LocalTokens.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(BlockShape)
            .background(t.surface2)
            .border(1.dp, t.surface2Stroke, BlockShape)
            .padding(horizontal = 16.dp, vertical = 26.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            AppIconVector(Lucide.Terminal, t.text3, 26.dp)
            Spacer(Modifier.height(8.dp))
            Text(text, color = t.text3, style = AppText.bodySmall, textAlign = TextAlign.Center)
            if (actionText != null && onAction != null) {
                Spacer(Modifier.height(10.dp))
                SoftButton(text = actionText, onClick = onAction)
            }
        }
    }
}

/** 历史状态徽章：成功绿 / 中止橙 / 中止且回滚未完成·失败·掉线红；分类由 HistoryStore.resultKind 给出 */
@Composable
private fun HistoryBadge(result: String) {
    val t = LocalTokens.current
    val (bg, fg) = when (HistoryStore.resultKind(result)) {
        HistoryResult.OK -> t.lvOkBg to t.lvOk
        HistoryResult.FAILED, HistoryResult.DISCONNECTED, HistoryResult.ABORTED_INCOMPLETE -> t.lvErrBg to t.lvErr
        HistoryResult.ABORTED, HistoryResult.BUSY -> t.lvWarnBg to t.lvWarn
    }
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            result,
            color = fg,
            style = AppText.label,
            maxLines = 1,
            softWrap = false
        )
    }
}
