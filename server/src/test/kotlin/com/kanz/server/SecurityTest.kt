package com.kanz.server

import com.kanz.core.*
import io.ktor.client.call.body
import io.ktor.client.request.*
import io.ktor.client.statement.bodyAsText
import io.ktor.http.*
import java.sql.SQLException
import java.time.Duration
import kotlin.test.*
import kotlinx.datetime.LocalDate

class SecurityTest {
    /** Every endpoint that takes an id, called by another customer with real ids. New endpoints belong in this list. */
    @Test fun nobodyReachesAnotherPersonsData() = kanzTest(rates = { clockNow to mapOf("EGP" to 13_000_000L) }) {
        services.rates.refresh()
        val a = person("Victim"); val b = person("Attacker"); a.fund(1_000); b.fund(1_000)
        val main = a.main().id; val card = a.get("/cards").ok<List<CardDto>>().single().id
        val biller = a.post("/billers", NewBillerRequest("Bill", BillerKind.WATER, null, Money.riyals(10), LocalDate(2026, 12, 20), null, false)).ok<BillerDto>()
        val doc = a.post("/government/documents", NewDocumentRequest(DocumentKind.PASSPORT, "Me", LocalDate(2027, 1, 20), Money.riyals(300), 5)).ok<DocumentDto>().id
        val fine = a.post("/government/fines", NewFineRequest(FineKind.PARKING, "Street", kotlin.time.Instant.parse("2026-12-01T10:00:00Z"), Money.riyals(150), "Car", "1234")).ok<FineDto>().id
        val goal = a.post("/goals", SaveGoalRequest("Goal", GoalPhoto.HOME, Money.riyals(100), 5)).ok<GoalDto>().id
        a.post("/goals/$goal/deposit", GoalMoveRequest(Money.riyals(50), key(), a.approval)).ok<PaymentResult>()
        a.post("/top-ups", TopUpRequest("501234567", "Operator", Money.riyals(20), true, main, null, key(), a.approval)).ok<PaymentResult>()
        val topUp = a.get("/payments").ok<PaymentsDto>().scheduled.first { it.billerId == null }.id
        val family = a.post("/family", NewFamilyRequest("")).ok<FamilySummary>().account.id
        val abroad = a.post("/abroad/recipients", NewAbroadRecipientRequest("Friend", "EG")).ok<AbroadRecipientDto>().id
        val c = person("Third"); a.post("/requests", SplitRequest("Dinner", Money.riyals(50), listOf(c.user.id), null, key()))
        val request = c.get("/requests").ok<List<MoneyRequestDto>>().single().id
        val tx = a.home().recent.first().id
        val notice = c.get("/notices").ok<NoticesDto>().items.first().id
        val session = a.get("/me/sessions").ok<List<SessionDto>>().single().id
        val before = a.home(); val ok = b.approval; val mine = b.main().id
        val get = HttpMethod.Get; val post = HttpMethod.Post; val put = HttpMethod.Put; val patch = HttpMethod.Patch; val delete = HttpMethod.Delete

        val attacks: List<Triple<HttpMethod, String, Any?>> = listOf(
            Triple(delete, "/me/sessions/$session", null),
            Triple(post, "/add-money", AddMoneyRequest(Money.riyals(1), main, key(), ok)),
            Triple(get, "/transactions?account=$main", null), Triple(get, "/transactions/export?account=$main", null), Triple(get, "/transactions/$tx", null),
            Triple(post, "/transfers", TransferRequest(main, b.user.id, Money.riyals(1), null, key(), ok)), Triple(post, "/transfers", TransferRequest(family, b.user.id, Money.riyals(1), null, key(), ok)),
            Triple(patch, "/cards/$card", UpdateCardRequest(frozen = true)), Triple(post, "/cards/$card/lost", ApprovalRequest(ok)), Triple(post, "/cards/$card/pin", ApprovalRequest(ok)),
            Triple(post, "/cards/$card/purchases", PurchaseRequest("Shop", Money.riyals(1), Category.SHOPPING, PurchaseChannel.ONLINE, key(), ok)),
            Triple(patch, "/billers/${biller.id}", UpdateBillerRequest(true)), Triple(delete, "/billers/${biller.id}", null), Triple(post, "/billers/${biller.id}/bills", NewBillRequest(Money.riyals(1), LocalDate(2026, 12, 20), null)),
            Triple(post, "/bills/pay", PayBillsRequest(listOf(biller.current!!.id), mine, null, key(), ok)), Triple(post, "/bills/pay", PayBillsRequest(listOf(biller.current!!.id), main, card, key(), ok)),
            Triple(post, "/top-ups", TopUpRequest("501234567", "Operator", Money.riyals(20), false, main, null, key(), ok)), Triple(post, "/top-ups", TopUpRequest("501234567", "Operator", Money.riyals(20), false, mine, card, key(), ok)), Triple(delete, "/top-ups/$topUp", null),
            Triple(delete, "/government/documents/$doc", null), Triple(post, "/government/documents/$doc/renew", RenewRequest(false, false, mine, key(), ok)),
            Triple(delete, "/government/fines/$fine", null), Triple(post, "/government/fines/$fine/objection", ObjectionRequest("x")), Triple(post, "/government/fines/pay", PayFinesRequest(listOf(fine), mine, key(), ok)),
            Triple(get, "/goals/$goal", null), Triple(put, "/goals/$goal", SaveGoalRequest("x", GoalPhoto.HOME, Money.riyals(1), 1)), Triple(delete, "/goals/$goal", null), Triple(post, "/goals/$goal/auto-save", AutoSaveRequest(true)),
            Triple(post, "/goals/$goal/deposit", GoalMoveRequest(Money.riyals(1), key(), ok)), Triple(post, "/goals/$goal/withdraw", GoalMoveRequest(Money.riyals(1), key(), ok)),
            Triple(post, "/family/members", AddMemberRequest(b.user.kanzId, FamilyRole.FULL)), Triple(put, "/family/members/${a.user.id}", AddMemberRequest("", FamilyRole.VIEW)), Triple(delete, "/family/members/${a.user.id}", null),
            Triple(post, "/requests/$request/pay", PayRequestRequest(mine, key(), ok)), Triple(post, "/requests/$request/close", null),
            Triple(delete, "/abroad/recipients/$abroad", null), Triple(post, "/abroad/transfers", AbroadRequest(abroad, Money.riyals(1), 13_000_000, mine, null, key(), ok)),
            Triple(delete, "/notices/$notice", null),
        )
        attacks.forEachIndexed { i, (method, path, body) ->
            if (i % 20 == 19) skip(Duration.ofSeconds(61))
            assertEquals(HttpStatusCode.NotFound, b.call(method, path, body).status, "$method $path")
        }
        assertEquals(before, a.home()); assertEquals(Money.riyals(1_000), b.main().balance)
        assertTrue(b.get("/billers").ok<List<BillerDto>>().isEmpty() && b.get("/goals").ok<List<GoalDto>>().isEmpty() && b.get("/abroad/recipients").ok<List<AbroadRecipientDto>>().isEmpty())
    }
    private val clockNow = java.time.Instant.parse("2026-12-15T00:00:00Z")

