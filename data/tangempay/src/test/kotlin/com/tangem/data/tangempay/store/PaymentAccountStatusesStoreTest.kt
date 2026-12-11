package com.tangem.data.tangempay.store

import androidx.datastore.core.DataStore
import com.google.common.truth.Truth.assertThat
import com.tangem.data.tangempay.converter.PaymentAccountStatusValueDMConverter
import com.tangem.core.local.datastore.RuntimeSharedStore
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.PaymentAccountStatusValue
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.kyc.KycStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.TangemPayCurrencyFactory
import com.tangem.spend.datasource.tangempay.entity.PaymentAccountStatusValueDM
import com.tangem.test.core.TestAppCoroutineScope
import com.tangem.test.core.datastore.DelayedReadDataStore
import com.tangem.test.core.datastore.MockStateDataStore
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
internal class PaymentAccountStatusesStoreTest {

    @Test
    fun `GIVEN stored status WHEN remove single THEN cleared from both runtime and persistence`() = runTest {
        // Arrange
        val persistenceDataStore = MockStateDataStore<WalletIdWithPaymentStatusDM>(default = emptyMap())
        val store = createStore(persistenceDataStore)
        advanceUntilIdle()
        store.storeNotCreated(WALLET_A)
        advanceUntilIdle()
        // sanity: present in both stores before removal
        assertThat(store.getSyncOrNull(WALLET_A)).isNotNull()
        assertThat(persistenceDataStore.data.first()).containsKey(WALLET_A.stringValue)

        // Act
        store.remove(WALLET_A)
        advanceUntilIdle()

        // Assert
        assertThat(store.getSyncOrNull(WALLET_A)).isNull()
        assertThat(persistenceDataStore.data.first()).doesNotContainKey(WALLET_A.stringValue)
    }

    @Test
    fun `GIVEN statuses for two wallets WHEN remove list THEN both cleared from both stores`() = runTest {
        // Arrange
        val persistenceDataStore = MockStateDataStore<WalletIdWithPaymentStatusDM>(default = emptyMap())
        val store = createStore(persistenceDataStore)
        advanceUntilIdle()
        store.storeNotCreated(WALLET_A)
        store.storeNotCreated(WALLET_B)
        advanceUntilIdle()

        // Act
        store.remove(listOf(WALLET_A, WALLET_B))
        advanceUntilIdle()

        // Assert
        assertThat(store.getSyncOrNull(WALLET_A)).isNull()
        assertThat(store.getSyncOrNull(WALLET_B)).isNull()
        assertThat(persistenceDataStore.data.first()).doesNotContainKey(WALLET_A.stringValue)
        assertThat(persistenceDataStore.data.first()).doesNotContainKey(WALLET_B.stringValue)
    }

    @Test
    fun `GIVEN persisted status still restoring WHEN getSyncOrNull THEN returns cached status`() = runTest {
        // Arrange
        val persistenceDataStore = MockStateDataStore<WalletIdWithPaymentStatusDM>(
            default = mapOf(WALLET_A.stringValue to PaymentAccountStatusValueDM.Empty),
        )
        val store = createStore(DelayedReadDataStore(persistenceDataStore, readDelayMillis = RESTORE_DELAY_MS))

        // Act
        val actual = store.getSyncOrNull(WALLET_A)

        // Assert
        val expected = AccountStatus.Payment(
            account = Account.Payment(WALLET_A),
            value = PaymentAccountStatusValue.Empty,
        )
        assertThat(actual).isEqualTo(expected)
    }

    @Test
    fun `GIVEN persisted status still restoring WHEN store THEN restored cache does not overwrite it`() = runTest {
        // Arrange
        val persistenceDataStore = MockStateDataStore<WalletIdWithPaymentStatusDM>(
            default = mapOf(WALLET_A.stringValue to PaymentAccountStatusValueDM.Empty),
        )
        val store = createStore(DelayedReadDataStore(persistenceDataStore, readDelayMillis = RESTORE_DELAY_MS))

        // Act
        store.storeNotCreated(WALLET_A)
        advanceUntilIdle()

        // Assert
        val expected = AccountStatus.Payment(
            account = Account.Payment(WALLET_A),
            value = PaymentAccountStatusValue.NotCreated,
        )
        assertThat(store.getSyncOrNull(WALLET_A)).isEqualTo(expected)
        assertThat(persistenceDataStore.data.first())
            .containsExactly(WALLET_A.stringValue, PaymentAccountStatusValueDM.NotCreated)
    }

