package com.tangem.domain.polymarket.model

import com.google.common.truth.Truth.assertThat
import com.tangem.test.core.ProvideTestModels
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class PolymarketCashOutTest {

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN a held outcome WHEN a cash out is checked THEN any market accepting orders for it allows one`(
        model: Model,
    ) {
        // Act
        val actual = model.shares.canCashOut(model.market)

        // Assert
        assertThat(actual).isEqualTo(model.expected)
    }

    private fun provideTestModels() = listOf(
        Model(shares = createShares(), market = createMarket(), expected = true),
        Model(shares = createShares(size = "0"), market = createMarket(), expected = false),
        Model(shares = createShares(), market = createMarket(isAcceptingOrders = false), expected = false),
        Model(
            shares = createShares(),
            market = createMarket(status = PolymarketStatus.CLOSED, isAcceptingOrders = true),
            expected = true,
        ),
        Model(
            shares = createShares(),
            market = createMarket(status = PolymarketStatus.CLOSED, isAcceptingOrders = false),
            expected = false,
        ),
        Model(
            shares = createShares(),
            market = createMarket(status = PolymarketStatus.ARCHIVED, isAcceptingOrders = true),
            expected = true,
        ),
        Model(shares = createShares(), market = createMarket(assetId = "legacy"), expected = false),
    )

    private fun createShares(size: String = "10") = PolymarketHeldShares(
        id = PolymarketPositionId(conditionId = "condition", assetId = ASSET),
        size = BigDecimal(size),
        avgPrice = null,
        curPrice = null,
    )

    private fun createMarket(
        status: PolymarketStatus = PolymarketStatus.ACTIVE,
        isAcceptingOrders: Boolean = true,
        assetId: String = ASSET,
    ) = PolymarketMarket(
        id = "market", conditionId = "condition", eventId = "event", title = "Match", slug = "market",
        description = "", groupItemTitle = null, iconUrl = null, imageUrl = null, status = status,
        isNegRisk = false, isAcceptingOrders = isAcceptingOrders, startDate = null, endDate = null,
        startDateIso = null, endDateIso = null, volume = null, volume24h = null, liquidity = null, orderIndex = 0,
        outcomes = listOf(PolymarketOutcome(assetId = assetId, title = "Home", probability = null, legacyAssetId = null)),
        version = PolymarketMarketVersion.V2,
    )

    data class Model(val shares: PolymarketHeldShares, val market: PolymarketMarket, val expected: Boolean)

    private companion object {
        const val ASSET = "asset"
    }
}