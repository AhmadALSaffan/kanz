package com.kanz

import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kanz.core.UpdateUserRequest
import com.kanz.designsystem.AppLanguage
import com.kanz.domain.*
import com.kanz.platform.PhoneReminder
import com.kanz.platform.PhoneReminders
import com.kanz.platform.setProcessLanguage
import com.kanz.resources.*
import com.kanz.designsystem.KanzMoney
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.getString

data class AppState(val ready: Boolean = false, val session: SessionState = SessionState.Loading, val settings: AppSettings = AppSettings("en"))
sealed interface AppEvent {
    data class Language(val language: AppLanguage) : AppEvent
    data object ToggleAmounts : AppEvent
    data object WentToBackground : AppEvent
    data object CameBack : AppEvent
}

/** What the whole app follows: who is signed in, the language, and locking after two minutes away. */
class AppViewModel(private val session: SessionRepository, private val settings: SettingsRepository, private val bills: BillRepository, private val reminders: PhoneReminders, photos: PhotoRepository, val approver: com.kanz.feature.common.Approver) : ViewModel() {
    private val ready = MutableStateFlow(false)
    val state: StateFlow<AppState> = combine(ready, session.state, settings.settings) { r, s, p -> AppState(r, s, p) }.stateIn(viewModelScope, SharingStarted.Eagerly, AppState())
    val photo: StateFlow<ImageBitmap?> = photos.photo.map { p -> p?.let { runCatching { it.decodeToImageBitmap() }.getOrNull() } }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private var leftAt: Instant? = null

    init {
        viewModelScope.launch {
            settings.load(); setProcessLanguage(settings.settings.value.language)
            if (settings.settings.value.hideOnOpen) settings.change { it.copy(hideAmounts = true) }
            session.start(); ready.value = true
        }
        // Reminders follow the saved bills, the language and the switch.
        viewModelScope.launch {
            combine(bills.billers.snapshot, settings.settings) { b, s -> b to s }.debounce(1_000).collect { (billers, s) ->
                if (!s.reminders || billers == null || !reminders.allowed()) reminders.plan(emptyList())
                else reminders.plan(reminders(billers.value, Clock.System.now()).map { PhoneReminder(it.id, getString(Res.string.notice_bill_due, it.name, getString(Res.string.tomorrow)), getString(Res.string.notice_bill_due_text, KanzMoney.format(it.amount)), it.at.toEpochMilliseconds()) })
            }
        }
    }

    fun onEvent(event: AppEvent) { when (event) {
        is AppEvent.Language -> viewModelScope.launch {
            setProcessLanguage(event.language.code); settings.change { it.copy(language = event.language.code) }
            // Emails from the server follow the same language.
            if (session.state.value is SessionState.Open) session.updateUser(UpdateUserRequest(language = event.language.code))
        }
        AppEvent.ToggleAmounts -> viewModelScope.launch { settings.change { it.copy(hideAmounts = !it.hideAmounts) } }
        AppEvent.WentToBackground -> leftAt = Clock.System.now()
        AppEvent.CameBack -> { if (leftAt?.let { Clock.System.now() - it > LOCK_AFTER } == true) session.lock(); leftAt = null }
    } }
    private companion object { val LOCK_AFTER = 2.minutes }
}
