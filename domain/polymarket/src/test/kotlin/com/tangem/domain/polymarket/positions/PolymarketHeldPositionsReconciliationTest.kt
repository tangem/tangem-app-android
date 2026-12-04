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
            val actual = held.placing(MATCHED_BUY, until = UNTIL)

            // Assert
            assertThat(actual).isEqualTo(
                held.copy(
                    pendingIds = setOf(ID),
                    staleSizes = mapOf(ID to setOf(BigDecimal("10"), BigDecimal.ZERO)),
                    awaitedUntil = mapOf(ID to UNTIL),
                ),
            )
        }

        @Test
        fun `GIVEN a held outcome WHEN an unconfirmed buy is placed THEN it is not pending`() {
            // Arrange
            val held = createPositions(createShares(size = "10"))

            // Act
            val actual = held.placing(UNCONFIRMED_BUY, until = UNTIL)

            // Assert
            assertThat(actual).isEqualTo(
                held.copy(
                    staleSizes = mapOf(ID to setOf(BigDecimal("10"), BigDecimal.ZERO)),
                    awaitedUntil = mapOf(ID to UNTIL),
                ),
            )
        }

        @Test
        fun `GIVEN nothing held WHEN an unconfirmed buy is placed THEN it is pending with zero stale`() {
            // Act
            val actual = PolymarketHeldPositions().placing(UNCONFIRMED_BUY, until = UNTIL)

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketHeldPositions(
                    pendingIds = setOf(ID),
                    staleSizes = mapOf(ID to setOf(BigDecimal.ZERO)),
                    awaitedUntil = mapOf(ID to UNTIL),
                ),
            )
        }

        @Test
        fun `GIVEN a held outcome WHEN a closing sale is confirmed THEN it is removed at once`() {
            // Arrange
            val held = createPositions(createShares(size = "10"))

            // Act
            val actual = held.placing(CLOSING_SALE, until = UNTIL)

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketHeldPositions(
                    staleSizes = mapOf(ID to setOf(BigDecimal("10"))),
                    awaitedUntil = mapOf(ID to UNTIL),
                ),
            )
        }

        @Test
        fun `GIVEN a held outcome WHEN a partial sale is placed THEN it stays shown with its size stale`() {
            // Arrange
            val held = createPositions(createShares(size = "10"))

            // Act
            val actual = held.placing(PARTIAL_SALE, until = UNTIL)

            // Assert
            assertThat(actual).isEqualTo(
                held.copy(
                    staleSizes = mapOf(ID to setOf(BigDecimal("10"), BigDecimal.ZERO)),
                    awaitedUntil = mapOf(ID to UNTIL),
                ),
            )
        }

        @Test
        fun `GIVEN a held outcome WHEN an unconfirmed sale is placed THEN it stays shown and is pending`() {
            // Arrange
            val held = createPositions(createShares(size = "10"))

            // Act
            val actual = held.placing(UNCONFIRMED_SALE, until = UNTIL)

            // Assert
            assertThat(actual).isEqualTo(
                held.copy(
                    pendingIds = setOf(ID),
                    staleSizes = mapOf(ID to setOf(BigDecimal("10"), BigDecimal.ZERO)),
                    awaitedUntil = mapOf(ID to UNTIL),
                ),
            )
        }

        @Test
        fun `GIVEN nothing held WHEN an unconfirmed sale is placed THEN it is not pending`() {
            // Act
            val actual = PolymarketHeldPositions().placing(UNCONFIRMED_SALE, until = UNTIL)

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketHeldPositions(
                    staleSizes = mapOf(ID to setOf(BigDecimal.ZERO)),
                    awaitedUntil = mapOf(ID to UNTIL),
                ),
            )
        }

        @Test
        fun `GIVEN nothing held WHEN a closing sale is confirmed THEN the sold size is stale`() {
            // Act
            val actual = PolymarketHeldPositions().placing(CLOSING_SALE, until = UNTIL)

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketHeldPositions(
                    staleSizes = mapOf(ID to setOf(BigDecimal("4"))),
                    awaitedUntil = mapOf(ID to UNTIL),
                ),
            )
        }

        @Test
        fun `GIVEN nothing held WHEN a partial sale is confirmed THEN zero is stale`() {
            // Act
            val actual = PolymarketHeldPositions().placing(PARTIAL_SALE, until = UNTIL)

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketHeldPositions(
                    staleSizes = mapOf(ID to setOf(BigDecimal.ZERO)),
                    awaitedUntil = mapOf(ID to UNTIL),
                ),
            )
        }

        @Test
        fun `GIVEN nothing held and no order size WHEN a closing sale is confirmed THEN nothing changes`() {
            // Act
            val actual = PolymarketHeldPositions().placing(CLOSING_SALE.copy(shares = null), until = UNTIL)

            // Assert
            assertThat(actual).isEqualTo(PolymarketHeldPositions())
        }

        @Test
        fun `GIVEN a closing sale WHEN a buy follows before any answer THEN both sizes stay stale`() {
            // Arrange
            val held = createPositions(createShares(size = "10")).placing(CLOSING_SALE, until = UNTIL)

            // Act
            val actual = held.placing(MATCHED_BUY, until = UNTIL)

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketHeldPositions(
                    pendingIds = setOf(ID),
                    staleSizes = mapOf(ID to setOf(BigDecimal("10"), BigDecimal.ZERO)),
                    awaitedUntil = mapOf(ID to UNTIL),
                ),
            )
        }

        @Test
        fun `GIVEN an awaited order WHEN a second order on the same outcome is placed THEN the later deadline is kept and stale sizes merge`() {
            // Arrange
            val held = createPositions(createShares(size = "10")).placing(MATCHED_BUY, until = LATE_UNTIL)

            // Act
            val actual = held.copy(shares = mapOf(ID to createShares(size = "12")))
                .placing(PARTIAL_SALE, until = UNTIL)

            // Assert
            assertThat(actual.awaitedUntil).isEqualTo(mapOf(ID to LATE_UNTIL))
            assertThat(actual.staleSizes)
                .isEqualTo(mapOf(ID to setOf(BigDecimal("10"), BigDecimal.ZERO, BigDecimal("12"))))
        }

        @Test
        fun `GIVEN an awaited order WHEN a second order with a later deadline is placed THEN the deadline moves`() {
            // Arrange
            val held = createPositions(createShares(size = "10")).placing(UNCONFIRMED_BUY, until = UNTIL)

            // Act
            val actual = held.placing(MATCHED_BUY, until = LATE_UNTIL)

            // Assert
            assertThat(actual.awaitedUntil).isEqualTo(mapOf(ID to LATE_UNTIL))
        }

        @Test
        fun `GIVEN an order without a market WHEN placed THEN nothing changes`() {
            // Arrange
            val held = createPositions(createShares(size = "10"))

            // Act
            val actual = held.placing(UNCONFIRMED_BUY.copy(conditionId = null), until = UNTIL)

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
                .placing(createOrder(side, PolymarketPlacedOrder.Fill.Confirmed(false)), until = UNTIL)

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
            val held = createPositions(createShares(size = "10")).placing(MATCHED_BUY, until = UNTIL)

            // Act
            val actual = held.applying(createSnapshot(null, createShares(size = "10.000")), setOf(CONDITION))

            // Assert
            assertThat(actual).isEqualTo(held)
        }

        @Test
        fun `GIVEN a pending buy WHEN a new size arrives THEN it confirms and is no longer awaited`() {
            // Arrange
            val held = createPositions(createShares(size = "10")).placing(MATCHED_BUY, until = UNTIL)
            val answer = createShares(size = "15")

            // Act
            val actual = held.applying(createSnapshot(null, answer), setOf(CONDITION))

            // Assert
            assertThat(actual).isEqualTo(createPositions(answer))
        }

        @Test
        fun `GIVEN an unconfirmed sale WHEN the answer omits the outcome THEN it stays pending`() {
            // Arrange
            val held = createPositions(createShares(size = "10")).placing(UNCONFIRMED_SALE, until = UNTIL)

            // Act
            val actual = held.applying(createSnapshot(fetchedAt = null), setOf(CONDITION))

            // Assert
            assertThat(actual).isEqualTo(held)
        }

        @Test
        fun `GIVEN an unconfirmed sale WHEN a smaller size arrives THEN it is no longer pending`() {
            // Arrange
            val held = createPositions(createShares(size = "10")).placing(UNCONFIRMED_SALE, until = UNTIL)
            val answer = createShares(size = "6")

            // Act
            val actual = held.applying(createSnapshot(null, answer), setOf(CONDITION))

            // Assert
            assertThat(actual).isEqualTo(createPositions(answer))
        }

        @Test
        fun `GIVEN a closing sale WHEN the answer still lists the old size THEN it stays removed`() {
            // Arrange
            val held = createPositions(createShares(size = "10")).placing(CLOSING_SALE, until = UNTIL)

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
                .placing(CLOSING_SALE, until = UNTIL)
                .placing(MATCHED_BUY, until = UNTIL)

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
    inner class Expired {

        @Test
        fun `GIVEN a deadline passed WHEN expired THEN the pending and stale state is settled`() {
            // Arrange
            val held = PolymarketHeldPositions().placing(UNCONFIRMED_BUY, until = UNTIL)

            // Act
            val actual = held.expired(now = UNTIL)

            // Assert
            assertThat(actual).isEqualTo(PolymarketHeldPositions())
        }

        @Test
        fun `GIVEN an unconfirmed sale WHEN its deadline passes THEN it is no longer pending and stays held`() {
            // Arrange
            val shares = createShares(size = "10")
            val held = createPositions(shares).placing(UNCONFIRMED_SALE, until = UNTIL)

            // Act
            val actual = held.expired(now = UNTIL)

            // Assert
            assertThat(actual).isEqualTo(createPositions(shares))
        }

        @Test
        fun `GIVEN a deadline ahead WHEN expired THEN nothing changes`() {
            // Arrange
            val held = PolymarketHeldPositions().placing(UNCONFIRMED_BUY, until = UNTIL)

            // Act
            val actual = held.expired(now = UNTIL.minusMillis(1))

            // Assert
            assertThat(actual).isEqualTo(held)
        }

        @Test
        fun `GIVEN two outcomes WHEN only one deadline passed THEN only that one is settled`() {
            // Arrange
            val otherId = PolymarketPositionId(conditionId = OTHER_CONDITION, assetId = ASSET)
            val held = PolymarketHeldPositions()
                .placing(UNCONFIRMED_BUY, until = UNTIL)
                .placing(UNCONFIRMED_BUY.copy(conditionId = OTHER_CONDITION), until = LATE_UNTIL)

            // Act
            val actual = held.expired(now = UNTIL)

            // Assert
            assertThat(actual).isEqualTo(
                PolymarketHeldPositions(
                    pendingIds = setOf(otherId),
                    staleSizes = mapOf(otherId to setOf(BigDecimal.ZERO)),
                    awaitedUntil = mapOf(otherId to LATE_UNTIL),
                ),
            )
        }

        @Test
        fun `GIVEN a stale size expired WHEN the same answer arrives THEN it is taken`() {
            // Arrange
            val held = createPositions(createShares(size = "10")).placing(MATCHED_BUY, until = UNTIL)

            // Act
            val actual = held.expired(now = UNTIL).applying(createSnapshot(null, createShares("10")), setOf(CONDITION))

            // Assert
            assertThat(actual).isEqualTo(createPositions(createShares(size = "10")))
        }

        @Test
        fun `GIVEN an awaited outcome WHEN asked about its market THEN it is awaiting and other markets are not`() {
            // Arrange
            val held = PolymarketHeldPositions().placing(UNCONFIRMED_BUY, until = UNTIL)

            // Act
            val awaiting = listOf(held.isAwaiting(setOf(CONDITION)), held.isAwaiting(setOf(OTHER_CONDITION)))

            // Assert
            assertThat(awaiting).containsExactly(true, false).inOrder()
        }

        @Test
        fun `GIVEN a pending outcome WHEN settled THEN it is neither pending, stale nor awaited`() {
            // Arrange
            val held = PolymarketHeldPositions().placing(UNCONFIRMED_BUY, until = UNTIL)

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

    private companion object {
        const val CONDITION = "condition"
        const val OTHER_CONDITION = "other condition"
        const val ASSET = "asset"
        val ID = PolymarketPositionId(conditionId = CONDITION, assetId = ASSET)
        val EARLIER: Instant = Instant.parse("2026-12-02T11:00:00Z")
        val BETWEEN: Instant = Instant.parse("2026-12-02T11:00:02Z")
        val LATER: Instant = Instant.parse("2026-12-02T11:00:05Z")
        val UNTIL: Instant = Instant.parse("2026-12-02T11:00:30Z")
        val LATE_UNTIL: Instant = Instant.parse("2026-12-02T11:02:00Z")
        val MATCHED_BUY = createOrder(PredictionOrderSide.BUY, PolymarketPlacedOrder.Fill.Confirmed(false))
        val UNCONFIRMED_BUY = createOrder(PredictionOrderSide.BUY, PolymarketPlacedOrder.Fill.Unconfirmed)
        val CLOSING_SALE = createOrder(PredictionOrderSide.SELL, PolymarketPlacedOrder.Fill.Confirmed(true))
        val PARTIAL_SALE = createOrder(PredictionOrderSide.SELL, PolymarketPlacedOrder.Fill.Confirmed(false))
        val UNCONFIRMED_SALE = createOrder(PredictionOrderSide.SELL, PolymarketPlacedOrder.Fill.Unconfirmed)

        fun createOrder(side: PredictionOrderSide, fill: PolymarketPlacedOrder.Fill) = PolymarketPlacedOrder(
            conditionId = CONDITION,
            assetId = ASSET,
            side = side,
            shares = BigDecimal("4"),
            fill = fill,
        )
    }
}