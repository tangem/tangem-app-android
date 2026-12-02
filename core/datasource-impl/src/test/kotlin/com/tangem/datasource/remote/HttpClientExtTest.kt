package com.tangem.datasource.remote

import com.google.common.truth.Truth.assertThat
import com.tangem.utils.ProviderSuspend
import okhttp3.Request
import org.junit.jupiter.api.Test

internal class HttpClientExtTest {

    @Test
    fun `GIVEN header set by the method WHEN config headers added THEN method value kept and not duplicated`() {
        // Arrange
        val request = Request.Builder()
            .url("https://example.com/card")
            .header("card_id", "scanned-card")
            .build()
        val configHeaders = mapOf(
            "card_id" to ProviderSuspend { "selected-wallet-card" },
            "api-key" to ProviderSuspend { "key" },
            "language" to ProviderSuspend { "" },
        )

        // Act
        val actual = request.withConfigHeaders(configHeaders)

        // Assert
        assertThat(actual.headers("card_id")).containsExactly("scanned-card")
        assertThat(actual.headers("api-key")).containsExactly("key")
        assertThat(actual.headers("language")).isEmpty()
    }
}