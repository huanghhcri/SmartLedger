package com.smartledger.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.smartledger.ui.theme.SmartLedgerColors
import com.smartledger.util.BillCalendar
import java.util.Calendar

/**
 * 从屏幕底部弹出的日期选择。月份和星期用中文，选中的日子是紫色圆点。
 * 返回值是本地这一天的 0 点。
 */
@Composable
fun LedgerDateSheet(
    title: String,
    initialMillis: Long,
    onConfirm: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // 弹窗经常拿不到导航条高度，至少留出一块，让整张日历停在 Home 指示条上方。
    val sheetLift = if (navBottom > 32.dp) navBottom else 56.dp
    val initial = remember(initialMillis) { Calendar.getInstance().apply { timeInMillis = initialMillis } }
    var year by remember(initialMillis) { mutableIntStateOf(initial.get(Calendar.YEAR)) }
    var month by remember(initialMillis) { mutableIntStateOf(initial.get(Calendar.MONTH) + 1) }
    var selected by remember(initialMillis) { mutableLongStateOf(startOfDay(initialMillis)) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = sheetLift)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = SmartLedgerColors.surface,
            ) {
                Column(
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 16.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(bottom = 12.dp)
                            .size(width = 36.dp, height = 4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(SmartLedgerColors.border),
                    )
                    Text(
                        text = title,
                        color = SmartLedgerColors.fg,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = {
                            if (month == 1) {
                                year -= 1
                                month = 12
                            } else {
                                month -= 1
                            }
                        }) {
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowLeft, contentDescription = "上个月", tint = SmartLedgerColors.fg)
                        }
                        Text(
                            text = "${year}年${month}月",
                            modifier = Modifier.weight(1f),
                            textAlign = TextAlign.Center,
                            color = SmartLedgerColors.fg,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp,
                        )
                        IconButton(onClick = {
                            if (month == 12) {
                                year += 1
                                month = 1
                            } else {
                                month += 1
                            }
                        }) {
                            Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "下个月", tint = SmartLedgerColors.fg)
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                        listOf("一", "二", "三", "四", "五", "六", "日").forEach { label ->
                            Text(
                                text = label,
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Center,
                                color = SmartLedgerColors.fgSecondary,
                                fontSize = 12.sp,
                            )
                        }
                    }
                    val yearMonth = "%04d-%02d".format(year, month)
                    val cells = buildList<Int?> {
                        repeat(BillCalendar.leadingBlanks(yearMonth)) { add(null) }
                        for (day in 1..BillCalendar.daysInMonth(yearMonth)) add(day)
                        while (size % 7 != 0) add(null)
                    }
                    cells.chunked(7).forEach { week ->
                        Row(modifier = Modifier.fillMaxWidth()) {
                            week.forEach { day ->
                                Box(
                                    modifier = Modifier.weight(1f).height(44.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (day != null) {
                                        val millis = dayMillis(year, month, day)
                                        val on = startOfDay(selected) == millis
                                        val today = startOfDay(System.currentTimeMillis()) == millis
                                        Box(
                                            modifier = Modifier
                                                .size(36.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    when {
                                                        on -> SmartLedgerColors.accent
                                                        today -> SmartLedgerColors.accent.copy(alpha = 0.12f)
                                                        else -> Color.Transparent
                                                    }
                                                )
                                                .clickable { selected = millis },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(
                                                text = day.toString(),
                                                color = if (on) Color.White else SmartLedgerColors.fg,
                                                fontWeight = if (on || today) FontWeight.SemiBold else FontWeight.Normal,
                                                fontSize = 15.sp,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp)
                            .clip(RoundedCornerShape(50))
                            .background(SmartLedgerColors.accent)
                            .clickable { onConfirm(startOfDay(selected)) }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("确定", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    }
                }
            }
        }
    }
}

private fun startOfDay(time: Long): Long {
    val calendar = Calendar.getInstance()
    calendar.timeInMillis = time
    calendar.set(Calendar.HOUR_OF_DAY, 0)
    calendar.set(Calendar.MINUTE, 0)
    calendar.set(Calendar.SECOND, 0)
    calendar.set(Calendar.MILLISECOND, 0)
    return calendar.timeInMillis
}

private fun dayMillis(year: Int, month: Int, day: Int): Long {
    val calendar = Calendar.getInstance()
    calendar.set(year, month - 1, day, 0, 0, 0)
    calendar.set(Calendar.MILLISECOND, 0)
    return calendar.timeInMillis
}
