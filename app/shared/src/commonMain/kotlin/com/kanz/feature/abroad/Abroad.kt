package com.kanz.feature.abroad

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.Dp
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
import com.kanz.feature.home.AmountSheet
import com.kanz.navigation.*
import com.kanz.platform.StatusBarIcons
import com.kanz.resources.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

// ---- 15 Send abroad ----

data class AbroadState(val rates: Load<RatesDto> = Load(), val recipients: List<AbroadRecipientDto>? = null, val recipientId: String? = null, val amount: Money = Money.riyals(1_000), val available: Money? = null) {
    val recipient get() = recipients?.let { all -> all.find { it.id == recipientId } ?: all.firstOrNull() }
    val rate get() = rates.value?.rates?.find { it.currency == recipient?.currency }
    val total get() = amount + Rules.abroadFee(amount)
    val tooMuch get() = available != null && total > available
    val canSend get() = amount.isPositive && !tooMuch && recipient != null && rate != null && rates.value?.usable == true && !rates.isOffline
}
sealed interface AbroadEvent { data object Refresh : AbroadEvent; data class Amount(val value: Money) : AbroadEvent; data class Choose(val id: String) : AbroadEvent; data class Delete(val id: String) : AbroadEvent }
class AbroadViewModel(private val transfers: TransferRepository, private val accounts: AccountRepository) : ViewModel() {
    private val rates = Loader(transfers.rates, viewModelScope); private val recipients = Loader(transfers.abroadRecipients, viewModelScope); private val form = MutableStateFlow(AbroadState())
    val state: StateFlow<AbroadState> = combine(form, rates.state, recipients.state, accounts.home.snapshot) { f, r, p, h -> f.copy(rates = r, recipients = p.value, available = h?.value?.main?.balance) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AbroadState())
    fun onEvent(event: AbroadEvent) { when (event) {
        AbroadEvent.Refresh -> { rates.refresh(); recipients.refresh(); viewModelScope.launch { accounts.home.refresh() } }
        is AbroadEvent.Amount -> form.update { it.copy(amount = event.value) }
        is AbroadEvent.Choose -> form.update { it.copy(recipientId = event.id) }
        is AbroadEvent.Delete -> viewModelScope.launch { transfers.removeAbroadRecipient(event.id) }
    } }
}

@Composable
private fun rateText(rate: RateDto): String { val digits = (rate.rateMicros % 1_000_000).toString().padStart(6, '0'); val short = if (rate.rateMicros >= 1_000_000) digits.take(2) else digits.take(4); return KanzMoney.ltr("${KanzMoney.RIYAL}${KanzMoney.NBSP}1 = ${rate.rateMicros / 1_000_000}.$short ${rate.currency}") }

