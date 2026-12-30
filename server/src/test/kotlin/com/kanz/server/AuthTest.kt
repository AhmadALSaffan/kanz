package com.kanz.server

import io.ktor.client.request.*
import com.kanz.core.*
import io.ktor.client.call.body
import io.ktor.http.*
import java.time.Duration
import kotlin.test.*

class AuthTest {
    @Test fun newUserStartsAtZeroWithOneCard() = kanzTest {
        val home = person().home()
        assertEquals(Money.ZERO, home.main.balance); assertTrue(home.recent.isEmpty()); assertTrue(home.goals.isEmpty()); assertNull(home.family); assertNotNull(home.main.last4)
    }

    @Test fun codesAreCheckedExpiredAndLimited() = kanzTest {
        val email = "u${Ids.new()}@example.com"
        suspend fun verify(code: String) = post("/auth/verify-email", VerifyEmailRequest(email, code, PASSWORD, phone))
        post("/auth/sign-up", SignUpRequest("Some One", email, PASSWORD, "ar")).ok<CodeSent>()
        val first = mail.code(email)
        assertTrue("كنز" in mail.sent.last().subject)
        val wrong = if (first == "000000") "111111" else "000000"
        post("/auth/resend-code", EmailRequest(email)).refused(ErrorCode.RATE_LIMITED)
        repeat(4) { verify(wrong).refused(ErrorCode.CODE_WRONG) }
        verify(wrong).refused(ErrorCode.CODE_TOO_MANY_TRIES)
        verify(first).refused(ErrorCode.CODE_TOO_MANY_TRIES)
        skip(Duration.ofMinutes(2))
        post("/auth/resend-code", EmailRequest(email)).ok<CodeSent>()
        val second = mail.code(email)
        skip(Duration.ofMinutes(10))
        verify(second).refused(ErrorCode.CODE_EXPIRED)
        post("/auth/resend-code", EmailRequest(email)).ok<CodeSent>()
        val third = mail.code(email)
        verify(third).ok<SignedIn>()
        assertNotEquals(HttpStatusCode.OK, verify(third).status, "a code works once")
    }

    @Test fun mailDownIsReportedAndNeverSkipsVerification() = kanzTest {
        mail.down = true
        val email = "u${Ids.new()}@example.com"
        post("/auth/sign-up", SignUpRequest("Some One", email, PASSWORD, "en")).refused(ErrorCode.EMAIL_NOT_SENT)
        post("/auth/login", LoginRequest(email, PASSWORD, phone)).refused(ErrorCode.EMAIL_NOT_VERIFIED)
        post("/auth/forgot-password", EmailRequest("nobody-${Ids.new()}@example.com")).refused(ErrorCode.EMAIL_NOT_SENT)
    }

    @Test fun answersDoNotRevealWhoHasAnAccount() = kanzTest {
        val known = person()
        skip(Duration.ofMinutes(2))
        val a = post("/auth/sign-up", SignUpRequest("Some One", known.email, PASSWORD, "en")).ok<CodeSent>()
        val b = post("/auth/sign-up", SignUpRequest("Some One", "u${Ids.new()}@example.com", PASSWORD, "en")).ok<CodeSent>()
        assertEquals(a, b); assertTrue("already" in mail.sent.last { it.to == known.email }.subject)
        skip(Duration.ofMinutes(2))
        assertEquals(post("/auth/forgot-password", EmailRequest(known.email)).ok<CodeSent>(), post("/auth/forgot-password", EmailRequest("no-${Ids.new()}@example.com")).ok<CodeSent>())
        assertEquals(post("/auth/login", LoginRequest(known.email, "wrong password 1", phone)).refused(ErrorCode.BAD_CREDENTIALS), post("/auth/login", LoginRequest("no-${Ids.new()}@example.com", "wrong password 1", phone)).refused(ErrorCode.BAD_CREDENTIALS))
    }

    @Test fun strangerCannotPrepareAnAccountForSomeoneElse() = kanzTest {
        val email = "u${Ids.new()}@example.com"
        post("/auth/sign-up", SignUpRequest("Stranger", email, "strangers password 1", "en")).ok<CodeSent>()
        post("/auth/verify-email", VerifyEmailRequest(email, mail.code(email), PASSWORD, phone)).refused(ErrorCode.BAD_CREDENTIALS)
    }

    @Test fun weakPasswordsAndPinsAreRefused() = kanzTest {
        post("/auth/sign-up", SignUpRequest("Some One", "a${Ids.new()}@example.com", "short", "en")).refused(ErrorCode.VALIDATION)
        post("/auth/sign-up", SignUpRequest("Some One", "a${Ids.new()}@example.com", "basketball1", "en")).refused(ErrorCode.PASSWORD_WEAK)
        val p = person()
        p.post("/me/pin", SetPinRequest("1234", oldPin = p.pin)).refused(ErrorCode.PIN_WEAK)
        p.post("/me/pin", SetPinRequest("7391")).refused(ErrorCode.APPROVAL_NEEDED)
        p.post("/me/pin", SetPinRequest("7391", oldPin = "0000")).refused(ErrorCode.PIN_WRONG)
    }

