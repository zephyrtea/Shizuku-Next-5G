package com.ysy.fivegswitch.ui

import android.content.Intent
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.ShieldCheck
import com.composables.icons.lucide.Smartphone
import com.composables.icons.lucide.X
import com.ysy.fivegswitch.R
import com.ysy.fivegswitch.data.AuthState
import com.ysy.fivegswitch.data.OnboardingState
import com.ysy.fivegswitch.data.UiState

@Composable
fun OnboardingOverlay(
    state: UiState,
    initialStep: Int,
    onStepChange: (Int) -> Unit,
    onClose: () -> Unit,
    onFinish: () -> Unit,
    onRequestAuth: () -> Unit,
    onToast: (String) -> Unit
) {
    val t = LocalTokens.current
    val ctx = LocalContext.current
    var step by remember { mutableIntStateOf(initialStep.coerceIn(0, 2)) }
    var dialed by remember { mutableStateOf(false) }
    val dialCodeText = stringResource(R.string.dial_code)
    val dialCopiedMsg = stringResource(R.string.dial_code_copied)
    val stepChanged by rememberUpdatedState(onStepChange)
    // 把当前步骤回传给宿主（返回键暂缓时保存的步骤与当前页一致）
    LaunchedEffect(step) { stepChanged(step) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(t.scrim)
            .semantics { contentDescription = "首次设置引导" }
            .padding(18.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 400.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(Dim.dialogRadius))
                .background(t.card)
                .then(if (t.isDark) Modifier.border(1.dp, t.cardStroke, RoundedCornerShape(Dim.dialogRadius)) else Modifier)
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Chip(stringResource(R.string.guide_progress_fmt, step + 1), ChipKind.ACCENT2)
                Spacer(Modifier.weight(1f))
                GuideCloseButton(
                    desc = stringResource(R.string.guide_close),
                    onClick = onClose
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(OnboardingState.title(step), color = t.text, style = AppText.pageTitle)
            Spacer(Modifier.height(6.dp))

            when (step) {
                OnboardingState.STEP_DETECT -> {
                    // 「是否安装」与「服务是否运行」分开判断：已安装但服务未启动时不再误报未检测到 Shizuku
                    val installed = state.shizukuInstalled || state.shizukuVersion > 0
                    val running = state.shizukuRunning || state.shizukuVersion > 0 ||
                        state.authState == AuthState.GRANTED || state.authState == AuthState.UNAUTHORIZED
                    Text(stringResource(R.string.step1_desc), color = t.text2, style = AppText.bodySmall)
                    Spacer(Modifier.height(8.dp))
                    StepLine(
                        when {
                            installed && state.shizukuVersion > 0 -> stringResource(R.string.step1_line_installed, state.shizukuVersion)
                            installed -> stringResource(R.string.step1_line_installed_nover)
                            else -> stringResource(R.string.step1_line_not_installed)
                        },
                        installed
                    )
                    StepLine(
                        stringResource(if (running) R.string.step1_line_binder else R.string.step1_line_binder_bad),
                        running
                    )
                    StepLine(
                        stringResource(if (state.authState == AuthState.GRANTED) R.string.step1_line_granted else R.string.step1_line_ungranted),
                        state.authState == AuthState.GRANTED
                    )
                    StepLine(
                        stringResource(if (state.writeDirect) R.string.step1_line_direct_ok else R.string.step1_line_direct_none),
                        state.writeDirect
                    )
                }
                OnboardingState.STEP_AUTH -> {
                    Text(stringResource(R.string.step2_desc), color = t.text2, style = AppText.bodySmall)
                    Spacer(Modifier.height(10.dp))
                    if (state.authState == AuthState.GRANTED) {
                        StepLine(stringResource(R.string.step2_granted), true)
                    } else {
                        PrimaryButton(
                            text = if (state.authState == AuthState.DENIED) stringResource(R.string.auth_retry) else stringResource(R.string.auth_go),
                            enabled = state.authState != AuthState.WAITING,
                            iconVector = Lucide.ShieldCheck,
                            onClick = { onRequestAuth() },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                OnboardingState.STEP_DIAL -> {
                    Text(stringResource(R.string.step3_desc), color = t.text2, style = AppText.bodySmall)
                    Spacer(Modifier.height(10.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(Dim.smallRadius))
                            .background(t.logBg)
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            stringResource(R.string.dial_code),
                            color = t.logOk,
                            style = AppText.pageTitle,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SoftButton(
                            text = stringResource(R.string.copy_dial_code),
                            iconVector = Lucide.Copy,
                            onClick = {
                                copyText(ctx, dialCodeText)
                                onToast(dialCopiedMsg)
                            },
                            modifier = Modifier.weight(1f)
                        )
                        SoftButton(
                            text = stringResource(R.string.step3_dial),
                            iconVector = Lucide.Smartphone,
                            onClick = {
                                try {
                                    ctx.startActivity(Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:*#*#54638#*#*")))
                                    dialed = true
                                    onToast(ctx.getString(R.string.dialing_toast))
                                } catch (_: Throwable) {
                                    onToast(ctx.getString(R.string.dial_failed_toast))
                                }
                            },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    StepLine(stringResource(if (dialed) R.string.step3_state_dialed else R.string.step3_state_hint), dialed)
                }
            }

            Spacer(Modifier.height(14.dp))
            // 页码圆点
            Row(horizontalArrangement = Arrangement.Center, modifier = Modifier.fillMaxWidth()) {
                for (i in 0 until OnboardingState.TOTAL) {
                    Box(
                        Modifier
                            .padding(horizontal = 3.dp)
                            .size(if (i == step) 8.dp else 6.dp)
                            .clip(CircleShape)
                            .background(if (i == step) t.primary else t.btnBg)
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (step > 0) {
                    NeutralButton(
                        text = stringResource(R.string.prev_step),
                        onClick = {
                            step--
                            onToast(ctx.getString(R.string.step_prev_toast))
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (step < 2) {
                    PrimaryButton(
                        text = stringResource(R.string.next_step),
                        onClick = {
                            step++
                            onToast(ctx.getString(R.string.step_next_fmt, OnboardingState.title(step)))
                        },
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    PrimaryButton(
                        text = stringResource(R.string.finish_setup),
                        iconVector = Lucide.Check,
                        onClick = onFinish,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/** 引导弹窗右上角关闭按钮：30dp 圆角方形淡灰底 + 16dp X 图标 */
@Composable
private fun GuideCloseButton(desc: String, onClick: () -> Unit) {
    val t = LocalTokens.current
    val src = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(30.dp)
            .pressScale(src)
            .clip(RoundedCornerShape(Dim.smallRadius))
            .background(t.badgeBg)
            .miuixClickable(role = Role.Button, radius = Dim.smallRadius, interactionSource = src, onClick = onClick)
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center
    ) {
        AppIconVector(Lucide.X, t.text2, 16.dp)
    }
}

@Composable
private fun StepLine(text: String, ok: Boolean) {
    val t = LocalTokens.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 3.dp)) {
        AuthStatusIcon(granted = ok, size = 15.dp)
        Spacer(Modifier.width(7.dp))
        Text(text, color = t.text2, style = AppText.bodySmall)
    }
}
