package com.smartledger.data.project

import java.util.Calendar
import java.util.TimeZone

/**
 * 项目是已有支出的一份名单。分类合计仍按全部支出计算，不把项目金额再加一次。
 * 日期按设备本地时区分日。
 */
object ProjectBook {

    const val NAME_LIMIT = 20

    data class DemoLine(
        val merchant: String,
        val category: String,
        val amount: Double,
        val month: Int,
        val day: Int,
    )

    fun demoTrip(): List<DemoLine> = listOf(
        DemoLine("酒店", "住宿", 680.0, 12, 1),
        DemoLine("民宿", "住宿", 600.0, 12, 2),
        DemoLine("机票", "交通", 640.0, 12, 3),
        DemoLine("火锅", "餐饮", 312.0, 12, 4),
        DemoLine("早餐", "餐饮", 200.0, 12, 5),
        DemoLine("米线", "餐饮", 48.0, 12, 6),
        DemoLine("超市", "购物", 36.0, 12, 7),
    )

    fun at(
        year: Int,
        month: Int,
        day: Int,
        hour: Int,
        minute: Int,
        zone: TimeZone = TimeZone.getDefault(),
    ): Long {
        val cal = Calendar.getInstance(zone)
        cal.set(Calendar.YEAR, year)
        cal.set(Calendar.MONTH, month - 1)
        cal.set(Calendar.DAY_OF_MONTH, day)
        cal.set(Calendar.HOUR_OF_DAY, hour)
        cal.set(Calendar.MINUTE, minute)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    fun dayStart(time: Long, zone: TimeZone = TimeZone.getDefault()): Long {
        val cal = Calendar.getInstance(zone)
        cal.timeInMillis = time
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    fun dayEnd(time: Long, zone: TimeZone = TimeZone.getDefault()): Long {
        val cal = Calendar.getInstance(zone)
        cal.timeInMillis = dayStart(time, zone)
        cal.add(Calendar.DAY_OF_MONTH, 1)
        return cal.timeInMillis - 1
    }

    /** 日期选择器返回的是 UTC 零点，换成本地这一天的开始。 */
    fun utcToLocalDayStart(utcMillis: Long, zone: TimeZone = TimeZone.getDefault()): Long {
        val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        utc.timeInMillis = utcMillis
        return at(
            utc.get(Calendar.YEAR),
            utc.get(Calendar.MONTH) + 1,
            utc.get(Calendar.DAY_OF_MONTH),
            0,
            0,
            zone,
        )
    }

    fun localDayStartToUtc(localDayStart: Long, zone: TimeZone = TimeZone.getDefault()): Long {
        val local = Calendar.getInstance(zone)
        local.timeInMillis = localDayStart
        val utc = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
        utc.clear()
        utc.set(
            local.get(Calendar.YEAR),
            local.get(Calendar.MONTH),
            local.get(Calendar.DAY_OF_MONTH),
            0,
            0,
            0,
        )
        return utc.timeInMillis
    }

    fun dayLabel(time: Long, today: Long = System.currentTimeMillis(), zone: TimeZone = TimeZone.getDefault()): String {
        val cal = Calendar.getInstance(zone)
        cal.timeInMillis = dayStart(time, zone)
        val now = Calendar.getInstance(zone)
        now.timeInMillis = today
        val monthDay = "${cal.get(Calendar.MONTH) + 1}月${cal.get(Calendar.DAY_OF_MONTH)}日"
        return if (cal.get(Calendar.YEAR) == now.get(Calendar.YEAR)) {
            monthDay
        } else {
            "${cal.get(Calendar.YEAR)}年$monthDay"
        }
    }

    fun rangeLabel(start: Long, end: Long, today: Long = System.currentTimeMillis(), zone: TimeZone = TimeZone.getDefault()): String {
        return dayLabel(start, today, zone) + "–" + dayLabel(end, today, zone)
    }

    /** 新建项目默认看本月 1 日到今天。 */
    fun defaultRange(now: Long = System.currentTimeMillis(), zone: TimeZone = TimeZone.getDefault()): Pair<Long, Long> {
        val cal = Calendar.getInstance(zone)
        cal.timeInMillis = now
        cal.set(Calendar.DAY_OF_MONTH, 1)
        val start = dayStart(cal.timeInMillis, zone)
        return start to dayEnd(now, zone)
    }

    fun visibleBills(bills: List<ProjectBill>, start: Long, end: Long, zone: TimeZone = TimeZone.getDefault()): List<ProjectBill> {
        val from = dayStart(start, zone)
        val to = dayEnd(end, zone)
        return bills
            .filter { it.type == "expense" && it.time in from..to }
            .sortedWith(compareBy({ dayStart(it.time, zone) }, { it.time }, { it.id }))
    }

    fun groupByDay(
        bills: List<ProjectBill>,
        today: Long = System.currentTimeMillis(),
        zone: TimeZone = TimeZone.getDefault(),
    ): List<DayGroup> {
        return bills
            .groupBy { dayStart(it.time, zone) }
            .toSortedMap()
            .map { (day, rows) ->
                DayGroup(
                    dayStart = day,
                    label = dayLabel(day, today, zone),
                    bills = rows.sortedWith(compareBy({ it.time }, { it.id })),
                )
            }
    }

    fun toggleBill(selected: Set<Long>, id: Long): Set<Long> {
        return if (id in selected) selected - id else selected + id
    }

    fun toggleDay(selected: Set<Long>, dayIds: List<Long>): Set<Long> {
        if (dayIds.isEmpty()) return selected
        val day = dayIds.toSet()
        return if (day.all { it in selected }) selected - day else selected + day
    }

    fun dayMark(selected: Set<Long>, dayIds: List<Long>): DayMark {
        if (dayIds.isEmpty() || dayIds.none { it in selected }) return DayMark.None
        return if (dayIds.all { it in selected }) DayMark.All else DayMark.Partial
    }

    fun periodExpense(bills: List<ProjectBill>): Double {
        return bills.filter { it.type == "expense" }.sumOf { it.amount }
    }

    fun total(bills: List<ProjectBill>, ids: Set<Long>): Double {
        return bills.filter { it.type == "expense" && it.id in ids }.sumOf { it.amount }
    }

    fun count(bills: List<ProjectBill>, ids: Set<Long>): Int {
        return bills.count { it.type == "expense" && it.id in ids }
    }

    /**
     * 添加账单时，当前日期范围以外、原本已经在项目里的支出保留。
     * 范围内以这次勾选为准，方便补上遗漏或去掉记错的。
     */
    fun membersAfterEdit(
        original: Set<Long>,
        visibleIds: Set<Long>,
        checked: Set<Long>,
        knownExpenseIds: Set<Long>,
    ): Set<Long> {
        val keptHidden = original.intersect(knownExpenseIds) - visibleIds
        val shown = checked.intersect(visibleIds).intersect(knownExpenseIds)
        return keptHidden + shown
    }

    fun prepareCreate(
        name: String,
        start: Long,
        end: Long,
        selected: Set<Long>,
        bills: List<ProjectBill>,
        zone: TimeZone = TimeZone.getDefault(),
    ): ProjectCommit {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return ProjectCommit.Rejected("请填写项目名称。")
        if (trimmed.length > NAME_LIMIT) return ProjectCommit.Rejected("项目名称最多 $NAME_LIMIT 个字。")
        if (dayStart(end, zone) < dayStart(start, zone)) {
            return ProjectCommit.Rejected("结束日期不能早于开始日期。")
        }
        val visible = visibleBills(bills, start, end, zone)
        val ids = selected.intersect(visible.map { it.id }.toSet())
        if (ids.isEmpty()) return ProjectCommit.Rejected("请至少选择一笔账单。")
        return ProjectCommit.Ok(
            ProjectDraft(
                name = trimmed,
                startTime = dayStart(start, zone),
                endTime = dayEnd(end, zone),
                transactionIds = ids,
            )
        )
    }

    fun prepareUpdate(
        current: ProjectDraft,
        start: Long,
        end: Long,
        checked: Set<Long>,
        bills: List<ProjectBill>,
        zone: TimeZone = TimeZone.getDefault(),
    ): ProjectCommit {
        if (dayStart(end, zone) < dayStart(start, zone)) {
            return ProjectCommit.Rejected("结束日期不能早于开始日期。")
        }
        val visibleIds = visibleBills(bills, start, end, zone).map { it.id }.toSet()
        val known = bills.filter { it.type == "expense" }.map { it.id }.toSet()
        val members = membersAfterEdit(current.transactionIds, visibleIds, checked, known)
        return ProjectCommit.Ok(
            current.copy(
                startTime = dayStart(start, zone),
                endTime = dayEnd(end, zone),
                transactionIds = members,
            )
        )
    }

    fun commitCreate(
        store: ProjectRecordStore,
        name: String,
        start: Long,
        end: Long,
        selected: Set<Long>,
        bills: List<ProjectBill>,
        zone: TimeZone = TimeZone.getDefault(),
    ): ProjectCommit {
        val prepared = prepareCreate(name, start, end, selected, bills, zone)
        if (prepared is ProjectCommit.Rejected) return prepared
        val draft = (prepared as ProjectCommit.Ok).draft
        val id = store.insert(draft)
        val loaded = store.read(id) ?: return ProjectCommit.Rejected("没能保存项目。")
        if (loaded != draft) return ProjectCommit.Rejected("没能保存项目。")
        return ProjectCommit.Ok(loaded, id)
    }

    fun commitUpdate(
        store: ProjectRecordStore,
        id: Long,
        start: Long,
        end: Long,
        checked: Set<Long>,
        bills: List<ProjectBill>,
        zone: TimeZone = TimeZone.getDefault(),
    ): ProjectCommit {
        val current = store.read(id) ?: return ProjectCommit.Rejected("没有找到这个项目。")
        val prepared = prepareUpdate(current, start, end, checked, bills, zone)
        if (prepared is ProjectCommit.Rejected) return prepared
        val draft = (prepared as ProjectCommit.Ok).draft
        store.update(id, draft)
        val loaded = store.read(id) ?: return ProjectCommit.Rejected("没能保存项目。")
        if (loaded != draft) return ProjectCommit.Rejected("没能保存项目。")
        return ProjectCommit.Ok(loaded, id)
    }

    fun commitRemove(store: ProjectRecordStore, id: Long, transactionId: Long): ProjectDraft? {
        val current = store.read(id) ?: return null
        val next = current.copy(transactionIds = current.transactionIds - transactionId)
        store.update(id, next)
        return store.read(id)
    }
}

enum class DayMark { None, Partial, All }

data class ProjectBill(
    val id: Long,
    val amount: Double,
    val type: String,
    val merchant: String?,
    val categoryName: String,
    val time: Long,
)

data class DayGroup(
    val dayStart: Long,
    val label: String,
    val bills: List<ProjectBill>,
)

data class ProjectDraft(
    val name: String,
    val startTime: Long,
    val endTime: Long,
    val transactionIds: Set<Long>,
)

interface ProjectRecordStore {
    fun insert(draft: ProjectDraft): Long
    fun read(id: Long): ProjectDraft?
    fun update(id: Long, draft: ProjectDraft)
}

sealed class ProjectCommit {
    data class Ok(val draft: ProjectDraft, val id: Long = 0) : ProjectCommit()
    data class Rejected(val message: String) : ProjectCommit()
}