    @Test
    fun `GIVEN user wallets not loaded WHEN getSyncOrNull THEN returns cached status once wallets are loaded`() =
        runTest {
            // Arrange
            val userWallets = MutableStateFlow<List<UserWallet>?>(null)
            val currencyFactory = mockk<TangemPayCurrencyFactory> {
                every { create(any()) } answers {
                    checkNotNull(userWallets.value) { "User wallets are not loaded" }
                    CRYPTO_CURRENCY
                }
            }
            val persistenceDataStore = MockStateDataStore<WalletIdWithPaymentStatusDM>(
                default = mapOf(WALLET_A.stringValue to PaymentAccountStatusValueDM.Empty),
            )
            val store = createStore(persistenceDataStore, userWallets, currencyFactory)

            // Act
            val actual = async { store.getSyncOrNull(WALLET_A) }
            advanceUntilIdle()
            val isCompletedBeforeWalletsLoaded = actual.isCompleted
            userWallets.value = emptyList()
            advanceUntilIdle()

            // Assert
            assertThat(isCompletedBeforeWalletsLoaded).isFalse()
            assertThat(actual.await()).isEqualTo(cachedEmptyStatus(WALLET_A))
            assertThat(persistenceDataStore.data.first())
                .containsExactly(WALLET_A.stringValue, PaymentAccountStatusValueDM.Empty)
        }

    @Test
    fun `GIVEN one cached status fails to restore WHEN getSyncOrNull THEN other statuses restored and persistence kept`() =
        runTest {
            // Arrange
            val currencyFactory = mockk<TangemPayCurrencyFactory> {
                every { create(WALLET_A) } throws IllegalArgumentException("Unable to find user wallet")
                every { create(WALLET_B) } returns CRYPTO_CURRENCY
            }
            val persistedStatuses = mapOf(
                WALLET_A.stringValue to PaymentAccountStatusValueDM.Empty,
                WALLET_B.stringValue to PaymentAccountStatusValueDM.Empty,
            )
            val persistenceDataStore = MockStateDataStore<WalletIdWithPaymentStatusDM>(default = persistedStatuses)
            val store = createStore(persistenceDataStore, currencyFactory = currencyFactory)

            // Act
            val actualA = store.getSyncOrNull(WALLET_A)
            val actualB = store.getSyncOrNull(WALLET_B)

            // Assert
            assertThat(actualA).isNull()
            assertThat(actualB).isEqualTo(cachedEmptyStatus(WALLET_B))
            assertThat(persistenceDataStore.data.first()).isEqualTo(persistedStatuses)
        }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class GetPersistedCustomerId {

        @ParameterizedTest
        @MethodSource("providePersistedStatuses")
        fun `GIVEN persisted status WHEN getPersistedCustomerId THEN returns its customer id`(
            model: PersistedCustomerIdModel,
        ) = runTest {
            // Arrange
            val persisted = model.status?.let { mapOf(WALLET_A.stringValue to it) }.orEmpty()
            val store = createStore(MockStateDataStore<WalletIdWithPaymentStatusDM>(default = persisted))

            // Act
            val actual = store.getPersistedCustomerId(WALLET_A)

            // Assert
            assertThat(actual).isEqualTo(model.expected)
        }

        @Test
        fun `GIVEN persisted active account WHEN transient NotSynced stored THEN persisted customer id kept`() =
            runTest {
                // Arrange
                val persistenceDataStore = MockStateDataStore<WalletIdWithPaymentStatusDM>(
                    default = mapOf(WALLET_A.stringValue to activeAccount(customerId = "a")),
                )
                val store = createStore(persistenceDataStore)
                advanceUntilIdle()

                // Act
                store.store(
                    userWalletId = WALLET_A,
                    status = AccountStatus.Payment(
                        account = Account.Payment(WALLET_A),
                        value = PaymentAccountStatusValue.Error.NotSynced,
                    ),
                )
                advanceUntilIdle()

                // Assert
                assertThat(store.getPersistedCustomerId(WALLET_A)).isEqualTo("a")
            }

        @Test
        fun `GIVEN persistence read fails WHEN getPersistedCustomerId THEN returns null`() = runTest {
            // Arrange
            val failingDataStore = object : DataStore<WalletIdWithPaymentStatusDM> {
                override val data = flow<WalletIdWithPaymentStatusDM> { throw IOException("disk failure") }
                override suspend fun updateData(
                    transform: suspend (t: WalletIdWithPaymentStatusDM) -> WalletIdWithPaymentStatusDM,
                ): WalletIdWithPaymentStatusDM = emptyMap()
            }
            val store = createStore(failingDataStore)
            advanceUntilIdle()

            // Act
            val actual = store.getPersistedCustomerId(WALLET_A)

            // Assert
            assertThat(actual).isNull()
        }

        private fun providePersistedStatuses() = listOf(
            PersistedCustomerIdModel(name = "active account", status = activeAccount("a"), expected = "a"),
            PersistedCustomerIdModel(
                name = "deactivated account",
                status = PaymentAccountStatusValueDM.DeactivatedAccount(
                    customerId = "d",
                    fiatRate = null,
                    fiatBalance = null,
                ),
                expected = "d",
            ),
            PersistedCustomerIdModel(
                name = "card issue failed",
                status = PaymentAccountStatusValueDM.CardIssueFailed(customerId = "c"),
                expected = "c",
            ),
            PersistedCustomerIdModel(
                name = "under review",
                status = PaymentAccountStatusValueDM.UnderReview(kycStatus = KycStatus.REQUIRED, customerId = "u"),
                expected = "u",
            ),
            PersistedCustomerIdModel(
                name = "kyc required without id",
                status = PaymentAccountStatusValueDM.KycRequired(customerId = null),
                expected = null,
            ),
            PersistedCustomerIdModel(
                name = "not created",
                status = PaymentAccountStatusValueDM.NotCreated,
                expected = null,
            ),
            PersistedCustomerIdModel(name = "nothing persisted", status = null, expected = null),
        )
    }

