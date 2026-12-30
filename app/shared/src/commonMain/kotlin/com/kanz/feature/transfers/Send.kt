package com.kanz.feature.transfers

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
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
import com.kanz.feature.auth.FormTitle
import com.kanz.feature.common.*
import com.kanz.navigation.*
import com.kanz.platform.StatusBarIcons
import com.kanz.resources.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

// ---- 09 Send ----

data class SendState(val load: Load<List<ContactDto>> = Load(), val query: String = "") {
    private val all get() = load.value.orEmpty()
    /** The four most used. */
    val favourites get() = all.filter { it.timesSent > 0 }.sortedByDescending { it.timesSent }.take(4)
    val recent get() = all.filter { it.lastSentAt != null }.sortedByDescending { it.lastSentAt }
    val saved get() = all.filter { it.lastSentAt == null }
    val found get() = query.trim().let { q -> all.filter { it.person.name.contains(q, ignoreCase = true) || it.person.kanzId.contains(q, ignoreCase = true) } }
}
sealed interface SendEvent { data object Refresh : SendEvent; data class Query(val text: String) : SendEvent }

class SendViewModel(transfers: TransferRepository) : ViewModel() {
    private val contacts = Loader(transfers.contacts, viewModelScope); private val query = MutableStateFlow("")
    val state: StateFlow<SendState> = combine(contacts.state, query, ::SendState).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SendState())
    fun onEvent(event: SendEvent) { when (event) { SendEvent.Refresh -> contacts.refresh(); is SendEvent.Query -> query.value = event.text } }
}

