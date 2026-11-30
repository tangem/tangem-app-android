package com.tangem.data.polymarket.quote

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.polymarket.model.PolymarketBuyBook
import com.tangem.grow.datasource.polymarket.socket.PolymarketMarketEventDto
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class PolymarketBuyBookTrackerTest {

    @Test
    fun `GIVEN a snapshot WHEN sizes change or vanish THEN asks stay sorted and older updates are ignored`() {
        // Arrange
        val tracker = PolymarketBuyBookTracker()
        tracker.apply(snapshot())

        // Act
        val changes = listOf(
            change("0.60", "0", best = "0.61"),
            change("0.61", "4", best = "0.61"),
        )
        val updated = tracker.apply(PolymarketMarketEventDto.PriceChange(changes, "3"))

        // Assert
        assertThat(updated?.asks).containsExactly(level("0.61", "4"), level("0.7", "1")).inOrder()
        assertThat(tracker.apply(snapshot())).isEqualTo(updated)
    }

    @Test
    fun `GIVEN unreadable depth WHEN a top price arrives THEN only the ask is used until a fresh snapshot`() {
        // Arrange
        val tracker = PolymarketBuyBookTracker()
        tracker.apply(snapshot())

        // Act
        val unreadable = tracker.apply(PolymarketMarketEventDto.PriceChange(listOf(change("?", "2", "0.6")), "2"))
        val top = tracker.apply(PolymarketMarketEventDto.BestBidAsk("a", "0.40", "0.61", "3"))

        // Assert
        assertThat(unreadable).isEqualTo(PolymarketBuyBook(BigDecimal("0.6"), null))
        assertThat(top).isEqualTo(PolymarketBuyBook(BigDecimal("0.61"), null))
        assertThat(tracker.apply(snapshot().copy(timestamp = "4"))?.asks).hasSize(2)
    }

    private fun snapshot() = PolymarketMarketEventDto.Book(
        "a", listOf(PolymarketMarketEventDto.Level("0.4", "1")),
        listOf(PolymarketMarketEventDto.Level("0.70", "1"), PolymarketMarketEventDto.Level("0.60", "3")), "1",
    )

    private fun change(price: String, size: String, best: String) =
        PolymarketMarketEventDto.Change("a", "0.40", best, "SELL", price, size)

    private fun level(price: String, size: String) = PolymarketBuyBook.Level(BigDecimal(price), BigDecimal(size))
}