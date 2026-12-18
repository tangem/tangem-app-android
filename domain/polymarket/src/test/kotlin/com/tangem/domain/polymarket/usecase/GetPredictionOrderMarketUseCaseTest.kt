package com.tangem.domain.polymarket.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketEvent
import com.tangem.domain.polymarket.model.PolymarketEventError
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.model.PolymarketOutcome
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PolymarketSoccerCard
import com.tangem.domain.polymarket.model.PolymarketSoccerEvent
import com.tangem.domain.polymarket.model.PolymarketSoccerTab
import com.tangem.domain.polymarket.model.PredictionBuyMarket
import com.tangem.domain.polymarket.model.PredictionSellMarket
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance

internal class GetPredictionOrderMarketUseCaseTest {

    private val getEvent: GetPolymarketEventUseCase = mockk()
    private val getSoccerEvent: GetPolymarketSoccerEventUseCase = mockk()

    private val useCase = GetPredictionOrderMarketUseCase(getEvent = getEvent, getSoccerEvent = getSoccerEvent)

    private val yes = outcome(assetId = "yes")
    private val no = outcome(assetId = "no")
    private val market = market(id = "market", eventId = EVENT_ID, conditionId = "condition", outcomes = listOf(yes, no))
    private val other = market(id = "other", eventId = EVENT_ID, conditionId = "other", outcomes = listOf(outcome("x")))
    private val event = event(markets = listOf(other, market))

