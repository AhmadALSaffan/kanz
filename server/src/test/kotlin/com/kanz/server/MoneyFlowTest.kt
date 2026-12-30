package com.kanz.server

import com.kanz.core.*
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.http.*
import java.time.*
import kotlin.test.*
import kotlinx.coroutines.*
import kotlinx.datetime.toKotlinLocalDate

suspend fun HttpClient.get2(path: String) = get(path)

class MoneyFlowTest {
    private fun date(text: String) = LocalDate.parse(text).toKotlinLocalDate()

    @Test fun balanceFollowsAMixOfTransactions() = kanzTest {
        val a = person("Alpha One"); val b = person("Beta Two")
        a.fund(500); skip(Duration.ofSeconds(1)); a.transfer(b, Money(12_345)).ok<PaymentResult>(); skip(Duration.ofSeconds(1)); b.transfer(a, Money(45)).ok<PaymentResult>()
        assertEquals(Money(37_700), a.main().balance); assertEquals(Money(12_300), b.main().balance)
        val mine = a.home().recent
        assertEquals(listOf(Money(45), Money(-12_345), Money(50_000)), mine.map { it.amount })
        assertEquals("Beta Two", mine[1].title); assertEquals("Alpha One", b.home().recent.last().title)
        assertEquals(Money(12_345), a.home().spentThisMonth)
    }

    @Test fun sameKeyNeverPaysTwice() = kanzTest {
        val a = person(); val b = person(); a.fund(100); val key = key()
        val first = a.transfer(b, Money.riyals(30), key).ok<PaymentResult>()
        assertEquals(first, a.transfer(b, Money.riyals(30), key).ok<PaymentResult>())
        a.transfer(b, Money.riyals(31), key).refused(ErrorCode.IDEMPOTENCY_REUSED)
        val key2 = key()
        val results = coroutineScope { List(8) { async { a.transfer(b, Money.riyals(5), key2).ok<PaymentResult>() } }.awaitAll() }
        assertEquals(1, results.toSet().size)
        assertEquals(Money.riyals(65), a.main().balance)
    }

    @Test fun concurrentTransfersNeverOverdrawOrDeadlock() = kanzTest {
        val a = person(); val b = person(); a.fund(100); b.fund(100)
        val codes = coroutineScope {
            (List(12) { async { a.transfer(b, Money.riyals(30)).status } } + List(12) { async { b.transfer(a, Money.riyals(30)).status } }).awaitAll()
        }
        assertTrue(codes.all { it == HttpStatusCode.OK || it == HttpStatusCode.UnprocessableEntity }, codes.toString())
        val (x, y) = a.main().balance to b.main().balance
        assertEquals(Money.riyals(200), x + y); assertTrue(x >= Money.ZERO && y >= Money.ZERO)
    }

    @Test fun refusedPaymentsMoveNothing() = kanzTest {
        val a = person(); val b = person(); a.fund(10)
        assertEquals("1000", a.transfer(b, Money.riyals(11)).refused(ErrorCode.INSUFFICIENT_FUNDS).details["available"])
        a.transfer(b, Money(-500)).refused(ErrorCode.AMOUNT_INVALID); a.transfer(b, Money.ZERO).refused(ErrorCode.AMOUNT_INVALID)
        a.transfer(a, Money.riyals(1)).refused(ErrorCode.SAME_ACCOUNT)
        assertEquals(Money.riyals(10), a.main().balance)
    }

    @Test fun payingSeveralBillsIsAllOrNothing() = kanzTest {
        val a = person(); a.fund(150)
        suspend fun bill(name: String, riyals: Long) = a.post("/billers", NewBillerRequest(name, BillerKind.WATER, null, Money.riyals(riyals), date("2026-12-18"), null, false)).ok<BillerDto>()
        val one = bill("One", 100); val two = bill("Two", 100)
        val ids = listOf(one.current!!.id, two.current!!.id)
        a.post("/bills/pay", PayBillsRequest(ids, a.main().id, null, key(), a.approval)).refused(ErrorCode.INSUFFICIENT_FUNDS)
        assertEquals(Money.riyals(150), a.main().balance)
        assertEquals(2, a.get("/payments").ok<PaymentsDto>().dueBillIds.size)
        a.fund(50)
        assertEquals(Money.riyals(200), a.post("/bills/pay", PayBillsRequest(ids, a.main().id, null, key(), a.approval)).ok<PaymentResult>().total)
        a.fund(500); a.post("/bills/pay", PayBillsRequest(ids, a.main().id, null, key(), a.approval)).refused(ErrorCode.ALREADY_PAID)
    }

