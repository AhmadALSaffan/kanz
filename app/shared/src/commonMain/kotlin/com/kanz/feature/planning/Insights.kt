package com.kanz.feature.planning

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
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kanz.core.*
import com.kanz.designsystem.*
import com.kanz.domain.*
import com.kanz.feature.common.*
import com.kanz.navigation.*
import com.kanz.platform.StatusBarIcons
import com.kanz.resources.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

// ---- 29 Insights ----

data class InsightsState(val load: Load<InsightsDto> = Load(), val picked: String? = null) {
    val months get() = load.value?.months.orEmpty().takeLast(6)
    val month get() = months.find { it.month == picked } ?: months.lastOrNull()
    val isEmpty get() = months.all { it.total.isZero }
}
sealed interface InsightsEvent { data object Refresh : InsightsEvent; data class Month(val month: String) : InsightsEvent }
class InsightsViewModel(planning: PlanningRepository) : ViewModel() {
    private val insights = Loader(planning.insights, viewModelScope); private val picked = MutableStateFlow<String?>(null)
    val state: StateFlow<InsightsState> = combine(insights.state, picked, ::InsightsState).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InsightsState())
    fun onEvent(event: InsightsEvent) { when (event) { InsightsEvent.Refresh -> insights.refresh(); is InsightsEvent.Month -> picked.value = event.month } }
}

@Composable
fun InsightsScreen(go: Navigator) {
    val vm = koinViewModel<InsightsViewModel>(); val state by vm.state.collectAsStateWithLifecycle(); StatusBarIcons(light = true); RefreshOnResume { vm.onEvent(InsightsEvent.Refresh) }
    val month = state.month
    Column(Modifier.fillMaxSize().background(Color.White).verticalScroll(rememberScrollState())) {
        Column(Modifier.fillMaxWidth().clip(KanzShapes.HeroBottom).kanzInsights().topInset().padding(horizontal = 20.dp).padding(bottom = 20.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                Text(stringResource(Res.string.insights), Modifier.semantics { heading() }, Color.White, style = Kanz.type.tabTitle)
                Box(Modifier.heightIn(min = 44.dp).press(onDark = true) { go.to(Route.Budgets) }.background(Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp)).padding(horizontal = 18.dp), Alignment.Center) { Text(stringResource(Res.string.budgets), color = Color.White, style = Kanz.type.label) }
            }
            Text(stringResource(Res.string.spent_month, month?.let { monthShort(it.month) } ?: monthShort(today().toString().take(7))), Modifier.padding(top = 18.dp), Color.White, style = Kanz.type.label)
            RollingAmount(month?.total ?: Money.ZERO, Kanz.type.amountLarge, decimals = false, color = Color.White)
            if (state.months.isNotEmpty()) BarChart(state.months.map { Bar(monthShort(it.month), it.total.halalas, "${monthName(it.month)}, ${KanzMoney.format(it.total, false)}") }, state.months.indexOf(month), { vm.onEvent(InsightsEvent.Month(state.months[it].month)) }, KanzColors.Saffron, KanzColors.ChartRestOnDark, Color.White, Color(0xFFF3DDD9), Modifier.padding(top = 12.dp), 148.dp)
            else Spacer(Modifier.height(190.dp))
        }
        Column(Modifier.padding(horizontal = 20.dp).padding(top = 14.dp, bottom = BottomBarSpace + bottomInset())) {
            LoadContent(state.load, { vm.onEvent(InsightsEvent.Refresh) }) {
                if (state.isEmpty) EmptyState(KanzIcon.Insights, stringResource(Res.string.empty_insights), stringResource(Res.string.empty_insights_text), button = stringResource(Res.string.add_money)) { go.to(Route.AddMoney()) }
                else AnimatedContent(month, transitionSpec = { fadeIn(tween(KanzMotion.Base)) togetherWith fadeOut(tween(KanzMotion.Fast)) }) { m -> if (m != null) Column {
                    SectionHeader(stringResource(Res.string.top_categories, monthName(m.month)), top = 0.dp)
                    if (m.categories.isEmpty()) CenterText(stringResource(Res.string.nothing_spent), modifier = Modifier.padding(vertical = 24.dp))
                    val top = m.categories.maxOfOrNull { it.total.halalas }?.coerceAtLeast(1) ?: 1
                    Rows { m.categories.sortedByDescending { it.total }.forEach { c -> Row(Modifier.fillMaxWidth().press { go.to(Route.Activity(category = c.category.name, month = m.month)) }.semantics(mergeDescendants = true) { }, Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                        ArchTile(c.category.icon, Tone.Peach)
                        Column(Modifier.weight(1f), Arrangement.spacedBy(8.dp)) { Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) { Text(stringResource(c.category.text), style = Kanz.type.bodyStrong); AmountText(c.total, decimals = false) }; ProgressBar(c.total.halalas.toFloat() / top, track = Color.Transparent) }
                    } } }
                } }
            }
        }
    }
}

