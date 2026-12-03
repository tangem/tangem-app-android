package com.tangem.domain.polymarket.positions

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PolymarketHeldPositions
import com.tangem.domain.polymarket.model.PolymarketHeldShares
import com.tangem.domain.polymarket.model.PolymarketHeldSharesSnapshot
import com.tangem.domain.polymarket.model.PolymarketPlacedOrder
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PredictionOrderSide
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.math.BigDecimal
import java.time.Instant

internal class PolymarketHeldPositionsReconciliationTest {

    @Nested
    inner class Placing {

        @Test
        fun `GIVEN a held outcome WHEN a matched buy is placed THEN its size is stale and it is pending`() {
            // Arrange
            val held = createPositions(createShares(size = "10"))

            // Act
            val actual = held.placing(createOrder(PredictionOrderSide.BUY, PolymarketPlacedOrder.Fill.Confirmed(false)))

            // Assert
            assertThat(actual).isEqualTo(
                held.copy(pendingIds = setOf(ID), staleSizes = mapOf(ID to setOf(BigDecimal("10"), BigDecimal.ZERO))),
            )
        }

        @Test
        fun `GIVEN a held outcome WHEN an unconfirmed buy is placed THEN it is not pending`() {
            // Arrange
            val held = createPositions(createShares(size = "10"))

            // Act
            val actual = held.placing(createOrder(PredictionOrderSide.BUY, PolymarketPlacedOrder.Fill.Unconfirmed))

            // Assert
            assertThat(actual).isEqualTo(held.copy(staleSizes = mapOf(ID to setOf(BigDecimal("10"), BigDecimal.ZERO))))
        }

        @Test
        fun `GIVEN nothing held WHEN an unconfirmed buy is placed THEN it is pending with zero stale`() {
            // Act
            val actual = PolymarketHeldPositions()
                .placing(createOrder(PredictionOrderSide.BUY, PolymarketPlacedOrder.Fill.Unconfirmed))

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketHeldPositions(pendingIds = setOf(ID), staleSizes = mapOf(ID to setOf(BigDecimal.ZERO))),
            )
        }

        @Test
        fun `GIVEN a held outcome WHEN a closing sale is confirmed THEN it is removed at once`() {
            // Arrange
            val held = createPositions(createShares(size = "10"))

            // Act
            val actual = held.placing(createOrder(PredictionOrderSide.SELL, PolymarketPlacedOrder.Fill.Confirmed(true)))

            // Assert
            assertThat(actual).isEqualTo(PolymarketHeldPositions(staleSizes = mapOf(ID to setOf(BigDecimal("10")))))
        }

        @Test
        fun `GIVEN a held outcome WHEN a partial sale is placed THEN it stays shown with its size stale`() {
            // Arrange
            val held = createPositions(createShares(size = "10"))
            val order = createOrder(PredictionOrderSide.SELL, PolymarketPlacedOrder.Fill.Confirmed(false))

            // Act
            val actual = held.placing(order)

            // Assert
            assertThat(actual).isEqualTo(held.copy(staleSizes = mapOf(ID to setOf(BigDecimal("10"), BigDecimal.ZERO))))
        }

        @Test
        fun `GIVEN nothing held WHEN a closing sale is confirmed THEN the sold size is stale`() {
            // Act
            val actual = PolymarketHeldPositions()
                .placing(createOrder(PredictionOrderSide.SELL, PolymarketPlacedOrder.Fill.Confirmed(true)))

            // Assert
            assertThat(actual).isEqualTo(PolymarketHeldPositions(staleSizes = mapOf(ID to setOf(BigDecimal("4")))))
        }

        @Test
        fun `GIVEN nothing held WHEN a partial sale is confirmed THEN zero is stale`() {
            // Act
            val actual = PolymarketHeldPositions()
                .placing(createOrder(PredictionOrderSide.SELL, PolymarketPlacedOrder.Fill.Confirmed(false)))

            // Assert
            assertThat(actual).isEqualTo(PolymarketHeldPositions(staleSizes = mapOf(ID to setOf(BigDecimal.ZERO))))
        }

        @Test
        fun `GIVEN nothing held and no order size WHEN a closing sale is confirmed THEN nothing changes`() {
            // Arrange
            val order = createOrder(PredictionOrderSide.SELL, PolymarketPlacedOrder.Fill.Confirmed(true), shares = null)

            // Act
            val actual = PolymarketHeldPositions().placing(order)

            // Assert
            assertThat(actual).isEqualTo(PolymarketHeldPositions())
        }

