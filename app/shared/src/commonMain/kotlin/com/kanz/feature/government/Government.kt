package com.kanz.feature.government

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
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
import com.kanz.feature.transfers.account
import com.kanz.navigation.*
import com.kanz.platform.StatusBarIcons
import com.kanz.resources.*
import kotlin.time.Clock
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.datetime.*
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

// ---- 23 Government ----

data class GovernmentState(val load: Load<GovernmentDto> = Load()) {
    val unpaid get() = load.value?.fines.orEmpty().filter { it.paidAt == null }
    val attention get() = needsAttention(load.value?.documents.orEmpty(), today())
    val later get() = load.value?.documents.orEmpty() - attention.toSet()
}
class GovernmentViewModel(bills: BillRepository) : ViewModel() {
    private val all = Loader(bills.government, viewModelScope)
    val state: StateFlow<GovernmentState> = all.state.map(::GovernmentState).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GovernmentState())
    fun refresh() = all.refresh()
}

@Composable
fun GovernmentScreen(go: Navigator) {
    val vm = koinViewModel<GovernmentViewModel>(); val state by vm.state.collectAsStateWithLifecycle()
    StatusBarIcons(light = false); RefreshOnResume(vm::refresh)
    Page(top = { TopBar(stringResource(Res.string.government_title), go::back) { RoundButton(KanzIcon.Add, stringResource(Res.string.add_document), { go.to(Route.NewDocument()) }) } }) {
        LoadContent(state.load, vm::refresh) { all -> Column {
            val count = state.unpaid.size
            Row(Modifier.fillMaxWidth().padding(top = 20.dp).press(onDark = true) { go.to(Route.Fines) }.clip(KanzShapes.Panel).kanzPalm().starPattern(220.dp, 220.dp, (-50).dp, 0.14f).padding(20.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                ArchTile(KanzIcon.Car, Tone.Saffron, size = 58.dp)
                Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) {
                    Text(if (count == 0) stringResource(Res.string.empty_fines) else pluralStringResource(Res.plurals.fines_count, count, count), color = Color.White, style = Kanz.type.section)
                    Text(if (count == 0) stringResource(Res.string.empty_fines_text) else stringResource(Res.string.to_pay, KanzMoney.format(Money(state.unpaid.sumOf { it.amount.halalas }))), color = KanzColors.Mint, style = Kanz.type.caption)
                }
                KanzIcon(KanzIcon.Chevron, size = 22.dp, tint = Color.White)
            }
            if (state.attention.isNotEmpty()) { SectionHeader(stringResource(Res.string.needs_attention), top = 16.dp); Rows { state.attention.forEachIndexed { i, d -> DocumentRow(d, Tone.Peach, Modifier.appear(i)) { go.to(Route.Renewal(d.id)) } } } }
            if (state.later.isNotEmpty()) { SectionHeader(stringResource(Res.string.your_reminders), top = 16.dp); Rows { state.later.forEach { d -> DocumentRow(d, Tone.Mint) { go.to(Route.Renewal(d.id)) } } } }
            if (all.documents.isEmpty()) EmptyState(KanzIcon.Passport, stringResource(Res.string.empty_reminders), stringResource(Res.string.empty_reminders_text), button = stringResource(Res.string.add_document)) { go.to(Route.NewDocument()) }
            SectionHeader(stringResource(Res.string.all_services), top = 16.dp)
            Rows(gap = 15) { DocumentKind.entries.forEach { k -> ListRow(stringResource(k.text), stringResource(k.about), onClick = { go.to(Route.NewDocument(k.name)) }, leading = { ArchTile(k.icon, Tone.Mint, size = 48.dp) }) { RowChevron() } } }
            CenterText(stringResource(Res.string.gov_concept), Kanz.type.small, Modifier.padding(top = 26.dp, bottom = 8.dp + bottomInset()))
        } }
    }
}
@Composable
private fun DocumentRow(d: DocumentDto, tone: Tone, modifier: Modifier = Modifier, onClick: () -> Unit) = ListRow(stringResource(d.kind.text), firstName(d.person) + " · " + expiryText(d.expiry), modifier, onClick, { ArchTile(d.kind.icon, tone, size = 48.dp) }) { AmountText(d.fee) }
@Composable
fun expiryText(date: LocalDate): String { val left = today().daysUntil(date); return if (left < 0) stringResource(Res.string.expired_on, shortDate(date)) else if (left <= 45) pluralStringResource(Res.plurals.expires_days, left, left) else stringResource(Res.string.expires_on, shortDate(date)) }

