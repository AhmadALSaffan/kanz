package com.kanz.feature.notices

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kanz.core.*
import com.kanz.designsystem.*
import com.kanz.domain.*
import com.kanz.feature.common.*
import com.kanz.navigation.*
import com.kanz.platform.PhoneReminders
import com.kanz.platform.StatusBarIcons
import com.kanz.resources.*
import kotlin.math.abs
import kotlin.time.Instant
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.datetime.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

// ---- 34 Notifications ----

/** [fresh] stays the same while the screen is open, so rows do not jump from "New" to "Earlier" when they are read. */
data class NoticesState(val load: Load<List<NoticeDto>> = Load(), val fresh: Set<String> = emptySet(), val seen: Boolean = false) {
    val new get() = load.value.orEmpty().filter { it.id in fresh || !it.read && !seen }; val earlier get() = load.value.orEmpty() - new.toSet()
}
sealed interface NoticesEvent { data object Refresh : NoticesEvent; data class Dismiss(val id: String) : NoticesEvent; data class Open(val notice: NoticeDto) : NoticesEvent }
class NoticesViewModel(private val notices: NoticeRepository, private val accounts: AccountRepository) : ViewModel() {
    private val all = Loader(notices.notices, viewModelScope); private val form = MutableStateFlow(NoticesState())
    val state: StateFlow<NoticesState> = combine(form, all.state) { f, l -> f.copy(load = l) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NoticesState())
    private val routes = Channel<Route>(Channel.BUFFERED); val effects = routes.receiveAsFlow()
    init { viewModelScope.launch {
        notices.notices.refresh(); val unread = notices.notices.snapshot.filterNotNull().first().value.filter { !it.read }.map { it.id }.toSet()
        form.update { it.copy(fresh = unread) }; if (unread.isEmpty()) return@launch
        delay(1_200); notices.markRead(null); form.update { it.copy(seen = true) }
    } }
    fun onEvent(event: NoticesEvent) { when (event) {
        NoticesEvent.Refresh -> all.refresh()
        is NoticesEvent.Dismiss -> viewModelScope.launch { notices.delete(event.id) }
        is NoticesEvent.Open -> viewModelScope.launch { route(event.notice)?.let { routes.send(it) } }
    } }
    private suspend fun route(n: NoticeDto): Route? = when (n.kind) {
        NoticeKind.BILL_DUE, NoticeKind.BILL_FAILED -> n.linkId?.let(Route::Biller) ?: Route.Bills()
        NoticeKind.BILL_PAID, NoticeKind.MONEY_IN, NoticeKind.REQUEST_PAID, NoticeKind.TOP_UP_DONE -> n.linkId?.let { accounts.transaction(it).valueOrNull?.toRoute() } ?: Route.Activity()
        NoticeKind.BUDGET_OVER -> Route.Budgets
        NoticeKind.GOAL_PROGRESS, NoticeKind.GOAL_REACHED, NoticeKind.SAVING_FAILED -> n.linkId?.let { Route.Goal(it) } ?: Route.Goals
        NoticeKind.DOCUMENT_EXPIRING -> n.linkId?.let(Route::Renewal) ?: Route.Government
        NoticeKind.NEW_SIGN_IN, NoticeKind.PASSWORD_CHANGED -> Route.Security
        NoticeKind.REQUEST_IN -> Route.Requests; NoticeKind.CARD_READY -> n.linkId?.let(Route::CardLimits); NoticeKind.FAMILY_ADDED -> Route.Family; NoticeKind.TOP_UP_FAILED -> Route.TopUp
    }
}

