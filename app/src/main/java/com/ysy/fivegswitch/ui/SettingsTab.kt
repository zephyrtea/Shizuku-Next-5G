package com.ysy.fivegswitch.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.composables.icons.lucide.Sun
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.BookOpen
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.Compass
import com.composables.icons.lucide.EyeOff
import com.composables.icons.lucide.FileClock
import com.composables.icons.lucide.Hash
import com.composables.icons.lucide.Info
import com.composables.icons.lucide.Layers
import com.composables.icons.lucide.MessageCircle
import com.composables.icons.lucide.RefreshCw
import com.composables.icons.lucide.RotateCcw
import com.composables.icons.lucide.ShieldCheck
import com.composables.icons.lucide.Tag
import com.composables.icons.lucide.ToggleLeft
import com.ysy.fivegswitch.BuildConfig
import com.ysy.fivegswitch.Prefs
import com.ysy.fivegswitch.R
import com.ysy.fivegswitch.data.AuthState
import com.ysy.fivegswitch.data.UiState
import com.ysy.fivegswitch.data.UpdateChecker
import com.ysy.fivegswitch.data.UpdateDownloader
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 写权限上次自授时间展示格式（按线程复用，避免每次重组新建 SimpleDateFormat） */
private val GRANT_TIME_FMT = ThreadLocal.withInitial { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }

/** 当前安装包构建时间（yyyyMMdd），设置页页脚与关于页共用 */
private fun buildTimeOf(ctx: Context): String = try {
    val p = ctx.packageManager.getApplicationInfo(ctx.packageName, 0)
    val file = java.io.File(p.sourceDir)
    SimpleDateFormat("yyyyMMdd", Locale.getDefault()).format(Date(file.lastModified()))
} catch (_: Throwable) { "20261224" }