// ---- 24 Renewal ----

data class RenewalState(val documents: List<DocumentDto>? = null, val id: String, val long: Boolean = false, val delivery: Boolean = false, val sources: List<PaySource> = emptyList(), val sourceKey: String? = null, val busy: Boolean = false, val problem: Problem? = null, val offline: Boolean = false) {
    val document get() = documents?.find { it.id == id }
    /** The same kind of document for other people, to switch between them. */
    val people get() = document?.let { d -> documents.orEmpty().filter { it.kind == d.kind } }.orEmpty()
    val source get() = sources.chosen(sourceKey)
    val total get() = document?.let { d -> (d.longFee?.takeIf { long } ?: d.fee) + (d.deliveryFee?.takeIf { delivery } ?: Money.ZERO) } ?: Money.ZERO
}
sealed interface RenewalEvent { data class Person(val id: String) : RenewalEvent; data class LongTerm(val on: Boolean) : RenewalEvent; data class Delivery(val on: Boolean) : RenewalEvent; data class From(val source: PaySource) : RenewalEvent; data class Pay(val approval: Approval) : RenewalEvent; data object Delete : RenewalEvent }
sealed interface RenewalEffect { data class Paid(val result: PaymentResult) : RenewalEffect; data object Deleted : RenewalEffect }
class RenewalViewModel(id: String, private val bills: BillRepository, accounts: AccountRepository) : ViewModel() {
    private val form = MutableStateFlow(RenewalState(id = id)); private val key = PaymentKey(); private val _effects = Channel<RenewalEffect>(Channel.BUFFERED); val effects = _effects.receiveAsFlow()
    val state: StateFlow<RenewalState> = combine(form, bills.government.snapshot, accounts.home.snapshot, accounts.connection) { f, g, h, n -> f.copy(documents = g?.value?.documents, sources = paySources(h?.value, null), offline = n?.isConnection == true) }.stateIn(viewModelScope, SharingStarted.Eagerly, form.value)
    init { viewModelScope.launch { bills.government.refresh() }; viewModelScope.launch { accounts.home.refresh() } }
    fun onEvent(event: RenewalEvent) { when (event) {
        is RenewalEvent.Person -> form.update { it.copy(id = event.id, long = false, delivery = false, problem = null) }; is RenewalEvent.LongTerm -> form.update { it.copy(long = event.on) }; is RenewalEvent.Delivery -> form.update { it.copy(delivery = event.on) }; is RenewalEvent.From -> form.update { it.copy(sourceKey = event.source.key) }
        RenewalEvent.Delete -> work { bills.deleteDocument(form.value.id).also { it.onOk { _effects.send(RenewalEffect.Deleted) } } }
        is RenewalEvent.Pay -> { val s = state.value; val from = s.source ?: return; work { bills.renew(s.id, RenewRequest(s.long, s.delivery, from.account.id, key.of(s.id, s.long, s.delivery, from.key), event.approval)).also { r -> r.onOk { key.finished(); _effects.send(RenewalEffect.Paid(it)) } } } }
    } }
    private fun work(run: suspend () -> Outcome<*>) { if (form.value.busy) return; form.update { it.copy(busy = true, problem = null) }; viewModelScope.launch { val r = run(); form.update { it.copy(busy = false, problem = r.problemOrNull) } } }
}