    internal data class PersistedCustomerIdModel(
        val name: String,
        val status: PaymentAccountStatusValueDM?,
        val expected: String?,
    ) {
        override fun toString(): String = name
    }

    private fun activeAccount(customerId: String) = PaymentAccountStatusValueDM.ActiveAccount(
        customerId = customerId,
        currencyCode = null,
        paymentAccountAddress = null,
        fiatBalance = null,
        fiatRate = null,
        cards = emptyList(),
    )

    private fun TestScope.createStore(
        persistenceDataStore: DataStore<WalletIdWithPaymentStatusDM>,
        userWallets: MutableStateFlow<List<UserWallet>?> = MutableStateFlow(emptyList()),
        currencyFactory: TangemPayCurrencyFactory = mockk(relaxed = true),
    ) = PaymentAccountStatusesStore(
        runtimeStore = RuntimeSharedStore<WalletIdWithPaymentStatus>(),
        persistenceDataStore = persistenceDataStore,
        converter = PaymentAccountStatusValueDMConverter(tangemPayCurrencyFactory = currencyFactory),
        userWalletsListRepository = mockk<UserWalletsListRepository> {
            every { this@mockk.userWallets } returns userWallets
        },
        scope = TestAppCoroutineScope(this),
    )

    private fun cachedEmptyStatus(userWalletId: UserWalletId) = AccountStatus.Payment(
        account = Account.Payment(userWalletId),
        value = PaymentAccountStatusValue.Empty,
    )

    private suspend fun PaymentAccountStatusesStore.storeNotCreated(userWalletId: UserWalletId) {
        store(
            userWalletId = userWalletId,
            status = AccountStatus.Payment(
                account = Account.Payment(userWalletId),
                value = PaymentAccountStatusValue.NotCreated,
            ),
        )
    }

    private companion object {
        val WALLET_A = UserWalletId("011")
        val WALLET_B = UserWalletId("022")
        const val RESTORE_DELAY_MS = 1_000L
        val CRYPTO_CURRENCY = mockk<CryptoCurrency.Token>()
    }
}