        @Test
        fun `GIVEN a closing sale WHEN a buy follows before any answer THEN both sizes stay stale`() {
            // Arrange
            val held = createPositions(createShares(size = "10"))
                .placing(createOrder(PredictionOrderSide.SELL, PolymarketPlacedOrder.Fill.Confirmed(true)))

            // Act
            val actual = held.placing(createOrder(PredictionOrderSide.BUY, PolymarketPlacedOrder.Fill.Confirmed(false)))

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketHeldPositions(
                    pendingIds = setOf(ID),
                    staleSizes = mapOf(ID to setOf(BigDecimal("10"), BigDecimal.ZERO)),
                ),
            )
        }

        @Test
        fun `GIVEN an order without a market WHEN placed THEN nothing changes`() {
            // Arrange
            val held = createPositions(createShares(size = "10"))
            val order = createOrder(PredictionOrderSide.BUY, PolymarketPlacedOrder.Fill.Unconfirmed)

            // Act
            val actual = held.placing(order.copy(conditionId = null))

            // Assert
            assertThat(actual).isEqualTo(held)
        }
    }

    @Nested
    inner class Applying {

        @Test
        fun `GIVEN a held outcome WHEN the answer omits it THEN it is removed`() {
            // Arrange
            val held = createPositions(createShares(size = "10"))

            // Act
            val actual = held.applying(createSnapshot(fetchedAt = null), setOf(CONDITION))

            // Assert
            assertThat(actual).isEqualTo(PolymarketHeldPositions())
        }

        @ParameterizedTest
        @EnumSource(PredictionOrderSide::class)
        fun `GIVEN an order placed on a held outcome WHEN the answer omits it THEN it stays shown`(
            side: PredictionOrderSide,
        ) {
            // Arrange
            val held = createPositions(createShares(size = "10"))
                .placing(createOrder(side, PolymarketPlacedOrder.Fill.Confirmed(false)))

            // Act
            val actual = held.applying(createSnapshot(fetchedAt = null), setOf(CONDITION))

            // Assert
            assertThat(actual).isEqualTo(held)
        }

        @Test
        fun `GIVEN an outcome of another market WHEN an answer arrives THEN it is untouched`() {
            // Arrange
            val other = createShares(size = "3").copy(id = PolymarketPositionId("other", ASSET))
            val held = createPositions(other)

            // Act
            val actual = held.applying(createSnapshot(fetchedAt = null), setOf(CONDITION))

            // Assert
            assertThat(actual).isEqualTo(held)
        }

        @Test
        fun `GIVEN a stale size WHEN the answer repeats it at another scale THEN it is ignored`() {
            // Arrange
            val held = createPositions(createShares(size = "10")).placing(
                createOrder(PredictionOrderSide.BUY, PolymarketPlacedOrder.Fill.Confirmed(false)),
            )

            // Act
            val actual = held.applying(createSnapshot(null, createShares(size = "10.000")), setOf(CONDITION))

            // Assert
            assertThat(actual).isEqualTo(held)
        }

        @Test
        fun `GIVEN a pending buy WHEN a new size arrives THEN it confirms`() {
            // Arrange
            val held = createPositions(createShares(size = "10")).placing(
                createOrder(PredictionOrderSide.BUY, PolymarketPlacedOrder.Fill.Confirmed(false)),
            )
            val answer = createShares(size = "15")

            // Act
            val actual = held.applying(createSnapshot(null, answer), setOf(CONDITION))

            // Assert
            assertThat(actual).isEqualTo(createPositions(answer))
        }

        @Test
        fun `GIVEN a closing sale WHEN the answer still lists the old size THEN it stays removed`() {
            // Arrange
            val held = createPositions(createShares(size = "10")).placing(
                createOrder(PredictionOrderSide.SELL, PolymarketPlacedOrder.Fill.Confirmed(true)),
            )

            // Act
            val actual = held.applying(createSnapshot(null, createShares(size = "10")), setOf(CONDITION))

            // Assert
            assertThat(actual).isEqualTo(held)
        }

        @Test
        fun `GIVEN a newer answer applied WHEN an older one arrives THEN it is dropped`() {
            // Arrange
            val newer = createShares(size = "15")
            val held = PolymarketHeldPositions().applying(createSnapshot(LATER, newer), setOf(CONDITION))

            // Act
            val actual = held.applying(createSnapshot(EARLIER, createShares(size = "10")), setOf(CONDITION))

            // Assert
            assertThat(actual).isEqualTo(createPositions(newer).copy(fetchedAt = mapOf(CONDITION to LATER)))
        }

        @Test
        fun `GIVEN conditions read at different times WHEN an answer between them arrives THEN only the older condition takes it`() {
            // Arrange
            val newer = createShares(size = "15")
            val batch = PolymarketHeldSharesSnapshot(
                shares = listOf(newer),
                fetchedAt = mapOf(CONDITION to LATER, OTHER_CONDITION to EARLIER),
            )
            val held = PolymarketHeldPositions().applying(batch, setOf(CONDITION, OTHER_CONDITION))
            val between = PolymarketHeldSharesSnapshot(
                shares = listOf(createShares(size = "10")),
                fetchedAt = mapOf(CONDITION to BETWEEN, OTHER_CONDITION to BETWEEN),
            )

            // Act
            val actual = held.applying(between, setOf(CONDITION, OTHER_CONDITION))

            // Assert
            val fetchedAt = mapOf(CONDITION to LATER, OTHER_CONDITION to BETWEEN)
            assertThat(actual).isEqualTo(createPositions(newer).copy(fetchedAt = fetchedAt))
        }

        @Test
        fun `GIVEN two stale sizes WHEN either is answered THEN both answers are ignored`() {
            // Arrange
            val held = createPositions(createShares(size = "10"))
                .placing(createOrder(PredictionOrderSide.SELL, PolymarketPlacedOrder.Fill.Confirmed(true)))
                .placing(createOrder(PredictionOrderSide.BUY, PolymarketPlacedOrder.Fill.Confirmed(false)))

            // Act
            val answers = listOf(
                held.applying(createSnapshot(null, createShares("10")), setOf(CONDITION)),
                held.applying(createSnapshot(null), setOf(CONDITION)),
            )

            // Assert
            assertThat(answers).containsExactly(held, held)
        }

        @Test
        fun `GIVEN a dated answer applied WHEN an undated one arrives THEN it is applied and the date kept`() {
            // Arrange
            val held = PolymarketHeldPositions().applying(createSnapshot(LATER, createShares("10")), setOf(CONDITION))
            val undated = createShares(size = "15")

            // Act
            val actual = held.applying(createSnapshot(null, undated), setOf(CONDITION))

            // Assert
            assertThat(actual).isEqualTo(createPositions(undated).copy(fetchedAt = mapOf(CONDITION to LATER)))
        }

        @Test
        fun `GIVEN an older answer applied WHEN a newer one arrives THEN it replaces it`() {
            // Arrange
            val held = PolymarketHeldPositions().applying(createSnapshot(EARLIER, createShares("10")), setOf(CONDITION))
            val newer = createShares(size = "15")

            // Act
            val actual = held.applying(createSnapshot(LATER, newer), setOf(CONDITION))

            // Assert
            assertThat(actual).isEqualTo(createPositions(newer).copy(fetchedAt = mapOf(CONDITION to LATER)))
        }
    }

    @Nested
    inner class Expiring {

        @Test
        fun `GIVEN a stale size WHEN it expires THEN the same answer is taken`() {
            // Arrange
            val held = createPositions(createShares(size = "10")).placing(
                createOrder(PredictionOrderSide.BUY, PolymarketPlacedOrder.Fill.Confirmed(false)),
            )

            // Act
            val actual = held.expiring(ID).applying(createSnapshot(null, createShares("10")), setOf(CONDITION))

            // Assert
            assertThat(actual).isEqualTo(createPositions(createShares(size = "10")))
        }

        @Test
        fun `GIVEN a pending outcome WHEN settled THEN it is neither pending nor stale`() {
            // Arrange
            val held = PolymarketHeldPositions()
                .placing(createOrder(PredictionOrderSide.BUY, PolymarketPlacedOrder.Fill.Unconfirmed))

            // Act
            val actual = held.settling(ID)

            // Assert
            assertThat(actual).isEqualTo(PolymarketHeldPositions())
        }
    }

    private fun createPositions(vararg shares: PolymarketHeldShares) =
        PolymarketHeldPositions(shares = shares.associateBy { it.id })

    private fun createShares(size: String) = PolymarketHeldShares(
        id = ID,
        size = BigDecimal(size),
        avgPrice = BigDecimal("0.4"),
        curPrice = BigDecimal("0.5"),
    )

    private fun createSnapshot(fetchedAt: Instant?, vararg shares: PolymarketHeldShares) = PolymarketHeldSharesSnapshot(
        shares = shares.toList(),
        fetchedAt = fetchedAt?.let { mapOf(CONDITION to it) }.orEmpty(),
    )

    private fun createOrder(side: PredictionOrderSide, fill: PolymarketPlacedOrder.Fill, shares: String? = "4") =
        PolymarketPlacedOrder(
            conditionId = CONDITION,
            assetId = ASSET,
            side = side,
            shares = shares?.let(::BigDecimal),
            fill = fill,
        )

    private companion object {
        const val CONDITION = "condition"
        const val OTHER_CONDITION = "other condition"
        const val ASSET = "asset"
        val ID = PolymarketPositionId(conditionId = CONDITION, assetId = ASSET)
        val EARLIER: Instant = Instant.parse("2026-12-02T11:00:00Z")
        val BETWEEN: Instant = Instant.parse("2026-12-02T11:00:02Z")
        val LATER: Instant = Instant.parse("2026-12-02T11:00:05Z")
    }
}