package com.ysy.fivegswitch.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ysy.fivegswitch.Prefs
import com.ysy.fivegswitch.R
import com.ysy.fivegswitch.data.AuthState
import com.ysy.fivegswitch.data.DiagReporter
import com.ysy.fivegswitch.data.UiState
import com.composables.icons.lucide.CircleAlert
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.ScrollText
import com.composables.icons.lucide.Settings
import com.composables.icons.lucide.ToggleLeft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

private data class TabDef(val labelRes: Int, val icon: ImageVector)

/** 底部三个 Tab（顶层常量，避免每次重组重建列表） */
private val Tabs = listOf(
    TabDef(R.string.tab_switch, Lucide.ToggleLeft),
    TabDef(R.string.tab_logs, Lucide.ScrollText),
    TabDef(R.string.tab_settings, Lucide.Settings)
)

/** 外层胶囊圆角：50% 取半高 = 31dp（与参考全景胶囊一致） */
private val TabNavShape = GlassShape(
    topStart = CornerSize(50),
    topEnd = CornerSize(50),
    bottomEnd = CornerSize(50),
    bottomStart = CornerSize(50)
)

@Composable
fun PanelScreen(vm: PanelViewModel) {
    val ctx = LocalContext.current
    val state by vm.ui.collectAsStateWithLifecycle()
    val t = LocalTokens.current
    val tab = state.tab.coerceIn(0, Tabs.lastIndex)
    var showDiag by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var showPrivacy by remember { mutableStateOf(false) }
    var showOnboarding by remember { mutableStateOf(false) }
    var onboardStep by remember { mutableIntStateOf(0) }
    var guideSection by remember { mutableIntStateOf(-1) }
    var showAbout by remember { mutableStateOf(false) }
    /** 是否已读完「新手引导是否完成」标记：读完前不渲染主界面，避免先闪一帧主界面再被引导覆盖 */
    var onboardChecked by remember { mutableStateOf(false) }
    // 诊断报告：在 IO 线程异步构建（含多次 shell 探测），打开期间随状态刷新自动重建
    var diagReport by remember { mutableStateOf<DiagReporter.Report?>(null) }
    LaunchedEffect(
        showDiag,
        state.snapshotText,
        state.logs.size,
        state.userServiceConnected,
        state.userServiceDetail,
        state.alignMask,
        state.forceAllLayers,
        state.tileLabel,
        state.themeMode
    ) {
        if (!showDiag) {
            diagReport = null
            return@LaunchedEffect
        }
        diagReport = try {
            withContext(Dispatchers.IO) { vm.buildDiagnosticsReport() }
        } catch (th: Throwable) {
            DiagReporter.Report(ctx.getString(R.string.diag_title) + "：" + ctx.getString(R.string.diag_build_failed), ctx.getString(R.string.diag_build_failed), "")
        }
    }
    var toastText by remember { mutableStateOf<String?>(null) }
    var toastTone by remember { mutableIntStateOf(0) }
    // 二次确认弹窗：0 无 / 1 清空日志 / 2 清空切换历史
    var confirmAction by remember { mutableIntStateOf(0) }
    val dialCopiedMsg = stringResource(R.string.dial_code_copied)

    // 首帧即判定是否首次进入：不再等待状态读取 + 600ms 延迟，避免主界面闪现后突然被引导覆盖
    LaunchedEffect(Unit) {
        val finished = try { Prefs.onboardDone(vm.appContextForUi()).first() } catch (_: Throwable) { true }
        // 仅首次打开（未完成 / 未关闭过引导）自动进入；完成后不再自动弹出，设置页「新手引导」可手动重放
        if (!finished) {
            onboardStep = 0
            showOnboarding = true
        }
        onboardChecked = true
    }
    // 统一底部提示条：新提示会重置计时；ton 决定底色（普通深色 / 成功绿 / 失败红）
    LaunchedEffect(state.toastSeq) {
        val msg = state.toast ?: return@LaunchedEffect
        toastText = msg
        toastTone = state.toastTone
        delay(1600L)
        if (toastText == msg) toastText = null
    }

    // 系统返回键：优先关闭覆盖层，而不是直接退出面板
    BackHandler(enabled = confirmAction != 0) { confirmAction = 0 }
    BackHandler(enabled = showDiag) { showDiag = false }
    BackHandler(enabled = guideSection >= 0) { guideSection = -1 }
    BackHandler(enabled = showAbout && !showPrivacy) { showAbout = false }
    BackHandler(enabled = showPrivacy) {
        showPrivacy = false
        vm.toast(ctx.getString(R.string.dialog_closed_toast))
    }
    BackHandler(enabled = showRename) { showRename = false }
    BackHandler(enabled = showOnboarding) {
        if (onboardStep > 0) {
            onboardStep -= 1
        } else {
            showOnboarding = false
            vm.dismissOnboarding()
        }
    }

    // 每个标签页独立的滚动位置；页面常驻组合，切页不销毁、不丢状态
    val tabScrollStates = remember { List(Tabs.size) { ScrollState(0) } }

    // 二级页面（诊断 / 说明 / 关于 / 引导）隐藏底栏与模糊层，返回后恢复
    val isSecondary = showDiag || guideSection >= 0 || showAbout || showOnboarding

    // miuix 玻璃背景采样：layerBackdrop 记录页面内容，底栏玻璃采样并模糊（是否支持由 miuix 自带判断决定）
    val blurSupported = remember { isRuntimeShaderSupported() }
    val backdrop = rememberLayerBackdrop()

    // 底栏条目 / 回调去重：避免父级每次重组都让底栏重新组合
    val tabLabels = Tabs.map { stringResource(it.labelRes) }
    val navItems = remember(tabLabels) {
        Tabs.mapIndexed { index, def -> GlassNavigationItem(icon = def.icon, label = tabLabels[index]) }
    }
    val onSelectTab: (Int) -> Unit = remember(vm) { { index: Int -> vm.setTab(index) } }
    // 参考截图的选中胶囊：中性灰（浅色 10% 黑 / 深色 14% 白），按下略微加深
    val indicatorColor = if (t.isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.10f)
    val indicatorPressedColor = if (t.isDark) Color.White.copy(alpha = 0.24f) else Color.Black.copy(alpha = 0.17f)

    // 已访问过的页签保持常驻组合：切回时直接复用（滚动位置、输入、列表状态全部保留，零重建卡顿）
    val visitedTabs = remember { mutableSetOf(tab) }
    val composedTabs = remember(tab) {
        visitedTabs.add(tab)
        visitedTabs.toList()
    }

    // 稳定的页签回调（引用不变 → 非当前页不会因父级重组而无效重组）
    val onRequestPhonePermission: () -> Unit = remember(vm) { { vm.requestPhonePermission() } }
    val onOpenDiag: () -> Unit = remember { { showDiag = true } }
    val onRequestClearLogs: () -> Unit = remember { { confirmAction = 1 } }
    val onRequestClearHistory: () -> Unit = remember { { confirmAction = 2 } }
    val onGoEnableGlobalLog: () -> Unit = remember(vm, ctx) {
        {
            vm.setTab(2)
            vm.toast(ctx.getString(R.string.go_global_log_toast))
        }
    }
    val onRenameTile: () -> Unit = remember { { showRename = true } }
    val onOpenPrivacy: () -> Unit = remember { { showPrivacy = true } }
    val onOpenGuide: (Int) -> Unit = remember { { section: Int -> guideSection = section } }
    val onOpenAbout: () -> Unit = remember { { showAbout = true } }
    val onReplayOnboarding: () -> Unit = remember(vm) {
        {
            onboardStep = 0
            showOnboarding = true
            vm.toast(ctx.getString(R.string.guide_replay_toast))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(t.pageBg)
            .systemBarsPadding()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                // 采样区域包含不透明页面底色并排除底栏自身（底栏为同级后续节点）
                .layerBackdrop(backdrop)
                .background(t.pageBg)
        ) {
            if (!onboardChecked) {
                // 读取引导标记前的空白占位（仅显示页面底色 + 居中加载，见下方 loading 覆盖层）
            } else if (showDiag) {
                val report = diagReport
                DiagReportScreen(
                    text = report?.text.orEmpty(),
                    verdict = report?.verdict.orEmpty(),
                    degrade = report?.degrade.orEmpty(),
                    loading = report == null,
                    onClose = { showDiag = false },
                    onToast = { vm.toast(it) }
                )
            } else if (guideSection >= 0) {
                GuideDetailScreen(
                    section = guideSection,
                    onBack = { guideSection = -1 },
                    onCopyDial = {
                        copyText(vm.appContextForUi(), vm.appContextForUi().getString(R.string.dial_code))
                        vm.toast(dialCopiedMsg)
                    }
                )
            } else if (showAbout) {
                AboutScreen(
                    state = state,
                    onBack = { showAbout = false },
                    onOpenPrivacy = { showPrivacy = true }
                )
            } else {
                Box(Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .widthIn(max = Dim.contentMaxWidth)
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                    ) {
                        // 页头：标题 + 副标题 + 连接状态胶囊（右侧刷新 / 主题按钮已移除）
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Dim.pagePad, vertical = 8.dp)
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    stringResource(R.string.header_title),
                                    color = t.text,
                                    style = MiuixTheme.textStyles.title3,
                                    maxLines = 1
                                )
                                Spacer(Modifier.height(1.dp))
                                Text(
                                    stringResource(R.string.header_subtitle),
                                    color = t.text2,
                                    style = MiuixTheme.textStyles.footnote1,
                                    maxLines = 1
                                )
                            }
                            ConnChip(state.authState, state.writeDirect, state.shizukuInstalled)
                        }

                        // 内容区：已访问页签常驻组合，仅当前页可见并接收触摸
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            composedTabs.forEach { index ->
                                val active = index == tab
                                key(index) {
                                    // 非当前页冻结离开时的状态快照：后台页不随全局状态刷新而重组；
                                    // 置于底层（zIndex 0）+ 透明 + 清空语义，当前页（zIndex 1）独占触摸
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .zIndex(if (active) 1f else 0f)
                                            .graphicsLayer { alpha = if (active) 1f else 0f }
                                            .then(if (active) Modifier else Modifier.clearAndSetSemantics { })
                                    ) {
                                        TabPageContent(
                                            index = index,
                                            state = rememberTabState(state, active),
                                            vm = vm,
                                            scrollState = tabScrollStates[index],
                                            onRequestPhonePermission = onRequestPhonePermission,
                                            onOpenDiag = onOpenDiag,
                                            onRenameTile = onRenameTile,
                                            onOpenPrivacy = onOpenPrivacy,
                                            onOpenGuide = onOpenGuide,
                                            onOpenAbout = onOpenAbout,
                                            onReplayOnboarding = onReplayOnboarding,
                                            onRequestClearLogs = onRequestClearLogs,
                                            onRequestClearHistory = onRequestClearHistory,
                                            onGoEnableGlobalLog = onGoEnableGlobalLog
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 悬浮玻璃底栏：直接使用 miuix-glass 官方 GlassNavigationBar（内置磨砂玻璃、胶囊指示器与弹簧动画；
        // 高度 62dp → 内胶囊 62 - 2×3 = 56dp，外层全圆角 31dp，与参考截图一致；模糊不可用时回退为 surfaceContainer 填色）
        if (!isSecondary && onboardChecked) {
            GlassNavigationBar(
                items = navItems,
                selectedIndex = tab,
                onSelect = onSelectTab,
                backdrop = if (blurSupported) backdrop else null,
                selectedColor = MiuixTheme.colorScheme.primary,
                indicatorColor = indicatorColor,
                indicatorPressedColor = indicatorPressedColor,
                shape = TabNavShape,
                height = Dim.barHeight,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = Dim.barMargin)
            )
        }

        // 磁贴名弹窗
        if (showRename) {
            TileNameDialog(
                initial = state.tileLabel,
                onSave = { raw ->
                    val v = raw.trim().take(Prefs.TILE_LABEL_MAX)
                    vm.setTileLabel(v)
                    vm.requestSyncTile()
                    vm.toast(
                        vm.appContextForUi().getString(
                            if (v.isEmpty()) R.string.tile_name_empty_toast else R.string.tile_name_saved_toast
                        )
                    )
                    showRename = false
                },
                onCancel = {
                    showRename = false
                    vm.toast(ctx.getString(R.string.rename_cancel_toast))
                }
            )
        }

        // 清空日志 / 清空历史 二次确认弹窗
        if (confirmAction == 1) {
            ConfirmDialog(
                title = stringResource(R.string.confirm_clear_logs_title),
                message = stringResource(R.string.confirm_clear_logs_text),
                confirmText = stringResource(R.string.clear),
                onCancel = { confirmAction = 0 },
                onConfirm = {
                    confirmAction = 0
                    vm.clearLogs()
                }
            )
        } else if (confirmAction == 2) {
            ConfirmDialog(
                title = stringResource(R.string.confirm_clear_history_title),
                message = stringResource(R.string.confirm_clear_history_text),
                confirmText = stringResource(R.string.clear),
                onCancel = { confirmAction = 0 },
                onConfirm = {
                    confirmAction = 0
                    vm.clearHistory()
                }
            )
        }

        // 网络隐私协议
        if (showPrivacy) {
            PrivacyDialog(onClose = {
                showPrivacy = false
                vm.toast(ctx.getString(R.string.dialog_closed_toast))
            })
        }

        // 首次读取中 / 引导标记读取中：占位，避免先闪一帧「未授权 / 无卡」的默认态或主界面
        if ((!onboardChecked || !state.loaded) && !showDiag) {
            Box(
                modifier = Modifier.fillMaxSize().background(t.pageBg.copy(alpha = 0.78f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = t.primary, strokeWidth = 2.dp, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.height(10.dp))
                    Text(stringResource(R.string.loading_state), color = t.text2, style = AppText.desc)
                }
            }
        }

        // 全屏新手引导（仅首次打开自动进入）：软件介绍 → 隐私与声明 → 环境检查
        if (showOnboarding) {
            OnboardingGuide(
                state = state,
                step = onboardStep,
                onStepChange = { onboardStep = it },
                onClose = {
                    showOnboarding = false
                    vm.dismissOnboarding()
                },
                onFinish = {
                    showOnboarding = false
                    vm.finishOnboarding()
                },
                onRequestPhonePermission = onRequestPhonePermission,
                onRequestAuth = { vm.requestAuth() },
                onOpenShizuku = { vm.openShizuku() },
                onOpenShizukuDownload = { vm.openShizukuDownload() },
                onGrantWritePermission = { vm.regrantWritePerm() },
                onRefresh = { vm.refresh() },
                onToast = { vm.toast(it) }
            )
        }

        // 全局底部提示条（位于最上层，覆盖弹窗/独立页面）：普通深色 / 成功绿 / 失败红
        MiuixToastHost(
            text = toastText,
            tone = toastTone,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(
                    bottom = when {
                        showOnboarding -> 88.dp
                        isSecondary -> 28.dp
                        else -> 104.dp
                    }
                )
        )
    }
}

/**
 * 当前页直接读取最新状态；非当前页返回离开时冻结的快照，
 * 这样后台页既保留内部状态（remember / 滚动 / 输入），又不会随全局 UiState 刷新而重组。
 */
@Composable
private fun rememberTabState(state: UiState, active: Boolean): UiState {
    val frozen = remember { mutableStateOf(state) }
    if (active) {
        SideEffect { frozen.value = state }
        return state
    }
    return frozen.value
}

@Composable
private fun TabPageContent(
    index: Int,
    state: UiState,
    vm: PanelViewModel,
    scrollState: ScrollState,
    onRequestPhonePermission: () -> Unit,
    onOpenDiag: () -> Unit,
    onRenameTile: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenGuide: (Int) -> Unit,
    onOpenAbout: () -> Unit,
    onReplayOnboarding: () -> Unit,
    onRequestClearLogs: () -> Unit,
    onRequestClearHistory: () -> Unit,
    onGoEnableGlobalLog: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = Dim.pagePad, vertical = 4.dp)
            .padding(bottom = Dim.contentBottomPad),
        verticalArrangement = Arrangement.spacedBy(Dim.cardGap)
    ) {
        // 读取失败兜底提示
        val err = state.loadError
        if (err != null) {
            ErrorBanner(
                title = stringResource(R.string.load_failed_title),
                desc = stringResource(R.string.load_failed_desc, err),
                onRetry = { vm.refresh() }
            )
        }
        when (index) {
            0 -> SwitchTab(
                state = state,
                vm = vm,
                onRequestPhonePermission = onRequestPhonePermission
            )
            1 -> LogsTab(
                state = state,
                vm = vm,
                onOpenDiag = onOpenDiag,
                onRequestClearLogs = onRequestClearLogs,
                onRequestClearHistory = onRequestClearHistory,
                onGoEnableGlobalLog = onGoEnableGlobalLog
            )
            else -> SettingsTab(
                state = state,
                vm = vm,
                onRenameTile = onRenameTile,
                onOpenPrivacy = onOpenPrivacy,
                onOpenGuide = onOpenGuide,
                onOpenAbout = onOpenAbout,
                onReplayOnboarding = onReplayOnboarding
            )
        }
    }
}

