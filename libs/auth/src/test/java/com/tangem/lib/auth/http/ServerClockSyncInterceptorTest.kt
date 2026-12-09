package com.tangem.lib.auth.http

import com.google.common.truth.Truth.assertThat
import com.tangem.lib.auth.clock.ServerClock
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.datetime.Instant
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class ServerClockSyncInterceptorTest {

    private val serverClock: ServerClock = mockk(relaxed = true)

    private val interceptor = ServerClockSyncInterceptor(serverClock)

    @BeforeEach
    fun resetMocks() {
        clearMocks(serverClock)
    }

    @Test
    fun `GIVEN answer with date WHEN intercepted THEN clock follows it`() {
        // Arrange
        val chain = chain(response(date = DATE_HEADER))

        // Act
        interceptor.intercept(chain)

        // Assert
        verify(exactly = 1) { serverClock.sync(DATE) }
    }

    @Test
    fun `GIVEN answer without date WHEN intercepted THEN clock not moved`() {
        // Arrange
        val chain = chain(response(date = null))

        // Act
        interceptor.intercept(chain)

        // Assert
        verify(exactly = 0) { serverClock.sync(any()) }
    }

    @Test
    fun `GIVEN any answer WHEN intercepted THEN returns it unchanged`() {
        // Arrange
        val response = response(date = DATE_HEADER)

        // Act
        val actual = interceptor.intercept(chain(response))

        // Assert
        assertThat(actual).isSameInstanceAs(response)
    }

    private fun chain(response: Response): Interceptor.Chain {
        val chain = mockk<Interceptor.Chain>()
        every { chain.request() } returns response.request
        every { chain.proceed(response.request) } returns response
        return chain
    }

    private fun response(date: String?): Response = Response.Builder()
        .request(Request.Builder().url("https://api.tangem.org/v1/foo").build())
        .protocol(Protocol.HTTP_1_1)
        .code(401)
        .message("Unauthorized")
        .apply { if (date != null) header("Date", date) }
        .build()

    private companion object {
        const val DATE_HEADER = "Wed, 09 Dec 2026 10:00:00 GMT"
        val DATE = Instant.parse("2026-12-09T10:00:00Z")
    }
}