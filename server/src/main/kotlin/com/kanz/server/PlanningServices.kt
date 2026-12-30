package com.kanz.server

import com.kanz.core.*
import java.time.Duration
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.*

class GoalService(private val db: Db, private val ledger: Ledger, private val access: Access, private val notices: NoticeService) {
    fun owned(userId: String, goalId: String): ResultRow =
        Goals.selectAll().where { (Goals.id eq goalId) and (Goals.userId eq userId) and Goals.closedAt.isNull() }.singleOrNull() ?: refuse(ErrorCode.NOT_FOUND)

    fun list(userId: String, zone: ZoneId): List<GoalDto> =
        Goals.selectAll().where { (Goals.userId eq userId) and Goals.closedAt.isNull() }.orderBy(Goals.createdAt).map { dto(it, zone) }

    private fun dto(row: ResultRow, zone: ZoneId): GoalDto {
        val saved = ledger.balance(row[Goals.accountId]); val target = Money(row[Goals.target])
        return GoalDto(row[Goals.id], row[Goals.name], GoalPhoto.valueOf(row[Goals.photo]), saved, target, row[Goals.months], monthly(target, row[Goals.months]), row[Goals.autoSave], expected(row, saved, target, zone), row[Goals.autoDay].takeIf { row[Goals.autoSave] })
    }
    /** Rounded up, so the target is reached within the chosen months. */
    private fun monthly(target: Money, months: Int) = Money((target.halalas + months - 1) / months)

    /** Amount left divided by the average monthly saving of the last 3 months. No date with fewer than 2 deposits. */
    private fun expected(row: ResultRow, saved: Money, target: Money, zone: ZoneId): kotlinx.datetime.LocalDate? {
        if (saved >= target) return null
        val now = ledger.now()
        val rows = Entries.select(Entries.amount, Entries.createdAt).where { (Entries.accountId eq row[Goals.accountId]) and (Entries.createdAt greaterEq now.minus(Duration.ofDays(91)).db()) }.toList()
        if (rows.count { it[Entries.amount] > 0 } < 2) return null
        val net = rows.sumOf { it[Entries.amount] }
        val days = ChronoUnit.DAYS.between(rows.minOf { it[Entries.createdAt].toInstant() }, now).coerceIn(30, 91)
        if (net <= 0) return null
        val left = (target - saved).halalas
        val daysLeft = Math.ceilDiv(Math.multiplyExact(left, days), net)
        return if (daysLeft > 36_500) null else now.atZone(zone).toLocalDate().plusDays(daysLeft).api()
    }

    suspend fun all(caller: Caller) = db.tx { list(caller.userId, caller.zone) }
    suspend fun detail(caller: Caller, id: String) = db.tx {
        val row = owned(caller.userId, id)
        GoalDetailDto(dto(row, caller.zone), ledger.list(Ledger.Filter(listOf(row[Goals.accountId])), 50).items)
    }
    private fun check(r: SaveGoalRequest): String { checkAmount(r.target); checkField(r.months in 1..120, "months"); return checkText(r.name, Rules.TITLE_MAX, "name") }
    suspend fun create(caller: Caller, r: SaveGoalRequest): GoalDto {
        val name = check(r)
        return db.tx {
            if (Goals.selectAll().where { (Goals.userId eq caller.userId) and Goals.closedAt.isNull() }.count() >= 30) refuse(ErrorCode.CONFLICT)
            dto(owned(caller.userId, insert(caller.userId, r.copy(name = name))), caller.zone)
        }
    }
    fun insert(userId: String, r: SaveGoalRequest): String {
        val account = access.open(AccountKind.GOAL, r.name, userId); val id = Ids.new()
        Goals.insert { it[Goals.id] = id; it[Goals.userId] = userId; it[accountId] = account; it[name] = r.name; it[photo] = r.photo.name; it[target] = r.target.halalas; it[months] = r.months; it[autoSave] = false; it[autoDay] = 1; it[createdAt] = ledger.now().db() }
        return id
    }
    suspend fun update(caller: Caller, id: String, r: SaveGoalRequest): GoalDto {
        val name = check(r)
        return db.tx { owned(caller.userId, id); Goals.update({ Goals.id eq id }) { it[Goals.name] = name; it[photo] = r.photo.name; it[target] = r.target.halalas; it[months] = r.months }; dto(owned(caller.userId, id), caller.zone) }
    }
    suspend fun setAutoSave(caller: Caller, id: String, on: Boolean): GoalDto = db.tx {
        owned(caller.userId, id)
        val today = ledger.now().atZone(caller.zone).toLocalDate()
        Goals.update({ Goals.id eq id }) { it[autoSave] = on; it[autoDay] = today.dayOfMonth; it[nextRun] = if (on) YearMonth.from(today).plusMonths(1).dayOrLast(today.dayOfMonth) else null }
        dto(owned(caller.userId, id), caller.zone)
    }
    suspend fun close(caller: Caller, id: String) = db.tx {
        val row = owned(caller.userId, id)
        if (!ledger.balance(row[Goals.accountId]).isZero) refuse(ErrorCode.GOAL_NOT_EMPTY)
        Goals.update({ Goals.id eq id }) { it[closedAt] = ledger.now().db(); it[autoSave] = false }
        Unit
    }

