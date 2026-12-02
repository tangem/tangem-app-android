package com.tangem.features.polymarket.impl.common.positions

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.flow.DefaultPredictionPositionsUpdater
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PolymarketPositionsError
import com.tangem.domain.polymarket.model.PolymarketPositionsPage
import com.tangem.domain.polymarket.model.PolymarketPositionsPageRequest
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketLiveQuotesUseCase
import com.tangem.features.polymarket.impl.positions.model.createPolymarketPosition
import com.tangem.features.polymarket.impl.quickorder.PolymarketQuickOrderPlacement
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
internal class PolymarketEventPositionsTest {

    private val repository: PolymarketPositionsRepository = mockk()
    private val deriveAddresses: DerivePolymarketAddressesUseCase = mockk {
        coEvery { stored(WALLET) } returns ADDRESSES
    }
    private val observeQuotes: ObservePolymarketLiveQuotesUseCase = mockk {
        every { this@mockk(any()) } returns emptyFlow()
    }
    private val updater = DefaultPredictionPositionsUpdater()

    @Test
    fun `GIVEN held positions in and out of the event WHEN resumed THEN only the event's outcomes are held`() = runTest {
        // Arrange
        listed(position("home", size = "10"), position("other", size = "4"), position("draw", size = "0"))
        val positions = positions()
        positions.follow(OUTCOMES)

        // Act
        positions.resume()
        runCurrent()

        // Assert
        assertThat(positions.state.value.positions.mapValues { it.value.size })
            .containsExactly("home", BigDecimal("10"))
    }

    @Test
    fun `GIVEN a position of another condition WHEN read THEN it is not held`() = runTest {
        // Arrange
        listed(position("home", size = "10", conditionId = "elsewhere"))
        val positions = positions()
        positions.follow(OUTCOMES)

        // Act
        positions.resume()
        runCurrent()

        // Assert
        assertThat(positions.state.value.positions).isEmpty()
    }

    @Test
    fun `GIVEN a paused screen WHEN outcomes are followed THEN nothing is read`() = runTest {
        // Arrange
        listed(position("home", size = "10"))
        val positions = positions()

        // Act
        positions.follow(OUTCOMES)
        runCurrent()

        // Assert
        coVerify(exactly = 0) { repository.getOpenPositions(any(), any()) }
    }

    @Test
    fun `GIVEN several pages WHEN read THEN every page is listed by its cursor`() = runTest {
        // Arrange
        coEvery { repository.getOpenPositions(ADDRESSES, PolymarketPositionsPageRequest.First(PAGE_SIZE)) } returns
            PolymarketPositionsPage(listOf(position("home", size = "1")), nextCursor = "next").right()
        coEvery { repository.getOpenPositions(ADDRESSES, PolymarketPositionsPageRequest.Next("next")) } returns
            PolymarketPositionsPage(listOf(position("away", size = "2")), nextCursor = null).right()
        val positions = positions()
        positions.follow(OUTCOMES)

        // Act
        positions.resume()
        runCurrent()

        // Assert
        assertThat(positions.state.value.positions.keys).containsExactly("home", "away")
    }

    @Test
    fun `GIVEN a failed read WHEN read THEN the held positions stay`() = runTest {
        // Arrange
        listed(position("home", size = "10"))
        val positions = positions()
        positions.follow(OUTCOMES)
        positions.resume()
        runCurrent()
        positions.pause()
        coEvery { repository.getOpenPositions(any(), any()) } returns PolymarketPositionsError.Network.left()

        // Act
        positions.resume()
        runCurrent()

        // Assert
        assertThat(positions.state.value.positions.keys).containsExactly("home")
    }

    @Test
    fun `GIVEN a purchase from the sheet WHEN its fill is not listed yet THEN the outcome is confirming until it is`() =
        runTest {
            // Arrange
            listed()
            val positions = positions()
            positions.follow(OUTCOMES)
            positions.resume()
            runCurrent()

            // Act
            positions.onOrderPlaced(placement("home", PredictionOrderSide.BUY))
            updater.triggerUpdate(WALLET)
            runCurrent()
            val confirming = positions.state.value.confirming
            coEvery { repository.getPosition(ADDRESSES, PolymarketPositionId("condition", "home")) } returns
                position("home", size = "2").right()
            advanceTimeBy(INDEXING_TIME_MILLIS + FILL_RETRY_MILLIS + 1)
            runCurrent()

            // Assert
            assertThat(confirming).containsExactly("home")
            assertThat(positions.state.value.confirming).isEmpty()
            assertThat(positions.state.value.positions.keys).containsExactly("home")
        }

