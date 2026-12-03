package com.tangem.data.earn.vault

import com.google.common.truth.Truth.assertThat
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.test.core.datastore.MockStateDataStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class DefaultEarnVaultUnwrapDismissStoreTest {

    @Test
    fun `GIVEN nothing dismissed WHEN dismissedOwed THEN null`() = runTest {
        // Arrange
        val store = DefaultEarnVaultUnwrapDismissStore(MockStateDataStore(emptyMap()))

        // Act
        val actual = store.dismissedOwed(WALLET, KEY).first()

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN amount dismissed WHEN dismissedOwed THEN that amount`() = runTest {
        // Arrange
        val store = DefaultEarnVaultUnwrapDismissStore(MockStateDataStore(emptyMap()))

        // Act
        store.dismiss(WALLET, KEY, BigDecimal("0.005"))

        // Assert
        assertThat(store.dismissedOwed(WALLET, KEY).first()).isEqualTo(BigDecimal("0.005"))
    }

    @Test
    fun `GIVEN dismissed amount WHEN forget THEN null and the wallet entry is dropped`() = runTest {
        // Arrange
        val dataStore = MockStateDataStore(mapOf(WALLET.stringValue to mapOf(KEY to "0.005")))
        val store = DefaultEarnVaultUnwrapDismissStore(dataStore)

        // Act
        store.forget(WALLET, KEY)

        // Assert
        assertThat(store.dismissedOwed(WALLET, KEY).first()).isNull()
        assertThat(dataStore.data.first()).isEmpty()
    }

    @Test
    fun `GIVEN same key in two wallets WHEN one is dismissed THEN the other stays untouched`() = runTest {
        // Arrange
        val dataStore = MockStateDataStore(mapOf(OTHER_WALLET.stringValue to mapOf(KEY to "0.1")))
        val store = DefaultEarnVaultUnwrapDismissStore(dataStore)

        // Act
        store.dismiss(WALLET, KEY, BigDecimal("0.005"))

        // Assert
        assertThat(dataStore.data.first()).isEqualTo(
            mapOf(OTHER_WALLET.stringValue to mapOf(KEY to "0.1"), WALLET.stringValue to mapOf(KEY to "0.005")),
        )
    }

    @Test
    fun `GIVEN dismissals of two wallets WHEN clear one THEN only its dismissals are removed`() = runTest {
        // Arrange
        val dataStore = MockStateDataStore(
            mapOf(WALLET.stringValue to mapOf(KEY to "0.005"), OTHER_WALLET.stringValue to mapOf(KEY to "0.1")),
        )
        val store = DefaultEarnVaultUnwrapDismissStore(dataStore)

        // Act
        store.clear(listOf(WALLET))

        // Assert
        assertThat(dataStore.data.first()).isEqualTo(mapOf(OTHER_WALLET.stringValue to mapOf(KEY to "0.1")))
    }

    @Test
    fun `GIVEN unparsable stored value WHEN dismissedOwed THEN null`() = runTest {
        // Arrange
        val store = DefaultEarnVaultUnwrapDismissStore(MockStateDataStore(mapOf(WALLET.stringValue to mapOf(KEY to "abc"))))

        // Act
        val actual = store.dismissedOwed(WALLET, KEY).first()

        // Assert
        assertThat(actual).isNull()
    }

    private companion object {
        val WALLET = UserWalletId("0123")
        val OTHER_WALLET = UserWalletId("4567")
        const val KEY = "ethereum:0xowner:0xweth"
    }
}