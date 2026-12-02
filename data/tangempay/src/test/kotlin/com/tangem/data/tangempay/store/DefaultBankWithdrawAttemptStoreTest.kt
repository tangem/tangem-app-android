package com.tangem.data.tangempay.store

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import com.tangem.core.remote.json.NetworkJsonFactory
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.model.bankofframp.BankRail
import com.tangem.domain.tangempay.model.bankofframp.BankWithdrawAttempt
import com.tangem.spend.datasource.preferences.SpendPreferencesKeys
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.datastore.MockStateDataStore
import com.tangem.test.core.datastore.createAppPreferencesStore
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.io.IOException
import java.math.BigDecimal
import java.math.BigInteger

internal class DefaultBankWithdrawAttemptStoreTest {

    private val spendPreferencesKeys = SpendPreferencesKeys()
    private val preferencesDataStore = MockStateDataStore(default = emptyPreferences())
    private val store = createStore(preferencesDataStore)

    @Test
    fun `GIVEN empty store WHEN getAll THEN empty list`() = runTest {
        // Act
        val actual = store.getAll(WALLET_A)

        // Assert
        assertThat(actual).isEmpty()
    }

    @Test
    fun `GIVEN saved attempts WHEN read by a new store over the same data THEN every field is restored`() = runTest {
        // Arrange
        val accepted = attempt(id = "attempt-2", txHash = "0xhash").copy(
            rail = BankRail.SPEI,
            isRecipientSaved = false,
            competingTxHashes = listOf("0xfirst", "0xsecond"),
            isOutcomeReported = false,
        )
        store.save(WALLET_A, attempt())
        store.save(WALLET_A, accepted)

        // Act
        val actual = createStore(preferencesDataStore).getAll(WALLET_A)

        // Assert
        assertThat(actual).containsExactly(attempt(), accepted).inOrder()
    }

    @Test
    fun `GIVEN saved attempt WHEN saved again with the same id THEN replaced`() = runTest {
        // Arrange
        val resigned = attempt().copy(eip712Hash = "0xbbbb", amount = BigDecimal("20.00"))
        store.save(WALLET_A, attempt())

        // Act
        store.save(WALLET_A, resigned)

        // Assert
        assertThat(store.getAll(WALLET_A)).containsExactly(resigned)
    }

    @Test
    fun `GIVEN saved attempts WHEN remove some THEN only the others stay`() = runTest {
        // Arrange
        val kept = attempt(id = "attempt-3")
        store.save(WALLET_A, attempt())
        store.save(WALLET_A, attempt(id = "attempt-2"))
        store.save(WALLET_A, kept)

        // Act
        store.remove(WALLET_A, setOf("attempt-1", "attempt-2"))

        // Assert
        assertThat(store.getAll(WALLET_A)).containsExactly(kept)
    }

    @Test
    fun `GIVEN attempts of two wallets WHEN clear one wallet THEN the other wallet keeps its attempts`() = runTest {
        // Arrange
        store.save(WALLET_A, attempt())
        store.save(WALLET_B, attempt())

        // Act
        store.clear(WALLET_A)

        // Assert
        assertThat(store.getAll(WALLET_A)).isEmpty()
        assertThat(store.getAll(WALLET_B)).containsExactly(attempt())
    }

    @Test
    fun `GIVEN attempts written by a released build WHEN getAll THEN read from the same key and fields`() = runTest {
        // Arrange
        preferencesDataStore.updateData { preferences ->
            preferences.toMutablePreferences().apply { this[ATTEMPTS_KEY] = STORED_JSON }
        }

        // Act
        val actual = store.getAll(WALLET_A)

        // Assert
        assertThat(actual).containsExactly(
            attempt().copy(isRecipientSaved = false, competingTxHashes = listOf("0xcompeting", "0xother")),
            attempt(id = "attempt-2", txHash = "0xhash").copy(signedAtMillis = 0L, isOutcomeReported = false),
        ).inOrder()
    }

