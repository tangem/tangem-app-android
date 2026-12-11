package com.tangem.domain.polymarket.usecase

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.flow.PredictionPositionsUpdateEmitter
import com.tangem.domain.polymarket.model.PolymarketHeldPositions
import com.tangem.domain.polymarket.model.PolymarketHeldShares
import com.tangem.domain.polymarket.model.PolymarketPlacedOrder
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PredictionOrderSide
import com.tangem.domain.polymarket.positions.InMemoryHeldPositionsStore
import io.mockk.clearMocks
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

internal class ReportPolymarketOrderUseCaseTest {

    private val emitter: PredictionPositionsUpdateEmitter = mockk(relaxUnitFun = true)
    private val store = InMemoryHeldPositionsStore()
    private val useCase = ReportPolymarketOrderUseCase(
        store = store,
        positionsUpdateEmitter = emitter,
        clock = Clock.fixed(NOW, ZoneOffset.UTC),
    )

    @BeforeEach
    fun reset() {
        clearMocks(emitter)
        store.clear(WALLET_ID)
    }

    @Test
    fun `GIVEN a matched buy WHEN reported THEN it is pending for 120 s and the positions are re-read`() {
        // Act
        useCase(WALLET_ID, createOrder(PredictionOrderSide.BUY, PolymarketPlacedOrder.Fill.Confirmed(false)))

        // Assert
        assertThat(store.get(WALLET_ID)).isEqualTo(
            PolymarketHeldPositions(
                pendingIds = setOf(ID),
                staleSizes = mapOf(ID to setOf(BigDecimal.ZERO)),
                awaitedUntil = mapOf(ID to NOW.plusSeconds(120)),
            ),
        )
        verify(exactly = 1) { emitter.triggerUpdate(WALLET_ID) }
    }

    @Test
    fun `GIVEN an unconfirmed buy WHEN reported THEN it is awaited for 30 s`() {
        // Act
        useCase(WALLET_ID, createOrder(PredictionOrderSide.BUY, PolymarketPlacedOrder.Fill.Unconfirmed))

        // Assert
        assertThat(store.get(WALLET_ID).awaitedUntil).isEqualTo(mapOf(ID to NOW.plusSeconds(30)))
    }

    @Test
    fun `GIVEN a held outcome WHEN a closing sale is reported THEN it is hidden at once`() {
        // Arrange
        val held = PolymarketHeldShares(id = ID, size = BigDecimal.TEN, avgPrice = null, curPrice = null)
        store.update(WALLET_ID) { PolymarketHeldPositions(shares = mapOf(ID to held)) }

        // Act
        useCase(WALLET_ID, createOrder(PredictionOrderSide.SELL, PolymarketPlacedOrder.Fill.Confirmed(true)))

        // Assert
        assertThat(store.get(WALLET_ID)).isEqualTo(
            PolymarketHeldPositions(
                staleSizes = mapOf(ID to setOf(BigDecimal.TEN)),
                awaitedUntil = mapOf(ID to NOW.plusSeconds(30)),
            ),
        )
        verify(exactly = 1) { emitter.triggerUpdate(WALLET_ID) }
    }

    @Test
    fun `GIVEN an order without a market WHEN reported THEN the store is unchanged and the positions are re-read`() {
        // Act
        useCase(
            WALLET_ID,
            createOrder(PredictionOrderSide.BUY, PolymarketPlacedOrder.Fill.Unconfirmed).copy(conditionId = null),
        )

        // Assert
        assertThat(store.get(WALLET_ID)).isEqualTo(PolymarketHeldPositions())
        verify(exactly = 1) { emitter.triggerUpdate(WALLET_ID) }
    }

    private fun createOrder(side: PredictionOrderSide, fill: PolymarketPlacedOrder.Fill) = PolymarketPlacedOrder(
        conditionId = CONDITION,
        assetId = ASSET,
        side = side,
        shares = BigDecimal.ONE,
        fill = fill,
    )

    private companion object {
        val WALLET_ID = UserWalletId("a".repeat(64))
        const val CONDITION = "condition"
        const val ASSET = "asset"
        val ID = PolymarketPositionId(conditionId = CONDITION, assetId = ASSET)
        val NOW: Instant = Instant.parse("2026-12-03T10:00:00Z")
    }
}