    @Test fun cardRules() = kanzTest {
        val a = person(); a.fund(10_000); val card = a.get("/cards").ok<List<CardDto>>().single()
        suspend fun buy(riyals: Long, channel: PurchaseChannel = PurchaseChannel.ONLINE, id: String = card.id) = a.post("/cards/$id/purchases", PurchaseRequest("Shop", Money.riyals(riyals), Category.SHOPPING, channel, key(), a.approval))
        suspend fun change(r: UpdateCardRequest) = a.call(HttpMethod.Patch, "/cards/${card.id}", r).ok<CardDto>()
        change(UpdateCardRequest(shoppingLimit = Money.riyals(100), cashLimit = Money.riyals(50)))
        buy(100).ok<PaymentResult>(); assertEquals("10000", buy(1).refused(ErrorCode.CARD_LIMIT_DAILY).details["limit"])
        buy(50, PurchaseChannel.CASH_MACHINE).ok<PaymentResult>(); buy(1, PurchaseChannel.CASH_MACHINE).refused(ErrorCode.CARD_LIMIT_CASH)
        buy(1, PurchaseChannel.ABROAD).refused(ErrorCode.CARD_USE_OFF)
        travel(clock.now + Duration.ofDays(1), a); buy(100).ok<PaymentResult>()
        change(UpdateCardRequest(frozen = true)); buy(1).refused(ErrorCode.CARD_FROZEN)
        val virtual = a.post("/cards", NewCardRequest("Web", CardColor.PALM, Money.riyals(30))).ok<CardDto>()
        buy(20, id = virtual.id).ok<PaymentResult>(); travel(clock.now + Duration.ofDays(1), a); buy(20, id = virtual.id).refused(ErrorCode.CARD_LIMIT_MONTHLY)
        val after = a.post("/cards/${card.id}/lost", ApprovalRequest(a.approval)).ok<List<CardDto>>()
        assertTrue(after.none { it.id == card.id } && after.single { it.isMain }.last4 != card.last4)
        buy(1).refused(ErrorCode.CARD_LOST)
    }

    @Test fun concurrentPurchasesRespectTheLimit() = kanzTest {
        val a = person(); a.fund(1_000); val card = a.get("/cards").ok<List<CardDto>>().single()
        a.call(HttpMethod.Patch, "/cards/${card.id}", UpdateCardRequest(shoppingLimit = Money.riyals(100)))
        coroutineScope { List(10) { async { a.post("/cards/${card.id}/purchases", PurchaseRequest("Shop", Money.riyals(30), Category.SHOPPING, PurchaseChannel.ONLINE, key(), a.approval)) } }.awaitAll() }
        assertEquals(Money.riyals(910), a.main().balance)
    }

    @Test fun monthBordersUseTheUsersTimeZone() = kanzTest {
        val a = person(); val b = person(); a.fund(100)
        travel(Instant.parse("2026-12-31T20:59:00Z"), a) // 23:59 in Riyadh
        a.transfer(b, Money.riyals(10)).ok<PaymentResult>()
        assertEquals(Money.riyals(10), a.home().spentThisMonth)
        travel(Instant.parse("2026-12-31T21:01:00Z"), a) // already January in Riyadh
        assertEquals(Money.ZERO, a.home().spentThisMonth)
        a.transfer(b, Money.riyals(7)).ok<PaymentResult>()
        assertEquals(listOf("2026-12" to Money.riyals(10), "2027-01" to Money.riyals(7)), a.get("/insights").ok<InsightsDto>().months.map { it.month to it.total })
    }

    @Test fun budgetAtExactlyTheLimitIsNotOver() = kanzTest {
        val a = person(); a.fund(1_000); val card = a.get("/cards").ok<List<CardDto>>().single()
        a.call(HttpMethod.Put, "/budgets/SHOPPING", SetBudgetRequest(Money.riyals(400))).ok<BudgetsDto>()
        suspend fun buy(m: Money) = a.post("/cards/${card.id}/purchases", PurchaseRequest("Shop", m, Category.SHOPPING, PurchaseChannel.ONLINE, key(), a.approval)).ok<PaymentResult>()
        suspend fun over() = a.get("/notices").ok<NoticesDto>().items.count { it.kind == NoticeKind.BUDGET_OVER }
        buy(Money.riyals(400)); assertEquals(0, over())
        buy(Money(1)); buy(Money(1)); assertEquals(1, over(), "announced once")
        assertEquals(17, a.get("/budgets").ok<BudgetsDto>().daysLeft)
    }

