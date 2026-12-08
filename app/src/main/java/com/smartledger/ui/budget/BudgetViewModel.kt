package com.smartledger.ui.budget

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.smartledger.SmartLedgerApp
import com.smartledger.data.db.dao.CategoryTotal
import com.smartledger.data.db.entity.Budget
import com.smartledger.data.db.entity.Category
import com.smartledger.data.db.entity.CategoryBudget
import com.smartledger.util.DateUtil
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class BudgetViewModel(application: Application) : AndroidViewModel(application) {

    private val budgetRepo = (application as SmartLedgerApp).budgetRepository
    private val transactionRepo = (application as SmartLedgerApp).transactionRepository
    private val categoryRepo = (application as SmartLedgerApp).categoryRepository
    private val prefs = application.getSharedPreferences("smart_ledger", Context.MODE_PRIVATE)

    private val currentYearMonth = DateUtil.getCurrentYearMonth()
    private val monthStart = DateUtil.getMonthStartTime(currentYearMonth)
    private val monthEnd = DateUtil.getMonthEndTime(currentYearMonth)

    private val _budget = MutableStateFlow<Budget?>(null)
    val budget: StateFlow<Budget?> = _budget

    val monthExpense: Flow<Double> = transactionRepo.getExpenseSum(monthStart, monthEnd)
    val monthIncome: Flow<Double> = transactionRepo.getIncomeSum(monthStart, monthEnd)

    val expenseByCategory: Flow<List<CategoryTotal>> =
        transactionRepo.getExpenseGroupByCategory(monthStart, monthEnd)

    val categories: Flow<List<Category>> = categoryRepo.getAll()

    /** 本月各分类已保存的预算。没有记录表示该分类尚未单独设置。 */
    val categoryBudgets: StateFlow<List<CategoryBudget>> = _budget
        .flatMapLatest { current ->
            val id = current?.id
            if (id == null || id == 0L) {
                flowOf(emptyList())
            } else {
                budgetRepo.getCategoryBudgets(id)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _categoryOrder = MutableStateFlow(loadOrder())
    val categoryOrder: StateFlow<List<Long>> = _categoryOrder

    init {
        loadBudget()
    }

    private fun loadBudget() {
        viewModelScope.launch {
            val current = budgetRepo.getBudgetByMonth(currentYearMonth)
            if (current != null) {
                _budget.value = current
                return@launch
            }
            _budget.value = copyLatestBudgetDesign()
        }
    }

    /**
     * 本月还没有预算时，沿用最近一次保存的总预算和分类预算。
     * 图标和排序本来就按分类保存，不随月份变化。
     */
    private suspend fun copyLatestBudgetDesign(): Budget? {
        val previous = budgetRepo.getLatestBudgetBefore(currentYearMonth) ?: return null
        val lines = budgetRepo.getCategoryBudgetsList(previous.id)
        if (previous.totalExpenseLimit == null && lines.isEmpty()) return null
        val newId = budgetRepo.insertBudget(
            previous.copy(
                id = 0,
                yearMonth = currentYearMonth,
                createdAt = System.currentTimeMillis()
            )
        )
        for (line in lines) {
            budgetRepo.insertCategoryBudget(
                line.copy(id = 0, budgetId = newId)
            )
        }
        return budgetRepo.getBudgetByMonth(currentYearMonth)
    }

    fun saveBudget(totalIncomeTarget: Double?, totalExpenseLimit: Double?) {
        viewModelScope.launch {
            if (totalExpenseLimit != null &&
                BudgetCap.exceeds(totalExpenseLimit, categoryBudgets.value.map { it.amountLimit })
            ) {
                return@launch
            }
            val existing = budgetRepo.getBudgetByMonth(currentYearMonth)
            if (existing != null) {
                budgetRepo.updateBudget(
                    existing.copy(
                        totalIncomeTarget = totalIncomeTarget,
                        totalExpenseLimit = totalExpenseLimit
                    )
                )
            } else {
                budgetRepo.insertBudget(
                    Budget(
                        yearMonth = currentYearMonth,
                        totalIncomeTarget = totalIncomeTarget,
                        totalExpenseLimit = totalExpenseLimit
                    )
                )
            }
            loadBudget()
        }
    }

    /** 单独保存某一个支出分类的本月预算。 */
    fun saveCategoryBudget(categoryId: Long, amount: Double) {
        if (amount < 0 || amount.isNaN() || amount.isInfinite()) return
        viewModelScope.launch {
            val total = _budget.value?.totalExpenseLimit ?: DEFAULT_TOTAL
            val existingAmounts = categoryBudgets.value.map { it.categoryId to it.amountLimit }
            if (BudgetCap.exceedsAfterReplacing(total, existingAmounts, categoryId, amount)) {
                return@launch
            }
            val monthBudget = ensureMonthBudget()
            val existing = budgetRepo.findCategoryBudget(monthBudget.id, categoryId)
            if (existing != null) {
                budgetRepo.updateCategoryBudget(existing.copy(amountLimit = amount))
            } else {
                budgetRepo.insertCategoryBudget(
                    CategoryBudget(
                        budgetId = monthBudget.id,
                        categoryId = categoryId,
                        amountLimit = amount
                    )
                )
            }
        }
    }

    /** 更换分类图标。只写入分类的 icon 字段，预算页按该字段显示。 */
    fun updateCategoryIcon(category: Category, iconKey: String) {
        if (iconKey.isBlank() || category.icon == iconKey) return
        viewModelScope.launch {
            categoryRepo.update(category.copy(icon = iconKey))
        }
    }

    /** 调整预算列表中的分类顺序。 */
    fun moveCategory(orderedIds: List<Long>, categoryId: Long, up: Boolean) {
        val next = BudgetOrder.move(orderedIds, categoryId, up) ?: return
        prefs.edit().putString(KEY_ORDER, next.joinToString(",")).apply()
        _categoryOrder.value = next
    }

    private suspend fun ensureMonthBudget(): Budget {
        val existing = budgetRepo.getBudgetByMonth(currentYearMonth)
        if (existing != null) {
            if (_budget.value?.id != existing.id) {
                _budget.value = existing
            }
            return existing
        }
        budgetRepo.insertBudget(
            Budget(
                yearMonth = currentYearMonth,
                totalIncomeTarget = _budget.value?.totalIncomeTarget,
                totalExpenseLimit = _budget.value?.totalExpenseLimit
            )
        )
        val created = budgetRepo.getBudgetByMonth(currentYearMonth)
            ?: error("月度预算写入后未能读回")
        _budget.value = created
        return created
    }

    private fun loadOrder(): List<Long> {
        return prefs.getString(KEY_ORDER, null)
            ?.split(",")
            ?.mapNotNull { it.toLongOrNull() }
            ?: emptyList()
    }

    companion object {
        private const val KEY_ORDER = "budget_category_order"
        private const val DEFAULT_TOTAL = 8000.0
    }
}
