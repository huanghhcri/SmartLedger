package com.smartledger.ui.pending

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.launch
import com.smartledger.ConfirmPaymentActivity
import com.smartledger.service.PendingConfirmBooker
import com.smartledger.service.PendingConfirmStore
import com.smartledger.ui.components.SmartLedgerDialog
import com.smartledger.ui.theme.SmartLedgerColors
import com.smartledger.util.CurrencyUtil
import com.smartledger.util.DateUtil

@Composable
fun PendingConfirmScreen(onBack: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf(emptyList<PendingConfirmStore.Pending>()) }
    var busy by remember { mutableStateOf(false) }
    var confirmBulk by remember { mutableStateOf<String?>(null) }
    val lifecycleOwner = LocalLifecycleOwner.current
    val bookable = PendingConfirmStore.bulkBookable(items)

    DisposableEffect(lifecycleOwner) {
        val observer = object : DefaultLifecycleObserver {
            override fun onResume(owner: LifecycleOwner) {
                items = PendingConfirmStore.list(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Box(modifier = Modifier.fillMaxSize().background(SmartLedgerColors.bg)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = if (items.isEmpty()) 32.dp else 72.dp)
        ) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = "返回",
                            tint = SmartLedgerColors.fg
                        )
                    }
                    Text(
                        text = "待确认",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = SmartLedgerColors.fg
                    )
                }
            }

            if (items.isEmpty()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 32.dp, vertical = 72.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(SmartLedgerColors.accentDim),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Outlined.Check,
                                contentDescription = null,
                                tint = SmartLedgerColors.accent,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "没有待确认的账单",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = SmartLedgerColors.fg
                        )
                    }
                }
            } else {
                item {
                    PendingSummary(items)
                }
                items.forEach { pending ->
                    item(key = pending.id) {
                        PendingRow(
                            pending = pending,
                            onEdit = {
                                context.startActivity(
                                    Intent(context, ConfirmPaymentActivity::class.java).apply {
                                        putExtra(ConfirmPaymentActivity.EXTRA_PENDING_ID, pending.id)
                                    }
                                )
                            },
                            onIgnore = {
                                PendingConfirmStore.ignore(context, pending.id)
                                items = PendingConfirmStore.list(context)
                                Toast.makeText(context, "已忽略", Toast.LENGTH_SHORT).show()
                            },
                            onBook = {
                                if (busy || pending.amount <= 0.0) return@PendingRow
                                busy = true
                                scope.launch {
                                    val ok = PendingConfirmBooker.book(
                                        context,
                                        pending,
                                        pending.amount,
                                        pending.type,
                                        pending.merchant,
                                    )
                                    if (ok) {
                                        PendingConfirmStore.remove(context, pending.id)
                                        com.smartledger.util.NotificationStyle.cancelConfirm(context, pending.id)
                                    }
                                    items = PendingConfirmStore.list(context)
                                    busy = false
                                    Toast.makeText(
                                        context,
                                        if (ok) "已计入" else "保存失败",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        )
                    }
                }
            }
        }
        if (items.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .background(SmartLedgerColors.bg.copy(alpha = 0.94f))
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { confirmBulk = "ignore" },
                    enabled = !busy
                ) {
                    Text("全部忽略", color = SmartLedgerColors.fgSecondary)
                }
                Button(
                    onClick = { if (bookable.isNotEmpty()) confirmBulk = "book" },
                    enabled = !busy && bookable.isNotEmpty(),
                    modifier = Modifier.weight(1f).height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SmartLedgerColors.accent)
                ) {
                    Text("全部计入", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    if (confirmBulk == "ignore") {
        SmartLedgerDialog(
            onDismissRequest = { confirmBulk = null },
            title = "忽略这 ${items.size} 笔？",
            text = "忽略后不再提醒。",
            confirmText = "全部忽略",
            onConfirm = {
                confirmBulk = null
                val count = PendingConfirmStore.ignoreAll(context)
                items = PendingConfirmStore.list(context)
                Toast.makeText(context, "已忽略 $count 笔", Toast.LENGTH_SHORT).show()
            },
            onDismiss = { confirmBulk = null }
        )
    }
    if (confirmBulk == "book") {
        val skipped = items.size - bookable.size
        val skipNote = if (skipped > 0) {
            "还有 $skipped 笔没有金额，需要单独填写。"
        } else {
            "如需修改金额，请点开单笔。"
        }
        SmartLedgerDialog(
            onDismissRequest = { if (!busy) confirmBulk = null },
            title = "计入这 ${bookable.size} 笔？",
            text = "将按当前金额入账。$skipNote",
            confirmText = if (busy) "计入中…" else "全部计入",
            onConfirm = {
                if (busy) return@SmartLedgerDialog
                busy = true
                val batch = bookable
                scope.launch {
                    var booked = 0
                    batch.forEach { pending ->
                        val ok = PendingConfirmBooker.book(
                            context,
                            pending,
                            pending.amount,
                            pending.type,
                            pending.merchant,
                        )
                        if (ok) {
                            PendingConfirmStore.remove(context, pending.id)
                            com.smartledger.util.NotificationStyle.cancelConfirm(context, pending.id)
                            booked++
                        }
                    }
                    items = PendingConfirmStore.list(context)
                    busy = false
                    confirmBulk = null
                    Toast.makeText(context, "已计入 $booked 笔", Toast.LENGTH_SHORT).show()
                }
            },
            onDismiss = { if (!busy) confirmBulk = null }
        )
    }
}

@Composable
private fun PendingSummary(items: List<PendingConfirmStore.Pending>) {
    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(
            text = "${items.size} 笔",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = SmartLedgerColors.fg
        )
        Text(
            text = "提示：记录只留存 30 天，请及时确认。",
            style = MaterialTheme.typography.bodySmall,
            color = SmartLedgerColors.fgSecondary,
            modifier = Modifier.padding(top = 6.dp)
        )
    }
}

@Composable
private fun PendingRow(
    pending: PendingConfirmStore.Pending,
    onEdit: () -> Unit,
    onIgnore: () -> Unit,
    onBook: () -> Unit,
) {
    val amountColor = if (pending.type == "income") {
        SmartLedgerColors.income
    } else {
        SmartLedgerColors.expense
    }
    val title = pending.merchant?.takeIf { it.isNotBlank() } ?: pending.paymentMethod
    val reason = pending.reason?.takeIf { it.isNotBlank() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(SmartLedgerColors.surface)
            .border(1.dp, SmartLedgerColors.border.copy(alpha = 0.7f), RoundedCornerShape(16.dp))
            .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Box(
                modifier = Modifier
                    .padding(top = 6.dp)
                    .size(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(amountColor)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = SmartLedgerColors.fg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = CurrencyUtil.formatWithSymbol(pending.amount, pending.type),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = amountColor
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "${DateUtil.formatDay(pending.transactionTime)} ${DateUtil.formatTime(pending.transactionTime)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = SmartLedgerColors.fgSecondary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = pending.paymentMethod,
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(SmartLedgerColors.surfaceHover)
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                        style = MaterialTheme.typography.labelMedium,
                        color = SmartLedgerColors.fgSecondary
                    )
                }
                if (!pending.rawSnippet.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = pending.rawSnippet,
                        style = MaterialTheme.typography.bodySmall,
                        color = SmartLedgerColors.fgSecondary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (reason != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = reason,
                        style = MaterialTheme.typography.labelMedium,
                        color = SmartLedgerColors.accent
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(0.5.dp)
                .background(SmartLedgerColors.border)
        )
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onEdit) {
                Text("修改", color = SmartLedgerColors.fgSecondary)
            }
            TextButton(onClick = onIgnore) {
                Text("忽略", color = SmartLedgerColors.fg)
            }
            Button(
                onClick = onBook,
                enabled = pending.amount > 0.0,
                modifier = Modifier.weight(1f).height(40.dp),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SmartLedgerColors.accent)
            ) {
                Text("确认入账", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
