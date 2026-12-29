package com.kanz.server

import com.kanz.core.*
import java.time.YearMonth
import java.time.ZoneId
import kotlinx.serialization.json.Json
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.*

/** Notices are written in the same transaction as the event they describe. */
class NoticeService(private val db: Db, private val ledger: Ledger) {
    fun add(userId: String, kind: NoticeKind, args: Map<String, String> = emptyMap(), linkId: String? = null, dedupe: String? = null) {
        val muted = Users.select(Users.muted).where { Users.id eq userId }.single()[Users.muted].toNoticeGroups()
        if (kind.group in muted && kind.group != NoticeGroup.SECURITY) return
        Notices.insertIgnore {
            it[id] = Ids.new(); it[Notices.userId] = userId; it[Notices.kind] = kind.name; it[Notices.args] = Json.encodeToString(args)
            it[Notices.linkId] = linkId; it[Notices.dedupe] = dedupe; it[createdAt] = ledger.now().db()
        }
    }

    /** Announces a budget once per month, the first time it goes over. Exactly 100% is still inside the budget. */
    fun checkBudget(userId: String, mainAccount: String, category: Category, zone: ZoneId) {
        val limit = Budgets.select(Budgets.amount).where { (Budgets.userId eq userId) and (Budgets.category eq category.name) }.singleOrNull()?.get(Budgets.amount) ?: return
        val month = YearMonth.from(ledger.now().atZone(zone))
        val spent = ledger.spending(mainAccount, month.startsAt(zone), zone)[month]?.get(category) ?: return
        if (spent.halalas > limit) add(userId, NoticeKind.BUDGET_OVER, mapOf("category" to category.name, "spent" to "${spent.halalas}", "limit" to "$limit"), category.name, "budget:$category:$month")
    }

    fun unread(userId: String): Int = Notices.select(Notices.id).where { (Notices.userId eq userId) and Notices.readAt.isNull() }.count().toInt()

    suspend fun list(caller: Caller) = db.tx {
        NoticesDto(Notices.selectAll().where { Notices.userId eq caller.userId }.orderBy(Notices.createdAt, SortOrder.DESC).limit(100).map {
            NoticeDto(it[Notices.id], NoticeKind.valueOf(it[Notices.kind]), Json.decodeFromString(it[Notices.args]), it[Notices.linkId], it[Notices.createdAt].api(), it[Notices.readAt] != null)
        })
    }
    suspend fun markRead(caller: Caller, id: String?) = db.tx {
        Notices.update({ (Notices.userId eq caller.userId) and Notices.readAt.isNull() and (if (id == null) Op.TRUE else Notices.id eq id) }) { it[readAt] = ledger.now().db() }
        Unit
    }
    suspend fun delete(caller: Caller, id: String) = db.tx {
        if (Notices.deleteWhere { (Notices.id eq id) and (Notices.userId eq caller.userId) } == 0) refuse(ErrorCode.NOT_FOUND)
    }
}

fun String.toNoticeGroups(): Set<NoticeGroup> = split(',').filter { it.isNotEmpty() }.map(NoticeGroup::valueOf).toSet()
