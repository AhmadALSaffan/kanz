package com.kanz.server

import com.kanz.core.*
import java.time.Duration
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.coroutines.*
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.*
import org.slf4j.LoggerFactory

/**
 * Work that runs by date. It looks at what is due, not at what time it is, so after the server was off
 * it simply finds more items. Each item is claimed in scheduled_runs inside its own transaction.
 */
class Scheduler(private val db: Db, private val ledger: Ledger, private val access: Access, private val bills: BillService, private val transfers: Transfers, private val notices: NoticeService, private val rates: RateService) {
    private val log = LoggerFactory.getLogger("Scheduler")

    fun start(scope: CoroutineScope) = scope.launch {
        var round = 0
        while (isActive) {
            try { if (round++ % 60 == 0) rates.refresh(); runDue() } catch (e: CancellationException) { throw e } catch (e: Exception) { log.error("Scheduled work failed", e) }
            delay(Duration.ofMinutes(1).toMillis())
        }
    }

    suspend fun runDue() { payBills(); topUps(); saveIntoGoals(); remind(); cleanUp() }

    private fun callerFor(userId: String): Caller? = Users.selectAll().where { (Users.id eq userId) and Users.deletedAt.isNull() }.singleOrNull()
        ?.let { Caller(userId, "", it[Users.name], ZoneId.of(it[Users.timeZone]), it[Users.demoGroup], it[Users.isDemo], "scheduler") }
    private fun today(caller: Caller): LocalDate = ledger.now().atZone(caller.zone).toLocalDate()
    /** False when another run already took this item. */
    private fun claim(kind: String, itemId: String, due: LocalDate, ok: Boolean) =
        ScheduledRuns.insertIgnore { it[ScheduledRuns.kind] = kind; it[ScheduledRuns.itemId] = itemId; it[dueDate] = due; it[ScheduledRuns.ok] = ok; it[ranAt] = ledger.now().db() }.insertedCount == 1

    /**
     * Pays and records in one transaction. When the payment is refused (not enough money), that transaction
     * is rolled back and a second one records the failure, so the item is not tried again every minute.
     */
    private suspend fun attempt(kind: String, itemId: String, due: LocalDate, pay: () -> Unit, failed: (ErrorCode) -> Unit) {
        try { db.tx { if (claim(kind, itemId, due, true)) pay() } }
        catch (e: ApiException) { db.tx { if (claim(kind, itemId, due, false)) failed(e.code) } }
    }

    private suspend fun payBills() {
        val latest = ledger.now().atZone(ZoneId.of("UTC")).toLocalDate().plusDays(2)
        val due = db.tx {
            Bills.join(Billers, JoinType.INNER, Bills.billerId, Billers.id).selectAll().where { Bills.paidAt.isNull() and (Billers.autoPay eq true) and (Bills.dueDate lessEq latest) }
                .mapNotNull { row -> callerFor(row[Billers.userId])?.takeIf { today(it) >= row[Bills.dueDate].minusDays(1) }?.let { Triple(it, row[Bills.id], row) } }
                .filter { (_, id, row) -> ScheduledRuns.selectAll().where { (ScheduledRuns.kind eq "BILL") and (ScheduledRuns.itemId eq id) and (ScheduledRuns.dueDate eq row[Bills.dueDate]) }.empty() }
        }
        due.forEach { (caller, billId, row) ->
            val args = mapOf("name" to row[Billers.name], "kind" to row[Billers.kind], "amount" to "${row[Bills.amount]}")
            attempt("BILL", billId, row[Bills.dueDate],
                { bills.payBill(caller, billId, access.mainAccount(caller.userId), null, automatic = true); notices.add(caller.userId, NoticeKind.BILL_PAID, args, row[Billers.id]) },
                { if (it != ErrorCode.ALREADY_PAID) notices.add(caller.userId, NoticeKind.BILL_FAILED, args, row[Billers.id]) })
        }
    }

