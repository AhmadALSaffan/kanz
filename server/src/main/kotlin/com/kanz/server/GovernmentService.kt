package com.kanz.server

import com.kanz.core.*
import kotlin.time.toJavaInstant
import kotlinx.datetime.toJavaLocalDate
import org.jetbrains.exposed.v1.core.*
import org.jetbrains.exposed.v1.jdbc.*

/** The user's own reminders. Nothing here comes from, or is sent to, a real authority. */
class GovernmentService(private val db: Db, private val ledger: Ledger, private val access: Access, private val payments: Payments) {
    suspend fun all(caller: Caller) = db.tx {
        GovernmentDto(
            Documents.selectAll().where { Documents.userId eq caller.userId }.orderBy(Documents.expiry).map { it.toDocument() },
            Fines.selectAll().where { Fines.userId eq caller.userId }.orderBy(Fines.happenedAt, SortOrder.DESC).map { it.toFine() },
        )
    }
    private fun ResultRow.toDocument() = DocumentDto(this[Documents.id], DocumentKind.valueOf(this[Documents.kind]), this[Documents.person], this[Documents.expiry].api(), Money(this[Documents.fee]),
        this[Documents.years], this[Documents.longFee]?.let(::Money), this[Documents.longYears], this[Documents.deliveryFee]?.let(::Money))
    private fun ResultRow.toFine() = FineDto(this[Fines.id], FineKind.valueOf(this[Fines.kind]), this[Fines.place], this[Fines.happenedAt].api(), Money(this[Fines.amount]), this[Fines.vehicle], this[Fines.plate], this[Fines.objection], this[Fines.paidAt]?.api())

    suspend fun addDocument(caller: Caller, r: NewDocumentRequest): DocumentDto {
        val person = checkText(r.person, Rules.NAME_MAX, "person"); checkAmount(r.fee); listOfNotNull(r.longFee, r.deliveryFee).forEach(::checkAmount)
        checkField(r.years in 1..20, "years"); checkField((r.longFee == null) == (r.longYears == null) && (r.longYears == null || r.longYears!! in (r.years + 1)..20), "longYears")
        checkField(r.expiry.year in 2000..2100, "expiry")
        return db.tx {
            if (Documents.selectAll().where { Documents.userId eq caller.userId }.count() >= 50) refuse(ErrorCode.CONFLICT)
            val id = Ids.new()
            Documents.insert {
                it[Documents.id] = id; it[userId] = caller.userId; it[kind] = r.kind.name; it[Documents.person] = person; it[expiry] = r.expiry.toJavaLocalDate(); it[fee] = r.fee.halalas; it[years] = r.years
                it[longFee] = r.longFee?.halalas; it[longYears] = r.longYears; it[deliveryFee] = r.deliveryFee?.halalas; it[createdAt] = ledger.now().db()
            }
            Documents.selectAll().where { Documents.id eq id }.single().toDocument()
        }
    }
    suspend fun deleteDocument(caller: Caller, id: String) = db.tx { if (Documents.deleteWhere { (Documents.id eq id) and (userId eq caller.userId) } == 0) refuse(ErrorCode.NOT_FOUND) }

    suspend fun renew(caller: Caller, id: String, r: RenewRequest) = payments.run(caller, r.idempotencyKey, r.approval, listOf("renew", id, r.longTerm, r.delivery, r.accountId)) {
        val account = access.spendable(caller, r.accountId)
        val doc = Documents.selectAll().where { (Documents.id eq id) and (Documents.userId eq caller.userId) }.forUpdate().singleOrNull()?.toDocument() ?: refuse(ErrorCode.NOT_FOUND)
        val longFee = doc.longFee; val longYears = doc.longYears; val deliveryFee = doc.deliveryFee
        checkField(!r.longTerm || longFee != null, "longTerm"); checkField(!r.delivery || deliveryFee != null, "delivery")
        val fee = (if (r.longTerm) longFee!! else doc.fee) + (if (r.delivery) deliveryFee!! else Money.ZERO)
        val tx = payments.payOutside(caller, account, fee, TxKind.DOCUMENT, Category.GOVERNMENT, doc.person, detail = doc.kind.name)
        val start = maxOf(doc.expiry.toJavaLocalDate(), ledger.now().atZone(caller.zone).toLocalDate())
        Documents.update({ Documents.id eq id }) { it[expiry] = start.plusYears((if (r.longTerm) longYears!! else doc.years).toLong()) }
        payments.result(account, tx)
    }

    suspend fun addFine(caller: Caller, r: NewFineRequest): FineDto {
        val place = checkText(r.place, 60, "place"); val vehicle = checkText(r.vehicle, Rules.TITLE_MAX, "vehicle"); val plate = checkText(r.plate, 12, "plate"); checkAmount(r.amount)
        checkField(r.at.toJavaInstant() <= ledger.now().plusSeconds(60), "at")
        return db.tx {
            if (Fines.selectAll().where { Fines.userId eq caller.userId }.count() >= 200) refuse(ErrorCode.CONFLICT)
            val id = Ids.new()
            Fines.insert { it[Fines.id] = id; it[userId] = caller.userId; it[kind] = r.kind.name; it[Fines.place] = place; it[happenedAt] = r.at.toJavaInstant().db(); it[amount] = r.amount.halalas; it[Fines.vehicle] = vehicle; it[Fines.plate] = plate }
            Fines.selectAll().where { Fines.id eq id }.single().toFine()
        }
    }
    suspend fun `object`(caller: Caller, id: String, r: ObjectionRequest) {
        val note = checkOptional(r.note, Rules.NOTE_MAX, "note")
        db.tx { if (Fines.update({ (Fines.id eq id) and (Fines.userId eq caller.userId) and Fines.paidAt.isNull() }) { it[objection] = note } == 0) refuse(ErrorCode.NOT_FOUND) }
    }
    suspend fun deleteFine(caller: Caller, id: String) = db.tx { if (Fines.deleteWhere { (Fines.id eq id) and (userId eq caller.userId) and paidAt.isNull() } == 0) refuse(ErrorCode.NOT_FOUND) }

    suspend fun payFines(caller: Caller, r: PayFinesRequest) = payments.run(caller, r.idempotencyKey, r.approval, listOf("fines", r.fineIds, r.accountId)) {
        checkField(r.fineIds.size in 1..20 && r.fineIds.toSet().size == r.fineIds.size, "fineIds")
        val account = access.spendable(caller, r.accountId)
        val txs = r.fineIds.sorted().map { id ->
            val fine = Fines.selectAll().where { (Fines.id eq id) and (Fines.userId eq caller.userId) }.forUpdate().singleOrNull()?.toFine() ?: refuse(ErrorCode.NOT_FOUND)
            if (fine.paidAt != null) refuse(ErrorCode.ALREADY_PAID)
            payments.payOutside(caller, account, fine.amount, TxKind.FINE, Category.GOVERNMENT, fine.place, detail = fine.kind.name).also { tx ->
                Fines.update({ Fines.id eq id }) { it[transactionId] = tx; it[paidAt] = ledger.now().db() }
            }
        }
        payments.result(account, *txs.toTypedArray())
    }
}
