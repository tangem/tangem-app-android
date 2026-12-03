package com.tangem.domain.polymarket.usecase

import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.flow.DefaultPredictionPositionsUpdater
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketHeldPositions
import com.tangem.domain.polymarket.model.PolymarketHeldShares
import com.tangem.domain.polymarket.model.PolymarketHeldSharesSnapshot
import com.tangem.domain.polymarket.model.PolymarketPlacedOrder
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PolymarketPositionsError
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.positions.InMemoryHeldPositionsStore
import com.tangem.domain.polymarket.positions.SchedulerClock
import com.tangem.domain.polymarket.positions.placing
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Instant

internal class ObservePolymarketHeldPositionsUseCaseTest {

    private val repository: PolymarketPositionsRepository = mockk()
    private val deriveAddresses: DerivePolymarketAddressesUseCase = mockk()
    private val updater = DefaultPredictionPositionsUpdater()
    private val store = InMemoryHeldPositionsStore()

    @BeforeEach
    fun reset() {
        clearMocks(repository, deriveAddresses)
        store.clear(WALLET_ID)
        coEvery { deriveAddresses.stored(WALLET_ID) } returns ADDRESSES
    }

    @Test
    fun `GIVEN an observer WHEN it starts THEN the shares are read once and shown`() = runTest {
        // Arrange
        givenShares(size = "10")

        // Act
        val emissions = collect()
        advanceTimeBy(LONG_WAIT_MILLIS)

        // Assert
        assertThat(emissions.last()).isEqualTo(createPositions(size = "10"))
        coVerify(exactly = 1) { repository.getHeldShares(ADDRESSES, setOf(CONDITION)) }
    }

    @Test
    fun `GIVEN a server error WHEN read THEN it is tried three times and the shown shares are kept`() = runTest {
        // Arrange
        store.update(WALLET_ID) { createPositions(size = "10") }
        coEvery { repository.getHeldShares(any(), any()) } returns
            PolymarketPositionsError.Unknown(httpCode = 503, detail = null).left()

        // Act
        val emissions = collect()
        advanceTimeBy(LONG_WAIT_MILLIS)

        // Assert
        assertThat(emissions.last()).isEqualTo(createPositions(size = "10"))
        coVerify(exactly = 3) { repository.getHeldShares(any(), any()) }
    }

    @Test
    fun `GIVEN a client error WHEN read THEN it is not retried`() = runTest {
        // Arrange
        coEvery { repository.getHeldShares(any(), any()) } returns
            PolymarketPositionsError.Unknown(httpCode = 404, detail = null).left()

        // Act
        collect()
        advanceTimeBy(LONG_WAIT_MILLIS)

        // Assert
        coVerify(exactly = 1) { repository.getHeldShares(any(), any()) }
    }

    @Test
    fun `GIVEN no stored addresses WHEN observed THEN nothing is read`() = runTest {
        // Arrange
        coEvery { deriveAddresses.stored(WALLET_ID) } returns null

        // Act
        collect()
        advanceTimeBy(LONG_WAIT_MILLIS)

        // Assert
        coVerify(exactly = 0) { repository.getHeldShares(any(), any()) }
    }

    @Test
    fun `GIVEN no markets WHEN observed THEN nothing is read`() = runTest {
        // Arrange
        givenShares(size = "10")

        // Act
        val emissions = collect(conditionIds = emptySet())
        updater.triggerUpdate(WALLET_ID)
        advanceTimeBy(LONG_WAIT_MILLIS)

        // Assert
        assertThat(emissions).containsExactly(PolymarketHeldPositions())
        coVerify(exactly = 0) { repository.getHeldShares(any(), any()) }
    }