@Composable
fun NoticesScreen(go: Navigator) {
    val vm = koinViewModel<NoticesViewModel>(); val state by vm.state.collectAsStateWithLifecycle(); val on = vm::onEvent; StatusBarIcons(light = false); LaunchedEffect(Unit) { vm.effects.collect { go.to(it) } }
    Column(Modifier.fillMaxSize().background(Color.White).topInset()) {
        Box(Modifier.padding(horizontal = 20.dp)) { TopBar(stringResource(Res.string.notifications), go::back) { RoundButton(KanzIcon.Settings, stringResource(Res.string.notification_settings), { go.to(Route.NotificationSettings) }) } }
        LoadContent(state.load, { on(NoticesEvent.Refresh) }, Modifier.padding(horizontal = 20.dp)) { all ->
            if (all.isEmpty()) EmptyState(KanzIcon.Bell, stringResource(Res.string.empty_notifications), stringResource(Res.string.empty_notifications_text))
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp + bottomInset())) {
                if (state.new.isNotEmpty()) { item("new") { SectionHeader(stringResource(Res.string.new_ones)) }; items(state.new, { it.id }) { n -> NoticeRow(n, !state.seen, Modifier.animateItem().padding(bottom = 8.dp), { on(NoticesEvent.Open(n)) }) { on(NoticesEvent.Dismiss(n.id)) } } }
                if (state.earlier.isNotEmpty()) { item("earlier") { SectionHeader(stringResource(Res.string.earlier)) }; items(state.earlier, { it.id }) { n -> NoticeRow(n, false, Modifier.animateItem().padding(bottom = 2.dp), { on(NoticesEvent.Open(n)) }) { on(NoticesEvent.Dismiss(n.id)) } } }
            }
        }
    }
}

/** Swiping past 40% of the width dismisses the row; less springs back. */
@Composable
private fun NoticeRow(n: NoticeDto, unread: Boolean, modifier: Modifier, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val x = remember { Animatable(0f) }; val scope = rememberCoroutineScope(); val back by animateColorAsState(if (unread) KanzColors.Mist else Color.White, tween(KanzMotion.Slow)); val (title, text) = noticeText(n); val delete = stringResource(Res.string.delete)
    var width by remember { mutableIntStateOf(1) }
    Row(
        modifier.fillMaxWidth().onSizeChanged { width = it.width }.draggable(rememberDraggableState { d -> scope.launch { x.snapTo(x.value + d) } }, Orientation.Horizontal, onDragStopped = { v ->
            if (abs(x.value) > width * 0.4f || abs(v) > 2_500f) { x.animateTo(if (x.value > 0) width.toFloat() else -width.toFloat(), tween(KanzMotion.Fast)); onDismiss() } else x.animateTo(0f, KanzMotion.settle())
        }).graphicsLayer { translationX = x.value; alpha = 1f - abs(x.value) / width * 0.7f }.press(onClick = onOpen).background(back, KanzShapes.BankCard).padding(16.dp).semantics(mergeDescendants = true) { customActions = listOf(CustomAccessibilityAction(delete) { onDismiss(); true }) },
        Arrangement.spacedBy(14.dp),
    ) {
        val name = n.args["name"].orEmpty()
        when (n.kind) {
            NoticeKind.MONEY_IN, NoticeKind.REQUEST_IN, NoticeKind.REQUEST_PAID, NoticeKind.FAMILY_ADDED -> Avatar(name, Tone.of(name), size = 46.dp)
            NoticeKind.BILL_DUE, NoticeKind.BILL_PAID, NoticeKind.BILL_FAILED -> { val k = BillerKind.entries.find { it.name == n.args["kind"] } ?: BillerKind.OTHER; ArchTile(k.icon, k.tone, size = 46.dp) }
            NoticeKind.TOP_UP_DONE, NoticeKind.TOP_UP_FAILED -> ArchTile(KanzIcon.Phone, Tone.Saffron, size = 46.dp)
            NoticeKind.BUDGET_OVER -> ArchTile(Category.entries.find { it.name == n.args["category"] }?.icon ?: KanzIcon.Insights, Tone.Peach, size = 46.dp)
            NoticeKind.GOAL_PROGRESS, NoticeKind.GOAL_REACHED, NoticeKind.SAVING_FAILED -> ArchTile(KanzIcon.Lock, Tone.Saffron, size = 46.dp)
            NoticeKind.DOCUMENT_EXPIRING -> ArchTile(DocumentKind.entries.find { it.name == n.args["kind"] }?.icon ?: KanzIcon.Passport, Tone.Peach, size = 46.dp)
            NoticeKind.NEW_SIGN_IN, NoticeKind.PASSWORD_CHANGED -> ArchTile(KanzIcon.Shield, Tone.Mint, size = 46.dp); NoticeKind.CARD_READY -> ArchTile(KanzIcon.Card, Tone.Mint, size = 46.dp)
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) { Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Text(title, Modifier.weight(1f).alignByBaseline(), style = Kanz.type.bodyStrong); Text(age(n.at), Modifier.alignByBaseline(), KanzColors.Subtle, style = Kanz.type.small) }; Text(text, color = KanzColors.Subtle, style = Kanz.type.caption.copy(lineHeight = 20.sp)) }
    }
}
/** The time today, the weekday this week, otherwise the date. */
@Composable
private fun age(at: Instant): String { val day = at.localDate(); val ago = day.daysUntil(today()); return if (ago <= 0) clockTime(at) else if (ago < 7) stringArrayResource(Res.array.days_short).getOrElse(day.dayOfWeek.ordinal) { "" } else shortDate(day) }

