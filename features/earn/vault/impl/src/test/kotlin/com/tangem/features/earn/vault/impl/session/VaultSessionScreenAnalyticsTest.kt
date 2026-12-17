package com.tangem.features.earn.vault.impl.session

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.StatusSource
import com.tangem.features.earn.api.overview.EarnProductRate
import com.tangem.features.earn.api.overview.EarnRateType
import com.tangem.features.earn.product.api.analytics.EarnScreenAnalytics
import com.tangem.features.earn.product.api.session.Withdraw
import com.tangem.features.earn.vault.impl.supplier.VaultPositionState
import com.tangem.features.earn.vault.impl.supplier.VaultSnapshot
import com.tangem.features.earn.vault.impl.supplier.VaultTestFactory
import io.mockk.every
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class VaultSessionScreenAnalyticsTest : VaultSessionTestBase() {

    @Test
    fun `GIVEN market with APY and a position WHEN screen analytics requested THEN rate before fee, performance fee and whole position`() =
        runTest {
            // Arrange
            val market = state.market.copy(currentApy = BigDecimal("0.0425"), performanceFee = BigDecimal("0.15"))
            val position = VaultTestFactory.createPosition(
                balance = BigDecimal("1"),
                pendingWithdraw = BigDecimal("0.5"),
            )
            val loaded = state.copy(market = market, position = VaultPositionState.Loaded(position))
            every { vaultSupplier(userWallet.walletId) } returns flowOf(snapshotOf(loaded))

            // Act
            val actual = createSession().screenAnalytics(Withdraw())

            // Assert
            val expected = EarnScreenAnalytics(
                rate = EarnProductRate(fraction = BigDecimal("0.05"), type = EarnRateType.APY),
                performanceFee = BigDecimal("0.15"),
                position = BigDecimal("1.5"),
            )
            assertThat(actual).isEqualTo(expected)
        }

    @Test
    fun `GIVEN market without APY and no position WHEN screen analytics requested THEN only the performance fee`() =
        runTest {
            // Arrange
            val market = state.market.copy(currentApy = null, performanceFee = BigDecimal("0.15"))
            val empty = state.copy(market = market, position = VaultPositionState.None)
            every { vaultSupplier(userWallet.walletId) } returns flowOf(snapshotOf(empty))

            // Act
            val actual = createSession().screenAnalytics(deposit)

            // Assert
            assertThat(actual).isEqualTo(EarnScreenAnalytics(performanceFee = BigDecimal("0.15")))
        }

    @Test
    fun `GIVEN an emptied position WHEN screen analytics requested THEN no position`() = runTest {
        // Arrange
        val position = VaultTestFactory.createPosition(balance = BigDecimal.ZERO, pendingWithdraw = BigDecimal.ZERO)
        val emptied = state.copy(position = VaultPositionState.Loaded(position))
        every { vaultSupplier(userWallet.walletId) } returns flowOf(snapshotOf(emptied))

        // Act
        val actual = createSession().screenAnalytics(Withdraw())

        // Assert
        assertThat(actual.position).isNull()
    }

    @Test
    fun `GIVEN market missing WHEN screen analytics requested THEN empty analytics`() = runTest {
        // Arrange
        every { vaultSupplier(userWallet.walletId) } returns flowOf(VaultSnapshot(emptyMap(), StatusSource.ACTUAL))

        // Act
        val actual = createSession().screenAnalytics(deposit)

        // Assert
        assertThat(actual).isEqualTo(EarnScreenAnalytics())
    }
}