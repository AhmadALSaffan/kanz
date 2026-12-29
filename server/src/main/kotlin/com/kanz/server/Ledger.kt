package com.kanz.server

import com.kanz.core.*
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.*

const val FUNDING = "system-funding"
const val OUTSIDE = "system-outside"

/** One side of a transaction. [title] is what the owner of that account sees. */
data class Line(val accountId: String, val amount: Money, val title: String, val counterpartyId: String? = null)

/** A complete, balanced movement of money. Building one that does not add up to zero is impossible. */
data class Posting(
    val kind: TxKind, val category: Category, val lines: List<Line>, val createdBy: String?, val note: String? = null,
    val icon: BillerKind? = null, val detail: String? = null, val cardId: String? = null,
) {
    init { require(lines.size >= 2 && lines.map { it.amount }.sum().isZero) { "Unbalanced posting" } }
}

/**
 * The only code that writes money. Every function runs inside the caller's transaction,
 * so the movement and whatever caused it (a bill, a goal) are saved together or not at all.
 */
class Ledger(val clock: Clock) {
    fun now(): Instant = clock.instant().truncatedTo(ChronoUnit.MICROS)

    fun balance(accountId: String): Money {
        val total = Entries.amount.sum()
        return Money(Entries.select(total).where { Entries.accountId eq accountId }.single()[total] ?: 0)
    }

    /** Locks accounts in a fixed order, so two opposite transfers can never wait for each other. */
    private fun lock(ids: Collection<String>) {
        Accounts.select(Accounts.id).where { Accounts.id inList ids }.orderBy(Accounts.id).forUpdate().toList()
    }

    fun post(posting: Posting, at: Instant = now()): String {
        val users = posting.lines.filter { it.accountId != FUNDING && it.accountId != OUTSIDE }
        lock(users.map { it.accountId })
        users.filter { it.amount.halalas < 0 }.forEach { line ->
            val available = balance(line.accountId)
            if (available + line.amount < Money.ZERO) refuse(ErrorCode.INSUFFICIENT_FUNDS, "available" to available.halalas.toString())
        }
        return write(posting, at)
    }

    /** Writes without a balance check. Used by [post] and for building the demo history. */
    fun write(posting: Posting, at: Instant): String {
        val txId = Ids.new()
        Transactions.insert {
            it[id] = txId; it[reference] = Ids.reference(); it[kind] = posting.kind.name; it[category] = posting.category.name
            it[note] = posting.note; it[icon] = posting.icon?.name; it[detail] = posting.detail; it[cardId] = posting.cardId
            it[createdBy] = posting.createdBy; it[createdAt] = at.db()
        }
        posting.lines.forEach { line ->
            Entries.insert {
                it[id] = Ids.new(); it[transactionId] = txId; it[accountId] = line.accountId; it[amount] = line.amount.halalas
                it[title] = line.title; it[counterpartyId] = line.counterpartyId; it[createdAt] = at.db()
            }
        }
        return txId
    }

    private val joined get() = Entries.join(Transactions, JoinType.INNER, Entries.transactionId, Transactions.id)
        .join(Users, JoinType.LEFT, Transactions.createdBy, Users.id)

    fun transaction(txId: String, accountId: String): TransactionDto =
        joined.selectAll().where { (Entries.transactionId eq txId) and (Entries.accountId eq accountId) }.single().toTransaction()

    data class Filter(
        val accounts: List<String>, val card: String? = null, val category: Category? = null, val direction: Direction = Direction.ALL,
        val text: String? = null, val from: Instant? = null, val until: Instant? = null, val entryId: String? = null,
    )

    fun list(filter: Filter, limit: Int, cursor: String? = null): TransactionPage {
        val query = joined.selectAll().where { Entries.accountId inList filter.accounts }
        filter.card?.let { query.andWhere { Transactions.cardId eq it } }
        filter.entryId?.let { query.andWhere { Entries.id eq it } }
        filter.category?.let { query.andWhere { Transactions.category eq it.name } }
        filter.from?.let { query.andWhere { Entries.createdAt greaterEq it.db() } }
        filter.until?.let { query.andWhere { Entries.createdAt less it.db() } }
        when (filter.direction) {
            Direction.IN -> query.andWhere { Entries.amount greater 0L }
            Direction.OUT -> query.andWhere { Entries.amount less 0L }
            Direction.ALL -> Unit
        }
        filter.text?.trim()?.takeIf { it.isNotEmpty() }?.let { text ->
            val pattern = LikePattern("%" + text.lowercase().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%", '\\')
            val amount = Money.parse(text)?.halalas
            query.andWhere {
                val words = (Entries.title.lowerCase() like pattern) or (Transactions.note.lowerCase() like pattern)
                if (amount == null) words else words or (Entries.amount inList listOf(amount, -amount))
            }
        }
        cursor?.let {
            val at = Instant.ofEpochSecond(0).plus(it.substringBefore('_').toLongOrNull() ?: refuse(ErrorCode.VALIDATION), ChronoUnit.MICROS).db()
            val id = it.substringAfter('_')
            query.andWhere { (Entries.createdAt less at) or ((Entries.createdAt eq at) and (Entries.id less id)) }
        }
        val rows = query.orderBy(Entries.createdAt to SortOrder.DESC, Entries.id to SortOrder.DESC).limit(limit + 1).toList()
        val next = if (rows.size > limit) rows[limit - 1].let {
            "${ChronoUnit.MICROS.between(Instant.EPOCH, it[Entries.createdAt].toInstant())}_${it[Entries.id]}"
        } else null
        return TransactionPage(rows.take(limit).map { it.toTransaction() }, next)
    }

    /** Money that left [accountId] per month and category, without moves to the owner's own accounts and goals. */
    fun spending(accountId: String, from: Instant, zone: ZoneId): Map<java.time.YearMonth, Map<Category, Money>> =
        Entries.join(Transactions, JoinType.INNER, Entries.transactionId, Transactions.id)
            .select(Entries.amount, Entries.createdAt, Transactions.category)
            .where { (Entries.accountId eq accountId) and (Entries.amount less 0L) and (Entries.createdAt greaterEq from.db()) and (Transactions.category neq Category.SAVING.name) }
            .groupBy { java.time.YearMonth.from(it[Entries.createdAt].atZoneSameInstant(zone)) }
            .mapValues { (_, rows) ->
                rows.groupBy { Category.valueOf(it[Transactions.category]) }.mapValues { (_, r) -> Money(-r.sumOf { it[Entries.amount] }) }
            }

    private fun ResultRow.toTransaction() = TransactionDto(
        id = this[Entries.id], accountId = this[Entries.accountId], reference = this[Transactions.reference],
        kind = TxKind.valueOf(this[Transactions.kind]), category = Category.valueOf(this[Transactions.category]),
        amount = Money(this[Entries.amount]), title = this[Entries.title], counterpartyId = this[Entries.counterpartyId],
        note = this[Transactions.note], icon = this[Transactions.icon]?.let(BillerKind::valueOf), detail = this[Transactions.detail],
        cardId = this[Transactions.cardId], byName = this.getOrNull(Users.name), at = this[Entries.createdAt].api(),
    )
}
