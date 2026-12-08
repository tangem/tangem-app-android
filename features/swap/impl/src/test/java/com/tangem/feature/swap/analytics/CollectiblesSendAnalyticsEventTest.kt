package com.tangem.feature.swap.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.account.MoneyAccountCurrency
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.swap.SwapFeatureEntry.AccountFlow
import com.tangem.test.core.ProvideTestModels
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class CollectiblesSendAnalyticsEventTest {

    private val usdt: CryptoCurrency = mockk(relaxed = true) {
        every { symbol } returns "USDT"
        every { network.name } returns "Ethereum"
    }
    private val usdc: CryptoCurrency = mockk(relaxed = true) {
        every { symbol } returns "USDC"
        every { network.name } returns "Solana"
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a Packs flow WHEN created THEN id and params match the spec`(model: PacksFlowModel) {
        // Act
        val actual = CollectiblesSendAnalyticsEvent.createOrNull(
            accountFlow = model.accountFlow,
            sendCurrency = usdt,
            receiveCurrency = model.receiveCurrency,
            amount = model.amount,
            providerName = model.providerName,
        )

        // Assert
        assertThat(actual?.id).isEqualTo("[Collectibles Account Main Screen] Button - Send")
        assertThat(actual?.params).isEqualTo(model.expectedParams)
    }

    @ParameterizedTest
    @MethodSource("provideOtherFlows")
    fun `GIVEN a non-Packs flow WHEN created THEN no event`(accountFlow: AccountFlow?) {
        // Act
        val actual = CollectiblesSendAnalyticsEvent.createOrNull(
            accountFlow = accountFlow,
            sendCurrency = usdt,
            receiveCurrency = usdc,
            amount = BigDecimal.TEN,
            providerName = "Jupiter",
        )

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN no send currency WHEN created THEN no event`() {
        // Act
        val actual = CollectiblesSendAnalyticsEvent.createOrNull(
            accountFlow = AccountFlow.CollectiblesTopUp,
            sendCurrency = null,
            receiveCurrency = usdc,
            amount = BigDecimal.TEN,
            providerName = null,
        )

        // Assert
        assertThat(actual).isNull()
    }

    private fun provideTestModels() = listOf(
        PacksFlowModel(
            accountFlow = AccountFlow.CollectiblesTopUp,
            receiveCurrency = usdc,
            amount = BigDecimal("25.500"),
            providerName = "Jupiter",
            expectedParams = mapOf(
                "Direction" to "Funds",
                "Receive Method" to "Wallet",
                "Amount" to "25.5",
                "Send Token" to "USDT",
                "Send Blockchain" to "Ethereum",
                "Receive Token" to "USDC",
                "Receive Blockchain" to "Solana",
                "Provider" to "Jupiter",
            ),
        ),
        PacksFlowModel(
            accountFlow = AccountFlow.CollectiblesWithdraw,
            receiveCurrency = usdc,
            amount = BigDecimal("10"),
            providerName = null,
            expectedParams = mapOf(
                "Direction" to "Withdraw",
                "Receive Method" to "Wallet",
                "Amount" to "10",
                "Send Token" to "USDT",
                "Send Blockchain" to "Ethereum",
                "Receive Token" to "USDC",
                "Receive Blockchain" to "Solana",
            ),
        ),
        PacksFlowModel(
            accountFlow = AccountFlow.CollectiblesTopUp,
            receiveCurrency = null,
            amount = null,
            providerName = null,
            expectedParams = mapOf(
                "Direction" to "Funds",
                "Receive Method" to "Wallet",
                "Send Token" to "USDT",
                "Send Blockchain" to "Ethereum",
            ),
        ),
    )

    private fun provideOtherFlows() = listOf(
        null,
        AccountFlow.TopUp,
        AccountFlow.Withdraw,
        AccountFlow.PredictionTopUp,
        AccountFlow.PredictionWithdraw,
        AccountFlow.MoneyTopUp,
        AccountFlow.MoneyWithdraw(MoneyAccountCurrency.USD),
    )

    data class PacksFlowModel(
        val accountFlow: AccountFlow,
        val receiveCurrency: CryptoCurrency?,
        val amount: BigDecimal?,
        val providerName: String?,
        val expectedParams: Map<String, String>,
    )
}