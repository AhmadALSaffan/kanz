package com.kanz.server

import com.kanz.core.*
import io.ktor.http.HttpStatusCode

/** An expected refusal. Anything else becomes INTERNAL without details. */
class ApiException(val code: ErrorCode, val details: Map<String, String> = emptyMap(), val fields: Map<String, String> = emptyMap()) : Exception(code.name)

fun refuse(code: ErrorCode, vararg details: Pair<String, String>): Nothing = throw ApiException(code, details.toMap())
fun checkField(ok: Boolean, field: String) { if (!ok) throw ApiException(ErrorCode.VALIDATION, fields = mapOf(field to "invalid")) }
fun checkAmount(amount: Money) { if (!amount.isPositive || amount > Money.MAX_OPERATION) refuse(ErrorCode.AMOUNT_INVALID) }
fun checkText(value: String, max: Int, field: String): String = value.trim().also { checkField(it.isNotEmpty() && it.length <= max && it.none(Char::isISOControl), field) }
fun checkOptional(value: String?, max: Int, field: String): String? = value?.trim()?.takeIf { it.isNotEmpty() }?.let { checkText(it, max, field) }

val ErrorCode.status: HttpStatusCode get() = when (this) {
    ErrorCode.UNAUTHORIZED, ErrorCode.BAD_CREDENTIALS -> HttpStatusCode.Unauthorized
    ErrorCode.FORBIDDEN, ErrorCode.EMAIL_NOT_VERIFIED, ErrorCode.SIGN_UP_CLOSED, ErrorCode.DEMO_NOT_ALLOWED, ErrorCode.READ_ONLY,
    ErrorCode.PIN_NOT_SET, ErrorCode.PIN_WRONG, ErrorCode.PIN_LOCKED, ErrorCode.BIOMETRIC_REJECTED, ErrorCode.APPROVAL_NEEDED -> HttpStatusCode.Forbidden
    ErrorCode.NOT_FOUND, ErrorCode.USER_NOT_FOUND -> HttpStatusCode.NotFound
    ErrorCode.CONFLICT, ErrorCode.ALREADY_PAID, ErrorCode.IDEMPOTENCY_REUSED, ErrorCode.FAMILY_EXISTS -> HttpStatusCode.Conflict
    ErrorCode.RATE_LIMITED -> HttpStatusCode.TooManyRequests
    ErrorCode.INTERNAL -> HttpStatusCode.InternalServerError
    ErrorCode.EMAIL_NOT_SENT -> HttpStatusCode.ServiceUnavailable
    else -> HttpStatusCode.UnprocessableEntity
}
