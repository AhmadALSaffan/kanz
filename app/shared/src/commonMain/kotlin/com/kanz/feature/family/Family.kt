package com.kanz.feature.family

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

// ---- 08 Family account ----

data class FamilyState(val load: Load<FamilyDto> = Load(), val userId: String? = null, val busy: Boolean = false, val problem: Problem? = null) {
    val summary get() = load.value?.summary; val isOwner get() = summary?.myRole == FamilyRole.OWNER; val canSpend get() = summary != null && summary?.myRole != FamilyRole.VIEW
}
sealed interface FamilyEvent { data object Refresh : FamilyEvent; data object Tick : FamilyEvent; data class Create(val name: String) : FamilyEvent; data class Add(val kanzId: String, val role: FamilyRole) : FamilyEvent; data class SetRole(val member: PersonDto, val role: FamilyRole) : FamilyEvent; data class Remove(val userId: String) : FamilyEvent }
sealed interface FamilyEffect { data object Added : FamilyEffect; data object Left : FamilyEffect }
class FamilyViewModel(private val accounts: AccountRepository, session: SessionRepository) : ViewModel() {
    private val family = Loader(accounts.family, viewModelScope); private val form = MutableStateFlow(FamilyState()); private val _effects = Channel<FamilyEffect>(Channel.BUFFERED); val effects = _effects.receiveAsFlow()
    val state: StateFlow<FamilyState> = combine(form, family.state, session.state) { f, l, s -> f.copy(load = l, userId = s.userOrNull?.id) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), FamilyState())
    fun onEvent(event: FamilyEvent) { when (event) {
        FamilyEvent.Refresh -> family.refresh(); FamilyEvent.Tick -> family.tick()
        is FamilyEvent.Create -> work { accounts.createFamily(event.name.trim()) }
        is FamilyEvent.Add -> work { accounts.addMember(event.kanzId, event.role).also { it.onOk { _effects.send(FamilyEffect.Added) } } }
        is FamilyEvent.SetRole -> work { accounts.setRole(event.member, event.role) }
        is FamilyEvent.Remove -> { val mine = event.userId == state.value.userId; work { accounts.removeMember(event.userId).also { it.onOk { if (mine) _effects.send(FamilyEffect.Left) } } } }
    } }
    private fun work(run: suspend () -> Outcome<Unit>) { if (form.value.busy) return; form.update { it.copy(busy = true, problem = null) }; viewModelScope.launch { val r = run(); form.update { it.copy(busy = false, problem = r.problemOrNull) }; if (r is Outcome.Ok) accounts.home.refresh() } }
}

