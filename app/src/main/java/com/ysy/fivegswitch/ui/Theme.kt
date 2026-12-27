package com.ysy.fivegswitch.ui

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme as m3Dark
import androidx.compose.material3.lightColorScheme as m3Light
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.ysy.fivegswitch.Prefs
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.TextStyles
import top.yukonga.miuix.kmp.theme.defaultTextStyles
import top.yukonga.miuix.kmp.theme.darkColorScheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

/**
 * 全应用唯一强调色（底部导航选中项 + 主操作按钮共用）；
 * 除该色外全部为黑白灰层级，深浅主题引用同一个值。
 */
private val ACCENT = Color(0xFF0D84FF)

/**
 * 黑白灰主题（照用户截图规格还原）：
 *  - 页面背景浅灰 / 卡片纯白 / 主文字近黑 / 副文字中灰；深色模式保持同一灰阶层级
 *  - 强调色只在此处定义一次，全部经 Miuix colorScheme 分发
 */
private fun lightColors(): Colors = lightColorScheme(
    primary = ACCENT,
    onPrimary = Color.White,
    primaryVariant = ACCENT,
    onPrimaryVariant = Color.White,
    error = Color(0xFF171717),
    onError = Color.White,
    errorContainer = Color(0xFFF2F3F5),
    onErrorContainer = Color(0xFF171717),
    disabledPrimary = Color(0xFFC2C2C6),
    disabledOnPrimary = Color.White,
    disabledPrimaryButton = Color(0xFFC2C2C6),
    disabledOnPrimaryButton = Color(0xFF8A8A8A),
    disabledPrimarySlider = Color(0xFFC2C2C6),
    primaryContainer = Color(0xFFE8F1FD),
    onPrimaryContainer = ACCENT,
    secondary = Color(0xFF171717),
    onSecondary = Color.White,
    secondaryVariant = Color(0xFF171717),
    onSecondaryVariant = Color.White,
    disabledSecondary = Color(0xFFC2C2C6),
    disabledOnSecondary = Color(0xFF8A8A8A),
    disabledSecondaryVariant = Color(0xFFC2C2C6),
    disabledOnSecondaryVariant = Color(0xFF8A8A8A),
    secondaryContainer = Color(0xFFF2F3F5),
    onSecondaryContainer = Color(0xFF171717),
    secondaryContainerVariant = Color(0xFFE8E8EA),
    onSecondaryContainerVariant = Color(0xFF6B6B6B),
    tertiaryContainer = Color(0xFFF2F3F5),
    onTertiaryContainer = Color(0xFF171717),
    tertiaryContainerVariant = Color(0xFFE8E8EA),
    background = Color(0xFFF2F3F5),
    onBackground = Color(0xFF171717),
    onBackgroundVariant = Color(0xFF6B6B6B),
    surface = Color.White,
    onSurface = Color(0xFF171717),
    surfaceVariant = Color(0xFFF7F7F8),
    onSurfaceSecondary = Color(0xFF6B6B6B),
    onSurfaceVariantSummary = Color(0xFF6B6B6B),
    onSurfaceVariantActions = Color(0xFF9A9A9A),
    disabledOnSurface = Color(0xFFB8B8BC),
    surfaceContainer = Color(0xFFF7F7F8),
    onSurfaceContainer = Color(0xFF171717),
    onSurfaceContainerVariant = Color(0xFF6B6B6B),
    surfaceContainerHigh = Color(0xFFEFEFF1),
    onSurfaceContainerHigh = Color(0xFF171717),
    surfaceContainerHighest = Color(0xFFE8E8EA),
    onSurfaceContainerHighest = Color(0xFF171717),
    outline = Color(0xFFE5E5E7),
    dividerLine = Color(0xFFEBEBED),
    windowDimming = Color(0x66000000),
    sliderKeyPoint = ACCENT,
    sliderKeyPointForeground = Color.White,
    sliderBackground = Color(0xFFDDDDDD)
)

