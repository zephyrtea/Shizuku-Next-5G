package com.ysy.fivegswitch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.CircleAlert
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.ExternalLink
import com.composables.icons.lucide.Lock
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Plane
import com.composables.icons.lucide.RefreshCw
import com.composables.icons.lucide.RotateCcw
import com.composables.icons.lucide.ShieldCheck
import com.composables.icons.lucide.WifiOff
import com.composables.icons.lucide.X
import com.ysy.fivegswitch.R
import com.ysy.fivegswitch.data.AuthState
import com.ysy.fivegswitch.data.ChipState
import com.ysy.fivegswitch.data.MasterState
import com.ysy.fivegswitch.data.SlotUi
import com.ysy.fivegswitch.data.UiState
import com.ysy.fivegswitch.fiveg.FiveG

@Composable
fun SwitchTab(
    state: UiState,
    vm: PanelViewModel,
    onRequestPhonePermission: () -> Unit
) {
    val t = LocalTokens.current
    val ctx = LocalContext.current
    val writing = state.writing
    val busy = writing != null
    val granted = state.authState == AuthState.GRANTED
    // 已获 WRITE_SECURE_SETTINGS 直写权限时，即使 Shizuku 未连接也可走「仅写源头键」降级路径
    val writable = granted || state.writeDirect
    val canWrite = writable && !busy && !state.aircraftMode && !state.noSim && !state.bothUnsupported && state.master != MasterState.UNKNOWN
    val dialCopiedMsg = stringResource(R.string.dial_code_copied)
    val dialCode = stringResource(R.string.dial_code)

    Column(verticalArrangement = Arrangement.spacedBy(Dim.cardGap)) {
        // 顶部提示条：仅保留一个状态图标（已授权 ✓ / 未授权 !），点按复制拨号代码
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(Dim.cardRadius))
                .background(if (writable) t.tagBg else t.chipPartialBg)
                .miuixClickable(radius = Dim.cardRadius) {
                    copyText(ctx, dialCode)
                    vm.toast(dialCopiedMsg)
                }
                .padding(horizontal = 10.dp, vertical = 8.dp)
        ) {
            AuthStatusIcon(
                granted = writable,
                size = 16.dp,
                unauthorizedTint = t.chipPartialFg
            )
            Spacer(Modifier.width(7.dp))
            val raw = stringResource(
                when {
                    granted -> R.string.tip_authed
                    writable -> R.string.tip_direct
                    else -> R.string.tip_unauthed
                }
            )
            val fg = if (writable) t.tagFg else t.chipPartialFg
            val tipText = buildAnnotatedString {
                val idx = raw.indexOf(dialCode)
                if (idx >= 0) {
                    append(raw.substring(0, idx))
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = fg)) {
                        append(dialCode)
                    }
                    append(raw.substring(idx + dialCode.length))
                } else {
                    append(raw)
                }
            }
            Text(tipText, color = fg, style = AppText.bodySmall)
        }

        // 离线提示（顶部提示区域，明确告知不影响本地切换）
        if (state.offline) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Dim.cardRadius))
                    .background(t.btnBg)
                    .padding(horizontal = 10.dp, vertical = 7.dp)
            ) {
                AppIconVector(Lucide.WifiOff, t.text2, 14.dp)
                Spacer(Modifier.width(7.dp))
                Text(stringResource(R.string.offline_hint), color = t.text2, style = AppText.desc)
            }
        }

        // 电话权限按需申请条（未授予时出现）
        if (!state.phonePermGranted) {
            CardBox {
                Row(verticalAlignment = Alignment.Top) {
                    AppIconVector(Lucide.Lock, t.chipPartialFg, 16.dp, Modifier.padding(top = 2.dp))
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.perm_title),
                            color = t.text,
                            style = AppText.subTitle
                        )
                        Spacer(Modifier.height(1.dp))
                        Text(
                            stringResource(R.string.perm_desc),
                            color = t.text2,
                            style = AppText.desc
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    SoftButton(
                        text = stringResource(R.string.perm_grant),
                        iconVector = Lucide.ShieldCheck,
                        onClick = onRequestPhonePermission
                    )
                }
            }
        }

        // Shizuku 授权条：等待中显示加载（8 秒超时）；超时后停止加载并提示重试，保留去授权按钮；
        // 未授权时展示 binder / 授权 / 直写三层状态，并提供打开 Shizuku、复制启动命令的一键引导
        if (state.authState != AuthState.GRANTED) {
            CardBox {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIconVector(Lucide.CircleAlert, t.chipPartialFg, 16.dp)
                        Spacer(Modifier.width(7.dp))
                        Text(
                            when (state.authState) {
                                AuthState.WAITING -> stringResource(R.string.auth_waiting)
                                AuthState.TIMEOUT -> stringResource(R.string.auth_timeout)
                                AuthState.DENIED -> stringResource(R.string.auth_denied)
                                AuthState.NOT_INSTALLED -> if (writable) stringResource(R.string.auth_direct_not_installed) else stringResource(R.string.auth_not_installed)
                                AuthState.NOT_RUNNING -> if (writable) stringResource(R.string.auth_direct_missing) else stringResource(R.string.auth_missing)
                                else -> if (writable) stringResource(R.string.auth_direct_unauthorized) else stringResource(R.string.auth_missing)
                            },
                            color = t.text,
                            style = AppText.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        if (state.authState == AuthState.WAITING) {
                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = t.primary)
                        } else {
                            SoftButton(
                                text = if (state.authState == AuthState.DENIED) stringResource(R.string.auth_retry) else stringResource(R.string.auth_go),
                                iconVector = Lucide.ShieldCheck,
                                onClick = { vm.requestAuth() }
                            )
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                    val layers = listOf(
                        stringResource(if (state.shizukuRunning) R.string.layer_binder_ok else R.string.layer_binder_bad),
                        stringResource(if (granted) R.string.layer_auth_ok else R.string.layer_auth_bad),
                        stringResource(if (state.writeDirect) R.string.layer_direct_ok else R.string.layer_direct_bad)
                    ).joinToString(" · ")
                    Text(layers, color = t.text3, style = AppText.caption)
                    if (state.authState != AuthState.WAITING) {
                        Spacer(Modifier.height(6.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (state.shizukuInstalled) {
                                GhostButton(
                                    text = stringResource(R.string.open_shizuku),
                                    iconVector = Lucide.ExternalLink,
                                    onClick = { vm.openShizuku() },
                                    color = t.primary,
                                    compact = true
                                )
                            } else {
                                // 未安装 Shizuku：给出下载引导（系统浏览器打开官方发布页），安装后回来授权即可
                                GhostButton(
                                    text = stringResource(R.string.get_shizuku),
                                    iconVector = Lucide.ExternalLink,
                                    onClick = { vm.openShizukuDownload() },
                                    color = t.primary,
                                    compact = true
                                )
                            }
                            GhostButton(
                                text = stringResource(R.string.copy_start_cmd),
                                iconVector = Lucide.Copy,
                                onClick = { vm.copyStartCommand() },
                                color = t.primary,
                                compact = true
                            )
                        }
                    }
                }
            }
        }

        // 总开关卡
        CardBox {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            stringResource(R.string.master_title),
                            color = t.text,
                            style = AppText.cardTitle
                        )
                        Spacer(Modifier.width(6.dp))
                        Chip(
                            text = when (state.master) {
                                MasterState.ALL_ON -> stringResource(R.string.master_all_on)
                                MasterState.ALL_OFF -> stringResource(R.string.master_all_off)
                                MasterState.PARTIAL -> stringResource(R.string.chip_partial)
                                MasterState.SINGLE_ON -> stringResource(R.string.master_single_on)
                                MasterState.SINGLE_OFF -> stringResource(R.string.master_single_off)
                                MasterState.NO_AVAILABLE -> stringResource(
                                    if (state.noSim) R.string.chip_nosim else R.string.chip_unsupported
                                )
                                MasterState.UNKNOWN -> stringResource(R.string.chip_unknown)
                            },
                            kind = when (state.master) {
                                MasterState.PARTIAL -> ChipKind.PARTIAL
                                MasterState.ALL_ON, MasterState.SINGLE_ON -> ChipKind.ON
                                else -> ChipKind.OFF
                            }
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                    val s0 = state.slot0
                    val s1 = state.slot1
                    val subIds = buildList {
                        if (s0.subId > 0) add(s0.subId.toString())
                        if (s1.subId > 0) add(s1.subId.toString())
                    }.joinToString(" / ").ifEmpty { "-" }
                    Text(
                        when {
                            state.noSim -> stringResource(R.string.master_subtitle_nosim)
                            state.bothUnsupported -> stringResource(R.string.master_subtitle_unsupported)
                            state.master == MasterState.UNKNOWN -> stringResource(R.string.master_subtitle_unknown)
                            else -> stringResource(
                                R.string.master_subtitle_fmt,
                                FiveG.txt(s0.state),
                                FiveG.txt(s1.state),
                                subIds
                            )
                        },
                        color = t.text2,
                        style = AppText.desc
                    )
                }
                Spacer(Modifier.width(8.dp))
                TriStateSwitch(
                    state = when (state.master) {
                        MasterState.ALL_ON, MasterState.SINGLE_ON -> ThreeState.ON
                        MasterState.PARTIAL -> ThreeState.PARTIAL
                        else -> ThreeState.OFF
                    },
                    enabled = canWrite,
                    stateDescription = when (state.master) {
                        MasterState.PARTIAL -> stringResource(R.string.chip_partial)
                        MasterState.ALL_ON, MasterState.SINGLE_ON -> stringResource(R.string.chip_on)
                        MasterState.UNKNOWN -> stringResource(R.string.chip_unknown)
                        else -> stringResource(R.string.chip_off)
                    },
                    onToggle = { vm.toggleMaster() }
                )
            }

            // 未检测到 SIM 卡时隐藏「未检测到 SIM 卡…」规则提示文字（判断逻辑与开关功能不变）
            if (!state.noSim) {
                Spacer(Modifier.height(8.dp))
                ThinDivider()
                Spacer(Modifier.height(8.dp))
                Text(
                    text = when {
                        state.aircraftMode -> stringResource(R.string.link_rule_flight)
                        state.bothUnsupported -> stringResource(R.string.link_rule_noboth)
                        state.master == MasterState.SINGLE_ON || state.master == MasterState.SINGLE_OFF -> stringResource(R.string.link_rule_partial)
                        else -> stringResource(R.string.link_rule)
                    },
                    color = t.text3,
                    style = AppText.desc
                )
            }

            // 写入进度条 + 中止
            if (writing != null) {
                Spacer(Modifier.height(9.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.writing_progress_fmt, writing.current, writing.total, writing.slotName, writing.subId),
                        color = t.text2,
                        style = AppText.desc,
                        modifier = Modifier.weight(1f)
                    )
                    GhostButton(
                        text = stringResource(R.string.abort),
                        iconVector = Lucide.X,
                        onClick = { vm.abortWrite() },
                        color = if (t.isDark) Color(0xFFF0A49C) else Color(0xFFA3362E),
                        compact = true
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "${writing.percent}%",
                        color = t.primary,
                        style = AppText.label,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.height(5.dp))
                LinearProgressIndicator(
                    progress = { writing.percent / 100f },
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(Dim.chipRadius)),
                    color = t.primary,
                    trackColor = t.btnBg
                )
            }
        }

        // 不同步修复条（总开关卡下方独立条）
        val desync = state.desync
        if (desync != null && !busy) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Dim.cardRadius))
                    .background(t.chipPartialBg)
                    .padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp)
            ) {
                AppIconVector(Lucide.RotateCcw, t.chipPartialFg, 14.dp)
                Spacer(Modifier.width(7.dp))
                Text(
                    stringResource(R.string.desync_fmt, desync.slotName, desync.uiText, desync.readMask),
                    color = t.chipPartialFg,
                    style = AppText.desc,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(6.dp))
                GhostButton(
                    text = stringResource(R.string.sync_actual),
                    iconVector = Lucide.RefreshCw,
                    onClick = { vm.syncActual() },
                    color = t.chipPartialFg,
                    compact = true
                )
            }
        }

        // 空态提示条：「未检测到 SIM 卡」不再展示文字，仅在飞行模式 / 双卡均不支持时提示
        // （SIM 判断逻辑、总开关、卡 1 / 卡 2 卡片与功能均保持不变）
        if (state.aircraftMode || state.bothUnsupported) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Dim.cardRadius))
                    .background(t.btnBg)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                AppIconVector(
                    vector = if (state.aircraftMode) Lucide.Plane else Lucide.CircleAlert,
                    tint = t.text2,
                    size = 14.dp
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    if (state.aircraftMode) stringResource(R.string.empty_flight_title) else stringResource(R.string.empty_noboth_title),
                    color = t.text2,
                    style = AppText.desc
                )
            }
        }

        // 卡 1 / 卡 2
        SlotCard(state.slot0, writable, busy, vm)
        SlotCard(state.slot1, writable, busy, vm)
    }
}

