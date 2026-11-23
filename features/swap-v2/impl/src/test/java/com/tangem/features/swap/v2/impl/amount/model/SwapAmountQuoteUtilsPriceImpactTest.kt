package com.tangem.features.swap.v2.impl.amount.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.express.models.ExpressProvider
import com.tangem.domain.express.models.ExpressProviderType
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.swap.models.PriceImpactWarning
import com.tangem.domain.swap.models.SwapDirection
import com.tangem.features.swap.v2.impl.common.entity.SwapQuoteUM
import com.tangem.test.core.ProvideTestModels
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class SwapAmountQuoteUtilsPriceImpactTest {

    private val oneUsdCurrencyStatus: CryptoCurrencyStatus = mockk {
        every { value } returns mockk {
            every { fiatRate } returns BigDecimal.ONE
        }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN send amount and quote WHEN price impact calculated THEN warning variant and blocking match the table`(
        model: PriceImpactModel,
    ) {
        // Arrange
        val quote = contentQuote(fromAmount = model.fromUsd.toBigDecimal(), toAmount = model.toUsd.toBigDecimal())

        // Act
        val priceImpact = SwapAmountQuoteUtils.calculatePriceImpact(
            quoteContent = quote,
            swapDirection = SwapDirection.Direct,
            primaryFiatRateUSD = BigDecimal.ONE,
            secondaryFiatRateUSD = BigDecimal.ONE,
            primaryCryptoCurrencyStatus = oneUsdCurrencyStatus,
            secondaryCryptoCurrencyStatus = oneUsdCurrencyStatus,
        )!!
        val actual = PriceImpactResult(
            warning = priceImpact.warningOrNull(isLiquidityWording = model.isLiquidityWording),
            isBlocked = priceImpact.shouldDisableButton(),
        )

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    @Suppress("LongMethod")
    private fun provideTestModels() = listOf(
        // Liquidity impact wording on: amount 5000 USD or less
        PriceImpactModel(fromUsd = "1000", toUsd = "950", isLiquidityWording = true, expected = noWarning),
        PriceImpactModel(
            fromUsd = "1000",
            toUsd = "700",
            isLiquidityWording = true,
            expected = warning(PriceImpactWarning.Moderate.LIQUIDITY_IMPACT_LOW_AMOUNT),
        ),
        PriceImpactModel(
            fromUsd = "1000",
            toUsd = "500",
            isLiquidityWording = true,
            expected = warning(PriceImpactWarning.Moderate.LIQUIDITY_IMPACT_LOW_AMOUNT),
        ),
        PriceImpactModel(
            fromUsd = "1000",
            toUsd = "400",
            isLiquidityWording = true,
            expected = warning(PriceImpactWarning.Severe.LIQUIDITY_EXCEEDED),
        ),
        PriceImpactModel(
            fromUsd = "5000",
            toUsd = "3500",
            isLiquidityWording = true,
            expected = warning(PriceImpactWarning.Moderate.LIQUIDITY_IMPACT_LOW_AMOUNT),
        ),
        PriceImpactModel(
            fromUsd = "5000",
            toUsd = "2000",
            isLiquidityWording = true,
            expected = warning(PriceImpactWarning.Severe.LIQUIDITY_EXCEEDED),
        ),
        // Liquidity impact wording on: amount over 5000 USD
        PriceImpactModel(
            fromUsd = "5000.01",
            toUsd = "3500",
            isLiquidityWording = true,
            expected = warning(PriceImpactWarning.Moderate.LIQUIDITY_IMPACT_HIGH_AMOUNT),
        ),
        PriceImpactModel(
            fromUsd = "5000.01",
            toUsd = "2000",
            isLiquidityWording = true,
            expected = warning(PriceImpactWarning.Severe.TRADE_TOO_LARGE, isBlocked = true),
        ),
        PriceImpactModel(fromUsd = "10000", toUsd = "9500", isLiquidityWording = true, expected = noWarning),
        PriceImpactModel(
            fromUsd = "10000",
            toUsd = "7000",
            isLiquidityWording = true,
            expected = warning(PriceImpactWarning.Moderate.LIQUIDITY_IMPACT_HIGH_AMOUNT),
        ),
        PriceImpactModel(
            fromUsd = "10000",
            toUsd = "4000",
            isLiquidityWording = true,
            expected = warning(PriceImpactWarning.Severe.TRADE_TOO_LARGE, isBlocked = true),
        ),
        // 25 USD or less never warns
        PriceImpactModel(fromUsd = "20", toUsd = "5", isLiquidityWording = true, expected = noWarning),
        // Liquidity impact wording off: the current warnings
        PriceImpactModel(fromUsd = "1000", toUsd = "950", isLiquidityWording = false, expected = noWarning),
        PriceImpactModel(fromUsd = "20", toUsd = "5", isLiquidityWording = false, expected = noWarning),
        PriceImpactModel(
            fromUsd = "1000",
            toUsd = "700",
            isLiquidityWording = false,
            expected = warning(PriceImpactWarning.Moderate.HIGH_PRICE_IMPACT),
        ),
        PriceImpactModel(
            fromUsd = "1000",
            toUsd = "400",
            isLiquidityWording = false,
            expected = warning(PriceImpactWarning.Severe.TRADE_TOO_LARGE),
        ),
        PriceImpactModel(
            fromUsd = "10000",
            toUsd = "7000",
            isLiquidityWording = false,
            expected = warning(PriceImpactWarning.Moderate.HIGH_PRICE_IMPACT),
        ),
        PriceImpactModel(
            fromUsd = "10000",
            toUsd = "4000",
            isLiquidityWording = false,
            expected = warning(PriceImpactWarning.Severe.TRADE_TOO_LARGE, isBlocked = true),
        ),
    )

    private fun warning(warning: PriceImpactWarning, isBlocked: Boolean = false) =
        PriceImpactResult(warning = warning, isBlocked = isBlocked)

    private fun contentQuote(fromAmount: BigDecimal, toAmount: BigDecimal) = SwapQuoteUM.Content(
        provider = ExpressProvider(
            providerId = "p1",
            name = "Test Provider",
            type = ExpressProviderType.DEX,
            imageLarge = "",
            termsOfUse = null,
            privacyPolicy = null,
            slippage = null,
        ),
        toAmount = toAmount,
        fromAmount = fromAmount,
        toAmountValue = TextReference.EMPTY,
        fromAmountValue = TextReference.EMPTY,
        diffPercent = SwapQuoteUM.Content.DifferencePercent.Empty,
        isSingleProvider = false,
        rate = TextReference.EMPTY,
        quoteId = null,
        isRestricted = false,
    )

    data class PriceImpactModel(
        val fromUsd: String,
        val toUsd: String,
        val isLiquidityWording: Boolean,
        val expected: PriceImpactResult,
    )

    data class PriceImpactResult(val warning: PriceImpactWarning?, val isBlocked: Boolean)

    private companion object {
        val noWarning = PriceImpactResult(warning = null, isBlocked = false)
    }
}