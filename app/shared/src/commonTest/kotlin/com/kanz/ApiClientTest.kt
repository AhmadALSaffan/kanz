package com.kanz

import com.kanz.core.*
import com.kanz.domain.*
import io.ktor.http.*
import kotlin.test.*
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.*
import kotlinx.io.IOException

class ApiClientTest {
    @Test fun oneRefreshServesAllWaitingRequests() = runTest {
        var refreshes = 0
        val app = TestApp(backgroundScope, StandardTestDispatcher(testScheduler)) { r -> when {
            r.path == "auth/refresh" -> { refreshes++; answer(Tokens("access-2", "refresh-2")) }
            r.headers[HttpHeaders.Authorization] == "Bearer access-2" -> answer(user)
            else -> refuse(ErrorCode.UNAUTHORIZED, HttpStatusCode.Unauthorized)
        } }
        app.tokenStore.tokens = tokens
        val answers = List(5) { async { app.api.get<UserDto>("me") } }.awaitAll()
        assertTrue(answers.all { it.valueOrNull == user }); assertEquals(1, refreshes); assertEquals("refresh-2", app.tokenStore.tokens?.refreshToken)
    }

    @Test fun aLostAnswerToAPaymentIsUnclearAndNotAFailure() = runTest {
        val app = TestApp(backgroundScope, StandardTestDispatcher(testScheduler)) { throw IOException("cut") }
        assertEquals(Problem.Unclear, app.api.post<PaymentResult>("transfers", money = true).problemOrNull)
        assertEquals(Problem.ServerOff, app.api.get<UserDto>("me").problemOrNull)
        app.phone.online = false
        assertEquals(Problem.PhoneOffline, app.api.get<UserDto>("me").problemOrNull); assertEquals(Problem.PhoneOffline, app.api.connection.value)
    }

    @Test fun aPaymentThatNeverLeftIsAConnectionProblem() = runTest {
        val app = TestApp(backgroundScope, StandardTestDispatcher(testScheduler)) { throw NeverSent() }
        assertEquals(Problem.ServerOff, app.api.post<PaymentResult>("transfers", money = true).problemOrNull)
    }

    @Test fun aStoppedServerBehindAProxyIsServerOff() = runTest {
        val app = TestApp(backgroundScope, StandardTestDispatcher(testScheduler)) { json("<html>", HttpStatusCode.BadGateway) }
        assertEquals(Problem.ServerOff, app.api.get<UserDto>("me").problemOrNull)
    }
}