private fun darkColors(): Colors = darkColorScheme(
    primary = ACCENT,
    onPrimary = Color.White,
    primaryVariant = ACCENT,
    onPrimaryVariant = Color.White,
    error = Color(0xFFEDEDED),
    onError = Color(0xFF111113),
    errorContainer = Color(0xFF242426),
    onErrorContainer = Color(0xFFEDEDED),
    disabledPrimary = Color(0xFF4A4A4C),
    disabledOnPrimary = Color(0xFF757575),
    disabledPrimaryButton = Color(0xFF4A4A4C),
    disabledOnPrimaryButton = Color(0xFF757575),
    disabledPrimarySlider = Color(0xFF4A4A4C),
    primaryContainer = Color(0xFF1E2A3C),
    onPrimaryContainer = ACCENT,
    secondary = Color(0xFFEDEDED),
    onSecondary = Color(0xFF111113),
    secondaryVariant = Color(0xFFEDEDED),
    onSecondaryVariant = Color(0xFF111113),
    disabledSecondary = Color(0xFF4A4A4C),
    disabledOnSecondary = Color(0xFF757575),
    disabledSecondaryVariant = Color(0xFF4A4A4C),
    disabledOnSecondaryVariant = Color(0xFF757575),
    secondaryContainer = Color(0xFF242426),
    onSecondaryContainer = Color(0xFFEDEDED),
    secondaryContainerVariant = Color(0xFF2E2E30),
    onSecondaryContainerVariant = Color(0xFFA5A5A5),
    tertiaryContainer = Color(0xFF242426),
    onTertiaryContainer = Color(0xFFEDEDED),
    tertiaryContainerVariant = Color(0xFF2E2E30),
    background = Color(0xFF111113),
    onBackground = Color(0xFFEDEDED),
    onBackgroundVariant = Color(0xFFA5A5A5),
    surface = Color(0xFF1C1C1E),
    onSurface = Color(0xFFEDEDED),
    surfaceVariant = Color(0xFF242426),
    onSurfaceSecondary = Color(0xFFA5A5A5),
    onSurfaceVariantSummary = Color(0xFFA5A5A5),
    onSurfaceVariantActions = Color(0xFF757575),
    disabledOnSurface = Color(0xFF555557),
    surfaceContainer = Color(0xFF242426),
    onSurfaceContainer = Color(0xFFEDEDED),
    onSurfaceContainerVariant = Color(0xFFA5A5A5),
    surfaceContainerHigh = Color(0xFF2A2A2C),
    onSurfaceContainerHigh = Color(0xFFEDEDED),
    surfaceContainerHighest = Color(0xFF313133),
    onSurfaceContainerHighest = Color(0xFFEDEDED),
    outline = Color(0xFF3A3A3C),
    dividerLine = Color(0xFF2C2C2E),
    windowDimming = Color(0x99000000),
    sliderKeyPoint = ACCENT,
    sliderKeyPointForeground = Color.White,
    sliderBackground = Color(0xFF3A3A3C)
)

/** 视图层 token：全部取自 Miuix colorScheme（黑白灰 + 单强调色），调用方零改动 */
data class Tokens(
    val isDark: Boolean,
    val pageBg: Color,
    val card: Color,
    val cardStroke: Color,
    val text: Color,
    val text2: Color,
    val text3: Color,
    val primary: Color,
    val tagBg: Color,
    val tagFg: Color,
    val btnBg: Color,
    val btnPrimary: Color,
    val btnSoftBg: Color,
    val btnSoftFg: Color,
    val chipOnBg: Color, val chipOnFg: Color,
    val chipPartialBg: Color, val chipPartialFg: Color,
    val chipOffBg: Color, val chipOffFg: Color,
    val card2Bg: Color, val card2Fg: Color,
    val logBg: Color,
    val logOk: Color,
    // 日志页级别色板（与原型一致：命令蓝 / 成功绿 / 警告橙 / 错误红）
    val lvCmd: Color, val lvOk: Color, val lvWarn: Color, val lvErr: Color,
    val lvOkBg: Color, val lvWarnBg: Color, val lvErrBg: Color,
    val surface2: Color, val surface2Stroke: Color, val badgeBg: Color,
    val danger: Color,
    val toastNeutralBg: Color, val toastOkBg: Color, val toastErrBg: Color,
    val switchOff: Color, val switchOnTrackA: Color, val switchOnTrackB: Color,
    val statusOk: Color,
    val scrim: Color
) {
    companion object {
        fun from(c: Colors, dark: Boolean) = Tokens(
            isDark = dark,
            pageBg = c.background,
            card = c.surface, cardStroke = c.outline,
            text = c.onBackground, text2 = c.onBackgroundVariant, text3 = c.onSurfaceVariantActions,
            primary = c.primary, tagBg = c.secondaryContainer, tagFg = c.onSecondaryContainer,
            btnBg = c.secondaryContainer, btnPrimary = c.primary,
            btnSoftBg = c.secondaryContainer, btnSoftFg = c.onSecondaryContainer,
            chipOnBg = c.secondaryContainer, chipOnFg = c.onSecondaryContainer,
            chipPartialBg = c.secondaryContainer, chipPartialFg = c.onSecondaryContainerVariant,
            chipOffBg = c.secondaryContainer, chipOffFg = c.onSurfaceVariantActions,
            card2Bg = c.secondaryContainer, card2Fg = c.onSecondaryContainer,
            logBg = if (dark) Color(0xFF0D0D0E) else Color(0xFF141414),
            logOk = if (dark) Color(0xFFE0E0E0) else Color(0xFFEDEDED),
            lvCmd = if (dark) Color(0xFF6E9BFF) else Color(0xFF2F6BFF),
            lvOk = if (dark) Color(0xFF46BC78) else Color(0xFF2EA15A),
            lvWarn = if (dark) Color(0xFFF0A24B) else Color(0xFFE8912D),
            lvErr = if (dark) Color(0xFFF26A6F) else Color(0xFFE5484D),
            lvOkBg = if (dark) Color(0xFF1C3325) else Color(0xFFE8F5EC),
            lvWarnBg = if (dark) Color(0xFF3A2A18) else Color(0xFFFDF0E2),
            lvErrBg = if (dark) Color(0xFF3A2024) else Color(0xFFFDECEC),
            surface2 = if (dark) Color(0xFF26282C) else Color(0xFFF7F8FA),
            surface2Stroke = if (dark) Color(0xFF33363B) else Color(0xFFE9ECF0),
            badgeBg = if (dark) Color(0xFF2E3136) else Color(0xFFEEF0F3),
            danger = if (dark) Color(0xFFF26A6F) else Color(0xFFE5484D),
            toastNeutralBg = Color(0xEB14161A),
            toastOkBg = Color(0xFF2EA15A),
            toastErrBg = Color(0xFFE5484D),
            switchOff = if (dark) Color(0xFF3A3A3C) else Color(0xFFDDDDDD),
            switchOnTrackA = c.primary, switchOnTrackB = c.primary,
            statusOk = c.onBackgroundVariant,
            scrim = c.windowDimming
        )
    }
}

