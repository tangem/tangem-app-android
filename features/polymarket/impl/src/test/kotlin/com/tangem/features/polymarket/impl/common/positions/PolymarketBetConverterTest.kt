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
import com.tangem.features.polymarket.impl.common.positions.PolymarketBetConverter.canCashOut
import com.tangem.features.polymarket.impl.createPolymarketMarket
import com.tangem.features.polymarket.impl.createPolymarketOutcome
import com.tangem.utils.StringsSigns.DASH_SIGN
import org.junit.jupiter.api.Test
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
    fun `GIVEN a held outcome with no price at all WHEN converted THEN its value is a dash`() {
        // Arrange
        val held = PolymarketHeldOutcomes(positions = mapOf(ASSET to position(size = "10", avgPrice = "0.40", curPrice = "0")))

        // Act
        val bet = convert(held)

        // Assert
        assertThat(bet?.value).isEqualTo(PolymarketBetUM.Value.Status(stringReference(DASH_SIGN)))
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

    @Test
    fun `GIVEN a closed market or an outcome it does not trade WHEN checked THEN it cannot be cashed out`() {
        // Arrange
        val position = position(size = "10", avgPrice = "0.40")

        // Act
        val cases = listOf(
            position.canCashOut(market),
            position.canCashOut(market.copy(isAcceptingOrders = false)),
            position.canCashOut(market.copy(status = PolymarketStatus.CLOSED)),
            position.canCashOut(market.copy(outcomes = listOf(createPolymarketOutcome(assetId = "legacy")))),
        )

        // Assert
        assertThat(cases).containsExactly(true, false, false, false).inOrder()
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