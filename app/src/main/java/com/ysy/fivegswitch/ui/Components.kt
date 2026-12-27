package com.ysy.fivegswitch.ui

import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius as DrawCorner
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.ChevronRight
import com.composables.icons.lucide.CircleAlert
import com.composables.icons.lucide.CircleCheck
import com.composables.icons.lucide.Lucide
import com.ysy.fivegswitch.R
import com.ysy.fivegswitch.data.ChipState
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * miuix 风格柔和按压指示：按压缩放 + 低透明度覆盖层（浅色 20/255，深色 36/255），
 * 松手后以弹簧回落，不使用夸张动画。
 */
class SoftIndication(
    private val color: Color,
    private val cornerRadius: Dp,
    private val pressAlpha: Float
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode =
        SoftIndicationNode(interactionSource, color, cornerRadius, pressAlpha)

    override fun equals(other: Any?): Boolean = other is SoftIndication &&
        other.color == color && other.cornerRadius == cornerRadius && other.pressAlpha == pressAlpha

    override fun hashCode(): Int = ((color.hashCode() * 31 + cornerRadius.hashCode()) * 31 + pressAlpha.hashCode())
}

private class SoftIndicationNode(
    private val interactionSource: InteractionSource,
    private val color: Color,
    private val cornerRadius: Dp,
    private val pressAlpha: Float
) : Modifier.Node(), DrawModifierNode {
    private val alpha = Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> alpha.animateTo(1f, Motion.press)
                    is PressInteraction.Release, is PressInteraction.Cancel -> alpha.animateTo(0f, Motion.press)
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        val a = alpha.value
        if (a > 0.001f) {
            drawRoundRect(
                color = color.copy(alpha = color.alpha * pressAlpha * a),
                cornerRadius = DrawCorner(cornerRadius.toPx(), cornerRadius.toPx()),
                size = size
            )
        }
    }
}

/**
 * 只拦截点击、不绘制任何按压指示的透明拦截层。
 * 用于弹窗遮罩（点空白关闭）与弹窗卡片（阻止点击穿透到遮罩）：
 * 原先用 miuixClickable 会在按下 / 开始滑动时给整块区域叠一层黑色按压蒙层，
 * 上下滑动可滚动内容（如更新日志、隐私协议）时卡片忽暗忽亮、像亮度在跳，故改为无指示的 clickable。
 */
@Composable
fun Modifier.tapSink(onClick: () -> Unit = {}): Modifier = this.clickable(
    interactionSource = remember { MutableInteractionSource() },
    indication = null,
    onClick = onClick
)

/** 带防重复点击（450ms 节流）与柔和按压反馈的点击修饰符 */
@Composable
fun Modifier.miuixClickable(
    enabled: Boolean = true,
    role: Role? = null,
    radius: Dp = Dim.smallRadius,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    onClick: () -> Unit
): Modifier {
    val t = LocalTokens.current
    val currentOnClick by rememberUpdatedState(onClick)
    val guard = remember { longArrayOf(0L) }
    val indication = remember(t.isDark, radius) {
        SoftIndication(
            color = if (t.isDark) Color.White else Color.Black,
            cornerRadius = radius,
            pressAlpha = if (t.isDark) 0.14f else 0.08f
        )
    }
    return this.clickable(
        enabled = enabled,
        role = role,
        interactionSource = interactionSource,
        indication = indication
    ) {
        val now = SystemClock.elapsedRealtime()
        if (now - guard[0] >= Motion.CLICK_GUARD_MS) {
            guard[0] = now
            currentOnClick()
        }
    }
}

/** 按压缩放反馈（miuix SinkFeedback 风格，0.97） */
@Composable
fun Modifier.pressScale(interactionSource: MutableInteractionSource): Modifier {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) Motion.PRESS_SCALE else 1f,
        animationSpec = Motion.press,
        label = "pressScale"
    )
    return this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/** lucide 线性图标（全应用唯一图标来源） */
