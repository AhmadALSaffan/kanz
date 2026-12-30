package com.kanz.feature.bills

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.kanz.feature.auth.FormTitle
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
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

// ---- 20 Payments ----

data class PaymentsState(val load: Load<PaymentsDto> = Load(), val problem: Problem? = null)
sealed interface PaymentsEvent { data object Refresh : PaymentsEvent; data class StopTopUp(val id: String) : PaymentsEvent }
class PaymentsViewModel(private val bills: BillRepository) : ViewModel() {
    private val payments = Loader(bills.payments, viewModelScope); private val problem = MutableStateFlow<Problem?>(null)
    val state: StateFlow<PaymentsState> = combine(payments.state, problem, ::PaymentsState).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PaymentsState())
    fun onEvent(event: PaymentsEvent) { when (event) { PaymentsEvent.Refresh -> payments.refresh(); is PaymentsEvent.StopTopUp -> viewModelScope.launch { problem.value = bills.stopTopUp(event.id).problemOrNull } } }
}

@Composable
fun PaymentsScreen(go: Navigator) {
    val vm = koinViewModel<PaymentsViewModel>(); val state by vm.state.collectAsStateWithLifecycle(); var stopping by remember { mutableStateOf<ScheduledDto?>(null) }
    StatusBarIcons(light = true); RefreshOnResume { vm.onEvent(PaymentsEvent.Refresh) }
    Column(Modifier.fillMaxSize().background(Color.White).verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().clip(KanzShapes.HeroBottom).kanzPalm().starPattern(412.dp, 60.dp, (-90).dp, 0.09f).topInset().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(stringResource(Res.string.payments), Modifier.semantics { heading() }, Color.White, style = Kanz.type.tabTitle)
                RoundButton(KanzIcon.Add, stringResource(Res.string.add_bill), { go.to(Route.NewBiller()) }, back = Color.White.copy(alpha = 0.14f), front = Color.White)
            }
            Row(Modifier.fillMaxWidth().padding(top = 26.dp).heightIn(min = 90.dp), Arrangement.spacedBy(12.dp), Alignment.Bottom) {
                val due = state.load.value
                Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(Res.string.due_this_week), color = KanzColors.Mint, style = Kanz.type.label)
                    AmountText(due?.dueThisWeek ?: Money.ZERO, style = Kanz.type.amountMedium.copy(fontSize = 36.sp, lineHeight = 48.sp), color = Color.White)
                    val count = due?.dueBillIds?.size ?: 0
                    Text(if (count == 0) stringResource(Res.string.nothing_due) else pluralStringResource(Res.plurals.bills_count, count, count), color = KanzColors.Mint, style = Kanz.type.caption)
                }
                if (!due?.dueBillIds.isNullOrEmpty()) KanzButton(stringResource(Res.string.pay_now), { go.to(Route.Bills(due.dueBillIds)) }, Modifier.width(IntrinsicSize.Max).padding(bottom = 4.dp), ButtonLook.Saffron, height = 50.dp)
            }
        }
        Column(Modifier.padding(horizontal = 20.dp).padding(top = 24.dp, bottom = BottomBarSpace + bottomInset())) {
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Service(KanzIcon.Bill, Tone.Peach, Res.string.bills) { go.to(Route.Bills()) }; Service(KanzIcon.Government, Tone.Mint, Res.string.government) { go.to(Route.Government) }
                    Service(KanzIcon.Phone, Tone.Saffron, Res.string.top_up) { go.to(Route.TopUp) }; Service(KanzIcon.Scan, Tone.Mist, Res.string.scan) { go.to(Route.Scan()) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Service(KanzIcon.Education, Tone.Mist, Res.string.education) { go.to(Route.NewBiller(BillerKind.EDUCATION.name)) }; Service(KanzIcon.Key, Tone.Mint, Res.string.rent) { go.to(Route.NewBiller(BillerKind.RENT.name)) }
                    Service(KanzIcon.Donate, Tone.Peach, Res.string.donate) { go.to(Route.NewBiller(BillerKind.DONATION.name)) }; Service(KanzIcon.Globe, Tone.Mist, Res.string.abroad) { go.to(Route.Abroad) }
                }
            }
            SectionHeader(stringResource(Res.string.scheduled), action = stringResource(Res.string.manage), onAction = { go.to(Route.Bills()) }, top = 12.dp)
            ErrorPanel(problemText(state.problem))
            LoadContent(state.load, { vm.onEvent(PaymentsEvent.Refresh) }) { p ->
                if (p.scheduled.isEmpty()) EmptyState(KanzIcon.Bill, stringResource(Res.string.empty_bills), stringResource(Res.string.empty_bills_text), button = stringResource(Res.string.add_bill)) { go.to(Route.NewBiller()) }
                else Rows { p.scheduled.forEachIndexed { i, s -> key(s.id) {
                    ListRow(s.title, if (s.automatic) stringResource(Res.string.auto_pay_on, shortDate(s.date)) else shortDate(s.date), Modifier.appear(i), { s.billerId?.let { go.to(Route.Biller(it)) } ?: run { stopping = s } }, { ArchTile(s.kind.icon, s.kind.tone) }) { AmountText(s.amount) }
                } } }
            }
        }
    }
    stopping?.let { s -> ConfirmSheet(s.title, stringResource(Res.string.stop_repeat), stringResource(Res.string.stop), { vm.onEvent(PaymentsEvent.StopTopUp(s.id)); stopping = null }, { stopping = null }) }
}
@Composable
private fun RowScope.Service(icon: KanzIcon, tone: Tone, text: StringResource, onClick: () -> Unit) = Column(Modifier.weight(1f).press(onClick = onClick), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) { ArchTile(icon, tone, size = 66.dp); Text(stringResource(text), style = Kanz.type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis) }

