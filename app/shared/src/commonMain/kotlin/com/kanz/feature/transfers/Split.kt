package com.kanz.feature.transfers

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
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
import com.kanz.platform.Sharing
import com.kanz.platform.StatusBarIcons
import com.kanz.resources.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

// ---- 13 Split a bill ----

data class SplitState(val title: String = "", val total: Money = Money.ZERO, val chosen: Set<String> = emptySet(), val message: String = "", val load: Load<List<ContactDto>> = Load(), val busy: Boolean = false, val problem: Problem? = null) {
    /** The first share is the user's and takes the leftover halalas, so the sum is always the total. */
    val share get() = if (chosen.isEmpty()) Money.ZERO else total.split(chosen.size + 1).last()
    val canSend get() = title.isNotBlank() && chosen.isNotEmpty() && share.isPositive && !busy
}
sealed interface SplitEvent { data object Refresh : SplitEvent; data class Title(val text: String) : SplitEvent; data class Total(val amount: Money) : SplitEvent; data class Toggle(val userId: String) : SplitEvent; data class Message(val text: String) : SplitEvent; data object Send : SplitEvent }
class SplitViewModel(private val transfers: TransferRepository) : ViewModel() {
    private val contacts = Loader(transfers.contacts, viewModelScope); private val form = MutableStateFlow(SplitState()); private val key = PaymentKey()
    val state: StateFlow<SplitState> = combine(form, contacts.state) { f, c -> f.copy(load = c) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SplitState())
    private val sent = Channel<SplitState>(Channel.BUFFERED); val effects = sent.receiveAsFlow()
    fun onEvent(event: SplitEvent) { when (event) {
        SplitEvent.Refresh -> contacts.refresh()
        is SplitEvent.Title -> form.update { it.copy(title = event.text) }
        is SplitEvent.Total -> form.update { it.copy(total = event.amount) }
        is SplitEvent.Toggle -> form.update { it.copy(chosen = if (event.userId in it.chosen) it.chosen - event.userId else if (it.chosen.size < 20) it.chosen + event.userId else it.chosen) }
        is SplitEvent.Message -> form.update { it.copy(message = event.text) }
        SplitEvent.Send -> { val s = form.value; if (!s.canSend) return
            form.update { it.copy(busy = true, problem = null) }
            val people = s.chosen.toList(); val message = s.message.trim().ifEmpty { null }
            viewModelScope.launch { val r = transfers.split(SplitRequest(s.title.trim(), s.total, people, message, key.of(s.title.trim(), s.total, people, message))); form.update { it.copy(busy = false, problem = r.problemOrNull) }; r.onOk { key.finished(); sent.send(s) } }
        }
    } }
}

