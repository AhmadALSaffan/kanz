package com.kanz.core

import kotlin.time.Instant
import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

// Request and response types shared by the app and the server.

@Serializable data class ApiError(val code: ErrorCode, val message: String, val fields: Map<String, String> = emptyMap(), val details: Map<String, String> = emptyMap())
@Serializable data class Health(val status: String)

/** Proof that the person is present: the PIN, or the secret a biometric unlocked on this phone. */
@Serializable data class Approval(val pin: String? = null, val biometricSecret: String? = null)

// ---- Start and sign in ----
@Serializable data class AuthConfig(val signUpOpen: Boolean, val demoAvailable: Boolean, val photoKey: String? = null)
@Serializable data class DeviceInfo(val name: String, val platform: String)
@Serializable data class SignUpRequest(val name: String, val email: String, val password: String, val language: String)
@Serializable data class EmailRequest(val email: String)
@Serializable data class CodeSent(val resendInSeconds: Int, val validMinutes: Int)
@Serializable data class VerifyEmailRequest(val email: String, val code: String, val password: String, val device: DeviceInfo)
@Serializable data class LoginRequest(val email: String, val password: String, val device: DeviceInfo)
@Serializable data class DemoRequest(val device: DeviceInfo, val language: String)
@Serializable data class ResetPasswordRequest(val email: String, val code: String, val newPassword: String)
@Serializable data class ChangePasswordRequest(val oldPassword: String, val newPassword: String)
@Serializable data class RefreshRequest(val refreshToken: String)
@Serializable data class Tokens(val accessToken: String, val refreshToken: String)
@Serializable data class SignedIn(val tokens: Tokens, val user: UserDto)
@Serializable data class SetPinRequest(val pin: String, val oldPin: String? = null, val password: String? = null)
@Serializable data class BiometricSecret(val secret: String)
@Serializable data class SessionDto(val id: String, val device: String, val platform: String, val lastSeen: Instant, val current: Boolean)

@Serializable data class UserDto(
    val id: String, val kanzId: String, val name: String, val email: String, val phone: String?, val language: String,
    val isDemo: Boolean, val hasPin: Boolean, val hasBiometric: Boolean, val pinChangedAt: Instant?,
    val mutedNotices: Set<NoticeGroup> = emptySet(),
    /** The version of the profile picture, or null without one. */
    val photo: String? = null,
)
/** A square JPEG in base64, with the server's signature over [PhotoRules.signed]. */
@Serializable data class PhotoDto(val version: String, val image: String, val signature: String)
@Serializable data class SavePhotoRequest(val image: String)
@Serializable data class UpdateUserRequest(val name: String? = null, val phone: String? = null, val language: String? = null, val mutedNotices: Set<NoticeGroup>? = null)
@Serializable data class DeleteUserRequest(val password: String)
@Serializable data class PersonDto(val userId: String, val kanzId: String, val name: String)

// ---- Accounts and activity ----
@Serializable data class AccountDto(val id: String, val kind: AccountKind, val name: String, val balance: Money, val last4: String? = null)
@Serializable data class TransactionDto(
    val id: String, val accountId: String, val reference: String, val kind: TxKind, val category: Category,
    val amount: Money, val title: String, val counterpartyId: String? = null, val note: String? = null,
    val icon: BillerKind? = null, val detail: String? = null, val cardId: String? = null, val byName: String? = null, val at: Instant,
)
@Serializable data class TransactionPage(val items: List<TransactionDto>, val nextCursor: String? = null)
@Serializable data class HomeDto(
    val main: AccountDto, val family: FamilySummary?, val spentThisMonth: Money, val goals: List<GoalDto>,
    val recent: List<TransactionDto>, val unread: Int, val pendingRequests: Int,
)
@Serializable data class AddMoneyRequest(val amount: Money, val accountId: String, val idempotencyKey: String, val approval: Approval)
/** One saved payment, or several when bills are paid together. */
@Serializable data class PaymentResult(val transactions: List<TransactionDto>, val balance: Money) {
    val total get() = Money(transactions.sumOf { -it.amount.halalas })
}

// ---- Send ----
@Serializable data class ContactDto(val person: PersonDto, val timesSent: Int, val lastSentAt: Instant?, val lastAmount: Money?)
@Serializable data class AddContactRequest(val kanzId: String)
@Serializable data class QuickAmounts(val amounts: List<Money>)
@Serializable data class TransferRequest(val fromAccountId: String, val toUserId: String, val amount: Money, val note: String?, val idempotencyKey: String, val approval: Approval)

// ---- Cards ----
@Serializable data class CardDto(
    val id: String, val name: String, val color: CardColor, val last4: String, val holder: String, val expiry: String, val status: CardStatus,
    val shoppingLimit: Money, val cashLimit: Money, val monthlyLimit: Money?, val online: Boolean, val contactless: Boolean, val abroad: Boolean, val cashMachine: Boolean,
    val isMain: Boolean,
)
@Serializable data class NewCardRequest(val name: String, val color: CardColor, val monthlyLimit: Money?)
@Serializable data class UpdateCardRequest(
    val frozen: Boolean? = null, val shoppingLimit: Money? = null, val cashLimit: Money? = null,
    val online: Boolean? = null, val contactless: Boolean? = null, val abroad: Boolean? = null, val cashMachine: Boolean? = null,
)
@Serializable data class ApprovalRequest(val approval: Approval)
@Serializable data class CardPin(val pin: String)
@Serializable data class PurchaseRequest(val merchant: String, val amount: Money, val category: Category, val channel: PurchaseChannel, val idempotencyKey: String, val approval: Approval)

