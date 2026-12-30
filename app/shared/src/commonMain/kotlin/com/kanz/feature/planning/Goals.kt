package com.kanz.feature.planning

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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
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
import com.kanz.feature.home.AmountSheet
import com.kanz.feature.home.AmountStepper
import com.kanz.navigation.*
import com.kanz.platform.StatusBarIcons
import com.kanz.resources.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

// ---- 31 Goals ----

data class GoalsState(val load: Load<List<GoalDto>> = Load()) { val saved get() = Money(load.value.orEmpty().sumOf { it.saved.halalas }) }
class GoalsViewModel(planning: PlanningRepository) : ViewModel() {
    private val goals = Loader(planning.goals, viewModelScope); val state: StateFlow<GoalsState> = goals.state.map(::GoalsState).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GoalsState()); fun refresh() = goals.refresh()
}
@Composable
fun GoalsScreen(go: Navigator) {
    val vm = koinViewModel<GoalsViewModel>(); val state by vm.state.collectAsStateWithLifecycle(); StatusBarIcons(light = false); RefreshOnResume(vm::refresh)
    Page(top = { TopBar(stringResource(Res.string.savings_goals), go::back) { RoundButton(KanzIcon.Add, stringResource(Res.string.new_goal), { go.to(Route.EditGoal()) }) } }, bottom = { KanzButton(stringResource(Res.string.start_new_goal), { go.to(Route.EditGoal()) }, look = ButtonLook.Ink, icon = KanzIcon.Add) }) {
        LoadContent(state.load, vm::refresh) { goals ->
            if (goals.isEmpty()) EmptyState(KanzIcon.Lock, stringResource(Res.string.what_saving), stringResource(Res.string.empty_goals_text))
            else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(Res.string.saved_so_far), Modifier.padding(top = 22.dp), KanzColors.Subtle, style = Kanz.type.label); RollingAmount(state.saved, Kanz.type.amountLarge, decimals = state.saved.halalas % 100 != 0L)
                Column(Modifier.padding(top = 20.dp), Arrangement.spacedBy(12.dp)) { goals.chunked(2).forEach { row -> Row(Modifier.height(IntrinsicSize.Min), Arrangement.spacedBy(12.dp)) { row.forEach { g -> GoalCard(g, Modifier.weight(1f)) { go.to(Route.Goal(g.id, g.photo.name)) } }; if (row.size == 1) Spacer(Modifier.weight(1f)) } } }
            }
        }
    }
}
@Composable
private fun GoalCard(g: GoalDto, modifier: Modifier, onClick: () -> Unit) = Column(modifier.fillMaxHeight().press(onClick = onClick).background(KanzColors.Mist, RoundedCornerShape(topStart = 90.dp, topEnd = 90.dp, bottomStart = 30.dp, bottomEnd = 30.dp)).padding(start = 12.dp, end = 12.dp, top = 18.dp, bottom = 16.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
    GoalImage(g.photo, 104.dp, Modifier.travels("goal-${g.id}"), 118.dp, animate = true)
    Column(verticalArrangement = Arrangement.spacedBy(3.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(g.name, style = Kanz.type.button, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(if (g.saved >= g.target) stringResource(Res.string.goal_done) else stringResource(Res.string.amount_of, shortMoney(g.saved), KanzMoney.short(g.target)), color = KanzColors.Subtle, style = Kanz.type.small, textAlign = TextAlign.Center)
    }
    Spacer(Modifier.weight(1f)); ProgressBar((g.saved.halalas.toFloat() / g.target.halalas).coerceAtMost(1f), Modifier.padding(horizontal = 8.dp))
}

// ---- 32 One goal ----

data class GoalState(val goal: GoalDto? = null, val history: List<TransactionDto>? = null, val problem: Problem? = null, val busy: Boolean = false)
sealed interface GoalEvent { data object Refresh : GoalEvent; data class AutoSave(val on: Boolean) : GoalEvent; data object Delete : GoalEvent }
class GoalViewModel(private val id: String, private val planning: PlanningRepository) : ViewModel() {
    private val form = MutableStateFlow(GoalState()); private val deleted = Channel<Unit>(Channel.BUFFERED); val effects = deleted.receiveAsFlow()
    val state: StateFlow<GoalState> = combine(form, planning.goals.snapshot) { f, g -> f.copy(goal = f.goal ?: g?.value?.find { it.id == id }) }.stateIn(viewModelScope, SharingStarted.Eagerly, GoalState())
    fun onEvent(event: GoalEvent) { when (event) {
        GoalEvent.Refresh -> viewModelScope.launch { val r = planning.goal(id); form.update { it.copy(goal = r.valueOrNull?.goal ?: it.goal, history = r.valueOrNull?.history ?: it.history, problem = r.problemOrNull) } }
        is GoalEvent.AutoSave -> work { planning.setAutoSave(id, event.on).also { r -> r.onOk { g -> form.update { it.copy(goal = g) } } } }
        GoalEvent.Delete -> work { planning.deleteGoal(id).also { it.onOk { deleted.send(Unit) } } }
    } }
    private fun work(run: suspend () -> Outcome<*>) { if (form.value.busy) return; form.update { it.copy(busy = true, problem = null) }; viewModelScope.launch { val r = run(); form.update { it.copy(busy = false, problem = r.problemOrNull) } } }
}

@Composable
fun GoalScreen(route: Route.Goal, go: Navigator) {
    val vm = koinViewModel<GoalViewModel> { parametersOf(route.id) }; val state by vm.state.collectAsStateWithLifecycle(); val on = vm::onEvent; val scroll = rememberScrollState(); val g = state.goal
    var menu by remember { mutableStateOf(false) }; var deleting by remember { mutableStateOf(false) }; val photo = g?.photo ?: GoalPhoto.entries.find { it.name == route.photo } ?: GoalPhoto.NONE
    StatusBarIcons(light = false); RefreshOnResume { on(GoalEvent.Refresh) }; LaunchedEffect(Unit) { vm.effects.collect { go.back() } }
    Box(Modifier.fillMaxSize().background(Color.White)) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).verticalScroll(scroll)) {
                // The photo moves at half the speed of the page.
                Box(Modifier.fillMaxWidth().height(400.dp).travels("goal-${route.id}").clip(KanzShapes.HeroBottom).background(if (photo == GoalPhoto.TRIP) Color(0xFF8FB2D4) else KanzColors.Mint)) {
                    val image = if (photo == GoalPhoto.TRIP) Res.drawable.goal_alula_hero else photo.image
                    if (image != null) Image(painterResource(image), null, Modifier.fillMaxSize().graphicsLayer { translationY = scroll.value / 2f }, contentScale = androidx.compose.ui.layout.ContentScale.Crop)
                    else Box(Modifier.fillMaxSize().starPattern(300.dp, 56.dp, 50.dp, 0.5f))
                }
                if (g == null) { if (state.problem != null) ProblemState(state.problem!!, { on(GoalEvent.Refresh) }) else PlaceholderRows(3, Modifier.padding(20.dp)); return@Column }
                val done = g.saved >= g.target; val burst = remember { Animatable(0f) }; val reduce = LocalReduceMotion.current; LaunchedEffect(done) { if (done && !reduce) burst.animateTo(1f, tween(900, easing = KanzMotion.Decelerate)) }
                Column(Modifier.fillMaxWidth().offset(y = (-62).dp).padding(horizontal = 20.dp).graphicsLayer { clip = true; shape = KanzShapes.NavBar }.background(Color.White).then(if (done) Modifier.starPattern(300.dp, 36.dp, (-60).dp, 0.5f * (1f - burst.value), KanzColors.Saffron) { burst.value } else Modifier).border(1.dp, KanzColors.Line, KanzShapes.NavBar).padding(22.dp)) {
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp)) { Box(Modifier.weight(1f).alignByBaseline()) { RollingAmount(g.saved, Kanz.type.amountMedium.copy(fontSize = 32.sp, lineHeight = 44.sp), decimals = g.saved.halalas % 100 != 0L) }; Text(stringResource(Res.string.amount_of, "", KanzMoney.format(g.target, false)).trim(), Modifier.alignByBaseline(), KanzColors.Subtle, style = Kanz.type.label) }
                    ProgressBar((g.saved.halalas.toFloat() / g.target.halalas).coerceAtMost(1f), Modifier.padding(top = 10.dp), 12.dp, track = KanzColors.Line)
                    Text(if (done) stringResource(Res.string.goal_reached) else g.expected?.let { stringResource(Res.string.on_track, longDate(it)) } ?: stringResource(Res.string.no_date_yet), Modifier.padding(top = 12.dp), KanzColors.Subtle, style = Kanz.type.label)
                }
                Column(Modifier.offset(y = (-62).dp).padding(horizontal = 20.dp).padding(top = 20.dp)) {
                    ErrorPanel(problemText(state.problem), Modifier.padding(bottom = 14.dp))
                    if (!done) SwitchRow(stringResource(Res.string.save_monthly, KanzMoney.format(g.monthly, g.monthly.halalas % 100 != 0L)), stringResource(Res.string.save_monthly_text, "${g.saveDay ?: today().day}"), g.autoSave, { on(GoalEvent.AutoSave(it)) }, enabled = !state.busy)
                    SectionHeader(stringResource(Res.string.history), top = 8.dp); val history = state.history
                    if (history == null) PlaceholderRows(2) else if (history.isEmpty()) CenterText(stringResource(Res.string.empty_goal_history), modifier = Modifier.padding(vertical = 16.dp))
                    else Rows { history.forEach { t -> ListRow(stringResource(if (t.amount.halalas < 0) Res.string.withdrawal else if (t.detail == "AUTO") Res.string.monthly_saving else Res.string.deposit), dayLabel(t.at.localDate()), leading = { ArchTile(if (t.amount.halalas < 0) KanzIcon.Minus else KanzIcon.Add, if (t.amount.halalas < 0) Tone.Peach else Tone.Mint) }) { SignedAmount(t.amount) } } }
                }
            }
            if (g != null) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 24.dp + bottomInset()), Arrangement.spacedBy(10.dp)) {
                KanzButton(stringResource(Res.string.withdraw), { go.to(Route.MoveGoal(g.id, false)) }, Modifier.weight(1f), ButtonLook.Mist, enabled = g.saved.isPositive); KanzButton(stringResource(Res.string.add_money), { go.to(Route.MoveGoal(g.id, true)) }, Modifier.weight(1f))
            }
        }
        Row(Modifier.fillMaxWidth().topInset().padding(horizontal = 20.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            RoundButton(KanzIcon.Back, stringResource(Res.string.back), go::back, back = Color.White)
            Text(g?.name.orEmpty(), Modifier.weight(1f).padding(horizontal = 10.dp).graphicsLayer { alpha = (1f - scroll.value / 160f).coerceIn(0f, 1f) }.semantics { heading() }, KanzColors.Ink, style = Kanz.type.topBar, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
            RoundButton(KanzIcon.Settings, stringResource(Res.string.edit_goal), { menu = true }, back = Color.White)
        }
    }
    if (menu && g != null) KanzSheet({ menu = false }, g.name) { Rows { ListRow(stringResource(Res.string.edit_goal), null, onClick = { menu = false; go.to(Route.EditGoal(g.id)) }, leading = { ArchTile(KanzIcon.Settings, Tone.Mist) }) { RowChevron() }; ListRow(stringResource(Res.string.delete_goal), null, onClick = { menu = false; deleting = true }, leading = { ArchTile(KanzIcon.Delete, Tone.Peach) }) } }
    if (deleting) ConfirmSheet(stringResource(Res.string.delete_goal), stringResource(Res.string.err_goal), stringResource(Res.string.delete), { deleting = false; on(GoalEvent.Delete) }, { deleting = false })
}

