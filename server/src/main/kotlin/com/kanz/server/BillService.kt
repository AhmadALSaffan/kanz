package com.kanz.server

import com.kanz.core.*
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.datetime.toJavaLocalDate
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.*

class BillService(private val db: Db, private val ledger: Ledger, private val access: Access, private val payments: Payments, private val cards: CardService) {
    fun today(caller: Caller): LocalDate = ledger.now().atZone(caller.zone).toLocalDate()

    suspend fun billers(caller: Caller) = db.tx { list(caller.userId) }

    private fun list(userId: String): List<BillerDto> {
        val rows = Billers.selectAll().where { Billers.userId eq userId }.orderBy(Billers.createdAt).toList()
        val bills = Bills.selectAll().where { Bills.billerId inList rows.map { it[Billers.id] } }.orderBy(Bills.dueDate).groupBy { it[Bills.billerId] }
        return rows.map { b ->
            val all = bills[b[Billers.id]].orEmpty().map { it.toBill() }
            BillerDto(b[Billers.id], b[Billers.name], BillerKind.valueOf(b[Billers.kind]), b[Billers.accountNumber], b[Billers.autoPay], b[Billers.repeatsMonthly],
                current = all.firstOrNull { it.paidAt == null }, history = all.takeLast(6))
        }.sortedBy { it.current?.dueDate ?: kotlinx.datetime.LocalDate(9999, 1, 1) }
    }
    private fun ResultRow.toBill() = BillDto(this[Bills.id], Money(this[Bills.amount]), this[Bills.dueDate].api(), this[Bills.usage], this[Bills.paidAt]?.api())
    private fun one(caller: Caller, id: String) = list(caller.userId).firstOrNull { it.id == id } ?: refuse(ErrorCode.NOT_FOUND)
    private fun checkDate(date: LocalDate, caller: Caller) = checkField(date in today(caller).minusYears(1)..today(caller).plusYears(5), "dueDate")

    suspend fun add(caller: Caller, r: NewBillerRequest): BillerDto {
        val name = checkText(r.name, Rules.TITLE_MAX, "name"); val number = checkOptional(r.accountNumber, 30, "accountNumber"); val usage = checkOptional(r.usage, 20, "usage")
        checkAmount(r.amount); checkDate(r.dueDate.toJavaLocalDate(), caller)
        return db.tx {
            if (Billers.selectAll().where { Billers.userId eq caller.userId }.count() >= 50) refuse(ErrorCode.CONFLICT)
            val id = Ids.new()
            Billers.insert {
                it[Billers.id] = id; it[userId] = caller.userId; it[Billers.name] = name; it[kind] = r.kind.name; it[accountNumber] = number
                it[autoPay] = false; it[repeatsMonthly] = r.repeatsMonthly; it[dueDay] = r.dueDate.day; it[createdAt] = ledger.now().db()
            }
            insertBill(id, r.amount, r.dueDate.toJavaLocalDate(), usage)
            one(caller, id)
        }
    }
    fun insertBill(billerId: String, amount: Money, due: LocalDate, usage: String?): String {
        val id = Ids.new()
        Bills.insert { it[Bills.id] = id; it[Bills.billerId] = billerId; it[Bills.amount] = amount.halalas; it[dueDate] = due; it[Bills.usage] = usage }
        return id
    }
    suspend fun addBill(caller: Caller, billerId: String, r: NewBillRequest): BillerDto {
        checkAmount(r.amount); checkDate(r.dueDate.toJavaLocalDate(), caller); val usage = checkOptional(r.usage, 20, "usage")
        return db.tx { one(caller, billerId); insertBill(billerId, r.amount, r.dueDate.toJavaLocalDate(), usage); one(caller, billerId) }
    }
    suspend fun setAutoPay(caller: Caller, billerId: String, on: Boolean) = db.tx {
        if (Billers.update({ (Billers.id eq billerId) and (Billers.userId eq caller.userId) }) { it[autoPay] = on } == 0) refuse(ErrorCode.NOT_FOUND)
        one(caller, billerId)
    }
    suspend fun delete(caller: Caller, billerId: String) = db.tx { if (Billers.deleteWhere { (id eq billerId) and (userId eq caller.userId) } == 0) refuse(ErrorCode.NOT_FOUND) }

