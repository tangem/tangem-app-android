package com.tangem.domain.polymarket.model

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.math.BigDecimal

internal class PolymarketLiveBuyTermsTest {

    @Test
    fun `GIVEN a deep book WHEN spending 72 at two percent slippage THEN the iOS quote is reproduced`() {
        // Arrange
        val book = book("0.72" to "1000")

        // Act
        val quote = requireNotNull(terms().quote(book, BigDecimal("72"), BigDecimal("2")))

        // Assert
        assertThat(quote.status).isEqualTo(PredictionQuoteStatus.FULL)
        assertDecimal("97.95918", quote.shares)
        assertDecimal("100", quote.expectedExecutionAmount)
        assertDecimal("0.735", quote.worstCasePrice)
        assertDecimal("1.008", quote.fees.market)
        assertDecimal("1.8", quote.fees.builder)
        assertDecimal("74.808", quote.total)
    }

    @Test
    fun `GIVEN multiple ask levels WHEN one exceeds the cap THEN only executable depth sets the partial fill price`() {
        // Arrange
        val asks = book("0.50" to "100", "0.52" to "1000")

        // Act
        val quote = requireNotNull(terms("0.01").quote(asks, BigDecimal("100"), BigDecimal("2")))

        // Assert
        assertThat(quote.status).isEqualTo(PredictionQuoteStatus.PARTIAL)
        assertDecimal("0.50", quote.averagePrice)
        assertDecimal("0.51", quote.worstCasePrice)
        assertDecimal("100", quote.notional)
    }

    @Test
    fun `GIVEN only a best ask WHEN quoting THEN the cap rounds down to the tick and fees to five decimals`() {
        // Arrange
        val top = PolymarketBuyBook(BigDecimal("0.72"), asks = null)

        // Act
        val quote = requireNotNull(terms().quote(top, BigDecimal("72"), BigDecimal("2")))

        // Assert
        assertDecimal("0.734", quote.worstCasePrice)
        assertDecimal("98.09264", quote.shares)
        assertDecimal("100", quote.expectedExecutionAmount)
        assertDecimal("74.808", quote.total)
    }

    @ParameterizedTest
    @CsvSource(
        "0.001, 0.72, false",
        "0.001, 0.7205, true",
        "0.001, 0.999, false",
        "0.01, 0.725, true",
        "0.01, 0.70, false",
        "0.01, 0.01, false",
        "0.01, 0.005, true",
    )
    fun `GIVEN a tick WHEN checking an ask THEN only a price off the tick grid is off tick`(
        tick: String,
        price: String,
        expected: Boolean,
    ) {
        // Act
        val actual = terms(tick).isOffTick(BigDecimal(price))

        // Assert
        assertThat(actual).isEqualTo(expected)
    }

    private fun assertDecimal(expected: String, actual: BigDecimal) =
        assertThat(actual.compareTo(BigDecimal(expected))).isEqualTo(0)

    private fun book(vararg asks: Pair<String, String>) = PolymarketBuyBook(
        BigDecimal(asks.first().first),
        asks.map { (price, size) -> PolymarketBuyBook.Level(BigDecimal(price), BigDecimal(size)) },
    )

    private fun terms(tick: String = "0.001"): PolymarketLiveBuyTerms {
        val reference = PredictionOrderQuote(
            status = PredictionQuoteStatus.FULL, side = PredictionOrderSide.BUY, shares = BigDecimal.TEN,
            notional = BigDecimal("100"), expectedExecutionAmount = BigDecimal.TEN, averagePrice = BigDecimal("0.72"),
            worstCasePrice = BigDecimal("0.75"), fees = PredictionOrderFees(BigDecimal.ZERO, BigDecimal("2.5"), BigDecimal("2.5")),
            total = BigDecimal("102.5"), builderCode = "builder", minOrderSize = BigDecimal.ONE, minOrderAmount = null,
            tickSize = BigDecimal(tick), isLive = false, version = PolymarketMarketVersion.V2, exchange = null,
            signingDomainVersion = "2",
        )
        return requireNotNull(PolymarketLiveBuyTerms.from(reference, PolymarketClobMarketInfo(null, BigDecimal("0.05"), 1)))
    }
}