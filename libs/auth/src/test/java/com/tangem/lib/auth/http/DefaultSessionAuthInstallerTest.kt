package com.tangem.lib.auth.http

import com.google.common.truth.Truth.assertThat
import dagger.Lazy
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import okhttp3.OkHttpClient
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
}