    /** Tells the user when a goal passes 25, 50, 75 or 100 percent. */
    fun announceProgress(userId: String, goalId: String, added: Money) {
        val row = owned(userId, goalId); val target = Money(row[Goals.target]); val saved = ledger.balance(row[Goals.accountId])
        val step = saved.percentOf(target).coerceAtMost(100) / 25 * 25
        if (step == 0 || step <= (saved - added).percentOf(target)) return
        val args = mapOf("name" to row[Goals.name], "percent" to "$step", "left" to "${maxOf(Money.ZERO, target - saved).halalas}")
        notices.add(userId, if (step >= 100) NoticeKind.GOAL_REACHED else NoticeKind.GOAL_PROGRESS, args, goalId, "goal:$goalId:$step:${target.halalas}")
    }
}

class SpendingService(private val db: Db, private val ledger: Ledger, private val access: Access) {
    private fun month(caller: Caller) = YearMonth.from(ledger.now().atZone(caller.zone))

    fun thisMonth(caller: Caller, main: String): Money = month(caller).let { m -> ledger.spending(main, m.startsAt(caller.zone), caller.zone)[m].orEmpty().values.sum() }

    /** Up to six months, starting with the first one that has spending. */
    suspend fun insights(caller: Caller): InsightsDto = db.tx {
        val now = month(caller); val first = now.minusMonths(5)
        val spending = ledger.spending(access.mainAccount(caller.userId), first.startsAt(caller.zone), caller.zone)
        val start = spending.keys.minOrNull() ?: return@tx InsightsDto(emptyList())
        InsightsDto(generateSequence(start) { it.plusMonths(1) }.takeWhile { it <= now }.map { m ->
            val categories = spending[m].orEmpty().map { (c, t) -> CategoryTotal(c, t) }.sortedByDescending { it.total }
            MonthSpending(m.toString(), categories.map { it.total }.sum(), categories)
        }.toList())
    }

    suspend fun budgets(caller: Caller): BudgetsDto = db.tx { budgetsNow(caller) }
    private fun budgetsNow(caller: Caller): BudgetsDto {
        val now = month(caller)
        val spending = ledger.spending(access.mainAccount(caller.userId), now.minusMonths(2).startsAt(caller.zone), caller.zone)
        val budgets = Budgets.selectAll().where { Budgets.userId eq caller.userId }.map {
            val c = Category.valueOf(it[Budgets.category]); BudgetDto(c, Money(it[Budgets.amount]), spending[now]?.get(c) ?: Money.ZERO)
        }.sortedByDescending { it.spent }
        val today = ledger.now().atZone(caller.zone).toLocalDate()
        val used = budgets.map { it.category }.toSet()
        val suggestions = spending.values.flatMap { it.entries }.filter { it.key.isSpending && it.key !in used }.groupBy({ it.key }, { it.value })
            .map { (c, all) -> CategoryTotal(c, all.max()) }.sortedByDescending { it.total }.take(3)
        return BudgetsDto(budgets, now.lengthOfMonth() - today.dayOfMonth + 1, suggestions)
    }
    suspend fun setBudget(caller: Caller, category: Category, limit: Money): BudgetsDto {
        checkAmount(limit); checkField(category.isSpending, "category")
        return db.tx {
            Budgets.upsert(Budgets.userId, Budgets.category) { it[userId] = caller.userId; it[Budgets.category] = category.name; it[amount] = limit.halalas }
            budgetsNow(caller)
        }
    }
    suspend fun deleteBudget(caller: Caller, category: Category): BudgetsDto = db.tx { Budgets.deleteWhere { (userId eq caller.userId) and (Budgets.category eq category.name) }; budgetsNow(caller) }
}
