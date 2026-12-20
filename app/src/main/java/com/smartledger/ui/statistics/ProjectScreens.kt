package com.smartledger.ui.statistics

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.smartledger.data.project.DayMark
import com.smartledger.data.project.ProjectBill
import com.smartledger.data.project.ProjectBook
import com.smartledger.data.project.ProjectCommit
import com.smartledger.data.repository.ProjectSummary
import com.smartledger.ui.components.LedgerDateSheet
import com.smartledger.ui.components.SmartLedgerDialog
import com.smartledger.ui.theme.SmartLedgerColors
import com.smartledger.util.CurrencyUtil
import kotlinx.coroutines.launch

private val ChartPalette = listOf(
    Color(0xFF6C63FF),
    Color(0xFF5B8DEF),
    Color(0xFFE86A92),
    Color(0xFF2D9D63),
    Color(0xFFA39EAD),
)

private val ChipColumn = 64.dp
private val AmountColumn = 88.dp
private val MarkColumn = 44.dp
private val CardShape = RoundedCornerShape(16.dp)

@Composable
fun ProjectSection(
    projects: List<ProjectSummary>?,
    onCreate: () -> Unit,
    onOpen: (Long) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .clip(CardShape)
            .background(SmartLedgerColors.surface)
            .border(1.dp, SmartLedgerColors.border, CardShape)
            .padding(14.dp),
    ) {
        Text("项目", color = SmartLedgerColors.fg, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        Spacer(modifier = Modifier.height(8.dp))
        when {
            projects == null -> Spacer(modifier = Modifier.height(4.dp))
            projects.isEmpty() -> {
                Text("还没有项目。", color = SmartLedgerColors.fgSecondary, fontSize = 14.sp)
            }
            else -> {
                projects.forEachIndexed { index, project ->
                    if (index > 0) Spacer(modifier = Modifier.height(8.dp))
                    ProjectSummaryCard(project, onClick = { onOpen(project.id) })
                }
            }
        }
        Text(
            text = "新建项目",
            color = SmartLedgerColors.accent,
            fontWeight = FontWeight.Medium,
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 12.dp).clickable(onClick = onCreate),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ProjectSummaryCard(project: ProjectSummary, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(SmartLedgerColors.bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
    ) {
        Text(
            text = project.name,
            color = SmartLedgerColors.fg,
            fontWeight = FontWeight.SemiBold,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = ProjectBook.rangeLabel(project.startTime, project.endTime),
            color = SmartLedgerColors.fgSecondary,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 2.dp),
        )
        Text(
            text = "¥${CurrencyUtil.format(project.total)}",
            color = SmartLedgerColors.fg,
            fontWeight = FontWeight.SemiBold,
            fontSize = 18.sp,
            style = TextStyle(fontFeatureSettings = "tnum"),
            modifier = Modifier.padding(top = 4.dp),
        )
        if (project.categoryNames.isNotEmpty()) {
            FlowRow(
                modifier = Modifier.padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                project.categoryNames.forEach { name ->
                    Text(
                        text = name,
                        color = SmartLedgerColors.accent,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0xFFEDE9FF))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun ProjectEditorScreen(
    projectId: Long?,
    onBack: () -> Unit,
    onDone: () -> Unit,
    viewModel: ProjectViewModel = viewModel(),
) {
    val bills by viewModel.bills.collectAsState()
    val scope = rememberCoroutineScope()
    val adding = projectId != null
    var name by remember { mutableStateOf("") }
    var projectName by remember { mutableStateOf("") }
    val initialRange = remember { ProjectBook.defaultRange() }
    var start by remember { mutableLongStateOf(initialRange.first) }
    var end by remember { mutableLongStateOf(initialRange.second) }
    var checked by remember { mutableStateOf(setOf<Long>()) }
    var original by remember { mutableStateOf(setOf<Long>()) }
    var ready by remember { mutableStateOf(projectId == null) }
    var message by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(projectId) {
        if (projectId == null) return@LaunchedEffect
        viewModel.detail(projectId).collect { detail ->
            if (ready || detail == null) return@collect
            projectName = detail.name
            start = detail.startTime
            end = detail.endTime
            val ids = detail.bills.map { it.id }.toSet()
            checked = ids
            original = ids
            ready = true
        }
    }

    val known = bills.orEmpty()
    val visible = if (ready) ProjectBook.visibleBills(known, start, end) else emptyList()
    val groups = ProjectBook.groupByDay(visible)
    val visibleIds = visible.map { it.id }.toSet()
    val effective = if (adding) {
        ProjectBook.membersAfterEdit(
            original,
            visibleIds,
            checked,
            known.filter { it.type == "expense" }.map { it.id }.toSet(),
        )
    } else {
        checked.intersect(visibleIds)
    }

    Column(modifier = Modifier.fillMaxSize().background(SmartLedgerColors.bg)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回", tint = SmartLedgerColors.fg)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (adding) "添加账单" else "新建项目",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = SmartLedgerColors.fg,
                )
                if (adding && projectName.isNotEmpty()) {
                    Text(projectName, color = SmartLedgerColors.fgSecondary, fontSize = 12.sp)
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 12.dp)
        ) {
            if (!adding) {
                NameCard(name) { name = it }
                Spacer(modifier = Modifier.height(12.dp))
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DateCard(
                    label = "开始日期",
                    value = ProjectBook.dayLabel(start),
                    modifier = Modifier.weight(1f),
                    onClick = { picking = "start" },
                )
                DateCard(
                    label = "结束日期",
                    value = ProjectBook.dayLabel(end),
                    modifier = Modifier.weight(1f),
                    onClick = { picking = "end" },
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "选择已有账单",
                color = SmartLedgerColors.fg,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(modifier = Modifier.height(8.dp))
            if (bills == null || !ready) {
                Spacer(modifier = Modifier.height(24.dp))
            } else if (groups.isEmpty()) {
                Text(
                    text = "这段日期里没有支出。",
                    color = SmartLedgerColors.fgSecondary,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            } else {
                Column(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .clip(CardShape)
                        .background(SmartLedgerColors.surface)
                        .border(1.dp, SmartLedgerColors.border, CardShape)
                ) {
                    groups.forEachIndexed { index, group ->
                        if (index > 0) HorizontalDivider(color = SmartLedgerColors.border)
                        val mark = ProjectBook.dayMark(checked, group.bills.map { it.id })
                        DayHeader(group.label, mark) {
                            checked = ProjectBook.toggleDay(checked, group.bills.map { it.id })
                        }
                        group.bills.forEach { bill ->
                            HorizontalDivider(color = SmartLedgerColors.border)
                            BillSelectRow(bill, bill.id in checked) {
                                checked = ProjectBook.toggleBill(checked, bill.id)
                            }
                        }
                    }
                }
            }
        }

        if (message != null) {
            Text(
                text = message!!,
                color = SmartLedgerColors.expense,
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }
        HorizontalDivider(color = SmartLedgerColors.border)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SmartLedgerColors.surface)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("已选 ${ProjectBook.count(known, effective)} 笔", color = SmartLedgerColors.fgSecondary, fontSize = 13.sp)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "¥${CurrencyUtil.format(ProjectBook.total(known, effective))}",
                color = SmartLedgerColors.fg,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                style = TextStyle(fontFeatureSettings = "tnum"),
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    if (saving) return@Button
                    saving = true
                    message = null
                    scope.launch {
                        val result = try {
                            if (projectId == null) {
                                viewModel.create(name, start, end, effective, known)
                            } else {
                                viewModel.update(projectId, start, end, checked, known)
                            }
                        } finally {
                            saving = false
                        }
                        when (result) {
                            is ProjectCommit.Ok -> onDone()
                            is ProjectCommit.Rejected -> message = result.message
                        }
                    }
                },
                enabled = !saving,
                shape = RoundedCornerShape(50),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SmartLedgerColors.accent,
                    contentColor = Color.White,
                ),
                contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
            ) {
                Text("完成", fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            }
        }
    }

    if (picking != null) {
        val choosingStart = picking == "start"
        LedgerDateSheet(
            title = if (choosingStart) "开始日期" else "结束日期",
            initialMillis = if (choosingStart) start else ProjectBook.dayStart(end),
            onConfirm = { day ->
                if (choosingStart) start = day else end = ProjectBook.dayEnd(day)
                picking = null
            },
            onDismiss = { picking = null },
        )
    }
}

@Composable
fun ProjectDetailScreen(
    projectId: Long,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    viewModel: ProjectViewModel = viewModel(),
) {
    val detail by remember(projectId) { viewModel.detail(projectId) }.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf(false) }
    val project = detail

    Column(modifier = Modifier.fillMaxSize().background(SmartLedgerColors.bg)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, SmartLedgerColors.border, RoundedCornerShape(12.dp))
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "返回",
                    tint = SmartLedgerColors.fg,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = project?.name ?: "项目",
                    color = SmartLedgerColors.fg,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (project != null) {
                    Text(
                        text = ProjectBook.rangeLabel(project.startTime, project.endTime),
                        color = SmartLedgerColors.fgSecondary,
                        fontSize = 12.sp,
                    )
                }
            }
            if (project != null) {
                Text(
                    text = "删除项目",
                    color = SmartLedgerColors.expense,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .border(1.dp, SmartLedgerColors.expense.copy(alpha = 0.35f), RoundedCornerShape(50))
                        .clickable { confirmDelete = true }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }

        if (project == null) {
            Spacer(modifier = Modifier.weight(1f))
        } else {
            val ordered = project.bills.sortedWith(compareBy({ it.time }, { it.id }))
            val byCategory = ordered
                .groupBy { it.categoryName }
                .map { (name, rows) -> name to rows.sumOf { it.amount } }
                .sortedByDescending { it.second }
            val maxCategory = byCategory.firstOrNull()?.second ?: 1.0
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CardShape)
                        .background(SmartLedgerColors.surface)
                        .border(1.dp, SmartLedgerColors.border, CardShape)
                        .padding(16.dp),
                ) {
                    Text(
                        text = "¥${CurrencyUtil.format(ordered.sumOf { it.amount })}",
                        color = SmartLedgerColors.fg,
                        fontWeight = FontWeight.Bold,
                        fontSize = 34.sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                    )
                    Text(
                        text = "共 ${ordered.size} 笔",
                        color = SmartLedgerColors.fgSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
                if (byCategory.isNotEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CardShape)
                            .background(SmartLedgerColors.surface)
                            .border(1.dp, SmartLedgerColors.border, CardShape)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        byCategory.forEachIndexed { index, (name, total) ->
                            CategoryBarRow(
                                name = name,
                                total = total,
                                fraction = (total / maxCategory).toFloat(),
                                color = ChartPalette[index % ChartPalette.size],
                            )
                        }
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(CardShape)
                        .background(SmartLedgerColors.surface)
                        .border(1.dp, SmartLedgerColors.border, CardShape)
                        .padding(horizontal = 16.dp),
                ) {
                    if (ordered.isEmpty()) {
                        Text(
                            text = "还没有账单。",
                            color = SmartLedgerColors.fgSecondary,
                            fontSize = 14.sp,
                            modifier = Modifier.padding(vertical = 14.dp),
                        )
                    } else {
                        ordered.forEachIndexed { index, bill ->
                            if (index > 0) HorizontalDivider(color = SmartLedgerColors.border)
                            BillMemberRow(bill) {
                                scope.launch { viewModel.removeMember(projectId, bill.id) }
                            }
                        }
                    }
                    HorizontalDivider(color = SmartLedgerColors.border)
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(Color(0xFFEDE9FF))
                                .clickable(onClick = onAdd)
                                .padding(horizontal = 18.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("+", color = SmartLedgerColors.accent, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("添加账单", color = SmartLedgerColors.accent, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }

    if (confirmDelete) {
        SmartLedgerDialog(
            onDismissRequest = { confirmDelete = false },
            title = "删除项目",
            text = "删除后，这些账单仍保留在账本里。",
            confirmText = "删除",
            confirmColor = SmartLedgerColors.expense,
            onConfirm = {
                confirmDelete = false
                scope.launch {
                    viewModel.delete(projectId)
                    onBack()
                }
            },
            onDismiss = { confirmDelete = false },
        )
    }
}

@Composable
private fun NameCard(name: String, onChange: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(CardShape)
            .background(SmartLedgerColors.surface)
            .border(1.dp, SmartLedgerColors.border, CardShape)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text("项目名称", color = SmartLedgerColors.fgSecondary, fontSize = 12.sp)
        androidx.compose.foundation.text.BasicTextField(
            value = name,
            onValueChange = { value -> onChange(value.take(ProjectBook.NAME_LIMIT)) },
            textStyle = TextStyle(color = SmartLedgerColors.fg, fontSize = 16.sp),
            cursorBrush = SolidColor(SmartLedgerColors.accent),
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            decorationBox = { inner -> inner() },
        )
    }
}

@Composable
private fun DateCard(label: String, value: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier = modifier
            .clip(CardShape)
            .background(SmartLedgerColors.surface)
            .border(1.dp, SmartLedgerColors.border, CardShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Text(label, color = SmartLedgerColors.fgSecondary, fontSize = 12.sp)
        Spacer(modifier = Modifier.height(4.dp))
        Text(value, color = SmartLedgerColors.accent, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    }
}

@Composable
private fun DayHeader(label: String, mark: DayMark?, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(40.dp)
            .then(if (mark != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = SmartLedgerColors.fg, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.width(ChipColumn))
        Spacer(modifier = Modifier.width(AmountColumn))
        Box(modifier = Modifier.width(MarkColumn), contentAlignment = Alignment.Center) {
            if (mark != null) SelectMark(mark)
        }
    }
}

@Composable
private fun BillSelectRow(bill: ProjectBill, checked: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = bill.merchant?.takeIf { it.isNotBlank() } ?: "未填写",
            color = SmartLedgerColors.fg,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        CategoryChip(bill.categoryName)
        AmountText(bill.amount)
        Box(modifier = Modifier.width(MarkColumn), contentAlignment = Alignment.Center) {
            SelectMark(if (checked) DayMark.All else DayMark.None)
        }
    }
}

@Composable
private fun CategoryBarRow(name: String, total: Double, fraction: Float, color: Color) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = name,
            color = SmartLedgerColors.fg,
            fontSize = 13.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.width(48.dp),
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .height(8.dp)
                .clip(RoundedCornerShape(50))
                .background(SmartLedgerColors.bg),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction.coerceIn(0f, 1f))
                    .height(8.dp)
                    .background(color),
            )
        }
        Text(
            text = "¥${CurrencyUtil.format(total)}",
            color = SmartLedgerColors.fg,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
            textAlign = TextAlign.End,
            style = TextStyle(fontFeatureSettings = "tnum"),
            modifier = Modifier.padding(start = 10.dp).width(72.dp),
        )
    }
}

