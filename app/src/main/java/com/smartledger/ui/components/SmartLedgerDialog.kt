package com.smartledger.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.smartledger.ui.theme.SmartLedgerColors

private val DialogShape = RoundedCornerShape(20.dp)
private val DialogButtonShape = RoundedCornerShape(22.dp)

/**
 * 应用内统一弹窗。白底、20 圆角，次按钮在左，主按钮是右侧胶囊。
 */
@Composable
fun SmartLedgerDialog(
    onDismissRequest: () -> Unit,
    title: String,
    text: String? = null,
    icon: ImageVector? = null,
    iconTint: Color? = null,
    confirmText: String? = null,
    confirmColor: Color = SmartLedgerColors.accent,
    onConfirm: (() -> Unit)? = null,
    dismissText: String = "取消",
    onDismiss: (() -> Unit)? = null,
    /** 正文较长时限制高度并允许上下滑动，避免被弹窗裁切 */
    scrollable: Boolean = false,
    content: (@Composable ColumnScope.() -> Unit)? = null
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .fillMaxWidth(),
            shape = DialogShape,
            color = SmartLedgerColors.surface,
            shadowElevation = 8.dp,
        ) {
            Column(Modifier.padding(20.dp)) {
                if (icon != null) {
                    Box(
                        modifier = Modifier
                            .padding(bottom = 12.dp)
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(SmartLedgerColors.surfaceHover),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            icon,
                            contentDescription = null,
                            tint = iconTint ?: SmartLedgerColors.accent,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }
                Text(
                    title,
                    color = SmartLedgerColors.fg,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    lineHeight = 26.sp,
                )
                if (text != null || content != null) {
                    Spacer(Modifier.height(10.dp))
                    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.42f).dp
                    val bodyModifier = if (scrollable) {
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = maxHeight)
                            .verticalScroll(rememberScrollState())
                    } else {
                        Modifier.fillMaxWidth()
                    }
                    Column(modifier = bodyModifier) {
                        if (text != null) {
                            Text(
                                text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = SmartLedgerColors.fgSecondary,
                                lineHeight = 22.sp,
                            )
                        }
                        if (content != null) {
                            content()
                        }
                    }
                }
                DialogActions(
                    confirmText = confirmText,
                    confirmColor = confirmColor,
                    onConfirm = onConfirm,
                    dismissText = dismissText,
                    onDismiss = { onDismiss?.invoke() ?: onDismissRequest() },
                )
            }
        }
    }
}

@Composable
private fun DialogActions(
    confirmText: String?,
    confirmColor: Color,
    onConfirm: (() -> Unit)?,
    dismissText: String,
    onDismiss: () -> Unit,
) {
    if (dismissText.isBlank() && (confirmText == null || onConfirm == null)) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 20.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dismissText.isNotBlank()) {
            TextButton(
                onClick = onDismiss,
                shape = DialogButtonShape,
                modifier = Modifier.height(44.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
                Text(
                    dismissText,
                    color = SmartLedgerColors.fgSecondary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                )
            }
        }
        if (confirmText != null && onConfirm != null) {
            if (dismissText.isNotBlank()) Spacer(Modifier.width(8.dp))
            Button(
                onClick = onConfirm,
                shape = DialogButtonShape,
                modifier = Modifier.height(44.dp),
                colors = ButtonDefaults.buttonColors(containerColor = confirmColor),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
                Text(confirmText, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
        }
    }
}

/**
 * 带输入框的弹窗
 */
@Composable
fun SmartLedgerInputDialog(
    onDismissRequest: () -> Unit,
    title: String,
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    prefix: String? = null,
    confirmText: String = "保存",
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        shape = RoundedCornerShape(20.dp),
        containerColor = SmartLedgerColors.surface,
        titleContentColor = SmartLedgerColors.fg,
        textContentColor = SmartLedgerColors.fgSecondary,
        title = {
            Text(title, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                label = { Text(label) },
                prefix = prefix?.let { { Text(it) } },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SmartLedgerColors.accent,
                    focusedLabelColor = SmartLedgerColors.accent,
                    cursorColor = SmartLedgerColors.accent
                )
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                shape = DialogButtonShape,
                modifier = Modifier.height(44.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SmartLedgerColors.accent),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
                Text(confirmText, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismissRequest,
                shape = DialogButtonShape,
                modifier = Modifier.height(44.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
            ) {
                Text("取消", color = SmartLedgerColors.fgSecondary, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
        }
    )
}
