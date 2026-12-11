package com.tangem.features.earn.vault.impl.session

import com.google.common.truth.Truth.assertThat
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.core.ui.extensions.stringReference
import com.tangem.core.ui.extensions.wrappedList
import com.tangem.features.earn.product.api.product.EarnRow
import com.tangem.features.earn.product.api.product.EarnValue
import com.tangem.features.earn.vault.impl.supplier.VaultTestFactory
import com.tangem.test.mock.earn.MockEarnVault
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class VaultDepositRowsTest {

    @Test
    fun `GIVEN published rate and fees WHEN deposit rows THEN rate, both fees and projection`() {
        // Arrange
        val market = MockEarnVault.createMarket(
            currentApy = BigDecimal("0.085"),
            projectionApy = BigDecimal("0.05"),
            performanceFee = BigDecimal("0.15"),
            managementFee = BigDecimal("0.02"),
        )
        val state = VaultTestFactory.createMarketState(market = market).copy(fiatRate = BigDecimal("1000"))

        // Act
        val actual = vaultDepositRows(state, amount = BigDecimal.ONE)

        // Assert
        assertThat(actual).containsExactly(
            EarnRow(label = APY_LABEL, value = EarnValue.Text(stringReference("10%"))),
            EarnRow(label = PERFORMANCE_FEE_LABEL, value = EarnValue.Text(stringReference("15%"))),
            EarnRow(
                label = MANAGEMENT_FEE_LABEL,
                value = EarnValue.Text(resourceReference(R.string.earn_vault_management_fee_value, wrappedList("2%"))),
            ),
            EarnRow(label = EARNINGS_LABEL, value = EarnValue.YearlyFiatEarnings(BigDecimal("50.00"))),
        ).inOrder()
    }

    @Test
    fun `GIVEN rate not published WHEN deposit rows THEN performance fee shown and rate and projection N A`() {
        // Arrange
        val market = MockEarnVault.createMarket(
            currentApy = null,
            projectionApy = null,
            performanceFee = BigDecimal("0.15"),
        )
        val state = VaultTestFactory.createMarketState(market = market)

        // Act
        val actual = vaultDepositRows(state, amount = BigDecimal.ONE)

        // Assert
        assertThat(actual).containsExactly(
            EarnRow(label = APY_LABEL, value = NOT_AVAILABLE),
            EarnRow(label = PERFORMANCE_FEE_LABEL, value = EarnValue.Text(stringReference("15%"))),
            EarnRow(label = EARNINGS_LABEL, value = NOT_AVAILABLE),
        ).inOrder()
    }

    @Test
    fun `GIVEN no fiat rate WHEN deposit rows THEN no projection row`() {
        // Arrange
        val market = MockEarnVault.createMarket(currentApy = BigDecimal("0.05"), performanceFee = BigDecimal.ZERO)
        val state = VaultTestFactory.createMarketState(market = market).copy(fiatRate = null)

        // Act
        val actual = vaultDepositRows(state, amount = BigDecimal.ONE)

        // Assert
        assertThat(actual).containsExactly(
            EarnRow(label = APY_LABEL, value = EarnValue.Text(stringReference("5%"))),
            EarnRow(label = PERFORMANCE_FEE_LABEL, value = EarnValue.Text(stringReference("0%"))),
        ).inOrder()
    }

    private companion object {
        val APY_LABEL = resourceReference(R.string.yield_module_earn_sheet_current_apy_title)
        val PERFORMANCE_FEE_LABEL = resourceReference(R.string.earn_product_details_performance_fee)
        val MANAGEMENT_FEE_LABEL = resourceReference(R.string.earn_product_details_management_fee)
        val EARNINGS_LABEL = resourceReference(R.string.lending_projected_earnings)
        val NOT_AVAILABLE = EarnValue.Text(resourceReference(R.string.earn_apy_not_available))
    }
}