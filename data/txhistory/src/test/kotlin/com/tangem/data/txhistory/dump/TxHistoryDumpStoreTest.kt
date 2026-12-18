package com.tangem.data.txhistory.dump

import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import com.tangem.blockchain.common.Blockchain
import com.tangem.core.remote.json.NetworkJsonFactory
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.models.DumpedAddress
import com.tangem.domain.txhistory.models.DumpedNetwork
import com.tangem.domain.txhistory.models.TxHistoryDump
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.datastore.MockStateDataStore
import com.tangem.test.core.datastore.createAppPreferencesStore
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest

internal class TxHistoryDumpStoreTest {

    private val prefs = createAppPreferencesStore(
        dispatchers = TestingCoroutineDispatcherProvider(),
        preferencesDataStore = MockStateDataStore(default = emptyPreferences()),
    )
    private val store = TxHistoryDumpStore(appPreferencesStore = prefs, json = NetworkJsonFactory.create())

    private val ethereum = DumpFixtures.coin(Blockchain.Ethereum, Network.DerivationPath.Card(CARD_PATH))
    private val dump = dump(
        network(
            coin = ethereum,
            tokens = listOf(
                DumpFixtures.token(ethereum.network, USDT, symbol = "USDT", decimals = 6, id = "tether"),
                DumpFixtures.token(ethereum.network, CUSTOM_TOKEN, symbol = "CST", decimals = 18),
            ),
        ),
    )

    @Test
    fun `GIVEN nothing stored WHEN get THEN null`() = runTest {
        // Act
        val actual = store.get(WALLET_A)

        // Assert
        assertThat(actual).isNull()
    }

    @Test
    fun `GIVEN a stored dump WHEN get THEN it is read back whole`() = runTest {
        // Arrange
        store.store(WALLET_A, dump)

        // Act
        val actual = store.get(WALLET_A)

        // Assert
        assertThat(actual).isEqualTo(dump)
    }

    @Test
    fun `GIVEN a stored dump WHEN a new one is stored THEN it replaces the old one as a whole`() = runTest {
        // Arrange
        val replacement = dump().copy(createdAtMillis = 2L)
        store.store(WALLET_A, dump)

        // Act
        store.store(WALLET_A, replacement)

        // Assert
        assertThat(store.get(WALLET_A)).isEqualTo(replacement)
    }

    @Test
    fun `GIVEN dumps of two wallets WHEN one is removed THEN the other stays`() = runTest {
        // Arrange
        store.store(WALLET_A, dump)
        store.store(WALLET_B, dump)

        // Act
        store.remove(WALLET_A)

        // Assert
        assertThat(store.get(WALLET_A)).isNull()
        assertThat(store.get(WALLET_B)).isEqualTo(dump)
    }

    @Test
    fun `GIVEN a stored value that is not a dump WHEN get THEN null`() = runTest {
        // Arrange
        prefs.editData { it[stringPreferencesKey("tx_history_dump_${WALLET_A.stringValue}")] = "{not a dump" }

        // Act
        val actual = store.get(WALLET_A)

        // Assert
        assertThat(actual).isNull()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class StoreAndGet {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN a network on a derivation path WHEN stored and read THEN the network is the same`(
            path: Network.DerivationPath,
        ) = runTest {
            // Arrange
            val expected = dump(network(coin = DumpFixtures.coin(Blockchain.Ethereum, path)))
            store.store(WALLET_A, expected)

            // Act
            val actual = store.get(WALLET_A)

            // Assert
            assertThat(actual).isEqualTo(expected)
        }

        private fun provideTestModels() = listOf(
            Network.DerivationPath.Card(CARD_PATH),
            Network.DerivationPath.Custom(CUSTOM_PATH),
            Network.DerivationPath.Joint(JOINT_PATH),
            Network.DerivationPath.None,
        )
    }

    private fun network(coin: CryptoCurrency.Coin, tokens: List<CryptoCurrency.Token> = emptyList()) = DumpedNetwork(
        network = coin.network,
        addresses = listOf(DumpFixtures.dumpedAddress(coin, tokens)),
    )

    private fun dump(vararg networks: DumpedNetwork) = TxHistoryDump(
        userWalletId = DumpFixtures.userWallet.walletId,
        createdAtMillis = 1L,
        networks = networks.toList(),
    )

    private companion object {
        val WALLET_A = UserWalletId("011")
        val WALLET_B = UserWalletId("022")

        const val USDT = "0xdac17f958d2ee523a2206206994597c13d831ec7"
        const val CUSTOM_TOKEN = "0xa0b86991c6218b36c1d19d4a2e9eb0ce3606eb48"
        const val CARD_PATH = "m/44'/60'/0'/0/0"
        const val CUSTOM_PATH = "m/44'/60'/7'/0/0"
        const val JOINT_PATH = "m/44'/60'/888888'/0/1"
    }
}