@Composable
fun RenewalScreen(route: Route.Renewal, go: Navigator) {
    val vm = koinViewModel<RenewalViewModel> { parametersOf(route.id) }; val state by vm.state.collectAsStateWithLifecycle(); val on = vm::onEvent; var deleting by remember { mutableStateOf(false) }
    StatusBarIcons(light = false); LaunchedEffect(Unit) { vm.effects.collect { when (it) { is RenewalEffect.Paid -> go.finish(it.result.toDone()); RenewalEffect.Deleted -> go.back() } } }
    val d = state.document
    Page(top = { TopBar(d?.let { stringResource(it.kind.text) }.orEmpty(), go::back) { if (d != null) RoundButton(KanzIcon.Delete, stringResource(Res.string.delete_document), { deleting = true }) } }, bottom = if (d == null) null else { {
        ErrorPanel(problemText(state.problem, payment = true)); PayFromRow(state.sources, state.source, { on(RenewalEvent.From(it)) }); TotalRow(stringResource(Res.string.total)) { RollingAmount(state.total, Kanz.type.total) }
        ApproveButton({ on(RenewalEvent.Pay(it)) }, text = stringResource(Res.string.pay_and_renew), look = ButtonLook.Palm, enabled = state.source != null, busy = state.busy, offline = state.offline)
    } }) {
        if (d == null) { PlaceholderRows(4, Modifier.padding(top = 26.dp)); return@Page }
        SectionHeader(stringResource(Res.string.whose), top = 18.dp)
        state.people.chunked(3).forEach { row -> Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(10.dp)) {
            row.forEach { p -> val chosen = p.id == d.id
                Column(Modifier.weight(1f).heightIn(min = 122.dp).press(role = Role.RadioButton, haptic = HapticFeedbackType.SegmentTick) { on(RenewalEvent.Person(p.id)) }.background(KanzColors.Mist, KanzShapes.Card).border(2.dp, if (chosen) KanzColors.Palm else Color.Transparent, KanzShapes.Card).padding(top = 16.dp, start = 6.dp, end = 6.dp, bottom = 10.dp).semantics { selected = chosen }, Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
                    Avatar(p.person, Tone.of(p.person), size = 54.dp, fontSize = 16); Text(firstName(p.person), style = Kanz.type.label.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis)
                } }
            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
        } }
        SectionHeader(stringResource(Res.string.valid_for), top = 20.dp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            YearsCard(d.years, d.fee, !state.long, Modifier.weight(1f)) { on(RenewalEvent.LongTerm(false)) }
            if (d.longFee != null && d.longYears != null) YearsCard(d.longYears!!, d.longFee!!, state.long, Modifier.weight(1f)) { on(RenewalEvent.LongTerm(true)) } else Spacer(Modifier.weight(1f))
        }
        d.deliveryFee?.let { fee -> SectionHeader(stringResource(Res.string.delivery), top = 20.dp); Column(Modifier.background(KanzColors.Mist, KanzShapes.Row).padding(14.dp)) { SwitchRow(stringResource(Res.string.delivery_home) + " " + KanzMoney.format(fee), stringResource(Res.string.delivery_text), state.delivery, { on(RenewalEvent.Delivery(it)) }, KanzIcon.Home, Tone.WhitePalm) } }
        Tip(expiryText(d.expiry) + ". " + stringResource(Res.string.own_record), Modifier.padding(top = 20.dp))
    }
    if (deleting) ConfirmSheet(stringResource(Res.string.delete_document), stringResource(Res.string.own_record), stringResource(Res.string.delete), { deleting = false; on(RenewalEvent.Delete) }, { deleting = false })
}
@Composable
private fun YearsCard(years: Int, fee: Money, chosen: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val back by animateColorAsState(if (chosen) KanzColors.Palm else Color.White, tween(KanzMotion.Base)); val front = if (chosen) Color.White else KanzColors.Ink
    Column(modifier.heightIn(min = 118.dp).press(role = Role.RadioButton, haptic = HapticFeedbackType.SegmentTick, onClick = onClick).background(back, KanzShapes.Card).border(2.dp, if (chosen) KanzColors.Palm else KanzColors.Line, KanzShapes.Card).padding(18.dp).semantics { selected = chosen }, Arrangement.SpaceBetween) {
        Text(pluralStringResource(Res.plurals.years, years, years), color = front, style = Kanz.type.section.copy(fontSize = 20.sp, lineHeight = 28.sp)); Spacer(Modifier.height(20.dp)); Text(KanzMoney.format(fee), color = front, style = Kanz.type.body)
    }
}

