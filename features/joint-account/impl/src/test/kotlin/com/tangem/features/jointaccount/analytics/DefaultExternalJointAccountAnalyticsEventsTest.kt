package com.tangem.features.jointaccount.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.common.test.domain.token.MockCryptoCurrencyFactory
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.jointaccount.analytics.ExternalJointAccountAnalyticsEvents.FakedoorAction
import com.tangem.features.jointaccount.analytics.ExternalJointAccountAnalyticsEvents.FakedoorSource
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultExternalJointAccountAnalyticsEventsTest {

    private val factory = DefaultExternalJointAccountAnalyticsEvents()

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN fakedoor input WHEN fakedoorPopupDisplayed THEN id and params match the spec`(model: FakedoorModel) {
        // Act
        val event = factory.fakedoorPopupDisplayed(
            source = model.source,
            action = model.action,
            currency = model.currency,
        )

        // Assert
        assertThat(EventSpec(id = event.id, params = event.params)).isEqualTo(model.expected)
    }

    private fun provideTestModels(): List<FakedoorModel> {
        val ethereum = MockCryptoCurrencyFactory().ethereum
        return listOf(
            FakedoorModel(
                source = FakedoorSource.WalletConnect,
                action = FakedoorAction.Connect,
                currency = null,
                expected = fakedoor("Source" to "WalletConnect", "Action" to "Connect"),
            ),
            FakedoorModel(
                source = FakedoorSource.MainScreenSwap,
                action = FakedoorAction.Swap,
                currency = ethereum,
                expected = fakedoor(
                    "Source" to "Main Screen Swap",
                    "Action" to "Swap",
                    "Blockchain" to ethereum.network.name,
                    "Token" to ethereum.symbol,
                ),
            ),
            FakedoorModel(
                source = FakedoorSource.Transfer,
                action = FakedoorAction.SwapAndSend,
                currency = ethereum,
                expected = fakedoor(
                    "Source" to "Transfer",
                    "Action" to "Swap&Send",
                    "Blockchain" to ethereum.network.name,
                    "Token" to ethereum.symbol,
                ),
            ),
            FakedoorModel(
                source = FakedoorSource.Transfer,
                action = FakedoorAction.Sell,
                currency = ethereum,
                expected = fakedoor(
                    "Source" to "Transfer",
                    "Action" to "Sell",
                    "Blockchain" to ethereum.network.name,
                    "Token" to ethereum.symbol,
                ),
            ),
        )
    }

    private fun fakedoor(vararg params: Pair<String, String>) = EventSpec(
        id = "[Joint Account] Fakedoor Popup Displayed",
        params = mapOf(*params),
    )

    internal data class FakedoorModel(
        val source: FakedoorSource,
        val action: FakedoorAction,
        val currency: CryptoCurrency?,
        val expected: EventSpec,
    )

    internal data class EventSpec(val id: String, val params: Map<String, String>)
}