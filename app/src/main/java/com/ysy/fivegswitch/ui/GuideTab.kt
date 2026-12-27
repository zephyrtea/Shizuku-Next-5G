package com.ysy.fivegswitch.ui

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.composables.icons.lucide.Lucide
import com.composables.icons.lucide.ChevronLeft
import com.composables.icons.lucide.CircleAlert
import com.composables.icons.lucide.Copy
import com.composables.icons.lucide.Dot
import com.ysy.fivegswitch.R

/** 说明类独立页面索引（设置页独立条目点击跳转；新增页面时在 when 中补分支） */
object GuideSections {
    const val USAGE = 0
    const val ERRCODE = 1
    const val COUNT = 2
    val titles = intArrayOf(
        R.string.guide_usage,
        R.string.guide_errcode
    )
    val hints = intArrayOf(
        R.string.guide_entry_usage_hint,
        R.string.guide_entry_errcode_hint
    )
}

/** 说明独立页面：顶部返回 + 标题，正文可滚动；返回键由 PanelScreen 统一处理 */
@Composable
fun GuideDetailScreen(
    section: Int,
    onBack: () -> Unit,
    onCopyDial: () -> Unit
) {
    val t = LocalTokens.current
    val idx = section.coerceIn(0, GuideSections.COUNT - 1)
    val tipBg = t.btnBg.copy(alpha = if (t.isDark) 0.55f else 0.6f)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(t.pageBg),
        contentAlignment = Alignment.TopCenter
    ) {
        SelectionContainer {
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
                        stringResource(GuideSections.titles[idx]),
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
                    when (idx) {
                        GuideSections.USAGE -> UsageSection(onCopyDial, tipBg)
                        else -> ErrcodeSection()
                    }
                }
            }
        }
    }
}

@Composable
private fun UsageSection(onCopyDial: () -> Unit, tipBg: Color) {
    val t = LocalTokens.current
    CardBox {
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            val steps = listOf(
                Triple("1", R.string.gs1_title, R.string.gs1_desc),
                Triple("2", R.string.gs2_title, R.string.gs2_desc),
                Triple("3", R.string.gs3_title, R.string.gs3_desc),
                Triple("4", R.string.gs4_title, R.string.gs4_desc)
            )
            steps.forEach { (num, titleRes, descRes) ->
                Row(verticalAlignment = Alignment.Top) {
                    Box(
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(20.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(t.tagBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(num, color = t.tagFg, style = AppText.caption, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(titleRes), color = t.text, style = AppText.subTitle)
                        Spacer(Modifier.height(1.dp))
                        Text(stringResource(descRes), color = t.text2, style = AppText.bodySmall)
                        if (num == "2") {
                            Spacer(Modifier.height(6.dp))
                            GhostButton(
                                text = stringResource(R.string.copy_dial_code),
                                iconVector = Lucide.Copy,
                                onClick = onCopyDial,
                                color = t.tagFg,
                                compact = true
                            )
                        }
                    }
                }
            }
            // 注意
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Dim.smallRadius))
                    .background(tipBg)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AppIconVector(Lucide.CircleAlert, t.chipPartialFg, 14.dp)
                    Spacer(Modifier.width(5.dp))
                    Text(stringResource(R.string.guide_notice_title), color = t.text, style = AppText.subTitle)
                }
                Spacer(Modifier.height(4.dp))
                listOf(
                    R.string.guide_notice_1, R.string.guide_notice_2, R.string.guide_notice_3,
                    R.string.guide_notice_4, R.string.guide_notice_5, R.string.guide_notice_6
                ).forEach { res ->
                    Row(Modifier.padding(bottom = 3.dp)) {
                        AppIconVector(Lucide.Dot, t.text3, 5.dp, Modifier.padding(top = 6.dp).width(9.dp))
                        Spacer(Modifier.width(5.dp))
                        Text(stringResource(res), color = t.text2, style = AppText.desc, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
private fun ErrcodeSection() {
    val t = LocalTokens.current
    CardBox {
        ErrcodeTable(
            title = R.string.errcode_group_write,
            rows = listOf(
                R.string.errcode_0 to R.string.errcode_0_desc,
                R.string.errcode_m1 to R.string.errcode_m1_desc,
                R.string.errcode_1 to R.string.errcode_1_desc,
                R.string.errcode_3 to R.string.errcode_3_desc,
                R.string.errcode_4 to R.string.errcode_4_desc,
                R.string.errcode_255 to R.string.errcode_255_desc,
                R.string.errcode_sec to R.string.errcode_sec_desc,
                R.string.errcode_cce to R.string.errcode_cce_desc,
                R.string.errcode_mask to R.string.errcode_mask_desc
            )
        )
    }
    CardBox {
        ErrcodeTable(
            title = R.string.errcode_group_backend,
            rows = listOf(
                R.string.errcode_126 to R.string.errcode_126_desc,
                R.string.errcode_bm1 to R.string.errcode_bm1_desc,
                R.string.errcode_m2 to R.string.errcode_m2_desc,
                R.string.errcode_m3 to R.string.errcode_m3_desc
            )
        )
    }
    CardBox {
        ErrcodeTable(
            title = R.string.errcode_group_tile,
            rows = listOf(
                R.string.errcode_tile_busy to R.string.errcode_tile_busy_desc,
                R.string.errcode_tile to R.string.errcode_tile_desc,
                R.string.errcode_rollback to R.string.errcode_rollback_desc
            )
        )
    }
    Text(
        stringResource(R.string.guide_errcode_note),
        color = t.text3,
        style = AppText.desc,
        modifier = Modifier.padding(horizontal = 2.dp)
    )
}

@Composable
private fun ErrcodeTable(title: Int, rows: List<Pair<Int, Int>>) {
    val t = LocalTokens.current
    Text(
        stringResource(title),
        color = t.text,
        style = AppText.subTitle,
        modifier = Modifier.padding(start = 2.dp, end = 2.dp, bottom = 2.dp)
    )
    Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 5.dp)) {
        Text(
            stringResource(R.string.errcode_header),
            color = t.text3,
            style = AppText.caption,
            modifier = Modifier.width(122.dp)
        )
        Text(
            stringResource(R.string.errcode_meaning),
            color = t.text3,
            style = AppText.caption,
            modifier = Modifier.weight(1f)
        )
    }
    ThinDivider()
    rows.forEachIndexed { idx, (a, b) ->
        Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 6.dp), verticalAlignment = Alignment.Top) {
            Text(
                stringResource(a),
                color = t.tagFg,
                style = AppText.label,
                modifier = Modifier.width(122.dp)
            )
            Text(
                stringResource(b),
                color = t.text2,
                style = AppText.desc,
                modifier = Modifier.weight(1f)
            )
        }
        if (idx != rows.lastIndex) ThinDivider()
    }
}
