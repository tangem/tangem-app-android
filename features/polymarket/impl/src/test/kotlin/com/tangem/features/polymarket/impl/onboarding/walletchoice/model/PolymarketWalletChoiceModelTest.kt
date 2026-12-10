package com.tangem.features.polymarket.impl.onboarding.walletchoice.model

import com.google.common.truth.Truth.assertThat
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.res.R
import com.tangem.core.ui.extensions.TextReference
import com.tangem.core.ui.extensions.resourceReference
import com.tangem.domain.models.account.AccountId
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.polymarket.PolymarketOnboardedStore
import com.tangem.domain.polymarket.usecase.GetPolymarketEligibleWalletsUseCase
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioFetcher
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorController
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

internal class PolymarketWalletChoiceModelTest {

    private val getEligibleWalletsUseCase: GetPolymarketEligibleWalletsUseCase = mockk()
    private val onboardedStore: PolymarketOnboardedStore = mockk()
    private val portfolioSelectorController: PortfolioSelectorController = mockk()
    private val portfolioFetcher: PortfolioFetcher = mockk(relaxed = true)
    private val portfolioFetcherFactory: PortfolioFetcher.Factory = mockk()
    private val callback: PolymarketWalletChoiceModel.Callback = mockk(relaxed = true)

    private val addedWalletId = UserWalletId("aa")
    private val newWalletId = UserWalletId("bb")
    private val addedWallet: UserWallet = mockWallet(id = addedWalletId)
    private val newWallet: UserWallet = mockWallet(id = newWalletId)

    private lateinit var isEnabledFlow: MutableStateFlow<(UserWallet, AccountStatus) -> Boolean>
    private lateinit var walletBadgeFlow: MutableStateFlow<(UserWallet) -> TextReference?>
    private lateinit var selectedAccount: MutableStateFlow<AccountId?>

    @BeforeEach
    fun resetMocks() {
        clearMocks(getEligibleWalletsUseCase, onboardedStore, portfolioSelectorController, portfolioFetcherFactory, callback)
        isEnabledFlow = MutableStateFlow { _: UserWallet, _: AccountStatus -> true }
        walletBadgeFlow = MutableStateFlow { _: UserWallet -> null }
        selectedAccount = MutableStateFlow(null)
        every { portfolioSelectorController.isEnabled } returns isEnabledFlow
        every { portfolioSelectorController.walletBadge } returns walletBadgeFlow
        every { portfolioSelectorController.selectedAccount } returns selectedAccount
        every { portfolioFetcherFactory.create(any(), any()) } returns portfolioFetcher
        coEvery { getEligibleWalletsUseCase() } returns listOf(addedWallet, newWallet)
        every { onboardedStore.isOnboarded(addedWalletId) } returns flowOf(true)
        every { onboardedStore.isOnboarded(newWalletId) } returns flowOf(false)
        coEvery { onboardedStore.isOnboardedSync(addedWalletId) } returns true
        coEvery { onboardedStore.isOnboardedSync(newWalletId) } returns false
    }

    @Test
    fun `GIVEN eligibility rules WHEN the sheet opens THEN only eligible wallets can be picked`() = runTest {
        // Arrange
        val ineligible = mockWallet(id = UserWalletId("cc"))
        every { getEligibleWalletsUseCase.isEligible(any()) } answers { firstArg<UserWallet>() != ineligible }

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        val isEnabled = isEnabledFlow.value
        assertThat(isEnabled(newWallet, mockk())).isTrue()
        assertThat(isEnabled(ineligible, mockk())).isFalse()
        model.onDestroy()
    }

    @Test
    fun `GIVEN one wallet has an account WHEN the sheet opens THEN only that wallet is badged Added`() = runTest {
        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Assert
        val badge = walletBadgeFlow.value
        assertThat(badge(addedWallet)).isEqualTo(resourceReference(R.string.common_added))
        assertThat(badge(newWallet)).isNull()
        model.onDestroy()
    }

    @Test
    fun `GIVEN a wallet gets an account WHEN the record changes THEN its badge appears`() = runTest {
        // Arrange
        val isNewWalletOnboarded = MutableStateFlow(false)
        every { onboardedStore.isOnboarded(newWalletId) } returns isNewWalletOnboarded
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        isNewWalletOnboarded.value = true
        advanceUntilIdle()

        // Assert
        assertThat(walletBadgeFlow.value(newWallet)).isEqualTo(resourceReference(R.string.common_added))
        model.onDestroy()
    }

    @Test
    fun `GIVEN an added wallet WHEN it is picked THEN it is reported as added`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        selectedAccount.value = AccountId.forMainCryptoPortfolio(addedWalletId)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { callback.onWalletChosen(userWalletId = addedWalletId, isAdded = true) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN a wallet without an account WHEN it is picked THEN it is reported as not added`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        selectedAccount.value = AccountId.forMainCryptoPortfolio(newWalletId)
        advanceUntilIdle()

        // Assert
        verify(exactly = 1) { callback.onWalletChosen(userWalletId = newWalletId, isAdded = false) }
        model.onDestroy()
    }

    @Test
    fun `GIVEN the sheet WHEN it is dismissed THEN the dismissal is reported AND nothing is chosen`() = runTest {
        // Arrange
        val model = createModel(testScope = this)
        advanceUntilIdle()

        // Act
        model.bottomSheetCallback.onDismiss()

        // Assert
        verify(exactly = 1) { callback.onWalletChoiceDismiss() }
        verify(exactly = 0) { callback.onWalletChosen(any(), any()) }
        model.onDestroy()
    }

    private fun createModel(testScope: TestScope) = PolymarketWalletChoiceModel(
        paramsContainer = MutableParamsContainer(PolymarketWalletChoiceModel.Params(callback = callback)),
        getEligibleWalletsUseCase = getEligibleWalletsUseCase,
        onboardedStore = onboardedStore,
        portfolioSelectorController = portfolioSelectorController,
        portfolioFetcherFactory = portfolioFetcherFactory,
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
    )

    private fun mockWallet(id: UserWalletId): UserWallet = mockk<UserWallet.Cold> {
        every { walletId } returns id
    }
}