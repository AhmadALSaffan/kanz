package com.kanz.feature.common

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.kanz.designsystem.*
import com.kanz.domain.*
import com.kanz.resources.*
import kotlin.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** What a screen knows about its data: the last saved value, its age, and what went wrong with the latest refresh. */
data class Load<out T>(val value: T? = null, val at: Instant? = null, val problem: Problem? = null) {
    val isLoading get() = value == null && problem == null
    val isOffline get() = problem?.isConnection == true
}

/** Joins a feed with the result of its refreshes, for a ViewModel. */
class Loader<T>(private val feed: Feed<T>, private val scope: CoroutineScope) {
    private val problem = MutableStateFlow<Problem?>(null)
    val state: StateFlow<Load<T>> = combine(feed.snapshot, problem) { s, p -> Load(s?.value, s?.at, p) }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), Load())
    private var ticking: Job? = null
    fun refresh() { scope.launch { problem.value = feed.refresh() } }
    /** For repeated refreshes: does nothing while the last one is still waiting, so a slow network gets no queue. */
    fun tick() { if (ticking?.isActive != true) ticking = scope.launch { problem.value = feed.refresh() } }
}

/** Fresh data every time the screen comes to the front. */
@Composable
fun RefreshOnResume(refresh: () -> Unit) = LifecycleResumeEffect(Unit) { refresh(); onPauseOrDispose { } }

/** For balances: new money shows up by itself. Stops as soon as the screen is left or the app goes to the background. */
@Composable
fun RefreshWhileVisible(everyMillis: Long = 5_000, refresh: () -> Unit) {
    val scope = rememberCoroutineScope(); val latest by rememberUpdatedState(refresh)
    LifecycleResumeEffect(Unit) { val job = scope.launch { while (true) { latest(); delay(everyMillis) } }; onPauseOrDispose { job.cancel() } }
}

/** Shows saved data at once, placeholders only after 150 ms, and a clear message when there is nothing to show. */
@Composable
fun <T : Any> LoadContent(load: Load<T>, onRetry: () -> Unit, modifier: Modifier = Modifier, placeholder: @Composable () -> Unit = { PlaceholderRows(5, Modifier.padding(top = 20.dp)) }, content: @Composable (T) -> Unit) {
    val phase = when { load.value != null -> 2; load.problem != null -> 1; else -> 0 }
    AnimatedContent(phase, modifier, transitionSpec = { fadeIn(tween(KanzMotion.Base)) togetherWith fadeOut(tween(KanzMotion.Fast)) }) { p ->
        when (p) {
            2 -> { var last by remember { mutableStateOf(load.value) }; load.value?.let { last = it }; last?.let { v -> Column { OfflineNote(load); content(v) } } }
            1 -> ProblemState(load.problem ?: Problem.Unknown, onRetry)
            else -> { var show by remember { mutableStateOf(false) }; LaunchedEffect(Unit) { kotlinx.coroutines.delay(150); show = true }; if (show) placeholder() }
        }
    }
}

/** Above saved data while the server cannot be reached. */
@Composable
fun OfflineNote(load: Load<*>, modifier: Modifier = Modifier) {
    val at = load.at
    if (load.isOffline && at != null) Row(
        modifier.fillMaxWidth().padding(bottom = 14.dp).background(KanzColors.Peach, KanzShapes.Field).padding(14.dp).semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        KanzIcon(KanzIcon.Clock, tint = KanzColors.Pomegranate)
        Column(Modifier.weight(1f)) {
            Text(stringResource(if (load.problem == Problem.PhoneOffline) Res.string.phone_offline else Res.string.server_off), color = KanzColors.Deep, style = Kanz.type.small)
            Text(stringResource(Res.string.last_updated, dateTime(at)), color = KanzColors.Subtle, style = Kanz.type.small)
        }
    }
}

@Composable
fun ProblemState(problem: Problem, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    val offline = problem == Problem.PhoneOffline
    EmptyState(
        if (problem.isConnection) KanzIcon.Wifi else KanzIcon.Shield,
        stringResource(if (offline) Res.string.phone_offline_title else if (problem == Problem.ServerOff) Res.string.server_off_title else Res.string.err_general),
        if (offline) stringResource(Res.string.phone_offline_first) else if (problem == Problem.ServerOff) stringResource(Res.string.server_off) else stringResource(Res.string.err_not_saved),
        modifier, stringResource(Res.string.retry), onRetry,
    )
}
