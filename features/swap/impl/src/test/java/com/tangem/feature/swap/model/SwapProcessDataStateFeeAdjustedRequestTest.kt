package com.tangem.feature.swap.model

import com.google.common.truth.Truth.assertThat
import com.tangem.feature.swap.createQuotesLoadedState
import com.tangem.feature.swap.createSwapCurrencyStatus
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.ExchangeProviderType
import com.tangem.feature.swap.domain.models.domain.SwapBalanceStatus
import com.tangem.feature.swap.domain.models.domain.SwapProvider
import com.tangem.feature.swap.mcp.createCoin
import com.tangem.feature.swap.mcp.createToken
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

internal class SwapProcessDataStateFeeAdjustedRequestTest {

    private val from = createSwapCurrencyStatus(currency = createCoin())
    private val to = createSwapCurrencyStatus(currency = createToken())
    private val otherTo = createSwapCurrencyStatus(currency = createToken(contractAddress = "0xOther", symbol = "USDC"))
    private val provider = SwapProvider(
        providerId = "changelly",
        name = "Changelly",
        type = ExchangeProviderType.CEX,
        imageLarge = "",
        termsOfUse = null,
        privacyPolicy = null,
        slippage = null,
        isCustomSlippageSupported = false,
    )

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class WithFeeAdjustedRequestFor {

        @ParameterizedTest
        @ProvideTestModels
        fun withFeeAdjustedRequestFor(model: RequoteModel) {
            // Arrange
            val dataState = dataState(requestedAmount = model.requestedAmount)
            val state = createQuotesLoadedState(
                provider = provider,
                fromAmount = model.quotedAmount,
                from = from,
                to = to,
                balanceStatus = model.balanceStatus,
            )

            // Act
            val actual = dataState.withFeeAdjustedRequestFor(state)?.requestAmount

            // Assert
            assertThat(actual).isEqualTo(model.expectedRequestAmount)
        }

        private fun provideTestModels() = listOf(
            RequoteModel(
                name = "GIVEN entered amount quoted WHEN fee cuts it THEN re-quote the cut amount",
                quotedAmount = ENTERED,
                balanceStatus = feeAdjusted("0.99"),
                expectedRequestAmount = "0.99",
            ),
            RequoteModel(
                name = "GIVEN cut amount quoted WHEN fee unchanged THEN no re-quote",
                requestedAmount = "0.99",
                quotedAmount = "0.99",
                balanceStatus = feeAdjusted("0.99"),
                expectedRequestAmount = null,
            ),
            RequoteModel(
                name = "GIVEN cut amount quoted with another scale WHEN fee unchanged THEN no re-quote",
                requestedAmount = "0.99",
                quotedAmount = "0.9900",
                balanceStatus = feeAdjusted("0.99"),
                expectedRequestAmount = null,
            ),
            RequoteModel(
                name = "GIVEN cut amount quoted WHEN fee rose THEN re-quote the new cut",
                requestedAmount = "0.99",
                quotedAmount = "0.99",
                balanceStatus = feeAdjusted("0.985"),
                expectedRequestAmount = "0.985",
            ),
            RequoteModel(
                name = "GIVEN cut amount quoted WHEN entered amount fits whole THEN re-quote the entered amount",
                requestedAmount = "0.99",
                quotedAmount = "0.99",
                balanceStatus = SwapBalanceStatus.Sufficient,
                expectedRequestAmount = ENTERED,
            ),
            RequoteModel(
                name = "GIVEN cut amount requested WHEN state answers the older request THEN ignored",
                requestedAmount = "0.99",
                quotedAmount = ENTERED,
                balanceStatus = feeAdjusted("0.98"),
                expectedRequestAmount = null,
            ),
            RequoteModel(
                name = "GIVEN entered amount quoted WHEN it fits THEN no re-quote",
                quotedAmount = ENTERED,
                balanceStatus = SwapBalanceStatus.Sufficient,
                expectedRequestAmount = null,
            ),
        )
    }

