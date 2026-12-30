package com.kanz.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kanz.core.*
import com.kanz.designsystem.*
import com.kanz.domain.*
import com.kanz.feature.common.*
import com.kanz.navigation.*
import com.kanz.resources.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

data class AddMoneyState(val amount: Money = Money.riyals(1_000), val ask: Boolean = false, val account: AccountDto? = null, val busy: Boolean = false, val problem: Problem? = null, val offline: Boolean = false)
sealed interface AddMoneyEvent { data class Amount(val value: Money) : AddMoneyEvent; data class Ask(val on: Boolean) : AddMoneyEvent; data class Confirm(val approval: Approval) : AddMoneyEvent }

class AddMoneyViewModel(private val accountId: String?, private val accounts: AccountRepository) : ViewModel() {
    private val form = MutableStateFlow(AddMoneyState())
    val state: StateFlow<AddMoneyState> = combine(form, accounts.home.snapshot, accounts.connection) { f, h, c ->
        f.copy(account = listOfNotNull(h?.value?.main, h?.value?.family?.account).let { all -> all.find { it.id == accountId } ?: all.firstOrNull() }, offline = c?.isConnection == true)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, AddMoneyState())
    private val done = Channel<PaymentResult>(Channel.BUFFERED); val effects = done.receiveAsFlow()
    private val key = PaymentKey()
    init { viewModelScope.launch { accounts.home.refresh() } }
    fun onEvent(event: AddMoneyEvent) { when (event) {
        is AddMoneyEvent.Amount -> form.update { it.copy(amount = event.value.coerceIn(Money.ZERO, Money.riyals(100_000)), problem = null) }
        is AddMoneyEvent.Ask -> form.update { it.copy(ask = event.on) }
        is AddMoneyEvent.Confirm -> { val account = state.value.account ?: return; if (form.value.busy) return
            form.update { it.copy(busy = true, problem = null) }
            viewModelScope.launch { val amount = form.value.amount; val r = accounts.addMoney(amount, account.id, key.of(amount, account.id), event.approval); form.update { it.copy(busy = false, problem = r.problemOrNull) }; r.onOk { key.finished(); done.send(it) } }
        }
    } }
}

