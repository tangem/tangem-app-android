package com.tangem.features.jointaccount.creation.config.model

import com.google.common.truth.Truth.assertThat
import com.tangem.common.ui.userwallet.converter.WalletIconUMConverter
import com.tangem.core.decompose.model.MutableParamsContainer
import com.tangem.core.navigation.Router
import com.tangem.domain.common.wallets.UserWalletsListRepository
import com.tangem.domain.models.account.AccountStatus
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.domain.models.wallet.UserWalletIcon
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.wallets.extension.isAccountsSupported
import com.tangem.domain.wallets.usecase.GetWalletIconUseCase
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioFetcher
import com.tangem.features.commonfeatures.api.portfolioselector.PortfolioSelectorController
import com.tangem.features.jointaccount.JointAccountFeatureEntry
import com.tangem.features.jointaccount.creation.config.state.JointAccountConfigStateController
import com.tangem.features.jointaccount.creation.model.JointAccountCreationChildParams
import com.tangem.features.jointaccount.creation.model.JointAccountCreationDraftHolder
import com.tangem.test.core.createTestingCoroutineDispatcherProvider
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
internal class JointAccountConfigModelTest {

    private val router: Router = mockk(relaxed = true)
    private val userWalletsListRepository: UserWalletsListRepository = mockk()
    private val portfolioSelectorController: PortfolioSelectorController = mockk()
    private val portfolioFetcherFactory: PortfolioFetcher.Factory = mockk()
    private val getWalletIconUseCase: GetWalletIconUseCase = mockk {
        every { this@mockk.invoke(any()) } returns UserWalletIcon.Hot
    }

    private val isWalletEnabled = MutableStateFlow<(UserWallet, AccountStatus) -> Boolean> { _, _ -> true }
    private val draftHolder = JointAccountCreationDraftHolder()

    @BeforeEach
    fun resetMocks() {
        clearMocks(router, userWalletsListRepository, portfolioSelectorController, portfolioFetcherFactory)
        every { portfolioFetcherFactory.create(any(), any()) } returns mockk(relaxed = true)
        every { portfolioSelectorController.selectedAccountWithData(any()) } returns MutableStateFlow(null)
        every { portfolioSelectorController.isEnabled } returns isWalletEnabled
        mockkStatic(WALLET_EXTENSIONS)
    }

    @AfterEach
    fun tearDown() {
        unmockkStatic(WALLET_EXTENSIONS)
    }

    @Test
    fun `GIVEN draft wallet has no accounts support WHEN continue THEN an eligible wallet is saved`() = runTest {
        // Arrange
        val twin = mockWallet(id = TWIN_ID, accountsSupported = false)
        val wallet = mockWallet(id = WALLET_ID, accountsSupported = true)
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(twin, wallet))
        draftHolder.setWalletId(TWIN_ID)

        // Act
        val model = createModel(testScope = this)
        advanceUntilIdle()
        model.uiState.value.onContinueClick()

        // Assert
        assertThat(draftHolder.draft.value.config?.walletId).isEqualTo(WALLET_ID)
        assertThat(model.uiState.value.wallet).isNull()
        model.onDestroy()
    }

    @Test
    fun `GIVEN wallet without accounts support WHEN model created THEN the selector disables it`() = runTest {
        // Arrange
        val twin = mockWallet(id = TWIN_ID, accountsSupported = false)
        val wallet = mockWallet(id = WALLET_ID, accountsSupported = true)
        every { userWalletsListRepository.userWallets } returns MutableStateFlow(listOf(twin, wallet))

        // Act
        val model = createModel(testScope = this)
        val isEnabled = isWalletEnabled.value

        // Assert
        assertThat(isEnabled(wallet, mockk())).isTrue()
        assertThat(isEnabled(twin, mockk())).isFalse()
        model.onDestroy()
    }

    private fun createModel(testScope: TestScope): JointAccountConfigModel = JointAccountConfigModel(
        paramsContainer = MutableParamsContainer(
            JointAccountCreationChildParams(
                source = JointAccountFeatureEntry.JointAccountCreation.Source.entries.first(),
                draftHolder = draftHolder,
            ),
        ),
        dispatchers = testScope.createTestingCoroutineDispatcherProvider(),
        router = router,
        stateController = JointAccountConfigStateController(),
        userWalletsListRepository = userWalletsListRepository,
        portfolioSelectorController = portfolioSelectorController,
        portfolioFetcherFactory = portfolioFetcherFactory,
        getWalletIconUseCase = getWalletIconUseCase,
        walletIconUMConverter = WalletIconUMConverter(),
    )

    private fun mockWallet(id: UserWalletId, accountsSupported: Boolean): UserWallet {
        val wallet = mockk<UserWallet.Cold> {
            every { walletId } returns id
            every { isLocked } returns false
            every { name } returns "Wallet ${id.stringValue}"
        }
        every { wallet.isAccountsSupported } returns accountsSupported
        return wallet
    }

    private companion object {
        const val WALLET_EXTENSIONS = "com.tangem.domain.wallets.extension.UserWalletExtensionsKt"
        val WALLET_ID = UserWalletId("aabbcc")
        val TWIN_ID = UserWalletId("ddeeff")
    }
}