    private suspend fun topUps() {
        val rows = db.tx { TopUps.selectAll().mapNotNull { row -> callerFor(row[TopUps.userId])?.takeIf { today(it) >= row[TopUps.nextRun] }?.let { it to row } } }
        rows.forEach { (caller, row) ->
            var due = row[TopUps.nextRun]
            while (due <= today(caller)) {
                val next = YearMonth.from(due).plusMonths(1).dayOrLast(row[TopUps.day]); val id = row[TopUps.id]
                val args = mapOf("name" to row[TopUps.operator], "amount" to "${row[TopUps.amount]}")
                fun advance() { TopUps.update({ TopUps.id eq id }) { it[nextRun] = next } }
                attempt("TOP_UP", id, due,
                    { access.spendable(caller, row[TopUps.accountId]); bills.topUpNow(caller, row[TopUps.accountId], null, row[TopUps.operator], row[TopUps.phone], Money(row[TopUps.amount]), automatic = true); notices.add(caller.userId, NoticeKind.TOP_UP_DONE, args); advance() },
                    { notices.add(caller.userId, NoticeKind.TOP_UP_FAILED, args); advance() })
                due = next
            }
        }
    }

    private suspend fun saveIntoGoals() {
        val rows = db.tx { Goals.selectAll().where { (Goals.autoSave eq true) and Goals.closedAt.isNull() and Goals.nextRun.isNotNull() }.mapNotNull { row -> callerFor(row[Goals.userId])?.takeIf { today(it) >= row[Goals.nextRun]!! }?.let { it to row } } }
        rows.forEach { (caller, row) ->
            var due = row[Goals.nextRun]!!
            while (due <= today(caller)) {
                val next = YearMonth.from(due).plusMonths(1).dayOrLast(row[Goals.autoDay]); val id = row[Goals.id]
                fun advance(done: Boolean = false) { Goals.update({ Goals.id eq id }) { it[nextRun] = next; if (done) it[autoSave] = false } }
                attempt("GOAL", id, due, {
                    val left = Money(row[Goals.target]) - ledger.balance(row[Goals.accountId])
                    val monthly = Money((row[Goals.target] + row[Goals.months] - 1) / row[Goals.months])
                    if (left.isPositive) transfers.execute(caller, Transfer.IntoGoal(access.mainAccount(caller.userId), id, minOf(left, monthly), automatic = true))
                    advance(done = left <= monthly)
                }, { notices.add(caller.userId, NoticeKind.SAVING_FAILED, mapOf("name" to row[Goals.name]), id); advance() })
                due = next
            }
        }
    }

    /** Reminders: a bill due tomorrow or today, and a document that expires within 60 days. */
    private suspend fun remind() = db.tx {
        val utc = ledger.now().atZone(ZoneId.of("UTC")).toLocalDate()
        Bills.join(Billers, JoinType.INNER, Bills.billerId, Billers.id).selectAll().where { Bills.paidAt.isNull() and (Bills.dueDate lessEq utc.plusDays(2)) and (Bills.dueDate greaterEq utc.minusDays(3)) }.toList().forEach { row ->
            val caller = callerFor(row[Billers.userId]) ?: return@forEach
            if (today(caller) >= row[Bills.dueDate].minusDays(1)) notices.add(caller.userId, NoticeKind.BILL_DUE,
                mapOf("name" to row[Billers.name], "kind" to row[Billers.kind], "amount" to "${row[Bills.amount]}", "date" to "${row[Bills.dueDate]}", "auto" to "${row[Billers.autoPay]}"), row[Billers.id], "bill:${row[Bills.id]}")
        }
        Documents.selectAll().where { (Documents.expiry lessEq utc.plusDays(60)) and (Documents.expiry greaterEq utc) }.toList().forEach { row ->
            if (callerFor(row[Documents.userId]) != null) notices.add(row[Documents.userId], NoticeKind.DOCUMENT_EXPIRING,
                mapOf("kind" to row[Documents.kind], "person" to row[Documents.person], "date" to "${row[Documents.expiry]}"), row[Documents.id], "document:${row[Documents.id]}:${row[Documents.expiry]}")
        }
    }

    private suspend fun cleanUp() = db.tx {
        val now = ledger.now()
        Users.deleteWhere { (emailVerified eq false) and (createdAt less now.minus(Duration.ofHours(24)).db()) and (isDemoTemplate eq false) }
        Users.select(Users.demoGroup).where { (Users.isDemo eq true) and (Users.demoExpiresAt less now.db()) and Users.demoGroup.isNotNull() }.map { it[Users.demoGroup]!! }.distinct().forEach { group ->
            exec("select purge_demo(?)", listOf(TextColumnType() to group), org.jetbrains.exposed.v1.core.statements.StatementType.SELECT) { }
        }
        EmailCodes.deleteWhere { expiresAt less now.minus(Duration.ofDays(1)).db() }
        RefreshTokens.deleteWhere { expiresAt less now.db() }
        IdempotencyKeys.deleteWhere { createdAt less now.minus(Duration.ofDays(7)).db() }
        Unit
    }
}
