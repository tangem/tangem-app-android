package com.tangem.features.managetokens.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsParam
import com.tangem.domain.managetokens.model.ManagedCryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.features.managetokens.component.ManageTokensSource
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test

internal class ManageTokensAnalyticEventTest {

    @Test
    fun `GIVEN tokens on several networks WHEN token added built THEN id and params match the spec`() {
        // Arrange
        val ethereum = createNetwork(name = "Ethereum")
        val tron = createNetwork(name = "Tron")
        val currencies = mapOf(
            createToken(symbol = "USDT") to linkedSetOf(ethereum, tron),
            createToken(symbol = "ETH") to setOf(ethereum),
        )

        // Act
        val event = ManageTokensAnalyticEvent.TokenAdded(
            currenciesToAdd = currencies,
            source = ManageTokensSource.WALLET,
        )

        // Assert
        assertThat(event.id).isEqualTo("[Manage Tokens] Token Added")
        assertThat(event.params).isEqualTo(
            mapOf(
                "Count" to "3",
                "Token" to "USDT(Ethereum), USDT(Tron), ETH(Ethereum)",
                "Source" to "Wallet",
            ),
        )
    }

    @Test
    fun `GIVEN token added event WHEN params classified THEN only source is exported`() {
        // Arrange
        val event = ManageTokensAnalyticEvent.TokenAdded(
            currenciesToAdd = mapOf(createToken(symbol = "USDT") to setOf(createNetwork(name = "Ethereum"))),
            source = ManageTokensSource.WALLET,
        )

        // Act
        val allowedParams = event.otelMetric.allowedParams

        // Assert
        assertThat(allowedParams).containsExactly(AnalyticsParam.Key.SOURCE)
        assertThat(event.params.keys - allowedParams).containsExactly("Count", "Token")
    }

    private fun createToken(symbol: String): ManagedCryptoCurrency.Token = mockk {
        every { this@mockk.symbol } returns symbol
    }

    private fun createNetwork(name: String): Network = mockk {
        every { this@mockk.name } returns name
    }
}