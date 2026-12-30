package com.kanz

import com.kanz.core.*
import com.kanz.domain.*
import io.ktor.client.engine.mock.respond
import io.ktor.http.*
import kotlin.test.*
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*

class SessionTest {
    private fun TestScope.app() = TestApp(backgroundScope, UnconfinedTestDispatcher(testScheduler)) { r -> when (r.path) {
        "auth/login" -> answer(SignedIn(tokens, user))
        "me" -> answer(user)
        "me/biometric" -> answer(BiometricSecret("secret"))
        "home" -> answer(home)
        else -> respond("", HttpStatusCode.NoContent)
    } }

    @Test fun signInThenPinThenLock() = runTest {
        val app = app(); val s = app.session
        s.start(); assertEquals(SessionState.SignedOut, s.state.value)
        s.signIn("test@kanz.test", "a long password"); assertEquals(SessionState.NeedsPin(user), s.state.value)
        s.createPin("2580"); assertEquals(SessionState.Open(user, fresh = true), s.state.value)
        s.lock(); assertIs<SessionState.Open>(s.state.value, "The welcome screen is not locked")
        s.finishWelcome(); s.lock(); assertEquals(SessionState.Locked(user), s.state.value)
        assertEquals(PinCheck.Right, s.checkPin("2580")); s.unlock(); assertEquals(SessionState.Open(user), s.state.value)
        assertFalse(app.vault.values.values.any { "2580" in it }, "The PIN is not saved as text")
    }

    @Test fun wrongPinsMakeThePhoneWaitLongerAndLonger() = runTest {
        val app = app(); val s = app.session
        s.signIn("test@kanz.test", "a long password"); s.createPin("2580")
        for (left in 4 downTo 1) assertEquals(PinCheck.Wrong(left), s.checkPin("0000"))
        assertEquals(PinCheck.Wait(60), s.checkPin("0000")); assertEquals(PinCheck.Wait(60), s.checkPin("2580"), "Even the right PIN has to wait")
        app.clock.pass(60.seconds); assertEquals(PinCheck.Wait(120), s.checkPin("0000"))
        app.clock.pass(120.seconds); assertEquals(PinCheck.Right, s.checkPin("2580")); assertEquals(0, s.waitSeconds())
    }

    @Test fun signOutLeavesNothingOnThePhone() = runTest {
        val app = app(); val s = app.session
        s.signIn("test@kanz.test", "a long password"); s.createPin("2580"); s.enableBiometrics(null, ""); app.accounts.home.refresh()
        assertTrue(app.dao.rows.isNotEmpty()); assertNotNull(s.biometricApproval(""))
        s.signOut()
        assertEquals(SessionState.SignedOut, s.state.value); assertTrue(app.vault.values.isEmpty()); assertTrue(app.dao.rows.isEmpty()); assertNull(app.tokenStore.tokens); assertNull(app.accounts.home.snapshot.first())
    }

    @Test fun aNewFingerprintTurnsBiometricsOff() = runTest {
        val app = app(); app.session.signIn("test@kanz.test", "a long password"); app.session.createPin("2580")
        app.biometrics.clear()
        assertNull(app.session.biometricApproval("")); assertEquals("me/biometric", app.requests.last().path); assertEquals(HttpMethod.Delete, app.requests.last().method)
    }

    companion object { val home = HomeDto(AccountDto("acc", AccountKind.MAIN, "", Money(100_000)), null, Money.ZERO, emptyList(), emptyList(), 0, 0) }
}