@Composable
private fun BillMemberRow(bill: ProjectBill, onRemove: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(52.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = bill.merchant?.takeIf { it.isNotBlank() } ?: "未填写",
            color = SmartLedgerColors.fg,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Box(modifier = Modifier.width(64.dp), contentAlignment = Alignment.Center) {
            Text(
                text = bill.categoryName,
                color = SmartLedgerColors.accent,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFFEDE9FF))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        Box(modifier = Modifier.width(72.dp), contentAlignment = Alignment.CenterEnd) {
            Text(
                text = "-¥${CurrencyUtil.format(bill.amount)}",
                color = SmartLedgerColors.expense,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                maxLines = 1,
                style = TextStyle(fontFeatureSettings = "tnum"),
            )
        }
        Box(modifier = Modifier.width(40.dp), contentAlignment = Alignment.Center) {
            Text(
                text = "移除",
                color = SmartLedgerColors.accent,
                fontSize = 12.sp,
                modifier = Modifier.clickable(onClick = onRemove),
            )
        }
    }
}

@Composable
private fun CategoryChip(name: String) {
    Box(modifier = Modifier.width(ChipColumn), contentAlignment = Alignment.CenterStart) {
        Text(
            text = name,
            color = SmartLedgerColors.accent,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color(0xFFEDE9FF))
                .padding(horizontal = 8.dp, vertical = 4.dp),
        )
    }
}

@Composable
private fun AmountText(amount: Double) {
    Box(modifier = Modifier.width(AmountColumn), contentAlignment = Alignment.CenterEnd) {
        Text(
            text = "-¥${CurrencyUtil.format(amount)}",
            color = SmartLedgerColors.expense,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            style = TextStyle(fontFeatureSettings = "tnum"),
        )
    }
}

@Composable
private fun SelectMark(mark: DayMark) {
    val on = mark == DayMark.All
    Box(
        modifier = Modifier
            .size(22.dp)
            .clip(RoundedCornerShape(7.dp))
            .background(if (on) SmartLedgerColors.accent else Color.Transparent)
            .border(
                1.5.dp,
                if (on) SmartLedgerColors.accent else SmartLedgerColors.fgSecondary,
                RoundedCornerShape(7.dp),
            ),
        contentAlignment = Alignment.Center,
    ) {
        when (mark) {
            DayMark.All -> Icon(Icons.Outlined.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
            DayMark.Partial -> Box(
                modifier = Modifier
                    .size(width = 10.dp, height = 2.dp)
                    .background(SmartLedgerColors.fgSecondary)
            )
            DayMark.None -> Unit
        }
    }
}
