package com.tangem.domain.polymarket.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PolymarketMarketVersion
import com.tangem.domain.polymarket.model.PredictionOrderFees
import com.tangem.domain.polymarket.model.PredictionOrderQuote
import com.tangem.domain.polymarket.model.PredictionOrderQuoteRequest
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.model.PredictionOrderValidationError
import com.tangem.domain.polymarket.model.PredictionQuoteStatus
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal
import java.math.MathContext

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PredictionOrderQuoteVerifierTest {

    @ParameterizedTest
    @MethodSource("provideLegitQuotes")
    fun `GIVEN a quote that answers its request WHEN verified THEN it is accepted rounding included`(model: VerifyModel) {
        // Act
        val actual = PredictionOrderQuoteVerifier.verify(quote = model.quote, request = model.request)

        // Assert
        assertThat(actual).isEqualTo(Unit.right())
    }

    @ParameterizedTest
    @MethodSource("provideMismatches")
    fun `GIVEN a quote that does not answer its request WHEN verified THEN it is refused with the reason`(
        model: VerifyModel,
    ) {
        // Act
        val actual = PredictionOrderQuoteVerifier.verify(quote = model.quote, request = model.request)

        // Assert
        assertThat(actual).isEqualTo(model.expected?.left())
    }

    private fun provideLegitQuotes() = listOf(
        VerifyModel(
            name = "full buy",
            quote = quote(side = PredictionOrderSide.BUY, notional = "72", shares = "97.95918"),
            request = request(side = PredictionOrderSide.BUY, amount = "72"),
        ),
        VerifyModel(
            name = "partial buy",
            quote = quote(side = PredictionOrderSide.BUY, notional = "50", shares = "68.02721"),
            request = request(side = PredictionOrderSide.BUY, amount = "72"),
        ),
        VerifyModel(
            name = "buy with noise below the collateral grid",
            quote = quote(side = PredictionOrderSide.BUY, notional = "72.0000004", shares = "97.95918"),
            request = request(side = PredictionOrderSide.BUY, amount = "72"),
        ),
        VerifyModel(
            name = "buy at the slippage bound snapped to the tick",
            quote = quote(side = PredictionOrderSide.BUY, notional = "74.2", shares = "100"),
            request = request(side = PredictionOrderSide.BUY, amount = "75"),
        ),
        VerifyModel(
            name = "buy with shares rounded down under a ceiled limit on a tenth tick",
            quote = quote(
                side = PredictionOrderSide.BUY,
                notional = "1",
                shares = "1.666",
                averagePrice = "0.5",
                tickSize = "0.1",
            ),
            request = request(side = PredictionOrderSide.BUY, amount = "1", slippagePercent = "0.01"),
        ),
        VerifyModel(
            name = "buy with shares rounded down under a ceiled limit on a cent tick",
            quote = quote(
                side = PredictionOrderSide.BUY,
                notional = "1",
                shares = "1.1235",
                averagePrice = "0.76",
                tickSize = "0.01",
            ),
            request = request(side = PredictionOrderSide.BUY, amount = "1", slippagePercent = "15.79"),
        ),
        VerifyModel(
            name = "buy with shares rounded down under a ceiled limit on a milli tick",
            quote = quote(
                side = PredictionOrderSide.BUY,
                notional = "1",
                shares = "5.55555",
                averagePrice = "0.177",
                tickSize = "0.001",
            ),
            request = request(side = PredictionOrderSide.BUY, amount = "1", slippagePercent = "1.13"),
        ),
        VerifyModel(
            name = "whole position sale",
            quote = quote(side = PredictionOrderSide.SELL, notional = "8.64", shares = "12.34"),
            request = request(side = PredictionOrderSide.SELL, amount = "12.345678"),
        ),
        VerifyModel(
            name = "dust sale",
            quote = quote(side = PredictionOrderSide.SELL, notional = "0.35", shares = "0.5"),
            request = request(side = PredictionOrderSide.SELL, amount = "0.5"),
        ),
    )

    private fun provideMismatches() = listOf(
        VerifyModel(
            name = "notional above the entered amount",
            quote = quote(side = PredictionOrderSide.BUY, notional = "72.01", shares = "97.97278"),
            request = request(side = PredictionOrderSide.BUY, amount = "72"),
            expected = PredictionOrderValidationError.GivesMoreThanRequested(
                given = BigDecimal("72.01"),
                requested = BigDecimal("72"),
            ),
        ),
        VerifyModel(
            name = "swapped buy legs",
            quote = quote(side = PredictionOrderSide.BUY, notional = "97.95918", shares = "72"),
            request = request(side = PredictionOrderSide.BUY, amount = "72"),
            expected = PredictionOrderValidationError.GivesMoreThanRequested(
                given = BigDecimal("97.95918"),
                requested = BigDecimal("72"),
            ),
        ),
        VerifyModel(
            name = "swapped sell legs",
            quote = quote(side = PredictionOrderSide.SELL, notional = "100", shares = "68.6"),
            request = request(side = PredictionOrderSide.SELL, amount = "100"),
            expected = PredictionOrderValidationError.PriceAboveOne(
                notional = BigDecimal("100"),
                shares = BigDecimal("68.6"),
            ),
        ),
        VerifyModel(
            name = "wrong side",
            quote = quote(side = PredictionOrderSide.SELL, notional = "72", shares = "97.95918"),
            request = request(side = PredictionOrderSide.BUY, amount = "72"),
            expected = PredictionOrderValidationError.QuoteSideMismatch(
                quoted = PredictionOrderSide.SELL,
                requested = PredictionOrderSide.BUY,
            ),
        ),
        VerifyModel(
            name = "more shares than requested",
            quote = quote(side = PredictionOrderSide.SELL, notional = "68.6", shares = "100.000001"),
            request = request(side = PredictionOrderSide.SELL, amount = "100"),
            expected = PredictionOrderValidationError.GivesMoreThanRequested(
                given = BigDecimal("100.000001"),
                requested = BigDecimal("100"),
            ),
        ),
        VerifyModel(
            name = "shares with lost decimals",
            quote = quote(side = PredictionOrderSide.BUY, notional = "72", shares = "0.9795918"),
            request = request(side = PredictionOrderSide.BUY, amount = "72"),
            expected = PredictionOrderValidationError.PriceAboveOne(
                notional = BigDecimal("72"),
                shares = BigDecimal("0.9795918"),
            ),
        ),
        VerifyModel(
            name = "cheap shares with lost decimals",
            quote = quote(side = PredictionOrderSide.BUY, notional = "5", shares = "10", averagePrice = "0.05"),
            request = request(side = PredictionOrderSide.BUY, amount = "5"),
            expected = PredictionOrderValidationError.PriceBeyondSlippage(
                price = BigDecimal("0.5"),
                averagePrice = BigDecimal("0.05"),
                slippagePercent = BigDecimal("3"),
            ),
        ),
        VerifyModel(
            name = "shares one step short of a ceiled limit",
            quote = quote(
                side = PredictionOrderSide.BUY,
                notional = "1",
                shares = "1.1234",
                averagePrice = "0.76",
                tickSize = "0.01",
            ),
            request = request(side = PredictionOrderSide.BUY, amount = "1", slippagePercent = "15.79"),
            expected = PredictionOrderValidationError.PriceBeyondSlippage(
                price = BigDecimal(1_000_000).divide(BigDecimal(1_123_400), MathContext.DECIMAL64),
                averagePrice = BigDecimal("0.76"),
                slippagePercent = BigDecimal("15.79"),
            ),
        ),
        VerifyModel(
            name = "sale far below the market",
            quote = quote(side = PredictionOrderSide.SELL, notional = "0.01", shares = "100"),
            request = request(side = PredictionOrderSide.SELL, amount = "100"),
            expected = PredictionOrderValidationError.PriceBeyondSlippage(
                price = BigDecimal("0.0001"),
                averagePrice = BigDecimal("0.72"),
                slippagePercent = BigDecimal("3"),
            ),
        ),
        VerifyModel(
            name = "sale with no slippage given held to the tick",
            quote = quote(side = PredictionOrderSide.SELL, notional = "69", shares = "100"),
            request = request(side = PredictionOrderSide.SELL, amount = "100", slippagePercent = null),
            expected = PredictionOrderValidationError.PriceBeyondSlippage(
                price = BigDecimal("0.69"),
                averagePrice = BigDecimal("0.72"),
                slippagePercent = BigDecimal.ZERO,
            ),
        ),
        VerifyModel(
            name = "empty shares",
            quote = quote(side = PredictionOrderSide.BUY, notional = "72", shares = "0"),
            request = request(side = PredictionOrderSide.BUY, amount = "72"),
            expected = PredictionOrderValidationError.EmptyLeg(
                notional = BigDecimal("72"),
                shares = BigDecimal("0"),
            ),
        ),
        VerifyModel(
            name = "empty sale proceeds",
            quote = quote(side = PredictionOrderSide.SELL, notional = "0.0000004", shares = "100"),
            request = request(side = PredictionOrderSide.SELL, amount = "100"),
            expected = PredictionOrderValidationError.EmptyLeg(
                notional = BigDecimal("0.0000004"),
                shares = BigDecimal("100"),
            ),
        ),
    )

    internal data class VerifyModel(
        val name: String,
        val quote: PredictionOrderQuote,
        val request: PredictionOrderQuoteRequest,
        val expected: PredictionOrderValidationError? = null,
    ) {
        override fun toString(): String = name
    }

    private fun quote(
        side: PredictionOrderSide,
        notional: String,
        shares: String,
        averagePrice: String = "0.72",
        tickSize: String = "0.001",
    ) = PredictionOrderQuote(
        status = PredictionQuoteStatus.FULL,
        side = side,
        shares = BigDecimal(shares),
        notional = BigDecimal(notional),
        expectedExecutionAmount = BigDecimal(shares),
        averagePrice = BigDecimal(averagePrice),
        worstCasePrice = BigDecimal("0.735"),
        fees = PredictionOrderFees(market = BigDecimal.ZERO, builder = BigDecimal.ZERO, total = BigDecimal.ZERO),
        total = BigDecimal(notional),
        builderCode = "0x" + "00".repeat(n = 31) + "aa",
        minOrderSize = BigDecimal("7"),
        minOrderAmount = null,
        tickSize = BigDecimal(tickSize),
        isLive = false,
        version = PolymarketMarketVersion.V1,
        exchange = null,
        signingDomainVersion = "2",
    )

    private fun request(side: PredictionOrderSide, amount: String, slippagePercent: String? = "3") =
        PredictionOrderQuoteRequest(
            marketId = "market",
            assetId = "1116017998421700000000000000000000000000000000000000000000000000047",
            side = side,
            amount = BigDecimal(amount),
            slippagePercent = slippagePercent?.let(::BigDecimal),
        )
}