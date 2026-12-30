package com.kanz.server

import com.kanz.core.*
import io.ktor.http.*
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.principal
import io.ktor.server.request.receive
import io.ktor.server.response.*
import io.ktor.server.routing.*
import java.time.LocalDate
import java.time.YearMonth

private val RoutingContext.me: Caller get() = call.principal<Caller>()!!
private fun RoutingContext.path(name: String) = call.parameters[name]!!
private fun RoutingContext.query(name: String) = call.request.queryParameters[name]?.takeIf { it.isNotBlank() }
private inline fun <reified E : Enum<E>> parse(value: String, field: String): E = enumValues<E>().firstOrNull { it.name == value } ?: throw ApiException(ErrorCode.VALIDATION, fields = mapOf(field to "invalid"))
private suspend inline fun RoutingContext.done() = call.respond(HttpStatusCode.NoContent)

fun Route.api(s: Services) {
    get("/health") { call.respond(Health("ok")) }
    get("/openapi.yaml") { call.respondText(Services::class.java.getResource("/openapi.yaml")!!.readText(), ContentType.parse("application/yaml")) }
    route("/v1") {
        route("/auth") {
            get("/config") { call.respond(AuthConfig(s.config.signUpOpen, s.demo.available, s.photos.publicKey)) }
            post("/sign-up") { call.respond(s.auth.signUp(call.receive(), s.client(call))) }
            post("/resend-code") { call.respond(s.auth.resend(call.receive(), s.client(call))) }
            post("/verify-email") { call.respond(s.auth.verifyEmail(call.receive(), s.client(call))) }
            post("/login") {
                val r = call.receive<LoginRequest>()
                call.respond(s.auth.login(r, s.client(call)) ?: s.demo.visit(DemoRequest(r.device, call.request.headers[HttpHeaders.AcceptLanguage]?.take(2) ?: "en"), s.client(call)))
            }
            post("/demo") { call.respond(s.demo.visit(call.receive(), s.client(call))) }
            post("/refresh") { call.respond(s.auth.refresh(call.receive<RefreshRequest>().refreshToken, s.client(call))) }
            post("/forgot-password") { call.respond(s.auth.forgotPassword(call.receive(), s.client(call))) }
            post("/reset-password") { s.auth.resetPassword(call.receive(), s.client(call)); done() }
        }
        authenticate {
            route("/me") {
                get { call.respond(s.auth.me(me)) }
                patch { call.respond(s.auth.update(me, call.receive())) }
                get("/photo") { call.respond(s.photos.get(me)) }
                put("/photo") { call.respond(s.photos.save(me, call.receive())) }
                delete("/photo") { call.respond(s.photos.remove(me)) }
                post("/delete") { s.auth.deleteUser(me, call.receive()); done() }
                post("/password") { s.auth.changePassword(me, call.receive()); done() }
                post("/pin") { s.auth.setPin(me, call.receive()); done() }
                post("/approve") { s.auth.approve(me, call.receive<ApprovalRequest>().approval); done() }
                post("/biometric") { call.respond(s.auth.enableBiometric(me, call.receive<ApprovalRequest>().approval)) }
                delete("/biometric") { s.auth.disableBiometric(me); done() }
                get("/sessions") { call.respond(s.auth.sessions(me)) }
                delete("/sessions/{id}") { s.auth.removeSession(me, path("id")); done() }
                post("/sign-out") { s.auth.signOut(me); done() }
                post("/sign-out-all") { s.auth.signOutEverywhere(me); done() }
            }
            get("/home") { call.respond(s.home(me)) }
            post("/add-money") { call.respond(s.payments.addMoney(me, call.receive())) }

            get("/transactions") {
                call.respond(s.db.tx { s.ledger.list(filter(s), query("limit")?.toIntOrNull()?.coerceIn(1, 100) ?: 30, query("cursor")) })
            }
            get("/transactions/export") {
                val items = s.db.tx { s.ledger.list(filter(s), 5_000).items }
                call.response.header(HttpHeaders.ContentDisposition, "attachment; filename=kanz.csv")
                call.respondText(csv(items, me), ContentType.Text.CSV.withCharset(Charsets.UTF_8))
            }
            get("/transactions/{id}") {
                call.respond(s.db.tx { s.ledger.list(Ledger.Filter(s.accountsOf(me), entryId = path("id")), 1).items.firstOrNull() } ?: refuse(ErrorCode.NOT_FOUND))
            }

            route("/contacts") {
                get { call.respond(s.contacts.list(me)) }
                post { call.respond(s.contacts.add(me, call.receive<AddContactRequest>().kanzId)) }
                delete("/{id}") { s.contacts.remove(me, path("id")); done() }
                get("/{id}/quick-amounts") { call.respond(s.contacts.quickAmounts(me, path("id"))) }
            }
            get("/people/{kanzId}") { call.respond(s.contacts.find(me, path("kanzId"))) }
            post("/transfers") {
                val r = call.receive<TransferRequest>()
                call.respond(s.transfers.send(me, r.idempotencyKey, r.approval, Transfer.ToUser(r.fromAccountId, r.toUserId, r.amount, checkOptional(r.note, Rules.NOTE_MAX, "note"))))
            }

            route("/cards") {
                get { call.respond(s.cards.all(me)) }
                post { val c = me; call.respond(s.cards.create(c, call.receive()) { s.access.mainAccount(c.userId) }) }
                patch("/{id}") { call.respond(s.cards.update(me, path("id"), call.receive())) }
                post("/{id}/lost") { s.auth.approve(me, call.receive<ApprovalRequest>().approval); call.respond(s.cards.reportLost(me, path("id"))) }
                post("/{id}/pin") { s.auth.approve(me, call.receive<ApprovalRequest>().approval); call.respond(s.cards.pin(me, path("id"))) }
                post("/{id}/purchases") {
                    val c = me; val id = path("id"); val r = call.receive<PurchaseRequest>()
                    val merchant = checkText(r.merchant, Rules.TITLE_MAX, "merchant"); checkField(r.category.isSpending, "category"); checkAmount(r.amount)
                    call.respond(s.payments.run(c, r.idempotencyKey, r.approval, listOf("purchase", id, merchant, r.amount, r.category, r.channel)) {
                        val account = s.access.mainAccount(c.userId)
                        s.cards.authorize(c, id, account, r.amount, r.channel)
                        s.payments.result(account, s.payments.payOutside(c, account, r.amount, TxKind.PURCHASE, r.category, merchant, detail = r.channel.name, cardId = id))
                    })
                }
            }

            get("/payments") { call.respond(s.bills.overview(me)) }
            route("/billers") {
                get { call.respond(s.bills.billers(me)) }
                post { call.respond(s.bills.add(me, call.receive())) }
                patch("/{id}") { call.respond(s.bills.setAutoPay(me, path("id"), call.receive<UpdateBillerRequest>().autoPay)) }
                delete("/{id}") { s.bills.delete(me, path("id")); done() }
                post("/{id}/bills") { call.respond(s.bills.addBill(me, path("id"), call.receive())) }
            }
            post("/bills/pay") { call.respond(s.bills.pay(me, call.receive())) }
            post("/top-ups") { call.respond(s.bills.topUp(me, call.receive())) }
            delete("/top-ups/{id}") { s.bills.deleteTopUp(me, path("id")); done() }

            route("/government") {
                get { call.respond(s.government.all(me)) }
                post("/documents") { call.respond(s.government.addDocument(me, call.receive())) }
                delete("/documents/{id}") { s.government.deleteDocument(me, path("id")); done() }
                post("/documents/{id}/renew") { call.respond(s.government.renew(me, path("id"), call.receive())) }
                post("/fines") { call.respond(s.government.addFine(me, call.receive())) }
                delete("/fines/{id}") { s.government.deleteFine(me, path("id")); done() }
                post("/fines/{id}/objection") { s.government.`object`(me, path("id"), call.receive()); done() }
                post("/fines/pay") { call.respond(s.government.payFines(me, call.receive())) }
            }

            get("/insights") { call.respond(s.spending.insights(me)) }
            route("/budgets") {
                get { call.respond(s.spending.budgets(me)) }
                put("/{category}") { call.respond(s.spending.setBudget(me, parse(path("category"), "category"), call.receive<SetBudgetRequest>().limit)) }
                delete("/{category}") { call.respond(s.spending.deleteBudget(me, parse(path("category"), "category"))) }
            }
            route("/goals") {
                get { call.respond(s.goals.all(me)) }
                post { call.respond(s.goals.create(me, call.receive())) }
                get("/{id}") { call.respond(s.goals.detail(me, path("id"))) }
                put("/{id}") { call.respond(s.goals.update(me, path("id"), call.receive())) }
                delete("/{id}") { s.goals.close(me, path("id")); done() }
                post("/{id}/auto-save") { call.respond(s.goals.setAutoSave(me, path("id"), call.receive<AutoSaveRequest>().on)) }
                post("/{id}/deposit") { val c = me; val r = call.receive<GoalMoveRequest>(); val main = s.db.tx { s.access.mainAccount(c.userId) }; call.respond(s.transfers.send(c, r.idempotencyKey, r.approval, Transfer.IntoGoal(main, path("id"), r.amount))) }
                post("/{id}/withdraw") { val c = me; val r = call.receive<GoalMoveRequest>(); val main = s.db.tx { s.access.mainAccount(c.userId) }; call.respond(s.transfers.send(c, r.idempotencyKey, r.approval, Transfer.OutOfGoal(main, path("id"), r.amount))) }
            }

            route("/family") {
                get { call.respond(s.family.get(me)) }
                post { call.respond(s.family.create(me, call.receive())) }
                post("/members") { call.respond(s.family.addMember(me, call.receive())) }
                put("/members/{id}") { call.respond(s.family.setRole(me, path("id"), call.receive<AddMemberRequest>().role)) }
                delete("/members/{id}") { s.family.removeMember(me, path("id")); done() }
            }
            route("/requests") {
                get { call.respond(s.requests.all(me)) }
                post { call.respond(s.requests.split(me, call.receive())) }
                post("/{id}/pay") { call.respond(s.requests.pay(me, path("id"), call.receive())) }
                post("/{id}/close") { s.requests.close(me, path("id")); done() }
            }
            route("/abroad") {
                get("/rates") { call.respond(s.rates.all()) }
                get("/recipients") { call.respond(s.rates.recipients(me)) }
                post("/recipients") { call.respond(s.rates.addRecipient(me, call.receive())) }
                delete("/recipients/{id}") { s.rates.removeRecipient(me, path("id")); done() }
                post("/transfers") { val r = call.receive<AbroadRequest>(); call.respond(s.transfers.send(me, r.idempotencyKey, r.approval, Transfer.Abroad(r.accountId, r.recipientId, r.amount, r.rateMicros, checkOptional(r.note, Rules.NOTE_MAX, "note")))) }
            }
            route("/notices") {
                get { call.respond(s.notices.list(me)) }
                post("/read") { s.notices.markRead(me, query("id")); done() }
                delete("/{id}") { s.notices.delete(me, path("id")); done() }
            }
        }
    }
}

