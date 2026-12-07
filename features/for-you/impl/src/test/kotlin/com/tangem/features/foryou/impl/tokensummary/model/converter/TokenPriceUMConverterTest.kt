package com.tangem.features.foryou.impl.tokensummary.model.converter

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.R
import com.tangem.core.ui.components.marketprice.PriceChangeType
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.markets.TokenQuotes
import com.tangem.features.foryou.impl.tokensummary.entity.TokenPriceUM
import com.tangem.features.foryou.model.ForYouPeriod
import org.joda.time.DateTime
import org.joda.time.format.DateTimeFormat
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.util.Locale

internal class TokenPriceUMConverterTest {

    private val defaultLocale = Locale.getDefault()

    @BeforeEach
    fun setUp() {
        Locale.setDefault(Locale.US)
    }

    @AfterEach
    fun tearDown() {
        Locale.setDefault(defaultLocale)
    }

    private val converter = TokenPriceUMConverter(
        appCurrency = AppCurrency.Default,
        now = { DateTime(2026, 11, 30, 12, 0) },
        formatDate = { date -> DateTimeFormat.forPattern("MMM d").withLocale(Locale.US).print(date) },
    )

    @Test
    fun `GIVEN quotes WHEN Day THEN caption starts a day ago and change is the 24h one`() {
        // Act
        val actual = converter.convert(QUOTES, ForYouPeriod.Day)

        // Assert
        assertThat(actual.periodCaption).isEqualTo(captionFor("Nov 29"))
        assertThat(actual.change).isEqualTo(TokenPriceUM.Change(text = "1.50%", type = PriceChangeType.UP))
    }

    @Test
    fun `GIVEN quotes WHEN Week THEN caption starts a week ago and change is the 1w one`() {
        // Act
        val actual = converter.convert(QUOTES, ForYouPeriod.Week)

        // Assert
        assertThat(actual.periodCaption).isEqualTo(captionFor("Nov 23"))
        assertThat(actual.change).isEqualTo(TokenPriceUM.Change(text = "-3.00%", type = PriceChangeType.DOWN))
    }

    @Test
    fun `GIVEN quotes WHEN Month THEN caption starts a month ago and change is the 30d one`() {
        // Act
        val actual = converter.convert(QUOTES, ForYouPeriod.Month)

        // Assert
        assertThat(actual.periodCaption).isEqualTo(captionFor("Oct 31"))
        assertThat(actual.change?.type).isEqualTo(PriceChangeType.NEUTRAL)
    }

    @Test
    fun `GIVEN no change for the period WHEN convert THEN price stays and change is absent`() {
        // Arrange
        val quotes = QUOTES.copy(weekChangePercent = null)

        // Act
        val actual = converter.convert(quotes, ForYouPeriod.Week)

        // Assert
        assertThat(actual.price).isNotEmpty()
        assertThat(actual.change).isNull()
    }

    @Test
    fun `GIVEN sub-cent price WHEN convert THEN market precision is kept`() {
        // Arrange
        val quotes = QUOTES.copy(currentPrice = BigDecimal("0.0000123"))

        // Act
        val actual = converter.convert(quotes, ForYouPeriod.Day)

        // Assert
        assertThat(actual.price).isEqualTo("\$0.0000123")
    }

    private fun captionFor(date: String) = resourceReference(
        id = R.string.token_summary_price_period_format,
        formatArgs = wrappedList(date),
    )

    private companion object {
        val QUOTES = TokenQuotes(
            currentPrice = BigDecimal("2000"),
            h24ChangePercent = BigDecimal("0.015"),
            weekChangePercent = BigDecimal("-0.03"),
            monthChangePercent = BigDecimal.ZERO,
            m3ChangePercent = null,
            m6ChangePercent = null,
            yearChangePercent = null,
            allTimeChangePercent = null,
        )
    }
}