@Composable
fun FamilyScreen(go: Navigator) {
    val vm = koinViewModel<FamilyViewModel>(); val state by vm.state.collectAsStateWithLifecycle(); val on = vm::onEvent; StatusBarIcons(light = true); RefreshWhileVisible { on(FamilyEvent.Tick) }
    val s = state.summary
    Column(Modifier.fillMaxSize().background(Color.White).verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().becomes("family").clip(KanzShapes.HeroBottom).kanzPalm().starPattern(412.dp, 0.dp, (-40).dp, 0.09f).topInset().padding(horizontal = 20.dp).padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            TopBar(s?.let { accountName(it.account) } ?: stringResource(Res.string.family_account), go::back, dark = true) { if (s != null) RoundButton(KanzIcon.Settings, stringResource(Res.string.family_settings), { go.to(Route.FamilySettings) }, back = Color.White.copy(alpha = 0.14f), front = Color.White) }
            if (s != null) {
                Text(stringResource(Res.string.shared_balance), Modifier.padding(top = 22.dp), KanzColors.Mint, style = Kanz.type.label); RollingAmount(s.account.balance, Kanz.type.amountLarge, color = Color.White)
                if (state.canSpend) Row(Modifier.fillMaxWidth().padding(top = 18.dp)) {
                    FamilyAction(KanzIcon.Add, stringResource(Res.string.add_money)) { go.to(Route.AddMoney(s.account.id)) }; FamilyAction(KanzIcon.Send, stringResource(Res.string.send)) { go.to(Route.Send(s.account.id)) }; FamilyAction(KanzIcon.Bill, stringResource(Res.string.pay_bills)) { go.to(Route.Bills(fromAccountId = s.account.id)) }
                }
            }
        }
        Column(Modifier.padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 24.dp + bottomInset())) {
            LoadContent(state.load, { on(FamilyEvent.Refresh) }) { data ->
                val family = data.summary
                if (family == null) NewFamily(state, on)
                else Column {
                    SectionHeader(stringResource(Res.string.members), action = stringResource(Res.string.add_member).takeIf { state.isOwner }, onAction = { go.to(Route.FamilySettings) }, top = 0.dp)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { family.members.chunked(3).forEach { row -> Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { m -> Column(Modifier.weight(1f).background(KanzColors.Mist, KanzShapes.Tile).padding(horizontal = 6.dp, vertical = 14.dp).semantics(mergeDescendants = true) { }, Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
                            if (m.isMe) MyAvatar(m.person.name, size = 46.dp) else Avatar(m.person.name, Tone.of(m.person.userId), size = 46.dp); Text(if (m.isMe) stringResource(Res.string.you) else firstName(m.person.name), style = Kanz.type.label.copy(fontWeight = FontWeight.Medium), maxLines = 1, overflow = TextOverflow.Ellipsis); Text(stringResource(m.role.text), color = KanzColors.Subtle, style = Kanz.type.small)
                        } }
                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                    } } }
                    val month = data.recent.filter { it.at.localDate().toString().take(7) == today().toString().take(7) }; val shown = month.ifEmpty { data.recent }
                    SectionHeader(if (month.isEmpty()) stringResource(Res.string.recent_activity) else monthName(today().toString().take(7)), action = stringResource(Res.string.see_all).takeIf { data.recent.isNotEmpty() }, onAction = { go.to(Route.Activity(accountId = family.account.id)) }, top = 10.dp)
                    if (data.recent.isEmpty()) EmptyState(KanzIcon.Clock, stringResource(Res.string.empty_activity), stringResource(Res.string.empty_activity_text))
                    else Rows { shown.forEachIndexed { i, t -> key(t.id) {
                        val mine = family.members.find { it.isMe }?.person?.name; val who = if (t.byName == null || t.byName == mine) stringResource(Res.string.you) else firstName(t.byName!!)
                        ListRow(transactionTitle(t), stringResource(Res.string.list_two, who, dayLabel(t.at.localDate())), Modifier.appear(i), { go.to(t.toRoute()) }, { TransactionTile(t) }) { SignedAmount(t.amount) }
                    } } }
                }
            }
        }
    }
}
@Composable
private fun RowScope.FamilyAction(icon: KanzIcon, text: String, onClick: () -> Unit) = Column(Modifier.weight(1f).press(onDark = true, onClick = onClick), Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) { ArchTile(icon, Tone.OnDark, size = 62.dp); Text(text, color = Color.White, style = Kanz.type.caption) }

@Composable
private fun NewFamily(state: FamilyState, on: (FamilyEvent) -> Unit) = Column {
    var name by rememberSaveable { mutableStateOf("") }
    EmptyState(KanzIcon.People, stringResource(Res.string.family_empty), stringResource(Res.string.family_empty_text))
    KanzField(stringResource(Res.string.biller_name), name, { name = it }, placeholder = stringResource(Res.string.family_account), max = Rules.TITLE_MAX, ime = ImeAction.Done, capitalization = KeyboardCapitalization.Sentences)
    ErrorPanel(problemText(state.problem), Modifier.padding(top = 14.dp)); Spacer(Modifier.height(20.dp)); KanzButton(stringResource(Res.string.family_create), { on(FamilyEvent.Create(name)) }, look = ButtonLook.Palm, loading = state.busy)
}

// ---- Settings (not in the handoff) ----