    @Test fun reusedRefreshTokenEndsTheSession() = kanzTest {
        val p = person(); val old = p.tokens.refreshToken
        val fresh = post("/auth/refresh", RefreshRequest(old)).ok<Tokens>()
        p.tokens = fresh; p.get("/me").ok<UserDto>()
        post("/auth/refresh", RefreshRequest(old)).refused(ErrorCode.UNAUTHORIZED)
        post("/auth/refresh", RefreshRequest(fresh.refreshToken)).refused(ErrorCode.UNAUTHORIZED)
        p.get("/me").refused(ErrorCode.UNAUTHORIZED)
    }

    @Test fun passwordResetSignsOutEveryDevice() = kanzTest {
        val p = person()
        skip(Duration.ofMinutes(2))
        post("/auth/forgot-password", EmailRequest(p.email)).ok<CodeSent>()
        assertEquals(HttpStatusCode.NoContent, post("/auth/reset-password", ResetPasswordRequest(p.email, mail.code(p.email), "another good one 9")).status)
        p.get("/me").refused(ErrorCode.UNAUTHORIZED)
        post("/auth/login", LoginRequest(p.email, PASSWORD, phone)).refused(ErrorCode.BAD_CREDENTIALS)
        val again = post("/auth/login", LoginRequest(p.email, "another good one 9", phone)).ok<SignedIn>()
        assertFalse(again.user.hasPin, "the PIN belongs to one phone")
    }

    @Test fun signInSlowsDownAfterFailures() = kanzTest {
        val p = person()
        repeat(3) { post("/auth/login", LoginRequest(p.email, "wrong password 1", phone)).refused(ErrorCode.BAD_CREDENTIALS) }
        post("/auth/login", LoginRequest(p.email, PASSWORD, phone)).refused(ErrorCode.RATE_LIMITED)
        skip(Duration.ofSeconds(5))
        post("/auth/login", LoginRequest(p.email, PASSWORD, phone)).ok<SignedIn>()
    }

    @Test fun aStrangerCannotLockSomebodyOut() = kanzTest(config = Postgres.config().copy(trustedProxies = setOf("localhost", "127.0.0.1", "unknown"))) {
        val p = person()
        suspend fun login(from: String, password: String) = http.post("/v1/auth/login") { header("X-Forwarded-For", from); contentType(ContentType.Application.Json); setBody(LoginRequest(p.email, password, phone)) }
        repeat(3) { login("203.0.113.5", "wrong password 1").refused(ErrorCode.BAD_CREDENTIALS) }
        login("203.0.113.5", PASSWORD).refused(ErrorCode.RATE_LIMITED)
        login("198.51.100.7", PASSWORD).ok<SignedIn>()
    }

    @Test fun wrongPinsAreCountedOnTheServer() = kanzTest {
        val p = person(); val friend = person(); p.fund(100)
        (4 downTo 1).forEach { left -> assertEquals("$left", p.transfer(friend, Money.riyals(1), pin = "9999").refused(ErrorCode.PIN_WRONG).details["left"]) }
        p.transfer(friend, Money.riyals(1), pin = "9999").refused(ErrorCode.PIN_LOCKED)
        p.transfer(friend, Money.riyals(1)).refused(ErrorCode.PIN_LOCKED)
        skip(Duration.ofSeconds(61))
        p.transfer(friend, Money.riyals(1)).ok<PaymentResult>()
    }

    @Test fun biometricSecretApprovesOnlyItsOwnPhone() = kanzTest {
        val p = person(); val q = person(); p.fund(50); q.fund(50)
        val secret = p.post("/me/biometric", ApprovalRequest(p.approval)).ok<BiometricSecret>().secret
        suspend fun send(from: Person, to: Person) = from.post("/transfers", TransferRequest(from.main().id, to.user.id, Money.riyals(1), null, key(), Approval(biometricSecret = secret)))
        send(p, q).ok<PaymentResult>(); send(q, p).refused(ErrorCode.BIOMETRIC_REJECTED)
        p.call(HttpMethod.Delete, "/me/biometric"); send(p, q).refused(ErrorCode.BIOMETRIC_REJECTED)
    }

    @Test fun unverifiedAccountsDisappearAfterADay() = kanzTest {
        val email = "u${Ids.new()}@example.com"
        post("/auth/sign-up", SignUpRequest("Some One", email, PASSWORD, "en")).ok<CodeSent>()
        skip(Duration.ofHours(25)); services.scheduler.runDue()
        post("/auth/login", LoginRequest(email, PASSWORD, phone)).refused(ErrorCode.BAD_CREDENTIALS)
    }

    @Test fun signUpCanBeClosed() = kanzTest(config = Postgres.config().copy(signUpOpen = false)) {
        assertFalse(http.get2("/v1/auth/config").body<AuthConfig>().signUpOpen)
        post("/auth/sign-up", SignUpRequest("Some One", "a@example.com", PASSWORD, "en")).refused(ErrorCode.SIGN_UP_CLOSED)
    }

    @Test fun deletedUserIsGoneButTheOtherSideKeepsItsHistory() = kanzTest {
        val a = person("Leaving Soon"); val b = person(); a.fund(20); a.transfer(b, Money.riyals(20)).ok<PaymentResult>()
        a.post("/me/delete", DeleteUserRequest("not it at all")).refused(ErrorCode.BAD_CREDENTIALS)
        assertEquals(HttpStatusCode.NoContent, a.post("/me/delete", DeleteUserRequest(PASSWORD)).status)
        a.get("/me").refused(ErrorCode.UNAUTHORIZED)
        assertEquals(Money.riyals(20), b.main().balance)
        b.get("/people/${a.user.kanzId}").refused(ErrorCode.USER_NOT_FOUND)
    }
}