@Composable
fun SendScreen(route: Route.Send, go: Navigator) {
    val vm = koinViewModel<SendViewModel>(); val state by vm.state.collectAsStateWithLifecycle()
    StatusBarIcons(light = false); RefreshOnResume { vm.onEvent(SendEvent.Refresh) }
    val open: (PersonDto) -> Unit = { go.to(Route.Amount(it.userId, it.kanzId, it.name, route.fromAccountId)) }
    Page(top = { TopBar(stringResource(Res.string.send_money), go::back) { RoundButton(KanzIcon.Scan, stringResource(Res.string.scan_code), { go.to(Route.Scan()) }) } }) {
        SearchField(state.query, { vm.onEvent(SendEvent.Query(it)) }, stringResource(Res.string.search_people), Modifier.padding(top = 20.dp))
        LoadContent(state.load, { vm.onEvent(SendEvent.Refresh) }) { all ->
            Column {
                if (state.query.isNotBlank()) {
                    if (state.found.isEmpty()) EmptyState(KanzIcon.Search, stringResource(Res.string.no_results, state.query.trim()), stringResource(Res.string.new_recipient_text), button = stringResource(Res.string.new_recipient)) { go.to(Route.NewRecipient(route.fromAccountId)) }
                    else Rows(Modifier.padding(top = 20.dp)) { state.found.forEach { PersonRow(it, open) } }
                    return@Column
                }
                if (state.favourites.isNotEmpty()) {
                    SectionHeader(stringResource(Res.string.favourites))
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
                        state.favourites.forEach { c -> Column(Modifier.weight(1f).press { open(c.person) }, Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                            Avatar(c.person.name, Tone.of(c.person.userId), Modifier.travels("person-${c.person.userId}"), 66.dp, 19); Text(firstName(c.person.name), style = Kanz.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        } }
                        repeat(4 - state.favourites.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 26.dp), Arrangement.spacedBy(10.dp)) {
                    BigTile(KanzIcon.Globe, Res.string.send_abroad, Res.string.send_abroad_text, KanzColors.Palm, Color.White, Modifier.weight(1f)) { go.to(Route.Abroad) }
                    BigTile(KanzIcon.People, Res.string.split_bill, Res.string.split_bill_text, KanzColors.Saffron, KanzColors.Deep, Modifier.weight(1f)) { go.to(Route.Split) }
                }
                if (all.isEmpty()) EmptyState(KanzIcon.Add, stringResource(Res.string.empty_people), stringResource(Res.string.empty_people_text), button = stringResource(Res.string.add_recipient)) { go.to(Route.NewRecipient(route.fromAccountId)) }
                else {
                    if (state.recent.isNotEmpty()) { SectionHeader(stringResource(Res.string.recent), top = 12.dp); Rows { state.recent.forEachIndexed { i, c -> PersonRow(c, open, Modifier.appear(i)) } } }
                    if (state.saved.isNotEmpty()) { SectionHeader(stringResource(Res.string.saved_people), top = 12.dp); Rows { state.saved.forEach { PersonRow(it, open) } } }
                    ListRow(stringResource(Res.string.new_recipient), stringResource(Res.string.kanz_id), Modifier.padding(top = 14.dp), { go.to(Route.NewRecipient(route.fromAccountId)) }, { ArchTile(KanzIcon.Add, Tone.Mist) }) { RowChevron() }
                }
            }
        }
    }
}
@Composable
private fun PersonRow(c: ContactDto, open: (PersonDto) -> Unit, modifier: Modifier = Modifier) = ListRow(c.person.name, c.lastSentAt?.let { dayLabel(it.localDate()) } ?: KanzMoney.ltr(c.person.kanzId), modifier, { open(c.person) }, { Avatar(c.person.name, Tone.of(c.person.userId)) }) { c.lastAmount?.let { AmountText(it) } }

@Composable
fun BigTile(icon: KanzIcon, title: StringResource, text: StringResource, back: Color, front: Color, modifier: Modifier = Modifier, onClick: () -> Unit) =
    Column(modifier.heightIn(min = 122.dp).press(onDark = front == Color.White, onClick = onClick).background(back, KanzShapes.Row).padding(16.dp), Arrangement.SpaceBetween) {
        KanzIcon(icon, size = 24.dp, tint = front); Spacer(Modifier.height(16.dp)); Column(verticalArrangement = Arrangement.spacedBy(3.dp)) { Text(stringResource(title), color = front, style = Kanz.type.bodyStrong); Text(stringResource(text), color = front, style = Kanz.type.small) }
    }

// ---- New recipient (not in the handoff) ----

data class NewRecipientState(val kanzId: String = "", val person: PersonDto? = null, val busy: Boolean = false, val problem: Problem? = null) { val valid get() = Rules.isKanzId(kanzId) }
sealed interface NewRecipientEvent { data class Id(val text: String) : NewRecipientEvent; data object Find : NewRecipientEvent; data object Add : NewRecipientEvent }
class NewRecipientViewModel(private val transfers: TransferRepository) : ViewModel() {
    private val _state = MutableStateFlow(NewRecipientState()); val state = _state.asStateFlow()
    private val added = Channel<PersonDto>(Channel.BUFFERED); val effects = added.receiveAsFlow()
    fun onEvent(event: NewRecipientEvent) { val s = _state.value; when (event) {
        is NewRecipientEvent.Id -> _state.value = NewRecipientState(event.text.uppercase().filter { it.isLetterOrDigit() }.take(10))
        NewRecipientEvent.Find -> if (s.valid && !s.busy) viewModelScope.launch { _state.update { it.copy(busy = true, problem = null) }; val r = transfers.find(s.kanzId); _state.update { it.copy(busy = false, person = r.valueOrNull, problem = r.problemOrNull) } }
        NewRecipientEvent.Add -> if (s.person != null && !s.busy) viewModelScope.launch { _state.update { it.copy(busy = true) }; val r = transfers.addContact(s.kanzId); _state.update { it.copy(busy = false, problem = r.problemOrNull) }; r.onOk { added.send(it.person) } }
    } }
}
@Composable
fun NewRecipientScreen(route: Route.NewRecipient, go: Navigator) {
    val vm = koinViewModel<NewRecipientViewModel>(); val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.effects.collect { go.replace(Route.Amount(it.userId, it.kanzId, it.name, route.fromAccountId)) } }
    Page(top = { TopBar(stringResource(Res.string.new_recipient), go::back) }, bottom = {
        ErrorPanel(problemText(state.problem))
        if (state.person == null) { KanzButton(stringResource(Res.string.find), { vm.onEvent(NewRecipientEvent.Find) }, look = ButtonLook.Ink, enabled = state.valid, loading = state.busy); KanzButton(stringResource(Res.string.scan_code), { go.replace(Route.Scan()) }, look = ButtonLook.Mist, icon = KanzIcon.Scan) }
        else KanzButton(stringResource(Res.string.add_recipient), { vm.onEvent(NewRecipientEvent.Add) }, loading = state.busy)
    }) {
        FormTitle(stringResource(Res.string.new_recipient_title), stringResource(Res.string.new_recipient_text))
        KanzField(stringResource(Res.string.kanz_id), state.kanzId, { vm.onEvent(NewRecipientEvent.Id(it)) }, error = stringResource(Res.string.error_kanz_id).takeIf { !state.valid }, capitalization = KeyboardCapitalization.Characters, ime = ImeAction.Done, onDone = { vm.onEvent(NewRecipientEvent.Find) }, ltr = true, placeholder = "KZ")
        state.person?.let { p -> Box(Modifier.fillMaxWidth().padding(top = 20.dp).appear(0).background(KanzColors.Mist, KanzShapes.Row).padding(14.dp)) { ListRow(p.name, KanzMoney.ltr(p.kanzId), leading = { Avatar(p.name, Tone.of(p.userId)) }) } }
    }
}

