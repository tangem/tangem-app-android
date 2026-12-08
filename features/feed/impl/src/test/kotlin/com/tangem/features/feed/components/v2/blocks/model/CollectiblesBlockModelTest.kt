package com.tangem.features.feed.components.v2.blocks.model

import com.tangem.features.collectibles.api.CollectiblesEntrySource
import com.google.common.truth.Truth.assertThat
import com.tangem.core.navigation.Router
import com.tangem.domain.collectibles.account.derivation.CollectiblesOwnerDeriver
import com.tangem.domain.collectibles.account.flow.CollectiblesAccountStatusSupplier
import com.tangem.domain.collectibles.account.repository.CollectiblesAccountRepository
import com.tangem.domain.collectibles.usecase.GetCollectiblesEntryUseCase
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.account.CollectiblesAccountStatusValue
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.features.collectibles.api.CollectiblesFeatureEntry
import com.tangem.features.collectibles.api.CollectiblesFeatureToggles
import com.tangem.features.collectibles.api.CollectiblesStartRoute
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioFetcher
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorController
import com.tangem.features.feed.components.v2.blocks.CollectiblesBlockComponent
import com.tangem.features.feed.components.v2.createTestingCoroutineDispatcherProvider
import com.tangem.features.feed.components.v2.trackSlot
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.MethodSource

@OptIn(ExperimentalCoroutinesApi::class)
internal class CollectiblesBlockModelTest {

    private val router: Router = mockk(relaxed = true)
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val portfolioSelectorController: PortfolioSelectorController = mockk(relaxed = true)
    private val portfolioFetcher: PortfolioFetcher = mockk(relaxed = true)
    private val portfolioFetcherFactory: PortfolioFetcher.Factory = mockk()
    private val isEnabledPredicate = MutableStateFlow<(UserWallet, AccountStatus) -> Boolean> { _, _ -> true }
    private val collectiblesOwnerDeriver: CollectiblesOwnerDeriver = mockk()
    private val featureToggles: CollectiblesFeatureToggles = mockk()
    private val collectiblesAccountStatusSupplier: CollectiblesAccountStatusSupplier = mockk()
    private val collectiblesAccountRepository: CollectiblesAccountRepository = mockk(relaxed = true)

    private lateinit var selection: MutableStateFlow<Pair<UserWallet, AccountStatus.CryptoPortfolio>?>

    private val walletAId = UserWalletId("aa")
    private val walletBId = UserWalletId("bb")
    private val walletA: UserWallet = mockWallet(id = walletAId, isLocked = false)
    private val walletB: UserWallet = mockWallet(id = walletBId, isLocked = false)
    private val walletCId = UserWalletId("dd")
    private val walletC: UserWallet = mockWallet(id = walletCId, isLocked = false)
    private val lockedWallet: UserWallet = mockWallet(id = UserWalletId("cc"), isLocked = true)
    private val accountStatus: AccountStatus.CryptoPortfolio = mockk()

