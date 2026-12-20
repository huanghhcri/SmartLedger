package com.smartledger.data.project

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class ProjectBookTest {

    private val zone = TimeZone.getTimeZone("Asia/Shanghai")
    private val today = ProjectBook.at(2026, 12, 16, 9, 0, zone)

    @Test
    fun selectingTheTripByDayKeepsTheSupermarketOut() {
        val bills = sampleBills()
        val start = ProjectBook.dayStart(bills.first { it.merchant == "酒店" }.time, zone)
        val end = ProjectBook.dayEnd(ProjectBook.at(2026, 12, 8, 12, 0, zone), zone)
        var selected = emptySet<Long>()
        ProjectBook.groupByDay(ProjectBook.visibleBills(bills, start, end, zone), today, zone).forEach { day ->
            if (day.bills.none { it.merchant == "超市" }) {
                selected = ProjectBook.toggleDay(selected, day.bills.map { it.id })
            }
        }

        val saved = commit(bills, "云南旅行", start, end, selected)
        assertEquals(setOf(1L, 2L, 3L, 4L, 5L, 6L), saved.transactionIds)
        assertEquals(2480.0, ProjectBook.total(bills, saved.transactionIds), 0.001)
        assertEquals(6, ProjectBook.count(bills, saved.transactionIds))
        assertEquals(2516.0, ProjectBook.periodExpense(bills), 0.001)
        assertEquals("12月1日–12月8日", ProjectBook.rangeLabel(saved.startTime, saved.endTime, today, zone))
    }

    @Test
    fun incomeAndBillsOutsideTheRangeAreNotSaved() {
        val trip = sampleBills()
        val income = ProjectBill(8, 680.0, "income", "酒店", "住宿", ProjectBook.at(2026, 12, 1, 12, 0, zone))
        val before = ProjectBill(9, 680.0, "expense", "酒店", "住宿", ProjectBook.at(2026, 11, 30, 23, 30, zone))
        val after = ProjectBill(10, 48.0, "expense", "米线", "餐饮", ProjectBook.at(2026, 12, 9, 0, 0, zone))
        val onEnd = ProjectBill(11, 20.0, "expense", "小吃", "餐饮", ProjectBook.at(2026, 12, 8, 23, 59, zone))
        val bills = trip + income + before + after + onEnd
        val start = ProjectBook.dayStart(trip.first().time, zone)
        val end = ProjectBook.dayEnd(ProjectBook.at(2026, 12, 8, 8, 0, zone), zone)
        val visible = ProjectBook.visibleBills(bills, start, end, zone)

        assertTrue(visible.none { it.id == income.id || it.id == before.id || it.id == after.id })
        assertTrue(visible.any { it.id == onEnd.id })

        val onlyIncome = ProjectBook.prepareCreate("云南旅行", start, end, setOf(income.id), bills, zone)
        assertEquals("请至少选择一笔账单。", (onlyIncome as ProjectCommit.Rejected).message)

        val saved = commit(bills, "云南旅行", start, end, visible.map { it.id }.toSet() - 7L)
        assertTrue(onEnd.id in saved.transactionIds)
        assertTrue(income.id !in saved.transactionIds)
        assertTrue(before.id !in saved.transactionIds)
        assertTrue(after.id !in saved.transactionIds)
        assertEquals(2500.0, ProjectBook.total(bills, saved.transactionIds), 0.001)
    }

    @Test
    fun addingAndRemovingChangesTheStoredBills() {
        val bills = sampleBills()
        val start = ProjectBook.at(2026, 12, 1, 0, 0, zone)
        val end = ProjectBook.dayEnd(ProjectBook.at(2026, 12, 8, 0, 0, zone), zone)
        val store = MemoryProjectStore()
        val created = ProjectBook.commitCreate(
            store, "云南旅行", start, end, setOf(1L, 6L), bills, zone
        ) as ProjectCommit.Ok
        assertEquals(setOf(1L, 6L), store.read(created.id)!!.transactionIds)

        val widenedEnd = ProjectBook.dayEnd(ProjectBook.at(2026, 12, 7, 0, 0, zone), zone)
        val added = ProjectBook.commitUpdate(
            store, created.id, start, widenedEnd, setOf(1L, 7L), bills, zone
        ) as ProjectCommit.Ok
        assertEquals(setOf(1L, 7L), store.read(created.id)!!.transactionIds)
        assertEquals(716.0, ProjectBook.total(bills, added.draft.transactionIds), 0.001)

        val removed = ProjectBook.commitRemove(store, created.id, 7L)
        assertEquals(setOf(1L), removed!!.transactionIds)
        assertEquals(setOf(1L), store.read(created.id)!!.transactionIds)
        assertEquals(680.0, ProjectBook.total(bills, removed.transactionIds), 0.001)
        assertEquals(2516.0, ProjectBook.periodExpense(bills), 0.001)
    }

    @Test
    fun narrowingTheRangeKeepsBillsThatAreNoLongerOnScreen() {
        val bills = sampleBills()
        val original = ProjectDraft(
            name = "云南旅行",
            startTime = ProjectBook.at(2026, 12, 1, 0, 0, zone),
            endTime = ProjectBook.dayEnd(ProjectBook.at(2026, 12, 8, 0, 0, zone), zone),
            transactionIds = setOf(1L, 3L),
        )
        val narrowedEnd = ProjectBook.dayEnd(ProjectBook.at(2026, 12, 2, 0, 0, zone), zone)
        val prepared = ProjectBook.prepareUpdate(
            original, original.startTime, narrowedEnd, setOf(1L), bills, zone
        ) as ProjectCommit.Ok
        assertEquals(setOf(1L, 3L), prepared.draft.transactionIds)
    }

    @Test
    fun aPartlySelectedDaySelectsTheRestThenClears() {
        val morning = ProjectBill(5, 200.0, "expense", "早餐", "餐饮", ProjectBook.at(2026, 12, 5, 8, 0, zone))
        val lunch = ProjectBill(12, 36.0, "expense", "午饭", "餐饮", ProjectBook.at(2026, 12, 5, 12, 0, zone))
        val selectedOne = ProjectBook.toggleBill(emptySet(), morning.id)
        assertEquals(DayMark.Partial, ProjectBook.dayMark(selectedOne, listOf(morning.id, lunch.id)))
        val both = ProjectBook.toggleDay(selectedOne, listOf(morning.id, lunch.id))
        assertEquals(setOf(morning.id, lunch.id), both)
        assertEquals(DayMark.All, ProjectBook.dayMark(both, listOf(morning.id, lunch.id)))
        assertEquals(emptySet<Long>(), ProjectBook.toggleDay(both, listOf(morning.id, lunch.id)))
    }

    @Test
    fun blankNameAndReversedDatesAreRejected() {
        val bills = sampleBills()
        val start = ProjectBook.at(2026, 12, 8, 0, 0, zone)
        val end = ProjectBook.at(2026, 12, 1, 0, 0, zone)
        assertEquals(
            "请填写项目名称。",
            (ProjectBook.prepareCreate("  ", start, end, setOf(1L), bills, zone) as ProjectCommit.Rejected).message
        )
        assertEquals(
            "结束日期不能早于开始日期。",
            (ProjectBook.prepareCreate("云南旅行", start, end, setOf(1L), bills, zone) as ProjectCommit.Rejected).message
        )
        assertEquals(
            "项目名称最多 20 个字。",
            (ProjectBook.prepareCreate("云".repeat(21), end, start, setOf(1L), bills, zone) as ProjectCommit.Rejected).message
        )
    }

    @Test
    fun specifiedDatesRoundTripAndDefaultRangeCoversThisMonth() {
        val local = ProjectBook.at(2026, 12, 1, 0, 0, zone)
        val utc = ProjectBook.localDayStartToUtc(local, zone)
        assertEquals(local, ProjectBook.utcToLocalDayStart(utc, zone))
        val (start, end) = ProjectBook.defaultRange(today, zone)
        assertEquals(ProjectBook.at(2026, 12, 1, 0, 0, zone), start)
        assertTrue(ProjectBook.at(2026, 12, 16, 23, 0, zone) <= end)
        assertTrue(ProjectBook.at(2026, 12, 17, 0, 0, zone) > end)
        assertEquals("12月1日", ProjectBook.dayLabel(local, today, zone))
        assertEquals("2025年12月1日", ProjectBook.dayLabel(ProjectBook.at(2025, 12, 1, 0, 0, zone), today, zone))
    }

    private fun sampleBills(): List<ProjectBill> {
        return ProjectBook.demoTrip().mapIndexed { index, line ->
            ProjectBill(
                id = index + 1L,
                amount = line.amount,
                type = "expense",
                merchant = line.merchant,
                categoryName = line.category,
                time = ProjectBook.at(2026, line.month, line.day, 12, 0, zone),
            )
        }
    }

    private fun commit(bills: List<ProjectBill>, name: String, start: Long, end: Long, selected: Set<Long>): ProjectDraft {
        val store = MemoryProjectStore()
        val saved = ProjectBook.commitCreate(store, name, start, end, selected, bills, zone) as ProjectCommit.Ok
        assertEquals(saved.draft, store.read(saved.id))
        return saved.draft
    }
}

private class MemoryProjectStore : ProjectRecordStore {
    private val rows = linkedMapOf<Long, ProjectDraft>()
    private var nextId = 1L

    override fun insert(draft: ProjectDraft): Long {
        val id = nextId++
        rows[id] = draft
        return id
    }

    override fun read(id: Long): ProjectDraft? = rows[id]

    override fun update(id: Long, draft: ProjectDraft) {
        rows[id] = draft
    }
}