// ---- 21 Bills ----

data class BillsState(val load: Load<List<BillerDto>> = Load(), val selected: Set<String> = emptySet(), val sources: List<PaySource> = emptyList(), val sourceKey: String? = null, val busy: Boolean = false, val problem: Problem? = null, val offline: Boolean = false) {
    val open get() = load.value.orEmpty().filter { it.current != null && it.current!!.paidAt == null }.sortedBy { it.current!!.dueDate }
    val upToDate get() = load.value.orEmpty() - open.toSet()
    val chosen get() = open.filter { it.current!!.id in selected }
    val total get() = Money(chosen.sumOf { it.current!!.amount.halalas })
    val source get() = sources.chosen(sourceKey)
    val lower get() = open.firstOrNull(::billLowerThanLast)
}
sealed interface BillsEvent { data object Refresh : BillsEvent; data class Toggle(val billId: String) : BillsEvent; data class From(val source: PaySource) : BillsEvent; data class Pay(val approval: Approval) : BillsEvent }
class BillsViewModel(selected: List<String>, accountId: String?, private val bills: BillRepository, private val accounts: AccountRepository, private val cards: CardRepository) : ViewModel() {
    private val billers = Loader(bills.billers, viewModelScope); private val form = MutableStateFlow(BillsState(selected = selected.toSet(), sourceKey = accountId)); private val key = PaymentKey()
    val state: StateFlow<BillsState> = combine(form, billers.state, accounts.home.snapshot, cards.cards.snapshot, accounts.connection) { f, b, h, c, n -> f.copy(load = b, sources = paySources(h?.value, c?.value), offline = n?.isConnection == true) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), form.value)
    private val done = Channel<PaymentResult>(Channel.BUFFERED); val effects = done.receiveAsFlow()
    fun onEvent(event: BillsEvent) { when (event) {
        BillsEvent.Refresh -> { billers.refresh(); viewModelScope.launch { accounts.home.refresh() }; viewModelScope.launch { cards.cards.refresh() } }
        is BillsEvent.Toggle -> form.update { it.copy(selected = if (event.billId in it.selected) it.selected - event.billId else it.selected + event.billId, problem = null) }
        is BillsEvent.From -> form.update { it.copy(sourceKey = event.source.key, problem = null) }
        is BillsEvent.Pay -> { val s = state.value; val from = s.source ?: return; val ids = s.chosen.map { it.current!!.id }; if (ids.isEmpty() || form.value.busy) return
            form.update { it.copy(busy = true, problem = null) }
            viewModelScope.launch { val r = bills.pay(PayBillsRequest(ids, from.account.id, from.card?.id, key.of(ids, from.key), event.approval)); form.update { it.copy(busy = false, problem = r.problemOrNull) }; r.onOk { key.finished(); done.send(it) } }
        }
    } }
}

