package com.smartledger.ui.calendar

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.smartledger.SmartLedgerApp
import com.smartledger.data.db.entity.Category
import com.smartledger.data.db.entity.Transaction
import com.smartledger.util.DateUtil
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn

@OptIn(ExperimentalCoroutinesApi::class)
class BillCalendarViewModel(
    application: Application,
    startMonth: String,
) : AndroidViewModel(application) {

    private val repo = (application as SmartLedgerApp).transactionRepository
    private val categoryRepo = (application as SmartLedgerApp).categoryRepository

    private val _yearMonth = MutableStateFlow(normalize(startMonth))
    val yearMonth: StateFlow<String> = _yearMonth.asStateFlow()

    val transactions: StateFlow<List<Transaction>> = _yearMonth
        .flatMapLatest { month ->
            repo.getByTimeRange(DateUtil.getMonthStartTime(month), DateUtil.getMonthEndTime(month))
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val categories: StateFlow<List<Category>> = categoryRepo.getAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun previousMonth() {
        _yearMonth.value = DateUtil.shiftYearMonth(_yearMonth.value, -1)
    }

    fun nextMonth() {
        val next = DateUtil.shiftYearMonth(_yearMonth.value, 1)
        if (next <= DateUtil.getCurrentYearMonth()) {
            _yearMonth.value = next
        }
    }

    fun isCurrentMonth(): Boolean = _yearMonth.value == DateUtil.getCurrentYearMonth()

    private fun normalize(month: String): String {
        return if (month.matches(Regex("\\d{4}-\\d{2}"))) month else DateUtil.getCurrentYearMonth()
    }
}