    @BeforeEach
    fun resetMocks() {
        clearMocks(getEvent, getSoccerEvent)
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Buy {

        @Test
        fun `GIVEN a passed market WHEN buy THEN its outcome is taken without reading the event`() = runTest {
            // Act
            val actual = buy(market = market, assetId = "no")

            // Assert
            assertThat(actual).isEqualTo(PredictionBuyMarket(market = market, outcome = no, event = null))
            coVerify(exactly = 0) { getEvent(any(), any()) }
        }

        @Test
        fun `GIVEN no passed market WHEN buy THEN the market with the id is taken from the read event`() = runTest {
            // Arrange
            coEvery { getEvent(userWalletId = USER_WALLET_ID, eventId = EVENT_ID) } returns event.right()

            // Act
            val actual = buy(market = null, assetId = "yes")

            // Assert
            assertThat(actual).isEqualTo(PredictionBuyMarket(market = market, outcome = yes, event = event))
            coVerify(exactly = 1) { getEvent(userWalletId = USER_WALLET_ID, eventId = EVENT_ID) }
        }

        @Test
        fun `GIVEN an unreadable event WHEN buy THEN nothing is resolved`() = runTest {
            // Arrange
            coEvery { getEvent(userWalletId = USER_WALLET_ID, eventId = EVENT_ID) } returns
                PolymarketEventError.NotFound.left()

            // Act
            val actual = buy(market = null, assetId = "yes")

            // Assert
            assertThat(actual).isNull()
        }

        @Test
        fun `GIVEN an event without the market WHEN buy THEN nothing is resolved`() = runTest {
            // Arrange
            coEvery { getEvent(userWalletId = USER_WALLET_ID, eventId = EVENT_ID) } returns
                event(markets = listOf(other)).right()

            // Act
            val actual = buy(market = null, assetId = "yes")

            // Assert
            assertThat(actual).isNull()
        }

        @Test
        fun `GIVEN a market without the asset WHEN buy THEN nothing is resolved`() = runTest {
            // Act
            val actual = buy(market = market, assetId = "unknown")

            // Assert
            assertThat(actual).isNull()
        }

        private suspend fun buy(market: PolymarketMarket?, assetId: String) = useCase.buy(
            userWalletId = USER_WALLET_ID,
            eventId = EVENT_ID,
            marketId = "market",
            assetId = assetId,
            market = market,
        )
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Sell {

        private val child = market(id = "child", eventId = "child-event", conditionId = null, outcomes = emptyList())
        private val main = market(id = "main", eventId = MATCH_ID, conditionId = null, outcomes = emptyList())
        private val match = match(markets = listOf(main, child))

        @Test
        fun `GIVEN a position of a match child WHEN sell THEN the child market of the match is taken`() = runTest {
            // Arrange
            coEvery { getSoccerEvent(userWalletId = USER_WALLET_ID, eventId = MATCH_ID) } returns match.right()

            // Act
            val actual = useCase.sell(userWalletId = USER_WALLET_ID, position = position(marketId = "child"))

            // Assert
            assertThat(actual).isEqualTo(PredictionSellMarket.OfMatch(match = match, market = child))
            coVerify(exactly = 0) { getEvent(any(), any()) }
        }

        @Test
        fun `GIVEN a market of the match itself WHEN sell THEN the match market is taken`() = runTest {
            // Arrange
            coEvery { getSoccerEvent(userWalletId = USER_WALLET_ID, eventId = MATCH_ID) } returns match.right()

            // Act
            val actual = useCase.sell(userWalletId = USER_WALLET_ID, position = position(marketId = "main"))

            // Assert
            assertThat(actual).isEqualTo(PredictionSellMarket.OfMatch(match = match, market = main))
        }

        @Test
        fun `GIVEN event omits a match market WHEN sell THEN falls back to the match`() = runTest {
            // Arrange
            coEvery { getEvent(userWalletId = USER_WALLET_ID, eventId = MATCH_ID) } returns
                event(markets = listOf(other)).right()
            coEvery { getSoccerEvent(userWalletId = USER_WALLET_ID, eventId = MATCH_ID) } returns match.right()

            // Act
            val actual = useCase.sell(
                userWalletId = USER_WALLET_ID,
                position = position(marketId = "main", parentEventId = null, eventId = MATCH_ID),
            )

            // Assert
            assertThat(actual).isEqualTo(PredictionSellMarket.OfMatch(match = match, market = main))
        }

        @Test
        fun `GIVEN event omits the market and match is not found WHEN sell THEN returns event without market`() =
            runTest {
                // Arrange
                val partialEvent = event(markets = listOf(other))
                coEvery { getEvent(userWalletId = USER_WALLET_ID, eventId = EVENT_ID) } returns partialEvent.right()
                coEvery { getSoccerEvent(userWalletId = USER_WALLET_ID, eventId = EVENT_ID) } returns
                    PolymarketEventError.NotFound.left()

                // Act
                val actual = useCase.sell(
                    userWalletId = USER_WALLET_ID,
                    position = position(marketId = "missing", parentEventId = null, eventId = EVENT_ID),
                )

                // Assert
                assertThat(actual).isEqualTo(PredictionSellMarket.OfEvent(event = partialEvent, market = null))
            }

        @Test
        fun `GIVEN a match child position without a market id WHEN sell THEN no child market is taken`() = runTest {
            // Arrange
            coEvery { getSoccerEvent(userWalletId = USER_WALLET_ID, eventId = MATCH_ID) } returns match.right()

            // Act
            val actual = useCase.sell(userWalletId = USER_WALLET_ID, position = position(marketId = null))

            // Assert
            assertThat(actual).isEqualTo(PredictionSellMarket.OfMatch(match = match, market = null))
        }

        @Test
        fun `GIVEN an unreadable match WHEN sell THEN nothing is resolved`() = runTest {
            // Arrange
            coEvery { getSoccerEvent(userWalletId = USER_WALLET_ID, eventId = MATCH_ID) } returns
                PolymarketEventError.NotFound.left()

            // Act
            val actual = useCase.sell(userWalletId = USER_WALLET_ID, position = position(marketId = "child"))

            // Assert
            assertThat(actual).isNull()
        }

        @Test
        fun `GIVEN a position of an event WHEN sell THEN the market of the position is taken`() = runTest {
            // Arrange
            coEvery { getEvent(userWalletId = USER_WALLET_ID, eventId = EVENT_ID) } returns event.right()

            // Act
            val actual = useCase.sell(userWalletId = USER_WALLET_ID, position = position(parentEventId = null))

            // Assert
            assertThat(actual).isEqualTo(PredictionSellMarket.OfEvent(event = event, market = market))
            coVerify(exactly = 0) { getSoccerEvent(any(), any<String>()) }
        }

        @Test
        fun `GIVEN an unreadable event WHEN sell THEN nothing is resolved`() = runTest {
            // Arrange
            coEvery { getEvent(userWalletId = USER_WALLET_ID, eventId = EVENT_ID) } returns
                PolymarketEventError.NotFound.left()

            // Act
            val actual = useCase.sell(userWalletId = USER_WALLET_ID, position = position(parentEventId = null))

            // Assert
            assertThat(actual).isNull()
        }

        @Test
        fun `GIVEN a position without an event id WHEN sell THEN nothing is read`() = runTest {
            // Act
            val actual = useCase.sell(
                userWalletId = USER_WALLET_ID,
                position = position(parentEventId = null, eventId = null),
            )

            // Assert
            assertThat(actual).isNull()
            coVerify(exactly = 0) { getEvent(any(), any()) }
        }

        private fun match(markets: List<PolymarketMarket>): PolymarketSoccerEvent {
            val card: PolymarketSoccerCard = mockk { every { this@mockk.markets } returns markets }
            val tab: PolymarketSoccerTab = mockk { every { cards } returns listOf(card) }
            return mockk {
                every { id } returns MATCH_ID
                every { tabs } returns listOf(tab)
            }
        }

        private fun position(
            marketId: String? = null,
            parentEventId: String? = MATCH_ID,
            eventId: String? = EVENT_ID,
        ): PolymarketPosition.Open = mockk {
            every { id } returns PolymarketPositionId(conditionId = "condition", assetId = "yes")
            every { this@mockk.marketId } returns marketId
            every { this@mockk.parentEventId } returns parentEventId
            every { this@mockk.eventId } returns eventId
        }
    }

    private fun outcome(assetId: String) = PolymarketOutcome(
        assetId = assetId,
        title = "Outcome",
        probability = null,
        legacyAssetId = null,
    )

    private fun market(
        id: String,
        eventId: String,
        conditionId: String?,
        outcomes: List<PolymarketOutcome>,
    ): PolymarketMarket = mockk {
        every { this@mockk.id } returns id
        every { this@mockk.eventId } returns eventId
        every { this@mockk.conditionId } returns conditionId
        every { this@mockk.outcomes } returns outcomes
    }

    private fun event(markets: List<PolymarketMarket>): PolymarketEvent = mockk {
        every { this@mockk.markets } returns markets
    }

    private companion object {
        val USER_WALLET_ID = UserWalletId("011")
        const val EVENT_ID = "event"
        const val MATCH_ID = "match"
    }
}