    @Test
    fun `GIVEN an order reported WHEN the server still shows the old size THEN it stays confirming and is polled every 3 s`() =
        runTest {
            // Arrange
            givenShares(size = "10")
            val emissions = collect()
            runCurrent()

            // Act
            createReporter().invoke(WALLET_ID, MATCHED_BUY)
            runCurrent()
            advanceTimeBy(POLL_INTERVAL_MILLIS)
            runCurrent()
            advanceTimeBy(POLL_INTERVAL_MILLIS)
            runCurrent()

            // Assert
            assertThat(emissions.last().pendingIds).containsExactly(ID)
            assertThat(emissions.last().shares).isEqualTo(createPositions(size = "10").shares)
            coVerify(exactly = 4) { repository.getHeldShares(any(), any()) }
        }

    @Test
    fun `GIVEN an order reported WHEN the server shows the new size THEN it is shown and polling stops`() = runTest {
        // Arrange
        givenShares(size = "10")
        val emissions = collect()
        runCurrent()
        createReporter().invoke(WALLET_ID, MATCHED_BUY)
        runCurrent()

        // Act
        givenShares(size = "15")
        advanceTimeBy(POLL_INTERVAL_MILLIS)
        runCurrent()
        advanceTimeBy(LONG_WAIT_MILLIS)

        // Assert
        assertThat(emissions.last()).isEqualTo(createPositions(size = "15"))
        coVerify(exactly = 3) { repository.getHeldShares(any(), any()) }
    }

    @Test
    fun `GIVEN an order reported WHEN the server never catches up THEN confirming ends at the deadline and polling stops`() =
        runTest {
            // Arrange
            givenShares(size = "10")
            val emissions = collect()
            runCurrent()

            // Act
            createReporter().invoke(WALLET_ID, UNCONFIRMED_BUY)
            advanceTimeBy(LONG_WAIT_MILLIS)

            // Assert
            assertThat(emissions.last()).isEqualTo(createPositions(size = "10"))
            coVerify(exactly = 2 + UNCONFIRMED_DEADLINE_POLLS) { repository.getHeldShares(any(), any()) }
        }

    @Test
    fun `GIVEN a closing sale reported WHEN the server still shows the sold size THEN it stays hidden`() = runTest {
        // Arrange
        givenShares(size = "10")
        val emissions = collect()
        runCurrent()

        // Act
        createReporter().invoke(WALLET_ID, CLOSING_SALE)
        runCurrent()
        advanceTimeBy(POLL_INTERVAL_MILLIS)
        runCurrent()

        // Assert
        assertThat(emissions.last().shares).isEmpty()
        coVerify(exactly = 3) { repository.getHeldShares(any(), any()) }
    }

    @Test
    fun `GIVEN a read started before an order WHEN its old size lands after the order THEN it is ignored`() = runTest {
        // Arrange
        store.update(WALLET_ID) { createPositions(size = "10") }
        val reporter = createReporter()
        var isFirstRead = true
        coEvery { repository.getHeldShares(any(), any()) } answers {
            if (isFirstRead) {
                isFirstRead = false
                reporter(WALLET_ID, MATCHED_BUY)
            }
            createSnapshot(size = "10").right()
        }

        // Act
        val emissions = collect()
        runCurrent()

        // Assert
        assertThat(emissions.last().pendingIds).containsExactly(ID)
        assertThat(emissions.last().staleSizes).isEqualTo(mapOf(ID to setOf(BigDecimal("10"), BigDecimal.ZERO)))
    }

    @Test
    fun `GIVEN an order past its deadline WHEN an observer starts THEN it never shows as confirming`() = runTest {
        // Arrange
        store.update(WALLET_ID) { createPositions(size = "10").placing(MATCHED_BUY, until = START.minusSeconds(1)) }
        givenShares(size = "10")

        // Act
        val emissions = collect()
        runCurrent()

        // Assert
        assertThat(emissions).containsExactly(createPositions(size = "10"))
        coVerify(exactly = 1) { repository.getHeldShares(any(), any()) }
    }

