package com.kanz.server

import com.kanz.core.*
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.*

/** Virtual cards. No full card number exists anywhere: only four generated digits. */
class CardService(private val db: Db, private val ledger: Ledger, private val notices: NoticeService, config: Config) {
    private val pinKey = KeyedHash(config.secret)
    private val clockZone = ZoneId.of("UTC")

    fun issue(userId: String, accountId: String, name: String, color: CardColor, monthlyLimit: Money?, main: Boolean): String {
        val taken = Cards.select(Cards.last4).where { Cards.userId eq userId }.map { it[Cards.last4] }.toSet()
        if (taken.size >= 20) refuse(ErrorCode.CONFLICT)
        val digits = generateSequence { Ids.digits(4) }.first { it !in taken }
        val expires = YearMonth.from(ledger.now().atZone(clockZone)).plusYears(4)
        val cardId = Ids.new()
        Cards.insert {
            it[id] = cardId; it[Cards.userId] = userId; it[Cards.accountId] = accountId; it[Cards.name] = name; it[Cards.color] = color.name
            it[last4] = digits; it[expiry] = "%02d/%02d".format(expires.monthValue, expires.year % 100); it[status] = CardStatus.ACTIVE.name
            it[shoppingLimit] = Money.riyals(8_000).halalas; it[cashLimit] = Money.riyals(2_000).halalas; it[Cards.monthlyLimit] = monthlyLimit?.halalas
            it[online] = true; it[contactless] = main; it[abroad] = false; it[cashMachine] = main; it[isMain] = main; it[createdAt] = ledger.now().db()
        }
        return cardId
    }

    fun list(userId: String): List<CardDto> {
        val holder = Users.select(Users.name).where { Users.id eq userId }.single()[Users.name]
        return Cards.selectAll().where { (Cards.userId eq userId) and (Cards.status neq CardStatus.LOST.name) }
            .orderBy(Cards.isMain to SortOrder.DESC, Cards.createdAt to SortOrder.DESC).map { it.toCard(holder) }
    }
    private fun ResultRow.toCard(holder: String) = CardDto(
        this[Cards.id], this[Cards.name], CardColor.valueOf(this[Cards.color]), this[Cards.last4], holder, this[Cards.expiry], CardStatus.valueOf(this[Cards.status]),
        Money(this[Cards.shoppingLimit]), Money(this[Cards.cashLimit]), this[Cards.monthlyLimit]?.let(::Money),
        this[Cards.online], this[Cards.contactless], this[Cards.abroad], this[Cards.cashMachine], this[Cards.isMain],
    )
    private fun owned(caller: Caller, cardId: String): ResultRow =
        Cards.selectAll().where { (Cards.id eq cardId) and (Cards.userId eq caller.userId) }.forUpdate().singleOrNull() ?: refuse(ErrorCode.NOT_FOUND)
    private fun dto(caller: Caller, cardId: String) = owned(caller, cardId).toCard(caller.name)

