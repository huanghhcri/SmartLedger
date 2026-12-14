package com.smartledger.ui.importing

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartledger.service.BillImport
import com.smartledger.service.BillImportApplier
import com.smartledger.ui.theme.SmartLedgerColors
import com.smartledger.util.CurrencyUtil
import com.smartledger.util.DateUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val CheckEmpty = Color(0xFFCFCFC9)

@Composable
fun BillImportScreen(onBack: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var parsed by remember { mutableStateOf<BillImport.Parsed?>(null) }
    var checked by remember { mutableStateOf(setOf<String>()) }
    var busy by remember { mutableStateOf(false) }
    var importOpen by remember { mutableStateOf(true) }
    var alreadyOpen by remember { mutableStateOf(true) }
    var skipOpen by remember { mutableStateOf(true) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            val result = try {
                withContext(Dispatchers.IO) {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: return@withContext BillImport.Parsed(error = "无法读取文件")
                    BillImportApplier.preview(context, bytes)
                }
            } catch (e: Exception) {
                e.printStackTrace()
                BillImport.Parsed(error = BillImport.UNRECOGNIZED)
            }
            parsed = result
            importOpen = true
            alreadyOpen = true
            skipOpen = true
            checked = result.rows
                .filter { it.decision == BillImport.Decision.IMPORT }
                .map { it.orderId + it.type }
                .toSet()
            busy = false
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(SmartLedgerColors.bg)) {
        IconButton(onClick = onBack, modifier = Modifier.padding(start = 8.dp, top = 8.dp)) {
            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回", tint = SmartLedgerColors.fg)
        }
        Text(
            text = "账单导入",
            fontSize = 28.sp,
            fontWeight = FontWeight.SemiBold,
            color = SmartLedgerColors.fg,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
        Text(
            text = "先识别，再核对。已入账的不会再次写入。",
            fontSize = 14.sp,
            lineHeight = 22.sp,
            color = SmartLedgerColors.fgSecondary,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp)
        )
        OutlinedButton(
            onClick = {
                picker.launch(
                    arrayOf(
                        "text/csv",
                        "text/comma-separated-values",
                        "text/plain",
                        "application/vnd.ms-excel",
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                        "*/*",
                    )
                )
            },
            enabled = !busy,
            modifier = Modifier
                .padding(start = 20.dp, end = 20.dp, top = 20.dp)
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = SmartLedgerColors.fg),
            border = androidx.compose.foundation.BorderStroke(1.dp, SmartLedgerColors.border)
        ) {
            Text(if (busy) "读取中…" else "选择账单文件", fontSize = 15.sp, fontWeight = FontWeight.Medium)
        }

        val result = parsed
        if (result?.error != null) {
            Text(
                text = result.error,
                color = SmartLedgerColors.expense,
                modifier = Modifier.padding(20.dp)
            )
        } else if (result != null) {
            val importRows = result.rows.filter { it.decision == BillImport.Decision.IMPORT }
            val alreadyRows = result.rows.filter { it.decision == BillImport.Decision.ALREADY }
            val skipRows = result.rows.filter { it.decision == BillImport.Decision.SKIP }
            val selected = importRows.filter { checked.contains(it.orderId + it.type) }
            FiguresRow(selected.size, alreadyRows.size, skipRows.size)
            LazyColumn(modifier = Modifier.weight(1f).padding(horizontal = 20.dp)) {
                item {
                    SectionHeader("可导入 ${selected.size} 笔", importOpen) { importOpen = !importOpen }
                }
                if (importOpen) {
                    items(importRows, key = { it.orderId + it.type }) { row ->
                        ImportLine(
                            row = row,
                            checked = checked.contains(row.orderId + row.type),
                            onChecked = { on ->
                                val key = row.orderId + row.type
                                checked = if (on) checked + key else checked - key
                            }
                        )
                    }
                }
                item {
                    SectionHeader("已入账 ${alreadyRows.size} 笔", alreadyOpen) { alreadyOpen = !alreadyOpen }
                }
                if (alreadyOpen) {
                    items(alreadyRows, key = { "a" + it.orderId + it.type }) { row ->
                        ImportLine(row, checked = false, onChecked = null)
                    }
                }
                item {
                    SectionHeader("不导入 ${skipRows.size} 笔", skipOpen) { skipOpen = !skipOpen }
                }
                if (skipOpen) {
                    items(skipRows, key = { "s" + it.orderId + it.type }) { row ->
                        ImportLine(row, checked = false, onChecked = null)
                    }
                }
            }
            Column(modifier = Modifier.fillMaxWidth().background(SmartLedgerColors.bg)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(SmartLedgerColors.border)
                )
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            val chosen = importRows.filter { checked.contains(it.orderId + it.type) }
                            val outcome = BillImportApplier.commit(context, chosen)
                            busy = false
                            Toast.makeText(
                                context,
                                "计入 ${outcome.inserted} 笔，并入已有 ${outcome.merged} 笔",
                                Toast.LENGTH_SHORT
                            ).show()
                            parsed = null
                        }
                    },
                    enabled = !busy && selected.isNotEmpty(),
                    modifier = Modifier
                        .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 28.dp)
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SmartLedgerColors.accent)
                ) {
                    Text("计入所选 ${selected.size} 笔", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun FiguresRow(importCount: Int, alreadyCount: Int, skipCount: Int) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 36.dp, bottom = 32.dp)
    ) {
        Figure("可导入", importCount, Modifier.weight(1f))
        Figure("已入账", alreadyCount, Modifier.weight(1f))
        Figure("不导入", skipCount, Modifier.weight(1f))
    }
}

