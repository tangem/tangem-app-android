package com.tangem.features.polymarket.impl.soccer.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.ui.extensions.stringReference
import com.tangem.features.polymarket.impl.common.PolymarketOutcomeAccent
import com.tangem.features.polymarket.impl.common.positions.PolymarketBetUM
import org.junit.jupiter.api.Test

internal class PolymarketSoccerMyBetsSheetTest {

    private val bet = PolymarketBetUM(
        marketId = "market",
        assetId = "asset",
        outcome = stringReference("Yes"),
        accent = PolymarketOutcomeAccent.Info,
        shares = null,
        value = PolymarketBetUM.Value.Status(stringReference("Confirming")),
        cashOut = stringReference("Cash Out"),
        isCashOutEnabled = true,
    )

    @Test
    fun `GIVEN a closed sheet WHEN cashed out THEN nothing is pending`() {
        // Arrange
        val sheet = PolymarketSoccerMyBetsSheet()

        // Act
        val isClosedForCashOut = sheet.closeForCashOut(bet)

        // Assert
        assertThat(isClosedForCashOut).isFalse()
        assertThat(sheet.takePendingCashOut()).isNull()
    }

    @Test
    fun `GIVEN an open sheet WHEN cashed out THEN it closes and hands the bet out once`() {
        // Arrange
        val sheet = PolymarketSoccerMyBetsSheet().apply { open() }

        // Act
        val isClosedForCashOut = sheet.closeForCashOut(bet)

        // Assert
        assertThat(isClosedForCashOut).isTrue()
        assertThat(sheet.isShown).isFalse()
        assertThat(sheet.takePendingCashOut()).isEqualTo(bet)
        assertThat(sheet.takePendingCashOut()).isNull()
    }

    @Test
    fun `GIVEN a pending cash out WHEN the sheet reopens THEN the cash out is dropped`() {
        // Arrange
        val sheet = PolymarketSoccerMyBetsSheet().apply {
            open()
            closeForCashOut(bet)
        }

        // Act
        sheet.open()

        // Assert
        assertThat(sheet.isShown).isTrue()
        assertThat(sheet.takePendingCashOut()).isNull()
    }
}