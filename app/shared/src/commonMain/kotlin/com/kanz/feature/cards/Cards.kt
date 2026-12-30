package com.kanz.feature.cards

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kanz.core.*
import com.kanz.designsystem.*
import com.kanz.domain.*
import com.kanz.feature.common.*
import com.kanz.navigation.*
import com.kanz.platform.SecureScreen
import com.kanz.platform.StatusBarIcons
import com.kanz.resources.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

// ---- 17 Cards ----

/** Lost cards are gone for good, so they are not shown. */
data class CardsState(val load: Load<List<CardDto>> = Load(), val frontId: String? = null, val recent: List<TransactionDto>? = null, val pin: String? = null, val busy: Boolean = false, val problem: Problem? = null, val block: Boolean = true) {
    val cards get() = load.value.orEmpty().filter { it.status != CardStatus.LOST }
    val front get() = cards.find { it.id == frontId } ?: cards.firstOrNull()
}
sealed interface CardsEvent { data object Refresh : CardsEvent; data class ToFront(val id: String) : CardsEvent; data object ToggleFreeze : CardsEvent; data class ShowPin(val approval: Approval) : CardsEvent; data object HidePin : CardsEvent }
class CardsViewModel(private val cards: CardRepository, private val accounts: AccountRepository, settings: SettingsRepository) : ViewModel() {
    private val all = Loader(cards.cards, viewModelScope); private val extra = MutableStateFlow(CardsState())
    val state: StateFlow<CardsState> = combine(extra, all.state, settings.settings) { e, l, s -> e.copy(load = l, block = s.blockScreenshots) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CardsState())
    private val shown = mutableMapOf<String, List<TransactionDto>>()
    init {
        // Everything below the stack follows the card in front.
        viewModelScope.launch { combine(state.map { it.front?.id }.distinctUntilChanged(), accounts.changes.onStart { emit(Unit) }) { id, _ -> id }.collectLatest { id ->
            if (id == null) return@collectLatest
            extra.update { it.copy(recent = shown[id]) }
            accounts.activity(ActivityFilter(cardId = id), null).onOk { p -> shown[id] = p.items.take(4); extra.update { it.copy(recent = shown[id]) } }
        } }
    }
    fun onEvent(event: CardsEvent) { when (event) {
        CardsEvent.Refresh -> all.refresh()
        is CardsEvent.ToFront -> extra.update { it.copy(frontId = event.id, pin = null, problem = null) }
        CardsEvent.ToggleFreeze -> { val c = state.value.front ?: return; if (extra.value.busy) return; extra.update { it.copy(busy = true, problem = null) }; viewModelScope.launch { val r = cards.update(c.id, UpdateCardRequest(frozen = c.status != CardStatus.FROZEN)); extra.update { it.copy(busy = false, problem = r.problemOrNull) } } }
        is CardsEvent.ShowPin -> { val c = state.value.front ?: return; viewModelScope.launch { val r = cards.pin(c.id, event.approval); extra.update { it.copy(pin = r.valueOrNull, problem = r.problemOrNull) } } }
        CardsEvent.HidePin -> extra.update { it.copy(pin = null) }
    } }
}