@Composable
fun AbroadScreen(go: Navigator) {
    val vm = koinViewModel<AbroadViewModel>(); val state by vm.state.collectAsStateWithLifecycle(); val on = vm::onEvent
    StatusBarIcons(light = false); RefreshOnResume { on(AbroadEvent.Refresh) }
    var typing by remember { mutableStateOf(false) }; var choosing by remember { mutableStateOf(false) }
    val recipient = state.recipient; val rate = state.rate
    Page(top = { TopBar(stringResource(Res.string.send_abroad), go::back) }, bottom = {
        if (state.recipients != null) {
            if (recipient == null) KanzButton(stringResource(Res.string.add_recipient), { go.to(Route.NewAbroadRecipient) })
            else KanzButton(stringResource(Res.string.continue_), { go.to(Route.AbroadReview(recipient.id, state.amount.halalas, rate!!.rateMicros)) }, enabled = state.canSend)
        }
    }) {
        LoadContent(state.rates, { on(AbroadEvent.Refresh) }, Modifier.padding(top = 26.dp)) { rates -> Column {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AmountPanel(stringResource(Res.string.you_send), KanzMoney.short(state.amount), KanzMoney.RIYAL, KanzColors.Mist, KanzColors.Ink, KanzColors.Subtle, Color.White.copy(alpha = 0.9f), Modifier.press { typing = true })
                AmountPanel(recipient?.let { stringResource(Res.string.person_gets, firstName(it.name)) } ?: stringResource(Res.string.recipient_gets), if (rate != null) foreignNumber(Rules.convert(state.amount, rate.rateMicros), rate.currency) else "–", rate?.currency ?: "–", KanzColors.Palm, Color.White, KanzColors.Mint, Color.White.copy(alpha = 0.14f), flag = recipient?.country)
            }
            Text(stringResource(Res.string.slide_amount), Modifier.padding(top = 24.dp), KanzColors.Subtle, style = Kanz.type.caption)
            KanzSlider(state.amount.halalas.coerceIn(10_000, 500_000), 10_000L..500_000L, 5_000, { on(AbroadEvent.Amount(Money(it))) }, stringResource(Res.string.slide_amount), KanzMoney.format(state.amount))
            if (state.tooMuch) Text(stringResource(Res.string.err_funds, KanzMoney.format(state.available!!)), color = KanzColors.Pomegranate, style = Kanz.type.caption)
            Column(Modifier.padding(top = 18.dp), Arrangement.spacedBy(17.dp)) {
                if (rate != null) FactRow(stringResource(Res.string.exchange_rate), rateText(rate))
                FactRow(stringResource(Res.string.fee), KanzMoney.format(Rules.abroadFee(state.amount))); FactRow(stringResource(Res.string.total_from_account), KanzMoney.format(state.total)); FactRow(stringResource(Res.string.arrives), stringResource(Res.string.arrives_tomorrow))
            }
            rates.at?.let { at -> if (!rates.usable || state.rates.isOffline) NoticePanel(stringResource(Res.string.last_rate, dateTime(at)), Modifier.padding(top = 16.dp), KanzIcon.Clock) else Text(stringResource(Res.string.rate_time, dateTime(at)), Modifier.padding(top = 14.dp), KanzColors.Subtle, style = Kanz.type.small) }
            SectionHeader(stringResource(Res.string.recipient), action = if (recipient != null) stringResource(Res.string.change) else null, onAction = { choosing = true }, top = 16.dp)
            if (recipient != null) Box(Modifier.background(KanzColors.Mist, KanzShapes.Row).padding(14.dp)) { AbroadPerson(recipient, null) }
            else Text(stringResource(Res.string.empty_people_text), color = KanzColors.Subtle, style = Kanz.type.body)
        } }
    }
    if (typing) AmountSheet(state.amount, { typing = false }, stringResource(Res.string.you_send)) { on(AbroadEvent.Amount(it)); typing = false }
    if (choosing) KanzSheet({ choosing = false }, stringResource(Res.string.recipient)) { Rows {
        state.recipients.orEmpty().forEach { r -> Row(verticalAlignment = Alignment.CenterVertically) { Box(Modifier.weight(1f)) { AbroadPerson(r) { on(AbroadEvent.Choose(r.id)); choosing = false } }; RoundButton(KanzIcon.Delete, stringResource(Res.string.delete_recipient), { on(AbroadEvent.Delete(r.id)) }, back = Color.Transparent, front = KanzColors.Subtle) } }
        KanzButton(stringResource(Res.string.add_recipient), { choosing = false; go.to(Route.NewAbroadRecipient) }, look = ButtonLook.Mist, icon = KanzIcon.Add)
    } }
}
@Composable
private fun AbroadPerson(r: AbroadRecipientDto, onClick: (() -> Unit)?) = ListRow(r.name, stringResource(Res.string.bank_in, countryName(r.country)) + " " + KanzMoney.ltr("•• ${r.last4}"), onClick = onClick, leading = { AbroadAvatar(r) })
@Composable
private fun AbroadAvatar(r: AbroadRecipientDto, size: Dp = 44.dp, fontSize: Int = 14) = Box { Avatar(r.name, Tone.Ember, size = size, fontSize = fontSize); Flag(r.country, Modifier.align(Alignment.BottomEnd).offset(4.dp, 2.dp).background(Color.White, RoundedCornerShape(6.dp)).padding(2.dp), size * 0.46f) }
@Composable
private fun AmountPanel(label: String, amount: String, unit: String, back: Color, front: Color, soft: Color, chip: Color, modifier: Modifier = Modifier, flag: String? = null) = Row(modifier.fillMaxWidth().background(back, KanzShapes.Card).padding(20.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
    Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) { Text(label, color = soft, style = Kanz.type.caption, maxLines = 1); Text(KanzMoney.ltr(amount), color = front, style = Kanz.type.amountMedium.copy(lineHeight = 44.sp, fontSize = if (amount.length > 12) 26.sp else 34.sp), maxLines = 1) }
    Row(Modifier.height(44.dp).background(chip, RoundedCornerShape(22.dp)).padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) { flag?.let { Flag(it, width = 26.dp) }; Text(unit, color = front, style = Kanz.type.bodyStrong) }
}

