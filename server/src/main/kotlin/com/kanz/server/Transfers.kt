package com.kanz.server

import com.kanz.core.*
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.*

/** What to move. Each type has its own strategy below. */
sealed interface Transfer {
    val from: String
    val amount: Money
    val note: String?
    data class ToUser(override val from: String, val userId: String, override val amount: Money, override val note: String?) : Transfer
    data class Abroad(override val from: String, val recipientId: String, override val amount: Money, val rateMicros: Long, override val note: String?) : Transfer
    data class IntoGoal(override val from: String, val goalId: String, override val amount: Money, val automatic: Boolean = false) : Transfer { override val note = null }
    data class OutOfGoal(override val from: String, val goalId: String, override val amount: Money) : Transfer { override val note = null }
}

/** One type of transfer with its own validation and fees. Adding a type never touches the others. */
interface TransferStrategy<T : Transfer> {
    fun prepare(caller: Caller, transfer: T): Posting
    fun after(caller: Caller, transfer: T, txId: String) {}
}

class ToUserStrategy(private val access: Access, private val notices: NoticeService, private val ledger: Ledger) : TransferStrategy<Transfer.ToUser> {
    override fun prepare(caller: Caller, transfer: Transfer.ToUser): Posting {
        if (transfer.userId == caller.userId) refuse(ErrorCode.SAME_ACCOUNT)
        val person = access.person(caller) { Users.id eq transfer.userId } ?: refuse(ErrorCode.USER_NOT_FOUND)
        return Posting(
            TxKind.TRANSFER, Category.TRANSFER,
            listOf(Line(transfer.from, -transfer.amount, person.name, person.userId), Line(access.mainAccount(person.userId), transfer.amount, caller.name, caller.userId)),
            caller.userId, transfer.note,
        )
    }
    override fun after(caller: Caller, transfer: Transfer.ToUser, txId: String) {
        notices.add(transfer.userId, NoticeKind.MONEY_IN, mapOf("name" to caller.name, "amount" to "${transfer.amount.halalas}"), txId)
        Contacts.insertIgnore { it[userId] = caller.userId; it[contactId] = transfer.userId; it[createdAt] = ledger.now().db() }
    }
}

class AbroadStrategy(private val rates: RateService) : TransferStrategy<Transfer.Abroad> {
    override fun prepare(caller: Caller, transfer: Transfer.Abroad): Posting {
        val to = AbroadRecipients.selectAll().where { (AbroadRecipients.id eq transfer.recipientId) and (AbroadRecipients.userId eq caller.userId) }.singleOrNull() ?: refuse(ErrorCode.NOT_FOUND)
        val rate = rates.usable(to[AbroadRecipients.currency])
        // The person approved the rate they saw. If it moved since, they must look again.
        if (rate != transfer.rateMicros) refuse(ErrorCode.CONFLICT, "rateMicros" to "$rate")
        val total = transfer.amount + Rules.abroadFee(transfer.amount)
        val name = to[AbroadRecipients.name]
        return Posting(TxKind.ABROAD, Category.TRANSFER, listOf(Line(transfer.from, -total, name), Line(OUTSIDE, total, name)), caller.userId, transfer.note,
            detail = "${to[AbroadRecipients.currency]}:${Rules.convert(transfer.amount, rate)}")
    }
}

class IntoGoalStrategy(private val access: Access, private val goals: GoalService) : TransferStrategy<Transfer.IntoGoal> {
    override fun prepare(caller: Caller, transfer: Transfer.IntoGoal): Posting {
        val goal = goals.owned(caller.userId, transfer.goalId)
        return Posting(TxKind.GOAL_IN, Category.SAVING, listOf(Line(transfer.from, -transfer.amount, goal[Goals.name]), Line(goal[Goals.accountId], transfer.amount, goal[Goals.name])),
            caller.userId, detail = if (transfer.automatic) "AUTO" else null)
    }
    override fun after(caller: Caller, transfer: Transfer.IntoGoal, txId: String) = goals.announceProgress(caller.userId, transfer.goalId, transfer.amount)
}

class OutOfGoalStrategy(private val goals: GoalService) : TransferStrategy<Transfer.OutOfGoal> {
    override fun prepare(caller: Caller, transfer: Transfer.OutOfGoal): Posting {
        val goal = goals.owned(caller.userId, transfer.goalId)
        return Posting(TxKind.GOAL_OUT, Category.SAVING, listOf(Line(goal[Goals.accountId], -transfer.amount, goal[Goals.name]), Line(transfer.from, transfer.amount, goal[Goals.name])), caller.userId)
    }
}

class Transfers(private val ledger: Ledger, private val access: Access, private val payments: Payments, notices: NoticeService, goals: GoalService, rates: RateService) {
    private val toUser = ToUserStrategy(access, notices, ledger)
    private val abroad = AbroadStrategy(rates)
    private val intoGoal = IntoGoalStrategy(access, goals)
    private val outOfGoal = OutOfGoalStrategy(goals)

    /** Factory: the only place that knows which strategy belongs to which transfer. Call inside a transaction. */
    fun execute(caller: Caller, transfer: Transfer): String {
        checkAmount(transfer.amount)
        access.spendable(caller, transfer.from)
        return when (transfer) {
            is Transfer.ToUser -> run(toUser, caller, transfer)
            is Transfer.Abroad -> run(abroad, caller, transfer)
            is Transfer.IntoGoal -> run(intoGoal, caller, transfer)
            is Transfer.OutOfGoal -> run(outOfGoal, caller, transfer)
        }
    }
    private fun <T : Transfer> run(strategy: TransferStrategy<T>, caller: Caller, transfer: T): String =
        ledger.post(strategy.prepare(caller, transfer)).also { strategy.after(caller, transfer, it) }

    suspend fun send(caller: Caller, key: String, approval: Approval, transfer: Transfer): PaymentResult =
        payments.run(caller, key, approval, transfer) { payments.result(transfer.from, execute(caller, transfer)) }
}