@Composable
fun CardsScreen(go: Navigator) {
    val vm = koinViewModel<CardsViewModel>(); val state by vm.state.collectAsStateWithLifecycle(); val on = vm::onEvent
    val approver = LocalApprover.current; val scope = rememberCoroutineScope(); var details by remember { mutableStateOf(false) }
    StatusBarIcons(light = false); RefreshOnResume { on(CardsEvent.Refresh) }; SecureScreen(state.block)
    Page(top = { Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) { Text(stringResource(Res.string.cards), Modifier.semantics { heading() }, style = Kanz.type.tabTitle); RoundButton(KanzIcon.Add, stringResource(Res.string.new_card_short), { go.to(Route.NewCard) }) } }, bottomSpace = BottomBarSpace + bottomInset()) {
        LoadContent(state.load, { on(CardsEvent.Refresh) }, Modifier.padding(top = 20.dp), { Placeholder(Modifier.fillMaxWidth().height(214.dp), KanzShapes.BankCard) }) {
            val front = state.front
            if (front == null) Column(Modifier.fillMaxWidth().border(2.dp, KanzColors.Line, KanzShapes.BankCard).padding(8.dp)) { EmptyState(KanzIcon.Card, stringResource(Res.string.empty_cards), stringResource(Res.string.empty_cards_text), button = stringResource(Res.string.create_card)) { go.to(Route.NewCard) } }
            else Column {
                CardStack(state.cards, front) { on(CardsEvent.ToFront(it)) }
                val frozen = front.status == CardStatus.FROZEN
                Row(Modifier.fillMaxWidth().padding(top = 24.dp), Arrangement.spacedBy(6.dp)) {
                    CardAction(KanzIcon.Eye, stringResource(Res.string.details)) { details = true }
                    CardAction(KanzIcon.Freeze, stringResource(if (frozen) Res.string.unfreeze else Res.string.freeze), frozen) { on(CardsEvent.ToggleFreeze) }
                    CardAction(KanzIcon.Settings, stringResource(Res.string.limits)) { go.to(Route.CardLimits(front.id)) }
                    CardAction(KanzIcon.Lock, stringResource(Res.string.pin)) { scope.launch { approver.ask()?.let { on(CardsEvent.ShowPin(it)) } } }
                }
                ErrorPanel(problemText(state.problem), Modifier.padding(top = 16.dp))
                val recent = state.recent
                SectionHeader(stringResource(Res.string.on_this_card), action = stringResource(Res.string.see_all).takeIf { !recent.isNullOrEmpty() }, onAction = { go.to(Route.Activity(cardId = front.id)) }, top = 16.dp)
                when { recent == null -> PlaceholderRows(3); recent.isEmpty() -> EmptyState(KanzIcon.Shopping, stringResource(Res.string.empty_card_activity), stringResource(Res.string.empty_card_activity_text)); else -> Rows { recent.forEach { t -> key(t.id) { TransactionRow(t, { go.to(t.toRoute()) }) } } } }
                Row(Modifier.fillMaxWidth().padding(top = 20.dp).background(KanzColors.Mist, KanzShapes.Card).padding(14.dp)) { ListRow(stringResource(Res.string.pay_with_card), stringResource(Res.string.pay_with_card_text), onClick = { go.to(Route.CardPurchase(front.id)) }, leading = { ArchTile(KanzIcon.Shopping, Tone.White) }) { RowChevron() } }
            }
        }
    }
    val front = state.front
    if (details && front != null) KanzSheet({ details = false }, cardName(front), stringResource(Res.string.card_no_number)) { Column(Modifier.padding(bottom = 8.dp), Arrangement.spacedBy(18.dp)) {
        FactRow(stringResource(Res.string.card_number), KanzMoney.ltr("•••• ${front.last4}")); FactRow(stringResource(Res.string.card_holder), front.holder); FactRow(stringResource(Res.string.card_expiry), KanzMoney.ltr(front.expiry)); front.monthlyLimit?.let { FactRow(stringResource(Res.string.monthly_limit), KanzMoney.format(it)) }
    } }
    state.pin?.let { pin ->
        var left by remember(pin) { mutableStateOf(15) }
        LaunchedEffect(pin) { while (left > 0) { delay(1_000); left-- }; on(CardsEvent.HidePin) }
        KanzSheet({ on(CardsEvent.HidePin) }, stringResource(Res.string.card_pin_title), stringResource(Res.string.card_pin_text, "$left")) { CenterText(KanzMoney.ltr(pin.toList().joinToString(" ")), Kanz.type.amountLarge.copy(letterSpacing = 0.1.em), Modifier.padding(vertical = 12.dp), KanzColors.Ink) }
    }
}
@Composable
private fun RowScope.CardAction(icon: KanzIcon, text: String, active: Boolean = false, onClick: () -> Unit) = Column(Modifier.weight(1f).press(onClick = onClick), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) { ArchTile(icon, if (active) Tone.Mint else Tone.Mist, size = 62.dp, iconSize = 28.dp); Text(text, style = Kanz.type.caption, maxLines = 1) }

