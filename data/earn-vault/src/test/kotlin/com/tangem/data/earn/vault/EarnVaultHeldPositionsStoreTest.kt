package com.tangem.data.earn.vault

import androidx.datastore.core.DataStore
import com.google.common.truth.Truth.assertThat
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createMarketDto
import com.tangem.data.earn.vault.converter.EarnVaultTestFactory.createPositionEntry
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.test.core.datastore.MockStateDataStore
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

internal class EarnVaultHeldPositionsStoreTest {

    private val dataStore = MockStateDataStore<HeldPositionsByWallet>(emptyMap())
    private val store = EarnVaultHeldPositionsStore(dataStore)

    @Test
    fun `GIVEN held positions of two wallets WHEN clear one THEN only the other stays`() = runTest {
        // Arrange
        store.store(WALLET, KEY, held())
        store.store(OTHER_WALLET, KEY, held())

        // Act
        store.clear(listOf(WALLET))

        // Assert
        assertThat(dataStore.data.first()).isEqualTo(mapOf(OTHER_WALLET.stringValue to mapOf(STORE_KEY to held())))
    }

    @Test
    fun `GIVEN held entry WHEN no positions stored THEN the wallet entry is dropped`() = runTest {
        // Arrange
        store.store(WALLET, KEY, held())

        // Act
        store.store(WALLET, KEY, EarnVaultHeldPositionsDto(positions = emptyList(), markets = emptyList()))

        // Assert
        assertThat(dataStore.data.first()).isEmpty()
    }

    @Test
    fun `GIVEN one market held at two addresses WHEN marketsFlow THEN it is listed once`() = runTest {
        // Arrange
        store.store(WALLET, KEY, held())
        store.store(WALLET, PositionsKey(networkId = "ethereum", address = "0x02"), held())

        // Act
        val actual = store.marketsFlow(WALLET).first()

        // Assert
        assertThat(actual).containsExactly(createMarketDto())
    }

    @Test
    fun `GIVEN unreadable file WHEN marketsFlow THEN empty`() = runTest {
        // Arrange
        val failing: DataStore<HeldPositionsByWallet> = mockk {
            every { data } returns flow { throw IllegalStateException("corrupted") }
        }

        // Act
        val actual = EarnVaultHeldPositionsStore(failing).marketsFlow(WALLET).first()

        // Assert
        assertThat(actual).isEmpty()
    }

    private fun held() = EarnVaultHeldPositionsDto(
        positions = listOf(createPositionEntry().position),
        markets = listOf(createMarketDto()),
    )

    private companion object {
        val WALLET = UserWalletId("011")
        val OTHER_WALLET = UserWalletId("022")
        val KEY = PositionsKey(networkId = "ethereum", address = "0x01")
        const val STORE_KEY = "ethereum:0x01"
    }
}