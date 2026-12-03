package com.tangem.features.swap.v2.impl.amount.model.transformers

import com.google.common.truth.Truth.assertThat
import com.tangem.common.ui.amountScreen.models.AmountFieldModel
import com.tangem.common.ui.amountScreen.models.AmountState
import com.tangem.common.ui.amountScreen.models.EnterAmountBoundary
import com.tangem.core.ui.components.atoms.text.TextEllipsis
import com.tangem.core.ui.extensions.TextReference
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.express.models.ExpressError
import com.tangem.domain.express.models.ExpressProvider
import com.tangem.domain.express.models.ExpressProviderType
import com.tangem.domain.express.models.ExpressRateType
import com.tangem.domain.models.currency.CryptoCurrencyStatus
import com.tangem.domain.swap.models.SwapAmountType
import com.tangem.domain.swap.models.SwapCurrencies
import com.tangem.domain.swap.models.SwapDirection
import com.tangem.domain.swap.models.SwapRateMode
import com.tangem.domain.tokens.model.Amount
import com.tangem.features.swap.v2.impl.amount.entity.SwapAmountFieldUM
import com.tangem.features.swap.v2.impl.amount.entity.SwapAmountUM
import com.tangem.features.swap.v2.impl.common.entity.SwapQuoteUM
import io.mockk.every
import io.mockk.mockk
import kotlinx.collections.immutable.persistentListOf
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class SwapAmountSelectQuoteTransformerTest {

    private val provider = ExpressProvider(
        providerId = "test-provider",
        name = "Test Provider",
        type = ExpressProviderType.CEX,
        imageLarge = "",
        termsOfUse = null,
        privacyPolicy = null,
        slippage = null,
    )

    @Test
    fun `GIVEN fixed mode quote with fromAmount exceeding primary balance WHEN transform THEN isPrimaryButtonEnabled is false`() {
        // GIVEN
        val prevState = buildContentState(
            selectedAmountType = SwapAmountType.To,
            primaryBalance = BigDecimal("10"),
        )
        val quote = buildContentQuote(fromAmount = BigDecimal("20"), toAmount = BigDecimal("1"))
        val transformer = buildTransformer(quoteUM = quote)

        // WHEN
        val result = transformer.transform(prevState)

        // THEN
        val content = result as SwapAmountUM.Content
        assertThat(content.isPrimaryButtonEnabled).isFalse()
        assertThat(content.selectedQuote).isEqualTo(quote)
    }

    @Test
    fun `GIVEN fixed mode quote with fromAmount within primary balance WHEN transform THEN isPrimaryButtonEnabled is true`() {
        // GIVEN
        val prevState = buildContentState(
            selectedAmountType = SwapAmountType.To,
            primaryBalance = BigDecimal("100"),
        )
        val quote = buildContentQuote(fromAmount = BigDecimal("20"), toAmount = BigDecimal("1"))
        val transformer = buildTransformer(quoteUM = quote)

        // WHEN
        val result = transformer.transform(prevState)

        // THEN
        val content = result as SwapAmountUM.Content
        assertThat(content.isPrimaryButtonEnabled).isTrue()
    }

    @Test
    fun `GIVEN float mode with selectedAmountType From WHEN transform THEN isPrimaryButtonEnabled is true regardless of fromAmount`() {
        // GIVEN
        val prevState = buildContentState(
            selectedAmountType = SwapAmountType.From,
            primaryBalance = BigDecimal("10"),
        )
        // fromAmount > balance, but we're in From-mode so the check must not fire
        val quote = buildContentQuote(fromAmount = BigDecimal("20"), toAmount = BigDecimal("1"))
        val transformer = buildTransformer(quoteUM = quote)

        // WHEN
        val result = transformer.transform(prevState)

        // THEN
        val content = result as SwapAmountUM.Content
        assertThat(content.isPrimaryButtonEnabled).isTrue()
    }

    @Test
    fun `GIVEN quote is SwapQuoteUM Error WHEN transform THEN isPrimaryButtonEnabled is false`() {
        // GIVEN
        val prevState = buildContentState(
            selectedAmountType = SwapAmountType.To,
            primaryBalance = BigDecimal("100"),
        )
        val errorQuote = SwapQuoteUM.Error(
            provider = provider,
            expressError = ExpressError.InternalError(code = 500),
        )
        val transformer = buildTransformer(quoteUM = errorQuote)

        // WHEN
        val result = transformer.transform(prevState)

        // THEN
        val content = result as SwapAmountUM.Content
        assertThat(content.isPrimaryButtonEnabled).isFalse()
        assertThat(content.selectedQuote).isEqualTo(errorQuote)
    }

    @Test
    fun `GIVEN prevState is SwapAmountUM Empty WHEN transform THEN returns the same state`() {
        // GIVEN
        val prevState = SwapAmountUM.Empty(swapDirection = SwapDirection.Direct)
        val quote = buildContentQuote(fromAmount = BigDecimal("20"), toAmount = BigDecimal("1"))
        val transformer = buildTransformer(quoteUM = quote)

        // WHEN
        val result = transformer.transform(prevState)

        // THEN
        assertThat(result).isEqualTo(prevState)
    }

    @Test
    fun `GIVEN quote for the fee-adjusted amount WHEN transform THEN field keeps the entered amount`() {
        // Arrange
        val prevState = buildEnteredFromState(feeAdjustedAmount = FEE_ADJUSTED)
        val quote = buildContentQuote(fromAmount = FEE_ADJUSTED, toAmount = BigDecimal("1"))

        // Act
        val result = buildEchoingTransformer(quote).transform(prevState) as SwapAmountUM.Content

        // Assert
        assertThat(result.enteredFromAmount).isEqualTo(ENTERED)
    }

    @Test
    fun `GIVEN fee-adjusted quote for another pair WHEN transform THEN field takes the quoted from amount`() {
        // Arrange
        val state = buildEnteredFromState(feeAdjustedAmount = FEE_ADJUSTED)
        val otherPairQuote = requireNotNull(state.feeAdjustedQuote).let { quote ->
            quote.copy(key = quote.key.copy(toCurrencyId = state.primaryCryptoCurrencyStatus.currency.id))
        }
        val prevState = state.copy(feeAdjustedQuote = otherPairQuote)
        val quote = buildContentQuote(fromAmount = FEE_ADJUSTED, toAmount = BigDecimal("1"))

        // Act
        val result = buildEchoingTransformer(quote).transform(prevState) as SwapAmountUM.Content

        // Assert
        assertThat(result.enteredFromAmount).isEqualTo(FEE_ADJUSTED)
    }

    @Test
    fun `GIVEN quote for the entered amount WHEN transform THEN field takes the quoted from amount`() {
        // Arrange
        val prevState = buildEnteredFromState(feeAdjustedAmount = null)
        val quote = buildContentQuote(fromAmount = FEE_ADJUSTED, toAmount = BigDecimal("1"))

        // Act
        val result = buildEchoingTransformer(quote).transform(prevState) as SwapAmountUM.Content

        // Assert
        assertThat(result.enteredFromAmount).isEqualTo(FEE_ADJUSTED)
    }

    private fun buildEchoingTransformer(quoteUM: SwapQuoteUM) = SwapAmountSelectQuoteTransformer(
        quoteUM = quoteUM,
        secondaryMaximumAmountBoundary = null,
        secondaryMinimumAmountBoundary = null,
        isNeedApplyFCARestrictions = false,
        isBalanceHidden = false,
        primaryMaximumAmountBoundary = EnterAmountBoundary(amount = ENTERED, fiatRate = null),
        primaryMinimumAmountBoundary = null,
        primaryFiatRateUSD = null,
        secondaryFiatRateUSD = null,
    )

    private fun buildEnteredFromState(feeAdjustedAmount: BigDecimal?): SwapAmountUM.Content {
        val state = buildContentState(selectedAmountType = SwapAmountType.From, primaryBalance = ENTERED).copy(
            secondaryCryptoCurrencyStatus = mockk(relaxed = true),
            primaryAmount = SwapAmountFieldUM.Content(
                amountType = SwapAmountType.From,
                amountField = enteredAmountState(),
                title = TextReference.EMPTY,
                subtitleLeft = TextReference.EMPTY,
                subtitleRight = TextReference.EMPTY,
                subtitleEllipsisLeft = TextEllipsis.End,
                subtitleEllipsisRight = TextEllipsis.End,
                isClickEnabled = true,
                shouldShowApproximatePrefix = false,
            ),
            swapRateType = ExpressRateType.Float,
            swapRateMode = SwapRateMode.FLOAT_ONLY,
        )
        val key = requireNotNull(state.feeAdjustedQuoteKey)
        return state.copy(feeAdjustedQuote = feeAdjustedAmount?.let { SwapAmountUM.FeeAdjustedQuote(key, it) })
    }

    private fun enteredAmountState(): AmountState.Data = AmountState.Data(
        isPrimaryButtonEnabled = true,
        accountTitleUM = mockk(relaxed = true),
        availableBalanceCrypto = TextReference.EMPTY,
        availableBalanceFiat = TextReference.EMPTY,
        tokenName = TextReference.EMPTY,
        tokenIconState = mockk(relaxed = true),
        amountTextField = AmountFieldModel(
            value = ENTERED.toPlainString(),
            onValueChange = {},
            keyboardOptions = mockk(relaxed = true),
            keyboardActions = mockk(relaxed = true),
            cryptoAmount = Amount(currencySymbol = "BTC", value = ENTERED, decimals = 8),
            fiatAmount = Amount(currencySymbol = "USD", value = BigDecimal.ZERO, decimals = 2),
            isFiatValue = false,
            fiatValue = "0",
            isFiatUnavailable = false,
            isValuePasted = false,
            onValuePastedTriggerDismiss = {},
            isError = false,
            isWarning = false,
            error = TextReference.EMPTY,
        ),
        appCurrency = AppCurrency.Default,
    )

    private fun buildTransformer(quoteUM: SwapQuoteUM): SwapAmountSelectQuoteTransformer {
        return SwapAmountSelectQuoteTransformer(
            quoteUM = quoteUM,
            secondaryMaximumAmountBoundary = null,
            secondaryMinimumAmountBoundary = null,
            isNeedApplyFCARestrictions = false,
            isBalanceHidden = false,
            primaryMaximumAmountBoundary = null,
            primaryMinimumAmountBoundary = null,
            primaryFiatRateUSD = null,
            secondaryFiatRateUSD = null,
        )
    }

    private fun buildContentQuote(fromAmount: BigDecimal, toAmount: BigDecimal): SwapQuoteUM.Content {
        return SwapQuoteUM.Content(
            provider = provider,
            toAmount = toAmount,
            fromAmount = fromAmount,
            toAmountValue = TextReference.EMPTY,
            fromAmountValue = TextReference.EMPTY,
            diffPercent = SwapQuoteUM.Content.DifferencePercent.Empty,
            isSingleProvider = true,
            rate = TextReference.EMPTY,
            quoteId = null,
        )
    }

    private fun buildContentState(
        selectedAmountType: SwapAmountType,
        primaryBalance: BigDecimal?,
    ): SwapAmountUM.Content {
        val primaryStatus = mockk<CryptoCurrencyStatus>(relaxed = true).also { status ->
            every { status.value.amount } returns primaryBalance
            every { status.value.fiatRate } returns null
            every { status.value.fiatAmount } returns null
            every { status.currency.symbol } returns "BTC"
            every { status.currency.decimals } returns 8
        }
        return SwapAmountUM.Content(
            isPrimaryButtonEnabled = false,
            swapDirection = SwapDirection.Direct,
            selectedAmountType = selectedAmountType,
            primaryAmount = SwapAmountFieldUM.Empty(SwapAmountType.From),
            secondaryAmount = SwapAmountFieldUM.Empty(SwapAmountType.To),
            primaryCryptoCurrencyStatus = primaryStatus,
            secondaryCryptoCurrencyStatus = null,
            swapRateType = ExpressRateType.Fixed,
            swapRateMode = SwapRateMode.FIXED_ONLY,
            priceImpact = null,
            swapCurrencies = SwapCurrencies.EMPTY,
            swapQuotes = persistentListOf(),
            selectedQuote = SwapQuoteUM.Empty,
            isShowFCAWarning = false,
            appCurrency = null,
            isShowBestRateAnimation = false,
        )
    }

    private companion object {
        val ENTERED = BigDecimal("1.5")
        val FEE_ADJUSTED = BigDecimal("1.49")
    }
}