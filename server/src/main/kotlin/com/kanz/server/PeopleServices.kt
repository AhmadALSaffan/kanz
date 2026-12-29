package com.kanz.server

import com.kanz.core.*
import java.time.Duration
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.*

class ContactService(private val db: Db, private val ledger: Ledger, private val access: Access, private val limiter: RateLimiter) {
    /** Lookup by Kanz ID only, never by email or phone, and only the display name comes back. */
    suspend fun find(caller: Caller, kanzId: String): PersonDto {
        limiter.check("lookup", caller.userId, 20, Duration.ofMinutes(10))
        val id = kanzId.trim().uppercase()
        checkField(Rules.isKanzId(id), "kanzId")
        return db.tx { access.person(caller) { Users.kanzId eq id }?.takeIf { it.userId != caller.userId } } ?: refuse(ErrorCode.USER_NOT_FOUND)
    }
    suspend fun add(caller: Caller, kanzId: String): PersonDto {
        val person = find(caller, kanzId)
        db.tx { Contacts.insertIgnore { it[userId] = caller.userId; it[contactId] = person.userId; it[createdAt] = ledger.now().db() } }
        return person
    }
    suspend fun remove(caller: Caller, userId: String) = db.tx { Contacts.deleteWhere { (Contacts.userId eq caller.userId) and (contactId eq userId) }; Unit }

    suspend fun list(caller: Caller): List<ContactDto> = db.tx {
        val sent = Entries.join(Transactions, JoinType.INNER, Entries.transactionId, Transactions.id).select(Entries.counterpartyId, Entries.createdAt, Entries.amount)
            .where { (Transactions.kind eq TxKind.TRANSFER.name) and (Transactions.createdBy eq caller.userId) and (Entries.amount less 0L) }
            .orderBy(Entries.createdAt, SortOrder.DESC).groupBy { it[Entries.counterpartyId] }
        Contacts.join(Users, JoinType.INNER, Contacts.contactId, Users.id).selectAll().where { (Contacts.userId eq caller.userId) and Users.deletedAt.isNull() }.map { row ->
            val mine = sent[row[Users.id]].orEmpty()
            ContactDto(row.toPerson(), mine.size, mine.firstOrNull()?.get(Entries.createdAt)?.api(), mine.firstOrNull()?.let { Money(-it[Entries.amount]) })
        }.sortedWith(compareByDescending<ContactDto> { it.lastSentAt }.thenBy { it.person.name })
    }
    /** The last three different amounts sent to this person, or 100, 200, 500 the first time. */
    suspend fun quickAmounts(caller: Caller, userId: String): QuickAmounts = db.tx {
        val last = Entries.join(Transactions, JoinType.INNER, Entries.transactionId, Transactions.id).select(Entries.amount)
            .where { (Transactions.kind eq TxKind.TRANSFER.name) and (Transactions.createdBy eq caller.userId) and (Entries.amount less 0L) and (Entries.counterpartyId eq userId) }
            .orderBy(Entries.createdAt, SortOrder.DESC).limit(50).map { Money(-it[Entries.amount]) }.distinct().take(3)
        QuickAmounts(last.ifEmpty { listOf(100L, 200L, 500L).map(Money::riyals) }.sorted())
    }
}

class FamilyService(private val db: Db, private val ledger: Ledger, private val access: Access, private val notices: NoticeService) {
    fun summary(caller: Caller): FamilySummary? {
        val row = Members.join(Accounts, JoinType.INNER, Members.accountId, Accounts.id).selectAll()
            .where { (Members.userId eq caller.userId) and (Accounts.kind eq AccountKind.FAMILY.name) }.orderBy(Members.addedAt).firstOrNull() ?: return null
        val id = row[Accounts.id]
        val members = Members.join(Users, JoinType.INNER, Members.userId, Users.id).selectAll().where { Members.accountId eq id }.orderBy(Members.addedAt)
            .map { MemberDto(it.toPerson(), FamilyRole.valueOf(it[Members.role]), it[Users.id] == caller.userId) }.sortedByDescending { it.isMe }
        return FamilySummary(access.account(id), members, FamilyRole.valueOf(row[Members.role]))
    }
    suspend fun get(caller: Caller) = db.tx { summary(caller).let { s -> FamilyDto(s, s?.let { ledger.list(Ledger.Filter(listOf(it.account.id)), 20).items }.orEmpty()) } }