// ---- New recipient abroad (not in the handoff) ----

data class NewAbroadState(val name: String = "", val country: String? = null, val countries: List<RateDto> = emptyList(), val busy: Boolean = false, val problem: Problem? = null) { val valid get() = Rules.isName(name) && country != null && !busy }
sealed interface NewAbroadEvent { data class Name(val text: String) : NewAbroadEvent; data class Country(val code: String) : NewAbroadEvent; data object Save : NewAbroadEvent }
class NewAbroadViewModel(private val transfers: TransferRepository) : ViewModel() {
    private val form = MutableStateFlow(NewAbroadState()); private val done = Channel<Unit>(Channel.BUFFERED); val effects = done.receiveAsFlow()
    val state: StateFlow<NewAbroadState> = combine(form, transfers.rates.snapshot) { f, r -> f.copy(countries = r?.value?.rates.orEmpty()) }.stateIn(viewModelScope, SharingStarted.Eagerly, NewAbroadState())
    init { viewModelScope.launch { transfers.rates.refresh() } }
    fun onEvent(event: NewAbroadEvent) { when (event) {
        is NewAbroadEvent.Name -> form.update { it.copy(name = event.text) }; is NewAbroadEvent.Country -> form.update { it.copy(country = event.code) }
        NewAbroadEvent.Save -> { val s = form.value; if (!s.valid) return; form.update { it.copy(busy = true, problem = null) }; viewModelScope.launch { val r = transfers.addAbroadRecipient(s.name.trim(), s.country!!); form.update { it.copy(busy = false, problem = r.problemOrNull) }; r.onOk { done.send(Unit) } } }
    } }
}
@Composable
fun NewAbroadScreen(go: Navigator) {
    val vm = koinViewModel<NewAbroadViewModel>(); val state by vm.state.collectAsStateWithLifecycle(); var choosing by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.effects.collect { go.back() } }
    Page(top = { TopBar(stringResource(Res.string.new_recipient), go::back) }, bottom = { ErrorPanel(problemText(state.problem)); KanzButton(stringResource(Res.string.add_recipient), { vm.onEvent(NewAbroadEvent.Save) }, enabled = state.valid || state.busy, loading = state.busy) }) {
        FormTitle(stringResource(Res.string.abroad_new_title), stringResource(Res.string.abroad_new_text))
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            KanzField(stringResource(Res.string.full_name), state.name, { vm.onEvent(NewAbroadEvent.Name(it)) }, error = stringResource(Res.string.error_name).takeIf { !Rules.isName(state.name) }, capitalization = KeyboardCapitalization.Words, max = Rules.NAME_MAX, ime = ImeAction.Done)
            PickerField(stringResource(Res.string.country), state.country?.let { countryName(it) }, stringResource(Res.string.choose_country), { choosing = true }, leading = state.country?.let { { Flag(it, width = 34.dp) } })
        }
    }
    if (choosing) CountrySheet(state.countries, state.country, { choosing = false }) { vm.onEvent(NewAbroadEvent.Country(it)); choosing = false }
}

// ---- Review ----