@Composable
private fun Figure(label: String, count: Int, modifier: Modifier = Modifier) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = count.toString(),
            fontSize = 40.sp,
            fontWeight = FontWeight.SemiBold,
            color = SmartLedgerColors.fg
        )
        Text(
            text = label,
            fontSize = 13.sp,
            color = SmartLedgerColors.fgSecondary,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}

@Composable
private fun SectionHeader(text: String, open: Boolean, onClick: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(SmartLedgerColors.border)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
        Text(
            text = text,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = SmartLedgerColors.fg,
            modifier = Modifier.weight(1f)
        )
        Icon(
            imageVector = Icons.Filled.KeyboardArrowDown,
            contentDescription = if (open) "收起" else "展开",
            tint = SmartLedgerColors.fgSecondary,
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer { rotationZ = if (open) 180f else 0f }
        )
        }
    }
}

@Composable
private fun ImportLine(
    row: BillImport.Row,
    checked: Boolean,
    onChecked: ((Boolean) -> Unit)?,
) {
    val amountColor = if (row.type == "income") SmartLedgerColors.income else SmartLedgerColors.expense
    val method = row.payMethod.takeUnless { it.isBlank() || it == "/" }
    val meta = buildString {
        append(DateUtil.formatDay(row.time))
        append(" ")
        append(DateUtil.formatTime(row.time))
        if (method != null) {
            append(" · ")
            append(method)
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.Top
    ) {
        LedgerCheck(checked = checked, onChecked = onChecked)
        Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = row.counterparty ?: row.channel,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = SmartLedgerColors.fg,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = CurrencyUtil.formatWithSymbol(row.amount, row.type.ifBlank { "expense" }),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = amountColor
                )
            }
            Text(
                text = meta,
                fontSize = 13.sp,
                color = SmartLedgerColors.fgSecondary,
                modifier = Modifier.padding(top = 4.dp)
            )
            Text(
                text = row.reason,
                fontSize = 12.sp,
                color = SmartLedgerColors.fgSecondary,
                modifier = Modifier.padding(top = 3.dp)
            )
        }
    }
}

@Composable
private fun LedgerCheck(checked: Boolean, onChecked: ((Boolean) -> Unit)?) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .padding(top = 1.dp)
            .size(22.dp)
            .clip(shape)
            .background(if (checked) SmartLedgerColors.accent else Color.Transparent)
            .border(1.5.dp, if (checked) SmartLedgerColors.accent else CheckEmpty, shape)
            .then(
                if (onChecked != null) {
                    Modifier.clickable { onChecked(!checked) }
                } else {
                    Modifier
                }
            ),
        contentAlignment = Alignment.Center
    ) {
        if (checked) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}
