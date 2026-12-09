package com.tangem.lib.auth.http

import com.tangem.lib.auth.clock.ServerClock
import kotlinx.datetime.Instant
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Hands the `Date` of every answer from a Tangem host to [ServerClock]. Third-party hosts (nodes, providers, partner
 * APIs) keep clocks of their own and are skipped.
 *
 * Runs as a network interceptor: it sees a 401 before the session authenticator retries the request, so the retry
 * already carries a proof with the backend's time, and it never sees an answer served from the HTTP cache.
 */
internal class ServerClockSyncInterceptor(
    private val serverClock: ServerClock,
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val response = chain.proceed(chain.request())

        if (response.request.url.isTangemHost()) {
            response.headers.getDate(HEADER_DATE)?.let { date ->
                serverClock.sync(Instant.fromEpochMilliseconds(date.time))
            }
        }

        return response
    }

    private fun HttpUrl.isTangemHost(): Boolean {
        return TANGEM_DOMAINS.any { domain -> host == domain || host.endsWith(".$domain") }
    }

    private companion object {
        const val HEADER_DATE = "Date"

        /** Production domains and the dev / stage ones the test environments run on */
        val TANGEM_DOMAINS = listOf("tangem.com", "tangem.org", "tests-d.com", "tests-s.com")
    }
}