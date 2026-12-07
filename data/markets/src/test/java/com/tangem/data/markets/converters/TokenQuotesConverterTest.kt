package com.tangem.data.markets.converters

import com.google.common.truth.Truth.assertThat
import com.tangem.datasource.api.tangemTech.models.QuotesResponse
import com.tangem.domain.markets.TokenQuotes
import com.tangem.domain.models.currency.CryptoCurrency
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class TokenQuotesConverterTest {

    private val tokenId = CryptoCurrency.RawID("ethereum")

    @Test
    fun `GIVEN all changes sent WHEN convert THEN percents become fractions`() {
        // Arrange
        val response = response(
            QuotesResponse.Quote.EMPTY.copy(
                price = BigDecimal("2000"),
                priceChange24h = BigDecimal("1.5"),
                priceChange1w = BigDecimal("-3"),
                priceChange30d = BigDecimal("0"),
            ),
        )

        // Act
        val actual = TokenQuotesConverter.convert(tokenId, response)

        // Assert
        assertThat(actual).isEqualTo(
            quotes(
                h24 = BigDecimal("1.5").movePointLeft(2),
                week = BigDecimal("-3").movePointLeft(2),
                month = BigDecimal("0").movePointLeft(2),
            ),
        )
    }

    @Test
    fun `GIVEN changes not sent WHEN convert THEN they stay null and are not zero`() {
        // Arrange
        val response = response(QuotesResponse.Quote.EMPTY.copy(price = BigDecimal("2000")))

        // Act
        val actual = TokenQuotesConverter.convert(tokenId, response)

        // Assert
        assertThat(actual).isEqualTo(quotes(h24 = null, week = null, month = null))
    }

    @Test
    fun `GIVEN no price WHEN convert THEN it fails`() {
        // Act
        val actual = runCatching { TokenQuotesConverter.convert(tokenId, response(QuotesResponse.Quote.EMPTY)) }

        // Assert
        assertThat(actual.exceptionOrNull()).isInstanceOf(IllegalArgumentException::class.java)
    }

    private fun response(quote: QuotesResponse.Quote) = QuotesResponse(quotes = mapOf(tokenId.value to quote))

    private fun quotes(h24: BigDecimal?, week: BigDecimal?, month: BigDecimal?) = TokenQuotes(
        currentPrice = BigDecimal("2000"),
        h24ChangePercent = h24,
        weekChangePercent = week,
        monthChangePercent = month,
        m3ChangePercent = null,
        m6ChangePercent = null,
        yearChangePercent = null,
        allTimeChangePercent = null,
    )
}