// ---- New document (not in the handoff) ----

data class NewDocumentState(val kind: DocumentKind = DocumentKind.PASSPORT, val person: String = "", val expiry: LocalDate? = null, val fee: String = "", val years: String = "", val hasLong: Boolean = false, val longFee: String = "", val longYears: String = "", val delivery: String = "", val busy: Boolean = false, val problem: Problem? = null) {
    private fun ok(years: String) = years.toIntOrNull() in 1..20
    val valid get() = person.isNotBlank() && expiry != null && Money.parse(fee)?.isPositive == true && ok(years) && (!hasLong || Money.parse(longFee)?.isPositive == true && ok(longYears)) && (delivery.isEmpty() || Money.parse(delivery)?.isPositive == true)
    fun request() = NewDocumentRequest(kind, person.trim(), expiry!!, Money.parse(fee)!!, years.toInt(), Money.parse(longFee).takeIf { hasLong }, longYears.toIntOrNull().takeIf { hasLong }, delivery.takeIf { it.isNotEmpty() }?.let(Money::parse))
}
sealed interface NewDocumentEvent { data class Edit(val change: (NewDocumentState) -> NewDocumentState) : NewDocumentEvent; data object Save : NewDocumentEvent }
class NewDocumentViewModel(kind: String?, session: SessionRepository, private val bills: BillRepository) : ViewModel() {
    private val _state = MutableStateFlow(NewDocumentState(DocumentKind.entries.find { it.name == kind } ?: DocumentKind.PASSPORT, session.state.value.userOrNull?.name.orEmpty())); val state = _state.asStateFlow(); private val done = Channel<Unit>(Channel.BUFFERED); val effects = done.receiveAsFlow()
    fun onEvent(event: NewDocumentEvent) { when (event) {
        is NewDocumentEvent.Edit -> _state.update(event.change)
        NewDocumentEvent.Save -> { val s = _state.value; if (!s.valid || s.busy) return; _state.update { it.copy(busy = true, problem = null) }; viewModelScope.launch { val r = bills.addDocument(s.request()); _state.update { it.copy(busy = false, problem = r.problemOrNull) }; r.onOk { done.send(Unit) } } }
    } }
}
@Composable
fun NewDocumentScreen(route: Route.NewDocument, go: Navigator) {
    val vm = koinViewModel<NewDocumentViewModel> { parametersOf(route.kind) }; val state by vm.state.collectAsStateWithLifecycle(); fun edit(change: (NewDocumentState) -> NewDocumentState) = vm.onEvent(NewDocumentEvent.Edit(change))
    fun digits(v: String) = v.filter { it in '0'..'9' }.take(2)
    StatusBarIcons(light = false); LaunchedEffect(Unit) { vm.effects.collect { go.back() } }
    Page(top = { TopBar(stringResource(Res.string.add_document), go::back) }, bottom = { ErrorPanel(problemText(state.problem)); KanzButton(stringResource(Res.string.add_document), { vm.onEvent(NewDocumentEvent.Save) }, look = ButtonLook.Palm, enabled = state.valid, loading = state.busy) }) {
        Column(Modifier.padding(top = 24.dp), Arrangement.spacedBy(20.dp)) {
            ChipGroup(stringResource(Res.string.document_kind), DocumentKind.entries, state.kind, { stringResource(it.text) }) { k -> edit { it.copy(kind = k) } }
            KanzField(stringResource(Res.string.document_person), state.person, { v -> edit { it.copy(person = v) } }, max = Rules.NAME_MAX, capitalization = KeyboardCapitalization.Words)
            DateField(stringResource(Res.string.expiry_date), state.expiry, { v -> edit { it.copy(expiry = v) } })
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { AmountField(stringResource(Res.string.renewal_fee), state.fee, Modifier.weight(1f)) { v -> edit { it.copy(fee = v) } }; KanzField(stringResource(Res.string.valid_years), state.years, { v -> edit { it.copy(years = digits(v)) } }, Modifier.weight(1f), keyboard = KeyboardType.Number, ltr = true) }
            SwitchRow(stringResource(Res.string.long_option), stringResource(Res.string.long_option_text), state.hasLong, { v -> edit { it.copy(hasLong = v) } })
            if (state.hasLong) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { AmountField(stringResource(Res.string.renewal_fee), state.longFee, Modifier.weight(1f)) { v -> edit { it.copy(longFee = v) } }; KanzField(stringResource(Res.string.valid_years), state.longYears, { v -> edit { it.copy(longYears = digits(v)) } }, Modifier.weight(1f), keyboard = KeyboardType.Number, ltr = true) }
            AmountField(stringResource(Res.string.delivery_fee), state.delivery, placeholder = stringResource(Res.string.optional), ime = ImeAction.Done) { v -> edit { it.copy(delivery = v) } }
            Tip(stringResource(Res.string.gov_concept))
        }
    }
}

