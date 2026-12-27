package com.ysy.fivegswitch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.ysy.fivegswitch.Prefs
import com.ysy.fivegswitch.R

@Composable
fun TileNameDialog(
    initial: String,
    onSave: (String) -> Unit,
    onCancel: () -> Unit
) {
    val t = LocalTokens.current
    var name by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        try { focus.requestFocus() } catch (_: Throwable) {}
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(t.scrim)
            .miuixClickable(radius = 0.dp, onClick = onCancel)
            .imePadding()
            .semantics { contentDescription = "改磁贴名" },
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(Dim.dialogRadius))
                .background(t.card)
                .then(if (t.isDark) Modifier.border(1.dp, t.cardStroke, RoundedCornerShape(Dim.dialogRadius)) else Modifier)
                .miuixClickable(radius = Dim.dialogRadius) { }
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Text(stringResource(R.string.tile_dialog_title), color = t.text, style = AppText.dialogTitle)
            Spacer(Modifier.height(4.dp))
            Text(stringResource(R.string.tile_dialog_desc), color = t.text2, style = AppText.desc)
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(Dim.smallRadius))
                    .background(t.btnBg)
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            ) {
                BasicTextField(
                    value = name,
                    onValueChange = { name = it.take(Prefs.TILE_LABEL_MAX) },
                    singleLine = true,
                    textStyle = AppText.rowTitle.copy(color = t.text),
                    cursorBrush = SolidColor(t.primary),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onSave(name) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    decorationBox = { inner ->
                        if (name.isEmpty()) {
                            Text(stringResource(R.string.tile_default_label), color = t.text3, style = AppText.desc)
                        }
                        inner()
                    }
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.tile_dialog_count_fmt, name.length, Prefs.TILE_LABEL_MAX),
                color = t.text3,
                style = AppText.caption,
                modifier = Modifier.fillMaxWidth(),
                textAlign = androidx.compose.ui.text.style.TextAlign.End
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NeutralButton(stringResource(R.string.cancel), onClick = onCancel, modifier = Modifier.weight(1f))
                PrimaryButton(stringResource(R.string.save), onClick = { onSave(name) }, modifier = Modifier.weight(1f))
            }
        }
    }
}