/** Without an account parameter, activity covers the caller's main account. */
private fun RoutingContext.filter(s: Services): Ledger.Filter {
    val account = query("account")?.also { s.access.role(me, it) } ?: s.access.mainAccount(me.userId)
    val month = query("month")?.let { try { YearMonth.parse(it) } catch (e: Exception) { refuse(ErrorCode.VALIDATION) } }
    return Ledger.Filter(
        listOf(account), query("card"), query("category")?.let { parse<Category>(it, "category") }, query("direction")?.let { parse<Direction>(it, "direction") } ?: Direction.ALL,
        query("q")?.take(60), month?.startsAt(me.zone), month?.plusMonths(1)?.startsAt(me.zone),
    )
}

private fun csv(items: List<TransactionDto>, caller: Caller): String = buildString {
    append('\uFEFF').append("Date,Time,Reference,Type,Category,Name,Note,Amount SAR\r\n")
    items.forEach { t ->
        val at = java.time.Instant.ofEpochMilli(t.at.toEpochMilliseconds()).atZone(caller.zone)
        val amount = (if (t.amount.halalas < 0) "-" else "") + kotlin.math.abs(t.amount.halalas).let { "${it / 100}.${(it % 100).toString().padStart(2, '0')}" }
        append(listOf(at.toLocalDate().toString(), "%02d:%02d".format(at.hour, at.minute), t.reference, t.kind.name, t.category.name, t.title, t.note.orEmpty(), amount).mapIndexed { i, v -> cell(v, i == 5 || i == 6) }.joinToString(",")).append("\r\n")
    }
}
/** Text a person typed must not run as a formula when the file is opened in a spreadsheet. */
private fun cell(value: String, typed: Boolean): String {
    val safe = if (typed && value.firstOrNull() in setOf('=', '+', '-', '@', '\t', '\r')) "'$value" else value
    return if (safe.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + safe.replace("\"", "\"\"") + "\"" else safe
}
