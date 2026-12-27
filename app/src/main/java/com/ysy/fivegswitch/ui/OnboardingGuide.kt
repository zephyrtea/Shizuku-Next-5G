package com.ysy.fivegswitch.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.composables.icons.lucide.Check
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.Settings
import com.composables.icons.lucide.ShieldCheck
import com.composables.icons.lucide.ToggleLeft
import com.composables.icons.lucide.X
import com.ysy.fivegswitch.R
import com.ysy.fivegswitch.data.AuthState
import com.ysy.fivegswitch.data.UiState

/**
 * 全屏新手引导（仅首次打开自动进入；设置页「新手引导」可手动重放）：
 * 0 软件介绍 → 1 隐私与声明 → 2 环境检查（全部所需权限项，已获取打勾 / 未获取打叉，点击条目跳转对应设置）。
 * 样式对齐参考截图：浅灰页面 + 居中大图标 / 标题 / 说明 + 白色圆角卡片 + 底部等宽「上一步 / 下一步」大按钮。
 */
private val GuideBlue = Color(0xFF4980F7)
private val GuideRed = Color(0xFFE5484D)
private val GuideCardRadius = 16.dp

@Composable
fun OnboardingGuide(
    state: UiState,
    step: Int,
    onStepChange: (Int) -> Unit,
    onClose: () -> Unit,
    onFinish: () -> Unit,
    onRequestPhonePermission: () -> Unit,
    onRequestAuth: () -> Unit,
    onOpenShizuku: () -> Unit,
    onGrantWritePermission: () -> Unit,
    onRefresh: () -> Unit,
    onToast: (String) -> Unit
) {
    val t = LocalTokens.current
    val ctx = LocalContext.current
    val page = step.coerceIn(0, 2)
    var privacyAgreed by remember { mutableStateOf(false) }
    val pageBg = if (t.isDark) t.pageBg else Color(0xFFF7F7F7)
    val cardBg = if (t.isDark) t.card else Color.White
    val cardModifier = if (t.isDark) Modifier.border(1.dp, t.cardStroke, RoundedCornerShape(GuideCardRadius)) else Modifier

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(pageBg)
            .semantics { contentDescription = "新手引导" }
    ) {
        Column(Modifier.fillMaxSize()) {
            // 顶部栏：第 1 页只有右上角关闭按钮；第 2 / 3 页左上角显示应用名 + 右上角关闭
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .padding(start = 16.dp, end = 12.dp)
            ) {
                if (page > 0) {
                    Text(
                        stringResource(R.string.app_name),
                        color = t.text,
                        style = AppText.subTitle.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                        maxLines = 1
                    )
                }
                Spacer(Modifier.weight(1f))
                GuideCloseButton(
                    desc = stringResource(R.string.guide_close),
                    onClick = onClose
                )
            }

            when (page) {
                0 -> IntroPage(modifier = Modifier.weight(1f))
                1 -> PrivacyPage(
                    modifier = Modifier.weight(1f),
                    cardBg = cardBg,
                    cardModifier = cardModifier,
                    agreed = privacyAgreed,
                    onToggleAgree = { privacyAgreed = !privacyAgreed }
                )
                else -> EnvCheckPage(
                    modifier = Modifier.weight(1f),
                    state = state,
                    cardBg = cardBg,
                    cardModifier = cardModifier,
                    onRequestPhonePermission = onRequestPhonePermission,
                    onRequestAuth = onRequestAuth,
                    onOpenShizuku = onOpenShizuku,
                    onGrantWritePermission = onGrantWritePermission,
                    onRefresh = onRefresh,
                    onOpenAppDetails = { openAppDetails(ctx, onToast) },
                    onOpenBatterySettings = { openBatterySettings(ctx, onToast) }
                )
            }

            // 底部按钮：等宽「上一步 / 下一步（完成）」，高度 50dp、圆角 16dp、左右 24dp
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 18.dp)
            ) {
                GuideNavButton(
                    text = stringResource(R.string.prev_step),
                    primary = false,
                    enabled = page > 0,
                    onClick = { onStepChange(page - 1) },
                    modifier = Modifier.weight(1f)
                )
                if (page < 2) {
                    // 下一步始终可点：隐私页未勾选同意时以提示条说明原因，避免按钮灰掉却无反馈
                    GuideNavButton(
                        text = stringResource(R.string.next_step),
                        primary = true,
                        enabled = true,
                        onClick = {
                            if (page == 1 && !privacyAgreed) {
                                onToast(ctx.getString(R.string.guide_privacy_need_agree))
                            } else {
                                onStepChange(page + 1)
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                } else {
                    GuideNavButton(
                        text = stringResource(R.string.guide_done),
                        primary = true,
                        enabled = true,
                        onClick = onFinish,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/** 第 1 页：软件介绍（大图标 + 居中标题 + 居中说明） */
@Composable
private fun IntroPage(modifier: Modifier = Modifier) {
    val t = LocalTokens.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 34.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.offset(y = (-18).dp)
        ) {
            AppIconVector(Lucide.ToggleLeft, t.text, 104.dp)
            Spacer(Modifier.height(30.dp))
            Text(
                stringResource(R.string.guide_step_intro_title),
                color = t.text,
                style = AppText.pageTitle.copy(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.guide_step_intro_desc),
                color = if (t.isDark) t.text2 else Color(0xFF7A7A7E),
                style = AppText.body.copy(fontSize = 14.sp, lineHeight = 22.sp),
                textAlign = TextAlign.Center
            )
        }
    }
}

/** 第 2 页：隐私与声明（可滚动声明卡片 + 同意勾选） */
@Composable
private fun PrivacyPage(
    modifier: Modifier = Modifier,
    cardBg: Color,
    cardModifier: Modifier,
    agreed: Boolean,
    onToggleAgree: () -> Unit
) {
    val t = LocalTokens.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
    ) {
        Spacer(Modifier.height(4.dp))
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            AppIconVector(Lucide.ShieldCheck, GuideBlue, 58.dp)
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.guide_step_privacy_title),
                color = t.text,
                style = AppText.pageTitle.copy(fontSize = 27.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.guide_step_privacy_desc),
                color = if (t.isDark) t.text2 else Color(0xFF7A7A7E),
                style = AppText.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(16.dp))
        // 声明正文卡片：高度随内容（上限 220dp），内部独立滚动；对齐参考图的紧凑卡片 + 下方留白
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 220.dp)
                .clip(RoundedCornerShape(GuideCardRadius))
                .background(cardBg)
                .then(cardModifier)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 14.dp)
        ) {
            Text(
                stringResource(R.string.guide_privacy_updated),
                color = if (t.isDark) t.text2 else Color(0xFF6F6F73),
                style = AppText.bodySmall.copy(fontSize = 13.sp, lineHeight = 19.sp)
            )
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.guide_privacy_body),
                color = if (t.isDark) t.text2 else Color(0xFF6F6F73),
                style = AppText.bodySmall.copy(fontSize = 13.sp, lineHeight = 21.sp)
            )
        }
        Spacer(Modifier.height(12.dp))
        // 同意勾选条
        val src = remember { MutableInteractionSource() }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .clip(RoundedCornerShape(GuideCardRadius))
                .background(cardBg)
                .then(cardModifier)
                .miuixClickable(role = Role.Checkbox, radius = GuideCardRadius, interactionSource = src, onClick = onToggleAgree)
                .padding(horizontal = 16.dp)
        ) {
            GuideCheckMark(checked = agreed)
            Spacer(Modifier.width(12.dp))
            Text(
                stringResource(R.string.guide_privacy_agree),
                color = t.text,
                style = AppText.rowTitle,
                maxLines = 1
            )
        }
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun GuideCheckMark(checked: Boolean) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (checked) GuideBlue else Color.Transparent)
            .then(if (checked) Modifier else Modifier.border(1.5.dp, Color(0xFFC9C9CE), CircleShape)),
        contentAlignment = Alignment.Center
    ) {
        if (checked) AppIconVector(Lucide.Check, Color.White, 14.dp)
    }
}