// ---- 25 Traffic fines ----

data class FinesState(val load: Load<GovernmentDto> = Load(), val sources: List<PaySource> = emptyList(), val sourceKey: String? = null, val busy: Boolean = false, val problem: Problem? = null) {
    val unpaid get() = load.value?.fines.orEmpty().filter { it.paidAt == null }.sortedByDescending { it.at }
    val paid get() = load.value?.fines.orEmpty().filter { it.paidAt != null }.sortedByDescending { it.paidAt }
    val total get() = Money(unpaid.sumOf { it.amount.halalas }); val source get() = sources.chosen(sourceKey)
}
sealed interface FinesEvent { data object Refresh : FinesEvent; data class From(val source: PaySource) : FinesEvent; data class Pay(val approval: Approval) : FinesEvent; data class Object(val id: String, val note: String) : FinesEvent; data class Delete(val id: String) : FinesEvent }
sealed interface FinesEffect { data class Paid(val result: PaymentResult) : FinesEffect; data object ObjectionSaved : FinesEffect }
class FinesViewModel(private val bills: BillRepository, private val accounts: AccountRepository) : ViewModel() {
    private val all = Loader(bills.government, viewModelScope); private val form = MutableStateFlow(FinesState()); private val key = PaymentKey(); private val _effects = Channel<FinesEffect>(Channel.BUFFERED); val effects = _effects.receiveAsFlow()
    val state: StateFlow<FinesState> = combine(form, all.state, accounts.home.snapshot) { f, g, h -> f.copy(load = g, sources = paySources(h?.value, null)) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FinesState())
    fun onEvent(event: FinesEvent) { when (event) {
        FinesEvent.Refresh -> { all.refresh(); viewModelScope.launch { accounts.home.refresh() } }
        is FinesEvent.From -> form.update { it.copy(sourceKey = event.source.key) }
        is FinesEvent.Pay -> { val s = state.value; val from = s.source ?: return; val ids = s.unpaid.map { it.id }; work { bills.payFines(PayFinesRequest(ids, from.account.id, key.of(ids, from.key), event.approval)).also { r -> r.onOk { key.finished(); _effects.send(FinesEffect.Paid(it)) } } } }
        is FinesEvent.Object -> work { bills.objectTo(event.id, event.note).also { it.onOk { _effects.send(FinesEffect.ObjectionSaved) } } }
        is FinesEvent.Delete -> work { bills.deleteFine(event.id) }
    } }
    private fun work(run: suspend () -> Outcome<*>) { if (form.value.busy) return; form.update { it.copy(busy = true, problem = null) }; viewModelScope.launch { val r = run(); form.update { it.copy(busy = false, problem = r.problemOrNull) } } }
}

