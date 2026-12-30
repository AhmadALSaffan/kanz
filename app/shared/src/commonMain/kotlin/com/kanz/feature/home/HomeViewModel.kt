package com.kanz.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kanz.core.*
import com.kanz.domain.*
import com.kanz.feature.common.Load
import com.kanz.feature.common.Loader
import kotlinx.coroutines.flow.*

data class HomeState(val load: Load<HomeDto> = Load(), val user: UserDto? = null, val last4: String? = null) { val goals get() = load.value?.goals?.let(::goalsForHome).orEmpty() }
sealed interface HomeEvent { data object Refresh : HomeEvent; data object Tick : HomeEvent; data class BalanceShown(val amount: Money) : HomeEvent; data object IntroDone : HomeEvent }

class HomeViewModel(accounts: AccountRepository, session: SessionRepository) : ViewModel() {
    private val home = Loader(accounts.home, viewModelScope)
    val state: StateFlow<HomeState> = combine(home.state, session.state) { h, s -> HomeState(h, s.userOrNull, h.value?.main?.last4) }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeState())
    /** What the person saw last. Coming back from a payment, the balance rolls from here. */
    var seen: Money? = null; private set
    var introDone = false; private set
    fun onEvent(event: HomeEvent) { when (event) { HomeEvent.Refresh -> home.refresh(); HomeEvent.Tick -> home.tick(); is HomeEvent.BalanceShown -> seen = event.amount; HomeEvent.IntroDone -> introDone = true } }
}