private data class GuidePermRow(
    val key: String,
    val title: String,
    val ok: Boolean,
    val missing: String?,
    val onClick: () -> Unit
)

/** 第 3 页：环境检查（权限 / 环境条目列表 + 重新检测） */
@Composable
private fun EnvCheckPage(
    modifier: Modifier = Modifier,
    state: UiState,
    cardBg: Color,
    cardModifier: Modifier,
    onRequestPhonePermission: () -> Unit,
    onRequestAuth: () -> Unit,
    onOpenShizuku: () -> Unit,
    onGrantWritePermission: () -> Unit,
    onRefresh: () -> Unit,
    onOpenAppDetails: () -> Unit,
    onOpenBatterySettings: () -> Unit
) {
    val t = LocalTokens.current
    val shInstalled = state.shizukuInstalled || state.shizukuVersion > 0
    val shRunning = state.shizukuRunning || state.shizukuVersion > 0 ||
        state.authState == AuthState.GRANTED || state.authState == AuthState.UNAUTHORIZED ||
        state.authState == AuthState.DENIED
    val shAuthOk = state.authState == AuthState.GRANTED

    val rows = listOf(
        GuidePermRow(
            key = "phone",
            title = stringResource(R.string.guide_perm_phone),
            ok = state.phonePermGranted,
            missing = if (state.phonePermGranted) null else stringResource(R.string.guide_perm_phone_missing),
            onClick = {
                if (state.phonePermGranted) onOpenAppDetails() else onRequestPhonePermission()
            }
        ),
        GuidePermRow(
            key = "shizuku_service",
            title = stringResource(R.string.guide_perm_shizuku_service),
            ok = shInstalled && shRunning,
            missing = when {
                shInstalled && shRunning -> null
                !shInstalled -> stringResource(R.string.guide_perm_shizuku_not_installed)
                else -> stringResource(R.string.guide_perm_shizuku_not_running)
            },
            onClick = onOpenShizuku
        ),
        GuidePermRow(
            key = "shizuku_auth",
            title = stringResource(R.string.guide_perm_shizuku_auth),
            ok = shAuthOk,
            missing = if (shAuthOk) null else stringResource(R.string.guide_perm_shizuku_auth_missing),
            onClick = { if (shAuthOk) onOpenShizuku() else onRequestAuth() }
        ),
        GuidePermRow(
            key = "write",
            title = stringResource(R.string.guide_perm_write),
            ok = state.writeDirect,
            missing = if (state.writeDirect) null else stringResource(R.string.guide_perm_write_missing),
            onClick = { if (state.writeDirect) onOpenAppDetails() else onGrantWritePermission() }
        ),
        GuidePermRow(
            key = "battery",
            title = stringResource(R.string.guide_perm_battery),
            ok = state.batteryExempt,
            missing = if (state.batteryExempt) null else stringResource(R.string.guide_perm_battery_missing),
            onClick = onOpenBatterySettings
        )
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
    ) {
        Spacer(Modifier.height(2.dp))
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            AppIconVector(Lucide.Settings, GuideBlue, 56.dp)
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.guide_step_check_title),
                color = t.text,
                style = AppText.pageTitle.copy(fontSize = 27.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold),
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(10.dp))
            Text(
                stringResource(R.string.guide_step_check_desc),
                color = if (t.isDark) t.text2 else Color(0xFF7A7A7E),
                style = AppText.body.copy(fontSize = 14.sp, lineHeight = 20.sp),
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(16.dp))
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
        ) {
            rows.forEach { row ->
                PermCard(
                    title = row.title,
                    missing = row.missing,
                    ok = row.ok,
                    cardBg = cardBg,
                    cardModifier = cardModifier,
                    onClick = row.onClick
                )
            }
            // 重新检测：浅灰底大圆角按钮（onRefresh 自带「正在刷新 → 刷新成功/失败」提示条反馈）
            val src = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .pressScale(src)
                    .clip(RoundedCornerShape(GuideCardRadius))
                    .background(if (t.isDark) t.badgeBg else Color(0xFFF0F0F0))
                    .miuixClickable(role = Role.Button, radius = GuideCardRadius, interactionSource = src) {
                        onRefresh()
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    stringResource(R.string.guide_recheck),
                    color = if (t.isDark) t.text else Color(0xFF303030),
                    style = AppText.button
                )
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun PermCard(
    title: String,
    missing: String?,
    ok: Boolean,
    cardBg: Color,
    cardModifier: Modifier,
    onClick: () -> Unit
) {
    val t = LocalTokens.current
    val src = remember { MutableInteractionSource() }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(src)
            .clip(RoundedCornerShape(GuideCardRadius))
            .background(cardBg)
            .then(cardModifier)
            .miuixClickable(role = Role.Button, radius = GuideCardRadius, interactionSource = src, onClick = onClick)
            .padding(horizontal = 17.dp, vertical = 16.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = t.text,
                style = AppText.rowTitle.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            )
            if (missing != null) {
                Spacer(Modifier.height(3.dp))
                Text(
                    missing,
                    color = if (t.isDark) t.text2 else Color(0xFF8A8A8E),
                    style = AppText.desc.copy(fontSize = 12.sp, lineHeight = 17.sp)
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        if (ok) {
            AppIconVector(Lucide.Check, GuideBlue, 20.dp)
        } else {
            AppIconVector(Lucide.X, GuideRed, 20.dp)
        }
    }
}

@Composable
private fun GuideCloseButton(desc: String, onClick: () -> Unit) {
    val t = LocalTokens.current
    Box(
        modifier = Modifier
            .size(44.dp)
            .clip(CircleShape)
            .miuixClickable(role = Role.Button, radius = 22.dp, onClick = onClick)
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center
    ) {
        AppIconVector(Lucide.X, t.text, 22.dp)
    }
}

@Composable
private fun GuideNavButton(
    text: String,
    primary: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val t = LocalTokens.current
    val src = remember { MutableInteractionSource() }
    val bg = when {
        primary && enabled -> GuideBlue
        t.isDark -> t.badgeBg.copy(alpha = if (enabled) 1f else 0.55f)
        else -> Color(0xFFF0F0F0)
    }
    val fg = when {
        primary && enabled -> Color.White
        enabled -> if (t.isDark) t.text else Color(0xFF303030)
        else -> if (t.isDark) t.text3.copy(alpha = 0.45f) else Color(0xFFC9C9CE)
    }
    Box(
        modifier = modifier
            .height(50.dp)
            .pressScale(src)
            .clip(RoundedCornerShape(GuideCardRadius))
            .background(bg)
            .miuixClickable(
                enabled = enabled,
                role = Role.Button,
                radius = GuideCardRadius,
                interactionSource = src,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text,
            color = fg,
            style = AppText.button.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
            softWrap = false
        )
    }
}

/** 跳转应用详情页（权限 / 电池优化兜底） */
private fun openAppDetails(ctx: Context, onToast: (String) -> Unit) {
    try {
        ctx.startActivity(
            Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (_: Throwable) {
        onToast(ctx.getString(R.string.open_settings_failed))
    }
}

/** 打开系统电池优化列表页，失败时回退应用详情页 */
private fun openBatterySettings(ctx: Context, onToast: (String) -> Unit) {
    val opened = try {
        ctx.startActivity(
            Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        true
    } catch (_: Throwable) {
        false
    }
    if (opened) {
        onToast(ctx.getString(R.string.opening_battery_settings_toast))
    } else {
        openAppDetails(ctx, onToast)
    }
}
