package com.kanz.navigation

import com.kanz.core.*
import com.kanz.data.KanzJson
import kotlinx.serialization.Serializable

@Serializable sealed interface Route {
    // Start
    @Serializable data object Welcome : Route
    @Serializable data object SignUp : Route
    @Serializable data object EmailCode : Route
    @Serializable data object SignIn : Route
    @Serializable data object ForgotPassword : Route
    @Serializable data object ResetPassword : Route
    // The five tabs live in one place, so each keeps its position
    @Serializable data object Main : Route
    // Money
    @Serializable data class AddMoney(val accountId: String? = null) : Route
    @Serializable data class Activity(val accountId: String? = null, val cardId: String? = null, val category: String? = null, val month: String? = null) : Route
    @Serializable data class Transaction(val json: String) : Route
    @Serializable data class Send(val fromAccountId: String? = null) : Route
    @Serializable data class NewRecipient(val fromAccountId: String? = null) : Route
    @Serializable data class Amount(val userId: String, val kanzId: String, val name: String, val fromAccountId: String? = null) : Route
    @Serializable data class Review(val userId: String, val kanzId: String, val name: String, val halalas: Long, val fromAccountId: String? = null) : Route
    @Serializable data class Receipt(val json: String) : Route
    @Serializable data class Done(val json: String, val moneyAdded: Boolean = false) : Route
    @Serializable data object Split : Route
    @Serializable data object Requests : Route
    @Serializable data class Scan(val myCode: Boolean = false) : Route
    @Serializable data object Abroad : Route
    @Serializable data object NewAbroadRecipient : Route
    @Serializable data class AbroadReview(val recipientId: String, val halalas: Long, val rateMicros: Long) : Route
    // Family
    @Serializable data object Family : Route
    @Serializable data object FamilySettings : Route
    // Cards
    @Serializable data class CardLimits(val id: String) : Route
    @Serializable data object NewCard : Route
    @Serializable data class CardPurchase(val id: String) : Route
    // Bills and government
    @Serializable data class Bills(val selected: List<String> = emptyList(), val fromAccountId: String? = null) : Route
    @Serializable data class Biller(val id: String) : Route
    @Serializable data class NewBiller(val kind: String? = null) : Route
    @Serializable data object TopUp : Route
    @Serializable data object Government : Route
    @Serializable data class Renewal(val id: String) : Route
    @Serializable data class NewDocument(val kind: String? = null) : Route
    @Serializable data object Fines : Route
    @Serializable data object NewFine : Route
    // Planning
    @Serializable data object Budgets : Route
    @Serializable data class EditBudget(val category: String? = null) : Route
    @Serializable data object Goals : Route
    @Serializable data class Goal(val id: String, val photo: String = "NONE") : Route
    @Serializable data class EditGoal(val id: String? = null) : Route
    @Serializable data class MoveGoal(val id: String, val deposit: Boolean) : Route
    // Alerts and settings
    @Serializable data object Notifications : Route
    @Serializable data object NotificationSettings : Route
    @Serializable data object Help : Route
    @Serializable data object PersonalDetails : Route
    @Serializable data object Security : Route
    @Serializable data object ChangePin : Route
    @Serializable data object ChangePassword : Route
}

fun PaymentResult.toReceipt() = Route.Receipt(KanzJson.encodeToString(this))
fun PaymentResult.toDone(moneyAdded: Boolean = false) = Route.Done(KanzJson.encodeToString(this), moneyAdded)
fun TransactionDto.toRoute() = Route.Transaction(KanzJson.encodeToString(this))
inline fun <reified T> fromRoute(json: String): T = KanzJson.decodeFromString(json)

/** What screens may do with navigation. */
interface Navigator {
    fun to(route: Route)
    fun back()
    /** Back to the tabs, for the end of a flow. Never to the review screen. */
    fun home(tab: com.kanz.designsystem.Tab? = null)
    /** Opens [route] on top of the tabs, dropping the flow that led here. */
    fun finish(route: Route)
    /** Takes the place of the current screen. */
    fun replace(route: Route)
}
