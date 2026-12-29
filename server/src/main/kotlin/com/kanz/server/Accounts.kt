package com.kanz.server

import com.kanz.core.*
import java.time.ZoneId
import java.time.YearMonth
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.*

/** Who is asking. Built from the verified token, never from the request body. */
data class Caller(val userId: String, val sessionId: String, val name: String, val zone: ZoneId, val demoGroup: String?, val isDemo: Boolean, val client: String)

/** Ownership checks shared by every service. "Not yours" and "does not exist" give the same answer. */
class Access(private val ledger: Ledger) {
    fun role(caller: Caller, accountId: String): FamilyRole =
        Members.select(Members.role).where { (Members.accountId eq accountId) and (Members.userId eq caller.userId) }
            .singleOrNull()?.let { FamilyRole.valueOf(it[Members.role]) } ?: refuse(ErrorCode.NOT_FOUND)

    /** The account must be a main or family account the caller may spend from. */
    fun spendable(caller: Caller, accountId: String): String {
        if (role(caller, accountId) == FamilyRole.VIEW) refuse(ErrorCode.READ_ONLY)
        val kind = Accounts.select(Accounts.kind).where { Accounts.id eq accountId }.single()[Accounts.kind]
        if (kind != AccountKind.MAIN.name && kind != AccountKind.FAMILY.name) refuse(ErrorCode.NOT_FOUND)
        return accountId
    }

    fun mainAccount(userId: String): String =
        Accounts.select(Accounts.id).where { (Accounts.ownerId eq userId) and (Accounts.kind eq AccountKind.MAIN.name) }.single()[Accounts.id]

    fun account(accountId: String): AccountDto {
        val row = Accounts.selectAll().where { Accounts.id eq accountId }.single()
        val last4 = Cards.select(Cards.last4).where { (Cards.accountId eq accountId) and (Cards.isMain eq true) and (Cards.status neq CardStatus.LOST.name) }.firstOrNull()?.get(Cards.last4)
        return AccountDto(accountId, AccountKind.valueOf(row[Accounts.kind]), row[Accounts.name], ledger.balance(accountId), last4)
    }

    fun open(kind: AccountKind, name: String, ownerId: String): String {
        val id = Ids.new()
        Accounts.insert { it[Accounts.id] = id; it[Accounts.kind] = kind.name; it[Accounts.name] = name; it[Accounts.ownerId] = ownerId; it[createdAt] = ledger.now().db() }
        Members.insert { it[accountId] = id; it[userId] = ownerId; it[role] = FamilyRole.OWNER.name; it[addedAt] = ledger.now().db() }
        return id
    }

    /** Finds another active user. Demo visitors only ever see people from their own visit. */
    fun person(caller: Caller, condition: () -> Op<Boolean>): PersonDto? =
        Users.selectAll().where(condition()).singleOrNull()
            ?.takeIf { it[Users.emailVerified] && it[Users.deletedAt] == null && !it[Users.isDemoTemplate] && it[Users.demoGroup] == caller.demoGroup }
            ?.toPerson()
}

fun ResultRow.toPerson() = PersonDto(this[Users.id], this[Users.kanzId], this[Users.name])
fun YearMonth.startsAt(zone: ZoneId): java.time.Instant = atDay(1).atStartOfDay(zone).toInstant()
