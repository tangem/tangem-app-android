package com.tangem.features.feed.model.market.details.analytics

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.markets.TokenMarketParams
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Test

internal class MarketDetailsAnalyticsEventTest {

    private val token: TokenMarketParams = mockk {
        every { symbol } returns "USDT"
    }

    @Test
    fun `GIVEN a token WHEN portfolio swap event is built THEN it carries the token ticker`() {
        // Act
        val event = MarketDetailsAnalyticsEvent.EventBuilder(token).portfolioSwapClicked()

        // Assert
        assertThat(event.id).isEqualTo("[Markets / Chart] Button - Portfolio Swap")
        assertThat(event.params).isEqualTo(mapOf("Token" to "USDT"))
    }
}