val LocalTokens = staticCompositionLocalOf { Tokens.from(lightColors(), false) }

/** 尺寸：卡片圆角 20dp / 卡片间距 12dp / 页面左右留白与卡片内边距 16dp */
object Dim {
    // 列表外层与卡片留白：较旧版整体收紧（字体缩小后按比例同步缩小）
    val pagePad = 14.dp
    val cardRadius = 16.dp          // 14–18dp，不使用大圆角
    val cardGap = 10.dp
    val cardPadH = 12.dp            // 10–14dp
    val cardPadV = 12.dp
    val rowHeight = 46.dp           // 列表项整体高度 44–48dp
    val btnHeight = 38.dp
    val btnRadius = 14.dp
    val smallRadius = 10.dp
    val chipRadius = 999.dp
    val barHeight = 62.dp           // 外层胶囊 62dp（参考 63dp），内胶囊 = 62 - 2×3 = 56dp
    val barMargin = 24.dp
    val contentMaxWidth = 600.dp    // 外层容器收窄（原 720dp）
    val contentBottomPad = 112.dp
    val iconSize = 18.dp
    val dialogRadius = 18.dp
    val logListMaxHeight = 240.dp // 日志列表限高内滚（原型 max-height 280px）
    val switchW = 49.dp
    val switchH = 28.dp
    val switchThumb = 20.dp
}

/** 柔和的 miuix 弹簧参数 */
object Motion {
    val press: androidx.compose.animation.core.SpringSpec<Float> =
        androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 600f)
    val thumbDp: androidx.compose.animation.core.SpringSpec<Dp> =
        androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 560f)
    const val PRESS_SCALE = 0.97f
    const val CLICK_GUARD_MS = 450L
}

/**
 * 全局字体：miuix 标准字阶（不自定字号，全局唯一来源）。
 * 页面标题 = title3(20sp)；条目主标题 = headline1(17sp，BasicComponent/ArrowPreference 自动使用)；
 * 副标题 = body2(14sp)；分组小标签 = footnote1(13sp)；小字/徽标 = footnote2(11sp)。
 */

/**
 * 全应用统一字体与字号阶：FontFamily.Default = 系统默认字体（随系统字体/主题字体），
 * 不使用自定义字体文件；所有页面标题、卡片标题、列表标题、说明、状态、按钮、日志均取自此表。
 *
 * 字号规范：
 *  - 页面 / 对话框标题：20 / 18sp SemiBold
 *  - 卡片标题 / 次级标题：16sp SemiBold / 14sp SemiBold
 *  - 列表项标题：15sp Medium（15–16sp）
 *  - 正文：14sp；正文辅助：13sp
 *  - 说明小字 / 标签：12sp（说明 12sp、标签 12sp Medium）
 *  - 底部说明 / 徽标 / 时间为 11sp
 */