@Composable
private fun noticeText(n: NoticeDto): Pair<String, String> {
    val a = n.args; val name = a["name"].orEmpty(); fun sum(key: String, decimals: Boolean = true) = KanzMoney.format(Money(a[key]?.toLongOrNull() ?: 0), decimals)
    val date = a["date"]?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val whenDue = date?.let { if (duePhase(it, n.at.localDate()) == DuePhase.Tomorrow && it > today()) stringResource(Res.string.tomorrow) else if (it == today()) stringResource(Res.string.today) else shortDate(it) }.orEmpty()
    return when (n.kind) {
        NoticeKind.BILL_DUE -> stringResource(Res.string.notice_bill_due, name, whenDue) to stringResource(if (a["auto"] == "true") Res.string.notice_bill_due_auto else Res.string.notice_bill_due_text, sum("amount"))
        NoticeKind.BILL_PAID -> stringResource(Res.string.notice_bill_paid, name) to stringResource(Res.string.notice_bill_paid_text, sum("amount"))
        NoticeKind.BILL_FAILED -> stringResource(Res.string.notice_bill_failed, name) to stringResource(Res.string.notice_bill_failed_text, sum("amount"))
        NoticeKind.TOP_UP_DONE -> stringResource(Res.string.notice_top_up, name) to stringResource(Res.string.notice_top_up_text, sum("amount"))
        NoticeKind.TOP_UP_FAILED -> stringResource(Res.string.notice_top_up_failed, name) to stringResource(Res.string.notice_not_enough)
        NoticeKind.BUDGET_OVER -> stringResource(Res.string.notice_budget, Category.entries.find { it.name == a["category"] }?.let { stringResource(it.text) }.orEmpty()) to stringResource(Res.string.notice_budget_text, sum("spent", false), sum("limit", false))
        NoticeKind.MONEY_IN -> stringResource(Res.string.notice_money, firstName(name)) to stringResource(Res.string.notice_money_text, sum("amount"))
        NoticeKind.GOAL_PROGRESS -> stringResource(Res.string.notice_goal, name, a["percent"].orEmpty()) to stringResource(Res.string.notice_goal_text, sum("left", false))
        NoticeKind.GOAL_REACHED -> stringResource(Res.string.notice_goal_reached, name) to stringResource(Res.string.goal_reached)
        NoticeKind.SAVING_FAILED -> stringResource(Res.string.notice_saving_failed, name) to stringResource(Res.string.notice_not_enough)
        NoticeKind.DOCUMENT_EXPIRING -> stringResource(Res.string.notice_document, DocumentKind.entries.find { it.name == a["kind"] }?.let { stringResource(it.text) }.orEmpty()) to stringResource(Res.string.notice_document_text, a["person"].orEmpty(), date?.let { longDate(it) }.orEmpty())
        NoticeKind.NEW_SIGN_IN -> stringResource(Res.string.notice_sign_in) to stringResource(Res.string.notice_sign_in_text, a["device"].orEmpty())
        NoticeKind.REQUEST_IN -> stringResource(Res.string.notice_request, firstName(name)) to stringResource(Res.string.notice_request_text, sum("amount"), a["title"].orEmpty())
        NoticeKind.REQUEST_PAID -> stringResource(Res.string.notice_request_paid, firstName(name)) to stringResource(Res.string.notice_request_text, sum("amount"), a["title"].orEmpty())
        NoticeKind.CARD_READY -> stringResource(Res.string.notice_card, name.ifEmpty { stringResource(Res.string.your_card) }) to stringResource(Res.string.notice_card_text, a["last4"].orEmpty())
        NoticeKind.FAMILY_ADDED -> stringResource(Res.string.notice_family, firstName(name)) to stringResource(Res.string.notice_family_text)
        NoticeKind.PASSWORD_CHANGED -> stringResource(Res.string.notice_password) to stringResource(Res.string.notice_password_text)
    }
}