    @Nested
    inner class RequestAmount {

        @Test
        fun `GIVEN cut amount requested WHEN pair and amount unchanged THEN cut amount requested`() {
            // Arrange
            val dataState = dataState(requestedAmount = "0.99")

            // Act
            val actual = dataState.requestAmount

            // Assert
            assertThat(actual).isEqualTo("0.99")
        }

        @Test
        fun `GIVEN cut amount requested WHEN amount changed THEN new amount requested`() {
            // Arrange
            val dataState = dataState(requestedAmount = "0.99")

            // Act
            val actual = dataState.copy(amount = "0.5").requestAmount

            // Assert
            assertThat(actual).isEqualTo("0.5")
        }

        @Test
        fun `GIVEN cut amount requested WHEN pair changed THEN entered amount requested`() {
            // Arrange
            val dataState = dataState(requestedAmount = "0.99")

            // Act
            val actual = dataState.copy(toSwapCurrencyStatus = otherTo).requestAmount

            // Assert
            assertThat(actual).isEqualTo(ENTERED)
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class IsRequestFeeAdjusted {

        @ParameterizedTest
        @ProvideTestModels
        fun isRequestFeeAdjusted(model: FeeAdjustedModel) {
            // Act
            val actual = model.dataState.isRequestFeeAdjusted

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            FeeAdjustedModel(
                name = "GIVEN cut amount requested WHEN amount unchanged THEN fee adjusted",
                dataState = dataState(requestedAmount = "0.99"),
                expected = true,
            ),
            FeeAdjustedModel(
                name = "GIVEN cut requested for an earlier amount WHEN amount changed THEN not fee adjusted",
                dataState = dataState(requestedAmount = "0.99").copy(amount = "0.5"),
                expected = false,
            ),
            FeeAdjustedModel(
                name = "GIVEN no cut requested WHEN asked THEN not fee adjusted",
                dataState = dataState(),
                expected = false,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class IsSelectedQuoteForRequest {

        @ParameterizedTest
        @ProvideTestModels
        fun isSelectedQuoteForRequest(model: SelectedQuoteModel) {
            // Arrange
            val dataState = dataState(requestedAmount = model.requestedAmount).copy(selectedProvider = provider)
            val state = createQuotesLoadedState(
                provider = model.quoteProvider,
                fromAmount = model.quotedAmount,
                from = from,
                to = to,
                balanceStatus = SwapBalanceStatus.Sufficient,
            )

            // Act
            val actual = dataState.isSelectedQuoteForRequest(state)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            SelectedQuoteModel(
                name = "GIVEN selected provider quoted the entered amount WHEN asked THEN true",
                quotedAmount = ENTERED,
                expected = true,
            ),
            SelectedQuoteModel(
                name = "GIVEN selected provider quoted the cut amount WHEN cut requested THEN true",
                requestedAmount = "0.99",
                quotedAmount = "0.99",
                expected = true,
            ),
            SelectedQuoteModel(
                name = "GIVEN quote of an earlier amount WHEN asked THEN false",
                quotedAmount = "1015",
                expected = false,
            ),
            SelectedQuoteModel(
                name = "GIVEN another provider's quote WHEN asked THEN false",
                quotedAmount = ENTERED,
                quoteProvider = provider.copy(providerId = "1inch", type = ExchangeProviderType.DEX),
                expected = false,
            ),
        )
    }

    private fun dataState(requestedAmount: String? = null) = SwapProcessDataState(
        fromSwapCurrencyStatus = from,
        toSwapCurrencyStatus = to,
        amount = ENTERED,
        feeAdjustedRequest = requestedAmount?.let {
            FeeAdjustedRequest(quoteKey = SlippageQuoteKey(from, to, ENTERED), amount = it)
        },
    )

    private fun feeAdjusted(amount: String) = SwapBalanceStatus.FeeAdjustedAmount(
        adjustedAmount = SwapAmount(BigDecimal(amount), DECIMALS),
    )

    data class RequoteModel(
        val name: String,
        val quotedAmount: String,
        val balanceStatus: SwapBalanceStatus,
        val expectedRequestAmount: String?,
        val requestedAmount: String? = null,
    ) {
        override fun toString() = name
    }

    inner class SelectedQuoteModel(
        val name: String,
        val quotedAmount: String,
        val expected: Boolean,
        val requestedAmount: String? = null,
        val quoteProvider: SwapProvider = provider,
    ) {
        override fun toString() = name
    }

    data class FeeAdjustedModel(val name: String, val dataState: SwapProcessDataState, val expected: Boolean) {
        override fun toString() = name
    }

    private companion object {
        const val ENTERED = "1.0"
        const val DECIMALS = 18
    }
}