@Composable
private fun SlotCard(slot: SlotUi, writable: Boolean, busy: Boolean, vm: PanelViewModel) {
    val t = LocalTokens.current
    val known = slot.state == 0 || slot.state == 1
    val enabled = writable && !busy && slot.available && slot.chip != ChipState.READ_ONLY && slot.chip != ChipState.UNKNOWN && known
    val subText = when {
        !slot.present -> stringResource(R.string.slot_subtitle_nosim)
        slot.chip == ChipState.UNSUPPORTED ->
            stringResource(R.string.slot_subtitle_unsupported, if (slot.subId > 0) slot.subId else 0)
        slot.carrier.isBlank() -> stringResource(R.string.slot_subtitle_nocarrier, slot.subId, stringResource(R.string.slot_nr_bit))
        else -> stringResource(
            R.string.slot_subtitle_fmt,
            slot.carrier,
            slot.subId,
            stringResource(R.string.slot_nr_bit)
        )
    }
    CardBox {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(RoundedCornerShape(Dim.smallRadius))
                    .background(if (enabled) t.tagBg else t.btnBg),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "${slot.slot + 1}",
                    color = if (enabled) t.tagFg else t.text3,
                    style = AppText.label
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (slot.slot == 0) stringResource(R.string.slot0_title) else stringResource(R.string.slot1_title),
                        color = if (enabled) t.text else t.text3,
                        style = AppText.cardTitle,
                        maxLines = 1
                    )
                    Spacer(Modifier.width(6.dp))
                    val chipText = when (slot.chip) {
                        ChipState.ON -> stringResource(R.string.chip_on)
                        ChipState.OFF -> stringResource(R.string.chip_off)
                        ChipState.UNSUPPORTED -> stringResource(R.string.chip_unsupported)
                        ChipState.NO_SIM -> stringResource(R.string.chip_nosim)
                        ChipState.NO_SERVICE -> stringResource(R.string.chip_noservice)
                        ChipState.READ_ONLY -> stringResource(R.string.chip_readonly)
                        ChipState.UNKNOWN -> stringResource(R.string.chip_unknown)
                    }
                    Chip(chipText, chipKindOf(slot.chip))
                }
                Spacer(Modifier.height(3.dp))
                Text(subText, color = t.text2, style = AppText.desc, maxLines = 2)
            }
            Spacer(Modifier.width(8.dp))
            TriStateSwitch(
                state = if (slot.state == 1) ThreeState.ON else ThreeState.OFF,
                enabled = enabled,
                stateDescription = when (slot.state) {
                    1 -> stringResource(R.string.chip_on)
                    0 -> stringResource(R.string.chip_off)
                    else -> stringResource(R.string.chip_unknown)
                },
                onToggle = { vm.toggleSlot(slot.slot) }
            )
        }
    }
}
