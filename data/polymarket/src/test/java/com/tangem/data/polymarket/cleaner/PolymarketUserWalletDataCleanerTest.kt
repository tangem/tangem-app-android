package com.tangem.data.polymarket.cleaner

import com.google.common.truth.Truth.assertThat
import com.tangem.core.local.datastore.RuntimeSharedStore
import com.tangem.data.polymarket.converter.PredictionAccountStatusValueDTOConverter
import com.tangem.data.polymarket.derivation.PolymarketAddressFactory
import com.tangem.data.polymarket.sessionkey.DefaultPolymarketDeviceIdProvider
import com.tangem.data.polymarket.sessionkey.DefaultPolymarketSessionKeyStore
import com.tangem.data.polymarket.sessionkey.InMemorySecureStorage
import com.tangem.data.polymarket.store.PredictionAccountStatusStore
import com.tangem.data.polymarket.store.WalletIdWithPredictionStatusDTO
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketCredentialsStore
import com.tangem.domain.polymarket.PolymarketHeldPositionsStore
import com.tangem.domain.polymarket.PolymarketOnboardedStore
import com.tangem.domain.polymarket.PredictionDepositRequisitesStore
import com.tangem.domain.polymarket.PredictionWithdrawalStore
import com.tangem.domain.polymarket.model.PolymarketSessionKeyError
import com.tangem.domain.polymarket.sessionkey.PolymarketFastTradingBannerStore
import com.tangem.domain.polymarket.sessionkey.PolymarketPendingAuthorizationStore
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyStore
import com.tangem.domain.polymarket.sessionkey.PolymarketSessionKeyTradingStore
import com.tangem.domain.polymarket.model.PolymarketApiCredentials
import com.tangem.domain.polymarket.model.PredictionWithdrawalBatch
import com.tangem.domain.polymarket.model.PredictionWithdrawalRecord
import arrow.core.left
import arrow.core.right
import com.tangem.hot.sdk.TangemHotSdk
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import com.tangem.test.core.TestAppCoroutineScope
import com.tangem.test.core.datastore.MockStateDataStore
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.math.BigDecimal

internal class PolymarketUserWalletDataCleanerTest {

    private val credentialsStore: PolymarketCredentialsStore = mockk(relaxUnitFun = true)
    private val statusStore: PredictionAccountStatusStore = mockk(relaxUnitFun = true)
    private val onboardedStore: PolymarketOnboardedStore = mockk(relaxUnitFun = true)
    private val requisitesStore: PredictionDepositRequisitesStore = mockk(relaxUnitFun = true)
    private val withdrawalStore: PredictionWithdrawalStore = mockk(relaxUnitFun = true)
    private val sessionKeyStore: PolymarketSessionKeyStore = mockk()
    private val sessionKeyTradingStore: PolymarketSessionKeyTradingStore = mockk(relaxUnitFun = true)
    private val fastTradingBannerStore: PolymarketFastTradingBannerStore = mockk(relaxUnitFun = true)
    private val pendingAuthorizationStore: PolymarketPendingAuthorizationStore = mockk(relaxUnitFun = true)
    private val heldPositionsStore: PolymarketHeldPositionsStore = mockk(relaxUnitFun = true)

