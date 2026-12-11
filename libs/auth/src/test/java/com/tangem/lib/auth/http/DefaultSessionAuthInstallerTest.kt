package com.tangem.lib.auth.http

import com.google.common.truth.Truth.assertThat
import dagger.Lazy
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultSessionAuthInstallerTest {

    private val serverClockSyncInterceptor = ServerClockSyncInterceptor(serverClock = mockk())
    private val authorizationInterceptor: Lazy<DpopAuthorizationInterceptor> = mockk()
    private val sessionAuthenticator: Lazy<SessionAuthenticator> = mockk()

    private val installer = DefaultSessionAuthInstaller(
        serverClockSyncInterceptor = serverClockSyncInterceptor,
        authorizationInterceptor = authorizationInterceptor,
        sessionAuthenticator = sessionAuthenticator,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(authorizationInterceptor, sessionAuthenticator)
    }

    @Test
    fun `GIVEN client builder WHEN install THEN clock sync runs on network level`() {
        // Arrange
        val builder = OkHttpClient.Builder()

        // Act
        installer.install(builder)

        // Assert
        assertThat(builder.networkInterceptors()).containsExactly(serverClockSyncInterceptor)
    }

    @Test
    fun `GIVEN client builder WHEN install THEN session parts not resolved before a request`() {
        // Act
        installer.install(OkHttpClient.Builder())

        // Assert
        verify(exactly = 0) {
            authorizationInterceptor.get()
            sessionAuthenticator.get()
        }
    }

    @Test
    fun `GIVEN installed client WHEN request goes out THEN authorization interceptor handles it`() {
        // Arrange
        val chain: Interceptor.Chain = mockk()
        val dpopInterceptor: DpopAuthorizationInterceptor = mockk()
        every { authorizationInterceptor.get() } returns dpopInterceptor
        every { dpopInterceptor.intercept(chain) } returns RESPONSE
        val builder = OkHttpClient.Builder().also(installer::install)

        // Act
        val actual = builder.interceptors().single().intercept(chain)

        // Assert
        assertThat(actual).isSameInstanceAs(RESPONSE)
    }

    @Test
    fun `GIVEN installed client WHEN answer is unauthorized THEN session authenticator handles it`() {
        // Arrange
        val authenticator: SessionAuthenticator = mockk()
        every { sessionAuthenticator.get() } returns authenticator
        every { authenticator.authenticate(null, RESPONSE) } returns REQUEST
        val client = OkHttpClient.Builder().also(installer::install).build()

        // Act
        val actual = client.authenticator.authenticate(null, RESPONSE)

        // Assert
        assertThat(actual).isSameInstanceAs(REQUEST)
    }

    private companion object {
        val REQUEST: Request = Request.Builder().url("https://api.tangem.org/v1/foo").build()
        val RESPONSE: Response = Response.Builder()
            .request(REQUEST)
            .protocol(Protocol.HTTP_1_1)
            .code(401)
            .message("Unauthorized")
            .build()
    }
}