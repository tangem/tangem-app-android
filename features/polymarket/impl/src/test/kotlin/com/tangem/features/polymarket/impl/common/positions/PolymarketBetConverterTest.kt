package com.tangem.features.polymarket.impl.common.positions

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.ds2.util.TangemPriceChange
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.domain.polymarket.model.PolymarketHeldShares
import com.tangem.domain.polymarket.model.PolymarketPositionId
import com.tangem.domain.polymarket.model.PolymarketStatus
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.formatPolymarketMoney
import com.tangem.features.polymarket.impl.createPolymarketMarket
import com.tangem.features.polymarket.impl.createPolymarketOutcome
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal

internal class PolymarketBetConverterTest {

    private val market = createPolymarketMarket(
        id = "market",
        isAcceptingOrders = true,
        outcomes = listOf(createPolymarketOutcome(assetId = ASSET)),
    )

    @Test
    fun `GIVEN nothing held WHEN converted THEN there is no bet`() {
        // Act
        val bet = convert(PolymarketHeldOutcomes())

        // Assert
        assertThat(bet).isNull()
    }

    @Test
    fun `GIVEN a held outcome with a live bid WHEN converted THEN the bet is valued and cashed out at the bid`() {
        // Arrange
        val held = PolymarketHeldOutcomes(
            positions = mapOf(ASSET to position(size = "10", avgPrice = "0.40")),
            bestBids = mapOf(ASSET to BigDecimal("0.50")),
        )

        // Act
        val bet = convert(held)

        // Assert
        assertThat(bet).isEqualTo(
            bet(
                shares = resourceReference(R.string.prediction_match_card_shares, wrappedList("10")),
                value = PolymarketBetUM.Value.Change(
                    TangemPriceChange.State(
                        stringReference("${money("5")} (+25.00%)"),
                        TangemPriceChange.Direction.Up,
                    ),
                ),
                cashOut = resourceReference(R.string.prediction_crypto_cash_out_amount, wrappedList(money("5"))),
                isCashOutEnabled = true,
            ),
        )
    }

    @Test
    fun `GIVEN a held outcome without a bid WHEN converted THEN the bet is valued at the current price`() {
        // Arrange
        val held = PolymarketHeldOutcomes(positions = mapOf(ASSET to position(size = "10", avgPrice = "0.40", curPrice = "0.30")))

        // Act
        val bet = convert(held)

        // Assert
        assertThat(bet?.value).isEqualTo(
            PolymarketBetUM.Value.Change(
                TangemPriceChange.State(stringReference("${money("3")} (-25.00%)"), TangemPriceChange.Direction.Down),
            ),
        )
        assertThat(bet?.cashOut).isEqualTo(resourceReference(R.string.prediction_cash_out))
    }

    @Test
    fun `GIVEN a held outcome priced at zero WHEN converted THEN it is valued as a full loss`() {
        // Arrange
        val held = PolymarketHeldOutcomes(
            positions = mapOf(ASSET to position(size = "10", avgPrice = "0.40", curPrice = "0")),
        )

        // Act
        val bet = convert(held)

        // Assert
        assertThat(bet?.value).isEqualTo(
            PolymarketBetUM.Value.Change(
                TangemPriceChange.State(stringReference("${money("0")} (-100.00%)"), TangemPriceChange.Direction.Down),
            ),
        )
    }

    @Test
    fun `GIVEN an order not shown by the position yet WHEN converted THEN the bet is confirming and cannot be cashed out`() {
        // Arrange
        val held = PolymarketHeldOutcomes(confirming = setOf(ASSET))

        // Act
        val bet = convert(held)

        // Assert
        assertThat(bet).isEqualTo(
            bet(
                shares = null,
                value = PolymarketBetUM.Value.Status(resourceReference(R.string.prediction_crypto_confirming_order)),
                cashOut = resourceReference(R.string.prediction_cash_out),
                isCashOutEnabled = false,
            ),
        )
    }

    @ParameterizedTest
    @ValueSource(booleans = [true, false])
    fun `GIVEN a held outcome of a closed market WHEN converted THEN cash out follows whether orders are accepted`(
        isAcceptingOrders: Boolean,
    ) {
        // Arrange
        val held = PolymarketHeldOutcomes(
            positions = mapOf(ASSET to position(size = "10", avgPrice = "0.40")),
        )

        // Act
        val bet = PolymarketBetConverter.convert(
            market = market.copy(status = PolymarketStatus.CLOSED, isAcceptingOrders = isAcceptingOrders),
            assetId = ASSET,
            outcome = stringReference("Home"),
            accent = PolymarketOutcomeAccent.Info,
            held = held,
        )

        // Assert
        assertThat(bet?.isCashOutEnabled).isEqualTo(isAcceptingOrders)
    }

    private fun convert(held: PolymarketHeldOutcomes) = PolymarketBetConverter.convert(
        market = market,
        assetId = ASSET,
        outcome = stringReference("Home"),
        accent = PolymarketOutcomeAccent.Info,
        held = held,
    )

    private fun bet(
        shares: TextReference?,
        value: PolymarketBetUM.Value,
        cashOut: TextReference,
        isCashOutEnabled: Boolean,
    ) = PolymarketBetUM(
        marketId = "market",
        assetId = ASSET,
        outcome = stringReference("Home"),
        accent = PolymarketOutcomeAccent.Info,
        shares = shares,
        value = value,
        cashOut = cashOut,
        isCashOutEnabled = isCashOutEnabled,
    )

    private fun money(value: String) = BigDecimal(value).formatPolymarketMoney()

    private fun position(size: String, avgPrice: String, curPrice: String = "0.45") = PolymarketHeldShares(
        id = PolymarketPositionId(conditionId = "condition", assetId = ASSET),
        size = BigDecimal(size),
        avgPrice = BigDecimal(avgPrice),
        curPrice = BigDecimal(curPrice),
    )

    private companion object {
        const val ASSET = "home"
    }
}