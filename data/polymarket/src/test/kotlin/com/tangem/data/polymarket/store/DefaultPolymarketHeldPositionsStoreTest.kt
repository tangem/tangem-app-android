package com.tangem.data.polymarket.store

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.model.PolymarketHeldPositions
import com.tangem.domain.polymarket.model.PolymarketPositionId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class DefaultPolymarketHeldPositionsStoreTest {

    private val store = DefaultPolymarketHeldPositionsStore()

    @Test
    fun `GIVEN two wallets WHEN one is updated THEN only its positions change`() = runTest {
        // Act
        store.update(WALLET_A) { it.copy(pendingIds = setOf(ID)) }

        // Assert
        assertThat(store.observe(WALLET_A).first()).isEqualTo(PolymarketHeldPositions(pendingIds = setOf(ID)))
        assertThat(store.get(WALLET_B)).isEqualTo(PolymarketHeldPositions())
    }

    @Test
    fun `GIVEN updated positions WHEN cleared THEN the wallet holds nothing`() {
        // Arrange
        store.update(WALLET_A) { it.copy(pendingIds = setOf(ID)) }

        // Act
        store.clear(WALLET_A)

        // Assert
        assertThat(store.get(WALLET_A)).isEqualTo(PolymarketHeldPositions())
    }

    @Test
    fun `GIVEN a cleared wallet WHEN its existing record is updated THEN no record is created`() {
        // Arrange
        store.update(WALLET_A) { it.copy(pendingIds = setOf(ID)) }
        store.clear(WALLET_A)

        // Act
        store.updateExisting(WALLET_A) { it.copy(pendingIds = setOf(ID)) }

        // Assert
        assertThat(store.get(WALLET_A)).isEqualTo(PolymarketHeldPositions())
    }

    @Test
    fun `GIVEN a stored record WHEN it is updated as existing THEN the change is kept`() {
        // Arrange
        store.update(WALLET_A) { it.copy(pendingIds = setOf(ID)) }

        // Act
        store.updateExisting(WALLET_A) { it.copy(staleSizes = mapOf(ID to setOf(BigDecimal.ONE))) }

        // Assert
        assertThat(store.get(WALLET_A)).isEqualTo(
            PolymarketHeldPositions(pendingIds = setOf(ID), staleSizes = mapOf(ID to setOf(BigDecimal.ONE))),
        )
    }

    private companion object {
        val WALLET_A = UserWalletId("a".repeat(64))
        val WALLET_B = UserWalletId("b".repeat(64))
        val ID = PolymarketPositionId(conditionId = "condition", assetId = "asset")
    }
}