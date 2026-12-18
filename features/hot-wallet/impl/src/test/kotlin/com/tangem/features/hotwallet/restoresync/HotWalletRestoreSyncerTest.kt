package com.tangem.features.hotwallet.restoresync

import arrow.core.Either
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.domain.account.models.AccountList
import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.tangempay.error.TangemPayApiError
import com.tangem.domain.tangempay.usecase.IsTangemPaySyncRequiredUseCase
import com.tangem.domain.tangempay.usecase.ProduceTangemPayHotInitialDataUseCase
import com.tangem.domain.tokens.MultiWalletAccountListFetcher
import com.tangem.domain.tokens.wallet.WalletBalanceFetcher
import com.tangem.domain.wallets.models.WalletSyncResult
import com.tangem.domain.wallets.models.errors.GetUserWalletError
import com.tangem.domain.wallets.usecase.ClearHotWalletContextualUnlockUseCase
import com.tangem.domain.wallets.usecase.DerivationOutcome
import com.tangem.domain.wallets.usecase.DeriveCurrencyAndOwnerKeysUseCase
import com.tangem.domain.wallets.usecase.GetHotWalletContextualUnlockUseCase
import com.tangem.domain.wallets.usecase.GetUserWalletUseCase
import com.tangem.domain.wallets.usecase.SyncWalletWithRemoteUseCase
import com.tangem.domain.wallets.usecase.UnlockHotWalletContextualUseCase
import com.tangem.hot.sdk.model.HotAuth
import com.tangem.hot.sdk.model.HotWalletId
import com.tangem.hot.sdk.model.UnlockHotWallet
import com.tangem.sdk.api.experiments.SimpleRestoreExperiments
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.TestAppCoroutineScope
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.coVerifyOrder
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class HotWalletRestoreSyncerTest {

    private val syncWalletWithRemoteUseCase: SyncWalletWithRemoteUseCase = mockk()
    private val getUserWalletUseCase: GetUserWalletUseCase = mockk()
    private val unlockHotWalletContextualUseCase: UnlockHotWalletContextualUseCase = mockk()
    private val getHotWalletContextualUnlockUseCase: GetHotWalletContextualUnlockUseCase = mockk()
    private val clearHotWalletContextualUnlockUseCase: ClearHotWalletContextualUnlockUseCase = mockk()
    private val multiWalletAccountListFetcher: MultiWalletAccountListFetcher = mockk()
    private val singleAccountListSupplier: SingleAccountListSupplier = mockk()
    private val deriveCurrencyAndOwnerKeysUseCase: DeriveCurrencyAndOwnerKeysUseCase = mockk()
    private val isTangemPaySyncRequiredUseCase: IsTangemPaySyncRequiredUseCase = mockk()
    private val produceTangemPayHotInitialDataUseCase: ProduceTangemPayHotInitialDataUseCase = mockk()
    private val walletBalanceFetcher: WalletBalanceFetcher = mockk()
    private val simpleRestoreExperiments: SimpleRestoreExperiments = mockk()
    private val accountList: AccountList = mockk()

    private var contextualUnlock: UnlockHotWallet? = null

    @BeforeEach
    fun setUp() {
        clearMocks(
            syncWalletWithRemoteUseCase,
            getUserWalletUseCase,
            unlockHotWalletContextualUseCase,
            getHotWalletContextualUnlockUseCase,
            clearHotWalletContextualUnlockUseCase,
            multiWalletAccountListFetcher,
            singleAccountListSupplier,
            deriveCurrencyAndOwnerKeysUseCase,
            isTangemPaySyncRequiredUseCase,
            produceTangemPayHotInitialDataUseCase,
            walletBalanceFetcher,
            simpleRestoreExperiments,
            accountList,
        )
        contextualUnlock = null
        coEvery { syncWalletWithRemoteUseCase(WALLET_ID) } returns WalletSyncResult.AlreadyExists
        every { getUserWalletUseCase(WALLET_ID) } returns USER_WALLET.right()
        coEvery { unlockHotWalletContextualUseCase(HOT_WALLET_ID, any()) } answers {
            contextualUnlock = CONTEXT_UNLOCK
            CONTEXT_UNLOCK.right()
        }
        every { getHotWalletContextualUnlockUseCase(HOT_WALLET_ID) } answers { contextualUnlock.right() }
        every { clearHotWalletContextualUnlockUseCase(any<HotWalletId>()) } returns Unit.right()
        coEvery { multiWalletAccountListFetcher(any()) } returns Unit.right()
        coEvery { singleAccountListSupplier.getSyncOrNull(WALLET_ID) } returns accountList
        every { accountList.flattenCurrencies() } returns CURRENCIES
        coEvery { deriveCurrencyAndOwnerKeysUseCase(USER_WALLET, CURRENCIES, any()) } returns
            DerivationOutcome.DERIVED.right()
        coEvery { isTangemPaySyncRequiredUseCase(WALLET_ID) } returns true.right()
        coEvery { produceTangemPayHotInitialDataUseCase(USER_WALLET, any()) } returns Unit.right()
        coEvery { walletBalanceFetcher(any()) } returns Unit.right()
        every { simpleRestoreExperiments.isActivatedWalletSyncEnabled } returns true
    }

    @Test
    fun `GIVEN restored wallet AND access code WHEN auth settled THEN wallet synced under its own context`() =
        runTest {
            // Arrange
            val syncer = createSyncer()
            val accessCode = ACCESS_CODE.toCharArray()
            syncer.syncWithRemote(WALLET_ID)

            // Act
            syncer.onAuthSettled(WALLET_ID, accessCode)
            advanceUntilIdle()

            // Assert
            coVerifyOrder {
                unlockHotWalletContextualUseCase(HOT_WALLET_ID, match { it is HotAuth.Password })
                multiWalletAccountListFetcher(MultiWalletAccountListFetcher.Params(WALLET_ID))
                deriveCurrencyAndOwnerKeysUseCase(USER_WALLET, CURRENCIES, CONTEXT_UNLOCK)
                produceTangemPayHotInitialDataUseCase(USER_WALLET, CONTEXT_UNLOCK)
                clearHotWalletContextualUnlockUseCase(HOT_WALLET_ID)
                walletBalanceFetcher(WalletBalanceFetcher.Params(WALLET_ID))
            }
            assertThat(accessCode.isWiped()).isTrue()
        }

    @Test
    fun `GIVEN no access code WHEN auth settled THEN context opened without auth AND wallet synced`() = runTest {
        // Arrange
        val syncer = createSyncer()
        syncer.syncWithRemote(WALLET_ID)

        // Act
        syncer.onAuthSettled(WALLET_ID, accessCode = null)
        advanceUntilIdle()

        // Assert
        coVerifyOrder {
            unlockHotWalletContextualUseCase(HOT_WALLET_ID, HotAuth.NoAuth)
            deriveCurrencyAndOwnerKeysUseCase(USER_WALLET, CURRENCIES, CONTEXT_UNLOCK)
            produceTangemPayHotInitialDataUseCase(USER_WALLET, CONTEXT_UNLOCK)
            clearHotWalletContextualUnlockUseCase(HOT_WALLET_ID)
        }
    }

    @Test
    fun `GIVEN auth settled first WHEN remote sync finishes later THEN wallet synced`() = runTest {
        // Arrange
        val remoteResult = CompletableDeferred<WalletSyncResult>()
        coEvery { syncWalletWithRemoteUseCase(WALLET_ID) } coAnswers { remoteResult.await() }
        val syncer = createSyncer()
        syncer.syncWithRemote(WALLET_ID)
        syncer.onAuthSettled(WALLET_ID, ACCESS_CODE.toCharArray())
        advanceUntilIdle()

        // Act
        remoteResult.complete(WalletSyncResult.AlreadyExists)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { deriveCurrencyAndOwnerKeysUseCase(USER_WALLET, CURRENCIES, CONTEXT_UNLOCK) }
    }

    @Test
    fun `GIVEN new wallet created on the backend WHEN auth settled THEN nothing synced AND code wiped`() = runTest {
        // Arrange
        coEvery { syncWalletWithRemoteUseCase(WALLET_ID) } returns WalletSyncResult.Created
        val syncer = createSyncer()
        syncer.syncWithRemote(WALLET_ID)
        advanceUntilIdle()
        val accessCode = ACCESS_CODE.toCharArray()

        // Act
        syncer.onAuthSettled(WALLET_ID, accessCode)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) {
            unlockHotWalletContextualUseCase(any(), any())
            multiWalletAccountListFetcher(any())
            walletBalanceFetcher(any())
        }
        assertThat(accessCode.isWiped()).isTrue()
    }

    @Test
    fun `GIVEN control group WHEN auth settled THEN nothing synced AND not syncing AND code wiped`() = runTest {
        // Arrange
        every { simpleRestoreExperiments.isActivatedWalletSyncEnabled } returns false
        val syncer = createSyncer()
        val accessCode = ACCESS_CODE.toCharArray()
        syncer.syncWithRemote(WALLET_ID)

        // Act
        syncer.onAuthSettled(WALLET_ID, accessCode)
        val isSyncing = syncer.isSyncingNow()
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) {
            unlockHotWalletContextualUseCase(any(), any())
            multiWalletAccountListFetcher(any())
            walletBalanceFetcher(any())
        }
        assertThat(isSyncing).isFalse()
        assertThat(accessCode.isWiped()).isTrue()
    }

    @Test
    fun `GIVEN no remote sync started WHEN auth settled THEN sync experiment not read`() = runTest {
        // Arrange
        val syncer = createSyncer()

        // Act
        syncer.onAuthSettled(WALLET_ID, ACCESS_CODE.toCharArray())

        // Assert
        verify(exactly = 0) { simpleRestoreExperiments.isActivatedWalletSyncEnabled }
    }

    @Test
    fun `GIVEN auth settled before backend creates wallet WHEN sync ends THEN nothing synced AND context cleared`() =
        runTest {
            // Arrange
            val remoteResult = CompletableDeferred<WalletSyncResult>()
            coEvery { syncWalletWithRemoteUseCase(WALLET_ID) } coAnswers { remoteResult.await() }
            val syncer = createSyncer()
            syncer.syncWithRemote(WALLET_ID)
            syncer.onAuthSettled(WALLET_ID, ACCESS_CODE.toCharArray())
            advanceUntilIdle()

            // Act
            remoteResult.complete(WalletSyncResult.Created)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) {
                multiWalletAccountListFetcher(any())
                walletBalanceFetcher(any())
            }
            verify(exactly = 1) { clearHotWalletContextualUnlockUseCase(HOT_WALLET_ID) }
        }

    @Test
    fun `GIVEN another screen holds the context WHEN wallet synced THEN its context reused AND kept`() = runTest {
        // Arrange
        val othersUnlock = UnlockHotWallet(walletId = HOT_WALLET_ID, auth = HotAuth.Contextual)
        contextualUnlock = othersUnlock
        val syncer = createSyncer()
        syncer.syncWithRemote(WALLET_ID)

        // Act
        syncer.onAuthSettled(WALLET_ID, ACCESS_CODE.toCharArray())
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { unlockHotWalletContextualUseCase(any(), any()) }
        coVerify(exactly = 1) {
            deriveCurrencyAndOwnerKeysUseCase(USER_WALLET, CURRENCIES, match { it === othersUnlock })
            produceTangemPayHotInitialDataUseCase(USER_WALLET, match { it === othersUnlock })
        }
        verify(exactly = 0) { clearHotWalletContextualUnlockUseCase(any<HotWalletId>()) }
    }

    @Test
    fun `GIVEN context replaced by another screen during sync WHEN sync ends THEN new context kept`() = runTest {
        // Arrange
        coEvery { produceTangemPayHotInitialDataUseCase(USER_WALLET, any()) } answers {
            contextualUnlock = UnlockHotWallet(walletId = HOT_WALLET_ID, auth = HotAuth.Contextual)
            Unit.right()
        }
        val syncer = createSyncer()
        syncer.syncWithRemote(WALLET_ID)

        // Act
        syncer.onAuthSettled(WALLET_ID, ACCESS_CODE.toCharArray())
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { clearHotWalletContextualUnlockUseCase(any<HotWalletId>()) }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun `GIVEN Tangem Pay check answer WHEN wallet synced THEN Tangem Pay synced only when required`(
        model: TangemPayCheckModel,
    ) = runTest {
        // Arrange
        coEvery { isTangemPaySyncRequiredUseCase(WALLET_ID) } returns model.checkResult
        val syncer = createSyncer()
        syncer.syncWithRemote(WALLET_ID)

        // Act
        syncer.onAuthSettled(WALLET_ID, accessCode = null)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = model.expectedProduceCalls) {
            produceTangemPayHotInitialDataUseCase(USER_WALLET, CONTEXT_UNLOCK)
        }
    }

    @Test
    fun `GIVEN key derivation fails WHEN wallet synced THEN Tangem Pay AND balance still synced`() = runTest {
        // Arrange
        coEvery { deriveCurrencyAndOwnerKeysUseCase(USER_WALLET, CURRENCIES, any()) } returns
            IllegalStateException().left()
        val syncer = createSyncer()
        syncer.syncWithRemote(WALLET_ID)

        // Act
        syncer.onAuthSettled(WALLET_ID, ACCESS_CODE.toCharArray())
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) {
            produceTangemPayHotInitialDataUseCase(USER_WALLET, CONTEXT_UNLOCK)
            walletBalanceFetcher(WalletBalanceFetcher.Params(WALLET_ID))
        }
    }

    @Test
    fun `GIVEN accounts cannot be fetched WHEN wallet synced THEN keys not derived AND context cleared`() = runTest {
        // Arrange
        coEvery { multiWalletAccountListFetcher(any()) } returns IllegalStateException().left()
        val syncer = createSyncer()
        syncer.syncWithRemote(WALLET_ID)

        // Act
        syncer.onAuthSettled(WALLET_ID, ACCESS_CODE.toCharArray())
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) {
            deriveCurrencyAndOwnerKeysUseCase(any(), any(), any())
            produceTangemPayHotInitialDataUseCase(any(), any())
        }
        verify(exactly = 1) { clearHotWalletContextualUnlockUseCase(HOT_WALLET_ID) }
    }

    @Test
    fun `GIVEN wallet cannot be unlocked with the code WHEN auth settled THEN nothing synced AND code wiped`() =
        runTest {
            // Arrange
            coEvery { unlockHotWalletContextualUseCase(HOT_WALLET_ID, any()) } returns IllegalStateException().left()
            val accessCode = ACCESS_CODE.toCharArray()
            val syncer = createSyncer()
            syncer.syncWithRemote(WALLET_ID)

            // Act
            syncer.onAuthSettled(WALLET_ID, accessCode)
            advanceUntilIdle()

            // Assert
            coVerify(exactly = 0) {
                multiWalletAccountListFetcher(any())
                walletBalanceFetcher(any())
            }
            assertThat(accessCode.isWiped()).isTrue()
        }

    @Test
    fun `GIVEN no hot wallet found WHEN auth settled THEN nothing synced AND code wiped`() = runTest {
        // Arrange
        every { getUserWalletUseCase(WALLET_ID) } returns GetUserWalletError.UserWalletNotFound.left()
        val accessCode = ACCESS_CODE.toCharArray()
        val syncer = createSyncer()
        syncer.syncWithRemote(WALLET_ID)

        // Act
        syncer.onAuthSettled(WALLET_ID, accessCode)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { unlockHotWalletContextualUseCase(any(), any()) }
        assertThat(accessCode.isWiped()).isTrue()
    }

    @Test
    fun `GIVEN no remote sync started WHEN auth settled THEN nothing synced AND code wiped`() = runTest {
        // Arrange
        val accessCode = ACCESS_CODE.toCharArray()
        val syncer = createSyncer()

        // Act
        syncer.onAuthSettled(WALLET_ID, accessCode)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 0) { unlockHotWalletContextualUseCase(any(), any()) }
        assertThat(accessCode.isWiped()).isTrue()
    }

    @Test
    fun `GIVEN auth already settled WHEN auth settled again THEN second call ignored AND its code wiped`() = runTest {
        // Arrange
        val syncer = createSyncer()
        syncer.syncWithRemote(WALLET_ID)
        syncer.onAuthSettled(WALLET_ID, accessCode = null)
        advanceUntilIdle()
        val secondCode = ACCESS_CODE.toCharArray()

        // Act
        syncer.onAuthSettled(WALLET_ID, secondCode)
        advanceUntilIdle()

        // Assert
        coVerify(exactly = 1) { unlockHotWalletContextualUseCase(any(), any()) }
        coVerify(exactly = 1) { deriveCurrencyAndOwnerKeysUseCase(USER_WALLET, CURRENCIES, any()) }
        assertThat(secondCode.isWiped()).isTrue()
    }

    @Test
    fun `GIVEN restored wallet WHEN auth settled THEN syncing until balance fetched`() = runTest {
        // Arrange
        var isSyncingWhileFetchingBalance: Boolean? = null
        val syncer = createSyncer()
        coEvery { walletBalanceFetcher(any()) } coAnswers {
            isSyncingWhileFetchingBalance = syncer.isSyncingNow()
            Unit.right()
        }
        syncer.syncWithRemote(WALLET_ID)

        // Act
        syncer.onAuthSettled(WALLET_ID, ACCESS_CODE.toCharArray())
        val isSyncingRightAfterAuth = syncer.isSyncingNow()
        advanceUntilIdle()

        // Assert
        assertThat(isSyncingRightAfterAuth).isTrue()
        assertThat(isSyncingWhileFetchingBalance).isTrue()
        assertThat(syncer.isSyncingNow()).isFalse()
    }

    @Test
    fun `GIVEN remote sync started WHEN auth not settled THEN not syncing`() = runTest {
        // Arrange
        val syncer = createSyncer()

        // Act
        syncer.syncWithRemote(WALLET_ID)
        advanceUntilIdle()

        // Assert
        assertThat(syncer.isSyncingNow()).isFalse()
    }

    @Test
    fun `GIVEN new wallet created on the backend WHEN auth settled THEN never syncing`() = runTest {
        // Arrange
        coEvery { syncWalletWithRemoteUseCase(WALLET_ID) } returns WalletSyncResult.Created
        val syncer = createSyncer()
        syncer.syncWithRemote(WALLET_ID)
        advanceUntilIdle()

        // Act
        syncer.onAuthSettled(WALLET_ID, accessCode = null)

        // Assert
        assertThat(syncer.isSyncingNow()).isFalse()
    }

    @ParameterizedTest
    @MethodSource("provideSyncEndModels")
    fun `GIVEN sync step outcome WHEN sync ends THEN syncing finished`(model: SyncEndModel) = runTest {
        // Arrange
        model.arrange(this@HotWalletRestoreSyncerTest)
        val syncer = createSyncer()
        syncer.syncWithRemote(WALLET_ID)

        // Act
        syncer.onAuthSettled(WALLET_ID, ACCESS_CODE.toCharArray())
        advanceUntilIdle()

        // Assert
        assertThat(syncer.isSyncingNow()).isFalse()
    }

    private suspend fun HotWalletRestoreSyncer.isSyncingNow(): Boolean = isSyncing(WALLET_ID).first()

    private fun provideSyncEndModels() = listOf(
        SyncEndModel(name = "wallet created on the backend") {
            coEvery { syncWalletWithRemoteUseCase(WALLET_ID) } returns WalletSyncResult.Created
        },
        SyncEndModel(name = "no hot wallet") {
            every { getUserWalletUseCase(WALLET_ID) } returns GetUserWalletError.UserWalletNotFound.left()
        },
        SyncEndModel(name = "unlock failed") {
            coEvery { unlockHotWalletContextualUseCase(HOT_WALLET_ID, any()) } returns IllegalStateException().left()
        },
        SyncEndModel(name = "accounts not fetched") {
            coEvery { multiWalletAccountListFetcher(any()) } returns IllegalStateException().left()
        },
        SyncEndModel(name = "balance not fetched") {
            coEvery { walletBalanceFetcher(any()) } returns IllegalStateException().left()
        },
    )

    class SyncEndModel(private val name: String, val arrange: HotWalletRestoreSyncerTest.() -> Unit) {
        override fun toString(): String = name
    }

    private fun TestScope.createSyncer() = HotWalletRestoreSyncer(
        appCoroutineScope = TestAppCoroutineScope(StandardTestDispatcher(testScheduler)),
        syncWalletWithRemoteUseCase = syncWalletWithRemoteUseCase,
        getUserWalletUseCase = getUserWalletUseCase,
        unlockHotWalletContextualUseCase = unlockHotWalletContextualUseCase,
        getHotWalletContextualUnlockUseCase = getHotWalletContextualUnlockUseCase,
        clearHotWalletContextualUnlockUseCase = clearHotWalletContextualUnlockUseCase,
        multiWalletAccountListFetcher = multiWalletAccountListFetcher,
        singleAccountListSupplier = singleAccountListSupplier,
        deriveCurrencyAndOwnerKeysUseCase = deriveCurrencyAndOwnerKeysUseCase,
        isTangemPaySyncRequiredUseCase = isTangemPaySyncRequiredUseCase,
        produceTangemPayHotInitialDataUseCase = produceTangemPayHotInitialDataUseCase,
        walletBalanceFetcher = walletBalanceFetcher,
        simpleRestoreExperiments = simpleRestoreExperiments,
    )

    private fun CharArray.isWiped(): Boolean = all { it == Char.MIN_VALUE }

    private fun provideTestModels() = listOf(
        TangemPayCheckModel(checkResult = true.right(), expectedProduceCalls = 1),
        TangemPayCheckModel(checkResult = false.right(), expectedProduceCalls = 0),
        TangemPayCheckModel(checkResult = TangemPayApiError.Unspecified.left(), expectedProduceCalls = 0),
    )

    data class TangemPayCheckModel(
        val checkResult: Either<TangemPayApiError, Boolean>,
        val expectedProduceCalls: Int,
    )

    private companion object {
        const val ACCESS_CODE = "1234"
        val WALLET_ID = UserWalletId("011")
        val HOT_WALLET_ID = HotWalletId(value = "hot", authType = HotWalletId.AuthType.Password)
        val CONTEXT_UNLOCK = UnlockHotWallet(walletId = HOT_WALLET_ID, auth = HotAuth.Contextual)
        val CURRENCIES: List<CryptoCurrency> = listOf(mockk())
        val USER_WALLET = UserWallet.Hot(
            name = "Wallet",
            walletId = WALLET_ID,
            hotWalletId = HOT_WALLET_ID,
            wallets = emptyList(),
            isBackedUp = true,
        )
    }
}