data class AbroadReviewState(val recipient: AbroadRecipientDto? = null, val from: AccountDto? = null, val rate: Long, val note: String = "", val busy: Boolean = false, val problem: Problem? = null, val offline: Boolean = false)
sealed interface AbroadReviewEvent { data class Note(val text: String) : AbroadReviewEvent; data class Confirm(val approval: Approval) : AbroadReviewEvent }
class AbroadReviewViewModel(private val route: Route.AbroadReview, accounts: AccountRepository, private val transfers: TransferRepository) : ViewModel() {
    private val form = MutableStateFlow(AbroadReviewState(rate = route.rateMicros)); private val key = PaymentKey()
    val state: StateFlow<AbroadReviewState> = combine(form, accounts.home.snapshot, transfers.abroadRecipients.snapshot, accounts.connection) { f, h, r, c -> f.copy(recipient = r?.value?.find { it.id == route.recipientId }, from = h?.value?.main, offline = c?.isConnection == true) }.stateIn(viewModelScope, SharingStarted.Eagerly, form.value)
    private val done = Channel<PaymentResult>(Channel.BUFFERED); val effects = done.receiveAsFlow()
    fun onEvent(event: AbroadReviewEvent) { when (event) {
        is AbroadReviewEvent.Note -> form.update { it.copy(note = event.text) }
        is AbroadReviewEvent.Confirm -> { val s = state.value; val from = s.from ?: return; if (form.value.busy) return; form.update { it.copy(busy = true, problem = null) }; val note = s.note.trim().ifEmpty { null }
            viewModelScope.launch {
                val r = transfers.sendAbroad(AbroadRequest(route.recipientId, Money(route.halalas), s.rate, from.id, note, key.of(route, s.rate, note), event.approval))
                // The rate moved: show the new one and let the person decide again.
                val fresh = ((r as? Outcome.Failed)?.problem as? Problem.Refused)?.error?.details?.get("rateMicros")?.toLongOrNull()
                form.update { it.copy(busy = false, problem = r.problemOrNull, rate = fresh ?: it.rate) }; r.onOk { key.finished(); done.send(it) }
            }
        }
    } }
}
@Composable
fun AbroadReviewScreen(route: Route.AbroadReview, go: Navigator) {
    val vm = koinViewModel<AbroadReviewViewModel> { parametersOf(route) }; val state by vm.state.collectAsStateWithLifecycle(); val amount = Money(route.halalas); val fee = Rules.abroadFee(amount)
    LaunchedEffect(Unit) { vm.effects.collect { go.finish(it.toReceipt()) } }
    Page(top = { TopBar(stringResource(Res.string.review_title), go::back) }, bottom = { ErrorPanel(problemText(state.problem, payment = true)); ApproveButton({ vm.onEvent(AbroadReviewEvent.Confirm(it)) }, enabled = state.from != null && state.recipient != null, busy = state.busy, offline = state.offline) }) {
        val r = state.recipient ?: return@Page
        Column(Modifier.fillMaxWidth().padding(top = 30.dp).background(KanzColors.Mist, KanzShapes.NavBar).padding(horizontal = 20.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            AbroadAvatar(r, 62.dp, 19)
            Text(stringResource(Res.string.sending_to, firstName(r.name)), Modifier.padding(top = 20.dp), KanzColors.Subtle, style = Kanz.type.label)
            Text(KanzMoney.format(amount), style = Kanz.type.amountLarge.copy(fontSize = 40.sp, lineHeight = 56.sp), maxLines = 1)
            Text(foreignAmount(Rules.convert(amount, state.rate), r.currency), color = KanzColors.IncomeGreen, style = Kanz.type.section)
        }
        Column(Modifier.padding(top = 28.dp), Arrangement.spacedBy(18.dp)) {
            FactRow(stringResource(Res.string.to), r.name); FactRow(stringResource(Res.string.bank), stringResource(Res.string.bank_in, countryName(r.country)) + " " + KanzMoney.ltr("•• ${r.last4}"))
            state.from?.let { FactRow(stringResource(Res.string.from), accountName(it) + (it.last4?.let { l -> " " + KanzMoney.ltr("•• $l") } ?: "")) }
            FactRow(stringResource(Res.string.exchange_rate), rateText(RateDto(r.currency, r.country, state.rate, 2))); FactRow(stringResource(Res.string.fee), KanzMoney.format(fee)); FactRow(stringResource(Res.string.total_from_account), KanzMoney.format(amount + fee)); FactRow(stringResource(Res.string.arrives), stringResource(Res.string.arrives_tomorrow))
        }
        KanzField(stringResource(Res.string.note_for, firstName(r.name)), state.note, { vm.onEvent(AbroadReviewEvent.Note(it)) }, Modifier.padding(top = 26.dp), placeholder = stringResource(Res.string.optional), max = Rules.NOTE_MAX, ime = ImeAction.Done, capitalization = KeyboardCapitalization.Sentences)
        NoticePanel(stringResource(Res.string.instant_warning), Modifier.padding(top = 20.dp))
    }
}