    @Test fun everythingExceptStartNeedsAToken() = kanzTest {
        listOf("/me", "/home", "/transactions", "/contacts", "/cards", "/payments", "/billers", "/government", "/insights", "/budgets", "/goals", "/family", "/requests", "/abroad/rates", "/notices").forEach {
            assertEquals(HttpStatusCode.Unauthorized, http.get("/v1$it").status, it)
            assertEquals(HttpStatusCode.Unauthorized, http.get("/v1$it") { bearerAuth("eyJhbGciOiJub25lIn0.eyJzdWIiOiJ4In0.") }.status, it)
        }
        val p = person(); skip(Duration.ofMinutes(16)); p.get("/me").refused(ErrorCode.UNAUTHORIZED)
    }

    @Test fun ledgerCannotBeRewrittenOrUnbalanced() = kanzTest {
        val a = person(); a.fund(10)
        Postgres.connect("kanz_app", Postgres.APP_PASSWORD).use { db ->
            listOf("update ledger_entries set amount = 5", "delete from ledger_entries", "delete from transactions", "truncate ledger_entries", "delete from audit_log", "drop table users").forEach { sql ->
                assertFailsWith<SQLException>(sql) { db.createStatement().execute(sql) }
            }
            db.autoCommit = false
            db.createStatement().execute("insert into transactions (id, reference, kind, category, created_at) values ('t-${Ids.new()}', '${Ids.new()}', 'ADD_MONEY', 'INCOME', now())")
            assertFailsWith<SQLException> {
                db.createStatement().execute("insert into ledger_entries (id, transaction_id, account_id, amount, title, created_at) select '${Ids.new()}', id, 'system-funding', 100, '', now() from transactions limit 1"); db.commit()
            }
        }
    }

