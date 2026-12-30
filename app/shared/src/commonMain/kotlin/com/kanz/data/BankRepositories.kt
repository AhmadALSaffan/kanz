package com.kanz.data

import com.kanz.core.*
import com.kanz.domain.*
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.serialization.builtins.ListSerializer

/** Everything on screen refreshes after a change that worked, and after one whose result is unknown. */
private fun <T> Outcome<T>.thenRefresh(feeds: Feeds): Outcome<T> { if (this is Outcome.Ok || problemOrNull == Problem.Unclear) feeds.changed(); return this }

class RemoteAccountRepository(private val api: ApiClient, private val feeds: Feeds) : AccountRepository {
    override val changes: SharedFlow<Unit> = feeds.changes
    override val connection = api.connection
    override val home = feeds.feed("home", HomeDto.serializer()) { api.get("home") }
    override val family = feeds.feed("family", FamilyDto.serializer()) { api.get("family") }
    override suspend fun addMoney(amount: Money, accountId: String, key: String, approval: Approval): Outcome<PaymentResult> = api.post<PaymentResult>("add-money", AddMoneyRequest(amount, accountId, key, approval), money = true).thenRefresh(feeds)
    private fun query(f: ActivityFilter) = arrayOf("account" to f.accountId, "card" to f.cardId, "category" to f.category?.name, "direction" to f.direction.name, "q" to f.query.trim(), "month" to f.month)
    override suspend fun activity(filter: ActivityFilter, cursor: String?): Outcome<TransactionPage> = api.get("transactions", *query(filter), "cursor" to cursor)
    override suspend fun export(filter: ActivityFilter) = api.bytes("transactions/export", *query(filter))
    override suspend fun transaction(id: String): Outcome<TransactionDto> = api.get("transactions/$id")
    override suspend fun createFamily(name: String) = api.send("family", NewFamilyRequest(name)).thenRefresh(feeds)
    override suspend fun addMember(kanzId: String, role: FamilyRole) = api.send("family/members", AddMemberRequest(kanzId, role)).thenRefresh(feeds)
    override suspend fun setRole(member: PersonDto, role: FamilyRole) = api.put<FamilyDto>("family/members/${member.userId}", AddMemberRequest(member.kanzId, role)).map { }.thenRefresh(feeds)
    override suspend fun removeMember(userId: String) = api.delete("family/members/$userId").thenRefresh(feeds)
}

class RemoteTransferRepository(private val api: ApiClient, private val feeds: Feeds) : TransferRepository {
    override val changes = feeds.changes
    override val contacts = feeds.feed("contacts", ListSerializer(ContactDto.serializer())) { api.get("contacts") }
    override val requests = feeds.feed("requests", ListSerializer(MoneyRequestDto.serializer())) { api.get("requests") }
    override val rates = feeds.feed("rates", RatesDto.serializer()) { api.get("abroad/rates") }
    override val abroadRecipients = feeds.feed("abroad", ListSerializer(AbroadRecipientDto.serializer())) { api.get("abroad/recipients") }
    override suspend fun find(kanzId: String): Outcome<PersonDto> = api.get("people/$kanzId")
    override suspend fun addContact(kanzId: String) = api.post<ContactDto>("contacts", AddContactRequest(kanzId)).thenRefresh(feeds)
    override suspend fun removeContact(userId: String) = api.delete("contacts/$userId").thenRefresh(feeds)
    override suspend fun quickAmounts(userId: String) = api.get<QuickAmounts>("contacts/$userId/quick-amounts").map { it.amounts }
    override suspend fun send(request: TransferRequest) = api.post<PaymentResult>("transfers", request, money = true).thenRefresh(feeds)
    override suspend fun split(request: SplitRequest) = api.send("requests", request).thenRefresh(feeds)
    override suspend fun payRequest(id: String, accountId: String, key: String, approval: Approval) = api.post<PaymentResult>("requests/$id/pay", PayRequestRequest(accountId, key, approval), money = true).thenRefresh(feeds)
    override suspend fun closeRequest(id: String) = api.send("requests/$id/close").thenRefresh(feeds)
    override suspend fun addAbroadRecipient(name: String, country: String) = api.post<AbroadRecipientDto>("abroad/recipients", NewAbroadRecipientRequest(name, country)).thenRefresh(feeds)
    override suspend fun removeAbroadRecipient(id: String) = api.delete("abroad/recipients/$id").thenRefresh(feeds)
    override suspend fun sendAbroad(request: AbroadRequest) = api.post<PaymentResult>("abroad/transfers", request, money = true).thenRefresh(feeds)
}

class RemoteCardRepository(private val api: ApiClient, private val feeds: Feeds) : CardRepository {
    override val changes = feeds.changes
    override val cards = feeds.feed("cards", ListSerializer(CardDto.serializer())) { api.get("cards") }
    override suspend fun create(name: String, color: CardColor, monthlyLimit: Money?) = api.post<CardDto>("cards", NewCardRequest(name, color, monthlyLimit)).onOk { new -> cards.edit { it + new } }.thenRefresh(feeds)
    override suspend fun update(id: String, change: UpdateCardRequest) = api.patch<CardDto>("cards/$id", change).onOk { new -> cards.edit { all -> all.map { if (it.id == id) new else it } } }
    override suspend fun reportLost(id: String, approval: Approval) = api.post<List<CardDto>>("cards/$id/lost", ApprovalRequest(approval)).thenRefresh(feeds)
    override suspend fun pin(id: String, approval: Approval) = api.post<CardPin>("cards/$id/pin", ApprovalRequest(approval)).map { it.pin }
    override suspend fun purchase(id: String, request: PurchaseRequest) = api.post<PaymentResult>("cards/$id/purchases", request, money = true).thenRefresh(feeds)
}

