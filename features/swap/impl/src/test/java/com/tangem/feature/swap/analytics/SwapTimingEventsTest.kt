package com.tangem.feature.swap.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.core.analytics.models.AnalyticsEvent
import com.tangem.feature.swap.analytics.SwapEvents.FeeTokenKind
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigInteger

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SwapTimingEventsTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN swap timing event WHEN built THEN id and params follow the spec`(model: EventModel) {
        // Act
        val event = model.event

        // Assert
        assertThat(event.id to event.params).isEqualTo(model.expectedId to model.expectedParams)
    }

    private fun provideTestModels() = listOf(
        EventModel(
            name = "GIVEN amount ready with a token fee and a cut THEN Yes and Token",
            event = SwapEvents.AmountReady(
                providerType = "DEX",
                feeToken = FeeTokenKind.TOKEN,
                isReduced = true,
                requotes = 2,
                durationMillis = 3400L,
            ),
            expectedId = "[Swap] Amount Ready",
            expectedParams = mapOf(
                "Flow" to "Swap",
                "Provider Type" to "DEX",
                "Fee Token" to "Token",
                "Reduced" to "Yes",
                "Requotes" to "2",
                "Duration" to "3400",
            ),
        ),
        EventModel(
            name = "GIVEN amount ready with a coin fee and no cut THEN No and Coin",
            event = SwapEvents.AmountReady(
                providerType = "CEX",
                feeToken = FeeTokenKind.COIN,
                isReduced = false,
                requotes = 0,
                durationMillis = 900L,
            ),
            expectedId = "[Swap] Amount Ready",
            expectedParams = mapOf(
                "Flow" to "Swap",
                "Provider Type" to "CEX",
                "Fee Token" to "Coin",
                "Reduced" to "No",
                "Requotes" to "0",
                "Duration" to "900",
            ),
        ),
        EventModel(
            name = "GIVEN fee loaded with an auto token THEN OK and Auto",
            event = SwapEvents.FeeLoaded(
                providerType = "DEX",
                feeToken = FeeTokenKind.AUTO,
                isSuccess = true,
                durationMillis = 5500L,
            ),
            expectedId = "[Swap] Fee Loaded",
            expectedParams = mapOf(
                "Flow" to "Swap",
                "Provider Type" to "DEX",
                "Fee Token" to "Auto",
                "Result" to "OK",
                "Duration" to "5500",
            ),
        ),
        EventModel(
            name = "GIVEN fee load failed THEN Error",
            event = SwapEvents.FeeLoaded(
                providerType = "CEX",
                feeToken = FeeTokenKind.COIN,
                isSuccess = false,
                durationMillis = 120L,
            ),
            expectedId = "[Swap] Fee Loaded",
            expectedParams = mapOf(
                "Flow" to "Swap",
                "Provider Type" to "CEX",
                "Fee Token" to "Coin",
                "Result" to "Error",
                "Duration" to "120",
            ),
        ),
        EventModel(
            name = "GIVEN sent gas patched by 12% WHEN fee sent THEN gas ratio is 112",
            event = SwapEvents.FeeSent(
                providerType = "DEX",
                providerId = "1inch",
                network = "polygon-pos",
                feeToken = FeeTokenKind.COIN,
                expressGas = BigInteger("218000"),
                sentGas = BigInteger("244160"),
            ),
            expectedId = "[Swap] Fee Sent",
            expectedParams = mapOf(
                "Flow" to "Swap",
                "Provider Type" to "DEX",
                "Provider" to "1inch",
                "Network" to "polygon-pos",
                "Fee Token" to "Coin",
                "Express Gas" to "218000",
                "Sent Gas" to "244160",
                "Gas Ratio" to "112",
            ),
        ),
        EventModel(
            name = "GIVEN gasless fee below the Express gas WHEN fee sent THEN gas ratio rounds half up",
            event = SwapEvents.FeeSent(
                providerType = "DEX_BRIDGE",
                providerId = "li-fi",
                network = "ethereum",
                feeToken = FeeTokenKind.TOKEN,
                expressGas = BigInteger("200000"),
                sentGas = BigInteger("151000"),
            ),
            expectedId = "[Swap] Fee Sent",
            expectedParams = mapOf(
                "Flow" to "Swap",
                "Provider Type" to "DEX_BRIDGE",
                "Provider" to "li-fi",
                "Network" to "ethereum",
                "Fee Token" to "Token",
                "Express Gas" to "200000",
                "Sent Gas" to "151000",
                "Gas Ratio" to "76",
            ),
        ),
    )

    data class EventModel(
        val name: String,
        val event: AnalyticsEvent,
        val expectedId: String,
        val expectedParams: Map<String, String>,
    ) {
        override fun toString() = name
    }
}