@Composable
fun BillsScreen(route: Route.Bills, go: Navigator) {
    val vm = koinViewModel<BillsViewModel> { parametersOf(route.selected, route.fromAccountId) }; val state by vm.state.collectAsStateWithLifecycle(); val on = vm::onEvent
    StatusBarIcons(light = false); RefreshOnResume { on(BillsEvent.Refresh) }; LaunchedEffect(Unit) { vm.effects.collect { go.finish(it.toDone()) } }
    Page(top = { TopBar(stringResource(Res.string.bills), go::back) { RoundButton(KanzIcon.Add, stringResource(Res.string.add_bill), { go.to(Route.NewBiller()) }) } }, bottom = if (state.open.isEmpty()) null else { {
        ErrorPanel(problemText(state.problem, payment = true)); PayFromRow(state.sources, state.source, { on(BillsEvent.From(it)) })
        TotalRow(stringResource(Res.string.total)) { RollingAmount(state.total, Kanz.type.total) }
        ApproveButton({ on(BillsEvent.Pay(it)) }, text = stringResource(Res.string.pay_selected), look = ButtonLook.Palm, enabled = state.chosen.isNotEmpty() && state.source != null, busy = state.busy, offline = state.offline)
    } }) {
        LoadContent(state.load, { on(BillsEvent.Refresh) }) { all -> Column {
            if (all.isEmpty()) EmptyState(KanzIcon.Bill, stringResource(Res.string.empty_bills), stringResource(Res.string.empty_bills_text), button = stringResource(Res.string.add_bill)) { go.to(Route.NewBiller()) }
            if (state.open.isNotEmpty()) {
                Text(stringResource(Res.string.pick_bills), Modifier.padding(top = 24.dp, bottom = 16.dp).semantics { heading() }, style = Kanz.type.title.copy(fontSize = 24.sp, lineHeight = 31.sp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { state.open.forEachIndexed { i, b -> key(b.id) {
                    val bill = b.current!!; val chosen = bill.id in state.selected
                    ChoiceCard(chosen, { on(BillsEvent.Toggle(bill.id)) }, Modifier.appear(i), KanzColors.Palm, Role.Checkbox) {
                        Box(Modifier.press { go.to(Route.Biller(b.id)) }.semantics { contentDescription = b.name }) { ArchTile(b.kind.icon, b.kind.tone, size = 50.dp) }
                        Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) { Text(b.name, style = Kanz.type.bodyStrong, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(dueText(bill.dueDate), color = if (duePhase(bill.dueDate, today()) == DuePhase.Overdue) KanzColors.Pomegranate else KanzColors.Subtle, style = Kanz.type.small) }
                        AmountText(bill.amount); ArchCheck(chosen, KanzColors.Palm)
                    }
                } } }
                state.lower?.let { b -> Row(Modifier.fillMaxWidth().padding(top = 20.dp).press { go.to(Route.Biller(b.id)) }.background(KanzColors.Saffron, KanzShapes.Card).padding(16.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                    KanzIcon(b.kind.icon, size = 24.dp, tint = KanzColors.Deep); Text(stringResource(Res.string.bill_lower, b.name), Modifier.weight(1f), KanzColors.Deep, style = Kanz.type.label); KanzIcon(KanzIcon.Chevron, tint = KanzColors.Deep)
                } }
            }
            if (state.upToDate.isNotEmpty()) { SectionHeader(stringResource(Res.string.bill_paid_up)); Rows { state.upToDate.forEach { b -> ListRow(b.name, stringResource(b.kind.text), onClick = { go.to(Route.Biller(b.id)) }, leading = { ArchTile(b.kind.icon, b.kind.tone) }) { RowChevron() } } } }
        } }
    }
}

// ---- 22 One biller ----

data class BillerState(val biller: BillerDto? = null, val month: Int? = null, val sources: List<PaySource> = emptyList(), val sourceKey: String? = null, val busy: Boolean = false, val problem: Problem? = null, val offline: Boolean = false, val missing: Boolean = false) {
    val source get() = sources.chosen(sourceKey)
    val due get() = biller?.current?.takeIf { it.paidAt == null }
    /** Up to six bills, oldest first. */
    val bars get() = biller?.let { b -> (b.history + listOfNotNull(b.current)).distinctBy { it.id }.sortedBy { it.dueDate }.takeLast(6) }.orEmpty()
}
sealed interface BillerEvent { data class Month(val index: Int) : BillerEvent; data class AutoPay(val on: Boolean) : BillerEvent; data class From(val source: PaySource) : BillerEvent; data class Pay(val approval: Approval) : BillerEvent; data class AddBill(val amount: Money, val due: LocalDate) : BillerEvent; data object Delete : BillerEvent }
sealed interface BillerEffect { data class Paid(val result: PaymentResult) : BillerEffect; data object Deleted : BillerEffect }
class BillerViewModel(private val id: String, private val bills: BillRepository, accounts: AccountRepository, cards: CardRepository) : ViewModel() {
    private val form = MutableStateFlow(BillerState()); private val key = PaymentKey(); private val _effects = Channel<BillerEffect>(Channel.BUFFERED); val effects = _effects.receiveAsFlow()
    val state: StateFlow<BillerState> = combine(form, bills.billers.snapshot, accounts.home.snapshot, cards.cards.snapshot, accounts.connection) { f, b, h, c, n -> f.copy(biller = b?.value?.find { it.id == id }, sources = paySources(h?.value, c?.value), offline = n?.isConnection == true) }.stateIn(viewModelScope, SharingStarted.Eagerly, BillerState())
    init { viewModelScope.launch { bills.billers.refresh(); form.update { it.copy(missing = true) } }; viewModelScope.launch { accounts.home.refresh() }; viewModelScope.launch { cards.cards.refresh() } }
    fun onEvent(event: BillerEvent) { when (event) {
        is BillerEvent.Month -> form.update { it.copy(month = event.index) }; is BillerEvent.From -> form.update { it.copy(sourceKey = event.source.key, problem = null) }
        is BillerEvent.AutoPay -> work { bills.setAutoPay(id, event.on) }
        is BillerEvent.AddBill -> work { bills.addBill(id, NewBillRequest(event.amount, event.due, null)).also { form.update { s -> s.copy(month = null) } } }
        BillerEvent.Delete -> work { bills.deleteBiller(id).also { it.onOk { _effects.send(BillerEffect.Deleted) } } }
        is BillerEvent.Pay -> { val s = state.value; val from = s.source ?: return; val bill = s.due ?: return; work { bills.pay(PayBillsRequest(listOf(bill.id), from.account.id, from.card?.id, key.of(bill.id, from.key), event.approval)).also { r -> r.onOk { key.finished(); _effects.send(BillerEffect.Paid(it)) } } } }
    } }
    private fun work(run: suspend () -> Outcome<*>) { if (form.value.busy) return; form.update { it.copy(busy = true, problem = null) }; viewModelScope.launch { val r = run(); form.update { it.copy(busy = false, problem = r.problemOrNull) } } }
}

@Composable
fun BillerScreen(route: Route.Biller, go: Navigator) {
    val vm = koinViewModel<BillerViewModel> { parametersOf(route.id) }; val state by vm.state.collectAsStateWithLifecycle(); val on = vm::onEvent
    var deleting by remember { mutableStateOf(false) }; var adding by remember { mutableStateOf(false) }
    StatusBarIcons(light = false); LaunchedEffect(Unit) { vm.effects.collect { when (it) { is BillerEffect.Paid -> go.finish(it.result.toDone()); BillerEffect.Deleted -> go.back() } } }
    val b = state.biller; val due = state.due
    Page(top = { TopBar(b?.name.orEmpty(), go::back) { if (b != null) RoundButton(KanzIcon.Delete, stringResource(Res.string.delete_biller), { deleting = true }) } }, bottom = if (b == null) null else { {
        ErrorPanel(problemText(state.problem, payment = true))
        if (due != null) { PayFromRow(state.sources, state.source, { on(BillerEvent.From(it)) }); ApproveButton({ on(BillerEvent.Pay(it)) }, text = stringResource(Res.string.pay_amount, KanzMoney.format(due.amount)), look = ButtonLook.Palm, enabled = state.source != null, busy = state.busy, offline = state.offline) }
        else KanzButton(stringResource(Res.string.add_new_bill), { adding = true }, look = ButtonLook.Palm, loading = state.busy)
    } }) {
        if (b == null) { if (state.missing) EmptyState(KanzIcon.Bill, stringResource(Res.string.empty_bills), stringResource(Res.string.empty_bills_text)) else PlaceholderRows(4, Modifier.padding(top = 26.dp)); return@Page }
        val shown = due ?: state.bars.lastOrNull()
        Column(Modifier.fillMaxWidth().padding(top = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            ArchTile(b.kind.icon, b.kind.tone, size = 72.dp)
            AmountText(shown?.amount ?: Money.ZERO, Modifier.padding(top = 14.dp), Kanz.type.amountLarge.copy(lineHeight = 56.sp))
            Row(Modifier.padding(top = 4.dp).heightIn(min = 34.dp).background(if (due != null) KanzColors.Peach else KanzColors.Mint, RoundedCornerShape(17.dp)).padding(horizontal = 14.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                val front = if (due != null) KanzColors.Pomegranate else KanzColors.Palm
                KanzIcon(if (due != null) KanzIcon.Clock else KanzIcon.Check, size = 16.dp, tint = front); Text(if (due != null) dueText(due.dueDate) else stringResource(Res.string.bill_paid_up), color = front, style = Kanz.type.caption.copy(fontWeight = FontWeight.Medium))
            }
        }
        Column(Modifier.fillMaxWidth().padding(top = 26.dp).background(KanzColors.Mist, KanzShapes.Panel).padding(18.dp)) {
            val bars = state.bars; val index = (state.month ?: bars.lastIndex).coerceIn(-1, bars.lastIndex)
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Text(stringResource(Res.string.last_months), Modifier.semantics { heading() }, style = Kanz.type.bodyStrong); bars.getOrNull(index)?.let { RollingAmount(it.amount, Kanz.type.bodyStrong) } }
            if (bars.size < 2) CenterText(stringResource(Res.string.history_later), Kanz.type.caption, Modifier.padding(vertical = 30.dp))
            else { val months = stringArrayResource(Res.array.months_short); BarChart(bars.map { val m = months.getOrElse(it.dueDate.month.ordinal) { "" }; Bar(m, it.amount.halalas, "$m, ${KanzMoney.format(it.amount)}") }, index, { on(BillerEvent.Month(it)) }, KanzColors.Palm, KanzColors.ChartRestOnLight, KanzColors.Ink, KanzColors.Subtle, Modifier.padding(top = 14.dp)) }
        }
        Column(Modifier.padding(top = 24.dp, bottom = 16.dp), Arrangement.spacedBy(16.dp)) { b.accountNumber?.let { FactRow(stringResource(Res.string.account_number), KanzMoney.ltr(it)) }; state.bars.getOrNull(state.month ?: state.bars.lastIndex)?.usage?.let { FactRow(stringResource(Res.string.usage), it) } }
        SwitchRow(stringResource(Res.string.pay_auto), stringResource(Res.string.pay_auto_text), b.autoPay, { on(BillerEvent.AutoPay(it)) }, enabled = !state.offline && !state.busy)
    }
    if (deleting && b != null) ConfirmSheet(stringResource(Res.string.delete_biller), stringResource(Res.string.delete_biller_text), stringResource(Res.string.delete), { deleting = false; on(BillerEvent.Delete) }, { deleting = false })
    if (adding) { var text by remember { mutableStateOf("") }; var date by remember { mutableStateOf<LocalDate?>(null) }; val amount = Money.parse(text)
        KanzSheet({ adding = false }, stringResource(Res.string.add_new_bill)) { Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            AmountField(stringResource(Res.string.amount), text) { text = it }; DateField(stringResource(Res.string.due_date), date, { date = it })
            KanzButton(stringResource(Res.string.add_bill), { on(BillerEvent.AddBill(amount!!, date!!)); adding = false }, look = ButtonLook.Palm, enabled = amount?.isPositive == true && date != null)
        } }
    }
}

// ---- New biller (not in the handoff) ----

data class NewBillerState(val name: String = "", val kind: BillerKind = BillerKind.ELECTRICITY, val number: String = "", val amount: String = "", val due: LocalDate? = null, val usage: String = "", val monthly: Boolean = true, val busy: Boolean = false, val problem: Problem? = null) {
    val money get() = Money.parse(amount); val valid get() = name.isNotBlank() && money?.isPositive == true && due != null
}
sealed interface NewBillerEvent { data class Edit(val change: (NewBillerState) -> NewBillerState) : NewBillerEvent; data object Save : NewBillerEvent }
class NewBillerViewModel(kind: String?, private val bills: BillRepository) : ViewModel() {
    private val _state = MutableStateFlow(NewBillerState(kind = BillerKind.entries.find { it.name == kind } ?: BillerKind.ELECTRICITY)); val state = _state.asStateFlow(); private val done = Channel<BillerDto>(Channel.BUFFERED); val effects = done.receiveAsFlow()
    fun onEvent(event: NewBillerEvent) { when (event) {
        is NewBillerEvent.Edit -> _state.update(event.change)
        NewBillerEvent.Save -> { val s = _state.value; if (!s.valid || s.busy) return; _state.update { it.copy(busy = true, problem = null) }
            viewModelScope.launch { val r = bills.addBiller(NewBillerRequest(s.name.trim(), s.kind, s.number.trim().ifEmpty { null }, s.money!!, s.due!!, s.usage.trim().ifEmpty { null }, s.monthly)); _state.update { it.copy(busy = false, problem = r.problemOrNull) }; r.onOk { done.send(it) } } }
    } }
}
@Composable
fun NewBillerScreen(route: Route.NewBiller, go: Navigator) {
    val vm = koinViewModel<NewBillerViewModel> { parametersOf(route.kind) }; val state by vm.state.collectAsStateWithLifecycle(); fun edit(change: (NewBillerState) -> NewBillerState) = vm.onEvent(NewBillerEvent.Edit(change))
    StatusBarIcons(light = false); LaunchedEffect(Unit) { vm.effects.collect { go.replace(Route.Biller(it.id)) } }
    Page(top = { TopBar(stringResource(Res.string.add_bill), go::back) }, bottom = { ErrorPanel(problemText(state.problem)); KanzButton(stringResource(Res.string.add_bill), { vm.onEvent(NewBillerEvent.Save) }, look = ButtonLook.Palm, enabled = state.valid, loading = state.busy) }) {
        FormTitle(stringResource(Res.string.new_biller_title), stringResource(Res.string.empty_bills_text))
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            ChipGroup(stringResource(Res.string.category), BillerKind.entries, state.kind, { stringResource(it.text) }) { k -> edit { it.copy(kind = k) } }
            KanzField(stringResource(Res.string.biller_name), state.name, { v -> edit { it.copy(name = v) } }, max = Rules.TITLE_MAX, capitalization = KeyboardCapitalization.Sentences)
            AmountField(stringResource(Res.string.amount), state.amount) { v -> edit { it.copy(amount = v) } }
            DateField(stringResource(Res.string.due_date), state.due, { v -> edit { it.copy(due = v) } })
            KanzField(stringResource(Res.string.account_number), state.number, { v -> edit { it.copy(number = v) } }, placeholder = stringResource(Res.string.optional), hint = stringResource(Res.string.account_number_hint), max = 30, ltr = true)
            KanzField(stringResource(Res.string.usage), state.usage, { v -> edit { it.copy(usage = v) } }, placeholder = stringResource(Res.string.optional), max = 20, ime = ImeAction.Done)
            SwitchRow(stringResource(Res.string.repeats_monthly), stringResource(Res.string.repeats_monthly_text), state.monthly, { v -> edit { it.copy(monthly = v) } })
        }
    }
}

// ---- 26 Mobile top-up ----

data class TopUpState(val phone: String = "", val operator: String = "", val amount: Money = Money.riyals(50), val monthly: Boolean = false, val sources: List<PaySource> = emptyList(), val sourceKey: String? = null, val busy: Boolean = false, val problem: Problem? = null, val offline: Boolean = false) {
    val source get() = sources.chosen(sourceKey); val valid get() = Rules.isMobile(phone) && operator.isNotBlank() && source != null
}
sealed interface TopUpEvent { data class Edit(val change: (TopUpState) -> TopUpState) : TopUpEvent; data class Pay(val approval: Approval) : TopUpEvent }
class TopUpViewModel(private val bills: BillRepository, accounts: AccountRepository, cards: CardRepository, session: SessionRepository) : ViewModel() {
    private val form = MutableStateFlow(TopUpState(phone = session.state.value.userOrNull?.phone.orEmpty())); private val key = PaymentKey(); private val done = Channel<PaymentResult>(Channel.BUFFERED); val effects = done.receiveAsFlow()
    val state: StateFlow<TopUpState> = combine(form, accounts.home.snapshot, cards.cards.snapshot, accounts.connection) { f, h, c, n -> f.copy(sources = paySources(h?.value, c?.value), offline = n?.isConnection == true) }.stateIn(viewModelScope, SharingStarted.Eagerly, form.value)
    init { viewModelScope.launch { accounts.home.refresh() }; viewModelScope.launch { cards.cards.refresh() } }
    fun onEvent(event: TopUpEvent) { when (event) {
        is TopUpEvent.Edit -> form.update { event.change(it).copy(problem = null) }
        is TopUpEvent.Pay -> { val s = state.value; val from = s.source ?: return; if (!s.valid || form.value.busy) return; form.update { it.copy(busy = true, problem = null) }; val name = s.operator.trim()
            viewModelScope.launch { val r = bills.topUp(TopUpRequest(s.phone, name, s.amount, s.monthly, from.account.id, from.card?.id, key.of(s.phone, name, s.amount, s.monthly, from.key), event.approval)); form.update { it.copy(busy = false, problem = r.problemOrNull) }; r.onOk { key.finished(); done.send(it) } } }
    } }
}
@Composable
fun TopUpScreen(go: Navigator) {
    val vm = koinViewModel<TopUpViewModel>(); val state by vm.state.collectAsStateWithLifecycle(); fun edit(change: (TopUpState) -> TopUpState) = vm.onEvent(TopUpEvent.Edit(change))
    StatusBarIcons(light = false); LaunchedEffect(Unit) { vm.effects.collect { go.finish(it.toDone()) } }
    Page(top = { TopBar(stringResource(Res.string.mobile_top_up), go::back) }, bottom = { ErrorPanel(problemText(state.problem, payment = true)); ApproveButton({ vm.onEvent(TopUpEvent.Pay(it)) }, text = stringResource(Res.string.top_up_amount, KanzMoney.format(state.amount, false)), look = ButtonLook.Palm, enabled = state.valid, busy = state.busy, offline = state.offline) }) {
        Column(Modifier.padding(top = 26.dp), Arrangement.spacedBy(16.dp)) {
            KanzField(stringResource(Res.string.mobile_number), state.phone, { v -> edit { it.copy(phone = v.filter { c -> c in '0'..'9' }.removePrefix("0").take(9)) } }, error = stringResource(Res.string.error_mobile).takeIf { !Rules.isMobile(state.phone) }, prefix = "+966", keyboard = KeyboardType.Phone, ltr = true, max = 12)
            KanzField(stringResource(Res.string.operator), state.operator, { v -> edit { it.copy(operator = v) } }, placeholder = stringResource(Res.string.operator_hint), max = Rules.TITLE_MAX, ime = ImeAction.Done, capitalization = KeyboardCapitalization.Words)
        }
        SectionHeader(stringResource(Res.string.how_much), top = 20.dp)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { listOf(20L, 30, 50, 100, 200, 300).chunked(3).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { row.forEach { v ->
            val amount = Money.riyals(v); val chosen = amount == state.amount; val back by animateColorAsState(if (chosen) KanzColors.Saffron else KanzColors.Mist, tween(KanzMotion.Base))
            Box(Modifier.weight(1f).height(92.dp).press(role = Role.RadioButton, haptic = HapticFeedbackType.SegmentTick) { edit { it.copy(amount = amount) } }.background(back, RoundedCornerShape(topStart = 46.dp, topEnd = 46.dp, bottomStart = 24.dp, bottomEnd = 24.dp)).semantics { selected = chosen }, Alignment.Center) { Text(KanzMoney.format(amount, false), color = if (chosen) KanzColors.Deep else KanzColors.Ink, style = Kanz.type.total.copy(fontSize = 25.sp)) }
        } } } }
        Box(Modifier.padding(top = 28.dp)) { SwitchRow(stringResource(Res.string.repeat_monthly), stringResource(Res.string.on_day, today().day.toString()), state.monthly, { v -> edit { it.copy(monthly = v) } }) }
        PayFromRow(state.sources, state.source, { s -> edit { it.copy(sourceKey = s.key) } }, Modifier.padding(top = 12.dp)); FactRow(stringResource(Res.string.tax), stringResource(Res.string.included))
    }
}
