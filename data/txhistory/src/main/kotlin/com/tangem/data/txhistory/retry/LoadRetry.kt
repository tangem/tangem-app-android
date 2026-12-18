package com.tangem.data.txhistory.retry

import com.tangem.utils.coroutines.runSuspendCatching
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.delay
import javax.inject.Inject
import kotlin.math.pow
import kotlin.random.Random

/**
 * What a load that asked again and again and still failed ends with. It is the load that gave up, not the whole
 * export: whoever runs the loads decides what to do with the rest.
 */
internal class LoadGaveUpException(message: String, cause: Throwable) : Exception(message, cause)

/**
 * Asks again for what failed, with growing pauses: the pause before the n-th retry is `base * 2^n`, give or take a
 * jitter. After [maxRetries] retries it gives up with [LoadGaveUpException], so a provider that keeps failing is not
 * asked for ever. The count is per call: the next call starts with all its retries.
 *
 * What cannot get better by asking again is not retried: a call that was made wrongly ([IllegalArgumentException]).
 * Cancelling the caller is never an error and stops at once, in the pause as well.
 *
 * @property maxRetries how many times a failed call is asked again after the first try
 * @property baseDelayMillis the pause before the first retry
 * @property jitterMillis how much the pause may differ from its base, up or down
 */
internal class LoadRetry(
    private val maxRetries: Int,
    private val baseDelayMillis: Long,
    private val jitterMillis: Long,
    private val random: Random,
) {

    @Inject
    constructor() : this(
        maxRetries = DEFAULT_MAX_RETRIES,
        baseDelayMillis = DEFAULT_BASE_DELAY_MILLIS,
        jitterMillis = DEFAULT_JITTER_MILLIS,
        random = Random.Default,
    )

    /**
     * @param description what is asked for, for the log
     * @throws LoadGaveUpException when the call failed on every try, or failed in a way that asking again cannot mend
     */
    suspend fun <T> run(description: String, block: suspend () -> T): T {
        var retries = 0

        while (true) {
            val error = runSuspendCatching { block() }.fold(onSuccess = { return it }, onFailure = { it })

            if (error is IllegalArgumentException || retries >= maxRetries) {
                TangemLogger.e("TxHistory CSV: $description failed, giving up", error)
                throw LoadGaveUpException("$description failed after ${retries + 1} tries", error)
            }
            TangemLogger.e("TxHistory CSV: $description failed, trying again", error)
            delay(pauseMillis(retries))
            retries++
        }
    }

    private fun pauseMillis(retry: Int): Long {
        val jitter = if (jitterMillis > 0) random.nextLong(-jitterMillis, jitterMillis) else 0L

        return (baseDelayMillis * 2.0.pow(retry) + jitter).toLong().coerceAtLeast(0L)
    }

    private companion object {
        const val DEFAULT_MAX_RETRIES = 3
        const val DEFAULT_BASE_DELAY_MILLIS = 1_000L
        const val DEFAULT_JITTER_MILLIS = 500L
    }
}