    @BeforeEach
    fun resetMocks() {
        clearMocks(
            router,
            userWalletsListRepository,
            portfolioSelectorController,
            portfolioFetcherFactory,
            featureToggles,
            collectiblesAccountStatusSupplier,
            collectiblesOwnerDeriver,
        )
        every { featureToggles.isCollectiblesEnabled } returns true
        every { collectiblesOwnerDeriver.canDeriveOwner(any()) } returns true
        every { portfolioFetcherFactory.create(any(), any()) } returns portfolioFetcher
        every { portfolioSelectorController.isEnabled } returns isEnabledPredicate
        selection = MutableStateFlow(null)
        every { portfolioSelectorController.selectedAccountWithData(any()) } returns selection
        // the real controller clears its pick, and the model relies on that to see the next one
        every { portfolioSelectorController.selectAccount(accountId = null) } answers { selection.value = null }
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(walletA, walletB))
        every { collectiblesAccountStatusSupplier(any<UserWalletId>()) } returns
            flowOf(CollectiblesAccountStatusValue.NotOnboarded)
        every { collectiblesAccountRepository.getStatus(any()) } returns flowOf(null)
    }

    /** An old single-currency card cannot derive the vault owner key, so the account does not exist for it. */
    @Test
    fun `GIVEN only a single-currency wallet WHEN the block is tapped THEN nothing opens`() = runTest {
        // Arrange
        val singleCurrencyWallet = mockWallet(id = walletAId, isLocked = false, isMultiCurrency = false)
        coEvery { userWalletsListRepository.userWalletsSync() } returns listOf(singleCurrencyWallet)
        val model = createModel(testScope = this)
        val openedSheets = model.bottomSheetNavigation.trackSlot()

        // Act
        model.onClick()
        advanceUntilIdle()

        // Assert
        verify(inverse = true) { router.push(route = any(), onComplete = any()) }
        assertThat(openedSheets).isEmpty()
        model.onDestroy()
    }

    @Test
    fun `GIVEN the feature is off WHEN the model is created THEN the block is hidden`() = runTest {
        // Arrange
        every { featureToggles.isCollectiblesEnabled } returns false

        // Act
        val model = createModel(testScope = this)

        // Assert
        assertThat(model.isVisible.value).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN one unlocked wallet with a collectibles account WHEN the block is tapped THEN main opens`() = runTest {
        // Arrange
        coEvery { userWalletsListRepository.userWalletsSync() } returns listOf(walletA, lockedWallet)
        every { collectiblesAccountStatusSupplier(walletAId) } returns flowOf(ONBOARDED)
        val model = createModel(testScope = this)
        val openedSheets = model.bottomSheetNavigation.trackSlot()

        // Act
        model.onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            router.push(
                route = CollectiblesFeatureEntry(
                    userWalletId = walletAId,
                    startRoute = CollectiblesStartRoute.Main,
                    source = CollectiblesEntrySource.Shtorka,
                ),
                onComplete = any(),
            )
        }
        assertThat(openedSheets).isEmpty()
        model.onDestroy()
    }

    @Test
    fun `GIVEN one unlocked wallet not onboarded WHEN the block is tapped THEN onboarding opens`() =
        runTest {
            // Arrange — also the case of a backend record with no vault behind it
            coEvery { userWalletsListRepository.userWalletsSync() } returns listOf(walletA)
            val model = createModel(testScope = this)
            val openedSheets = model.bottomSheetNavigation.trackSlot()

            // Act
            model.onClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                router.push(
                    route = CollectiblesFeatureEntry(
                        userWalletId = walletAId,
                        startRoute = CollectiblesStartRoute.Onboarding,
                        source = CollectiblesEntrySource.Shtorka,
                    ),
                    onComplete = any(),
                )
            }
            assertThat(openedSheets).isEmpty()
            model.onDestroy()
        }

    @Test
    fun `GIVEN an account awaiting the delegate update WHEN the block is tapped THEN main opens`() = runTest {
        // Arrange
        coEvery { userWalletsListRepository.userWalletsSync() } returns listOf(walletA)
        every { collectiblesAccountStatusSupplier(walletAId) } returns
            flowOf(CollectiblesAccountStatusValue.UpdateRequired(source = StatusSource.CACHE))
        val model = createModel(testScope = this)

        // Act
        model.onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            router.push(
                route = CollectiblesFeatureEntry(
                    userWalletId = walletAId,
                    startRoute = CollectiblesStartRoute.Main,
                    source = CollectiblesEntrySource.Shtorka,
                ),
                onComplete = any(),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN only locked wallets WHEN the block is tapped THEN nothing opens`() = runTest {
        // Arrange
        coEvery { userWalletsListRepository.userWalletsSync() } returns listOf(lockedWallet)
        val model = createModel(testScope = this)
        val openedSheets = model.bottomSheetNavigation.trackSlot()

        // Act
        model.onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
        assertThat(openedSheets).isEmpty()
        model.onDestroy()
    }

    @Test
    fun `GIVEN several unlocked wallets WHEN the block is tapped THEN the selector is shown AND nothing opens`() =
        runTest {
            // Arrange
            coEvery { userWalletsListRepository.userWalletsSync() } returns listOf(walletA, walletB)
            val model = createModel(testScope = this)
            val openedSheets = model.bottomSheetNavigation.trackSlot()

            // Act
            model.onClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
            assertThat(openedSheets).containsExactly(CollectiblesBlockComponent.WalletSelectorConfig)
            model.onDestroy()
        }

    @Test
    fun `GIVEN the selector is shown WHEN a wallet is picked THEN the sheet closes AND the wallet awaits it`() =
        runTest {
            // Arrange
            coEvery { userWalletsListRepository.userWalletsSync() } returns listOf(walletA, walletB)
            val model = createModel(testScope = this)
            val openedSheets = model.bottomSheetNavigation.trackSlot()
            model.onClick()
            advanceUntilIdle()

            // Act
            selection.value = walletB to accountStatus
            advanceUntilIdle()

            // Assert
            verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
            assertThat(model.walletAwaitingSheetClose.value).isEqualTo(walletBId)
            assertThat(openedSheets)
                .containsExactly(CollectiblesBlockComponent.WalletSelectorConfig, null)
                .inOrder()
            model.onDestroy()
        }

    @Test
    fun `GIVEN a picked wallet awaits the sheet WHEN the sheet has closed THEN that wallet opens`() = runTest {
        // Arrange
        coEvery { userWalletsListRepository.userWalletsSync() } returns listOf(walletA, walletB)
        every { collectiblesAccountStatusSupplier(walletBId) } returns flowOf(ONBOARDED)
        val model = createModel(testScope = this)
        model.onClick()
        advanceUntilIdle()
        selection.value = walletB to accountStatus
        advanceUntilIdle()

        // Act
        model.onWalletSheetClosed(walletBId)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            router.push(
                route = CollectiblesFeatureEntry(
                    userWalletId = walletBId,
                    startRoute = CollectiblesStartRoute.Main,
                    source = CollectiblesEntrySource.Shtorka,
                ),
                onComplete = any(),
            )
        }
        assertThat(model.walletAwaitingSheetClose.value).isNull()
        model.onDestroy()
    }

    @Test
    fun `GIVEN a wallet was already picked once WHEN the same one is picked again THEN it opens again`() = runTest {
        // Arrange
        coEvery { userWalletsListRepository.userWalletsSync() } returns listOf(walletA, walletB)
        val model = createModel(testScope = this)
        model.onClick()
        advanceUntilIdle()
        selection.value = walletB to accountStatus
        advanceUntilIdle()
        model.onWalletSheetClosed(walletBId)
        advanceUntilIdle()

        // Act
        model.onClick()
        advanceUntilIdle()
        selection.value = walletB to accountStatus
        advanceUntilIdle()
        model.onWalletSheetClosed(walletBId)
        advanceUntilIdle()

        // Assert
        verify(exactly = 2) {
            router.push(
                route = CollectiblesFeatureEntry(
                    userWalletId = walletBId,
                    startRoute = CollectiblesStartRoute.Onboarding,
                    source = CollectiblesEntrySource.Shtorka,
                ),
                onComplete = any(),
            )
        }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the selector is dismissed without a pick WHEN dismiss is invoked THEN nothing opens`() = runTest {
        // Arrange
        coEvery { userWalletsListRepository.userWalletsSync() } returns listOf(walletA, walletB)
        val model = createModel(testScope = this)
        val openedSheets = model.bottomSheetNavigation.trackSlot()
        model.onClick()
        advanceUntilIdle()

        // Act
        model.portfolioSelectorCallback.onDismiss()

        // Assert
        verify(exactly = 0) { router.push(route = any(), onComplete = any()) }
        assertThat(openedSheets)
            .containsExactly(CollectiblesBlockComponent.WalletSelectorConfig, null)
            .inOrder()
        model.onDestroy()
    }

    @Test
    fun `GIVEN every wallet's account awaits the address sync WHEN the model is created THEN the block is hidden`() =
        runTest {
            // Arrange
            every { collectiblesAccountStatusSupplier(any<UserWalletId>()) } returns
                flowOf(CollectiblesAccountStatusValue.MissedDerivation)

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(model.isVisible.value).isFalse()
            model.onDestroy()
        }

    @Test
    fun `GIVEN one wallet's account awaits the address sync WHEN the model is created THEN the block is shown`() =
        runTest {
            // Arrange
            every { collectiblesAccountStatusSupplier(walletAId) } returns
                flowOf(CollectiblesAccountStatusValue.MissedDerivation)

            // Act
            val model = createModel(testScope = this)
            advanceUntilIdle()

            // Assert
            assertThat(model.isVisible.value).isTrue()
            model.onDestroy()
        }

    @Test
    fun `GIVEN the only wallet's account awaits the address sync WHEN the block is tapped THEN nothing opens`() =
        runTest {
            // Arrange
            coEvery { userWalletsListRepository.userWalletsSync() } returns listOf(walletA)
            every { collectiblesAccountStatusSupplier(walletAId) } returns
                flowOf(CollectiblesAccountStatusValue.MissedDerivation)
            val model = createModel(testScope = this)

            // Act
            model.onClick()
            advanceUntilIdle()

            // Assert
            verify(inverse = true) { router.push(route = any(), onComplete = any()) }
            model.onDestroy()
        }

    @Test
    fun `GIVEN a wallet awaits the address sync WHEN the selector is shown THEN it is not listed`() = runTest {
        // Arrange
        coEvery { userWalletsListRepository.userWalletsSync() } returns listOf(walletA, walletB, walletC)
        every { collectiblesAccountStatusSupplier(walletAId) } returns
            flowOf(CollectiblesAccountStatusValue.MissedDerivation)
        val model = createModel(testScope = this)

        // Act
        model.onClick()
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) {
            portfolioFetcher.updateMode(PortfolioFetcher.Mode.Wallets(walletIds = setOf(walletBId, walletCId)))
        }
        val isEnabled = isEnabledPredicate.value
        assertThat(isEnabled(walletA, accountStatus)).isFalse()
        assertThat(isEnabled(walletB, accountStatus)).isTrue()
        assertThat(isEnabled(walletC, accountStatus)).isTrue()
        model.onDestroy()
    }

    @Test
    fun `GIVEN the other wallet awaits the address sync WHEN the block is tapped THEN the enterable one opens`() =
        runTest {
            // Arrange
            coEvery { userWalletsListRepository.userWalletsSync() } returns listOf(walletA, walletB)
            every { collectiblesAccountStatusSupplier(walletAId) } returns
                flowOf(CollectiblesAccountStatusValue.MissedDerivation)
            val model = createModel(testScope = this)
            val openedSheets = model.bottomSheetNavigation.trackSlot()

            // Act
            model.onClick()
            advanceUntilIdle()

            // Assert
            verify(exactly = 1) {
                router.push(
                    route = CollectiblesFeatureEntry(
                        userWalletId = walletBId,
                        startRoute = CollectiblesStartRoute.Onboarding,
                        source = CollectiblesEntrySource.Shtorka,
                    ),
                    onComplete = any(),
                )
            }
            assertThat(openedSheets).isEmpty()
            model.onDestroy()
        }

    @Test
    fun `GIVEN the model WHEN the selector reads the wallets before the tap THEN no wallet is listed`() = runTest {
        // Arrange
        val model = createModel(testScope = this)

        // Act
        model.portfolioFetcher

        // Assert
        verify(exactly = 1) {
            portfolioFetcherFactory.create(mode = PortfolioFetcher.Mode.Wallets(walletIds = emptySet()), scope = any())
        }
        model.onDestroy()
    }

    @ParameterizedTest
    @MethodSource("provideVisibilityModels")
    fun `GIVEN wallets WHEN the model is created THEN the block is shown only with an eligible wallet`(
        model: VisibilityModel,
    ) = runTest {
        // Arrange
        val wallets = model.wallets.mapIndexed { index, spec ->
            mockWallet(id = UserWalletId("e$index"), isLocked = spec.isLocked, isMultiCurrency = spec.isMultiCurrency)
                .also { every { collectiblesOwnerDeriver.canDeriveOwner(it) } returns spec.canDeriveOwner }
        }
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(wallets)

        // Act
        val blockModel = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(blockModel.isVisible.value).isEqualTo(model.isVisible)
        blockModel.onDestroy()
    }

    @Test
    fun `GIVEN every account awaits the address sync WHEN one gets synced THEN the block appears`() = runTest {
        // Arrange
        val statusA = MutableStateFlow<CollectiblesAccountStatusValue>(CollectiblesAccountStatusValue.MissedDerivation)
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(walletA))
        every { collectiblesAccountStatusSupplier(walletAId) } returns statusA
        val model = createModel(testScope = this)
        advanceUntilIdle()
        val hidden = model.isVisible.value

        // Act
        statusA.value = CollectiblesAccountStatusValue.UpdateRequired(source = StatusSource.ACTUAL)
        advanceUntilIdle()

        // Assert
        assertThat(hidden).isFalse()
        assertThat(model.isVisible.value).isTrue()
        model.onDestroy()
    }

    @Test
    fun `GIVEN only a locked wallet WHEN it gets unlocked THEN the block appears`() = runTest {
        // Arrange
        val wallets = MutableStateFlow<List<UserWallet>?>(listOf(mockWallet(id = walletAId, isLocked = true)))
        every { userWalletsListRepository.userWallets } returns wallets
        val model = createModel(testScope = this)
        advanceUntilIdle()
        val hidden = model.isVisible.value

        // Act
        wallets.value = listOf(walletA)
        advanceUntilIdle()

        // Assert
        assertThat(hidden).isFalse()
        assertThat(model.isVisible.value).isTrue()
        model.onDestroy()
    }

    @Test
    fun `GIVEN the only eligible wallet WHEN it is deleted THEN the block disappears`() = runTest {
        // Arrange
        val wallets = MutableStateFlow<List<UserWallet>?>(listOf(walletA, lockedWallet))
        every { userWalletsListRepository.userWallets } returns wallets
        val model = createModel(testScope = this)
        advanceUntilIdle()
        val shown = model.isVisible.value

        // Act
        wallets.value = listOf(lockedWallet)
        advanceUntilIdle()

        // Assert
        assertThat(shown).isTrue()
        assertThat(model.isVisible.value).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN the wallet list is not loaded WHEN the model is created THEN the block is hidden`() = runTest {
        // Arrange
        every { userWalletsListRepository.userWallets } returns MutableStateFlow<List<UserWallet>?>(null)

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        assertThat(model.isVisible.value).isFalse()
        model.onDestroy()
    }

    private fun createModel(testScope: TestScope): CollectiblesBlockModel = CollectiblesBlockModel(
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        router = router,
        userWalletsListRepository = userWalletsListRepository,
        collectiblesAccountStatusSupplier = collectiblesAccountStatusSupplier,
        getCollectiblesEntryUseCase = GetCollectiblesEntryUseCase(
            userWalletsListRepository = userWalletsListRepository,
            collectiblesAccountStatusSupplier = collectiblesAccountStatusSupplier,
            collectiblesAccountRepository = collectiblesAccountRepository,
            collectiblesOwnerDeriver = collectiblesOwnerDeriver,
        ),
        portfolioSelectorController = portfolioSelectorController,
        portfolioFetcherFactory = portfolioFetcherFactory,
        featureToggles = featureToggles,
    )

    private fun mockWallet(
        id: UserWalletId,
        isLocked: Boolean,
        isMultiCurrency: Boolean = true,
    ): UserWallet = mockk<UserWallet.Cold> {
        every { walletId } returns id
        every { this@mockk.isLocked } returns isLocked
        every { this@mockk.isMultiCurrency } returns isMultiCurrency
    }

    data class VisibilityModel(val name: String, val wallets: List<WalletSpec>, val isVisible: Boolean) {
        override fun toString(): String = name
    }

    data class WalletSpec(
        val isLocked: Boolean = false,
        val isMultiCurrency: Boolean = true,
        val canDeriveOwner: Boolean = true,
    )

    private companion object {
        val ONBOARDED = CollectiblesAccountStatusValue.Onboarded(source = StatusSource.CACHE)

        @JvmStatic
        fun provideVisibilityModels() = listOf(
            VisibilityModel(
                name = "only an unlocked single-currency wallet",
                wallets = listOf(WalletSpec(isMultiCurrency = false)),
                isVisible = false,
            ),
            VisibilityModel(
                name = "only a locked single-currency wallet",
                wallets = listOf(WalletSpec(isLocked = true, isMultiCurrency = false)),
                isVisible = false,
            ),
            VisibilityModel(
                name = "a single-currency wallet and a locked multi-currency one",
                wallets = listOf(WalletSpec(isMultiCurrency = false), WalletSpec(isLocked = true)),
                isVisible = false,
            ),
            VisibilityModel(
                name = "only locked multi-currency wallets",
                wallets = listOf(WalletSpec(isLocked = true), WalletSpec(isLocked = true)),
                isVisible = false,
            ),
            VisibilityModel(
                name = "only a wallet that cannot hold the owner key",
                wallets = listOf(WalletSpec(canDeriveOwner = false)),
                isVisible = false,
            ),
            VisibilityModel(
                name = "a wallet that cannot hold the owner key and an eligible one",
                wallets = listOf(WalletSpec(canDeriveOwner = false), WalletSpec()),
                isVisible = true,
            ),
            VisibilityModel(
                name = "a single-currency wallet and an unlocked multi-currency one",
                wallets = listOf(WalletSpec(isMultiCurrency = false), WalletSpec()),
                isVisible = true,
            ),
            VisibilityModel(name = "no wallets", wallets = emptyList(), isVisible = false),
        )
    }
}