@Composable
fun FinesScreen(go: Navigator) {
    val vm = koinViewModel<FinesViewModel>(); val state by vm.state.collectAsStateWithLifecycle(); val on = vm::onEvent; val messages = LocalMessages.current; val saved = stringResource(Res.string.objection_sent); var objecting by remember { mutableStateOf<FineDto?>(null) }
    StatusBarIcons(light = false); RefreshOnResume { on(FinesEvent.Refresh) }; LaunchedEffect(Unit) { vm.effects.collect { when (it) { is FinesEffect.Paid -> go.finish(it.result.toDone()); FinesEffect.ObjectionSaved -> messages.show(saved) } } }
    val unpaid = state.unpaid
    Page(top = { TopBar(stringResource(Res.string.traffic_fines), go::back) { RoundButton(KanzIcon.Add, stringResource(Res.string.add_fine), { go.to(Route.NewFine) }) } }, bottom = if (unpaid.isEmpty()) null else { {
        ErrorPanel(problemText(state.problem, payment = true)); PayFromRow(state.sources, state.source, { on(FinesEvent.From(it)) }); TotalRow(stringResource(Res.string.total)) { RollingAmount(state.total, Kanz.type.total) }
        ApproveButton({ on(FinesEvent.Pay(it)) }, text = when (unpaid.size) { 1 -> stringResource(Res.string.pay_fine); 2 -> stringResource(Res.string.pay_both_fines); else -> stringResource(Res.string.pay_all_fines, unpaid.size.toString()) }, look = ButtonLook.Palm, enabled = state.source != null, busy = state.busy, offline = state.load.isOffline)
    } }) {
        LoadContent(state.load, { on(FinesEvent.Refresh) }) { Column {
            if (unpaid.isEmpty()) EmptyState(KanzIcon.Car, stringResource(Res.string.empty_fines), stringResource(Res.string.empty_fines_text), button = stringResource(Res.string.add_fine)) { go.to(Route.NewFine) }
            unpaid.groupBy { it.vehicle to it.plate }.forEach { (car, fines) ->
                Row(Modifier.padding(top = 24.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) { ArchTile(KanzIcon.Car, Tone.Saffron, size = 56.dp); Column(verticalArrangement = Arrangement.spacedBy(3.dp)) { Text(car.first, style = Kanz.type.section); Text(stringResource(Res.string.plate, KanzMoney.ltr(car.second)), color = KanzColors.Subtle, style = Kanz.type.caption) } }
                Column(Modifier.padding(top = 24.dp), Arrangement.spacedBy(12.dp)) { fines.forEachIndexed { i, f -> key(f.id) { FineCard(f, Modifier.appear(i), { objecting = f }) { on(FinesEvent.Delete(f.id)) } } } }
            }
            if (state.paid.isNotEmpty()) { SectionHeader(stringResource(Res.string.paid_earlier), top = 18.dp); Rows { state.paid.forEach { f -> ListRow(stringResource(f.kind.text), stringResource(Res.string.paid_on, shortDate(f.paidAt!!.localDate())), leading = { ArchTile(KanzIcon.Check, Tone.Mint) }) { AmountText(f.amount) } } } }
        } }
    }
    objecting?.let { f -> var note by remember { mutableStateOf(f.objection.orEmpty()) }
        KanzSheet({ objecting = null }, stringResource(Res.string.object_), stringResource(Res.string.objection_text)) {
            KanzField(stringResource(Res.string.note), note, { note = it }, max = Rules.NOTE_MAX, ime = ImeAction.Done, capitalization = KeyboardCapitalization.Sentences); Spacer(Modifier.height(20.dp))
            KanzButton(stringResource(Res.string.save), { on(FinesEvent.Object(f.id, note.trim())); objecting = null }, enabled = note.isNotBlank())
        }
    }
}
@Composable
private fun FineCard(f: FineDto, modifier: Modifier, onObject: () -> Unit, onDelete: () -> Unit) = Column(modifier.fillMaxWidth().background(KanzColors.Mist, KanzShapes.Panel).padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 10.dp), Arrangement.spacedBy(8.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) { Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) { Text(stringResource(f.kind.text), style = Kanz.type.section); Text(f.place, color = KanzColors.Subtle, style = Kanz.type.caption) }; AmountText(f.amount, style = Kanz.type.section) }
    DashedLine(Color(0xFFD9CECB))
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Text(if (f.objection != null) stringResource(Res.string.objection_sent) else shortDate(f.at.localDate()), Modifier.weight(1f), KanzColors.Subtle, style = Kanz.type.caption)
        TextAction(stringResource(Res.string.delete), onDelete); TextAction(stringResource(Res.string.object_), onObject, color = KanzColors.Pomegranate, style = Kanz.type.caption.copy(fontWeight = FontWeight.Medium))
    }
}