    @Test fun goalsMoveMoneyBothWaysAndAreNotSpending() = kanzTest {
        val a = person(); a.fund(1_000)
        val goal = a.post("/goals", SaveGoalRequest("Trip", GoalPhoto.TRIP, Money.riyals(1_000), 3)).ok<GoalDto>()
        assertEquals(Money(33_334), goal.monthly)
        a.post("/goals/${goal.id}/deposit", GoalMoveRequest(Money.riyals(600), key(), a.approval)).ok<PaymentResult>()
        a.post("/goals/${goal.id}/withdraw", GoalMoveRequest(Money.riyals(601), key(), a.approval)).refused(ErrorCode.INSUFFICIENT_FUNDS)
        a.post("/goals/${goal.id}/withdraw", GoalMoveRequest(Money.riyals(100), key(), a.approval)).ok<PaymentResult>()
        assertEquals(Money.riyals(500), a.get("/goals/${goal.id}").ok<GoalDetailDto>().goal.saved)
        assertEquals(Money.riyals(500), a.main().balance); assertEquals(Money.ZERO, a.home().spentThisMonth)
        a.call(HttpMethod.Delete, "/goals/${goal.id}").refused(ErrorCode.GOAL_NOT_EMPTY)
        assertTrue(a.get("/notices").ok<NoticesDto>().items.any { it.kind == NoticeKind.GOAL_PROGRESS })
    }

    @Test fun splitRequestsAndPaying() = kanzTest {
        val a = person("Host"); val b = person("Guest B"); val c = person("Guest C"); b.fund(100)
        val sent = a.post("/requests", SplitRequest("Dinner", Money.riyals(100), listOf(b.user.id, c.user.id), null, key())).ok<List<MoneyRequestDto>>()
        assertEquals(listOf(Money(3_333), Money(3_333)), sent.map { it.amount })
        val request = b.get("/requests").ok<List<MoneyRequestDto>>().single(); assertTrue(request.incoming)
        c.post("/requests/${request.id}/pay", PayRequestRequest(c.main().id, key(), c.approval)).refused(ErrorCode.NOT_FOUND)
        b.post("/requests/${request.id}/pay", PayRequestRequest(b.main().id, key(), b.approval)).ok<PaymentResult>()
        b.post("/requests/${request.id}/pay", PayRequestRequest(b.main().id, key(), b.approval)).refused(ErrorCode.ALREADY_PAID)
        assertEquals(Money(3_333), a.main().balance)
    }

    @Test fun familyRolesAreEnforced() = kanzTest {
        val owner = person("Owner"); val full = person("Full"); val view = person("View")
        val account = owner.post("/family", NewFamilyRequest("")).ok<FamilySummary>().account.id
        owner.post("/family/members", AddMemberRequest(full.user.kanzId, FamilyRole.FULL)).ok<FamilySummary>(); owner.post("/family/members", AddMemberRequest(view.user.kanzId, FamilyRole.VIEW)).ok<FamilySummary>()
        owner.fund(100, account)
        suspend fun send(p: Person) = p.post("/transfers", TransferRequest(account, owner.user.id.takeIf { p !== owner } ?: full.user.id, Money.riyals(10), null, key(), p.approval))
        send(full).ok<PaymentResult>(); send(view).refused(ErrorCode.READ_ONLY)
        assertEquals(Money.riyals(90), view.get("/family").ok<FamilyDto>().summary!!.account.balance)
        full.post("/family/members", AddMemberRequest(view.user.kanzId, FamilyRole.FULL)).refused(ErrorCode.FORBIDDEN)
        full.call(HttpMethod.Put, "/family/members/${full.user.id}", AddMemberRequest("", FamilyRole.VIEW)).refused(ErrorCode.FORBIDDEN)
        owner.call(HttpMethod.Delete, "/family/members/${full.user.id}"); send(full).refused(ErrorCode.NOT_FOUND)
    }

    @Test fun abroadUsesAFreshRateOnly() {
        var at = Instant.parse("2026-12-15T00:00:00Z")
        kanzTest(rates = { at to mapOf("EGP" to 13_100_000L) }) {
            services.rates.refresh()
            val a = person(); a.fund(2_000)
            val to = a.post("/abroad/recipients", NewAbroadRecipientRequest("Friend Abroad", "EG")).ok<AbroadRecipientDto>()
            suspend fun send(rate: Long) = a.post("/abroad/transfers", AbroadRequest(to.id, Money.riyals(1_000), rate, a.main().id, null, key(), a.approval))
            send(13_000_000).refused(ErrorCode.CONFLICT)
            val paid = send(13_100_000).ok<PaymentResult>()
            assertEquals(Money.riyals(1_015), paid.total); assertEquals("EGP:1310000", paid.transactions.single().detail)
            skip(Duration.ofHours(49)); a.tokens = post("/auth/refresh", RefreshRequest(a.tokens.refreshToken)).ok()
            send(13_100_000).refused(ErrorCode.RATE_TOO_OLD); assertFalse(a.get("/abroad/rates").ok<RatesDto>().usable)
        }
    }