object AppText {
    private val family = FontFamily.Default
    val pageTitle = TextStyle(fontFamily = family, fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold)
    val dialogTitle = TextStyle(fontFamily = family, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold)
    val cardTitle = TextStyle(fontFamily = family, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold)
    val subTitle = TextStyle(fontFamily = family, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.SemiBold)
    val rowTitle = TextStyle(fontFamily = family, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
    val body = TextStyle(fontFamily = family, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal)
    val bodySmall = TextStyle(fontFamily = family, fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Normal)
    val desc = TextStyle(fontFamily = family, fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal)
    val label = TextStyle(fontFamily = family, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
    val caption = TextStyle(fontFamily = family, fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Normal)
    val section = TextStyle(fontFamily = family, fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium)
    val chip = TextStyle(fontFamily = family, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium)
    val button = TextStyle(fontFamily = family, fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
    val buttonSmall = TextStyle(fontFamily = family, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
    val log = TextStyle(fontFamily = family, fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal)
}

/** miuix 组件内置文本样式同步到应用统一字号阶（列表标题 16sp / 说明 12sp 等） */
private fun appMiuixTextStyles(): TextStyles = defaultTextStyles(
    main = AppText.body,
    paragraph = AppText.body,
    body1 = AppText.rowTitle,
    body2 = AppText.desc,
    button = AppText.button,
    footnote1 = AppText.desc,
    footnote2 = AppText.caption,
    headline1 = AppText.cardTitle,
    headline2 = AppText.button,
    subtitle = AppText.subTitle,
    title1 = AppText.pageTitle.copy(fontSize = 28.sp, lineHeight = 34.sp),
    title2 = AppText.pageTitle.copy(fontSize = 24.sp, lineHeight = 30.sp),
    title3 = AppText.pageTitle,
    title4 = AppText.dialogTitle
)

@Composable
fun AppTheme(mode: Int, content: @Composable () -> Unit) {
    val controller = remember(mode) {
        when (mode) {
            Prefs.THEME_LIGHT -> ThemeController(
                ColorSchemeMode.Light, lightColors = lightColors(), darkColors = darkColors()
            )
            Prefs.THEME_DARK -> ThemeController(
                ColorSchemeMode.Dark, lightColors = lightColors(), darkColors = darkColors()
            )
            else -> ThemeController(
                ColorSchemeMode.System, lightColors = lightColors(), darkColors = darkColors()
            )
        }
    }
    val textStyles = remember { appMiuixTextStyles() }
    MiuixTheme(controller = controller, textStyles = textStyles) {
        // dark 必须在 MiuixTheme 内部求值：切主题时本 lambda 重组，读取到最新的 colorSchemeMode，
        // 否则外层 stale 的 dark 会让底栏底色 / 日志状态色等 if(dark) 分支停留在浅色值
        val dark = when (MiuixTheme.colorSchemeMode) {
            ColorSchemeMode.Light, ColorSchemeMode.MonetLight -> false
            ColorSchemeMode.Dark, ColorSchemeMode.MonetDark -> true
            else -> isSystemInDarkTheme()
        }
        // 沉浸状态栏：文字 / 图标颜色跟随深浅背景自动适配
        val view = LocalView.current
        if (!view.isInEditMode) {
            SideEffect {
                try {
                    val w = (view.context as? Activity)?.window ?: return@SideEffect
                    val c = WindowCompat.getInsetsController(w, view)
                    c.isAppearanceLightStatusBars = !dark
                    c.isAppearanceLightNavigationBars = !dark
                } catch (_: Throwable) {}
            }
        }
        CompositionLocalProvider(LocalTokens provides Tokens.from(MiuixTheme.colorScheme, dark)) {
            // 兼容层：少量三方控件（进度条等）仍读取 MaterialTheme 配色
            MaterialTheme(
                colorScheme = if (dark) m3Dark(
                    primary = ACCENT, background = Color(0xFF111113), surface = Color(0xFF1C1C1E),
                    onBackground = Color(0xFFEDEDED), onSurface = Color(0xFFEDEDED)
                ) else m3Light(
                    primary = ACCENT, background = Color(0xFFF2F3F5), surface = Color.White,
                    onBackground = Color(0xFF171717), onSurface = Color(0xFF171717)
                ),
                content = content
            )
        }
    }
}