    /** Pays one bill inside the current transaction and prepares next month's when the bill repeats. */
    fun payBill(caller: Caller, billId: String, accountId: String, cardId: String?, automatic: Boolean): String {
        val bill = Bills.join(Billers, JoinType.INNER, Bills.billerId, Billers.id).selectAll()
            .where { (Bills.id eq billId) and (Billers.userId eq caller.userId) }.forUpdate().singleOrNull() ?: refuse(ErrorCode.NOT_FOUND)
        if (bill[Bills.paidAt] != null) refuse(ErrorCode.ALREADY_PAID)
        val kind = BillerKind.valueOf(bill[Billers.kind]); val amount = Money(bill[Bills.amount])
        cardId?.let { cards.authorize(caller, it, accountId, amount, PurchaseChannel.ONLINE) }
        val tx = payments.payOutside(caller, accountId, amount, TxKind.BILL, kind.category, bill[Billers.name], icon = kind, detail = if (automatic) "AUTO" else null, cardId = cardId)
        Bills.update({ Bills.id eq billId }) { it[transactionId] = tx; it[paidAt] = ledger.now().db() }
        if (bill[Billers.repeatsMonthly]) {
            val next = YearMonth.from(bill[Bills.dueDate]).plusMonths(1).dayOrLast(bill[Billers.dueDay])
            val exists = !Bills.selectAll().where { (Bills.billerId eq bill[Billers.id]) and (Bills.dueDate greaterEq next) }.empty()
            if (!exists) insertBill(bill[Billers.id], amount, next, null)
        }
        return tx
    }
    suspend fun pay(caller: Caller, r: PayBillsRequest) = payments.run(caller, r.idempotencyKey, r.approval, listOf("bills", r.billIds, r.accountId, r.cardId)) {
        checkField(r.billIds.size in 1..20 && r.billIds.toSet().size == r.billIds.size, "billIds")
        val account = access.spendable(caller, r.accountId)
        payments.result(account, *r.billIds.sorted().map { payBill(caller, it, account, r.cardId, automatic = false) }.toTypedArray())
    }

    suspend fun overview(caller: Caller): PaymentsDto = db.tx {
        val today = today(caller)
        val billers = list(caller.userId)
        val open = billers.mapNotNull { b -> b.current?.let { b to it } }
        // "In the next 7 days" also includes anything overdue: it needs paying even more.
        val (due, later) = open.partition { it.second.dueDate.toJavaLocalDate() <= today.plusDays(7) }
        val scheduled = open.filter { (b, bill) -> b.autoPay || (b to bill) in later }.map { (b, bill) ->
            val date = if (b.autoPay) maxOf(bill.dueDate.toJavaLocalDate().minusDays(1), today) else bill.dueDate.toJavaLocalDate()
            ScheduledDto(bill.id, b.name, b.kind, date.api(), bill.amount, b.autoPay, b.id)
        } + TopUps.selectAll().where { TopUps.userId eq caller.userId }.map {
            ScheduledDto(it[TopUps.id], it[TopUps.operator], BillerKind.MOBILE, it[TopUps.nextRun].api(), Money(it[TopUps.amount]), true, null)
        }
        PaymentsDto(due.map { it.second.amount }.sum(), due.map { it.second.id }, scheduled.sortedBy { it.date })
    }

    // ---- Mobile top-up ----

    fun topUpNow(caller: Caller, accountId: String, cardId: String?, operator: String, phone: String, amount: Money, automatic: Boolean): String {
        cardId?.let { cards.authorize(caller, it, accountId, amount, PurchaseChannel.ONLINE) }
        return payments.payOutside(caller, accountId, amount, TxKind.TOP_UP, Category.TOP_UP, operator, note = "+966 ${phone.take(2)} ${phone.drop(2).take(3)} ${phone.drop(5)}", icon = BillerKind.MOBILE, detail = if (automatic) "AUTO" else null, cardId = cardId)
    }
    suspend fun topUp(caller: Caller, r: TopUpRequest) = payments.run(caller, r.idempotencyKey, r.approval, listOf("topup", r.phone, r.operator, r.amount, r.repeatMonthly, r.accountId, r.cardId)) {
        checkField(Rules.isMobile(r.phone), "phone"); val operator = checkText(r.operator, Rules.TITLE_MAX, "operator")
        val account = access.spendable(caller, r.accountId)
        val tx = topUpNow(caller, account, r.cardId, operator, r.phone, r.amount, automatic = false)
        if (r.repeatMonthly) {
            val today = today(caller)
            TopUps.insert {
                it[id] = Ids.new(); it[userId] = caller.userId; it[accountId] = account; it[phone] = r.phone; it[TopUps.operator] = operator; it[amount] = r.amount.halalas
                it[day] = today.dayOfMonth; it[nextRun] = YearMonth.from(today).plusMonths(1).dayOrLast(today.dayOfMonth)
            }
        }
        payments.result(account, tx)
    }
    suspend fun deleteTopUp(caller: Caller, id: String) = db.tx { if (TopUps.deleteWhere { (TopUps.id eq id) and (userId eq caller.userId) } == 0) refuse(ErrorCode.NOT_FOUND) }
}
