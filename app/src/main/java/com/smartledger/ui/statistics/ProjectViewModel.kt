package com.smartledger.ui.statistics

import android.app.Application
import android.content.pm.ApplicationInfo
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.smartledger.SmartLedgerApp
import com.smartledger.data.project.ProjectBill
import com.smartledger.data.project.ProjectCommit
import com.smartledger.data.repository.ProjectDetail
import com.smartledger.data.repository.ProjectSummary
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class ProjectViewModel(application: Application) : AndroidViewModel(application) {

    private val repo = (application as SmartLedgerApp).projectRepository

    private val _projects = MutableStateFlow<List<ProjectSummary>?>(null)
    val projects: StateFlow<List<ProjectSummary>?> = _projects

    private val _bills = MutableStateFlow<List<ProjectBill>?>(null)
    val bills: StateFlow<List<ProjectBill>?> = _bills

    init {
        viewModelScope.launch {
            val debuggable = application.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            try {
                repo.seedDemoIfEmpty(debuggable)
            } catch (_: Exception) {
            }
            launch {
                repo.observeSummaries().collect { _projects.value = it }
            }
            launch {
                repo.observeBills().collect { _bills.value = it }
            }
        }
    }

    fun detail(id: Long): Flow<ProjectDetail?> = repo.observeDetail(id)

    suspend fun create(name: String, start: Long, end: Long, selected: Set<Long>, bills: List<ProjectBill>): ProjectCommit {
        return repo.create(name, start, end, selected, bills)
    }

    suspend fun update(id: Long, start: Long, end: Long, checked: Set<Long>, bills: List<ProjectBill>): ProjectCommit {
        return repo.update(id, start, end, checked, bills)
    }

    suspend fun removeMember(projectId: Long, transactionId: Long) {
        repo.removeMember(projectId, transactionId)
    }

    suspend fun delete(projectId: Long) {
        repo.delete(projectId)
    }
}