@Composable
fun SettingsTab(
    state: UiState,
    vm: PanelViewModel,
    onRenameTile: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenGuide: (Int) -> Unit,
    onOpenAbout: () -> Unit,
    onReplayOnboarding: () -> Unit
) {
    val t = LocalTokens.current
    val ctx = LocalContext.current
    val copiedMsg = stringResource(R.string.copied)
    val defaultTile = stringResource(R.string.tile_default_label)
    val tileName = state.tileLabel.ifEmpty { defaultTile }
    val buildTime = remember { buildTimeOf(ctx) }
    val scope = rememberCoroutineScope()
    // 检查更新：进行中防重入；有新版时先弹「更新日志」底部弹窗，确认后切换为下载进度弹窗
    var checkingUpdate by remember { mutableStateOf(false) }
    var updateAvailable by remember { mutableStateOf<UpdateChecker.Result.Newer?>(null) }
    var downloadInfo by remember { mutableStateOf<UpdateChecker.Result.Newer?>(null) }
    // 下载进度：0..1；总大小未知时为 null（进度条走不确定动画）
    var downloadProgress by remember { mutableStateOf<Float?>(0f) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    // 当前下载连接（取消时主动断开，避免阻塞在网络读取上）
    val updateConn = remember { arrayOfNulls<HttpURLConnection>(1) }
    DisposableEffect(Unit) {
        onDispose {
            downloadJob?.cancel()
            try { updateConn[0]?.disconnect() } catch (_: Throwable) {}
            updateConn[0] = null
        }
    }
    // 问题反馈：后台整理诊断信息并生成 Issues 链接，防止重复点击
    var feedbackPreparing by remember { mutableStateOf(false) }
    // 全局日志未开启时，点「问题反馈」先弹提示（写入步骤日志仅记录在全局日志中）
    var showFeedbackLogPrompt by remember { mutableStateOf(false) }
    BackHandler(enabled = showFeedbackLogPrompt) { showFeedbackLogPrompt = false }
    // 恢复默认设置二次确认
    var showResetConfirm by remember { mutableStateOf(false) }
    BackHandler(enabled = showResetConfirm) { showResetConfirm = false }
    val launchFeedback: () -> Unit = {
        if (!feedbackPreparing) {
            feedbackPreparing = true
            scope.launch {
                val payload = try { vm.buildFeedbackPayloadOffMain() } catch (_: Throwable) { null }
                feedbackPreparing = false
                if (payload == null) {
                    vm.toastError(ctx.getString(R.string.feedback_build_failed))
                } else {
                    val (url, clip) = payload
                    // 跳转前先复制完整反馈内容（标题 + 模板 + 诊断信息）：部分 GitHub 客户端不会带入 URL 里的正文，可直接粘贴
                    copyText(ctx, clip)
                    if (openInBrowser(ctx, url)) {
                        vm.toast(ctx.getString(R.string.feedback_opening_copied))
                    } else {
                        // 无可用浏览器：已复制到剪贴板，用户可手动粘贴到 GitHub 提交
                        vm.toastError(ctx.getString(R.string.feedback_copied_fallback))
                    }
                }
            }
        }
    }
    val footerLine1 = stringResource(R.string.footer_line1, BuildConfig.VERSION_NAME, buildTime)
    // 页脚第二行按真实运行环境动态生成（不再写死 Shizuku v13 / Android 17）
    val footerLine2 = run {
        val sh = when {
            state.shizukuVersion > 0 -> stringResource(R.string.footer_sh_running_fmt, state.shizukuVersion)
            state.shizukuInstalled -> stringResource(R.string.footer_sh_not_running)
            else -> stringResource(R.string.footer_sh_not_installed)
        }
        val writeMode = stringResource(if (state.forceAllLayers) R.string.write_layer_all else R.string.write_layer_mask)
        val align = if (state.alignMask) stringResource(R.string.align_suffix) else ""
        "$sh · Android ${android.os.Build.VERSION.RELEASE} (API ${android.os.Build.VERSION.SDK_INT}) · $writeMode$align"
    }
    val grantSummary = run {
        if (state.writeDirect) {
            if (state.grantMsg.isNotBlank() && state.grantLastAt > 0) stringResource(R.string.write_perm_summary_direct_last, state.grantMsg)
            else stringResource(R.string.write_perm_summary_direct)
        } else if (state.grantLastAt > 0) {
            val time = GRANT_TIME_FMT.get()!!.format(Date(state.grantLastAt))
            val tail = if (state.grantCooldownRemainMs > 0) {
                stringResource(
                    R.string.write_perm_cooldown_fmt,
                    state.grantCooldownRemainMs / 3600000L,
                    (state.grantCooldownRemainMs % 3600000L) / 60000L
                )
            } else stringResource(R.string.write_perm_can_retry)
            stringResource(
                R.string.write_perm_summary_shell_attempted,
                time,
                stringResource(if (state.grantLastOk) R.string.write_perm_ok else R.string.write_perm_fail),
                tail
            )
        } else stringResource(R.string.write_perm_summary_shell_none)
    }

    Column(verticalArrangement = Arrangement.spacedBy(Dim.cardGap)) {
        // 外观
        SectionTitle(stringResource(R.string.set_appearance))
        CardBox {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                val items = listOf(
                    Prefs.THEME_FOLLOW to stringResource(R.string.theme_follow),
                    Prefs.THEME_LIGHT to stringResource(R.string.theme_light),
                    Prefs.THEME_DARK to stringResource(R.string.theme_dark)
                )
                items.forEach { (mode, label) ->
                    val sel = state.themeMode == mode
                    val src = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(Dim.btnHeight)
                            .pressScale(src)
                            .clip(RoundedCornerShape(Dim.btnRadius))
                            .background(if (sel) t.btnPrimary else t.btnBg)
                            .miuixClickable(role = Role.Tab, radius = Dim.btnRadius, interactionSource = src) {
                            vm.setTheme(mode)
                            vm.toast(ctx.getString(R.string.theme_changed_fmt, label))
                        },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label,
                            color = if (sel) Color.White else t.text2,
                            style = AppText.label,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(stringResource(R.string.set_theme_desc), color = t.text3, style = AppText.desc)
        }

        // 磁贴与写入（release 包不显示故障注入块）
        SectionTitle(stringResource(R.string.set_write))
        CardBox {
            ArrowRow(
                title = stringResource(R.string.write_perm_title),
                summary = grantSummary,
                iconVector = Lucide.ShieldCheck,
                onClick = { vm.regrantWritePerm() }
            )
            ThinDivider()
            ArrowRow(
                title = stringResource(R.string.tile_name_title),
                summary = tileName,
                iconVector = Lucide.Tag,
                onClick = onRenameTile
            )
            ThinDivider()
            // 磁贴点击方式：按配置 / 总开关 / 仅卡 1 / 仅卡 2
            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                Text(
                    stringResource(R.string.tile_mode_title),
                    color = t.text,
                    style = AppText.body,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    stringResource(R.string.tile_mode_desc),
                    color = t.text3,
                    style = AppText.desc
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    val modes = listOf(
                        Prefs.TILE_MODE_CONFIG to stringResource(R.string.tile_mode_config_short),
                        Prefs.TILE_MODE_MASTER to stringResource(R.string.tile_mode_master_short),
                        Prefs.TILE_MODE_SLOT0 to stringResource(R.string.tile_mode_slot0_short),
                        Prefs.TILE_MODE_SLOT1 to stringResource(R.string.tile_mode_slot1_short)
                    )
                    modes.forEach { (mode, label) ->
                        val sel = state.tileMode == mode
                        val src = remember(mode) { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(32.dp)
                                .pressScale(src)
                                .clip(RoundedCornerShape(Dim.smallRadius))
                                .background(if (sel) t.tagBg else t.btnBg)
                                .miuixClickable(role = Role.Tab, radius = Dim.smallRadius, interactionSource = src) {
                                    vm.setTileMode(mode)
                                    vm.toast(ctx.getString(R.string.tile_mode_saved))
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                label,
                                color = if (sel) t.tagFg else t.text2,
                                style = AppText.label,
                                fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
            ThinDivider()
            SwitchRow(
                checked = state.forceAllLayers,
                title = stringResource(R.string.force_all_layers),
                desc = stringResource(R.string.force_all_desc),
                onToggle = { vm.setForceAll(it) },
                iconVector = Lucide.Layers
            )
            ThinDivider()
            SwitchRow(
                checked = state.alignMask,
                title = stringResource(R.string.align_mask_title),
                desc = stringResource(R.string.align_mask_desc),
                onToggle = { vm.setAlignMask(it) },
                iconVector = Lucide.ToggleLeft
            )
            ThinDivider()
            SwitchRow(
                checked = state.globalLog,
                title = stringResource(R.string.global_log),
                desc = stringResource(R.string.global_log_desc),
                onToggle = { vm.setGlobalLog(it) },
                iconVector = Lucide.FileClock
            )
            ThinDivider()
            SwitchRow(
                checked = state.hideBackground,
                title = stringResource(R.string.hide_background),
                desc = stringResource(R.string.hide_background_desc),
                onToggle = { vm.setHideBackground(it) },
                iconVector = Lucide.EyeOff
            )
            if (BuildConfig.DEBUG) {
                ThinDivider()
                Spacer(Modifier.height(4.dp))
                SwitchRow(
                    checked = state.injectFail,
                    title = stringResource(R.string.inject_fail),
                    desc = stringResource(R.string.inject_hint),
                    onToggle = {
                        vm.setInjectFail(it)
                        vm.toast(ctx.getString(if (it) R.string.inject_fail_on_toast else R.string.inject_fail_off_toast))
                    }
                )
                val codes = listOf(255, 3, 4, 1, -1)
                val codeDescs = listOf(
                    R.string.inject_code_desc_255,
                    R.string.inject_code_desc_3,
                    R.string.inject_code_desc_4,
                    R.string.inject_code_desc_1,
                    R.string.inject_code_desc_m1
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    codes.forEach { code ->
                        val sel = state.injectCode == code
                        val src = remember(code) { MutableInteractionSource() }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                                .pressScale(src)
                                .clip(RoundedCornerShape(Dim.smallRadius))
                                .background(if (sel) t.tagBg else t.btnBg)
                                .miuixClickable(radius = Dim.smallRadius, interactionSource = src) {
                                    vm.setInjectCode(code)
                                    vm.toast(ctx.getString(R.string.inject_code_selected_fmt, code))
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                code.toString(),
                                color = if (sel) t.tagFg else t.text2,
                                style = AppText.label,
                                fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal
                            )
                        }
                    }
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    stringResource(
                        R.string.inject_current,
                        state.injectCode,
                        stringResource(codeDescs[codes.indexOf(state.injectCode).coerceAtLeast(0)])
                    ),
                    color = t.tagFg,
                    style = AppText.caption
                )
            }
        }

        // 磁贴外观预览：与 NrTileService 渲染规则一致（标题 / 副标题 / 激活态）
        CardBox {
            Text(
                stringResource(R.string.tile_preview_title),
                color = t.text,
                style = AppText.body,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(2.dp))
            Text(
                stringResource(R.string.tile_preview_desc),
                color = t.text3,
                style = AppText.desc
            )
            Spacer(Modifier.height(10.dp))
            val preview = tilePreview(state)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .background(if (preview.active) t.primary else t.btnBg),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "5G",
                        color = if (preview.active) Color.White else t.text2,
                        style = AppText.label,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        tileName,
                        color = t.text,
                        style = AppText.body,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(1.dp))
                    Text(
                        preview.subtitle,
                        color = if (preview.active) t.primary else t.text3,
                        style = AppText.caption,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
            }
        }

        // 引导与说明
        SectionTitle(stringResource(R.string.group_guide))
        CardBox {
            ArrowRow(
                title = stringResource(R.string.battery_title),
                summary = stringResource(if (state.batteryExempt) R.string.battery_desc_exempt else R.string.battery_desc_not_exempt),
                iconVector = Lucide.Sun,
                onClick = {
                    // 打开系统「电池优化」列表页（不是应用详情页），返回后刷新状态以更新豁免文案
                    val opened = openBatteryOptimizationPage(ctx) || openAppDetailsPage(ctx)
                    if (opened) vm.toast(ctx.getString(R.string.opening_battery_settings_toast))
                    else vm.toastError(ctx.getString(R.string.open_settings_failed))
                }
            )
            ThinDivider()
            ArrowRow(
                title = stringResource(R.string.guide_onboarding),
                summary = stringResource(R.string.guide_onboarding_hint),
                iconVector = Lucide.Compass,
                onClick = onReplayOnboarding
            )
            ThinDivider()
            ArrowRow(
                title = stringResource(GuideSections.titles[GuideSections.USAGE]),
                summary = stringResource(GuideSections.hints[GuideSections.USAGE]),
                iconVector = Lucide.BookOpen,
                onClick = { onOpenGuide(GuideSections.USAGE) }
            )
            ThinDivider()
            ArrowRow(
                title = stringResource(GuideSections.titles[GuideSections.ERRCODE]),
                summary = stringResource(GuideSections.hints[GuideSections.ERRCODE]),
                iconVector = Lucide.Hash,
                onClick = { onOpenGuide(GuideSections.ERRCODE) }
            )
        }

        // 关于
        SectionTitle(stringResource(R.string.group_about))
        CardBox {
            ArrowRow(
                title = stringResource(R.string.check_update_title),
                summary = if (checkingUpdate) stringResource(R.string.check_update_checking)
                else stringResource(R.string.check_update_summary, BuildConfig.VERSION_NAME),
                iconVector = Lucide.RefreshCw,
                onClick = {
                    if (!checkingUpdate) {
                        checkingUpdate = true
                        scope.launch {
                            val result = try {
                                withContext(Dispatchers.IO) { UpdateChecker.checkLatest(BuildConfig.VERSION_NAME) }
                            } catch (_: Throwable) {
                                UpdateChecker.Result.NetworkError("网络异常，请稍后重试")
                            }
                            checkingUpdate = false
                            when (result) {
                                is UpdateChecker.Result.Newer -> updateAvailable = result
                                is UpdateChecker.Result.Latest ->
                                    vm.toastSuccess(ctx.getString(R.string.check_update_latest, result.currentVersion))
                                is UpdateChecker.Result.NetworkError ->
                                    vm.toastError(ctx.getString(R.string.check_update_network_error, result.reason))
                                is UpdateChecker.Result.HttpError ->
                                    if (result.code == 403 || result.code == 429) {
                                        vm.toastError(ctx.getString(R.string.check_update_rate_limited))
                                    } else {
                                        vm.toastError(ctx.getString(R.string.check_update_http_error, result.code))
                                    }
                                is UpdateChecker.Result.ParseError ->
                                    vm.toastError(ctx.getString(R.string.check_update_parse_error))
                            }
                        }
                    }
                }
            )
            ThinDivider()
            ArrowRow(
                title = stringResource(R.string.feedback_title),
                summary = if (feedbackPreparing) stringResource(R.string.feedback_preparing)
                else stringResource(R.string.feedback_summary),
                iconVector = Lucide.MessageCircle,
                onClick = {
                    if (!feedbackPreparing) {
                        if (state.globalLog) launchFeedback()
                        else showFeedbackLogPrompt = true
                    }
                }
            )
            ThinDivider()
            ArrowRow(
                title = stringResource(R.string.set_about),
                summary = stringResource(R.string.set_about_summary),
                iconVector = Lucide.Info,
                onClick = onOpenAbout
            )
        }

        // 恢复默认设置（二次确认后重置可选项；日志 / 历史 / 引导标记不受影响）
        CardBox {
            ArrowRow(
                title = stringResource(R.string.reset_settings_title),
                summary = stringResource(R.string.reset_settings_summary),
                iconVector = Lucide.RotateCcw,
                onClick = { showResetConfirm = true }
            )
        }

        // 发现新版本：底部「更新日志」BottomSheet；点「下载并安装」后切换为「正在下载」BottomSheet，完成后调起系统安装器
        updateAvailable?.let { info ->
            UpdateLogSheet(
                info = info,
                onCancel = { updateAvailable = null },
                onInstall = {
                    updateAvailable = null
                    if (info.apkUrl.isBlank()) {
                        vm.toastError(ctx.getString(R.string.update_no_apk))
                    } else {
                        downloadInfo = info
                        downloadProgress = 0f
                        downloadJob?.cancel()
                        try { updateConn[0]?.disconnect() } catch (_: Throwable) {}
                        updateConn[0] = null
                        val apkName = info.apkName.ifBlank { "shizuku-next-5g-update.apk" }
                            .replace(Regex("[^A-Za-z0-9._-]"), "_")
                        var job: Job? = null
                        job = scope.launch {
                            try {
                                // 统一下载到 Download/双卡5G开关/（MediaStore），全新完整下载、不续传；取消 / 失败自动清理
                                val apkUri = withContext(Dispatchers.IO) {
                                    UpdateDownloader.download(
                                        ctx = ctx.applicationContext,
                                        url = info.apkUrl,
                                        destName = apkName,
                                        expectedSize = info.apkSize,
                                        onConnection = { updateConn[0] = it }
                                    ) { done, total ->
                                        val frac = if (total > 0L) (done.toFloat() / total).coerceIn(0f, 1f) else null
                                        withContext(Dispatchers.Main) { downloadProgress = frac }
                                    }
                                }
                                if (downloadJob === job) {
                                    downloadInfo = null
                                    vm.toast(ctx.getString(R.string.update_download_done_toast))
                                    if (!installDownloadedApk(ctx, apkUri)) {
                                        vm.toastError(ctx.getString(R.string.update_install_failed))
                                    }
                                }
                            } catch (ce: CancellationException) {
                                // 用户取消 / 退出：下载器已删除未完成的 MediaStore 记录与文件，不弹错误提示
                                throw ce
                            } catch (e: UpdateDownloader.InvalidApkException) {
                                currentCoroutineContext().ensureActive()
                                if (downloadJob === job) {
                                    downloadInfo = null
                                    vm.toastError(ctx.getString(R.string.update_apk_invalid))
                                }
                            } catch (e: UpdateDownloader.DownloadException) {
                                currentCoroutineContext().ensureActive()
                                if (downloadJob === job) {
                                    downloadInfo = null
                                    vm.toastError(ctx.getString(R.string.update_download_failed, e.reason))
                                }
                            } catch (e: Throwable) {
                                currentCoroutineContext().ensureActive()
                                if (downloadJob === job) {
                                    downloadInfo = null
                                    vm.toastError(ctx.getString(R.string.update_download_failed, "网络异常，请稍后重试"))
                                }
                            } finally {
                                // 旧任务收尾时不覆盖新任务写入的全局引用，避免取消后立刻重试产生竞态
                                if (downloadJob === job) {
                                    try { updateConn[0]?.disconnect() } catch (_: Throwable) {}
                                    updateConn[0] = null
                                    downloadJob = null
                                }
                            }
                        }
                        downloadJob = job
                    }
                }
            )
        }
        // 下载进度 BottomSheet：取消即中断下载、清理 Download/双卡5G开关/ 中的未完成文件并停留在设置页
        downloadInfo?.let { info ->
            UpdateDownloadSheet(
                version = info.latestVersion,
                progress = downloadProgress,
                onCancel = {
                    downloadJob?.cancel()
                    downloadJob = null
                    try { updateConn[0]?.disconnect() } catch (_: Throwable) {}
                    updateConn[0] = null
                    downloadInfo = null
                    vm.toast(ctx.getString(R.string.update_download_cancelled))
                }
            )
        }

        // 全局日志未开启提示：可先开启全局日志再反馈，或不开启直接反馈
        if (showFeedbackLogPrompt) {
            FeedbackLogPromptDialog(
                onDismiss = { showFeedbackLogPrompt = false },
                onOpenAnyway = {
                    showFeedbackLogPrompt = false
                    launchFeedback()
                },
                onEnableAndOpen = {
                    showFeedbackLogPrompt = false
                    vm.setGlobalLog(true)
                    launchFeedback()
                }
            )
        }

        // 恢复默认设置二次确认弹窗（独立 Dialog 窗口，覆盖底栏与滚动内容）
        if (showResetConfirm) {
            Dialog(
                onDismissRequest = { showResetConfirm = false },
                properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
            ) {
                ConfirmDialog(
                    title = stringResource(R.string.reset_settings_confirm_title),
                    message = stringResource(R.string.reset_settings_confirm_text),
                    confirmText = stringResource(R.string.reset_settings_confirm),
                    onCancel = { showResetConfirm = false },
                    onConfirm = {
                        showResetConfirm = false
                        vm.resetSettings()
                    }
                )
            }
        }

        // 版本页脚
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Dim.smallRadius))
                .miuixClickable(radius = Dim.smallRadius) {
                    copyText(ctx, footerLine1)
                    vm.toast(copiedMsg)
                }
                .padding(vertical = 10.dp)
        ) {
            Text(footerLine1, color = t.text3, style = AppText.caption)
            Spacer(Modifier.height(2.dp))
            Text(
                footerLine2,
                color = t.text3,
                style = AppText.caption
            )
        }
    }
}

/** 问题反馈前提示：全局日志未开启时说明诊断能力边界，可一键开启后再反馈或直接反馈（独立 Dialog 窗口，覆盖底栏与滚动内容） */
@Composable
private fun FeedbackLogPromptDialog(
    onDismiss: () -> Unit,
    onOpenAnyway: () -> Unit,
    onEnableAndOpen: () -> Unit
) {
    val t = LocalTokens.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(t.scrim)
                .tapSink(onClick = onDismiss),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .padding(horizontal = 32.dp)
                    .fillMaxWidth()
                    .widthIn(max = 340.dp)
                    .clip(RoundedCornerShape(Dim.dialogRadius))
                    .background(t.card)
                    .then(if (t.isDark) Modifier.border(1.dp, t.cardStroke, RoundedCornerShape(Dim.dialogRadius)) else Modifier)
                    .tapSink()
                    .padding(20.dp)
            ) {
                Text(
                    stringResource(R.string.feedback_log_prompt_title),
                    color = t.text,
                    style = AppText.dialogTitle,
                    maxLines = 1,
                    softWrap = false
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.feedback_log_prompt_msg),
                    color = t.text2,
                    style = AppText.body
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    FeedbackPromptAction(
                        text = stringResource(R.string.feedback_log_open_anyway),
                        bg = t.badgeBg,
                        fg = t.text2,
                        onClick = onOpenAnyway,
                        modifier = Modifier.weight(1f)
                    )
                    FeedbackPromptAction(
                        text = stringResource(R.string.feedback_log_enable_and_open),
                        bg = t.primary,
                        fg = Color.White,
                        onClick = onEnableAndOpen,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun FeedbackPromptAction(
    text: String,
    bg: Color,
    fg: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val src = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .heightIn(min = 44.dp)
            .pressScale(src)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .miuixClickable(role = Role.Button, radius = 12.dp, interactionSource = src, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = fg, style = AppText.button, maxLines = 1, softWrap = false)
    }
}

/**
 * 关于应用独立页（纯信息页）：机型 / 磁贴名 / 版本 / 运行环境 / 隐私协议 / 开源许可。
 * 反馈能力已统一合并至设置页「问题反馈」单一入口（打开 GitHub Issues 并自动带入模板与诊断信息），
 * 不再在此页重复提供「反馈模板」按钮，避免同一能力两处入口、文案与诊断字段不一致。
 */
@Composable
fun AboutScreen(
    state: UiState,
    onBack: () -> Unit,
    onOpenPrivacy: () -> Unit
) {
    val t = LocalTokens.current
    val ctx = LocalContext.current
    val defaultTile = stringResource(R.string.tile_default_label)
    val tileName = state.tileLabel.ifEmpty { defaultTile }
    val buildTime = remember { buildTimeOf(ctx) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(t.pageBg),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = Dim.contentMaxWidth)
                .padding(horizontal = Dim.pagePad, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                IconActionButton(
                    iconVector = Lucide.ChevronLeft,
                    contentDesc = stringResource(R.string.guide_back),
                    onClick = onBack,
                    size = 32.dp,
                    iconSize = 16.dp
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    stringResource(R.string.set_about),
                    color = t.text,
                    style = AppText.pageTitle,
                    modifier = Modifier.weight(1f),
                    maxLines = 1
                )
            }
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(Dim.cardGap)
            ) {
                CardBox {
                    InfoRow(
                        label = stringResource(R.string.about_device_label),
                        value = stringResource(R.string.about_device_fmt, android.os.Build.MANUFACTURER, android.os.Build.MODEL)
                    )
                    ThinDivider()
                    InfoRow(
                        label = stringResource(R.string.about_tile_label),
                        value = tileName
                    )
                    ThinDivider()
                    InfoRow(
                        label = stringResource(R.string.about_version_label),
                        value = stringResource(R.string.about_version_fmt, BuildConfig.VERSION_NAME, buildTime, BuildConfig.VERSION_CODE)
                    )
                    ThinDivider()
                    InfoRow(
                        label = stringResource(R.string.about_env_label),
                        value = stringResource(R.string.about_env_fmt, state.shizukuVersion, android.os.Build.VERSION.RELEASE, android.os.Build.VERSION.SDK_INT)
                    )
                    ThinDivider()
                    InfoRow(
                        label = stringResource(R.string.about_privacy_label),
                        value = stringResource(R.string.about_privacy_value),
                        valueColor = t.tagFg,
                        onClick = onOpenPrivacy
                    )
                    ThinDivider()
                    InfoRow(
                        label = stringResource(R.string.about_license_label),
                        value = stringResource(R.string.about_license_value)
                    )
                }
            }
        }
    }
}

