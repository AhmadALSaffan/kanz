package com.kanz.domain

import com.kanz.core.*
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** Something the server knows, with the time this phone last heard it. */
data class Snapshot<T>(val value: T, val at: Instant)

/** Data that is saved on the phone and refreshed from the server. Collecting never fails. */
interface Feed<T> {
    val snapshot: Flow<Snapshot<T>?>
    suspend fun refresh(): Problem?
}

/** Emits after anything changed on the server because of this phone. */
interface Changes { val changes: SharedFlow<Unit> }

data class ActivityFilter(val accountId: String? = null, val cardId: String? = null, val category: Category? = null, val direction: Direction = Direction.ALL, val query: String = "", val month: String? = null)

interface AccountRepository : Changes {
    val home: Feed<HomeDto>
    val family: Feed<FamilyDto>
    /** Null while everything works. */
    val connection: StateFlow<Problem?>
    suspend fun addMoney(amount: Money, accountId: String, key: String, approval: Approval): Outcome<PaymentResult>
    suspend fun activity(filter: ActivityFilter, cursor: String?): Outcome<TransactionPage>
    suspend fun export(filter: ActivityFilter): Outcome<ByteArray>
    suspend fun transaction(id: String): Outcome<TransactionDto>
    suspend fun createFamily(name: String): Outcome<Unit>
    suspend fun addMember(kanzId: String, role: FamilyRole): Outcome<Unit>
    suspend fun setRole(member: PersonDto, role: FamilyRole): Outcome<Unit>
    suspend fun removeMember(userId: String): Outcome<Unit>
}

interface TransferRepository : Changes {
    val contacts: Feed<List<ContactDto>>
    val requests: Feed<List<MoneyRequestDto>>
    val rates: Feed<RatesDto>
    val abroadRecipients: Feed<List<AbroadRecipientDto>>
    suspend fun find(kanzId: String): Outcome<PersonDto>
    suspend fun addContact(kanzId: String): Outcome<ContactDto>
    suspend fun removeContact(userId: String): Outcome<Unit>
    suspend fun quickAmounts(userId: String): Outcome<List<Money>>
    suspend fun send(request: TransferRequest): Outcome<PaymentResult>
    suspend fun split(request: SplitRequest): Outcome<Unit>
    suspend fun payRequest(id: String, accountId: String, key: String, approval: Approval): Outcome<PaymentResult>
    suspend fun closeRequest(id: String): Outcome<Unit>
    suspend fun addAbroadRecipient(name: String, country: String): Outcome<AbroadRecipientDto>
    suspend fun removeAbroadRecipient(id: String): Outcome<Unit>
    suspend fun sendAbroad(request: AbroadRequest): Outcome<PaymentResult>
}

interface CardRepository : Changes {
    val cards: Feed<List<CardDto>>
    suspend fun create(name: String, color: CardColor, monthlyLimit: Money?): Outcome<CardDto>
    suspend fun update(id: String, change: UpdateCardRequest): Outcome<CardDto>
    suspend fun reportLost(id: String, approval: Approval): Outcome<List<CardDto>>
    suspend fun pin(id: String, approval: Approval): Outcome<String>
    suspend fun purchase(id: String, request: PurchaseRequest): Outcome<PaymentResult>
}

interface BillRepository : Changes {
    val payments: Feed<PaymentsDto>
    val billers: Feed<List<BillerDto>>
    val government: Feed<GovernmentDto>
    suspend fun addBiller(request: NewBillerRequest): Outcome<BillerDto>
    suspend fun addBill(billerId: String, request: NewBillRequest): Outcome<BillerDto>
    suspend fun setAutoPay(billerId: String, on: Boolean): Outcome<BillerDto>
    suspend fun deleteBiller(billerId: String): Outcome<Unit>
    suspend fun pay(request: PayBillsRequest): Outcome<PaymentResult>
    suspend fun topUp(request: TopUpRequest): Outcome<PaymentResult>
    suspend fun stopTopUp(id: String): Outcome<Unit>
    suspend fun addDocument(request: NewDocumentRequest): Outcome<Unit>
    suspend fun deleteDocument(id: String): Outcome<Unit>
    suspend fun renew(id: String, request: RenewRequest): Outcome<PaymentResult>
    suspend fun addFine(request: NewFineRequest): Outcome<Unit>
    suspend fun deleteFine(id: String): Outcome<Unit>
    suspend fun objectTo(fineId: String, note: String): Outcome<Unit>
    suspend fun payFines(request: PayFinesRequest): Outcome<PaymentResult>
}

interface PlanningRepository : Changes {
    val insights: Feed<InsightsDto>
    val budgets: Feed<BudgetsDto>
    val goals: Feed<List<GoalDto>>
    suspend fun setBudget(category: Category, limit: Money): Outcome<Unit>
    suspend fun deleteBudget(category: Category): Outcome<Unit>
    suspend fun goal(id: String): Outcome<GoalDetailDto>
    suspend fun saveGoal(id: String?, request: SaveGoalRequest): Outcome<GoalDto>
    suspend fun setAutoSave(id: String, on: Boolean): Outcome<GoalDto>
    suspend fun deleteGoal(id: String): Outcome<Unit>
    suspend fun moveGoal(id: String, deposit: Boolean, amount: Money, key: String, approval: Approval): Outcome<PaymentResult>
}

interface NoticeRepository : Changes {
    val notices: Feed<List<NoticeDto>>
    suspend fun markRead(id: String?): Outcome<Unit>
    suspend fun delete(id: String): Outcome<Unit>
}