// ---- 10 Amount ----

data class AmountState(val text: String = "", val quick: List<Money> = emptyList(), val available: Money? = null) {
    val amount get() = AmountInput.money(text)
    val tooMuch get() = available != null && amount > available
}
sealed interface AmountEvent { data class Key(val key: Char) : AmountEvent; data object Delete : AmountEvent; data class Quick(val amount: Money) : AmountEvent }
class AmountViewModel(userId: String, accountId: String?, accounts: AccountRepository, transfers: TransferRepository) : ViewModel() {
    private val text = MutableStateFlow(""); private val quick = MutableStateFlow<List<Money>>(emptyList())
    val state: StateFlow<AmountState> = combine(text, quick, accounts.home.snapshot) { t, q, h -> AmountState(t, q, h?.value?.account(accountId)?.balance) }.stateIn(viewModelScope, SharingStarted.Eagerly, AmountState())
    init { viewModelScope.launch { accounts.home.refresh() }; viewModelScope.launch { transfers.quickAmounts(userId).onOk { quick.value = it } } }
    fun onEvent(event: AmountEvent) { when (event) { is AmountEvent.Key -> text.update { AmountInput.add(it, event.key) }; AmountEvent.Delete -> text.update(AmountInput::remove); is AmountEvent.Quick -> text.value = AmountInput.of(event.amount) } }
}
/** The chosen account when it is still there, otherwise the main one. */
fun HomeDto.account(id: String?) = family?.account?.takeIf { it.id == id } ?: main