    @Test
    fun `GIVEN a sale that closes the position WHEN placed THEN the position is gone at once and stays gone`() = runTest {
        // Arrange
        listed(position("home", size = "10"))
        val positions = positions()
        positions.follow(OUTCOMES)
        positions.resume()
        runCurrent()

        // Act
        positions.onOrderPlaced(
            PolymarketQuickOrderPlacement("home", PredictionOrderSide.SELL, isFillKnown = true, isPositionClosed = true),
        )
        val atOnce = positions.state.value.positions
        coEvery { repository.getPosition(ADDRESSES, PolymarketPositionId("condition", "home")) } returns
            position("home", size = "10").right()
        updater.triggerUpdate(WALLET)
        advanceTimeBy(INDEXING_TIME_MILLIS + FILL_READS * FILL_RETRY_MILLIS)
        runCurrent()

        // Assert
        assertThat(atOnce).isEmpty()
        assertThat(positions.state.value.positions).isEmpty()
    }

    @Test
    fun `GIVEN a failed first read WHEN the same outcomes are followed again THEN the list is read again`() = runTest {
        // Arrange
        coEvery { repository.getOpenPositions(any(), any()) } returns PolymarketPositionsError.Network.left()
        val positions = positions()
        positions.follow(OUTCOMES)
        positions.resume()
        runCurrent()
        listed(position("home", size = "10"))

        // Act
        positions.follow(OUTCOMES)
        runCurrent()

        // Assert
        assertThat(positions.state.value.positions.keys).containsExactly("home")
    }

    @Test
    fun `GIVEN a read list WHEN the same outcomes are followed again THEN nothing more is read`() = runTest {
        // Arrange
        listed(position("home", size = "10"))
        val positions = positions()
        positions.follow(OUTCOMES)
        positions.resume()
        runCurrent()

        // Act
        positions.follow(OUTCOMES)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { repository.getOpenPositions(any(), any()) }
    }

    @Test
    fun `GIVEN a list cut off at its last page WHEN an outcome is absent from it THEN its position stays`() = runTest {
        // Arrange
        listed(position("home", size = "10"))
        val positions = positions()
        positions.follow(OUTCOMES)
        positions.resume()
        runCurrent()
        positions.pause()
        coEvery { repository.getOpenPositions(any(), any()) } returns
            PolymarketPositionsPage(emptyList<PolymarketPosition.Open>(), nextCursor = "next").right()

        // Act
        positions.resume()
        runCurrent()

        // Assert
        assertThat(positions.state.value.positions.keys).containsExactly("home")
    }

    @Test
    fun `GIVEN a held outcome WHEN a purchase of it is placed THEN it is confirming at once`() = runTest {
        // Arrange
        listed(position("home", size = "10"))
        val positions = positions()
        positions.follow(OUTCOMES)
        positions.resume()
        runCurrent()

        // Act
        positions.onOrderPlaced(placement("home", PredictionOrderSide.BUY))

        // Assert
        assertThat(positions.state.value.confirming).containsExactly("home")
        assertThat(positions.state.value.positions.keys).containsExactly("home")
    }

    @Test
    fun `GIVEN a purchase never shown WHEN the wait runs out THEN the held position stays AND confirming ends`() =
        runTest {
            // Arrange
            listed(position("home", size = "10"))
            coEvery { repository.getPosition(ADDRESSES, PolymarketPositionId("condition", "home")) } returns null.right()
            val positions = positions()
            positions.follow(OUTCOMES)
            positions.resume()
            runCurrent()

            // Act
            positions.onOrderPlaced(placement("home", PredictionOrderSide.BUY))
            updater.triggerUpdate(WALLET)
            advanceTimeBy(INDEXING_TIME_MILLIS + FILL_READS * FILL_RETRY_MILLIS + 1)
            runCurrent()

            // Assert
            assertThat(positions.state.value.confirming).isEmpty()
            assertThat(positions.state.value.positions.keys).containsExactly("home")
        }