// ---- 30 Budgets ----

data class BudgetsState(val load: Load<BudgetsDto> = Load()) {
    val budgets get() = load.value?.budgets.orEmpty(); val limit get() = Money(budgets.sumOf { it.limit.halalas }); val spent get() = Money(budgets.sumOf { it.spent.halalas })
}
class BudgetsViewModel(planning: PlanningRepository) : ViewModel() {
    private val budgets = Loader(planning.budgets, viewModelScope); val state: StateFlow<BudgetsState> = budgets.state.map(::BudgetsState).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BudgetsState()); fun refresh() = budgets.refresh()
}
@Composable
fun BudgetsScreen(go: Navigator) {
    val vm = koinViewModel<BudgetsViewModel>(); val state by vm.state.collectAsStateWithLifecycle(); StatusBarIcons(light = false); RefreshOnResume(vm::refresh)
    Page(top = { TopBar(stringResource(Res.string.budgets), go::back) { RoundButton(KanzIcon.Add, stringResource(Res.string.new_budget), { go.to(Route.EditBudget()) }) } }) {
        LoadContent(state.load, vm::refresh) { data ->
            if (state.budgets.isEmpty()) EmptyState(KanzIcon.Insights, stringResource(Res.string.empty_budgets), stringResource(Res.string.empty_budgets_text), button = stringResource(Res.string.new_budget)) { go.to(Route.EditBudget()) }
            else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val left = state.limit - state.spent; val over = left.halalas < 0; val fraction = if (state.limit.isZero) 0f else state.spent.halalas.toFloat() / state.limit.halalas
                Box(Modifier.fillMaxWidth().padding(top = 26.dp), Alignment.BottomCenter) {
                    BudgetArc(fraction, over, stringResource(Res.string.used_percent, (fraction * 100).toInt().toString()))
                    Column(Modifier.padding(bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) { Text(stringResource(if (over) Res.string.over_budget else Res.string.left_to_spend), color = KanzColors.Subtle, style = Kanz.type.caption); RollingAmount(if (over) -left else left, Kanz.type.amountMedium, decimals = false, color = if (over) KanzColors.Pomegranate else KanzColors.Ink) }
                }
                CenterText(pluralStringResource(Res.plurals.budget_days, data.daysLeft, data.daysLeft), Kanz.type.label)
                Column(Modifier.padding(top = 24.dp), Arrangement.spacedBy(10.dp)) { state.budgets.forEachIndexed { i, b -> key(b.category) { BudgetCard(b, Modifier.appear(i)) { go.to(Route.EditBudget(b.category.name)) } } } }
            }
        }
    }
}
@Composable
private fun BudgetCard(b: BudgetDto, modifier: Modifier, onClick: () -> Unit) {
    val over = b.spent > b.limit; val back by animateColorAsState(if (over) KanzColors.Peach else KanzColors.Mist, tween(KanzMotion.Base)); val left = b.limit - b.spent
    Column(modifier.fillMaxWidth().press(onClick = onClick).background(back, KanzShapes.Card).padding(16.dp), Arrangement.spacedBy(12.dp)) {
        ListRow(stringResource(b.category.text), stringResource(Res.string.amount_of, money(b.spent, false), money(b.limit, false)), leading = { ArchTile(b.category.icon, if (over) Tone.White else Tone.WhiteInk) }) { Text(if (over) stringResource(Res.string.over_amount, money(-left, false)) else stringResource(Res.string.left_amount, money(left, false)), color = if (over) KanzColors.Pomegranate else KanzColors.Ink, style = Kanz.type.bodyStrong) }
        ProgressBar((b.spent.halalas.toFloat() / b.limit.halalas.coerceAtLeast(1)).coerceAtMost(1f), height = 10.dp, color = if (over) KanzColors.Pomegranate else KanzColors.Palm, track = if (over) KanzColors.TrackOver else KanzColors.TrackNeutral)
    }
}

