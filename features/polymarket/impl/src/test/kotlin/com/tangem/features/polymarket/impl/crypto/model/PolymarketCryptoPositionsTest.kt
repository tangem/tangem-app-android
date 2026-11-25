package com.tangem.features.polymarket.impl.crypto.model

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.flow.DefaultPredictionPositionsUpdater
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketMarket
import com.tangem.domain.polymarket.model.PolymarketPosition
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PolymarketPositionsError
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
import com.tangem.features.polymarket.impl.positions.model.createPolymarketPosition
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.math.BigDecimal

@OptIn(ExperimentalCoroutinesApi::class)
internal class PolymarketCryptoPositionsTest {

    private val repository: PolymarketPositionsRepository = mockk()
    private val deriveAddresses: DerivePolymarketAddressesUseCase = mockk {
        coEvery { stored(WALLET) } returns ADDRESSES
    }
    private val updater = DefaultPredictionPositionsUpdater()
    private val readIds = mutableListOf<PolymarketPositionId>()

    @Test
    fun `GIVEN a market with one outcome held WHEN followed THEN both outcomes are read once and the held one is kept`() =
        runTest {
            // Arrange
            answers(assetId = "up-1") { position(assetId = "up-1", size = "10").right() }
            answers(assetId = "down-1") { null.right() }
            val positions = positions()

            // Act
            positions.follow(market(index = 1))
            advanceTimeBy(60_000)
            runCurrent()

            // Assert
            assertThat(positions.held.value.mapValues { it.value.size }).containsExactly("up-1", BigDecimal("10"))
            assertThat(readIds).containsExactly(id(index = 1, assetId = "up-1"), id(index = 1, assetId = "down-1"))
        }

    @Test
    fun `GIVEN an outcome answered with nothing left WHEN followed THEN it is not held`() = runTest {
        // Arrange
        answers(assetId = "up-1") { position(assetId = "up-1", size = "0").right() }
        answers(assetId = "down-1") { null.right() }
        val positions = positions()

        // Act
        positions.follow(market(index = 1))
        runCurrent()

        // Assert
        assertThat(positions.held.value).isEmpty()
    }

    @Test
    fun `GIVEN a followed market WHEN it is followed again THEN nothing more is read`() = runTest {
        // Arrange
        answersNothing(index = 1)
        val positions = positions()
        positions.follow(market(index = 1))
        runCurrent()

        // Act
        positions.follow(market(index = 1))
        runCurrent()

        // Assert
        assertThat(readIds).hasSize(2)
    }

    @Test
    fun `GIVEN following was stopped WHEN the market is followed again THEN it is read once more and stays held`() =
        runTest {
            // Arrange
            answers(assetId = "up-1") { position(assetId = "up-1", size = "10").right() }
            answers(assetId = "down-1") { null.right() }
            val positions = positions()
            positions.follow(market(index = 1))
            runCurrent()
            positions.stop()

            // Act
            positions.follow(market(index = 1))
            val heldMeanwhile = positions.held.value.keys
            advanceTimeBy(60_000)
            runCurrent()

            // Assert
            assertThat(heldMeanwhile).containsExactly("up-1")
            assertThat(readIds).hasSize(4)
        }

    @Test
    fun `GIVEN positions of one market WHEN another is followed THEN they are dropped at once and its own are read`() =
        runTest {
            // Arrange
            answers(assetId = "up-1") { position(assetId = "up-1", size = "10").right() }
            answers(assetId = "down-1") { null.right() }
            answers(index = 2, assetId = "up-2") { null.right() }
            answers(index = 2, assetId = "down-2") { position(assetId = "down-2", size = "3").right() }
            val positions = positions()
            positions.follow(market(index = 1))
            runCurrent()

            // Act
            positions.follow(market(index = 2))
            val heldAtOnce = positions.held.value
            runCurrent()

            // Assert
            assertThat(heldAtOnce).isEmpty()
            assertThat(positions.held.value.keys).containsExactly("down-2")
        }

    @Test
    fun `GIVEN a market that names no condition WHEN followed THEN nothing is read`() = runTest {
        // Arrange
        val positions = positions()

        // Act
        positions.follow(createCryptoEvent(index = 1).markets.first())
        positions.follow(market = null)
        runCurrent()

        // Assert
        assertThat(readIds).isEmpty()
        assertThat(positions.held.value).isEmpty()
    }

    @Test
    fun `GIVEN no stored addresses WHEN followed THEN nothing is read`() = runTest {
        // Arrange
        coEvery { deriveAddresses.stored(WALLET) } returns null
        val positions = positions()

        // Act
        positions.follow(market(index = 1))
        runCurrent()

        // Assert
        assertThat(readIds).isEmpty()
    }

    @Test
    fun `GIVEN a held position WHEN reading it fails THEN it stays held`() = runTest {
        // Arrange
        answers(assetId = "up-1") { position(assetId = "up-1", size = "10").right() }
        answers(assetId = "down-1") { null.right() }
        val positions = positions()
        positions.follow(market(index = 1))
        runCurrent()
        positions.stop()
        answers(assetId = "up-1") { PolymarketPositionsError.Network.left() }

        // Act
        positions.follow(market(index = 1))
        runCurrent()

        // Assert
        assertThat(positions.held.value.keys).containsExactly("up-1")
    }