    @Test
    fun `GIVEN held outcomes WHEN no outcomes are followed THEN they are dropped AND nothing more is read`() = runTest {
        // Arrange
        listed(position("home", size = "10"))
        val positions = positions()
        positions.follow(OUTCOMES)
        positions.resume()
        runCurrent()

        // Act
        positions.follow(emptyMap())
        updater.triggerUpdate(WALLET)
        runCurrent()

        // Assert
        assertThat(positions.state.value).isEqualTo(PolymarketHeldOutcomes())
        coVerify(exactly = 1) { repository.getOpenPositions(any(), any()) }
    }

    @Test
    fun `GIVEN a held outcome WHEN a sale of unknown fill is placed THEN it is confirming AND still held`() = runTest {
        // Arrange
        listed(position("home", size = "10"))
        val positions = positions()
        positions.follow(OUTCOMES)
        positions.resume()
        runCurrent()

        // Act
        positions.onOrderPlaced(
            PolymarketQuickOrderPlacement("home", PredictionOrderSide.SELL, isFillKnown = false, isPositionClosed = false),
        )

        // Assert
        assertThat(positions.state.value.confirming).containsExactly("home")
        assertThat(positions.state.value.positions.keys).containsExactly("home")
    }

    @Test
    fun `GIVEN a partial sale WHEN the position read answers null meanwhile THEN the rest stays held until it shows`() =
        runTest {
            // Arrange
            listed(position("home", size = "10"))
            var outcomeReads = 0
            coEvery { repository.getPosition(ADDRESSES, PolymarketPositionId("condition", "home")) } answers {
                outcomeReads++
                (if (outcomeReads > TRANSIENT_NULL_READS) position("home", size = "6") else null).right()
            }
            val positions = positions()
            positions.follow(OUTCOMES)
            positions.resume()
            runCurrent()

            // Act
            positions.onOrderPlaced(
                PolymarketQuickOrderPlacement("home", PredictionOrderSide.SELL, isFillKnown = true, isPositionClosed = false),
            )
            updater.triggerUpdate(WALLET)
            advanceTimeBy(INDEXING_TIME_MILLIS + 2 * FILL_RETRY_MILLIS + 1)
            runCurrent()
            val meanwhile = positions.state.value.positions.mapValues { it.value.size }
            advanceTimeBy(3 * FILL_RETRY_MILLIS)
            runCurrent()

            // Assert
            assertThat(meanwhile).containsExactly("home", BigDecimal("10"))
            assertThat(positions.state.value.positions.mapValues { it.value.size })
                .containsExactly("home", BigDecimal("6"))
        }

    @Test
    fun `GIVEN a sale of unknown fill WHEN the list no longer has the position THEN it is gone`() = runTest {
        // Arrange
        listed(position("home", size = "10"))
        coEvery { repository.getPosition(ADDRESSES, PolymarketPositionId("condition", "home")) } returns null.right()
        val positions = positions()
        positions.follow(OUTCOMES)
        positions.resume()
        runCurrent()
        positions.onOrderPlaced(
            PolymarketQuickOrderPlacement("home", PredictionOrderSide.SELL, isFillKnown = false, isPositionClosed = false),
        )

        // Act
        listed()
        updater.triggerUpdate(WALLET)
        advanceTimeBy(INDEXING_TIME_MILLIS + 1)
        runCurrent()

        // Assert
        assertThat(positions.state.value).isEqualTo(PolymarketHeldOutcomes())
    }

    @Test
    fun `GIVEN a refused list read WHEN the same outcomes are followed again THEN it is not read again`() = runTest {
        // Arrange
        coEvery { repository.getOpenPositions(any(), any()) } returns PolymarketPositionsError.WalletNotAuthorized.left()
        val positions = positions()
        positions.follow(OUTCOMES)
        positions.resume()
        runCurrent()

        // Act
        positions.follow(OUTCOMES)
        runCurrent()

        // Assert
        coVerify(exactly = 1) { repository.getOpenPositions(any(), any()) }
    }

    @Test
    fun `GIVEN a rate limited list read WHEN the same outcomes are followed again THEN it is read again`() = runTest {
        // Arrange
        coEvery { repository.getOpenPositions(any(), any()) } returns PolymarketPositionsError.Unknown(429, null).left()
        val positions = positions()
        positions.follow(OUTCOMES)
        positions.resume()
        runCurrent()

        // Act
        positions.follow(OUTCOMES)
        runCurrent()

        // Assert
        coVerify(exactly = 2) { repository.getOpenPositions(any(), any()) }
    }

