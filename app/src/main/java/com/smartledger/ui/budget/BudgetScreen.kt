package com.smartledger.ui.budget

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import android.widget.Toast
import com.smartledger.data.db.entity.Category
import com.smartledger.ui.category.CategoryIcons
import com.smartledger.ui.components.SmartLedgerDialog
import com.smartledger.ui.components.SmartLedgerInputDialog
import com.smartledger.ui.theme.SmartLedgerColors
import com.smartledger.util.CurrencyUtil

@Composable
fun BudgetScreen(
    onBack: () -> Unit = {},
    viewModel: BudgetViewModel = viewModel()
) {
    val context = LocalContext.current
    val budget by viewModel.budget.collectAsState()
    val monthExpense by viewModel.monthExpense.collectAsState(initial = 0.0)
    val expenseByCategory by viewModel.expenseByCategory.collectAsState(initial = emptyList())
    val categories by viewModel.categories.collectAsState(initial = emptyList())
    val categoryBudgets by viewModel.categoryBudgets.collectAsState()
    val categoryOrder by viewModel.categoryOrder.collectAsState()

    var showEditDialog by remember { mutableStateOf(false) }
    var editingCategoryBudget by remember { mutableStateOf<Category?>(null) }
    var editingCategoryIcon by remember { mutableStateOf<Category?>(null) }
    val orderedExpenseCategories = BudgetOrder.sort(categories, categoryOrder)
    val budgetByCategory = categoryBudgets.associateBy { it.categoryId }
    val spentByCategory = expenseByCategory.associate { it.categoryId to it.total }

    val totalBudget = budget?.totalExpenseLimit ?: 8000.0
    val remaining = totalBudget - monthExpense
    val usedPercent = if (totalBudget > 0) (monthExpense / totalBudget * 100) else 0.0

    Box(modifier = Modifier.fillMaxSize().background(SmartLedgerColors.bg)) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 80.dp)
        ) {
            // ═══ 顶部栏 ═══
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.Outlined.ArrowBack,
                            contentDescription = "返回",
                            tint = SmartLedgerColors.fg
                        )
                    }
                    Text(
                        text = "预算管理",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = SmartLedgerColors.fg
                    )
                }
            }

            // ═══ 预算总览卡片 ═══
            item {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = SmartLedgerColors.surface)
                ) {
                    Column(modifier = Modifier.padding(24.dp)) {
                        Text(
                            text = "本月总预算",
                            style = MaterialTheme.typography.bodySmall,
                            color = SmartLedgerColors.fgSecondary
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(
                                text = "¥",
                                style = MaterialTheme.typography.titleLarge,
                                color = SmartLedgerColors.fgSecondary,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                            Text(
                                text = CurrencyUtil.format(totalBudget),
                                style = MaterialTheme.typography.displayLarge.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 32.sp
                                ),
                                color = SmartLedgerColors.fg
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        val allocated = categoryBudgets.sumOf { it.amountLimit }
                        val unallocated = totalBudget - allocated
                        if (budget?.totalExpenseLimit != null || categoryBudgets.isNotEmpty()) {
                            Text(
                                text = "已分配 ¥${CurrencyUtil.format(allocated)} · 未分配 ¥${CurrencyUtil.format(unallocated)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (unallocated >= 0) SmartLedgerColors.fgSecondary else SmartLedgerColors.expense
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                        } else {
                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "已用 ¥${CurrencyUtil.format(monthExpense)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = SmartLedgerColors.fgSecondary
                            )
                            Text(
                                text = BudgetCap.balanceText(totalBudget, monthExpense),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (remaining >= 0) SmartLedgerColors.income else SmartLedgerColors.expense
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        // 进度条
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(8.dp)
                                .background(SmartLedgerColors.surfaceHover, RoundedCornerShape(4.dp))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction = (usedPercent / 100).toFloat().coerceIn(0f, 1f))
                                    .height(8.dp)
                                    .background(
                                        if (usedPercent > 80) SmartLedgerColors.expense else SmartLedgerColors.accent,
                                        RoundedCornerShape(4.dp)
                                    )
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (usedPercent > 100) "超出 ${String.format("%.1f", usedPercent - 100)}%" else "${String.format("%.1f", usedPercent)}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = SmartLedgerColors.fgSecondary
                            )
                            Text(
                                text = "剩余 ${getDaysLeftInMonth()} 天",
                                style = MaterialTheme.typography.labelSmall,
                                color = SmartLedgerColors.fgSecondary
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        // 编辑按钮
                        TextButton(
                            onClick = { showEditDialog = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.Edit, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("编辑预算")
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }

            // ═══ 分类预算标题 ═══
            item {
                Text(
                    text = "分类预算",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = SmartLedgerColors.fg,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }

            item { Spacer(modifier = Modifier.height(4.dp)) }

            item {
                Text(
                    text = "点金额单独设置，点图标更换，箭头调整顺序。各分类合计不能超过本月总预算",
                    style = MaterialTheme.typography.bodySmall,
                    color = SmartLedgerColors.fgSecondary,
                    modifier = Modifier.padding(horizontal = 20.dp)
                )
            }

            item { Spacer(modifier = Modifier.height(12.dp)) }

            // ═══ 分类预算列表：每个支出分类单独设金额，未设置的不按月预算分摊 ═══
            if (orderedExpenseCategories.isEmpty()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "暂无支出分类",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SmartLedgerColors.fgSecondary
                        )
                    }
                }
            } else {
                items(orderedExpenseCategories, key = { it.id }) { category ->
                    val limit = budgetByCategory[category.id]?.amountLimit ?: 0.0
                    val spent = spentByCategory[category.id] ?: 0.0
                    val percent = if (limit > 0) (spent / limit * 100) else if (spent > 0) 100.0 else 0.0
                    val index = orderedExpenseCategories.indexOfFirst { it.id == category.id }
                    CategoryBudgetItem(
                        categoryName = category.name,
                        categoryIcon = CategoryIcons.resolve(category.icon, category.name),
                        iconTint = Color(category.color.toInt()),
                        spent = spent,
                        budget = limit,
                        percent = percent,
                        canMoveUp = index > 0,
                        canMoveDown = index in 0 until orderedExpenseCategories.lastIndex,
                        onEditAmount = { editingCategoryBudget = category },
                        onEditIcon = { editingCategoryIcon = category },
                        onMoveUp = {
                            viewModel.moveCategory(
                                orderedExpenseCategories.map { it.id },
                                category.id,
                                up = true
                            )
                        },
                        onMoveDown = {
                            viewModel.moveCategory(
                                orderedExpenseCategories.map { it.id },
                                category.id,
                                up = false
                            )
                        }
                    )
                }
            }
        }
    }

    if (editingCategoryBudget != null) {
        val editing = editingCategoryBudget!!
        val current = budgetByCategory[editing.id]?.amountLimit
        EditCategoryBudgetDialog(
            categoryName = editing.name,
            currentBudget = current,
            onSave = { amount ->
                val existing = categoryBudgets.map { it.categoryId to it.amountLimit }
                if (BudgetCap.exceedsAfterReplacing(totalBudget, existing, editing.id, amount)) {
                    Toast.makeText(context, "分类预算合计不能超过本月总预算", Toast.LENGTH_SHORT).show()
                } else {
                    viewModel.saveCategoryBudget(editing.id, amount)
                    editingCategoryBudget = null
                }
            },
            onDismiss = { editingCategoryBudget = null }
        )
    }

    if (editingCategoryIcon != null) {
        val editing = editingCategoryIcon!!
        CategoryIconDialog(
            categoryName = editing.name,
            selectedKey = editing.icon,
            onSelect = { key ->
                viewModel.updateCategoryIcon(editing, key)
                editingCategoryIcon = null
            },
            onDismiss = { editingCategoryIcon = null }
        )
    }

    // ═══ 编辑预算弹窗 ═══
    if (showEditDialog) {
        EditBudgetDialog(
            currentBudget = totalBudget,
            onSave = { newBudget ->
                val amounts = categoryBudgets.map { it.amountLimit }
                if (BudgetCap.exceeds(newBudget, amounts)) {
                    Toast.makeText(context, "本月总预算不能低于已设置的分类预算合计", Toast.LENGTH_SHORT).show()
                } else {
                    viewModel.saveBudget(null, newBudget)
                    showEditDialog = false
                }
            },
            onDismiss = { showEditDialog = false }
        )
    }
}

@Composable
private fun CategoryBudgetItem(
    categoryName: String,
    categoryIcon: ImageVector,
    iconTint: Color,
    spent: Double,
    budget: Double,
    percent: Double,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onEditAmount: () -> Unit,
    onEditIcon: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    val over = CurrencyUtil.toCents(spent) > CurrencyUtil.toCents(budget)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(iconTint.copy(alpha = 0.16f))
                .clickable(onClick = onEditIcon),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                categoryIcon,
                contentDescription = "更换${categoryName}图标",
                tint = iconTint,
                modifier = Modifier.size(22.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .clickable(onClick = onEditAmount)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = categoryName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = SmartLedgerColors.fg
                )
                Column(horizontalAlignment = Alignment.End) {
                    Row {
                        Text(
                            text = "¥${CurrencyUtil.format(spent)}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = if (over) SmartLedgerColors.expense else SmartLedgerColors.fg
                        )
                        Text(
                            text = " / ¥${CurrencyUtil.format(budget)}",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                            color = SmartLedgerColors.fgSecondary
                        )
                    }
                    if (over) {
                        Text(
                            text = BudgetCap.balanceText(budget, spent),
                            style = MaterialTheme.typography.labelSmall,
                            color = SmartLedgerColors.expense
                        )
                    }
                }
            }

            if (budget > 0 || over) {
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(SmartLedgerColors.surfaceHover, RoundedCornerShape(2.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction = (percent / 100).toFloat().coerceIn(0f, 1f))
                            .height(4.dp)
                            .background(
                                if (over || percent > 80) SmartLedgerColors.expense else SmartLedgerColors.accent,
                                RoundedCornerShape(2.dp)
                            )
                    )
                }
            }
        }

        IconButton(onClick = onMoveUp, enabled = canMoveUp) {
            Icon(
                Icons.Outlined.KeyboardArrowUp,
                contentDescription = "上移",
                tint = if (canMoveUp) SmartLedgerColors.fg else SmartLedgerColors.fgSecondary.copy(alpha = 0.35f)
            )
        }
        IconButton(onClick = onMoveDown, enabled = canMoveDown) {
            Icon(
                Icons.Outlined.KeyboardArrowDown,
                contentDescription = "下移",
                tint = if (canMoveDown) SmartLedgerColors.fg else SmartLedgerColors.fgSecondary.copy(alpha = 0.35f)
            )
        }
    }
}

