package com.tangem.features.swap.v2.impl.sendviaswap.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsParam.Key.SEND_BLOCKCHAIN
import com.tangem.core.analytics.models.AnalyticsParam.Key.SEND_TOKEN
import com.tangem.core.analytics.models.OtelIncludedEvent
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource

/**
 * Pins the OTel allowlist contract of the marked events in this module: every allowed param must
 * exist on the event, and every non-exported param is deliberately dropped.
 */
internal class SendWithSwapAnalyticEventsTest {

    private val network = mockk<Network>(relaxed = true).also {
        every { it.name } returns "Ethereum"
    }
    private val fromToken = mockk<CryptoCurrency>(relaxed = true).also {
        every { it.symbol } returns "ETH"
        every { it.network } returns network
    }

    @Test
    fun `GIVEN insufficient balance event WHEN params classified THEN only send token is exported`() {
        // Arrange
        every { fromToken.isCustom } returns false
        val event = SendWithSwapAnalyticEvents.ErrorInsufficientBalance(fromToken)

        // Act
        val allowedParams = event.otelMetric.allowedParams

        // Assert
        assertThat(allowedParams).containsExactly(SEND_TOKEN)
        assertThat(event.params.keys - allowedParams).containsExactly(SEND_BLOCKCHAIN)
        assertThat(event.otelParamOverrides).isEmpty()
    }

    @Test
    fun `GIVEN custom from token WHEN insufficient balance event THEN send token exported as bounded stand-in`() {
        // Arrange
        every { fromToken.isCustom } returns true

        // Act
        val event = SendWithSwapAnalyticEvents.ErrorInsufficientBalance(fromToken)

        // Assert
        assertThat(event.otelParamOverrides).containsExactly(SEND_TOKEN, OtelIncludedEvent.CUSTOM_TOKEN)
        assertThat(event.params[SEND_TOKEN]).isEqualTo("ETH")
    }

    @Test
    fun `GIVEN amount ready event WHEN built THEN id and params follow the spec`() {
        // Act
        val event = SendWithSwapAnalyticEvents.AmountReady(
            providerType = "CEX",
            feeToken = SendWithSwapAnalyticEvents.FeeTokenKind.COIN,
            isReduced = true,
            requotes = 2,
            durationMillis = 2500L,
        )

        // Assert
        assertThat(event.id).isEqualTo("[Token / Send] Send With Swap Amount Ready")
        assertThat(event.params).isEqualTo(
            mapOf(
                "Provider Type" to "CEX",
                "Fee Token" to "Coin",
                "Reduced" to "Yes",
                "Requotes" to "2",
                "Duration" to "2500",
            ),
        )
    }

    @Test
    fun `GIVEN fee loaded event WHEN built THEN id and params follow the spec`() {
        // Act
        val event = SendWithSwapAnalyticEvents.FeeLoaded(
            providerType = "CEX",
            feeToken = SendWithSwapAnalyticEvents.FeeTokenKind.TOKEN,
            isSuccess = false,
            durationMillis = 700L,
        )

        // Assert
        assertThat(event.id).isEqualTo("[Token / Send] Send With Swap Fee Loaded")
        assertThat(event.params).isEqualTo(
            mapOf(
                "Provider Type" to "CEX",
                "Fee Token" to "Token",
                "Result" to "Error",
                "Duration" to "700",
            ),
        )
    }

    @ParameterizedTest
    @CsvSource("COIN, Coin", "TOKEN, Token", "AUTO, Auto")
    fun `GIVEN fee token kind WHEN fee loaded built THEN Fee Token follows the spec`(kind: String, expected: String) {
        // Act
        val event = SendWithSwapAnalyticEvents.FeeLoaded(
            providerType = "CEX",
            feeToken = SendWithSwapAnalyticEvents.FeeTokenKind.valueOf(kind),
            isSuccess = true,
            durationMillis = 0L,
        )

        // Assert
        assertThat(event.params["Fee Token"]).isEqualTo(expected)
    }

    @ParameterizedTest
    @CsvSource("true, Yes, OK", "false, No, Error")
    fun `GIVEN flag WHEN events built THEN Reduced and Result follow the spec`(
        flag: Boolean,
        expectedReduced: String,
        expectedResult: String,
    ) {
        // Act
        val amountReady = SendWithSwapAnalyticEvents.AmountReady(
            providerType = "CEX",
            feeToken = SendWithSwapAnalyticEvents.FeeTokenKind.COIN,
            isReduced = flag,
            requotes = 0,
            durationMillis = 0L,
        )
        val feeLoaded = SendWithSwapAnalyticEvents.FeeLoaded(
            providerType = "CEX",
            feeToken = SendWithSwapAnalyticEvents.FeeTokenKind.COIN,
            isSuccess = flag,
            durationMillis = 0L,
        )

        // Assert
        assertThat(amountReady.params["Reduced"]).isEqualTo(expectedReduced)
        assertThat(feeLoaded.params["Result"]).isEqualTo(expectedResult)
    }
}