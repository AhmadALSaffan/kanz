package com.kanz

import com.kanz.core.*
import com.kanz.data.KanzJson
import com.kanz.domain.*
import com.kanz.feature.transfers.*
import com.kanz.navigation.Route
import io.ktor.http.HttpStatusCode
import kotlin.test.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import kotlinx.io.IOException

class ReviewTest {
    private val dispatcher = UnconfinedTestDispatcher()
    @BeforeTest fun before() = Dispatchers.setMain(dispatcher)
    @AfterTest fun after() = Dispatchers.resetMain()

    @Test fun tryingAgainAfterALostAnswerUsesTheSameKey() = runTest(dispatcher) {
        val sent = mutableListOf<TransferRequest>()
        val app = TestApp(backgroundScope, dispatcher) { r -> when (r.path) {
            "home" -> answer(SessionTest.home)
            "transfers" -> { sent += KanzJson.decodeFromString<TransferRequest>(r.text()); when (sent.size) { 1 -> throw IOException("cut"); 2 -> answer(PaymentResult(emptyList(), Money(95_000))); else -> refuse(ErrorCode.PIN_WRONG, HttpStatusCode.Forbidden) } }
            else -> refuse(ErrorCode.NOT_FOUND, HttpStatusCode.NotFound)
        } }
        app.accounts.home.refresh()
        val vm = ReviewViewModel(Route.Review("u2", "KZTEST6789", "Other", 5_000), app.accounts, app.session, app.transfers)
        vm.state.first { it.from != null }
        vm.onEvent(ReviewEvent.Note(" Dinner ")); vm.onEvent(ReviewEvent.Confirm(Approval(pin = "2580")))
        vm.state.first { it.problem != null && !it.busy }; assertEquals(Problem.Unclear, vm.state.value.problem)
        vm.onEvent(ReviewEvent.Confirm(Approval(pin = "2580")))
        assertEquals(Money(95_000), vm.effects.first().balance)
        assertEquals(2, sent.size); assertEquals(sent[0].idempotencyKey, sent[1].idempotencyKey); assertEquals(Money(5_000), sent[0].amount); assertEquals("Dinner", sent[0].note)
        vm.onEvent(ReviewEvent.Confirm(Approval(pin = "0000"))); vm.state.first { it.problem != null && !it.busy }
        assertEquals(ErrorCode.PIN_WRONG, vm.state.value.problem?.code); assertNotEquals(sent[1].idempotencyKey, sent[2].idempotencyKey)
    }
}