// ---- Settings (not in the handoff) ----

data class NoticeSettingsState(val muted: Set<NoticeGroup> = emptySet(), val reminders: Boolean = false, val problem: Problem? = null)
sealed interface NoticeSettingsEvent { data class Group(val group: NoticeGroup, val on: Boolean) : NoticeSettingsEvent; data class Reminders(val on: Boolean) : NoticeSettingsEvent }
class NoticeSettingsViewModel(private val session: SessionRepository, private val settings: SettingsRepository, private val phone: PhoneReminders) : ViewModel() {
    private val problem = MutableStateFlow<Problem?>(null)
    val state: StateFlow<NoticeSettingsState> = combine(session.state, settings.settings, problem) { s, p, x -> NoticeSettingsState(s.userOrNull?.mutedNotices.orEmpty(), p.reminders, x) }.stateIn(viewModelScope, SharingStarted.Eagerly, NoticeSettingsState())
    fun onEvent(event: NoticeSettingsEvent) { viewModelScope.launch { when (event) {
        is NoticeSettingsEvent.Group -> problem.value = session.updateUser(UpdateUserRequest(mutedNotices = if (event.on) state.value.muted - event.group else state.value.muted + event.group)).problemOrNull
        is NoticeSettingsEvent.Reminders -> { val allowed = event.on && (phone.allowed() || phone.ask()); settings.change { it.copy(reminders = allowed) } }
    } } }
}
@Composable
fun NoticeSettingsScreen(go: Navigator) {
    val vm = koinViewModel<NoticeSettingsViewModel>(); val state by vm.state.collectAsStateWithLifecycle(); StatusBarIcons(light = false)
    Page(top = { TopBar(stringResource(Res.string.notification_settings), go::back) }) {
        ErrorPanel(problemText(state.problem), Modifier.padding(top = 14.dp))
        Column(Modifier.fillMaxWidth().padding(top = 24.dp).background(KanzColors.Mist, KanzShapes.Card).padding(16.dp), Arrangement.spacedBy(14.dp)) {
            Group(state, NoticeGroup.MONEY, Res.string.notify_money, Res.string.notify_money_text, KanzIcon.Cash, vm::onEvent); Group(state, NoticeGroup.BILLS, Res.string.notify_bills, Res.string.notify_bills_text, KanzIcon.Bill, vm::onEvent); Group(state, NoticeGroup.PLANNING, Res.string.notify_planning, Res.string.notify_planning_text, KanzIcon.Insights, vm::onEvent)
            SwitchRow(stringResource(Res.string.notify_security), stringResource(Res.string.notify_security_text), true, { }, KanzIcon.Shield, Tone.White, enabled = false)
        }
        Column(Modifier.fillMaxWidth().padding(top = 12.dp).background(KanzColors.Mist, KanzShapes.Card).padding(16.dp)) { SwitchRow(stringResource(Res.string.phone_reminders), stringResource(Res.string.phone_reminders_text), state.reminders, { vm.onEvent(NoticeSettingsEvent.Reminders(it)) }, KanzIcon.Bell, Tone.White) }
    }
}
@Composable
private fun Group(state: NoticeSettingsState, group: NoticeGroup, title: StringResource, text: StringResource, icon: KanzIcon, on: (NoticeSettingsEvent) -> Unit) = SwitchRow(stringResource(title), stringResource(text), group !in state.muted, { on(NoticeSettingsEvent.Group(group, it)) }, icon, Tone.White)
