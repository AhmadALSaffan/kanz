package com.kanz.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel
import org.koin.core.parameter.parametersOf

data class ActivityState(val filter: ActivityFilter = ActivityFilter(), val items: List<TransactionDto>? = null, val hasMore: Boolean = false, val loadingMore: Boolean = false, val problem: Problem? = null, val exporting: Boolean = false, val isFamily: Boolean = false) {
    val isFiltered get() = filter.query.isNotBlank() || filter.direction != Direction.ALL || filter.category != null || filter.month != null
    /** Newest first, one group for each day. */
    val days get() = items.orEmpty().groupBy { it.at.localDate() }.toList()
}
sealed interface ActivityEvent { data class Query(val text: String) : ActivityEvent; data class Show(val direction: Direction) : ActivityEvent; data object More : ActivityEvent; data object Refresh : ActivityEvent; data object ClearFilters : ActivityEvent; data object Export : ActivityEvent }

class ActivityViewModel(start: ActivityFilter, private val accounts: AccountRepository, private val sharing: Sharing) : ViewModel() {
    private val _state = MutableStateFlow(ActivityState(start)); val state: StateFlow<ActivityState> = _state.asStateFlow()
    private var cursor: String? = null; private var job: Job? = null
    init {
        // Typing waits 300 ms, so one search does not become ten requests.
        viewModelScope.launch { _state.map { it.filter }.distinctUntilChanged().debounce { if (it.query.isEmpty()) 0 else 300 }.collect { load() } }
        viewModelScope.launch { accounts.changes.collect { load() } }
        viewModelScope.launch { accounts.home.snapshot.collect { h -> _state.update { it.copy(isFamily = h?.value?.family?.account?.id == start.accountId && start.accountId != null) } } }
    }
    fun onEvent(event: ActivityEvent) { when (event) {
        is ActivityEvent.Query -> _state.update { it.copy(filter = it.filter.copy(query = event.text)) }
        is ActivityEvent.Show -> _state.update { it.copy(filter = it.filter.copy(direction = event.direction)) }
        ActivityEvent.ClearFilters -> _state.update { it.copy(filter = ActivityFilter(accountId = it.filter.accountId, cardId = it.filter.cardId)) }
        ActivityEvent.Refresh -> load()
        ActivityEvent.More -> more()
        ActivityEvent.Export -> if (!_state.value.exporting) viewModelScope.launch {
            _state.update { it.copy(exporting = true) }
            val r = accounts.export(_state.value.filter); r.onOk { sharing.file("kanz.csv", "text/csv", it) }
            _state.update { it.copy(exporting = false, problem = r.problemOrNull) }
        }
    } }
    private fun load() { job?.cancel(); job = viewModelScope.launch { when (val r = accounts.activity(_state.value.filter, null)) { is Outcome.Ok -> { cursor = r.value.nextCursor; _state.update { it.copy(items = r.value.items, hasMore = cursor != null, problem = null, loadingMore = false) } }; is Outcome.Failed -> _state.update { it.copy(problem = r.problem, loadingMore = false) } } } }
    private fun more() { val next = cursor ?: return; if (_state.value.loadingMore) return
        _state.update { it.copy(loadingMore = true) }
        job = viewModelScope.launch { val r = accounts.activity(_state.value.filter, next); r.onOk { p -> cursor = p.nextCursor; _state.update { s -> s.copy(items = (s.items.orEmpty() + p.items).distinctBy { it.id }, hasMore = p.nextCursor != null) } }; _state.update { it.copy(loadingMore = false, problem = r.problemOrNull) } }
    }
}