/** 网络隐私协议弹窗（miuix 居中圆角对话框，24dp 圆角，正文可滚动） */
@Composable
fun PrivacyDialog(onClose: () -> Unit) {
    val t = LocalTokens.current
    val privacyDesc = stringResource(R.string.privacy_title)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(t.scrim)
            .tapSink(onClick = onClose)
            .semantics { contentDescription = privacyDesc },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(Dim.dialogRadius))
                .background(t.card)
                .then(if (t.isDark) Modifier.border(1.dp, t.cardStroke, RoundedCornerShape(Dim.dialogRadius)) else Modifier)
                .tapSink()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIconVector(Lucide.ShieldCheck, t.tagFg, 18.dp)
                Spacer(Modifier.width(7.dp))
                Text(stringResource(R.string.privacy_title), color = t.text, style = AppText.dialogTitle)
            }
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    stringResource(R.string.privacy_body),
                    color = t.text2,
                    style = AppText.bodySmall
                )
            }
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                text = stringResource(R.string.close),
                onClick = onClose,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

private data class TilePreview(val subtitle: String, val active: Boolean)

/**
 * 磁贴外观预览：与 NrTileService.render 使用同一套判定（可写性 → 双卡状态 → 激活态 / 副标题），
 * 不额外发起读取，直接由面板当前状态推导。
 */