/** Cards lie behind each other, 54 dp apart. Tapping or dragging brings another one to the front. */
@Composable
private fun CardStack(cards: List<CardDto>, front: CardDto, onFront: (String) -> Unit) {
    val reduce = LocalReduceMotion.current; val behind = cards.filter { it.id != front.id }.take(2).reversed(); val order = behind + front
    val fan = remember { Animatable(if (reduce) 1f else 0f) }; LaunchedEffect(Unit) { fan.animateTo(1f, KanzMotion.settle()) }
    var drag by remember { mutableFloatStateOf(0f) }
    val tilt by animateFloatAsState(if (front.status == CardStatus.FROZEN || reduce) 0f else (drag / 60f).coerceIn(-4f, 4f), KanzMotion.press())
    val next = stringResource(Res.string.next_card); val frozenText = stringResource(Res.string.frozen)
    fun cycle() { val i = cards.indexOfFirst { it.id == front.id }; onFront(cards[(i + 1) % cards.size].id) }
    Box(Modifier.fillMaxWidth().height((214 + 54 * behind.size).dp).pointerInput(cards, front.id) {
        if (cards.size > 1) detectVerticalDragGestures(onDragEnd = { if (kotlin.math.abs(drag) > 48.dp.toPx()) cycle(); drag = 0f }, onDragCancel = { drag = 0f }) { c, d -> c.consume(); drag += d }
    }.semantics { if (cards.size > 1) customActions = listOf(CustomAccessibilityAction(next) { cycle(); true }) }) {
        order.forEachIndexed { i, card -> key(card.id) {
            val depth = order.lastIndex - i; val spec = if (reduce) snap<Float>() else KanzMotion.settle()
            val y by animateFloatAsState(54f * i, spec); val inset by animateFloatAsState(11f * depth, spec)
            BankCard(card.color, cardName(card), card.last4, card.holder,
                Modifier.zIndex(i.toFloat()).padding(horizontal = inset.coerceAtLeast(0f).dp).graphicsLayer { translationY = (y * fan.value).dp.toPx(); if (depth == 0) { rotationX = tilt; cameraDistance = 14f * density } }.press(enabled = depth > 0, haptic = HapticFeedbackType.SegmentTick) { onFront(card.id) },
                (214 - 12 * depth).dp, frozen = card.status == CardStatus.FROZEN, frozenText = if (depth == 0) frozenText else "")
        } }
    }
}

// ---- 18 Limits ----

data class LimitsState(val card: CardDto? = null, val shopping: Money? = null, val cash: Money? = null, val problem: Problem? = null, val busy: Boolean = false)
sealed interface LimitsEvent { data class Shopping(val amount: Money) : LimitsEvent; data class Cash(val amount: Money) : LimitsEvent; data object SaveLimits : LimitsEvent; data class Change(val change: UpdateCardRequest) : LimitsEvent; data class Lost(val approval: Approval) : LimitsEvent }
sealed interface LimitsEffect { data class Saved(val undo: UpdateCardRequest) : LimitsEffect; data object Replaced : LimitsEffect }
class LimitsViewModel(private val id: String, private val cards: CardRepository) : ViewModel() {
    private val form = MutableStateFlow(LimitsState()); private val _effects = Channel<LimitsEffect>(Channel.BUFFERED); val effects = _effects.receiveAsFlow()
    val state: StateFlow<LimitsState> = combine(form, cards.cards.snapshot) { f, c -> f.copy(card = c?.value?.find { it.id == id }) }.stateIn(viewModelScope, SharingStarted.Eagerly, LimitsState())
    init { viewModelScope.launch { cards.cards.refresh() } }
    fun onEvent(event: LimitsEvent) { when (event) {
        is LimitsEvent.Shopping -> form.update { it.copy(shopping = event.amount) }; is LimitsEvent.Cash -> form.update { it.copy(cash = event.amount) }
        LimitsEvent.SaveLimits -> { val s = state.value; val card = s.card ?: return; val change = UpdateCardRequest(shoppingLimit = s.shopping?.takeIf { it != card.shoppingLimit }, cashLimit = s.cash?.takeIf { it != card.cashLimit }); if (change != UpdateCardRequest()) save(change, UpdateCardRequest(shoppingLimit = card.shoppingLimit, cashLimit = card.cashLimit)) }
        is LimitsEvent.Change -> save(event.change, null)
        is LimitsEvent.Lost -> { form.update { it.copy(busy = true, problem = null) }; viewModelScope.launch { val r = cards.reportLost(id, event.approval); form.update { it.copy(busy = false, problem = r.problemOrNull) }; r.onOk { _effects.send(LimitsEffect.Replaced) } } }
    } }
    private fun save(change: UpdateCardRequest, undo: UpdateCardRequest?) { viewModelScope.launch { val r = cards.update(id, change); form.update { it.copy(shopping = null, cash = null, problem = r.problemOrNull) }; if (r is Outcome.Ok && undo != null) _effects.send(LimitsEffect.Saved(undo)) } }
}