@Composable
fun SplitScreen(go: Navigator) {
    val vm = koinViewModel<SplitViewModel>(); val state by vm.state.collectAsStateWithLifecycle(); val on = vm::onEvent
    StatusBarIcons(light = false); RefreshOnResume { on(SplitEvent.Refresh) }
    LaunchedEffect(Unit) { vm.effects.collect { go.finish(Route.Requests) } }
    var typing by remember { mutableStateOf(false) }
    Page(top = { TopBar(stringResource(Res.string.split_bill), go::back) { RoundButton(KanzIcon.Clock, stringResource(Res.string.requests), { go.to(Route.Requests) }) } }, bottom = {
        ErrorPanel(problemText(state.problem)); KanzButton(stringResource(Res.string.send_requests), { on(SplitEvent.Send) }, enabled = state.canSend || state.busy, loading = state.busy)
    }) {
        Column(Modifier.fillMaxWidth().padding(top = 24.dp).press { typing = true }.background(KanzColors.Saffron, RoundedCornerShape(36.dp)).padding(start = 20.dp, end = 20.dp, top = 28.dp, bottom = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(state.title.ifBlank { stringResource(Res.string.split_total) }, color = KanzColors.Deep, style = Kanz.type.label, maxLines = 1, overflow = TextOverflow.Ellipsis)
            RollingAmount(state.total, Kanz.type.amountHome.copy(fontSize = 46.sp, lineHeight = 64.sp), color = KanzColors.Deep)
            Text(if (state.chosen.isEmpty()) stringResource(Res.string.split_only_you) else stringResource(Res.string.split_each, pluralStringResource(Res.plurals.friends, state.chosen.size, state.chosen.size), KanzMoney.format(state.share)), color = KanzColors.Deep, style = Kanz.type.label.copy(fontWeight = FontWeight.Medium), textAlign = TextAlign.Center)
        }
        KanzField(stringResource(Res.string.split_title_label), state.title, { on(SplitEvent.Title(it)) }, Modifier.padding(top = 20.dp), max = Rules.TITLE_MAX, capitalization = KeyboardCapitalization.Sentences)
        SectionHeader(stringResource(Res.string.who_was_there), top = 18.dp)
        LoadContent(state.load, { on(SplitEvent.Refresh) }) { people ->
            if (people.isEmpty()) EmptyState(KanzIcon.People, stringResource(Res.string.empty_people), stringResource(Res.string.empty_people_text), button = stringResource(Res.string.add_recipient)) { go.to(Route.NewRecipient()) }
            else Rows(gap = 8) { people.forEach { c -> SharePerson(c.person, c.person.userId in state.chosen, state.share) { on(SplitEvent.Toggle(c.person.userId)) } } }
        }
        KanzField(stringResource(Res.string.message), state.message, { on(SplitEvent.Message(it)) }, Modifier.padding(top = 22.dp), placeholder = stringResource(Res.string.optional), max = Rules.NOTE_MAX, capitalization = KeyboardCapitalization.Sentences)
    }
    if (typing) com.kanz.feature.home.AmountSheet(state.total, { typing = false }, stringResource(Res.string.split_total)) { on(SplitEvent.Total(it)); typing = false }
}

@Composable
private fun SharePerson(person: PersonDto, chosen: Boolean, share: Money, onClick: () -> Unit) {
    val back by animateColorAsState(if (chosen) KanzColors.Mist else Color.White, tween(KanzMotion.Base))
    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).press(role = Role.Checkbox, haptic = HapticFeedbackType.SegmentTick, onClick = onClick).background(back, KanzShapes.Row).padding(start = 12.dp, end = 14.dp).semantics(mergeDescendants = true) { selected = chosen }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
        Avatar(person.name, Tone.of(person.userId)); Text(person.name, Modifier.weight(1f), style = Kanz.type.bodyStrong, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (chosen) RollingAmount(share, Kanz.type.label, color = KanzColors.Subtle); ArchCheck(chosen)
    }
}

// ---- Requests (not in the handoff) ----

data class RequestsState(val load: Load<List<MoneyRequestDto>> = Load(), val home: HomeDto? = null, val busyId: String? = null, val problem: Problem? = null, val offline: Boolean = false)
sealed interface RequestsEvent { data object Refresh : RequestsEvent; data class Pay(val request: MoneyRequestDto, val approval: Approval) : RequestsEvent; data class Close(val request: MoneyRequestDto) : RequestsEvent }
class RequestsViewModel(private val transfers: TransferRepository, private val accounts: AccountRepository) : ViewModel() {
    private val requests = Loader(transfers.requests, viewModelScope); private val extra = MutableStateFlow(RequestsState()); private val key = PaymentKey()
    val state: StateFlow<RequestsState> = combine(extra, requests.state, accounts.home.snapshot, accounts.connection) { e, r, h, c -> e.copy(load = r, home = h?.value, offline = c?.isConnection == true) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RequestsState())
    private val paid = Channel<PaymentResult>(Channel.BUFFERED); val effects = paid.receiveAsFlow()
    fun onEvent(event: RequestsEvent) { when (event) {
        RequestsEvent.Refresh -> { requests.refresh(); viewModelScope.launch { accounts.home.refresh() } }
        is RequestsEvent.Pay -> { val main = state.value.home?.main ?: return; run(event.request.id) { transfers.payRequest(event.request.id, main.id, key.of(event.request.id, main.id), event.approval).also { r -> r.onOk { key.finished(); paid.send(it) } } } }
        is RequestsEvent.Close -> run(event.request.id) { transfers.closeRequest(event.request.id) }
    } }
    private fun run(id: String, work: suspend () -> Outcome<*>) { if (extra.value.busyId != null) return; extra.update { it.copy(busyId = id, problem = null) }; viewModelScope.launch { val r = work(); extra.update { it.copy(busyId = null, problem = r.problemOrNull) } } }
}

