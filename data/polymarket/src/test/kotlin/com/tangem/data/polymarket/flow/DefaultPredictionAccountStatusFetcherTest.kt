package com.tangem.data.polymarket.flow

import androidx.datastore.core.DataStore
import arrow.core.left
import arrow.core.right
import com.google.common.truth.Truth.assertThat
import com.tangem.core.local.datastore.RuntimeSharedStore
import com.tangem.data.polymarket.converter.PredictionAccountStatusValueDTOConverter
import com.tangem.data.polymarket.store.PredictionAccountStatusStore
import com.tangem.data.polymarket.store.WalletIdWithPredictionStatusDTO
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.TotalFiatBalance
import com.tangem.domain.models.account.PredictionAccountStatusValue
import com.tangem.domain.models.account.PredictionPositionsValue
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.flow.PredictionAccountStatusFetcher
import com.tangem.domain.polymarket.interactor.GetPolymarketBalanceInteractor
import com.tangem.domain.polymarket.interactor.ReconcilePredictionDepositsInteractor
import com.tangem.domain.polymarket.model.PolymarketAddresses
import com.tangem.domain.polymarket.model.PolymarketAuthError
import com.tangem.domain.polymarket.model.PolymarketBalanceAllowance
import com.tangem.domain.polymarket.model.PolymarketOnboardingError
import com.tangem.domain.polymarket.model.PolymarketWalletState
import com.tangem.domain.polymarket.model.PolymarketWalletError
import com.tangem.domain.polymarket.model.PolymarketWalletStatus
import com.tangem.domain.polymarket.usecase.DerivePolymarketAddressesUseCase
import com.tangem.domain.polymarket.usecase.RecordPolymarketConfirmationUseCase
import com.tangem.domain.polymarket.PolymarketPositionsRepository
import com.tangem.domain.polymarket.PolymarketRepository
import com.tangem.domain.polymarket.model.PolymarketPositionsError
import com.tangem.domain.polymarket.usecase.GetPolymarketWalletStatusUseCase
import com.tangem.test.core.ProvideTestModels
import com.tangem.test.core.TestAppCoroutineScope
import com.tangem.test.core.datastore.MockStateDataStore
import com.tangem.utils.coroutines.TestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import io.mockk.spyk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.TestInstance
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource
import java.math.BigDecimal

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
internal class DefaultPredictionAccountStatusFetcherTest {

    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val userWallet: UserWallet.Cold = mockk()
    private val deriveAddresses: DerivePolymarketAddressesUseCase = mockk()
    private val getWalletStatus: GetPolymarketWalletStatusUseCase = mockk()
    private val getBalance: GetPolymarketBalanceInteractor = mockk()
    private val recordConfirmation: RecordPolymarketConfirmationUseCase = mockk(relaxUnitFun = true)
    private val polymarketRepository: PolymarketRepository = mockk()
    private val positionsRepository: PolymarketPositionsRepository = mockk()
    private val reconcileDeposits: ReconcilePredictionDepositsInteractor = mockk(relaxUnitFun = true)

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            userWalletsListRepository,
            userWallet,
            deriveAddresses,
            getWalletStatus,
            getBalance,
            recordConfirmation,
            polymarketRepository,
            positionsRepository,
            reconcileDeposits,
        )
        coEvery { positionsRepository.getPositionsValue(any()) } returns POSITIONS_AMOUNT.right()
        every { userWallet.isLocked } returns false
        every { userWalletsListRepository.userWallets } returns MutableStateFlow<List<UserWallet>?>(listOf(userWallet))
        every { userWallet.walletId } returns WALLET
    }

    /**
     * The refresh runs for every wallet, including ones that never opened the feature. Deriving the addresses for
     * real opens a card session or unlocks the wallet, so it may only read what is already stored.
     */
    @Test
    fun `GIVEN no stored addresses WHEN invoke THEN it reports not onboarded without deriving`() = runTest {
        // Arrange
        coEvery { deriveAddresses.stored(WALLET) } returns null
        coEvery { polymarketRepository.getWalletStatusByWalletId(WALLET.stringValue) } returns
            walletState(PolymarketWalletStatus.NOT_CREATED).right()
        val store = createStore(testScope = this)

        // Act
        createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

        // Assert
        assertThat(store.getSyncOrNull(WALLET)).isEqualTo(PredictionAccountStatusValue.NotOnboarded)
        coVerify(exactly = 0) { deriveAddresses.invoke(any()) }
        coVerify(exactly = 0) { getWalletStatus.invoke(any()) }
    }

    @ParameterizedTest
    @ProvideTestModels
    fun invoke(model: StatusTestModel) = runTest {
        // Arrange
        coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
        coEvery { getWalletStatus.invoke(ADDRESSES) } returns walletState(model.status).right()
        val store = createStore(testScope = this)

        // Act
        createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

        // Assert
        assertThat(store.getSyncOrNull(WALLET)).isEqualTo(model.expected)
    }

    @Test
    fun `GIVEN no address stored WHEN a balance refresh runs THEN no deposit address is invented`() = runTest {
        // Arrange
        coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
        coEvery { getWalletStatus.invoke(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
        coEvery { getBalance.invoke(ADDRESSES) } returns
            PolymarketBalanceAllowance(balance = BigDecimal("40"), allowances = null).right()
        val store = createStore(testScope = this)

        // Act
        createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

        // Assert
        assertThat((store.getSyncOrNull(WALLET) as PredictionAccountStatusValue.Active).depositAddress).isNull()
    }

    @Test
    fun `GIVEN an address a funding flow confirmed WHEN invoke THEN the refreshed balance keeps it`() = runTest {
        // Arrange
        coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
        coEvery { getWalletStatus.invoke(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
        coEvery { getBalance.invoke(ADDRESSES) } returns
            PolymarketBalanceAllowance(balance = BigDecimal("40"), allowances = null).right()
        val store = createStore(testScope = this)
        store.store(userWalletId = WALLET, value = ACTIVE.copy(depositAddress = BRIDGE_ADDRESS))

        // Act
        createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

        // Assert
        val stored = store.getSyncOrNull(WALLET) as PredictionAccountStatusValue.Active
        assertThat(stored.balance).isEqualTo(BigDecimal("40"))
        assertThat(stored.depositAddress).isEqualTo(BRIDGE_ADDRESS)
    }

    @Test
    fun `GIVEN a ready wallet WHEN invoke THEN the balance is stored`() = runTest {
        // Arrange
        coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
        coEvery { getWalletStatus.invoke(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
        coEvery { getBalance.invoke(ADDRESSES) } returns
            PolymarketBalanceAllowance(balance = BigDecimal("40"), allowances = null).right()
        val store = createStore(testScope = this)

        // Act
        createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

        // Assert — the rate itself is not stored, it belongs to the currency the user may switch at any time
        assertThat(store.getSyncOrNull(WALLET)).isEqualTo(
            PredictionAccountStatusValue.Active(
                source = StatusSource.ACTUAL,
                balance = BigDecimal("40"),
                fiatRate = null,
                depositCurrency = COLLATERAL,
                depositAddress = null,
                positions = PredictionPositionsValue.Known(amount = POSITIONS_AMOUNT, source = StatusSource.ACTUAL),
            ),
        )
    }

    @Test
    fun `GIVEN a ready wallet WHEN invoke THEN a launch deposits scan is requested`() = runTest {
        // Arrange
        coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
        coEvery { getWalletStatus.invoke(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
        coEvery { getBalance.invoke(ADDRESSES) } returns
            PolymarketBalanceAllowance(balance = BigDecimal("40"), allowances = null).right()
        val store = createStore(testScope = this)

        // Act
        createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

        // Assert
        verify(exactly = 1) { reconcileDeposits.reconcileOncePerLaunch(ADDRESSES) }
    }

    @ParameterizedTest
    @MethodSource("provideUnreadBalances")
    fun `GIVEN the balance read fails WHEN invoke THEN a launch deposits scan follows the error`(
        model: UnreadBalanceModel,
    ) = runTest {
        // Arrange
        coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
        coEvery { getWalletStatus.invoke(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
        coEvery { getBalance.invoke(ADDRESSES) } returns model.error.left()
        val store = createStore(testScope = this)

        // Act
        createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

        // Assert
        verify(exactly = model.expectedScans) { reconcileDeposits.reconcileOncePerLaunch(ADDRESSES) }
    }

    @ParameterizedTest
    @MethodSource("provideUnusableCredentials")
    fun `GIVEN unusable credentials WHEN invoke THEN no launch deposits scan is requested`(
        error: PolymarketAuthError,
    ) = runTest {
        // Arrange
        coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
        coEvery { getWalletStatus.invoke(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
        coEvery { getBalance.invoke(ADDRESSES) } returns error.left()
        val store = createStore(testScope = this)

        // Act
        createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

        // Assert
        verify(exactly = 0) { reconcileDeposits.reconcileOncePerLaunch(any()) }
    }

    @Test
    fun `GIVEN a wallet without a ready account WHEN invoke THEN no deposits scan is asked for`() = runTest {
        // Arrange
        coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
        coEvery { getWalletStatus.invoke(ADDRESSES) } returns walletState(PolymarketWalletStatus.NOT_CREATED).right()
        val store = createStore(testScope = this)

        // Act
        createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

        // Assert
        verify(exactly = 0) { reconcileDeposits.reconcileOncePerLaunch(any()) }
    }

    @Test
    fun `GIVEN no stored addresses WHEN invoke THEN no deposits scan is asked for`() = runTest {
        // Arrange
        coEvery { deriveAddresses.stored(WALLET) } returns null
        coEvery { polymarketRepository.getWalletStatusByWalletId(WALLET.stringValue) } returns
            walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
        val store = createStore(testScope = this)

        // Act
        createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

        // Assert
        verify(exactly = 0) { reconcileDeposits.reconcileOncePerLaunch(any()) }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class Positions {

        @Test
        fun `GIVEN cached positions WHEN the positions read fails THEN they are kept and flagged`() = runTest {
            // Arrange
            stubReadyWallet(balance = BigDecimal("40"))
            coEvery { positionsRepository.getPositionsValue(ADDRESSES) } returns
                PolymarketPositionsError.Network.left()
            val store = createStore(testScope = this)
            store.store(userWalletId = WALLET, value = ACTIVE.copy(positions = KNOWN_POSITIONS))

            // Act
            createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

            // Assert
            assertThat(store.getSyncOrNull(WALLET)).isEqualTo(
                ACTIVE.copy(positions = KNOWN_POSITIONS.copy(source = StatusSource.ONLY_CACHE)),
            )
        }

        @Test
        fun `GIVEN no cached positions WHEN the positions read fails THEN they are unavailable`() = runTest {
            // Arrange
            stubReadyWallet(balance = BigDecimal("40"))
            coEvery { positionsRepository.getPositionsValue(ADDRESSES) } returns
                PolymarketPositionsError.Network.left()
            val store = createStore(testScope = this)

            // Act
            createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

            // Assert
            assertThat((store.getSyncOrNull(WALLET) as PredictionAccountStatusValue.Active).positions)
                .isEqualTo(PredictionPositionsValue.Unavailable)
        }

        @Test
        fun `GIVEN positions are not refreshed WHEN invoke THEN they are not read and the cached ones are kept`() =
            runTest {
                // Arrange
                stubReadyWallet(balance = BigDecimal("41"))
                val store = createStore(testScope = this)
                store.store(userWalletId = WALLET, value = ACTIVE.copy(positions = KNOWN_POSITIONS))

                // Act
                createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET, shouldRefreshPositions = false))

                // Assert
                assertThat(store.getSyncOrNull(WALLET)).isEqualTo(
                    ACTIVE.copy(balance = BigDecimal("41"), positions = KNOWN_POSITIONS),
                )
                coVerify(exactly = 0) { positionsRepository.getPositionsValue(any()) }
            }

        @Test
        fun `GIVEN the balance read fails WHEN the positions are read THEN they refresh the cached status`() =
            runTest {
                // Arrange
                stubReadyWallet(balance = BigDecimal("40"))
                coEvery { getBalance.invoke(ADDRESSES) } returns PolymarketAuthError.RateLimited.left()
                val store = createStore(testScope = this)
                store.store(userWalletId = WALLET, value = ACTIVE.copy(positions = KNOWN_POSITIONS))

                // Act
                createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

                // Assert
                assertThat(store.getSyncOrNull(WALLET)).isEqualTo(
                    ACTIVE.copy(
                        source = StatusSource.ONLY_CACHE,
                        positions = FRESH_POSITIONS,
                    ),
                )
            }

        @Test
        fun `GIVEN positions are not refreshed WHEN the balance read fails THEN nothing is written to disk`() =
            runTest {
                // Arrange
                stubReadyWallet(balance = BigDecimal("40"))
                coEvery { getBalance.invoke(ADDRESSES) } returns PolymarketAuthError.RateLimited.left()
                val disk = spyk(MockStateDataStore<WalletIdWithPredictionStatusDTO>(default = emptyMap()))
                val store = createStore(testScope = this, persistenceDataStore = disk)
                store.store(userWalletId = WALLET, value = ACTIVE.copy(positions = KNOWN_POSITIONS))

                // Act
                createFetcher(store).invoke(
                    PredictionAccountStatusFetcher.Params(userWalletId = WALLET, shouldRefreshPositions = false),
                )

                // Assert
                assertThat(store.getSyncOrNull(WALLET)).isEqualTo(
                    ACTIVE.copy(source = StatusSource.ONLY_CACHE, positions = KNOWN_POSITIONS),
                )
                coVerify(exactly = 1) { disk.updateData(any()) }
                coVerify(exactly = 0) { positionsRepository.getPositionsValue(any()) }
            }

        @Test
        fun `GIVEN both reads fail WHEN invoke THEN the cached status and positions are flagged`() = runTest {
            // Arrange
            stubReadyWallet(balance = BigDecimal("40"))
            coEvery { getBalance.invoke(ADDRESSES) } returns PolymarketAuthError.RateLimited.left()
            coEvery { positionsRepository.getPositionsValue(ADDRESSES) } returns
                PolymarketPositionsError.Network.left()
            val store = createStore(testScope = this)
            store.store(userWalletId = WALLET, value = ACTIVE.copy(positions = KNOWN_POSITIONS))

            // Act
            createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

            // Assert
            assertThat(store.getSyncOrNull(WALLET)).isEqualTo(
                ACTIVE.copy(
                    source = StatusSource.ONLY_CACHE,
                    positions = KNOWN_POSITIONS.copy(source = StatusSource.ONLY_CACHE),
                ),
            )
        }
    }

    @Test
    fun `GIVEN the balance cannot be read WHEN invoke THEN the cached value is flagged`() = runTest {
        // Arrange
        stubReadyWallet(balance = BigDecimal("40"))
        coEvery { getBalance.invoke(ADDRESSES) } returns PolymarketAuthError.RateLimited.left()
        val store = createStore(testScope = this)
        store.store(userWalletId = WALLET, value = ACTIVE)

        // Act
        createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

        // Assert
        assertThat(store.getSyncOrNull(WALLET)).isEqualTo(
            ACTIVE.copy(source = StatusSource.ONLY_CACHE, positions = FRESH_POSITIONS),
        )
    }

    @Test
    fun `GIVEN an address confirmed mid-fetch WHEN the refresh commits THEN the address is carried`() = runTest {
        // Arrange
        val store = createStore(testScope = this)
        store.store(userWalletId = WALLET, value = ACTIVE.copy(depositAddress = null))
        coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
        coEvery { getWalletStatus.invoke(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
        coEvery { getBalance.invoke(ADDRESSES) } coAnswers {
            store.store(userWalletId = WALLET, value = ACTIVE.copy(depositAddress = BRIDGE_ADDRESS))
            PolymarketBalanceAllowance(balance = BigDecimal("41"), allowances = null).right()
        }

        // Act
        createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

        // Assert
        val stored = store.getSyncOrNull(WALLET) as PredictionAccountStatusValue.Active
        assertThat(stored.balance).isEqualTo(BigDecimal("41"))
        assertThat(stored.depositAddress).isEqualTo(BRIDGE_ADDRESS)
    }

    @Test
    fun `GIVEN a refresh in flight WHEN another one starts for the same wallet THEN neither waits for the other`() =
        runTest {
            // Arrange
            val store = createStore(testScope = this)
            stubReadyWallet(balance = BigDecimal("40"))
            val inFlight = CompletableDeferred<Unit>()
            coEvery { getBalance.invoke(ADDRESSES) } coAnswers {
                inFlight.await()
                PolymarketBalanceAllowance(balance = BigDecimal("40"), allowances = null).right()
            } andThenAnswer {
                PolymarketBalanceAllowance(balance = BigDecimal("41"), allowances = null).right()
            }
            val fetcher = createFetcher(store)

            // Act
            val first = async { fetcher.invoke(PredictionAccountStatusFetcher.Params(WALLET)) }
            runCurrent()
            val second = async {
                fetcher.invoke(PredictionAccountStatusFetcher.Params(WALLET))
            }
            runCurrent()

            // Assert
            assertThat(second.isCompleted).isTrue()
            coVerify(exactly = 2) { getBalance.invoke(ADDRESSES) }
            assertThat((store.getSyncOrNull(WALLET) as PredictionAccountStatusValue.Active).balance)
                .isEqualTo(BigDecimal("41"))

            inFlight.complete(Unit)
            first.await()
        }

    @Test
    fun `GIVEN a refresh fails after a concurrent one succeeded WHEN it lands THEN only the source is flagged`() =
        runTest {
            // Arrange
            val store = createStore(testScope = this)
            coEvery { getWalletStatus.invoke(ADDRESSES) } returns
                walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
            coEvery { getBalance.invoke(ADDRESSES) } returns
                PolymarketBalanceAllowance(balance = BigDecimal("40"), allowances = null).right()
            val failing = CompletableDeferred<Unit>()
            coEvery { deriveAddresses.stored(WALLET) } coAnswers {
                failing.await()
                error("boom")
            } andThenAnswer { ADDRESSES }
            val fetcher = createFetcher(store)

            // Act
            val first = async { fetcher.invoke(PredictionAccountStatusFetcher.Params(WALLET)) }
            runCurrent()
            val second = async { fetcher.invoke(PredictionAccountStatusFetcher.Params(WALLET)) }
            runCurrent()
            failing.complete(Unit)
            first.await()
            second.await()

            // Assert
            val stored = store.getSyncOrNull(WALLET) as PredictionAccountStatusValue.Active
            assertThat(stored.source).isEqualTo(StatusSource.ONLY_CACHE)
            assertThat(stored.balance).isEqualTo(BigDecimal("40"))
        }

    @Test
    fun `GIVEN a refresh in flight WHEN another wallet refreshes THEN it does not wait`() = runTest {
        // Arrange
        val store = createStore(testScope = this)
        val otherWallet: UserWallet.Cold = mockk {
            every { isLocked } returns false
            every { walletId } returns OTHER_WALLET
        }
        every { userWalletsListRepository.userWallets } returns
            MutableStateFlow<List<UserWallet>?>(listOf(userWallet, otherWallet))
        coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
        coEvery { deriveAddresses.stored(OTHER_WALLET) } returns OTHER_ADDRESSES
        coEvery { getWalletStatus.invoke(any()) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
        val inFlight = CompletableDeferred<Unit>()
        coEvery { getBalance.invoke(ADDRESSES) } coAnswers {
            inFlight.await()
            PolymarketBalanceAllowance(balance = BigDecimal("40"), allowances = null).right()
        }
        coEvery { getBalance.invoke(OTHER_ADDRESSES) } returns
            PolymarketBalanceAllowance(balance = BigDecimal("5"), allowances = null).right()
        val fetcher = createFetcher(store)

        // Act
        val blocked = async { fetcher.invoke(PredictionAccountStatusFetcher.Params(WALLET)) }
        runCurrent()
        fetcher.invoke(PredictionAccountStatusFetcher.Params(OTHER_WALLET))

        // Assert
        assertThat(store.getSyncOrNull(OTHER_WALLET)).isInstanceOf(PredictionAccountStatusValue.Active::class.java)
        assertThat(blocked.isCompleted).isFalse()

        inFlight.complete(Unit)
        blocked.await()
    }

    @Test
    fun `GIVEN the collateral cannot be read WHEN invoke THEN the account is reported as onboarded`() = runTest {
        // Arrange
        coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
        coEvery { getWalletStatus.invoke(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
        coEvery { getBalance.invoke(ADDRESSES) } returns PolymarketAuthError.KeyNotFound.left()
        val store = createStore(testScope = this)

        // Act
        createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

        // Assert
        assertThat(store.getSyncOrNull(WALLET))
            .isEqualTo(PredictionAccountStatusValue.Onboarded(source = StatusSource.ACTUAL))
    }

    @Test
    fun `GIVEN the exchange rejects the credentials WHEN invoke THEN the account is reported as onboarded`() =
        runTest {
            // Arrange
            val store = createStore(testScope = this)
            store.store(userWalletId = WALLET, value = ACTIVE)
            coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
            coEvery { getWalletStatus.invoke(ADDRESSES) } returns
                walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
            coEvery { getBalance.invoke(ADDRESSES) } returns PolymarketAuthError.InvalidSignature.left()

            // Act
            createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

            // Assert
            assertThat(store.getSyncOrNull(WALLET))
                .isEqualTo(PredictionAccountStatusValue.Onboarded(source = StatusSource.ACTUAL))
        }

    @Test
    fun `GIVEN an unreadable collateral WHEN invoke THEN the wallet total is not blanked`() = runTest {
        // Arrange — the resolver answers KeyNotFound for any 404, so this is not only the missing-key case
        coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
        coEvery { getWalletStatus.invoke(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
        coEvery { getBalance.invoke(ADDRESSES) } returns PolymarketAuthError.KeyNotFound.left()
        val store = createStore(testScope = this)

        // Act
        createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

        // Assert
        assertThat(store.getSyncOrNull(WALLET)?.totalFiatBalance)
            .isEqualTo(TotalFiatBalance.Loaded(amount = BigDecimal.ZERO, source = StatusSource.ACTUAL))
    }

    @Test
    fun `GIVEN the refresh throws WHEN invoke THEN the cached status is kept and marked un-refreshed`() = runTest {
        // Arrange
        val store = createStore(testScope = this)
        store.store(userWalletId = WALLET, value = ACTIVE)
        coEvery { deriveAddresses.stored(WALLET) } throws IllegalStateException("no connection")

        // Act
        val actual = createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

        // Assert
        assertThat(actual.isLeft()).isTrue()
        assertThat(store.getSyncOrNull(WALLET)).isEqualTo(ACTIVE.copy(source = StatusSource.ONLY_CACHE))
    }

    @Test
    fun `GIVEN nothing cached WHEN the wallet status fails THEN the failure is recorded`() = runTest {
        // Arrange
        val store = createStore(testScope = this)
        coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
        coEvery { getWalletStatus.invoke(ADDRESSES) } returns PolymarketOnboardingError.Unknown.left()

        // Act
        createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

        // Assert
        assertThat(store.getSyncOrNull(WALLET)).isEqualTo(PredictionAccountStatusValue.Error.Unavailable)
    }

    internal data class StatusTestModel(
        val status: PolymarketWalletStatus,
        val expected: PredictionAccountStatusValue,
    )

    private fun provideTestModels() = listOf(
        StatusTestModel(
            status = PolymarketWalletStatus.NOT_CREATED,
            expected = PredictionAccountStatusValue.NotOnboarded,
        ),
        StatusTestModel(
            status = PolymarketWalletStatus.DEPLOYMENT_IN_PROGRESS,
            expected = onboarding(PredictionAccountStatusValue.Onboarding.Stage.DEPLOYING),
        ),
        StatusTestModel(
            status = PolymarketWalletStatus.DEPLOYED,
            expected = onboarding(PredictionAccountStatusValue.Onboarding.Stage.DEPLOYED),
        ),
        StatusTestModel(
            status = PolymarketWalletStatus.APPROVALS_IN_PROGRESS,
            expected = onboarding(PredictionAccountStatusValue.Onboarding.Stage.APPROVING),
        ),
        StatusTestModel(
            status = PolymarketWalletStatus.DEPLOYMENT_FAILED,
            expected = PredictionAccountStatusValue.Error.OnboardingFailed,
        ),
        StatusTestModel(
            status = PolymarketWalletStatus.APPROVALS_FAILED,
            expected = PredictionAccountStatusValue.Error.OnboardingFailed,
        ),
    )

    /**
     * The repository answers with `Either.Left` instead of throwing, so a left that is treated as an answer would
     * drop a real balance out of the wallet total and out of the on-disk cache — for every user at once, whenever
     * the backend has a bad minute.
     */
    @Test
    fun `GIVEN a cached balance WHEN the wallet status fails THEN the balance is kept and marked un-refreshed`() =
        runTest {
            // Arrange
            val store = createStore(testScope = this)
            store.store(userWalletId = WALLET, value = ACTIVE)
            coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
            coEvery { getWalletStatus.invoke(ADDRESSES) } returns PolymarketOnboardingError.Unknown.left()

            // Act
            createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

            // Assert
            assertThat(store.getSyncOrNull(WALLET)).isEqualTo(ACTIVE.copy(source = StatusSource.ONLY_CACHE))
        }

    @Test
    fun `GIVEN a cached balance WHEN the balance read fails on the network THEN the balance is kept`() = runTest {
        // Arrange
        val store = createStore(testScope = this)
        store.store(userWalletId = WALLET, value = ACTIVE)
        coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
        coEvery { getWalletStatus.invoke(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
        coEvery { getBalance.invoke(ADDRESSES) } returns PolymarketAuthError.Network.left()

        // Act
        createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

        // Assert — throttled or offline means the balance is unknown, not zero
        assertThat(store.getSyncOrNull(WALLET)).isEqualTo(
            ACTIVE.copy(source = StatusSource.ONLY_CACHE, positions = FRESH_POSITIONS),
        )
    }

    /**
     * A locked hot wallet holds no keys to read the addresses from. Reporting that as "never onboarded" would show
     * an onboarding invitation to a user who has money in the account, and erase the cached balance while at it.
     */
    @Test
    fun `GIVEN a locked wallet WHEN invoke THEN nothing is overwritten`() = runTest {
        // Arrange
        val store = createStore(testScope = this)
        store.store(userWalletId = WALLET, value = ACTIVE)
        every { userWallet.isLocked } returns true

        // Act
        createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

        // Assert
        assertThat(store.getSyncOrNull(WALLET)).isEqualTo(ACTIVE.copy(source = StatusSource.ONLY_CACHE))
        coVerify(exactly = 0) { deriveAddresses.stored(any()) }
    }

    @Test
    fun `GIVEN a status this build does not know WHEN invoke THEN nothing is overwritten`() = runTest {
        // Arrange
        val store = createStore(testScope = this)
        store.store(userWalletId = WALLET, value = ACTIVE)
        coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
        coEvery { getWalletStatus.invoke(ADDRESSES) } returns walletState(PolymarketWalletStatus.UNKNOWN).right()

        // Act
        createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

        // Assert — the BFF contract calls UNKNOWN "not ready, keep polling", not an error
        assertThat(store.getSyncOrNull(WALLET)).isEqualTo(ACTIVE.copy(source = StatusSource.ONLY_CACHE))
    }

    private fun createStore(
        testScope: TestScope,
        persistenceDataStore: DataStore<WalletIdWithPredictionStatusDTO> = MockStateDataStore(default = emptyMap()),
    ) = PredictionAccountStatusStore(
        dtoConverter = PredictionAccountStatusValueDTOConverter(
            collateralCurrencyFactory = mockk { every { createDepositTarget() } returns COLLATERAL },
        ),
        runtimeStore = RuntimeSharedStore(),
        persistenceDataStore = persistenceDataStore,
        scope = TestAppCoroutineScope(testScope),
    )


    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class OnboardingRecord {

        /**
         * The entry gate stops asking the backend once a wallet is recorded, so this refresh is the only thing
         * that can notice the backend dropping the wallet. What each status does to the record is the use case's
         * rule; the fetcher's obligation is only to hand it every status it reads.
         */
        @Test
        fun `GIVEN the backend answers WHEN invoke THEN the status is handed to the record`() = runTest {
            // Arrange
            coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
            coEvery { getWalletStatus.invoke(ADDRESSES) } returns
                walletState(PolymarketWalletStatus.APPROVALS_FAILED).right()

            // Act
            createFetcher(createStore(testScope = this)).invoke(PredictionAccountStatusFetcher.Params(WALLET))

            // Assert
            coVerify(exactly = 1) {
                recordConfirmation.invoke(userWalletId = WALLET, status = PolymarketWalletStatus.APPROVALS_FAILED)
            }
        }

        @Test
        fun `GIVEN the backend reports ready WHEN invoke THEN the ready status is handed to the record`() = runTest {
            // Arrange
            coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
            coEvery { getWalletStatus.invoke(ADDRESSES) } returns
                walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
            coEvery { getBalance.invoke(ADDRESSES) } returns
                PolymarketBalanceAllowance(balance = BigDecimal("40"), allowances = null).right()

            // Act
            createFetcher(createStore(testScope = this)).invoke(PredictionAccountStatusFetcher.Params(WALLET))

            // Assert
            coVerify(exactly = 1) {
                recordConfirmation.invoke(userWalletId = WALLET, status = PolymarketWalletStatus.READY_TO_TRADE)
            }
        }

        /** A status that could not be read is no answer at all, so the record must not even be asked about it. */
        @Test
        fun `GIVEN the status cannot be read WHEN invoke THEN the record is left alone`() = runTest {
            // Arrange
            coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
            coEvery { getWalletStatus.invoke(ADDRESSES) } returns PolymarketOnboardingError.Unknown.left()

            // Act
            createFetcher(createStore(testScope = this)).invoke(PredictionAccountStatusFetcher.Params(WALLET))

            // Assert
            coVerify(exactly = 0) { recordConfirmation.invoke(any(), any()) }
        }
    }


    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    inner class WithoutStoredAddresses {

        /**
         * A wallet set up on another device: this one never derived its owner address, so the backend can only
         * be asked by wallet id. Answering "not onboarded" without asking would deny the user their account.
         */
        @Test
        fun `GIVEN no stored address WHEN the backend knows the wallet by id THEN it is onboarded`() = runTest {
            // Arrange
            coEvery { deriveAddresses.stored(WALLET) } returns null
            coEvery { polymarketRepository.getWalletStatusByWalletId(WALLET.stringValue) } returns
                walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
            val store = createStore(testScope = this)

            // Act
            createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

            // Assert — no local credentials, so there is no amount to show, only the account itself
            assertThat(store.getSyncOrNull(WALLET)).isEqualTo(PredictionAccountStatusValue.Onboarded(source = StatusSource.ACTUAL))
            coVerify(exactly = 1) {
                recordConfirmation.invoke(userWalletId = WALLET, status = PolymarketWalletStatus.READY_TO_TRADE)
            }
            coVerify(exactly = 0) { getWalletStatus.invoke(any()) }
        }

        @Test
        fun `GIVEN no stored address AND the backend has no wallet WHEN invoke THEN it is not onboarded`() = runTest {
            // Arrange
            coEvery { deriveAddresses.stored(WALLET) } returns null
            coEvery { polymarketRepository.getWalletStatusByWalletId(WALLET.stringValue) } returns
                walletState(PolymarketWalletStatus.NOT_CREATED).right()
            val store = createStore(testScope = this)

            // Act
            createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

            // Assert
            assertThat(store.getSyncOrNull(WALLET)).isEqualTo(PredictionAccountStatusValue.NotOnboarded)
            coVerify(exactly = 1) {
                recordConfirmation.invoke(userWalletId = WALLET, status = PolymarketWalletStatus.NOT_CREATED)
            }
        }

        /** A failed question is not an answer: neither the cached value nor the record may be dropped for it. */
        @Test
        fun `GIVEN no stored address WHEN the lookup fails THEN the cached value and the record survive`() = runTest {
            // Arrange
            coEvery { deriveAddresses.stored(WALLET) } returns null
            coEvery { polymarketRepository.getWalletStatusByWalletId(WALLET.stringValue) } returns
                PolymarketWalletError.Network.left()
            val store = createStore(testScope = this)
            store.store(userWalletId = WALLET, value = ACTIVE)

            // Act
            createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

            // Assert
            assertThat(store.getSyncOrNull(WALLET)).isEqualTo(ACTIVE.copy(source = StatusSource.ONLY_CACHE))
            coVerify(exactly = 1) { polymarketRepository.getWalletStatusByWalletId(WALLET.stringValue) }
            coVerify(exactly = 0) { recordConfirmation.invoke(any(), any()) }
        }

        /**
         * The status was a definite answer even though the balance behind it was not: recording it saves the
         * entry gate a request it would otherwise have to make.
         */
        @Test
        fun `GIVEN the backend reports ready WHEN the balance cannot be read THEN the record is still written`() =
            runTest {
                // Arrange
                coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
                coEvery { getWalletStatus.invoke(ADDRESSES) } returns
                    walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
                coEvery { getBalance.invoke(ADDRESSES) } returns PolymarketAuthError.RateLimited.left()

                // Act
                createFetcher(createStore(testScope = this)).invoke(PredictionAccountStatusFetcher.Params(WALLET))

                // Assert
                coVerify(exactly = 1) {
                    recordConfirmation.invoke(userWalletId = WALLET, status = PolymarketWalletStatus.READY_TO_TRADE)
                }
            }

        /**
         * An unrecognised status is "not ready, keep polling" by the BFF contract. Overwriting a cached balance
         * with "no account" on the strength of one would lose a real amount.
         */
        @Test
        fun `GIVEN no stored address WHEN the status is unrecognised THEN the cached value survives`() = runTest {
            // Arrange
            coEvery { deriveAddresses.stored(WALLET) } returns null
            coEvery { polymarketRepository.getWalletStatusByWalletId(WALLET.stringValue) } returns
                walletState(PolymarketWalletStatus.UNKNOWN).right()
            val store = createStore(testScope = this)
            store.store(userWalletId = WALLET, value = ACTIVE)

            // Act
            createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

            // Assert
            assertThat(store.getSyncOrNull(WALLET)).isEqualTo(ACTIVE.copy(source = StatusSource.ONLY_CACHE))
            coVerify(exactly = 1) {
                recordConfirmation.invoke(userWalletId = WALLET, status = PolymarketWalletStatus.UNKNOWN)
            }
        }

        /** Mid-setup elsewhere is not "no account": the stage must survive the trip through the id lookup. */
        @Test
        fun `GIVEN no stored address WHEN the wallet is mid-setup THEN the stage is reported`() = runTest {
            // Arrange
            coEvery { deriveAddresses.stored(WALLET) } returns null
            coEvery { polymarketRepository.getWalletStatusByWalletId(WALLET.stringValue) } returns
                walletState(PolymarketWalletStatus.DEPLOYED).right()
            val store = createStore(testScope = this)

            // Act
            createFetcher(store).invoke(PredictionAccountStatusFetcher.Params(WALLET))

            // Assert
            assertThat(store.getSyncOrNull(WALLET)).isEqualTo(
                PredictionAccountStatusValue.Onboarding(
                    source = StatusSource.ACTUAL,
                    stage = PredictionAccountStatusValue.Onboarding.Stage.DEPLOYED,
                ),
            )
        }
    }

    private fun stubReadyWallet(balance: BigDecimal) {
        coEvery { deriveAddresses.stored(WALLET) } returns ADDRESSES
        coEvery { getWalletStatus.invoke(ADDRESSES) } returns walletState(PolymarketWalletStatus.READY_TO_TRADE).right()
        coEvery { getBalance.invoke(ADDRESSES) } returns
            PolymarketBalanceAllowance(balance = balance, allowances = null).right()
    }

    private fun provideUnreadBalances() = listOf(
        UnreadBalanceModel(error = PolymarketAuthError.Network, expectedScans = 0),
        UnreadBalanceModel(error = PolymarketAuthError.RateLimited, expectedScans = 0),
        UnreadBalanceModel(error = PolymarketAuthError.Unknown(httpCode = 500, detail = null), expectedScans = 1),
        UnreadBalanceModel(error = PolymarketAuthError.Unknown(httpCode = null, detail = null), expectedScans = 1),
    )

    internal data class UnreadBalanceModel(val error: PolymarketAuthError, val expectedScans: Int)

    private fun provideUnusableCredentials() = listOf(
        PolymarketAuthError.KeyNotFound,
        PolymarketAuthError.InvalidSignature,
    )

    private fun createFetcher(store: PredictionAccountStatusStore) = DefaultPredictionAccountStatusFetcher(
        statusStore = store,
        userWalletsListRepository = userWalletsListRepository,
        derivePolymarketAddressesUseCase = deriveAddresses,
        getPolymarketWalletStatusUseCase = getWalletStatus,
        getPolymarketBalanceInteractor = getBalance,
        recordPolymarketConfirmation = recordConfirmation,
        polymarketRepository = polymarketRepository,
        positionsRepository = positionsRepository,
        collateralCurrencyFactory = mockk { every { createDepositTarget() } returns COLLATERAL },
        reconcilePredictionDeposits = reconcileDeposits,
        dispatchers = TestingCoroutineDispatcherProvider(),
    )

    private companion object {
        val COLLATERAL: CryptoCurrency.Token = mockk(relaxed = true)

        const val BRIDGE_ADDRESS = "0xbridge0000000000000000000000000000000001"

        val WALLET = UserWalletId("011")

        val POSITIONS_AMOUNT = BigDecimal("4.12")

        val KNOWN_POSITIONS = PredictionPositionsValue.Known(amount = BigDecimal("3"), source = StatusSource.ACTUAL)

        val FRESH_POSITIONS = PredictionPositionsValue.Known(amount = POSITIONS_AMOUNT, source = StatusSource.ACTUAL)

        val ACTIVE = PredictionAccountStatusValue.Active(
            source = StatusSource.ACTUAL,
            balance = BigDecimal("40"),
            fiatRate = null,
            depositCurrency = COLLATERAL,
            depositAddress = BRIDGE_ADDRESS,
        )

        const val DEPOSIT_WALLET = "0xdeposit000000000000000000000000000000002"

        val OTHER_WALLET = UserWalletId("022")

        val ADDRESSES: PolymarketAddresses = mockk(relaxed = true) {
            every { depositWalletAddress } returns DEPOSIT_WALLET
        }

        val OTHER_ADDRESSES: PolymarketAddresses = mockk(relaxed = true) {
            every { depositWalletAddress } returns "0xdeposit000000000000000000000000000000003"
        }

        fun walletState(status: PolymarketWalletStatus) = PolymarketWalletState(
            status = status,
            depositWalletAddress = "0xdeposit",
        )

        fun onboarding(stage: PredictionAccountStatusValue.Onboarding.Stage) =
            PredictionAccountStatusValue.Onboarding(source = StatusSource.ACTUAL, stage = stage)
    }
}