package com.tangem.features.polymarket.impl.common.positions

import com.google.common.truth.Truth.assertThat
import com.tangem.features.polymarket.impl.createPolymarketMarket
import com.tangem.features.polymarket.impl.createPolymarketOutcome
import org.junit.jupiter.api.Test

internal class PolymarketConditionIdsTest {

    @Test
    fun `GIVEN markets with and without a condition WHEN conditionIdsByAssetId THEN each outcome maps to its condition`() {
        // Arrange
        val markets = sequenceOf(
            createPolymarketMarket(
                id = "winner",
                conditionId = "c-winner",
                outcomes = listOf(createPolymarketOutcome(assetId = "yes"), createPolymarketOutcome(assetId = "no")),
            ),
            createPolymarketMarket(
                id = "unknown",
                conditionId = null,
                outcomes = listOf(createPolymarketOutcome(assetId = "orphan")),
            ),
            createPolymarketMarket(
                id = "total",
                conditionId = "c-total",
                outcomes = listOf(createPolymarketOutcome(assetId = "over")),
            ),
        )

        // Act
        val actual = markets.conditionIdsByAssetId()

        // Assert
        assertThat(actual).isEqualTo(mapOf("yes" to "c-winner", "no" to "c-winner", "over" to "c-total"))
    }
}