package com.kanz.server

import com.kanz.core.ErrorCode
import java.time.Clock
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap

/** Sliding window limits in memory. One server process, so no shared store is needed. */
class RateLimiter(private val clock: Clock) {
    private val hits = ConcurrentHashMap<String, ArrayDeque<Long>>()
    private val failures = ConcurrentHashMap<String, Pair<Int, Long>>()

    fun check(bucket: String, who: String, max: Int, window: Duration) {
        val now = clock.millis()
        var retry = 0L
        hits.compute("$bucket:$who") { _, old ->
            val queue = old ?: ArrayDeque()
            while (queue.isNotEmpty() && queue.first() <= now - window.toMillis()) queue.removeFirst()
            if (queue.size >= max) retry = queue.first() + window.toMillis() - now else queue.addLast(now)
            queue
        }
        if (retry > 0) refuse(ErrorCode.RATE_LIMITED, "retryAfter" to (retry / 1000 + 1).toString())
        if (hits.size > 50_000) hits.entries.removeIf { it.value.isEmpty() || it.value.last() < now - 86_400_000 }
    }

    /** Growing delay after failures: free for 3 tries, then 2, 4, 8... seconds up to 15 minutes. */
    fun checkDelay(who: String) {
        val (count, last) = failures[who] ?: return
        if (count < 3) return
        val wait = minOf(900L, 1L shl minOf(count - 2, 10)) * 1000
        val left = last + wait - clock.millis()
        if (left > 0) refuse(ErrorCode.RATE_LIMITED, "retryAfter" to (left / 1000 + 1).toString())
    }
    fun failed(who: String) { failures.merge(who, 1 to clock.millis()) { old, _ -> old.first + 1 to clock.millis() } }
    fun succeeded(who: String) { failures.remove(who) }
}
