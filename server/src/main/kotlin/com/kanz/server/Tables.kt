package com.kanz.server

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.javatime.date
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone

// Mirrors db/migration. Flyway owns the schema; these objects only describe it for queries.

object Users : Table("users") {
    val id = text("id"); val kanzId = text("kanz_id"); val name = text("name"); val email = text("email")
    val passwordHash = text("password_hash"); val emailVerified = bool("email_verified"); val phone = text("phone").nullable()
    val language = text("language"); val timeZone = text("time_zone"); val muted = text("muted")
    val isDemo = bool("is_demo"); val isDemoTemplate = bool("is_demo_template"); val demoGroup = text("demo_group").nullable()
    val demoExpiresAt = timestampWithTimeZone("demo_expires_at").nullable(); val deletedAt = timestampWithTimeZone("deleted_at").nullable()
    val createdAt = timestampWithTimeZone("created_at")
    override val primaryKey = PrimaryKey(id)
}
object EmailCodes : Table("email_codes") {
    val id = text("id"); val userId = text("user_id"); val purpose = text("purpose"); val codeHash = text("code_hash"); val tries = integer("tries")
    val expiresAt = timestampWithTimeZone("expires_at"); val usedAt = timestampWithTimeZone("used_at").nullable(); val createdAt = timestampWithTimeZone("created_at")
}
object Sessions : Table("sessions") {
    val id = text("id"); val userId = text("user_id"); val device = text("device"); val platform = text("platform")
    val pinHash = text("pin_hash").nullable(); val pinChangedAt = timestampWithTimeZone("pin_changed_at").nullable()
    val pinFailed = integer("pin_failed"); val pinLockedUntil = timestampWithTimeZone("pin_locked_until").nullable()
    val biometricHash = text("biometric_hash").nullable()
    val createdAt = timestampWithTimeZone("created_at"); val lastSeenAt = timestampWithTimeZone("last_seen_at"); val revokedAt = timestampWithTimeZone("revoked_at").nullable()
}
object RefreshTokens : Table("refresh_tokens") {
    val tokenHash = text("token_hash"); val sessionId = text("session_id")
    val expiresAt = timestampWithTimeZone("expires_at"); val usedAt = timestampWithTimeZone("used_at").nullable()
}
object Accounts : Table("accounts") {
    val id = text("id"); val kind = text("kind"); val name = text("name"); val ownerId = text("owner_id").nullable(); val createdAt = timestampWithTimeZone("created_at")
}
object Members : Table("account_members") {
    val accountId = text("account_id"); val userId = text("user_id"); val role = text("role"); val addedAt = timestampWithTimeZone("added_at")
}
object Cards : Table("cards") {
    val id = text("id"); val userId = text("user_id"); val accountId = text("account_id"); val name = text("name"); val color = text("color")
    val last4 = text("last4"); val expiry = text("expiry"); val status = text("status")
    val shoppingLimit = long("shopping_limit"); val cashLimit = long("cash_limit"); val monthlyLimit = long("monthly_limit").nullable()
    val online = bool("online"); val contactless = bool("contactless"); val abroad = bool("abroad"); val cashMachine = bool("cash_machine")
    val isMain = bool("is_main"); val createdAt = timestampWithTimeZone("created_at")
}
object Transactions : Table("transactions") {
    val id = text("id"); val reference = text("reference"); val kind = text("kind"); val category = text("category"); val note = text("note").nullable()
    val icon = text("icon").nullable(); val cardId = text("card_id").nullable(); val detail = text("detail").nullable()
    val createdBy = text("created_by").nullable(); val createdAt = timestampWithTimeZone("created_at")
}
object Entries : Table("ledger_entries") {
    val id = text("id"); val transactionId = text("transaction_id"); val accountId = text("account_id"); val amount = long("amount")
    val title = text("title"); val counterpartyId = text("counterparty_id").nullable(); val createdAt = timestampWithTimeZone("created_at")
}
object IdempotencyKeys : Table("idempotency_keys") {
    val userId = text("user_id"); val key = text("key"); val requestHash = text("request_hash"); val response = text("response").nullable(); val createdAt = timestampWithTimeZone("created_at")
}
object Contacts : Table("contacts") {
    val userId = text("user_id"); val contactId = text("contact_id"); val createdAt = timestampWithTimeZone("created_at")
}
object Billers : Table("billers") {
    val id = text("id"); val userId = text("user_id"); val name = text("name"); val kind = text("kind"); val accountNumber = text("account_number").nullable()
    val autoPay = bool("auto_pay"); val repeatsMonthly = bool("repeats_monthly"); val dueDay = integer("due_day"); val createdAt = timestampWithTimeZone("created_at")
}
object Bills : Table("bills") {
    val id = text("id"); val billerId = text("biller_id"); val amount = long("amount"); val dueDate = date("due_date"); val usage = text("usage").nullable()
    val transactionId = text("transaction_id").nullable(); val paidAt = timestampWithTimeZone("paid_at").nullable()
}
object TopUps : Table("top_up_schedules") {
    val id = text("id"); val userId = text("user_id"); val accountId = text("account_id"); val phone = text("phone"); val operator = text("operator")
    val amount = long("amount"); val day = integer("day"); val nextRun = date("next_run")
}
object Documents : Table("documents") {
    val id = text("id"); val userId = text("user_id"); val kind = text("kind"); val person = text("person"); val expiry = date("expiry")
    val fee = long("fee"); val years = integer("years"); val longFee = long("long_fee").nullable(); val longYears = integer("long_years").nullable()
    val deliveryFee = long("delivery_fee").nullable(); val createdAt = timestampWithTimeZone("created_at")
}
object Fines : Table("fines") {
    val id = text("id"); val userId = text("user_id"); val kind = text("kind"); val place = text("place"); val happenedAt = timestampWithTimeZone("happened_at")
    val amount = long("amount"); val vehicle = text("vehicle"); val plate = text("plate"); val objection = text("objection").nullable()
    val transactionId = text("transaction_id").nullable(); val paidAt = timestampWithTimeZone("paid_at").nullable()
}
object Budgets : Table("budgets") { val userId = text("user_id"); val category = text("category"); val amount = long("amount") }
object Goals : Table("goals") {
    val id = text("id"); val userId = text("user_id"); val accountId = text("account_id"); val name = text("name"); val photo = text("photo")
    val target = long("target"); val months = integer("months"); val autoSave = bool("auto_save"); val autoDay = integer("auto_day")
    val nextRun = date("next_run").nullable(); val closedAt = timestampWithTimeZone("closed_at").nullable(); val createdAt = timestampWithTimeZone("created_at")
}
object Requests : Table("money_requests") {
    val id = text("id"); val fromUser = text("from_user"); val toUser = text("to_user"); val title = text("title"); val message = text("message").nullable()
    val amount = long("amount"); val status = text("status"); val transactionId = text("transaction_id").nullable(); val createdAt = timestampWithTimeZone("created_at")
}
object AbroadRecipients : Table("abroad_recipients") {
    val id = text("id"); val userId = text("user_id"); val name = text("name"); val country = text("country"); val currency = text("currency"); val last4 = text("last4"); val createdAt = timestampWithTimeZone("created_at")
}
object FxRates : Table("fx_rates") { val currency = text("currency"); val rateMicros = long("rate_micros"); val rateAt = timestampWithTimeZone("rate_at") }
object Notices : Table("notices") {
    val id = text("id"); val userId = text("user_id"); val kind = text("kind"); val args = text("args"); val linkId = text("link_id").nullable()
    val dedupe = text("dedupe").nullable(); val createdAt = timestampWithTimeZone("created_at"); val readAt = timestampWithTimeZone("read_at").nullable()
}
object ScheduledRuns : Table("scheduled_runs") {
    val kind = text("kind"); val itemId = text("item_id"); val dueDate = date("due_date"); val ok = bool("ok"); val ranAt = timestampWithTimeZone("ran_at")
}
object AuditLog : Table("audit_log") { val userId = text("user_id").nullable(); val event = text("event"); val detail = text("detail").nullable(); val client = text("client").nullable() }
object Photos : Table("profile_photos") {
    val userId = text("user_id"); val version = text("version"); val image = binary("image"); val signature = text("signature"); val updatedAt = timestampWithTimeZone("updated_at")
    override val primaryKey = PrimaryKey(userId)
}
