package com.tangem.lib.auth.http

import com.tangem.lib.auth.clock.ServerClock
import kotlinx.datetime.Instant
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Hands the `Date` of every answer to [ServerClock]. It is installed only on session auth clients, which all talk to
 * the Tangem backend, so third-party clocks never get in.
 *
 * Runs as a network interceptor: it sees a 401 before the session authenticator retries the request, so the retry
 * already carries a proof with the backend's time, and it never sees an answer served from the HTTP cache.
 */
internal class ServerClockSyncInterceptor(
    private val serverClock: ServerClock,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())

        response.headers.getDate(HEADER_DATE)?.let { date ->
            serverClock.sync(Instant.fromEpochMilliseconds(date.time))
        }

        return response
    }

    private companion object {
        const val HEADER_DATE = "Date"
    }
}