@Composable
fun AppIconVector(
    vector: ImageVector,
    tint: Color,
    size: Dp = Dim.iconSize,
    modifier: Modifier = Modifier
) {
    Icon(
        imageVector = vector,
        contentDescription = null,
        tint = tint,
        modifier = modifier.size(size)
    )
}

/**
 * 全局统一的「授权状态」图标（唯一入口，所有页面复用）：
 *  - 已授权：lucide 圆形对勾（灰阶层级，tint = onBackgroundVariant）
 *  - 未授权 / 降级：lucide 圆形感叹号（tint = text3，可传 unauthorizedTint 适配底色）
 */
@Composable
fun AuthStatusIcon(
    granted: Boolean,
    size: Dp = 15.dp,
    modifier: Modifier = Modifier,
    unauthorizedTint: Color? = null
) {
    val t = LocalTokens.current
    AppIconVector(
        vector = if (granted) Lucide.CircleCheck else Lucide.CircleAlert,
        tint = if (granted) t.statusOk else (unauthorizedTint ?: t.text3),
        size = size,
        modifier = modifier
    )
}

/** 圆角白卡片：miuix Card，16dp 圆角、内边距 12dp、无描边、无阴影 */
@Composable
fun CardBox(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(horizontal = Dim.cardPadH, vertical = Dim.cardPadV),
    content: @Composable ColumnScope.() -> Unit
) {
    val t = LocalTokens.current
    Card(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = Dim.cardRadius,
        insideMargin = padding,
        colors = CardDefaults.defaultColors(color = t.card)
    ) {
        Column(content = content)
    }
}

@Composable
fun Chip(text: String, kind: ChipKind = ChipKind.OFF, modifier: Modifier = Modifier) {
    val t = LocalTokens.current
    val (bg, fg) = when (kind) {
        ChipKind.ON -> t.chipOnBg to t.chipOnFg
        ChipKind.PARTIAL -> t.chipPartialBg to t.chipPartialFg
        ChipKind.OFF -> t.chipOffBg to t.chipOffFg
        ChipKind.ACCENT2 -> t.card2Bg to t.card2Fg
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(Dim.chipRadius))
            .background(bg)
            .padding(horizontal = 7.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = fg,
            style = AppText.chip,
            maxLines = 1
        )
    }
}

enum class ChipKind { ON, PARTIAL, OFF, ACCENT2 }

fun chipKindOf(state: ChipState): ChipKind = when (state) {
    ChipState.ON -> ChipKind.ON
    else -> ChipKind.OFF
}

@Composable
private fun ButtonContent(
    text: String,
    color: Color,
    iconVector: ImageVector?,
    iconTint: Color = color,
    iconSize: Dp = 16.dp
) {
    if (iconVector != null) {
        AppIconVector(iconVector, iconTint, iconSize)
        Spacer(Modifier.width(5.dp))
    }
    Text(text = text, color = color, style = AppText.button, maxLines = 1)
}

@Composable
fun PrimaryButton(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconVector: ImageVector? = null
) {
    val t = LocalTokens.current
    val src = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .heightIn(min = Dim.btnHeight)
            .pressScale(src)
            .clip(RoundedCornerShape(Dim.btnRadius))
            .background(if (enabled) t.btnPrimary else t.btnPrimary.copy(alpha = 0.38f))
            .miuixClickable(enabled = enabled, role = Role.Button, radius = Dim.btnRadius, interactionSource = src, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ButtonContent(text, Color.White.copy(alpha = if (enabled) 1f else 0.7f), iconVector)
    }
}

@Composable
fun SoftButton(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconVector: ImageVector? = null
) {
    val t = LocalTokens.current
    val src = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .heightIn(min = Dim.btnHeight)
            .pressScale(src)
            .clip(RoundedCornerShape(Dim.btnRadius))
            .background(if (enabled) t.btnSoftBg else t.btnSoftBg.copy(alpha = 0.45f))
            .miuixClickable(enabled = enabled, role = Role.Button, radius = Dim.btnRadius, interactionSource = src, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        ButtonContent(text, if (enabled) t.btnSoftFg else t.btnSoftFg.copy(alpha = 0.45f), iconVector)
    }
}