@Composable
fun LimitsScreen(route: Route.CardLimits, go: Navigator) {
    val vm = koinViewModel<LimitsViewModel> { parametersOf(route.id) }; val state by vm.state.collectAsStateWithLifecycle(); val on = vm::onEvent
    val messages = LocalMessages.current; val approver = LocalApprover.current; val scope = rememberCoroutineScope(); var asking by remember { mutableStateOf(false) }
    val saved = stringResource(Res.string.limit_saved); val undo = stringResource(Res.string.undo); val replaced = stringResource(Res.string.card_replaced)
    LaunchedEffect(Unit) { vm.effects.collect { when (it) { is LimitsEffect.Saved -> messages.show(saved, undo) { on(LimitsEvent.Change(it.undo)) }; LimitsEffect.Replaced -> { messages.show(replaced); go.back() } } } }
    StatusBarIcons(light = false)
    Page(top = { TopBar(stringResource(Res.string.limits_title), go::back) }, bottom = { ErrorPanel(problemText(state.problem)); KanzButton(stringResource(Res.string.report_lost), { asking = true }, look = ButtonLook.Peach, height = 54.dp, loading = state.busy) }) {
        val card = state.card ?: return@Page
        Row(Modifier.padding(top = 24.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            BankCard(card.color, "", card.last4, "", Modifier.width(150.dp), 96.dp, small = true, frozen = card.status == CardStatus.FROZEN)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { Text(cardName(card), style = Kanz.type.section); Text(stringResource(Res.string.card_expires, KanzMoney.ltr(card.expiry)), color = KanzColors.Subtle, style = Kanz.type.caption) }
        }
        SectionHeader(stringResource(Res.string.daily_limits), top = 18.dp)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LimitPanel(stringResource(Res.string.shopping_limit), state.shopping ?: card.shoppingLimit, 20_000, 500, { on(LimitsEvent.Shopping(it)) }) { on(LimitsEvent.SaveLimits) }
            LimitPanel(stringResource(Res.string.cash_limit), state.cash ?: card.cashLimit, 5_000, 100, { on(LimitsEvent.Cash(it)) }) { on(LimitsEvent.SaveLimits) }
        }
        SectionHeader(stringResource(Res.string.where_it_works), top = 18.dp)
        Rows {
            SwitchRow(stringResource(Res.string.use_online), stringResource(Res.string.use_online_text), card.online, { on(LimitsEvent.Change(UpdateCardRequest(online = it))) }, KanzIcon.Globe)
            SwitchRow(stringResource(Res.string.use_contactless), stringResource(Res.string.use_contactless_text), card.contactless, { on(LimitsEvent.Change(UpdateCardRequest(contactless = it))) }, KanzIcon.Wifi)
            SwitchRow(stringResource(Res.string.use_abroad), stringResource(Res.string.use_abroad_text), card.abroad, { on(LimitsEvent.Change(UpdateCardRequest(abroad = it))) }, KanzIcon.Plane)
            SwitchRow(stringResource(Res.string.use_cash), stringResource(Res.string.use_cash_text), card.cashMachine, { on(LimitsEvent.Change(UpdateCardRequest(cashMachine = it))) }, KanzIcon.Cash)
        }
    }
    if (asking) ConfirmSheet(stringResource(Res.string.report_lost_title), stringResource(Res.string.report_lost_text), stringResource(Res.string.report_lost), { asking = false; scope.launch { approver.ask()?.let { on(LimitsEvent.Lost(it)) } } }, { asking = false })
}
@Composable
private fun LimitPanel(label: String, amount: Money, max: Long, step: Long, onChange: (Money) -> Unit, onDone: () -> Unit) = Column(Modifier.fillMaxWidth().background(KanzColors.Mist, KanzShapes.Row).padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 8.dp), Arrangement.spacedBy(2.dp)) {
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Text(label, style = Kanz.type.label); Text(KanzMoney.format(amount, false), style = Kanz.type.label.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)) }
    KanzSlider(amount.halalas / 100, 0..max, step, { onChange(Money.riyals(it)) }, label, KanzMoney.format(amount, false), onFinished = onDone)
}

// ---- 19 New card ----

