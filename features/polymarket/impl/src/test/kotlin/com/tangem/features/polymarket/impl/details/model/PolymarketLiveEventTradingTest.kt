package com.tangem.features.polymarket.impl.details.model

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.model.PolymarketStatus
import com.tangem.features.polymarket.impl.createPolymarketEvent
import com.tangem.features.polymarket.impl.createPolymarketMarket
import com.tangem.features.polymarket.impl.createPolymarketOutcome
import com.tangem.features.polymarket.impl.crypto.model.createCryptoEvent
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class PolymarketLiveEventTradingTest {

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class TracksLivePositions {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN an event and the sports toggle WHEN tracksLivePositions THEN only a live non crypto event is tracked`(
            model: TrackingModel,
        ) {
            // Act
            val actual = model.event.tracksLivePositions(isSportsEnabled = model.isSportsEnabled)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            TrackingModel(event = createPolymarketEvent(isLive = true), isSportsEnabled = true, expected = true),
            TrackingModel(event = createPolymarketEvent(isLive = true), isSportsEnabled = false, expected = false),
            TrackingModel(event = createPolymarketEvent(isLive = false), isSportsEnabled = true, expected = false),
            TrackingModel(
                event = createPolymarketEvent(isLive = true).copy(isEnded = true),
                isSportsEnabled = true,
                expected = false,
            ),
            TrackingModel(
                event = createPolymarketEvent(isLive = true).copy(isEnded = false),
                isSportsEnabled = true,
                expected = true,
            ),
            TrackingModel(
                event = createCryptoEvent(index = 0).copy(isLive = true),
                isSportsEnabled = true,
                expected = false,
            ),
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class QuickOrderTitle {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a market WHEN quickOrderTitle THEN the first non blank of its title, group title, event title`(
            model: TitleModel,
        ) {
            // Act
            val actual = model.market.quickOrderTitle(eventTitle = EVENT_TITLE)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        private fun provideTestModels() = listOf(
            TitleModel(market = createPolymarketMarket(title = "Q", groupItemTitle = "G"), expected = "Q"),
            TitleModel(market = createPolymarketMarket(title = " ", groupItemTitle = "G"), expected = "G"),
            TitleModel(market = createPolymarketMarket(title = " Q\n", groupItemTitle = "G"), expected = "Q"),
            TitleModel(market = createPolymarketMarket(title = "", groupItemTitle = " G "), expected = "G"),
            TitleModel(market = createPolymarketMarket(title = "", groupItemTitle = " "), expected = EVENT_TITLE),
            TitleModel(market = createPolymarketMarket(title = "", groupItemTitle = null), expected = EVENT_TITLE),
        )
    }

    @Nested
    inner class TradableAssetIds {

        @Test
        fun `GIVEN mixed markets WHEN tradableAssetIds THEN includes only non blank assets of active accepting markets`() {
            // Arrange
            val event = createPolymarketEvent(
                markets = listOf(
                    createPolymarketMarket(
                        id = "active",
                        status = PolymarketStatus.ACTIVE,
                        isAcceptingOrders = true,
                        outcomes = listOf(
                            createPolymarketOutcome(assetId = "a1"),
                            createPolymarketOutcome(assetId = " "),
                        ),
                    ),
                    createPolymarketMarket(
                        id = "unknown",
                        status = PolymarketStatus.UNKNOWN,
                        isAcceptingOrders = true,
                        outcomes = listOf(createPolymarketOutcome(assetId = "u1")),
                    ),
                    createPolymarketMarket(
                        id = "paused",
                        status = PolymarketStatus.ACTIVE,
                        isAcceptingOrders = false,
                        outcomes = listOf(createPolymarketOutcome(assetId = "p1")),
                    ),
                    createPolymarketMarket(
                        id = "closed",
                        status = PolymarketStatus.CLOSED,
                        isAcceptingOrders = true,
                        outcomes = listOf(createPolymarketOutcome(assetId = "c1")),
                    ),
                ),
            )

            // Act
            val actual = event.tradableAssetIds()

            // Assert
            assertThat(actual).containsExactly("a1", "u1")
        }
    }

    data class TrackingModel(val event: PolymarketEvent, val isSportsEnabled: Boolean, val expected: Boolean)

    data class TitleModel(val market: PolymarketMarket, val expected: String)

    private companion object {
        const val EVENT_TITLE = "Event"
    }
}