    private val cleaner = PolymarketUserWalletDataCleaner(
        credentialsStore = credentialsStore,
        predictionAccountStatusStore = statusStore,
        onboardedStore = onboardedStore,
        requisitesStore = requisitesStore,
        withdrawalStore = withdrawalStore,
        sessionKeyStore = sessionKeyStore,
        sessionKeyTradingStore = sessionKeyTradingStore,
        fastTradingBannerStore = fastTradingBannerStore,
        pendingAuthorizationStore = pendingAuthorizationStore,
        heldPositionsStore = heldPositionsStore,
    )

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            credentialsStore,
            statusStore,
            onboardedStore,
            requisitesStore,
            withdrawalStore,
            sessionKeyStore,
            sessionKeyTradingStore,
            fastTradingBannerStore,
            pendingAuthorizationStore,
            heldPositionsStore,
        )
        coEvery { sessionKeyStore.delete(any()) } returns Unit.right()
    }

    @Test
    fun `GIVEN two removed wallets WHEN clear THEN both stores are cleared for both`() = runTest {
        // Act
        cleaner.clear(listOf(WALLET_A, WALLET_B))

        // Assert
        coVerify(exactly = 1) { credentialsStore.clear(WALLET_A) }
        coVerify(exactly = 1) { credentialsStore.clear(WALLET_B) }
        coVerify(exactly = 1) { statusStore.clear(WALLET_A) }
        coVerify(exactly = 1) { statusStore.clear(WALLET_B) }
        coVerify(exactly = 1) { onboardedStore.clear(WALLET_A) }
        coVerify(exactly = 1) { onboardedStore.clear(WALLET_B) }
        coVerify(exactly = 1) { sessionKeyTradingStore.clear(WALLET_A) }
        coVerify(exactly = 1) { sessionKeyTradingStore.clear(WALLET_B) }
        coVerify(exactly = 1) { pendingAuthorizationStore.clear(WALLET_A) }
        coVerify(exactly = 1) { pendingAuthorizationStore.clear(WALLET_B) }
        coVerify(exactly = 1) { heldPositionsStore.clear(WALLET_A) }
        coVerify(exactly = 1) { heldPositionsStore.clear(WALLET_B) }
    }

    @Test
    fun `GIVEN an empty list WHEN clear THEN the store is untouched`() = runTest {
        // Act
        cleaner.clear(emptyList())

        // Assert
        coVerify(exactly = 0) { credentialsStore.clear(any()) }
    }

    @Test
    fun `GIVEN a wallet that never onboarded WHEN clear THEN it does not read before deleting`() = runTest {
        // Act
        cleaner.clear(listOf(WALLET_A))

        // Assert — deleting an absent key is already a no-op, so a guarding read would be dead weight
        coVerify(exactly = 1) { credentialsStore.clear(WALLET_A) }
        coVerify(exactly = 0) { credentialsStore.get(any()) }
    }

    @Test
    fun `GIVEN one wallet fails to clear WHEN clear THEN the others are still cleared`() = runTest {
        // Arrange
        coEvery { credentialsStore.clear(WALLET_A) } throws IllegalStateException("keystore unavailable")

        // Act
        cleaner.clear(listOf(WALLET_A, WALLET_B))

        // Assert
        coVerify(exactly = 1) { credentialsStore.clear(WALLET_B) }
    }

    @Test
    fun `GIVEN one store fails to clear WHEN clear THEN the other store is still cleared`() = runTest {
        // Arrange
        coEvery { credentialsStore.clear(WALLET_A) } throws IllegalStateException("keystore unavailable")

        // Act
        cleaner.clear(listOf(WALLET_A))

        // Assert
        coVerify(exactly = 1) { statusStore.clear(WALLET_A) }
    }

    /**
     * The defect this task exists for: TangemPay's credentials survived deletion because no test asserted
     * their absence afterwards.
     */
    @Test
    fun `GIVEN credentials stored for a wallet WHEN clear THEN a subsequent read returns null`() = runTest {
        // Arrange — a store that actually holds entries, not a verifying mock
        val entries = mutableMapOf(WALLET_A to CREDENTIALS)
        val store = object : PolymarketCredentialsStore {
            override suspend fun store(userWalletId: UserWalletId, credentials: PolymarketApiCredentials) {
                entries[userWalletId] = credentials
            }

            override suspend fun get(userWalletId: UserWalletId): PolymarketApiCredentials? = entries[userWalletId]

            override suspend fun clear(userWalletId: UserWalletId) {
                entries.remove(userWalletId)
            }

            override fun hasCredentials(userWalletId: UserWalletId): Flow<Boolean> =
                flowOf(entries[userWalletId] != null)
        }

        // Act
        PolymarketUserWalletDataCleaner(
            credentialsStore = store,
            predictionAccountStatusStore = statusStore,
            onboardedStore = onboardedStore,
            requisitesStore = requisitesStore,
            withdrawalStore = withdrawalStore,
            sessionKeyStore = sessionKeyStore,
            sessionKeyTradingStore = sessionKeyTradingStore,
            fastTradingBannerStore = fastTradingBannerStore,
            pendingAuthorizationStore = pendingAuthorizationStore,
            heldPositionsStore = heldPositionsStore,
        ).clear(listOf(WALLET_A))

        // Assert
        assertThat(store.get(WALLET_A)).isNull()
    }

    @Test
    fun `GIVEN a cached account status WHEN clear THEN a subsequent read returns null`() = runTest {
        // Arrange — a store that actually holds entries, so a re-added wallet cannot inherit the balance
        val store = createStatusStore(testScope = this)
        store.store(userWalletId = WALLET_A, value = ACTIVE)

        // Act
        PolymarketUserWalletDataCleaner(
            credentialsStore = credentialsStore,
            predictionAccountStatusStore = store,
            onboardedStore = onboardedStore,
            requisitesStore = requisitesStore,
            withdrawalStore = withdrawalStore,
            sessionKeyStore = sessionKeyStore,
            sessionKeyTradingStore = sessionKeyTradingStore,
            fastTradingBannerStore = fastTradingBannerStore,
            pendingAuthorizationStore = pendingAuthorizationStore,
            heldPositionsStore = heldPositionsStore,
        ).clear(listOf(WALLET_A))

        // Assert
        assertThat(store.getSyncOrNull(WALLET_A)).isNull()
    }

    @Test
    fun `GIVEN wallets deleted WHEN cleared THEN the funding requisites are cleared too`() = runTest {
        // Arrange
        val userWalletIds = listOf(WALLET_A)

        // Act
        cleaner.clear(userWalletIds)

        // Assert
        coVerify(exactly = 1) { requisitesStore.clear(WALLET_A) }
    }

    @Test
    fun `GIVEN wallets deleted WHEN cleared THEN the withdrawal record is cleared too`() = runTest {
        // Act
        cleaner.clear(listOf(WALLET_A, WALLET_B))

        // Assert
        coVerify(exactly = 1) { withdrawalStore.clear(WALLET_A) }
        coVerify(exactly = 1) { withdrawalStore.clear(WALLET_B) }
    }

    @Test
    fun `GIVEN a signed withdrawal awaiting delivery WHEN clear THEN a re-added wallet reads nothing in flight`() =
        runTest {
            // Arrange
            val records = mutableMapOf(WALLET_A to RECORD)
            val store = object : PredictionWithdrawalStore {
                override suspend fun save(userWalletId: UserWalletId, record: PredictionWithdrawalRecord) {
                    records[userWalletId] = record
                }

                override suspend fun get(userWalletId: UserWalletId): PredictionWithdrawalRecord? =
                    records[userWalletId]

                override suspend fun clear(userWalletId: UserWalletId) {
                    records.remove(userWalletId)
                }

                override suspend fun clearBatch(userWalletId: UserWalletId, batch: PredictionWithdrawalBatch) {
                    if (records[userWalletId]?.batch == batch) records.remove(userWalletId)
                }
            }

            // Act
            PolymarketUserWalletDataCleaner(
                credentialsStore = credentialsStore,
                predictionAccountStatusStore = statusStore,
                onboardedStore = onboardedStore,
                requisitesStore = requisitesStore,
                withdrawalStore = store,
                sessionKeyStore = sessionKeyStore,
                sessionKeyTradingStore = sessionKeyTradingStore,
                fastTradingBannerStore = fastTradingBannerStore,
                pendingAuthorizationStore = pendingAuthorizationStore,
                heldPositionsStore = heldPositionsStore,
            ).clear(listOf(WALLET_A))

            // Assert
            assertThat(store.get(WALLET_A)).isNull()
        }

    @Test
    fun `GIVEN the withdrawal store fails to clear WHEN clear THEN the other wallets are still cleared`() = runTest {
        // Arrange
        coEvery { withdrawalStore.clear(WALLET_A) } throws IllegalStateException("disk full")

        // Act
        cleaner.clear(listOf(WALLET_A, WALLET_B))

        // Assert
        coVerify(exactly = 1) { withdrawalStore.clear(WALLET_B) }
    }

    @Test
    fun `GIVEN wallets deleted WHEN cleared THEN their fast trading banner dismissals are cleared`() = runTest {
        // Act
        cleaner.clear(listOf(WALLET_A, WALLET_B))

        // Assert
        coVerify(exactly = 1) { fastTradingBannerStore.clear(WALLET_A) }
        coVerify(exactly = 1) { fastTradingBannerStore.clear(WALLET_B) }
    }

    @Test
    fun `GIVEN wallets deleted WHEN cleared THEN their session keys are deleted`() = runTest {
        // Act
        cleaner.clear(listOf(WALLET_A, WALLET_B))

        // Assert
        coVerify(exactly = 1) { sessionKeyStore.delete(WALLET_A) }
        coVerify(exactly = 1) { sessionKeyStore.delete(WALLET_B) }
    }

    @Test
    fun `GIVEN a session key fails to delete WHEN clear THEN its banner dismissals are still cleared`() = runTest {
        // Arrange
        coEvery { sessionKeyStore.delete(WALLET_A) } returns
            PolymarketSessionKeyError.Failure(IllegalStateException("keystore unavailable")).left()

        // Act
        cleaner.clear(listOf(WALLET_A))

        // Assert
        coVerify(exactly = 1) { fastTradingBannerStore.clear(WALLET_A) }
    }

    @Test
    fun `GIVEN a session key fails to delete WHEN clear THEN the other wallets are still cleared`() = runTest {
        // Arrange
        coEvery { sessionKeyStore.delete(WALLET_A) } returns
            PolymarketSessionKeyError.Failure(IllegalStateException("keystore unavailable")).left()

        // Act
        cleaner.clear(listOf(WALLET_A, WALLET_B))

        // Assert
        coVerify(exactly = 1) { sessionKeyStore.delete(WALLET_B) }
        coVerify(exactly = 1) { credentialsStore.clear(WALLET_B) }
    }

    @Test
    fun `GIVEN a session key and a device id WHEN clear THEN the key is gone and the device id is kept`() = runTest {
        // Arrange
        val sessionKeyStorage = InMemorySecureStorage().apply { store(SESSION_KEY_STORAGE_KEY, "hot-a") }
        val deviceIdStorage = InMemorySecureStorage()
        val hotSdk: TangemHotSdk = mockk(relaxUnitFun = true)
        val keyStore = DefaultPolymarketSessionKeyStore(
            tangemHotSdk = hotSdk,
            secureStorage = sessionKeyStorage,
            addressFactory = PolymarketAddressFactory(),
            dispatchers = TestingCoroutineDispatcherProvider(),
        )
        val deviceId = createDeviceIdProvider(deviceIdStorage).deviceId()

        // Act
        PolymarketUserWalletDataCleaner(
            credentialsStore = credentialsStore,
            predictionAccountStatusStore = statusStore,
            onboardedStore = onboardedStore,
            requisitesStore = requisitesStore,
            withdrawalStore = withdrawalStore,
            sessionKeyStore = keyStore,
            sessionKeyTradingStore = sessionKeyTradingStore,
            fastTradingBannerStore = fastTradingBannerStore,
            pendingAuthorizationStore = pendingAuthorizationStore,
            heldPositionsStore = heldPositionsStore,
        ).clear(listOf(WALLET_A))

        // Assert
        assertThat(sessionKeyStorage.entries).isEmpty()
        assertThat(createDeviceIdProvider(deviceIdStorage).deviceId()).isEqualTo(deviceId)
        coVerify(exactly = 1) { hotSdk.delete(match { it.value == "hot-a" }) }
    }

    private fun createDeviceIdProvider(storage: InMemorySecureStorage) = DefaultPolymarketDeviceIdProvider(
        androidId = { null },
        appInfoProvider = mockk { every { device } returns "Google Pixel" },
        secureStorage = storage,
        dispatchers = TestingCoroutineDispatcherProvider(),
    )

    private fun createStatusStore(testScope: TestScope) = PredictionAccountStatusStore(
        dtoConverter = PredictionAccountStatusValueDTOConverter(
            collateralCurrencyFactory = mockk { every { createDepositTarget() } returns COLLATERAL },
        ),
        runtimeStore = RuntimeSharedStore(),
        persistenceDataStore = MockStateDataStore<WalletIdWithPredictionStatusDTO>(default = emptyMap()),
        scope = TestAppCoroutineScope(testScope),
    )

    private companion object {
        val COLLATERAL: CryptoCurrency.Token = mockk(relaxed = true)

        val WALLET_A = UserWalletId("011")
        val WALLET_B = UserWalletId("022")
        const val SESSION_KEY_STORAGE_KEY = "polymarket_session_key_wallet_id_011"

        val ACTIVE = PredictionAccountStatusValue.Active(
            source = StatusSource.ACTUAL,
            balance = BigDecimal("12.5"),
            fiatRate = null,
            depositCurrency = COLLATERAL,
            depositAddress = "0xbridge0000000000000000000000000000000001",
        )

        val RECORD: PredictionWithdrawalRecord = mockk()

        val CREDENTIALS = PolymarketApiCredentials(
            apiKey = "key",
            secret = "c2VjcmV0",
            passphrase = "passphrase",
        )
    }
}