// ---- 33 New goal ----

data class EditGoalState(val id: String? = null, val name: String = "", val photo: GoalPhoto = GoalPhoto.NONE, val target: Long = 5_000, val months: Long = 12, val busy: Boolean = false, val problem: Problem? = null) { val monthly get() = monthlySaving(Money.riyals(target), months.toInt()); val valid get() = name.isNotBlank() }
sealed interface EditGoalEvent { data class Edit(val change: (EditGoalState) -> EditGoalState) : EditGoalEvent; data object Save : EditGoalEvent }
class EditGoalViewModel(private val id: String?, private val planning: PlanningRepository) : ViewModel() {
    private val _state = MutableStateFlow(EditGoalState(id)); val state = _state.asStateFlow(); private val done = Channel<GoalDto>(Channel.BUFFERED); val effects = done.receiveAsFlow()
    init { if (id != null) viewModelScope.launch { planning.goals.snapshot.filterNotNull().first().value.find { it.id == id }?.let { g -> _state.value = EditGoalState(id, g.name, g.photo, g.target.halalas / 100, g.months.toLong()) } } }
    fun onEvent(event: EditGoalEvent) { when (event) {
        is EditGoalEvent.Edit -> _state.update(event.change)
        EditGoalEvent.Save -> { val s = _state.value; if (!s.valid || s.busy) return; _state.update { it.copy(busy = true, problem = null) }; viewModelScope.launch { val r = planning.saveGoal(id, SaveGoalRequest(s.name.trim(), s.photo, Money.riyals(s.target), s.months.toInt())); _state.update { it.copy(busy = false, problem = r.problemOrNull) }; r.onOk { done.send(it) } } }
    } }
}
@Composable
fun EditGoalScreen(route: Route.EditGoal, go: Navigator) {
    val vm = koinViewModel<EditGoalViewModel> { parametersOf(route.id) }; val state by vm.state.collectAsStateWithLifecycle(); fun edit(change: (EditGoalState) -> EditGoalState) = vm.onEvent(EditGoalEvent.Edit(change))
    var typing by remember { mutableStateOf(false) }
    StatusBarIcons(light = false); LaunchedEffect(Unit) { vm.effects.collect { if (route.id != null) go.back() else go.replace(Route.Goal(it.id, it.photo.name)) } }
    Page(top = { TopBar(stringResource(if (route.id == null) Res.string.new_goal else Res.string.edit_goal), go::back) }, bottom = { ErrorPanel(problemText(state.problem)); KanzButton(stringResource(if (route.id == null) Res.string.create_goal else Res.string.save), { vm.onEvent(EditGoalEvent.Save) }, enabled = state.valid, loading = state.busy) }) {
        Text(stringResource(Res.string.what_saving), Modifier.padding(top = 28.dp, bottom = 18.dp).semantics { heading() }, style = Kanz.type.title)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { GoalPhoto.entries.filter { it != GoalPhoto.NONE }.forEach { p ->
            val name = stringResource(when (p) { GoalPhoto.TRIP -> Res.string.photo_trip; GoalPhoto.LAPTOP -> Res.string.photo_laptop; GoalPhoto.EMERGENCY -> Res.string.photo_emergency; GoalPhoto.HOME -> Res.string.photo_home; GoalPhoto.NONE -> Res.string.photo_none }); val chosen = p == state.photo
            Box(Modifier.weight(1f).height(98.dp).press(role = Role.RadioButton, haptic = HapticFeedbackType.SegmentTick) { edit { it.copy(photo = if (chosen) GoalPhoto.NONE else p) } }.border(3.dp, if (chosen) KanzColors.Ink else Color.Transparent, RoundedCornerShape(topStart = 44.dp, topEnd = 44.dp, bottomStart = 24.dp, bottomEnd = 24.dp)).semantics { selected = chosen; contentDescription = name }, Alignment.Center) { GoalImage(p, 68.dp, height = 77.dp) }
        } }
        KanzField(stringResource(Res.string.goal_name), state.name, { v -> edit { it.copy(name = v) } }, Modifier.padding(top = 26.dp), max = Rules.TITLE_MAX, ime = ImeAction.Done, capitalization = KeyboardCapitalization.Sentences)
        Column(Modifier.fillMaxWidth().padding(top = 24.dp).background(KanzColors.Mist, KanzShapes.Panel).padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 10.dp), Arrangement.spacedBy(6.dp)) {
            val big = Kanz.type.section.copy(fontSize = 22.sp, lineHeight = 30.sp); val target = Money.riyals(state.target)
            Row(Modifier.fillMaxWidth().press { typing = true }, Arrangement.SpaceBetween, Alignment.CenterVertically) { Text(stringResource(Res.string.target), style = Kanz.type.label); Text(KanzMoney.format(target, false), style = big) }
            KanzSlider(state.target.coerceIn(1_000, 100_000), 1_000L..100_000L, 1_000, { v -> edit { it.copy(target = v) } }, stringResource(Res.string.target), KanzMoney.format(target, false))
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) { Text(stringResource(Res.string.months), style = Kanz.type.label); Text("${state.months}", style = big) }
            KanzSlider(state.months, 3L..60L, 1, { v -> edit { it.copy(months = v) } }, stringResource(Res.string.months), "${state.months}")
        }
        CenterText(stringResource(Res.string.each_month), Kanz.type.label, Modifier.padding(top = 26.dp))
        Box(Modifier.fillMaxWidth(), Alignment.Center) { RollingAmount(state.monthly, Kanz.type.amountLarge.copy(fontSize = 40.sp, lineHeight = 56.sp), decimals = state.monthly.halalas % 100 != 0L) }
    }
    if (typing) AmountSheet(Money.riyals(state.target), { typing = false }, stringResource(Res.string.target)) { m -> edit { it.copy(target = (m.halalas / 100).coerceAtLeast(1)) }; typing = false }
}