    suspend fun create(caller: Caller, r: NewFamilyRequest): FamilySummary {
        val name = r.name.trim().let { if (it.isEmpty()) "" else checkText(it, Rules.TITLE_MAX, "name") }
        return db.tx {
            // One family account per person keeps the home drawer and every role question simple.
            Users.select(Users.id).where { Users.id eq caller.userId }.forUpdate().single()
            if (summary(caller) != null) refuse(ErrorCode.FAMILY_EXISTS)
            access.open(AccountKind.FAMILY, name, caller.userId)
            summary(caller)!!
        }
    }
    private fun mine(caller: Caller): FamilySummary = (summary(caller) ?: refuse(ErrorCode.NOT_FOUND)).also { if (it.myRole != FamilyRole.OWNER) refuse(ErrorCode.FORBIDDEN) }

    suspend fun addMember(caller: Caller, r: AddMemberRequest): FamilySummary = db.tx {
        val family = mine(caller)
        checkField(r.role != FamilyRole.OWNER, "role")
        if (family.members.size >= 8) refuse(ErrorCode.CONFLICT)
        val person = access.person(caller) { Users.kanzId eq r.kanzId.trim().uppercase() } ?: refuse(ErrorCode.USER_NOT_FOUND)
        Users.select(Users.id).where { Users.id eq person.userId }.forUpdate().single()
        val taken = !Members.join(Accounts, JoinType.INNER, Members.accountId, Accounts.id).selectAll().where { (Members.userId eq person.userId) and (Accounts.kind eq AccountKind.FAMILY.name) }.empty()
        if (taken) refuse(ErrorCode.FAMILY_EXISTS)
        Members.insert { it[accountId] = family.account.id; it[userId] = person.userId; it[role] = r.role.name; it[addedAt] = ledger.now().db() }
        notices.add(person.userId, NoticeKind.FAMILY_ADDED, mapOf("name" to caller.name), family.account.id)
        audit(caller.userId, "FAMILY_MEMBER_ADDED", caller.client, person.userId)
        summary(caller)!!
    }
    suspend fun setRole(caller: Caller, userId: String, role: FamilyRole): FamilySummary = db.tx {
        val family = mine(caller)
        checkField(role != FamilyRole.OWNER && userId != caller.userId, "role")
        if (Members.update({ (Members.accountId eq family.account.id) and (Members.userId eq userId) }) { it[Members.role] = role.name } == 0) refuse(ErrorCode.NOT_FOUND)
        summary(caller)!!
    }
    /** The owner can remove anyone else. Members can leave by themselves. */
    suspend fun removeMember(caller: Caller, userId: String): Unit = db.tx {
        val family = summary(caller) ?: refuse(ErrorCode.NOT_FOUND)
        if (userId != caller.userId && family.myRole != FamilyRole.OWNER) refuse(ErrorCode.FORBIDDEN)
        if (family.members.none { it.person.userId == userId && it.role != FamilyRole.OWNER }) refuse(ErrorCode.NOT_FOUND)
        Members.deleteWhere { (accountId eq family.account.id) and (Members.userId eq userId) }
        audit(caller.userId, "FAMILY_MEMBER_REMOVED", caller.client, userId)
    }
}