    suspend fun all(caller: Caller) = db.tx { list(caller.userId) }
    suspend fun create(caller: Caller, r: NewCardRequest, mainAccount: () -> String): CardDto {
        val name = checkText(r.name, 24, "name")
        r.monthlyLimit?.let(::checkAmount)
        return db.tx {
            val id = issue(caller.userId, mainAccount(), name, r.color, r.monthlyLimit, main = false)
            val card = dto(caller, id)
            notices.add(caller.userId, NoticeKind.CARD_READY, mapOf("name" to name, "last4" to card.last4), id)
            audit(caller.userId, "CARD_CREATED", caller.client)
            card
        }
    }
    suspend fun update(caller: Caller, cardId: String, r: UpdateCardRequest): CardDto {
        listOfNotNull(r.shoppingLimit, r.cashLimit).forEach { if (it < Money.ZERO || it > Money.riyals(20_000)) refuse(ErrorCode.AMOUNT_INVALID) }
        return db.tx {
            val now = CardStatus.valueOf(owned(caller, cardId)[Cards.status])
            if (now == CardStatus.LOST) refuse(ErrorCode.CARD_LOST)
            if (r != UpdateCardRequest()) Cards.update({ Cards.id eq cardId }) { row ->
                r.frozen?.let { row[status] = (if (it) CardStatus.FROZEN else CardStatus.ACTIVE).name }
                r.shoppingLimit?.let { row[shoppingLimit] = it.halalas }; r.cashLimit?.let { row[cashLimit] = it.halalas }
                r.online?.let { row[online] = it }; r.contactless?.let { row[contactless] = it }; r.abroad?.let { row[abroad] = it }; r.cashMachine?.let { row[cashMachine] = it }
            }
            audit(caller.userId, "CARD_CHANGED", caller.client, cardId)
            dto(caller, cardId)
        }
    }
    /** Final. A lost main card is replaced at once, so the account always has one. */
    suspend fun reportLost(caller: Caller, cardId: String): List<CardDto> = db.tx {
        val card = owned(caller, cardId)
        if (!CardStatus.valueOf(card[Cards.status]).canBecome(CardStatus.LOST)) refuse(ErrorCode.CARD_LOST)
        Cards.update({ Cards.id eq cardId }) { it[status] = CardStatus.LOST.name; it[isMain] = false }
        val replacement = issue(caller.userId, card[Cards.accountId], card[Cards.name], CardColor.valueOf(card[Cards.color]), card[Cards.monthlyLimit]?.let(::Money), card[Cards.isMain])
        notices.add(caller.userId, NoticeKind.CARD_READY, mapOf("name" to card[Cards.name], "last4" to dto(caller, replacement).last4), replacement)
        audit(caller.userId, "CARD_LOST", caller.client, cardId)
        list(caller.userId)
    }
    /** The card's own PIN is worked out from the server key, so it is never stored. */
    suspend fun pin(caller: Caller, cardId: String): CardPin = db.tx {
        owned(caller, cardId); audit(caller.userId, "CARD_PIN_SHOWN", caller.client, cardId)
        val b = pinKey.bytes("card-pin:$cardId")
        CardPin((((b[0].toInt() and 0xff) shl 16 or ((b[1].toInt() and 0xff) shl 8) or (b[2].toInt() and 0xff)) % 10_000).toString().padStart(4, '0'))
    }

    /** Every rule a card payment must pass. Locks the card, so two payments cannot both squeeze under a limit. */
    fun authorize(caller: Caller, cardId: String, accountId: String, amount: Money, channel: PurchaseChannel): String {
        val card = owned(caller, cardId)
        if (card[Cards.accountId] != accountId) refuse(ErrorCode.NOT_FOUND)
        when (CardStatus.valueOf(card[Cards.status])) {
            CardStatus.FROZEN -> refuse(ErrorCode.CARD_FROZEN)
            CardStatus.LOST -> refuse(ErrorCode.CARD_LOST)
            CardStatus.ACTIVE -> Unit
        }
        val on = when (channel) {
            PurchaseChannel.ONLINE -> card[Cards.online]; PurchaseChannel.CONTACTLESS -> card[Cards.contactless]
            PurchaseChannel.ABROAD -> card[Cards.abroad]; PurchaseChannel.CASH_MACHINE -> card[Cards.cashMachine]
        }
        if (!on) refuse(ErrorCode.CARD_USE_OFF, "use" to channel.name)
        val today = ledger.now().atZone(caller.zone).toLocalDate()
        val cash = channel == PurchaseChannel.CASH_MACHINE
        val limit = if (cash) card[Cards.cashLimit] else card[Cards.shoppingLimit]
        val spent = spent(cardId, today.atStartOfDay(caller.zone).toInstant(), cash)
        if (spent + amount > Money(limit)) refuse(if (cash) ErrorCode.CARD_LIMIT_CASH else ErrorCode.CARD_LIMIT_DAILY, "limit" to "$limit")
        card[Cards.monthlyLimit]?.let { monthly ->
            if (spent(cardId, YearMonth.from(today).startsAt(caller.zone), null) + amount > Money(monthly)) refuse(ErrorCode.CARD_LIMIT_MONTHLY, "limit" to "$monthly")
        }
        return cardId
    }
    private fun spent(cardId: String, since: Instant, cash: Boolean?): Money = Money(
        -Entries.join(Transactions, JoinType.INNER, Entries.transactionId, Transactions.id).select(Entries.amount, Transactions.detail)
            .where { (Transactions.cardId eq cardId) and (Entries.amount less 0L) and (Entries.createdAt greaterEq since.db()) }
            .filter { cash == null || (it[Transactions.detail] == PurchaseChannel.CASH_MACHINE.name) == cash }.sumOf { it[Entries.amount] }
    )
}