data class NewCardState(val name: String = "", val color: CardColor = CardColor.PALM, val limit: String = "", val holder: String = "", val busy: Boolean = false, val problem: Problem? = null) {
    val limitAmount get() = Money.parse(limit); val valid get() = name.isNotBlank() && (limit.isBlank() || limitAmount?.isPositive == true) && !busy
}
sealed interface NewCardEvent { data class Name(val text: String) : NewCardEvent; data class Color(val color: CardColor) : NewCardEvent; data class Limit(val text: String) : NewCardEvent; data object Create : NewCardEvent }
class NewCardViewModel(private val cards: CardRepository, session: SessionRepository) : ViewModel() {
    private val _state = MutableStateFlow(NewCardState(holder = session.state.value.userOrNull?.name.orEmpty())); val state = _state.asStateFlow(); private val done = Channel<Unit>(Channel.BUFFERED); val effects = done.receiveAsFlow()
    fun onEvent(event: NewCardEvent) { when (event) {
        is NewCardEvent.Name -> _state.update { it.copy(name = event.text) }; is NewCardEvent.Color -> _state.update { it.copy(color = event.color) }; is NewCardEvent.Limit -> _state.update { it.copy(limit = event.text.filter { c -> c.isDigit() || c == '.' }) }
        NewCardEvent.Create -> { val s = _state.value; if (!s.valid) return; _state.update { it.copy(busy = true, problem = null) }; viewModelScope.launch { val r = cards.create(s.name.trim(), s.color, s.limitAmount); _state.update { it.copy(busy = false, problem = r.problemOrNull) }; r.onOk { done.send(Unit) } } }
    } }
}
@Composable
fun NewCardScreen(go: Navigator) {
    val vm = koinViewModel<NewCardViewModel>(); val state by vm.state.collectAsStateWithLifecycle(); val on = vm::onEvent
    StatusBarIcons(light = false); LaunchedEffect(Unit) { vm.effects.collect { go.home(Tab.Cards) } }
    Page(top = { TopBar(stringResource(Res.string.new_card), go::back) }, bottom = { ErrorPanel(problemText(state.problem)); KanzButton(stringResource(Res.string.create_card), { on(NewCardEvent.Create) }, enabled = state.valid || state.busy, loading = state.busy) }) {
        BankCard(state.color, state.name.ifBlank { stringResource(Res.string.new_card_short) }, "••••", state.holder, Modifier.padding(top = 26.dp), wipeFrom = when (state.color) { CardColor.POMEGRANATE -> 0.27f; CardColor.PALM -> 0.5f; CardColor.SAFFRON -> 0.73f }.let { if (LocalLanguage.current == AppLanguage.Arabic) 1f - it else it })
        Row(Modifier.fillMaxWidth().padding(top = 26.dp), Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally)) { CardColor.entries.forEach { c ->
            val name = stringResource(when (c) { CardColor.POMEGRANATE -> Res.string.color_pomegranate; CardColor.PALM -> Res.string.color_palm; CardColor.SAFFRON -> Res.string.color_saffron })
            Box(Modifier.size(72.dp).press(role = Role.RadioButton, haptic = HapticFeedbackType.SegmentTick) { on(NewCardEvent.Color(c)) }.border(3.dp, if (c == state.color) KanzColors.Ink else Color.Transparent, KanzShapes.arch(72.dp)).padding(8.dp).semantics { selected = c == state.color; contentDescription = name }) {
                val inner = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomStart = 15.dp, bottomEnd = 15.dp); Box(Modifier.fillMaxSize().graphicsLayer { shape = inner; clip = true }.cardBackground(c))
            }
        } }
        Column(Modifier.padding(top = 28.dp), Arrangement.spacedBy(20.dp)) {
            KanzField(stringResource(Res.string.card_name), state.name, { on(NewCardEvent.Name(it)) }, max = Rules.TITLE_MAX, capitalization = KeyboardCapitalization.Sentences)
            KanzField(stringResource(Res.string.monthly_limit), state.limit, { on(NewCardEvent.Limit(it)) }, prefix = KanzMoney.RIYAL, placeholder = stringResource(Res.string.optional), keyboard = KeyboardType.Decimal, ltr = true, max = 9, ime = ImeAction.Done, error = stringResource(Res.string.error_amount).takeIf { state.limit.isNotBlank() && state.limitAmount == null })
        }
        Tip(stringResource(Res.string.new_card_tip), Modifier.padding(top = 22.dp))
    }
}

// ---- Pay with a card (not in the handoff): shows limits and freezing at work ----