// ---- New or changed budget (not in the handoff) ----

data class EditBudgetState(val category: Category? = null, val isNew: Boolean = true, val limit: String = "", val taken: Set<Category> = emptySet(), val suggestions: List<CategoryTotal> = emptyList(), val busy: Boolean = false, val problem: Problem? = null) { val money get() = Money.parse(limit); val valid get() = category != null && money?.isPositive == true }
sealed interface EditBudgetEvent { data class Pick(val category: Category) : EditBudgetEvent; data class Limit(val text: String) : EditBudgetEvent; data object Save : EditBudgetEvent; data object Delete : EditBudgetEvent }
class EditBudgetViewModel(category: String?, private val planning: PlanningRepository) : ViewModel() {
    private val start = Category.entries.find { it.name == category }; private val _state = MutableStateFlow(EditBudgetState(start, start == null)); val state = _state.asStateFlow(); private val done = Channel<Unit>(Channel.BUFFERED); val effects = done.receiveAsFlow()
    init { viewModelScope.launch { val all = planning.budgets.snapshot.filterNotNull().first().value; _state.update { s -> s.copy(limit = all.budgets.find { it.category == start }?.let { AmountInput.of(it.limit) }.orEmpty(), taken = all.budgets.map { it.category }.toSet(), suggestions = all.suggestions) } } }
    fun onEvent(event: EditBudgetEvent) { val s = _state.value; when (event) {
        is EditBudgetEvent.Pick -> _state.update { it.copy(category = event.category) }; is EditBudgetEvent.Limit -> _state.update { it.copy(limit = event.text) }
        EditBudgetEvent.Save -> if (s.valid) work { planning.setBudget(s.category!!, s.money!!) }
        EditBudgetEvent.Delete -> start?.let { c -> work { planning.deleteBudget(c) } }
    } }
    private fun work(run: suspend () -> Outcome<Unit>) { if (_state.value.busy) return; _state.update { it.copy(busy = true, problem = null) }; viewModelScope.launch { val r = run(); _state.update { it.copy(busy = false, problem = r.problemOrNull) }; r.onOk { done.send(Unit) } } }
}
@Composable
fun EditBudgetScreen(route: Route.EditBudget, go: Navigator) {
    val vm = koinViewModel<EditBudgetViewModel> { parametersOf(route.category) }; val state by vm.state.collectAsStateWithLifecycle(); val on = vm::onEvent; StatusBarIcons(light = false); LaunchedEffect(Unit) { vm.effects.collect { go.back() } }
    Page(top = { TopBar(stringResource(if (state.isNew) Res.string.new_budget else Res.string.edit_budget), go::back) { if (!state.isNew) RoundButton(KanzIcon.Delete, stringResource(Res.string.delete), { on(EditBudgetEvent.Delete) }) } }, bottom = { ErrorPanel(problemText(state.problem)); KanzButton(stringResource(Res.string.save), { on(EditBudgetEvent.Save) }, enabled = state.valid, loading = state.busy) }) {
        Column(Modifier.padding(top = 24.dp), Arrangement.spacedBy(20.dp)) {
            val c = state.category
            if (!state.isNew && c != null) ListRow(stringResource(c.text), null, leading = { ArchTile(c.icon, c.tone) })
            else {
                val ideas = state.suggestions.filter { it.category !in state.taken }
                if (ideas.isNotEmpty()) Column { SectionHeader(stringResource(Res.string.suggested), top = 0.dp); Rows { ideas.take(3).forEach { i -> ListRow(stringResource(i.category.text), stringResource(Res.string.suggested_text, KanzMoney.format(i.total, false)), onClick = { on(EditBudgetEvent.Pick(i.category)); on(EditBudgetEvent.Limit(AmountInput.of(Money.riyals((i.total.halalas + 99) / 100)))) }, leading = { ArchTile(i.category.icon, i.category.tone) }) { if (i.category == c) KanzIcon(KanzIcon.Check, tint = KanzColors.Palm) else RowChevron() } } } }
                ChipGroup(stringResource(Res.string.category), Category.entries.filter { it.isSpending && it !in state.taken }, c, { stringResource(it.text) }) { on(EditBudgetEvent.Pick(it)) }
            }
            AmountField(stringResource(Res.string.limit_month), state.limit, ime = ImeAction.Done) { on(EditBudgetEvent.Limit(it)) }
        }
    }
}
