package com.kanz.domain

import com.kanz.core.ApiError
import com.kanz.core.ErrorCode

sealed interface Outcome<out T> {
    data class Ok<T>(val value: T) : Outcome<T>
    data class Failed(val problem: Problem) : Outcome<Nothing>
}

/** Why something did not work. The screens turn this into words. */
sealed interface Problem {
    /** The server answered and refused. Nothing was changed. */
    data class Refused(val error: ApiError) : Problem
    /** The phone has internet, but the Kanz server does not answer. */
    data object ServerOff : Problem
    data object PhoneOffline : Problem
    /** A request that moves money left the phone, but the answer never came. */
    data object Unclear : Problem
    data object Unknown : Problem
}
val Problem.code: ErrorCode? get() = (this as? Problem.Refused)?.error?.code
val Problem.isConnection get() = this == Problem.ServerOff || this == Problem.PhoneOffline

fun refused(code: ErrorCode, vararg details: Pair<String, String>) = Outcome.Failed(Problem.Refused(ApiError(code, code.name, details = details.toMap())))

inline fun <T, R> Outcome<T>.map(change: (T) -> R): Outcome<R> = when (this) { is Outcome.Ok -> Outcome.Ok(change(value)); is Outcome.Failed -> this }
inline fun <T> Outcome<T>.onOk(action: (T) -> Unit): Outcome<T> { if (this is Outcome.Ok) action(value); return this }
val <T> Outcome<T>.valueOrNull: T? get() = (this as? Outcome.Ok)?.value
val Outcome<*>.problemOrNull: Problem? get() = (this as? Outcome.Failed)?.problem
