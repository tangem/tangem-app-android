package com.tangem.features.polymarket.impl.common.positions

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketHeldPositions
import com.tangem.domain.polymarket.model.PolymarketHeldShares
import com.tangem.domain.polymarket.model.PolymarketLiveQuote
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.usecase.ObservePolymarketHeldPositionsUseCase
import com.tangem.domain.polymarket.usecase.ObservePolymarketLiveQuotesUseCase
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class PolymarketEventPositionsTest {

    private val held = MutableStateFlow(PolymarketHeldPositions())
    private val observeHeld: ObservePolymarketHeldPositionsUseCase = mockk {
        every { this@mockk(WALLET, any()) } returns held
    }
    private val observeQuotes: ObservePolymarketLiveQuotesUseCase = mockk {
        every { this@mockk(any()) } returns emptyFlow()
    }

    @Test
    fun `GIVEN shares in and out of the event WHEN resumed THEN only the event's outcomes are held`() = runTest {
        // Arrange
        val home = shares("home")
        held.value = PolymarketHeldPositions(
            shares = listOf(home, shares("other"), shares("draw", conditionId = "elsewhere")).associateBy { it.id },
        )
        val positions = positions()
        positions.follow(OUTCOMES)

        // Act
        positions.resume()
        runCurrent()

        // Assert
        assertThat(positions.state.value).isEqualTo(PolymarketHeldOutcomes(positions = mapOf("home" to home)))
        verify(exactly = 1) { observeHeld(WALLET, setOf(CONDITION)) }
    }

    @Test
    fun `GIVEN a pending outcome WHEN resumed THEN it is confirming`() = runTest {
        // Arrange
        held.value = PolymarketHeldPositions(pendingIds = setOf(PolymarketPositionId(CONDITION, "draw")))
        val positions = positions()
        positions.follow(OUTCOMES)

        // Act
        positions.resume()
        runCurrent()

        // Assert
        assertThat(positions.state.value).isEqualTo(PolymarketHeldOutcomes(confirming = setOf("draw")))
    }

    @Test
    fun `GIVEN a paused screen WHEN outcomes are followed THEN nothing is observed`() = runTest {
        // Arrange
        val positions = positions()

        // Act
        positions.follow(OUTCOMES)
        runCurrent()

        // Assert
        verify(exactly = 0) { observeHeld(any(), any()) }
    }

    @Test
    fun `GIVEN held outcomes WHEN no outcomes are followed THEN they are dropped`() = runTest {
        // Arrange
        held.value = PolymarketHeldPositions(shares = listOf(shares("home")).associateBy { it.id })
        val positions = positions()
        positions.follow(OUTCOMES)
        positions.resume()
        runCurrent()

        // Act
        positions.follow(emptyMap())
        runCurrent()

        // Assert
        assertThat(positions.state.value).isEqualTo(PolymarketHeldOutcomes())
        verify(exactly = 1) { observeHeld(any(), any()) }
    }

    @Test
    fun `GIVEN followed outcomes WHEN another market joins THEN both markets are observed`() = runTest {
        // Arrange
        val positions = positions()
        positions.follow(OUTCOMES)
        positions.resume()
        runCurrent()

        // Act
        positions.follow(OUTCOMES + ("winner" to "other-condition"))
        runCurrent()

        // Assert
        verify(exactly = 1) { observeHeld(WALLET, setOf(CONDITION, "other-condition")) }
    }

    @Test
    fun `GIVEN a held outcome WHEN its quote is live THEN its best bid is kept until the screen pauses`() = runTest {
        // Arrange
        held.value = PolymarketHeldPositions(shares = listOf(shares("home")).associateBy { it.id })
        every { observeQuotes(setOf("home")) } returns MutableStateFlow(mapOf("home" to quote(LIVE)))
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
        held.value = PolymarketHeldPositions(shares = listOf(shares("home")).associateBy { it.id })
        every { observeQuotes(setOf("home")) } returns
            MutableStateFlow(mapOf("home" to quote(PolymarketLiveQuote.Status.STALE)))
        val positions = positions()
        positions.follow(OUTCOMES)

        // Act
        positions.resume()
        runCurrent()

        // Assert
        assertThat(positions.state.value.bestBids).isEmpty()
    }

    private fun shares(assetId: String, conditionId: String = CONDITION) = PolymarketHeldShares(
        id = PolymarketPositionId(conditionId = conditionId, assetId = assetId),
        size = BigDecimal("10"),
        avgPrice = BigDecimal("0.3"),
        curPrice = BigDecimal("0.5"),
    )

    private fun quote(status: PolymarketLiveQuote.Status) =
        PolymarketLiveQuote("home", bestBid = BigDecimal("0.4"), status = status)

    private fun TestScope.positions() = PolymarketEventPositions(
        scope = backgroundScope,
        userWalletId = WALLET,
        observeHeldPositions = observeHeld,
        observeQuotes = observeQuotes,
    )

    private companion object {
        val WALLET = UserWalletId("011")
        const val CONDITION = "condition"
        val OUTCOMES = mapOf("home" to CONDITION, "draw" to CONDITION, "away" to CONDITION)
        val LIVE = PolymarketLiveQuote.Status.LIVE
    }
}