    @Test fun errorsStayPlain() = kanzTest {
        val p = person()
        val bad = http.post("/v1/auth/login") { contentType(ContentType.Application.Json); setBody("{\"email\":") }
        assertEquals(HttpStatusCode.BadRequest, bad.status); assertFalse("Exception" in bad.bodyAsText())
        p.get("/transactions?cursor=abc").refused(ErrorCode.VALIDATION); p.get("/transactions?category=NOPE").refused(ErrorCode.VALIDATION)
        assertEquals(HttpStatusCode.PayloadTooLarge, http.post("/v1/auth/login") { contentType(ContentType.Application.Json); setBody("x".repeat(70_000)) }.status)
        assertEquals("nosniff", http.get("/health").headers["X-Content-Type-Options"])
    }

    @Test fun forwardedAddressIsBelievedOnlyFromOurProxy() = kanzTest {
        repeat(30) { i -> http.post("/v1/auth/login") { header("X-Forwarded-For", "10.0.0.$i"); contentType(ContentType.Application.Json); setBody(LoginRequest("a$i@example.com", "whatever pass", phone)) } }
        assertEquals(ErrorCode.RATE_LIMITED, http.post("/v1/auth/login") { header("X-Forwarded-For", "10.9.9.9"); contentType(ContentType.Application.Json); setBody(LoginRequest("z@example.com", "whatever pass", phone)) }.body<ApiError>().code)
    }

    @Test fun demoVisitorsAreSeparateAndTemporary() = kanzTest {
        val one = post("/auth/login", LoginRequest("demo@kanz.test", "Kanz@2027", phone)).ok<SignedIn>()
        val two = post("/auth/demo", DemoRequest(phone, "ar")).ok<SignedIn>()
        assertNotEquals(one.user.id, two.user.id); assertTrue(one.user.isDemo)
        val a = Person(http, "", one.tokens, one.user, "2580"); val b = Person(http, "", two.tokens, two.user, "2580")
        a.post("/me/pin", SetPinRequest("2580")); b.post("/me/pin", SetPinRequest("2580"))
        val home = a.home(); assertTrue(home.main.balance > Money.ZERO); assertEquals(2, home.goals.size); assertNotNull(home.family)
        assertEquals(6, a.get("/insights").ok<InsightsDto>().months.size)
        assertEquals(a.home().main.balance, b.home().main.balance)
        a.fund(500); assertNotEquals(a.home().main.balance, b.home().main.balance)
        a.get("/people/${two.user.kanzId}").refused(ErrorCode.USER_NOT_FOUND)
        val real = person(); real.get("/people/${one.user.kanzId}").refused(ErrorCode.USER_NOT_FOUND); a.get("/people/${real.user.kanzId}").refused(ErrorCode.USER_NOT_FOUND)
        real.fund(10); real.transfer(a, Money.riyals(1)).refused(ErrorCode.USER_NOT_FOUND)
        val friend = a.get("/contacts").ok<List<ContactDto>>().single().person
        a.post("/transfers", TransferRequest(home.main.id, friend.userId, Money.riyals(5), null, key(), a.approval)).ok<PaymentResult>()
        a.post("/me/password", ChangePasswordRequest("Kanz@2027", "something else 1")).refused(ErrorCode.DEMO_NOT_ALLOWED)
        a.post("/me/delete", DeleteUserRequest("Kanz@2027")).refused(ErrorCode.DEMO_NOT_ALLOWED)
        skip(Duration.ofHours(25)); services.scheduler.runDue()
        post("/auth/refresh", RefreshRequest(one.tokens.refreshToken)).refused(ErrorCode.UNAUTHORIZED)
        Postgres.connect("kanz_admin", "admin").use { db ->
            db.createStatement().executeQuery("select (select count(*) from users where id = '${one.user.id}'), (select coalesce(sum(amount), 0) from ledger_entries)").use { it.next(); assertEquals(0, it.getInt(1)); assertEquals(0, it.getLong(2)) }
        }
        post("/auth/login", LoginRequest("demo@kanz.test", "Kanz@2027", phone)).ok<SignedIn>()
    }
}