@Composable
fun NeutralButton(
    text: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val t = LocalTokens.current
    val src = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .heightIn(min = Dim.btnHeight)
            .pressScale(src)
            .clip(RoundedCornerShape(Dim.btnRadius))
            .background(if (enabled) t.btnBg else t.btnBg.copy(alpha = 0.45f))
            .miuixClickable(enabled = enabled, role = Role.Button, radius = Dim.btnRadius, interactionSource = src, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, color = if (enabled) t.text else t.text3, style = AppText.button, maxLines = 1)
    }
}

/** 轻量文字按钮，可选前置 lucide 图标 */
@Composable
fun GhostButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color? = null,
    enabled: Boolean = true,
    iconVector: ImageVector? = null,
    compact: Boolean = false
) {
    val t = LocalTokens.current
    val src = remember { MutableInteractionSource() }
    val fg = (color ?: t.text2).let { if (enabled) it else it.copy(alpha = 0.4f) }
    Row(
        modifier = modifier
            .heightIn(min = if (compact) 28.dp else Dim.btnHeight)
            .pressScale(src)
            .clip(RoundedCornerShape(Dim.smallRadius))
            .miuixClickable(enabled = enabled, role = Role.Button, radius = Dim.smallRadius, interactionSource = src, onClick = onClick)
            .padding(horizontal = if (compact) 6.dp else 8.dp, vertical = if (compact) 4.dp else 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (iconVector != null) {
            AppIconVector(iconVector, fg, if (compact) 13.dp else 15.dp)
            Spacer(Modifier.width(if (compact) 3.dp else 4.dp))
        }
        Text(
            text,
            color = fg,
            style = if (compact) AppText.buttonSmall else AppText.body.copy(fontWeight = FontWeight.Medium),
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

/** 图标按钮（圆形），用于页头返回等 */
@Composable
fun IconActionButton(
    iconVector: ImageVector,
    contentDesc: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 34.dp,
    iconSize: Dp = 17.dp,
    bg: Color? = null,
    tint: Color? = null
) {
    val t = LocalTokens.current
    val src = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(size)
            .pressScale(src)
            .clip(CircleShape)
            .background(bg ?: t.surfaceContainerOrBtn)
            .miuixClickable(role = Role.Button, radius = size / 2, interactionSource = src, onClick = onClick)
            .semantics { contentDescription = contentDesc },
        contentAlignment = Alignment.Center
    ) {
        AppIconVector(iconVector, tint ?: t.text2, iconSize)
    }
}

/** surfaceContainer 的别名（图标按钮底色），集中一处便于灰阶调整 */
private val Tokens.surfaceContainerOrBtn: Color get() = btnBg

enum class ThreeState { ON, OFF, PARTIAL }

/** miuix 风格开关（49×28dp，滑块 20dp，位移 21dp）；三态：部分开启时滑块居中、轨道左强调色右灰 */
@Composable
fun TriStateSwitch(
    state: ThreeState,
    enabled: Boolean,
    stateDescription: String,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val t = LocalTokens.current
    val trackW = Dim.switchW
    val trackH = Dim.switchH
    val thumb = Dim.switchThumb
    val start = 4.dp
    val travel = 21.dp
    val trackBrush = when (state) {
        ThreeState.ON -> Brush.horizontalGradient(listOf(t.switchOnTrackA, t.switchOnTrackB))
        ThreeState.PARTIAL -> Brush.horizontalGradient(
            listOf(t.switchOnTrackA, t.switchOnTrackA, t.switchOff, t.switchOff)
        )
        ThreeState.OFF -> Brush.horizontalGradient(listOf(t.switchOff, t.switchOff))
    }
    val targetOffset = when (state) {
        ThreeState.ON -> start + travel
        ThreeState.PARTIAL -> start + travel / 2
        ThreeState.OFF -> start
    }
    val offset by animateDpAsState(targetValue = targetOffset, animationSpec = Motion.thumbDp, label = "switchThumb")
    val src = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(trackW, trackH)
            .alpha(if (enabled) 1f else 0.42f)
            .pressScale(src)
            .clip(CircleShape)
            .background(trackBrush)
            .semantics {
                this.stateDescription = stateDescription
                if (!enabled) disabled()
            }
            .miuixClickable(enabled = enabled, role = Role.Switch, radius = trackH / 2, interactionSource = src, onClick = onToggle)
            .padding(start = 4.dp, top = 4.dp, bottom = 4.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            Modifier
                .padding(start = (offset - start).coerceAtLeast(0.dp))
                .size(thumb)
                .clip(CircleShape)
                .background(Color.White)
        )
    }
}

/** 分组小标题：13sp Medium 灰色，放卡片正上方 */
@Composable
fun SectionTitle(text: String, right: @Composable (() -> Unit)? = null) {
    val t = LocalTokens.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp)
    ) {
        Text(text, color = t.text3, style = AppText.section, maxLines = 1)
        Spacer(Modifier.weight(1f))
        right?.invoke()
    }
}