@Composable
fun AmountScreen(route: Route.Amount, go: Navigator) {
    val vm = koinViewModel<AmountViewModel> { parametersOf(route.userId, route.fromAccountId) }; val state by vm.state.collectAsStateWithLifecycle()
    val shake = rememberShake(); LaunchedEffect(state.tooMuch) { if (state.tooMuch) shake.shake() }
    StatusBarIcons(light = false)
    Page(top = { TopBar(stringResource(Res.string.send_to, firstName(route.name)), go::back) }, bottom = {
        Keypad({ vm.onEvent(AmountEvent.Key(it)) }, { vm.onEvent(AmountEvent.Delete) }, point = true)
        KanzButton(stringResource(Res.string.continue_), { go.to(Route.Review(route.userId, route.kanzId, route.name, state.amount.halalas, route.fromAccountId)) }, Modifier.padding(top = 4.dp), enabled = state.amount.isPositive && !state.tooMuch)
    }) {
        Column(Modifier.fillMaxWidth().padding(top = 34.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Avatar(route.name, Tone.of(route.userId), Modifier.travels("person-${route.userId}"), 72.dp, 22)
            Text(route.name, Modifier.padding(top = 14.dp), style = Kanz.type.bodyStrong, textAlign = TextAlign.Center)
            Text(stringResource(Res.string.in_kanz) + " " + KanzMoney.ltr(route.kanzId), Modifier.padding(top = 3.dp), KanzColors.Subtle, style = Kanz.type.caption)
            TypedAmount(state.text, Modifier.padding(top = 30.dp).shake(shake))
            state.available?.let { Text(if (state.tooMuch) stringResource(Res.string.err_funds, KanzMoney.format(it)) else stringResource(Res.string.available, money(it)), Modifier.padding(top = 2.dp), if (state.tooMuch) KanzColors.Pomegranate else KanzColors.Subtle, style = Kanz.type.caption) }
            Row(Modifier.padding(top = 24.dp), Arrangement.spacedBy(8.dp)) { state.quick.forEach { Chip(KanzMoney.short(it), state.amount == it, { vm.onEvent(AmountEvent.Quick(it)) }) } }
        }
    }
}

// ---- 11 Review ----

data class ReviewState(val me: UserDto? = null, val from: AccountDto? = null, val note: String = "", val busy: Boolean = false, val problem: Problem? = null, val offline: Boolean = false)
sealed interface ReviewEvent { data class Note(val text: String) : ReviewEvent; data class Confirm(val approval: Approval) : ReviewEvent }
class ReviewViewModel(private val route: Route.Review, accounts: AccountRepository, session: SessionRepository, private val transfers: TransferRepository) : ViewModel() {
    private val form = MutableStateFlow(ReviewState())
    val state: StateFlow<ReviewState> = combine(form, accounts.home.snapshot, session.state, accounts.connection) { f, h, s, c -> f.copy(me = s.userOrNull, from = h?.value?.account(route.fromAccountId), offline = c?.isConnection == true) }.stateIn(viewModelScope, SharingStarted.Eagerly, ReviewState())
    private val done = Channel<PaymentResult>(Channel.BUFFERED); val effects = done.receiveAsFlow()
    private val key = PaymentKey()
    fun onEvent(event: ReviewEvent) { when (event) {
        is ReviewEvent.Note -> form.update { it.copy(note = event.text) }
        is ReviewEvent.Confirm -> { val s = state.value; val from = s.from ?: return; if (form.value.busy) return
            form.update { it.copy(busy = true, problem = null) }; val note = s.note.trim().ifEmpty { null }
            viewModelScope.launch { val r = transfers.send(TransferRequest(from.id, route.userId, Money(route.halalas), note, key.of(from.id, route.userId, route.halalas, note), event.approval)); form.update { it.copy(busy = false, problem = r.problemOrNull) }; r.onOk { key.finished(); done.send(it) } }
        }
    } }
}

@Composable
fun ReviewScreen(route: Route.Review, go: Navigator) {
    val vm = koinViewModel<ReviewViewModel> { parametersOf(route) }; val state by vm.state.collectAsStateWithLifecycle(); val first = firstName(route.name)
    LaunchedEffect(Unit) { vm.effects.collect { go.finish(it.toReceipt()) } }
    StatusBarIcons(light = false)
    Page(top = { TopBar(stringResource(Res.string.review_title), go::back) }, bottom = {
        ErrorPanel(problemText(state.problem, payment = true))
        ApproveButton({ vm.onEvent(ReviewEvent.Confirm(it)) }, enabled = state.from != null, busy = state.busy, offline = state.offline)
    }) {
        Column(Modifier.fillMaxWidth().padding(top = 30.dp).background(KanzColors.Mist, KanzShapes.NavBar).padding(horizontal = 20.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Avatar(state.me?.name.orEmpty(), Tone.Saffron, size = 62.dp, fontSize = 19); KanzIcon(KanzIcon.Chevron, size = 26.dp, tint = KanzColors.Pomegranate); Avatar(route.name, Tone.of(route.userId), size = 62.dp, fontSize = 19)
            }
            Text(stringResource(Res.string.sending_to, first), Modifier.padding(top = 20.dp), KanzColors.Subtle, style = Kanz.type.label)
            Text(KanzMoney.format(Money(route.halalas)), style = Kanz.type.amountLarge.copy(fontSize = 40.sp, lineHeight = 56.sp), maxLines = 1)
        }
        Column(Modifier.padding(top = 28.dp), Arrangement.spacedBy(18.dp)) {
            FactRow(stringResource(Res.string.to), route.name)
            FactRow(stringResource(Res.string.bank), stringResource(Res.string.in_kanz) + " " + KanzMoney.ltr("•• ${route.kanzId.takeLast(4)}"))
            state.from?.let { FactRow(stringResource(Res.string.from), accountName(it) + (it.last4?.let { l -> " " + KanzMoney.ltr("•• $l") } ?: "")) }
            FactRow(stringResource(Res.string.arrives), stringResource(Res.string.in_seconds)); FactRow(stringResource(Res.string.fee), stringResource(Res.string.free))
        }
        KanzField(stringResource(Res.string.note_for, first), state.note, { vm.onEvent(ReviewEvent.Note(it)) }, Modifier.padding(top = 26.dp), placeholder = stringResource(Res.string.optional), max = Rules.NOTE_MAX, ime = ImeAction.Done, capitalization = KeyboardCapitalization.Sentences)
        NoticePanel(stringResource(Res.string.instant_warning), Modifier.padding(top = 20.dp))
    }
}
