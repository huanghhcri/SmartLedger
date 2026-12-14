package com.smartledger.ui.calendar

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.smartledger.data.db.entity.Category
import com.smartledger.data.db.entity.Transaction
import com.smartledger.ui.theme.SmartLedgerColors
import com.smartledger.util.BillCalendar
import com.smartledger.util.CurrencyUtil
import com.smartledger.util.DateUtil
import java.util.Calendar

@Composable
fun BillCalendarScreen(
    startMonth: String,
    onBack: () -> Unit = {},
) {
    val context = LocalContext.current
    val viewModel: BillCalendarViewModel = viewModel(
        factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                @Suppress("UNCHECKED_CAST")
                return BillCalendarViewModel(
                    context.applicationContext as Application,
                    startMonth,
                ) as T
            }
        }
    )
    val yearMonth by viewModel.yearMonth.collectAsState()
    val transactions by viewModel.transactions.collectAsState()
    val categories by viewModel.categories.collectAsState()
    val isCurrent = viewModel.isCurrentMonth()
    var selectedDay by remember(yearMonth) {
        mutableIntStateOf(initialDay(yearMonth))
    }

    val money = BillCalendar.moneyByDay(
        transactions.map { Triple(it.transactionTime, it.type, it.amount) }
    )
    val dayItems = transactions.filter { BillCalendar.dayOfMonth(it.transactionTime) == selectedDay }
    val dayMoney = money[selectedDay] ?: BillCalendar.DayMoney(0.0, 0.0)

    Column(modifier = Modifier.fillMaxSize().background(SmartLedgerColors.bg)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回", tint = SmartLedgerColors.fg)
            }
            Text("账单日历", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = SmartLedgerColors.fg)
        }
        Text(
            text = "点某一天，只看这一天的账。金额还是原来的账，不会另外记一笔。",
            fontSize = 13.sp,
            lineHeight = 20.sp,
            color = SmartLedgerColors.fgSecondary,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(SmartLedgerColors.surface)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(onClick = { viewModel.previousMonth() }) {
                Icon(Icons.Filled.ChevronLeft, contentDescription = "上一月", tint = SmartLedgerColors.fg)
            }
            Text(
                text = if (isCurrent) "$yearMonth（本月）" else yearMonth,
                fontWeight = FontWeight.SemiBold,
                color = SmartLedgerColors.fg
            )
            IconButton(onClick = { viewModel.nextMonth() }, enabled = !isCurrent) {
                Icon(
                    Icons.Filled.ChevronRight,
                    contentDescription = "下一月",
                    tint = if (isCurrent) SmartLedgerColors.fgSecondary.copy(alpha = 0.4f) else SmartLedgerColors.fg
                )
            }
        }
        WeekHeader()
        MonthGrid(
            yearMonth = yearMonth,
            money = money,
            selectedDay = selectedDay,
            onSelect = { selectedDay = it }
        )
        DaySummary(yearMonth, selectedDay, dayMoney)
        LazyColumn(modifier = Modifier.weight(1f).padding(horizontal = 12.dp)) {
            if (dayItems.isEmpty()) {
                item {
                    Text(
                        "这一天没有账",
                        color = SmartLedgerColors.fgSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                items(dayItems, key = { it.id }) { transaction ->
                    DayRow(transaction, categories)
                }
            }
        }
    }
}

@Composable
private fun WeekHeader() {
    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
        listOf("一", "二", "三", "四", "五", "六", "日").forEach { label ->
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                textAlign = TextAlign.Center,
                color = SmartLedgerColors.fgSecondary,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun MonthGrid(
    yearMonth: String,
    money: Map<Int, BillCalendar.DayMoney>,
    selectedDay: Int,
    onSelect: (Int) -> Unit,
) {
    val blanks = BillCalendar.leadingBlanks(yearMonth)
    val days = BillCalendar.daysInMonth(yearMonth)
    val today = todayDay(yearMonth)
    val cells = List(blanks) { 0 } + (1..days).toList()
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
        cells.chunked(7).forEach { week ->
            Row(modifier = Modifier.fillMaxWidth()) {
                week.forEach { day ->
                    if (day == 0) {
                        Box(modifier = Modifier.weight(1f).height(58.dp))
                    } else {
                        DayCell(
                            day = day,
                            expense = money[day]?.expense ?: 0.0,
                            selected = day == selectedDay,
                            today = day == today,
                            enabled = BillCalendar.canSelect(yearMonth, day),
                            onClick = { onSelect(day) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                repeat(7 - week.size) {
                    Box(modifier = Modifier.weight(1f).height(58.dp))
                }
            }
        }
    }
}

@Composable
private fun DayCell(
    day: Int,
    expense: Double,
    selected: Boolean,
    today: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .height(58.dp)
            .padding(2.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected && enabled) SmartLedgerColors.accentDim else SmartLedgerColors.bg)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = day.toString(),
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            color = when {
                !enabled -> SmartLedgerColors.fgSecondary.copy(alpha = 0.45f)
                selected || today -> SmartLedgerColors.accent
                else -> SmartLedgerColors.fg
            },
            modifier = Modifier.padding(top = 6.dp)
        )
        Text(
            text = if (enabled && expense > 0.0) CurrencyUtil.format(expense) else "",
            fontSize = 10.sp,
            color = SmartLedgerColors.expense,
            maxLines = 1
        )
    }
}

@Composable
private fun DaySummary(yearMonth: String, day: Int, money: BillCalendar.DayMoney) {
    val monthNumber = yearMonth.substringAfter("-").toIntOrNull() ?: 0
    val income = if (money.income > 0.0) " · 收入 ¥${CurrencyUtil.format(money.income)}" else ""
    Text(
        text = "${monthNumber}月${day}日 · 支出 ¥${CurrencyUtil.format(money.expense)}$income",
        fontSize = 13.sp,
        color = SmartLedgerColors.fgSecondary,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
    )
}

@Composable
private fun DayRow(transaction: Transaction, categories: List<Category>) {
    val income = transaction.type == "income"
    val color = if (income) SmartLedgerColors.income else SmartLedgerColors.expense
    val title = transaction.merchant?.takeIf { it.isNotBlank() }
        ?: categories.find { it.id == transaction.categoryId }?.name
        ?: "其他"
    val meta = buildString {
        append(DateUtil.formatTime(transaction.transactionTime))
        if (!transaction.paymentMethod.isNullOrBlank()) {
            append(" · ")
            append(transaction.paymentMethod)
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(color, CircleShape)
        )
        Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = SmartLedgerColors.fg)
            Text(meta, fontSize = 12.sp, color = SmartLedgerColors.fgSecondary)
        }
        Text(
            text = "${if (income) "+" else "-"}¥${CurrencyUtil.format(transaction.amount)}",
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = color
        )
    }
}

private fun initialDay(yearMonth: String): Int {
    if (yearMonth != DateUtil.getCurrentYearMonth()) return 1
    return Calendar.getInstance().get(Calendar.DAY_OF_MONTH)
}

private fun todayDay(yearMonth: String): Int {
    if (yearMonth != DateUtil.getCurrentYearMonth()) return -1
    return Calendar.getInstance().get(Calendar.DAY_OF_MONTH)
}