    @Test
    fun `GIVEN attempt stored with a rail this build does not know WHEN getAll THEN read without the rail`() = runTest {
        // Arrange
        preferencesDataStore.updateData { preferences ->
            preferences.toMutablePreferences().apply {
                this[ATTEMPTS_KEY] = STORED_JSON.replaceFirst("\"WIRE\"", "\"PIX\"")
            }
        }

        // Act
        val actual = store.getAll(WALLET_A)

        // Assert
        assertThat(actual).containsExactly(
            attempt().copy(rail = null, isRecipientSaved = false, competingTxHashes = listOf("0xcompeting", "0xother")),
            attempt(id = "attempt-2", txHash = "0xhash").copy(signedAtMillis = 0L, isOutcomeReported = false),
        ).inOrder()
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class UnreadableValue {

        @ParameterizedTest
        @ProvideTestModels
        fun `GIVEN stored value that cannot be read WHEN getAll THEN failure instead of an empty list`(
            model: UnreadableModel,
        ) = runTest {
            // Arrange
            val unreadableStore = createStore(dataStoreHolding(model.stored))

            // Act
            val error = runCatching { unreadableStore.getAll(WALLET_A) }.exceptionOrNull()

            // Assert
            assertThat(error).isInstanceOf(IllegalArgumentException::class.java)
        }

        @ParameterizedTest
        @MethodSource("provideUndecodableModels")
        fun `GIVEN stored value that cannot be read WHEN save THEN failure and the stored value is kept`(
            model: UnreadableModel,
        ) = runTest {
            // Arrange
            val dataStore = dataStoreHolding(model.stored)
            val unreadableStore = createStore(dataStore)

            // Act
            val error = runCatching { unreadableStore.save(WALLET_A, attempt(id = "attempt-3")) }.exceptionOrNull()

            // Assert
            assertThat(error).isInstanceOf(IllegalArgumentException::class.java)
            assertThat(dataStore.data.first()[ATTEMPTS_KEY]).isEqualTo(model.stored)
        }

        private suspend fun dataStoreHolding(stored: String): MockStateDataStore<Preferences> {
            val dataStore = MockStateDataStore(default = emptyPreferences())
            dataStore.updateData { preferences ->
                preferences.toMutablePreferences().apply { this[ATTEMPTS_KEY] = stored }
            }
            return dataStore
        }

        private fun provideTestModels() = provideUndecodableModels()

        private fun provideUndecodableModels() = listOf(
            UnreadableModel(name = "not a list", stored = """{"x":1}"""),
            UnreadableModel(name = "missing nonce", stored = STORED_JSON.replaceFirst("\"executor_nonce\"", "\"n\"")),
        )
    }

    internal data class UnreadableModel(val name: String, val stored: String) {
        override fun toString(): String = name
    }

    @Nested
    inner class FailingDataStore {

        private val failingDataStore: DataStore<Preferences> = mockk {
            every { data } returns flow { throw IOException() }
            coEvery { updateData(any()) } throws IOException()
        }
        private val failingStore = createStore(failingDataStore)

        @Test
        fun `GIVEN failing data store WHEN save THEN the failure reaches the caller`() = runTest {
            // Act
            val error = runCatching { failingStore.save(WALLET_A, attempt()) }.exceptionOrNull()

            // Assert
            assertThat(error).isInstanceOf(IOException::class.java)
        }

        @Test
        fun `GIVEN failing data store WHEN getAll THEN the failure reaches the caller`() = runTest {
            // Act
            val error = runCatching { failingStore.getAll(WALLET_A) }.exceptionOrNull()

            // Assert
            assertThat(error).isInstanceOf(IOException::class.java)
        }
    }

    private fun createStore(preferencesDataStore: DataStore<Preferences>) = DefaultBankWithdrawAttemptStore(
        prefs = createAppPreferencesStore(
            dispatchers = TestingCoroutineDispatcherProvider(),
            preferencesDataStore = preferencesDataStore,
        ),
        spendPreferencesKeys = spendPreferencesKeys,
        json = NetworkJsonFactory.create(),
    )

    private fun attempt(id: String = "attempt-1", txHash: String? = null) = BankWithdrawAttempt(
        id = id,
        productInstanceId = "pi-1",
        idempotencyKey = "key-1",
        rail = BankRail.WIRE,
        bankAccountId = "acc-1",
        isRecipientSaved = true,
        depositAddress = "0x000000000000000000000000000000000000000a",
        amount = BigDecimal("500.00"),
        fee = BigDecimal("1.50"),
        accountAddress = "0x0000000000000000000000000000000000000001",
        executorNonce = BigInteger("123456789012345678901234567890"),
        eip712Hash = "0xaaaa",
        signedAtMillis = 1_764_500_000_000L,
        txHash = txHash,
    )

    private companion object {
        val WALLET_A = UserWalletId("011")
        val WALLET_B = UserWalletId("022")
        const val STORED_JSON = """[{"id":"attempt-1","product_instance_id":"pi-1","idempotency_key":"key-1",""" +
            """"rail":"WIRE","bank_account_id":"acc-1","is_recipient_saved":false,""" +
            """"deposit_address":"0x000000000000000000000000000000000000000a","amount":"500.00","fee":"1.50",""" +
            """"account_address":"0x0000000000000000000000000000000000000001",""" +
            """"executor_nonce":"123456789012345678901234567890","eip712_hash":"0xaaaa",""" +
            """"signed_at_millis":1764500000000,"competing_tx_hashes":["0xcompeting","0xother"]},""" +
            """{"id":"attempt-2","product_instance_id":"pi-1","idempotency_key":"key-1",""" +
            """"rail":"WIRE","bank_account_id":"acc-1","is_recipient_saved":true,""" +
            """"deposit_address":"0x000000000000000000000000000000000000000a","amount":"500.00","fee":"1.50",""" +
            """"account_address":"0x0000000000000000000000000000000000000001",""" +
            """"executor_nonce":"123456789012345678901234567890","eip712_hash":"0xaaaa","tx_hash":"0xhash",""" +
            """"is_outcome_reported":false,""" +
            """"added_by_a_newer_build":true}]"""
        val ATTEMPTS_KEY = stringPreferencesKey("money_account_withdraw_attempts_011")
    }
}