    @Test
    fun `GIVEN an order screen opened for an outcome WHEN an order went out from it THEN the outcome is confirming`() =
        runTest {
            // Arrange
            listed()
            val positions = positions()
            positions.follow(OUTCOMES)
            positions.resume()
            runCurrent()
            positions.expectOrder("home", PredictionOrderSide.BUY)
            positions.pause()

            // Act
            updater.triggerUpdate(WALLET)
            positions.resume()
            runCurrent()

            // Assert
            assertThat(positions.state.value.confirming).containsExactly("home")
        }

    @Test
    fun `GIVEN an order screen left without an order WHEN back THEN nothing is confirming`() = runTest {
        // Arrange
        listed()
        val positions = positions()
        positions.follow(OUTCOMES)
        positions.resume()
        runCurrent()
        positions.expectOrder("home", PredictionOrderSide.BUY)
        positions.pause()

        // Act
        positions.resume()
        runCurrent()

        // Assert
        assertThat(positions.state.value.confirming).isEmpty()
    }

    @Test
    fun `GIVEN an order of an outcome off the screen WHEN placed THEN nothing changes`() = runTest {
        // Arrange
        listed()
        val positions = positions()
        positions.follow(OUTCOMES)

        // Act
        positions.onOrderPlaced(placement("other", PredictionOrderSide.BUY))

        // Assert
        assertThat(positions.state.value).isEqualTo(PolymarketHeldOutcomes())
    }

    @Test
    fun `GIVEN a held outcome WHEN its quote is live THEN its best bid is kept until the screen pauses`() = runTest {
        // Arrange
        listed(position("home", size = "10"))
        val quotes = MutableStateFlow(
            mapOf("home" to PolymarketLiveQuote("home", bestBid = BigDecimal("0.4"), status = PolymarketLiveQuote.Status.LIVE)),
        )
        every { observeQuotes(setOf("home")) } returns quotes
        val positions = positions()
        positions.follow(OUTCOMES)
        positions.resume()
        runCurrent()
        val bids = positions.state.value.bestBids

        // Act
        positions.pause()
        runCurrent()

        // Assert
        assertThat(bids).containsExactly("home", BigDecimal("0.4"))
        assertThat(positions.state.value.bestBids).isEmpty()
        verify(exactly = 1) { observeQuotes(setOf("home")) }
    }

    @Test
    fun `GIVEN a stale quote WHEN observed THEN no best bid is kept`() = runTest {
        // Arrange
        listed(position("home", size = "10"))
        every { observeQuotes(setOf("home")) } returns MutableStateFlow(
            mapOf("home" to PolymarketLiveQuote("home", bestBid = BigDecimal("0.4"), status = PolymarketLiveQuote.Status.STALE)),
        )
        val positions = positions()
        positions.follow(OUTCOMES)

        // Act
        positions.resume()
        runCurrent()

        // Assert
        assertThat(positions.state.value.bestBids).isEmpty()
    }

    private fun listed(vararg positions: PolymarketPosition.Open) {
        coEvery { repository.getOpenPositions(ADDRESSES, PolymarketPositionsPageRequest.First(PAGE_SIZE)) } returns
            PolymarketPositionsPage(positions.toList(), nextCursor = null).right()
    }

    private fun placement(assetId: String, side: PredictionOrderSide) = PolymarketQuickOrderPlacement(
        assetId = assetId,
        side = side,
        isFillKnown = true,
        isPositionClosed = false,
    )

    private fun position(assetId: String, size: String, conditionId: String = "condition"): PolymarketPosition.Open =
        createPolymarketPosition(assetId = assetId).copy(
            id = PolymarketPositionId(conditionId = conditionId, assetId = assetId),
            size = BigDecimal(size),
        )

    private fun TestScope.positions() = PolymarketEventPositions(
        scope = backgroundScope,
        userWalletId = WALLET,
        repository = repository,
        deriveAddresses = deriveAddresses,
        updateListener = updater,
        observeQuotes = observeQuotes,
        dispatchers = createTestingCoroutineDispatcherProvider(),
    )

    private companion object {
        val WALLET = UserWalletId("011")
        val ADDRESSES: PolymarketAddresses = mockk(relaxed = true)
        val OUTCOMES = mapOf("home" to "condition", "draw" to "condition", "away" to "condition")
        const val PAGE_SIZE = 30
        const val INDEXING_TIME_MILLIS = 4 * 2_000L
        const val FILL_RETRY_MILLIS = 3_000L
        const val FILL_READS = 40
        const val TRANSIENT_NULL_READS = 4
    }
}