@Composable
private fun tilePreview(state: UiState): TilePreview {
    val alive = state.shizukuRunning || state.shizukuVersion > 0 ||
        state.authState == AuthState.GRANTED ||
        state.authState == AuthState.WAITING ||
        state.authState == AuthState.DENIED ||
        state.authState == AuthState.UNAUTHORIZED
    val writable = state.writeDirect || (alive && state.authState == AuthState.GRANTED)
    if (!writable) {
        return TilePreview(
            stringResource(if (!alive) R.string.tile_state_not_conn else R.string.tile_state_unauth),
            false
        )
    }
    // 与磁贴一致：仅统计有有效 subId 的卡
    val all = listOf(state.slot0, state.slot1).filter { it.present && it.subId > 0 }
    val states = all.filter { it.state >= 0 }
    val onList = states.filter { it.state == 1 }
    if (all.isEmpty() || states.isEmpty() || (states.size < all.size && onList.isEmpty())) {
        return TilePreview(stringResource(R.string.tile_state_unknown), false)
    }
    val subtitle = when {
        states.size == all.size && states.size == 2 && onList.size == 2 -> stringResource(R.string.tile_state_both_on)
        onList.size == 1 -> stringResource(if (onList[0].slot == 0) R.string.tile_state_s0_on else R.string.tile_state_s1_on)
        states.size < all.size -> stringResource(R.string.tile_state_unknown)
        else -> stringResource(R.string.tile_state_off)
    }
    return TilePreview(subtitle, onList.isNotEmpty())
}
