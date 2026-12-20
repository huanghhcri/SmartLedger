package com.smartledger.data.repository

import androidx.room.withTransaction
import com.smartledger.data.db.AppDatabase
import com.smartledger.data.db.dao.CategoryDao
import com.smartledger.data.db.dao.ProjectDao
import com.smartledger.data.db.dao.TransactionDao
import com.smartledger.data.db.entity.Category
import com.smartledger.data.db.entity.LedgerProject
import com.smartledger.data.db.entity.ProjectItem
import com.smartledger.data.db.entity.Transaction
import com.smartledger.data.project.ProjectBill
import com.smartledger.data.project.ProjectBook
import com.smartledger.data.project.ProjectCommit
import com.smartledger.data.project.ProjectDraft
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

data class ProjectSummary(
    val id: Long,
    val name: String,
    val startTime: Long,
    val endTime: Long,
    val count: Int,
    val total: Double,
    val categoryNames: List<String>,
)

data class ProjectDetail(
    val id: Long,
    val name: String,
    val startTime: Long,
    val endTime: Long,
    val bills: List<ProjectBill>,
)

class ProjectRepository(
    private val database: AppDatabase,
    private val projectDao: ProjectDao,
    private val transactionDao: TransactionDao,
    private val categoryDao: CategoryDao,
) {
    private val seedMutex = Mutex()
    private var seedChecked = false

    fun observeBills(): Flow<List<ProjectBill>> {
        return combine(transactionDao.getAll(), categoryDao.getAll()) { transactions, categories ->
            toBills(transactions, categories)
        }
    }

    fun observeSummaries(): Flow<List<ProjectSummary>> {
        return combine(projectDao.observeAll(), projectDao.observeItems(), observeBills()) { projects, items, bills ->
            val byId = bills.associateBy { it.id }
            projects.map { project ->
                val members = items
                    .filter { it.projectId == project.id }
                    .mapNotNull { byId[it.transactionId] }
                val categoryNames = members
                    .groupBy { it.categoryName }
                    .map { (name, rows) -> name to rows.sumOf { it.amount } }
                    .sortedByDescending { it.second }
                    .map { it.first }
                ProjectSummary(
                    id = project.id,
                    name = project.name,
                    startTime = project.startTime,
                    endTime = project.endTime,
                    count = members.size,
                    total = members.sumOf { it.amount },
                    categoryNames = categoryNames,
                )
            }
        }
    }

    fun observeDetail(id: Long): Flow<ProjectDetail?> {
        return combine(projectDao.observeById(id), projectDao.observeItemIds(id), observeBills()) { project, ids, bills ->
            if (project == null) {
                null
            } else {
                val idSet = ids.toSet()
                ProjectDetail(
                    id = project.id,
                    name = project.name,
                    startTime = project.startTime,
                    endTime = project.endTime,
                    bills = bills.filter { it.id in idSet },
                )
            }
        }
    }

    suspend fun create(name: String, start: Long, end: Long, selected: Set<Long>, bills: List<ProjectBill>): ProjectCommit {
        val prepared = ProjectBook.prepareCreate(name, start, end, selected, bills)
        if (prepared is ProjectCommit.Rejected) return prepared
        val draft = (prepared as ProjectCommit.Ok).draft
        val id = database.withTransaction {
            val newId = projectDao.insert(
                LedgerProject(
                    name = draft.name,
                    startTime = draft.startTime,
                    endTime = draft.endTime,
                    createdAt = System.currentTimeMillis(),
                )
            )
            insertMembers(newId, draft.transactionIds)
            newId
        }
        return ProjectCommit.Ok(draft, id)
    }

    suspend fun update(id: Long, start: Long, end: Long, checked: Set<Long>, bills: List<ProjectBill>): ProjectCommit {
        val project = projectDao.getById(id) ?: return ProjectCommit.Rejected("没有找到这个项目。")
        val current = ProjectDraft(
            name = project.name,
            startTime = project.startTime,
            endTime = project.endTime,
            transactionIds = projectDao.getItemIds(id).toSet(),
        )
        val prepared = ProjectBook.prepareUpdate(current, start, end, checked, bills)
        if (prepared is ProjectCommit.Rejected) return prepared
        val draft = (prepared as ProjectCommit.Ok).draft
        database.withTransaction {
            projectDao.updateRange(id, draft.startTime, draft.endTime)
            projectDao.deleteItems(id)
            insertMembers(id, draft.transactionIds)
        }
        return ProjectCommit.Ok(draft, id)
    }

    suspend fun removeMember(projectId: Long, transactionId: Long) {
        projectDao.deleteItem(projectId, transactionId)
    }

    suspend fun delete(projectId: Long) {
        database.withTransaction {
            projectDao.deleteItems(projectId)
            projectDao.deleteProject(projectId)
        }
    }

    /**
     * 调试包且账本还是空的时候，写入一组示例支出，方便在模拟器里核对项目。
     * 已经有账单时什么都不写。
     */
    suspend fun seedDemoIfEmpty(debuggable: Boolean) {
        if (!debuggable) return
        seedMutex.withLock {
            if (seedChecked) return
            seedChecked = true
            if (transactionDao.getCount() > 0) return
            val year = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
            for (line in ProjectBook.demoTrip()) {
                val categoryId = categoryId(line.category, "expense")
                transactionDao.insert(
                    Transaction(
                        amount = line.amount,
                        type = "expense",
                        categoryId = categoryId,
                        merchant = line.merchant,
                        source = "manual",
                        transactionTime = ProjectBook.at(year, line.month, line.day, 12, 0),
                    )
                )
            }
        }
    }

    private suspend fun insertMembers(projectId: Long, ids: Set<Long>) {
        if (ids.isEmpty()) return
        projectDao.insertItems(ids.map { ProjectItem(projectId, it) })
    }

    private suspend fun categoryId(name: String, type: String): Long {
        val existing = categoryDao.getAllOnce().firstOrNull { it.name == name && it.type == type }
        if (existing != null) return existing.id
        return categoryDao.insert(
            Category(
                name = name,
                icon = "Home",
                color = 0xFF795548,
                type = type,
                sortOrder = 20,
                isDefault = false,
            )
        )
    }

    private fun toBills(transactions: List<Transaction>, categories: List<Category>): List<ProjectBill> {
        val names = categories.associate { it.id to it.name }
        return transactions.filter { it.type == "expense" }.map { transaction ->
            ProjectBill(
                id = transaction.id,
                amount = transaction.amount,
                type = transaction.type,
                merchant = transaction.merchant,
                categoryName = names[transaction.categoryId] ?: "未分类",
                time = transaction.transactionTime,
            )
        }
    }
}