    @Test fun schedulesCatchUpExactlyOnce() = kanzTest {
        val a = person(); a.fund(1_000)
        val biller = a.post("/billers", NewBillerRequest("Fiber", BillerKind.INTERNET, null, Money.riyals(100), date("2026-12-20"), null, true)).ok<BillerDto>()
        a.call(HttpMethod.Patch, "/billers/${biller.id}", UpdateBillerRequest(true)).ok<BillerDto>()
        a.post("/top-ups", TopUpRequest("501234567", "Operator", Money.riyals(20), true, a.main().id, null, key(), a.approval)).ok<PaymentResult>()
        val goal = a.post("/goals", SaveGoalRequest("Trip", GoalPhoto.NONE, Money.riyals(100), 2)).ok<GoalDto>()
        a.post("/goals/${goal.id}/auto-save", AutoSaveRequest(true)).ok<GoalDto>()
        // The server was off from 15 December to 16 February.
        clock.now = Instant.parse("2027-02-16T09:00:00Z")
        coroutineScope { List(4) { async(Dispatchers.Default) { services.scheduler.runDue() } }.awaitAll() }
        repeat(3) { services.scheduler.runDue() }
        travel(clock.now, a)
        // Bills due 20 Dec and 20 Jan (the February one is not due yet), 2 missed top-ups plus the first, 2 savings of 50.
        assertEquals(Money.riyals(1_000 - 200 - 60 - 100), a.main().balance)
        assertEquals(Money.riyals(100), a.get("/goals/${goal.id}").ok<GoalDetailDto>().goal.saved)
    }

    @Test fun failedAutomaticBillIsReportedOnceAndStaysUnpaid() = kanzTest {
        val a = person()
        val biller = a.post("/billers", NewBillerRequest("Fiber", BillerKind.INTERNET, null, Money.riyals(100), date("2026-12-16"), null, false)).ok<BillerDto>()
        a.call(HttpMethod.Patch, "/billers/${biller.id}", UpdateBillerRequest(true))
        repeat(3) { services.scheduler.runDue() }
        assertEquals(1, a.get("/notices").ok<NoticesDto>().items.count { it.kind == NoticeKind.BILL_FAILED })
        assertEquals(1, a.get("/payments").ok<PaymentsDto>().dueBillIds.size)
    }

    @Test fun activityPagesSearchesAndExports() = kanzTest {
        val a = person("=Formula Name"); val b = person("Beta_Two"); a.fund(100)
        repeat(5) { a.transfer(b, Money(100L + it)).ok<PaymentResult>() }
        val seen = mutableListOf<String>(); var cursor: String? = null
        do { val page = a.get("/transactions?limit=2" + (cursor?.let { "&cursor=$it" } ?: "")).ok<TransactionPage>(); seen += page.items.map { it.id }; cursor = page.nextCursor } while (cursor != null)
        assertEquals(6, seen.size); assertEquals(6, seen.toSet().size)
        assertEquals(5, a.get("/transactions?q=beta_").ok<TransactionPage>().items.size)
        assertEquals(0, a.get("/transactions?q=betaX").ok<TransactionPage>().items.size)
        assertEquals(1, a.get("/transactions?q=1.03").ok<TransactionPage>().items.size)
        assertEquals(1, a.get("/transactions?direction=IN").ok<TransactionPage>().items.size)
        assertTrue("'=Formula Name" in b.get("/transactions/export").body<String>())
    }

    @Test fun documentsAndFines() = kanzTest {
        val a = person(); a.fund(2_000)
        val doc = a.post("/government/documents", NewDocumentRequest(DocumentKind.PASSPORT, "Me", date("2027-01-20"), Money.riyals(300), 5, Money.riyals(600), 10, Money.riyals(30))).ok<DocumentDto>()
        assertEquals(Money.riyals(630), a.post("/government/documents/${doc.id}/renew", RenewRequest(true, true, a.main().id, key(), a.approval)).ok<PaymentResult>().total)
        val fine = a.post("/government/fines", NewFineRequest(FineKind.PARKING, "Street", kotlin.time.Instant.parse("2026-12-01T10:00:00Z"), Money.riyals(150), "Car", "1234")).ok<FineDto>()
        a.post("/government/fines/pay", PayFinesRequest(listOf(fine.id), a.main().id, key(), a.approval)).ok<PaymentResult>()
        val all = a.get("/government").ok<GovernmentDto>()
        assertEquals(date("2037-01-20"), all.documents.single().expiry); assertNotNull(all.fines.single().paidAt)
    }
}
