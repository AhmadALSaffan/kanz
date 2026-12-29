package com.kanz.server

import com.kanz.core.*
import java.time.Duration
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.*

/**
 * The one way a request can move money: limit, idempotency, approval, then one database transaction.
 * A retry with the same key returns the first answer and never pays twice.
 */
class Payments(private val db: Db, private val ledger: Ledger, private val auth: AuthService, private val notices: NoticeService, private val access: Access, private val limiter: RateLimiter) {

    /** [request] describes what is being paid, without the approval. The same key with another request is refused. */
    suspend fun run(caller: Caller, key: String, approval: Approval, request: Any, block: () -> PaymentResult): PaymentResult {
        checkField(key.length in 16..64, "idempotencyKey")
        val hash = KeyedHash("idempotency").of(request.toString())
        db.tx { saved(caller, key, hash) }?.let { return it }
        limiter.check("money", caller.userId, 30, Duration.ofMinutes(1))
        auth.approve(caller, approval)
        return db.tx {
            // A second request with the same key waits here until the first one commits, then finds its answer.
            val mine = IdempotencyKeys.insertIgnore { it[userId] = caller.userId; it[IdempotencyKeys.key] = key; it[requestHash] = hash; it[createdAt] = ledger.now().db() }.insertedCount == 1
            if (!mine) return@tx saved(caller, key, hash) ?: refuse(ErrorCode.CONFLICT)
            val result = block()
            IdempotencyKeys.update({ (IdempotencyKeys.userId eq caller.userId) and (IdempotencyKeys.key eq key) }) { it[response] = Json.encodeToString(result) }
            audit(caller.userId, "MONEY_MOVED", caller.client, result.transactions.joinToString(",") { it.reference })
            result
        }
    }

    private fun saved(caller: Caller, key: String, hash: String): PaymentResult? {
        val row = IdempotencyKeys.selectAll().where { (IdempotencyKeys.userId eq caller.userId) and (IdempotencyKeys.key eq key) }.singleOrNull() ?: return null
        if (row[IdempotencyKeys.requestHash] != hash) refuse(ErrorCode.IDEMPOTENCY_REUSED)
        return row[IdempotencyKeys.response]?.let { Json.decodeFromString<PaymentResult>(it) }
    }

    fun result(accountId: String, vararg txIds: String) = PaymentResult(txIds.map { ledger.transaction(it, accountId) }, ledger.balance(accountId))

    /** Money leaving Kanz: bills, top-ups, fees and purchases. Checks the budget afterwards. */
    fun payOutside(caller: Caller, accountId: String, amount: Money, kind: TxKind, category: Category, title: String, note: String? = null, icon: BillerKind? = null, detail: String? = null, cardId: String? = null): String {
        checkAmount(amount)
        val tx = ledger.post(Posting(kind, category, listOf(Line(accountId, -amount, title), Line(OUTSIDE, amount, title)), caller.userId, note, icon, detail, cardId))
        if (accountId == access.mainAccount(caller.userId)) notices.checkBudget(caller.userId, accountId, category, caller.zone)
        return tx
    }

    suspend fun addMoney(caller: Caller, r: AddMoneyRequest) = run(caller, r.idempotencyKey, r.approval, listOf("add", r.amount, r.accountId)) {
        checkAmount(r.amount)
        val account = access.spendable(caller, r.accountId)
        result(account, ledger.post(Posting(TxKind.ADD_MONEY, Category.INCOME, listOf(Line(FUNDING, -r.amount, ""), Line(account, r.amount, "")), caller.userId)))
    }
}