// ---- Money in and out of a goal ----

data class MoveGoalState(val goal: GoalDto? = null, val main: AccountDto? = null, val deposit: Boolean = true, val amount: Money = Money.ZERO, val busy: Boolean = false, val problem: Problem? = null, val offline: Boolean = false) { val available get() = if (deposit) main?.balance else goal?.saved; val tooMuch get() = available?.let { amount > it } == true }
sealed interface MoveGoalEvent { data class Amount(val amount: Money) : MoveGoalEvent; data class Confirm(val approval: Approval) : MoveGoalEvent }
class MoveGoalViewModel(private val id: String, private val deposit: Boolean, private val planning: PlanningRepository, accounts: AccountRepository) : ViewModel() {
    private val form = MutableStateFlow(MoveGoalState(deposit = deposit)); private val key = PaymentKey(); private val done = Channel<Unit>(Channel.BUFFERED); val effects = done.receiveAsFlow()
    val state: StateFlow<MoveGoalState> = combine(form, planning.goals.snapshot, accounts.home.snapshot, accounts.connection) { f, g, h, n -> f.copy(goal = g?.value?.find { it.id == id }, main = h?.value?.main, offline = n?.isConnection == true) }.stateIn(viewModelScope, SharingStarted.Eagerly, form.value)
    init { viewModelScope.launch { planning.goals.refresh() }; viewModelScope.launch { accounts.home.refresh() }; if (deposit) viewModelScope.launch { val g = planning.goals.snapshot.filterNotNull().first().value.find { it.id == id }; if (g != null && form.value.amount.isZero) form.update { it.copy(amount = g.monthly) } } }
    fun onEvent(event: MoveGoalEvent) { when (event) {
        is MoveGoalEvent.Amount -> form.update { it.copy(amount = event.amount, problem = null) }
        is MoveGoalEvent.Confirm -> { val amount = form.value.amount; if (form.value.busy) return; form.update { it.copy(busy = true, problem = null) }; viewModelScope.launch { val r = planning.moveGoal(id, deposit, amount, key.of(id, deposit, amount), event.approval); form.update { it.copy(busy = false, problem = r.problemOrNull) }; r.onOk { key.finished(); done.send(Unit) } } }
    } }
}
@Composable
fun MoveGoalScreen(route: Route.MoveGoal, go: Navigator) {
    val vm = koinViewModel<MoveGoalViewModel> { parametersOf(route.id, route.deposit) }; val state by vm.state.collectAsStateWithLifecycle(); StatusBarIcons(light = false); LaunchedEffect(Unit) { vm.effects.collect { go.back() } }
    Page(top = { TopBar(stringResource(if (route.deposit) Res.string.goal_deposit_title else Res.string.goal_withdraw_title, state.goal?.name.orEmpty()), go::back) }, bottom = { ErrorPanel(problemText(state.problem, payment = true)); ApproveButton({ vm.onEvent(MoveGoalEvent.Confirm(it)) }, enabled = state.amount.isPositive && !state.tooMuch && state.goal != null, busy = state.busy, offline = state.offline) }) {
        AmountStepper(state.amount, Money.riyals(50), { vm.onEvent(MoveGoalEvent.Amount(it)) }, Modifier.padding(top = 26.dp))
        state.available?.let { a -> CenterText(if (state.tooMuch) stringResource(Res.string.err_funds, KanzMoney.format(a)) else stringResource(Res.string.available, money(a)), Kanz.type.caption, Modifier.padding(top = 14.dp), if (state.tooMuch) KanzColors.Pomegranate else KanzColors.Subtle) }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp), Arrangement.spacedBy(8.dp)) { (if (route.deposit) listOf(100L, 250, 500, 1_000).map(Money::riyals) else listOfNotNull(state.goal?.saved?.takeIf { it.isPositive })).forEach { m -> Chip(KanzMoney.short(m), state.amount == m, { vm.onEvent(MoveGoalEvent.Amount(m)) }, Modifier.weight(1f), 46.dp) } }
        Column(Modifier.padding(top = 26.dp), Arrangement.spacedBy(16.dp)) {
            val main = state.main?.let { accountName(it) }.orEmpty(); val goal = state.goal?.name.orEmpty()
            FactRow(stringResource(Res.string.from), if (route.deposit) main else goal); FactRow(stringResource(Res.string.to), if (route.deposit) goal else main); FactRow(stringResource(Res.string.fee), stringResource(Res.string.free))
        }
    }
}
