package com.tangem.data.offramp

import com.tangem.Log
import com.tangem.common.core.TangemSdkError
import com.tangem.utils.coroutines.runSuspendCatching
import kotlinx.coroutines.delay
import java.io.IOException

internal suspend fun <T> performRequest(block: suspend () -> T): Result<T> {
    return block.runSuspendCatching { retryIO(block = this) }.fold(
        onSuccess = { Result.success(it) },
        onFailure = { ex ->
            Log.network { "performRequest ERROR: ${ex.localizedMessage}" }
            Result.failure(TangemSdkError.NetworkError("Network error. Cause: ${ex.localizedMessage}"))
        },
    )
}

private suspend fun <T> retryIO(
    times: Int = 3,
    initialDelay: Long = 100,
    maxDelay: Long = 1000,
    factor: Double = 2.0,
    block: suspend () -> T,
): T {
    var currentDelay = initialDelay
    repeat(times - 1) {
        try {
            return block()
        } catch (ex: IOException) {
            Log.network { "request ERROR: ${ex.localizedMessage}" }
        }
        delay(currentDelay)
        currentDelay = (currentDelay * factor).toLong().coerceAtMost(maxDelay)
    }
    return block()
}