@Composable
fun ThinDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(modifier = modifier, color = MiuixTheme.colorScheme.dividerLine)
}

/**
 * 设置项：可选图标 + 标题（15sp Medium）+ 说明（12sp）+ 右侧开关。
 * 行高 46dp（44–48dp 区间），不依赖 miuix BasicComponent 的 56dp 最小高度。
 */
@Composable
fun SwitchRow(
    checked: Boolean,
    title: String,
    desc: String?,
    onToggle: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    iconVector: ImageVector? = null
) {
    val t = LocalTokens.current
    val src = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Dim.rowHeight)
            .clip(RoundedCornerShape(Dim.smallRadius))
            .miuixClickable(enabled = enabled, role = Role.Switch, radius = Dim.smallRadius, interactionSource = src) {
                onToggle(!checked)
            }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (iconVector != null) {
            AppIconVector(iconVector, t.text3, Dim.iconSize)
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = if (enabled) t.text else t.text3, style = AppText.rowTitle, maxLines = 2)
            if (!desc.isNullOrBlank()) {
                Spacer(Modifier.height(1.dp))
                Text(desc, color = t.text3, style = AppText.desc, maxLines = 2)
            }
        }
        Spacer(Modifier.width(8.dp))
        TriStateSwitch(
            state = if (checked) ThreeState.ON else ThreeState.OFF,
            enabled = enabled,
            stateDescription = title,
            onToggle = { onToggle(!checked) }
        )
    }
}

/** 跳转类设置项：图标 + 标题（15sp）+ 说明（12sp）+ 右侧箭头，行高 46dp */
@Composable
fun ArrowRow(
    title: String,
    summary: String?,
    iconVector: ImageVector?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val t = LocalTokens.current
    val src = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = Dim.rowHeight)
            .clip(RoundedCornerShape(Dim.smallRadius))
            .miuixClickable(radius = Dim.smallRadius, interactionSource = src, onClick = onClick)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (iconVector != null) {
            AppIconVector(iconVector, t.text3, Dim.iconSize)
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = t.text, style = AppText.rowTitle, maxLines = 1)
            if (!summary.isNullOrBlank()) {
                Spacer(Modifier.height(1.dp))
                Text(summary, color = t.text3, style = AppText.desc, maxLines = 2)
            }
        }
        Spacer(Modifier.width(6.dp))
        AppIconVector(Lucide.ChevronRight, t.text3, 16.dp)
    }
}