// ---- New fine (not in the handoff) ----

data class NewFineState(val kind: FineKind = FineKind.SPEEDING, val place: String = "", val date: LocalDate? = null, val amount: String = "", val vehicle: String = "", val plate: String = "", val busy: Boolean = false, val problem: Problem? = null) { val valid get() = place.isNotBlank() && date != null && Money.parse(amount)?.isPositive == true && vehicle.isNotBlank() && plate.isNotBlank() }
sealed interface NewFineEvent { data class Edit(val change: (NewFineState) -> NewFineState) : NewFineEvent; data object Save : NewFineEvent }
class NewFineViewModel(private val bills: BillRepository) : ViewModel() {
    private val _state = MutableStateFlow(NewFineState()); val state = _state.asStateFlow(); private val done = Channel<Unit>(Channel.BUFFERED); val effects = done.receiveAsFlow()
    fun onEvent(event: NewFineEvent) { when (event) {
        is NewFineEvent.Edit -> _state.update(event.change)
        NewFineEvent.Save -> { val s = _state.value; if (!s.valid || s.busy) return; _state.update { it.copy(busy = true, problem = null) }
            // Today means now; an earlier day is written down at noon.
            val now = Clock.System.now(); val at = if (s.date == now.localDate()) now else s.date!!.atTime(12, 0).toInstant(TimeZone.currentSystemDefault())
            viewModelScope.launch { val r = bills.addFine(NewFineRequest(s.kind, s.place.trim(), at, Money.parse(s.amount)!!, s.vehicle.trim(), s.plate.trim())); _state.update { it.copy(busy = false, problem = r.problemOrNull) }; r.onOk { done.send(Unit) } } }
    } }
}
@Composable
fun NewFineScreen(go: Navigator) {
    val vm = koinViewModel<NewFineViewModel>(); val state by vm.state.collectAsStateWithLifecycle(); fun edit(change: (NewFineState) -> NewFineState) = vm.onEvent(NewFineEvent.Edit(change))
    StatusBarIcons(light = false); LaunchedEffect(Unit) { vm.effects.collect { go.back() } }
    Page(top = { TopBar(stringResource(Res.string.add_fine), go::back) }, bottom = { ErrorPanel(problemText(state.problem)); KanzButton(stringResource(Res.string.add_fine), { vm.onEvent(NewFineEvent.Save) }, look = ButtonLook.Palm, enabled = state.valid, loading = state.busy) }) {
        Column(Modifier.padding(top = 24.dp), Arrangement.spacedBy(20.dp)) {
            ChipGroup(stringResource(Res.string.fine_kind), FineKind.entries, state.kind, { stringResource(it.text) }) { k -> edit { it.copy(kind = k) } }
            KanzField(stringResource(Res.string.place), state.place, { v -> edit { it.copy(place = v) } }, max = Rules.TITLE_MAX, capitalization = KeyboardCapitalization.Sentences)
            AmountField(stringResource(Res.string.amount), state.amount) { v -> edit { it.copy(amount = v) } }
            DateField(stringResource(Res.string.date), state.date, { v -> edit { it.copy(date = v) } }, past = true)
            KanzField(stringResource(Res.string.vehicle), state.vehicle, { v -> edit { it.copy(vehicle = v) } }, max = Rules.TITLE_MAX, capitalization = KeyboardCapitalization.Sentences)
            KanzField(stringResource(Res.string.plate_label), state.plate, { v -> edit { it.copy(plate = v.filter { c -> c in '0'..'9' }.take(4)) } }, keyboard = KeyboardType.Number, ltr = true, ime = ImeAction.Done)
        }
    }
}