// ---- Bills, top-up, government ----
@Serializable data class BillDto(val id: String, val amount: Money, val dueDate: LocalDate, val usage: String?, val paidAt: Instant?)
@Serializable data class BillerDto(
    val id: String, val name: String, val kind: BillerKind, val accountNumber: String?, val autoPay: Boolean, val repeatsMonthly: Boolean,
    val current: BillDto?, val history: List<BillDto>,
)
@Serializable data class NewBillerRequest(val name: String, val kind: BillerKind, val accountNumber: String?, val amount: Money, val dueDate: LocalDate, val usage: String?, val repeatsMonthly: Boolean)
@Serializable data class NewBillRequest(val amount: Money, val dueDate: LocalDate, val usage: String?)
@Serializable data class UpdateBillerRequest(val autoPay: Boolean)
@Serializable data class PayBillsRequest(val billIds: List<String>, val accountId: String, val cardId: String? = null, val idempotencyKey: String, val approval: Approval)
@Serializable data class ScheduledDto(val id: String, val title: String, val kind: BillerKind, val date: LocalDate, val amount: Money, val automatic: Boolean, val billerId: String?)
@Serializable data class PaymentsDto(val dueThisWeek: Money, val dueBillIds: List<String>, val scheduled: List<ScheduledDto>)
@Serializable data class TopUpRequest(val phone: String, val operator: String, val amount: Money, val repeatMonthly: Boolean, val accountId: String, val cardId: String? = null, val idempotencyKey: String, val approval: Approval)

@Serializable data class DocumentDto(val id: String, val kind: DocumentKind, val person: String, val expiry: LocalDate, val fee: Money, val years: Int, val longFee: Money?, val longYears: Int?, val deliveryFee: Money?)
@Serializable data class NewDocumentRequest(val kind: DocumentKind, val person: String, val expiry: LocalDate, val fee: Money, val years: Int, val longFee: Money? = null, val longYears: Int? = null, val deliveryFee: Money? = null)
@Serializable data class RenewRequest(val longTerm: Boolean, val delivery: Boolean, val accountId: String, val idempotencyKey: String, val approval: Approval)
@Serializable data class FineDto(val id: String, val kind: FineKind, val place: String, val at: Instant, val amount: Money, val vehicle: String, val plate: String, val objection: String?, val paidAt: Instant?)
@Serializable data class NewFineRequest(val kind: FineKind, val place: String, val at: Instant, val amount: Money, val vehicle: String, val plate: String)
@Serializable data class ObjectionRequest(val note: String)
@Serializable data class PayFinesRequest(val fineIds: List<String>, val accountId: String, val idempotencyKey: String, val approval: Approval)
@Serializable data class GovernmentDto(val documents: List<DocumentDto>, val fines: List<FineDto>)

// ---- Insights, budgets, goals ----
/** [month] is "2026-12". */
@Serializable data class MonthSpending(val month: String, val total: Money, val categories: List<CategoryTotal>)
@Serializable data class CategoryTotal(val category: Category, val total: Money)
@Serializable data class InsightsDto(val months: List<MonthSpending>)
@Serializable data class BudgetDto(val category: Category, val limit: Money, val spent: Money)
@Serializable data class BudgetsDto(val budgets: List<BudgetDto>, val daysLeft: Int, val suggestions: List<CategoryTotal>)
@Serializable data class SetBudgetRequest(val limit: Money)
@Serializable data class GoalDto(
    val id: String, val name: String, val photo: GoalPhoto, val saved: Money, val target: Money, val months: Int,
    val monthly: Money, val autoSave: Boolean, val expected: LocalDate?,
    /** The day of the month the saving runs, while it is on. */
    val saveDay: Int? = null,
)
@Serializable data class GoalDetailDto(val goal: GoalDto, val history: List<TransactionDto>)
@Serializable data class SaveGoalRequest(val name: String, val photo: GoalPhoto, val target: Money, val months: Int)
@Serializable data class AutoSaveRequest(val on: Boolean)
@Serializable data class GoalMoveRequest(val amount: Money, val idempotencyKey: String, val approval: Approval)

// ---- Between people ----
@Serializable data class MemberDto(val person: PersonDto, val role: FamilyRole, val isMe: Boolean)
@Serializable data class FamilySummary(val account: AccountDto, val members: List<MemberDto>, val myRole: FamilyRole)
@Serializable data class FamilyDto(val summary: FamilySummary?, val recent: List<TransactionDto>)
@Serializable data class NewFamilyRequest(val name: String)
@Serializable data class AddMemberRequest(val kanzId: String, val role: FamilyRole)
@Serializable data class SplitRequest(val title: String, val total: Money, val people: List<String>, val message: String?, val idempotencyKey: String)
@Serializable data class MoneyRequestDto(val id: String, val title: String, val amount: Money, val message: String?, val person: PersonDto, val incoming: Boolean, val status: RequestStatus, val at: Instant)
@Serializable data class PayRequestRequest(val accountId: String, val idempotencyKey: String, val approval: Approval)
@Serializable data class RateDto(val currency: String, val country: String, val rateMicros: Long, val decimals: Int)
@Serializable data class RatesDto(val rates: List<RateDto>, val at: Instant?, val usable: Boolean)
@Serializable data class AbroadRecipientDto(val id: String, val name: String, val country: String, val currency: String, val last4: String)
@Serializable data class NewAbroadRecipientRequest(val name: String, val country: String)
@Serializable data class AbroadRequest(val recipientId: String, val amount: Money, val rateMicros: Long, val accountId: String, val note: String?, val idempotencyKey: String, val approval: Approval)

// ---- Alerts ----
/** The app builds the text from [kind] and [args], so it follows the language of the app. */
@Serializable data class NoticeDto(val id: String, val kind: NoticeKind, val args: Map<String, String>, val linkId: String?, val at: Instant, val read: Boolean)
@Serializable data class NoticesDto(val items: List<NoticeDto>)