@Composable
fun RequestsScreen(go: Navigator) {
    val vm = koinViewModel<RequestsViewModel>(); val state by vm.state.collectAsStateWithLifecycle(); val approver = LocalApprover.current; val scope = rememberCoroutineScope(); val sharing = koinInject<Sharing>()
    StatusBarIcons(light = false); RefreshOnResume { vm.onEvent(RequestsEvent.Refresh) }
    LaunchedEffect(Unit) { vm.effects.collect { go.finish(it.toReceipt()) } }
    Page(top = { TopBar(stringResource(Res.string.requests), go::back) { RoundButton(KanzIcon.Add, stringResource(Res.string.new_request), { go.to(Route.Split) }) } }) {
        ErrorPanel(problemText(state.problem, payment = true), Modifier.padding(top = 14.dp))
        LoadContent(state.load, { vm.onEvent(RequestsEvent.Refresh) }) { all ->
            val incoming = all.filter { it.incoming }; val outgoing = all.filter { !it.incoming }
            Column {
                if (all.isEmpty()) EmptyState(KanzIcon.Request, stringResource(Res.string.empty_requests), stringResource(Res.string.empty_requests_text), button = stringResource(Res.string.split_bill)) { go.to(Route.Split) }
                if (incoming.isNotEmpty()) { SectionHeader(stringResource(Res.string.requests_in)); Rows(gap = 10) { incoming.forEachIndexed { i, r -> RequestCard(r, Modifier.appear(i)) {
                    KanzButton(stringResource(Res.string.pay), { scope.launch { approver.ask()?.let { a -> vm.onEvent(RequestsEvent.Pay(r, a)) } } }, Modifier.weight(1f), enabled = !state.offline && state.home != null, loading = state.busyId == r.id, height = 46.dp)
                    KanzButton(stringResource(Res.string.decline), { vm.onEvent(RequestsEvent.Close(r)) }, Modifier.weight(1f), ButtonLook.White, enabled = !state.offline, height = 46.dp)
                } } } }
                if (outgoing.isNotEmpty()) { SectionHeader(stringResource(Res.string.requests_out)); Rows(gap = 10) { outgoing.forEachIndexed { i, r ->
                    val text = stringResource(Res.string.split_share, LocalRequester.current, KanzMoney.format(r.amount), r.title)
                    RequestCard(r, Modifier.appear(i)) {
                        KanzButton(stringResource(Res.string.message), { sharing.text(text) }, Modifier.weight(1f), ButtonLook.White, KanzIcon.Share, height = 46.dp)
                        KanzButton(stringResource(Res.string.cancel_request), { vm.onEvent(RequestsEvent.Close(r)) }, Modifier.weight(1f), ButtonLook.White, enabled = !state.offline, loading = state.busyId == r.id, height = 46.dp)
                    }
                } } }
            }
        }
    }
}
/** The user's own name, for messages they send. */
val LocalRequester = compositionLocalOf { "" }

@Composable
private fun RequestCard(r: MoneyRequestDto, modifier: Modifier, actions: @Composable RowScope.() -> Unit) = Column(modifier.fillMaxWidth().background(KanzColors.Mist, KanzShapes.Card).padding(14.dp), Arrangement.spacedBy(14.dp)) {
    ListRow(r.title, stringResource(Res.string.list_two, r.person.name, if (r.status == RequestStatus.PENDING) dayLabel(r.at.localDate()) else stringResource(r.status.text)), leading = { if (r.status == RequestStatus.PAID) ArchTile(KanzIcon.Check, Tone.Mint) else Avatar(r.person.name, Tone.of(r.person.userId)) }) { AmountText(r.amount) }
    r.message?.let { Text(it, color = KanzColors.Subtle, style = Kanz.type.caption) }
    if (r.status == RequestStatus.PENDING) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), content = actions)
}
