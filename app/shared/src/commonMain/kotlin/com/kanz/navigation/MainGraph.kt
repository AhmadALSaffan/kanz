package com.kanz.navigation

import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import com.kanz.AppEvent
import com.kanz.AppState
import com.kanz.designsystem.*
import com.kanz.domain.userOrNull
import com.kanz.feature.abroad.*
import com.kanz.feature.bills.*
import com.kanz.feature.cards.*
import com.kanz.feature.family.*
import com.kanz.feature.government.*
import com.kanz.feature.home.*
import com.kanz.feature.notices.*
import com.kanz.feature.planning.*
import com.kanz.feature.profile.*
import com.kanz.feature.scan.ScanScreen
import com.kanz.feature.transfers.*

/** Everything after signing in. The five tabs are one destination; the rest opens on top of them. */
@Composable
fun MainGraph(state: AppState, on: (AppEvent) -> Unit) {
    val nav = rememberNavController(); var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    val go = remember(nav) { NavNavigator(nav) { tab = it } }
    CompositionLocalProvider(LocalRequester provides state.session.userOrNull?.name.orEmpty()) {
        KanzNavHost(nav, Route.Main) {
            screen<Route.Main> { Tabs(tab, { tab = it }, go, on) }
            screen<Route.AddMoney> { AddMoneyScreen(it, go) }
            screen<Route.Activity> { ActivityScreen(it, go) }
            screen<Route.Transaction> { TransactionScreen(it, go) }
            screen<Route.Send> { SendScreen(it, go) }
            screen<Route.NewRecipient> { NewRecipientScreen(it, go) }
            screen<Route.Amount> { AmountScreen(it, go) }
            screen<Route.Review> { ReviewScreen(it, go) }
            screen<Route.Receipt> { ReceiptScreen(it, go) }
            screen<Route.Done> { DoneScreen(it, go) }
            screen<Route.Split> { SplitScreen(go) }
            screen<Route.Requests> { RequestsScreen(go) }
            screen<Route.Scan> { ScanScreen(it, go) }
            screen<Route.Abroad> { AbroadScreen(go) }
            screen<Route.NewAbroadRecipient> { NewAbroadScreen(go) }
            screen<Route.AbroadReview> { AbroadReviewScreen(it, go) }
            screen<Route.Family> { FamilyScreen(go) }
            screen<Route.FamilySettings> { FamilySettingsScreen(go) }
            screen<Route.CardLimits> { LimitsScreen(it, go) }
            screen<Route.NewCard> { NewCardScreen(go) }
            screen<Route.CardPurchase> { PurchaseScreen(it, go) }
            screen<Route.Bills> { BillsScreen(it, go) }
            screen<Route.Biller> { BillerScreen(it, go) }
            screen<Route.NewBiller> { NewBillerScreen(it, go) }
            screen<Route.TopUp> { TopUpScreen(go) }
            screen<Route.Government> { GovernmentScreen(go) }
            screen<Route.Renewal> { RenewalScreen(it, go) }
            screen<Route.NewDocument> { NewDocumentScreen(it, go) }
            screen<Route.Fines> { FinesScreen(go) }
            screen<Route.NewFine> { NewFineScreen(go) }
            screen<Route.Budgets> { BudgetsScreen(go) }
            screen<Route.EditBudget> { EditBudgetScreen(it, go) }
            screen<Route.Goals> { GoalsScreen(go) }
            screen<Route.Goal> { GoalScreen(it, go) }
            screen<Route.EditGoal> { EditGoalScreen(it, go) }
            screen<Route.MoveGoal> { MoveGoalScreen(it, go) }
            screen<Route.Notifications> { NoticesScreen(go) }
            screen<Route.NotificationSettings> { NoticeSettingsScreen(go) }
            screen<Route.Help> { HelpScreen(go) }
            screen<Route.PersonalDetails> { DetailsScreen(go) }
            screen<Route.Security> { SecurityScreen(go) }
            screen<Route.ChangePin> { ChangePinScreen(go) }
            screen<Route.ChangePassword> { PasswordScreen(go) }
        }
    }
}

/** Tabs crossfade, and each keeps its scroll position. */
@Composable
private fun Tabs(tab: Tab, onTab: (Tab) -> Unit, go: Navigator, on: (AppEvent) -> Unit) = Box(Modifier.fillMaxSize()) {
    val saved = rememberSaveableStateHolder()
    BackToHome(tab != Tab.Home) { onTab(Tab.Home) }
    AnimatedContent(tab, Modifier.fillMaxSize(), transitionSpec = { fadeIn(tween(KanzMotion.Fast)) togetherWith fadeOut(tween(KanzMotion.Fast)) }) { t ->
        saved.SaveableStateProvider(t.name) { when (t) {
            Tab.Home -> HomeScreen(go, { on(AppEvent.ToggleAmounts) }, onTab)
            Tab.Cards -> CardsScreen(go)
            Tab.Payments -> PaymentsScreen(go)
            Tab.Insights -> InsightsScreen(go)
            Tab.Profile -> ProfileScreen(go) { on(AppEvent.Language(it)) }
        } }
    }
    BottomBar(tab, onTab, Modifier.align(Alignment.BottomCenter))
}
@Composable
private fun BackToHome(on: Boolean, onBack: () -> Unit) = NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), isBackEnabled = on, onBackCompleted = onBack)

private class NavNavigator(private val nav: NavHostController, private val select: (Tab) -> Unit) : Navigator {
    /** A second tap while the first screen is still leaving would open or close two screens. */
    private val ready get() = nav.currentBackStackEntry?.lifecycle?.currentState?.isAtLeast(Lifecycle.State.STARTED) != false
    override fun to(route: Route) { if (ready) nav.navigate(route) { launchSingleTop = true } }
    override fun back() { if (nav.previousBackStackEntry != null) nav.popBackStack() }
    override fun home(tab: Tab?) { tab?.let(select); nav.popBackStack(Route.Main, false) }
    override fun finish(route: Route) = nav.navigate(route) { popUpTo(Route.Main) }
    override fun replace(route: Route) { val current = nav.currentBackStackEntry?.destination?.id ?: return; nav.navigate(route) { popUpTo(current) { inclusive = true } } }
}