@Composable
fun FamilySettingsScreen(go: Navigator) {
    val vm = koinViewModel<FamilyViewModel>(); val state by vm.state.collectAsStateWithLifecycle(); val on = vm::onEvent; var adding by remember { mutableStateOf(false) }; var chosen by remember { mutableStateOf<MemberDto?>(null) }; var leaving by remember { mutableStateOf(false) }
    StatusBarIcons(light = false); RefreshOnResume { on(FamilyEvent.Refresh) }; LaunchedEffect(Unit) { vm.effects.collect { when (it) { FamilyEffect.Added -> adding = false; FamilyEffect.Left -> go.home(Tab.Home) } } }
    val s = state.summary
    Page(top = { TopBar(stringResource(Res.string.family_settings), go::back) }, bottom = if (s == null) null else { {
        if (state.isOwner) KanzButton(stringResource(Res.string.add_member), { adding = true }, look = ButtonLook.Palm, icon = KanzIcon.Add) else KanzButton(stringResource(Res.string.leave_family), { leaving = true }, look = ButtonLook.Peach)
    } }) {
        if (s == null) { PlaceholderRows(3, Modifier.padding(top = 24.dp)); return@Page }
        if (!adding) ErrorPanel(problemText(state.problem), Modifier.padding(top = 14.dp))
        SectionHeader(stringResource(Res.string.members))
        Rows { s.members.forEach { m -> ListRow(if (m.isMe) stringResource(Res.string.you) else m.person.name, stringResource(m.role.text), onClick = if (state.isOwner && !m.isMe) ({ chosen = m }) else null, leading = { Avatar(m.person.name, if (m.isMe) Tone.Saffron else Tone.of(m.person.userId)) }) { if (state.isOwner && !m.isMe) RowChevron() } } }
    }
    if (adding) { var id by remember { mutableStateOf("") }; var role by remember { mutableStateOf(FamilyRole.FULL) }
        KanzSheet({ adding = false }, stringResource(Res.string.add_member), stringResource(Res.string.new_recipient_text)) { Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            KanzField(stringResource(Res.string.kanz_id), id, { v -> id = v.uppercase().filter { it.isLetterOrDigit() }.take(10) }, error = stringResource(Res.string.error_kanz_id).takeIf { !Rules.isKanzId(id) }, capitalization = KeyboardCapitalization.Characters, ltr = true, ime = ImeAction.Done)
            RoleChoice(role) { role = it }; ErrorPanel(problemText(state.problem)); KanzButton(stringResource(Res.string.add_member), { on(FamilyEvent.Add(id, role)) }, look = ButtonLook.Palm, enabled = Rules.isKanzId(id), loading = state.busy)
        } }
    }
    chosen?.let { m -> var role by remember(m) { mutableStateOf(m.role) }
        KanzSheet({ chosen = null }, m.person.name) { Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            RoleChoice(role) { role = it }; KanzButton(stringResource(Res.string.save), { on(FamilyEvent.SetRole(m.person, role)); chosen = null }, look = ButtonLook.Palm, enabled = role != m.role); KanzButton(stringResource(Res.string.remove_member), { on(FamilyEvent.Remove(m.person.userId)); chosen = null }, look = ButtonLook.Peach)
        } }
    }
    if (leaving) ConfirmSheet(stringResource(Res.string.leave_family), stringResource(Res.string.family_empty_text), stringResource(Res.string.leave_family), { leaving = false; state.userId?.let { on(FamilyEvent.Remove(it)) } }, { leaving = false })
}
@Composable
private fun RoleChoice(role: FamilyRole, onChange: (FamilyRole) -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    listOf(FamilyRole.FULL to Res.string.role_full_text, FamilyRole.VIEW to Res.string.role_view_text).forEach { (r, about) -> ChoiceCard(r == role, { onChange(r) }, color = KanzColors.Palm) { Column(Modifier.weight(1f), Arrangement.spacedBy(3.dp)) { Text(stringResource(r.text), style = Kanz.type.bodyStrong); Text(stringResource(about), color = KanzColors.Subtle, style = Kanz.type.small) }; ArchCheck(r == role, KanzColors.Palm) } }
}
