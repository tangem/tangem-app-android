package com.tangem.features.feed.components.v2

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.appcurrency.GetSelectedAppCurrencyUseCase
import com.tangem.domain.appcurrency.model.AppCurrency
import com.tangem.domain.appcurrency.error.SelectedAppCurrencyError
import com.tangem.domain.markets.TokenMarketParams
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.feed.nav.FeedRoute
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class MarketDataRouteFactoryTest {

    private val getSelectedAppCurrencyUseCase: GetSelectedAppCurrencyUseCase = mockk()
    private val factory = MarketDataRouteFactory(getSelectedAppCurrencyUseCase)

    @Test
    fun `GIVEN currency with raw id and selected app currency WHEN create THEN route carries them and no quotes`() =
        runTest {
            // Arrange
            val appCurrency = AppCurrency(code = "EUR", name = "Euro", symbol = "€", iconSmallUrl = null)
            val currency = currency(rawId = "ethereum")
            coEvery { getSelectedAppCurrencyUseCase.invokeSync() } returns appCurrency.right()

            // Act
            val actual = factory.create(currency)

            // Assert
            val expected = FeedRoute.MarketsTokenDetails(
                token = TokenMarketParams(
                    id = CryptoCurrency.RawID("ethereum"),
                    name = "Ethereum",
                    symbol = "ETH",
                    tokenQuotes = TokenMarketParams.Quotes(
                        currentPrice = null,
                        h24Percent = null,
                        weekPercent = null,
                        monthPercent = null,
                    ),
                    imageUrl = "https://icon",
                ),
                appCurrency = appCurrency,
                shouldShowPortfolio = true,
                analyticsParams = FeedRoute.MarketsTokenDetails.AnalyticsParams(
                    blockchain = null,
                    source = "For You",
                ),
            )
            assertThat(actual).isEqualTo(expected)
        }

    @Test
    fun `GIVEN no selected app currency WHEN create THEN the default currency is used`() = runTest {
        // Arrange
        coEvery { getSelectedAppCurrencyUseCase.invokeSync() } returns
            SelectedAppCurrencyError.NoAppCurrencySelected.left()

        // Act
        val actual = factory.create(currency(rawId = "ethereum"))

        // Assert
        assertThat(actual?.appCurrency).isEqualTo(AppCurrency.Default)
    }

    @Test
    fun `GIVEN currency without raw id WHEN create THEN there is no route`() = runTest {
        // Act
        val actual = factory.create(currency(rawId = null))

        // Assert
        assertThat(actual).isNull()
    }

    private fun currency(rawId: String?): CryptoCurrency {
        val currency = mockk<CryptoCurrency>()
        every { currency.id.rawCurrencyId } returns rawId?.let { CryptoCurrency.RawID(it) }
        every { currency.name } returns "Ethereum"
        every { currency.symbol } returns "ETH"
        every { currency.iconUrl } returns "https://icon"
        return currency
    }
}