    @Test
    fun `GIVEN an order was placed WHEN the fill is indexed on a later read THEN it is held and every read is made`() =
        runTest {
            // Arrange
            var size = "10"
            answers(assetId = "up-1") { position(assetId = "up-1", size = size).right() }
            answers(assetId = "down-1") { null.right() }
            val positions = positions()
            positions.follow(market(index = 1))
            runCurrent()
            readIds.clear()

            // Act
            updater.triggerUpdate(WALLET)
            runCurrent()
            val readsAtOnce = readIds.size
            size = "15"
            advanceTimeBy(60_000)
            runCurrent()

            // Assert
            assertThat(readsAtOnce).isEqualTo(2)
            assertThat(readIds).hasSize(2 * INDEXING_READS)
            assertThat(positions.held.value.getValue("up-1").size).isEqualTo(BigDecimal("15"))
        }

    @Test
    fun `GIVEN an order was placed while nobody followed WHEN the market is followed again THEN it is read repeatedly`() =
        runTest {
            // Arrange
            answersNothing(index = 1)
            val positions = positions()
            positions.follow(market(index = 1))
            runCurrent()
            positions.stop()
            readIds.clear()
            updater.triggerUpdate(WALLET)

            // Act
            positions.follow(market(index = 1))
            advanceTimeBy(60_000)
            runCurrent()

            // Assert
            assertThat(readIds).hasSize(2 * INDEXING_READS)
        }

    @Test
    fun `GIVEN a held outcome answers with nothing after an order WHEN it is still so on the last read THEN it goes`() =
        runTest {
            // Arrange
            var isHeld = true
            answers(assetId = "up-1") { position(assetId = "up-1", size = "10").takeIf { isHeld }.right() }
            answers(assetId = "down-1") { null.right() }
            val positions = positions()
            positions.follow(market(index = 1))
            runCurrent()
            isHeld = false

            // Act
            updater.triggerUpdate(WALLET)
            advanceTimeBy((INDEXING_READS - 1) * INDEXING_RETRY_MILLIS - 1)
            runCurrent()
            val heldBeforeLastRead = positions.held.value.keys
            advanceTimeBy(1)
            runCurrent()

            // Assert
            assertThat(heldBeforeLastRead).containsExactly("up-1")
            assertThat(positions.held.value).isEmpty()
        }

    @Test
    fun `GIVEN two outcomes bought one after another WHEN their fills are indexed apart THEN both end up held`() =
        runTest {
            // Arrange
            var isUpHeld = false
            var isDownHeld = false
            answers(assetId = "up-1") { position(assetId = "up-1", size = "5").takeIf { isUpHeld }.right() }
            answers(assetId = "down-1") { position(assetId = "down-1", size = "7").takeIf { isDownHeld }.right() }
            val positions = positions()
            positions.follow(market(index = 1))
            runCurrent()

            // Act
            updater.triggerUpdate(WALLET)
            updater.triggerUpdate(WALLET)
            isUpHeld = true
            runCurrent()
            val heldAfterFirstRead = positions.held.value.keys
            isDownHeld = true
            advanceTimeBy(60_000)
            runCurrent()

            // Assert
            assertThat(heldAfterFirstRead).containsExactly("up-1")
            assertThat(positions.held.value.keys).containsExactly("up-1", "down-1")
        }

    @Test
    fun `GIVEN the re-read after an order was cut short WHEN the market is followed again THEN it starts over`() =
        runTest {
            // Arrange
            answersNothing(index = 1)
            val positions = positions()
            positions.follow(market(index = 1))
            runCurrent()
            updater.triggerUpdate(WALLET)
            advanceTimeBy(INDEXING_RETRY_MILLIS)
            runCurrent()
            positions.stop()
            readIds.clear()

            // Act
            positions.follow(market(index = 1))
            advanceTimeBy(60_000)
            runCurrent()

            // Assert
            assertThat(readIds).hasSize(2 * INDEXING_READS)
        }

    private fun TestScope.positions() = PolymarketCryptoPositions(
        scope = backgroundScope,
        userWalletId = WALLET,
        repository = repository,
        deriveAddresses = deriveAddresses,
        updateListener = updater,
        dispatchers = createTestingCoroutineDispatcherProvider(),
    )

    private fun answersNothing(index: Int) {
        answers(index = index, assetId = "up-$index") { null.right() }
        answers(index = index, assetId = "down-$index") { null.right() }
    }

    private fun answers(
        index: Int = 1,
        assetId: String,
        answer: () -> Either<PolymarketPositionsError, PolymarketPosition.Open?>,
    ) {
        val id = id(index = index, assetId = assetId)
        coEvery { repository.getPosition(ADDRESSES, id) } coAnswers {
            readIds += id
            answer()
        }
    }

    private fun market(index: Int): PolymarketMarket =
        createCryptoEvent(index = index, conditionId = "condition-$index").markets.first()

    private fun id(index: Int, assetId: String) = PolymarketPositionId(conditionId = "condition-$index", assetId = assetId)

    private fun position(assetId: String, size: String): PolymarketPosition.Open =
        createPolymarketPosition(assetId = assetId).copy(size = BigDecimal(size))

    private companion object {
        val WALLET = UserWalletId("011")
        val ADDRESSES: PolymarketAddresses = mockk(relaxed = true)
        const val INDEXING_READS = 5
        const val INDEXING_RETRY_MILLIS = 2_000L
    }
}