class RequestService(private val db: Db, private val ledger: Ledger, private val access: Access, private val notices: NoticeService, private val payments: Payments, private val transfers: Transfers, private val limiter: RateLimiter) {
    /** Asks each person for an equal share. The leftover halalas stay with the person who paid. */
    suspend fun split(caller: Caller, r: SplitRequest): List<MoneyRequestDto> {
        val title = checkText(r.title, Rules.TITLE_MAX, "title"); val message = checkOptional(r.message, Rules.NOTE_MAX, "message")
        checkAmount(r.total); checkField(r.people.size in 1..20 && r.people.toSet().size == r.people.size && caller.userId !in r.people, "people")
        checkField(r.idempotencyKey.length in 16..64, "idempotencyKey")
        limiter.check("requests", caller.userId, 20, Duration.ofHours(1))
        val share = r.total.split(r.people.size + 1).last()
        checkAmount(share)
        return db.tx {
            val fresh = IdempotencyKeys.insertIgnore { it[userId] = caller.userId; it[key] = r.idempotencyKey; it[requestHash] = "split"; it[createdAt] = ledger.now().db() }.insertedCount == 1
            if (fresh) r.people.forEach { id ->
                val person = access.person(caller) { Users.id eq id } ?: refuse(ErrorCode.USER_NOT_FOUND)
                val requestId = Ids.new()
                Requests.insert { it[Requests.id] = requestId; it[fromUser] = caller.userId; it[toUser] = person.userId; it[Requests.title] = title; it[Requests.message] = message; it[amount] = share.halalas; it[status] = RequestStatus.PENDING.name; it[createdAt] = ledger.now().db() }
                notices.add(person.userId, NoticeKind.REQUEST_IN, mapOf("name" to caller.name, "amount" to "${share.halalas}", "title" to title), requestId)
            }
            list(caller).filter { !it.incoming }.take(r.people.size)
        }
    }
    private fun list(caller: Caller): List<MoneyRequestDto> {
        val rows = Requests.selectAll().where { (Requests.fromUser eq caller.userId) or (Requests.toUser eq caller.userId) }.orderBy(Requests.createdAt, SortOrder.DESC).limit(100).toList()
        val people = Users.selectAll().where { Users.id inList rows.flatMap { listOf(it[Requests.fromUser], it[Requests.toUser]) }.distinct() }.associate { it[Users.id] to it.toPerson() }
        return rows.map {
            val incoming = it[Requests.toUser] == caller.userId
            MoneyRequestDto(it[Requests.id], it[Requests.title], Money(it[Requests.amount]), it[Requests.message], people.getValue(if (incoming) it[Requests.fromUser] else it[Requests.toUser]), incoming, RequestStatus.valueOf(it[Requests.status]), it[Requests.createdAt].api())
        }
    }
    suspend fun all(caller: Caller) = db.tx { list(caller) }
    fun pending(caller: Caller) = Requests.select(Requests.id).where { (Requests.toUser eq caller.userId) and (Requests.status eq "PENDING") }.count().toInt()

    suspend fun pay(caller: Caller, id: String, r: PayRequestRequest) = payments.run(caller, r.idempotencyKey, r.approval, listOf("request", id, r.accountId)) {
        val row = Requests.selectAll().where { (Requests.id eq id) and (Requests.toUser eq caller.userId) }.forUpdate().singleOrNull() ?: refuse(ErrorCode.NOT_FOUND)
        if (row[Requests.status] != RequestStatus.PENDING.name) refuse(ErrorCode.ALREADY_PAID)
        val tx = transfers.execute(caller, Transfer.ToUser(r.accountId, row[Requests.fromUser], Money(row[Requests.amount]), row[Requests.title]))
        Requests.update({ Requests.id eq id }) { it[status] = RequestStatus.PAID.name; it[transactionId] = tx }
        notices.add(row[Requests.fromUser], NoticeKind.REQUEST_PAID, mapOf("name" to caller.name, "amount" to "${row[Requests.amount]}", "title" to row[Requests.title]), id)
        payments.result(r.accountId, tx)
    }
    /** The person asked declines, the person asking cancels. */
    suspend fun close(caller: Caller, id: String): Unit = db.tx {
        val row = Requests.selectAll().where { (Requests.id eq id) and ((Requests.toUser eq caller.userId) or (Requests.fromUser eq caller.userId)) }.forUpdate().singleOrNull() ?: refuse(ErrorCode.NOT_FOUND)
        if (row[Requests.status] != RequestStatus.PENDING.name) refuse(ErrorCode.CONFLICT)
        Requests.update({ Requests.id eq id }) { it[status] = (if (row[Requests.toUser] == caller.userId) RequestStatus.DECLINED else RequestStatus.CANCELLED).name }
    }
}