@Composable
private fun EditCategoryBudgetDialog(
    categoryName: String,
    currentBudget: Double?,
    onSave: (Double) -> Unit,
    onDismiss: () -> Unit
) {
    var budgetText by remember {
        mutableStateOf(CurrencyUtil.toEditableString(currentBudget ?: 0.0))
    }

    SmartLedgerInputDialog(
        onDismissRequest = onDismiss,
        title = "${categoryName}预算",
        label = "本月预算金额",
        value = budgetText,
        onValueChange = { raw ->
            if (raw.isEmpty() || raw.matches(Regex("^\\d{0,9}(\\.\\d{0,2})?$"))) {
                budgetText = raw
            }
        },
        prefix = "¥",
        confirmText = "保存",
        onConfirm = {
            budgetText.toDoubleOrNull()?.let { onSave(it) }
        }
    )
}

@Composable
private fun CategoryIconDialog(
    categoryName: String,
    selectedKey: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    SmartLedgerDialog(
        onDismissRequest = onDismiss,
        title = "更换${categoryName}图标",
        dismissText = "关闭",
        onDismiss = onDismiss,
        scrollable = true,
        content = {
            CategoryIcons.all.chunked(4).forEach { row ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    row.forEach { item ->
                        val selected = item.key == selectedKey
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    if (selected) SmartLedgerColors.accentDim else SmartLedgerColors.surfaceHover
                                )
                                .clickable { onSelect(item.key) },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                item.icon,
                                contentDescription = item.key,
                                tint = if (selected) SmartLedgerColors.accent else SmartLedgerColors.fg,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    )
}

@Composable
private fun EditBudgetDialog(
    currentBudget: Double,
    onSave: (Double) -> Unit,
    onDismiss: () -> Unit
) {
    var budgetText by remember {
        mutableStateOf(com.smartledger.util.CurrencyUtil.toEditableString(currentBudget))
    }

    SmartLedgerInputDialog(
        onDismissRequest = onDismiss,
        title = "编辑月度预算",
        label = "预算金额",
        value = budgetText,
        onValueChange = { budgetText = it },
        prefix = "¥",
        confirmText = "保存",
        onConfirm = {
            budgetText.toDoubleOrNull()?.let { onSave(it) }
        }
    )
}

private fun getDaysLeftInMonth(): Int {
    val cal = java.util.Calendar.getInstance()
    val today = cal.get(java.util.Calendar.DAY_OF_MONTH)
    val maxDay = cal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
    return maxDay - today
}