class RemoteBillRepository(private val api: ApiClient, private val feeds: Feeds) : BillRepository {
    override val changes = feeds.changes
    override val payments = feeds.feed("payments", PaymentsDto.serializer()) { api.get("payments") }
    override val billers = feeds.feed("billers", ListSerializer(BillerDto.serializer())) { api.get("billers") }
    override val government = feeds.feed("government", GovernmentDto.serializer()) { api.get("government") }
    override suspend fun addBiller(request: NewBillerRequest) = api.post<BillerDto>("billers", request).thenRefresh(feeds)
    override suspend fun addBill(billerId: String, request: NewBillRequest) = api.post<BillerDto>("billers/$billerId/bills", request).thenRefresh(feeds)
    override suspend fun setAutoPay(billerId: String, on: Boolean) = api.patch<BillerDto>("billers/$billerId", UpdateBillerRequest(on)).thenRefresh(feeds)
    override suspend fun deleteBiller(billerId: String) = api.delete("billers/$billerId").thenRefresh(feeds)
    override suspend fun pay(request: PayBillsRequest) = api.post<PaymentResult>("bills/pay", request, money = true).thenRefresh(feeds)
    override suspend fun topUp(request: TopUpRequest) = api.post<PaymentResult>("top-ups", request, money = true).thenRefresh(feeds)
    override suspend fun stopTopUp(id: String) = api.delete("top-ups/$id").thenRefresh(feeds)
    override suspend fun addDocument(request: NewDocumentRequest) = api.send("government/documents", request).thenRefresh(feeds)
    override suspend fun deleteDocument(id: String) = api.delete("government/documents/$id").thenRefresh(feeds)
    override suspend fun renew(id: String, request: RenewRequest) = api.post<PaymentResult>("government/documents/$id/renew", request, money = true).thenRefresh(feeds)
    override suspend fun addFine(request: NewFineRequest) = api.send("government/fines", request).thenRefresh(feeds)
    override suspend fun deleteFine(id: String) = api.delete("government/fines/$id").thenRefresh(feeds)
    override suspend fun objectTo(fineId: String, note: String) = api.send("government/fines/$fineId/objection", ObjectionRequest(note)).thenRefresh(feeds)
    override suspend fun payFines(request: PayFinesRequest) = api.post<PaymentResult>("government/fines/pay", request, money = true).thenRefresh(feeds)
}

class RemotePlanningRepository(private val api: ApiClient, private val feeds: Feeds) : PlanningRepository {
    override val changes = feeds.changes
    override val insights = feeds.feed("insights", InsightsDto.serializer()) { api.get("insights") }
    override val budgets = feeds.feed("budgets", BudgetsDto.serializer()) { api.get("budgets") }
    override val goals = feeds.feed("goals", ListSerializer(GoalDto.serializer())) { api.get("goals") }
    override suspend fun setBudget(category: Category, limit: Money) = api.put<BudgetsDto>("budgets/$category", SetBudgetRequest(limit)).onOk { budgets.save(it) }.map { }.thenRefresh(feeds)
    override suspend fun deleteBudget(category: Category) = api.delete("budgets/$category").thenRefresh(feeds)
    override suspend fun goal(id: String): Outcome<GoalDetailDto> = api.get("goals/$id")
    override suspend fun saveGoal(id: String?, request: SaveGoalRequest) = (if (id == null) api.post<GoalDto>("goals", request) else api.put("goals/$id", request)).thenRefresh(feeds)
    override suspend fun setAutoSave(id: String, on: Boolean) = api.post<GoalDto>("goals/$id/auto-save", AutoSaveRequest(on)).thenRefresh(feeds)
    override suspend fun deleteGoal(id: String) = api.delete("goals/$id").thenRefresh(feeds)
    override suspend fun moveGoal(id: String, deposit: Boolean, amount: Money, key: String, approval: Approval) = api.post<PaymentResult>("goals/$id/${if (deposit) "deposit" else "withdraw"}", GoalMoveRequest(amount, key, approval), money = true).thenRefresh(feeds)
}

class RemoteNoticeRepository(private val api: ApiClient, private val feeds: Feeds) : NoticeRepository {
    override val changes = feeds.changes
    override val notices = feeds.feed("notices", ListSerializer(NoticeDto.serializer())) { api.get<NoticesDto>("notices").map { it.items } }
    override suspend fun markRead(id: String?): Outcome<Unit> = api.send(if (id == null) "notices/read" else "notices/read?id=$id").thenRefresh(feeds)
    override suspend fun delete(id: String): Outcome<Unit> { notices.edit { all -> all.filter { it.id != id } }; return api.delete("notices/$id").thenRefresh(feeds) }
}