@Composable
fun ActivityScreen(route: Route.Activity, go: Navigator) {
    val vm = koinViewModel<ActivityViewModel> { parametersOf(ActivityFilter(route.accountId, route.cardId, route.category?.let { c -> Category.entries.find { it.name == c } }, month = route.month)) }
    val state by vm.state.collectAsStateWithLifecycle(); val on = vm::onEvent
    StatusBarIcons(light = false)
    val list = rememberLazyListState()
    val nearEnd by remember { derivedStateOf { val i = list.layoutInfo; (i.visibleItemsInfo.lastOrNull()?.index ?: 0) >= i.totalItemsCount - 6 } }
    LaunchedEffect(nearEnd, state.hasMore, state.items?.size) { if (nearEnd && state.hasMore) on(ActivityEvent.More) }
    Column(Modifier.fillMaxSize().background(Color.White).topInset().imePadding()) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            TopBar(stringResource(Res.string.activity), go::back) { RoundButton(KanzIcon.Share, stringResource(Res.string.export), { on(ActivityEvent.Export) }) }
            SearchField(state.filter.query, { on(ActivityEvent.Query(it)) }, stringResource(Res.string.search_activity), Modifier.padding(top = 20.dp))
        }
        Row(Modifier.padding(top = 14.dp).horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp)) {
            Chip(stringResource(Res.string.filter_all), state.filter.direction == Direction.ALL && state.filter.category == null, { on(ActivityEvent.ClearFilters) })
            Chip(stringResource(Res.string.filter_out), state.filter.direction == Direction.OUT, { on(ActivityEvent.Show(Direction.OUT)) })
            Chip(stringResource(Res.string.filter_in), state.filter.direction == Direction.IN, { on(ActivityEvent.Show(Direction.IN)) })
            state.filter.category?.let { Chip(stringResource(it.text), true, { on(ActivityEvent.ClearFilters) }) }
            state.filter.month?.let { Chip(monthName(it), true, { on(ActivityEvent.ClearFilters) }) }
        }
        val items = state.items
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
            state.problem?.takeIf { items != null }?.let { p -> item("problem") { NoticePanel(problemText(p)!!, Modifier.padding(top = 14.dp), KanzIcon.Wifi) } }
            when {
                items == null && state.problem != null -> item { ProblemState(state.problem!!, { on(ActivityEvent.Refresh) }) }
                items == null -> item { PlaceholderRows(6, Modifier.padding(top = 24.dp)) }
                items.isEmpty() && state.isFiltered -> item { EmptyState(KanzIcon.Search, stringResource(Res.string.no_results, state.filter.query.ifBlank { state.filter.category?.let { stringResource(it.text) } ?: stringResource(Res.string.activity) }), stringResource(Res.string.no_results_text), button = stringResource(Res.string.clear_filters)) { on(ActivityEvent.ClearFilters) } }
                items.isEmpty() -> item { EmptyState(KanzIcon.Clock, stringResource(Res.string.empty_activity), stringResource(Res.string.empty_activity_text)) }
                else -> {
                    var index = 0
                    state.days.forEach { (day, rows) ->
                        item("day-$day") { Text(dayLabel(day), Modifier.padding(top = 18.dp, bottom = 12.dp).semantics { heading() }, KanzColors.Subtle, style = Kanz.type.caption) }
                        val first = index; index += rows.size
                        items(rows, { it.id }) { t -> val i = rows.indexOf(t)
                            ListRow(transactionTitle(t), stringResource(Res.string.list_two, if (state.isFamily && t.byName != null) firstName(t.byName!!) else stringResource(t.category.text), clockTime(t.at)), Modifier.animateItem().appear(first + i).padding(bottom = if (i == rows.lastIndex) 0.dp else 14.dp), { go.to(t.toRoute()) }, { TransactionTile(t) }) { SignedAmount(t.amount) }
                        }
                    }
                    if (state.loadingMore) item("more") { PlaceholderRows(2, Modifier.padding(top = 14.dp)) }
                }
            }
        }
        if (!items.isNullOrEmpty() && state.filter.accountId == null && state.filter.cardId == null && WindowInsets.ime.getBottom(LocalDensity.current) == 0) {
            val month = state.filter.month ?: today().toString().take(7)
            Row(Modifier.padding(horizontal = 20.dp).padding(top = 8.dp, bottom = 24.dp + bottomInset()).fillMaxWidth().press { go.home(Tab.Insights) }.background(KanzColors.Mist, KanzShapes.Card).padding(18.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
                KanzIcon(KanzIcon.Insights, size = 24.dp, tint = KanzColors.Pomegranate); Text(stringResource(Res.string.see_month, monthName(month)), Modifier.weight(1f), style = Kanz.type.label); KanzIcon(KanzIcon.Chevron, tint = KanzColors.Ink)
            }
        }
    }
}

/** One transaction in full (not in the handoff). */
@Composable
fun TransactionScreen(route: Route.Transaction, go: Navigator) {
    val t = remember(route.json) { fromRoute<TransactionDto>(route.json) }
    StatusBarIcons(light = false)
    Page(top = { TopBar(stringResource(Res.string.transaction), go::back) }) {
        Column(Modifier.fillMaxWidth().padding(top = 34.dp), Arrangement.spacedBy(6.dp), Alignment.CenterHorizontally) {
            when { t.kind == TxKind.TRANSFER -> Avatar(t.title, Tone.of(t.counterpartyId ?: t.title), size = 72.dp, fontSize = 22); t.icon != null -> ArchTile(t.icon!!.icon, t.icon!!.tone, size = 72.dp); else -> ArchTile(t.category.icon, t.category.tone, size = 72.dp) }
            CenterText(transactionTitle(t), Kanz.type.section, Modifier.padding(top = 10.dp), KanzColors.Ink)
            Text(if (LocalHideAmounts.current) money(t.amount) else KanzMoney.signed(t.amount), color = if (t.amount.isPositive) KanzColors.IncomeGreen else KanzColors.Ink, style = Kanz.type.amountMedium)
        }
        Column(Modifier.fillMaxWidth().padding(top = 26.dp).background(KanzColors.Mist, KanzShapes.Card).padding(horizontal = 22.dp, vertical = 24.dp), Arrangement.spacedBy(18.dp)) {
            FactRow(stringResource(Res.string.status), stringResource(Res.string.completed))
            FactRow(stringResource(Res.string.date), dateTime(t.at))
            FactRow(stringResource(Res.string.category), stringResource(t.category.text))
            if (t.kind == TxKind.PURCHASE) PurchaseChannel.entries.find { it.name == t.detail }?.let { FactRow(stringResource(Res.string.how_paid), stringResource(it.text)) }
            if (t.kind == TxKind.DOCUMENT || t.kind == TxKind.FINE) FactRow(stringResource(if (t.kind == TxKind.FINE) Res.string.place else Res.string.document_person), t.title)
            if (t.kind == TxKind.ABROAD) t.detail?.split(':')?.takeIf { it.size == 2 }?.let { (c, minor) -> FactRow(stringResource(Res.string.they_got), foreignAmount(minor.toLongOrNull() ?: 0, c)) }
            t.byName?.let { FactRow(stringResource(Res.string.paid_by), it) }
            t.note?.let { FactRow(stringResource(Res.string.note), it) }
            FactRow(stringResource(Res.string.reference), KanzMoney.ltr(t.reference))
        }
    }
}