/** 键值信息行（关于页）：标签 12sp 灰、值 13sp，行高不小于 46dp */
@Composable
fun InfoRow(label: String, value: String, valueColor: Color? = null, onClick: (() -> Unit)? = null) {
    val t = LocalTokens.current
    val clickModifier = if (onClick != null) {
        Modifier.clip(RoundedCornerShape(Dim.smallRadius)).miuixClickable(radius = Dim.smallRadius, onClick = onClick)
    } else Modifier
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .then(clickModifier)
            .heightIn(min = Dim.rowHeight)
            .padding(vertical = 4.dp)
    ) {
        Text(label, color = t.text3, style = AppText.desc, modifier = Modifier.width(62.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            value,
            color = valueColor ?: t.text,
            style = AppText.bodySmall,
            modifier = Modifier.weight(1f),
            textAlign = TextAlign.Start
        )
    }
}

/** 全局 Toast 统一配色：纯白底 + 深色文字，任何主题 / 提示类型下都保证清晰可读 */
private val ToastBg = Color.White
private val ToastFg = Color(0xFF1F2329)
private val ToastOkIcon = Color(0xFF188038)
private val ToastErrIcon = Color(0xFFD93025)

/**
 * 全局提示条（Toast）：统一白底 + 深色文字 + 细描边与轻阴影，在浅色页面与深色页面上都清晰可读。
 *  - tone 0：普通提示（无图标）
 *  - tone 1：成功提示（仅左侧绿色对勾图标区分语义，底色与文字仍与全部 Toast 一致）
 *  - tone 2：失败提示（仅左侧红色感叹号图标区分语义）
 */
@Composable
fun MiuixToastHost(text: String?, tone: Int = 0, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = text != null,
        enter = fadeIn(animationSpec = tween(140)),
        exit = fadeOut(animationSpec = tween(200)),
        modifier = modifier
    ) {
        var shown by remember { mutableStateOf("") }
        var shownTone by remember { mutableIntStateOf(0) }
        if (text != null) {
            shown = text
            shownTone = tone
        }
        val shape = RoundedCornerShape(12.dp)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .widthIn(max = 300.dp)
                .shadow(6.dp, shape)
                .clip(shape)
                .background(ToastBg)
                .border(1.dp, Color(0x14000000), shape)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            if (shownTone == 1 || shownTone == 2) {
                AppIconVector(
                    vector = if (shownTone == 1) Lucide.CircleCheck else Lucide.CircleAlert,
                    tint = if (shownTone == 1) ToastOkIcon else ToastErrIcon,
                    size = 16.dp
                )
                Spacer(Modifier.width(7.dp))
            }
            Text(
                shown,
                color = ToastFg,
                style = AppText.bodySmall.copy(fontWeight = FontWeight.Medium),
                textAlign = TextAlign.Start,
                maxLines = 3
            )
        }
    }
}

/** 二次确认弹窗（清空日志 / 清空历史）：取消（灰底）+ 确认（红底危险操作） */
@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    confirmText: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    val t = LocalTokens.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(t.scrim)
            .tapSink(onClick = onCancel),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 40.dp)
                .fillMaxWidth()
                .widthIn(max = 300.dp)
                .clip(RoundedCornerShape(Dim.dialogRadius))
                .background(t.card)
                .then(if (t.isDark) Modifier.border(1.dp, t.cardStroke, RoundedCornerShape(Dim.dialogRadius)) else Modifier)
                .tapSink()
                .padding(20.dp)
        ) {
            Text(title, color = t.text, style = AppText.dialogTitle, maxLines = 1, softWrap = false)
            Spacer(Modifier.height(8.dp))
            Text(message, color = t.text2, style = AppText.body)
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                ConfirmAction(
                    text = stringResource(R.string.cancel),
                    bg = t.badgeBg,
                    fg = t.text2,
                    onClick = onCancel,
                    modifier = Modifier.weight(1f)
                )
                ConfirmAction(
                    text = confirmText,
                    bg = t.danger,
                    fg = Color.White,
                    onClick = onConfirm,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun ConfirmAction(
    text: String,
    bg: Color,
    fg: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val src = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .heightIn(min = 42.dp)
            .pressScale(src)
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .miuixClickable(role = Role.Button, radius = 12.dp, interactionSource = src, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, color = fg, style = AppText.button, maxLines = 1, softWrap = false)
    }
}