    @Test
    fun `GIVEN a confirming order WHEN the observer is cancelled THEN nothing more is read`() = runTest {
        // Arrange
        givenShares(size = "10")
        val observer = backgroundScope.launch { createUseCase()(WALLET_ID, setOf(CONDITION)).collect {} }
        runCurrent()
        createReporter().invoke(WALLET_ID, MATCHED_BUY)
        runCurrent()

        // Act
        observer.cancel()
        advanceTimeBy(LONG_WAIT_MILLIS)

        // Assert
        coVerify(exactly = 2) { repository.getHeldShares(any(), any()) }
    }

    @Test
    fun `GIVEN two observers WHEN an order is reported THEN both see it confirming`() = runTest {
        // Arrange
        givenShares(size = "10")
        val first = collect()
        val second = collect()
        runCurrent()

        // Act
        createReporter().invoke(WALLET_ID, MATCHED_BUY)
        runCurrent()

        // Assert
        assertThat(first.last().pendingIds).containsExactly(ID)
        assertThat(second.last().pendingIds).containsExactly(ID)
    }

    private fun TestScope.createUseCase() = ObservePolymarketHeldPositionsUseCase(
        store = store,
        repository = repository,
        deriveAddresses = deriveAddresses,
        updateListener = updater,
        dispatchers = TestingCoroutineDispatcherProvider(),
        clock = SchedulerClock(testScheduler, START),
    )

    private fun TestScope.createReporter() = ReportPolymarketOrderUseCase(
        store = store,
        positionsUpdateEmitter = updater,
        clock = SchedulerClock(testScheduler, START),
    )

    private fun TestScope.collect(conditionIds: Set<String> = setOf(CONDITION)): List<PolymarketHeldPositions> {
        val emissions = mutableListOf<PolymarketHeldPositions>()
        val useCase = createUseCase()
        backgroundScope.launch { useCase(WALLET_ID, conditionIds).collect(emissions::add) }
        return emissions
    }

    private fun givenShares(size: String) {
        coEvery { repository.getHeldShares(any(), any()) } returns createSnapshot(size).right()
    }

    private fun createSnapshot(size: String) =
        PolymarketHeldSharesSnapshot(shares = listOf(createShares(size)), fetchedAt = emptyMap())

    private fun createPositions(size: String) = PolymarketHeldPositions(shares = mapOf(ID to createShares(size)))

    private fun createShares(size: String) = PolymarketHeldShares(
        id = ID,
        size = BigDecimal(size),
        avgPrice = BigDecimal("0.4"),
        curPrice = BigDecimal("0.5"),
    )

    private companion object {
        val WALLET_ID = UserWalletId("a".repeat(64))
        val ADDRESSES = PolymarketAddresses(
            ownerAddress = "0xowner",
            depositWalletAddress = "0xdeposit",
            userWalletId = WALLET_ID,
        )
        const val CONDITION = "condition"
        const val ASSET = "asset"
        val ID = PolymarketPositionId(conditionId = CONDITION, assetId = ASSET)
        val START: Instant = Instant.parse("2026-12-03T10:00:00Z")
        const val POLL_INTERVAL_MILLIS = 3_000L
        const val LONG_WAIT_MILLIS = 600_000L
        const val UNCONFIRMED_DEADLINE_POLLS = 10
        val MATCHED_BUY = createOrder(PredictionOrderSide.BUY, PolymarketPlacedOrder.Fill.Confirmed(false))
        val UNCONFIRMED_BUY = createOrder(PredictionOrderSide.BUY, PolymarketPlacedOrder.Fill.Unconfirmed)
        val CLOSING_SALE = createOrder(PredictionOrderSide.SELL, PolymarketPlacedOrder.Fill.Confirmed(true))

        fun createOrder(side: PredictionOrderSide, fill: PolymarketPlacedOrder.Fill) = PolymarketPlacedOrder(
            conditionId = CONDITION,
            assetId = ASSET,
            side = side,
            shares = BigDecimal.ONE,
            fill = fill,
        )
    }
}