data class PurchaseState(val card: CardDto? = null, val merchant: String = "", val amount: String = "", val category: Category = Category.SHOPPING, val channel: PurchaseChannel = PurchaseChannel.ONLINE, val busy: Boolean = false, val problem: Problem? = null, val offline: Boolean = false) {
    val money get() = Money.parse(amount); val valid get() = merchant.isNotBlank() && money?.isPositive == true && card != null
}
sealed interface PurchaseEvent { data class Merchant(val text: String) : PurchaseEvent; data class Amount(val text: String) : PurchaseEvent; data class Pick(val category: Category) : PurchaseEvent; data class How(val channel: PurchaseChannel) : PurchaseEvent; data class Pay(val approval: Approval) : PurchaseEvent }
class PurchaseViewModel(private val id: String, private val cards: CardRepository, accounts: AccountRepository) : ViewModel() {
    private val form = MutableStateFlow(PurchaseState()); private val key = PaymentKey(); private val done = Channel<PaymentResult>(Channel.BUFFERED); val effects = done.receiveAsFlow()
    val state: StateFlow<PurchaseState> = combine(form, cards.cards.snapshot, accounts.connection) { f, c, n -> f.copy(card = c?.value?.find { it.id == id }, offline = n?.isConnection == true) }.stateIn(viewModelScope, SharingStarted.Eagerly, PurchaseState())
    fun onEvent(event: PurchaseEvent) { when (event) {
        is PurchaseEvent.Merchant -> form.update { it.copy(merchant = event.text) }; is PurchaseEvent.Amount -> form.update { it.copy(amount = event.text.filter { c -> c.isDigit() || c == '.' }) }
        is PurchaseEvent.Pick -> form.update { it.copy(category = event.category) }; is PurchaseEvent.How -> form.update { it.copy(channel = event.channel) }
        is PurchaseEvent.Pay -> { val s = state.value; val money = s.money ?: return; if (!s.valid || form.value.busy) return; form.update { it.copy(busy = true, problem = null) }
            viewModelScope.launch { val r = cards.purchase(id, PurchaseRequest(s.merchant.trim(), money, s.category, s.channel, key.of(s.merchant.trim(), money, s.category, s.channel), event.approval)); form.update { it.copy(busy = false, problem = r.problemOrNull) }; r.onOk { key.finished(); done.send(it) } } }
    } }
}
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PurchaseScreen(route: Route.CardPurchase, go: Navigator) {
    val vm = koinViewModel<PurchaseViewModel> { parametersOf(route.id) }; val state by vm.state.collectAsStateWithLifecycle(); val on = vm::onEvent
    StatusBarIcons(light = false); LaunchedEffect(Unit) { vm.effects.collect { go.finish(it.toDone()) } }
    Page(top = { TopBar(stringResource(Res.string.purchase_title), go::back) }, bottom = { ErrorPanel(problemText(state.problem, payment = true)); ApproveButton({ on(PurchaseEvent.Pay(it)) }, text = state.money?.takeIf { it.isPositive }?.let { stringResource(Res.string.pay_amount, KanzMoney.format(it)) } ?: stringResource(Res.string.pay), enabled = state.valid, busy = state.busy, offline = state.offline) }) {
        val card = state.card ?: return@Page
        Row(Modifier.padding(top = 24.dp, bottom = 24.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) { BankCard(card.color, "", card.last4, "", Modifier.width(150.dp), 96.dp, small = true, frozen = card.status == CardStatus.FROZEN); Text(cardName(card), style = Kanz.type.section) }
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            KanzField(stringResource(Res.string.merchant), state.merchant, { on(PurchaseEvent.Merchant(it)) }, max = Rules.TITLE_MAX, capitalization = KeyboardCapitalization.Words)
            KanzField(stringResource(Res.string.amount), state.amount, { on(PurchaseEvent.Amount(it)) }, prefix = KanzMoney.RIYAL, keyboard = KeyboardType.Decimal, ltr = true, max = 10, ime = ImeAction.Done, error = stringResource(Res.string.error_amount).takeIf { state.money == null })
            ChipGroup(stringResource(Res.string.how_paid), PurchaseChannel.entries, state.channel, { stringResource(it.text) }) { on(PurchaseEvent.How(it)) }
            ChipGroup(stringResource(Res.string.category), Category.entries.filter { it.isSpending }, state.category, { stringResource(it.text) }) { on(PurchaseEvent.Pick(it)) }
        }
    }
}
