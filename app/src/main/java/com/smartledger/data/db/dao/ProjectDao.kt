package com.smartledger.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import com.smartledger.data.db.entity.LedgerProject
import com.smartledger.data.db.entity.ProjectItem
import kotlinx.coroutines.flow.Flow

@Dao
interface ProjectDao {

    @Insert
    suspend fun insert(project: LedgerProject): Long

    @Insert
    suspend fun insertItems(items: List<ProjectItem>)

    @Query("UPDATE projects SET startTime = :startTime, endTime = :endTime WHERE id = :id")
    suspend fun updateRange(id: Long, startTime: Long, endTime: Long)

    @Query("DELETE FROM projects WHERE id = :id")
    suspend fun deleteProject(id: Long)

    @Query("DELETE FROM project_items WHERE projectId = :projectId")
    suspend fun deleteItems(projectId: Long)

    @Query("DELETE FROM project_items WHERE projectId = :projectId AND transactionId = :transactionId")
    suspend fun deleteItem(projectId: Long, transactionId: Long)

    @Query("SELECT * FROM projects WHERE id = :id")
    suspend fun getById(id: Long): LedgerProject?

    @Query("SELECT * FROM projects WHERE id = :id")
    fun observeById(id: Long): Flow<LedgerProject?>

    @Query("SELECT * FROM projects ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<LedgerProject>>

    @Query("SELECT transactionId FROM project_items WHERE projectId = :projectId")
    suspend fun getItemIds(projectId: Long): List<Long>

    @Query("SELECT transactionId FROM project_items WHERE projectId = :projectId")
    fun observeItemIds(projectId: Long): Flow<List<Long>>

    @Query("SELECT * FROM project_items")
    fun observeItems(): Flow<List<ProjectItem>>
}