@Composable
private fun ConnChip(auth: AuthState, writeDirect: Boolean, installed: Boolean) {
    val t = LocalTokens.current
    val waiting = auth == AuthState.WAITING
    val labelRes: Int
    val ok: Boolean
    when (auth) {
        AuthState.GRANTED -> { labelRes = R.string.conn_connected; ok = true }
        AuthState.WAITING -> { labelRes = R.string.conn_authing; ok = false }
        AuthState.TIMEOUT -> if (writeDirect) { labelRes = R.string.conn_direct; ok = true } else { labelRes = R.string.conn_timeout; ok = false }
        AuthState.NOT_RUNNING, AuthState.NOT_INSTALLED -> when {
            writeDirect -> { labelRes = R.string.conn_direct; ok = true }
            installed -> { labelRes = R.string.conn_not_running; ok = false }
            else -> { labelRes = R.string.conn_not_installed; ok = false }
        }
        AuthState.DENIED, AuthState.UNAUTHORIZED -> if (writeDirect) { labelRes = R.string.conn_direct; ok = true } else { labelRes = R.string.conn_unauth; ok = false }
    }
    val label = stringResource(labelRes)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(Dim.chipRadius))
            .background(if (ok) t.tagBg else t.chipPartialBg)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        if (waiting) {
            CircularProgressIndicator(Modifier.size(9.dp), strokeWidth = 1.5.dp, color = t.chipPartialFg)
        } else {
            Box(
                Modifier
                    .size(6.dp)
                    .clip(RoundedCornerShape(Dim.chipRadius))
                    .background(if (ok) t.tagFg else t.chipPartialFg)
            )
        }
        Spacer(Modifier.width(5.dp))
        Text(
            label,
            color = if (ok) t.tagFg else t.chipPartialFg,
            style = MiuixTheme.textStyles.footnote2,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun ErrorBanner(title: String, desc: String, onRetry: () -> Unit) {
    val t = LocalTokens.current
    CardBox {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppIconVector(Lucide.CircleAlert, t.chipPartialFg, 18.dp)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = t.text, style = AppText.subTitle)
                Spacer(Modifier.height(1.dp))
                Text(desc, color = t.text2, style = AppText.desc)
            }
            Spacer(Modifier.width(8.dp))
            SoftButton(stringResource(R.string.retry), onClick = onRetry)
        }
    }
}