/** Amount with a minus and a plus arch. Tapping the number opens a field to type it. */
@Composable
fun AmountStepper(amount: Money, step: Money, onChange: (Money) -> Unit, modifier: Modifier = Modifier) {
    var typing by remember { mutableStateOf(false) }
    Row(modifier.fillMaxWidth().background(KanzColors.Mist, androidx.compose.foundation.shape.RoundedCornerShape(36.dp)).padding(horizontal = 18.dp, vertical = 30.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        StepButton(KanzIcon.Minus, stringResource(Res.string.less)) { onChange(if (amount > step) amount - step else Money.ZERO) }
        Box(Modifier.weight(1f).press { typing = true }, Alignment.Center) {
            val long = KanzMoney.short(amount).length > 6
            RollingAmount(amount, Kanz.type.amountHome.copy(fontSize = (if (long) 36 else 48).sp, lineHeight = 62.sp), signStyle = Kanz.type.amountHome.copy(fontSize = (if (long) 27 else 36).sp, fontWeight = FontWeight.Medium), decimals = amount.halalas % 100 != 0L)
        }
        StepButton(KanzIcon.Add, stringResource(Res.string.more)) { onChange(amount + step) }
    }
    if (typing) AmountSheet(amount, { typing = false }) { onChange(it); typing = false }
}
@Composable
private fun StepButton(icon: KanzIcon, label: String, onClick: () -> Unit) = Box(Modifier.size(54.dp).press(onClick = onClick).background(androidx.compose.ui.graphics.Color.White, KanzShapes.arch(54.dp)).semantics { contentDescription = label }, Alignment.Center) { KanzIcon(icon, size = 22.dp) }

/** Types an exact amount where a slider or a stepper is only a shortcut. */
@Composable
fun AmountSheet(start: Money, onDismiss: () -> Unit, title: String = stringResource(Res.string.amount), onDone: (Money) -> Unit) {
    var text by remember { mutableStateOf(if (start.isZero) "" else AmountInput.of(start)) }; val value = Money.parse(text)
    val focus = remember { FocusRequester() }
    KanzSheet(onDismiss, title) {
        LaunchedEffect(Unit) { delay(250); runCatching { focus.requestFocus() } } // after the sheet has come up
        KanzField(stringResource(Res.string.amount), text, { new -> text = new.filter { it.isDigit() || it == '.' } }, Modifier.focusRequester(focus), prefix = KanzMoney.RIYAL, keyboard = KeyboardType.Decimal, ltr = true, max = 10, selectOnFocus = true, error = stringResource(Res.string.error_amount).takeIf { value == null })
        Spacer(Modifier.height(20.dp)); KanzButton(stringResource(Res.string.done), { value?.let(onDone) }, look = ButtonLook.Ink, enabled = value != null)
    }
}

/** The round mark at the end of a choice card. */
@Composable
fun RadioMark(selected: Boolean, color: androidx.compose.ui.graphics.Color = KanzColors.Pomegranate) = Box(Modifier.size(24.dp).border(if (selected) 7.dp else 2.dp, if (selected) color else KanzColors.ControlOutline, androidx.compose.foundation.shape.CircleShape))

@Composable
fun AddMoneyScreen(route: Route.AddMoney, go: Navigator) {
    val vm = koinViewModel<AddMoneyViewModel> { parametersOf(route.accountId) }; val state by vm.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.effects.collect { go.finish(it.toDone(moneyAdded = true)) } }
    Page(top = { TopBar(stringResource(Res.string.add_money), go::back) }, bottom = {
        ErrorPanel(problemText(state.problem, payment = true))
        if (state.ask) KanzButton(stringResource(Res.string.source_ask), { go.replace(Route.Split) })
        else ApproveButton({ vm.onEvent(AddMoneyEvent.Confirm(it)) }, text = stringResource(Res.string.add_money), enabled = state.amount.isPositive && state.account != null, busy = state.busy, offline = state.offline)
    }) {
        AmountStepper(state.amount, Money.riyals(100), { vm.onEvent(AddMoneyEvent.Amount(it)) }, Modifier.padding(top = 26.dp))
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.spacedBy(8.dp)) { listOf(500L, 1_000, 2_000, 5_000).forEach { v -> val m = Money.riyals(v); Chip(KanzMoney.number(m, false), state.amount == m, { vm.onEvent(AddMoneyEvent.Amount(m)) }, Modifier.weight(1f), 46.dp) } }
        SectionHeader(stringResource(Res.string.where_from), top = 22.dp)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SourceCard(KanzIcon.Cash, Tone.Mint, stringResource(Res.string.source_manual), stringResource(Res.string.source_manual_text), !state.ask) { vm.onEvent(AddMoneyEvent.Ask(false)) }
            SourceCard(KanzIcon.People, Tone.Saffron, stringResource(Res.string.source_ask), stringResource(Res.string.source_ask_text), state.ask) { vm.onEvent(AddMoneyEvent.Ask(true)) }
        }
        Column(Modifier.padding(top = 26.dp), Arrangement.spacedBy(16.dp)) {
            state.account?.let { FactRow(stringResource(Res.string.into), accountName(it) + (it.last4?.let { l -> " " + KanzMoney.ltr("•• $l") } ?: "")) }
            FactRow(stringResource(Res.string.fee), stringResource(Res.string.free))
            Text(stringResource(Res.string.add_money_text), color = KanzColors.Subtle, style = Kanz.type.caption)
        }
    }
}
@Composable
private fun SourceCard(icon: KanzIcon, tone: Tone, title: String, text: String, selected: Boolean, onClick: () -> Unit) = ChoiceCard(selected, onClick) {
    ArchTile(icon, tone, size = 48.dp); Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) { Text(title, style = Kanz.type.bodyStrong); Text(text, color = KanzColors.Subtle, style = Kanz.type.small) }; RadioMark(selected)
}
